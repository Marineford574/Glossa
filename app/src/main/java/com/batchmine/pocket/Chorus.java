package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.media.MediaPlayer;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.SoundTools;
import com.batchmine.pocket.core.Subs;
import com.batchmine.pocket.core.Voice;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * "Say it after them": Chorus of the PC on the phone. A line of the video is played (slower too), you say it, and your recording is drawn
 * over the original: the melody of the voice and its loudness, lined up so the same sounds are compared (core/Voice). All of it is worked
 * out on the phone; only "Check the words" asks the PC (Whisper writes down what it heard). Nothing of your voice is kept.
 */
final class Chorus {
    /** The sound from START to END seconds as a .wav file. */
    interface Cutter { File cut(android.content.Context c, Uri from, double start, double end, File dir, String base) throws IOException; }
    static Cutter cutter = (a, from, start, end, dir, base) -> MediaCut.audioTuned(a, from, start, end, dir, base, new SoundTools.Opts());

    static final int MIC = 8;
    private static final float[] SPEEDS = {0.6f, 0.8f, 1f};
    static Chorus open;                                          // the one on screen (for the tests)

    private final Activity a;
    /** The video of a line, and how far its subtitles were moved (asked off the screen's thread: the PC may have to say where it is). */
    interface From { Uri of(int i) throws IOException; }
    interface Late { double of(int i); }
    private final From from;
    private final List<Subs.Cue> lines;
    private final Late late;
    private final boolean memory;                                // say it back: the words stay hidden until you have said them
    private boolean seen;
    private int plays;
    private int at, asked;
    private float speed = 1f;
    private boolean along;                                       // speak with it (headphones), instead of after it

    private File sound, mineFile;
    private Voice.Track ref, mine;
    private Voice.Match match;
    private volatile boolean recording;
    private MediaPlayer mp;

    private Dialog d;
    private final TextView where, text, said;
    private final LinearLayout result;
    private final Graph graph;
    private final TextView hear, rec, own;

    static void show(Activity a, Uri from, List<Subs.Cue> lines, int at, double delay) { new Chorus(a, i -> from, lines, at, i -> delay, false); }

    /** Say it back (24 Dec 2026): the line is heard once, its words stay hidden, you say it from memory; then they are shown and the two compared. */
    static void memory(Activity a, From from, List<Subs.Cue> lines, int at, Late late) { new Chorus(a, from, lines, at, late, true); }

