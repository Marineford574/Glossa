package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Grade;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Short grammar drills (24 Dec 2026). The PC makes the questions from lines you have heard or read (/api/grammar/train); here they are asked one at a
 * time and marked on the phone (core/Grade). The last set of each point is kept, so it can be done again with the PC off. The answers of the reviews go
 * to the PC's schedule, at once or when it can be reached again.
 */
final class Drill {
    private static final Map<String, String> ASK = new LinkedHashMap<>();
    static {
        ASK.put("choose", "Which form fits?"); ASK.put("type", "Type what is missing"); ASK.put("listen", "Listen, then type what is missing"); ASK.put("order", "Put the words in order");
        ASK.put("cell", "Which form belongs in the empty cell?"); ASK.put("which", "Which grammar is this?"); ASK.put("check", "Which one is right?");
    }

    private final Activity a;
    private final String lang, title;
    private final boolean reviews;
    private final List<Map<String, Object>> todo = new ArrayList<>();
    private final Runnable closed;
    private int at, first, right, turn;
    private final List<Boolean> again = new ArrayList<>();
    private Dialog d;
    private LinearLayout stage, foot;
    private TextView count;
    private MediaPlayer mp;
    private boolean hinted, over;

    private Drill(Activity a, String lang, String title, boolean reviews, List<Object> items, Runnable closed) {
        this.a = a; this.lang = lang; this.title = title; this.reviews = reviews; this.closed = closed;
        for (Object o : items) { Map<String, Object> it = Json.obj(o); if (ASK.containsKey(Json.str(it.get("kind"), ""))) { todo.add(it); again.add(false); } }
        first = todo.size();
    }

    // ---------------------------------------------------------------- getting the questions
    /** Ten questions on one point. */
    static void point(Activity a, String lang, String id, String name, Runnable closed) { ask(a, lang, name, "point", id, 10, closed); }

    /** WHAT: reviews (the points that are due), listen, order. */
    static void mixed(Activity a, String lang, String what, Runnable closed) {
        ask(a, lang, what.equals("reviews") ? "Points to review" : what.equals("listen") ? "Listen for the grammar" : "Word order", what, "", 10, closed);
    }

    private static void ask(Activity a, String lang, String title, String what, String id, int n, Runnable closed) {
        App app = App.get();
        PcLink pc = app.pc();
        boolean reviewing = what.equals("reviews");
        String key = "drill_" + lang + "_" + (id.isEmpty() ? what : id);
        List<Object> kept = what.equals("reviews") ? new ArrayList<>() : Json.arr(PcMore.raw(key).get("items"));
        if (pc == null) {
            if (kept.isEmpty()) Ui.alert(a, title, "The PC makes the questions from your own lines. Link it first (Settings → The PC).");
            else new Drill(a, lang, title, false, quiet(kept), closed).show();
            return;
        }
        Dialog wait = Ui.sheet(a, title, wait(a), false);
        app.bg(() -> {
            send(pc, lang);
            Map<String, Object> got = null;
            String err = "";
            try {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("lang", lang); b.put("what", what); b.put("n", (double) n);
                if (!id.isEmpty()) b.put("id", id);
                got = pc.post("/api/grammar/train", b, 60000);
            } catch (PcLink.Missing e) { err = "The PC needs a newer Glossa for the drills."; }
            catch (IOException e) { err = MainActivity.explain(e); }
            Map<String, Object> r = got;
            String why = err;
            app.post(() -> {
                if (!wait.isShowing()) return;                                     // closed meanwhile: it was called off
                Ui.dismiss(wait);
                List<Object> items = r == null ? quiet(kept) : Json.arr(r.get("items"));
                if (items.isEmpty()) {
                    Ui.alert(a, title, r == null ? why : !what.equals("reviews") ? "Nothing to practise with yet. Watch or read a little more, and the PC finds lines for it."
                            : Json.num(r.get("enrolled"), 0) > 0 ? "No point is due now." : "Set points to Learning: they come back here on a schedule.");
                    if (r != null && reviewing && closed != null) closed.run();             // (a step of a session: nothing to do is done)
                    return;
                }
                if (r != null && !what.equals("reviews")) PcMore.keep(key, r);
                new Drill(a, lang, title, what.equals("reviews"), items, closed).show();
            });
        });
    }

