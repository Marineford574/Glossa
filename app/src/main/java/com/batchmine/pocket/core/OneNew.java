package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Short stretches of a video in which exactly one word is new (25 Dec 2026): the clip digest is made of them. */
public final class OneNew {
    private OneNew() { }

    private static final double GAP = 3.5, GOOD = 9, MOST = 17;
    private static final int WORDS = 5;

    public static final class Clip {
        public String word = "";                             // the new word, as FRESH names it
        public int from, to, line;                           // the lines FROM..TO of the video; the word is in LINE
        public double start, end;
        public int times;                                    // how often the word is said in the clip
    }

    /**
     * At most one clip for each word. LINES: a video's subtitles; FRESH: for each line the new words in it (as they stand in its order, a
     * word twice when it is said twice).
     */
    public static List<Clip> of(List<Subs.Cue> lines, List<List<String>> fresh) {
        Map<String, Clip> best = new HashMap<>();
        List<String> order = new ArrayList<>();
        for (int i = 0; i < lines.size() && i < fresh.size(); i++) {
            Set<String> here = new LinkedHashSet<>(fresh.get(i));
            if (here.size() != 1) continue;
            Clip c = around(lines, fresh, i, here.iterator().next());
            if (c == null) continue;
            Clip had = best.get(c.word);
            if (had == null) order.add(c.word);
            if (had == null || c.times > had.times) best.put(c.word, c);
        }
        List<Clip> out = new ArrayList<>();
        for (String w : order) out.add(best.get(w));
        return out;
    }

    private static boolean fits(List<String> f, String word) { for (String w : f) if (!w.equals(word)) return false; return true; }

    /** Line I with what is said around it, as long as nothing else is new and no long silence comes between. */
    private static Clip around(List<Subs.Cue> l, List<List<String>> fresh, int i, String word) {
        int a = i, b = i;
        boolean back = true, on = true;
        while ((back || on) && l.get(b).end - l.get(a).start < GOOD) {
            if (back) {
                back = a > 0 && fits(fresh.get(a - 1), word) && l.get(a).start - l.get(a - 1).end < GAP && l.get(b).end - l.get(a - 1).start <= MOST;
                if (back) a--;
            }
            if (on && l.get(b).end - l.get(a).start < GOOD) {
                on = b + 1 < l.size() && b + 1 < fresh.size() && fits(fresh.get(b + 1), word) && l.get(b + 1).start - l.get(b).end < GAP && l.get(b + 1).end - l.get(a).start <= MOST;
                if (on) b++;
            }
        }
        int words = 0, times = 0;
        for (int k = a; k <= b; k++) { words += Subs.words(l.get(k).text).size(); times += fresh.get(k).size(); }
        if (words < WORDS || l.get(b).end - l.get(a).start > MOST + 8) return null;
        Clip c = new Clip();
        c.word = word; c.from = a; c.to = b; c.line = i; c.start = l.get(a).start; c.end = l.get(b).end; c.times = times;
        return c;
    }

    /** One clip per word, the words met most often first, and not two of the same video in a row while there are others. VIDEO[i] belongs to CLIPS[i]. */
    public static List<Integer> order(List<Clip> clips, List<String> video, Set<String> later) {
        Map<String, Integer> n = new HashMap<>();
        for (Clip c : clips) n.merge(c.word, c.times, Integer::sum);
        List<Integer> rest = new ArrayList<>();
        for (int i = 0; i < clips.size(); i++) rest.add(i);
        rest.sort((x, y) -> {
            boolean lx = later.contains(clips.get(x).word), ly = later.contains(clips.get(y).word);
            if (lx != ly) return lx ? 1 : -1;
            int d = Integer.compare(n.get(clips.get(y).word), n.get(clips.get(x).word));
            return d != 0 ? d : Integer.compare(clips.get(y).times, clips.get(x).times);
        });
        Set<String> had = new HashSet<>();
        rest.removeIf(i -> !had.add(clips.get(i).word));
        List<Integer> out = new ArrayList<>();
        String last = "";
        while (!rest.isEmpty()) {
            int k = 0;
            while (k < rest.size() && k < 12 && video.get(rest.get(k)).equals(last)) k++;
            int i = rest.remove(k < rest.size() && k < 12 ? k : 0);
            last = video.get(i);
            out.add(i);
        }
        return out;
    }
}
