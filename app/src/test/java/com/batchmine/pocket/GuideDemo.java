package com.batchmine.pocket;

import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.view.View;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Json;

import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** A phone with a little of everything on it, and a PC that answers: what the guides are walked through on. */
final class GuideDemo {
    final App app = App.get();
    final FakePc pc;
    final List<ActivityController<? extends Activity>> open = new ArrayList<>();
    MainActivity main;

    private static final String LINES = "1\n00:00:01,000 --> 00:00:03,000\nIch sehe den Mann auf der Brücke.\n\n2\n00:00:05,000 --> 00:00:08,000\nEr wartet auf den Schlüssel.\n\n"
            + "3\n00:00:12,000 --> 00:00:15,000\nDas Fenster ist offen, aber niemand ist da.\n\n4\n00:00:20,000 --> 00:00:23,000\nWarte auf mich!\n\n5\n00:05:00,000 --> 00:05:04,000\nWir gehen nach Hause.\n";
    private static final String POINT = "{\"id\":\"art\",\"name\":\"The article\",\"level\":\"A1\",\"explain\":\"der, die, das\"}";
    private static final String MAKE = "{\"kind\":\"make\",\"what\":\"say\",\"id\":\"art\",\"src\":\"I see the man.\",\"want\":[\"Ich sehe den Mann.\"],\"hint\":\"sehen\",\"key\":\"o1\",\"point\":" + POINT + "}";
    private static final String CHECK = "{\"kind\":\"check\",\"q\":\"Ich sehe ___ Mann.\",\"options\":[\"der\",\"den\"],\"want\":[\"den\"],\"point\":" + POINT + "}";

    private static String ex(String t, int a, int b) { return "{\"text\":\"" + t + "\",\"m\":[[" + a + "," + b + "]],\"en\":\"In English\"}"; }

