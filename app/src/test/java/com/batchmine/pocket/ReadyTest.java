package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLooper;

import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** "Your transcript is ready": what the PC finished while Glossa was not on the screen. */
@RunWith(RobolectricTestRunner.class)
public class ReadyTest {
    private App app;
    private FakePc pc;
    private volatile String subs = "[]";

    @Before public void setUp() throws Exception {
        app = App.get();
        PcVideos.RAW.clear(); PcVideos.ASKED.clear(); PcPods.forgetForTest();
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/pocket/videos")) return FakePc.text("{\"videos\":[{\"id\":\"a\",\"name\":\"Dark.S01E02.mkv\",\"show\":\"Dark\",\"size\":5,\"subs\":" + subs + "},{\"id\":\"b\",\"name\":\"Dark.S01E03.mkv\",\"show\":\"Dark\",\"size\":5,\"subs\":[]}]}");
            if (path.startsWith("/api/pocket/podcasts")) return FakePc.text("{\"shows\":[{\"show\":\"s1\",\"title\":\"Slow talk\",\"episodes\":[{\"ep\":\"e1\",\"title\":\"Talk 1\",\"date\":1,\"subs\":" + subs + "}]}]}");
            return null;
        });
        app.prefs().edit().putString("pc_link", pc.link()).putString("lang", "de").commit();
    }

    @After public void tearDown() throws Exception { pc.close(); PcVideos.RAW.clear(); PcVideos.ASKED.clear(); PcPods.forgetForTest(); }

    private static void until(String what, BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 500 && !ok.getAsBoolean(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue(what, ok.getAsBoolean());
    }

    private Notification note(int slot) { return Shadows.shadowOf((NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE)).getNotification(730 + slot); }

    private void ask() throws Exception {
        boolean[] through = {false};
        Ready.ask(Arrays.asList("de"), 0, () -> through[0] = true);
        until("both lists were asked for", () -> through[0]);
    }

    private static String text(Notification n) { return n.extras.getCharSequence(Notification.EXTRA_TITLE) + ": " + n.extras.getCharSequence(Notification.EXTRA_TEXT); }

    @Test public void aTranscriptThatCameMeanwhile() throws Exception {
        ask();
        assertNull("the first list is not news", note(1));
        assertTrue(Ready.waiting());
        subs = "[{\"id\":\"x\",\"name\":\"x.srt\"}]";
        ask();
        assertEquals("Your transcript is ready: Dark S1 · Ep 2", text(note(1)));
        assertEquals("Your transcript is ready: Talk 1", text(note(2)));
        // the tap opens the series
        Intent i = Shadows.shadowOf(note(1).contentIntent).getSavedIntent();
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class, i).setup();
        ShadowLooper.idleMainLooper();
        assertTrue(app.front());
        java.util.ArrayList<android.view.View> found = new java.util.ArrayList<>();
        c.get().findViewById(android.R.id.content).findViewsWithText(found, "Dark", android.view.View.FIND_VIEWS_WITH_TEXT);
        assertFalse("the page of the series", found.isEmpty());
        c.pause().stop().destroy();
        assertFalse(app.front());
    }

    @Test public void nothingIsSaidOnTheScreenOrWhenSwitchedOff() throws Exception {
        ask();
        app.prefs().edit().putBoolean("ready_on", false).commit();
        subs = "[{\"id\":\"x\",\"name\":\"x.srt\"}]";
        ask();
        assertNull(note(1));
        assertNull(note(2));
    }

    @Test public void aJobOnThePcIsThrough() throws Exception {
        Jobs.add(app, new Jobs.Job("w:Dark.mkv", "Subtitles: Dark", Jobs.WAIT, j -> { }));
        int slot = 10 + Math.floorMod("w:Dark.mkv".hashCode(), 80);
        until("it is said", () -> note(slot) != null);
        assertEquals("Your subtitles are ready: Dark", text(note(slot)));
        Jobs.cancel("w:Dark.mkv");
    }
}
