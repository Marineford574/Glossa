package com.batchmine.pocket;

import android.app.Dialog;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.LatinDay;
import com.batchmine.pocket.core.LatinForms;

import java.io.File;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The page of the Latin plan (28 Dec 2026), the phone's side of Words → Latin plan on the PC: today's quarter of an hour with one button, the steps of the
 * chapter, how many words count as known, your pace, and all chapters. The words and questions are in LatinRun, what there is to read, hear and tell in
 * LatinText. Without a plan from the PC there is only Latin by chapter (LatinPath).
 */
final class LatinPage {
    private final MainActivity a;
    private Dialog d;
    private LinearLayout page;
    private android.widget.ScrollView scroll;
    private String shown = "";                              // the step whose card is open; "" the next one
    private boolean all;                                    // all chapters are open
    private int looks;                                      // how often it was asked whether the AI is ready

    private LatinPage(MainActivity a) { this.a = a; }

    static final String[][] STEPS = {{"words", "Words"}, {"notes", "Before you read"}, {"listen", "Listen"}, {"read", "Read"}, {"again", "Listen again"}, {"grammar", "Grammar"}, {"exercises", "Exercises"}, {"story", "Extra stories"}, {"tell", "Retell"}, {"test", "Check"}};

    static String name(String step) {
        for (Object o : Json.arr(LatinPlan.pack().get("steps"))) if (step.equals(Json.obj(o).get("id"))) return Json.str(Json.obj(o).get("name"), step);
        for (String[] s : STEPS) if (s[0].equals(step)) return s[1];
        return step;
    }

    static String many(int n, String what) { return n + " " + what + (n == 1 ? "" : "s"); }
    private static int num(Map<String, Object> m, String k) { return (int) Json.num(m.get(k), 0); }

    /** An empty strip. (A bare View that wraps its content takes all the height there is.) */
    static void gap(LinearLayout l, int dp) { l.addView(new View(l.getContext()), new LinearLayout.LayoutParams(1, Ui.dp(l.getContext(), dp))); }

    // ---------------------------------------------------------------- opening it
    static void open(MainActivity a) {
        if (LatinPlan.has()) { new LatinPage(a).show(); return; }
        Dialog old = LatinPath.open(a);
        LatinPlan.sync(LatinPlan.FRESH, () -> { if (LatinPlan.has() && old.isShowing()) { Ui.dismiss(old); new LatinPage(a).show(); } });
    }

    /** What Home says under "Today's Latin"; "" when there is nothing to do or no plan. */
    static String says() {
        if (!LatinPlan.has()) return "";
        String next = LatinDay.next(LatinPlan.pack());
        if (next.equals("setup")) return "";
        if (next.equals("check")) return "First a word check: what do you still know?";
        LatinDay.Today t = LatinPlan.today();
        if (t.next.isEmpty()) return "";
        List<String> l = new ArrayList<>();
        if (!t.wordsDone) l.add(many(t.words.size(), "word"));
        if (!t.textDone) l.add(name(t.text));
        if (!t.exDone) l.add(t.ex.equals("test") ? "10 questions" : "3 questions");
        return String.join(" · ", l);
    }

