package com.batchmine.pocket;

import android.app.Dialog;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.WordStore;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What next (28 Dec 2026), the PC's page of that name: what to go on with by the words that come up most in everything you have, the steps to a goal,
 * the key words of a title, and the episodes and chapters that bring back words you are about to forget. The PC counts (/api/nextup); its last answer
 * is kept, so the list is there with the PC off too.
 */
final class NextWords {
    private NextWords() { }

    private static final Map<String, String> NOTE = new HashMap<>();                 // what the PC is doing, or why there is no list
    private static final Set<String> BUSY = new HashSet<>();
    private static final Map<String, Long> AT = new HashMap<>();
    private static final Map<String, List<Runnable>> TELL = new HashMap<>();          // who waits for the answer: Home and the page may both
    static long again = 3000;

    static void register() { Extras.homeCard("next_words", 140, NextWords::homeCard); }

    static void forgetForTest() { NOTE.clear(); BUSY.clear(); AT.clear(); TELL.clear(); }

    private static String key(String lang) { return "nextup_" + lang; }

    /** Asks the PC when the last answer is older than MAXAGE (ms); CHANGED runs on the screen's thread after each answer. It may count for a while first. */
    static void ask(String lang, long maxAge, Runnable changed) {
        Long at = AT.get(lang);
        if (App.get().pc() == null || at != null && System.currentTimeMillis() - at < maxAge) return;
        List<Runnable> l = TELL.computeIfAbsent(lang, k -> new ArrayList<>());
        if (!l.contains(changed)) l.add(changed);
        if (BUSY.add(lang)) ask(lang, 0);
    }

