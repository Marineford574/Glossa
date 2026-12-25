package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.media3.common.PlaybackException;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** The clip digest, and the volume of videos and podcasts (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class SwipeTest {
    private App app;
    private ActivityController<Swipe> c;

    @Before public void setUp() throws Exception {
        app = App.get();
        app.prefs().edit().clear().putString("lang", "it").commit();
        clean();
        FakeFilm.use();
        app.store("it").markKnown(new HashSet<>(Arrays.asList("il", "dorme", "sul", "divano", "tutto", "giorno", "dove", "hai", "messo", "la", "in", "casa")));
        video("Prova S01E01.mkv", "1\n00:00:10,000 --> 00:00:13,000\nIl gatto dorme sul divano tutto il giorno.\n\n2\n00:01:00,000 --> 00:01:03,000\nDove hai messo la scala in casa?\n");
        video("Altro S02E03.mkv", "1\n00:05:00,000 --> 00:05:03,000\nIl gatto dorme tutto il giorno in casa.\n\n2\n00:06:00,000 --> 00:06:02,000\nQuesto martello pesa troppo per te.\n");
    }

    @After public void clean() {
        if (c != null) { c.pause().stop().destroy(); c = null; }
        FakeFilm.back();
        app.store("it").markUnknown(new HashSet<>(app.store("it").knownWords()));
        for (java.util.Map<String, Object> x : app.store("it").saved()) app.store("it").unsave(String.valueOf(x.get("word")));
        File[] fs = app.videoDir().listFiles();
        if (fs != null) for (File f : fs) assertTrue(f.delete());
    }

    private void video(String name, String srt) throws Exception {
        Files.write(new File(app.videoDir(), name).toPath(), new byte[]{1});
        Files.write(new File(app.videoDir(), name.replace(".mkv", ".it.srt")).toPath(), srt.getBytes(StandardCharsets.UTF_8));
        Files.write(new File(app.videoDir(), name.replace(".mkv", ".en.srt")).toPath(), "1\n00:00:10,000 --> 00:00:13,000\nThis is the English one, not to be used.\n".getBytes(StandardCharsets.UTF_8));
    }

    static void until(BooleanSupplier ok) throws InterruptedException {
        for (int k = 0; k < 300 && !ok.getAsBoolean(); k++) { ShadowLooper.idleMainLooper(); Thread.sleep(10); }
        assertTrue(ok.getAsBoolean());
    }

    static View find(View v, String has) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (has.equals(String.valueOf(v.getContentDescription())) || v instanceof TextView && ((TextView) v).getText().toString().startsWith(has)) return v;
        if (v instanceof ViewGroup) for (int k = 0; k < ((ViewGroup) v).getChildCount(); k++) { View f = find(((ViewGroup) v).getChildAt(k), has); if (f != null) return f; }
        return null;
    }

    private View see(String s) { ShadowLooper.idleMainLooper(); return find(c.get().getWindow().getDecorView(), s); }

    @Test public void eachWordOnceTheOftenestFirst() {
        List<Swipe.Item> l = Swipe.here("it", new HashSet<>());
        assertEquals("gatto and scala; the line with several new words is no clip", 2, l.size());
        assertEquals("gatto", l.get(0).word);
        assertEquals("scala", l.get(1).word);
        assertEquals("scala", Swipe.here("it", new HashSet<>(Arrays.asList("gatto"))).get(0).word);
    }

    @Test public void swipeAndKeep() throws Exception {
        c = Robolectric.buildActivity(Swipe.class).setup();
        until(() -> see("Il gatto dorme") != null);
        FakeFilm f = FakeFilm.last;
        assertTrue(f.isPlaying());
        ShadowLooper.idleMainLooper(6, TimeUnit.SECONDS);
        assertNotNull("it stays until you swipe", see("Il gatto dorme"));
        see("Tap to keep the word").performClick();
        assertNotNull(see("✓ Kept"));
        assertEquals("gatto", app.store("it").saved().get(app.store("it").saved().size() - 1).get("word"));
        c.get().swipe(true);
        assertNotNull(see("Dove hai messo"));
        assertNotNull(see("Tap to keep the word"));
        c.get().swipe(false);
        see("✓ Kept").performClick();
        assertNotNull(see("Tap to keep the word"));
        assertTrue(app.store("it").saved().stream().noneMatch(x -> "gatto".equals(x.get("word"))));
        c.get().swipe(true);
        c.get().swipe(true);
        assertNotNull(see("That was the last one."));
        assertFalse(f.isPlaying());
        c.pause().stop();
        c.start().resume();
        assertNotNull(see("That was the last one."));
    }

    @Test public void theFingerSwipesAndTaps() throws Exception {
        c = Robolectric.buildActivity(Swipe.class).setup();
        until(() -> see("Il gatto dorme") != null);
        int x = 200;
        touch(android.view.MotionEvent.ACTION_DOWN, x, 300);
        touch(android.view.MotionEvent.ACTION_UP, x, 300);
        assertNotNull("a tap on the picture keeps the word", see("✓ Kept"));
        touch(android.view.MotionEvent.ACTION_DOWN, x, 400);
        touch(android.view.MotionEvent.ACTION_MOVE, x, 300);
        touch(android.view.MotionEvent.ACTION_UP, x, 200);
        assertNotNull(see("Dove hai messo"));
        assertNotNull("the swipe is no tap", see("Tap to keep the word"));
    }

    private void touch(int what, float x, float y) {
        long t = android.os.SystemClock.uptimeMillis();
        android.view.MotionEvent e = android.view.MotionEvent.obtain(t, t, what, x, y, 0);
        c.get().dispatchTouchEvent(e);
        e.recycle();
        ShadowLooper.idleMainLooper();
    }

    @Test public void whatIsKnownAndWhatDoesNotPlayGoes() throws Exception {
        c = Robolectric.buildActivity(Swipe.class).setup();
        until(() -> see("Il gatto dorme") != null);
        see("I know it").performClick();
        assertTrue(app.store("it").isKnown("gatto"));
        assertNotNull(see("Dove hai messo"));
        FakeFilm.last.fail(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED);
        assertNull(see("Dove hai messo"));
        assertNotNull(see("No clips yet."));
    }

    @Test public void theOnesOnThePcToo() throws Exception {
        try (FakePc pc = new FakePc((p, b) -> p.startsWith("/api/missing") ? FakePc.text("{\"rows\":[{\"w\":\"quindi\"},{\"w\":\"gatto\"},{\"w\":\"niente\"}]}")
                : p.startsWith("/api/pocket/search") ? FakePc.text(p.contains("q=quindi") ? "{\"results\":[{\"text\":\"Allora quindi vieni con noi a cena?\",\"id\":\"zz\",\"file\":\"Terza.mkv\",\"name\":\"Terza\",\"start\":33,\"end\":35,\"unknown\":0,\"hl\":[\"quindi\"]},"
                + "{\"text\":\"Quindi un altro molto difficile qui.\",\"id\":\"yy\",\"file\":\"T.mkv\",\"name\":\"T\",\"start\":3,\"end\":5,\"unknown\":2,\"hl\":[\"quindi\"]}]}" : "{\"results\":[]}") : null)) {
            app.prefs().edit().putString("pc_link", pc.link()).commit();
            c = Robolectric.buildActivity(Swipe.class).setup();
            until(() -> see("Il gatto dorme") != null);
            c.get().swipe(true); ShadowLooper.idleMainLooper();
            until(() -> { if (see("Allora quindi") != null) return true; c.get().swipe(true); return false; });
            assertTrue(FakeFilm.last.opened.toString().contains("/api/pocket/file?id=zz"));
            assertNotNull(see("Terza · "));
        }
    }

    @Test public void theVolumeIsKeptForEachKind() {
        android.widget.LinearLayout g = new android.widget.LinearLayout(app);
        android.app.Activity a = Robolectric.buildActivity(android.app.Activity.class).setup().get();
        g = Ui.group(a);
        Loud.rows(g, Loud.POD);
        find(g, "2×").performClick();
        assertEquals(2f, Loud.boost(Loud.POD), 0.01f);
        assertEquals(1f, Loud.boost(Loud.VIDEO), 0.01f);
        assertFalse(Loud.even(Loud.POD));
    }

    /** The sound really goes through it, and comes out as long as it went in. */
    @Test public void theSoundGoesThrough() throws Exception {
        app.prefs().edit().putFloat("loud_boost_video", 2f).commit();
        Loud.use(Loud.VIDEO);
        Loud.Through t = new Loud.Through();
        t.configure(new androidx.media3.common.audio.AudioProcessor.AudioFormat(8000, 1, androidx.media3.common.C.ENCODING_PCM_16BIT));
        t.flush(androidx.media3.common.audio.AudioProcessor.StreamMetadata.DEFAULT);
        java.nio.ByteBuffer in = java.nio.ByteBuffer.allocateDirect(200).order(java.nio.ByteOrder.nativeOrder());
        for (int i = 0; i < 100; i++) in.putShort((short) 1000);
        in.flip();
        t.queueInput(in);
        java.nio.ByteBuffer out = t.getOutput();
        assertEquals(0, in.remaining());
        assertEquals(200, out.remaining());
        assertEquals(2000, out.getShort(100), 5);
        Loud.use(Loud.POD);
        in.rewind();
        t.queueInput(in);
        assertEquals(1000, t.getOutput().getShort(100));
        Loud.use("");
    }
}
