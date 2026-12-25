package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowDialog;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** The Anki cards of today inside Glossa (24 Dec 2026), with a stand-in for AnkiDroid that answers as its content provider does. */
@RunWith(RobolectricTestRunner.class)
public class AnkiTest {
    /** Two decks; the cards of the German one are taken off the front when they are answered. */
    public static final class FakeAnki extends ContentProvider {
        static final List<String> told = new ArrayList<>();
        static final List<long[]> cards = new ArrayList<>();                     // {note, ord}
        static boolean refuse;

        @Override public boolean onCreate() { return true; }

        @Override public synchronized Cursor query(Uri u, String[] cols, String sel, String[] args, String sort) {
            if (refuse) throw new SecurityException("no");
            String p = String.valueOf(u.getPath());
            MatrixCursor c = new MatrixCursor(cols);
            if (p.equals("/decks")) { deck(c, cols, 1, "Deutsch", cards.size()); deck(c, cols, 2, "Deutsch::Film", 0); deck(c, cols, 3, "Italiano", 4); }
            else if (p.startsWith("/decks/")) deck(c, cols, 1, "Deutsch", cards.size());
            else if (p.equals("/schedule")) {
                assertEquals("limit=?, deckID=?", sel);
                for (int i = 0; i < Math.min(Integer.parseInt(args[0]), cards.size()); i++) c.addRow(new Object[]{cards.get(i)[0], cards.get(i)[1], "[\"<\u206810\u2069m\",\"1d\",\"3d\",\"8d\"]", "[\"wort.mp3\"]"});
            } else if (p.matches("/notes/\\d+")) { assertEquals("mid", cols[0]); c.addRow(new Object[]{5L}); }
            else if (p.equals("/models/5")) { assertEquals("css", cols[0]); c.addRow(new Object[]{".card{color:red}@font-face{src:url(_Schrift.ttf)}"}); }      // (AnkiDroid leaves it out of the sides)
            else if (p.matches("/notes/\\d+/cards/\\d+")) c.addRow(new Object[]{"[sound:wort.mp3]Frage " + u.getPathSegments().get(1), "Antwort " + u.getPathSegments().get(1)});
            return c;
        }

        private static void deck(MatrixCursor c, String[] cols, long id, String name, int reviews) {
            Object[] r = new Object[cols.length];
            for (int i = 0; i < r.length; i++) r[i] = cols[i].equals("deck_id") ? (Object) id : cols[i].equals("deck_name") ? name : "[0," + reviews + ",0]";
            c.addRow(r);
        }

        @Override public synchronized int update(Uri u, ContentValues v, String s, String[] a) {
            told.add(u.getPath() + " " + v.get("note_id") + " ease=" + v.get("answer_ease") + " buried=" + v.get("buried"));
            cards.removeIf(k -> k[0] == v.getAsLong("note_id"));
            return 1;
        }

        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
    }

    private App app;
    private FakePc pc;
    private AnkiReview r;

