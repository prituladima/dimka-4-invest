// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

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

class MathTextTest {
  private static final String SCENE = "{\"mode\":\"2d\",\"rows\":[{\"latex\":\"y=\\\\sqrt{x}\"},{\"text\":\"--> #%% Привіт\"}]}";

  @Test
  void newCellIsEmpty() {
    assertEquals(MathText.EMPTY_SCENE, MathText.sceneIn(MathText.EMPTY));
  }

  @Test
  void sceneSurvivesTheRoundTrip() {
    String text = MathText.withScene(MathText.EMPTY, SCENE, null);
    assertEquals(SCENE, MathText.sceneIn(text));
    assertTrue(text.contains("\n![Math](attachment:math.png)\n\n<sub>Use the ["), text);
  }

  @Test
  void withoutAGraphTheFormulasAreText() {
    String text = MathText.withScene(MathText.EMPTY, SCENE, "Words\n\n$$\\sqrt{x}$$");
    assertEquals(SCENE, MathText.sceneIn(text));
    assertTrue(text.contains("-->\nWords\n\n$$\\sqrt{x}$$\n\n<sub>"), text);
    assertFalse(text.contains("attachment:"));
  }

  @Test
  void nothingInTheTextStartsAnotherCell() {
    String text = MathText.withScene(MathText.EMPTY, SCENE.repeat(200), "#%% md\n  #%%\n$$x$$");
    assertTrue(text.lines().noneMatch(line -> line.strip().startsWith("#")), text);
    assertEquals(text.indexOf("-->"), text.lastIndexOf("-->"));
  }

  @Test
  void editingReplacesTheSceneAndKeepsTheRestOfTheCell() {
    String text = MathText.withScene(MathText.EMPTY + "\n\nMy text", SCENE, "$$a$$\n\n$$b$$");
    assertTrue(text.endsWith("</sub>\n\nMy text"), text);
    String edited = MathText.withScene(text, "{}", null);
    assertEquals("{}", MathText.sceneIn(edited));
    assertFalse(edited.contains("$$"));
    assertTrue(edited.endsWith("</sub>\n\nMy text"), edited);
    assertEquals(MathText.EMPTY + "\n\nMy text", MathText.withScene(edited, MathText.EMPTY_SCENE, null));
  }

  @Test
  void cellsOfTheFirstVersionGetTheNewNameWhenEdited() {
    String old = (MathText.withScene(MathText.EMPTY, SCENE, null) + "\n\nMy text").replace("WYSIWYG", "WYSWYG");
    assertEquals(SCENE, MathText.sceneIn(old));
    String edited = MathText.withScene(old, "{}", null);
    assertFalse(edited.contains("WYSWYG"));
    assertTrue(edited.endsWith("</sub>\n\nMy text"), edited);
  }

  @Test
  void theCaptionSaysThatThePluginIsFreeAndReplacesTheOneBefore() {
    String text = MathText.withScene(MathText.EMPTY, SCENE, null);
    assertTrue(text.endsWith("plugin to edit this math. It is free and open source.</sub>"), text);
    String before = text.replace(". It is free and open source.", "") + "\n\nMy text";
    assertEquals(text + "\n\nMy text", MathText.withScene(before, SCENE, null));
  }

  @ParameterizedTest
  @ValueSource(strings = {
    "", "# Title", "Text <!-- math-cell -->", "<!-- math-cells -->", "<!-- math-cell is nice -->", "<!-- math-cell\nAAAA\n-->",
    "<!-- excalidraw -->", "<!-- excalidraw\neJyrrgUAAXUA+Q==\n-->"})
  void otherMarkdownIsNotAMathCell(String text) {
    assertNull(MathText.sceneIn(text));
  }

  @Test
  void aSceneIsReadableInTheNotebook() {
    String scene = "mode: 2d\nformula: y=\\sqrt{x}\n  color: #d0433b";
    String text = MathText.withScene(MathText.EMPTY, scene, null);
    assertTrue(text.startsWith("<!-- math-cell\n" + scene + "\n-->\n![Math]"), text);
    assertEquals(scene, MathText.sceneIn(text));
    String next = MathText.withScene(text + "\n\nMy text", scene + "\nformula: x=1", null);
    assertEquals(scene + "\nformula: x=1", MathText.sceneIn(next));
    assertTrue(next.endsWith("</sub>\n\nMy text"), next);
    assertEquals("mode: 2d\nformula: x-->1", MathText.sceneIn(MathText.withScene(text, "mode: 2d\nformula: x-->1", null)));
  }

  /** The extension for JupyterLab has the same test with the same cell: both have to write exactly this. */
  @Test
  void cellsWrittenByJupyterLabAreTheSame() throws IOException {
    String cell = Files.readString(Path.of("web/test/cell.md"));
    String scene = MathText.sceneIn(cell);
    assertNotNull(scene);
    assertEquals(cell, MathText.withScene(cell, scene, null));
    assertEquals(cell, MathText.withScene(MathText.EMPTY, scene, null));
  }

  @Test
  void knowsWhetherThePictureIsShown() {
    assertTrue(MathText.showsPicture(MathText.withScene(MathText.EMPTY, SCENE, null)));
    assertFalse(MathText.showsPicture(MathText.withScene(MathText.EMPTY, SCENE, "$$x$$")));
  }

  @Test
  void theLineOfOlderVersionsIsReplaced() throws IOException {
    String cell = Files.readString(Path.of("web/test/cell.md"));
    String old = cell.replaceFirst("<sub>.*", "<sub>Use the [jetbrains_notebook_math_WYSIWYG](https://github.com/prituladima/dimka-4-invest/tree/master/jetbrains-plugins/math) plugin to edit this math. It is free and open source.</sub>\n\nMy text");
    assertTrue(old.contains("[jetbrains_notebook_math_WYSIWYG]"), old);
    assertEquals(cell + "\n\nMy text", MathText.withScene(old, MathText.sceneIn(old), null));
  }
}
