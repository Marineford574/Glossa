package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The rest of the PC's grammar practice on the phone (25 Dec 2026): five minutes a day, sentences you make yourself, what each verb takes, the pairs that
 * are easy to mix up, the placement check and what gives you trouble. All but the last two work with the PC off, from the days taken along (GramPack).
 */
final class GramDay {
    private GramDay() { }

    private static final long LATELY = 10 * 60000L;
    private static final String NONE = "This comes from Glossa on the PC. With the PC on (and its newest Glossa), open this page once: then the phone has it for five days.";

    /** Gets what is new from the PC first, when it can be reached; THEN also runs when it cannot. */
    private static void fresh(Activity a, String lang, String title, Runnable then) {
        if (App.get().pc() == null) { then.run(); return; }
        Dialog wait = Ui.sheet(a, title, Drill.wait(a), false);
        GramPack.ask(lang, LATELY, () -> { if (!wait.isShowing()) return; Ui.dismiss(wait); then.run(); });
    }

    // ---------------------------------------------------------------- five minutes a day
    static String says(String lang) {
        if (!GramPack.has(lang)) return "The reviews, one new point, a pair that is easy to mix up, two verbs, a sentence";
        if (GramPack.doneToday(lang)) return "✓ Done today";
        int due = GramPack.due(lang).size();
        return (due > 0 ? Math.min(due, 6) + " to review, " : "") + "a new point, two verbs, a sentence";
    }

    static void daily(Activity a, String lang, Runnable closed) {
        String title = "Five minutes";
        fresh(a, lang, title, () -> {
            if (!GramPack.has(lang)) { Ui.alert(a, title, NONE); return; }
            if (GramPack.doneToday(lang)) { Ui.alert(a, title, "Done for today. “Say it yourself” and “Rewrite” have more."); if (closed != null) closed.run(); return; }
            List<Object> items = today(lang);
            if (items.isEmpty()) { Ui.alert(a, title, "What the phone took along is used up. Turn on the PC once, and it has five more days."); return; }
            Drill.run(a, lang, title, items, !GramPack.today(lang).isEmpty(), closed);
        });
    }

    private static List<Object> today(String lang) {
        Map<String, Object> d = GramPack.today(lang), nw = Json.obj(d.get("new")), pair = Json.obj(d.get("pair"));
        List<Object> out = new ArrayList<>(GramPack.reviews(lang, 6, false));
        String id = Json.str(Json.obj(nw.get("point")).get("id"), "");
        boolean marked = false;
        for (Grammar.Point p : Grammar.points(lang)) marked |= p.id.equals(id) && !Grammar.status(lang, p).isEmpty();
        if (!id.isEmpty() && !marked) { Map<String, Object> it = new LinkedHashMap<>(nw); it.put("kind", "new"); out.add(it); }
        List<Object> two = GramPack.pair(pair);
        if (!two.isEmpty()) { out.add(how(pair)); out.addAll(two); }
        if (!d.isEmpty()) { out.addAll(GramPack.verbs(lang, 2)); out.addAll(GramPack.unmade(lang, Json.arr(d.get("make")))); }
        return out;
    }

    private static Map<String, Object> how(Map<String, Object> pair) {
        Map<String, Object> it = new LinkedHashMap<>();
        it.put("kind", "how"); it.put("name", names(pair) + "?"); it.put("how", pair.get("how"));
        return it;
    }

    private static String names(Map<String, Object> p) { return Json.str(p.get("na"), "") + " or " + Json.str(p.get("nb"), ""); }

    // ---------------------------------------------------------------- sentences you make yourself
    /** WHAT: say, rewrite. ID: of one point ("": your weak points). */
    static void make(Activity a, String lang, String what, String id, String name) {
        String title = (what.equals("say") ? "Say it yourself" : "Rewrite the sentence") + (name.isEmpty() ? "" : ": " + name);
        PcLink pc = App.get().pc();
        List<Object> kept = GramPack.make(lang, what, id, 6);
        if (pc == null) { sentences(a, lang, title, kept, id.isEmpty() ? NONE : "The phone has no sentences for this point. With the PC on, there are more."); return; }
        Dialog wait = Ui.sheet(a, title, Drill.wait(a), false);
        App.get().bg(() -> {
            List<Object> got = kept;
            String err = "Nothing for this right now. Try again in a moment.";
            GramPack.send(pc, lang);
            try {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("lang", lang); b.put("what", what); b.put("n", 6.0);
                if (!id.isEmpty()) b.put("id", id);
                List<Object> x = Json.arr(pc.post("/api/grammar/make", b, 90000).get("items"));
                if (!x.isEmpty()) got = x;
            } catch (PcLink.Missing e) { err = "The PC needs the newest Glossa for this."; }
            catch (IOException e) { err = MainActivity.explain(e); }
            List<Object> items = got;
            String why = err;
            App.get().post(() -> { if (!wait.isShowing()) return; Ui.dismiss(wait); sentences(a, lang, title, items, why); });
        });
    }

