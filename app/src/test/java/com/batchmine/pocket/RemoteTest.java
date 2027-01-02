package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.text.Spanned;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.TimeUnit;

/** The remote for the PC as a screen of the app: what it shows, what it sends (2 Jan 2027). */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RemoteTest {
    private final App app = App.get();
    private FakePc pc;
    private ActivityController<MainActivity> c;
    private volatile String now;
    private volatile boolean paused;

    private static String line(int id, String de, String en) {
        return "{\"id\":" + id + ",\"marked\":" + (id == 1) + ",\"p\":{\"text\":\"" + de + "\",\"start\":" + (600 + 5 * id) + ",\"end\":" + (604 + 5 * id) + "},\"s\":{\"text\":\"" + en + "\"}}";
    }

    private static final String LINES = "[" + line(1, "Ich sehe den Mann auf der Brücke.", "I see the man on the bridge.") + "," + line(2, "Er wartet auf den Schlüssel.", "He is waiting for the key.") + ","
            + line(3, "Das Fenster ist offen, aber niemand ist da.", "The window is open, but nobody is there.") + "," + line(4, "Warte auf mich!", "Wait for me!") + "," + line(5, "Wir gehen nach Hause.", "We are going home.") + "]";

    private String playing(String lines, int live, String more) {
        String ctl = "\"pos\":612,\"dur\":2700,\"speed\":1,\"volume\":80,\"mute\":false,\"paused\":" + paused + ",\"title\":\"Dark · S1 · Episode 2\",\"delay\":0,\"auto\":\"off\",\"subs\":true,\"tr\":true,\"loop\":false,\"next\":true,\"prev\":true" + more;
        return "{\"connected\":true,\"v\":7,\"src\":\"player\",\"path\":\"/v/Dark 2.mkv\",\"file\":true,\"lang\":\"de\",\"live\":" + live + ",\"lines\":" + lines + "," + ctl + ",\"ctl\":{" + ctl + "}}";
    }

    @Before public void setUp() throws Exception {
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/pocket/now")) {
                if (body.contains("\"play\"")) { paused = !paused; now = now.replace("\"paused\":" + !paused, "\"paused\":" + paused); }
                return FakePc.text(body.isEmpty() ? now : "{\"ok\":true}");
            }
            if (path.startsWith("/api/pocket/videos")) return FakePc.text("{\"videos\":[{\"id\":\"00000000000000a1\",\"sid\":\"s\",\"show\":\"Dark\",\"name\":\"Dark S01E01.mkv\",\"size\":9,\"subs\":[],\"pos\":400,\"t\":5}]}");
            return null;
        });
        app.prefs().edit().clear().putString("lang", "de").putBoolean("guide_auto", false).putBoolean("auto_sync", false).putString("pc_link", pc.link()).commit();
        now = playing(LINES, 3, ",\"full_ok\":true,\"both\":true");
        PcVideos.forgetForTest();
    }

    @After public void clean() throws Exception { if (c != null) c.pause().stop().destroy(); pc.close(); PcVideos.forgetForTest(); }

    private interface Until { boolean yes(); }

    private void until(String what, Until u) throws Exception {
        for (int k = 0; k < 400 && !u.yes(); k++) { ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS); nudge(); Thread.sleep(10); }
        assertTrue(what + "\n" + pc.asked, u.yes());
    }

    /** The remote's own thread waits by the clock of the test. */
    private void nudge() {
        for (android.os.Looper l : org.robolectric.shadows.ShadowLooper.getAllLoopers()) if (l != android.os.Looper.getMainLooper() && l.getThread().getName().equals("remote"))
            try { org.robolectric.Shadows.shadowOf(l).idle(); } catch (IllegalStateException closing) { /* it was just closed */ }
    }

    private Dialog open() throws Exception {
        c = Robolectric.buildActivity(MainActivity.class).setup();
        Remote.open(c.get());
        return ShadowDialog.getLatestDialog();
    }

    static View find(View v, String says) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (says.contentEquals(v.getContentDescription() == null ? "" : v.getContentDescription()) || v instanceof TextView && ((TextView) v).getText().toString().equals(says)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View t = find(((ViewGroup) v).getChildAt(i), says); if (t != null) return t; }
        return null;
    }

    private static View in(Dialog d, String says) { return find(d.getWindow().getDecorView(), says); }

    private boolean asked(String part) { for (String s : pc.asked.toArray(new String[0])) if (s.startsWith("/api/pocket/now {") && s.contains(part)) return true; return false; }

    private void press(Dialog d, String button, String part) throws Exception {
        View v = in(d, button);
        assertNotNull(button, v);
        v.performClick();
        until(button, () -> asked(part));
    }

    private static void shot(Dialog d, String name) throws Exception {
        String dir = System.getenv("SHOTS");
        if (dir == null) return;
        View v = d.getWindow().getDecorView();
        Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    @Test public void theLinesAndTheButtons() throws Exception {
        Dialog d = open();
        until("the line", () -> in(d, "Wait for me!") == null && in(d, "The window is open, but nobody is there.") != null);
        TextView said = (TextView) in(d, "Das Fenster ist offen, aber niemand ist da.");
        until("its words can be tapped", () -> ((TextView) in(d, "Das Fenster ist offen, aber niemand ist da.")).getText() instanceof Spanned
                && ((Spanned) ((TextView) in(d, "Das Fenster ist offen, aber niemand ist da.")).getText()).getSpans(0, 5, Colourer.WordSpan.class).length > 0);
        assertNotNull(said);
        shot(d, "remote");
        press(d, "Line after", "\"nextLine\"");
        press(d, "5 seconds back", "\"rel\":-5");
        press(d, "Play from 10:20", "\"to\":620");
        press(d, "Faster", "\"dspeed\":0.1");
        press(d, "Star this line, for a card later", "\"mark\":3");
        press(d, "Full screen on the PC, and back", "\"full\"");
        press(d, "Louder", "\"dvol\":5");
        assertNotNull(in(d, "Volume 85 %"));
        d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_DOWN));
        until("the phone's volume keys", () -> asked("\"dvol\":-5"));
        press(d, "Pause", "\"do\":\"play\"");
        assertNotNull("shown at once", in(d, "Play"));
        press(d, "Play", "\"do\":\"play\"");
        press(d, "Control the other player that is open on the PC", "\"play\"");
        until("the other player", () -> pc.asked.toString().contains("&src=mpv"));
        in(d, "Episodes, subtitles, auto-pause").performClick();
        Dialog m = ShadowDialog.getLatestDialog();
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
        shot(m, "remote-more");
        press(m, "Subtitles later", "\"delay\":0.1");
        assertNotNull(in(m, "+0.1 s"));
        d.dismiss();
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        Thread.sleep(100);
        int n = pc.asked.size();
        for (int k = 0; k < 20; k++) { ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS); nudge(); }
        long more = java.util.Arrays.stream(pc.asked.toArray(new String[0])).skip(n).filter(s -> s.contains("fast=1")).count();
        assertEquals("closed, it asks nothing", 0, more);
    }

    @Test public void aWordWaitsForItsCard() throws Exception {
        Dialog d = open();
        String s = "Das Fenster ist offen, aber niemand ist da.";
        until("words", () -> in(d, s) != null && ((TextView) in(d, s)).getText() instanceof Spanned && ((Spanned) ((TextView) in(d, s)).getText()).getSpans(5, 6, Colourer.WordSpan.class).length > 0);
        TextView t = (TextView) in(d, s);
        ((Spanned) t.getText()).getSpans(5, 6, Colourer.WordSpan.class)[0].onClick(t);
        until("the PC waits", () -> paused);
        Dialog w = ShadowDialog.getLatestDialog();
        assertTrue(w != d && w.isShowing());
        w.dismiss();
        until("and plays on", () -> !paused);
    }

    @Test public void noSubtitlesAndAnOlderPc() throws Exception {
        now = "{\"connected\":true,\"v\":1,\"src\":\"player\",\"path\":\"/v/x.mp4\",\"lang\":\"de\",\"live\":-1,\"lines\":[],\"title\":\"Film\",\"paused\":false,\"volume\":50,\"speed\":1,\"pos\":1,\"dur\":9}";
        Dialog d = open();
        until("the title", () -> in(d, "Film") != null);
        assertNull("what an older Glossa cannot do is not offered", in(d, "Episodes, subtitles, auto-pause"));
        assertNull(in(d, "Full screen on the PC, and back"));
        press(d, "Louder", "\"volUp\"");
    }

    @Test public void nothingPlaysSoStartOne() throws Exception {
        now = "{\"connected\":false,\"v\":-2}";
        Dialog d = open();
        until("the episodes", () -> in(d, "Dark") != null);
        shot(d, "remote-idle");
        press(d, "Play Dark, S1 · Ep 1 on the PC", "\"open\":\"00000000000000a1\"");
        now = playing(LINES, 3, "");
        until("its lines", () -> in(d, "The window is open, but nobody is there.") != null);
        pc.close();
        until("it says that the PC is gone", () -> in(d, "The PC does not answer") != null);
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-xhdpi") public void onItsSide() throws Exception {
        Dialog d = open();
        until("the line", () -> in(d, "The window is open, but nobody is there.") != null);
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
        shot(d, "remote-side");
        View play = in(d, "Pause"), line = in(d, "Das Fenster ist offen, aber niemand ist da.");
        int[] p = new int[2], l = new int[2];
        play.getLocationInWindow(p); line.getLocationInWindow(l);
        assertTrue("the buttons stand beside the lines", p[0] > l[0] + line.getWidth());
        assertFalse(play.getHeight() == 0);
    }
}
