package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PdfText;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/** Book files of the phone: Kindle books and PDFs become books, scans are read page by page (BookAdd, Pdf). The kinds themselves: coretest/src/BooksTest.java. */
@RunWith(RobolectricTestRunner.class)
public class BookFilesTest {
    @Before public void setUp() {
        App.get().prefs().edit().clear().putString("lang", "hr").commit();
        for (String d : new String[]{"books", "scans"}) for (File f : App.get().dir(d).listFiles()) assertTrue(f.delete());
        Extras.register();
    }

    private static byte[] res(String name) throws IOException { try (InputStream in = BookFilesTest.class.getResourceAsStream("/" + name)) { assertNotNull(name, in); return MainActivity.readAll(in); } }

    private static Uri give(String name, byte[] raw) {
        Uri u = Uri.parse("content://files/" + name);
        Shadows.shadowOf(App.get().getContentResolver()).registerInputStreamSupplier(u, () -> new ByteArrayInputStream(raw));
        return u;
    }

    private static Book add(String name, byte[] raw) throws IOException { return read(BookAdd.from(App.get(), give(name, raw), name, App.get().lang())); }

    private static Book read(String id) throws IOException { return Book.read(new File(App.get().dir("books"), id + ".json")); }

    private static String all(Book b) { StringBuilder s = new StringBuilder(); for (Book.Chapter c : b.chapters) s.append('#').append(c.title).append('\n').append(String.join("\n", c.paras)).append('\n'); return s.toString(); }

    /** 28 Dec 2026: a book from before the parts were read gets them from its file; no second copy comes, and your place stays. */
    @Test public void theSameFileAgainOnlyBringsTheNames() throws Exception {
        App.get().prefs().edit().putString("lang", "de").commit();
        String t = " ging der alte Müller am Abend langsam durch das stille Dorf, und der Wind kam vom großen Fluss herüber.";
        byte[] raw = ("Drittes Buch\n\nErstes Kapitel: Der Turm\n\nZuerst" + t + "\n\nViertes Buch\n\nErstes Kapitel: Die Sümpfe\n\nDann" + t + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Book b = add("Ring.txt", raw);
        for (Book.Chapter c : b.chapters) c.over.clear();
        File f = new File(App.get().dir("books"), b.id + ".json");
        b.store(f);
        int n = App.get().dir("books").list().length;
        Book again = add("Ring.txt", raw);
        assertEquals(b.id, again.id);
        assertEquals(n, App.get().dir("books").list().length);
        assertEquals("[Drittes Buch][Viertes Buch]", "" + again.chapters.get(0).over + again.chapters.get(1).over);
    }

    @Test public void aPdfBecomesABookWithItsChapters() throws Exception {
        Book b = add("skeniranje 12.pdf", res("book.pdf"));
        assertEquals("Tri sina", b.title);
        assertEquals("hr", b.lang);
        assertEquals("[Poglavlje 1, Poglavlje 2, Poglavlje 3]", b.chapters.stream().map(c -> c.title).collect(java.util.stream.Collectors.toList()).toString());
        String t = all(b);
        assertFalse("no page heads\n" + t, t.contains("TRI SINA"));
        assertTrue(t, b.chapters.get(0).paras.contains("Čovjek je došao kući kasno navečer, a njegova je žena već spavala. Nije je htio probuditi, pa je tiho sjeo za stol i dugo gledao kroz prozor."));
        assertTrue(t, t.contains("\nἘν ἀρχῇ ἦν ὁ λόγος, καὶ ὁ λόγος ἦν πρὸς τὸν θεόν, καὶ θεὸς ἦν ὁ λόγος. Οὗτος ἦν ἐν ἀρχῇ πρὸς τὸν θεόν.\n"));
        for (Book.Chapter c : b.chapters) assertTrue("a paragraph is whole over the page too: " + c.paras.size() + "\n" + t, c.paras.size() <= 14);
        assertEquals("Ivana Brlić-Mažuranić", Json.str(Details.get(Details.bookKey(b.id)).get("creator"), Details.get(Details.bookKey(b.id)).toString()));
        for (File f : App.get().getCacheDir().listFiles()) assertFalse("nothing stays behind: " + f, f.getName().startsWith("book") || f.getName().startsWith("PDFBox"));
    }

    @Test public void lockedPdfs() throws Exception {
        assertEquals("one that opens without a password is read", "Tri sina", add("a.pdf", res("book-locked-open.pdf")).title);
        try { add("b.pdf", res("book-password.pdf")); fail(); } catch (IOException e) { assertTrue(MainActivity.explain(e), MainActivity.explain(e).contains("password")); }
    }

    @Test public void aKindleBookIsOpenedFromAnotherApp() throws Exception {
        byte[] raw = java.nio.file.Files.readAllBytes(new File(new File("coretest").isDirectory() ? "coretest" : "../coretest", "books/m.azw3").toPath());
        Uri u = give("Prüfbuch.azw3", raw);
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/octet-stream")).setup().get();
        Intent n = null;
        for (int i = 0; i < 100 && n == null; i++) { Thread.sleep(50); ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS); n = Shadows.shadowOf(a).getNextStartedActivity(); }
        assertNotNull("the reader opens", n);
        Book b = read(n.getStringExtra("id"));
        assertEquals("Prüfbuch Šč", b.title);
        assertEquals("Глава третья", b.chapters.get(2).title);
        assertTrue("with its cover", new File(App.get().dir("books"), b.id + ".jpg").isFile());
    }

