package com.batchmine.pocket;

import android.app.Dialog;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Dictionaries;
import com.batchmine.pocket.core.Subs;
import com.batchmine.pocket.core.WordStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Study around an episode, as on the PC (8 Dec 2026), worked out on the phone itself (offline):
 *  - Warm-up before a new episode: the few words you don't know yet that come up most in it, one card each (its line, its meanings,
 *    ▶ hear the line). ← I know it / Learning / Next.
 *  - Wrap-up at its end: the words still to mine (best line each: tap for the word card, Make card), the grammar points met
 *    (they also go to the PC's Grammar page), and a quiz (the PC's AI).
 * Settings: Player menu → Warm-up / Wrap-up: Ask, Always or Off.
 */
final class Study {
    private Study() { }

    static void register() { }

    static final String[] MODES = {"ask", "auto", "off"}, MODE_NAMES = {"Ask", "Always", "Off"};

    static String mode(String key) { return App.get().prefs().getString(key, "ask"); }

    static final class Word {
        String key, surface;
        int n;
        final List<Integer> lines = new ArrayList<>();
        Dictionaries.Result res;
    }

    /** The words of these lines you don't know yet (unknown / looked up / learning), most frequent first. Run off the main thread. */
    static List<Word> newWords(String lang, Colourer col, List<Subs.Cue> cues, int max) {
        App app = App.get();
        Map<String, Word> bySurface = new LinkedHashMap<>();
        for (int i = 0; i < cues.size(); i++) {
            String t = cues.get(i).text;
            Set<String> inLine = new LinkedHashSet<>();
            for (int[] w : Subs.words(t)) {
                String s = t.substring(w[0], w[1]);
                if (s.length() < 2) continue;
                String st = col.state(s);
                if (!st.equals("u") && !st.equals("e") && !st.equals("y") && !st.equals("s")) continue;
                inLine.add(s);
            }
            for (String s : inLine) {
                String k = s.toLowerCase();
                Word w = bySurface.get(k);
                if (w == null) { w = new Word(); w.surface = s; w.key = k; bySurface.put(k, w); }
                w.n++;
                if (w.lines.size() < 8) w.lines.add(i);
            }
        }
        List<Word> top = new ArrayList<>(bySurface.values());
        top.sort((a, b) -> b.n - a.n);
        Map<String, Word> byLemma = new LinkedHashMap<>();                 // inflected forms counted together under their dictionary form
        for (Word w : top.subList(0, Math.min(top.size(), 60))) {
            Dictionaries.Result r = app.dicts.lookup(w.surface, lang);
            String k = r.found() ? r.lemma().toLowerCase() : w.key;
            Word have = byLemma.get(k);
            if (have == null) { w.res = r; w.key = k; byLemma.put(k, w); }
            else { have.n += w.n; for (int i : w.lines) if (have.lines.size() < 8 && !have.lines.contains(i)) have.lines.add(i); }
        }
        List<Word> out = new ArrayList<>(byLemma.values());
        out.sort((a, b) -> {
            int c = Boolean.compare(b.n >= 2, a.n >= 2);
            if (c != 0) return c;
            c = Boolean.compare(b.key.length() > 3, a.key.length() > 3);
            return c != 0 ? c : b.n - a.n;
        });
        return out.subList(0, Math.min(max, out.size()));
    }

    /** The shortest of a word's lines (the clearest one for a card). */
    static int bestLine(Word w, List<Subs.Cue> cues) {
        int best = w.lines.get(0);
        for (int i : w.lines) {
            int len = cues.get(i).text.length();
            if (len >= 12 && (cues.get(best).text.length() < 12 || len < cues.get(best).text.length())) best = i;
        }
        return best;
    }

    static String meanings(Word w) {
        if (w.res == null || !w.res.found()) return "";
        List<String> g = new ArrayList<>();
        for (Dictionaries.Hit h : w.res.hits) for (String x : h.glosses) if (g.size() < 3 && !g.contains(x)) g.add(x);
        return android.text.TextUtils.join(" · ", g);
    }

