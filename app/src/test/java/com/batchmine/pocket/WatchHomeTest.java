package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Series and films on the first page of Watch, in the three looks of Settings (28 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w390dp-h820dp-port-xhdpi")
public class WatchHomeTest {
    private GuideDemo demo;

    private static String videos(String sid, String name, int n) {
        StringBuilder s = new StringBuilder();
        for (int i = 1; i <= n; i++) s.append(",{\"id\":\"").append(sid).append(i).append("\",\"sid\":\"").append(sid).append("\",\"show\":\"").append(name).append("\",\"name\":\"").append(name).append(n == 1 ? "" : " S01E0" + i).append(".mkv\",\"size\":5,\"subs\":[]}");
        return s.toString();
    }

    @Before public void start() throws Exception {
        GuideDemo.more = videos("fr", "Frieren", 4) + videos("lo", "Lola rennt", 1);
        demo = new GuideDemo();
        App.get().prefs().edit().putLong("vpost_Urlaub.mp4", 5000).putFloat("vpos_Urlaub.mp4", 60).putFloat("vdur_Urlaub.mp4", 600).commit();     // left in the middle, only on the phone
    }
    @After public void end() throws Exception { GuideDemo.more = ""; demo.close(); }

    private View page() { return demo.main.getWindow().getDecorView(); }

    private static View with(View v, String says) {
        if (says.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()) || v instanceof TextView && says.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View x = with(((ViewGroup) v).getChildAt(i), says); if (x != null) return x; }
        return null;
    }

    private void watch() throws Exception {
        demo.start();
        with(page(), "Watch").performClick();
        for (int i = 0; i < 40 && with(page(), "Not begun yet") == null; i++) demo.settle(200);
    }

    @Test public void whatYouAreInComesFirst() throws Exception {
        assertEquals("the list unless you choose another", 0, WatchHome.look());
        watch();
        assertNotNull(with(page(), "Go on"));
        assertNotNull(with(page(), "Dark, S1 · Ep 2 · 6:40 left, 1 of 5 watched"));
        assertNotNull(with(page(), "Play Dark"));
        assertNotNull("a video of the phone too", with(page(), "Play Urlaub"));
        assertNull("one not begun has no button in the row of covers", with(page(), "Play Frieren"));
        assertNotNull(with(page(), "Frieren, 4 episodes"));
        assertNotNull("films stand by themselves", with(page(), "Films"));
        assertNotNull(with(page(), "Lola rennt, film"));
        with(page(), "All 2").performClick();                                          // the films: Der Film, Lola rennt
        assertEquals("watch/library", demo.main.pageKey());
        assertNotNull(with(page(), "Lola rennt, film"));
        assertNull("only films", with(page(), "Frieren, 4 episodes"));
    }

    @Test public void theOtherLooks() throws Exception {
        for (int look = 1; look < WatchHome.KEYS.length; look++) {
            App.get().prefs().edit().putString("watch_home", WatchHome.KEYS[look]).commit();
            if (demo.main == null) watch(); else { demo.main.changed(); demo.settle(300); }
            String at = WatchHome.NAMES[look];
            assertNotNull(at, with(page(), "Go on"));
            assertNotNull(at, with(page(), "Play Dark"));
            assertEquals(at, look == 1, with(page(), "Play Frieren") != null);
            assertNotNull(at, with(page(), "Films"));
        }
        assertTrue(with(page(), "Dark, S1 · Ep 2 · 6:40 left, 1 of 5 watched").performClick());
        demo.settle(300);
        assertEquals("watch/series", demo.main.pageKey());
    }
}
