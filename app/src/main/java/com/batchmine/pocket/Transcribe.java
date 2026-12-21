package com.batchmine.pocket;

import android.app.Activity;
import android.net.Uri;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.batchmine.pocket.core.CloudAsr;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Subtitles for a video of the phone without the PC (21 Dec 2026): only its sound, made small, goes to Groq or Azure Speech with your own key,
 * in the background; the subtitles are kept next to the video. The keys are in the app's own folder that is left out of every backup.
 */
final class Transcribe {
    private Transcribe() { }

    private static final Map<String, Integer> PIECE = new LinkedHashMap<>();             // seconds of sound per request
    static { PIECE.put("groq", 600); PIECE.put("azure", 1800); }
    private static final double OVER = 8;                                                // the pieces overlap, so no word is cut in two

    static String name(String kind) { return kind.equals("groq") ? "Groq" : "Azure Speech"; }

    // ---------------------------------------------------------------- the keys
    private static File file() { return new File(App.get().getNoBackupFilesDir(), "asr_keys.json"); }

    static synchronized Map<String, Object> keys() {
        try { return Json.obj(Json.parse(new String(Files.readAllBytes(file().toPath()), StandardCharsets.UTF_8))); }
        catch (IOException | RuntimeException e) { return new LinkedHashMap<>(); }
    }

