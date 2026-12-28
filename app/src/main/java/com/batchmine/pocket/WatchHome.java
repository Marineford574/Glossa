package com.batchmine.pocket;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.SeriesSort;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Series and films on the first page of Watch (28 Dec 2026): what you are in the middle of, then those not begun yet, then films. The user chose
 *  "List and covers" from drawings, with the two others to change to in Settings. */
final class WatchHome {
    private WatchHome() { }

    static final String[] KEYS = {"list", "cards", "posters"}, NAMES = {"List and covers", "Wide cards", "Shelves of covers"};

    static int look() { return Math.max(0, Arrays.asList(KEYS).indexOf(App.get().prefs().getString("watch_home", KEYS[0]))); }

    /** One thing to go on with, begin or open: a series or film of the PC, or a video of the phone. */
    private static final class One {
        String name, sub, count = "";
        float part;
        long last;
        WatchLib.S of;                                // null: a video of the phone
        Runnable play, open;
        java.util.function.Supplier<FrameLayout> tall, wide;
    }

    private static One of(MainActivity a, WatchLib.S r) {
        One o = new One();
        PcVideos.Item i = r.s.next();
        o.of = r; o.name = r.name; o.last = r.last;
        float dur = i.here == null ? 0 : App.get().prefs().getFloat("vdur_" + i.here.getName(), 0);
        String at = i.pos <= 5 || i.done ? "" : dur > 30 ? Ui.time(Math.max(0, dur - i.pos)) + " left" : "at " + Ui.time(i.pos);
        if (r.film) {
            o.sub = at.isEmpty() ? WatchLib.state(r.s) : at;
            o.part = i.done ? 1f : dur > 30 ? (float) (i.pos / dur) : 0f;
        } else {
            o.sub = r.begun && !r.finished() ? at.isEmpty() ? i.subject() : i.label() + " · " + at : WatchLib.state(r.s);
            o.part = r.done / (float) Math.max(1, r.eps);
            if (r.begun) o.count = r.done + " of " + r.eps;
        }
        o.play = () -> a.playPc(r.s, i);
        o.open = () -> a.toPcSeries(r.s.key);
        o.tall = () -> a.pcPicture(0, r.name, 0f, r.s.pictures());
        o.wide = () -> a.pcPicture(0, r.name, o.part, r.begun ? r.s.frame(i) : r.s.broad());
        return o;
    }

    /** FS: the phone's own videos (null: not known yet). */
    static void add(MainActivity a, LinearLayout l, List<PcVideos.Series> pcs, File[] fs) {
        List<WatchLib.S> all = WatchLib.series(a, pcs);
        SeriesSort.sort(all, "smart");
        List<One> on = new ArrayList<>(), fresh = new ArrayList<>(), films = new ArrayList<>();
        int going = 0, news = 0, movies = 0;
        for (WatchLib.S r : all) {
            boolean begun = SeriesSort.inList(r, 1);
            if (r.film) movies++;
            if (begun) { going++; on.add(of(a, r)); }
            else if (SeriesSort.inList(r, 2)) { if (news++ < 12) fresh.add(of(a, r)); }
            else if (r.film && !r.finished() && films.size() < 12) films.add(of(a, r));
        }
        java.util.Set<String> pc = new java.util.HashSet<>();                       // a copy of the PC's is there with its series already
        for (PcVideos.Series s : pcs) for (PcVideos.Item i : s.eps) if (i.here != null) pc.add(i.here.getName());
        if (fs != null) for (File f : fs) { One o = pc.contains(f.getName()) ? null : own(a, f); if (o != null) on.add(o); }
        on.sort((x, y) -> Long.compare(y.last, x.last));
        if (PcVideos.offline && !pcs.isEmpty()) Ui.add(l, Ui.hint(a, "The PC does not answer now. What is on the phone plays."), 6);

        int look = look();
        boolean big = a.getResources().getConfiguration().screenWidthDp >= 600;
        if (!on.isEmpty()) {
            int most = look == 0 ? big ? 6 : 3 : look == 1 ? 8 : 3;
            List<One> first = on.subList(0, Math.min(most, on.size())), more = on.subList(first.size(), Math.min(on.size(), first.size() + 12));
            head(a, l, "Go on", going, on.size() > first.size(), 1);
            if (look == 0) {
                List<View> rows = new ArrayList<>();
                for (One o : first) rows.add(row(a, o));
                Kit.add(l, Kit.grid(a, rows, big ? 2 : 1, big ? 12 : 2));
            } else shelf(a, l, first, look == 1 ? 1 : 2);
            if (look == 2 && !more.isEmpty()) { head(a, l, "More you began", going, true, 1); shelf(a, l, more, 0); }
        }
        if (!fresh.isEmpty()) { head(a, l, "Not begun yet", news, true, 2); shelf(a, l, fresh, look == 1 ? 1 : 0); }
        if (!films.isEmpty()) { head(a, l, "Films", movies, true, 5); shelf(a, l, films, look == 1 ? 1 : 0); }
        if (on.isEmpty() && fresh.isEmpty() && films.isEmpty() && !all.isEmpty()) {         // everything was watched
            for (WatchLib.S r : all.subList(0, Math.min(12, all.size()))) films.add(of(a, r));
            head(a, l, "Watched", all.size(), true, 3);
            shelf(a, l, films, look == 1 ? 1 : 0);
        }
    }

