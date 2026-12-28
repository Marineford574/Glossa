package com.batchmine.pocket;

import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.UnderlineSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** Home in three looks (28 Dec 2026): the user could not choose from the drawings, so all three are in the app and a bar over the tabs flips
 *  between them until one is kept. "Layers" is the page as it was, with depth; "Picture" lets what you are in fill the top; "Tiles" shows by size
 *  and colour what matters. Every look holds the same blocks: none is only in one of them. */
final class HomePage {
    private HomePage() { }

    static final int LAYERS = 0, PICTURE = 1, TILES = 2;
    static final String[] KEYS = {"layers", "picture", "tiles"}, NAMES = {"Layers", "Picture", "Tiles"};

    static int look() { return Math.max(0, Arrays.asList(KEYS).indexOf(App.get().prefs().getString("home_look", KEYS[0]))); }

    static void look(int i) { App.get().prefs().edit().putString("home_look", KEYS[i]).apply(); }

    /** The bar to flip between the looks is there until one was kept (here or in Settings). */
    static boolean trying() { return App.get().prefs().getBoolean("home_try", true); }

    static void keep() { App.get().prefs().edit().putBoolean("home_try", false).apply(); }

    /** One thing to go on with: a video, a series of the PC, a podcast episode or a book. */
    static final class On {
        String kicker, title, sub = "", more;                  // MORE: the name of its second button (null: none)
        float part;
        Runnable play, open;
        Supplier<View> small;                                  // its picture for a row, with its size
        Supplier<FrameLayout> wide;                            // its picture for the top of the page; null: a book, which shows its COVER
        Supplier<Covers.Cover> cover;
        int hue;
    }

