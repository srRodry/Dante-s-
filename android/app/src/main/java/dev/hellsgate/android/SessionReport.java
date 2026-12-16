package dev.hellsgate.android;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.io.BufferedReader;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Weight complete windows by duration. Never infer the active driver from the UI selection. */
final class SessionReport {
    private static final Pattern WINDOW = Pattern.compile(
            "PIXEL guest fps=([0-9.]+) frames=([0-9]+) time_us=([0-9]+) p95_ms=([0-9]+)"
                    + " p99_ms=([0-9]+) max_ms=([0-9.]+) over50=([0-9]+) front=([0-9]+x[0-9]+)");
    private static final Pattern PERF = Pattern.compile(
            "PERF: guest ([0-9]+\\.[0-9]+) fps \\(([0-9]+) frames in ([0-9]+\\.[0-9]+) s\\), "
                    + "worst frame ([0-9]+) ms, ([0-9]+) over 50 ms");
    private static final Pattern RESIZED = Pattern.compile("RENDER SIZE: [0-9]+x[0-9]+ -> ([0-9]+x[0-9]+)");
    private static final Pattern CACHE = Pattern.compile("driver pipeline cache (empty|loaded) \\(([0-9]+) bytes\\)");
    private static final Pattern DEVICE = Pattern.compile("Vulkan device '([^'\\r\\n]+)': API ([0-9.]+)");
    private static final Pattern LOADED = Pattern.compile("Vulkan driver: loaded ([^\\r\\n]+?) with libadrenotools");

    static File file(Context c) { return file(c, false); }

    static File file(Context c, boolean previous) {
        return new File(GamePaths.root(c), previous ? "logs/previous-game.log" : "logs/dantes_inferno.log");
    }

