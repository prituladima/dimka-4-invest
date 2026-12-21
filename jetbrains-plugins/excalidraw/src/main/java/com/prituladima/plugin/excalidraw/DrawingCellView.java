// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.excalidraw;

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
 * A cell with a drawing: a picture that becomes an Excalidraw canvas when clicked and a picture again when another
 * cell is selected.
 * <p>
 * The canvas is open when the Jupyter plugin's "rendered" flag of the Markdown cell is off, so its own actions work too:
 * Enter opens the selected drawing, running the cell closes it.
 */
final class DrawingCellView extends CustomFoldingEditorCellViewComponent implements InputComponent, DrawingBrowser.Drawing {
  private static final Logger LOG = Logger.getInstance(DrawingCellView.class);
  /**
   * Pictures by scene. The IDE copies a cell's text but not its attachments; this finds the picture for the copy.
   * EDT only.
   */
  private static final Map<String, Encoded> RECENT_PICTURES = ContainerUtil.createSoftValueMap();

  /** A picture in Base64, see {@link Picture#decode}. */
  private record Encoded(@NotNull String light, @Nullable String dark) {}

  private final EditorCell cell;
  private final EditorImpl editor;
  private final DrawingPanel panel;
  /** The scene in the cell's text, as far as this view knows. */
  private @NotNull String scene;
  private boolean open;
  /** Nothing has changed the cell since the notebook was opened. */
  private boolean asLoaded = true;
  private boolean disposed;

  static DrawingCellView create(EditorCell cell) {
    DrawingCellView[] view = new DrawingCellView[1];
    view[0] = new DrawingCellView(cell, new DrawingPanel(cell.getEditor(), () -> view[0].clicked()));
    return view[0];
  }

