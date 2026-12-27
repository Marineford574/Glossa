package com.batchmine.pocket.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * A book in any of the files Glossa opens (25 Dec 2026). What it is, is seen from the file itself: its name is often wrong or missing when another app hands it over.
 * A PDF is only recognised here (PDF is then set); its text is read by Pdf.java.
 */
public final class BookFile {
    public Book book;
    public byte[] cover;                          // the picture as it is in the file, or null
    public final Map<String, String> meta = new LinkedHashMap<>();      // author, year … with the keys of EpubMeta
    public File pdf;                              // the book is a PDF: this file
    public boolean made;                          // … and it was taken out of a Kindle book: delete it after reading

    /** What the pages say about it. */
    public static final String KINDS = "EPUB, MOBI, AZW3, PDF, FB2, Word, ODT, RTF, web page or text";

    private static final String CALIBRE = " Save it as an EPUB with Calibre on a computer.";
    private static final List<String> BEST = Arrays.asList(".epub", ".azw3", ".mobi", ".azw", ".prc", ".azw4", ".fb2", ".fb2.zip", ".fbz", ".docx", ".odt", ".rtf", ".txt", ".pdf");

    private BookFile() { }

    public static BookFile of(Book b) { BookFile f = new BookFile(); f.book = b; return f; }

    /** Whether a file in a folder of books is one, by its name (web pages and notes lie in folders for other reasons too, so they are only opened by hand). */
    public static boolean inFolder(String name) { return rank(name) >= 0; }

    private static int rank(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        int best = -1;
        for (int i = 0; i < BEST.size(); i++) if (low.endsWith(BEST.get(i))) best = i;
        return best;
    }

    private static String stem(String name) {
        int r = rank(name);
        return r >= 0 ? name.substring(0, name.length() - BEST.get(r).length()) : name.replaceFirst("(?i)\\.(html?|xhtml|htmlz|txtz|md|markdown|zip|pdb|[a-z0-9]{1,5})$", "");
    }

    /** Whether one of OTHERS (names in the same folder) is the same book in a better file: a library often has each book two or three times. */
    public static boolean better(String name, Iterable<String> others) {
        int r = rank(name);
        String s = stem(name);
        for (String o : others) { int q = rank(o); if (q >= 0 && q < r && stem(o).equalsIgnoreCase(s)) return true; }
        return false;
    }

    /** Reads F; NAME is what it was called. Off the screen's thread. */
    public static BookFile open(File f, String name) throws IOException {
        BookFile b = new BookFile();
        String low = name.toLowerCase(Locale.ROOT), stem = stem(name).trim();
        if (stem.isEmpty()) stem = "Book";
        byte[] h = new byte[(int) Math.min(1100, f.length())];
        try (InputStream in = new FileInputStream(f)) { int n = 0, r; while (n < h.length && (r = in.read(h, n, h.length - n)) > 0) n += r; }
        String s = new String(h, StandardCharsets.ISO_8859_1);
        if (Kindle.is(h)) {
            try (Kindle k = new Kindle(f, stem)) {
                b.book = k.book; b.cover = k.cover; b.meta.putAll(k.meta);
                if (k.pdf != null) { b.pdf = new File(f.getPath() + ".pdf"); b.made = true; Files.write(b.pdf.toPath(), k.pdf); }
            }
        }
        else if (Kindle.locked(h)) throw new IOException("This is a book in Amazon's newest format (KFX), which Glossa cannot open." + CALIBRE);
        else if (s.startsWith("PK")) b.zip(f, stem);
        else if (s.substring(0, Math.min(1024, s.length())).contains("%PDF-")) b.pdf = f;
        else if (s.startsWith("{\\rtf")) b.book = Docs.rtf(small(f), stem, b.meta);
        else if (s.startsWith("\u00d0\u00cf\u0011\u00e0")) throw new IOException("This is a file of the old Word (.doc). Save it as .docx, then open that one.");
        else if (s.startsWith("AT&TFORM")) throw new IOException("Glossa on the PC reads DjVu. Add the book there, then copy it to the phone.");
        else if (s.startsWith("Rar!") || s.startsWith("7z\u00bc\u00af")) throw new IOException("This is a packed file. Unpack it first, then open the book in it.");
        else if (s.startsWith("ITOLITLS") || s.startsWith("ITSF") || s.startsWith("L\0R\0F")) throw new IOException("Glossa does not open this kind of book." + CALIBRE);
        else b.text(small(f), low, stem, s);
        if (b.pdf == null && b.book.chapters.isEmpty()) throw new IOException("There is no text in this file.");
        return b;
    }

