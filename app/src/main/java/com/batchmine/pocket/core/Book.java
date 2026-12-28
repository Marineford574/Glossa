package com.batchmine.pocket.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * A book to read: chapters of paragraphs. Made from an EPUB (spine order, chapter titles from its table of contents), a
 * plain text file (chapters at lines that look like headings), or what the PC's Reader sends. Stored as JSON.
 */
public final class Book {
    public String id = "", title = "", lang = "", source = "";
    private boolean named;                 // Toc went over the names of the chapters
    public boolean manga;                  // a comic from the PC: one chapter per page, the page's picture in <id>.pdf next to the book
    public final List<Chapter> chapters = new ArrayList<>();

    public static final class Chapter {
        public String title;
        public int page;                   // manga: the page of the PDF (1 …), 0 = none
        public final List<String> paras = new ArrayList<>();
        public final List<String> over = new ArrayList<>();      // the parts and books that begin here: "ZWEITER TEIL: …" (Toc)
        public boolean gap;                // the chapters are counted from one again here, and the book does not say why
        public String raw;                 // the title as the book's own list has it, null = the same
        public Chapter(String title) { this.title = title; }
    }

    public int paraCount() { int n = 0; for (Chapter c : chapters) n += c.paras.size(); return n; }

    // ---------------------------------------------------------------- storage
    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id); m.put("title", title); m.put("lang", lang); m.put("source", source);
        if (manga) m.put("manga", true);
        if (named) m.put("toc", 1);
        List<Object> cs = new ArrayList<>();
        for (Chapter c : chapters) {
            Map<String, Object> cm = new LinkedHashMap<>();
            cm.put("title", c.title);
            cm.put("paras", new ArrayList<Object>(c.paras));
            if (c.page > 0) cm.put("page", c.page);
            if (!c.over.isEmpty()) cm.put("over", new ArrayList<Object>(c.over));
            if (c.gap) cm.put("gap", true);
            if (c.raw != null && !c.raw.equals(c.title)) cm.put("raw", c.raw);
            cs.add(cm);
        }
        m.put("chapters", cs);
        return m;
    }

    public static Book fromJson(Map<String, Object> m) {
        Book b = new Book();
        b.id = Json.str(m.get("id"), ""); b.title = Json.str(m.get("title"), ""); b.lang = Json.str(m.get("lang"), "");
        b.source = Json.str(m.get("source"), "");
        b.manga = Boolean.TRUE.equals(m.get("manga"));
        b.named = Json.num(m.get("toc"), 0) >= 1;
        for (Object c : Json.arr(m.get("chapters"))) {
            Map<String, Object> cm = Json.obj(c);
            Chapter ch = new Chapter(Json.str(cm.get("title"), ""));
            for (Object p : Json.arr(cm.get("paras"))) ch.paras.add(Json.str(p, "").replace('\u2028', '\n'));      // a poem from the PC: its line ends
            ch.page = (int) Json.num(cm.get("page"), 0);
            for (Object o : Json.arr(cm.get("over"))) ch.over.add(Json.str(o, ""));
            ch.gap = Boolean.TRUE.equals(cm.get("gap"));
            ch.raw = Json.str(cm.get("raw"), ch.title);
            if (!ch.paras.isEmpty() || ch.page > 0) b.chapters.add(ch);         // a manga page without text is still a page
        }
        return b;
    }

    public void write(File f) throws IOException { Files.write(f.toPath(), Json.write(toJson()).getBytes(StandardCharsets.UTF_8)); }

    /** Reads a stored book. One from before 26 Dec 2026, or fresh from the PC, gets the full names of its chapters first, and is stored with them. */
    public static Book read(File f) throws IOException {
        Book b = fromJson(Json.obj(Json.parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8))));
        if (b.named || b.manga) return b;
        b.names();
        b.store(f);
        return b;
    }

    /** Writes it over F at once or not at all; F keeps its date. */
    public void store(File f) throws IOException {
        File t = File.createTempFile("toc", ".part", f.getParentFile());
        try {
            long at = f.lastModified(), size = f.length();
            write(t);
            t.setLastModified(at);                                          // the library sorts by it
            if (f.lastModified() == at && f.length() == size) Files.move(t.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) { /* no room: it is done again next time */ }
        finally { t.delete(); }
    }

    /** Gives the chapters their full names, by the text and the language of the book. */
    public void names() {
        try { Toc.improve(this); } catch (RuntimeException e) { /* the names stay as they are */ }
        named = true;
    }

    // ---------------------------------------------------------------- plain text
    private static final Pattern HEADING = Pattern.compile(
            "^(?:(?:chapter|chapitre|capitolo|kapitel|poglavlje|capítulo|teil|parte|part|libro|book)\\b.{0,60}|[IVXLC]{1,7}\\.?|\\d{1,3}\\.?)$",
            Pattern.CASE_INSENSITIVE);

    public static Book fromText(String text, String title) {
        Book b = new Book();
        b.title = title;
        Chapter cur = new Chapter(title);
        String norm = text.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
        if (Ja.looksAozora(norm)) norm = Ja.aozora(norm);                // an Aozora Bunko file: no ruby marks, notes or colophon
        boolean blankLines = norm.contains("\n\n");
        String[] blocks = blankLines ? norm.split("\\n\\s*\\n") : norm.split("\\n");
        for (String bl : blocks) {
            String p = bl.replaceAll("\\s*\\n\\s*", " ").replaceAll("\\s+", " ").trim();
            if (p.isEmpty()) continue;
            if (p.length() < 100 && p.matches("_[^_]+_")) p = p.substring(1, p.length() - 1).trim();       // Project Gutenberg's way to write italics
            if (p.length() < 70 && (HEADING.matcher(p).matches() || Toc.isHeading(p))) {
                List<String> over = new ArrayList<>();
                if (!cur.paras.isEmpty()) b.chapters.add(cur);
                else if (Toc.isPart(cur.title) && !Toc.isPart(p)) { over.addAll(cur.over); over.add(cur.title); }      // "Zweiter Teil", then "Erstes Kapitel"
                cur = new Chapter(p);
                cur.over.addAll(over);
                continue;
            }
            cur.paras.add(p);
            if (cur.paras.size() >= 400 && b.chapters.size() < 2000) {     // no headings: parts of 400 paragraphs
                b.chapters.add(cur);
                cur = new Chapter(title + " (" + (b.chapters.size() + 1) + ")");
            }
        }
        if (!cur.paras.isEmpty()) b.chapters.add(cur);
        return b;
    }

    public static String decode(byte[] raw) {
        if (raw.length > 1 && (raw[0] == -1 && raw[1] == -2 || raw[0] == -2 && raw[1] == -1)) return new String(raw, StandardCharsets.UTF_16);      // "Unicode", as Windows' Notepad saves it
        String s = new String(raw, StandardCharsets.UTF_8);
        int bad = 0, good = 0;                                              // a slip or two in a UTF-8 file: it is still one
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (c == '\uFFFD') bad++; else if (c > 127) good++; }
        if (bad > 0 && bad * 20 > good) {
            String sj = new String(raw, Charset.forName("windows-31j"));                       // Aozora Bunko and many Japanese .txt files are Shift-JIS
            int jp = 0, other = 0;
            for (int i = 0; i < sj.length(); i++) { char ch = sj.charAt(i); if (ch >= 0x2000) jp++; else if (ch > 127) other++; }       // jp: kana, kanji, full-width and CJK marks; other: Latin letters with accents
            s = jp >= 5 && other * 10 <= jp && sj.indexOf('\uFFFD') < 0 ? sj : new String(raw, Charset.forName("windows-1252"));
        }
        return s;
    }

    // ---------------------------------------------------------------- EPUB
    public static Book fromEpub(InputStream in, String fallbackTitle) throws IOException {
        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream z = new ZipInputStream(in)) {
            ZipEntry e;
            long total = 0;
            while ((e = z.getNextEntry()) != null) {
                String n = e.getName();
                String low = n.toLowerCase();
                if (e.isDirectory() || !(low.endsWith(".xml") || low.endsWith(".opf") || low.endsWith(".ncx") || low.endsWith(".html")
                        || low.endsWith(".xhtml") || low.endsWith(".htm"))) continue;
                byte[] data = readAll(z);
                total += data.length;
                if (total > 200_000_000) throw new IOException("the EPUB is too big");
                files.put(n, data);
            }
        }
        String container = str(files.get("META-INF/container.xml"));
        Matcher rm = Pattern.compile("full-path\\s*=\\s*[\"']([^\"']+)[\"']").matcher(container);
        if (!rm.find()) throw new IOException("not an EPUB (no META-INF/container.xml)");
        String opfPath = rm.group(1);
        String opf = str(files.get(opfPath));
        String base = opfPath.contains("/") ? opfPath.substring(0, opfPath.lastIndexOf('/') + 1) : "";
        Book b = new Book();
        Matcher tm = Pattern.compile("<dc:title[^>]*>([\\s\\S]*?)</dc:title>").matcher(opf);
        b.title = tm.find() ? text(tm.group(1)) : fallbackTitle;
        if (b.title.isEmpty()) b.title = fallbackTitle;
        Matcher lm = Pattern.compile("<dc:language[^>]*>([\\s\\S]*?)</dc:language>").matcher(opf);
        if (lm.find()) b.lang = text(lm.group(1)).toLowerCase().split("[-_]")[0];
        Map<String, String> hrefById = new HashMap<>();
        String ncxHref = null, navHref = null;
        Matcher im = Pattern.compile("<(?:\\w+:)?item\\b[^>]*>").matcher(opf);
        while (im.find()) {
            String tag = im.group();
            String id = attr(tag, "id"), href = attr(tag, "href"), mt = attr(tag, "media-type"), props = attr(tag, "properties");
            if (id == null || href == null) continue;
            href = resolve(base, urlDecode(href));
            hrefById.put(id, href);
            if ("application/x-dtbncx+xml".equals(mt)) ncxHref = href;
            if (props != null && (" " + props + " ").contains(" nav ")) navHref = href;
        }
        List<Epub.Entry> toc = navHref != null && files.containsKey(navHref) ? Epub.nav(str(files.get(navHref)), folder(navHref)) : new ArrayList<>();
        if (toc.isEmpty() && ncxHref != null && files.containsKey(ncxHref)) toc = Epub.ncx(str(files.get(ncxHref)), folder(ncxHref));
        List<String> order = new ArrayList<>();
        Matcher sm = Pattern.compile("<(?:\\w+:)?itemref\\b[^>]*>").matcher(opf);
        while (sm.find()) {
            String href = hrefById.get(attr(sm.group(), "idref"));
            if (href != null && files.containsKey(href) && !href.equals(navHref) && !order.contains(href)) order.add(href);
        }
        Epub.chapters(b, order, h -> str(files.get(h)), toc);
        if (b.chapters.isEmpty()) throw new IOException("no text found in the EPUB");
        return b;
    }

    /** The text blocks of an XHTML chapter: paragraphs, headings, list items, quotes. */
    static List<String> htmlParas(String html) {
        List<String> out = new ArrayList<>();
        for (String block : blocks(html)) {
            String t = text(block);
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    static String[] blocks(String html) {
        Matcher body = Pattern.compile("<body[^>]*>([\\s\\S]*)</body>", Pattern.CASE_INSENSITIVE).matcher(html);
        String s = body.find() ? body.group(1) : html;
        return s.replaceAll("(?is)<(script|style|head)[^>]*>.*?</\\1>", " ")
             .replaceAll("(?is)<rt[^>]*>.*?</rt>", "")
             .replaceAll("(?i)<br\\s*/?>", "\n")
             .replaceAll("(?i)</?(p|div|h[1-6]|li|blockquote|tr|section|article|dd|dt|figcaption|pre|mbp:pagebreak)\\b[^>]*>", "\n\n")
             .split("\\n\\s*\\n");
    }

    static String text(String html) {
        return tidy(EpubMeta.unescape(html.replaceAll("<[^>]+>", "")));
    }

    private static final String[] JOINED = {"ff", "fi", "fl", "ffi", "ffl", "st", "st"};

    /** One line, without soft hyphens, and with letters printed as one (ﬁ, ﬂ) as two: no dictionary knows them otherwise. */
    static String tidy(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\u00AD') continue;
            if (c >= '\uFB00' && c <= '\uFB06') b.append(JOINED[c - 0xFB00]);
            else b.append(c == '\u00A0' ? ' ' : c);
        }
        return b.toString().replaceAll("\\s+", " ").trim();
    }

    static String attr(String tag, String name) {
        Matcher m = Pattern.compile("(?<![\\w:-])" + name + "\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')").matcher(tag);
        return !m.find() ? null : m.group(1) != null ? m.group(1) : m.group(2);
    }

    private static String folder(String href) { return href.contains("/") ? href.substring(0, href.lastIndexOf('/') + 1) : ""; }

    static String resolve(String base, String href) {
        String p = href.startsWith("/") ? href.substring(1) : base + href;
        List<String> parts = new ArrayList<>();
        for (String s : p.split("/")) {
            if (s.equals("..")) { if (!parts.isEmpty()) parts.remove(parts.size() - 1); }
            else if (!s.equals(".") && !s.isEmpty()) parts.add(s);
        }
        return String.join("/", parts);
    }

    static String urlDecode(String s) {
        try { return java.net.URLDecoder.decode(s.replace("+", "%2B"), "UTF-8"); } catch (Exception e) { return s; }
    }

    private static String str(byte[] b) { return b == null ? "" : new String(b, StandardCharsets.UTF_8); }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[1 << 15];
        int r;
        while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
        return o.toByteArray();
    }
}
