package com.batchmine.pocket;

import android.app.Activity;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.Shows;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the PC works on for a long time while the phone waits for the result: a video from a web address, subtitles made with Whisper. Each is
 * a job of its own (24 Dec 2026): it shows how far it is, can be stopped, holds nothing else up, and goes on after the app was closed.
 */
final class PcWork {
    private PcWork() { }

    static void register() {
        Jobs.maker("link", m -> link(Json.str(m.get("url"), ""), Json.str(m.get("lang"), "")));
        Jobs.maker("whisper", m -> {
            File f = new File(App.get().videoDir(), Json.str(m.get("file"), ""));
            return f.isFile() ? whisper(f, Json.str(m.get("lang"), ""), Json.str(m.get("asr"), ""), Json.str(m.get("to"), ""), Json.bool(m.get("send"), false)) : null;
        });
    }

    private static PcLink pc() throws IOException {
        PcLink pc = App.get().pc();
        if (pc == null) throw new IOException("the PC is not linked any more");
        return pc;
    }

    private static void sleep(Jobs.Job j, long ms) throws IOException {
        try { Thread.sleep(ms); } catch (InterruptedException e) { throw new IOException("stopped"); }
        if (j.cancelled) throw new IOException("stopped");
    }

    private interface Ask { Map<String, Object> of(PcLink pc) throws IOException; }

    /** The PC's answer; a moment without Wi-Fi in the middle of a long wait does not end it. */
    private static Map<String, Object> asked(Jobs.Job j, Ask a) throws IOException {
        for (int k = 0; ; k++) {
            try { return a.of(pc()); }
            catch (IOException e) {
                if (j.cancelled || k >= 8 || !(e instanceof java.net.SocketException || e instanceof java.net.SocketTimeoutException || e instanceof java.net.UnknownHostException)) throw e;
                sleep(j, 5000L * (k + 1));
            }
        }
    }

    private static PcLink.Bytes bytes(Jobs.Job j, String what) {
        return new PcLink.Bytes() {
            @Override public void progress(long done, long total) { j.at(what + Ui.size(done) + (total > 0 ? " of " + Ui.size(total) : ""), total > 0 ? done / (double) total : 0); }
            @Override public boolean cancelled() { return j.cancelled; }
        };
    }

    // ---------------------------------------------------------------- a video from a web address
    static void download(Activity a, String url, String lang) {
        Jobs.add(a, link(url, lang));
        Ui.toast(a, "The PC fetches the video, then it comes to the phone. You can go on using the app.");
    }

    private static Jobs.Job link(String url, String lang) {
        Map<String, Object> kept = new LinkedHashMap<>();
        kept.put("url", url); kept.put("lang", lang);
        return new Jobs.Job("l:" + url, "Video from " + url.replaceAll("^https?://(www\\.)?", "").replaceAll("[/?#].*$", ""), Jobs.WAIT, j -> fetch(j, url, lang)).keep("link", kept);
    }

    private static void fetch(Jobs.Job j, String url, String lang) throws IOException {
        App app = App.get();
        j.at("Asking the PC", 0);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("lang", lang); body.put("url", url);
        Map<String, Object> r = pc().post("/api/pocket/download", body, 30000);
        for (int i = 0; i < 720 && Json.str(r.get("state"), "").equals("working"); i++) {          // up to an hour
            j.at("The PC is downloading it", 0);
            sleep(j, 5000);
            r = asked(j, pc -> pc.get("/api/pocket/download?lang=" + PcLink.enc(lang) + "&url=" + PcLink.enc(url), 30000));
        }
        String st = Json.str(r.get("state"), "");
        if (st.equals("error")) throw new IOException("The PC could not download it: " + Json.str(r.get("error"), "?"));
        if (!st.equals("ready")) throw new IOException("The PC has not finished yet. Try again later: it continues, and the phone then fetches it.");
        int n = 0;
        for (Object o : Json.arr(r.get("files"))) {
            Map<String, Object> x = Json.obj(o);
            String name = Stream.safe(Json.str(x.get("name"), "video.mp4")), id = Json.str(x.get("id"), "");
            long size = (long) Json.num(x.get("size"), 0);
            File have = null;
            for (File f : Vids.all()) if (!Vids.isLink(f) && !id.isEmpty() && Vids.idOf(f).equals(id)) have = f;
            File dest = have != null ? have : Vids.place(name, id, size, "", false);
            if (have == null) pc().download("/api/pocket/file?id=" + PcLink.enc(id), dest, bytes(j, ""));
            if (app.prefs().getString("vlang_" + dest.getName(), "").isEmpty()) app.prefs().edit().putString("vlang_" + dest.getName(), lang).apply();
            for (Object so : Json.arr(x.get("subs"))) {
                Map<String, Object> sx = Json.obj(so);
                String ext = Json.str(sx.get("name"), ".srt").replaceAll("^.*(\\.[A-Za-z0-9]+)$", "$1");
                if (have == null || Player.subsOf(dest).isEmpty()) pc().download("/api/pocket/file?id=" + PcLink.enc(Json.str(sx.get("id"), "")), Vids.newSub(dest, lang, ext), null);
            }
            n++;
        }
        int got = n;
        app.post(() -> Ui.toast(app, got + " video" + (got == 1 ? "" : "s") + " added to Videos"));
    }

