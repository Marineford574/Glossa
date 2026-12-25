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

import com.batchmine.pocket.core.Dictionaries;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.WordStore;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Worth mining (25 Dec 2026): the common words you still lack, the best first, each with the reason, as on the PC's Words page. The PC works it
 * out from its frequency lists, your cards and the sentences of your videos and books; the phone keeps the last list for when the PC is off.
 */
final class Worth {
    static final class Row {
        final String word; final int rank, n, sources;
        Row(Map<String, Object> m) {
            word = Json.str(m.get("w"), "");
            rank = (int) Json.num(m.get("rank"), 0); n = (int) Json.num(m.get("n"), 0); sources = (int) Json.num(m.get("sources"), 0);
        }

        String why() {
            List<String> out = new ArrayList<>();
            if (n > 0) out.add((n == 1 ? "1 sentence" : n + " sentences") + (sources > 1 ? " in " + sources + " of your videos and books" : " in your videos and books"));
            if (rank > 0) out.add(rank <= 1500 ? "one of the 1,500 most common words (#" + String.format(Locale.ENGLISH, "%,d", rank) + ")" : "number " + String.format(Locale.ENGLISH, "%,d", rank) + " in the language");
            return TextUtils.join(" · ", out);
        }
    }

    private static final int MOST = 500;

    private static File file(String lang) { return new File(App.get().dir("pclists"), "worth_" + lang + ".json"); }

    /** The rows of the PC's answer without the words that got known or a card on the phone since. */
    static List<Row> rows(Map<String, Object> r, WordStore ws) {
        List<Row> out = new ArrayList<>();
        Set<String> saved = new HashSet<>();
        for (Map<String, Object> s : ws.saved()) for (String k : new String[]{"word", "surface"}) saved.add(Json.str(s.get(k), "").toLowerCase(Locale.ROOT));
        for (Object o : Json.arr(r.get("rows"))) {
            Row x = new Row(Json.obj(o));
            String w = x.word.toLowerCase(Locale.ROOT);
            if (!w.isEmpty() && !ws.isKnown(w) && ws.hasNoCard(w) && !saved.contains(w) && out.size() < MOST) out.add(x);
        }
        return out;
    }

    static void open(Activity a, Runnable changed) { new Worth(a, changed); }

    private final Activity a;
    private final App app = App.get();
    private final Runnable changed;
    private final String lang = App.get().lang();
    private final WordStore ws = App.get().store(lang);
    private final Map<String, String> meaning = new HashMap<>();
    private final Set<String> asked = new HashSet<>(), ticked = new LinkedHashSet<>();
    private List<Row> rows = new ArrayList<>();
    private Map<String, Object> answer = new LinkedHashMap<>();
    private final TextView say, save, know;
    private final BaseAdapter list;
    private final Dialog d;

