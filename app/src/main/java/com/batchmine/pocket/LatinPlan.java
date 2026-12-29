package com.batchmine.pocket;

import android.content.SharedPreferences;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.LatinDay;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Latin plan of the PC, taken along (28 Dec 2026): the pack of /api/pocket/latinpack is kept here, with the sound of its words, the pictures of its
 * exercises and the recordings of two chapters. What you do changes the pack at once (core/LatinDay) and waits in a line until the PC has it, each with its
 * time; only then a new pack is asked for, so nothing done here is lost. The pages are LatinPage, LatinRun and LatinText.
 */
final class LatinPlan {
    private LatinPlan() { }

    static final String KEY = "latinpack";
    static final long FRESH = 6 * 3600000L;
    private static final List<Runnable> WHO = new ArrayList<>();
    private static boolean busy, more, wantNew;
    private static long tried;
    /** Why the last try did not work, "" when it did. */
    static String trouble = "";

    private static SharedPreferences sp() { return App.get().prefs(); }

    static Map<String, Object> pack() { return PcMore.raw(KEY); }
    static boolean has() { return !Json.arr(pack().get("chapters")).isEmpty(); }
    static int at() { return LatinDay.at(pack()); }
    static LatinDay.Today today() { return LatinDay.today(pack(), System.currentTimeMillis() / 1000, ZoneId.systemDefault()); }
    /** When the PC gave the plan (ms). */
    static long came() { return sp().getLong("latinpack_t", 0); }

    // ---------------------------------------------------------------- what you do
    private static List<Object> line() { return new ArrayList<>(Json.arr(Json.parse(sp().getString("la_queue", "[]")))); }
    static int waiting() { return line().size(); }

    /** WHAT with its KEYS and values (see mine_part_pocketlatin.py): done here at once, and told to the PC. */
    static void act(String what, Object... kv) {
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("id", UUID.randomUUID().toString().substring(0, 13));
        o.put("do", what);
        o.put("t", (double) (System.currentTimeMillis() / 1000));
        for (int i = 0; i + 1 < kv.length; i += 2) o.put((String) kv[i], kv[i + 1] instanceof Integer || kv[i + 1] instanceof Long ? (Object) ((Number) kv[i + 1]).doubleValue() : kv[i + 1]);
        List<Object> l = line();
        l.add(o);
        sp().edit().putString("la_queue", Json.write(l)).apply();
        LatinDay.apply(pack(), o, ZoneId.systemDefault());
        PcMore.keep(KEY, pack());
        sync(Long.MAX_VALUE, null);
    }

    // ---------------------------------------------------------------- to the PC and back
    /** Sends what waits, and gets a new plan when the one here is older than MAXAGE (ms). THEN runs on the screen's thread, also when nothing came. */
    static void sync(long maxAge, Runnable then) {
        PcLink pc = App.get().pc();
        long now = System.currentTimeMillis();
        boolean old = maxAge < Long.MAX_VALUE && (maxAge == 0 || now - came() >= maxAge && now - tried >= Math.min(maxAge, 60000));
        if (pc == null || !old && waiting() == 0) { if (then != null) then.run(); return; }
        if (then != null) WHO.add(then);
        wantNew |= old;
        if (busy) { more = true; return; }
        busy = true;
        go(pc);
    }

    private static void go(PcLink pc) {
        List<Object> send = line();
        boolean fetch = wantNew;
        more = wantNew = false;
        if (fetch) tried = System.currentTimeMillis();
        App.get().bg(() -> {
            Set<Object> gone = new HashSet<>();
            Map<String, Object> got = null;
            String why = "";
            try {
                if (!send.isEmpty()) {
                    Map<String, Object> b = new LinkedHashMap<>();
                    b.put("items", send);
                    Map<String, Object> r = pc.post("/api/pocket/latin", b, 60000);
                    gone.addAll(Json.arr(r.get("done")));
                    gone.addAll(Json.obj(r.get("bad")).keySet());                         // it will not take it the next time either
                }
                if (fetch) got = pc.get("/api/pocket/latinpack", 90000);
            } catch (PcLink.Missing e) { why = "The PC needs the newest Glossa for the Latin plan."; }
            catch (IOException e) { why = MainActivity.explain(e); }
            Map<String, Object> m = got;
            String err = why;
            App.get().post(() -> {
                trouble = err;
                List<Object> left = line();
                if (!gone.isEmpty()) { left.removeIf(o -> gone.contains(Json.obj(o).get("id"))); sp().edit().putString("la_queue", Json.write(left)).apply(); }
                if (m != null && !Json.arr(m.get("chapters")).isEmpty()) {
                    for (Object o : left) LatinDay.apply(m, Json.obj(o), ZoneId.systemDefault());       // done here while the PC was asked
                    PcMore.keep(KEY, m);
                    sp().edit().putLong("latinpack_t", System.currentTimeMillis()).apply();
                    along(pc, m);
                }
                if (err.isEmpty() && (more || wantNew) && (wantNew || !left.isEmpty())) { go(pc); return; }
                busy = more = wantNew = false;
                List<Runnable> all = new ArrayList<>(WHO);
                WHO.clear();
                for (Runnable r : all) r.run();
            });
        });
    }

