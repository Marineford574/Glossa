package com.batchmine.pocket;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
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

    /** The room at each side of a text of this SIZE (px) on a page WIDE: more than about 70 letters on a line are hard to read. */
    int side(android.content.Context c, int wide, float size) { return Math.max(Ui.dp(c, side), Math.round((wide - 34 * size) / 2)); }

    void dress(TextView t, String lang, int wide) {
        t.setLineSpacing(0, line);
        t.setTextColor(ink);
        int pad = side(t.getContext(), wide, t.getTextSize());
        t.setPadding(pad, Ui.dp(t.getContext(), 6), pad, Ui.dp(t.getContext(), 6));
        t.setJustificationMode(straight ? Layout.JUSTIFICATION_MODE_INTER_WORD : Layout.JUSTIFICATION_MODE_NONE);
        t.setHyphenationFrequency(straight ? Layout.HYPHENATION_FREQUENCY_NORMAL : Layout.HYPHENATION_FREQUENCY_NONE);      // straight edges need words parted, or there are holes
        if (straight) t.setTextLocale(new Locale(lang));
    }

    /** The words of the text can be tapped. Android lines up the edges only of a text without a movement method (with one it cuts the lines off
     *  at the right), so with straight edges the tap is looked up here. */
    void words(TextView t) {
        Runnable held = () -> t.performLongClick();                 // one word held: the page's own long press (a highlight)
        if (!straight) { Slide.on(t, null, held, null); t.setMovementMethod(android.text.method.LinkMovementMethod.getInstance()); return; }
        t.setMovementMethod(null);
        t.setClickable(true);
        t.setLongClickable(true);
        Slide.on(t, new android.view.View.OnTouchListener() {
            private float x0, y0;
            @Override public boolean onTouch(android.view.View v, android.view.MotionEvent e) {
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) { x0 = e.getX(); y0 = e.getY(); }
                if (e.getActionMasked() != android.view.MotionEvent.ACTION_UP) return false;
                int slop = android.view.ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
                if (Math.abs(e.getX() - x0) > slop || Math.abs(e.getY() - y0) > slop || e.getEventTime() - e.getDownTime() >= android.view.ViewConfiguration.getLongPressTimeout()) return false;
                android.text.style.ClickableSpan c = at(t, e.getX(), e.getY());
                if (c != null) c.onClick(t);
                return false;
            }
        }, held, null);
    }

    /** The controller marks a word in the text itself, which a text with straight edges does not let it: these paragraphs are plain ones until
     *  they are drawn again. False: nothing to do. */
    boolean loosen(java.util.List<TextView> ts) {
        if (!straight) return false;
        for (TextView t : ts) {
            t.setJustificationMode(Layout.JUSTIFICATION_MODE_NONE);
            t.setText(t.getText(), TextView.BufferType.SPANNABLE);
        }
        return true;
    }

    /** What can be tapped at this point of T; null beside a line. */
    static android.text.style.ClickableSpan at(TextView t, float x, float y) {
        Layout l = t.getLayout();
        if (l == null || !(t.getText() instanceof android.text.Spanned)) return null;
        x -= t.getTotalPaddingLeft(); y -= t.getTotalPaddingTop();
        if (y < 0 || y > l.getHeight()) return null;
        int line = l.getLineForVertical((int) y);
        if (x < l.getLineLeft(line) || x > Math.max(l.getLineRight(line), l.getWidth())) return null;
        int off = l.getOffsetForHorizontal(line, x);
        if (off >= l.getLineEnd(line) - 1 && line == l.getLineCount() - 1 && x > l.getLineRight(line)) return null;       // after the last word of the paragraph
        android.text.style.ClickableSpan[] c = ((android.text.Spanned) t.getText()).getSpans(off, off, android.text.style.ClickableSpan.class);
        return c.length == 0 ? null : c[0];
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
