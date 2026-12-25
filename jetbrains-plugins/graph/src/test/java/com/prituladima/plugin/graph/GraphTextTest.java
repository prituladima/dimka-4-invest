// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.graph;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GraphTextTest {
  private static final String SCENE = "{\"text\":\"1 2 10\\n--> #%% \u041a\u0438\u0457\u0432\",\"directed\":true}";

  @Test
  void newCellIsEmpty() {
    assertEquals(GraphText.EMPTY_SCENE, GraphText.sceneIn(GraphText.EMPTY));
  }

  @Test
  void sceneSurvivesTheRoundTrip() {
    String text = GraphText.withScene(GraphText.EMPTY, SCENE.repeat(1));
    assertEquals(SCENE, GraphText.sceneIn(text));
    assertTrue(text.contains("\n![Graph](attachment:graph.png)\n\n<sub>Use the ["), text);
    assertTrue(text.endsWith("plugin to edit this graph. It is free and open source.</sub>"), text);
    assertTrue(text.lines().noneMatch(line -> line.strip().startsWith("#")), text);
    assertEquals(text.indexOf("-->"), text.lastIndexOf("-->"));
  }

  @Test
  void editingReplacesTheSceneAndKeepsTheRestOfTheCell() {
    String text = GraphText.withScene(GraphText.EMPTY + "\n\nMy text", SCENE);
    String edited = GraphText.withScene(text, "{}");
    assertEquals("{}", GraphText.sceneIn(edited));
    assertEquals(edited.indexOf("<sub>"), edited.lastIndexOf("<sub>"));
    assertTrue(edited.endsWith("</sub>\n\nMy text"), edited);
    assertEquals(GraphText.EMPTY + "\n\nMy text", GraphText.withScene(edited, GraphText.EMPTY_SCENE));
    assertFalse(GraphText.withScene(edited, GraphText.EMPTY_SCENE).contains("attachment"));
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "", "# Title", "Text <!-- graph-cell -->", "<!-- graph-cells -->", "<!-- graph-cell is nice -->", "<!-- graph-cell\nAAAA\n-->",
    "<!-- excalidraw -->", "<!-- math-cell -->"})
  void otherMarkdownIsNotAGraphCell(String text) {
    assertNull(GraphText.sceneIn(text));
  }

  @Test
  void aGraphIsReadableInTheNotebook() {
    String scene = "directed\ngraph:\n  1 2 10\n  2 3\nplaces:\n  1 0 0 pinned";
    String text = GraphText.withScene(GraphText.EMPTY, scene);
    assertTrue(text.startsWith("<!-- graph-cell\n" + scene + "\n-->\n![Graph]"), text);
    assertEquals(scene, GraphText.sceneIn(text));
  }

  /** The extension for JupyterLab has the same test with the same cell: both have to write exactly this. */
  @Test
  void cellsWrittenByJupyterLabAreTheSame() throws IOException {
    String cell = Files.readString(Path.of("web/test/cell.md"));
    String scene = GraphText.sceneIn(cell);
    assertNotNull(scene);
    assertEquals(cell, GraphText.withScene(cell, scene));
    assertEquals(cell, GraphText.withScene(GraphText.EMPTY, scene));
  }

  @Test
  void theLineOfOlderVersionsIsReplaced() throws IOException {
    String cell = Files.readString(Path.of("web/test/cell.md"));
    String old = cell.replaceFirst("<sub>.*", "<sub>Use the [jetbrains_notebook_graph](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/graph) plugin to edit this graph. It is free and open source.</sub>\n\nMy text");
    assertTrue(old.contains("[jetbrains_notebook_graph]"), old);
    assertEquals(cell + "\n\nMy text", GraphText.withScene(old, GraphText.sceneIn(old)));
  }
}
