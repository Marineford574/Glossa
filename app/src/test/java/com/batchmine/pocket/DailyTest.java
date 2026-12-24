package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ProviderInfo;
import android.app.Notification;
import android.app.NotificationManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.batchmine.pocket.core.Backup;
import com.batchmine.pocket.core.Book;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;

/** The weekly backup, the list of today, the reminder that says what waits, the search. */
@RunWith(RobolectricTestRunner.class)
public class DailyTest {
    private App app;

    /** Android's own Downloads, as much of it as a backup needs. */
    public static final class Downloads extends ContentProvider {
        static final Map<Long, String> NAMES = new TreeMap<>();
        static boolean broken;
        static long next;

        static File file(long id) { return new File(App.get().getCacheDir(), "dl" + id); }
        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { NAMES.put(next, v.getAsString("_display_name")); return Uri.withAppendedPath(u, String.valueOf(next++)); }
        @Override public int update(Uri u, ContentValues v, String w, String[] a) { return 1; }
        @Override public int delete(Uri u, String w, String[] a) { return NAMES.remove(Long.parseLong(u.getLastPathSegment())) == null ? 0 : 1; }
        @Override public Cursor query(Uri u, String[] p, String w, String[] a, String s) {
            MatrixCursor c = new MatrixCursor(p);
            for (Map.Entry<Long, String> e : NAMES.entrySet()) c.addRow(new Object[]{e.getKey(), e.getValue()});
            return c;
        }

        static OutputStream out(long id) {
            if (broken) throw new IllegalStateException("no space");
            try { return new FileOutputStream(file(id)); } catch (IOException e) { throw new IllegalStateException(e); }
        }
    }

    /** A folder of another app (a memory card, a synced folder). */
    public static final class Folder extends ContentProvider {
        static final Map<String, String> FILES = new TreeMap<>();
        @Override public boolean onCreate() { return true; }
        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int update(Uri u, ContentValues v, String w, String[] a) { return 0; }
        @Override public int delete(Uri u, String w, String[] a) { return 0; }
        @Override public Cursor query(Uri u, String[] p, String w, String[] a, String s) {
            MatrixCursor c = new MatrixCursor(p);
            if (u.getPath().endsWith("children")) for (Map.Entry<String, String> e : FILES.entrySet()) c.addRow(new Object[]{e.getKey(), e.getValue()});
            return c;
        }
        @Override public Bundle call(String method, String arg, Bundle in) {
            Uri u = in.getParcelable("uri");
            Bundle out = new Bundle();
            if (method.endsWith("deleteDocument")) FILES.remove(DocumentsContract.getDocumentId(u));
            else {
                String name = in.getString("_display_name");
                FILES.put("root/" + name, name);
                Uri made = DocumentsContract.buildDocumentUriUsingTree(u, "root/" + name);
                Shadows.shadowOf(App.get().getContentResolver()).registerOutputStreamSupplier(made, () -> Downloads.out(99));
                out.putParcelable("uri", made);
            }
            return out;
        }
    }

