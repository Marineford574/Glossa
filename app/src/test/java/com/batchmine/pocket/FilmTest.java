package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.TrackGroup;

import com.google.common.collect.ImmutableList;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

/** The player with its engine: the place, leaving and coming back, faults, sound tracks. */
@RunWith(RobolectricTestRunner.class)
public class FilmTest {
    private File v;
    private ActivityController<Player> c;

    @Before public void setUp() throws Exception {
        App.get().prefs().edit().clear().putString("lang", "it").putBoolean("headphone_mode", false).commit();
        FakeFilm.use();
        v = new File(App.get().videoDir(), "Prova S01E01.mp4");
        Files.write(v.toPath(), new byte[2000]);
    }

    @After public void tearDown() { FakeFilm.back(); for (File f : App.get().videoDir().listFiles()) assertTrue(f.delete()); }

    private FakeFilm open(File f) {
        c = Robolectric.buildActivity(Player.class, new Intent(RuntimeEnvironment.getApplication(), Player.class).putExtra("path", f.getPath()));
        c.create().start().resume();
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
        return FakeFilm.last;
    }

    private float place() { return App.get().prefs().getFloat("vpos_" + v.getName(), -1); }

    @Test public void goesOnWhereYouStopped() {
        App.get().prefs().edit().putFloat("vpos_" + v.getName(), 100f).commit();
        FakeFilm f = open(v);
        assertTrue(f.isPlaying());
        assertEquals(98000, f.getCurrentPosition(), 1000);
        ShadowLooper.idleMainLooper(10, TimeUnit.SECONDS);
        c.pause();
        assertFalse(f.isPlaying());
        assertEquals(108f, place(), 1.5f);
    }

    @Test public void startsAgainWhatWasSeenToTheEnd() {
        App.get().prefs().edit().putFloat("vpos_" + v.getName(), 598f).commit();
        assertEquals(0, open(v).getCurrentPosition(), 1000);
    }

    @Test public void letsGoOfTheDecoderAndPlaysOnWhenYouComeBack() {
        FakeFilm f = open(v);
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS);
        c.pause().stop();
        assertEquals(androidx.media3.common.Player.STATE_IDLE, f.getPlaybackState());
        ShadowLooper.idleMainLooper(60, TimeUnit.SECONDS);
        c.start().resume();
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
        assertTrue(f.isPlaying());
        assertEquals(20000, f.getCurrentPosition(), 2000);
        c.pause().stop().destroy();
        assertTrue(f.gone);
    }

    @Test public void staysPausedWhenYouPausedIt() {
        FakeFilm f = open(v);
        f.pause();
        c.pause().stop().start().resume();
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
        assertFalse(f.isPlaying());
    }

    @Test public void whatThePhoneCannotPlayIsConvertedByThePc() throws Exception {
        try (FakePc pc = new FakePc((p, b) -> null)) {
            App.get().prefs().edit().putString("pc_link", pc.link()).commit();
            File l = new File(App.get().videoDir(), "Prova S01E02.mkv.vlink");
            Files.write(l.toPath(), "pcfile:abc\nProva S01E02.mkv".getBytes(StandardCharsets.UTF_8));
            App.get().prefs().edit().putString("vinfo_abc", "{\"v\":\"h264\",\"a\":\"aac\",\"box\":\"mkv\",\"ffmpeg\":true,\"h\":1080,\"w\":1920}").commit();
            FakeFilm f = open(l);
            assertTrue(String.valueOf(f.opened), String.valueOf(f.opened).contains("/api/pocket/file?id=abc"));
            f.fail(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED);
            ShadowLooper.idleMainLooper();
            assertTrue("the PC is off: converting would not help", f.opened.toString().contains("/api/pocket/file?"));
            assertNotNull(ShadowDialog.getLatestDialog());
            f.prepare();
            ShadowLooper.idleMainLooper(30, TimeUnit.SECONDS);
            f.fail(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED);
            ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
            assertTrue(f.opened.toString().contains("/api/pocket/hls?id=abc"));
            assertTrue("it goes on where it was", f.isPlaying() && f.getCurrentPosition() > 25000);
        }
    }

    private static androidx.media3.common.Tracks.Group sound(String lang, boolean plays) {
        Format x = new Format.Builder().setSampleMimeType(plays ? "audio/mp4a-latm" : "audio/vnd.dts").setLanguage(lang).build();
        return new androidx.media3.common.Tracks.Group(new TrackGroup(lang, x), false, new int[]{plays ? C.FORMAT_HANDLED : C.FORMAT_UNSUPPORTED_SUBTYPE}, new boolean[]{false});
    }

    private static String chosen(FakeFilm f) {
        for (androidx.media3.common.TrackSelectionOverride o : f.choice.overrides.values()) return o.mediaTrackGroup.getFormat(0).language;
        return "";
    }

    @Test public void theSoundInTheLanguageYouLearn() {
        FakeFilm.tracks = new androidx.media3.common.Tracks(ImmutableList.of(sound("en", true), sound("it", true)));
        FakeFilm f = open(v);
        assertEquals("it", chosen(f));
        FakeFilm.tracks = new androidx.media3.common.Tracks(ImmutableList.of(sound("en", true), sound("it", false)));
        assertEquals("a track without a decoder would be silent", "", chosen(open(v)));
        assertEquals(null, ShadowDialog.getLatestDialog());
    }

    @Test public void saysSoWhenThereIsNoDecoderForTheSound() {
        FakeFilm.tracks = new androidx.media3.common.Tracks(ImmutableList.of(sound("it", false)));
        open(v);
        assertNotNull(ShadowDialog.getLatestDialog());
    }

    @Test public void convertedVideosAreKnownAsPieces() {
        android.net.Uri u = android.net.Uri.parse("http://127.0.0.1:1/api/pocket/hls?id=a&as=x.m3u8");
        assertEquals("application/x-mpegURL", Exo.item(u).localConfiguration.mimeType);
        assertEquals("DTS", Exo.kindName("audio/vnd.dts.hd"));
        assertEquals("HEVC", Exo.kindName("video/hevc"));
    }
}
