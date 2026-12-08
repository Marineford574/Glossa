package com.batchmine.pocket;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Watching (or listening to) something that stays on the PC (8 Dec 2026): a small link file in the videos folder points to the PC's file
 * ("pcfile:ID", made into the PC's address at play time, so a new PC link still works), and its subtitle files are copied next to it.
 * The Player then works as with a copy: coloured, tappable subtitles, the word card, marks, positions (synced by file name).
 * Cards from a streamed video are made by the PC, with its sound and picture.
 * Works wherever the PC answers: the same Wi-Fi, or anywhere over Tailscale.
 */
final class Stream {
    private Stream() { }

    static final String SCHEME = "pcfile:";

    static boolean isStream(File f) {
        if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".vlink")) return false;
        try {
            String first = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n")[0].trim();
            return first.startsWith(SCHEME) || first.startsWith("http://") || first.startsWith("https://");
        } catch (IOException e) { return false; }
    }

    /** "pcfile:ID" -> the PC's address of that file now (null when no PC is linked). */
    static String resolve(String line) {
        if (!line.startsWith(SCHEME)) return line;
        PcLink pc = App.get().pc();
        if (pc == null) return null;
        return pc.base + "/api/pocket/file?id=" + PcLink.enc(line.substring(SCHEME.length()).trim()) + "&t=" + PcLink.enc(pc.token);
    }

    static String safe(String s) { return s.replaceAll("[\\\\/:*?\"<>|]", "_").trim(); }

    /** The file on the phone for NAME: a real copy wins over a link. */
    static File local(String name) {
        File[] fs = App.get().videoDir().listFiles((d, n) -> Player.isVideo(n));
        File link = null;
        if (fs != null) for (File f : fs) {
            if (!Player.videoName(f).equalsIgnoreCase(name)) continue;
            if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".vlink")) return f;
            link = f;
        }
        return link;
    }

    /**
     * Plays V (an item of the PC's lists: {id, name, subs: [{id, name}], title?}) from the PC, at AT seconds (or where you stopped when
     * AT < 0). PODKEY "show/ep" marks a podcast episode (its position also goes to the PC's podcast list). URL: an address to play
     * instead of the PC's file (a podcast episode the PC has not downloaded).
     */
    static void play(Activity a, Map<String, Object> v, double at, String podKey, String url) {
        App app = App.get();
        PcLink pc = app.pc();
        String name = safe(Json.str(v.get("name"), ""));
        String id = Json.str(v.get("id"), "");
        if (name.isEmpty() || (id.isEmpty() && (url == null || url.isEmpty()))) { Ui.toast(a, "Nothing to play"); return; }
        File have = local(name);
        if (have != null && (!have.getName().toLowerCase(Locale.ROOT).endsWith(".vlink") || !isStream(have))) { open(a, have, at); return; }     // on the phone (a copy, or a link to a file of the phone): no need for the PC
        if (pc == null && (url == null || url.isEmpty())) { Ui.toast(a, "Link the PC first (Settings → The PC)"); return; }
        Ui.toast(a, "Opening from the PC…");
        app.bg(() -> {
            try {
                File dir = app.videoDir();
                String stem = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
                File link = have != null ? have : new File(dir, stem + ".vlink");
                String target = url != null && !url.isEmpty() ? url : SCHEME + id;
                Files.write(link.toPath(), (target + "\n" + name).getBytes(StandardCharsets.UTF_8));
                if (pc != null) for (Object s : Json.arr(v.get("subs"))) {           // the subtitles: small, copied (they work offline after)
                    Map<String, Object> sm = Json.obj(s);
                    String sn = safe(Json.str(sm.get("name"), ""));
                    if (sn.isEmpty() || !sn.toLowerCase(Locale.ROOT).startsWith(stem.toLowerCase(Locale.ROOT))) continue;
                    File sf = new File(dir, sn);
                    long size = (long) Json.num(sm.get("size"), -1);
                    if (sf.isFile() && (size < 0 || sf.length() == size)) continue;
                    try { pc.download("/api/pocket/file?id=" + PcLink.enc(Json.str(sm.get("id"), "")), sf, null); }
                    catch (IOException e) { app.report("subtitle " + sn + " not copied", e); }
                }
                SharedPreferences.Editor ed = app.prefs().edit();
                if (app.prefs().getString("vlang_" + link.getName(), "").isEmpty()) ed.putString("vlang_" + link.getName(), app.lang());
                ed.putBoolean("vstream_" + link.getName(), true);
                String title = Json.str(v.get("title"), "");
                if (!title.isEmpty()) ed.putString("vtitle_" + link.getName(), title);
                if (podKey != null && !podKey.isEmpty()) ed.putString("vpod_" + link.getName(), podKey);
                String series = Json.str(v.get("series"), "");
                if (!series.isEmpty() && com.batchmine.pocket.core.Shows.of(name).show.isEmpty() && app.prefs().getString("vshow_" + link.getName(), "").isEmpty())
                    ed.putString("vshow_" + link.getName(), series);
                double pcPos = Json.num(v.get("pos"), 0);
                long pcT = (long) Json.num(v.get("t"), 0);
                if (at < 0 && pcPos > 5 && (pcT == 0 || pcT > app.prefs().getLong("vpost_" + link.getName(), 0)))
                    ed.putFloat("vpos_" + link.getName(), (float) pcPos).putLong("vpost_" + link.getName(), pcT == 0 ? System.currentTimeMillis() : pcT);
                ed.apply();
                app.post(() -> open(a, link, at));
            } catch (IOException e) {
                app.post(() -> Ui.alert(a, "Could not open it", MainActivity.explain(e)));
            }
        });
    }

    static void open(Activity a, File f, double at) {
        Intent i = new Intent(a, Player.class);
        i.putExtra("path", f.getPath());
        if (at >= 0) i.putExtra("at", at);
        a.startActivity(i);
    }

    /** A copy of a streamed video on the phone (for offline), keeping its subtitles, marks and position. */
    static void keepCopy(MainActivity a, File link, Runnable done) {
        App app = App.get();
        PcLink pc = app.pc();
        String first;
        try { first = new String(Files.readAllBytes(link.toPath()), StandardCharsets.UTF_8).split("\n")[0].trim(); }
        catch (IOException e) { Ui.toast(a, "Could not read the link"); return; }
        if (!first.startsWith(SCHEME) || pc == null) { Ui.toast(a, "Only videos from the PC can be copied this way"); return; }
        String name = Player.videoName(link);
        File dest = new File(app.videoDir(), safe(name));
        Ui.toast(a, "Copying " + name + " to the phone…");
        app.bg(() -> {
            try {
                pc.download("/api/pocket/file?id=" + PcLink.enc(first.substring(SCHEME.length())), dest, null);
                SharedPreferences sp = app.prefs();
                SharedPreferences.Editor ed = sp.edit();
                for (String k : new String[]{"vpos_", "vpost_", "vlang_", "vdone_", "vdur_", "vtitle_", "vpod_"}) {
                    Object val = sp.getAll().get(k + link.getName());
                    if (val instanceof Float) ed.putFloat(k + dest.getName(), (Float) val);
                    else if (val instanceof Long) ed.putLong(k + dest.getName(), (Long) val);
                    else if (val instanceof Boolean) ed.putBoolean(k + dest.getName(), (Boolean) val);
                    else if (val instanceof String) ed.putString(k + dest.getName(), (String) val);
                }
                ed.apply();
                //noinspection ResultOfMethodCallIgnored
                link.delete();
                app.post(() -> { Ui.toast(a, name + " is on the phone now"); if (done != null) done.run(); });
            } catch (IOException e) {
                app.post(() -> Ui.alert(a, "Could not copy", MainActivity.explain(e)));
            }
        });
    }

    /** Several videos of the PC copied one after another (Watch → Videos on the PC → Copy the next …). */
    static void copyMany(MainActivity a, List<Map<String, Object>> vs, Runnable done) {
        App app = App.get();
        PcLink pc = app.pc();
        if (pc == null || vs.isEmpty()) return;
        android.widget.ProgressBar bar = new android.widget.ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        android.widget.TextView msg = Ui.text(a, "", 14, Ui.TEXT);
        android.widget.LinearLayout box = Ui.col(a);
        box.setPadding(Ui.dp(a, 20), Ui.dp(a, 10), Ui.dp(a, 20), 0);
        box.addView(msg);
        box.addView(bar);
        final boolean[] cancel = {false};
        android.app.AlertDialog dlg = Ui.dialog(a).setTitle("Copying for offline").setView(box).setCancelable(false)
                .setNegativeButton("Stop (kept: it continues next time)", (d, w) -> cancel[0] = true).show();
        a.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        app.bg(() -> {
            int ok = 0;
            String err = null;
            for (int k = 0; k < vs.size() && !cancel[0]; k++) {
                Map<String, Object> v = vs.get(k);
                String name = safe(Json.str(v.get("name"), "video.mp4"));
                final int no = k + 1;
                app.post(() -> { msg.setText(no + " of " + vs.size() + ": " + name); bar.setProgress(0); });
                try {
                    for (Object s : Json.arr(v.get("subs"))) {
                        Map<String, Object> sm = Json.obj(s);
                        pc.download("/api/pocket/file?id=" + PcLink.enc(Json.str(sm.get("id"), "")), new File(app.videoDir(), safe(Json.str(sm.get("name"), "sub.srt"))), null);
                    }
                    pc.download("/api/pocket/file?id=" + PcLink.enc(Json.str(v.get("id"), "")), new File(app.videoDir(), name), new PcLink.Bytes() {
                        @Override public void progress(long done, long total) { app.post(() -> bar.setProgress(total > 0 ? (int) (done * 1000 / total) : 0)); }
                        @Override public boolean cancelled() { return cancel[0]; }
                    });
                    app.prefs().edit().putString("vlang_" + name, app.lang()).apply();
                    File old = new File(app.videoDir(), name.contains(".") ? name.substring(0, name.lastIndexOf('.')) + ".vlink" : name + ".vlink");
                    //noinspection ResultOfMethodCallIgnored
                    if (old.isFile()) old.delete();                               // it was streamed before: the copy takes its place
                    ok++;
                } catch (IOException e) {
                    if (!cancel[0]) err = MainActivity.explain(e);
                    break;
                }
            }
            final int got = ok;
            final String why = err;
            app.post(() -> {
                Ui.dismiss(dlg);
                a.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if (why != null) Ui.alert(a, "Stopped after " + got + " of " + vs.size(), why);
                else Ui.toast(a, got + " of " + vs.size() + " copied: they play without the PC now");
                if (done != null) done.run();
            });
        });
    }
}
