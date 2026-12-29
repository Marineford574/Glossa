package com.batchmine.pocket;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Shows;
import com.batchmine.pocket.core.WordStore;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/** The sync with the PC, without a screen: MainActivity starts it, and so does Night while the phone charges (24 Dec 2026; it was in MainActivity). */
final class Sync {
    private Sync() { }

    private static final AtomicBoolean BUSY = new AtomicBoolean();
    /** The last sync's trouble ("" = none). */
    static volatile String error = "";
    /** The PC's colours changed: the open screen is built again (null: no screen is open). */
    static volatile Runnable look;

    static boolean busy() { return BUSY.get(); }

    /** One sync at a time; whoever gets true calls end(). */
    static boolean begin() { return BUSY.compareAndSet(false, true); }

    static void end() { BUSY.set(false); }

    /** The open language. -> what came and went */
    static String open(PcLink pc, String lang) throws IOException {
        App app = App.get();
        try {
            String msg = pc.sync(app.store(lang), positions(lang));
            app.prefs().edit().putLong("synced_at", System.currentTimeMillis()).apply();
            error = "";
            PcDicts.forms(app, pc, lang);
            TextFix.sync(pc);
            AiLink.sync(pc);
            PcNotes.flush(pc);
            return msg;
        } catch (IOException e) { error = MainActivity.explain(e); throw e; }
    }

    /** The other languages you use here: at once when something waits to be sent (or you asked for the sync), else every few hours. The open
     *  language is synced by then, so nothing of it is held up. -> what to say about it. */
    static String others(PcLink pc, String open, boolean all) {
        List<String> done = new ArrayList<>(), not = new ArrayList<>();
        App app = App.get();
        for (String l : app.usedLangs()) {
            if (l.equals(open)) continue;
            WordStore ws = app.store(l);
            if (!all && ws.unsentCount() == 0 && System.currentTimeMillis() - ws.pulledAt() < 6L * 3600 * 1000) continue;
            try { pc.sync(ws, positions(l)); PcDicts.forms(app, pc, l); done.add(Lang.name(l)); }
            catch (java.net.SocketException | java.net.SocketTimeoutException e) { not.add(Lang.name(l) + " (the PC is gone)"); break; }
            catch (IOException e) { not.add(Lang.name(l) + ": " + MainActivity.explain(e)); }
            catch (RuntimeException e) { app.report("The sync of " + l + " stopped", e); }
        }
        return (done.isEmpty() ? "" : "Also synced: " + String.join(", ", done)) + (not.isEmpty() ? "" : (done.isEmpty() ? "" : ". ") + "Not synced: " + String.join(", ", not));
    }

    /** Whether the video F takes part in the sync of LANG (one without a language does in the open one). */
    private static boolean synced(File f, String lang) {
        App app = App.get();
        String l = app.prefs().getString("vlang_" + f.getName(), "");
        return l.isEmpty() ? lang.equals(app.lang()) : l.equals(lang);
    }

