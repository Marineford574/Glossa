package com.batchmine.pocket.core;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A feed (RSS 2.0, RSS 1.0 or Atom) read by the phone itself: the episodes of a podcast, the articles of a site (24 Dec 2026).
 * It does not mind a small mistake in the file, as an XML reader would, and it never fetches anything a file points to.
 */
public final class Feed {
    /** MOVED: the new address the feed names itself by. */
    public String title = "", author = "", image = "", lang = "", moved = "";
    public final List<Item> items = new ArrayList<>();

    public static final class Item {
        /** GUID: what the feed calls it; AUDIO: the address of its sound; HTML: its text, as far as the feed has it. */
        public String title = "", link = "", guid = "", audio = "", html = "";
        public long date, size;                                  // seconds since 1970 (0: not said); bytes
        public double dur;
    }

    private static final int MOST = 300;

    private static final class Node {
        final String name, atts;
        final Node up;
        final List<Node> kids = new ArrayList<>();
        final StringBuilder text = new StringBuilder();
        Node(String name, String atts, Node up) { this.name = name; this.atts = atts; this.up = up; if (up != null) up.kids.add(this); }

        /** The first of the children called one of NAMES, in the order of the names. */
        Node kid(String... names) {
            for (String n : names) for (Node k : kids) if (k.name.equals(n)) return k;
            return null;
        }

        String of(String... names) {
            for (String n : names) for (Node k : kids) if (k.name.equals(n)) { String t = k.all().trim(); if (!t.isEmpty()) return t; }
            return "";
        }

        /** Its text; what stands in it as tags (an article in an Atom feed) comes as tags again. */
        String all() {
            if (kids.isEmpty()) return text.toString();
            StringBuilder sb = new StringBuilder(text);
            for (Node k : kids) sb.append('<').append(k.name).append('>').append(k.all()).append("</").append(k.name).append('>');
            return sb.toString();
        }

        String att(String a) {
            Matcher m = Pattern.compile("(?i)(?:^|\\s)" + a + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").matcher(atts);
            return m.find() ? plain(m.group(1) != null ? m.group(1) : m.group(2)).trim() : "";
        }
    }

    /** The name the PC gives a feed (its address) or an episode (its guid): both have to come to the same. */
    public static String id(String s) {
        try {
            StringBuilder sb = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8))) sb.append(String.format("%02x", b));
            return sb.substring(0, 12);
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** A feed's address as the PC keeps it (feed:// and pcast:// are https); null when it is none. */
    public static String address(String u) {
        String s = u == null ? "" : u.trim();
        if (s.matches("(?i)(feed|itpc|pcast)://.*")) s = "https://" + s.substring(s.indexOf("://") + 3);
        return s.matches("(?i)https?://[^\\s/]+\\S*") && s.length() <= 2000 ? s : null;
    }

    public static Feed parse(byte[] raw, String contentType) throws IOException {
        Matcher m = Pattern.compile("^[^<]{0,8}<\\?xml[^>]*encoding\\s*=\\s*[\"']([\\w-]+)").matcher(new String(raw, 0, Math.min(raw.length, 300), StandardCharsets.ISO_8859_1));
        String s = null;
        if (m.find()) try { s = new String(raw, Charset.forName(m.group(1))); } catch (IllegalArgumentException ignored) { /* an unknown name */ }
        return parse(s != null ? s : Article.decode(raw, contentType));
    }

    public static Feed parse(String xml) throws IOException {
        Node root = tree(xml), top = root.kid("rss", "rdf:rdf", "feed");
        if (top == null) throw new IOException("This is not a feed (RSS or Atom).");
        boolean atom = top.name.equals("feed");
        Node ch = atom ? top : top.kid("channel");
        if (ch == null) throw new IOException("This feed is empty.");
        Feed f = new Feed();
        f.title = words(ch.of("title"));
        Node au = ch.kid("author");
        f.author = words(ch.of("itunes:author", "managingeditor"));
        if (f.author.isEmpty() && au != null) f.author = words(au.kids.isEmpty() ? au.all() : au.of("name"));
        Node im = ch.kid("itunes:image"), im2 = ch.kid("image");
        f.image = im != null && !im.att("href").isEmpty() ? im.att("href") : im2 != null ? im2.of("url") : ch.of("logo", "icon");
        f.lang = ch.of("language").toLowerCase(Locale.ROOT).split("[-_]")[0];
        if (f.lang.isEmpty()) f.lang = ch.att("xml:lang").toLowerCase(Locale.ROOT).split("[-_]")[0];
        if (f.lang.length() > 3) f.lang = f.lang.substring(0, 3);
        f.moved = ch.of("itunes:new-feed-url");
        List<Node> its = new ArrayList<>();
        for (Node k : ch.kids) if (k.name.equals(atom ? "entry" : "item")) its.add(k);
        if (its.isEmpty()) for (Node k : top.kids) if (k.name.equals("item")) its.add(k);          // RSS 1.0
        for (Node n : its.subList(0, Math.min(MOST, its.size()))) f.items.add(item(n, atom));
        return f;
    }

