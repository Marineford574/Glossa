package com.batchmine.pocket;

import com.batchmine.pocket.core.Unpack;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * yt-dlp on the phone itself (25 Dec 2026, "is there a way to get those videos downloaded on the phone without pc"). The app carries Python,
 * QuickJS (YouTube's pages want JavaScript) and a yt-dlp, from the library youtubedl-android; Python is unpacked once, the first time it is
 * needed. YouTube changes often, so yt-dlp itself is fetched anew from its own releases on GitHub: once a week, and when a video fails.
 */
final class YtDlp {
    private YtDlp() { }

    /** What a run printed; replaced in the tests. */
    interface Runner { int run(List<String> args, Lines out, StringBuilder err, Stop stop) throws IOException; }
    interface Lines { void line(String s); }
    interface Stop { boolean stopped(); }

    static Runner runner = YtDlp::process;
    private static final String SITE = "https://github.com/yt-dlp/yt-dlp/releases/";
    private static final long WEEK = 7L * 86400000;

    private static File home() { return new File(App.get().getNoBackupFilesDir(), "ytdlp"); }

    private static File natives(String name) { return new File(App.get().getApplicationInfo().nativeLibraryDir, name); }

    /** The parts are in this app (they are left out for a phone with another kind of processor). */
    static boolean here() { return test || natives("libpython.so").isFile() && natives("libpython.zip.so").isFile(); }

    static boolean test;                                         // a test's runner needs no parts

    private static File bundled() { return new File(home(), "yt-dlp"); }

    private static File newer() { return new File(home(), "yt-dlp.new"); }

    static File cache() { return new File(App.get().getCacheDir(), "ytdlp"); }

    /** Unpacks what the app carries, when this version of the app has not done it yet. */
    static synchronized void ready() throws IOException {
        if (test) return;
        if (!here()) throw new IOException("This phone's processor cannot run the downloader.");
        File zip = natives("libpython.zip.so"), mark = new File(home(), "unpacked");
        String now = zip.length() + " " + new File(App.get().getPackageCodePath()).lastModified();       // (another one after each update of the app)
        try { if (new String(Files.readAllBytes(mark.toPath()), StandardCharsets.UTF_8).equals(now)) return; } catch (IOException ignored) { }
        File py = new File(home(), "python");
        wipe(py);
        if (!home().isDirectory() && !home().mkdirs()) throw new IOException("no room for the downloader");
        Unpack.to(zip, py);
        try (InputStream in = App.get().getResources().openRawResource(com.yausername.youtubedl_android.R.raw.ytdlp)) { Files.copy(in, bundled().toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
        Files.write(mark.toPath(), now.getBytes(StandardCharsets.UTF_8));
    }

    private static void wipe(File f) throws IOException {
        if (!Files.exists(f.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;
        if (!Files.isSymbolicLink(f.toPath())) { File[] in = f.listFiles(); if (in != null) for (File x : in) wipe(x); }
        Files.delete(f.toPath());
    }

    /** Runs yt-dlp. OUT gets each line it prints; what it says about errors is added to ERR. -> its exit code */
    static int run(List<String> args, Lines out, StringBuilder err, Stop stop) throws IOException { return runner.run(args, out, err, stop); }

    private static int process(List<String> args, Lines out, StringBuilder err, Stop stop) throws IOException { return process(newer().isFile() ? newer() : bundled(), args, out, err, stop); }

    private static int process(File ytdlp, List<String> args, Lines out, StringBuilder err, Stop stop) throws IOException {
        String usr = new File(home(), "python/usr").getPath();
        List<String> cmd = new ArrayList<>(Arrays.asList(natives("libpython.so").getPath(), ytdlp.getPath(), "--ignore-config", "--no-warnings", "--cache-dir", cache().getPath(),
                "--js-runtimes", "quickjs:" + natives("libqjs.so").getPath()));
        cmd.addAll(args);
        ProcessBuilder pb = new ProcessBuilder(cmd);
        Map<String, String> env = pb.environment();
        env.put("LD_LIBRARY_PATH", usr + "/lib");
        env.put("SSL_CERT_FILE", usr + "/etc/tls/cert.pem");
        env.put("PATH", System.getenv("PATH") + ":" + App.get().getApplicationInfo().nativeLibraryDir);
        env.put("PYTHONHOME", usr);
        env.put("PYTHONIOENCODING", "utf-8");
        env.put("HOME", usr);
        env.put("TMPDIR", App.get().getCacheDir().getPath());
        Process p = pb.start();
        Thread errs = new Thread(() -> read(p.getErrorStream(), s -> { synchronized (err) { if (err.length() < 20000) err.append(s).append('\n'); } }), "ytdlp-err");
        errs.start();
        Thread watch = new Thread(() -> {                        // (the reading below does not notice a stop while nothing is printed)
            try { while (p.isAlive()) { if (stop.stopped()) { p.destroy(); return; } Thread.sleep(300); } } catch (InterruptedException ignored) { }
        }, "ytdlp-stop");
        watch.start();
        try {
            read(p.getInputStream(), out);
            int code = p.waitFor();
            errs.join(3000);
            if (stop.stopped()) throw new IOException("stopped");
            return code;
        } catch (InterruptedException e) { throw new IOException("stopped"); }
        finally { p.destroy(); }
    }

    private static void read(InputStream in, Lines to) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) { for (String s; (s = r.readLine()) != null; ) to.line(s); }
        catch (IOException ignored) { }                          // the process was stopped
    }

    // ---------------------------------------------------------------- the newest yt-dlp
    /** Fetches a newer yt-dlp when there is one. NOW: a video just failed; otherwise once a week. True when it is another one than before. */
    static synchronized boolean update(boolean now) {
        if (test) return false;
        android.content.SharedPreferences sp = App.get().prefs();
        long last = sp.getLong("ytdlp_asked", 0), t = System.currentTimeMillis();
        if (t - last < (now ? 3600000L : WEEK) && t >= last) return false;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(SITE + "latest").openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000); c.setReadTimeout(20000);
            String to = String.valueOf(c.getHeaderField("Location")), v = to.substring(to.lastIndexOf('/') + 1);
            c.disconnect();
            if (!v.matches("[\\d.]{8,20}")) return false;
            boolean same = v.equals(sp.getString("ytdlp_version", "")) && newer().isFile();
            if (!same) {
                byte[] got = get(SITE + "download/" + v + "/yt-dlp"), sums = get(SITE + "download/" + v + "/SHA2-256SUMS");
                StringBuilder hex = new StringBuilder();
                for (byte b : MessageDigest.getInstance("SHA-256").digest(got)) hex.append(String.format("%02x", b));
                if (!new String(sums, StandardCharsets.UTF_8).contains(hex + "  yt-dlp\n")) return false;
                File f = new File(home(), "yt-dlp.part");
                try (OutputStream out = new FileOutputStream(f)) { out.write(got); }
                StringBuilder said = new StringBuilder();
                if (process(f, java.util.Collections.singletonList("--version"), said::append, new StringBuilder(), () -> false) != 0 || !said.toString().trim().startsWith(v.substring(0, 8))) {     // it wants a newer Python than the app has: the old one stays
                    Files.deleteIfExists(f.toPath());
                    sp.edit().putLong("ytdlp_asked", t).apply();
                    return false;
                }
                Files.move(f.toPath(), newer().toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            sp.edit().putLong("ytdlp_asked", t).putString("ytdlp_version", v).apply();
            return !same;
        } catch (IOException | java.security.GeneralSecurityException | RuntimeException e) { android.util.Log.w("Glossa", "yt-dlp was not updated", e); return false; }
    }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();     // (GitHub sends on to its own store, https to https)
        c.setConnectTimeout(15000); c.setReadTimeout(60000);
        try (InputStream in = c.getInputStream()) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > 60_000_000) throw new IOException("too big"); }
            return o.toByteArray();
        } finally { c.disconnect(); }
    }
}
