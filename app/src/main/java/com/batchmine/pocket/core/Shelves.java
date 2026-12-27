package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shelves of your own (27 Dec 2026): names, and which books stand on each. A change is {op: new, on, off, rename or delete; name; to: the new name; book}. */
public final class Shelves {
    public final List<String> names = new ArrayList<>();
    public final Map<String, List<String>> of = new LinkedHashMap<>();          // book -> its shelves

    public static String clean(String s) { String t = s == null ? "" : s.replaceAll("\\s+", " ").trim(); return t.length() > 80 ? t.substring(0, 80).trim() : t; }

    /** The shelf of this name as it is written here (capitals do not matter); null: there is none. */
    public String find(String name) { for (String n : names) if (n.equalsIgnoreCase(name)) return n; return null; }

    public String add(String name) {
        String n = clean(name), have = find(n);
        if (have != null || n.isEmpty()) return have;
        names.add(n);
        return n;
    }

    public void put(String book, String shelf) {
        String n = add(shelf);
        if (n == null) return;
        List<String> l = of.computeIfAbsent(book, k -> new ArrayList<>());
        if (!l.contains(n)) l.add(n);
    }

    private void out(String book, String shelf) { List<String> l = of.get(book); if (l == null) return; l.remove(shelf); if (l.isEmpty()) of.remove(book); }

    public static Map<String, Object> change(String op, String name, String to, String book) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("op", op); m.put("name", name);
        if (to != null) m.put("to", to);
        if (book != null) m.put("book", book);
        return m;
    }

    public void apply(Map<String, Object> c) {
        String op = Json.str(c.get("op"), ""), name = Json.str(c.get("name"), ""), book = Json.str(c.get("book"), ""), have = find(name);
        if (op.equals("new")) add(name);
        else if (op.equals("on")) put(book, name);
        else if (have == null) return;
        else if (op.equals("off")) out(book, have);
        else if (op.equals("delete") || op.equals("rename")) {
            List<String> books = on(have);
            for (String b : books) out(b, have);
            String to = clean(Json.str(c.get("to"), ""));
            if (op.equals("delete") || to.isEmpty()) { if (op.equals("delete")) names.remove(have); else for (String b : books) put(b, have); return; }
            int at = names.indexOf(have);
            names.remove(at);
            if (find(to) == null) names.add(at, to);                             // (else the two become one)
            for (String b : books) put(b, to);
        }
    }

    public List<String> on(String shelf) { List<String> out = new ArrayList<>(); for (Map.Entry<String, List<String>> e : of.entrySet()) if (e.getValue().contains(shelf)) out.add(e.getKey()); return out; }

    /** All of X is added here. */
    public void merge(Shelves x) { for (String n : x.names) add(n); for (Map.Entry<String, List<String>> e : x.of.entrySet()) for (String n : e.getValue()) put(e.getKey(), n); }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>(), o = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> e : of.entrySet()) o.put(e.getKey(), new ArrayList<Object>(e.getValue()));
        m.put("names", new ArrayList<Object>(names)); m.put("of", o);
        return m;
    }

    public static Shelves fromJson(Map<String, Object> m) {
        Shelves s = new Shelves();
        for (Object n : Json.arr(m.get("names"))) s.add(String.valueOf(n));
        for (Map.Entry<String, Object> e : Json.obj(m.get("of")).entrySet()) for (Object n : Json.arr(e.getValue())) s.put(e.getKey(), String.valueOf(n));
        return s;
    }

    /** The PC's own: {shelves: [{id, name, lang}], of: {key: [ids]}}. The books get the phone's names for them ("pc" + key). */
    public static Shelves fromPc(Map<String, Object> raw, String lang) {
        Shelves s = new Shelves();
        Map<String, String> ids = new LinkedHashMap<>();
        for (Object o : Json.arr(raw.get("shelves"))) {
            Map<String, Object> m = Json.obj(o);
            String l = Json.str(m.get("lang"), "");
            if (!l.isEmpty() && !l.equals(lang)) continue;
            String n = s.add(Json.str(m.get("name"), ""));
            if (n != null) ids.put(Json.str(m.get("id"), ""), n);
        }
        for (Map.Entry<String, Object> e : Json.obj(raw.get("of")).entrySet()) for (Object i : Json.arr(e.getValue())) if (ids.containsKey(String.valueOf(i))) s.put("pc" + e.getKey(), ids.get(String.valueOf(i)));
        return s;
    }
}
