package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Dictionaries;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.ReadHelp;
import com.batchmine.pocket.core.WordStore;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Reader's word list (24 Dec 2026), as on the PC: the words of this chapter or of the whole book you don't know yet, with their meaning, how
 * often they come and how much of the text you would know with them. Ticked ones are saved for cards (each with its best sentence) or marked as
 * known. A tap on a word opens its card, a long press goes to where it stands. The meanings come from the phone's dictionaries, else the PC's.
 */
final class WordList {
    interface Go { void to(int chapter, int paragraph, String word); }

    private static final Map<String, String> MEANINGS = new ConcurrentHashMap<>();        // language|word -> its meaning ("" = asked, none)
    private static final int BLOCK = 16;                                                  // words looked up at a time (what the PC takes at once)

    private final Activity a;
    private final App app = App.get();
    private final String lang;
    private final Book book;
    private final Colourer col;
    private final int chapter;
    private final Go go;
    private final Runnable changed;
    private final List<List<String>> text = new ArrayList<>();
    private final Set<String> ticked = new LinkedHashSet<>();
    private final Set<Integer> asked = new HashSet<>();
    private final Set<String> missing = new HashSet<>();                                  // no meaning on the phone, and the PC did not answer
    private ReadHelp.Words words = new ReadHelp.Words();
    private List<ReadHelp.Row> rows = new ArrayList<>();
    private boolean whole, inOrder;
    private int turn;                                                                     // which count is current: an older one arriving late is dropped
    private TextView sum, saveB, knownB, tickB;
    private BaseAdapter list;
    private Dialog d;

    private WordList(Activity a, String lang, Book book, int chapter, Colourer col, Go go, Runnable changed) {
        this.a = a; this.lang = lang; this.book = book; this.chapter = chapter; this.col = col; this.go = go; this.changed = changed;
        for (Book.Chapter c : book.chapters) text.add(c.paras);
    }

    /** LEARN: opens the words one by one ("Words first"). */
    static void show(Activity a, String lang, Book book, int chapter, Colourer col, Go go, Runnable learn, Runnable changed) {
        new WordList(a, lang, book, chapter, col, go, changed).open(learn);
    }

