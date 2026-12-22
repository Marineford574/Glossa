package com.batchmine.pocket;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Subs;
import com.batchmine.pocket.core.Syllables;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A stanza learned by heart (22 Dec 2026), as on the PC (mine_gui_verse.js): more of its words are hidden with each step, a tap on a gap
 * shows the word. Also the syllables of each line, the stanza read aloud, and which stanzas you know.
 */
final class ByHeart {
    private static final String[] STEPS = {"All", "Some", "Few", "Letters", "None"};
    private static final String[] WHAT = {"Read it a few times, aloud.", "Every third word is hidden. Say the line with it; tap a gap to see the word.",
            "Two of three words are hidden.", "Only the first letter of each word is left.", "Every word is hidden. Say it, then tap to check."};

    private final Reader a;
    private final Book book;
    private final int chapter;
    private final List<String> paras;
    private final Consumer<String> say;
    private final Runnable changed;
    private final SharedPreferences sp = App.get().prefs();
    private final Set<Integer> shown = new HashSet<>();        // the hidden words you tapped
    private int p, step;
    private boolean whole, count;
    private Dialog dialog;
    private TextView head, hint, text;
    private android.widget.Button known;
    private View before, after;

    private ByHeart(Reader a, Book book, int chapter, int p, Consumer<String> say, Runnable changed) {
        this.a = a; this.book = book; this.chapter = chapter; this.p = p; this.say = say; this.changed = changed;
        paras = book.chapters.get(chapter).paras;
    }

    static boolean verse(String para) { return para.indexOf('\n') >= 0; }

    static void show(Reader a, Book book, int chapter, int p, Consumer<String> say, Runnable changed) { new ByHeart(a, book, chapter, p, say, changed).build(); }

    // ---------------------------------------------------------------- what you know by heart
    private static Set<String> all(String book) { return App.get().prefs().getStringSet("byheart_" + book, new HashSet<>()); }

    static boolean knows(String book, int chapter, int p) { return all(book).contains(chapter + ":" + p); }

    private void mark(boolean on) {
        Set<String> s = new HashSet<>(all(book.id));
        for (int k : range()) if (on) s.add(chapter + ":" + k); else s.remove(chapter + ":" + k);
        sp.edit().putStringSet("byheart_" + book.id, s).apply();
        changed.run();
    }

    private boolean known() {
        for (int k : range()) if (!knows(book.id, chapter, k)) return false;
        return true;
    }

    /** The paragraphs being learned: one stanza, or every stanza of the poem. */
    private List<Integer> range() {
        List<Integer> r = new ArrayList<>();
        if (!whole) r.add(p);
        else for (int k = 0; k < paras.size(); k++) if (verse(paras.get(k))) r.add(k);
        return r;
    }

    private int stanza(int from, int dir) {
        for (int k = from + dir; k >= 0 && k < paras.size(); k += dir) if (verse(paras.get(k))) return k;
        return -1;
    }