    private static Item item(Node n, boolean atom) {
        Item i = new Item();
        i.title = words(n.of("title"));
        for (Node k : n.kids) {
            if (k.name.equals("enclosure") && i.audio.isEmpty()) { i.audio = k.att("url"); i.size = num(k.att("length")); }
            if (k.name.equals("media:content") && i.audio.isEmpty() && k.att("type").startsWith("audio")) { i.audio = k.att("url"); i.size = num(k.att("filesize")); }
            if (!k.name.equals("link")) continue;
            String rel = k.att("rel"), href = k.att("href");
            if (rel.equals("enclosure")) { if (i.audio.isEmpty()) { i.audio = href; i.size = num(k.att("length")); } }
            else if (i.link.isEmpty() && (rel.isEmpty() || rel.equals("alternate"))) i.link = !href.isEmpty() ? href : k.all().trim();
        }
        i.guid = n.of("guid", "id");
        if (i.guid.isEmpty()) i.guid = i.audio;
        if (!atom && i.link.isEmpty() && i.guid.matches("(?i)https?://\\S+")) i.link = i.guid;
        i.date = date(n.of("pubdate", "published", "updated", "dc:date"));
        i.dur = duration(n.of("itunes:duration"));
        String a = n.of("content:encoded", "content"), b = n.of("description", "summary");
        i.html = a.length() >= b.length() ? a : b;
        return i;
    }

    /** The feed a page names in its head ("https://site.it" -> its RSS); null when it names none. */
    public static String of(String html, String url) {
        Matcher m = Pattern.compile("(?is)<link\\b[^>]*>").matcher(html);
        while (m.find()) {
            Node l = new Node("link", m.group().substring(5, m.group().length() - 1), null);
            if (!l.att("type").toLowerCase(Locale.ROOT).matches("application/(rss|atom)\\+xml") || l.att("href").isEmpty() || l.att("title").matches("(?i).*(comment|kommentar|commenti).*")) continue;
            try { return new java.net.URL(new java.net.URL(url), l.att("href")).toString(); } catch (java.net.MalformedURLException ignored) { /* the next one */ }
        }
        return null;
    }

    private static long num(String s) { try { return Long.parseLong(s.trim()); } catch (NumberFormatException e) { return 0; } }

    /** HTML or plain text -> one line of plain text. */
    private static String words(String s) { return Article.entities(s.replaceAll("<[^>]+>", " ")).replaceAll("\\s+", " ").trim(); }

    static double duration(String s) {
        double t = 0;
        try { for (String p : s.trim().split(":")) t = t * 60 + (p.isEmpty() ? 0 : Double.parseDouble(p)); }
        catch (NumberFormatException e) { return 0; }
        return t;
    }

