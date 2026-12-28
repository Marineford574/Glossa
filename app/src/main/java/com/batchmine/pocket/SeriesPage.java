package com.batchmine.pocket;

import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.BookSort;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Meta;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Shows;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** The page of one series or film (25 Dec 2026), the same for those of the PC and those of the phone: picture, cover and name, what to go on with, what
 *  can be done with it, how hard it is, what it is about, and its episodes by season. */
final class SeriesPage {
    /** One episode as the page shows it. */
    static final class Ep {
        int season = 0, no = -1, known = -1;
        String title = "", sub = "";
        float progress;
        boolean done;
        View picture, end;
        Runnable play, menu;
    }

    static final class Tab {
        final int at, done, of; final String label; final boolean on;
        Tab(int at, String label, int done, int of, boolean on) { this.at = at; this.label = label; this.done = done; this.of = of; this.on = on; }
    }

    static final class Act {
        final int icon; final String name, says; final Runnable then;
        Act(int icon, String name, String says, Runnable then) { this.icon = icon; this.name = name; this.says = says; this.then = then; }
    }

    private final MainActivity a;
    String name = "", resume = "", more = "", offline = "";
    int known = -1, done, next, total;                                       // total: how many episodes count
    String key = "";
    final List<Tab> tabs = new ArrayList<>();                                // the seasons of the PC, each with its own page; empty: the episodes say theirs
    boolean film;
    EditInfo.Of info;
    final List<Ep> eps = new ArrayList<>();
    final List<Act> acts = new ArrayList<>(), rest = new ArrayList<>();      // those in sight, those behind ⋯
    String[] wide = {}, tall = {};
    java.util.function.Supplier<View> still;                                  // the picture of a series without any from the PC
    Runnable play, back;

    private static final Map<String, Integer> SEASON = new HashMap<>();       // the season that is open, per series, while the app runs
    private static final java.util.Set<String> OPEN = new java.util.HashSet<>();   // descriptions shown whole

    SeriesPage(MainActivity a) { this.a = a; }

    /** The season that was opened on the page of KEY, else OTHER. */
    static int season(String key, int other) { return SEASON.getOrDefault("pc:" + key, other); }

    // ---------------------------------------------------------------- how much of an episode you know, from the PC
    /** {id of a video: % of its words you know}. */
    static Map<String, Integer> known(MainActivity a, String lang) {
        PcMore.refresh("vknown_" + lang, "/api/video/known?lang=" + PcLink.enc(lang), 6 * 3600000L, a::changedLater);
        Map<String, Object> m = PcMore.raw("vknown_" + lang);
        synchronized (KNOWN) {
            if (KNOWN_OF == m) return KNOWN;
            KNOWN.clear();
            PATHS.clear();
            KNOWN_OF = m;
            for (Map.Entry<String, Object> e : Json.obj(m.get("map")).entrySet()) { String id = WatchLib.idOf(e.getKey()); KNOWN.put(id, (int) Math.floor(Json.num(e.getValue(), -1))); PATHS.put(id, e.getKey()); }
            return KNOWN;
        }
    }

    private static final Map<String, Integer> KNOWN = new HashMap<>();
    /** {id: its path on the PC}, for the routes that want the path. */
    static final Map<String, String> PATHS = new HashMap<>();
    private static Map<String, Object> KNOWN_OF;

    // ---------------------------------------------------------------- the page
    View view() {
        LinearLayout page = new Columns(a);
        page.setPadding(0, 0, 0, Ui.dp(a, 24));
        Map<String, Object> m = EditInfo.known(info);
        if (total == 0) total = eps.size();
        page.addView(Columns.across(top(m)));
        int side = Ui.dp(a, 16);

        LinearLayout go = Ui.col(a);
        go.setPadding(side, Ui.dp(a, 14), side, 0);
        go.addView(Ui.primary(a, "▶  " + resume, v -> play.run()));
        if (!film && !eps.isEmpty()) {
            View bar = Ui.progress(a, done / (float) total);
            ((LinearLayout.LayoutParams) bar.getLayoutParams()).topMargin = Ui.dp(a, 12);
            go.addView(bar);
            TextView t = Ui.text(a, done == 0 ? total + " episodes, none watched yet" : done >= total ? "All " + total + " episodes watched" : done + " of " + total + " episodes watched", 13, Ui.DIM);
            t.setPadding(0, Ui.dp(a, 6), 0, 0);
            go.addView(t);
        }
        if (!offline.isEmpty()) go.addView(Ui.hint(a, offline));
        page.addView(Columns.across(go));

        if (!acts.isEmpty()) {
            List<View> ts = new ArrayList<>();
            for (Act x : acts) ts.add(Kit.tool(a, x.icon, x.name, x.says, null, v -> x.then.run()));
            block(page, Kit.tools(a, Math.min(4, Math.max(2, ts.size())), ts), 14);
        }
        String said = more;
        if (known >= 0) block(page, Ease.card(a, known, Json.str(m.get("level"), ""), said, null), 14);
        View about = about(m);
        if (about != null) block(page, about, 14);
        if (!film) episodes(page);
        return Ui.scroll(a, page);
    }

