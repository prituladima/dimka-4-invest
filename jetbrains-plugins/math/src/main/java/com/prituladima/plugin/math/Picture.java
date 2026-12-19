// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

import com.intellij.ui.ColorUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/** The picture of a scene: what its cell shows while it is not being edited. */
final class Picture {
  /** Pixels per unit of length, see SCALE in web/src/picture.js. */
  private static final double SCALE = 2;
  private static final double ANIMATION_SCALE = 1.5;
  /** The name "daRk" of a part of a PNG. */
  private static final int DARK_PART = 'd' << 24 | 'a' << 16 | 'R' << 8 | 'k';

  private final BufferedImage light;
  /** The same for dark themes, of 3D graphs: there the colours of surfaces stay, see web/src/dark.js. Null for others. */
  private final @Nullable BufferedImage dark;
  private @Nullable BufferedImage themed;
  private int themedFor;
  private final Map<Integer, BufferedImage> halves = new HashMap<>();
  private @Nullable BufferedImage halvesOf;

  /** With these the first picture of it is in light and dark. */
  private final @Nullable Animation animation;

  private Picture(BufferedImage light, @Nullable BufferedImage dark, @Nullable Animation animation) {
    this.light = light;
    this.dark = dark;
    this.animation = animation;
  }

  static boolean isGif(@NotNull String base64) {
    return base64.startsWith("R0lG");
  }

  static @Nullable Picture decode(@NotNull String base64Png) {
    try {
      byte[] png = Base64.getMimeDecoder().decode(base64Png);
      BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
      if (image == null) return null;
      boolean isGif = isGif(base64Png);
      byte[] dark = isGif ? Animation.withDarkColors(png) : darkPictureIn(png);
      return new Picture(image, dark == null ? null : ImageIO.read(new ByteArrayInputStream(dark)), isGif ? new Animation(png) : null);
    }
    catch (IOException | IllegalArgumentException e) {
      return null;
    }
  }

  /** Whether it is of a version that has one for dark themes; only 3D graphs have it. */
  boolean hasDark() {
    return dark != null;
  }

  /** The picture for dark themes inside a PNG, see web/src/png.js. */
  static byte @Nullable [] darkPictureIn(byte[] png) {
    ByteBuffer bytes = ByteBuffer.wrap(png);
    for (int at = 8; at + 12 <= png.length; ) {
      int length = bytes.getInt(at);
      if (length < 0 || length > png.length - at - 12) return null;
      if (bytes.getInt(at + 4) == DARK_PART) return Arrays.copyOfRange(png, at + 8, at + 8 + length);
      at += length + 12;
    }
    return null;
  }

  /** The moving picture, null when it does not move. */
  @Nullable Animation animation() {
    return animation;
  }

  int pixelWidth() {
    return light.getWidth();
  }

  int pixelHeight() {
    return light.getHeight();
  }

  double width() {
    return light.getWidth() / (animation == null ? SCALE : ANIMATION_SCALE);
  }

  double height() {
    return light.getHeight() / (animation == null ? SCALE : ANIMATION_SCALE);
  }

  /** What {@link #forTheme(Color)} does, to the 256 colours of an animation. */
  static int[] colorsForTheme(int[] colors, @NotNull Color background) {
    BufferedImage row = new BufferedImage(colors.length, 1, BufferedImage.TYPE_INT_RGB);
    row.setRGB(0, 0, colors.length, 1, colors, 0, colors.length);
    BufferedImage themed = ColorUtil.isDark(background) ? darken(row, background) : tint(row, background);
    return themed.getRGB(0, 0, colors.length, 1, null, 0, colors.length);
  }

  /**
   * The picture in the colours of the editor: its background in place of the white, and the colours turned around when that
   * is dark. The same as what style.css does to the page.
   */
  @NotNull BufferedImage forTheme(@NotNull Color background) {
    int rgb = background.getRGB();  // not the object: the IDE's colours change with its theme
    if (rgb == Color.WHITE.getRGB()) return light;
    if (themed == null || rgb != themedFor) {
      themed = ColorUtil.isDark(background) ? darken(dark == null ? light : dark, background) : tint(light, background);
      themedFor = rgb;
    }
    return themed;
  }

  /**
   * The picture for drawing at {@code scale} pixels of the screen for each of its own. Drawing an image at less than half of
   * its size skips pixels, which makes lines uneven; so it is halved before as often as needed.
   */
  @NotNull BufferedImage forTheme(@NotNull Color background, double scale) {
    BufferedImage image = forTheme(background);
    if (image != halvesOf) {
      halves.clear();
      halvesOf = image;
    }
    int times = 0;
    for (double s = scale; s < 0.499 && times < 4; s *= 2) times++;
    for (int i = 1; i <= times; i++) {
      BufferedImage larger = image;
      image = halves.computeIfAbsent(i, ignored -> halve(larger));
    }
    return image;
  }

  /** Every pixel is the mean of four. */
  static BufferedImage halve(BufferedImage source) {
    int width = Math.max(1, source.getWidth() / 2);
    int height = Math.max(1, source.getHeight() / 2);
    BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = result.createGraphics();
    try {
      g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      g.drawImage(source, 0, 0, width, height, null);
    }
    finally {
      g.dispose();
    }
    return result;
  }

  /** CSS: filter: invert(1) hue-rotate(180deg); mix-blend-mode: screen. */
  static BufferedImage darken(BufferedImage source, Color background) {
    int back = background.getRGB();
    return map(source, pixel -> {
      double r = 255 - (pixel >> 16 & 0xFF);
      double g = 255 - (pixel >> 8 & 0xFF);
      double b = 255 - (pixel & 0xFF);
      return screen(-0.574 * r + 1.430 * g + 0.144 * b, back >> 16 & 0xFF) << 16
             | screen(0.426 * r + 0.430 * g + 0.144 * b, back >> 8 & 0xFF) << 8
             | screen(0.426 * r + 1.430 * g - 0.856 * b, back & 0xFF);
    });
  }

  /** CSS: mix-blend-mode: multiply. */
  static BufferedImage tint(BufferedImage source, Color background) {
    int back = background.getRGB();
    return map(source, pixel -> multiply(pixel >> 16 & 0xFF, back >> 16 & 0xFF) << 16
                                | multiply(pixel >> 8 & 0xFF, back >> 8 & 0xFF) << 8
                                | multiply(pixel & 0xFF, back & 0xFF));
  }

  private static BufferedImage map(BufferedImage source, IntUnaryOperator colour) {
    int width = source.getWidth();
    int height = source.getHeight();
    BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    int[] row = new int[width];
    for (int y = 0; y < height; y++) {
      source.getRGB(0, y, width, 1, row, 0, width);
      for (int x = 0; x < width; x++) row[x] = colour.applyAsInt(row[x]);
      result.setRGB(0, y, width, 1, row, 0, width);
    }
    return result;
  }

  private static int screen(double value, int background) {
    double v = Math.max(0, Math.min(255, value));
    return (int)Math.round(255 - (255 - v) * (255 - background) / 255);
  }

  private static int multiply(int value, int background) {
    return Math.round(value * background / 255f);
  }
}
