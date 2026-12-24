package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.media3.common.PlaybackException;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** A word heard in many clips of your own videos (24 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class ClipsTest {
    private App app;
    private ActivityController<Activity> c;
    private Activity a;

    @Before public void setUp() throws Exception {
        app = App.get();
        app.prefs().edit().clear().putString("lang", "it").commit();
        clean();
        FakeFilm.use();
        video("Prova S01E01.mkv", "1\n00:00:10,000 --> 00:00:12,000\nIl gatto dorme sul divano.\n\n2\n00:01:00,000 --> 00:01:02,500\nDove hai messo il gatto?\n\n3\n00:02:00,000 --> 00:02:02,000\nNon lo so davvero.\n");
        video("Altro S02E03.mkv", "1\n00:05:00,000 --> 00:05:02,000\nQuesto gatto non mangia mai.\n\n2\n00:06:00,000 --> 00:06:02,000\nIl gatto dorme sul divano.\n");
        c = Robolectric.buildActivity(Activity.class).setup();
        a = c.get();
    }

    @After public void clean() { FakeFilm.back(); File[] fs = App.get().videoDir().listFiles(); if (fs != null) for (File f : fs) f.delete(); }

    private void video(String name, String srt) throws Exception {
        Files.write(new File(app.videoDir(), name).toPath(), new byte[]{1});
        Files.write(new File(app.videoDir(), name.replace(".mkv", ".it.srt")).toPath(), srt.getBytes(StandardCharsets.UTF_8));
    }

    private static void until(BooleanSupplier ok) throws InterruptedException {
        for (int k = 0; k < 200 && !ok.getAsBoolean(); k++) { ShadowLooper.idleMainLooper(); Thread.sleep(10); }
        assertTrue(ok.getAsBoolean());
    }

    private static View find(View v, String has) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (has.equals(String.valueOf(v.getContentDescription())) || v instanceof TextView && ((TextView) v).getText().toString().startsWith(has)) return v;
        if (v instanceof ViewGroup) for (int k = 0; k < ((ViewGroup) v).getChildCount(); k++) { View f = find(((ViewGroup) v).getChildAt(k), has); if (f != null) return f; }
        return null;
    }

    private static View see(String s) { Dialog d = ShadowDialog.getLatestDialog(); return d == null ? null : find(d.getWindow().getDecorView(), s); }

    private static void tap(String s) { View v = see(s); assertNotNull(s, v); v.performClick(); ShadowLooper.idleMainLooper(); }

    private FakeFilm open() throws Exception {
        Clips.open(a, "it", "gatto", Collections.emptyList());
        until(() -> FakeFilm.last != null && FakeFilm.last.opened != null);
        return FakeFilm.last;
    }

    @Test public void oneLineAfterTheOtherFromDifferentVideos() throws Exception {
        FakeFilm f = open();
        assertNotNull(see("1/3"));                                   // the line that two episodes share comes once
        String first = f.opened.toString();
        assertTrue(f.isPlaying());
        long at = f.getCurrentPosition();
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertNotNull(see("1/3"));
        ShadowLooper.idleMainLooper(3300, TimeUnit.MILLISECONDS);
        assertNotNull("the next one by itself", see("2/3"));
        assertFalse(first.equals(f.opened.toString()));
        assertTrue(f.isPlaying());
        assertTrue(at > 9000);
        ShadowLooper.idleMainLooper(30, TimeUnit.SECONDS);
        assertNotNull(see("3/3"));
        assertFalse("the last one ends it", f.isPlaying());
        ShadowDialog.getLatestDialog().dismiss();
        ShadowLooper.idleMainLooper();
        assertTrue(f.gone);
    }

    @Test public void staysOnOneWhenYouWant() throws Exception {
        FakeFilm f = open();
        tap("✓  One after the other");
        long from = f.getCurrentPosition();
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS);
        assertNotNull(see("1/3"));
        assertFalse(f.isPlaying());
        assertTrue(f.getCurrentPosition() < from + 4000);
        tap("Again");
        assertTrue(f.isPlaying());
        assertEquals(from, f.getCurrentPosition(), 200);
        tap("With what is around it");
        assertTrue(f.getCurrentPosition() < from - 4000);
        tap("Slower");
        assertEquals(0.75f, f.rate, 0.01f);
        c.pause();
        assertFalse(f.isPlaying());
    }

    @Test public void theEpisodeOpensAtTheLine() throws Exception {
        open();
        tap("Open the episode here");
        Intent i = Shadows.shadowOf(a).getNextStartedActivity();
        assertTrue(i.getStringExtra("path").endsWith(".mkv"));
        assertTrue(i.getDoubleExtra("at", 0) >= 10);
    }

    @Test public void theOnesOnThePcToo() throws Exception {
        String[] asked = new String[1];
        try (FakePc pc = new FakePc((p, b) -> {
            if (!p.startsWith("/api/pocket/search")) return null;
            asked[0] = p;
            return FakePc.text("{\"total\":3,\"results\":[{\"text\":\"Un gatto nero attraversa la strada adesso.\",\"kind\":\"video\",\"name\":\"Terza S01E05\",\"id\":\"zz\",\"file\":\"Terza S01E05.mkv\",\"size\":9,\"start\":33.5,\"end\":36,\"unknown\":0,\"hl\":[\"gatto\"]},"
                    + "{\"text\":\"Il gatto di un libro.\",\"kind\":\"book\",\"name\":\"Un libro\"},{\"text\":\"Il gatto dorme sul divano.\",\"kind\":\"video\",\"name\":\"Prova\",\"id\":\"yy\",\"file\":\"P.mkv\",\"size\":9,\"start\":3,\"end\":6,\"hl\":[\"gatto\"]}]}");
        })) {
            app.prefs().edit().putString("pc_link", pc.link()).commit();
            FakeFilm f = open();
            until(() -> see("1/4") != null);
            View row = see("Un gatto nero");
            assertNotNull(row);
            while (!row.isClickable()) row = (View) row.getParent();
            row.performClick();
            ShadowLooper.idleMainLooper();
            assertTrue(f.opened.toString(), f.opened.toString().contains("/api/pocket/file?id=zz"));
            assertEquals(33200, f.getCurrentPosition(), 100);
            f.fail(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED);
            ShadowLooper.idleMainLooper();
            assertTrue("the PC converts it", f.opened.toString().contains("/api/pocket/hls?id=zz"));
            Cards.Request r = Clips.pc(com.batchmine.pocket.core.Json.arr(com.batchmine.pocket.core.Json.parse("[{\"text\":\"Un gatto.\",\"id\":\"zz\",\"file\":\"Terza S01E05.mkv\",\"start\":1,\"end\":2}]"))).get(0).card("it");
            assertEquals("Terza S01E05.mkv", r.videoName);
            assertTrue(r.video.contains("id=zz"));
        }
    }

    @Test public void saysWhenThereIsNone() throws Exception {
        Clips.open(a, "it", "elefante", Collections.emptyList());
        until(() -> see("None of the videos on the phone") != null);
        assertNull(see("Again"));
    }

    @Test public void onesThatDoNotPlayAreLeftOut() throws Exception {
        FakeFilm f = open();
        f.fail(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED);
        ShadowLooper.idleMainLooper(900, TimeUnit.MILLISECONDS);
        assertNotNull(see("2/3"));
        assertTrue(f.isPlaying());
        assertNotNull(see("“"));
    }

    @Test public void mixed() {
        List<Clips.Clip> l = new ArrayList<>();
        for (String s : new String[]{"A:uno due tre", "A:quattro cinque", "B:sei sette otto", "A:Uno, due tre!", "A:nove dieci"}) {
            Clips.Clip x = new Clips.Clip();
            x.name = s.substring(0, 1); x.text = s.substring(2);
            l.add(x);
        }
        StringBuilder b = new StringBuilder();
        for (Clips.Clip x : Clips.mix(l, 9)) b.append(x.name);
        assertEquals(4, b.length());
        assertTrue(b.toString(), b.toString().startsWith("ABA") || b.toString().startsWith("BA"));
    }
}
