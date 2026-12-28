package com.batchmine.pocket.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A Kindle book (25 Dec 2026): .mobi, .prc and .azw (MOBI 6), .azw3 (KF8), files that hold both, and the old PalmDoc texts. Chapters come from the book's
 * own table of contents, else from its page breaks. The three ways such a file packs its text are read here (none, PalmDoc, HUFF/CDIC), without another app.
 * A book with copy protection (DRM), as Amazon sells them, cannot be read, and neither can KFX.
 */
final class Kindle implements AutoCloseable {
    static final String LOCKED = "This book has copy protection (DRM), as most books bought from Amazon do. Glossa cannot open it.";

    final Map<String, String> meta = new LinkedHashMap<>();      // the keys of EpubMeta
    byte[] cover, pdf;                                            // PDF: the book is one (.azw4, "print replica")
    Book book;

    private final RandomAccessFile f;
    private final int[] at;                                       // where each record starts; one more for the end of the file
    private Charset cs = StandardCharsets.UTF_8;

    static boolean is(byte[] head) {
        String t = head.length >= 68 ? latin(head, 60, 68) : "";
        return t.equals("BOOKMOBI") || t.equals("TEXtREAd");
    }

    /** KFX, or a file with the lock around all of it. */
    static boolean locked(byte[] head) {
        String s = latin(head, 0, Math.min(8, head.length));
        return s.startsWith("CONT") || s.startsWith("\u00eaDRMION");
    }

    Kindle(File file, String stem) throws IOException {
        f = new RandomAccessFile(file, "r");
        try {
            byte[] h = bytes(0, 78);
            int n = u16(h, 76);
            byte[] list = bytes(78, n * 8);
            at = new int[n + 1];
            for (int i = 0; i < n; i++) at[i] = i32(list, i * 8);
            at[n] = (int) f.length();
            if (n < 2) throw new IOException(Why.DAMAGED);
            read(stem, latin(h, 60, 68).equals("TEXtREAd"));
        } catch (IndexOutOfBoundsException | NegativeArraySizeException e) { f.close(); throw new IOException(Why.DAMAGED, e); }
        catch (IOException e) { f.close(); throw e; }
    }

    @Override public void close() throws IOException { f.close(); }

    // ---------------------------------------------------------------- the file
    private byte[] bytes(long from, int n) throws IOException {
        if (n < 0 || from < 0 || from + n > f.length()) throw new IOException(Why.DAMAGED);
        byte[] b = new byte[n];
        f.seek(from);
        f.readFully(b);
        return b;
    }

    private byte[] rec(int i) throws IOException {
        if (i < 0 || i >= at.length - 1) throw new IOException(Why.DAMAGED);
        return bytes(at[i], at[i + 1] - at[i]);
    }

    private static int u8(byte[] b, int i) { return b[i] & 255; }
    private static int u16(byte[] b, int i) { return u8(b, i) << 8 | u8(b, i + 1); }
    private static int i32(byte[] b, int i) { return u16(b, i) << 16 | u16(b, i + 2); }
    private static long u32(byte[] b, int i) { return i32(b, i) & 0xffffffffL; }
    private static String latin(byte[] b, int from, int to) { return new String(b, from, to - from, StandardCharsets.ISO_8859_1); }
    private static boolean tag(byte[] b, int i, String t) { return b.length >= i + t.length() && latin(b, i, i + t.length()).equals(t); }

    /** The number at I of the header of a book, -1 when the header is too short or says "none". */
    private static int opt(byte[] h, int i) { return h.length >= i + 4 && 16 + i32(h, 20) >= i + 4 ? i32(h, i) : -1; }

