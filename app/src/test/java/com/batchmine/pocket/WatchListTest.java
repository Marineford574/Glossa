package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

/** The PC's videos as Watch and Home show them: taken apart once for each list the PC sends, not each time a page is drawn (26 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class WatchListTest {
    private static final String LANG = "hr";                                  // (no other test has a list in it)
    private volatile String list, shows = "";
    private FakePc pc;

    private static String video(String id, String name, String show, String sid) { return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"series\":\"Mapa\",\"size\":5,\"show\":\"" + show + "\",\"sid\":\"" + sid + "\"}"; }

    @Before public void setUp() throws Exception {
        pc = new FakePc((path, body) -> path.startsWith("/api/pocket/videos") ? FakePc.text("{\"videos\":[" + list + "]}")
                : path.startsWith("/api/pocket/shows") && !shows.isEmpty() ? FakePc.text("{\"shows\":[" + shows + "]}") : path.startsWith("/api/pocket/cover") ? FakePc.text("a picture of " + path) : null);
        App.get().prefs().edit().clear().putString("lang", LANG).putString("pc_link", pc.link()).commit();
        PcVideos.forgetForTest();
    }

    @After public void tearDown() throws Exception { pc.close(); PcVideos.forgetForTest(); new File(App.get().dir("pclists"), "shows_" + LANG + ".json").delete(); App.get().prefs().edit().clear().commit(); }

    private boolean ask() throws Exception {
        boolean[] told = {false};
        assertTrue(PcVideos.refresh(LANG, false, () -> told[0] = true));
        for (int i = 0; i < 200 && !PcVideos.asked(LANG); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue("the PC answered", PcVideos.asked(LANG) && !PcVideos.offline);
        return told[0];
    }

    @Test public void theListIsKeptAndANewOneTakesItsPlace() throws Exception {
        list = video("b2", "Serija S01E10.mkv", "Serija", "s1") + "," + video("a1", "Serija S01E02.mkv", "Serija", "s1") + "," + video("c3", "01.mkv", "", "") + "," + video("d4", "01.mkv", "Druga", "s2");
        ask();
        List<PcVideos.Series> one = PcVideos.series(LANG), two = PcVideos.series(LANG);
        PcVideos.Series s = one.stream().filter(x -> x.key.equals("s1")).findFirst().get();
        assertEquals("in the order of the episodes", "a1", s.eps.get(0).id);
        assertEquals("b2", s.eps.get(1).id);
        assertEquals(3, one.size());
        assertSame("its name is not taken apart again", s.eps.get(0).ep, two.stream().filter(x -> x.key.equals("s1")).findFirst().get().eps.get(0).ep);
        assertTrue(PcVideos.has(LANG, "a1") && !PcVideos.has(LANG, "e5"));
        assertTrue(PcVideos.twice(LANG, "01.MKV") && !PcVideos.twice(LANG, "Serija S01E02.mkv"));

        App.get().prefs().edit().putBoolean("vdone_here.mkv", true).putString("vid_here.mkv", "a1").commit();       // what changes on the phone shows at once
        File f = new File(App.get().videoDir(), "here.mkv");
        Files.write(f.toPath(), new byte[5]);
        PcVideos.Item i = PcVideos.series(LANG).stream().filter(x -> x.key.equals("s1")).findFirst().get().eps.get(0);
        assertTrue(i.done && i.copy && f.equals(i.here));
        assertTrue(f.delete());

        PcVideos.ASKED.clear();
        assertTrue("the first answer is always shown", ask());
        PcVideos.ASKED.put(LANG, 1L);
        list = video("a1", "Serija S01E02.mkv", "Serija", "s1");
        assertTrue(PcVideos.refresh(LANG, false, () -> list = null));
        for (int k = 0; k < 200 && list != null; k++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertEquals("the new list", 1, PcVideos.series(LANG).size());
        assertFalse(PcVideos.has(LANG, "b2"));
        assertTrue("and it is on the phone for the next start", new String(Files.readAllBytes(new File(App.get().dir("pclists"), "videos_" + LANG + ".json").toPath())).contains("a1"));
    }

    private static String ep(String id, int num, String title, boolean before) { return "{\"id\":\"" + id + "\",\"num\":" + num + ",\"title\":\"" + title + "\"" + (before ? ",\"before\":true" : "") + "}"; }
    private static String season(String sid, String label, String v, String eps) {
        return "{\"sid\":\"" + sid + "\",\"key\":\"series:/v/" + label + "\",\"label\":\"" + label + "\",\"meta\":{\"desc\":\"About " + label + "\",\"t\":5},\"pics\":[\"poster\",\"banner\"],\"v\":\"" + v + "\",\"eps\":[" + eps + "]}";
    }

    /** (27 Dec 2026) Seasons were series of their own, "Season 2/01.mkv" had no season, and an episode was called what its file is called. */
    @Test public void aSeriesIsWhatItIsOnThePc() throws Exception {
        list = video("b1", "01.mkv", "Serija · Druga", "s2") + "," + video("a2", "Serija 02.mkv", "Serija · Prva", "s1") + "," + video("a1", "Serija 01.mkv", "Serija · Prva", "s1") + "," + video("b2", "02.mkv", "Serija · Druga", "s2") + "," + video("f", "Film.mkv", "Film", "s3");
        shows = "{\"id\":\"sh\",\"name\":\"Moja serija\",\"seasons\":[" + season("s1", "Season 1", "aa", ep("a1", 1, "Prva", true) + "," + ep("a2", 2, "Episode 2", false)) + "," + season("s2", "Druga", "bb", ep("b1", 1, "Početak", false) + "," + ep("b2", 2, "Kraj", false)) + "]}";
        ask();
        List<PcVideos.Series> all = PcVideos.series(LANG);
        assertEquals("one series and the film", 2, all.size());
        PcVideos.Series s = all.stream().filter(x -> x.key.equals("sh")).findFirst().get();
        assertEquals("Moja serija", s.name);
        assertEquals("[a1, a2, b1, b2]", s.eps.stream().map(x -> x.id).collect(java.util.stream.Collectors.toList()).toString());
        assertEquals("S1 · Ep 2", s.eps.get(1).subject());
        assertEquals("Druga · Ep 1 · Početak", s.eps.get(2).subject());
        assertEquals("the one before where it was begun does not count", 3, s.total());
        assertEquals("a2", s.next().id);
        assertEquals("[b1, b2]", s.only(1).eps.stream().map(x -> x.id).collect(java.util.stream.Collectors.toList()).toString());
        assertEquals("tall:s1.aa", s.pictures()[2]);
        assertEquals("poster:b1", s.frame(s.eps.get(2))[0]);

        App.get().prefs().edit().putInt("serkeep_s2", 3).commit();                    // chosen when a season stood alone
        assertEquals(3, Convert.keeps(s));
        Convert.keep("sh", 0);
        assertEquals(0, Convert.keeps(s));

        PcVideos.forgetForTest();                                                       // the next start, with the PC off
        assertEquals("kept on the phone", "Moja serija", PcVideos.series(LANG).stream().filter(x -> x.key.equals("sh")).findFirst().get().name);
    }

    @Test public void picturesStayUntilTheSeriesIsGoneOnThePc() throws Exception {
        String two = video("b1", "01.mkv", "Druga", "s2"), one = video("a1", "Prva 01.mkv", "Prva", "s1") + "," + video("a2", "Prva 02.mkv", "Prva", "s1");
        list = one + "," + two;
        shows = "{\"id\":\"s1\",\"name\":\"Prva\",\"seasons\":[" + season("s1", "", "aa", ep("a1", 1, "", false) + "," + ep("a2", 2, "", false)) + "]},{\"id\":\"s2\",\"name\":\"Druga\",\"seasons\":[" + season("s2", "", "bb", ep("b1", 1, "", false)) + "]}";
        ask();
        File dir = App.get().dir("pcpics");
        File old = new File(dir, "tall_s1.zz.jpg"), a = new File(dir, "tall_s1.aa.jpg"), b = new File(dir, "tall_s2.bb.jpg");
        Files.write(old.toPath(), new byte[]{1});
        App.get().prefs().edit().putBoolean("vdone_Prva 01.mkv", true).commit();
        PcPics.keep(LANG, PcVideos.series(LANG), true);
        for (int i = 0; i < 200 && !(a.isFile() && b.isFile() && !old.isFile()); i++) Thread.sleep(20);
        assertTrue("the covers are here, the one it had before is not", a.isFile() && b.isFile() && !old.isFile());
        assertTrue(pc.asked.toString(), pc.asked.stream().anyMatch(x -> x.contains("/api/pocket/cover?id=s1&kind=poster")));
        list = one;
        PcVideos.ASKED.put(LANG, 1L);
        assertTrue(PcVideos.refresh(LANG, true, () -> { }));
        for (int i = 0; i < 200 && b.isFile(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue("only that of the series that is gone went", a.isFile() && !b.isFile());
        for (File f : dir.listFiles()) assertTrue(f.delete());
    }
}
