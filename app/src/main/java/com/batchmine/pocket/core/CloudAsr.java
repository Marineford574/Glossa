package com.batchmine.pocket.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Speech to text in the cloud straight from the phone, with your own key: the same two services as on the PC (mine_cloudasr.py), Groq's
 * Whisper and Azure Speech "fast transcription". Both give timed words; the subtitle lines are cut from them the way the PC does it.
 */
public final class CloudAsr {
    private CloudAsr() { }

    public static String groqUrl = "https://api.groq.com/openai/v1", azureUrl = "";        // (azureUrl: only set by tests)

    public static final class Word {
        public final double start, end; public final String text;
        public Word(double start, double end, String text) { this.start = start; this.end = end; this.text = text; }
    }

    public static final class Seg {
        public double start, end; public String text = ""; public List<Word> words = new ArrayList<>();
        /** The same, OFF seconds later (a piece of a longer sound). */
        public Seg shift(double off) {
            start += off; end += off;
            List<Word> w = new ArrayList<>();
            for (Word x : words) w.add(new Word(x.start + off, x.end + off, x.text));
            words = w;
            return this;
        }
    }

    /** Told how long the service wants us to wait (its limit per minute or hour); returns false to give up. */
    public interface Waiting { boolean pause(int seconds) throws IOException; }

    private static final Map<String, String> LOCALES = new HashMap<>();
    static {
        String[] l = {"it", "it-IT", "de", "de-DE", "fr", "fr-FR", "es", "es-ES", "pt", "pt-PT", "en", "en-US", "nl", "nl-NL", "pl", "pl-PL", "hr", "hr-HR", "ru", "ru-RU", "ja", "ja-JP", "zh", "zh-CN",
                "el", "el-GR", "sv", "sv-SE", "tr", "tr-TR", "cs", "cs-CZ", "da", "da-DK", "fi", "fi-FI", "hu", "hu-HU", "ro", "ro-RO", "uk", "uk-UA", "sl", "sl-SI", "sr", "sr-RS", "ko", "ko-KR", "no", "nb-NO"};
        for (int i = 0; i < l.length; i += 2) LOCALES.put(l[i], l[i + 1]);
    }

    public static String cleanKey(String kind, String key) {
        String k = key == null ? "" : key.replaceAll("\\s+", "");
        if (k.isEmpty()) return "";
        return k.matches(kind.equals("groq") ? "gsk_[A-Za-z0-9]{20,100}" : "[A-Za-z0-9]{20,100}") ? k : null;
    }

    public static String cleanRegion(String r) { return r == null ? "" : r.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]", ""); }

    /** One piece of sound (.m4a or .aac) as timed segments. PREV: the last words of the piece before (Groq goes on in the same way). */
    public static List<Seg> piece(String kind, String key, String region, File sound, String lang, String prev, Waiting wait) throws IOException {
        return kind.equals("groq") ? groq(key, sound, lang, prev, wait) : azure(key, region, sound, lang, wait);
    }

    private static List<Seg> groq(String key, File f, String lang, String prev, Waiting wait) throws IOException {
        List<String[]> fields = new ArrayList<>();
        fields.add(new String[]{"model", "whisper-large-v3"});
        fields.add(new String[]{"response_format", "verbose_json"});
        fields.add(new String[]{"temperature", "0"});
        fields.add(new String[]{"timestamp_granularities[]", "word"});
        fields.add(new String[]{"timestamp_granularities[]", "segment"});
        if (!lang.isEmpty()) fields.add(new String[]{"language", lang});
        if (prev != null && !prev.isEmpty()) fields.add(new String[]{"prompt", prev});
        return groqSegs(post("groq", groqUrl + "/audio/transcriptions", "Authorization", "Bearer " + key, fields, "file", f, wait), lang);
    }

