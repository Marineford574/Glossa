package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Your grammar books: from a point to the page, turning pages, contents, search, and a page again without the PC. */
@RunWith(RobolectricTestRunner.class)
public class GramBooksTest {
    private App app;
    private FakePc pc;

    @Before public void setUp() throws Exception {
        app = App.get();
        Grammar.forgetForTest();
        PcMore.ytForgetForTest();
        for (String k : new String[]{"refp_de_kon", "refbooks_de", "reftoc_hb", "refi_hb_170", "refi_hb_171", "refi_hb_40"}) PcMore.keep(k, new java.util.LinkedHashMap<>());
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        android.graphics.Bitmap.createBitmap(200, 300, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/refbooks/point?lang=de&id=kon")) return FakePc.text("{\"refs\":[{\"key\":\"hb\",\"short\":\"Helbig/Buscha\",\"n\":\"1.6\",\"t\":\"Modi des Verbs\",\"p\":170,\"to\":171,\"printed\":\"168\",\"printed_to\":\"169\"}]}");
            if (path.startsWith("/api/refbooks/page.png")) return png.toByteArray();
            if (path.startsWith("/api/refbooks/page?")) { int p = Integer.parseInt(path.replaceAll(".*&p=(\\d+).*", "$1")); return FakePc.text("{\"p\":" + p + ",\"pages\":656,\"printed\":\"" + (p - 2) + "\",\"sec\":{\"n\":\"1.6\",\"t\":\"Modi des Verbs\"},\"points\":[{\"id\":\"kon\"}],\"rects\":[[0.1,0.2,0.3,0.02]]}"); }
            if (path.startsWith("/api/refbooks/toc")) return FakePc.text("{\"toc\":[{\"n\":\"1\",\"t\":\"Das Verb\",\"p\":25,\"d\":0,\"printed\":\"23\"},{\"n\":\"1.6\",\"t\":\"Modi\",\"p\":170,\"d\":1,\"printed\":\"168\"},{\"n\":\"1.6.1.1\",\"t\":\"Indikativ\",\"p\":171,\"d\":3,\"printed\":\"169\"}]}");
            if (path.startsWith("/api/refbooks/search")) return FakePc.text("{\"hits\":[{\"key\":\"hb\",\"short\":\"Helbig/Buscha\",\"p\":40,\"printed\":\"38\",\"sec\":\"1.2 Tempora\",\"snip\":\"das [[Plusquamperfekt]] wird\"}]}");
            if (path.startsWith("/api/refbooks?lang=de")) return FakePc.text("{\"books\":[{\"key\":\"hb\",\"title\":\"Deutsche Grammatik\",\"short\":\"Helbig/Buscha\",\"pages\":656}]}");
            return null;
        });
        app.prefs().edit().clear().putString("lang", "de").putString("pc_link", pc.link()).putString("grammar_de", "{\"points\":[{\"id\":\"kon\",\"name\":\"Konjunktiv II\",\"level\":\"B1\",\"explain\":\"wishes\"}]}").commit();
        Storage.empty(app.dir("refpages"));
    }

    @After public void tearDown() throws Exception { pc.close(); Grammar.forgetForTest(); PcMore.ytForgetForTest(); Storage.empty(app.dir("refpages")); app.prefs().edit().clear().commit(); }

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

    private static View page() { return ShadowDialog.getLatestDialog().getWindow().getDecorView(); }

    private static TextView text(String start) { for (TextView t : texts(page())) if (t.getText().toString().startsWith(start)) return t; return null; }

    private static void tap(String start) {
        View v = text(start);
        assertNotNull(start + " in " + page(), v);
        while (v != null && !v.hasOnClickListeners()) v = (View) v.getParent();
        assertNotNull(start, v);
        v.performClick();
        ShadowLooper.idleMainLooper();
    }

    @Test public void fromThePointToThePageAndOn() throws Exception {
        android.app.Activity a = Robolectric.buildActivity(android.app.Activity.class).create().start().resume().get();
        Grammar.detail(a, "de", Grammar.points("de").get(0), null);
        until("the book is named", () -> text("Helbig/Buscha, pages 168–169") != null);
        tap("Helbig/Buscha, pages 168–169");
        until("the page is there", () -> text("Page 168") != null && GramBooks.file("hb", 170).isFile() && app.prefs().getInt("refat_hb", 0) == 170);
        assertNotNull("its section", text("1.6  Modi des Verbs"));
        assertNotNull("the point it treats", text("Konjunktiv II"));
        until("the next one is fetched ahead", () -> GramBooks.file("hb", 171).isFile());
        until("and the work is over", () -> !PcMore.raw("refi_hb_170").isEmpty());
        pc.close();                                                                                      // the PC goes off
        GramBooks.Page p = new GramBooks.Page(a, "hb", "Helbig/Buscha", 656);
        p.go(171, "");
        until("a page that was fetched opens without it", () -> app.prefs().getInt("refat_hb", 0) == 171);
        p.go(300, "");
        until("one that was not says so", () -> p.wait.getText().length() > 0 && !p.wait.getText().toString().startsWith("The PC draws"));
    }

    @Test public void contentsAndSearch() throws Exception {
        android.app.Activity a = Robolectric.buildActivity(android.app.Activity.class).create().start().resume().get();
        GramBooks.books(a, "de");
        until("the book", () -> text("Deutsche Grammatik") != null);
        tap("Deutsche Grammatik");
        until("a new book opens at its contents", () -> text("1  Das Verb") != null);
        assertEquals("deep sections only when you look for them", null, text("1.6.1.1"));
        for (TextView t : texts(page())) if (t instanceof EditText) t.setText("indik");
        assertNotNull(text("1.6.1.1  Indikativ"));
        GramBooks.books(a, "de");
        for (TextView t : texts(page())) if (t instanceof EditText) t.setText("plusquam");
        ShadowLooper.idleMainLooper(700, java.util.concurrent.TimeUnit.MILLISECONDS);
        until("found", () -> text("Helbig/Buscha, page 38") != null);
        assertEquals("das Plusquamperfekt wird", String.valueOf(text("das ").getText()));
        tap("Helbig/Buscha, page 38");
        until("the page opens", () -> text("Page 38") != null && app.prefs().getInt("refat_hb", 0) == 40);
        assertTrue("with the word marked", pc.asked.stream().anyMatch(x -> x.contains("&p=40&q=plusquam")));
        until("the one after it is fetched before the test ends", () -> GramBooks.file("hb", 41).isFile());
    }

    @Test public void zoomStaysOnThePage() {
        Zoom z = new Zoom(app, false);
        z.layout(0, 0, 400, 600);
        z.show(android.graphics.Bitmap.createBitmap(200, 300, android.graphics.Bitmap.Config.ARGB_8888), new ArrayList<>());
        z.zoom(9, 10, 10);
        assertEquals(5, z.scale(), 0.01);
        z.zoom(0.1f, 10, 10);
        assertEquals(1, z.scale(), 0.01);
    }
}
