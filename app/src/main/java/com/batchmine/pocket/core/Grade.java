package com.batchmine.pocket.core;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/** Marks a typed or tapped answer of a grammar drill (24 Dec 2026), as the PC does (glossa_gramtrain.py: norm, fold, grade), so a drill goes on with the PC off. */
public final class Grade {
    private Grade() { }

    public static final class Mark {
        public boolean ok, close, maybe;            // close: the right word in a wrong form; maybe: another order of the words that may be right too
        public String note = "";
    }

    /** Lower case, one space between words, no punctuation. */
    static String norm(String s) {
        String t = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFC).toLowerCase(Locale.ROOT).replace('’', '\'').replace('ʼ', '\'');
        return t.replaceAll("[.,;:!?¡¿·…\"“”„«»()\\[\\]。、！？「」]+", " ").trim().replaceAll("\\s+", " ");
    }

    /** Without accents, breathings and length marks; ß = ss. */
    static String fold(String s) {
        return Normalizer.normalize(norm(s), Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replace("ß", "ss").replace('ı', 'i').replace('ς', 'σ').replace('đ', 'd').replace('ł', 'l');
    }

    /** 0..1: how much of two words is the same, by the letters they have in common in order. */
    static double near(String a, String b) {
        if (a.isEmpty() && b.isEmpty()) return 1;
        int[][] n = new int[a.length() + 1][b.length() + 1];
        for (int i = 1; i <= a.length(); i++) for (int j = 1; j <= b.length(); j++)
            n[i][j] = a.charAt(i - 1) == b.charAt(j - 1) ? n[i - 1][j - 1] + 1 : Math.max(n[i - 1][j], n[i][j - 1]);
        return 2.0 * n[a.length()][b.length()] / (a.length() + b.length());
    }

    /** A whole sentence you made (as the PC does, glossa_grammake.py): one of WANT, without capitals, punctuation and accents. Latin and Greek: in any order. */
    public static Mark sentence(String lang, String answer, List<String> want) {
        Mark m = new Mark();
        for (String w : want) {
            String x = fold(answer), y = fold(w);
            boolean free = lang.equals("la") || lang.equals("grc");
            if (x.isEmpty() || !(x.equals(y) || free && sorted(x).equals(sorted(y)))) continue;
            m.ok = true;
            if (norm(answer).equals(norm(w)) || free && sorted(norm(answer)).equals(sorted(norm(w)))) { m.close = false; m.note = ""; return m; }
            m.close = true;
            if (m.note.isEmpty()) m.note = "Mind the accents: " + w;
        }
        return m;
    }

    private static String sorted(String s) { String[] p = s.split(" "); java.util.Arrays.sort(p); return String.join(" ", p); }

    /** The one of WANT that is most like the answer. */
    public static String nearest(String answer, List<String> want) {
        String best = want.isEmpty() ? "" : want.get(0);
        double most = -1;
        for (String w : want) { double n = near(fold(answer), fold(w)); if (n > most) { most = n; best = w; } }
        return best;
    }

    private static String at(List<String> l, int i) { return i < l.size() && l.get(i) != null ? l.get(i) : ""; }

    /** ANSWER and WANT: one entry per gap; for "order" the whole sentence. */
    public static Mark of(String kind, List<String> answer, List<String> want) {
        Mark m = new Mark();
        if (kind.equals("order")) {
            String x = norm(at(answer, 0)), y = norm(at(want, 0));
            m.ok = x.replace(" ", "").equals(y.replace(" ", ""));
            if (!m.ok && !x.isEmpty()) {
                String[] p = x.split(" "), q = y.split(" ");
                java.util.Arrays.sort(p); java.util.Arrays.sort(q);
                m.maybe = java.util.Arrays.equals(p, q);
                m.note = "The line has these words in another order.";
            }
            return m;
        }
        boolean same = true, folded = true, any = false, close = !want.isEmpty();
        for (int i = 0; i < want.size(); i++) {
            String x = at(answer, i), y = at(want, i), fx = fold(x), fy = fold(y);
            any |= !norm(x).isEmpty();
            same &= norm(x).equals(norm(y));
            if (fx.equals(fy)) continue;
            folded = false;
            close &= !fx.isEmpty() && !fy.isEmpty() && fx.charAt(0) == fy.charAt(0) && near(fx, fy) >= 0.6;
        }
        m.ok = any && folded;
        if (m.ok && !same) { m.close = true; m.note = "Mind the accents: " + String.join(" … ", want); }
        if (!m.ok && any && close && !kind.equals("choose") && !kind.equals("check")) { m.close = true; m.note = "The right word, but in another form."; }
        return m;
    }
}
