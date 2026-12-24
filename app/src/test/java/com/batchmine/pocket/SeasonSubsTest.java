package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.batchmine.pocket.core.SubSearch;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Subtitles for a whole season in one go (24 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class SeasonSubsTest {
    private App app;
    private Activity a;
    private final List<File> eps = new ArrayList<>();
    private final List<String> hand = new ArrayList<>();
    private final String podnapisi = SubSearch.podnapisi, subdl = SubSearch.subdl, dl = SubSearch.subdlDl;

    @Before public void setUp() throws Exception {
        app = App.get();
        app.prefs().edit().clear().putString("lang", "it").commit();
        clean();
        SeasonSubs.pause = 0;
        for (int k = 1; k <= 3; k++) {
            File f = new File(app.videoDir(), "Prova.S01E0" + k + ".WEB.mkv");
            Files.write(f.toPath(), new byte[]{1});
            app.prefs().edit().putFloat("vdur_" + f.getName(), 2500).commit();
            eps.add(f);
        }
        a = Robolectric.buildActivity(Activity.class).setup().get();
    }

    @After public void clean() {
        for (Jobs.Job j : Jobs.all()) Jobs.cancel(j.id);
        File[] fs = App.get().videoDir().listFiles();
        if (fs != null) for (File f : fs) f.delete();
        SubSearch.podnapisi = podnapisi; SubSearch.subdl = subdl; SubSearch.subdlDl = dl;
        SeasonSubs.pause = 400;
    }

    private static String srt(String what, int minutes) {
        StringBuilder t = new StringBuilder();
        for (int k = 0; k < minutes; k++) t.append(k + 1).append(String.format("\n00:%02d:05,000 --> 00:%02d:07,000\n", k, k)).append(what).append("\n\n");
        return t.toString();
    }

    private static byte[] zip(String... files) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(o)) {
            for (int k = 0; k < files.length; k += 2) { z.putNextEntry(new ZipEntry(files[k])); z.write(files[k + 1].getBytes(StandardCharsets.UTF_8)); z.closeEntry(); }
        }
        return o.toByteArray();
    }

    private static void until(BooleanSupplier ok) throws InterruptedException {
        for (int k = 0; k < 400 && !ok.getAsBoolean(); k++) { ShadowLooper.idleMainLooper(); Thread.sleep(10); }
        assertTrue(ok.getAsBoolean());
    }

    private static View find(View v, String has) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(has)) return v;
        if (v instanceof ViewGroup) for (int k = 0; k < ((ViewGroup) v).getChildCount(); k++) { View f = find(((ViewGroup) v).getChildAt(k), has); if (f != null) return f; }
        return null;
    }

    private static View see(String s) {
        List<Dialog> ds = ShadowDialog.getShownDialogs();
        for (int k = ds.size() - 1; k >= 0; k--) if (ds.get(k).isShowing()) return find(ds.get(k).getWindow().getDecorView(), s);
        return null;
    }

    private static void tap(String s) {
        View v = see(s);
        assertNotNull(s, v);
        while (!v.hasOnClickListeners()) v = (View) v.getParent();
        v.performClick();
        ShadowLooper.idleMainLooper();
    }

    private String sub(int k, String more) throws IOException {
        File f = new File(app.videoDir(), "Prova.S01E0" + k + ".WEB.it" + more + ".srt");
        return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : null;
    }

    private void open() { SeasonSubs.phone(a, "prova", "Prova", eps, f -> hand.add(f.getName()), f -> { }); }

    @Test public void thePcFindsThemAndOnePackServesTheSeason() throws Exception {
        Files.write(new File(app.videoDir(), "Prova.S01E03.WEB.it.srt").toPath(), srt("c'era", 40).getBytes(StandardCharsets.UTF_8));
        FakePc[] me = new FakePc[1];
        try (FakePc pc = me[0] = new FakePc((p, b) -> {
            if (p.startsWith("/api/pocket/subsearch")) return FakePc.text("{\"results\":[{\"name\":\"Prova.S01.WEB\",\"source\":\"SubDL\",\"season\":1,\"full_season\":true,\"url\":\"" + SubSearch.subdlDl + "/pack.zip\"}],\"has_key\":true}");
            if (p.equals("/pack.zip")) return zip("Prova.S01E01.srt", srt("uno", 40), "Prova.S01E02.srt", srt("due", 40), "Prova.S01E03.srt", srt("tre", 40));
            return null;
        })) {
            SubSearch.subdlDl = pc.link().replaceAll("/\\?.*", "");
            app.prefs().edit().putString("pc_link", pc.link()).commit();
            open();
            assertNotNull(see("2 of 3 episodes have none in"));
            tap("Find 2 subtitle files");
            until(() -> see("2 of 2 found") != null);
            assertTrue(sub(1, "").contains("uno"));
            assertTrue(sub(2, "").contains("due"));
            assertTrue("the one that was there stays", sub(3, "").contains("c'era"));
            int asked = 0, got = 0;
            for (String x : pc.asked) { if (x.startsWith("/api/pocket/subsearch")) asked++; if (x.equals("/pack.zip")) got++; }
            assertEquals(1, asked);
            assertEquals(1, got);
            assertEquals("it", app.prefs().getString("vlang_" + eps.get(0).getName(), ""));
        }
    }

    @Test public void withoutThePcAndNotTheWrongOnes() throws Exception {
        try (FakePc web = new FakePc((p, b) -> {
            if (p.startsWith("/subtitles/search")) return FakePc.text("{\"data\":["
                    + "{\"title\":\"Prova\",\"season\":1,\"episode\":1,\"download\":\"/d/long\",\"releases\":[\"Prova.S01E01.WEB-LONG\"]},{\"title\":\"Prova\",\"season\":1,\"episode\":1,\"download\":\"/d/one\",\"releases\":[\"Prova.S01E01.HDTV\"]},"
                    + "{\"title\":\"Prova\",\"season\":1,\"episode\":1,\"download\":\"/d/uno\",\"releases\":[\"Prova.S01E01.DVDRip\"]},"
                    + "{\"title\":\"Altra Prova\",\"season\":1,\"episode\":2,\"download\":\"/d/two\",\"releases\":[\"Altra.Prova.S01E02.WEB\"]}]}");
            if (p.equals("/d/long")) return FakePc.text(srt("troppo lungo", 59));
            if (p.equals("/d/one")) return FakePc.text(srt("primo", 40));
            if (p.equals("/d/uno")) return FakePc.text(srt("secondo", 40));
            return null;
        })) {
            SubSearch.podnapisi = web.link().replaceAll("/\\?.*", "");
            open();
            tap("Find 3 subtitle files");
            until(() -> see("1 of 3 found") != null);
            assertTrue("the first ran on after the video", sub(1, "").contains("primo"));
            assertNull("another series", sub(2, ""));
            assertNotNull(see("nothing found"));
            assertNotNull(see("With a SubDL key"));
            // these do not fit after all: the next ones
            tap("Season 1 · Episode 1");
            tap("Try others instead");
            until(() -> { try { return sub(1, "") != null && sub(1, "").contains("secondo"); } catch (IOException e) { return false; } });
            until(() -> see("Season 1 · Episode 2") != null && see("1 of 3 found") != null);
            tap("Season 1 · Episode 2");
            tap("Choose from a list");
            assertEquals("[Prova.S01E02.WEB.mkv]", hand.toString());
        }
    }

    @Test public void noInternetEndsIt() throws Exception {
        SubSearch.podnapisi = "http://127.0.0.1:1";
        open();
        tap("Find 3 subtitle files");
        until(() -> see("0 of 3 found") != null);
        assertNotNull(see("Stopped:"));
        assertFalse(new File(app.videoDir(), "Prova.S01E01.WEB.it.srt").exists());
    }

    @Test public void englishTooWhenYouWant() {
        open();
        tap("English");
        assertNotNull(see("Find 6 subtitle files"));
        assertNotNull(see("3 of 3 episodes have none in one of the two"));
    }
}
