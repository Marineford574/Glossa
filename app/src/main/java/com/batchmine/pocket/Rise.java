package com.batchmine.pocket;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;

/** The box of the word card (28 Dec 2026): small at first, as high as what it shows; dragged up it shows everything. While it is small the finger may pull
 *  anywhere on it, later only on the strip at its top (the meanings scroll). */
final class Rise extends LinearLayout {
    private final List<View> whole = new ArrayList<>(), brief = new ArrayList<>();
    private final int slop;
    private Window w;
    private int half, tall, smallH;
    private boolean small, dragging, fixed;
    private float x0, y0;
    private int h0;
    private boolean was;                                                   // small when the finger came down
    Runnable close = () -> { };
    java.util.function.Consumer<Boolean> turned = b -> { };                // small now, or not
    Runnable opened = () -> { };                                           // it shows everything now
    java.util.function.Consumer<Boolean> sized = b -> { };                 // it stands at a new size (true: a big one was chosen)

    Rise(Context c) { super(c); setOrientation(VERTICAL); slop = ViewConfiguration.get(c).getScaledTouchSlop(); }

    /** V is there only when the card is open wide / only while it is small. */
    <T extends View> T whole(T v) { whole.add(v); return v; }
    <T extends View> T brief(T v) { brief.add(v); return v; }

    boolean small() { return small; }

    /** FIXED: it stands beside the text and is never small. */
    void start(Window w, boolean small, boolean fixed, int half, int tall, int first) {
        this.w = w; this.half = half; this.tall = tall; this.fixed = fixed;
        this.small = !(small && !fixed);
        show(small && !fixed, first);
    }

    void open(boolean big) { show(false, big ? tall : half); }
    void shrink() { if (!fixed) show(true, 0); }

    private void show(boolean s, int height) {
        if (small && !s && getHeight() > 0) smallH = getHeight();
        small = s;
        for (View v : whole) v.setVisibility(s ? GONE : VISIBLE);
        for (View v : brief) v.setVisibility(s ? VISIBLE : GONE);
        w.setLayout(w.getAttributes().width, s ? ViewGroup.LayoutParams.WRAP_CONTENT : height);
        turned.accept(s);
        if (!s) opened.run();
    }

    private void down(MotionEvent e) { x0 = e.getRawX(); y0 = e.getRawY(); h0 = getHeight(); was = small; dragging = false; }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) down(e);
        if (!small || e.getActionMasked() != MotionEvent.ACTION_MOVE) return false;
        float dy = Math.abs(e.getRawY() - y0);
        return dy > slop && dy > Math.abs(e.getRawX() - x0);
    }

    @Override public boolean onTouchEvent(MotionEvent e) { return small || dragging ? drag(this, e) : super.onTouchEvent(e); }

    /** A finger on the strip at the top (or on the small card). */
    boolean drag(View on, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: down(e); return true;
            case MotionEvent.ACTION_MOVE: {
                int up = Math.round(y0 - e.getRawY());
                if (!dragging && Math.abs(up) <= slop) return true;
                dragging = true;
                if (small && up > 0) show(false, h0);
                w.setLayout(w.getAttributes().width, Math.max(1, Math.min(tall, h0 + up)));
                return true;
            }
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                if (!dragging) { if (e.getActionMasked() == MotionEvent.ACTION_UP && on != this) on.performClick(); return true; }
                dragging = false;
                settle(Math.max(1, Math.min(tall, h0 + Math.round(y0 - e.getRawY()))));
                return true;
            default: return true;
        }
    }

    private void settle(int h) {
        int step = Ui.dp(getContext(), 48);
        if (was) {
            if (h > h0 + step) { boolean big = h > (half + tall) / 2 || sizedBig; open(big); }
            else if (h < h0 - step) close.run();
            else show(true, 0);
            return;
        }
        if (h > (half + tall) / 2 || fixed && h > half) { open(true); sized.accept(true); }
        else if (h > half * 0.8f) { open(false); sized.accept(false); }
        else if (!fixed && h > Math.max(step, smallH / 2)) show(true, 0);
        else close.run();
    }

    boolean sizedBig;                                                      // the size it was left at the last time
}
