package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.List;

/** Two versions of a sentence, word by word: what stayed, what went and what came (25 Dec 2026, for "Correct my writing"). */
public final class WordDiff {
    private WordDiff() { }

    /** How: 0 stayed, 1 only in the first, 2 only in the second. */
    public static final class Bit {
        public final int how;
        public final String text;
        Bit(int how, String text) { this.how = how; this.text = text; }
        @Override public String toString() { return (how == 0 ? "" : how == 1 ? "-" : "+") + text; }
    }

    /** Neighbours of one kind are one bit; what went comes before what took its place. Japanese and Chinese go letter by letter. */
    public static List<Bit> of(String a, String b, boolean spaces) {
        String[] x = cut(a, spaces), y = cut(b, spaces);
        int[][] n = new int[x.length + 1][y.length + 1];
        for (int i = x.length - 1; i >= 0; i--) for (int j = y.length - 1; j >= 0; j--) n[i][j] = x[i].equals(y[j]) ? n[i + 1][j + 1] + 1 : Math.max(n[i + 1][j], n[i][j + 1]);
        List<Bit> out = new ArrayList<>();
        StringBuilder same = new StringBuilder(), gone = new StringBuilder(), came = new StringBuilder();
        String gap = spaces ? " " : "";
        for (int i = 0, j = 0; i < x.length || j < y.length; ) {
            if (i < x.length && j < y.length && x[i].equals(y[j])) {
                flush(out, gone, 1); flush(out, came, 2);
                put(same, x[i], gap); i++; j++;
            } else {
                flush(out, same, 0);
                if (j >= y.length || i < x.length && n[i + 1][j] >= n[i][j + 1]) put(gone, x[i++], gap); else put(came, y[j++], gap);
            }
        }
        flush(out, same, 0); flush(out, gone, 1); flush(out, came, 2);
        return out;
    }

    private static String[] cut(String s, boolean spaces) {
        String t = s.trim();
        return t.isEmpty() ? new String[0] : spaces ? t.split("\\s+") : t.split("");
    }

    private static void put(StringBuilder b, String w, String gap) { if (b.length() > 0) b.append(gap); b.append(w); }

    private static void flush(List<Bit> out, StringBuilder b, int how) { if (b.length() == 0) return; out.add(new Bit(how, b.toString())); b.setLength(0); }
}
