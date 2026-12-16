package dev.hellsgate.android;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Copies an already-extracted Xbox 360 game folder (the one containing default.xex) out of a
 * Storage Access Framework tree into app-private storage, where the native runtime can use plain
 * file paths. The ISO must be extracted first (for example with extract-xiso on a PC).
 */
final class GameImporter {
    interface Progress {
        void onProgress(long copiedBytes, long totalBytes, String currentFile);
    }

    private static final String[] COLUMNS = {
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
    };

    private static final int MAX_SEARCH_DEPTH = 3;

    private static final class Entry {
        final String documentId;
        final String name;
        final boolean directory;
        final long size;

        Entry(String documentId, String name, boolean directory, long size) {
            this.documentId = documentId;
            this.name = name;
            this.directory = directory;
            this.size = size;
        }
    }

    private final ContentResolver resolver;
    private final Uri treeUri;
    private final byte[] buffer = new byte[1 << 20];
    private long lastUpdate;
    private AtomicBoolean cancel;
    private boolean foundExecutable;
    private Uri separate;
    private boolean needsUpdate;
    static final class MissingUpdate extends IOException {
        MissingUpdate() { super("O jogo precisa da atualização TU2."); }
    }

    private GameImporter(Context context, Uri treeUri) {
        this.resolver = context.getContentResolver();
        this.treeUri = treeUri;
    }

    static void importTree(Context context, Uri treeUri, File destination, Progress progress,
                           AtomicBoolean cancelled) throws IOException {
        importTree(context, treeUri, destination, progress, cancelled, null);
    }

    static void importTree(Context context, Uri treeUri, File destination, Progress progress,
                           AtomicBoolean cancelled, Uri update) throws IOException {
        GameImporter importer = new GameImporter(context, treeUri);
        importer.separate = update;
        importer.run(destination, progress, cancelled);
    }

    private void run(File destination, Progress progress, AtomicBoolean cancelled)
            throws IOException {
        cancel = cancelled;
        String rootId = DocumentsContract.getTreeDocumentId(treeUri);
        String gameRootId = findGameRoot(rootId, 0);
        if (gameRootId == null) {
            if (foundExecutable) throw new MissingUpdate();
            throw new IOException("Escolha a pasta extraída com default.xex.");
        }

        long total = Math.addExact(measure(gameRootId),needsUpdate ? TitleUpdate.LENGTH : 0);

        File parent = destination.getParentFile();
        if (parent == null) {
            throw new IOException("Destino inválido");
        }
        File staging = new File(parent, destination.getName() + ".importing");
        File previous = new File(parent, destination.getName() + ".previous");
        DirectorySwap.recover(destination, previous);
        deleteRecursively(staging);
        long free = parent.getUsableSpace();
        if (total > free) {
            throw new IOException("Espaço insuficiente para copiar " + (total >> 20) + " MB. Disponível: " + (free >> 20) + " MB.");
        }
        if (!staging.mkdirs()) {
            throw new IOException("Falha ao criar " + staging);
        }

        long[] copied = {0};
        try {
            if (needsUpdate) {
                TitleUpdate.install(resolver.openInputStream(separate), new File(staging, "default.xexp"));
                copied[0] = TitleUpdate.LENGTH;
            }
            copyDirectory(gameRootId, staging, total, copied, progress, cancelled);
            if (cancelled.get()) throw new IOException("Importação cancelada");
            if (!GamePaths.hasBootFiles(staging)) throw new IOException("Arquivos de inicialização incompletos");
            deleteRecursively(previous);
            DirectorySwap.commit(staging, destination, previous);
            deleteRecursively(previous);
        } catch (IOException | RuntimeException e) {
            deleteRecursively(staging);
            throw e;
        }
    }

