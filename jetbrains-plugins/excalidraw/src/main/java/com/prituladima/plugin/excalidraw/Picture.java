// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.excalidraw;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;

/** The picture of a drawing: what its cell shows while the drawing is not being edited. */
final class Picture {
  /** Pixels per drawing unit. */
  private final double scale;
  private final BufferedImage light;
  private @Nullable BufferedImage dark;

  private Picture(BufferedImage light, @Nullable BufferedImage dark, double scale) {
    this.light = light;
    this.dark = dark;
    this.scale = scale;
  }

  /**
   * @param light the picture as a PNG or JPEG in Base64
   * @param dark  the same for dark themes; null when it can be made from the light one
   */
  static @Nullable Picture decode(@NotNull String light, @Nullable String dark, double scale) {
    BufferedImage image = read(light);
    return image == null ? null : new Picture(image, dark == null ? null : read(dark), scale);
  }

  private static @Nullable BufferedImage read(String base64) {
    try {
      return ImageIO.read(new ByteArrayInputStream(Base64.getMimeDecoder().decode(base64)));
    }
    catch (IOException | IllegalArgumentException e) {
      return null;
    }
  }

  double width() {
    return light.getWidth() / scale;
  }

  double height() {
    return light.getHeight() / scale;
  }

  @NotNull BufferedImage image(boolean onDarkBackground) {
    if (!onDarkBackground) return light;
    if (dark == null) dark = darken(light);
    return dark;
  }

  /** Excalidraw's dark theme, the CSS filter "invert(93%) hue-rotate(180deg)", so that the picture matches the canvas. */
  static BufferedImage darken(BufferedImage source) {
    int width = source.getWidth();
    int height = source.getHeight();
    BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
    int[] row = new int[width];
    for (int y = 0; y < height; y++) {
      source.getRGB(0, y, width, 1, row, 0, width);
      for (int x = 0; x < width; x++) {
        double r = invert(row[x] >> 16);
        double g = invert(row[x] >> 8);
        double b = invert(row[x]);
        row[x] = row[x] & 0xFF000000
                 | channel(-0.574 * r + 1.430 * g + 0.144 * b) << 16
                 | channel(0.426 * r + 0.430 * g + 0.144 * b) << 8
                 | channel(0.426 * r + 1.430 * g - 0.856 * b);
      }
      result.setRGB(0, y, width, 1, row, 0, width);
    }
    return result;
  }

  private static double invert(int channel) {
    return 0.93 * 255 - 0.86 * (channel & 0xFF);
  }

  private static int channel(double value) {
    return (int)Math.max(0, Math.min(255, Math.round(value)));
  }
}