    // ---------------------------------------------------------------- the sheet
    private void build() {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), Ui.dp(a, 24));
        Ui.add(l, Menu.segments(a, STEPS, 0, i -> { step = i; shown.clear(); draw(); }), 8);
        hint = Ui.hint(a, "");
        Ui.add(l, hint, 14);
        text = Ui.text(a, "", 21, Ui.TEXT);
        text.setTypeface(android.graphics.Typeface.SERIF);
        text.setLineSpacing(0, 1.45f);
        text.setMovementMethod(LinkMovementMethod.getInstance());
        text.setHighlightColor(0x00000000);
        Ui.add(l, text, 18);
        LinearLayout nav = Ui.row(a);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        before = Ui.small(a, "‹", v -> to(stanza(p, -1)));
        before.setContentDescription("The stanza before");
        after = Ui.small(a, "›", v -> to(stanza(p, 1)));
        after.setContentDescription("The next stanza");
        head = Ui.text(a, "", 13.5f, Ui.DIM);
        head.setGravity(Gravity.CENTER);
        nav.addView(before);
        nav.addView(head, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        nav.addView(after);
        if (verse(paras.get(p))) Ui.add(l, nav, 12);
        known = Ui.primary(a, "", v -> { mark(!known()); draw(); });
        Ui.add(l, Ui.buttons(a, Ui.button(a, "Hear it", v -> {
            StringBuilder b = new StringBuilder();
            for (int k : range()) b.append(paras.get(k)).append("\n");
            say.accept(b.toString());
        }), known), 12);
        LinearLayout g = Ui.group(a);
        if (stanza(-1, 1) != stanza(paras.size(), -1)) Ui.switchRow(g, "The whole poem", "All its stanzas at once.", false, (b, on) -> { whole = on; shown.clear(); draw(); });
        Ui.switchRow(g, "Syllables", "How many each line has, about: the way to hear the metre.", false, (b, on) -> { count = on; draw(); });
        l.addView(g);
        draw();
        dialog = Ui.sheet(a, "Learn by heart", Ui.scroll(a, l), true);
    }

    private void to(int k) {
        if (k < 0) return;
        p = k;
        shown.clear();
        draw();
    }

    private void draw() {
        hint.setText(WHAT[step]);
        SpannableStringBuilder s = new SpannableStringBuilder();
        int w = 0;
        for (int k : range()) {
            if (s.length() > 0) s.append("\n\n");
            for (String line : paras.get(k).split("\n")) {
                if (s.length() > 0 && s.charAt(s.length() - 1) != '\n') s.append("\n");
                w = line(s, line, w);
            }
        }
        text.setText(s);
        int n = 0, i = 0;
        for (int k = 0; k < paras.size(); k++) if (verse(paras.get(k))) { n++; if (k <= p) i = n; }
        head.setText(whole ? n + " stanzas" : "Stanza " + i + " of " + n);
        int b = whole ? -1 : stanza(p, -1), c = whole ? -1 : stanza(p, 1);
        before.setEnabled(b >= 0); before.setAlpha(b >= 0 ? 1f : 0.35f);
        after.setEnabled(c >= 0); after.setAlpha(c >= 0 ? 1f : 0.35f);
        known.setText(known() ? "✓ You know it" : "I know it");
    }

    /** Adds one line, its words hidden as the step says; W counts the words so far. */
    private int line(SpannableStringBuilder s, String line, int w) {
        int done = 0;
        for (int[] x : Subs.words(line)) {
            s.append(line, done, x[0]);
            done = x[1];
            String word = line.substring(x[0], x[1]);
            int n = w++;
            boolean hide = step == 1 ? n % 3 == 1 : step == 2 ? n % 3 != 0 : step >= 3;
            if (!hide || shown.contains(n)) {
                int at = s.length();
                s.append(word);
                if (hide) s.setSpan(new ForegroundColorSpan(Ui.ACCENT), at, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                continue;
            }
            int at = s.length();
            s.append(step == 3 ? word.substring(0, word.offsetByCodePoints(0, 1)) + "…" : word);
            s.setSpan(new Gap(n, step != 3), at, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        s.append(line, done, line.length());
        int syl = count ? Syllables.of(line, book.lang.isEmpty() ? App.get().lang() : book.lang) : 0;
        if (syl > 0) {
            int at = s.length();
            s.append("   ").append(String.valueOf(syl));
            s.setSpan(new RelativeSizeSpan(0.62f), at, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new ForegroundColorSpan(Ui.DIM), at, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return w;
    }

    /** A hidden word, as wide as the word itself; a tap shows it. */
    private final class Gap extends ClickableSpan {
        final int n;
        final boolean blank;

        Gap(int n, boolean blank) { this.n = n; this.blank = blank; }

        @Override public void onClick(View v) { shown.add(n); draw(); }

        @Override public void updateDrawState(TextPaint t) {
            t.setUnderlineText(false);
            if (blank) { t.setColor(0x00000000); t.bgColor = Ui.mix(Ui.BG, Ui.TEXT, 0.14f); }
            else t.setColor(Ui.mix(Ui.BG, Ui.TEXT, 0.6f));
        }
    }
}
