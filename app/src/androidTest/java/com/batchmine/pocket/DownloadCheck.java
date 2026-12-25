package com.batchmine.pocket;

import android.app.Activity;
import android.app.Instrumentation;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Bundle;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Tries the YouTube downloader on a real Android (25 Dec 2026), in GitHub's emulator check: the Python in the app starts, yt-dlp fetches a
 * video's two parts and its subtitles from a little server in here, and Android puts them together. Then a real video of YouTube, whose
 * result is only written down, because YouTube often refuses GitHub's computers.
 */
public class DownloadCheck extends Instrumentation {
    private static final String OWN = "glossacheck", REAL = "jNQXAC9IVRw";
    private final Bundle says = new Bundle();

    @Override public void onCreate(Bundle b) { super.onCreate(b); start(); }

    @Override public void onStart() {
        super.onStart();
        try {
            YtDlp.ready();
            StringBuilder out = new StringBuilder(), err = new StringBuilder();
            int code = YtDlp.run(java.util.Collections.singletonList("--version"), out::append, err, () -> false);
            says.putString("version", code + " " + out + " " + err);
            says.putString("own", own());
            says.putString("downloader", "works");
        } catch (Exception | LinkageError e) { says.putString("downloader", "broken: " + android.util.Log.getStackTraceString(e)); }
        car();
        try {                                                      // Google's translator: only written down, it needs Google's servers
            Rough.engine.fetch("it");
            says.putString("rough", String.valueOf(Rough.engine.translate("it", java.util.Collections.singletonList("Il gatto dorme."))));
        } catch (Exception | LinkageError e) { says.putString("rough", String.valueOf(e)); }
        try { says.putString("youtube", fetch(REAL, 240) + ", yt-dlp " + App.get().prefs().getString("ytdlp_version", "as in the app")); }
        catch (Exception | LinkageError e) { says.putString("youtube", String.valueOf(e)); }
        finish(Activity.RESULT_OK, says);
    }

    /** Asks the app for its lists as Android Auto does, plays a sound from them, and looks whether the car's session says so. */
    private void car() {
        android.media.browse.MediaBrowser[] b = {null};
        java.util.concurrent.BlockingQueue<String> q = new java.util.concurrent.LinkedBlockingQueue<>();
        try {
            runOnMainSync(() -> {
                b[0] = new android.media.browse.MediaBrowser(getTargetContext(), new android.content.ComponentName(getTargetContext(), Car.class), new android.media.browse.MediaBrowser.ConnectionCallback() {
                    @Override public void onConnected() { q.add("connected"); }
                    @Override public void onConnectionFailed() { q.add("refused"); }
                }, null);
                b[0].connect();
            });
            String s = q.poll(15, java.util.concurrent.TimeUnit.SECONDS);
            if (!"connected".equals(s)) throw new IOException("the car: " + s);
            runOnMainSync(() -> b[0].subscribe(b[0].getRoot(), new android.media.browse.MediaBrowser.SubscriptionCallback() {
                @Override public void onChildrenLoaded(String id, java.util.List<android.media.browse.MediaBrowser.MediaItem> l) { StringBuilder n = new StringBuilder(); for (android.media.browse.MediaBrowser.MediaItem m : l) n.append(m.getDescription().getTitle()).append(' '); q.add(n.toString().trim()); }
                @Override public void onError(String id) { q.add("error " + id); }
            }));
            s = q.poll(15, java.util.concurrent.TimeUnit.SECONDS);
            if (!"Go on Podcasts Audiobooks".equals(s)) throw new IOException("the lists: " + s);
            says.putString("car", "works: " + s);
        } catch (Exception | LinkageError e) { says.putString("car", "broken: " + android.util.Log.getStackTraceString(e)); }
        finally { runOnMainSync(() -> { if (b[0] != null) b[0].disconnect(); }); }
    }

    /** -> how it ended: "done", or why not. */
    private static String fetch(String id, int seconds) throws InterruptedException {
        Jobs.add(App.get(), YtGet.job(null, "https://www.youtube.com/watch?v=" + id, "en", id));
        for (int k = 0; k < seconds * 5; k++) {
            Jobs.Job j = Jobs.get("y:" + id);
            if (!j.active()) return j.state.equals("done") ? "done" : "failed: " + j.error;
            Thread.sleep(200);
        }
        Jobs.Job j = Jobs.get("y:" + id);
        Jobs.cancel(j.id);
        return "not ready after " + seconds + " s: " + j.note;
    }

