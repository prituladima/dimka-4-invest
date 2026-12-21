// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.excalidraw;

import com.intellij.openapi.fileEditor.FileEditor;
import com.intellij.openapi.fileEditor.FileEditorPolicy;
import com.intellij.openapi.fileEditor.FileEditorProvider;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.SingleRootFileViewProvider;
import org.jetbrains.annotations.NotNull;

/** Opens .excalidraw files with Excalidraw; the text editor stays in the next tab, at the bottom of the editor. */
final class DrawingFileEditorProvider implements FileEditorProvider, DumbAware {
  @Override
  public boolean accept(@NotNull Project project, @NotNull VirtualFile file) {
    return isDrawing(file) && !SingleRootFileViewProvider.isTooLargeForContentLoading(file) && DrawingBrowser.isSupported();
  }

  @Override
  public @NotNull FileEditor createEditor(@NotNull Project project, @NotNull VirtualFile file) {
    return new DrawingFileEditor(project, file);
  }

  @Override
  public @NotNull String getEditorTypeId() {
    return "excalidraw-file";
  }

  @Override
  public @NotNull FileEditorPolicy getPolicy() {
    return FileEditorPolicy.PLACE_BEFORE_DEFAULT_EDITOR;
  }

  /** By the extension too, should the user have given .excalidraw to another file type, such as JSON. */
  private static boolean isDrawing(VirtualFile file) {
    return !file.isDirectory() && (file.getFileType() == DrawingFileType.INSTANCE || DrawingFileType.EXTENSION.equalsIgnoreCase(file.getExtension()));
  }
}
