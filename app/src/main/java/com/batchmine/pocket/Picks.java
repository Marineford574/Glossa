package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Dictionaries;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Picked;
import com.batchmine.pocket.core.Subs;
import com.batchmine.pocket.core.WordStore;

import java.io.IOException;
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

/**
 * Picked words (29 Dec 2026), the player's second way of learning, as on the PC: you say how many cards a video should give, the best words are
 * chosen (core/Picked), their lines are marked, and the video stops after each for Keep, Skip or I know it. A skipped word is replaced by the next
 * best one; when that was said earlier, its line is played at the end. What you chose is kept for each video. When the PC can be reached, its AI
 * reads the best candidates in their lines (judge, 2 Jan 2027).
 */
final class Picks {
    /** What it needs from the player. The times are those of the subtitles. */
    interface Host {
        List<Subs.Cue> lines();
        double now();
        double length();
        void go(double t);
        void pause();
        void play();
        /** Plays FROM to TO once, goes back to where it was, then THEN. */
        void hear(double from, double to, Runnable then);
        /** What a card of P needs. */
        void request(Picked.Pick p, java.util.function.Consumer<Cards.Request> then);
        String translation(int i);
        /** A name of this show, not a word to learn. */
        boolean isName(String word);
        /** Its word card. */
        void look(Picked.Pick p);
        /** The marks of these lines are other ones now. */
        void changed(Set<Integer> lines);
        /** The words' colours are other ones now. */
        void recolour();
        /** The video is over, and nothing is left to ask. */
        void over();
        /** The list is open: the video waits. */
        void listOpen(boolean open);
    }

    static final int AMBER = 0xFFF5C211;
    private static final String[] USUAL = {"t1", "t2", "t3", "t5", "t10", "v3", "v5", "v8", "v10", "v15", "v20"},
            USUAL_SAY = {"1 every minute", "1 every 2 minutes", "1 every 3 minutes", "1 every 5 minutes", "1 every 10 minutes", "3 per video", "5 per video", "8 per video", "10 per video", "15 per video", "20 per video"},
            AFTER = {"stop", "twice", "on"}, AFTER_SAY = {"Stop and ask", "Play it once more, then ask", "Play on (choose in the list)"};
    private static final int[] MOST = {5, 10, 15, 20, 30, 50, 100};

    private final Activity a;
    private final App app = App.get();
    private final Host host;
    private final Colourer col;
    private final FrameLayout root;
    private final String lang, name, pcName;

    private String key = "", note = "", ai = "";
    private boolean ready, busy;
    private long failed, checked;
    private int n;                                            // cards wanted from this video (0: the usual number)
    private List<Picked.Word> words = new ArrayList<>();
    private List<Picked.Pick> picks = new ArrayList<>();
    private final Set<String> skipped = new LinkedHashSet<>(), gone = new HashSet<>(), asked = new HashSet<>();
    private final Map<Picked.Pick, Long> making = new HashMap<>();
    private Picked.Pick on;                                    // the word that is asked about
    private View card;
    private boolean review, reviewed;                          // the video is over: the words from earlier in it
    private boolean clip;                                      // a line is being played before the question
    private Dialog list;
    private LinearLayout rows;

    Picks(Activity a, FrameLayout root, Colourer col, String lang, String name, String pcName, Host host) {
        this.a = a; this.root = root; this.col = col; this.lang = lang; this.name = name; this.pcName = pcName; this.host = host;
    }

    // ---------------------------------------------------------------- settings
    static boolean on() { return App.get().prefs().getBoolean(Player.lk("picks"), false); }
    private String then() { return app.prefs().getString(Player.lk("picks_after"), "stop"); }
    private boolean stops() { return !"on".equals(then()); }
    private int usual() { return Picked.target(app.prefs().getString(Player.lk("picks_usual"), "t3"), app.prefs().getInt(Player.lk("picks_max"), 30), host.length()); }
    private int want() { return n > 0 ? n : usual(); }

    // ---------------------------------------------------------------- the picks
    private String keyNow() {
        List<Subs.Cue> l = host.lines();
        return l.isEmpty() ? "" : l.size() + "|" + l.get(0).start + "|" + l.get(l.size() - 1).start;
    }

    private Set<String> out() { Set<String> s = new HashSet<>(skipped); s.addAll(gone); return s; }
    private double now() { return review ? Double.POSITIVE_INFINITY : host.now(); }
    private boolean past(Picked.Pick p) { return !p.kept && p.line.to < now() - 0.7; }
    private boolean isMaking(Picked.Pick p) { Long t = making.get(p); return t != null && System.currentTimeMillis() - t < 20000; }

    private List<Picked.Pick> open() {
        List<Picked.Pick> l = new ArrayList<>();
        for (Picked.Pick p : picks) if (!p.kept && !isMaking(p)) l.add(p);
        return l;
    }

