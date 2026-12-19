// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.math;

import com.intellij.jupyter.core.editor.markdown.MarkdownEditorCell;
import com.intellij.jupyter.core.jupyter.helper.JupyterCellLinesExtensionsKt;
import com.intellij.jupyter.core.jupyter.helper.JupyterEditorExtensionsKt;
import com.intellij.jupyter.core.jupyter.helper.JupyterMarkdownHelperKt;
import com.intellij.jupyter.core.jupyter.nbformat.JupyterAttachment;
import com.intellij.jupyter.core.jupyter.nbformat.JupyterCell;
import com.intellij.jupyter.core.jupyter.nbformat.JupyterListenersKt;
import com.intellij.jupyter.core.jupyter.nbformat.JupyterNotebook;
import com.intellij.jupyter.core.jupyter.nbformat.MimeType;
import com.intellij.notebooks.ui.editor.actions.command.mode.NotebookEditorMode;
import com.intellij.notebooks.ui.editor.actions.command.mode.NotebookEditorModeKt;
import com.intellij.notebooks.visualization.NotebookCellLines;
import com.intellij.notebooks.visualization.UpdateContext;
import com.intellij.notebooks.visualization.ui.CustomFoldingEditorCellViewComponent;
import com.intellij.notebooks.visualization.ui.EditorCell;
import com.intellij.notebooks.visualization.ui.InputComponent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.CustomFoldRegion;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.FoldRegion;
import com.intellij.openapi.editor.impl.EditorImpl;
import com.intellij.openapi.util.TextRange;
import com.intellij.util.containers.ContainerUtil;
import com.intellij.util.ui.JBUI;
import kotlin.Unit;
import kotlin.ranges.IntRange;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.Rectangle;
import java.util.Map;

/**
 * A cell with formulas and a graph: a picture that becomes an editor when clicked and a picture again when another cell is
 * selected.
 * <p>
 * The editor is open when the Jupyter plugin's "rendered" flag of the Markdown cell is off, so its own actions work too:
 * Enter opens the selected cell, running it closes it.
 */
final class MathCellView extends CustomFoldingEditorCellViewComponent implements InputComponent {
  private static final Logger LOG = Logger.getInstance(MathCellView.class);
  /**
   * Pictures by scene. The IDE copies a cell's text but not its attachments; this finds the picture for the copy.
   * EDT only.
   */
  private static final Map<String, String> RECENT_PICTURES = ContainerUtil.createSoftValueMap();

  private final EditorCell cell;
  private final EditorImpl editor;
  private final MathPanel panel;
  /** The scene in the cell's text, as far as this view knows. */
  private @NotNull String scene;
  private boolean open;
  /** Nothing has changed the cell since the notebook was opened. */
  private boolean asLoaded = true;
  private boolean disposed;

  static MathCellView create(EditorCell cell) {
    MathCellView[] view = new MathCellView[1];
    view[0] = new MathCellView(cell, new MathPanel(cell.getEditor(), () -> view[0].clicked()));
    return view[0];
  }

  private MathCellView(EditorCell cell, MathPanel panel) {
    super(cell, panel);
    this.cell = cell;
    this.editor = cell.getEditor();
    this.panel = panel;
    String scene = MathText.sceneIn(cell.getSource().get());
    this.scene = scene == null ? MathText.EMPTY_SCENE : scene;
    showStoredPicture();

    MarkdownEditorCell markdown = JupyterMarkdownHelperKt.getMarkdownEditorCell(cell);
    if (markdown != null) {
      markdown.getRendered().afterChange(this, rendered -> {
        if (rendered) closeEditor();
        else openEditor();
        return Unit.INSTANCE;
      });
    }
    cell.isSelected().afterChange(this, selected -> {
      if (!selected) finish();
      return Unit.INSTANCE;
    });
  }

  // ---- opening and closing ---------------------------------------------------------------------------

  private void clicked() {
    requestCaret();  // selects the cell, which closes the one that is open
    if (JupyterMarkdownHelperKt.getMarkdownEditorCell(cell) == null) openEditor();
    else JupyterMarkdownHelperKt.setMarkdownRendered(cell, false);
  }

  /** Closes the editor, if it is open. */
  void finish() {
    JupyterMarkdownHelperKt.setMarkdownRendered(cell, true);
    closeEditor();
  }

