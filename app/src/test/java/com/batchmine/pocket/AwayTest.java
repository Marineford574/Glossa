package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.Context;
import android.net.ConnectivityManager;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Feed;
import com.batchmine.pocket.core.Json;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** What the phone gets ready to be used without the PC and without internet: podcasts, articles, the work while it charges, the trip. */
@RunWith(RobolectricTestRunner.class)
public class AwayTest {
    private App app;
    private FakePc web, pc;                       // the internet; the PC
    private volatile int episodes;
    private volatile String pcShows = "[]", pcFeeds = "[]";
    private volatile boolean slow;

    private String feed() {
        StringBuilder sb = new StringBuilder("<rss><channel><title>Slow talk</title><language>de</language>");
        for (int k = episodes; k > 0; k--) sb.append("<item><title>Talk ").append(k).append("</title><guid>g").append(k).append("</guid><pubDate>").append(String.format("%02d", k)).append(" Dec 2026 08:00:00 GMT</pubDate>")
                .append("<itunes:duration>600</itunes:duration><enclosure url='").append(at("/talk" + k + ".mp3")).append("' length='1000'/></item>");
        return sb + "</channel></rss>";
    }

    private String site() {
        StringBuilder sb = new StringBuilder("<rss><channel><title>Il Giornale</title>");
        for (int k = 14; k > 0; k--) sb.append("<item><title>Notizia ").append(k).append("</title><link>").append(at("/art" + k)).append("</link><pubDate>").append(String.format("%02d", k)).append(" Dec 2026 08:00:00 GMT</pubDate></item>");
        return sb + "</channel></rss>";
    }

    private String at(String path) { return web.link().replaceFirst("/\\?.*", path); }

