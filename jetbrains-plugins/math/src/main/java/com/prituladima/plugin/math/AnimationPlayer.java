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
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.util.List;

/**
 * Plays the animation of a cell while the user can see it. Otherwise it has nothing in memory and no timer: a notebook can
 * have many of them. The next picture is made in the background while the one before is shown.
 */
final class AnimationPlayer {
  private static final Logger LOG = Logger.getInstance(AnimationPlayer.class);
  /** When a picture is not ready in time. */
  private static final int SOON_MS = 3;
  /** Pictures that are later than this are not caught up with. */
  private static final int LATE_MS = 100;

  /** One showing of an animation, from when it is seen until it is not, or the colours change. */
  private static final class Show {
    final Animation animation;
    final int background;
    final int[] colors;
    final int width;
    final int height;
    List<Animation.Frame> frames;
    /** On the screen, and the one that is being made. */
    BufferedImage shown;
    BufferedImage next;
    int at;
    long due;
    /** Whether next is finished; what is above is of the EDT until a task is started, and then again when this is true. */
    volatile boolean isReady;

    Show(Animation animation, Picture picture, Color background) {
      this.animation = animation;
      this.background = background.getRGB();
      colors = animation.colors(background);
      width = picture.pixelWidth();
      height = picture.pixelHeight();
    }
  }

  private final MathPanel panel;
  private final Timer timer = new Timer(0, e -> tick());
  private @Nullable Show show;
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
    if (show == null || show.animation != wanted || show.background != background.getRGB()) start(new Show(wanted, picture, background));
    return show == null ? null : show.shown;
  }

  private void start(Show started) {
    stop();
    show = started;
    ApplicationManager.getApplication().executeOnPooledThread(() -> {
      boolean canPlay = false;
      try {
        started.frames = started.animation.frames();
        canPlay = started.frames.size() > 1;
        if (canPlay) {
          started.shown = newPicture(started);
          started.next = newPicture(started);
          started.animation.apply(started.frames.getFirst(), started.shown, started.colors);
        }
      }
      catch (IOException | RuntimeException e) {
        LOG.warn("Cannot read the animation", e);
        canPlay = false;
      }
      boolean isGood = canPlay;
      ApplicationManager.getApplication().invokeLater(() -> {
        if (show != started) return;
        if (!isGood) {
          stop();
          broken = started.animation;
          return;
        }
        started.due = System.nanoTime() / 1_000_000 + started.frames.getFirst().milliseconds();
        prepare(started);
        wait(started.frames.getFirst().milliseconds());
        panel.repaint();
      });
    });
  }

  private static BufferedImage newPicture(Show show) {
    return new BufferedImage(show.width, show.height, BufferedImage.TYPE_INT_RGB);
  }

  private static int[] pixels(BufferedImage picture) {
    return ((DataBufferInt)picture.getRaster().getDataBuffer()).getData();
  }

  private static void prepare(Show show) {
    show.isReady = false;
    Animation.Frame frame = show.frames.get((show.at + 1) % show.frames.size());
    ApplicationManager.getApplication().executeOnPooledThread(() -> {
      System.arraycopy(pixels(show.shown), 0, pixels(show.next), 0, show.width * show.height);
      show.animation.apply(frame, show.next, show.colors);
      show.isReady = true;
    });
  }

  private void wait(int milliseconds) {
    timer.setInitialDelay(Math.max(1, milliseconds));
    timer.restart();
  }

  private void tick() {
    Show current = show;
    if (current == null) return;
    if (!panel.isPictureVisible()) {
      stop();  // painting starts it again
      return;
    }
    if (!current.isReady) {
      wait(SOON_MS);
      return;
    }
    BufferedImage before = current.shown;
    current.shown = current.next;
    current.next = before;
    current.at = (current.at + 1) % current.frames.size();
    panel.repaint();
    long now = System.nanoTime() / 1_000_000;
    current.due = Math.max(current.due, now - LATE_MS) + current.frames.get(current.at).milliseconds();
    prepare(current);
    wait((int)(current.due - now));
  }

  void stop() {
    timer.stop();
    show = null;
  }
}
