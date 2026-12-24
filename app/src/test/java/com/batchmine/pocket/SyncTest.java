package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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

/** One sync takes every language you use, and what the PC says about one language stays with that language. */
@RunWith(RobolectricTestRunner.class)
public class SyncTest {
    private App app;
    private FakePc pc;
    private volatile boolean refuse;

    @Before public void setUp() throws Exception {
        app = App.get();
        refuse = false;
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/pocket/push")) return FakePc.text(refuse && body.contains("\"lang\":\"de\"") ? "{\"ok\":false,\"error\":\"disk full\",\"cards\":[]}" : "{\"ok\":true,\"cards\":[],\"levels\":0}");
            if (path.startsWith("/api/pocket/pull?lang=")) {
                String l = path.substring(path.indexOf('=') + 1);
                return FakePc.text("{\"lang\":\"" + l + "\",\"has_list\":true,\"known\":[\"wort_" + l + "\"],\"cards\":{},\"seen\":{},\"mined\":[],\"levels\":{},"
                        + "\"video_pos\":{\"01.mkv\":[50,99],\"id:aaaaaaaaaaaaaaaa\":[70,99]},\"book_pos\":{},"
                        + "\"extra\":{\"ids\":true,\"card_profile\":{\"model\":\"Model " + l + "\"},\"home\":{\"goal\":{\"cards\":10,\"minutes\":30},\"cards_today\":" + (l.equals("de") ? 7 : 3) + "},"
                        + "\"playlists\":[{\"id\":\"p1\",\"name\":\"List " + l + "\",\"videos\":[\"01.mkv\"],\"ids\":[\"aaaaaaaaaaaaaaaa\"]}]}}");
            }
            return null;
        });
        for (File f : app.dir("words").listFiles()) assertTrue(f.delete());
        for (File f : app.videoDir().listFiles()) assertTrue(f.delete());
        app.forgetStores();
        app.prefs().edit().clear().putString("pc_link", pc.link()).putString("lang", "it").putBoolean("auto_update", false).apply();
    }

    @After public void tearDown() throws Exception { pc.close(); }

    private void syncAll() throws Exception {
        long before = app.prefs().getLong("synced_at", 0);
        MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
        for (int i = 0; i < 400; i++) {
            ShadowLooper.idleMainLooper();
            if (app.prefs().getLong("synced_at", 0) != before && !MainActivity.syncing()) break;
            Thread.sleep(20);
        }
        ShadowLooper.idleMainLooper();
        assertFalse(MainActivity.syncing());
        m.finish();
    }

    @Test public void everyLanguageIsSentAndPulled() throws Exception {
        app.store("de").markKnown(java.util.Collections.singleton("haus"));
        syncAll();
        assertEquals(0, app.store("de").unsentCount());
        assertTrue(app.store("de").isKnown("wort_de"));
        assertTrue(app.store("it").isKnown("wort_it"));
        assertFalse(app.store("it").isKnown("wort_de"));
        assertEquals("Model de", Json.str(Json.obj(Json.parse(app.prefs().getString("card_profile_de", "{}"))).get("model"), ""));
        assertEquals("Model it", Json.str(Json.obj(Json.parse(app.prefs().getString("card_profile_it", "{}"))).get("model"), ""));
        assertEquals(3, app.prefs().getInt("pc_cards_today_it", 0));
        assertEquals(7, app.prefs().getInt("pc_cards_today_de", 0));
    }

    /** The PC could not store the words: they stay here, and the open language is synced all the same. */
    @Test public void whatThePcDidNotTakeStays() throws Exception {
        refuse = true;
        app.store("de").markKnown(java.util.Collections.singleton("haus"));
        syncAll();
        assertEquals(1, app.store("de").unsentCount());
        assertTrue(app.store("it").isKnown("wort_it"));
    }

    @Test public void aPlaceGoesToTheRightOfTwoVideosWithOneName() throws Exception {
        File d = Vids.place("01.mkv", "aaaaaaaaaaaaaaaa", 3, "Dark", false), r = Vids.place("01.mkv", "", 4, "Roma", false);
        Files.write(d.toPath(), new byte[3]);
        Files.write(r.toPath(), new byte[4]);
        app.prefs().edit().putString("vlang_" + d.getName(), "it").putString("vlang_" + r.getName(), "it").putLong("vpost_" + r.getName(), 5).putFloat("vpos_" + r.getName(), 9).apply();
        syncAll();
        assertEquals(70, app.prefs().getFloat("vpos_" + d.getName(), 0), 0);
        assertEquals(9, app.prefs().getFloat("vpos_" + r.getName(), 0), 0);           // the PC's "01.mkv" could be either: left alone
        String push = "";
        for (String x : pc.asked) if (x.startsWith("/api/pocket/push")) push = x;
        assertFalse(push, Json.obj(Json.obj(Json.parse(push.substring(push.indexOf('{')))).get("video_pos")).containsKey("01.mkv"));
        Lists.PL l = null;
        for (Lists.PL p : Lists.all()) if (p.name.startsWith("List it")) l = p;
        assertEquals(java.util.Collections.singletonList(d.getName()), l.items);
    }
}
