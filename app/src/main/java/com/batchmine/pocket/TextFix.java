package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Fix;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A misread word put right while you read (28 Dec 2026), as on the PC: Hold a paragraph, or the word's card → More → Correct the text. The copy here
 * is changed at once; a book the PC has too is corrected there with the next sync, and what was corrected there comes here.
 */
final class TextFix {
    private TextFix() { }

    private static final String QUEUE = "fix_wait", STAMPS = "fix_stamps";
    private static final Map<String, String> SENT = new java.util.concurrent.ConcurrentHashMap<>();       // number of a correction -> its id on the PC, for Undo

    private static File file(String id) { return new File(App.get().dir("books"), id + ".json"); }

    // ---------------------------------------------------------------- the panel
    static void ask(Activity a, Book book, int c, int k, String word, Runnable changed) {
        String was = book.chapters.get(c).paras.get(k);
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 16));
        l.addView(Ui.hint(a, "Change what was read wrongly." + (OwnBooks.key(book.id).isEmpty() ? "" : " It is corrected on the PC too.")));
        EditText in = Ui.input(a, was.replace('\u2028', '\n'), "The text");
        in.setContentDescription("The text of the paragraph");
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        in.setSingleLine(false);
        in.setMaxLines(12);
        int at = word.isEmpty() ? -1 : was.indexOf(word);
        if (at >= 0) in.setSelection(at, at + word.length()); else in.setSelection(0);
        Ui.add(l, in, 10);
        Switch all = Ui.toggle(a, false, null);
        LinearLayout g = Ui.group(a);
        Ui.srow(g, "Everywhere in the book", "When you change one word: wherever it is written the same way.", all, v -> all.toggle());
        Ui.add(l, g, 10);
        Dialog[] d = {null};
        Ui.add(l, Ui.buttons(a, Ui.flat(a, "Cancel", v -> Ui.dismiss(d[0])), Ui.primary(a, "Correct", v -> {
            String is = in.getText().toString().replaceAll("[ \\t\\u00A0]+", " ").replaceAll(" *\\n+ *", "\u2028").trim();
            Fix f = Fix.between(was, is);
            if (f == null) { Ui.dismiss(d[0]); return; }
            if (is.isEmpty()) { Ui.toast(a, "Leave some text: a paragraph cannot be empty"); return; }
            if (f.old.length() > 280 || f.now.length() > 560) { Ui.toast(a, "That is a lot at once: change a few words at a time"); return; }
            if (f.old.indexOf('\u2028') >= 0 || f.now.indexOf('\u2028') >= 0) { Ui.toast(a, "The line ends must stay where they are"); return; }
            if (all.isChecked()) f = f.word();
            if (all.isChecked() && (f.old.trim().isEmpty() || f.old.trim().contains(" "))) { Ui.toast(a, "“Everywhere” needs a change of one word"); return; }
            Ui.dismiss(d[0]);
            make(a, book, c, k, was, f, all.isChecked(), changed);
        })), 14);
        d[0] = Ui.sheet(a, "Correct the text", Ui.scroll(a, l), false);
    }

    /** The changed paragraphs of a book: {chapter, paragraph, was, is}. */
    static List<Object[]> apply(Book b, int c, int k, Fix f, boolean all) {
        boolean whole = !"ja".equals(b.lang) && !"zh".equals(b.lang);
        List<Object[]> out = new ArrayList<>();
        for (int i = 0; i < b.chapters.size(); i++) for (int j = 0; j < b.chapters.get(i).paras.size(); j++) {
            if (!all && (i != c || j != k)) continue;
            String was = b.chapters.get(i).paras.get(j), is = f.in(was, all, whole);
            if (is.equals(was) || is.trim().isEmpty()) continue;
            b.chapters.get(i).paras.set(j, is);
            out.add(new Object[]{i, j, was, is});
        }
        return out;
    }

    private static void make(Activity a, Book book, int c, int k, String was, Fix f, boolean all, Runnable changed) {
        String n = Long.toString(System.nanoTime(), 36);
        List<Object[]> done;
        synchronized (PcNotes.LOCAL) {
            try {
                Book there = Book.read(file(book.id));                                    // (a correction from the PC may have come while the book was open)
                if (!there.chapters.get(c).paras.get(k).equals(was)) { Ui.toast(a, "The book has changed since you opened it: open it again"); return; }
                done = apply(there, c, k, f, all);
                there.store(file(book.id));
                if (!done.isEmpty() && Book.read(file(book.id)).chapters.get(c).paras.get(k).equals(was)) throw new IOException("no room");
            } catch (IOException | RuntimeException e) { App.get().report("A correction could not be kept", e); Ui.toast(a, "It could not be kept"); return; }
            apply(book, c, k, f, all);
            carry(book.id, done);
            if (!OwnBooks.key(book.id).isEmpty()) {
                Map<String, Object> m = new LinkedHashMap<>();
                int at = k;
                for (int i = 0; i < c; i++) at += book.chapters.get(i).paras.size();
                m.put("n", n); m.put("id", book.id); m.put("at", at); m.put("a", f.a); m.put("para", was); m.put("now", book.chapters.get(c).paras.get(k));
                m.put("old", f.old); m.put("new", f.now); m.put("all", all);
                List<Object> q = PcNotes.list(QUEUE);
                q.add(m);
                keep(q);
            }
        }
        changed.run();
        Snack.show(a, done.size() == 1 ? "Corrected" : "Corrected in " + done.size() + " paragraphs", "Undo", () -> undo(a, book, n, done, changed), null, null);
        sendSoon();
    }

    private static void undo(Activity a, Book book, String n, List<Object[]> done, Runnable changed) {
        synchronized (PcNotes.LOCAL) {
            List<Object> q = PcNotes.list(QUEUE);
            boolean waits = q.removeIf(o -> n.equals(Json.str(Json.obj(o).get("n"), "")));
            if (!waits && !OwnBooks.key(book.id).isEmpty()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("n", n); m.put("id", book.id); m.put("undo", true); m.put("fix", SENT.getOrDefault(n, ""));
                q.add(m);
            }
            keep(q);
            List<Object[]> back = new ArrayList<>();
            for (Object[] x : done) back.add(new Object[]{x[0], x[1], x[3], x[2]});
            try {
                Book there = Book.read(file(book.id));
                for (Book b : new Book[]{there, book}) for (Object[] x : back) {
                    List<String> ps = b.chapters.get((int) x[0]).paras;
                    if (ps.get((int) x[1]).equals(x[2])) ps.set((int) x[1], (String) x[3]);
                }
                there.store(file(book.id));
            } catch (IOException | RuntimeException e) { App.get().report("A correction could not be taken back", e); }
            carry(book.id, back);
        }
        changed.run();
        sendSoon();
    }

    private static void keep(List<Object> q) { App.get().prefs().edit().putString(QUEUE, Json.write(q)).apply(); }

    /** The highlights of the changed paragraphs get the corrected words. */
    private static void carry(String id, List<Object[]> done) {
        List<Object> hl = PcNotes.list("hl_" + id);
        boolean any = false;
        for (Object o : hl) for (Object[] x : done) {
            Map<String, Object> m = Json.obj(o);
            if ((int) Json.num(m.get("c"), -1) != (int) x[0] || (int) Json.num(m.get("p"), -1) != (int) x[1]) continue;
            String t = Json.str(m.get("text"), ""), is = Fix.carry(t, (String) x[2], (String) x[3]);
            if (!is.equals(t)) { m.put("text", is); any = true; }
        }
        if (any) App.get().prefs().edit().putString("hl_" + id, Json.write(hl)).apply();
    }

    // ---------------------------------------------------------------- with the PC
    private static void sendSoon() {
        PcLink pc = App.get().pc();
        if (pc != null) App.get().bg(() -> { try { send(pc); } catch (IOException | RuntimeException ignored) { /* the PC is off: with the next sync */ } });
    }

    /** The corrections made here go to the PC, in their order. */
    static synchronized void send(PcLink pc) throws IOException {
        for (Object o : PcNotes.list(QUEUE)) {
            Map<String, Object> m = Json.obj(o);
            String n = Json.str(m.get("n"), ""), key = OwnBooks.key(Json.str(m.get("id"), ""));
            try {
                if (Json.bool(m.get("undo"), false)) {
                    String fix = SENT.getOrDefault(n, Json.str(m.get("fix"), ""));
                    if (!key.isEmpty() && !fix.isEmpty()) {
                        Map<String, Object> b = new LinkedHashMap<>();
                        b.put("key", key); b.put("id", fix);
                        pc.post("/api/reader/fix/undo", b, 90000);
                    }
                } else if (!key.isEmpty()) {
                    Map<String, Object> b = new LinkedHashMap<>(m);
                    b.remove("id"); b.remove("n");
                    b.put("key", key);
                    String fix = Json.str(pc.post("/api/pocket/fix", b, 90000).get("id"), "");
                    SENT.put(n, fix);
                    boolean stays = false;
                    for (Object x : PcNotes.list(QUEUE)) stays |= n.equals(Json.str(Json.obj(x).get("n"), ""));
                    if (!stays && !fix.isEmpty()) {                                   // taken back while it was on its way
                        Map<String, Object> u = new LinkedHashMap<>();
                        u.put("key", key); u.put("id", fix);
                        pc.post("/api/reader/fix/undo", u, 90000);
                    }
                }
            } catch (PcLink.Refused e) { App.get().report("The PC did not take a correction: " + e.why, null); }          // it stays here
            synchronized (PcNotes.LOCAL) {
                List<Object> q = PcNotes.list(QUEUE);
                q.removeIf(x -> n.equals(Json.str(Json.obj(x).get("n"), "")) && Json.obj(x).containsKey("undo") == m.containsKey("undo"));
                keep(q);
            }
        }
    }

    /** With a sync: what was corrected here goes there, and the books corrected there are changed here. */
    static void sync(PcLink pc) {
        try {
            send(pc);
            Map<String, Object> stamps = Json.obj(Json.parse(App.get().prefs().getString(STAMPS, "{}"))), ask = new LinkedHashMap<>(), body = new LinkedHashMap<>();
            Map<String, String> both = OwnBooks.both();
            for (String key : both.values()) ask.put(key, Json.str(stamps.get(key), ""));
            if (ask.isEmpty()) return;
            body.put("books", ask);
            Map<String, Object> news = Json.obj(pc.post("/api/pocket/bookcheck", body, 60000).get("books"));
            for (Map.Entry<String, String> e : both.entrySet()) {
                String now = Json.str(news.get(e.getValue()), "");
                if (now.isEmpty()) continue;
                if (!(now.equals("0") && Json.str(stamps.get(e.getValue()), "").isEmpty())) {
                    if (PcPods.metered(App.get()) || !take(pc, e.getKey(), e.getValue())) continue;
                }
                stamps.put(e.getValue(), now);
                App.get().prefs().edit().putString(STAMPS, Json.write(stamps)).apply();
            }
        } catch (PcLink.Missing e) { /* an older Glossa on the PC */ }
        catch (IOException | RuntimeException e) { App.get().report("The corrections of books were not exchanged", e); }
    }

    /** The book as the PC has it now. False: another time. */
    private static boolean take(PcLink pc, String id, String key) throws IOException {
        Book now = Book.fromJson(pc.get("/api/pocket/book?key=" + key + "&verse=1", 120000));
        synchronized (PcNotes.LOCAL) {
            for (Object o : PcNotes.list(QUEUE)) if (id.equals(Json.str(Json.obj(o).get("id"), ""))) return false;       // corrected here meanwhile
            Book was = Book.read(file(id));
            if (was.manga || now.manga) return true;
            boolean same = was.chapters.size() == now.chapters.size();
            for (int c = 0; same && c < was.chapters.size(); c++) same = was.chapters.get(c).paras.size() == now.chapters.get(c).paras.size();
            if (!same) {
                if (!id.startsWith("pc") || now.chapters.isEmpty()) return true;              // your own file is cut into other paragraphs than the PC's: it stays as it is
                now.id = id;
                if (now.lang.isEmpty()) now.lang = was.lang;
                now.store(file(id));
                PcNotes.wait(id);
                return true;
            }
            List<Object[]> done = new ArrayList<>();
            for (int c = 0; c < was.chapters.size(); c++) for (int k = 0; k < was.chapters.get(c).paras.size(); k++) {
                String x = was.chapters.get(c).paras.get(k), y = now.chapters.get(c).paras.get(k);
                if (x.equals(y)) continue;
                was.chapters.get(c).paras.set(k, y);
                done.add(new Object[]{c, k, x, y});
            }
            if (done.isEmpty()) return true;
            was.store(file(id));
            carry(id, done);
            return true;
        }
    }
}
