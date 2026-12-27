package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.view.View;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.ReadEra;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The books of a ReadEra backup, taken from a folder of the phone (FromReadEra). The backup and the books are made up. The file itself: coretest/src/ReadEraTest.java. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h740dp-port-xhdpi")
public class FromReadEraTest {
    private static final String P = "Der Mann ging am Morgen durch den Wald, und die Vögel sangen, weil es nicht mehr so kalt war wie in der Nacht.";
    private static final String DE = "Kapitel 1\n\n" + (P + "\n\n").repeat(8) + "Kapitel 2\n\nDas Haus stand leer. Niemand wusste, warum.\n\n" + (P + "\n\n").repeat(8);
    private static final String EN = "Chapter 1\n\n" + "The man went through the forest in the morning, and he did not know where the house of his father was any more.\n\n".repeat(9);

    /** What is in the folder: name -> text. */
    static final Map<String, String> FILES = new LinkedHashMap<>();

    public static final class Tree extends ContentProvider {
        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int update(Uri u, ContentValues v, String w, String[] a) { return 0; }
        @Override public int delete(Uri u, String w, String[] a) { return 0; }
        @Override public Cursor query(Uri u, String[] p, String w, String[] a, String s) {
            MatrixCursor c = new MatrixCursor(p);
            if (!u.getPath().endsWith("children")) c.addRow(new Object[]{"Books"});
            else for (Map.Entry<String, String> e : FILES.entrySet()) c.addRow(new Object[]{"root/" + e.getKey(), e.getKey(), "text/plain", (long) e.getValue().getBytes(StandardCharsets.UTF_8).length});
            return c;
        }
    }

    private static long size(String s) { return s.getBytes(StandardCharsets.UTF_8).length; }

    private static String pos(double r) { return "\"{\\\"ratio\\\":" + r + "}\""; }

    private static String doc(String id, String file, long size, String more, String bookmarks, String quotes, String reviews) {
        return "{\"uri\":\"" + id + "\",\"data\":{\"doc_active\":1,\"doc_format\":\"TXT\",\"doc_file_name_title\":\"" + file + "\",\"doc_file_size\":" + size + more + "},\"bookmarks\":[" + bookmarks + "],\"citations\":[" + quotes + "],\"reviews\":[" + reviews + "]}";
    }