    private String own() throws Exception {
        YtDlp.Runner real = YtDlp.runner;
        try (ServerSocket ss = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))) {
            new Thread(() -> { while (!ss.isClosed()) try (Socket s = ss.accept()) { serve(s); } catch (IOException ignored) { } }).start();
            String at = "http://127.0.0.1:" + ss.getLocalPort() + "/";
            String info = "{\"id\":\"" + OWN + "\",\"title\":\"Check\",\"_type\":\"video\",\"extractor\":\"youtube\",\"extractor_key\":\"Youtube\",\"webpage_url\":\"https://www.youtube.com/watch?v=" + OWN + "\",\"language\":\"en\",\"formats\":["
                    + "{\"format_id\":\"140\",\"ext\":\"m4a\",\"url\":\"" + at + "sound.m4a\",\"protocol\":\"https\",\"vcodec\":\"none\",\"acodec\":\"mp4a.40.2\",\"container\":\"m4a_dash\"},"
                    + "{\"format_id\":\"136\",\"ext\":\"mp4\",\"url\":\"" + at + "picture.mp4\",\"protocol\":\"https\",\"vcodec\":\"avc1.4d401f\",\"acodec\":\"none\",\"height\":360,\"width\":640,\"container\":\"mp4_dash\"}],"
                    + "\"automatic_captions\":{\"en-orig\":[{\"ext\":\"srt\",\"url\":\"" + at + "words.srt\"}]}}";
            YtDlp.runner = (args, out, err, stop) -> {
                if (!args.contains("--dump-single-json")) return real.run(args, out, err, stop);
                out.line(info);
                return 0;
            };
            String end = fetch(OWN, 120);
            if (!end.equals("done")) throw new IOException(end);
        } finally { YtDlp.runner = real; }
        File f = YtGet.have("https://youtu.be/" + OWN), sub = new File(f.getPath().replace(".mp4", ".en.srt"));
        if (!new String(Files.readAllBytes(sub.toPath()), StandardCharsets.UTF_8).contains("It works.")) throw new IOException("the subtitles");
        StringBuilder is = new StringBuilder(f.getName() + " " + f.length());
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getPath());
            if (x.getTrackCount() != 2) throw new IOException("tracks: " + x.getTrackCount());
            for (int k = 0; k < 2; k++) {
                MediaFormat m = x.getTrackFormat(k);
                long us = m.getLong(MediaFormat.KEY_DURATION);
                is.append(", ").append(m.getString(MediaFormat.KEY_MIME)).append(' ').append(us / 1000).append(" ms");
                if (Math.abs(us - 6_000_000) > 300_000) throw new IOException("too long or too short: " + is);
            }
        } finally { x.release(); }
        scene(f);
        // the same through the app's player: it starts, and its place moves
        android.content.Intent i = new android.content.Intent(getTargetContext(), Player.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("path", f.getPath()).putExtra("at", 1.5);       // (from a line on: without it the warm-up with the video's words comes first)
        Activity a = startActivitySync(i);
        Thread.sleep(5000);
        runOnMainSync(a::finish);
        Thread.sleep(1500);
        float to = App.get().prefs().getFloat("vpos_" + f.getName(), 0);
        boolean done = App.get().prefs().getBoolean("vdone_" + f.getName(), false);
        is.append(", played to ").append(to).append(done ? " (finished)" : "");
        if (to < 1 && !done) throw new IOException("it did not play: " + is);
        return is.toString();
    }

    /** A card's scene cut out of it with the phone's own encoder: two seconds, half as high. */
    private void scene(File f) {
        File out = new File(getTargetContext().getCacheDir(), "scene_check.mp4");
        try {
            SceneCut.cut(getTargetContext(), android.net.Uri.fromFile(f), 2, 4, 180, "en", out);
            MediaExtractor x = new MediaExtractor();
            StringBuilder is = new StringBuilder(out.length() + " bytes");
            try {
                x.setDataSource(out.getPath());
                if (x.getTrackCount() != 2) throw new IOException("tracks: " + x.getTrackCount());
                for (int k = 0; k < 2; k++) {
                    MediaFormat m = x.getTrackFormat(k);
                    long us = m.getLong(MediaFormat.KEY_DURATION);
                    is.append(", ").append(m.getString(MediaFormat.KEY_MIME)).append(' ').append(us / 1000).append(" ms").append(m.containsKey(MediaFormat.KEY_HEIGHT) ? " " + m.getInteger(MediaFormat.KEY_HEIGHT) + "p" : "");
                    if (Math.abs(us - 2_000_000) > 250_000 || m.containsKey(MediaFormat.KEY_HEIGHT) && m.getInteger(MediaFormat.KEY_HEIGHT) > 184) throw new IOException("not what was asked for: " + is);
                }
            } finally { x.release(); }
            says.putString("scene", "works: " + is);
        } catch (Exception | LinkageError e) { says.putString("scene", "broken: " + android.util.Log.getStackTraceString(e)); }
    }

    private void serve(Socket s) throws IOException {
        InputStream in = s.getInputStream();
        StringBuilder head = new StringBuilder();
        for (int c; head.indexOf("\r\n\r\n") < 0 && (c = in.read()) >= 0; ) head.append((char) c);
        String name = head.toString().split("[ ?]")[1].substring(1);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        if (name.equals("words.srt")) o.write("1\n00:00:01,000 --> 00:00:04,000\nIt works.\n".getBytes(StandardCharsets.UTF_8));
        else try (InputStream f = getContext().getAssets().open(name)) { byte[] b = new byte[8192]; for (int n; (n = f.read(b)) > 0; ) o.write(b, 0, n); }
        s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Length: " + o.size() + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        o.writeTo(s.getOutputStream());
        s.getOutputStream().flush();
    }
}
