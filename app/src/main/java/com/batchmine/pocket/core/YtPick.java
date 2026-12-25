package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What to take of a YouTube video (25 Dec 2026): from what yt-dlp says about it, the picture and the sound the phone can put together by
 * itself (H.264 and AAC, no ffmpeg needed), and the subtitles in the language being learned.
 */
public final class YtPick {
    public static final int HEIGHT = 720;

    public String id = "", title = "", channel = "";
    public String video = "", audio = "";            // yt-dlp's names of the two; AUDIO "" = VIDEO has the sound in it
    public long bytes;                               // of both, 0 = not said
    public String sub = "";                          // yt-dlp's name of the subtitles, "" = none in the language
    public String subExt = "";
    public boolean auto;                             // SUB is YouTube's automatic captions

    private YtPick() { }

    /** The video's id in an address of YouTube, or "". */
    public static String idOf(String url) {
        Matcher m = Pattern.compile("^https?://(?:[\\w-]+\\.)?(?:youtube(?:-nocookie)?\\.com/(?:watch\\?(?:[^#]*&)?v=|shorts/|live/|embed/)|youtu\\.be/)([\\w-]{11})(?:$|[?&#/])").matcher(url == null ? "" : url.trim());
        return m.find() ? m.group(1) : "";
    }

    private static boolean plain(Map<String, Object> f) { return Json.str(f.get("protocol"), "").matches("https?") && !Json.bool(f.get("has_drm"), false); }

    private static double size(Map<String, Object> f) { return Json.num(f.get("filesize"), Json.num(f.get("filesize_approx"), 0)); }

    /** J: yt-dlp's answer about one video. Null when YouTube gives it in no form the phone can keep. */
    public static YtPick of(Map<String, Object> j, String lang) {
        YtPick p = new YtPick();
        p.id = Json.str(j.get("id"), "");
        p.title = Json.str(j.get("title"), "").trim();
        p.channel = Json.str(j.get("channel"), Json.str(j.get("uploader"), ""));
        Map<String, Object> v = null, a = null, both = null;
        for (Object o : Json.arr(j.get("formats"))) {
            Map<String, Object> f = Json.obj(o);
            if (!plain(f)) continue;
            String vc = Json.str(f.get("vcodec"), "none"), ac = Json.str(f.get("acodec"), "none");
            double h = Json.num(f.get("height"), 0);
            if (vc.startsWith("avc1") && h > 0 && Math.min(h, Json.num(f.get("width"), h)) <= HEIGHT) {
                if (ac.equals("none")) { if (v == null || better(f, v, "height")) v = f; }
                else if (ac.startsWith("mp4a") && (both == null || better(f, both, "height"))) both = f;
            } else if (vc.equals("none") && ac.startsWith("mp4a") && (a == null || better(f, a, "language_preference"))) a = f;
        }
        if (v != null && a != null) {
            p.video = Json.str(v.get("format_id"), ""); p.audio = Json.str(a.get("format_id"), "");
            p.bytes = size(v) > 0 && size(a) > 0 ? (long) (size(v) + size(a)) : 0;
        } else if (both != null) { p.video = Json.str(both.get("format_id"), ""); p.bytes = (long) size(both); }
        else return null;
        p.subs(j, lang);
        return p;
    }

    /** By KEY first (the height; for the sound YouTube's own choice of language, which is the original one), then the finer one. */
    private static boolean better(Map<String, Object> f, Map<String, Object> than, String key) {
        double x = Json.num(f.get(key), -1), y = Json.num(than.get(key), -1);
        return x != y ? x > y : Json.num(f.get("tbr"), 0) > Json.num(than.get("tbr"), 0);
    }

    private static String base(String lang) { return lang.toLowerCase(Locale.ROOT).replaceAll("[-_].*$", ""); }

    private void subs(Map<String, Object> j, String lang) {
        Map<String, Object> made = Json.obj(j.get("subtitles")), auto = Json.obj(j.get("automatic_captions"));
        for (String k : made.keySet()) if (base(k).equals(base(lang)) && take(k, made.get(k))) return;
        // Automatic captions: only of what is said in the video. Under the other languages YouTube offers machine translations of them.
        String said = Json.str(j.get("language"), "");
        boolean orig = false;
        for (String k : auto.keySet()) if (k.endsWith("-orig")) { orig = true; if (base(k).equals(base(lang)) && take(k, auto.get(k))) { this.auto = true; return; } }
        if (orig || !said.isEmpty() && !base(said).equals(base(lang))) return;
        for (String k : auto.keySet()) if (base(k).equals(base(lang)) && take(k, auto.get(k))) { this.auto = true; return; }
    }

    private boolean take(String key, Object forms) {
        List<String> have = new ArrayList<>();
        for (Object o : Json.arr(forms)) have.add(Json.str(Json.obj(o).get("ext"), ""));
        for (String e : new String[]{"srt", "vtt"}) if (have.contains(e)) { sub = key; subExt = e; return true; }
        return false;
    }

    /** The file's name on the phone: the title, and the id the way the PC writes it, so both know which video it is. */
    public String fileName() {
        String t = title.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f\\[\\]]+", " ").replaceAll("\\s+", " ").trim();
        if (t.length() > 90) t = t.substring(0, Character.isHighSurrogate(t.charAt(89)) ? 89 : 90).trim();
        return (t.isEmpty() ? "YouTube" : t) + " [" + id + "].mp4";
    }

    /** yt-dlp's last error in words for the screen. */
    public static String why(String err) {
        String e = "", last = "";
        for (String s : (err == null ? "" : err).split("\n")) { if (s.startsWith("ERROR:")) e = s.substring(6).trim(); if (!s.trim().isEmpty()) last = s.trim(); }
        if (e.isEmpty() && !last.isEmpty()) return "The downloader did not work: " + (last.length() > 160 ? last.substring(0, 160) + "…" : last);
        e = e.replaceAll("^\\[[^\\]]*\\]\\s*(?:[\\w-]{11}:\\s*)?", "");
        String l = e.toLowerCase(Locale.ROOT).replace('’', '\'');
        if (l.contains("not a bot")) return "YouTube wants a sign-in from this phone before it gives the video.";
        if (l.contains("confirm your age") || l.contains("age-restricted") || l.contains("inappropriate for some")) return "YouTube shows this video only after a sign-in (age limit).";
        if (l.contains("members-only") || l.contains("available to this channel's members")) return "This video is only for the channel's members.";
        if (l.contains("private video")) return "This video is private.";
        if (l.contains("not available in your country") || l.contains("not made this video available")) return "This video is not available in your country.";
        if (l.contains("429") || l.contains("rate-limited") || l.contains("too many requests")) return "YouTube has had too many requests from this connection. Try again later.";
        if (l.contains("live event will begin") || l.contains("premieres in")) return "This video has not started yet.";
        if (l.contains("unable to download") && (l.contains("resolve") || l.contains("no address") || l.contains("timed out") || l.contains("unreachable"))) return "YouTube could not be reached. Is the phone online?";
        e = e.replaceAll("(?s)[;.]?\\s*(?:please report this issue|See\\s+https?:|Use --).*$", "").trim();
        return e.isEmpty() ? "YouTube did not give the video." : "YouTube did not give the video: " + (e.length() > 160 ? e.substring(0, 160) + "…" : e);
    }
}
