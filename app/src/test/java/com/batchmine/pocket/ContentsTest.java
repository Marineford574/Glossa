package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.function.BooleanSupplier;

/** The table of contents and the word counts, in the Reader and on the book's page, with a book that was stored before the app knew the names of its chapters. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
public class ContentsTest {
    private static final String TEXT = "Der alte Müller ging am Abend langsam durch das stille Dorf, und der Wind kam vom großen Fluss herüber.";       // 19 words
    private App app;

    @Before public void setUp() throws Exception {
        app = App.get();
        for (File f : app.dir("books").listFiles()) assertTrue(f.delete());
        app.prefs().edit().clear().putString("lang", "de").putString("rd_english", "off").putString("rd_warm", "off").putBoolean("auto_update", false).putBoolean("auto_sync", false).commit();
        ReadLib.reset();
        Book b = new Book();
        b.id = "ph9"; b.title = "Das Tal"; b.lang = "de";
        add(b, "Introduction", "This is the story of a man who lived in the valley, and of the people that he met there.");      // 20, English
        add(b, "ERSTES KAPITEL", "ERSTER TEIL", "DAS TAL", "ERSTES KAPITEL", "DER ABEND", TEXT, TEXT);          // 46
        add(b, "ZWEITES KAPITEL", "ZWEITES KAPITEL", "DER FLUSS", TEXT, TEXT, "ZWEITER TEIL", "DER WALD");      // 46
        add(b, "ERSTES KAPITEL", "ERSTES KAPITEL", "DER MÜLLER", TEXT, TEXT);                                    // 42
        b.write(new File(app.dir("books"), "ph9.json"));
    }

    private static void add(Book b, String title, String... paras) { Book.Chapter c = new Book.Chapter(title); c.paras.addAll(java.util.Arrays.asList(paras)); b.chapters.add(c); }

    private static void until(String what, BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 250 && !ok.getAsBoolean(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue(what, ok.getAsBoolean());
    }

    private static TextView says(View v, String part) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(part)) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView x = says(((ViewGroup) v).getChildAt(i), part); if (x != null) return x; }
        return null;
    }

    private static View dialog() { return ShadowDialog.getLatestDialog().getWindow().getDecorView(); }

    private static void tap(View v) { while (!v.hasOnClickListeners()) v = (View) v.getParent(); v.performClick(); ShadowLooper.idleMainLooper(); }

    @Test public void theReaderNamesChaptersAndPartsAndCountsWords() throws Exception {
        app.prefs().edit().putInt("rc_ph9", 2).putInt("rp_ph9", 0).putBoolean("rd_wordfoot", true).commit();
        Reader r = Robolectric.buildActivity(Reader.class, new Intent().putExtra("id", "ph9")).setup().visible().get();
        View root = r.getWindow().getDecorView();
        until("words read under the page", () -> says(root, "46 / 134 words") != null);
        tap(says(root, "Zweites Kapitel: Der Fluss"));
        View d = dialog();
        assertNotNull(says(d, "46 of 134 words read"));
        assertNotNull(says(d, "ERSTER TEIL: DAS TAL"));
        assertNotNull(says(d, "Erstes Kapitel: Der Abend"));
        assertNotNull(says(d, "ZWEITER TEIL: DER WALD"));
        assertNotNull(says(d, "42 words"));
        tap(says(d, "Erstes Kapitel: Der Müller"));
        until("the chapter that was tapped", () -> says(root, "Erstes Kapitel: Der Müller") != null);
        assertEquals("the text is as it was", "ERSTES KAPITEL", Book.read(new File(app.dir("books"), "ph9.json")).chapters.get(3).paras.get(0));
    }

    @Test public void theBooksPageSaysHowManyWordsItHasWithoutTheEnglishOnes() throws Exception {
        app.prefs().edit().putInt("rc_ph9", 2).putInt("rp_ph9", 0).putFloat("rf_ph9", 0.4f).putLong("rt_ph9", 1766000000000L).commit();
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent()).setup().visible().get();
        ShadowLooper.idleMainLooper();
        View page = ReadLib.book(a, MainActivity.bookList("de").get(0));
        until("the counts", () -> says(page, "words in the book") != null);
        assertNotNull(says(page, "134"));
        assertNotNull(says(page, "words read"));
        assertNotNull(says(page, "20 words in other languages"));
        assertNotNull(says(page, "ZWEITER TEIL: DER WALD"));
        a.bookContents(MainActivity.bookList("de").get(0));
        until("all the contents", () -> ShadowDialog.getLatestDialog() != null && says(dialog(), "Erstes Kapitel: Der Müller") != null);
        assertNull("no bare numbers left", says(dialog(), "ERSTES KAPITEL"));
    }
}
