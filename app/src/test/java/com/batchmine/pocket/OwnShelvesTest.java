package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Shelves;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Shelves of your own: the phone's books here, the PC's on the PC, also when it is off at that moment. */
@RunWith(RobolectricTestRunner.class)
public class OwnShelvesTest {
    private App app;
    private FakePc pc;
    private String shelves, of;
    private boolean refuses;

    @Before public void setUp() {
        app = App.get();
        for (File f : app.dir("pclists").listFiles()) assertTrue(f.delete());
        shelves = "{\"id\":\"s1\",\"name\":\"Crime\",\"lang\":\"de\"}";
        of = "";
        refuses = false;
        app.prefs().edit().clear().putString("lang", "de").putBoolean("auto_update", false).commit();
    }

    @After public void tearDown() throws Exception { if (pc != null) pc.close(); app.prefs().edit().clear().commit(); PcBooks.shelves("de", Json.obj(Json.parse("{\"shelves\":[],\"of\":{}}"))); }

    private void on() throws Exception {
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/reader/") && !body.isEmpty() && refuses) return null;
            String id = "";
            if (path.startsWith("/api/reader/shelves")) {
                String name = Json.str(Json.obj(Json.parse(body)).get("name"), "");
                if (body.contains("\"new\"") && !name.equalsIgnoreCase("Crime")) { shelves += ",{\"id\":\"s2\",\"name\":\"" + name + "\",\"lang\":\"de\"}"; id = "s2"; }
                else if (body.contains("\"new\"")) id = "s1";
                else if (body.contains("\"rename\"")) shelves = shelves.replace("Crime", name);
            } else if (path.startsWith("/api/reader/onshelf")) of = "\"0123456789ab\":[\"" + Json.str(Json.obj(Json.parse(body)).get("add"), "") + "\"]";
            else if (!path.startsWith("/api/reader/list")) return null;
            return FakePc.text("{\"id\":\"" + id + "\",\"docs\":[],\"shelves\":[" + shelves + "],\"of\":{" + of + "}}");
        });
        app.prefs().edit().putString("pc_link", pc.link()).commit();
    }

    private static void until(BooleanSupplier ok) throws Exception {
        for (int i = 0; i < 300 && !ok.getAsBoolean(); i++) { Thread.sleep(20); ShadowLooper.idleMainLooper(); }
        assertTrue(ok.getAsBoolean());
    }

    private static int waiting() { return Json.arr(Json.obj(Json.parse(App.get().prefs().getString("shelves_de", "{}"))).get("ops")).size(); }

    private List<String> posts() { List<String> l = new ArrayList<>(); for (String s : pc.asked) if (s.contains(" {")) l.add(s); return l; }

    @Test public void withoutAPcTheyStayHere() {
        OwnShelves.change("de", Shelves.change("on", "Krimis", null, "ph1"));
        assertEquals("{ph1=[Krimis]}", OwnShelves.view("de").of.toString());
        assertEquals("[]", OwnShelves.view("it").names.toString());
        assertEquals(0, waiting());
    }

    @Test public void aBookOfThePcChangesThere() throws Exception {
        on();
        pc.close();                                                           // the PC is off
        OwnShelves.change("de", Shelves.change("on", "Summer", null, "pc0123456789ab"));
        OwnShelves.change("de", Shelves.change("on", "Summer", null, "ph1"));
        assertEquals("seen at once", "[pc0123456789ab, ph1]", OwnShelves.view("de").on("Summer").toString());
        OwnShelves.flush("de");
        assertEquals("it waits", 1, waiting());
        on();                                                                 // and on again
        OwnShelves.flush("de");
        assertEquals(0, waiting());
        assertEquals(posts().toString(), 2, posts().size());
        assertTrue(posts().get(1), posts().get(1).contains("0123456789ab") && posts().get(1).contains("s2") && !posts().get(1).contains("ph1"));
        assertEquals("[Crime, Summer]", OwnShelves.view("de").names.toString());
        assertEquals("[pc0123456789ab, ph1]", OwnShelves.view("de").on("Summer").toString());
        OwnShelves.change("de", Shelves.change("rename", "crime", "Krimis", null));
        until(() -> waiting() == 0);
        assertEquals("[Krimis, Summer]", OwnShelves.view("de").names.toString());
    }

    @Test public void whatThePcRefusesIsGivenUp() throws Exception {
        on();
        refuses = true;
        OwnShelves.change("de", Shelves.change("on", "Summer", null, "pc0123456789ab"));
        for (int i = 0; i < 3; i++) OwnShelves.flush("de");
        until(() -> waiting() == 0);
        assertEquals("{}", OwnShelves.view("de").of.toString());
    }
}
