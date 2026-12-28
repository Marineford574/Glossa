package com.batchmine.pocket;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Bookmarks;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.Meta;
import com.batchmine.pocket.core.ReadEra;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The books of the reading app ReadEra (26 Dec 2026): its backup says how far each was read, its bookmarks, quotes, notes and collections (they become shelves); the books are
 * taken from their folder on the phone. The work goes on in the background, and where it stopped after the app was closed. Doing it again with a newer
 * backup adds what is new. What each book came to is written down in readera/log.txt, a line "id TAB what": the id of the book in Glossa, "~de" for
 * a book in another language, "!scan", "!bad", or nothing when it was not tried to the end.
 */
final class FromReadEra {
    private FromReadEra() { }

    private static final String JOB = "readera", FOLDER = "readera";
    private static final int MANY = 30000;

    private static File dir() { return App.get().dir("readera"); }
    private static File backup() { return new File(dir(), "backup.bak"); }
    private static File log() { return new File(dir(), "log.txt"); }
    private static SharedPreferences sp() { return App.get().prefs(); }

    static void register() { Jobs.maker(JOB, m -> backup().isFile() ? job(m) : null); }

    // ---------------------------------------------------------------- the way in
    static void start(MainActivity a) {
        if (backup().isFile()) { page(a); return; }
        Ui.dialog(a).setTitle("Books from ReadEra")
                .setMessage("1. In ReadEra, make a backup of your library (it is in ReadEra's settings). It is a file that ends in .bak.\n2. Choose that file here.\n\nThe backup holds your places, quotes, bookmarks and collections, but not the books. Glossa takes those from their folder on the phone, which you choose next.")
                .setPositiveButton("Choose the backup", (d, w) -> a.pickReadEra()).setNegativeButton("Cancel", null).show();
    }