    private int kept() { int k = 0; for (Picked.Pick p : picks) if (p.kept) k++; return k; }

    /** "Picks 2/8" for the top of the player ("": it is off, or not ready). */
    String chip() { return on() && ready && !picks.isEmpty() ? "picks " + kept() + "/" + picks.size() : ""; }

    private static boolean isNew(String state) { return state.equals("u") || state.equals("s") || state.equals("e"); }

    /** Chooses the words of this video; what was chosen the last time stays. */
    private void load() {
        String k = keyNow();
        if (k.isEmpty() || busy || k.equals(key) && ready) return;
        busy = true; ready = false; key = k; ai = ""; note = "Choosing the words…";
        hide();
        review = reviewed = false;
        words = new ArrayList<>(); picks = new ArrayList<>(); skipped.clear(); gone.clear(); asked.clear(); making.clear();
        List<Subs.Cue> cues = new ArrayList<>(host.lines());
        Set<Integer> marked = new HashSet<>();
        for (Marks.Line m : Marks.list(name)) if (m.marked()) { int i = Subs.around(cues, m.start); if (i >= 0) marked.add(i); }
        redraw();
        app.bg(() -> {
            List<Picked.Word> got = null;
            try { got = read(cues, marked); } catch (RuntimeException e) { app.report("Picked words", e); }
            List<Picked.Word> ws = got;
            app.post(() -> {
                busy = false;
                if (Ui.gone(a)) return;
                if (!k.equals(keyNow())) { key = ""; return; }                 // other subtitles meanwhile: again
                if (ws == null) { key = ""; note = "The words could not be chosen. The details are in Settings → Problem report."; failed = System.currentTimeMillis(); redraw(); return; }
                words = ws; note = "";
                restore();
                refill();
                ready = true;
                changed(true);
                judge();
            });
        });
    }

    private boolean aiOn() { return app.prefs().getBoolean(Player.lk("picks_ai"), true); }

    /** The AI on the PC reads the best candidates, a few at a time; when it is through, the words still open are chosen again. */
    private void judge() {
        PcLink pc = app.pc();
        if (!aiOn() || !ready || pc == null || PcBar.reach == PcBar.GONE || words.isEmpty() || !ai.isEmpty()) return;
        List<Picked.Word> top = new ArrayList<>(words);
        top.sort((x, y) -> Double.compare(y.score, x.score));
        top = new ArrayList<>(top.subList(0, Math.min(top.size(), Math.min(48, Math.max(12, want() * 2)))));
        for (Picked.Pick p : picks) for (Picked.Word w : words) if (w.w.equals(p.w) && !top.contains(w)) top.add(w);
        List<Subs.Cue> cues = new ArrayList<>(host.lines());
        List<Object> ask = new ArrayList<>();
        for (Picked.Word w : top) {
            List<Picked.Line> ls = new ArrayList<>(w.lines);
            ls.sort((x, y) -> Double.compare(y.fit, x.fit));
            List<Object> in = new ArrayList<>();
            for (Picked.Line l : ls.subList(0, Math.min(3, ls.size()))) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("i", l.i); m.put("said", l.said); m.put("text", text(cues, l.i)); m.put("before", text(cues, l.i - 1)); m.put("after", text(cues, l.i + 1));
                in.add(m);
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("w", w.w); m.put("lines", in);
            ask.add(m);
        }
        Map<String, Object> body = new LinkedHashMap<>(), all = new HashMap<>();
        body.put("lang", lang); body.put("words", ask);
        String k = key;
        ai = "The AI on your PC reads the lines…";
        fillList();
        app.bg(() -> {
            try {
                for (int go = 0; go < 12 && k.equals(key) && !Ui.gone(a); go++) {
                    Map<String, Object> r = pc.post("/api/picks/judge", body, 130000);
                    int had = all.size();
                    all.putAll(Json.obj(r.get("words")));
                    if (r.containsKey("off") || Json.num(r.get("left"), 0) <= 0 || go > 0 && all.size() <= had) break;
                }
            } catch (IOException | RuntimeException ignored) { }          // not reachable, or an older Glossa there: the words stay as they were chosen
            app.post(() -> {
                if (Ui.gone(a) || !k.equals(key) || !ready) return;
                ai = "";
                if (!all.isEmpty()) judged(all);
                changed(true);
            });
        });
    }

    private static String text(List<Subs.Cue> l, int i) { return i < 0 || i >= l.size() ? "" : l.get(i).text.replace('\n', ' '); }

