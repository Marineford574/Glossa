package com.batchmine.pocket;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The long explanation of a grammar point (25 Dec 2026), written on the PC ("deep" and "pairs" of /api/grammar/guide): the idea, how to get it more
 * easily, many examples by use with the form in colour, how it differs from Croatian and English. And the point in your own videos, podcasts and
 * books (/api/pocket/grammar/find): watch the lines one after the other, hear them before you see them, or read them.
 */
final class GramDeep {
    private static final int FIRST = 3;                      // examples of a use that show at once; the rest after a tap

    static boolean has(Map<String, Object> guide) { return !Json.arr(Json.obj(guide.get("deep")).get("why")).isEmpty(); }

    /** The idea and how to get it more easily: above everything else on the page of a point. */
    static void idea(Activity a, LinearLayout l, Map<String, Object> guide) {
        Map<String, Object> d = Json.obj(guide.get("deep"));
        for (Object o : Json.arr(d.get("why"))) Ui.add(l, Ui.text(a, Drill.rich(Json.str(o, "")), 16, Ui.TEXT), 10);
        Grammar.points(a, l, "How to get it more easily", Json.arr(d.get("tips")));
    }

    /** The examples by use. A tap on one says it. */
    static void examples(Activity a, String lang, LinearLayout l, Map<String, Object> guide) {
        List<Object> gs = Json.arr(Json.obj(guide.get("deep")).get("groups"));
        if (gs.isEmpty()) return;
        Grammar.head(a, l, "Examples (tap one to hear it)");
        for (Object o : gs) {
            Map<String, Object> g = Json.obj(o);
            TextView t = Ui.text(a, Json.str(g.get("title"), ""), 14, Ui.DIM);
            t.setTypeface(Ui.medium());
            t.setPadding(0, Ui.dp(a, 6), 0, 0);
            Ui.add(l, t, 4);
            List<Object> ex = Json.arr(g.get("ex"));
            LinearLayout rest = Ui.col(a);
            rest.setVisibility(View.GONE);
            for (int i = 0; i < ex.size(); i++) line(a, lang, i < FIRST || ex.size() == FIRST + 1 ? l : rest, Json.obj(ex.get(i)));
            if (rest.getChildCount() == 0) continue;
            TextView more = Kit.textButton(a, rest.getChildCount() + " more", "More examples", false, null);
            more.setOnClickListener(v -> { more.setVisibility(View.GONE); rest.setVisibility(View.VISIBLE); });
            LinearLayout r = Ui.row(a);
            r.addView(more);
            Ui.add(l, r, 6);
            l.addView(rest);
        }
    }

    private static void line(Activity a, String lang, LinearLayout l, Map<String, Object> e) {
        String text = Json.str(e.get("text"), "");
        LinearLayout c = Ui.col(a);
        c.setPadding(Ui.dp(a, 12), Ui.dp(a, 9), Ui.dp(a, 12), Ui.dp(a, 9));
        c.setBackground(Ui.press(Ui.CARD, 0, Ui.dp(a, 12)));
        c.addView(Ui.text(a, marked(text, Json.arr(e.get("m"))), 17, Ui.TEXT));
        String en = Json.str(e.get("en"), "");
        if (!en.isEmpty()) c.addView(Ui.text(a, en, 14, Ui.DIM));
        c.setOnClickListener(v -> SentenceAudio.play(a, lang, text));
        Ui.add(l, c, 6);
    }

