package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** A picture of a page: as wide as the view, pulled bigger with two fingers or a double tap, moved with one; a swipe to the side at its edge turns the page. */
final class Zoom extends View {
    private Bitmap pic;
    private float scale = 1, x, y;                          // scale 1 = the whole width
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG), mark = new Paint();
    private final Rect from = new Rect();
    private final RectF to = new RectF();
    private final ScaleGestureDetector pinch;
    private final GestureDetector move;
    private List<float[]> marks = new ArrayList<>();        // parts of the page (0–1): left, top, right, bottom
    java.util.function.IntConsumer turn = k -> { };
    Runnable tap = () -> { };

    Zoom(Context c, boolean dark) {
        super(c);
        if (dark) paint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{-0.86f, 0, 0, 0, 238, 0, -0.86f, 0, 0, 238, 0, 0, -0.86f, 0, 238, 0, 0, 0, 1, 0})));
        mark.setColor(0x66FFC400);
        setFocusable(true);
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) { zoom(scale * d.getScaleFactor(), d.getFocusX(), d.getFocusY()); return true; }
        });
        move = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) { x -= dx; y -= dy; hold(); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) { zoom(scale > 1.2f ? 1 : 2.2f, e.getX(), e.getY()); return true; }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) { tap.run(); return true; }
            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || Math.abs(vx) < 1.5f * Math.abs(vy) || Math.abs(b.getX() - a.getX()) < Ui.dp(c, 60)) return false;
                if (vx < 0 && x <= getWidth() - w() + 2) turn.accept(1);
                else if (vx > 0 && x >= -2) turn.accept(-1);
                return true;
            }
        });
    }

    private float w() { return getWidth() * scale; }
    private float h() { return pic == null ? 0 : w() * pic.getHeight() / pic.getWidth(); }

    float scale() { return scale; }

    void show(Bitmap b, List<float[]> found) {
        pic = b;
        marks = found;
        x = y = 0;
        if (!found.isEmpty()) y = Math.min(0, getHeight() / 3f - found.get(0)[1] * h());
        hold();
    }

    void zoom(float s, float cx, float cy) {
        float n = Math.max(1, Math.min(5, s)), k = n / scale;
        x = cx - (cx - x) * k;
        y = cy - (cy - y) * k;
        scale = n;
        hold();
    }

    /** The page stays in the view: no empty strip beside it, and a page lower than the view stands at the top. */
    private void hold() {
        x = Math.min(0, Math.max(getWidth() - w(), x));
        y = h() <= getHeight() ? (getHeight() - h()) / 2 : Math.min(0, Math.max(getHeight() - h(), y));
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { if (ow > 0) x = x * w / ow; hold(); }

    @Override public boolean onTouchEvent(MotionEvent e) {
        pinch.onTouchEvent(e);
        if (!pinch.isInProgress()) move.onTouchEvent(e);
        if (e.getActionMasked() == MotionEvent.ACTION_UP) performClick();
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }

    @Override protected void onDraw(Canvas c) {
        if (pic == null) return;
        from.set(0, 0, pic.getWidth(), pic.getHeight());
        to.set(x, y, x + w(), y + h());
        c.drawBitmap(pic, from, to, paint);
        for (float[] m : marks) c.drawRect(x + m[0] * w(), y + m[1] * h(), x + m[2] * w(), y + m[3] * h(), mark);
    }
}