    private void open(Runnable learn) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), Ui.dp(a, 12));
        if (book.chapters.size() > 1) Ui.add(l, Menu.segments(a, new String[]{"This chapter", "The whole book"}, 0, i -> { whole = i == 1; ticked.clear(); count(); }), 6);
        Ui.add(l, Menu.segments(a, new String[]{"Most frequent first", "As they come"}, 0, i -> { inOrder = i == 1; order(); }), 6);
        sum = Ui.text(a, "Counting…", 13.5f, Ui.DIM);
        Ui.add(l, sum, 6);
        ListView lv = new ListView(a);
        lv.setDivider(null);
        lv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list = new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int i) { return rows.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) { return row(i, v); }
        };
        lv.setAdapter(list);
        l.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        Flow acts = new Flow(a, 8);
        acts.setPadding(0, Ui.dp(a, 8), 0, 0);
        tickB = Kit.textButton(a, "Tick the first 20", "Tick the first 20 words", false, v -> tickSome());
        saveB = Kit.textButton(a, "Save for cards", "Save the ticked words for cards, each with its best sentence", true, v -> save());
        knownB = Kit.textButton(a, "I know these", "Mark the ticked words as known", false, v -> known());
        acts.addView(tickB); acts.addView(saveB); acts.addView(knownB);
        acts.addView(Kit.textButton(a, "Learn them first", "The commonest words one by one", false, v -> { Ui.dismiss(d); learn.run(); }));
        l.addView(acts);
        buttons();
        d = Ui.sheet(a, "Words you don't know yet", l, true);
        count();
    }

    private void count() {
        int q = ++turn;
        sum.setText("Counting…");
        boolean all = whole;
        app.bg(() -> {
            ReadHelp.Words w = ReadHelp.words(text, all ? 0 : chapter, all ? text.size() : chapter + 1, col::state);
            app.post(() -> { if (q == turn) { words = w; order(); } });
        });
    }

    private void order() {
        rows = new ArrayList<>(words.rows);
        if (inOrder) rows.sort((x, y) -> {
            int[] p = x.at.get(0), r = y.at.get(0);
            return p[0] != r[0] ? p[0] - r[0] : p[1] != r[1] ? p[1] - r[1] : p[2] - r[2];
        });
        synchronized (asked) { asked.clear(); }
        sum.setText(summary(words, whole));
        list.notifyDataSetChanged();
        buttons();
    }

    static String summary(ReadHelp.Words w, boolean whole) {
        String here = whole ? "this book" : "this chapter";
        if (w.total == 0) return "There are no words to count here.";
        if (w.rows.isEmpty()) return "You know every word of " + here + ".";
        int n = Math.min(20, w.rows.size());
        return w.rows.size() + (w.rows.size() == 1 ? " new word. " : " new words. ") + "You know " + pc(w.percent(0)) + " of " + here + (n < 2 ? "." : "; with the " + n + " most frequent new ones it would be " + pc(w.percent(n)) + ".")
                + "\nTap a word for its card. Hold it to go to it in the text.";
    }

    private static String pc(double v) { return (v == Math.rint(v) ? String.valueOf((int) v) : String.format(Locale.ROOT, "%.1f", v)) + " %"; }

    private View row(int i, View v) {
        ReadHelp.Row r = rows.get(i);
        LinearLayout l;
        if (v instanceof LinearLayout) l = (LinearLayout) v;
        else {
            l = Ui.row(a);
            l.setGravity(Gravity.CENTER_VERTICAL);
            l.setMinimumHeight(Ui.dp(a, 54));
            CheckBox c = new CheckBox(a);
            c.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
            l.addView(c, new LinearLayout.LayoutParams(Ui.dp(a, 46), Ui.dp(a, 48)));
            LinearLayout t = Ui.col(a);
            t.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 10)));
            t.setPadding(Ui.dp(a, 4), Ui.dp(a, 6), Ui.dp(a, 4), Ui.dp(a, 6));
            TextView w = Ui.text(a, "", 17, Ui.TEXT), g = Ui.text(a, "", 13.5f, Ui.DIM);
            w.setTypeface(Ui.medium());
            g.setMaxLines(2);
            g.setEllipsize(TextUtils.TruncateAt.END);
            t.addView(w); t.addView(g);
            l.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView n = Ui.text(a, "", 13, Ui.DIM);
            n.setPadding(Ui.dp(a, 4), 0, Ui.dp(a, 8), 0);
            l.addView(n);
        }
        CheckBox c = (CheckBox) l.getChildAt(0);
        c.setOnCheckedChangeListener(null);
        c.setChecked(ticked.contains(r.word));
        c.setContentDescription("Tick " + r.word);
        c.setOnCheckedChangeListener((b, on) -> { if (on) ticked.add(r.word); else ticked.remove(r.word); buttons(); });
        LinearLayout t = (LinearLayout) l.getChildAt(1);
        ((TextView) t.getChildAt(0)).setText(r.word);
        String g = MEANINGS.get(lang + "|" + r.word);
        ((TextView) t.getChildAt(1)).setText(g == null ? missing.contains(r.word) ? "not in the phone's dictionaries" : "…" : g.isEmpty() ? "no meaning found" : g);
        ((TextView) l.getChildAt(2)).setText(r.n + "×");
        t.setOnClickListener(x -> card(r));
        t.setOnLongClickListener(x -> { Ui.dismiss(d); go.to(r.at.get(0)[0], r.at.get(0)[1], r.word); return true; });
        if (g == null) meanings(i / BLOCK);
        return l;
    }

    /** The meanings of one block of the list: this phone's dictionaries first, the rest from the PC. */
    private void meanings(int block) {
        synchronized (asked) { if (!asked.add(block)) return; }
        List<String> ws = new ArrayList<>();
        for (int i = block * BLOCK; i < Math.min(rows.size(), (block + 1) * BLOCK); i++) if (!MEANINGS.containsKey(lang + "|" + rows.get(i).word)) ws.add(rows.get(i).word);
        app.bg(() -> {
            List<Object> rest = new ArrayList<>();
            for (String w : ws) {
                String g = here(w, lang);
                if (g.isEmpty()) rest.add(w); else MEANINGS.put(lang + "|" + w, g);
            }
            app.post(() -> list.notifyDataSetChanged());
            if (rest.isEmpty()) return;
            boolean reached = false;
            Map<String, Object> got = new LinkedHashMap<>();
            PcLink pc = app.pc();
            if (pc != null) try {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("lang", lang);
                b.put("words", rest);
                got = Json.obj(pc.post("/api/reader/meanings", b, 60000).get("gloss"));
                reached = true;
            } catch (IOException | RuntimeException ignored) { /* the PC is off: asked again when the list is opened the next time */ }
            Map<String, Object> all = got;
            boolean keep = reached;
            app.post(() -> {
                for (Object w : rest) { String g = Json.str(all.get(w), ""); if (keep) MEANINGS.put(lang + "|" + w, g); else missing.add(String.valueOf(w)); }
                list.notifyDataSetChanged();
            });
        });
    }

    /** The first meanings of a word in the phone's dictionaries, "dimenticare: to forget, to leave behind"; "" when they don't have it. */
    static String here(String w, String lang) {
        Dictionaries.Result r = App.get().dicts.lookup(w, lang);
        if (!r.found()) return "";
        List<String> g = new ArrayList<>();
        for (Dictionaries.Hit h : r.hits) for (String x : h.glosses) if (g.size() < 3 && !x.trim().isEmpty() && !g.contains(x.trim())) g.add(x.trim());
        if (g.isEmpty()) return "";
        String s = TextUtils.join("; ", g);
        return (r.lemma().equalsIgnoreCase(w) ? "" : r.lemma() + ": ") + (s.length() > 160 ? s.substring(0, 158) + "…" : s);
    }

    private void card(ReadHelp.Row r) {
        Cards.Request q = new Cards.Request();
        q.lang = lang;
        q.sentence = ReadHelp.best(r, text, lang, col::state);
        q.title = book.title;
        WordSheet.show(a, lang, r.word, q, () -> { changed.run(); col.forget(); count(); });
    }

    private void buttons() {
        int n = ticked.size();
        saveB.setText(n == 0 ? "Save for cards" : "Save for cards (" + n + ")");
        knownB.setText(n == 0 ? "I know these" : "I know these (" + n + ")");
        for (TextView b : new TextView[]{saveB, knownB}) { b.setEnabled(n > 0); b.setAlpha(n > 0 ? 1f : 0.45f); }
        tickB.setText(n > 0 ? "Untick all" : "Tick the first " + Math.min(20, Math.max(1, rows.size())));
        tickB.setVisibility(rows.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void tickSome() {
        if (!ticked.isEmpty()) ticked.clear();
        else for (ReadHelp.Row r : rows.subList(0, Math.min(20, rows.size()))) ticked.add(r.word);
        list.notifyDataSetChanged();
        buttons();
    }

    private List<ReadHelp.Row> chosen() {
        List<ReadHelp.Row> out = new ArrayList<>();
        for (ReadHelp.Row r : rows) if (ticked.contains(r.word)) out.add(r);
        return out;
    }

    private void save() {
        List<ReadHelp.Row> rs = chosen();
        if (rs.isEmpty()) return;
        saveB.setEnabled(false);
        saveB.setText("Saving…");
        app.bg(() -> {
            WordStore ws = app.store(lang);
            for (int i = rs.size() - 1; i >= 0; i--) {                       // the newest saved word stands first: so they end up in the order of the list
                ReadHelp.Row r = rs.get(i);
                Dictionaries.Result res = app.dicts.lookup(r.word, lang);
                Map<String, Object> it = new LinkedHashMap<>();
                it.put("word", res.found() ? res.lemma() : r.word);
                it.put("surface", r.word);
                it.put("sentence", ReadHelp.best(r, text, lang, col::state));
                it.put("source", book.title);
                it.put("t", System.currentTimeMillis());
                ws.saveWord(it);
            }
            app.post(() -> {
                Ui.toast(a, rs.size() + (rs.size() == 1 ? " word saved" : " words saved") + ": they wait for a card in the Words tab");
                after();
            });
        });
    }

    private void known() {
        Set<String> ws = new LinkedHashSet<>();
        for (ReadHelp.Row r : chosen()) ws.add(r.word.toLowerCase(Locale.ROOT));
        if (ws.isEmpty()) return;
        app.store(lang).markKnown(ws);
        after();
        Ui.dialog(a).setMessage(ws.size() + (ws.size() == 1 ? " word is" : " words are") + " marked as known.")
                .setPositiveButton("OK", null).setNegativeButton("Undo", (x, y) -> { app.store(lang).markUnknown(ws); after(); }).show();
    }

    private void after() {
        ticked.clear();
        col.forget();
        changed.run();
        count();
    }
}