    private Worth(Activity a, Runnable changed) {
        this.a = a; this.changed = changed;
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), Ui.dp(a, 12));
        say = Ui.text(a, "Asking the PC…", 13.5f, Ui.DIM);
        l.addView(say);
        ListView lv = new ListView(a);
        lv.setDivider(null);
        lv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list = new BaseAdapter() {
            @Override public int getCount() { return rows.size(); }
            @Override public Object getItem(int i) { return rows.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup p) { return row(rows.get(i), v); }
        };
        lv.setAdapter(list);
        l.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        Flow acts = new Flow(a, 8);
        acts.setPadding(0, Ui.dp(a, 8), 0, 0);
        save = Kit.textButton(a, "Save for cards", "Save the ticked words for cards, each with a sentence of your videos and books", true, v -> save());
        know = Kit.textButton(a, "I know these", "Mark the ticked words as known", false, v -> known());
        acts.addView(save); acts.addView(know);
        l.addView(acts);
        buttons();
        d = Ui.sheet(a, "Worth mining: " + Lang.name(lang), l, true);
        load();
    }

    private void load() {
        app.bg(() -> {
            Map<String, Object> kept = new LinkedHashMap<>(), r = null;
            String no = "";
            try { kept = Json.obj(Json.parse(new String(Files.readAllBytes(file(lang).toPath()), StandardCharsets.UTF_8))); } catch (IOException | RuntimeException ignored) { }
            if (!kept.isEmpty()) { Map<String, Object> k = kept; app.post(() -> take(k, "")); }           // at once what was there last time, then what is new
            PcLink pc = app.pc();
            if (pc == null) no = "Link the PC first (Settings): it knows which words your videos and books need.";
            else try {
                r = pc.get("/api/missing?lang=" + PcLink.enc(lang), 60000);
                no = Json.str(r.get("error"), "");
                if (no.isEmpty()) Files.write(file(lang).toPath(), Json.write(r).getBytes(StandardCharsets.UTF_8));
            } catch (IOException e) { no = MainActivity.explain(e); }
            boolean had = !kept.isEmpty();
            String why = no;
            Map<String, Object> got = r;
            app.post(() -> {
                if (Ui.gone(a) || !d.isShowing()) return;
                if (why.isEmpty()) take(got, ""); else if (had) take(answer, "The list of the last time. " + why); else say.setText(why);
            });
        });
    }

    private void take(Map<String, Object> r, String note) {
        if (Ui.gone(a) || !d.isShowing()) return;
        answer = r;
        rows = rows(r, ws);
        ticked.retainAll(words());
        say.setText(!note.isEmpty() ? note : rows.isEmpty() ? "None: you have every common word of your videos and books." : "Common words without a card that you do not know yet, the best to learn first. Tap one for its card.");
        list.notifyDataSetChanged();
        buttons();
    }

    private Set<String> words() { Set<String> s = new HashSet<>(); for (Row r : rows) s.add(r.word); return s; }

    private void buttons() {
        int n = ticked.size();
        save.setText(n == 0 ? "Save for cards" : "Save for cards (" + n + ")");
        know.setText(n == 0 ? "I know these" : "I know these (" + n + ")");
        for (TextView b : new TextView[]{save, know}) { b.setEnabled(n > 0); b.setAlpha(n > 0 ? 1f : 0.45f); }
    }

    private View row(Row r, View v) {
        LinearLayout l;
        if (v instanceof LinearLayout) l = (LinearLayout) v;
        else {
            l = Ui.row(a);
            l.setGravity(Gravity.CENTER_VERTICAL);
            CheckBox c = new CheckBox(a);
            c.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
            l.addView(c, new LinearLayout.LayoutParams(Ui.dp(a, 46), Ui.dp(a, 48)));
            LinearLayout t = Ui.col(a);
            t.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 10)));
            t.setPadding(Ui.dp(a, 4), Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 8));
            TextView w = Ui.text(a, "", 17, Ui.TEXT), m = Ui.text(a, "", 14, Ui.TEXT), y = Ui.text(a, "", 13, Ui.DIM);
            w.setTypeface(Ui.medium());
            m.setMaxLines(2);
            m.setEllipsize(TextUtils.TruncateAt.END);
            t.addView(w); t.addView(m); t.addView(y);
            l.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        CheckBox c = (CheckBox) l.getChildAt(0);
        c.setOnCheckedChangeListener(null);
        c.setChecked(ticked.contains(r.word));
        c.setContentDescription("Tick " + r.word);
        c.setOnCheckedChangeListener((b, on) -> { if (on) ticked.add(r.word); else ticked.remove(r.word); buttons(); });
        LinearLayout t = (LinearLayout) l.getChildAt(1);
        String m = meaning.get(r.word);
        ((TextView) t.getChildAt(0)).setText(r.word);
        ((TextView) t.getChildAt(1)).setText(m == null ? "" : m);
        t.getChildAt(1).setVisibility(m == null || m.isEmpty() ? View.GONE : View.VISIBLE);
        ((TextView) t.getChildAt(2)).setText(r.why());
        t.setOnClickListener(x -> card(r));
        if (m == null && asked.add(r.word)) app.bg(() -> { String g = WordList.here(r.word, lang); app.post(() -> { meaning.put(r.word, g); list.notifyDataSetChanged(); }); });
        return l;
    }

    /** Its best line from your videos, else none: the word card then has only the word. */
    private Clips.Clip line(String w) {
        PcLink pc = app.pc();
        if (pc == null || PcBar.reach == PcBar.GONE) return null;
        try {
            Swipe.Item i = Swipe.there(pc, lang, w);
            if (i != null) return i.clip;
            List<Clips.Clip> cs = Clips.pc(Json.arr(pc.get("/api/pocket/search?limit=10&lang=" + PcLink.enc(lang) + "&q=" + PcLink.enc(w), 30000).get("results")));
            return cs.isEmpty() ? null : cs.get(0);
        } catch (IOException e) { return null; }
    }

    private boolean looking;

    private void card(Row r) {
        if (looking) return;
        looking = true;
        CharSequence was = say.getText();
        say.setText("Looking for a line with “" + r.word + "”…");
        app.bg(() -> {
            Clips.Clip c = line(r.word);
            app.post(() -> {
                looking = false;
                if (Ui.gone(a) || !d.isShowing()) return;
                say.setText(was);
                WordSheet.show(a, lang, r.word, c == null ? null : c.card(lang), this::again);
            });
        });
    }

    private void again() { changed.run(); take(answer, ""); }

    private void save() {
        List<Row> rs = new ArrayList<>();
        for (Row r : rows) if (ticked.contains(r.word)) rs.add(r);
        if (rs.isEmpty()) return;
        save.setEnabled(false);
        save.setText("Saving…");
        app.bg(() -> {
            for (int i = rs.size() - 1; i >= 0; i--) {                         // the newest saved word stands first: so they end up in the order of the list
                Row r = rs.get(i);
                Clips.Clip c = line(r.word);
                Dictionaries.Result res = app.dicts.lookup(r.word, lang);
                Map<String, Object> it = new LinkedHashMap<>();
                it.put("word", res.found() ? res.lemma() : r.word);
                it.put("surface", r.word);
                it.put("sentence", c == null ? "" : c.text);
                it.put("source", c == null ? "Worth mining" : c.name);
                it.put("t", System.currentTimeMillis());
                ws.saveWord(it);
            }
            app.post(() -> {
                Ui.toast(a, rs.size() + (rs.size() == 1 ? " word saved" : " words saved") + ": they wait for a card in the Words tab");
                ticked.clear();
                again();
            });
        });
    }

    private void known() {
        Set<String> s = new LinkedHashSet<>();
        for (String w : ticked) s.add(w.toLowerCase(Locale.ROOT));
        if (s.isEmpty()) return;
        ws.markKnown(s);
        ticked.clear();
        again();
        Snack.show(a, s.size() + (s.size() == 1 ? " word marked as known" : " words marked as known"), "Undo", () -> { ws.markUnknown(s); again(); }, null, null);
    }
}
