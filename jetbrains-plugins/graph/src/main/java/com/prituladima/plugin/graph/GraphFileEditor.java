// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.graph;

import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.editor.event.DocumentEvent;
import com.intellij.openapi.editor.event.DocumentListener;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.FileEditor;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.fileEditor.FileEditorState;
import com.intellij.openapi.fileEditor.impl.text.TextEditorProvider;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.UserDataHolderBase;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.ui.components.JBLabel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.JComponent;
import javax.swing.SwingConstants;
import java.beans.PropertyChangeListener;

/**
 * A .graph file, in a browser of its own. The file's document is what is edited, so that saving, undoing in
 * the text editor, and comparing with other versions are those of any text file.
 */
final class GraphFileEditor extends UserDataHolderBase implements FileEditor, GraphBrowser.Graph {
  private final Project project;
  private final VirtualFile file;
  private final @Nullable Document document;
  private final @Nullable GraphBrowser browser;
  private final JComponent component;
  /** The text that the page shows. */
  private String text;

  GraphFileEditor(@NotNull Project project, @NotNull VirtualFile file) {
    this.project = project;
    this.file = file;
    document = FileDocumentManager.getInstance().getDocument(file);
    if (document == null) {
      browser = null;
      component = new JBLabel("This file cannot be opened as a graph", SwingConstants.CENTER);
      return;
    }
    browser = GraphBrowser.forFile(this);
    text = document.getText();
    component = browser.openFile(this, text);
    document.addDocumentListener(new DocumentListener() {
      @Override
      public void documentChanged(@NotNull DocumentEvent event) {
        textChanged();
      }
    }, this);
  }

  // ---- graph -> file ---------------------------------------------------------------------------------

  @Override
  public void sceneChanged(@NotNull String scene) {
    if (document == null || scene.equals(document.getText())) return;
    if (!document.isWritable() && !FileDocumentManager.getInstance().requestWriting(document, project)) return;
    text = scene;
    WriteCommandAction.runWriteCommandAction(project, "Edit Graph", "com.prituladima.graph.file." + System.identityHashCode(this), () ->
      document.replaceString(0, document.getTextLength(), scene));
  }

  /** Something else has changed the file, such as undoing in its text editor or a reload from disk: the page shows that. */
  private void textChanged() {
    if (browser == null || document.getText().equals(text)) return;
    text = document.getText();
    browser.openFile(this, text);
  }

  @Override
  public void finish() {
    // A cell shows its picture then; a file stays open.
  }

  /** Not a graph, such as with the marks of a merge conflict: the text editor beside this one shows it. */
  @Override
  public void broken() {
    ApplicationManager.getApplication().invokeLater(() -> {
      if (!project.isDisposed() && file.isValid()) FileEditorManager.getInstance(project).setSelectedEditor(file, TextEditorProvider.getInstance().getEditorTypeId());
    });
  }

  // ---- FileEditor ------------------------------------------------------------------------------------

  @Override
  public @NotNull JComponent getComponent() {
    return component;
  }

  @Override
  public @Nullable JComponent getPreferredFocusedComponent() {
    return component;
  }

  @Override
  public @NotNull String getName() {
    return "Graph";
  }

  @Override
  public @NotNull VirtualFile getFile() {
    return file;
  }

  @Override
  public void setState(@NotNull FileEditorState state) {
  }

  @Override
  public boolean isModified() {
    return document != null && FileDocumentManager.getInstance().isDocumentUnsaved(document);
  }

  @Override
  public boolean isValid() {
    return file.isValid();
  }

  @Override
  public void selectNotify() {
    if (browser != null) browser.requestFocus();
  }

  @Override
  public void addPropertyChangeListener(@NotNull PropertyChangeListener listener) {
  }

  @Override
  public void removePropertyChangeListener(@NotNull PropertyChangeListener listener) {
  }

  @Override
  public void dispose() {
  }
}
