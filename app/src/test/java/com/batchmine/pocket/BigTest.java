package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.Insets;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Screens and text of other sizes: two columns and short lines on a tablet, the Reader's foot at double text size, the phone's bars at the edges. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BigTest {
    private static final String TABLET = "w1280dp-h800dp-land-mdpi", PHONE = "w360dp-h740dp-port-xhdpi";
    private ActivityController<?> c;

    @Before public void setUp() throws Exception {
        App.get().prefs().edit().clear().putString("rd_english", "off").commit();
        Book b = new Book();
        b.id = "bigtest"; b.title = "Prova"; b.lang = "it";
        Book.Chapter ch = new Book.Chapter("Uno");
        for (int i = 0; i < 40; i++) ch.paras.add("Paragrafo " + i + ". " + "Una frase qualunque che riempie la riga e va avanti ancora un poco. ".repeat(4));
        b.chapters.add(ch);
        b.write(new File(App.get().dir("books"), "bigtest.json"));
    }

    @After public void tearDown() { if (c != null) c.pause().stop().destroy(); RuntimeEnvironment.setFontScale(1f); }

    private Reader reader() {
        ActivityController<Reader> r = Robolectric.buildActivity(Reader.class, new Intent().putExtra("id", "bigtest")).setup().visible();
        c = r;
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS);
        return r.get();
    }

    private static Object get(Object o, String name) throws Exception { Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o); }

    private static View box(android.content.Context x, int high) { View v = new View(x); v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, high)); return v; }

    private static void lay(View v, int wide) {
        v.measure(View.MeasureSpec.makeMeasureSpec(wide, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        v.layout(0, 0, wide, v.getMeasuredHeight());
    }

    @Test @Config(qualifiers = TABLET) public void blocksStandInTwoColumns() {
        Columns l = new Columns(App.get());
        View top = Columns.across(box(App.get(), 50)), a = box(App.get(), 300), h = Columns.head(box(App.get(), 40)), b = box(App.get(), 200), gone = box(App.get(), 999);
        gone.setVisibility(View.GONE);
        for (View v : new View[]{top, a, gone, h, b}) l.addView(v);
        lay(l, 1000);
        assertEquals("over both", 1000, top.getWidth());
        assertEquals(50, a.getTop());
        assertEquals("the title begins the right column", 50, h.getTop());
        assertEquals("what is under a title stays with it", 90, b.getTop());
        assertTrue(h.getLeft() > a.getRight() && h.getLeft() == b.getLeft() && b.getRight() == 1000);
        assertEquals(350, l.getHeight());
        lay(l, 400);                                                       // no room: under each other
        assertEquals(350, h.getTop());
        assertEquals(400, b.getWidth());
        assertEquals(590, l.getHeight());
    }

    @Test @Config(qualifiers = TABLET) public void oneBlockIsNotDrawnOut() {
        Columns l = new Columns(App.get());
        View h = Columns.head(box(App.get(), 40)), b = box(App.get(), 500);
        l.addView(h); l.addView(b);
        lay(l, 1200);
        assertEquals("a title alone is no column", 40, b.getTop());
        assertEquals(720, b.getWidth());
        assertEquals(0, b.getLeft());
        View hint = box(App.get(), 30);
        l.addView(hint, 0);
        lay(l, 1200);
        assertEquals("a line of text beside a long block is no column either", 70, b.getTop());
    }

    @Test @Config(qualifiers = TABLET) public void linesStayShortOnATablet() throws Exception {
        ListView list = (ListView) get(reader(), "list");
        TextView t = longText(list);
        String line = t.getText().subSequence(0, t.getLayout().getLineEnd(0)).toString();
        assertTrue("letters on a line: " + line.length(), line.length() >= 45 && line.length() <= 85);
    }

    @Test @Config(qualifiers = TABLET) public void theWordCardStandsBesideTheText() throws Exception {
        Reader r = reader();
        ListView list = (ListView) get(r, "list");
        WordSheet.show(r, "it", "frase", null, null);
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        android.app.Dialog d = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        int card = d.getWindow().getAttributes().width;
        TextView t = longText(list);
        assertTrue("the text ends before the card", list.getTranslationX() + t.getWidth() - t.getPaddingRight() <= 1280 - card);
        assertTrue("and is still on the screen", list.getTranslationX() + t.getPaddingLeft() >= 0);
        d.dismiss();
        r.onWindowFocusChanged(true);
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(0f, list.getTranslationX(), 0.1f);
    }

    private static TextView longText(View v) {
        if (v instanceof TextView && ((TextView) v).getText().toString().startsWith("Paragrafo")) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView t = longText(((ViewGroup) v).getChildAt(i)); if (t != null) return t; }
        return null;
    }

    @Test @Config(qualifiers = PHONE) public void theFootIsOneLineEachAtDoubleTextSize() throws Exception {
        RuntimeEnvironment.setFontScale(2f);
        Reader r = reader();
        for (String f : new String[]{"posText", "unkText", "backBtn", "nextBtn"}) {
            TextView t = (TextView) get(r, f);
            assertEquals(f + ": " + t.getText(), 1, t.getLineCount());
            assertEquals(f + " is cut: " + t.getText(), 0, t.getLayout().getEllipsisCount(0));
        }
        assertEquals("Next", String.valueOf(((TextView) get(r, "nextBtn")).getContentDescription()));
    }

    @Test @SuppressWarnings("unchecked") public void highlightsAreReadOnce() throws Exception {
        Reader r = reader();
        Method m = Reader.class.getDeclaredMethod("highlightsIn", int.class, int.class);
        m.setAccessible(true);
        App.get().prefs().edit().putString("hl_bigtest", "[{\"c\":0,\"p\":2,\"text\":\"Una frase\"},{\"c\":1,\"p\":2,\"text\":\"altro\"},{\"c\":0,\"p\":2,\"text\":\"riga\"}]").commit();
        List<String> one = (List<String>) m.invoke(r, 0, 2);
        assertEquals(java.util.Arrays.asList("Una frase", "riga"), one);
        assertSame("not worked out again", one, m.invoke(r, 0, 2));
        assertTrue(((List<String>) m.invoke(r, 0, 3)).isEmpty());
        App.get().prefs().edit().putString("hl_bigtest", "[]").commit();
        assertTrue("a change is seen", ((List<String>) m.invoke(r, 0, 2)).isEmpty());
    }

    @Test public void nothingLiesUnderThePhonesBars() {
        ActivityController<MainActivity> a = Robolectric.buildActivity(MainActivity.class).setup().visible();
        c = a;
        View page = a.get().findViewById(android.R.id.content);
        page.dispatchApplyWindowInsets(new WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 60, 0, 0)).setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 48)).build());
        assertEquals(60, page.getPaddingTop());
        assertEquals(48, page.getPaddingBottom());
        page.dispatchApplyWindowInsets(new WindowInsets.Builder().setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 60, 0, 0)).setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 48))
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 700)).build());
        assertEquals("above the keyboard", 700, page.getPaddingBottom());
        page.dispatchApplyWindowInsets(new WindowInsets.Builder().build());
        assertEquals("and back", 0, page.getPaddingBottom() + page.getPaddingTop());
    }
}
