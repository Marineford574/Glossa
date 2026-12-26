package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.BookSort;

import java.util.Locale;

/** How hard a book, a series, a chapter or an episode is for you, drawn the same way everywhere (25 Dec 2026): four bars that rise (one: easy, four:
 *  hard), a colour, and the word where there is room. It comes from how many of its words you know. */
final class Ease {
    private Ease() { }

    private static final int[] DARK = {0xFF45C483, 0xFF9BD067, 0xFFF0B84A, 0xFFF07A6A}, LIGHT = {0xFF14784A, 0xFF4B7416, 0xFF8F5A00, 0xFFB3352A};

    /** The colour of a band as text on the page or on a card. */
    static int colour(int known) { int b = BookSort.band(known); return b < 0 ? Ui.DIM : Ui.LIGHT ? LIGHT[b] : DARK[b]; }

    static String word(int known) { int b = BookSort.band(known); return b < 0 ? "Not counted yet" : BookSort.BANDS[b]; }

    /** "about 1 new word in 16": what the share known means while you read. */
    static String pace(int known) {
        if (known < 0) return "";
        if (known >= 100) return "hardly a new word";
        int in = Math.round(100f / (100 - known));
        return in < 2 ? "more than half the words are new" : "about 1 new word in " + in;
    }

    /** The four bars. */
    static final class Bars extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int on, colour, off;

