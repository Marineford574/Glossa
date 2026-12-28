package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.View;

import com.batchmine.pocket.core.Json;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** What next on the phone (28 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class NextWordsTest {
    private static final String STEP = "{\"key\":\"s\",\"kind\":\"series\",\"name\":\"Dark\",\"path\":\"/v/Dark/Dark S01E04.mkv\",\"first\":\"Episode 4\",\"n\":3,\"known\":94,\"before\":80,\"after\":85.5,\"useful\":2,\"words\":[[\"Höhle\",3,2]]}",
            BOOK = "{\"key\":\"doc:b\",\"kind\":\"book\",\"name\":\"Momo\",\"doc\":\"b\",\"begun\":true,\"first\":\"chapter 3\",\"known\":95,\"useful\":1,\"words\":[]}",
            LIST = "{\"rows\":[" + STEP + "," + BOOK + "],\"again\":[{\"key\":\"x\",\"kind\":\"film\",\"name\":\"Das Boot\",\"path\":\"/v/b.mkv\",\"first\":\"Das Boot\",\"known\":96,\"back\":7,\"seen\":true,\"words\":[]}],\"fading\":9,"
                    + "\"goals\":[{\"key\":\"g\",\"kind\":\"book\",\"name\":\"Faust\",\"known\":80}],\"goal\":\"g\",\"hidden\":0,\"route\":{\"name\":\"Faust\",\"kind\":\"book\",\"start\":80,\"end\":85.5,\"ready\":95,\"learn\":12,\"steps\":[" + STEP + "]}}";
    private final App app = App.get();
    private GuideDemo demo;
    private FakePc pc;
    private final List<String> posts = Collections.synchronizedList(new ArrayList<>());
    private volatile int asks;

    @Before public void setUp() throws Exception {
        NextWords.forgetForTest();
        NextWords.again = 10;
        demo = new GuideDemo();
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/nextup/words")) return FakePc.text("{\"key\":\"g\",\"name\":\"Faust\",\"known\":80,\"after\":84,\"words\":[{\"word\":\"Pudel\",\"n\":9,\"ex\":\"Das war des Pudels Kern.\"}]}");
            if (path.startsWith("/api/nextup?")) return FakePc.text(++asks < 3 ? "{\"pending\":true,\"note\":\"Counting the words of your videos\"}" : LIST);
            if (path.equals("/api/nextup")) { posts.add(body); return FakePc.text("{}"); }
            return null;
        });
    }

    @After public void tearDown() throws Exception { NextWords.again = 3000; NextWords.forgetForTest(); pc.close(); demo.close(); }

    private static View top() { return ShadowDialog.getLatestDialog().getWindow().getDecorView(); }

    private static void until(java.util.concurrent.Callable<Boolean> ok) throws Exception {
        for (int i = 0; i < 400 && !ok.call(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.MILLISECONDS); }
        assertTrue(GuideWalk.texts(top()), ok.call());
    }

    @Test public void countedShownKeptAndTheGoalSet() throws Exception {
        MainActivity a = demo.start();
        NextWords.forgetForTest();
        PcMore.keep("nextup_" + app.lang(), new java.util.LinkedHashMap<>());
        app.prefs().edit().putString("pc_link", pc.link()).commit();
        NextWords.page(a);
        until(() -> GuideWalk.texts(top()).contains("Momo"));
        assertTrue("it waited while the PC counted", asks >= 3);
        String s = GuideWalk.texts(top());
        for (String x : new String[]{"You know 80% of the words of Faust", "Step 1 · Episode 4 and the 2 after it", "from 80% to 85.5% of Faust", "go on reading, chapter 3", "Meet them again", "Das Boot", "once more"}) assertTrue(x + " in " + s, s.contains(x));
        SwipeTest.find(top(), "Key words").performClick();
        until(() -> GuideWalk.texts(top()).contains("Pudel"));
        SwipeTest.find(top(), "Save all these words for cards, each with its sentence").performClick();
        until(() -> { for (Map<String, Object> w : app.store(app.lang()).saved()) if ("Pudel".equals(w.get("word"))) return "Das war des Pudels Kern.".equals(w.get("sentence")); return false; });
        app.store(app.lang()).unsave("Pudel");
        ShadowDialog.getLatestDialog().dismiss();

        pc.close();                                                          // the PC off: the list stays
        NextWords.forgetForTest();
        NextWords.page(a);
        until(() -> GuideWalk.texts(top()).contains("The list of the last time."));
        assertTrue(GuideWalk.texts(top()).contains("Momo"));
    }

    @Test public void threeForHome() {
        List<Map<String, Object>> xs = NextWords.three(Json.obj(Json.parse(LIST)));
        assertEquals(3, xs.size());
        assertEquals("Next step to Faust", xs.get(0).get("why"));
        assertEquals("not the same title twice", "Momo", xs.get(1).get("name"));
        assertEquals("Brings back 7 words you are about to forget", xs.get(2).get("why"));
        assertNotNull(NextWords.where(xs.get(2)));
        assertEquals("", NextWords.where(xs.get(2)));
    }
}
