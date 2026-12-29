package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

/** Books with the same title lie in one stack on Read (29 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h820dp-port-xhdpi")
public class PileTest {
    private GuideDemo demo;

    @Before public void start() throws Exception {
        GuideDemo.moreDocs = "," + GuideDemo.doc("0000000000a1", "Gedichte", "Georg Heym", 80, 0) + "," + GuideDemo.doc("0000000000a2", "Gedichte", "Stefan George", 81, 0)
                + "," + GuideDemo.doc("0000000000a3", "gedichte ", "Georg Trakl", 82, 0) + "," + GuideDemo.doc("0000000000a4", "Gedichte", "Rilke", 83, 40);
        demo = new GuideDemo();
        demo.start();
        demo.settle(800);
        demo.main.toBook("none");                                                         // (Read)
        demo.settle(1200);
    }

    @After public void end() throws Exception { GuideDemo.moreDocs = ""; ReadLib.reset(); demo.close(); }

    private View root() { return demo.main.getWindow().getDecorView(); }

    static View with(View v, String says) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (says.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()) || v instanceof TextView && says.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View x = with(((ViewGroup) v).getChildAt(i), says); if (x != null) return x; }
        return null;
    }

    @Test public void theStackOpensAndABookOfIt() throws Exception {
        for (int view : new int[]{0, 2, 1}) {
            App.get().prefs().edit().putInt("lib_view", view).commit();
            demo.main.changed();
            demo.settle(800);
            View pile = with(root(), "Gedichte, 3 books");
            assertNotNull("view " + view, pile);
            assertNull("only inside", with(root(), "Gedichte, Georg Heym, you know 80% of its words, on the PC"));
            assertNotNull("the one being read stands for itself", with(root(), "Gedichte, Rilke, 41% read, you know 83% of its words, on the PC"));
            pile.performClick();
            demo.settle(500);
            Dialog d = ShadowDialog.getLatestDialog();
            View heym = with(d.getWindow().getDecorView(), "Gedichte, Georg Heym, you know 80% of its words, on the PC");
            assertNotNull(heym);
            if (view != 1) { d.dismiss(); continue; }
            heym.performClick();
            demo.settle(800);
            assertEquals(false, d.isShowing());
            assertNotNull("its page", ShadowDialog.getLatestDialog() != d ? ShadowDialog.getLatestDialog() : with(root(), "Georg Heym"));
        }
    }

    @Test public void oneByOneWhenTurnedOff() throws Exception {
        App.get().prefs().edit().putBoolean("lib_pile", false).commit();
        demo.main.changed();
        demo.settle(800);
        assertNull(with(root(), "Gedichte, 3 books"));
        assertNotNull(with(root(), "Gedichte, Georg Heym, you know 80% of its words, on the PC"));
    }

    /** The book you are in fills the top of Read; Watch and Listen take a colour, and keep the theme's letters. */
    @Test public void theTopsOfTheTabs() throws Exception {
        assertNotNull(with(root(), "Continue reading"));
        assertEquals("white on the picture", 0xFFDDE2EA, ((TextView) with(root(), "Read today 0 min · last 7 days 0 min")).getCurrentTextColor());
        for (String tab : new String[]{"Watch", "Listen"}) {
            with(root(), tab).performClick();
            demo.settle(600);
            assertEquals(tab, Ui.TEXT, ((TextView) with(root(), tab)).getCurrentTextColor());
        }
        demo.main.toBook("none");
        demo.settle(600);
        with(root(), "About it").performClick();
        demo.settle(600);
        assertEquals("books/book", demo.main.pageKey());
    }
}
