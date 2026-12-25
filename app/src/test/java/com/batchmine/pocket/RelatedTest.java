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
        List<Related.Row> r = Related.of("sl", "vetra", null);
        List<Related.Row> m = Related.of("sl", "mlijeko", null);
        assertEquals("Looks like Croatian: mlijeko", m.get(0).says());
        assertTrue(Related.of("sl", "miza", null).isEmpty());
        assertTrue(r.size() <= 3);
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout row = new LinearLayout(a);
        Related.chips(a, row, "sl", "mlijeko", null, () -> true);
        SwipeTest.until(() -> row.getChildCount() == 1);
        assertTrue(SwipeTest.find(row, "Looks like Croatian: mlijeko") != null);
    }

    @Test public void notOnceSwitchedOff() {
        app.prefs().edit().putBoolean("related_on", false).commit();
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        LinearLayout row = new LinearLayout(a);
        Related.chips(a, row, "sl", "mlijeko", null, () -> true);
        assertEquals(0, row.getChildCount());
    }
}