    private void show() {
        page = Ui.col(a);
        page.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 24));
        draw();
        d = Ui.sheet(a, "Latin plan", scroll = Ui.scroll(a, page), true);
        d.setOnDismissListener(x -> a.changed());
        LatinPlan.sync(15 * 60000L, this::redraw);
    }

    private void redraw() { if (d != null && d.isShowing()) draw(); }

    private void top() { shown = ""; redraw(); if (scroll != null) scroll.post(() -> scroll.smoothScrollTo(0, 0)); }

    // ---------------------------------------------------------------- the page
    private TextView small(String s, int color) { TextView t = Ui.text(a, s, 13, color); t.setTypeface(Ui.medium()); return t; }
    private TextView bold(String s, float size, int color) { TextView t = Ui.text(a, s, size, color); t.setTypeface(Ui.bold()); return t; }

    private LinearLayout box(int color) {
        LinearLayout b = Ui.col(a);
        b.setPadding(Ui.dp(a, 16), Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 14));
        b.setBackground(Ui.round(color, Ui.dp(a, 18)));
        return b;
    }

    private void draw() {
        page.removeAllViews();
        Map<String, Object> p = LatinPlan.pack();
        String next = LatinDay.next(p);
        int wait = LatinPlan.waiting();
        if (wait > 0 || !LatinPlan.trouble.isEmpty()) Ui.add(page, Ui.hint(a, wait > 0 ? "The PC does not answer now. What you do here is kept and goes to it later." : LatinPlan.trouble), 6);
        if (next.equals("setup")) {
            LinearLayout b = box(Ui.tonal());
            b.addView(bold("Begin on the PC", 19, Ui.onTonal()));
            b.addView(Ui.text(a, "Open Words → Latin plan in Glossa on the PC once and click “Set it up”. It reads your deck from Anki. Then the plan comes here.", 15, Ui.onTonal()));
            LatinPage.gap(b, 8);
            b.addView(Ui.primary(a, "Look again", v -> LatinPlan.sync(0, () -> { redraw(); if (LatinDay.next(LatinPlan.pack()).equals("setup")) Ui.toast(a, "It is not set up yet"); })));
            Ui.add(page, b, 12);
        } else if (next.equals("check")) check(p);
        else {
            today(p, next);
            chapter(p, shown.isEmpty() ? next : shown);
        }
        if (!next.equals("setup")) { known(p); pace(p, next); }
        chapters(p);
        Ui.add(page, Ui.item(a, "Latin by chapter", "The endings and the grammar of each chapter, with drills", v -> LatinPath.open(a)), 8);
    }

    private void check(Map<String, Object> p) {
        LinearLayout b = box(Ui.tonal());
        b.addView(bold("Take the word check", 19, Ui.onTonal()));
        b.addView(Ui.text(a, "30 of the " + num(p, "studied") + " words you studied, from every part of the course. It shows how much is left and where the gaps begin.", 15, Ui.onTonal()));
        LatinPage.gap(b, 8);
        Ui.add(b, Ui.primary(a, "Start the check", v -> wordCheck()), 8);
        b.addView(Kit.textButton(a, "Skip it", "Skip the word check", false, v -> { LatinPlan.act("check", "skip", true); LatinPlan.sync(0, this::redraw); draw(); }));
        Ui.add(page, b, 14);
    }

    private void wordCheck() {
        if (App.get().pc() == null) { Ui.toast(a, "The PC picks the words. Link it first."); return; }
        Ui.toast(a, "The PC picks the words…");
        App.get().bg(() -> {
            Map<String, Object> got = null;
            String err = "";
            try { got = App.get().pc().get("/api/latin/path/cards?kind=check&n=30", 60000); } catch (java.io.IOException e) { err = MainActivity.explain(e); }
            List<Object> items = got == null ? new ArrayList<>() : Json.arr(got.get("items"));
            String why = err;
            App.get().post(() -> {
                if (d == null || !d.isShowing()) return;
                if (items.isEmpty()) Ui.alert(a, "Word check", why.isEmpty() ? "There are no studied words to ask." : why);
                else LatinRun.words(a, "Word check", items, "check", end -> { LatinPlan.sync(0, this::redraw); top(); });
            });
        });
    }

    // ---------------------------------------------------------------- today
    private void today(Map<String, Object> p, String next) {
        LatinDay.Today t = LatinPlan.today();
        if (next.equals("done") && t.words.isEmpty()) return;
        LinearLayout b = box(Ui.tonal());
        int on = Ui.onTonal(), dim = Ui.mix(Ui.tonal(), on, 0.75f);
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(small("Today · about 15 minutes", dim), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        int days = 0;
        LinearLayout dots = Ui.row(a);
        for (boolean ok : t.week) {
            if (ok) days++;
            View dot = new View(a);
            dot.setBackground(Ui.round(ok ? Ui.good() : Ui.mix(Ui.tonal(), on, 0.2f), Ui.dp(a, 9)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(a, 9), Ui.dp(a, 9));
            lp.leftMargin = Ui.dp(a, 4);
            dots.addView(dot, lp);
        }
        dots.setContentDescription(days + " of the last 7 days finished");
        head.addView(dots);
        b.addView(head);
        b.addView(bold(t.next.isEmpty() ? "Done for today" : t.began ? "Go on with today" : "Today's Latin", 19, on));
        String of = LatinForms.roman((int) Json.num(t.of.get("text"), LatinPlan.at()));
        String text = next.equals("on") && t.text.isEmpty() ? "Begin the next chapter" : t.text.isEmpty() ? "Chapter " + of : t.text.equals("read") ? "Read a page or two of chapter " + of : name(t.text) + " · chapter " + of;
        row(b, t.wordsDone, t.words.isEmpty() ? "Words" + (t.began ? "" : ": none due") : many(t.words.size(), "word") + " to repeat");
        row(b, t.textDone && !(next.equals("on") && t.text.isEmpty()), text);
        row(b, t.exDone, t.ex.equals("test") ? "The check of chapter " + LatinForms.roman((int) Json.num(t.of.get("ex"), LatinPlan.at())) + ": 10 questions" : "A short exercise: 3 questions");
        LatinPage.gap(b, 10);
        if (t.next.isEmpty()) b.addView(Ui.text(a, "The next words come tomorrow. You can go on with the chapter below if you like.", 14, dim));
        else b.addView(Ui.primary(a, t.began ? "Go on with today" : "Start today", v -> go()));
        Ui.add(page, b, 14);
    }

    private void row(LinearLayout b, boolean ok, String s) {
        TextView t = Ui.text(a, (ok ? "✓  " : "○  ") + s, 15, ok ? Ui.mix(Ui.tonal(), Ui.onTonal(), 0.7f) : Ui.onTonal());
        t.setPadding(0, Ui.dp(a, 6), 0, 0);
        t.setContentDescription((ok ? "Done: " : "To do: ") + s);
        b.addView(t);
    }

    /** The part of today that is not done yet. */
    private void go() {
        Map<String, Object> p = LatinPlan.pack();
        if (LatinDay.next(p).equals("on")) { LatinPlan.act("chapter", "ch", LatinDay.after(p, LatinPlan.at())); LatinPlan.sync(0, this::redraw); top(); }
        LatinDay.Today t = LatinPlan.today();
        switch (t.next) {
            case "words": LatinRun.words(a, "Today's words", t.words, "day", end -> { if (end) { LatinPlan.act("day", "part", "words"); redraw(); go(); } else redraw(); }); break;
            case "text": shown = t.text; draw(); start(t.text); break;
            case "ex": quiz(t.ex, LatinPlan.at()); break;
            default: top();
        }
    }

    private void quiz(String kind, int ch) {
        List<Object> q = LatinDay.set(LatinPlan.pack(), ch, kind);
        if (q.isEmpty() && !Json.arr(LatinDay.more(LatinPlan.pack(), ch).get(kind)).isEmpty() || LatinDay.more(LatinPlan.pack(), ch).isEmpty()) {      // all of them were asked
            Ui.toast(a, "The PC makes new questions…");
            LatinPlan.sync(0, () -> {
                if (d == null || !d.isShowing()) return;
                draw();
                if (LatinDay.set(LatinPlan.pack(), ch, kind).isEmpty()) Ui.alert(a, "Questions", "New questions come with the next contact with the PC.");
                else quiz(kind, ch);
            });
            return;
        }
        if (q.isEmpty()) {
            if (kind.equals("ex")) { LatinPlan.act("day", "part", "ex"); top(); } else Ui.alert(a, "Questions", "There are no questions for this chapter yet.");
            return;
        }
        LatinRun.quiz(a, kind, ch, q, end -> { LatinPlan.sync(Long.MAX_VALUE, null); if (end) top(); else redraw(); });
    }

    // ---------------------------------------------------------------- the chapter and its steps
    private void chapter(Map<String, Object> p, String step) {
        int n = LatinPlan.at();
        Map<String, Object> c = LatinDay.chapter(p, n), m = LatinDay.more(p, n);
        if (c.isEmpty() || step.equals("done")) {
            LinearLayout b = box(Ui.CARD);
            b.addView(bold("You are through the book", 19, Ui.TEXT));
            Ui.add(page, b, 14);
            return;
        }
        LinearLayout b = box(Ui.CARD);
        b.addView(small("Chapter " + LatinForms.roman(n) + " · " + Json.str(c.get("title"), ""), Ui.DIM));
        LatinPage.gap(b, 6);
        Flow f = new Flow(a, 6);
        for (String s : LatinDay.steps(c)) {
            boolean ok = LatinDay.done(c, s), on = s.equals(step);                      // (not Kit.chip: its tick means chosen, here it means done)
            TextView t = Ui.text(a, (ok ? "✓ " : "") + name(s), 14, on ? Ui.ON_ACC : ok ? Ui.good() : Ui.TEXT);
            t.setTypeface(Ui.medium());
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(Ui.dp(a, 40));
            t.setPadding(Ui.dp(a, 13), 0, Ui.dp(a, 13), 0);
            t.setBackground(Ui.press(on ? Ui.ACCENT : Ui.mix(Ui.CARD, Ui.TEXT, 0.07f), 0, Ui.dp(a, 12)));
            t.setSelected(on);
            t.setOnClickListener(v -> { shown = s; draw(); });
            t.setContentDescription(name(s) + (ok ? ", done" : ""));
            f.addView(t);
        }
        Ui.add(b, f, 12);
        if (step.equals("on")) {
            int to = LatinDay.after(p, n);
            b.addView(bold("This chapter is done", 19, Ui.TEXT));
            result(b, c);
            LatinPage.gap(b, 8);
            b.addView(Ui.primary(a, "Go on to chapter " + LatinForms.roman(to), v -> { LatinPlan.act("chapter", "ch", to); LatinPlan.sync(0, this::redraw); top(); }));
        } else step(b, step, n, c, m);
        Ui.add(page, b, 14);
    }

    private void tick(int n, String step, boolean yes) { LatinPlan.act("step", "ch", n, "step", step, "done", yes); shown = ""; draw(); }

    private void says(LinearLayout b, String title, String... text) {
        b.addView(bold(title, 19, Ui.TEXT));
        for (String s : text) if (s != null && !s.isEmpty()) { TextView t = Ui.text(a, s, 15, Ui.mix(Ui.CARD, Ui.TEXT, 0.85f)); t.setPadding(0, Ui.dp(a, 4), 0, 0); b.addView(t); }
        LatinPage.gap(b, 10);
    }

    private void step(LinearLayout b, String step, int n, Map<String, Object> c, Map<String, Object> m) {
        boolean done = LatinDay.done(c, step), here = !m.isEmpty();
        String r = LatinForms.roman(n), main = null, tick = "Done";
        int words = Json.arr(m.get("words")).size(), studied = num(c, "studied"), about = num(c, "about"), fresh = Json.arr(m.get("new")).size();
        if (!here && !step.equals("read") && !step.equals("grammar")) {
            says(b, name(step), "What this chapter needs comes with the next contact with the PC.");
            b.addView(Ui.primary(a, "Ask the PC", v -> LatinPlan.sync(0, () -> { redraw(); if (LatinDay.more(LatinPlan.pack(), n).isEmpty()) Ui.toast(a, LatinPlan.trouble.isEmpty() ? "It did not come" : LatinPlan.trouble); })));
            return;
        }
        switch (step) {
            case "words":
                if (words == 0 && fresh > 0) { says(b, many(fresh, "new word") + " in this chapter", "You have not studied them yet. Look through them before you read, and learn them in Anki as new cards."); main = "Look through them"; tick = "On to reading"; }
                else {
                    says(b, words == 0 ? "No words are left to ask" : "Go through " + (words == 1 ? "the word" : "the " + words + " words") + " of this chapter", studied == 0 || words == 0 ? "" : "You probably still know about " + about + " of " + studied + ".", words == 0 ? "" : "Say honestly whether you knew each one: that is what makes the count right.");
                    main = words == 0 ? null : "Start"; tick = words == 0 ? "On to reading" : "Skip to reading";
                }
                break;
            case "notes": says(b, "What is new in chapter " + r, "The companion's notes: what happens, new grammar, life in Rome."); main = "Read the notes"; break;
            case "listen": says(b, "Listen to chapter " + r + " first", "Without the text. You need not follow everything: catch who it is about and what happens."); main = "Play the recording"; tick = "I have listened"; break;
            case "again": says(b, "Listen to chapter " + r + " again", "Without the text once more. You know the story now, so try to understand it as you hear it."); main = "Play the recording"; tick = "I have listened"; break;
            case "read": says(b, "Read chapter " + r, "Read it once without stopping, then once more and tap the words you miss. A page or two is enough for a day."); main = "Open the chapter"; tick = "I have read it all"; break;
            case "grammar": says(b, "Look at its grammar", strings(c.get("grammar")).isEmpty() ? "" : "New in this chapter: " + String.join(" · ", strings(c.get("grammar"))) + "."); main = "Open the grammar"; tick = "I know this"; break;
            case "exercises": {
                int[] k = LatinRun.count(Json.arr(m.get("exercises")));
                says(b, "Exercises", k[1] + " of " + many(k[0], "question") + " done" + (k[2] > 0 ? ", " + k[2] + " to try again" : "") + ". You don't have to do them all.");
                main = "Open the exercises"; tick = "I'm done with them";
                break;
            }
            case "story": says(b, "Extra stories", (Json.arr(m.get("stories")).size() == 1 ? "1 story" : Json.arr(m.get("stories")).size() + " stories") + " written for readers who have just finished this chapter. One or two are enough."); main = "Open the stories"; tick = "Done with them"; break;
            case "tell": says(b, "Tell chapter " + r + " in your own words", "Three to five simple Latin sentences, written or spoken. The AI on the PC corrects them."); main = "Tell it"; tick = "Skip it"; break;
            case "test": {
                Map<String, Object> t = Json.obj(c.get("test"));
                if (!t.isEmpty() && !Json.bool(t.get("ok"), false)) {
                    b.addView(bold("Read chapter " + r + " once more", 19, Ui.TEXT));
                    result(b, c);
                    says(b, "", "Read it again with these in mind, then take the check again. The questions change.");
                    Ui.add(b, Kit.textButton(a, "Open the chapter", "Open the chapter in the reader", false, v -> read(n)), 8);
                    main = "Check again"; tick = "Go on anyway";
                } else { says(b, "Check chapter " + r, "10 quick questions about its words and grammar. Then Glossa says whether to go on."); main = "Start the check"; tick = "Skip it"; }
                break;
            }
            default: says(b, name(step), "This step is only on the PC so far.");
        }
        if (main != null) Ui.add(b, Ui.primary(a, main, v -> start(step)), 8);
        if (step.equals("read") && !done) Ui.add(b, Kit.textButton(a, "Enough for today", "Enough for today: on to the three questions", false, v -> { LatinPlan.act("day", "part", "text"); shown = ""; draw(); go(); }), 8);
        b.addView(Kit.textButton(a, done ? "Not done yet" : tick, done ? "Take the tick off this step" : tick, false, v -> tick(n, step, !done)));
    }

    private static List<String> strings(Object o) { List<String> out = new ArrayList<>(); for (Object x : Json.arr(o)) out.add(Json.str(x, "")); return out; }

    private void result(LinearLayout b, Map<String, Object> c) {
        Map<String, Object> t = Json.obj(c.get("test"));
        if (t.isEmpty()) return;
        b.addView(Ui.text(a, "You got " + num(t, "right") + " of " + num(t, "n") + " right.", 15, Ui.TEXT));
        List<String> w = strings(t.get("words")), g = strings(t.get("gram"));
        if (!w.isEmpty()) b.addView(Ui.text(a, "Words to repeat: " + String.join(" · ", w), 15, Ui.TEXT));
        if (!g.isEmpty()) b.addView(Ui.text(a, "Grammar to look at again: " + String.join(" · ", g), 15, Ui.TEXT));
    }

    /** Does the step: its words, notes, recording, text … */
    private void start(String step) {
        int n = LatinPlan.at();
        Map<String, Object> m = LatinDay.more(LatinPlan.pack(), n);
        String r = "Chapter " + LatinForms.roman(n);
        if (m.isEmpty() && !step.equals("read") && !step.equals("grammar")) return;
        switch (step) {
            case "words":
                if (Json.arr(m.get("words")).isEmpty()) LatinText.fresh(a, r, Json.arr(m.get("new")), this::redraw);
                else LatinRun.words(a, r + " · words", Json.arr(m.get("words")), "chapter", end -> { if (end) tick(n, "words", true); else redraw(); });
                break;
            case "notes": LatinText.notes(a, r, m, () -> tick(n, "notes", true)); break;
            case "listen": case "again": LatinText.listen(a, r, LatinPlan.rec(n), LatinPlan.recPath(n), "I have listened", () -> tick(n, step, true)); break;
            case "read": read(n); break;
            case "grammar": LatinPath.chapter(a, n, this::redraw); break;
            case "exercises": LatinRun.exercises(a, n, this::redraw); break;
            case "story": LatinText.stories(a, n, this::redraw); break;
            case "tell": LatinText.tell(a, n, done -> { if (done) tick(n, "tell", true); else redraw(); }); break;
            case "test": quiz("test", n); break;
            default:
        }
    }

    private void read(int n) {
        Map<String, Object> bk = Json.obj(LatinPlan.pack().get("book"));
        List<Object> at = Json.arr(Json.obj(bk.get("at")).get(String.valueOf(n)));
        if (Json.str(bk.get("key"), "").isEmpty()) { Ui.alert(a, "Read", Json.str(LatinPlan.pack().get("part"), "The book") + " is not in the Reader of the PC yet. Add it there under Read → Readers & classics, or read the paper book and tick it off here."); return; }
        LatinText.book(a, Json.str(bk.get("key"), ""), Json.str(LatinPlan.pack().get("part"), "Latin"), at);
    }

    // ---------------------------------------------------------------- the words you know, the pace, all chapters
    private void known(Map<String, Object> p) {
        Map<String, Object> k = Json.obj(p.get("check"));
        int about = num(k, "asked") > 0 ? num(k, "about") : num(p, "about");
        page.addView(Ui.title(a, "Your Latin words"));
        Ui.add(page, Kit.tiles(a, Kit.stat(a, String.valueOf(num(p, "known")), "count as known", true, null), Kit.stat(a, "≈ " + about, "you still know", false, null), Kit.stat(a, String.valueOf(num(p, "studied")), "studied so far", false, null)), 4);
        long at = (long) Json.num(p.get("at"), 0) * 1000;
        if (at > 0) Ui.add(page, Ui.hint(a, "Counted from Anki " + Ui.ago(at) + ". Words you answer here change the count once the PC has them."), 4);
    }

    private void pace(Map<String, Object> p, String next) {
        Map<String, Object> x = Json.obj(p.get("pace"));
        List<Object> all = Json.arr(p.get("paces"));
        if (all.isEmpty() || next.equals("check") || next.equals("done")) return;
        page.addView(Ui.title(a, "Your pace"));
        String[] names = new String[all.size()];
        int on = -1;
        for (int i = 0; i < names.length; i++) {
            double w = Json.num(all.get(i), 1);
            names[i] = w == 0.5 ? "1 in two weeks" : w == Math.rint(w) ? String.valueOf((int) w) : String.valueOf(w);
            if (w == Json.num(x.get("week"), 1)) on = i;
        }
        Ui.add(page, Ui.text(a, "Chapters a week", 13, Ui.DIM), 6);
        Ui.add(page, Kit.chips(a, names, on, i -> { LatinPlan.act("pace", "week", Json.num(all.get(i), 1)); draw(); }), 6);
        String end = Json.str(x.get("end"), "");
        if (!end.isEmpty()) try { Ui.add(page, Ui.text(a, "You finish " + Json.str(p.get("part"), "the book") + " around " + LocalDate.parse(end).format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)) + ".", 15, Ui.TEXT), 4); }
        catch (java.time.DateTimeException ignored) { }
    }

    private void chapters(Map<String, Object> p) {
        List<Object> cs = Json.arr(p.get("chapters"));
        page.addView(Ui.title(a, "Chapters"));
        Ui.add(page, Kit.textButton(a, all ? "Close the list" : "Show all chapters", all ? "Close the list of chapters" : "Show all chapters", false, v -> { all = !all; draw(); }), 8);
        if (!all) return;
        for (Object bk : Json.arr(p.get("books"))) {
            Map<String, Object> k = Json.obj(bk);
            boolean head = false;
            for (Object o : cs) {
                Map<String, Object> c = Json.obj(o);
                int n = num(c, "n");
                if (n < Json.num(k.get("from"), 0) || n > Json.num(k.get("to"), 0)) continue;
                if (!head) { head = true; Ui.add(page, small(Json.str(k.get("name"), ""), Ui.DIM), 6); }
                boolean ok = LatinDay.done(c), now = n == LatinPlan.at();
                TextView no = bold(ok ? "✓" : LatinForms.roman(n), ok ? 18 : 13, ok ? Ui.good() : now ? Ui.ACCENT : Ui.TEXT);
                no.setGravity(Gravity.CENTER);
                no.setBackground(Ui.round(Ui.mix(Ui.CARD, ok ? Ui.good() : now ? Ui.ACCENT : Ui.TEXT, 0.12f), Ui.dp(a, 12)));
                String sub = num(c, "studied") == 0 ? "not studied" : "about " + num(c, "about") + " of " + num(c, "studied") + " words" + (num(c, "due") > 0 ? " · " + num(c, "due") + " due" : "");
                Ui.add(page, Kit.pictureRow(a, Kit.sized(no, 56, 40), Json.str(c.get("title"), "Chapter " + LatinForms.roman(n)), sub, null, v -> {
                    if (n != LatinPlan.at()) { LatinPlan.act("chapter", "ch", n); LatinPlan.sync(0, this::redraw); Ui.toast(a, "You are at chapter " + LatinForms.roman(n) + " now"); }
                    all = false;
                    top();
                }, null), 6);
            }
        }
    }
}
