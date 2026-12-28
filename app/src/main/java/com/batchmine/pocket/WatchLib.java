package com.batchmine.pocket;

import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.BookSort;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Meta;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Plain;
import com.batchmine.pocket.core.SeriesSort;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The PC's series on Watch → Library (24 Dec 2026): as posters, wide pictures or a list, with the PC library's orders, its lists (Watching, New, Finished) and
 *  filters. How easy a series is, its level, tags and your stars come from the PC's own library. */
final class WatchLib {
    private WatchLib() { }

    static final class S extends SeriesSort.Row { PcVideos.Series s; Map<String, Object> pc = new HashMap<>(); }

    private static String find = "", tag = "", level = "";
    private static int list, shown = 60;

    /** The Library, at one of its lists. */
    static void at(int l) { reset(); list = l; }

    static void reset() { find = tag = level = ""; list = 0; shown = 60; }

    private static SharedPreferences sp() { return App.get().prefs(); }
    private static String sort() { return sp().getString("wlib_sort", "smart"); }
    private static int view() { return sp().getInt("wlib_view", 0); }                 // 0 posters, 1 wide pictures, 2 list

    /** The PC's id of a folder, as its video list gives it with every episode. */
    static String idOf(String dir) {
        try {
            StringBuilder b = new StringBuilder();
            for (byte x : java.security.MessageDigest.getInstance("SHA-1").digest(dir.getBytes(StandardCharsets.UTF_8))) b.append(String.format("%02x", x));
            return b.substring(0, 16);
        } catch (java.security.NoSuchAlgorithmException e) { return ""; }
    }

    /** The PC's own list of series, by the id of each folder (its seasons' folders too). */
    static Map<String, Map<String, Object>> library(MainActivity a, String lang) {
        PcMore.refresh("series_" + lang, "/api/series?lang=" + PcLink.enc(lang), 30 * 60000L, a::changedLater);
        Map<String, Map<String, Object>> by = new HashMap<>();
        for (Object o : Json.arr(PcMore.raw("series_" + lang).get("series"))) {
            Map<String, Object> x = Json.obj(o);
            by.put(idOf(Json.str(x.get("dir"), "")), x);
            if (!Json.str(x.get("show"), "").isEmpty()) by.put(idOf(Json.str(x.get("show"), "")), x);
            for (String d : Json.obj(x.get("season_names")).keySet()) by.putIfAbsent(idOf(d), x);
        }
        return by;
    }

    /** What the edit page needs to know of a series: its name, its key here and on the PC ("" = the PC does not have it), and its covers. */
    static EditInfo.Of info(String name, Map<String, Object> pc, List<String> pics, List<String> frames, Runnable renamed) {
        String lang = App.get().lang(), dir = Json.str(pc.get("dir"), "");
        EditInfo.Of of = new EditInfo.Of(false, Details.seriesKey(name), lang);
        of.first = name;
        of.title = SeriesPage.shown(name);
        of.pckey = dir.isEmpty() ? "" : "series:" + dir;
        of.pc = Json.obj(pc.get("meta"));
        of.cover = new CoverPick.Of(false, OwnCover.series(name), of.title, "", lang);
        of.cover.pc = of.pckey;
        of.cover.frames.addAll(frames);
        of.pics.addAll(pics);
        of.rename = t -> { SeriesPage.rename(name, t); renamed.run(); };
        return of;
    }

    static List<S> series(MainActivity a, List<PcVideos.Series> pcs) {
        String lang = App.get().lang();
        Map<String, Map<String, Object>> by = library(a, lang);
        Map<String, Map<String, Object>> det = Details.all();
        List<S> out = new ArrayList<>();
        for (PcVideos.Series s : pcs) {
            S r = new S();
            r.s = s; r.name = SeriesPage.shown(s.name); r.eps = s.total(); r.film = s.eps.size() == 1; r.completed = s.show != null && s.show.completed; r.done = s.done(); r.copies = s.copies(); r.last = s.touched();
            for (PcVideos.Item i : s.eps) { r.size += i.size; r.begun |= i.done || i.pos > 5; }
            Map<String, Object> x = by.get(s.key), m = det.get(Details.seriesKey(s.folder(s.next())));
            if (x != null) {
                r.pc = x;
                r.known = (int) Math.floor(Json.num(Json.obj(x.get("ease")).get("pct"), -1));
                r.cards = (int) Json.num(x.get("cards"), 0);
                if (m == null || m.isEmpty()) m = Json.obj(x.get("meta"));
            }
            if (m != null) {
                r.level = Json.str(m.get("level"), "");
                r.tags = Meta.list(m, "tags");
                r.stars = (int) Json.num(m.get("rating"), 0);
                r.year = BookSort.year(Json.str(m.get("aired"), ""));
            }
            out.add(r);
        }
        return out;
    }