    // ---------------------------------------------------------------- the bar that flips between the looks
    static void bar(MainActivity a, FrameLayout body, Runnable again) {
        LinearLayout r = Ui.row(a);
        r.setPadding(Ui.dp(a, 5), Ui.dp(a, 5), Ui.dp(a, 5), Ui.dp(a, 5));
        r.setBackground(Ui.round(Ui.mix(Ui.CARD, Ui.TEXT, Ui.LIGHT ? 0f : 0.12f), Ui.dp(a, 99)));
        Ui.lift(r, 10);
        int on = look();
        for (int i = 0; i < NAMES.length; i++) {
            final int k = i;
            TextView t = pill(a, NAMES[i], i == on);
            t.setSelected(i == on);
            t.setContentDescription("Home page: " + NAMES[i]);
            t.setOnClickListener(v -> { if (k == look()) return; look(k); Buzz.tick(v); again.run(); });
            r.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(a, 40)));
        }
        TextView ok = pill(a, "✓", false);
        ok.setTextColor(Ui.good());
        ok.setContentDescription("Keep this one");
        ok.setOnClickListener(v -> { keep(); Ui.toast(a, "Kept. Change it in Settings → Look → Home page"); again.run(); });
        r.addView(ok, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(a, 40)));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        p.bottomMargin = Ui.dp(a, 10);
        body.addView(Guide.spot(r, "homelook"), p);
    }

    private static TextView pill(MainActivity a, String s, boolean on) {
        TextView t = Ui.oneLine(Ui.text(a, IconSpan.of(a, s), 14, on ? Ui.ON_ACC : Ui.TEXT));
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(a, 15), 0, Ui.dp(a, 15), 0);
        t.setBackground(Ui.press(on ? Ui.ACCENT : 0x00000000, 0, Ui.dp(a, 99)));
        return t;
    }

    // ---------------------------------------------------------------- "Picture": what you are in fills the top
    /** The picture behind the top of the page. */
    static FrameLayout backdrop(MainActivity a, On o) {
        FrameLayout f = new Fading(a);
        f.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (o.wide != null) {
            FrameLayout pic = o.wide.get();
            pic.getChildAt(0).setVisibility(View.INVISIBLE);                      // the first letters of a video without a picture: its colour is enough here
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            p.leftMargin = p.rightMargin = p.topMargin = -Ui.dp(a, Ui.RS);        // its round corners lie outside
            f.addView(pic, p);
        } else {
            View v = new View(a);
            f.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            o.cover.get().onTint(c -> v.setBackground(new GradientDrawable(GradientDrawable.Orientation.TR_BL, new int[]{Ui.mix(c, 0xFFFFFFFF, 0.12f), Ui.mix(c, 0xFF000000, 0.5f)})));
        }
        f.addView(new Shade(a, topOf(o)), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return f;
    }

    /** The colour at the very top, which the phone's status bar takes too. */
    static int topOf(On o) { return Ui.mix(0xFF0B0E14, o.hue, 0.35f); }

    /** Its foot fades away, so that the page comes through whatever its colour is there. */
    private static final class Fading extends FrameLayout {
        private final Paint p = new Paint();
        Fading(android.content.Context c) { super(c); p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)); }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { p.setShader(new LinearGradient(0, h * 0.78f, 0, Math.max(1, h), 0xFF000000, 0x00000000, Shader.TileMode.CLAMP)); }
        @Override protected void dispatchDraw(Canvas c) {
            int s = c.saveLayer(0, 0, getWidth(), getHeight(), null);
            super.dispatchDraw(c);
            c.drawRect(0, 0, getWidth(), getHeight(), p);
            c.restoreToCount(s);
        }
    }

    /** Dark under the title and under the words. */
    private static final class Shade extends View {
        private final Paint p = new Paint();
        private final int top;
        Shade(android.content.Context c, int top) { super(c); this.top = top; }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            int clear = top & 0x00FFFFFF;
            p.setShader(new LinearGradient(0, 0, 0, Math.max(1, h), new int[]{top, clear | 0x99000000, clear | 0x22000000, 0x8C000000, 0xC0000000},
                    new float[]{0f, 0.14f, 0.38f, 0.58f, 0.80f}, Shader.TileMode.CLAMP));
        }
        @Override protected void onDraw(Canvas c) { c.drawRect(0, 0, getWidth(), getHeight(), p); }
    }

    /** What stands on the picture: its name, where you are, and the button. */
    static View onPicture(MainActivity a, On o) {
        LinearLayout box = Ui.row(a);
        box.setGravity(Gravity.BOTTOM);
        box.setMinimumHeight(Ui.dp(a, 236));
        if (o.cover != null) {
            Covers.Cover c = o.cover.get();
            c.setOnClickListener(v -> o.open.run());
            Ui.lift(c, 8);
            box.addView(c);
        }
        LinearLayout t = Ui.col(a);
        t.setPadding(o.cover == null ? Ui.dp(a, 4) : Ui.dp(a, 16), 0, Ui.dp(a, 4), 0);
        t.addView(Ui.text(a, o.kicker, 13, 0xFFDDE2EA));
        TextView h = Ui.text(a, o.title, 28, 0xFFFFFFFF);
        h.setTypeface(Ui.bold());
        h.setMaxLines(2);
        h.setEllipsize(TextUtils.TruncateAt.END);
        h.setShadowLayer(Ui.dp(a, 6), 0, Ui.dp(a, 1), 0x80000000);
        t.addView(h);
        TextView s = Ui.text(a, o.sub, 13, 0xFFDDE2EA);
        s.setPadding(0, Ui.dp(a, 2), 0, 0);
        t.addView(s);
        if (o.part > 0.003f) { View b = Ui.progress(a, o.part); b.setBackground(Ui.round(0x55FFFFFF, Ui.dp(a, 2))); ((LinearLayout.LayoutParams) b.getLayoutParams()).topMargin = Ui.dp(a, 10); t.addView(b); }
        LinearLayout bs = Ui.row(a);
        TextView go = Ui.primary(a, o.cover == null ? "▶  Resume" : "Read on", v -> o.play.run());
        bs.addView(go, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));
        if (o.more != null && !Kit.bigText(a)) {
            TextView m = Ui.oneLine(Ui.button(a, o.more, v -> o.open.run()));
            m.setTextColor(0xFFFFFFFF);
            m.setBackground(Ui.press(0x66000000, 0x55FFFFFF, Ui.dp(a, Ui.RB)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            p.leftMargin = Ui.dp(a, 10);
            bs.addView(m, p);
        }
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Ui.dp(a, 12);
        t.addView(bs, bp);
        box.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.setContentDescription(o.title + ", " + o.kicker);
        box.setOnClickListener(v -> o.play.run());
        return box;
    }

    // ---------------------------------------------------------------- what waits today, as tiles
    /** For "Picture": a small tile for each thing, and the goal with the button under them. */
    static void picture(MainActivity a, LinearLayout slot, List<Today.Part> ps, int[] done) {
        if (!ps.isEmpty()) {
            List<View> ts = new ArrayList<>();
            for (Today.Part p : ps) ts.add(small(a, p));
            Kit.add(slot, Kit.tiles(a, ts.toArray(new View[0])));
        }
        int[] g = a.goals();
        if (g == null && ps.isEmpty() && done[0] == 0) return;
        LinearLayout c = Kit.card(a, null);
        LinearLayout r = Ui.row(a);
        View ring = ring(a, g, 58, Ui.ACCENT, Ui.mix(Ui.CARD, Ui.TEXT, 0.14f), Ui.TEXT);
        if (ring != null) r.addView(ring);
        LinearLayout t = Ui.col(a);
        t.setPadding(ring == null ? 0 : Ui.dp(a, 14), 0, Ui.dp(a, 10), 0);
        TextView h = Ui.text(a, says(g, ps, done), 15, Ui.TEXT);
        h.setTypeface(Ui.medium());
        t.addView(h);
        String under = under(g, ps);
        if (!under.isEmpty()) t.addView(Ui.text(a, under, 13, Ui.DIM));
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!ps.isEmpty()) r.addView(Ui.primary(a, done[0] > 0 ? "Go on" : "Start", v -> ps.get(0).go.run()));
        c.addView(r);
        Kit.add(slot, c);
    }

    private static View small(MainActivity a, Today.Part p) {
        LinearLayout t = Kit.card(a, v -> p.go.run());
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(Ui.dp(a, 4), Ui.dp(a, 12), Ui.dp(a, 4), Ui.dp(a, 10));
        t.addView(Kit.tint(a, p.icon, p.color, 38));
        TextView n = Ui.text(a, String.valueOf(p.n), 23, Ui.TEXT);
        n.setTypeface(Ui.bold());
        n.setPadding(0, Ui.dp(a, 5), 0, 0);
        n.setGravity(Gravity.CENTER);
        t.addView(n);
        TextView s = Ui.text(a, p.shortly, 12, Ui.DIM);
        s.setGravity(Gravity.CENTER);
        t.addView(s);
        t.setContentDescription(p.name);
        return t;
    }

    /** For "Tiles": the day as a large tile in the theme's colour, the first two things beside it in theirs, the rest under them. */
    static void tiles(MainActivity a, LinearLayout slot, List<Today.Part> ps, int[] done) {
        int[] g = a.goals();
        if (g == null && ps.isEmpty() && done[0] == 0) return;
        int fill = solid(Ui.ACCENT);
        LinearLayout day = coloured(a, Ui.ACCENT, ps.isEmpty() ? null : v -> ps.get(0).go.run());
        day.addView(Ui.text(a, "Today", 13, 0xFFFFFFFF));
        View ring = ring(a, g, 100, 0xFFFFFFFF, 0x55FFFFFF, 0xFFFFFFFF);
        if (ring != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ring.getLayoutParams());
            p.gravity = Gravity.CENTER_HORIZONTAL;
            p.topMargin = p.bottomMargin = Ui.dp(a, 10);
            day.addView(ring, p);
        }
        TextView h = Ui.text(a, says(g, ps, done), 16, 0xFFFFFFFF);
        h.setTypeface(Ui.bold());
        day.addView(h);
        String under = under(g, ps);
        if (!under.isEmpty()) day.addView(Ui.text(a, under, 12.5f, 0xFFFFFFFF));
        if (!ps.isEmpty()) {
            day.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1f));
            TextView b = Ui.button(a, done[0] > 0 ? "Go on" : "Start", v -> ps.get(0).go.run());
            b.setTextColor(Ui.mix(fill, 0xFF000000, 0.35f));
            b.setBackground(Ui.press(0xFFFFFFFF, 0, Ui.dp(a, Ui.RB)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.topMargin = Ui.dp(a, 12);
            day.addView(b, p);
        }
        if (ps.isEmpty()) { Kit.add(slot, day); return; }
        LinearLayout side = Ui.col(a), row = new LinearLayout(a) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)); }      // as high as its words, also where the page has room left
        };
        row.setClipChildren(false); side.setClipChildren(false);
        row.addView(day, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        for (int i = 0; i < Math.min(2, ps.size()); i++) {
            Today.Part p = ps.get(i);
            LinearLayout t = coloured(a, p.color, v -> p.go.run());
            t.addView(Ui.icon(a, p.icon, 22, 0xFFFFFFFF), new LinearLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22)));
            t.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1f));
            TextView n = Ui.text(a, String.valueOf(p.n), 27, 0xFFFFFFFF);
            n.setTypeface(Ui.bold());
            t.addView(n);
            t.addView(Ui.text(a, p.shortly, 13, 0xFFFFFFFF));
            t.setMinimumHeight(Ui.dp(a, 118));
            t.setContentDescription(p.name);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (i > 0) lp.topMargin = Ui.dp(a, 12);
            side.addView(t, lp);
        }
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        sp.leftMargin = Ui.dp(a, 12);
        row.addView(side, sp);
        Kit.add(slot, row, 12);
        if (ps.size() < 3) return;
        List<View> rest = new ArrayList<>();
        for (Today.Part p : ps.subList(2, ps.size())) rest.add(half(a, Kit.tint(a, p.icon, p.color, 40), String.valueOf(p.n), p.shortly, p.name, p.go));
        Kit.add(slot, Kit.even(Kit.grid(a, rest, Kit.bigText(a) ? 1 : 2, 12)), 12);
    }

    /** Half the width: a picture, a name and one line. */
    static LinearLayout half(MainActivity a, View pic, String title, String sub, String says, Runnable go) {
        LinearLayout c = Kit.card(a, v -> go.run());
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12));
        c.addView(pic);
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 11), 0, 0, 0);
        TextView h = Ui.text(a, title, 15, Ui.TEXT);
        h.setTypeface(Ui.medium());
        h.setMaxLines(2);
        h.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(h);
        TextView s = Ui.text(a, sub, 12.5f, Ui.DIM);
        s.setMaxLines(2);
        s.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(s);
        c.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        c.setContentDescription(says);
        return c;
    }

    private static LinearLayout coloured(MainActivity a, int color, View.OnClickListener l) {
        LinearLayout t = Ui.col(a);
        int c = solid(color);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{c, Ui.mix(c, 0xFF000000, 0.28f)});
        g.setCornerRadius(Ui.dp(a, 20));
        t.setBackground(l == null ? g : new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), g, Ui.round(0xFFFFFFFF, Ui.dp(a, 20))));
        t.setPadding(Ui.dp(a, 14), Ui.dp(a, 13), Ui.dp(a, 14), Ui.dp(a, 14));
        Ui.lift(t, 4);
        if (l != null) { t.setOnClickListener(l); Ui.springy(t); }
        return t;
    }

    /** A colour dark enough for white letters on it (contrast 4.5 to 1). */
    static int solid(int c) {
        for (int i = 0; i < 40 && 1.05f / (android.graphics.Color.luminance(c) + 0.05f) < 4.5f; i++) c = Ui.mix(c, 0xFF000000, 0.05f);
        return c;
    }

    // ---------------------------------------------------------------- the goal in words and as a ring
    /** The ring of the goal that is set (cards before minutes); null when there is none. */
    private static View ring(MainActivity a, int[] g, int dp, int on, int track, int text) {
        if (g == null || g[1] == 0 && g[3] == 0) return null;
        boolean cards = g[1] > 0;
        Motion.Ring r = new Motion.Ring(a, cards ? g[0] : g[2], cards ? g[1] : g[3], cards ? "cards made" : "minutes", on, track, text, 0);
        r.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, dp), Ui.dp(a, dp)));
        return r;
    }

    private static String says(int[] g, List<Today.Part> ps, int[] done) {
        if (g != null && g[1] > 0) { int n = g[1] - g[0]; return n <= 0 ? "Goal reached" : n + (n == 1 ? " card" : " cards") + " to your goal"; }
        if (g != null && g[3] > 0) { int n = g[3] - g[2]; return n <= 0 ? "Goal reached" : n + " min to your goal"; }
        return ps.isEmpty() ? done[0] > 0 ? "Nothing left for today" : "Nothing waits today" : "About " + minutes(ps) + " min";
    }

    private static String under(int[] g, List<Today.Part> ps) {
        List<String> w = new ArrayList<>();
        if (g != null && g[1] > 0 && g[3] > 0) w.add(g[2] + " of " + g[3] + " min");
        else if (g != null && g[1] + g[3] > 0 && !ps.isEmpty()) w.add("about " + minutes(ps) + " min to do");
        if (g != null && g[4] > 0) w.add(g[4] + (g[4] == 1 ? " day" : " days") + " in a row");
        return String.join(" · ", w);
    }

    private static int minutes(List<Today.Part> ps) { int m = 0; for (Today.Part p : ps) m += p.min; return m; }

    // ---------------------------------------------------------------- a line from your shows
    private static final class Line { String word = "", text, from; int n; File video; double start; Cards.Request card; }

    private static String lineOf = "";                                      // the day and language LINE is for; it stays the same all day
    private static Line line;

    static void forgetForTest() { lineOf = ""; line = null; }

    /** A line of a video on the phone with a word that keeps coming up and has no card yet; without one, a line you marked. */
    static void line(MainActivity a, LinearLayout page) {
        App app = App.get();
        String lang = app.lang(), key = Stopwatch.day(System.currentTimeMillis()) + lang + app.prefs().getString(app.lk("pc_trouble"), "").hashCode();
        LinearLayout slot = Ui.col(a);
        slot.setClipChildren(false); slot.setClipToPadding(false);
        page.addView(slot);
        if (key.equals(lineOf)) { if (line != null) draw(a, slot, lang, line); return; }
        lineOf = key; line = null;
        String raw = app.prefs().getString(app.lk("pc_trouble"), "");
        app.bg(() -> {
            Line got;
            try { got = find(a, lang, raw); } catch (RuntimeException e) { android.util.Log.w("Glossa", "line of the day", e); return; }
            app.post(() -> {
                if (got == null || !key.equals(lineOf)) return;
                line = got;
                if (slot.isAttachedToWindow()) draw(a, slot, lang, got);
            });
        });
    }

    private static Line find(MainActivity a, String lang, String raw) {
        List<String[]> ws = new ArrayList<>();
        for (String l : raw.split("\n")) { String[] p = l.split("\t"); if (p.length > 1 && !p[0].isEmpty()) ws.add(p); }
        int day = (int) (System.currentTimeMillis() / 86400000L);
        if (!ws.isEmpty()) Collections.rotate(ws, -(day % ws.size()));           // another word each day
        for (String[] w : ws.subList(0, Math.min(4, ws.size()))) {
            Lookup.Hit best = null;
            for (Lookup.Hit h : Lookup.find(a, lang, Collections.singleton(w[0].toLowerCase(Locale.ROOT)), 12, true))
                if (h.text.length() < 110 && (best == null || cost(h) < cost(best))) best = h;
            if (best == null) continue;
            Clips.Clip c = Clips.of(best);
            Line x = new Line();
            x.word = w[0]; x.text = best.text.trim(); x.from = c.where(); x.video = best.video; x.start = c.start; x.card = c.card(lang);
            try { x.n = Integer.parseInt(w[1].trim()); } catch (NumberFormatException ignored) { }
            return x;
        }
        List<Line> marked = new ArrayList<>();
        for (File f : MainActivity.videosIn(lang)) for (Marks.Line m : Marks.list(f.getName())) {
            if (!m.marked() || m.text == null || m.text.trim().isEmpty() || m.text.length() > 110) continue;
            Line x = new Line();
            x.text = m.text.trim(); x.from = Player.niceName(f) + " · " + Ui.time(m.start); x.video = f; x.start = m.start;
            marked.add(x);
        }
        return marked.isEmpty() ? null : marked.get(day % marked.size());
    }

    /** Few other unknown words, and neither a scrap nor a speech. */
    private static int cost(Lookup.Hit h) { return h.unknown * 40 + Math.abs(h.text.length() - 45); }

    private static void draw(MainActivity a, LinearLayout slot, String lang, Line x) {
        slot.removeAllViews();
        LinearLayout c = Kit.card(a, v -> {
            if (x.word.isEmpty()) play(a, x); else WordSheet.show(a, lang, x.word, x.card, a::changed);
        });
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout t = Ui.col(a);
        TextView k = Ui.text(a, "A line from your shows", 12.5f, Ui.mix(Ui.ACCENT, Ui.TEXT, Ui.LIGHT ? 0f : 0.25f));
        k.setTypeface(Ui.medium());
        t.addView(k);
        SpannableString s = new SpannableString(x.text);
        int at = x.word.isEmpty() ? -1 : x.text.toLowerCase(Locale.ROOT).indexOf(x.word.toLowerCase(Locale.ROOT));
        if (at >= 0 && at + x.word.length() <= x.text.length()) {
            s.setSpan(new UnderlineSpan(), at, at + x.word.length(), 0);
            s.setSpan(new ForegroundColorSpan(Ui.mix(Ui.ACCENT, Ui.TEXT, 0.2f)), at, at + x.word.length(), 0);
        }
        TextView q = Ui.text(a, s, 19, Ui.TEXT);
        q.setTypeface(Typeface.create(Typeface.SERIF, Typeface.NORMAL));
        q.setPadding(0, Ui.dp(a, 5), 0, Ui.dp(a, 5));
        t.addView(q);
        t.addView(Ui.text(a, (x.word.isEmpty() ? "" : x.word + (x.n > 1 ? " came up " + x.n + " times · " : " · ")) + x.from, 12.5f, Ui.DIM));
        c.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView go = Ui.icon(a, R.drawable.ic_pl_play, 20, Ui.onTonal());
        go.setBackground(Ui.press(Ui.tonal(), 0, Ui.dp(a, 99)));
        go.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        go.setContentDescription("Hear the line");
        go.setOnClickListener(v -> play(a, x));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(a, 46), Ui.dp(a, 46));
        p.leftMargin = Ui.dp(a, 12);
        c.addView(Ui.springy(go), p);
        Kit.add(slot, Guide.spot(c, "homeline"));
    }

    private static void play(MainActivity a, Line x) {
        a.startActivity(new Intent(a, Player.class).putExtra("path", x.video.getPath()).putExtra("at", x.start));
    }
}
