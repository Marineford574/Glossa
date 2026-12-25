package com.batchmine.pocket;

import android.app.Activity;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.YtPick;

import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A YouTube video straight onto the phone, without the PC (25 Dec 2026): yt-dlp (YtDlp) fetches picture and sound, Android puts them into one
 * MP4, and the subtitles in the language come along. One job per video: it shows how far it is, can be stopped, and goes on where it was.
 */
final class YtGet {
    private YtGet() { }

    /** Puts picture and sound together; replaced in the tests, which have no Android media code. */
    interface Joiner { void join(File video, File audio, File out, YtDlp.Stop stop) throws IOException; }
    static Joiner joiner = YtGet::join;

    static void register() { Jobs.maker("youtube", m -> job(null, Json.str(m.get("url"), ""), Json.str(m.get("lang"), ""), Json.str(m.get("title"), ""))); }

    static boolean can(String url) { return YtDlp.here() && !YtPick.idOf(url).isEmpty(); }

    static File have(String url) {
        String id = YtPick.idOf(url);
        if (!id.isEmpty()) for (File f : Vids.all()) if (f.getName().contains("[" + id + "]") && !Vids.isLink(f)) return f;
        return null;
    }

    static void get(Activity a, String url, String lang, String title) {
        if (have(url) != null) { Ui.toast(a, "It is on the phone already, under Videos."); return; }
        if (PcPods.metered(a) && !Ui.gone(a)) {
            Ui.dialog(a).setTitle("Use mobile data?").setMessage("The phone is not on Wi-Fi. A video of 10 minutes takes about 100 MB.")
                    .setPositiveButton("Download", (d, w) -> start(a, url, lang, title)).setNegativeButton("Cancel", null).show();
            return;
        }
        start(a, url, lang, title);
    }

    /** A video by its address, for a phone on its own: YouTube's app gives it under Share → Copy link. */
    static void byLink(MainActivity a) {
        android.widget.EditText t = Ui.input(a, "", "https://youtu.be/…");
        t.setSingleLine(true);
        android.widget.LinearLayout box = Ui.col(a);
        box.setPadding(Ui.dp(a, 20), Ui.dp(a, 8), Ui.dp(a, 20), 0);
        box.addView(t);
        box.addView(Ui.hint(a, "Or share the video from the YouTube app to Glossa Pocket."));
        Ui.dialog(a).setTitle("Link of a YouTube video").setView(box).setNegativeButton("Cancel", null).setPositiveButton("Download", (d, w) -> {
            String url = t.getText().toString().trim();
            if (!url.isEmpty() && !url.contains("://")) url = "https://" + url;
            if (can(url)) get(a, url, App.get().lang(), ""); else Ui.toast(a, "That is not the link of a YouTube video.");
        }).show();
    }

    private static void start(Activity a, String url, String lang, String title) {
        Jobs.add(a, job(new WeakReference<>(a), url, lang, title));
        Ui.toast(a, "The phone downloads it. You can go on using the app.");
    }

    static Jobs.Job job(WeakReference<Activity> page, String url, String lang, String title) {
        Map<String, Object> kept = new LinkedHashMap<>();
        kept.put("url", url); kept.put("lang", lang); kept.put("title", title);
        return new Jobs.Job("y:" + YtPick.idOf(url), title.isEmpty() ? "Video from YouTube" : title, Jobs.COPY, j -> {
            try { fetch(j, YtPick.idOf(url), lang); }
            catch (IOException e) { if (!j.cancelled && page != null) offerPc(page.get(), url, lang); throw e; }
        }).keep("youtube", kept);
    }

    /** The PC has your YouTube sign-in and more ways to get a video. */
    private static void offerPc(Activity a, String url, String lang) {
        App app = App.get();
        if (!(a instanceof MainActivity) || app.pc() == null) return;
        app.post(() -> { if (!Ui.gone(a)) Snack.show(a, "The phone could not get the video from YouTube.", "Use the PC", () -> { Jobs.cancel("y:" + YtPick.idOf(url)); ((MainActivity) a).downloadFromLink(url, lang); }, null, null); });
    }

