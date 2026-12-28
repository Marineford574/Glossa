package com.batchmine.pocket.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What you know in one language, on the phone: the known-word list and card states that came from the PC, what you
 * changed here since the last sync (marked known / unknown, looked up), the words you saved, and the cards waiting for
 * the PC. Kept in one JSON file per language (words_LANG.json), written whole after a sync. What you do in between (every
 * word you tap) is one line more in words_LANG.log, which belongs to that JSON file and is read on top of it (26 Dec 2026:
 * the whole file, half a megabyte, was written for every tap).
 *
 * Colour states are the PC's: k known, y learning, n new card, c has a card, s saved, m card made, e looked up before,
 * u unknown, "" no colour (names and junk).
 */
public final class WordStore {
    public final String lang;
    private final File file;
    private final Set<String> known = new HashSet<>();          // from the PC
    private final Map<String, String> cards = new HashMap<>();  // word -> mature / young / new / card (from the PC)
    private final Set<String> knownAdd = new LinkedHashSet<>(); // marked known here, not sent yet
    private final Set<String> knownDel = new LinkedHashSet<>(); // marked unknown again here, not sent yet
    private final Map<String, Integer> seen = new HashMap<>();  // looked-up words, all (PC + here)
    private final Map<String, Integer> seenAdd = new LinkedHashMap<>();   // looked up here, not sent yet
    private final Set<String> mined = new LinkedHashSet<>();
    private final List<Map<String, Object>> saved = new ArrayList<>();
    private Set<String> savedWords;                                         // the words of these in lower case, for the colours (null: to be made again)
    private final List<Map<String, Object>> pending = new ArrayList<>();  // cards for the PC to make
    private final Set<String> savedSent = new LinkedHashSet<>();           // saved words the PC already holds (keys), the last 3000
    private final Map<String, String> levels = new HashMap<>();             // word states from the PC: 1 Seen, 2 Suggested, 3 Learning, 4 Known, x ignored
    private final Map<String, String> levelAdd = new LinkedHashMap<>();     // set here, not sent yet ("0" = back to new)
    private long pulled = 0;
    private static final int LOG_MOST = 400;                                // lines, then the whole file is written again
    private final File log;
    private String id = "";                                                 // of the JSON file as it is on the disk; the log begins with it
    private int logged = -1;                                                // lines in the log; -1: none that belongs to the file
    private boolean replaying;

    public WordStore(File dir, String lang) {
        this.lang = lang;
        this.file = new File(dir, "words_" + lang + ".json");
        this.log = new File(dir, "words_" + lang + ".log");
        boolean lost = load();
        replay(lost);
    }

