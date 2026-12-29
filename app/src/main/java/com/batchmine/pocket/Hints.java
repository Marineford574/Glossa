package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Memory hints (25 Dec 2026): for a word you have missed three times, a short aid to remember it by, written by the PC's AI or by yourself. It is
 * asked for once and kept on the phone; from then on it stands under the answer of the card, and in the word card.
 */
final class Hints {
    private Hints() { }

    static final int ENOUGH = 3;

    private static String key(String lang, String word) { return "hint_" + lang + "_" + word.trim().toLowerCase(Locale.ROOT); }
    private static String missKey(String lang, String word) { return "miss_" + lang + "_" + word.trim().toLowerCase(Locale.ROOT); }

    /** The hint kept for WORD, or "". */
    static String of(String lang, String word) { return word.trim().isEmpty() ? "" : App.get().prefs().getString(key(lang, word), ""); }

    static void keep(String lang, String word, String text) {
        if (text.trim().isEmpty()) App.get().prefs().edit().remove(key(lang, word)).apply();
        else App.get().prefs().edit().putString(key(lang, word), text.trim()).apply();
    }

    /** "Again" was pressed for WORD. */
    static void missed(String lang, String word) {
        if (!word.trim().isEmpty()) App.get().prefs().edit().putInt(missKey(lang, word), App.get().prefs().getInt(missKey(lang, word), 0) + 1).apply();
    }

    /** Missed three times: in Glossa, or forgotten as often after it was learned (Anki counts those). Off the screen's thread. */
    static boolean hard(Activity a, AnkiDroid.Turn t, String lang) {
        if (t.about == null) return false;
        String w = CardParts.word(t.about, lang);
        if (w.isEmpty()) return false;
        if (App.get().prefs().getInt(missKey(lang, w), 0) >= ENOUGH) return true;
        try { return AnkiDroid.search(a, "nid:" + t.note + " prop:lapses>=" + ENOUGH).contains(t.note); } catch (IOException | RuntimeException e) { return false; }
    }

    /** The hint of WORD in a sheet; the PC's AI writes one when there is none yet. CHANGED: it was written, changed or taken off. */
    static void show(Activity a, String lang, String word, String sentence, Runnable changed) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 20), 0, Ui.dp(a, 20), Ui.dp(a, 20));
        TextView t = Ui.text(a, "", 18, Ui.TEXT);
        t.setTextIsSelectable(true);
        t.setLineSpacing(0, 1.2f);
        Ui.add(l, t, 6);
        TextView who = Ui.hint(a, "");
        Ui.add(l, who, 8);
        Flow bs = new Flow(a, 8);
        Dialog[] d = {null};
        Runnable[] draw = {null};
        int[] asked = {0};
        Runnable ask = () -> {
            if (!AiLink.can()) { t.setText("The AI writes it: " + AiLink.NOBODY.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + AiLink.NOBODY.substring(1) + " You can also write one yourself."); draw[0].run(); return; }
            int my = ++asked[0];
            t.setText("Asking the AI…");
            who.setText("");
            App.get().bg(() -> {
                String out = "", by = "", no = "";
                try {
                    Map<String, Object> b = new LinkedHashMap<>();
                    b.put("lang", lang); b.put("word", word); b.put("sentence", sentence);
                    Map<String, Object> r = AiLink.post("/api/leech/mnemonic", b, 90000);
                    if (r.get("error") != null) no = Json.str(r.get("error"), "The AI did not answer");
                    out = Json.str(r.get("text"), "").replace("**", "").trim();
                    by = Json.str(r.get("who"), "");
                } catch (IOException e) { no = MainActivity.explain(e); }
                if (out.isEmpty() && no.isEmpty()) no = "The AI did not answer";
                String text = out, from = by, why = no;
                App.get().post(() -> {
                    if (my != asked[0]) return;
                    if (why.isEmpty()) keep(lang, word, text);                              // also when the sheet was closed meanwhile
                    if (Ui.gone(a)) return;
                    if (why.isEmpty() && changed != null) changed.run();
                    if (!d[0].isShowing()) return;
                    draw[0].run();
                    if (why.isEmpty()) who.setText(from.isEmpty() ? "" : "Written by " + from); else t.setText(why);
                });
            });
        };
        draw[0] = () -> {
            String now = of(lang, word);
            if (!now.isEmpty()) t.setText(now);
            bs.removeAllViews();
            if (AiLink.can()) bs.addView(Kit.textButton(a, now.isEmpty() ? "Ask again" : "Another one", "Ask the AI for another one", false, v -> ask.run()));
            bs.addView(Kit.textButton(a, now.isEmpty() ? "Write my own" : "Change it", "Write it yourself", false, v -> Note.ask(a, lang, word, of(lang, word), s -> {
                asked[0]++;
                keep(lang, word, s);
                if (changed != null) changed.run();
                if (s.isEmpty()) Ui.dismiss(d[0]); else { who.setText(""); draw[0].run(); }
            })));
        };
        Ui.add(l, bs, 12);
        d[0] = Ui.sheet(a, "To remember “" + word + "”", Ui.scroll(a, l), false);
        draw[0].run();
        if (of(lang, word).isEmpty()) ask.run();
    }

    /** The hint as a line to tap. */
    static TextView line(Activity a, String text, Runnable tap) {
        TextView t = Ui.text(a, "💡 " + text.replaceAll("\\s*\\n+\\s*", "\n"), 14, Ui.TEXT);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 10));
        t.setBackground(Ui.press(Ui.mix(Ui.BG, 0xFFE0B83C, 0.16f), 0, Ui.dp(a, 12)));
        t.setMaxLines(6);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setContentDescription("Your hint: " + text + ". Tap to change it");
        t.setOnClickListener(v -> tap.run());
        return t;
    }
}
