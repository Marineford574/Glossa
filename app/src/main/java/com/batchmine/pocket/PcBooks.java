package com.batchmine.pocket;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The Read library of the PC (24 Dec 2026): its books with place, author, how much of them is known, your shelves and series. Kept on the phone, so the
 *  library is there at once and with the PC off, as PcVideos does it for the videos. */
final class PcBooks {
    private PcBooks() { }

    private static final Map<String, Map<String, Object>> RAW = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String, Long> ASKED = new HashMap<>();
    private static boolean busy;

    /** A test starts with a PC that was not asked yet. */
    static void forgetForTest() { RAW.clear(); ASKED.clear(); busy = false; }
    /** The PC did not answer the last time it was asked. */
    static boolean offline;

    private static File file(String lang) { return new File(App.get().dir("pclists"), "library_" + lang + ".json"); }

    /** What the PC said last: {docs: [...], shelves: [...], of: {key: [shelf ids]}, series: {key: {name, n}}}; empty when it was never asked. */
    static Map<String, Object> raw(String lang) {
        Map<String, Object> m = RAW.get(lang);
        if (m == null) {
            try { m = Json.obj(Json.parse(new String(Files.readAllBytes(file(lang).toPath()), StandardCharsets.UTF_8))); }
            catch (IOException | RuntimeException e) { m = new LinkedHashMap<>(); }
            RAW.put(lang, m);
        }
        return m;
    }

    static List<Object> docs(String lang) { return Json.arr(raw(lang).get("docs")); }

    // ---------------------------------------------------------------- web pages nobody chose (29 Dec 2026)
    private static String asidePref(String lang) { return "aside_" + lang; }

    /** Keeps which pages the PC leaves out of Read (YouTube, X and others where only a word was looked up), from an ANSWER that says so. */
    static void aside(String lang, Map<String, Object> answer) {
        if (!answer.containsKey("aside")) return;                              // an older PC
        java.util.Set<String> now = new java.util.HashSet<>();
        for (Object o : Json.arr(answer.get("aside"))) {
            Map<String, Object> x = Json.obj(o);
            now.add((Json.bool(x.get("social"), false) ? "s" : "") + "pc" + Json.str(x.get("key"), ""));
        }
        android.content.SharedPreferences sp = App.get().prefs();
        if (!now.equals(sp.getStringSet(asidePref(lang), null))) sp.edit().putStringSet(asidePref(lang), now).apply();
    }

    static java.util.Set<String> asideOf(String lang) { return App.get().prefs().getStringSet(asidePref(lang), java.util.Collections.emptySet()); }

    /** The copy ID of such a page is left out here too; one that is no video or social page stays when you have read in it here. The file is kept. */
    static boolean left(java.util.Set<String> aside, String id) {
        return aside.contains("s" + id) || (aside.contains(id) && App.get().prefs().getFloat("rf_" + id, 0) <= 0);
    }

    /** Copies of web pages that came with the name of their file as title ("neve-a-roma-8c3041") get the page's own title from the PC's
     *  list BOOKS (29 Dec 2026). Not on the screen's thread. True: some did. */
    static boolean names(List<Object> books) {
        boolean some = false;
        for (Object o : books) {
            Map<String, Object> x = Json.obj(o);
            String t = Json.str(x.get("title"), "");
            File f = new File(App.get().dir("books"), "pc" + Json.str(x.get("key"), "") + ".json");
            if (t.isEmpty() || fileName(t) || !f.isFile()) continue;
            try {
                MainActivity.BookInfo known = MainActivity.known(f);
                if (known != null && !fileName(known.orig == null ? known.title : known.orig)) continue;          // (not read again each time)
                com.batchmine.pocket.core.Book b = com.batchmine.pocket.core.Book.read(f);
                if (!fileName(b.title)) continue;
                b.title = t;
                b.store(f);
                MainActivity.forget(f);
                some = true;
            } catch (IOException | RuntimeException e) { App.get().report("a page kept its file's name", e); }
        }
        return some;
    }

    private static boolean fileName(String t) { return t.matches("\\S*-[0-9a-f]{6}"); }

    /** The PC's shelves after a change. */
    static void shelves(String lang, Map<String, Object> now) {
        Map<String, Object> m = new LinkedHashMap<>(raw(lang));
        for (String k : new String[]{"shelves", "of", "series"}) if (now.containsKey(k)) m.put(k, now.get(k));
        RAW.put(lang, m);
        try { Files.write(file(lang).toPath(), Json.write(m).getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { App.get().report("the PC's shelves were not kept", e); }
    }

    /** Asks when the last answer is older than two minutes (or NOW); CHANGED runs when there is something new to show (or NOW). */
    static void refresh(String lang, boolean now, Runnable changed) {
        App app = App.get();
        PcLink pc = app.pc();
        Long at = ASKED.get(lang);
        if (pc == null || busy || (!now && at != null && System.currentTimeMillis() - at < 120000)) return;
        busy = true;
        app.bg(() -> {
            OwnShelves.flush(lang);
            Map<String, Object> got = null;
            try { got = pc.get("/api/reader/list?lang=" + PcLink.enc(lang), 60000); } catch (IOException | RuntimeException ignored) { /* offline */ }
            Map<String, Object> m = got;
            String js = m == null ? "" : Json.write(m);
            if (m != null) aside(lang, m);
            boolean named = m != null && names(Json.arr(m.get("docs")));
            app.post(() -> {
                busy = false;
                offline = m == null;
                ASKED.put(lang, System.currentTimeMillis());
                boolean other = m != null && !js.equals(Json.write(raw(lang)));
                if (other) {
                    RAW.put(lang, m);
                    app.bg(() -> { try { Files.write(file(lang).toPath(), js.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { app.report("the PC's library was not kept", e); } });
                }
                if (other || named || now) changed.run();
            });
        });
    }
}
