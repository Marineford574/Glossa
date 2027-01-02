package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** The redesign's building blocks (the "Glossa Pocket redesign" canvas): page headers, filter chips, the big Continue card, number tiles,
 *  action cards, grids of covers, rows with a picture, and the small fact chips of a word. Every screen builds from these, so a later change to
 *  the look is made here once; the colours always come from the theme (Ui.BG, Ui.CARD, Ui.ACCENT ...), so all 20 themes keep working. */
final class Kit {
    private Kit() { }

    static final int GAP = 16;            // between the blocks of a page (dp)
    static final int RADIUS = 16;         // the cards of the redesign are a little rounder than the PC's 12

    static int dp(Context c, float v) { return Ui.dp(c, v); }

    static int soft() { return (Ui.TEXT & 0xFFFFFF) | (Ui.LIGHT ? 0x1E000000 : 0x2E000000); }            // the fill of quiet buttons and unselected chips: a veil, so it stands off whatever colour is behind it

    /** About what soft() looks like at the top of a page, to choose letters for it. */
    private static int softly() { return Ui.mix(Ui.pageTop(), Ui.TEXT, Ui.LIGHT ? 0.12f : 0.24f); }

    /** A small action: softly filled, the page's main one (PRIMARY) in the theme's colour. The rows of actions of a page are made of these
     *  (27 Dec 2026: filled and 40 dp high; the thin outlines looked like the choices beside them). */
    static TextView assist(Context c, String s, String label, boolean primary, View.OnClickListener l) {
        TextView t = Ui.springy(Ui.oneLine(Ui.text(c, IconSpan.of(c, s), 14, primary ? Ui.onTonal() : Ui.TEXT)));
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, 40)); t.setMinimumHeight(dp(c, 40));
        t.setPadding(dp(c, 15), 0, dp(c, 15), 0);
        t.setBackground(Ui.press(primary ? Ui.tonal() : soft(), 0, dp(c, Ui.RB)));
        t.setContentDescription(label);
        t.setOnClickListener(l);
        return t;
    }

    // ---------------------------------------------------------------- page structure
    /** A page's own heading: a big bold title (an optional small line above it, like "Good evening") and icon buttons at the right. */
    static LinearLayout header(Context c, CharSequence kicker, CharSequence title, View... actions) {
        LinearLayout r = Ui.row(c);
        r.setPadding(0, dp(c, 6), 0, dp(c, 2));
        LinearLayout t = Ui.col(c);
        if (kicker != null && kicker.length() > 0) t.addView(Ui.text(c, kicker, 13, Ui.DIM));
        TextView h = Ui.text(c, title, 24, Ui.TEXT);
        h.setTypeface(Ui.bold());
        t.addView(h);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        for (View a : actions) {
            if (a == null) continue;
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.leftMargin = dp(c, 8);
            r.addView(a, p);
        }
        return r;
    }

    /** A 44 dp square button with one icon (accent fill when it is the page's main action). */
    static View iconButton(Context c, int res, String label, boolean primary, View.OnClickListener l) {
        android.widget.ImageView v = Ui.icon(c, res, 24, primary ? Ui.ON_ACC : Ui.mix(Ui.TEXT, Ui.DIM, 0.4f));
        int p = dp(c, 8);
        v.setPadding(p, p, p, p);
        v.setBackground(Ui.press(primary ? Ui.ACCENT : 0x00000000, 0, dp(c, 99)));     // Material 3 icon button: round, no fill
        v.setContentDescription(label);
        v.setOnClickListener(l);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40)));
        return v;
    }

    /** A 44 dp button with a short text ("+", "Aa") where there is no drawing for it. */
    static TextView textButton(Context c, String s, String label, boolean primary, View.OnClickListener l) {
        boolean sym = s.length() <= 2;                     // "+", "▶", "✕": a round Material 3 icon button; words: a 40 dp pill button
        TextView t = Ui.text(c, IconSpan.of(c, s), sym ? 18 : 14, primary ? Ui.ON_ACC : sym ? Ui.mix(Ui.TEXT, Ui.DIM, 0.3f) : Ui.onTonal());
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        Ui.oneLine(t);
        t.setMinWidth(dp(c, 40));
        t.setMinHeight(dp(c, 40));
        t.setPadding(dp(c, sym ? 0 : 20), 0, dp(c, sym ? 0 : 20), 0);
        t.setBackground(Ui.press(primary ? Ui.ACCENT : sym ? 0x00000000 : Ui.tonal(), 0, dp(c, sym ? 99 : Ui.RB)));
        Ui.springy(t);
        t.setContentDescription(label);
        t.setOnClickListener(l);
        return t;
    }

    /** A heading over a block, with an optional link at the right ("All 12"). */
    static LinearLayout sectionHead(Context c, CharSequence title, CharSequence action, View.OnClickListener l) {
        LinearLayout r = Ui.row(c);
        TextView t = Ui.text(c, title, 17, Ui.TEXT);          // the one heading of every page (Ui.title looks the same)
        t.setTypeface(Ui.bold());
        r.addView(Columns.head(t), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (action != null && l != null) {
            TextView a = Ui.springy(Ui.text(c, action, 13, Ui.legible(Ui.mix(Ui.ACCENT, Ui.TEXT, Ui.LIGHT ? 0f : 0.3f), softly())));
            a.setTypeface(Ui.medium());
            a.setGravity(Gravity.CENTER);
            a.setBackground(new android.graphics.drawable.InsetDrawable(Ui.press(soft(), 0, dp(c, 99)), 0, dp(c, 5), 0, dp(c, 5)));
            a.setPadding(dp(c, 13), 0, dp(c, 13), 0);                    // after the background, which brings its own
            a.setOnClickListener(l);
            r.addView(a, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 42)));
        }
        return r;
    }

    /** Adds a block to a page with the page's gap under it. */
    static void add(LinearLayout page, View v) { Ui.add(page, v, GAP); }

    static void add(LinearLayout page, View v, int gapDp) { Ui.add(page, v, gapDp); }

    /** A card of the redesign: raised a little off the page, 16 dp corners. */
    static LinearLayout card(Context c, View.OnClickListener l) {
        LinearLayout v = Ui.col(c);
        v.setBackground(l != null ? Ui.press(Ui.CARD, 0, dp(c, RADIUS)) : Ui.raised(dp(c, RADIUS)));
        Ui.lift(v, 3);
        v.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 14));
        if (l != null) v.setOnClickListener(l);
        return v;
    }

    // ---------------------------------------------------------------- chips
    public interface Picked { void at(int i); }

    /** One choice of a row of chips: the chosen one is filled with the text colour (as on the canvas), the others soft. */
    static TextView chip(Context c, CharSequence s, boolean on, View.OnClickListener l) {
        // Material 3 filter chip: 32 dp, 8 dp corners; selected = tonal fill with a tick, otherwise a thin outline
        TextView t = Ui.text(c, on ? IconSpan.of(c, "✓  " + s) : s, 14, on ? Ui.onMark() : Ui.mix(Ui.TEXT, Ui.DIM, 0.25f));
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        Ui.oneLine(t);
        t.setMinHeight(dp(c, 36)); t.setMinimumHeight(dp(c, 36));
        t.setPadding(dp(c, on ? 11 : 15), 0, dp(c, 15), 0);
        t.setBackground(Ui.press(on ? Ui.mark() : 0x00000000, on ? 0 : Ui.outlineVar(), dp(c, 10)));
        t.setSelected(on);
        t.setOnClickListener(l);
        return t;
    }

    /** A wrapping row of chips; `then` is told which one was tapped. */
    static Flow chips(Context c, String[] labels, int chosen, Picked then) {
        Flow f = new Flow(c, 8);
        for (int i = 0; i < labels.length; i++) {
            if (labels[i] == null) continue;
            final int at = i;
            f.addView(chip(c, labels[i], i == chosen, v -> then.at(at)));
        }
        return f;
    }

    /** A small label chip (a word's level, gender, frequency …). kind "new" is the highlighted one. */
    static TextView fact(Context c, CharSequence s, String kind) {
        boolean hot = "new".equals(kind);
        TextView t = Ui.text(c, s, 12, hot ? Ui.mix(0xFFF5C211, Ui.TEXT, Ui.LIGHT ? 0.55f : 0.1f) : Ui.TEXT);
        if (hot) t.setTypeface(Ui.bold());
        t.setBackground(Ui.round(hot ? Ui.mix(Ui.CARD, 0xFFF5C211, 0.22f) : Ui.mix(Ui.CARD, Ui.TEXT, 0.07f), dp(c, 6)));
        t.setPadding(dp(c, 8), dp(c, 2), dp(c, 8), dp(c, 3));
        return t;
    }

    /** The fact chips of a word from all the registered sources (Extras.facts): an empty row when there are none. */
    static Flow facts(Context c, String lang, String word) {
        Flow f = new Flow(c, 6);
        for (Extras.Fact x : Extras.facts(lang, word)) f.addView(fact(c, x.text, x.kind));
        return f;
    }

    // ---------------------------------------------------------------- the big Continue card, number tiles, action cards
    /** The big card at the top of Home and Watch: a wide picture with a label on it and a round play button, then title, detail and progress. */
    /** The banner's button as the PC draws it (8 Dec 2026): Glow (accent, glowing), Glass (frosted, a light ring) or Pill (round),
     *  in the banner lettering: the app's font, WIDE CAPITALS or NARROW CAPITALS (Settings → Look). */
    static TextView bannerButton(Context c, String label) {
        android.content.SharedPreferences sp = c.getSharedPreferences("pocket", Context.MODE_PRIVATE);
        String bs = sp.getString("banner_btn", "glow"), bf = sp.getString("banner_font", "app");
        boolean glass = "glass".equals(bs);
        TextView b = Ui.text(c, IconSpan.of(c, "▶  " + ("app".equals(bf) ? label : label.toUpperCase(java.util.Locale.ROOT))), "narrow".equals(bf) ? 16 : 14, glass ? 0xFFFFFFFF : Ui.ON_ACC);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(c, 18), 0, dp(c, 20), 0);
        if ("wide".equals(bf)) { b.setTypeface(Ui.black()); b.setLetterSpacing(0.16f); }
        else if ("narrow".equals(bf)) { b.setTypeface(Ui.narrow()); b.setLetterSpacing(0.07f); }
        else b.setTypeface(Ui.bold());
        if (glass) {
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(0x40FFFFFF);
            g.setStroke(dp(c, 1), 0x8CFFFFFF);
            g.setCornerRadius(dp(c, 14));
            b.setBackground(g);
        } else {
            b.setBackground(Ui.press(Ui.ACCENT, 0, dp(c, "pill".equals(bs) ? 99 : Ui.RB)));
            if ("glow".equals(bs)) {
                b.setElevation(dp(c, 10));
                if (android.os.Build.VERSION.SDK_INT >= 28) { b.setOutlineAmbientShadowColor(Ui.ACCENT); b.setOutlineSpotShadowColor(Ui.ACCENT); }
            }
        }
        return b;
    }

    static LinearLayout heroWide(Context c, View picture, String label, String title, String sub, float progress, View.OnClickListener l) {
        LinearLayout card = Ui.col(c);                                            // (28 Dec 2026) the picture is the card: its name stands on it
        card.setBackground(Ui.press(Ui.CARD, 0, dp(c, 20)));
        card.setClipToOutline(true);
        Ui.lift(card, 6);
        FrameLayout top = new FrameLayout(c);
        if (picture instanceof FrameLayout && ((FrameLayout) picture).getChildAt(0) instanceof TextView) ((FrameLayout) picture).getChildAt(0).setVisibility(View.INVISIBLE);      // its first letters: the name stands on it
        top.addView(picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        View dark = new View(c);
        dark.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x00000000, 0x66000000, 0xE0000000}));
        top.addView(dark, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout foot = Ui.row(c);
        foot.setGravity(Gravity.BOTTOM);
        foot.setPadding(dp(c, 16), dp(c, 60), dp(c, 14), dp(c, 14));
        LinearLayout txt = Ui.col(c);
        if (label != null) txt.addView(Ui.text(c, label, 12.5f, 0xFFDDE2EA));
        TextView t = Ui.text(c, title, 22, 0xFFFFFFFF);
        t.setTypeface(Ui.bold());
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        txt.addView(t);
        if (sub != null && !sub.isEmpty()) { TextView s = Ui.text(c, sub, 13, 0xFFDDE2EA); s.setPadding(0, dp(c, 2), 0, 0); txt.addView(s); }
        foot.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String bs = c.getSharedPreferences("pocket", Context.MODE_PRIVATE).getString("banner_btn", "round");
        LinearLayout.LayoutParams gp;
        View go;
        if ("round".equals(bs) || "plain".equals(bs)) {
            android.widget.ImageView play = Ui.icon(c, R.drawable.ic_pl_play, 26, Ui.ON_ACC);
            play.setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 14));
            play.setBackground(Ui.press(Ui.ACCENT, 0, dp(c, 99)));
            play.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            if ("round".equals(bs)) Ui.lift(play, 6);
            Ui.springy(play);
            go = play;
            gp = new LinearLayout.LayoutParams(dp(c, 54), dp(c, 54));
        } else {
            go = bannerButton(c, "Resume");
            gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 44));
        }
        go.setOnClickListener(l);
        gp.leftMargin = dp(c, 12);
        foot.addView(go, gp);
        foot.setClipToPadding(false);
        top.addView(foot, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        card.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, bigText(c) ? 236 : 196)));
        if (progress > 0.003f) {
            View pr = Ui.progress(c, progress);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 5), Gravity.BOTTOM);
            pr.setBackground(new android.graphics.drawable.ColorDrawable(0x55FFFFFF));
            top.addView(pr, p);
        }
        card.setOnClickListener(l);
        card.setContentDescription(title + (label == null ? "" : ", " + label));
        return card;
    }

    // ---------------------------------------------------------------- the colours of the tasks (28 Dec 2026), the same on every page
    static final int LINES = 0xFFF2994A, ANKI = 0xFF3FBF85, QUEUE = 0xFFA98BF5, TRAY = 0xFFF06F86;

    /** The colour of what an icon stands for; the theme's own for everything that is no task. */
    private static int hue(int icon) {
        if (icon == R.drawable.ic_pl_repeat) return LINES;
        if (icon == R.drawable.ic_mn_cards) return ANKI;
        if (icon == R.drawable.ic_q_sort || icon == R.drawable.ic_q_bulb || icon == R.drawable.ic_mn_clip) return QUEUE;
        return Ui.ACCENT;
    }

    /** An icon on a soft square of its colour. */
    static View tint(Context c, int icon, int color, int boxDp) {
        android.widget.ImageView v = Ui.icon(c, icon, 20, Ui.legible(Ui.mix(color, Ui.TEXT, Ui.LIGHT ? 0.38f : 0.12f), Ui.tintBox(color)));
        int p = dp(c, (boxDp - 20) / 2f);
        v.setPadding(p, p, p, p);
        v.setBackground(Ui.round(Ui.tintBox(color), dp(c, 12)));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(c, boxDp), dp(c, boxDp)));
        return v;
    }

    /** A number tile: the big number, a small label under it (accent number when it asks for something). */
    static LinearLayout stat(Context c, String number, String label, boolean hot, View.OnClickListener l) {
        LinearLayout t = Ui.col(c);
        t.setPadding(dp(c, 12), dp(c, 12), dp(c, 12), dp(c, 12));
        t.setBackground(l != null ? Ui.press(Ui.CARD, 0, dp(c, 14)) : Ui.raised(dp(c, 14)));
        Ui.lift(t, 3);
        TextView n = Ui.text(c, number, 22, hot ? Ui.ACCENT : Ui.TEXT);
        n.setTypeface(Ui.medium());
        t.addView(n);
        TextView s = Ui.text(c, label, 12, Ui.DIM);
        s.setPadding(0, dp(c, 2), 0, 0);
        t.addView(s);
        if (l != null) t.setOnClickListener(l);
        t.setContentDescription(number + " " + label);
        return t;
    }

    /** Tiles side by side with an even gap. */
    static LinearLayout tiles(Context c, View... ts) {
        if (ts.length > 3 && bigText(c)) {
            return even(grid(c, java.util.Arrays.asList(ts), 2, 8));
        }
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.TOP);
        r.setClipChildren(false);
        for (int i = 0; i < ts.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) p.leftMargin = dp(c, 10);
            r.addView(ts[i], p);
        }
        return r;
    }

    /** A card with a title, a line under it and one button at the right ("3 cards in the tray · Review"). */
    static LinearLayout actionCard(Context c, String title, String sub, String button, View.OnClickListener l) {
        LinearLayout card = Ui.row(c);
        card.setBackground(Ui.raised(dp(c, 16)));
        Ui.lift(card, 3);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(c, 16), dp(c, 14), dp(c, 14), dp(c, 14));
        LinearLayout txt = Ui.col(c);
        TextView t = Ui.text(c, title, 15, Ui.TEXT);
        t.setTypeface(Ui.medium());
        txt.addView(t);
        if (sub != null && !sub.isEmpty()) { TextView s = Ui.text(c, sub, 13, Ui.DIM); s.setPadding(0, dp(c, 2), 0, 0); txt.addView(s); }
        card.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (button != null) {
            android.widget.Button b = Ui.button(c, button, l);              // Material 3 filled tonal button (the accent stays for the one main action)
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.leftMargin = dp(c, 12);
            card.addView(b, p);
            card.setBackground(Ui.press(Ui.CARD, 0, dp(c, 16)));
            card.setOnClickListener(l);
        } else if (l != null) {
            card.setBackground(Ui.press(Ui.CARD, 0, dp(c, 14)));
            card.setOnClickListener(l);
        }
        return card;
    }

    // ---------------------------------------------------------------- lists and grids
    /** A row: a picture at the left, a title and one line, an optional view at the right; the whole row is the button. */
    static LinearLayout pictureRow(Context c, View picture, String title, String sub, View end, View.OnClickListener l, View.OnLongClickListener hold) {
        LinearLayout r = Ui.row(c);
        r.setBackground(Ui.press(Ui.CARD, 0, dp(c, 14)));
        Ui.lift(r, 2);
        r.setMinimumHeight(dp(c, 60));
        r.setPadding(dp(c, 10), dp(c, 9), dp(c, 12), dp(c, 9));
        if (picture != null) r.addView(picture);
        LinearLayout txt = Ui.col(c);
        txt.setPadding(dp(c, picture == null ? 6 : 14), 0, dp(c, end == null ? 0 : 10), 0);
        TextView t = Ui.text(c, title, 15, Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        txt.addView(t);
        if (sub != null && !sub.isEmpty()) { TextView s = Ui.text(c, sub, 13, Ui.DIM); s.setPadding(0, dp(c, 3), 0, 0); s.setMaxLines(2); s.setEllipsize(android.text.TextUtils.TruncateAt.END); txt.addView(s); }
        r.addView(txt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (end != null) r.addView(end);
        if (l != null) r.setOnClickListener(l);
        if (hold != null) r.setOnLongClickListener(hold);
        return r;
    }

    /** Views laid out in COLS equal columns (the series and book grids). */
    static LinearLayout grid(Context c, List<View> items, int cols, int gapDp) {
        LinearLayout g = Ui.col(c);
        g.setClipChildren(false);
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % cols == 0) {
                row = Ui.row(c);
                row.setClipChildren(false);
                row.setGravity(Gravity.TOP);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rp.topMargin = dp(c, gapDp);
                g.addView(row, rp);
            }
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % cols > 0) p.leftMargin = dp(c, gapDp);
            row.addView(items.get(i), p);
        }
        if (row != null) for (int k = items.size() % cols; k > 0 && k < cols; k++) {      // empty cells keep the last row's widths even
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, 1, 1f);
            p.leftMargin = dp(c, gapDp);
            row.addView(new android.widget.Space(c), p);
        }
        return g;
    }

    /** A grid cell: a picture (any height), a title and one dim line under it; tap and long-press. */
    static LinearLayout tile(Context c, View picture, String title, String sub, View.OnClickListener l, View.OnLongClickListener hold, boolean boxed) {
        LinearLayout t = Ui.col(c);
        if (boxed) { t.setBackground(Ui.press(Ui.CARD, 0, dp(c, 14))); t.setClipToOutline(true); Ui.lift(t, 3); }
        picture.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, picture.getLayoutParams() != null ? picture.getLayoutParams().height : dp(c, 92)));
        t.addView(picture);
        LinearLayout txt = Ui.col(c);
        txt.setPadding(boxed ? dp(c, 12) : 0, dp(c, boxed ? 10 : 6), boxed ? dp(c, 12) : 0, boxed ? dp(c, 12) : 0);
        TextView tt = Ui.text(c, title, boxed ? 14 : 13, Ui.TEXT);
        tt.setTypeface(Ui.medium());
        tt.setMaxLines(2);
        tt.setEllipsize(android.text.TextUtils.TruncateAt.END);
        txt.addView(tt);
        if (sub != null && !sub.isEmpty()) { TextView s = Ui.text(c, sub, 12, Ui.DIM); s.setPadding(0, dp(c, 2), 0, 0); s.setMaxLines(2); txt.addView(s); }
        t.addView(txt);
        if (l != null) t.setOnClickListener(l);
        if (hold != null) t.setOnLongClickListener(hold);
        return t;
    }

    /** A tool as a small tile: its icon over its name, with a number at the corner when something waits there. For rows of three or four, so that
     *  every tool of a page is in view and none is cut off at the edge. */
    static View tool(Context c, int icon, String name, String says, String count, View.OnClickListener l) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Ui.press(Ui.CARD, 0, dp(c, RADIUS)));
        Ui.lift(f, 3);
        LinearLayout t = Ui.col(c);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(dp(c, 4), dp(c, 12), dp(c, 4), dp(c, 10));
        t.addView(tint(c, icon, hue(icon), 36));
        TextView n = Ui.text(c, name, 12, Ui.TEXT);
        n.setTypeface(Ui.medium());
        n.setGravity(Gravity.CENTER);
        n.setMaxLines(2);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        n.setPadding(0, dp(c, 6), 0, 0);
        t.addView(n, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        f.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        if (count != null && !count.isEmpty()) {
            TextView b = Ui.text(c, count, 11, Ui.ON_ACC);
            b.setTypeface(Ui.bold());
            b.setGravity(Gravity.CENTER);
            b.setMinWidth(dp(c, 18));
            b.setPadding(dp(c, 5), dp(c, 1), dp(c, 5), dp(c, 2));
            b.setBackground(Ui.round(Ui.ACCENT, dp(c, 99)));
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
            p.topMargin = p.rightMargin = dp(c, 6);
            f.addView(b, p);
        }
        f.setContentDescription(says == null ? name : name + ": " + says);
        f.setOnClickListener(l);
        return f;
    }

    /** The text is set so large on this phone that four tiles in a row no longer hold a word each. */
    static boolean bigText(Context c) {
        android.content.res.Configuration f = c.getResources().getConfiguration();
        return f.fontScale > 1.25f && f.screenWidthDp < 600;
    }

    /** Tools in rows of COLS, all of one row as high as the highest. */
    static View tools(Context c, int cols, List<View> ts) {
        if (cols == 4 && bigText(c)) cols = ts.size() > 4 ? 3 : 2;              // four in a row would break their names in the middle
        return even(grid(c, ts, cols, 8));
    }

    /** Every tile of a row as high as the highest one. The empty cells too: with one cell that is not, Android gives the row that cell's height (1 dot). */
    static LinearLayout even(LinearLayout grid) {
        for (int r = 0; r < grid.getChildCount(); r++) {
            ViewGroup row = (ViewGroup) grid.getChildAt(r);
            for (int i = 0; i < row.getChildCount(); i++) row.getChildAt(i).getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT;
        }
        return grid;
    }

    /** The pages of a tab, as words with a line under the open one (they take less room than chips, so all of them are in view). */
    static View tabs(Context c, String[] names, int on, Picked then) {
        LinearLayout r = Ui.row(c);
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            FrameLayout f = new FrameLayout(c);
            TextView t = Ui.text(c, names[i], 14, i == on ? Ui.TEXT : Ui.mix(Ui.DIM, Ui.TEXT, 0.3f));       // (the accent's letters got lost on a tinted page; its line is enough)
            t.setTypeface(i == on ? Ui.bold() : Ui.medium());
            t.setGravity(Gravity.CENTER);
            Ui.oneLine(t);
            f.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
            if (i == on) {
                View line = new View(c);
                line.setBackground(Ui.round(Ui.ACCENT, dp(c, 2)));
                f.addView(line, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 3), Gravity.BOTTOM));
            }
            f.setPadding(0, 0, 0, 0);
            f.setSelected(i == on);
            f.setContentDescription(names[i]);
            f.setOnClickListener(v -> then.at(k));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 44));
            if (i > 0) p.leftMargin = dp(c, 20);
            r.addView(f, p);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(r);
        LinearLayout box = Ui.col(c);
        box.addView(hs);
        View base = new View(c);
        base.setBackgroundColor(Ui.mix(Ui.BG, Ui.TEXT, 0.10f));
        box.addView(base, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1))));
        return box;
    }

    /** A button with an icon and a word ("Last read", "Filter"); ON: something other than the usual is chosen. */
    static View iconChip(Context c, int icon, String name, String says, boolean on, View.OnClickListener l) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(c, 12), 0, dp(c, 15), 0);
        r.setBackground(Ui.press(on ? Ui.tonal() : soft(), 0, dp(c, Ui.RB)));
        Ui.springy(r);
        r.addView(Ui.icon(c, icon, 18, on ? Ui.onTonal() : Ui.DIM), new LinearLayout.LayoutParams(dp(c, 18), dp(c, 18)));
        TextView t = Ui.text(c, name, 14, on ? Ui.onTonal() : Ui.TEXT);
        t.setTypeface(Ui.medium());
        Ui.oneLine(t);
        t.setPadding(dp(c, 7), 0, 0, 0);
        r.addView(t);
        r.setMinimumHeight(dp(c, 40));
        r.setContentDescription(says);
        r.setOnClickListener(l);
        return r;
    }

    /** How a list is sorted: the button says it, a tap lets you choose. KEY: where the choice is kept (the place in NAMES). */
    static View sorter(Context c, String key, String[] names, Runnable then) {
        android.content.SharedPreferences sp = App.get().prefs();
        int on = Math.min(names.length - 1, Math.max(0, sp.getInt(key, 0)));
        return iconChip(c, R.drawable.ic_q_sort, names[on], "Sorted by: " + names[on], false, v -> Ui.choose(c, "Sort by", names, on, i -> { sp.edit().putInt(key, i).apply(); then.run(); }));
    }

    /** The parts of a library as round chips with how many are in each; an empty one is left out (the first and the open one stay). */
    static View lists(Context c, String[] names, int[] n, int on, Picked then) {
        LinearLayout r = Ui.row(c);
        for (int i = 0; i < names.length; i++) {
            final int at = i;
            if (n[i] == 0 && i > 0 && on != i) continue;
            TextView t = Ui.text(c, names[i] + "  " + n[i], 14, i == on ? Ui.onMark() : Ui.mix(Ui.TEXT, Ui.DIM, 0.25f));
            t.setTypeface(Ui.medium());
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(c, 14), 0, dp(c, 14), 0);
            t.setBackground(Ui.press(i == on ? Ui.mark() : soft(), 0, dp(c, 99)));
            t.setSelected(i == on);
            t.setOnClickListener(v -> then.at(at));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 34));
            p.rightMargin = dp(c, 8);
            r.addView(t, p);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(r);
        return hs;
    }

    /** Ways to look at a list, as icons side by side, the one in use lit. */
    static View views(Context c, int[] icons, String[] names, int on, Picked then) {
        LinearLayout r = Ui.row(c);
        r.setBackground(Ui.round(soft(), dp(c, Ui.RB)));
        for (int i = 0; i < icons.length; i++) {
            final int k = i;
            android.widget.ImageView v = Ui.icon(c, icons[i], 20, i == on ? Ui.onMark() : Ui.DIM);
            v.setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10));
            v.setBackground(Ui.press(i == on ? Ui.mark() : 0x00000000, 0, dp(c, Ui.RB)));
            v.setSelected(i == on);
            v.setContentDescription(names[i]);
            v.setOnClickListener(x -> then.at(k));
            r.addView(v, new LinearLayout.LayoutParams(dp(c, 42), dp(c, 40)));
        }
        return r;
    }

    /** A round search field with its glass. The text is told to THEN as it is typed. */
    static View search(Context c, String now, String hint, java.util.function.Consumer<String> then) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        android.graphics.drawable.GradientDrawable well = Ui.round(Ui.LIGHT ? Ui.CARD : Ui.mix(Ui.BG, 0xFF000000, 0.35f), dp(c, 99));       // sunk into a dark page, so it is seen on any
        well.setStroke(Math.max(1, dp(c, 1)), Ui.outlineVar());
        r.setBackground(well);
        r.setPadding(dp(c, 14), 0, dp(c, 6), 0);
        r.addView(Ui.icon(c, R.drawable.ic_mn_search, 20, Ui.DIM), new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));
        android.widget.EditText e = Ui.input(c, now, hint);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        e.setBackground(null);
        e.setTextSize(15);
        e.setMinHeight(dp(c, 44));
        e.setPadding(dp(c, 10), 0, dp(c, 6), 0);
        r.addView(e, new LinearLayout.LayoutParams(0, dp(c, 44), 1f));
        TextView x = Ui.text(c, "✕", 15, Ui.DIM);
        x.setGravity(Gravity.CENTER);
        x.setContentDescription("Clear the search");
        x.setVisibility(now.isEmpty() ? View.GONE : View.VISIBLE);
        x.setOnClickListener(v -> e.setText(""));
        r.addView(x, new LinearLayout.LayoutParams(dp(c, 40), dp(c, 44)));
        e.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int n) { }
            @Override public void afterTextChanged(android.text.Editable s) { x.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE); then.accept(s.toString()); }
        });
        return r;
    }

    /** What stands in the middle of a page that has nothing to show yet: a picture, what belongs here, and how it gets here. */
    static LinearLayout empty(Context c, int icon, String title, String says, String button, View.OnClickListener l) {
        LinearLayout e = Ui.col(c);
        e.setGravity(Gravity.CENTER_HORIZONTAL);
        e.setPadding(dp(c, 24), dp(c, 40), dp(c, 24), dp(c, 24));
        LinearLayout round = Ui.row(c);
        round.setGravity(Gravity.CENTER);
        round.setBackground(Ui.round(Ui.tonal(), dp(c, 99)));
        round.addView(Ui.icon(c, icon, 28, Ui.onTonal()), new LinearLayout.LayoutParams(dp(c, 28), dp(c, 28)));
        e.addView(round, new LinearLayout.LayoutParams(dp(c, 64), dp(c, 64)));
        TextView t = Ui.text(c, title, 17, Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(c, 16), 0, dp(c, 4));
        e.addView(t);
        TextView s = Ui.text(c, says, 14, Ui.DIM);
        s.setGravity(Gravity.CENTER);
        s.setLineSpacing(0, 1.15f);
        e.addView(s);
        if (button != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.topMargin = dp(c, 16);
            e.addView(textButton(c, button, button, true, l), p);
        }
        return e;
    }

    /** A view with a fixed height (pictures inside tiles and rows). */
    static View sized(View v, int wDp, int hDp) {
        Context c = v.getContext();
        v.setLayoutParams(new LinearLayout.LayoutParams(wDp <= 0 ? ViewGroup.LayoutParams.MATCH_PARENT : dp(c, wDp), dp(c, hDp)));
        return v;
    }

    /** "Good morning" / "Good afternoon" / "Good evening" for the Home heading. */
    static String greeting() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return h < 5 ? "Good night" : h < 12 ? "Good morning" : h < 18 ? "Good afternoon" : "Good evening";
    }

    /** Short text for the language chip in the top bar. */
    static String langName(String code) {
        if (code == null || code.isEmpty()) return "—";
        return code.length() <= 3 ? code.toUpperCase(java.util.Locale.ROOT) : code;
    }
}
