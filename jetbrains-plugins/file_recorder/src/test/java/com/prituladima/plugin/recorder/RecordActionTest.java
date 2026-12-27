// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.recorder;

import com.intellij.openapi.actionSystem.ActionManager;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.actionSystem.CommonDataKeys;
import com.intellij.openapi.actionSystem.DefaultActionGroup;
import com.intellij.openapi.actionSystem.Presentation;
import com.intellij.openapi.actionSystem.impl.SimpleDataContext;
import com.intellij.openapi.application.WriteAction;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.vfs.LocalFileSystem;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.testFramework.HeavyPlatformTestCase;
import com.intellij.testFramework.PlatformTestUtil;

import javax.swing.Icon;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.zip.ZipFile;

/** The menu item in an IDE without windows. */
public class RecordActionTest extends HeavyPlatformTestCase {
  private AnAction action;

  @Override
  protected void setUp() throws Exception {
    super.setUp();
    action = ActionManager.getInstance().getAction("com.prituladima.filerecorder.Record");
  }

  public void testIsInTheMenus() {
    for (String id : List.of("ProjectViewPopupMenu", "EditorPopupMenu", "EditorTabPopupMenu")) {
      DefaultActionGroup menu = (DefaultActionGroup)ActionManager.getInstance().getAction(id);
      assertContainsElements(List.of(menu.getChildren(ActionManager.getInstance())), action);
    }
  }

  public void testStartPauseResume() throws Exception {
    for (String name : List.of("Main.java", "notes.md", "sub/a.py", "data.unknownextension", "Makefile")) {
      VirtualFile file = create(name, "first\n".getBytes());
      Path zip = root().resolve(".history").resolve(name + ".zip");
      assertItem(file, "Start recording", RecordAction.START);

      perform(file);
      assertItem(file, "Pause recording", RecordAction.PAUSE);
      waitFor(zip, List.of("first"));

      var document = Objects.requireNonNull(FileDocumentManager.getInstance().getDocument(file));
      WriteAction.run(() -> document.setText("first\nnot saved\n"));
      perform(file);
      assertItem(file, "Resume recording", RecordAction.RESUME);
      waitFor(zip, List.of("first", "not saved"));

      perform(file);
      assertItem(file, "Pause recording", RecordAction.PAUSE);
      perform(file);
    }
  }

  public void testCountsTimeAndWritesTheLastEditsWhenTheProjectIsClosed() throws Exception {
    Path folder = createTempDir("closing").toPath();
    Path path = Files.writeString(folder.resolve("a.py"), "first\n");
    Path zip = folder.resolve(".history").resolve("a.py.zip");
    Project project = PlatformTestUtil.loadAndOpenProject(folder, getTestRootDisposable());
    VirtualFile file = Objects.requireNonNull(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path));
    FileRecorder.getInstance(project).start(file);
    PlatformTestUtil.waitWithEventsDispatching("No entry for a file that does not change", () -> entries(zip) == 2, 15);

    var document = Objects.requireNonNull(FileDocumentManager.getInstance().getDocument(file));
    WriteAction.run(() -> document.setText("first\nlast\n"));
    PlatformTestUtil.forceCloseProjectWithoutSaving(project);
    assertEquals(3, entries(zip));
    assertEquals(List.of("first", "last"), History.restore(zip));
  }

  public void testNotForOtherFiles() throws Exception {
    assertNull(update(create("picture.png", new byte[]{(byte)0x89, 'P', 'N', 'G', 0, 1, 2})));
    assertNull(update(create(".history/a.py.diff", "x".getBytes())));
    assertNull(update(Objects.requireNonNull(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(root()))));
    Path other = Files.writeString(root().resolveSibling(root().getFileName() + "-other.py"), "x");
    try {
      assertNull(root() + " " + other, update(Objects.requireNonNull(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(other))));
    }
    finally {
      Files.delete(other);
    }
  }

  private Path root() {
    return Path.of(Objects.requireNonNull(getProject().getBasePath()));
  }

  private VirtualFile create(String name, byte[] content) throws IOException {
    Path path = root().resolve(name);
    Files.createDirectories(path.getParent());
    return Objects.requireNonNull(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(Files.write(path, content)));
  }

  private AnActionEvent event(VirtualFile file) {
    var context = SimpleDataContext.builder().add(CommonDataKeys.PROJECT, getProject()).add(CommonDataKeys.VIRTUAL_FILE, file).build();
    return AnActionEvent.createEvent(context, action.getTemplatePresentation().clone(), "test", com.intellij.openapi.actionSystem.ActionUiKind.NONE, null);
  }

  /** The item in the menu, or null when it is hidden. */
  private Presentation update(VirtualFile file) {
    AnActionEvent event = event(file);
    action.update(event);
    return event.getPresentation().isVisible() ? event.getPresentation() : null;
  }

  private void perform(VirtualFile file) {
    action.actionPerformed(event(file));
  }

  private void assertItem(VirtualFile file, String text, Icon icon) {
    Presentation item = update(file);
    assertNotNull(file.getName(), item);
    assertEquals(text, item.getText());
    assertSame(icon, item.getIcon());
  }

  private static int entries(Path zip) {
    if (Files.notExists(zip)) return 0;
    try (ZipFile file = new ZipFile(zip.toFile())) {
      return file.size();
    }
    catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void waitFor(Path zip, List<String> lines) {
    PlatformTestUtil.waitWithEventsDispatching("Not recorded: " + zip, () -> {
      try {
        return Files.exists(zip) && lines.equals(History.restore(zip));
      }
      catch (IOException e) {
        return false;
      }
    }, 5);
  }
}