    /** Where you stopped in videos and books, to and from the PC (the later change wins). */
    static PcLink.Positions positions(String lang) {
        App app = App.get();
        return new PcLink.Positions() {
            private long at;                                                 // when the changes were collected
            private final File[] vs = Vids.all();
            private final java.util.Set<File> twice = new java.util.HashSet<>();     // the PC cannot tell these by their name

            /** The names the PC may have used for F in its answer: its id first; its name only when no other video here has it. */
            private Object of(Map<String, Object> m, File f) {
                String id = Vids.idOf(f);
                Object v = id.isEmpty() ? null : m.get("id:" + id);
                return v != null ? v : twice.contains(f) ? null : m.get(Player.videoName(f).toLowerCase(Locale.ROOT));
            }

            /** What F is called when something about it is sent; null: the PC could take it for another one. */
            private String key(File f) {
                String k = Vids.forPc(f);
                return k.startsWith("id:") ? k : twice.contains(f) ? null : k.toLowerCase(Locale.ROOT);
            }

            { for (File f : vs) if (Vids.twice(f, vs)) twice.add(f); }

            @Override public void collect(Map<String, Object> out) {
                at = System.currentTimeMillis();
                android.content.SharedPreferences sp = app.prefs();
                Map<String, Object> vp = new java.util.LinkedHashMap<>(), bp = new java.util.LinkedHashMap<>();
                for (File f : vs) {
                    long t = sp.getLong("vpost_" + f.getName(), 0);
                    String k = key(f);
                    if (t > 0 && k != null && synced(f, lang)) vp.put(k, new ArrayList<Object>(Arrays.asList((double) sp.getFloat("vpos_" + f.getName(), 0), (double) t)));
                }
                Map<String, String> bs = OwnBooks.both();                    // the books both have, by what they are called here and there
                for (Map.Entry<String, String> b : bs.entrySet()) {
                    String id = b.getKey();
                    long t = sp.getLong("rt_" + id, 0);
                    if (t > 0) bp.put(b.getValue(), new ArrayList<Object>(Arrays.asList((double) sp.getFloat("rf_" + id, 0), (double) t)));
                }
                Map<String, Object> ex = new java.util.LinkedHashMap<>(), mk = new java.util.LinkedHashMap<>(), bt = new java.util.LinkedHashMap<>();
                List<Object> done = new ArrayList<>(), yt = new ArrayList<>();
                for (File f : vs) {
                    String nm = key(f);
                    if (nm == null || !synced(f, lang)) continue;
                    if (sp.getBoolean("vdone_" + f.getName(), false)) {
                        done.add(nm);
                        if (f.getName().matches(".*\\[[\\w-]{11}\\]\\.\\w+") && !nm.startsWith("id:")) yt.add(f.getName());       // from YouTube, by the phone itself: for your channel's history (25 Dec 2026)
                    }
                    List<Object> rows = new ArrayList<>();
                    for (Marks.Line ln : Marks.list(f.getName())) rows.add(new ArrayList<Object>(Arrays.asList(ln.start, ln.kind, ln.text)));
                    if (!rows.isEmpty()) mk.put(nm, rows);
                }
                for (Map.Entry<String, String> b : bs.entrySet()) {
                    String own = sp.getString("btitle_" + b.getKey(), "");
                    if (!own.isEmpty()) bt.put(b.getValue(), own);
                }
                Map<String, Object> shv = new java.util.LinkedHashMap<>();
                for (Map.Entry<String, String> b : bs.entrySet()) {
                    String id = b.getKey();
                    long st = sp.getLong("bshelft_" + id, 0);
                    if (st > 0) shv.put(b.getValue(), new ArrayList<Object>(Arrays.asList(MainActivity.shelfName(sp.getInt("bshelf_" + id, 0)), (double) st)));
                }
                ex.put("shelves", shv);
                ex.put("phone_only", phoneOnly(lang));
                ex.put("meta", Details.toPush());
                ex.put("video_done", done);
                ex.put("yt_done", yt);
                ex.put("marks", mk);
                ex.put("book_titles", bt);
                Extras.push(lang, ex);                                       // what later features send (levels, switches, tray cards …)
                out.put("extra", ex);
                out.put("stopwatch", Stopwatch.forSync(14));
                out.put("video_pos", vp);
                out.put("book_pos", bp);
            }

            @Override public void apply(Map<String, Object> pulled) {
                boolean open = lang.equals(app.lang());                      // (switched meanwhile: what belongs to the screen is left alone)
                app.prefs().edit().putBoolean("pc_ids", Json.bool(Json.obj(pulled.get("extra")).get("ids"), false)).apply();
                if (open && Ui.setPcLook(app, Json.obj(pulled.get("look")))) app.post(() -> { if (look != null) look.run(); });
                if (open) Icons.followPc(app, Json.str(Json.obj(pulled.get("look")).get("icon"), ""));      // the PC's theme changed: the screens are built again
                android.content.SharedPreferences sp = app.prefs();
                android.content.SharedPreferences.Editor ed = sp.edit();
                Map<String, Object> pos = Json.obj(pulled.get("video_pos"));
                for (File f : vs) {
                    List<Object> v = Json.arr(of(pos, f));
                    if (v.size() < 2) continue;
                    long t = (long) Json.num(v.get(1), 0);
                    if (t > sp.getLong("vpost_" + f.getName(), 0)) ed.putFloat("vpos_" + f.getName(), (float) Json.num(v.get(0), 0)).putLong("vpost_" + f.getName(), t);
                }
                for (Map.Entry<String, Object> e : Json.obj(pulled.get("book_pos")).entrySet()) {
                    List<Object> v = Json.arr(e.getValue());
                    String id = OwnBooks.here(e.getKey());
                    long t = v.size() < 2 ? 0 : (long) Json.num(v.get(1), 0);
                    if (id == null || t <= sp.getLong("rt_" + id, 0)) continue;
                    File bf = new File(app.dir("books"), id + ".json");
                    try {
                        Book bk = Book.read(bf);
                        int target = (int) Math.round(Math.max(0, Math.min(1, Json.num(v.get(0), 0))) * bk.paraCount()), c = 0;
                        while (c < bk.chapters.size() - 1 && target >= bk.chapters.get(c).paras.size()) { target -= bk.chapters.get(c).paras.size(); c++; }
                        ed.putInt("rc_" + id, c).putInt("rp_" + id, Math.max(0, Math.min(target, Math.max(0, bk.chapters.get(c).paras.size() - 1))))
                                .putFloat("rf_" + id, (float) Json.num(v.get(0), 0)).putLong("rt_" + id, t);
                    } catch (IOException | RuntimeException ignored) { }
                }
                Map<String, Object> ex = Json.obj(pulled.get("extra"));
                Extras.pulled(lang, ex);
                if (!Json.obj(ex.get("card_profile")).isEmpty()) app.prefs().edit().putString("card_profile_" + lang, Json.write(Json.obj(ex.get("card_profile")))).apply();   // the PC's note type and field map
                Details.take(Json.arr(ex.get("meta")), System.currentTimeMillis());
                Details.pushed(at);
                Map<String, Object> hm = Json.obj(ex.get("home"));
                if (!hm.isEmpty()) {                                      // (the figures of Home, for each language)
                    Map<String, Object> gl = Json.obj(hm.get("goal"));
                    StringBuilder tw = new StringBuilder();
                    for (Object o : Json.arr(hm.get("trouble"))) { List<Object> r = Json.arr(o); if (r.size() >= 3) tw.append(r.get(0)).append('\t').append((int) Json.num(r.get(1), 0)).append('\n'); }
                    ed.putInt("pc_goal_cards_" + lang, (int) Json.num(gl.get("cards"), 10)).putInt("pc_goal_min_" + lang, (int) Json.num(gl.get("minutes"), 30))
                      .putInt("pc_cards_today_" + lang, (int) Json.num(hm.get("cards_today"), 0)).putInt("pc_min_today_" + lang, (int) Json.num(hm.get("minutes_today"), 0))
                      .putInt("pc_streak_" + lang, (int) Json.num(hm.get("streak"), 0)).putString("pc_trouble_" + lang, tw.toString())
                      .putString("pc_home_day_" + lang, Stopwatch.day(System.currentTimeMillis()));
                }
                for (Map.Entry<String, Object> e : Json.obj(ex.get("shelves")).entrySet()) {
                    List<Object> v = Json.arr(e.getValue());
                    String id = OwnBooks.here(e.getKey());
                    long t = v.size() < 2 ? 0 : (long) Json.num(v.get(1), 0);
                    if (id != null && t > sp.getLong("bshelft_" + id, 0))
                        ed.putInt("bshelf_" + id, MainActivity.shelfNo(String.valueOf(v.get(0)))).putLong("bshelft_" + id, t);
                }
                takePcPlaylists(lang, Json.arr(ex.get("playlists")));
                {
                    java.util.Set<String> pcDone = new java.util.HashSet<>();
                    for (Object o : Json.arr(ex.get("video_done"))) pcDone.add(String.valueOf(o).toLowerCase(Locale.ROOT));
                    Map<String, Object> pcLang = Json.obj(ex.get("video_lang")), pcMarks = Json.obj(ex.get("marks"));
                    Map<String, Object> dn = new java.util.HashMap<>();
                    for (String n : pcDone) dn.put(n, true);
                    for (File f : vs) {
                        if (of(dn, f) != null && !sp.getBoolean("vdone_" + f.getName(), false)) ed.putBoolean("vdone_" + f.getName(), true).putLong("vpost_" + f.getName(), Math.max(1, sp.getLong("vpost_" + f.getName(), 1)));
                        String lg = Json.str(of(pcLang, f), "");
                        if (!lg.isEmpty() && sp.getString("vlang_" + f.getName(), "").isEmpty()) ed.putString("vlang_" + f.getName(), lg);
                        for (Object r : Json.arr(of(pcMarks, f))) {
                            List<Object> row = Json.arr(r);
                            if (row.size() < 3) continue;
                            double st = Json.num(row.get(0), 0);
                            if (Marks.hasLine(f.getName(), st)) continue;
                            Marks.put(f.getName(), st, "m".equals(String.valueOf(row.get(1))), String.valueOf(row.get(2)));
                        }
                    }
                }
                for (Map.Entry<String, Object> e : Json.obj(ex.get("book_titles")).entrySet()) {
                    String id = OwnBooks.here(e.getKey());
                    if (id != null && sp.getString("btitle_" + id, "").isEmpty()) ed.putString("btitle_" + id, String.valueOf(e.getValue()));
                }
                ed.apply();
            }
        };
    }