    private static byte[] says(String path) throws IOException {
        long now = System.currentTimeMillis() / 1000;
        String[][] all = {
                {"/api/pocket/now?fast=1", "{\"connected\":true,\"v\":1,\"src\":\"player\",\"path\":\"/v/Dark.mkv\",\"file\":true,\"lang\":\"de\",\"live\":2,\"title\":\"Dark\",\"paused\":true,\"pos\":6,\"dur\":900,\"speed\":1,\"volume\":80,\"delay\":0,\"full_ok\":true,\"next\":true,"
                        + "\"lines\":[{\"id\":1,\"p\":{\"text\":\"Ich sehe den Mann.\",\"start\":1}},{\"id\":2,\"p\":{\"text\":\"Er wartet auf den Schlüssel.\",\"start\":5}}]}"},
                {"/api/pocket/now", "{\"connected\":false,\"v\":1}"}, {"/api/remote/state", "{\"connected\":false,\"v\":1}"},
                {"/api/pocket/videos", "{\"videos\":[" + video(1, true, 0) + "," + video(2, false, 400) + "," + video(3, false, 0) + ",{\"id\":\"f1\",\"sid\":\"sf\",\"show\":\"Der Film\",\"name\":\"Der Film.mkv\",\"size\":900000000,\"subs\":[]}" + more
                        + ",{\"id\":\"c1\",\"sid\":\"sc\",\"show\":\"Babylon\",\"name\":\"Babylon S02E01.mkv\",\"size\":900,\"subs\":[]},{\"id\":\"c2\",\"sid\":\"sc\",\"show\":\"Babylon\",\"name\":\"Babylon S02E02.mkv\",\"size\":900,\"subs\":[]}]}"},
                {"/api/pocket/shows", "{\"shows\":[" + moreShows + "{\"id\":\"dark\",\"name\":\"Dark\",\"seasons\":[" + season("90b26468df1ea972", "Season 1", "A boy is missing in a small town.", "v1", "v2", "v3") + "," + season("sc", "Babylon", "Another town.", "c1", "c2") + "]}]}"},
                {"/api/series", "{\"series\":[{\"dir\":\"/v/Dark\",\"meta\":{\"desc\":\"A boy is missing in a small town.\",\"level\":\"B2\",\"tags\":[\"mystery\"],\"aired\":\"2017\"},\"ease\":{\"pct\":91},\"cards\":12}]}"},
                {"/api/video/known", "{\"map\":{}}"},
                {"/api/pocket/podcasts", "{\"shows\":[{\"show\":\"p1\",\"title\":\"Slow German\",\"src\":\"feed\",\"episodes\":[{\"ep\":\"e1\",\"title\":\"Die Bahn\",\"pos\":100,\"t\":" + now + ",\"date\":" + now + ",\"dur\":600,\"url\":\"http://127.0.0.1/a.mp3\",\"size\":9000000,\"subs\":[]},{\"ep\":\"e2\",\"title\":\"Das Brot\",\"date\":" + (now - 90000)
                        + ",\"dur\":500,\"url\":\"http://127.0.0.1/b.mp3\",\"size\":9000000,\"subs\":[]}]}]}"},
                {"/api/pocket/coming", "{\"items\":[{\"sid\":\"90b26468df1ea972\",\"name\":\"Dark\",\"sub\":{\"t\":" + (now + 90000) + ",\"ep\":4}}]}"},
                {"/api/pocket/history", "{\"items\":[{\"type\":\"video\",\"title\":\"Dark S01E02\",\"sub\":\"Dark\",\"id\":\"v2\",\"t\":" + (now - 4000) + ",\"frac\":0.4,\"min\":20,\"cards\":2},{\"type\":\"text\",\"title\":\"Momo\",\"key\":\"00000000000b\",\"t\":" + (now - 90000) + ",\"min\":12}]}"},
                {"/api/pocket/readers", "{\"level\":\"B1\",\"levels\":[{\"n\":1,\"name\":\"A1\"},{\"n\":3,\"name\":\"B1\"}],\"periods\":[],\"themes\":[],\"routes\":[],\"picks\":[{\"id\":\"r1\",\"reason\":\"you know 93% of it\"}],\"readers\":[{\"id\":\"r1\",\"title\":\"Der Bau\",\"author\":\"Franz Kafka\",\"level\":3,\"words\":12000,\"pct\":93,\"canon\":true,\"desc\":\"An animal and its burrow.\",\"matters\":\"His last story.\"}]}"},
                {"/api/reader/list", "{\"docs\":[" + doc("00000000000b", "Momo", "Michael Ende", 88, 40) + "," + doc("00000000000c", "Die Verwandlung", "Franz Kafka", 93, 0) + moreDocs + "],\"shelves\":[],\"of\":{},\"series\":{}}"},
                {"/api/pocket/ytsuggest", "{\"items\":[{\"id\":\"dQw4w9WgXcQ\",\"url\":\"https://youtu.be/dQw4w9WgXcQ\",\"title\":\"Ein Tag in Wien\",\"ch\":\"Easy\",\"dur\":500,\"known\":91}],\"topics\":[\"Kochen\"]}"},
                {"/api/automine", "{\"todo\":2,\"keep\":1,\"items\":[{\"id\":\"i1\",\"title\":\"Dark 1x01\",\"kind\":\"video\",\"lines\":[{\"lid\":\"1\",\"text\":\"Wo ist die Brücke?\",\"tr\":\"Where is the bridge?\",\"word\":\"Brücke\"},{\"lid\":\"2\",\"text\":\"Der Schlüssel ist weg.\",\"tr\":\"The key is gone.\",\"word\":\"Schlüssel\"}]}]}"},
                {"/api/pocket/towatch", "{\"items\":[{\"id\":\"t1\",\"title\":\"Das Boot\",\"link\":\"\"}],\"next\":[]}"},
                {"/api/mal/queue", "{\"items\":[{\"title\":\"Monster\",\"status\":\"watching\",\"done\":3,\"total\":74}]}"},
                {"/api/wr/clips", "{\"clips\":[{\"id\":\"q1\",\"text\":\"Warte auf mich!\",\"title\":\"Dark\"}]}"},
                {"/api/wr/quotes", "{\"quotes\":[{\"key\":\"00000000000b\",\"text\":\"Zeit ist Leben.\",\"book\":\"Momo\"}]}"},
                {"/api/wr/feeds", "{\"feeds\":[]}"}, {"/api/wr/articles", "{\"items\":[]}"},
                {"/api/pocket/words_stats", "{\"week\":{\"cards\":4,\"minutes\":90,\"days\":[]},\"missing\":[{\"w\":\"Brücke\",\"n\":9}]}"},
                {"/api/nextup/words", "{\"key\":\"doc:00000000000c\",\"name\":\"Die Verwandlung\",\"known\":93,\"after\":96,\"new\":40,\"words\":[{\"word\":\"Käfer\",\"n\":9,\"parts\":3,\"ex\":\"Ein Käfer lag im Bett.\"}]}"},
                {"/api/nextup", "{\"rows\":[{\"key\":\"doc:00000000000c\",\"kind\":\"book\",\"name\":\"Die Verwandlung\",\"doc\":\"00000000000c\",\"known\":93.5,\"useful\":4,\"back\":3,\"score\":100,\"words\":[[\"Käfer\",9,3]]}],"
                        + "\"again\":[{\"key\":\"/v/Dark\",\"kind\":\"series\",\"name\":\"Dark\",\"path\":\"/v/Dark/x.mkv\",\"first\":\"Episode 1\",\"n\":1,\"known\":95,\"back\":6,\"seen\":true,\"words\":[[\"Höhle\",2,60]]}],"
                        + "\"fading\":30,\"goals\":[{\"key\":\"doc:00000000000b\",\"kind\":\"book\",\"name\":\"Momo\",\"known\":80}],\"goal\":\"\",\"hidden\":0,\"titles\":3}"},
                {"/api/next", "{\"rows\":[{\"kind\":\"video\",\"name\":\"Dark 1x03\",\"src\":\"/v/Dark/Dark S01E03.mkv\",\"coverage\":93,\"i1\":40,\"score\":0.9,\"learn\":[[\"Brücke\",3]]}]}"},
                {"/api/missing", "{\"rows\":[{\"w\":\"Brücke\",\"n\":9,\"why\":\"9 times in your videos\"},{\"w\":\"Schlüssel\",\"n\":7}]}"},
                {"/api/pocket/search", "{\"results\":[]}"},
                {"/api/aimean/word", "{\"mode\":\"here\",\"here\":\"bridge\",\"note\":\"\",\"pick\":1}"},
                {"/api/ext/popinfo", "{\"notes\":[{\"nid\":1,\"word\":\"Brücke\",\"sentence\":\"Die Brücke ist lang.\",\"cards\":[]}],\"better\":{},\"same\":0,\"lines\":12,\"videos\":3,\"rank\":900}"},
                {"/api/grammar/guide", "{\"guide\":{\"intro\":\"The short text.\"},\"deep\":{\"why\":[\"The article does two jobs.\"],\"tips\":[\"Watch one word: den.\"],\"compare\":[],\"groups\":[{\"title\":\"who does it\",\"ex\":[" + ex("Der Zug kommt.", 0, 3) + "]}]}}"},
                {"/api/grammar/trouble/train", "{\"items\":[" + CHECK + "]}"},
                {"/api/grammar/trouble", "{\"supported\":true,\"anki\":true,\"n\":40,\"kinds\":[{\"name\":\"Fill the gap\",\"p\":0.2,\"n\":30,\"miss\":6}],\"points\":[{\"id\":\"art\",\"name\":\"The article\",\"p\":0.6,\"n\":10,\"miss\":6,\"hard\":true}],\"verbs\":[]}"},
                {"/api/grammar/placement", "{\"ask\":{\"id\":\"art\",\"q\":\"Ich sehe ___ Mann.\",\"options\":[\"der\",\"den\"],\"want\":[\"den\"],\"band\":2},\"asked\":0,\"of\":15}"},
                {"/api/grammar/make", "{\"ai\":true,\"items\":[" + MAKE + "]}"},
                {"/api/grammar/train", "{\"items\":[" + CHECK + "]}"},
                {"/api/grammar/point", "{\"table\":[[\"der\",\"die\"],[\"den\",\"die\"]],\"marks\":[]}"},
                {"/api/pocket/grammar/find", "{\"results\":[{\"name\":\"Momo\",\"where\":\"chapter 2\",\"text\":\"Der Alte schwieg.\",\"m\":[[0,3]]}],\"done\":true}"},
                {"/api/pocket/grampack", "{\"lang\":\"de\",\"t\":" + now + ",\"due\":{\"art\":" + (now - 100) + "},\"done\":9,\"streak\":3,\"points\":{\"art\":[" + CHECK + "]},\"days\":[{\"date\":\"" + new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(new java.util.Date()) + "\",\"verbs\":[]}],\"say\":[" + MAKE + "],\"rewrite\":[" + MAKE + "],"
                        + "\"pairs\":[{\"a\":\"als\",\"b\":\"wenn\",\"na\":\"als\",\"nb\":\"wenn\",\"how\":\"Once in the past: als.\",\"items\":[" + CHECK + "]}],"
                        + "\"verbs\":[{\"v\":\"warten\",\"pat\":\"auf + Akk.\",\"en\":\"to wait for\",\"ex\":\"Ich warte auf den Bus.\",\"a\":10,\"b\":17,\"id\":\"warten|auf + Akk.\",\"n\":0,\"due\":null,\"mine\":true}]}"},
                {"/api/refbooks/toc", "{\"toc\":[{\"n\":\"1\",\"t\":\"Das Verb\",\"p\":25,\"d\":0,\"printed\":\"23\"}]}"},
                {"/api/refbooks/page?", "{\"p\":1,\"pages\":656,\"printed\":\"1\",\"sec\":{},\"points\":[],\"rects\":[]}"},
                {"/api/refbooks/point", "{\"refs\":[]}"},
                {"/api/refbooks", "{\"books\":[{\"key\":\"hb\",\"title\":\"Deutsche Grammatik\",\"short\":\"Helbig/Buscha\",\"pages\":656}]}"},
                {"/api/leech/mnemonic", "{\"text\":\"A bridge is a Rücken over water.\",\"who\":\"Claude\"}"},
                {"/api/lemma", "{\"base\":\"Brücke\"}"},
                {"/api/scenes/of", "{}"}, {"/api/pocket/latinpack", LatinDemo.pack()}, {"/api/pocket/latin", "{\"ok\":true,\"done\":[],\"bad\":{}}"},
        };
        if (path.startsWith("/api/pocket/versions/chapter?"))
            return FakePc.text("{\"paras\":{\"0\":0,\"1\":0,\"2\":1},\"passages\":[{\"a\":0,\"label\":\"Mark 1:1\",\"v\":{\"x\":[[\"1:1\",\"Der Mann steht dort.\"]]}},{\"a\":1,\"label\":\"Mark 1:2\",\"v\":{\"x\":[[\"1:2\",\"Er schläft.\"]]}}],\"errors\":{}}");
        if (path.startsWith("/api/pocket/versions?")) {
            Book b = Book.read(new File(App.get().dir("books"), "pc" + path.replaceAll("^.*key=", "") + ".json"));
            List<Object> n = new ArrayList<>();
            for (Book.Chapter ch : b.chapters) n.add(ch.paras.size());
            return FakePc.text("{\"work\":\"The Bible\",\"cur\":\"y\",\"versions\":[{\"id\":\"x\",\"name\":\"Luther\",\"who\":\"Martin Luther\",\"lang\":\"de\",\"note\":\"older\",\"have\":true,\"can\":true},{\"id\":\"e\",\"name\":\"Douay-Rheims\",\"lang\":\"en\",\"can\":true}],\"paras\":" + Json.write(n) + "}");
        }
        for (String[] a : all) if (path.startsWith(a[0])) return FakePc.text(a[1]);
        return null;
    }

