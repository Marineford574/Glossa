package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Subs;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The PC's grammar points on the phone (8 Dec 2026): the list comes with each sync (with the pattern that finds a point in a line), so
 * the phone finds them itself, offline: in the word card (the line's grammar), on the Grammar page (Words), and at the end of an episode
 * (Wrap-up). Your status (learning / known) and the points met in episodes watched here go back to the PC's Grammar page.
 */
final class Grammar {
    private Grammar() { }

    static final class Point {
        String id = "", name = "", level = "", explain = "", example = "", st = "";
        int n;
        Pattern re;
        final List<String[]> ex = new ArrayList<>();          // {text, title}
    }

    private static final Map<String, List<Point>> CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static Map<String, Object> inFlightSet, inFlightSeen;

    static void register() {
        Extras.syncPart("grammar", new Extras.SyncPart() {
            @Override public void push(String lang, Map<String, Object> extra) {
                SharedPreferences sp = App.get().prefs();
                Map<String, Object> set = Json.obj(Json.parse(sp.getString("grammar_set_" + lang, "{}")));
                List<Object> seen = Json.arr(Json.parse(sp.getString("grammar_seen_" + lang, "[]")));
                inFlightSet = new LinkedHashMap<>(set);
                inFlightSeen = new LinkedHashMap<>();
                inFlightSeen.put("n", (double) seen.size());
                if (!set.isEmpty()) extra.put("grammar_set", set);
                if (!seen.isEmpty()) extra.put("grammar_seen", seen);
            }

            @Override public void pulled(String lang, Map<String, Object> extra) {
                App app = App.get();
                SharedPreferences sp = app.prefs();
                SharedPreferences.Editor ed = sp.edit();
                // what was sent is the PC's now (changes made meanwhile stay to be sent)
                Map<String, Object> set = Json.obj(Json.parse(sp.getString("grammar_set_" + lang, "{}")));
                if (inFlightSet != null) for (Map.Entry<String, Object> e : inFlightSet.entrySet())
                    if (Json.write(e.getValue()).equals(Json.write(set.get(e.getKey())))) set.remove(e.getKey());
                ed.putString("grammar_set_" + lang, Json.write(set));
                List<Object> seen = Json.arr(Json.parse(sp.getString("grammar_seen_" + lang, "[]")));
                int sent = inFlightSeen == null ? 0 : (int) Json.num(inFlightSeen.get("n"), 0);
                ed.putString("grammar_seen_" + lang, Json.write(new ArrayList<>(seen.subList(Math.min(sent, seen.size()), seen.size()))));
                inFlightSet = null; inFlightSeen = null;
                Map<String, Object> g = Json.obj(extra.get("grammar"));
                if (!Json.arr(g.get("points")).isEmpty()) { ed.putString("grammar_" + lang, Json.write(g)); CACHE.remove(lang); }
                ed.apply();
            }
        });
    }

    static void forgetForTest() { CACHE.clear(); }

    /** RE with \\w for any letter: Java needs a flag for that, and Android, where it is always so, refuses the flag (until 26 Dec 2026 no point was found in a text on a phone). */
    static Pattern words(String re) {
        int f = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        try { return Pattern.compile(re, f | Pattern.UNICODE_CHARACTER_CLASS); }
        catch (IllegalArgumentException e) { return Pattern.compile(re, f); }
    }

    /** The points of a language (as the last sync brought them), with your status here laid over the PC's. */
    static List<Point> points(String lang) {
        List<Point> c = CACHE.get(lang);
        if (c != null) return c;
        List<Point> out = new ArrayList<>();
        Map<String, Object> g = Json.obj(Json.parse(App.get().prefs().getString("grammar_" + lang, "{}")));
        for (Object o : Json.arr(g.get("points"))) {
            Map<String, Object> m = Json.obj(o);
            Point p = new Point();
            p.id = Json.str(m.get("id"), ""); p.name = Json.str(m.get("name"), ""); p.level = Json.str(m.get("level"), "");
            p.explain = Json.str(m.get("explain"), ""); p.example = Json.str(m.get("example"), ""); p.st = Json.str(m.get("st"), "");
            p.n = (int) Json.num(m.get("n"), 0);
            String re = Json.str(m.get("re"), "");
            if (!re.isEmpty()) {
                try { p.re = words(re); }
                catch (RuntimeException ignored) { /* a pattern Java cannot read: the point is listed, never found */ }
            }
            for (Object e : Json.arr(m.get("ex"))) { Map<String, Object> em = Json.obj(e); p.ex.add(new String[]{Json.str(em.get("text"), ""), Json.str(em.get("title"), "")}); }
            out.add(p);
        }
        CACHE.put(lang, out);
        return out;
    }

    static String status(String lang, Point p) {
        Map<String, Object> set = Json.obj(Json.parse(App.get().prefs().getString("grammar_set_" + lang, "{}")));
        Object v = set.get(p.id);
        if (v != null) { List<Object> l = Json.arr(v); return l.isEmpty() ? Json.str(v, "") : Json.str(l.get(0), ""); }
        return p.st;
    }

    static void setStatus(String lang, Point p, String st) {
        SharedPreferences sp = App.get().prefs();
        Map<String, Object> set = Json.obj(Json.parse(sp.getString("grammar_set_" + lang, "{}")));
        List<Object> v = new ArrayList<>();
        v.add(st);
        v.add((double) System.currentTimeMillis());
        set.put(p.id, v);
        sp.edit().putString("grammar_set_" + lang, Json.write(set)).apply();
    }

    /** The points a line probably uses (the patterns are rough on purpose: they make you notice). */
    static List<Point> in(String lang, String text) {
        List<Point> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        String t = text.replaceAll("\\s+", " ");
        for (Point p : points(lang)) if (p.re != null && p.re.matcher(t).find()) out.add(p);
        return out;
    }

    /** An episode was watched to its end here: the points met in its lines go to the PC (counted there once per episode). */
    static void seen(String lang, String video, String title, List<Subs.Cue> cues) {
        if (points(lang).isEmpty() || cues == null || cues.isEmpty()) return;
        Map<String, Object> hits = new LinkedHashMap<>();
        for (Subs.Cue c : cues) {
            for (Point p : in(lang, c.text)) {
                if (hits.containsKey(p.id)) continue;
                Map<String, Object> h = new LinkedHashMap<>();
                h.put("id", p.id);
                h.put("text", c.text.replace('\n', ' '));
                h.put("t", c.start);
                hits.put(p.id, h);
            }
        }
        if (hits.isEmpty()) return;
        SharedPreferences sp = App.get().prefs();
        List<Object> seen = Json.arr(Json.parse(sp.getString("grammar_seen_" + lang, "[]")));
        for (int i = seen.size() - 1; i >= 0; i--) if (video.equals(Json.str(Json.obj(seen.get(i)).get("video"), ""))) seen.remove(i);
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("video", video);
        e.put("title", title);
        e.put("hits", new ArrayList<>(hits.values()));
        seen.add(e);
        while (seen.size() > 40) seen.remove(0);
        sp.edit().putString("grammar_seen_" + lang, Json.write(seen)).apply();
    }

    // ---------------------------------------------------------------- views
    private static final String[] ST_KEYS = {"", "learning", "known"}, ST_NAMES = {"New", "Learning", "Known"};

    /** The grammar of a line as small chips (null when none is found): a tap explains it. */
    static android.view.View chips(Activity a, String lang, String text) {
        List<Point> ps = in(lang, text);
        if (ps.isEmpty()) return null;
        Flow f = new Flow(a, 6);
        TextView lb = Ui.text(a, "Grammar", 12, Ui.DIM);
        lb.setPadding(0, Ui.dp(a, 6), Ui.dp(a, 4), 0);
        f.addView(lb);
        for (Point p : ps) {
            String st = status(lang, p);
            TextView c = Kit.fact(a, p.name + (p.level.isEmpty() ? "" : " · " + p.level), st.equals("learning") ? "new" : "level");
            c.setOnClickListener(v -> detail(a, lang, p, null));
            f.addView(c);
        }
        return f;
    }

    /** A point: what it is, its forms (the ones you have met marked), where you met it, what to watch out for, and a short drill. The table and the
     *  guide come from the PC and are kept, so a point opened once is there without it. */
    static void detail(Activity a, String lang, Point p, Runnable changed) {
        LinearLayout l = Ui.col(a);
        int pad = Ui.dp(a, 18);
        l.setPadding(pad, 0, pad, pad);
        LinearLayout more = Ui.col(a), table = Ui.col(a);
        if (!p.level.isEmpty()) { LinearLayout r = Ui.row(a); r.addView(Kit.fact(a, p.level, "level")); Ui.add(l, r, 8); }
        Ui.add(l, Ui.text(a, Drill.rich(p.explain), 16, Ui.TEXT), 10);
        if (!p.example.isEmpty()) Ui.add(l, Ui.text(a, "e.g. " + p.example, 15, Ui.DIM), 12);
        String kp = "gp_" + lang + "_" + p.id, kg = "gg_" + lang + "_" + p.id, q = "?lang=" + PcLink.enc(lang) + "&id=" + PcLink.enc(p.id);
        Ui.add(l, Ui.primary(a, "Practise: ten questions", v -> Drill.point(a, lang, p.id, p.name, null)), 8);
        Ui.add(l, Kit.textButton(a, "Say it yourself", "Make sentences with this point", false, v -> GramDay.make(a, lang, "say", p.id, p.name)), 16);
        LinearLayout idea = Ui.col(a);
        Ui.add(l, idea, 8);
        Ui.add(l, GramDeep.media(a, lang, p.id, p.name), 12);
        if (App.get().pc() != null || !PcMore.raw("refp_" + lang + "_" + p.id).isEmpty()) Ui.add(l, GramBooks.point(a, lang, p.id), 6);
        l.addView(table);
        l.addView(more);
        Dialog[] d = new Dialog[1];
        Runnable draw = () -> {
            table.removeAllViews();
            more.removeAllViews();
            idea.removeAllViews();
            GramDeep.idea(a, idea, PcMore.raw(kg));
            forms(a, table, PcMore.raw(kp), Json.obj(PcMore.raw(kg).get("guide")));
            guide(a, lang, more, p, PcMore.raw(kp), PcMore.raw(kg));
        };
        draw.run();
        String cur = status(lang, p);
        int at = 0;
        for (int i = 0; i < ST_KEYS.length; i++) if (ST_KEYS[i].equals(cur)) at = i;
        Ui.add(l, Ui.text(a, "Learning: pointed out in the word card and after an episode, and it comes back in the points to review. The PC's Grammar page has the same.", 12, Ui.DIM), 6);
        l.addView(Kit.chips(a, ST_NAMES, at, i -> { setStatus(lang, p, ST_KEYS[i]); Ui.toast(a, p.name + ": " + ST_NAMES[i].toLowerCase()); Ui.dismiss(d[0]); if (changed != null) changed.run(); }));
        d[0] = Ui.sheet(a, p.name, Ui.scroll(a, l), false);
        Guide.on(d[0], "grampoint");
        Runnable fresh = () -> { if (d[0].isShowing()) draw.run(); };
        PcMore.refresh(kp, "/api/grammar/point" + q, 10 * 60000L, fresh);
        PcMore.refresh(kg, "/api/grammar/guide" + q, 6 * 3600000L, fresh);
    }

    private static void forms(Activity a, LinearLayout l, Map<String, Object> pt, Map<String, Object> guide) {
        List<Object> t = Json.arr(pt.get("table")), marks = Json.arr(pt.get("marks")), f = Json.arr(guide.get("forms"));
        boolean same = Json.write(t).equals(Json.write(f));
        if (!t.isEmpty()) {
            Ui.add(l, Drill.table(a, t, marks, -1, -1), 6);
            if (!marks.isEmpty()) Ui.add(l, Ui.text(a, "Green: forms you have met in your videos and books.", 12, Ui.DIM), 6);
        }
        if (!f.isEmpty() && !same) Ui.add(l, Drill.table(a, f, null, -1, -1), 6);
        if (l.getChildCount() > 0) l.addView(new android.view.View(a), new LinearLayout.LayoutParams(1, Ui.dp(a, 10)));
    }

    private static void guide(Activity a, String lang, LinearLayout l, Point p, Map<String, Object> pt, Map<String, Object> all) {
        Map<String, Object> g = Json.obj(all.get("guide"));
        String intro = GramDeep.has(all) ? "" : Json.str(g.get("intro"), "");              // the long explanation says it already
        if (!intro.isEmpty()) Ui.add(l, Ui.text(a, Drill.rich(intro), 15, Ui.TEXT), 14);
        GramDeep.examples(a, lang, l, all);
        List<Object> best = Json.arr(pt.get("best"));
        if (!best.isEmpty() || !p.ex.isEmpty()) {
            head(a, l, "Where you met it" + (p.n > 0 ? " (" + p.n + "×)" : ""));
            if (!best.isEmpty()) for (Object o : best) { Map<String, Object> e = Json.obj(o); met(a, l, Json.str(e.get("text"), ""), Json.str(e.get("title"), "")); }
            else for (String[] e : p.ex) met(a, l, e[0], e[1]);
        }
        points(a, l, "Good to know", Json.arr(g.get("notes")));
        points(a, l, "Typical mistakes", Json.arr(g.get("mistakes")));
        String c = Json.str(g.get("contrast"), "");
        if (!c.isEmpty()) { head(a, l, "Not to be mixed up with"); Ui.add(l, Ui.text(a, Drill.rich(c), 15, Ui.TEXT), 6); }
        GramDeep.beside(a, lang, l, all);
        if (l.getChildCount() > 0) l.addView(new android.view.View(a), new LinearLayout.LayoutParams(1, Ui.dp(a, 12)));
    }

    static void head(Activity a, LinearLayout l, String s) {
        TextView t = Ui.text(a, s, 14, Ui.ACCENT);
        t.setTypeface(Ui.medium());
        t.setPadding(0, Ui.dp(a, 10), 0, 0);
        Ui.add(l, t, 6);
    }

    private static void met(Activity a, LinearLayout l, String text, String title) {
        if (text.isEmpty()) return;
        l.addView(Ui.text(a, text, 16, Ui.TEXT));
        Ui.add(l, Ui.text(a, title, 12, Ui.DIM), 8);
    }

    static void points(Activity a, LinearLayout l, String name, List<Object> xs) {
        if (xs.isEmpty()) return;
        head(a, l, name);
        for (Object x : xs) {
            LinearLayout r = Ui.row(a);
            r.addView(Ui.text(a, "•", 15, Ui.DIM), new LinearLayout.LayoutParams(Ui.dp(a, 16), LinearLayout.LayoutParams.WRAP_CONTENT));
            r.addView(Ui.text(a, Drill.rich(Json.str(x, "")), 15, Ui.TEXT), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            Ui.add(l, r, 6);
        }
    }

    private static int filter;                     // 0 all, 1 learning, 2 known, 3 new

    /** Words → Grammar: every point of the language, by level, with your status. */
    static void page(Activity a) {
        String lang = App.get().lang();
        List<Point> ps = points(lang);
        if (ps.isEmpty()) {
            Ui.alert(a, "Grammar", App.get().pc() == null ? "The grammar points come from Glossa on the PC: link it (Settings → The PC) and sync." :
                    "No grammar points for " + Kit.langName(lang) + " yet. Sync with the PC (German, Italian and French have lists; Japanese points are added as you meet them on the PC).");
            return;
        }
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 14));
        Dialog[] d = new Dialog[1];
        Runnable[] draw = new Runnable[1];
        LinearLayout list = Ui.col(a);
        draw[0] = () -> {
            list.removeAllViews();
            String lastLv = null;
            for (Point p : ps) {
                String st = status(lang, p);
                if (filter == 1 && !st.equals("learning") || filter == 2 && !st.equals("known") || filter == 3 && !st.isEmpty()) continue;
                if (!p.level.equals(lastLv)) { lastLv = p.level; Ui.add(list, Ui.text(a, p.level.isEmpty() ? "Other" : p.level, 13, Ui.DIM), 4); }
                String sub = (st.isEmpty() ? "" : (st.equals("learning") ? "◐ learning" : "✓ known") + " · ") + (p.n > 0 ? "met " + p.n + "× · " : "") + p.explain;
                LinearLayout it = Ui.item(a, p.name, sub.length() > 140 ? sub.substring(0, 137) + "…" : sub, v -> detail(a, lang, p, draw[0]));
                Ui.add(list, Guide.spot(it, "point"), 6);
            }
            if (list.getChildCount() == 0) list.addView(Ui.hint(a, "None here."));
        };
        List<android.view.View> ts = new ArrayList<>();
        int due = GramPack.due(lang).size();
        GramPack.ask(lang, GramPack.FRESH, null);
        TextView[] five = new TextView[1];
        LinearLayout day = Ui.item(a, "Five minutes", GramDay.says(lang), v -> GramDay.daily(a, lang, () -> { if (five[0] != null) five[0].setText(GramDay.says(lang)); }));
        five[0] = (TextView) day.getChildAt(1);
        Ui.add(l, day, 8);
        if (lang.equals("la") && a instanceof MainActivity) {
            int ch = LatinPath.at();
            Ui.add(l, Ui.item(a, "Latin by chapter", (ch == 0 ? "" : "You are at chapter " + com.batchmine.pocket.core.LatinForms.roman(ch) + ". ") + "Familia Romana from the start: each chapter's grammar and endings", v -> LatinPath.open((MainActivity) a)), 8);
        }
        ts.add(Kit.tool(a, R.drawable.ic_mn_mic, "Say it yourself", "an English sentence that needs one of your weak points", null, v -> GramDay.make(a, lang, "say", "", "")));
        ts.add(Kit.tool(a, R.drawable.ic_mn_edit, "Rewrite", "another tense, the passive, indirect speech", null, v -> GramDay.make(a, lang, "rewrite", "", "")));
        ts.add(Kit.tool(a, R.drawable.ic_q_school, "Review", "the points you are learning that are due", due > 0 ? String.valueOf(due) : null, v -> Drill.mixed(a, lang, "reviews", null)));
        ts.add(Kit.tool(a, R.drawable.ic_rd_listen, "By ear", "hear a line, type the missing word", null, v -> Drill.mixed(a, lang, "listen", null)));
        ts.add(Kit.tool(a, R.drawable.ic_q_text, "Word order", "put the words of a line in order", null, v -> Drill.mixed(a, lang, "order", null)));
        ts.add(Kit.tool(a, R.drawable.ic_q_list, "Verb patterns", "which preposition or case each verb takes", null, v -> GramDay.verbs(a, lang)));
        ts.add(Kit.tool(a, R.drawable.ic_q_states, "Easy to mix up", "pairs, how to decide, questions", null, v -> GramDay.pairs(a, lang)));
        ts.add(Kit.tool(a, R.drawable.ic_mn_check, "Placement check", "find out which grammar you know already", null, v -> GramDay.placement(a, lang)));
        ts.add(Kit.tool(a, R.drawable.ic_q_chart, "What gives you trouble", "which points you miss most", null, v -> GramDay.trouble(a, lang)));
        if (App.get().pc() != null || !Json.arr(PcMore.raw("refbooks_" + lang).get("books")).isEmpty()) ts.add(Kit.tool(a, R.drawable.ic_nav_book, "Your grammar books", "the pages of the PDFs on your PC", null, v -> GramBooks.books(a, lang)));
        Ui.add(l, Kit.tools(a, 3, ts), 14);
        l.addView(Kit.chips(a, new String[]{"All", "Learning", "Known", "New"}, filter, i -> { filter = i; Ui.dismiss(d[0]); page(a); }));
        l.addView(new android.view.View(a), new LinearLayout.LayoutParams(1, Ui.dp(a, 12)));
        l.addView(list);
        draw[0].run();
        d[0] = Ui.sheet(a, "Grammar · " + com.batchmine.pocket.core.Lang.name(lang), Ui.scroll(a, l), true);
    }
}
