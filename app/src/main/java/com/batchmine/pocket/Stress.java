package com.batchmine.pocket;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.Layout;
import android.widget.TextView;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stress marks over Russian and Bulgarian words in the Reader (24 Dec 2026), as on the PC: чита́ть. They are only drawn over the letters, so the
 * text, the cards and the places of the audiobook stay as they are. A paler mark: the word can be stressed in two ways and the likelier one is
 * shown. Also е → ё in Russian (two dots). The PC works them out (/api/reader/stressmap); they are kept here (files/stress) for reading offline.
 */
final class Stress {
    /** One mark: the letter's place in the paragraph; SURE; DOTS: ё rather than the accent. */
    static final class Mark {
        final int at; final boolean sure, dots;
        Mark(int at, boolean sure, boolean dots) { this.at = at; this.sure = sure; this.dots = dots; }
    }

    static boolean knows(String lang) { return "ru".equals(lang) || "bg".equals(lang); }

    static boolean on(String lang) { return knows(lang) && App.get().prefs().getBoolean("stress_" + lang, false); }

    static void set(String lang, boolean on) { App.get().prefs().edit().putBoolean("stress_" + lang, on).apply(); }

    private final String id, lang;
    private final Map<String, List<Mark>> marks = new ConcurrentHashMap<>();
    private volatile int chapter = -1;
    private int busy = -1, complete = -1;                  // the chapter being asked for; the one that is all here

    Stress(String id, String lang) { this.id = id; this.lang = lang; }

    /** A book was deleted: its marks go too. */
    static void forget(String id) {
        String n = id.replaceAll("[^\\w.-]", "_") + "_";
        File[] fs = App.get().dir("stress").listFiles((d, f) -> f.startsWith(n) && f.substring(n.length()).matches("\\d+\\.json"));
        if (fs != null) for (File f : fs) f.delete();
    }

    private static String key(String para) { return Integer.toHexString(para.hashCode()) + "-" + para.length(); }

    /** The marks of a paragraph (empty: none known). */
    List<Mark> of(String para) { List<Mark> m = marks.get(key(para)); return m == null ? new ArrayList<>() : m; }

