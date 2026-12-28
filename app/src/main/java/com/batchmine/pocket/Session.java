package com.batchmine.pocket;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Plan;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * "I have 5, 15 or 30 minutes" (24 Dec 2026): one tap on Home makes a short session of what waits (core/Plan): lines to review, AnkiDroid, the Mining
 * queue, a few grammar questions, some pages, a scene. Home shows the step you are at; a step with a clock (reading, watching) says when its time is up
 * and never stops you. A session not finished is gone after three hours.
 */
final class Session {
    private Session() { }

    private static final int[] LENGTHS = {5, 15, 30};
    private static final long GONE = 3 * 3600000L;

    private static final class Step { String kind; int min; long from; boolean done; }

    // ---------------------------------------------------------------- kept, so it goes on after the app was closed
    private static List<Step> load() {
        Map<String, Object> m = Json.obj(Json.parse(App.get().prefs().getString("session", "{}")));
        List<Step> out = new ArrayList<>();
        if (System.currentTimeMillis() - Json.num(m.get("t"), 0) > GONE || !App.get().lang().equals(m.get("lang"))) return out;
        for (Object o : Json.arr(m.get("steps"))) {
            Map<String, Object> x = Json.obj(o);
            Step s = new Step();
            s.kind = Json.str(x.get("kind"), ""); s.min = (int) Json.num(x.get("min"), 1); s.from = (long) Json.num(x.get("from"), 0); s.done = Json.bool(x.get("done"), false);
            out.add(s);
        }
        return out;
    }

    private static void save(List<Step> steps) {
        List<Object> l = new ArrayList<>();
        for (Step s : steps) { Map<String, Object> x = new LinkedHashMap<>(); x.put("kind", s.kind); x.put("min", (double) s.min); x.put("from", (double) s.from); x.put("done", s.done); l.add(x); }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("t", (double) System.currentTimeMillis()); m.put("lang", App.get().lang()); m.put("steps", l);
        App.get().prefs().edit().putString("session", steps.isEmpty() ? "{}" : Json.write(m)).commit();
    }

    // ---------------------------------------------------------------- Home
    static void add(MainActivity a, LinearLayout page) {
        GramPack.ask(App.get().lang(), GramPack.FRESH, null);                      // a few days of grammar, for when the PC is off
        LinearLayout slot = Ui.col(a);
        slot.setClipChildren(false); slot.setClipToPadding(false);
        page.addView(slot);
        draw(a, slot);
    }