    @Test public void aScanIsReadPageByPageAndGoesOnWhereItStopped() throws Exception {
        BookAdd.Scan s = null;
        try { add("Stara knjiga.pdf", res("scan.pdf")); fail(); } catch (BookAdd.Scan e) { s = e; }
        assertEquals("Stara knjiga", s.title);
        assertEquals(3, s.pages);
        assertTrue(s.file.isFile());
        Ocr.Reader was = Ocr.reader;
        BookAdd.Opener opener = BookAdd.open;
        int[] read = {0}, from = {-1};
        boolean[] stop = {true};
        try {
            BookAdd.open = f -> new BookAdd.Pages() {
                @Override public int count() { return 3; }
                @Override public Bitmap draw(int k, int big) { if (from[0] < 0) from[0] = k; return Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888); }
                @Override public void close() { }
            };
            Ocr.reader = (b, l) -> { if (stop[0] && read[0] == 1) throw new IOException("Reading the picture took too long."); return "Stranica " + ++read[0] + " na jeziku " + l + ". " + "Ovo je dugačak redak knjige. ".repeat(6); };
            Jobs.Job j = run(s);
            assertEquals("failed", j.state);
            assertTrue("what is read is kept", new File(s.file.getPath() + ".txt").isFile());
            stop[0] = false; from[0] = -1;
            j = run(s);
            assertEquals(j.error, "done", j.state);
            assertEquals("the first page is not read twice", 1, from[0]);
        } finally { Ocr.reader = was; BookAdd.open = opener; }
        File[] fs = App.get().dir("books").listFiles((d, n) -> n.endsWith(".json"));
        assertEquals(1, fs.length);
        Book b = Book.read(fs[0]);
        assertEquals("Stara knjiga", b.title);
        assertTrue(all(b), all(b).contains("Stranica 1 na jeziku hr.") && all(b).contains("Stranica 3 na"));
        assertEquals("the PDF is not kept", 0, App.get().dir("scans").list().length);
    }

    private static Jobs.Job run(BookAdd.Scan s) throws Exception {
        Jobs.Job j = BookAdd.job(s.file, s.title, s.lang);
        Jobs.add(App.get(), j);
        for (int i = 0; i < 100 && j.active(); i++) { Thread.sleep(50); ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS); }
        return j;
    }

    @Test public void theScanOfALanguageThePhoneCannotReadIsLeftToThePc() throws Exception {
        App.get().prefs().edit().putString("lang", "grc").commit();
        try { add("x.pdf", res("scan.pdf")); fail(); }
        catch (BookAdd.Scan e) { assertTrue(e.getMessage(), MainActivity.explain(e).contains("Glossa on the PC can")); }
        assertEquals(0, App.get().dir("scans").list().length);
    }
}
