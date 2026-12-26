package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** The Listen tab, and the names over a page (27 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h740dp-port-xhdpi")
public class ListenPageTest {
    private GuideDemo demo;

    @Before public void start() throws Exception { demo = new GuideDemo(); PodPage.reset(); }
    @After public void end() throws Exception { demo.close(); PodPage.reset(); }

    private static View with(View v, String says) {
        if (says.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()) || v instanceof TextView && says.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View x = with(((ViewGroup) v).getChildAt(i), says); if (x != null) return x; }
        return null;
    }

    private View page() { return demo.main.getWindow().getDecorView(); }

    @Test public void podcastsHaveTheirOwnTab() throws Exception {
        demo.start();
        with(page(), "Listen").performClick();
        for (int i = 0; i < 50 && with(page(), "Continue listening") == null; i++) demo.settle(200);
        assertNotNull(with(page(), "Continue listening"));
        assertNotNull(with(page(), "New episodes"));
        assertEquals("listen", demo.main.pageKey());
        with(page(), "Episodes").performClick();
        assertEquals("listen/episodes", demo.main.pageKey());
        assertNotNull("the one not heard", with(page(), "Das Brot"));
        with(page(), "Podcasts").performClick();
        with(page(), "Slow German, 1 not heard").performClick();
        assertEquals("listen/podcast", demo.main.pageKey());
        demo.main.onBackPressed();
        assertEquals("listen", demo.main.pageKey());
        with(page(), "Watch").performClick();
        assertEquals("nothing of it at the foot of Watch", null, with(page(), "Yours, and the condensed audio of your series"));
    }

    @Test public void episodesInEveryOrder() {
        List<PcPods.Ep> l = new ArrayList<>();
        PcPods.Show s = new PcPods.Show(Json.obj(Json.parse("{\"show\":\"x\",\"title\":\"X\"}")));
        for (String e : new String[]{"{\"title\":\"a\",\"date\":5,\"dur\":900}", "{\"title\":\"b\",\"date\":9}", "{\"title\":\"c\",\"dur\":60}", "{\"title\":\"d\",\"date\":7,\"dur\":1200,\"done\":true}"}) l.add(new PcPods.Ep(Json.obj(Json.parse(e)), s));
        String[] want = {"bdac", "adbc", "cadb", "dacb"};
        for (int i = 0; i < want.length; i++) { PodPage.order(l, i); assertEquals(PodPage.EP_SORTS[i], want[i], l.stream().map(e -> e.title).collect(Collectors.joining())); }
        PodPage.order(l, 0);
        assertEquals("under 15 minutes, not heard", "ac", l.stream().filter(e -> PodPage.in(e, 3)).map(e -> e.title).collect(Collectors.joining()));
    }

    /** On the user's phone the row was empty: the words stood a million dots to the right, and were only scrolled into view if the phone did that before drawing. */
    @Test public void theNamesOverAPageAreThereWhenDrawnAtOnce() throws Exception {
        View v = Kit.tabs(demo.start(), new String[]{"Home", "Library"}, 0, i -> { });
        v.measure(View.MeasureSpec.makeMeasureSpec(700, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        int n = 0;
        for (int y = 0; y < b.getHeight() - 20; y++) for (int x = 0; x < b.getWidth(); x++) if (b.getPixel(x, y) >>> 24 > 100) n++;
        assertTrue("letters: " + n, n > 200);
        View t = with(v, "Library");
        assertFalse(t == null);
    }
}
