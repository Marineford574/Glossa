package com.batchmine.pocket;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Phrase;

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
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

/** Several words at once: hold and slide in the Player and the Reader, the words before and after in the card (2 Jan 2027). */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhraseTest {
    private App app;
    private ActivityController<? extends Activity> c;

    @Before public void setUp() {
        app = App.get();
        FakeFilm.use();
        FakeFilm.length = 30000;
        app.prefs().edit().clear().putString("lang", "de").putString("warmup", "off").putString("wrapup", "off").putString("rd_english", "off").putBoolean("guide_auto", false).putBoolean("card_tray", true).commit();
        Tray.save(new java.util.ArrayList<>());
    }

    @After public void clean() {
        Dialog d = ShadowDialog.getLatestDialog();
        if (d != null && d.isShowing()) d.dismiss();
        Snack.hide();
        if (c != null) c.pause().stop().destroy();
        FakeFilm.back();
        Tray.save(new java.util.ArrayList<>());
        File[] fs = app.videoDir().listFiles();
        if (fs != null) for (File f : fs) assertTrue(f.delete());
    }

    private static void run(int ms) { ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS); }

    private interface Get<T> { T get(); }

    private static <T> T until(String what, Get<T> g) throws Exception {
        for (int k = 0; k < 400; k++) { T t = g.get(); if (t != null) return t; run(50); Thread.sleep(3); }
        throw new AssertionError(what);
    }

    private static TextView text(View v, String has) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && !(v instanceof EditText) && ((TextView) v).getText().toString().contains(has)) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = ((ViewGroup) v).getChildCount() - 1; i >= 0; i--) { TextView t = text(((ViewGroup) v).getChildAt(i), has); if (t != null) return t; }
        return null;
    }

    private static EditText field(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { EditText t = field(((ViewGroup) v).getChildAt(i)); if (t != null) return t; }
        return null;
    }

    private static float[] middle(TextView t, String w) {
        int at = t.getText().toString().indexOf(w) + w.length() / 2, line = t.getLayout().getLineForOffset(at);
        return new float[]{t.getTotalPaddingLeft() + t.getLayout().getPrimaryHorizontal(at), t.getTotalPaddingTop() + (t.getLayout().getLineTop(line) + t.getLayout().getLineBottom(line)) / 2f};
    }

    private static void touch(View v, int what, float[] p) { MotionEvent e = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), what, p[0], p[1], 0); v.dispatchTouchEvent(e); e.recycle(); }

    private void slide(TextView t, String from, String to, String shot) throws Exception {
        touch(t, MotionEvent.ACTION_DOWN, middle(t, from));
        run(600);
        if (!to.equals(from)) touch(t, MotionEvent.ACTION_MOVE, middle(t, to));
        if (shot != null) shot(c.get().getWindow().getDecorView(), shot);
        touch(t, MotionEvent.ACTION_UP, middle(t, to));
        run(300);
    }

    private static View card() { Dialog d = ShadowDialog.getLatestDialog(); return d == null || !d.isShowing() ? null : d.getWindow().getDecorView(); }

    private static String word() { View v = card(); EditText e = v == null ? null : field(v); return e == null ? null : e.getText().toString(); }

    private static void press(String says) { TextView t = text(card(), says); assertNotNull(says, t); assertTrue(t.performClick()); run(200); }

    private void shot(View v, String name) throws Exception {
        String to = System.getenv("SHOTS");
        if (to == null) return;
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(to, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    private TextView film() throws Exception {
        Files.write(new File(app.videoDir(), "Film.mp4").toPath(), new byte[]{1});
        Files.write(new File(app.videoDir(), "Film.de.srt").toPath(), "1\n00:00:01,000 --> 00:00:09,000\nMan stellte ihn zur\n\n2\n00:00:10,000 --> 00:00:14,000\nRede wegen der Suppe.\n\n3\n00:00:15,000 --> 00:00:19,000\nEr schwieg.\n\n".getBytes(StandardCharsets.UTF_8));
        ActivityController<Player> p = Robolectric.buildActivity(Player.class, new Intent(app, Player.class).putExtra("path", new File(app.videoDir(), "Film.mp4").getPath())).setup().visible();
        c = p;
        run(100);
        FakeFilm.last.pause();
        FakeFilm.last.seekTo(3000);
        run(500);
        TextView t = until("the line can be tapped", () -> {
            TextView x = text(p.get().getWindow().getDecorView(), "Man stellte ihn zur");
            return x != null && x.getWidth() > 0 && x.getText() instanceof android.text.Spanned && ((android.text.Spanned) x.getText()).getSpans(0, 3, Colourer.WordSpan.class).length > 0 ? x : null;
        });
        return t;
    }

    @Test public void whereThePhraseStands() {
        String s = "Die Frau, die die Suppe aß.";
        assertArrayEquals(new int[]{0, 3}, Phrase.find(s, "die", -1));
        assertArrayEquals("the one that was tapped", new int[]{14, 17}, Phrase.find(s, "die", 14));
        assertArrayEquals("a whole word before a part of one", new int[]{8, 10}, Phrase.find("Umstand um", "um", 0));
        assertNull(Phrase.find(s, "Topf", -1));
        assertArrayEquals(new int[]{4, 13}, Phrase.step(s, new int[]{4, 8}, 1));
        assertArrayEquals(new int[]{0, 8}, Phrase.step(s, new int[]{4, 8}, -1));
        assertNull(Phrase.step(s, new int[]{0, 3}, -1));
        assertTrue(Phrase.ends("Ja!“ ")); assertFalse(Phrase.ends("Ja, "));
        assertEquals("a break in the line is a space", "zur Rede", Phrase.said("zur\nRede", new int[]{0, 8}));
    }

    private void slideThenMore(String name) throws Exception {
        TextView t = film();
        slide(t, "stellte", "zur", "slide-" + name);
        until("the card", PhraseTest::card);
        assertEquals("stellte ihn zur", word());
        shot(card(), "card-" + name);
        press("‹ + Man");
        assertEquals("Man stellte ihn zur", word());
        press("Rede + ›");
        assertEquals("into the next line", "Man stellte ihn zur Rede", word());
        press("wegen + ›");
        press("der + ›"); press("Suppe + ›");
        assertEquals("Man stellte ihn zur Rede wegen der Suppe", word());
        assertNull("the sentence ends here", text(card(), " + ›"));
        assertEquals("nothing went to the tray", 0, Tray.count());
    }

    @Test public void slideInTheListOfLines() throws Exception { slideThenMore("upright"); }

    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") public void slideOverThePicture() throws Exception { slideThenMore("sideways"); }

    @Test public void oneWordAndBack() throws Exception {
        TextView t = film();
        ((android.text.Spanned) t.getText()).getSpans(4, 5, Colourer.WordSpan.class)[0].onClick(t);
        until("the card", PhraseTest::card);
        String one = word();
        press("ihn + ›"); press("zur + ›");
        assertEquals("stellte ihn zur", word());
        ShadowDialog.getLatestDialog().onBackPressed();
        run(200);
        assertEquals("back to the one word at once", one, word());
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") public void holdingOneWordStillMakesItsCard() throws Exception {
        TextView t = film();
        slide(t, "stellte", "stellte", null);
        until("it is in the tray", () -> Tray.count() == 1 ? t : null);
        assertNull("no word card", card());
    }

    private void page(boolean straight) throws Exception {
        app.prefs().edit().putBoolean("rd_straight", straight).commit();
        Book b = new Book();
        b.id = "phrasetest"; b.title = "Probe"; b.lang = "de";
        Book.Chapter ch = new Book.Chapter("Eins");
        ch.paras.add("Man stellte ihn deshalb zur Rede. Er sagte kein Wort.");
        b.chapters.add(ch);
        b.write(new File(app.dir("books"), "phrasetest.json"));
        ActivityController<Reader> r = Robolectric.buildActivity(Reader.class, new Intent().putExtra("id", "phrasetest")).setup().visible();
        c = r;
        TextView t = until("the page", () -> { TextView x = text(r.get().getWindow().getDecorView(), "Man stellte"); return x != null && x.getText() instanceof android.text.Spanned && ((android.text.Spanned) x.getText()).getSpans(0, 3, Colourer.WordSpan.class).length > 0 ? x : null; });
        slide(t, "stellte", "Rede", straight ? null : "page");
        until("the card", PhraseTest::card);
        assertEquals("stellte ihn deshalb zur Rede", word());
        ShadowDialog.getLatestDialog().dismiss();
        run(300);
        slide(t, "Rede", "sagte", null);
        until("the card", PhraseTest::card);
        assertEquals("over two sentences", "Rede. Er sagte", word());
        assertNotNull("and it can go on", text(card(), "kein + ›"));
        ShadowDialog.getLatestDialog().dismiss();
        run(300);
        slide(t, "stellte", "stellte", null);
        assertNotNull("one word held: the paragraph's own menu", text(until("the menu", PhraseTest::card), "Highlight the whole paragraph"));
    }

    @Test public void slideInABook() throws Exception { page(false); }

    @Test public void slideInABookWithStraightEdges() throws Exception { page(true); }
}
