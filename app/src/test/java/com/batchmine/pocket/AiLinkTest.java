package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.batchmine.pocket.core.ClaudeApi;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The AI's questions go to the PC, and straight to Claude while it is off (29 Dec 2026). No real key and no real Claude. */
@RunWith(RobolectricTestRunner.class)
public class AiLinkTest {
    private static final String KEY = "sk-ant-test-0000000000000000000000", REAL = ClaudeApi.url;
    private final App app = App.get();
    private final List<String> told = Collections.synchronizedList(new ArrayList<>());
    private FakePc claude, pc;
    private volatile String says = "Hallo", stop = "end_turn";
    private volatile double cap = 5, spent = 0;

    private File file() { return new File(app.getNoBackupFilesDir(), "claude.json"); }

    @Before public void setUp() throws Exception {
        app.prefs().edit().clear().putString("lang", "de").commit();
        file().delete();
        AiLink.forgetForTest();
        claude = new FakePc((path, body) -> FakePc.text("{\"content\":[{\"type\":\"thinking\",\"thinking\":\"\"},{\"type\":\"text\",\"text\":" + Json.write(says) + "}],\"stop_reason\":\"" + stop + "\",\"usage\":{\"input_tokens\":1000000,\"output_tokens\":1000000}}"));
        ClaudeApi.url = claude.link().replaceAll("\\?.*", "v1/messages");
        pc = new FakePc((path, body) -> {
            String set = "\"model\":\"claude-opus-5-6\",\"extra\":{\"output_config\":{\"effort\":\"low\"}},\"room\":4000,\"price\":[1,1],\"cap\":" + cap + ",\"month\":\"" + new java.text.SimpleDateFormat("yyyy-MM", java.util.Locale.US).format(new java.util.Date()) + "\",\"spent\":" + spent + ",\"out\":\"English\",\"outs\":{\"sl\":\"Croatian\"}";
            if (path.equals("/api/pocket/ai_key")) return FakePc.text("{\"key\":\"" + KEY + "\"," + set + "}");
            if (path.equals("/api/pocket/ai_use")) { told.add(body); return FakePc.text("{" + set + "}"); }
            if (path.equals("/api/ai/define")) return FakePc.text("{\"text\":\"from the PC\",\"who\":\"Ollama\"}");
            return null;
        });
    }

    @After public void tearDown() throws Exception { ClaudeApi.url = REAL; claude.close(); pc.close(); file().delete(); AiLink.forgetForTest(); }

    private void link() { app.prefs().edit().putString("pc_link", pc.link()).commit(); }

    private void key() throws Exception {
        link();
        AiLink.fromPc(Robolectric.buildActivity(android.app.Activity.class).setup().get(), null);
        for (int k = 0; k < 200 && !AiLink.own(); k++) { Thread.sleep(25); ShadowLooper.idleMainLooper(); }
        assertTrue(AiLink.own());
    }

    private static Map<String, Object> ask(String path, String... kv) throws Exception {
        Map<String, Object> b = new LinkedHashMap<>();
        for (int k = 0; k < kv.length; k += 2) b.put(kv[k], kv[k + 1]);
        Map<String, Object>[] out = new Map[1];
        IOException[] err = {null};
        Thread t = new Thread(() -> { try { out[0] = AiLink.post(path, b, 5000); } catch (IOException e) { err[0] = e; } });
        t.start();
        t.join(20000);
        if (err[0] != null) throw err[0];
        return out[0];
    }

    private static String no(String path, String... kv) throws Exception { try { ask(path, kv); } catch (IOException e) { return e.getMessage(); } return ""; }

    private Map<String, Object> asked(int k) { String s = claude.asked.get(k); return Json.obj(Json.parse(s.substring(s.indexOf('{')))); }

    @Test public void thePcFirstThenClaude() throws Exception {
        assertEquals(AiLink.NOBODY, no("/api/ai/define", "lang", "de", "word", "Haus"));
        key();
        assertEquals("from the PC", ask("/api/ai/define", "lang", "de", "word", "Haus").get("text"));
        assertTrue("nothing is paid while the PC answers", claude.asked.isEmpty());
        pc.close();
        assertEquals("Hallo", ask("/api/ai/define", "lang", "sl", "word", "hiša", "sentence", "To je hiša.").get("text"));
        Map<String, Object> q = asked(0);
        assertEquals("claude-opus-5-6", q.get("model"));
        assertEquals(4200, Json.num(q.get("max_tokens"), 0), 0);
        assertEquals("low", Json.obj(q.get("output_config")).get("effort"));
        assertTrue(Json.str(q.get("system"), "").contains("Croatian"));
        assertTrue("a sheet of the phone's own", no("/api/speak/hear").length() > 0);
    }

