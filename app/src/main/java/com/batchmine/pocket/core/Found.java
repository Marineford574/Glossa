package com.batchmine.pocket.core;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** What the internet says about a book or a series (25 Dec 2026): its cover, who made it, when, what it is about. Books: Open Library and the book shop of
 *  Apple in the language's country; series: TVmaze; and the PC's own picture search (TMDB, AniList …). None of them needs a key. */
public final class Found {
    private Found() { }

    public static final class Hit {
        public String title = "", who = "", year = "", desc = "", small = "", big = "", from = "", country = "", orig = "", lang = "";
        public List<String> tags = new ArrayList<>();
    }

    private static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (UnsupportedEncodingException e) { return s; } }

    /** The country whose shop has books in LANG. */
    static String shop(String lang) {
        String[][] of = {{"it", "it"}, {"de", "de"}, {"fr", "fr"}, {"es", "es"}, {"hr", "hr"}, {"pt", "pt"}, {"nl", "nl"}, {"ja", "jp"}, {"hu", "hu"}, {"bg", "bg"}, {"sk", "sk"}, {"sl", "si"}, {"en", "gb"}, {"la", "it"}, {"grc", "gr"}, {"el", "gr"}, {"pl", "pl"}, {"cs", "cz"}};
        for (String[] x : of) if (x[0].equals(lang)) return x[1];
        return "us";
    }

    public static String openLibraryUrl(String q, String lang) {
        return "https://openlibrary.org/search.json?q=" + enc(q) + (lang.length() == 2 ? "&lang=" + lang : "") + "&fields=" + enc("key,title,author_name,first_publish_year,cover_i") + "&limit=24";
    }

    public static String appleUrl(String q, String lang) { return "https://itunes.apple.com/search?media=ebook&limit=24&country=" + shop(lang) + "&term=" + enc(q); }

    public static String tvmazeUrl(String q) { return "https://api.tvmaze.com/search/shows?q=" + enc(q); }

    /** Text without the tags and signs of a web page. */
    static String plain(String html) {
        return html == null ? "" : html.replaceAll("(?i)<br\\s*/?>|</p>|</div>", "\n").replaceAll("<[^>]*>", "").replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replaceAll("[ \\t]+", " ").replaceAll(" ?\\n[\\n ]*", "\n").trim();
    }

    private static String year(String date) { return date != null && date.matches("\\d{4}.*") ? date.substring(0, 4) : ""; }

    public static List<Hit> openLibrary(Map<String, Object> m) {
        List<Hit> out = new ArrayList<>();
        for (Object o : Json.arr(m.get("docs"))) {
            Map<String, Object> d = Json.obj(o);
            Hit h = new Hit();
            h.from = "Open Library";
            h.title = Json.str(d.get("title"), "");
            List<Object> who = Json.arr(d.get("author_name"));
            h.who = who.isEmpty() ? "" : Json.str(who.get(0), "");
            int y = (int) Json.num(d.get("first_publish_year"), 0);
            h.year = y > 0 ? String.valueOf(y) : "";
            long c = (long) Json.num(d.get("cover_i"), 0);
            if (c > 0) { h.small = "https://covers.openlibrary.org/b/id/" + c + "-M.jpg"; h.big = "https://covers.openlibrary.org/b/id/" + c + "-L.jpg"; }
            if (!h.title.isEmpty()) out.add(h);
        }
        return out;
    }

    public static List<Hit> apple(Map<String, Object> m) {
        List<Hit> out = new ArrayList<>();
        for (Object o : Json.arr(m.get("results"))) {
            Map<String, Object> d = Json.obj(o);
            Hit h = new Hit();
            h.from = "Apple Books";
            h.title = Json.str(d.get("trackName"), "");
            h.who = Json.str(d.get("artistName"), "");
            h.year = "";                                                   // (the shop only knows when its file came out, not the book)
            h.desc = plain(Json.str(d.get("description"), ""));
            for (Object g : Json.arr(d.get("genres"))) { String t = Meta.tag(Json.str(g, "")); if (!t.isEmpty() && !t.matches("books?|libri|bücher|livres|libros|ebooks?") && h.tags.size() < 5) h.tags.add(t); }
            String a = Json.str(d.get("artworkUrl100"), "");
            if (a.contains("100x100")) { h.small = a.replace("100x100", "200x200"); h.big = a.replace("100x100", "600x600"); } else h.small = h.big = a;
            if (!h.title.isEmpty()) out.add(h);
        }
        return out;
    }

    /** The answer is a list: [{"score": …, "show": {…}}]. */
    public static List<Hit> tvmaze(Object list) {
        List<Hit> out = new ArrayList<>();
        for (Object o : Json.arr(list)) {
            Map<String, Object> d = Json.obj(Json.obj(o).get("show")), net = Json.obj(d.get("network")), web = Json.obj(d.get("webChannel")), img = Json.obj(d.get("image"));
            Hit h = new Hit();
            h.from = "TVmaze";
            h.title = Json.str(d.get("name"), "");
            h.who = Json.str((net.isEmpty() ? web : net).get("name"), "");
            h.country = Json.str(Json.obj((net.isEmpty() ? web : net).get("country")).get("name"), "");
            h.year = year(Json.str(d.get("premiered"), ""));
            String end = year(Json.str(d.get("ended"), ""));
            if (!h.year.isEmpty() && !end.isEmpty() && !end.equals(h.year)) h.year += "–" + end;
            h.lang = Json.str(d.get("language"), "");
            h.desc = plain(Json.str(d.get("summary"), ""));
            for (Object g : Json.arr(d.get("genres"))) { String t = Meta.tag(Json.str(g, "")); if (!t.isEmpty()) h.tags.add(t); }
            h.small = Json.str(img.get("medium"), "");
            h.big = Json.str(img.get("original"), h.small);
            if (!h.title.isEmpty()) out.add(h);
        }
        return out;
    }

    /** The PC's picture search: {"images": [{"thumb", "url", "title", "from"}]}. */
    public static List<Hit> pc(Map<String, Object> m) {
        List<Hit> out = new ArrayList<>();
        for (Object o : Json.arr(m.get("images"))) {
            Map<String, Object> d = Json.obj(o);
            Hit h = new Hit();
            h.title = Json.str(d.get("title"), "");
            h.from = Json.str(d.get("from"), "the PC");
            h.big = Json.str(d.get("url"), "");
            h.small = Json.str(d.get("thumb"), h.big);
            if (h.big.matches("(?i)https?://.*")) out.add(h);
        }
        return out;
    }
}
