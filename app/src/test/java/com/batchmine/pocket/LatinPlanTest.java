package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.LatinDay;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** The Latin plan of the PC on the phone: a day of it with the PC off, and everything goes to the PC once, in its order. */
@RunWith(RobolectricTestRunner.class)
public class LatinPlanTest {
    private App app;
    private FakePc pc;
    private final List<Map<String, Object>> got = java.util.Collections.synchronizedList(new ArrayList<>());
    private volatile boolean off;

    @Before public void setUp() throws Exception {
        app = App.get();
        LatinPlan.forgetForTest();
        PcMore.keep(LatinPlan.KEY, new LinkedHashMap<>());
        pc = new FakePc((path, body) -> {
            if (off) return null;
            if (path.startsWith("/api/pocket/latinpack")) return FakePc.text(LatinDemo.pack());
            if (path.startsWith("/api/latin/path/tell")) return FakePc.text("{\"rows\":[{\"said\":\"Canis currunt.\",\"right\":\"Canis currit.\",\"ok\":false,\"note\":\"One dog.\"}],\"text\":\"Canis currunt.\",\"say\":\"Good.\",\"who\":\"Claude\"}");
            if (path.startsWith("/api/pocket/latin")) {
                List<Object> ids = new ArrayList<>();
                for (Object o : Json.arr(Json.obj(Json.parse(body)).get("items"))) { got.add(Json.obj(o)); ids.add(Json.obj(o).get("id")); }
                return FakePc.text("{\"ok\":true,\"done\":" + Json.write(ids) + ",\"bad\":{}}");
            }
            return null;
        });
        app.prefs().edit().putString("lang", "la").putString("pc_link", pc.link()).putBoolean("guide_auto", false).commit();
    }

    @After public void tearDown() throws Exception { until("quiet", LatinPlanTest::quiet); pc.close(); PcMore.keep(LatinPlan.KEY, new LinkedHashMap<>()); app.prefs().edit().clear().commit(); LatinPlan.forgetForTest(); }

    private static boolean quiet() { boolean[] done = {false}; LatinPlan.sync(Long.MAX_VALUE, () -> done[0] = true); ShadowLooper.idleMainLooper(); return done[0]; }

