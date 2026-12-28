package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** The lines of a podcast glide from one to the next (28 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LineGlideTest {
    private App app;
    private ActivityController<Player> c;
    private ListView list;

    @Before public void setUp() throws Exception {
        app = App.get();
        FakeFilm.use();
        app.prefs().edit().clear().putString("lang", "it").putString("vpod_Puntata.mp3", "show/1").commit();
        Files.write(new File(app.videoDir(), "Puntata.mp3").toPath(), new byte[]{1});
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 60; i++) b.append(String.format(Locale.ROOT, "%d\n00:%02d:%02d,000 --> 00:%02d:%02d,000\nQuesta riga numero %d parla di una cosa.\n\n", i + 1, i * 3 / 60, i * 3 % 60, (i * 3 + 2) / 60, (i * 3 + 2) % 60, i));
        Files.write(new File(app.videoDir(), "Puntata.it.srt").toPath(), b.toString().getBytes(StandardCharsets.UTF_8));
        c = Robolectric.buildActivity(Player.class, new Intent(app, Player.class).putExtra("path", new File(app.videoDir(), "Puntata.mp3").getPath())).setup();
        run(500);
        list = find(c.get().getWindow().getDecorView());
        ShadowChoreographer.setPaused(true);                                    // (else an animation runs to its end at once)
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        FakeFilm.last.play();
    }

    @After public void clean() {
        if (c != null) c.pause().stop().destroy();
        FakeFilm.back();
        ShadowChoreographer.setPaused(false);
        ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(1));
        File[] fs = app.videoDir().listFiles();
        if (fs != null) for (File f : fs) assertTrue(f.delete());
    }

    private static ListView find(View v) {
        if (v instanceof ListView) return (ListView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { ListView l = find(((ViewGroup) v).getChildAt(i)); if (l != null) return l; }
        return null;
    }

    private void run(int ms) { ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS); }

    private void until(int ms) { while (FakeFilm.last.getCurrentPosition() < ms) run(10); }

    private View row(int i) { return list.getChildAt(i - list.getFirstVisiblePosition()); }

    private static View body(View row) { return ((ViewGroup) row).getChildAt(1); }

    private int off(int i) { return Math.abs(row(i).getTop() - (int) ((list.getHeight() - row(i).getHeight()) * 0.42f)); }

    @Test public void everyLineIsFollowedInSmallSteps() {
        until(20900);
        for (int i = 7; i < 12; i++) {                                          // (before: only the first of them, then nothing for five seconds)
            until(i * 3000 - 100);
            assertTrue("line " + (i - 1) + " is in its place, off by " + off(i - 1), off(i - 1) <= 2);
            View next = row(i);
            int from = next.getTop(), before = from, most = 0, moves = 0;
            for (int k = 0; k < 40; k++) { run(16); assertSame("the row is moved, not built again", next, row(i)); int d = before - next.getTop(); before = next.getTop(); assertTrue("never back: " + d, d >= 0); most = Math.max(most, d); if (d > 0) moves++; }
            assertTrue("it moved " + (from - before), from - before > 20);
            assertTrue("in many steps: " + moves, moves >= 8);
            assertTrue("no jump: " + most + " of " + (from - before), most <= (from - before) / 3);
        }
    }

    @Test public void theLineStaysLitInAPause() {
        until(23500);                                                           // line 7 ended at 23, line 8 begins at 24
        assertEquals(1f, body(row(7)).getScaleX(), 0.001f);
        assertEquals(1f, body(row(7)).getAlpha(), 0.001f);
        assertTrue(body(row(8)).getScaleX() < 0.9f);
        int h = row(8).getHeight();
        until(24800);
        assertEquals(1f, body(row(8)).getScaleX(), 0.001f);
        assertEquals("its text does not wrap anew", h, row(8).getHeight());
        assertTrue(body(row(7)).getAlpha() < 0.5f);
    }
}
