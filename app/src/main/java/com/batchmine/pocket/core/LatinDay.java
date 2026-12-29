package com.batchmine.pocket.core;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Latin plan of the PC on the phone (28 Dec 2026). The PC gives it as one answer (/api/pocket/latinpack, a map); what you do here changes that map at
 * once, by the PC's own rules (mine_part_latinpath.py, mine_part_latinday.py), so that the plan goes on while the PC is off. The PC does the same with the
 * actions once it gets them, and its next answer takes the place of all this.
 */
public final class LatinDay {
    private LatinDay() { }

    public static final int WORDS = 15;                    // words to repeat in a day
    static final double PASS = 0.7;                        // this share right in the check: on to the next chapter

    /** Today's quarter of an hour. */
    public static final class Today {
        public List<Object> words = new ArrayList<>();
        public String text = "", ex = "ex", next = "";     // text: the step of the chapter; ex: "test" or "ex"; next: words, text, ex, or "" (all done)
        public boolean wordsDone, textDone, exDone, began;
        public Map<String, Object> of = new LinkedHashMap<>();
        public final boolean[] week = new boolean[7];      // the last seven days, today the last
    }

    // ---------------------------------------------------------------- reading it
    private static List<String> strings(Object o) { List<String> out = new ArrayList<>(); for (Object x : Json.arr(o)) out.add(Json.str(x, "")); return out; }

    public static int at(Map<String, Object> pack) { return (int) Json.num(pack.get("chap"), 0); }

    public static Map<String, Object> chapter(Map<String, Object> pack, int n) {
        for (Object o : Json.arr(pack.get("chapters"))) if ((int) Json.num(Json.obj(o).get("n"), 0) == n) return Json.obj(o);
        return new LinkedHashMap<>();
    }

    /** What the phone has of chapter N; empty for one that did not come along. */
    public static Map<String, Object> more(Map<String, Object> pack, int n) { return Json.obj(Json.obj(pack.get("more")).get(String.valueOf(n))); }

    public static List<String> steps(Map<String, Object> ch) { return strings(ch.get("steps")); }
    public static boolean done(Map<String, Object> ch, String step) { return strings(ch.get("done")).contains(step); }
    public static boolean done(Map<String, Object> ch) { return !steps(ch).isEmpty() && strings(ch.get("done")).containsAll(steps(ch)); }

    /** The chapter after N that is in the plan, 0: none. */
    public static int after(Map<String, Object> pack, int n) {
        int best = 0;
        for (Object o : Json.arr(pack.get("chapters"))) { int k = (int) Json.num(Json.obj(o).get("n"), 0); if (k > n && (best == 0 || k < best)) best = k; }
        return best;
    }

    /** The book chapter N is in. */
    public static Map<String, Object> book(Map<String, Object> pack, int n) {
        for (Object o : Json.arr(pack.get("books"))) if (n >= Json.num(Json.obj(o).get("from"), 0) && n <= Json.num(Json.obj(o).get("to"), 0)) return Json.obj(o);
        return new LinkedHashMap<>();
    }

    /** The one thing to do now: setup, check, a step of the chapter, on (to the next chapter), done. */
    public static String next(Map<String, Object> pack) {
        if (Json.num(pack.get("at"), 0) == 0 || !Json.bool(pack.get("strict"), false)) return "setup";
        Map<String, Object> k = Json.obj(pack.get("check")), here = chapter(pack, at(pack));
        if (Json.num(k.get("asked"), 0) == 0 && !Json.bool(k.get("skipped"), false) && Json.num(pack.get("studied"), 0) > 0) return "check";
        if (here.isEmpty()) return "done";
        for (String s : steps(here)) if (!done(here, s)) return s;
        return after(pack, at(pack)) > 0 ? "on" : "done";
    }

    /** The day of T (seconds); a day begins at the hour that is set on the PC. */
    static LocalDate day(Map<String, Object> pack, long t, ZoneId zone) { return Instant.ofEpochSecond(t - (long) Json.num(pack.get("daystart"), 0) * 60).atZone(zone).toLocalDate(); }

