// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.recorder;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class HistoryTest {
  @Rule public final TemporaryFolder folder = new TemporaryFolder();
  private LocalDateTime now = LocalDateTime.of(2026, 12, 26, 9, 0, 0);

  @Test
  public void anEntryEveryTickAndNoneForAResumeWithoutChanges() throws IOException {
    Path zip = zip();
    History history = history(zip);
    history.record("a.py", "x\n", false);
    assertEquals("--- a.py @ empty\n+++ a.py @ 2026-12-26T09-00-00\n@@ -0,0 +1 @@\n+x\n", entry(zip, "2026-12-26T09-00-00.diff"));
    tick(history, "x\n");
    assertEquals("--- a.py @ 2026-12-26T09-00-00\n+++ a.py @ 2026-12-26T09-00-10\n", entry(zip, "2026-12-26T09-00-10.diff"));
    tick(history, "x\ny\n");
    history.record("a.py", "x\ny\n", false);  // paused: nothing new
    assertEquals(3, names(zip).size());

    History resumed = history(zip);
    resumed.record("a.py", "x\ny\n", false);
    assertEquals(3, names(zip).size());
    tick(resumed, "x\ny\nz\n");
    assertEquals(List.of("x", "y", "z"), History.restore(zip));
  }

  @Test
  public void aFileChangedDuringThePauseIsWrittenWhole() throws IOException {
    Path zip = zip();
    history(zip).record("a.py", "x\n", false);
    now = now.plusHours(1);
    history(zip).record("a.py", "other\n", false);
    assertEquals("--- a.py @ empty\n+++ a.py @ 2026-12-26T10-00-00\n@@ -0,0 +1 @@\n+other\n", entry(zip, "2026-12-26T10-00-00.diff"));
    assertEquals(List.of("other"), History.restore(zip));
  }

  @Test
  public void entriesStayInOrderWithinASecondAndWhenTheClockGoesBack() throws IOException {
    Path zip = zip();
    History history = history(zip);
    history.record("a.py", "1\n", false);
    history.record("a.py", "1\n2\n", false);
    now = now.minusHours(1);
    history.record("a.py", "1\n2\n3\n", false);
    assertEquals(List.of("2026-12-26T09-00-00.diff", "2026-12-26T09-00-01.diff", "2026-12-26T09-00-02.diff"), names(zip));
    assertEquals(List.of("1", "2", "3"), History.restore(zip));
  }

  @Test
  public void anEmptyFileHasAFirstEntry() throws IOException {
    Path zip = zip();
    history(zip).record("a.py", "", false);
    assertEquals("--- a.py @ empty\n+++ a.py @ 2026-12-26T09-00-00\n", entry(zip, "2026-12-26T09-00-00.diff"));
  }

  @Test
  public void aRenamedFileTakesItsHistoryAlongAndADeletedZipIsStartedAgain() throws IOException {
    Path zip = zip(), renamed = zip.resolveSibling("sub").resolve("b.py.zip");
    History history = history(zip);
    history.record("a.py", "x\n", false);
    history.moveTo(renamed);
    tick(history, "x\ny\n");
    assertFalse(Files.exists(zip));
    assertEquals(2, names(renamed).size());

    Files.delete(renamed);
    tick(history, "x\ny\nz\n");
    assertEquals(1, names(renamed).size());
    assertEquals(List.of("x", "y", "z"), History.restore(renamed));
  }

  private Path zip() {
    return folder.getRoot().toPath().resolve(".history").resolve("a.py.zip");
  }

  private History history(Path zip) {
    return new History(zip, () -> now);
  }

  private void tick(History history, String text) throws IOException {
    now = now.plusSeconds(10);
    history.record("a.py", text, true);
  }

  private static List<String> names(Path zip) throws IOException {
    try (ZipFile file = new ZipFile(zip.toFile())) {
      return Collections.list(file.entries()).stream().map(ZipEntry::getName).toList();
    }
  }

  private static String entry(Path zip, String name) throws IOException {
    try (ZipFile file = new ZipFile(zip.toFile())) {
      return new String(file.getInputStream(file.getEntry(name)).readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
