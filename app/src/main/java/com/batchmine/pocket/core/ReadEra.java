package com.batchmine.pocket.core;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The backup file of the reading app ReadEra (.bak, a zip of JSON files): what it knows of each book, how far it was read, bookmarks, quotes, notes,
 * collections, words (26 Dec 2026). The books themselves are not in it: they lie in a folder of the phone and are found there by size and name.
 */
public final class ReadEra {
    private ReadEra() { }

    /** Thrown where a book or a backup of Glossa was expected and this one came. */
    public static final class IsOne extends IOException {
        public IsOne() { super("This is a backup of ReadEra. Open it under Read → Add a book → From ReadEra."); }
    }

    public static final class Note {
        public String text = "", note = "";
        public double ratio;                         // how far into the book, 0 to 1
        public long at;
    }

    public static final class Word { public String word = "", lang = "", sentence = "", from = ""; public long at; }

    public static final class Rec {
        public String id = "", file = "", format = "", title = "", author = "", desc = "", series = "", review = "";
        public boolean ownTitle;                     // the title was typed in ReadEra
        public long size, last, done;
        public double ratio;
        public int stars;
        public boolean fav, want;
        /** The languages it was given by hand; the one its file claims (often wrong); the one its title is in. */
        public final List<String> langs = new ArrayList<>();
        public String claims = "", guess = "";
        public final List<String> colls = new ArrayList<>();
        public final List<Note> marks = new ArrayList<>(), quotes = new ArrayList<>();

        /** Opened and read in, or something was done with it. */
        public boolean used() { return ratio > 0.003 && last > 0 || done > 0 || fav || want || stars > 0 || !review.isEmpty() || !marks.isEmpty() || !quotes.isEmpty(); }

        /** May it be a book in one of WANT? Its text is asked again when it is read. UNSAID: also when nothing says its language. */
        public boolean may(Set<String> want, boolean unsaid) {
            if (!langs.isEmpty()) { for (String l : langs) if (wants(want, l)) return true; return false; }
            return wants(want, claims) || want.contains(guess) || unsaid && unsaid();
        }

        /** ReadEra has one Greek for old and new. */
        private static boolean wants(Set<String> want, String l) { return want.contains(l) || l.equals("el") && want.contains("grc"); }

        public boolean unsaid() { return langs.isEmpty() && claims.isEmpty() && guess.isEmpty(); }

        /** The language it is counted under: "" when nothing says it. */
        public String lang() { return !langs.isEmpty() ? langs.get(0) : !guess.isEmpty() ? guess : claims; }
    }

