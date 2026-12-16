package dev.hellsgate.android;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Read only the known TU2 payload, never unpack archive paths. */
final class TitleUpdate {
    private static final int LENGTH = 2205696;
    private static final String HASH = "f49c87b8d16ef0eed693c134458ccb2bd05481ef24f38b7c6d60d532163d2290";

    static void install(InputStream source, File destination) throws IOException {
        if (source == null) throw new IOException("Não foi possível ler a atualização.");
        try (BufferedInputStream input = new BufferedInputStream(source)) {
            input.mark(4);
            boolean zip = input.read() == 'P' && input.read() == 'K';
            input.reset();
            if (!zip) {
                verify(input, destination);
                return;
            }
            try (ZipInputStream archive = new ZipInputStream(input)) {
                byte[] buffer = new byte[32768];
                int remaining = 64 * 1024 * 1024;
                for (int i = 0; i < 256; i++) {
                    ZipEntry e = archive.getNextEntry();
                    if (e == null) break;
                    String name = e.getName().replace('\\', '/');
                    if (name.equalsIgnoreCase("tu/default.xexp") || name.equalsIgnoreCase("game/default.xexp")
                            || name.equalsIgnoreCase("default.xexp")) {
                        verify(archive, destination);
                        return;
                    }
                    int n;
                    while ((n = archive.read(buffer)) != -1) {
                        if ((remaining -= n) < 0) throw new IOException("Selecione o arquivo default.xexp extraído.");
                    }
                }
            }
            throw new IOException("TU2 ausente. Use o ZIP portátil 0.8.8-beta ou default.xexp.");
        }
    }

    private static void verify(InputStream input, File destination) throws IOException {
        byte[] bytes = new byte[LENGTH];
        int offset = 0;
        while (offset < LENGTH) {
            int n = input.read(bytes, offset, LENGTH - offset);
            if (n <= 0) break;
            offset += n;
        }
        try {
            if (offset != LENGTH || input.read() != -1 ||
                    !new java.math.BigInteger(1, MessageDigest.getInstance("SHA-256").digest(bytes))
                            .toString(16).equals(HASH)) {
                throw new IOException("TU2 incompatível ou incompleto. Use o ZIP portátil 0.8.8-beta.");
            }
        } catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        try (FileOutputStream out = new FileOutputStream(destination)) { out.write(bytes); }
    }
}
