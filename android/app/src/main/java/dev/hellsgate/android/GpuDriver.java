package dev.hellsgate.android;

import android.content.Context;
import android.net.Uri;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** One optional ARM64 Vulkan package. The system switch never deletes the imported driver. */
final class GpuDriver {
    private GpuDriver() {}

    private static File folder(Context c) { return new File(c.getFilesDir(), "gpu_driver"); }

    static File installed(Context c) {
        String name = GamePaths.prefs(c).getString("gpu_driver_library", "");
        if (name.isEmpty() || !new File(name).getName().equals(name)) return null;
        File file = new File(folder(c), name);
        return file.isFile() ? file : null;
    }

    static File library(Context c) {
        return GamePaths.prefs(c).getBoolean("system_driver", false) ? null : installed(c);
    }

    static String name(Context c) {
        return GamePaths.prefs(c).getString("gpu_driver_name", "Personalizado");
    }

    static String describe(Context c) { return library(c) == null ? "Sistema" : name(c); }

    static void useSystem(Context c, boolean system) {
        GamePaths.prefs(c).edit().putBoolean("system_driver", system).apply();
    }

    static String importFrom(Context c, Uri uri) throws IOException {
        File stage = new File(c.getFilesDir(), "gpu_driver.incoming");
        File previous = new File(c.getFilesDir(), "gpu_driver.previous");
        DirectorySwap.recover(folder(c), previous);
        GameImporter.deleteRecursively(stage);
        if (!stage.mkdir()) throw new IOException("Falha ao preparar o driver.");
        try {
            List<String> libs = new ArrayList<>();
            byte[] buffer = new byte[65536];
            try (InputStream raw = c.getContentResolver().openInputStream(uri)) {
                if (raw == null) throw new IOException("Arquivo indisponível.");
                BufferedInputStream in = new BufferedInputStream(raw);
                in.mark(8);
                int first = in.read();
                in.reset();
                if (first == 0x7f) {
                    libs.add("vulkan.custom.so");
                    copy(in, new File(stage, libs.get(0)), buffer, 256L << 20);
                } else {
                    try (ZipInputStream zip = new ZipInputStream(in)) {
                        long remaining = 256L << 20;
                        int count = 0;
                        ZipEntry entry;
                        while ((entry = zip.getNextEntry()) != null) {
                            if (++count > 256) throw new IOException("Muitos arquivos no pacote.");
                            String base = new File(entry.getName()).getName();
                            if (entry.isDirectory() || !(base.endsWith(".so") || base.equals("meta.json"))) continue;
                            if (base.indexOf('\\') >= 0 || base.indexOf('\0') >= 0)
                                throw new IOException("Nome de arquivo inválido.");
                            boolean lib = base.endsWith(".so");
                            remaining -= copy(zip, new File(stage, base), buffer,
                                    lib ? remaining : Math.min(remaining, 65536));
                            if (lib) libs.add(base);
                        }
                    }
                }
            }
            if (libs.isEmpty()) throw new IOException("Escolha um ZIP ou uma biblioteca .so para ARM64.");
            String library = "", label = "";
            File meta = new File(stage, "meta.json");
            if (meta.isFile()) {
                try {
                    JSONObject json = new JSONObject(new String(Files.readAllBytes(meta.toPath()),
                            java.nio.charset.StandardCharsets.UTF_8));
                    library = json.optString("libraryName", "");
                    label = (json.optString("name", "") + " " + json.optString("driverVersion", "")).trim();
                } catch (org.json.JSONException ignored) { /* use unambiguous fallback below */ }
                meta.delete();
            }
            if (!libs.contains(library)) {
                if (libs.size() == 1) library = libs.get(0);
                else {
                    library = "";
                    for (String candidate : libs) {
                        if (!candidate.contains("vulkan")) continue;
                        if (!library.isEmpty()) throw new IOException("Mais de um driver Vulkan no ZIP.");
                        library = candidate;
                    }
                    if (library.isEmpty()) throw new IOException("Falta libraryName no meta.json.");
                }
            }
            // ELF64, little endian, shared object, EM_AARCH64.
            byte[] header = new byte[20];
            try (java.io.DataInputStream in = new java.io.DataInputStream(
                    new java.io.FileInputStream(new File(stage, library)))) {
                in.readFully(header);
            }
            if (header[0] != 127 || header[1] != 'E' || header[2] != 'L' || header[3] != 'F'
                    || header[4] != 2 || header[5] != 1 || header[16] != 3 || header[17] != 0
                    || (header[18] & 255) != 183 || header[19] != 0)
                throw new IOException("Biblioteca incompatível com Android ARM64.");
            if (label.isEmpty()) label = library;
            GameImporter.deleteRecursively(previous);
            DirectorySwap.commit(stage, folder(c), previous);
            GamePaths.prefs(c).edit().putString("gpu_driver_library", library)
                    .putString("gpu_driver_name", label).putBoolean("system_driver", false).apply();
            GameImporter.deleteRecursively(previous);
            return "Selecionado para a próxima execução: " + label;
        } finally {
            GameImporter.deleteRecursively(stage);
        }
    }

    private static long copy(InputStream input, File file, byte[] buf, long limit) throws IOException {
        if (!file.createNewFile()) throw new IOException("Arquivo repetido no ZIP.");
        long total = 0;
        try (FileOutputStream output = new FileOutputStream(file)) {
            int n;
            while ((n = input.read(buf)) != -1) {
                total += n;
                if (total > limit) throw new IOException("Pacote de driver muito grande.");
                output.write(buf, 0, n);
            }
        }
        return total;
    }
}
