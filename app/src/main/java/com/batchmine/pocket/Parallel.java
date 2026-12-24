package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The published translation of a book matched with it sentence by sentence (24 Dec 2026). The PC does the matching (its Reader's own,
 * /api/reader/parallel); the phone asks for it, keeps the result (files/english) and shows it with the PC off. A book that is not from the
 * PC has none.
 */
final class Parallel {
    interface Answer { void of(Map<String, Object> r, String error); }

    final String id;
    private final File file;
    private volatile Map<Integer, Map<Integer, List<English.Bit>>> by = new HashMap<>();      // chapter -> paragraph -> its sentences
    private volatile String stamp = "";
    volatile String title = "";
    volatile int percent;
    private boolean watching;

    Parallel(String id) {
        this.id = id;
        file = new File(App.get().dir("english"), id.replaceAll("[^\\w.-]", "_") + ".par.json");
        if (file.isFile()) try { take(Json.obj(Json.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)))); }
        catch (IOException | RuntimeException e) { file.delete(); }
    }

    private boolean fromPc() { return id.startsWith("pc") && App.get().pc() != null; }

    private String key() { return id.substring(2); }

    boolean has() { return !by.isEmpty(); }

    /** The English of paragraph P of a chapter, sentence by sentence, or null. TEXT is the paragraph: a match made for another version of the book is not used. */
    List<English.Bit> of(int chapter, int p, String text) {
        Map<Integer, List<English.Bit>> c = by.get(chapter);
        List<English.Bit> b = c == null ? null : c.get(p);
        return b == null || b.get(b.size() - 1).to > text.length() ? null : b;
    }

    private void take(Map<String, Object> m) {
        Map<Integer, Map<Integer, List<English.Bit>>> all = new HashMap<>();
        List<Object> cs = Json.arr(m.get("chapters"));
        for (int c = 0; c < cs.size(); c++) {
            Map<Integer, List<English.Bit>> ps = new HashMap<>();
            for (Map.Entry<String, Object> e : Json.obj(cs.get(c)).entrySet()) {
                List<English.Bit> bits = new ArrayList<>();
                for (Object o : Json.arr(e.getValue())) {
                    List<Object> r = Json.arr(o);
                    int a = (int) Json.num(r.get(0), 0), z = (int) Json.num(r.get(1), 0);
                    if (z > a) bits.add(new English.Bit(a, z, String.valueOf(r.get(2)), Json.num(r.get(3), 0) > 0));
                }
                if (!bits.isEmpty()) ps.put(Integer.parseInt(e.getKey()), bits);
            }
            if (!ps.isEmpty()) all.put(c, ps);
        }
        by = all;
        stamp = Json.str(m.get("stamp"), "");
        title = Json.str(m.get("title"), "");
        percent = (int) Json.num(m.get("pct"), 0);
    }

    /** Copies the matched English from the PC when there is a new one for BOOK as it is on this phone. THEN: it changed. Off the screen's thread. */
    private boolean fetch(Book book) throws IOException {
        Map<String, Object> m = App.get().pc().get("/api/pocket/parallel?key=" + PcLink.enc(key()) + (stamp.isEmpty() ? "" : "&have=" + stamp), 120000);
        if (!m.containsKey("chapters")) return false;
        List<Object> n = Json.arr(m.get("chars"));
        for (int c = 0; c < n.size(); c++) {
            int have = 0;
            if (c < book.chapters.size()) for (String p : book.chapters.get(c).paras) have += p.length();
            if (have != (int) Json.num(n.get(c), 0)) throw new IOException("the book on this phone is an older copy: get it from the PC again");
        }
        take(m);
        File part = new File(file.getPath() + ".part");
        Files.write(part.toPath(), Json.write(m).getBytes(StandardCharsets.UTF_8));
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return true;
    }

    /** When a book is opened: a match made on the PC meanwhile comes along by itself. */
    void refresh(Book book, Runnable then) {
        if (!fromPc()) return;
        App.get().bg(() -> {
            try { if (fetch(book)) App.get().post(then); }
            catch (IOException | RuntimeException ignored) { /* none yet, an older PC, or it is off: what is here stays */ }
        });
    }

    private void ask(String path, Map<String, Object> body, Answer then) {
        App app = App.get();
        app.bg(() -> {
            Map<String, Object> r = null;
            String err = "";
            try { r = body == null ? app.pc().get(path, 15000) : app.pc().post(path, body, 30000); }
            catch (IOException | RuntimeException e) { err = String.valueOf(e.getMessage()); }
            Map<String, Object> got = r;
            String why = err;
            app.post(() -> then.of(got, why));
        });
    }

    /** Puts the state of the match into BOX (rows of a menu), with what can be done about it. */
    void rows(Activity a, Book book, LinearLayout box, Runnable close, Runnable changed) {
        if (!fromPc()) {
            if (id.startsWith("pc") && !has()) Ui.srow(box, "A published translation", "Link the PC first: it matches the sentences", null, null);
            return;
        }
        LinearLayout wait = Ui.srow(box, "A published translation", "Asking the PC…", null, null);
        ask("/api/reader/parallel?key=" + PcLink.enc(key()), null, (r, err) -> {
            if (Ui.gone(a)) return;
            box.removeView(wait);
            if (r == null) { Ui.srow(box, "A published translation", has() ? "The PC does not answer. What is on the phone stays." : err, null, null); return; }
            String state = Json.str(r.get("state"), "none"), name = Json.str(r.get("title"), "");
            if (state.equals("working")) {
                Ui.srow(box, "Matching the sentences on the PC", Json.str(r.get("step"), ""), null, null);
                watch(a, book, changed);
            } else if (state.equals("ready") && !has()) {
                Ui.srow(box, "Get the matched translation", name, null, v -> { close.run(); start(a, book, null, false, changed); });
            } else if (state.equals("can") || state.equals("error")) {
                Ui.srow(box, state.equals("error") ? "Try the matching again" : "Match it sentence by sentence", (state.equals("error") ? Json.str(r.get("error"), "") + "\n" : "") + name, null,
                        v -> { close.run(); start(a, book, null, false, changed); });
            }
            Ui.srow(box, state.equals("none") ? "Choose the English book" : "Another English book", "A Project Gutenberg number, or an English book in the PC's Reader", null, v -> { close.run(); choose(a, book, changed); });
            if (Json.bool(r.get("own"), false)) Ui.srow(box, "Forget the book you chose", name, null, v -> { close.run(); start(a, book, null, true, changed); });
        });
    }

    /** Starts the matching. SOURCE: the book chosen (null: the one the PC knows); FORGET: take a chosen one back. */
    private void start(Activity a, Book book, Map<String, Object> source, boolean forget, Runnable changed) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("key", key());
        if (source != null || forget) b.put("source", source);
        if (forget) { by = new HashMap<>(); stamp = ""; file.delete(); changed.run(); }
        ask("/api/reader/parallel", b, (r, err) -> {
            if (Ui.gone(a)) return;
            if (r == null) { Ui.alert(a, "The PC did not start", err); return; }
            String state = Json.str(r.get("state"), "none");
            if (state.equals("none")) { Ui.toast(a, "This book has no English chosen now"); return; }
            if (state.equals("working")) Ui.toast(a, "The PC matches the sentences. You can read on.");
            watch(a, book, changed);
        });
    }

    /** Asks how far the PC is until it is done, less and less often. */
    private void watch(Activity a, Book book, Runnable changed) {
        if (watching) return;
        watching = true;
        look(a, book, changed, 1500, 0);
    }

    private void look(Activity a, Book book, Runnable changed, long wait, int failed) {
        App app = App.get();
        if (Ui.gone(a)) { watching = false; return; }
        app.bg(() -> {
            String say = null;
            boolean done = false, lost = false;
            try {
                Map<String, Object> r = app.pc().get("/api/reader/parallel?key=" + PcLink.enc(key()), 15000);
                String state = Json.str(r.get("state"), "none");
                done = !state.equals("working");
                if (state.equals("ready")) { fetch(book); say = "The English is matched: " + percent + " % of the text"; }
                else if (state.equals("error")) say = Json.str(r.get("error"), "The matching stopped");
            } catch (IOException | RuntimeException e) {
                lost = true;
                if (done || failed >= 4) { done = true; say = String.valueOf(e.getMessage()); }
            }
            String t = say;
            boolean end = done;
            int f = lost ? failed + 1 : 0;
            app.post(() -> {
                if (!end) { app.later(() -> look(a, book, changed, Math.min(15000, wait * 3 / 2), f), wait); return; }
                watching = false;
                if (Ui.gone(a)) return;
                if (t != null) { if (t.length() > 80) Ui.alert(a, "English beside the text", t); else Ui.toast(a, t); }
                changed.run();
            });
        });
    }

    private static final Pattern NUMBER = Pattern.compile("(?:ebooks/|epub/|files/|pg|#|^\\s*)(\\d{1,6})");

    /** The Project Gutenberg numbers in what was typed or pasted (numbers, or links to the books). */
    static List<Object> gutenberg(String s) {
        List<Object> out = new ArrayList<>();
        for (String one : s.trim().split("[\\s,;]+")) {
            Matcher m = NUMBER.matcher(one);
            if (m.find() && !out.contains(m.group(1))) out.add(m.group(1));
        }
        return out;
    }

    private void choose(Activity a, Book book, Runnable changed) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 18), 0, Ui.dp(a, 18), Ui.dp(a, 20));
        Dialog[] d = new Dialog[1];
        Ui.add(l, Ui.hint(a, "It has to be a translation of this very book. The PC downloads it from Project Gutenberg, or takes an English book you already have there."), 8);
        EditText in = Ui.input(a, "", "Gutenberg number or link");
        Ui.add(l, in, 8);
        Ui.add(l, Ui.primary(a, "Use this one", v -> {
            List<Object> ids = gutenberg(in.getText().toString());
            if (ids.isEmpty()) { Ui.toast(a, "That is not a Project Gutenberg number or link"); return; }
            Ui.dismiss(d[0]);
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("type", "gutenberg");
            s.put("ids", ids);
            start(a, book, s, false, changed);
        }), 8);
        l.addView(Ui.section(a, "English books in the PC's Reader"));
        LinearLayout g = Ui.group(a);
        LinearLayout wait = Ui.srow(g, "Asking the PC…", null, null, null);
        l.addView(g, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        d[0] = Ui.sheet(a, "Choose the English book", Ui.scroll(a, l), true);
        App app = App.get();
        app.bg(() -> {
            List<Map<String, Object>> books = new ArrayList<>();
            String err = "";
            try {
                Map<String, Object> r = app.pc().get("/api/reader/list?lang=en", 20000);
                for (Object o : Json.arr(r.get("docs"))) if (!key().equals(Json.str(Json.obj(o).get("key"), ""))) books.add(Json.obj(o));
            } catch (IOException | RuntimeException e) { err = String.valueOf(e.getMessage()); }
            String why = err;
            app.post(() -> {
                if (Ui.gone(a)) return;
                g.removeView(wait);
                if (books.isEmpty()) Ui.srow(g, why.isEmpty() ? "None there yet" : "The PC does not answer", why.isEmpty() ? "Add the English book to the Reader on the PC" : why, null, null);
                for (Map<String, Object> b : books.subList(0, Math.min(80, books.size()))) {
                    String t = Json.str(b.get("title"), "");
                    Ui.srow(g, t, null, null, v -> {
                        Ui.dismiss(d[0]);
                        Map<String, Object> s = new LinkedHashMap<>();
                        s.put("type", "book");
                        s.put("key", Json.str(b.get("key"), ""));
                        s.put("title", t);
                        start(a, book, s, false, changed);
                    });
                }
            });
        });
    }
}