    static CharSequence marked(String line, String surface) {
        android.text.SpannableString sp = new android.text.SpannableString(line);
        int i = line.toLowerCase().indexOf(surface.toLowerCase());
        if (i >= 0) {
            sp.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), i, i + surface.length(), 0);
            sp.setSpan(new android.text.style.ForegroundColorSpan(Ui.ACCENT), i, i + surface.length(), 0);
        }
        return sp;
    }

    // ---------------------------------------------------------------- warm-up
    interface Hear { void line(int i); }

    /** Before an episode: THEN runs when it is done or skipped (the video starts). */
    static void warmup(Player p, String lang, Colourer col, List<Subs.Cue> cues, String title, Hear hear, Runnable then) {
        App app = App.get();
        int n = Math.max(3, Math.min(20, app.prefs().getInt("warm_n", 8)));
        app.bg(() -> {
            List<Word> words = newWords(lang, col, cues, n);
            app.post(() -> {
                if (Ui.gone(p)) return;
                if (words.size() < 2) { then.run(); return; }
                if (mode("warmup").equals("ask")) {
                    Guide.on(Ui.dialog(p).setTitle("Warm up first?").setMessage(words.size() + " words you don't know yet come up most in this episode. A minute with them makes it easier to follow.")
                            .setPositiveButton("Warm up", (d, w) -> warmCards(p, lang, cues, title, words, hear, EPISODE, then))
                            .setNegativeButton("Just watch", (d, w) -> then.run()).setOnCancelListener(d -> then.run()).show(), "ask");
                } else warmCards(p, lang, cues, title, words, hear, EPISODE, then);
            });
        });
    }

    /** What the cards say: how often (in this …), at the end, the last button, where to look a word up later. */
    static final String[] EPISODE = {"in this episode", "Ready. The words you marked keep their colour in the subtitles.", "▶ Start watching", "tap the word in the subtitles later", "Skip the warm-up"},
            CHAPTER = {"in this chapter", "Ready. The words you marked keep their colour in the text.", "Start reading", "tap the word in the text later", "Skip, just read"};

    /** Before a chapter of a book ("Words first", as in the PC's Reader): its sentences are the lines the words are shown in. */
    static void chapter(android.app.Activity a, String lang, Colourer col, List<String> paras, String title, java.util.function.Consumer<String> say, boolean tell, Runnable then) {
        App app = App.get();
        int n = Math.max(3, Math.min(20, app.prefs().getInt("warm_n", 8)));
        app.bg(() -> {
            List<Subs.Cue> cues = sentences(paras);
            List<Word> words = newWords(lang, col, cues, n);
            app.post(() -> {
                if (Ui.gone(a)) return;
                if (words.size() < 2) { if (tell) Ui.toast(a, "Nearly nothing new in this chapter: just read"); then.run(); return; }
                warmCards(a, lang, cues, title, words, i -> say.accept(cues.get(i).text), CHAPTER, then);
            });
        });
    }

    static List<Subs.Cue> sentences(List<String> paras) {
        List<Subs.Cue> out = new ArrayList<>();
        for (String p : paras) for (String x : p.split("(?<=[.!?…。！？])\\s*")) if (!x.trim().isEmpty()) out.add(new Subs.Cue(0, 0, x.trim()));
        return out;
    }

    private static void warmCards(android.app.Activity p, String lang, List<Subs.Cue> cues, String title, List<Word> words, Hear hear, String[] say, Runnable then) {
        WordStore ws = App.get().store(lang);
        LinearLayout box = Ui.col(p);
        int pad = Ui.dp(p, 18);
        box.setPadding(pad, 0, pad, pad);
        Dialog[] d = new Dialog[1];
        int[] k = {0};
        boolean[] closed = {false};
        Runnable[] draw = new Runnable[1];
        Runnable end = () -> { if (closed[0]) return; closed[0] = true; Ui.dismiss(d[0]); then.run(); };
        draw[0] = () -> {
            box.removeAllViews();
            if (k[0] >= words.size()) {
                Ui.add(box, Ui.text(p, say[1], 16, Ui.TEXT), 14);
                box.addView(Ui.primary(p, say[2], v -> end.run()));
                return;
            }
            Word w = words.get(k[0]);
            int li = bestLine(w, cues);
            StringBuilder dots = new StringBuilder();
            for (int i = 0; i < words.size(); i++) dots.append(i < k[0] ? "●" : i == k[0] ? "◉" : "○");
            Ui.add(box, Ui.text(p, dots + "   " + (k[0] + 1) + " / " + words.size(), 13, Ui.DIM), 10);
            TextView head = Ui.text(p, w.res != null && w.res.found() ? w.res.lemma() : w.surface, 26, Ui.TEXT);
            head.setTypeface(Ui.bold());
            box.addView(head);
            Ui.add(box, Ui.text(p, w.n + "× " + say[0], 13, Ui.DIM), 10);
            Ui.add(box, Ui.text(p, marked(cues.get(li).text.replace('\n', ' '), w.surface), 18, Ui.TEXT), 10);
            String m = meanings(w);
            Ui.add(box, Ui.text(p, m.isEmpty() ? "(not in your dictionaries: " + say[3] + ")" : m, 15, Ui.DIM), 14);
            Flow acts = new Flow(p, 8);
            acts.addView(Kit.textButton(p, "▶ Hear", "Hear the line", false, v -> hear.line(li)));
            acts.addView(Kit.textButton(p, "← I know it", "Add to your known words", false, v -> {
                ws.markKnown(new LinkedHashSet<>(java.util.Arrays.asList(w.key, w.surface.toLowerCase())));
                k[0]++; draw[0].run();
            }));
            acts.addView(Kit.textButton(p, "Learning", "Word state 3 Learning (coloured as learning, synced with the PC)", false, v -> {
                ws.setLevel(new LinkedHashSet<>(java.util.Arrays.asList(w.key, w.surface.toLowerCase())), "3");
                k[0]++; draw[0].run();
            }));
            acts.addView(Kit.textButton(p, "Next →", "Next word", true, v -> { k[0]++; draw[0].run(); }));
            box.addView(acts);
            Ui.add(box, Ui.flat(p, say[4], v -> end.run()), 10);
        };
        draw[0].run();
        d[0] = Ui.sheet(p, (say == CHAPTER ? "Words first" : "Warm-up") + (title.isEmpty() ? "" : " · " + title), Ui.scroll(p, box), false);
        d[0].setOnDismissListener(x -> end.run());
    }

    // ---------------------------------------------------------------- wrap-up
    interface CardFor { com.batchmine.pocket.Cards.Request at(int line); }

    /** At the end of an episode: words to mine, grammar met, a quiz. THEN runs when it is closed (the next episode may start). */
    static void wrapup(Player p, String lang, Colourer col, List<Subs.Cue> cues, String title, CardFor card, Runnable then) {
        App app = App.get();
        app.bg(() -> {
            List<Word> words = newWords(lang, col, cues, 12);
            List<Grammar.Point> gram = new ArrayList<>();
            Map<String, Boolean> seen = new HashMap<>();
            for (Subs.Cue c : cues) for (Grammar.Point g : Grammar.in(lang, c.text)) if (seen.put(g.id, true) == null) gram.add(g);
            app.post(() -> {
                if (Ui.gone(p)) return;
                if (words.isEmpty() && gram.isEmpty()) { then.run(); return; }
                if (mode("wrapup").equals("ask")) {
                    Guide.on(Ui.dialog(p).setTitle("Wrap up this episode?").setMessage((words.isEmpty() ? "" : words.size() + " words to mine") + (words.isEmpty() || gram.isEmpty() ? "" : ", ") + (gram.isEmpty() ? "" : gram.size() + " grammar points") + (app.pc() != null ? ", and a quiz." : "."))
                            .setPositiveButton("Wrap up", (d, w) -> wrapSheet(p, lang, cues, title, words, gram, card, then))
                            .setNegativeButton("Skip", (d, w) -> then.run()).setOnCancelListener(d -> then.run()).show(), "ask");
                } else wrapSheet(p, lang, cues, title, words, gram, card, then);
            });
        });
    }

    private static void wrapSheet(Player p, String lang, List<Subs.Cue> cues, String title, List<Word> words, List<Grammar.Point> gram, CardFor card, Runnable then) {
        LinearLayout l = Ui.col(p);
        l.setPadding(Ui.dp(p, 14), 0, Ui.dp(p, 14), Ui.dp(p, 16));
        if (!words.isEmpty()) {
            Ui.add(l, Kit.sectionHead(p, "Words to mine", null, null), 4);
            Ui.add(l, Ui.hint(p, "The words you don't know yet that came up most, each with its clearest line. Tap one for its card."), 6);
            for (Word w : words) {
                int li = bestLine(w, cues);
                String m = meanings(w);
                LinearLayout it = Ui.item(p, (w.res != null && w.res.found() ? w.res.lemma() : w.surface) + "  ·  " + w.n + "×",
                        marked(cues.get(li).text.replace('\n', ' '), w.surface), v -> WordSheet.show(p, lang, w.surface, card.at(li), null));
                if (!m.isEmpty()) it.addView(Ui.text(p, m, 13, Ui.DIM));
                Ui.add(l, it, 6);
            }
        }
        if (!gram.isEmpty()) {
            Ui.add(l, Kit.sectionHead(p, "Grammar in this episode", null, null), 4);
            Flow f = new Flow(p, 6);
            for (Grammar.Point g : gram) {
                TextView c = Kit.fact(p, g.name + (g.level.isEmpty() ? "" : " · " + g.level), Grammar.status(lang, g).equals("learning") ? "new" : "level");
                c.setOnClickListener(v -> Grammar.detail(p, lang, g, null));
                f.addView(c);
            }
            Ui.add(l, f, 12);
        }
        if (App.get().pc() != null) {
            List<Map<String, Object>> qw = new ArrayList<>();
            for (Word w : words) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("word", w.res != null && w.res.found() ? w.res.lemma() : w.surface);
                m.put("sentence", cues.get(bestLine(w, cues)).text.replace('\n', ' '));
                qw.add(m);
            }
            Ui.add(l, Kit.actionCard(p, "Quiz me ✨", "A short quiz on this episode's words, written by the AI on the PC.", null, v -> Ai.quiz(p, lang, qw.isEmpty() ? null : qw)), 8);
        }
        if (App.get().pc() != null) Ui.add(l, Kit.actionCard(p, "Talk about it", "Out loud, with the AI on the PC: it asks, you answer, it corrects you.", null, v -> p.talk()), 8);
        Dialog d = Ui.sheet(p, "Wrap-up" + (title.isEmpty() ? "" : " · " + title), Ui.scroll(p, l), true);
        d.setOnDismissListener(x -> then.run());
    }
}
