package dev.hellsgate.android;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

final class BootPair {
    private static int header(RandomAccessFile f) throws IOException {
        if (f.length() < 24 || f.readInt() != 0x58455832) throw new IOException("Arquivo XEX2 inválido ou incompleto.");
        f.seek(8);
        int size = f.readInt();
        if (size < 24 || size >= f.length()) throw new IOException("Cabeçalho XEX2 incompleto.");
        return size;
    }

    // Basic unencrypted XEX2 layout. Match the title and the same instruction
    // checked by OnPreLaunchModule, before offering an external delta.
    static boolean standalone(InputStream source) throws IOException {
        if (source == null) return false;
        DataInputStream in = new DataInputStream(source);
        try {
            byte[] data = new byte[0x3000];
            in.readFully(data);
            java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(data);
            if (b.getInt(0) != 0x58455832 || b.getInt(8) != data.length) return false;
            int count = b.getInt(20);
            if (count <= 0 || count > 256) return false;
            boolean title = false, basic = false;
            for (int i = 24; i < 24 + count * 8; i += 8) {
                int key = b.getInt(i), pos = b.getInt(i + 4);
                if (pos < 24 || pos > data.length - 24) continue;
                if (key == 0x40006) title = b.getInt(pos + 12) == 0x454108cf;
                if (key == 0x3ff) basic = b.getInt(pos + 4) == 1 && b.getInt(pos + 8) > 0x879113;
            }
            if (!title || !basic || in.readUnsignedShort() != 0x4d5a) return false;
            int remaining = 0x879110 - 2;
            while (remaining > 0) {
                int n = in.skipBytes(remaining);
                if (n == 0) { in.readByte(); n = 1; }
                remaining -= n;
            }
            return in.readInt() == 0x3c8082ce;
        } catch (EOFException truncated) { return false; }
    }

    static boolean standalone(File exe) {
        try (InputStream in = new FileInputStream(exe)) { return standalone(in); }
        catch (IOException e) { return false; }
    }

    static void prepare(File game) throws IOException {
        File exe = new File(game, "default.xex");
        if (!standalone(exe)) { check(game, exe); return; }
        File delta = new File(game, "default.xexp");
        if (delta.isFile()) {
            File saved = new File(game, "default.xexp.disabled");
            if (saved.exists()) saved = new File(game, "default.xexp.disabled." + System.nanoTime());
            Files.move(delta.toPath(), saved.toPath(), StandardCopyOption.ATOMIC_MOVE);
        }
    }

    static void check(File game, File exe) throws IOException {
        if (standalone(exe)) return;
        try (RandomAccessFile base = new RandomAccessFile(exe, "r");
             RandomAccessFile patch = new RandomAccessFile(new File(game, "default.xexp"), "r")) {
            int limit = header(base);
            base.seek(16);
            int offset = base.readInt();
            if (offset < 24 || offset > limit - 264) throw new IOException("Assinatura XEX inválida.");
            base.seek(offset + 8);
            byte[] signature = new byte[256];
            base.readFully(signature);
            byte[] actual = MessageDigest.getInstance("SHA-1").digest(signature);
            int end = header(patch);
            patch.seek(20);
            int count = patch.readInt();
            if (count > 0 && count <= Math.min(256, (end - 24) / 8)) {
                for (int i = 0; i < count; i++) {
                    int key = patch.readInt(), pos = patch.readInt();
                    if (key != 0x5ff) continue;
                    if (pos < 24 || pos > end - 32) break;
                    patch.seek(pos + 12);
                    byte[] expected = new byte[20];
                    patch.readFully(expected);
                    if (Arrays.equals(expected, actual)) return;
                    throw new IOException("O TU2 não corresponde a este default.xex. Selecione o executável original da edição compatível, sem modificações ou atualização aplicada. Os saves serão mantidos.\n\nAssinatura esperada " + hex(expected) + "\nEncontrada " + hex(actual));
                }
            }
            throw new IOException("Atualização inválida. Reimporte a pasta com o TU2 correto.");
        } catch (NoSuchAlgorithmException e) { throw new IOException(e); }
    }

    private static String hex(byte[] b) {
        return String.format("%040x", new java.math.BigInteger(1,b));
    }

    static void replace(File game, InputStream input) throws IOException {
        if (input == null) throw new IOException("Falha ao abrir o executável.");
        File tmp = new File(game, "default.xex.pending");
        try (InputStream in = input) {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[65536];
                int total = 0, n;
                while ((n = in.read(buf)) > 0) {
                    if ((total += n) > 64 * 1024 * 1024) throw new IOException("Selecione apenas default.xex.");
                    out.write(buf, 0, n);
                }
                out.getFD().sync();
            }
            check(game, tmp);
            Files.move(tmp.toPath(), new File(game,"default.xex").toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { tmp.delete(); }
    }
}
