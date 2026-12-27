package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Which language a book is in, from its text (26 Dec 2026): what the file claims, and its name, are wrong too often to sort books by. */
public final class BookLang {
    private BookLang() { }

    /** Passages from all over the book, each counted for the language it is in. */
    private static Map<String, Integer> votes(Book b) {
        List<String> ps = new ArrayList<>();
        for (Book.Chapter c : b.chapters) for (String p : c.paras) if (p.length() >= 80) ps.add(p);
        if (ps.isEmpty()) for (Book.Chapter c : b.chapters) for (String p : c.paras) if (p.length() >= 20) ps.add(p);
        Map<String, Integer> votes = new HashMap<>();
        int n = Math.min(60, ps.size());
        for (int i = 0; i < n; i++) {
            String p = ps.get((int) ((long) i * ps.size() / n)), l = WhichLang.of(p.length() > 600 ? p.substring(0, 600) : p, WhichLang.all(), "-");
            if (!l.isEmpty()) votes.merge(l, 1, Integer::sum);
        }
        return votes;
    }

    /** The language most of the text is in, "" when it does not say. */
    public static String of(Book b) { return of(b, Collections.emptySet()); }

    /** The same for somebody who learns MINE: a book with a fifth or more of its passages in Latin or old Greek teaches it, whatever it explains it in. */
    public static String of(Book b, Collection<String> mine) {
        Map<String, Integer> v = votes(b);
        int all = 0;
        String best = "";
        for (Map.Entry<String, Integer> e : v.entrySet()) { all += e.getValue(); if (best.isEmpty() || e.getValue() > v.get(best)) best = e.getKey(); }
        for (String old : new String[]{"grc", "la"}) if (mine.contains(old) && v.getOrDefault(old, 0) >= 2 && v.get(old) * 5 >= all) return old;
        return best.isEmpty() || v.get(best) * 2 <= all ? "" : best;
    }
}
