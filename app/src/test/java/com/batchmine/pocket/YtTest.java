package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

/** YouTube on the phone (25 Dec 2026): a video downloaded without the PC, and the lists of your own channel. */
@RunWith(RobolectricTestRunner.class)
public class YtTest {
    private static final String ID = "dQw4w9WgXcQ", URL = "https://youtu.be/" + ID, SRT = "1\n00:00:01,000 --> 00:00:03,000\nIl gatto dorme sul divano.\n";
    private App app;
    private FakePc pc;
    private final List<String> ran = Collections.synchronizedList(new ArrayList<>());
    private volatile String breaks = "";                      // the part that does not come
    private volatile String error = "";                       // what yt-dlp says about the video
    private final YtGet.Joiner joiner = YtGet.joiner;
    private final YtDlp.Runner runner = YtDlp.runner;

    @Before public void setUp() {
        app = App.get();
        app.prefs().edit().clear().putString("lang", "it").putBoolean("auto_update", false).putBoolean("auto_sync", false).commit();
        clean();
        PcMore.ytForgetForTest();
        Jobs.forgetForTest();
        YtDlp.test = true;
        YtDlp.runner = this::ytdlp;
        YtGet.joiner = (v, a, out, stop) -> Files.write(out.toPath(), (read(v) + "+" + read(a)).getBytes());
    }

    @After public void tearDown() throws Exception {
        until("nothing is at work any more", () -> Jobs.active() == 0);
        YtDlp.test = false;
        YtDlp.runner = runner;
        YtGet.joiner = joiner;
        if (pc != null) pc.close();
        PcMore.ytForgetForTest();
        Jobs.forgetForTest();
        clean();
    }

    private void clean() { File[] fs = app.videoDir().listFiles(); if (fs != null) for (File f : fs) assertTrue(f.delete()); }

    private static String read(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }

    /** Answers as the real yt-dlp does (tried with 2026.12.12). */
    private int ytdlp(List<String> args, YtDlp.Lines out, StringBuilder err, YtDlp.Stop stop) throws IOException {
        if (args.contains("--dump-single-json")) {
            ran.add("info " + args.get(args.size() - 1));
            if (!error.isEmpty()) { err.append("ERROR: [youtube] " + ID + ": ").append(error).append('\n'); return 1; }
            out.line("{\"id\":\"" + ID + "\",\"title\":\"Il gatto: storia\",\"language\":\"it\",\"formats\":[{\"format_id\":\"140\",\"protocol\":\"https\",\"vcodec\":\"none\",\"acodec\":\"mp4a.40.2\",\"filesize\":5},"
                    + "{\"format_id\":\"136\",\"protocol\":\"https\",\"vcodec\":\"avc1.4d401f\",\"acodec\":\"none\",\"height\":720,\"width\":1280,\"filesize\":7}],\"automatic_captions\":{\"it-orig\":[{\"ext\":\"srt\"}]}}");
            return 0;
        }
        String to = args.get(args.indexOf("-o") + 1);
        assertTrue(new File(args.get(args.indexOf("--load-info-json") + 1)).isFile());
        if (args.contains("--skip-download")) {
            ran.add("subs " + args.get(args.indexOf("--sub-langs") + 1));
            Files.write(new File(to + ".it-orig.srt").toPath(), SRT.getBytes(StandardCharsets.UTF_8));
            return 0;
        }
        String f = args.get(args.indexOf("-f") + 1);
        ran.add("part " + f);
        out.line("GL 3 7");
        out.line("GL NA NA");
        if (f.equals(breaks)) { err.append("ERROR: unable to download video data: <urlopen error timed out>\n"); return 1; }
        Files.write(new File(to).toPath(), ("of" + f).getBytes());
        return 0;
    }

    static void until(String what, BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 400 && !ok.getAsBoolean(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue(what, ok.getAsBoolean());
    }

    private static List<View> all(View v, List<View> into) {
        if (v.getVisibility() != View.VISIBLE) return into;
        into.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) all(((ViewGroup) v).getChildAt(i), into);
        return into;
    }