  private DrawingCellView(EditorCell cell, DrawingPanel panel) {
    super(cell, panel);
    this.cell = cell;
    this.editor = cell.getEditor();
    this.panel = panel;
    String scene = DrawingText.sceneIn(cell.getSource().get());
    this.scene = scene == null ? DrawingText.EMPTY_SCENE : scene;
    showStoredPicture();

    MarkdownEditorCell markdown = JupyterMarkdownHelperKt.getMarkdownEditorCell(cell);
    if (markdown != null) {
      markdown.getRendered().afterChange(this, rendered -> {
        if (rendered) closeCanvas();
        else openCanvas();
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
    requestCaret();  // selects the cell, which closes the drawing open in another one
    if (JupyterMarkdownHelperKt.getMarkdownEditorCell(cell) == null) openCanvas();
    else JupyterMarkdownHelperKt.setMarkdownRendered(cell, false);
  }

  /** Closes the canvas, if it is open. */
  @Override
  public void finish() {
    JupyterMarkdownHelperKt.setMarkdownRendered(cell, true);
    closeCanvas();
  }

  private void openCanvas() {
    if (open || disposed) return;
    if (!DrawingBrowser.isSupported() || !editor.getDocument().isWritable() || cell.getNotebook().getReadOnly().get()) {
      ApplicationManager.getApplication().invokeLater(this::finish);
      return;
    }
    open = true;
    DrawingBrowser browser = DrawingBrowser.of(editor);
    panel.setFolded(false);
    panel.showCanvas(browser.open(this, scene, panel.isOnDarkBackground()), this::scrollToCanvas);
    // After the action that opened it, which switches to the edit mode and focuses the editor: typing would then go
    // to the cell's hidden text.
    ApplicationManager.getApplication().invokeLater(() -> {
      if (!open || editor.isDisposed()) return;
      NotebookEditorModeKt.setMode(editor, NotebookEditorMode.COMMAND);
      browser.requestFocus();
    });
  }

  private void scrollToCanvas() {
    if (editor.isDisposed()) return;
    Rectangle cellBounds = calculateBounds();
    Rectangle visible = editor.getScrollingModel().getVisibleArea();
    int margin = JBUI.scale(12);
    int bottom = cellBounds.y + cellBounds.height + margin;
    if (cellBounds.y >= visible.y && bottom <= visible.y + visible.height) return;
    editor.getScrollingModel().scrollVertically(Math.min(cellBounds.y - margin, bottom - visible.height));
  }

  private void closeCanvas() {
    if (!open) return;
    open = false;
    boolean focused = DrawingBrowser.of(editor).close(this);
    panel.hideCanvas();
    if (focused) editor.getContentComponent().requestFocusInWindow();
  }

  // ---- drawing -> notebook ---------------------------------------------------------------------------

  /** The drawing was edited in the canvas. */
  @Override
  public void sceneChanged(@NotNull String newScene) {
    NotebookCellLines.Interval interval = disposed ? null : cell.getIntervalOrNull();
    if (interval == null) return;
    Document document = editor.getDocument();
    TextRange range = interval.getContentRange(document);
    String text = document.getText(range);
    if (DrawingText.sceneIn(text) == null) return;  // the cell was turned into something else
    scene = newScene;
    asLoaded = false;
    WriteCommandAction.runWriteCommandAction(editor.getProject(), "Edit Drawing", "excalidraw." + System.identityHashCode(this), () ->
      document.replaceString(range.getStartOffset(), range.getEndOffset(), DrawingText.withScene(text, newScene)));
  }

  /**
   * The canvas has drawn the picture of the current scene; light is null when the drawing is empty, and dark when the
   * drawing has no images.
   */
  @Override
  public void pictureReady(@Nullable String light, @Nullable String dark) {
    if (disposed) return;
    if (light == null) {
      panel.setPicture(null);
      return;
    }
    panel.setPicture(Picture.decode(light, dark, DrawingText.pictureScale(scene)));
    RECENT_PICTURES.put(scene, new Encoded(light, dark));
    storePicture(light, dark);
  }

  /** Attaches the picture to the cell, where other notebook viewers find it. */
  private void storePicture(String light, @Nullable String dark) {
    JupyterCell jupyterCell = JupyterCellLinesExtensionsKt.toJupyterCell(cell.getIntervalPointer(), editor);
    JupyterNotebook notebook = JupyterEditorExtensionsKt.getNotebookOrNull(editor);
    if (jupyterCell == null || notebook == null) return;
    // JupyterLab removes the picture for dark themes, which the text does not mention: opening the notebook here must not
    // bring it back.
    if (asLoaded && attached(jupyterCell, DrawingText.ATTACHMENT) != null) return;
    boolean changed = attach(notebook, jupyterCell, DrawingText.ATTACHMENT, light);
    if (dark != null) changed |= attach(notebook, jupyterCell, DrawingText.DARK_ATTACHMENT, dark);
    // Attachments are not in the document: this gets them saved.
    if (changed) JupyterListenersKt.notifyNotebookChanged(notebook);
  }

  private static boolean attach(JupyterNotebook notebook, JupyterCell cell, String name, String picture) {
    JupyterAttachment stored = cell.getAttachments().getAttachment(name);
    if (stored != null && picture.equals(stored.getData())) return false;
    boolean isJpeg = picture.startsWith("/9j/");  // how every JPEG begins in Base64
    MimeType kind = isJpeg ? MimeType.IMAGE_JPG : MimeType.IMAGE_PNG;
    cell.getAttachments().putAttachment(name, kind, picture);
    removeOtherKinds(notebook, cell, name, kind);
    return true;
  }

  /**
   * Leaves only the kind that was stored last. Each kind has its own place under the name of an attachment, such as a PNG and
   * a JPEG, and other notebook viewers show the first one. The IDE's classes can only add; the data behind them is of a library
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

  // ---- notebook -> drawing ---------------------------------------------------------------------------

  private void showStoredPicture() {
    if (scene.equals(DrawingText.EMPTY_SCENE)) return;
    JupyterCell jupyterCell = JupyterCellLinesExtensionsKt.toJupyterCell(cell.getIntervalPointer(), editor);
    String light = jupyterCell == null ? null : attached(jupyterCell, DrawingText.ATTACHMENT);
    String dark = light == null || !DrawingText.hasImages(scene) ? null : attached(jupyterCell, DrawingText.DARK_ATTACHMENT);
    Picture picture = light == null ? null : Picture.decode(light, dark, DrawingText.pictureScale(scene));
    if (picture == null || dark == null && DrawingText.hasImages(scene)) {
      ApplicationManager.getApplication().invokeLater(this::restorePicture);  // a new cell is not in the notebook yet
    }
    else {
      panel.setPicture(picture);
    }
  }

  private static @Nullable String attached(JupyterCell cell, String name) {
    JupyterAttachment attachment = cell.getAttachments().getAttachment(name);
    return attachment == null ? null : attachment.getData();
  }

  private void restorePicture() {
    if (disposed || editor.isDisposed()) return;
    Encoded recent = RECENT_PICTURES.get(scene);
    if (recent != null) pictureReady(recent.light(), recent.dark());
    else if (scene.equals(DrawingText.EMPTY_SCENE)) panel.setPicture(null);
    else if (DrawingBrowser.isSupported()) DrawingBrowser.of(editor).requestPicture(this, scene);
  }

  /** The cell's text has changed: by this view, or by Undo, a reload from disk, ... */
  @Override
  public void updateInput(@NotNull UpdateContext context) {
    String current = DrawingText.sceneIn(cell.getSource().get());
    if (current == null || current.equals(scene)) return;
    scene = current;
    asLoaded = false;
    if (open) DrawingBrowser.of(editor).open(this, scene, panel.isOnDarkBackground());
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
    // Folding the text again takes the canvas out of the editor and puts it back, which would end the stroke being drawn.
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
    if (!editor.isDisposed()) closeCanvas();
    super.dispose();
  }
}
