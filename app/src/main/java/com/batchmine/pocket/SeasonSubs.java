package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Shows;
import com.batchmine.pocket.core.SubLang;
import com.batchmine.pocket.core.SubPick;
import com.batchmine.pocket.core.SubSearch;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * Subtitles for a whole season in one go (24 Dec 2026). The PC searches with its sources and keys, or the phone by itself; each file is looked at
 * before it is kept: the right episode, and lines that end where the video does. One that does not fit after all is swapped with a tap.
 */
final class SeasonSubs {
    /** An episode of the series: a file here, or (HERE null) one that is only on the PC. */
    static final class Ep {
        final Shows.Ep ep;
        final String video;                                  // the name of its file
        final Map<String, Object> raw;                       // the PC's item, or null
        File here;

        Ep(File f) { ep = Player.epOf(f); video = Player.videoName(f); raw = null; here = f; }

        Ep(PcVideos.Item i) { ep = i.ep; video = i.name; raw = i.raw; here = i.here; }

        boolean has(String lang) {
            Set<String> found = new HashSet<>();
            if (here != null) for (File s : Player.subsOf(here)) found.add(Player.guessLang(s.getName()));
            if (raw != null) for (Object s : Json.arr(raw.get("subs"))) found.add(SubLang.guess(Json.str(Json.obj(s).get("name"), "")));
            return found.contains(lang) || !lang.equals("en") && found.contains("sub");      // ("01.srt" says no language: it is the one you learn)
        }