  private void openEditor() {
    if (open || disposed) return;
    if (!MathBrowser.isSupported() || !editor.getDocument().isWritable() || cell.getNotebook().getReadOnly().get()) {
      ApplicationManager.getApplication().invokeLater(this::finish);
      return;
    }
    open = true;
    MathBrowser browser = MathBrowser.of(editor);
    panel.setFolded(false);
    Integer height = scene.equals(MathText.EMPTY_SCENE) ? Integer.valueOf(140)
                     : (scene.startsWith("mode: none") || scene.contains("\"mode\":\"none\"")) ? Integer.valueOf(panel.pictureHeight() + 60) : null;  // a first guess
    panel.showBrowser(browser.open(this, scene), height, this::scrollToEditor);
    panel.setStatus(null);
    boolean isOld = MathText.isSpace(scene) && !panel.hasDarkPicture();  // of a version before 0.7.1
    boolean isUnfinished = MathText.isPlaying(scene) && !panel.hasAnimation();  // the notebook was closed too early
    if (isOld || isUnfinished) browser.requestPicture(this, scene);
    // After the action that opened it, which switches to the edit mode and focuses the editor: typing would then go
    // to the cell's hidden text.
    ApplicationManager.getApplication().invokeLater(() -> {
      if (!open || editor.isDisposed()) return;
      NotebookEditorModeKt.setMode(editor, NotebookEditorMode.COMMAND);
      browser.requestFocus();
    });
  }

  /** The editor has measured the height it needs; null when it has a graph. */
  void heightChanged(@Nullable Integer height) {
    if (open) panel.setBrowserHeight(height, this::scrollToEditor);
  }

  private void scrollToEditor() {
    if (editor.isDisposed()) return;
    Rectangle cellBounds = calculateBounds();
    Rectangle visible = editor.getScrollingModel().getVisibleArea();
    int margin = JBUI.scale(12);
    int bottom = cellBounds.y + cellBounds.height + margin;
    if (cellBounds.y >= visible.y && bottom <= visible.y + visible.height) return;
    editor.getScrollingModel().scrollVertically(Math.min(cellBounds.y - margin, bottom - visible.height));
  }

  private void closeEditor() {
    if (!open) return;
    open = false;
    boolean focused = MathBrowser.of(editor).close(this);
    panel.hideBrowser();
    if (focused) editor.getContentComponent().requestFocusInWindow();
  }

  // ---- scene -> notebook -- ---------------------------------------------------------------------------

  /** The scene was edited. markdown is what other notebook viewers show, null for the picture. */
  void sceneChanged(@NotNull String newScene, @Nullable String markdown) {
    NotebookCellLines.Interval interval = disposed ? null : cell.getIntervalOrNull();
    if (interval == null) return;
    Document document = editor.getDocument();
    TextRange range = interval.getContentRange(document);
    String text = document.getText(range);
    if (MathText.sceneIn(text) == null) return;  // the cell was turned into something else
    scene = newScene;
    asLoaded = false;
    WriteCommandAction.runWriteCommandAction(editor.getProject(), "Edit Math", "com.prituladima.math." + System.identityHashCode(this), () ->
      document.replaceString(range.getStartOffset(), range.getEndOffset(), MathText.withScene(text, newScene, markdown)));
  }

  /** What the page is doing for this cell after it was closed, null when it is done. */
  void progress(@Nullable String text) {
    if (!disposed && !open) panel.setStatus(text);
  }

  /** The page has drawn the picture of the current scene, a PNG or an animated GIF; null when the scene is empty. */
  void pictureReady(@Nullable String base64Png) {
    if (disposed) return;
    panel.setPicture(base64Png == null ? null : Picture.decode(base64Png));
    if (base64Png == null) return;
    RECENT_PICTURES.put(scene, base64Png);
    storePicture(base64Png);
  }

  /** Attaches the picture to the cell, where other notebook viewers find it. */
  private void storePicture(String base64Png) {
    JupyterCell jupyterCell = JupyterCellLinesExtensionsKt.toJupyterCell(cell.getIntervalPointer(), editor);
    JupyterNotebook notebook = JupyterEditorExtensionsKt.getNotebookOrNull(editor);
    if (jupyterCell == null || notebook == null) return;
    // JupyterLab removes attachments that the text does not mention: opening the notebook here must not bring them back.
    if (asLoaded && !MathText.showsPicture(cell.getSource().get())) return;
    JupyterAttachment stored = jupyterCell.getAttachments().getAttachment(MathText.ATTACHMENT);
    if (stored != null && base64Png.equals(stored.getData())) return;
    MimeType kind = Picture.isGif(base64Png) ? MimeType.GIF : MimeType.IMAGE_PNG;
    jupyterCell.getAttachments().putAttachment(MathText.ATTACHMENT, kind, base64Png);
    removeOtherKinds(notebook, jupyterCell, MathText.ATTACHMENT, kind);
    JupyterListenersKt.notifyNotebookChanged(notebook);  // attachments are not in the document: this gets them saved
  }

