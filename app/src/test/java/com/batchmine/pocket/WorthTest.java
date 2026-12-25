package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ListView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.WordStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;

import java.io.File;
import java.util.Collections;

/** Worth mining: the PC's list on the phone (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class WorthTest {
    private static final String LIST = "{\"rows\":[{\"w\":\"gatto\",\"rank\":340,\"n\":12,\"sources\":7,\"score\":0.9},{\"w\":\"noto\",\"rank\":100,\"n\":3,\"sources\":1},{\"w\":\"scoglio\",\"rank\":8200,\"n\":1,\"sources\":1}],\"index\":true}";
    private final App app = App.get();
    private FakePc pc;
    private int reach;
    private WordStore ws;

    @Before public void setUp() throws Exception {
        reach = PcBar.reach;
        PcBar.reach = PcBar.HERE;
        pc = new FakePc((path, body) -> path.startsWith("/api/missing?lang=vec") ? FakePc.text(LIST) : path.startsWith("/api/pocket/search") ? FakePc.text("{\"results\":[]}") : null);
        app.prefs().edit().clear().putString("lang", "vec").putString("pc_link", pc.link()).commit();
        ws = app.store("vec");
        ws.markKnown(Collections.singleton("noto"));
    }

    @After public void tearDown() throws Exception {
        PcBar.reach = reach;
        pc.close();
        ws.markUnknown(new java.util.HashSet<>(java.util.Arrays.asList("noto", "gatto", "scoglio")));
        ws.unsave("scoglio");
        assertTrue(new File(app.dir("pclists"), "worth_vec.json").delete());
    }

    private static ListView list(View v) {
        if (v instanceof ListView) return (ListView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { ListView l = list(((ViewGroup) v).getChildAt(i)); if (l != null) return l; }
        return null;
    }

    private static CheckBox tick(ListView l, int i) { return (CheckBox) ((ViewGroup) l.getAdapter().getView(i, null, l)).getChildAt(0); }

    @Test public void theBestFirstWithTheReason() throws Exception {
        java.util.List<Worth.Row> rs = Worth.rows(Json.obj(Json.parse(LIST)), ws);
        assertEquals("what you know is left out", 2, rs.size());
        assertEquals("12 sentences in 7 of your videos and books · one of the 1,500 most common words (#340)", rs.get(0).why());
        assertEquals("1 sentence in your videos and books · number 8,200 in the language", rs.get(1).why());
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        Worth.open(a, () -> { });
        View top = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        ListView l = list(top);
        SwipeTest.until(() -> l.getAdapter().getCount() == 2);
        assertNotNull(SwipeTest.find(top, "Worth mining: "));

        tick(l, 1).setChecked(true);
        SwipeTest.find(top, "Save for cards (1)").performClick();
        SwipeTest.until(() -> l.getAdapter().getCount() == 1);
        assertEquals("scoglio", ws.saved().get(0).get("word"));
        tick(l, 0).setChecked(true);
        SwipeTest.find(top, "I know these (1)").performClick();
        assertTrue(ws.isKnown("gatto"));
        assertNotNull(SwipeTest.find(top, "None: you have every common word"));
        SwipeTest.find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "Undo").performClick();
        assertEquals(1, l.getAdapter().getCount());
    }

    @Test public void theLastListWithoutThePc() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        Worth.open(a, () -> { });
        ListView one = list(ShadowDialog.getLatestDialog().getWindow().getDecorView());
        SwipeTest.until(() -> one.getAdapter().getCount() == 2 && new File(app.dir("pclists"), "worth_vec.json").isFile());
        app.prefs().edit().remove("pc_link").commit();
        Worth.open(a, () -> { });
        View top = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        SwipeTest.until(() -> SwipeTest.find(top, "The list of the last time.") != null);
        assertEquals(2, list(top).getAdapter().getCount());
        assertNull(SwipeTest.find(top, "Asking the PC"));
    }
}
