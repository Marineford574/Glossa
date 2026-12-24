package com.batchmine.pocket;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.text.Layout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;
import java.util.Locale;

/** How a page of a book looks (24 Dec 2026): its paper, the room between the lines and at the sides, straight edges. Apart from the app's theme. */
final class PageLook {
    static final String[] PAPERS = {"app", "white", "sepia", "grey", "night", "black"};
    private static final String[] PAPER_NAMES = {"As the app", "White", "Sepia", "Grey", "Night blue", "Black"};
    private static final int[][] INKS = {null, {0xFFFFFFFF, 0xFF1B1B1B}, {0xFFF6ECD6, 0xFF4B3A28}, {0xFF3A3B3E, 0xFFDDDDDD}, {0xFF131A26, 0xFFC3CCD9}, {0xFF000000, 0xFFB8B8B8}};
    static final float[] LINES = {1.2f, 1.35f, 1.55f, 1.8f};
    static final int[] SIDES = {10, 18, 28, 42};

    final int back, ink;
    final boolean light;
    private final float line;
    private final int side;
    private final boolean straight;

    PageLook(SharedPreferences sp) {
        int[] c = INKS[paper(sp)];
        back = c == null ? Ui.BG : c[0];
        ink = c == null ? Ui.TEXT : c[1];
        light = c == null ? Ui.LIGHT : Color.luminance(back) > 0.4f;
        line = LINES[at(sp, "rd_line", 1, LINES.length)];
        side = SIDES[at(sp, "rd_side", 1, SIDES.length)];
        straight = sp.getBoolean("rd_straight", false);
    }

    private static int at(SharedPreferences sp, String key, int def, int n) { return Math.max(0, Math.min(n - 1, sp.getInt(key, def))); }

    private static int paper(SharedPreferences sp) { return Math.max(0, Arrays.asList(PAPERS).indexOf(sp.getString("rd_paper", "app"))); }

    /** The quieter ink (furigana, the English under a paragraph). */
    int dim() { return Ui.mix(back, ink, 0.62f); }

    void dress(TextView t, String lang) {
        t.setLineSpacing(0, line);
        t.setTextColor(ink);
        int pad = Ui.dp(t.getContext(), side);
        t.setPadding(pad, Ui.dp(t.getContext(), 6), pad, Ui.dp(t.getContext(), 6));
        if (Build.VERSION.SDK_INT >= 26) t.setJustificationMode(straight ? Layout.JUSTIFICATION_MODE_INTER_WORD : Layout.JUSTIFICATION_MODE_NONE);
        t.setHyphenationFrequency(straight ? Layout.HYPHENATION_FREQUENCY_NORMAL : Layout.HYPHENATION_FREQUENCY_NONE);      // straight edges need words parted, or there are holes
        if (straight) t.setTextLocale(new Locale(lang));
    }

    /** The rows of the reader's options. CHANGED: the page is drawn again. */
    static void rows(Activity a, LinearLayout g, SharedPreferences sp, Runnable changed) {
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = Ui.row(a);
        TextView[] all = new TextView[PAPERS.length];
        Runnable mark = () -> { for (int i = 0; i < all.length; i++) all[i].setBackground(chip(a, i, i == paper(sp))); };
        for (int i = 0; i < PAPERS.length; i++) {
            final int k = i;
            TextView t = Ui.text(a, PAPER_NAMES[i], 14, INKS[i] == null ? Ui.TEXT : INKS[i][1]);
            t.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 10));
            t.setContentDescription("Page colour: " + PAPER_NAMES[i]);
            t.setOnClickListener(v -> { sp.edit().putString("rd_paper", PAPERS[k]).apply(); mark.run(); changed.run(); });
            all[i] = t;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(a, 8);
            row.addView(t, lp);
        }
        mark.run();
        hs.addView(row);
        LinearLayout box = Ui.col(a);
        box.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 12));
        TextView h = Ui.text(a, "Page colour", 15, Ui.TEXT);
        h.setPadding(0, 0, 0, Ui.dp(a, 8));
        box.addView(h);
        box.addView(hs);
        g.addView(box);
        Menu.segRow(g, "Between the lines", new String[]{"Tight", "Normal", "Wide", "Wider"}, at(sp, "rd_line", 1, 4), i -> { sp.edit().putInt("rd_line", i).apply(); changed.run(); });
        Menu.segRow(g, "At the sides", new String[]{"Narrow", "Normal", "Wide", "Wider"}, at(sp, "rd_side", 1, 4), i -> { sp.edit().putInt("rd_side", i).apply(); changed.run(); });
        Ui.switchRow(g, "Straight edges", "Both sides of the text line up, as in a printed book; long words are parted.", sp.getBoolean("rd_straight", false), (b, on) -> { sp.edit().putBoolean("rd_straight", on).apply(); changed.run(); });
    }

    private static android.graphics.drawable.GradientDrawable chip(Activity a, int i, boolean on) {
        android.graphics.drawable.GradientDrawable d = Ui.round(INKS[i] == null ? Ui.BG : INKS[i][0], Ui.dp(a, 12));
        d.setStroke(Ui.dp(a, on ? 2.5f : 1), on ? Ui.ACCENT : Ui.outlineVar());
        return d;
    }
}
