package com.batchmine.pocket.core;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** How the books of the Read library are found, sorted and put in groups (24 Dec 2026): the orders, groups and lists of the PC's library
 *  (mine_gui_readlib.js, mine_gui_shelves.js) with the same names, and a few more. No Android in here. */
public final class BookSort {
    private BookSort() { }

    /** One book as the library sees it, on the phone or only on the PC. */
    public static class Row {
        public String id = "", title = "", author = "", level = "", kind = "book", series = "";
        public List<String> tags = new ArrayList<>(), shelves = new ArrayList<>();
        public int known = -1;                      // % of its words you know, -1 = not counted
        public int year, stars, chapters;
        public long chars;                          // the letters of its text, 0 = not known
        public float read;                          // 0..1
        public long last, added;                    // ms, 0 = never / not known
        public int put;                             // 0 reading, 1 finished, 2 put away
        public boolean here = true, audio;          // on the phone; has an audiobook

        public boolean begun() { return last > 0 && read > 0.0005f; }
    }

    public static final String[][] SORTS = {{"recent", "Last read"}, {"added", "Last added"}, {"easy", "Easiest first"}, {"hard", "Hardest first"}, {"fit", "Best for learning"},
            {"title", "Title"}, {"author", "Author"}, {"most", "Most read"}, {"least", "Least read"}, {"short", "Shortest first"}, {"long", "Longest first"},
            {"stars", "Your stars"}, {"new", "Newest book first"}, {"old", "Oldest book first"}};
    public static final String[][] GROUPS = {{"none", "No groups"}, {"status", "Status"}, {"shelves", "My shelves"}, {"series", "Series"}, {"author", "Author"},
            {"ease", "How easy"}, {"level", "Level"}, {"tag", "Tag"}};
    /** The lists of the PC's library: everything (without what was put away), reading now, to read, finished, put away. */
    public static final String[] LISTS = {"All", "Reading now", "To read", "Finished", "Put away"};
    /** The PC's bands of how much of a text is known. */
    public static final String[] BANDS = {"Easy", "Comfortable", "Stretch", "Hard"};

    public static int band(int known) { return known < 0 ? -1 : known >= 98 ? 0 : known >= 95 ? 1 : known >= 90 ? 2 : 3; }

    public static boolean inList(Row r, int list) {
        switch (list) {
            case 1: return r.put == 0 && r.begun();
            case 2: return r.put == 0 && !r.begun();
            case 3: return r.put == 1;
            case 4: return r.put == 2;
            default: return r.put != 2;
        }
    }

    /** Whether every word of the search is in its title, author, tags or series (accents and capitals do not matter). */
    public static boolean matches(Row r, String search) {
        String all = Plain.of(r.title + " " + r.author + " " + String.join(" ", r.tags) + " " + r.series + " " + r.level);
        for (String w : Plain.of(search).trim().split("\\s+")) if (!all.contains(w)) return false;
        return true;
    }

    private static final Comparator<Row> TOUCHED = (a, b) -> Long.compare(Math.max(b.last, b.added), Math.max(a.last, a.added));

    /** Sorts in place. What an order needs and a book does not have (no author, not counted, no year) goes to the end. */
    public static void sort(List<? extends Row> rows, String by) {
        Collator c = Collator.getInstance(Locale.ROOT);
        c.setStrength(Collator.PRIMARY);
        Comparator<Row> name = (a, b) -> c.compare(a.title, b.title), k;
        switch (by) {
            case "added": k = (a, b) -> Long.compare(b.added, a.added); break;
            case "easy": k = num(r -> r.known, true); break;
            case "hard": k = num(r -> r.known, false); break;
            case "fit": k = num(r -> r.known < 0 ? -1 : 200 - (r.known > 95 ? (r.known - 95) * 2 : 95 - r.known), true); break;      // about 95 % known teaches most; too easy counts double
            case "title": k = name; break;
            case "author": k = (a, b) -> a.author.isEmpty() || b.author.isEmpty() ? Boolean.compare(a.author.isEmpty(), b.author.isEmpty()) : c.compare(surname(a.author), surname(b.author)); k = k.thenComparing(name); break;
            case "most": k = (a, b) -> Float.compare(b.read, a.read); break;
            case "least": k = (a, b) -> Float.compare(a.read, b.read); break;
            case "short": k = num(r -> r.chars > 0 ? r.chars : -1, false); break;
            case "long": k = num(r -> r.chars > 0 ? r.chars : -1, true); break;
            case "stars": k = num(r -> r.stars > 0 ? r.stars : -1, true); break;
            case "new": k = num(r -> r.year != 0 ? r.year + 10000 : -1, true); break;
            case "old": k = num(r -> r.year != 0 ? r.year + 10000 : -1, false); break;
            default: k = TOUCHED;
        }
        Collections.sort(rows, k.thenComparing(TOUCHED));
    }

