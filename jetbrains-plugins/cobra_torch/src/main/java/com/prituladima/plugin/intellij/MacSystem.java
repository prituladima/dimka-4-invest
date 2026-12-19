package com.prituladima.plugin.intellij;

import com.intellij.execution.ExecutionException;
import com.intellij.execution.configurations.GeneralCommandLine;
import com.intellij.execution.process.ProcessOutput;
import com.intellij.execution.util.ExecUtil;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What macOS tells without root through its own tools: the GPU (ioreg), the processes using it, the disks
 * behind the APFS containers (diskutil) and the Metal version (system_profiler). On Apple silicon the GPU has
 * no memory of its own: it shares the RAM with the CPU (unified memory). The parsers take the tools' text, so
 * they are the same for this computer and for a Mac reached over SSH.
 */
final class MacSystem {
  private MacSystem() {}

  /** The GPUs, their load and memory, and their clients (the processes using them), with properties (-l). */
  static final String IOREG_GPU = "ioreg -r -d 3 -w 0 -l -c IOAccelerator";
  static final String DISKUTIL = "diskutil list";
  static final String METAL = "system_profiler SPDisplaysDataType";

  private static final Pattern PROPERTY = Pattern.compile("^[\\s|]*\"([^\"]+)\"\\s*=\\s*(.*)$");
  private static final Pattern STAT = Pattern.compile("\"([^\"]+)\"\\s*=\\s*(\\d+)");
  private static final Pattern CREATOR = Pattern.compile("pid (\\d+),\\s*(.*)");
  private static final Pattern GPU_TIME = Pattern.compile("\"accumulatedGPUTime\"\\s*=\\s*(\\d+)");
  private static final Pattern NUMBER = Pattern.compile("-?\\d+");

  /**
   * One GPU: {@code Apple M4}, its cores (0 if not told), load in % and the memory its programs use, in bytes
   * (NaN if not told).
   */
  record Gpu(String model, int cores, double load, double memUsed) {
    boolean apple() {
      return model.startsWith("Apple");
    }
  }

  /** A process holding the GPU, with all the GPU time it has used so far, in ns. */
  record Client(int gpu, String pid, String name, long gpuTimeNs) {}

  /** The GPUs of {@link #IOREG_GPU}, in order, and their clients. */
  record Accelerators(List<Gpu> gpus, List<Client> clients) {}

  /** Each entry of ioreg's tree starts with {@code +-o Name <class ...>}; its properties follow, one a line. */
  static Accelerators parseIoreg(List<String> lines) {
    List<Gpu> gpus = new ArrayList<>();
    Map<String, Client> clients = new LinkedHashMap<>();
    Map<String, String> props = null;
    List<Map<String, String>> entries = new ArrayList<>();
    for (String line : lines) {
      if (line.contains("+-o ")) {
        props = new HashMap<>();
        props.put("@class", line.substring(line.indexOf("+-o ") + 4).trim());
        entries.add(props);
        continue;
      }
      Matcher m = PROPERTY.matcher(line);
      if (props != null && m.matches()) props.put(m.group(1), m.group(2).trim());
    }
    for (Map<String, String> p : entries) {
      String model = p.get("model");
      String stats = p.get("PerformanceStatistics");
      if (model != null && stats != null) {   // an accelerator
        Map<String, Long> s = new HashMap<>();
        Matcher m = STAT.matcher(stats);
        while (m.find()) s.put(m.group(1), Long.parseLong(m.group(2)));
        Long load = s.get("Device Utilization %");
        Long mem = s.getOrDefault("In use system memory", s.get("vramUsedBytes"));
        gpus.add(new Gpu(unquote(model), (int) number(p.get("gpu-core-count"), 0), load == null ? Double.NaN : load,
            mem == null ? Double.NaN : mem));
        continue;
      }
      String creator = p.get("IOUserClientCreator");
      String usage = p.get("AppUsage");
      if (creator == null || usage == null || gpus.isEmpty()) continue;   // a client, under the last accelerator
      Matcher c = CREATOR.matcher(unquote(creator));
      if (!c.matches()) continue;
      long ns = 0;
      Matcher t = GPU_TIME.matcher(usage);
      while (t.find()) ns += Long.parseLong(t.group(1));
      String key = (gpus.size() - 1) + " " + c.group(1);
      Client before = clients.get(key);
      clients.put(key, new Client(gpus.size() - 1, c.group(1), c.group(2).trim(), ns + (before == null ? 0 : before.gpuTimeNs())));
    }
    return new Accelerators(gpus, List.copyOf(clients.values()));
  }

