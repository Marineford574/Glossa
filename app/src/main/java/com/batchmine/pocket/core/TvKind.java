package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Sending a video to the TV (24 Dec 2026): what every Chromecast can play, the subtitles as it wants them, and the lists of pieces. */
public final class TvKind {
    private TvKind() { }

    /** The kind (MIME) a TV is told for a file of this name; "" when no TV plays such a file. */
    public static String mime(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        String e = n.substring(n.lastIndexOf('.') + 1);
        switch (e) {
            case "mp4": case "m4v": case "mov": return "video/mp4";
            case "webm": return "video/webm";
            case "mp3": return "audio/mpeg";
            case "m4a": case "aac": case "m4b": return "audio/mp4";
            case "ogg": case "oga": case "opus": return "audio/ogg";
            case "wav": return "audio/wav";
            case "flac": return "audio/flac";
            case "mkv": return "video/x-matroska";               // not promised by Google, but most play it when the picture is H.264
            default: return "";
        }
    }

    /** Whether every Chromecast plays the file as it is. INFO is what the PC says is in it (/api/pocket/playinfo). */
    public static boolean plays(Map<String, Object> info) {
        String v = Json.str(info.get("v"), ""), a = Json.str(info.get("a"), ""), box = Json.str(info.get("box"), ""), pix = Json.str(info.get("pix"), "");
        boolean mp4 = box.equals("mp4") || box.equals("m4v") || box.equals("mov"), webm = box.equals("webm");
        if (mp4) return v.equals("h264") && Json.num(info.get("bits"), 8) <= 8 && !pix.contains("422") && !pix.contains("444") && Json.num(info.get("h"), 0) <= 1100
                && (a.isEmpty() || a.equals("aac") || a.equals("mp3"));
        return webm && v.equals("vp8") && (a.isEmpty() || a.equals("vorbis") || a.equals("opus"));
    }

    /** The lines as WebVTT; WHAT(k) is the text of line k (empty: the line is left out). */
    public static String vtt(List<Subs.Cue> cues, double late, java.util.function.IntFunction<String> what) {
        StringBuilder o = new StringBuilder("WEBVTT\n");
        for (int k = 0; k < cues.size(); k++) {
            Subs.Cue c = cues.get(k);
            String t = what.apply(k);
            t = t == null ? "" : t.trim().replaceAll("\\s*\\n\\s*", "\n").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
            double from = c.start + late, to = c.end + late;
            if (t.isEmpty() || to <= 0 || to <= from) continue;
            o.append('\n').append(time(Math.max(0, from))).append(" --> ").append(time(to)).append('\n').append(t).append('\n');
        }
        return o.toString();
    }

    private static String time(double t) {
        long ms = Math.round(t * 1000);
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000);
    }

    /** The PC's list of pieces with the phone's names for them ("p0.ts", "p1.ts" ...); their real addresses go into PIECES. */
    public static String pieces(String list, String base, List<String> pieces) {
        pieces.clear();
        List<String> out = new ArrayList<>();
        for (String l : list.split("\r?\n", -1)) {
            if (l.trim().isEmpty() || l.startsWith("#")) { out.add(l); continue; }
            pieces.add(java.net.URI.create(base).resolve(l.trim()).toString());
            out.add("p" + (pieces.size() - 1) + ".ts");
        }
        return String.join("\n", out);
    }

    /** "bytes=100-" for a file of SIZE bytes: {first, last}; null when it is not a range, or lies outside. */
    public static long[] range(String head, long size) {
        if (head == null || !head.startsWith("bytes=") || head.contains(",") || size <= 0) return null;
        String[] p = head.substring(6).trim().split("-", -1);
        if (p.length != 2) return null;
        try {
            if (p[0].isEmpty()) { long n = Long.parseLong(p[1]); return n <= 0 ? null : new long[]{Math.max(0, size - n), size - 1}; }
            long a = Long.parseLong(p[0]), b = p[1].isEmpty() ? size - 1 : Math.min(size - 1, Long.parseLong(p[1]));
            return a >= size || a > b ? null : new long[]{a, b};
        } catch (NumberFormatException e) { return null; }
    }
}
