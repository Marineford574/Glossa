package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** The PC player's timeline (uosc): a dark strip, the part played a little lighter, a white line at the position, elapsed time inside at the left, time left inside at the right. */
final class Timeline extends View {
    interface Seek { void to(int ms); }

    private int max = 1, pos;
    private float dragX = -1;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Seek seek;
    private Runnable onDragStart;
    private Seek scrub;                                         // while the finger is down: the time under it (ms), -1 when it lifts
    private boolean slim;                                       // the thin blue bar of the new player (times are drawn beside it by the player)
    private java.util.function.IntConsumer shownTo;

    Timeline(Context c) {
        super(c);
        setContentDescription("Position");
    }

    /** The thin bar of the phone player's new look: a rounded grey track, the blue part played, a dot while the finger is on it. */
    Timeline slim(java.util.function.IntConsumer shown) { slim = true; shownTo = shown; return this; }

    /** Over the picture: the track is see-through white, whatever the theme. */
    Timeline over() { over = true; return this; }
    private boolean over;

    /** The stretch that plays round and round (ms), drawn on the track; -1: none. */
    void stretch(int from, int to) { if (from == loopA && to == loopB) return; loopA = from; loopB = to; invalidate(); }
    private int loopA = -1, loopB = -1;

    /** The picked words (Picks): where they are said (ms), and which have their card. */
    void marks(int[] ms, boolean[] made) { marks = ms; this.made = made; invalidate(); }
    private int[] marks = {};
    private boolean[] made = {};

    void onSeek(Seek s, Runnable start) { seek = s; onDragStart = start; }
    void onScrub(Seek s) { scrub = s; }
    boolean dragging() { return dragX >= 0; }
    void set(int posMs, int maxMs) { max = Math.max(1, maxMs); pos = Math.max(0, Math.min(max, posMs)); if (dragX < 0) invalidate(); }

    private int at(float x) { return (int) (Math.max(0, Math.min(1, x / Math.max(1, getWidth()))) * max); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                dragX = e.getX();
                if (onDragStart != null) onDragStart.run();
                if (scrub != null) scrub.to(at(dragX));
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE: dragX = e.getX(); if (scrub != null) scrub.to(at(dragX)); invalidate(); return true;
            case MotionEvent.ACTION_UP:
                int to = at(e.getX());
                dragX = -1;
                if (scrub != null) scrub.to(-1);
                pos = to;
                if (seek != null) seek.to(to);
                invalidate();
                return true;
            case MotionEvent.ACTION_CANCEL: dragX = -1; if (scrub != null) scrub.to(-1); invalidate(); return true;
        }
        return super.onTouchEvent(e);
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), d = getResources().getDisplayMetrics().density;
        int shown = dragX >= 0 ? at(dragX) : pos;
        float x = w * shown / (float) max;
        p.setStyle(Paint.Style.FILL);
        if (slim) {
            float th = 4 * d, cy = h / 2, pad = 2 * d;
            p.setShadowLayer(0, 0, 0, 0);
            p.setColor(over ? 0x59FFFFFF : Ui.mix(Ui.BG, Ui.TEXT, 0.16f));
            c.drawRoundRect(pad, cy - th / 2, w - pad, cy + th / 2, th / 2, th / 2, p);
            if (loopB > loopA && loopA >= 0) {
                p.setColor(0xFFF5C211);
                float a = pad + (w - 2 * pad) * loopA / max, b = pad + (w - 2 * pad) * loopB / max;
                c.drawRoundRect(a - 2 * d, cy - 7 * d, Math.max(b, a + 2 * d) + 2 * d, cy + 7 * d, 3 * d, 3 * d, p);
            }
            for (int k = 0; k < marks.length; k++) {
                float mx = pad + (w - 2 * pad) * Math.min(max, marks[k]) / max;
                p.setColor(made[k] ? Ui.GOOD : Picks.AMBER);
                c.drawRoundRect(mx - 1.5f * d, cy - 8 * d, mx + 1.5f * d, cy + 8 * d, 1.5f * d, 1.5f * d, p);
            }
            p.setColor(Ui.ACCENT);
            float xe = Math.max(pad, Math.min(w - pad, x));
            c.drawRoundRect(pad, cy - th / 2, xe, cy + th / 2, th / 2, th / 2, p);
            c.drawCircle(Math.max(6 * d, Math.min(w - 6 * d, xe)), cy, (dragX >= 0 ? 9 : 6) * d, p);
            if (shownTo != null) shownTo.accept(shown);
            return;
        }
        p.setColor(0xDB000000);
        c.drawRect(0, 0, w, h, p);
        p.setColor(0x24FFFFFF);
        c.drawRect(0, 0, x, h, p);
        p.setColor(0xFFFFFFFF);
        c.drawRect(Math.max(0, x - d), 0, x + d, h, p);
        p.setTextSize(13 * d);
        p.setFakeBoldText(true);
        p.setColor(0xFFFFFFFF);
        p.setShadowLayer(2 * d, 0, 0, 0xFF000000);
        float ty = h / 2 + 5 * d;
        p.setTextAlign(Paint.Align.LEFT);
        c.drawText(Ui.time(shown / 1000.0), 12 * d, ty, p);
        p.setTextAlign(Paint.Align.RIGHT);
        c.drawText("-" + Ui.time((max - shown) / 1000.0), w - 12 * d, ty, p);
    }
}
