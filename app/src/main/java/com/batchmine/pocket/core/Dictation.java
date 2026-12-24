package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.List;

/** Compares what was written down (or said) with the line that was heard, word by word (24 Dec 2026). */
public final class Dictation {
    private Dictation() { }

    /** RIGHT; ACCENT: only an accent, ß/ss; NEAR: the word, but its ending or a letter is wrong, or it was written apart; WRONG: another word; MISSING; EXTRA: not in the line. */
    public enum Kind { RIGHT, ACCENT, NEAR, WRONG, MISSING, EXTRA }

    public static final class Piece {
        public final Kind kind;
        public final int from, to;                          // where it stands in the line (EXTRA: -1)
        public final String said;
        Piece(Kind kind, int from, int to, String said) { this.kind = kind; this.from = from; this.to = to; this.said = said; }
    }

    /** What is really said in a subtitle: no [door creaks], no notes, no dashes or names in front ("ANNA: "). */
    public static String spoken(String line) {
        String s = line.replaceAll("<[^>]*>", "").replace('\n', ' ').replaceAll("\\[[^\\]]*\\]|\\([^)]*\\)|（[^）]*）|\\{[^}]*\\}", " ").replaceAll("[♪♫#*]+", " ");
        s = s.replaceAll("(?U)(?:^|(?<=[.!?…] ))\\s*[-–—]\\s*", " ").replaceAll("^\\s*\\p{Lu}[\\p{Lu} .]{1,20}:\\s+", "");
        return s.replaceAll("\\s+", " ").trim();
    }

    /** Whether a line is good for it: MOST words at most, and not only a name or a cry. */
    public static boolean good(String line, int most) {
        int n = words(line).size();
        return n >= 3 && n <= most;
    }

    /** The words that are asked for: a number in figures is not (nobody can hear how it is written). */
    static List<int[]> words(String s) {
        List<int[]> out = new ArrayList<>();
        if (cjk(s)) { for (int k = 0; k < s.length(); k++) if (Character.isLetterOrDigit(s.charAt(k))) out.add(new int[]{k, k + 1}); return out; }       // no spaces: sign by sign
        for (int[] w : Subs.words(s)) if (s.substring(w[0], w[1]).codePoints().anyMatch(Character::isLetter)) out.add(w);
        return out;
    }

    private static boolean cjk(String s) {
        return s.codePoints().anyMatch(c -> { Character.UnicodeScript x = Character.UnicodeScript.of(c); return x == Character.UnicodeScript.HAN || x == Character.UnicodeScript.HIRAGANA || x == Character.UnicodeScript.KATAKANA; });
    }

    private static List<String> cut(String s) {
        List<String> out = new ArrayList<>();
        for (int[] w : words(s)) out.add(s.substring(w[0], w[1]));
        return out;
    }

    private static Kind same(String want, String said) {
        if (Grade.norm(want).equals(Grade.norm(said))) return Kind.RIGHT;
        String a = Grade.fold(want), b = Grade.fold(said);
        if (a.equals(b)) return Kind.ACCENT;
        return a.length() > 2 && b.length() > 1 && Grade.near(a, b) >= 0.7 ? Kind.NEAR : Kind.WRONG;
    }

    private static double cost(Kind k) { return k == Kind.RIGHT ? 0 : k == Kind.ACCENT ? 0.2 : k == Kind.NEAR ? 0.6 : 1.5; }

    /** The pieces in the order of the line. */
    public static List<Piece> compare(String line, String said) {
        List<int[]> w = words(line);
        List<String> s = cut(said);
        int n = w.size(), m = s.size();
        double[][] c = new double[n + 1][m + 1];
        int[][] how = new int[n + 1][m + 1];                 // 1 one word for one, 2 missing, 3 extra, 4 one word written as two, 5 two written as one
        for (int i = 0; i <= n; i++) for (int j = 0; j <= m; j++) {
            if (i == 0 && j == 0) continue;
            double best = Double.MAX_VALUE;
            int h = 0;
            if (i > 0 && j > 0) { best = c[i - 1][j - 1] + cost(same(at(line, w, i - 1), s.get(j - 1))); h = 1; }
            if (i > 0 && c[i - 1][j] + 1 < best) { best = c[i - 1][j] + 1; h = 2; }
            if (j > 0 && c[i][j - 1] + 1 < best) { best = c[i][j - 1] + 1; h = 3; }
            if (i > 0 && j > 1 && c[i - 1][j - 2] + 0.5 < best && Grade.fold(at(line, w, i - 1)).equals(Grade.fold(s.get(j - 2) + s.get(j - 1)))) { best = c[i - 1][j - 2] + 0.5; h = 4; }
            if (i > 1 && j > 0 && c[i - 2][j - 1] + 0.5 < best && Grade.fold(at(line, w, i - 2) + at(line, w, i - 1)).equals(Grade.fold(s.get(j - 1)))) { best = c[i - 2][j - 1] + 0.5; h = 5; }
            c[i][j] = best; how[i][j] = h;
        }
        List<Piece> out = new ArrayList<>();
        int i = n, j = m;
        while (i > 0 || j > 0) {
            int[] x = i > 0 ? w.get(i - 1) : null;
            switch (how[i][j]) {
                case 1: i--; j--; out.add(0, new Piece(same(at(line, w, i), s.get(j)), x[0], x[1], s.get(j))); break;
                case 2: i--; out.add(0, new Piece(Kind.MISSING, x[0], x[1], "")); break;
                case 3: j--; out.add(0, new Piece(Kind.EXTRA, -1, -1, s.get(j))); break;
                case 4: i--; j -= 2; out.add(0, new Piece(Kind.NEAR, x[0], x[1], s.get(j) + " " + s.get(j + 1))); break;
                default: i -= 2; j--; out.add(0, new Piece(Kind.NEAR, w.get(i)[0], x[1], s.get(j))); break;
            }
        }
        return out;
    }

    private static String at(String line, List<int[]> w, int i) { return line.substring(w.get(i)[0], w.get(i)[1]); }

    /** {words right (an accent does not count against you), words of the line}. */
    public static int[] score(List<Piece> ps) {
        int ok = 0, all = 0;
        for (Piece p : ps) { if (p.kind != Kind.EXTRA) all++; if (p.kind == Kind.RIGHT || p.kind == Kind.ACCENT) ok++; }
        return new int[]{ok, all};
    }

    /** A help: the first letter of each word, the others as dots ("I· g···· d···· s·· d·····."). */
    public static String hint(String line) {
        StringBuilder b = new StringBuilder(line);
        for (int[] w : words(line)) for (int k = w[0] + 1; k < w[1]; k++) if (Character.isLetter(b.charAt(k))) b.setCharAt(k, '·');
        return b.toString();
    }
}