    static void rotate(Context c) {
        File log = file(c);
        SessionRecord.rotate(c);
        try {
            if (!log.isFile()) {
                java.nio.file.Files.deleteIfExists(file(c, true).toPath());
                return;
            }
            java.nio.file.Files.move(log.toPath(), file(c, true).toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            DiagLog.line("SDK log rotation failed: " + e);
        }
    }

    static boolean lost(String text) {
        return text.contains("Graphics device lost") || text.contains("VK_ERROR_DEVICE_LOST")
                || text.contains("PIXEL Vulkan submit failed result=-4 ");
    }

    static boolean queueFailure(String text) {
        return text.contains("Failed to submit a Vulkan command buffer")
                || text.contains("Failed to await submission completion Vulkan fences");
    }

    static boolean menuExit(String text) {
        int menu = text.lastIndexOf("MENU: quit to desktop selected");
        int done = text.lastIndexOf("Execution complete");
        return menu >= 0 && done > menu && text.lastIndexOf("Title terminated; hard-exiting process.") > done
                && !lost(text) && !queueFailure(text);
    }

    static String read(Context c) {
        return read(c, false);
    }

    static String read(Context c, boolean previous) {
        String request = SessionRecord.summary(c, previous);
        try (BufferedReader log = java.nio.file.Files.newBufferedReader(file(c, previous).toPath(), StandardCharsets.UTF_8)) {
            StringBuilder relevant = new StringBuilder();
            String line;
            while ((line = log.readLine()) != null) {
                if (line.contains("PIXEL Vulkan ") || line.contains("PIXEL guest") || line.contains("PERF: guest")
                        || line.contains("RENDER SIZE:") || line.contains("Vulkan device '") || line.contains("Vulkan driver:")
                        || line.contains("MENU: quit to desktop selected") || line.contains("Execution complete")
                        || line.contains("Title terminated; hard-exiting process.") || line.contains("driver pipeline cache ")
                        || line.contains("using the system driver") || lost(line) || queueFailure(line)) {
                    relevant.append(line).append('\n');
                }
            }
            return parse(relevant.toString()) + (request.isEmpty() ? "" : "\n" + request);
        } catch (IOException e) {
            if (!request.isEmpty()) return request + "\nO jogo não gerou o registro do SDK.";
            return "Sem registro de partida. As medições aparecem depois da primeira execução.";
        }
    }

    private static long sampleTime(String text, int sample) {
        int start = text.lastIndexOf('\n', sample) + 1;
        if (sample - start < 25 || text.charAt(start) != '[' || text.charAt(start + 24) != ']') return -1;
        try {
            String stamp = text.substring(start + 1, start + 24).replace(' ', 'T');
            return java.time.LocalDateTime.parse(stamp).toInstant(java.time.ZoneOffset.UTC).toEpochMilli();
        } catch (java.time.DateTimeException invalid) {
            return -1;
        }
    }

    // The stock sampler reports rounded rates and durations, without a latency histogram.
    // Include intervals with no progress, and never count a previous build's samples twice.
    private static String upstreamSummary(String text, String empty) {
        Matcher m = PERF.matcher(text);
        double elapsed = 0, latest = 0;
        long previousTime = -1;
        long total = 0, peak = 0, slow = 0;
        // Report complete windows closest to the last minute. Keep the opening
        // in the full-session average even when it includes a long loading pause.
        java.util.ArrayDeque<double[]> recent = new java.util.ArrayDeque<>();
        double recentTime = 0;
        long recentFrames = 0, recentSlow = 0;
        while (m.find()) {
            try {
                double fps = Double.parseDouble(m.group(1)), seconds = Double.parseDouble(m.group(3));
                long count = Long.parseLong(m.group(2)), worst = Long.parseLong(m.group(4));
                long over = Long.parseLong(m.group(5));
                if (!Double.isFinite(seconds) || !Double.isFinite(fps) || seconds <= 0 || over > count) continue;
                // Millisecond timestamps refine a rounded duration only when consistent
                // with it. Ignore clock changes, missing samples and unrelated log lines.
                long current = sampleTime(text, m.start());
                double delta = (current - previousTime) / 1000.0;
                if (previousTime >= 0 && current > previousTime && Math.abs(delta - seconds) <= 0.052) seconds = delta;
                previousTime = current;
                latest = fps;
                elapsed += seconds;
                total += count;
                peak = Math.max(peak, worst);
                slow += over;
                recent.addLast(new double[]{seconds, count, over});
                recentTime += seconds;
                recentFrames += count;
                recentSlow += over;
                while (recent.size() > 1 && recentTime - recent.getFirst()[0] / 2 >= 60.0) {
                    double[] first = recent.removeFirst();
                    recentTime -= first[0];
                    recentFrames -= (long) first[1];
                    recentSlow -= (long) first[2];
                }
            } catch (NumberFormatException ignored) { /* partial or malformed line */ }
        }
        if (elapsed == 0) return empty;
        java.util.Locale locale = java.util.Locale.forLanguageTag("pt-BR");
        String stats = String.format(locale,
                "Média estimada de %.1f FPS em %.1f s · %d quadros%n%d intervalos acima de 50 ms · Pico de %d ms%nÚltima amostra · %.1f FPS",
                total / elapsed, elapsed, total, slow, peak, latest);
        if (elapsed > recentTime && elapsed >= 60.0 && recentTime > 0) {
            stats += String.format(locale, "%nÚltimos %.0f s · %.1f FPS · %d intervalos acima de 50 ms",
                    recentTime, recentFrames / recentTime, recentSlow);
        }
        return stats;
    }

    static String parse(String text) {
        Matcher m = WINDOW.matcher(text);
        String summary = "Ainda não há uma janela completa de medição.";
        long frames = 0, micros = 0, slow = 0, firstFrames = 0, firstMicros = 0;
        int windows = 0;
        while (m.find()) {
            long count, duration, over;
            try {
                count = Long.parseLong(m.group(2));
                duration = Long.parseLong(m.group(3));
                over = Long.parseLong(m.group(7));
            } catch (NumberFormatException bad) { continue; }
            if (duration <= 0 || count <= 0 || over > count) continue;
            if (windows++ == 0) { firstFrames = count; firstMicros = duration; }
            frames += count;
            micros += duration;
            slow += over;
            summary = m.group(1) + " FPS   ·   P95 " + m.group(4) + " ms   ·   P99 " + m.group(5)
                    + " ms   ·   " + m.group(8) + "\n" + m.group(2) + " quadros   ·   "
                    + m.group(7) + " acima de 50 ms   ·   Pico de " + m.group(6) + " ms";
        }
        if (windows > 1) {
            summary = String.format(java.util.Locale.forLanguageTag("pt-BR"),
                    "Média %.2f FPS em %.1f s · %d de %d quadros acima de 50 ms%nSem a primeira amostra: %.2f FPS%nÚltima amostra · %s",
                    frames * 1e6 / micros, micros / 1e6, slow, frames,
                    (frames - firstFrames) * 1e6 / (micros - firstMicros), summary);
        }
        if (windows == 0) summary = upstreamSummary(text, summary);
        Matcher cache = CACHE.matcher(text);
        if (cache.find()) summary += cache.group(1).equals("loaded")
                ? "\nCache Vulkan carregado · " + cache.group(2) + " bytes" : "\nCache Vulkan inicial vazio";
        Matcher resized = RESIZED.matcher(text);
        if (windows == 0 && resized.find()) summary += "\nResolução interna · " + resized.group(1);
        Matcher device = DEVICE.matcher(text);
        if (device.find()) summary += "\n" + device.group(1) + " · Vulkan " + device.group(2);
        Matcher loaded = LOADED.matcher(text);
        if (text.contains("using the system driver")) summary += "\nO driver personalizado falhou. O sistema assumiu.";
        else if (loaded.find()) summary += "\nBiblioteca carregada: " + new File(loaded.group(1)).getName();
        else summary += "\nSem confirmação de driver personalizado.";
        if (text.contains("PIXEL Vulkan render_path=classic")) summary += "\nVulkan · passes clássicos";
        else if (text.contains("PIXEL Vulkan render_path=dynamic")) summary += "\nVulkan · renderização dinâmica";
        if (text.contains("PIXEL Vulkan pipeline workers=0 ") && text.contains(" async=false"))
            summary += "\nCompilação síncrona";
        if (text.contains("Vulkan driver: TU_DEBUG=sysmem")) summary += "\nSysmem solicitado";
        if (lost(text)) summary = "Perda do dispositivo Vulkan. A partida foi interrompida.\n" + summary;
        else if (queueFailure(text)) summary = "Falha na fila de comandos Vulkan.\n" + summary;
        else if (menuExit(text)) summary = "Partida encerrada pelo menu.\n" + summary;
        return summary;
    }
}
