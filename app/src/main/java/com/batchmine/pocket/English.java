package com.batchmine.pocket;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.ReadHelp;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The English of a book: the published translation matched sentence by sentence (Parallel), or one that is split into the same paragraphs, else
 *  Azure or the AI of the PC, also sentence by sentence. What was fetched once stays on the phone (files/english), so it is there with the PC off. */
final class English {
    /** One piece of a paragraph and its English. SURE: false when the match is only likely. */
    static final class Bit {
        final int from, to;
        final String en;
        final boolean sure;
        Bit(int from, int to, String en, boolean sure) { this.from = from; this.to = to; this.en = en; this.sure = sure; }
    }

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();     // one question after the other, in the order you ask
    private static final int CHUNK = 550;                                                // the PC takes 600 characters of a line at a time

    final String id, lang;
    private final File own, pub;
    private final Map<String, String> have = new ConcurrentHashMap<>();
    private volatile List<String> pubTitles = new ArrayList<>();
    private volatile List<List<String>> pubParas = new ArrayList<>();
    volatile String pubName = "";
    final Parallel match;
    private volatile boolean whole;                                                      // an older PC: it translates paragraphs, not sentences
    private final Map<String, List<Bit>> cut = new ConcurrentHashMap<>();                // paragraphs translated by the PC, put together once

    English(String id, String lang) {
        this.id = id;
        this.lang = lang;
        File d = App.get().dir("english");
        String n = id.replaceAll("[^\\w.-]", "_");
        own = new File(d, n + ".json");
        pub = new File(d, n + ".pub.json");
        for (Map.Entry<String, Object> e : read(own).entrySet()) have.put(e.getKey(), String.valueOf(e.getValue()));
        takePub(read(pub));
        match = new Parallel(id);
    }

    /** A book was deleted: what was kept beside it goes too. */
    static void forget(String id) {
        String n = id.replaceAll("[^\\w.-]", "_");
        for (String end : new String[]{".json", ".pub.json", ".par.json"}) new File(App.get().dir("english"), n + end).delete();
    }

    /** "The computer's English" was chosen although there is a published translation. */
    boolean machine() { return App.get().prefs().getBoolean("en_mt_" + id, false); }

    void machine(boolean on) { App.get().prefs().edit().putBoolean("en_mt_" + id, on).apply(); }

    /** A published translation is used here: then the computer translates only what you ask for. */
    boolean published() { return !machine() && (match.has() || hasPublished()); }

