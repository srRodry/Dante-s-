package dev.hellsgate.android;

import android.content.Context;
import android.content.Intent;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Seed a new lower resolution with the previous clean session's driver cache.
 * Keep the upstream plugin's independent per-resolution storage and UUID check. */
final class PipelineCache {
    private static final long LIMIT = 32L << 20;
    private static final Pattern DEVICE = Pattern.compile("vendor 0x([a-fA-F0-9]+), device 0x([a-fA-F0-9]+),");
    private static final Pattern SAVED = Pattern.compile("saved driver pipeline cache \\(([0-9]+) bytes\\)");

    private PipelineCache() {}

    /** Called on SDLThread before nativeRunMain. Failure must never block startup. */
    static void prepare(Context context, Intent intent, String[] args) {
        if (!intent.getBooleanExtra("seed_cache", false)) return;
        try {
            String size = intent.getStringExtra("size");
            if (!allowedSize(size) || PerformanceProfile.NATIVE_SIZE.equals(size)) return;
            String root = null;
            for (String arg : args) {
                if (arg.startsWith("--cache_root=")) root = arg.substring("--cache_root=".length());
                if (arg.startsWith("--vulkan_custom_driver_tu_debug=")) return;
            }
            if (root == null) return;
            File destination = new File(root);
            String key = destination.getName();
            File base = new File(GamePaths.cache(context), "upstream-088");
            if (!destination.equals(new File(new File(base, size), key)) || !key.endsWith("-dynamic")) return;
            File folder = new File(destination, "shaders/local");
            if (folder.exists()) return;
            Properties last = SessionRecord.read(context, true);
            String from = last.getProperty("size");
            if (!allowedSize(from) || from.equals(size) || !"false".equals(last.getProperty("reference"))
                    || !"true".equals(last.getProperty("vulkan_dynamic_rendering"))
                    || last.containsKey("vulkan_custom_driver_tu_debug")
                    || !last.getProperty("driver", "").equals(intent.getStringExtra("driver"))) return;
            File source = new File(new File(new File(base, from), key), "shaders/local");
            if (!source.isDirectory()) return;

            StringBuilder evidence = new StringBuilder();
            long length = 0;
            String device = "";
            try (BufferedReader in = Files.newBufferedReader(SessionReport.file(context, true).toPath())) {
                String line;
                while ((line = in.readLine()) != null) {
                    if (SessionReport.lost(line) || SessionReport.queueFailure(line)
                            || line.contains("using the system driver") || line.contains("failed to save the driver pipeline cache")) return;
                    if (line.contains("Vulkan device '")) {
                        Matcher ids = DEVICE.matcher(line);
                        if (ids.find()) device = String.format(Locale.ROOT, "%04X%08X_",
                                Integer.parseUnsignedInt(ids.group(1), 16), Integer.parseUnsignedInt(ids.group(2), 16));
                    }
                    if (line.contains("saved driver pipeline cache")) {
                        Matcher saved = SAVED.matcher(line);
                        if (saved.find()) length = Long.parseLong(saved.group(1));
                    }
                    if (line.contains("MENU: quit") || line.contains("Execution complete") || line.contains("Title terminated"))
                        evidence.append(line).append('\n');
                }
            }
            if (!SessionReport.menuExit(evidence.toString()) || device.isEmpty() || length <= 32 || length > LIMIT) return;
            final String prefix = device;
            File[] blobs = source.listFiles((dir, name) -> name.startsWith(prefix) && name.endsWith(".vkpc"));
            if (blobs == null || blobs.length != 1) return;
            if (copy(blobs[0].toPath(), folder.toPath(), length))
                DiagLog.line("PIXEL vkpc copied bytes=" + length + " from=" + from + " to=" + size);
        } catch (IOException | RuntimeException failure) {
            DiagLog.line("PIXEL vkpc skipped: " + failure.getClass().getSimpleName());
        }
    }

    private static boolean allowedSize(String value) {
        return java.util.Arrays.asList(PerformanceProfile.SIZES).contains(value);
    }

    // Follow the upstream {vendor}{device}_{cacheUUID}.vkpc naming contract.
    static boolean copy(Path source, Path folder, long length) throws IOException {
        if (length <= 32 || length > LIMIT || !Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS)
                || Files.size(source) != length || Files.exists(folder)) return false;
        byte[] header = new byte[32];
        try (InputStream input = Files.newInputStream(source)) {
            new java.io.DataInputStream(input).readFully(header);
        }
        ByteBuffer b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        int headerLength = b.getInt();
        if (headerLength < 32 || headerLength >= length || b.getInt() != 1) return false;
        StringBuilder expected = new StringBuilder(String.format(Locale.ROOT, "%04X%08X_", b.getInt(), b.getInt()));
        for (int i = 16; i < 32; ++i) expected.append(String.format(Locale.ROOT, "%02x", header[i] & 255));
        if (!source.getFileName().toString().equals(expected + ".vkpc")) return false;
        Files.createDirectories(folder);
        Path temp = Files.createTempFile(folder, "seed-", ".tmp");
        try {
            try (InputStream in = Files.newInputStream(source);
                 java.io.OutputStream out = Files.newOutputStream(temp)) {
                byte[] block = new byte[65536];
                long remaining = length;
                while (remaining > 0) {
                    int n = in.read(block, 0, (int)Math.min(remaining, block.length));
                    if (n <= 0) return false;
                    out.write(block, 0, n);
                    remaining -= n;
                }
                if (in.read() != -1) return false;
            }
            Files.move(temp, folder.resolve(source.getFileName()));
            return true;
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