    private static List<Seg> azure(String key, String region, File f, String lang, Waiting wait) throws IOException {
        String base = azureUrl.isEmpty() ? "https://" + region + ".api.cognitive.microsoft.com" : azureUrl;
        List<String[]> fields = new ArrayList<>();
        fields.add(new String[]{"definition", "{\"locales\":[\"" + (LOCALES.containsKey(lang) ? LOCALES.get(lang) : lang) + "\"],\"profanityFilterMode\":\"None\"}"});
        return azureSegs(post("azure", base + "/speechtotext/transcriptions:transcribe?api-version=2024-11-15", "Ocp-Apim-Subscription-Key", key, fields, "audio", f, wait), lang);
    }

    private static String glue(String w, String lang) { return lang.equals("ja") || lang.equals("zh") || w.startsWith(" ") ? w : " " + w; }

    static List<Seg> groqSegs(Map<String, Object> r, String lang) {
        List<Word> words = new ArrayList<>();
        for (Object o : Json.arr(r.get("words"))) { Map<String, Object> w = Json.obj(o); words.add(new Word(Json.num(w.get("start"), 0), Json.num(w.get("end"), 0), glue(Json.str(w.get("word"), ""), lang))); }
        List<Seg> out = new ArrayList<>();
        for (Object o : Json.arr(r.get("segments"))) {
            Map<String, Object> s = Json.obj(o);
            if (Json.num(s.get("no_speech_prob"), 0) > 0.8 && Json.num(s.get("avg_logprob"), 0) < -1.0) continue;       // Whisper's "thank you for watching" in silence
            Seg g = new Seg();
            g.start = Json.num(s.get("start"), 0); g.end = Json.num(s.get("end"), 0); g.text = Json.str(s.get("text"), "");
            for (Word w : words) { double m = (w.start + w.end) / 2; if (m >= g.start - 0.05 && m < g.end + 0.05) g.words.add(w); }
            out.add(g);
        }
        if (out.isEmpty() && !Json.str(r.get("text"), "").trim().isEmpty()) {
            Seg g = new Seg();
            g.end = Json.num(r.get("duration"), 0); g.text = Json.str(r.get("text"), ""); g.words = words;
            out.add(g);
        }
        return out;
    }

    static List<Seg> azureSegs(Map<String, Object> r, String lang) {
        List<Seg> out = new ArrayList<>();
        for (Object o : Json.arr(r.get("phrases"))) {
            Map<String, Object> p = Json.obj(o);
            Seg g = new Seg();
            g.start = Json.num(p.get("offsetMilliseconds"), 0) / 1000; g.end = g.start + Json.num(p.get("durationMilliseconds"), 0) / 1000; g.text = Json.str(p.get("text"), "");
            for (Object x : Json.arr(p.get("words"))) {
                Map<String, Object> w = Json.obj(x);
                double a = Json.num(w.get("offsetMilliseconds"), 0) / 1000;
                g.words.add(new Word(a, a + Json.num(w.get("durationMilliseconds"), 0) / 1000, glue(Json.str(w.get("text"), ""), lang)));
            }
            out.add(g);
        }
        return out;
    }

    // ---------------------------------------------------------------- segments -> subtitle lines (mine_transcribe.tidy)
    private static final int LONG = 84;

    public static List<Subs.Cue> cues(List<Seg> segs) {
        List<Subs.Cue> out = new ArrayList<>();
        String last = null;
        for (Seg s : segs) {
            String text = s.text.trim().replaceAll("\\s+", " ");
            if (text.isEmpty() || text.equals(last)) continue;                // nothing, or the same line again (a loop of the model)
            last = text;
            List<Subs.Cue> c = fromWords(s.words);
            if (c.isEmpty()) out.add(new Subs.Cue(s.start, s.end, text)); else out.addAll(c);
        }
        return out;
    }

