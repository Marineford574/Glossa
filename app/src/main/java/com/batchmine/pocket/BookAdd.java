package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.BookFile;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.Meta;
import com.batchmine.pocket.core.PdfText;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A book file of the phone becomes one of the books (25 Dec 2026): any kind that BookFile knows, and PDFs, also scanned ones. */
final class BookAdd {
    private BookAdd() { }

    /** The pages of the PDF are pictures. The file is kept until its pages are read (read()) or not wanted (drop()). */
    static final class Scan extends IOException {
        final File file;
        final String title, lang;
        final int pages;

        Scan(File file, String title, String lang, int pages) {
            super(Ocr.can(lang) ? "The pages of this PDF are pictures." : "The pages of this PDF are pictures, and the phone cannot read " + Lang.name(lang) + " letters in pictures. Glossa on the PC can: add the PDF there, then copy the book to the phone.");
            this.file = file; this.title = title; this.lang = lang; this.pages = pages;
        }

        void drop() { file.delete(); }
    }

    /** Reads the file at U into the books, off the screen's thread; its cover, author, year and description are kept too. Returns the book's id. */
    static String from(Context c, Uri u, String name, String lang) throws IOException { return from(c, u, name, lang, b -> lang); }

    /** The same, but LANGOF says the language from the text; null: the book is not wanted, and nothing is kept (null comes back). LANG is the likely one. */
    static String from(Context c, Uri u, String name, String lang, java.util.function.Function<Book, String> langOf) throws IOException {
        File f = new File(App.get().getCacheDir(), "book" + UUID.randomUUID());
        try {
            try (InputStream in = c.getContentResolver().openInputStream(u); FileOutputStream out = new FileOutputStream(f)) {
                if (in == null) throw new IOException("Could not open " + name + ".");
                byte[] buf = new byte[1 << 16];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            if (f.length() == 0) throw new IOException("The file is empty.");
            BookFile b = open(f, name, lang);
            String l = langOf.apply(b.book);
            return l == null ? null : put(b, l);
        } catch (OutOfMemoryError e) { throw new IOException("The book is too big for the memory of the phone."); }
        finally { f.delete(); }
    }

    /** Reads F (NAME is what it was called), a PDF too. */
    static BookFile open(File f, String name, String lang) throws IOException {
        BookFile b = BookFile.open(f, name);
        if (b.pdf == null) return b;
        File pdf = b.pdf;
        try {
            Pdf p = Pdf.read(pdf, b.book == null || b.book.title.isEmpty() ? name.replaceFirst("(?i)\\.[a-z0-9]{1,5}$", "") : b.book.title);
            if (p.scan) {
                File keep = new File(App.get().dir("scans"), UUID.randomUUID() + ".pdf");
                if (Ocr.can(lang)) Files.copy(pdf.toPath(), keep.toPath());
                throw new Scan(keep, p.title, lang, p.pages);
            }
            b.book = p.book;
            if (!p.author.isEmpty()) b.meta.putIfAbsent("creator", p.author);
            if (b.cover == null) b.cover = Pdf.cover(pdf);
            return b;
        } finally { if (b.made) pdf.delete(); }
    }

    private static long chars(Book b) { long n = 0; for (Book.Chapter c : b.chapters) for (String p : c.paras) n += p.length(); return n; }

    private static String put(BookFile f, String lang) throws IOException {
        Book b = f.book;
        b.lang = lang;
        b.names();
        for (MainActivity.BookInfo i : MainActivity.bookList(lang)) {         // here already: it keeps its text and your place, and takes the names of chapters and parts the file has
            if (Math.abs(i.chars - chars(b)) > chars(b) / 10) continue;
            Book old = Book.read(i.file);
            if (!com.batchmine.pocket.core.Toc.bring(old, b)) continue;
            old.store(i.file);
            return old.id;
        }
        b.id = "ph" + Long.toString(System.currentTimeMillis(), 36) + Integer.toString((int) (Math.random() * 1296), 36);
        b.write(new File(App.get().dir("books"), b.id + ".json"));
        try {
            if (f.cover != null) Files.write(new File(App.get().dir("books"), b.id + ".jpg").toPath(), f.cover);
            Map<String, Object> e = Details.get(Details.bookKey(b.id));                     // the author, year and description the book says about itself
            if (Meta.fromEpub(e, f.meta, System.currentTimeMillis())) Details.put(Details.bookKey(b.id), e);
        } catch (IOException | RuntimeException ignored) { /* the text is what counts; without a cover the lettered one is used */ }
        return b.id;
    }

    // ---------------------------------------------------------------- scans
    static void register() {
        Jobs.maker("scan", m -> {
            File f = new File(App.get().dir("scans"), Json.str(m.get("file"), ""));
            return f.isFile() ? job(f, Json.str(m.get("title"), "Book"), Json.str(m.get("lang"), "")) : null;
        });
    }

    /** Asks whether to read the pages of S on the phone, and does it in the background. */
    static void ask(MainActivity a, Scan s) {
        if (!Ocr.can(s.lang)) { s.drop(); Ui.alert(a, "A scanned book", MainActivity.explain(s)); return; }
        Ui.dialog(a).setTitle("A scanned book")
                .setMessage("The pages of “" + s.title + "” are pictures. The phone can read the text from them: " + s.pages + (s.pages == 1 ? " page" : " pages") + ", in the background. Glossa on the PC does it better, above all with small print and margin notes.")
                .setPositiveButton("Read it here", (d, w) -> { Ocr.prepare(a, s.lang); Jobs.add(a, job(s.file, s.title, s.lang)); Ui.toast(a, "Reading the pages…"); })
                .setNegativeButton("Cancel", (d, w) -> s.drop()).setOnCancelListener(d -> s.drop()).show();
    }

    /** What was read is written next to the PDF page by page, so it goes on there when the app was closed. */
    static Jobs.Job job(File pdf, String title, String lang) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("file", pdf.getName()); args.put("title", title); args.put("lang", lang);
        return new Jobs.Job("scan:" + pdf.getName(), "Text of “" + title + "”", Jobs.MAKE, j -> {
            File done = new File(pdf.getPath() + ".txt");
            List<String> pages = done.isFile() ? new ArrayList<>(Arrays.asList(new String(Files.readAllBytes(done.toPath()), StandardCharsets.UTF_8).split("\f", -1))) : new ArrayList<>();
            if (!pages.isEmpty()) pages.remove(pages.size() - 1);              // (after the last page mark: nothing, or half a page)
            try (Pages p = open.of(pdf)) {
                int n = p.count();
                for (int k = pages.size(); k < n; k++) {
                    if (j.cancelled) throw new IOException("stopped");
                    j.at("Page " + (k + 1) + " of " + n, k / (double) n);
                    Bitmap b = p.draw(k, 2200);
                    String t;
                    try { t = Ocr.reader.read(b, lang).replace('\f', ' '); } finally { b.recycle(); }
                    pages.add(t);
                    Files.write(done.toPath(), (t + "\f").getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                }
            } catch (OutOfMemoryError e) { throw new IOException("The phone ran out of memory. Close other apps, then try again."); }
            if (!PdfText.has(pages)) throw new IOException("There is no text in it that could be read.");
            BookFile f = BookFile.of(PdfText.book(pages, Collections.emptyList(), title));
            f.cover = Pdf.cover(pdf);
            put(f, lang);
            pdf.delete();
            done.delete();
            App.get().post(() -> Ui.toast(App.get(), "“" + title + "” is in your books"));
        }).keep("scan", args);
    }

    /** Tests put their own pages here (Android's own are not there on a computer). */
    interface Pages extends AutoCloseable { int count(); Bitmap draw(int n, int big); @Override void close() throws IOException; }
    interface Opener { Pages of(File pdf) throws IOException; }
    static Opener open = f -> {
        Pdf.Pages p = new Pdf.Pages(f);
        return new Pages() {
            @Override public int count() { return p.count(); }
            @Override public Bitmap draw(int n, int big) { return p.draw(n, big); }
            @Override public void close() throws IOException { p.close(); }
        };
    };
}