    @Test public void theLimitCountsBothAndThePcIsTold() throws Exception {
        spent = 2;
        key();
        pc.close();
        ask("/api/ai/translate", "lang", "de", "text", "Hallo");                                // two dollars
        assertTrue(AiLink.spent(), AiLink.spent().startsWith("$4.00 of $5.00"));
        ask("/api/ai/translate", "lang", "de", "text", "Hallo");
        assertTrue(no("/api/ai/translate", "lang", "de", "text", "Hallo").contains("limit"));
        assertEquals(2, claude.asked.size());
        assertFalse("the key never stands in the settings that are backed up", app.prefs().getAll().toString().contains(KEY));

        FakePc back = new FakePc((path, body) -> { told.add(body); return FakePc.text("{\"month\":\"2020-01\",\"spent\":9,\"cap\":5,\"price\":[1,1]}"); });
        Thread t = new Thread(() -> { try { AiLink.sync(PcLink.parse(back.link())); AiLink.sync(PcLink.parse(back.link())); } catch (IOException e) { throw new RuntimeException(e); } });
        t.start(); t.join(20000);
        back.close();
        assertEquals(2, Json.arr(Json.obj(Json.parse(told.get(0))).get("items")).size());
        assertEquals("told once", 0, Json.arr(Json.obj(Json.parse(told.get(1))).get("items")).size());
        assertTrue("another month starts at nothing", AiLink.spent().startsWith("$0.00"));
        assertTrue(AiLink.own());
    }

    @Test public void answersInThePcsForm() throws Exception {
        key();
        app.prefs().edit().remove("pc_link").commit();
        cap = 0;
        file().delete();
        java.nio.file.Files.write(file().toPath(), ("{\"key\":\"" + KEY + "\"}").getBytes());                // a key typed by hand: no PC ever
        says = "Here: {\"lemma\":\"gehen\",\"kind\":\"word\",\"here\":\"walks\",\"note\":\"3rd person\"}";
        Map<String, Object> r = ask("/api/aimean/word", "lang", "de", "word", "geht", "surface", "geht", "sentence", "Er geht.");
        assertEquals("form", r.get("mode"));
        assertEquals(false, r.get("card_ok"));
        assertEquals(ClaudeApi.MODEL, asked(0).get("model"));
        assertEquals("disabled", Json.obj(asked(0).get("thinking")).get("type"));
        says = "{\"questions\":[{\"sentence\":\"Er ____.\",\"options\":[\"geht\",\"gehen\"],\"answer\":0},{\"sentence\":\"x\",\"options\":[\"a\",\"b\"],\"answer\":7}]}";
        Map<String, Object> w = new LinkedHashMap<>();
        w.put("word", "gehen"); w.put("sentence", "Er geht.");
        app.store("de").saveWord(w);
        assertEquals(1, Json.arr(ask("/api/pocket/ai", "kind", "quiz", "lang", "de").get("questions")).size());
        says = "{\"corrected\":\"Ich gehe.\",\"notes\":[\"n\"],\"used\":true,\"reply\":\"Wohin?\"}";
        Map<String, Object>[] f = new Map[1];
        Thread t = new Thread(() -> { try { f[0] = Writing.one("de", "Your day", "", "Ich gehen.", true); } catch (IOException e) { throw new RuntimeException(e); } });
        t.start(); t.join(20000);
        assertEquals("Ich gehe.", f[0].get("better"));
        assertEquals("Wohin?", f[0].get("reply"));
        says = "no JSON";
        assertTrue(no("/api/grammar/why", "lang", "de", "text", "x").contains("could not be read"));
        stop = "refusal";
        assertTrue(no("/api/leech/mnemonic", "lang", "de", "word", "x").contains("declined"));
    }

    @Test public void whatIsAKey() {
        assertEquals(KEY, ClaudeApi.cleanKey(" " + KEY + "\n"));
        assertNull(ClaudeApi.cleanKey("gsk_123456789012345678901234567890"));
    }
}
