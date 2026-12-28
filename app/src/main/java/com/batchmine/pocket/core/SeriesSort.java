package com.batchmine.pocket.core;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The orders of the video library (24 Dec 2026), with the names the PC's Library gives them. No Android in here. */
public final class SeriesSort {
    private SeriesSort() { }

    public static class Row {
        public String name = "", level = "";
        public List<String> tags = new ArrayList<>();
        public int known = -1, year, stars, cards, eps, done, copies;
        public long last, size;                     // ms; bytes
        public boolean completed;                   // marked so on the PC
        public boolean film;                        // one video, not a series
        public boolean begun;                       // an episode was watched or left in the middle

        public int left() { return Math.max(0, eps - done); }
        public boolean finished() { return completed || eps > 0 && done >= eps; }
    }

    public static final String[][] SORTS = {{"smart", "Smart: watch next"}, {"recent", "Recently watched"}, {"mine", "Your rating"}, {"easy", "Easiest first"}, {"hard", "Hardest first"},
            {"fit", "Best for learning"}, {"close", "Closest to finishing"}, {"left", "Fewest episodes left"}, {"most", "Most episodes left"}, {"cards", "Most cards made"},
            {"stale", "Longest not watched"}, {"name", "Name"}, {"year", "Newest first"}, {"old", "Oldest first"}, {"size", "Biggest folder first"}, {"small", "Smallest folder first"}};
    public static final String[] LISTS = {"All", "Watching", "New", "Finished", "On the phone", "Films"};

    public static boolean inList(Row r, int list) {
        switch (list) {
            case 1: return r.begun && !r.finished();
            case 2: return !r.film && !r.begun && !r.finished();
            case 3: return r.finished();
            case 4: return r.copies > 0;
            case 5: return r.film;
            default: return true;
        }
    }

    /** How far from the 95 % known that teach most; what is not counted comes last. */
    private static long fit(Row r) { return r.known < 0 ? -1 : 200 - (r.known > 95 ? (r.known - 95) * 2 : 95 - r.known); }

    public static void sort(List<? extends Row> rows, String by) {
        Collator c = Collator.getInstance(Locale.ROOT);
        c.setStrength(Collator.PRIMARY);
        Comparator<Row> name = (a, b) -> c.compare(a.name, b.name), recent = (a, b) -> Long.compare(b.last, a.last), k;
        switch (by) {
            case "recent": k = recent; break;
            case "mine": k = num(r -> r.stars > 0 ? r.stars : -1, true); break;
            case "easy": k = num(r -> r.known, true); break;
            case "hard": k = num(r -> r.known, false); break;
            case "fit": k = num(SeriesSort::fit, true); break;
            case "close": k = num(r -> r.begun && !r.finished() ? r.left() * 10000L / Math.max(1, r.eps) : -1, false); break;
            case "left": k = num(r -> r.finished() ? -1 : r.left(), false); break;
            case "most": k = num(r -> r.finished() ? -1 : r.left(), true); break;
            case "cards": k = num(r -> r.cards, true); break;
            case "stale": k = num(r -> r.last > 0 ? r.last : -1, false); break;
            case "name": k = name; break;
            case "year": k = num(r -> r.year > 0 ? r.year : -1, true); break;
            case "old": k = num(r -> r.year > 0 ? r.year : -1, false); break;
            case "size": k = num(r -> r.size, true); break;
            case "small": k = num(r -> r.size, false); break;
            default:                                                                 // those you are in, the last watched first; then new ones that suit you; finished ones last
                k = Comparator.comparingInt((Row r) -> r.finished() ? 2 : r.begun ? 0 : 1);
                k = k.thenComparing((a, b) -> a.begun && b.begun ? recent.compare(a, b) : num(SeriesSort::fit, true).compare(a, b));
        }
        Collections.sort(rows, k.thenComparing(recent).thenComparing(name));
    }

    private interface Num { long of(Row r); }

    private static Comparator<Row> num(Num n, boolean big) {
        return (a, b) -> {
            long x = n.of(a), y = n.of(b);
            if (x < 0 || y < 0) return Boolean.compare(x < 0, y < 0);
            return big ? Long.compare(y, x) : Long.compare(x, y);
        };
    }
}