    private String findGameRoot(String directoryId, int depth) throws IOException {
        List<Entry> children = list(directoryId);
        boolean exe = false, update = false;
        for (Entry child : children) {
            if (child.directory) continue;
            if (child.size == 0 && ("default.xex".equalsIgnoreCase(child.name) || "default.xexp".equalsIgnoreCase(child.name)))
                throw new IOException("Arquivo vazio na pasta selecionada. Verifique " + child.name);
            exe |= "default.xex".equalsIgnoreCase(child.name);
            update |= "default.xexp".equalsIgnoreCase(child.name);
        }
        foundExecutable |= exe;
        if (exe && !update) {
            for (Entry child : children) {
                if (child.directory || !"default.xex".equalsIgnoreCase(child.name)) continue;
                Uri doc = DocumentsContract.buildDocumentUriUsingTree(treeUri, child.documentId);
                try (InputStream in = resolver.openInputStream(doc)) {
                    if (BootPair.standalone(in)) return directoryId;
                }
            }
        }
        if (exe && (update || separate != null)) {
            needsUpdate = !update;
            return directoryId;
        }
        if (depth >= MAX_SEARCH_DEPTH) {
            return null;
        }
        for (Entry child : children) {
            if (child.directory) {
                String found = findGameRoot(child.documentId, depth + 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private long measure(String directoryId) throws IOException {
        long sum = 0;
        for (Entry child : list(directoryId)) {
            sum += child.directory ? measure(child.documentId) : Math.max(child.size, 0);
        }
        return sum;
    }

    private void copyDirectory(String directoryId, File target, long total, long[] copied,
                               Progress progress, AtomicBoolean cancelled) throws IOException {
        for (Entry child : list(directoryId)) {
            if (cancelled.get()) {
                return;
            }
            String safeName = sanitize(child.name);
            if ("default.xex".equalsIgnoreCase(safeName)) safeName = "default.xex";
            if ("default.xexp".equalsIgnoreCase(safeName)) safeName = "default.xexp";
            File out = new File(target, safeName);
            if (out.exists()) throw new IOException("Nome duplicado: " + safeName);
            if (child.directory) {
                if (!out.isDirectory() && !out.mkdirs()) {
                    throw new IOException("Falha ao criar " + out);
                }
                copyDirectory(child.documentId, out, total, copied, progress, cancelled);
            } else {
                copyFile(child, out, total, copied, progress, cancelled);
            }
        }
    }

    private void copyFile(Entry entry, File out, long total, long[] copied, Progress progress,
                          AtomicBoolean cancelled) throws IOException {
        Uri documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId);
        long before = copied[0];
        try (InputStream in = resolver.openInputStream(documentUri);
             OutputStream os = new FileOutputStream(out)) {
            if (in == null) {
                throw new IOException("Falha ao ler " + entry.name);
            }
            int read;
            while ((read = in.read(buffer)) > 0) {
                if (cancelled.get()) {
                    return;
                }
                os.write(buffer, 0, read);
                copied[0] += read;
                long now = android.os.SystemClock.elapsedRealtime();
                if (now - lastUpdate >= 120) {
                    lastUpdate = now;
                    progress.onProgress(copied[0], total, entry.name);
                }
            }
        }
        if (entry.size >= 0 && copied[0] - before != entry.size) {
            throw new IOException("Cópia incompleta de " + entry.name);
        }
    }

    private List<Entry> list(String directoryId) throws IOException {
        if (cancel.get()) throw new IOException("Importação cancelada");
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, directoryId);
        List<Entry> entries = new ArrayList<>();
        try (Cursor cursor = resolver.query(childrenUri, COLUMNS, null, null, null)) {
            if (cursor == null) {
                throw new IOException("Falha ao listar a pasta selecionada");
            }
            while (cursor.moveToNext()) {
                String mime = cursor.getString(2);
                boolean directory = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                long size = cursor.isNull(3) ? -1 : cursor.getLong(3);
                entries.add(new Entry(cursor.getString(0), cursor.getString(1), directory, size));
            }
        }
        return entries;
    }

    /** Document names come from another app; never let one escape the destination folder. */
    private static String sanitize(String name) throws IOException {
        if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")
                || name.indexOf('/') >= 0 || name.indexOf('\0') >= 0) {
            throw new IOException("Nome de arquivo inválido: " + name);
        }
        return name;
    }

    static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
