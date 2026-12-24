package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.batchmine.pocket.core.Dict;
import com.batchmine.pocket.core.DictCc;
import com.batchmine.pocket.core.Dictionaries;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Dictionaries and base forms shared with the PC (22 Dec 2026): its dictionary files are listed here and copied with a tap (needs linux76); a base form
 * you correct goes to the PC and its corrections come here; words nothing here can trace to a base form are asked of the PC's word analysis at a sync.
 */
final class PcDicts {
    private PcDicts() { }

    private static final Map<String, List<Object>> RAW = new HashMap<>();
    private static final Map<String, String> ERR = new HashMap<>();
    private static final Set<String> ASKING = new java.util.HashSet<>();

    /** The list for LANG, or null while it is asked for (CHANGED runs when it is there); an error is in error(). */
    static List<Object> list(String lang, Runnable changed) {
        List<Object> l = RAW.get(lang);
        if (l != null || ERR.containsKey(lang) || !ASKING.add(lang)) return l;
        App app = App.get();
        PcLink pc = app.pc();
        app.bg(() -> {
            List<Object> got = null;
            String err = "";
            try { got = Json.arr(pc.get("/api/pocket/dicts?lang=" + PcLink.enc(lang), 60000).get("dicts")); }
            catch (IOException e) {
                String m = String.valueOf(e.getMessage());
                err = m.equals("unknown") || m.equals("not found") || m.contains("too old") ? "The Glossa on the PC is too old for this. It needs linux76 or newer." : "The PC does not answer now.";
            }
            List<Object> g = got;
            String er = err;
            app.post(() -> { ASKING.remove(lang); if (g != null) RAW.put(lang, g); else ERR.put(lang, er); changed.run(); });
        });
        return null;
    }

    static String error(String lang) { return ERR.getOrDefault(lang, ""); }

    static void forget() { RAW.clear(); ERR.clear(); }

    private static File dcc(String file, String lang) {
        return new File(App.get().dir("dictcc"), file.replaceAll("\\.[A-Za-z0-9]{1,4}$", "").replaceAll("[^\\w. -]+", "_") + " [" + lang + "].dcc");
    }

    /** "" not here, "old" the PC has another revision of it, "here". */
    static String have(Map<String, Object> x, String lang) {
        if ("dict.cc".equals(x.get("kind"))) return dcc(Json.str(x.get("file"), ""), lang).isFile() ? "here" : "";
        for (Dict d : App.get().dicts.list()) if (d.title.equals(x.get("title"))) return d.revision.equals(Json.str(x.get("rev"), "")) ? "here" : "old";
        return "";
    }

    static String jobId(Map<String, Object> x) { return "dict:" + Json.str(x.get("id"), ""); }

    static void get(Activity a, List<Map<String, Object>> xs, String lang, Runnable started) {
        long sum = 0;
        for (Map<String, Object> x : xs) sum += (long) Json.num(x.get("size"), 0);
        Runnable go = () -> { for (Map<String, Object> x : xs) Jobs.add(a, new Jobs.Job(jobId(x), Json.str(x.get("title"), "Dictionary"), Jobs.MAKE, j -> copy(j, x, lang))); started.run(); };
        if (PcPods.metered(a) && sum > (5 << 20)) Ui.dialog(a).setTitle("You are on mobile data").setMessage("Copy " + Ui.size(sum) + " over it?").setPositiveButton("Copy now", (d, w) -> go.run()).setNegativeButton("Not now", null).show();
        else go.run();
    }

