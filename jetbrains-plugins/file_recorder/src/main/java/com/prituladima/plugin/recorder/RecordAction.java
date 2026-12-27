// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.recorder;

import com.intellij.notebook.editor.BackedVirtualFile;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.Presentation;
import com.intellij.openapi.project.DumbAwareAction;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.IconLoader;
import com.intellij.openapi.vfs.VirtualFile;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.Icon;

/** Start, pause or resume recording: the one of them that is possible, in the menus of a file and of its editor. */
public final class RecordAction extends DumbAwareAction {
  static final Icon START = IconLoader.getIcon("/icons/start.svg", RecordAction.class);
  static final Icon PAUSE = IconLoader.getIcon("/icons/pause.svg", RecordAction.class);
  static final Icon RESUME = IconLoader.getIcon("/icons/resume.svg", RecordAction.class);

  @Override
  public @NotNull ActionUpdateThread getActionUpdateThread() {
    return ActionUpdateThread.BGT;
  }

  @Override
  public void update(@NotNull AnActionEvent event) {
    Project project = event.getProject();
    VirtualFile file = fileOf(event);
    FileRecorder.State state = project == null || file == null ? null : FileRecorder.getInstance(project).stateOf(file);
    Presentation presentation = event.getPresentation();
    presentation.setEnabledAndVisible(state != null);
    if (state == null) return;
    switch (state) {
      case NEW -> show(presentation, "Start recording", START);
      case RECORDING -> show(presentation, "Pause recording", PAUSE);
      case PAUSED -> show(presentation, "Resume recording", RESUME);
    }
  }

  private static void show(Presentation presentation, String text, Icon icon) {
    presentation.setText(text);
    presentation.setIcon(icon);
  }

  @Override
  public void actionPerformed(@NotNull AnActionEvent event) {
    Project project = event.getProject();
    VirtualFile file = fileOf(event);
    if (project == null || file == null) return;
    FileRecorder recorder = FileRecorder.getInstance(project);
    if (recorder.stateOf(file) == FileRecorder.State.RECORDING) recorder.pause(file);
    else recorder.start(file);
  }

  private static @Nullable VirtualFile fileOf(AnActionEvent event) {
    VirtualFile[] selected = event.getData(CommonDataKeys.VIRTUAL_FILE_ARRAY);
    if (selected != null && selected.length > 1) return null;
    VirtualFile file = event.getData(CommonDataKeys.VIRTUAL_FILE);
    return file == null ? null : BackedVirtualFile.getOriginFileIfBacked(file);  // the editor of a notebook has a file of its own
  }
}
