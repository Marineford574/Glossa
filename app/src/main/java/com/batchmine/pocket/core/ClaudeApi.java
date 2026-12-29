package com.batchmine.pocket.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** One question to Claude (api.anthropic.com) with the user's own key (29 Dec 2026). The library of Anthropic is several times as big as the whole app, so it is a plain request. */
public final class ClaudeApi {
    private ClaudeApi() { }

    public static String url = "https://api.anthropic.com/v1/messages";                  // (another one only in tests)
    public static final String MODEL = "claude-haiku-5-5";

    /** The answer, and what it is counted by. */
    public static final class Said { public String text = "", model = ""; public long in, out; }

    /** Told what a question cost, also when its answer is of no use. */
    public interface Cost { void is(String model, long in, long out); }

    /** The key as it is saved; null when it is not one. */
    public static String cleanKey(String key) {
        String k = key == null ? "" : key.replaceAll("\\s+", "");
        return k.isEmpty() ? "" : k.matches("sk-ant-[A-Za-z0-9_-]{20,300}") ? k : null;
    }

    /** EXTRA: what this model needs in a request; ROOM: how much longer the answer may be, for a model that thinks first. */
    public static Said ask(String key, String model, Map<String, Object> extra, int room, String system, String user, int max, Cost cost) throws IOException {
        Map<String, Object> m = new LinkedHashMap<>(), b = new LinkedHashMap<>(extra);
        m.put("role", "user"); m.put("content", user);
        b.put("model", model); b.put("max_tokens", (double) (max + room)); b.put("system", system); b.put("messages", Collections.singletonList(m));
        byte[] body = Json.write(b).getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        int code; String text;
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(10000); c.setReadTimeout(90000);
            c.setDoOutput(true);
            c.setRequestProperty("x-api-key", key);
            c.setRequestProperty("anthropic-version", "2023-06-01");
            c.setRequestProperty("Content-Type", "application/json");
            c.setFixedLengthStreamingMode(body.length);
            try (OutputStream o = c.getOutputStream()) { o.write(body); }
            code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            text = in == null ? "" : new String(Book.readAll(in), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IOException("Claude cannot be reached. Is the phone on the internet?", e);
        } finally { c.disconnect(); }
        Map<String, Object> j;
        try { j = Json.obj(Json.parse(text)); } catch (RuntimeException e) { j = Collections.emptyMap(); }
        if (code >= 400) throw new IOException(why(code, Json.str(Json.obj(j.get("error")).get("message"), "")));
        Said s = new Said();
        Map<String, Object> u = Json.obj(j.get("usage"));
        s.model = model;
        s.in = (long) (Json.num(u.get("input_tokens"), 0) + Json.num(u.get("cache_read_input_tokens"), 0) + Json.num(u.get("cache_creation_input_tokens"), 0));
        s.out = (long) Json.num(u.get("output_tokens"), 0);
        cost.is(s.model, s.in, s.out);
        StringBuilder t = new StringBuilder();
        for (Object o : Json.arr(j.get("content"))) if ("text".equals(Json.obj(o).get("type"))) t.append(Json.str(Json.obj(o).get("text"), ""));
        s.text = t.toString().trim();
        String stop = Json.str(j.get("stop_reason"), "");
        if (stop.equals("refusal")) throw new IOException("Claude declined to answer this.");
        if (s.text.isEmpty()) throw new IOException(stop.equals("max_tokens") ? "Claude ran out of room for its answer. Try again." : "Claude gave no answer. Try again.");
        return s;
    }

    static String why(int code, String msg) {
        String low = msg.toLowerCase(Locale.ROOT);
        if (code == 401) return "Claude does not accept the key. Check it in Settings → Claude.";
        if (code == 400 && (low.contains("credit") || low.contains("billing"))) return "There is no credit left for the Claude key. Add some at console.anthropic.com → Billing.";
        if (code == 403 || code == 404) return "The Claude key may not use this model. Choose another one on the PC (Settings → AI).";
        if (code == 429) return "Too many questions to Claude at once, or its spending limit is reached. Wait a minute, then try again.";
        if (code >= 500) return "Claude is busy or down right now. Try again in a few minutes.";
        return "Claude refused the question" + (msg.isEmpty() ? "." : ": " + msg);
    }

    /** The JSON object in an answer. */
    public static Map<String, Object> object(String text) throws IOException {
        int a = text.indexOf('{'), z = text.lastIndexOf('}');
        try { if (a >= 0 && z > a) return Json.obj(Json.parse(text.substring(a, z + 1))); } catch (RuntimeException ignored) { /* below */ }
        throw new IOException("Claude's answer could not be read. Try again.");
    }
}
