package com.batchmine.pocket;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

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

/** The English of a book, paragraph by paragraph: the published translation when the PC has one that is split the same way, else the PC's AI.
 *  What was fetched once stays on the phone (files/english), so it is there with the PC off. */
final class English {
    interface Got { void text(String text, String error); }

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();     // one question after the other, in the order you ask
    private static final int CHUNK = 550;                                                // the PC takes 600 characters of a line at a time

    final String id, lang;
    private final File own, pub;
    private final Map<String, String> have = new ConcurrentHashMap<>();
    private volatile List<String> pubTitles = new ArrayList<>();
    private volatile List<List<String>> pubParas = new ArrayList<>();
    volatile String pubName = "";

    English(String id, String lang) {
        this.id = id;
        this.lang = lang;
        File d = App.get().dir("english");
        String n = id.replaceAll("[^\\w.-]", "_");
        own = new File(d, n + ".json");
        pub = new File(d, n + ".pub.json");
        for (Map.Entry<String, Object> e : read(own).entrySet()) have.put(e.getKey(), String.valueOf(e.getValue()));
        takePub(read(pub));
    }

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

    /** The English of paragraph P of a chapter when it is on the phone, else null. */
    String of(int chapter, String title, List<String> paras, int p) {
        List<String> same = published(chapter, title);
        if (same.size() == paras.size() && p < same.size()) return same.get(p);          // split the same way: they stand side by side
        return have.get(key(paras.get(p)));
    }

    /** Asks the PC for the English of one paragraph (kept from then on). The answer comes on the screen's thread. */
    void ask(String para, Got then) {
        App app = App.get();
        WORK.execute(() -> {
            String err = "", text = have.get(key(para));
            if (text == null) try { text = fetch(para); } catch (IOException | RuntimeException e) { err = String.valueOf(e.getMessage()); }
            String t = text, r = err;
            app.post(() -> then.text(t, r));
        });
    }

    private String fetch(String para) throws IOException {
        PcLink pc = App.get().pc();
        if (pc == null) throw new IOException("Link the PC first: it translates");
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
        return out.toString();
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