    // ---------------------------------------------------------------- the book
    private void read(String stem, boolean palm) throws IOException {
        byte[] h = rec(0);
        if (u16(h, 12) != 0) throw new IOException(LOCKED);
        String title = "";
        int first = 0, images = -1, coverAt = -1;
        boolean mobi = !palm && tag(h, 16, "MOBI");
        if (mobi) {
            cs = charset(h);
            Map<Integer, List<byte[]>> x = exth(h);
            title = title(h, x);
            about(x);
            images = opt(h, 0x6c);
            coverAt = num(x, 201);
            int k8 = num(x, 121);                                  // the same book once more in the newer format: that one is better
            if (i32(h, 36) != 8 && k8 > 1 && k8 < at.length - 1 && tag(rec(k8 - 1), 0, "BOUNDARY")) {
                byte[] h8 = rec(k8);
                if (tag(h8, 16, "MOBI") && u16(h8, 12) == 0) { first = k8; h = h8; cs = charset(h); }
            }
            if (images > 0 && coverAt >= 0 && images + coverAt < at.length - 1) {
                byte[] p = rec(images + coverAt);
                if (p.length > 200 && (u16(p, 0) == 0xffd8 || u16(p, 0) == 0x8950 || u16(p, 0) == 0x4749)) cover = p;
            }
        }
        byte[] raw = text(h, first, mobi);
        if (tag(raw, 0, "%MOP")) {
            int p = find(raw, "%PDF-", 0);
            if (p < 0) throw new IOException("There is no text in this Kindle book.");
            pdf = Arrays.copyOfRange(raw, p, raw.length);
        }
        title = title.isEmpty() ? stem : title;
        if (pdf != null) { book = new Book(); book.title = title; return; }
        if (!mobi && !latin(raw, 0, Math.min(raw.length, 2000)).toLowerCase().contains("<html")) { book = Book.fromText(Book.decode(raw), title); return; }
        TreeMap<Integer, String> cuts = new TreeMap<>();
        if (mobi && i32(h, 36) == 8) raw = parts(raw, h, first, cuts); else pageBreaks(raw, cuts);
        TreeMap<Integer, String> toc = mobi ? toc(h, first, raw) : new TreeMap<>();
        if (toc.size() < 2) { TreeMap<Integer, String> g = guide(raw); if (g.size() > toc.size()) toc = g; }
        book = cut(raw, toc.size() >= 2 ? toc : cuts, cuts, title);
        String lang = meta.get("language");
        book.lang = lang == null ? "" : lang.toLowerCase().split("[-_]")[0];
    }

    private static Charset charset(byte[] h) { return i32(h, 28) == 65001 ? StandardCharsets.UTF_8 : Charset.forName("windows-1252"); }

    private static Map<Integer, List<byte[]>> exth(byte[] h) {
        Map<Integer, List<byte[]>> out = new LinkedHashMap<>();
        int p = 16 + i32(h, 20);
        if ((opt(h, 0x80) & 0x40) == 0 || !tag(h, p, "EXTH")) return out;
        int n = i32(h, p + 8);
        p += 12;
        for (int i = 0; i < n && p + 8 <= h.length; i++) {
            int len = i32(h, p + 4);
            if (len < 8 || p + len > h.length) break;
            out.computeIfAbsent(i32(h, p), k -> new ArrayList<>()).add(Arrays.copyOfRange(h, p + 8, p + len));
            p += len;
        }
        return out;
    }

    private static int num(Map<Integer, List<byte[]>> x, int key) {
        List<byte[]> v = x.get(key);
        return v == null || v.get(0).length != 4 ? -1 : i32(v.get(0), 0);
    }

    private String title(byte[] h, Map<Integer, List<byte[]>> x) {
        if (x.containsKey(503)) { String t = Book.text(new String(x.get(503).get(0), cs)); if (!t.isEmpty()) return t; }
        int from = i32(h, 0x54), len = i32(h, 0x58);
        return from > 0 && len > 0 && from + len <= h.length ? Book.text(new String(h, from, len, cs)) : "";
    }

    /** What the book says about itself, as EpubMeta tells it (it goes through there, so names and years come out the same). */
    private void about(Map<Integer, List<byte[]>> x) {
        StringBuilder s = new StringBuilder("<?xml version=\"1.0\"?>");
        Object[][] keys = {{100, "creator"}, {106, "date"}, {103, "description"}, {101, "publisher"}, {524, "language"}};
        for (Object[] k : keys) if (x.containsKey(k[0])) for (byte[] v : x.get(k[0])) s.append("<dc:").append(k[1]).append('>').append(k[1].equals("creator") && new String(v, cs).equals("Unknown") ? "" : new String(v, cs)).append("</dc:").append(k[1]).append('>');
        meta.putAll(EpubMeta.parse(s.toString().getBytes(StandardCharsets.UTF_8)));
    }

