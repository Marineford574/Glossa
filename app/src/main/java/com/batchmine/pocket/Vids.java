package com.batchmine.pocket;

import android.content.SharedPreferences;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Shows;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Which video is which (24 Dec 2026). Everything about a video (where you stopped, marks, subtitles, language) is kept under its file name on
 * the phone, and "01.mkv" is the name of many videos. So each video gets a file name of its own here ("01 (Naruto).mkv" when "01.mkv" is
 * taken by another one), and what is needed to tell them apart is remembered: the PC's id of the file (vid_), its size (vsize_) and the name
 * it has on the PC (vname_).
 */
final class Vids {
    private Vids() { }

    private static SharedPreferences sp() { return App.get().prefs(); }

    static File[] all() {
        File[] fs = App.get().videoDir().listFiles((d, n) -> Player.isVideo(n));
        if (fs == null) return new File[0];
        java.util.Arrays.sort(fs);                                            // (the phone lists them in any order; what is found must not depend on it)
        return fs;
    }

    static boolean isLink(File f) { return f.getName().toLowerCase(Locale.ROOT).endsWith(".vlink"); }

    private static String stemOf(String n) { return n.replaceAll("\\.[^.]+$", ""); }

    /** The PC's id of the video F, or "" when it did not come from the PC (or from a build that did not remember it). */
    static String idOf(File f) {
        String id = sp().getString("vid_" + f.getName(), "");
        if (!id.isEmpty() || !isLink(f)) return id;
        id = Stream.idOf(f);
        if (!id.isEmpty()) return id;
        File c = Convert.fileOf(f);                                           // converted by the PC: that file is called by the id
        return c == null ? "" : stemOf(c.getName());
    }

    /** What the PC calls F when the phone speaks to it: by its id (nothing to mix up), else by its name. */
    static String forPc(File f) {
        String id = sp().getBoolean("pc_ids", false) ? idOf(f) : "";
        return id.isEmpty() ? Player.videoName(f) : "id:" + id;
    }

    /** Whether several of the videos FS have the PC name of F (then its name alone says nothing). */
    static boolean twice(File f, File[] fs) {
        String n = Player.videoName(f);
        int k = 0;
        for (File x : fs) if (Player.videoName(x).equalsIgnoreCase(n)) k++;
        return k > 1;
    }

    /** Whether F is the video {name, id, size} of the PC; POD: "show/ep" of a podcast episode, else null. */
    static boolean same(File f, String name, String id, long size, String pod) {
        String mine = sp().getString("vpod_" + f.getName(), "");
        if (!mine.isEmpty() || pod != null && !pod.isEmpty()) return mine.equals(pod == null ? "" : pod);
        String fid = idOf(f);
        if (!fid.isEmpty() && !id.isEmpty()) {
            if (fid.equals(id)) return true;
            if (PcVideos.has(App.get().lang(), fid)) return false;            // two different ones on the PC
        }                                                                     // (else: the PC does not know that id any more, so the file was moved there)
        if (!Player.videoName(f).equalsIgnoreCase(name)) return false;
        if (!isLink(f) && size > 0 && f.length() == size) return true;
        return !PcVideos.twice(App.get().lang(), name);
    }

    /** The file on the phone for the PC's video V (a copy before a link), or null. */
    static File local(Map<String, Object> v, String pod) {
        String name = Stream.safe(Json.str(v.get("name"), "")), id = Json.str(v.get("id"), "");
        long size = (long) Json.num(v.get("size"), 0);
        File best = null;
        int top = -1;
        for (File f : all()) {
            if (!same(f, name, id, size, pod)) continue;
            int n = (isLink(f) ? 0 : 4) + (!id.isEmpty() && id.equals(idOf(f)) ? 2 : 0) + (isLink(f) && Stream.isStream(f) ? 0 : 1);       // known by its id before one that only has the name
            if (n > top) { top = n; best = f; }
        }
        return best;
    }

    /** The one of FS that the PC calls WANT with the id ID (may be ""): by its id, else by its name when only one can be meant. */
    static File find(File[] fs, String want, String id) {
        File named = null;
        for (File f : fs) {
            String mine = idOf(f);
            if (!id.isEmpty() && !mine.isEmpty()) { if (id.equals(mine)) return f; continue; }
            if (Player.videoName(f).equalsIgnoreCase(want) && !twice(f, fs)) named = f;
        }
        return named;
    }

