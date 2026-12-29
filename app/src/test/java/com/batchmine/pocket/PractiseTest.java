package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Intent;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.SoundTools;
import com.batchmine.pocket.core.Subs;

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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Group 3 of the suggestions (24 Dec 2026): the length of a review, a session, grammar tables and drills, say it back, review by ear, the speaking partner. */
@RunWith(RobolectricTestRunner.class)
public class PractiseTest {
    private App app;
    private MainActivity a;
    private FakePc pc;
    private Ear ear;
    private final List<String> heard = new ArrayList<>();
    private Runnable after;
    private Chorus.Cutter cutter;
    private SpeakPartner.Ear mic;
    private java.util.function.Function<android.app.Service, Ear.Sound> maker;

    private static final String POINT = "{\"id\":\"art\",\"name\":\"The article\",\"level\":\"A1\",\"explain\":\"der, die, das\"}";

    @Before public void start() throws Exception {
        app = App.get();
        cutter = Chorus.cutter; mic = SpeakPartner.ear; maker = Ear.maker;
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/grammar/train")) return FakePc.text("{\"enrolled\":1,\"items\":[{\"kind\":\"type\",\"text\":\"Das Buch liegt hier.\",\"gaps\":[[0,3]],\"want\":[\"Das\"],\"key\":\"k1\",\"point\":" + POINT
                    + "},{\"kind\":\"choose\",\"text\":\"Er sieht den Mann.\",\"gaps\":[[9,12]],\"want\":[\"den\"],\"options\":[\"dem\",\"den\"],\"key\":\"k2\",\"point\":" + POINT + "},{\"kind\":\"read\",\"text\":\"x\"}]}");
            if (path.startsWith("/api/grammar/point")) return FakePc.text("{\"table\":[[\"\",\"masc.\"],[\"Nom\",\"der\"],[\"Akk\",\"den\"]],\"marks\":[[2,1]],\"best\":[{\"text\":\"Ich sehe den Hund.\",\"title\":\"Dark\"}]}");
            if (path.startsWith("/api/grammar/guide")) return FakePc.text("{\"guide\":{\"intro\":\"Every noun has one.\",\"mistakes\":[\"*der Buch* → das Buch\"]}}");
            if (path.startsWith("/api/speak/info")) return FakePc.text("{\"targets\":[\"Zeugnis\"],\"who\":\"Ollama x\"}");
            if (path.startsWith("/api/speak/hear")) return FakePc.text("{\"text\":\"Er hat das Zeugnis gelest\",\"no_speech\":0.1}");
            if (path.startsWith("/api/speak/turn")) return FakePc.text(body.contains("gelest") ? "{\"reply\":\"Und was stand darin?\",\"reply_tr\":\"And what did it say?\",\"corrected\":\"Er hat das Zeugnis gelesen.\",\"notes\":[\"gelesen: strong verb\"],\"used\":[\"Zeugnis\"],\"marks\":[]}"
                    : "{\"reply\":\"Was hat Robert gelesen?\",\"reply_tr\":\"What did Robert read?\",\"corrected\":\"\",\"notes\":[],\"marks\":[]}");
            return path.startsWith("/api/grammar/review") ? FakePc.text("{\"ok\":true}") : null;
        });
        app.prefs().edit().clear().putString("lang", "de").putBoolean("auto_update", false).putBoolean("auto_sync", false).putString("pc_link", pc.link())
                .putString("grammar_de", "{\"points\":[{\"id\":\"art\",\"name\":\"The article\",\"level\":\"A1\",\"explain\":\"der, die, das\",\"st\":\"learning\"}]}").commit();
        java.lang.reflect.Field f = Grammar.class.getDeclaredField("CACHE");
        f.setAccessible(true);
        ((Map<?, ?>) f.get(null)).clear();
        Review.forget();
        PcBooks.forgetForTest();                                              // (the book another test was reading would be a second step of the session)
        Today.forgetForTest();                                                // (and so would the cards AnkiDroid had there)
        for (int i = 0; i < 30; i++) {
            Map<String, Object> w = new LinkedHashMap<>();
            w.put("word", "wort" + i); w.put("sentence", "Das ist wort" + i + " hier.");
            app.store("de").saveWord(w);
        }
        a = Robolectric.buildActivity(MainActivity.class, new Intent()).setup().visible().get();
        settle();
    }

    @After public void end() throws Exception {
        Chorus.cutter = cutter; SpeakPartner.ear = mic; Ear.maker = maker;
        if (ear != null) ear.onDestroy();
        for (Dialog d : ShadowDialog.getShownDialogs()) if (d.isShowing()) d.dismiss();
        settle();
        pc.close();
    }

    private static void settle() throws Exception { for (int i = 0; i < 12; i++) { Shadows.shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25); } Shadows.shadowOf(Looper.getMainLooper()).idle(); }

    private static View top() { return ShadowDialog.getLatestDialog().getWindow().getDecorView(); }

    private static TextView text(View v, String has) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(has)) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView t = text(((ViewGroup) v).getChildAt(i), has); if (t != null) return t; }
        return null;
    }

    private static EditText field(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { EditText t = field(((ViewGroup) v).getChildAt(i)); if (t != null) return t; }
        return null;
    }

    private static void tap(View in, String s) throws Exception {
        View v = text(in, s);
        assertNotNull("on the screen: " + s, v);
        while (!v.hasOnClickListeners()) v = (View) v.getParent();
        v.performClick();
        settle();
    }

    @Test public void aReviewIsAsLongAsYouSay() throws Exception {
        assertEquals(8, Review.lines(2));
        Review.open(a);
        assertNotNull(text(top(), "30 lines wait"));
        tap(top(), "8 lines");
        assertNotNull(text(top(), "1 of 8"));
        assertEquals(2, app.prefs().getInt("review_min", 0));
        assertEquals("the reminder and Home say the length you take", 2, Review.usual(30));
    }

    @Test public void aSessionGoesStepByStep() throws Exception {
        Session.make(a, 5);
        a.changed();
        settle();
        View home = a.getWindow().getDecorView();
        assertNotNull(text(home, "Your 5 minutes"));
        tap(text(home, "Your 5 minutes").getRootView(), "Skip");                          // the only thing there is: the lines to review
        assertNotNull(text(home, "Session done"));
        tap(home, "Close");
        assertNull(text(home, "Session done"));
        assertNotNull(text(home, "15 min"));
    }

    @Test public void aDrillIsMarkedHereAndToldToThePc() throws Exception {
        Drill.mixed(a, "de", "reviews", null);
        settle();
        assertNotNull("the question without an answer (read) is left out", text(top(), "1 of 2"));
        field(top()).setText("die");
        tap(top(), "Check");
        assertNotNull(text(top(), "Not quite"));
        tap(top(), "Next");
        tap(top(), "den");
        assertNotNull(text(top(), "Right"));
        tap(top(), "Next");
        assertNotNull("the one missed comes once more", text(top(), "Once more"));
        field(top()).setText("das.");
        tap(top(), "Check");
        tap(top(), "Next");
        assertNotNull(text(top(), "1 of 2"));
        tap(top(), "Done");
        settle();
        List<String> told = new ArrayList<>();
        for (String s : pc.asked) if (s.startsWith("/api/grammar/review")) told.add(s);
        assertEquals(told.toString(), 2, told.size());
        assertTrue(told.get(0).contains("\"grade\":1") && told.get(0).contains("\"k1\"") && told.get(1).contains("\"grade\":3"));
        assertEquals("[]", app.prefs().getString("grammar_rev_de", ""));
    }

    @Test public void aPointShowsItsFormsAlsoWithoutThePc() throws Exception {
        Grammar.detail(a, "de", Grammar.points("de").get(0), null);
        settle();
        for (int k = 0; k < 2; k++) {
            assertEquals("den, met", String.valueOf(text(top(), "den").getContentDescription()));
            assertNotNull(text(top(), "Every noun has one."));
            assertNotNull(text(top(), "der Buch → das Buch"));
            assertNotNull(text(top(), "Ich sehe den Hund."));
            ShadowDialog.getLatestDialog().dismiss();
            app.prefs().edit().remove("pc_link").commit();
            Grammar.detail(a, "de", Grammar.points("de").get(0), null);
            settle();
        }
    }

    @Test public void theWordsStayHiddenUntilYouHaveSaidThem() throws Exception {
        short[] pcm = new short[32000];
        for (int i = 0; i < pcm.length; i++) pcm[i] = (short) (9000 * Math.sin(i * 2 * Math.PI * 180 / 16000));
        Chorus.cutter = (c, u, s, e, dir, base) -> { File f = new File(dir, base + ".wav"); Files.write(f.toPath(), SoundTools.wav(pcm, 16000)); return f; };
        Chorus.memory(a, i -> android.net.Uri.parse("file:///x"), Arrays.asList(new Subs.Cue(1, 3, "Er liest das Buch.")), 0, i -> 0);
        settle();
        assertNull(text(top(), "Er liest"));
        assertNotNull(text(top(), "• • • •"));
        Chorus.open.took(pcm);
        settle();
        assertNotNull(text(top(), "Er liest das Buch."));
        assertTrue("the words are checked at once", pc.asked.stream().anyMatch(s -> s.startsWith("/api/shadow")));
    }

    // ---------------------------------------------------------------- by ear
    private void listen() throws Exception {
        Ear.maker = s -> new Ear.Sound() {
            @Override public void play(File f, Runnable done) { heard.add("sound"); after = done; }
            @Override public void say(String t, String l, Runnable done) { heard.add(l + ":" + t); after = done; }
            @Override public void stop() { after = null; }
            @Override public void close() { after = null; }
        };
        Ear.start(a, Review.due("de").subList(0, 3));
        ear = Robolectric.buildService(Ear.class, new Intent()).create().startCommand(0, 1).get();
        settle();
    }

    private void done() throws Exception { Runnable r = after; after = null; r.run(); settle(); }
    private static void wait(int ms) throws Exception { ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS); settle(); }
    private void press(int key) { ear.key(new KeyEvent(KeyEvent.ACTION_DOWN, key)); ear.key(new KeyEvent(KeyEvent.ACTION_UP, key)); }

    @Test public void aWalkWithTheHeadphones() throws Exception {
        listen();
        String first = ear.item().word;
        assertEquals("de:Das ist " + first + " hier.", heard.get(0));
        assertEquals("the words are not shown before the meaning is said", "Listen…", ear.says());
        done();
        wait(3000);
        assertEquals("de:" + first, heard.get(1));
        done();
        assertEquals("the line once more", heard.get(0), heard.get(2));
        press(KeyEvent.KEYCODE_HEADSETHOOK);
        wait(Ear.TWICE + 500);
        assertEquals(1, ear.got);
        assertFalse("answered: it is not due any more", Review.due("de").stream().anyMatch(i -> i.word.equals(first)));
        assertEquals(1, ear.at);
        press(KeyEvent.KEYCODE_HEADSETHOOK);                                       // two presses: missed, and it comes once more at the end
        press(KeyEvent.KEYCODE_HEADSETHOOK);
        wait(1000);
        assertEquals(1, ear.missed);
        assertEquals("3 of 4", ear.count());
        ear.focus(android.media.AudioManager.AUDIOFOCUS_LOSS_TRANSIENT);           // a call, and it goes on after it
        assertTrue(ear.paused);
        ear.focus(android.media.AudioManager.AUDIOFOCUS_GAIN);
        settle();
        assertFalse(ear.paused);
        String third = ear.item().word;
        done();
        wait(3000);
        done();
        done();
        wait(3000);                                                                // no answer: on to the next, and it stays due
        assertEquals(3, ear.at);
        assertTrue(Review.due("de").stream().anyMatch(i -> i.word.equals(third)));
        press(KeyEvent.KEYCODE_MEDIA_NEXT);
        wait(1000);
        assertEquals("missed twice is told once", 1, ear.missed);
        assertTrue(heard.get(heard.size() - 1).startsWith("en:Done. 1 of 3."));
    }

    @Test public void theVoiceSaysTwoMeaningsWithoutBrackets() {
        assertEquals("report, or testimony", Ear.plain("report (school) · testimony [law] · certificate"));
        assertEquals("", Ear.plain(""));
    }

    // ---------------------------------------------------------------- the speaking partner
    @Test public void youTalkAndAreCorrected() throws Exception {
        short[] pcm = new short[16000];
        SpeakPartner.ear = (go, level) -> pcm;
        app.prefs().edit().putBoolean("speak_hands", false).putBoolean("ch_asked", true).commit();
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        String story = "Robert hat das Zeugnis gestern Abend gelesen und danach nichts mehr gesagt. Alle warten auf eine Antwort.";
        SpeakPartner.open(a, "de", "Dark", story, "episode", "x", null);
        settle();
        assertNotNull(text(top(), "Was hat Robert gelesen?"));
        assertNull("the translation only when asked for", text(top(), "What did Robert read?"));
        tap(top(), "Translation");
        assertNotNull(text(top(), "What did Robert read?"));
        settle();
        tap(top(), "Speak");
        settle();
        assertNotNull(text(top(), "Er hat das Zeugnis gelest"));
        assertNotNull(text(top(), "Er hat das Zeugnis gelesen."));
        assertNotNull(text(top(), "✓ Zeugnis"));
        assertNotNull(text(top(), "Und was stand darin?"));
        String last = pc.asked.stream().filter(s -> s.startsWith("/api/speak/turn")).reduce("", (x, y) -> y);
        assertEquals(2, Json.arr(Json.obj(Json.parse(last.substring(last.indexOf(' ') + 1))).get("history")).size());
        ShadowDialog.getLatestDialog().dismiss();
        SpeakPartner.open(a, "de", "Dark", story, "episode", "x", null);                       // the talk is still there
        settle();
        assertNotNull(text(top(), "Und was stand darin?"));
    }
}
