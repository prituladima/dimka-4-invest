// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

import com.intellij.codeInspection.InspectionSuppressor;
import com.intellij.codeInspection.SuppressQuickFix;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * No warnings about the text of Math cells, which nobody sees or writes: the IDE takes "attachment:math.png" for a missing
 * file, and the scene and the formulas for misspelled words.
 */
public final class MathInspectionSuppressor implements InspectionSuppressor {
  /** Enough for the blocks of a cell, each followed by a line break. */
  private static final int MAX_SIBLINGS = 200;

  @Override
  public boolean isSuppressedFor(@NotNull PsiElement element, @NotNull String toolId) {
    for (PsiElement e = element; e != null && !(e instanceof PsiFile); e = e.getParent()) {
      PsiElement before = e;
      for (int i = 0; before != null && i < MAX_SIBLINGS; i++, before = before.getPrevSibling()) {
        if (startsWith(before, MathText.START)) return true;
        if (startsWith(before, "#%%")) return false;  // the start of the cell
      }
    }
    return false;
  }

  private static boolean startsWith(PsiElement element, String text) {
    return element.getTextLength() >= text.length() && element.getText().startsWith(text);
  }

  @Override
  public SuppressQuickFix @NotNull [] getSuppressActions(@Nullable PsiElement element, @NotNull String toolId) {
    return SuppressQuickFix.EMPTY_ARRAY;
  }
}