    private static void sentences(Activity a, String lang, String title, List<Object> items, String none) {
        if (items.isEmpty()) Ui.alert(a, title, none);
        else Drill.run(a, lang, title, items, false, null);
    }

    // ---------------------------------------------------------------- verb patterns
    private static int verbs;                              // 0 all, 1 yours, 2 practised

    static void verbs(Activity a, String lang) {
        String title = "Verb patterns";
        if (!GramPack.has(lang)) fresh(a, lang, title, () -> { if (GramPack.has(lang)) list(a, lang, title); else Ui.alert(a, title, NONE); });
        else list(a, lang, title);
    }

    private static void list(Activity a, String lang, String title) {
        List<Object> all = Json.arr(GramPack.pack(lang).get("verbs"));
        if (all.isEmpty()) { Ui.alert(a, title, "There is no list of verbs for this language."); return; }
        LinearLayout l = Ui.col(a), rows = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        Ui.add(l, Ui.hint(a, "Which preposition or case each verb takes. The ones you miss come back sooner."), 10);
        Ui.add(l, Ui.primary(a, "Practise: eight verbs", v -> train(a, lang)), 14);
        Runnable draw = () -> {
            rows.removeAllViews();
            for (Object o : all) {
                Map<String, Object> v = Json.obj(o);
                boolean mine = Json.bool(v.get("mine"), false), did = Json.num(v.get("n"), 0) > 0;
                if (verbs == 1 && !mine || verbs == 2 && !did) continue;
                Ui.add(rows, Ui.item(a, Json.str(v.get("v"), "") + "  ·  " + Json.str(v.get("pat"), ""), Json.str(v.get("en"), "") + (Json.str(v.get("ex"), "").isEmpty() ? "" : "\n" + Json.str(v.get("ex"), "")), null), 6);
            }
            if (rows.getChildCount() == 0) rows.addView(Ui.hint(a, verbs == 1 ? "None of your cards has one of these verbs yet." : "None yet."));
        };
        l.addView(Kit.chips(a, new String[]{"All", "On my cards", "Practised"}, verbs, i -> { verbs = i; draw.run(); }));
        l.addView(new View(a), new LinearLayout.LayoutParams(1, Ui.dp(a, 12)));
        l.addView(rows);
        draw.run();
        Ui.sheet(a, title, Ui.scroll(a, l), true);
    }

    private static void train(Activity a, String lang) {
        List<Object> items = GramPack.verbs(lang, 8);
        if (items.isEmpty()) Ui.alert(a, "Verb patterns", "No verb is due now.");
        else Drill.run(a, lang, "What the verb takes", items, false, null);
    }

    // ---------------------------------------------------------------- easy to mix up
    static void pairs(Activity a, String lang) {
        String title = "Easy to mix up";
        Runnable show = () -> {
            List<Object> all = Json.arr(GramPack.pack(lang).get("pairs"));
            if (all.isEmpty()) { Ui.alert(a, title, GramPack.has(lang) ? "There are no such pairs for this language." : NONE); return; }
            LinearLayout l = Ui.col(a);
            l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
            for (Object o : all) {
                Map<String, Object> p = Json.obj(o);
                String how = Json.str(p.get("how"), "");
                Ui.add(l, Ui.item(a, names(p), how.length() > 110 ? how.substring(0, 107) + "…" : how, v -> pair(a, lang, p)), 6);
            }
            Ui.sheet(a, title, Ui.scroll(a, l), true);
        };
        if (GramPack.has(lang)) show.run(); else fresh(a, lang, title, show);
    }

