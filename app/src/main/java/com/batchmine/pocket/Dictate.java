package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.os.LocaleList;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StrikethroughSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Dictation;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.SoundTools;
import com.batchmine.pocket.core.Subs;
import com.batchmine.pocket.core.Voice;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Dictation (24 Dec 2026): a line of the video plays, you type it or say it, and see word by word what you heard right. It is worked out on the
 * phone. What you say is written down by the phone's own speech recognition, or by the PC when the phone has none.
 */
final class Dictate {
    /** Writes down what is said. */
    interface Ears {
        /** Listens until you pause: TEXT gets the words so far and, with true, all of them; SAY what is wrong. */
        void listen(Activity a, String lang, BiFunction<String, Boolean, Void> text, Consumer<String> say);
        void stop();
    }

    static java.util.function.Supplier<Ears> ears = () -> SpeechRecognizer.isRecognitionAvailable(App.get()) ? new Phone() : App.get().pc() != null ? new Pc() : null;      // (another one in the tests)
    static final int[] LONG = {8, 14, 30};

    private final Activity a;
    private final String lang;
    private final Chorus.From from;
    private final Chorus.Late late;
    private final List<Subs.Cue> lines;
    private final BiFunction<Integer, String, Cards.Request> card;
    private final Ears ear = ears.get();

    private int at, asked, plays, most;
    private boolean checked, hinted, listening, closed;
    private int right, all, count;                           // of this round
    private File sound;
    private MediaPlayer mp;
    private Dialog d;

    private final TextView where, hint, status, result, sum, slower;
    private final EditText in;
    private final TextView hear, say, check, next, help;
    private final LinearLayout after;

    /** CARD: what a card from line I with this sentence is made of. */
    static void show(Activity a, String lang, Chorus.From from, List<Subs.Cue> lines, int at, Chorus.Late late, BiFunction<Integer, String, Cards.Request> card) {
        new Dictate(a, lang, from, lines, at, late, card);
    }