    private static List<Subs.Cue> fromWords(List<Word> all) {
        List<Word> ws = new ArrayList<>();
        for (Word w : all) if (!w.text.trim().isEmpty()) ws.add(w);
        List<Subs.Cue> out = new ArrayList<>();
        List<Word> cur = new ArrayList<>();
        for (int i = 0; i < ws.size(); i++) {
            Word w = ws.get(i);
            cur.add(w);
            while (!cur.isEmpty()) {
                String text = join(cur);
                double gap = i + 1 < ws.size() ? ws.get(i + 1).start - w.end : 99, dur = w.end - cur.get(0).start;
                boolean over = text.length() > LONG || dur > 8, ends = text.matches("(?s).*[.!?…。！？]['\")\\]»”]*");
                if (gap <= 1 && !over && !(ends && text.length() >= 14 && gap > 0.15)) break;
                int cut = -1;
                if (over) for (int k = 3; k < cur.size() - 1; k++) if (cur.get(k).text.trim().matches(".*[,;:]")) cut = k;
                if (cut < 0) { flush(cur, out); cur.clear(); break; }
                flush(cur.subList(0, cut + 1), out);                          // too long: cut at its last comma, the rest goes on
                cur = new ArrayList<>(cur.subList(cut + 1, cur.size()));
                if (gap <= 1) break;
            }
        }
        if (!cur.isEmpty()) flush(cur, out);
        for (int k = 0; k + 1 < out.size(); k++) {                            // the little rest at the end never runs into the next line
            Subs.Cue a = out.get(k), b = out.get(k + 1);
            if (a.end > b.start && b.start > a.start) out.set(k, new Subs.Cue(a.start, b.start, a.text));
        }
        return out;
    }

    private static String join(List<Word> ws) { StringBuilder sb = new StringBuilder(); for (Word w : ws) sb.append(w.text); return sb.toString().trim().replaceAll("\\s+", " "); }

    private static void flush(List<Word> ws, List<Subs.Cue> out) {
        String t = join(ws);
        if (!t.isEmpty()) out.add(new Subs.Cue(Math.max(0, ws.get(0).start - 0.05), ws.get(ws.size() - 1).end + 0.15, t));
    }

    /** The lines of two pieces that overlap: until CUT from the first, from there on from the second. */
    public static void join(List<Subs.Cue> all, List<Subs.Cue> next, double cut) {
        all.removeIf(c -> (c.start + c.end) / 2 >= cut);
        double end = all.isEmpty() ? 0 : all.get(all.size() - 1).end;
        for (Subs.Cue c : next) if ((c.start + c.end) / 2 >= cut) all.add(c.start < end && c.end > end ? new Subs.Cue(end, c.end, c.text) : c);
    }

