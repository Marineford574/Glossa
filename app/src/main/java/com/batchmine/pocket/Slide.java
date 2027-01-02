package com.batchmine.pocket;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.TextView;

import com.batchmine.pocket.core.Phrase;

/** Hold a word and slide to the last one: the words between are looked up as one phrase (2 Jan 2027). Lifting the finger on the same word does
 *  what holding a word did before (the Player's card for the tray, the Reader's highlight). */
final class Slide implements View.OnTouchListener {
    interface Words { void open(int start, int end); }

    private final TextView t;
    private final View.OnTouchListener inner;
    private final Words words;
    private final Runnable lift;
    private final Mark mark = new Mark();
    private final Runnable hold = this::begin;
    private float x0, y0;
    private int[] from, now;
    private boolean passed;                                                    // this touch belongs to somebody else

    private Slide(TextView t, View.OnTouchListener inner, Runnable lift, Words words) { this.t = t; this.inner = inner; this.lift = lift; this.words = words; }

    /** INNER: the listener the text had, or null. LIFT: what holding one word does (null: it is looked up). WORDS: null = the words open their card. */
    static void on(TextView t, View.OnTouchListener inner, Runnable lift, Words words) { t.setOnTouchListener(new Slide(t, inner, lift, words)); }

    @Override public boolean onTouch(View v, MotionEvent e) {
        int what = e.getActionMasked();
        if (from != null) {
            if (what == MotionEvent.ACTION_MOVE) move(e.getX(), e.getY());
            else if (what == MotionEvent.ACTION_UP) end();
            else if (what == MotionEvent.ACTION_CANCEL || what == MotionEvent.ACTION_POINTER_DOWN) clear();
            if (what != MotionEvent.ACTION_DOWN) return true;
            clear();
        }
        if (what == MotionEvent.ACTION_DOWN) {
            x0 = e.getX(); y0 = e.getY(); passed = false;
            t.removeCallbacks(hold);
            t.postDelayed(hold, ViewConfiguration.getLongPressTimeout() - 20);                         // just before the text's own long press
        } else if (what != MotionEvent.ACTION_MOVE || far(e)) { t.removeCallbacks(hold); }
        if (passed) return true;
        boolean done = inner != null && inner.onTouch(v, e);
        if (done) t.removeCallbacks(hold);                                     // the first tap on a blurred line only shows it
        return done;
    }

    private boolean far(MotionEvent e) { return Math.hypot(e.getX() - x0, e.getY() - y0) > ViewConfiguration.get(t.getContext()).getScaledTouchSlop(); }

    private void begin() {
        int[] w = at(x0, y0, false);
        if (w == null || !t.isAttachedToWindow()) return;                      // beside the words: the text's own long press
        MotionEvent c = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, x0, y0, 0);
        if (inner != null) inner.onTouch(t, c);
        t.onTouchEvent(c);
        c.recycle();
        from = now = w;
        passed = true;
        if (t.getParent() != null) t.getParent().requestDisallowInterceptTouchEvent(true);              // the page stays where it is
        t.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        show();
    }

    private void move(float x, float y) {
        int[] w = at(x, y, true);
        if (w == null) return;
        int[] n = Phrase.between(from, w);
        if (n[0] == now[0] && n[1] == now[1]) return;
        now = n;
        show();
    }

    private void end() {
        int[] a = from, n = now;
        clear();
        if (n[0] == a[0] && n[1] == a[1] && lift != null) { lift.run(); return; }
        if (words != null) { words.open(n[0], n[1]); return; }
        Colourer.WordSpan w = first(n);
        if (w != null && w.cb != null) w.cb.tapped(Phrase.said(w.text, n), n[0], n[1], w.text);
    }

    private Colourer.WordSpan first(int[] n) {
        if (!(t.getText() instanceof Spanned)) return null;
        for (Colourer.WordSpan w : ((Spanned) t.getText()).getSpans(n[0], n[1], Colourer.WordSpan.class)) if (w.start == n[0]) return w;
        return null;
    }

    private void clear() { from = now = null; t.getOverlay().remove(mark); t.invalidate(); }

    private void show() {
        mark.path.reset();
        Layout l = t.getLayout();
        if (l == null) return;
        l.getSelectionPath(now[0], now[1], mark.path);
        mark.path.offset(t.getTotalPaddingLeft() - t.getScrollX(), t.getTotalPaddingTop() - t.getScrollY());
        mark.setBounds(0, 0, t.getWidth(), t.getHeight());
        t.getOverlay().remove(mark);
        t.getOverlay().add(mark);
        t.invalidate();
    }

    /** The word at X, Y; NEAR: the finger may be above, under or beside the text, or between two words. */
    private int[] at(float x, float y, boolean near) {
        Layout l = t.getLayout();
        if (l == null || !(t.getText() instanceof Spanned)) return null;
        Spanned s = (Spanned) t.getText();
        float lx = x - t.getTotalPaddingLeft() + t.getScrollX(), ly = y - t.getTotalPaddingTop() + t.getScrollY();
        if (!near && (ly < 0 || ly >= l.getHeight())) return null;
        int line = l.getLineForVertical(Math.round(Math.max(0, Math.min(l.getHeight() - 1, ly))));
        if (!near && (lx < l.getLineLeft(line) || lx > l.getLineRight(line))) return null;
        int off = l.getOffsetForHorizontal(line, lx);
        Class<? extends ClickableSpan> kind = words == null ? Colourer.WordSpan.class : ClickableSpan.class;
        int[] best = null;
        int far = Integer.MAX_VALUE;
        for (Object c : s.getSpans(l.getLineStart(line), l.getLineEnd(line), kind)) {
            int a = s.getSpanStart(c), z = s.getSpanEnd(c), d = off < a ? a - off : Math.max(0, off - z);
            if (d < far) { far = d; best = new int[]{a, z}; }
        }
        return near || far == 0 ? best : null;
    }

    /** The colour over the words, drawn on top so that the text itself is left alone. */
    private static final class Mark extends Drawable {
        final Path path = new Path();
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Mark() { p.setColor((Ui.ACCENT & 0xFFFFFF) | 0x66000000); }
        @Override public void draw(Canvas c) { c.drawPath(path, p); }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
