package com.batchmine.pocket;

import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Plain;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The Listen tab (27 Dec 2026; podcasts were a page of Watch and a card at its foot): what to go on with, the episodes of every podcast in one list, and
 *  the podcasts as covers. */
final class PodPage {
    private PodPage() { }

    static final String[] PAGES = {"For you", "Episodes", "Podcasts"};
    static final String[] SORTS = {"New episodes first", "Heard last", "Most to hear", "By name"};
    static final String[] EP_SORTS = {"Newest first", "Oldest first", "Shortest first", "Longest first", "By podcast"};
    static final String[] LISTS = {"Not heard", "Begun", "On the phone", "Under 15 min", "With text", "Heard"};

    private static int page, list, shown = 40;
    private static String find = "";

    static void reset() { page = list = 0; shown = 40; find = ""; }
    static void at(int p) { page = p; shown = 40; find = ""; }

    /** The page as the guides name it; "Podcasts" shares the guide of the first. */
    static String key() { return page == 1 && !PcPods.shows(App.get().lang()).isEmpty() ? "listen/episodes" : "listen"; }

    static View view(MainActivity a, LinearLayout l) {
        List<PcPods.Show> ss = a.pods();
        a.jobsCard(l);
        if (ss.isEmpty()) return none(a, l);
        Kit.add(l, Kit.tabs(a, PAGES, page, i -> { at(i); a.changed(); }), 14);
        if (page == 1) episodes(a, l, ss); else if (page == 2) shows(a, l, ss); else home(a, l, ss);
        return Ui.scroll(a, l);
    }

    private static View none(MainActivity a, LinearLayout l) {
        App app = App.get();
        View waits = Later.card(a, a::changed);
        if (waits != null) Ui.add(l, waits, 14);
        Kit.add(l, Kit.actionCard(a, "Find podcasts", "For learners, by name, or the most heard ones. New episodes come to the phone by themselves.", "Find", v -> PodFind.open(a)));
        if (app.pc() == null) Kit.add(l, Kit.actionCard(a, "Link the PC", "Its podcasts and the condensed audio of your series then show here too, to stream or to copy.", "Link", v -> a.toSettings()));
        else l.addView(Ui.hint(a, !PcPods.asked(app.lang()) ? "Asking the PC for its podcasts…" : PcPods.offline ? "The PC does not answer. Its podcasts show here once it was reached."
                : "No podcasts in " + Kit.langName(app.lang()) + " yet. Find some here or on the PC, or open a series in Watch and tap “Only the talk”."));
        return Ui.scroll(a, l);
    }

    // ---------------------------------------------------------------- For you
    private static void home(MainActivity a, LinearLayout l, List<PcPods.Show> ss) {
        List<PcPods.Ep> going = new ArrayList<>(), here = new ArrayList<>(), fresh = new ArrayList<>();
        for (PcPods.Show s : ss) for (PcPods.Ep e : s.eps) { if (e.started()) going.add(e); else if (e.copy && !e.done) here.add(e); else if (!e.done && !s.series()) fresh.add(e); }
        going.sort((x, y) -> Long.compare(y.touched, x.touched));
        fresh.sort((x, y) -> Long.compare(y.date, x.date));
        if (!going.isEmpty()) Kit.add(l, hero(a, going.get(0), "Continue listening"));
        for (int i = 1; i < Math.min(3, going.size()); i++) Ui.add(l, a.podRow(going.get(i), true), 8);
        View waits = Later.card(a, a::changed);
        if (waits != null) Ui.add(l, waits, 14);
        List<PcPods.Show> pods = new ArrayList<>(), sound = new ArrayList<>();
        for (PcPods.Show s : ss) (s.series() ? sound : pods).add(s);
        if (!pods.isEmpty()) shelf(a, l, "Your podcasts", pods);
        if (!here.isEmpty()) {
            Ui.add(l, Kit.sectionHead(a, "Ready on the phone", here.size() > 4 ? "All " + here.size() : null, v -> { at(1); list = 2; a.changed(); }), 6);
            for (PcPods.Ep e : here.subList(0, Math.min(4, here.size()))) Ui.add(l, a.podRow(e, true), 8);
        }
        if (!fresh.isEmpty()) {
            Ui.add(l, Kit.sectionHead(a, "New episodes", fresh.size() > 5 ? "All " + fresh.size() : null, v -> { at(1); list = 0; a.changed(); }), 6);
            for (PcPods.Ep e : fresh.subList(0, Math.min(5, fresh.size()))) Ui.add(l, a.podRow(e, true), 8);
        }
        if (!sound.isEmpty()) shelf(a, l, "Your series as sound", sound);
        Kit.add(l, Kit.actionCard(a, "Find more podcasts", "For learners, by name, or the most heard ones", "Find", v -> PodFind.open(a)), 10);
    }

