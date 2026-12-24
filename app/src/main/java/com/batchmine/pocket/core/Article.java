package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The text of a web page without its menus, adverts and comments, so that it can be read like a book (24 Dec 2026).
 * Every paragraph counts for the box it stands in, and half for the box around that; the box with the most text is the article.
 */
public final class Article {
    private Article() { }

    private static final Set<String> SKIP = new HashSet<>(Arrays.asList("script", "style", "noscript", "template", "svg", "math", "iframe", "form", "button", "select", "textarea", "nav", "aside", "footer", "dialog", "video", "audio", "rt", "rp", "sup", "head")),
            VOID = new HashSet<>(Arrays.asList("br", "img", "hr", "input", "meta", "link", "source", "wbr", "area", "base", "col", "embed", "track", "param")),
            BLOCK = new HashSet<>(Arrays.asList("p", "h1", "h2", "h3", "h4", "h5", "h6", "li", "blockquote", "pre", "dt", "dd", "figcaption", "td", "th", "div", "section", "article", "main", "header", "body", "ul", "ol", "dl", "table", "tr", "figure", "center"));
    private static final Pattern NOISE = Pattern.compile("(?:^|[\\s_-])(?:comments?|respond|share|sharing|social|related|recommended?|recirc|newsletter|subscribe|subscription|promo|sidebar|breadcrumbs?|cookies?|consent|advert\\w*|ads?|sponsor\\w*|popup|modal|menu|navbox|toolbar|pagination|tags?|byline|author-bio|mw-editsection|reference|reflist|infobox|toc|hatnote|noprint)(?:$|[\\s_-])", Pattern.CASE_INSENSITIVE);

    private static final class Node {
        final Node up; final String tag; double score;
        Node(Node up, String tag) { this.up = up; this.tag = tag; }
        boolean in(Node n) { for (Node x = this; x != null; x = x.up) if (x == n) return true; return false; }
    }

    private static final class Piece {
        final Node box; final String tag, text; final int linked;
        Piece(Node box, String tag, String text, int linked) { this.box = box; this.tag = tag; this.text = text; this.linked = linked; }
    }

    /** The page as a book of one chapter; no chapters when there is no text to read in it. URL: for the name, when the page has none. */
    public static Book parse(String html, String url) {
        Book b = parse(html, url, true);
        if (chars(b) < 600) {                                      // a page may name the box around everything "with-sidebar": once more, without going by such names
            Book all = parse(html, url, false);
            if (chars(all) > chars(b) * 3) return all;
        }
        return b;
    }

    private static int chars(Book b) { int n = 0; for (Book.Chapter c : b.chapters) for (String p : c.paras) n += p.length(); return n; }

    private static Book parse(String html, String url, boolean names) {
        Book b = new Book();
        b.source = url;
        b.lang = lang(html);
        List<Piece> ps = pieces(html, names);
        Node best = null;
        Set<Node> seen = new HashSet<>();
        for (Piece p : ps) {
            int n = p.text.length() - p.linked;
            if (n < 40 || p.linked > p.text.length() / 2 || p.tag.startsWith("h")) continue;
            double s = n;
            int k = 0;
            for (Node x = p.box; x != null && k < 5; x = x.up) {
                if (!boxed(x.tag)) continue;                     // (the paragraph itself, a list: the box around it counts)
                x.score += k == 0 ? s : s / (k + 1);
                seen.add(x);
                k++;
            }
        }
        for (Node x : seen) if (best == null || x.score > best.score) best = x;
        String title = title(html, ps);
        b.title = title.isEmpty() ? host(url) : title;
        if (best == null) return b;
        Book.Chapter c = new Book.Chapter(b.title);
        int chars = 0;
        String last = "";
        for (Piece p : ps) {
            if (!p.box.in(best) || p.text.equals(last)) continue;
            if (p.linked > p.text.length() * 0.6 && p.text.length() < 200) continue;      // "Read also: …", lists of links
            if (c.paras.isEmpty() && p.text.equalsIgnoreCase(b.title)) continue;           // the title is over the text already
            c.paras.add(p.text);
            chars += p.text.length();
            last = p.text;
        }
        while (!c.paras.isEmpty() && heading(ps, c.paras.get(c.paras.size() - 1))) c.paras.remove(c.paras.size() - 1);      // "References" with nothing under it
        if (chars >= 80) b.chapters.add(c);
        return b;
    }

    private static boolean boxed(String t) { return t.equals("div") || t.equals("section") || t.equals("article") || t.equals("main") || t.equals("body") || t.equals("td") || t.equals("center"); }

