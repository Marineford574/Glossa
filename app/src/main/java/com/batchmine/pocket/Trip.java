package com.batchmine.pocket;

import android.app.Dialog;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Dict;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Going away for some days (24 Dec 2026): the next episodes of what you watch, podcasts, the book you are in with its audiobook, articles and
 * the dictionary come to the phone in one go, and a list says what then works without internet and without the PC.
 */
final class Trip {
    static final int[] DAYS = {1, 3, 5, 7, 14};

    /** Something to take along. SIZE in bytes, 0 when it is not known. */
    static final class Part {
        final String name, sub;
        final long size;
        final Runnable get;
        boolean on;
        Part(String name, String sub, long size, boolean on, Runnable get) { this.name = name; this.sub = sub; this.size = size; this.on = on; this.get = get; }
    }

    private final MainActivity a;
    private final App app = App.get();
    private final String lang = app.lang();
    private final LinearLayout res;
    private int days = 3;
    private List<Object> books, dicts;                       // of the PC; null: not asked yet, or it is off
    private boolean asking;
    private final Map<String, Boolean> ticked = new java.util.HashMap<>();      // what you changed yourself: the list is drawn again as copies arrive

    private static boolean coming(String job) { Jobs.Job j = Jobs.get(job); return j != null && j.active(); }

    Trip(MainActivity a) { this.a = a; res = Ui.col(a); }

    static void open(MainActivity a) { new Trip(a).show(); }

    private void show() {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        l.addView(Ui.hint(a, "How long will you be away?"));
        String[] names = new String[DAYS.length];
        for (int i = 0; i < names.length; i++) names[i] = DAYS[i] + (DAYS[i] == 1 ? " day" : " days");
        LinearLayout pick = Ui.col(a);
        Ui.add(l, pick, 14);
        Runnable[] chips = new Runnable[1];
        chips[0] = () -> {
            pick.removeAllViews();
            int at = 0;
            for (int i = 0; i < DAYS.length; i++) if (DAYS[i] == days) at = i;
            pick.addView(Kit.chips(a, names, at, i -> { days = DAYS[i]; chips[0].run(); draw(); }));
        };
        chips[0].run();
        l.addView(res);
        Jobs.Listener jobs = state -> { if (state && !Ui.gone(a)) draw(); };
        Dialog d = Ui.sheet(a, "Going away, " + com.batchmine.pocket.core.Lang.name(lang), Ui.scroll(a, l), true);
        Jobs.listen(jobs);
        d.setOnDismissListener(x -> Jobs.unlisten(jobs));
        ask();
        draw();
    }

    private void ask() {
        PcLink pc = app.pc();
        if (pc == null) return;
        asking = true;
        app.bg(() -> {
            List<Object> b = null, c = null;
            try {
                b = Json.arr(pc.get("/api/pocket/books?lang=" + PcLink.enc(lang), 15000).get("books"));
                c = Json.arr(pc.get("/api/pocket/dicts?lang=" + PcLink.enc(lang), 60000).get("dicts"));
            } catch (IOException ignored) { /* an older one, or it is off */ }
            List<Object> bs = b, ds = c;
            app.post(() -> { asking = false; books = bs; dicts = ds; if (!Ui.gone(a)) draw(); });
        });
    }

    // ---------------------------------------------------------------- what to take
    List<Part> plan(int days, List<Object> books, List<Object> dicts) {
        List<Part> out = new ArrayList<>();
        videos(out, days);
        podcasts(out, 2 * days);
        books(out, books);
        if (dicts != null && !dictionary()) {
            List<Map<String, Object>> want = new ArrayList<>();
            long size = 0;
            for (Object o : dicts) { Map<String, Object> x = Json.obj(o); if (PcDicts.have(x, lang).isEmpty() && !coming(PcDicts.jobId(x))) { want.add(x); size += (long) Json.num(x.get("size"), 0); } }
            if (!want.isEmpty()) out.add(new Part("The dictionary", "There is none for " + com.batchmine.pocket.core.Lang.name(lang) + " on the phone yet", size, true, () -> PcDicts.get(a, want, lang, () -> { })));
        }
        if (News.ready(lang) < News.READY && News.any(lang)) out.add(new Part("The newest articles", "Up to " + News.READY + " from the sites you follow", 0, true, () -> app.bg(() -> { News.fetch(lang, true); app.post(() -> { if (!Ui.gone(a)) draw(); }); })));
        return out;
    }

