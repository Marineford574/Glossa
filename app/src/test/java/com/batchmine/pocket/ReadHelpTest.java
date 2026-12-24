package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** The Reader's help: English sentence by sentence, the word list, stress marks. */
@RunWith(RobolectricTestRunner.class)
public class ReadHelpTest {
    private static final String P0 = "Era tardi. Il gatto dormiva sul tetto della casa. Nessuno lo vide.", P1 = "La volpe arrivò. Il gatto fuggì.";
    private App app;
    private FakePc pc;
    private boolean matched, old;
    private ActivityController<Reader> c;

    @Before public void setUp() throws Exception {
        app = App.get();
        matched = old = false;
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/pocket/parallel") && matched) return FakePc.text(path.contains("have=s1") ? "{\"stamp\":\"s1\"}"
                    : "{\"title\":\"The Cat\",\"pct\":81,\"stamp\":\"s1\",\"chars\":[" + (P0.length() + P1.length()) + "],\"chapters\":[{\"0\":[[0,10,\"It was late.\",1],[11,49,\"The cat slept on the roof.\",0]]}]}");
            if (path.equals("/api/pocket/sentran") && !old) return FakePc.text(body.contains("volpe") ? "{\"texts\":[\"The fox came.\",\"The cat fled.\"]}" : "{\"texts\":[\"Late it was.\",\"The cat was asleep.\",\"Nobody saw it.\"]}");
            if (path.equals("/api/ai/translate") && old) return FakePc.text("{\"text\":\"The whole paragraph.\"}");
            if (path.equals("/api/reader/meanings")) return FakePc.text("{\"gloss\":{\"gatto\":\"cat\"}}");
            if (path.equals("/api/reader/stressmap")) return FakePc.text("{\"maps\":[[[0,3,1,0],[5,6,0,1]],[]]}");
            return null;
        });
        for (String d : new String[]{"books", "english", "stress", "words"}) for (File f : app.dir(d).listFiles()) assertTrue(f.delete());
        app.forgetStores();
        app.prefs().edit().clear().putString("pc_link", pc.link()).putString("lang", "it").putBoolean("auto_update", false).putString("rd_warm", "off").commit();
    }

    @After public void tearDown() throws Exception { if (c != null) c.pause().stop().destroy(); pc.close(); }

    private Reader open(String lang) throws Exception {
        Book b = new Book();
        b.id = "pcabc"; b.lang = lang; b.title = "Il gatto";
        Book.Chapter ch = new Book.Chapter("Uno");
        ch.paras.add(P0); ch.paras.add(P1);
        b.chapters.add(ch);
        b.write(new File(app.dir("books"), "pcabc.json"));
        c = Robolectric.buildActivity(Reader.class, new Intent().putExtra("id", "pcabc")).setup();
        return c.get();
    }

    private static void until(BooleanSupplier done) throws Exception {
        for (int i = 0; i < 400 && !done.getAsBoolean(); i++) { Thread.sleep(10); ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.MILLISECONDS); }
        assertTrue("it did not happen in time", done.getAsBoolean());
    }

    private static View find(View v, Predicate<View> p) {
        if (p.test(v)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View f = find(((ViewGroup) v).getChildAt(i), p); if (f != null) return f; }
        return null;
    }

    private static TextView para(Reader r, int k) { return (TextView) find(r.getWindow().getDecorView(), v -> v instanceof Stress.Text && Integer.valueOf(k).equals(v.getTag())); }

    private static String text(Reader r, int k) { return para(r, k).getText().toString(); }

    /** Taps the piece of paragraph K that reads S. */
    private static void tap(Reader r, int k, String s) {
        TextView t = para(r, k);
        Spanned sp = (Spanned) t.getText();
        int at = sp.toString().lastIndexOf(s);
        assertTrue(s + " in " + sp, at >= 0);
        sp.getSpans(at + 1, at + 2, ClickableSpan.class)[0].onClick(t);
        ShadowLooper.idleMainLooper();
    }

    /** What is lit in paragraph K. */
    private static String lit(Reader r, int k) {
        Spanned s = (Spanned) para(r, k).getText();
        StringBuilder b = new StringBuilder();
        for (BackgroundColorSpan x : s.getSpans(0, s.length(), BackgroundColorSpan.class)) b.append(b.length() > 0 ? "|" : "").append(s.subSequence(s.getSpanStart(x), s.getSpanEnd(x)));
        return b.toString();
    }

    @Test public void theMatchedTranslationStandsBesideItsSentences() throws Exception {
        matched = true;
        Reader r = open("it");
        until(() -> app.dir("english").listFiles().length > 0 && text(r, 0).contains("EN"));
        ShadowLooper.idleMainLooper();
        tap(r, 0, "EN");
        until(() -> text(r, 0).contains("It was late. The cat slept on the roof."));
        tap(r, 0, "The cat slept");
        String l = lit(r, 0);
        assertTrue(l, l.contains("Il gatto dormiva sul tetto della casa.") && l.contains("The cat slept on the roof."));
        tap(r, 0, "The cat slept");
        assertEquals("", lit(r, 0));
        assertFalse(pc.asked.toString(), pc.asked.stream().anyMatch(x -> x.contains("sentran")));
        tap(r, 0, "hide");
        assertFalse(text(r, 0).contains("It was late"));
    }

    @Test public void aMatchForAnotherVersionOfTheBookIsNotUsed() throws Exception {
        Parallel p = new Parallel("pcabc");
        matched = true;
        Book b = new Book();
        b.id = "pcabc";
        Book.Chapter ch = new Book.Chapter("Uno");
        ch.paras.add(P0 + " Altro.");
        b.chapters.add(ch);
        p.refresh(b, () -> { throw new AssertionError("taken"); });
        until(() -> pc.asked.size() > 0);
        Thread.sleep(100);
        ShadowLooper.idleMainLooper();
        assertFalse(p.has());
    }

    @Test public void theComputerTranslatesSentenceBySentenceAndItStays() throws Exception {
        Reader r = open("it");
        until(() -> text(r, 1).contains("EN"));
        tap(r, 1, "EN");
        until(() -> text(r, 1).contains("The fox came. The cat fled."));
        tap(r, 1, "The cat fled");
        assertTrue(lit(r, 1), lit(r, 1).contains("Il gatto fuggì."));
        int asked = (int) pc.asked.stream().filter(x -> x.contains("sentran")).count();
        English again = new English("pcabc", "it");
        java.util.List<String> ps = java.util.Arrays.asList(P0, P1);
        assertEquals(2, again.bits(0, "Uno", ps, 1).size());
        assertEquals(1, asked);
        English.forget("pcabc");
        assertEquals(0, app.dir("english").listFiles().length);
        assertEquals("The cat fled.", English.part(again.bits(0, "Uno", ps, 1), 17, 32));
    }

    @Test public void anOlderPcTranslatesTheParagraph() throws Exception {
        old = true;
        Reader r = open("it");
        until(() -> text(r, 1).contains("EN"));
        tap(r, 1, "EN");
        until(() -> text(r, 1).contains("The whole paragraph."));
        assertEquals("", English.part(new English("pcabc", "it").bits(0, "Uno", java.util.Arrays.asList(P0, P1), 1), 17, 32));
    }

    @Test public void theWordListSavesAndMarksKnown() throws Exception {
        Reader r = open("it");
        app.store("it").markKnown(new java.util.HashSet<>(java.util.Arrays.asList("il", "la")));
        java.util.List<String> went = new java.util.ArrayList<>();
        WordList.show(r, "it", Book.read(new File(app.dir("books"), "pcabc.json")), 0, new Colourer("it"), (a, b, w) -> went.add(w), () -> { }, () -> { });
        View box = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        ListView lv = (ListView) find(box, v -> v instanceof ListView);
        assertNotNull(lv);
        until(() -> lv.getAdapter().getCount() > 5);
        box.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY));
        box.layout(0, 0, 1080, 2000);
        View first = lv.getAdapter().getView(0, null, lv);
        assertNotNull(find(first, v -> v instanceof TextView && "gatto".contentEquals(((TextView) v).getText())));
        until(() -> find(lv.getAdapter().getView(0, null, lv), v -> v instanceof TextView && "cat".contentEquals(((TextView) v).getText())) != null);
        ((CheckBox) find(first, v -> v instanceof CheckBox)).setChecked(true);
        find(box, v -> v instanceof TextView && ((TextView) v).getText().toString().equals("Save for cards (1)")).performClick();
        until(() -> app.store("it").saved().size() == 1);
        assertEquals("gatto", app.store("it").saved().get(0).get("word"));
        assertEquals("Il gatto fuggì.", app.store("it").saved().get(0).get("sentence"));
        ShadowLooper.idleMainLooper();
        int n = lv.getAdapter().getCount();
        until(() -> lv.getAdapter().getCount() < n || lv.getAdapter().getCount() == n && find(box, v -> v instanceof TextView && ((TextView) v).getText().toString().equals("Save for cards")) != null);
        ((CheckBox) find(lv.getAdapter().getView(0, null, lv), v -> v instanceof CheckBox)).setChecked(true);
        find(box, v -> v instanceof TextView && ((TextView) v).getText().toString().startsWith("I know these (")).performClick();
        assertEquals(3, app.store("it").knownCount());
    }

    @Test public void aSavedWordCanBeRemovedAgain() {
        for (String w : new String[]{"gatto", "volpe"}) {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("word", w); m.put("sentence", ""); m.put("t", 1.0);
            app.store("it").saveWord(m);
        }
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        View tab = find(a.getWindow().getDecorView(), v -> v instanceof TextView && "Words".contentEquals(((TextView) v).getText()));
        for (View v = tab; v != null; v = v.getParent() instanceof View ? (View) v.getParent() : null) if (v.hasOnClickListeners()) { v.performClick(); break; }
        ShadowLooper.idleMainLooper();
        View word = find(a.getWindow().getDecorView(), v -> v instanceof TextView && "gatto".contentEquals(((TextView) v).getText()));
        assertNotNull(word);
        for (View v = word; ; v = (View) v.getParent()) if (v.performLongClick()) break;
        ShadowLooper.idleMainLooper();
        View row = find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), v -> v instanceof TextView && ((TextView) v).getText().toString().startsWith("I know it"));
        for (View v = row; ; v = (View) v.getParent()) if (v.hasOnClickListeners()) { v.performClick(); break; }
        ShadowLooper.idleMainLooper();
        assertEquals(1, app.store("it").saved().size());
        assertTrue(app.store("it").isKnown("gatto"));
    }

    @Test public void stressMarksAreDrawnAndKept() throws Exception {
        app.prefs().edit().putString("lang", "bg").putBoolean("stress_bg", true).commit();
        Reader r = open("bg");
        File kept = new File(app.dir("stress"), "pcabc_0.json");
        until(kept::isFile);
        TextView t = para(r, 0);
        t.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        t.layout(0, 0, 1000, t.getMeasuredHeight());
        t.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(1000, t.getMeasuredHeight(), android.graphics.Bitmap.Config.ARGB_8888)));
        assertTrue("the text itself stays", text(r, 0).startsWith(P0));
        Stress s = new Stress("pcabc", "bg");
        boolean[] came = {false};
        app.prefs().edit().remove("pc_link").commit();
        s.open(0, java.util.Arrays.asList(P0, P1), () -> came[0] = true, w -> { throw new AssertionError(w); });
        until(() -> came[0]);
        assertEquals(2, s.of(P0).size());
        assertEquals(3, s.of(P0).get(0).at);
        new File(app.dir("stress"), "pcabc_x_0.json").createNewFile();                        // another book's
        Stress.forget("pcabc");
        assertEquals(1, app.dir("stress").listFiles().length);
        assertTrue(s.of(P0).get(0).sure && !s.of(P0).get(0).dots && !s.of(P0).get(1).sure && s.of(P0).get(1).dots);
    }
}
