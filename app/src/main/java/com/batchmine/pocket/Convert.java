package com.batchmine.pocket;

import android.content.SharedPreferences;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.net.Uri;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Videos the PC converts for the phone (21 Dec 2026): those the phone cannot play (the PC says what is in the file, the phone knows its own
 * decoders), and smaller ones when that is wanted. Streaming: the PC makes H.264 / AAC in pieces as it is watched. A copy: the PC makes the
 * whole file first. A converted copy is a file in the "converted" folder with the small link file of a streamed video pointing to it, so the
 * video keeps its name (the PC knows it by that), its place and its subtitles.
 */
final class Convert {
    private Convert() { }

    static final int[] HEIGHTS = {0, 720, 480};
    static final String[] STREAM_NAMES = {"As it is (converted when the phone cannot play it)", "720p", "480p (slow Wi-Fi, mobile data)"};
    static final String[] COPY_NAMES = {"As it is (converted when the phone cannot play it)", "720p, smaller", "480p, smallest"};

    static int height(String key) { return App.get().prefs().getInt(key, 0); }

    // ---------------------------------------------------------------- can this phone play it?
    /** What the PC says about its video ID, kept (null: it was not asked, or an older Glossa). Off the screen's thread. */
    static Map<String, Object> info(String id, String lang) {
        SharedPreferences sp = App.get().prefs();
        String had = sp.getString("vinfo_" + id, "");
        if (!had.isEmpty()) return Json.obj(Json.parse(had));
        PcLink pc = App.get().pc();
        if (pc == null) return null;
        try {
            Map<String, Object> m = pc.get("/api/pocket/playinfo?id=" + PcLink.enc(id) + "&lang=" + PcLink.enc(lang), 15000);
            if (!m.containsKey("v")) return null;
            sp.edit().putString("vinfo_" + id, Json.write(m)).apply();
            return m;
        } catch (IOException e) { return null; }
    }

    static boolean plays(Map<String, Object> m) {
        if (m == null) return true;
        String v = Json.str(m.get("v"), ""), a = Json.str(m.get("a"), ""), box = Json.str(m.get("box"), ""), pix = Json.str(m.get("pix"), "");
        if (!java.util.Arrays.asList("mp4", "m4v", "mkv", "webm", "3gp", "ts", "mov", "vlink").contains(box)) return false;
        try {
            if (decoder(MediaFormat.createVideoFormat("video/avc", 640, 360)) == null) return true;          // the phone tells nothing about its decoders: try it
            if (!v.isEmpty()) {
                String mime = mime(v);
                if (mime == null || pix.contains("422") || pix.contains("444")) return false;
                MediaFormat f = MediaFormat.createVideoFormat(mime, (int) Math.max(16, Json.num(m.get("w"), 640)), (int) Math.max(16, Json.num(m.get("h"), 360)));
                if (Json.num(m.get("bits"), 8) > 8) {
                    int p = v.equals("hevc") ? MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 : v.equals("vp9") ? MediaCodecInfo.CodecProfileLevel.VP9Profile2 : v.equals("av1") ? 2 /* AV1ProfileMain10 */ : -1;
                    if (p < 0) return false;                       // (10-bit H.264: hardly any phone)
                    f.setInteger(MediaFormat.KEY_PROFILE, p);
                }
                if (decoder(f) == null) return false;
            }
            if (!a.isEmpty()) {
                String mime = mime(a);
                if (mime == null || decoder(MediaFormat.createAudioFormat(mime, 48000, 2)) == null) return false;
            }
            return true;
        } catch (RuntimeException e) { return true; }
    }

    private static String decoder(MediaFormat f) { return new MediaCodecList(MediaCodecList.REGULAR_CODECS).findDecoderForFormat(f); }

    private static String mime(String codec) {
        switch (codec) {
            case "h264": return "video/avc";
            case "hevc": return "video/hevc";
            case "vp8": return "video/x-vnd.on2.vp8";
            case "vp9": return "video/x-vnd.on2.vp9";
            case "av1": return "video/av01";
            case "mpeg4": return "video/mp4v-es";
            case "aac": return "audio/mp4a-latm";
            case "mp3": return "audio/mpeg";
            case "opus": return "audio/opus";
            case "vorbis": return "audio/vorbis";
            case "flac": return "audio/flac";
            case "ac3": return "audio/ac3";
            case "eac3": return "audio/eac3";
            default: return null;                                  // DTS, TrueHD, VC-1, MPEG-2 ...: the PC converts them
        }
    }

