package com.batchmine.pocket;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Bookmarks;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The bookmarks of one book on the phone (24 Dec 2026); a book from the PC has the same ones in the PC's Reader. */
final class PageMarks {
    private final App app = App.get();
    private final Book book;

    PageMarks(Book book) { this.book = book; }

    private String key() { return "bm_" + book.id; }

    List<Object> all() {
        try { return new ArrayList<>(Json.arr(Json.parse(app.prefs().getString(key(), "[]")))); } catch (RuntimeException e) { return new ArrayList<>(); }
    }

    private void keep(List<Object> l) { app.prefs().edit().putString(key(), Json.write(l)).apply(); }

    Map<String, Object> at(int c, int from, int to) { return Bookmarks.at(all(), c, from, to); }

    /** Puts a bookmark on paragraph FROM, or takes off the one on the page FROM..TO. True: there is one now. */
    boolean toggle(int c, int from, int to, Runnable changed) {
        Map<String, Object> have = at(c, from, to);
        if (have != null) { remove(have, changed); return false; }
        List<Object> l = all();
        l.add(Bookmarks.make(book, c, from, System.currentTimeMillis()));
        l.sort((x, y) -> { Map<String, Object> m = Json.obj(x), n = Json.obj(y); int d = Double.compare(Json.num(m.get("c"), 0), Json.num(n.get("c"), 0)); return d != 0 ? d : Double.compare(Json.num(m.get("p"), 0), Json.num(n.get("p"), 0)); });
        keep(l);
        changed(changed);
        return true;
    }

    void remove(Map<String, Object> m, Runnable changed) {
        String id = Json.str(m.get("id"), "");
        List<Object> l = all();
        l.removeIf(o -> id.equals(Json.str(Json.obj(o).get("id"), "")));
        keep(l);
        if (Json.num(m.get("pc"), 0) == 1) PcNotes.drop("bm", book.id, id);
        changed(changed);
    }

    /** Both sides get what the other has. The PC off: with the next sync. CHANGED runs when the list here is another one now. */
    void sync(Runnable changed) { PcNotes.sync(book, changed); }

    private void changed(Runnable then) { PcNotes.wait(book.id); sync(then); }
}
