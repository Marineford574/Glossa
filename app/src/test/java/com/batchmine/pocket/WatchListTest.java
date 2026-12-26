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
    private volatile String list;
    private FakePc pc;

    private static String video(String id, String name, String show, String sid) { return "{\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"series\":\"Mapa\",\"size\":5,\"show\":\"" + show + "\",\"sid\":\"" + sid + "\"}"; }

    @Before public void setUp() throws Exception {
        pc = new FakePc((path, body) -> path.startsWith("/api/pocket/videos") ? FakePc.text("{\"videos\":[" + list + "]}") : null);
        App.get().prefs().edit().clear().putString("lang", LANG).putString("pc_link", pc.link()).commit();
        PcVideos.ASKED.clear();
    }

    @After public void tearDown() throws Exception { pc.close(); PcVideos.ASKED.clear(); App.get().prefs().edit().clear().commit(); }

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
}
