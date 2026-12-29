package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The highlights of a book, kept in step with the quotes of the PC's Reader (28 Dec 2026). A highlight is {c: chapter, p: paragraph, text, t: when,
 * title, note, q: its id on the PC once both have it, qn: the note both had then}. The PC keeps {id, text, note, pi: paragraph counted through the
 * whole book, t}.
 */
public final class Highlights {
    private Highlights() { }

    /** What both sides should have now. */
    public static final class Merged {
        public final List<Object> here = new ArrayList<>(), pc = new ArrayList<>();
        public boolean pcChanged;
    }

    private static String flat(Object s) { return Json.str(s, "").replaceAll("\\s+", " ").trim(); }

    /** (Until 28 Dec 2026 a highlight without a note went to the PC as "from the phone".) */
    private static String note(Map<String, Object> m) { String n = Json.str(m.get("note"), ""); return n.equals("from the phone") ? "" : n; }

    private static void note(Map<String, Object> m, String n) { if (n.isEmpty()) m.remove("note"); else m.put("note", n); }

    /** HERE: the phone's; PC: the PC's quotes; GONE: ids of quotes taken off on the phone. */
    public static Merged merge(Book b, List<Object> here, List<Object> pc, Set<String> gone) {
        Merged r = new Merged();
        Map<String, Map<String, Object>> byId = new LinkedHashMap<>();
        Map<String, String> byText = new HashMap<>();
        for (Object o : pc) {
            Map<String, Object> m = new LinkedHashMap<>(Json.obj(o));
            String id = Json.str(m.get("id"), "");
            if (!id.isEmpty() && gone.contains(id)) { r.pcChanged = true; continue; }
            r.pc.add(m);
            if (id.isEmpty()) continue;
            byId.put(id, m);
            byText.putIfAbsent(flat(m.get("text")), id);
        }
        Set<String> tied = new HashSet<>();
        for (Object o : here) { String q = Json.str(Json.obj(o).get("q"), ""); if (byId.containsKey(q)) tied.add(q); }
        int n = 0;
        for (Object o : here) {
            Map<String, Object> m = new LinkedHashMap<>(Json.obj(o));
            n++;
            String q = Json.str(m.get("q"), ""), text = Json.str(m.get("text"), "");
            boolean first = q.isEmpty();
            if (first) {
                q = byText.getOrDefault(flat(text), "");
                if (tied.contains(q)) q = "";
            } else if (!byId.containsKey(q)) continue;                               // taken off on the PC
            Map<String, Object> x = byId.get(q);
            if (x == null) {
                x = new LinkedHashMap<>();
                q = "ph" + Long.toString((long) Json.num(m.get("t"), 0), 36) + "h" + n;
                x.put("id", q); x.put("text", text);
                x.put("pi", Bookmarks.whole(b, (int) Json.num(m.get("c"), 0), (int) Json.num(m.get("p"), 0)));
                x.put("t", m.get("t"));
                note(x, note(m));
                r.pc.add(x);
                r.pcChanged = true;
            } else {
                String mine = note(m), theirs = note(x), was = first ? "" : Json.str(m.get("qn"), "");
                if (!mine.equals(theirs)) {
                    if (theirs.equals(was) || !mine.isEmpty() && !mine.equals(was)) { note(x, mine); r.pcChanged = true; }        // changed here (or on both sides: the phone's)
                    else note(m, theirs);
                }
                String now = Json.str(x.get("text"), "");
                if (!first && (!flat(now).equals(flat(text)) || !stands(b, m, text))) {   // a misread word was corrected on the PC, or the paragraphs moved
                    int[] at = place(b, x);
                    if (at != null) { m.put("text", cut(b, at, now)); m.put("c", at[0]); m.put("p", at[1]); }
                }
            }
            tied.add(q);
            m.put("q", q);
            m.put("qn", note(m));
            r.here.add(m);
        }
        for (Map.Entry<String, Map<String, Object>> e : byId.entrySet()) {
            if (tied.contains(e.getKey())) continue;
            Map<String, Object> x = e.getValue();
            int[] at = place(b, x);
            if (at == null) continue;                                                // runs over paragraphs, or is not in this text: it stays in the PC's list
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("c", at[0]); m.put("p", at[1]); m.put("text", cut(b, at, Json.str(x.get("text"), ""))); m.put("t", x.get("t")); m.put("title", b.title);
            note(m, note(x));
            m.put("q", e.getKey());
            m.put("qn", note(m));
            r.here.add(m);
        }
        return r;
    }

    private static boolean stands(Book b, Map<String, Object> m, String text) {
        int c = (int) Json.num(m.get("c"), 0), p = (int) Json.num(m.get("p"), 0);
        return c < b.chapters.size() && p < b.chapters.get(c).paras.size() && flat(b.chapters.get(c).paras.get(p)).contains(flat(text));
    }

    /** {chapter, paragraph} with the words of the PC's quote X, the one nearest to where the PC has it; null: none. */
    static int[] place(Book b, Map<String, Object> x) {
        String want = flat(x.get("text"));
        if (want.isEmpty()) return null;
        double pi = Json.num(x.get("pi"), 0), off = Double.MAX_VALUE;
        int[] best = null;
        int k = 0;
        for (int c = 0; c < b.chapters.size(); c++) for (int p = 0; p < b.chapters.get(c).paras.size(); p++, k++) {
            if (Math.abs(k - pi) >= off || !flat(b.chapters.get(c).paras.get(p)).contains(want)) continue;
            off = Math.abs(k - pi);
            best = new int[]{c, p};
        }
        return best;
    }

    /** The words of TEXT as they stand in the paragraph AT (its spaces and line ends), so that they can be marked there. */
    private static String cut(Book b, int[] at, String text) {
        String p = b.chapters.get(at[0]).paras.get(at[1]), t = text.trim();
        if (p.contains(t)) return t;
        StringBuilder re = new StringBuilder();
        for (String w : flat(text).split(" ")) re.append(re.length() == 0 ? "" : "\\s+").append(java.util.regex.Pattern.quote(w));
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(re.toString()).matcher(p);
        return m.find() ? m.group() : t;
    }

    public static boolean same(List<Object> a, List<Object> b) { return Objects.equals(Json.write(a), Json.write(b)); }
}
