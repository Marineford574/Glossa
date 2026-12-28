package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;

/** The sign a button's words begin with (▶ ↓ + ✓ ✎) drawn as one of the app's icons (27 Dec 2026): as letters they came from whatever font the phone
 *  has for them, each of another size and height. The words stay as they are for the screen reader and the guides. */
final class IconSpan extends ReplacementSpan {
    private static final String SIGNS = "▶↓+✓✎";
    private static final int[] ICONS = {R.drawable.ic_pl_play, R.drawable.ic_mn_down, R.drawable.ic_q_add, R.drawable.ic_mn_check, R.drawable.ic_mn_edit};

    private final Drawable icon;
    private final boolean alone;

    private IconSpan(Drawable icon, boolean alone) { this.icon = icon; this.alone = alone; }

    static CharSequence of(Context c, CharSequence s) {
        if (s == null || s.length() == 0 || s instanceof Spanned) return s;
        int k = SIGNS.indexOf(s.charAt(0)), to = 1;
        while (to < s.length() && s.charAt(to) == ' ') to++;
        if (k < 0 || to == 1 && s.length() > 1) return s;
        Drawable d = c.getDrawable(ICONS[k]);
        if (d == null) return s;
        SpannableString out = new SpannableString(s);
        out.setSpan(new IconSpan(d.mutate(), s.length() == to), 0, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return out;
    }

    private static int side(Paint p) { return Math.round(p.getTextSize() * 1.3f); }

    @Override public int getSize(Paint p, CharSequence s, int from, int to, Paint.FontMetricsInt m) {
        if (m != null) p.getFontMetricsInt(m);
        return side(p) + (alone ? 0 : Math.round(p.getTextSize() * 0.45f));
    }

    @Override public void draw(Canvas c, CharSequence s, int from, int to, float x, int top, int y, int bottom, Paint p) {
        Paint.FontMetricsInt m = p.getFontMetricsInt();
        int a = side(p), mid = y + (m.ascent + m.descent) / 2;
        icon.setColorFilter(p.getColor(), PorterDuff.Mode.SRC_IN);
        icon.setBounds(Math.round(x), mid - a / 2, Math.round(x) + a, mid - a / 2 + a);
        icon.draw(c);
    }
}