    private static Map<String, Object> read(File f) {
        if (!f.isFile()) return new LinkedHashMap<>();
        try { return Json.obj(Json.parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8))); }
        catch (IOException | RuntimeException e) { return new LinkedHashMap<>(); }
    }

    private static void write(File f, Object o) {
        try {
            File part = new File(f.getPath() + ".part");
            Files.write(part.toPath(), Json.write(o).getBytes(StandardCharsets.UTF_8));
            Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { App.get().report("The English could not be kept", e); }
    }

    private static String key(String para) { return Integer.toHexString(para.hashCode()) + "-" + para.length(); }

    /** The English of paragraph P of a chapter when it is on the phone, piece by piece, else null. */
    List<Bit> bits(int chapter, String title, List<String> paras, int p) {
        String para = paras.get(p);
        if (!machine()) {
            List<Bit> m = match.of(chapter, p, para);
            if (m != null) return m;
            List<String> same = published(chapter, title);
            if (same.size() == paras.size() && !same.get(p).trim().isEmpty()) return one(para, same.get(p));      // split the same way: they stand side by side
        }
        String k = key(para), all = have.get(k);
        if (all != null) return one(para, all);
        List<Bit> made = cut.get(k);
        if (made != null) return made;
        List<Bit> out = new ArrayList<>();
        boolean rough = false;
        for (int[] s : ReadHelp.sentences(para, lang)) {
            String x = key(para.substring(s[0], s[1])), en = have.get("s" + x);
            if (en == null) {                                                     // the phone's own rough one, until the PC gives a better
                en = have.get("r" + x);
                if (en == null) return null;
                rough = true;
                out.add(new Bit(s[0], s[1], Rough.SIGN + en, false));
            } else out.add(new Bit(s[0], s[1], en, true));
        }
        if (out.isEmpty()) return null;
        if (!rough) cut.put(k, out);
        return out;
    }

    private static List<Bit> one(String para, String en) { return new ArrayList<>(java.util.Collections.singletonList(new Bit(0, para.length(), en, true))); }

    /** The English of the part FROM..TO of a paragraph, for a card; "" when it is not here or only comes with much more around it. */
    static String part(List<Bit> bits, int from, int to) {
        if (bits == null) return "";
        StringBuilder b = new StringBuilder();
        int a = Integer.MAX_VALUE, z = 0;
        for (Bit x : bits) if (Math.min(x.to, to) - Math.max(x.from, from) > Math.min(x.to - x.from, to - from) / 3) {
            b.append(b.length() > 0 ? " " : "").append(x.en.replace('\u2028', ' ').replace('\n', ' '));
            a = Math.min(a, x.from); z = Math.max(z, x.to);
        }
        return b.length() == 0 || (z - a) - (to - from) > Math.max(12, (to - from) / 3) ? "" : b.toString();
    }

    /** Asks the PC for the English of these paragraphs, all their sentences at once (kept from then on). The error ("" = none) comes on the screen's thread. */
    void ask(List<String> paras, java.util.function.Consumer<String> then) {
        App app = App.get();
        WORK.execute(() -> {
            String err = "";
            try { fetch(paras); } catch (IOException | RuntimeException e) { err = MainActivity.explain(e); }
            String r = err;
            app.post(() -> then.accept(r));
        });
    }

    /** Whether the English of PARA is the phone's own rough one (Rough), at least in part. */
    boolean rough(String para) {
        for (int[] s : ReadHelp.sentences(para, lang)) { String x = key(para.substring(s[0], s[1])); if (!have.containsKey("s" + x) && have.containsKey("r" + x)) return !have.containsKey(key(para)); }
        return false;
    }

    private void fetch(List<String> paras) throws IOException {
        boolean here = Rough.here(lang);
        if (here && (App.get().pc() == null || PcBar.reach == PcBar.GONE)) { roughly(paras); return; }
        try { better(paras); }
        catch (PcLink.Missing e) { throw e; }
        catch (IOException e) { if (!here) throw e; roughly(paras); }
    }

    /** The phone translates by itself. */
    private void roughly(List<String> paras) throws IOException {
        java.util.LinkedHashSet<String> todo = new java.util.LinkedHashSet<>();
        for (String p : paras) if (!have.containsKey(key(p))) for (int[] s : ReadHelp.sentences(p, lang)) {
            String x = p.substring(s[0], s[1]);
            if (!have.containsKey("s" + key(x)) && !have.containsKey("r" + key(x))) todo.add(x);
        }
        if (todo.isEmpty()) return;
        List<String> all = new ArrayList<>(todo), got = Rough.of(lang, all);
        for (int k = 0; k < all.size() && k < got.size(); k++) have.put("r" + key(all.get(k)), got.get(k).trim());
        write(own, new LinkedHashMap<>(have));
    }

    private void better(List<String> paras) throws IOException {
        PcLink pc = App.get().pc();
        if (pc == null) throw new IOException("Link the PC first: it translates." + (Rough.can(lang) ? " Or let the phone do it: Settings → Dictionaries → Translation without internet." : ""));
        java.util.LinkedHashSet<String> todo = new java.util.LinkedHashSet<>();
        for (String p : paras) if (!have.containsKey(key(p))) for (int[] s : ReadHelp.sentences(p, lang)) {
            String x = p.substring(s[0], s[1]);
            if (!have.containsKey("s" + key(x))) todo.add(x);
        }
        if (todo.isEmpty()) return;
        if (!whole) try {
            List<String> all = new ArrayList<>(todo);
            for (int i = 0; i < all.size(); i += 60) {
                List<String> part = all.subList(i, Math.min(all.size(), i + 60));
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("lang", lang);
                b.put("texts", new ArrayList<Object>(part));
                List<Object> got = Json.arr(pc.post("/api/pocket/sentran", b, 180000).get("texts"));
                int none = 0;
                for (int k = 0; k < part.size(); k++) {
                    String en = k < got.size() ? Json.str(got.get(k), "").trim() : "";
                    if (en.isEmpty()) none++; else have.put("s" + key(part.get(k)), en);
                }
                write(own, new LinkedHashMap<>(have));
                if (none > 0) throw new IOException("the PC gave no translation for " + (none == 1 ? "one sentence" : none + " sentences"));
            }
            return;
        } catch (PcLink.Missing e) { whole = true; }
        for (String p : paras) if (!have.containsKey(key(p)) && !p.trim().isEmpty()) paragraph(pc, p);
    }

    /** A PC from before 24 Dec 2026: a paragraph at a time. */
    private void paragraph(PcLink pc, String para) throws IOException {
        StringBuilder out = new StringBuilder();
        for (String part : parts(para, CHUNK)) {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("lang", lang);
            b.put("text", part.replace('\u2028', ' '));
            Map<String, Object> r = pc.post("/api/ai/translate", b, 90000);
            String err = Json.str(r.get("error"), ""), t = Json.str(r.get("text"), "").trim();
            if (!err.isEmpty() || t.isEmpty()) throw new IOException(err.isEmpty() ? "The PC gave no translation" : err);
            out.append(out.length() > 0 ? " " : "").append(t);
        }
        have.put(key(para), out.toString());
        write(own, new LinkedHashMap<>(have));
    }

    /** The text cut into pieces of at most MAX characters, at the ends of sentences where that goes, else at spaces. */
    static List<String> parts(String s, int max) {
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder();
        for (String x : s.split("(?<=[.!?…。！？])\\s*")) {
            while (x.length() > max) {
                if (b.length() > 0) { out.add(b.toString().trim()); b.setLength(0); }
                int cut = x.lastIndexOf(' ', max);
                if (cut < max / 2) cut = max;
                out.add(x.substring(0, cut).trim());
                x = x.substring(cut);
            }
            if (b.length() + x.length() + 1 > max) { out.add(b.toString().trim()); b.setLength(0); }
            if (b.length() > 0) b.append(' ');
            b.append(x);
        }
        if (b.toString().trim().length() > 0) out.add(b.toString().trim());
        return out;
    }

    // ---------------------------------------------------------------- the published translation (classics from the PC)
    private void takePub(Map<String, Object> m) {
        List<String> ts = new ArrayList<>();
        List<List<String>> ps = new ArrayList<>();
        for (Object o : Json.arr(m.get("chapters"))) {
            Map<String, Object> c = Json.obj(o);
            ts.add(Json.str(c.get("t"), "").trim());
            List<String> p = new ArrayList<>();
            for (Object x : Json.arr(c.get("p"))) p.add(String.valueOf(x));
            ps.add(p);
        }
        pubName = Json.str(m.get("title"), "");
        pubTitles = ts;
        pubParas = ps;
    }

    boolean hasPublished() { return !pubParas.isEmpty(); }

    /** Asks the PC once whether a published English exists and copies it. THEN runs only when there is one now. */
    void findPublished(Runnable then) {
        PcLink pc = App.get().pc();
        if (hasPublished() || pc == null || !id.startsWith("pc")) return;
        WORK.execute(() -> {
            try {
                String q = "/api/readers/english?key=" + PcLink.enc(id.substring(2));
                if (!Json.bool(pc.get(q + "&probe=1", 15000).get("has"), false)) return;
                Map<String, Object> m = pc.get(q, 120000);
                if (Json.arr(m.get("chapters")).isEmpty()) return;
                write(pub, m);
                takePub(m);
                App.get().post(then);
            } catch (IOException | RuntimeException ignored) { /* an older PC, or none: the AI's English stays */ }
        });
    }

    /** The published English of a chapter: the one with the same title ("Section 1–8" takes the sections 1 to 8), else the one at the same place. */
    List<String> published(int chapter, String title) {
        List<String> ts = pubTitles, out = new ArrayList<>();
        List<List<String>> ps = pubParas;
        if (ps.isEmpty()) return out;
        String t = title == null ? "" : title.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*?)(\\d+)\\s*[–-]\\s*(\\d+)$").matcher(t);
        if (m.matches() && m.group(2).length() < 6 && m.group(3).length() < 6) {
            int a = Integer.parseInt(m.group(2)), z = Integer.parseInt(m.group(3));
            for (int k = a; k <= z && k - a < 2000; k++) { int at = ts.indexOf((m.group(1) + k).trim()); if (at >= 0) out.addAll(ps.get(at)); }
            if (!out.isEmpty()) return out;
        }
        int at = t.isEmpty() ? -1 : ts.indexOf(t);
        if (at < 0) at = Math.min(ps.size() - 1, chapter);
        out.addAll(ps.get(at));
        return out;
    }
}
