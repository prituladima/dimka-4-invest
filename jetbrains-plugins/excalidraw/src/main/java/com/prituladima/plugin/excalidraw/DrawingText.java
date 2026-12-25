// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.excalidraw;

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
 * A drawing as the text of a Markdown cell:
 * <pre>
 * &lt;!-- excalidraw
 * (the Excalidraw scene: the JSON of an .excalidraw file, see web/src/format.js)
 * --&gt;
 * ![Excalidraw drawing](attachment:excalidraw.png)
 *
 * (which plugin edits it)
 * </pre>
 * The scene is in the text, and not in the cell's metadata or attachments, because only the text survives everything
 * the IDE does to cells: copying, splitting, undoing a deletion. The picture and the line under it are
 * for other notebook viewers. The picture is a PNG because GitHub does not show attached SVGs.
 */
final class DrawingText {
  static final String ATTACHMENT = "excalidraw.png";
  /** The picture for dark themes, only of drawings with images: their colours cannot simply be turned around. */
  static final String DARK_ATTACHMENT = "excalidraw-dark.png";
  /** The scene of a drawing with nothing on it. */
  static final String EMPTY_SCENE = "";
  /** The cell text of a new drawing. */
  static final String EMPTY = "<!-- excalidraw -->";
  private static final String START = "<!-- excalidraw";
  private static final String END = "-->";

  private static final String PICTURE = "![Excalidraw drawing](attachment:" + ATTACHMENT + ")";
  static final String PLUGIN = "jetbrains_notebook_excalidraw";
  private static final String CAPTION =
    "<sub>Use the [JetBrains](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/excalidraw) or [JupyterLab](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/excalidraw) plugin to edit this drawing. It is free and open source.</sub>";
  /** The caption as this or an older version has written it. */
  private static final String ANY_CAPTION =
    "<sub>Use the (?:\\[" + PLUGIN + "]|\\[JetBrains]\\([^)\\s]*\\) or \\[JupyterLab])\\([^)\\s]*\\) plugin to edit this drawing[^<\\n]*</sub>";
  /** What this plugin has written after the scene. */
  private static final Pattern SHOWN = Pattern.compile("\\R" + Pattern.quote(PICTURE) + "(?:\\R\\R" + ANY_CAPTION + ")?");
  /** Near the beginning, where no text of the user can be. */
  private static final Pattern PICTURE_SCALE = Pattern.compile(
    "\\{\\s*\"type\":\\s*\"excalidraw\",\\s*\"version\":\\s*\\d+,\\s*\"source\":\\s*\"[^\"]*\",\\s*\"pictureScale\":\\s*(\\d+(?:\\.\\d+)?)");
  /** Images that are not SVGs, such as formulas are: Excalidraw turns the colours of those around like all others. */
  private static final Pattern IMAGE = Pattern.compile("\"mimeType\":\\s?\"image/(?!svg)");
  private static final int LINE_LENGTH = 120;
  /** Notebooks come from anywhere; a few KB of text must not unpack into gigabytes. */
  private static final int MAX_SCENE_BYTES = 64 * 1024 * 1024;

  private DrawingText() {
  }

  /**
   * The scene in a cell's text, {@link #EMPTY_SCENE} for an empty one, null when the cell is not a drawing. Only the beginning of
   * the scene is looked at: the page reads the rest, and does not open what it cannot read.
   */
  static @Nullable String sceneIn(@NotNull String cellText) {
    int start = sceneStart(cellText);
    if (start < 0) return null;
    String content = cellText.substring(start, cellText.indexOf(END, start)).strip();
    if (content.isEmpty()) return EMPTY_SCENE;
    return isText(content) ? content : unpack(content.replaceAll("\\s", ""));
  }

  /** Where the scene begins in a cell's text, or -1 when the cell is not a drawing. */
  private static int sceneStart(String cellText) {
    int start = 0;
    while (start < cellText.length() && Character.isWhitespace(cellText.charAt(start))) start++;
    if (!cellText.startsWith(START, start)) return -1;
    start += START.length();
    return start < cellText.length() && Character.isWhitespace(cellText.charAt(start)) && cellText.indexOf(END, start) >= 0 ? start : -1;
  }

  /** Whether it is a scene as text, and not one that an older version has packed. */
  private static boolean isText(String scene) {
    return scene.startsWith("{") && scene.substring(0, Math.min(60, scene.length())).contains("\"type\": \"excalidraw\"");
  }

  /** The cell's text with another scene; whatever follows the drawing in the cell stays. */
  static @NotNull String withScene(@NotNull String cellText, @NotNull String scene) {
    String rest = "";
    int start = sceneStart(cellText);
    if (start >= 0) {
      Matcher shown = SHOWN.matcher(cellText).region(cellText.indexOf(END, start) + END.length(), cellText.length());
      rest = cellText.substring(shown.lookingAt() ? shown.end() : shown.regionStart());
    }
    if (scene.equals(EMPTY_SCENE)) return EMPTY + rest;
    // The page writes no "-->" that would end the comment; if it ever does, the packed form is safe.
    String stored = isText(scene) && !scene.contains(END) ? scene : pack(scene);
    return START + "\n" + stored + "\n" + END + "\n" + PICTURE + "\n\n" + CAPTION + rest;
  }

  static boolean hasImages(@NotNull String scene) {
    return IMAGE.matcher(scene).find();
  }

  /** Pixels per drawing unit in the picture of a drawing, see pictureScale in web/src/main.jsx. */
  static double pictureScale(@NotNull String scene) {
    Matcher matcher = PICTURE_SCALE.matcher(scene);
    return matcher.lookingAt() ? Double.parseDouble(matcher.group(1)) : 2;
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
      return null;  // a comment that only looks like a drawing, or a damaged one: it stays a plain Markdown cell
    }
  }
}