    private static void draw(MainActivity a, LinearLayout slot) {
        slot.removeAllViews();
        List<Step> steps = load();
        if (steps.isEmpty()) { ask(a, slot); return; }
        int at = 0;
        while (at < steps.size() && steps.get(at).done) at++;
        for (; at < steps.size() && steps.get(at).from > 0 && clock(steps.get(at).kind) && System.currentTimeMillis() - steps.get(at).from >= steps.get(at).min * 60000L - 20000; at++) steps.get(at).done = true;       // its time is up
        LinearLayout card = Kit.card(a, null);
        int all = 0;
        for (Step s : steps) all += s.min;
        boolean end = at >= steps.size();
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(a, end ? "Session done" : "Your " + all + " minutes", 18, Ui.TEXT);
        t.setTypeface(Ui.medium());
        head.addView(Ui.weight(t, 1));
        head.addView(Ui.text(a, end ? "" : "step " + (at + 1) + " of " + steps.size(), 13, Ui.DIM));
        card.addView(head);
        LinearLayout bar = Ui.row(a);                                              // one piece for each step, as long as its time
        for (int i = 0; i < steps.size(); i++) {
            View p = new View(a);
            p.setBackground(Ui.round(i < at ? Ui.ACCENT : i == at ? Ui.mix(Ui.CARD, Ui.ACCENT, 0.5f) : Ui.mix(Ui.CARD, Ui.TEXT, 0.14f), Ui.dp(a, 3)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 6), steps.get(i).min);
            if (i > 0) lp.leftMargin = Ui.dp(a, 4);
            bar.addView(p, lp);
        }
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = bp.bottomMargin = Ui.dp(a, 12);
        card.addView(bar, bp);
        if (end) {
            StringBuilder s = new StringBuilder();
            for (Step x : steps) s.append(s.length() == 0 ? "" : ", ").append(name(x.kind).toLowerCase());
            Ui.add(card, Ui.text(a, "Behind you: " + s + ".", 14, Ui.DIM), 12);
            card.addView(Ui.button(a, "Close", v -> { save(new ArrayList<>()); a.changed(); }));
            Kit.add(slot, card);
            return;
        }
        Step now = steps.get(at);
        TextView n = Ui.text(a, name(now.kind), 17, Ui.TEXT);
        n.setTypeface(Ui.medium());
        card.addView(n);
        int gone = now.from > 0 ? (int) ((System.currentTimeMillis() - now.from) / 60000) : 0;
        String what = what(a, now.kind);
        Ui.add(card, Ui.text(a, (what.isEmpty() ? "" : what + " · ") + (now.from > 0 && clock(now.kind) ? Math.max(1, now.min - gone) + " min left" : now.min + " min"), 14, Ui.DIM), 12);
        LinearLayout bs = Ui.row(a);
        int k = at;
        TextView go = Kit.textButton(a, now.from > 0 ? "Go on" : "Start", "Start: " + name(now.kind), true, v -> go(a, steps, k)),
                skip = Kit.textButton(a, now.from > 0 ? "Next step" : "Skip", now.from > 0 ? "Go to the next step" : "Skip this step", false, v -> { steps.get(k).done = true; save(steps); a.changed(); });
        for (TextView b : new TextView[]{skip, go}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (b == go) lp.leftMargin = Ui.dp(a, 8);
            b.setMinHeight(Ui.dp(a, 46));
            bs.addView(b, lp);
        }
        card.addView(bs);
        Kit.add(slot, card);
    }

    private static void ask(MainActivity a, LinearLayout slot) {
        if (Plan.of(30, have(a)).isEmpty()) return;                                    // nothing here yet to make one of
        LinearLayout card = Kit.card(a, null);
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        boolean big = Kit.bigText(a);
        TextView t = Ui.text(a, "I have", 16, Ui.TEXT);
        t.setTypeface(Ui.medium());
        if (big) card.addView(t); else r.addView(Ui.weight(t, 1));
        for (int m : LENGTHS) {
            TextView b = Kit.textButton(a, m + " min", "Make a session of " + m + " minutes", false, v -> { make(a, m); a.changed(); });
            b.setPadding(Ui.dp(a, big ? 4 : 14), 0, Ui.dp(a, big ? 4 : 14), 0);
            b.setMinHeight(Ui.dp(a, 44));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(big ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, big ? 1f : 0f);
            lp.leftMargin = Ui.dp(a, 8);
            r.addView(b, lp);
        }
        card.addView(r);
        Kit.add(slot, card);
    }

    // ---------------------------------------------------------------- what there is
    private static Map<String, Double> have(MainActivity a) {
        String lang = App.get().lang();
        Map<String, Double> h = new LinkedHashMap<>();
        int lines = Review.due(lang).size();
        int[] w = Today.waits();
        if (lines > 0) h.put("review", (double) Review.minutes(lines));
        if (w[1] > 0) h.put("anki", (double) w[1]);
        if (w[0] > 0) h.put("queue", Math.max(1, w[0] / 12.0));
        if (App.get().pc() != null || GramPack.has(lang)) for (Grammar.Point p : Grammar.points(lang)) if (Grammar.status(lang, p).equals("learning")) { h.put("grammar", 4.0); break; }
        if (last(a, true) != null) h.put("read", 999.0);
        if (last(a, false) != null) h.put("watch", 999.0);
        return h;
    }