    /** U is a backup of ReadEra: it is kept (the work goes on from it later), then its page opens. */
    static void open(MainActivity a, Uri u) {
        Ui.toast(a, "Reading the backup…");
        App.get().bg(() -> {
            File part = new File(dir(), "backup.part");
            try {
                try (InputStream in = a.getContentResolver().openInputStream(u)) {
                    if (in == null) throw new IOException("Could not open the file.");
                    Files.copy(in, part.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                ReadEra.read(part);
                Files.move(part.toPath(), backup().toPath(), StandardCopyOption.REPLACE_EXISTING);
                App.get().post(() -> { if (!a.isFinishing()) page(a); });
            } catch (IOException | RuntimeException e) { App.get().post(() -> { if (!a.isFinishing()) Ui.alert(a, "Could not read the backup", MainActivity.explain(e)); }); }
            finally { part.delete(); }
        });
    }

    static void folder(MainActivity a, Uri tree) {
        App.get().bg(() -> {
            Folders.remember(a, tree, FOLDER, Folders.name(a, tree));
            App.get().post(() -> { if (!a.isFinishing()) page(a); });
        });
    }

    // ---------------------------------------------------------------- what to bring
    static final class Want {
        final Set<String> langs = new LinkedHashSet<>(), colls = new LinkedHashSet<>();
        boolean used, unsaid;

        boolean takes(ReadEra.Rec r) {
            if (used && !r.used() || !r.may(langs, unsaid)) return false;
            if (colls.isEmpty()) return true;
            for (String c : r.colls) if (colls.contains(c)) return true;
            return false;
        }

        List<ReadEra.Rec> of(ReadEra.Data d) { List<ReadEra.Rec> out = new ArrayList<>(); for (ReadEra.Rec r : d.books) if (takes(r)) out.add(r); return out; }

        Map<String, Object> args() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("langs", new ArrayList<Object>(langs)); m.put("colls", new ArrayList<Object>(colls)); m.put("used", used); m.put("unsaid", unsaid);
            return m;
        }

        static Want of(Map<String, Object> m) {
            Want w = new Want();
            for (Object o : Json.arr(m.get("langs"))) w.langs.add(String.valueOf(o));
            for (Object o : Json.arr(m.get("colls"))) w.colls.add(String.valueOf(o));
            w.used = Json.bool(m.get("used"), false); w.unsaid = Json.bool(m.get("unsaid"), false);
            return w;
        }
    }

    private static Dialog shown;

    private static void page(MainActivity a) {
        App.get().bg(() -> {
            try {
                ReadEra.Data d = ReadEra.read(backup());
                App.get().post(() -> { if (!a.isFinishing()) page(a, d); });
            } catch (IOException | RuntimeException e) { App.get().post(() -> { if (!a.isFinishing()) Ui.alert(a, "Could not read the backup", MainActivity.explain(e)); }); }
        });
    }

    static void page(MainActivity a, ReadEra.Data d) {
        if (shown != null) Ui.dismiss(shown);
        Want w;
        try { w = Want.of(Json.obj(Json.parse(sp().getString("re_want", "{}")))); } catch (RuntimeException e) { w = new Want(); }
        if (w.langs.isEmpty()) w.langs.add(App.get().lang());
        w.colls.retainAll(d.colls.keySet());
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), Ui.dp(a, 24));
        shown = Ui.sheet(a, "Books from ReadEra", Ui.scroll(a, l), true);
        fill(a, l, d, w, null);
    }

    private static String n(int n, String one) { return String.format(Locale.ENGLISH, "%,d", n) + " " + one + (n == 1 ? "" : "s"); }

    private static String name(String lang) { String s = Lang.name(lang); return s == null || s.isEmpty() ? lang : s; }

    private static void fill(MainActivity a, LinearLayout l, ReadEra.Data d, Want w, ReadEra.Files<Folders.Item> files) {
        l.removeAllViews();
        Runnable again = () -> { sp().edit().putString("re_want", Json.write(w.args())).apply(); fill(a, l, d, w, files); };
        TextView top = Ui.text(a, "Backup of " + new java.text.SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(new java.util.Date(d.made)) + ": " + n(d.books.size(), "book") + ", " + n(d.quotes, "quote") + ", " + n(d.marks, "bookmark") + ", " + n(d.colls.size(), "collection") + ".", 14, Ui.DIM);
        Ui.add(l, top, 6);
        l.addView(Ui.flat(a, "Take a newer backup", v -> a.pickReadEra()));

        String last = sp().getString("re_result", "");
        if (!last.isEmpty()) {
            LinearLayout c = Kit.card(a, null);
            c.addView(Ui.text(a, last, 14, Ui.TEXT));
            Ui.add(l, c, 14);
        }

        Ui.add(l, Kit.sectionHead(a, "Languages", null, null), 6);
        Map<String, Integer> langs = ReadEra.langs(d.books);
        if (langs.containsKey("el") && !Lang.LEARN.contains("el")) langs.merge("grc", langs.remove("el"), Integer::sum);
        Set<String> show = new LinkedHashSet<>(Langs.mine());
        for (String x : langs.keySet()) if (Lang.LEARN.contains(x) || x.equals("en")) show.add(x);
        Flow f = new Flow(a, 8);
        for (String x : show) {
            boolean on = w.langs.contains(x);
            Integer many = langs.get(x);
            f.addView(Kit.chip(a, name(x) + (many == null ? "" : " " + many), on, v -> { if (on) w.langs.remove(x); else w.langs.add(x); if (w.langs.isEmpty()) w.langs.add(x); again.run(); }));
        }
        Ui.add(l, f, 4);
        l.addView(Ui.hint(a, "Counted by title and by what the files say. When a book is read in, its text decides: one in another language is left out."));

        Ui.add(l, Kit.sectionHead(a, "Which books", null, null), 6);
        LinearLayout g = Ui.group(a);
        Ui.switchRow(g, "Only books you have used", "Begun, finished, marked, or with a quote or a note", w.used, (b, on) -> { w.used = on; again.run(); });
        int un = 0;
        for (ReadEra.Rec r : d.books) if (r.unsaid()) un++;
        if (un > 0) Ui.switchRow(g, "Look into books that do not say their language", n(un, "book") + ", mostly PDFs. Each is opened to see, which takes long", w.unsaid, (b, on) -> { w.unsaid = on; again.run(); });
        if (!d.colls.isEmpty()) Ui.pickRow(g, "Collections", w.colls.isEmpty() ? "all of them" : String.join(", ", w.colls), v -> collections(a, d, w, again));
        Ui.add(l, g, 14);

        Ui.add(l, Kit.sectionHead(a, "Where the books are", null, null), 6);
        List<String[]> fs = new ArrayList<>();
        for (String[] x : Folders.saved(a)) if (x[1].equals(FOLDER)) fs.add(x);
        g = Ui.group(a);
        for (String[] x : fs) Ui.pickRow(g, x[2], "tap to take it off the list", v -> { Folders.forget(a, x[0], FOLDER); fill(a, l, d, w, null); });
        Ui.pickRow(g, fs.isEmpty() ? "Choose the folder" : "Add another folder", d.folders.isEmpty() ? "with everything in it" : "ReadEra looks in: " + String.join(", ", d.folders), v -> a.pickFolder(MainActivity.REQ_REFOLDER));
        Ui.add(l, g, 4);
        List<ReadEra.Rec> take = w.of(d);
        TextView say = Ui.hint(a, "");
        l.addView(say);
        android.widget.Button go = Ui.primary(a, "Bring in " + n(take.size(), "book"), v -> begin(a, w));
        go.setEnabled(!fs.isEmpty() && !take.isEmpty());
        go.setAlpha(go.isEnabled() ? 1f : 0.5f);
        l.addView(go);
        if (take.size() > 500) l.addView(Ui.hint(a, "That is a lot: the text of each is kept in Glossa, and a very long library opens slowly. Fewer languages, one collection, or only the books you have used keep it quick."));
        Jobs.Job j = Jobs.get(JOB);
        if (j != null && j.active()) {
            go.setEnabled(false);
            go.setAlpha(0.5f);
            say.setText("It is at work: " + (j.note.isEmpty() ? "waiting" : j.note));
        } else if (fs.isEmpty()) say.setText("The backup has no books in it, so Glossa needs their folder. Nothing there is changed.");
        else if (files == null) {
            say.setText("Looking through the folder…");
            App.get().bg(() -> {
                ReadEra.Files<Folders.Item> got = files(a, null);
                App.get().post(() -> { if (!a.isFinishing() && say.getParent() != null) fill(a, l, d, w, got); });
            });
        } else {
            int have = 0;
            for (ReadEra.Rec r : take) if (files.find(r) != null) have++;
            say.setText(have == take.size() ? "All of them are in the folder." : have == 0 ? "None of them is in " + (fs.size() == 1 ? "this folder" : "these folders") + ". Is it the one ReadEra uses?" : String.format(Locale.ENGLISH, "%,d of these %,d are there.", have, take.size()));
        }
    }

    private static void collections(MainActivity a, ReadEra.Data d, Want w, Runnable then) {
        String[] names = d.colls.keySet().toArray(new String[0]), rows = new String[names.length];
        boolean[] on = new boolean[names.length];
        for (int i = 0; i < names.length; i++) { rows[i] = names[i] + "  (" + d.colls.get(names[i]) + ")"; on[i] = w.colls.contains(names[i]); }
        Ui.dialog(a).setTitle("Only from these collections").setMultiChoiceItems(rows, on, (x, i, yes) -> on[i] = yes)
                .setPositiveButton("Done", (x, i) -> { w.colls.clear(); for (int k = 0; k < names.length; k++) if (on[k]) w.colls.add(names[k]); then.run(); })
                .setNeutralButton("All of them", (x, i) -> { w.colls.clear(); then.run(); }).setNegativeButton("Cancel", null).show();
    }

    /** Every book file in the chosen folders. ALL: the addresses too, for "Look for new files". */
    private static ReadEra.Files<Folders.Item> files(android.content.Context c, List<Folders.Item> all) {
        ReadEra.Files<Folders.Item> out = new ReadEra.Files<>();
        for (String[] x : Folders.saved(c)) {
            if (!x[1].equals(FOLDER)) continue;
            for (Folders.Item it : Folders.walk(c, Uri.parse(x[0]), MANY).files) { out.add(it, it.name, it.size); if (all != null) all.add(it); }
        }
        return out;
    }

    // ---------------------------------------------------------------- the work
    private static void begin(MainActivity a, Want w) {
        try {                                                                  // what could not be read gets another chance
            Map<String, String> was = readLog();
            was.values().removeIf(v -> v.isEmpty() || v.equals("!bad"));
            StringBuilder s = new StringBuilder();
            for (Map.Entry<String, String> e : was.entrySet()) s.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
            Files.write(log().toPath(), s.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) { /* then they stay left out */ }
        sp().edit().putString("re_want", Json.write(w.args())).remove("re_result").apply();
        Jobs.add(a, job(w.args()));
        if (shown != null) Ui.dismiss(shown);
        Ui.toast(a, "Bringing in your books. It goes on while you do something else.");
    }

    private static Map<String, String> readLog() throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        if (log().isFile()) for (String s : new String(Files.readAllBytes(log().toPath()), StandardCharsets.UTF_8).split("\n")) { int t = s.indexOf('\t'); if (t > 0) m.put(s.substring(0, t), s.substring(t + 1)); }
        return m;
    }

    private static void note(Map<String, String> log, String id, String what) throws IOException {
        log.put(id, what);
        Files.write(log().toPath(), (id + "\t" + what + "\n").getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    static Jobs.Job job(Map<String, Object> args) { return new Jobs.Job(JOB, "Books from ReadEra", Jobs.MAKE, j -> run(j, Want.of(args))).keep(JOB, args); }

    private static final List<String> BEST = Arrays.asList("epub", "azw3", "mobi", "azw", "fb2", "docx", "rtf", "txt", "pdf");

    private static void run(Jobs.Job j, Want w) throws IOException {
        App app = App.get();
        j.at("Looking through the folder", 0);
        ReadEra.Data d = ReadEra.read(backup());
        List<ReadEra.Rec> take = w.of(d);
        // the ones you are in come first; of the same book in several files the best kind
        take.sort((x, y) -> x.used() != y.used() ? (x.used() ? -1 : 1) : rank(x) != rank(y) ? rank(x) - rank(y) : Long.compare(y.last, x.last));
        ReadEra.Files<Folders.Item> files = files(app, null);
        if (files.count == 0) throw new IOException("There are no files in the folder, or Android does not let Glossa open it any more. Choose it again.");
        Map<String, String> log = readLog();
        List<MainActivity.BookInfo> have = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        for (String lang : w.langs) for (MainActivity.BookInfo b : MainActivity.bookList(lang)) if (ids.add(b.id)) have.add(b);
        Map<String, String> kinds = new HashMap<>();                          // book of Glossa -> the kind of file it came from, in this import
        for (ReadEra.Rec r : d.books) { String g = log.get(r.id); if (g != null && ids.contains(g)) kinds.put(g, r.format); }
        Set<String> seen = Folders.seen(app, "book");
        int added = 0, known = 0, other = 0, scans = 0, bad = 0, missing = 0, quotes = 0;
        try {
            for (int i = 0; i < take.size(); i++) {
                if (j.cancelled) throw new IOException("stopped");
                ReadEra.Rec r = take.get(i);
                j.at((i + 1) + " of " + take.size() + " · " + r.title, i / (double) take.size());
                String was = log.getOrDefault(r.id, "");
                if (was.equals("!scan")) { scans++; continue; }
                if (was.equals("!bad")) { bad++; continue; }
                if (was.startsWith("~")) { if (ReadEra.choose(r, was.substring(1), w.langs).isEmpty()) { other++; continue; } was = ""; }
                if (!was.isEmpty() && !ids.contains(was) && !new File(app.dir("books"), was + ".json").isFile()) continue;       // you deleted it in Glossa
                if (was.isEmpty()) {
                    MainActivity.BookInfo same = null;
                    for (MainActivity.BookInfo b : have) {
                        if (r.format.equals(kinds.get(b.id))) continue;        // two files of one kind with one title are two volumes
                        String who = Json.str(Details.get(Details.bookKey(b.id)).get("creator"), "");
                        if (ReadEra.same(b.orig, who, r.title, r.author) || ReadEra.same(b.title, who, r.title, r.author) || ReadEra.same(b.orig, "", r.file, "")) { same = b; break; }
                    }
                    if (same != null) { was = same.id; note(log, r.id, was); }
                }
                if (!was.isEmpty()) {
                    try { quotes += apply(r, was, Book.read(new File(app.dir("books"), was + ".json"))); known++; } catch (IOException | RuntimeException e) { bad++; }
                    continue;
                }
                Folders.Item it = files.find(r);
                if (it == null) { missing++; continue; }
                note(log, r.id, "!bad");                                      // if this file takes the app down, it is passed over the next time
                String[] text = {""};
                try {
                    String likely = ReadEra.choose(r, "", w.langs);
                    String id = BookAdd.from(app, it.uri, it.name, likely.isEmpty() ? w.langs.iterator().next() : likely, b -> {
                        text[0] = com.batchmine.pocket.core.BookLang.of(b, w.langs);
                        String l = ReadEra.choose(r, text[0], w.langs);
                        return l.isEmpty() ? null : l;
                    });
                    if (id == null) { note(log, r.id, "~" + text[0]); other++; continue; }
                    note(log, r.id, id);
                    kinds.put(id, r.format);
                    added++;
                    seen.add(it.uri.toString());
                    Book b = Book.read(new File(app.dir("books"), id + ".json"));
                    MainActivity.BookInfo bi = new MainActivity.BookInfo();
                    bi.id = id; bi.title = bi.orig = b.title; bi.lang = b.lang;
                    have.add(bi);
                    quotes += apply(r, id, b);
                } catch (BookAdd.Scan e) { e.drop(); note(log, r.id, "!scan"); scans++; }
                catch (IOException | RuntimeException e) {
                    if (j.cancelled) { note(log, r.id, ""); throw new IOException("stopped", e); }
                    bad++;
                }
            }
            words(d, w);
        } finally { Folders.markSeen(app, "book", seen); }
        List<String> say = new ArrayList<>();
        say.add(n(added, "book") + " brought in" + (known > 0 ? ", " + known + " already here and brought up to date" : "") + (quotes > 0 ? ", with " + n(quotes, "quote") : "") + ".");
        if (missing > 0) say.add(n(missing, "book") + " not found in the folder.");
        if (scans > 0) say.add(n(scans, "PDF") + " with pictures of pages left out: open one with “Open a file” and the phone reads its text.");
        if (other > 0) say.add(n(other, "book") + " left out, in another language after all.");
        if (bad > 0) say.add(n(bad, "book") + " could not be read (locked, damaged, or a kind Glossa does not open).");
        sp().edit().putString("re_result", String.join("\n", say)).apply();
        app.post(() -> Ui.toast(app, say.get(0)));
    }

    private static int rank(ReadEra.Rec r) { int i = BEST.indexOf(r.format); return i < 0 ? 99 : i; }

    /** What ReadEra knows of the book goes to it; what Glossa has already stays. Returns how many quotes are new. */
    static int apply(ReadEra.Rec r, String id, Book b) {
        SharedPreferences sp = sp();
        SharedPreferences.Editor ed = sp.edit();
        ReadEra.Places at = new ReadEra.Places(b);
        long now = System.currentTimeMillis();
        // the place: when it was read there later, and further
        int[] p = at.of(r.ratio);
        if (p != null && r.last > sp.getLong("rt_" + id, 0) && r.ratio > 0.003) {
            float f = p[2] / (float) Math.max(1, at.count());
            if (f > sp.getFloat("rf_" + id, 0)) ed.putInt("rc_" + id, p[0]).putInt("rp_" + id, p[1]).putFloat("rf_" + id, f).putLong("rt_" + id, r.last);
        }
        if (r.done > 0 && !sp.contains("bshelf_" + id)) ed.putInt("bshelf_" + id, 1).putLong("bshelft_" + id, r.done);
        if (r.ownTitle && !r.title.equals(b.title) && !sp.contains("btitle_" + id)) ed.putString("btitle_" + id, r.title);
        // bookmarks
        List<Object> marks = list("bm_" + id);
        Set<String> there = new LinkedHashSet<>();
        for (Object o : marks) there.add(Json.str(Json.obj(o).get("id"), ""));
        boolean more = false;
        for (ReadEra.Note m : r.marks) {
            int[] k = at.of(m.ratio);
            String mid = "re" + Long.toString(m.at, 36);
            if (k == null || !there.add(mid)) continue;
            Map<String, Object> x = Bookmarks.make(b, k[0], k[1], m.at);
            x.put("id", mid);
            if (!m.text.isEmpty()) x.put("label", m.text);
            marks.add(x);
            more = true;
        }
        if (more) {
            marks.sort((x, y) -> { Map<String, Object> m = Json.obj(x), n = Json.obj(y); int c = Double.compare(Json.num(m.get("c"), 0), Json.num(n.get("c"), 0)); return c != 0 ? c : Double.compare(Json.num(m.get("p"), 0), Json.num(n.get("p"), 0)); });
            ed.putString("bm_" + id, Json.write(marks));
        }
        // quotes: highlights
        List<Object> hl = list("hl_" + id);
        Set<String> had = new LinkedHashSet<>();
        for (Object o : hl) had.add(Json.str(Json.obj(o).get("re"), ""));
        int fresh = 0;
        for (ReadEra.Note q : r.quotes) {
            String mark = Long.toString(q.at, 36);
            if (!had.add(mark)) continue;
            List<Object[]> parts = at.quote(q);
            if (parts.isEmpty()) { int[] k = at.of(q.ratio); if (k == null) continue; parts.add(new Object[]{k[0], k[1], q.text}); }     // not found word for word: it is kept at its place
            for (int i = 0; i < parts.size(); i++) {
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("c", parts.get(i)[0]); x.put("p", parts.get(i)[1]); x.put("text", parts.get(i)[2]); x.put("t", q.at); x.put("title", b.title); x.put("re", mark);
                if (i == parts.size() - 1 && !q.note.isEmpty()) x.put("note", q.note);
                hl.add(x);
            }
            fresh++;
        }
        if (fresh > 0) { ed.putString("hl_" + id, Json.write(hl)); PcNotes.wait(id); }
        ed.apply();
        // author, description, stars, your note
        String key = Details.bookKey(id);
        Map<String, Object> e = Details.get(key), up = new LinkedHashMap<>();
        if (!r.author.isEmpty() && Json.str(e.get("creator"), "").isEmpty()) up.put("creator", r.author);
        if (!r.desc.isEmpty() && Json.str(e.get("desc"), "").isEmpty()) up.put("desc", r.desc);
        if (!r.review.isEmpty() && Json.str(e.get("notes"), "").isEmpty()) up.put("notes", r.review);
        if (r.stars > 0 && Json.num(e.get("rating"), 0) == 0) up.put("rating", r.stars);
        Set<String> put = new LinkedHashSet<>(sp.getStringSet("re_shelves_" + id, new LinkedHashSet<>())), all = new LinkedHashSet<>(put);
        List<String> on = new ArrayList<>();
        for (String x : ReadEra.shelves(r)) if (all.add(x)) on.add(x);          // (a shelf you took it off again does not come back)
        if (!on.isEmpty()) { OwnShelves.put(b.lang.isEmpty() ? App.get().lang() : b.lang, id, on); sp.edit().putStringSet("re_shelves_" + id, all).apply(); }
        boolean series = !r.series.isEmpty() && !e.containsKey("series");
        if (series) e.put("series", r.series);
        if (!up.isEmpty() || series) { Meta.update(e, up, now); Details.put(key, e); }
        return fresh;
    }

    private static List<Object> list(String key) {
        try { return new ArrayList<>(Json.arr(Json.parse(sp().getString(key, "[]")))); } catch (RuntimeException e) { return new ArrayList<>(); }
    }

    /** The words of ReadEra's dictionary list, in the chosen languages, are saved for later. */
    private static void words(ReadEra.Data d, Want w) {
        for (ReadEra.Word x : d.words) {
            if (!w.langs.contains(x.lang)) continue;
            com.batchmine.pocket.core.WordStore ws = App.get().store(x.lang);
            boolean there = !ws.hasNoCard(x.word) || ws.isKnown(x.word.toLowerCase(Locale.ROOT));
            for (Map<String, Object> s : ws.saved()) there |= x.word.equalsIgnoreCase(Json.str(s.get("word"), ""));
            if (there) continue;
            Map<String, Object> it = new LinkedHashMap<>();
            it.put("word", x.word); it.put("surface", x.word); it.put("sentence", x.sentence); it.put("source", x.from); it.put("t", x.at);
            ws.saveWord(it);
        }
    }
}
