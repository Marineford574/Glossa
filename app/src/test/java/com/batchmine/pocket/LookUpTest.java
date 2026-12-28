package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.SystemClock;
import android.text.Layout;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ListView;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

/** Looking a word up leaves the video where it is; what shows when, upright and sideways; the black box (28 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
@Config(qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LookUpTest {
    private static final String LONG = "Prima facciamo colazione, poi andiamo insieme alla vecchia casa sulla scogliera e torniamo a mezzanotte con gli altri.";
    private App app;
    private ActivityController<Player> c;

    @Before public void setUp() throws Exception {
        app = App.get();
        FakeFilm.use();
        app.prefs().edit().clear().putString("lang", "it").putString("warmup", "off").commit();
        Files.write(new File(app.videoDir(), "Film.mp4").toPath(), new byte[]{1});
        Files.write(new File(app.videoDir(), "Film.it.srt").toPath(), ("1\n00:00:01,000 --> 00:00:09,000\n" + LONG + "\n\n2\n00:00:10,000 --> 00:00:19,000\nVa bene.\n\n").getBytes(StandardCharsets.UTF_8));
    }

    @After public void clean() {
        if (c != null) c.pause().stop().destroy();
        FakeFilm.back();
        File[] fs = app.videoDir().listFiles();
        if (fs != null) for (File f : fs) assertTrue(f.delete());
    }

    private void run(int ms) { ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS); }

    /** Opens the video and plays up to 5 s, in the middle of the first line. */
    private void open() throws Exception {
        c = Robolectric.buildActivity(Player.class, new Intent(app, Player.class).putExtra("path", new File(app.videoDir(), "Film.mp4").getPath())).setup();
        run(300);
        FakeFilm.last.play();
        for (int k = 0; k < 600 && FakeFilm.last.getCurrentPosition() < 5000; k++) run(20);
        for (int k = 0; k < 100 && !(line() != null && line().getText() instanceof android.text.Spanned && ((android.text.Spanned) line().getText()).getSpans(0, 5, Colourer.WordSpan.class).length > 0); k++) { Thread.sleep(20); run(1); }
        assertNotNull("the line is on the screen", line());
    }

    private TextView line() { return find(c.get().getWindow().getDecorView(), LONG); }

    private static TextView find(View v, String text) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().equals(text)) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView t = find(((ViewGroup) v).getChildAt(i), text); if (t != null) return t; }
        return null;
    }

    /** A finger on the word "facciamo". */
    private void tapWord() {
        TextView t = line();
        Layout l = t.getLayout();
        int at = LONG.indexOf("facciamo") + 3;
        float x = l.getPrimaryHorizontal(at) + t.getTotalPaddingLeft(), y = (l.getLineTop(0) + l.getLineBottom(0)) / 2f + t.getTotalPaddingTop();
        long now = SystemClock.uptimeMillis();
        t.dispatchTouchEvent(MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0));
        run(150);
        t.dispatchTouchEvent(MotionEvent.obtain(now, now + 150, MotionEvent.ACTION_UP, x, y, 0));
        run(400);
    }

    private void lookUp() throws Exception {
        open();
        long at = FakeFilm.last.getCurrentPosition();
        tapWord();
        assertNotNull("the word card is open", ShadowDialog.getLatestDialog());
        assertFalse(FakeFilm.last.getPlayWhenReady());
        long now = FakeFilm.last.getCurrentPosition();
        assertTrue("it stays where it was: " + at + " -> " + now, now >= at && now < at + 600);
        ShadowDialog.getLatestDialog().dismiss();
        run(300);
        assertEquals("also when the card is closed", now, FakeFilm.last.getCurrentPosition(), 50);
    }

    @Test public void aLookUpInTheListDoesNotPlayTheLineAgain() throws Exception { lookUp(); }

    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test public void norInFullScreen() throws Exception { lookUp(); }

    @Test public void aTapBesideTheTextStillGoesToTheLine() throws Exception {
        open();
        View row = line();
        while (!(row.getParent() instanceof ListView)) row = (View) row.getParent();
        row.performClick();
        assertTrue(FakeFilm.last.getCurrentPosition() < 1200);
        assertTrue(FakeFilm.last.getPlayWhenReady());
    }

    @Test public void uprightAndSidewaysHaveTheirOwnChoice() throws Exception {
        app.prefs().edit().putString(Player.lk("sub_vis"), "off").putString(Player.lk("sub_vis" + Player.SIDEWAYS), "always").commit();
        c = Robolectric.buildActivity(Player.class, new Intent(app, Player.class).putExtra("path", new File(app.videoDir(), "Film.mp4").getPath())).setup();
        FakeFilm.last.play();
        for (int k = 0; k < 600 && FakeFilm.last.getCurrentPosition() < 5000; k++) run(20);
        assertEquals("upright: never", null, line());
        turn("+land");
        assertNotNull("sideways: always", line());
        turn("+port");
        assertEquals("upright again: never", null, line());
    }

    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test public void sidewaysFollowsTheOldChoiceUntilItHasItsOwn() throws Exception {
        app.prefs().edit().putString(Player.lk("sub_vis"), "paused").commit();
        c = Robolectric.buildActivity(Player.class, new Intent(app, Player.class).putExtra("path", new File(app.videoDir(), "Film.mp4").getPath())).setup();
        FakeFilm.last.play();
        for (int k = 0; k < 600 && FakeFilm.last.getCurrentPosition() < 5000; k++) run(20);
        assertEquals(null, line());
        FakeFilm.last.pause();
        settle();
        assertNotNull(line());
    }

    private void turn(String to) throws Exception {
        RuntimeEnvironment.setQualifiers(to);
        c.configurationChange(app.getResources().getConfiguration());
        settle();
    }

    private void settle() throws Exception { for (int k = 0; k < 40; k++) { Thread.sleep(10); run(50); } }

    @Config(qualifiers = "w891dp-h411dp-land-xhdpi")
    @Test public void theBlackBoxIsAsWideAsTheText() throws Exception {
        open();
        TextView t = line();
        Layout l = t.getLayout();
        assertTrue("two lines", l.getLineCount() >= 2);
        float w = 0;
        for (int i = 0; i < l.getLineCount(); i++) w = Math.max(w, l.getLineWidth(i));
        assertEquals(w + t.getTotalPaddingLeft() + t.getTotalPaddingRight(), t.getWidth(), 4);
        android.graphics.Region all = new android.graphics.Region();
        all.setPath(((Snug) t).shape(), new android.graphics.Region(0, 0, t.getWidth(), t.getHeight()));
        int last = l.getLineCount() - 1, y = t.getTotalPaddingTop() + (l.getLineTop(last) + l.getLineBottom(last)) / 2;
        assertTrue("dark behind the short last line", all.contains(t.getWidth() / 2, y));
        assertFalse("nothing beside it", all.contains(20, y));
        FakeFilm.last.seekTo(12000);
        settle();
        TextView s = find(c.get().getWindow().getDecorView(), "Va bene.");
        assertNotNull(s);
        assertTrue("a short line has a short box", s.getWidth() < 400);
    }
}
