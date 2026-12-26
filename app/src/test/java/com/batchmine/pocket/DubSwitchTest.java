package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** From the Italian dub to the German one, at the same line. */
@RunWith(RobolectricTestRunner.class)
public class DubSwitchTest {
    private static final String IT = "/v/Fata ITA/Fata S01E02.mkv", DE = "/v/Fee GER/Fee S01E02.mkv";
    private App app;
    private FakePc pc;

    @Before public void setUp() throws Exception {
        app = App.get();
        PcVideos.RAW.clear(); PcVideos.ASKED.clear();
        for (String l : new String[]{"it", "de"}) { PcMore.keep("series_" + l, new java.util.LinkedHashMap<>()); PcMore.keep("vknown_" + l, new java.util.LinkedHashMap<>()); }
        FakeFilm.use();
        String srt = "1\n00:00:10,000 --> 00:00:12,000\nBuongiorno.\n\n2\n00:01:40,000 --> 00:01:43,000\nAndiamo!\n";
        pc = new FakePc((p, b) -> {
            if (p.startsWith("/api/series?lang=it")) return FakePc.text("{\"series\":[{\"dir\":\"/v/Fata ITA\"}]}");
            if (p.startsWith("/api/pocket/videos?lang=it")) return FakePc.text("{\"videos\":[{\"id\":\"" + WatchLib.idOf(IT) + "\",\"name\":\"Fata S01E02.mkv\",\"subs\":[]}]}");
            if (p.startsWith("/api/pocket/videos?lang=de")) return FakePc.text("{\"videos\":[{\"id\":\"" + WatchLib.idOf(DE) + "\",\"name\":\"Fee S01E02.mkv\",\"size\":9,\"subs\":[]}]}");
            if (p.startsWith("/api/dub/info?path=" + IT)) return FakePc.text("{\"versions\":[{\"lang\":\"it\",\"path\":\"" + IT + "\",\"same\":true},{\"lang\":\"de\",\"path\":\"" + DE + "\",\"same\":false,\"title\":\"Fee\"}]}");
            if (p.startsWith("/api/dub/map?a=" + IT)) return FakePc.text("{\"scale\":1.04,\"offset\":3.0}");
            if (p.startsWith("/api/dub/cues?path=" + DE)) return FakePc.text("{\"sub\":\"track:0\",\"cues\":[[106,109,\"Gehen wir!\"]]}");
            return null;
        });
        app.prefs().edit().clear().putString("lang", "it").putString("pc_link", pc.link()).putBoolean("headphone_mode", false).putString("warmup", "off").commit();
        Files.write(new File(app.videoDir(), "Fata S01E02.it.srt").toPath(), srt.getBytes(StandardCharsets.UTF_8));
    }

    @After public void tearDown() throws Exception {
        pc.close(); FakeFilm.back(); PcVideos.RAW.clear(); PcVideos.ASKED.clear();
        for (File f : app.videoDir().listFiles()) assertTrue(f.delete());
        app.prefs().edit().clear().commit();
    }

    private static void until(String what, BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 500 && !ok.getAsBoolean(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue(what, ok.getAsBoolean());
    }

    private static View called(View v, String start) {
        if (v.getContentDescription() != null && v.getContentDescription().toString().startsWith(start)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View x = called(((ViewGroup) v).getChildAt(i), start); if (x != null) return x; }
        return null;
    }

    @Test public void theOtherDubAtTheSameLine() throws Exception {
        File l = new File(app.videoDir(), "Fata S01E02.mkv.vlink");
        Files.write(l.toPath(), ("pcfile:" + WatchLib.idOf(IT) + "\nFata S01E02.mkv").getBytes(StandardCharsets.UTF_8));
        Player a = Robolectric.buildActivity(Player.class, new Intent(app, Player.class).putExtra("path", l.getPath())).create().start().resume().get();
        ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
        DubSwitch.show(a, l, "it", Collections.emptyList(), 100);
        View[] row = new View[1];
        until("the German dub is offered", () -> (row[0] = called(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "Watch it in German")) != null);
        row[0].performClick();
        until("it opens", () -> a.isFinishing());
        Intent i = null;
        for (Intent x; (x = Shadows.shadowOf(a).getNextStartedActivity()) != null; ) i = x;
        assertNotNull(i);
        assertEquals("the time of the other dub", 107, i.getDoubleExtra("at", 0), 0.01);
        assertTrue(i.getStringExtra("path"), i.getStringExtra("path").contains("Fee S01E02"));
        assertEquals("de", app.lang());
        File f = new File(i.getStringExtra("path"));
        assertEquals("its lines were inside the file", 1, Player.subsOf(f).size());
        assertTrue(new String(Files.readAllBytes(Player.subsOf(f).get(0).toPath()), StandardCharsets.UTF_8).contains("Gehen wir!"));
    }
}
