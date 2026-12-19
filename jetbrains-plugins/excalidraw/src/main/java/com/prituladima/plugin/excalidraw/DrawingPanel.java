// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.excalidraw;

import com.intellij.openapi.editor.impl.EditorImpl;
import com.intellij.ui.ColorUtil;
import com.intellij.ui.scale.JBUIScale;
import com.intellij.util.ui.GraphicsUtil;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** What a drawing cell shows in place of its text: the picture, the canvas while the drawing is open, or a line of text. */
final class DrawingPanel extends JPanel {
  private static final String HINT = "Click to activate";
  /** Of the line with it below a picture. */
  private static final int HINT_HEIGHT = 22;

  private final EditorImpl editor;
  private @Nullable Picture picture;
  private @Nullable JComponent canvas;
  private int canvasHeight;
  private boolean folded;
  /** Runs once, when the canvas has got its size in the notebook. */
  private @Nullable Runnable onCanvasShown;

  DrawingPanel(@NotNull EditorImpl editor, @NotNull Runnable onClick) {
    super(new BorderLayout());
    this.editor = editor;
    setOpaque(false);
    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    addMouseListener(new MouseAdapter() {
      @Override
      public void mousePressed(MouseEvent e) {
        if (e.getButton() == MouseEvent.BUTTON1 && !e.isPopupTrigger()) onClick.run();  // Ctrl+click on a Mac is the right button
      }
    });
    addComponentListener(new ComponentAdapter() {
      @Override
      public void componentResized(ComponentEvent e) {
        revalidate();  // the picture's height follows the width of the cell
        if (canvas != null && onCanvasShown != null && getHeight() == canvasHeight) {
          Runnable shown = onCanvasShown;
          onCanvasShown = null;
          shown.run();
        }
      }
    });
  }

  void setPicture(@Nullable Picture picture) {
    this.picture = picture;
    refresh();
  }

  void setFolded(boolean folded) {
    this.folded = folded;
    refresh();
  }

  void showCanvas(@NotNull JComponent canvas, @NotNull Runnable onShown) {
    this.canvas = canvas;
    onCanvasShown = onShown;
    int visible = editor.getScrollingModel().getVisibleArea().height - JBUI.scale(60);
    canvasHeight = Math.max(JBUI.scale(320), Math.min(JBUI.scale(560), visible));
    add(canvas, BorderLayout.CENTER);
    refresh();
  }

  void hideCanvas() {
    if (canvas == null) return;
    remove(canvas);
    canvas = null;
    onCanvasShown = null;
    refresh();
  }

  boolean isOnDarkBackground() {
    return ColorUtil.isDark(editor.getBackgroundColor());
  }

  /** Nothing in a notebook that cannot be changed: a click does not open anything there. */
  private String hint() {
    return editor.getDocument().isWritable() ? HINT : "";
  }

  private void refresh() {
    revalidate();
    repaint();
  }

  @Override
  public Dimension getPreferredSize() {
    int width = getWidth() > 0 ? getWidth() : JBUI.scale(600);
    if (canvas != null) return new Dimension(width, canvasHeight);
    if (folded) return new Dimension(width, JBUI.scale(28));
    if (picture == null) return new Dimension(width, JBUI.scale(120));
    return new Dimension(width, (int)Math.ceil(picture.height() * pictureScale(width)) + JBUI.scale(HINT_HEIGHT));
  }

  /** Pictures wider than the cell are shrunk to fit; small ones are not enlarged. */
  private double pictureScale(int width) {
    return picture == null ? 1 : Math.min(JBUIScale.scale(1f), width / picture.width());
  }

  @Override
  protected void paintComponent(Graphics g) {
    g.setColor(editor.getBackgroundColor());  // covers the cell's text selection
    g.fillRect(0, 0, getWidth(), getHeight());
    if (canvas != null) return;
    if (folded || picture == null) {
      GraphicsUtil.setupAntialiasing(g);
      g.setFont(JBUI.Fonts.label());
      g.setColor(UIUtil.getContextHelpForeground());
      String text = folded ? "Excalidraw drawing" : hint();
      FontMetrics metrics = g.getFontMetrics();
      int x = folded ? JBUI.scale(8) : (getWidth() - metrics.stringWidth(text)) / 2;
      g.drawString(text, x, (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
      return;
    }
    Graphics2D g2 = (Graphics2D)g.create();
    try {
      g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      double scale = pictureScale(getWidth());
      g2.drawImage(picture.image(isOnDarkBackground()), 0, 0,
                   (int)Math.round(picture.width() * scale), (int)Math.round(picture.height() * scale), null);
      GraphicsUtil.setupAntialiasing(g2);
      g2.setFont(JBUI.Fonts.smallFont());
      g2.setColor(UIUtil.getContextHelpForeground());
      FontMetrics metrics = g2.getFontMetrics();
      int line = JBUI.scale(HINT_HEIGHT);
      g2.drawString(hint(), JBUI.scale(4), getHeight() - line + (line - metrics.getHeight()) / 2 + metrics.getAscent());
    }
    finally {
      g2.dispose();
    }
  }
}
