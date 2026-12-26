package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.batchmine.pocket.core.GuideText;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The step-by-step guides: every page has one, their texts fit the app, and they open, go on, close and come back as they should. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h740dp-port-xhdpi")
public class GuideTest {
    private GuideDemo demo;
    @After public void end() throws Exception { if (demo != null) demo.close(); }

    // ---------------------------------------------------------------- the texts
    private static List<String> code() throws Exception {
        File dir = new File("src/main/java");
        if (!dir.isDirectory()) dir = new File("app/src/main/java");
        try (Stream<java.nio.file.Path> w = Files.walk(dir.toPath())) {
            List<String> out = new ArrayList<>();
            for (java.nio.file.Path p : w.filter(x -> x.toString().endsWith(".java") && !x.endsWith("GuideText.java")).sorted().collect(Collectors.toList()))
                out.add(new String(Files.readAllBytes(p), StandardCharsets.UTF_8));
            return out;
        }
    }

    @Test public void theTextsAreWhole() {
        Set<String> ids = new HashSet<>();
        assertTrue(Guide.all().size() > 100);
        for (GuideText.Guide g : Guide.all()) {
            assertTrue(g.id + " is there twice", ids.add(g.id));
            assertFalse(g.id, g.name.isEmpty() || g.group.isEmpty() || g.on.isEmpty() || g.steps.isEmpty() || g.how().isEmpty());
            assertFalse(g.id + ": say the way in words (how:) " + g.how(), g.how().matches(".*[#|].*"));
            for (GuideText.Step s : g.steps) {
                assertFalse(g.id + ": a step says nothing: " + s.title, s.title.isEmpty() || s.text.isEmpty() && s.lines.isEmpty() && !s.auto);
                for (GuideText.Line l : s.lines) assertFalse(g.id + ": nothing is said about " + l.name, l.says.isEmpty());
            }
        }
    }

    /** A button that is renamed in the app has to be renamed in its guide. */
    @Test public void whatTheyNameIsInTheApp() throws Exception {
        List<String> said = new ArrayList<>();
        Pattern lit = Pattern.compile("\"((?:[^\"\\\\\\n]|\\\\.)*)\"");
        for (String c : code()) for (Matcher m = lit.matcher(c); m.find(); ) said.addAll(Arrays.asList(m.group(1).replace("\\u00ad", "").replace("\\u00A0", " ").replace("\\\"", "\"").split("\\\\n")));
        Set<String> plain = said.stream().map(Guide::plain).collect(Collectors.toSet());
        List<String> gone = new ArrayList<>();
        for (GuideText.Guide g : Guide.all()) {
            List<String> names = new ArrayList<>(Arrays.asList(g.has));
            List<String> way = g.path();
            for (int i = 1; i < way.size(); i++) names.add(way.get(i).replaceFirst("^(hold|wait) ", ""));
            for (GuideText.Step s : g.steps) {
                names.add(s.at); names.add(s.when);
                for (GuideText.Line l : s.lines) names.add(l.at.equals("-") ? "" : Guide.target(l));
            }
            for (String all : names) for (String n : all.split("\\s+[;|]\\s+|\\s+\\.\\.\\s+")) {
                String x = n.trim().replaceFirst("(?<=.)[\\^+]$", "").replaceFirst(": \\*$", "").trim();
                if (x.isEmpty() || x.startsWith(".") || x.startsWith("#")) continue;
                boolean ok = x.contains("*") ? Arrays.stream(x.split("\\*")).map(String::trim).allMatch(k -> k.isEmpty() || said.stream().anyMatch(y -> y.contains(k) || y.length() > 7 && k.startsWith(y)))
                        : plain.contains(Guide.plain(x)) || plain.stream().anyMatch(y -> y.startsWith(Guide.plain(x) + ": "));
                if (!ok) gone.add(g.id + ": " + x);
            }
        }
        assertEquals("not in the app (any more)", "", String.join("\n", gone));
    }

