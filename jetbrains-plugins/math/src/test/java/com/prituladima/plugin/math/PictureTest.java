// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PictureTest {
  private static BufferedImage picture(Color... pixels) {
    BufferedImage image = new BufferedImage(pixels.length, 1, BufferedImage.TYPE_INT_ARGB);
    for (int i = 0; i < pixels.length; i++) image.setRGB(i, 0, pixels[i].getRGB());
    return image;
  }

  @Test
  void whiteBecomesTheBackgroundOfTheEditor() {
    Color dark = new Color(0x1E1F22);
    Color cream = new Color(0xF7F3E8);
    assertEquals(dark.getRGB(), Picture.darken(picture(Color.WHITE), dark).getRGB(0, 0));
    assertEquals(cream.getRGB(), Picture.tint(picture(Color.WHITE), cream).getRGB(0, 0));
  }

  @Test
  void textIsLightOnDarkAndStaysDarkOnLight() {
    assertTrue(new Color(Picture.darken(picture(Color.BLACK), new Color(0x1E1F22)).getRGB(0, 0)).getGreen() > 240);
    assertEquals(Color.BLACK.getRGB(), Picture.tint(picture(Color.BLACK), new Color(0xF7F3E8)).getRGB(0, 0));
  }

  /** web/test/dark.test.mjs makes and reads the same file. */
  @Test
  void findsThePictureForDarkThemes() throws IOException {
    byte[] png = Base64.getMimeDecoder().decode(Files.readString(Path.of("web/test/dark.png.txt")).strip());
    assertEquals("dark", new String(Picture.darkPictureIn(png), StandardCharsets.UTF_8));
    assertEquals(1, ImageIO.read(new ByteArrayInputStream(png)).getWidth());
    assertNull(Picture.darkPictureIn(Arrays.copyOf(png, 60)));
    assertNull(Picture.darkPictureIn(new byte[0]));
  }

  @Test
  void halvingTakesTheMean() {
    BufferedImage stripes = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);
    for (int y = 0; y < 2; y++) for (int x = 0; x < 4; x += 2) stripes.setRGB(x, y, 0xFFFFFF);
    BufferedImage half = Picture.halve(stripes);
    assertEquals(2, half.getWidth());
    assertEquals(1, half.getHeight());
    assertEquals(128, half.getRGB(0, 0) & 0xFF, 2);
  }
}
