// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.excalidraw;

import com.intellij.openapi.fileTypes.FileType;
import com.intellij.openapi.util.IconLoader;
import org.jetbrains.annotations.NotNull;

import javax.swing.Icon;

/** .excalidraw files: the JSON of a drawing, as excalidraw.com saves it. They open with {@link DrawingFileEditorProvider}. */
public final class DrawingFileType implements FileType {
  public static final DrawingFileType INSTANCE = new DrawingFileType();
  static final String EXTENSION = "excalidraw";
  private static final Icon ICON = IconLoader.getIcon("/icons/excalidraw.svg", DrawingFileType.class);

  private DrawingFileType() {
  }

  @Override
  public @NotNull String getName() {
    return "Excalidraw";
  }

  @Override
  public @NotNull String getDescription() {
    return "Excalidraw drawing";
  }

  @Override
  public @NotNull String getDefaultExtension() {
    return EXTENSION;
  }

  @Override
  public Icon getIcon() {
    return ICON;
  }

  @Override
  public boolean isBinary() {
    return false;
  }
}