    /** One episode a day of what you are in, the series you watched last first. */
    private void videos(List<Part> out, int days) {
        int need = days;
        if (app.pc() == null || PcVideos.offline) return;
        int listed = 0;
        for (PcVideos.Series s : PcVideos.series(lang)) {
            if (s.touched() == 0 || s.done() == s.eps.size() || ++listed > 4) continue;
            int have = 0;
            for (int k = Math.max(0, s.eps.indexOf(s.next())); k < s.eps.size(); k++) if (!s.eps.get(k).done && (s.eps.get(k).copy || coming(s.eps.get(k).job()))) have++;
            boolean on = need > 0;
            int want = on ? need : days;
            List<PcVideos.Item> get = s.toCopy(want);
            get.removeIf(i -> coming(i.job()));
            if (get.size() > Math.max(0, want - have)) get = get.subList(0, Math.max(0, want - have));
            if (on) need -= Math.min(need, have + get.size());
            if (get.isEmpty()) continue;
            long size = 0;
            List<Map<String, Object>> raw = new ArrayList<>();
            for (PcVideos.Item i : get) { size += i.size; raw.add(i.raw); }
            out.add(new Part(s.name, "The next " + (get.size() == 1 ? "episode" : get.size() + " episodes") + (have > 0 ? ", " + have + " more here already" : ""), size, on, () -> Stream.copyQuietly(a, raw, lang)));
        }
    }

    /** The newest of each podcast in turn. */
    private void podcasts(List<Part> out, int need) {
        List<PcPods.Show> ss = PcPods.shows(lang);
        List<PcPods.Ep> get = new ArrayList<>();
        Set<String> from = new LinkedHashSet<>();
        for (PcPods.Show s : ss) for (PcPods.Ep e : s.eps) if (!e.done && (e.copy || coming(e.job()))) need--;
        for (int turn = 0; turn < 20 && get.size() < need; turn++) for (PcPods.Show s : ss) {
            List<PcPods.Ep> w = PcPods.wanted(s, turn + 1);
            if (w.size() <= turn || get.size() >= need) continue;
            PcPods.Ep e = w.get(turn);
            if (e.copy || coming(e.job()) || PcPods.offline && e.url.isEmpty()) continue;
            get.add(e);
            from.add(s.title);
        }
        if (get.isEmpty()) return;
        long size = 0;
        for (PcPods.Ep e : get) size += PcPods.kb() > 0 && e.dur > 0 && app.pc() != null && !PcPods.offline ? (long) (e.dur * PcPods.kb() * 125) : e.size;
        out.add(new Part(get.size() == 1 ? "A podcast episode" : get.size() + " podcast episodes", String.join(", ", from), size, true, () -> PcPods.take(a, get, lang)));
    }

    private MainActivity.BookInfo reading() {
        MainActivity.BookInfo best = null;
        long t = 0;
        for (MainActivity.BookInfo b : MainActivity.bookList(lang)) {
            long at = app.prefs().getLong("rt_" + b.id, 0);
            if (at > t && a.shelfOf(b.id) == 0 && app.prefs().getFloat("rf_" + b.id, 0) < 0.97f) { t = at; best = b; }
        }
        return best;
    }

    private void books(List<Part> out, List<Object> books) {
        if (books == null) return;
        MainActivity.BookInfo now = reading();
        boolean first = now == null;
        int listed = 0;
        for (Object o : books) {
            Map<String, Object> x = Json.obj(o);
            String key = Json.str(x.get("key"), ""), title = Json.str(x.get("title"), "?");
            boolean here = new File(app.dir("books"), "pc" + key + ".json").isFile(), sound = !Json.str(x.get("audio"), "").isEmpty();
            if (coming("ab:" + key) || coming("book:" + key)) { first = false; continue; }
            if (now != null && now.id.equals("pc" + key) && sound && !Audiobook.here(key))
                out.add(new Part(title + ", the audiobook", "You are reading it", 0, true, () -> Jobs.add(a, Audiobook.along(key, title, lang))));
            if (here || Json.bool(x.get("manga"), false) || ++listed > 3) continue;
            out.add(new Part(title, sound ? "A book from the PC, with its audiobook" : "A book from the PC", 0, first,
                    () -> Jobs.add(a, sound ? Audiobook.along(key, title, lang) : new Jobs.Job("book:" + key, title, Jobs.WAIT, j -> PcWork.book(j, key, lang)))));
            first = false;
        }
    }

    // ---------------------------------------------------------------- what works without internet
    private boolean dictionary() {
        for (Dict d : app.dicts.list()) if (d.lang.equals(lang) && !app.dicts.isOff(d)) return true;
        return false;
    }

