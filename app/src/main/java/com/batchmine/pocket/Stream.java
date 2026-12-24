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

    /** The PC's id of a streamed video; "" for one from another address. */
    static String idOf(File f) {
        try {
            String first = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n")[0].trim();
            return first.startsWith(SCHEME) ? first.substring(SCHEME.length()) : "";
        } catch (IOException e) { return ""; }
    }

    /** "pcfile:ID" -> the PC's address of that file now (null when no PC is linked). */
    static String resolve(String line) {
        if (!line.startsWith(SCHEME)) return line;
        PcLink pc = App.get().pc();
        if (pc == null) return null;
        return pc.base + "/api/pocket/file?id=" + PcLink.enc(line.substring(SCHEME.length()).trim()) + "&t=" + PcLink.enc(pc.token);
    }

    static String safe(String s) { return s.replaceAll("[\\\\/:*?\"<>|]", "_").trim(); }

    /**
     * Plays V (an item of the PC's lists: {id, name, subs: [{id, name}], title?}) from the PC, at AT seconds (or where you stopped when
     * AT < 0). PODKEY "show/ep" marks a podcast episode (its position also goes to the PC's podcast list). URL: an address to play
     * instead of the PC's file (a podcast episode the PC has not downloaded).
     */
    static void play(Activity a, Map<String, Object> v, double at, String podKey, String url) { play(a, v, at, podKey, url, null); }

    /** REST: the episodes after it, which play next by themselves (when "next episode by itself" is on). */
    static void play(Activity a, Map<String, Object> v, double at, String podKey, String url, List<Map<String, Object>> rest) {
        App app = App.get();
        PcLink pc = app.pc();
        String name = safe(Json.str(v.get("name"), ""));
        String id = Json.str(v.get("id"), "");
        if (name.isEmpty() || (id.isEmpty() && (url == null || url.isEmpty()))) { Ui.toast(a, "Nothing to play"); return; }
        File have = Vids.local(v, podKey);
        if (have != null && (!have.getName().toLowerCase(Locale.ROOT).endsWith(".vlink") || !isStream(have)) && (rest == null || rest.isEmpty())) { open(a, have, at, null); return; }     // on the phone (a copy, or a link to a file of the phone): no need for the PC
        if (pc == null && (url == null || url.isEmpty()) && (have == null || isStream(have))) { Ui.toast(a, "Link the PC first (Settings → The PC)"); return; }
        boolean copy = have != null && !isStream(have);
        if (!copy) Ui.toast(a, "Opening from the PC…");
        app.bg(() -> {
            try {
                File f = copy ? have : link(v, at, podKey, url);
                java.util.ArrayList<String> queue = new java.util.ArrayList<>();
                if (rest != null && app.flag("autonext", true)) for (Map<String, Object> r : rest) {       // the next few: a copy on the phone, or a link with its subtitles
                    File h = Vids.local(r, null);
                    if (h == null || isStream(h)) {
                        if (pc == null || copy && PcVideos.offline) break;
                        try { h = link(r, -1, null, null); } catch (IOException e) { break; }
                    }
                    queue.add(h.getPath());
                    if (queue.size() >= 3) break;
                }
                app.post(() -> open(a, f, at, queue));
            } catch (IOException e) {
                app.post(() -> Ui.alert(a, "Could not open it", MainActivity.explain(e)));
            }
        });
    }

    /** The small link file for V, with its subtitles copied next to it. Off the screen's thread. */
    static File link(Map<String, Object> v, double at, String podKey, String url) throws IOException {
        App app = App.get();
        PcLink pc = app.pc();
        String name = safe(Json.str(v.get("name"), "")), id = Json.str(v.get("id"), "");
        String series = Json.str(v.get("series"), "");
        long whole = (long) Json.num(v.get("size"), 0);
        File have = Vids.local(v, podKey);
        File link = have != null && Vids.isLink(have) ? have : Vids.place(name, id, whole, series, true);
        if (link == have) Vids.remember(link, name, id, whole);
        String stem = name.contains(".") ? name.substring(0, name.lastIndexOf('.')) : name;
        String target = url != null && !url.isEmpty() ? url : SCHEME + id;
        if (url == null && podKey == null) Convert.ready(id, app.lang());                  // what is in it: a video the phone cannot play is converted from the start
        Files.write(link.toPath(), (target + "\n" + name).getBytes(StandardCharsets.UTF_8));
        if (pc != null) for (Object s : Json.arr(v.get("subs"))) {           // the subtitles: small, copied (they work offline after)
            Map<String, Object> sm = Json.obj(s);
            String sn = safe(Json.str(sm.get("name"), ""));
            if (sn.isEmpty() || !sn.toLowerCase(Locale.ROOT).startsWith(stem.toLowerCase(Locale.ROOT))) continue;
            File sf = Vids.sub(link, name, sn);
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
        Vids.show(link, name, series, ed);
        double pcPos = Json.num(v.get("pos"), 0);
        long pcT = (long) Json.num(v.get("t"), 0);
        if (at < 0 && pcPos > 5 && (pcT == 0 || pcT > app.prefs().getLong("vpost_" + link.getName(), 0)))
            ed.putFloat("vpos_" + link.getName(), (float) pcPos).putLong("vpost_" + link.getName(), pcT == 0 ? System.currentTimeMillis() : pcT);
        ed.apply();
        return link;
    }

    static void open(Activity a, File f, double at, List<String> queue) {
        Intent i = new Intent(a, Player.class);
        i.putExtra("path", f.getPath());
        if (at >= 0) i.putExtra("at", at);
        if (queue != null && !queue.isEmpty()) i.putExtra("queue", queue.toArray(new String[0]));
        a.startActivity(i);
    }

    /** A streamed video (its link file) copied to the phone, keeping its subtitles, marks and position. */
    static void keepCopy(Activity a, File link) {
        String first;
        try { first = new String(Files.readAllBytes(link.toPath()), StandardCharsets.UTF_8).split("\n")[0].trim(); }
        catch (IOException e) { Ui.toast(a, "Could not read the link"); return; }
        if (!first.startsWith(SCHEME)) { Ui.toast(a, "Only videos from the PC can be copied this way"); return; }
        Map<String, Object> v = new java.util.LinkedHashMap<>();
        v.put("id", first.substring(SCHEME.length()));
        v.put("name", Player.videoName(link));
        v.put("series", App.get().prefs().getString("vshow_" + link.getName(), ""));
        copy(a, java.util.Collections.singletonList(v));
    }

    /** Videos of the PC to the phone, one after the other in the background (Jobs); one that stopped goes on where it was. On mobile data it asks first. */
    static void copy(Activity a, List<Map<String, Object>> vs) {
        if (App.get().pc() == null) { Ui.toast(a, "Link the PC first (Settings → The PC)"); return; }
        if (vs.isEmpty()) return;
        long size = 0;
        for (Map<String, Object> v : vs) size += (long) Json.num(v.get("size"), 0);
        Runnable go = () -> {
            copyQuietly(a, vs);
            Ui.toast(a, vs.size() == 1 ? "Copying to the phone. You can go on using the app." : "Copying " + vs.size() + " videos to the phone. You can go on using the app.");
        };
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) a.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        if (cm != null && cm.isActiveNetworkMetered())
            Ui.dialog(a).setTitle("You are on mobile data").setMessage("Copy " + (size > 0 ? Ui.size(size) + " " : "") + "from the PC over it?").setPositiveButton("Copy now", (d, w) -> go.run()).setNegativeButton("Not now", null).show();
        else go.run();
    }

    /** The same with nothing said or asked. */
    static void copyQuietly(android.content.Context a, List<Map<String, Object>> vs) { copyQuietly(a, vs, App.get().lang()); }

    static void copyQuietly(android.content.Context a, List<Map<String, Object>> vs, String lang) {
        for (Map<String, Object> v : vs) Jobs.add(a, job(v, lang));
    }

    static String jobId(Map<String, Object> v) {
        String id = Json.str(v.get("id"), "");
        return "v:" + (id.isEmpty() ? safe(Json.str(v.get("name"), "")).toLowerCase(Locale.ROOT) : id);
    }

    private static Jobs.Job job(Map<String, Object> v, String lang) {
        String name = safe(Json.str(v.get("name"), "video.mp4")), title = Json.str(v.get("title"), "");
        Map<String, Object> kept = new java.util.LinkedHashMap<>();
        kept.put("v", v); kept.put("lang", lang);
        return new Jobs.Job(jobId(v), title.isEmpty() ? com.batchmine.pocket.core.Shows.pretty(name) : title, j -> fetch(j, v, name, lang)).keep("video", kept);
    }

    /** Copies that were not finished when the app was closed go on when it opens again. */
    static void register() { Jobs.maker("video", m -> job(Json.obj(m.get("v")), Json.str(m.get("lang"), App.get().lang()))); }

    private static void fetch(Jobs.Job j, Map<String, Object> v, String name, String lang) throws IOException {
        App app = App.get();
        String id = Json.str(v.get("id"), ""), series = Json.str(v.get("series"), "");
        long size = (long) Json.num(v.get("size"), 0);
        File have = Vids.local(v, null), dest;
        if (have != null && !Vids.isLink(have)) { dest = have; Vids.remember(dest, name, id, size); }
        else if (have != null && name.contains(".")) {                        // it was streamed before: the copy has the link's name, so its subtitles fit
            dest = new File(app.videoDir(), Player.niceName(have) + name.substring(name.lastIndexOf('.')));
            Vids.remember(dest, name, id, size);
        } else dest = Vids.place(name, id, size, series, false);
        if (size > 0 && app.videoDir().getUsableSpace() < size - new File(dest.getPath() + ".part").length() + (100L << 20)) throw new IOException("There is not enough room on the phone for it (" + Ui.size(size) + ").");
        int h = Convert.copyHeight(Json.str(v.get("id"), ""), lang);
        if (h > 0) { Convert.fetch(j, v, name, lang, h); return; }
        IOException last = null;
        for (int go = 0; go < 6 && !j.cancelled; go++) {                    // the Wi-Fi went away for a moment: it goes on where it was
            PcLink pc = app.pc();
            if (pc == null) throw new IOException("the PC is not linked any more");
            try {
                j.at("From the PC", 0);
                for (Object s : Json.arr(v.get("subs"))) {
                    Map<String, Object> sm = Json.obj(s);
                    pc.download("/api/pocket/file?id=" + PcLink.enc(Json.str(sm.get("id"), "")), Vids.sub(dest, name, Json.str(sm.get("name"), "sub.srt")), null);
                }
                pc.download("/api/pocket/file?id=" + PcLink.enc(Json.str(v.get("id"), "")), dest, new PcLink.Bytes() {
                    @Override public void progress(long done, long total) { j.at(Ui.size(done) + (total > 0 ? " of " + Ui.size(total) : ""), total > 0 ? done / (double) total : 0); }
                    @Override public boolean cancelled() { return j.cancelled; }
                });
                last = null;
                break;
            } catch (IOException e) {
                last = e;
                if (j.cancelled || String.valueOf(e.getMessage()).contains("answered 4")) break;
                try { Thread.sleep(3000L << go); } catch (InterruptedException x) { break; }
            }
        }
        if (j.cancelled) throw new IOException("stopped");
        if (last != null) throw last;
        name = dest.getName();                                               // from here on: its name on the phone
        File link = new File(app.videoDir(), Player.niceName(dest) + ".vlink");
        SharedPreferences sp = app.prefs();
        SharedPreferences.Editor ed = sp.edit();
        if (link.isFile() && isStream(link)) {                               // it was streamed before: the copy takes its place, with where you were
            Map<String, ?> all = sp.getAll();
            for (String k : new String[]{"vpos_", "vpost_", "vlang_", "vdone_", "vdur_", "vtitle_", "vpod_", "vshow_", "mk_"}) {
                Object val = all.get(k + link.getName());
                if (val instanceof java.util.Set) { @SuppressWarnings("unchecked") java.util.Set<String> set = (java.util.Set<String>) val; ed.putStringSet(k + name, set); }
                else if (val instanceof Float) ed.putFloat(k + name, (Float) val);
                else if (val instanceof Long) ed.putLong(k + name, (Long) val);
                else if (val instanceof Boolean) ed.putBoolean(k + name, (Boolean) val);
                else if (val instanceof String) ed.putString(k + name, (String) val);
            }
            //noinspection ResultOfMethodCallIgnored
            link.delete();
        } else {
            double pos = Json.num(v.get("pos"), 0);
            long t = (long) Json.num(v.get("t"), 0);
            if (pos > 5 && t > sp.getLong("vpost_" + name, 0)) ed.putFloat("vpos_" + name, (float) pos).putLong("vpost_" + name, t);
            if (Json.bool(v.get("done"), false)) ed.putBoolean("vdone_" + name, true);
        }
        Vids.show(dest, Player.videoName(dest), series, ed);
        if (sp.getString("vlang_" + name, "").isEmpty()) ed.putString("vlang_" + name, lang);
        ed.apply();
    }
}
