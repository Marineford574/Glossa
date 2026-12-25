package com.batchmine.pocket.core;

import java.util.LinkedHashMap;
import java.util.Map;

/** Goes through XML or HTML and tells what comes: a tag that opens, one that closes, text. It does not mind files with mistakes in them, which an XML reader refuses. */
abstract class Tags {
    /** NAME: in small letters, without its prefix (w:p is "p"). ATTRS: the names the same way. */
    abstract void open(String name, Map<String, String> attrs);
    abstract void close(String name);
    abstract void text(String s);

    final void read(String s) {
        int p = 0, n = s.length();
        while (p < n) {
            int lt = s.indexOf('<', p);
            if (lt < 0) lt = n;
            if (lt > p) text(EpubMeta.unescape(s.substring(p, lt)));
            if (lt == n) return;
            if (s.startsWith("<!--", lt)) { p = after(s, "-->", lt + 4); continue; }
            if (s.startsWith("<![CDATA[", lt)) { p = after(s, "]]>", lt + 9); text(s.substring(lt + 9, Math.max(lt + 9, p - 3))); continue; }
            char c = lt + 1 < n ? s.charAt(lt + 1) : ' ';
            if (c == '!' || c == '?') { p = after(s, ">", lt); continue; }
            if (c != '/' && !Character.isLetter(c)) { text("<"); p = lt + 1; continue; }          // "3 < 5"
            int gt = end(s, lt + 1);
            boolean shut = c == '/', alone = !shut && s.charAt(gt - 1) == '/';
            int a = lt + (shut ? 2 : 1), z = a;
            while (z < gt && !Character.isWhitespace(s.charAt(z)) && s.charAt(z) != '/') z++;
            String name = local(s.substring(a, z));
            if (shut) close(name);
            else { open(name, attrs(s.substring(z, alone ? gt - 1 : gt))); if (alone) close(name); }
            p = Math.min(n, gt + 1);
            if (!shut && !alone && (name.equals("script") || name.equals("style"))) { int e = s.toLowerCase().indexOf("</" + name, p); p = e < 0 ? n : e; }
        }
    }

    private static int after(String s, String what, int from) { int e = s.indexOf(what, from); return e < 0 ? s.length() : e + what.length(); }

    /** The > that ends the tag, not one inside quotes. */
    private static int end(String s, int from) {
        char q = 0;
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (q != 0) { if (c == q) q = 0; }
            else if (c == '"' || c == '\'') q = c;
            else if (c == '>') return i;
        }
        int e = s.indexOf('>', from);
        return e < 0 ? s.length() : e;
    }

    private static String local(String n) { return n.substring(n.indexOf(':') + 1).toLowerCase(java.util.Locale.ROOT); }

    private static Map<String, String> attrs(String s) {
        Map<String, String> m = new LinkedHashMap<>();
        int p = 0, n = s.length();
        while (p < n) {
            while (p < n && (Character.isWhitespace(s.charAt(p)) || s.charAt(p) == '/')) p++;
            int a = p;
            while (p < n && s.charAt(p) != '=' && !Character.isWhitespace(s.charAt(p))) p++;
            if (p == a) { p++; continue; }
            String k = local(s.substring(a, p));
            while (p < n && Character.isWhitespace(s.charAt(p))) p++;
            if (p >= n || s.charAt(p) != '=') { m.put(k, ""); continue; }
            p++;
            while (p < n && Character.isWhitespace(s.charAt(p))) p++;
            char q = p < n ? s.charAt(p) : ' ';
            int z;
            if (q == '"' || q == '\'') { p++; z = s.indexOf(q, p); if (z < 0) z = n; }
            else { z = p; while (z < n && !Character.isWhitespace(s.charAt(z))) z++; }
            m.put(k, EpubMeta.unescape(s.substring(p, z)));
            p = z + (q == '"' || q == '\'' ? 1 : 0);
        }
        return m;
    }
}
