// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.diagnostic.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Timer;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;

/**
 * Plays the animation of a cell while the user can see it. Otherwise it has nothing in memory and no timer: a notebook can
 * have many of them. EDT only.
 */
final class AnimationPlayer {
  private static final Logger LOG = Logger.getInstance(AnimationPlayer.class);

  private final MathPanel panel;
  private final Timer timer = new Timer(0, e -> next());
  private @Nullable Animation animation;
  /** Null until they are decoded. */
  private @Nullable List<Animation.Frame> frames;
  private @Nullable BufferedImage shown;
  private int at;
  private int[] colors;
  private int background;
  /** One that cannot be read: its first picture is shown. */
  private @Nullable Animation broken;

  AnimationPlayer(MathPanel panel) {
    this.panel = panel;
    timer.setRepeats(false);
  }

  /** Called when the panel paints itself, so it can be seen. Returns what to show now, null for the first picture. */
  @Nullable BufferedImage picture(@NotNull Picture picture, @NotNull Color background) {
    Animation wanted = picture.animation();
    if (wanted == null || wanted == broken) return null;
    if (animation != wanted) start(wanted);
    if (frames == null) return null;
    if (shown == null || background.getRGB() != this.background) {
      this.background = background.getRGB();
      colors = wanted.colors(background);
      shown = new BufferedImage(picture.pixelWidth(), picture.pixelHeight(), BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i <= at; i++) Animation.apply(frames.get(i), shown, colors);
    }
    return shown;
  }

  private void start(Animation wanted) {
    stop();
    animation = wanted;
    ApplicationManager.getApplication().executeOnPooledThread(() -> {
      List<Animation.Frame> decoded = null;
      try {
        decoded = wanted.decode();
      }
      catch (IOException e) {
        LOG.warn("Cannot read the animation", e);
      }
      List<Animation.Frame> result = decoded;
      ApplicationManager.getApplication().invokeLater(() -> {
        if (animation != wanted) return;
        if (result == null || result.size() < 2) {
          stop();
          broken = wanted;
          return;
        }
        frames = result;
        wait(result.getFirst());
        panel.repaint();
      });
    });
  }

  private void wait(Animation.Frame frame) {
    timer.setInitialDelay(frame.milliseconds());
    timer.restart();
  }

  private void next() {
    if (frames == null) return;
    if (!panel.isPictureVisible()) {
      stop();  // painting starts it again
      return;
    }
    at = (at + 1) % frames.size();
    Animation.Frame frame = frames.get(at);
    if (shown != null) Animation.apply(frame, shown, colors);
    wait(frame);
    panel.repaint();
  }

  void stop() {
    timer.stop();
    animation = null;
    frames = null;
    shown = null;
    at = 0;
  }
}