    private void judged(Map<String, Object> all) {
        Map<String, Picked.Word> ok = new HashMap<>();
        List<Picked.Word> ws = new ArrayList<>();
        for (Picked.Word w : words) { Picked.Word x = Picked.judged(w, Json.obj(all.get(w.w))); if (x != null) { ws.add(x); ok.put(x.w, x); } }
        words = ws;
        List<Picked.Pick> stay = new ArrayList<>();                    // what you decided, what is being asked, and what lies behind stays (unless it is no word)
        for (Picked.Pick p : picks) {
            Picked.Word x = ok.get(p.w);
            if (!(p.kept || isMaking(p) || p == on || !p.instead.isEmpty() || x != null && p.line.start < now() + 5)) continue;
            if (x != null && !p.kept) p.take(x);
            stay.add(p);
        }
        picks = Picked.fill(stay, words, want(), out(), now(), host.length());
    }

    /** The whole sentence of a pick, which may go over several lines. */
    static String sentence(List<Subs.Cue> l, Picked.Pick p) {
        StringBuilder s = new StringBuilder();
        for (int i = p.line.a; i <= p.line.z && i < l.size(); i++) { if (s.length() > 0) s.append(' '); s.append(text(l, i)); }
        return s.toString();
    }

    private static final class Seen { int n; long rank; boolean looked, saved; String say = ""; Boolean cap; final Map<Integer, String> in = new LinkedHashMap<>(); }

    /** The words of the video that you do not know, with what each is worth (off the screen's thread). */
    private List<Picked.Word> read(List<Subs.Cue> cues, Set<Integer> marked) {
        Map<String, String> state = new HashMap<>(), base = new HashMap<>();
        Map<String, Seen> all = new LinkedHashMap<>();
        List<Set<String>> fresh = new ArrayList<>();
        int[] many = new int[cues.size()];
        boolean ranks = false;
        for (int i = 0; i < cues.size(); i++) {
            String text = cues.get(i).text;
            Set<String> here = new HashSet<>();
            for (int[] w : Subs.words(text)) {
                many[i]++;
                String said = text.substring(w[0], w[1]);
                if (said.length() < 2 && said.charAt(0) < 0x2E80) continue;                       // (one letter; a single kanji is a word)
                String st = state.get(said);
                if (st == null) { st = host.isName(said) ? "" : col.state(said); state.put(said, st); }
                if (!isNew(st)) continue;
                if (st.equals("u") && Picked.titled(text, w[0]) && app.dicts.name(said, lang) > 0) continue;      // Herr Müller
                String b = base.get(said);
                if (b == null) {
                    Dictionaries.Result r = app.dicts.lookup(said, lang);
                    b = r.found() ? r.lemma() : said.toLowerCase(Locale.ROOT);
                    base.put(said, b);
                    Seen s = all.computeIfAbsent(b, x -> new Seen());
                    if (r.freq > 0 && (s.rank == 0 || r.freq < s.rank)) s.rank = r.freq;
                    ranks |= r.freq > 0;
                }
                Seen s = all.get(b);
                s.n++;
                s.looked |= st.equals("e"); s.saved |= st.equals("s");
                s.in.putIfAbsent(i, said);
                if (s.say.isEmpty()) s.say = said;
                if (s.cap == null && !Picked.first(text, w[0])) { s.say = said; s.cap = Character.isUpperCase(said.charAt(0)); }
                here.add(b);
            }
            fresh.add(here);
        }
        Map<String, Object> pc = askPc(all);
        List<Picked.Word> out = new ArrayList<>();
        for (Map.Entry<String, Seen> e : all.entrySet()) {
            Seen s = e.getValue();
            double score; String why, show = e.getKey();
            if (pc != null) {
                Map<String, Object> m = Json.obj(pc.get(e.getKey()));
                if (m.isEmpty()) continue;                                                      // not worth a card, says the PC
                score = Json.num(m.get("score"), 0);
                show = Json.str(m.get("show"), show);
                List<String> y = new ArrayList<>();
                for (Object o : Json.arr(m.get("why"))) y.add(String.valueOf(o));
                why = TextUtils.join(" · ", y);
            } else {
                score = Picked.worth(s.n, s.rank, ranks, s.looked, s.saved);
                if (score < Picked.LEAST) continue;
                why = Picked.why(s.n, s.rank, s.looked, s.saved);
            }
            List<Picked.Line> in = new ArrayList<>();
            for (Map.Entry<Integer, String> l : s.in.entrySet()) {
                int i = l.getKey();
                Subs.Cue c = cues.get(i);
                double fit = Picked.lineFit(c.text, Picked.fit(c.text, c.end - c.start, fresh.get(i).size() - 1, many[i], marked.contains(i), !host.translation(i).isEmpty()));
                Picked.Line x = new Picked.Line(i, c.start, c.end, fit, l.getValue());
                Picked.span(x, cues);
                in.add(x);
            }
            Picked.Word x = new Picked.Word(e.getKey(), score, why, in);
            x.show = show;
            out.add(x);
        }
        return out;
    }