    private static View wait(Activity a) {
        LinearLayout l = Ui.col(a);
        l.setGravity(Gravity.CENTER);
        l.setPadding(Ui.dp(a, 24), Ui.dp(a, 30), Ui.dp(a, 24), Ui.dp(a, 40));
        l.addView(new android.widget.ProgressBar(a), new LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40)));
        TextView t = Ui.text(a, "The PC picks lines you know…", 14, Ui.DIM);
        t.setPadding(0, Ui.dp(a, 14), 0, 0);
        l.addView(t);
        return l;
    }

    /** Without the questions that need the PC's sound. */
    private static List<Object> quiet(List<Object> items) {
        List<Object> out = new ArrayList<>();
        for (Object o : items) if (!"listen".equals(Json.obj(o).get("kind"))) out.add(o);
        Collections.shuffle(out);
        return out;
    }

    // ---------------------------------------------------------------- one question after the other
    private void show() {
        LinearLayout l = Ui.col(a);
        int p = Ui.dp(a, 16);
        l.setPadding(p, 0, p, p);
        count = Ui.text(a, "", 13, Ui.DIM);
        l.addView(count);
        stage = Ui.col(a);
        stage.setPadding(0, Ui.dp(a, 18), 0, Ui.dp(a, 12));
        l.addView(Ui.scroll(a, stage), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        foot = Ui.col(a);
        l.addView(foot);
        d = Ui.sheet(a, title, l, true);
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.setOnDismissListener(x -> { turn++; hush(); PcLink pc = App.get().pc(); if (pc != null) App.get().bg(() -> send(pc, lang)); if (closed != null) closed.run(); });
        draw();
    }

    private static List<String> strings(Object o) { List<String> out = new ArrayList<>(); for (Object x : Json.arr(o)) out.add(Json.str(x, "")); return out; }

    private void draw() {
        turn++;
        hush();
        stage.removeAllViews();
        foot.removeAllViews();
        hinted = over = false;
        if (at >= todo.size()) { end(); return; }
        Map<String, Object> it = todo.get(at);
        String kind = Json.str(it.get("kind"), ""), text = Json.str(it.get("text"), "");
        count.setText(again.get(at) ? "Once more" : (at + 1) + " of " + first);
        Ui.add(stage, Ui.text(a, ASK.get(kind), 14, Ui.DIM), 14);
        List<String> want = strings(it.get("want"));
        switch (kind) {
            case "check": Ui.add(stage, line(Json.str(it.get("q"), "")), 18); options(it, want); break;
            case "which": {
                SpannableStringBuilder s = new SpannableStringBuilder(text);
                bold(s, (int) Json.num(it.get("a"), 0), (int) Json.num(it.get("b"), 0));
                Ui.add(stage, line(s), 18);
                options(it, want);
                break;
            }
            case "choose": Ui.add(stage, line(gapped(it, "____")), 18); options(it, want); break;
            case "order": order(it, want); break;
            case "cell": cell(it, want); break;
            default:
                if (kind.equals("listen")) {
                    TextView b = Kit.textButton(a, "Hear it", "Hear the line", true, v -> hear(it));
                    LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    bp.bottomMargin = Ui.dp(a, 14);
                    stage.addView(b, bp);
                    hear(it);
                }
                Ui.add(stage, line(gapped(it, "____")), 18);
                type(it, want);
        }
    }

    private TextView line(CharSequence s) {
        TextView t = Ui.text(a, s, 22, Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setLineSpacing(0, 1.2f);
        return t;
    }

    private static void bold(SpannableStringBuilder s, int from, int to) {
        if (from < 0 || to > s.length() || from >= to) return;
        s.setSpan(new ForegroundColorSpan(Ui.ACCENT), from, to, 0);
        s.setSpan(new StyleSpan(Typeface.BOLD), from, to, 0);
    }

    /** The line with FILL in place of its gaps; FILL null: the line as it is, the gaps marked. */
    private static CharSequence gapped(Map<String, Object> it, String fill) {
        String text = Json.str(it.get("text"), "");
        SpannableStringBuilder s = new SpannableStringBuilder();
        int from = 0;
        for (Object o : Json.arr(it.get("gaps"))) {
            List<Object> g = Json.arr(o);
            if (g.size() < 2) continue;
            int x = (int) Json.num(g.get(0), 0), y = (int) Json.num(g.get(1), 0);
            if (x < from || y > text.length() || x >= y) continue;
            s.append(text, from, x);
            int b = s.length();
            s.append(fill == null ? text.substring(x, y) : fill);
            bold(s, b, s.length());
            from = y;
        }
        return s.append(text.substring(from));
    }

    private void options(Map<String, Object> it, List<String> want) {
        LinearLayout col = Ui.col(a);
        List<TextView> all = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        for (Object o : Json.arr(it.get("options"))) {
            Map<String, Object> m = Json.obj(o);
            String id = m.isEmpty() ? Json.str(o, "") : Json.str(m.get("id"), ""), name = m.isEmpty() ? id : Json.str(m.get("name"), id);
            TextView b = Ui.text(a, name, 17, Ui.TEXT);
            b.setTypeface(Ui.medium());
            b.setGravity(Gravity.CENTER_VERTICAL);
            b.setMinHeight(Ui.dp(a, 54));
            b.setPadding(Ui.dp(a, 18), Ui.dp(a, 8), Ui.dp(a, 18), Ui.dp(a, 8));
            b.setBackground(Ui.press(Ui.CARD, 0, Ui.dp(a, 14)));
            all.add(b);
            ids.add(id);
            b.setOnClickListener(v -> {
                if (over) return;
                boolean ok = want.contains(id);
                for (int i = 0; i < all.size(); i++) if (want.contains(ids.get(i))) all.get(i).setBackground(Ui.round(Ui.mix(Ui.CARD, 0xFF3FB950, 0.35f), Ui.dp(a, 14)));
                if (!ok) b.setBackground(Ui.round(Ui.mix(Ui.CARD, 0xFFE5534B, 0.35f), Ui.dp(a, 14)));
                Grade.Mark m1 = new Grade.Mark();
                m1.ok = ok;
                answered(it, m1, name, true);
            });
            Ui.add(col, b, 8);
        }
        stage.addView(col);
    }

    private void type(Map<String, Object> it, List<String> want) {
        List<EditText> in = new ArrayList<>();
        for (int i = 0; i < want.size(); i++) {
            EditText e = Ui.input(a, "", want.size() > 1 ? "Gap " + (i + 1) : "Your answer");
            field(e, i == want.size() - 1);
            in.add(e);
            Ui.add(stage, e, 8);
        }
        checks(it, want, in);
    }

    private void field(EditText e, boolean last) {
        e.setSingleLine(true);
        e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(last ? android.view.inputmethod.EditorInfo.IME_ACTION_DONE : android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
        if (android.os.Build.VERSION.SDK_INT >= 24) e.setImeHintLocales(new android.os.LocaleList(new java.util.Locale(lang)));       // (the keyboard of the language, where the phone has one)
    }

    private void checks(Map<String, Object> it, List<String> want, List<EditText> in) {
        TextView hint = Ui.text(a, "", 14, Ui.DIM);
        Runnable check = () -> {
            List<String> got = new ArrayList<>();
            for (EditText e : in) got.add(e.getText().toString());
            if (String.join("", got).trim().isEmpty()) { Ui.toast(a, "Type an answer, or tap “I don't know”"); return; }
            Grade.Mark m = Grade.of(Json.str(it.get("kind"), ""), got, want);
            for (Object alt : Json.arr(it.get("alts"))) if (!m.ok && Grade.of("cell", got, Collections.singletonList(Json.str(alt, ""))).ok) { m = new Grade.Mark(); m.ok = true; m.note = "The cell has: " + want.get(0); }
            answered(it, m, String.join(" … ", got), false);
        };
        in.get(in.size() - 1).setOnEditorActionListener((v, id, ev) -> { check.run(); return true; });
        stage.addView(hint);
        LinearLayout row = Ui.row(a);
        TextView h = Kit.textButton(a, "Hint", "Hint", false, v -> {
            hinted = true;
            StringBuilder s = new StringBuilder(Json.str(it.get("hint"), ""));
            for (String w : want) if (!w.isEmpty()) s.append(s.length() > 0 ? " · " : "").append("begins with ").append(w.substring(0, w.offsetByCodePoints(0, 1))).append("…");
            hint.setText(s);
        });
        TextView no = Kit.textButton(a, "I don't know", "I don't know", false, v -> answered(it, new Grade.Mark(), "", false));
        row.addView(h, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        np.leftMargin = Ui.dp(a, 8);
        row.addView(no, np);
        Ui.add(foot, row, 8);
        foot.addView(Ui.primary(a, "Check", v -> check.run()));
    }

    private void cell(Map<String, Object> it, List<String> want) {
        List<Object> at = Json.arr(it.get("cell"));
        int r = at.isEmpty() ? -1 : (int) Json.num(at.get(0), -1), c = at.size() < 2 ? -1 : (int) Json.num(at.get(1), -1);
        Ui.add(stage, table(a, Json.arr(it.get("table")), null, r, c), 14);
        type(it, want);
    }

    private void order(Map<String, Object> it, List<String> want) {
        List<String> words = strings(it.get("words"));
        List<Integer> row = new ArrayList<>();
        Flow put = new Flow(a, 8), pool = new Flow(a, 8);
        LinearLayout box = Ui.col(a);
        box.setMinimumHeight(Ui.dp(a, 92));
        box.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        box.setBackground(Ui.round(Ui.CARD, Ui.dp(a, 14)));
        box.addView(put);
        Ui.add(stage, box, 16);
        stage.addView(pool);
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            put.removeAllViews();
            pool.removeAllViews();
            for (int i : row) put.addView(word(words.get(i), v -> { row.remove(Integer.valueOf(i)); draw[0].run(); }));
            for (int k = 0; k < words.size(); k++) { final int i = k; if (!row.contains(i)) pool.addView(word(words.get(i), v -> { row.add(i); draw[0].run(); })); }
            if (row.isEmpty()) put.addView(Ui.text(a, "Tap the words in order", 14, Ui.DIM));
        };
        draw[0].run();
        String join = lang.equals("ja") || lang.equals("zh") ? "" : " ";
        TextView no = Kit.textButton(a, "Show it", "Show the sentence", false, v -> answered(it, new Grade.Mark(), "", false));
        Ui.add(foot, no, 8);
        foot.addView(Ui.primary(a, "Check", v -> {
            if (row.size() < words.size()) { Ui.toast(a, "Use every word"); return; }
            List<String> s = new ArrayList<>();
            for (int i : row) s.add(words.get(i));
            String mine = String.join(join, s);
            answered(it, Grade.of("order", Collections.singletonList(mine), want), mine, false);
        }));
    }

    private TextView word(String w, View.OnClickListener l) {
        TextView t = Ui.text(a, w, 17, Ui.onTonal());
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Ui.dp(a, 44));
        t.setPadding(Ui.dp(a, 14), Ui.dp(a, 6), Ui.dp(a, 14), Ui.dp(a, 6));
        t.setBackground(Ui.press(Ui.tonal(), 0, Ui.dp(a, 12)));
        t.setOnClickListener(v -> { if (!over) l.onClick(v); });
        return t;
    }

    // ---------------------------------------------------------------- the answer
    private void answered(Map<String, Object> it, Grade.Mark m, String mine, boolean picked) {
        if (over) return;
        over = true;
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(stage.getWindowToken(), 0);
        boolean second = again.get(at);
        List<String> want = strings(it.get("want"));
        String kind = Json.str(it.get("kind"), "");
        LinearLayout box = Ui.col(a);
        box.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
        box.setBackground(Ui.round(Ui.mix(Ui.CARD, m.ok ? 0xFF3FB950 : 0xFFE5534B, 0.14f), Ui.dp(a, 16)));
        TextView say = Ui.text(a, m.ok ? "Right" : kind.equals("order") ? "The line goes like this" : "Not quite", 17, m.ok ? Ui.good() : Ui.TEXT);
        say.setTypeface(Ui.bold());
        box.addView(say);
        if (!m.ok && !picked) {
            if (!mine.isEmpty()) box.addView(Ui.text(a, "You: " + mine, 14, Ui.DIM));
            TextView w = Ui.text(a, String.join(" … ", want), 18, Ui.TEXT);
            w.setTypeface(Ui.medium());
            box.addView(w);
        }
        if (!m.note.isEmpty()) box.addView(Ui.text(a, m.note, 14, Ui.DIM));
        if (Json.arr(it.get("gaps")).size() > 0) { TextView t = Ui.text(a, gapped(it, null), 17, Ui.TEXT); t.setPadding(0, Ui.dp(a, 8), 0, 0); box.addView(t); }
        String why = Json.str(it.get("why"), "");
        if (!why.isEmpty()) { TextView t = Ui.text(a, rich(why), 15, Ui.TEXT); t.setPadding(0, Ui.dp(a, 8), 0, 0); box.addView(t); }
        Map<String, Object> pt = Json.obj(it.get("point"));
        String name = Json.str(pt.get("name"), "");
        if (!name.isEmpty()) {
            TextView t = Ui.text(a, name, 14, Ui.ACCENT);
            t.setTypeface(Ui.medium());
            t.setPadding(0, Ui.dp(a, 10), 0, 0);
            box.addView(t);
            String ex = Json.str(pt.get("explain"), "");
            if (!m.ok && !ex.isEmpty()) box.addView(Ui.text(a, rich(ex), 14, Ui.DIM));
        }
        String from = Json.str(Json.obj(it.get("line")).get("title"), "");
        if (!from.isEmpty()) { TextView t = Ui.text(a, from, 12, Ui.DIM); t.setPadding(0, Ui.dp(a, 6), 0, 0); box.addView(t); }
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Ui.dp(a, 14);
        stage.addView(box, bp);
        stage.post(() -> { if (stage.getParent() instanceof android.widget.ScrollView) ((android.widget.ScrollView) stage.getParent()).smoothScrollTo(0, stage.getHeight()); });
        foot.removeAllViews();
        int[] grade = {m.ok ? hinted ? 2 : 3 : 1};
        if (!m.ok && !second && !mine.isEmpty() && !picked)                                 // the machine is strict: you may know better
            Ui.add(foot, Kit.textButton(a, m.maybe ? "Mine is right too" : "I was right", "Count it as right", false, v -> { grade[0] = 3; next(it, 3, second); }), 8);
        foot.addView(Ui.primary(a, "Next", v -> next(it, grade[0], second)));
    }

    private void next(Map<String, Object> it, int grade, boolean second) {
        if (!second) {
            if (grade > 1) right++; else { todo.add(it); again.add(true); }
            if (reviews) review(it, grade);
        }
        at++;
        draw();
    }

    private void end() {
        count.setText("");
        stage.setGravity(Gravity.CENTER);
        TextView t = Ui.text(a, right + " of " + first, 40, Ui.ACCENT);
        t.setTypeface(Ui.bold());
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dp(a, 60), 0, 0);
        stage.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView h = Ui.text(a, "right the first time." + (reviews ? " Each point comes back on its own day: sooner after a mistake, later when you were right." : ""), 16, Ui.TEXT);
        h.setGravity(Gravity.CENTER);
        stage.addView(h, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        foot.addView(Ui.primary(a, "Done", v -> d.dismiss()));
    }

    // ---------------------------------------------------------------- the reviews' answers: kept until the PC has them
    private void review(Map<String, Object> it, int grade) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("lang", lang); o.put("id", Json.str(Json.obj(it.get("point")).get("id"), "")); o.put("grade", (double) grade); o.put("key", Json.str(it.get("key"), ""));
        synchronized (Drill.class) {
            List<Object> out = new ArrayList<>(Json.arr(Json.parse(App.get().prefs().getString("grammar_rev_" + lang, "[]"))));
            out.add(o);
            App.get().prefs().edit().putString("grammar_rev_" + lang, Json.write(out)).apply();
        }
    }

    /** What was answered goes to the PC (not on the screen's thread). */
    static synchronized void send(PcLink pc, String lang) {
        List<Object> out = new ArrayList<>(Json.arr(Json.parse(App.get().prefs().getString("grammar_rev_" + lang, "[]"))));
        int n = 0;
        try { for (Object o : out) { pc.post("/api/grammar/review", Json.obj(o), 20000); n++; } }
        catch (IOException e) { android.util.Log.w("Glossa", "grammar reviews wait for the PC", e); }
        if (n > 0) App.get().prefs().edit().putString("grammar_rev_" + lang, Json.write(new ArrayList<>(out.subList(n, out.size())))).apply();
    }

    // ---------------------------------------------------------------- the sound of a line
    private void hear(Map<String, Object> it) {
        PcLink pc = App.get().pc();
        Map<String, Object> l = Json.obj(it.get("line"));
        String path = Json.str(l.get("path"), "");
        if (pc == null || path.isEmpty()) return;
        int my = turn;
        App.get().bg(() -> {
            File f = new File(a.getCacheDir(), "drill_" + my + ".ogg");
            try {
                if (!f.isFile()) pc.download("/api/grammar/audio?path=" + PcLink.enc(path) + "&at=" + Json.num(l.get("t"), 0) + (l.get("e") == null ? "" : "&to=" + Json.num(l.get("e"), 0)), f, null);
                App.get().post(() -> { if (my == turn) play(f); });
            } catch (IOException e) { App.get().post(() -> { if (my == turn) Ui.toast(a, "No sound: " + MainActivity.explain(e)); }); }
        });
    }

    private void play(File f) {
        hush();
        try {
            mp = new MediaPlayer();
            mp.setDataSource(f.getPath());
            mp.prepare();
            mp.start();
        } catch (IOException | RuntimeException e) { hush(); }
    }

    private void hush() {
        if (mp != null) { try { mp.stop(); } catch (RuntimeException ignored) { } mp.release(); mp = null; }
        for (int i = Math.max(1, turn - 3); i < turn; i++) //noinspection ResultOfMethodCallIgnored
            new File(a.getCacheDir(), "drill_" + i + ".ogg").delete();
    }

    // ---------------------------------------------------------------- shared with the page of a point
    /** "*wrong* → right" as the PC writes it: the wrong one struck through; a form that is only named in italics. */
    static CharSequence rich(String s) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        String[] xs = s.split("\\*", -1);
        for (int i = 0; i < xs.length; i++) {
            int from = out.length();
            out.append(xs[i]);
            if (i % 2 == 0 || i == xs.length - 1) continue;
            boolean wrong = xs[i + 1].matches("(?s)\\s*→.*");
            out.setSpan(wrong ? new android.text.style.StrikethroughSpan() : new StyleSpan(Typeface.ITALIC), from, out.length(), 0);
            if (wrong) out.setSpan(new ForegroundColorSpan(Ui.DIM), from, out.length(), 0);
        }
        return out;
    }

    /** A table of forms: the first row and column are its heads; MARKS = the cells you have met ([[row, column]]); (R, C) is left empty (-1: none). */
    static View table(Activity a, List<Object> rows, List<Object> marks, int r, int c) {
        java.util.Set<String> met = new java.util.HashSet<>();
        if (marks != null) for (Object o : marks) { List<Object> m = Json.arr(o); if (m.size() > 1) met.add((int) Json.num(m.get(0), -1) + ":" + (int) Json.num(m.get(1), -1)); }
        android.widget.TableLayout t = new android.widget.TableLayout(a);
        int line = Ui.mix(Ui.CARD, Ui.TEXT, 0.10f);
        for (int i = 0; i < rows.size(); i++) {
            android.widget.TableRow tr = new android.widget.TableRow(a);
            List<Object> cs = Json.arr(rows.get(i));
            for (int k = 0; k < cs.size(); k++) {
                boolean head = i == 0 || k == 0, gap = i == r && k == c, seen = met.contains(i + ":" + k);
                TextView v = Ui.text(a, gap ? "?" : rich(Json.str(cs.get(k), "")), head ? 13 : 15, gap ? Ui.ACCENT : head ? Ui.DIM : seen ? Ui.good() : Ui.TEXT);
                if (gap || seen || head) v.setTypeface(gap ? Ui.bold() : Ui.medium());
                v.setPadding(Ui.dp(a, 12), Ui.dp(a, 9), Ui.dp(a, 12), Ui.dp(a, 9));
                v.setMaxWidth(Ui.dp(a, 160));
                if (seen) v.setContentDescription(cs.get(k) + ", met");
                tr.addView(v);
            }
            if (i > 0) { View ln = new View(a); ln.setBackgroundColor(line); t.addView(ln, new android.widget.TableLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(a, 1)))); }
            t.addView(tr);
        }
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setBackground(Ui.round(Ui.CARD, Ui.dp(a, 14)));
        hs.setFillViewport(true);
        hs.addView(t);
        return hs;
    }
}
