package com.batchmine.pocket.core;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Books in other files than EPUB and Kindle (25 Dec 2026): FictionBook, Word (.docx), OpenDocument (.odt), RTF, web pages and Markdown. */
final class Docs {
    private Docs() { }

    // ---------------------------------------------------------------- FictionBook (.fb2)
    /** COVER[0] gets the picture. */
    static Book fb2(byte[] raw, String stem, Map<String, String> meta, byte[][] cover) throws IOException {
        String s = EpubMeta.decode(raw);
        Outline o = new Outline();
        StringBuilder name = new StringBuilder(), lang = new StringBuilder(), year = new StringBuilder(), about = new StringBuilder(), pub = new StringBuilder(), pic = new StringBuilder();
        List<String> authors = new ArrayList<>();
        new Tags() {
            final Deque<String> in = new ArrayDeque<>();
            final StringBuilder t = new StringBuilder(), author = new StringBuilder();
            int deep, skip;
            boolean body, title, cp, binary;
            String want = "";

            @Override void open(String n, Map<String, String> a) {
                in.push(n);
                if (n.equals("body")) { String w = a.getOrDefault("name", ""); body = !w.equals("notes") && !w.equals("comments"); deep = 0; }
                else if (n.equals("section")) deep++;
                else if (n.equals("title")) { flush(); title = true; }
                else if (n.equals("p") || n.equals("v") || n.equals("subtitle") || n.equals("text-author") || n.equals("td") || n.equals("empty-line")) { if (!title) flush(); else t.append(' '); }
                else if (n.equals("a") && "note".equals(a.get("type"))) skip++;
                else if (n.equals("coverpage")) cp = true;
                else if (n.equals("image") && cp && want.isEmpty()) want = a.getOrDefault("href", "").replace("#", "");
                else if (n.equals("binary")) binary = !want.isEmpty() && want.equals(a.get("id"));
                else if (n.equals("author")) author.setLength(0);
                if (n.equals("a") && !"note".equals(a.get("type"))) { in.pop(); in.push("link"); }
            }

            @Override void close(String n) {
                String was = in.isEmpty() ? "" : in.pop();
                if (n.equals("a") && was.equals("a")) skip = Math.max(0, skip - 1);
                else if (n.equals("title")) { if (body) o.head(t.toString(), Math.max(1, deep)); t.setLength(0); title = false; }
                else if (n.equals("section")) { flush(); deep = Math.max(0, deep - 1); }
                else if (n.equals("body")) { flush(); body = false; }
                else if (n.equals("p") || n.equals("v") || n.equals("subtitle") || n.equals("text-author") || n.equals("td")) { if (!title) flush(); }
                else if (n.equals("coverpage")) cp = false;
                else if (n.equals("binary")) binary = false;
                else if (n.equals("author") && in.contains("title-info")) { String w = EpubMeta.firstLast(author.toString().replaceAll("\\s+", " ").trim()); if (!w.isEmpty() && !w.equals("Unknown") && !authors.contains(w)) authors.add(w); }
            }

            @Override void text(String x) {
                if (body) { if (skip == 0) t.append(x); return; }
                if (binary) { pic.append(x); return; }
                String n = in.isEmpty() ? "" : in.peek();
                if (in.contains("title-info")) {
                    if (in.contains("author")) { if (n.equals("first-name") || n.equals("middle-name") || n.equals("last-name") || n.equals("nickname")) author.append(' ').append(x.trim()); }
                    else if (in.contains("annotation")) about.append(x).append(' ');
                    else if (n.equals("book-title")) name.append(x);
                    else if (n.equals("lang")) lang.append(x);
                    else if (n.equals("date")) year.append(x);
                } else if (in.contains("publish-info")) { if (n.equals("publisher")) pub.append(x); else if (n.equals("year") && year.length() == 0) year.append(x); }
            }

            private void flush() { if (body) o.para(t.toString()); t.setLength(0); }
        }.read(s);
        if (!authors.isEmpty()) meta.put("creator", String.join(", ", authors.subList(0, Math.min(4, authors.size()))));
        Matcher y = Pattern.compile("\\b(1\\d{3}|20\\d{2})\\b").matcher(year);
        if (y.find()) meta.put("aired", y.group());
        put(meta, "desc", about); put(meta, "publisher", pub); put(meta, "language", lang);
        if (pic.length() > 0) try { cover[0] = Base64.getMimeDecoder().decode(pic.toString().trim()); } catch (IllegalArgumentException ignored) { /* no cover then */ }
        return named(o, name.toString(), stem, meta);
    }