    /** What the PC says the words are worth: it knows its frequency lists, the other episodes and your history. Null: it cannot be asked, the phone judges. */
    private Map<String, Object> askPc(Map<String, Seen> all) {
        PcLink pc = app.pc();
        if (pc == null || PcBar.reach == PcBar.GONE || all.isEmpty()) return null;
        Map<String, Object> ws = new LinkedHashMap<>(), body = new LinkedHashMap<>();
        for (Map.Entry<String, Seen> e : all.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("n", e.getValue().n); m.put("st", e.getValue().saved ? "s" : "u"); m.put("said", e.getValue().say);
            if (e.getValue().cap != null) m.put("cap", e.getValue().cap);
            ws.put(e.getKey(), m);
        }
        body.put("lang", lang); body.put("words", ws); body.put("video", pcName);
        try {
            Map<String, Object> out = new HashMap<>(), r = pc.post("/api/recommend/words", body, 8000);
            for (Object o : Json.arr(r.get("words"))) out.put(Json.str(Json.obj(o).get("w"), ""), o);
            return out.isEmpty() || "none".equals(Json.str(r.get("freq"), "")) ? null : out;
        } catch (IOException | RuntimeException e) { return null; }
    }

    private void refill() { picks = Picked.fill(picks, words, want(), out(), now(), host.length()); }

    // ---- kept for each video
    private String prefKey() { return "vpicks_" + name; }

    private void restore() {
        Map<String, Object> m;
        try { m = Json.obj(Json.parse(app.prefs().getString(prefKey(), "{}"))); } catch (RuntimeException e) { return; }
        if (!lang.equals(Json.str(m.get("lang"), ""))) return;
        n = (int) Json.num(m.get("n"), 0);
        for (Object o : Json.arr(m.get("skip"))) skipped.add(String.valueOf(o));
        List<Subs.Cue> cues = host.lines();
        for (Object o : Json.arr(m.get("kept"))) {
            Map<String, Object> x = Json.obj(o);
            double t = Json.num(x.get("start"), 0);
            int i = Math.max(0, Subs.around(cues, t + 0.01));
            Subs.Cue c = cues.get(i);
            Picked.Pick p = new Picked.Pick(Json.str(x.get("w"), ""), "", new Picked.Line(i, c.start, c.end, 0, Json.str(x.get("said"), "")));
            p.show = Json.str(x.get("show"), p.w);
            p.kept = true;
            picks.add(p);
        }
        for (Object o : Json.arr(m.get("open"))) {                    // open the last time: unless you know the word by now, or it has a card
            Map<String, Object> x = Json.obj(o);
            String w = Json.str(x.get("w"), "");
            if (skipped.contains(w)) continue;
            for (Picked.Word c : words) if (c.w.equals(w)) for (Picked.Line l : c.lines) if (Math.abs(l.start - Json.num(x.get("start"), -9)) < 0.05) {
                boolean has = false;
                for (Picked.Pick p : picks) has |= p.w.equals(w) || p.line.i == l.i;
                if (!has) { Picked.Pick p = new Picked.Pick(w, c.why, l); p.take(c); picks.add(p); }
            }
        }
    }

