package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.batchmine.pocket.core.PcLink;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** Books that are new on the PC come to the phone by themselves. */
@RunWith(RobolectricTestRunner.class)
public class NewBooksTest {
    private static final String OLD = "aaaaaaaaaaa1", NEW = "aaaaaaaaaaa2", AUTO = "aaaaaaaaaaa3", MANGA = "aaaaaaaaaaa4";
    private App app;
    private FakePc pc;
    private volatile String books = "{\"key\":\"" + OLD + "\",\"title\":\"Old\"}";
    private volatile String aside = "", title = "A book";
    private volatile boolean broken;

    @Before public void setUp() throws Exception {
        app = App.get();
        Jobs.forgetForTest();
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/pocket/books")) return FakePc.text("{\"books\":[" + books + "]" + aside + "}");
            if (path.startsWith("/api/pocket/book?") && !broken)
                return FakePc.text("{\"title\":\"" + title + "\",\"lang\":\"de\",\"chapters\":[{\"title\":\"1\",\"paras\":[\"Es war einmal.\"]}]}");
            return null;
        });
        app.prefs().edit().putString("pc_link", pc.link()).putString("lang", "de").commit();
        unmetered(true);
    }

    @After public void tearDown() throws Exception { pc.close(); Jobs.forgetForTest(); }

    private void unmetered(boolean on) {
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        Shadows.shadowOf(cm).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED,
                on ? android.net.ConnectivityManager.TYPE_WIFI : android.net.ConnectivityManager.TYPE_MOBILE, 0, true, android.net.NetworkInfo.State.CONNECTED));
    }

    private static void until(String what, BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 400 && !ok.getAsBoolean(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue(what, ok.getAsBoolean());
    }

    private int look() throws Exception {
        int[] n = {-1};
        Thread t = new Thread(() -> n[0] = NewBooks.look(app, PcLink.parse(pc.link()), Arrays.asList("de")));
        t.start();
        t.join(20000);
        ShadowLooper.idleMainLooper();
        until("the copies are through", () -> Jobs.active() == 0);
        return n[0];
    }

    private boolean here(String key) { return new File(app.dir("books"), "pc" + key + ".json").isFile(); }

    private void more() {
        books += ",{\"key\":\"" + NEW + "\",\"title\":\"New\"},{\"key\":\"" + AUTO + "\",\"title\":\"By itself\",\"auto\":true},{\"key\":\"" + MANGA + "\",\"title\":\"Manga\",\"manga\":true}";
    }

    @Test public void onlyWhatIsNewComes() throws Exception {
        assertEquals("the first look copies nothing", 0, look());
        more();
        assertEquals(1, look());
        assertTrue(here(NEW));
        assertFalse(here(OLD) || here(AUTO) || here(MANGA));
        assertTrue(new File(app.dir("books"), "pc" + NEW + ".json").delete());
        assertEquals("deleted here: it does not come again", 0, look());
        NewBooks.choose(NewBooks.ALL);
        assertEquals("those that add themselves on the PC, when wanted", 1, look());
        assertTrue(here(AUTO));
    }

    @Test public void oneThatFailedIsTriedAgain() throws Exception {
        look();
        more();
        Jobs.Job[] j = new Jobs.Job[1];
        broken = true;
        Thread t = new Thread(() -> NewBooks.look(app, PcLink.parse(pc.link()), Arrays.asList("de")));
        t.start();
        t.join(20000);
        until("it is in the queue", () -> (j[0] = Jobs.get("newbook:" + NEW)) != null);
        assertFalse(here(NEW));
        broken = false;                                                       // the PC gets a book ready while the phone asks again
        until("it came", () -> here(NEW));
    }

    @Test public void notOverMobileDataAndNotWhenOff() throws Exception {
        look();
        more();
        unmetered(false);
        assertEquals(0, look());
        unmetered(true);
        NewBooks.choose(NewBooks.OFF);
        assertEquals(0, look());
        NewBooks.choose(NewBooks.MINE);
        assertEquals("switched on again: new from now on", 0, look());
        assertFalse(here(NEW));
    }

    private static java.util.Set<String> shown() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (MainActivity.BookInfo b : MainActivity.bookList("de")) ids.add(b.id);
        return ids;
    }

    /** Copies of web pages where only a word was looked up go out of Read when the PC says so; the files stay. */
    @Test public void pagesNobodyChoseAreLeftOut() throws Exception {
        String video = "aaaaaaaaaaa5", page = "aaaaaaaaaaa6", read = "aaaaaaaaaaa7";
        look();
        for (String k : new String[]{video, page, read}) books += ",{\"key\":\"" + k + "\",\"title\":\"" + k + "\"}";
        assertEquals(3, look());
        assertEquals(new java.util.HashSet<>(Arrays.asList("pc" + video, "pc" + page, "pc" + read)), shown());
        app.prefs().edit().putFloat("rf_pc" + read, 0.3f).putFloat("rf_pc" + video, 0.3f).commit();
        books = "{\"key\":\"" + OLD + "\",\"title\":\"Old\"}";
        aside = ",\"aside\":[{\"key\":\"" + video + "\",\"social\":true},{\"key\":\"" + page + "\",\"social\":false},{\"key\":\"" + read + "\",\"social\":false}]";
        assertEquals(0, look());
        assertEquals(java.util.Collections.singleton("pc" + read), shown());
        assertTrue(here(video) && here(page));
        aside = "";                                                           // an older PC says nothing: as it was
        look();
        assertEquals(1, shown().size());
        aside = ",\"aside\":[]";                                              // brought back on the PC
        look();
        assertEquals(3, shown().size());
    }

    /** A copy that came with its file's name gets the page's title once the PC knows it. */
    @Test public void savedPagesGetTheirRealName() throws Exception {
        look();
        title = "schnee-in-rom-8c3041";
        books += ",{\"key\":\"" + NEW + "\",\"title\":\"" + title + "\"}";
        assertEquals(1, look());
        assertEquals(title, MainActivity.bookList("de").get(0).title);
        long at = new File(app.dir("books"), "pc" + NEW + ".json").lastModified();
        books = books.replace(title, "Schnee in Rom");
        look();
        MainActivity.BookInfo b = MainActivity.bookList("de").get(0);
        assertEquals("Schnee in Rom", b.title);
        assertEquals(1, b.chapters);
        assertEquals(at, b.file.lastModified());
        books = books.replace("Schnee in Rom", "Anders");                      // a real title is left as it is
        look();
        assertEquals("Schnee in Rom", MainActivity.bookList("de").get(0).title);
    }
}
