package com.batchmine.pocket;

import android.app.Dialog;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** The menus of the app: a panel from the bottom with big square buttons for what you reach for most, and rows in cards under them
 *  (an icon, a name, a line saying what it does, the value it has now). Switches and choices inside it apply at once and leave it open. */
final class Menu {
    interface On { void set(boolean on); }

    private final Context c;
    private final CharSequence title;
    private final LinearLayout page;
    private LinearLayout group;
    final Dialog[] d = new Dialog[1];

    Menu(Context c, CharSequence title) {
        this.c = c;
        this.title = title;
        page = Ui.col(c);
        page.setPadding(Ui.dp(c, 14), Ui.dp(c, 2), Ui.dp(c, 14), Ui.dp(c, 20));
    }

    /** The heading of the next card of rows ("" = only a gap). */
    Menu head(CharSequence s) {
        group = null;
        if (s.length() > 0) page.addView(Ui.section(c, s));
        return this;
    }

    LinearLayout group() {
        if (group == null) {
            group = Ui.group(c);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (page.getChildCount() > 0 && !"section".equals(page.getChildAt(page.getChildCount() - 1).getTag())) p.topMargin = Ui.dp(c, 12);
            page.addView(group, p);
        }
        return group;
    }

    Menu view(View v) { group = null; page.addView(v); return this; }

    /** A row that does something and closes the menu. */
    Menu item(int icon, CharSequence name, CharSequence hint, CharSequence value, Runnable then) {
        LinearLayout r = Ui.srow(group(), name, hint, value == null || value.length() == 0 ? null : Ui.text(c, value, 14, Ui.DIM), v -> { Ui.dismiss(d[0]); then.run(); });
        lead(r, icon, Ui.DIM);
        return this;
    }

    /** A switch: it applies at once and the menu stays. */
    Menu toggle(int icon, CharSequence name, CharSequence hint, boolean on, On then) {
        lead(Ui.switchRow(group(), name, hint, on, (b, o) -> then.set(o)), icon, Ui.DIM);
        return this;
    }