    public static Today today(Map<String, Object> pack, long now, ZoneId zone) {
        Today d = new Today();
        LocalDate day = day(pack, now, zone);
        Map<String, Object> days = Json.obj(pack.get("days")), did = Json.obj(days.get(day.toString())), here = chapter(pack, at(pack));
        for (int i = 0; i < 7; i++) d.week[i] = Json.obj(days.get(day.minusDays(6 - i).toString())).get("ex") != null;
        List<Object> due = Json.arr(pack.get("due"));
        if (did.get("words") == null) d.words = new ArrayList<>(due.subList(0, Math.min(WORDS, due.size())));
        List<String> todo = new ArrayList<>();
        for (String s : steps(here)) if (!s.equals("words") && !done(here, s)) todo.add(s);
        boolean test = todo.size() == 1 && todo.get(0).equals("test");
        d.text = todo.isEmpty() || todo.get(0).equals("test") ? "" : todo.get(0);
        if (test && here.get("test") != null) d.text = "read";                                       // it did not go well: the chapter once more, then the check
        if (did.get("text") instanceof String) d.text = (String) did.get("text");                     // what it was, not what comes next
        d.ex = Json.str(did.get("ex"), test ? "test" : "ex");
        d.began = !did.isEmpty();
        d.of = Json.obj(did.get("of"));
        d.wordsDone = d.words.isEmpty();
        d.textDone = did.get("text") != null || d.text.isEmpty();
        d.exDone = did.get("ex") != null;
        d.next = !d.wordsDone ? "words" : !d.textDone ? "text" : !d.exDone ? "ex" : "";
        return d;
    }

    /** The questions that were not asked yet: KIND test (10) or ex (3) of chapter CH; empty when all sets are used. */
    public static List<Object> set(Map<String, Object> pack, int ch, String kind) {
        List<Object> all = Json.arr(more(pack, ch).get(kind));
        int used = (int) Json.num(Json.obj(pack.get("used")).get(kind + ch), 0);
        return used < all.size() ? Json.arr(all.get(used)) : new ArrayList<>();
    }

    // ---------------------------------------------------------------- what you do
    private static Map<String, Object> sub(Map<String, Object> m, String key) {
        if (!(m.get(key) instanceof Map)) m.put(key, new LinkedHashMap<String, Object>());
        return Json.obj(m.get(key));
    }

    private static void mark(Map<String, Object> pack, long t, ZoneId zone, String part, Object what, int ch) {
        Map<String, Object> d = sub(sub(pack, "days"), day(pack, t, zone).toString());
        d.put(part, what);
        sub(d, "of").put(part, (double) (ch > 0 ? ch : at(pack)));
    }

    private static void tick(Map<String, Object> ch, String step, boolean yes) {
        if (ch.isEmpty()) return;
        List<Object> d = new ArrayList<>(Json.arr(ch.get("done")));
        d.remove(step);
        if (yes) d.add(step);
        ch.put("done", d);
    }

    private static boolean drop(Map<String, Object> m, String key, long nid) {
        List<Object> l = new ArrayList<>(Json.arr(m.get(key)));
        boolean gone = l.removeIf(o -> (long) Json.num(Json.obj(o).get("nid"), 0) == nid);
        if (gone) m.put(key, l);
        return gone;
    }

