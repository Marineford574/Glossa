package com.batchmine.pocket;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Bookmarks;
import com.batchmine.pocket.core.Highlights;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The bookmarks and highlights of a book, the same here and in the PC's Reader (28 Dec 2026; the highlights only went there at once, and not at all
 * when the PC was off). A book with changes the PC does not have yet is written down (wait) and goes with the next sync, or when it is opened.
 */
final class PcNotes {
    private PcNotes() { }

    private static final String WAIT = "notes_wait";

    private static android.content.SharedPreferences sp() { return App.get().prefs(); }

    static List<Object> list(String pref) {
        try { return new ArrayList<>(Json.arr(Json.parse(sp().getString(pref, "[]")))); } catch (RuntimeException e) { return new ArrayList<>(); }
    }

    static Set<String> gone(String kind, String id) { return new HashSet<>(sp().getStringSet(kind + "gone_" + id, new HashSet<>())); }

    /** Held while a list here is changed; never while the PC is asked, because the screen waits for it. */
    static final Object LOCAL = new Object();

    /** The one with the PC's id QID was taken off here. KIND: "bm" or "hl". */
    static void drop(String kind, String id, String qid) {
        synchronized (LOCAL) {
            Set<String> g = gone(kind, id);
            g.add(qid);
            sp().edit().putStringSet(kind + "gone_" + id, g).apply();
        }
    }

    static void wait(String id) { waiting(id, true); }

    private static void waiting(String id, boolean yes) {
        synchronized (LOCAL) {
            Set<String> w = new HashSet<>(sp().getStringSet(WAIT, new HashSet<>()));
            if (yes ? w.add(id) : w.remove(id)) sp().edit().putStringSet(WAIT, w).apply();
        }
    }

    /** After a change in BOOK, or when it is opened. CHANGED (may be null) runs on the screen's thread when something came from the PC. */
    static void sync(Book book, Runnable changed) {
        PcLink pc = App.get().pc();
        if (pc == null || OwnBooks.key(book.id).isEmpty()) return;
        App.get().bg(() -> {
            try { if (sync(pc, book) && changed != null) App.get().post(changed); }
            catch (IOException | RuntimeException ignored) { /* the PC is off: it is written down */ }
        });
    }

    /** What waits, sent with a sync. */
    static void flush(PcLink pc) {
        if (!sp().getBoolean("notes_first", false)) {                                 // highlights from before 28 Dec 2026 that never got there
            for (Map.Entry<String, String> e : OwnBooks.both().entrySet()) if (!list("hl_" + e.getKey()).isEmpty()) wait(e.getKey());
            sp().edit().putBoolean("notes_first", true).apply();
        }
        for (String id : new ArrayList<>(sp().getStringSet(WAIT, new HashSet<>()))) {
            File f = new File(App.get().dir("books"), id + ".json");
            if (!f.isFile()) { waiting(id, false); continue; }
            if (OwnBooks.key(id).isEmpty()) continue;                                 // it goes there first
            try { sync(pc, Book.read(f)); }
            catch (java.net.SocketException | java.net.SocketTimeoutException e) { return; }
            catch (IOException | RuntimeException e) { App.get().report("The highlights of a book were not sent", e); }
        }
    }

    /** Both sides get what the other has; true: there is something new here. Not on the screen's thread. */
    static boolean sync(PcLink pc, Book book) throws IOException {
        String id = book.id, key = OwnBooks.key(id);
        boolean news = false;
        synchronized (PcNotes.class) {                                               // one after the other: two quick taps must not send an old list last
            for (int round = 0; round < 5; round++) {
                Map<String, Object> notes = pc.get("/api/reader/notes?key=" + PcLink.enc(key), 15000);
                if (Boolean.FALSE.equals(notes.get("book"))) return news;            // the book is not in the PC's Reader any more: what is here stays
                boolean old = !notes.containsKey("book");                      // an older Glossa: it cannot put two sides together, so nothing is taken off here
                List<Object> bm = list("bm_" + id), hl = list("hl_" + id);
                Set<String> bg = gone("bm", id), hg = gone("hl", id);
                Bookmarks.Merged b = Bookmarks.merge(book, bm, Json.arr(notes.get("bookmarks")), bg);
                Highlights.Merged h = Highlights.merge(book, old ? untied(hl, Json.arr(notes.get("quotes"))) : hl, Json.arr(notes.get("quotes")), hg);
                if (b.pcChanged || h.pcChanged) {
                    Map<String, Object> now = new LinkedHashMap<>(notes), out = new LinkedHashMap<>();
                    now.remove("book");
                    now.put("bookmarks", b.pc);
                    now.put("quotes", h.pc);
                    out.put("key", key); out.put("notes", now); out.put("base", notes);
                    pc.post("/api/reader/notes", out, 15000);
                }
                synchronized (LOCAL) {
                    if (!Highlights.same(bm, list("bm_" + id)) || !Highlights.same(hl, list("hl_" + id)) || !bg.equals(gone("bm", id)) || !hg.equals(gone("hl", id))) {      // changed meanwhile: once more
                        Set<String> before = spots(hl), now = spots(list("hl_" + id));
                        for (Object o : h.here) if (before.contains(spot(o)) && !now.contains(spot(o))) drop("hl", id, Json.str(Json.obj(o).get("q"), ""));      // sent just now, and taken off
                        continue;
                    }
                    if (!Highlights.same(bm, b.here) || !Highlights.same(hl, h.here)) news = true;
                    sp().edit().putString("bm_" + id, Json.write(b.here)).putString("hl_" + id, Json.write(h.here)).remove("bmgone_" + id).remove("hlgone_" + id).commit();
                }
                waiting(id, false);
                return news;
            }
        }
        return news;
    }

    private static String spot(Object o) { Map<String, Object> m = Json.obj(o); return (int) Json.num(m.get("c"), 0) + " " + (int) Json.num(m.get("p"), 0) + " " + m.get("text"); }

    private static Set<String> spots(List<Object> l) { Set<String> s = new HashSet<>(); for (Object o : l) s.add(spot(o)); return s; }

    /** The same highlights, those the PC no longer has as if they were new. */
    private static List<Object> untied(List<Object> hl, List<Object> pc) {
        Set<String> there = new HashSet<>();
        for (Object o : pc) there.add(Json.str(Json.obj(o).get("id"), ""));
        List<Object> out = new ArrayList<>();
        for (Object o : hl) {
            Map<String, Object> m = new LinkedHashMap<>(Json.obj(o));
            if (!there.contains(Json.str(m.get("q"), ""))) { m.remove("q"); m.remove("qn"); }
            out.add(m);
        }
        return out;
    }
}
