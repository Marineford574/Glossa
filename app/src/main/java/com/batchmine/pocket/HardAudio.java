package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.LineTape;
import com.batchmine.pocket.core.SoundTools;
import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/** The lines you marked or replayed, one after the other in one short audio (25 Dec 2026). It opens in the player like a podcast with its lines, so
 *  everything there works on it: headphone mode with the screen off, words to tap, loops. */
final class HardAudio {
    private HardAudio() { }

    static final String SHOW = "hard";
    private static final int MOST = 80;
    private static final double GAP = 1.2;

    /** One line and the video it is from. */
    static final class Line {
        final File video; final Marks.Line of;
        Line(File video, Marks.Line of) { this.video = video; this.of = of; }
    }

    static File file(String lang) { return new File(App.get().dir("hardaudio"), "Hard lines." + lang + ".wav"); }

    /** Videos of LANG with such lines, the one watched last first. */
    static List<File> videos(String lang) {
        SharedPreferences sp = App.get().prefs();
        List<File> out = new ArrayList<>();
        for (File f : MainActivity.videosIn(lang)) { int[] c = Marks.counts(f.getName()); if (c[0] + c[1] > 0) out.add(f); }
        out.sort((a, b) -> Long.compare(sp.getLong("vpost_" + b.getName(), 0), sp.getLong("vpost_" + a.getName(), 0)));
        return out;
    }

    /** VIDEOS: how many of them, the last first (0: all). KIND 0: all lines, 1: only ★, 2: only the replayed ones. */
    static List<Line> lines(String lang, int videos, int kind) {
        List<Line> out = new ArrayList<>();
        List<File> vs = videos(lang);
        for (File f : videos > 0 ? vs.subList(0, Math.min(videos, vs.size())) : vs)
            for (Marks.Line m : Marks.list(f.getName())) if (out.size() < MOST && (kind == 0 || m.marked() == (kind == 1))) out.add(new Line(f, m));
        return out;
    }

    /** Makes the audio, off the screen's thread; how many lines are in it. A line whose video is gone is left out. */
    static int make(String lang, List<Line> lines, int times, IntConsumer done) throws IOException {
        App app = App.get();
        File out = file(lang), part = new File(out.getPath() + ".part"), dir = out.getParentFile();
        List<String> heard = new ArrayList<>();
        IOException last = null;
        List<Subs.Cue> cues, en;
        try (LineTape t = new LineTape(part)) {
            int k = 0;
            for (Line x : lines) {
                Review.Item it = new Review.Item();
                it.video = x.video; it.start = x.of.start; it.text = x.of.text;
                File w = null;
                try {
                    w = Review.sound(app, it, lang, "hardline");
                    int[] rate = new int[1];
                    short[] pcm = SoundTools.readWav(Files.readAllBytes(w.toPath()), rate);
                    if (pcm == null) throw new IOException("the sound could not be read");
                    t.add(pcm, rate[0], x.of.text, english(it, lang), times, GAP);
                    heard.add(x.video.getName() + "\t" + x.of.start);
                } catch (IOException | RuntimeException e) { last = e instanceof IOException ? (IOException) e : new IOException(e); }
                finally { if (w != null) w.delete(); }
                done.accept(++k);
            }
            cues = t.cues; en = t.english;
        }
        if (cues.isEmpty()) { part.delete(); throw last == null ? new IOException("no lines") : last; }
        String stem = "Hard lines." + lang;
        Files.write(new File(dir, stem + "." + lang + ".srt").toPath(), srt(cues).getBytes(StandardCharsets.UTF_8));
        File es = new File(dir, stem + ".en.srt");
        if (en.isEmpty() || lang.equals("en")) es.delete(); else Files.write(es.toPath(), srt(en).getBytes(StandardCharsets.UTF_8));
        if (!part.renameTo(out)) throw new IOException("the audio could not be kept");
        String n = out.getName();
        Marks.clear(n);
        app.prefs().edit().putString("vpod_" + n, SHOW + "/" + lang).putString("vtitle_" + n, "Hard lines · " + heard.size()).putFloat("vpos_" + n, 0).putBoolean("vdone_" + n, false)
                .putString("hard_in_" + lang, String.join("\n", heard)).putLong("hard_at_" + lang, System.currentTimeMillis()).apply();
        return heard.size();
    }

