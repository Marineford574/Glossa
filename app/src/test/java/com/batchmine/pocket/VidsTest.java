package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import com.batchmine.pocket.core.Json;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.file.Files;
import java.util.Map;

/** Two videos called "01.mkv" are two videos: each has its own place, marks and subtitles; copies do not wait for each other. */
@RunWith(RobolectricTestRunner.class)
public class VidsTest {
    private static final String DARK = "aaaaaaaaaaaaaaaa", ROMA = "bbbbbbbbbbbbbbbb";
    private App app;
    private FakePc pc;
    private volatile boolean slow;

    @Before public void setUp() throws Exception {
        app = App.get();
        slow = false;
        PcVideos.ASKED.clear();                                                // as in an app just started: the list another test got says nothing here
        pc = new FakePc((path, body) -> {
            if (path.equals("/api/pocket/file?id=" + DARK)) return FakePc.text("the picture of Dark");
            if (path.equals("/api/pocket/file?id=" + ROMA)) return FakePc.text("Roma");
            if (path.equals("/api/pocket/file?id=sub1")) return FakePc.text("1\n00:00:01,000 --> 00:00:02,000\nHallo\n");
            if (path.equals("/api/pocket/file?id=sub2")) return FakePc.text("1\n00:00:01,000 --> 00:00:02,000\nCiao\n");
            if (path.startsWith("/api/pocket/download")) return FakePc.text(slow ? "{\"state\":\"working\"}" : "{\"state\":\"error\",\"error\":\"no such page\"}");
            return null;
        });
        app.prefs().edit().clear().putString("pc_link", pc.link()).putString("lang", "it").apply();
        for (File f : app.videoDir().listFiles()) assertTrue(f.delete());
        for (Jobs.Job j : Jobs.all()) Jobs.cancel(j.id);
    }

    @After public void tearDown() throws Exception { for (Jobs.Job j : Jobs.all()) Jobs.cancel(j.id); pc.close(); }

    private static Map<String, Object> video(String id, String series, String sub, int size) {
        return Json.obj(Json.parse("{\"id\":\"" + id + "\",\"name\":\"01.mkv\",\"series\":\"" + series + "\",\"size\":" + size + ",\"subs\":[{\"id\":\"" + sub + "\",\"name\":\"01.it.srt\"}]}"));
    }

    private static void done(String id) throws Exception {
        for (int i = 0; i < 300; i++) {
            ShadowLooper.idleMainLooper();
            Jobs.Job j = Jobs.get(id);
            if (j != null && !j.active()) { assertEquals(j.error, "done", j.state); return; }
            Thread.sleep(20);
        }
        throw new AssertionError(id + " did not finish");
    }

    /** One came from the PC, the other was added on the phone: the PC's is the one with its id, however the phone lists them. */
    @Test public void theOneWithTheIdBeforeTheOneWithTheName() throws Exception {
        File d = Vids.place("01.mkv", DARK, 19, "Dark", false), r = Vids.place("01.mkv", "", 4, "Roma", false);
        Files.write(d.toPath(), new byte[19]);
        Files.write(r.toPath(), new byte[4]);
        assertEquals("[01 (Roma).mkv, 01.mkv]", java.util.Arrays.asList(java.util.Arrays.stream(Vids.all()).map(File::getName).toArray()).toString());
        assertEquals(d, Vids.local(video(DARK, "Dark", "sub1", 19), null));
        assertEquals(d, Vids.find(Vids.all(), "01.mkv", DARK));
        assertEquals("either could be meant", null, Vids.find(Vids.all(), "01.mkv", ""));
        assertEquals(r, Vids.find(new File[]{r}, "01.mkv", ""));
    }

    @Test public void twoCopiesWithTheSameName() throws Exception {
        android.app.Activity a = Robolectric.buildActivity(android.app.Activity.class).setup().get();
        Map<String, Object> dark = video(DARK, "Dark", "sub1", 19), roma = video(ROMA, "Roma", "sub2", 4);
        Stream.copyQuietly(a, java.util.Arrays.asList(dark, roma));
        done(Stream.jobId(dark));
        done(Stream.jobId(roma));
        File d = Vids.local(dark, null), r = Vids.local(roma, null);
        assertNotEquals(d, r);
        assertEquals("the picture of Dark", new String(Files.readAllBytes(d.toPath())));
        assertEquals("Roma", new String(Files.readAllBytes(r.toPath())));
        assertEquals("01.mkv", Player.videoName(d));
        assertEquals("01.mkv", Player.videoName(r));
        assertEquals("Dark", Player.epOf(d).show);
        assertEquals("Roma", Player.epOf(r).show);
        assertEquals(1, Player.epOf(r).episode);
        assertEquals("Hallo", Player.cuesOf(d, "it").get(0).text);
        assertEquals("Ciao", Player.cuesOf(r, "it").get(0).text);
        assertEquals(1, Player.subsOf(d).size());
        assertEquals(1, Player.subsOf(r).size());
    }