    // ---------------------------------------------------------------- unpacking
    private byte[] text(byte[] h, int first, boolean mobi) throws IOException {
        int how = u16(h, 0), n = u16(h, 8), flags = mobi && i32(h, 20) >= 0xe4 && h.length >= 0xf4 ? u16(h, 0xf2) : 0;
        Huff huff = null;
        if (how == 17480) {
            int hr = first + i32(h, 0x70), hn = i32(h, 0x74);
            huff = new Huff(rec(hr));
            for (int i = 1; i < hn; i++) huff.add(rec(hr + i));
        } else if (how != 1 && how != 2) throw new IOException("This kind of Kindle book is not known to Glossa. Save it as an EPUB with Calibre on the PC.");
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, Math.min(i32(h, 4), 50_000_000)));
        for (int i = 1; i <= n; i++) {
            byte[] r = rec(first + i);
            int len = trim(r, flags);
            if (how == 1) out.write(r, 0, len);
            else if (how == 2) palmDoc(r, len, out);
            else huff.unpack(r, 0, len, out, 0);
            if (out.size() > 200_000_000) throw new IOException("The book is too big.");
        }
        return out.toByteArray();
    }

    /** How much of a text record is text: the rest is for the Kindle (where words break, what to show of the contents). */
    private static int trim(byte[] r, int flags) {
        int len = r.length;
        for (int f = flags >> 1; f != 0; f >>= 1) {
            if ((f & 1) == 0) continue;
            int n = 0;
            for (int i = Math.max(0, len - 4); i < len; i++) { int v = u8(r, i); if ((v & 0x80) != 0) n = 0; n = n << 7 | v & 0x7f; }
            len = Math.max(0, len - n);
        }
        return (flags & 1) != 0 && len > 0 ? Math.max(0, len - (u8(r, len - 1) & 3) - 1) : len;
    }

    static void palmDoc(byte[] r, int len, ByteArrayOutputStream out) {
        byte[] o = new byte[8192];
        int n = 0, p = 0;
        while (p < len) {
            if (n + 300 > o.length) o = Arrays.copyOf(o, o.length * 2);
            int c = u8(r, p++);
            if (c >= 1 && c <= 8) { while (c-- > 0 && p < len) o[n++] = r[p++]; }
            else if (c < 128) o[n++] = (byte) c;
            else if (c >= 192) { o[n++] = ' '; o[n++] = (byte) (c ^ 128); }
            else if (p < len) {
                c = c << 8 | u8(r, p++);
                int back = c >> 3 & 0x7ff, k = (c & 7) + 3;
                if (back == 0 || back > n) continue;
                while (k-- > 0) { o[n] = o[n - back]; n++; }
            }
        }
        out.write(o, 0, n);
    }

    /** The denser packing of Amazon's own tools: codes of different lengths that stand for pieces of text, which can be packed again themselves. */
    static final class Huff {
        private final int[] code = new int[256];
        private final long[] min = new long[33], max = new long[33];
        private final List<byte[]> words = new ArrayList<>();
        private final List<Boolean> plain = new ArrayList<>();

        Huff(byte[] h) throws IOException {
            if (!tag(h, 0, "HUFF")) throw new IOException(Why.DAMAGED);
            int a = i32(h, 8), b = i32(h, 12);
            for (int i = 0; i < 256; i++) code[i] = i32(h, a + 4 * i);
            for (int i = 1; i <= 32; i++) {
                min[i] = u32(h, b + 8 * (i - 1)) << 32 - i;
                max[i] = (u32(h, b + 8 * (i - 1) + 4) + 1 << 32 - i) - 1;
            }
        }

        void add(byte[] c) throws IOException {
            if (!tag(c, 0, "CDIC")) throw new IOException(Why.DAMAGED);
            int n = Math.min(1 << i32(c, 12), i32(c, 8) - words.size());
            for (int i = 0; i < n; i++) {
                int o = 16 + u16(c, 16 + 2 * i), len = u16(c, o);
                words.add(Arrays.copyOfRange(c, o + 2, o + 2 + (len & 0x7fff)));
                plain.add((len & 0x8000) != 0);
            }
        }

        void unpack(byte[] r, int from, int to, ByteArrayOutputStream out, int deep) throws IOException {
            if (deep > 30) throw new IOException(Why.DAMAGED);
            long bit = from * 8L, end = to * 8L;
            while (bit < end) {
                long c = 0;
                int p = (int) (bit >> 3), shift = (int) (bit & 7);
                for (int i = 0; i < 5; i++) c = c << 8 | (p + i < to ? u8(r, p + i) : 0);
                c = c >> 8 - shift & 0xffffffffL;
                int e = code[(int) (c >> 24)], len = e & 31;
                long top;
                if ((e & 0x80) != 0) top = ((e >>> 8) + 1L << 32 - len) - 1;
                else {
                    while (len < 33 && (len == 0 || c < min[len])) len++;
                    if (len > 32) { if (end - bit < 8) break; throw new IOException(Why.DAMAGED); }      // (the last byte is filled up with nothing)
                    top = max[len];
                }
                if (len == 0) throw new IOException(Why.DAMAGED);
                bit += len;
                if (bit > end) break;
                int w = (int) (top - c >> 32 - len);
                if (!plain.get(w)) {
                    ByteArrayOutputStream o = new ByteArrayOutputStream();
                    byte[] packed = words.get(w);
                    unpack(packed, 0, packed.length, o, deep + 1);
                    words.set(w, o.toByteArray());
                    plain.set(w, true);
                }
                out.write(words.get(w), 0, words.get(w).length);
            }
        }
    }

    // ---------------------------------------------------------------- the lists inside the file (INDX)
    private static final class Row { String name; final Map<Integer, List<Integer>> v = new LinkedHashMap<>(); int get(int tag, int i) { List<Integer> l = v.get(tag); return l == null || l.size() <= i ? -1 : l.get(i); } }

    /** The rows of the list that begins at record IDX; NAMES gets the texts it points to. */
    private List<Row> rows(int idx, Map<Integer, String> names) throws IOException {
        List<Row> out = new ArrayList<>();
        byte[] h = rec(idx);
        if (!tag(h, 0, "INDX")) return out;
        int count = i32(h, 24), nameRecs = i32(h, 52), tagx = i32(h, 4);
        if (names != null) for (int j = 0; j < nameRecs; j++) {
            byte[] c = rec(idx + count + 1 + j);
            for (int p = 0; p < c.length && c[p] != 0; ) {
                int[] q = {p};
                int len = var(c, q);
                if (q[0] + len > c.length) break;
                names.put(j * 0x10000 + p, Book.text(new String(c, q[0], len, cs)));
                p = q[0] + len;
            }
        }
        if (!tag(h, tagx, "TAGX")) return out;
        int end = tagx + i32(h, tagx + 4), controls = i32(h, tagx + 8);
        for (int k = 1; k <= count; k++) {
            byte[] d = rec(idx + k);
            int table = i32(d, 20), n = i32(d, 24);
            for (int j = 0; j < n; j++) {
                int from = u16(d, table + 4 + 2 * j), to = j + 1 < n ? u16(d, table + 6 + 2 * j) : table;
                Row r = new Row();
                int len = u8(d, from);
                r.name = latin(d, from + 1, from + 1 + len);
                values(d, from + 1 + len, to, h, tagx + 12, end, controls, r);
                out.add(r);
            }
        }
        return out;
    }

    private static void values(byte[] d, int from, int to, byte[] h, int tags, int tagsEnd, int controls, Row r) {
        int c = 0;
        int[] p = {from + controls};
        List<int[]> todo = new ArrayList<>();                      // {tag, how many values, -1 | bytes of values}
        for (int t = tags; t < tagsEnd; t += 4) {
            int tag = u8(h, t), each = u8(h, t + 1), mask = u8(h, t + 2);
            if (u8(h, t + 3) == 1) { c++; continue; }
            int v = u8(d, from + c) & mask;
            if (v == 0) continue;
            if (v == mask && Integer.bitCount(mask) > 1) todo.add(new int[]{tag, 0, var(d, p)});
            else todo.add(new int[]{tag, (v >> Integer.numberOfTrailingZeros(mask)) * each, -1});
        }
        for (int[] x : todo) {
            List<Integer> l = r.v.computeIfAbsent(x[0], k -> new ArrayList<>());
            if (x[2] < 0) for (int i = 0; i < x[1] && p[0] < to; i++) l.add(var(d, p));
            else for (int stop = Math.min(to, p[0] + x[2]); p[0] < stop; ) l.add(var(d, p));
        }
    }

    private static int var(byte[] b, int[] p) {
        int v = 0;
        while (p[0] < b.length) { int x = u8(b, p[0]++); v = v << 7 | x & 0x7f; if ((x & 0x80) != 0) break; }
        return v;
    }

    // ---------------------------------------------------------------- KF8: the pages are kept as a frame and the pieces that go into it
    private List<Row> pieces = new ArrayList<>();

    private byte[] parts(byte[] raw, byte[] h, int first, TreeMap<Integer, String> cuts) throws IOException {
        int fdst = opt(h, 0xc0), frag = opt(h, 0xf8), skel = opt(h, 0xfc), end = raw.length;
        if (fdst > 0 && first + fdst < at.length - 1) { byte[] d = rec(first + fdst); if (tag(d, 0, "FDST") && i32(d, 8) > 0) end = Math.min(end, i32(d, 16)); }     // after it: styles and drawings
        if (skel < 0) { byte[] t = Arrays.copyOf(raw, end); pageBreaks(t, cuts); return t; }
        if (frag >= 0) pieces = rows(first + frag, null);
        ByteArrayOutputStream out = new ByteArrayOutputStream(end);
        int k = 0;
        for (Row s : rows(first + skel, null)) {
            int start = s.get(6, 0), base = start + s.get(6, 1), n = Math.max(0, s.get(1, 0));
            StringBuilder page = new StringBuilder(latin(raw, start, base));         // one letter for each byte, so that the places stay right
            for (int i = 0; i < n && k < pieces.size(); i++, k++) {
                Row p = pieces.get(k);
                int len = p.get(6, 1), where = Integer.parseInt(p.name.trim()) - start;
                page.insert(Math.max(0, Math.min(where, page.length())), latin(raw, base, base + len));
                base += len;
            }
            cuts.put(out.size(), "");
            out.write(page.toString().getBytes(StandardCharsets.ISO_8859_1));
        }
        return out.size() == 0 ? Arrays.copyOf(raw, end) : out.toByteArray();
    }

    // ---------------------------------------------------------------- where the chapters start
    private TreeMap<Integer, String> toc(byte[] h, int first, byte[] raw) throws IOException {
        TreeMap<Integer, String> out = new TreeMap<>();
        int ncx = opt(h, 0xf4);
        if (ncx < 0 || first + ncx >= at.length - 1) return out;
        Map<Integer, String> names = new LinkedHashMap<>();
        for (Row r : rows(first + ncx, names)) {
            String t = names.get(r.get(3, 0));
            int p = r.get(1, 0);
            if (r.v.containsKey(6)) { int k = r.get(6, 0); if (k < 0 || k >= pieces.size()) continue; p = Integer.parseInt(pieces.get(k).name.trim()) + Math.max(0, r.get(6, 1)); }
            if (t != null && !t.isEmpty() && p >= 0 && p < raw.length) put(out, raw, p, t);
        }
        return out;
    }

    private static final Pattern REF = Pattern.compile("<reference\\b[^>]*>", Pattern.CASE_INSENSITIVE), TOC = Pattern.compile("type\\s*=\\s*[\"']?toc", Pattern.CASE_INSENSITIVE),
            POS = Pattern.compile("filepos\\s*=\\s*[\"']?(\\d+)", Pattern.CASE_INSENSITIVE), LINK = Pattern.compile("<a\\b[^>]*filepos\\s*=\\s*[\"']?(\\d+)[^>]*>(.*?)</a>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** Older books have no list, but a page of contents the book points at: its links are the chapters. */
    private TreeMap<Integer, String> guide(byte[] raw) {
        TreeMap<Integer, String> out = new TreeMap<>();
        int p = contents(raw);
        if (p < 0) return out;
        int stop = find(raw, "<mbp:pagebreak", p + 20);
        Matcher m = LINK.matcher(latin(raw, p, stop < 0 ? raw.length : stop));
        while (m.find()) {
            int to = place(m.group(1));
            String t = Book.text(new String(m.group(2).getBytes(StandardCharsets.ISO_8859_1), cs));
            if (!t.isEmpty() && to >= 0 && to < raw.length) put(out, raw, to, t);
        }
        return out;
    }

    private static int contents(byte[] raw) {
        Matcher m = REF.matcher(latin(raw, 0, Math.min(raw.length, 20000)));
        while (m.find()) if (TOC.matcher(m.group()).find()) { Matcher q = POS.matcher(m.group()); if (q.find()) { int p = place(q.group(1)); return p < raw.length ? p : -1; } }
        return -1;
    }

    private static int place(String digits) { return (int) Math.min(Integer.MAX_VALUE, Long.parseLong(digits.length() > 18 ? digits.substring(0, 18) : digits)); }

    /** The place P, moved to the start of the tag it is in. Several names for one place (a part, and its first chapter) are kept with AND between them. */
    private static void put(TreeMap<Integer, String> to, byte[] raw, int p, String t) {
        int lt = p, k = 0;
        while (lt > 0 && raw[lt] != '<' && raw[lt] != '>' && k++ < 2000) lt--;
        to.merge(raw[lt] == '<' ? lt : p, t, (a, b) -> a.isEmpty() ? b : a + AND + b);
    }

    private static final String AND = "\u0001";

    private static void pageBreaks(byte[] raw, TreeMap<Integer, String> cuts) {
        cuts.put(0, "");
        for (int p = find(raw, "<mbp:pagebreak", 0); p >= 0; p = find(raw, "<mbp:pagebreak", p + 1)) cuts.put(p, "");
    }

    private static int find(byte[] b, String s, int from) {
        byte[] t = s.getBytes(StandardCharsets.ISO_8859_1);
        next:
        for (int i = Math.max(0, from); i <= b.length - t.length; i++) { for (int k = 0; k < t.length; k++) if (b[i + k] != t[k]) continue next; return i; }
        return -1;
    }

    private static final Pattern HEAD = Pattern.compile("<h[1-3]\\b[^>]*>(.*?)</h[1-3]>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL), WRAP = Pattern.compile("<head\\b.*?</head>|</?(?:html|body)\\b[^>]*>|<\\?xml[^>]*>|<!doctype[^>]*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
            ANCHOR = Pattern.compile("<a\\b[^>]*(?:filepos|href)[^>]*>(.*?)</a>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    /** CUTS: where the chapters start and what they are called. PAGES: where a new page starts: a page of contents is left out, it is not for reading. */
    private Book cut(byte[] raw, TreeMap<Integer, String> cuts, TreeMap<Integer, String> pages, String title) throws IOException {
        Book b = new Book();
        b.title = title;
        int page = contents(raw);
        if (page >= 0) cuts.putIfAbsent(page, "");
        List<Integer> starts = new ArrayList<>(pages.keySet());
        for (int i = 0; i < starts.size(); i++) {
            int a = starts.get(i), z = i + 1 < starts.size() ? starts.get(i + 1) : raw.length;
            if (!cuts.containsKey(a) && links(new String(raw, a, z - a, cs))) { cuts.put(a, ""); if (z < raw.length) cuts.putIfAbsent(z, ""); }
        }
        if (!cuts.containsKey(0)) cuts.put(0, "");
        List<Integer> from = new ArrayList<>(cuts.keySet());
        String before = "";                                                        // parts whose page is only a picture: they stand over the next chapter
        for (int i = 0; i < from.size(); i++) {
            int a = from.get(i), z = i + 1 < from.size() ? from.get(i + 1) : raw.length;
            String html = WRAP.matcher(new String(raw, a, z - a, cs)).replaceAll("<p>"), t = cuts.get(a);       // (a chapter can reach over the end of a page)
            List<String> ps = Book.htmlParas(html);
            if (ps.isEmpty() && !t.isEmpty()) before += t + AND;
            if (ps.isEmpty() || t.isEmpty() && links(html)) continue;
            if (t.isEmpty()) { Matcher m = HEAD.matcher(html); t = m.find() ? Book.text(m.group(1)) : ""; }
            if (t.isEmpty()) t = from.size() < 3 ? title : title + " · " + (b.chapters.size() + 1);
            Book.Chapter c = new Book.Chapter("");
            List<String> names = Arrays.asList((before + t).split(AND));
            Toc.name(c, names, Collections.nCopies(names.size(), 1));
            before = "";
            c.paras.addAll(ps);
            b.chapters.add(c);
        }
        if (b.chapters.isEmpty()) throw new IOException("There is no text in this Kindle book.");
        return b;
    }

    private static boolean links(String html) {
        int in = 0, n = 0;
        Matcher m = ANCHOR.matcher(html);
        while (m.find()) { in += Book.text(m.group(1)).length(); n++; }
        return n > 2 && in > Book.text(html).length() / 2;
    }
}
