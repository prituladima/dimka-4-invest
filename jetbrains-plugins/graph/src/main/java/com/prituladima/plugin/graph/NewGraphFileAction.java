// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.graph;

import com.intellij.ide.IdeView;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.LangDataKeys;
import com.intellij.openapi.command.WriteCommandAction;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.fileEditor.FileEditorManager;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.InputValidator;
import com.intellij.openapi.ui.Messages;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.psi.PsiDirectory;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/** File | New | Graph: an empty .graph file, which the editor fills with the first vertex. */
public final class NewGraphFileAction extends AnAction implements DumbAware {
  private static final Logger LOG = Logger.getInstance(NewGraphFileAction.class);

  @Override
  public @NotNull ActionUpdateThread getActionUpdateThread() {
    return ActionUpdateThread.BGT;
  }

  @Override
  public void update(@NotNull AnActionEvent event) {
    IdeView view = event.getData(LangDataKeys.IDE_VIEW);
    event.getPresentation().setEnabledAndVisible(event.getProject() != null && view != null && view.getDirectories().length > 0);
  }

  @Override
  public void actionPerformed(@NotNull AnActionEvent event) {
    Project project = event.getProject();
    IdeView view = event.getData(LangDataKeys.IDE_VIEW);
    PsiDirectory directory = view == null ? null : view.getOrChooseDirectory();
    if (project == null || directory == null) return;
    VirtualFile folder = directory.getVirtualFile();
    String name = Messages.showInputDialog(project, "Name:", "New Graph", GraphFileType.INSTANCE.getIcon(), "untitled", new InputValidator() {
      @Override
      public boolean checkInput(String input) {
        String file = fileName(input);
        return !input.isBlank() && !input.contains("/") && !input.contains("\\") && folder.findChild(file) == null;
      }

      @Override
      public boolean canClose(String input) {
        return checkInput(input);
      }
    });
    if (name == null) return;
    VirtualFile created = WriteCommandAction.writeCommandAction(project).withName("New Graph").compute(() -> {
      try {
        return folder.createChildData(NewGraphFileAction.class, fileName(name));
      }
      catch (IOException e) {
        LOG.warn("Cannot create " + name, e);
        return null;
      }
    });
    if (created == null) {
      Messages.showErrorDialog(project, "Cannot create " + fileName(name), "New Graph");
      return;
    }
    FileEditorManager.getInstance(project).openFile(created, true);
  }

  private static String fileName(String name) {
    String trimmed = name.strip();
    return trimmed.toLowerCase().endsWith("." + GraphFileType.EXTENSION) ? trimmed : trimmed + "." + GraphFileType.EXTENSION;
  }
}
