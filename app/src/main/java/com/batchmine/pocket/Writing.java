package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.ReadHelp;
import com.batchmine.pocket.core.WordDiff;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Correct my writing (25 Dec 2026): a few sentences on something you choose, or on a task that needs the grammar you are learning. The AI of the PC goes
 * through them piece by piece: what it changed is shown word by word, with the reason, and it answers what you wrote. The draft stays when you leave or
 * when the PC is off, and what was corrected is kept to look at again.
 */
final class Writing {
    private Writing() { }

    private static final int MOST = 40;                                      // texts kept
    private static final String[] IDEAS = {"What did you do today?", "Describe the room you are in.", "What did you watch or read last, and what happened in it?", "Plan the next weekend.", "Describe someone you like, without the name.",
            "What did you eat yesterday, and how is it made?", "Tell a day of your childhood.", "What would you change in your town?", "Write to a friend: you cannot come tomorrow. Say why.", "Which habit would you like to have, and why?",
            "Describe the way from your home to the shop.", "What annoys you, and what do you do about it?"};

    private static SharedPreferences sp() { return App.get().prefs(); }

    // ---------------------------------------------------------------- what was written
    private static File file(String lang) { return new File(App.get().dir("words"), "writing_" + lang + ".json"); }        // (in the backups)

    static List<Object> kept(String lang) {
        try { return Json.arr(Json.parse(new String(Files.readAllBytes(file(lang).toPath()), StandardCharsets.UTF_8))); }
        catch (IOException | RuntimeException e) { return new ArrayList<>(); }
    }

    private static void save(String lang, List<Object> l) {
        try { Files.write(file(lang).toPath(), Json.write(l.size() > MOST ? new ArrayList<>(l.subList(0, MOST)) : l).getBytes(StandardCharsets.UTF_8)); }
        catch (IOException e) { App.get().report("your writing was not kept", e); }
    }

    private static boolean spaces(String lang) { return !lang.equals("ja") && !lang.equals("zh"); }

    /** The text in pieces of whole sentences, about 300 letters each: the AI is more careful with little at a time. */
    static List<String> pieces(String text, String lang) {
        List<String> out = new ArrayList<>();
        for (String p : text.split("\\n+")) {
            StringBuilder b = new StringBuilder();
            for (int[] s : ReadHelp.sentences(p, lang)) {
                String one = p.substring(s[0], s[1]).trim();
                if (one.isEmpty()) continue;
                if (b.length() > 0 && b.length() + one.length() > 300) { out.add(b.toString()); b.setLength(0); }
                if (b.length() > 0 && spaces(lang)) b.append(' ');
                b.append(one);
            }
            if (b.length() > 0) out.add(b.toString());
        }
        return out;
    }

    // ---------------------------------------------------------------- the page
    static void open(Activity a) { new Page(a); }

    private static final class Page {
        final Activity a;
        final String lang = App.get().lang(), draft = "write_draft_" + lang;
        final LinearLayout l;
        final EditText in;
        final TextView task, say, count;
        final LinearLayout result, before;
        final View go;
        Dialog d;
        String taskId = "", taskText = "";
        boolean busy;
        int idea = (int) (System.currentTimeMillis() / 86400000L % IDEAS.length);