    @Before public void start() throws Exception {
        app = App.get();
        FakeAnki.told.clear();
        FakeAnki.refuse = false;
        FakeAnki.cards.clear();
        for (int i = 11; i <= 13; i++) FakeAnki.cards.add(new long[]{i, 0});
        android.content.pm.ProviderInfo pi = new android.content.pm.ProviderInfo();
        pi.authority = AnkiDroid.AUTH;
        Robolectric.buildContentProvider(FakeAnki.class).create(pi);
        PackageInfo p = new PackageInfo();
        p.packageName = AnkiDroid.PKG;
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).installPackage(p);
        Shadows.shadowOf(app).grantPermissions(AnkiDroid.PERM);
        pc = new FakePc((path, body) -> path.matches("/api/anki/media.name=(wort.mp3|_Schrift.ttf)") ? new byte[500] : null);
        app.prefs().edit().clear().putString("lang", "de").putBoolean("auto_update", false).putBoolean("auto_sync", false).putString("pc_link", pc.link()).commit();
        for (java.io.File f : app.dir("ankimedia").listFiles()) Files.delete(f.toPath());
        PcBar.reach = PcBar.HERE;
    }

    @After public void end() throws Exception { if (r != null) r.finish(); pc.close(); }

    private void show() throws Exception { r = Robolectric.buildActivity(AnkiReview.class, new Intent()).setup().visible().get(); settle(); }
    private static void settle() throws Exception { for (int i = 0; i < 12; i++) { Shadows.shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25); } Shadows.shadowOf(Looper.getMainLooper()).idle(); }

    private static View find(View v, String has) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(has)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View t = find(((ViewGroup) v).getChildAt(i), has); if (t != null) return t; }
        return null;
    }

    private void tap(View in, String s) throws Exception {
        View v = find(in, s);
        assertNotNull("on the screen: " + s, v);
        while (!v.hasOnClickListeners()) v = (View) v.getParent();
        v.performClick();
        settle();
    }

    private View root() { return r.getWindow().getDecorView(); }

    private static WebView web(View v) {
        if (v instanceof WebView) return (WebView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { WebView w = web(((ViewGroup) v).getChildAt(i)); if (w != null) return w; }
        return null;
    }

    private String page() { return Shadows.shadowOf(web(root())).getLastLoadDataWithBaseURL().data; }

    @Test public void theCardsAreAnsweredInAnkiDroid() throws Exception {
        show();                                                                      // the deck named after the language, without asking
        assertNotNull(find(root(), "Deutsch"));
        assertTrue(page(), page().contains("Frage 11") && !page().contains("Antwort"));
        assertNull(find(root(), "Good"));
        tap(root(), "Show the answer");
        assertTrue(page().contains("Antwort 11"));
        assertNotNull("when it comes back", find(root(), "<10m"));
        tap(root(), "Good");
        assertEquals("/schedule 11 ease=3 buried=null", FakeAnki.told.get(0));
        assertTrue(page().contains("Frage 12"));
        tap(root(), "Show the answer");
        tap(root(), "Again");
        assertEquals("/schedule 12 ease=1 buried=null", FakeAnki.told.get(1));
        tap(root(), "Show the answer");
        tap(root(), "Easy");
        assertNotNull(find(root(), "Done for today"));
        assertNotNull(find(root(), "3 cards, 1 of them again."));
        assertNotNull(find(root(), "Sync AnkiDroid"));
    }

    @Test public void theCardHasItsOwnDesign() throws Exception {
        show();
        assertTrue(page(), page().contains(".card{color:red}"));
        assertTrue("its font is there ahead", AnkiMedia.has("_Schrift.ttf"));
        tap(root(), "Show the answer");
        assertTrue(page().contains(".card{color:red}"));
    }

    @Test public void onlyFailAndPass() throws Exception {
        app.prefs().edit().putBoolean(AnkiReview.TWO, true).commit();
        show();
        tap(root(), "Show the answer");
        for (String s : new String[]{"Again", "Hard", "Good", "Easy"}) assertNull(s, find(root(), s));
        assertNotNull("the time after Again", find(root(), "<10m"));
        assertNotNull("the time after Good", find(root(), "3d"));
        assertNull(find(root(), "8d"));
        tap(root(), "Pass");
        assertEquals("/schedule 11 ease=3 buried=null", FakeAnki.told.get(0));
        tap(root(), "Show the answer");
        tap(root(), "Fail");
        assertEquals("/schedule 12 ease=1 buried=null", FakeAnki.told.get(1));
    }

    @Test public void theSoundComesFromThePcOnce() throws Exception {
        show();
        assertTrue(AnkiMedia.has("wort.mp3"));
        tap(root(), "Show the answer");
        tap(root(), "Good");
        assertEquals(pc.asked.toString(), 1, pc.asked.stream().filter(s -> s.startsWith("/api/anki/media?name=wort.mp3")).count());
    }

    @Test public void anotherDeckCanBeChosen() throws Exception {
        app.prefs().edit().putLong("anki_deck_de", 99).commit();                     // the one used last is gone: it asks
        show();
        View d = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull(find(d, "Italiano"));
        assertNull("a deck with nothing to do is left out", find(d, "Film"));
        tap(d, "Deutsch");
        assertTrue(page().contains("Frage 11"));
        assertEquals(1, app.prefs().getLong("anki_deck_de", 0));
    }

    @Test public void withoutThePermissionItSaysSo() throws Exception {
        FakeAnki.refuse = true;
        show();
        assertNotNull(find(root(), "permission is missing"));
        FakeAnki.refuse = false;
        tap(root(), "Try again");
        assertTrue(page().contains("Frage 11"));
        assertNull(find(root(), "permission is missing"));
    }
}