    /** ACT {do, t (seconds), …}, as it is sent to /api/pocket/latin, on the pack here. */
    public static void apply(Map<String, Object> pack, Map<String, Object> act, ZoneId zone) {
        if (Json.arr(pack.get("chapters")).isEmpty()) return;
        long t = (long) Json.num(act.get("t"), 0);
        int n = (int) Json.num(act.get("ch"), 0);
        String step = Json.str(act.get("step"), "");
        boolean right = Json.bool(act.get("right"), false), yes = Json.bool(act.get("done"), true);
        switch (Json.str(act.get("do"), "")) {
            case "answer": {
                long nid = (long) Json.num(act.get("nid"), 0);
                drop(pack, "due", nid);
                for (String k : Json.obj(pack.get("more")).keySet()) {
                    Map<String, Object> c = chapter(pack, Integer.parseInt(k));
                    if (drop(more(pack, Integer.parseInt(k)), "words", nid) && !c.isEmpty()) c.put("left", Math.max(0, Json.num(c.get("left"), 0) - 1));
                }
                break;
            }
            case "step":
                tick(chapter(pack, n), step, yes);
                if (yes && !step.equals("words") && !step.equals("test")) mark(pack, t, zone, "text", step, n);
                break;
            case "day": {
                String part = Json.str(act.get("part"), "");
                mark(pack, t, zone, part, part.equals("words") ? (Object) 1.0 : part.equals("text") ? "read" : "ex", 0);
                Map<String, Object> here = chapter(pack, at(pack)), m = more(pack, at(pack));      // the last words of the chapter were among them
                if (part.equals("words") && !m.isEmpty() && Json.arr(m.get("words")).isEmpty() && Json.num(here.get("studied"), 0) > 0) tick(here, "words", true);
                break;
            }
            case "chapter":
                pack.put("chap", (double) n);
                pack.put("part", Json.str(book(pack, n).get("name"), Json.str(pack.get("part"), "")));
                break;
            case "quiz": quiz(pack, act, t, zone, n); break;
            case "ex": {
                for (Object m : Json.obj(pack.get("more")).values()) for (Object e : Json.arr(Json.obj(m).get("exercises")))
                    if (Json.str(Json.obj(e).get("id"), "").equals(act.get("ex"))) said(Json.obj(e), Json.str(act.get("n"), "").replaceAll("\\.0$", ""), t, right);
                break;
            }
            case "story":
                for (Object m : Json.obj(pack.get("more")).values()) for (Object s : Json.arr(Json.obj(m).get("stories")))
                    if (Json.str(Json.obj(s).get("id"), "").equals(act.get("story"))) Json.obj(s).put("read", yes);
                break;
            case "pace": {
                Map<String, Object> p = sub(pack, "pace"), here = chapter(pack, at(pack));
                double week = Math.max(0.1, Json.num(act.get("week"), 1)), all = Math.max(1, steps(here).size());
                int todo = 0;
                for (String s : steps(here)) if (!done(here, s)) todo++;
                p.put("week", week);
                p.put("end", day(pack, t + Math.round((Math.max(0, Json.num(p.get("left"), 1) - 1) + todo / all) / week * 7 * 86400), zone).toString());
                p.put("steps", 0.0);                                                                  // (the PC says it again)
                break;
            }
            case "check": {
                Map<String, Object> k = new LinkedHashMap<>();
                if (Json.bool(act.get("skip"), false)) k.put("skipped", true);
                else {
                    int ok = 0;
                    List<Object> items = Json.arr(act.get("items"));
                    for (Object o : items) if (Json.bool(Json.arr(o).get(1), false)) ok++;
                    k.put("asked", (double) items.size()); k.put("right", (double) ok); k.put("t", (double) t);
                    k.put("about", (double) Math.round(Json.num(pack.get("studied"), 0) * ok / Math.max(1, items.size())));
                }
                pack.put("check", k);
                break;
            }
            case "tell": {
                Map<String, Object> m = more(pack, n), x = new LinkedHashMap<>();
                x.put("t", (double) t); x.put("text", act.get("text")); x.put("rows", new ArrayList<>());
                m.put("tell", x);
                break;
            }
            case "word":
                for (Object m : Json.obj(pack.get("more")).values()) for (Object w : Json.arr(Json.obj(m).get("new")))
                    if (Json.num(Json.obj(w).get("nid"), 0) == Json.num(act.get("nid"), -1)) Json.obj(w).put("know", act.get("know"));
                break;
            default:
        }
    }

    private static void said(Map<String, Object> ex, String item, long t, boolean right) {
        List<Object> x = new ArrayList<>();
        x.add((double) t); x.add(right ? 1.0 : 0.0);
        sub(ex, "did").put(item, x);
    }

    private static void quiz(Map<String, Object> pack, Map<String, Object> act, long t, ZoneId zone, int n) {
        String kind = Json.str(act.get("kind"), "");
        List<Object> items = Json.arr(act.get("items"));
        Map<String, Object> points = Json.obj(pack.get("points")), used = sub(pack, "used");
        used.put(kind + n, Json.num(used.get(kind + n), 0) + 1);
        Set<Object> words = new LinkedHashSet<>(), gram = new LinkedHashSet<>();
        int right = 0;
        for (Object o : items) {
            Map<String, Object> x = Json.obj(o);
            boolean ok = Json.bool(x.get("right"), false);
            if (ok) right++;
            String src = Json.str(x.get("src"), "");
            if (!ok && src.equals("word")) words.add(Json.str(x.get("q"), ""));
            Map<String, Object> p = Json.obj(points.get(src.equals("gram") ? Json.str(x.get("id"), "") : Json.str(x.get("gram"), "")));
            if (!ok && !p.isEmpty()) gram.add(p.get("name"));
            String[] id = Json.str(x.get("id"), "").split("/");
            if (src.equals("book") && id.length == 2) {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("do", "ex"); e.put("ex", id[0]); e.put("n", id[1]); e.put("right", ok); e.put("t", (double) t);
                apply(pack, e, zone);
            }
        }
        if (!Json.bool(act.get("end"), true)) return;
        boolean pass = right >= PASS * items.size();
        if (kind.equals("test")) {
            Map<String, Object> c = chapter(pack, n), r = new LinkedHashMap<>();
            r.put("t", (double) t); r.put("right", (double) right); r.put("n", (double) items.size()); r.put("ok", pass);
            r.put("words", new ArrayList<>(words)); r.put("gram", new ArrayList<>(gram));
            if (!c.isEmpty()) c.put("test", r);
            if (pass) tick(c, "test", true);
        }
        mark(pack, t, zone, "ex", kind, n);
    }
}