    /** Gets a chapter's marks: from the phone, the rest from the PC in the background. THEN: some came. SAY: why there are none. */
    void open(int c, List<String> paras, Runnable then, java.util.function.Consumer<String> say) {
        if (!on(lang) || busy == c || complete == c) return;
        busy = c;
        App app = App.get();
        app.bg(() -> {
            String err = "";
            try {
                if (chapter != c) { marks.clear(); chapter = c; }
                File f = new File(app.dir("stress"), (id + "_" + c).replaceAll("[^\\w.-]", "_") + ".json");
                if (marks.isEmpty() && f.isFile()) try { take(Json.obj(Json.parse(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)))); }
                catch (IOException | RuntimeException e) { f.delete(); }
                if (!marks.isEmpty()) app.post(then);
                List<String> todo = new ArrayList<>();
                for (String p : paras) if (!p.trim().isEmpty() && !marks.containsKey(key(p))) todo.add(p);
                if (!todo.isEmpty()) {
                    PcLink pc = app.pc();
                    if (pc == null) throw new IOException("Link the PC first: it knows where the stress falls");
                    for (int i = 0; i < todo.size() && chapter == c; i += 40) {
                        List<String> part = todo.subList(i, Math.min(todo.size(), i + 40));
                        Map<String, Object> b = new LinkedHashMap<>();
                        b.put("lang", lang);
                        b.put("texts", new ArrayList<Object>(part));
                        Map<String, Object> r = pc.post("/api/reader/stressmap", b, 120000);
                        String no = Json.str(r.get("error"), "");
                        if (!no.isEmpty()) throw new IOException(no);
                        List<Object> ms = Json.arr(r.get("maps"));
                        for (int k = 0; k < part.size() && k < ms.size(); k++) marks.put(key(part.get(k)), places(part.get(k), Json.arr(ms.get(k))));
                        app.post(then);
                    }
                    if (chapter == c) keep(f);
                }
            } catch (IOException | RuntimeException e) { err = String.valueOf(e.getMessage()); }
            String why = err;
            app.post(() -> { if (busy == c) busy = -1; if (why.isEmpty() && chapter == c) complete = c; else if (!why.isEmpty()) say.accept(why); });
        });
    }

    /** The PC counts characters, Java counts UTF-16 units: they differ after an emoji or an old letter. */
    private static List<Mark> places(String para, List<Object> rows) {
        List<Mark> out = new ArrayList<>();
        int n = para.codePointCount(0, para.length());
        for (Object o : rows) {
            List<Object> r = Json.arr(o);
            int at = r.size() < 3 ? -1 : (int) Json.num(r.get(1), -1);
            if (at < 0 || at >= n) continue;
            out.add(new Mark(para.offsetByCodePoints(0, at), Json.num(r.get(2), 0) > 0 || Json.bool(r.get(2), false), r.size() > 3 && (Json.num(r.get(3), 0) > 0 || Json.bool(r.get(3), false))));
        }
        return out;
    }

    private void keep(File f) throws IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Map.Entry<String, List<Mark>> e : marks.entrySet()) {
            List<Object> l = new ArrayList<>();
            for (Mark x : e.getValue()) l.add((double) (x.at * 4 + (x.sure ? 1 : 0) + (x.dots ? 2 : 0)));
            m.put(e.getKey(), l);
        }
        File part = new File(f.getPath() + ".part");
        Files.write(part.toPath(), Json.write(m).getBytes(StandardCharsets.UTF_8));
        Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    private void take(Map<String, Object> m) {
        for (Map.Entry<String, Object> e : m.entrySet()) {
            List<Mark> l = new ArrayList<>();
            for (Object o : Json.arr(e.getValue())) { int v = (int) Json.num(o, 0); l.add(new Mark(v / 4, (v & 1) != 0, (v & 2) != 0)); }
            marks.put(e.getKey(), l);
        }
    }

    /** A paragraph of the Reader that draws the marks over its letters. */
    static final class Text extends TextView {
        private List<Mark> marks = new ArrayList<>();
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Rect box = new Rect();

        Text(Context c) { super(c); }

        void marks(List<Mark> m) { if (!m.isEmpty() || !marks.isEmpty()) { marks = m; invalidate(); } }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            Layout l = getLayout();
            CharSequence t = getText();
            if (marks.isEmpty() || l == null) return;
            float em = getTextSize(), left = getTotalPaddingLeft(), top = getTotalPaddingTop();
            pen.setColor(Ui.ACCENT);
            pen.setStrokeWidth(em * 0.075f);
            pen.setStrokeCap(Paint.Cap.ROUND);
            for (Mark m : marks) {
                if (m.at >= t.length()) break;
                int line = l.getLineForOffset(m.at);
                float a = l.getPrimaryHorizontal(m.at), z = m.at + 1 >= l.getLineEnd(line) ? l.getLineRight(line) : l.getPrimaryHorizontal(m.at + 1);
                String one = String.valueOf(t.charAt(m.at));
                getPaint().getTextBounds(one, 0, 1, box);                       // the top of this very letter: capitals are taller
                float x = left + (a + z) / 2, y = top + l.getLineBaseline(line) + box.top - em * 0.09f;
                pen.setAlpha(m.sure ? 255 : 120);
                if (m.dots) {
                    pen.setStyle(Paint.Style.FILL);
                    c.drawCircle(x - em * 0.1f, y - em * 0.02f, em * 0.05f, pen);
                    c.drawCircle(x + em * 0.1f, y - em * 0.02f, em * 0.05f, pen);
                } else c.drawLine(x - em * 0.035f, y, x + em * 0.07f, y - em * 0.13f, pen);
            }
        }
    }
}
