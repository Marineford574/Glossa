package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.Highlights;
import com.batchmine.pocket.core.Json;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** The phone's own books go to the PC, and highlights reach it also when it was off (28 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class OwnBooksTest {
    private static final String KEY = "abcdefabcde1";
    private final App app = App.get();
    private FakePc pc;
    private volatile String notes = "{\"bookmarks\":[],\"quotes\":[],\"book\":true}", found = "";
    private volatile int polls;

    @Before public void setUp() throws Exception {
        Jobs.forgetForTest();
        for (File f : app.dir("books").listFiles()) assertTrue(f.delete());
        OwnBooks.pause = 10;
        app.prefs().edit().clear().putString("lang", "it").commit();
        android.net.ConnectivityManager cm = (android.net.ConnectivityManager) app.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);
        Shadows.shadowOf(cm).setActiveNetworkInfo(org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED,
                android.net.ConnectivityManager.TYPE_WIFI, 0, true, android.net.NetworkInfo.State.CONNECTED));
    }

    @After public void tearDown() throws Exception {
        if (pc != null) pc.close();
        OwnBooks.pause = 2000;
        Jobs.forgetForTest();
        for (File f : app.dir("books").listFiles()) assertTrue(f.delete());
    }

    private PcLink on() throws Exception {
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/reader/notes?")) return FakePc.text(notes);
            if (path.equals("/api/reader/notes")) {
                Map<String, Object> n = new LinkedHashMap<>(Json.obj(Json.obj(Json.parse(body)).get("notes")));
                n.put("book", true);
                notes = Json.write(n);
                return FakePc.text("{\"ok\":true}");
            }
            if (path.equals("/api/pocket/ownbook/find")) return FakePc.text("{\"key\":\"" + found + "\"}");
            if (path.equals("/api/pocket/ownbook")) return FakePc.text("{\"key\":\"" + KEY + "\",\"ready\":false}");
            if (path.startsWith("/api/pocket/ownbook?")) return FakePc.text("{\"ready\":" + (++polls > 1) + "}");
            return null;
        });
        app.prefs().edit().putString("pc_link", pc.link()).commit();
        return PcLink.parse(pc.link());
    }

    private Book book(String id) throws Exception {
        Book b = new Book();
        b.id = id; b.title = "Una storia"; b.lang = "it";
        Book.Chapter one = new Book.Chapter("Uno"), two = new Book.Chapter("Due");
        one.paras.add("Il gatto dorme.");
        two.paras.addAll(Arrays.asList("Il cane corre nel prato verde e poi torna a casa sua.", "La sera arriva piano piano e tutti vanno a dormire."));
        b.chapters.addAll(Arrays.asList(one, two));
        b.write(new File(app.dir("books"), id + ".json"));
        return b;
    }

    private static void until(String what, BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 400 && !ok.getAsBoolean(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue(what, ok.getAsBoolean());
    }

    private static void aside(Runnable r) throws Exception { Thread t = new Thread(r); t.start(); t.join(20000); ShadowLooper.idleMainLooper(); }

    private List<Object> quotes() { return Json.arr(Json.obj(Json.parse(notes)).get("quotes")); }

    private int asked(String start) { int n = 0; for (String s : pc.asked.toArray(new String[0])) if (s.startsWith(start)) n++; return n; }

    private static List<Object> list(String json) { return Json.arr(Json.parse(json)); }

    private static final Set<String> NONE = Collections.emptySet();

    @Test public void sentTiedAndNotTwice() throws Exception {
        book("ph1");
        app.prefs().edit().putString("hl_ph1", "[{\"c\":1,\"p\":1,\"text\":\"La sera arriva piano piano e tutti vanno a dormire.\",\"t\":5}]").commit();
        PcLink link = on();
        aside(() -> assertTrue(OwnBooks.look(app, link, Arrays.asList("it"))));
        until("it is tied", () -> OwnBooks.key("ph1").equals(KEY) && Jobs.active() == 0);
        assertEquals("ph1", OwnBooks.here(KEY));
        assertEquals(1, asked("/api/pocket/ownbook {"));
        assertTrue("waited until the PC had it ready", polls > 1);
        assertEquals("its highlight went along", 1, quotes().size());
        assertEquals("the third paragraph of the book", 2, (int) Json.num(Json.obj(quotes().get(0)).get("pi"), -1));
        aside(() -> assertFalse("nothing left to send", OwnBooks.look(app, link, Arrays.asList("it"))));
    }

    @Test public void oneThePcHasIsNotSent() throws Exception {
        book("ph1");
        found = KEY;
        PcLink link = on();
        aside(() -> OwnBooks.look(app, link, Arrays.asList("it")));
        until("it is tied", () -> OwnBooks.key("ph1").equals(KEY) && Jobs.active() == 0);
        assertEquals(0, asked("/api/pocket/ownbook {"));
    }

    @Test public void offIsOffAndAnOldPcIsLeftAlone() throws Exception {
        book("ph1");
        pc = new FakePc((path, body) -> null);
        app.prefs().edit().putString("pc_link", pc.link()).putBoolean("own_up", false).commit();
        PcLink link = PcLink.parse(pc.link());
        aside(() -> assertFalse(OwnBooks.look(app, link, Arrays.asList("it"))));
        app.prefs().edit().putBoolean("own_up", true).commit();
        aside(() -> assertTrue(OwnBooks.look(app, link, Arrays.asList("it"))));
        until("it was tried", () -> asked("/api/pocket/ownbook/find") == 1 && Jobs.active() == 0);
        assertEquals("", OwnBooks.key("ph1"));
        assertEquals("nothing failed", 0, asked("/api/pocket/ownbook {"));
    }

    @Test public void madeWhileThePcWasOff() throws Exception {
        book("pc" + KEY);
        app.prefs().edit().putString("hl_pc" + KEY, "[{\"c\":0,\"p\":0,\"text\":\"Il gatto dorme.\",\"t\":7,\"note\":\"mio\"}]").commit();
        PcLink link = on();
        aside(() -> PcNotes.flush(link));
        assertEquals("mio", Json.obj(quotes().get(0)).get("note"));
        String q = String.valueOf(Json.obj(quotes().get(0)).get("id"));
        PcNotes.drop("hl", "pc" + KEY, q);                                  // taken off here with the PC off, and sent later
        app.prefs().edit().putString("hl_pc" + KEY, "[]").commit();
        PcNotes.wait("pc" + KEY);
        aside(() -> PcNotes.flush(link));
        assertEquals(0, quotes().size());
        int n = pc.asked.size();
        aside(() -> PcNotes.flush(link));
        assertEquals("nothing waits any more", n, pc.asked.size());
    }

    @Test public void aBookGoneFromThePcKeepsItsHighlightsHere() throws Exception {
        Book b = book("pc" + KEY);
        notes = "{\"quotes\":[],\"book\":false}";
        String hl = "[{\"c\":0,\"p\":0,\"text\":\"Il gatto dorme.\",\"q\":\"a\"}]";
        app.prefs().edit().putString("hl_pc" + KEY, hl).commit();
        PcLink link = on();
        aside(() -> { try { PcNotes.sync(link, b); } catch (java.io.IOException e) { throw new RuntimeException(e); } });
        assertEquals(hl, app.prefs().getString("hl_pc" + KEY, ""));
        notes = "{\"quotes\":[]}";                                           // an older Glossa: it goes back there instead of going from here
        aside(() -> { try { PcNotes.sync(link, b); } catch (java.io.IOException e) { throw new RuntimeException(e); } });
        assertEquals(1, quotes().size());
        assertEquals(1, list(app.prefs().getString("hl_pc" + KEY, "")).size());
    }

    @Test public void bothSidesPutTogether() throws Exception {
        Book b = book("ph9");
        // new on the PC: it comes here, to the right paragraph; one over two paragraphs stays there
        Highlights.Merged m = Highlights.merge(b, list("[]"), list("[{\"id\":\"a\",\"text\":\"Il cane  corre\",\"pi\":1,\"note\":\"x\"},{\"id\":\"b\",\"text\":\"non esiste\",\"pi\":0}]"), NONE);
        assertEquals(1, m.here.size());
        assertEquals("Il cane corre", Json.obj(m.here.get(0)).get("text"));
        assertEquals(1, (int) Json.num(Json.obj(m.here.get(0)).get("c"), -1));
        assertEquals(2, m.pc.size());
        assertFalse(m.pcChanged);
        // the note changed there; then here
        List<Object> here = m.here;
        m = Highlights.merge(b, here, list("[{\"id\":\"a\",\"text\":\"Il cane  corre\",\"pi\":1,\"note\":\"y\"}]"), NONE);
        assertEquals("y", Json.obj(m.here.get(0)).get("note"));
        Json.obj(m.here.get(0)).put("note", "z");
        m = Highlights.merge(b, m.here, list("[{\"id\":\"a\",\"text\":\"Il cane  corre\",\"pi\":1,\"note\":\"y\"}]"), NONE);
        assertEquals("z", Json.obj(m.pc.get(0)).get("note"));
        assertTrue(m.pcChanged);
        // taken off there; taken off here
        assertEquals(0, Highlights.merge(b, m.here, list("[]"), NONE).here.size());
        Highlights.Merged off = Highlights.merge(b, list("[]"), m.pc, new HashSet<>(Arrays.asList("a")));
        assertEquals(0, off.here.size() + off.pc.size());
        assertTrue(off.pcChanged);
        assertNull(OwnBooks.here("000000000000"));
    }
}
