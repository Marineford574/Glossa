package com.batchmine.pocket.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/** Finds words in a book: capitals and accents do not matter ("perche" finds "Perché"). (24 Dec 2026) */
public final class BookFind {
    private BookFind() { }

    public static final int MOST = 500;

    public static final class Hit {
        public final int chapter, para, from, to;
        public Hit(int chapter, int para, int from, int to) { this.chapter = chapter; this.para = para; this.from = from; this.to = to; }
    }

    /** One plain small letter for every letter of S, so that places in it are places in S. */
    static String fold(String s) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) {
            char x = c[i];
            if (x < 128) { c[i] = Character.toLowerCase(x); continue; }
            if (x == '’' || x == '‘' || x == 'ʼ') { c[i] = '\''; continue; }
            if (x == '\u00A0' || x == '\u2028') { c[i] = ' '; continue; }
            if (x >= 0x3040 && x < 0xD7A4) continue;                       // Japanese and Korean marks are part of the letter
            c[i] = Character.toLowerCase(Normalizer.normalize(String.valueOf(x), Normalizer.Form.NFD).charAt(0));
        }
        return new String(c);
    }

    /** The first MOST places in the order of the book. */
    public static List<Hit> find(Book b, String what) {
        List<Hit> out = new ArrayList<>();
        String w = fold(Normalizer.normalize(what.trim(), Normalizer.Form.NFC).replaceAll("\\s+", " "));
        if (w.isEmpty()) return out;
        for (int c = 0; c < b.chapters.size(); c++) {
            List<String> ps = b.chapters.get(c).paras;
            for (int p = 0; p < ps.size(); p++) {
                String t = fold(ps.get(p).replace('\n', ' '));
                for (int at = t.indexOf(w); at >= 0; at = t.indexOf(w, at + w.length())) {
                    out.add(new Hit(c, p, at, at + w.length()));
                    if (out.size() >= MOST) return out;
                }
            }
        }
        return out;
    }

    /** The first place at or after this paragraph, else the first of all (0). */
    public static int next(List<Hit> hits, int chapter, int para) {
        for (int i = 0; i < hits.size(); i++) { Hit h = hits.get(i); if (h.chapter > chapter || h.chapter == chapter && h.para >= para) return i; }
        return 0;
    }

    /** The words around a hit: {before, the hit, after}. */
    public static String[] around(Book b, Hit h) {
        String t = b.chapters.get(h.chapter).paras.get(h.para).replace('\n', ' ');
        int a = Math.max(0, h.from - 40), z = Math.min(t.length(), h.to + 60);
        if (a > 0) { int s = t.indexOf(' ', a); if (s >= 0 && s < h.from) a = s + 1; }
        if (z < t.length()) { int s = t.lastIndexOf(' ', z); if (s > h.to) z = s; }
        return new String[]{(a > 0 ? "…" : "") + t.substring(a, h.from), t.substring(h.from, h.to), t.substring(h.to, z) + (z < t.length() ? "…" : "")};
    }
}
