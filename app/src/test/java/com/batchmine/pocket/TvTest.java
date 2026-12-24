package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.net.Uri;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/** A video on the TV: what the TV gets from the phone, and the player as its remote control. */
@RunWith(RobolectricTestRunner.class)
public class TvTest {
    /** A TV that does what it is told, a moment later when SLOW. */
    static final class FakeTv implements Tv.Screen {
        String address, kind, title;
        String[] subs;
        long at, start;
        int state = IDLE, sub, loads;
        float speed;
        boolean left;
        double volume = 0.5;
        Runnable changed, jump;

        void now(int s) { state = s; if (changed != null) changed.run(); }

        @Override public String name() { return "Living room"; }
        @Override public void load(String a, String k, String t, String[] s, String lang, int which, long ms, boolean play, float sp) { address = a; kind = k; title = t; subs = s; sub = which; start = at = ms; speed = sp; loads++; state = WAITS; }
        @Override public void play() { now(PLAYS); }
        @Override public void pause() { now(PAUSED); }
        @Override public void seek(long ms, Runnable done) { jump = () -> { at = ms; done.run(); }; }
        @Override public void speed(float s) { speed = s; }
        @Override public void sub(int which) { sub = which; }
        @Override public long at() { return at; }
        @Override public long length() { return state == IDLE || state == WAITS ? 0 : 600000; }
        @Override public int state() { return state; }
        @Override public double volume() { return volume; }
        @Override public void volume(double v) { volume = v; }
        @Override public void leave() { left = true; }
        @Override public void tell(Runnable r) { changed = r; }
    }

    private File v;

    @Before public void setUp() throws Exception {
        App.get().prefs().edit().clear().putString("lang", "it").putString("warmup", "off").putString("wrapup", "off").commit();
        FakeFilm.use();
        Tv.home = InetAddress::getLoopbackAddress;
        byte[] b = new byte[200000];
        for (int k = 0; k < b.length; k++) b[k] = (byte) (k * 31);
        v = new File(App.get().videoDir(), "Prova S01E01.mp4");
        Files.write(v.toPath(), b);
        Files.write(new File(App.get().videoDir(), "Prova S01E01.it.srt").toPath(), "1\n00:00:01,000 --> 00:00:03,000\nCiao Anna & Bea\n\n2\n00:01:00,000 --> 00:01:02,500\nVieni\n".getBytes(StandardCharsets.UTF_8));
    }

    @After public void tearDown() {
        FakeFilm.back();
        Tv.onChange = null; Tv.onEnd = null; Tv.onProblem = null;
        if (Tv.now != null) Tv.now.onDestroy();
        for (File f : App.get().videoDir().listFiles()) assertTrue(f.delete());
    }