    private static void put(Map<String, String> m, String k, CharSequence v) { String t = v.toString().replaceAll("\\s+", " ").trim(); if (!t.isEmpty()) m.put(k, t.length() > 2500 ? t.substring(0, 2500) : t); }

    private static Book named(Outline o, String name, String stem, Map<String, String> meta) throws IOException {
        String t = name.replaceAll("\\s+", " ").trim();
        Book b = o.book(t.isEmpty() ? stem : t);
        b.lang = meta.getOrDefault("language", "").toLowerCase().split("[-_]")[0];
        return b;
    }

    /** What docProps/core.xml (Word) or meta.xml (OpenDocument) says. Returns the title. Programs write their own names there, so only the title and the author are taken. */
    private static String office(byte[] raw, Map<String, String> meta) {
        if (raw == null) return "";
        String s = EpubMeta.decode(raw);
        List<String> c = EpubMeta.values(s, s.contains("initial-creator") ? "initial-creator" : "creator"), t = EpubMeta.values(s, "title");
        if (!c.isEmpty() && !c.get(0).equals("Unknown")) meta.put("creator", EpubMeta.firstLast(c.get(0)));
        String n = t.isEmpty() ? "" : t.get(0);
        return n.matches("(?i)(microsoft word\\b.*|untitled.*|document ?\\d*|.*\\.(docx?|odt|rtf))") ? "" : n;
    }

    // ---------------------------------------------------------------- Word (.docx)
    static Book docx(Map<String, byte[]> z, String stem, Map<String, String> meta) throws IOException {
        Map<String, Integer> levels = new HashMap<>();
        byte[] st = z.get("word/styles.xml");
        if (st != null) new Tags() {
            String id = "";
            @Override void open(String n, Map<String, String> a) {
                if (n.equals("style")) id = a.getOrDefault("styleid", "");
                else if (n.equals("name")) { String v = a.getOrDefault("val", "").toLowerCase(); if (v.matches("heading [1-9]")) levels.put(id, v.charAt(8) - '0'); else if (v.equals("title")) levels.put(id, 1); }
                else if (n.equals("outlinelvl")) levels.putIfAbsent(id, level(a));
            }
            @Override void close(String n) { }
            @Override void text(String s) { }
        }.read(EpubMeta.decode(st));
        Outline o = new Outline();
        new Tags() {
            final Deque<StringBuilder> open = new ArrayDeque<>();          // a text box is a paragraph inside a paragraph
            final Set<String> off = new HashSet<>(Arrays.asList("del", "instrtext", "rt", "fallback"));
            int lv, skip;
            boolean t;
            @Override void open(String n, Map<String, String> a) {
                if (off.contains(n)) skip++;
                else if (n.equals("p")) { open.push(new StringBuilder()); lv = 0; }
                else if (n.equals("pstyle")) lv = levels.getOrDefault(a.getOrDefault("val", ""), 0);
                else if (n.equals("outlinelvl")) lv = level(a);
                else if (n.equals("t")) t = true;
                else if ((n.equals("tab") || n.equals("br") || n.equals("cr")) && !open.isEmpty()) open.peek().append(' ');
                else if (n.equals("nobreakhyphen") && !open.isEmpty()) open.peek().append('-');
            }
            @Override void close(String n) {
                if (off.contains(n)) skip--;
                else if (n.equals("t")) t = false;
                else if (n.equals("p") && !open.isEmpty()) { String s = open.pop().toString(); if (lv > 0 && s.length() < 200) o.head(s, lv); else o.para(s); lv = 0; }
            }
            @Override void text(String s) { if (t && skip == 0 && !open.isEmpty()) open.peek().append(s); }
        }.read(EpubMeta.decode(z.get("word/document.xml")));
        return named(o, office(z.get("docProps/core.xml"), meta), stem, meta);
    }

    private static int level(Map<String, String> a) { String v = a.getOrDefault("val", ""); return v.matches("[0-8]") ? v.charAt(0) - '0' + 1 : 0; }

