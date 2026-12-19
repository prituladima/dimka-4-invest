package com.prituladima.plugin.intellij;

import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.util.SystemInfo;
import com.intellij.util.system.CpuArch;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.platform.mac.CoreFoundation;
import com.sun.jna.platform.mac.CoreFoundation.CFArrayRef;
import com.sun.jna.platform.mac.CoreFoundation.CFDictionaryRef;
import com.sun.jna.platform.mac.CoreFoundation.CFStringRef;
import com.sun.jna.platform.mac.CoreFoundation.CFTypeRef;
import com.sun.jna.platform.mac.IOKit.IOConnect;
import com.sun.jna.platform.mac.IOKit.IOService;
import com.sun.jna.platform.mac.IOKitUtil;
import com.sun.jna.platform.mac.SystemB;
import com.sun.jna.ptr.NativeLongByReference;
import com.sun.jna.ptr.PointerByReference;
import oshi.jna.platform.mac.IOKit;
import oshi.jna.platform.mac.IOKit.SMCKeyData;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * The CPU's and GPU's temperature and power on a Mac with Apple silicon, read without root, the way tools such
 * as macmon do: the temperatures from the SMC (keys {@code Tp..} and {@code Te..} of the performance and
 * efficiency cores, {@code Tg..} of the GPU), the power from the energy counters of IOReport's "Energy Model".
 * Both are private Apple interfaces: anything that fails leaves its value unknown (NaN) and never breaks the
 * monitor. One instance for the IDE, shared by every System Monitor.
 */
final class AppleSensors {
  private static final Logger LOG = Logger.getInstance(AppleSensors.class);
  private static final long MIN_INTERVAL_NS = 500_000_000L;   // two monitors reading at once share one reading

  /** °C and W, NaN where unknown. */
  record Reading(double cpuTemp, double gpuTemp, double cpuWatts, double gpuWatts) {
    static final Reading NONE = new Reading(Double.NaN, Double.NaN, Double.NaN, Double.NaN);
  }

  private static volatile @Nullable AppleSensors instance;
  private static volatile boolean failed;

  private final @Nullable Smc smc;
  private final @Nullable Energy energy;
  private Reading last = Reading.NONE;
  private long lastNanos;

  private AppleSensors() {
    smc = attempt("SMC", Smc::new);
    energy = attempt("IOReport", Energy::new);
  }

  /** Null outside macOS on Apple silicon, or when neither source can be opened. */
  static @Nullable AppleSensors get() {
    if (failed || !SystemInfo.isMac || !CpuArch.isArm64()) return null;
    AppleSensors s = instance;
    if (s != null) return s;
    synchronized (AppleSensors.class) {
      if (instance == null && !failed) {
        try {
          AppleSensors created = new AppleSensors();
          if (created.smc == null && created.energy == null) failed = true;
          else instance = created;
        } catch (LinkageError e) {   // no JNA in this IDE
          LOG.info("Apple silicon sensors unavailable: " + e);
          failed = true;
        }
      }
      return instance;
    }
  }

  synchronized Reading read() {
    long now = System.nanoTime();
    if (lastNanos != 0 && now - lastNanos < MIN_INTERVAL_NS) return last;
    double[] temps = smc == null ? new double[] {Double.NaN, Double.NaN} : smc.temps();
    double[] watts = energy == null ? new double[] {Double.NaN, Double.NaN} : energy.watts(now);
    lastNanos = now;
    return last = new Reading(temps[0], temps[1], watts[0], watts[1]);
  }

  /** Whether the energy counters could be opened: without them, the CPU's power is not offered. */
  boolean hasEnergy() {
    return energy != null;
  }

  private interface Opener<T> {
    T open() throws Exception;
  }

  private static <T> @Nullable T attempt(String what, Opener<T> opener) {
    try {
      return opener.open();
    } catch (Exception | LinkageError e) {
      LOG.info("Apple silicon " + what + " unavailable: " + e);
      return null;
    }
  }

  // ---- SMC: temperatures ------------------------------------------------------------------------------

  /** The SMC through IOKit, as OSHI opens it; its temperature keys found once, read each time. */
  private static final class Smc {
    private static final byte READ_BYTES = 5, READ_KEYINFO = 9, KEY_AT_INDEX = 8;
    private static final int KERNEL_INDEX = 2;
    private static final int FLT = key("flt ");

    private final IOConnect conn;
    private final List<Integer> cpuKeys = new ArrayList<>(), gpuKeys = new ArrayList<>();
    private final List<Integer> cpuSizes = new ArrayList<>(), gpuSizes = new ArrayList<>();