    private static void pair(Activity a, String lang, Map<String, Object> p) {
        List<Object> items = GramPack.pair(p);
        if (items.isEmpty()) { Ui.alert(a, names(p) + "?", Json.str(p.get("how"), "")); return; }
        Collections.shuffle(items);
        items.add(0, how(p));
        Drill.run(a, lang, "Easy to mix up", items, false, null);
    }

    // ---------------------------------------------------------------- the placement check
    /** At most 15 questions; the PC picks the next one by how the last ones went, so it has to be on. */
    static void placement(Activity a, String lang) {
        if (App.get().pc() == null) { Ui.alert(a, "Placement check", "The PC picks the questions. Link it first (Settings → The PC)."); return; }
        new Place(a, lang);
    }

    private static final class Place {
        final Activity a;
        final String lang;
        final LinearLayout box;
        final Dialog d;
        final List<Object> answers = new ArrayList<>();
        final double seed = Math.floor(Math.random() * 1000000);

        Place(Activity a, String lang) {
            this.a = a; this.lang = lang;
            box = Ui.col(a);
            box.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 16));
            d = Ui.sheet(a, "Placement check", Ui.scroll(a, box), true);
            say("At most 15 questions find out which grammar you know already. Points you know are set to Known, the ones just above to Learning. You see the list first, and it can be undone.");
            box.addView(Ui.primary(a, "Start", v -> next()));
        }

        void say(String s) { box.removeAllViews(); Ui.add(box, Ui.text(a, s, 16, Ui.TEXT), 16); }

        void ask(String path, Map<String, Object> b, java.util.function.Consumer<Map<String, Object>> then) {
            PcLink pc = App.get().pc();
            b.put("lang", lang);
            if (pc == null) return;
            App.get().bg(() -> {
                Map<String, Object> got = null;
                String err = "";
                try { got = pc.post(path, b, 60000); }
                catch (PcLink.Missing e) { err = "The PC needs a newer Glossa for this."; }
                catch (IOException e) { err = MainActivity.explain(e); }
                Map<String, Object> r = got;
                String why = err;
                App.get().post(() -> {
                    if (!d.isShowing()) return;
                    if (r != null) { then.accept(r); return; }
                    say(why);
                    box.addView(Ui.primary(a, "Try again", v -> ask(path, b, then)));
                });
            });
        }

        void next() {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("answers", new ArrayList<>(answers)); b.put("seed", seed);
            ask("/api/grammar/placement", b, r -> { if (r.get("ask") != null) question(Json.obj(r.get("ask")), (int) Json.num(r.get("asked"), 0), (int) Json.num(r.get("of"), 15)); else result(r); });
        }

        void question(Map<String, Object> q, int asked, int of) {
            box.removeAllViews();
            Ui.add(box, Ui.text(a, "Question " + (asked + 1) + ", " + of + " at most", 13, Ui.DIM), 16);
            TextView t = Ui.text(a, Json.str(q.get("q"), ""), 22, Ui.TEXT);
            t.setTypeface(Ui.medium());
            Ui.add(box, t, 18);
            boolean[] over = {false};
            for (Object o : Json.arr(q.get("options"))) {
                TextView b = Ui.text(a, Json.str(o, ""), 17, Ui.TEXT);
                b.setTypeface(Ui.medium());
                b.setGravity(Gravity.CENTER_VERTICAL);
                b.setMinHeight(Ui.dp(a, 54));
                b.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 18), Ui.dp(a, 8));
                b.setBackground(Ui.press(Ui.CARD, 0, Ui.dp(a, 14)));
                b.setOnClickListener(v -> { if (!over[0]) { over[0] = true; b.setBackground(Ui.round(Ui.tonal(), Ui.dp(a, 14))); answer(q, Json.arr(q.get("want")).contains(o)); } });
                Ui.add(box, b, 8);
            }
            box.addView(Kit.textButton(a, "I don't know", "I don't know", false, v -> { if (!over[0]) { over[0] = true; answer(q, false); } }));
        }

        void answer(Map<String, Object> q, boolean ok) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", q.get("id")); x.put("q", q.get("q")); x.put("band", q.get("band")); x.put("ok", ok);
            answers.add(x);
            next();
        }

        void result(Map<String, Object> r) {
            List<Object> known = Json.arr(r.get("known")), learning = Json.arr(r.get("learning"));
            String lv = Json.str(r.get("level"), "");
            say(lv.isEmpty() ? "You are at the beginning." : "You know the grammar up to about " + lv + ".");
            Ui.add(box, Ui.text(a, (int) Json.num(r.get("right"), 0) + " of " + (int) Json.num(r.get("asked"), 0) + " right.", 14, Ui.DIM), 14);
            block("Would be set to Known (" + known.size() + ")", known);
            block("Would be set to Learning (" + learning.size() + ")", learning);
            if (known.isEmpty() && learning.isEmpty()) { Ui.add(box, Ui.text(a, "There is nothing to set: you have marked these points yourself.", 15, Ui.TEXT), 14); box.addView(Ui.primary(a, "Close", v -> d.dismiss())); return; }
            Ui.add(box, Ui.primary(a, "Set them", v -> {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("band", r.get("done")); b.put("answers", new ArrayList<>(answers));
                ask("/api/grammar/placement/apply", b, x -> {
                    say((int) Json.num(x.get("n"), 0) + " points are set. They show here after the next sync.");
                    Ui.add(box, Ui.primary(a, "Done", w -> d.dismiss()), 8);
                    box.addView(Kit.textButton(a, "Undo", "Undo", false, w -> { Map<String, Object> u = new LinkedHashMap<>(); u.put("undo", true); ask("/api/grammar/placement/apply", u, y -> { say("Undone: the points are as they were."); box.addView(Ui.primary(a, "Close", z -> d.dismiss())); }); }));
                });
            }), 8);
            box.addView(Kit.textButton(a, "Leave them as they are", "Leave the points as they are", false, v -> d.dismiss()));
        }

        void block(String head, List<Object> ps) {
            if (ps.isEmpty()) return;
            TextView t = Ui.text(a, head, 14, Ui.ACCENT);
            t.setTypeface(Ui.medium());
            Ui.add(box, t, 4);
            StringBuilder s = new StringBuilder();
            for (Object o : ps.subList(0, Math.min(12, ps.size()))) s.append(s.length() > 0 ? " · " : "").append(Json.str(Json.obj(o).get("name"), ""));
            if (ps.size() > 12) s.append(" · and ").append(ps.size() - 12).append(" more");
            Ui.add(box, Ui.text(a, s, 14, Ui.TEXT), 14);
        }
    }

    // ---------------------------------------------------------------- what gives you trouble
    static void trouble(Activity a, String lang) {
        String key = "trouble_" + lang, title = "What gives you trouble";
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 16));
        Dialog[] d = new Dialog[1];
        boolean[] asked = {App.get().pc() == null};
        Runnable draw = () -> {
            l.removeAllViews();
            Map<String, Object> r = PcMore.raw(key);
            List<Object> kinds = Json.arr(r.get("kinds")), points = Json.arr(r.get("points")), often = Json.arr(r.get("verbs"));
            if (Boolean.FALSE.equals(r.get("supported"))) { l.addView(Ui.text(a, "This works for German, Italian, Latin and Greek: the languages with a grammar deck.", 16, Ui.TEXT)); return; }
            if (kinds.isEmpty() && points.isEmpty()) {
                l.addView(Ui.text(a, App.get().pc() == null ? "The PC works this out from your answers in Anki. Link it first (Settings → The PC)." : !asked[0] ? "Asking the PC…"
                        : "Nothing to say yet. The PC works it out from your answers in Anki (on the PC, Anki has to be open) and from your exercises.", 16, Ui.TEXT));
                return;
            }
            int n = (int) Json.num(r.get("n"), 0);
            boolean hard = false;
            for (Object o : points) hard |= Json.bool(Json.obj(o).get("hard"), false);
            Ui.add(l, Ui.text(a, "From " + n + (n == 1 ? " answer" : " answers") + " in Anki and your exercises. " + (n < 20 ? "It gets clearer with about 20 answers or more." : hard ? "" : "Nothing stands out: you miss everything about equally often."), 14, Ui.DIM), 12);
            if (hard) Ui.add(l, Ui.primary(a, "Practise what is hard", v -> hard(a, lang, points)), 16);
            for (Object o : kinds) bar(a, l, Json.obj(o), null);
            if (!points.isEmpty()) Ui.add(l, Kit.sectionHead(a, "Points", null, null), 4);
            for (Object o : points.subList(0, Math.min(15, points.size()))) {
                Map<String, Object> p = Json.obj(o);
                View.OnClickListener open = null;
                for (Grammar.Point g : Grammar.points(lang)) if (g.id.equals(p.get("id"))) open = v -> Grammar.detail(a, lang, g, null);
                bar(a, l, p, open);
            }
            if (!often.isEmpty()) {
                StringBuilder s = new StringBuilder("Missed again and again: ");
                for (int i = 0; i < often.size(); i++) { Map<String, Object> v = Json.obj(often.get(i)); s.append(i > 0 ? ", " : "").append(Json.str(v.get("text"), "")).append(" (").append((int) Json.num(v.get("miss"), 0)).append(" of ").append((int) Json.num(v.get("n"), 0)).append(")"); }
                Ui.add(l, Ui.text(a, s, 14, Ui.TEXT), 8);
            }
        };
        draw.run();
        d[0] = Ui.sheet(a, title, Ui.scroll(a, l), true);
        PcMore.refresh(key, "/api/grammar/trouble?lang=" + PcLink.enc(lang), 5 * 60000L, () -> { asked[0] = true; if (d[0].isShowing()) draw.run(); });
    }

    /** A name, how much of it is missed as a bar, and the numbers. */
    private static void bar(Activity a, LinearLayout l, Map<String, Object> k, View.OnClickListener open) {
        boolean hard = Json.bool(k.get("hard"), false);
        double p = Math.max(0, Math.min(1, Json.num(k.get("p"), 0)));
        int n = (int) Json.num(k.get("n"), 0);
        LinearLayout r = Ui.col(a), top = Ui.row(a), line = Ui.row(a);
        r.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
        TextView t = Ui.text(a, Json.str(k.get("name"), ""), 15, Ui.TEXT);
        t.setTypeface(hard ? Ui.bold() : Typeface.DEFAULT);
        top.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView s = Ui.text(a, n < 4 ? "too few yet" : Math.round(100 * p) + "% missed", 13, hard ? Ui.TEXT : Ui.DIM);
        s.setPadding(Ui.dp(a, 10), 0, 0, 0);
        top.addView(s);
        Ui.add(r, top, 6);
        View full = new View(a), rest = new View(a);
        full.setBackground(Ui.round(hard ? 0xFFE5A50A : Ui.DIM, Ui.dp(a, 3)));
        rest.setBackground(Ui.round(Ui.mix(Ui.BG, Ui.TEXT, 0.10f), Ui.dp(a, 3)));
        line.addView(full, new LinearLayout.LayoutParams(0, Ui.dp(a, 6), (float) Math.max(0.01, p)));
        line.addView(rest, new LinearLayout.LayoutParams(0, Ui.dp(a, 6), (float) Math.max(0.01, 1 - p)));
        r.addView(line);
        r.setContentDescription(t.getText() + ", " + s.getText() + ", " + (int) Json.num(k.get("miss"), 0) + " of " + n);
        if (open != null) r.setOnClickListener(open);
        l.addView(r);
    }

    private static void hard(Activity a, String lang, List<Object> points) {
        String title = "Practise what is hard";
        List<Object> here = new ArrayList<>();
        for (Object o : points) if (Json.bool(Json.obj(o).get("hard"), false)) here.addAll(GramPack.exercises(lang, Json.str(Json.obj(o).get("id"), ""), ""));
        List<Object> kept = here.size() > 12 ? new ArrayList<>(here.subList(0, 12)) : here;
        PcLink pc = App.get().pc();
        if (pc == null) { sentences(a, lang, title, kept, "The PC makes these exercises. Link it first (Settings → The PC)."); return; }
        Dialog wait = Ui.sheet(a, title, Drill.wait(a), false);
        App.get().bg(() -> {
            List<Object> got = kept;
            String err = "There are no exercises for these points yet: their cards in Anki do the work.";
            try {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("lang", lang); b.put("n", 12.0);
                List<Object> x = Json.arr(pc.post("/api/grammar/trouble/train", b, 60000).get("items"));
                if (!x.isEmpty()) got = x;
            } catch (IOException e) { err = MainActivity.explain(e); }
            List<Object> items = got;
            String why = err;
            App.get().post(() -> { if (!wait.isShowing()) return; Ui.dismiss(wait); sentences(a, lang, title, items, why); });
        });
    }
}
