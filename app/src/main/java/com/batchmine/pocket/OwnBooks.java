package com.batchmine.pocket;

import android.content.Context;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The books you added on the phone go to the PC's Reader (28 Dec 2026), after a sync and while charging, on Wi-Fi, one after the other: the PC gets each
 * ready before the next. A book the PC has already is not sent; the two are tied together. From then on the book has a key on the PC, and its place,
 * highlights, bookmarks and shelf go both ways as for a book copied from there. Its file here keeps its name and its text.
 */
final class OwnBooks {
    private OwnBooks() { }

    private static final String TIED = "own_books", REFUSED = "own_no", JOB = "ownbooks";
    /** At most so many in one go. */
    static final int MOST = 20;
    private static final long AGAIN = 7 * 86400000L;                                 // one the PC could not get ready is tried again after a week
    static long pause = 2000;

    static boolean on() { return App.get().prefs().getBoolean("own_up", true); }

    private static Map<String, Object> map(String pref) {
        try { return Json.obj(Json.parse(App.get().prefs().getString(pref, "{}"))); } catch (RuntimeException e) { return new LinkedHashMap<>(); }
    }

    private static synchronized void put(String pref, String id, Object v) {
        Map<String, Object> m = new LinkedHashMap<>(map(pref));
        if (v == null) m.remove(id); else m.put(id, v);
        App.get().prefs().edit().putString(pref, Json.write(m)).apply();
    }

    /** What the PC calls the book ID of the phone; "": the PC does not have it. */
    static String key(String id) { return id.startsWith("pc") ? id.substring(2) : Json.str(map(TIED).get(id), ""); }

    private static File file(String id) { return new File(App.get().dir("books"), id + ".json"); }

    /** The book of the phone that the PC calls KEY; null: it is not here. */
    static String here(String key) {
        if (key.isEmpty()) return null;
        if (file("pc" + key).isFile()) return "pc" + key;
        for (Map.Entry<String, Object> e : map(TIED).entrySet()) if (key.equals(e.getValue()) && file(e.getKey()).isFile()) return e.getKey();
        return null;
    }

    /** {id: key} of every book here that the PC has too. */
    static Map<String, String> both() {
        Map<String, String> out = new LinkedHashMap<>();
        Map<String, Object> tied = map(TIED);
        String[] fs = App.get().dir("books").list((d, n) -> n.endsWith(".json"));
        if (fs != null) for (String f : fs) {
            String id = f.substring(0, f.length() - 5), k = id.startsWith("pc") ? id.substring(2) : Json.str(tied.get(id), "");
            if (!k.isEmpty()) out.put(id, k);
        }
        return out;
    }

    /** The books of LANGS the PC does not have yet, the one read last first. Web pages kept here stay here. */
    static List<MainActivity.BookInfo> waiting(List<String> langs) {
        Map<String, Object> tied = map(TIED), no = map(REFUSED);
        android.content.SharedPreferences sp = App.get().prefs();
        List<MainActivity.BookInfo> out = new ArrayList<>();
        for (String l : langs) for (MainActivity.BookInfo b : MainActivity.bookList(l)) {
            if (b.id.startsWith("pc") || tied.containsKey(b.id) || !l.equals(b.lang) || System.currentTimeMillis() - Json.num(no.get(b.id), 0) < AGAIN) continue;
            out.add(b);
        }
        Map<String, Long> at = new LinkedHashMap<>();
        for (MainActivity.BookInfo b : out) at.put(b.id, sp.getLong("rt_" + b.id, 0));
        out.sort((x, y) -> { int c = Long.compare(at.get(y.id), at.get(x.id)); return c != 0 ? c : Long.compare(y.file.lastModified(), x.file.lastModified()); });
        return out;
    }

    /** Puts the sending in the queue when there is something to send. Not on the screen's thread. */
    static boolean look(Context c, PcLink pc, List<String> langs) {
        if (pc == null || !on() || PcPods.metered(c) || waiting(langs).isEmpty()) return false;
        Jobs.Job j = new Jobs.Job(JOB, "Your books to the PC", Jobs.WAIT, job -> send(job, langs));
        App.get().post(() -> { Jobs.Job was = Jobs.get(JOB); if (was == null || !was.active()) Jobs.add(c, j); });
        return true;
    }

