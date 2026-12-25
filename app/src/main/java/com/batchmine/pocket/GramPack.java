package com.batchmine.pocket;

import android.content.SharedPreferences;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * A few days of grammar taken along (25 Dec 2026): the PC gives the exercises of the next days in one answer (/api/pocket/grampack), with the sound of
 * the lines to hear, so all of it works with the PC off. What was answered waits here with its time until the PC can be reached; until then a point
 * answered here is not due here any more.
 */
final class GramPack {
    private GramPack() { }

    static final long FRESH = 12 * 3600000L;
    private static final int SOUNDS = 30;
    private static final Map<String, List<Runnable>> BUSY = new HashMap<>();         // being fetched: who waits for it
    private static final Map<String, Long> ASKED = new HashMap<>();
    private static final Object SENDING = new Object();

    static Map<String, Object> pack(String lang) { return PcMore.raw("grampack_" + lang); }
    static boolean has(String lang) { return !Json.arr(pack(lang).get("days")).isEmpty(); }
    private static SharedPreferences prefs() { return App.get().prefs(); }

    // ---------------------------------------------------------------- fetching
    /** Sends what waits, and fetches a new pack when the one here is older than MAXAGE (ms). THEN runs on the screen's thread, also when nothing came. */
    static void ask(String lang, long maxAge, Runnable then) {
        App app = App.get();
        PcLink pc = app.pc();
        Long at = ASKED.get(lang);
        long now = System.currentTimeMillis();
        boolean old = now - prefs().getLong("grampack_t_" + lang, 0) >= maxAge && (at == null || now - at >= Math.min(maxAge, 60000)), waits = !waiting(lang).isEmpty();
        if (pc == null || !old && !waits) { if (then != null) then.run(); return; }
        List<Runnable> who = BUSY.get(lang);
        if (who != null) { if (then != null) who.add(then); return; }
        who = new ArrayList<>();
        if (then != null) who.add(then);
        BUSY.put(lang, who);
        ASKED.put(lang, now);
        app.bg(() -> {
            Map<String, Object> got = null;
            if (send(pc, lang)) try { got = old ? pc.get("/api/pocket/grampack?lang=" + PcLink.enc(lang), 60000) : null; }
            catch (IOException e) { android.util.Log.w("Glossa", "no grammar for the next days: " + e.getMessage()); }
            Map<String, Object> m = got;
            app.post(() -> {
                boolean ok = m != null && !Json.arr(m.get("days")).isEmpty();
                if (ok) {
                    PcMore.keep("grampack_" + lang, m);
                    prefs().edit().putLong("grampack_t_" + lang, System.currentTimeMillis()).putString("gramdue_" + lang, Json.write(since(lang, now))).apply();
                    app.bg(() -> sounds(pc, lang, m));
                }
                List<Runnable> all = BUSY.remove(lang);
                if (all != null) for (Runnable r : all) r.run();
            });
        });
    }

