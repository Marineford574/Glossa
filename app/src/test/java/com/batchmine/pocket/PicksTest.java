package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;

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
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Picked words in the player: stops, Keep, Skip, I know it, the line once more, the end (29 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PicksTest {
    private static final String[] NEW = {"scogliera", "tempesta", "coperta", "ringhiera", "candela", "lanterna"};
    private App app;
    private ActivityController<Player> c;

    @Before public void setUp() throws Exception {
        app = App.get();
        FakeFilm.use();
        FakeFilm.length = 66000;
        app.prefs().edit().clear().putString("lang", "it").putString("warmup", "off").putString("wrapup", "off").putBoolean("guide_auto", false).putBoolean("card_tray", true).commit();
        app.prefs().edit().putBoolean(Player.lk("picks"), true).putString(Player.lk("picks_usual"), "v3").commit();
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < NEW.length; i++) {                                                      // a line every ten seconds, each with one new word
            int t = 2 + 10 * i;
            s.append(i + 1).append(String.format(java.util.Locale.ROOT, "\n00:00:%02d,000 --> 00:00:%02d,000\nAndiamo insieme alla %s vecchia.\n\n", t, t + 3, NEW[i]));
        }
        Files.write(new File(app.videoDir(), "Film.mp4").toPath(), new byte[]{1});
        Files.write(new File(app.videoDir(), "Film.it.srt").toPath(), s.toString().getBytes(StandardCharsets.UTF_8));
        app.store("it").markKnown(new java.util.HashSet<>(java.util.Arrays.asList("andiamo", "insieme", "alla", "vecchia")));
    }

    @After public void clean() {
        Snack.hide();
        if (c != null) c.pause().stop().destroy();
        FakeFilm.back();
        Tray.save(new java.util.ArrayList<>());
        app.store("it").markUnknown(new java.util.HashSet<>(java.util.Arrays.asList("andiamo", "insieme", "alla", "vecchia", "scogliera", "tempesta", "coperta", "ringhiera", "candela", "lanterna")));
        File[] fs = app.videoDir().listFiles();
        if (fs != null) for (File f : fs) assertTrue(f.delete());
    }

    private void run(int ms) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS);
        FakeFilm f = FakeFilm.last;
        if (f != null && !f.gone && f.getPlayWhenReady() && f.getPlaybackState() == androidx.media3.common.Player.STATE_READY && f.getCurrentPosition() >= FakeFilm.length) f.end();
    }

    private interface Until { boolean yes(); }

    /** The clock goes on until it is so; the background work gets real time too. */
    private void until(String what, Until u) throws Exception {
        for (int k = 0; k < 3000 && !u.yes(); k++) { run(50); if (k % 10 == 0) Thread.sleep(2); }
        assertTrue(what, u.yes());
    }

    private void open() throws Exception {
        c = Robolectric.buildActivity(Player.class, new Intent(app, Player.class).putExtra("path", new File(app.videoDir(), "Film.mp4").getPath())).setup();
        run(100);
        FakeFilm.last.pause();
        until("the words are chosen", () -> { try { Thread.sleep(5); } catch (InterruptedException ignored) { } return kept().contains("open") && picks("open").size() == 3; });
        FakeFilm.last.play();
    }

    private String kept() { return app.prefs().getString("vpicks_Film.mp4", ""); }

    private List<Object> picks(String what) { return Json.arr(Json.obj(Json.parse(kept())).get(what)); }

    private static View find(View v, String says) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (says.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()) || v instanceof TextView && ((TextView) v).getText().toString().equals(says)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View t = find(((ViewGroup) v).getChildAt(i), says); if (t != null) return t; }
        return null;
    }

    private static android.widget.Switch sw(View v) {
        if (v instanceof android.widget.Switch) return (android.widget.Switch) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { android.widget.Switch t = sw(((ViewGroup) v).getChildAt(i)); if (t != null) return t; }
        return null;
    }

    private View screen(String says) { return find(c.get().getWindow().getDecorView(), says); }

    /** The word that is asked about, null: no question on the screen. */
    private String word() {
        for (String w : NEW) if (screen("The word card of " + w) != null) return w;
        return null;
    }

    private String asked() throws Exception { until("it stops and asks", () -> word() != null); assertFalse(FakeFilm.last.getPlayWhenReady()); return word(); }

    private void tap(String says) { View v = screen(says); assertNotNull(says, v); v.performClick(); run(60); }

    private static int line(String w) { return 2000 + 10000 * java.util.Arrays.asList(NEW).indexOf(w); }

    private void shot(View v, String name) throws Exception {
        String to = System.getenv("SHOTS");
        if (to == null) return;
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(to, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    @Test public void itStopsAndEachAnswerCounts() throws Exception {
        open();
        String one = asked();
        long at = FakeFilm.last.getCurrentPosition();
        assertTrue("at the end of its line: " + at, at > line(one) + 2700 && at < line(one) + 3600);
        run(200);
        shot(c.get().getWindow().getDecorView(), "ask");
        tap("Keep: makes the card from this line");
        until("the card is in the tray", () -> Tray.count() == 1);
        until("and counted", () -> picks("kept").size() == 1);
        assertNull(word());
        assertTrue("it plays on", FakeFilm.last.getPlayWhenReady());
        String two = asked();
        assertFalse(one.equals(two));
        tap("Skip: the next best word takes its place");
        assertEquals("three as before", 2, picks("open").size());
        assertTrue(kept(), picks("skip").contains(two));
        assertTrue(FakeFilm.last.getPlayWhenReady());
        String three = asked();
        tap("I know it: into your known words, and the next best word takes its place");
        assertTrue(app.store("it").isKnown(three));
        assertEquals("another one came in", 3, picks("open").size() + picks("kept").size());
    }

    @Test public void theLineOnceMoreAndThenTheQuestion() throws Exception {
        app.prefs().edit().putString(Player.lk("picks_after"), "twice").commit();
        open();
        long[] far = {0, 0};
        until("it plays the line twice", () -> {
            long t = FakeFilm.last.getCurrentPosition();
            if (t > far[0]) far[0] = t; else if (t < far[0] - 2000) far[1]++;
            return word() != null;
        });
        String w = word();
        assertTrue("it went back: " + far[1], far[1] > 0);
        assertFalse(FakeFilm.last.getPlayWhenReady());
        assertEquals("then it waits at the end of the line", line(w) + 2900, FakeFilm.last.getCurrentPosition(), 400);
    }

    @Test public void playingOnMeansLater() throws Exception {
        open();
        for (int k = 0; k < 3; k++) { asked(); FakeFilm.last.play(); until("the question goes", () -> word() == null); }
        until("at the end they are asked", () -> word() != null);
        assertNotNull(screen("Leave the rest"));
        String w = word();
        tap("Keep: makes the card from this line");
        until("the next one", () -> word() != null && !word().equals(w));
        tap("Leave the rest");
        assertNull(word());
        until("the video is over", () -> app.prefs().getBoolean("vdone_Film.mp4", false));
        assertEquals(1, Tray.count());
    }

    @Test public void undoBringsItBack() throws Exception {
        open();
        String w = asked();
        String before = String.valueOf(picks("open"));
        tap("Skip: the next best word takes its place");
        View undo = find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "Undo");
        assertNotNull(undo);
        undo.performClick();
        assertEquals(before, String.valueOf(picks("open")));
        assertFalse(picks("skip").contains(w));
    }

    @Test public void whatWasChosenStaysForTheNextTime() throws Exception {
        open();
        String w = asked();
        tap("Skip: the next best word takes its place");
        Snack.hide();
        String was = String.valueOf(picks("open"));
        c.pause().stop().destroy();
        app.prefs().edit().putFloat("vpos_Film.mp4", 0).commit();
        open();
        assertEquals(was, String.valueOf(picks("open")));
        assertTrue(picks("skip").contains(w));
    }

    @Test public void theListAndTheOffSwitch() throws Exception {
        open();
        FakeFilm.last.pause();
        run(100);
        tap("picks 0/3");
        Dialog d = ShadowDialog.getLatestDialog();
        View v = d.getWindow().getDecorView();
        run(400);
        shot(v, "list");
        assertNotNull(find(v, "Keep all 3"));
        find(v, "Skip: the next best word takes its place").performClick();
        assertEquals(1, picks("skip").size());
        android.widget.Switch off = sw(v);
        assertTrue(off.isChecked());
        off.setChecked(false);
        assertFalse(Picks.on());
        assertNull("its settings go", find(v, "Usual number"));
        d.dismiss();
        Snack.hide();
        FakeFilm.last.play();
        until("off: it plays through", () -> app.prefs().getBoolean("vdone_Film.mp4", false) || word() != null);
        assertNull(word());
    }

    @Test public void thePcSaysWhatAWordIsWorth() throws Exception {
        int reach = PcBar.reach;
        FakePc pc = new FakePc((path, body) -> path.startsWith("/api/recommend/words")
                ? FakePc.text("{\"words\":[{\"w\":\"lanterna\",\"score\":0.9,\"why\":[\"in 4 episodes of Film\"]},{\"w\":\"tempesta\",\"score\":0.8,\"why\":[]},{\"w\":\"candela\",\"score\":0.3,\"why\":[]}],\"freq\":\"ranking\"}") : null);
        try {
            PcBar.reach = PcBar.HERE;
            app.prefs().edit().putString("pc_link", pc.link()).putString(Player.lk("picks_usual"), "v2").commit();
            c = Robolectric.buildActivity(Player.class, new Intent(app, Player.class).putExtra("path", new File(app.videoDir(), "Film.mp4").getPath())).setup();
            run(100);
            FakeFilm.last.pause();
            until("the PC's two best", () -> { try { Thread.sleep(5); } catch (InterruptedException ignored) { } return kept().contains("lanterna") && kept().contains("tempesta") && picks("open").size() == 2; });
        } finally {
            PcBar.reach = reach;
            app.prefs().edit().remove("pc_link").commit();
            pc.close();
        }
    }

    @Test public void theAiOnThePcReadsTheLines() throws Exception {
        int reach = PcBar.reach;
        Files.write(new File(app.videoDir(), "Film.it.srt").toPath(), ("1\n00:00:02,000 --> 00:00:05,000\nAndiamo insieme alla scogliera vecchia.\n\n"
                + "2\n00:00:12,000 --> 00:00:15,000\nAndiamo insieme con la\n\n3\n00:00:15,200 --> 00:00:18,000\nvecchia lanterna.\n\n4\n00:00:32,000 --> 00:00:35,000\nAndiamo insieme alla tempesta vecchia.\n\n").getBytes(StandardCharsets.UTF_8));
        app.store("it").markKnown(new java.util.HashSet<>(java.util.Arrays.asList("con")));
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        FakePc pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/recommend/words")) return FakePc.text("{\"words\":[{\"w\":\"lanterna\",\"show\":\"lanterna\",\"score\":0.5,\"why\":[]},{\"w\":\"scogliera\",\"score\":0.9,\"why\":[]},{\"w\":\"tempesta\",\"score\":0.3,\"why\":[]}],\"freq\":\"ranking\"}");
            if (!path.startsWith("/api/picks/judge")) return null;
            asked.add(body);
            return FakePc.text("{\"words\":{\"scogliera\":{\"drop\":\"name\"},\"lanterna\":{\"drop\":\"\",\"show\":\"lanternina\",\"use\":3,\"i\":2,\"here\":\"lantern\"}},\"left\":0}");
        });
        try {
            PcBar.reach = PcBar.HERE;
            app.prefs().edit().putString("pc_link", pc.link()).putString(Player.lk("picks_usual"), "v1").commit();
            c = Robolectric.buildActivity(Player.class, new Intent(app, Player.class).putExtra("path", new File(app.videoDir(), "Film.mp4").getPath())).setup();
            run(100);
            FakeFilm.last.pause();
            until("the name is out, the other word in", () -> { try { Thread.sleep(5); } catch (InterruptedException ignored) { } return kept().contains("lanternina") && !String.valueOf(picks("open")).contains("scogliera"); });
            assertTrue(asked.get(0), asked.get(0).contains("Andiamo insieme con la") && asked.get(0).contains("\"said\":\"lanterna\""));
            FakeFilm.last.play();
            until("it asks", () -> screen("The word card of lanternina") != null);
            assertTrue("after the whole sentence", FakeFilm.last.getCurrentPosition() > 17500);
            assertNotNull(screen("✦ lantern"));
            assertNotNull("both lines", screen("Andiamo insieme con la vecchia lanterna."));
            run(200);
            shot(c.get().getWindow().getDecorView(), "ai");
            tap("Keep: makes the card from this line");
            until("the card is in the tray", () -> Tray.count() == 1);
            Cards.Request r = Tray.all().get(0);
            assertEquals("lanternina", r.word);
            assertEquals("Andiamo insieme con la vecchia lanterna.", r.sentence);
            assertEquals(12, r.start, 0.6);
            assertEquals(18, r.end, 0.6);
        } finally {
            PcBar.reach = reach;
            app.store("it").markUnknown(new java.util.HashSet<>(java.util.Arrays.asList("con")));
            app.prefs().edit().remove("pc_link").commit();
            pc.close();
        }
    }

    @Test public void aWordInTheListOpensItsWordCard() throws Exception {
        open();
        FakeFilm.last.pause();
        run(100);
        tap("picks 0/3");
        Dialog d = ShadowDialog.getLatestDialog();
        String w = NEW[0];
        for (String x : NEW) if (find(d.getWindow().getDecorView(), "The word card of " + x) != null) w = x;
        find(d.getWindow().getDecorView(), "The word card of " + w).performClick();
        run(600);
        assertFalse(d.isShowing());
        Dialog card = ShadowDialog.getLatestDialog();
        assertTrue("its word card", card != d && card.isShowing());
        assertFalse(FakeFilm.last.getPlayWhenReady());
        card.dismiss();
    }

    @Test public void withoutStopsTheListComesAtTheEnd() throws Exception {
        app.prefs().edit().putString(Player.lk("picks_after"), "on").commit();
        open();
        until("the list opens", () -> { assertNull(word()); Dialog d = ShadowDialog.getLatestDialog(); return d != null && d.isShowing() && find(d.getWindow().getDecorView(), "Keep all 3") != null; });
        Dialog d = ShadowDialog.getLatestDialog();
        find(d.getWindow().getDecorView(), "Keep all: makes the cards of all words still open").performClick();
        until("all three", () -> Tray.count() == 3);
        assertFalse(app.prefs().getBoolean("vdone_Film.mp4", false));
        d.dismiss();
        until("then the video is over", () -> app.prefs().getBoolean("vdone_Film.mp4", false));
    }

    @Test public void aSkipInTheListDoesNotStartTheVideoUnderIt() throws Exception {
        open();
        String w = asked();
        tap("picks 0/3");
        Dialog d = ShadowDialog.getLatestDialog();
        find(d.getWindow().getDecorView(), "Skip: the next best word takes its place").performClick();
        run(300);
        assertTrue(picks("skip").contains(w));
        assertFalse(FakeFilm.last.getPlayWhenReady());
        d.dismiss();
        run(300);
        assertTrue("then it goes on", FakeFilm.last.getPlayWhenReady());
    }

    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test public void sideways() throws Exception {
        open();
        asked();
        run(200);
        View b = screen("Keep: makes the card from this line");
        int[] p = new int[2];
        b.getLocationOnScreen(p);
        assertTrue("on the screen", p[1] > 0 && p[1] + b.getHeight() <= c.get().getWindow().getDecorView().getHeight());
        shot(c.get().getWindow().getDecorView(), "sideways");
    }
}