    private Chorus(Activity a, From from, List<Subs.Cue> lines, int at, Late late, boolean memory) {
        this.a = a; this.from = from; this.lines = lines; this.at = at; this.late = late; this.memory = memory;
        along = !memory && App.get().prefs().getBoolean("ch_along", false);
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
        l.addView(head);

        text = Ui.text(a, "", 21, Ui.TEXT);
        text.setTypeface(Ui.medium());
        text.setGravity(Gravity.CENTER);
        Ui.add(l, text, 14);

        graph = new Graph(a);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 190));
        gp.bottomMargin = Ui.dp(a, 12);
        l.addView(graph, gp);

        LinearLayout bs = Ui.row(a);
        hear = Kit.textButton(a, "Listen", "Play the line", false, v -> { if (mp != null) quiet(); else play(sound, speed, true, null); });
        rec = Kit.textButton(a, "Record", "Record yourself", true, v -> record());
        own = Kit.textButton(a, "My voice", "Play your recording", false, v -> play(mineFile, 1f, false, null));
        TextView[] three = {hear, rec, own};
        for (int i = 0; i < 3; i++) {
            three[i].setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) p.leftMargin = Ui.dp(a, 8);
            bs.addView(three[i], p);
        }
        Ui.add(l, bs, 6);
        said = Ui.hint(a, "");
        said.setGravity(Gravity.CENTER);
        l.addView(said, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        l.addView(new View(a), new LinearLayout.LayoutParams(1, Ui.dp(a, 12)));

        result = Ui.col(a);
        l.addView(result);

        LinearLayout g = Ui.group(a);
        Menu.segRow(g, "Speed of the original", new String[]{"0.6", "0.8", "1"}, 2, k -> { speed = SPEEDS[k]; play(sound, speed, true, null); });
        if (!memory) Ui.switchRow(g, "Speak along with it", "Plays the line while it records. Wear headphones, or it records the video too.", along, (b, on) -> {
            along = on;
            App.get().prefs().edit().putBoolean("ch_along", on).apply();
        });
        Ui.add(l, g, 16);

        d = Ui.sheet(a, memory ? "Say it back" : "Say it after them", Ui.scroll(a, l), true);
        d.setOnDismissListener(x -> { recording = false; asked++; quiet(); clean(sound); clean(mineFile); if (open == this) open = null; });
        open = this;
        load();
    }

    private static void clean(File f) { if (f != null) //noinspection ResultOfMethodCallIgnored
        f.delete(); }

    private void go(int by) {
        int to = at + by;
        if (to < 0 || to >= lines.size() || recording) return;
        at = to;
        load();
    }

    /** Cuts the sound of the line and draws it; plays it once when it is there. */
    private void load() {
        quiet();
        clean(sound); clean(mineFile);
        sound = mineFile = null;
        ref = mine = null;
        match = null;
        result.removeAllViews();
        Subs.Cue c = lines.get(at);
        where.setText("Line " + (at + 1) + " of " + lines.size() + " · " + Ui.time(c.start));
        seen = !memory;
        plays = 0;
        words();
        said.setText("Getting the sound of this line…");
        buttons();
        graph.invalidate();
        int my = ++asked;
        double delay = late.of(at), s = Math.max(0, c.start + delay - 0.15), e = Math.min(c.end + delay + 0.25, s + 20);
        int line = at;
        App.get().bg(() -> {
            try {
                File f = cutter.cut(a, from.of(line), s, e, a.getCacheDir(), "chorus_" + my + "_" + System.currentTimeMillis());
                int[] rate = new int[1];
                short[] pcm = SoundTools.readWav(Files.readAllBytes(f.toPath()), rate);
                if (pcm == null) throw new IOException("the sound of this line cannot be read");
                Voice.Track t = Voice.track(Voice.resample(pcm, rate[0]));
                App.get().post(() -> {
                    if (my != asked) { clean(f); return; }
                    sound = f;
                    ref = t;
                    said.setText(memory ? "Listen, then record yourself saying it from memory. A tap on the dots shows the words." : "Listen, then record yourself saying it.");
                    buttons();
                    graph.invalidate();
                    play(sound, speed, true, null);
                });
            } catch (IOException | RuntimeException ex) {
                App.get().post(() -> { if (my == asked) said.setText("No sound for this line: " + MainActivity.explain(ex instanceof IOException ? (IOException) ex : new IOException(ex.getMessage()))); });
            }
        });
    }

    /** The line, or in its place how many words it has. */
    private void words() {
        String s = lines.get(at).text.replace('\n', ' ').trim();
        int n = Subs.words(s).size();
        text.setText(seen ? s : n < 2 ? "• • •" : new String(new char[Math.min(n, 14)]).replace("\0", "• ").trim());
        text.setContentDescription(seen ? s : "The words are hidden");
        text.setTextColor(seen ? Ui.TEXT : Ui.DIM);
        text.setOnClickListener(seen ? null : v -> { seen = true; words(); });
    }

    private void buttons() {
        rec.setText(recording ? "Stop" : "Record");
        hear.setText(mp != null ? "Stop" : "Listen");
        for (TextView t : new TextView[]{hear, rec}) { t.setEnabled(sound != null); t.setAlpha(sound != null ? 1f : 0.4f); }
        own.setEnabled(mineFile != null);
        own.setAlpha(mineFile != null ? 1f : 0.4f);
    }

    // ---------------------------------------------------------------- playing
    private void quiet() {
        MediaPlayer p = mp;
        mp = null;
        if (p != null) { try { p.stop(); } catch (RuntimeException ignored) { } p.release(); }
        graph.head = -1;
        graph.invalidate();
        if (hear != null) buttons();
    }

    private void play(File f, float speed, boolean original, Runnable then) {
        if (f == null) return;
        quiet();
        try {
            MediaPlayer p = new MediaPlayer();
            p.setDataSource(f.getPath());
            p.setOnCompletionListener(x -> { if (mp == p) quiet(); if (then != null) then.run(); });
            p.prepare();
            if (Math.abs(speed - 1f) > 0.01f) p.setPlaybackParams(p.getPlaybackParams().setSpeed(speed));
            mp = p;
            p.start();
            if (original) plays++;
            buttons();
            if (original) App.get().post(new Runnable() {
                @Override public void run() {
                    if (mp != p) return;
                    graph.head = p.getCurrentPosition() / 1000.0;
                    graph.invalidate();
                    graph.postDelayed(this, 40);
                }
            });
        } catch (IOException | RuntimeException e) { quiet(); Ui.toast(a, "This sound does not play"); if (then != null) then.run(); }
    }

    // ---------------------------------------------------------------- recording
    private void record() {
        if (recording) { recording = false; return; }
        if (sound == null) return;
        if (!Mic.may(a, "Record", said::setText)) return;
        quiet();
        recording = true;
        said.setText(along ? "Speak along…" : "Say it now. Tap Stop when you are done.");
        buttons();
        int my = asked;
        double most = Math.min(30, ref.dur * 2 + 4);
        App.get().bg(() -> {
            short[] got = new short[0];
            String err = null;
            try {
                got = Mic.record(most, along ? -1 : ref.dur * 0.7, 1.5, () -> recording,
                        along ? () -> App.get().post(() -> { if (recording) play(sound, speed, true, () -> graph.postDelayed(() -> recording = false, 700)); }) : null, null);
            } catch (RuntimeException e) { err = String.valueOf(e.getMessage()); }
            recording = false;
            short[] pcm = got;
            String why = err;
            App.get().post(() -> {
                if (my != asked) return;
                quiet();
                if (why != null) said.setText("The microphone does not answer: " + why); else took(pcm);
            });
        });
    }

    /** A recording (16 kHz, mono) of the line on screen: compared and drawn. */
    void took(short[] pcm) {
        int my = asked;
        said.setText("Comparing…");
        App.get().bg(() -> {
            Voice.Track t = Voice.track(Voice.resample(pcm, Voice.SR));
            boolean heard = pcm.length > Voice.SR / 4 && t.top > -50 && t.end - t.start > 0.2;
            Voice.Match m = heard ? Voice.compare(ref, t) : null;
            File f = new File(a.getCacheDir(), "chorus_mine_" + System.currentTimeMillis() + ".wav");
            try { if (heard) Files.write(f.toPath(), SoundTools.wav(pcm, Voice.SR)); } catch (IOException e) { App.get().report("the recording was not kept", e); }
            App.get().post(() -> {
                if (my != asked) { clean(f); return; }
                if (m == null) { said.setText("Nothing was heard. Hold the phone closer and try again."); buttons(); return; }
                clean(mineFile);
                mineFile = f;
                mine = t;
                match = m;
                boolean first = !seen;
                seen = true;
                words();
                said.setText(first ? "This is the line. " + (plays > 1 ? "You heard it " + plays + " times. " : "") + "Record again, or go to the next one." : "Record again to do better, or go to the next line.");
                buttons();
                graph.invalidate();
                draw();
            });
        });
    }

    private static String pct(double v) { return Double.isNaN(v) ? "–" : Math.round(Math.max(0, v) * 100) + "%"; }

    private void draw() {
        result.removeAllViews();
        Voice.Match m = match;
        Kit.add(result, Kit.tiles(a, Kit.stat(a, m.score < 0 ? "–" : m.score + "%", "Match", true, null), Kit.stat(a, pct(m.melody), "Melody", false, null),
                Kit.stat(a, pct(m.rhythm), "Rhythm", false, null)), 14);
        for (String t : Voice.tips(m)) {
            LinearLayout r = Ui.row(a);
            r.setGravity(Gravity.TOP);
            TextView dot = Ui.text(a, "•", 15, Ui.ACCENT);
            dot.setPadding(0, 0, Ui.dp(a, 8), 0);
            r.addView(dot);
            r.addView(Ui.text(a, t, 15, Ui.TEXT), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Ui.add(result, r, 8);
        }
        if (App.get().pc() != null) {
            TextView out = Ui.text(a, "", 17, Ui.TEXT);
            if (memory) words(out, () -> { });                   // from memory the words are what counts: they are checked at once
            else Ui.add(result, Ui.small(a, "Check the words", v -> { v.setEnabled(false); words(out, () -> v.setEnabled(true)); }), 8);
            Ui.add(result, out, 6);
        }
    }

    /** The PC's Whisper writes down what it heard: the words it did not hear are red. */
    private void words(TextView out, Runnable done) {
        PcLink pc = App.get().pc();
        File f = mineFile;
        if (pc == null || f == null) { done.run(); return; }
        String line = lines.get(at).text.replace('\n', ' '), lang = App.get().lang();
        out.setText("The PC is listening…");
        App.get().bg(() -> {
            CharSequence say;
            try {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("audio", "data:audio/wav;base64," + java.util.Base64.getEncoder().encodeToString(Files.readAllBytes(f.toPath())));
                b.put("text", line);
                b.put("lang", lang);
                Map<String, Object> r = pc.post("/api/shadow", b, 120000);
                android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder();
                for (Object o : Json.arr(r.get("words"))) {
                    Map<String, Object> w = Json.obj(o);
                    int i = s.length();
                    s.append(Json.str(w.get("w"), "")).append(' ');
                    s.setSpan(new android.text.style.ForegroundColorSpan(Json.bool(w.get("ok"), false) ? Ui.good() : Ui.BAD), i, s.length(), 0);
                }
                s.append("\n").append(String.valueOf((int) Json.num(r.get("score"), 0))).append("% of the words were heard");
                say = s;
            } catch (IOException | RuntimeException e) { say = e instanceof IOException ? MainActivity.explain((IOException) e) : "The recording could not be read."; }
            CharSequence show = say;
            App.get().post(() -> { out.setText(show); done.run(); });
        });
    }

    // ---------------------------------------------------------------- the graph
    /** The melody of both voices (each around its own middle, so a deep and a high voice can be compared) and their loudness under it. */
    private final class Graph extends View {
        double head = -1;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int you = other();

        /** Orange; blue in the themes whose own colour is a red, orange or brown (the two lines looked the same there). */
        private int other() {
            float[] h = new float[3];
            android.graphics.Color.colorToHSV(Ui.ACCENT, h);
            return h[1] > 0.3f && (h[0] < 55 || h[0] > 335) ? Ui.LIGHT ? 0xFF1F5FBF : 0xFF6CA8FF : Ui.LIGHT ? 0xFFC4500C : 0xFFF0883E;
        }

        Graph(Activity c) { super(c); setContentDescription("The melody and loudness of the line, and of your voice"); }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), r = Ui.dp(a, 14), in = Ui.dp(a, 12), legend = Ui.dp(a, 22);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.CARD);
            cv.drawRoundRect(0, 0, w, h, r, r, p);
            p.setTextSize(Ui.dp(a, 12));
            float x = in;
            for (int i = 0; i < 2; i++) {
                p.setColor(i == 0 ? Ui.ACCENT : you);
                cv.drawCircle(x + Ui.dp(a, 4), Ui.dp(a, 15), Ui.dp(a, 4), p);
                p.setColor(Ui.DIM);
                String s = i == 0 ? "The video" : "You";
                cv.drawText(s, x + Ui.dp(a, 13), Ui.dp(a, 19), p);
                x += Ui.dp(a, 32) + p.measureText(s);
            }
            if (ref == null) return;
            float top = legend + Ui.dp(a, 8), mid = top + (h - top) * 0.68f, low = h - Ui.dp(a, 8);
            p.setStrokeWidth(1);
            p.setColor(Ui.LINE);
            cv.drawLine(in, mid, w - in, mid, p);
            line(cv, ref, null, Ui.ACCENT, true, in, w - in, top, mid - Ui.dp(a, 4));
            line(cv, ref, null, Ui.ACCENT, false, in, w - in, mid + Ui.dp(a, 6), low);
            if (mine != null && match != null) {
                int[] map = new int[mine.frames];                          // each moment of yours at the moment of the video it goes with
                java.util.Arrays.fill(map, -1);
                for (int[] q : match.path) if (q[1] < map.length) map[q[1]] = q[0];
                for (int i = 1; i < map.length; i++) if (map[i] < 0) map[i] = map[i - 1];
                line(cv, mine, map, you, true, in, w - in, top, mid - Ui.dp(a, 4));
                line(cv, mine, map, you, false, in, w - in, mid + Ui.dp(a, 6), low);
            }
            if (head >= 0) {
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.TEXT);
                float px = in + (float) Math.min(1, head / ref.dur) * (w - 2 * in);
                cv.drawRect(px, top, px + Ui.dp(a, 1.5f), low, p);
            }
        }

        private void line(Canvas cv, Voice.Track t, int[] map, int color, boolean pitch, float x0, float x1, float y0, float y1) {
            Path path = new Path();
            boolean pen = false;
            double lo = pitch ? -9 : -45, hi = pitch ? 12 : 0;
            for (int f = 0; f < t.frames; f++) {
                double v = pitch ? t.semi[f] - t.med : t.rms[f] - t.top;
                int to = map == null ? f : map[f];
                if (Double.isNaN(v) || to < 0) { pen = false; continue; }
                float x = x0 + (x1 - x0) * to / ref.frames, y = (float) (y1 - (y1 - y0) * (Math.max(lo, Math.min(hi, v)) - lo) / (hi - lo));
                if (pen) path.lineTo(x, y); else path.moveTo(x, y);
                pen = true;
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Ui.dp(a, pitch ? 2.5f : 1.5f));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setColor(color);
            cv.drawPath(path, p);
        }
    }
}