    private static final List<String> MONTHS = Arrays.asList("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec");
    private static final Pattern MAIL = Pattern.compile("(\\d{1,2})\\s+([A-Za-z]{3})[a-z]*\\.?\\s+(\\d{2,4})(?:\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?\\s*([+-]\\d{2}:?\\d{2}|[A-Z]{1,4})?");
    private static final Pattern ISO = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2}))?(?:\\.\\d+)?)?\\s*(Z|[+-]\\d{2}:?\\d{2})?");

    /** "Tue, 24 Dec 2026 08:00:00 +0100" or "2026-12-24T08:00:00Z" in seconds since 1970; 0 when it cannot be read. */
    static long date(String s) {
        Matcher i = ISO.matcher(s), m = MAIL.matcher(s);
        boolean iso = i.find();
        if (!iso && !m.find()) return 0;
        Matcher x = iso ? i : m;
        int year = Integer.parseInt(x.group(iso ? 1 : 3)), month = iso ? Integer.parseInt(x.group(2)) - 1 : MONTHS.indexOf(x.group(2).toLowerCase(Locale.ROOT)), day = Integer.parseInt(x.group(iso ? 3 : 1));
        if (month < 0) return 0;
        if (year < 100) year += 2000;
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT);
        c.clear();
        c.set(year, month, day, part(x.group(4)), part(x.group(5)), part(x.group(6)));
        String z = x.group(7) == null ? "" : x.group(7).replace(":", "");
        long off = 0;
        if (z.matches("[+-]\\d{4}")) off = (z.charAt(0) == '-' ? -1 : 1) * (Integer.parseInt(z.substring(1, 3)) * 3600L + Integer.parseInt(z.substring(3)) * 60L);
        else if (US.containsKey(z)) off = US.get(z) * 3600L;
        return c.getTimeInMillis() / 1000 - off;
    }

    private static final Map<String, Integer> US = new HashMap<>();
    static { String[] n = {"EDT", "EST", "CDT", "CST", "MDT", "MST", "PDT", "PST"}; int[] h = {-4, -5, -5, -6, -6, -7, -7, -8}; for (int k = 0; k < n.length; k++) US.put(n[k], h[k]); US.put("CET", 1); US.put("CEST", 2); }

    private static int part(String s) { return s == null ? 0 : Integer.parseInt(s); }

    // ---------------------------------------------------------------- the file as a tree
    private static Node tree(String x) {
        Node root = new Node("", "", null), at = root;
        int i = 0, n = x.length();
        while (i < n) {
            int lt = x.indexOf('<', i);
            if (lt < 0) break;
            if (lt > i) at.text.append(plain(x.substring(i, lt)));
            if (x.startsWith("<![CDATA[", lt)) {
                int e = x.indexOf("]]>", lt + 9);
                at.text.append(x, lt + 9, e < 0 ? n : e);
                i = e < 0 ? n : e + 3;
                continue;
            }
            if (x.startsWith("<!--", lt)) { int e = x.indexOf("-->", lt + 4); i = e < 0 ? n : e + 3; continue; }
            int gt = end(x, lt + 1);
            if (gt < 0) break;
            String tag = x.substring(lt + 1, gt);
            i = gt + 1;
            if (tag.isEmpty() || tag.charAt(0) == '?' || tag.charAt(0) == '!') continue;
            if (tag.charAt(0) == '/') {
                String name = tag.substring(1).trim().toLowerCase(Locale.ROOT);
                for (Node k = at; k != null && k != root; k = k.up) if (k.name.equals(name)) { at = k.up; break; }       // (one that was never closed ends with the one around it)
                continue;
            }
            boolean closed = tag.endsWith("/");
            if (closed) tag = tag.substring(0, tag.length() - 1);
            int sp = 0;
            while (sp < tag.length() && !Character.isWhitespace(tag.charAt(sp))) sp++;
            Node k = new Node(tag.substring(0, sp).toLowerCase(Locale.ROOT), tag.substring(sp), at);
            if (!closed) at = k;
        }
        return root;
    }

    /** Where the tag that begins before I ends: a ">" inside quotes does not end it. */
    private static int end(String x, int i) {
        char q = 0;
        for (int k = i; k < x.length(); k++) {
            char c = x.charAt(k);
            if (q != 0) { if (c == q) q = 0; }
            else if ((c == '"' || c == '\'') && k > i && x.charAt(i) != '!' && x.charAt(i) != '?') q = c;
            else if (c == '>') return k;
        }
        return -1;
    }

    /** XML's own names of signs only: what is HTML inside stays HTML. */
    private static String plain(String s) {
        if (s.indexOf('&') < 0) return s;
        Matcher m = Pattern.compile("&(?:#(\\d{1,7})|#[xX]([0-9a-fA-F]{1,6})|(lt|gt|quot|apos|amp));").matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String r;
            if (m.group(3) != null) r = m.group(3).equals("lt") ? "<" : m.group(3).equals("gt") ? ">" : m.group(3).equals("quot") ? "\"" : m.group(3).equals("apos") ? "'" : "&";
            else {
                int c = m.group(1) != null ? Integer.parseInt(m.group(1)) : Integer.parseInt(m.group(2), 16);
                r = Character.isValidCodePoint(c) && c > 0 ? new String(Character.toChars(c)) : "";
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(r));
        }
        return m.appendTail(sb).toString();
    }
}