    static void forgetForTest() { WHO.clear(); busy = more = wantNew = false; tried = 0; trouble = ""; }

    // ---------------------------------------------------------------- the files that come along
    static File pic(String name) { return new File(App.get().dir("latinpics"), name.replaceAll("[^\\w.-]", "_")); }
    static String picPath(String name) { return "/api/latin/books/pic?name=" + PcLink.enc(name); }
    /** The recording of chapter CH. */
    static File rec(int ch) { return new File(App.get().dir("latinsound"), "cap" + ch); }
    static String recPath(int ch) { return "/api/latin/path/audio?ch=" + ch; }
    static File story(String id) { return new File(App.get().dir("latinsound"), id.replaceAll("[^\\w.-]", "_")); }
    static String storyPath(String id) { return "/api/latin/books/sound?id=" + PcLink.enc(id); }

    /** PATH of the PC as the file F, whole or not at all (not on the screen's thread). */
    static synchronized boolean fetch(PcLink pc, String path, File f, PcLink.Bytes cb) throws IOException {
        if (f.length() > 0) return true;
        File part = new File(f.getPath() + ".part");
        try { pc.download(path, part, cb); return part.length() > 0 && part.renameTo(f); }
        finally { if (part.exists()) //noinspection ResultOfMethodCallIgnored
            part.delete(); }
    }

    private static boolean carrying;

    private static void along(PcLink pc, Map<String, Object> pack) {
        if (carrying) return;
        carrying = true;
        boolean big = !PcPods.metered(App.get());
        List<String> sounds = new ArrayList<>(), pics = new ArrayList<>();
        List<Integer> recs = new ArrayList<>();
        List<Object> words = new ArrayList<>(Json.arr(pack.get("due")));
        for (Map.Entry<String, Object> e : Json.obj(pack.get("more")).entrySet()) {
            Map<String, Object> m = Json.obj(e.getValue());
            words.addAll(Json.arr(m.get("words")));
            for (Object x : Json.arr(m.get("exercises"))) { String p = Json.str(Json.obj(x).get("pic"), ""); if (!p.isEmpty()) pics.add(p); }
            if (Json.num(m.get("rec"), 0) > 0) recs.add(Integer.parseInt(e.getKey()));
        }
        for (Object w : words) { String s = Json.str(Json.obj(w).get("audio"), ""); if (!s.isEmpty() && !AnkiMedia.has(s)) sounds.add(s); }
        Thread t = new Thread(() -> {
            try {
                for (String p : pics) fetch(pc, picPath(p), pic(p), null);
                int bad = 0;
                for (String s : sounds) if (bad < 3 && AnkiMedia.get(s) == null) bad++;
                File[] have = App.get().dir("latinsound").listFiles();
                if (have != null) for (File f : have) if (f.getName().matches("cap\\d+") && !recs.contains(Integer.parseInt(f.getName().substring(3)))) //noinspection ResultOfMethodCallIgnored
                    f.delete();                                                         // a copy of a chapter you are through
                if (big) for (int c : recs) fetch(pc, recPath(c), rec(c), null);
            } catch (IOException | RuntimeException e) { android.util.Log.w("Glossa", "not everything of the Latin plan came along: " + e.getMessage()); }
            finally { App.get().post(() -> carrying = false); }
        }, "latin-along");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }
}