    // ---------------------------------------------------------------- streaming
    /** The id of the PC's file that F streams, or null (a copy, something on the web). */
    static String pcId(File f) {
        if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".vlink")) return null;
        try {
            String first = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).split("\n")[0].trim();
            return first.startsWith(Stream.SCHEME) ? first.substring(Stream.SCHEME.length()).trim() : null;
        } catch (IOException e) { return null; }
    }

    /** Before a stream is opened: ask what is in the file, so a video that the phone would play without sound or picture is converted from the start. */
    static void ready(String id, String lang) { if (!id.isEmpty()) info(id, lang); }

    /** The picture height to convert the stream F to; 0 = it plays as it is. */
    static int wanted(File f) {
        String id = pcId(f);
        if (id == null || !App.get().prefs().getString("vpod_" + f.getName(), "").isEmpty()) return 0;
        SharedPreferences sp = App.get().prefs();
        String had = sp.getString("vinfo_" + id, "");
        if (had.isEmpty()) return 0;                               // an older Glossa on the PC cannot convert
        Map<String, Object> m = Json.obj(Json.parse(had));
        if (!Json.bool(m.get("ffmpeg"), false) || Json.str(m.get("v"), "").isEmpty()) return 0;
        int h = height("stream_h");
        if (h > 0 && Json.num(m.get("h"), 0) > h) return h;
        return sp.getBoolean("vconv_" + id, false) || !plays(m) ? (h > 0 ? h : 1080) : 0;
    }

    /** The address of the converted stream (it ends in .m3u8: that is how Android's player knows the kind). */
    static Uri stream(String id, int h, String lang) {
        PcLink pc = App.get().pc();
        if (pc == null) return Uri.parse("about:blank");
        return Uri.parse(pc.base + "/api/pocket/hls?id=" + PcLink.enc(id) + "&h=" + h + "&lang=" + PcLink.enc(lang) + "&t=" + PcLink.enc(pc.token) + "&as=x.m3u8");
    }

    /** What plays for F: the converted stream when that is wanted, else the file or the PC's address of it. */
    static Uri playUri(File f, String lang) {
        int h = wanted(f);
        return h > 0 ? stream(pcId(f), h, lang) : Player.videoUri(f);
    }

    // ---------------------------------------------------------------- copies
    static File dir() {
        File d = new File(App.get().videoDir().getParentFile(), "converted");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** The converted file that the link F points to, or null. */
    static File fileOf(File f) {
        if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".vlink")) return null;
        File s = PcPods.soundOf(f);
        return s != null && dir().equals(s.getParentFile()) ? s : null;
    }

    /** Takes the converted file away with its link (nothing for any other video). */
    static void forget(File f) {
        File s = fileOf(f);
        if (s != null) //noinspection ResultOfMethodCallIgnored
            s.delete();
    }

    /** The height a copy of the PC's video ID is converted to; 0 = it is copied as it is. */
    static int copyHeight(String id, String lang) {
        Map<String, Object> m = info(id, lang);
        if (m == null || !Json.bool(m.get("ffmpeg"), false) || Json.str(m.get("v"), "").isEmpty()) return 0;
        int h = height("copy_h");
        if (h > 0 && Json.num(m.get("h"), 0) > h) return h;
        return plays(m) && !App.get().prefs().getBoolean("vconv_" + id, false) ? 0 : h > 0 ? h : 1080;
    }

    /** The PC converts the video V, and the result comes here. */
    static void fetch(Jobs.Job j, Map<String, Object> v, String name, String lang, int h) throws IOException {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("movie", Json.str(v.get("id"), "")); q.put("height", h); q.put("lang", lang);
        Map<String, Object> r = PcPods.ask(j, q, "The PC converts it");
        File out = new File(dir(), Json.str(v.get("id"), "x").replaceAll("[^\\w-]", "_") + ".mp4");
        PcPods.get(j, r, out);
        SharedPreferences sp = App.get().prefs();
        File link = Stream.link(v, -1, null, Uri.fromFile(out).toString());
        SharedPreferences.Editor ed = sp.edit().putBoolean("vstream_" + link.getName(), false);
        if (Json.bool(v.get("done"), false) && !sp.contains("vdone_" + link.getName())) ed.putBoolean("vdone_" + link.getName(), true);
        ed.apply();
    }

    // ---------------------------------------------------------------- series that keep their next episodes on the phone by themselves
    static int keeps(String key) { return App.get().prefs().getInt("serkeep_" + key, 0); }

    static int keeps(PcVideos.Series s) {
        int n = keeps(s.key);
        if (n == 0 && s.show != null && !App.get().prefs().contains("serkeep_" + s.key)) for (PcShows.Season x : s.show.seasons) n = Math.max(n, keeps(x.sid));      // (chosen for a season, before they stood together)
        return n;
    }

    static void keep(String key, int n) { App.get().prefs().edit().putInt("serkeep_" + key, n).apply(); }

    /** What to do for a series that keeps N episodes: the watched copies into DROP, the next ones to copy into GET. */
    static void plan(PcVideos.Series s, int n, long now, List<PcVideos.Item> drop, List<PcVideos.Item> get) {
        int have = 0, from = Math.max(0, s.eps.indexOf(s.next()));
        for (int k = 0; k < s.eps.size(); k++) {
            PcVideos.Item i = s.eps.get(k);
            if (!i.copy) continue;
            if (i.done) { if (now - i.touched > 6L * 3600000) drop.add(i); }          // (a few hours, to look at a line again)
            else if (k >= from) have++;
        }
        get.addAll(s.toCopy(Math.max(0, n - have)));
    }

    /** The series of LANG that keep their next episodes on the phone: watched copies go, the next ones come (only over Wi-Fi, while the PC answers). */
    static void upkeep(android.content.Context a, String lang) {
        if (App.get().pc() == null || PcVideos.offline || PcPods.metered(a)) return;
        List<Map<String, Object>> get = new java.util.ArrayList<>();
        for (PcVideos.Series s : PcVideos.series(lang)) {
            int n = keeps(s);
            if (n <= 0) continue;
            List<PcVideos.Item> drop = new java.util.ArrayList<>(), next = new java.util.ArrayList<>();
            plan(s, n, System.currentTimeMillis(), drop, next);
            for (PcVideos.Item i : drop) if (Json.bool(i.raw.get("done"), false) && i.here != null) MainActivity.dropFile(i.here);       // only when the PC knows that it was watched
            for (PcVideos.Item i : next) if (Jobs.get(i.job()) == null) get.add(i.raw);
        }
        Stream.copyQuietly(a, get, lang);
    }
}
