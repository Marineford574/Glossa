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
 * change them in both apps. Since 2 Jan 2027: names are left out, songs and scraps of a line count less, a sentence over several lines is taken
 * whole (span), and the PC's AI reads the best candidates in their lines (judged).
 */
public final class Picked {
    private Picked() { }

    /** A line of the video that a word is in; SAID: the word as it is written there. FIT: how good a sentence for a card it is, 0 to 1. */
    public static final class Line {
        public final int i; public final double start, end, fit; public final String said;
        /** The lines its sentence goes over, and when they begin and end. */
        public int a, z; public double from, to;
        public Line(int i, double start, double end, double fit, String said) { this.i = a = z = i; this.start = from = start; this.end = to = end; this.fit = fit; this.said = said; }
        Line fit(double f) { Line l = new Line(i, start, end, f, said); l.a = a; l.z = z; l.from = from; l.to = to; return l; }
    }

    public static final class Word {
        public final String w; public final double score; public final String why; public final List<Line> lines;
        public String show;                                  // as the dictionary writes it
        public String here = ""; public int hereLine = -1;   // what it means in that line, says the AI
        public Word(String w, double score, String why, List<Line> lines) { this.w = show = w; this.score = score; this.why = why; this.lines = lines; }
    }

    public static final class Pick {
        public final String w, why; public final Line line;
        public boolean kept;                                 // it has its card
        public String instead = "";                          // the word it came in for
        public String show, here = "";                       // as the dictionary writes it; what it means in this line
        public Pick(String w, String why, Line line) { this.w = show = w; this.why = why; this.line = line; }
        public void take(Word x) { show = x.show; here = x.hereLine == line.i ? x.here : ""; }
    }

    // ---------------------------------------------------------------- (2 Jan 2027) what the AI on the PC says about a word in its lines
    private static final double[] USE = {-0.3, -0.12, 0.04, 0.14};

    /** C with the PC's answer J {drop, show, use, i, here}; null: it is no word to learn. */
    public static Word judged(Word c, Map<String, Object> j) {
        if (j == null || j.isEmpty()) return c;
        if (!Json.str(j.get("drop"), "").isEmpty()) return null;
        int use = (int) Json.num(j.get("use"), -1), at = (int) Json.num(j.get("i"), -1);
        List<Line> ls = new ArrayList<>();
        for (Line l : c.lines) ls.add(l.i == at ? l.fit(Math.min(1.5, l.fit + 0.5)) : l);
        Word w = new Word(c.w, Math.max(0, c.score + (use >= 0 && use < USE.length ? USE[use] : 0)), c.why, ls);
        String s = Json.str(j.get("show"), "");
        w.show = s.isEmpty() ? c.show : s;
        w.here = Json.str(j.get("here"), "");
        w.hereLine = at;
        return w;
    }

    private static final Pattern NO_SPEECH = Pattern.compile("[♪♫]|^[\\[(*].*[\\])*]$"), SHOUT = Pattern.compile("\\p{L}{3}");

    /** FIT, less for a line that is no sentence to learn from: sung, a sound, shouted, or a word or two. */
    public static double lineFit(String text, double fit) {
        String t = text.replace('\n', ' ').trim();
        if (t.isEmpty() || NO_SPEECH.matcher(t).find()) return 0;
        return Math.max(0, Math.min(1, fit - (t.split("\\s+").length < 4 ? 0.25 : 0) - (Character.isLowerCase(t.codePointAt(0)) ? 0.08 : 0) - (SHOUT.matcher(t).find() && t.equals(t.toUpperCase(java.util.Locale.ROOT)) ? 0.15 : 0)));
    }

    private static boolean ends(String t) { t = t.trim().replaceAll("[\"“”»«’')\\]]+$", ""); return t.isEmpty() || ".!?…:。！？♪".indexOf(t.charAt(t.length() - 1)) >= 0; }
    private static boolean begins(String t) { t = t.trim(); return t.isEmpty() || !Character.isLowerCase(t.codePointAt(0)); }

    /** The sentence of L may begin in the line before or go on in the next ("The healer mixed herbs / against the fever."): at most four lines and 14 seconds. */
    public static void span(Line l, List<Subs.Cue> cues) {
        int a = l.i, z = l.i;
        while (a > 0 && !begins(cues.get(a).text) && !ends(cues.get(a - 1).text) && cues.get(a).start - cues.get(a - 1).end < 2) a--;
        while (z < cues.size() - 1 && !ends(cues.get(z).text) && !begins(cues.get(z + 1).text) && cues.get(z + 1).start - cues.get(z).end < 2) z++;
        if (z - a > 3 || cues.get(z).end - cues.get(a).start > 14) return;
        l.a = a; l.z = z; l.from = cues.get(a).start; l.to = cues.get(z).end;
    }

    // ---------------------------------------------------------------- names
    private static final Pattern NAME = Pattern.compile("\\b(?:Nachname|Familienname|Vorname|surname|given name)\\b"),
            TITLE = Pattern.compile("(?:^|[^\\p{L}])(?:Herrn?|Frau|Fräulein|Familie|Dr\\.|Doktor|Prof\\.|Professor|Kommissar(?:in)?|Inspektor(?:in)?|Onkel|Tante)\\s+$");

    /** Is this entry (its meanings) only that of a name: "deutschsprachiger Nachname, Familienname"? */
    public static boolean name(List<String> glosses) { return glosses.size() == 1 && NAME.matcher(glosses.get(0)).find(); }

    /** "Herr", "Frau", "Dr." right before AT: what follows is a name when it can be one. */
    public static boolean titled(String text, int at) { return TITLE.matcher(text.substring(Math.max(0, at - 16), at)).find(); }

    /** Does the word at AT begin a sentence, so that its capital says nothing? */
    public static boolean first(String text, int at) { return !FOLLOWS.matcher(text.substring(0, at)).find(); }
    private static final Pattern FOLLOWS = Pattern.compile("[\\p{L}\\d,;][\"”“»«)]*\\s*$");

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
                if (v > top) { top = v; best = new Pick(w.w, w.why, l); best.take(w); }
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
