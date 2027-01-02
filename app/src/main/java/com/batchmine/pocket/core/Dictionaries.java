package com.batchmine.pocket.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * All imported dictionaries (each in its own folder under ROOT), and word lookup across them: the word as written,
 * in lower case and capitalised, the part after an elision (l'acqua -> acqua), and through the inflected-form table to the
 * dictionary form (mangiato -> mangiare).
 */
public final class Dictionaries {
    public final File root;
    private final List<Dict> dicts = new ArrayList<>();
    private final Map<String, Set<String>> lemmaCache = Collections.synchronizedMap(new LinkedHashMap<String, Set<String>>(4096, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Set<String>> e) { return size() > 20000; }
    });

    private final Map<String, Boolean> jaCache = Collections.synchronizedMap(new LinkedHashMap<String, Boolean>(4096, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> e) { return size() > 60000; }
    });

    public Dictionaries(File root) { this.root = root; root.mkdirs(); reload(); }

    public synchronized void reload() {
        for (Dict d : dicts) try { d.close(); } catch (IOException ignored) { }
        dicts.clear();
        lemmaCache.clear(); todayCache.clear();
        jaCache.clear();
        readCache.clear();
        extra.clear();
        readOrder();
        File[] kids = root.listFiles();
        if (kids == null) { Ja.LISTED = null; return; }
        java.util.Arrays.sort(kids);
        for (File k : kids) {
            if (!k.isDirectory() || k.getName().startsWith(".")) {
                if (k.getName().startsWith(".import-")) Dict.deleteTree(k);   // an import that was cut off
                continue;
            }
            if (!new File(k, "meta.json").isFile()) continue;
            try { dicts.add(new Dict(k)); } catch (IOException | RuntimeException ignored) { }
        }
        dicts.sort((a, b) -> Integer.compare(place(a), place(b)));                    // your order; a new one comes last
        Ja.LISTED = hasTerms("ja") ? this::listedJa : null;           // Japanese text is cut into words only when a Japanese dictionary is there
    }

    /** Whether a dictionary of LANG is here. */
    public synchronized boolean has(String lang) { for (Dict d : dicts) if (d.lang.equals(lang)) return true; return false; }

    public synchronized List<Dict> list() { return new ArrayList<>(dicts); }

    public synchronized List<Dict> forLang(String lang) {
        List<Dict> out = new ArrayList<>();
        for (Dict d : dicts) if (!off.contains(d.dir.getName()) && (lang == null || lang.isEmpty() || d.lang.isEmpty() || d.lang.equals(lang))) out.add(d);
        return out;
    }

    // ---------------------------------------------------------------- their order, and the ones that are switched off
    private final List<String> order = new ArrayList<>();
    private final Set<String> off = new HashSet<>();

    private int place(Dict d) { int i = order.indexOf(d.dir.getName()); return i < 0 ? 9999 : i; }

    private void readOrder() {
        order.clear();
        off.clear();
        Map<String, Object> m = readMap("order.json");
        for (Object o : Json.arr(m.get("order"))) order.add(Json.str(o, ""));
        for (Object o : Json.arr(m.get("off"))) off.add(Json.str(o, ""));
    }

    private void saveOrder() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("order", new ArrayList<Object>(order));
        m.put("off", new ArrayList<Object>(off));
        writeMap("order.json", m);
        reload();
    }

    public synchronized boolean isOff(Dict d) { return off.contains(d.dir.getName()); }

    public synchronized void setOff(Dict d, boolean no) { if (no) off.add(d.dir.getName()); else off.remove(d.dir.getName()); saveOrder(); }

    /** D up (-1) or down (1) among the dictionaries of its language, or to the top (0). */
    public synchronized void move(Dict d, int by) {
        List<Dict> all = list();
        int at = -1, to = -1;
        for (int i = 0; i < all.size(); i++) if (all.get(i).dir.equals(d.dir)) at = i;
        if (at < 0) return;
        for (int i = 0; i < all.size(); i++) {
            if (!all.get(i).lang.equals(d.lang) || i == at) continue;
            if (by == 0 && i < at && to < 0 || by < 0 && i < at || by > 0 && i > at && to < 0) to = i;
        }
        if (to < 0) return;
        all.add(to, all.remove(at));
        order.clear();
        for (Dict x : all) order.add(x.dir.getName());
        saveOrder();
    }

    private Map<String, Object> readMap(String name) {
        try { return Json.obj(Json.parse(new String(java.nio.file.Files.readAllBytes(new File(root, name).toPath()), java.nio.charset.StandardCharsets.UTF_8))); }
        catch (IOException | RuntimeException e) { return new LinkedHashMap<>(); }
    }

    private void writeMap(String name, Map<String, Object> m) {
        try {
            File t = new File(root, name + ".tmp");
            java.nio.file.Files.write(t.toPath(), Json.write(m).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            java.nio.file.Files.move(t.toPath(), new File(root, name).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) { }
    }

    // ---------------------------------------------------------------- base forms from outside the dictionaries: your own corrections, and the PC's word analysis
    private final Map<String, Map<String, Object>> extra = new HashMap<>();              // "fix_de" / "pc_de" -> {word: base} / {word: [bases]}
    private final Map<String, Set<String>> open = new HashMap<>();                      // words met here that nothing knows a base form of: the PC is asked at the next sync

    private Map<String, Object> table(String kind, String lang) {
        synchronized (extra) {
            Map<String, Object> m = extra.get(kind + "_" + lang);
            if (m == null) extra.put(kind + "_" + lang, m = Collections.synchronizedMap(readMap(kind + "_" + lang + ".json")));
            return m;
        }
    }

    /** Your base form for WORD, or "". */
    public String fixOf(String word, String lang) { return Json.str(table("fix", lang).get(word.trim().toLowerCase()), ""); }

    /** WORD belongs to BASE ("" = no correction any more). */
    public void fix(String word, String lang, String base) {
        String w = word.trim().toLowerCase();
        Map<String, Object> m = table("fix", lang);
        if (base.trim().isEmpty()) m.remove(w); else m.put(w, base.trim());
        writeMap("fix_" + lang + ".json", new LinkedHashMap<>(m));
        lemmaCache.clear(); todayCache.clear();
    }

    /** All corrections of LANG as the PC has them (they replace the ones here). */
    public void fixes(String lang, Map<String, Object> all) {
        Map<String, Object> m = table("fix", lang);
        if (m.equals(all)) return;
        m.clear();
        m.putAll(all);
        writeMap("fix_" + lang + ".json", new LinkedHashMap<>(m));
        lemmaCache.clear(); todayCache.clear();
    }

    public List<String> openWords(String lang, int max) {
        synchronized (open) {
            Set<String> s = open.get(lang);
            List<String> l = s == null ? new ArrayList<>() : new ArrayList<>(s);
            return l.size() > max ? new ArrayList<>(l.subList(0, max)) : l;
        }
    }

    /** The PC's answer for open words: {word: [base, …]}; a word it knows nothing of is kept as [word], so it is not asked again. */
    public void learned(String lang, Map<String, Object> forms) {
        if (forms.isEmpty()) return;
        Map<String, Object> m = table("pc", lang);
        m.putAll(forms);
        writeMap("pc_" + lang + ".json", new LinkedHashMap<>(m));
        synchronized (open) { Set<String> s = open.get(lang); if (s != null) s.removeAll(forms.keySet()); }
        lemmaCache.clear(); todayCache.clear();
    }

    private boolean isHead(String w, List<Dict> ds) throws IOException {
        for (Dict d : ds) if (d.terms != null && !d.terms.get(w).isEmpty()) return true;
        return false;
    }

    /** The dictionary forms of WORD with the reason of each ("Partizip Perfekt" …, "" when there is none to give), the surest source first. */
    private Map<String, String> bases(String word, String lang, List<Dict> ds) throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        String mine = fixOf(word, lang);
        if (!mine.isEmpty()) { out.put(mine, "your base form"); return out; }
        List<String> vs = variants(word);
        for (String v : vs) for (Dict d : ds) if (d.forms != null) for (String f : d.forms.get(v)) {
            int i = f.indexOf('\u0001');
            String lemma = i < 0 ? f : f.substring(0, i);
            if (!out.containsKey(lemma) || out.get(lemma).isEmpty()) out.put(lemma, i < 0 ? "" : f.substring(i + 1));
        }
        for (String l : new ArrayList<>(out.keySet())) if (!isHead(l, ds))              // a form of a form: one step more
            for (Dict d : ds) if (d.forms != null) for (String f : d.forms.get(l)) {
                int i = f.indexOf('\u0001');
                String l2 = i < 0 ? f : f.substring(0, i);
                if (!l2.equalsIgnoreCase(word) && !out.containsKey(l2)) out.put(l2, "through " + l);
            }
        if (!out.isEmpty() || Ja.isJa(word)) return out;
        for (String v : vs) if (isHead(v, ds)) return out;
        String low = word.trim().toLowerCase();
        for (Object o : Json.arr(table("pc", lang).get(low))) { String b = Json.str(o, ""); if (!b.isEmpty() && !b.equalsIgnoreCase(low)) out.put(b, "from the PC"); }
        if (!out.isEmpty()) return out;
        for (String g : Morph.guesses(low, lang)) {
            String cap = Character.toUpperCase(g.charAt(0)) + g.substring(1);
            boolean noun = "de".equals(lang) && Character.isUpperCase(word.charAt(0));
            for (String x : noun ? new String[]{cap, g} : "de".equals(lang) ? new String[]{g, cap} : new String[]{g}) if (out.size() < 3 && isHead(x, ds)) { out.put(x, ""); break; }
        }
        return out;
    }

    /** Whether FORM looks like a real word of LANG here (for asking the PC about the ones that do not). */
    private void leaveOpen(String low, String lang) {
        if (low.length() < 3 || low.length() > 40 || lang.isEmpty() || Ja.isJa(low) || table("pc", lang).containsKey(low)) return;
        for (int i = 0; i < low.length(); i++) if (!Character.isLetter(low.charAt(i)) && "'-’".indexOf(low.charAt(i)) < 0) return;
        synchronized (open) { Set<String> s = open.computeIfAbsent(lang, x -> new LinkedHashSet<>()); if (s.size() < 3000) s.add(low); }
    }

    public synchronized void remove(Dict d) {
        try { d.close(); } catch (IOException ignored) { }
        Dict.deleteTree(d.dir);
        reload();
    }

    /** The CSS of the dictionaries of LANG together (for showing their entries). */
    public String styles(String lang) {
        StringBuilder sb = new StringBuilder();
        for (Dict d : forLang(lang)) sb.append(d.styles()).append('\n');
        return sb.toString();
    }

    // ---------------------------------------------------------------- lookup
    public static final class Hit {
        public final String dict, term, pos, html, via;
        public String reading = "";                       // Japanese: the reading of the headword
        public final List<String> glosses;
        Hit(String dict, String term, String pos, String html, List<String> glosses, String via) {
            this.dict = dict; this.term = term; this.pos = pos; this.html = html; this.glosses = glosses; this.via = via;
        }
    }

    public static final class Result {
        public final String word;
        public final List<Hit> hits = new ArrayList<>();
        public final Map<String, String> ipa = new LinkedHashMap<>();   // term -> "/ipa/  /ipa/"
        public long freq = -1;                                           // best (lowest) frequency rank over the dictionaries, -1: none
        /** The word for a card when it is not the first headword (a compound shown by its parts). */
        public String base = "";
        /** Expressions of the sentence the word is part of ("in gamba"); headwords spelt almost like it when there is no entry. */
        public final List<String> phrases = new ArrayList<>(), near = new ArrayList<>();
        /** The entries are those of its parts: it has none of its own. */
        public boolean parts;
        /** An old spelling: how the word is written today ("" = it is not one). */
        public String today = "";
        Result(String word) { this.word = word; }
        public boolean found() { return !hits.isEmpty(); }
        /** The dictionary form to make a card for: the first headword found, else the word itself. */
        public String lemma() { return !base.isEmpty() ? base : hits.isEmpty() ? word : hits.get(0).term; }
    }

    /** The meanings of every dictionary that has the word, one block per dictionary: "Dictionary: 1. … 2. …" (HTML). */
    public static String allMeanings(Result r) { return allMeanings(r, null); }

    /** Same, but only the entries whose number (position in r.hits) is in ONLY; null: all. */
    public static String allMeanings(Result r, Set<Integer> only) {
        java.util.Map<String, List<String>> by = new LinkedHashMap<>();
        for (int hi = 0; hi < r.hits.size(); hi++) {
            if (only != null && !only.contains(hi)) continue;
            Hit h = r.hits.get(hi);
            List<String> l = by.get(h.dict);
            if (l == null) by.put(h.dict, l = new ArrayList<>());
            for (String g : h.glosses) if (!g.isEmpty() && !l.contains(g)) l.add(g);
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, List<String>> e : by.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            if (sb.length() > 0) sb.append("<br>");
            if (by.size() > 1) sb.append("<i>").append(e.getKey().replace("&", "&amp;").replace("<", "&lt;")).append("</i>");
            sb.append("<ol>");
            int n = 0;
            for (String g : e.getValue()) { if (++n > 8) break; sb.append("<li>").append(g.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")).append("</li>"); }
            sb.append("</ol>");
        }
        return sb.toString();
    }

    /** The meanings of the entries in ONLY (null: all), one HTML block per definition language (label IT / DE / EN ...): which language a dictionary is
     *  comes from LABELS (the PC's dictionary name -> label), else from its name ("wty-it-de" -> DE). Dictionaries of no known label are left out. */
    public static Map<String, String> meaningsByLabel(Result r, Set<Integer> only, Map<String, String> labels) {
        Map<String, List<String>> by = new LinkedHashMap<>();
        for (int hi = 0; hi < r.hits.size(); hi++) {
            if (only != null && !only.contains(hi)) continue;
            Hit h = r.hits.get(hi);
            String lab = labels == null ? null : labels.get(h.dict);
            if (lab == null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:wty|kty)[-_][a-z]{2,3}[-_]([a-z]{2,3})$", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(h.dict.trim());
                if (m.find()) lab = m.group(1).toUpperCase(java.util.Locale.ROOT);
            }
            if (lab == null) continue;
            List<String> l = by.get(lab);
            if (l == null) by.put(lab, l = new ArrayList<>());
            for (String g : h.glosses) if (!g.isEmpty() && !l.contains(g)) l.add(g);
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : by.entrySet()) {
            if (e.getValue().isEmpty()) continue;
            StringBuilder sb = new StringBuilder("<ol>");
            int n = 0;
            for (String g : e.getValue()) { if (++n > 8) break; sb.append("<li>").append(g.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")).append("</li>"); }
            out.put(e.getKey(), sb.append("</ol>").toString());
        }
        return out;
    }

    /** The spellings to look a word up by. */
    public static List<String> variants(String w) {
        LinkedHashSet<String> v = new LinkedHashSet<>();
        w = w.trim().replace('’', '\'');
        if (w.isEmpty()) return new ArrayList<>(v);
        v.add(w);
        w = Morph.noStress(w);
        v.add(w);
        String low = w.toLowerCase();
        v.add(low);
        v.add(Character.toUpperCase(low.charAt(0)) + low.substring(1));
        int ap = w.indexOf('\'');
        if (ap > 0 && ap < w.length() - 1) {                           // l'acqua, dell'anno, c'era -> the part after it
            String after = w.substring(ap + 1);
            if (after.length() == 1) { v.add(w.substring(0, ap)); v.add(low.substring(0, ap)); }       // geht's, dog's -> the part before it
            else { v.add(after); v.add(after.toLowerCase()); }
        }
        if (w.endsWith("'")) v.add(low.substring(0, low.length() - 1));
        return new ArrayList<>(v);
    }

    /** Italian verbs with pronouns joined on (sbrigiamoci, dammelo, farlo, vederla): the verb alone. */
    private static final String[] IT_CLITICS = {"glielo", "gliela", "glieli", "gliele", "gliene", "gli", "ci", "vi", "si", "mi", "ti", "ne",
            "lo", "la", "li", "le", "me", "te", "ce", "ve", "se"};

    public static List<String> withoutClitics(String w, String lang) {
        List<String> out = new ArrayList<>();
        if (!"it".equals(lang)) return out;
        String low = w.toLowerCase();
        for (int round = 0; round < 2; round++) {
            boolean cut = false;
            for (String c : IT_CLITICS) {
                if (low.length() > c.length() + 2 && low.endsWith(c)) {
                    low = low.substring(0, low.length() - c.length());
                    cut = true;
                    break;
                }
            }
            if (!cut) break;
            if (low.endsWith("ar") || low.endsWith("er") || low.endsWith("ir")) out.add(low + "e");   // farlo -> fare
            if (low.length() > 2 && low.charAt(low.length() - 1) == low.charAt(low.length() - 2)) out.add(low.substring(0, low.length() - 1)); // dammi -> da
            out.add(low);
        }
        return out;
    }

    public Result lookup(String word, String lang) { return lookup(word, lang, ""); }

    /** WORD as it stands in SENTENCE ("" = no sentence): a German verb gets its particle back, and the expressions around the word are named. */
    public Result lookup(String word, String lang, String sentence) {
        Result r = lookupOnce(word, lang);
        if (!r.found()) for (String v : withoutClitics(word, lang)) {
            Result r2 = lookupOnce(v, lang);
            if (r2.found()) { take(r, r2, null); break; }
        }
        r.today = today(word, lang);                                                          // "Thür": the entry of Tür
        if (!r.today.isEmpty()) { Result r2 = lookupOnce(r.today, lang); if (r2.found()) { Result own = new Result(word); own.hits.addAll(r.hits); r.hits.clear(); take(r, r2, word.trim() + " → " + r.today + " (old spelling)"); take(r, own, null); r.base = r2.lemma(); } }
        try {
            List<Dict> ds = forLang(lang);
            if ("de".equals(lang) && !sentence.isEmpty() && fixOf(word, lang).isEmpty()) separable(r, word, lang, sentence, ds);
            if (!r.found()) {
                if (!Ja.isJa(word)) spelling(r, word, lang, ds);
                if (!r.found() && "de".equals(lang)) compound(r, word, lang, ds);
                if (r.found()) r.near.clear();
            } else if (fixOf(word, lang).isEmpty() && !Ja.isJa(word)) {                          // perche is a form of perca, but perché may be meant: offered
                boolean head = false;
                for (Hit h : r.hits) head |= h.term.equalsIgnoreCase(word.trim());
                Result o = new Result(word);
                if (!head) spelling(o, word, lang, ds);
                for (Hit h : o.hits) { boolean there = false; for (Hit x : r.hits) there |= x.term.equals(h.term); if (!there && Morph.fold(h.term).equals(Morph.fold(word.trim())) && !r.near.contains(h.term)) r.near.add(h.term); }
            }
            if (!sentence.isEmpty()) phrases(r, word, lang, sentence, ds);
        } catch (IOException ignored) { }
        return r;
    }

    private final Map<String, String> todayCache = Collections.synchronizedMap(new LinkedHashMap<String, String>(1024, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> e) { return size() > 20000; }
    });

    /** How an old spelling is written today ("Thür" → "Tür"), or "" when WORD is none: a word the dictionaries have is one only if they say so. */
    public String today(String word, String lang) {
        if (!OldSpell.knows(lang) || !hasTerms(lang)) return "";
        String key = lang + "\u0000" + word.trim(), had = todayCache.get(key);
        if (had != null) return had;
        String out = "";
        try {
            List<Dict> ds = forLang(lang);
            boolean mine = !fixOf(word, lang).isEmpty() || !bases(word, lang, ds).isEmpty(), old = false;
            if (!mine) for (String v : variants(word)) for (Dict d : ds) if (d.terms != null) for (String e : d.terms.get(v)) {
                boolean all = false;
                for (Object g : Json.arr(Json.obj(Json.parse(e)).get("g"))) { if (OldSpell.marked(Json.str(g, ""))) all = true; else { all = false; break; } }
                if (all) old = true; else mine = true;
            }
            if (!mine || old && fixOf(word, lang).isEmpty()) {
                if (old || !"de".equals(lang) || split(word, lang, ds) == null) out = OldSpell.today(word, lang, w -> {
                    try { return isHead(w, ds) || !bases(w, lang, ds).isEmpty(); } catch (IOException e) { return false; }
                });
            }
        } catch (IOException | RuntimeException ignored) { }
        todayCache.put(key, out);
        return out;
    }

    private static void take(Result to, Result from, String via) {
        for (Hit h : from.hits) {
            Hit x = via == null ? h : new Hit(h.dict, h.term, h.pos, h.html, h.glosses, via);
            x.reading = h.reading;
            to.hits.add(x);
        }
        for (Map.Entry<String, String> e : from.ipa.entrySet()) if (!to.ipa.containsKey(e.getKey())) to.ipa.put(e.getKey(), e.getValue());
        if (to.freq < 0) to.freq = from.freq;
    }

    /** The entries of the headword W alone, not those it could be a form of. */
    private Result only(String w, String lang) {
        Result r = lookupOnce(w, lang);
        r.hits.removeIf(h -> !h.term.equals(w));
        return r;
    }

    /** "Er ruft dich morgen an": ruft (or an) is anrufen. Its entry comes first, the plain verb's after it. */
    private void separable(Result r, String word, String lang, String sentence, List<Dict> ds) throws IOException {
        for (String[] p : Morph.separated(sentence, word)) {
            LinkedHashSet<String> verbs = new LinkedHashSet<>(bases(p[0], lang, ds).keySet());
            verbs.add(p[0].toLowerCase());
            for (String v : verbs) {
                if (!v.endsWith("n") || !isHead(p[1] + v, ds)) continue;
                Result whole = only(p[1] + v, lang), old = new Result(word);
                old.hits.addAll(r.hits); old.ipa.putAll(r.ipa); old.freq = r.freq;
                r.hits.clear(); r.ipa.clear(); r.freq = -1;
                take(r, whole, p[0] + " … " + p[1] + " → " + p[1] + v);
                take(r, old, null);
                return;
            }
        }
    }

    /** No entry: the same letters with other accents (perche → perché) are the word; almost the same letters are offered. */
    private void spelling(Result r, String word, String lang, List<Dict> ds) throws IOException {
        String w = word.trim(), f = Morph.fold(w);
        if (f.length() < 3 || f.length() > 30) return;
        int pre = Math.min(w.length(), w.length() < 6 ? 2 : 3), max = f.length() < 5 ? 1 : f.length() < 9 ? 1 : 2;
        LinkedHashSet<String> starts = new LinkedHashSet<>();
        String low = w.toLowerCase();
        for (String s : new String[]{low.substring(0, pre), Morph.fold(low.substring(0, pre))}) { starts.add(s); starts.add(Character.toUpperCase(s.charAt(0)) + s.substring(1)); }
        LinkedHashSet<String> same = new LinkedHashSet<>();
        Map<String, Integer> close = new LinkedHashMap<>();
        long until = System.currentTimeMillis() + 700;
        for (Dict d : ds) for (String s : starts) {
            if (d.terms == null || System.currentTimeMillis() > until) continue;
            for (String k : d.terms.keysWithPrefix(s, 12000)) {
                if (Math.abs(k.length() - w.length()) > 2) continue;
                String kf = Morph.fold(k);
                if (kf.equals(f)) { same.add(k); continue; }
                int n = Morph.distance(f, kf, max);
                if (n <= max) close.put(k, n);
            }
        }
        for (String k : same) { take(r, lookupOnce(k, lang), w + " → " + k); if (r.hits.size() > 12) break; }
        List<String> l = new ArrayList<>(close.keySet());
        l.sort((a, b) -> !close.get(a).equals(close.get(b)) ? close.get(a) - close.get(b) : Integer.compare(Math.abs(a.length() - w.length()), Math.abs(b.length() - w.length())));
        r.near.addAll(l.size() > 5 ? l.subList(0, 5) : l);
    }

    /** {first part, last part} of a German compound, as headwords (Haustürschlüssel -> Haustür, Schlüssel), or null. */
    private String[] split(String word, String lang, List<Dict> ds) throws IOException {
        String w = word.trim();
        if (w.length() < 7 || w.indexOf(' ') >= 0 || w.indexOf('\'') >= 0) return null;
        for (int i = 3; i <= w.length() - 3; i++) {                                              // the longest last part first
            if (i < 4 && w.length() - i < 4) continue;
            String tail = headOf(w.substring(i), lang, ds);
            if (tail == null) continue;
            String a = w.substring(0, i).replaceAll("-$", "");
            for (String link : new String[]{"", "s", "es", "n", "en", "er", "e"}) {
                if (!a.endsWith(link) || a.length() - link.length() < 3) continue;
                String x = a.substring(0, a.length() - link.length());
                String head = headOf(x, lang, ds);
                if (head == null && link.isEmpty()) head = headOf(x + "e", lang, ds);              // Schulhof -> Schule
                if (head == null && link.isEmpty() && isHead(x.toLowerCase() + "en", ds)) head = x.toLowerCase() + "en";      // Schreibtisch -> schreiben
                if (head != null) return new String[]{head, tail};
            }
        }
        return null;
    }

    private String headOf(String s, String lang, List<Dict> ds) throws IOException {
        String low = s.toLowerCase(), cap = Character.toUpperCase(low.charAt(0)) + low.substring(1);
        if (isHead(cap, ds)) return cap;
        if (s.length() >= 4 && isHead(low, ds)) return low;
        if (s.length() >= 4) for (Dict d : ds) if (d.forms != null) for (String f : d.forms.get(cap)) {
            String l = f.indexOf('\u0001') < 0 ? f : f.substring(0, f.indexOf('\u0001'));
            if (Character.isUpperCase(l.charAt(0)) && isHead(l, ds)) return l;
        }
        return null;
    }

    private void compound(Result r, String word, String lang, List<Dict> ds) throws IOException {
        String[] p = split(word, lang, ds);
        if (p == null) return;
        for (int k = 1; k >= 0; k--) take(r, only(p[k], lang), word + " = " + p[0] + " + " + p[1]);
        r.parts = r.found();
        r.base = r.found() ? word.trim() : "";
    }

    /** Headwords of several words around WORD in SENTENCE, the longest first; one of their words may be inflected (prende in giro → prendere in giro). */
    private void phrases(Result r, String word, String lang, String sentence, List<Dict> ds) throws IOException {
        if (Ja.isJa(sentence)) return;
        List<int[]> ws = Subs.words(sentence);
        LinkedHashSet<String> out = new LinkedHashSet<>();
        long until = System.currentTimeMillis() + 500;
        Map<Integer, List<String>> base = new HashMap<>();
        for (int n = 6; n >= 2; n--) for (int from = 0; from + n <= ws.size(); from++) {
            int to = from + n - 1;
            boolean has = false, joined = true;
            for (int k = from; k <= to; k++) {
                has |= sentence.substring(ws.get(k)[0], ws.get(k)[1]).equalsIgnoreCase(word);
                if (k > from) joined &= sentence.substring(ws.get(k - 1)[1], ws.get(k)[0]).trim().isEmpty();
            }
            if (!has || !joined || out.size() >= 3 || System.currentTimeMillis() > until) continue;
            String[] t = new String[n];
            for (int k = 0; k < n; k++) t[k] = sentence.substring(ws.get(from + k)[0], ws.get(from + k)[1]);
            String plain = String.join(" ", t), low = plain.toLowerCase();
            String hit = isHead(plain, ds) ? plain : isHead(low, ds) ? low : null;
            for (int k = 0; k < n && hit == null; k++) {
                List<String> bs = base.get(from + k);
                if (bs == null) {
                    bs = new ArrayList<>(bases(t[k], lang, ds).keySet());
                    base.put(from + k, bs);
                }
                for (String b : bs.size() > 4 ? bs.subList(0, 4) : bs) {
                    String[] u = low.split(" ");
                    u[k] = b;
                    String x = String.join(" ", u);
                    if (isHead(x, ds)) { hit = x; break; }
                }
            }
            if (hit != null && !hit.equalsIgnoreCase(word)) out.add(hit);
        }
        r.phrases.addAll(out);
    }

    private Result lookupOnce(String word, String lang) {
        Result r = new Result(word);
        Set<String> seen = new LinkedHashSet<>();
        List<Dict> ds = forLang(lang);
        try {
            Map<String, String> bases = bases(word, lang, ds);
            String own = word.trim();
            boolean small = !own.isEmpty() && Character.isLowerCase(own.charAt(0));
            List<String> names = new ArrayList<>();                       // "liebe" in small letters is a form of lieben before it is die Liebe: the capital ones last
            if (fixOf(word, lang).isEmpty()) for (String v : variants(word)) {
                if (small && !v.isEmpty() && Character.isUpperCase(v.charAt(0))) { names.add(v); continue; }
                for (Dict d : ds) if (d.terms != null) for (String s : d.terms.get(v)) addHit(r, d, s, null, seen);
            }
            for (Map.Entry<String, String> e : bases.entrySet()) {
                String via = word.trim() + " → " + e.getKey() + (e.getValue().isEmpty() ? "" : " (" + e.getValue() + ")");
                for (Dict d : ds) if (d.terms != null) for (String s : d.terms.get(e.getKey())) addHit(r, d, s, via, seen);
            }
            for (String v : names) for (Dict d : ds) if (d.terms != null) for (String s : d.terms.get(v)) addHit(r, d, s, null, seen);
            String mine = fixOf(word, lang);
            if (!mine.isEmpty()) r.base = mine;
            if (r.hits.isEmpty() && Ja.isJa(word)) {                       // Japanese: 食べた -> 食べる, by the suffix rules
                for (String lemma : Ja.deinflect(word)) {
                    for (Dict d : ds) if (d.terms != null) for (String s : d.terms.get(lemma)) addHit(r, d, s, word + " → " + lemma, seen);
                    if (!r.hits.isEmpty()) break;
                }
            }
            Set<String> terms = new LinkedHashSet<>();
            for (Hit h : r.hits) terms.add(h.term);
            if (terms.isEmpty()) terms.addAll(variants(word));
            for (String t : terms) {
                for (Dict d : ds) {
                    if (d.ipa == null) continue;
                    List<String> p = d.ipa.get(t);
                    if (!p.isEmpty() && !r.ipa.containsKey(t)) r.ipa.put(t, p.get(0));
                }
                for (Dict d : ds) {
                    if (d.freq == null) continue;
                    for (String fv : d.freq.get(t)) {
                        try { long n = Long.parseLong(fv.trim()); if (n > 0 && (r.freq < 0 || n < r.freq)) r.freq = n; } catch (NumberFormatException ignored) { }
                    }
                }
            }
        } catch (IOException ignored) { }
        return r;
    }

    private static void addHit(Result r, Dict d, String json, String via, Set<String> seen) {
        if (!seen.add(d.title + "\u0000" + json.hashCode())) return;
        Map<String, Object> m = Json.obj(Json.parse(json));
        List<String> gl = new ArrayList<>();
        for (Object g : Json.arr(m.get("g"))) gl.add(Json.str(g, ""));
        Hit h = new Hit(d.title, Json.str(m.get("t"), ""), Json.str(m.get("p"), ""), Json.str(m.get("h"), ""), gl, via);
        h.reading = Json.str(m.get("r"), "");
        r.hits.add(h);
    }

    /** The forms a word can stand for when colouring it: itself in lower case and its dictionary forms (no definitions read). */
    public Set<String> candidates(String word, String lang) {
        String key = lang + "\u0000" + word;
        Set<String> hit = lemmaCache.get(key);
        if (hit != null) return hit;
        Set<String> out = new LinkedHashSet<>();
        List<Dict> ds = forLang(lang);
        try {
            for (String v : variants(word)) out.add(v.toLowerCase());
            int own = out.size();
            for (String b : bases(word, lang, ds).keySet()) out.add(b.toLowerCase());
            if (Ja.isJa(word)) {
                for (String lemma : Ja.deinflect(word)) {
                    boolean head = false;
                    for (Dict d : ds) if (d.terms != null && !d.terms.get(lemma).isEmpty()) { head = true; break; }
                    if (head) out.add(lemma);
                }
            }
            if (out.size() == own) for (String v : withoutClitics(word, lang)) {
                for (Dict d : ds) {
                    if (d.forms == null) continue;
                    for (String f : d.forms.get(v)) {
                        int i = f.indexOf('\u0001');
                        out.add((i < 0 ? f : f.substring(0, i)).toLowerCase());
                    }
                    if (d.terms != null && !d.terms.get(v).isEmpty()) out.add(v);
                }
            }
            if (out.size() == own && !ds.isEmpty()) {
                boolean head = false;
                for (String v : variants(word)) head |= isHead(v, ds);
                String now = head ? "" : today(word, lang);                                   // an old spelling: coloured like the word it is today
                if (!now.isEmpty()) {
                    out.add(now.toLowerCase());
                    for (String b : bases(now, lang, ds).keySet()) out.add(b.toLowerCase());
                } else if (!head) leaveOpen(word.trim().toLowerCase(), lang);
            }
        } catch (IOException ignored) { }
        lemmaCache.put(key, out);
        return out;
    }

    /** Is the word (or one of its dictionary forms) a headword in any dictionary of LANG? */
    /** 0: SURFACE is no name, 1: a name too (Müller), 2: the dictionaries have it only as a name ("deutschsprachiger Nachname, Familienname"). */
    public int name(String surface, String lang) {
        if (surface.isEmpty() || !Character.isUpperCase(surface.charAt(0))) return 0;
        Result r = lookup(surface, lang);
        int names = 0, words = 0;
        for (Hit h : r.hits) if (Picked.name(h.glosses)) names++; else if (!h.glosses.isEmpty()) words++;
        return names == 0 ? 0 : words == 0 ? 2 : 1;
    }

    public boolean listed(Set<String> cands, String lang) {
        try {
            for (Dict d : forLang(lang)) {
                if (d.terms == null) continue;
                for (String c : cands) {
                    if (!d.terms.get(c).isEmpty()) return true;
                    String cap = c.isEmpty() ? c : Character.toUpperCase(c.charAt(0)) + c.substring(1);
                    if (!d.terms.get(cap).isEmpty()) return true;
                }
            }
            if ("de".equals(lang)) for (String c : cands) if (split(c, lang, forLang(lang)) != null) return true;       // a compound of two words of the dictionary
        } catch (IOException ignored) { }
        return false;
    }

    private final Map<String, String[]> readCache = Collections.synchronizedMap(new LinkedHashMap<String, String[]>(1024, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String[]> e) { return size() > 20000; }
    });
    private static final String[] NONE = new String[0];

    /** Japanese: {lemma, reading} of a word as it stands in the text (the first hit of a Japanese dictionary), or null (no reading known). */
    public String[] readingOf(String surface) {
        String[] c = readCache.get(surface);
        if (c != null) return c.length == 0 ? null : c;
        String[] found = null;
        List<String> tries = new ArrayList<>();
        tries.add(surface);
        tries.addAll(Ja.deinflect(surface));
        try {
            outer:
            for (String t : tries) {
                for (Dict d : forLang("ja")) {
                    if (d.terms == null) continue;
                    for (String js : d.terms.get(t)) {
                        Map<String, Object> m = Json.obj(Json.parse(js));
                        String rd = Json.str(m.get("r"), "");
                        if (!rd.isEmpty()) { found = new String[]{t, rd}; break outer; }
                    }
                }
            }
        } catch (IOException ignored) { }
        readCache.put(surface, found == null ? NONE : found);
        return found;
    }

    /** Japanese: the commonest kanji (of the 2500) that the KNOWN words use at most WEAK times, commonest first, at most LIMIT of them:
     *  [{c, on, kun, m, grade, jlpt, freq, strokes, known (words using it), ex (up to 5 of those words)}]. Needs a KANJIDIC dictionary. */
    public List<Map<String, Object>> weakKanji(Set<String> knownWords, int weak, int limit) {
        Map<String, Integer> count = new HashMap<>();
        Map<String, List<String>> examples = new HashMap<>();
        for (String kw : knownWords) {
            int br = kw.indexOf('【');
            String w = br > 0 ? kw.substring(0, br) : kw;
            Set<Character> seen = new HashSet<>();
            for (int i = 0; i < w.length(); i++) if (Ja.isHan(w.charAt(i)) && seen.add(w.charAt(i))) {
                String c = String.valueOf(w.charAt(i));
                count.merge(c, 1, Integer::sum);
                List<String> ex = examples.computeIfAbsent(c, x -> new ArrayList<>());
                if (ex.size() < 5 && !ex.contains(w)) ex.add(w);
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Dict d : forLang("ja")) for (Map<String, Object> k : d.kanjiRows()) {
            String fr = Json.str(k.get("freq"), "");
            int f = fr.matches("\\d+") ? Integer.parseInt(fr) : 99999;
            int used = count.getOrDefault(Json.str(k.get("c"), ""), 0);
            if (f > 2500 || used > weak) continue;
            k.put("known", used);
            k.put("ex", examples.getOrDefault(Json.str(k.get("c"), ""), new ArrayList<String>()));
            rows.add(k);
        }
        rows.sort((a, b) -> Integer.compare(Integer.parseInt(Json.str(a.get("freq"), "99999")), Integer.parseInt(Json.str(b.get("freq"), "99999"))));
        return rows.size() > limit ? new ArrayList<>(rows.subList(0, limit)) : rows;
    }

    /** Japanese: is the string a headword, or an inflected form of one, in a Japanese dictionary? (what cuts the text into words) */
    public boolean listedJa(String s) {
        Boolean c = jaCache.get(s);
        if (c != null) return c;
        boolean r = listedJa0(s);
        jaCache.put(s, r);
        return r;
    }

    private boolean listedJa0(String s) {
        List<Dict> ds = forLang("ja");
        try {
            for (Dict d : ds) if (d.terms != null && !d.terms.get(s).isEmpty()) return true;
            if (s.length() > 1) for (String lemma : Ja.deinflect(s)) for (Dict d : ds) if (d.terms != null && !d.terms.get(lemma).isEmpty()) return true;
        } catch (IOException ignored) { }
        return false;
    }

    public boolean hasTerms(String lang) {
        for (Dict d : forLang(lang)) if (d.terms != null) return true;
        return false;
    }

    /** Headwords starting with PREFIX, for the search box. */
    public List<String> suggest(String prefix, String lang, int limit) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        try {
            for (Dict d : forLang(lang)) if (d.terms != null) out.addAll(d.terms.keysWithPrefix(prefix, limit));
        } catch (IOException ignored) { }
        List<String> l = new ArrayList<>(out);
        return l.size() > limit ? l.subList(0, limit) : l;
    }
}
