// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

import com.intellij.ui.ColorUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * An animated GIF as web/src/gif.js writes it: 256 colours for all pictures, and in each only what has changed since the one
 * before. It has hundreds of pictures, which would take hundreds of megabytes: they are unpacked one by one while it is played.
 */
final class Animation {
  private static final int HEADER = 13;
  private static final int COLORS = 256;
  /** Where the scale is, in tenths; 0 in files of versions before 0.14, which is 1.5. */
  private static final int SCALE = 11;
  /** The number that means "as before". */
  private static final int SAME = 255;
  private static final int MOST_CODES = 4096;
  /** Where the part with the colours for dark themes is: after how often it is repeated. */
  private static final int DARK_PART = HEADER + 3 * COLORS + 19;
  private static final byte[] DARK_NAME = "MATHDARK1.0".getBytes(StandardCharsets.US_ASCII);

  /** What changes: a part of the picture, where its packed data begins in the file, and how long it is shown then. */
  record Frame(int x, int y, int width, int height, int data, int milliseconds) {
  }

  private final byte[] gif;

  Animation(byte[] gif) {
    this.gif = gif;
  }

  /** Pixels for each unit of length. */
  double scale() {
    return gif.length > SCALE && gif[SCALE] > 0 ? gif[SCALE] / 10.0 : 1.5;
  }

  /** Finds the pictures, without unpacking them. */
  @NotNull List<Frame> frames() throws IOException {
    try {
      if (gif[10] != (byte)0xF7) throw new IOException("Not a GIF of this plugin");
      List<Frame> frames = new ArrayList<>();
      int milliseconds = 0;
      int at = HEADER + 3 * COLORS;
      while (gif[at] != 0x3B) {
        if (gif[at] == 0x21) {
          if (gif[at + 1] == (byte)0xF9) milliseconds = 10 * Math.max(2, number(at + 4));
          at = afterBlocks(at + 2);
        }
        else if (gif[at] == 0x2C && gif[at + 9] == 0 && gif[at + 10] == 8) {
          frames.add(new Frame(number(at + 1), number(at + 3), number(at + 5), number(at + 7), at + 11, milliseconds));
          at = afterBlocks(at + 11);
        }
        else {
          throw new IOException("Not a GIF of this plugin");
        }
      }
      return frames;
    }
    catch (IndexOutOfBoundsException e) {
      throw new IOException("The file is not complete", e);
    }
  }

  private int number(int at) {
    return gif[at] & 0xFF | (gif[at + 1] & 0xFF) << 8;
  }

  private int afterBlocks(int at) {
    while (gif[at] != 0) at += (gif[at] & 0xFF) + 1;
    return at + 1;
  }

  /** Unpacks a frame: numbers of colours, row by row. Takes some milliseconds, not for the EDT. Not for two threads at once. */
  byte[] unpack(@NotNull Frame frame) {
    int size = frame.width * frame.height;
    if (unpacked.length < size) unpacked = new byte[size];
    byte[] result = unpacked;
    // Each code is a sequence of numbers: that of another code, and one more.
    int[] before = new int[MOST_CODES];
    byte[] last = new byte[MOST_CODES];
    byte[] first = new byte[MOST_CODES];
    int[] length = new int[MOST_CODES];
    for (int i = 0; i < COLORS; i++) {
      last[i] = first[i] = (byte)i;
      length[i] = 1;
    }
    int clear = COLORS, end = COLORS + 1, next = end + 1, bits = 9, held = 0, count = 0, previous = -1, to = 0;
    int at = frame.data, inBlock = 0;
    while (to < size) {
      while (count < bits) {
        if (inBlock == 0) {
          inBlock = gif[at++] & 0xFF;
          if (inBlock == 0) return result;
        }
        held |= (gif[at++] & 0xFF) << count;
        count += 8;
        inBlock--;
      }
      int code = held & (1 << bits) - 1;
      held >>>= bits;
      count -= bits;
      if (code == clear) {
        next = end + 1;
        bits = 9;
        previous = -1;
        continue;
      }
      if (code == end) break;
      if (previous >= 0 && next < MOST_CODES) {
        before[next] = previous;
        first[next] = first[previous];
        last[next] = first[code == next ? previous : code];
        length[next] = length[previous] + 1;
        next++;
        if (next == 1 << bits && bits < 12) bits++;
      }
      int stop = Math.min(size, to + length[code]);
      for (int i = to + length[code] - 1, c = code; i >= to; i--, c = before[c]) if (i < stop) result[i] = last[c];
      to = stop;
      previous = code;
    }
    return result;
  }

  private byte[] unpacked = new byte[0];

  /** The colours as they are to be shown in an editor with that background. */
  int[] colors(@NotNull Color background) {
    byte[] dark = ColorUtil.isDark(background) ? withDarkColors(gif) : null;
    byte[] file = dark == null ? gif : dark;
    int[] colors = new int[COLORS];
    for (int i = 0, at = HEADER; i < COLORS; i++, at += 3) colors[i] = (file[at] & 0xFF) << 16 | (file[at + 1] & 0xFF) << 8 | file[at + 2] & 0xFF;
    return Picture.colorsForTheme(colors, background);
  }

  /** Draws what changes into the picture before; the picture is TYPE_INT_RGB. */
  void apply(@NotNull Frame frame, @NotNull BufferedImage picture, int[] colors) {
    byte[] indices = unpack(frame);
    int[] pixels = ((DataBufferInt)picture.getRaster().getDataBuffer()).getData();
    int width = Math.min(frame.width, picture.getWidth() - frame.x);
    int height = Math.min(frame.height, picture.getHeight() - frame.y);
    for (int y = 0; y < height; y++) {
      int from = y * frame.width;
      int to = (frame.y + y) * picture.getWidth() + frame.x;
      for (int x = 0; x < width; x++, from++, to++) {
        int index = indices[from] & 0xFF;
        if (index != SAME) pixels[to] = colors[index];
      }
    }
  }

  /** The file with its colours for dark themes in place of the others; null when it has none: only 3D graphs have them. */
  static byte @Nullable [] withDarkColors(byte[] gif) {
    int name = DARK_PART + 3;
    int data = name + DARK_NAME.length;
    if (gif.length < data + 3 * COLORS + 4 || !Arrays.equals(gif, name, data, DARK_NAME, 0, DARK_NAME.length)) return null;
    byte[] result = gif.clone();
    for (int i = 0, from = data; i < 3 * COLORS; i++, from++) {
      if (i % 255 == 0) from++;  // the length of a block
      result[HEADER + i] = gif[from];
    }
    return result;
  }
}
