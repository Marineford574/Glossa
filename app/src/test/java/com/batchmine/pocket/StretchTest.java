package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.view.View;

import com.batchmine.pocket.core.Json;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** A stretch of lines round and round, the speed of each series, a picture of your own on a card (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class StretchTest {
    private App app;
    private ActivityController<Player> c;

    @Before public void setUp() throws Exception {
        app = App.get();
        app.prefs().edit().clear().putString("lang", "it").commit();
        FakeFilm.use();
        for (String n : new String[]{"Prova S01E01", "Prova S01E02", "Altro S01E01"}) {
            Files.write(new File(app.videoDir(), n + ".mkv").toPath(), new byte[]{1});
            Files.write(new File(app.videoDir(), n + ".it.srt").toPath(), ("1\n00:00:10,000 --> 00:00:12,000\nUno.\n\n2\n00:00:13,000 --> 00:00:15,000\nDue.\n\n3\n00:00:16,000 --> 00:00:18,000\nTre.\n\n4\n00:01:00,000 --> 00:01:02,000\nQuattro.\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    @After public void clean() {
        if (c != null) c.pause().stop().destroy();
        FakeFilm.back();
        for (Map<String, Object> p : app.store("it").pending()) app.store("it").removePending(String.valueOf(p.get("id")));
        File[] fs = app.videoDir().listFiles();
        if (fs != null) for (File f : fs) assertTrue(f.delete());
    }

    private Player open(String name) {
        c = Robolectric.buildActivity(Player.class, new Intent(app, Player.class).putExtra("path", new File(app.videoDir(), name + ".mkv").getPath())).setup();
        run(500);
        return c.get();
    }

    private void run(int ms) { ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS); }

    private double at() { return FakeFilm.last.getCurrentPosition() / 1000.0; }

    @Test public void twoLinesGoRoundUntilYouSayStop() {
        Player p = open("Prova S01E01");
        p.loopLines(0, 1);
        double most = 0;
        for (int i = 0; i < 150; i++) { run(100); most = Math.max(most, at()); }
        assertTrue("it plays", most > 14.5);
        assertTrue("and never gets past the second line: " + most, most < 15.6);
        View stop = SwipeTest.find(p.getWindow().getDecorView(), "looping 2 lines");
        assertNotNull("it says so at the top", stop);
        stop.performClick();
        for (int i = 0; i < 80; i++) run(100);
        assertTrue("then on with the film: " + at(), at() > 15.6);
        assertNull(SwipeTest.find(p.getWindow().getDecorView(), "looping"));
    }

    @Test public void quietBetweenTheRounds() {
        app.prefs().edit().putInt("stretch_gap", 3).commit();
        Player p = open("Prova S01E01");
        p.loopLines(1, 1);
        for (int i = 0; i < 23; i++) run(100);
        assertFalse("quiet", FakeFilm.last.getPlayWhenReady());
        for (int i = 0; i < 35; i++) run(100);
        assertTrue("and again", FakeFilm.last.getPlayWhenReady());
        assertTrue(at() < 15.3);
    }

    @Test public void theLinesAreChosenWithTwoTaps() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        List<com.batchmine.pocket.core.Subs.Cue> cs = com.batchmine.pocket.core.Subs.parse("1\n00:00:10,000 --> 00:00:12,000\nUno.\n\n2\n00:00:13,000 --> 00:00:15,000\nDue.\n\n3\n00:00:16,000 --> 00:00:18,000\nTre.\n");
        int[] got = {-1, -1};
        Stretch.show(a, cs, 0, 2, false, (f, t) -> { got[0] = f; got[1] = t; }, () -> { });
        View top = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertNotNull(SwipeTest.find(top, "Loop 3 lines · 0:08"));
        android.widget.ListView l = list(top);
        l.performItemClick(null, 1, 1);
        assertNotNull(SwipeTest.find(top, "Now tap the last line."));
        l.performItemClick(null, 2, 2);
        SwipeTest.find(top, "Loop 2 lines").performClick();
        assertEquals(1, got[0]);
        assertEquals(2, got[1]);
    }

    private static android.widget.ListView list(View v) {
        if (v instanceof android.widget.ListView) return (android.widget.ListView) v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) { android.widget.ListView l = list(((android.view.ViewGroup) v).getChildAt(i)); if (l != null) return l; }
        return null;
    }

    @Test public void eachSeriesKeepsItsSpeed() {
        File one = new File(app.videoDir(), "Prova S01E01.mkv"), two = new File(app.videoDir(), "Prova S01E02.mkv"), other = new File(app.videoDir(), "Altro S01E01.mkv");
        app.prefs().edit().putFloat("speed_it", 0.9f).commit();
        assertEquals("the old speed of the language", 0.9f, Speeds.get(other, "it"), 0.001f);
        Speeds.set(one, "it", 0.75f);
        assertEquals("the next episode too", 0.75f, Speeds.get(two, "it"), 0.001f);
        assertEquals("not another series", 0.9f, Speeds.get(other, "it"), 0.001f);
        open("Prova S01E02");
        assertEquals(0.75f, FakeFilm.last.rate, 0.001f);
        Speeds.setAll("it", 1.1f);
        assertEquals(1.1f, Speeds.get(one, "it"), 0.001f);
        app.prefs().edit().putString("vpod_x.link", "show1/ep1").putString("vpod_y.link", "show1/ep2").commit();
        Speeds.set(new File("x.link"), "it", 1.5f);
        assertEquals("the same podcast", 1.5f, Speeds.get(new File("y.link"), "it"), 0.001f);
        app.prefs().edit().putFloat("ab_speed", 0.85f).commit();
        Speeds.book("b1", 1.3f);
        assertEquals(1.3f, Speeds.book("b1"), 0.001f);
        assertEquals(0.85f, Speeds.book("b2"), 0.001f);
    }

    private static Bitmap photo() { Bitmap b = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888); b.eraseColor(0xFF336699); return b; }

    @Test public void yourPictureGoesToThePcWithTheCard() throws Exception {
        app.prefs().edit().putString("card_mode", "pc").commit();
        Cards.Request r = new Cards.Request();
        r.lang = "it"; r.word = "gatto"; r.sentence = "Ecco il gatto."; r.photo = FramePick.keep(photo());
        assertTrue(FramePick.has(r.copy()) && FramePick.has(Tray.fromJson(Tray.toJson(r))));
        String[] body = {""};
        try (FakePc pc = new FakePc((path, b) -> { if (path.startsWith("/api/pocket/push")) body[0] = b; return FakePc.text("{\"ok\":true,\"lang\":\"it\",\"cards\":[]}"); })) {
            Activity a = Robolectric.buildActivity(Activity.class).setup().get();
            Cards.keepForPc(a, r, null, null);
            Map<String, Object> waits = app.store("it").pending().get(0);
            assertTrue("only its file waits here", waits.containsKey("photo") && !waits.containsKey("image"));
            app.prefs().edit().putString("pc_link", pc.link()).commit();
            com.batchmine.pocket.core.PcLink.parse(pc.link()).sync(app.store("it"));
        }
        Map<String, Object> c = Json.obj(Json.arr(Json.obj(Json.parse(body[0])).get("cards")).get(0));
        assertTrue(String.valueOf(c.get("image")).startsWith("data:image/jpeg;base64,/9j"));
        assertFalse(c.containsKey("photo"));
    }

    @Test public void aCardWithYourPictureCanBeSeenAndThePictureTakenOff() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        Cards.Request r = new Cards.Request();
        r.lang = "it"; r.word = "gatto"; r.sentence = "Ecco il gatto."; r.photo = FramePick.keep(photo());
        Cards.Request[] got = {null};
        CardSheet.show(a, r, "The card", "Make the card", x -> got[0] = x);
        Dialog d = ShadowDialog.getLatestDialog();
        View top = d.getWindow().getDecorView();
        assertNotNull(SwipeTest.find(top, "Your picture on the card"));
        SwipeTest.find(top, "Take it off the card").performClick();
        assertNotNull(SwipeTest.find(top, "Your pictures"));
        SwipeTest.find(top, "Make the card").performClick();
        assertEquals("", got[0].photo);
    }

    @Test public void hardLinesAsOneAudio() throws Exception {
        Chorus.Cutter was = Chorus.cutter;
        Chorus.cutter = (ctx, from, start, end, dir, base) -> {
            if (start > 50) throw new java.io.IOException("gone");
            File f = new File(dir, base + ".wav");
            Files.write(f.toPath(), com.batchmine.pocket.core.SoundTools.wav(new short[16000 * 2], 16000));
            return f;
        };
        try {
            String v = "Prova S01E01.mkv";
            Marks.add(v, 10, "Uno.", true);
            Marks.add(v, 13, "Due.", false);
            Marks.add(v, 60, "Quattro.", false);
            assertEquals(1, HardAudio.lines("it", 0, 1).size());
            List<HardAudio.Line> ls = HardAudio.lines("it", 1, 0);
            assertEquals(3, ls.size());
            assertEquals("the one that cannot be cut is left out", 2, HardAudio.make("it", ls, 2, k -> { }));
            File f = HardAudio.file("it");
            List<com.batchmine.pocket.core.Subs.Cue> cs = Player.cuesOf(f, "it");
            assertEquals(4, cs.size());
            assertEquals("Due.", cs.get(2).text);
            Activity a = Robolectric.buildActivity(Activity.class).setup().get();
            app.prefs().edit().putBoolean("vdone_" + f.getName(), true).commit();
            HardAudio.show(a, () -> { });
            View off = SwipeTest.find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "Take these 2 off the list");
            while (!off.hasOnClickListeners()) off = (View) off.getParent();
            off.performClick();
            assertEquals("the one not heard stays", 1, Marks.list(v).size());
            HardAudio.play(a, "it");
            c = Robolectric.buildActivity(Player.class, org.robolectric.Shadows.shadowOf(a).getNextStartedActivity()).setup();
            run(500);
            assertNotNull(SwipeTest.find(c.get().getWindow().getDecorView(), "Uno."));
        } finally { Chorus.cutter = was; for (File x : app.dir("hardaudio").listFiles()) x.delete(); }
    }
}
