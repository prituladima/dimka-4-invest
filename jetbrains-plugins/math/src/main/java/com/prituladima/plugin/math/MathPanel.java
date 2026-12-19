// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

import com.intellij.openapi.editor.impl.EditorImpl;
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
import java.awt.image.BufferedImage;
import java.util.Objects;

/** What a Math cell shows in place of its text: the picture, the editor while the cell is open, or a line of text. */
final class MathPanel extends JPanel {
  private static final String HINT = "Click to activate";
  /** Of the line with it below a picture. */
  private static final int HINT_HEIGHT = 22;

  private final EditorImpl editor;
  private @Nullable Picture picture;
  /** What is being done for this cell, shown in place of the hint. */
  private @Nullable String status;
  private final AnimationPlayer player = new AnimationPlayer(this);
  private @Nullable JComponent browser;
  private int browserHeight;
  private boolean folded;
  /** Runs once, when the browser has got a new size in the notebook. */
  private @Nullable Runnable onEditorShown;

  MathPanel(@NotNull EditorImpl editor, @NotNull Runnable onClick) {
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
        if (browser != null && onEditorShown != null && getHeight() == browserHeight) {
          Runnable shown = onEditorShown;
          onEditorShown = null;
          shown.run();
        }
      }
    });
  }

  void setStatus(@Nullable String status) {
    if (Objects.equals(this.status, status)) return;
    this.status = status;
    repaint();
  }

  void setPicture(@Nullable Picture picture) {
    this.picture = picture;
    player.stop();
    refresh();
  }

  void setFolded(boolean folded) {
    this.folded = folded;
    refresh();
  }

  /** Shows the browser with the height it needs; null is for a graph, which takes what it gets. */
  void showBrowser(@NotNull JComponent browser, @Nullable Integer height, @NotNull Runnable onShown) {
    this.browser = browser;
    onEditorShown = onShown;
    browserHeight = heightFor(height);
    add(browser, BorderLayout.CENTER);
    refresh();
  }

  void setBrowserHeight(@Nullable Integer height, @NotNull Runnable onShown) {
    int wanted = heightFor(height);
    if (browser == null || wanted == browserHeight) return;
    if (wanted > browserHeight) onEditorShown = onShown;
    browserHeight = wanted;
    refresh();
  }

  private int heightFor(@Nullable Integer wanted) {
    int visible = editor.getScrollingModel().getVisibleArea().height - JBUI.scale(30);
    int largest = Math.max(JBUI.scale(320), Math.min(JBUI.scale(672), visible));
    return wanted == null ? largest : Math.max(JBUI.scale(60), Math.min(largest, wanted));
  }

  boolean hasDarkPicture() {
    return picture != null && picture.hasDark();
  }

  boolean hasAnimation() {
    return picture != null && picture.animation() != null;
  }

  /** Whether the user can see the picture now. */
  boolean isPictureVisible() {
    return browser == null && !folded && picture != null && isShowing() && !getVisibleRect().isEmpty();
  }

  int pictureHeight() {
    return picture == null ? 0 : (int)Math.ceil(picture.height());
  }

  void hideBrowser() {
    if (browser == null) return;
    remove(browser);
    browser = null;
    onEditorShown = null;
    refresh();
  }

  /** Nothing in a notebook that cannot be changed: a click does not open anything there. */
  private String hint() {
    if (status != null) return status;
    return editor.getDocument().isWritable() ? HINT : "";
  }

  private void refresh() {
    revalidate();
    repaint();
  }

  @Override
  public Dimension getPreferredSize() {
    int width = getWidth() > 0 ? getWidth() : JBUI.scale(600);
    if (browser != null) return new Dimension(width, browserHeight);
    if (folded) return new Dimension(width, JBUI.scale(28));
    if (picture == null) return new Dimension(width, JBUI.scale(60));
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
    if (browser != null) return;
    if (folded || picture == null) {
      GraphicsUtil.setupAntialiasing(g);
      g.setFont(JBUI.Fonts.label());
      g.setColor(UIUtil.getContextHelpForeground());
      String text = folded ? "Math" : hint();
      FontMetrics metrics = g.getFontMetrics();
      int x = folded ? JBUI.scale(8) : (getWidth() - metrics.stringWidth(text)) / 2;
      g.drawString(text, x, (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
      return;
    }
    Graphics2D g2 = (Graphics2D)g.create();
    try {
      g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
      double scale = pictureScale(getWidth());
      BufferedImage moving = picture.animation() == null ? null : player.picture(picture, editor.getBackgroundColor());
      double pixels = scale * g2.getTransform().getScaleX() * picture.width() / picture.forTheme(editor.getBackgroundColor()).getWidth();
      g2.drawImage(moving != null ? moving : picture.forTheme(editor.getBackgroundColor(), pixels), 0, 0,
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
