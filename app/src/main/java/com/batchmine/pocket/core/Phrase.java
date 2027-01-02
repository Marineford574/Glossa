package com.batchmine.pocket.core;

import java.util.List;

/** Several words at once in the word card (2 Jan 2027): where they stand in the sentence, and the word before or after them. */
public final class Phrase {
    private Phrase() { }

    /** Where SAID stands in TEXT as whole words, {start, end}; of several places the one nearest to NEAR (-1: the first). Null: it is not there. */
    public static int[] find(String text, String said, int near) {
        String t = flat(text), s = flat(said).trim();
        if (s.isEmpty()) return null;
        int best = -1;
        boolean whole = false;
        for (int i = 0; i + s.length() <= t.length(); i++) {
            if (!t.regionMatches(true, i, s, 0, s.length())) continue;
            boolean w = edge(t, i) && edge(t, i + s.length());                    // the whole word rather than a part of a longer one
            if (best < 0 || w && !whole || w == whole && near >= 0 && Math.abs(i - near) < Math.abs(best - near)) { best = i; whole = w; }
        }
        return best < 0 ? null : new int[]{best, best + s.length()};
    }

    /** AT with the word before (DIR -1) or after (1) it, the splitter's words; null: there is none. */
    public static int[] step(String text, int[] at, int dir) {
        List<int[]> ws = Subs.words(text);
        if (dir < 0) { for (int i = ws.size() - 1; i >= 0; i--) if (ws.get(i)[0] < at[0]) return new int[]{ws.get(i)[0], at[1]}; }
        else for (int[] w : ws) if (w[1] > at[1]) return new int[]{at[0], w[1]};
        return null;
    }

    /** From one word to another, whichever comes first. */
    public static int[] between(int[] a, int[] b) { return new int[]{Math.min(a[0], b[0]), Math.max(a[1], b[1])}; }

    /** The line says the sentence to its end: a phrase does not go on behind it. */
    public static boolean ends(String line) { return flat(line).matches(".*[.!?。！？][\\s»«\"”“’)\\]]*"); }

    /** The words as they go into the card: a line break is a space. */
    public static String said(String text, int[] at) { return flat(text).substring(at[0], at[1]).replaceAll(" +", " ").trim(); }

    private static String flat(String s) { return s.replace('\n', ' ').replace('\u2028', ' ').replace('\t', ' '); }

    private static boolean edge(String t, int i) { return i <= 0 || i >= t.length() || !Character.isLetterOrDigit(t.charAt(i - 1)) || !Character.isLetterOrDigit(t.charAt(i)); }
}
