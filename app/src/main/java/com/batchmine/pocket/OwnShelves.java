package com.batchmine.pocket;

import android.content.SharedPreferences;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Shelves;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shelves of your own (27 Dec 2026). A book of the phone keeps its shelves here ("shelves_" + language in the preferences: names, of). The books of the
 * PC stand on the PC's shelves: a change to one waits in "ops" until the PC answers. A shelf with the same name on both is one shelf.
 */
final class OwnShelves {
    private OwnShelves() { }

    private static SharedPreferences sp() { return App.get().prefs(); }
    private static String key(String lang) { return "shelves_" + lang; }

    private static Map<String, Object> raw(String lang) { try { return new LinkedHashMap<>(Json.obj(Json.parse(sp().getString(key(lang), "{}")))); } catch (RuntimeException e) { return new LinkedHashMap<>(); } }

    private static void keep(String lang, Shelves own, List<Object> ops) {
        Map<String, Object> m = own.toJson();
        m.put("ops", ops);
        sp().edit().putString(key(lang), Json.write(m)).apply();
    }

    private static Shelves pcs(String lang, List<Object> ops) {
        Shelves s = Shelves.fromPc(PcBooks.raw(lang), lang);
        for (Object o : ops) s.apply(Json.obj(o));
        return s;
    }

    /** The shelves of LANG with the books of both, the PC's first. */
    static synchronized Shelves view(String lang) {
        Map<String, Object> m = raw(lang);
        Shelves s = App.get().pc() == null ? new Shelves() : pcs(lang, Json.arr(m.get("ops")));
        s.merge(Shelves.fromJson(m));
        return s;
    }

    /** One change (see Shelves.change), here at once and on the PC when it answers. */
    static void change(String lang, Map<String, Object> c) { changes(lang, Collections.singletonList(c)); }

    static void changes(String lang, List<Map<String, Object>> cs) {
        boolean send = false;
        synchronized (OwnShelves.class) {
            Map<String, Object> m = raw(lang);
            Shelves own = Shelves.fromJson(m);
            List<Object> ops = new ArrayList<>(Json.arr(m.get("ops")));
            boolean pc = App.get().pc() != null;
            for (Map<String, Object> c : cs) {
                String book = Json.str(c.get("book"), "");
                if (!book.isEmpty() && book.startsWith("pc") && pc) { ops.add(c); send = true; continue; }
                boolean there = pc && book.isEmpty() && !c.get("op").equals("new") && pcs(lang, ops).find(Json.str(c.get("name"), "")) != null;
                own.apply(c);
                if (there) { ops.add(c); send = true; }
            }
            keep(lang, own, ops);
        }
        if (send) App.get().bg(() -> flush(lang));
    }

    private static final Object SENDING = new Object();

    /** The PC gets what waits for it. Not on the screen's thread. */
    static void flush(String lang) {
        PcLink pc = App.get().pc();
        if (pc == null) return;
        synchronized (SENDING) {
            while (true) {
                Map<String, Object> op;
                synchronized (OwnShelves.class) { List<Object> ops = Json.arr(raw(lang).get("ops")); if (ops.isEmpty()) return; op = Json.obj(ops.get(0)); }
                Map<String, Object> now = null;
                int tries = (int) Json.num(op.get("tries"), 0) + 1;
                try { now = send(pc, lang, op); }
                catch (IOException e) { if (e.getClass() != IOException.class && !(e instanceof PcLink.Missing) || String.valueOf(e.getMessage()).contains("did not accept the link")) return; }      // it does not answer, or not to this link: the next time
                Map<String, Object> got = now;
                synchronized (OwnShelves.class) {
                    if (got != null) PcBooks.shelves(lang, got);
                    Map<String, Object> m = raw(lang);
                    List<Object> ops = new ArrayList<>(Json.arr(m.get("ops")));
                    if (ops.isEmpty()) return;
                    if (got != null || tries >= 3) ops.remove(0);               // (one the PC refuses again and again is given up)
                    else { op.put("tries", tries); ops.set(0, op); }
                    keep(lang, Shelves.fromJson(m), ops);
                }
                if (got == null && tries < 3) return;
            }
        }
    }

    private static String id(Map<String, Object> shelves, String lang, String name) {
        for (Object o : Json.arr(shelves.get("shelves"))) {
            Map<String, Object> m = Json.obj(o);
            String l = Json.str(m.get("lang"), "");
            if ((l.isEmpty() || l.equals(lang)) && name.equalsIgnoreCase(Json.str(m.get("name"), ""))) return Json.str(m.get("id"), "");
        }
        return "";
    }