    @Before public void setUp() {
        app = App.get();
        for (String d : new String[]{"books", "words", "review"}) for (File f : app.dir(d).listFiles()) assertTrue(f.delete());
        app.forgetStores();
        Review.forget();
        Today.askAgain();
        app.prefs().edit().clear().putString("lang", "it").putBoolean("auto_update", false).commit();
        Downloads.NAMES.clear();
        Downloads.broken = false;
        ProviderInfo i = new ProviderInfo();
        i.authority = "media";
        Robolectric.buildContentProvider(Downloads.class).create(i);
        Downloads.next = 1;
        for (long id = 1; id < 9; id++) {
            long n = id;
            Shadows.shadowOf(app.getContentResolver()).registerOutputStreamSupplier(Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "" + n), () -> Downloads.out(n));
        }
    }

    private static void until(String what, BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 200 && !ok.getAsBoolean(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue(what, ok.getAsBoolean());
    }

    private static String texts(View v) {
        if (v instanceof TextView) return ((TextView) v).getText() + "\n";
        StringBuilder b = new StringBuilder();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) b.append(texts(((ViewGroup) v).getChildAt(i)));
        return b.toString();
    }

    private void save(String... words) {
        for (String w : words) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("word", w); m.put("sentence", "Ecco una frase con " + w + " dentro."); m.put("source", "un libro");
            app.store("it").saveWord(m);
        }
    }

    private void book(String id, String title, String... paras) throws Exception {
        Book b = new Book();
        b.id = id; b.title = title; b.lang = "it";
        Book.Chapter c = new Book.Chapter("Uno");
        Collections.addAll(c.paras, paras);
        b.chapters.add(c);
        b.write(new File(app.dir("books"), id + ".json"));
    }

    private String backup() throws Exception {
        String[] said = {null};
        AutoBackup.now(s -> said[0] = s);
        until("the backup ends", () -> said[0] != null);
        return said[0];
    }

    // ---------------------------------------------------------------- the backup
    @Test public void theWeeklyBackupHoldsWhatIsOnlyHereAndNoKeys() throws Exception {
        assertFalse("nothing to keep yet", AutoBackup.due(System.currentTimeMillis()));
        save("gatto");
        Files.write(new File(app.dir("review"), "it.json").toPath(), "{\"items\":{\"w:gatto\":{\"due\":1.0}}}".getBytes(StandardCharsets.UTF_8));
        app.prefs().edit().putString("pc_link", "http://pc/?key=secret").putString("jimaku_key", "k").putString("hl_b1", "0:0:5").commit();
        assertTrue(AutoBackup.due(System.currentTimeMillis()));
        assertEquals("", backup());
        assertFalse("again in a week", AutoBackup.due(System.currentTimeMillis()));
        assertTrue(AutoBackup.due(System.currentTimeMillis() + 7 * 86400000L));
        assertEquals(1, Downloads.NAMES.size());
        long id = Downloads.NAMES.keySet().iterator().next();
        assertTrue(Downloads.NAMES.get(id), AutoBackup.mine(Downloads.NAMES.get(id)));
        File to = Files.createTempDirectory("back").toFile();
        Map<String, File> m = new LinkedHashMap<>();
        for (String f : new String[]{"words", "books", "review"}) m.put(f, new File(to, f));
        Backup.Result r;
        try (FileInputStream in = new FileInputStream(Downloads.file(id))) { r = Backup.read(in, m, null); }
        assertTrue(new File(to, "review/it.json").isFile() && new File(to, "words").list().length > 0);
        assertTrue(r.prefs.containsKey("hl_b1") && r.prefs.containsKey("lang"));
        assertFalse(r.prefs.containsKey("pc_link") || r.prefs.containsKey("jimaku_key") || r.prefs.containsKey("ab_try"));
        assertEquals("one a day", "", backup());
        assertEquals(1, Downloads.NAMES.size());
    }

    @Test public void fourAreKeptAndOtherFilesAreLeftAlone() throws Exception {
        save("gatto");
        backup();
        String now = Downloads.NAMES.values().iterator().next();
        for (int d = 1; d <= 5; d++) Downloads.NAMES.put(100L + d, now.replaceAll("\\d{4}-\\d\\d-\\d\\d", "2020-01-0" + d));
        Downloads.NAMES.put(200L, "glossa-backup-2020-01-01.zip");
        Downloads.NAMES.put(201L, "glossa-auto-2020-01-01-Other-phone.zip");
        assertEquals("", backup());
        List<String> left = new ArrayList<>(Downloads.NAMES.values());
        assertEquals(left.toString(), 6, left.size());
        assertTrue(left.contains(now) && left.contains("glossa-backup-2020-01-01.zip") && left.contains("glossa-auto-2020-01-01-Other-phone.zip"));
        assertFalse(left.contains(now.replaceAll("\\d{4}-\\d\\d-\\d\\d", "2020-01-02")));
    }

    @Test public void aBackupThatFailsKeepsTheOldOnesAndSaysSo() throws Exception {
        save("gatto");
        Downloads.NAMES.put(50L, "glossa-auto-2020-01-01-" + android.os.Build.MODEL + ".zip");
        Downloads.broken = true;
        assertFalse(backup().isEmpty());
        assertEquals("[50]", Downloads.NAMES.keySet().toString());
        assertFalse(AutoBackup.trouble());
        assertFalse("not again at once", AutoBackup.due(System.currentTimeMillis()));
        assertTrue(AutoBackup.due(System.currentTimeMillis() + 86400000L));
        backup();
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        ShadowLooper.idleMainLooper();
        assertTrue(texts(a.getWindow().getDecorView()).contains("The weekly backup did not work"));
        Downloads.broken = false;
        assertEquals("", backup());
        assertFalse(AutoBackup.trouble());
    }

    @Test public void aFolderYouChooseWorksTheSame() throws Exception {
        ProviderInfo i = new ProviderInfo();
        i.authority = "folder";
        Robolectric.buildContentProvider(Folder.class).create(i);
        save("gatto");
        String old = "-" + android.os.Build.MODEL + ".zip";
        for (int d = 1; d <= 5; d++) Folder.FILES.put("root/" + d, "glossa-auto-2020-01-0" + d + old);
        AutoBackup.choose(DocumentsContract.buildTreeDocumentUri("folder", "root"), "Safe");
        assertEquals("Safe", AutoBackup.place());
        assertEquals("", backup());
        assertEquals("", backup());
        assertEquals(4, Folder.FILES.size());
        assertFalse(Folder.FILES.containsKey("root/2"));
        assertTrue(Downloads.file(99).length() > 100 && Downloads.NAMES.isEmpty());
        AutoBackup.choose(null, "");
        assertEquals("Downloads/Glossa", AutoBackup.place());
    }

    // ---------------------------------------------------------------- today
    @Test public void todayIsOneListWithItsTime() throws Exception {
        save("gatto", "volpe", "tetto", "barca", "mare", "porto", "vento", "sole");
        try (FakePc pc = new FakePc((path, body) -> path.startsWith("/api/automine") ? FakePc.text("{\"todo\":24,\"keep\":3}") : null)) {
            app.prefs().edit().putString("pc_link", pc.link()).commit();
            MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
            View all = a.getWindow().getDecorView();
            until("the PC's part comes in", () -> texts(all).contains("24 sentences in the Mining queue"));
            String t = texts(all);
            assertTrue(t, t.contains("8 lines to review") && t.contains("2 min") && t.contains("Today\nabout 4 min"));
            assertEquals("said once", t.indexOf("lines to review"), t.lastIndexOf("lines to review"));
        }
    }

    // ---------------------------------------------------------------- the reminder
    private Notification reminded() throws Exception {
        NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        app.prefs().edit().putBoolean("rem_on", true).putLong("rem_used", 0).commit();
        app.sendBroadcast(new Intent(app, Reminder.class));
        until("the reminder shows", () -> Shadows.shadowOf(nm).getNotification(77) != null);
        return Shadows.shadowOf(nm).getNotification(77);
    }

    private static String opens(Notification n) { return Shadows.shadowOf(n.contentIntent).getSavedIntent().getStringExtra("open"); }

    @Test public void theReminderSaysWhatWaits() throws Exception {
        save("gatto", "volpe", "tetto", "barca", "mare", "porto", "vento", "sole");
        Notification n = reminded();
        assertEquals("Today in Italian", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
        assertEquals("8 lines to review: about 2 min", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString());
        assertEquals("review", opens(n));
    }

    @Test public void withNothingToReviewItNamesTheBook() throws Exception {
        book("b1", "Il mare", "Era tardi.");
        app.prefs().edit().putLong("rt_b1", System.currentTimeMillis()).commit();
        Notification n = reminded();
        assertEquals("Nothing to review. Go on with “Il mare”?", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString());
        assertEquals("go", opens(n));
    }

    // ---------------------------------------------------------------- the search
    @Test public void searchFindsLettersTypedPlainlyAndSeesAChangedBook() throws Exception {
        book("b1", "Uno", "Učenik je đak u školi.", "Die Straße ist lang.");
        book("b2", "Due", "Niente qui.");
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertEquals(1, Finder.find(a, "it", "dak", 10, () -> true).size());
        assertEquals("Die Straße ist lang.", Finder.find(a, "it", "strasse", 10, () -> true).get(0).text);
        assertEquals("both words in one paragraph", 0, Finder.find(a, "it", "dak strasse", 10, () -> true).size());
        assertEquals(2, new File(app.getCacheDir(), "find").list().length);
        book("b2", "Due", "Niente qui, solo un altro đak.");
        assertEquals(2, Finder.find(a, "it", "ĐAK", 10, () -> true).size());
        assertEquals("the older state is gone", 2, new File(app.getCacheDir(), "find").list().length);
    }
}
