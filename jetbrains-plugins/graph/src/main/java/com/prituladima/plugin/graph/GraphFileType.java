// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.graph;

import com.intellij.openapi.fileTypes.FileType;
import com.intellij.openapi.util.IconLoader;
import org.jetbrains.annotations.NotNull;

import javax.swing.Icon;

/** .graph files: the text of a graph, see web/src/format.js. They open with {@link GraphFileEditorProvider}. */
public final class GraphFileType implements FileType {
  public static final GraphFileType INSTANCE = new GraphFileType();
  static final String EXTENSION = "graph";
  private static final Icon ICON = IconLoader.getIcon("/icons/graph.svg", GraphFileType.class);

  private GraphFileType() {
  }

  @Override
  public @NotNull String getName() {
    return "Graph";
  }

  @Override
  public @NotNull String getDescription() {
    return "Graph of vertices and edges";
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