    // ---------------------------------------------------------------- OpenDocument (.odt)
    static Book odt(Map<String, byte[]> z, String stem, Map<String, String> meta) throws IOException {
        Outline o = new Outline();
        new Tags() {
            final Set<String> off = new HashSet<>(Arrays.asList("note", "annotation", "tracked-changes", "ruby-text", "table-of-content", "alphabetical-index", "sequence-decls"));
            final StringBuilder t = new StringBuilder();
            int lv, skip, in;
            boolean body;
            @Override void open(String n, Map<String, String> a) {
                if (n.equals("body")) body = true;
                if (off.contains(n)) { skip++; return; }
                if (skip > 0 || !body) return;
                if (n.equals("p") || n.equals("h")) { if (in++ == 0 || !t.toString().trim().isEmpty()) flush(); lv = 0; if (n.equals("h")) { String v = a.getOrDefault("outline-level", "1"); lv = v.matches("\\d") ? v.charAt(0) - '0' : 1; } }
                else if (n.equals("s") || n.equals("tab") || n.equals("line-break")) t.append(' ');
            }
            @Override void close(String n) {
                if (off.contains(n)) { skip--; return; }
                if (skip > 0 || !body) return;
                if (n.equals("p") || n.equals("h")) { in--; flush(); }
            }
            @Override void text(String s) { if (in > 0 && skip == 0) t.append(s); }
            private void flush() { if (lv > 0) o.head(t.toString(), lv); else o.para(t.toString()); t.setLength(0); lv = 0; }
        }.read(EpubMeta.decode(z.get("content.xml")));
        return named(o, office(z.get("meta.xml"), meta), stem, meta);
    }

    // ---------------------------------------------------------------- a saved web page (.html)
    static Book html(byte[] raw, String stem) throws IOException {
        String s = Article.decode(raw, "");
        Outline o = new Outline();
        StringBuilder name = new StringBuilder();
        new Tags() {
            final Set<String> off = new HashSet<>(Arrays.asList("script", "style", "nav", "noscript", "svg", "rt", "rp", "button", "form", "select")),
                    block = new HashSet<>(Arrays.asList("p", "div", "li", "blockquote", "tr", "section", "article", "dd", "dt", "figcaption", "pre", "body", "ul", "ol", "table", "center", "main", "aside", "header", "footer"));
            final StringBuilder t = new StringBuilder();
            int lv, skip;
            boolean title;
            @Override void open(String n, Map<String, String> a) {
                if (off.contains(n)) { skip++; return; }
                if (n.equals("title")) title = name.length() == 0;
                else if (n.matches("h[1-6]")) { flush(); lv = n.charAt(1) - '0'; }
                else if (n.equals("br")) { if (t.length() > 0 && t.charAt(t.length() - 1) == '\n') flush(); else t.append('\n'); }
                else if (block.contains(n)) flush();
            }
            @Override void close(String n) {
                if (off.contains(n)) { skip = Math.max(0, skip - 1); return; }
                if (n.equals("title")) title = false;
                else if (block.contains(n) || n.matches("h[1-6]") || n.equals("html")) flush();
            }
            @Override void text(String s) {
                if (title) { name.append(s); return; }
                if (skip > 0) return;
                String x = s.replace('\n', ' ');
                if (!(x.trim().isEmpty() && (t.length() == 0 || t.charAt(t.length() - 1) == '\n'))) t.append(x);
            }
            private void flush() { if (lv > 0) o.head(t.toString(), lv); else o.para(t.toString()); t.setLength(0); lv = 0; }
        }.read(s.endsWith("</html>") ? s : s + "</html>");
        Matcher l = Pattern.compile("<html\\b[^>]*\\blang\\s*=\\s*[\"']?([a-zA-Z]{2,3})").matcher(s.substring(0, Math.min(3000, s.length())));
        Map<String, String> m = new LinkedHashMap<>();
        if (l.find()) m.put("language", l.group(1));
        return named(o, name.toString(), stem, m);
    }