    @Test public void aStreamedOneAndItsCopyShareTheirPlace() throws Exception {
        android.app.Activity a = Robolectric.buildActivity(android.app.Activity.class).setup().get();
        Map<String, Object> dark = video(DARK, "Dark", "sub1", 19), roma = video(ROMA, "Roma", "sub2", 4);
        File d = Stream.link(dark, -1, null, null), r = Stream.link(roma, -1, null, null);
        assertNotEquals(d, r);
        assertEquals(d, Stream.link(dark, -1, null, null));                    // opened again: the same
        app.prefs().edit().putFloat("vpos_" + r.getName(), 321).putLong("vpost_" + r.getName(), 5).apply();
        Stream.copyQuietly(a, java.util.Collections.singletonList(roma));
        done(Stream.jobId(roma));
        File c = Vids.local(roma, null);
        assertFalse(Vids.isLink(c));
        assertFalse(r.isFile());
        assertEquals(321, app.prefs().getFloat("vpos_" + c.getName(), 0), 0);
        assertEquals(0, app.prefs().getFloat("vpos_" + d.getName(), 0), 0);
        assertEquals("Ciao", Player.cuesOf(c, "it").get(0).text);
    }

    @Test public void aNameLeftBehindIsNotTakenByAnotherVideo() {
        File d = Vids.place("01.mkv", DARK, 19, "Dark", false);
        app.prefs().edit().putFloat("vpos_" + d.getName(), 100).apply();       // watched, then taken off the phone
        assertEquals("01 (Roma).mkv", Vids.place("01.mkv", ROMA, 4, "Roma", false).getName());
        assertEquals("01.mkv", Vids.place("01.mkv", DARK, 19, "Dark", false).getName());
        assertEquals("02.vlink", Vids.place("02.mkv", "", 7, "", true).getName());
    }

    /** The PC works on a video from the web for minutes; a copy started after it does not wait. */
    @Test public void aWaitForThePcHoldsNoCopyUp() throws Exception {
        slow = true;
        android.app.Activity a = Robolectric.buildActivity(android.app.Activity.class).setup().get();
        for (int i = 0; i < 4; i++) PcWork.download(a, "https://example.org/" + i, "it");
        Map<String, Object> dark = video(DARK, "Dark", "sub1", 19);
        Stream.copyQuietly(a, java.util.Collections.singletonList(dark));
        done(Stream.jobId(dark));
        assertEquals("running", Jobs.get("l:https://example.org/0").state);
        assertEquals("running", Jobs.get("l:https://example.org/3").state);
        Jobs.cancel("l:https://example.org/0");
        assertEquals(3, Jobs.active());
    }

    /** A job is written down; the app closes; opened again, it goes on. */
    @Test public void anUnfinishedCopyGoesOnAfterTheAppWasClosed() throws Exception {
        android.app.Activity a = Robolectric.buildActivity(android.app.Activity.class).setup().get();
        Extras.register();
        File kept = new File(app.getFilesDir(), "jobs.json");
        Files.write(kept.toPath(), ("[{\"kind\":\"video\",\"tries\":0,\"args\":{\"lang\":\"de\",\"v\":" + Json.write(video(DARK, "Dark", "sub1", 19)) + "}}]").getBytes());
        Jobs.forgetForTest();
        Jobs.restore(a);                                                       // (the test phone is on mobile data at first: not without being asked)
        assertEquals("failed", Jobs.get("v:" + DARK).state);
        assertEquals(0, pc.asked.size());
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        org.robolectric.Shadows.shadowOf(cm).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED,
                android.net.ConnectivityManager.TYPE_WIFI, 0, true, android.net.NetworkInfo.State.CONNECTED));
        Files.write(kept.toPath(), new String(Files.readAllBytes(kept.toPath())).replaceAll(",\"error\":\"[^\"]*\"", "").getBytes());
        Jobs.forgetForTest();
        Jobs.restore(a);
        done("v:" + DARK);
        File d = Vids.local(video(DARK, "Dark", "sub1", 19), null);
        assertEquals("de", app.prefs().getString("vlang_" + d.getName(), ""));
        assertFalse("nothing is left to do", kept.isFile());
    }
}