    private static void send(Jobs.Job job, List<String> langs) throws IOException {
        int n = 0;
        List<MainActivity.BookInfo> todo = waiting(langs);
        for (MainActivity.BookInfo b : todo.subList(0, Math.min(MOST, todo.size()))) {
            if (job.cancelled) throw new IOException("stopped");
            job.at("“" + b.title + "”" + (todo.size() > 1 ? ", " + (todo.size() - n) + " to go" : ""), n / (double) Math.min(MOST, todo.size()));
            n++;
            PcLink pc = App.get().pc();
            if (pc == null || !on()) return;
            try { one(job, pc, b); }
            catch (PcLink.Missing e) { return; }                                     // an older Glossa on the PC: when it is updated
            catch (java.net.SocketException | java.net.SocketTimeoutException | java.net.UnknownHostException e) { throw e; }
            catch (IOException e) {                                                  // the PC refused this one: the others still go
                if (job.cancelled) throw e;
                App.get().report("“" + b.title + "” did not reach the PC", e);
                put(REFUSED, b.id, (double) System.currentTimeMillis());
            }
        }
    }

    private static void one(Jobs.Job job, PcLink pc, MainActivity.BookInfo b) throws IOException {
        Book bk;
        try { bk = Book.read(b.file); } catch (IOException | RuntimeException e) { put(REFUSED, b.id, (double) System.currentTimeMillis()); return; }
        if (bk.source.startsWith("http") || bk.manga) { put(REFUSED, b.id, 9e15); return; }        // (a web page)
        String key = Json.str(pc.post("/api/pocket/ownbook/find", question(bk, b), 120000).get("key"), "");
        if (key.isEmpty()) {
            Map<String, Object> m = bk.toJson();
            m.keySet().retainAll(java.util.Arrays.asList("id", "lang", "chapters"));
            m.put("title", b.title);
            m.put("author", Json.str(Details.get(Details.bookKey(b.id)).get("creator"), ""));
            File pic = new File(App.get().dir("books"), b.id + ".jpg");
            if (pic.length() > 200 && pic.length() < 4_000_000) m.put("cover", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(pic.toPath())));
            Map<String, Object> r = pc.post("/api/pocket/ownbook", m, 120000);
            key = Json.str(r.get("key"), "");
            boolean ready = Json.bool(r.get("ready"), false);
            for (long end = System.currentTimeMillis() + 20 * 60000L; !ready; ) {
                if (job.cancelled || System.currentTimeMillis() > end) throw new IOException("The PC is still getting “" + b.title + "” ready.");
                try { Thread.sleep(pause); } catch (InterruptedException e) { throw new IOException("stopped"); }
                Map<String, Object> s = pc.get("/api/pocket/ownbook?key=" + PcLink.enc(key), 30000);
                ready = Json.bool(s.get("ready"), false);
                if (!Json.str(s.get("failed"), "").isEmpty()) {
                    App.get().report("The PC could not take “" + b.title + "”: " + Json.str(s.get("failed"), ""), null);
                    put(REFUSED, b.id, (double) System.currentTimeMillis());
                    return;
                }
            }
        }
        if (!key.matches("[0-9a-f]{12}")) throw new IOException("The PC did not take “" + b.title + "”.");
        put(TIED, b.id, key);
        PcNotes.wait(b.id);
        PcNotes.sync(pc, bk);
        App.get().post(() -> PcBooks.refresh(b.lang, true, () -> { }));
    }

    /** What the PC needs to know the book again: the title, how long it is, and pieces from all through the text. */
    static Map<String, Object> question(Book bk, MainActivity.BookInfo b) {
        long letters = 0;
        List<String> long_ = new ArrayList<>();
        for (Book.Chapter c : bk.chapters) for (String p : c.paras) {
            for (int i = 0, ch; i < p.length(); i += Character.charCount(ch)) { ch = p.codePointAt(i); if (Character.isLetterOrDigit(ch)) letters++; }
            if (p.length() >= 40) long_.add(p);
        }
        List<Object> sample = new ArrayList<>();
        for (int i = 0; i < 24 && i < long_.size(); i++) {
            String p = long_.get((int) ((i + 0.5) * long_.size() / Math.min(24, long_.size())));
            sample.add(p.substring(0, p.offsetByCodePoints(0, Math.min(60, p.codePointCount(0, p.length())))));
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("lang", b.lang); m.put("title", b.orig == null || b.orig.isEmpty() ? b.title : b.orig); m.put("chars", (double) letters); m.put("sample", sample);
        return m;
    }
}