    /** {works, what}: each line of the check. */
    List<Object[]> check() {
        List<Object[]> out = new ArrayList<>();
        out.add(new Object[]{dictionary(), dictionary() ? "Looking up words" : "Looking up words: there is no " + com.batchmine.pocket.core.Lang.name(lang) + " dictionary on the phone"});
        int v = 0, p = 0;
        for (File f : MainActivity.videosIn(lang)) if (!Stream.isStream(f) && !app.prefs().getBoolean("vdone_" + f.getName(), false)) v++;
        out.add(new Object[]{v > 0, v == 0 ? "No video to watch" : v == 1 ? "1 video to watch" : v + " videos to watch"});
        for (PcPods.Show s : PcPods.shows(lang)) for (PcPods.Ep e : s.eps) if (e.copy && !e.done) p++;
        out.add(new Object[]{p > 0, p == 0 ? "No podcast to hear" : p == 1 ? "1 podcast episode to hear" : p + " podcast episodes to hear"});
        MainActivity.BookInfo b = reading();
        int n = MainActivity.bookList(lang).size();
        out.add(new Object[]{n > 0, b != null ? "Your book: " + b.title + (b.id.startsWith("pc") && Audiobook.here(b.id.substring(2)) ? ", with its audiobook" : "") : n > 0 ? n + (n == 1 ? " book to read" : " books to read") : "No book to read"});
        int r = News.ready(lang);
        if (r > 0) out.add(new Object[]{true, r == 1 ? "1 article to read" : r + " articles to read"});
        return out;
    }

    private void draw() {
        res.removeAllViews();
        List<Part> ps = plan(days, books, dicts);
        Ui.add(res, Kit.sectionHead(a, "Take along", null, null), 6);
        if (app.pc() != null && (books == null || PcVideos.offline)) res.addView(Ui.hint(a, asking ? "Asking the PC…" : "The PC does not answer now. With it on, there are also its videos and books to take along."));
        if (ps.isEmpty()) { if (!asking) res.addView(Ui.hint(a, "Nothing more to copy: what you are in the middle of is on the phone.")); }
        else {
            LinearLayout g = Ui.group(a);
            TextView sum = Ui.hint(a, "");
            Runnable count = () -> {
                long s = 0;
                boolean unknown = false;
                for (Part p : ps) if (p.on) { s += p.size; unknown |= p.size == 0; }
                long free = app.videoDir().getUsableSpace();
                sum.setText((s > 0 ? "About " + Ui.size(s) + (unknown ? " and more" : "") + ". " : "") + Ui.size(free) + " is free on the phone." + (s > free - (300L << 20) ? " That is not enough: take less along." : ""));
            };
            for (Part p : ps) {
                CheckBox c = new CheckBox(a);
                p.on = ticked.getOrDefault(p.name, p.on);
                c.setChecked(p.on);
                c.setContentDescription(p.name);
                c.setOnCheckedChangeListener((b, on) -> { p.on = on; ticked.put(p.name, on); count.run(); });
                Ui.srow(g, p.name, p.sub + (p.size > 0 ? " · " + Ui.size(p.size) : ""), c, v -> c.setChecked(!c.isChecked()));
            }
            Ui.add(res, g, 6);
            count.run();
            res.addView(sum);
            Ui.add(res, Ui.primary(a, "Copy it to the phone", v -> get(ps)), 10);
        }
        int busy = Jobs.active();
        if (busy > 0) res.addView(Ui.hint(a, busy + (busy == 1 ? " copy" : " copies") + " under way. You can close this; it goes on."));
        Ui.add(res, Kit.sectionHead(a, "Works without internet", null, null), 6);
        for (Object[] c : check()) res.addView(line((Boolean) c[0], String.valueOf(c[1])));
        res.addView(Ui.hint(a, "Not without internet or the PC: looking up words with AI, streaming, cards the PC makes (they wait and go over later)."));
    }

    private View line(boolean ok, String s) {
        TextView t = Ui.text(a, (ok ? "✓  " : "–  ") + s, 15, ok ? Ui.TEXT : Ui.DIM);
        t.setPadding(0, Ui.dp(a, 5), 0, Ui.dp(a, 5));
        return t;
    }

    void get(List<Part> ps) {
        List<Part> on = new ArrayList<>();
        for (Part p : ps) if (p.on) on.add(p);
        if (on.isEmpty()) { Ui.toast(a, "Nothing is ticked"); return; }
        Runnable go = () -> {
            for (Part p : on) p.get.run();
            Ocr.prepare(a, lang);                                        // to read signs and menus there
            if (app.pc() != null) a.syncQuietly();
            Ui.toast(a, "It comes to the phone now. You can go on using the app.");
            draw();
        };
        if (PcPods.metered(a)) Ui.dialog(a).setTitle("You are on mobile data").setMessage("Copy all this over it?").setPositiveButton("Copy now", (d, w) -> go.run()).setNegativeButton("Not now", null).show();
        else go.run();
    }
}
