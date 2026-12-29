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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.LatinDay;
import com.batchmine.pocket.core.LatinForms;
import com.batchmine.pocket.core.LatinMark;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * What the Latin plan asks (28 Dec 2026): words (did you know it?), the check of a chapter and the short exercise, and the exercises of your books and of
 * Glossa. All of it is marked on the phone (core/LatinMark) and goes to the PC with LatinPlan.act.
 */
final class LatinRun {
    private static final int BACK = 60 * 60 * 14;          // a wrong one comes back after most of a day (seconds)

    private final Activity a;
    private final Dialog d;
    private final LinearLayout stage, foot;
    private final TextView count;
    private final Consumer<Boolean> closed;
    private Runnable leave;                                 // what is still to be kept when the page is closed
    private boolean end;
    private MediaPlayer mp;

    private LinearLayout bar;

    /** CLOSED gets true when everything was answered. */
    private LatinRun(Activity a, String title, String guide, Consumer<Boolean> closed) {
        this.a = a; this.closed = closed;
        LinearLayout l = Ui.col(a);
        int p = Ui.dp(a, 16);
        l.setPadding(p, 0, p, p);
        bar = Ui.row(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(count = Ui.text(a, "", 13, Ui.DIM), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        l.addView(bar);
        stage = Ui.col(a);
        stage.setPadding(0, Ui.dp(a, 14), 0, Ui.dp(a, 12));
        l.addView(Ui.scroll(a, stage), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        foot = Ui.col(a);
        l.addView(foot);
        d = Ui.sheet(a, new Ui.Head(null, title, null), l, true);
        Guide.on(d, guide);
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.setOnDismissListener(x -> { hush(); if (leave != null) leave.run(); if (closed != null) closed.accept(end); });
    }

    private void clear() { hush(); stage.removeAllViews(); foot.removeAllViews(); }

    private TextView big(CharSequence s, float size) {
        TextView t = Ui.text(a, s, size, Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setLineSpacing(0, 1.2f);
        t.setTextLocale(java.util.Locale.forLanguageTag("la"));
        return t;
    }

    private static List<String> strings(Object o) { List<String> out = new ArrayList<>(); for (Object x : Json.arr(o)) out.add(Json.str(x, "")); return out; }
    private static long nid(Map<String, Object> w) { return (long) Json.num(w.get("nid"), 0); }

    // ---------------------------------------------------------------- the sound
    private void hush() { MediaPlayer m = mp; mp = null; if (m != null) try { m.release(); } catch (RuntimeException ignored) { } }

    private void hear(String name) {
        hush();
        App.get().bg(() -> {
            File f = AnkiMedia.get(name);
            App.get().post(() -> {
                if (!d.isShowing()) return;
                if (f == null) { Ui.toast(a, "The sound is on the PC, which does not answer now"); return; }
                hush();
                try { MediaPlayer m = mp = new MediaPlayer(); m.setDataSource(f.getPath()); m.prepare(); m.start(); } catch (IOException | RuntimeException e) { hush(); }
            });
        });
    }

    // ================================================================ words
    /** ITEMS one after the other. KIND: day, chapter, check (their answers are kept as one word check). */
    static void words(Activity a, String title, List<Object> items, String kind, Consumer<Boolean> closed) {
        LatinRun r = new LatinRun(a, title, "latinwords", closed);
        new Words(r, kind, items).draw();
    }

    private static final class Words {
        final LatinRun r;
        final String kind;
        final List<Map<String, Object>> todo = new ArrayList<>();
        final List<Boolean> second = new ArrayList<>(), got = new ArrayList<>();       // second: asked again, only practice
        final TextView undo;
        final int first;
        int at;
        boolean back;
        Runnable wait;                                      // the last answer, not told yet, so that it can be taken back

        Words(LatinRun r, String kind, List<Object> items) {
            this.r = r; this.kind = kind;
            for (Object o : items) { todo.add(Json.obj(o)); second.add(false); }
            first = todo.size();
            undo = Kit.textButton(r.a, "Undo", "Take back the last answer", false, v -> undo());
            r.bar.addView(undo);
            r.leave = this::keep;
        }

        void flush() { Runnable w = wait; wait = null; if (w != null) w.run(); }

        private void keep() {
            flush();
            if (!kind.equals("check") || got.isEmpty()) return;
            List<Object> l = new ArrayList<>();
            for (int i = 0; i < got.size(); i++) l.add(new ArrayList<Object>(Arrays.asList((double) nid(todo.get(i)), got.get(i))));
            LatinPlan.act("check", "items", l);
        }

        void draw() {
            r.clear();
            undo.setVisibility(at > 0 ? View.VISIBLE : View.INVISIBLE);
            if (at >= todo.size()) { over(); return; }
            Map<String, Object> x = todo.get(at);
            r.count.setText(second.get(at) ? "Once more" : (at + 1) + " of " + first);
            Ui.add(r.stage, r.big(Json.str(x.get("w"), ""), 30), 6);
            if (!back) {
                Ui.add(r.stage, Ui.text(r.a, "Do you know what it means? Say it to yourself, then look.", 14, Ui.DIM), 8);
                r.foot.addView(Ui.primary(r.a, "Show the meaning", v -> { back = true; draw(); }));
                return;
            }
            String forms = Json.str(x.get("forms"), ""), sent = Json.str(x.get("sent"), ""), tr = Json.str(x.get("tr"), ""), audio = Json.str(x.get("audio"), "");
            if (!forms.isEmpty() && !forms.equals(x.get("w"))) Ui.add(r.stage, Ui.text(r.a, forms, 15, Ui.DIM), 10);
            List<String> def = strings(x.get("def"));
            for (int i = 0; i < def.size(); i++) Ui.add(r.stage, Ui.text(r.a, (def.size() > 1 ? (i + 1) + ". " : "") + def.get(i), 19, Ui.TEXT), 4);
            if (!sent.isEmpty()) {
                LatinPage.gap(r.stage, 10);
                SpannableStringBuilder s = new SpannableStringBuilder(sent);
                for (String b : strings(x.get("bold"))) { int i = b.isEmpty() ? -1 : sent.indexOf(b); if (i >= 0) { s.setSpan(new StyleSpan(Typeface.BOLD), i, i + b.length(), 0); s.setSpan(new ForegroundColorSpan(Ui.ACCENT), i, i + b.length(), 0); } }
                Ui.add(r.stage, r.big(s, 18), 4);
                if (!tr.isEmpty()) Ui.add(r.stage, Ui.text(r.a, tr, 14, Ui.DIM), 4);
            }
            String about = Json.str(x.get("kind"), ""), ch = Json.str(x.get("ch"), "");
            Ui.add(r.stage, Ui.hint(r.a, about + (about.isEmpty() || ch.isEmpty() ? "" : " · ") + ch), 8);
            if (!audio.isEmpty()) { TextView h = Kit.textButton(r.a, "Hear it", "Hear the word", false, v -> r.hear(audio)); r.stage.addView(h, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)); }
            r.foot.addView(Ui.buttons(r.a, Ui.button(r.a, "I didn't know it", v -> say(false)), Ui.primary(r.a, "I knew it", v -> say(true))));
        }

        void say(boolean right) {
            flush();
            Map<String, Object> x = todo.get(at);
            if (!second.get(at)) wait = () -> LatinPlan.act("answer", "nid", nid(x), "right", right, "kind", kind);
            got.add(right);
            if (!right && !kind.equals("check") && !second.get(at)) { todo.add(x); second.add(true); }
            at++;
            back = false;
            draw();
        }

        void undo() {
            if (at == 0) return;
            at--;
            boolean was = got.remove(got.size() - 1);
            Map<String, Object> x = todo.get(at);
            if (!was && !second.get(at) && !kind.equals("check")) for (int i = todo.size() - 1; i > at; i--) if (second.get(i) && todo.get(i) == x) { todo.remove(i); second.remove(i); break; }
            if (!second.get(at)) wait = null;               // (an older one is told already: the new answer is added)
            back = true;
            draw();
        }

        void over() {
            int right = 0;
            for (int i = 0; i < first; i++) if (got.get(i)) right++;
            r.count.setText("");
            Ui.add(r.stage, r.big("You knew " + right + " of " + first, 24), 8);
            Ui.add(r.stage, Ui.text(r.a, right == first ? "All of them. Optimē!" : kind.equals("check") ? "Those you missed do not count as known any more." : "Those you missed come back in Anki.", 16, Ui.TEXT), 8);
            r.foot.addView(Ui.primary(r.a, "Go on", v -> { r.end = true; Ui.dismiss(r.d); }));
        }
    }

    // ================================================================ the check and the short exercise
    static void quiz(Activity a, String kind, int ch, List<Object> items, Consumer<Boolean> closed) {
        LatinRun r = new LatinRun(a, kind.equals("test") ? "Chapter " + LatinForms.roman(ch) + " · check" : "Short exercise", "latinquiz", closed);
        List<Ask> qs = new ArrayList<>();
        for (Object o : items) qs.add(Ask.quiz(Json.obj(o)));
        List<Object> got = new ArrayList<>();
        boolean[] kept = {false};
        Consumer<Boolean> keep = end -> {
            if (kept[0] || got.isEmpty()) return;
            kept[0] = true;
            LatinPlan.act("quiz", "ch", ch, "kind", kind, "items", got, "end", end);
        };
        r.leave = () -> keep.accept(false);                 // what was answered counts, also when you leave in the middle
        r.asks(qs, false, (q, right) -> {
            Map<String, Object> x = new LinkedHashMap<>();
            for (String k : new String[]{"src", "id", "gram", "q"}) x.put(k, q.from.get(k));
            x.put("right", right);
            got.add(x);
        }, right -> {
            keep.accept(true);
            boolean pass = right >= 0.7 * qs.size();
            Ui.add(r.stage, r.big(right + " of " + qs.size() + " right", 24), 8);
            Ui.add(r.stage, Ui.text(a, kind.equals("test") ? pass ? "That is enough to go on to the next chapter." : "Read the chapter once more, then take the check again." : "That was today's Latin.", 16, Ui.TEXT), 8);
            r.foot.addView(Ui.primary(a, "Close", v -> { r.end = true; Ui.dismiss(r.d); }));
        });
    }

    // ================================================================ the exercises of a chapter
    /** {questions, done, wrong the last time} */
    static int[] count(List<Object> exercises) {
        int[] k = new int[3];
        for (Object o : exercises) {
            Map<String, Object> e = Json.obj(o), did = Json.obj(e.get("did"));
            k[0] += Json.arr(e.get("items")).size();
            for (Object i : Json.arr(e.get("items"))) { List<Object> x = Json.arr(did.get(no(Json.obj(i)))); if (x.isEmpty()) continue; k[1]++; if (Json.num(x.get(1), 1) == 0) k[2]++; }
        }
        return k;
    }

    private static String no(Map<String, Object> item) { return String.valueOf((int) Json.num(item.get("n"), 0)); }

    static void exercises(MainActivity a, int ch, Runnable closed) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 24));
        Dialog[] d = new Dialog[1];
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            l.removeAllViews();
            List<Object> all = Json.arr(LatinDay.more(LatinPlan.pack(), ch).get("exercises"));
            List<Ask> back = round(all, true);
            LinearLayout top = Ui.col(a);
            top.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
            top.setBackground(Ui.round(Ui.tonal(), Ui.dp(a, 18)));
            TextView h = Ui.text(a, back.isEmpty() ? "A short round" : LatinPage.many(back.size(), "question") + " to try again", 19, Ui.onTonal());
            h.setTypeface(Ui.bold());
            top.addView(h);
            top.addView(Ui.text(a, back.isEmpty() ? "Fifteen questions from all the exercises of this chapter, new ones first. You don't have to do them all." : "You had them wrong on another day.", 15, Ui.onTonal()));
            LatinPage.gap(top, 8);
            if (!back.isEmpty()) Ui.add(top, Ui.primary(a, "Try them again", v -> run(a, ch, "Once more", back, draw[0])), 8);
            top.addView(back.isEmpty() ? Ui.primary(a, "Start a round", v -> run(a, ch, "A round", round(all, false), draw[0])) : Kit.textButton(a, "Start a round", "Start a round of fifteen questions", false, v -> run(a, ch, "A round", round(all, false), draw[0])));
            Ui.add(l, top, 8);
            Set<String> books = new LinkedHashSet<>();
            for (Object o : all) books.add(Json.str(Json.obj(o).get("book"), ""));
            for (String b : books) {
                l.addView(Ui.title(a, b));
                for (Object o : all) {
                    Map<String, Object> e = Json.obj(o);
                    if (!b.equals(e.get("book"))) continue;
                    int[] k = count(Collections.singletonList(o));
                    List<String> pts = new ArrayList<>();
                    for (String p : strings(e.get("pts"))) { String n = Json.str(Json.obj(Json.obj(LatinPlan.pack().get("points")).get(p)).get("name"), ""); if (!n.isEmpty() && pts.size() < 2) pts.add(n); }
                    Ui.add(l, Ui.item(a, (k[1] == k[0] ? "✓ " : "") + (int) Json.num(e.get("n"), 0) + ". " + Json.str(e.get("do"), ""), (k[1] == 0 ? LatinPage.many(k[0], "question") : k[1] + " of " + k[0] + " done" + (k[2] > 0 ? ", " + k[2] + " wrong" : "")) + (pts.isEmpty() ? "" : " · " + String.join(" · ", pts)),
                            v -> run(a, ch, "Exercise " + (int) Json.num(e.get("n"), 0), one(e), draw[0])), 6);
                }
            }
        };
        draw[0].run();
        d[0] = Ui.sheet(a, "Exercises", Ui.scroll(a, l), true);
        d[0].setOnDismissListener(x -> { if (closed != null) closed.run(); });
    }

    /** What is left of one exercise, or all of it once more. */
    private static List<Ask> one(Map<String, Object> e) {
        List<Ask> left = new ArrayList<>(), all = new ArrayList<>();
        for (Object i : Json.arr(e.get("items"))) { Ask q = Ask.exercise(e, Json.obj(i)); all.add(q); if (Json.arr(Json.obj(e.get("did")).get(no(Json.obj(i)))).isEmpty()) left.add(q); }
        return left.isEmpty() ? all : left;
    }

    /** WRONG: those you had wrong on another day. Otherwise fifteen: a few from every exercise, first those never asked, then the wrong ones. */
    private static List<Ask> round(List<Object> exercises, boolean wrong) {
        long now = System.currentTimeMillis() / 1000;
        List<Ask> out = new ArrayList<>();
        List<List<Ask>> pools = new ArrayList<>();
        boolean books = false;
        for (Object o : exercises) books |= !Json.str(Json.obj(o).get("id"), "").startsWith("P");
        for (Object o : exercises) {
            Map<String, Object> e = Json.obj(o), did = Json.obj(e.get("did"));
            List<Ask> fresh = new ArrayList<>(), bad = new ArrayList<>(), good = new ArrayList<>();
            for (Object i : Json.arr(e.get("items"))) {
                List<Object> x = Json.arr(did.get(no(Json.obj(i))));
                Ask q = Ask.exercise(e, Json.obj(i));
                if (x.isEmpty()) fresh.add(q); else if (Json.num(x.get(1), 1) == 0) { bad.add(q); if (wrong && now - Json.num(x.get(0), 0) > BACK) out.add(q); } else good.add(q);
            }
            if ("own".equals(e.get("kind")) || books && Json.str(e.get("id"), "").startsWith("P")) continue;
            for (List<Ask> l : Arrays.asList(fresh, bad, good)) Collections.shuffle(l);
            fresh.addAll(bad); fresh.addAll(good);
            pools.add(fresh);
        }
        if (wrong) return out;
        Collections.shuffle(pools);
        for (boolean any = true; any && out.size() < 15; ) { any = false; for (List<Ask> p : pools) if (!p.isEmpty() && out.size() < 15) { out.add(p.remove(0)); any = true; } }
        return out;
    }

    private static void run(Activity a, int ch, String title, List<Ask> qs, Runnable closed) {
        if (qs.isEmpty()) { Ui.toast(a, "There are no questions here yet"); return; }
        LatinRun r = new LatinRun(a, title, "latinquiz", x -> closed.run());
        r.asks(qs, true, (q, right) -> LatinPlan.act("ex", "ex", q.ex, "n", q.n, "right", right), right -> {
            Ui.add(r.stage, r.big(right + " of " + qs.size() + " right", 24), 8);
            Ui.add(r.stage, Ui.text(a, right == qs.size() ? "All of them. Optimē!" : "What you had wrong comes back another day, until you have it right.", 16, Ui.TEXT), 8);
            Map<String, Object> c = LatinDay.chapter(LatinPlan.pack(), ch);
            int[] k = count(Json.arr(LatinDay.more(LatinPlan.pack(), ch).get("exercises")));
            if (k[0] > 0 && k[1] == k[0] && !LatinDay.done(c, "exercises")) LatinPlan.act("step", "ch", ch, "step", "exercises", "done", true);
            r.foot.addView(Ui.primary(a, "Close", v -> { r.end = true; Ui.dismiss(r.d); }));
        });
    }

    // ================================================================ one question
    /** A question of any kind. KIND: gaps, ask, exact, label, pick, match, own (core/LatinMark); "" the options with one answer. */
    private static final class Ask {
        Map<String, Object> from, item;                     // FROM: the question of the PC; ITEM: with its answers, null: ANSWER is the one
        String kind = "", ask = "", q = "", answer = "", why = "", pic = "", ex = "", gram = "";
        int n;
        List<String> options = new ArrayList<>(), bank = new ArrayList<>(), pts = new ArrayList<>();
        boolean many;

        static Ask quiz(Map<String, Object> x) {
            Ask q = new Ask();
            q.from = x;
            String src = Json.str(x.get("src"), "");
            Map<String, Object> e = Json.obj(x.get("ex"));
            q.q = Json.str(x.get("q"), ""); q.answer = Json.str(x.get("answer"), ""); q.why = Json.str(x.get("why"), "");
            q.options = strings(x.get("options")); q.bank = strings(x.get("bank"));
            if (!e.isEmpty()) { q.kind = Json.str(e.get("kind"), ""); q.item = Json.obj(e.get("item")); }
            if (!Json.str(x.get("gram"), "").isEmpty()) q.pts.add(Json.str(x.get("gram"), ""));
            q.gram = src.equals("gram") ? Json.str(x.get("gram"), "") : "";
            q.ask = Json.bool(x.get("back"), false) ? "You missed this grammar some days ago. Which one fits?" : src.equals("word") ? "What does it mean?" : src.equals("gram") ? "Which one fits?"
                    : !Json.str(x.get("do"), "").isEmpty() ? Json.str(x.get("do"), "") : q.options.isEmpty() ? "Type the answer. Long marks do not matter." : "Which one is right?";
            return q;
        }

        static Ask exercise(Map<String, Object> e, Map<String, Object> item) {
            Ask q = new Ask();
            q.from = item; q.item = item;
            q.kind = Json.str(e.get("kind"), ""); q.ask = Json.str(e.get("do"), ""); q.q = Json.str(item.get("t"), ""); q.why = Json.str(item.get("why"), "");
            q.pic = Json.str(e.get("pic"), ""); q.ex = Json.str(e.get("id"), ""); q.n = (int) Json.num(item.get("n"), 0); q.pts = strings(e.get("pts"));
            List<String> bank = strings(e.get("bank"));
            if (bank.isEmpty()) bank = strings(item.get("words"));
            if (q.kind.equals("label") || q.kind.equals("pick") || q.kind.equals("match")) q.options = bank; else q.bank = bank;
            q.many = q.kind.equals("pick") || q.kind.equals("label") && Json.arr(item.get("a")).size() > 1;
            return q;
        }

        LatinMark.Result mark(List<String> given) {
            if (item != null) return LatinMark.of(kind, item, given);
            LatinMark.Result r = new LatinMark.Result();
            r.show = answer;
            r.right = !given.isEmpty() && given.get(0).equals(answer);
            return r;
        }
    }

    private interface Got { void it(Ask q, boolean right); }

    /** AGAIN: what was wrong is asked once more at the end (only practice then). */
    private void asks(List<Ask> qs, boolean again, Got got, Consumer<Integer> end) {
        List<Ask> todo = new ArrayList<>(qs);
        next(todo, 0, qs.size(), new int[]{0}, again, got, end);
    }

    private void next(List<Ask> todo, int at, int first, int[] right, boolean again, Got got, Consumer<Integer> end) {
        clear();
        if (at >= todo.size()) { count.setText(""); end.accept(right[0]); return; }
        Ask q = todo.get(at);
        boolean more = at >= first;
        count.setText(more ? "Once more" : (at + 1) + " of " + first);
        Consumer<Boolean> said = ok -> {
            if (more) return;
            if (ok) right[0]++; else if (again) todo.add(q);
            got.it(q, ok);
        };
        show(q, said, () -> next(todo, at + 1, first, right, again, got, end), () -> at + 1 < todo.size());
    }

    private void show(Ask q, Consumer<Boolean> said, Runnable on, java.util.function.Supplier<Boolean> more) {
        Ui.add(stage, Ui.text(a, q.ask, 14, Ui.DIM), 12);
        if (!q.pic.isEmpty()) picture(q.pic);
        boolean gaps = q.kind.equals("gaps"), typed = q.options.isEmpty();
        TextView line = big(gaps || typed ? q.q.replaceAll("_+", "____") : q.q, q.q.length() > 90 ? 18 : 22);
        Ui.add(stage, line, 14);
        List<EditText> in = new ArrayList<>();
        List<TextView> chips = new ArrayList<>();
        Set<String> chosen = new LinkedHashSet<>();
        boolean[] over = {false};
        Consumer<List<String>> go = given -> {
            if (over[0]) return;
            over[0] = true;
            for (EditText e : in) { e.setEnabled(false); e.setTextColor(Ui.TEXT); }
            LatinMark.Result r = q.mark(given);
            if (r.parts != null) for (int i = 0; i < in.size() && i < r.parts.size(); i++) tint(in.get(i), r.parts.get(i));
            else if (r.right != null && in.size() == 1) tint(in.get(0), r.right);
            answered(q, r, given, said, on, more);
        };
        if (typed) {
            int n = gaps && q.ex.isEmpty() ? 1 : gaps ? Math.max(1, Json.arr(q.item.get("a")).size()) : 1;
            for (int i = 0; i < n; i++) {
                EditText e = Ui.input(a, "", n > 1 ? "Gap " + (i + 1) : gaps ? "Only what is missing" : "Your answer");
                e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                e.setImeHintLocales(new android.os.LocaleList(java.util.Locale.forLanguageTag("la")));
                e.setTextSize(18);
                if (!gaps) { e.setSingleLine(false); e.setHorizontallyScrolling(false); e.setRawInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); }
                e.setImeOptions(i == n - 1 ? android.view.inputmethod.EditorInfo.IME_ACTION_DONE : android.view.inputmethod.EditorInfo.IME_ACTION_NEXT);
                in.add(e);
                Ui.add(stage, e, 8);
            }
            Runnable check = () -> {
                List<String> g = new ArrayList<>();
                for (EditText e : in) g.add(e.getText().toString());
                if (String.join("", g).trim().isEmpty()) { Ui.toast(a, "Type an answer, or tap “I don't know”"); return; }
                go.accept(g);
            };
            in.get(n - 1).setOnEditorActionListener((v, id, ev) -> { check.run(); return true; });
            if (!q.bank.isEmpty()) {
                Flow f = new Flow(a, 8);
                for (String w : q.bank) f.addView(Kit.chip(a, w, false, v -> {
                    if (over[0]) return;
                    EditText to = null;
                    for (EditText e : in) if (e.hasFocus() && e.length() == 0) to = e;
                    for (EditText e : in) if (to == null && e.length() == 0) to = e;
                    if (to == null) to = in.get(n - 1);
                    if (gaps) to.setText(w); else to.append((to.length() > 0 ? " " : "") + w);
                    to.setSelection(to.length());
                }));
                Ui.add(stage, f, 8);
            }
            foot.addView(Ui.buttons(a, Ui.button(a, "I don't know", v -> go.accept(new ArrayList<>())), Ui.primary(a, q.kind.equals("own") ? "Compare" : "Check", v -> check.run())));
        } else {
            for (String o : q.options) {
                TextView b = Ui.text(a, o, 17, Ui.TEXT);
                b.setTypeface(Ui.medium());
                b.setGravity(Gravity.CENTER_VERTICAL);
                b.setMinHeight(Ui.dp(a, 50));
                b.setPadding(Ui.dp(a, 16), Ui.dp(a, 8), Ui.dp(a, 16), Ui.dp(a, 8));
                b.setBackground(Ui.press(Ui.CARD, 0, Ui.dp(a, 14)));
                b.setOnClickListener(v -> {
                    if (over[0]) return;
                    if (q.many) { boolean yes = !chosen.remove(o) && chosen.add(o); b.setSelected(yes); b.setBackground(Ui.press(yes ? Ui.tonal() : Ui.CARD, 0, Ui.dp(a, 14))); return; }
                    List<String> want = q.item == null ? Collections.singletonList(q.answer) : strings(q.item.get("a"));
                    boolean ok = Boolean.TRUE.equals(q.mark(Collections.singletonList(o)).right);
                    for (TextView c : chips) if (want.contains(c.getText().toString()) && (!ok || c == b)) c.setBackground(Ui.round(Ui.mix(Ui.CARD, 0xFF3FB950, 0.35f), Ui.dp(a, 14)));
                    if (!ok) b.setBackground(Ui.round(Ui.mix(Ui.CARD, 0xFFE5534B, 0.35f), Ui.dp(a, 14)));
                    go.accept(Collections.singletonList(o));
                });
                chips.add(b);
                Ui.add(stage, b, 8);
            }
            TextView no = Ui.button(a, "I don't know", v -> {
                List<String> want = q.item == null ? Collections.singletonList(q.answer) : strings(q.item.get("a"));
                for (TextView c : chips) if (want.contains(c.getText().toString())) c.setBackground(Ui.round(Ui.mix(Ui.CARD, 0xFF3FB950, 0.35f), Ui.dp(a, 14)));
                go.accept(new ArrayList<>());
            });
            if (q.many) foot.addView(Ui.buttons(a, no, Ui.primary(a, "Check", v -> { if (chosen.isEmpty()) Ui.toast(a, "Choose at least one"); else go.accept(new ArrayList<>(chosen)); })));
            else foot.addView(no);
        }
    }

    private void tint(EditText e, boolean ok) { e.setTextColor(ok ? Ui.good() : Ui.BAD); }

    private void answered(Ask q, LatinMark.Result r, List<String> given, Consumer<Boolean> said, Runnable on, java.util.function.Supplier<Boolean> more) {
        foot.removeAllViews();
        View kb = d.getCurrentFocus();
        if (kb != null) ((android.view.inputmethod.InputMethodManager) a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(kb.getWindowToken(), 0);
        String typed = String.join(" ", given).trim();
        LatinPage.gap(stage, 6);
        if (r.right == null) {
            Ui.add(stage, Ui.text(a, "One good answer:", 14, Ui.DIM), 4);
            Ui.add(stage, big(right(r.show), 19), 8);
            foot.addView(Ui.buttons(a, Ui.button(a, "Not quite", v -> { said.accept(false); on.run(); }), Ui.primary(a, "Mine is right too", v -> { said.accept(true); on.run(); })));
            down();
            return;
        }
        boolean ok = r.right;
        TextView t = Ui.text(a, ok ? "✓ Right" : typed.isEmpty() ? "This is it:" : "✗ Not this time", 16, ok ? Ui.good() : Ui.BAD);
        t.setTypeface(Ui.bold());
        Ui.add(stage, t, 4);
        String bare = r.show.replaceAll("[\u0001\u0002]", "");
        if (!ok || q.options.isEmpty() && !typed.equals(bare)) Ui.add(stage, big(right(r.show), 19), 6);
        if (!q.why.isEmpty()) Ui.add(stage, Ui.text(a, Drill.rich(q.why), 15, Ui.TEXT), 6);
        if (!ok && !q.gram.isEmpty()) Ui.add(stage, Ui.hint(a, name(q.gram)), 4);
        if (!ok && q.why.isEmpty()) for (String p : q.pts) {
            Map<String, Object> x = Json.obj(Json.obj(LatinPlan.pack().get("points")).get(p));
            if (!x.isEmpty()) { Ui.add(stage, Ui.text(a, Json.str(x.get("name"), "") + ": " + Json.str(x.get("explain"), ""), 14, Ui.DIM), 6); break; }
        }
        boolean[] told = {false};
        Runnable next = () -> { if (!told[0]) { told[0] = true; said.accept(ok); } on.run(); };
        TextView go = Ui.primary(a, more.get() || !ok && !q.ex.isEmpty() ? "Next" : "Finish", v -> next.run());
        if (!ok && !typed.isEmpty() && !q.ex.isEmpty() && q.options.isEmpty()) foot.addView(Ui.buttons(a, Ui.button(a, "I was right", v -> { told[0] = true; said.accept(true); on.run(); }), go));
        else foot.addView(go);
        Runnable before = leave;                            // closed here: this answer counts too
        leave = () -> { if (!told[0]) { told[0] = true; said.accept(ok); } if (before != null) before.run(); };
        down();
    }

    private static String name(String point) { return Json.str(Json.obj(Json.obj(LatinPlan.pack().get("points")).get(point)).get("name"), point); }

    private void down() { stage.post(() -> { if (stage.getParent() instanceof android.widget.ScrollView) ((android.widget.ScrollView) stage.getParent()).smoothScrollTo(0, stage.getHeight()); }); }

    /** The right answer, with what stood in its gaps in bold. */
    private static CharSequence right(String s) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        int from = -1;
        for (char c : s.toCharArray()) {
            if (c == '\u0001') from = out.length();
            else if (c == '\u0002') { if (from >= 0) { out.setSpan(new StyleSpan(Typeface.BOLD), from, out.length(), 0); out.setSpan(new ForegroundColorSpan(Ui.good()), from, out.length(), 0); } from = -1; }
            else out.append(c);
        }
        return out;
    }

    private void picture(String name) {
        ImageView v = new ImageView(a);
        v.setAdjustViewBounds(true);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setMaxHeight(Ui.dp(a, 260));
        v.setContentDescription("The picture this question is about");
        Ui.add(stage, v, 12);
        App.get().bg(() -> {
            File f = LatinPlan.pic(name);
            PcLink pc = App.get().pc();
            if (f.length() == 0 && pc != null) try { LatinPlan.fetch(pc, LatinPlan.picPath(name), f, null); } catch (IOException e) { android.util.Log.w("Glossa", "no picture: " + e.getMessage()); }
            android.graphics.Bitmap b = f.length() > 0 ? android.graphics.BitmapFactory.decodeFile(f.getPath()) : null;
            App.get().post(() -> { if (b != null) v.setImageBitmap(b); });
        });
    }
}
