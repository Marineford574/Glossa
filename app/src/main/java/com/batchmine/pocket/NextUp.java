package com.batchmine.pocket;

import android.app.Dialog;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What to do next, by the words you know:
 *  - What to read next (Home): books here and readers of the PC near 94% known, where a page brings a few new words and still reads well.
 *  - Next to mine (Words): the PC's list of videos and chapters with many sentences of exactly one new word; "Swipe" puts them in the
 *    Mining queue, so they can be turned into cards here.
 */
final class NextUp {
    private NextUp() { }

    // ---------------------------------------------------------------- What to read next
    static final class Pick {
        final String id, title; final int pct; final View.OnClickListener open; final String sub;
        Pick(String id, String title, int pct, String sub, View.OnClickListener open) { this.id = id; this.title = title; this.pct = pct; this.sub = sub; this.open = open; }
        /** 0 = just right (94% known), larger = too easy or too hard; a text you know badly is worse than one you know well. */
        int off() { return pct >= 94 ? pct - 94 : (94 - pct) * 2; }
    }

    static void register() { Extras.homeCard("read_next", 150, NextUp::homeCard); }

    /** The known share of a phone book, worked out in the background once and again after three days (you learn words in between). */
    static int pct(String id) {
        String[] p = App.get().prefs().getString("rnext_" + id, "").split(":");
        try { return p.length == 2 ? Integer.parseInt(p[0]) : -1; } catch (NumberFormatException e) { return -1; }
    }

    private static boolean old(String id) {
        String[] p = App.get().prefs().getString("rnext_" + id, "").split(":");
        try { return p.length != 2 || System.currentTimeMillis() - Long.parseLong(p[1]) > 3 * 86400000L; } catch (NumberFormatException e) { return true; }
    }

    private static boolean counting;

    private static void count(MainActivity a, List<MainActivity.BookInfo> todo) {
        if (counting || todo.isEmpty()) return;
        counting = true;
        App app = App.get();
        app.bg(() -> {
            for (MainActivity.BookInfo b : todo.subList(0, Math.min(8, todo.size()))) {
                int n = -2;                                                    // -2: cannot be counted (tried)
                try {
                    int k = a.rateRows(b, Book.read(b.file)).get(0).wordsPct();
                    if (k >= 0) n = k;
                } catch (IOException | RuntimeException ignored) { }
                app.prefs().edit().putString("rnext_" + b.id, n + ":" + System.currentTimeMillis()).apply();
            }
            app.post(() -> { counting = false; if (!a.isFinishing()) a.changed(); });
        });
    }

    /** The known share of the books of the list (Read → Your books): counted a few at a time, the page is drawn again after each. */
    static void countShown(MainActivity a, List<MainActivity.BookInfo> shown) {
        List<MainActivity.BookInfo> todo = new ArrayList<>();
        for (MainActivity.BookInfo b : shown) if (old(b.id)) todo.add(b);
        count(a, todo);
    }

    static List<Pick> picks(MainActivity a) {
        App app = App.get();
        String lang = app.lang();
        List<Pick> out = new ArrayList<>();
        List<MainActivity.BookInfo> todo = new ArrayList<>();
        Set<String> mine = new HashSet<>();
        for (MainActivity.BookInfo b : a.bookList(lang)) {
            mine.add(b.id);
            if (a.shelfOf(b.id) != 0 || app.prefs().getLong("rt_" + b.id, 0) > 0) continue;          // finished, put away, or begun: that is under Continue
            if (old(b.id)) todo.add(b);
            int p = pct(b.id);
            if (p > 0) out.add(new Pick(b.id, b.title, p, "on this phone", v -> a.openBook(b)));
        }
        if (!lang.equals("hr") || app.dicts.has(lang)) count(a, todo);
        for (Object o : Json.arr(PcMore.raw("readers_" + lang).get("readers"))) {
            Map<String, Object> x = Json.obj(o);
            String key = "pc" + Json.str(x.get("key"), "");
            if (x.get("pct") == null || x.get("key") != null && mine.contains(key)) continue;
            int words = (int) Json.num(x.get("words"), 0);
            String author = Json.str(x.get("author"), "");
            out.add(new Pick(key, Json.str(x.get("title"), "?"), (int) Json.num(x.get("pct"), 0),
                    author + (words > 0 ? (author.isEmpty() ? "" : " · ") + PcMore.reading(words) : ""), v -> PcMore.about(a, x)));
        }
        out.removeIf(p -> p.pct < 80);
        out.sort((p, q) -> Integer.compare(p.off(), q.off()));
        return out;
    }

    private static void homeCard(MainActivity a, LinearLayout l) {
        PcMore.askReaders(a);
        List<Pick> ps = picks(a);
        if (ps.isEmpty()) return;
        Kit.add(l, Kit.sectionHead(a, "What to read next", "More", v -> a.toReaders()), 8);
        for (int i = 0; i < Math.min(3, ps.size()); i++) {
            Pick p = ps.get(i);
            String how = "You know " + p.pct + "% of its words" + (p.sub.isEmpty() ? "" : " · " + p.sub);
            Kit.add(l, Kit.pictureRow(a, a.bookCover(p.id, p.title, 40, 56), p.title, how, null, p.open, null), i + 1 == Math.min(3, ps.size()) ? Kit.GAP : 8);
        }
    }