    /** What was answered after T: a pack asked for at T does not know it yet. */
    private static Map<String, Object> since(String lang, long t) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : moved(lang).entrySet()) { List<Object> v = Json.arr(e.getValue()); if (v.size() > 1 && Json.num(v.get(1), 0) >= t) out.put(e.getKey(), v); }
        return out;
    }

    // ---------------------------------------------------------------- the sound of the lines
    static File sound(String lang, Map<String, Object> it) {
        Map<String, Object> l = Json.obj(it.get("line"));
        String s = Json.str(l.get("path"), "") + "@" + Json.num(l.get("t"), 0) + "-" + Json.num(l.get("e"), 0);
        return new File(App.get().dir("gramsound"), lang + "_" + Integer.toHexString(s.hashCode()) + "_" + s.length() + ".ogg");
    }

    static String audio(Map<String, Object> it) {
        Map<String, Object> l = Json.obj(it.get("line"));
        String path = Json.str(l.get("path"), "");
        return path.isEmpty() ? "" : "/api/grammar/audio?path=" + PcLink.enc(path) + "&at=" + Json.num(l.get("t"), 0) + (l.get("e") == null ? "" : "&to=" + Json.num(l.get("e"), 0));
    }

    private static void sounds(PcLink pc, String lang, Map<String, Object> pack) {
        Set<String> keep = new HashSet<>();
        int bad = 0;
        for (Object items : Json.obj(pack.get("points")).values()) for (Object o : Json.arr(items)) {
            Map<String, Object> it = Json.obj(o);
            if (!"listen".equals(it.get("kind")) || audio(it).isEmpty() || keep.size() >= SOUNDS) continue;
            File f = sound(lang, it);
            keep.add(f.getName());
            if (f.isFile() || bad > 2) continue;
            try { pc.download(audio(it), f, null); }
            catch (IOException e) { bad++; android.util.Log.w("Glossa", "no sound for a grammar line: " + e.getMessage()); }
        }
        File[] all = App.get().dir("gramsound").listFiles();
        if (all != null) for (File f : all) if (f.getName().startsWith(lang + "_") && !keep.contains(f.getName())) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    // ---------------------------------------------------------------- what is due
    /** Answered here since the pack came: {point or verb: [due in seconds, answered at (ms)]}. */
    private static Map<String, Object> moved(String lang) { return Json.obj(Json.parse(prefs().getString("gramdue_" + lang, "{}"))); }

    private static double due(Map<String, Object> moved, String id, Object packed) {
        List<Object> v = Json.arr(moved.get(id));
        return v.isEmpty() ? packed == null ? Double.MAX_VALUE : Json.num(packed, Double.MAX_VALUE) : Json.num(v.get(0), 0);
    }

    /** The points of the pack that are due now, the longest due first. */
    static List<String> due(String lang) {
        Map<String, Object> d = Json.obj(pack(lang).get("due")), items = Json.obj(pack(lang).get("points")), moved = moved(lang);
        double now = System.currentTimeMillis() / 1000.0;
        List<String> out = new ArrayList<>();
        for (String id : d.keySet()) if (due(moved, id, d.get(id)) <= now && !Json.arr(items.get(id)).isEmpty()) out.add(id);
        out.sort(Comparator.comparingDouble(id -> due(moved, id, d.get(id))));
        return out;
    }

    /** One exercise for each of the due points, at most N. REACH: the PC can be reached, for the sound. */
    static List<Object> reviews(String lang, int n, boolean reach) {
        List<Object> out = new ArrayList<>();
        for (String id : due(lang)) {
            List<Object> can = usable(lang, Json.arr(Json.obj(pack(lang).get("points")).get(id)), reach);
            if (can.isEmpty() || out.size() >= n) continue;
            Map<String, Object> it = new LinkedHashMap<>(Json.obj(can.get(new Random().nextInt(can.size()))));
            it.put("_rev", true);
            out.add(it);
        }
        return out;
    }

    private static List<Object> usable(String lang, List<Object> items, boolean reach) {
        List<Object> out = new ArrayList<>();
        for (Object o : items) { Map<String, Object> it = Json.obj(o); if (Drill.knows(it) && (reach || !"listen".equals(it.get("kind")) || sound(lang, it).isFile())) out.add(it); }
        return out;
    }

    /** Exercises of one point (ID), or of one kind (KIND: listen, order) from all points; without the PC. */
    static List<Object> exercises(String lang, String id, String kind) {
        List<Object> out = new ArrayList<>();
        Map<String, Object> ps = Json.obj(pack(lang).get("points"));
        for (Map.Entry<String, Object> e : ps.entrySet()) if (id.isEmpty() || id.equals(e.getKey())) for (Object o : usable(lang, Json.arr(e.getValue()), false)) if (kind.isEmpty() || kind.equals(Json.obj(o).get("kind"))) out.add(o);
        if (!id.isEmpty()) for (Object d : Json.arr(pack(lang).get("days"))) {
            Map<String, Object> nw = Json.obj(Json.obj(d).get("new"));
            if (id.equals(Json.obj(nw.get("point")).get("id"))) out.addAll(usable(lang, Json.arr(nw.get("items")), false));
        }
        Collections.shuffle(out);
        return out.size() > 10 ? new ArrayList<>(out.subList(0, 10)) : out;
    }

    // ---------------------------------------------------------------- today
    private static String date(long t) { return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(t)); }

    /** What the pack has for today; empty when it is too old. */
    static Map<String, Object> today(String lang) {
        String d = date(System.currentTimeMillis());
        for (Object o : Json.arr(pack(lang).get("days"))) if (d.equals(Json.obj(o).get("date"))) return Json.obj(o);
        return new LinkedHashMap<>();
    }

    private static int[] last(String lang) {                         // {the last day done, days in a row}: done here or on the PC, whichever is later
        Map<String, Object> p = pack(lang);
        int[] pc = {(int) Json.num(p.get("done"), 0), (int) Json.num(p.get("streak"), 0)}, me = {prefs().getInt("gramday_" + lang, 0), prefs().getInt("gramstreak_" + lang, 0)};
        return me[0] > pc[0] || me[0] == pc[0] && me[1] > pc[1] ? me : pc;
    }

    static boolean doneToday(String lang) { int n = (int) Json.num(today(lang).get("num"), -1); return n > 0 && last(lang)[0] >= n; }

    /** Today's five minutes are done: how many days in a row that makes. */
    static int done(String lang) {
        int n = (int) Json.num(today(lang).get("num"), 0);
        int[] l = last(lang);
        if (n == 0 || l[0] >= n) return l[1];
        int row = l[0] == n - 1 ? l[1] + 1 : 1;
        prefs().edit().putInt("gramday_" + lang, n).putInt("gramstreak_" + lang, row).apply();
        tell(lang, "/api/grammar/daily/done", new LinkedHashMap<>());
        return row;
    }

    // ---------------------------------------------------------------- sentences to make, verbs
    private static List<Object> madeKeys(String lang) { return new ArrayList<>(Json.arr(Json.parse(prefs().getString("grammade_" + lang, "[]")))); }

    /** Sentences to make (WHAT: say, rewrite) that were not done here yet; of point ID when it is given. */
    static List<Object> make(String lang, String what, String id, int n) {
        List<Object> all = new ArrayList<>(), out = new ArrayList<>(), made = madeKeys(lang);
        if (what.equals("say")) for (Object d : Json.arr(pack(lang).get("days"))) all.addAll(Json.arr(Json.obj(d).get("make")));
        all.addAll(Json.arr(pack(lang).get(what)));
        for (Object o : all) { Map<String, Object> it = Json.obj(o); if (out.size() < n && !made.contains(it.get("key")) && (id.isEmpty() || id.equals(it.get("id")))) out.add(it); }
        return out;
    }

    static List<Object> unmade(String lang, List<Object> items) {
        List<Object> out = new ArrayList<>(), made = madeKeys(lang);
        for (Object o : items) if (!made.contains(Json.obj(o).get("key"))) out.add(o);
        return out;
    }

    /** Verbs to practise without the PC: the due ones, then new ones (yours first). "What does it take?" with two wrong patterns, or the gap in its sentence. */
    static List<Object> verbs(String lang, int n) {
        Map<String, Object> moved = moved(lang);
        double now = System.currentTimeMillis() / 1000.0;
        List<Map<String, Object>> all = new ArrayList<>(), due = new ArrayList<>(), fresh = new ArrayList<>();
        Map<String, Set<String>> takes = new HashMap<>();
        Set<String> pats = new LinkedHashSet<>();
        for (Object o : Json.arr(pack(lang).get("verbs"))) {
            Map<String, Object> v = Json.obj(o);
            all.add(v);
            pats.add(Json.str(v.get("pat"), ""));
            takes.computeIfAbsent(Json.str(v.get("v"), ""), k -> new HashSet<>()).add(Json.str(v.get("pat"), ""));
        }
        for (Map<String, Object> v : all) {
            String id = Json.str(v.get("id"), "");
            double d = due(moved, id, v.get("due"));
            if (d <= now) due.add(v); else if (d == Double.MAX_VALUE && Json.num(v.get("n"), 0) == 0) fresh.add(v);
        }
        due.sort(Comparator.comparingDouble(v -> due(moved, Json.str(v.get("id"), ""), v.get("due"))));
        fresh.sort(Comparator.comparingInt(v -> Json.bool(v.get("mine"), false) ? 0 : 1));
        due.addAll(fresh);
        List<Object> out = new ArrayList<>();
        for (Map<String, Object> v : due.subList(0, Math.min(n, due.size()))) out.add(verb(v, takes.get(Json.str(v.get("v"), "")), pats));
        return out;
    }

    private static Map<String, Object> verb(Map<String, Object> v, Set<String> takes, Set<String> pats) {
        Map<String, Object> it = new LinkedHashMap<>(v);
        String pat = Json.str(v.get("pat"), ""), ex = Json.str(v.get("ex"), "");
        int a = (int) Json.num(v.get("a"), 0), b = (int) Json.num(v.get("b"), 0), n = (int) Json.num(v.get("n"), 0);
        it.put("vid", v.get("id"));
        it.put("text", ex);
        List<Object> ops = new ArrayList<>();
        List<String> others = new ArrayList<>(pats);
        others.removeAll(takes);
        Collections.shuffle(others);
        ops.add(pat);
        for (String p : others) if (ops.size() < 3) ops.add(p);
        if (ops.size() == 3 && n % 2 == 0 && n < 4 || a < 0 || b > ex.length() || a >= b) {
            Collections.shuffle(ops);
            it.put("kind", "vpattern"); it.put("options", ops); it.put("want", one(pat));
            return it;
        }
        List<Object> gap = new ArrayList<>(), gaps = new ArrayList<>();
        gap.add((double) a); gap.add((double) b);
        gaps.add(gap);
        it.put("kind", "type"); it.put("gaps", gaps); it.put("want", one(ex.substring(a, b))); it.put("hint", Json.str(v.get("v"), "") + ": " + pat);
        return it;
    }

    static List<Object> one(Object o) { List<Object> l = new ArrayList<>(); l.add(o); return l; }

    /** A pair's exercises; "which of the two is it" is asked as a choice. */
    static List<Object> pair(Map<String, Object> p) {
        List<Object> out = new ArrayList<>();
        for (Object o : Json.arr(p.get("items"))) {
            Map<String, Object> it = new LinkedHashMap<>(Json.obj(o));
            if (it.get("kind") == null) { it.put("kind", "pair"); it.put("options", it.get("choices")); it.put("want", one(it.get("answer"))); }
            if (Drill.knows(it)) out.add(it);
        }
        return out;
    }

    // ---------------------------------------------------------------- the answers: kept until the PC has them
    /** GRADE 1-4 of an exercise: told to the PC, and not due here until its next day (the PC says the exact one with the next pack). */
    static void answered(String lang, Map<String, Object> it, int grade, String said, Map<String, Object> checked) {
        Map<String, Object> o = new LinkedHashMap<>();
        String kind = Json.str(it.get("kind"), ""), vid = Json.str(it.get("vid"), ""), key = Json.str(it.get("key"), ""), id = Json.str(Json.obj(it.get("point")).get("id"), Json.str(it.get("id"), ""));
        o.put("id", vid.isEmpty() ? id : vid);
        o.put("grade", (double) grade);
        if (!key.isEmpty()) o.put("key", key);
        if (kind.equals("make")) {
            o.put("what", it.get("what")); o.put("answer", said); o.put("corrected", Json.str(checked.get("corrected"), "")); o.put("notes", Json.arr(checked.get("notes")));
            List<Object> made = madeKeys(lang);
            made.add(key);
            while (made.size() > 300) made.remove(0);
            prefs().edit().putString("grammade_" + lang, Json.write(made)).apply();
        }
        if (!kind.equals("make") || grade == 1) {
            long now = System.currentTimeMillis();
            Map<String, Object> m = moved(lang);
            List<Object> v = new ArrayList<>();
            v.add(Math.floor(now / 1000.0) + (grade == 1 ? 600 : grade == 2 ? 86400 : grade == 3 ? 3 * 86400 : 7 * 86400));
            v.add((double) now);
            m.put(vid.isEmpty() ? id : vid, v);
            prefs().edit().putString("gramdue_" + lang, Json.write(m)).apply();
        }
        tell(lang, kind.equals("make") ? "/api/grammar/make/done" : vid.isEmpty() ? "/api/grammar/review" : "/api/grammar/verbs/review", o);
    }

    private static List<Object> waiting(String lang) { return Json.arr(Json.parse(prefs().getString("grammar_rev_" + lang, "[]"))); }

    private static synchronized void change(String lang, java.util.function.Consumer<List<Object>> f) {
        List<Object> l = new ArrayList<>(waiting(lang));
        f.accept(l);
        prefs().edit().putString("grammar_rev_" + lang, Json.write(l)).apply();
    }

    /** Something for the PC, at once or when it can be reached again. */
    static void tell(String lang, String path, Map<String, Object> body) {
        Map<String, Object> o = new LinkedHashMap<>(body);
        o.put("lang", lang);
        o.put("t", Math.floor(System.currentTimeMillis() / 1000.0));
        o.put("_path", path);
        change(lang, l -> { l.add(o); while (l.size() > 1000) l.remove(0); });
    }

    /** What waits goes to the PC, in its order (not on the screen's thread). One the PC does not take is left, and dropped after five tries. False: the PC was not reached. */
    static boolean send(PcLink pc, String lang) {
        synchronized (SENDING) {
            for (Object o : new ArrayList<>(waiting(lang))) {
                Map<String, Object> b = new LinkedHashMap<>(Json.obj(o));
                String path = Json.str(b.remove("_path"), "/api/grammar/review"), was = Json.write(o);
                int tries = (int) Json.num(b.remove("_try"), 0);
                try { pc.post(path, b, 20000); change(lang, l -> drop(l, was)); }
                catch (IOException e) {
                    android.util.Log.w("Glossa", "a grammar answer waits for the PC: " + e.getMessage());
                    if (!(e instanceof PcLink.Missing) && (e.getClass() != IOException.class || String.valueOf(e.getMessage()).startsWith("the PC did not accept"))) return false;
                    Map<String, Object> again = new LinkedHashMap<>(Json.obj(o));
                    again.put("_try", tries + 1.0);
                    change(lang, l -> { int i = drop(l, was); if (i >= 0 && tries < 4) l.add(i, again); });
                }
            }
            return true;
        }
    }

    private static int drop(List<Object> l, String was) {
        for (int i = 0; i < l.size(); i++) if (Json.write(l.get(i)).equals(was)) { l.remove(i); return i; }
        return -1;
    }
}
