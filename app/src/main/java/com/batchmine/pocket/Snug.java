package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.text.Layout;
import android.widget.TextView;

/** The subtitle over the picture: only as wide as its longest line (a plain TextView takes the whole width as soon as its text wraps),
 *  with a dark box behind each line that ends where the words of that line end. */
final class Snug extends TextView {
    private final Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean box;

    Snug(Context c) { super(c); dark.setColor(0xAA000000); }

    void box(boolean on) { box = on; invalidate(); }

    /** The boxes of all lines as one shape, so that they are not darker where they touch. */
    Path shape() {
        Path all = new Path();
        Layout l = getLayout();
        if (l == null || getText().length() == 0) return all;
        float side = getPaddingLeft(), up = getPaddingTop(), r = Ui.dp(getContext(), 8), x = getTotalPaddingLeft(), y = getTotalPaddingTop();
        for (int i = 0; i < l.getLineCount(); i++) {
            if (l.getLineWidth(i) <= 0) continue;
            Path one = new Path();
            one.addRoundRect(x + l.getLineLeft(i) - side, y + l.getLineTop(i) - up, x + l.getLineRight(i) + side, y + l.getLineBottom(i) + up, r, r, Path.Direction.CW);
            all.op(one, Path.Op.UNION);
        }
        return all;
    }

    @Override protected void onDraw(Canvas c) {
        if (box) c.drawPath(shape(), dark);
        super.onDraw(c);
    }

    @Override protected void onMeasure(int ws, int hs) {
        super.onMeasure(ws, hs);
        Layout l = getLayout();
        if (l == null || l.getLineCount() < 2 || MeasureSpec.getMode(ws) == MeasureSpec.EXACTLY) return;
        float w = 0;
        for (int i = 0; i < l.getLineCount(); i++) w = Math.max(w, l.getLineWidth(i));
        int want = (int) Math.ceil(w) + 1 + getCompoundPaddingLeft() + getCompoundPaddingRight(), lines = l.getLineCount();
        if (want >= getMeasuredWidth()) return;
        super.onMeasure(MeasureSpec.makeMeasureSpec(want, MeasureSpec.EXACTLY), hs);
        if (getLineCount() != lines) super.onMeasure(ws, hs);          // it wrapped in another way: rather too wide than a line more
    }
}
