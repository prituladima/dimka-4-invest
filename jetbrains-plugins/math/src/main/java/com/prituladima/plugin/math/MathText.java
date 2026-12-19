// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * A scene as the text of a Markdown cell:
 * <pre>
 * &lt;!-- math-cell
 * (the scene, see web/src/format.js)
 * --&gt;
 * (what other notebook viewers show: a picture of the graph, or the formulas between $$)
 *
 * (which plugin edits it)
 * </pre>
 * The scene is in the text, and not in the cell's metadata or attachments, because only the text survives everything
 * the IDE does to cells: copying, splitting, undoing a deletion. The picture is a PNG because GitHub does not show
 * attached SVGs; with a playing slider it is an animated GIF, under the same name so that the text does not depend on when
 * that is finished.
 */
final class MathText {
  static final String ATTACHMENT = "math.png";
  static final String START = "<!-- math-cell";
  /** The scene of a cell with nothing in it. */
  static final String EMPTY_SCENE = "";
  /** The cell text of a new scene. */
  static final String EMPTY = START + " -->";
  private static final String END = "-->";
  static final String PLUGIN = "jetbrains_notebook_math_WYSIWYG";

  private static final String PICTURE = "![Math](attachment:" + ATTACHMENT + ")";
  private static final String CAPTION =
    "<sub>Use the [JetBrains](https://github.com/prituladima/" + PLUGIN + ") or [JupyterLab](https://github.com/prituladima/jupyterlab_notebook_math) plugin to edit this math. It is free and open source.</sub>";
  /** The caption as this or an older version has written it; the first one had the name WYSWYG. */
  private static final Pattern ANY_CAPTION = Pattern.compile(
    "<sub>Use the (?:\\[jetbrains_notebook_math_WYSI?WYG]|\\[JetBrains]\\([^)\\s]*\\) or \\[JupyterLab])\\([^)\\s]*\\) plugin to edit this math[^<\\n]*</sub>");
  /** A line that would start another cell. */
  private static final Pattern CELL_MARKER = Pattern.compile("(?m)^(\\s*)#");
  /** See web/src/format.js. */
  private static final Pattern PLAYING = Pattern.compile("(?m)^  playing: yes$");
  private static final Pattern SPINNING = Pattern.compile("(?m)^view 3d: .*\\bspin=");
  private static final int LINE_LENGTH = 120;
  /** Notebooks come from anywhere; a few KB of text must not unpack into gigabytes. */
  private static final int MAX_SCENE_BYTES = 16 * 1024 * 1024;

  private MathText() {
  }

  /**
   * The scene in a cell's text, {@link #EMPTY_SCENE} for an empty one, null when the cell is not a Math cell. Only the beginning of
   * the scene is looked at: the page reads the rest, and does not open what it cannot read.
   */
  static @Nullable String sceneIn(@NotNull String cellText) {
    int start = sceneStart(cellText);
    if (start < 0) return null;
    String content = cellText.substring(start, cellText.indexOf(END, start)).strip();
    if (content.isEmpty()) return EMPTY_SCENE;
    return isText(content) ? content : unpack(content.replaceAll("\\s", ""));
  }

  /** Whether a scene has a 3D graph. */
  static boolean isSpace(@NotNull String scene) {
    return scene.startsWith("mode: 3d") || scene.startsWith("{") && scene.contains("\"mode\":\"3d\"");
  }

  /** Whether a slider of the scene or its 3D graph moves on its own: then the picture is an animation. */
  static boolean isPlaying(@NotNull String scene) {
    return PLAYING.matcher(scene).find() || scene.startsWith("mode: 3d") && SPINNING.matcher(scene).find();
  }

  /** Whether other notebook viewers show the attached picture, and not formulas. */
  static boolean showsPicture(@NotNull String cellText) {
    return cellText.contains(PICTURE);
  }

  /** Where the scene begins in a cell's text, or -1 when the cell is not a Math cell. */
  private static int sceneStart(String cellText) {
    int start = 0;
    while (start < cellText.length() && Character.isWhitespace(cellText.charAt(start))) start++;
    if (!cellText.startsWith(START, start)) return -1;
    start += START.length();
    return start < cellText.length() && Character.isWhitespace(cellText.charAt(start)) && cellText.indexOf(END, start) >= 0 ? start : -1;
  }

  /** Whether it is a scene as text, and not one that an older version has packed. */
  private static boolean isText(String scene) {
    return scene.startsWith("mode: ");
  }

  /**
   * The cell's text with another scene; whatever the user has written after the caption stays.
   *
   * @param markdown what other notebook viewers show, null for the attached picture
   */
  static @NotNull String withScene(@NotNull String cellText, @NotNull String scene, @Nullable String markdown) {
    String rest = "";
    int start = sceneStart(cellText);
    if (start >= 0) {
      int end = cellText.indexOf(END, start);
      Matcher caption = ANY_CAPTION.matcher(cellText);
      if (caption.find(end)) rest = cellText.substring(caption.end());
      else if (cellText.substring(start, end).isBlank()) rest = cellText.substring(end + END.length());
    }
    if (scene.equals(EMPTY_SCENE)) return EMPTY + rest;
    // The page writes no "-->" that would end the comment; if it ever does, the packed form is safe.
    String stored = isText(scene) && !scene.contains(END) ? scene : pack(scene);
    String shown = markdown == null ? PICTURE : CELL_MARKER.matcher(markdown).replaceAll("$1\\\\#");
    return START + "\n" + stored + "\n" + END + "\n" + shown + "\n\n" + CAPTION + rest;
  }

  private static String pack(String scene) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DeflaterOutputStream deflater = new DeflaterOutputStream(bytes)) {
      deflater.write(scene.getBytes(StandardCharsets.UTF_8));
    }
    catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return Base64.getMimeEncoder(LINE_LENGTH, new byte[]{'\n'}).encodeToString(bytes.toByteArray());
  }

  private static @Nullable String unpack(String data) {
    try (InputStream inflater = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(data)))) {
      byte[] scene = inflater.readNBytes(MAX_SCENE_BYTES + 1);
      return scene.length > MAX_SCENE_BYTES ? null : new String(scene, StandardCharsets.UTF_8);
    }
    catch (IOException | IllegalArgumentException e) {
      return null;  // a comment that only looks like a scene, or a damaged one: it stays a plain Markdown cell
    }
  }
}