    private static void ask(String lang, int n) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) { BUSY.remove(lang); TELL.remove(lang); return; }
        app.bg(() -> {
            Map<String, Object> got = null;
            String no = "";
            try { got = pc.get("/api/nextup?lang=" + PcLink.enc(lang), 60000); }
            catch (IOException | RuntimeException e) { no = String.valueOf(e.getMessage()).contains("answered 404") ? "The PC needs the newest Glossa for this." : MainActivity.explain(e); }
            Map<String, Object> r = got;
            String why = no;
            app.post(() -> {
                boolean list = r != null && r.get("rows") != null;
                NOTE.put(lang, r == null ? why : list ? "" : Json.str(r.get("error"), Json.str(r.get("note"), "The PC is counting your words") + "…"));
                if (list) PcMore.keep(key(lang), r);
                boolean more = r != null && (Json.bool(r.get("pending"), false) || Json.bool(r.get("updating"), false));
                if (more && n < 200) app.later(() -> ask(lang, n + 1), again);
                else { BUSY.remove(lang); if (r != null) AT.put(lang, System.currentTimeMillis()); }
                List<Runnable> tell = new ArrayList<>(TELL.getOrDefault(lang, Collections.emptyList()));
                if (!BUSY.contains(lang)) TELL.remove(lang);
                for (Runnable t : tell) t.run();
            });
        });
    }

    // ---------------------------------------------------------------- one title
    private static boolean film(Map<String, Object> x) { return "film".equals(Json.str(x.get("kind"), "")); }

    static String name(Map<String, Object> x) { String f = Json.str(x.get("first"), ""); return film(x) && !f.isEmpty() ? f : Json.str(x.get("name"), "?"); }

    /** Which part of it: "Episode 4 and the 2 after it", "go on reading, chapter 3". */
    static String where(Map<String, Object> x) {
        String f = Json.str(x.get("first"), ""), nm = Json.str(x.get("name"), "");
        int n = (int) Json.num(x.get("n"), 1);
        if (film(x)) return nm.equals(f) ? "" : nm;
        if (x.get("path") != null) return Json.bool(x.get("one"), false) ? "" : n > 1 ? f + " and the " + (n == 2 ? "one" : (n - 1) + "") + " after it" : f;
        return Json.bool(x.get("begun"), false) ? "go on reading" + (f.isEmpty() ? "" : ", " + f) : "from the start";
    }

    private static String file(String path) { return path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1); }

    private static String letters(String s) { return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", ""); }

    /** Opens it here; null: this phone cannot (a book the PC has only as a file, a video that is not in its list). */
    static Runnable open(MainActivity a, Map<String, Object> x) {
        String path = Json.str(x.get("path"), ""), doc = Json.str(x.get("doc"), "");
        if (!doc.isEmpty()) return () -> PcMore.readPc(a, doc);
        if (path.isEmpty()) return null;
        for (PcVideos.Series s : PcVideos.series(App.get().lang())) for (PcVideos.Item i : s.eps) if (i.name.equals(file(path))) return () -> a.playPc(s, i);
        String ep = letters(file(path).replaceFirst("\\.\\w+$", "").replaceFirst("^\\d{4}-\\d\\d-\\d\\d ", ""));       // the PC's name of a downloaded episode: "2026-12-01 Title.mp3"
        for (PcPods.Show s : a.pods()) for (PcPods.Ep e : s.eps) {
            String t = letters(e.title);
            if (!ep.isEmpty() && (t.equals(ep) || ep.length() > 40 && t.startsWith(ep)) && letters(path).contains(letters(s.title))) return () -> PcPods.play(a, e, -1);
        }
        return null;
    }

    private static String join(String... xs) { List<String> l = new ArrayList<>(); for (String s : xs) if (!s.isEmpty()) l.add(s); return String.join(" · ", l); }

    private static String pct(Object o) { double d = Json.num(o, 0); return d == Math.rint(d) ? (int) d + "%" : String.format(Locale.ENGLISH, "%.1f%%", d); }

    private static String slipping(int n) { return n + (n == 1 ? " word" : " words") + " you are about to forget"; }

    private static View row(MainActivity a, Dialog d, Map<String, Object> x, String under, String says, Runnable keys, Runnable hide) {
        LinearLayout c = Ui.card(a);
        LinearLayout top = Ui.row(a);
        TextView h = Ui.text(a, name(x), 16, Ui.TEXT);
        h.setTypeface(Ui.medium());
        h.setMaxLines(2);
        h.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(h, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (hide != null) top.addView(Kit.iconButton(a, R.drawable.ic_pl_close, "Never suggest “" + name(x) + "”", false, v -> hide.run()));
        c.addView(top);
        if (!under.isEmpty()) c.addView(Ui.hint(a, under));
        if (!says.isEmpty()) c.addView(Ui.hint(a, says));
        chips(a, c, Json.arr(x.get("words")), 8);
        LinearLayout bs = Ui.row(a);
        Runnable go = open(a, x);
        if (go != null) bs.addView(Ui.small(a, x.get("path") != null ? "Play" : "Read", v -> { if (d != null) d.dismiss(); go.run(); }));
        if (keys != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            p.leftMargin = go == null ? 0 : Ui.dp(a, 8);
            bs.addView(Ui.small(a, "Key words", v -> keys.run()), p);
        }
        if (bs.getChildCount() > 0) Ui.add(c, bs, 10);
        return c;
    }

    private static void chips(MainActivity a, LinearLayout c, List<Object> words, int most) {
        Flow f = new Flow(a, 6);
        for (Object o : words.subList(0, Math.min(most, words.size()))) {
            List<Object> w = Json.arr(o);
            if (!w.isEmpty()) f.addView(PcLists.chip(a, Json.str(w.get(0), "") + (w.size() > 1 ? " ×" + (int) Json.num(w.get(1), 0) : ""), Json.str(w.get(0), "")));
        }
        if (f.getChildCount() > 0) Ui.add(c, f, 8);
    }

    private static String useful(Map<String, Object> x) {
        int n = (int) Json.num(x.get("useful"), 0), back = (int) Json.num(x.get("back"), 0);
        return (n == 0 ? "No new word comes up often here and in your other titles" : n == 1 ? "1 new word comes up often here and in your other titles" : n + " new words come up often here and in your other titles")
                + (back >= 3 ? ". It also brings back " + slipping(back) : "");
    }

    // ---------------------------------------------------------------- the page
    static void page(MainActivity a) {
        String lang = App.get().lang();
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 16));
        Dialog d = Ui.sheet(a, "What next", Ui.scroll(a, l), true);
        int[] shown = {10};
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> { if (!a.isFinishing() && d.isShowing()) draw(a, d, l, lang, shown, draw[0]); };
        draw[0].run();
        ask(lang, 60000, draw[0]);
    }

    private static void draw(MainActivity a, Dialog d, LinearLayout l, String lang, int[] shown, Runnable again) {
        l.removeAllViews();
        Map<String, Object> r = PcMore.raw(key(lang));
        String note = App.get().pc() == null ? "Link the PC first (Settings): it counts the words of what you have." : NOTE.getOrDefault(lang, "");
        if (r.get("rows") == null) { l.addView(Ui.hint(a, note.isEmpty() ? "Asking the PC…" : note)); return; }
        if (!note.isEmpty()) l.addView(Ui.hint(a, "The list of the last time. " + note));
        goal(a, d, l, lang, r, again);
        List<Object> rows = Json.arr(r.get("rows")), back = Json.arr(r.get("again"));
        Kit.add(l, Kit.sectionHead(a, "The next hour or so", null, null));
        l.addView(Ui.hint(a, rows.isEmpty() ? "Nothing to suggest: everything is finished, put away or hidden." : "On top: new words you will meet again in your other titles, in something you can follow."));
        for (Object o : rows.subList(0, Math.min(shown[0], rows.size()))) {
            Map<String, Object> x = Json.obj(o);
            Ui.add(l, row(a, d, x, join(where(x), pct(x.get("known")) + " known"), useful(x), () -> keys(a, lang, Json.str(x.get("key"), ""), again), () -> hide(a, lang, x, again)), 10);
        }
        if (rows.size() > shown[0]) Ui.add(l, Ui.small(a, "Show " + (rows.size() - shown[0]) + " more", v -> { shown[0] = rows.size(); again.run(); }), 10);
        int hidden = (int) Json.num(r.get("hidden"), 0);
        if (hidden > 0) Ui.add(l, Ui.small(a, "Bring back " + hidden + " hidden", v -> set(a, lang, "unhide", true, again)), 10);
        int fading = (int) Json.num(r.get("fading"), 0);
        if (fading == 0) return;
        Kit.add(l, Kit.sectionHead(a, "Meet them again", null, null));
        l.addView(Ui.hint(a, String.format(Locale.ENGLISH, "%,d", fading) + (fading == 1 ? " word is" : " words are") + " about to slip away. "
                + (back.isEmpty() ? "None of your episodes or chapters brings back three of them." : "These bring back the most of them, in something you can follow.")));
        for (Object o : back) {
            Map<String, Object> x = Json.obj(o);
            boolean seen = Json.bool(x.get("seen"), false);
            Ui.add(l, row(a, d, x, join(seen && "book".equals(x.get("kind")) ? Json.str(x.get("first"), "") : where(x), seen ? "once more" : "", pct(x.get("known")) + " known"),
                    slipping((int) Json.num(x.get("back"), 0)), null, null), 10);
        }
    }

    private static void goal(MainActivity a, Dialog d, LinearLayout l, String lang, Map<String, Object> r, Runnable again) {
        String now = Json.str(r.get("goal"), "");
        List<Object> goals = Json.arr(r.get("goals"));
        Kit.add(l, Kit.sectionHead(a, "Your goal", now.isEmpty() ? "Choose" : "Change", v -> {
            String[] names = new String[goals.size() + 1];
            names[0] = "No goal";
            int at = 0;
            for (int i = 0; i < goals.size(); i++) {
                Map<String, Object> g = Json.obj(goals.get(i));
                names[i + 1] = Json.str(g.get("name"), "?") + " · " + pct(g.get("known"));
                if (now.equals(g.get("key"))) at = i + 1;
            }
            Ui.choose(a, "Your goal", names, at, k -> set(a, lang, "goal", k == 0 ? "" : Json.str(Json.obj(goals.get(k - 1)).get("key"), ""), again));
        }));
        Map<String, Object> x = Json.obj(r.get("route"));
        if (x.isEmpty()) {
            l.addView(Ui.hint(a, now.isEmpty() ? "Pick a series or book that is still too hard, and your other titles are put in the order that leads up to it."
                    : "Its words are not counted yet, or it is gone from the PC."));
            return;
        }
        String nm = Json.str(x.get("name"), "?");
        Runnable keys = () -> keys(a, lang, now, again);
        List<Object> steps = Json.arr(x.get("steps"));
        boolean ready = Json.num(x.get("start"), 0) >= Json.num(x.get("ready"), 100);
        l.addView(Ui.hint(a, "You know " + pct(x.get("start")) + " of the words of " + nm + (ready ? ": you are ready for it."
                : steps.isEmpty() ? ". None of your other titles brings you much closer: learn its key words."
                : ". These steps should bring you to about " + pct(x.get("end")) + "; from " + pct(x.get("ready")) + " on it reads well.")));
        if (!ready) for (int i = 0; i < steps.size(); i++) {
            Map<String, Object> s = Json.obj(steps.get(i));
            Ui.add(l, row(a, d, s, join("Step " + (i + 1), where(s), pct(s.get("known")) + " known by then"), "Brings you from " + pct(s.get("before")) + " to " + pct(s.get("after")) + " of " + nm, null, null), 10);
        }
        int learn = (int) Json.num(x.get("learn"), 0);
        Ui.add(l, row(a, d, x, where(x), ready || learn == 0 ? "" : "Then learn " + learn + (learn == 1 ? " word" : " words") + " of it, for the last bit", keys, null), 10);
    }

    private static void set(MainActivity a, String lang, String what, Object v, Runnable again) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) { Ui.toast(a, "Link the PC first (Settings)"); return; }
        app.bg(() -> {
            try {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("lang", lang); b.put(what, v);
                pc.post("/api/nextup", b, 20000);
                app.post(() -> {
                    Map<String, Object> r = new LinkedHashMap<>(PcMore.raw(key(lang)));
                    if (what.equals("goal")) { r.put("goal", v); r.remove("route"); PcMore.keep(key(lang), r); }
                    NOTE.put(lang, "The PC is counting…");
                    again.run();
                    ask(lang, 0, again);
                });
            } catch (IOException e) { app.post(() -> Ui.toast(a, MainActivity.explain(e))); }
        });
    }

    private static void hide(MainActivity a, String lang, Map<String, Object> x, Runnable again) {
        Ui.choose(a, "Never suggest “" + name(x) + "”?", new String[]{"Never suggest it"}, -1, k -> set(a, lang, "hide", Json.str(x.get("key"), ""), again));
    }

    // ---------------------------------------------------------------- key words
    static void keys(MainActivity a, String lang, String title, Runnable changed) {
        App app = App.get();
        WordStore ws = app.store(lang);
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 16));
        l.addView(Ui.hint(a, "The PC is counting its words…"));
        Dialog d = Ui.sheet(a, "Key words", Ui.scroll(a, l), true);
        String kept = "keywords_" + lang + "_" + Integer.toHexString(title.hashCode());
        Map<String, Object> last = PcMore.raw(kept);
        if (last.get("words") != null) words(a, l, lang, title, last, ws, changed);
        PcLink pc = app.pc();
        if (pc == null) return;
        app.bg(() -> {
            try {
                Map<String, Object> r = pc.get("/api/nextup/words?lang=" + PcLink.enc(lang) + "&n=50&key=" + PcLink.enc(title), 120000);
                app.post(() -> { PcMore.keep(kept, r); if (d.isShowing()) words(a, l, lang, title, r, ws, changed); });
            } catch (IOException e) {
                app.post(() -> { if (d.isShowing() && last.get("words") == null) { l.removeAllViews(); l.addView(Ui.hint(a, MainActivity.explain(e))); } });
            }
        });
    }

    private static void words(MainActivity a, LinearLayout l, String lang, String title, Map<String, Object> r, WordStore ws, Runnable changed) {
        l.removeAllViews();
        List<Map<String, Object>> xs = new ArrayList<>();
        for (Object o : Json.arr(r.get("words"))) if (!ws.isKnown(Json.str(Json.obj(o).get("word"), "").toLowerCase(Locale.ROOT))) xs.add(Json.obj(o));
        if (xs.isEmpty()) { l.addView(Ui.hint(a, Json.str(r.get("why"), "No new words: you know them all."))); return; }
        TextView h = Ui.text(a, Json.str(r.get("name"), ""), 16, Ui.TEXT);
        h.setTypeface(Ui.medium());
        l.addView(h);
        l.addView(Ui.hint(a, "You know " + pct(r.get("known")) + " of " + (Json.bool(r.get("rest"), false) ? "what is left of it" : "its words") + ". With these words it is " + pct(r.get("after")) + "."));
        Flow acts = new Flow(a, 8);
        acts.addView(Kit.textButton(a, "Save all", "Save all these words for cards, each with its sentence", true, v -> {
            v.setEnabled(false);
            Set<String> had = new HashSet<>();
            for (Map<String, Object> s : ws.saved()) had.add(Json.str(s.get("surface"), "").toLowerCase(Locale.ROOT));
            List<Map<String, Object>> todo = new ArrayList<>(xs);
            todo.removeIf(x -> had.contains(Json.str(x.get("word"), "").toLowerCase(Locale.ROOT)));
            Collections.reverse(todo);                                                // the newest saved word stands first
            App.get().bg(() -> {
                for (Map<String, Object> x : todo) {
                    Map<String, Object> it = new LinkedHashMap<>();
                    it.put("word", x.get("word")); it.put("surface", x.get("word")); it.put("sentence", Json.str(x.get("ex"), ""));
                    it.put("source", Json.str(r.get("name"), "")); it.put("t", System.currentTimeMillis());
                    ws.saveWord(it);
                }
                App.get().post(() -> { Ui.toast(a, todo.size() + (todo.size() == 1 ? " word saved" : " words saved") + ": they wait for a card in the Words tab"); a.changed(); });
            });
        }));
        if (!title.equals(PcMore.raw(key(lang)).get("goal"))) acts.addView(Kit.textButton(a, "Make it my goal", "Put your other titles in the order that leads up to it", false, v -> { v.setEnabled(false); set(a, lang, "goal", title, changed); }));
        Ui.add(l, acts, 10);
        List<TextView> means = new ArrayList<>();
        for (Map<String, Object> x : xs) {
            String w = Json.str(x.get("word"), "");
            LinearLayout row = Ui.row(a), t = Ui.col(a);
            t.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 10)));
            t.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
            TextView n = Ui.text(a, w + "  ×" + (int) Json.num(x.get("n"), 0), 17, Ui.TEXT), m = Ui.text(a, "", 14, Ui.TEXT);
            m.setMaxLines(2);
            m.setEllipsize(TextUtils.TruncateAt.END);
            m.setVisibility(View.GONE);
            means.add(m);
            t.addView(n); t.addView(m);
            String ex = Json.str(x.get("ex"), "");
            if (!ex.isEmpty()) t.addView(Ui.text(a, ex, 13, Ui.DIM));
            t.setOnClickListener(v -> WordSheet.show(a, lang, w, null, a::changed));
            row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(Kit.iconButton(a, R.drawable.ic_mn_check, "I know " + w, false, v -> {
                Set<String> one = new LinkedHashSet<>(Collections.singleton(w.toLowerCase(Locale.ROOT)));
                ws.markKnown(one);
                l.removeView(row);
                Snack.show(a, "“" + w + "” marked as known", "Undo", () -> { ws.markUnknown(one); words(a, l, lang, title, r, ws, changed); }, null, null);
            }));
            Ui.add(l, row, 4);
        }
        App.get().bg(() -> {
            for (int i = 0; i < xs.size(); i++) {
                String g = WordList.here(Json.str(xs.get(i).get("word"), ""), lang);
                TextView m = means.get(i);
                if (!g.isEmpty()) App.get().post(() -> { m.setText(g); m.setVisibility(View.VISIBLE); });
            }
        });
    }

    // ---------------------------------------------------------------- Home
    /** The next step to the goal, the best titles, and one that brings words back: three in all, as on the PC's Home. */
    static List<Map<String, Object>> three(Map<String, Object> r) {
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Object> route = Json.obj(r.get("route")), step = null, back = null;
        List<Object> steps = Json.arr(route.get("steps"));
        if (!steps.isEmpty() && Json.num(route.get("start"), 0) < Json.num(route.get("ready"), 100)) {
            step = new LinkedHashMap<>(Json.obj(steps.get(0)));
            step.put("why", "Next step to " + Json.str(route.get("name"), "your goal"));
        }
        for (Object o : Json.arr(r.get("again"))) if (back == null && Json.num(Json.obj(o).get("back"), 0) >= 5) {
            back = new LinkedHashMap<>(Json.obj(o));
            back.put("why", "Brings back " + slipping((int) Json.num(back.get("back"), 0)));
        }
        if (step != null) out.add(step);
        int most = 3 - (back == null ? 0 : 1);
        for (Object o : Json.arr(r.get("rows"))) {
            Map<String, Object> x = new LinkedHashMap<>(Json.obj(o));
            if (out.size() >= most) break;
            if (step != null && step.get("key") != null && step.get("key").equals(x.get("key"))) continue;
            int n = (int) Json.num(x.get("useful"), 0);
            x.put("why", n == 0 ? "At your level" : n + (n == 1 ? " new word" : " new words") + " of your other titles");
            out.add(x);
        }
        if (back != null) out.add(back);
        return out;
    }

    private static void homeCard(MainActivity a, LinearLayout l) {
        String lang = App.get().lang();
        boolean[] had = {PcMore.raw(key(lang)).get("rows") != null};
        String was = Json.write(three(PcMore.raw(key(lang))));
        ask(lang, 3 * 3600000L, () -> { if (!a.isFinishing() && !was.equals(Json.write(three(PcMore.raw(key(lang)))))) a.changedLater(); });
        if (!had[0]) return;
        List<Map<String, Object>> xs = three(PcMore.raw(key(lang)));
        if (xs.isEmpty()) return;
        Kit.add(l, Kit.sectionHead(a, "Next for your words", "All", v -> page(a)), 8);
        for (Map<String, Object> x : xs) {
            Runnable go = open(a, x);
            Kit.add(l, Kit.actionCard(a, name(x), join(Json.str(x.get("why"), ""), where(x), pct(x.get("known")) + " known"), go == null ? null : x.get("path") != null ? "Play" : "Read",
                    v -> { if (go == null) page(a); else go.run(); }), 8);
        }
    }
}