    Smc() throws Exception {
      IOService service = IOKitUtil.getMatchingService("AppleSMC");
      if (service == null) throw new IllegalStateException("no AppleSMC service");
      PointerByReference ref = new PointerByReference();
      int r = IOKit.INSTANCE.IOServiceOpen(service, SystemB.INSTANCE.mach_task_self(), 0, ref);
      service.release();
      if (r != 0) throw new IllegalStateException("IOServiceOpen " + r);
      conn = new IOConnect(ref.getValue());
      SMCKeyData count = readKey(key("#KEY"), 4, 0);
      int n = count == null ? 0 : ByteBuffer.wrap(count.bytes, 0, 4).getInt();   // big-endian
      for (int i = 0; i < n; i++) {
        SMCKeyData in = new SMCKeyData();
        in.data8 = KEY_AT_INDEX;
        in.data32 = i;
        SMCKeyData out = call(in);
        if (out == null) continue;
        String name = name(out.key);
        boolean cpu = name.startsWith("Tp") || name.startsWith("Te"), gpu = name.startsWith("Tg");
        if (!cpu && !gpu) continue;
        SMCKeyData info = keyInfo(out.key);
        if (info == null || info.keyInfo.dataType != FLT || info.keyInfo.dataSize != 4) continue;
        (cpu ? cpuKeys : gpuKeys).add(out.key);
        (cpu ? cpuSizes : gpuSizes).add(info.keyInfo.dataSize);
      }
      if (cpuKeys.isEmpty() && gpuKeys.isEmpty()) {
        IOKit.INSTANCE.IOServiceClose(conn);
        throw new IllegalStateException("no temperature keys among " + n);
      }
    }

    /** {cpu, gpu}: the average of their sensors that read a likely value, in °C. */
    double[] temps() {
      return new double[] {average(cpuKeys, cpuSizes), average(gpuKeys, gpuSizes)};
    }

    private double average(List<Integer> keys, List<Integer> sizes) {
      double sum = 0;
      int n = 0;
      for (int i = 0; i < keys.size(); i++) {
        SMCKeyData d = readKey(keys.get(i), sizes.get(i), FLT);
        if (d == null) continue;
        float c = ByteBuffer.wrap(d.bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).getFloat();
        if (c > 1 && c < 150) {
          sum += c;
          n++;
        }
      }
      return n == 0 ? Double.NaN : sum / n;
    }

    private @Nullable SMCKeyData keyInfo(int key) {
      SMCKeyData in = new SMCKeyData();
      in.key = key;
      in.data8 = READ_KEYINFO;
      return call(in);
    }

    private @Nullable SMCKeyData readKey(int key, int size, int type) {
      SMCKeyData in = new SMCKeyData();
      in.key = key;
      in.keyInfo.dataSize = size;
      in.keyInfo.dataType = type;
      in.data8 = READ_BYTES;
      return call(in);
    }

    private @Nullable SMCKeyData call(SMCKeyData in) {
      SMCKeyData out = new SMCKeyData();
      NativeLongByReference size = new NativeLongByReference(new NativeLong(out.size()));
      int r = IOKit.INSTANCE.IOConnectCallStructMethod(conn, KERNEL_INDEX, in, new NativeLong(in.size()), out, size);
      return r == 0 && out.result == 0 ? out : null;
    }

    private static int key(String s) {
      return (s.charAt(0) << 24) | (s.charAt(1) << 16) | (s.charAt(2) << 8) | s.charAt(3);
    }

    private static String name(int key) {
      return new String(new char[] {(char) (key >>> 24 & 0xff), (char) (key >>> 16 & 0xff), (char) (key >>> 8 & 0xff), (char) (key & 0xff)});
    }
  }

  // ---- IOReport: power --------------------------------------------------------------------------------

  /** libIOReport: private, but the source of powermetrics' and Activity Monitor's energy numbers. */
  private interface IOReport extends Library {
    IOReport INSTANCE = Native.load("IOReport", IOReport.class);

    Pointer IOReportCopyChannelsInGroup(CFStringRef group, @Nullable CFStringRef subgroup, long a, long b, long c);

    Pointer IOReportCreateSubscription(@Nullable Pointer a, Pointer desired, PointerByReference subscribed, long id, @Nullable Pointer b);

    Pointer IOReportCreateSamples(Pointer subscription, Pointer subscribed, @Nullable Pointer a);

    Pointer IOReportCreateSamplesDelta(Pointer before, Pointer now, @Nullable Pointer a);