    private interface Num { long of(Row r); }

    /** By a number, those without one (-1) last, whichever way round it goes. */
    private static Comparator<Row> num(Num n, boolean big) {
        return (a, b) -> {
            long x = n.of(a), y = n.of(b);
            if (x < 0 || y < 0) return Boolean.compare(x < 0, y < 0);
            return big ? Long.compare(y, x) : Long.compare(x, y);
        };
    }

    /** "Franz Kafka" -> "Kafka Franz": authors are sorted by their last name. "Kafka, Franz" stays. */
    static String surname(String author) {
        String a = author.trim();
        int sp = a.lastIndexOf(' ');
        return a.indexOf(',') > 0 || sp < 0 ? a : a.substring(sp + 1) + " " + a.substring(0, sp);
    }

    /** The books in groups, each keeping the order they came in; groups without a book are left out, "nothing known" is the last one. */
    public static Map<String, List<Row>> group(List<Row> rows, String by, List<String> shelfOrder) {
        Map<String, List<Row>> out = new LinkedHashMap<>();
        List<String> first = new ArrayList<>();
        String rest = "Books";
        switch (by) {
            case "status": first.add("Reading now"); first.add("To read"); first.add("Finished"); first.add("Put away"); break;
            case "shelves": first.addAll(shelfOrder); rest = "On no shelf"; break;
            case "series": rest = "In no series"; break;
            case "author": rest = "Author not known"; break;
            case "ease": Collections.addAll(first, BANDS); rest = "Not counted yet"; break;
            case "level": Collections.addAll(first, "A1", "A2", "B1", "B2", "C1", "C2"); rest = "No level"; break;
            case "tag": rest = "No tags"; break;
            default: out.put("", rows); return out;
        }
        for (String f : first) out.put(f, new ArrayList<>());
        List<Row> other = new ArrayList<>();
        Map<String, List<Row>> more = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Row r : rows) {
            List<String> in = new ArrayList<>();
            if (by.equals("status")) in.add(r.put == 1 ? "Finished" : r.put == 2 ? "Put away" : r.begun() ? "Reading now" : "To read");
            else if (by.equals("shelves")) in.addAll(r.shelves);
            else if (by.equals("series")) in.add(r.series);
            else if (by.equals("author")) in.add(r.author);
            else if (by.equals("ease")) in.add(band(r.known) < 0 ? "" : BANDS[band(r.known)]);
            else if (by.equals("level")) in.add(r.level);
            else in.addAll(r.tags);
            in.removeIf(String::isEmpty);
            if (in.isEmpty()) other.add(r);
            for (String g : in) (out.containsKey(g) ? out.get(g) : more.computeIfAbsent(g, x -> new ArrayList<>())).add(r);
        }
        if (by.equals("author") && more.size() > 3) {                               // authors with one book share a group, or the page is all headings
            List<Row> single = new ArrayList<>();
            for (List<Row> g : more.values()) if (g.size() == 1) single.addAll(g);
            if (single.size() > 1) { more.values().removeIf(g -> g.size() == 1); out.putAll(more); out.put("One book each", single); more.clear(); }
        }
        out.putAll(more);
        out.values().removeIf(List::isEmpty);
        if (!other.isEmpty()) out.put(rest, other);
        return out;
    }

    /** The year in "1925", "c. 1200", "12 Mar 1984" or "8 BC" (then below 0); 0 = none. */
    public static int year(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d{4}").matcher(s == null ? "" : s);
        if (m.find()) return Integer.parseInt(m.group());
        m = java.util.regex.Pattern.compile("(\\d{1,3})\\s*(BC)?").matcher(s == null ? "" : s);
        if (!m.find()) return 0;
        return m.group(2) != null ? -Integer.parseInt(m.group(1)) : Integer.parseInt(m.group(1));
    }

    /** About how many printed pages a text of so many letters has. */
    public static int pages(long chars) { return (int) Math.max(1, Math.round(chars / 1700.0)); }
}
