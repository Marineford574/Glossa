package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

/** The round flag of a language, drawn in code (as on the PC: Latin has the red SPQR banner, Ancient Greek the flag of Greece). A language without
 *  one gets its letters on a colour of its own. */
final class Flag extends Drawable {
    private final String lang;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    Flag(String lang) { this.lang = lang == null ? "" : lang; }

    /** A view with the flag, DP wide and high. Screen readers skip it: the name stands beside it. */
    static View view(Context c, String lang, int dp) {
        View v = new View(c);
        v.setBackground(new Flag(lang));
        v.setMinimumWidth(Ui.dp(c, dp));
        v.setMinimumHeight(Ui.dp(c, dp));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return v;
    }

    /** Stripes from the top ("h") or from the left ("v"), each with its colour and its share. */
    private static final String[][] STRIPES = {
            {"it", "v", "009246", "F1F2F1", "CE2B37"}, {"fr", "v", "0055A4", "FFFFFF", "EF4135"}, {"ro", "v", "002B7F", "FCD116", "CE1126"},
            {"de", "h", "1B1B1B", "DD0000", "FFCE00"}, {"nl", "h", "AE1C28", "FFFFFF", "21468B"}, {"ru", "h", "FFFFFF", "0039A6", "D52B1E"},
            {"hu", "h", "CD2A3E", "FFFFFF", "436F4D"}, {"bg", "h", "FFFFFF", "00966E", "D62612"}, {"hr", "h", "D8232A", "FFFFFF", "171796"},
            {"sk", "h", "FFFFFF", "0B4EA2", "EE1C25"}, {"sl", "h", "FFFFFF", "005DA4", "ED1C24"}, {"sr", "h", "C6363C", "0C4076", "FFFFFF"},
            {"es", "h", "AA151B", "F1BF00", "F1BF00", "AA151B"}, {"pl", "h", "FFFFFF", "DC143C"}, {"uk", "h", "0057B7", "FFD700"}};

    private static int c(String hex) { return 0xFF000000 | Integer.parseInt(hex, 16); }

