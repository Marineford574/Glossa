package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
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
import org.robolectric.shadows.ShadowLooper;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;

/** The last card: seen before it is made, taken back, made again with something changed (24 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class MadeTest {
    /** AnkiDroid's notes: a number and the fields. */
    public static final class Notes extends ContentProvider {
        static final Map<Long, String> notes = new TreeMap<>();
        static long next;

        @Override public boolean onCreate() { return true; }
        @Override public Cursor query(Uri u, String[] c, String s, String[] a, String o) { return new MatrixCursor(c); }
        @Override public String getType(Uri u) { return null; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
        @Override public synchronized Uri insert(Uri u, ContentValues v) { notes.put(++next, v.getAsString("flds")); return Uri.withAppendedPath(u, String.valueOf(next)); }
        @Override public synchronized int delete(Uri u, String s, String[] a) { return notes.remove(Long.parseLong(u.getLastPathSegment())) == null ? 0 : 1; }
    }

    private App app;
    private Activity a;

    @Before public void setUp() {
        app = App.get();
        Notes.notes.clear(); Notes.next = 100;
        app.prefs().edit().clear().putString("card_mode", "anki").putLong("anki_model_it", 1).putLong("anki_deck_it", 1)
                .putString("anki_fields_it", "{\"word\":0,\"sentence\":1,\"translation\":2,\"definition\":3}").putInt("anki_nfields_it", 4).commit();
        android.content.pm.ProviderInfo pi = new android.content.pm.ProviderInfo();
        pi.authority = AnkiDroid.AUTH;
        Robolectric.buildContentProvider(Notes.class).create(pi);
        PackageInfo p = new PackageInfo();
        p.packageName = AnkiDroid.PKG;
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).installPackage(p);
        Shadows.shadowOf(app).grantPermissions(AnkiDroid.PERM);
        app.store("it").removeMined("gatto");
        for (Map<String, Object> c : app.store("it").pending()) app.store("it").removePending(String.valueOf(c.get("id")));
        a = Robolectric.buildActivity(Activity.class).setup().get();
    }

    /** The card is finished before the next test starts: its strip and its place in the list came up in there otherwise. */
    @After public void tearDown() throws Exception {
        java.util.concurrent.ThreadPoolExecutor w = (java.util.concurrent.ThreadPoolExecutor) app.work;
        until(() -> w.getActiveCount() == 0 && w.getQueue().isEmpty());
        ShadowLooper.idleMainLooper();
        Snack.hide();
    }

    private static Cards.Request gatto() {
        Cards.Request r = new Cards.Request();
        r.lang = "it"; r.word = "gatto"; r.surface = "gatto"; r.sentence = "Ecco il gatto."; r.translation = "Here is the cat.";
        r.glosses.add("cat"); r.glosses.add("tomcat");
        return r;
    }

    private static void until(BooleanSupplier ok) throws InterruptedException {
        for (int k = 0; k < 200 && !ok.getAsBoolean(); k++) { ShadowLooper.idleMainLooper(); Thread.sleep(10); }
        assertTrue(ok.getAsBoolean());
    }

    private static View find(View v, String has) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().equals(has)) return v;
        if (v instanceof ViewGroup) for (int k = 0; k < ((ViewGroup) v).getChildCount(); k++) { View f = find(((ViewGroup) v).getChildAt(k), has); if (f != null) return f; }
        return null;
    }

    private static void tap(String s) {
        Dialog d = ShadowDialog.getLatestDialog();
        assertNotNull(d);
        View v = find(d.getWindow().getDecorView(), s);
        assertNotNull(s, v);
        v.performClick();
        ShadowLooper.idleMainLooper();
    }

    @Test public void undoTakesTheCardOutOfAnkiDroid() throws Exception {
        Cards.make(a, gatto(), null);
        until(() -> Notes.notes.size() == 1 && ShadowDialog.getLatestDialog() != null);
        assertFalse(app.store("it").hasNoCard("gatto"));
        assertEquals(1, Made.all().size());
        tap("Undo");
        until(() -> Notes.notes.isEmpty() && Made.all().isEmpty());
        assertTrue("it is a word without a card again", app.store("it").hasNoCard("gatto"));
        assertEquals(0, app.prefs().getInt("cards_" + Stopwatch.day(System.currentTimeMillis()), -1));
    }

    @Test public void changeMakesItAgain() throws Exception {
        Cards.make(a, gatto(), null);
        until(() -> Notes.notes.size() == 1 && ShadowDialog.getLatestDialog() != null);
        tap("Change");
        View all = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        ((EditText) find(all, "Here is the cat.")).setText("There's the cat!");
        ((android.widget.CheckBox) find(all, "tomcat")).setChecked(false);
        tap("Make it again");
        until(() -> Notes.notes.containsKey(102L) && Made.all().size() == 1 && Made.all().get(0).note == 102);      // listed first, its number a moment later
        assertEquals("gatto\u001fEcco il <b>gatto</b>.\u001fThere's the cat!\u001fcat", Notes.notes.get(102L));
        assertEquals("the old one is gone", 1, Notes.notes.size());
    }

    @Test public void seenFirst() throws Exception {
        app.prefs().edit().putBoolean(CardSheet.LOOK, true).commit();
        Cards.ask(a, gatto(), null);
        ShadowLooper.idleMainLooper();
        Thread.sleep(100);
        assertTrue("nothing is made before you say so", Notes.notes.isEmpty());
        tap("Make the card");
        until(() -> Notes.notes.size() == 1);
    }

    @Test public void oneThatWaitsForThePcIsDropped() throws Exception {
        app.prefs().edit().putString("card_mode", "pc").commit();
        Cards.make(a, gatto(), null);
        ShadowLooper.idleMainLooper();
        assertEquals(1, app.store("it").pending().size());
        assertTrue(Made.waits(Made.all().get(0)));
        tap("Undo");
        until(() -> app.store("it").pending().isEmpty() && Made.all().isEmpty());          // the list is cleared a moment after the queue
    }

    @Test public void oneThatThePcMadeIsTakenBackThere() throws Exception {
        String[] undone = new String[1];
        try (FakePc pc = new FakePc((path, body) -> {
            if (path.equals("/api/status")) return FakePc.text("{\"cards\":[{\"id\":\"old\",\"word\":\"gatto\",\"lang\":\"it\",\"state\":\"undone\",\"t\":9},{\"id\":\"c1\",\"word\":\"gatto\",\"lang\":\"it\",\"state\":\"made\",\"t\":5},{\"id\":\"c2\",\"word\":\"cane\",\"lang\":\"it\",\"state\":\"made\",\"t\":6}]}");
            if (path.equals("/api/card/undo")) { undone[0] = body; return FakePc.text("{\"message\":\"ok\"}"); }
            return null;
        })) {
            app.prefs().edit().putString("pc_link", pc.link()).commit();
            Made.Card c = Made.add(gatto(), Made.PC, true);
            assertEquals("made", Made.find(app.pc(), c));
            Made.undo(c);
            assertTrue(undone[0], undone[0].contains("\"c1\""));
            assertTrue(Made.all().isEmpty());
        }
    }
}