    private void block(LinearLayout page, View v, int above) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.leftMargin = p.rightMargin = Ui.dp(a, 16);
        p.topMargin = Ui.dp(a, above);
        page.addView(v, p);
    }

    /** The wide picture that runs into the page, over its foot the cover with the name beside it. */
    private View top(Map<String, Object> m) {
        FrameLayout f = new FrameLayout(a);
        int high = a.getResources().getConfiguration().screenWidthDp >= 600 ? 300 : 208;
        View pic;
        if (wide.length > 0) pic = a.pcPicture(0, name, 0f, wide); else pic = still.get();
        if (pic instanceof ViewGroup && ((ViewGroup) pic).getChildCount() > 1 && ((ViewGroup) pic).getChildAt(0) instanceof TextView) ((ViewGroup) pic).getChildAt(0).setVisibility(View.GONE);   // (no letters behind the name)
        pic.setClipToOutline(false);
        f.addView(pic, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, high)));
        View shade = new View(a);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x66000000, 0x00000000, Ui.BG & 0x00FFFFFF | 0x99000000, Ui.BG}));
        f.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, high)));

        LinearLayout bar = Ui.row(a);
        bar.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), 0);
        View b = round(R.drawable.ic_pl_back, "Back to Watch", v -> back.run());
        bar.addView(b);
        bar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        View pen = round(R.drawable.ic_mn_edit, "Edit the details and the cover", v -> EditInfo.show(a, info, a::changed));
        bar.addView(pen);
        if (!rest.isEmpty()) {
            View dots = round(R.drawable.ic_mn_more, "More for “" + name + "”", v -> menu());
            LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) dots.getLayoutParams();
            p.leftMargin = Ui.dp(a, 8);
            bar.addView(dots);
        }
        f.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        LinearLayout foot = Ui.row(a);
        foot.setGravity(Gravity.BOTTOM);
        foot.setPadding(Ui.dp(a, 16), Ui.dp(a, high - 76), Ui.dp(a, 16), 0);
        View cover = cover(104, 154);
        cover.setElevation(Ui.dp(a, 6));
        cover.setContentDescription("Cover of " + name + ", change it");
        cover.setOnClickListener(v -> CoverPick.show(a, info.cover, a::changed));
        foot.addView(cover);
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 14), 0, 0, 0);
        TextView h = Ui.text(a, name, 22, Ui.TEXT);
        h.setTypeface(Ui.bold());
        h.setMaxLines(3);
        h.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(h);
        List<String> bits = new ArrayList<>();
        for (Tab x : tabs) if (x.on) bits.add(x.label);
        for (String k : new String[]{"aired", "creator", "country"}) { String s = Json.str(m.get(k), ""); if (!s.isEmpty() && s.length() < 40) bits.add(s); }
        if (known < 0 && !Json.str(m.get("level"), "").isEmpty()) bits.add(Json.str(m.get("level"), ""));
        bits.add(film ? "Film" : eps.size() + " episodes");
        TextView s = Ui.text(a, TextUtils.join(" · ", bits), 13, Ui.DIM);
        s.setPadding(0, Ui.dp(a, 3), 0, Ui.dp(a, 2));
        t.addView(s);
        LinearLayout st = Ui.col(a);
        t.addView(st);
        LinearLayout.LayoutParams sp = (LinearLayout.LayoutParams) st.getLayoutParams();
        sp.leftMargin = -Ui.dp(a, 5);
        drawStars(st, (int) Json.num(m.get("rating"), 0));
        foot.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        f.addView(foot);
        return f;
    }

    private void drawStars(LinearLayout box, int n) {
        box.removeAllViews();
        box.addView(EditInfo.stars(a, n, 22, k -> { Map<String, Object> x = new LinkedHashMap<>(); x.put("rating", k); EditInfo.put(info, x); drawStars(box, k); }));
    }

    private View round(int icon, String says, View.OnClickListener l) {
        ImageView v = Ui.icon(a, icon, 22, 0xFFFFFFFF);
        int p = Ui.dp(a, 10);
        v.setPadding(p, p, p, p);
        v.setBackground(Ui.press(0x8C101216, 0, Ui.dp(a, 99)));
        v.setContentDescription(says);
        v.setOnClickListener(l);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, 42), Ui.dp(a, 42)));
        return v;
    }

    private View cover(int w, int h) {
        View pic = tall.length > 0 ? a.pcPicture(0, name, 0f, tall) : still.get();
        pic.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, w), Ui.dp(a, h)));
        return pic;
    }

    private void menu() {
        String[] names = new String[rest.size()];
        for (int i = 0; i < names.length; i++) names[i] = rest.get(i).name + (rest.get(i).says.isEmpty() ? "" : "\n" + rest.get(i).says);
        Ui.actions(a, new Ui.Head(cover(40, 58), name, film ? "Film" : done + " of " + total + " watched"), names, k -> rest.get(k).then.run());
    }

    /** What it is about, and its tags. null: nothing is known yet and there is nothing to ask. */
    private View about(Map<String, Object> m) {
        LinearLayout c = Kit.card(a, null);
        String d = Json.str(m.get("desc"), "");
        if (!d.isEmpty()) {
            boolean open = OPEN.contains(info.key);
            TextView t = Ui.text(a, d, 14.5f, Ui.mix(Ui.CARD, Ui.TEXT, 0.88f));
            t.setLineSpacing(0, 1.16f);
            t.setMaxLines(open ? 99 : 3);
            t.setEllipsize(TextUtils.TruncateAt.END);
            c.addView(t);
            if (d.length() > 130) {
                TextView all = Ui.text(a, open ? "Less" : "More", 13.5f, Ui.mix(Ui.ACCENT, Ui.TEXT, Ui.LIGHT ? 0f : 0.25f));
                all.setTypeface(Ui.medium());
                all.setPadding(0, Ui.dp(a, 6), Ui.dp(a, 20), Ui.dp(a, 2));
                View.OnClickListener flip = v -> { boolean o = OPEN.add(info.key) || !OPEN.remove(info.key); t.setMaxLines(o ? 99 : 3); all.setText(o ? "Less" : "More"); };
                all.setOnClickListener(flip);
                t.setOnClickListener(flip);
                c.addView(all);
            }
        }
        List<String> tags = Meta.list(m, "tags");
        if (!tags.isEmpty()) {
            Flow f = new Flow(a, 6);
            f.setPadding(0, c.getChildCount() > 0 ? Ui.dp(a, 10) : 0, 0, 0);
            for (String x : tags) f.addView(Kit.fact(a, x, ""));
            c.addView(f);
        }
        View ask = Details.suggested(a, info.key, a::changed);
        if (ask != null) c.addView(ask);
        if (c.getChildCount() == 0) return Kit.actionCard(a, "No details yet", "Description, tags, level and cover, from the internet or by hand", "Add", v -> EditInfo.show(a, info, a::changed));
        return c;
    }

    // ---------------------------------------------------------------- the episodes
    private void episodes(LinearLayout page) {
        TreeMap<Integer, List<Ep>> by = new TreeMap<>();
        for (Ep e : eps) by.computeIfAbsent(e.season, k -> new ArrayList<>()).add(e);
        int now = eps.isEmpty() ? 0 : eps.get(Math.max(0, Math.min(eps.size() - 1, next))).season;
        Integer chosen = SEASON.get(info.key);
        int on = chosen != null && by.containsKey(chosen) ? chosen : now;
        View head = Kit.sectionHead(a, "Episodes", null, null);
        block(page, head, 20);
        LinearLayout tabs = Ui.col(a), list = Ui.col(a);
        if (by.size() > 1 || !this.tabs.isEmpty()) block(page, tabs, 8);
        block(page, list, 10);
        Runnable[] draw = new Runnable[1];
        int[] at = {on};
        draw[0] = () -> {
            tabs.removeAllViews();
            LinearLayout r = Ui.row(a);
            for (Tab x : this.tabs) r.addView(chip(x.label, x.done, x.of, x.on, v -> { SEASON.put("pc:" + key, x.at); a.changed(); }));
            if (this.tabs.isEmpty()) for (Map.Entry<Integer, List<Ep>> s : by.entrySet()) {
                int seen = 0;
                for (Ep e : s.getValue()) if (e.done) seen++;
                r.addView(chip(s.getKey() <= 0 ? "Others" : "Season " + s.getKey(), seen, s.getValue().size(), s.getKey() == at[0], v -> { at[0] = s.getKey(); SEASON.put(info.key, s.getKey()); draw[0].run(); }));
            }
            tabs.addView(ReadLib.side(a, r));
            list.removeAllViews();
            for (Ep e : by.get(at[0])) { View v = row(e, eps.indexOf(e) == next && !e.done); if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v); Ui.add(list, v, 6); }
        };
        draw[0].run();
    }

    private View chip(String label, int seen, int of, boolean here, View.OnClickListener l) {
        TextView t = Ui.oneLine(Ui.text(a, label + "  " + (seen >= of ? "✓" : seen + "/" + of), 14, here ? Ui.onTonal() : Ui.DIM));
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(a, 15), 0, Ui.dp(a, 15), 0);
        t.setBackground(Ui.press(here ? Ui.tonal() : Kit.soft(), 0, Ui.dp(a, 99)));
        t.setSelected(here);
        t.setContentDescription((label.equals("Others") ? "Other episodes" : label) + ", " + seen + " of " + of + " watched");
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(a, 38));
        p.rightMargin = Ui.dp(a, 8);
        t.setLayoutParams(p);
        return t;
    }

    private final Map<Ep, View> rows = new HashMap<>();

    private View row(Ep e, boolean now) {
        View had = rows.get(e);
        if (had != null) return had;
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 2), Ui.dp(a, 8));
        r.setBackground(Ui.press(now ? Ui.mix(Ui.CARD, Ui.ACCENT, 0.13f) : 0x00000000, 0, Ui.dp(a, 16)));
        boolean big = Kit.bigText(a);
        FrameLayout pic = new FrameLayout(a);
        pic.addView(e.picture, new FrameLayout.LayoutParams(-1, -1));
        if (e.done) {
            View v = ReadLib.badge(a, R.drawable.ic_mn_check);
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22), Gravity.TOP | Gravity.END);
            p.setMargins(0, Ui.dp(a, 5), Ui.dp(a, 5), 0);
            e.picture.setAlpha(0.6f);
            pic.addView(v, p);
        }
        r.addView(pic, new LinearLayout.LayoutParams(Ui.dp(a, big ? 84 : 116), Ui.dp(a, big ? 50 : 66)));
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 4), 0);
        String no = e.no >= 0 ? "Episode " + e.no : "";
        if (!no.isEmpty() && !e.title.isEmpty()) {
            TextView k = Ui.text(a, now ? no + " · next" : no, 12, now ? Ui.mix(Ui.ACCENT, Ui.TEXT, Ui.LIGHT ? 0.1f : 0.3f) : Ui.DIM);
            k.setTypeface(Ui.medium());
            t.addView(k);
        }
        TextView h = Ui.text(a, e.title.isEmpty() ? no.isEmpty() ? name : no : e.title, 15, e.done ? Ui.mix(Ui.TEXT, Ui.DIM, 0.7f) : Ui.TEXT);
        h.setTypeface(Ui.medium());
        h.setMaxLines(2);
        h.setEllipsize(TextUtils.TruncateAt.END);
        t.addView(h);
        LinearLayout f = Ui.row(a);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(0, Ui.dp(a, 3), 0, 0);
        if (e.known >= 0 && !e.done) f.addView(Ease.small(a, e.known));
        TextView s = Ui.text(a, e.sub, 12, Ui.DIM);
        s.setMaxLines(big ? 2 : 1);
        s.setEllipsize(TextUtils.TruncateAt.END);
        if (f.getChildCount() > 0) s.setPadding(Ui.dp(a, 9), 0, 0, 0);
        f.addView(s, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        t.addView(f);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (e.end != null) r.addView(e.end, new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 48)));
        ImageView dots = Ui.icon(a, R.drawable.ic_mn_more, 20, Ui.DIM);
        dots.setPadding(Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14));
        dots.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 99)));
        dots.setContentDescription("More for " + (no.isEmpty() ? e.title : no));
        dots.setOnClickListener(v -> e.menu.run());
        r.addView(dots, new LinearLayout.LayoutParams(Ui.dp(a, 36), Ui.dp(a, 48)));
        r.setContentDescription((no.isEmpty() ? "" : no + ", ") + e.title + (e.done ? ", watched" : "") + (e.sub.isEmpty() ? "" : ", " + e.sub) + (e.known >= 0 ? ", " + Ease.says(e.known) : ""));
        r.setOnClickListener(v -> e.play.run());
        r.setOnLongClickListener(v -> { e.menu.run(); return true; });
        rows.put(e, r);
        return r;
    }

    // ---------------------------------------------------------------- names of your own for a series
    static String shown(String name) { return App.get().prefs().getString("stitle_" + Shows.key(name), name); }

    static void rename(String name, String to) {
        if (to.isEmpty() || to.equals(name)) App.get().prefs().edit().remove("stitle_" + Shows.key(name)).apply(); else App.get().prefs().edit().putString("stitle_" + Shows.key(name), to).apply();
    }
}