    // ---------------------------------------------------------------- subtitles by the PC's Whisper
    /** SEND: the PC does not have the video, so its sound is made small and sent. */
    static void whisper(Activity a, File f, String lang, String asr, String to, boolean send) {
        Jobs.add(a, whisper(f, lang, asr, to, send));
        Ui.toast(a, "The PC makes the subtitles (a few minutes for an episode). They arrive by themselves.");
    }

    static String whisperId(File f) { return "w:" + f.getName(); }

    private static Jobs.Job whisper(File f, String lang, String asr, String to, boolean send) {
        Map<String, Object> kept = new LinkedHashMap<>();
        kept.put("file", f.getName()); kept.put("lang", lang); kept.put("asr", asr); kept.put("to", to); kept.put("send", send);
        return new Jobs.Job(whisperId(f), "Subtitles: " + Shows.pretty(f.getName()), Jobs.WAIT, j -> transcribe(j, f, lang, asr, to, send)).keep("whisper", kept);
    }

    private static void transcribe(Jobs.Job j, File f, String lang, String asr, String to, boolean send) throws IOException {
        App app = App.get();
        String vn = Player.videoName(f), name = send ? Player.niceName(f) + (vn.contains(".") ? vn.substring(vn.lastIndexOf('.')) : "") : Vids.forPc(f);
        j.at("Asking the PC", 0);
        Map<String, Object> r;
        if (send) {
            r = asked(j, pc -> pc.get("/api/pocket/transcribe?lang=" + PcLink.enc(lang) + "&video=" + PcLink.enc(name), 30000));     // (sent before the app was closed: not again)
            String st = Json.str(r.get("state"), "none");
            if (!st.equals("working") && !st.equals("ready")) {
                File small = null;
                try {
                    small = MediaCut.smallAudio(app, Player.videoUri(f), app.getCacheDir(), "send_" + System.currentTimeMillis(), p -> { if (j.cancelled) throw new IllegalStateException("stopped"); j.at("Making the sound small", p); });
                    r = pc().upload("/api/pocket/audio?lang=" + PcLink.enc(lang) + "&video=" + PcLink.enc(name) + "&asr=" + PcLink.enc(asr) + "&translate=" + PcLink.enc(to), small, bytes(j, "Sending the sound, "));
                } finally { if (small != null) //noinspection ResultOfMethodCallIgnored
                    small.delete(); }
            }
        } else r = pc().post("/api/pocket/transcribe", body(lang, name, asr, to), 60000);
        for (int i = 0; i < 540; i++) {                                                           // up to three hours
            String st = Json.str(r.get("state"), "none");
            if (st.equals("missing")) throw new IOException(Json.str(r.get("error"), "The PC does not have this video."));
            if (st.equals("ready")) {
                List<Object> subs = Json.arr(r.get("subs"));
                if (subs.isEmpty()) throw new IOException("The PC made no subtitles for it.");
                Map<String, Object> x = Json.obj(subs.get(0));
                File dest = Vids.newSub(f, lang, Json.str(x.get("name"), ".srt").replaceAll("^.*(\\.[A-Za-z0-9]+)$", "$1"));
                pc().download("/api/pocket/file?id=" + PcLink.enc(Json.str(x.get("id"), "")), dest, null);
                if (app.prefs().getString("vlang_" + f.getName(), "").isEmpty()) app.prefs().edit().putString("vlang_" + f.getName(), lang).apply();
                app.post(() -> Ui.toast(app, "Subtitles from the PC: " + dest.getName()));
                return;
            }
            j.at("The PC is transcribing", 0);
            sleep(j, 20000);
            r = asked(j, pc -> pc.get("/api/pocket/transcribe?lang=" + PcLink.enc(lang) + "&video=" + PcLink.enc(name), 30000));
        }
        throw new IOException("The PC has not finished yet. Try again later: the subtitles are fetched when they are there.");
    }

    static Map<String, Object> body(String lang, String video, String asr, String to) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("lang", lang); b.put("video", video);
        if (!asr.isEmpty()) b.put("asr", asr);
        if (!to.isEmpty()) b.put("translate", to);
        return b;
    }

    // ---------------------------------------------------------------- books the PC is still building
    /** The Reader document KEY, asked for until the PC has built it (up to 90 seconds), kept among the books. */
    static com.batchmine.pocket.core.Book book(Jobs.Job j, String key, String lang) throws IOException {
        com.batchmine.pocket.core.Book bk = null;
        for (int tries = 0; bk == null; tries++) {
            try { bk = com.batchmine.pocket.core.Book.fromJson(pc().get("/api/pocket/book?key=" + key + "&verse=1", 60000)); }
            catch (IOException e) { if (tries >= 44) throw e; j.at("The PC gets it ready", 0); sleep(j, 2000); }
        }
        bk.id = "pc" + key;
        if (bk.lang.isEmpty()) bk.lang = lang;
        bk.write(new File(App.get().dir("books"), bk.id + ".json"));
        return bk;
    }
}