    private void save() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> k = new ArrayList<>(), o = new ArrayList<>();
        for (Picked.Pick p : picks) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("w", p.w); x.put("start", p.line.start); x.put("said", p.line.said);
            if (!p.show.equals(p.w)) x.put("show", p.show);
            (p.kept ? k : o).add(x);
        }
        m.put("lang", lang); m.put("n", n); m.put("skip", new ArrayList<Object>(skipped)); m.put("kept", k); m.put("open", o);
        app.prefs().edit().putString(prefKey(), Json.write(m)).apply();
    }

    private Set<Integer> drawn = new TreeSet<>();

    private void changed(boolean save) {
        if (save && ready) save();
        redraw();
    }

    /** The marks in the lines and on the time line, and the open list. */
    private void redraw() {
        Set<Integer> now = new TreeSet<>(), all = new TreeSet<>(drawn);
        if (on()) for (Picked.Pick p : picks) if (!p.kept) now.add(p.line.i);
        all.addAll(now);
        drawn = now;
        host.changed(all);
        fillList();
    }

    // ---------------------------------------------------------------- what you say to a word
    /** P goes, the next best one comes in (returned; null: there is none). */
    private Picked.Pick replace(Picked.Pick p) {
        Set<String> had = new HashSet<>();
        for (Picked.Pick x : picks) had.add(x.w);
        List<Picked.Pick> rest = new ArrayList<>(picks);              // (a new list: the lines are coloured on another thread)
        rest.remove(p);
        picks = Picked.fill(rest, words, want(), out(), now(), host.length());
        for (Picked.Pick x : picks) if (!had.contains(x.w)) { x.instead = p.show; return x; }
        return null;
    }

    private String where(Picked.Pick p) { return review ? "played next" : p.line.to < now() ? "said earlier, asked at the end" : "at " + Ui.time(p.line.start); }

    private void skip(Picked.Pick p) {
        List<Picked.Pick> before = picks;
        skipped.add(p.w);
        Picked.Pick nw = replace(p);
        changed(true);
        Snack.show(a, nw == null ? "“" + p.show + "” skipped. No other word here is worth a card" : "“" + p.show + "” skipped: “" + nw.show + "” instead (" + where(nw) + ")",
                "Undo", () -> { skipped.remove(p.w); back(before); }, null, null);
        done(p);
    }

    private void know(Picked.Pick p) {
        WordStore ws = app.store(lang);
        Set<String> k = new LinkedHashSet<>();
        k.add(p.w.toLowerCase(Locale.ROOT));
        k.add(p.line.said.toLowerCase(Locale.ROOT));
        k.removeIf(ws::isKnown);                                  // (Undo takes back only what this added)
        ws.markKnown(k);
        List<Picked.Pick> before = picks;
        gone.add(p.w);
        Picked.Pick nw = replace(p);
        host.recolour();
        changed(true);
        Snack.show(a, "You know “" + p.show + "”" + (nw == null ? "" : ": “" + nw.show + "” instead (" + where(nw) + ")"),
                "Undo", () -> { ws.markUnknown(k); gone.remove(p.w); host.recolour(); back(before); }, null, null);
        done(p);
    }

    /** Undo: the picks as they were; cards made meanwhile stay. */
    private void back(List<Picked.Pick> before) {
        List<Picked.Pick> l = new ArrayList<>(before);
        for (Picked.Pick p : picks) if (p.kept && !l.contains(p)) l.add(p);
        l.sort(java.util.Comparator.comparingDouble(p -> p.line.start));
        picks = l;
        changed(true);
    }

    private void keep(Picked.Pick p, Runnable then) {
        if (p.kept || isMaking(p)) return;
        making.put(p, System.currentTimeMillis());
        String k = key;
        host.request(p, r -> {
            if (Ui.gone(a)) return;
            if (!Tray.on() && !Cards.ready(a, r, () -> keep(p, then))) { making.remove(p); return; }          // AnkiDroid is asked for or set up first: the word waits
            Cards.make(a, r, () -> {
                making.remove(p);
                if (!k.equals(key)) return;
                p.kept = true;
                changed(true);
                if (then != null) then.run();
            });
            done(p);
        });
    }

    /** Decided: on with the video, or with the next word from earlier. */
    private void done(Picked.Pick p) {
        if (on != p) return;
        hide();
        if (list != null) after = this::goOn; else goOn();
    }

    private void goOn() { if (review) nextFromEarlier(); else host.play(); }

    private Runnable after;                                    // what comes when the list is closed

    /** A picked word that got its card or became known another way (its word card): it counts, or is replaced. */
    void check() {
        if (!on() || !ready) return;
        checked = System.currentTimeMillis();
        boolean ch = false;
        for (Picked.Pick p : open()) {
            String st = host.isName(p.line.said) ? "" : col.state(p.line.said);
            if (isNew(st)) continue;
            ch = true;
            if (st.isEmpty() || st.equals("k")) { gone.add(p.w); replace(p); } else p.kept = true;
            done(p);
        }
        if (ch) changed(true);
    }

    // ---------------------------------------------------------------- while it plays
    /** The next time at which the player has to look (Infinity: none). */
    double nextStop(double t) {
        double best = Double.POSITIVE_INFINITY;
        if (on() && ready && stops()) for (Picked.Pick p : picks) if (!p.kept && p.line.to - 0.1 > t) best = Math.min(best, p.line.to - 0.1);
        return best;
    }

    /** Called again and again by the player. FREE: nothing else is going on (a loop, primed listening, the lock, a small window). Returns the line it stops at, -1: none. */
    int tick(double t, boolean playing, boolean free) {
        if (!on()) { if (card != null) hide(); return -1; }
        if (!busy && !(ready && key.equals(keyNow())) && System.currentTimeMillis() - failed > 15000) load();
        if (!ready) return -1;
        if (System.currentTimeMillis() - checked > 5000) check();
        if (review) {
            if (playing && !clip && t < host.length() - 2) { review = false; hide(); }                    // you went back into the video
            return -1;
        }
        if (playing && card != null) hide();                                                              // you play on without a word: it is asked at the end
        if (!playing || !free || !stops()) return -1;
        for (Picked.Pick p : open()) {
            if (t < p.line.to - 0.4) { asked.remove(p.w); continue; }                                     // before it, or you went back
            if (t < p.line.to - 0.12 || t > p.line.to + 0.6 || !asked.add(p.w)) continue;
            host.pause();
            ask(p, "twice".equals(then()));
            return p.line.i;
        }
        return -1;
    }

    private void ask(Picked.Pick p, boolean hearFirst) {
        if (!hearFirst) { show(p); return; }
        clip = true;
        host.hear(p.line.from - 0.1, p.line.to + 0.15, () -> { clip = false; if (!Ui.gone(a) && on() && !p.kept && picks.contains(p)) show(p); else if (review) nextFromEarlier(); });
    }

    /** You moved in the video while a line was being played. */
    void moved() { clip = false; }

    // ---------------------------------------------------------------- the end
    /** The video is over. True: some words are still asked first (over() comes after them). */
    boolean atEnd() {
        if (review && (card != null || clip)) return true;
        review = false;
        if (!on() || !ready || reviewed || !key.equals(keyNow())) return false;
        check();
        if (open().isEmpty()) return false;
        if (!stops()) { reviewed = true; show(true); return true; }
        review = true;
        host.pause();
        int k = open().size();
        Ui.toast(a, k + " more from earlier in the video");
        nextFromEarlier();
        return true;
    }

    private void nextFromEarlier() {
        List<Picked.Pick> l = open();
        if (l.isEmpty()) { finish(); return; }
        ask(l.get(0), true);
    }

    private void finish() {
        hide();
        review = false; reviewed = true;
        int k = kept();
        Ui.toast(a, k == 0 ? "No cards from this video" : k + (k == 1 ? " card" : " cards") + " from this video");
        host.over();
    }

    // ---------------------------------------------------------------- the question
    void hide() {
        on = null;
        if (card != null) { root.removeView(card); card = null; }
    }

    /** The phone was turned. */
    void turned() { if (on != null) { Picked.Pick p = on; hide(); show(p); } }

    private TextView big(String s, String says, boolean main, View.OnClickListener l) {
        TextView b = Kit.textButton(a, s, says, main, l);
        b.setTextSize(16);
        b.setMinHeight(Ui.dp(a, 52));
        b.setPadding(Ui.dp(a, 6), 0, Ui.dp(a, 6), 0);
        return b;
    }

    private void show(Picked.Pick p) {
        hide();
        Snack.hide();
        on = p;
        LinearLayout box = Ui.col(a);
        box.setPadding(Ui.dp(a, 18), Ui.dp(a, 14), Ui.dp(a, 18), Ui.dp(a, 12));
        box.setClickable(true);                                                       // a finger beside the buttons is not for the player under it
        TextView top = Ui.text(a, "Card " + (kept() + 1) + " of " + Math.max(picks.size(), kept() + 1) + (review ? " · from earlier in the video" : "") + (p.why.isEmpty() ? "" : " · " + p.why), 12.5f, Ui.DIM);
        top.setMaxLines(2);
        top.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(top);
        TextView w = Ui.text(a, p.show, 25, Ui.TEXT), mean = Ui.text(a, "…", 15.5f, Ui.TEXT);
        w.setTypeface(Ui.bold());
        w.setPadding(0, Ui.dp(a, 4), 0, 0);
        w.setContentDescription("The word card of " + p.show);
        w.setOnClickListener(v -> host.look(p));
        box.addView(w);
        mean.setMaxLines(3);
        mean.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(mean);
        TextView line = Ui.text(a, marked(p), 15, Ui.mix(Ui.BG, Ui.TEXT, 0.8f));
        line.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 12));
        line.setMaxLines(3);
        line.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(line);
        LinearLayout three = Ui.row(a);
        View[] bs = {big("Keep", "Keep: makes the card from this line", true, v -> keep(p, null)), big("Skip", "Skip: the next best word takes its place", false, v -> skip(p)),
                big("I know it", "I know it: into your known words, and the next best word takes its place", false, v -> know(p))};
        for (int k = 0; k < bs.length; k++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, k == 0 ? 1.25f : 1f);
            if (k > 0) lp.leftMargin = Ui.dp(a, 8);
            three.addView(bs[k], lp);
        }
        box.addView(three);
        LinearLayout foot = Ui.row(a);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setPadding(0, Ui.dp(a, 8), 0, 0);
        Picked.Pick nx = Picked.next(picks, words, want(), out(), now(), host.length());
        TextView hint = Ui.text(a, nx == null ? "No other word here is worth a card" : "If you skip it: " + nx.show + ", " + where(nx), 12.5f, Ui.DIM);
        foot.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        foot.addView(Kit.textButton(a, "Hear it", "The line again", false, v -> ask(p, true)));
        if (review) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = Ui.dp(a, 8);
            foot.addView(Kit.textButton(a, "Finish", "Leave the rest", false, v -> finish()), lp);
        }
        box.addView(foot);
        android.widget.ScrollView sc = new android.widget.ScrollView(a);                                 // (big letters on a phone held sideways)
        sc.setBackground(Ui.raised(Ui.dp(a, 24)));
        sc.setElevation(Ui.dp(a, 12));
        sc.addView(box);
        int wide = a.getResources().getDisplayMetrics().widthPixels, side = Ui.dp(a, 8);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.min(wide - 2 * side, Ui.dp(a, 520)), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.setMargins(0, side, 0, side);
        root.addView(sc, lp);
        card = sc;
        if (!p.here.isEmpty()) { mean.setText("✦ " + p.here); mean.setContentDescription("It means here: " + p.here); return; }
        app.bg(() -> {
            String g = WordList.here(p.line.said, lang);
            app.post(() -> mean.setText(g.isEmpty() ? "No meaning in your dictionaries: tap the word for its card" : g));
        });
    }

    /** Its line, with the word marked. */
    private CharSequence marked(Picked.Pick p) {
        SpannableString s = new SpannableString(sentence(host.lines(), p));
        mark(s, p);
        return s;
    }

    private static void mark(SpannableString s, Picked.Pick p) {
        for (int[] w : Subs.words(s.toString())) if (s.toString().substring(w[0], w[1]).equals(p.line.said)) {
            s.setSpan(new BackgroundColorSpan(0x66F5C211), w[0], w[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new StyleSpan(Typeface.BOLD), w[0], w[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    /** The word picked in line I that is still open, or null. */
    private Picked.Pick at(int i) {
        if (on() && ready) for (Picked.Pick p : picks) if (!p.kept && p.line.i == i) return p;
        return null;
    }

    boolean has(int i) { return at(i) != null; }

    /** Marks the picked word in the coloured text of line I. */
    SpannableString mark(SpannableString s, int i) {
        Picked.Pick p = at(i);
        if (p != null) mark(s, p);
        return s;
    }

    /** The marks of the time line: where (seconds), and whether the card is made. */
    void marks(Timeline tl, double delay) {
        boolean show = on() && ready;
        int[] ms = new int[show ? picks.size() : 0];
        boolean[] made = new boolean[ms.length];
        for (int k = 0; k < ms.length; k++) { ms[k] = (int) ((picks.get(k).line.start + delay) * 1000); made[k] = picks.get(k).kept; }
        tl.marks(ms, made);
    }

    // ---------------------------------------------------------------- the list
    /** ENDED: the video is over; closing the list goes on. */
    void show(boolean ended) {
        if (list != null && list.isShowing()) return;
        host.listOpen(true);
        rows = Ui.col(a);
        rows.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), Ui.dp(a, 18));
        fillList();
        list = Ui.sheet(a, "Picked words", Ui.scroll(a, rows), true);
        list.setOnDismissListener(d -> { 
            Runnable then = after != null ? after : ended ? host::over : null;
            list = null; rows = null; after = null;
            if (Ui.gone(a)) return;
            host.listOpen(false);
            if (then != null) then.run();
        });
        if (on()) load();
    }

    private void set(String k, Object v) {
        android.content.SharedPreferences.Editor e = app.prefs().edit();
        if (v instanceof Integer) e.putInt(Player.lk(k), (Integer) v); else if (v instanceof Boolean) e.putBoolean(Player.lk(k), (Boolean) v); else e.putString(Player.lk(k), String.valueOf(v));
        e.apply();
    }

    private void recount() { if (ready) { refill(); changed(true); } else fillList(); }

    private void fillList() {
        LinearLayout l = rows;
        if (l == null) return;
        l.removeAllViews();
        LinearLayout g = Ui.group(a);
        Ui.switchRow(g, "Pick words for cards", "The best new words of each video are chosen for you. Skip one, and the next best takes its place.", on(), (b, yes) -> {
            set("picks", yes);
            if (yes) load(); else { hide(); review = false; }
            redraw();
        });
        if (on()) {
            Ui.pickRow(g, "Cards from this video", n > 0 ? n + "" : usual() + " (usual)", v -> {
                int u = usual();
                TreeSet<Integer> t = new TreeSet<>(java.util.Arrays.asList(3, 5, 8, 10, 12, 15, 20, 25, 30, 40, 50));
                t.add(want());
                List<Integer> v0 = new ArrayList<>(t);
                String[] say = new String[v0.size() + 1];
                say[0] = "The usual number (" + u + ")";
                for (int k = 0; k < v0.size(); k++) say[k + 1] = v0.get(k) + " cards";
                Ui.choose(a, "Cards from this video", say, n == 0 ? 0 : v0.indexOf(n) + 1, k -> {
                    n = k == 0 ? 0 : v0.get(k - 1);
                    recount();
                    if (ready && picks.size() < want()) Ui.toast(a, "Only " + picks.size() + (picks.size() == 1 ? " word is" : " words are") + " worth a card here");
                });
            });
            int u = Math.max(0, java.util.Arrays.asList(USUAL).indexOf(app.prefs().getString(Player.lk("picks_usual"), "t3")));
            Ui.pickRow(g, "Usual number", USUAL_SAY[u], v -> Ui.choose(a, "Usual number", USUAL_SAY, u, k -> { set("picks_usual", USUAL[k]); recount(); }));
            String[] most = new String[MOST.length];
            int m = 4;
            for (int k = 0; k < most.length; k++) { most[k] = MOST[k] + " cards"; if (MOST[k] == app.prefs().getInt(Player.lk("picks_max"), 30)) m = k; }
            int mm = m;
            Ui.pickRow(g, "At most", most[m], v -> Ui.choose(a, "At most", most, mm, k -> { set("picks_max", MOST[k]); recount(); }));
            int af = Math.max(0, java.util.Arrays.asList(AFTER).indexOf(then()));
            Ui.pickRow(g, "After a picked line", AFTER_SAY[af], v -> Ui.choose(a, "After a picked line", AFTER_SAY, af, k -> { set("picks_after", AFTER[k]); fillList(); }));
            if (app.pc() != null) Ui.switchRow(g, "The AI helps to choose", "The AI on your PC leaves out names and mistakes, and finds the line that shows best what a word means.", aiOn(), (b, yes) -> { set("picks_ai", yes); if (yes) judge(); });
        }
        l.addView(g);
        if (on() && !ai.isEmpty()) l.addView(Ui.hint(a, "✦ " + ai));
        if (!on()) return;
        String none = host.lines().isEmpty() ? "This video has no subtitles yet: the words are picked from them." : !note.isEmpty() ? note : !ready ? "Choosing the words…" : picks.isEmpty() ? "No word here is worth a card." : "";
        if (!none.isEmpty()) { l.addView(Ui.hint(a, none)); return; }
        List<Picked.Pick> late = new ArrayList<>();
        l.addView(Ui.section(a, "The words · " + kept() + " of " + picks.size() + " kept"));
        for (Picked.Pick p : picks) if (past(p)) late.add(p); else l.addView(row(p));
        if (!late.isEmpty()) l.addView(Ui.section(a, stops() ? "Earlier in the video: asked at the end" : "Earlier in the video"));
        for (Picked.Pick p : late) l.addView(row(p));
        if (picks.size() < want()) l.addView(Ui.hint(a, "No other word here is worth a card."));
        List<Picked.Pick> left = open();
        if (left.size() > 1) {
            TextView all = big("Keep all " + left.size(), "Keep all: makes the cards of all words still open", true, v -> keepAll(left, 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(a, 14);
            l.addView(all, lp);
        }
    }

    private void keepAll(List<Picked.Pick> l, int k) {
        while (k < l.size() && (l.get(k).kept || !picks.contains(l.get(k)))) k++;
        int next = k + 1;
        if (k < l.size()) keep(l.get(k), () -> keepAll(l, next));
    }

    private View row(Picked.Pick p) {
        LinearLayout r = Ui.col(a);
        r.setPadding(Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10));
        LinearLayout say = Ui.col(a);
        say.setBackground(Ui.press(0, 0, Ui.dp(a, 10)));
        TextView w = Ui.text(a, (p.kept ? "✓ " : "") + p.show + (p.here.isEmpty() ? "" : "  ·  " + p.here), 18, p.kept ? Ui.good() : Ui.TEXT), y = Ui.text(a, Ui.time(p.line.start) + (p.instead.isEmpty() || p.kept ? "" : " · instead of " + p.instead) + (p.why.isEmpty() ? "" : " · " + p.why), 12.5f, Ui.DIM);
        w.setTypeface(Ui.bold());
        TextView t = Ui.text(a, marked(p), 14.5f, Ui.mix(Ui.BG, Ui.TEXT, 0.8f));
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        say.addView(w); say.addView(t); say.addView(y);
        say.setContentDescription(p.show + ". Go to its line");
        w.setContentDescription("The word card of " + p.show);
        w.setOnClickListener(v -> { after = () -> { hide(); host.look(p); }; Ui.dismiss(list); });
        say.setOnClickListener(v -> { after = () -> { hide(); host.go(p.line.start); }; Ui.dismiss(list); });
        r.addView(say);
        if (p.kept || isMaking(p)) return r;
        LinearLayout bs = Ui.row(a);
        bs.setPadding(0, Ui.dp(a, 8), 0, 0);
        View[] b = {Kit.textButton(a, "Keep", "Keep: makes the card from this line now", false, v -> { keep(p, null); fillList(); }), Kit.textButton(a, "Skip", "Skip: the next best word takes its place", false, v -> skip(p)),
                Kit.textButton(a, "I know it", "I know it: into your known words, and the next best word takes its place", false, v -> know(p))};
        for (View x : b) { x.setPadding(Ui.dp(a, 4), 0, Ui.dp(a, 4), 0); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); lp.rightMargin = Ui.dp(a, 6); bs.addView(x, lp); }
        r.addView(bs);
        return r;
    }
}