    private static boolean passes(S r) {
        String all = Plain.of(r.name + " " + String.join(" ", r.tags));
        for (String w : Plain.of(find).trim().split("\\s+")) if (!all.contains(w)) return false;
        return (tag.isEmpty() || r.tags.contains(tag)) && (level.isEmpty() || r.level.equals(level));
    }

    // ---------------------------------------------------------------- the page's part
    static void add(MainActivity a, LinearLayout l, List<PcVideos.Series> pcs) {
        if (pcs.isEmpty()) return;
        List<S> all = series(a, pcs);
        Ui.add(l, Kit.sectionHead(a, PcVideos.offline ? "On the PC (it does not answer now)" : "From your PC", "Refresh",
                v -> PcVideos.refresh(App.get().lang(), true, () -> { Ui.toast(a, PcVideos.offline ? "The PC does not answer" : "Up to date"); a.changed(); })), 6);
        LinearLayout lists = Ui.col(a), res = Ui.col(a);
        Runnable draw = () -> { fillLists(a, lists, all); fill(a, res, all); };
        if (all.size() > 6) Ui.add(l, Kit.search(a, find, "Find a series", s -> { find = s; shown = 60; draw.run(); }), 10); else find = "";
        Ui.add(l, lists, 10);
        LinearLayout bar = Ui.row(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        String by = SeriesSort.SORTS[0][1];
        for (String[] x : SeriesSort.SORTS) if (x[0].equals(sort())) by = x[1];
        String say = by.equals(SeriesSort.SORTS[0][1]) ? "Watch next" : by;
        bar.addView(Kit.iconChip(a, R.drawable.ic_q_sort, say, "Sorted by: " + by, false, v -> choose(a, all)));
        Set<String> levels = new java.util.TreeSet<>(), tags = new java.util.TreeSet<>();
        for (S r : all) { if (!r.level.isEmpty()) levels.add(r.level); tags.addAll(r.tags); }
        if (!levels.isEmpty() || !tags.isEmpty()) {
            int n = (tag.isEmpty() ? 0 : 1) + (level.isEmpty() ? 0 : 1);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.leftMargin = Ui.dp(a, 8);
            bar.addView(Kit.iconChip(a, R.drawable.ic_q_filter, n == 0 ? "Filter" : "Filter · " + n, "Filter the series", n > 0, v -> filter(a, levels, tags)), p);
        } else tag = level = "";
        bar.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        bar.addView(Kit.views(a, new int[]{R.drawable.ic_q_covers, R.drawable.ic_mn_picture, R.drawable.ic_q_list}, new String[]{"Posters", "Wide pictures", "List"}, view(), i -> { sp().edit().putInt("wlib_view", i).apply(); a.changed(); }));
        Ui.add(l, bar, 12);
        l.addView(res);
        draw.run();
    }

    private static void fillLists(MainActivity a, LinearLayout box, List<S> all) {
        int[] n = new int[SeriesSort.LISTS.length];
        for (S r : all) if (passes(r)) for (int i = 0; i < n.length; i++) if (SeriesSort.inList(r, i)) n[i]++;
        box.removeAllViews();
        box.addView(Kit.lists(a, SeriesSort.LISTS, n, list, i -> { list = i; shown = 60; a.changed(); }));
    }

    private static void fill(MainActivity a, LinearLayout res, List<S> all) {
        res.removeAllViews();
        List<S> got = new ArrayList<>();
        for (S r : all) if (passes(r) && SeriesSort.inList(r, list)) got.add(r);
        SeriesSort.sort(got, sort());
        if (got.isEmpty()) {
            res.addView(Ui.hint(a, find.trim().isEmpty() ? "No series here with this choice." : "No series with “" + find.trim() + "” in its name."));
            res.addView(Ui.flat(a, "Show everything", v -> { reset(); a.changed(); }));
            return;
        }
        List<S> some = got.subList(0, Math.min(shown, got.size()));
        boolean big = a.getResources().getConfiguration().screenWidthDp >= 600;
        List<View> cells = new ArrayList<>();
        for (S r : some) cells.add(view() == 2 ? row(a, r) : view() == 1 ? wide(a, r) : poster(a, r));
        if (view() == 2) for (View v : cells) Ui.add(res, v, 2);
        else Kit.add(res, view() == 1 ? Kit.grid(a, cells, big ? 4 : 2, 10) : Kit.grid(a, cells, big ? 6 : 3, 14));
        if (got.size() > some.size()) res.addView(Ui.button(a, "Show more of " + got.size(), v -> { shown += 60; fill(a, res, all); }));
    }

    /** "next: S1 · Ep 3", "6 episodes", "all watched". */
    static String state(PcVideos.Series s) {
        PcVideos.Item n = s.next();
        int done = s.done(), all = s.total();
        return s.eps.size() == 1 ? (n.done ? "watched" : n.pos > 5 ? "at " + Ui.time(n.pos) : "film") : done >= all ? "all " + all + " watched" : s.finished() ? "completed"
                : done == 0 && n.pos < 5 ? (s.seasons() ? s.show.seasons.size() + " seasons · " : "") + all + " episodes" : "next: " + n.label();
    }

    static View poster(MainActivity a, S r) {
        LinearLayout c = Ui.col(a);
        FrameLayout pic = a.pcPicture(0, r.name, r.done / (float) Math.max(1, r.eps), r.s.pictures());
        FrameLayout f = new FrameLayout(a) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w) * 3 / 2, MeasureSpec.EXACTLY)); }
        };
        f.addView(pic, new FrameLayout.LayoutParams(-1, -1));
        if (r.known >= 0) f.addView(Ease.corner(a, r.known), corner(a, Gravity.BOTTOM | Gravity.END));
        if (r.copies > 0) f.addView(ReadLib.badge(a, R.drawable.ic_mn_down), corner(a, Gravity.BOTTOM | Gravity.START));
        c.addView(f, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView t = Ui.text(a, r.name, 13, Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(0, Ui.dp(a, 7), 0, 0);
        c.addView(t);
        TextView s = Ui.text(a, state(r.s), 12, Ui.DIM);
        Ui.oneLine(s);
        s.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(s);
        return tap(a, c, r);
    }

    private static FrameLayout.LayoutParams corner(MainActivity a, int g) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, g);
        int m = Ui.dp(a, 5);
        p.setMargins(m, m, m, m + Ui.dp(a, 4));
        return p;
    }

    static View wide(MainActivity a, S r) {
        return tap(a, Kit.tile(a, a.pcPicture(96, r.name, r.done / (float) Math.max(1, r.eps), r.s.broad()), r.name, state(r.s) + (r.copies > 0 ? " · ↓ " + r.copies : ""), null, null, true), r);
    }

    private static View row(MainActivity a, S r) {
        List<String> bits = new ArrayList<>();
        bits.add(state(r.s));
        if (r.done > 0 && !r.finished()) bits.add(r.done + " of " + r.eps + " watched");
        if (!r.level.isEmpty()) bits.add(r.level);
        if (r.copies > 0) bits.add("↓ " + r.copies);
        View end = r.known < 0 ? null : Ease.mark(a, r.known, false);
        if (end == null) bits.add(Ui.size(r.size));
        LinearLayout v = Kit.pictureRow(a, Kit.sized(a.pcPicture(0, r.name, r.done / (float) Math.max(1, r.eps), r.s.broad()), 92, 54), r.name, TextUtils.join(" · ", bits), end, null, null);
        v.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 12)));
        v.setPadding(0, Ui.dp(a, 7), 0, Ui.dp(a, 7));
        return tap(a, v, r);
    }

    private static View tap(MainActivity a, View v, S r) {
        v.setContentDescription(r.name + ", " + state(r.s) + (r.known >= 0 ? ", you know " + r.known + "% of its words" : ""));
        v.setOnClickListener(x -> a.toPcSeries(r.s.key));
        return v;
    }

    // ---------------------------------------------------------------- order and filters
    private static void choose(MainActivity a, List<S> all) {
        boolean ease = false;
        for (S r : all) ease |= r.known >= 0;
        List<String[]> of = new ArrayList<>();
        for (String[] x : SeriesSort.SORTS) if (ease || !x[0].matches("easy|hard|fit")) of.add(x);
        String[] names = new String[of.size()];
        int on = 0;
        for (int i = 0; i < names.length; i++) { names[i] = of.get(i)[1]; if (of.get(i)[0].equals(sort())) on = i; }
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), Ui.dp(a, 20));
        android.app.Dialog[] d = new android.app.Dialog[1];
        Ui.add(l, Kit.chips(a, names, on, i -> { sp().edit().putString("wlib_sort", of.get(i)[0]).apply(); Ui.dismiss(d[0]); a.changed(); }), 14);
        l.addView(Ui.hint(a, "Watch next: the series you are in, the last watched first, then new ones that suit you. The number on a poster is how many of its words you know."));
        d[0] = Ui.sheet(a, "Sort the series", Ui.scroll(a, l), false);
    }

    private static void filter(MainActivity a, Set<String> levels, Set<String> tags) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), Ui.dp(a, 20));
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            l.removeAllViews();
            if (!levels.isEmpty()) ReadLib.chips(a, l, "Level", ReadLib.with("Any", levels), level, k -> { level = k; a.changed(); draw[0].run(); });
            if (!tags.isEmpty()) ReadLib.chips(a, l, "Tag", ReadLib.with("Any", tags), tag, k -> { tag = k; a.changed(); draw[0].run(); });
        };
        draw[0].run();
        Ui.sheet(a, "Filter", Ui.scroll(a, l), false);
    }
}