    private static File dir(String id) { return new File(YtDlp.cache(), "v_" + id); }

    private static void fetch(Jobs.Job j, String id, String lang) throws IOException {
        App app = App.get();
        YtDlp.Stop stop = () -> j.cancelled;
        j.at("Getting the downloader ready", 0);
        YtDlp.ready();
        YtDlp.update(false);
        File d = dir(id), info = new File(d, "info.json");
        File[] left = YtDlp.cache().listFiles((x, n) -> n.startsWith("v_"));                             // halves nobody came back for
        if (left != null) for (File x : left) if (!x.equals(d) && System.currentTimeMillis() - x.lastModified() > 3L * 86400000) wipe(x);
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("There is no room left on the phone.");
        j.at("Asking YouTube", 0);
        StringBuilder out = new StringBuilder(), err = new StringBuilder();
        List<String> ask = Arrays.asList("--dump-single-json", "--no-playlist", "https://www.youtube.com/watch?v=" + id);
        if (YtDlp.run(ask, s -> out.append(s).append('\n'), err, stop) != 0 && YtDlp.update(true)) {      // YouTube changed something, and there is a newer yt-dlp
            out.setLength(0); err.setLength(0);
            YtDlp.run(ask, s -> out.append(s).append('\n'), err, stop);
        }
        YtPick p;
        try {
            Map<String, Object> m = Json.obj(Json.parse(out.toString()));
            if (Json.arr(m.get("formats")).isEmpty()) throw new IOException(YtPick.why(err.toString()));
            p = YtPick.of(m, lang);
        } catch (RuntimeException e) { throw new IOException(YtPick.why(err.toString())); }
        if (p == null) throw new IOException("YouTube gives this video in no form the phone can keep.");
        if (p.bytes > 0 && app.videoDir().getUsableSpace() < p.bytes * 21 / 10) throw new IOException("There is not enough room on the phone: the video needs " + Ui.size(p.bytes * 2) + " while it is put together.");
        Files.write(info.toPath(), out.toString().getBytes(StandardCharsets.UTF_8));

        File v = part(j, p, d, info, p.video, 0, stop), a = p.audio.isEmpty() ? null : part(j, p, d, info, p.audio, v.length(), stop);
        File done = v;
        if (a != null) {
            j.at("Putting picture and sound together", 0.98);
            done = new File(d, "joined.mp4");
            joiner.join(v, a, done, stop);
        }
        File sub = p.sub.isEmpty() ? null : subs(p, d, info, stop);
        if (j.cancelled) throw new IOException("stopped");
        File dest = Vids.place(p.fileName(), "", done.length(), "", false);
        Files.move(done.toPath(), dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        if (sub != null) Files.move(sub.toPath(), Vids.newSub(dest, lang, "." + p.subExt).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        app.prefs().edit().putString("vlang_" + dest.getName(), lang).apply();
        wipe(d);
        String says = p.title + (sub == null ? " is in Videos. It has no subtitles in " + Kit.langName(lang) + "." : p.auto ? " is in Videos, with YouTube's automatic subtitles." : " is in Videos, with subtitles.");
        app.post(() -> Ui.toast(app, says));
    }

    /** One of the two parts; one that is there from an earlier try is taken as it is, a half one goes on. */
    private static File part(Jobs.Job j, YtPick p, File d, File info, String format, long before, YtDlp.Stop stop) throws IOException {
        File f = new File(d, "f" + format.replaceAll("[^\\w-]", "_"));
        if (f.isFile()) return f;
        StringBuilder err = new StringBuilder();
        List<String> args = Arrays.asList("--load-info-json", info.getPath(), "-f", format, "-o", f.getPath(), "--fixup", "never", "--no-mtime", "--retries", "10", "--newline", "--progress",
                "--progress-template", "download:GL %(progress.downloaded_bytes)s %(progress.total_bytes,progress.total_bytes_estimate)s");
        int code = YtDlp.run(args, s -> {
            String[] x = s.trim().split(" ");
            if (!x[0].equals("GL") || x.length < 3) return;
            long got = (long) number(x[1]), all = (long) number(x[2]), of = p.bytes > 0 ? p.bytes : all;
            j.at(Ui.size(before + got) + (of > 0 ? " of " + Ui.size(of) : ""), of > 0 ? 0.97 * (before + got) / of : 0);
        }, err, stop);
        if (code != 0 || !f.isFile()) throw new IOException(YtPick.why(err.toString()));
        return f;
    }

    private static double number(String s) { try { return Double.parseDouble(s); } catch (NumberFormatException e) { return 0; } }

    /** The subtitles; without them the video comes all the same. */
    private static File subs(YtPick p, File d, File info, YtDlp.Stop stop) throws IOException {
        List<String> args = Arrays.asList("--load-info-json", info.getPath(), "--skip-download", p.auto ? "--write-auto-subs" : "--write-subs", "--sub-langs", p.sub, "--sub-format", p.subExt, "-o", new File(d, "s").getPath());
        YtDlp.run(args, s -> { }, new StringBuilder(), stop);
        File[] fs = d.listFiles((x, n) -> n.startsWith("s.") && n.endsWith("." + p.subExt));
        return fs == null || fs.length == 0 || fs[0].length() < 20 ? null : fs[0];
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    private static void wipe(File d) {
        File[] fs = d.listFiles();
        if (fs != null) for (File f : fs) f.delete();
        d.delete();
    }

    // ---------------------------------------------------------------- picture and sound into one file
    private static void join(File video, File audio, File out, YtDlp.Stop stop) throws IOException {
        MediaExtractor[] ex = {new MediaExtractor(), new MediaExtractor()};
        MediaMuxer mux = null;
        boolean on = false, ok = false;
        try {
            mux = new MediaMuxer(out.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int[] to = new int[2];
            int room = 1 << 20;
            for (int k = 0; k < 2; k++) {
                ex[k].setDataSource((k == 0 ? video : audio).getPath());
                MediaFormat f = null;
                for (int i = 0; i < ex[k].getTrackCount() && f == null; i++) {
                    MediaFormat t = ex[k].getTrackFormat(i);
                    if (String.valueOf(t.getString(MediaFormat.KEY_MIME)).startsWith(k == 0 ? "video/" : "audio/")) { f = t; ex[k].selectTrack(i); }
                }
                if (f == null) throw new IOException(k == 0 ? "The download has no picture." : "The download has no sound.");
                if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) room = Math.max(room, f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
                to[k] = mux.addTrack(f);
            }
            mux.start();
            on = true;
            ByteBuffer b = ByteBuffer.allocateDirect(Math.min(room, 16 << 20));
            MediaCodec.BufferInfo bi = new MediaCodec.BufferInfo();
            long n = 0;
            while (true) {
                long tv = ex[0].getSampleTime(), ta = ex[1].getSampleTime();
                if (tv < 0 && ta < 0) break;
                int k = tv < 0 ? 1 : ta < 0 ? 0 : tv <= ta ? 0 : 1;
                int size = ex[k].readSampleData(b, 0);
                if (size < 0) break;
                bi.set(0, size, ex[k].getSampleTime(), (ex[k].getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                mux.writeSampleData(to[k], b, bi);
                ex[k].advance();
                if (++n % 500 == 0 && stop.stopped()) throw new IOException("stopped");
            }
            ok = n > 0;
        } catch (RuntimeException e) { throw new IOException("The phone could not put picture and sound together: " + e.getMessage(), e); }
        finally {
            for (MediaExtractor e : ex) e.release();
            if (mux != null) {
                try { if (on) mux.stop(); } catch (RuntimeException e) { ok = false; }
                mux.release();
            }
            if (!ok) //noinspection ResultOfMethodCallIgnored
                out.delete();
        }
        if (!ok) throw new IOException("The phone could not put picture and sound together.");
    }
}
