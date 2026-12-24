package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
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
import java.util.concurrent.TimeUnit;

/** A book on the screen: turning pages by the edge and the volume keys, page colours, find, bookmarks. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)      // real lines of text
public class ReaderPageTest {
    private ActivityController<Reader> c;
    private Reader r;
    private ListView list;

    @Before public void setUp() throws Exception {
        App.get().prefs().edit().clear().putString("rd_english", "off").putString("rd_warm", "off").commit();
        Book b = new Book();
        b.id = "phtest"; b.title = "Prova"; b.lang = "it";
        for (int k = 0; k < 2; k++) {
            Book.Chapter ch = new Book.Chapter("Capitolo " + (k + 1));
            for (int i = 0; i < 60; i++) ch.paras.add("Paragrafo " + i + " del capitolo " + (k + 1) + ". " + "Una frase qualunque che riempie la riga e va avanti ancora un poco. ".repeat(3) + (i == 40 ? "Qui c'è l'unico Perché." : ""));
            b.chapters.add(ch);
        }
        b.write(new File(App.get().dir("books"), "phtest.json"));
        open();
    }

    private void open() throws Exception {
        c = Robolectric.buildActivity(Reader.class, new Intent().putExtra("id", "phtest")).setup().visible();
        r = c.get();
        java.lang.reflect.Field f = Reader.class.getDeclaredField("list");
        f.setAccessible(true);
        list = (ListView) f.get(r);
        idle();
    }

    @After public void close() { c.pause().stop().destroy(); }

    private static void idle() { ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS); }

    private void key(int k) { r.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, k)); r.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, k)); idle(); }

    private void tap(float x, float y) {
        long t = android.os.SystemClock.uptimeMillis();
        for (int a : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) { MotionEvent e = MotionEvent.obtain(t, t + 30, a, x, y, 0); r.dispatchTouchEvent(e); e.recycle(); }
        idle();
    }

    private int place() { return list.getFirstVisiblePosition() * 100000 - list.getChildAt(0).getTop(); }

    private static View described(View v, String what) {
        if (what.contentEquals(String.valueOf(v.getContentDescription()))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View x = described(((ViewGroup) v).getChildAt(i), what); if (x != null) return x; }
        return null;
    }

    private static <T extends View> T first(View v, Class<T> k) {
        if (k.isInstance(v)) return k.cast(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { T x = first(((ViewGroup) v).getChildAt(i), k); if (x != null) return x; }
        return null;
    }

    private static TextView says(View v, String part) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(part)) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView x = says(((ViewGroup) v).getChildAt(i), part); if (x != null) return x; }
        return null;
    }

    @Test public void theVolumeKeysTurnThePageAndBack() {
        int a = place();
        key(KeyEvent.KEYCODE_VOLUME_DOWN);
        int b = place();
        assertTrue(a + " -> " + b, b > a);
        key(KeyEvent.KEYCODE_VOLUME_DOWN);
        assertTrue(place() > b);
        key(KeyEvent.KEYCODE_VOLUME_UP);
        key(KeyEvent.KEYCODE_VOLUME_UP);
        key(KeyEvent.KEYCODE_VOLUME_UP);
        assertEquals(0, list.getFirstVisiblePosition());
    }

    @Test public void noLineIsLeftOutWhenThePageTurns() throws Exception {
        for (int turn = 0; turn < 6; turn++) {
            java.lang.reflect.Method m = Reader.class.getDeclaredMethod("seeBottom");
            m.setAccessible(true);
            int bottom = (Integer) m.invoke(r), para = -1, line = -1;              // the last line that stands whole on the screen
            for (int i = 0; i < list.getChildCount(); i++) {
                TextView t = (TextView) list.getChildAt(i);
                for (int k = 0; k < t.getLayout().getLineCount(); k++) if (t.getTop() + t.getTotalPaddingTop() + t.getLayout().getLineBottom(k) <= bottom) { para = list.getFirstVisiblePosition() + i; line = k; }
            }
            key(KeyEvent.KEYCODE_VOLUME_DOWN);
            int p = -1, l = -1;                                                       // the first one now
            for (int i = 0; i < list.getChildCount() && p < 0; i++) {
                TextView t = (TextView) list.getChildAt(i);
                for (int k = 0; k < t.getLayout().getLineCount() && p < 0; k++) if (t.getTop() + t.getTotalPaddingTop() + t.getLayout().getLineTop(k) >= 0) { p = list.getFirstVisiblePosition() + i; l = k; }
            }
            assertTrue("turn " + turn + ": " + para + "/" + line + " then " + p + "/" + l, p == para && l == line + 1 || p == para + 1 && l == 0);
        }
    }

    @Test public void theKeysStayForTheSoundWhenSwitchedOff() {
        App.get().prefs().edit().putBoolean(Turner.KEYS, false).commit();
        int a = place();
        key(KeyEvent.KEYCODE_VOLUME_DOWN);
        assertEquals(a, place());
    }

    @Test public void atTheEndOfAChapterTheNextOneOpensAndBackGoesToItsEnd() {
        for (int i = 0; i < 80 && Reader.position("phtest")[0] == 0; i++) key(KeyEvent.KEYCODE_VOLUME_DOWN);
        assertEquals(1, Reader.position("phtest")[0]);
        assertEquals(0, list.getFirstVisiblePosition());
        key(KeyEvent.KEYCODE_VOLUME_UP);
        assertEquals(0, Reader.position("phtest")[0]);
        assertEquals("the end of the chapter before", 59, list.getLastVisiblePosition());
    }

    @Test public void aTapAtTheEdgeTurnsAndInTheMiddleDoesNot() {
        int a = place(), y = list.getHeight() / 2;
        tap(list.getWidth() - 3, y);
        int b = place();
        assertTrue(b > a);
        assertNull("no word opened", ShadowDialog.getLatestDialog());
        tap(list.getWidth() / 2f, y);
        assertEquals(b, place());
        tap(3, y);
        assertTrue(place() < b);
        App.get().prefs().edit().putBoolean(Turner.TAP, false).commit();
        b = place();
        tap(list.getWidth() - 3, y);
        assertEquals(b, place());
    }

    @Test public void thePageHasItsOwnColours() throws Exception {
        close();
        App.get().prefs().edit().putString("rd_paper", "sepia").putInt("rd_side", 3).putBoolean("rd_straight", true).commit();
        open();
        TextView t = (TextView) list.getChildAt(0);
        assertEquals(0xFFF6ECD6, ((ColorDrawable) list.getBackground()).getColor());
        assertEquals(0xFF4B3A28, t.getCurrentTextColor());
        assertEquals(Ui.dp(r, 42), t.getPaddingLeft());
        Colourer.WordSpan[] ws = ((android.text.Spanned) t.getText()).getSpans(0, 20, Colourer.WordSpan.class);
        for (int i = 0; i < 40 && ws.length == 0; i++) { Thread.sleep(50); idle(); ws = ((android.text.Spanned) ((TextView) list.getChildAt(0)).getText()).getSpans(0, 20, Colourer.WordSpan.class); }
        android.text.TextPaint p = new android.text.TextPaint();
        ws[0].updateDrawState(p);
        assertEquals("the words have the page's ink", 0xFF4B3A28, p.getColor());
    }

    @Test public void withStraightEdgesNoLineIsCutAndAWordStillOpens() throws Exception {
        close();
        App.get().prefs().edit().putBoolean("rd_straight", true).commit();
        open();
        TextView t = (TextView) list.getChildAt(0);
        assertNull("Android lines up the edges only without one", t.getMovementMethod());
        android.text.Layout l = t.getLayout();
        int at = l.getLineStart(1) + 3;
        tap(t.getLeft() + t.getTotalPaddingLeft() + l.getPrimaryHorizontal(at) + 1, t.getTop() + t.getTotalPaddingTop() + (l.getLineTop(1) + l.getLineBottom(1)) / 2f);
        assertNotNull("the word card", ShadowDialog.getLatestDialog());
    }

    @Test public void aBookmarkIsPutAndTakenOff() throws Exception {
        key(KeyEvent.KEYCODE_VOLUME_DOWN);
        View root = r.getWindow().getDecorView();
        described(root, "Bookmark this page").performClick();
        assertEquals(1, new PageMarks(Book.read(new File(App.get().dir("books"), "phtest.json"))).all().size());
        assertNotNull(described(root, "Take the bookmark off"));
        for (int i = 0; i < 4; i++) key(KeyEvent.KEYCODE_VOLUME_DOWN);
        assertNull("further on there is none", described(root, "Take the bookmark off"));
        for (int i = 0; i < 4; i++) key(KeyEvent.KEYCODE_VOLUME_UP);
        View on = described(root, "Take the bookmark off");
        assertNotNull("back on its page", on);
        on.performClick();
        assertEquals(0, new PageMarks(Book.read(new File(App.get().dir("books"), "phtest.json"))).all().size());
    }

    @Test public void findGoesToThePlaceWithoutAccents() throws Exception {
        View root = r.getWindow().getDecorView();
        described(root, "Find in the book").performClick();
        Dialog d = ShadowDialog.getLatestDialog();
        first(d.getWindow().getDecorView(), EditText.class).setText("perche");
        TextView hit = null;
        for (int i = 0; i < 60 && hit == null; i++) { Thread.sleep(50); idle(); hit = says(d.getWindow().getDecorView(), "l'unico Perché"); }
        assertNotNull(hit);
        hit.performClick();
        idle();
        assertFalse(d.isShowing());
        assertTrue(list.getFirstVisiblePosition() <= 40 && list.getLastVisiblePosition() >= 40);
        assertNotNull(says(root, "1 of 2"));
        described(root, "The next place").performClick();
        idle();
        assertEquals(1, Reader.position("phtest")[0]);
        r.onBackPressed();
        assertFalse("Back ends the finding first", r.isFinishing());
        assertNull(described(root, "The next place").isShown() ? "" : null);
    }
}