        Bars(Context c, int known, int colour, int off) {
            super(c);
            on = BookSort.band(known) + 1;
            this.colour = colour;
            this.off = off;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas k) {
            float w = getWidth(), h = getHeight(), gap = w * 0.09f, one = (w - 3 * gap) / 4;
            for (int i = 0; i < 4; i++) {
                p.setColor(i < on ? colour : off);
                float t = h * (0.62f - i * 0.2066f), x = i * (one + gap);
                k.drawRoundRect(x, Math.max(0, t), x + one, h, one * 0.35f, one * 0.35f, p);
            }
        }
    }

    /** On a cover: the bars and "94%" on a dark plate, readable on every picture. */
    static View corner(Context c, int known) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(c, 6), 0, Ui.dp(c, 7), 0);
        r.setBackground(Ui.round(0xD9101216, Ui.dp(c, 7)));
        int col = DARK[Math.max(0, BookSort.band(known))];
        r.addView(new Bars(c, known, col, 0x40FFFFFF), new LinearLayout.LayoutParams(Ui.dp(c, 13), Ui.dp(c, 10)));
        TextView t = Ui.text(c, known + "%", 11.5f, 0xFFFFFFFF);
        t.setTypeface(Ui.bold());
        t.setPadding(Ui.dp(c, 5), Ui.dp(c, 2), 0, Ui.dp(c, 3));
        r.addView(t);
        r.setContentDescription(says(known));
        return r;
    }

    /** In a row or under a cover: bars, the word, and (LONGER) the share known. */
    static View mark(Context c, int known, boolean longer) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        int col = colour(known);
        r.addView(new Bars(c, known, col, Ui.mix(Ui.BG, Ui.TEXT, 0.2f)), new LinearLayout.LayoutParams(Ui.dp(c, 14), Ui.dp(c, 11)));
        TextView t = Ui.text(c, longer ? word(known) + " · " + known + "%" : word(known), 12, col);
        t.setTypeface(Ui.medium());
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(Ui.dp(c, 6), 0, 0, 0);
        r.addView(t);
        r.setContentDescription(says(known));
        return r;
    }

    /** In a narrow place (a chapter, an episode): bars and the share. */
    static View small(Context c, int known) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        int col = colour(known);
        r.addView(new Bars(c, known, col, Ui.mix(Ui.BG, Ui.TEXT, 0.2f)), new LinearLayout.LayoutParams(Ui.dp(c, 13), Ui.dp(c, 10)));
        TextView t = Ui.text(c, known + "%", 12, col);
        t.setTypeface(Ui.medium());
        t.setPadding(Ui.dp(c, 5), 0, 0, 0);
        r.addView(t);
        r.setContentDescription(says(known));
        return r;
    }

    static String says(int known) { return word(known) + ": you know " + known + "% of the words"; }

    /** On the page of a book or a series: the word large, what it means, and where that is between hard and easy. MORE: a line under it ("" = none);
     *  LEVEL: the level given to it ("" = none). A tap runs L. */
    static View card(Context c, int known, String level, String more, View.OnClickListener l) {
        LinearLayout box = Kit.card(c, l);
        LinearLayout top = Ui.row(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        int col = colour(known);
        LinearLayout plate = Ui.row(c);
        plate.setGravity(Gravity.CENTER);
        plate.setBackground(Ui.round(Ui.mix(Ui.CARD, col, 0.18f), Ui.dp(c, 13)));
        plate.addView(new Bars(c, known, col, Ui.mix(Ui.CARD, Ui.TEXT, 0.2f)), new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 20)));
        top.addView(plate, new LinearLayout.LayoutParams(Ui.dp(c, 46), Ui.dp(c, 46)));
        LinearLayout t = Ui.col(c);
        t.setPadding(Ui.dp(c, 13), 0, 0, 0);
        TextView w = Ui.text(c, word(known), 18, known < 0 ? Ui.TEXT : col);
        w.setTypeface(Ui.bold());
        t.addView(w);
        String p = pace(known);
        TextView s = Ui.text(c, known < 0 ? "Its words have not been compared with yours yet." : Character.toUpperCase(p.charAt(0)) + p.substring(1), 13, Ui.DIM);
        t.addView(s);
        top.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (known >= 0) {
            LinearLayout n = Ui.col(c);
            n.setGravity(Gravity.END);
            TextView a = Ui.text(c, known + "%", 22, Ui.TEXT);
            a.setTypeface(Ui.bold());
            a.setGravity(Gravity.END);
            n.addView(a);
            TextView b = Ui.text(c, "words known", 11.5f, Ui.DIM);
            b.setGravity(Gravity.END);
            n.addView(b);
            top.addView(n);
        }
        box.addView(top);
        if (known >= 0) {
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 30));
            sp.topMargin = Ui.dp(c, 12);
            box.addView(new Scale(c, known), sp);
        }
        String line = (level.isEmpty() ? "" : "Level " + level) + (level.isEmpty() || more.isEmpty() ? "" : "  ·  ") + more;
        if (!line.isEmpty()) {
            TextView m = Ui.text(c, line, 13, Ui.DIM);
            m.setPadding(0, Ui.dp(c, 6), 0, 0);
            box.addView(m);
        }
        box.setContentDescription((known < 0 ? "Difficulty not counted yet" : says(known) + ", " + p) + (line.isEmpty() ? "" : ". " + line));
        return box;
    }

    /** Hard · Stretch · Comfortable · Easy, with a mark where this one is. The bands are drawn equally wide, so the last ones can be told apart. */
    private static final class Scale extends View {
        private static final int[] FROM = {60, 90, 95, 98, 100};
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int known;

        Scale(Context c, int known) { super(c); this.known = known; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

        @Override protected void onDraw(Canvas k) {
            float w = getWidth(), gap = Ui.dp(getContext(), 3), one = (w - 3 * gap) / 4, y = Ui.dp(getContext(), 7), h = Ui.dp(getContext(), 6);
            int now = 3 - BookSort.band(known);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Ui.dp(getContext(), 10.5f));
            for (int i = 0; i < 4; i++) {
                int col = Ui.LIGHT ? LIGHT[3 - i] : DARK[3 - i];
                float x = i * (one + gap);
                p.setColor(i == now ? col : Ui.mix(Ui.CARD, col, 0.32f));
                k.drawRoundRect(x, y, x + one, y + h, h / 2, h / 2, p);
                p.setTypeface(i == now ? Ui.bold() : Ui.regular());
                p.setColor(i == now ? Ui.TEXT : Ui.DIM);
                k.drawText(BookSort.BANDS[3 - i], x + one / 2, y + h + Ui.dp(getContext(), 14), p);
            }
            float in = Math.max(0, Math.min(1, (known - FROM[now]) / (float) (FROM[now + 1] - FROM[now])));
            float x = now * (one + gap) + h + in * (one - 2 * h);
            p.setColor(Ui.CARD);
            k.drawCircle(x, y + h / 2, Ui.dp(getContext(), 7), p);
            p.setColor(Ui.TEXT);
            k.drawCircle(x, y + h / 2, Ui.dp(getContext(), 5), p);
        }
    }

    /** "6,120 words, about 367 of them new" */
    static String words(int words, int unknown) {
        return String.format(Locale.getDefault(), "%,d", words) + " words, " + (unknown == 0 ? "none of them new" : "about " + String.format(Locale.getDefault(), "%,d", unknown) + " new");
    }
}