    /** A video of the phone you are in the middle of, else null. */
    private static One own(MainActivity a, File f) {
        android.content.SharedPreferences sp = App.get().prefs();
        float at = sp.getFloat("vpos_" + f.getName(), 0), dur = sp.getFloat("vdur_" + f.getName(), 0);
        if (at < 5 || a.watched(f)) return null;
        One o = new One();
        String ep = a.vepisode(f).replace("Season ", "S").replace(" · Episode ", " · Ep ");
        o.name = a.vtitle(f);
        o.sub = (ep.isEmpty() ? "" : ep + " · ") + (dur > 30 ? Ui.time(Math.max(0, dur - at)) + " left" : "at " + Ui.time(at));
        o.part = dur > 30 ? at / dur : 0f;
        o.last = sp.getLong("vpost_" + f.getName(), 0);
        o.play = o.open = () -> a.openVideo(f);
        o.tall = () -> Thumbs.tile(a, f, o.name, 0f);
        o.wide = () -> Thumbs.tile(a, f, o.name, o.part);
        return o;
    }

    /** LIST: the part of the Library it leads to. */
    private static void head(MainActivity a, LinearLayout l, String title, int n, boolean link, int list) {
        Ui.add(l, Kit.sectionHead(a, title, link && n > 0 ? "All " + n : null, v -> a.toWatchList(list)), 6);
    }

