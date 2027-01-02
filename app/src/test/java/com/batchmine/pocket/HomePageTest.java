package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.batchmine.pocket.core.GuideText;

import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

/** Home in its three looks, and the bar that flips between them until one is kept (28 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h820dp-port-xhdpi")
public class HomePageTest {
    private GuideDemo demo;

    @Before public void start() throws Exception { HomePage.forgetForTest(); demo = new GuideDemo(); demo.start(); demo.settle(1500); }
    @After public void end() throws Exception { demo.close(); }

    private View page() { return demo.main.getWindow().getDecorView(); }

    private static View with(View v, String says) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (says.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()) || v instanceof TextView && says.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View x = with(((ViewGroup) v).getChildAt(i), says); if (x != null) return x; }
        return null;
    }

    private View see(String says) { View v = with(page(), says); assertNotNull(HomePage.NAMES[HomePage.look()] + ": " + says, v); return v; }

    private void look(int i) throws Exception { HomePage.look(i); demo.main.changed(); demo.settle(1500); }

    @Test public void everyLookHasEverything() throws Exception {
        assertEquals("the page as it was, until another is tried", HomePage.LAYERS, HomePage.look());
        for (int i = 0; i < 3; i++) {
            look(i);
            assertEquals(i, HomePage.look());
            for (String s : new String[]{"Dark, Continue watching", "I have", "A line from your shows", "What to read next", "This week", "Lines without a card", "Words that keep coming up", "Momo", "Start"}) see(s);
            see("Look up a sentence: type or paste a sentence and tap a word");
            for (String s : new String[]{"44 lines to review", "2 sentences in the Mining queue", "2 cards in the tray"}) see(s);
            assertEquals("the rings of the goals are in the card of the day in the other two", i == 0, with(page(), "Your goals today") != null);
            see(i == 1 ? "Dark" : i == 2 ? "Tomorrow" : "Tomorrow · Ep 4");
        }
    }

    /** 29 Dec 2026: the user kept Layers; the others are chosen in Settings, and only Home changes with them. */
    @Test public void layersUnlessAnotherIsChosen() throws Exception {
        App.get().prefs().edit().putString("home_look", "tiles").commit();                 // (tried before one was kept)
        assertEquals(HomePage.LAYERS, HomePage.look());
        assertNull(with(page(), "Home page: Tiles"));
        look(HomePage.TILES);
        see("Words").performClick();
        demo.settle(500);
        see("Today");
        see("about 8 min");                                                              // the list, as before
    }

    @Test public void theLineOpensItsWord() throws Exception {
        for (int i = 0; i < 10 && with(page(), "A line from your shows") == null; i++) demo.settle(500);
        see("A line from your shows");
        // Another word each day: the demo has two, Brücke first, so the line depends on the date the test runs.
        see(System.currentTimeMillis() / 86400000L % 2 == 0 ? "Ich sehe den Mann auf der Brücke." : "Er wartet auf den Schlüssel.");
        View c = see("Hear the line");
        ((View) c.getParent()).performClick();
        demo.settle(500);
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
    }

    @Test public void theTilesAreAsHighAsTheirWords() throws Exception {
        look(HomePage.TILES);
        assertTrue(see("7 reviews in AnkiDroid").getHeight() < Ui.dp(demo.main, 220));
    }

    @Test public void thePictureGoesWithThePage() throws Exception {
        look(HomePage.PICTURE);
        TextView title = (TextView) see("Home");
        assertEquals(0xFFFFFFFF, title.getCurrentTextColor());
        see("Episodes").performClick();
        demo.settle(500);
        assertEquals("watch/series", demo.main.pageKey());
        assertEquals("the bar is itself again", Ui.TEXT, ((TextView) see("Watch")).getCurrentTextColor());
    }

    @Test public void whiteLettersCanBeReadOnEveryTile() {
        for (String[] t : Ui.THEMES) for (int c : new int[]{android.graphics.Color.parseColor(t[7]), Kit.LINES, Kit.ANKI, Kit.QUEUE, Kit.TRAY})
            assertTrue(t[0], 1.05f / (android.graphics.Color.luminance(HomePage.solid(c)) + 0.05f) >= 4.5f);
    }

    /** 29 Dec 2026: on the user's phone (Christmas Eve, a red accent) the chosen tab stood out 1.2 to 1. */
    @Test public void whatIsChosenStandsOutInEveryTheme() {
        for (String[] t : Ui.THEMES) for (String accent : new String[]{"", "#f43f5e", "#4f8ff7", "#2ee6c5"}) {
            App.get().prefs().edit().putString("theme", t[0]).putString("accent", accent).commit();
            Ui.load(App.get());
            String at = t[1] + " " + accent;
            assertTrue(at + " tab " + Ui.contrast(Ui.mark(), Ui.CARD), Ui.contrast(Ui.mark(), Ui.CARD) >= 1.9);
            assertTrue(at + " letters on a tint", Ui.contrast(Ui.legible(Ui.ACCENT, Ui.tintBox(Ui.ACCENT)), Ui.tintBox(Ui.ACCENT)) >= 4.0);
            if (!Ui.LIGHT) assertTrue(at + " veil " + Ui.contrast(Ui.mix(Ui.BG, Ui.TEXT, 0.18f), Ui.BG), Ui.contrast(Ui.mix(Ui.BG, Ui.TEXT, 0.18f), Ui.BG) >= 1.4);
            assertTrue(at + " its words", Ui.contrast(Ui.mark(), Ui.onMark()) >= 4.4);
            assertTrue(at + " button", Ui.contrast(Ui.tonal(), Ui.onTonal()) >= 4.4);
        }
    }

    /** 2 Jan 2027: the flakes lay on the words. */
    @Test public void snowFallsBehindThePage() throws Exception {
        App.get().prefs().edit().putString("theme", "christmas-dark").commit();
        Ui.load(App.get());
        ViewGroup all = (ViewGroup) ((ViewGroup) demo.start().findViewById(android.R.id.content)).getChildAt(0);
        List<Integer> at = new java.util.ArrayList<>();
        for (int i = 0; i < all.getChildCount(); i++) if (all.getChildAt(i) instanceof XmasFx) at.add(i);
        int page = 0;
        while (!(with(all.getChildAt(page), "Settings") != null)) page++;
        assertEquals(java.util.Arrays.asList(page - 1, page + 1), at);
    }

    @Test public void booksOfTheSameNameLookDifferent() {
        assertTrue(Covers.book("pc1", "Gedichte") != Covers.book("pc2", "Gedichte"));
    }

    @Test public void theGuideFitsTheOtherLooksToo() throws Exception {
        for (int look = 1; look < 3; look++) {
            demo.home();
            look(look);
            for (GuideText.Guide g : Guide.all()) if (g.id.equals("home")) Guide.go(demo.main, g);
            for (int i = 0; i < 50 && Guide.openForTest() == null; i++) demo.settle(200);
            Guide n = Guide.openForTest();
            assertNotNull(n);
            for (int i = 0; i < n.steps().size(); i++, n.next()) { demo.settle(100); assertTrue(HomePage.NAMES[look] + " " + i, n.steps().get(i).at.isEmpty() || !n.litForTest().isEmpty()); }
        }
    }
}
