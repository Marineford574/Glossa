package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowLooper;

/** Headphone mode: a call stops it only for a while, and the time counts. */
@RunWith(RobolectricTestRunner.class)
public class ListenTest {
    private Listen l;

    @After public void tearDown() { FakeFilm.back(); }

    @Before public void setUp() {
        App.get().prefs().edit().clear().commit();
        Stopwatch.stop();
        Uri u = Uri.parse("file:///ep.mp3");
        FakeFilm.use();
        l = Robolectric.buildService(Listen.class, new Intent().putExtra("path", "/x/ep.mp3").putExtra("uri", u.toString()).putExtra("pos", 60000)).create().startCommand(0, 1).get();
        ShadowLooper.idleMainLooper();
        assertTrue(plays());
    }

    private boolean plays() {
        ShadowLooper.idleMainLooper();
        return FakeFilm.last.isPlaying();
    }

    @Test public void goesOnAfterACall() {
        l.focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        assertFalse(plays());
        assertFalse("it must stay in front while it waits", Shadows.shadowOf(l).isForegroundStopped());
        l.focus(AudioManager.AUDIOFOCUS_GAIN);
        assertTrue(plays());
    }

    @Test public void staysQuietWhenAnotherAppTookOverForGood() {
        l.focus(AudioManager.AUDIOFOCUS_LOSS);
        l.focus(AudioManager.AUDIOFOCUS_GAIN);
        assertFalse(plays());
    }

    @Test public void staysQuietWhenYouPausedIt() {
        l.onStartCommand(new Intent(Listen.TOGGLE), 0, 2);
        l.focus(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);
        l.focus(AudioManager.AUDIOFOCUS_GAIN);
        assertFalse(plays());
    }

    @Test public void theTimeAndThePlaceAreKept() {
        ShadowLooper.idleMainLooper(65, java.util.concurrent.TimeUnit.SECONDS);
        assertEquals(60, Stopwatch.seconds(Stopwatch.day(System.currentTimeMillis()), "watch"));
        assertEquals("the same per language, for the PC", 60, App.get().prefs().getInt("swl_" + Stopwatch.day(System.currentTimeMillis()) + "_it_watch", 0));
        assertEquals(120f, App.get().prefs().getFloat("vpos_ep.mp3", 0), 11f);
    }

    private static android.view.KeyEvent back(int action) { return new android.view.KeyEvent(action, android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS); }

    @Test public void theBackButtonMarksOnlyWhenSetSo() {
        assertFalse(l.markKey(back(android.view.KeyEvent.ACTION_DOWN)));
        assertEquals(0, Marks.list("ep.mp3").size());
        App.get().prefs().edit().putBoolean(Listen.MARK_KEY, true).commit();
        assertTrue(l.markKey(back(android.view.KeyEvent.ACTION_DOWN)));
        assertTrue(l.markKey(back(android.view.KeyEvent.ACTION_UP)));
        assertEquals("one press, one mark; without lines it says when", 1, Marks.list("ep.mp3").size());
    }

    @Test public void marksTheLineYouHeardAndPressingAgainKeepsIt() {
        Listen.lines = new String[]{"Prima", "Seconda", "Terza"};
        Listen.shift = 2;
        l = Robolectric.buildService(Listen.class, new Intent().putExtra("path", "/x/ep.mp3").putExtra("uri", "file:///ep.mp3").putExtra("pos", 60500)
                .putExtra("starts", new double[]{50, 60, 70}).putExtra("ends", new double[]{59, 69, 79})).create().startCommand(0, 3).get();
        ShadowLooper.idleMainLooper();
        l.mark();                                                        // half a second into the second line: the first was meant
        l.mark();
        assertEquals(1, Marks.list("ep.mp3").size());
        assertEquals("Prima", Marks.list("ep.mp3").get(0).text);
        assertEquals("the time of the subtitle, not moved", 48, Marks.list("ep.mp3").get(0).start, 0.01);
        ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS);
        l.mark();
        assertEquals("Seconda", Marks.list("ep.mp3").get(1).text);
    }

    // ---------------------------------------------------------------- the sleep timer (25 Dec 2026)
    /** The minutes left as the phone's own clock counts them (the test's clock does not move it). */
    private void left(long ms) { Listen.sleepAt = System.currentTimeMillis() + ms; l.nod.step(); ShadowLooper.idleMainLooper(); }

    @Test public void theSoundFadesInTheLastMinute() {
        left(120000);
        assertEquals(1f, FakeFilm.last.loud, 0.001);
        left(30000);
        assertEquals(0.25f, FakeFilm.last.loud, 0.02);
        left(1000);
        assertEquals("never quite silent", 0.03f, FakeFilm.last.loud, 0.001);
        l.nod.shaken();
        ShadowLooper.idleMainLooper();
        assertEquals("loud again", 1f, FakeFilm.last.loud, 0.001);
        assertEquals("ten minutes more", 600000, Listen.sleepAt - System.currentTimeMillis(), 2000);
        l.nod.shaken();
        assertEquals("a shake before the last minute does nothing", 600000, Listen.sleepAt - System.currentTimeMillis(), 2000);
        Listen.sleepAt = 0;
        assertTrue(plays());
    }

    @Test public void itStopsWhenNobodyShakes() {
        left(30000);
        Listen.sleepAt = System.currentTimeMillis() - 1;
        l.onStartCommand(new Intent(Listen.TOGGLE), 0, 2);
        l.onStartCommand(new Intent(Listen.TOGGLE), 0, 3);
        l.sleepCheck();
        assertFalse(plays());
        assertEquals("the next time it is loud", 1f, FakeFilm.last.loud, 0.001);
        assertEquals(0, Listen.sleepAt);
    }
}
