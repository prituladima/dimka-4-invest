// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.excalidraw;

import com.intellij.jupyter.core.core.api.actions.NotebookCellLinesEditHelper;
import com.intellij.jupyter.core.core.impl.actions.NotebookCellLinesEditorUtils;
import com.intellij.jupyter.core.core.impl.actions.insert.NotebookInsertCellAction;
import com.intellij.jupyter.core.core.impl.actions.insert.NotebookInsertCellActionKt;
import com.intellij.jupyter.core.jupyter.helper.JupyterMarkdownHelperKt;
import com.intellij.notebooks.jupyter.core.jupyter.CellType;
import com.intellij.notebooks.visualization.NotebookCellInlayManager;
import com.intellij.notebooks.visualization.NotebookCellLines;
import com.intellij.notebooks.visualization.NotebookCellSelectionModel;
import com.intellij.notebooks.visualization.NotebookCellSelectionModelProviderKt;
import com.intellij.notebooks.visualization.context.NotebookDataContext;
import com.intellij.notebooks.visualization.ui.EditorCell;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.editor.ScrollType;
import com.intellij.openapi.editor.impl.EditorImpl;
import kotlin.Unit;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Code | Markdown | SQL | <b>Excalidraw</b> under a cell: inserts a cell with an empty drawing and opens it.
 * The same as the Jupyter plugin's actions for the other cell types, which can only insert empty cells.
 */
public final class InsertDrawingCellAction extends NotebookInsertCellAction {

  public InsertDrawingCellAction() {
    super(CellType.MARKDOWN, null);
  }

  @Override
  public void actionPerformed(@NotNull AnActionEvent event) {
    NotebookDataContext context = NotebookDataContext.INSTANCE;
    EditorImpl editor = context.getNotebookEditor(event.getDataContext());
    if (editor == null) return;
    NotebookCellInlayManager cells = NotebookCellInlayManager.Companion.get(editor);
    NotebookCellLinesEditHelper helper = NotebookCellLinesEditHelper.Companion.getOrNull(editor);
    if (cells == null || helper == null) return;

    NotebookCellLines.Interval current = context.getSelectedCellInterval(event.getDataContext());
    int position = current == null ? cells.getCells().size() : current.getOrdinal();
    boolean above = Boolean.TRUE.equals(event.getData(context.getNOTEBOOK_CELL_INSERT_ABOVE()));
    if (current != null && !above) position++;

    String text = helper.makeCell(DrawingText.EMPTY, CellType.MARKDOWN, null);
    NotebookInsertCellActionKt.addNewCell(event, text, position, inserted -> {
      NotebookCellSelectionModel selection = NotebookCellSelectionModelProviderKt.getCellSelectionModel(editor);
      if (selection != null) selection.selectSingleCell(inserted);
      EditorCell cell = cells.getCell(inserted.getOrdinal());
      ApplicationManager.getApplication().invokeLater(() -> {
        if (editor.isDisposed() || cell.getIntervalOrNull() == null) return;
        NotebookCellLinesEditorUtils.INSTANCE.scrollTo(editor, cell.getInterval().getLines().getFirst(), ScrollType.MAKE_VISIBLE);
        JupyterMarkdownHelperKt.setMarkdownRendered(cell, false);  // opens the drawing, see DrawingCellView
      });
      return Unit.INSTANCE;
    });
    updateAffectedCells(editor, List.of(position - 1, position));
  }
}