    @Override public void draw(Canvas k) {
        RectF b = new RectF(getBounds());
        float d = Math.min(b.width(), b.height()), x = b.centerX() - d / 2, y = b.centerY() - d / 2;
        int save = k.save();
        Path round = new Path();
        round.addCircle(b.centerX(), b.centerY(), d / 2, Path.Direction.CW);
        k.clipPath(round);
        k.translate(x, y);
        k.scale(d / 100f, d / 100f);
        paint(k);
        k.restoreToCount(save);
        p.setStyle(Paint.Style.STROKE);                                          // a hair around it, so that a white stripe does not run into a light page
        p.setStrokeWidth(Math.max(1f, d / 40f));
        p.setColor(Ui.LIGHT ? 0x33000000 : 0x26FFFFFF);
        k.drawCircle(b.centerX(), b.centerY(), d / 2 - p.getStrokeWidth() / 2, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void rect(Canvas k, String hex, float l, float t, float r, float b) { p.setColor(c(hex)); k.drawRect(l, t, r, b, p); }
    private void circle(Canvas k, String hex, float x, float y, float r) { p.setColor(c(hex)); k.drawCircle(x, y, r, p); }

    private void letters(Canvas k, String s, String hex, float size) {
        p.setColor(c(hex));
        p.setTypeface(Ui.black());
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(size);
        k.drawText(s, 50, 50 - (p.ascent() + p.descent()) / 2, p);
    }

    /** A shield with its middle at x, y. */
    private void shield(Canvas k, String edge, String fill, float x, float y, float w, float h) {
        for (int i = 0; i < 2; i++) {
            float m = i == 0 ? 2.5f : 0;
            Path s = new Path();
            s.moveTo(x - w / 2 - m, y - h / 2 - m);
            s.lineTo(x + w / 2 + m, y - h / 2 - m);
            s.lineTo(x + w / 2 + m, y + h * 0.1f);
            s.quadTo(x + w / 2 + m, y + h * 0.4f, x, y + h / 2 + m);
            s.quadTo(x - w / 2 - m, y + h * 0.4f, x - w / 2 - m, y + h * 0.1f);
            s.close();
            p.setColor(c(i == 0 ? edge : fill));
            k.drawPath(s, p);
        }
    }

    private void paint(Canvas k) {
        for (String[] s : STRIPES) {
            if (!s[0].equals(lang)) continue;
            int n = s.length - 2;
            for (int i = 0; i < n; i++) {
                float a = 100f * i / n, z = 100f * (i + 1) / n + 0.5f;
                if ("v".equals(s[1])) rect(k, s[i + 2], a, 0, z, 100); else rect(k, s[i + 2], 0, a, 100, z);
            }
            arms(k);
            return;
        }
        switch (lang) {
            case "pt":
                rect(k, "046A38", 0, 0, 42, 100); rect(k, "DA291C", 42, 0, 100, 100);
                circle(k, "FFE900", 42, 50, 19);
                shield(k, "FFFFFF", "DA291C", 42, 50, 16, 20);
                shield(k, "FFFFFF", "FFFFFF", 42, 49, 7, 10);
                break;
            case "ja": rect(k, "FFFFFF", 0, 0, 100, 100); circle(k, "BC002D", 50, 50, 28); break;
            case "en": union(k); break;
            case "grc": case "el":
                rect(k, "FFFFFF", 0, 0, 100, 100);
                for (int i = 0; i < 9; i += 2) rect(k, "0D5EAF", 0, 100f * i / 9, 100, 100f * (i + 1) / 9);
                rect(k, "0D5EAF", 0, 0, 55.6f, 55.6f);
                rect(k, "FFFFFF", 22.2f, 0, 33.4f, 55.6f); rect(k, "FFFFFF", 0, 22.2f, 55.6f, 33.4f);
                break;
            case "la":
                rect(k, "8E1B1B", 0, 0, 100, 100);
                p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4); p.setColor(c("E0B04A"));
                k.drawCircle(50, 50, 42, p);
                p.setStyle(Paint.Style.FILL);
                letters(k, "SPQR", "F2C75C", 25);
                break;
            default:
                int hue = Math.floorMod(lang.hashCode() * 47, 360);
                p.setColor(android.graphics.Color.HSVToColor(new float[]{hue, 0.55f, 0.55f}));
                k.drawRect(0, 0, 100, 100, p);
                letters(k, lang.toUpperCase(java.util.Locale.ROOT), "FFFFFF", lang.length() > 2 ? 32 : 42);
        }
    }

    /** What stands on the stripes, in small: the coats of arms are only hinted at. */
    private void arms(Canvas k) {
        switch (lang) {
            case "es": shield(k, "8C1016", "C8442B", 36, 50, 14, 18); break;
            case "hr":
                shield(k, "D8232A", "FFFFFF", 50, 50, 30, 36);
                for (int r = 0; r < 4; r++) for (int q = 0; q < 5; q++) if ((r + q) % 2 == 0) rect(k, "D8232A", 35 + q * 6, 32 + r * 7, 41 + q * 6, 39 + r * 7);
                break;
            case "sk":
                shield(k, "FFFFFF", "EE1C25", 38, 50, 30, 38);
                rect(k, "FFFFFF", 36, 36, 40, 62); rect(k, "FFFFFF", 31, 41, 45, 45); rect(k, "FFFFFF", 29, 49, 47, 53);
                break;
            case "sl":
                shield(k, "ED1C24", "005DA4", 36, 34, 20, 24);
                Path m = new Path();
                m.moveTo(27, 42); m.lineTo(31, 34); m.lineTo(33, 37); m.lineTo(36, 29); m.lineTo(39, 37); m.lineTo(41, 34); m.lineTo(45, 42); m.close();
                p.setColor(0xFFFFFFFF);
                k.drawPath(m, p);
                break;
            default:
        }
    }

    private void union(Canvas k) {
        rect(k, "012169", 0, 0, 100, 100);
        p.setStyle(Paint.Style.STROKE);
        p.setColor(0xFFFFFFFF); p.setStrokeWidth(18);
        k.drawLine(0, 0, 100, 100, p); k.drawLine(100, 0, 0, 100, p);
        p.setColor(c("C8102E")); p.setStrokeWidth(7);
        k.drawLine(0, 0, 100, 100, p); k.drawLine(100, 0, 0, 100, p);
        p.setStyle(Paint.Style.FILL);
        rect(k, "FFFFFF", 36, 0, 64, 100); rect(k, "FFFFFF", 0, 36, 100, 64);
        rect(k, "C8102E", 42, 0, 58, 100); rect(k, "C8102E", 0, 42, 100, 58);
    }

    @Override public void setAlpha(int a) { p.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