    private static String srt(List<Subs.Cue> cs) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < cs.size(); i++) b.append(i + 1).append('\n').append(Subs.srtTime(cs.get(i).start)).append(" --> ").append(Subs.srtTime(cs.get(i).end)).append('\n').append(cs.get(i).text).append("\n\n");
        return b.toString();
    }

    private static String english(Review.Item it, String lang) {
        if (lang.equals("en")) return "";
        for (File f : Player.subsOf(it.video)) if (f.getName().toLowerCase(java.util.Locale.ROOT).matches(".*\\.en\\.[a-z]+")) try {
            double mid = (it.start + it.end) / 2;
            for (Subs.Cue c : Subs.parse(Subs.decode(Files.readAllBytes(f.toPath()), "en"))) if (c.start <= mid && c.end >= mid) return c.text.replace('\n', ' ').trim();
        } catch (IOException | RuntimeException ignored) { /* without it then */ }
        return "";
    }

    /** The lines of the last audio still on the list. */
    private static List<String[]> inIt(String lang) {
        List<String[]> out = new ArrayList<>();
        for (String s : App.get().prefs().getString("hard_in_" + lang, "").split("\n")) {
            String[] x = s.split("\t");
            if (x.length == 2 && Marks.hasLine(x[0], Double.parseDouble(x[1]))) out.add(x);
        }
        return out;
    }

    static void play(Activity a, String lang) { a.startActivity(new Intent(a, Player.class).putExtra("path", file(lang).getPath())); }

    // ---------------------------------------------------------------- the sheet
    static void show(Activity a, Runnable changed) {
        App app = App.get();
        String lang = app.lang();
        SharedPreferences sp = app.prefs();
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 18));
        Dialog[] d = new Dialog[1];
        File f = file(lang);
        if (f.isFile()) {
            List<String[]> in = inIt(lang);
            boolean heard = sp.getBoolean("vdone_" + f.getName(), false);
            LinearLayout g = Ui.group(a);
            Ui.srow(g, heard ? "Hear the last one again" : "Play the last one", sp.getString("vtitle_" + f.getName(), "Hard lines").replace("Hard lines · ", "") + " lines, made " + Ui.ago(sp.getLong("hard_at_" + lang, 0)), Ui.text(a, "▶", 16, Ui.ACCENT), v -> { Ui.dismiss(d[0]); play(a, lang); });
            if (heard && !in.isEmpty()) Ui.srow(g, "Take these " + in.size() + " off the list", "You heard them to the end", Ui.text(a, "✓", 16, Ui.DIM), v -> {
                for (String[] x : in) Marks.remove(x[0], Double.parseDouble(x[1]));
                Ui.dismiss(d[0]);
                Ui.toast(a, in.size() + " lines taken off the list");
                changed.run();
            });
            Ui.add(l, g, 16);
        }
        int all = videos(lang).size();
        int[] n = {sp.getInt("hard_videos", 0), sp.getInt("hard_kind", 0), sp.getInt("hard_times", 2)};
        Button go = Ui.primary(a, "", null);
        TextView note = Ui.hint(a, "");
        Runnable draw = () -> {
            int k = lines(lang, n[0], n[1]).size();
            go.setText(k == 0 ? "No such lines" : "Make it · " + k + (k == 1 ? " line" : " lines") + ", about " + Math.max(1, Math.round(k * n[2] * (3 + GAP) / 60)) + " min");
            go.setEnabled(k > 0);
            note.setText(k >= MOST ? "The first " + MOST + " lines." : "");
            note.setVisibility(k >= MOST ? android.view.View.VISIBLE : android.view.View.GONE);
        };
        LinearLayout g = Ui.group(a);
        int[] vs = {1, 3, 0};
        if (all > 1) Menu.segRow(g, "From", new String[]{"The last video", "The last 3", "All " + all}, n[0] == 1 ? 0 : n[0] == 3 ? 1 : 2, i -> { n[0] = vs[i]; sp.edit().putInt("hard_videos", n[0]).apply(); draw.run(); });
        Menu.segRow(g, "Lines", new String[]{"All", "★ only", "Replayed only"}, n[1], i -> { n[1] = i; sp.edit().putInt("hard_kind", i).apply(); draw.run(); });
        Menu.segRow(g, "Each line", new String[]{"Once", "Twice", "3 times"}, n[2] - 1, i -> { n[2] = i + 1; sp.edit().putInt("hard_times", n[2]).apply(); draw.run(); });
        Ui.add(l, g, 14);
        l.addView(go);
        l.addView(note);
        go.setOnClickListener(v -> {
            List<Line> ls = lines(lang, n[0], n[1]);
            go.setEnabled(false);
            go.setText("Cutting the lines…");
            new Thread(() -> {
                String err = null;
                try { make(lang, ls, n[2], k -> app.post(() -> { if (d[0].isShowing()) go.setText("Cutting the lines… " + k + " of " + ls.size()); })); }
                catch (IOException | RuntimeException e) { err = MainActivity.explain(e); }
                String why = err;
                app.post(() -> {
                    if (Ui.gone(a) || !d[0].isShowing()) { if (why == null) Ui.toast(app, "The audio of your hard lines is ready"); return; }
                    if (why != null) { draw.run(); Ui.alert(a, "The audio was not made", why); return; }
                    Ui.dismiss(d[0]);
                    play(a, lang);
                });
            }, "hard lines").start();
        });
        draw.run();
        d[0] = Ui.sheet(a, "Hard lines as one audio", Ui.scroll(a, l), false);
    }
}
