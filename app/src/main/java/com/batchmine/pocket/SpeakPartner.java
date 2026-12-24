package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.media.MediaPlayer;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.SoundTools;
import com.batchmine.pocket.core.Subs;
import com.batchmine.pocket.core.Voice;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The PC's speaking partner on the phone (24 Dec 2026): you talk about the episode or the chapter out loud. The phone records and plays; the PC writes
 * down what it heard, thinks of the answer in words you know, corrects your sentence and speaks (mine_part_speak.py). The corrections are also in the
 * PC's Words → Mistakes. Your recording is not kept on the phone.
 */
final class SpeakPartner {
    static final int MOST = 9000, LEAST = 80;                            // letters of the episode or chapter the PC takes
    interface Ear { short[] hear(java.util.function.BooleanSupplier go, Mic.Level level); }
    static Ear ear = (go, level) -> Mic.record(60, 0.8, 1.6, go, null, level);   // (another one in the tests)

    private final Activity a;
    private final String lang, text, kind, key;
    private final List<Map<String, Object>> talk = new ArrayList<>();
    private final Set<String> used = new HashSet<>();
    private List<Object> targets = new ArrayList<>();
    private final LinearLayout log;
    private final Flow words;
    private final ScrollView scroll;
    private final TextView status, mic, note;
    private final View level;
    private final EditText type;
    private volatile boolean recording;
    private boolean busy, alive = true, hands;
    private MediaPlayer mp;
    private final Dialog d;

    /** The end of a text that is too long: what was read or seen last. */
    static String cut(String s) { return s.length() <= MOST ? s : s.substring(s.length() - MOST); }

    static void open(Activity a, String lang, String title, String text, String kind, String key, Runnable closed) {
        if (App.get().pc() == null) { Ui.alert(a, "Speaking partner", "The PC listens and answers. Link it first (Settings → The PC)."); return; }
        if (text.length() < LEAST) { Ui.toast(a, "There is too little text to talk about"); return; }
        new SpeakPartner(a, lang, title, cut(text), kind, key, closed);
    }

