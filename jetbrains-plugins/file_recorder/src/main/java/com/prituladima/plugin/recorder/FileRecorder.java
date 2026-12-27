// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.recorder;

import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VfsUtil;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.util.concurrency.AppExecutorUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** The files of a project that are being recorded, until they are paused or the project is closed. */
@Service(Service.Level.PROJECT)
public final class FileRecorder implements Disposable {
  static final String FOLDER = ".history";
  private static final int INTERVAL_SECONDS = 10;
  private static final Logger LOG = Logger.getInstance(FileRecorder.class);

  enum State {NEW, RECORDING, PAUSED}

  private final Project project;
  private final List<Recording> recordings = new CopyOnWriteArrayList<>();
  /** One thread: what is written after a pause comes before what is written after the next start. */
  private final ScheduledExecutorService executor = AppExecutorUtil.createBoundedScheduledExecutorService("File recorder", 1);

  FileRecorder(@NotNull Project project) {
    this.project = project;
  }

  static @NotNull FileRecorder getInstance(@NotNull Project project) {
    return project.getService(FileRecorder.class);
  }

  /** What can be done with a file, or null when it cannot be recorded: it is not a text, or not in the project's folder. */
  @Nullable State stateOf(@NotNull VirtualFile file) {
    if (file.isDirectory() || !file.isInLocalFileSystem()) return null;
    Path zip = zipOf(file.getPath());
    if (zip == null || file.getFileType().isBinary()) return null;
    if (find(file) != null) return State.RECORDING;
    return Files.exists(zip) ? State.PAUSED : State.NEW;
  }

  void start(@NotNull VirtualFile file) {
    Path zip = zipOf(file.getPath());
    if (zip == null || find(file) != null) return;
    Recording recording = new Recording(file, zip);
    recordings.add(recording);
    recording.ticks = executor.scheduleWithFixedDelay(recording::tick, 0, INTERVAL_SECONDS, TimeUnit.SECONDS);
  }

  void pause(@NotNull VirtualFile file) {
    Recording recording = find(file);
    if (recording == null) return;
    recordings.remove(recording);
    recording.ticks.cancel(false);
    executor.execute(recording::finish);
  }

  /** The project is being closed: the last edits are written now, as there is no later. */
  @Override
  public void dispose() {
    for (Recording recording : recordings) {
      recording.ticks.cancel(false);
      recording.finish();
    }
    recordings.clear();
    executor.shutdown();
  }

  private @Nullable Recording find(VirtualFile file) {
    for (Recording recording : recordings) {
      if (recording.path().equals(file.getPath())) return recording;
    }
    return null;
  }

  /** {@code src/Main.java} is recorded in {@code .history/src/Main.java.zip}: many files have the same name. */
  private @Nullable Path zipOf(String path) {
    String root = project.getBasePath();
    if (root == null || !path.startsWith(root + "/")) return null;
    String relative = path.substring(root.length() + 1);
    return relative.startsWith(FOLDER + "/") ? null : Path.of(root, FOLDER, relative + ".zip");
  }

  private final class Recording {
    private final History history;
    private volatile VirtualFile file;
    private volatile String lastPath;
    private volatile Future<?> ticks;
    private boolean first = true;
    private boolean finished;
    private boolean failed;

    Recording(VirtualFile file, Path zip) {
      this.file = file;
      lastPath = file.getPath();
      history = new History(zip, LocalDateTime::now);
    }

    String path() {
      VirtualFile current = file;
      return current.isValid() ? current.getPath() : lastPath;
    }

    void tick() {
      write(false);
    }

    void finish() {
      write(true);
    }

    private void write(boolean last) {
      // Outside of the lock: the UI thread may wait for the lock, and reading for the UI thread.
      Snapshot now = ReadAction.computeBlocking(this::read);
      synchronized (this) {
        if (finished) return;
        finished = last;
        if (now == null) return;
        try {
          Path zip = zipOf(now.path);
          if (zip == null) return;  // moved out of the project
          history.moveTo(zip);
          history.record(now.name, now.text, !first && !last);
          if (first || last) refresh(zip);
          first = false;
          failed = false;
        }
        catch (IOException | RuntimeException e) {
          // The next tick tries again, with everything since the last entry.
          LOG.warn("Cannot record " + now.path, e);
          if (!failed) notifyFailure(now.name, e);
          failed = true;
        }
      }
    }

    /** The file as it is in the editor, saved or not; null when it is deleted, and it may come back. */
    private @Nullable Snapshot read() {
      if (!file.isValid()) {
        VirtualFile again = LocalFileSystem.getInstance().findFileByPath(lastPath);
        if (again == null) return null;
        file = again;
      }
      lastPath = file.getPath();
      Document document = FileDocumentManager.getInstance().getDocument(file);
      return document == null ? null : new Snapshot(lastPath, file.getName(), document.getText());
    }
  }

  private record Snapshot(String path, String name, String text) {
  }

  /** Shows the new zip in the Project view. */
  private static void refresh(Path zip) {
    VirtualFile file = LocalFileSystem.getInstance().findFileByNioFile(zip);
    if (file != null) VfsUtil.markDirtyAndRefresh(true, false, false, file);
    else LocalFileSystem.getInstance().refreshNioFiles(List.of(zip), true, false, null);
  }

  private void notifyFailure(String name, Exception e) {
    if (project.isDisposed()) return;
    NotificationGroupManager.getInstance().getNotificationGroup("File recorder")
      .createNotification("Cannot record " + name, String.valueOf(e.getMessage()), NotificationType.ERROR)
      .notify(project);
  }
}
