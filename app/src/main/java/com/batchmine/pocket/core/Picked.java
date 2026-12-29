package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Picked words (29 Dec 2026): so many cards for a video, the words that are worth it most, each with its clearest line, spread over the video; a
 * skipped word is replaced by the next best one. The rules and their numbers are those of the PC (mine_gui_picks.js, word_worth, stuLineScore):
 * change them in both apps.
 */
public final class Picked {
    private Picked() { }

    /** A line of the video that a word is in; SAID: the word as it is written there. FIT: how good a sentence for a card it is, 0 to 1. */
    public static final class Line {
        public final int i; public final double start, end, fit; public final String said;
        public Line(int i, double start, double end, double fit, String said) { this.i = i; this.start = start; this.end = end; this.fit = fit; this.said = said; }
    }

    public static final class Word {
        public final String w; public final double score; public final String why; public final List<Line> lines;
        public Word(String w, double score, String why, List<Line> lines) { this.w = w; this.score = score; this.why = why; this.lines = lines; }
    }

    public static final class Pick {
        public final String w, why; public final Line line;
        public boolean kept;                                 // it has its card
        public String instead = "";                          // the word it came in for
        public Pick(String w, String why, Line line) { this.w = w; this.why = why; this.line = line; }
    }

    private static final Pattern USUAL = Pattern.compile("([tv])(\\d+(?:\\.\\d+)?)");

    /** How many cards a video of DUR seconds should give: "t3" one every 3 minutes, "v8" eight whatever its length; never more than MAX. */
    public static int target(String usual, int max, double dur) {
        Matcher m = USUAL.matcher(usual == null ? "" : usual);
        boolean ok = m.matches();
        double x = ok ? Math.max(0.5, Double.parseDouble(m.group(2))) : 3;
        long n = Math.round(ok && m.group(1).equals("v") ? x : Math.max(0, dur) / 60 / x);
        return (int) Math.max(1, Math.min(max > 0 ? max : 30, n));
    }

    /** The best word to add to the picks HAVE: its worth, how good its line is, not close to another pick, rather ahead of NOW than behind. Null: none. */
    public static Pick next(Collection<Pick> have, List<Word> words, int n, Set<String> skip, double now, double dur) {
        Set<Integer> used = new HashSet<>();
        Set<String> in = new HashSet<>();
        for (Pick p : have) { used.add(p.line.i); in.add(p.w); }
        double gap = Math.max(1, 0.6 * dur / Math.max(1, n)), top = Double.NEGATIVE_INFINITY;
        Pick best = null;
        for (Word w : words) {
            if (in.contains(w.w) || skip.contains(w.w)) continue;
            for (Line l : w.lines) {
                if (used.contains(l.i)) continue;                        // one card per line
                double near = Double.POSITIVE_INFINITY;
                for (Pick p : have) near = Math.min(near, Math.abs(p.line.start - l.start));
                double v = w.score + 0.2 * l.fit - 0.25 * Math.max(0, 1 - near / gap) - (l.end < now ? 0.15 : 0);
                if (v > top) { top = v; best = new Pick(w.w, w.why, l); }
            }
        }
        return best;
    }

    /** HAVE filled up to N picks (fewer when no other word is worth it), in the order of the video. Too many: the least useful undecided ones go. */
    public static List<Pick> fill(List<Pick> have, List<Word> words, int n, Set<String> skip, double now, double dur) {
        List<Pick> out = new ArrayList<>(have);
        Map<String, Double> score = new HashMap<>();
        for (Word w : words) score.put(w.w, w.score);
        while (out.size() > n) {
            Pick low = null;
            for (Pick p : out) if (!p.kept && (low == null || score.getOrDefault(p.w, 0.0) <= score.getOrDefault(low.w, 0.0))) low = p;
            if (low == null) break;
            out.remove(low);
        }
        while (out.size() < n) { Pick p = next(out, words, n, skip, now, dur); if (p == null) break; out.add(p); }
        out.sort(Comparator.comparingDouble(p -> p.line.start));
        return out;
    }

    /** How good a line is as THE sentence for a word, 0 to 1. OTHERS: the other unknown words in it; WORDS: all of them; MARKED: you marked it; TR: it has a translation. */
    public static double fit(String text, double secs, int others, int words, boolean marked, boolean tr) {
        String t = text.trim();
        double cps = text.length() / Math.max(0.5, secs), s = others == 0 ? 4 : others == 1 ? 1 : -2 * others;
        s += words >= 5 && words <= 14 ? 2 : words >= 3 && words <= 20 ? 0 : -2;
        if (secs >= 1.5 && secs <= 8) s += 1;
        s += cps <= 15 ? 1 : cps > 20 ? -1 : 0;
        if (!t.isEmpty() && (Character.isUpperCase(t.codePointAt(0)) || "¿¡\"«“-".indexOf(t.charAt(0)) >= 0) && ".!?…\"»”".indexOf(t.charAt(t.length() - 1)) >= 0) s += 1;
        if (marked) s += 2;
        if (tr) s += 0.5;
        return Math.max(0, Math.min(1, (s + 2) / 12));
    }

    /** Below this a word is not worth a card. */
    public static final double LEAST = 0.28;

    /**
     * What a word is worth when the PC cannot be asked, 0 to 1. N: how often it is said here; RANK: its place in the frequency lists (0: in none);
     * RANKS: whether this language has such lists on the phone at all.
     */
    public static double worth(int n, long rank, boolean ranks, boolean looked, boolean saved) {
        double here = Math.min(1, Math.log1p(Math.max(0, n)) / Math.log1p(6));
        double lang = !ranks ? 0.5 : rank <= 0 ? 0 : rank <= 1500 ? 1 : Math.max(0, 1 - Math.log(rank / 1500.0) / Math.log(40));
        double base = 0.5 * here + 0.5 * lang;
        if (ranks && rank <= 0 && n <= 1) base *= 0.5;                   // once here and in no list: likely rare, or a name
        return Math.min(1, base + (looked ? 0.15 : 0) + (saved ? 0.12 : 0));
    }

    /** The same in words. */
    public static String why(int n, long rank, boolean looked, boolean saved) {
        List<String> out = new ArrayList<>();
        if (n > 1) out.add(n + "× in this video");
        if (rank > 0) out.add(rank <= 1500 ? "one of the 1,500 most common words" : "number " + String.format(java.util.Locale.ENGLISH, "%,d", rank) + " in the language");
        if (looked) out.add("you looked it up before");
        if (saved) out.add("saved for later");
        return String.join(" · ", out);
    }
}
