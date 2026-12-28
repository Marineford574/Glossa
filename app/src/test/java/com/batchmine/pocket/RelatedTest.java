package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.widget.LinearLayout;

import com.batchmine.pocket.core.WordStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The words of your other languages on the word card (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class RelatedTest {
    private final App app = App.get();
    private final Set<String> hr = new LinkedHashSet<>(Arrays.asList("mlijeko", "vetar", "kuća"));

    @Before public void setUp() {
        app.prefs().edit().clear().putString("lang", "sl").commit();
        app.store("sl").save();
        app.store("hr").markKnown(hr);
    }

    @After public void tearDown() { WordStore s = app.store("hr"); s.markUnknown(hr); }

    @Test public void aWordYouKnowElsewhereIsNamed() throws Exception {
        List<Related.Row> m = Related.of("sl", "mlijeko", null);
        assertEquals("Looks like Croatian: mlijeko", m.get(0).says());
        assertTrue(Related.of("sl", "miza", null).isEmpty());
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout row = new LinearLayout(a);
        Related.chips(a, row, "sl", "mlijeko", null, () -> true);
        SwipeTest.until(() -> row.getChildCount() == 1);
        assertTrue(SwipeTest.find(row, "Looks like Croatian: mlijeko") != null);
    }

    /** (26 Dec 2026) one word learnt, another forgotten: as many as before, but not the same ones. */
    @Test public void oneWordForAnotherIsSeen() {
        assertEquals("Looks like Croatian: mlijeko", Related.of("sl", "mlijeko", null).get(0).says());
        WordStore s = app.store("hr");
        Set<String> gone = new LinkedHashSet<>(Arrays.asList("mlijeko")), come = new LinkedHashSet<>(Arrays.asList("prozor"));
        s.markUnknown(gone);
        s.markKnown(come);
        try {
            assertTrue(Related.of("sl", "mlijeko", null).isEmpty());
            assertEquals("Looks like Croatian: prozor", Related.of("sl", "prozor", null).get(0).says());
        } finally {
            s.markUnknown(come);
        }
    }

    @Test public void notOnceSwitchedOff() {
        app.prefs().edit().putBoolean("related_on", false).commit();
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout row = new LinearLayout(a);
        Related.chips(a, row, "sl", "mlijeko", null, () -> true);
        assertEquals(0, row.getChildCount());
    }
}
