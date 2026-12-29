package com.batchmine.pocket;

import android.app.Activity;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.batchmine.pocket.core.ClaudeApi;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Why;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Who answers the AI's questions (29 Dec 2026): the PC while it answers; when it is off, or none is linked, Claude directly, with the same key.
 * What that costs is kept here and told to the PC at the next sync, so the monthly limit there (Settings → AI) holds for both. The key is in the
 * app's own folder that is left out of every backup.
 */
final class AiLink {
    private AiLink() { }

    private static final String USE = "ai_use";
    private static final long REST = 120000;
    private static volatile long gone;                                                    // the PC did not answer then: Claude is asked at once for a while

    // ---------------------------------------------------------------- the key and what came with it
    private static File file() { return new File(App.get().getNoBackupFilesDir(), "claude.json"); }

    private static synchronized Map<String, Object> set() {
        try { return Json.obj(Json.parse(new String(Files.readAllBytes(file().toPath()), StandardCharsets.UTF_8))); }
        catch (IOException | RuntimeException e) { return new LinkedHashMap<>(); }
    }

    /** What the PC says (its key only when it was asked for one) laid over what is here. */
    private static synchronized void put(Map<String, Object> more) {
        Map<String, Object> m = new LinkedHashMap<>(set());
        m.putAll(more);
        try { Files.write(file().toPath(), Json.write(m).getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { App.get().report("The key was not kept", e); }
    }

    private static void key(String k) { Map<String, Object> m = new LinkedHashMap<>(); m.put("key", k); put(m); }

    static boolean own() { return !Json.str(set().get("key"), "").isEmpty(); }

    /** Someone is there to be asked. */
    static boolean can() { return App.get().pc() != null || own(); }

    static final String NOBODY = "Link the PC first, or give the phone a Claude key (both in Settings).";

    static String state() {
        String k = Json.str(set().get("key"), "");
        return k.isEmpty() ? "no key yet" : "…" + k.substring(Math.max(0, k.length() - 4)) + " · " + Json.str(set().get("model"), ClaudeApi.MODEL);
    }

    /** What went to Claude this month, and the limit. */
    static String spent() {
        Map<String, Object> s = set();
        double cap = Json.num(s.get("cap"), 0);
        return String.format(Locale.US, "$%.2f", spent(s)) + (cap > 0 ? String.format(Locale.US, " of $%.2f this month", cap) : " this month, no limit set");
    }

    private static double spent(Map<String, Object> s) {
        String month = day().substring(0, 7);
        List<Object> pr = Json.arr(s.get("price"));
        double usd = month.equals(s.get("month")) ? Json.num(s.get("spent"), 0) : 0, in = pr.size() == 2 ? Json.num(pr.get(0), 0) : 0.1, out = pr.size() == 2 ? Json.num(pr.get(1), 0) : 0.5;
        for (Object o : uses()) { Map<String, Object> x = Json.obj(o); if (Json.str(x.get("day"), "").startsWith(month)) usd += (Json.num(x.get("in"), 0) * in + Json.num(x.get("out"), 0) * out) / 1e6; }
        return usd;
    }

    private static String day() { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()); }

    private static List<Object> uses() {
        try { return Json.arr(Json.parse(App.get().prefs().getString(USE, "[]"))); } catch (RuntimeException e) { return new ArrayList<>(); }
    }

    private static synchronized void used(String feat, String model, long in, long out) {
        Map<String, Object> x = new LinkedHashMap<>();
        x.put("id", UUID.randomUUID().toString()); x.put("day", day()); x.put("feat", feat); x.put("model", model); x.put("in", (double) in); x.put("out", (double) out);
        List<Object> l = new ArrayList<>(uses());
        l.add(x);
        App.get().prefs().edit().putString(USE, Json.write(l)).apply();
    }

    /** With the sync: what was asked meanwhile goes to the PC, the limit and the model come back. */
    static void sync(PcLink pc) throws IOException {
        List<Object> l = uses();
        if (!own() && l.isEmpty()) return;
        List<Object> part = l.subList(0, Math.min(1000, l.size()));
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("items", part);
        Map<String, Object> r;
        try { r = pc.post("/api/pocket/ai_use", b, 30000); } catch (PcLink.Missing e) { return; }
        r.remove("key");
        synchronized (AiLink.class) {
            put(r);
            List<Object> now = uses();                                                     // questions of these seconds stay for the next time
            App.get().prefs().edit().putString(USE, Json.write(new ArrayList<>(now.subList(Math.min(part.size(), now.size()), now.size())))).apply();
        }
    }

    // ---------------------------------------------------------------- the settings
    static void ask(Activity a, Runnable done) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), 0);
        l.addView(Ui.hint(a, "From console.anthropic.com → API keys (it starts with sk-ant-). What you ask is paid with it."));
        EditText key = Ui.input(a, "", own() ? "a new key (empty: keep the one there)" : "key");
        key.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Ui.add(l, key, 8);
        Ui.dialog(a).setTitle("Claude").setView(l).setPositiveButton("Save", (d, w) -> {
            String k = ClaudeApi.cleanKey(key.getText().toString());
            if (k == null) { Ui.alert(a, "That is not a Claude key", "It starts with sk-ant- and is one long word."); return; }
            if (!k.isEmpty()) key(k);
            if (done != null) done.run();
        }).setNeutralButton("Remove", (d, w) -> { key(""); if (done != null) done.run(); }).setNegativeButton("Cancel", null).show();
    }

    /** The key of the PC's Settings → AI, copied here (only when you tap it). */
    static void fromPc(Activity a, Runnable done) {
        PcLink pc = App.get().pc();
        if (pc == null) { Ui.toast(a, "Link the PC first (Settings → The PC)"); return; }
        App.get().bg(() -> {
            try {
                Map<String, Object> r = pc.post("/api/pocket/ai_key", new LinkedHashMap<>(), 15000);
                String k = Json.str(r.get("key"), "").trim();
                r.remove("key");
                if (!k.isEmpty()) { r.put("key", k); put(r); }
                App.get().post(() -> { if (k.isEmpty()) Ui.alert(a, "No key on the PC", "Its Settings → AI has no Claude key."); else Ui.toast(a, "The key is here now"); if (done != null) done.run(); });
            } catch (IOException e) { App.get().post(() -> Ui.alert(a, "Could not ask the PC", MainActivity.explain(e))); }
        });
    }

    // ---------------------------------------------------------------- the questions
    static void forgetForTest() { gone = 0; }

    /** The PC was not there at all; an answer that only took too long may be paid for already, so it is not asked for again. */
    private static boolean off(IOException e) {
        if (e instanceof java.net.SocketTimeoutException) return String.valueOf(e.getMessage()).toLowerCase(Locale.ROOT).contains("connect");
        return e instanceof java.net.ConnectException || e instanceof java.net.NoRouteToHostException || e instanceof java.net.UnknownHostException;
    }

    /** The PC's answer to PATH; when it is off, Claude's in the same form. */
    static Map<String, Object> post(String path, Map<String, Object> b, int timeout) throws IOException {
        PcLink pc = App.get().pc();
        boolean own = own() && KNOWN.containsKey(path);
        if (pc == null && !own) throw new IOException(own() ? "Only the PC can do this: link it in Settings." : NOBODY);
        if (pc != null && !(own && System.currentTimeMillis() < gone)) try {
            Map<String, Object> r = pc.post(path, b, timeout);
            gone = 0;
            return r;
        } catch (IOException e) {
            if (!off(e)) throw e;
            if (!own) throw KNOWN.containsKey(path) ? new IOException(Why.PC_GONE + " With a Claude key in Settings the phone can ask by itself.", e) : e;
            gone = System.currentTimeMillis() + REST;
        }
        return KNOWN.get(path).say(b);
    }

    private interface Way { Map<String, Object> say(Map<String, Object> b) throws IOException; }

    private static final Map<String, Way> KNOWN = new LinkedHashMap<>();
    static {
        KNOWN.put("/api/ai/define", AiLink::define);
        KNOWN.put("/api/ai/translate", AiLink::translate);
        KNOWN.put("/api/aimean/word", AiLink::few);
        KNOWN.put("/api/pocket/ai", AiLink::study);
        KNOWN.put("/api/leech/mnemonic", AiLink::hint);
        KNOWN.put("/api/grammar/why", AiLink::why);
        KNOWN.put("/api/grammar/write/check", b -> corrected(b, s(b, "answer"), s(b, "task")));
        KNOWN.put("/api/speak/turn", AiLink::free);
    }

    private static String s(Map<String, Object> b, String k) { return Json.str(b.get(k), "").trim(); }

    private static String claude(String feat, String system, String user, int max) throws IOException {
        Map<String, Object> s = set();
        double cap = Json.num(s.get("cap"), 0);
        if (cap > 0 && spent(s) >= cap) throw new IOException(String.format(Locale.US, "The monthly limit for Claude is reached ($%.2f). You can change it on the PC: Settings → AI.", cap));
        return ClaudeApi.ask(Json.str(s.get("key"), ""), Json.str(s.get("model"), ClaudeApi.MODEL), extra(s), (int) Json.num(s.get("room"), 0), system, user, max, (m, in, out) -> used(feat, m, in, out)).text;
    }

    /** What the model needs in a request; the PC says it, and for the one used without a PC it is known. */
    private static Map<String, Object> extra(Map<String, Object> s) {
        if (s.containsKey("model")) return Json.obj(s.get("extra"));
        Map<String, Object> t = new LinkedHashMap<>(), x = new LinkedHashMap<>();
        t.put("type", "disabled"); x.put("thinking", t);
        return x;
    }

    /** The language the answers are in, as set on the PC. */
    private static String out(String lang) {
        Map<String, Object> s = set();
        return Json.str(Json.obj(s.get("outs")).get(lang), Json.str(s.get("out"), "English"));
    }

    private static Map<String, Object> text(String t) { Map<String, Object> r = new LinkedHashMap<>(); r.put("text", t); r.put("who", "Claude"); return r; }

    private static Map<String, Object> define(Map<String, Object> b) throws IOException {
        String l = Lang.name(s(b, "lang")), o = Json.bool(set().get("own"), false) ? l : out(s(b, "lang"));
        return text(claude("Word meanings", "You are a dictionary for people who learn " + l + ". Explain in " + o + " what the given word means, as a dictionary for native speakers would: the core meaning, one plain sentence of about 15 words. "
                + "Do not repeat the word, do not only name its translation, and write nothing else.", "Word: " + s(b, "word") + "\nIt stands in: " + s(b, "sentence"), 200));
    }

    private static Map<String, Object> translate(Map<String, Object> b) throws IOException {
        String t = s(b, "text").isEmpty() ? s(b, "sentence") : s(b, "text");
        return text(claude("Line translation", "Translate the " + Lang.name(s(b, "lang")) + " text into natural " + out(s(b, "lang")) + ". Write only the translation.", t, 300 + t.length()));
    }

    private static Map<String, Object> few(Map<String, Object> b) throws IOException {
        String l = Lang.name(s(b, "lang")), o = Json.bool(set().get("own"), false) ? l : out(s(b, "lang")), w = s(b, "word"), ask = "Sentence: " + s(b, "sentence") + "\nWord: " + s(b, "surface") + "\nIts dictionary form: " + w;
        List<Object> senses = Json.arr(b.get("senses"));
        Map<String, Object> r;
        if (!senses.isEmpty()) {
            StringBuilder q = new StringBuilder(ask).append("\nMeanings:");
            for (int k = 0; k < senses.size() && k < 14; k++) { String x = String.valueOf(senses.get(k)).replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim(); q.append('\n').append(k + 1).append(". ").append(x, 0, Math.min(160, x.length())); }
            r = ClaudeApi.object(claude("Word meanings", "You help someone who learns " + l + ". Say what a word means in one sentence. Answer only with JSON: {\"pick\": the number of the listed meaning that fits the sentence, 0 for none, "
                    + "\"here\": \"what it means in this sentence, 1 to 6 words of " + o + "\", \"note\": \"only for a set phrase or an unusual use: what it is, at most 15 words of " + o + ", else empty\"}", q.toString(), 200));
            r.put("mode", "here");
            double p = Json.num(r.get("pick"), 0);
            r.put("pick", p >= 1 && p <= senses.size() ? p : 0.0);
        } else {
            r = ClaudeApi.object(claude("Word meanings", "You help someone who learns " + l + ". Their dictionaries do not have a word of a sentence. Say what it is. Answer only with JSON: {\"lemma\": \"its dictionary form, spelled correctly\", "
                    + "\"kind\": one of \"word\", \"typo\", \"split\" (words run together or cut apart), \"name\", \"slang\", \"dialect\", \"foreign\", \"rare\", \"here\": \"what it means in this sentence, 1 to 6 words of " + o
                    + "\", \"note\": \"what form it is or what went wrong, at most 20 words of " + o + "\"}", ask, 250));
            r.put("mode", "form");
            r.put("card_ok", Json.str(r.get("lemma"), "").isEmpty() || Json.str(r.get("lemma"), "").equalsIgnoreCase(w));
            r.remove("lemma_found"); r.remove("spelling_found");
            if ("name".equals(r.get("kind")) || "foreign".equals(r.get("kind"))) r.put("here", "");
        }
        return r;
    }

    private static Map<String, Object> study(Map<String, Object> b) throws IOException {
        String kind = s(b, "kind"), l = Lang.name(s(b, "lang")), o = out(s(b, "lang")), t = s(b, "text"), w = s(b, "word");
        if (kind.equals("quiz")) return quiz(b, l, o);
        if (kind.equals("grammar")) return text(claude("Word study helpers", "You teach " + l + " to someone who reads " + o + ". Explain the grammar of the sentence in " + o + ": each construction (tense, mood, cases, word order, idioms) and what it does here. "
                + "At most 6 short points, plain text, no introduction.", t, 600));
        if (kind.equals("simplify")) return text(claude("Word study helpers", "Say the " + l + " sentence in easier " + l + ": short, common words, simple grammar, the same meaning. Then on a new line its " + o + " translation in brackets. Nothing else.", t, 300));
        if (kind.equals("examples")) return text(claude("Word study helpers", "Write 3 short natural " + l + " sentences with the given word, each in another situation and easy to follow, one per line, each followed by its " + o + " translation in brackets. Nothing else.",
                "Word: " + w + (t.isEmpty() ? "" : "\nMet in: " + t), 500));
        if (kind.equals("check")) return text(claude("Word study helpers", "You check a flashcard for someone who learns " + l + ". Does its definition fit what the word means in the sentence? First line: Fits, Partly or Does not fit. Then in " + o
                + " one or two short sentences: the meaning here, and a better short definition when it does not fit.", "Word: " + w + "\nSentence: " + t + "\nDefinition: " + s(b, "mine"), 300));
        if (kind.equals("summary")) return text(claude("Summaries", "You help someone who learns " + l + " before they read a chapter. Write in " + o + ": a summary of 4 to 6 sentences" + (Json.bool(b.get("spoil"), false) ? "" : " that does not give away the ending")
                + ", then the line “Words to know:” and up to 8 " + l + " words of the text that matter for following it, one per line as “word – meaning”. No introduction.", t, 700));
        throw new IOException("Only the PC can do this.");
    }

    private static Map<String, Object> quiz(Map<String, Object> b, String l, String o) throws IOException {
        StringBuilder q = new StringBuilder();
        List<Object> ws = Json.arr(b.get("words"));
        if (ws.isEmpty()) ws = Ai.saved(s(b, "lang"));
        for (int k = 0; k < ws.size() && k < 8; k++) q.append("- ").append(s(Json.obj(ws.get(k)), "word")).append("  (met in: ").append(s(Json.obj(ws.get(k)), "sentence")).append(")\n");
        if (q.length() == 0) throw new IOException("There are no saved words to make a quiz of. Save some first.");
        Map<String, Object> r = ClaudeApi.object(claude("AI quiz", "Write a quiz for someone who learns " + l + " and reads " + o + ". For each word one question: a new short " + l + " sentence with ____ in place of the word, and four " + l
                + " options: the word in the form that fits, and three wrong words of the same kind. Answer only with JSON: {\"questions\": [{\"sentence\": \"…\", \"options\": [\"…\", \"…\", \"…\", \"…\"], \"answer\": the place of the right option, from 0, "
                + "\"word\": \"…\", \"translation\": \"the sentence in " + o + "\"}]}", q.toString(), 1800));
        List<Object> good = new ArrayList<>();
        for (Object x : Json.arr(r.get("questions"))) { int n = Json.arr(Json.obj(x).get("options")).size(); double at = Json.num(Json.obj(x).get("answer"), -1); if (n > 1 && at >= 0 && at < n && !s(Json.obj(x), "sentence").isEmpty()) good.add(x); }
        if (good.isEmpty()) throw new IOException("Claude's answer was not a quiz. Try again.");
        r.put("questions", good); r.put("who", "Claude");
        return r;
    }

    private static Map<String, Object> hint(Map<String, Object> b) throws IOException {
        return text(claude("Word study helpers", "Someone keeps forgetting a " + Lang.name(s(b, "lang")) + " word. Write one short, vivid memory aid for it in English (a sound-alike picture, a link to a related word, or a tiny story), at most two sentences. "
                + "Then on a new line what the word means, in a few words. Nothing else.", "Word: " + s(b, "word") + "\nSentence: " + s(b, "sentence"), 250));
    }

    private static Map<String, Object> why(Map<String, Object> b) throws IOException {
        String text = s(b, "text");
        List<Object> gaps = Json.arr(b.get("gaps"));
        for (int k = Math.min(4, gaps.size()) - 1; k >= 0; k--) {
            List<Object> g = Json.arr(gaps.get(k));
            int x = g.size() == 2 ? (int) Json.num(g.get(0), -1) : -1, y = g.size() == 2 ? (int) Json.num(g.get(1), -1) : -1;
            if (x >= 0 && x <= y && y <= text.length()) text = text.substring(0, x) + "____" + text.substring(y);
        }
        return ClaudeApi.object(claude("Grammar", "You teach " + Lang.name(s(b, "lang")) + ". A learner got a grammar exercise wrong. Tell them (“you”) in one or two short sentences of " + out(s(b, "lang")) + ", at most 40 words, why their answer does not work here: "
                + "what it is, and what in this sentence asks for the other one. Do not praise and do not repeat the general rule. If their answer is just as right here, say so. Answer only with JSON: {\"why\": \"…\", \"also_right\": true or false}",
                "Exercise: " + text + (s(b, "point").isEmpty() ? "" : "\nIt practises: " + s(b, "point")) + (s(b, "verb").isEmpty() ? "" : "\nVerb: " + s(b, "verb")) + "\nRight: " + list(b.get("want")) + "\nThe learner's answer: " + list(b.get("answer")), 250));
    }

    private static String list(Object o) {
        List<String> l = new ArrayList<>();
        for (Object x : Json.arr(o)) l.add(String.valueOf(x));
        return l.isEmpty() && o != null && !(o instanceof List) ? String.valueOf(o) : String.join(" … ", l);
    }

    private static Map<String, Object> free(Map<String, Object> b) throws IOException {
        String mine = "", task = "";
        for (Object o : Json.arr(b.get("history"))) if ("me".equals(Json.obj(o).get("role"))) mine = s(Json.obj(o), "text"); else task = s(Json.obj(o), "text");
        return corrected(b, mine, task);
    }

    private static Map<String, Object> corrected(Map<String, Object> b, String mine, String task) throws IOException {
        String l = Lang.name(s(b, "lang")), o = out(s(b, "lang"));
        Map<String, Object> r = ClaudeApi.object(claude("Writing", "You teach " + l + ". Correct every mistake in what the learner wrote, also small ones; keep their meaning and their style, and change nothing that is right. Answer only with JSON: "
                + "{\"corrected\": \"the whole text, corrected; the same text when nothing is wrong\", \"notes\": [\"what was wrong and why, one short sentence of " + o + " for each mistake, at most 5\"], "
                + "\"used\": true when they did what the task asks, else false, \"reply\": \"one or two friendly sentences of simple " + l + " about what they say, with a question\"}", "Task: " + task + "\n\nThe learner wrote:\n" + mine, 800 + 2 * mine.length()));
        if (s(r, "corrected").isEmpty()) throw new IOException("Claude's answer could not be read. Try again.");
        return r;
    }
}