    /** A new page, panel or menu needs a guide in assets/guides, or a line here that says why not. */
    @Test public void everyPageHasOne() throws Exception {
        Set<String> without = new HashSet<>(Arrays.asList(
                "sheet:Rename the book", "sheet:Which deck?",                                       // one field, one list
                "sheet:Review", "sheet:On ",                                                        // by Guide.on: reviewlength and reviewround, tvplaying
                "sheet:"));                                                                         // (Ui.sheet itself)
        Set<String> keys = new java.util.TreeSet<>(), begin = new java.util.TreeSet<>();        // (begin: the title goes on with a name)
        Pattern sheet = Pattern.compile("(?:Ui\\.sheet|new Menu)\\([\\w.]+, \"([^\"]*)\"( \\+)?"), on = Pattern.compile("Guide\\.on\\([\\w.\\[\\]()]+, \"([^\"]*)\"");
        for (String c : code()) {
            for (Matcher m = sheet.matcher(c); m.find(); ) (m.group(2) == null ? keys : begin).add("sheet:" + m.group(1));
            for (Matcher m = on.matcher(c); m.find(); ) keys.add(m.group(1));
            Matcher k = Pattern.compile("String pageKey\\(\\) \\{(.*?)\\n    }", Pattern.DOTALL).matcher(c);
            if (k.find()) for (Matcher m = Pattern.compile("\"([a-z]+(?:/[a-z]+)?)\"").matcher(k.group(1).replaceAll("case \"\\w+\"|\"history\"\\.equals", "")); m.find(); ) keys.add("page:" + m.group(1));
            Matcher sec = Pattern.compile("Object\\[]\\[] SEC = (.*?);", Pattern.DOTALL).matcher(c);
            if (sec.find()) for (Matcher m = Pattern.compile("\\{\"([A-Z ]+)\"").matcher(sec.group(1)); m.find(); ) keys.add("page:settings/" + m.group(1));
        }
        for (String s : new String[]{"Reader", "Player", "AnkiReview", "Swipe"}) keys.add("act:" + s);
        assertTrue(keys.toString(), keys.size() + begin.size() > 90 && keys.contains("page:watch/series") && keys.contains("page:settings/BACKUP"));
        keys.removeIf(k -> without.contains(k) || Guide.has(k));
        begin.removeIf(k -> without.contains(k) || Guide.all().stream().anyMatch(g -> Arrays.stream(g.on.split("\\s+;\\s+")).anyMatch(o -> o.startsWith(k) || o.contains("*") && k.startsWith(o.substring(0, o.indexOf('*'))))));
        assertEquals("pages without a guide", "[][]", keys.toString() + begin);
    }

