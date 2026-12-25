// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.graph;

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
 * &lt;!-- graph-cell
 * (the scene, see web/src/format.js)
 * --&gt;
 * (a picture of the graph, for other notebook viewers)
 *
 * (which plugin edits it)
 * </pre>
 * The scene is in the text, and not in the cell's metadata or attachments, because only the text survives everything
 * the IDE does to cells: copying, splitting, undoing a deletion. The picture is a PNG because GitHub does not show
 * attached SVGs.
 */
final class GraphText {
  static final String ATTACHMENT = "graph.png";
  static final String START = "<!-- graph-cell";
  /** The scene of a cell with nothing in it. */
  static final String EMPTY_SCENE = "";
  /** The cell text of a new scene. */
  static final String EMPTY = START + " -->";
  private static final String END = "-->";
  static final String PLUGIN = "jetbrains_notebook_graph";

  private static final String PICTURE = "![Graph](attachment:" + ATTACHMENT + ")";
  private static final String CAPTION =
    "<sub>Use the [JetBrains](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/graph) or [JupyterLab](https://github.com/prituladima/dimka-4-invest/tree/master/notebook-plugins/graph) plugin to edit this graph. It is free and open source.</sub>";
  /** The caption as this or another version has written it. */
  private static final Pattern ANY_CAPTION = Pattern.compile(
    "<sub>Use the (?:\\[" + PLUGIN + "]|\\[JetBrains]\\([^)\\s]*\\) or \\[JupyterLab])\\([^)\\s]*\\) plugin to edit this graph[^<\\n]*</sub>");
  private static final int LINE_LENGTH = 120;
  /** Notebooks come from anywhere; a few KB of text must not unpack into gigabytes. */
  private static final int MAX_SCENE_BYTES = 16 * 1024 * 1024;

  private GraphText() {
  }

  /**
   * The scene in a cell's text, {@link #EMPTY_SCENE} for an empty one, null when the cell is not a Graph cell. Only the beginning of
   * the scene is looked at: the page reads the rest, and does not open what it cannot read.
   */
  static @Nullable String sceneIn(@NotNull String cellText) {
    int start = sceneStart(cellText);
    if (start < 0) return null;
    String content = cellText.substring(start, cellText.indexOf(END, start)).strip();
    if (content.isEmpty()) return EMPTY_SCENE;
    return isText(content) ? content : unpack(content.replaceAll("\\s", ""));
  }

  /** Where the scene begins in a cell's text, or -1 when the cell is not a Graph cell. */
  private static int sceneStart(String cellText) {
    int start = 0;
    while (start < cellText.length() && Character.isWhitespace(cellText.charAt(start))) start++;
    if (!cellText.startsWith(START, start)) return -1;
    start += START.length();
    return start < cellText.length() && Character.isWhitespace(cellText.charAt(start)) && cellText.indexOf(END, start) >= 0 ? start : -1;
  }

  /** Whether it is a scene as text, and not one that an older version has packed. */
  private static boolean isText(String scene) {
    return scene.startsWith("directed") || scene.startsWith("undirected");
  }

  /** The cell's text with another scene; whatever the user has written after the caption stays. */
  static @NotNull String withScene(@NotNull String cellText, @NotNull String scene) {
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
    return START + "\n" + stored + "\n" + END + "\n" + PICTURE + "\n\n" + CAPTION + rest;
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
