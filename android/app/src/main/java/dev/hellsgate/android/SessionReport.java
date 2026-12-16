package dev.hellsgate.android;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Summarizes the last sample only. Never infer the active driver from the UI selection. */
final class SessionReport {
    private static final Pattern WINDOW = Pattern.compile(
            "PIXEL guest fps=([0-9.]+) frames=([0-9]+) time_us=([0-9]+) p95_ms=([0-9]+)"
                    + " p99_ms=([0-9]+) max_ms=([0-9.]+) over50=([0-9]+) front=([0-9]+x[0-9]+)");
    private static final Pattern LOADED = Pattern.compile("Vulkan driver: loaded ([^\\r\\n]+?) with libadrenotools");

    static File file(Context c) { return new File(GamePaths.root(c), "logs/dantes_inferno.log"); }

    static void rotate(Context c) {
        File log = file(c);
        if (!log.isFile()) return;
        try {
            java.nio.file.Files.move(log.toPath(), log.toPath().resolveSibling("previous-game.log"),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            DiagLog.line("SDK log rotation failed: " + e);
        }
    }

    static String read(Context c) {
        try (RandomAccessFile log = new RandomAccessFile(file(c), "r")) {
            long length = log.length();
            if (length <= 393216) {
                byte[] complete = new byte[(int) length];
                log.readFully(complete);
                return parse(new String(complete, StandardCharsets.UTF_8));
            }
            byte[] head = new byte[131072], tail = new byte[262144];
            log.readFully(head);
            log.seek(length - tail.length);
            log.readFully(tail);
            return parse(new String(head, StandardCharsets.UTF_8) + "\n"
                    + new String(tail, StandardCharsets.UTF_8));
        } catch (IOException e) {
            return "Sem registro de partida. As medições aparecem depois da primeira execução.";
        }
    }

    static String parse(String text) {
        Matcher m = WINDOW.matcher(text);
        String summary = "Ainda não há uma janela completa de medição.";
        while (m.find()) {
            summary = m.group(1) + " FPS   ·   P95 " + m.group(4) + " ms   ·   P99 " + m.group(5)
                    + " ms   ·   " + m.group(8) + "\n" + m.group(2) + " quadros   ·   "
                    + m.group(7) + " acima de 50 ms   ·   Pico de " + m.group(6) + " ms";
        }
        Matcher loaded = LOADED.matcher(text);
        if (text.contains("using the system driver")) summary += "\nO driver personalizado falhou. O sistema assumiu.";
        else if (loaded.find()) summary += "\nBiblioteca carregada: " + new File(loaded.group(1)).getName();
        else summary += "\nSem confirmação de driver personalizado.";
        if (text.contains("Graphics device lost")) summary += "\nPerda do dispositivo Vulkan. Teste outro driver.";
        return summary;
    }
}