    public static String srt(List<Subs.Cue> cues) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Subs.Cue c : cues) sb.append(++n).append('\n').append(stamp(c.start)).append(" --> ").append(stamp(Math.max(c.end, c.start + 0.3))).append('\n').append(c.text).append("\n\n");
        return sb.toString();
    }

    private static String stamp(double t) {
        long ms = Math.round(Math.max(0, t) * 1000);
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000);
    }

    // ---------------------------------------------------------------- the request
    private static final Pattern AGAIN = Pattern.compile("try again in\\s*(?:(\\d+)h)?\\s*(?:(\\d+)m(?!s))?\\s*(?:([\\d.]+)s)?");

    static int waitSecs(String header, String msg, int attempt) {
        try { if (header != null) return (int) Math.ceil(Double.parseDouble(header)) + 1; } catch (NumberFormatException ignored) { }
        Matcher m = AGAIN.matcher(msg);
        if (m.find() && (m.group(1) != null || m.group(2) != null || m.group(3) != null))
            return (int) Math.ceil((m.group(1) == null ? 0 : Integer.parseInt(m.group(1)) * 3600) + (m.group(2) == null ? 0 : Integer.parseInt(m.group(2)) * 60) + (m.group(3) == null ? 0 : Double.parseDouble(m.group(3)))) + 1;
        return 10 * (attempt + 1);
    }

    private static Map<String, Object> post(String kind, String url, String head, String value, List<String[]> fields, String fileField, File f, Waiting wait) throws IOException {
        String mark = "glossa" + Long.toString(System.nanoTime(), 36);
        ByteArrayOutputStream pre = new ByteArrayOutputStream();
        for (String[] x : fields) pre.write(("--" + mark + "\r\nContent-Disposition: form-data; name=\"" + x[0] + "\"\r\n\r\n" + x[1] + "\r\n").getBytes(StandardCharsets.UTF_8));
        boolean m4a = f.getName().endsWith(".m4a");
        pre.write(("--" + mark + "\r\nContent-Disposition: form-data; name=\"" + fileField + "\"; filename=\"sound" + (m4a ? ".m4a" : ".aac") + "\"\r\nContent-Type: " + (m4a ? "audio/mp4" : "audio/aac") + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        byte[] a = pre.toByteArray(), z = ("\r\n--" + mark + "--\r\n").getBytes(StandardCharsets.UTF_8);
        String name = kind.equals("groq") ? "Groq" : "Azure Speech";
        for (int go = 0; ; go++) {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            int code; String text, again;
            try {
                c.setRequestMethod("POST");
                c.setConnectTimeout(15000); c.setReadTimeout(600000);
                c.setDoOutput(true);
                c.setRequestProperty(head, value);
                c.setRequestProperty("User-Agent", "Glossa/1.0 (language learning app)");
                c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + mark);
                c.setFixedLengthStreamingMode(a.length + f.length() + z.length);
                try (OutputStream o = c.getOutputStream()) { o.write(a); Files.copy(f.toPath(), o); o.write(z); }
                code = c.getResponseCode();
                again = c.getHeaderField("Retry-After");
                InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                text = in == null ? "" : new String(Book.readAll(in), StandardCharsets.UTF_8);
            } catch (IOException e) {
                if (go < 3 && wait.pause(4)) continue;
                throw new IOException(name + " cannot be reached: " + e.getMessage());
            } finally { c.disconnect(); }
            Map<String, Object> j;
            try { j = Json.obj(Json.parse(text)); } catch (RuntimeException e) { j = Collections.emptyMap(); }
            if (code < 400) { if (j.isEmpty()) throw new IOException(name + " sent an answer that could not be read"); return j; }
            Map<String, Object> er = Json.obj(j.get("error"));
            String msg = !er.isEmpty() ? Json.str(er.get("message"), "") : Json.str(j.get("message"), text.length() > 200 ? text.substring(0, 200) : text);
            if (code == 429 && go < 6) {
                int s = waitSecs(again, msg, go);
                String low = msg.toLowerCase(Locale.ROOT);
                if (s <= 900 && !low.contains("per day") && !low.contains("quota") && wait.pause(s)) continue;
            }
            if (code >= 500 && go < 3 && wait.pause(5 + 10 * go)) continue;
            throw new IOException(explain(kind, code, msg));
        }
    }

    static String explain(String kind, int code, String msg) {
        String low = msg.toLowerCase(Locale.ROOT);
        if (kind.equals("groq")) {
            if (code == 401) return "Groq did not accept the key. Make a new one on console.groq.com → API Keys and put it in Settings → Transcription.";
            if (code == 429) return "Groq's free limit is reached for now. Try again later. (" + msg + ")";
            return "Groq: " + (msg.isEmpty() ? "error " + code : msg);
        }
        if ((code == 403 || code == 429) && (low.contains("quota") || low.contains("exceed"))) return "The free Azure Speech hours of this month are used up (5 hours).";
        if (code == 401 || code == 403) return "Azure Speech did not accept the key with this region. Check both in Settings → Transcription.";
        if (code == 429) return "Azure Speech got too many requests at once. Try again in a minute.";
        if (code == 404) return "Azure Speech has no transcription at this region. Check the region (like westeurope).";
        return "Azure Speech: " + (msg.isEmpty() ? "error " + code : msg);
    }
}