  /**
   * Leaves only the kind that was stored last. Each kind has its own place under the name of an attachment, such as a PNG and
   * a GIF, and other notebook viewers show the first one. The IDE's classes can only add; the data behind them is of a library
   * that plugins must not use in 2026.2 and cannot see in 2026.3, so its classes are not mentioned here.
   */
  private static void removeOtherKinds(JupyterNotebook notebook, JupyterCell cell, String name, MimeType kind) {
    Integer index = cell.getIndex();
    if (index == null) return;
    try {
      Object node = JupyterNotebook.class.getMethod("getJson").invoke(notebook);
      for (Object step : new Object[]{"cells", index, "attachments", name}) {
        node = node.getClass().getMethod("path", step instanceof Integer ? int.class : String.class).invoke(node, step);
      }
      for (MimeType other : new MimeType[]{MimeType.IMAGE_PNG, MimeType.IMAGE_JPG, MimeType.GIF}) {
        boolean isThere = (boolean)node.getClass().getMethod("has", String.class).invoke(node, other.getMimeType());
        if (other != kind && isThere) node.getClass().getMethod("remove", String.class).invoke(node, other.getMimeType());
      }
    }
    catch (ReflectiveOperationException e) {
      LOG.warn("Cannot remove the picture before this one", e);
    }
  }

  // ---- notebook -> scene -- ---------------------------------------------------------------------------

  private void showStoredPicture() {
    if (scene.equals(MathText.EMPTY_SCENE)) return;
    JupyterCell jupyterCell = JupyterCellLinesExtensionsKt.toJupyterCell(cell.getIntervalPointer(), editor);
    JupyterAttachment stored = jupyterCell == null ? null : jupyterCell.getAttachments().getAttachment(MathText.ATTACHMENT);
    Picture picture = stored == null ? null : Picture.decode(stored.getData());
    if (picture == null) {
      ApplicationManager.getApplication().invokeLater(this::restorePicture);  // a new cell is not in the notebook yet
    }
    else {
      panel.setPicture(picture);
    }
  }

  private void restorePicture() {
    if (disposed || editor.isDisposed()) return;
    String recent = RECENT_PICTURES.get(scene);
    if (recent != null) pictureReady(recent);
    else if (scene.equals(MathText.EMPTY_SCENE)) panel.setPicture(null);
    else if (MathBrowser.isSupported()) MathBrowser.of(editor).requestPicture(this, scene);
  }

  /** The cell's text has changed: by this view, or by Undo, a reload from disk, ... */
  @Override
  public void updateInput(@NotNull UpdateContext context) {
    String current = MathText.sceneIn(cell.getSource().get());
    if (current == null || current.equals(scene)) return;
    scene = current;
    asLoaded = false;
    if (open) MathBrowser.of(editor).open(this, scene);
    ApplicationManager.getApplication().invokeLater(this::restorePicture);
  }

  // ---- the notebook editor's requests ----------------------------------------------------------------

  @Override
  public void requestCaret() {
    int line = cell.getInterval().getFirstContentLine();
    editor.getCaretModel().moveToOffset(editor.getDocument().getLineStartOffset(line));
  }

  @Override
  public void updateFolding(@NotNull UpdateContext context, boolean folded) {
    if (folded) finish();
    panel.setFolded(folded);
  }

  @Override
  public void updateCellFolding(@NotNull UpdateContext context) {
    // Folding the text again takes the browser out of the notebook and puts it back: it would lose the focus while typing.
    if (open && isTextFolded()) return;
    super.updateCellFolding(context);
  }

  private boolean isTextFolded() {
    IntRange lines = cell.getInterval().getLines();
    Document document = editor.getDocument();
    FoldRegion region = editor.getFoldingModel().getFoldRegion(document.getLineStartOffset(lines.getFirst()),
                                                               document.getLineEndOffset(lines.getLast()));
    return region instanceof CustomFoldRegion && region.isValid() && panel.isShowing();
  }

  @Override
  public void dispose() {
    disposed = true;
    if (!editor.isDisposed()) closeEditor();
    super.dispose();
  }
}
