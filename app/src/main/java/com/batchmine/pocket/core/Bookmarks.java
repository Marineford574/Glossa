package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The bookmarks of a book, kept in step with the PC's Reader (24 Dec 2026). A bookmark is {id, c: chapter, p: paragraph, label, t: when,
 * pc: 1 once the PC has it}. The PC keeps {id, pi: paragraph counted through the whole book, label, t}.
 */
public final class Bookmarks {
    private Bookmarks() { }

    public static Map<String, Object> make(Book b, int c, int p, long now) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", "ph" + Long.toString(now, 36));
        m.put("c", c); m.put("p", p);
        m.put("label", snippet(b, c, p));
        m.put("t", (double) now);
        return m;
    }

    private static String snippet(Book b, int c, int p) {
        if (c >= b.chapters.size() || p >= b.chapters.get(c).paras.size()) return "";
        String s = b.chapters.get(c).paras.get(p).replaceAll("\\s+", " ").trim();
        return s.length() > 60 ? s.substring(0, 60) : s;
    }

    private static int num(Map<String, Object> m, String k) { return (int) Json.num(m.get(k), -1); }

    /** The bookmark on paragraphs FROM..TO of a chapter; null when there is none. */
    public static Map<String, Object> at(List<Object> marks, int c, int from, int to) {
        for (Object o : marks) { Map<String, Object> m = Json.obj(o); if (num(m, "c") == c && num(m, "p") >= from && num(m, "p") <= to) return m; }
        return null;
    }

    static int whole(Book b, int c, int p) {
        int n = p;
        for (int i = 0; i < c && i < b.chapters.size(); i++) n += b.chapters.get(i).paras.size();
        return n;
    }

    /** {chapter, paragraph} of the PC's bookmark: its number, put right by the words it starts with (the PC counts empty paragraphs too). */
    static int[] place(Book b, Map<String, Object> pc) {
        int pi = num(pc, "pi");
        if (pi < 0) return null;
        List<int[]> all = new ArrayList<>();
        for (int c = 0; c < b.chapters.size(); c++) for (int p = 0; p < b.chapters.get(c).paras.size(); p++) all.add(new int[]{c, p});
        if (all.isEmpty()) return null;
        pi = Math.min(pi, all.size() - 1);
        String label = Json.str(pc.get("label"), "").replaceAll("\\s+", " ");
        int[] best = null;
        for (int d = 0; d <= 400 && best == null; d++) for (int k : new int[]{pi - d, pi + d}) {
            if (k < 0 || k >= all.size()) continue;
            String s = snippet(b, all.get(k)[0], all.get(k)[1]);
            if (s.length() >= 8 && label.endsWith(s)) { best = all.get(k); break; }
        }
        return best != null ? best : all.get(pi);
    }

    /** What both sides should have now. */
    public static final class Merged {
        public final List<Object> here = new ArrayList<>(), pc = new ArrayList<>();
        public boolean pcChanged;
    }

    /** HERE: the phone's; PC: the PC's list; GONE: ids taken off on the phone. A bookmark the PC had and has no more was taken off there. */
    public static Merged merge(Book b, List<Object> here, List<Object> pc, Set<String> gone) {
        Merged r = new Merged();
        Set<String> onPc = new HashSet<>(), known = new HashSet<>();
        for (Object o : pc) {
            Map<String, Object> m = Json.obj(o);
            String id = Json.str(m.get("id"), "");
            if (!id.isEmpty() && gone.contains(id)) { r.pcChanged = true; continue; }
            r.pc.add(o);
            onPc.add(id);
        }
        for (Object o : here) {
            Map<String, Object> m = new LinkedHashMap<>(Json.obj(o));
            String id = Json.str(m.get("id"), "");
            if (!onPc.contains(id)) {
                if (num(m, "pc") == 1) continue;                              // taken off on the PC
                Map<String, Object> x = new LinkedHashMap<>();
                x.put("id", id); x.put("pi", whole(b, num(m, "c"), num(m, "p"))); x.put("label", (num(m, "c") + 1) + " · " + Json.str(m.get("label"), "")); x.put("t", m.get("t"));
                r.pc.add(x);
                r.pcChanged = true;
                m.put("pc", 1);
            }
            known.add(id);
            r.here.add(m);
        }
        for (Object o : r.pc) {
            Map<String, Object> m = Json.obj(o);
            String id = Json.str(m.get("id"), "");
            if (id.isEmpty() || known.contains(id)) continue;
            int[] at = place(b, m);
            if (at == null) continue;
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", id); x.put("c", at[0]); x.put("p", at[1]); x.put("label", snippet(b, at[0], at[1])); x.put("t", m.get("t")); x.put("pc", 1);
            r.here.add(x);
        }
        r.here.sort((x, y) -> { Map<String, Object> m = Json.obj(x), n = Json.obj(y); return num(m, "c") != num(n, "c") ? num(m, "c") - num(n, "c") : num(m, "p") - num(n, "p"); });
        return r;
    }
}
