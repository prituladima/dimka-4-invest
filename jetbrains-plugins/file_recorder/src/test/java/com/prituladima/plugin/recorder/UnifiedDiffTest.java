// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.recorder;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;

public class UnifiedDiffTest {
  @Test
  public void linesAreSplitAsInPython() {
    assertEquals(List.of(), UnifiedDiff.lines(""));
    assertEquals(List.of("a", "", "b"), UnifiedDiff.lines("a\n\nb\n"));
    assertEquals(List.of("a", "b", "c", "d"), UnifiedDiff.lines("a\r\nb\rc\fd"));
  }

  @Test
  public void looksLikeDifflib() {
    assertEquals(List.of("--- a", "+++ b", "@@ -0,0 +1,2 @@", "+x", "+y"), UnifiedDiff.between(List.of(), List.of("x", "y"), "a", "b"));
    assertEquals(List.of("--- a", "+++ b", "@@ -1 +0,0 @@", "-x"), UnifiedDiff.between(List.of("x"), List.of(), "a", "b"));
    assertEquals(List.of("--- a", "+++ b", "@@ -2,5 +2,5 @@", " 2", " 3", " 4", "-5", "+five", " 6"),
                 UnifiedDiff.between(List.of("1", "2", "3", "4", "5", "6"), List.of("1", "2", "3", "4", "five", "6"), "a", "b"));
    assertEquals(List.of("--- a", "+++ b"), UnifiedDiff.between(List.of("x"), List.of("x"), "a", "b"));
  }

  @Test
  public void applyingADiffGivesTheOtherText() {
    Random random = new Random(1);
    for (int i = 0; i < 3000; i++) {
      List<String> from = text(random), to = random.nextBoolean() ? text(random) : new ArrayList<>(from);
      for (int edits = random.nextInt(4); edits > 0 && !to.isEmpty(); edits--) to.set(random.nextInt(to.size()), "@@ -1 +1 @@");
      assertEquals(to, UnifiedDiff.apply(from, UnifiedDiff.between(from, to, "a", "b")));
    }
  }

  private static List<String> text(Random random) {
    List<String> lines = new ArrayList<>();
    for (int i = random.nextInt(40); i > 0; i--) lines.add(List.of("", "a", "- b", "+ c", "--- d", "  e").get(random.nextInt(6)));
    return lines;
  }
}
