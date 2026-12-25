// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.excalidraw;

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

class DrawingTextTest {
  private static final String SCENE = "{\"type\":\"excalidraw\",\"elements\":[{\"text\":\"--> #%% Привіт 🎨\"}]}";

  @Test
  void newDrawingIsEmpty() {
    assertEquals(DrawingText.EMPTY_SCENE, DrawingText.sceneIn(DrawingText.EMPTY));
  }

  @Test
  void sceneSurvivesTheRoundTrip() {
    String text = DrawingText.withScene(DrawingText.EMPTY, SCENE);
    assertEquals(SCENE, DrawingText.sceneIn(text));
    assertTrue(text.contains("\n![Excalidraw drawing](attachment:excalidraw.png)\n\n<sub>Use the ["), text);
    assertTrue(text.endsWith("</sub>"), text);
  }

  @Test
  void drawingsSavedWithoutTheCaptionGetItWhenEdited() {
    String text = DrawingText.withScene(DrawingText.EMPTY, SCENE);
    String old = text.substring(0, text.indexOf("\n\n<sub>"));
    assertEquals(SCENE, DrawingText.sceneIn(old + "\n\nMy text"));
    assertEquals(text + "\n\nMy text", DrawingText.withScene(old + "\n\nMy text", SCENE));
  }

  @Test
  void textHasNoCellMarkersAndNoEarlyEndOfComment() {
    String text = DrawingText.withScene(DrawingText.EMPTY, SCENE.repeat(500));
    assertFalse(text.contains("#%%"));
    assertEquals(text.indexOf("-->"), text.lastIndexOf("-->"));
    assertTrue(text.substring(0, text.indexOf("-->")).lines().allMatch(line -> line.length() <= 120));
  }

  @Test
  void editingReplacesTheSceneAndKeepsTheRestOfTheCell() {
    String text = DrawingText.withScene(DrawingText.EMPTY + "\n\nA caption", SCENE);
    assertTrue(text.endsWith("\n\nA caption"), text);
    String edited = DrawingText.withScene(text, "{}");
    assertEquals("{}", DrawingText.sceneIn(edited));
    assertEquals(edited.indexOf("attachment:"), edited.lastIndexOf("attachment:"));
    assertEquals(edited.indexOf("<sub>"), edited.lastIndexOf("<sub>"));
    assertEquals(DrawingText.EMPTY + "\n\nA caption", DrawingText.withScene(edited, DrawingText.EMPTY_SCENE));
  }

  @Test
  void theCaptionSaysThatThePluginIsFreeAndReplacesTheOneBefore() {
    String text = DrawingText.withScene(DrawingText.EMPTY, SCENE);
    assertTrue(text.endsWith("plugin to edit this drawing. It is free and open source.</sub>"), text);
    String before = text.replace(". It is free and open source.", "") + "\n\nMy text";
    assertEquals(SCENE, DrawingText.sceneIn(before));
    assertEquals(text + "\n\nMy text", DrawingText.withScene(before, SCENE));
  }

  @Test
  void theScaleOfThePictureIsReadFromTheSceneOnly() {
    assertEquals(2, DrawingText.pictureScale(SCENE));
    assertEquals(0.75, DrawingText.pictureScale("{\"type\":\"excalidraw\",\"version\":2,\"source\":\"https://excalidraw.com\",\"pictureScale\":0.75,\"elements\":[]}"));
    assertEquals(2, DrawingText.pictureScale("{\"type\":\"excalidraw\",\"elements\":[{\"text\":\"\\\"pictureScale\\\":9\"}]}"));
    assertTrue(DrawingText.hasImages("{\"elements\":[{\"type\":\"image\"}],\"files\":{\"a\":{\"mimeType\":\"image/png\"}}}"));
    assertFalse(DrawingText.hasImages("{\"elements\":[{\"type\":\"image\"}],\"files\":{\"a\":{\"mimeType\":\"image/svg+xml\"}}}"));
    assertFalse(DrawingText.hasImages(SCENE));
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "", "# Title", "Text <!-- excalidraw -->", "<!-- excalidrawing -->",
    "<!-- excalidraw is nice -->", "<!-- excalidraw\nAAAA\n-->", "<!-- excalidraw\neJw"})
  void otherMarkdownIsNotADrawing(String text) {
    assertNull(DrawingText.sceneIn(text));
  }

  @Test
  void aDrawingIsReadableInTheNotebook() {
    String scene = "{\n  \"type\": \"excalidraw\",\n  \"version\": 2,\n  \"source\": \"https://excalidraw.com\",\n  \"pictureScale\": 0.5,\n  \"elements\": [\n    {\n      \"type\": \"image\"\n    }\n  ],\n  \"files\": {\n    \"a\": {\n      \"mimeType\": \"image/webp\"\n    }\n  }\n}";
    String text = DrawingText.withScene(DrawingText.EMPTY, scene);
    assertTrue(text.startsWith("<!-- excalidraw\n" + scene + "\n-->\n![Excalidraw drawing]"), text);
    assertEquals(scene, DrawingText.sceneIn(text));
    assertEquals(0.5, DrawingText.pictureScale(scene));
    assertTrue(DrawingText.hasImages(scene));
    assertEquals(text + "\n\nMy text", DrawingText.withScene(text + "\n\nMy text", scene));
  }

  /** The extension for JupyterLab has the same test with the same cell: both have to write exactly this. */
  @Test
  void cellsWrittenByJupyterLabAreTheSame() throws IOException {
    String cell = Files.readString(Path.of("web/test/cell.md"));
    String scene = DrawingText.sceneIn(cell);
    assertNotNull(scene);
    assertEquals(cell, DrawingText.withScene(cell, scene));
    assertEquals(cell, DrawingText.withScene(DrawingText.EMPTY, scene));
  }

  @Test
  void theLineOfOlderVersionsIsReplaced() throws IOException {
    String cell = Files.readString(Path.of("web/test/cell.md"));
    String old = cell.replaceFirst("<sub>.*", "<sub>Use the [jetbrains_notebook_excalidraw](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/excalidraw) plugin to edit this drawing. It is free and open source.</sub>\n\nMy text");
    assertTrue(old.contains("[jetbrains_notebook_excalidraw]"), old);
    assertEquals(cell + "\n\nMy text", DrawingText.withScene(old, DrawingText.sceneIn(old)));
  }
}