    private static String video(int n, boolean done, int pos) {
        return "{\"id\":\"v" + n + "\",\"sid\":\"90b26468df1ea972\",\"show\":\"Dark\",\"series\":\"Dark\",\"name\":\"Dark S01E0" + n + ".mkv\",\"title\":\"\",\"size\":500000000,\"done\":" + done + ",\"pos\":" + pos + ",\"last\":" + (System.currentTimeMillis() / 1000 - 100 * n) + ",\"subs\":" + (n == 3 ? "[]" : "[{\"id\":\"b" + n + "\",\"name\":\"Dark S01E0" + n + ".de.srt\"}]") + "}";
    }

    private static String season(String sid, String label, String desc, String... ids) {
        StringBuilder e = new StringBuilder();
        for (int i = 0; i < ids.length; i++) e.append(i > 0 ? "," : "").append("{\"id\":\"").append(ids[i]).append("\",\"num\":").append(i + 1).append(",\"title\":\"").append(new String[]{"Geheimnisse", "Lügen", "Gestern und heute"}[i]).append("\"}");
        return "{\"sid\":\"" + sid + "\",\"key\":\"series:/v/Dark/" + label + "\",\"label\":\"" + label + "\",\"meta\":{\"desc\":\"" + desc + "\",\"level\":\"B2\",\"tags\":[\"mystery\"],\"aired\":\"2017\"},\"pics\":[],\"v\":\"\",\"eps\":[" + e + "]}";
    }