    private static void copy(Jobs.Job j, Map<String, Object> x, String lang) throws IOException {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) throw new IOException("the PC is not linked");
        String id = Json.str(x.get("id"), "");
        File f = new File(app.getCacheDir(), "dict_" + id.replaceAll("\\W", ""));
        long size = (long) Json.num(x.get("size"), 0);
        if (!f.isFile() || f.length() != size) pc.download("/api/pocket/file?id=" + PcLink.enc(id), f, new PcLink.Bytes() {
            @Override public void progress(long done, long total) { j.at("Copying " + Ui.size(done), 0.5 * done / Math.max(1, total)); }
            @Override public boolean cancelled() { return j.cancelled; }
        });
        j.at("Reading it in", 0.5);
        try (InputStream in = new BufferedInputStream(new FileInputStream(f), 1 << 16)) {
            if ("dict.cc".equals(x.get("kind"))) {
                String name = Json.str(x.get("file"), "dict.cc.txt");
                File out = dcc(name, lang), tmp = new File(out.getPath() + ".part");
                try (OutputStream o = new BufferedOutputStream(new FileOutputStream(tmp))) { DictCc.convert(in, name, lang, o); }
                if (!tmp.renameTo(out)) throw new IOException("could not store " + name);
                app.dictCcChanged();
            } else {
                File d = Dict.importZip(in, app.dicts.root, (what, n) -> {
                    if (j.cancelled) throw new IllegalStateException("cancelled");
                    j.at(what.equals("sorting") ? "Sorting, nearly done" : n + " entries", 0.5 + 0.45 * n / (n + 200000.0));
                });
                Dict.setLang(d, lang);
                app.dicts.reload();
            }
        } finally { //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }

    // ---------------------------------------------------------------- base forms
    /** After a sync of LANG (in the background): your corrections both ways, then the words nothing here knows a base form of. */
    static void forms(App app, PcLink pc, String lang) {
        try {
            synchronized (PcDicts.class) {
                List<Object> wait = waiting(app);
                while (!wait.isEmpty()) {
                    pc.post("/api/lemma/fix", Json.obj(wait.get(0)), 15000);
                    wait.remove(0);
                    app.prefs().edit().putString("fix_wait", Json.write(wait)).apply();
                }
                Map<String, Object> r = pc.get("/api/lemma/fixes?lang=" + PcLink.enc(lang), 15000);
                if (r.get("fixes") instanceof Map && waiting(app).isEmpty()) app.dicts.fixes(lang, Json.obj(r.get("fixes")));
            }
            List<String> open = app.dicts.openWords(lang, 600);
            if (open.isEmpty()) return;
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("lang", lang);
            b.put("words", new ArrayList<Object>(open));
            app.dicts.learned(lang, Json.obj(pc.post("/api/pocket/forms", b, 60000).get("forms")));
        } catch (IOException | RuntimeException ignored) { }                      // an older PC, or gone meanwhile: the next sync tries again
    }

    private static List<Object> waiting(App app) {
        try { return new ArrayList<>(Json.arr(Json.parse(app.prefs().getString("fix_wait", "[]")))); } catch (RuntimeException e) { return new ArrayList<>(); }
    }

    /** WORD belongs to BASE from now on ("" = as the dictionaries say), here and on the PC. */
    static void fix(String lang, String word, String base) {
        App app = App.get();
        app.dicts.fix(word, lang, base);
        app.bg(() -> {
            synchronized (PcDicts.class) {
                List<Object> wait = waiting(app);
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("lang", lang); b.put("word", word.trim().toLowerCase()); b.put("base", base);
                wait.add(b);
                app.prefs().edit().putString("fix_wait", Json.write(wait)).commit();
            }
            PcLink pc = app.pc();
            if (pc != null) forms(app, pc, lang);
        });
    }

    /** "Which word is this a form of?": the headwords found, the PC's answer for the sentence, or one typed in. */
    static void choose(Activity a, String lang, String word, String sentence, Dictionaries.Result r, Runnable then) {
        App app = App.get();
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        Dialog[] d = new Dialog[1];
        l.addView(Ui.hint(a, "Which word is “" + word + "” a form of? Your answer counts from now on, for the colours and cards too, and goes to the PC."));
        Flow f = new Flow(a, 8);
        f.setPadding(0, Ui.dp(a, 10), 0, Ui.dp(a, 10));
        String mine = app.dicts.fixOf(word, lang);
        LinkedHashSet<String> have = new LinkedHashSet<>();
        if (!mine.isEmpty()) have.add(mine);
        if (r != null && !r.parts) for (Dictionaries.Hit h : r.hits) if (have.size() < 8) have.add(h.term);
        java.util.function.Consumer<String> take = b -> { Ui.dismiss(d[0]); fix(lang, word, b); then.run(); };
        for (String b : have) f.addView(Kit.assist(a, b, "It is a form of " + b, b.equals(mine), v -> take.accept(b)));
        l.addView(f);
        EditText own = Ui.input(a, "", "another base form");
        own.setSingleLine(true);
        own.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        l.addView(own);
        Flow g = new Flow(a, 8);
        g.setPadding(0, Ui.dp(a, 10), 0, 0);
        g.addView(Kit.assist(a, "Use this", "Use the base form typed in", true, v -> { String b = own.getText().toString().trim(); if (!b.isEmpty()) take.accept(b); }));
        if (!mine.isEmpty()) g.addView(Kit.assist(a, "Undo my correction", "As the dictionaries say again", false, v -> take.accept("")));
        l.addView(g);
        d[0] = Ui.sheet(a, "Base form", Ui.scroll(a, l), true);
        PcLink pc = app.pc();
        if (pc != null) app.bg(() -> {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("lang", lang); b.put("word", word); b.put("sentence", sentence);
            String base;
            try { base = Json.str(pc.post("/api/lemma", b, 15000).get("base"), ""); } catch (IOException | RuntimeException e) { return; }
            app.post(() -> { if (!base.isEmpty() && have.add(base)) f.addView(Kit.assist(a, base + " (PC)", "The PC says " + base, false, v -> take.accept(base))); });
        });
    }
}
