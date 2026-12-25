// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.excalidraw;

import com.intellij.codeInspection.InspectionSuppressor;
import com.intellij.codeInspection.SuppressQuickFix;
import com.intellij.psi.PsiElement;
import com.intellij.psi.PsiFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * No warnings about the text of drawings, which nobody sees or writes: the IDE takes "attachment:excalidraw.png" for a
 * missing file, and the scene and the plugin's name for misspelled words.
 */
public final class DrawingInspectionSuppressor implements InspectionSuppressor {
  private static final int MAX_LINK_LENGTH = 200;

  @Override
  public boolean isSuppressedFor(@NotNull PsiElement element, @NotNull String toolId) {
    for (PsiElement e = element; e != null && !(e instanceof PsiFile); e = e.getParent()) {
      if (e.getTextLength() <= MAX_LINK_LENGTH) {
        String text = e.getText();
        if (text.contains("attachment:" + DrawingText.ATTACHMENT) || text.contains(DrawingText.PLUGIN) || text.contains("/jetbrains-plugins/excalidraw)")) return true;
      }
      if (e.getText().startsWith("<!-- excalidraw")) return true;
    }
    return false;
  }

  @Override
  public SuppressQuickFix @NotNull [] getSuppressActions(@Nullable PsiElement element, @NotNull String toolId) {
    return SuppressQuickFix.EMPTY_ARRAY;
  }
}
