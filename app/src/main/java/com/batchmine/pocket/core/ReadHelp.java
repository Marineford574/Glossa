package com.batchmine.pocket.core;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the Reader's help needs to know about a text: where its sentences are, and which words of it you don't know yet (the PC's word list). */
public final class ReadHelp {
    private ReadHelp() { }

    private static final Pattern LETTER = Pattern.compile("[\\p{L}\\p{N}]"), DOTS = Pattern.compile("…[»”\"')]*\\s+(?=[\\p{Lu}«„“\"—–-])");
    /** Titles that end in a full stop without ending the sentence. */
    private static final Set<String> TITLES = new HashSet<>(Arrays.asList(("dr prof sig sigg sigra dott ing avv sr sra srta mr mrs ms mme mlle hr fr nr st bzw vgl ca проф св стр гр тов ул им").split(" ")));

    /** The sentences of TEXT as {from, to}, spaces around them left out. The line ends of a poem do not end a sentence. */
    public static List<int[]> sentences(String text, String lang) {
        String t = text.replace('\n', ' ').replace('\u2028', ' ');
        BreakIterator it = BreakIterator.getSentenceInstance(new Locale(lang));
        it.setText(t);
        TreeSet<Integer> ends = new TreeSet<>();
        for (int b = it.first(); b != BreakIterator.DONE; b = it.next()) ends.add(b);
        for (Matcher m = DOTS.matcher(t); m.find(); ) ends.add(m.end());               // "Он ушёл… Она осталась": not an end for BreakIterator
        List<int[]> out = new ArrayList<>();
        int a = 0;
        for (int b : ends) {
            int x = a, y = b;
            a = b;
            while (x < y && Character.isWhitespace(t.charAt(x))) x++;
            while (y > x && Character.isWhitespace(t.charAt(y - 1))) y--;
            if (x >= y) continue;
            int[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && (title(t, last[1]) || !LETTER.matcher(t.substring(x, y)).find())) last[1] = y;      // "Dr. Rossi", or only a closing quote
            else out.add(new int[]{x, y});
        }
        return out;
    }

    /** What ends at END is an initial or a title ("A.", "Dr."), not the last word of a sentence. */
    private static boolean title(String t, int end) {
        if (t.charAt(end - 1) != '.') return false;
        int a = end - 1;
        while (a > 0 && Character.isLetter(t.charAt(a - 1))) a--;
        return end - 1 - a == 1 && Character.isUpperCase(t.charAt(a)) || TITLES.contains(t.substring(a, end - 1).toLowerCase(Locale.ROOT));
    }

    // ---------------------------------------------------------------- the word list
    /** One word you don't know yet: as it first stands, how often it comes, and where ({chapter, paragraph, from}). */
    public static final class Row {
        public final String word;
        public int n;
        public final List<int[]> at = new ArrayList<>();
        Row(String word) { this.word = word; }
    }

    public static final class Words {
        public final List<Row> rows = new ArrayList<>();
        /** Running words counted, and those of them you know. */
        public int total, known;

        /** How much of the text (0 to 100) you know when the N most frequent new words are learned too. */
        public double percent(int n) {
            int k = known;
            for (int i = 0; i < Math.min(n, rows.size()); i++) k += rows.get(i).n;
            return total == 0 ? 100 : Math.round(1000.0 * k / total) / 10.0;
        }
    }

    /** The new words of chapters FROM..TO (TO not included), the most frequent first. STATE says what you know of a word ("u" and "e": new). */
    public static Words words(List<List<String>> chapters, int from, int to, Function<String, String> state) {
        Words w = new Words();
        Map<String, Row> by = new LinkedHashMap<>();
        Map<String, Boolean> fresh = new HashMap<>();
        for (int c = from; c < to; c++) for (int p = 0; p < chapters.get(c).size(); p++) {
            String text = chapters.get(c).get(p);
            for (int[] x : Subs.words(text)) {
                String s = text.substring(x[0], x[1]);
                if (s.length() < 2 && !Ja.isJa(s) || Character.isDigit(s.charAt(0))) continue;
                w.total++;
                if (!fresh.computeIfAbsent(s, q -> isNew(state.apply(q)))) { w.known++; continue; }
                Row r = by.computeIfAbsent(s.toLowerCase(Locale.ROOT), q -> new Row(s));
                r.n++;
                if (r.at.size() < 40) r.at.add(new int[]{c, p, x[0]});
            }
        }
        w.rows.addAll(by.values());
        w.rows.sort((a, b) -> b.n - a.n);
        return w;
    }

    private static boolean isNew(String state) { return "u".equals(state) || "e".equals(state); }

    /** The sentence to learn R in: whole, not too long, with few other new words. */
    public static String best(Row r, List<List<String>> chapters, String lang, Function<String, String> state) {
        String best = null;
        double least = 0;
        for (int[] at : r.at) {
            String text = chapters.get(at[0]).get(at[1]);
            for (int[] s : sentences(text, lang)) {
                if (at[2] < s[0] || at[2] >= s[1]) continue;
                String one = text.substring(s[0], s[1]);
                int len = one.length(), others = 0;
                for (int[] x : Subs.words(one)) if (isNew(state.apply(one.substring(x[0], x[1])))) others++;
                double bad = others * 10 + (len < 25 ? 25 - len : len > 160 ? (len - 160) / 4.0 : 0);
                if (best == null || bad < least) { best = one; least = bad; }
                break;
            }
            if (best != null && least <= 10) break;                 // it cannot get better: only this word is new
        }
        if (best == null) { best = chapters.get(r.at.get(0)[0]).get(r.at.get(0)[1]); if (best.length() > 400) best = best.substring(0, 400); }
        return best.replace("\n", " / ");
    }
}