    private static boolean heading(List<Piece> ps, String text) {
        for (Piece p : ps) if (p.text.equals(text)) return p.tag.matches("h[1-6]");
        return false;
    }

    /** The blocks of text in the order of the page, each with the box it stands in and how much of it is links. */
    private static List<Piece> pieces(String html, boolean names) {
        List<Piece> out = new ArrayList<>();
        String s = html.replaceAll("(?s)<!--.*?-->", "").replaceAll("(?is)<(script|style|noscript|template)\\b[^>]*>.*?</\\1\\s*>", " ");
        Node at = new Node(null, "body");
        Node skip = null;                                          // inside a part that is left out
        StringBuilder text = new StringBuilder();
        StringBuilder link = new StringBuilder();
        int links = 0;
        Matcher m = Pattern.compile("<(/?)([a-zA-Z][a-zA-Z0-9]*)((?:[^>\"']|\"[^\"]*\"|'[^']*')*)>").matcher(s);
        int from = 0;
        while (true) {
            boolean more = m.find();
            String t = s.substring(from, more ? m.start() : s.length());
            if (skip == null) { text.append(t); if (links > 0) link.append(t); }
            if (!more) break;
            from = m.end();
            boolean close = !m.group(1).isEmpty();
            String tag = m.group(2).toLowerCase(Locale.ROOT), atts = m.group(3);
            if (tag.equals("br")) { if (skip == null) text.append('\n'); continue; }
            if (VOID.contains(tag)) continue;
            if (tag.equals("a")) { links = close ? 0 : 1; }
            if (BLOCK.contains(tag) && skip == null) flush(out, at, text, link);
            if (!close) {
                if (tag.equals("p") || tag.equals("li")) {                 // <p> and <li> are often not closed
                    for (Node x = at; x != null && !boxed(x.tag) && !x.tag.equals("ul") && !x.tag.equals("ol"); x = x.up) if (x.tag.equals(tag)) { at = x.up; break; }
                }
                at = new Node(at, tag);
                if (skip == null && !tag.equals("body") && !tag.equals("html") && (SKIP.contains(tag) || names && !tag.equals("article") && !tag.equals("main") && NOISE.matcher(cls(atts)).find() || atts.matches("(?is).*\\saria-hidden\\s*=\\s*[\"']?true.*") || atts.matches("(?is).*\\sstyle\\s*=\\s*[\"'][^\"']*display\\s*:\\s*none.*"))) skip = at;
            } else {
                Node x = at;
                while (x != null && !x.tag.equals(tag)) x = x.up;
                if (x == null || x.up == null) continue;                    // closes nothing that is open
                if (skip != null && !(x != skip && x.in(skip))) skip = null;
                at = x.up;
            }
        }
        flush(out, at, text, link);
        return out;
    }

    private static void flush(List<Piece> out, Node at, StringBuilder text, StringBuilder link) {
        String all = text.toString();
        int linked = Book.text(link.toString()).length();
        text.setLength(0); link.setLength(0);
        Node box = at;
        while (box.up != null && !BLOCK.contains(box.tag)) box = box.up;
        for (String one : all.split("\\n[ \\t]*\\n")) {                       // two line ends (<br><br>) part paragraphs, when a page has no <p>
            String t = entities(one);
            if (t.isEmpty() || !t.matches("(?s).*\\p{L}.*")) continue;
            out.add(new Piece(box, box.tag, t, Math.min(linked, t.length())));
        }
    }

    private static final String[][] NAMED = {{"mdash", "—"}, {"ndash", "–"}, {"hellip", "…"}, {"laquo", "«"}, {"raquo", "»"}, {"ldquo", "“"}, {"rdquo", "”"}, {"bdquo", "„"}, {"lsquo", "‘"}, {"rsquo", "’"}, {"sbquo", "‚"},
            {"lsaquo", "‹"}, {"rsaquo", "›"}, {"euro", "€"}, {"deg", "°"}, {"middot", "·"}, {"bull", "•"}, {"thinsp", " "}, {"ensp", " "}, {"emsp", " "}, {"iexcl", "¡"}, {"iquest", "¿"}, {"szlig", "ß"}, {"copy", "©"}, {"ordm", "º"}, {"ordf", "ª"},
            {"aelig", "æ"}, {"AElig", "Æ"}, {"oelig", "œ"}, {"OElig", "Œ"}, {"oslash", "ø"}, {"Oslash", "Ø"}, {"scaron", "š"}, {"Scaron", "Š"}, {"zwnj", ""}, {"zwj", ""}};
    private static final Pattern ACCENT = Pattern.compile("&([A-Za-z])(grave|acute|circ|tilde|uml|ring|cedil|caron);");

