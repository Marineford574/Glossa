package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The chapters of an EPUB by its table of contents (26 Dec 2026): a chapter in several files is one, several chapters in one file are cut apart, parts and books stand over their first chapter. */
final class Epub {
    private Epub() { }

    /** A line of the table of contents: its name, the file and the place in it, how deep it stands. */
    static final class Entry {
        final String title, file, id;
        final int deep;
        Entry(String title, String file, String id, int deep) { this.title = title; this.file = file; this.id = id; this.deep = deep; }
    }

    private static Entry entry(String title, String src, String folder, int deep) {
        int h = src.indexOf('#');
        return new Entry(title, Book.resolve(folder, Book.urlDecode(h < 0 ? src : src.substring(0, h))), h < 0 ? "" : Book.urlDecode(src.substring(h + 1)), deep);
    }

    private static final Pattern NAV = Pattern.compile("<nav\\b([^>]*)>(.*?)</nav>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            STEP = Pattern.compile("<(/?)ol\\b[^>]*>|(<a\\b[^>]*>)(.*?)</a>|<li\\b[^>]*>\\s*<span\\b[^>]*>(.*?)</span>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            POINT = Pattern.compile("<(/?)(?:\\w+:)?(navPoint|navLabel|text|content)\\b[^>]*>", Pattern.CASE_INSENSITIVE),
            MAP = Pattern.compile("<(?:\\w+:)?navMap\\b.*?</(?:\\w+:)?navMap>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** EPUB 3: the list "toc" (a book may also have lists of its printed pages and landmarks). */
    static List<Entry> nav(String html, String folder) {
        String list = null;
        Matcher m = NAV.matcher(html);
        while (m.find()) {
            String type = Book.attr(m.group(1), "epub:type");
            if (type != null && (" " + type + " ").contains(" toc ")) { list = m.group(2); break; }
            if (list == null && type == null) list = m.group(2);
        }
        if (list == null) list = html;
        List<Entry> out = new ArrayList<>();
        List<String> open = new ArrayList<>();                               // a heading without a link stands at its first chapter
        int deep = 0;
        m = STEP.matcher(list);
        while (m.find()) {
            if (m.group(2) != null) {
                String src = Book.attr(m.group(2), "href"), t = line(m.group(3));
                if (src == null || t.isEmpty()) continue;
                for (String o : open) out.add(entry(o, src, folder, Math.max(0, deep - 1)));
                open.clear();
                out.add(entry(t, src, folder, deep));
            } else if (m.group(4) != null) { if (!line(m.group(4)).isEmpty()) open.add(line(m.group(4))); }
            else deep += m.group(1).isEmpty() ? 1 : -1;
        }
        return out;
    }

    private static String line(String html) { return Book.text(html.replaceAll("(?i)<br\\b[^>]*>", " ")); }

    /** EPUB 2. */
    static List<Entry> ncx(String xml, String folder) {
        Matcher map = MAP.matcher(xml);
        if (map.find()) xml = map.group();
        List<Entry> out = new ArrayList<>();
        int deep = 0, from = -1;
        String title = "";
        Matcher m = POINT.matcher(xml);
        while (m.find()) {
            boolean end = !m.group(1).isEmpty();
            String tag = m.group(2).toLowerCase(java.util.Locale.ROOT);
            if (tag.equals("navpoint")) { deep += end ? -1 : 1; if (!end) title = ""; }
            else if (tag.equals("text")) { if (end && from >= 0) { title = Book.text(xml.substring(from, m.start())); from = -1; } else if (!end) from = m.end(); }
            else if (tag.equals("content") && !end) { String src = Book.attr(m.group(), "src"); if (src != null && !title.isEmpty()) out.add(entry(title, src, folder, deep)); title = ""; }
        }
        return out;
    }

    private static final Pattern ID = Pattern.compile("<[^>]*?\\s(?:id|name)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')[^>]*>", Pattern.CASE_INSENSITIVE), HEAD = Pattern.compile("<h[1-3]\\b[^>]*>(.*?)</h[1-3]>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final int LONG = 3000;                                     // letters: sections this long are chapters of their own, shorter ones stay in theirs

    /** The files ORDER, read by HTML, become the chapters of B. */
    static void chapters(Book b, List<String> order, Function<String, String> html, List<Entry> toc) {
        Map<String, List<Entry>> of = new HashMap<>();
        Set<String> in = new HashSet<>(order);
        int known = 0;
        for (Entry e : toc) if (in.contains(e.file)) { if (!of.containsKey(e.file)) known++; of.computeIfAbsent(e.file, k -> new ArrayList<>()).add(e); }
        int headed = 0;
        if (known == 0) for (String file : order) if (HEAD.matcher(html.apply(file)).find()) headed++;
        boolean goesOn = known > 1 || headed * 2 > order.size();
        List<Entry> wait = new ArrayList<>();                                // names whose page has no text (a picture): they go to the next chapter
        for (String file : order) {
            List<Entry> es = of.getOrDefault(file, new ArrayList<>());
            String page = html.apply(file);
            List<String> ps = new ArrayList<>();
            Map<String, Integer> at = places(page, es, ps);
            if (ps.isEmpty()) { wait.addAll(es); continue; }
            if (es.isEmpty()) {
                Matcher hm = HEAD.matcher(page);
                String h = hm.find() ? line(hm.group(1)) : "";
                // the list does not name this file: the chapter before goes on in it, unless it has a heading of its own
                if (h.isEmpty() && wait.isEmpty() && goesOn && !b.chapters.isEmpty()) { b.chapters.get(b.chapters.size() - 1).paras.addAll(ps); continue; }
                es = java.util.Collections.singletonList(new Entry(h.isEmpty() ? b.title + " · " + (b.chapters.size() + 1) : h, file, "", 99));
            }
            java.util.TreeMap<Integer, List<Entry>> cuts = new java.util.TreeMap<>();
            for (Entry e : es) cuts.computeIfAbsent(Math.min(ps.size() - 1, at.getOrDefault(e.id, 0)), k -> new ArrayList<>()).add(e);
            thin(cuts, ps);
            Integer first = cuts.isEmpty() ? null : cuts.firstKey();
            if (first == null) cuts.put(0, new ArrayList<>());
            else if (first > 0) {                                             // what stands before the first name: a heading, or the end of the chapter before
                int n = 0;
                for (String p : ps.subList(0, first)) n += p.length();
                if (n < 400 || b.chapters.isEmpty()) cuts.put(0, cuts.remove(first));
                else b.chapters.get(b.chapters.size() - 1).paras.addAll(ps.subList(0, first));
            }
            List<Integer> from = new ArrayList<>(cuts.keySet());
            for (int i = 0; i < from.size(); i++) {
                List<Entry> here = new ArrayList<>(wait);
                wait.clear();
                here.addAll(cuts.get(from.get(i)));
                List<String> names = new ArrayList<>();
                List<Integer> deep = new ArrayList<>();
                for (Entry e : here) { names.add(e.title); deep.add(e.deep); }
                Book.Chapter c = chapter("", ps.subList(from.get(i), i + 1 < from.size() ? from.get(i + 1) : ps.size()));
                Toc.name(c, names, deep);
                b.chapters.add(c);
            }
        }
    }

    /** Leaves out the names of short sections in the middle of a file: "1.1 At the station" is no chapter. */
    private static void thin(java.util.TreeMap<Integer, List<Entry>> cuts, List<String> ps) {
        if (cuts.size() < 2) return;
        int letters = 0;
        for (String p : ps) letters += p.length();
        if (letters / cuts.size() >= LONG) return;
        int top = Integer.MAX_VALUE, first = cuts.firstKey();
        for (List<Entry> l : cuts.values()) for (Entry e : l) top = Math.min(top, e.deep);
        int above = top;
        int tops = 0;
        for (List<Entry> l : cuts.values()) if (l.stream().anyMatch(e -> e.deep == above)) tops++;
        boolean one = tops > 1;                                               // the whole book in one file: its first level is the chapters
        cuts.entrySet().removeIf(x -> x.getKey() != first && x.getValue().stream().noneMatch(e -> Toc.parse(e.title).kind != Toc.NONE || one && e.deep == above));
    }

    private static Book.Chapter chapter(String title, List<String> ps) {
        Book.Chapter c = new Book.Chapter(Toc.cut(title));
        c.paras.addAll(ps);
        return c;
    }

    /** Fills PS with the paragraphs of a page; returns at which of them the places start that the entries name. */
    private static Map<String, Integer> places(String page, List<Entry> es, List<String> ps) {
        Map<String, Integer> out = new HashMap<>();
        Set<String> want = new HashSet<>();
        for (Entry e : es) if (!e.id.isEmpty()) want.add(e.id);
        if (want.isEmpty()) { ps.addAll(Book.htmlParas(page)); return out; }
        List<String> ids = new ArrayList<>();
        StringBuilder s = new StringBuilder();
        Matcher m = ID.matcher(page);
        int at = 0;
        while (m.find()) {
            String id = m.group(1) != null ? m.group(1) : m.group(2);
            if (!want.contains(id) || ids.contains(id)) continue;
            s.append(page, at, m.end()).append('\uE000').append(ids.size()).append('\uE001');      // a mark in the text, after the tag
            at = m.end();
            ids.add(id);
        }
        s.append(page.substring(at));
        Matcher k;
        for (String block : Book.blocks(s.toString())) {
            String t = Book.text(block);
            k = MARK.matcher(t);
            while (k.find()) out.putIfAbsent(ids.get(Integer.parseInt(k.group(1))), ps.size());
            t = MARK.matcher(t).replaceAll("").trim();
            if (!t.isEmpty()) ps.add(t);
        }
        return out;
    }

    private static final Pattern MARK = Pattern.compile("\uE000(\\d+)\uE001");
}
