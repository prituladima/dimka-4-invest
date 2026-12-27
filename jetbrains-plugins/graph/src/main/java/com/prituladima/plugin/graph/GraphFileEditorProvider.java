// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.graph;

import com.intellij.openapi.fileEditor.FileEditor;
import com.intellij.openapi.fileEditor.FileEditorPolicy;
import com.intellij.openapi.fileEditor.FileEditorProvider;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.SingleRootFileViewProvider;
import org.jetbrains.annotations.NotNull;

/** Opens .graph files with the editor of Graph cells; the text editor stays in the next tab, at the bottom of the editor. */
final class GraphFileEditorProvider implements FileEditorProvider, DumbAware {
  @Override
  public boolean accept(@NotNull Project project, @NotNull VirtualFile file) {
    return isGraph(file) && !SingleRootFileViewProvider.isTooLargeForContentLoading(file) && GraphBrowser.isSupported();
  }

  @Override
  public @NotNull FileEditor createEditor(@NotNull Project project, @NotNull VirtualFile file) {
    return new GraphFileEditor(project, file);
  }

  @Override
  public @NotNull String getEditorTypeId() {
    return "com.prituladima.graph.file";
  }

  @Override
  public @NotNull FileEditorPolicy getPolicy() {
    return FileEditorPolicy.PLACE_BEFORE_DEFAULT_EDITOR;
  }

  /** By the extension too, should the user have given .graph to another file type, such as plain text. */
  private static boolean isGraph(VirtualFile file) {
    return !file.isDirectory() && (file.getFileType() == GraphFileType.INSTANCE || GraphFileType.EXTENSION.equalsIgnoreCase(file.getExtension()));
  }
}