    static String doc(String key, String title, String author, int pct, int screen) {
        return "{\"key\":\"" + key + "\",\"title\":\"" + title + "\",\"lang\":\"de\",\"kind\":\"book\",\"built\":1760000000,\"screen\":" + screen + ",\"total\":100,\"last\":" + (screen > 0 ? 1766000000000L : 0)
                + ",\"rate\":{\"pct\":" + pct + ",\"words\":30000},\"meta\":{\"creator\":\"" + author + "\",\"level\":\"B1\",\"tags\":[\"sea\"]}}";
    }

    /** More of the PC's videos and series, each with a comma (before the first, behind the last), for a test that needs a fuller Watch page. */
    static String more = "", moreShows = "", moreDocs = "";

    private final java.net.ProxySelector net = java.net.ProxySelector.getDefault();

    /** Nothing but the PC of this test answers: a real podcast page that came back from the web while the next guide was walked lay on top of it (28 Dec 2026). */
    private static final class NoWeb extends java.net.ProxySelector {
        @Override public List<java.net.Proxy> select(java.net.URI u) {
            boolean here = "127.0.0.1".equals(u.getHost()) || "localhost".equals(u.getHost());
            return java.util.Collections.singletonList(here ? java.net.Proxy.NO_PROXY : new java.net.Proxy(java.net.Proxy.Type.HTTP, new java.net.InetSocketAddress("127.0.0.1", 9)));
        }
        @Override public void connectFailed(java.net.URI u, java.net.SocketAddress a, java.io.IOException e) { }
    }

