package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.batchmine.pocket.core.GuideText;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Goes to every guide the way Settings → Guides does and compares it with the page it stands on: each step lights something that is there, each button
 * named in it exists. In parts (GuideWalk*Test), so that they run side by side. GUIDE="home reader" walks only those.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h740dp-port-xhdpi")
abstract class GuideWalk {
    /** Their page needs what a test has not: an audiobook that plays, the internet, a line being said on the PC, a chapter with nothing but new words. They are read instead. */
    private static final Set<String> READ = new HashSet<>(Arrays.asList("listenbook", "listenmenu", "note", "englishbook", "podfeed", "warmup", "cardsheet", "mineline", "latinnew", "latinlisten"));

    GuideDemo demo;
    private final List<String> groups;
    GuideWalk(String... groups) { this.groups = Arrays.asList(groups); }

    @Before public void start() throws Exception { demo = new GuideDemo(); }
    @After public void end() throws Exception { demo.close(); }

    String lang() { return "de"; }

    @Test public void everyStepIsOnItsPage() throws Exception {
        StringBuilder out = new StringBuilder();
        int walked = 0;
        String only = System.getenv().getOrDefault("GUIDE", "");
        App.get().prefs().edit().putString("lang", lang()).commit();
        MainActivity a = demo.start();
        for (GuideText.Guide g : Guide.all()) {
            if (!groups.contains(g.group) || !g.lang.isEmpty() && !g.lang.contains(lang()) || !lang().equals("de") && g.lang.isEmpty()) continue;
            if (!only.isEmpty() && !(" " + only + " ").contains(" " + g.id + " ")) continue;
            demo.home();
            walked++;
            Guide.go(a, g);
            for (int i = 0; i < 90 && Guide.openForTest() == null; i++) demo.settle(200);
            Guide n = Guide.openForTest();
            if (n == null) out.append(g.id).append(": it does not open\n");
            else if (n.guide() != g) out.append(g.id).append(": ").append(n.guide().id).append(" opens instead\n");
            else out.append(misses(n, READ.contains(g.id)));
        }
        assertEquals("", out.toString());
        org.junit.Assert.assertTrue(walked > 0 || !only.isEmpty());
    }

    /** What the guide N says that is not on its page. */
    private String misses(Guide n, boolean read) throws Exception {
        StringBuilder o = new StringBuilder();
        View root = n.rootForTest();
        String id = n.guide().id;
        if (root == null) return read ? "" : id + ": its page was not reached (" + n.guide().open + "), on top is: " + top() + "\n";
        List<GuideText.Step> ss = n.steps();
        for (int i = 0; i < ss.size(); i++, n.next()) {
            demo.settle(100);
            GuideText.Step s = ss.get(i);
            String at = id + " " + (i + 1) + ": ";
            if (!s.at.isEmpty() && n.litForTest().isEmpty()) o.append(at).append("nothing is lit: ").append(s.at).append("\n");
            for (GuideText.Line l : s.lines) if (!l.at.equals("-") && !l.name.startsWith("?") && Guide.find(root, Guide.target(l)) == null) o.append(at).append("no such button: ").append(l.name).append("\n");
            if (!s.auto) continue;
            for (GuideText.Line l : n.read(s)) {
                boolean own = !l.says.isEmpty();
                for (GuideText.Line x : s.lines) own |= Guide.plain(n.real(x.name)).equals(Guide.plain(l.name));
                if (!own) o.append(at).append("nothing is said about: ").append(l.name).append("\n");
            }
        }
        return o.toString();
    }

    private static String top() { String s = texts(Guide.topForTest()); return s.substring(0, Math.min(600, s.length())); }

    static String texts(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return "";
        StringBuilder b = new StringBuilder(v instanceof TextView ? ((TextView) v).getText() + " | " : v.getContentDescription() != null ? "[" + v.getContentDescription() + "] | " : "");
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) b.append(texts(((ViewGroup) v).getChildAt(i)));
        return b.toString().replace('\n', ' ');
    }
}
