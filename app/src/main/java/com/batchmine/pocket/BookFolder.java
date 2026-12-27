package com.batchmine.pocket;

import android.net.Uri;

import com.batchmine.pocket.core.BookFile;
import com.batchmine.pocket.core.BookLang;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.Meta;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A folder of books and its subfolders: each book is read in, once if it is there in several kinds of files; the subfolder it was in becomes a tag.
 * Since 27 Dec 2026 each book goes to the language its text is in, when you learn it, or all to one language if you say so; the work goes on in the
 * background, and where it was after a stop.
 */
final class BookFolder {
    private BookFolder() { }

    private static final String JOB = "bookfolder", INTO = "bookfolder_into", OTHER = "bookfolder_other";
    private static final int MANY = 30000;

    static void register() { Jobs.maker(JOB, m -> job(m)); }

    private static Map<String, Object> map(String pref) { try { return new LinkedHashMap<>(Json.obj(Json.parse(App.get().prefs().getString(pref, "{}")))); } catch (RuntimeException e) { return new LinkedHashMap<>(); } }

    private static void set(String pref, String k, String v) { Map<String, Object> m = map(pref); m.put(k, v); App.get().prefs().edit().putString(pref, Json.write(m)).apply(); }

    /** The language of a book for you: the one of its text when you learn it, else NOW. */
    static String of(com.batchmine.pocket.core.Book b, String now) {
        List<String> mine = Langs.mine();
        String t = BookLang.of(b, mine);
        return mine.contains(t) ? t : now;
    }

    /** A folder was chosen: sorted, or all into the language you are in? With one language there is nothing to ask. */
    static void ask(MainActivity a, Uri tree) {
        String now = App.get().lang();
        if (Langs.mine().size() < 2) { begin(a, tree, now, true); return; }
        Ui.choose(a, "Books of this folder", new String[]{"Sort them by language\nGlossa looks into each book. One in a language you do not learn is left out", "All of them into " + Lang.name(now) + "\nWhatever they are written in"}, -1, i -> begin(a, tree, i == 0 ? "" : now, true));
    }

    /** INTO: the language for all of them, "" = sorted. */
    private static void begin(MainActivity a, Uri tree, String into, boolean first) {
        App.get().bg(() -> {
            String name = Folders.name(a, tree);
            if (first) { Folders.remember(a, tree, "book", name); set(INTO, tree.toString(), into); }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tree", tree.toString()); m.put("name", name); m.put("into", into);
            App.get().post(() -> { Jobs.add(a, job(m)); Ui.toast(a, "Looking through “" + name + "”. It goes on while you do something else."); });
        });
    }

    static void again(MainActivity a, Uri tree) { begin(a, tree, Json.str(map(INTO).get(tree.toString()), ""), false); }

    static Jobs.Job job(Map<String, Object> m) {
        String tree = Json.str(m.get("tree"), ""), name = Json.str(m.get("name"), "Folder"), into = Json.str(m.get("into"), "");
        return new Jobs.Job(JOB + ":" + tree, "Books of “" + name + "”", Jobs.MAKE, j -> run(j, Uri.parse(tree), name, into)).keep(JOB, m);
    }

    private static void run(Jobs.Job j, Uri tree, String name, String into) throws IOException {
        App app = App.get();
        j.at("Looking through the folder", 0);
        Folders.Result r = Folders.walk(app, tree, MANY);
        List<String> mine = Langs.mine();
        Set<String> seen = Folders.seen(app, "book");
        Map<String, Object> other = map(OTHER);                                  // books in a language you do not learn: they come when you begin it
        Map<String, List<String>> beside = new HashMap<>();
        for (Folders.Item it : r.files) beside.computeIfAbsent(String.join("/", it.rel), k -> new ArrayList<>()).add(it.name);
        List<Folders.Item> todo = new ArrayList<>();
        int left = 0;
        for (Folders.Item it : r.files) {
            String id = it.uri.toString();
            if (!BookFile.inFolder(it.name) || seen.contains(id) || BookFile.better(it.name, beside.get(String.join("/", it.rel)))) continue;
            if (into.isEmpty() && other.containsKey(id) && !mine.contains(Json.str(other.get(id), ""))) { left++; continue; }
            todo.add(it);
        }
        String now = into.isEmpty() ? app.lang() : into;
        Map<String, Integer> to = new LinkedHashMap<>();
        int failed = 0, scans = 0, done = 0, was = left;
        try {
            for (Folders.Item it : todo) {
                if (j.cancelled) throw new IOException("stopped");
                j.at((done + 1) + " of " + todo.size() + " · " + it.name, done / (double) todo.size());
                String id = it.uri.toString();
                String[] text = {""}, went = {now};
                try {
                    String bid = BookAdd.from(app, it.uri, it.name, now, b -> {
                        if (!into.isEmpty()) return into;
                        text[0] = BookLang.of(b, mine);
                        if (text[0].isEmpty()) return now;                     // (it does not say: a book of tables, a few lines)
                        went[0] = text[0];
                        return mine.contains(text[0]) ? text[0] : null;
                    });
                    if (bid == null) { other.put(id, text[0]); left++; }
                    else {
                        seen.add(id);
                        other.remove(id);
                        to.merge(went[0], 1, Integer::sum);
                        if (it.rel.length > 0) tag(bid, it.rel[0]);
                    }
                } catch (BookAdd.Scan e) { e.drop(); seen.add(id); scans++; }
                catch (IOException | RuntimeException e) { if (j.cancelled) throw new IOException("stopped", e); failed++; }
                if (++done % 20 == 0) keep(seen, other);
            }
        } finally { keep(seen, other); }
        List<String> say = new ArrayList<>();
        for (Map.Entry<String, Integer> e : to.entrySet()) say.add(e.getValue() + " " + Lang.name(e.getKey()));
        String s = say.isEmpty() ? "Nothing new in “" + name + "”" : "Books from “" + name + "”: " + String.join(", ", say);
        if (left > was) s += ". " + (left - was) + " in languages you do not learn left out";
        if (scans > 0) s += ". " + scans + " scanned PDF" + (scans == 1 ? "" : "s") + " left out: open them one by one with “Open a file”";
        if (failed > 0) s += ". " + failed + " could not be read";
        String all = s;
        app.prefs().edit().putString("bookfolder_said", all).apply();
        app.post(() -> Ui.toast(app, all));
    }

    private static void keep(Set<String> seen, Map<String, Object> other) {
        Folders.markSeen(App.get(), "book", seen);
        App.get().prefs().edit().putString(OTHER, Json.write(other)).apply();
    }

    /** The folder it was in is a tag. */
    private static void tag(String id, String folder) {
        String key = Details.bookKey(id), t = Meta.tag(folder);
        Map<String, Object> e = Details.get(key), f = new LinkedHashMap<>();
        List<String> tags = Meta.list(e, "tags");
        if (t.isEmpty() || tags.contains(t)) return;
        tags.add(t);
        f.put("tags", tags);
        Meta.update(e, f, System.currentTimeMillis());
        Details.put(key, e);
    }
}
