package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/** Grammar with and without the PC (25 Dec 2026): five minutes a day, sentences you make yourself, verbs, pairs, the placement check, what gives you trouble. */
@RunWith(RobolectricTestRunner.class)
public class GrammarDayTest {
    private App app;
    private MainActivity a;
    private FakePc pc;
    private java.util.function.Supplier<Dictate.Ears> ears;
    private String heard = "", stamp;
    private volatile boolean ai, refuse;

    private static final String POINT = "{\"id\":\"art\",\"name\":\"The article\",\"level\":\"A1\",\"explain\":\"der, die, das\"}";
    private static final String SAY = "{\"kind\":\"make\",\"what\":\"say\",\"id\":\"art\",\"src\":\"I see the man.\",\"want\":[\"Ich sehe den Mann.\",\"Den Mann sehe ich.\"],\"hint\":\"sehen\",\"key\":\"K\",\"point\":" + POINT + "}";

    private static String day(int i) { return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(System.currentTimeMillis() + i * 86400000L)); }

    private String pack() {
        long now = System.currentTimeMillis() / 1000;
        return "{\"lang\":\"de\",\"t\":" + now + ",\"due\":{\"art\":" + (now - 100) + ",\"later\":" + (now + 90000) + "},\"done\":99,\"streak\":3,"
                + "\"points\":{\"art\":[{\"kind\":\"choose\",\"text\":\"Er sieht den Mann.\",\"gaps\":[[9,12]],\"want\":[\"den\"],\"options\":[\"dem\",\"den\"],\"whys\":{\"dem\":\"dem is the dative.\"},\"key\":\"k2\",\"point\":" + POINT + "}],"
                + "\"later\":[{\"kind\":\"check\",\"q\":\"x ___\",\"options\":[\"a\",\"b\"],\"want\":[\"a\"],\"point\":{\"id\":\"later\",\"name\":\"Later\"}}]},"
                + "\"days\":[{\"num\":100,\"date\":\"" + day(0) + "\",\"new\":{\"point\":{\"id\":\"weil\",\"name\":\"weil\",\"level\":\"A2\",\"explain\":\"The verb goes to the end.\",\"notes\":[\"A comma stands before it.\"]},"
                + "\"items\":[{\"kind\":\"check\",\"q\":\"…, weil er krank ___.\",\"options\":[\"ist\",\"sein\"],\"want\":[\"ist\"],\"point\":{\"id\":\"weil\",\"name\":\"weil\"}}]},"
                + "\"pair\":{\"a\":\"als\",\"b\":\"wenn\",\"na\":\"als\",\"nb\":\"wenn\",\"how\":\"Once in the past: als.\",\"items\":[{\"text\":\"Als ich klein war\",\"a\":0,\"b\":3,\"choices\":[{\"id\":\"als\",\"name\":\"als\"},{\"id\":\"wenn\",\"name\":\"wenn\"}],\"answer\":\"als\"}]},"
                + "\"make\":[" + SAY.replace("\"K\"", "\"s1\"") + "]},{\"num\":101,\"date\":\"" + day(1) + "\",\"new\":null,\"pair\":null,\"make\":[]}],"
                + "\"say\":[" + SAY.replace("\"K\"", "\"s2\"") + "," + SAY.replace("\"K\"", "\"s3\"") + "],\"rewrite\":[" + SAY.replace("\"K\"", "\"r1\"").replace("\"what\":\"say\"", "\"what\":\"rewrite\"") + "],"
                + "\"pairs\":[{\"a\":\"als\",\"b\":\"wenn\",\"na\":\"als\",\"nb\":\"wenn\",\"how\":\"Once in the past: als.\",\"items\":[{\"kind\":\"check\",\"q\":\"___ ich klein war\",\"options\":[\"Als\",\"Wenn\"],\"want\":[\"Als\"]}]}],"
                + "\"verbs\":[{\"v\":\"warten\",\"pat\":\"auf + Akk.\",\"en\":\"to wait for\",\"ex\":\"Ich warte auf den Bus.\",\"a\":10,\"b\":17,\"id\":\"warten|auf + Akk.\",\"n\":0,\"due\":null,\"mine\":true},"
                + "{\"v\":\"denken\",\"pat\":\"an + Akk.\",\"en\":\"to think of\",\"ex\":\"Denkst du an mich?\",\"a\":10,\"b\":17,\"id\":\"denken|an + Akk.\",\"n\":1,\"due\":" + (now - 5) + ",\"mine\":false},"
                + "{\"v\":\"helfen\",\"pat\":\"Dat.\",\"en\":\"to help\",\"ex\":\"Ich helfe dir.\",\"a\":10,\"b\":13,\"id\":\"helfen|Dat.\",\"n\":3,\"due\":" + (now + 90000) + ",\"mine\":false}]}";
    }

    @Before public void start() throws Exception {
        app = App.get();
        ears = Dictate.ears;
        stamp = pack();
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        pc = new FakePc((path, body) -> {
            if (path.startsWith("/api/pocket/grampack")) return FakePc.text(stamp);
            if (path.equals("/api/grammar/make")) return FakePc.text("{\"ai\":true,\"items\":[" + SAY.replace("\"K\"", "\"o1\"") + "," + SAY.replace("\"K\"", "\"o2\"") + "]}");
            if (path.equals("/api/grammar/make/check")) return FakePc.text(ai ? "{\"ok\":false,\"corrected\":\"Ich sehe den Mann.\",\"notes\":[\"Mann is masculine: den.\"],\"near\":\"Ich sehe den Mann.\"}" : "{\"ok\":false,\"self\":true}");
            if (path.equals("/api/grammar/placement")) return FakePc.text(asked.getAndIncrement() < 2 ? "{\"ask\":{\"id\":\"art\",\"q\":\"Ich sehe ___ Mann.\",\"options\":[\"der\",\"den\"],\"want\":[\"den\"],\"band\":2},\"asked\":" + (asked.get() - 1) + ",\"of\":15}"
                    : "{\"done\":2,\"level\":\"A2\",\"asked\":2,\"right\":1,\"known\":[{\"id\":\"art\",\"name\":\"The article\"}],\"learning\":[{\"id\":\"weil\",\"name\":\"weil\"}]}");
            if (path.equals("/api/grammar/placement/apply")) return FakePc.text("{\"ok\":true,\"n\":2}");
            if (path.startsWith("/api/grammar/trouble?")) return FakePc.text("{\"supported\":true,\"anki\":true,\"n\":40,\"kinds\":[{\"name\":\"Fill the gap\",\"p\":0.2,\"n\":30,\"miss\":6}],\"points\":[{\"id\":\"art\",\"name\":\"The article\",\"p\":0.6,\"n\":10,\"miss\":6,\"hard\":true}],\"verbs\":[]}");
            if (path.startsWith("/api/grammar/trouble/train")) return FakePc.text("{\"items\":[{\"kind\":\"check\",\"q\":\"Hard one ___\",\"options\":[\"a\",\"b\"],\"want\":[\"a\"]}]}");
            if (path.equals("/api/grammar/why")) return FakePc.text("{\"why\":\"Dative, but sehen takes the accusative.\"}");
            return path.startsWith("/api/grammar/") && !refuse ? FakePc.text("{\"ok\":true}") : null;
        });
        app.prefs().edit().clear().putString("lang", "de").putBoolean("auto_update", false).putBoolean("auto_sync", false)
                .putString("grammar_de", "{\"points\":[{\"id\":\"art\",\"name\":\"The article\",\"level\":\"A1\",\"explain\":\"der, die, das\",\"st\":\"learning\"},{\"id\":\"weil\",\"name\":\"weil\",\"level\":\"A2\",\"explain\":\"verb last\"}]}").commit();
        forget();
        a = Robolectric.buildActivity(MainActivity.class, new Intent()).setup().visible().get();
        settle();
    }

    private static void clear(Class<?> c, String name) throws Exception { java.lang.reflect.Field f = c.getDeclaredField(name); f.setAccessible(true); ((Map<?, ?>) f.get(null)).clear(); }

    private void forget() throws Exception {
        clear(Grammar.class, "CACHE"); clear(GramPack.class, "ASKED"); clear(PcMore.class, "RAW"); clear(PcMore.class, "ASKED");
        for (String k : new String[]{"grampack_de", "trouble_de"}) //noinspection ResultOfMethodCallIgnored
            new java.io.File(app.dir("pclists"), k + ".json").delete();
    }

    @After public void end() throws Exception {
        for (Dialog d : ShadowDialog.getShownDialogs()) if (d.isShowing()) d.dismiss();
        settle();
        Dictate.ears = ears;
        pc.close();
        app.prefs().edit().clear().commit();
        forget();
    }

    private static void settle() throws Exception { for (int i = 0; i < 12; i++) { Shadows.shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(25); } Shadows.shadowOf(Looper.getMainLooper()).idle(); }
    private static View top() { return ShadowDialog.getLatestDialog().getWindow().getDecorView(); }

    private static TextView text(View v, String has) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(has)) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView t = text(((ViewGroup) v).getChildAt(i), has); if (t != null) return t; }
        return null;
    }

    /** The first thing with S on it that can be tapped. */
    private static View button(View v, String s) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View t = button(((ViewGroup) v).getChildAt(i), s); if (t != null) return t; }
        return v.hasOnClickListeners() && text(v, s) != null ? v : null;
    }

    private static EditText field(View v) {
        if (v instanceof EditText) return (EditText) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { EditText t = field(((ViewGroup) v).getChildAt(i)); if (t != null) return t; }
        return null;
    }

    private static void see(String s) { assertNotNull("on the screen: " + s, text(top(), s)); }

    private static void tap(String s) throws Exception {
        View v = button(top(), s);
        assertNotNull("to tap: " + s, v);
        v.performClick();
        settle();
    }

    private List<Map<String, Object>> told(String path) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String s : new ArrayList<>(pc.asked)) if (s.startsWith(path + " ")) out.add(Json.obj(Json.parse(s.substring(path.length() + 1))));
        return out;
    }

    private void link() { app.prefs().edit().putString("pc_link", pc.link()).commit(); }
    private void unlink() { app.prefs().edit().remove("pc_link").commit(); }
    /** The pack comes, then the PC is off. */
    private void takeAlong() throws Exception { link(); GramPack.ask("de", 0, null); settle(); assertTrue(GramPack.has("de")); unlink(); pc.asked.clear(); }

    @Test public void fiveMinutesWithThePcOff() throws Exception {
        takeAlong();
        GramDay.daily(a, "de", null);
        settle();
        see("Which form fits?");                                              // the point that is due
        tap("dem");
        see("Why not yours: dem is the dative.");
        tap("Next");
        see("The verb goes to the end.");                                     // the new point
        tap("Learn it");
        assertEquals("learning", Grammar.status("de", Grammar.points("de").get(1)));
        tap("ist"); tap("Next");
        see("als or wenn?");                                                  // the pair
        tap("Practise");
        see("Which of the two is it?");
        tap("als"); tap("Next");
        see("denken");                                                        // the verb that is due comes before the new one
        field(top()).setText("an mich"); tap("Check"); see("Right"); tap("Next");
        see("warten");
        tap("auf + Akk."); see("Ich warte auf den Bus."); tap("Next");
        see("Say it in German");                                              // a sentence to say, compared by yourself
        field(top()).setText("Ich sehe dem Mann"); tap("Check");
        see("Compare it yourself"); see("Also right: Den Mann sehe ich.");
        tap("Mine was wrong"); tap("Next");
        see("Once more");
        tap("den"); tap("Next");
        field(top()).setText("Den Mann sehe ich!"); tap("Check"); see("Right"); tap("Next");
        see("4 of 6");
        see("4 days in a row");
        tap("Done");
        assertTrue(GramPack.doneToday("de"));
        assertEquals("answered here: not due here any more", 0, GramPack.due("de").size());
        assertEquals("✓ Done today", GramDay.says("de"));

        link();                                                               // the PC is on again: it gets everything, with the time
        pc.asked.clear();
        GramPack.ask("de", GramPack.FRESH, null);
        for (int i = 0; i < 40 && !"[]".equals(app.prefs().getString("grammar_rev_de", "")); i++) settle();       // one after the other goes over: a busy computer needs more than one wait
        assertEquals(1, (int) Json.num(told("/api/grammar/review").get(0).get("grade"), 0));
        assertTrue(Json.num(told("/api/grammar/review").get(0).get("t"), 0) > 1e9);
        assertEquals("learning", told("/api/grammar/set").get(0).get("st"));
        assertEquals(2, told("/api/grammar/verbs/review").size());
        assertEquals("Ich sehe dem Mann", told("/api/grammar/make/done").get(0).get("answer"));
        assertEquals("Ich sehe den Mann.", told("/api/grammar/make/done").get(0).get("corrected"));
        assertEquals(1, told("/api/grammar/daily/done").size());
        assertEquals("[]", app.prefs().getString("grammar_rev_de", ""));
    }

    @Test public void theAiCorrectsWhatYouSay() throws Exception {
        link();
        ai = true;
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO);
        Dictate.ears = () -> new Dictate.Ears() {
            @Override public void listen(Activity a, String lang, BiFunction<String, Boolean, Void> text, Consumer<String> say) { heard = lang; text.apply("Ich sehe", false); text.apply("Ich sehe der Mann", true); }
            @Override public void stop() { }
        };
        GramDay.make(a, "de", "say", "", "");
        settle();
        see("I see the man.");
        tap("Hint"); see("sehen · The article");
        tap("Speak");
        assertEquals("de", heard);
        assertEquals("Ich sehe der Mann", field(top()).getText().toString());
        tap("Check");
        see("Not quite"); see("Ich sehe den Mann."); see("Mann is masculine: den.");
        tap("I was right");
        field(top()).setText("den Mann sehe ich"); tap("Check"); see("Right"); tap("Next");
        see("2 of 2");
        tap("Done");
        assertEquals(2, told("/api/grammar/make/done").size());
        assertEquals("counted as right: nothing to correct", "Ich sehe der Mann", told("/api/grammar/make/done").get(0).get("corrected"));
    }

    @Test public void aReasonFromThePcAndTheDrillWithoutIt() throws Exception {
        takeAlong();
        Drill.mixed(a, "de", "reviews", null);
        settle();
        see("Er sieht ____ Mann.");
        ShadowDialog.getLatestDialog().dismiss();
        link();
        GramDay.verbs(a, "de");
        settle();
        see("warten  ·  auf + Akk.");
        tap("Practise: eight verbs");
        field(top()).setText("in mich"); tap("Check");
        see("Why not yours: Dative, but sehen takes the accusative.");
        assertEquals("denken (to think of) an + Akk.", told("/api/grammar/why").get(0).get("verb"));
        ShadowDialog.getLatestDialog().dismiss();
        unlink();
        GramDay.pairs(a, "de");
        settle();
        tap("als or wenn");
        tap("Practise"); tap("Als"); see("Right");
    }

    @Test public void anAnswerThePcRefusesDoesNotBlockTheOthers() throws Exception {
        takeAlong();
        GramPack.tell("de", "/api/other/gone", new java.util.LinkedHashMap<>());
        GramPack.tell("de", "/api/grammar/review", new java.util.LinkedHashMap<>());
        for (int i = 0; i < 5; i++) assertTrue(GramPack.send(new com.batchmine.pocket.core.PcLink(pc.link().replaceAll("/\\?.*", ""), "token"), "de"));
        assertEquals(1, told("/api/grammar/review").size());
        assertEquals(5, told("/api/other/gone").size());
        assertEquals("[]", app.prefs().getString("grammar_rev_de", ""));
        GramPack.tell("de", "/api/grammar/review", new java.util.LinkedHashMap<>());
        assertFalse("nobody there: it waits", GramPack.send(new com.batchmine.pocket.core.PcLink("http://127.0.0.1:9", "token"), "de"));
        assertEquals(1, Json.arr(Json.parse(app.prefs().getString("grammar_rev_de", ""))).size());
    }

    @Test public void thePlacementCheckAndWhatGivesYouTrouble() throws Exception {
        link();
        GramDay.placement(a, "de");
        tap("Start");
        see("Question 1, 15 at most");
        tap("den");
        see("Question 2");
        tap("I don't know");
        see("up to about A2");
        see("Known (1)");
        assertTrue("nothing is set before you say so", told("/api/grammar/placement/apply").isEmpty());
        tap("Set them");
        see("2 points are set");
        List<Object> ans = Json.arr(told("/api/grammar/placement/apply").get(0).get("answers"));
        assertEquals(Boolean.TRUE, Json.obj(ans.get(0)).get("ok"));
        assertEquals(Boolean.FALSE, Json.obj(ans.get(1)).get("ok"));
        tap("Undo");
        see("Undone");
        ShadowDialog.getLatestDialog().dismiss();
        GramDay.trouble(a, "de");
        settle();
        see("60% missed"); see("Fill the gap");
        tap("Practise what is hard");
        see("Hard one");
        ShadowDialog.getLatestDialog().dismiss();
        unlink();
        GramDay.trouble(a, "de");                                             // the last answer is kept
        settle();
        see("60% missed");
    }

    @Test public void theGrammarPageHasItAll() throws Exception {
        takeAlong();
        Grammar.page(a);
        settle();
        for (String s : new String[]{"Five minutes", "1 to review, a new point, two verbs, a sentence", "Say it yourself", "Rewrite", "Review", "By ear", "Word order", "Verb patterns", "Easy to mix up", "Placement check", "What gives you trouble"}) see(s);
        tap("Rewrite");
        see("I see the man.");
        ShadowDialog.getLatestDialog().dismiss();
        assertNull(app.pc());
    }
}
