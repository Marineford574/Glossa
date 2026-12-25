package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.media.browse.MediaBrowser.MediaItem;
import android.net.Uri;

import com.batchmine.pocket.core.Book;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** In the car: what Android Auto lists and plays (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class CarTest {
    private final App app = App.get();
    private ServiceController<Car> c;
    private ServiceController<Listen> l;
    private File shows;

    @Before public void setUp() throws Exception {
        app.prefs().edit().clear().putString("lang", "it").commit();
        FakeFilm.use();
        shows = new File(app.dir("pclists"), "podcasts_it.json");
        Files.write(shows.toPath(), ("[{\"show\":\"s1\",\"title\":\"Città e parole\",\"episodes\":[{\"ep\":\"3\",\"title\":\"Il mare\",\"dur\":1200},{\"ep\":\"2\",\"title\":\"Il monte\",\"dur\":1200},{\"ep\":\"1\",\"title\":\"Il fiume\",\"dur\":1200}]},"
                + "{\"show\":\"s2\",\"title\":\"Non copiato\",\"episodes\":[{\"ep\":\"1\",\"title\":\"Uno\"}]}]").getBytes(StandardCharsets.UTF_8));
        PcPods.forgetForTest();
        copy("Il mare", "s1/3");
        copy("Il monte", "s1/2");
        Files.write(new File(app.videoDir(), "Il monte.it.srt").toPath(), "1\n00:00:10,000 --> 00:00:12,000\nUna riga.\n\n2\n00:01:50,000 --> 00:01:55,000\nLa seconda.\n".getBytes(StandardCharsets.UTF_8));
        app.prefs().edit().putFloat("vpos_Il monte.vlink", 120f).putFloat("vdur_Il monte.vlink", 1200f).putLong("vpost_Il monte.vlink", 5000).commit();
        Book b = new Book();
        b.id = "pcabc"; b.title = "Il \"barone\" rampante"; b.lang = "it";
        Book.Chapter ch = new Book.Chapter("Uno"); ch.paras.add("Testo."); b.chapters.add(ch);
        b.write(new File(app.dir("books"), "pcabc.json"));
        Files.write(new File(PcPods.audioDir(), "book_abc.ogg").toPath(), new byte[2000]);
        File facts = new File(app.getFilesDir(), "bookaudio"); facts.mkdirs();
        Files.write(new File(facts, "abc.json").toPath(), "{}".getBytes(StandardCharsets.UTF_8));
    }

    private void copy(String name, String key) throws Exception {
        File snd = new File(PcPods.audioDir(), name + ".ogg"), link = new File(app.videoDir(), name + ".vlink");
        Files.write(snd.toPath(), new byte[2000]);
        Files.write(link.toPath(), (Uri.fromFile(snd) + "\n").getBytes(StandardCharsets.UTF_8));
        app.prefs().edit().putString("vpod_" + link.getName(), key).commit();
    }

    @After public void tearDown() {
        if (l != null) l.destroy();
        if (c != null) c.destroy();
        assertNull(Car.now);
        FakeFilm.back();
        for (File f : PcPods.audioDir().listFiles()) assertTrue(f.delete());
        for (File f : app.videoDir().listFiles()) assertTrue(f.delete());
        assertTrue(shows.delete() && new File(app.dir("books"), "pcabc.json").delete() && new File(new File(app.getFilesDir(), "bookaudio"), "abc.json").delete());
        PcPods.forgetForTest();
    }

    private static String names(List<MediaItem> l) { StringBuilder b = new StringBuilder(); for (MediaItem m : l) b.append(m.isPlayable() ? "▶" : "").append(m.getDescription().getTitle()).append(" (").append(m.getDescription().getSubtitle()).append(") "); return b.toString().trim(); }

    @Test public void whatIsOnThePhoneIsListed() {
        assertEquals("Go on (null) Podcasts (null) Audiobooks (null)", names(Car.children("root")));
        assertEquals("Città e parole (2 episodes)", names(Car.children("pods")));
        assertEquals("▶Il mare (20 min) ▶Il monte (18 min left)", names(Car.children(Car.children("pods").get(0).getMediaId())));
        assertEquals("▶Il \"barone\" rampante (Audiobook)", names(Car.children("books")));
        assertTrue(names(Car.children("last")), names(Car.children("last")).startsWith("▶Il monte (Città e parole · 18 min left) ▶Il \"barone\""));
    }

    @Test public void askedForByVoice() {
        assertEquals("ep:Il mare.vlink", Car.find("il mare"));
        assertEquals("without the accent", "ep:Il monte.vlink", Car.find("citta e parole"));
        assertEquals("book:abc", Car.find("barone"));
        assertEquals("what you heard last", "ep:Il monte.vlink", Car.find(""));
    }

    @Test public void onlyTheCarMayLook() {
        Shadows.shadowOf(app.getPackageManager()).setPackagesForUid(20001, "com.google.android.projection.gearhead");
        Shadows.shadowOf(app.getPackageManager()).setPackagesForUid(20002, "com.some.app");
        assertTrue(Car.may(app, "com.google.android.projection.gearhead", 20001));
        assertFalse(Car.may(app, "com.some.app", 20002));
        assertFalse("says it is the car", Car.may(app, "com.google.android.projection.gearhead", 20002));
    }

    @Test public void playsUnderTheCarsSessionAndGoesOnFromYourPlace() {
        c = Robolectric.buildService(Car.class).create();
        Car car = c.get();
        assertNotNull(car.getSessionToken());
        assertTrue(Car.play(car, "ep:Il monte.vlink"));
        Intent i = Shadows.shadowOf(app).getNextStartedService();
        assertEquals(Listen.class.getName(), i.getComponent().getClassName());
        l = Robolectric.buildService(Listen.class, i).create().startCommand(0, 1);
        ShadowLooper.idleMainLooper();
        assertTrue(FakeFilm.last.isPlaying());
        assertEquals(118000, FakeFilm.last.getCurrentPosition(), 1500);
        assertSame(car.session, l.get().session());
        l.get().onStartCommand(new Intent(Listen.PREV), 0, 2);
        assertEquals("a line back", 110000, FakeFilm.last.getCurrentPosition(), 1500);
        l.destroy(); l = null;
        assertTrue("the car keeps its session, and it plays again", Car.play(car, "ep:Il mare.vlink"));
        l = Robolectric.buildService(Listen.class, Shadows.shadowOf(app).getNextStartedService()).create().startCommand(0, 1);
        ShadowLooper.idleMainLooper();
        assertSame(car.session, l.get().session());
        assertTrue(FakeFilm.last.isPlaying());
        assertFalse(Car.play(car, "ep:weg.vlink"));
    }

    @Test public void takesOverWhatPlaysAlready() {
        assertTrue(Car.play(app, "book:abc"));
        l = Robolectric.buildService(Listen.class, Shadows.shadowOf(app).getNextStartedService()).create().startCommand(0, 1);
        ShadowLooper.idleMainLooper();
        c = Robolectric.buildService(Car.class).create();
        assertSame(l.get().session(), c.get().session);
        c.destroy(); c = null;
        assertTrue("it plays on when the car is gone", FakeFilm.last.isPlaying());
    }
}