    private static Map<String, Object> body(Object... kv) { Map<String, Object> m = new LinkedHashMap<>(); for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]); return m; }

    /** Sends one change; the PC's shelves as they are then. */
    private static Map<String, Object> send(PcLink pc, String lang, Map<String, Object> c) throws IOException {
        String op = Json.str(c.get("op"), ""), name = Json.str(c.get("name"), ""), book = Json.str(c.get("book"), "");
        List<Object> keys = new ArrayList<>(Collections.singletonList(book.replaceFirst("^pc", "")));
        if (op.equals("on")) {
            Map<String, Object> made = pc.post("/api/reader/shelves", body("op", "new", "name", name, "lang", lang), 15000);      // (one of this name is there: that one)
            return pc.post("/api/reader/onshelf", body("keys", keys, "add", Json.str(made.get("id"), "")), 15000);
        }
        Map<String, Object> now = pc.get("/api/reader/list?lang=" + PcLink.enc(lang), 60000);
        String id = id(now, lang, name);
        if (id.isEmpty()) return now;                                         // it is gone there
        if (op.equals("off")) return pc.post("/api/reader/onshelf", body("keys", keys, "remove", id), 15000);
        if (op.equals("delete")) return pc.post("/api/reader/shelves", body("op", "delete", "id", id), 15000);
        return pc.post("/api/reader/shelves", body("op", "rename", "id", id, "name", Json.str(c.get("to"), name)), 15000);
    }

    /** Book ID gets the shelves NAMES too. */
    static void put(String lang, String id, Collection<String> names) {
        List<Map<String, Object>> cs = new ArrayList<>();
        for (String n : names) cs.add(Shelves.change("on", n, null, id));
        if (!cs.isEmpty()) changes(lang, cs);
    }

    // ---------------------------------------------------------------- panels
    /** The shelves one book stands on: switches, and a new one. */
    static void of(MainActivity a, String id, String lang) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), Ui.dp(a, 20));
        Ui.sheet(a, "On your shelves", Ui.scroll(a, l), false);
        fillOf(a, l, id, lang);
    }

    private static void fillOf(MainActivity a, LinearLayout l, String id, String lang) {
        l.removeAllViews();
        Shelves s = view(lang);
        List<String> on = s.of.getOrDefault(id, new ArrayList<>());
        if (s.names.isEmpty()) l.addView(Ui.hint(a, "No shelves yet. Give the first one a name, for example “Crime” or “For the summer”. A book can stand on several."));
        else {
            LinearLayout g = Ui.group(a);
            for (String n : s.names) Ui.switchRow(g, n, null, on.contains(n), (b, yes) -> { change(lang, Shelves.change(yes ? "on" : "off", n, null, id)); a.changedLater(); });
            Ui.add(l, g, 14);
        }
        fresh(a, l, n -> { change(lang, Shelves.change("on", n, null, id)); a.changedLater(); fillOf(a, l, id, lang); });
    }

    private static void fresh(MainActivity a, LinearLayout l, java.util.function.Consumer<String> then) {
        EditText in = Ui.input(a, "", "Name of a new shelf");
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        Ui.add(l, in, 8);
        l.addView(Ui.button(a, "Make the shelf", v -> { String n = Shelves.clean(in.getText().toString()); if (!n.isEmpty()) then.accept(n); }));
    }

    /** All shelves of the language: their books, another name, take one away. */
    static void manage(MainActivity a) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), Ui.dp(a, 20));
        Ui.sheet(a, "Your shelves", Ui.scroll(a, l), false);
        fillManage(a, l);
    }

    private static void fillManage(MainActivity a, LinearLayout l) {
        l.removeAllViews();
        String lang = App.get().lang();
        Shelves s = view(lang);
        List<ReadLib.B> books = ReadLib.books(a, lang);
        Runnable again = () -> { a.changed(); fillManage(a, l); };
        if (s.names.isEmpty()) l.addView(Ui.hint(a, "No shelves yet. Make one, then choose its books. A book can stand on several."));
        else {
            LinearLayout g = Ui.group(a);
            for (String n : s.names) {
                int k = 0;
                for (ReadLib.B b : books) if (b.shelves.contains(n)) k++;
                Ui.pickRow(g, n, k + (k == 1 ? " book" : " books"), v -> Ui.choose(a, n, new String[]{"Choose its books", "Another name", "Remove the shelf\nThe books stay in the library"}, -1, i -> {
                    if (i == 0) books(a, n, lang, books, again);
                    else if (i == 1) rename(a, n, lang, again);
                    else { change(lang, Shelves.change("delete", n, null, null)); again.run(); }
                }));
            }
            Ui.add(l, g, 14);
        }
        fresh(a, l, n -> { change(lang, Shelves.change("new", n, null, null)); again.run(); });
    }

    private static void rename(MainActivity a, String n, String lang, Runnable again) {
        EditText in = Ui.input(a, n, "Name");
        LinearLayout box = Ui.col(a);
        box.setPadding(Ui.dp(a, 20), Ui.dp(a, 10), Ui.dp(a, 20), 0);
        box.addView(in);
        Ui.dialog(a).setTitle("Another name").setView(box).setNegativeButton("Cancel", null).setPositiveButton("Keep", (d, w) -> {
            String to = Shelves.clean(in.getText().toString());
            if (!to.isEmpty() && !to.equals(n)) { change(lang, Shelves.change("rename", n, to, null)); again.run(); }
        }).show();
    }

    private static void books(MainActivity a, String n, String lang, List<ReadLib.B> all, Runnable again) {
        List<ReadLib.B> bs = new ArrayList<>();
        for (ReadLib.B b : all) if (b.here || b.kind.equals("book") || b.kind.equals("graded") || b.shelves.contains(n)) bs.add(b);
        com.batchmine.pocket.core.BookSort.sort(bs, "title");
        String[] names = new String[bs.size()];
        boolean[] was = new boolean[names.length], on = new boolean[names.length];
        for (int i = 0; i < names.length; i++) { ReadLib.B b = bs.get(i); names[i] = b.title + (b.author.isEmpty() ? "" : " · " + b.author); was[i] = on[i] = b.shelves.contains(n); }
        Ui.dialog(a).setTitle("Books on “" + n + "”").setMultiChoiceItems(names, on, (d, i, yes) -> on[i] = yes).setNegativeButton("Cancel", null).setPositiveButton("Done", (d, w) -> {
            List<Map<String, Object>> cs = new ArrayList<>();
            for (int i = 0; i < names.length; i++) if (was[i] != on[i]) cs.add(Shelves.change(on[i] ? "on" : "off", n, null, bs.get(i).id));
            if (!cs.isEmpty()) changes(lang, cs);
            again.run();
        }).show();
    }
}
