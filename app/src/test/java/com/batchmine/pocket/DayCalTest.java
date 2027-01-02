package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/** The calendar: the days of the PC and of the phone together, and what a day held. */
@RunWith(RobolectricTestRunner.class)
public class DayCalTest {
    private App app;
    private final String today = Stopwatch.day(System.currentTimeMillis());

    @Before public void setUp() { app = App.get(); DayCal.forgetForTest(); app.prefs().edit().putString("lang", "de").commit(); PcMore.keep("actcal_de", new java.util.LinkedHashMap<>()); }

    @After public void tearDown() { DayCal.forgetForTest(); PcMore.keep("actcal_de", new java.util.LinkedHashMap<>()); }

    private static List<String> texts(View v) {
        List<String> l = new ArrayList<>();
        if (v instanceof TextView) l.add(((TextView) v).getText().toString());
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(texts(((ViewGroup) v).getChildAt(i)));
        return l;
    }

    private static View called(View v, String start) {
        if (v.getContentDescription() != null && v.getContentDescription().toString().startsWith(start)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View x = called(((ViewGroup) v).getChildAt(i), start); if (x != null) return x; }
        return null;
    }

    /** The PC gets the time of a day per language too: a book counts for its own, the rest for the one the app is set to. */
    @Test public void timePerLanguage() {
        app.prefs().edit().putString("lang", "de").putInt("swl_2026-01-05_de_watch", 9).commit();
        Stopwatch.start("read", "b:x", "la", () -> true);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(5, java.util.concurrent.TimeUnit.SECONDS);
        Stopwatch.start("watch", "v:a.mkv", "", () -> true);
        org.robolectric.shadows.ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS);
        Stopwatch.stop();
        Stopwatch.tidy();
        assertFalse("old days go", app.prefs().contains("swl_2026-01-05_de_watch"));
        java.util.Map<String, Object> d = com.batchmine.pocket.core.Json.obj(Stopwatch.forSync(3).get(today));
        assertEquals(5.0, (Double) com.batchmine.pocket.core.Json.obj(com.batchmine.pocket.core.Json.obj(d.get("langs")).get("la")).get("read"), 0);
        assertEquals(3.0, (Double) com.batchmine.pocket.core.Json.obj(com.batchmine.pocket.core.Json.obj(d.get("langs")).get("de")).get("watch"), 0);
    }

    @Test public void oldDaysAreKept() {
        app.prefs().edit().putInt("sw_2026-01-05_watch", 1200).putInt("swd_2026-01-05_v:Dark.S01E01.mkv", 1100).putInt("sw_" + today + "_read", 600).commit();
        Stopwatch.tidy();
        assertFalse(app.prefs().contains("sw_2026-01-05_watch"));
        assertFalse(app.prefs().contains("swd_2026-01-05_v:Dark.S01E01.mkv"));
        assertEquals(600, app.prefs().getInt("sw_" + today + "_read", 0));
        DayCal.forgetForTest();                                              // as after a new start
        DayCal.Day d = DayCal.days("de").get("2026-01-05");
        assertEquals(1200, d.watch);
        assertEquals(1100, (int) d.items.get("v:Dark.S01E01.mkv"));
    }

    /** The PC's number has the phone's in it once it was sent: the larger one counts, they are not added. */
    @Test public void thePcAndThePhoneTogether() {
        app.prefs().edit().putInt("sw_" + today + "_watch", 1800).putInt("cards_" + today, 2).commit();
        PcMore.keep("actcal_de", Json.obj(Json.parse("{\"days\":{\"" + today + "\":{\"watch\":2400,\"read\":60,\"listen\":300,\"cards\":3},\"2026-03-01\":{\"read\":900}}}")));
        DayCal.Day d = DayCal.days("de").get(today);
        assertEquals(2400, d.watch);
        assertEquals(300, d.listen);
        assertEquals(5, d.cards);
        assertEquals(900, DayCal.days("de").get("2026-03-01").read);
        assertEquals("45m", DayCal.brief(2700));
        assertEquals("1:20h", DayCal.brief(4800));
    }

    @Test public void theDayYouTap() {
        app.prefs().edit().putInt("sw_" + today + "_watch", 1800).putInt("swd_" + today + "_v:Dark.S01E02.mkv", 1500).commit();
        PcMore.keep("actcal_de", Json.obj(Json.parse("{\"days\":{\"" + today.substring(0, 5) + (today.endsWith("01-02") ? "01-01" : "01-02") + "\":{\"read\":900}}}")));
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        DayCal.open(a, null);
        ShadowLooper.idleMainLooper();
        View v = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        assertTrue(texts(v).toString(), texts(v).contains("Dark") && texts(v).contains("25 min") && texts(v).contains("30 min watched"));
        if (!today.substring(5, 7).equals("01")) {
            called(v, "The month before").performClick();
            for (int k = 0; k < 12 && called(v, "Saturday, 2 January") == null && called(v, "Friday, 2 January") == null && !texts(v).contains("January " + today.substring(0, 4)); k++) called(v, "The month before").performClick();
            assertTrue(texts(v).contains("January " + today.substring(0, 4)));
            assertFalse("nothing before it", called(v, "The month before").isEnabled());
        }
        app.prefs().edit().clear().commit();
    }
}
