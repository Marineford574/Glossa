package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;

import com.batchmine.pocket.core.Book;

import org.json.JSONArray;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/** A line of your own under a highlight (25 Dec 2026). */
@RunWith(RobolectricTestRunner.class)
public class NoteTest {
    private final java.util.function.Supplier<Dictate.Ears> ears = Dictate.ears;
    private final App app = App.get();
    private ActivityController<Reader> c;
    private FakePc pc;

    @Before public void setUp() throws Exception {
        app.prefs().edit().clear().putString("lang", "it").putString("rd_english", "off").commit();
        Book b = new Book();
        b.id = "pcnotetest"; b.title = "Prova"; b.lang = "it";
        Book.Chapter ch = new Book.Chapter("Uno");
        ch.paras.add("Il gatto dorme. Il cane no.");
        b.chapters.add(ch);
        b.write(new File(app.dir("books"), "pcnotetest.json"));
    }

    @After public void tearDown() throws Exception {
        Dictate.ears = ears;
        if (c != null) c.pause().stop().destroy();
        if (pc != null) pc.close();
        assertTrue(new File(app.dir("books"), "pcnotetest.json").delete());
    }

    private static EditText input(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { EditText e = input(((ViewGroup) v).getChildAt(i)); if (e != null) return e; }
        return null;
    }

    private static View top() { return ShadowDialog.getLatestDialog().getWindow().getDecorView(); }

    private Reader open() {
        c = Robolectric.buildActivity(Reader.class, new Intent().putExtra("id", "pcnotetest")).setup().visible();
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS);
        return c.get();
    }

    private static Object call(Reader r, String name, Object... xs) throws Exception {
        for (Method m : Reader.class.getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterCount() == xs.length) { m.setAccessible(true); return m.invoke(r, xs); }
        throw new NoSuchMethodException(name);
    }

    @Test public void typedKeptShownAndSentToThePc() throws Exception {
        List<String> posts = Collections.synchronizedList(new ArrayList<>());
        String[] notes = {"{\"quotes\":[{\"id\":\"a\",\"text\":\"Il gatto dorme.\",\"note\":\"from the phone\"}],\"marks\":[1]}"};      // what the PC has
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/reader/notes?")) return FakePc.text(notes[0]);
            if (path.equals("/api/reader/notes")) { notes[0] = new org.json.JSONObject(body).getJSONObject("notes").toString(); posts.add(notes[0]); return FakePc.text("{\"ok\":true}"); }
            return null;
        });
        app.prefs().edit().putString("pc_link", pc.link()).putString("hl_pcnotetest", "[{\"c\":0,\"p\":0,\"text\":\"Il gatto dorme.\",\"title\":\"Prova\"}]").commit();
        Reader r = open();
        assertNull(call(r, "noteTail", 0));
        call(r, "noteAsk", 0, "Il gatto dorme.");
        input(top()).setText("like my\ncat");
        SwipeTest.find(top(), "Keep").performClick();
        assertEquals("like my\ncat", new JSONArray(app.prefs().getString("hl_pcnotetest", "")).getJSONObject(0).getString("note"));
        assertTrue(String.valueOf(call(r, "noteTail", 0)).contains("✎ like my\ncat"));
        SwipeTest.until(() -> !posts.isEmpty());
        assertTrue(posts.get(0), posts.get(0).contains("\"note\":\"like my\\ncat\"") && posts.get(0).contains("\"marks\":[1]") && posts.get(0).split("Il gatto dorme").length == 2);

        call(r, "noteAsk", 0, "Il gatto dorme.");                   // and off again: the highlight stays
        SwipeTest.find(top(), "Take the note off").performClick();
        assertNull(call(r, "noteTail", 0));
        assertEquals("[Il gatto dorme.]", String.valueOf(call(r, "highlightsIn", 0, 0)));
        SwipeTest.until(() -> posts.size() == 2);
        assertTrue(posts.get(1), !posts.get(1).contains("like my") && posts.get(1).contains("Il gatto dorme."));
    }

    @Test public void spoken() throws Exception {
        String[] in = {""};
        Dictate.ears = () -> new Dictate.Ears() {
            @Override public void listen(Activity a, String lang, BiFunction<String, Boolean, Void> text, Consumer<String> say) { in[0] = lang; text.apply("a good", false); text.apply("a good line", true); }
            @Override public void stop() { }
        };
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        Activity a = Robolectric.buildActivity(Activity.class).setup().get();
        String[] kept = {null};
        Note.ask(a, "it", "Il gatto dorme.", "First.", s -> kept[0] = s);
        Dialog d = ShadowDialog.getLatestDialog();
        assertNotNull(SwipeTest.find(top(), "Italian"));
        SwipeTest.find(top(), "Say it").performClick();
        assertEquals("en", in[0]);
        assertEquals("First. a good line", input(top()).getText().toString());
        SwipeTest.find(top(), "Keep").performClick();
        assertEquals("First. a good line", kept[0]);
        assertTrue(!d.isShowing());
    }
}