    private static void until(String what, BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 500 && !ok.getAsBoolean(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue(what, ok.getAsBoolean());
    }

    private static List<TextView> texts(View v) {
        List<TextView> l = new ArrayList<>();
        if (v instanceof TextView) l.add((TextView) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) l.addAll(texts(((ViewGroup) v).getChildAt(i)));
        return l;
    }

    /** The panel on top: the latest one that is still open. */
    private static View page() {
        List<android.app.Dialog> all = ShadowDialog.getShownDialogs();
        for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).isShowing()) return all.get(i).getWindow().getDecorView();
        throw new AssertionError("no panel is open");
    }

    private static TextView text(String start) { for (TextView t : texts(page())) if (t.getText().toString().startsWith(start)) return t; return null; }

    private static void tap(String start) {
        StringBuilder all = new StringBuilder();
        View v = null;
        for (TextView t : texts(page())) {
            all.append(t.getText()).append(" | ");
            if (v != null || !t.getText().toString().startsWith(start)) continue;
            v = t;
            while (v != null && !v.hasOnClickListeners()) v = v.getParent() instanceof View ? (View) v.getParent() : null;      // (a title may begin like a button)
        }
        assertNotNull(start + " in " + all, v);
        v.performClick();
        ShadowLooper.idleMainLooper();
    }

    private static void type(String... s) {
        int i = 0;
        for (TextView t : texts(page())) if (t instanceof EditText && i < s.length) t.setText(s[i++]);
        assertEquals(s.length, i);
    }

    private MainActivity main() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        ShadowLooper.idleMainLooper();
        return a;
    }

    private List<String> told() { List<String> l = new ArrayList<>(); synchronized (got) { for (Map<String, Object> m : got) l.add((String) m.get("do")); } return l; }

    private void question(String word) {                                      // the three of a set: a word, a grammar point, a typed ending
        tap(word); tap("Next");
        tap("Canem"); assertNotNull(text("✗ Not this time")); assertNotNull(text("The subject is in the nominative.")); tap("Next");
        type("IS"); tap("Check"); assertNotNull(text("✓ Right")); tap("Finish");
    }

    @Test public void aDayWithThePcOff() throws Exception {
        MainActivity a = main();
        LatinPage.open(a);
        until("the plan came", () -> text("Today's Latin") != null);
        until("the line is empty", LatinPlanTest::quiet);
        off = true;                                                          // from here on nobody answers
        assertNotNull(text("○  2 words to repeat"));
        tap("Start today");
        assertNotNull(text("canis")); assertNull(text("dog"));
        tap("Show the meaning"); assertNotNull(text("dog")); tap("I didn't know it");
        tap("Undo"); tap("I knew it");                                       // taken back before it was told
        tap("Show the meaning"); tap("I didn't know it");
        assertNotNull(text("Once more"));
        tap("Show the meaning"); tap("I knew it");
        assertNotNull(text("You knew 1 of 2"));
        tap("Go on");                                                        // on to the text: the notes of the chapter, opened at once
        assertNotNull(text("A dog and a cat"));
        assertTrue("its words were among them", LatinDay.done(LatinDay.chapter(LatinPlan.pack(), 1), "words"));
        tap("On to the text");
        tap("Go on with today");
        question("cat");
        assertNotNull(text("2 of 3 right")); tap("Close");
        assertNotNull(text("Done for today"));
        assertEquals("", LatinPage.says());
        until("tried", () -> !LatinPlan.trouble.isEmpty());
        assertEquals(5, LatinPlan.waiting());

        off = false;                                                         // the PC is back: all of it, once, in its order
        LatinPlan.sync(Long.MAX_VALUE, null);
        until("told", () -> LatinPlan.waiting() == 0);
        assertEquals(Arrays.asList("answer", "answer", "day", "step", "quiz"), told());
        assertEquals(true, got.get(0).get("right"));
        assertEquals(false, got.get(1).get("right"));
        assertEquals("day", got.get(0).get("kind"));
        assertTrue(Json.num(got.get(0).get("t"), 0) > 1e9);
        assertEquals(3, Json.arr(got.get(4).get("items")).size());
    }

    @Test public void theCheckAndTheNextChapter() throws Exception {
        MainActivity a = main();
        LatinPage.open(a);
        until("the plan came", () -> text("Today's Latin") != null);
        for (String s : new String[]{"words", "notes", "listen", "read", "again", "grammar", "exercises", "story", "tell"}) LatinPlan.act("step", "ch", 1, "step", s, "done", true);
        LatinDay.Today t = LatinPlan.today();
        assertEquals("test", t.ex);
        tap("Check"); tap("Start the check");
        tap("moon"); tap("Next"); tap("Canem"); tap("Next"); tap("I don't know"); tap("Finish");
        assertNotNull(text("Read the chapter once more")); tap("Close");
        assertNotNull(text("Read chapter I once more"));
        assertNotNull(text("Words to repeat: canis"));
        assertNotNull(text("Grammar to look at again: Subject"));
        assertFalse(LatinDay.done(LatinDay.chapter(LatinPlan.pack(), 1)));
        LatinPlan.act("step", "ch", 1, "step", "test", "done", true);
        assertEquals("on", LatinDay.next(LatinPlan.pack()));
        assertTrue(LatinPath.done().contains("1"));
        LatinPlan.act("chapter", "ch", 2);
        assertEquals(2, LatinPath.at());
        assertEquals("words", LatinDay.next(LatinPlan.pack()));
    }

    @Test public void theExercises() throws Exception {
        MainActivity a = main();
        PcMore.keep(LatinPlan.KEY, Json.obj(Json.parse(LatinDemo.pack())));
        app.prefs().edit().putLong("latinpack_t", System.currentTimeMillis()).commit();
        LatinRun.exercises(a, 1, null);
        tap("1. Write the ending.");
        assertNotNull(text("Can____ currit."));
        type("is"); tap("Check"); tap("Next");
        type("es", "at"); tap("Check");
        assertNotNull(text("✗ Not this time")); assertNotNull(text("Fēlēs dormit."));
        tap("Next");
        assertNotNull(text("Once more"));
        type("es", "it"); tap("Check"); tap("Finish");
        assertNotNull(text("1 of 2 right")); tap("Close");
        assertNotNull(text("2 of 2 done, 1 wrong"));
        tap("2. Choose the answer."); tap("Fēlēs dormit."); assertNotNull(text("✓ Right")); tap("Finish"); tap("Close");
        assertTrue("all done", LatinDay.done(LatinDay.chapter(LatinPlan.pack(), 1), "exercises"));
        int[] k = LatinRun.count(Json.arr(LatinDay.more(LatinPlan.pack(), 1).get("exercises")));
        assertEquals("[3, 3, 1]", Arrays.toString(k));
    }

    @Test public void tellingItAndStories() throws Exception {
        MainActivity a = main();
        PcMore.keep(LatinPlan.KEY, Json.obj(Json.parse(LatinDemo.pack())));
        app.prefs().edit().putLong("latinpack_t", System.currentTimeMillis()).commit();
        LatinText.tell(a, 1, x -> { });
        type("Canis currunt."); tap("Check it");
        until("corrected", () -> text("0 of 1 sentence correct") != null);
        assertNotNull(text("Canis currit.")); assertNotNull(text("One dog."));
        LatinText.stories(a, 1, () -> { });
        assertNotNull(text("Canis et fēlēs"));
        tap("I have read it");
        assertNotNull(text("✓ Canis et fēlēs"));
        app.prefs().edit().remove("pc_link").commit();                       // told without a PC: kept
        LatinText.tell(a, 2, x -> { });
        type("Fēlēs dormit."); tap("Check it");
        assertNotNull(text("The PC does not answer now."));
        assertEquals("Fēlēs dormit.", Json.obj(LatinDay.more(LatinPlan.pack(), 2).get("tell")).get("text"));
        app.prefs().edit().putString("pc_link", pc.link()).commit();
        LatinPlan.sync(Long.MAX_VALUE, null);
        until("told", () -> LatinPlan.waiting() == 0);
        assertEquals(Arrays.asList("story", "tell"), told());
    }

    @Test public void theRecordingKeepsItsPlace() throws Exception {
        MainActivity a = main();
        java.io.File f = LatinPlan.rec(1);
        java.nio.file.Files.write(f.toPath(), new byte[]{1, 2, 3});
        org.robolectric.shadows.ShadowMediaPlayer.addMediaInfo(org.robolectric.shadows.util.DataSource.toDataSource(f.getPath()), new org.robolectric.shadows.ShadowMediaPlayer.MediaInfo(300000, 0));
        boolean[] done = {false};
        LatinText.listen(a, "Chapter I", f, "", "I have listened", () -> done[0] = true);
        tap("On 10 s"); tap("On 10 s"); tap("On 10 s"); tap("Back 10 s");
        until("at 0:20", () -> text("0:20 of 5:00") != null);
        tap("0.75×");
        tap("I have listened");
        assertTrue(done[0]);
        assertEquals(20000, app.prefs().getInt("la_pos_cap1", 0));
        LatinText.listen(a, "Chapter I", f, "", "I have listened", () -> { });
        until("where it was", () -> text("0:20 of 5:00") != null);
        assertEquals(0.75f, app.prefs().getFloat("la_speed", 1), 0);
        tap("I have listened");
        assertTrue(f.delete());
    }

    @Test public void homeSaysWhatIsLeft() {
        assertEquals("", LatinPage.says());
        PcMore.keep(LatinPlan.KEY, Json.obj(Json.parse(LatinDemo.pack())));
        assertEquals("2 words · Before you read · 3 questions", LatinPage.says());
    }
}