    // ---------------------------------------------------------------- Markdown (.md)
    static Book markdown(String s, String stem) throws IOException {
        Outline o = new Outline();
        StringBuilder t = new StringBuilder();
        boolean code = false;
        String[] lines = s.replace("\uFEFF", "").replace("\r\n", "\n").replaceFirst("\\A---\\n[\\s\\S]*?\\n---\\n", "").split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            if (l.trim().startsWith("```")) { code = !code; continue; }
            if (code) continue;
            Matcher h = Pattern.compile("^\\s{0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$").matcher(l);
            boolean under = t.length() > 0 && l.matches("\\s{0,3}(=+|-{2,})\\s*");
            if (under) { o.head(plain(t.toString()), l.trim().startsWith("=") ? 1 : 2); t.setLength(0); }
            else if (h.matches()) { o.para(plain(t.toString())); t.setLength(0); o.head(plain(h.group(2)), h.group(1).length()); }
            else if (l.trim().isEmpty() || l.matches("\\s*([-*_]\\s*){3,}")) { o.para(plain(t.toString())); t.setLength(0); }
            else {
                if (l.matches("\\s*([-*+]|\\d+[.)])\\s+.*")) { o.para(plain(t.toString())); t.setLength(0); }
                t.append(l.replaceFirst("^\\s*(>\\s*)+", "").replaceFirst("^\\s*[-*+]\\s+", "").trim()).append(' ');
            }
        }
        o.para(plain(t.toString()));
        return o.book(stem);
    }

    private static String plain(String s) {
        return s.replaceAll("!\\[[^\\]]*\\]\\([^)]*\\)", "").replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1").replaceAll("\\[\\^[^\\]]+\\]:?", "").replaceAll("(\\*\\*|__|~~|`)", "")
                .replaceAll("(?<![\\p{L}\\d*])\\*(?=\\S)|(?<=\\S)\\*(?![\\p{L}\\d*])|(?<![\\p{L}\\d_])_(?=\\S)|(?<=\\S)_(?![\\p{L}\\d_])", "").replaceAll("\\\\([\\\\`*_{}\\[\\]()#+.!-])", "$1").replaceAll("<[^>]{1,200}>", "");
    }

    // ---------------------------------------------------------------- RTF
    private static final Set<String> NOT_TEXT = new HashSet<>(Arrays.asList("fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "header", "headerl", "headerr", "headerf", "footer", "footerl", "footerr", "footerf", "footnote",
            "listtable", "listoverridetable", "rsidtbl", "generator", "themedata", "datastore", "latentstyles", "xmlnstbl", "fldinst", "filetbl", "revtbl", "annotation", "atnid", "atnauthor", "nonshppict", "bkmkstart", "bkmkend", "xe", "tc", "listtext", "pntext"));

    private static final class Group { boolean off; int font = -1, uc = 1; String in = ""; Group copy() { Group g = new Group(); g.off = off; g.font = font; g.uc = uc; g.in = in; return g; } }

    static Book rtf(byte[] raw, String stem, Map<String, String> meta) throws IOException {
        String s = new String(raw, StandardCharsets.ISO_8859_1);
        Outline o = new Outline();
        Charset base = Charset.forName("windows-1252");
        Map<Integer, Charset> fonts = new HashMap<>();
        Map<Integer, Integer> styles = new HashMap<>();
        StringBuilder t = new StringBuilder(), title = new StringBuilder(), author = new StringBuilder(), style = new StringBuilder();
        java.io.ByteArrayOutputStream hex = new java.io.ByteArrayOutputStream();
        Deque<Group> open = new ArrayDeque<>();
        Group g = new Group();
        int lv = 0, table = -1, sheet = -1, skip = 0, deffont = -1;
        for (int p = 0; p <= s.length(); ) {
            char c = p < s.length() ? s.charAt(p) : '}';
            boolean hexed = c == '\\' && p + 3 < s.length() && s.charAt(p + 1) == '\'';
            if (hex.size() > 0 && !hexed) {                                      // letters given by number stand together: Japanese ones take two
                Charset f = fonts.get(g.font >= 0 ? g.font : deffont);
                add(g, new String(hex.toByteArray(), f == null ? base : f), t, title, author, style);
                hex.reset();
            }
            if (p == s.length()) break;
            if (hexed) {
                if (skip > 0) skip--;
                else try { hex.write(Integer.parseInt(s.substring(p + 2, p + 4), 16)); } catch (NumberFormatException ignored) { /* not a letter */ }
                p += 4;
                continue;
            }
            p++;
            if (c == '{') { open.push(g); g = g.copy(); skip = 0; continue; }
            if (c == '}') {
                if (g.in.equals("stylesheet") && sheet >= 0) { Matcher h = Pattern.compile("(?i)^\\s*(?:heading|naslov|titolo|überschrift|titre|título|заголовок|заглавие) ([1-9])\\b").matcher(style); if (h.find()) styles.put(sheet, h.group(1).charAt(0) - '0'); }
                if (g.in.equals("stylesheet")) { style.setLength(0); sheet = -1; }
                g = open.isEmpty() ? new Group() : open.pop();
                skip = 0;
                continue;
            }
            if (c == '\r' || c == '\n') continue;
            if (c != '\\' || p >= s.length()) { if (skip > 0) skip--; else add(g, String.valueOf(c), t, title, author, style); continue; }
            c = s.charAt(p);
            if (!Character.isLetter(c)) {
                p++;
                if (c == '*') g.off = true;
                else if (c == '~') add(g, " ", t, title, author, style);
                else if (c == '_') add(g, "-", t, title, author, style);
                else if (c == '\\' || c == '{' || c == '}') add(g, String.valueOf(c), t, title, author, style);
                else if ((c == '\n' || c == '\r') && !g.off) { end(o, t, lv); }
                continue;
            }
            int a = p;
            while (p < s.length() && (s.charAt(p) >= 'a' && s.charAt(p) <= 'z' || s.charAt(p) >= 'A' && s.charAt(p) <= 'Z')) p++;
            String w = s.substring(a, p);
            int n = p;
            if (p < s.length() && s.charAt(p) == '-') p++;
            while (p < s.length() && Character.isDigit(s.charAt(p)) && p - n < 10) p++;
            int v = 1;
            try { if (p > n) v = Integer.parseInt(s.substring(n, p)); } catch (NumberFormatException ignored) { /* 1 */ }
            boolean num = p > n;
            if (p < s.length() && s.charAt(p) == ' ') p++;
            if (w.equals("bin")) { p = Math.min(s.length(), p + Math.max(0, v)); continue; }
            if (NOT_TEXT.contains(w)) { g.off = true; g.in = w; continue; }
            switch (w) {
                case "title": case "author": if (g.in.equals("info")) { g.in = w; (w.equals("title") ? title : author).setLength(0); } break;       // (it can be there twice: in old letters, then in all of them)
                case "ansicpg": base = page(v, base); break;
                case "deff": deffont = v; break;
                case "f": if (g.in.equals("fonttbl")) table = v; else g.font = v; break;
                case "fcharset": if (g.in.equals("fonttbl") && table >= 0) { Charset f = script(v); if (f != null) fonts.put(table, f); } break;
                case "cpg": if (g.in.equals("fonttbl") && table >= 0) fonts.put(table, page(v, base)); break;
                case "uc": g.uc = Math.max(0, v); break;
                case "u": if (num) { add(g, String.valueOf((char) (v & 0xffff)), t, title, author, style); skip = g.uc; } break;
                case "s": if (g.in.equals("stylesheet")) sheet = v; else if (!g.off) lv = Math.max(lv, styles.getOrDefault(v, 0)); break;
                case "outlinelevel": if (g.in.equals("stylesheet") && sheet >= 0) styles.put(sheet, v + 1); else if (!g.off && v < 9) lv = v + 1; break;
                case "pard": if (!g.off) lv = 0; break;
                case "par": case "sect": case "page": case "cell": case "row": if (!g.off) end(o, t, lv); break;
                case "line": case "tab": case "emspace": case "enspace": add(g, " ", t, title, author, style); break;
                case "emdash": add(g, "—", t, title, author, style); break;
                case "endash": add(g, "–", t, title, author, style); break;
                case "lquote": add(g, "‘", t, title, author, style); break;
                case "rquote": add(g, "’", t, title, author, style); break;
                case "ldblquote": add(g, "“", t, title, author, style); break;
                case "rdblquote": add(g, "”", t, title, author, style); break;
                case "bullet": add(g, "•", t, title, author, style); break;
                case "v": if (g.in.isEmpty()) g.off = !num || v != 0; break;                          // hidden text
                default: break;
            }
        }
        end(o, t, lv);
        if (!author.toString().trim().equals("Unknown")) put(meta, "creator", EpubMeta.firstLast(author.toString().trim()));
        return named(o, title.toString(), stem, meta);
    }

    private static void add(Group g, String x, StringBuilder t, StringBuilder title, StringBuilder author, StringBuilder style) {
        if (g.in.equals("title")) title.append(x); else if (g.in.equals("author")) author.append(x); else if (g.in.equals("stylesheet")) style.append(x); else if (!g.off) t.append(x);
    }

    private static void end(Outline o, StringBuilder t, int lv) { if (lv > 0 && t.length() < 200) o.head(t.toString(), lv); else o.para(t.toString()); t.setLength(0); }

    private static Charset page(int n, Charset or) {
        String c = n == 65001 ? "UTF-8" : n == 932 ? "windows-31j" : n == 936 ? "GBK" : n == 949 ? "EUC-KR" : n == 950 ? "Big5" : n == 10000 ? "x-MacRoman" : n >= 1250 && n <= 1258 ? "windows-" + n : n >= 437 && n < 1000 ? "IBM" + n : "";
        try { return c.isEmpty() ? or : Charset.forName(c); } catch (RuntimeException e) { return or; }
    }

    /** The letters a font of the file is for. */
    private static Charset script(int n) {
        int[][] of = {{0, 1252}, {128, 932}, {129, 949}, {134, 936}, {136, 950}, {161, 1253}, {162, 1254}, {163, 1258}, {177, 1255}, {178, 1256}, {186, 1257}, {204, 1251}, {238, 1250}};
        for (int[] x : of) if (x[0] == n) return page(x[1], null);
        return null;
    }
}