    private static HttpURLConnection ask(String a, String range) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(a).openConnection();
        if (range != null) c.setRequestProperty("Range", range);
        return c;
    }

    private static byte[] all(HttpURLConnection c) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream in = c.getInputStream()) { byte[] b = new byte[8192]; for (int k; (k = in.read(b)) >= 0; ) o.write(b, 0, k); }
        return o.toByteArray();
    }

    @Test public void handsOverAFileInParts() throws Exception {
        byte[] want = Files.readAllBytes(v.toPath());
        try (TvServer s = new TvServer(InetAddress.getLoopbackAddress())) {
            s.video(Uri.fromFile(v), "video/mp4");
            s.subs("WEBVTT\n");
            HttpURLConnection c = ask(s.address("video.mp4"), null);
            assertEquals(200, c.getResponseCode());
            assertEquals("video/mp4", c.getContentType());
            assertTrue(Arrays.equals(want, all(c)));
            c = ask(s.address("video.mp4"), "bytes=1000-1999");
            assertEquals(206, c.getResponseCode());
            assertEquals("bytes 1000-1999/200000", c.getHeaderField("Content-Range"));
            assertTrue(Arrays.equals(Arrays.copyOfRange(want, 1000, 2000), all(c)));
            assertEquals(206, (c = ask(s.address("video.mp4"), "bytes=199990-")).getResponseCode());
            assertEquals(10, all(c).length);
            assertEquals(416, ask(s.address("video.mp4"), "bytes=300000-").getResponseCode());
            c = ask(s.address("s0.vtt"), null);
            assertEquals("*", c.getHeaderField("Access-Control-Allow-Origin"));
            assertEquals("WEBVTT\n", new String(all(c), StandardCharsets.UTF_8));
            assertEquals("nothing else of the phone", 404, ask(s.address("../../words.json"), null).getResponseCode());
            assertEquals(404, ask(s.address("s1.vtt"), null).getResponseCode());
            URL u = new URL(s.address("video.mp4"));
            assertEquals("only with the secret part", 404, ask("http://" + u.getAuthority() + "/video.mp4", null).getResponseCode());
        }
    }

    @Test public void passesOnThePiecesOfThePc() throws Exception {
        try (FakePc pc = new FakePc((p, b) -> p.startsWith("/api/pocket/hls?") ? "#EXTM3U\n#EXTINF:6.000,\n/api/pocket/hls_seg?id=a&n=0&t=token\n#EXTINF:6.000,\n/api/pocket/hls_seg?id=a&n=1&t=token\n#EXT-X-ENDLIST\n".getBytes()
                : p.contains("hls_seg") && p.contains("n=1") ? "second".getBytes() : null); TvServer s = new TvServer(InetAddress.getLoopbackAddress())) {
            s.converted(pc.link().replace("/?t=token", "") + "/api/pocket/hls?id=a");
            String l = new String(all(ask(s.address("list.m3u8"), null)), StandardCharsets.UTF_8);
            assertEquals("#EXTM3U\n#EXTINF:6.000,\np0.ts\n#EXTINF:6.000,\np1.ts\n#EXT-X-ENDLIST\n", l);
            assertFalse("the key to the PC stays on the phone", l.contains("token"));
            HttpURLConnection c = ask(s.address("p1.ts"), null);
            assertEquals("second", new String(all(c), StandardCharsets.UTF_8));
            assertEquals("*", c.getHeaderField("Access-Control-Allow-Origin"));
            assertEquals(404, ask(s.address("p2.ts"), null).getResponseCode());
        }
    }

    private static void wait(java.util.function.BooleanSupplier until) throws Exception {
        for (int k = 0; k < 200 && !until.getAsBoolean(); k++) { ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS); Thread.sleep(10); }
        assertTrue(until.getAsBoolean());
    }

    private ActivityController<Player> open() {
        ActivityController<Player> c = Robolectric.buildActivity(Player.class, new Intent(RuntimeEnvironment.getApplication(), Player.class).putExtra("path", v.getPath()));
        c.create().start().resume();
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
        return c;
    }

    private Tv service() { Tv t = Robolectric.buildService(Tv.class, new Intent()).create().startCommand(0, 1).get(); ShadowLooper.idleMainLooper(); return t; }

    private FakeTv send(ActivityController<Player> c) throws Exception {
        FakeTv tv = new FakeTv();
        java.lang.reflect.Method m = Player.class.getDeclaredMethod("sendToTv", Tv.Screen.class);
        m.setAccessible(true);
        m.invoke(c.get(), tv);
        wait(() -> org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).peekNextStartedService() != null);
        service();
        wait(() -> film(c).onTv());
        return tv;
    }

    private static Film film(ActivityController<Player> c) {
        try { java.lang.reflect.Field f = Player.class.getDeclaredField("video"); f.setAccessible(true); return (Film) f.get(c.get()); } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    @Test public void thePlayerIsTheRemoteControl() throws Exception {
        ActivityController<Player> c = open();
        ShadowLooper.idleMainLooper(30, TimeUnit.SECONDS);
        FakeTv tv = send(c);
        Film f = film(c);
        assertEquals("video/mp4", tv.kind);
        assertEquals(30000, tv.start, 1500);
        assertEquals("the phone's own picture rests", androidx.media3.common.Player.STATE_IDLE, FakeFilm.last.getPlaybackState());
        assertEquals(3, tv.subs.length);
        assertEquals("WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nCiao Anna &amp; Bea\n\n00:01:00.000 --> 00:01:02.500\nVieni\n", new String(all(ask(tv.subs[0], null)), StandardCharsets.UTF_8));
        assertEquals(200000, all(ask(tv.address, null)).length);
        tv.now(Tv.Screen.PLAYS);
        assertTrue(f.isPlaying());
        f.seekTo(90000);
        assertEquals("at once, although the TV still says where it was", 90000, f.getCurrentPosition());
        tv.jump.run();
        tv.at = 95000;
        assertEquals(95000, f.getCurrentPosition());
        c.pause().stop();
        assertEquals("the TV plays on when the phone is put away", Tv.Screen.PLAYS, tv.state);
        ShadowLooper.idleMainLooper(11, TimeUnit.SECONDS);
        assertEquals(95f, App.get().prefs().getFloat("vpos_" + v.getName(), 0), 0.1f);
        c.start().resume();
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
        assertTrue(f.onTv());
        Tv.now.leave();
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
        assertTrue(tv.left);
        assertFalse(f.onTv());
        assertFalse(f.isPlaying());
        assertEquals("goes on here", 94000, FakeFilm.last.getCurrentPosition(), 1200);
    }

    @Test public void whatTheTvCannotPlayIsConverted() {
        FakeTv tv = new FakeTv();
        Tv.Item i = new Tv.Item();
        i.path = v.getPath(); i.file = Uri.fromFile(v); i.kind = "video/x-matroska"; i.direct = true; i.converted = "http://127.0.0.1:1/api/pocket/hls?id=a"; i.at = 5000;
        Tv.start(App.get(), tv, i);
        Tv t = service();
        assertTrue(tv.address.contains("/video."));
        tv.now(Tv.Screen.FAILED);
        assertEquals(2, tv.loads);
        assertTrue(tv.address.endsWith("/list.m3u8"));
        assertEquals("application/x-mpegURL", tv.kind);
        assertEquals(5000, tv.start);
        String[] said = new String[1];
        Tv.onProblem = s -> said[0] = s;
        tv.now(Tv.Screen.FAILED);
        Tv.onProblem = null;
        assertNotNull(said[0]);
        assertNull(Tv.now);
        assertFalse(t.plays());
    }

    @Test public void seenToTheEndWithoutThePlayer() {
        FakeTv tv = new FakeTv();
        Tv.Item i = new Tv.Item();
        i.path = v.getPath(); i.file = Uri.fromFile(v); i.kind = "video/mp4"; i.direct = true;
        Tv.start(App.get(), tv, i);
        service();
        tv.now(Tv.Screen.PLAYS);
        tv.at = 600000;
        tv.now(Tv.Screen.ENDED);
        assertTrue(App.get().prefs().getBoolean("vdone_" + v.getName(), false));
        assertEquals(0f, App.get().prefs().getFloat("vpos_" + v.getName(), -1), 0.01f);
        assertTrue(tv.left);
    }

    @Test public void knowsWhatToConvert() {
        App.get().prefs().edit().putString("pc_link", "http://127.0.0.1:1/?t=x").putString("vid_" + v.getName(), "abc")
                .putString("vinfo_abc", "{\"v\":\"hevc\",\"a\":\"aac\",\"box\":\"mp4\",\"ffmpeg\":true,\"h\":1080}").commit();
        Tv.Item i = Tv.item(v, -1, "it");
        assertFalse(i.direct);
        assertTrue(i.converted, i.converted.contains("id=abc"));
        App.get().prefs().edit().putString("vinfo_abc", "{\"v\":\"h264\",\"a\":\"aac\",\"box\":\"mp4\",\"ffmpeg\":true,\"h\":1080}").commit();
        assertTrue(Tv.item(v, -1, "it").direct);
        assertFalse("another sound track: a TV would play the first", Tv.item(v, 1, "it").direct);
    }
}
