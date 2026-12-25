package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Words of your other languages that look like a new one (25 Dec 2026): finestra is fenêtre in French. The letters are brought to one plain way of
 * writing first, then compared; sounds that change into each other (b and p, d and t) count as half a difference.
 */
public final class Cousins {
    public static final class Cousin {
        public final String word;
        public final double like;                            // 0 … 1
        Cousin(String word, double like) { this.word = word; this.like = like; }
    }

    private static final int SHORTEST = 4;
    private static final double ENOUGH = 0.76;
    private static final String CYR = "абвгдежзийклмнопрстуфхцчшщъыьэюяё";
    private static final String[] LAT = {"a", "b", "v", "g", "d", "e", "z", "z", "i", "i", "k", "l", "m", "n", "o", "p", "r", "s", "t", "u", "f", "h", "c", "c", "s", "st", "a", "i", "", "e", "iu", "ia", "io"};
    private static final String GRK = "αβγδεζηθικλμνξοπρστυφχψω";
    private static final String[] GLA = {"a", "b", "g", "d", "e", "z", "e", "t", "i", "k", "l", "m", "n", "ks", "o", "p", "r", "s", "t", "i", "f", "k", "ps", "o"};

    private final Map<Integer, List<String[]>> by = new HashMap<>();             // the kind of its first sound -> {plain, word}

    /** An index of the words you know in another language. */
    public Cousins(Collection<String> words) {
        Set<String> had = new HashSet<>();
        for (String w : words) {
            String p = plain(w);
            if (p.length() < SHORTEST || !had.add(p)) continue;
            by.computeIfAbsent(kind(p.charAt(0)), k -> new ArrayList<>()).add(new String[]{p, w});
        }
    }

    /** The letters of W brought to one way of writing. */
    static String plain(String w) {
        StringBuilder b = new StringBuilder();
        for (char c : Plain.of(w).toCharArray()) {
            int k = CYR.indexOf(c), g = GRK.indexOf(c);
            if (k >= 0) b.append(LAT[k]); else if (g >= 0) b.append(GLA[g]); else if (c >= 'a' && c <= 'z') b.append(c); else return "";
        }
        String s = b.toString().replace("ph", "f").replace("th", "t").replace("sch", "s").replace("ch", "k").replace("ck", "k").replace("qu", "kv").replace("ae", "e").replace("oe", "e")
                .replace('q', 'k').replace('w', 'v').replace('y', 'i').replace('j', 'i').replace("x", "ks").replaceAll("c(?=[ei])", "z").replace('c', 'k');
        return s.replaceAll("(.)\\1+", "$1");
    }

    private static final String[] KINDS = {"bpvf", "dt", "gkh", "sz", "l", "r", "mn"};

    private static int kind(char c) { for (int i = 0; i < KINDS.length; i++) if (KINDS[i].indexOf(c) >= 0) return i; return 9; }

    private static double cost(char a, char b) {
        if (a == b) return 0;
        boolean va = "aeiou".indexOf(a) >= 0, vb = "aeiou".indexOf(b) >= 0;
        return va && vb ? 0.5 : !va && !vb && kind(a) == kind(b) ? 0.5 : va != vb ? 1.4 : 1;
    }

    /** How alike two plain words are: 1 the same. What stands at the end (mostly a grammatical ending) counts half. */
    static double like(String a, String b) {
        int n = a.length(), m = b.length();
        double[] was = new double[m + 1], now = new double[m + 1];
        for (int j = 1; j <= m; j++) was[j] = was[j - 1] + (j > m - 2 && j > 3 ? 0.5 : 1);
        for (int i = 1; i <= n; i++) {
            double di = i > n - 2 && i > 3 ? 0.5 : 1;
            now[0] = was[0] + di;
            for (int j = 1; j <= m; j++) {
                double dj = j > m - 2 && j > 3 ? 0.5 : 1;
                now[j] = Math.min(was[j - 1] + cost(a.charAt(i - 1), b.charAt(j - 1)) * Math.min(di, dj), Math.min(was[j] + di, now[j - 1] + dj));
            }
            double[] t = was; was = now; now = t;
        }
        return 1 - was[m] / Math.max(n, m);
    }

    /** The words that look like W, the most alike first, at most MAX. */
    public List<Cousin> of(String w, int max) {
        String p = plain(w);
        List<Cousin> out = new ArrayList<>();
        if (p.length() < SHORTEST) return out;
        for (String[] x : by.getOrDefault(kind(p.charAt(0)), new ArrayList<>())) {
            if (Math.abs(x[0].length() - p.length()) > 3) continue;
            double l = like(p, x[0]);
            if (l >= ENOUGH) out.add(new Cousin(x[1], l));
        }
        out.sort((a, b) -> a.like != b.like ? Double.compare(b.like, a.like) : Integer.compare(a.word.length(), b.word.length()));
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    private static final Set<String> SMALL = new HashSet<>(java.util.Arrays.asList(("the and for with from that this who which one any some not its his her them they into onto being used form plural singular past present person tense verb noun "
            + "something someone somebody inflection third first second participle especially usually often very such having made part kind").split(" ")));

    /** Do two English meanings share a word that says something? Then the look is no accident. */
    public static boolean same(String a, String b) {
        Set<String> x = said(a);
        x.retainAll(said(b));
        return !x.isEmpty();
    }

    private static Set<String> said(String s) {
        Set<String> out = new HashSet<>();
        for (String w : Plain.of(s).split("[^a-z]+")) if (w.length() > 2 && !SMALL.contains(w)) out.add(w.length() > 4 && w.endsWith("s") ? w.substring(0, w.length() - 1) : w);
        return out;
    }
}