  /**
   * The processes that used a GPU between two readings, {@code seconds} apart: each with the share of that time
   * the GPU worked for it, in %, the busiest first.
   */
  static List<SystemSampler.GpuProcess> busy(List<Client> before, List<Client> now, double seconds) {
    Map<String, Long> last = new HashMap<>();
    for (Client c : before) last.put(c.gpu() + " " + c.pid(), c.gpuTimeNs());
    List<SystemSampler.GpuProcess> processes = new ArrayList<>();
    if (seconds <= 0) return processes;
    for (Client c : now) {
      Long b = last.get(c.gpu() + " " + c.pid());
      if (b == null || c.gpuTimeNs() <= b) continue;
      double pct = Math.min(100, (c.gpuTimeNs() - b) / 1e9 / seconds * 100);
      processes.add(new SystemSampler.GpuProcess(c.gpu(), c.pid(), c.name(), Double.NaN, pct));
    }
    processes.sort((a, b) -> Double.compare(b.busyPct(), a.busyPct()));
    return processes;
  }

  /** {@code Metal 4}, from system_profiler's "Metal Support: Metal 4" (or the older "Metal Family: ..."). */
  static @Nullable String parseMetal(List<String> lines) {
    for (String line : lines) {
      String l = line.trim();
      if (l.startsWith("Metal Support:") || l.startsWith("Metal:")) return l.substring(l.indexOf(':') + 1).trim();
      if (l.startsWith("Metal Family:")) {
        Matcher m = Pattern.compile("Metal ?(\\d+)").matcher(l.substring(13));
        return m.find() ? "Metal " + m.group(1) : "Metal";
      }
    }
    return null;
  }

  /**
   * The physical disks of {@code diskutil list}, and for each the devices on it that hold file systems: its
   * partitions, and the APFS containers ({@code synthesized} disks) that live on them. Disk images are left out.
   * Returns physical disk -> {devices on it}.
   */
  static Map<String, List<String>> parseDiskutil(List<String> lines) {
    Pattern header = Pattern.compile("^/dev/(disk\\d+)\\s+\\(([^)]*)\\):");
    Pattern store = Pattern.compile("Physical Stores?\\s+(.*)$");
    Pattern row = Pattern.compile("^\\s*\\d+:\\s+(.*?)\\s+(disk\\d+s\\d+)\\s*$");
    Map<String, List<String>> physical = new LinkedHashMap<>();
    Map<String, List<String>> containerStores = new LinkedHashMap<>();
    String current = null;
    boolean isPhysical = false;
    for (String line : lines) {
      Matcher h = header.matcher(line);
      if (h.find()) {
        current = h.group(1);
        String kind = h.group(2);
        isPhysical = kind.contains("physical") && !kind.contains("disk image");
        if (isPhysical) physical.put(current, new ArrayList<>());
        continue;
      }
      if (current == null) continue;
      Matcher s = store.matcher(line.trim());
      if (!isPhysical && s.find()) {
        for (String part : s.group(1).split("[,\\s]+")) if (part.startsWith("disk")) containerStores.computeIfAbsent(current, k -> new ArrayList<>()).add(part);
        continue;
      }
      Matcher r = row.matcher(line);
      if (isPhysical && r.find()) physical.get(current).add(r.group(2));
    }
    // an APFS container belongs to the disk of its (first) physical store
    for (Map.Entry<String, List<String>> c : containerStores.entrySet()) {
      String disk = wholeDisk(c.getValue().get(0));
      List<String> devices = physical.get(disk);
      if (devices == null) continue;
      devices.removeAll(c.getValue());   // the partition is the container: count its file systems once
      devices.add(c.getKey());
    }
    return physical;
  }

  /** {@code disk0s2} -> {@code disk0}; {@code disk3s1s1} -> {@code disk3}. */
  static String wholeDisk(String device) {
    Matcher m = Pattern.compile("^(disk\\d+)").matcher(device);
    return m.find() ? m.group(1) : device;
  }

  /** Runs a macOS tool here; no lines when it fails or takes over 5 s. */
  static List<String> run(String... command) {
    try {
      ProcessOutput out = ExecUtil.execAndGetOutput(new GeneralCommandLine(command), 5000);
      return out.isTimeout() || out.getExitCode() != 0 ? List.of() : out.getStdoutLines();
    } catch (ExecutionException e) {
      return List.of();
    }
  }

  static List<String> run(String commandLine) {
    return run(commandLine.split(" "));
  }

  private static String unquote(String s) {
    s = s.trim();
    return s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"") ? s.substring(1, s.length() - 1) : s;
  }

  private static long number(@Nullable String s, long fallback) {
    if (s == null) return fallback;
    Matcher m = NUMBER.matcher(s);
    return m.find() ? Long.parseLong(m.group()) : fallback;
  }
}
