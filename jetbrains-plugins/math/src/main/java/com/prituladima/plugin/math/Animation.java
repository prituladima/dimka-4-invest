// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

import com.intellij.ui.ColorUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** An animated GIF as web/src/gif.js writes it: 256 colours for all pictures, and in each only what has changed since the one before. */
final class Animation {
  private static final int HEADER = 13;
  private static final int COLORS = 256;
  /** The number that means "as before". */
  private static final int SAME = 255;
  /** Where the part with the colours for dark themes is: after how often it is repeated. */
  private static final int DARK_PART = HEADER + 3 * COLORS + 19;
  private static final byte[] DARK_NAME = "MATHDARK1.0".getBytes(StandardCharsets.US_ASCII);

  /** What changes: numbers of colours in a part of the picture, and how long it is shown then. */
  record Frame(int x, int y, int width, int height, byte[] indices, int milliseconds) {
  }

  private final byte[] gif;

  Animation(byte[] gif) {
    this.gif = gif;
  }

  /** Takes a while, and tens of megabytes: not for the EDT, and only for what can be seen. */
  @NotNull List<Frame> decode() throws IOException {
    ImageReader reader = ImageIO.getImageReadersByFormatName("gif").next();
    try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(gif))) {
      reader.setInput(input);
      List<Frame> frames = new ArrayList<>();
      for (int i = 0, count = reader.getNumImages(true); i < count; i++) {
        BufferedImage image = reader.read(i);
        if (!(image.getRaster().getDataBuffer() instanceof DataBufferByte data) || data.getData().length != image.getWidth() * image.getHeight()) {
          throw new IOException("Not a GIF of this plugin");
        }
        Node tree = reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
        frames.add(new Frame(number(tree, "ImageDescriptor", "imageLeftPosition"), number(tree, "ImageDescriptor", "imageTopPosition"),
                             image.getWidth(), image.getHeight(), data.getData(), 10 * Math.max(2, number(tree, "GraphicControlExtension", "delayTime"))));
      }
      return frames;
    }
    catch (RuntimeException e) {
      throw new IOException(e);  // of a damaged file
    }
    finally {
      reader.dispose();
    }
  }

  private static int number(Node tree, String element, String attribute) {
    for (Node node = tree.getFirstChild(); node != null; node = node.getNextSibling()) {
      if (!node.getNodeName().equals(element)) continue;
      NamedNodeMap attributes = node.getAttributes();
      return Integer.parseInt(attributes.getNamedItem(attribute).getNodeValue());
    }
    return 0;
  }

  /** The colours as they are to be shown in an editor with that background. */
  int[] colors(@NotNull Color background) {
    byte[] dark = ColorUtil.isDark(background) ? withDarkColors(gif) : null;
    byte[] file = dark == null ? gif : dark;
    int[] colors = new int[COLORS];
    for (int i = 0, at = HEADER; i < COLORS; i++, at += 3) colors[i] = (file[at] & 0xFF) << 16 | (file[at + 1] & 0xFF) << 8 | file[at + 2] & 0xFF;
    return Picture.colorsForTheme(colors, background);
  }

  /** Draws what changes into the picture before; the picture is TYPE_INT_RGB. */
  static void apply(@NotNull Frame frame, @NotNull BufferedImage picture, int[] colors) {
    int[] pixels = ((DataBufferInt)picture.getRaster().getDataBuffer()).getData();
    int width = Math.min(frame.width, picture.getWidth() - frame.x);
    int height = Math.min(frame.height, picture.getHeight() - frame.y);
    for (int y = 0; y < height; y++) {
      int from = y * frame.width;
      int to = (frame.y + y) * picture.getWidth() + frame.x;
      for (int x = 0; x < width; x++, from++, to++) {
        int index = frame.indices[from] & 0xFF;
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
