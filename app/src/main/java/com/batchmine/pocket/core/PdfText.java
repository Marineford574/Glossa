package com.batchmine.pocket.core;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Makes a book of the text on the pages of a PDF: words cut at the end of a line and sentences that go on over the page are put together, what stands on every page (title, page number) goes. */
public final class PdfText {
    private PdfText() { }

    /** A bookmark of the PDF; PAGE counts from 0. */
    public static final class Mark {
        final String title; final int page, level;
        public Mark(String title, int page, int level) { this.title = title; this.page = page; this.level = level; }
    }

    private static final Pattern NUMBER = Pattern.compile("[\\s\\p{Punct}–—]*(?:\\d{1,4}|[ivxlc]{1,7}|[IVXLC]{1,7})[\\s\\p{Punct}–—]*"),
            CHAPTER = Pattern.compile("(?:chapter|chapitre|capitolo|kapitel|poglavlje|capítulo|capitulum|caput|глава|κεφάλαιο|rozdział|kapitola|fejezet)\\b.{0,60}", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Whether there is text to take: a scan has none, or only a word here and there. */
    public static boolean has(List<String> pages) {
        int full = 0, letters = 0;
        for (String p : pages) { int n = 0; for (int i = 0; i < p.length(); i++) if (Character.isLetter(p.charAt(i))) n++; letters += n; if (n >= 100) full++; }
        return letters >= 20 && (full * 5 >= pages.size() || letters >= pages.size() * 100L);
    }

    /** PAGES: the text of each page, an empty line between paragraphs. */
    public static Book book(List<String> pages, List<Mark> marks, String title) throws IOException {
        List<List<String>> lines = new ArrayList<>();
        Map<String, Integer> often = new HashMap<>();
        for (String p : pages) {
            List<String> l = new ArrayList<>();
            for (String x : p.replace("\r", "").split("\n")) l.add(x.trim());
            while (!l.isEmpty() && l.get(0).isEmpty()) l.remove(0);
            while (!l.isEmpty() && l.get(l.size() - 1).isEmpty()) l.remove(l.size() - 1);
            lines.add(l);
            java.util.Set<String> ends = new java.util.HashSet<>();
            List<String> full = new ArrayList<>(l);
            full.removeIf(String::isEmpty);
            for (int i = 0; i < full.size(); i++) if (i < 2 || i >= full.size() - 2) ends.add(same(full.get(i)));
            for (String e : ends) often.merge(e, 1, Integer::sum);
        }
        for (int k = 0; k < lines.size(); k++) if (loose(lines.get(k))) lines.set(k, blocks(lines.get(k)));
        int limit = Math.max(3, pages.size() / 40);
        List<String> paras = new ArrayList<>();
        List<Integer> on = new ArrayList<>();
        for (int k = 0; k < lines.size(); k++) {
            List<String> l = lines.get(k);
            for (int turn = 0; turn < 2; turn++) {
                while (!l.isEmpty() && drop(l.get(0), often, limit)) l.remove(0);
                while (!l.isEmpty() && drop(l.get(l.size() - 1), often, limit)) l.remove(l.size() - 1);
            }
            boolean top = true;
            for (String b : String.join("\n", l).split("\n\\s*\n")) {
                String t = flow(b);
                if (t.isEmpty() || t.matches("\\d{1,4}")) continue;
                int last = paras.size() - 1;
                if (top && last >= 0 && goesOn(paras.get(last), t)) paras.set(last, join(paras.get(last), t));
                else { paras.add(t); on.add(k); }
                top = false;
            }
        }
        Outline o = new Outline();
        int named = 0, m = 0;
        if (marks.size() < 2) for (String p : paras) if (p.length() < 80 && CHAPTER.matcher(p).matches()) named++;
        for (int i = 0; i < paras.size(); i++) {
            String p = paras.get(i);
            if (marks.size() >= 2) for (; m < marks.size() && marks.get(m).page <= on.get(i); m++) o.head(marks.get(m).title, marks.get(m).level);
            else if (named < 2) { int from = on.get(i) / 10; if (i == 0 || on.get(i - 1) / 10 != from) { if (pages.size() > 10) o.head("Pages " + (from * 10 + 1) + "–" + Math.min(pages.size(), from * 10 + 10), 1); } }
            else if (p.length() < 80 && CHAPTER.matcher(p).matches()) { o.head(p, 1); continue; }
            o.para(p);
        }
        return o.book(title);
    }

    /** Some pages have every line as a paragraph of its own. Seen from sentences that go on in the next one (verses do too, but they begin with a big letter or have no end in sight). */
    private static boolean loose(List<String> l) {
        int alone = 0, all = 0, on = 0;
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).isEmpty()) continue;
            all++;
            if (i + 2 < l.size() && l.get(i + 1).isEmpty()) { alone++; if (goesOn(l.get(i), l.get(i + 2).isEmpty() ? " " : l.get(i + 2))) on++; }
        }
        return all > 9 && alone * 10 > all * 6 && on * 10 > alone * 4;
    }

    /** Lines without paragraphs: one ends at a full stop well before the end of the line, or at a short line. */
    private static List<String> blocks(List<String> l) {
        List<String> full = new ArrayList<>(l), out = new ArrayList<>();
        full.removeIf(String::isEmpty);
        if (full.isEmpty()) return full;
        List<Integer> long1 = new ArrayList<>();
        for (String s : full) long1.add(s.length());
        java.util.Collections.sort(long1);
        int wide = long1.get(long1.size() * 3 / 4);
        for (int i = 0; i < full.size(); i++) {
            String s = full.get(i);
            out.add(s);
            boolean stop = ".!?:…»”\";·".indexOf(s.charAt(s.length() - 1)) >= 0;
            if (i + 1 < full.size() && (stop && s.length() < wide * 0.88 || s.length() < wide * 0.6 && !goesOn(s, full.get(i + 1)))) out.add("");
        }
        return out;
    }

    private static String same(String line) { return line.replaceAll("\\d+", "#").replaceAll("\\s+", " ").toLowerCase(); }

    private static boolean drop(String line, Map<String, Integer> often, int limit) { return line.isEmpty() || NUMBER.matcher(line).matches() || often.getOrDefault(same(line), 0) >= limit && line.length() < 120; }

    /** The lines of a paragraph as one. */
    private static String flow(String b) {
        String t = "";
        for (String l : b.split("\n")) { String x = l.trim(); if (!x.isEmpty()) t = t.isEmpty() ? x : join(t, x); }
        return t.replaceAll("\\s+", " ").trim();
    }

    private static String join(String a, String b) {
        char e = a.charAt(a.length() - 1), n = b.charAt(0), v = a.length() > 1 ? a.charAt(a.length() - 2) : ' ';
        if ((e == '-' || e == '\u00AD' || e == '\u2010' || e == '¬') && Character.isLetter(v) && Character.isLowerCase(n)) return a.substring(0, a.length() - 1) + b;
        if (wide(e) && wide(n)) return a + b;                         // Japanese and Chinese have no spaces
        return a + " " + b;
    }

    private static boolean wide(char c) { return c >= 0x3000 && c <= 0x9fff || c >= 0xff00 && c <= 0xffef; }

    private static boolean goesOn(String a, String b) {
        char e = a.charAt(a.length() - 1), n = b.charAt(0);
        return Character.isLowerCase(n) && ".!?:…»”\"".indexOf(e) < 0 || wide(e) && wide(n) && "。！？」』".indexOf(e) < 0;
    }
}
