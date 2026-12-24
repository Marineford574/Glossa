package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** "I have 5, 15 or 30 minutes" (24 Dec 2026): what fits, in which order and for how long. First what is due, then what is nice. */
public final class Plan {
    private Plan() { }

    /** In this order: review, anki, queue, grammar, read, watch. */
    public static final String[] KINDS = {"review", "anki", "queue", "grammar", "read", "watch"};
    private static final double[] SHARE = {0.35, 0.2, 0.15, 0.15, 0.25, 0.25};

    /** HAVE: how many minutes of each kind there are (0: none; reading and watching have no end: a big number). The steps in their order, whole minutes that
     *  add up to MINUTES (less only when there is not that much to do). A step is at least 2 minutes, in a session of 5 at least 1. */
    public static Map<String, Integer> of(int minutes, Map<String, Double> have) {
        int least = minutes < 10 ? 1 : 2, most = minutes < 10 ? 2 : minutes < 20 ? 3 : 5;          // so many steps, not more: a session is not a list of errands
        List<String> kinds = new ArrayList<>();
        for (String k : KINDS) if (have.getOrDefault(k, 0.0) > 0 && !(k.equals("grammar") && minutes < 10)) kinds.add(k);
        boolean open = kinds.contains("read") || kinds.contains("watch");                          // one place is kept for a text or a scene: the point of it all
        List<String> take = new ArrayList<>();
        for (String k : kinds) {
            boolean end = k.equals("read") || k.equals("watch");
            if (take.size() < (open && !end ? most - 1 : most)) take.add(k);
        }
        Map<String, Integer> out = new LinkedHashMap<>();
        if (take.isEmpty()) return out;
        double sum = 0;
        for (String k : take) sum += share(k);
        int left = minutes;
        for (String k : take) {
            int m = Math.max(least, (int) Math.round(minutes * share(k) / sum));
            m = Math.min(Math.min(m, left), Math.max(1, (int) Math.ceil(have.get(k))));
            if (m <= 0) continue;
            out.put(k, m);
            left -= m;
        }
        for (String[] ks : new String[][]{{"read", "watch"}, {"review", "anki", "queue", "grammar"}}) for (boolean any = true; left > 0 && any; ) {      // what is over: to the text and the scene, then to what is due
            any = false;
            for (String k : ks) if (left > 0 && out.containsKey(k) && out.get(k) < Math.ceil(have.get(k))) { out.put(k, out.get(k) + 1); left--; any = true; }
        }
        return out;
    }

    private static double share(String k) { for (int i = 0; i < KINDS.length; i++) if (KINDS[i].equals(k)) return SHARE[i]; return 0; }
}