    public static final class Data {
        public long made;
        public final List<Rec> books = new ArrayList<>();
        public final List<Word> words = new ArrayList<>();
        public final Map<String, Integer> colls = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);       // collection -> how many books
        public final List<String> folders = new ArrayList<>();                                                  // where ReadEra looked for books
        public int marks, quotes;
    }

    public static boolean is(ZipFile z) { return z.getEntry("colls.json") != null && z.getEntry("docs_1.json") != null; }

    // ---------------------------------------------------------------- reading it
    public static Data read(File f) throws IOException {
        Data d = new Data();
        try (ZipFile z = new ZipFile(f)) {
            if (!is(z)) throw new IOException("This is not a backup of ReadEra. The name of one ends in .bak.");
            d.made = f.lastModified();
            if (z.getEntry("meta.json") != null) try (InputStreamReader in = open(z, "meta.json")) { d.made = (long) Json.num(Json.obj(new Json(in).readValue()).get("date"), d.made); }
            for (ZipEntry e : Collections.list(z.entries())) if (e.getName().matches("docs(_\\d+)?\\.json")) each(z, e.getName(), m -> { Rec r = rec(m); if (r != null) d.books.add(r); });
            Map<String, Rec> by = new HashMap<>();
            for (Rec r : d.books) { by.put(r.id, r); d.marks += r.marks.size(); d.quotes += r.quotes.size(); }
            each(z, "colls.json", m -> {
                String name = Json.str(Json.obj(m.get("data")).get("coll_title"), "").trim();
                if (name.isEmpty()) return;
                int n = 0;
                for (Object o : Json.arr(m.get("docs"))) { Rec r = by.get(String.valueOf(o)); if (r != null) { r.colls.add(name); n++; } }
                if (n > 0) d.colls.merge(name, n, Integer::sum);
            });
            if (z.getEntry("words.json") != null) each(z, "words.json", m -> {
                Map<String, Object> x = Json.obj(m.get("data"));
                Word w = new Word();
                w.word = Json.str(x.get("word_title"), "").trim(); w.lang = code(Json.str(x.get("word_lang"), "")); w.at = (long) Json.num(x.get("word_insert_time"), 0);
                List<Object> c = Json.arr(m.get("ctxs"));
                if (!c.isEmpty()) w.sentence = tidy(Json.str(Json.obj(c.get(0)).get("ctx_title"), ""));
                Rec r = by.get(Json.str(x.get("doc_uri"), ""));
                if (r != null) w.from = r.title;
                if (!w.word.isEmpty()) d.words.add(w);
            });
            if (z.getEntry("prefs.xml") != null) try (InputStreamReader in = open(z, "prefs.xml")) {
                StringBuilder s = new StringBuilder();
                char[] b = new char[4096];
                for (int n; (n = in.read(b)) > 0 && s.length() < 200000; ) s.append(b, 0, n);
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("name=\"pref_scan_scopes_set\">\\[([^\\]]*)]").matcher(s);
                if (m.find()) for (String p : m.group(1).split(", (?=/)")) { String n = p.replaceFirst("^/storage/(emulated/\\d+|[^/]+)/?", ""); if (!n.isEmpty()) d.folders.add(n); }
            }
        } catch (IllegalArgumentException | java.util.zip.ZipException e) { throw new IOException("This file is damaged, or it is not a backup of ReadEra.", e); }
        return d;
    }

    private interface Each { void of(Map<String, Object> m); }

    private static InputStreamReader open(ZipFile z, String name) throws IOException { return new InputStreamReader(z.getInputStream(z.getEntry(name)), StandardCharsets.UTF_8); }

    /** One entry of the list after the other: a big library is tens of megabytes. */
    private static void each(ZipFile z, String name, Each then) throws IOException {
        try (java.io.BufferedReader in = new java.io.BufferedReader(open(z, name), 1 << 16)) {
            Json j = new Json(in);
            j.beginArray();
            while (j.hasNext()) then.of(Json.obj(j.readValue()));
        }
    }

    private static String first(Map<String, Object> d, String a, String b) { String s = Json.str(d.get(a), "").trim(); return s.isEmpty() ? Json.str(d.get(b), "").trim() : s; }

    private static Rec rec(Map<String, Object> m) {
        Map<String, Object> d = Json.obj(m.get("data"));
        if (Json.num(d.get("doc_active"), 1) == 0) return null;                 // deleted in ReadEra
        Rec r = new Rec();
        r.id = Json.str(m.get("uri"), "");
        r.file = Json.str(d.get("doc_file_name_title"), "");
        r.format = Json.str(d.get("doc_format"), "").toLowerCase(Locale.ROOT);
        r.size = (long) Json.num(d.get("doc_file_size"), 0);
        r.ownTitle = !Json.str(d.get("user_title"), "").trim().isEmpty();
        r.title = first(d, "user_title", "doc_title");
        if (r.title.isEmpty()) r.title = r.file;
        r.author = first(d, "user_authors", "doc_authors");
        r.desc = first(d, "user_annotation", "doc_annotation").replaceAll("<[^>]{1,200}>", " ");
        r.series = first(d, "user_series", "doc_series").replaceFirst("\\s*#\\s*[\\d.,]*\\s*$", "");
        r.last = (long) Json.num(d.get("doc_last_read_time"), 0);
        r.done = (long) Json.num(d.get("doc_have_read_time"), 0);
        r.fav = Json.num(d.get("doc_favorites_time"), 0) > 0;
        r.want = Json.num(d.get("doc_to_read_time"), 0) > 0;
        r.stars = (int) Json.num(d.get("doc_rating"), 0);
        r.ratio = ratio(d.get("doc_position"));
        for (String l : Json.str(d.get("user_langs"), "").split("[,; ]+")) { String c = code(l); if (!c.isEmpty() && !r.langs.contains(c)) r.langs.add(c); }
        r.claims = code(Json.str(d.get("doc_lang"), "").split("[,; ]+")[0]);
        r.guess = guess(r.title);
        for (Object o : Json.arr(m.get("bookmarks"))) r.marks.add(note(Json.obj(o)));
        for (Object o : Json.arr(m.get("citations"))) { Note n = note(Json.obj(o)); if (!n.text.isEmpty()) r.quotes.add(n); }
        List<String> rev = new ArrayList<>();
        for (Object o : Json.arr(m.get("reviews"))) {
            Map<String, Object> x = Json.obj(o);
            String t = Json.str(x.get("note_body"), "").trim();
            if (!t.isEmpty()) rev.add(t);
            if (r.stars == 0) r.stars = (int) Json.num(x.get("note_mark"), 0);
        }
        r.review = String.join("\n", rev);
        return r;
    }

    private static double ratio(Object position) {
        try { return Math.max(0, Math.min(1, Json.num(Json.obj(Json.parse(Json.str(position, "{}"))).get("ratio"), 0))); } catch (RuntimeException e) { return 0; }
    }

    private static Note note(Map<String, Object> m) {
        Note n = new Note();
        n.text = tidy(Json.str(m.get("note_body"), ""));
        n.note = Json.str(m.get("note_extra"), "").trim();
        n.ratio = ratio(m.get("note_data"));
        n.at = (long) Json.num(m.get("note_insert_time"), 0);
        return n;
    }

    private static String tidy(String s) { return s.replace("\u00AD", "").replaceAll("\\s+", " ").trim(); }

    // ---------------------------------------------------------------- languages
    private static final Map<String, String> CODES = new HashMap<>();
    static {
        String[] same = {"en eng english", "de deu ger german deutsch", "fr fra fre french français", "es spa spanish español", "it ita italian italiano", "pt por portuguese", "la lat latin", "grc ancient", "el ell gre greek",
                "hr hrv scr croatian hrvatski bs bos sh", "sl slv slovenian slovene", "sk slk slo slovak", "cs ces cze czech", "pl pol polish", "ru rus russian", "uk ukr ukrainian", "bg bul bulgarian", "sr srp serbian",
                "hu hun hungarian magyar", "ro ron rum romanian", "nl nld dut dutch", "ja jpn japanese"};
        for (String s : same) { String[] w = s.split(" "); for (String x : w) CODES.put(x, w[0]); }
    }

    /** "de-DE", "ger", "German" → "de"; "" for none, "und" and the like. A language Glossa does not know stays as it is. */
    static String code(String s) {
        String t = s.trim().toLowerCase(Locale.ROOT).replace('_', '-'), h = t.replaceFirst("-.*", "");
        if (CODES.containsKey(t)) return CODES.get(t);
        if (CODES.containsKey(h)) return CODES.get(h);
        return h.matches("[a-z]{2,3}") && !h.matches("und|unk|mul|zxx|mis") ? h : "";
    }

    /** The language of a title, only when its small words speak for it. */
    static String guess(String title) {
        String t = title.replaceAll("(?i)[_]+", " ").replaceAll(" -- .*", "").replaceAll("(?i)anna.s archive.*", "").replaceAll("\\([^)]*\\)|\\[[^\\]]*]", " ").trim();
        return WhichLang.sure(t);
    }

    /** The language most of the text is in, "" when it does not say: a metadata field or a file name is wrong too often to sort books by. */
    public static String langOf(Book b) {
        List<String> ps = new ArrayList<>();
        for (Book.Chapter c : b.chapters) for (String p : c.paras) if (p.length() >= 80) ps.add(p);
        if (ps.isEmpty()) for (Book.Chapter c : b.chapters) for (String p : c.paras) if (p.length() >= 20) ps.add(p);
        Map<String, Integer> votes = new HashMap<>();
        int n = Math.min(60, ps.size()), all = 0;
        for (int i = 0; i < n; i++) {
            String p = ps.get((int) ((long) i * ps.size() / n)), l = WhichLang.of(p.length() > 600 ? p.substring(0, 600) : p, WhichLang.all(), "-");
            if (l.isEmpty()) continue;
            votes.merge(l, 1, Integer::sum);
            all++;
        }
        String best = "";
        for (Map.Entry<String, Integer> v : votes.entrySet()) if (best.isEmpty() || v.getValue() > votes.get(best)) best = v.getKey();
        return best.isEmpty() || votes.get(best) * 2 <= all ? "" : best;
    }

    /** Which of WANT the book R is in, now that its text is there: "" for none of them. A language given by hand counts most, then the text, then what the file claims. */
    public static String choose(Rec r, String text, Set<String> want) {
        if (!r.langs.isEmpty()) {
            if (r.langs.contains(text) && want.contains(text)) return text;
            for (String l : r.langs) { if (want.contains(l)) return l; if (l.equals("el") && want.contains("grc")) return "grc"; }
            return "";
        }
        if (!text.isEmpty()) return want.contains(text) ? text : "";
        return want.contains(r.claims) ? r.claims : "";
    }

    // ---------------------------------------------------------------- finding the files
    /** The files of the folders, to be asked for the one of a book: the same size and name, else the only one of that size, else the only one of that name. */
    public static final class Files<T> {
        private static final class F<T> { T t; long size; String stem, ext; boolean used; }
        private final Map<Long, List<F<T>>> bySize = new HashMap<>();
        private final Map<String, List<F<T>>> byName = new HashMap<>();
        public int count;

        private static String norm(String s) { return Normalizer.normalize(s, Normalizer.Form.NFC).toLowerCase(Locale.ROOT).trim(); }

        public void add(T t, String name, long size) {
            F<T> f = new F<>();
            int dot = name.lastIndexOf('.');
            f.t = t; f.size = size; f.stem = norm(dot > 0 ? name.substring(0, dot) : name); f.ext = dot > 0 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
            bySize.computeIfAbsent(size, k -> new ArrayList<>()).add(f);
            byName.computeIfAbsent(f.stem, k -> new ArrayList<>()).add(f);
            count++;
        }

        public T find(Rec r) {
            String stem = norm(r.file);
            List<F<T>> same = r.size <= 0 ? new ArrayList<>() : bySize.getOrDefault(r.size, new ArrayList<>()), named = byName.getOrDefault(stem, new ArrayList<>());
            for (F<T> f : same) if (f.stem.equals(stem)) return f.t;
            List<F<T>> fit = new ArrayList<>();
            for (F<T> f : same) if (f.ext.equals(r.format)) fit.add(f);
            if (fit.size() == 1) return fit.get(0).t;
            for (F<T> f : named) if (f.ext.equals(r.format)) fit.add(f);
            return fit.size() == 1 && !same.contains(fit.get(0)) ? fit.get(0).t : null;
        }
    }

    // ---------------------------------------------------------------- places
    /** The places of ReadEra in the text as Glossa has it: a share of the way becomes a paragraph, a quote is looked for around there. */
    public static final class Places {
        private final List<int[]> at = new ArrayList<>();                       // {chapter, paragraph}
        private final int[] from;                                               // where each paragraph begins in LETTERS
        private final Book book;
        private final String letters;

        public Places(Book b) {
            book = b;
            StringBuilder s = new StringBuilder();
            List<Integer> f = new ArrayList<>();
            for (int c = 0; c < b.chapters.size(); c++) for (int p = 0; p < b.chapters.get(c).paras.size(); p++) {
                at.add(new int[]{c, p});
                f.add(s.length());
                letters(b.chapters.get(c).paras.get(p), s);
            }
            letters = s.toString();
            from = f.stream().mapToInt(i -> i).toArray();
        }

        private static void letters(String t, StringBuilder s) { for (int i = 0; i < t.length(); i++) { char c = t.charAt(i); if (Character.isLetterOrDigit(c)) s.append(Character.toLowerCase(c)); } }

        private int para(int letter) { int i = Arrays.binarySearch(from, letter); if (i < 0) i = -i - 2; while (i + 1 < from.length && from[i + 1] == letter) i++; return Math.max(0, i); }

        /** {chapter, paragraph, paragraph counted through the whole book}; null for an empty book. */
        public int[] of(double ratio) {
            if (at.isEmpty()) return null;
            int i = para((int) Math.min(Math.max(0, letters.length() - 1), Math.round(ratio * letters.length())));
            return new int[]{at.get(i)[0], at.get(i)[1], i};
        }

        public int count() { return at.size(); }

        /** The quote Q as highlights {c, p, text}: one for each paragraph it runs through, with exactly the letters of the book. Empty when it is not in the text. */
        public List<Object[]> quote(Note q) {
            List<Object[]> out = new ArrayList<>();
            StringBuilder s = new StringBuilder();
            letters(q.text, s);
            String want = s.toString();
            if (want.length() < 2) return out;
            int near = (int) (q.ratio * letters.length()), a = letters.lastIndexOf(want, near), z = letters.indexOf(want, near), hit = a < 0 ? z : z < 0 || near - a <= z - near ? a : z;
            if (hit < 0) return out;
            int end = hit + want.length();
            for (int i = para(hit); i < from.length && from[i] < end; i++) {
                String t = book.chapters.get(at.get(i)[0]).paras.get(at.get(i)[1]);
                int n = from[i], b = -1, e = -1;
                for (int k = 0; k < t.length(); k++) {
                    if (!Character.isLetterOrDigit(t.charAt(k))) continue;
                    if (n >= hit && n < end) { if (b < 0) b = k; e = k; }
                    n++;
                }
                if (b < 0) continue;
                while (e + 1 < t.length() && ".!?…,;:»”“\"')".indexOf(t.charAt(e + 1)) >= 0 && q.text.indexOf(t.charAt(e + 1), Math.max(0, q.text.length() - 3)) >= 0) e++;
                out.add(new Object[]{at.get(i)[0], at.get(i)[1], t.substring(b, e + 1)});
            }
            return out;
        }
    }

    /** The collections, "favourites" and "to read" as tags. */
    public static List<String> tags(Rec r) {
        Set<String> t = new LinkedHashSet<>();
        for (String c : r.colls) { String x = Meta.tag(c); if (!x.isEmpty()) t.add(x); }
        if (r.fav) t.add("favourites");
        if (r.want) t.add("to read");
        return new ArrayList<>(t);
    }

    /** The same book? A title alone is enough when it is long; a short one needs a name of the author too. */
    public static boolean same(String title, String author, String title2, String author2) {
        String a = Plain.of(title).replaceAll("[^\\p{L}\\p{N}]+", " ").trim(), b = Plain.of(title2).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        if (a.isEmpty() || !a.equals(b)) return false;
        Set<String> x = new LinkedHashSet<>(Arrays.asList(Plain.of(author).split("[^\\p{L}]+"))), y = new LinkedHashSet<>(Arrays.asList(Plain.of(author2).split("[^\\p{L}]+")));
        x.removeIf(w -> w.length() < 3); y.removeIf(w -> w.length() < 3);
        if (x.isEmpty() || y.isEmpty()) return a.length() >= 12;
        x.retainAll(y);
        return !x.isEmpty();
    }

    /** Languages of the books, the one with most books first. */
    public static Map<String, Integer> langs(List<Rec> rs) {
        Map<String, Integer> n = new HashMap<>();
        for (Rec r : rs) { Set<String> s = new LinkedHashSet<>(r.langs); if (s.isEmpty() && !r.lang().isEmpty()) s.add(r.lang()); for (String l : s) n.merge(l, 1, Integer::sum); }
        List<String> k = new ArrayList<>(n.keySet());
        k.sort((a, b) -> n.get(b) - n.get(a) != 0 ? n.get(b) - n.get(a) : a.compareTo(b));
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String x : k) out.put(x, n.get(x));
        return out;
    }
}
