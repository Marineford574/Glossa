package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.text.Layout;
import android.text.Spanned;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

/** The word card: small first, the next word and the one before, Undo, the line heard again, the AI's meaning inside, the card you have (28 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WordCardTest {
    private static final String TEXT = "Il vecchio pescatore guardava il mare dalla finestra. La scelta era difficile.";
    private App app;
    private ActivityController<? extends Activity> c;
    private FakePc pc;
    private boolean has, aiOff, form;

    @Before public void setUp() throws Exception {
        app = App.get();
        FakeFilm.use();
        app.prefs().edit().clear().putString("lang", "it").putString("warmup", "off").commit();
        app.store("it").markUnknown(Collections.singleton("vecchio"));
        Files.write(new File(app.videoDir(), "Film.mp4").toPath(), new byte[]{1});
        Files.write(new File(app.videoDir(), "Film.it.srt").toPath(), ("1\n00:00:01,000 --> 00:00:09,000\n" + TEXT + "\n\n").getBytes(StandardCharsets.UTF_8));
    }

    @After public void clean() throws Exception {
        Snack.hide();
        Dialog d = card();
        if (d != null) d.dismiss();
        if (c != null) c.pause().stop().destroy();
        if (pc != null) pc.close();
        FakeFilm.back();
        for (File dir : new File[]{app.videoDir(), app.dir("books")}) { File[] fs = dir.listFiles(); if (fs != null) for (File f : fs) assertTrue(f.delete()); }
    }

    private void withPc() throws Exception {
        pc = new FakePc((path, body) -> path.startsWith("/api/ext/popinfo") ? FakePc.text(has ? "{\"notes\":[{\"nid\":1,\"word\":\"vecchio\",\"sentence\":\"Un vecchio amico.\",\"cards\":[]}],\"lines\":3}" : "{\"notes\":[],\"lines\":3}")
                : path.startsWith("/api/ai/define") ? FakePc.text("{\"text\":\"old, said of the man who is fishing\",\"who\":\"Claude\"}")
                : path.startsWith("/api/aimean/word") ? FakePc.text(aiOff ? "{\"error\":\"no AI is set up\"}" : form ? "{\"mode\":\"form\",\"lemma\":\"vecchiaia\",\"spelling\":\"\",\"kind\":\"typo\",\"here\":\"old age\",\"note\":\"\",\"card_ok\":false,\"lemma_found\":true}" : "{\"mode\":\"here\",\"here\":\"elderly\",\"note\":\"\",\"pick\":1}")
                : path.startsWith("/api/card/meanings") ? FakePc.text("{\"picks\":{\"EN\":[1]},\"by\":\"ai\"}")
                : path.startsWith("/api/define") ? FakePc.text("{\"html\":\"<ol><li>old, aged</li><li>former</li></ol>\"}") : null);
        app.prefs().edit().putString("pc_link", pc.link()).commit();
    }

    private void run(int ms) throws Exception { for (int k = 0; k < ms; k += 50) { Thread.sleep(4); ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS); } }

    private static Dialog card() {
        Dialog out = null;
        for (Dialog d : ShadowDialog.getShownDialogs()) if (d.isShowing() && d.getWindow() != null && named(d.getWindow().getDecorView(), "Drag up for more, down to close") != null) { assertNull("one card at a time", out); out = d; }
        return out;
    }

    private static View root() { return card().getWindow().getDecorView(); }

    /** What is visible under V with this text or description. */
    private static View named(View v, String s) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (s.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()) || v instanceof TextView && ((TextView) v).getText().toString().equals(s)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View r = named(((ViewGroup) v).getChildAt(i), s); if (r != null) return r; }
        return null;
    }

    private static <T extends View> T first(View v, Class<T> k) {
        if (k.isInstance(v)) return k.cast(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { T r = first(((ViewGroup) v).getChildAt(i), k); if (r != null) return r; }
        return null;
    }

    private static String word() { return first(root(), EditText.class).getText().toString(); }

    private static TextView line(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText() instanceof Spanned && ((TextView) v).getText().toString().startsWith("Il vecchio") && ((Spanned) ((TextView) v).getText()).getSpans(0, 9, Colourer.WordSpan.class).length > 0) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView t = line(((ViewGroup) v).getChildAt(i)); if (t != null) return t; }
        return null;
    }

    private void read(int paras) throws Exception {
        StringBuilder s = new StringBuilder("Capitolo 1\n\n");
        for (int i = 0; i < paras; i++) s.append(TEXT).append("\n\n");
        Book b = Book.fromText(s.toString(), "Il mare");
        b.id = "ph7"; b.lang = "it";
        b.write(new File(app.dir("books"), "ph7.json"));
        c = Robolectric.buildActivity(Reader.class, new Intent(app, Reader.class).putExtra("id", "ph7")).setup().visible();
        for (int k = 0; k < 40 && line(page()) == null; k++) run(100);
        assertNotNull("the page has words to tap", line(page()));
        c.windowFocusChanged(true);
    }

    private void watch() throws Exception {
        c = Robolectric.buildActivity(Player.class, new Intent(app, Player.class).putExtra("path", new File(app.videoDir(), "Film.mp4").getPath())).setup().visible();
        run(300);
        FakeFilm.last.play();
        for (int k = 0; k < 600 && FakeFilm.last.getCurrentPosition() < 5000; k++) ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS);
        for (int k = 0; k < 40 && line(page()) == null; k++) run(100);
        assertNotNull(line(page()));
        c.windowFocusChanged(true);
    }

    private View page() { return c.get().getWindow().getDecorView(); }

    private static float[] at(TextView t, String w) {
        Layout l = t.getLayout();
        int o = t.getText().toString().indexOf(w) + 2, n = l.getLineForOffset(o);
        int[] p = new int[2];
        t.getLocationOnScreen(p);
        return new float[]{p[0] + l.getPrimaryHorizontal(o) + t.getTotalPaddingLeft(), p[1] + (l.getLineTop(n) + l.getLineBottom(n)) / 2f + t.getTotalPaddingTop()};
    }

    private void tap(View root, float x, float y) throws Exception {
        long now = SystemClock.uptimeMillis();
        root.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0));
        ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS);
        root.dispatchTouchEvent(MotionEvent.obtain(now, now + 60, MotionEvent.ACTION_UP, x, y, 0));
        run(400);
    }

    /** A finger on the page while the card is open: its window gets it, as on a phone. */
    private void beside(float x, float y) throws Exception {
        int[] p = {0, page().getHeight() - root().getHeight()};
        long now = SystemClock.uptimeMillis();
        for (int act : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(now, now + 50, act, x, y, 0);
            e.offsetLocation(-p[0], -p[1]);
            // (raw coordinates move along with offsetLocation only in the view's own system)
            Dialog d = card();
            if (d != null) d.onTouchEvent(e);
        }
        run(400);
    }

    private void drag(String on, int from, int to) throws Exception {
        View v = named(root(), on);
        assertNotNull(on, v);
        long now = SystemClock.uptimeMillis();
        for (int k = 0; k <= 10; k++) {
            float y = from + (to - from) * k / 10f;
            MotionEvent e = MotionEvent.obtain(now, now + 20 * k, k == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_MOVE, 100, y, 0);
            v.dispatchTouchEvent(e);
            ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS);
        }
        v.dispatchTouchEvent(MotionEvent.obtain(now, now + 240, MotionEvent.ACTION_UP, 100, to, 0));
        run(300);
    }

    private static final String HANDLE = "Drag up for more, down to close";
    private boolean small() { return named(root(), "More ▾") == null; }

    private void shot(String name) throws Exception {
        String dir = System.getenv("SHOTS");
        if (dir == null) return;
        Bitmap b = Bitmap.createBitmap(page().getWidth(), page().getHeight(), Bitmap.Config.ARGB_8888);
        Canvas k = new Canvas(b);
        page().draw(k);
        if (card() != null) { View r = root(); k.save(); k.translate((b.getWidth() - r.getWidth()) / 2f, b.getHeight() - r.getHeight()); r.draw(k); k.restore(); }
        try (java.io.OutputStream o = Files.newOutputStream(new File(dir, name + ".png").toPath())) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
    }

    @Test public void itOpensSmallAndRisesWhenDragged() throws Exception {
        withPc();
        read(3);
        float[] w = at(line(page()), "vecchio");
        tap(page(), w[0], w[1]);
        assertEquals("vecchio", word());
        assertTrue(small());
        assertTrue("about a third: " + root().getHeight() + " of " + page().getHeight(), root().getHeight() < page().getHeight() * 0.4);
        assertNotNull("the main meaning (from the PC)", named(root(), "old, aged"));
        for (String b : new String[]{"Make card", "Save", "Known", "Hear the word"}) assertNotNull(b, named(root(), b));
        shot("read-small");
        drag(HANDLE, 1400, 700);
        assertFalse(small());
        assertTrue(card().getWindow().getAttributes().height > page().getHeight() / 2);
        run(300);
        shot("read-whole");
        drag(HANDLE, 200, 1300);
        assertTrue("dragged down: small again", small());
        drag(HANDLE, 1400, 1700);
        assertNull("and then away", card());
    }

    @Test public void theSettingOpensTheWholeCard() throws Exception {
        app.prefs().edit().putBoolean(WordSheet.WHOLE, true).commit();
        read(3);
        float[] w = at(line(page()), "vecchio");
        tap(page(), w[0], w[1]);
        assertFalse(small());
    }

    @Test public void theNextWordTakesItsPlaceAndBackReturns() throws Exception {
        read(3);
        float[] w = at(line(page()), "vecchio"), n = at(line(page()), "pescatore");
        tap(page(), w[0], w[1]);
        Dialog one = card();
        assertNull("nothing to go back to", named(root(), "Back to the word before"));
        beside(n[0], n[1]);
        assertEquals("pescatore", word());
        assertNotSame(one, card());
        named(root(), "Back to the word before").performClick();
        run(400);
        assertEquals("vecchio", word());
        assertNull(named(root(), "Back to the word before"));
        beside(n[0], n[1]);
        card().onBackPressed();
        run(400);
        assertEquals("the phone's own Back does it too", "vecchio", word());
        card().onBackPressed();
        run(300);
        assertNull(card());
    }

    @Test public void aTapWhereNoWordIsClosesIt() throws Exception {
        read(3);
        float[] w = at(line(page()), "vecchio");
        tap(page(), w[0], w[1]);
        beside(page().getWidth() - 3, w[1]);
        assertNull(card());
    }

    @Test public void theTappedLineMovesUpAboveTheCard() throws Exception {
        read(30);
        android.widget.ListView l = first(page(), android.widget.ListView.class);
        TextView low = null;
        for (int i = l.getChildCount() - 1; i >= 0 && low == null; i--) {
            TextView t = line(l.getChildAt(i));
            if (t != null && at(t, "vecchio")[1] < page().getHeight() - 220) low = t;
        }
        float[] w = at(low, "vecchio");
        tap(page(), w[0], w[1]);
        run(400);
        int top = page().getHeight() - root().getHeight();
        assertTrue("it was behind the card", w[1] > top);
        assertTrue(l.getTranslationY() < 0);
        assertTrue("now it is above it", w[1] + l.getTranslationY() < top);
        shot("read-moved");
        card().dismiss();
        run(400);
        assertEquals(0f, l.getTranslationY(), 0.5f);
    }

    @Test public void knownCanBeTakenBack() throws Exception {
        read(3);
        app.store("it").setLevel(Collections.singleton("vecchio"), "3");
        float[] w = at(line(page()), "vecchio");
        tap(page(), w[0], w[1]);
        named(root(), "Known").performClick();
        run(300);
        assertNull(card());
        assertTrue(app.store("it").isKnown("vecchio"));
        View undo = null;
        for (Dialog d : ShadowDialog.getShownDialogs()) if (d.isShowing() && undo == null) undo = named(d.getWindow().getDecorView(), "Undo");
        assertNotNull(undo);
        undo.performClick();
        assertFalse(app.store("it").isKnown("vecchio"));
        assertEquals("as it was before", "3", app.store("it").level("vecchio"));
    }

    @Test public void theCardYouHaveStandsFirst() throws Exception {
        has = true;
        withPc();
        read(3);
        float[] w = at(line(page()), "vecchio");
        tap(page(), w[0], w[1]);
        run(300);
        assertNotNull(named(root(), "Your card"));
        assertNotNull(named(root(), "Make another"));
        assertNull(named(root(), "Save"));
        View chip = named(root(), "Your card for this word");
        assertSame("the first chip", chip, ((ViewGroup) chip.getParent()).getChildAt(0));
        shot("read-has-card");
        float[] n = at(line(page()), "pescatore");
        has = false;
        beside(n[0], n[1]);
        assertNotNull("not for the next word", named(root(), "Save"));
    }

    @Test public void theMeaningHereStandsInTheCardAndGoesOnIt() throws Exception {
        withPc();
        app.prefs().edit().putBoolean("card_tray", true).putBoolean(WordSheet.WHOLE, true).commit();
        read(3);
        float[] w = at(line(page()), "vecchio");
        tap(page(), w[0], w[1]);
        named(root(), "What the word means in this sentence").performClick();
        run(600);
        assertNotNull(named(root(), "old, said of the man who is fishing"));
        android.widget.CheckBox put = (android.widget.CheckBox) named(root(), "Put it on the card");
        assertFalse(put.isChecked());
        put.setChecked(true);
        shot("read-meaning-here");
        named(root(), "More ▾").performClick();
        run(300);
        Dialog m = ShadowDialog.getLatestDialog();
        assertNotNull(named(m.getWindow().getDecorView(), "Memory hint"));
        if (System.getenv("SHOTS") != null) {
            View v = m.getWindow().getDecorView();
            Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
            try (java.io.OutputStream o = Files.newOutputStream(new File(System.getenv("SHOTS"), "more.png").toPath())) { b.compress(Bitmap.CompressFormat.PNG, 90, o); }
        }
        m.dismiss();
    }

    private void vecchio() throws Exception {
        float[] w = at(line(page()), "vecchio");
        tap(page(), w[0], w[1]);
        run(400);
    }

    @Test public void itSaysWhatTheWordMeansHere() throws Exception {
        withPc();
        read(3);
        vecchio();
        assertNotNull(named(root(), "✨ elderly"));
        assertNotNull("the dictionary's meaning stays", named(root(), "old, aged"));
        shot("read-small-ai");
        named(root(), "✨ elderly").performClick();
        run(600);
        assertFalse(small());
        assertNotNull("the longer answer", named(root(), "old, said of the man who is fishing"));
        card().dismiss();
        app.prefs().edit().putBoolean(WordSheet.HERE, false).commit();
        vecchio();
        assertNull("switched off", named(root(), "✨ elderly"));
        assertNull(named(root(), "✨ …"));
    }

    @Test public void withoutAnAiTheLineGoesAway() throws Exception {
        aiOff = true;
        withPc();
        read(3);
        vecchio();
        assertNull(named(root(), "✨ …"));
        assertNotNull(named(root(), "old, aged"));
        PopInfo.rested();
    }

    /** What the page of the meanings does when it has loaded (Robolectric runs no scripts). */
    private void loaded(String word) throws Exception {
        android.webkit.WebView web = first(root(), android.webkit.WebView.class);
        Object js = org.robolectric.Shadows.shadowOf(web).getJavascriptInterface("Android");
        java.lang.reflect.Method m = js.getClass().getMethod("senses", String.class, String.class);
        m.setAccessible(true);
        m.invoke(js, word, "{\"EN\":[\"mature\",\"old\"]}");
        run(500);
    }

    private static String script() { return String.valueOf(org.robolectric.Shadows.shadowOf(first(root(), android.webkit.WebView.class)).getLastEvaluatedJavascript()); }

    @Test public void theMeaningsThatFitAreTickedWhenAsked() throws Exception {
        withPc();
        read(3);
        app.prefs().edit().putBoolean(WordSheet.WHOLE, true).putBoolean(WordSheet.TICK, false).commit();
        vecchio();
        loaded("vecchio");
        assertFalse("not when it is switched off", script().contains("tickBy"));
        card().dismiss();
        app.prefs().edit().putBoolean(WordSheet.TICK, true).putBoolean(WordSheet.WHOLE, false).commit();
        vecchio();
        loaded("vecchio");
        assertFalse("not while it is small", script().contains("tickBy"));
        drag(HANDLE, 1400, 700);
        run(400);
        assertEquals("tickBy({\"EN\":[1]})", script());
        card().dismiss();
        vecchio();
        loaded("pescatore");
        drag(HANDLE, 1400, 700);
        run(400);
        assertFalse("the page of another word", script().contains("tickBy"));
    }

    @Test public void aWordNoDictionaryHasGetsTheAisWord() throws Exception {
        form = true;
        withPc();
        read(3);
        vecchio();
        assertNotNull(named(root(), "✨ Looks misspelled or misheard: old age"));
        named(root(), "The AI thinks it is vecchiaia").performClick();
        run(400);
        assertEquals("vecchiaia", word());
        named(root(), "Back to the word before").performClick();
        run(400);
        assertEquals("vecchio", word());
    }

    @Test public void aWordOfADefinitionIsLookedUp() throws Exception {
        read(3);
        vecchio();
        Object js = org.robolectric.Shadows.shadowOf(first(root(), android.webkit.WebView.class)).getJavascriptInterface("Android");
        java.lang.reflect.Method m = js.getClass().getMethod("look", String.class, String.class);
        m.setAccessible(true);
        m.invoke(js, "anziana", "it");
        run(400);
        assertEquals("anziana", word());
        named(root(), "Back to the word before").performClick();
        run(400);
        assertEquals("vecchio", word());
    }

    @Test public void theSoundOfTheCardIsTrimmed() throws Exception {
        app.prefs().edit().putBoolean("card_tray", true).putBoolean(WordSheet.WHOLE, true).commit();
        watch();
        TextView t = line(page());
        float[] w = at(t, "vecchio");
        int[] p = new int[2];
        t.getLocationOnScreen(p);
        tap(t, w[0] - p[0], w[1] - p[1]);
        named(root(), "Change the sentence or the word").performClick();
        named(root(), "The sound starts later").performClick();
        named(root(), "The sound starts later").performClick();
        named(root(), "The sound ends earlier").performClick();
        run(300);
        assertNotNull(named(root(), "Sound starts +0.4 s "));
        assertNotNull(named(root(), "Sound ends -0.2 s "));
        shot("video-trim");
    }

    private void lineAgain() throws Exception {
        watch();
        float[] w = at(line(page()), "vecchio");
        TextView t = line(page());
        int[] p = new int[2];
        t.getLocationOnScreen(p);
        tap(t, w[0] - p[0], w[1] - p[1]);
        assertNotNull(card());
        assertTrue(small());
        run(300);
        int top = page().getHeight() - root().getHeight();
        assertTrue("the line stands above the card", at(line(page()), "vecchio")[1] < top);
        shot(page().getWidth() > page().getHeight() ? "video-sideways" : "video-upright");
        long was = FakeFilm.last.getCurrentPosition();
        named(root(), "Hear the line again").performClick();
        run(1000);
        assertTrue("it plays", FakeFilm.last.getPlayWhenReady());
        assertTrue("from its start", FakeFilm.last.getCurrentPosition() < was - 1000);
        for (int k = 0; k < 400 && FakeFilm.last.getPlayWhenReady(); k++) run(50);
        assertFalse("once", FakeFilm.last.getPlayWhenReady());
        assertEquals("and it is back where it was", was, FakeFilm.last.getCurrentPosition(), 100);
        named(root(), "Hear the line again").performClick();
        run(500);
        card().dismiss();
        run(300);
        assertFalse(FakeFilm.last.getPlayWhenReady());
        assertEquals("closed while it played: also back", was, FakeFilm.last.getCurrentPosition(), 100);
    }

    @Test public void theLineCanBeHeardAgainUpright() throws Exception { lineAgain(); }

    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test public void andSideways() throws Exception { lineAgain(); }
}