    GuideDemo() throws Exception {
        java.net.ProxySelector.setDefault(new NoWeb());
        clear();
        pc = new FakePc((path, body) -> says(path));
        app.prefs().edit().clear().putString("lang", "de").putBoolean("auto_update", false).putBoolean("auto_sync", false).putString("pc_link", pc.link()).putBoolean("guide_auto", false)
                .putString("grammar_de", "{\"points\":[{\"id\":\"art\",\"name\":\"The article\",\"level\":\"A1\",\"explain\":\"der, die, das\",\"st\":\"learning\"},{\"id\":\"weil\",\"name\":\"weil\",\"level\":\"A2\",\"explain\":\"verb last\"}]}")
                .putString("grammar_la", "{\"points\":[{\"id\":\"nom\",\"name\":\"Nominative\",\"level\":\"cap. I\",\"explain\":\"who does it\"}]}").commit();
        FakeFilm.use();
        for (String f : new String[]{"Dark S01E01.mkv", "Dark S01E02.mkv", "Urlaub.mp4"}) {
            Files.write(new File(app.videoDir(), f).toPath(), new byte[]{1});
            Files.write(new File(app.videoDir(), f.replaceFirst("\\.\\w+$", ".de.srt")).toPath(), LINES.getBytes(StandardCharsets.UTF_8));
            Files.write(new File(app.videoDir(), f.replaceFirst("\\.\\w+$", ".en.srt")).toPath(), LINES.replaceAll("(?m)^[A-Z].*$", "The English of it.").getBytes(StandardCharsets.UTF_8));
        }
        book("pc00000000000b", "Momo", "de", 12);
        book("ph1", "Der Spaziergang", "de", 3);
        long now = System.currentTimeMillis();
        app.prefs().edit().putLong("vpost_Dark S01E02.mkv", now).putFloat("vpos_Dark S01E02.mkv", 200).putFloat("vdur_Dark S01E02.mkv", 600).putLong("rt_pc00000000000b", now - 1000).putLong("rt_ph1", now - 90000000L).commit();
        Marks.put("Dark S01E01.mkv", 1, true, "Ich sehe den Mann auf der Brücke.");
        Marks.put("Dark S01E01.mkv", 5, false, "Er wartet auf den Schlüssel.");
        app.store("de").markKnown(new HashSet<>(Arrays.asList("ich", "sehe", "den", "mann", "auf", "der", "er", "das", "ist", "aber", "niemand", "da", "mich", "wir", "gehen", "nach", "hause", "offen")));
        for (int i = 1; i <= 40; i++) {                                              // enough to be asked how long you have
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("word", "Wort" + (char) ('a' + i % 26) + (char) ('a' + i / 26)); s.put("surface", "Wort"); s.put("sentence", "Das ist ein Satz mit einem Wort."); s.put("source", "Momo"); s.put("t", now - 86400000L * i);
            app.store("de").saveWord(s);
        }
        for (String w : new String[]{"Fenster", "Brücke"}) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("word", w); s.put("surface", w); s.put("sentence", w.equals("Brücke") ? "Ich sehe den Mann auf der Brücke." : "Das Fenster ist offen, aber niemand ist da."); s.put("source", "Dark S01E01"); s.put("t", now);
            app.store("de").saveWord(s);
        }
        Cards.Request c = new Cards.Request();
        c.lang = "de"; c.word = "Schlüssel"; c.sentence = "Er wartet auf den Schlüssel."; c.kind = "text";
        Tray.add(c); Tray.add(c);
        app.prefs().edit().putInt("refat_hb", 5).putFloat("rf_pc00000000000b", 0.4f).putFloat("rf_ph1", 0.1f).putInt("pc_goal_cards_de", 10).putInt("pc_goal_min_de", 30).putString("pc_trouble_de", "Brücke\t9\nSchlüssel\t7")
                .putString("hl_ph1", "[{\"c\":0,\"text\":\"Das Fenster ist offen.\",\"title\":\"Der Spaziergang\",\"note\":\"\"}]").putString("refpr_hb", "3").putString("bm_pc00000000000b", "[{\"id\":\"b1\",\"c\":0,\"p\":2,\"label\":\"Ich sehe den Mann\",\"t\":1}]").commit();
        Lists.create("Abend", new ArrayList<>(Arrays.asList("Urlaub.mp4")));
        Later.add(sound("Kurzes Stueck"), false);
        FromReadEraTest.backup(new File(app.dir("readera"), "backup.bak"), 0);
        anki();
        PcBar.reach = PcBar.HERE;
    }

    private Later.Item sound(String name) throws Exception {
        File f = new File(app.videoDir(), name + ".mp3");
        Files.write(f.toPath(), new byte[]{1});
        return Later.video(f, name, "", "", "de");
    }

    private void anki() {
        AnkiTest.FakeAnki.refuse = false;
        AnkiTest.FakeAnki.cards.clear(); AnkiTest.FakeAnki.fields.clear(); AnkiTest.FakeAnki.find.clear(); AnkiTest.FakeAnki.asked.clear(); AnkiTest.FakeAnki.told.clear();
        AnkiTest.FakeAnki.names = AnkiTest.FakeAnki.NAMES;
        for (int i = 11; i <= 13; i++) AnkiTest.FakeAnki.cards.add(new long[]{i, 0});
        android.content.pm.ProviderInfo pi = new android.content.pm.ProviderInfo();
        pi.authority = AnkiDroid.AUTH;
        Robolectric.buildContentProvider(AnkiTest.FakeAnki.class).create(pi);
        PackageInfo p = new PackageInfo();
        p.packageName = AnkiDroid.PKG;
        Shadows.shadowOf(RuntimeEnvironment.getApplication().getPackageManager()).installPackage(p);
        Shadows.shadowOf(app).grantPermissions(AnkiDroid.PERM);
    }

    void book(String id, String title, String lang, int chapters) throws Exception {
        StringBuilder s = new StringBuilder();
        for (int i = 1; i <= chapters; i++) s.append("Kapitel ").append(i).append("\n\n").append("Ich sehe den Mann auf der Brücke. Das Fenster ist offen. Der Wald schläft tief.\n\n".repeat(6));
        Book b = Book.fromText(s.toString(), title);
        b.id = id; b.lang = lang;
        b.write(new File(app.dir("books"), id + ".json"));
    }

    /** Starts the app on Home. */
    MainActivity start() throws Exception {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class, new Intent());
        open.add(c);
        main = c.setup().visible().get();
        settle(600);
        return main;
    }

    /** Lets MS go by, and opens the screens that were asked for meanwhile (Robolectric only notes them). */
    void settle(int ms) throws Exception {
        for (int i = 0; i < ms; i += 100) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
            Thread.sleep(4);
            Intent n;
            while (main != null && (n = Shadows.shadowOf(app).getNextStartedActivity()) != null) {
                if (n.getComponent() == null || !n.getComponent().getClassName().startsWith("com.batchmine.pocket.") || n.getComponent().getClassName().endsWith("MainActivity")) continue;
                @SuppressWarnings("unchecked") Class<? extends Activity> k = (Class<? extends Activity>) Class.forName(n.getComponent().getClassName());
                ActivityController<? extends Activity> c = Robolectric.buildActivity(k, n);
                open.add(c);
                c.setup().visible();
            }
        }
    }

    /** Closes what lies over the first page. */
    void home() throws Exception {
        Guide g = Guide.openForTest();
        if (g != null) g.close(false);
        List<Dialog> ds = new ArrayList<>(ShadowDialog.getShownDialogs());
        java.util.Collections.reverse(ds);
        for (Dialog d : ds) if (d.isShowing()) d.dismiss();
        while (open.size() > 1) open.remove(open.size() - 1).pause().stop().destroy();
        open.get(0).pause().resume();
        settle(200);
    }

    void close() throws Exception {
        java.net.ProxySelector.setDefault(net);
        if (main != null) { home(); open.get(0).pause().stop().destroy(); }
        main = null;
        FakeFilm.back();
        pc.close();
        clear();
        app.prefs().edit().clear().commit();
        Ui.load(app);
    }

    private static void forget(Class<?> c, String name) throws Exception { Field f = c.getDeclaredField(name); f.setAccessible(true); ((Map<?, ?>) f.get(null)).clear(); }

    private void clear() throws Exception {
        forget(Grammar.class, "CACHE"); forget(GramPack.class, "ASKED");
        PcMore.ytForgetForTest();
        NextWords.forgetForTest();                                           // an answer another test did not wait for
        Today.forgetForTest();
        ReadLib.reset(); WatchLib.reset(); PcBooks.forgetForTest(); PcPods.forgetForTest(); PcVideos.forgetForTest();
        for (String d : new String[]{"books", "pclists", "ankimedia", "scenes", "readera"}) { File[] fs = app.dir(d).listFiles(); if (fs != null) for (File f : fs) assertTrue(f.delete()); }
        File[] fs = app.videoDir().listFiles();
        if (fs != null) for (File f : fs) assertTrue(f.delete());
        app.store("de").markUnknown(new HashSet<>(app.store("de").knownWords()));
        for (Map<String, Object> x : app.store("de").saved()) app.store("de").unsave(String.valueOf(x.get("word")));
    }
}