    private SpeakPartner(Activity a, String lang, String title, String text, String kind, String key, Runnable closed) {
        this.a = a; this.lang = lang; this.text = text; this.kind = kind;
        this.key = "speak_" + lang + "_" + Integer.toHexString(key.hashCode());
        hands = App.get().prefs().getBoolean("speak_hands", true);
        for (Object o : Json.arr(PcMore.raw(this.key).get("talk"))) talk.add(new LinkedHashMap<>(Json.obj(o)));
        for (Map<String, Object> t : talk) for (Object u : Json.arr(t.get("used"))) used.add(Json.str(u, ""));
        int pad = Ui.dp(a, 16);
        LinearLayout l = Ui.col(a);
        l.setPadding(pad, 0, pad, pad);
        LinearLayout in = Ui.col(a);
        note = Ui.text(a, "", 13, Ui.DIM);
        note.setVisibility(View.GONE);
        Ui.add(in, note, 10);
        words = new Flow(a, 6);
        Ui.add(in, words, 10);
        log = Ui.col(a);
        in.addView(log);
        scroll = Ui.scroll(a, in);
        l.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        level = new View(a);
        level.setBackground(Ui.round(Ui.ACCENT, Ui.dp(a, 2)));
        level.setPivotX(0);
        level.setScaleX(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 3));
        lp.topMargin = Ui.dp(a, 6);
        l.addView(level, lp);
        status = Ui.text(a, "", 13, Ui.DIM);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 8));
        l.addView(status, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        mic = Ui.primary(a, "Speak", v -> listen());
        Ui.add(l, mic, 8);
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        type = Ui.input(a, "", "or type");
        type.setSingleLine(true);
        type.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        type.setOnEditorActionListener((v, id, e) -> { said(type.getText().toString()); return true; });
        row.addView(type, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView send = Kit.textButton(a, "Send", "Send what you typed", false, v -> said(type.getText().toString()));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.leftMargin = Ui.dp(a, 8);
        row.addView(send, sp);
        View more = Kit.iconButton(a, R.drawable.ic_pl_tune, "Settings of the speaking partner", false, v -> settings());
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mp.leftMargin = Ui.dp(a, 4);
        row.addView(more, mp);
        l.addView(row);
        d = Ui.sheet(a, "Talk about " + title, l, true);
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        d.setOnDismissListener(x -> { alive = false; recording = false; quiet(); if (closed != null) closed.run(); });
        draw();
        begin();
    }

    // ---------------------------------------------------------------- the PC
    /** Asks the PC off the screen's thread; its errors come as {"error"} too. THEN with the answer, or with null after the error was said. */
    private void ask(String path, Map<String, Object> body, int timeout, java.util.function.Consumer<Map<String, Object>> then) {
        PcLink pc = App.get().pc();
        if (pc == null) { then.accept(null); return; }
        App.get().bg(() -> {
            Map<String, Object> r = null;
            String err = "";
            try {
                r = pc.post(path, body, timeout);
                err = Json.str(r.get("error"), "");
            } catch (PcLink.Missing e) { err = "The PC needs a newer Glossa for the speaking partner."; }
            catch (IOException e) { err = MainActivity.explain(e); }
            Map<String, Object> got = err.isEmpty() ? r : null;
            String why = err;
            App.get().post(() -> { if (!alive) return; then.accept(got); if (got == null) { busy(null); status.setText(why); } });
        });
    }

    private Map<String, Object> body() { Map<String, Object> b = new LinkedHashMap<>(); b.put("lang", lang); return b; }

    private void begin() {
        Map<String, Object> b = body();
        b.put("text", text);
        busy("The PC is getting ready…");
        ask("/api/speak/info", b, 90000, r -> {
            if (r == null) return;
            busy(null);
            targets = Json.arr(r.get("targets"));
            String warn = Json.str(r.get("warning"), "");
            if (warn.isEmpty() && Json.str(r.get("who"), "").isEmpty()) warn = "The PC has no AI set up for this yet: choose one there in Settings → AI.";
            note.setText(warn);
            note.setVisibility(warn.isEmpty() ? View.GONE : View.VISIBLE);
            draw();
            if (talk.isEmpty()) turn(); else status.setText("Your turn");
        });
    }

    /** What you said goes to the PC; it corrects it and answers. */
    private void said(String s) {
        s = s.trim();
        if (s.isEmpty() || busy) return;
        type.setText("");
        Map<String, Object> me = new LinkedHashMap<>();
        me.put("role", "me"); me.put("text", s);
        talk.add(me);
        draw();
        turn();
    }

    private void turn() {
        List<Object> h = new ArrayList<>();
        for (Map<String, Object> t : talk.subList(Math.max(0, talk.size() - 12), talk.size())) { Map<String, Object> x = new LinkedHashMap<>(); x.put("role", t.get("role")); x.put("text", t.get("text")); h.add(x); }
        Map<String, Object> b = body();
        b.put("text", text); b.put("kind", kind); b.put("history", h);
        busy("Thinking…");
        ask("/api/speak/turn", b, 240000, r -> {
            if (r == null) return;
            Map<String, Object> me = talk.isEmpty() ? null : talk.get(talk.size() - 1);
            if (me != null && "me".equals(me.get("role"))) for (String k : new String[]{"corrected", "notes", "used"}) if (r.get(k) != null) me.put(k, r.get(k));
            for (Object u : Json.arr(r.get("used"))) used.add(Json.str(u, ""));
            Map<String, Object> ai = new LinkedHashMap<>();
            ai.put("role", "ai"); ai.put("text", Json.str(r.get("reply"), "")); ai.put("tr", Json.str(r.get("reply_tr"), "")); ai.put("marks", r.get("marks"));
            talk.add(ai);
            keep();
            draw();
            busy("Speaking…");
            say(Json.str(r.get("reply"), ""), 1f, () -> {
                busy(null);
                if (hands && me != null) listen(); else status.setText("Your turn");      // once you have spoken, it listens by itself
            });
        });
    }

    private void keep() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("talk", new ArrayList<Object>(talk.subList(Math.max(0, talk.size() - 40), talk.size())));
        PcMore.keep(key, m);
    }

    private void busy(String what) {
        busy = what != null;
        status.setText(what == null ? "" : what);
        mic.setEnabled(!busy);
        mic.setAlpha(busy ? 0.4f : 1f);
    }

    // ---------------------------------------------------------------- listening
    private void listen() {
        if (recording) { recording = false; return; }
        if (busy || !alive) return;
        if (!Mic.may(a, "Speak", status::setText)) return;
        quiet();
        recording = true;
        mic.setText("Done");
        status.setText("Listening… It stops when you pause");
        App.get().bg(() -> {
            short[] pcm = null;
            String err = "";
            try { pcm = ear.hear(() -> recording && alive, v -> App.get().post(() -> level.setScaleX(recording ? v : 0))); }
            catch (RuntimeException e) { err = "The microphone does not answer: another app may be using it. Close it, then try again."; }
            recording = false;
            short[] got = pcm;
            String why = err;
            String wav = got == null || got.length < Voice.SR / 3 ? "" : java.util.Base64.getEncoder().encodeToString(SoundTools.wav(got, Voice.SR));
            App.get().post(() -> {
                if (!alive) return;
                mic.setText("Speak");
                level.setScaleX(0);
                if (wav.isEmpty()) { status.setText(why.isEmpty() ? "Nothing was heard. Tap Speak and try again." : why); return; }
                busy("Writing down what you said…");
                Map<String, Object> b = body();
                b.put("audio", "data:audio/wav;base64," + wav);
                ask("/api/speak/hear", b, 180000, r -> {
                    if (r == null) return;
                    busy(null);
                    String heard = Json.str(r.get("text"), "").trim();
                    if (heard.isEmpty() || Json.num(r.get("no_speech"), 0) > 0.8 && heard.length() < 12) { status.setText("Nothing was heard. Tap Speak and try again."); return; }
                    if (App.get().prefs().getBoolean("speak_check", false)) { type.setText(heard); type.setSelection(heard.length()); status.setText("Look at what it heard, then tap Send"); }
                    else said(heard);
                });
            });
        });
    }

    // ---------------------------------------------------------------- speaking
    private void say(String s, float speed, Runnable then) {
        quiet();
        PcLink pc = App.get().pc();
        if (pc == null || s.isEmpty()) { if (then != null) then.run(); return; }
        App.get().bg(() -> {
            File f = new File(a.getCacheDir(), "speak_" + Integer.toHexString((lang + s).hashCode()) + ".ogg");
            try { if (f.length() < 200) pc.download("/api/speak/say?lang=" + PcLink.enc(lang) + "&text=" + PcLink.enc(s), f, null); }
            catch (IOException e) { android.util.Log.w("Glossa", "the partner's voice", e); }                 // no voice: the text is there
            App.get().post(() -> {
                if (!alive) return;
                try {
                    MediaPlayer p = mp = new MediaPlayer();
                    p.setDataSource(f.getPath());
                    p.setOnCompletionListener(x -> { if (mp == p) { quiet(); if (then != null) then.run(); } });
                    p.prepare();
                    if (speed != 1f) p.setPlaybackParams(p.getPlaybackParams().setSpeed(speed));
                    p.start();
                } catch (IOException | RuntimeException e) { quiet(); if (then != null) then.run(); }
            });
        });
    }

    private void quiet() { MediaPlayer p = mp; mp = null; if (p != null) { try { p.stop(); } catch (RuntimeException ignored) { } p.release(); } }

    // ---------------------------------------------------------------- the talk
    private void draw() {
        words.removeAllViews();
        if (!targets.isEmpty()) {
            TextView t = Ui.text(a, "Try to use", 12, Ui.DIM);
            t.setPadding(0, Ui.dp(a, 6), Ui.dp(a, 2), 0);
            words.addView(t);
            for (Object o : targets) {
                String w = Json.str(o, "");
                TextView c = Kit.fact(a, (used.contains(w) ? "✓ " : "") + w, used.contains(w) ? "level" : "new");
                c.setOnClickListener(v -> word(w, ""));
                words.addView(c);
            }
        }
        log.removeAllViews();
        for (Map<String, Object> t : talk) log.addView("ai".equals(t.get("role")) ? theirs(t) : mine(t));
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private LinearLayout bubble(boolean me) {
        LinearLayout b = Ui.col(a);
        b.setPadding(Ui.dp(a, 14), Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 10));
        b.setBackground(Ui.round(me ? Ui.tonal() : Ui.CARD, Ui.dp(a, 18)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.gravity = me ? Gravity.END : Gravity.START;
        p.bottomMargin = Ui.dp(a, 10);
        if (me) p.leftMargin = Ui.dp(a, 44); else p.rightMargin = Ui.dp(a, 32);
        b.setLayoutParams(p);
        return b;
    }

    private View theirs(Map<String, Object> t) {
        LinearLayout b = bubble(false);
        String s = Json.str(t.get("text"), "");
        TextView x = Ui.text(a, taps(s, Json.arr(t.get("marks"))), 18, Ui.TEXT);
        x.setMovementMethod(LinkMovementMethod.getInstance());
        b.addView(x);
        String tr = Json.str(t.get("tr"), "");
        TextView en = Ui.text(a, tr, 14, Ui.DIM);
        en.setPadding(0, Ui.dp(a, 4), 0, 0);
        en.setVisibility(View.GONE);
        b.addView(en);
        LinearLayout r = Ui.row(a);
        r.setPadding(0, Ui.dp(a, 4), 0, 0);
        r.addView(small("Again", v -> { if (!busy && !recording) say(s, 1f, null); }));
        r.addView(small("Slower", v -> { if (!busy && !recording) say(s, 0.75f, null); }));
        if (!tr.isEmpty()) r.addView(small("Translation", v -> en.setVisibility(en.getVisibility() == View.GONE ? View.VISIBLE : View.GONE)));
        b.addView(r);
        return b;
    }

    private View mine(Map<String, Object> t) {
        LinearLayout b = bubble(true);
        String s = Json.str(t.get("text"), ""), c = Json.str(t.get("corrected"), "").trim();
        b.addView(Ui.text(a, s, 17, Ui.onTonal()));
        if (!c.isEmpty() && !c.equals(s)) {
            TextView h = Ui.text(a, "Better", 12, Ui.good());
            h.setTypeface(Ui.bold());
            h.setPadding(0, Ui.dp(a, 8), 0, 0);
            b.addView(h);
            TextView x = Ui.text(a, taps(c, new ArrayList<>()), 17, Ui.onTonal());
            x.setTypeface(Ui.medium());
            x.setMovementMethod(LinkMovementMethod.getInstance());
            b.addView(x);
            b.addView(small("Hear it", v -> { if (!busy && !recording) say(c, 1f, null); }));
        }
        for (Object n : Json.arr(t.get("notes"))) { TextView x = Ui.text(a, "• " + n, 13, Ui.mix(Ui.onTonal(), Ui.tonal(), 0.25f)); x.setPadding(0, Ui.dp(a, 4), 0, 0); b.addView(x); }
        return b;
    }

    private TextView small(String s, View.OnClickListener l) {
        TextView t = Ui.text(a, s, 13, Ui.ACCENT);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(Ui.dp(a, 40));
        t.setPadding(0, 0, Ui.dp(a, 18), 0);
        t.setOnClickListener(l);
        return t;
    }

    /** A tap on a word opens its card; the words to learn are in colour, those outside your words underlined. */
    private CharSequence taps(String s, List<Object> marks) {
        SpannableStringBuilder b = new SpannableStringBuilder(s);
        for (int[] at : Subs.words(s)) {
            String k = "";
            for (Object o : marks) { List<Object> m = Json.arr(o); if (m.size() > 2 && (int) Json.num(m.get(0), -1) <= at[0] && (int) Json.num(m.get(1), -1) >= at[1]) k = Json.str(m.get(2), ""); }
            String kind = k, w = s.substring(at[0], at[1]);
            b.setSpan(new ClickableSpan() {
                @Override public void onClick(View v) { word(w, s); }
                @Override public void updateDrawState(TextPaint p) { if (kind.equals("t")) { p.setColor(Ui.ACCENT); p.setFakeBoldText(true); } p.setUnderlineText(kind.equals("o")); }
            }, at[0], at[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return b;
    }

    private void word(String w, String sentence) {
        Cards.Request r = new Cards.Request();
        r.lang = lang; r.kind = "text"; r.sentence = sentence; r.title = "Speaking partner";
        WordSheet.show(a, lang, w, r, null);
    }

    private void settings() {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 18));
        LinearLayout g = Ui.group(a);
        Ui.switchRow(g, "Listen by itself", "After each answer it is your turn at once, without a tap", hands, (b, on) -> { hands = on; App.get().prefs().edit().putBoolean("speak_hands", on).apply(); });
        Ui.switchRow(g, "Look first", "Shows what the PC heard before it is sent", App.get().prefs().getBoolean("speak_check", false), (b, on) -> App.get().prefs().edit().putBoolean("speak_check", on).apply());
        Ui.add(l, g, 14);
        Dialog[] s = new Dialog[1];
        l.addView(Ui.button(a, "Start the talk again", v -> { Ui.dismiss(s[0]); if (busy || recording) return; quiet(); talk.clear(); used.clear(); keep(); draw(); turn(); }));
        Ui.add(l, Ui.hint(a, "Which AI answers and how simple its words are is set on the PC, in its speaking partner."), 0);
        s[0] = Ui.sheet(a, "Speaking partner", l, false);
    }
}