    private Dictate(Activity a, String lang, Chorus.From from, List<Subs.Cue> lines, int at, Chorus.Late late, BiFunction<Integer, String, Cards.Request> card) {
        this.a = a; this.lang = lang; this.from = from; this.lines = lines; this.late = late; this.card = card; this.at = at;
        most = App.get().prefs().getInt("dict_most", LONG[1]);
        int pad = Ui.dp(a, 16);
        LinearLayout l = Ui.col(a);
        l.setPadding(pad, 0, pad, pad);
        LinearLayout head = Ui.row(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Kit.iconButton(a, R.drawable.ic_pl_chev_l, "The line before", false, v -> go(-1)));
        where = Ui.text(a, "", 13, Ui.DIM);
        where.setGravity(Gravity.CENTER);
        head.addView(where, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Kit.iconButton(a, R.drawable.ic_pl_chev_r, "The next line", false, v -> go(1)));
        Ui.add(l, head, 6);

        Flow bs = new Flow(a, 8);
        hear = Kit.textButton(a, "Listen", "Play the line", false, v -> { if (mp != null) quiet(); else play(1f); });
        slower = Kit.textButton(a, "Slower", "Play the line slower", false, v -> play(0.7f));
        help = Kit.textButton(a, "First letters", "Show the first letter of each word", false, v -> { hinted = true; draw(); });
        bs.addView(hear); bs.addView(slower); bs.addView(help);
        Ui.add(l, bs, 10);
        hint = Ui.text(a, "", 17, Ui.DIM);
        Ui.add(l, hint, 8);

        in = Ui.input(a, "", "What do you hear?");
        in.setContentDescription("What do you hear?");
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);         // the keyboard does not correct it for you
        in.setSingleLine(false);
        in.setMinLines(2);
        in.setTextSize(18);
        in.setHorizontallyScrolling(false);
        in.setImeOptions(EditorInfo.IME_ACTION_DONE);
        in.setImeHintLocales(new LocaleList(Locale.forLanguageTag(Lang.tag(lang))));
        in.setRawInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);                                           // (the key at the corner checks it)
        in.setOnEditorActionListener((v, id, e) -> { check(); return true; });
        Ui.add(l, in, 10);
        LinearLayout two = Ui.row(a);
        say = Kit.textButton(a, "Say it", "Say it instead of typing", false, v -> say());
        check = Kit.textButton(a, "Check", "Check", true, v -> check());
        for (TextView t : new TextView[]{say, check}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (t == check) p.leftMargin = Ui.dp(a, 8);
            two.addView(t, p);
        }
        if (ear == null) say.setVisibility(View.GONE);
        Ui.add(l, two, 6);
        status = Ui.hint(a, "");
        l.addView(status);

        after = Ui.col(a);
        sum = Ui.text(a, "", 14, Ui.DIM);
        after.addView(sum);
        result = Ui.text(a, "", 21, Ui.TEXT);
        result.setLineSpacing(0, 1.25f);
        result.setMovementMethod(LinkMovementMethod.getInstance());
        result.setHighlightColor(0);
        result.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 4));
        after.addView(result);
        after.addView(Ui.hint(a, "Tap a word to look it up or make a card."));
        LinearLayout more = Ui.row(a);
        TextView again = Kit.textButton(a, "Once more", "The same line once more", false, v -> { in.setText(""); checked = hinted = false; draw(); play(1f); });
        next = Kit.textButton(a, "Next line", "The next line", true, v -> go(1));
        more.addView(again, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.leftMargin = Ui.dp(a, 8);
        more.addView(next, p);
        Ui.add(after, more, 6);
        Ui.add(l, after, 6);

        LinearLayout g = Ui.group(a);
        int k = 0;
        for (int x = 0; x < LONG.length; x++) if (LONG[x] == most) k = x;
        Menu.segRow(g, "Words in a line", new String[]{"up to 8", "up to 14", "all"}, k, x -> { most = LONG[x]; App.get().prefs().edit().putInt("dict_most", most).apply(); });
        Ui.add(l, g, 10);

        d = Ui.sheet(a, "Dictation", Ui.scroll(a, l), true);
        d.setOnDismissListener(x -> { closed = true; asked++; if (ear != null) ear.stop(); quiet(); if (sound != null && !sound.delete()) sound.deleteOnExit(); });
        if (!Dictation.good(line(this.at), most)) go(1); else load();
    }

    private String line(int i) { return Dictation.spoken(lines.get(i).text); }

    /** The next line that is good for it, in this direction. */
    private void go(int by) {
        int k = at + by;
        while (k >= 0 && k < lines.size() && !Dictation.good(line(k), most)) k += by;
        if (k < 0 || k >= lines.size()) {
            if (sound == null) load();                         // none of them is: then the one you asked for
            else status.setText(by > 0 ? "That was the last line." : "That is the first line.");
            return;
        }
        at = k;
        load();
    }

    private void load() {
        quiet();
        if (listening) { ear.stop(); listening = false; }
        if (sound != null && !sound.delete()) sound.deleteOnExit();
        sound = null;
        checked = hinted = false;
        plays = 0;
        in.setText("");
        status.setText("Getting the sound of this line…");
        draw();
        int my = ++asked, i = at;
        Subs.Cue c = lines.get(i);
        double delay = late.of(i), s = Math.max(0, c.start + delay - 0.2), e = Math.min(c.end + delay + 0.3, s + 20);
        App.get().bg(() -> {
            try {
                File f = Chorus.cutter.cut(a, from.of(i), s, e, a.getCacheDir(), "dictate_" + my + "_" + System.currentTimeMillis());
                App.get().post(() -> {
                    if (my != asked) { if (!f.delete()) f.deleteOnExit(); return; }
                    sound = f;
                    status.setText("");
                    draw();
                    play(1f);
                });
            } catch (IOException | RuntimeException x) {
                App.get().post(() -> { if (my == asked) status.setText("No sound for this line: " + MainActivity.explain(x instanceof IOException ? (IOException) x : new IOException(x.getMessage()))); });
            }
        });
    }

    // ---------------------------------------------------------------- playing
    private void quiet() {
        MediaPlayer p = mp;
        mp = null;
        if (p != null) { try { p.stop(); } catch (RuntimeException ignored) { } p.release(); }
        if (hear != null) hear.setText("Listen");
    }

    private void play(float speed) {
        if (sound == null || listening) return;
        quiet();
        try {
            MediaPlayer p = new MediaPlayer();
            p.setDataSource(sound.getPath());
            p.setOnCompletionListener(x -> { if (mp == p) quiet(); });
            p.prepare();
            if (speed < 1) p.setPlaybackParams(p.getPlaybackParams().setSpeed(speed));
            mp = p;
            p.start();
            if (!checked) plays++;
            hear.setText("Stop");
        } catch (IOException | RuntimeException e) { quiet(); Ui.toast(a, "This sound does not play"); }
    }

    // ---------------------------------------------------------------- saying it
    private void say() {
        if (listening) { ear.stop(); return; }
        if (!Mic.may(a, "Say it", status::setText)) return;
        quiet();
        listening = true;
        checked = false;
        in.setText("");
        status.setText("Say it now…");
        draw();
        int my = asked;
        ear.listen(a, lang, (s, last) -> {
            if (my != asked || closed) return null;
            in.setText(s);
            in.setSelection(in.length());
            if (last) {
                listening = false;
                status.setText("");
                if (s.trim().isEmpty()) { status.setText("Nothing was heard. Try again."); draw(); } else check();
            }
            return null;
        }, why -> { if (my == asked && !closed) { listening = false; status.setText(why); draw(); } });
    }

    // ---------------------------------------------------------------- checking
    private void check() {
        String said = in.getText().toString();
        if (said.trim().isEmpty()) { status.setText("Type what you hear, or say it."); return; }
        String want = line(at);
        List<Dictation.Piece> ps = Dictation.compare(want, said);
        int[] s = Dictation.score(ps);
        if (!checked) { right += s[0]; all += s[1]; count++; }
        checked = true;
        status.setText("");
        sum.setText((s[0] == s[1] ? "All right" : s[0] + " of " + s[1] + " words") + (plays > 1 ? " · heard " + plays + " times" : "") + (count > 1 ? " · " + Math.round(100f * right / Math.max(1, all)) + "% in " + count + " lines" : ""));
        result.setText(marked(want, ps));
        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(in.getWindowToken(), 0);
        draw();
    }

    /** The line as it is; what was written instead stands behind the word, struck out. */
    private CharSequence marked(String want, List<Dictation.Piece> ps) {
        int near = Ui.LIGHT ? 0xFF9A5B00 : 0xFFF0B24A;
        SpannableStringBuilder b = new SpannableStringBuilder();
        int done = 0;
        for (Dictation.Piece p : ps) {
            if (p.kind == Dictation.Kind.EXTRA) { struck(b, p.said, Ui.BAD); continue; }
            b.append(want, done, p.from);
            done = p.to;
            int i = b.length();
            String w = want.substring(p.from, p.to);
            b.append(w);
            int color = p.kind == Dictation.Kind.RIGHT ? Ui.good() : p.kind == Dictation.Kind.ACCENT || p.kind == Dictation.Kind.NEAR ? near : Ui.BAD;
            b.setSpan(new ForegroundColorSpan(color), i, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (p.kind != Dictation.Kind.RIGHT) b.setSpan(new StyleSpan(Typeface.BOLD), i, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setSpan(new ClickableSpan() {
                @Override public void onClick(View v) { quiet(); WordSheet.show(a, lang, w, card.apply(at, want), null); }
                @Override public void updateDrawState(android.text.TextPaint t) { }
            }, i, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (p.kind != Dictation.Kind.RIGHT && !p.said.isEmpty()) { b.append(' '); struck(b, p.said, Ui.DIM); b.delete(b.length() - 1, b.length()); }
        }
        return b.append(want, done, want.length());
    }

    private static void struck(SpannableStringBuilder b, String s, int color) {
        if (b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(' ');
        int i = b.length();
        b.append(s);
        b.setSpan(new StrikethroughSpan(), i, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.setSpan(new ForegroundColorSpan(color), i, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.setSpan(new android.text.style.RelativeSizeSpan(0.8f), i, b.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.append(' ');
    }

    private void draw() {
        where.setText("Line " + (at + 1) + " of " + lines.size() + " · " + Ui.time(lines.get(at).start));
        hint.setText(hinted ? Dictation.hint(line(at)) : "");
        hint.setVisibility(hinted && !checked ? View.VISIBLE : View.GONE);
        after.setVisibility(checked ? View.VISIBLE : View.GONE);
        say.setText(listening ? "Stop" : "Say it");
        for (TextView t : new TextView[]{hear, slower, say}) { t.setEnabled(sound != null); t.setAlpha(sound != null ? 1f : 0.4f); }
        help.setVisibility(checked || hinted ? View.GONE : View.VISIBLE);
    }

    // ---------------------------------------------------------------- who writes down what you say
    /** The phone's own speech recognition (Google's on most phones). */
    static final class Phone implements Ears {
        private SpeechRecognizer r;
        private String got = "";

        @Override public void listen(Activity a, String lang, BiFunction<String, Boolean, Void> text, Consumer<String> say) {
            end();
            got = "";
            SpeechRecognizer me = r = SpeechRecognizer.createSpeechRecognizer(a);
            me.setRecognitionListener(new RecognitionListener() {
                private String of(Bundle b) { ArrayList<String> l = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION); return l == null || l.isEmpty() || l.get(0) == null ? "" : l.get(0); }
                @Override public void onPartialResults(Bundle b) { if (r == me && !of(b).isEmpty()) text.apply(got = of(b), false); }
                @Override public void onResults(Bundle b) { if (r != me) return; end(); text.apply(of(b).isEmpty() ? got : of(b), true); }
                @Override public void onError(int e) {
                    if (r != me) return;
                    end();
                    if (!got.isEmpty()) { text.apply(got, true); return; }
                    say.accept(e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "Nothing was heard. Try again."
                            : e == SpeechRecognizer.ERROR_NETWORK || e == SpeechRecognizer.ERROR_NETWORK_TIMEOUT || e == SpeechRecognizer.ERROR_SERVER ? "The phone's speech recognition needs the internet for " + Lang.name(lang) + "."
                            : e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "The phone's speech recognition may not use the microphone."
                            : e >= 12 ? "The phone's speech recognition does not know " + Lang.name(lang) + "." : "The phone's speech recognition does not answer. Try again.");
                }
                @Override public void onReadyForSpeech(Bundle b) { }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float v) { }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { }
                @Override public void onEvent(int t, Bundle b) { }
            });
            me.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Lang.tag(lang)).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1));
        }

        @Override public void stop() { if (r != null) r.stopListening(); }

        private void end() { SpeechRecognizer x = r; r = null; if (x != null) x.destroy(); }
    }

    /** The PC's Whisper. */
    static final class Pc implements Ears {
        private volatile boolean on;

        @Override public void listen(Activity a, String lang, BiFunction<String, Boolean, Void> text, Consumer<String> say) {
            PcLink pc = App.get().pc();
            if (pc == null) { say.accept("The PC is not linked."); return; }
            on = true;
            App.get().bg(() -> {
                String got = "", why = "";
                try {
                    short[] pcm = SpeakPartner.ear.hear(() -> on, null);
                    on = false;
                    if (pcm != null && pcm.length > Voice.SR / 3) {
                        App.get().post(() -> text.apply("…", false));
                        Map<String, Object> b = new LinkedHashMap<>();
                        b.put("lang", lang);
                        b.put("audio", "data:audio/wav;base64," + java.util.Base64.getEncoder().encodeToString(SoundTools.wav(pcm, Voice.SR)));
                        got = Json.str(pc.post("/api/speak/hear", b, 180000).get("text"), "").trim();
                    }
                } catch (IOException e) { why = MainActivity.explain(e); } catch (RuntimeException e) { why = "The microphone does not answer: " + e.getMessage(); }
                String s = got, w = why;
                App.get().post(() -> { if (w.isEmpty()) text.apply(s, true); else say.accept(w); });
            });
        }

        @Override public void stop() { on = false; }
    }
}