    /** A backup with four books; LAST: when the first was read. */
    static void backup(File f, long last) throws IOException {
        String quote = "{\"note_body\":\"Das Haus stand leer.\",\"note_extra\":\"oha\",\"note_mark\":0,\"note_data\":" + pos(0.5) + ",\"note_insert_time\":1700000000001}";
        String[] parts = {"meta.json", "{\"date\":1766000000000}", "colls.json", "[{\"data\":{\"coll_title\":\"My novels\"},\"docs\":[\"w\",\"e\"]},{\"data\":{\"coll_title\":\"Sea\"},\"docs\":[\"m\"]}]",
                "docs_1.json", "[" + doc("w", "wald", size(DE), ",\"user_title\":\"Der Wald und die Nacht\",\"user_authors\":\"A. Muster\",\"doc_lang\":\"de\",\"doc_last_read_time\":" + last + ",\"doc_have_read_time\":0,\"doc_position\":" + pos(0.5),
                        "{\"note_body\":\"hier\",\"note_data\":" + pos(0.9) + ",\"note_insert_time\":1700000000002}", quote, "{\"note_body\":\"Sehr gut.\",\"note_mark\":4}") + ","
                        + doc("e", "claims", size(EN), ",\"doc_lang\":\"de\"", "", "", "") + "," + doc("m", "missing", 5, ",\"doc_lang\":\"de\"", "", "", "") + "," + doc("u", "unsaid", size(DE + "Ende."), "", "", "", "") + "]"};
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) { for (int i = 0; i < parts.length; i += 2) { z.putNextEntry(new ZipEntry(parts[i])); z.write(parts[i + 1].getBytes(StandardCharsets.UTF_8)); z.closeEntry(); } }
    }

    private App app;
    private final Uri tree = DocumentsContract.buildTreeDocumentUri("books.test", "root");

    @Before public void setUp() throws Exception {
        app = App.get();
        app.prefs().edit().clear().putString("lang", "de").putBoolean("auto_update", false).putBoolean("guide_auto", false).commit();
        for (String d : new String[]{"books", "readera", "words", "pclists"}) for (File f : app.dir(d).listFiles()) assertTrue(f.delete());
        app.forgetStores();
        Extras.register();
        Jobs.forgetForTest();
        FILES.clear();
        FILES.put("wald.txt", DE); FILES.put("claims.txt", EN); FILES.put("unsaid.txt", DE + "Ende.");
        android.content.pm.ProviderInfo i = new android.content.pm.ProviderInfo();
        i.authority = "books.test";
        Robolectric.buildContentProvider(Tree.class).create(i);
        for (Map.Entry<String, String> e : FILES.entrySet())
            Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(DocumentsContract.buildDocumentUriUsingTree(tree, "root/" + e.getKey()), () -> new ByteArrayInputStream(e.getValue().getBytes(StandardCharsets.UTF_8)));
        Folders.remember(app, tree, "readera", "Books");
        backup(new File(app.dir("readera"), "backup.bak"), 1700000000000L);
    }

    private void work(boolean unsaid) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("langs", Arrays.asList("de")); m.put("unsaid", unsaid);
        Jobs.add(app, FromReadEra.job(m));
        for (int i = 0; i < 300 && Jobs.get("readera").active(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertEquals(Jobs.get("readera").error, "done", Jobs.get("readera").state);
    }

    private List<MainActivity.BookInfo> books() { return MainActivity.bookList("de"); }

    @Test public void theBooksComeWithAllThatReadEraKnew() throws Exception {
        work(false);
        assertEquals("1 book brought in, with 1 quote.\n1 book not found in the folder.\n1 book left out, in another language after all.", app.prefs().getString("re_result", ""));
        assertEquals(1, books().size());
        MainActivity.BookInfo b = books().get(0);
        assertEquals("Der Wald und die Nacht", b.title);
        assertEquals("[1, 0]", Arrays.toString(Reader.position(b.id)));
        assertEquals(0.5f, app.prefs().getFloat("rf_" + b.id, 0), 0.05f);
        assertEquals(1700000000000L, app.prefs().getLong("rt_" + b.id, 0));
        Map<String, Object> d = Details.get(Details.bookKey(b.id));
        assertEquals("A. Muster", d.get("creator"));
        assertEquals("Sehr gut.", d.get("notes"));
        assertEquals("[My novels]", OwnShelves.view("de").of.get(b.id).toString());
        assertEquals(4, (int) Json.num(d.get("rating"), 0));
        Map<String, Object> h = Json.obj(Json.arr(Json.parse(app.prefs().getString("hl_" + b.id, "[]"))).get(0));
        assertEquals("Das Haus stand leer.", h.get("text"));
        assertEquals("oha", h.get("note"));
        assertEquals("hier", Json.obj(new PageMarks(Book.read(b.file)).all().get(0)).get("label"));
    }

    @Test public void asecondTimeAddsOnlyWhatIsNew() throws Exception {
        work(false);
        String id = books().get(0).id;
        app.prefs().edit().putInt("rc_" + id, 1).putInt("rp_" + id, 5).putFloat("rf_" + id, 0.8f).putLong("rt_" + id, 1800000000000L).commit();
        String hl = app.prefs().getString("hl_" + id, ""), bm = app.prefs().getString("bm_" + id, "");
        OwnShelves.change("de", com.batchmine.pocket.core.Shelves.change("off", "My novels", null, id));
        work(true);                                                            // now the one that says no language too: its text is German
        assertEquals(2, books().size());
        assertTrue(app.prefs().getString("re_result", ""), app.prefs().getString("re_result", "").startsWith("1 book brought in, 1 already here and brought up to date."));
        assertEquals("you read on in Glossa: that place stays", 5, app.prefs().getInt("rp_" + id, 0));
        assertEquals(hl, app.prefs().getString("hl_" + id, ""));
        assertNull("taken off the shelf: it stays off", OwnShelves.view("de").of.get(id));
        assertEquals(bm, app.prefs().getString("bm_" + id, ""));
        for (MainActivity.BookInfo b : books()) if (b.id.equals(id)) assertTrue(b.file.delete());
        work(true);
        assertEquals("a book you deleted in Glossa does not come back", 1, books().size());
    }

    @Test public void aBookThatIsThereAlreadyIsNotAddedAgain() throws Exception {
        Book b = Book.fromText(DE, "Der Wald und die Nacht");
        b.id = "ph7"; b.lang = "de";
        b.write(new File(app.dir("books"), "ph7.json"));
        work(false);
        assertEquals(1, books().size());
        assertEquals(1, Json.arr(Json.parse(app.prefs().getString("hl_ph7", "[]"))).size());
    }

    @Test public void aBackupOpenedAsABookLeadsToItsPage() throws Exception {
        File f = new File(app.getCacheDir(), "r.bak");
        backup(f, 1);
        Uri u = Uri.parse("content://files/r.bak");
        byte[] raw = Files.readAllBytes(f.toPath());
        Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(u, () -> new ByteArrayInputStream(raw));
        IOException said = null;
        try { BookAdd.from(app, u, "r.bak", "de"); } catch (ReadEra.IsOne e) { said = e; }
        assertNotNull(said);
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        FromReadEra.open(a, u);
        View page = null;
        for (int i = 0; i < 300; i++) {
            Thread.sleep(20);
            ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS);
            page = ShadowDialog.getLatestDialog() == null ? null : ShadowDialog.getLatestDialog().getWindow().getDecorView();
            if (page != null && GuideWalk.texts(page).toString().contains("of these")) break;
        }
        String t = GuideWalk.texts(page).toString();
        assertTrue(t, t.contains("4 books, 1 quote, 1 bookmark, 2 collections") && t.contains("German 3") && t.contains("Bring in 3 books") && t.contains("2 of these 3 are there."));
        String shot = System.getenv("SHOT");
        if (shot != null) {
            page.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2100, View.MeasureSpec.EXACTLY));
            page.layout(0, 0, 720, 2100);
            android.graphics.Bitmap bm = android.graphics.Bitmap.createBitmap(720, 2100, android.graphics.Bitmap.Config.ARGB_8888);
            page.draw(new android.graphics.Canvas(bm));
            try (FileOutputStream o = new FileOutputStream(shot)) { bm.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o); }
        }
    }

    private void folder(String into) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tree", tree.toString()); m.put("name", "Books"); m.put("into", into);
        Jobs.Job j = BookFolder.job(m);
        Jobs.add(app, j);
        for (int i = 0; i < 300 && j.active(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertEquals(j.error, "done", j.state);
    }

    @Test public void aFolderIsSortedByTheLanguageOfTheBooks() throws Exception {
        app.store("it").markKnown(new java.util.HashSet<>(Arrays.asList("casa")));      // German and Italian are learned here, English is not
        FILES.remove("unsaid.txt");
        folder("");
        assertEquals("Books from “Books”: 1 German. 1 in languages you do not learn left out", app.prefs().getString("bookfolder_said", ""));
        folder("");
        assertEquals("Nothing new in “Books”", app.prefs().getString("bookfolder_said", ""));
        app.store("en").markKnown(new java.util.HashSet<>(Arrays.asList("house")));     // now it is
        folder("");
        assertEquals("Books from “Books”: 1 English", app.prefs().getString("bookfolder_said", ""));
        new File(app.dir("words"), "words_en.json").delete();
        app.forgetStores();
    }

    @Test public void orAllIntoOneLanguage() throws Exception {
        folder("de");
        assertEquals(3, books().size());
    }

    @Test public void aFileThatTookTheAppDownIsPassedOver() throws Exception {
        Files.write(new File(app.dir("readera"), "log.txt").toPath(), "w\t!bad\n".getBytes(StandardCharsets.UTF_8));
        work(false);
        assertEquals(0, books().size());
        assertTrue(app.prefs().getString("re_result", "").contains("1 book could not be read"));
        assertNull(Jobs.get("nothing"));
        assertFalse(new File(app.dir("readera"), "backup.part").exists());
    }
}
