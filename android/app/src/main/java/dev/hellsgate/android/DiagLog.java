package dev.hellsgate.android;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.system.Os;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Writes a live diagnostic log to Download/HellsGate/ (visible in the Files app): device info,
 * why the previous run ended, opt-in logcat, native stdout/stderr, Java and native crashes.
 */
final class DiagLog {
    private static FileOutputStream out;
    private static volatile boolean running;
    private static Process logcat;
    private static ParcelFileDescriptor pfd;
    static String displayPath = "(log unavailable)";

    private DiagLog() {}

    static synchronized void init(Context ctx) {
        if (out != null) return;
        try {
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
            String name = "hellsgate-log-" + stamp + ".txt";
            ContentResolver cr = ctx.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/HellsGate");
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IllegalStateException("MediaStore insert failed");
            pfd = cr.openFileDescriptor(uri, "w");
            out = new FileOutputStream(pfd.getFileDescriptor());
            displayPath = "Download/HellsGate/" + name;
            // Only the game process writes the pointer. The launcher reads
            // it from disk even if Android killed the runtime during play.
            android.util.AtomicFile pointer = SessionRecord.pointer(ctx, false);
            FileOutputStream dest = null;
            try {
                dest = pointer.startWrite();
                dest.write(uri.toString().getBytes(StandardCharsets.UTF_8));
                pointer.finishWrite(dest);
            } catch (java.io.IOException e) {
                pointer.failWrite(dest);
                line("Log reference unavailable: " + e);
            }
        } catch (Throwable t) {
            displayPath = "(log unavailable: " + t + ")";
            return;
        }

        line("Hell's Gate Android log " + displayPath);
        line("Device: " + Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.DEVICE + ", "
                + Build.HARDWARE + ", SoC " + (Build.VERSION.SDK_INT >= 31 ? Build.SOC_MODEL : "?")
                + ")");
        line("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + "), ABIs "
                + java.util.Arrays.toString(Build.SUPPORTED_ABIS));
        line("Page size: " + android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE));
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ((ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
        line("RAM total " + (mi.totalMem >> 20) + " MB, avail " + (mi.availMem >> 20) + " MB");
        previousExits(ctx);

        // Native stdout/stderr (spdlog, fprintf, abort messages) go to the same file.
        try {
            FileDescriptor fd = pfd.getFileDescriptor();
            Os.dup2(fd, 1);
            Os.dup2(fd, 2);
        } catch (Throwable t) {
            line("dup2 failed: " + t);
        }

        try {
            System.loadLibrary("crashlog");
            installNative();
            nativeReady = true;
            line("Native crash handler installed");
        } catch (Throwable t) {
            line("Native crash handler unavailable: " + t);
        }

        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
            StringWriter sw = new StringWriter();
            e.printStackTrace(new PrintWriter(sw));
            line("=== JAVA CRASH in " + thread.getName() + " ===\n" + sw);
            if (prev != null) prev.uncaughtException(thread, e);
        });

        final android.os.PowerManager pm = ctx.getSystemService(android.os.PowerManager.class);
        Thread perf = new Thread(() -> perfLoop(pm), "diag-perf");
        perf.setDaemon(true);
        perf.start();
    }

    static synchronized void startSession(boolean detailed) {
        if (out == null || running) return;
        running = true;
        profilerEnabled = detailed;
        line("Profiler " + (profilerEnabled ? "enabled" : "disabled"));
        if (profilerEnabled) {
            Thread t = new Thread(DiagLog::pumpLogcat, "diag-logcat");
            t.setDaemon(true);
            t.start();
        }
    }

    static synchronized void stopSession() {
        running = false;
        profilerEnabled = false;
        if (logcat != null) logcat.destroy();
        logcat = null;
    }

    static void export(Context c, Uri destination) throws java.io.IOException {
        export(c, destination, false);
    }

    static void export(Context c, Uri destination, boolean previous) throws java.io.IOException {
        try (java.io.OutputStream raw = c.getContentResolver().openOutputStream(destination, "w")) {
            if (raw == null) throw new java.io.IOException("Destino indisponível");
            try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(
                    new java.io.BufferedOutputStream(raw))) {
                zip.setLevel(1);
                byte[] block = new byte[65536];
                java.io.File sdkLog = SessionReport.file(c, previous);
                if (sdkLog.isFile()) {
                    try (java.io.FileInputStream input = new java.io.FileInputStream(sdkLog)) {
                        append(zip, "dantes_inferno.log", input, block);
                    }
                }
                java.io.InputStream deviceLog = null;
                try {
                    Uri uri = Uri.parse(new String(SessionRecord.pointer(c, previous).readFully(), StandardCharsets.UTF_8));
                    if ("content".equals(uri.getScheme()) && MediaStore.AUTHORITY.equals(uri.getAuthority())) {
                        deviceLog = c.getContentResolver().openInputStream(uri);
                    }
                } catch (java.io.IOException | SecurityException ignored) { /* user removed the log */ }
                if (deviceLog != null) {
                    try (java.io.InputStream input = deviceLog) { append(zip, "android.txt", input, block); }
                }
                byte[] request = SessionRecord.details(c, previous);
                if (request.length > 0) {
                    zip.putNextEntry(new java.util.zip.ZipEntry("partida.txt"));
                    zip.write(request);
                    zip.closeEntry();
                }
                zip.putNextEntry(new java.util.zip.ZipEntry("resumo.txt"));
                zip.write(SessionReport.read(c, previous).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }

    private static void append(java.util.zip.ZipOutputStream zip, String name, java.io.InputStream input,
                               byte[] block) throws java.io.IOException {
        zip.putNextEntry(new java.util.zip.ZipEntry(name));
        int n;
        while ((n = input.read(block)) != -1) zip.write(block, 0, n);
        zip.closeEntry();
    }

    private static void previousExits(Context ctx) {
        if (Build.VERSION.SDK_INT < 30) return;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            List<ApplicationExitInfo> list = am.getHistoricalProcessExitReasons(
                    ctx.getPackageName(), 0, 5);
            line("--- previous process exits (newest first) ---");
            for (ApplicationExitInfo i : list) {
                line(new Date(i.getTimestamp()) + " process=" + i.getProcessName() + " pid=" + i.getPid()
                        + " reason=" + i.getReason() + " status="
                        + i.getStatus() + " importance=" + i.getImportance() + " pss="
                        + (i.getPss() >> 10) + "MB rss=" + (i.getRss() >> 10) + "MB desc="
                        + i.getDescription() + " (" + reasonName(i.getReason()) + ")");
            }
            line("--- end previous exits ---");
        } catch (Throwable t) {
            line("exit info unavailable: " + t);
        }
    }

    static String reasonName(int r) {
        switch (r) {
            case ApplicationExitInfo.REASON_CRASH: return "JAVA_CRASH";
            case ApplicationExitInfo.REASON_CRASH_NATIVE: return "NATIVE_CRASH";
            case ApplicationExitInfo.REASON_ANR: return "ANR";
            case ApplicationExitInfo.REASON_LOW_MEMORY: return "LOW_MEMORY_KILL";
            case ApplicationExitInfo.REASON_SIGNALED: return "SIGNALED";
            case ApplicationExitInfo.REASON_EXIT_SELF: return "EXIT_SELF";
            case ApplicationExitInfo.REASON_USER_REQUESTED: return "USER_REQUESTED";
            case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE: return "INIT_FAILURE";
            case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE: return "EXCESSIVE_RESOURCES";
            default: return "OTHER";
        }
    }

    private static void pumpLogcat() {
        try {
            // Info and up: framework Debug/Verbose tags (InputTransport logs every touch sample,
            // InputMethodManager every input event) filled 95% of the file otherwise.
            Process p;
            synchronized (DiagLog.class) {
                if (!running || !profilerEnabled || logcat != null) return;
                logcat = p = new ProcessBuilder("logcat", "--pid=" + android.os.Process.myPid(),
                        "-v", "threadtime", "*:I").redirectErrorStream(true).start();
            }
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String s;
            while ((s = r.readLine()) != null) {
                // Mesa drivers (Turnip) read their vendor.mesa.* options as system properties,
                // which apps may not read: bionic warns twice per shader compile, ~800 lines a run.
                if (s.contains("Access denied finding property")) continue;
                // threadtime format: "MM-DD HH:MM:SS.mmm  PID  TID P Tag: msg"; P at column 31.
                if (overCap() && !(s.length() > 31 && (s.charAt(31) == 'E' || s.charAt(31) == 'F'))) {
                    continue;
                }
                bulk(s);
            }
        } catch (Throwable t) {
            line("logcat pump stopped: " + t);
        }
    }

    /** Every 5 s: per-thread CPU use of this process (top threads) and the thermal state. */
    private static void perfLoop(android.os.PowerManager pm) {
        final long hz = android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK);
        java.util.Map<String, Long> prev = new java.util.HashMap<>();
        long prevWall = System.nanoTime();
        while (true) {
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                return;
            }
            if (!running || !profilerEnabled) {
                if (running) {
                    line("PIXEL thermal=" + (pm == null ? -1 : pm.getCurrentThermalStatus())
                            + " native_heap_mb=" + (android.os.Debug.getNativeHeapAllocatedSize() >> 20));
                }
                prev.clear();
                prevWall = System.nanoTime();
                continue;
            }
            java.util.Map<String, Long> cur = new java.util.HashMap<>();
            java.util.Map<String, Long> curSys = new java.util.HashMap<>();
            java.util.Map<String, Long> curFlt = new java.util.HashMap<>();
            java.util.Map<String, String> states = new java.util.HashMap<>();
            java.util.Map<String, String> names = new java.util.HashMap<>();
            java.io.File[] tasks = new java.io.File("/proc/self/task").listFiles();
            if (tasks == null) continue;
            for (java.io.File t : tasks) {
                try {
                    String stat = new String(java.nio.file.Files.readAllBytes(
                            new java.io.File(t, "stat").toPath()), StandardCharsets.US_ASCII);
                    int l = stat.indexOf('('), r = stat.lastIndexOf(')');
                    String name = stat.substring(l + 1, r);
                    String[] f = stat.substring(r + 2).split(" ");
                    long ticks = Long.parseLong(f[11]) + Long.parseLong(f[12]);  // utime+stime
                    cur.put(t.getName(), ticks);
                    names.put(t.getName(), name);
                    curSys.put(t.getName(), Long.parseLong(f[12]));
                    curFlt.put(t.getName(), Long.parseLong(f[7]));  // minflt
                    states.put(t.getName(), f[0]);
                } catch (Throwable ignored) {
                }
            }
            long wall = System.nanoTime();
            double secs = (wall - prevWall) / 1e9;
            prevWall = wall;
            java.util.List<Object[]> rows = new java.util.ArrayList<>();
            double total = 0;
            for (java.util.Map.Entry<String, Long> e : cur.entrySet()) {
                Long before = prev.get(e.getKey());
                if (before == null) continue;
                double pct = (e.getValue() - before) * 100.0 / hz / secs;
                total += pct;
                if (pct >= 3) rows.add(new Object[] {pct, names.get(e.getKey()), e.getKey()});
            }
            // For pegged threads: user vs kernel split, state, current syscall, kernel wait point.
            StringBuilder peg = new StringBuilder();
            for (Object[] r : rows) {
                if ((double) r[0] < 90) continue;
                String tid = (String) r[2];
                Long s0 = prevSys.get(tid), s1 = curSys.get(tid);
                double sysPct = (s0 != null && s1 != null) ? (s1 - s0) * 100.0 / hz / secs : -1;
                Long f0 = prevFlt.get(tid), f1 = curFlt.get(tid);
                long faultsPerSec = (f0 != null && f1 != null) ? (long) ((f1 - f0) / secs) : -1;
                peg.append(String.format(Locale.US,
                        " [%s/%s state=%s kernel=%.0f%% minflt/s=%d syscall=%s wchan=%s %s]",
                        r[1], tid, states.get(tid), sysPct, faultsPerSec,
                        readSmall("/proc/self/task/" + tid + "/syscall"),
                        readSmall("/proc/self/task/" + tid + "/wchan"),
                        statusFields("/proc/self/task/" + tid + "/status")));
            }
            prevSys = curSys;
            prevFlt = curFlt;
            prev = cur;
            if (peg.length() > 0) line("PERF: pegged threads:" + peg);
            if (rows.isEmpty() && total < 5) continue;
            rows.sort((a, b) -> Double.compare((double) b[0], (double) a[0]));
            StringBuilder sb = new StringBuilder();
            sb.append(String.format(Locale.US, "PERF: process CPU %.0f%% (100%% = one core)", total));
            if (Build.VERSION.SDK_INT >= 29 && pm != null) {
                sb.append(", thermal ").append(pm.getCurrentThermalStatus());
            }
            sb.append(" | top threads:");
            for (int i = 0; i < Math.min(8, rows.size()); i++) {
                Object[] r = rows.get(i);
                sb.append(String.format(Locale.US, " %s/%s %.0f%%", r[1], r[2], (double) r[0]));
            }
            line(sb.toString());

            // Sample the hottest thread while it is pegged: up to 4 profiles, 30 s apart.
            Object[] top = rows.isEmpty() ? null : rows.get(0);
            // Rotate: hottest thread, GPU command processor, audio worker.
            String want = profilesTaken % 3 == 1 ? "GPU Commands"
                    : profilesTaken % 3 == 2 ? "Audio Worker" : null;
            if (top != null && want != null) {
                for (Object[] r : rows) {
                    if (((String) r[1]).startsWith(want)) { top = r; break; }
                }
            }
            boolean gpuTurn = want != null;
            // A thread pegged near 100% (possible hang): always allowed, every 20 s.
            boolean pegged = top != null && (double) top[0] >= 95;
            peggedTicks = pegged ? peggedTicks + 1 : 0;
            boolean hang = peggedTicks >= 2 && profilesTaken < 12
                    && System.nanoTime() - lastProfile > 20_000_000_000L;
            if (profilerEnabled && top != null && (hang || (((double) top[0] >= 70 || gpuTurn) && profilesTaken < 6
                    && System.nanoTime() - lastProfile > 30_000_000_000L)) && nativeReady) {
                profilesTaken++;
                lastProfile = System.nanoTime();
                line("PERF: profiling thread " + top[1] + "/" + top[2] + " for 5 s");
                try {
                    profileThread(Integer.parseInt((String) top[2]), 5000);
                } catch (Throwable t) {
                    line("profiler unavailable: " + t);
                }
            }
        }
    }

    private static java.util.Map<String, Long> prevSys = new java.util.HashMap<>();
    private static java.util.Map<String, Long> prevFlt = new java.util.HashMap<>();

    /** SigPnd/ShdPnd/SigBlk and context switch counts from a task's status file. */
    private static String statusFields(String path) {
        StringBuilder sb = new StringBuilder();
        try {
            for (String l : java.nio.file.Files.readAllLines(java.nio.file.Paths.get(path))) {
                if (l.startsWith("SigPnd") || l.startsWith("ShdPnd") || l.startsWith("SigBlk")
                        || l.startsWith("voluntary_ctxt") || l.startsWith("nonvoluntary_ctxt")) {
                    sb.append(l.replace("\t", "").replace("_ctxt_switches", "Cs")).append(' ');
                }
            }
        } catch (Throwable t) {
            return "status n/a";
        }
        return sb.toString().trim();
    }

    private static String readSmall(String path) {
        try {
            String v = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)),
                    StandardCharsets.US_ASCII).trim();
            return v.length() > 120 ? v.substring(0, 120) : v;
        } catch (Throwable t) {
            return "n/a";
        }
    }

    private static int profilesTaken;
    /** The sampling profiler interrupts game threads; diagnostics only (launcher option). */
    static volatile boolean profilerEnabled;
    private static int peggedTicks;
    private static long lastProfile;
    private static volatile boolean nativeReady;

    private static native void profileThread(int tid, int ms);

    // Read the SDK log only on explicit export. No live 50 ms polling loop.
    private static final long BULK_CAP = 64L << 20;
    private static volatile long bulkBytes;
    private static volatile boolean capNoted;

    private static boolean overCap() {
        if (bulkBytes < BULK_CAP) return false;
        if (!capNoted) {
            capNoted = true;
            line("--- log reached " + (BULK_CAP >> 20)
                    + " MB: from here only error/critical lines are copied ---");
        }
        return true;
    }

    private static void bulk(String s) {
        bulkBytes += s.length() + 1;
        line(s);
    }

    static synchronized void line(String s) {
        if (out == null) return;
        try {
            out.write((s + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
        }
    }

    private static native void installNative();
}
