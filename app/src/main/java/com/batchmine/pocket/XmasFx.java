package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** The Christmas themes' string of lights along the top and a little falling snow (the PC's mine_gui_xmas.js): over the screen, takes no touches,
 *  about 20 pictures a second and only while the screen is showing. Theme → Seasonal: lights and snow, only the lights, or neither. */
final class XmasFx extends View {
    private static final int[] COLS = {0xFFE5484D, 0xFFF2C230, 0xFF3FAE73, 0xFF4F8FF7, 0xFFFF8A3D};
    private static final int BULBS = 21, FLAKES = 26;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean snow;

    private XmasFx(Context c, boolean snow) {
        super(c);
        this.snow = snow;
        setClickable(false); setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** The layer for the theme now, or null when it has none (or it is turned off). */
    static XmasFx of(Context c) {
        String fx = App.get().prefs().getString("xmas_fx", "all");
        return !Ui.NOW.startsWith("christmas") || "none".equals(fx) ? null : new XmasFx(c, "all".equals(fx));
    }

    private static float rnd(int i, int n) { double x = Math.sin(i * 12.9898 + n * 78.233) * 43758.5453; return (float) (x - Math.floor(x)); }

    @Override protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight(), dp = Ui.dp(getContext(), 1);
        double t = android.os.SystemClock.uptimeMillis() / 1000.0;
        for (int i = 0; i < BULBS; i++) {
            float x = (i + .5f) * w / BULBS, y = 3 * dp + (i % 2) * 2 * dp;
            double glow = .55 + .45 * Math.sin(t * 2 * Math.PI / (1.6 + (i * 7 % 11) / 6.0) + i);
            p.setColor(COLS[i % COLS.length]);
            p.setAlpha((int) (60 * glow)); cv.drawCircle(x, y, 5.5f * dp, p);
            p.setAlpha((int) (110 + 145 * glow)); cv.drawCircle(x, y, 2.6f * dp, p);
        }
        if (snow) for (int i = 0; i < FLAKES; i++) {
            float dur = 11 + rnd(i, 4) * 14, f = (float) (((t + rnd(i, 5) * 25) % dur) / dur);
            p.setColor(Ui.LIGHT ? 0xFFB9C9DA : 0xFFFFFFFF);
            p.setAlpha((int) (255 * (.3f + rnd(i, 3) * .4f) * Math.min(1, (1 - f) * 5)));
            cv.drawCircle(rnd(i, 1) * w + (rnd(i, 6) - .5f) * 60 * dp * f, f * h, (1 + rnd(i, 2) * 1.8f) * dp, p);
        }
        if (isShown()) postInvalidateDelayed(50);
    }
}
