package com.batchmine.pocket;

import android.app.Activity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Cousins;
import com.batchmine.pocket.core.Dictionaries;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.WordStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * "You know this from Croatian" (25 Dec 2026): the words you know in your other languages that look like the one on the card. Only what this phone
 * knows is used, so it works with the PC off. When the dictionaries of both have English meanings and these agree, it says so; else that the two
 * only look alike.
 */
final class Related {
    private Related() { }

    static final class Row {
        final String lang, word;
        final boolean sure;
        final double like;
        Row(String lang, String word, boolean sure, double like) { this.lang = lang; this.word = word; this.sure = sure; this.like = like; }
        String says() { return (sure ? "You know this from " : "Looks like ") + Lang.name(lang) + ": " + word; }
    }

    private static final Map<String, Object[]> INDEX = new HashMap<>();          // language -> {which words, Cousins}

    private static synchronized Cousins index(String lang) {
        WordStore ws = App.get().store(lang);
        java.util.Set<String> known = ws.knownWords();
        Object[] have = INDEX.get(lang);
        String now = known.size() + "/" + known.hashCode();                       // (26 Dec 2026: only how many: one word for another went unseen)
        if (have == null || !now.equals(have[0])) INDEX.put(lang, have = new Object[]{now, new Cousins(known)});
        return (Cousins) have[1];
    }

    static boolean on() { return App.get().prefs().getBoolean("related_on", true); }

    /** The words like WORD in the other languages used here, the surest first. Off the screen's thread. */
    static List<Row> of(String lang, String word, Dictionaries.Result r) {
        App app = App.get();
        List<Row> out = new ArrayList<>();
        String en = english(r, lang);
        for (String l : app.usedLangs()) {
            if (l.equals(lang) || l.equals("ja") || l.equals("zh") || l.equals("ko")) continue;
            Row best = null;
            for (Cousins.Cousin c : index(l).of(word, 4)) {
                boolean same = !en.isEmpty() && Cousins.same(en, english(app.dicts.lookup(c.word, l), l));
                if (best == null || same && !best.sure) best = new Row(l, c.word, same, c.like);
            }
            if (best != null && (best.sure || best.like >= 0.85)) out.add(best);
        }
        out.sort((x, y) -> x.sure != y.sure ? (x.sure ? -1 : 1) : Double.compare(y.like, x.like));
        return out.size() > 3 ? new ArrayList<>(out.subList(0, 3)) : out;
    }

    /** The English meanings among the entries of R. */
    private static String english(Dictionaries.Result r, String lang) {
        StringBuilder b = new StringBuilder();
        if (r != null) for (Dictionaries.Hit h : r.hits) if (WordSheet.glossLang(h.dict, lang).equals("en") && b.length() < 400) for (String g : h.glosses) b.append(g).append(' ');
        return b.toString();
    }

    /** Adds them to the row of chips under the word, as long as the card still shows it. */
    static void chips(Activity a, LinearLayout row, String lang, String word, Dictionaries.Result r, PopInfo.Still still) {
        if (!on()) return;
        App app = App.get();
        app.bg(() -> {
            List<Row> rs = of(lang, word, r);
            if (rs.isEmpty()) return;
            app.post(() -> {
                if (!still.on() || Ui.gone(a)) return;
                for (Row x : rs) {
                    TextView t = Ui.text(a, x.says(), 12, x.sure ? Ui.onTonal() : Ui.TEXT);
                    t.setBackground(Ui.press(x.sure ? Ui.tonal() : Ui.mix(Ui.BG, Ui.TEXT, 0.11f), 0, Ui.dp(a, 10)));
                    t.setPadding(Ui.dp(a, 10), Ui.dp(a, 4), Ui.dp(a, 10), Ui.dp(a, 4));
                    t.setContentDescription(x.says() + (x.sure ? "" : ". The meaning can be another one"));
                    t.setOnClickListener(v -> WordSheet.show(a, x.lang, x.word, null, null));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.rightMargin = Ui.dp(a, 6);
                    row.addView(t, lp);
                }
            });
        });
    }
}
