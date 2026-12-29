package com.batchmine.pocket;

import android.content.Context;
import android.content.SharedPreferences;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Books that are new in the PC's Reader come to the phone by themselves (27 Dec 2026): after a sync and while charging, on Wi-Fi. What the PC had
 * when this was first looked at stays there, and a book that came once does not come again after you deleted it here. Without its audiobook, which
 * is large. Manga stay on the PC.
 */
final class NewBooks {
    private NewBooks() { }

    static final String OFF = "off", MINE = "mine", ALL = "all";
    static final String[] KEYS = {MINE, ALL, OFF}, NAMES = {"The ones you add", "Also those Glossa adds by itself", "Off"};
    /** At most so many in one go; the rest comes the next time. */
    static final int MOST = 25;

    static String which() { return App.get().prefs().getString("newbooks", MINE); }

    static String name() { for (int i = 0; i < KEYS.length; i++) if (KEYS[i].equals(which())) return NAMES[i]; return NAMES[0]; }

    private static String pref(String lang) { return "newbooks_had_" + lang; }

    private static boolean here(String key) { return OwnBooks.here(key) != null; }

    /** Which of the PC's BOOKS are to be copied, for a language where HAD were there or came before. */
    static List<Map<String, Object>> fresh(List<Object> books, Set<String> had, String which) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : books) {
            Map<String, Object> b = Json.obj(o);
            String key = Json.str(b.get("key"), "");
            if (!key.matches("[0-9a-f]{12}") || had.contains(key) || which.equals(OFF) || Json.bool(b.get("manga"), false)) continue;
            if (which.equals(MINE) && Json.bool(b.get("auto"), false)) continue;
            if (out.size() < MOST) out.add(b);
        }
        return out;
    }

    /** Asks the PC for its books of LANGS and puts the new ones in the queue; not on the screen's thread. The number of copies begun. */
    static int look(Context c, PcLink pc, List<String> langs) {
        if (pc == null || which().equals(OFF) || PcPods.metered(c)) return 0;
        int n = 0;
        for (String lang : langs) {
            List<Object> books;
            try {
                Map<String, Object> r = pc.get("/api/pocket/books?lang=" + PcLink.enc(lang), 30000);
                PcBooks.aside(lang, r);
                books = Json.arr(r.get("books"));
                PcBooks.names(books);
            }
            catch (IOException e) { return n; }                                // off, or an older one: the next time
            Set<String> had = had(lang);
            if (had == null) {                                                // the first look: nothing of what is there is new
                had = new HashSet<>();
                for (Object o : books) had.add(Json.str(Json.obj(o).get("key"), ""));
                keep(lang, had);
                continue;
            }
            for (Map<String, Object> b : fresh(books, had, which())) {
                String key = Json.str(b.get("key"), "");
                if (here(key)) { came(lang, key); continue; }
                Jobs.Job j = new Jobs.Job("newbook:" + key, Json.str(b.get("title"), "A book from the PC"), Jobs.COPY, job -> {
                    PcWork.book(job, key, lang);
                    came(lang, key);                                          // only now: one that failed is tried again the next time
                });
                n++;
                App.get().post(() -> Jobs.add(c, j));
            }
        }
        return n;
    }

    private static Set<String> had(String lang) {
        Set<String> s = App.get().prefs().getStringSet(pref(lang), null);
        return s == null ? null : new HashSet<>(s);
    }

    private static void keep(String lang, Set<String> had) { App.get().prefs().edit().putStringSet(pref(lang), had).apply(); }

    private static synchronized void came(String lang, String key) {
        Set<String> s = had(lang);
        if (s == null) s = new HashSet<>();
        if (s.add(key)) keep(lang, s);
    }

    /** Another choice in Settings; switched on again, it begins with what is new from now on. */
    static void choose(String which) {
        App app = App.get();
        SharedPreferences.Editor e = app.prefs().edit();
        if (which().equals(OFF)) for (String k : app.prefs().getAll().keySet()) if (k.startsWith("newbooks_had_")) e.remove(k);
        e.putString("newbooks", which).apply();
    }
}