    /** The words of a piece of HTML, its &-names read. */
    static String entities(String html) {
        String t = html;
        if (t.indexOf('&') >= 0) {
            for (String[] n : NAMED) t = t.replace("&" + n[0] + ";", n[1]);
            Matcher m = ACCENT.matcher(t);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                String mark = "\u0300\u0301\u0302\u0303\u0308\u030A\u0327\u030C".substring(Arrays.asList("grave", "acute", "circ", "tilde", "uml", "ring", "cedil", "caron").indexOf(m.group(2))).substring(0, 1);
                m.appendReplacement(sb, java.text.Normalizer.normalize(m.group(1) + mark, java.text.Normalizer.Form.NFC));
            }
            m.appendTail(sb);
            t = sb.toString();
        }
        return Book.text(t);
    }

    private static String cls(String atts) {
        StringBuilder sb = new StringBuilder();
        Matcher m = Pattern.compile("(?i)\\s(?:class|id|role)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))").matcher(atts);
        while (m.find()) for (int i = 1; i <= 3; i++) if (m.group(i) != null) sb.append(m.group(i)).append(' ');
        return sb.toString();
    }

    private static String title(String html, List<Piece> ps) {
        Matcher m = Pattern.compile("(?is)<meta\\b[^>]*(?:property|name)\\s*=\\s*[\"']og:title[\"'][^>]*>").matcher(html);
        if (m.find()) {
            Matcher c = Pattern.compile("(?is)\\scontent\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").matcher(m.group());
            if (c.find()) { String t = entities(c.group(1) != null ? c.group(1) : c.group(2)); if (!t.isEmpty()) return t; }
        }
        for (Piece p : ps) if (p.tag.equals("h1") && p.text.length() < 250) return p.text;
        m = Pattern.compile("(?is)<title[^>]*>(.*?)</title>").matcher(html);
        return m.find() ? entities(m.group(1)) : "";
    }

    /** "it" from lang="it-IT" on the page; empty when it does not say. */
    static String lang(String html) {
        Matcher m = Pattern.compile("(?is)<html\\b[^>]*\\slang\\s*=\\s*[\"']?([a-z]{2,3})\\b").matcher(html);
        return m.find() ? m.group(1).toLowerCase(Locale.ROOT) : "";
    }

    static String host(String url) { return url.replaceFirst("^[a-zA-Z]+://(?:www\\.)?", "").replaceFirst("[/?#:].*$", ""); }

    /** The page's bytes as text: the encoding of the answer's header, else the one the page names, else as a text file is read. */
    public static String decode(byte[] raw, String contentType) {
        Matcher m = Pattern.compile("(?i)charset\\s*=\\s*[\"']?([\\w-]+)").matcher(contentType == null ? "" : contentType);
        String cs = m.find() ? m.group(1) : "";
        if (cs.isEmpty()) {
            m = Pattern.compile("(?i)<meta\\b[^>]*charset\\s*=\\s*[\"']?([\\w-]+)").matcher(new String(raw, 0, Math.min(raw.length, 4096), java.nio.charset.StandardCharsets.ISO_8859_1));
            if (m.find()) cs = m.group(1);
        }
        try { if (!cs.isEmpty()) return new String(raw, java.nio.charset.Charset.forName(cs)); } catch (IllegalArgumentException ignored) { /* an unknown name */ }
        return Book.decode(raw);
    }

    /** The link in a shared text ("Title https://…", as apps share a page); null when it is a text of its own with a link in it. */
    public static String link(String shared) {
        String s = shared == null ? "" : shared.trim();
        Matcher m = Pattern.compile("(?s)^(.{0,200}?)\\s*(https?://\\S+)$").matcher(s);
        if (!m.find()) return null;
        String before = m.group(1).trim();
        if (before.matches("(?s)[\"“„«].*") || m.group(2).contains("#:~:text=")) return null;       // a chosen passage with where it is from
        return m.group(2);
    }

    /** Whether the link is to a site of videos: that goes to the PC, not into the reader. */
    public static boolean video(String url) {
        return host(url).toLowerCase(Locale.ROOT).matches("(?:.*\\.)?(?:youtube\\.com|youtu\\.be|vimeo\\.com|dailymotion\\.com|twitch\\.tv|tiktok\\.com|raiplay\\.it|ardmediathek\\.de|zdf\\.de|arte\\.tv|netflix\\.com|instagram\\.com)")
                || url.toLowerCase(Locale.ROOT).matches("[^?#]*\\.(?:mp4|mkv|webm|m3u8|mov)(?:[?#].*)?");
    }
}
