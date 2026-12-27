// Copyright (c) 2026 Dmytro Prytula
// SPDX-License-Identifier: MIT

package com.prituladima.plugin.recorder;

import com.intellij.util.diff.Diff;
import com.intellij.util.diff.FilesTooBigForDiffException;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Makes unified diffs, and applies those it has made. */
final class UnifiedDiff {
  private static final int CONTEXT = 3;
  /** What Python's splitlines() takes for the end of a line: watcher.py reads the same files. */
  private static final Pattern LINE_END = Pattern.compile("\r\n|[\n\r\u000B\f\u001C-\u001E\u0085\u2028\u2029]");
  private static final Pattern HUNK = Pattern.compile("@@ -(\\d+)(?:,(\\d+))? \\+\\d+(?:,\\d+)? @@.*");

  private UnifiedDiff() {
  }

  /** The lines of a text. An end of line at the end of the text does not begin another line. */
  static @NotNull List<String> lines(@NotNull String text) {
    List<String> lines = new ArrayList<>();
    Matcher end = LINE_END.matcher(text);
    int start = 0;
    while (end.find()) {
      lines.add(text.substring(start, end.start()));
      start = end.end();
    }
    if (start < text.length()) lines.add(text.substring(start));
    return lines;
  }

  /** The diff from one text to another; only its two header lines when they are equal. */
  static @NotNull List<String> between(@NotNull List<String> from, @NotNull List<String> to,
                                       @NotNull String fromName, @NotNull String toName) {
    List<String> diff = new ArrayList<>(List.of("--- " + fromName, "+++ " + toName));
    List<Diff.Change> changes = changes(from, to);
    for (int first = 0, next; first < changes.size(); first = next) {
      next = first + 1;
      while (next < changes.size() && changes.get(next).line0 - end0(changes.get(next - 1)) <= 2 * CONTEXT) next++;
      addHunk(diff, from, to, changes.subList(first, next));
    }
    return diff;
  }

  private static List<Diff.Change> changes(List<String> from, List<String> to) {
    if (from.equals(to)) return List.of();
    try {
      Diff.Change change = Diff.buildChanges(from.toArray(String[]::new), to.toArray(String[]::new));
      return change == null ? List.of() : change.toList();
    }
    catch (FilesTooBigForDiffException e) {
      return List.of(new Diff.Change(0, 0, from.size(), to.size(), null));  // everything is replaced
    }
  }

  private static int end0(Diff.Change change) {
    return change.line0 + change.deleted;
  }

  private static void addHunk(List<String> diff, List<String> from, List<String> to, List<Diff.Change> changes) {
    Diff.Change first = changes.getFirst(), last = changes.getLast();
    int before = Math.min(CONTEXT, first.line0);
    int after = Math.min(CONTEXT, from.size() - end0(last));
    int start0 = first.line0 - before, end0 = end0(last) + after;
    int start1 = first.line1 - before, end1 = last.line1 + last.inserted + after;
    diff.add("@@ -" + range(start0, end0) + " +" + range(start1, end1) + " @@");
    int line = start0;
    for (Diff.Change change : changes) {
      for (; line < change.line0; line++) diff.add(" " + from.get(line));
      for (; line < end0(change); line++) diff.add("-" + from.get(line));
      for (int i = 0; i < change.inserted; i++) diff.add("+" + to.get(change.line1 + i));
    }
    for (; line < end0; line++) diff.add(" " + from.get(line));
  }

  private static String range(int start, int end) {
    int length = end - start;
    if (length == 1) return String.valueOf(start + 1);
    return (length == 0 ? start : start + 1) + "," + length;  // of no lines, it is the line before them
  }

  /** @throws IndexOutOfBoundsException when the diff is of another text */
  static @NotNull List<String> apply(@NotNull List<String> from, @NotNull List<String> diff) {
    List<String> result = new ArrayList<>();
    int line = 0;
    boolean inHunk = false;
    for (String text : diff) {
      Matcher hunk = HUNK.matcher(text);
      if (hunk.matches()) {
        int start = Integer.parseInt(hunk.group(1));
        if (!"0".equals(hunk.group(2))) start--;
        result.addAll(from.subList(line, start));
        line = start;
        inHunk = true;
      }
      else if (inHunk && text.startsWith("+")) result.add(text.substring(1));
      else if (inHunk && text.startsWith("-")) line++;
      else if (inHunk && text.startsWith(" ")) result.add(from.get(line++));
    }
    result.addAll(from.subList(line, from.size()));
    return result;
  }
}