    /**
     * The file for the video NAME that is new here: its own name, or with GROUP (its series or folder) or a number behind it when another video
     * has that name, or had it and left its place and marks behind. The name is taken from now on. ID may be "", SIZE 0 (not known).
     */
    static synchronized File place(String name, String id, long size, String group, boolean link) {
        name = Stream.safe(name);
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name, ext = link ? ".vlink" : dot > 0 ? name.substring(dot) : ".mp4";
        group = group == null ? "" : Stream.safe(group).replaceAll("[()]", "").trim();
        if (group.length() > 60) group = group.substring(0, 60).trim();
        for (int k = 1; ; k++) {
            String s = k == 1 ? stem : group.isEmpty() ? stem + " (" + k + ")" : stem + " (" + group + (k > 2 ? " " + (k - 1) : "") + ")";
            if (!free(s, ext, id, size)) continue;
            File f = new File(App.get().videoDir(), s + ext);
            remember(f, name, id, size);
            return f;
        }
    }

    private static boolean free(String stem, String ext, String id, long size) {
        for (File f : all()) if (stemOf(f.getName()).equalsIgnoreCase(stem)) return false;                    // (also with another ending: they would share subtitles)
        for (String n : ext.equals(".vlink") ? new String[]{stem + ext} : new String[]{stem + ext, stem + ".vlink"}) {
            String was = sp().getString("vid_" + n, "");
            if (!was.isEmpty() && !was.equals(id)) return false;
            long len = sp().getLong("vsize_" + n, 0);
            if (was.isEmpty() && len > 0 && size > 0 && len != size) return false;
        }
        return true;
    }

    /** What F is: its name on the PC (or where it was added from), the PC's id, its size. */
    static void remember(File f, String name, String id, long size) {
        SharedPreferences.Editor ed = sp().edit();
        if (!id.isEmpty()) ed.putString("vid_" + f.getName(), id);
        if (size > 0) ed.putLong("vsize_" + f.getName(), size);
        if (!f.getName().equals(name)) ed.putString("vname_" + f.getName(), name); else ed.remove("vname_" + f.getName());
        ed.apply();
    }

    /** A video of which the name says no show ("01.mkv") belongs to SERIES. */
    static void show(File f, String name, String series, SharedPreferences.Editor ed) {
        if (series != null && !series.isEmpty() && Shows.of(name).show.isEmpty() && sp().getString("vshow_" + f.getName(), "").isEmpty())
            ed.putString("vshow_" + f.getName(), Shows.pretty(series));
    }

    /** The name on the phone for the subtitle file SUB of the PC's video NAME, kept here as F: "01.it.srt" -> "01 (Naruto).it.srt". */
    static File sub(File f, String name, String sub) {
        String s = Stream.safe(sub), was = stemOf(Stream.safe(name)), now = Player.niceName(f);
        String rest = s.toLowerCase(Locale.ROOT).startsWith(was.toLowerCase(Locale.ROOT)) ? s.substring(was.length()) : "." + s;
        return new File(f.getParentFile(), now + rest);
    }

    /** A free name for new subtitles of F in LANG ("Dark S01E01.de.srt", "….de2.srt"). */
    static File newSub(File f, String lang, String ext) {
        String stem = Player.niceName(f);
        File d = new File(f.getParentFile(), stem + "." + lang + ext);
        for (int k = 2; d.exists(); k++) d = new File(f.getParentFile(), stem + "." + lang + k + ext);
        return d;
    }

    /** Writes IN to DEST; nothing half-written stays when it breaks off. */
    static void save(InputStream in, File dest) throws IOException {
        if (in == null) throw new IOException("could not open the file");
        File part = new File(dest.getPath() + ".new");
        try {
            try (OutputStream out = new FileOutputStream(part)) {
                byte[] b = new byte[1 << 16];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
            }
            java.nio.file.Files.move(part.toPath(), dest.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally { //noinspection ResultOfMethodCallIgnored
            part.delete();
        }
    }

    /** The folder a picked file lies in, when its address says it ("primary:Movies/Naruto/01.mkv" -> "Naruto"); "" for the usual collecting places. */
    static String folderOf(android.net.Uri u) {
        String p = u.getLastPathSegment();
        if (p == null) return "";
        List<String> x = java.util.Arrays.asList(p.substring(p.indexOf(':') + 1).split("/"));
        if (x.size() < 2) return "";
        String d = x.get(x.size() - 2).trim();
        return d.matches("(?i)downloads?|movies|video|videos|camera|dcim|documents|") ? "" : d;
    }
}