        Page(Activity a) {
            this.a = a;
            l = Ui.col(a);
            l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 24));
            task = Ui.text(a, "", 18, Ui.TEXT);
            task.setTypeface(Ui.medium());
            Ui.add(l, task, 8);
            LinearLayout row = Ui.row(a);
            row.addView(Kit.textButton(a, "Another idea", "Another idea", false, v -> { idea++; idea(); }));
            if (App.get().pc() != null) {
                TextView t = Kit.textButton(a, "A task with my grammar", "A task that needs the grammar you are learning", false, v -> grammar());
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                p.leftMargin = Ui.dp(a, 8);
                row.addView(t, p);
            }
            Ui.add(l, row, 12);
            in = Ui.input(a, sp().getString(draft, ""), "Write in " + Lang.name(lang) + "…");
            in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            in.setSingleLine(false);
            in.setMinLines(5);
            in.setGravity(Gravity.TOP | Gravity.START);
            in.setTextSize(18);
            in.setLineSpacing(0, 1.2f);
            in.setImeHintLocales(new android.os.LocaleList(java.util.Locale.forLanguageTag(Lang.tag(lang))));
            Ui.add(l, in, 6);
            count = Ui.text(a, "", 12, Ui.DIM);
            count.setGravity(Gravity.END);
            Ui.add(l, count, 6);
            say = Ui.text(a, "", 14, Ui.DIM);
            say.setVisibility(View.GONE);
            Ui.add(l, say, 8);
            go = Ui.primary(a, "Correct it", v -> correct());
            Ui.add(l, go, 16);
            result = Ui.col(a);
            l.addView(result);
            before = Ui.col(a);
            l.addView(before);
            in.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
                @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
                @Override public void afterTextChanged(Editable s) { counted(); }
            });
            counted();
            idea();
            earlier();
            d = Ui.sheet(a, "Correct my writing", Ui.scroll(a, l), true);
            if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            d.setOnDismissListener(x -> sp().edit().putString(draft, in.getText().toString()).apply());
        }

        void counted() {
            String s = in.getText().toString().trim();
            int n = s.isEmpty() ? 0 : spaces(lang) ? s.split("\\s+").length : s.length();
            count.setText(n == 0 ? "" : spaces(lang) ? n + (n == 1 ? " word" : " words") : n + " letters");
        }

        void idea() { taskId = ""; taskText = IDEAS[idea % IDEAS.length]; task.setText(taskText); }

        void tell(String s) { say.setText(s); say.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE); }

        /** A task from the PC's AI for one of the points you are learning. */
        void grammar() {
            if (busy) return;
            busy = true;
            tell("The PC thinks of a task…");
            App.get().bg(() -> {
                Map<String, Object> got = null;
                String err = "The PC had no task. Try again in a moment.";
                try {
                    Map<String, Object> b = new LinkedHashMap<>();
                    b.put("lang", lang);
                    List<Object> t = Json.arr(App.get().pc().post("/api/grammar/write", b, 120000).get("tasks"));
                    if (!t.isEmpty()) got = Json.obj(t.get(0));
                } catch (IOException | RuntimeException e) { err = MainActivity.explain(e); }
                Map<String, Object> x = got;
                String why = err;
                App.get().post(() -> {
                    busy = false;
                    if (x == null) { tell(why); return; }
                    tell("For: " + Json.str(x.get("name"), ""));
                    taskId = Json.str(x.get("id"), ""); taskText = Json.str(x.get("task"), "");
                    task.setText(taskText);
                });
            });
        }

        void correct() {
            String text = in.getText().toString().trim();
            if (busy) return;
            if (text.isEmpty()) { Ui.toast(a, "Write something first"); return; }
            PcLink pc = App.get().pc();
            sp().edit().putString(draft, text).apply();
            if (pc == null) { tell("The AI that corrects runs on the PC: link it in Settings. What you wrote stays here."); return; }
            busy = true;
            go.setAlpha(0.4f);
            in.setEnabled(false);
            result.removeAllViews();
            List<String> ps = taskId.isEmpty() ? pieces(text, lang) : java.util.Collections.singletonList(text);
            String about = taskText, id = taskId;
            tell("The PC reads it" + (ps.size() > 1 ? ", part 1 of " + ps.size() : "") + "…");
            App.get().bg(() -> {
                List<Object> done = new ArrayList<>();
                String err = "";
                for (int k = 0; k < ps.size() && err.isEmpty(); k++) {
                    int at = k;
                    if (k > 0) App.get().post(() -> tell("The PC reads it, part " + (at + 1) + " of " + ps.size() + "…"));
                    try {
                        Map<String, Object> r = one(pc, lang, about, id, ps.get(k), k == ps.size() - 1);
                        done.add(r);
                        App.get().post(() -> { if (d.isShowing()) piece(result, r); });
                    } catch (PcLink.Missing e) { err = "The PC needs a newer Glossa for this."; }
                    catch (IOException | RuntimeException e) { err = MainActivity.explain(e); }
                }
                String why = err;
                if (err.isEmpty()) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("t", (double) System.currentTimeMillis()); m.put("task", about); m.put("parts", done);
                    List<Object> all = kept(lang);
                    all.add(0, m);
                    save(lang, all);
                    sp().edit().remove(draft).apply();
                }
                App.get().post(() -> {
                    busy = false;
                    go.setAlpha(1f);
                    in.setEnabled(true);
                    int bad = 0;
                    for (Object o : done) if (!Json.str(Json.obj(o).get("better"), "").isEmpty()) bad++;
                    tell(!why.isEmpty() ? why + " What you wrote stays here." : bad == 0 ? "All of it is right." : "");
                    if (why.isEmpty()) { in.setText(""); earlier(); }
                });
            });
        }

        void earlier() {
            before.removeAllViews();
            List<Object> all = kept(lang);
            if (all.isEmpty()) return;
            before.addView(new View(a), new LinearLayout.LayoutParams(1, Ui.dp(a, 10)));
            before.addView(Ui.title(a, "What you wrote before"));
            for (int k = 0; k < Math.min(all.size(), 12); k++) {
                Map<String, Object> m = Json.obj(all.get(k));
                List<Object> ps = Json.arr(m.get("parts"));
                int bad = 0;
                for (Object o : ps) if (!Json.str(Json.obj(o).get("better"), "").isEmpty()) bad++;
                String first = ps.isEmpty() ? "" : Json.str(Json.obj(ps.get(0)).get("yours"), "");
                Ui.add(before, Ui.item(a, first.length() > 70 ? first.substring(0, 68) + "…" : first, Ui.ago((long) Json.num(m.get("t"), 0)) + " · " + (bad == 0 ? "all right" : "corrected"), v -> {
                    LinearLayout x = Ui.col(a);
                    x.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 24));
                    Ui.add(x, Ui.text(a, Json.str(m.get("task"), ""), 15, Ui.DIM), 12);
                    for (Object o : ps) piece(x, Json.obj(o));
                    Dialog[] e = new Dialog[1];
                    x.addView(Kit.textButton(a, "Delete this text", "Delete this text", false, w -> { List<Object> rest = kept(lang); rest.removeIf(o -> Json.num(Json.obj(o).get("t"), 0) == Json.num(m.get("t"), 1)); save(lang, rest); Ui.dismiss(e[0]); earlier(); }));
                    e[0] = Ui.sheet(a, "What you wrote", Ui.scroll(a, x), true);
                }), 6);
            }
        }

        /** One piece: yours with what was changed in it, the reasons, and the answer to it. */
        void piece(LinearLayout to, Map<String, Object> r) {
            String mine = Json.str(r.get("yours"), ""), better = Json.str(r.get("better"), "");
            LinearLayout c = Ui.card(a);
            TextView h = Ui.text(a, better.isEmpty() ? "Right" : "Better like this", 13, better.isEmpty() ? Ui.good() : Ui.ACCENT);
            h.setTypeface(Ui.medium());
            Ui.add(c, h, 6);
            TextView t = Ui.text(a, better.isEmpty() ? mine : marked(mine, better, spaces(lang)), 18, Ui.TEXT);
            t.setLineSpacing(0, 1.25f);
            t.setTextIsSelectable(true);
            if (!better.isEmpty()) t.setContentDescription("You wrote: " + mine + " Better: " + better);
            c.addView(t);
            for (Object o : Json.arr(r.get("notes"))) {
                LinearLayout n = Ui.row(a);
                n.addView(Ui.text(a, "•", 15, Ui.DIM), new LinearLayout.LayoutParams(Ui.dp(a, 16), ViewGroup.LayoutParams.WRAP_CONTENT));
                n.addView(Ui.text(a, Drill.rich(Json.str(o, "")), 15, Ui.TEXT), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                n.setPadding(0, Ui.dp(a, 8), 0, 0);
                c.addView(n);
            }
            Ui.add(to, c, 8);
            String answer = Json.str(r.get("reply"), "");
            if (!answer.isEmpty()) {
                TextView q = Ui.text(a, answer, 16, Ui.onTonal());
                q.setTextIsSelectable(true);
                q.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 10));
                q.setBackground(Ui.round(Ui.tonal(), Ui.dp(a, 16)));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                p.rightMargin = Ui.dp(a, 32);
                p.bottomMargin = Ui.dp(a, 12);
                to.addView(q, p);
            }
        }
    }

    /** Struck through and red: yours; bold and green: in its place. */
    static CharSequence marked(String mine, String better, boolean spaces) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        for (WordDiff.Bit b : WordDiff.of(mine, better, spaces)) {
            if (s.length() > 0 && spaces) s.append(' ');
            int from = s.length();
            s.append(b.text);
            if (b.how == 1) { s.setSpan(new StrikethroughSpan(), from, s.length(), 0); s.setSpan(new ForegroundColorSpan(Ui.LIGHT ? 0xFFB3261E : 0xFFF2847B), from, s.length(), 0); }
            if (b.how == 2) { s.setSpan(new StyleSpan(Typeface.BOLD), from, s.length(), 0); s.setSpan(new ForegroundColorSpan(Ui.good()), from, s.length(), 0); }
        }
        return s;
    }

    /** One piece through the PC: {yours, better ("" = right), notes, reply}. A task for a grammar point is judged on that point too. */
    static Map<String, Object> one(PcLink pc, String lang, String task, String id, String text, boolean last) throws IOException {
        Map<String, Object> b = new LinkedHashMap<>(), out = new LinkedHashMap<>(), r;
        b.put("lang", lang);
        out.put("yours", text);
        if (!id.isEmpty()) {
            b.put("id", id); b.put("task", task); b.put("answer", text);
            r = pc.post("/api/grammar/write/check", b, 120000);
            List<Object> notes = new ArrayList<>(Json.arr(r.get("notes")));
            if (!Json.bool(r.get("used"), true)) notes.add(0, "The grammar this task is for is not in it.");
            String c = Json.str(r.get("corrected"), "").trim();
            out.put("better", c.equals(text.replaceAll("\\s+", " ")) ? "" : c); out.put("notes", notes);
            return out;
        }
        List<Object> talk = new ArrayList<>();
        for (String[] x : new String[][]{{"ai", task}, {"me", text}}) { Map<String, Object> m = new LinkedHashMap<>(); m.put("role", x[0]); m.put("text", x[1]); talk.add(m); }
        b.put("kind", "chapter"); b.put("history", talk);
        b.put("text", "(The learner did not read a text this time. They write freely, in their own words, about this: " + task + " Correct every mistake in what they wrote, also small ones, and keep their meaning.)");
        r = pc.post("/api/speak/turn", b, 180000);
        out.put("better", Json.str(r.get("corrected"), "").trim()); out.put("notes", Json.arr(r.get("notes")));
        if (last) out.put("reply", Json.str(r.get("reply"), ""));
        return out;
    }
}