    static synchronized void put(String k, String v) {
        Map<String, Object> m = new LinkedHashMap<>(keys());
        if (v.isEmpty()) m.remove(k); else m.put(k, v);
        try { Files.write(file().toPath(), Json.write(m).getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { App.get().report("The key was not kept", e); }
    }

    static boolean ready(String kind) {
        Map<String, Object> k = keys();
        return !Json.str(k.get(kind), "").isEmpty() && (kind.equals("groq") || !Json.str(k.get("region"), "").isEmpty());
    }

    static String state(String kind) {
        String k = Json.str(keys().get(kind), "");
        return k.isEmpty() ? "no key yet" : "…" + k.substring(Math.max(0, k.length() - 4)) + (kind.equals("azure") ? ready(kind) ? " · " + Json.str(keys().get("region"), "") : " · region missing" : "");
    }

    /** Type or paste a key (and Azure's region). */
    static void ask(Activity a, String kind, Runnable done) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), 0);
        l.addView(Ui.hint(a, kind.equals("groq") ? "From console.groq.com → API Keys (it starts with gsk_). The free plan does about 2 hours of sound an hour."
                : "KEY 1 and the region of a Speech resource on portal.azure.com. The free plan does 5 hours of sound a month."));
        EditText key = Ui.input(a, "", ready(kind) ? "a new key (empty: keep the one there)" : "key"), region = Ui.input(a, Json.str(keys().get("region"), ""), "region, like westeurope");
        key.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        Ui.add(l, key, 8);
        if (kind.equals("azure")) Ui.add(l, region, 8);
        Ui.dialog(a).setTitle(name(kind)).setView(l).setPositiveButton("Save", (d, w) -> {
            String k = CloudAsr.cleanKey(kind, key.getText().toString());
            if (k == null) { Ui.alert(a, "That is not a " + name(kind) + " key", kind.equals("groq") ? "It starts with gsk_ and is one long word." : "It is one long word of letters and digits, called KEY 1 on the resource's “Keys and Endpoint” page."); return; }
            if (!k.isEmpty()) put(kind, k);
            if (kind.equals("azure")) put("region", CloudAsr.cleanRegion(region.getText().toString()));
            if (done != null) done.run();
        }).setNeutralButton("Remove", (d, w) -> { put(kind, ""); if (done != null) done.run(); }).setNegativeButton("Cancel", null).show();
    }

    /** The keys saved on the PC's Transcribe page, copied here (only when you tap it). */
    static void fromPc(Activity a, Runnable done) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null) { Ui.toast(a, "Link the PC first (Settings → The PC)"); return; }
        app.bg(() -> {
            try {
                Map<String, Object> r = pc.post("/api/pocket/asr_keys", new LinkedHashMap<>(), 15000);
                List<String> got = new ArrayList<>();
                for (String k : PIECE.keySet()) {
                    String v = CloudAsr.cleanKey(k, Json.str(r.get(k), ""));
                    if (v != null && !v.isEmpty()) { put(k, v); got.add(name(k)); }
                }
                String rg = CloudAsr.cleanRegion(Json.str(r.get("region"), ""));
                if (!rg.isEmpty()) put("region", rg);
                app.post(() -> { if (got.isEmpty()) Ui.alert(a, "No keys on the PC", "Its Transcribe page has no Groq or Azure Speech key yet."); else Ui.toast(a, "From the PC: " + String.join(" and ", got)); if (done != null) done.run(); });
            } catch (IOException e) { app.post(() -> Ui.alert(a, "Could not ask the PC", MainActivity.explain(e))); }
        });
    }

    // ---------------------------------------------------------------- the work
    static String job(File video) { return "t:" + video.getName(); }

    /** Starts it in the background; DONE runs on the screen's thread when the subtitles are there. */
    static void start(Activity a, File video, String lang, String kind) {
        Uri uri;
        try { uri = Player.videoUri(video); } catch (RuntimeException e) { Ui.toast(a, "The video cannot be opened"); return; }
        Jobs.add(a, new Jobs.Job(job(video), "Subtitles: " + Player.niceName(video), j -> run(j, uri, video, lang, kind)));
        Ui.toast(a, name(kind) + " makes the subtitles. You can go on using the app.");
    }

    private static void run(Jobs.Job j, Uri uri, File video, String lang, String kind) throws IOException {
        App app = App.get();
        Map<String, Object> k = keys();
        String key = Json.str(k.get(kind), ""), region = Json.str(k.get("region"), "");
        File dir = new File(app.getCacheDir(), "asr");
        dir.mkdirs();
        String base = "asr_" + System.currentTimeMillis();
        List<File> made = new ArrayList<>();
        try {
            j.at("Making the sound small", 0);
            File small = MediaCut.smallAudio(app, uri, dir, base, p -> { if (j.cancelled) throw new IllegalStateException("stopped"); j.at("Making the sound small", p * 0.4); });
            made.add(small);
            double total = MediaCut.seconds(small);
            if (total < 0.5) throw new IOException("The video has no sound.");
            int len = PIECE.get(kind), n = Math.max(1, (int) Math.ceil((total - OVER) / len));
            List<Subs.Cue> all = new ArrayList<>();
            String prev = "";
            for (int i = 0; i < n; i++) {
                if (j.cancelled) throw new IOException("stopped");
                double from = i * (double) len, to = Math.min(total, from + len + OVER), done = 0.4 + 0.6 * i / n;
                String what = name(kind) + " is listening" + (n > 1 ? " (" + (i + 1) + " of " + n + ")" : "");
                j.at(what, done);
                File piece = kind.equals("azure") ? MediaCut.adts(small, from, to, new File(dir, base + "_" + i + ".aac")) : n == 1 ? small : MediaCut.audio(app, Uri.fromFile(small), from, to, dir, base + "_" + i);
                made.add(piece);
                List<CloudAsr.Seg> segs = CloudAsr.piece(kind, key, region, piece, lang, prev, s -> {
                    for (int t = s; t > 0 && !j.cancelled; t--) {
                        if (t > 5) j.at(name(kind) + "'s free plan asks to wait " + (t > 90 ? (t / 60 + 1) + " min" : t + " s"), done);
                        try { Thread.sleep(1000); } catch (InterruptedException e) { break; }
                    }
                    return !j.cancelled;
                });
                StringBuilder tail = new StringBuilder();
                for (CloudAsr.Seg s : segs) { s.shift(from); if (s.end < from + len) tail.append(' ').append(s.text.trim()); }
                prev = tail.length() > 180 ? tail.substring(tail.length() - 180).replaceFirst("^\\S*\\s", "") : tail.toString().trim();
                CloudAsr.join(all, CloudAsr.cues(segs), i == 0 ? 0 : from + OVER / 2);
            }
            if (all.isEmpty()) throw new IOException(name(kind) + " heard no speech in it. Is the language right (" + lang.toUpperCase(Locale.ROOT) + ")?");
            String stem = Player.niceName(video);
            File dest = new File(app.videoDir(), stem + "." + lang + ".srt");
            for (int q = 2; dest.exists(); q++) dest = new File(app.videoDir(), stem + "." + lang + q + ".srt");
            Files.write(dest.toPath(), CloudAsr.srt(all).getBytes(StandardCharsets.UTF_8));
            if (app.prefs().getString("vlang_" + video.getName(), "").isEmpty()) app.prefs().edit().putString("vlang_" + video.getName(), lang).apply();
            app.post(() -> Ui.toast(app, "Subtitles are ready: " + stem));
        } finally {
            for (File f : made) //noinspection ResultOfMethodCallIgnored
                f.delete();
        }
    }
}
