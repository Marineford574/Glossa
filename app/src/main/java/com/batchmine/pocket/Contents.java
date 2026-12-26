package com.batchmine.pocket;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Toc;
import com.batchmine.pocket.core.WordCount;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** The table of contents of a book (26 Dec 2026): parts and books as headings, the chapters with their names and how many words each has. In the Reader and on the book's page. */
final class Contents {
    private Contents() { }

    interface Go { void to(int chapter); }
    /** What stands under the words of chapter K (how hard it is), or null. */
    interface Note { View of(int k); }

    /** The rows go into L; the one of chapter NOW (-1 = none) is returned, to scroll there. */
    static View rows(Activity a, LinearLayout l, Book b, int now, WordCount wc, Note note, Go go) {
        View cur = null;
        for (int i = 0; i < b.chapters.size(); i++) {
            final int k = i;
            Book.Chapter c = b.chapters.get(i);
            headings(a, l, b, i, v -> go.to(k));
            boolean here = i == now, part = Toc.isPart(c.title);
            LinearLayout r = Ui.row(a);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(Ui.dp(a, 48));
            r.setPadding(Ui.dp(a, 12), Ui.dp(a, part ? 18 : 10), Ui.dp(a, 12), Ui.dp(a, 10));
            r.setBackground(Ui.press(here ? Ui.mix(Ui.BG, Ui.ACCENT, 0.16f) : 0x00000000, 0, Ui.dp(a, Ui.RS)));
            TextView t = Ui.text(a, c.title, part ? 14 : 15, here ? Ui.ACCENT : part ? Ui.DIM : Ui.TEXT);
            if (here || part) t.setTypeface(Ui.bold());
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout end = Ui.col(a);
            end.setGravity(Gravity.END);
            end.setPadding(Ui.dp(a, 12), 0, 0, 0);
            if (!part && !words(wc, k).isEmpty()) end.addView(Ui.text(a, words(wc, k), 12, Ui.DIM));
            View n = part || note == null ? null : note.of(k);
            if (n != null) end.addView(n, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (end.getChildCount() > 0) r.addView(end);
            r.setOnClickListener(v -> go.to(k));
            l.addView(r);
            if (here) cur = r;
        }
        return cur;
    }

    /** The parts and books that begin with chapter K; a line where the count starts again without one. */
    static void headings(Activity a, LinearLayout l, Book b, int k, View.OnClickListener tap) {
        Book.Chapter c = b.chapters.get(k);
        for (int i = 0; i < c.over.size(); i++) {
            TextView h = Ui.text(a, c.over.get(i), 14, Ui.DIM);
            h.setTypeface(Ui.bold());
            h.setPadding(Ui.dp(a, 12), Ui.dp(a, i == 0 ? 20 : 4), Ui.dp(a, 12), Ui.dp(a, 6));
            h.setOnClickListener(tap);
            l.addView(h);
        }
        if (!c.gap) return;
        View line = new View(a);
        line.setBackgroundColor(Ui.mix(Ui.BG, Ui.TEXT, 0.16f));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(a, 1)));
        p.setMargins(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        l.addView(line, p);
    }

    static String words(WordCount w, int chapter) { return w == null || w.chapter(chapter) == 0 ? "" : say(w.chapter(chapter)); }

    static String say(int n) { return WordCount.say(n) + (n == 1 ? " word" : " words"); }

    // ---------------------------------------------------------------- the counts, kept while the app runs
    private static final Map<String, Object[]> kept = new ConcurrentHashMap<>();

    private static String stamp(Book b, String lang) { return lang + b.chapters.size() + ":" + b.paraCount() + ("ja".equals(lang) && com.batchmine.pocket.core.Ja.LISTED == null ? "-" : ""); }

    /** Off the screen's thread: a long novel takes a second. */
    static WordCount count(Book b, String lang) {
        Object[] k = kept.get(b.id);
        String now = stamp(b, lang);
        if (k != null && now.equals(k[0])) return (WordCount) k[1];
        WordCount w = WordCount.of(b, lang);
        kept.put(b.id, new Object[]{now, w});
        return w;
    }
}
