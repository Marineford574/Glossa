package com.batchmine.pocket;

import android.app.Activity;
import android.text.Layout;
import android.text.Spanned;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** What lies under the word card (28 Dec 2026): a page whose words can be tapped while the card is open, and which keeps the tapped line in view above it. */
final class UnderCard {
    private UnderCard() { }

    /** The Reader and the Player. */
    interface Page {
        /** The small card covers the screen from TOP (pixels from the top of the screen) down; -1: it is gone. */
        void covered(int top);
        /** A finger touched a word at Y while the card was open. */
        void tappedAt(float y);
    }

    /** What is at a point: a word to tap (OPEN), or something that is no word and hides what lies behind it (OPEN is null). */
    private static final class Hit { final Runnable open; Hit(Runnable r) { open = r; } }

    /** The word at X, Y of the screen, ready to be tapped, or null. */
    static Runnable word(Activity a, float x, float y) {
        Hit h = at(a.getWindow().getDecorView(), x, y);
        return h == null ? null : h.open;
    }

    private static Hit at(View v, float x, float y) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() == 0f) return null;
        int[] p = new int[2];
        v.getLocationOnScreen(p);
        if (x < p[0] || y < p[1] || x >= p[0] + v.getWidth() * v.getScaleX() || y >= p[1] + v.getHeight() * v.getScaleY()) return null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) { Hit h = at(g.getChildAt(i), x, y); if (h != null) return h; }      // the one drawn last lies on top
        }
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            Colourer.WordSpan w = word(t, (x - p[0]) / v.getScaleX(), (y - p[1]) / v.getScaleY());
            if (w != null) return new Hit(() -> w.onClick(t));
        }
        return v.isClickable() ? new Hit(null) : null;
    }

    private static Colourer.WordSpan word(TextView t, float x, float y) {
        Layout l = t.getLayout();
        if (l == null || !(t.getText() instanceof Spanned)) return null;
        float lx = x - t.getTotalPaddingLeft() + t.getScrollX();
        int ly = Math.round(y) - t.getTotalPaddingTop() + t.getScrollY();
        if (ly < 0 || ly >= l.getHeight()) return null;
        int line = l.getLineForVertical(ly);
        if (lx < l.getLineLeft(line) || lx > l.getLineRight(line)) return null;
        int at = l.getOffsetForHorizontal(line, lx);
        Colourer.WordSpan[] ws = ((Spanned) t.getText()).getSpans(at, at, Colourer.WordSpan.class);
        return ws.length == 0 ? null : ws[0];
    }
}