    /** TEXT with the parts MARKS ([[from, to]]) in colour. */
    static SpannableString marked(String text, List<Object> marks) {
        SpannableString s = new SpannableString(text);
        for (int[] m : ranges(marks, text.length())) {
            s.setSpan(new StyleSpan(Typeface.BOLD), m[0], m[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new ForegroundColorSpan(Ui.ACCENT), m[0], m[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    static List<int[]> ranges(List<Object> marks, int len) {
        List<int[]> out = new ArrayList<>();
        for (Object o : marks) {
            List<Object> m = Json.arr(o);
            if (m.size() < 2) continue;
            int from = (int) Json.num(m.get(0), 0), to = Math.min(len, (int) Json.num(m.get(1), 0));
            if (from >= 0 && from < to) out.add(new int[]{from, to});
        }
        return out;
    }

    /** What your other languages do, and the points that are easy to take for this one, with how to decide. */
    static void beside(Activity a, String lang, LinearLayout l, Map<String, Object> guide) {
        Grammar.points(a, l, "Next to Croatian and English", Json.arr(Json.obj(guide.get("deep")).get("compare")));
        for (Object o : Json.arr(guide.get("pairs"))) {
            Map<String, Object> p = Json.obj(o);
            String how = Json.str(p.get("how"), "");
            List<Object> ex = Json.arr(p.get("ex"));
            if (how.isEmpty() && ex.isEmpty()) continue;
            Grammar.head(a, l, "This one or “" + Json.str(p.get("name"), "") + "”?");
            if (!how.isEmpty()) Ui.add(l, Ui.text(a, Drill.rich(how), 15, Ui.TEXT), 6);
            if (ex.isEmpty()) continue;
            Ui.add(l, Ui.text(a, "Examples of the other one:", 13, Ui.DIM), 4);
            for (int i = 0; i < Math.min(FIRST, ex.size()); i++) line(a, lang, l, Json.obj(ex.get(i)));
        }
    }

    // ---------------------------------------------------------------- in your own videos, podcasts and books
    static View media(Activity a, String lang, String id, String name) {
        List<View> ts = new ArrayList<>();
        ts.add(Kit.tool(a, R.drawable.ic_nav_film, "In my videos", "watch the lines with it, one after the other", null, v -> videos(a, lang, id, name, false)));
        ts.add(Kit.tool(a, R.drawable.ic_rd_listen, "Listen first", "hear a line, then see it", null, v -> videos(a, lang, id, name, true)));
        ts.add(Kit.tool(a, R.drawable.ic_nav_book, "In my books", "sentences of your books that have it", null, v -> books(a, lang, id, name)));
        return Kit.tools(a, 3, ts);
    }

    private static String path(String lang, String id, String kind) { return "/api/pocket/grammar/find?lang=" + PcLink.enc(lang) + "&id=" + PcLink.enc(id) + "&kind=" + kind; }

    private static String key(String lang, String id, String kind) { return "gf_" + lang + "_" + id + "_" + kind; }

    /** The lines the PC found; without the PC those it found last time, as far as their videos are on the phone. */
    private static void videos(Activity a, String lang, String id, String name, boolean ear) {
        String key = key(lang, id, "video");
        PcLink pc = App.get().pc();
        Clips.ask(a, lang, name, ear, () -> {
            String why = "";
            Map<String, Object> r = PcMore.raw(key);
            if (pc != null) try {
                Map<String, Object> got = pc.get(path(lang, id, "video"), 90000);
                r = got;
                App.get().post(() -> PcMore.keep(key, got));
            } catch (IOException e) { why = MainActivity.explain(e); }
            List<Clips.Clip> all = Clips.pc(Json.arr(r.get("results")));
            if (pc == null || !why.isEmpty()) all.removeIf(c -> c.file == null);
            if (all.isEmpty() && why.isEmpty()) why = pc == null ? "The PC looks for the lines: link it first (Settings → The PC)." : none(r, "videos and podcasts");
            return new Clips.Found(all, why);
        });
    }

    private static String none(Map<String, Object> r, String where) {
        String why = Json.str(r.get("none"), "");
        return !why.isEmpty() ? why : "No line of your " + where + " with it was found yet.";
    }

    private static void books(Activity a, String lang, String id, String name) {
        String key = key(lang, id, "book");
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), Ui.dp(a, 16));
        android.app.Dialog[] d = new android.app.Dialog[1];
        Runnable draw = () -> {
            l.removeAllViews();
            List<Object> rows = Json.arr(PcMore.raw(key).get("results"));
            if (rows.isEmpty()) {
                TextView t = Ui.hint(a, App.get().pc() == null ? "The PC looks for the sentences: link it first (Settings → The PC)."
                        : PcMore.empty(key, "Looking through your books…", none(PcMore.raw(key), "books")));
                t.setGravity(Gravity.CENTER);
                l.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return;
            }
            Ui.add(l, Ui.text(a, "Tap a sentence to look up its words, hold it to hear it.", 13, Ui.DIM), 8);
            for (Object o : rows) {
                Map<String, Object> r = Json.obj(o);
                String text = Json.str(r.get("text"), "").replace('\n', ' '), where = Json.str(r.get("where"), "");
                LinearLayout c = Ui.col(a);
                c.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
                c.setBackground(Ui.press(Ui.CARD, 0, Ui.dp(a, 12)));
                c.addView(Ui.text(a, marked(text, Json.arr(r.get("m"))), 17, Ui.TEXT));
                c.addView(Ui.text(a, Json.str(r.get("name"), "") + (where.isEmpty() ? "" : " · " + where), 12, Ui.DIM));
                c.setOnClickListener(v -> lookUp(a, lang, text, Json.arr(r.get("m")), Json.str(r.get("name"), "")));
                c.setOnLongClickListener(v -> { SentenceAudio.play(a, lang, text); return true; });
                Ui.add(l, c, 8);
            }
        };
        draw.run();
        d[0] = Ui.sheet(a, name, Ui.scroll(a, l), true);
        Guide.on(d[0], "grambooklines");
        PcMore.refresh(key, path(lang, id, "book"), 10 * 60000L, () -> { if (d[0].isShowing()) draw.run(); });
    }

    /** The word card on the sentence, first for the marked word. */
    private static void lookUp(Activity a, String lang, String text, List<Object> marks, String title) {
        List<int[]> m = ranges(marks, text.length());
        int at = m.isEmpty() ? 0 : m.get(0)[0];
        for (int[] w : com.batchmine.pocket.core.Subs.words(text)) if (w[1] > at) {
            Cards.Request r = new Cards.Request();
            r.lang = lang; r.kind = "text"; r.sentence = text; r.title = title;
            WordSheet.show(a, lang, text.substring(w[0], w[1]), r, null);
            return;
        }
    }

    private GramDeep() { }
}
