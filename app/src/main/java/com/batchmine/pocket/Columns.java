package com.batchmine.pocket;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A page of blocks under each other that stands in two columns where there is room, on a tablet or a phone held sideways (24 Dec 2026). The first
 * blocks go left, the rest right, so that both columns are about as long; a title stays with what is under it. A page that is (nearly) one block
 * stays one column, not wider than is good to read. On a phone held upright it is a plain column.
 */
class Columns extends LinearLayout {
    private static final int FROM = 720, GAP = 24, WIDEST = 720;

    private int cut = -1;                                                   // the first child of the right column; -1: one plain column
    private int colW;

    Columns(Context c) { super(c); setOrientation(VERTICAL); setClipChildren(false); setClipToPadding(false); }

    /** V is the title of what follows it. */
    static <T extends View> T head(T v) { v.setTag(R.id.head, true); return v; }

    /** V stands over both columns (only at the top of a page). */
    static <T extends View> T across(T v) { v.setTag(R.id.across, true); return v; }

    private static boolean isHead(View v) {
        return v.getTag(R.id.head) != null || v instanceof ViewGroup && ((ViewGroup) v).getChildCount() > 0 && ((ViewGroup) v).getChildAt(0).getTag(R.id.head) != null;
    }

    private int high(View v) { LayoutParams p = (LayoutParams) v.getLayoutParams(); return v.getVisibility() == GONE ? 0 : v.getMeasuredHeight() + p.topMargin + p.bottomMargin; }

    private void measure(View v, int wide) {
        if (v.getVisibility() == GONE) return;
        LayoutParams p = (LayoutParams) v.getLayoutParams();
        v.measure(getChildMeasureSpec(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), p.leftMargin + p.rightMargin, p.width),
                p.height > 0 ? MeasureSpec.makeMeasureSpec(p.height, MeasureSpec.EXACTLY) : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
    }

    @Override protected void onMeasure(int w, int h) {
        int full = MeasureSpec.getSize(w), wide = full - getPaddingLeft() - getPaddingRight(), n = getChildCount();
        cut = -1;
        if (MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED || full < Ui.dp(getContext(), FROM)) { super.onMeasure(w, h); return; }
        int top = 0, high = 0;
        while (top < n && getChildAt(top).getTag(R.id.across) != null) { measure(getChildAt(top), wide); high += high(getChildAt(top++)); }
        colW = (wide - Ui.dp(getContext(), GAP)) / 2;
        int all = 0;
        for (int i = top; i < n; i++) { measure(getChildAt(i), colW); all += high(getChildAt(i)); }
        // where the right column begins: both about as long, best in front of a title, never right after one
        int best = n, cost = all, sofar = 0, dear = Ui.dp(getContext(), 160);
        boolean under = false, afterHead = false;
        for (int i = top; i < n; i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            boolean head = isHead(v);
            boolean gap = v.getClass() == View.class && high(v) < Ui.dp(getContext(), 20);      // room between two blocks: not the top of a column
            if (sofar > 0 && !afterHead && !gap) {
                int c = Math.max(sofar, all - sofar) + (under && !head ? dear : 0) + (v instanceof TextView && !head ? dear : 0);
                if (c < cost) { cost = c; best = i; }
            }
            under |= head;
            afterHead = head || afterHead && high(v) == 0;
            sofar += high(v);
        }
        if (best < n) {
            int a = 0;
            for (int i = top; i < best; i++) a += high(getChildAt(i));
            if (Math.max(a, all - a) > 0.8f * all) best = n;                     // a line of text beside a long list is no second column
        }
        cut = best;
        if (best == n) {
            colW = Math.min(wide, Ui.dp(getContext(), WIDEST));
            all = 0;
            for (int i = top; i < n; i++) { measure(getChildAt(i), colW); all += high(getChildAt(i)); }
            high += all;
        } else {
            int a = 0;
            for (int i = top; i < best; i++) a += high(getChildAt(i));
            high += Math.max(a, all - a);
        }
        setMeasuredDimension(full, resolveSize(Math.max(high + getPaddingTop() + getPaddingBottom(), getSuggestedMinimumHeight()), h));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (cut < 0) { super.onLayout(changed, l, t, r, b); return; }
        int y = getPaddingTop(), start = y;
        boolean body = false;
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            boolean over = !body && v.getTag(R.id.across) != null;
            if (!over && !body) { body = true; start = y; }
            if (i == cut) y = start;
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = (LayoutParams) v.getLayoutParams();
            int x = getPaddingLeft() + p.leftMargin + (i >= cut ? colW + Ui.dp(getContext(), GAP) : 0);
            y += p.topMargin;
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
            y += v.getMeasuredHeight() + p.bottomMargin;
        }
    }
}
