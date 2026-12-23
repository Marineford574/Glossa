package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowMediaPlayer;
import org.robolectric.shadows.util.DataSource;

/** Headphone mode: a call stops it only for a while, and the time counts. */
@RunWith(RobolectricTestRunner.class)
public class ListenTest {
    private Listen l;

    @Before public void setUp() {
        App.get().prefs().edit().clear().commit();
        Stopwatch.stop();
        Uri u = Uri.parse("file:///ep.mp3");
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(RuntimeEnvironment.getApplication(), u), new ShadowMediaPlayer.MediaInfo(600000, 0));
        l = Robolectric.buildService(Listen.class, new Intent().putExtra("path", "/x/ep.mp3").putExtra("uri", u.toString()).putExtra("pos", 60000)).create().startCommand(0, 1).get();
        ShadowLooper.idleMainLooper();
        assertTrue(plays());
    }

    private boolean plays() {
        try {
            java.lang.reflect.Field f = Listen.class.getDeclaredField("mp");
            f.setAccessible(true);
            return ((MediaPlayer) f.get(l)).isPlaying();
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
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
        assertEquals(120f, App.get().prefs().getFloat("vpos_ep.mp3", 0), 11f);
    }
}
