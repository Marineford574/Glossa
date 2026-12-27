package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Found;
import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Changing the cover of a book or a series (25 Dec 2026): a picture of the phone, a photo, one from the internet, a moment of an episode, or a drawn
 *  one in a colour you like. The new one can be taken back at once. */
final class CoverPick {
    private CoverPick() { }

    /** The internet, replaceable in tests. */
    interface Web { byte[] get(String url) throws IOException; }
    static Web web = url -> WebRead.get(url, "application/json, image/*, */*").raw;

    /** What the cover belongs to. */
    static final class Of {
        final boolean book;
        final String own, who, lang;
        String title;
        /** The PC's key of a series ("series:<folder>"): its cover can be changed there too. "" = none. */
        String pc = "";
        /** Videos of the phone to take a moment from, or ids of the PC's ("poster:<id>" pictures). */
        List<String> frames = new ArrayList<>();

        Of(boolean book, String own, String title, String who, String lang) { this.book = book; this.own = own; this.title = title; this.who = who; this.lang = lang; }
    }

    private static final String[] COLOURS = {"#7a3b3b", "#8a5a2b", "#6b6a2f", "#3f6b45", "#2f6b69", "#33587f", "#4a4a86", "#6e4080", "#7d3a5e", "#4a4d55"};

    static void show(Activity a, Of of, Runnable changed) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        Dialog[] d = new Dialog[1];
        Consumer<Bitmap> take = b -> { Ui.dismiss(d[0]); set(a, of, b, changed); };
        List<View> ways = new ArrayList<>();
        ways.add(Kit.tool(a, R.drawable.ic_mn_search, "From the internet", null, null, v -> search(a, of, take)));
        ways.add(Kit.tool(a, R.drawable.ic_mn_picture, "Your pictures", null, null, v -> PhotoPick.ask(a, false, take)));
        ways.add(Kit.tool(a, R.drawable.ic_mn_camera, "Take a photo", null, null, v -> PhotoPick.ask(a, true, take)));
        Kit.add(l, Kit.tools(a, 3, ways));
        if (!of.frames.isEmpty()) {
            Ui.add(l, Kit.sectionHead(a, "A picture of an episode", null, null), 6);
            LinearLayout r = Ui.row(a);
            for (String f : of.frames.subList(0, Math.min(12, of.frames.size()))) {
                FrameLayout pic = Thumbs.frame(a, of.title, 0f);
                PcPics.into((ImageView) pic.getChildAt(1), f);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(a, 128), Ui.dp(a, 72));
                p.rightMargin = Ui.dp(a, 8);
                pic.setContentDescription("Take this picture");
                pic.setOnClickListener(v -> {
                    App.get().bg(() -> {
                        Bitmap b = PcPics.now(f);
                        App.get().post(() -> { if (b == null) Ui.toast(a, "This picture is not here yet"); else take.accept(b); });
                    });
                });
                r.addView(pic, p);
            }
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(r);
            Kit.add(l, hs);
        }
        if (of.book) {
            Ui.add(l, Kit.sectionHead(a, "A drawn cover", null, null), 6);
            LinearLayout r = Ui.row(a);
            List<String> cs = new ArrayList<>(java.util.Arrays.asList(COLOURS));
            for (String c : cs) {
                Covers.Cover k = new Covers.Cover(a, of.title, of.who, false, Color.parseColor(c));
                boolean on = c.equals(OwnCover.colour(of.own));
                k.setContentDescription("Drawn cover " + (cs.indexOf(c) + 1) + (on ? ", in use" : ""));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(a, 72), Ui.dp(a, 108));
                p.rightMargin = Ui.dp(a, 10);
                k.setOnClickListener(v -> {
                    Runnable undo = OwnCover.undo(of.own);
                    OwnCover.clear(of.own);
                    OwnCover.colour(of.own, c);
                    Ui.dismiss(d[0]);
                    done(a, undo, changed);
                });
                r.addView(k, p);
            }
            android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
            hs.setHorizontalScrollBarEnabled(false);
            hs.addView(r);
            Kit.add(l, hs);
        }
        if (!of.pc.isEmpty()) {
            LinearLayout g = Ui.group(a);
            Ui.switchRow(g, "Change it on the PC too", "The new picture is sent to the series there", toPc(), (b, on) -> App.get().prefs().edit().putBoolean("cover_to_pc", on).apply());
            Kit.add(l, g);
        }
        if (OwnCover.has(of.own) || !OwnCover.colour(of.own).isEmpty()) l.addView(Ui.button(a, of.book ? "Back to the book's own cover" : "Back to the first picture", v -> {
            Runnable undo = OwnCover.undo(of.own);
            OwnCover.clear(of.own);
            Ui.dismiss(d[0]);
            done(a, undo, changed);
        }));
        d[0] = Ui.sheet(a, "Change the cover", Ui.scroll(a, l), false);
    }

    private static boolean toPc() { return App.get().prefs().getBoolean("cover_to_pc", true); }

    /** B becomes the cover. */
    static void set(Activity a, Of of, Bitmap b, Runnable changed) {
        App app = App.get();
        app.bg(() -> {
            Runnable undo = OwnCover.undo(of.own);
            try { OwnCover.set(of.own, b); }
            catch (IOException e) { app.post(() -> Ui.toast(a, "The cover could not be kept: " + e.getMessage())); return; }
            app.post(() -> done(a, undo, changed));
            PcLink pc = app.pc();
            if (of.pc.isEmpty() || pc == null || !toPc()) return;
            try {
                Map<String, Object> m = new LinkedHashMap<>();
                boolean tall = b.getHeight() >= b.getWidth();
                m.put("key", of.pc + (tall ? "#v" : ""));
                m.put("data", "data:image/jpeg;base64," + android.util.Base64.encodeToString(java.nio.file.Files.readAllBytes(OwnCover.file(of.own).toPath()), android.util.Base64.NO_WRAP));
                pc.post("/api/collection/cover", m, 60000);
            } catch (IOException | RuntimeException e) { app.post(() -> Ui.toast(a, "Changed here. The PC did not take it: " + MainActivity.explain(e))); }
        });
    }

    private static void done(Activity a, Runnable undo, Runnable changed) {
        changed.run();
        Snack.show(a, "New cover", undo == null ? null : "Undo", () -> { undo.run(); changed.run(); }, null, null);
    }

    // ---------------------------------------------------------------- the internet
    static List<Found.Hit> look(Of of, String q, boolean pictures) {
        List<Found.Hit> out = new ArrayList<>();
        PcLink pc = App.get().pc();
        IOException[] err = new IOException[1];
        java.util.function.BiConsumer<String, java.util.function.Function<Object, List<Found.Hit>>> ask = (url, read) -> {
            try { out.addAll(read.apply(Json.parse(new String(web.get(url), StandardCharsets.UTF_8)))); } catch (IOException e) { err[0] = e; } catch (RuntimeException ignored) { /* an answer that is none */ }
        };
        if (of.book) {
            ask.accept(Found.appleUrl(q, of.lang), o -> Found.apple(Json.obj(o)));
            ask.accept(Found.openLibraryUrl(q, of.lang), o -> Found.openLibrary(Json.obj(o)));
        } else {
            ask.accept(Found.tvmazeUrl(q), Found::tvmaze);
            if (pictures && pc != null) for (String src : of.lang.equals("ja") ? new String[]{"anilist", "tmdb"} : new String[]{"tmdb"}) try {
                Map<String, Object> b = new LinkedHashMap<>();
                b.put("q", q); b.put("source", src); b.put("shape", "tall"); b.put("lang", of.lang);
                out.addAll(Found.pc(pc.post("/api/images/search", b, 45000)));
            } catch (IOException | RuntimeException ignored) { /* the PC is off, or has no key for it */ }
        }
        if (pictures) out.removeIf(h -> h.big.isEmpty());
        if (out.isEmpty() && err[0] != null) { Found.Hit h = new Found.Hit(); h.desc = WebRead.why(err[0]); out.add(h); }
        return out;
    }

    /** The search for a cover. */
    private static void search(Activity a, Of of, Consumer<Bitmap> take) {
        Dialog[] d = new Dialog[1];
        d[0] = results(a, of, "Cover from the internet", true, h -> {
            Ui.toast(a, "Getting the picture…");
            App.get().bg(() -> {
                Bitmap b = null;
                for (String u : new String[]{h.big, h.small}) if (b == null && !u.isEmpty()) try { byte[] x = web.get(u); b = BitmapFactory.decodeByteArray(x, 0, x.length); } catch (IOException | RuntimeException ignored) { /* the small one then */ }
                Bitmap got = b;
                App.get().post(() -> { if (got == null) { Ui.toast(a, "This picture could not be loaded"); return; } Ui.dismiss(d[0]); take.accept(got); });
            });
        });
    }

    /** A sheet that searches: the field, filled in with the title, and what was found; a tap on one goes to THEN. PICTURES: as covers, else as rows. */
    static Dialog results(Activity a, Of of, String title, boolean pictures, Consumer<Found.Hit> then) {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        LinearLayout res = Ui.col(a);
        int[] turn = {0};
        Consumer<String> go = q -> {
            int me = ++turn[0];
            res.removeAllViews();
            res.addView(Ui.hint(a, "Looking…"));
            App.get().bg(() -> {
                List<Found.Hit> hs = look(of, q, pictures);
                App.get().post(() -> { if (me == turn[0]) fill(a, res, hs, pictures, then); });
            });
        };
        EditText in = Ui.input(a, of.title + (of.book && !of.who.isEmpty() ? " " + of.who : ""), of.book ? "Title and author" : "Name of the series");
        in.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        in.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        in.setSingleLine(true);
        in.setContentDescription("What to look for");
        in.setOnEditorActionListener((v, id, e) -> { go.accept(in.getText().toString().trim()); return true; });
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(in, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48));
        bp.leftMargin = Ui.dp(a, 8);
        r.addView(Kit.iconButton(a, R.drawable.ic_mn_search, "Look for it", true, v -> go.accept(in.getText().toString().trim())), bp);
        Ui.add(l, r, 12);
        l.addView(res);
        Dialog d = Ui.sheet(a, title, Ui.scroll(a, l), true);
        go.accept(in.getText().toString().trim());
        return d;
    }

    private static void fill(Activity a, LinearLayout res, List<Found.Hit> hs, boolean pictures, Consumer<Found.Hit> then) {
        res.removeAllViews();
        if (hs.isEmpty()) { res.addView(Ui.hint(a, "Nothing found. Try only the title, or the title in another language.")); return; }
        if (hs.size() == 1 && hs.get(0).title.isEmpty() && hs.get(0).big.isEmpty()) { res.addView(Ui.hint(a, hs.get(0).desc)); return; }
        List<View> cells = new ArrayList<>();
        for (Found.Hit h : hs) {
            String line = String.join(" · ", new ArrayList<String>() {{ if (!h.who.isEmpty()) add(h.who); if (!h.year.isEmpty()) add(h.year); }});
            Covers.Cover pic = new Covers.Cover(a, h.title, h.who, pictures, Covers.hue(h.title));
            if (!h.small.isEmpty()) WebPic.into(pic, h.small);
            if (pictures) {
                LinearLayout c = Ui.col(a);
                c.addView(pic, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView t = Ui.text(a, h.title, 12.5f, Ui.TEXT);
                t.setMaxLines(2);
                t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                t.setPadding(0, Ui.dp(a, 6), 0, 0);
                c.addView(t);
                TextView s = Ui.text(a, h.from, 11.5f, Ui.DIM);
                Ui.oneLine(s);
                s.setEllipsize(android.text.TextUtils.TruncateAt.END);
                c.addView(s);
                c.setContentDescription("Cover: " + h.title + ", from " + h.from);
                c.setOnClickListener(v -> then.accept(h));
                cells.add(c);
            } else {
                pic.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(a, 52), Ui.dp(a, 78)));
                LinearLayout row = Kit.pictureRow(a, pic, h.title, (line.isEmpty() ? "" : line + " · ") + h.from + (h.desc.isEmpty() ? "" : "\n" + h.desc.replaceAll("\\s+", " ")), null, v -> then.accept(h), null);
                row.setContentDescription(h.title + (line.isEmpty() ? "" : ", " + line) + ", from " + h.from);
                Ui.add(res, row, 8);
            }
        }
        if (pictures) res.addView(Kit.grid(a, cells, Kit.bigText(a) ? 2 : a.getResources().getConfiguration().screenWidthDp >= 600 ? 5 : 3, 14));
    }

    /** Small pictures of the internet, for the length of a search. */
    private static final class WebPic {
        private static final android.util.LruCache<String, Bitmap> MEM = new android.util.LruCache<>(80);
        private static final java.util.concurrent.ExecutorService WORK = java.util.concurrent.Executors.newFixedThreadPool(4);       // (a slow site must not hold up the look-ups)

        static void into(Covers.Cover v, String url) {
            Bitmap b = MEM.get(url);
            if (b != null) { v.show(b); return; }
            WORK.execute(() -> {
                try {
                    byte[] x = web.get(url);
                    Bitmap got = BitmapFactory.decodeByteArray(x, 0, x.length);
                    if (got == null) return;
                    MEM.put(url, got);
                    App.get().post(() -> v.show(got));
                } catch (IOException | RuntimeException ignored) { /* the drawn one stays */ }
            });
        }
    }
}