    @Before public void setUp() throws Exception {
        app = App.get();
        episodes = 4;
        slow = false;
        pcShows = pcFeeds = "[]";
        web = new FakePc((path, body) -> {
            if (path.equals("/feed.xml")) return FakePc.text(feed());
            if (path.equals("/rss")) return FakePc.text(site());
            if (path.equals("/home")) return FakePc.text("<html><head><link rel=\"alternate\" type=\"application/rss+xml\" href=\"/rss\"></head><body>Ciao</body></html>");
            if (path.startsWith("/talk")) { while (slow) Thread.sleep(20); return new byte[1000]; }
            if (path.equals("/art13")) return null;                               // this one is gone
            if (path.startsWith("/art")) return FakePc.text("<html><body><article><h1>x</h1><p>" + "Questa è una frase della notizia, lunga abbastanza. ".repeat(8) + "</p><p>" + "E questa è la seconda parte della stessa notizia. ".repeat(8) + "</p></article></body></html>");
            return null;
        });
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/pocket/podcasts")) return FakePc.text("{\"shows\":" + pcShows + "}");
            if (path.startsWith("/api/podcast/subscribe")) {
                String url = Json.str(Json.obj(Json.parse(body)).get("url"), "");
                pcShows = "[{\"show\":\"" + Feed.id(url) + "\",\"title\":\"Slow talk\",\"src\":\"feed\",\"episodes\":[{\"ep\":\"" + Feed.id("g4") + "\",\"title\":\"Talk 4\",\"date\":" + java.time.Instant.parse("2026-12-04T08:00:00Z").getEpochSecond() + ",\"url\":\"" + at("/talk4.mp3") + "\",\"done\":true,\"t\":5}]}]";
                return FakePc.text("{\"id\":\"" + Feed.id(url) + "\"}");
            }
            if (path.startsWith("/api/podcast/unsubscribe")) { pcShows = "[]"; return FakePc.text("{\"ok\":true}"); }
            if (path.startsWith("/api/podcast/set")) return FakePc.text("{\"ok\":true}");
            if (path.startsWith("/api/podcast/list")) return FakePc.text("{\"shows\":[{\"id\":\"" + Feed.id(at("/feed.xml")) + "\",\"url\":\"" + at("/feed.xml") + "\",\"title\":\"Slow talk\"}]}");
            if (path.startsWith("/api/wr/feeds") && body.isEmpty()) return FakePc.text("{\"feeds\":" + pcFeeds + "}");
            if (path.startsWith("/api/wr/feeds")) { pcFeeds = "[{\"url\":\"" + Json.str(Json.obj(Json.parse(body)).get("url"), "") + "\",\"title\":\"Il Giornale\"}]"; return FakePc.text("{\"feeds\":" + pcFeeds + "}"); }
            if (path.startsWith("/api/pocket/push")) return FakePc.text("{\"ok\":true,\"cards\":[],\"levels\":0}");
            if (path.startsWith("/api/pocket/pull")) return FakePc.text("{\"lang\":\"de\",\"has_list\":true,\"known\":[\"wort\"],\"cards\":{},\"seen\":{},\"mined\":[],\"levels\":{},\"extra\":{}}");
            if (path.startsWith("/api/pocket/videos")) return FakePc.text("{\"videos\":[]}");
            return null;
        });
        for (String d : new String[]{"books", "words", "news", "pclists"}) for (File f : app.dir(d).listFiles()) assertTrue(f.delete());
        for (File f : app.videoDir().listFiles()) assertTrue(f.delete());
        for (File f : PcPods.audioDir().listFiles()) assertTrue(f.delete());
        app.forgetStores();
        ShadowLooper.idleMainLooper();
        PcPods.forgetForTest();
        Jobs.forgetForTest();
        new File(app.getFilesDir(), "jobs.json").delete();
        app.prefs().edit().clear().putString("lang", "de").putBoolean("auto_update", false).putInt("pod_kb", 0).commit();
        wifi(true);
    }

    @After public void tearDown() throws Exception { web.close(); pc.close(); }

    private void wifi(boolean on) {
        ConnectivityManager cm = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        Shadows.shadowOf(cm).setDefaultNetworkActive(true);
        android.net.NetworkInfo i = org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, on ? ConnectivityManager.TYPE_WIFI : ConnectivityManager.TYPE_MOBILE, 0, true, true);
        Shadows.shadowOf(cm).setActiveNetworkInfo(i);
        assertEquals(!on, PcPods.metered(app));
    }

    private static void until(String what, BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 500 && !ok.getAsBoolean(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue(what, ok.getAsBoolean());
    }

    private void refresh() throws Exception {
        boolean[] done = {false};
        for (int i = 0; i < 200 && !PcPods.refresh("de", true, () -> done[0] = true); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        until("the podcasts are read", () -> done[0]);
    }

    private PcPods.Show show() { List<PcPods.Show> ss = PcPods.shows("de"); return ss.isEmpty() ? null : ss.get(0); }

    private List<String> copies() { List<String> l = new ArrayList<>(); for (PcPods.Ep e : show().eps) if (e.copy) l.add(e.title); return l; }

    /** Followed with the PC off: it is there at once, the newest two come, and newer ones take their place. */
    @Test public void aPodcastFollowedOnThePhone() throws Exception {
        PcPods.follow(app, "de", PodFeeds.look(at("/feed.xml"), ""));
        assertEquals("Slow talk", show().title);
        assertEquals(4, show().eps.size());
        until("two are here", () -> copies().size() == 2 && Jobs.active() == 0);
        assertEquals("[Talk 4, Talk 3]", copies().toString());
        episodes = 6;
        refresh();
        assertEquals(6, show().eps.size());
        PcPods.upkeep(app, "de");
        until("the new ones are here", () -> copies().toString().equals("[Talk 6, Talk 5]"));
        // one you began stays, whatever is newer
        PcPods.Ep five = show().eps.get(1);
        app.prefs().edit().putFloat("vpos_" + five.here.getName(), 100).putLong("vpost_" + five.here.getName(), System.currentTimeMillis()).commit();
        episodes = 9;
        refresh();
        PcPods.upkeep(app, "de");
        until("the begun one is still here", () -> copies().toString().equals("[Talk 9, Talk 8, Talk 5]"));
        // over mobile data nothing comes
        wifi(false);
        episodes = 11;
        refresh();
        PcPods.upkeep(app, "de");
        assertEquals(0, Jobs.active());
    }

    /** The PC hears of it when it is on, and what it knows of the episodes counts. */
    @Test public void thePcFollowsToo() throws Exception {
        PcPods.keep(Feed.id(at("/feed.xml")), 0);
        PcPods.follow(app, "de", PodFeeds.look(at("/feed.xml"), ""));
        app.prefs().edit().putString("pc_link", pc.link()).commit();
        refresh();
        assertTrue(pc.asked.toString(), pc.asked.stream().anyMatch(s -> s.startsWith("/api/podcast/set") && s.contains("\"lang\":\"de\"")));
        assertEquals(1, show().eps.size());
        assertTrue(show().eps.get(0).done);
        // the PC goes off: the phone finds the new episodes itself, and what was heard stays heard
        pc.close();
        episodes = 5;
        refresh();
        assertTrue(PcPods.offline);
        assertEquals(5, show().eps.size());
        assertEquals("Talk 5", show().eps.get(0).title);
        assertTrue(show().eps.get(1).done);
    }

    @Test public void aPodcastLeftOnThePhone() throws Exception {
        app.prefs().edit().putString("pc_link", pc.link()).commit();
        PcPods.keep(Feed.id(at("/feed.xml")), 0);
        PcPods.follow(app, "de", PodFeeds.look(at("/feed.xml"), ""));
        refresh();
        PcPods.leave("de", show());
        assertEquals(null, show());
        refresh();
        assertEquals("[]", pcShows);
        assertEquals(null, show());
        refresh();
        assertEquals(1, pc.asked.stream().filter(s -> s.startsWith("/api/podcast/unsubscribe")).count());
    }

    /** The newest ten articles lie here as text; a site is found by its page; the PC gets the address of the feed. */
    @Test public void articlesWithoutThePc() throws Exception {
        String[] f = News.find(at("/home"));
        assertEquals(at("/rss"), f[0]);
        assertEquals("Il Giornale", f[1]);
        News.addForTest("de", f[0], f[1]);
        assertTrue(News.fetch("de", true));
        assertEquals(News.READY, News.ready("de"));
        File one = null;
        for (File x : app.dir("news").listFiles()) if (Book.read(x).title.equals("Notizia 14")) one = x;
        assertNotNull(one);
        assertEquals("de", Book.read(one).lang);
        assertEquals(at("/art14"), Book.read(one).source);
        assertTrue(Book.read(one).chapters.get(0).paras.get(0).startsWith("Questa è una frase"));
        // now with the PC: it hears of the site
        app.prefs().edit().putString("pc_link", pc.link()).commit();
        assertTrue(News.fetch("de", false));
        assertTrue(pcFeeds, pcFeeds.contains("/rss"));
        int n = pc.asked.size();
        News.fetch("de", false);
        assertEquals(n + 1, pc.asked.size());                                        // only its list is asked for, nothing is sent twice
    }

    /** While it charges: sync, episodes and articles, without a screen. */
    @Test public void theWorkWhileCharging() throws Exception {
        Night.schedule(app);
        JobScheduler js = (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        JobInfo i = js.getAllPendingJobs().get(0);
        assertTrue(i.isRequireCharging() && i.isPersisted() && i.isPeriodic());
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, i.getNetworkType());

        News.addForTest("de", at("/rss"), "Il Giornale");
        PodFeeds.Found x = PodFeeds.look(at("/feed.xml"), "");
        wifi(false);
        PcPods.follow(app, "de", x);
        wifi(true);
        app.prefs().edit().putString("pc_link", pc.link()).commit();
        AtomicReference<Throwable> bad = new AtomicReference<>();
        Thread t = new Thread(() -> { try { Night.run(app); } catch (Throwable e) { bad.set(e); } });
        t.start();
        until("it is through", () -> !t.isAlive());
        if (bad.get() != null) throw new AssertionError(bad.get());
        assertTrue(app.store("de").isKnown("wort"));
        assertEquals(News.READY, News.ready("de"));
        assertFalse(Sync.busy());
        assertTrue(Night.last(), Night.last().contains("synced with the PC") && Night.last().contains("10 articles ready"));

        app.prefs().edit().putBoolean("night_on", false).commit();
        Night.schedule(app);
        assertTrue(js.getAllPendingJobs().isEmpty());
    }

    /** Android wants its time back in the middle of a copy: it is not lost, and not counted as failed. */
    @Test public void aCopyThatHadToWait() throws Exception {
        slow = true;
        PcPods.follow(app, "de", PodFeeds.look(at("/feed.xml"), ""));
        until("it copies", () -> Jobs.all().stream().anyMatch(j -> j.state.equals("running")));
        Jobs.rest();
        slow = false;
        until("it waits", () -> Jobs.all().stream().allMatch(j -> j.state.equals("waiting")));
        Thread.sleep(200);
        assertEquals(2, Jobs.active());
        assertTrue(copies().isEmpty());
        Jobs.wake(app);
        until("it goes on", () -> copies().size() == 2 && Jobs.active() == 0);
    }

    /** Photos of pages become a book without the PC; Cyrillic needs it. */
    @Test public void pagesReadOnThePhone() throws Exception {
        assertTrue(Ocr.can("sk") && Ocr.can("ja") && !Ocr.can("bg") && !Ocr.can("grc"));
        Ocr.Reader was = Ocr.reader;
        int[] n = {0};
        Ocr.reader = (b, l) -> "Seite " + ++n[0] + " auf " + l + ".";
        try {
            MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
            android.net.Uri u = android.net.Uri.parse("content://x/1");
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            android.graphics.Bitmap.createBitmap(20, 20, android.graphics.Bitmap.Config.ARGB_8888).compress(android.graphics.Bitmap.CompressFormat.PNG, 90, o);
            Shadows.shadowOf(app.getContentResolver()).registerInputStreamSupplier(u, () -> new java.io.ByteArrayInputStream(o.toByteArray()));
            android.content.Intent i = new android.content.Intent();
            i.setClipData(new android.content.ClipData("", new String[]{"image/*"}, new android.content.ClipData.Item(u)));
            i.getClipData().addItem(new android.content.ClipData.Item(u));
            m.onActivityResult(MainActivity.REQ_PHOTO, android.app.Activity.RESULT_OK, i);
            until("the book is there", () -> app.dir("books").list().length == 1 && Jobs.active() == 0);
            Book b = Book.read(app.dir("books").listFiles()[0]);
            assertEquals("de", b.lang);
            assertEquals("[Seite 1 auf de., Seite 2 auf de.]", b.chapters.get(0).paras.toString());
            m.finish();
        } finally { Ocr.reader = was; }
    }

    /** What a trip takes along, and what then works. */
    @Test public void aTrip() throws Exception {
        PcPods.keep(Feed.id(at("/feed.xml")), 0);
        PcPods.follow(app, "de", PodFeeds.look(at("/feed.xml"), ""));
        PcPods.keep(Feed.id(at("/feed.xml")), 0);
        MainActivity m = Robolectric.buildActivity(MainActivity.class).setup().get();
        Trip t = new Trip(m);
        List<Object> books = Json.arr(Json.parse("[{\"key\":\"aaaaaaaaaaaa\",\"title\":\"Das Buch\",\"audio\":\"\"},{\"key\":\"bbbbbbbbbbbb\",\"title\":\"Zwei\",\"audio\":\"x\"}]"));
        List<Trip.Part> ps = t.plan(1, books, null);
        assertEquals("2 podcast episodes", ps.get(0).name);
        assertEquals("Das Buch", ps.get(1).name);
        assertTrue(ps.get(1).on);
        assertFalse(ps.get(2).on);
        assertEquals("4 podcast episodes", t.plan(3, books, null).get(0).name);          // (there are no more than four)
        ps.get(0).get.run();
        until("they are here", () -> copies().size() == 2 && Jobs.active() == 0);
        assertTrue(t.check().stream().anyMatch(c -> (Boolean) c[0] && String.valueOf(c[1]).equals("2 podcast episodes to hear")));
        assertTrue(t.plan(1, null, null).isEmpty());
        Trip.open(m);
        ShadowLooper.idleMainLooper();
        assertNotNull(org.robolectric.shadows.ShadowDialog.getLatestDialog());
        m.finish();
    }

    /** Android 15 ends the work of an app after six hours: the copies wait, are not marked as failed, and go on by themselves. */
    @Test public void copiesGoOnAfterTheSixHours() throws Exception {
        java.util.concurrent.CountDownLatch began = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean may = new java.util.concurrent.atomic.AtomicBoolean();
        Jobs.Job j = new Jobs.Job("six", "A long copy", Jobs.COPY, me -> {
            began.countDown();
            for (int k = 0; !may.get(); k++) {
                try { Thread.sleep(20); } catch (InterruptedException e) { throw new java.io.IOException("stopped"); }
                if (me.cancelled) throw new java.io.IOException("cancelled");
            }
        });
        Jobs.add(app, j);
        assertTrue(began.await(10, TimeUnit.SECONDS));
        org.robolectric.android.controller.ServiceController<Jobs> sc = Robolectric.buildService(Jobs.class).create().startCommand(0, 1);
        sc.get().onTimeout(1, 1);
        until("it waits", () -> j.state.equals("waiting"));
        assertEquals("not a failure", "", j.error);
        JobScheduler js = (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        JobInfo rest = js.getPendingJob(7202);
        assertNotNull("it goes on later", rest);
        assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, rest.getNetworkType());
        assertTrue("and says so", Shadows.shadowOf((android.app.NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE)).getAllNotifications().stream()
                .anyMatch(n -> String.valueOf(n.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)).equals("One copy is paused")));
        may.set(true);
        Jobs.wake(app);
        until("it is done", () -> j.state.equals("done"));
    }
}
