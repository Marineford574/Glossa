package com.batchmine.pocket.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Marks an answer to a Latin exercise on the phone (28 Dec 2026), as glossa_latinbooks.py does on the PC, which also says what an exercise looks like.
 * Long marks, capitals, points and the spelling j/v do not matter. Change both together: LatinMarkTest has the cases of both.
 */
public final class LatinMark {
    private LatinMark() { }

    public static final class Result {
        /** null: it cannot be marked, compare yourself. */
        public Boolean right;
        /** Right or wrong for each gap, null when there are none. */
        public List<Boolean> parts;
        /** The right answer; what stood in a gap is between \u0001 and \u0002. */
        public String show = "";
    }

    private static final Pattern CORE = Pattern.compile("\\{([^}]*)\\}");

    public static String fold(String s) {
        String x = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replace('j', 'i').replace('v', 'u');
        return x.replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static List<String> words(String s) {
        String f = fold(s);
        return f.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(f.split(" ")));
    }

    private static String plain(String a) { return a.replaceAll("[{}]", ""); }

    private static String bare(String w) { return w.endsWith("que") && w.length() > 5 ? w.substring(0, w.length() - 3) : w; }

    /** The words, and those with -que once more without it: "Mārcus Quīntusque" is "Mārcus et Quīntus". */
    private static Set<String> joined(List<String> ws) {
        Set<String> out = new HashSet<>(ws);
        for (String w : ws) out.add(bare(w));
        return out;
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        for (Object x : Json.arr(o)) out.add(Json.str(x, ""));
        return out;
    }

    /** What the gap or the item takes; one string stands for a list of one. */
    private static List<String> alts(Object o) { List<String> l = strings(o); return l.isEmpty() && o instanceof String ? Collections.singletonList((String) o) : l; }

    private static boolean ask(Map<String, Object> item, String given) {
        List<String> g = words(given);
        if (g.isEmpty()) return false;
        Set<String> have = joined(g);
        for (String a : strings(item.get("a"))) {
            List<String> core = new ArrayList<>(), all = words(plain(a));
            for (Matcher m = CORE.matcher(a); m.find(); ) core.addAll(words(m.group(1)));
            if (core.isEmpty()) core = all;
            Set<String> may = joined(all);
            may.addAll(joined(words(Json.str(item.get("t"), ""))));
            may.add("et");
            boolean ok = !g.contains("non") || all.contains("non");
            boolean que = g.stream().anyMatch(w -> w.endsWith("que"));                    // -que says "et" too
            for (String w : core) ok &= have.contains(bare(w)) || w.equals("et") && que;
            for (String w : g) ok &= may.contains(w) || w.endsWith("que") && may.contains(w.substring(0, w.length() - 3));
            if (ok) return true;
        }
        return false;
    }

    /** Which gaps stand side by side with nothing between them: they may be filled in any order. */
    static List<List<Integer>> runs(String t) {
        String[] parts = t.split("_", -1);
        List<List<Integer>> out = new ArrayList<>();
        for (int i = 0; i < parts.length - 1; i++) {
            if (i == 0 || !parts[i].trim().isEmpty()) out.add(new ArrayList<>());
            out.get(out.size() - 1).add(i);
        }
        return out;
    }

    private static List<Boolean> gaps(Map<String, Object> item, List<String> given) {
        List<List<String>> a = new ArrayList<>();
        for (Object o : Json.arr(item.get("a"))) { List<String> l = new ArrayList<>(); for (String x : alts(o)) l.add(fold(x)); a.add(l); }
        List<String> g = new ArrayList<>();
        for (int i = 0; i < a.size(); i++) g.add(i < given.size() ? fold(given.get(i)) : "");
        List<Boolean> ok = new ArrayList<>();
        for (int i = 0; i < a.size(); i++) ok.add(!g.get(i).isEmpty() && a.get(i).contains(g.get(i)));
        for (List<Integer> run : runs(Json.str(item.get("t"), ""))) {
            boolean all = true;
            for (int i : run) all &= i >= ok.size() || ok.get(i);
            if (run.size() < 2 || all) continue;
            List<Integer> left = new ArrayList<>(run);
            for (int i : run) for (int j : left) if (!g.get(i).isEmpty() && a.get(j).contains(g.get(i))) { left.remove((Integer) j); break; }
            if (left.isEmpty()) for (int i : run) ok.set(i, true);
        }
        return ok;
    }

    public static String show(String kind, Map<String, Object> item) {
        List<Object> a = Json.arr(item.get("a"));
        if (kind.equals("gaps")) {
            StringBuilder out = new StringBuilder();
            String[] parts = Json.str(item.get("t"), "").split("_", -1);
            for (int i = 0; i < parts.length; i++) {
                out.append(parts[i]);
                if (i < parts.length - 1) out.append('\u0001').append(i < a.size() && !alts(a.get(i)).isEmpty() ? alts(a.get(i)).get(0) : "").append('\u0002');
            }
            return out.toString();
        }
        if (kind.equals("label") || kind.equals("pick")) return String.join(", ", strings(a));
        return a.isEmpty() ? "" : plain(Json.str(a.get(0), ""));
    }

    private static List<String> sorted(List<String> l) { List<String> x = new ArrayList<>(l); Collections.sort(x); return x; }

    /** The same words; in a sentence (three or more) in any order, as Latin allows, but not where -que hangs on one of them. */
    private static boolean same(List<String> g, List<String> a) {
        if (g.equals(a)) return true;
        for (String w : a) if (w.endsWith("que")) return false;
        return a.size() > 2 && sorted(g).equals(sorted(a));
    }

    private static Set<String> folded(List<String> l) { Set<String> s = new TreeSet<>(); for (String x : l) if (!fold(x).isEmpty()) s.add(fold(x)); return s; }

    /** GIVEN: one answer for each gap, the words chosen, or the one answer. */
    public static Result of(String kind, Map<String, Object> item, List<String> given) {
        Result r = new Result();
        r.show = show(kind, item);
        if (kind.equals("own")) return r;
        List<String> a = strings(item.get("a"));
        if (kind.equals("gaps")) { r.parts = gaps(item, given); r.right = !r.parts.contains(false); return r; }
        if (kind.equals("label") || kind.equals("pick")) { r.right = folded(given).equals(folded(a)); return r; }
        String text = String.join(" ", given);
        if (kind.equals("ask")) { r.right = ask(item, text); return r; }
        List<String> g = words(text);
        r.right = false;
        for (String x : a) r.right |= same(g, words(plain(x))) || kind.equals("exact") && g.size() == 2 && sorted(g).equals(sorted(words(x)));
        return r;
    }
}