        /** In seconds; 0: not known. */
        double length() {
            if (here == null) return 0;
            float d = App.get().prefs().getFloat("vdur_" + here.getName(), 0);
            if (d > 30 || Vids.isLink(here)) return d > 30 ? d : 0;
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            try {
                r.setDataSource(here.getPath());
                return Double.parseDouble(r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)) / 1000;
            } catch (RuntimeException e) { return 0; }           // (this kind of file does not tell)
            finally { try { r.release(); } catch (IOException | RuntimeException ignored) { } }
        }
    }

    /** One episode in one language, and how far it is. */
    static final class One {
        final Ep e;
        final String lang;
        volatile String says = "";
        volatile int state;                                  // 0 waits, 1 is looked for, 2 found, 3 not found
        volatile File saved;
        List<Map<String, Object>> more;                      // what else was found, the likeliest first
        boolean deep;                                        // it was looked for by itself too, not only with its season
        final Set<String> tried = new HashSet<>();

        One(Ep e, String lang) { this.e = e; this.lang = lang; }
    }

    static final class Run {
        final String show, key;
        final List<One> all = new ArrayList<>();
        volatile String note = "";
        volatile Jobs.Job job;
        private PcLink pc;
        private final Map<String, List<Map<String, Object>>> seasons = new HashMap<>();
        private final Map<String, byte[]> packs = new LinkedHashMap<>();

        Run(String key, String show) { this.key = key; this.show = show; }

        boolean going() { Jobs.Job j = job; return j != null && j.active() && !j.cancelled; }

        int found() { int n = 0; for (One o : all) if (o.state == 2) n++; return n; }

        int done() { int n = 0; for (One o : all) if (o.state > 1) n++; return n; }
    }

    private static final Map<String, Run> RUNS = new HashMap<>();
    static long pause = 400;                                 // between two questions to a website (ms)

    private SeasonSubs() { }

    // ---------------------------------------------------------------- the work
    private static void go(Run r, List<One> what, Jobs.Job j) throws IOException {
        r.pc = App.get().pc();
        int silent = 0;
        for (One o : what) {
            if (j.cancelled) break;
            o.state = 1; o.says = "searching…";
            j.at(o.e.ep.label() + " · " + r.done() + " of " + r.all.size(), r.done() / (double) r.all.size());
            try {
                one(r, o);
                silent = 0;
            } catch (IOException e) {
                o.state = 3; o.says = MainActivity.explain(e);
                if (++silent >= 3) { r.note = "Stopped: " + o.says; break; }        // no internet: the others would fail too
            }
        }
        for (One o : what) if (o.state < 2) { o.state = 3; o.says = "not looked for"; }
        synchronized (r.packs) { r.packs.clear(); }
        r.seasons.clear();
        j.at(r.found() + " of " + r.all.size() + " found", 1);
    }

    private static void one(Run r, One o) throws IOException {
        if (o.more == null) {
            String k = o.lang + o.e.ep.season;
            List<Map<String, Object>> all = r.seasons.get(k);
            if (all == null) {                                                       // the season at once: often one answer holds them all
                r.seasons.put(k, all = search(r, o.lang, o.e.ep.season, -1));
            }
            o.more = SubPick.order(all, r.show, o.e.ep.season, o.e.ep.episode, o.e.video);
        }
        double dur = o.e.length();
        IOException bad = null;
        int wrong = 0;
        for (int tries = 0; tries < 5; tries++) {
            if (o.more.isEmpty() && !o.deep) {                                         // then this episode by itself
                o.deep = true;
                o.more = SubPick.order(search(r, o.lang, o.e.ep.season, o.e.ep.episode), r.show, o.e.ep.season, o.e.ep.episode, o.e.video);
                o.more.removeIf(x -> o.tried.contains(Json.str(x.get("url"), "")));
            }
            if (o.more.isEmpty()) break;
            Map<String, Object> x = o.more.remove(0);
            o.tried.add(Json.str(x.get("url"), ""));
            try {
                String[] ext = {".srt"};
                String text = fetch(r, x, o, ext);
                if (!SubPick.plausible(text, dur)) { wrong++; continue; }
                save(o, text, ext[0]);
                o.state = 2;
                o.says = Json.str(x.get("name"), "?") + " · " + Json.str(x.get("source"), "");
                return;
            } catch (IOException e) { bad = e; }
        }
        o.state = 3;
        o.says = wrong > 0 ? "What was found does not fit the length of the video" : bad != null ? MainActivity.explain(bad) : "nothing found";
    }

    private static void rest() throws IOException { try { Thread.sleep(pause); } catch (InterruptedException e) { throw new IOException("Stopped"); } }

    /** The results for a season (EPISODE -1) or one episode; the PC looks for them when it answers, else the phone. */
    private static List<Map<String, Object>> search(Run r, String lang, int season, int episode) throws IOException {
        rest();
        List<Map<String, Object>> out = new ArrayList<>();
        int s = Math.max(1, season);
        if (r.pc != null) try {
            Map<String, Object> a = r.pc.get("/api/pocket/subsearch?lang=" + PcLink.enc(lang) + "&q=" + PcLink.enc(r.show) + "&season=" + s + (episode >= 0 ? "&episode=" + episode : ""), 60000);
            for (Object o : Json.arr(a.get("results"))) out.add(new LinkedHashMap<>(Json.obj(o)));
            if (Boolean.FALSE.equals(a.get("has_key"))) r.note = "With a SubDL key on the PC (Settings) there are more sources.";
            return out;
        } catch (IOException e) { r.pc = null; }                                  // it is off: the phone searches from now on
        SubSearch.Query q = new SubSearch.Query();
        q.name = Shows.pretty(r.show); q.season = s; q.episode = episode;
        String key = App.get().prefs().getString("subdl_key", "");
        List<String> notes = new ArrayList<>();
        out = SubSearch.search(q, lang, key, App.get().prefs().getString("jimaku_key", ""), notes);
        for (Map<String, Object> x : out) x.put("direct", true);
        if (key.isEmpty()) r.note = "With a SubDL key (Settings) there are more sources.";
        int failed = 0;
        for (String n : notes) if (!n.contains("add ")) failed++;
        if (out.isEmpty() && failed > 0) throw new IOException(String.join("; ", notes));
        return out;
    }

    private static String fetch(Run r, Map<String, Object> x, One o, String[] ext) throws IOException {
        String url = Json.str(x.get("url"), "");
        int s = Math.max(1, o.e.ep.season), e = o.e.ep.episode;
        boolean open = Boolean.TRUE.equals(x.get("direct")) || url.startsWith(SubSearch.subdlDl + "/") || url.startsWith(SubSearch.podnapisi + "/");       // (these need no key to download)
        if (open) {
            byte[] d;
            synchronized (r.packs) { d = r.packs.get(url); }
            if (d == null) {
                rest();
                d = SubSearch.download(url);
                synchronized (r.packs) {
                    if (r.packs.size() >= 6) r.packs.remove(r.packs.keySet().iterator().next());
                    r.packs.put(url, d);
                }
            }
            return SubSearch.open(d, o.lang, s, e, ext);
        }
        if (r.pc == null) throw new IOException("The PC does not answer");
        rest();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("item", x); body.put("lang", o.lang); body.put("season", s); body.put("episode", e);
        Map<String, Object> a = r.pc.post("/api/pocket/subget", body, 90000);
        ext[0] = Json.str(a.get("ext"), ".srt");
        return Json.str(a.get("text"), "");
    }

    private static void save(One o, String text, String ext) throws IOException {
        App app = App.get();
        if (o.e.here == null) o.e.here = Stream.link(o.e.raw, -1, null, null);     // only on the PC: the small link file carries them
        File f = Vids.newSub(o.e.here, o.lang, ext);
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
        o.saved = f;
        String k = "vlang_" + o.e.here.getName();
        if (!o.lang.equals("en") && app.prefs().getString(k, "").isEmpty()) app.prefs().edit().putString(k, o.lang).apply();
    }

    private static void start(Activity a, Run r, List<One> what) {
        for (One o : what) { o.state = 0; o.says = ""; }
        r.job = new Jobs.Job("ssub:" + r.key, "Subtitles for " + r.show, Jobs.WAIT, j -> go(r, what, j));
        Jobs.add(a, r.job);
    }

    // ---------------------------------------------------------------- the sheet
    static void phone(Activity a, String key, String show, List<File> eps, Consumer<File> byHand, Consumer<File> make) {
        List<Ep> l = new ArrayList<>();
        for (File f : eps) l.add(new Ep(f));
        open(a, "p:" + key, show, l, byHand, make);
    }

    static void pc(Activity a, PcVideos.Series s, Consumer<File> byHand, Consumer<File> make) {
        List<Ep> l = new ArrayList<>();
        for (PcVideos.Item i : s.eps) l.add(new Ep(i));
        open(a, "c:" + s.key, s.name, l, byHand, make);
    }

    private static void open(Activity a, String key, String show, List<Ep> all, Consumer<File> byHand, Consumer<File> make) {
        List<Ep> eps = new ArrayList<>();
        for (Ep e : all) if (e.ep.episode >= 0) eps.add(e);
        if (eps.isEmpty()) { Ui.toast(a, "These videos have no episode numbers"); return; }
        Run r = RUNS.get(key);
        if (r != null && r.going()) watch(a, r, byHand, make); else ask(a, key, show, eps, byHand, make);
    }

    /** What to look for: the season, the languages, and also where there are some. */
    private static void ask(Activity a, String key, String show, List<Ep> eps, Consumer<File> byHand, Consumer<File> make) {
        App app = App.get();
        String learn = app.lang();
        TreeSet<Integer> seasons = new TreeSet<>();
        for (Ep e : eps) seasons.add(e.ep.season);
        int[] season = {-1};                                  // -1: all of them
        if (seasons.size() > 1) for (Ep e : eps) if (!e.has(learn)) { season[0] = e.ep.season; break; }
        Set<String> langs = new LinkedHashSet<>();
        langs.add(learn);
        if (!learn.equals("en") && app.prefs().getBoolean("ssub_en", false)) langs.add("en");
        boolean[] every = {false};
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        Dialog[] d = new Dialog[1];
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            l.removeAllViews();
            if (seasons.size() > 1) {
                Flow f = new Flow(a, 8);
                f.addView(Kit.chip(a, "All seasons", season[0] < 0, v -> { season[0] = -1; draw[0].run(); }));
                for (int s : seasons) f.addView(Kit.chip(a, s == 0 ? "Without a season" : "Season " + s, season[0] == s, v -> { season[0] = s; draw[0].run(); }));
                Ui.add(l, f, 10);
            }
            Flow f = new Flow(a, 8);
            for (String x : learn.equals("en") ? new String[]{"en"} : new String[]{learn, "en"}) f.addView(Kit.chip(a, Lang.name(x), langs.contains(x), v -> {
                if (!langs.remove(x)) langs.add(x);
                if (langs.isEmpty()) langs.add(x);
                app.prefs().edit().putBoolean("ssub_en", langs.contains("en")).apply();
                draw[0].run();
            }));
            f.addView(Kit.chip(a, "Also where there are some", every[0], v -> { every[0] = !every[0]; draw[0].run(); }));
            Ui.add(l, f, 10);
            List<One> what = new ArrayList<>();
            int n = 0;
            for (Ep e : eps) {
                if (season[0] >= 0 && e.ep.season != season[0]) continue;
                n++;
                for (String x : langs) if (every[0] || !e.has(x)) what.add(new One(e, x));
            }
            Set<Ep> miss = new HashSet<>();
            for (One o : what) miss.add(o.e);
            Ui.add(l, Ui.text(a, what.isEmpty() ? "All " + n + " episodes have them." : every[0] ? "New ones for " + miss.size() + (miss.size() == 1 ? " episode" : " episodes") + ". The old files stay."
                    : miss.size() + " of " + n + " episodes have none" + (langs.size() > 1 ? " in one of the two." : " in " + Lang.name(langs.iterator().next()) + "."), 16, Ui.TEXT), 6);
            if (what.isEmpty()) return;
            l.addView(Ui.hint(a, "They are looked for on the internet and checked: the right episode, and as long as the video. It goes on when you close this."));
            Ui.add(l, Ui.primary(a, "Find " + what.size() + (what.size() == 1 ? " subtitle file" : " subtitle files"), v -> {
                Run r = new Run(key, show);
                r.all.addAll(what);
                RUNS.put(key, r);
                start(a, r, r.all);
                Ui.dismiss(d[0]);
                watch(a, r, byHand, make);
            }), 6);
        };
        draw[0].run();
        d[0] = Ui.sheet(a, "Subtitles for " + show, Ui.scroll(a, l), false);
    }

    /** How far it is, episode by episode. */
    private static void watch(Activity a, Run r, Consumer<File> byHand, Consumer<File> make) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        Dialog[] d = new Dialog[1];
        Runnable draw = () -> {
            l.removeAllViews();
            boolean going = r.going();
            Ui.add(l, Ui.text(a, going ? r.done() + " of " + r.all.size() + " looked for" : r.found() + " of " + r.all.size() + " found", 16, Ui.TEXT), 6);
            if (going) Ui.add(l, Ui.progress(a, r.done() / (float) r.all.size()), 8);
            else if (!r.note.isEmpty() && r.found() < r.all.size()) l.addView(Ui.hint(a, r.note));
            if (!going && r.found() > 0) l.addView(Ui.hint(a, "Tap an episode when its subtitles do not fit."));
            boolean two = false;
            for (One o : r.all) two |= !o.lang.equals(r.all.get(0).lang);
            LinearLayout g = Ui.group(a);
            for (One o : r.all) {
                View mark = o.state == 2 || o.state == 3 ? Ui.icon(a, o.state == 2 ? R.drawable.ic_mn_check : R.drawable.ic_pl_close, 20, o.state == 2 ? Ui.ACCENT : Ui.DIM) : null;
                if (mark != null) mark.setContentDescription(o.state == 2 ? "Found" : "Not found");
                Ui.srow(g, o.e.ep.longLabel() + (two ? " · " + Lang.name(o.lang) : ""), o.says, mark, going || o.state < 2 ? null : v -> tapped(a, r, o, d[0], byHand, make));
            }
            Ui.add(l, g, 10);
            if (going) l.addView(Ui.flat(a, "Stop", v -> Jobs.cancel(r.job.id)));
        };
        draw.run();
        d[0] = Ui.sheet(a, "Subtitles for " + r.show, Ui.scroll(a, l), true);
        Jobs.Listener on = state -> { if (d[0] != null && d[0].isShowing()) draw.run(); };
        Jobs.listen(on);
        d[0].setOnDismissListener(x -> Jobs.unlisten(on));
    }

    private static void tapped(Activity a, Run r, One o, Dialog d, Consumer<File> byHand, Consumer<File> make) {
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        if (o.state == 2 && o.saved != null) {
            names.add("Try others instead"); acts.add(() -> { drop(o); List<One> one = new ArrayList<>(); one.add(o); start(a, r, one); });
            names.add("Take them away"); acts.add(() -> { drop(o); o.state = 3; o.says = "taken away"; Ui.dismiss(d); watch(a, r, byHand, make); });
        }
        if (o.e.here != null) {
            names.add("Choose from a list…"); acts.add(() -> { Ui.dismiss(d); byHand.accept(o.e.here); });
            names.add("Make subtitles…"); acts.add(() -> { Ui.dismiss(d); make.accept(o.e.here); });
        }
        if (names.isEmpty()) { Ui.toast(a, "Play it once from the PC, then it has its own menu here"); return; }
        Ui.choose(a, o.e.ep.longLabel(), names.toArray(new String[0]), -1, k -> acts.get(k).run());
    }

    /** Only a file this run made itself. */
    private static void drop(One o) {
        File f = o.saved;
        o.saved = null;
        if (f != null && !f.delete()) App.get().report("subtitles not taken away", new IOException(f.getName()));
    }
}
