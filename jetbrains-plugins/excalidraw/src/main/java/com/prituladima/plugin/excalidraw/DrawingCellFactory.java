// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.excalidraw;

import com.intellij.jupyter.core.jupyter.helper.JupyterEditorExtensionsKt;
import com.intellij.notebooks.jupyter.core.jupyter.CellType;
import com.intellij.notebooks.visualization.EditorCellInputFactory;
import com.intellij.notebooks.visualization.ui.EditorCell;
import com.intellij.notebooks.visualization.ui.EditorCellViewComponent;
import com.intellij.openapi.editor.EditorKind;
import org.jetbrains.annotations.NotNull;

/** Shows Markdown cells that hold a drawing as the drawing. In diffs they stay text, as all Markdown cells do. */
public final class DrawingCellFactory implements EditorCellInputFactory {

  @Override
  public boolean supports(@NotNull EditorCell cell) {
    return cell.getType() == CellType.MARKDOWN
           && cell.getEditor().getEditorKind() != EditorKind.DIFF
           && JupyterEditorExtensionsKt.isJupyter(cell.getEditor())
           && DrawingText.sceneIn(cell.getSource().get()) != null;
  }

  @Override
  public @NotNull EditorCellViewComponent createComponent(@NotNull EditorCell cell) {
    return DrawingCellView.create(cell);
  }
}