    /** -> true: there was a file and it could not be read. */
    private synchronized boolean load() {
        if (!file.isFile()) return false;
        try {
            Map<String, Object> m = Json.obj(Json.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)));
            for (Object w : Json.arr(m.get("known"))) known.add(Json.str(w, ""));
            for (Map.Entry<String, Object> e : Json.obj(m.get("cards")).entrySet()) cards.put(e.getKey(), Json.str(e.getValue(), "card"));
            for (Object w : Json.arr(m.get("known_add"))) knownAdd.add(Json.str(w, ""));
            for (Object w : Json.arr(m.get("known_del"))) knownDel.add(Json.str(w, ""));
            for (Map.Entry<String, Object> e : Json.obj(m.get("seen")).entrySet()) seen.put(e.getKey(), (int) Json.num(e.getValue(), 1));
            for (Map.Entry<String, Object> e : Json.obj(m.get("seen_add")).entrySet()) seenAdd.put(e.getKey(), (int) Json.num(e.getValue(), 1));
            for (Object w : Json.arr(m.get("mined"))) mined.add(Json.str(w, ""));
            for (Object x : Json.arr(m.get("saved"))) saved.add(Json.obj(x));
            for (Object x : Json.arr(m.get("pending"))) pending.add(Json.obj(x));
            for (Object x : Json.arr(m.get("saved_sent"))) savedSent.add(Json.str(x, ""));
            for (Map.Entry<String, Object> e : Json.obj(m.get("levels")).entrySet()) levels.put(e.getKey(), Json.str(e.getValue(), ""));
            for (Map.Entry<String, Object> e : Json.obj(m.get("level_add")).entrySet()) levelAdd.put(e.getKey(), Json.str(e.getValue(), ""));
            pulled = (long) Json.num(m.get("pulled"), 0);
            id = Json.str(m.get("id"), "");
            return false;
        } catch (IOException | RuntimeException e) {
            // Damaged (cut off while being written?): keep it aside so it is not overwritten by an empty list, and go on.
            //noinspection ResultOfMethodCallIgnored
            file.renameTo(new File(file.getPath() + ".damaged-" + System.currentTimeMillis()));
            File tmp = new File(file.getPath() + ".tmp");
            if (tmp.isFile()) {                                      // the half-finished save may be the good copy
                try {
                    Json.obj(Json.parse(new String(Files.readAllBytes(tmp.toPath()), StandardCharsets.UTF_8)));
                    if (tmp.renameTo(file)) { known.clear(); cards.clear(); knownAdd.clear(); knownDel.clear(); seen.clear(); seenAdd.clear();
                        mined.clear(); saved.clear(); savedWords = null; pending.clear(); return load(); }
                } catch (IOException | RuntimeException ignored) { }
            }
            return true;
        }
    }

    /** What was done since the file was written. A log of another file (it was replaced by a backup, or written whole just before the app was closed) says nothing. */
    private synchronized void replay(boolean lost) {
        if (!log.isFile()) return;
        List<String> lines;
        try { lines = java.util.Arrays.asList(new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8).split("\n", -1)); }
        catch (IOException e) { return; }
        boolean whole = true;
        int n = 0;
        replaying = true;
        try {
            Map<String, Object> head = Json.obj(Json.parse(lines.get(0)));
            if (!lost && (id.isEmpty() || !id.equals(Json.str(head.get("of"), "")))) return;
            for (int i = 1; i < lines.size(); i++) {
                if (i == lines.size() - 1) { whole = lines.get(i).isEmpty(); break; }        // every line ends with \n: what comes after the last one was cut off
                again(Json.obj(Json.parse(lines.get(i))));
                n++;
            }
        } catch (RuntimeException e) { whole = false; }
        finally { replaying = false; }
        logged = n;
        if (lost || !whole) save();
    }

    private void again(Map<String, Object> o) {
        Object a = o.get("a");
        String s = Json.str(a, "");
        switch (Json.str(o.get("do"), "")) {
            case "known": markKnown(words(a)); break;
            case "unknown": markUnknown(words(a)); break;
            case "level": setLevel(words(a), Json.str(o.get("to"), "")); break;
            case "seen": lookedUp(s); break;
            case "save": saveWord(Json.obj(a)); break;
            case "unsave": unsave(s); break;
            case "mined": addMined(s); break;
            case "unmined": removeMined(s); break;
            case "card": addCard(Json.obj(a)); break;
            case "uncard": removePending(s); break;
            default: break;
        }
    }

    private static Set<String> words(Object a) {
        Set<String> out = new LinkedHashSet<>();
        for (Object w : Json.arr(a)) out.add(Json.str(w, ""));
        return out;
    }

    /** One thing you did, kept as a line of the log (the whole file when that is not possible, or the log has become long). */
    private void note(String what, Object a, String to) {
        if (replaying) return;
        if (id.isEmpty() || !file.isFile() || logged >= LOG_MOST) { save(); return; }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("do", what);
        m.put("a", a);
        if (to != null) m.put("to", to);
        String line = Json.write(m) + "\n";
        if (logged < 0) line = Json.write(java.util.Collections.singletonMap("of", id)) + "\n" + line;
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(log, logged >= 0)) {
            o.write(line.getBytes(StandardCharsets.UTF_8));
            logged = Math.max(logged, 0) + 1;
        } catch (IOException e) { save(); }
    }

    private void note(String what, Object a) { note(what, a, null); }

    /** Everything into the one file, for a backup. */
    public synchronized void settle() { if (logged > 0) save(); }

    public synchronized void save() {
        if (replaying) return;
        String was = id;
        id = Long.toString(System.currentTimeMillis(), 36) + "-" + Long.toString((long) (Math.random() * 1e9), 36);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("lang", lang);
        m.put("id", id);
        m.put("pulled", pulled);
        m.put("known", new ArrayList<>(known));
        m.put("cards", new LinkedHashMap<>(cards));
        m.put("known_add", new ArrayList<>(knownAdd));
        m.put("known_del", new ArrayList<>(knownDel));
        m.put("seen", new LinkedHashMap<>(seen));
        m.put("seen_add", new LinkedHashMap<>(seenAdd));
        m.put("mined", new ArrayList<>(mined));
        m.put("saved", new ArrayList<>(saved));
        m.put("pending", new ArrayList<>(pending));
        m.put("saved_sent", new ArrayList<>(savedSent));
        m.put("levels", new LinkedHashMap<>(levels));
        m.put("level_add", new LinkedHashMap<>(levelAdd));
        try {
            File tmp = new File(file.getPath() + ".tmp");
            Files.write(tmp.toPath(), Json.write(m).getBytes(StandardCharsets.UTF_8));
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file); }
            //noinspection ResultOfMethodCallIgnored
            log.delete();                                                    // (left behind, it would not count: it begins with the id of the file before)
            logged = -1;
        } catch (IOException e) { id = was; logged = LOG_MOST; }            // (no room left: the file before and its log still stand; the log may end in half a line, so nothing more goes into it and every change tries the whole file)
    }

    // ---------------------------------------------------------------- colour
    /** Every word counted as known (from the PC and marked here). */
    public synchronized Set<String> knownWords() {
        Set<String> out = new HashSet<>(known);
        out.addAll(knownAdd);
        out.removeAll(knownDel);
        return out;
    }

    public synchronized boolean isKnown(String w) { return (known.contains(w) || knownAdd.contains(w)) && !knownDel.contains(w); }

    /**
     * The colour state of a word: CANDS are its forms (itself in lower case and its dictionary forms), SURFACE the word as
     * written, LISTED whether a dictionary has it (unknown-looking words that no dictionary lists and are capitalised are
     * names: no colour).
     */
    public synchronized String state(Set<String> cands, String surface, boolean listed) {
        String best = null;
        for (String c : cands) {
            String s = cards.get(c);
            if (s == null) continue;
            if (s.equals("mature")) best = "k";
            else if (s.equals("young") && !"k".equals(best)) best = "y";
            else if (s.equals("new") && best == null) best = "n";
            else if (best == null) best = "c";
        }
        if (best != null) return best;
        for (String c : cands) if (isKnown(c)) return "k";
        String lv = null;                                         // your word state (the PC's keys 1-4 / x): over unknown / looked-up / saved
        for (String c : cands) { String v = level(c); if (!v.isEmpty()) { lv = v; break; } }
        if (lv == null) lv = level(surface.toLowerCase());
        if (lv.equals("x")) return "";
        if (lv.equals("4")) return "k";
        if (lv.equals("1")) return "e";
        if (lv.equals("2")) return "s";
        if (lv.equals("3")) return "y";
        if (savedWords == null) {                                 // (asked for every word of a page: looked up, not searched)
            savedWords = new HashSet<>();
            for (Map<String, Object> x : saved) savedWords.add(Json.str(x.get("word"), "").toLowerCase());
        }
        for (String c : cands) if (savedWords.contains(c)) return "s";
        for (String c : cands) if (mined.contains(c)) return "m";
        if (!listed) {
            boolean real = surface.length() > 2 && surface.codePoints().allMatch(Character::isLetter)
                    && (lang.equals("de") || surface.equals(surface.toLowerCase()));
            if (!real) return "";
        }
        for (String c : cands) if (seen.containsKey(c)) return "e";
        return "u";
    }

    // ---------------------------------------------------------------- word states (My colours on the PC: 1 Seen, 2 Suggested, 3 Learning, 4 Known, x ignore)
    /** The state of a word: "1".."4", "x" or "" (none). */
    public synchronized String level(String w) {
        if (w == null) return "";
        String v = levelAdd.get(w);
        if (v == null) v = levels.get(w);
        return v == null || v.equals("0") ? "" : v;
    }

    /** Sets the state of WORDS ("1".."4", "x", or "0" / "" = back to new); sent to the PC at the next sync. 4 also makes them known. */
    public synchronized void setLevel(Set<String> words, String v) {
        String lv = v == null || v.isEmpty() ? "0" : v;
        for (String w : words) {
            String k = w.toLowerCase();
            if (k.isEmpty()) continue;
            levelAdd.put(k, lv);
            if (lv.equals("4")) { knownAdd.add(k); knownDel.remove(k); }
            else if (!lv.equals("x") && isKnown(k) && !cards.containsKey(k)) { knownAdd.remove(k); if (known.contains(k)) knownDel.add(k); }
        }
        note("level", new ArrayList<Object>(words), lv);
    }

    public synchronized int levelCount(String v) {
        int n = 0;
        Map<String, String> all = new HashMap<>(levels);
        all.putAll(levelAdd);
        for (String x : all.values()) if (x.equals(v)) n++;
        return n;
    }

    /** Words of a state (the PC's and the phone's), for the Words page. */
    public synchronized List<String> wordsOfLevel(String v) {
        Map<String, String> all = new java.util.TreeMap<>(levels);
        all.putAll(levelAdd);
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : all.entrySet()) if (e.getValue().equals(v)) out.add(e.getKey());
        return out;
    }

    // ---------------------------------------------------------------- changes made on the phone
    public synchronized void markKnown(Set<String> words) {
        for (String w : words) { w = w.toLowerCase(); knownDel.remove(w); if (!known.contains(w)) knownAdd.add(w); }
        note("known", new ArrayList<Object>(words));
    }

    public synchronized void markUnknown(Set<String> words) {
        for (String w : words) { w = w.toLowerCase(); knownAdd.remove(w); if (known.contains(w)) knownDel.add(w); }
        note("unknown", new ArrayList<Object>(words));
    }

    public synchronized void lookedUp(String word) {
        word = word.toLowerCase();
        seen.merge(word, 1, Integer::sum);
        seenAdd.merge(word, 1, Integer::sum);
        note("seen", word);
    }

    public synchronized void saveWord(Map<String, Object> item) {
        String w = Json.str(item.get("word"), "").toLowerCase();
        saved.removeIf(x -> Json.str(x.get("word"), "").equalsIgnoreCase(w));
        saved.add(0, item);
        savedWords = null;
        note("save", item);
    }

    public synchronized void unsave(String word) { saved.removeIf(x -> Json.str(x.get("word"), "").equalsIgnoreCase(word)); savedWords = null; note("unsave", word); }

    public synchronized List<Map<String, Object>> saved() { return new ArrayList<>(saved); }

    /** Whether the word had no card before. */
    public synchronized boolean addMined(String word) { boolean fresh = mined.add(word.toLowerCase()); note("mined", word); return fresh; }

    public synchronized boolean hasNoCard(String word) { return !mined.contains(word.toLowerCase()); }

    /** Its only card was taken back. */
    public synchronized void removeMined(String word) { mined.remove(word.toLowerCase()); note("unmined", word); }

    /** A card the PC makes when you sync (video line or sentence with the word); returns its id. */
    public synchronized String addPending(Map<String, Object> card) {
        String id = Long.toString(System.currentTimeMillis(), 36) + Integer.toString((int) (Math.random() * 1296), 36);
        card.put("id", id);
        card.put("lang", lang);
        card.put("made", System.currentTimeMillis());
        addCard(card);
        return id;
    }

    private void addCard(Map<String, Object> card) {
        pending.add(card);
        mined.add(Json.str(card.get("word"), "").toLowerCase());
        note("card", card);
    }

    public synchronized List<Map<String, Object>> pending() { return new ArrayList<>(pending); }

    public synchronized void removePending(String id) { pending.removeIf(x -> id.equals(x.get("id"))); note("uncard", id); }

    public synchronized int knownCount() {
        Set<String> s = new HashSet<>(known);
        s.addAll(knownAdd);
        s.removeAll(knownDel);
        return s.size();
    }

    public synchronized long pulledAt() { return pulled; }

    public synchronized int unsentCount() { return knownAdd.size() + knownDel.size() + seenAdd.size() + pending.size() + unsentSaved().size() + levelAdd.size(); }

    /** The key the PC knows a saved word by (the same text on both sides, so a word is never held twice). */
    static String savedKey(Map<String, Object> x) {
        return "saved:" + (long) Json.num(x.get("t"), 0) + ":" + Json.str(x.get("word"), "").toLowerCase();
    }

    /** Saved words with a sentence that the PC does not hold yet (without a sentence there is nothing to make a card from). */
    private List<Map<String, Object>> unsentSaved() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> x : saved) {
            if (Json.str(x.get("sentence"), "").trim().isEmpty() || Json.str(x.get("word"), "").trim().isEmpty()) continue;
            if (!savedSent.contains(savedKey(x))) out.add(x);
        }
        return out;
    }

    // ---------------------------------------------------------------- sync
    /** What to send to the PC. */
    public synchronized Map<String, Object> outgoing() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("lang", lang);
        m.put("known_add", new ArrayList<>(knownAdd));
        m.put("known_remove", new ArrayList<>(knownDel));
        m.put("seen", new LinkedHashMap<>(seenAdd));
        m.put("cards", new ArrayList<>(pending));
        List<Object> sv = new ArrayList<>();
        for (Map<String, Object> x : unsentSaved()) {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("key", savedKey(x));
            o.put("word", x.get("word"));
            o.put("sentence", x.get("sentence"));
            o.put("source", x.get("source"));
            o.put("t", Long.toString((long) Json.num(x.get("t"), 0)));      // text: a long number must not turn into 1.7E12 on the way
            sv.add(o);
        }
        m.put("saved", sv);
        m.put("levels", new LinkedHashMap<String, Object>(levelAdd));
        return m;
    }

    /**
     * The PC took what OUT held: clear exactly that (changes made while the request ran stay for next time). RESULT says
     * per card whether the PC took it.
     */
    public synchronized void sent(Map<String, Object> out, Map<String, Object> result) {
        for (Object w : Json.arr(out.get("known_add"))) { String s = Json.str(w, ""); if (knownAdd.remove(s)) known.add(s); }
        for (Object w : Json.arr(out.get("known_remove"))) { String s = Json.str(w, ""); if (knownDel.remove(s)) known.remove(s); }
        for (Map.Entry<String, Object> e : Json.obj(out.get("seen")).entrySet()) {
            Integer left = seenAdd.get(e.getKey());
            if (left == null) continue;
            int rest = left - (int) Json.num(e.getValue(), 0);
            if (rest > 0) seenAdd.put(e.getKey(), rest); else seenAdd.remove(e.getKey());
        }
        Set<String> taken = new HashSet<>();
        for (Object c : Json.arr(result.get("cards"))) {
            Map<String, Object> cm = Json.obj(c);
            if (!"error".equals(cm.get("status"))) taken.add(Json.str(cm.get("id"), ""));
        }
        pending.removeIf(x -> taken.contains(Json.str(x.get("id"), "")));
        for (Object c : Json.arr(result.get("saved"))) {                // the PC holds these now (or held them before): not again
            Map<String, Object> cm = Json.obj(c);
            String st = Json.str(cm.get("status"), "");
            if (!"error".equals(st)) savedSent.add(Json.str(cm.get("key"), ""));
        }
        while (savedSent.size() > 3000) savedSent.remove(savedSent.iterator().next());
        if (Json.num(result.get("levels"), -1) >= 0)                       // the PC took the word states (an older Glossa: they wait)
            for (Map.Entry<String, Object> e : Json.obj(out.get("levels")).entrySet()) {
                String now = levelAdd.get(e.getKey());
                if (now != null && now.equals(Json.str(e.getValue(), ""))) {          // the PC has it: it is the PC's now (unless changed again meanwhile)
                    levelAdd.remove(e.getKey());
                    if (now.equals("0")) levels.remove(e.getKey()); else levels.put(e.getKey(), now);
                }
            }
        save();
    }

    /**
     * The PC's lists replace the PC part here; the phone's unsent changes stay on top of them, so nothing marked on either
     * side is lost.
     */
    public synchronized void pulled(Map<String, Object> pc) {
        List<Object> theirs = Json.arr(pc.get("known"));
        // An answer without a list (it is being built there, or could not be read) says nothing: what is known here stays, and the next sync brings it.
        boolean list = pc.get("known") instanceof List && !(Boolean.FALSE.equals(pc.get("has_list")) && theirs.isEmpty() && !known.isEmpty());
        if (list) known.clear();
        if (list) for (Object w : theirs) {
            String k = Json.str(w, "").toLowerCase();
            int br = k.indexOf('【');                                   // Japanese heteronyms come as 生物【せいぶつ】: the phone knows the word by its spelling
            known.add(br > 0 ? k.substring(0, br) : k);
        }
        if (list) cards.clear();
        if (list) for (Map.Entry<String, Object> e : Json.obj(pc.get("cards")).entrySet()) cards.put(e.getKey().toLowerCase(), Json.str(e.getValue(), "card"));
        Map<String, Integer> ns = pc.get("seen") instanceof Map ? new HashMap<>() : new HashMap<>(seen);
        for (Map.Entry<String, Object> e : Json.obj(pc.get("seen")).entrySet()) ns.put(e.getKey().toLowerCase(), (int) Json.num(e.getValue(), 1));
        if (pc.get("seen") instanceof Map) for (Map.Entry<String, Integer> e : seenAdd.entrySet()) ns.merge(e.getKey(), e.getValue(), Integer::sum);
        seen.clear();
        seen.putAll(ns);
        for (Object w : Json.arr(pc.get("mined"))) mined.add(Json.str(w, "").toLowerCase());
        if (pc.get("levels") instanceof Map) {
            levels.clear();
            for (Map.Entry<String, Object> e : Json.obj(pc.get("levels")).entrySet()) levels.put(e.getKey().toLowerCase(), Json.str(e.getValue(), ""));
        }
        knownAdd.removeAll(known);                 // already known there
        pulled = System.currentTimeMillis();
        save();
    }
}
