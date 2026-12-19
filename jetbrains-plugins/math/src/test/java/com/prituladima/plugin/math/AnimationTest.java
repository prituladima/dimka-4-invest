// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnimationTest {
  private static final int RED = 0xFFFF0000, BLUE = 0xFF0000FF, WHITE = 0xFFFFFFFF;

  /** Written by web/test/gif.test.mjs: one pixel of 4 x 3 that moves and changes its colour. */
  private static String example() throws IOException {
    return Files.readString(Path.of("web/test/animation.gif.txt")).strip();
  }

  @Test
  void playsWhatThePageHasWritten() throws IOException {
    Animation animation = new Animation(Base64.getDecoder().decode(example()));
    List<Animation.Frame> frames = animation.frames();
    assertEquals(List.of(80, 160, 80), frames.stream().map(Animation.Frame::milliseconds).toList());
    BufferedImage picture = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
    int[] colors = animation.colors(Color.WHITE);
    animation.apply(frames.get(0), picture, colors);
    assertEquals(List.of(RED, WHITE, WHITE), List.of(picture.getRGB(0, 0), picture.getRGB(2, 1), picture.getRGB(3, 2)));
    animation.apply(frames.get(1), picture, colors);
    assertEquals(List.of(WHITE, BLUE, WHITE), List.of(picture.getRGB(0, 0), picture.getRGB(2, 1), picture.getRGB(3, 2)));
    animation.apply(frames.get(2), picture, colors);
    assertEquals(List.of(WHITE, WHITE, RED), List.of(picture.getRGB(0, 0), picture.getRGB(2, 1), picture.getRGB(3, 2)));
  }

  /** Against Java's own reader, with a picture that needs all codes of the packing. */
  @Test
  void unpacksWhatOthersUnpack() throws IOException {
    byte[] gif = Base64.getMimeDecoder().decode(Files.readString(Path.of("web/test/noise.gif.txt")));
    Animation animation = new Animation(gif);
    Animation.Frame frame = animation.frames().getFirst();
    BufferedImage picture = new BufferedImage(frame.width(), frame.height(), BufferedImage.TYPE_INT_RGB);
    animation.apply(frame, picture, animation.colors(Color.WHITE));
    BufferedImage expected = ImageIO.read(new ByteArrayInputStream(gif));
    int[] mine = picture.getRGB(0, 0, frame.width(), frame.height(), null, 0, frame.width());
    assertArrayEquals(expected.getRGB(0, 0, frame.width(), frame.height(), null, 0, frame.width()), mine);
  }

  @Test
  void hasColorsForDarkThemes() throws IOException {
    byte[] gif = Base64.getDecoder().decode(example());
    assertNotNull(Animation.withDarkColors(gif));
    assertFalse(Arrays.equals(gif, Animation.withDarkColors(gif)));
    assertNull(Animation.withDarkColors(Arrays.copyOf(gif, 900)));
    Picture picture = Picture.decode(example());
    assertNotNull(picture);
    assertNotNull(picture.animation());
    assertTrue(picture.hasDark());
    assertEquals(4, picture.width());
  }

  @Test
  void aDamagedFileIsAnError() throws IOException {
    byte[] gif = Base64.getDecoder().decode(example());
    assertThrows(IOException.class, () -> new Animation(Arrays.copyOf(gif, 700)).frames());
  }

  @Test
  void knowsScenesThatMove() {
    assertTrue(MathText.isPlaying("mode: 2d\nformula: a=1\n  playing: yes\n  slider: 0..1"));
    assertFalse(MathText.isPlaying("mode: 2d\ntext: playing: yes"));
    assertTrue(MathText.isPlaying("mode: 3d\nview 3d: turn=1 tilt=0.5 spin=0.8 scale=1\nformula: z=x"));
    assertFalse(MathText.isPlaying("mode: 2d\nview 3d: turn=1 tilt=0.5 spin=0.8 scale=1\nformula: y=x"));
  }
}
