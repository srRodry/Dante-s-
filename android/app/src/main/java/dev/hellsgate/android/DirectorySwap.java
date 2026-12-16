package dev.hellsgate.android;

import java.io.File;
import java.io.IOException;

/** Commit a staged directory on the same filesystem. Never erase a working copy on failure. */
final class DirectorySwap {
    private DirectorySwap() {}

    static void recover(File destination, File previous) throws IOException {
        if (!destination.exists() && previous.isDirectory() && !previous.renameTo(destination)) {
            throw new IOException("Não foi possível restaurar " + previous);
        }
    }

    static void commit(File stage, File destination, File previous) throws IOException {
        if (!stage.isDirectory() || previous.exists()) throw new IOException("Área de troca indisponível");
        boolean hadPrevious = destination.exists();
        if (hadPrevious && !destination.renameTo(previous)) {
            throw new IOException("Não foi possível preservar a pasta anterior");
        }
        if (!stage.renameTo(destination)) {
            if (hadPrevious) recover(destination, previous);
            throw new IOException("Não foi possível concluir a importação");
        }
    }
}