    /** What says TEXT (or starts with it, when it ends in "*"). */
    static View see(View root, String text) {
        boolean open = text.endsWith("*");
        String t = open ? text.substring(0, text.length() - 1) : text;
        for (View v : all(root, new ArrayList<>())) {
            String s = v instanceof TextView ? ((TextView) v).getText().toString() : "", d = String.valueOf(v.getContentDescription());
            if (open ? s.startsWith(t) || d.startsWith(t) : s.equals(t) || d.equals(t)) return v;
        }
        return null;
    }

    static void tap(View root, String text) {
        View v = see(root, text);
        assertNotNull("to tap: " + text, v);
        while (!v.hasOnClickListeners() && v.getParent() instanceof View) v = (View) v.getParent();
        v.performClick();
        ShadowLooper.idleMainLooper();
    }

    static View sheet() { Dialog d = ShadowDialog.getLatestDialog(); assertNotNull(d); return d.getWindow().getDecorView(); }

    static View root(MainActivity a) { return a.getWindow().getDecorView(); }

    private Jobs.Job job() { return Jobs.get("y:" + ID); }

    /** (The test phone is on mobile data: it asks first.) */
    private void download(Activity a) {
        YtGet.get(a, URL, "it", "Il gatto");
        ((android.app.AlertDialog) ShadowDialog.getLatestDialog()).getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
    }

