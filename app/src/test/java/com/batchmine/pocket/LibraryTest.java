package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;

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
import java.util.List;
import java.util.function.BooleanSupplier;

/** The library of Read and of Watch: books and series of the PC beside those of the phone, their orders, search and lists. */
@RunWith(RobolectricTestRunner.class)
public class LibraryTest {
    private App app;
    private FakePc pc;

    private static String doc(String key, String title, String author, int pct, int screen) {
        return "{\"key\":\"" + key + "\",\"title\":\"" + title + "\",\"lang\":\"pt\",\"kind\":\"book\",\"built\":1760000000,\"screen\":" + screen + ",\"total\":100,\"last\":" + (screen > 0 ? 1766000000000L : 0)
                + ",\"rate\":{\"pct\":" + pct + ",\"words\":30000},\"meta\":{\"creator\":\"" + author + "\",\"level\":\"B1\",\"tags\":[\"sea\"]}}";
    }

    @Before public void setUp() throws Exception {
        app = App.get();
        for (File f : app.dir("books").listFiles()) assertTrue(f.delete());
        app.prefs().edit().clear().putString("lang", "pt").putBoolean("auto_update", false).putBoolean("auto_sync", false).commit();
        ReadLib.reset();
        WatchLib.reset();
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/reader/list")) return FakePc.text("{\"docs\":[" + doc("00000000000a", "Mar Morto", "Jorge Amado", 97, 0) + "," + doc("00000000000b", "Dom Casmurro", "Machado de Assis", 88, 40)
                    + "," + doc("00000000000c", "Capitães da Areia", "Jorge Amado", 93, 0) + "],\"shelves\":[{\"id\":\"s1\",\"name\":\"Brazil\"}],\"of\":{\"00000000000b\":[\"s1\"]},\"series\":{}}");
            return null;
        });
        app.prefs().edit().putString("pc_link", pc.link()).commit();
        book("pc00000000000b", "Dom Casmurro");
        book("ph1", "Os Maias");
    }

    @After public void tearDown() throws Exception { pc.close(); }

    private void book(String id, String title) throws Exception {
        Book b = Book.fromText("Capítulo 1\n\nEra uma casa.\n\nCapítulo 2\n\nEra outra casa.", title);
        b.id = id; b.lang = "pt";
        b.write(new File(app.dir("books"), id + ".json"));
    }

    private static void until(String what, BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 250 && !ok.getAsBoolean(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue(what, ok.getAsBoolean());
    }

    private static List<View> all(View v, List<View> into) {
        into.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) all(((ViewGroup) v).getChildAt(i), into);
        return into;
    }

    private static View root(MainActivity a) { return a.getWindow().getDecorView(); }

    private static View said(View root, String says) {
        for (View v : all(root, new ArrayList<>())) if (says.contentEquals(String.valueOf(v.getContentDescription()))) return v;
        return null;
    }

    private static View text(View root, String text) {
        for (View v : all(root, new ArrayList<>())) if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        return null;
    }

    /** The first letters of the books under "Your books", in the order they stand in (a book is named "title, author, ..."). */
    private static String order(MainActivity a) {
        StringBuilder b = new StringBuilder();
        boolean[] under = {false};
        order(root(a), under, b);
        return b.toString();
    }

    private static void order(View v, boolean[] under, StringBuilder b) {
        if (v instanceof TextView && "Your books".contentEquals(((TextView) v).getText())) under[0] = true;
        String s = String.valueOf(v.getContentDescription());
        if (under[0]) for (String t : new String[]{"Mar Morto", "Dom Casmurro", "Capitães da Areia", "Os Maias"}) if (s.equals(t) || s.startsWith(t + ", ")) { b.append(t.charAt(0)); return; }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) order(((ViewGroup) v).getChildAt(i), under, b);
    }

    private static void sortBy(MainActivity a, String now, String then) {
        said(root(a), "Sorted by: " + now).performClick();
        Dialog d = ShadowDialog.getLatestDialog();
        View row = text(d.getWindow().getDecorView(), then);
        assertNotNull("the order is offered: " + then, row);
        while (!row.hasOnClickListeners()) row = (View) row.getParent();
        row.performClick();
        ShadowLooper.idleMainLooper();
        assertNotNull("sorted by it: " + then, said(root(a), "Sorted by: " + then));
    }

    @Test public void theBooksOfThePcStandBesideThoseOfThePhone() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent()).setup().visible().get();
        ShadowLooper.idleMainLooper();
        said(root(a), "Read").performClick();
        until("the PC's books come", () -> order(a).length() == 4);
        assertTrue("one on both is there once", order(a).chars().filter(c -> c == 'D').count() == 1);
        sortBy(a, "Last read", "Easiest first");
        assertTrue("the easiest first: " + order(a), order(a).startsWith("MC"));
        sortBy(a, "Easiest first", "Title");
        assertEquals("CDMO", order(a));
        EditText q = null;
        for (View v : all(root(a), new ArrayList<>())) if (v instanceof EditText) q = (EditText) v;
        q.setText("amado");
        ShadowLooper.idleMainLooper();
        assertEquals("found by the author", "CM", order(a));
        q.setText("capitaes");
        ShadowLooper.idleMainLooper();
        assertEquals("found without the accent", "C", order(a));
        q.setText("xyz");
        ShadowLooper.idleMainLooper();
        assertEquals("", order(a));
        text(root(a), "Show everything").performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("CDMO", order(a));

        said(root(a), "Shelves").performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("shelves show every book as well", 4, order(a).length());
        said(root(a), "List").performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("the list too", 4, order(a).length());
    }

    @Test public void aBookHasItsOwnPageAndBackGoesToTheLibrary() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent()).setup().visible().get();
        ShadowLooper.idleMainLooper();
        said(root(a), "Read").performClick();
        ShadowLooper.idleMainLooper();
        for (View v : all(root(a), new ArrayList<>())) if (String.valueOf(v.getContentDescription()).startsWith("Os Maias")) { v.performClick(); break; }
        ShadowLooper.idleMainLooper();
        assertNotNull("a page of its own", text(root(a), "Start reading"));
        until("its chapters", () -> text(root(a), "Capítulo 2") != null);
        a.onBackPressed();
        ShadowLooper.idleMainLooper();
        assertNotNull(text(root(a), "Your books"));
        assertFalse("still in the app", a.isFinishing());
    }

    @Test public void largeTextShowsEveryTool() {
        android.content.res.Configuration c = new android.content.res.Configuration(app.getResources().getConfiguration());
        c.fontScale = 1.6f;
        android.content.Context big = new android.view.ContextThemeWrapper(app.createConfigurationContext(c), android.R.style.Theme_DeviceDefault);
        List<View> ts = new ArrayList<>();
        for (int i = 0; i < 8; i++) ts.add(Kit.tool(big, R.drawable.ic_q_text, "Tool " + i, null, null, v -> { }));
        View g = Kit.tools(big, 4, ts);
        g.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        for (View t : ts) assertTrue("as high as the first one", t.getMeasuredHeight() > 20);
    }
}
