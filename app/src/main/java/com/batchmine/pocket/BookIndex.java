package com.batchmine.pocket;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Plain;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * The plain text of every book, kept in the cache (24 Dec 2026): one line for each paragraph. Search looks through it first and opens
 * only the books that hold the words; opening a book means reading and unpacking all of it.
 */
final class BookIndex {
    private BookIndex() { }

    private static boolean tidied;

    private static File file(File book) {
        File d = new File(App.get().getCacheDir(), "find");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return new File(d, book.getName() + "." + Long.toHexString(book.lastModified()) + "." + Long.toHexString(book.length()) + ".txt");
    }

    /** Has the book a paragraph with every one of PARTS (plain)? Off the screen's thread. */
    static boolean has(File book, String[] parts) throws IOException {
        String t = text(book), first = "";
        for (String p : parts) { if (!t.contains(p)) return false; if (p.length() > first.length()) first = p; }
        if (parts.length < 2 || first.isEmpty()) return true;
        for (int i = t.indexOf(first); i >= 0; ) {                          // all of them in the same paragraph
            int a = t.lastIndexOf('\n', i) + 1, z = t.indexOf('\n', i);
            if (z < 0) z = t.length();
            if (Plain.all(t.substring(a, z), parts)) return true;
            i = t.indexOf(first, z);
        }
        return false;
    }

    /** Has the book one of PIECES (plain) anywhere? */
    static boolean any(File book, List<String> pieces) throws IOException {
        String t = text(book);
        for (String p : pieces) if (t.contains(p)) return true;
        return false;
    }

    private static String text(File book) throws IOException {
        File f = file(book);
        if (f.isFile()) return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        StringBuilder b = new StringBuilder();
        for (Book.Chapter c : Book.read(book).chapters) for (String p : c.paras) b.append(Plain.of(p.replace('\n', ' '))).append('\n');
        String t = b.toString();
        try {
            tidy(book, f);
            File part = File.createTempFile("find", ".part", f.getParentFile());
            Files.write(part.toPath(), t.getBytes(StandardCharsets.UTF_8));
            Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) { /* no room: read again the next time */ }
        return t;
    }

    /** What was kept for an older state of this book goes; once in a run also what belongs to books that are gone. */
    private static synchronized void tidy(File book, File keep) {
        boolean all = !tidied;
        tidied = true;
        File[] fs = keep.getParentFile().listFiles();
        if (fs == null) return;
        for (File f : fs) {
            String n = f.getName();
            int e = n.indexOf(".json.");
            String of = e < 0 ? "" : n.substring(0, e + 5);
            if (of.equals(book.getName()) || all && !new File(book.getParentFile(), of.isEmpty() ? "-" : of).isFile()) //noinspection ResultOfMethodCallIgnored
                f.delete();
        }
    }
}