    private void lead(LinearLayout r, int icon, int colour) {
        if (icon == 0) return;
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22));
        p.rightMargin = Ui.dp(c, 14);
        p.gravity = Gravity.CENTER_VERTICAL;
        r.addView(Ui.icon(c, icon, 22, colour), 0, p);
    }

    /** One big square button of the grid at the top: an icon, a name, its value now; lit when ON. It closes the menu when it has something to open. */
    static final class Tile {
        final int icon; final String name, value; final boolean on, closes; final Runnable then;
        Tile(int icon, String name, String value, boolean on, boolean closes, Runnable then) { this.icon = icon; this.name = name; this.value = value; this.on = on; this.closes = closes; this.then = then; }
    }

    Menu tiles(int cols, Tile... ts) {
        group = null;
        List<View> vs = new ArrayList<>();
        for (Tile t : ts) {
            LinearLayout b = Ui.col(c);
            b.setGravity(Gravity.CENTER);
            b.setPadding(Ui.dp(c, 4), Ui.dp(c, 10), Ui.dp(c, 4), Ui.dp(c, 9));
            b.setMinimumHeight(Ui.dp(c, 82));
            b.setBackground(Ui.press(t.on ? Ui.tonal() : Ui.CARD, 0, Ui.dp(c, 16)));
            b.addView(Ui.icon(c, t.icon, 22, t.on ? Ui.ACCENT : Ui.TEXT), new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24)));
            TextView n = Ui.text(c, t.name, 12.5f, Ui.TEXT);
            n.setTypeface(Ui.medium());
            n.setGravity(Gravity.CENTER);
            n.setSingleLine(true);
            n.setEllipsize(TextUtils.TruncateAt.END);
            n.setPadding(0, Ui.dp(c, 5), 0, 0);
            b.addView(n);
            if (!t.value.isEmpty()) {
                TextView v = Ui.text(c, t.value, 11.5f, t.on ? Ui.onTonal() : Ui.DIM);
                v.setGravity(Gravity.CENTER);
                v.setSingleLine(true);
                v.setEllipsize(TextUtils.TruncateAt.END);
                b.addView(v);
            }
            b.setContentDescription(t.value.isEmpty() ? t.name : t.name + ": " + t.value);
            b.setOnClickListener(x -> { if (t.closes) Ui.dismiss(d[0]); t.then.run(); });
            vs.add(b);
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (page.getChildCount() > 0 && !"section".equals(page.getChildAt(page.getChildCount() - 1).getTag())) p.topMargin = Ui.dp(c, 12);
        page.addView(Kit.grid(c, vs, cols, 8), p);
        return this;
    }

    Dialog show() { return show(false); }

    Dialog show(boolean full) {
        d[0] = Ui.sheet(c, title, Ui.scroll(c, page), full);
        return d[0];
    }

    // ---------------------------------------------------------------- the parts, also used outside menus
    /** Two to four choices side by side, the chosen one lit: all of them in view, one tap to change. */
    static LinearLayout segments(Context c, String[] names, int chosen, Ui.Chosen then) {
        LinearLayout track = Ui.row(c);
        track.setPadding(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3));
        track.setBackground(Ui.round(Ui.mix(Ui.BG, Ui.TEXT, 0.08f), Ui.dp(c, 99)));
        TextView[] ts = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            ts[i] = Ui.text(c, names[i], 13.5f, Ui.TEXT);
            ts[i].setTypeface(Ui.medium());
            ts[i].setGravity(Gravity.CENTER);
            ts[i].setSingleLine(true);
            ts[i].setEllipsize(TextUtils.TruncateAt.END);
            ts[i].setPadding(Ui.dp(c, 10), 0, Ui.dp(c, 10), 0);
            ts[i].setOnClickListener(v -> { light(ts, k); then.pick(k); });
            track.addView(ts[i], new LinearLayout.LayoutParams(0, Ui.dp(c, 38), 1f));
        }
        light(ts, chosen);
        track.setTag(ts);
        return track;
    }

    static void light(TextView[] ts, int on) {
        for (int i = 0; i < ts.length; i++) {
            ts[i].setSelected(i == on);
            ts[i].setBackground(i == on ? Ui.round(Ui.tonal(), Ui.dp(ts[i].getContext(), 99)) : Ui.press(0x00000000, 0, Ui.dp(ts[i].getContext(), 99)));
            ts[i].setTextColor(i == on ? Ui.onTonal() : Ui.DIM);
        }
    }

    /** A settings row with its choices under the name (2 to 4 short ones), instead of a list that has to be opened. */
    static void segRow(LinearLayout group, CharSequence name, String[] names, int chosen, Ui.Chosen then) {
        Context c = group.getContext();
        LinearLayout r = Ui.srow(group, name, null, null, null);
        r.setPadding(0, Ui.dp(c, 11), 0, Ui.dp(c, 4));
        r.setMinimumHeight(0);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(c, 4);
        p.bottomMargin = Ui.dp(c, 12);
        group.addView(segments(c, names, chosen, then), p);
    }

    /** The round mark of a choice: filled when it is the one. */
    static View radio(Context c, boolean on) {
        FrameLayout f = new FrameLayout(c);
        android.graphics.drawable.GradientDrawable ring = Ui.round(0x00000000, Ui.dp(c, 99));
        ring.setStroke(Ui.dp(c, 2), on ? Ui.ACCENT : Ui.outline());
        f.setBackground(ring);
        if (on) {
            View dot = new View(c);
            dot.setBackground(Ui.round(Ui.ACCENT, Ui.dp(c, 99)));
            f.addView(dot, new FrameLayout.LayoutParams(Ui.dp(c, 10), Ui.dp(c, 10), Gravity.CENTER));
        }
        f.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20)));
        return f;
    }

    /** A list of rows with radio marks inside a menu: a tap moves the mark and applies it, the menu stays. */
    static void radios(LinearLayout group, String[] names, String[] hints, int chosen, Ui.Chosen then) {
        Context c = group.getContext();
        LinearLayout[] rows = new LinearLayout[names.length];
        for (int i = 0; i < names.length; i++) {
            final int k = i;
            rows[i] = Ui.srow(group, names[i], hints == null ? null : hints[i], radio(c, i == chosen), v -> {
                for (int j = 0; j < rows.length; j++) {
                    LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) rows[j].getChildAt(1).getLayoutParams();
                    rows[j].removeViewAt(1);
                    rows[j].addView(radio(c, j == k), p);
                }
                then.pick(k);
            });
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) rows[i].getChildAt(1).getLayoutParams();
            p.width = p.height = Ui.dp(c, 20);
        }
    }

    /** The icon that goes with an action's name in a list of actions (0: none fits). */
    static int iconFor(String s) {
        String l = s.toLowerCase(java.util.Locale.ROOT);
        if (danger(s)) return R.drawable.ic_mn_trash;
        if (l.startsWith("stop")) return R.drawable.ic_pl_close;
        if (l.startsWith("play") || l.startsWith("watch") || l.startsWith("open") || l.startsWith("stream") || l.startsWith("go on")) return R.drawable.ic_pl_play;
        if (l.startsWith("listen")) return R.drawable.ic_rd_listen;
        if (l.startsWith("read")) return R.drawable.ic_nav_book;
        if (l.startsWith("copy") || l.startsWith("keep") || l.startsWith("download") || l.startsWith("get ")) return R.drawable.ic_mn_down;
        if (l.contains("subtitle") || l.startsWith("transcribe")) return R.drawable.ic_pl_cc;
        if (l.startsWith("mark") || l.startsWith("watched") || l.startsWith("not watched") || l.startsWith("heard") || l.startsWith("not heard")) return R.drawable.ic_mn_check;
        if (l.startsWith("add") || l.contains("playlist") || l.contains("card")) return R.drawable.ic_mn_cards;
        if (l.startsWith("rename") || l.startsWith("edit") || l.startsWith("change") || l.startsWith("language")) return R.drawable.ic_mn_edit;
        return 0;
    }

    /** Does this action take something away? It is shown in red. */
    static boolean danger(String s) { return s.matches("(?i)(remove|delete|take (it )?out|forget)\\b.*"); }
}
