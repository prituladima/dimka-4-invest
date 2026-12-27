// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.recorder;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * The recording of one file: a zip with an entry per change, {@code <yyyy-MM-ddTHH-mm-ss>.diff}. The first is the whole file, as
 * a diff from an empty one; so is the first after a pause, unless the zip restores the file exactly as it is, and then nothing is
 * written. The format is the one of watcher.py, and both can go on with a zip of the other.
 */
final class History {
  private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss");
  private static final String DIFF = ".diff";
  private static final String EMPTY = "empty";

  private final Supplier<LocalDateTime> clock;
  private Path zip;
  /** What the zip restores, or null when it has not been read yet. */
  private @Nullable List<String> last;
  private String lastStamp;
  private @Nullable LocalDateTime lastTime;
  private boolean noEntries;

  History(@NotNull Path zip, @NotNull Supplier<LocalDateTime> clock) {
    this.zip = zip;
    this.clock = clock;
  }

  /** The recorded file has another name or place now. */
  void moveTo(@NotNull Path target) throws IOException {
    if (target.equals(zip)) return;
    if (Files.exists(zip) && Files.notExists(target)) {
      Files.createDirectories(target.getParent());
      Files.move(zip, target);
    }
    else {
      last = null;
    }
    zip = target;
  }

  /**
   * Adds what has changed.
   *
   * @param tick whether to add an entry also when nothing has changed: they are what counts the time
   */
  void record(@NotNull String fileName, @NotNull String text, boolean tick) throws IOException {
    List<String> lines = UnifiedDiff.lines(text);
    if (last == null || Files.notExists(zip)) open(lines);
    if (lines.equals(last) && !tick && !noEntries) return;

    LocalDateTime now = clock.get().truncatedTo(ChronoUnit.SECONDS);
    // Entries are read in the order of their names: also when two are within a second, or the clock has been set back.
    if (lastTime != null && !now.isAfter(lastTime)) now = lastTime.plusSeconds(1);
    String stamp = STAMP.format(now);
    List<String> diff = UnifiedDiff.between(last, lines, fileName + " @ " + lastStamp, fileName + " @ " + stamp);
    append(stamp + DIFF, String.join("\n", diff) + "\n");
    last = lines;
    lastStamp = stamp;
    lastTime = now;
    noEntries = false;
  }

  private void open(List<String> current) throws IOException {
    last = List.of();
    lastStamp = EMPTY;
    lastTime = null;
    noEntries = true;
    if (Files.notExists(zip)) return;
    try (ZipFile file = new ZipFile(zip.toFile())) {
      List<String> stamps = stamps(file);
      if (stamps.isEmpty()) return;
      noEntries = false;
      String newest = stamps.getLast();
      lastTime = time(newest);
      if (current.equals(restore(file, stamps))) {
        last = current;
        lastStamp = newest;
      }
    }
  }

  /** The file as it was at the last entry. */
  static @Nullable List<String> restore(@NotNull Path zip) throws IOException {
    try (ZipFile file = new ZipFile(zip.toFile())) {
      return restore(file, stamps(file));
    }
  }

  private static @Nullable List<String> restore(ZipFile file, List<String> stamps) throws IOException {
    List<String> lines = List.of();
    try {
      for (String stamp : stamps) {
        byte[] bytes = file.getInputStream(file.getEntry(stamp + DIFF)).readAllBytes();
        List<String> diff = UnifiedDiff.lines(new String(bytes, StandardCharsets.UTF_8));
        if (!diff.isEmpty() && diff.getFirst().startsWith("--- ") && diff.getFirst().endsWith("@ " + EMPTY)) lines = List.of();
        lines = UnifiedDiff.apply(lines, diff);
      }
      return lines;
    }
    catch (IndexOutOfBoundsException | IllegalArgumentException e) {
      return null;  // the diffs do not follow each other: the next entry is the whole file
    }
  }

  private static List<String> stamps(ZipFile file) {
    return Collections.list(file.entries()).stream().map(ZipEntry::getName).filter(name -> name.endsWith(DIFF))
      .map(name -> name.substring(0, name.length() - DIFF.length())).sorted(Comparator.naturalOrder()).toList();
  }

  private static @Nullable LocalDateTime time(String stamp) {
    try {
      return LocalDateTime.parse(stamp.substring(0, Math.min(19, stamp.length())), STAMP);
    }
    catch (DateTimeParseException e) {
      return null;
    }
  }

  /** Writes a copy with the new entry and puts it in the place of the zip, so that an interrupted write damages nothing. */
  private void append(String name, String text) throws IOException {
    Files.createDirectories(zip.getParent());
    Path copy = zip.resolveSibling(zip.getFileName() + ".tmp");
    try (ZipOutputStream out = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(copy)))) {
      if (Files.exists(zip)) {
        try (ZipFile old = new ZipFile(zip.toFile())) {
          for (ZipEntry entry : Collections.list(old.entries())) {
            ZipEntry same = new ZipEntry(entry.getName());
            same.setTime(entry.getTime());
            out.putNextEntry(same);
            old.getInputStream(entry).transferTo(out);
            out.closeEntry();
          }
        }
      }
      out.putNextEntry(new ZipEntry(name));
      out.write(text.getBytes(StandardCharsets.UTF_8));
      out.closeEntry();
    }
    Files.move(copy, zip, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
  }
}