    @Test public void aVideoComesWithoutThePc() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        assertNull(YtGet.have(URL));
        assertTrue(YtGet.can(URL));
        assertFalse(YtGet.can("https://vimeo.com/1"));
        download(a);
        until("it is there", () -> "done".equals(job().state));
        File f = new File(app.videoDir(), "Il gatto storia [" + ID + "].mp4");
        assertEquals("of136+of140", read(f));
        assertEquals(SRT, read(new File(app.videoDir(), "Il gatto storia [" + ID + "].it.srt")));
        assertEquals("it", app.prefs().getString("vlang_" + f.getName(), ""));
        assertEquals(f, YtGet.have("https://www.youtube.com/watch?v=" + ID));
        assertEquals("[info https://www.youtube.com/watch?v=" + ID + ", part 136, part 140, subs it-orig]", ran.toString());
        assertFalse("nothing is left behind", new File(YtDlp.cache(), "v_" + ID).exists());
    }

    @Test public void itGoesOnWhereItBroke() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        breaks = "140";
        download(a);
        until("it broke", () -> "failed".equals(job().state));
        assertTrue(job().error, job().error.contains("YouTube could not be reached"));
        assertNull(YtGet.have(URL));
        breaks = "";
        ran.clear();
        Jobs.again(a, job());
        until("it is there", () -> "done".equals(job().state));
        assertFalse("the picture was there already: " + ran, ran.contains("part 136"));
        assertEquals("of136+of140", read(YtGet.have(URL)));
    }

    @Test public void saysWhyItCannot() throws Exception {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        error = "Sign in to confirm you’re not a bot. Use --cookies-from-browser";
        download(a);
        until("it failed", () -> "failed".equals(job().state));
        assertTrue(job().error, job().error.contains("YouTube wants a sign-in"));
        assertEquals(1, ran.size());
    }

    @Test public void aSharedLinkNeedsNoPc() {
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent()).setup().visible().get();
        ShadowLooper.idleMainLooper();
        a.askDownload(URL);
        ShadowLooper.idleMainLooper();
        assertNotNull(see(sheet(), "Download on the phone, with subtitles"));
        assertNull("there is no PC", see(sheet(), "Download through the PC"));
        app.prefs().edit().putString("pc_link", "http://127.0.0.1:1/?t=token").commit();
        a.askDownload(URL);
        ShadowLooper.idleMainLooper();
        assertNotNull(see(sheet(), "Download through the PC"));
        a.finish();
    }

    private static String video(String id, String title) { return "{\"id\":\"" + id + "\",\"title\":\"" + title + "\",\"ch\":\"Canale\",\"url\":\"https://www.youtube.com/watch?v=" + id + "\",\"dur\":300,\"known\":91}"; }

    MainActivity discover(boolean mine) throws Exception {
        String me = mine ? ",\"mine\":{\"name\":\"Italiano\",\"later\":true}" : "";
        pc = new FakePc((path, body) -> {
            if (!path.startsWith("/api/pocket/ytsuggest")) return null;
            if (!body.isEmpty()) return FakePc.text("{\"message\":\"Added to Watch later\"}");
            if (path.contains("kind=playlists")) return FakePc.text("{\"playlists\":[{\"id\":\"PL1\",\"title\":\"Cucina\",\"n\":3}]" + me + "}");
            if (path.contains("kind=pl:PL1")) return FakePc.text("{\"items\":[" + video("aaaaaaaaaa4", "La pasta") + "]" + me + "}");
            if (path.contains("kind=subs")) return FakePc.text("{\"items\":[" + video("aaaaaaaaaa2", "Le notizie") + "]" + me + "}");
            if (path.contains("kind=")) return FakePc.text("{\"items\":[]" + me + "}");
            return FakePc.text("{\"items\":[" + video(ID, "Il gatto") + "],\"topics\":[\"storia\"]" + me + "}");
        });
        app.prefs().edit().putString("pc_link", pc.link()).commit();
        MainActivity a = Robolectric.buildActivity(MainActivity.class, new Intent()).setup().visible().get();
        ShadowLooper.idleMainLooper();
        tap(root(a), "Watch");
        tap(root(a), "Discover");
        until("the suggestions", () -> see(root(a), "Il gatto*") != null);
        return a;
    }

    @Test public void theListsOfYourChannel() throws Exception {
        MainActivity a = discover(true);
        tap(root(a), "Subscriptions");
        until("its videos", () -> see(root(a), "Le notizie*") != null);
        assertNull(see(root(a), "Il gatto*"));
        assertNotNull(see(root(a), "New from the channels followed by Italiano."));
        tap(root(a), "Watch later");
        until("an empty list says so", () -> see(root(a), "Nothing here at the moment.") != null);
        tap(root(a), "Playlists…");
        until("the playlists", () -> ShadowDialog.getLatestDialog() != null && see(sheet(), "Cucina · 3") != null);
        tap(sheet(), "Cucina · 3");
        until("the playlist's videos", () -> see(root(a), "La pasta*") != null);
        tap(root(a), "La pasta*");
        tap(sheet(), "Add to YouTube's Watch later");
        until("the PC puts it there", () -> pc.asked.stream().anyMatch(x -> x.contains("\"op\":\"later\"") && x.contains("aaaaaaaaaa4")));
        tap(root(a), "For you");
        assertNotNull(see(root(a), "Il gatto*"));
        a.finish();
    }

    @Test public void noChannelNoLists() throws Exception {
        MainActivity a = discover(false);
        assertNull(see(root(a), "Subscriptions"));
        assertNotNull(see(root(a), "storia"));
        tap(root(a), "Il gatto*");
        assertNull(see(sheet(), "Add to YouTube's Watch later"));
        assertNotNull(see(sheet(), "Download on the phone, with subtitles"));
        a.finish();
    }

    @Test public void finishedOnesAreNamedForTheHistory() throws Exception {
        File f = new File(app.videoDir(), "Il gatto [" + ID + "].mp4"), g = new File(app.videoDir(), "Dark S01E01.mkv");
        for (File x : new File[]{f, g}) { Files.write(x.toPath(), new byte[2]); app.prefs().edit().putString("vlang_" + x.getName(), "it").putBoolean("vdone_" + x.getName(), true).commit(); }
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        Sync.positions("it").collect(out);
        assertEquals("[Il gatto [" + ID + "].mp4]", String.valueOf(Json.obj(out.get("extra")).get("yt_done")));
        assertEquals(2, Json.arr(Json.obj(out.get("extra")).get("video_done")).size());
    }
}
