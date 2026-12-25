package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.view.View;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

/** The listening queue (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class LaterTest {
    private App app;
    private Listen l;
    private File bookSound;

    @Before public void setUp() throws Exception {
        app = App.get();
        app.prefs().edit().clear().putString("lang", "it").commit();
        FakeFilm.use();
        for (String n : new String[]{"Uno.mp3", "Due.mp3", "Tre.mp3"}) Files.write(new File(app.videoDir(), n).toPath(), new byte[]{1});
        bookSound = new File(PcPods.audioDir(), "book_abc.ogg");
        Files.write(bookSound.toPath(), new byte[2000]);
    }

    @After public void clean() {
        if (l != null) l.onDestroy();
        FakeFilm.back();
        bookSound.delete();
        for (String n : new String[]{"Uno.mp3", "Due.mp3", "Tre.mp3"}) new File(app.videoDir(), n).delete();
    }

    private Later.Item item(String n) { return Later.video(new File(app.videoDir(), n + ".mp3"), n, "Prova", "it", ""); }

    private String order() { StringBuilder b = new StringBuilder(); for (Later.Item i : Later.all()) b.append(i.title).append(' '); return b.toString().trim(); }

    /** What was asked of Listen is done, as Android does it. */
    private void started() {
        Intent i = Shadows.shadowOf(app).getNextStartedService();
        assertNotNull("something plays", i);
        if (l == null) l = Robolectric.buildService(Listen.class, i).create().startCommand(0, 1).get(); else l.onStartCommand(i, 0, 2);
        ShadowLooper.idleMainLooper();
    }

    @Test public void theOrderIsYours() {
        Later.add(item("Uno"), false); Later.add(item("Due"), false); Later.add(item("Tre"), true);
        assertEquals("Tre Uno Due", order());
        Later.add(item("Due"), true);
        assertEquals("moved, not twice", "Due Tre Uno", order());
        Later.move(2, 0);
        assertEquals("Uno Due Tre", order());
        assertTrue(new File(app.videoDir(), "Due.mp3").delete());
        assertEquals("a file that is gone is gone here too", "Uno Tre", order());
    }

    @Test public void oneAfterTheOther() {
        for (String s : new String[]{"Uno", "Due", "Tre"}) Later.add(item(s), false);
        app.prefs().edit().putFloat("vpos_Due.mp3", 100f).commit();
        assertTrue(Later.play(app, 0));
        started();
        assertTrue(FakeFilm.last.opened.toString().endsWith("Uno.mp3"));
        Later.add(item("Tre"), true);
        assertEquals("next is after the one that plays", "Uno Tre Due", order());
        FakeFilm.last.end();
        ShadowLooper.idleMainLooper();
        started();
        assertTrue(FakeFilm.last.opened.toString().endsWith("Tre.mp3"));
        assertEquals("the one heard is out", "Tre Due", order());
        FakeFilm.last.end();
        ShadowLooper.idleMainLooper();
        started();
        assertEquals("from where you stopped", 98000, FakeFilm.last.getCurrentPosition(), 1500);
        FakeFilm.last.end();
        ShadowLooper.idleMainLooper();
        assertEquals("", order());
        assertNull("and it is quiet", Shadows.shadowOf(app).getNextStartedService());
    }

    @Test public void somethingElseDoesNotDisturbIt() {
        Later.add(item("Uno"), false);
        assertFalse("another one ended", Later.over(app, "Altro.mp3"));
        assertFalse("not started from here", Later.over(app, "Uno.mp3"));
        assertEquals("Uno", order());
    }

    @Test public void aPartOfAnAudiobook() throws Exception {
        FakeFilm.length = 7200000;
        File facts = facts();
        try {
            Later.Item b = Later.book("abc", "Pinocchio", "it");
            b.minutes = 10;
            Later.add(b, false); Later.add(item("Uno"), false);
            assertEquals("Pinocchio Uno", order());
            assertTrue(Later.play(app, 0));
            started();
            for (int i = 0; i < 595; i += 5) ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS);
            assertNull(Shadows.shadowOf(app).getNextStartedService());
            for (int i = 0; i < 30; i += 5) ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS);
            started();
            assertTrue(FakeFilm.last.opened.toString().endsWith("Uno.mp3"));
            assertEquals("the place in the book is kept", 605, app.prefs().getFloat("vpos_book_abc.ogg", 0), 12);
            assertFalse("not heard to its end", app.prefs().getBoolean("vdone_book_abc.ogg", false));
        } finally { facts.delete(); }
    }

    private File facts() throws Exception {
        java.lang.reflect.Method m = Audiobook.class.getDeclaredMethod("facts", String.class);
        m.setAccessible(true);
        File f = (File) m.invoke(null, "abc");
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), "{}".getBytes());
        return f;
    }

    @Test public void theSheetAndTheCard() {
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        assertNull(Later.card(a, () -> { }));
        Later.add(item("Uno"), false); Later.add(item("Due"), false);
        assertNotNull(SwipeTest.find(Later.card(a, () -> { }), "2 things"));
        Later.show(a, () -> { });
        View top = ShadowDialog.getLatestDialog().getWindow().getDecorView();
        SwipeTest.find(top, "More about Due").performClick();
        View up = SwipeTest.find(ShadowDialog.getLatestDialog().getWindow().getDecorView(), "Move to the top");
        while (!up.hasOnClickListeners()) up = (View) up.getParent();
        up.performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("Due Uno", order());
    }
}