    /** What is on the phone only, for the PC's list: series names, the books that did not come from the PC, the words waiting in the card tray. */
    private static Map<String, Object> phoneOnly(String lang) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        java.util.Set<String> series = new java.util.TreeSet<>();
        File[] vs = MainActivity.videosIn(App.get().lang());
        if (vs != null) for (File f : vs) if (synced(f, lang)) { Shows.Ep e = Player.epOf(f); if (!e.show.isEmpty()) series.add(e.show); }
        List<Object> books = new ArrayList<>(), tray = new ArrayList<>();
        for (MainActivity.BookInfo b : MainActivity.bookList(lang)) if (OwnBooks.key(b.id).isEmpty()) books.add(b.title);
        for (Cards.Request r : Tray.all()) if (r.lang.isEmpty() || r.lang.equals(lang)) tray.add(r.word);
        m.put("series", new ArrayList<Object>(series));
        m.put("books", books);
        m.put("tray", tray);
        return m;
    }

    /** The PC's playlists become playlists here ("pc…" ids, renewed at each sync) with the videos that are on the phone; your own are not touched. */
    private static void takePcPlaylists(String lang, List<Object> pcLists) {
        File[] fs = MainActivity.videosIn(App.get().lang());
        List<Lists.PL> keep = new ArrayList<>();
        for (Lists.PL p : Lists.all()) if (!p.id.startsWith("pc") || p.id.matches("pc[a-z]{2,8}_.+") && !p.id.startsWith("pc" + lang + "_")) keep.add(p);      // (those of the other languages stay)
        if (fs != null) for (Object o : pcLists) {
            Map<String, Object> m = Json.obj(o);
            Lists.PL p = new Lists.PL();
            p.id = Json.str(m.get("id"), "").isEmpty() ? "" : "pc" + lang + "_" + Json.str(m.get("id"), "");
            p.name = Json.str(m.get("name"), "Playlist") + " (PC)";
            List<Object> names = Json.arr(m.get("videos")), ids = Json.arr(m.get("ids"));
            for (int k = 0; k < names.size(); k++) {
                String want = String.valueOf(names.get(k)), id = k < ids.size() ? String.valueOf(ids.get(k)) : "";
                File f = Vids.find(fs, want, id);
                if (f != null && !p.items.contains(f.getName())) p.items.add(f.getName());
            }
            if (p.id.length() > 2 && !p.items.isEmpty()) keep.add(p);
        }
        Lists.save(keep);
    }
}
