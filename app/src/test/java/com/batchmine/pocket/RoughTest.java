package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Translating with the PC off (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class RoughTest {
    private static final Rough.Engine REAL = Rough.engine;
    private final App app = App.get();
    private final List<String> did = new ArrayList<>();
    private int reach;

    @Before public void setUp() {
        app.prefs().edit().clear().putString("lang", "it").commit();
        reach = PcBar.reach;
        PcBar.reach = PcBar.ASKING;
        Rough.engine = new Rough.Engine() {
            @Override public boolean ready(String l) { return true; }
            @Override public void fetch(String l) throws IOException { did.add("fetch " + l); }
            @Override public void drop(String l) { did.add("drop " + l); }
            @Override public List<String> translate(String l, List<String> ts) { List<String> o = new ArrayList<>(); for (String t : ts) o.add("en(" + t + ")"); return o; }
        };
    }

    @After public void tearDown() { Rough.engine = REAL; PcBar.reach = reach; for (File f : app.dir("english").listFiles()) assertTrue(f.delete()); }

    @Test public void whichLanguages() {
        for (String l : new String[]{"de", "it", "hr", "sl", "hu", "bg", "sk", "fr", "es", "ja", "ru"}) assertTrue(l, Rough.can(l));
        for (String l : new String[]{"la", "grc", "en"}) assertFalse(l, Rough.can(l));
    }

    @Test public void fetchedOnlyWhenYouSayYesThenItTranslates() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        PopInfo.ai(a, "Translation", "/api/ai/translate", "it", "gatto", "Il gatto dorme.");
        assertTrue(did.isEmpty());
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        SwipeTest.until(() -> ShadowDialog.getLatestDialog() != null && SwipeTest.find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "≈ en(Il gatto dorme.)") != null);
        assertEquals("[fetch it]", did.toString());
        assertTrue(Rough.here("it"));
        Rough.ask(a, "it", null);
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        SwipeTest.until(() -> !Rough.here("it"));
        assertEquals("[fetch it, drop it]", did.toString());
    }

    private String ask(English e, String para) throws Exception {
        String[] got = {null};
        e.ask(Collections.singletonList(para), err -> got[0] = err);
        SwipeTest.until(() -> got[0] != null);
        return got[0];
    }

    @Test public void inABookUntilThePcGivesABetterOne() throws Exception {
        String para = "Era tardi. Il gatto dormiva.";
        List<String> ps = Collections.singletonList(para);
        English e = new English("x", "it");
        assertTrue(ask(e, para).contains("Translation without internet"));
        app.prefs().edit().putBoolean("rough_it", true).commit();
        assertEquals("", ask(e, para));
        List<English.Bit> b = e.bits(0, "", ps, 0);
        assertEquals(2, b.size());
        assertTrue(b.get(0).en.startsWith("≈ en(Era tardi."));
        assertFalse(b.get(0).sure);
        assertTrue(e.rough(para));
        try (FakePc pc = new FakePc((p, body) -> p.equals("/api/pocket/sentran") ? FakePc.text("{\"texts\":[\"It was late.\",\"The cat slept.\"]}") : null)) {
            app.prefs().edit().putString("pc_link", pc.link()).commit();
            assertEquals("", ask(e, para));
            assertEquals("It was late.", e.bits(0, "", ps, 0).get(0).en);
            assertFalse(e.rough(para));
            assertNotNull(e.bits(0, "", ps, 0));
        }
    }
}