    static void make(MainActivity a, int minutes) {
        List<Step> steps = new ArrayList<>();
        for (Map.Entry<String, Integer> e : Plan.of(minutes, have(a)).entrySet()) { Step s = new Step(); s.kind = e.getKey(); s.min = e.getValue(); steps.add(s); }
        save(steps);
    }

    private static final class Open { String title; long touched; Runnable go; }

    /** The book, or the episode, touched last in this language that is not finished; null when there is none. */
    private static Open last(MainActivity a, boolean book) {
        android.content.SharedPreferences sp = App.get().prefs();
        Open best = null;
        if (book) {
            for (MainActivity.BookInfo b : MainActivity.bookList(App.get().lang())) {
                long t = sp.getLong("rt_" + b.id, 0);
                if (t < 100000000000L) t *= 1000;
                if (t > (best == null ? 0 : best.touched) && a.shelfOf(b.id) == 0) best = open(b.title, t, () -> a.openBook(b));
            }
            return best;
        }
        for (File f : MainActivity.videosIn(App.get().lang())) {
            String n = f.getName();
            long t = sp.getLong("vpost_" + n, 0);
            if (t > (best == null ? 0 : best.touched) && sp.getFloat("vpos_" + n, 0) > 5 && !sp.getBoolean("vdone_" + n, false)) best = open(MainActivity.titleOf(f), t, () -> a.openVideo(f));
        }
        if (App.get().pc() != null) for (PcVideos.Series s : a.pcSeries()) {                 // one that is only on the PC
            PcVideos.Item i = s.next();
            if (!i.done && i.pos > 5 && i.here == null && i.touched > (best == null ? 0 : best.touched)) best = open(s.name + " · " + i.label(), i.touched, () -> a.playPc(s, i));
        }
        return best;
    }

    private static Open open(String title, long touched, Runnable go) { Open o = new Open(); o.title = title; o.touched = touched; o.go = go; return o; }

    private static boolean clock(String kind) { return kind.equals("read") || kind.equals("watch"); }

    private static String name(String kind) {
        switch (kind) {
            case "review": return "Review";
            case "anki": return "AnkiDroid";
            case "queue": return "Mining queue";
            case "grammar": return "Grammar";
            case "read": return "Read";
            default: return "Watch";
        }
    }

    private static String what(MainActivity a, String kind) {
        if (clock(kind)) { Open o = last(a, kind.equals("read")); return o == null ? "" : o.title; }
        return kind.equals("review") ? "lines you marked and words you saved" : kind.equals("queue") ? "swipe right to keep, left to drop" : kind.equals("grammar") ? "the points you are learning" : "";
    }

    // ---------------------------------------------------------------- a step
    private static void go(MainActivity a, List<Step> steps, int at) {
        Step s = steps.get(at);
        if (s.from == 0) s.from = System.currentTimeMillis();
        save(steps);
        Runnable done = () -> { s.done = true; save(steps); a.changed(); };
        switch (s.kind) {
            case "review": Review.open(a, s.min, done); return;
            case "queue": SwipeQueue.open(a, () -> { Today.askAgain(); done.run(); }); return;
            case "grammar": Drill.mixed(a, App.get().lang(), "reviews", done); return;
            case "anki": s.done = true; save(steps); Today.askAgain(); AnkiReview.open(a); return;       // (coming back, the next step is there)
            case "read": case "watch": break;
            default: done.run(); return;
        }
        Open l = last(a, s.kind.equals("read"));
        if (l == null) { done.run(); return; }
        long left = s.from + s.min * 60000L - System.currentTimeMillis(), from = s.from;
        String next = at + 1 < steps.size() ? "Next on Home: " + name(steps.get(at + 1).kind) : "That was the last step";
        App.get().later(() -> {                                                      // said, not forced: a chapter may be read to its end
            for (Step x : load()) if (x.from == from && !x.done) Ui.toast(App.get(), s.min + (s.min == 1 ? " minute is" : " minutes are") + " up. " + next);
        }, Math.max(1000, left));
        l.go.run();
    }
}