    // ---------------------------------------------------------------- how they behave
    /** A finger on the button NAME of the open guide's card. */
    private void tap(String name) throws Exception {
        Guide g = Guide.openForTest();
        assertNotNull("no guide is open to tap " + name, g);
        View v = Guide.find(g.cardForTest(), name), all = g.dialogForTest().getWindow().getDecorView();
        assertNotNull(name + " is not on the card: " + GuideWalk.texts(g.cardForTest()), v);
        v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true);
        demo.settle(100);
        Rect r = new Rect();
        assertTrue(name + " is not to be seen", v.getGlobalVisibleRect(r));
        long t = SystemClock.uptimeMillis();
        all.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, r.centerX(), r.centerY(), 0));
        all.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, r.centerX(), r.centerY(), 0));
        demo.settle(300);
    }

    private String open() throws Exception {
        for (int i = 0; i < 30 && Guide.openForTest() == null; i++) demo.settle(200);
        return Guide.openForTest() == null ? "" : Guide.openForTest().guide().id;
    }

    private MainActivity first(boolean auto) throws Exception {
        demo = new GuideDemo();
        App.get().prefs().edit().putBoolean("guide_auto", auto).commit();
        return demo.start();
    }

    @Test public void theyOpenOnceByThemselves() throws Exception {
        MainActivity a = first(true);
        assertEquals("around", open());                                      // the very first one goes round the app
        Guide g = Guide.openForTest();
        int n = g.count();
        assertEquals("1 of " + n, Guide.find(g.cardForTest(), "Step 1 of " + n + ". All steps") == null ? "" : "1 of " + n);
        tap("OK"); tap("OK");
        assertEquals(2, g.stepAt());
        tap("Back");
        assertEquals(1, g.stepAt());
        assertFalse(g.litForTest().isEmpty());
        tap("Step 2 of " + n + ". All steps");                              // the list of the steps: straight to one
        tap("5  " + g.steps().get(4).title);
        assertEquals(4, g.stepAt());
        while (g.stepAt() < n - 1) tap("OK");
        tap("Done");
        assertNull(Guide.openForTest());
        a.redraw();
        assertEquals("home", open());                                        // then the page's own
        tap("Skip guide");
        assertNull(Guide.openForTest());
        a.redraw();
        assertEquals("", open());                                            // seen, and skipped is seen too
        a.guideTo("Words", null);
        assertEquals("words", open());
        tap("Don't open guides by themselves");
        tap("Skip guide");
        a.guideTo("Read", null);
        assertEquals("", open());
        assertFalse(Guide.auto());
    }

    @Test public void theyComeBackFromTheSettings() throws Exception {
        MainActivity a = first(false);
        a.guideTo("Settings/Guides", null);
        demo.settle(300);
        View page = a.getWindow().getDecorView();
        Guide.find(page, "Statistics").performClick();                       // goes to the page and starts it there
        assertEquals("stats", open());
        assertNotNull(Guide.openForTest().rootForTest());
        tap("Skip guide");
        assertTrue(Guide.seen("stats"));
        demo.home();
        a.guideTo("Settings/Guides", null);
        demo.settle(300);
        assertTrue(GuideWalk.texts(page).contains("✓"));
        Guide.find(page, "Show them all again").performClick();
        assertTrue(Guide.auto() && !Guide.seen("stats"));
    }

    @Test public void withoutItsPageItIsRead() throws Exception {
        MainActivity a = first(false);
        Guide.go(a, Guide.get("listenbook"));                                // no audiobook plays
        assertEquals("listenbook", open());
        assertNull(Guide.openForTest().rootForTest());
        String card = GuideWalk.texts(Guide.openForTest().cardForTest());
        assertTrue(card, card.contains("Where it is: " + Guide.get("listenbook").how()));
        while (Guide.openForTest() != null) tap(Guide.openForTest().stepAt() + 1 < Guide.openForTest().count() ? "OK" : "Done");
    }

    @Test public void turningThePhoneKeepsTheStep() throws Exception {
        first(true);
        open();
        tap("OK"); tap("OK");
        demo.open.get(0).recreate();
        demo.main = (MainActivity) demo.open.get(0).get();
        assertEquals("around", open());
        assertEquals(2, Guide.openForTest().stepAt());
    }

    @Test public void theVideoWaitsMeanwhile() throws Exception {
        MainActivity a = first(false);
        Guide.go(a, Guide.get("player"));
        assertEquals("player", open());
        assertFalse(FakeFilm.last.getPlayWhenReady());
        tap("Skip guide");
        demo.settle(300);
        assertTrue(FakeFilm.last.getPlayWhenReady());
    }

    @Test public void aClipWaitsToo() throws Exception {
        MainActivity a = first(false);
        Guide.go(a, Guide.get("clips"));
        assertEquals("clips", open());
        demo.settle(500);
        FakeFilm f = FakeFilm.last;
        assertFalse(f.getPlayWhenReady());
        tap("Skip guide");
        assertTrue(f.getPlayWhenReady());
    }
}