    /** Covers side by side. */
    private static void shelf(MainActivity a, LinearLayout l, String title, List<PcPods.Show> ss) {
        List<PcPods.Show> by = new ArrayList<>(ss);
        sort(by, 0);
        Ui.add(l, Kit.sectionHead(a, title, "All " + ss.size(), v -> { at(2); a.changed(); }), 6);
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.TOP);
        for (PcPods.Show s : by.subList(0, Math.min(12, by.size()))) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(a, 124), ViewGroup.LayoutParams.WRAP_CONTENT);
            p.rightMargin = Ui.dp(a, 12);
            r.addView(cover(a, s), p);
        }
        Kit.add(l, ReadLib.side(a, r));
    }

    /** A podcast as its square cover, at its corner how many are not heard yet. */
    private static View cover(MainActivity a, PcPods.Show s) {
        int fresh = s.fresh(), copies = s.copies();
        LinearLayout c = Ui.col(a);
        FrameLayout f = new FrameLayout(a) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w), MeasureSpec.EXACTLY)); }
        };
        f.addView(a.podPicture(s, 0f), new FrameLayout.LayoutParams(-1, -1));
        if (fresh > 0) {
            TextView n = Ui.text(a, fresh > 99 ? "99+" : String.valueOf(fresh), 12, Ui.ON_ACC);
            n.setTypeface(Ui.bold());
            n.setGravity(Gravity.CENTER);
            n.setMinWidth(Ui.dp(a, 24));
            n.setPadding(Ui.dp(a, 7), Ui.dp(a, 2), Ui.dp(a, 7), Ui.dp(a, 3));
            n.setBackground(Ui.round(Ui.ACCENT, Ui.dp(a, 99)));
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
            p.topMargin = p.rightMargin = Ui.dp(a, 6);
            f.addView(n, p);
        }
        c.addView(f, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView t = Ui.text(a, s.title, 13, Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(0, Ui.dp(a, 7), 0, 0);
        c.addView(t);
        String sub = (fresh > 0 ? s.eps.size() + (s.eps.size() == 1 ? " episode" : " episodes") : "all heard") + (copies > 0 ? " · ↓ " + copies : "");
        c.addView(Ui.oneLine(Ui.text(a, sub, 12, Ui.DIM)));
        c.setContentDescription(s.title + ", " + (fresh > 0 ? fresh + " not heard" : "all heard") + (copies > 0 ? ", " + copies + " on the phone" : ""));
        c.setOnClickListener(v -> a.toPod(s.id));
        return Ui.springy(c);
    }

    /** What to go on with: its cover, where you are, and one round button. */
    static View hero(MainActivity a, PcPods.Ep e, String label) {
        int own = Covers.hue(e.show.title);
        LinearLayout c = Ui.row(a);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14));
        c.setBackground(Ui.press(Ui.mix(Ui.CARD, own, Ui.LIGHT ? 0.14f : 0.38f), 0, Ui.dp(a, 20)));
        Ui.lift(c, 5);
        boolean big = Kit.bigText(a);
        c.addView(Kit.sized(a.podPicture(e.show, 0f), big ? 72 : 104, big ? 72 : 104));
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 10), 0);
        TextView k = Ui.text(a, label, 12, Ui.mix(Ui.ACCENT, Ui.TEXT, Ui.LIGHT ? 0.1f : 0.35f));
        k.setTypeface(Ui.bold());
        t.addView(k);
        TextView h = Ui.text(a, e.title, 16, Ui.TEXT);
        h.setTypeface(Ui.bold());
        h.setMaxLines(big ? 3 : 2);
        h.setEllipsize(android.text.TextUtils.TruncateAt.END);
        h.setPadding(0, Ui.dp(a, 3), 0, Ui.dp(a, 3));
        t.addView(h);
        t.addView(Ui.oneLine(Ui.text(a, e.show.title, 13, Ui.mix(Ui.DIM, Ui.TEXT, 0.3f))));
        String st = MainActivity.podState(e);
        if (!st.isEmpty() || e.copy) t.addView(Ui.text(a, st + (e.copy ? (st.isEmpty() ? "" : " · ") + "on the phone" : ""), 12, Ui.mix(Ui.DIM, Ui.TEXT, 0.3f)));
        if (e.started() && e.dur > 30) { View b = Ui.progress(a, (float) (e.pos / e.dur)); ((LinearLayout.LayoutParams) b.getLayoutParams()).topMargin = Ui.dp(a, 8); t.addView(b); }
        c.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        android.widget.ImageView go = Ui.icon(a, R.drawable.ic_pl_play, 26, Ui.ON_ACC);
        go.setBackground(Ui.press(Ui.ACCENT, 0, Ui.dp(a, 99)));
        go.setPadding(Ui.dp(a, 13), Ui.dp(a, 13), Ui.dp(a, 13), Ui.dp(a, 13));
        go.setContentDescription("Play " + e.title);
        go.setOnClickListener(v -> PcPods.play(a, e, -1));
        c.addView(Ui.springy(go), new LinearLayout.LayoutParams(Ui.dp(a, 52), Ui.dp(a, 52)));
        c.setContentDescription(e.title + ", " + label);
        c.setOnClickListener(v -> PcPods.play(a, e, -1));
        return c;
    }

    // ---------------------------------------------------------------- Episodes
    static boolean in(PcPods.Ep e, int list) {
        switch (list) {
            case 0: return !e.done && !e.started();
            case 1: return e.started();
            case 2: return e.copy;
            case 3: return !e.done && e.dur > 0 && e.dur - (e.started() ? e.pos : 0) <= 15 * 60;
            case 4: return e.lines();
            default: return e.done;
        }
    }

    /** BY: the place in EP_SORTS. What has no date or no length comes last. */
    static void order(List<PcPods.Ep> l, int by) {
        Comparator<PcPods.Ep> date = Comparator.comparing((PcPods.Ep e) -> e.date <= 0), dur = Comparator.comparing((PcPods.Ep e) -> e.dur <= 0);
        l.sort(by == 1 ? date.thenComparingLong(e -> e.date) : by == 2 ? dur.thenComparingDouble(e -> e.dur) : by == 3 ? dur.thenComparingDouble(e -> -e.dur)
                : by == 4 ? Comparator.comparing((PcPods.Ep e) -> e.show.title.toLowerCase(Locale.ROOT)) : date.thenComparingLong(e -> -e.date));
    }

    private static boolean named(String s) {
        String all = Plain.of(s);
        for (String w : Plain.of(find).trim().split("\\s+")) if (!all.contains(w)) return false;
        return true;
    }

    private static SharedPreferences sp() { return App.get().prefs(); }

    private static void episodes(MainActivity a, LinearLayout l, List<PcPods.Show> ss) {
        LinearLayout lists = Ui.col(a), res = Ui.col(a);
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            List<PcPods.Ep> all = new ArrayList<>(), got = new ArrayList<>();
            for (PcPods.Show s : ss) for (PcPods.Ep e : s.eps) if (named(e.title + " " + s.title)) all.add(e);
            int[] n = new int[LISTS.length];
            for (PcPods.Ep e : all) for (int i = 0; i < n.length; i++) if (in(e, i)) { n[i]++; if (i == list) got.add(e); }
            order(got, sp().getInt("pod_eps_sort", 0));
            lists.removeAllViews();
            lists.addView(Kit.lists(a, LISTS, n, list, i -> { list = i; shown = 40; draw[0].run(); }));
            res.removeAllViews();
            if (got.isEmpty()) res.addView(Ui.hint(a, find.trim().isEmpty() ? "No episode here now." : "No episode with “" + find.trim() + "”."));
            for (PcPods.Ep e : got.subList(0, Math.min(shown, got.size()))) Ui.add(res, a.podRow(e, true), 8);
            if (got.size() > shown) res.addView(Ui.button(a, "Show more of " + got.size(), v -> { shown += 60; draw[0].run(); }));
        };
        Ui.add(l, Kit.search(a, find, "Find an episode", s -> { find = s; shown = 40; draw[0].run(); }), 10);
        Ui.add(l, lists, 10);
        Ui.add(l, side(a, Kit.sorter(a, "pod_eps_sort", EP_SORTS, a::changed), null), 12);
        l.addView(res);
        draw[0].run();
    }

    private static View side(MainActivity a, View left, View right) {
        if (Kit.bigText(a) && right != null) { Flow f = new Flow(a, 8); f.addView(left); f.addView(right); return f; }     // side by side they are cut off
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(left);
        r.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1f));
        if (right != null) r.addView(right);
        return r;
    }

    // ---------------------------------------------------------------- Podcasts
    /** BY: the place in SORTS. */
    static void sort(List<PcPods.Show> l, int by) {
        Collator c = Collator.getInstance(Locale.ROOT);
        c.setStrength(Collator.PRIMARY);
        Comparator<PcPods.Show> name = (x, y) -> c.compare(x.title, y.title);
        l.sort(by == 3 ? name : (by == 1 ? Comparator.comparingLong((PcPods.Show s) -> -s.touched()) : by == 2 ? Comparator.comparingInt((PcPods.Show s) -> -s.fresh())
                : Comparator.comparing((PcPods.Show s) -> s.fresh() == 0).thenComparingLong(s -> -Math.max(s.touched() / 1000, newest(s)))).thenComparing(name));
    }

    /** The day of its newest episode not heard yet (seconds). */
    private static long newest(PcPods.Show s) { long t = 0; for (PcPods.Ep e : s.eps) if (!e.done) t = Math.max(t, e.date); return t; }

    private static void shows(MainActivity a, LinearLayout l, List<PcPods.Show> ss) {
        LinearLayout res = Ui.col(a);
        int cols = a.getResources().getConfiguration().screenWidthDp >= 600 ? 5 : Kit.bigText(a) ? 2 : 3;
        Runnable draw = () -> {
            res.removeAllViews();
            List<PcPods.Show> by = new ArrayList<>(ss);
            sort(by, sp().getInt("pod_sort", 0));
            for (boolean series : new boolean[]{false, true}) {
                List<View> cells = new ArrayList<>();
                for (PcPods.Show s : by) if (s.series() == series && named(s.title)) cells.add(cover(a, s));
                if (cells.isEmpty()) continue;
                Ui.add(res, Kit.sectionHead(a, (series ? "Your series as sound" : "Your podcasts") + (PcPods.offline ? " (the PC does not answer now)" : ""), null, null), 10);
                Kit.add(res, Kit.grid(a, cells, cols, 14));
            }
            if (res.getChildCount() == 0) res.addView(Ui.hint(a, "No podcast with that name."));
        };
        if (ss.size() > 6) Ui.add(l, Kit.search(a, find, "Find a podcast", s -> { find = s; draw.run(); }), 10); else find = "";
        View again = Kit.assist(a, "Refresh", "Look for new episodes", false, v -> PcPods.refresh(App.get().lang(), true, () -> { Ui.toast(a, PcPods.offline ? "The PC does not answer" : "Up to date"); a.changed(); }));
        Ui.add(l, side(a, Kit.sorter(a, "pod_sort", SORTS, a::changed), again), 14);
        draw.run();
        l.addView(res);
        Kit.add(l, Kit.actionCard(a, "Find more podcasts", "For learners, by name, or the most heard ones", "Find", v -> PodFind.open(a)), 10);
    }
}