    private void text(byte[] raw, String low, String stem, String head) throws IOException {
        String h = head.toLowerCase(Locale.ROOT);
        if (h.contains("<fictionbook")) { byte[][] c = new byte[1][]; book = Docs.fb2(raw, stem, meta, c); cover = c[0]; return; }
        boolean wide = head.startsWith("\u00ff\u00fe") || head.startsWith("\u00fe\u00ff");
        if (!wide) for (int i = 0; i < head.length(); i++) if (head.charAt(i) == 0) throw new IOException("Glossa does not know this kind of file. It opens " + KINDS.replace(" or ", " and ") + " files.");
        if (low.matches(".*\\.(html?|xhtml|xht)") || h.contains("<!doctype html") || h.contains("<html")) book = Docs.html(raw, stem);
        else if (low.matches(".*\\.(md|markdown)")) book = Docs.markdown(Book.decode(raw), stem);
        else book = Book.fromText(Book.decode(raw), stem);
    }

    private void zip(File f, String stem) throws IOException {
        try (ZipFile z = new ZipFile(f)) {
            if (z.getEntry("META-INF/container.xml") != null) {
                try (InputStream in = new FileInputStream(f)) { book = Book.fromEpub(in, stem); }
                try (InputStream in = new FileInputStream(f)) { cover = EpubCover.extract(in); } catch (IOException | RuntimeException ignored) { /* no cover: the lettered one is used */ }
                try (InputStream in = new FileInputStream(f)) { meta.putAll(EpubMeta.read(in)); } catch (IOException | RuntimeException ignored) { /* no details in the file */ }
                return;
            }
            if (z.getEntry("word/document.xml") != null) { book = Docs.docx(some(z, "word/document.xml", "word/styles.xml", "docProps/core.xml"), stem, meta); return; }
            if (z.getEntry("content.xml") != null) {
                if (z.getEntry("META-INF/manifest.xml") != null && new String(bytes(z, z.getEntry("META-INF/manifest.xml")), StandardCharsets.UTF_8).contains("encryption-data")) throw new IOException("This file is locked with a password. Save it without one, then open it again.");
                book = Docs.odt(some(z, "content.xml", "meta.xml"), stem, meta);
                return;
            }
            if (ReadEra.is(z)) throw new ReadEra.IsOne();
            ZipEntry best = null;                                                 // .fb2.zip, .fbz, .htmlz, .txtz, or a book somebody packed
            for (ZipEntry e : Collections.list(z.entries())) {
                String n = e.getName().toLowerCase(Locale.ROOT);
                if (e.isDirectory() || n.contains("__macosx") || !(rank(n) >= 0 || n.matches(".*\\.(html?|xhtml|md)"))) continue;
                if (best == null || order(n) < order(best.getName()) || order(n) == order(best.getName()) && e.getSize() > best.getSize()) best = e;
            }
            if (best == null) throw new IOException(comic(z) ? "Glossa on the PC reads comics (Manga). Add it there, then copy it to the phone." : "There is no book in this packed file.");
            File in = new File(f.getPath() + ".in");
            try {
                Files.write(in.toPath(), bytes(z, best));
                String own = best.getName().replaceFirst(".*/", "");
                BookFile b = open(in, stem + (own.lastIndexOf('.') < 0 ? "" : own.substring(own.lastIndexOf('.'))));
                book = b.book; cover = b.cover; meta.putAll(b.meta);
                if (b.pdf != null) { pdf = new File(f.getPath() + ".pdf"); made = true; Files.move(b.pdf.toPath(), pdf.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            } finally { in.delete(); }
            ZipEntry pic = z.getEntry("cover.jpg"), opf = z.getEntry("metadata.opf");           // as Calibre packs them
            if (cover == null && pic != null) cover = bytes(z, pic);
            if (opf != null) {
                byte[] raw = bytes(z, opf);
                for (Map.Entry<String, String> e : EpubMeta.parse(raw).entrySet()) meta.putIfAbsent(e.getKey(), e.getValue());
                List<String> t = EpubMeta.values(EpubMeta.decode(raw), "title");
                if (!t.isEmpty() && book != null) book.title = t.get(0);
            }
        } catch (IllegalArgumentException e) { throw new IOException(Why.DAMAGED, e); }
    }

    private static int order(String name) { int r = rank(name); return r < 0 ? 50 : r; }

    private static boolean comic(ZipFile z) {
        int pics = 0;
        for (ZipEntry e : Collections.list(z.entries())) if (e.getName().toLowerCase(Locale.ROOT).matches(".*\\.(jpe?g|png|webp|gif|avif)")) pics++;
        return pics > 3;
    }

    private static Map<String, byte[]> some(ZipFile z, String... names) throws IOException {
        Map<String, byte[]> m = new LinkedHashMap<>();
        for (String n : names) if (z.getEntry(n) != null) m.put(n, bytes(z, z.getEntry(n)));
        return m;
    }

    private static byte[] bytes(ZipFile z, ZipEntry e) throws IOException {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[1 << 15];
        try (InputStream in = z.getInputStream(e)) { for (int r; (r = in.read(buf)) > 0; ) { o.write(buf, 0, r); if (o.size() > 150_000_000) throw new IOException("The book is too big."); } }
        return o.toByteArray();
    }

    private static byte[] small(File f) throws IOException {
        if (f.length() > 100_000_000) throw new IOException("The book is too big.");
        return Files.readAllBytes(f.toPath());
    }
}