    // ---------------------------------------------------------------- Next to mine
    static void mine(MainActivity a) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) { Ui.toast(a, "Link the PC first (Settings): it counts the words"); return; }
        String lang = app.lang();
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 16));
        TextView wait = Ui.hint(a, "The PC is counting the words of your videos and books…");
        l.addView(wait);
        Dialog d = Ui.sheet(a, "Next to mine", Ui.scroll(a, l), true);
        app.bg(() -> {
            try {
                Map<String, Object> r = pc.get("/api/next?lang=" + PcLink.enc(lang), 120000);
                app.post(() -> { if (d.isShowing()) draw(a, d, l, r, lang); });
            } catch (IOException e) { app.post(() -> wait.setText(MainActivity.explain(e))); }
        });
    }

    /** Not mined yet and worth it, the best first (the PC's score: near 94% known, many sentences with one new word, what you are watching first). */
    static List<Map<String, Object>> best(List<Object> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : rows) {
            Map<String, Object> x = Json.obj(o);
            if (!Json.bool(x.get("mined"), false) && Json.num(x.get("score"), 0) > 0.05 && Json.num(x.get("i1"), 0) > 0) out.add(x);
        }
        out.sort((p, q) -> Double.compare(Json.num(q.get("score"), 0), Json.num(p.get("score"), 0)));
        return out;
    }

    private static void draw(MainActivity a, Dialog d, LinearLayout l, Map<String, Object> r, String lang) {
        l.removeAllViews();
        List<Map<String, Object>> xs = best(Json.arr(r.get("rows")));
        if (xs.isEmpty()) { l.addView(Ui.hint(a, Json.str(r.get("error"), "Nothing left to mine: add a video or a book on the PC."))); return; }
        l.addView(Ui.hint(a, "Videos and chapters with many sentences that hold one new word, the best first."));
        for (int i = 0; i < Math.min(25, xs.size()); i++) Ui.add(l, row(a, d, xs.get(i), lang), 10);
    }

    private static View row(MainActivity a, Dialog d, Map<String, Object> x, String lang) {
        boolean video = "video".equals(Json.str(x.get("kind"), ""));
        LinearLayout c = Ui.card(a);
        TextView h = Ui.text(a, Json.str(x.get("name"), "?"), 16, Ui.TEXT);
        h.setTypeface(Ui.medium());
        h.setMaxLines(2);
        h.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(h);
        int n = (int) Json.num(x.get("i1"), 0);
        c.addView(Ui.hint(a, (Json.bool(x.get("watching"), false) ? "You are watching this · " : "") + Math.round(Json.num(x.get("coverage"), 0)) + "% known · "
                + n + (n == 1 ? " sentence" : " sentences") + " with one new word"));
        Flow f = new Flow(a, 6);
        List<Object> learn = Json.arr(x.get("learn"));
        for (int i = 0; i < Math.min(6, learn.size()); i++) {
            List<Object> p = Json.arr(learn.get(i));
            if (!p.isEmpty()) f.addView(PcLists.chip(a, Json.str(p.get(0), "") + (p.size() > 1 ? " ×" + (int) Json.num(p.get(1), 0) : ""), Json.str(p.get(0), "")));
        }
        if (f.getChildCount() > 0) Ui.add(c, f, 8);
        String src = Json.str(x.get("src"), ""), file = src.substring(Math.max(src.lastIndexOf('/'), src.lastIndexOf('\\')) + 1);
        if (video) {
            LinearLayout bs = Ui.row(a);
            bs.addView(Ui.small(a, "Swipe its sentences", v -> { v.setEnabled(false); queue(a, d, src, lang, () -> v.setEnabled(true)); }));
            for (PcVideos.Series s : PcVideos.series(lang)) for (PcVideos.Item it : s.eps) if (it.name.equals(file)) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                p.leftMargin = Ui.dp(a, 8);
                if (bs.getChildCount() == 1) bs.addView(Ui.small(a, "Watch", v -> { d.dismiss(); a.playPc(s, it); }), p);
            }
            Ui.add(c, bs, 10);
        } else Ui.add(c, Ui.hint(a, "Tap a word to see it and make its card."), 6);
        return c;
    }

    /** Puts the video's sentences with one new word in the Mining queue of the PC and opens it to swipe. */
    private static void queue(MainActivity a, Dialog d, String path, String lang, Runnable failed) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) { failed.run(); return; }
        Ui.toast(a, "The PC is looking for the sentences…");
        app.bg(() -> {
            try {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("path", path);
                b.put("lang", lang);
                pc.post("/api/automine/add", b, 120000);
                app.post(() -> { if (a.isFinishing()) return; d.dismiss(); SwipeQueue.open(a, a::changed); });
            } catch (IOException e) { app.post(() -> { Ui.toast(a, MainActivity.explain(e)); failed.run(); }); }
        });
    }
}