    /** HOW: 0 covers, 1 wide cards, 2 wide pictures. */
    private static void shelf(MainActivity a, LinearLayout l, List<One> os, int how) {
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.TOP);
        int screen = a.getResources().getConfiguration().screenWidthDp;
        int w = how == 0 ? 116 : how == 1 ? Math.min(Kit.bigText(a) ? 340 : 300, screen - 56) : Math.min(260, screen - 90);
        for (One o : os) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(a, w), how == 1 ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT);
            p.rightMargin = Ui.dp(a, 12);
            r.addView(how == 0 ? cover(a, o) : how == 1 ? card(a, o) : wide(a, o), p);
        }
        Kit.add(l, ReadLib.side(a, r));
    }

    // ---------------------------------------------------------------- the four shapes
    /** A line of the list: cover, where you are, how far, play. */
    private static View row(MainActivity a, One o) {
        LinearLayout c = Ui.row(a);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
        c.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 12)));
        c.addView(Kit.sized(o.tall.get(), 56, 82));
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 13), 0, Ui.dp(a, 12), 0);
        t.addView(text(a, o.name, 15, true, Kit.bigText(a) ? 2 : 1));
        t.addView(text(a, o.sub, 13, false, 1));
        t.addView(far(a, o, true), top(a, 8));
        c.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        c.addView(go(a, o));
        return tap(c, o);
    }

    private static View card(MainActivity a, One o) {
        LinearLayout c = Ui.row(a);
        c.setPadding(Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10), Ui.dp(a, 10));
        c.setBackground(Ui.press(Ui.CARD, 0, Ui.dp(a, 16)));
        c.addView(Kit.sized(o.tall.get(), 98, 146));
        LinearLayout t = Ui.col(a);
        t.setPadding(Ui.dp(a, 13), 0, 0, 0);
        t.addView(text(a, o.name, 15, true, 2));
        t.addView(text(a, o.sub, 13, false, 2));
        if (!o.count.isEmpty()) t.addView(text(a, o.count + " watched", 12, false, 1));
        t.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1f));
        LinearLayout foot = Ui.row(a);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        View bar = o.part > 0 ? far(a, o, false) : new View(a);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, o.part > 0 ? ViewGroup.LayoutParams.WRAP_CONTENT : 1, 1f);
        p.rightMargin = Ui.dp(a, 12);
        foot.addView(bar, p);
        foot.addView(go(a, o));
        t.addView(foot, top(a, 6));
        c.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        return tap(c, o);
    }

    private static View cover(MainActivity a, One o) {
        if (o.of != null) return WatchLib.poster(a, o.of);
        LinearLayout c = Ui.col(a);                                                 // a video of the phone
        c.addView(o.tall.get(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 174)));
        c.addView(text(a, o.name, 13, true, 2), top(a, 7));
        c.addView(text(a, o.sub, 12, false, 1));
        return tap(c, o);
    }

    private static View wide(MainActivity a, One o) {
        LinearLayout c = Ui.col(a);
        FrameLayout f = new FrameLayout(a) {
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w) * 9 / 16, MeasureSpec.EXACTLY)); }
        };
        f.addView(o.wide.get(), new FrameLayout.LayoutParams(-1, -1));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44), Gravity.BOTTOM | Gravity.END);
        p.rightMargin = Ui.dp(a, 10); p.bottomMargin = Ui.dp(a, 13);
        f.addView(go(a, o), p);
        c.addView(f, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        c.addView(text(a, o.name, 14, true, 1), top(a, 7));
        c.addView(text(a, o.sub, 12, false, 1));
        return tap(c, o);
    }

    // ---------------------------------------------------------------- their parts
    private static LinearLayout.LayoutParams top(MainActivity a, int dp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Ui.dp(a, dp);
        return p;
    }

    private static TextView text(MainActivity a, String s, int size, boolean title, int lines) {
        TextView t = Ui.text(a, s, size, title ? Ui.TEXT : Ui.mix(Ui.DIM, Ui.TEXT, 0.25f));
        if (title) t.setTypeface(Ui.medium());
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    /** How far you are, with "4 of 12" behind it. */
    private static View far(MainActivity a, One o, boolean count) {
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(Ui.progress(a, o.part), new LinearLayout.LayoutParams(0, Ui.dp(a, 4), 1f));
        if (count && !o.count.isEmpty()) {
            TextView n = Ui.oneLine(Ui.text(a, o.count, 12, Ui.DIM));
            n.setPadding(Ui.dp(a, 9), 0, 0, 0);
            r.addView(n);
        }
        return r;
    }

    private static View go(MainActivity a, One o) {
        android.widget.ImageView go = Ui.icon(a, R.drawable.ic_pl_play, 22, Ui.ON_ACC);
        go.setBackground(Ui.press(Ui.ACCENT, 0, Ui.dp(a, 99)));
        int in = Ui.dp(a, 11);
        go.setPadding(in, in, in, in);
        go.setContentDescription("Play " + o.name);
        go.setOnClickListener(v -> o.play.run());
        go.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44)));
        return Ui.springy(go);
    }

    private static View tap(View v, One o) {
        v.setContentDescription(o.name + ", " + o.sub + (o.count.isEmpty() ? "" : ", " + o.count + " watched"));
        v.setOnClickListener(x -> o.open.run());
        return v;
    }
}
