package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;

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

/** Latin by chapter and "Correct my writing". */
@RunWith(RobolectricTestRunner.class)
public class StudyMoreTest {
    private App app;
    private FakePc pc;

    @Before public void setUp() throws Exception {
        app = App.get();
        Grammar.forgetForTest();
        PcMore.keep("latin_points", new java.util.LinkedHashMap<>());
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/grammar?lang=la")) return FakePc.text("{\"points\":[{\"id\":\"p1\",\"order\":1,\"chapter_title\":\"Imperium Rōmānum\"},{\"id\":\"p3\",\"order\":3,\"chapter_title\":\"Puer improbus\"}]}");
            if (path.startsWith("/api/speak/turn")) return FakePc.text(body.contains("habe gestern") ? "{\"reply\":\"Und dann?\",\"corrected\":\"Ich bin gestern gegangen.\",\"notes\":[\"gehen takes sein\"]}" : "{\"reply\":\"Schön!\",\"corrected\":\"\",\"notes\":[]}");
            if (path.equals("/api/grammar/write")) return FakePc.text("{\"tasks\":[{\"id\":\"dat\",\"name\":\"The dative\",\"task\":\"To whom do you give a book?\"}]}");
            if (path.equals("/api/grammar/write/check")) return FakePc.text("{\"ok\":true,\"used\":true,\"corrected\":\"Ich gebe dem Mann ein Buch.\",\"notes\":[]}");
            return null;
        });
        app.prefs().edit().putString("pc_link", pc.link()).putString("grammar_la", "{\"points\":[{\"id\":\"p1\",\"name\":\"est / sunt\",\"level\":\"cap. I\",\"explain\":\"one is, many are\"},{\"id\":\"p3\",\"name\":\"Accusative\",\"level\":\"cap. III\",\"explain\":\"the object\"}]}").commit();
    }

    @After public void tearDown() throws Exception { pc.close(); Grammar.forgetForTest(); PcMore.keep("latin_points", new java.util.LinkedHashMap<>()); app.prefs().edit().clear().commit(); }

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

    private MainActivity main(String lang) {
        app.prefs().edit().putString("lang", lang).commit();
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        ShadowLooper.idleMainLooper();
        return a;
    }

    @Test public void latinFromTheFirstChapter() throws Exception {
        MainActivity a = main("la");
        LatinPath.open(a);
        until("the titles came", () -> text("Puer improbus") != null);
        assertNotNull(text("0 of 35"));
        tap("Start with chapter I");
        assertEquals(1, LatinPath.at());
        assertNotNull(text("New here: nominative"));
        assertNotNull(text("est / sunt"));
        tap("Learn the new one");
        assertEquals("learning", Grammar.status("la", Grammar.points("la").get(0)));
        tap("Done: on to chapter II");
        assertEquals(2, LatinPath.at());
        assertTrue(LatinPath.done().contains("1"));
        assertNotNull(text("New here: genitive"));
        tap("Practise the new endings");
        assertNotNull(text("1 of 12"));
        LatinPath.done(1, false);
        assertEquals("the tick is off: back to it", 1, LatinPath.at());
    }

    @Test public void theChapterInYourBook() {
        Book b = new Book();
        for (String s : new String[]{"Praefatio", "Capitulum I", "CAP. II", "III. PVER IMPROBVS", "Dominus et servī", "Capitulum XIV"}) b.chapters.add(new Book.Chapter(s));
        assertEquals(1, LatinPath.place(b, 1, "Imperium Rōmānum"));
        assertEquals(2, LatinPath.place(b, 2, ""));
        assertEquals(3, LatinPath.place(b, 3, "Puer improbus"));
        assertEquals(4, LatinPath.place(b, 4, "Dominus et servī"));
        assertEquals(5, LatinPath.place(b, 14, ""));
        assertEquals(-1, LatinPath.place(b, 5, "Vīlla et hortus"));
    }

    @Test public void yourTextIsCorrected() throws Exception {
        MainActivity a = main("de");
        Writing.open(a);
        EditText in = null;
        for (TextView t : texts(page())) if (t instanceof EditText) in = (EditText) t;
        in.setText("Ich habe gestern gegangen.\nEs war schön.");
        assertNotNull(text("7 words"));
        tap("Correct it");
        until("both parts are back", () -> Writing.kept("de").size() == 1 && text("Right") != null && in(page()).isEmpty());
        assertNotNull(text("Ich habe bin gestern gegangen."));                        // yours struck through, the right one after it
        assertNotNull(text("gehen takes sein"));
        assertNotNull(text("Schön!"));
        assertEquals("", app.prefs().getString("write_draft_de", ""));
        ShadowDialog.getLatestDialog().dismiss();
        assertEquals(2, Json.arr(Json.obj(Writing.kept("de").get(0)).get("parts")).size());
    }

    private static String in(View v) { for (TextView t : texts(v)) if (t instanceof EditText) return t.getText().toString(); return "?"; }

    @Test public void aTaskWithYourGrammar() throws Exception {
        MainActivity a = main("de");
        Writing.open(a);
        tap("A task with my grammar");
        until("the task is there", () -> text("To whom do you give") != null);
        for (TextView t : texts(page())) if (t instanceof EditText) t.setText("Ich gebe dem Mann ein Buch.");
        tap("Correct it");
        until("it is judged", () -> text("All of it is right") != null);
        assertTrue(pc.asked.stream().anyMatch(s -> s.startsWith("/api/grammar/write/check") && s.contains("\"id\":\"dat\"")));
        ShadowDialog.getLatestDialog().dismiss();
    }

    @Test public void withoutThePcTheDraftStays() {
        app.prefs().edit().remove("pc_link").commit();
        MainActivity a = main("de");
        Writing.open(a);
        for (TextView t : texts(page())) if (t instanceof EditText) t.setText("Hallo");
        tap("Correct it");
        assertNotNull(text(AiLink.NOBODY));                       // (29 Dec 2026: a Claude key on the phone does it too)
        ShadowDialog.getLatestDialog().dismiss();
        assertEquals("Hallo", app.prefs().getString("write_draft_de", ""));
    }
}
