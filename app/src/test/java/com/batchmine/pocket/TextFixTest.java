package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Switch;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Fix;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** A misread word corrected on the phone, and the PC's corrections coming here (28 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class TextFixTest {
    private static final String KEY = "abcdefabcde2", ID = "pc" + KEY;
    private final App app = App.get();
    private final List<String> fixes = Collections.synchronizedList(new ArrayList<>());
    private FakePc pc;
    private volatile String stamp = "0", text = "";

    @Before public void setUp() throws Exception {
        for (File f : app.dir("books").listFiles()) assertTrue(f.delete());
        app.prefs().edit().clear().putString("lang", "la").putString("rd_english", "off").commit();
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        org.robolectric.Shadows.shadowOf(cm).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED,
                android.net.ConnectivityManager.TYPE_WIFI, 0, true, android.net.NetworkInfo.State.CONNECTED));
        Book b = new Book();
        b.id = ID; b.title = "Liber"; b.lang = "la";
        Book.Chapter ch = new Book.Chapter("I");
        ch.paras.add("lulia est puella. lulia rosam habet.");
        ch.paras.add("Marcus cum lulia ambulat.");
        b.chapters.add(ch);
        b.write(new File(app.dir("books"), ID + ".json"));
        app.prefs().edit().putString("hl_" + ID, "[{\"c\":0,\"p\":1,\"text\":\"cum lulia\",\"t\":1}]").commit();
    }

    @After public void tearDown() throws Exception { if (pc != null) pc.close(); for (File f : app.dir("books").listFiles()) assertTrue(f.delete()); }

    private PcLink on() throws Exception {
        pc = new FakePc((path, body) -> {
            if (path.equals("/api/pocket/fix")) { fixes.add(body); return FakePc.text("{\"id\":\"f" + fixes.size() + "\",\"n\":1,\"stamp\":\"s\"}"); }
            if (path.equals("/api/reader/fix/undo")) { fixes.add("undo " + body); return FakePc.text("{}"); }
            if (path.equals("/api/pocket/bookcheck")) return FakePc.text(String.valueOf(Json.obj(Json.obj(Json.parse(body)).get("books")).get(KEY)).equals(stamp) ? "{\"books\":{}}" : "{\"books\":{\"" + KEY + "\":\"" + stamp + "\"}}");
            if (path.startsWith("/api/pocket/book?")) return FakePc.text(text);
            return null;
        });
        app.prefs().edit().putString("pc_link", pc.link()).commit();
        return PcLink.parse(pc.link());
    }

    private static <T> T first(View v, Class<T> k) {
        if (k.isInstance(v)) return k.cast(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { T t = first(((ViewGroup) v).getChildAt(i), k); if (t != null) return t; }
        return null;
    }

    private static void press(View v) {
        if (v instanceof android.widget.TextView && "Correct".contentEquals(((android.widget.TextView) v).getText())) v.performClick();
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) press(((ViewGroup) v).getChildAt(i));
    }

    private Book kept() throws Exception { return Book.read(new File(app.dir("books"), ID + ".json")); }

    private static void aside(Runnable r) throws Exception { Thread t = new Thread(r); t.start(); t.join(20000); ShadowLooper.idleMainLooper(); }

    @Test public void everywhereAndToThePcLater() throws Exception {
        android.app.Activity a = Robolectric.buildActivity(android.app.Activity.class).setup().get();
        int[] drawn = {0};
        Book open = kept();
        TextFix.ask(a, open, 0, 0, "lulia", () -> drawn[0]++);
        View top = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        first(top, EditText.class).setText("Iulia est puella. lulia rosam habet.");
        first(top, Switch.class).setChecked(true);
        press(top);
        assertEquals("[Iulia est puella. Iulia rosam habet., Marcus cum Iulia ambulat.]", kept().chapters.get(0).paras.toString());
        assertEquals(kept().chapters.get(0).paras, open.chapters.get(0).paras);
        assertEquals(1, drawn[0]);
        assertTrue(app.prefs().getString("hl_" + ID, "").contains("cum Iulia"));
        PcLink link = on();
        aside(() -> TextFix.sync(link));
        assertEquals(1, fixes.size());
        Map<String, Object> m = Json.obj(Json.parse(fixes.get(0)));
        assertEquals("lulia", m.get("old")); assertEquals("Iulia", m.get("new")); assertEquals(true, m.get("all")); assertEquals(KEY, m.get("key"));
        assertEquals("lulia est puella. lulia rosam habet.", m.get("para"));
        aside(() -> TextFix.sync(link));
        assertEquals("sent once", 1, fixes.size());
    }

    @Test public void thePcsCorrectionsComeHere() throws Exception {
        PcLink link = on();
        aside(() -> TextFix.sync(link));
        assertTrue("nothing was corrected: the book is not fetched", pc.asked.stream().noneMatch(s -> s.startsWith("/api/pocket/book?")));
        text = "{\"title\":\"Liber\",\"lang\":\"la\",\"chapters\":[{\"title\":\"I\",\"paras\":[\"lulia est puella. lulia rosam habet.\",\"Marcus cum Iulia ambulat.\"]}]}";
        stamp = "abc";
        aside(() -> TextFix.sync(link));
        assertEquals("Marcus cum Iulia ambulat.", kept().chapters.get(0).paras.get(1));
        assertTrue(app.prefs().getString("hl_" + ID, "").contains("cum Iulia"));
        int n = pc.asked.size();
        aside(() -> TextFix.sync(link));
        assertEquals("only asked once more", n + 1, pc.asked.size());
    }

    @Test public void whatWasChanged() {
        assertNull(Fix.between("a b", "a b"));
        Fix f = Fix.between("Marcus vesti bus gaudet; pater", "Marcus vestibus gaudet; pater");
        assertEquals("vesti bus|vestibus|7", f.old + "|" + f.now + "|" + f.a);
        f = Fix.between("cum lulia. est", "cum Iulia. est");
        assertEquals("lulia.|Iulia.", f.old + "|" + f.now);
        assertEquals("lulia|Iulia|4", f.word().old + "|" + f.word().now + "|" + f.word().a);
        assertEquals("cum Iulia. est", f.in("cum lulia. est", false, true));
        f = Fix.between("in horto", "in magno horto");                                   // a word put in
        assertEquals("in magno horto", f.in("in horto", false, true));
        assertTrue(!f.old.trim().isEmpty());
        f = Fix.between("in in horto", "in horto");
        assertEquals("in horto", f.in("in in horto", false, true));
        assertEquals("[0, 11]", Fix.places("in inmagnā in", "in", true).toString());
        assertEquals("cum Iulia", Fix.carry("cum lulia", "est cum lulia hic", "est cum Iulia hic"));
        assertEquals("hic", Fix.carry("hic", "est cum lulia hic", "est cum Iuliola hic"));
    }
}