    CFStringRef IOReportChannelGetChannelName(Pointer channel);

    CFStringRef IOReportChannelGetUnitLabel(Pointer channel);

    long IOReportSimpleGetIntegerValue(Pointer channel, @Nullable Pointer index);
  }

  private interface CF extends Library {
    CF INSTANCE = Native.load("CoreFoundation", CF.class);

    Pointer CFDictionaryCreateMutableCopy(@Nullable Pointer allocator, long capacity, Pointer dictionary);
  }

  /** The "Energy Model" counters, read as the energy used since the last reading. */
  private static final class Energy {
    private final Pointer subscription, subscribed;
    private final CFStringRef channelsKey = CFStringRef.createCFString("IOReportChannels");
    private Pointer previous;
    private long previousNanos;

    Energy() {
      CFStringRef group = CFStringRef.createCFString("Energy Model");
      Pointer channels;
      try {
        channels = IOReport.INSTANCE.IOReportCopyChannelsInGroup(group, null, 0, 0, 0);
      } finally {
        group.release();
      }
      if (channels == null) throw new IllegalStateException("no Energy Model channels");
      Pointer desired = CF.INSTANCE.CFDictionaryCreateMutableCopy(null, 0, channels);
      release(channels);
      PointerByReference subscribedRef = new PointerByReference();
      subscription = IOReport.INSTANCE.IOReportCreateSubscription(null, desired, subscribedRef, 0, null);
      release(desired);
      if (subscription == null || subscribedRef.getValue() == null) throw new IllegalStateException("no IOReport subscription");
      subscribed = subscribedRef.getValue();
      previous = IOReport.INSTANCE.IOReportCreateSamples(subscription, subscribed, null);
      previousNanos = System.nanoTime();
      if (previous == null) throw new IllegalStateException("no IOReport samples");
    }

    /**
     * {cpu, gpu} in W since the last reading. A CPU counter that did not move is unknown rather than 0 W:
     * some Macs and macOS versions leave it standing.
     */
    double[] watts(long nanos) {
      Pointer now = IOReport.INSTANCE.IOReportCreateSamples(subscription, subscribed, null);
      if (now == null) return new double[] {Double.NaN, Double.NaN};
      double seconds = (nanos - previousNanos) / 1e9;
      Pointer delta = IOReport.INSTANCE.IOReportCreateSamplesDelta(previous, now, null);
      release(previous);
      previous = now;
      previousNanos = nanos;
      if (delta == null || seconds < 0.25) {   // too short to tell, e.g. right after opening
        release(delta);
        return new double[] {Double.NaN, Double.NaN};
      }
      double cpu = 0, gpu = 0;
      boolean cpuSeen = false, gpuSeen = false;
      try {
        Pointer list = new CFDictionaryRef(delta).getValue(channelsKey);
        if (list != null) {
          CFArrayRef channels = new CFArrayRef(list);
          for (int i = 0; i < channels.getCount(); i++) {
            Pointer ch = channels.getValueAtIndex(i);
            String name = string(IOReport.INSTANCE.IOReportChannelGetChannelName(ch));
            if (name == null) continue;
            boolean isCpu = name.endsWith("CPU Energy"), isGpu = name.endsWith("GPU Energy");
            if (!isCpu && !isGpu) continue;
            double joules = IOReport.INSTANCE.IOReportSimpleGetIntegerValue(ch, null)
                * scale(string(IOReport.INSTANCE.IOReportChannelGetUnitLabel(ch)));
            if (isCpu) {
              cpu += joules;
              cpuSeen = true;
            } else {
              gpu += joules;
              gpuSeen = true;
            }
          }
        }
      } finally {
        release(delta);
      }
      return new double[] {cpuSeen && cpu > 0 ? cpu / seconds : Double.NaN, gpuSeen ? gpu / seconds : Double.NaN};
    }

    /** J per unit of the counter. */
    private static double scale(@Nullable String unit) {
      if (unit == null) return 1e-3;
      return switch (unit.trim()) {
        case "nJ" -> 1e-9;
        case "uJ", "µJ" -> 1e-6;
        case "J" -> 1;
        default -> 1e-3;   // mJ
      };
    }

    private static @Nullable String string(@Nullable CFStringRef s) {
      return s == null || s.getPointer() == null ? null : s.stringValue();
    }

    private static void release(@Nullable Pointer p) {
      if (p != null) CoreFoundation.INSTANCE.CFRelease(new CFTypeRef(p));
    }
  }
}
