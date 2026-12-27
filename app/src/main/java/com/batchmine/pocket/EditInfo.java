package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.InputType;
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
import com.batchmine.pocket.core.Meta;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Editing what is known about a book or a series (25 Dec 2026): cover, title and author at the top, then stars, status, level and tags to tap, the
 *  description, and the rest folded away. It starts with what the PC knows, and the empty fields can be filled in from the internet or by the PC's AI. */
final class EditInfo {
    private EditInfo() { }

    private static final String[] STATUS = {"want", "now", "done", "dropped"};

    /** What is edited. */
    static final class Of {
        final boolean book;
        final String key, lang;                        // the key of its details here ("pbook:<id>", "pseries:<show>")
        String title = "", first = "", pckey = "";     // its name now, the name it came with, its key on the PC
        Map<String, Object> pc = new LinkedHashMap<>();        // what the PC knows of it (used while nothing was changed here)
        CoverPick.Of cover;
        List<String> pics = new ArrayList<>();         // the pictures it has when you chose none (as PcPics names them)
        String hints = "";                             // for the AI
        /** Told the new name when it was changed. */
        java.util.function.Consumer<String> rename = t -> { };

        Of(boolean book, String key, String lang) { this.book = book; this.key = key; this.lang = lang; }
    }

    /** The details of a thing: those here, else the PC's. */
    static Map<String, Object> known(Of of) {
        Map<String, Object> m = Details.get(of.key);
        if (m.isEmpty() && !of.pc.isEmpty()) { m = new LinkedHashMap<>(of.pc); m.remove("t"); }
        else if (!of.pc.isEmpty()) Meta.takeNewer(m, new LinkedHashMap<>(of.pc));        // changed on the PC since the last sync
        if (!of.pckey.isEmpty() && m.get("pckey") == null) m.put("pckey", of.pckey);
        return m;
    }

    /** Changes some fields at once (the stars on the page, a status). */
    static void put(Of of, Map<String, Object> fields) {
        Map<String, Object> m = known(of);
        Meta.update(m, fields, System.currentTimeMillis());
        Details.put(of.key, m);
    }

    // ---------------------------------------------------------------- the page
    static void show(Activity a, Of of, Runnable changed) { new Page(a, of, changed); }

    private static final class Page {
        private final Activity a;
        private final Of of;
        private final Runnable changed;
        private final LinearLayout l;
        private final Map<String, EditText> in = new LinkedHashMap<>();
        private final EditText title, addTag;
        private final FrameLayout cover;
        private final Flow tagBox;
        private final List<String> tags = new ArrayList<>(), offer = new ArrayList<>();
        private final String before;
        private String status, level;
        private int stars;
        private final LinearLayout starBox, statusBox, levelBox;
        private boolean saved;
        private Dialog d;

        Page(Activity a, Of of, Runnable changed) {
            this.a = a; this.of = of; this.changed = changed;
            Map<String, Object> m = known(of);
            status = Json.str(m.get("status"), "");
            level = Json.str(m.get("level"), "");
            stars = (int) Json.num(m.get("rating"), 0);
            tags.addAll(Meta.list(m, "tags"));
            l = Ui.col(a);
            l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 24));

            LinearLayout top = Kit.bigText(a) ? Ui.col(a) : Ui.row(a);
            top.setGravity(Gravity.TOP);
            cover = new FrameLayout(a);
            top.addView(cover, new LinearLayout.LayoutParams(Ui.dp(a, 108), Ui.dp(a, 162)));
            LinearLayout t = Ui.col(a);
            boolean side = top.getOrientation() == LinearLayout.HORIZONTAL;
            t.setPadding(side ? Ui.dp(a, 14) : 0, 0, 0, 0);
            title = field(of.title, of.book ? "Title" : "Name", false);
            label(t, of.book ? "Title" : "Name");
            title.setSingleLine(false);
            title.setMaxLines(3);
            t.addView(title);
            put(t, m, "creator", of.book ? "Author" : "Made by", false);
            top.addView(t, side ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            Ui.add(l, top, 14);
            drawCover();

            Flow fillIn = new Flow(a, 8);
            fillIn.addView(Kit.iconChip(a, R.drawable.ic_mn_search, "Find it on the internet", "Find its details and cover on the internet", true, v -> find()));
            if (App.get().pc() != null) fillIn.addView(Kit.iconChip(a, R.drawable.ic_q_ask, "Ask the PC's AI", "Let the AI of the PC fill in what is empty", false, v -> ai()));
            Ui.add(l, fillIn, 6);

            head("Your stars");
            starBox = Ui.row(a);
            l.addView(starBox);
            drawStars();
            head("Status");
            statusBox = Ui.col(a);
            l.addView(statusBox);
            drawStatus();
            head("Level");
            levelBox = Ui.col(a);
            l.addView(levelBox);
            drawLevel();

            head("Tags");
            tagBox = new Flow(a, 8);
            l.addView(tagBox);
            addTag = field("", "Add a tag", false);
            addTag.setImeOptions(EditorInfo.IME_ACTION_DONE);
            addTag.setContentDescription("Add a tag");
            addTag.setOnEditorActionListener((v, id, e) -> { tag(); return true; });
            LinearLayout ar = Ui.row(a);
            ar.setGravity(Gravity.CENTER_VERTICAL);
            ar.addView(addTag, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(Ui.dp(a, 44), Ui.dp(a, 44));
            ap.leftMargin = Ui.dp(a, 8);
            ar.addView(Kit.iconButton(a, R.drawable.ic_q_add, "Add this tag", false, v -> tag()), ap);
            LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            arp.topMargin = Ui.dp(a, 8);
            l.addView(ar, arp);
            List<String> same = new ArrayList<>();
            for (String k : Details.all().keySet()) if (k.startsWith(of.book ? "pbook:" : "pseries:")) same.add(k);
            offer.addAll(Details.tagsUsed(same));
            drawTags();

            head("What it is about");
            EditText desc = field(Json.str(m.get("desc"), ""), "A few sentences", true);
            in.put("desc", desc);
            l.addView(desc);

            LinearLayout more = Ui.col(a);
            put(more, m, "aired", of.book ? "Published" : "Shown in", false);
            put(more, m, "orig", "Original title", false);
            put(more, m, "original_lang", "Original language", false);
            put(more, m, "country", "Country", false);
            put(more, m, "episodes", of.book ? "Pages" : "Episodes", false);
            put(more, m, "notes", "Your notes", true);
            int n = 0;
            for (String k : new String[]{"aired", "orig", "original_lang", "country", "episodes", "notes"}) if (!Json.str(m.get(k), "").isEmpty()) n++;
            LinearLayout fold = Ui.row(a);
            fold.setGravity(Gravity.CENTER_VERTICAL);
            fold.setMinimumHeight(Ui.dp(a, 52));
            TextView ft = Ui.text(a, "Year, original title, country, notes" + (n > 0 ? "  (" + n + ")" : ""), 15, Ui.TEXT);
            ft.setTypeface(Ui.medium());
            fold.addView(ft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ImageView ch = Ui.icon(a, R.drawable.ic_mn_expand, 20, Ui.DIM);
            fold.addView(ch, new LinearLayout.LayoutParams(Ui.dp(a, 20), Ui.dp(a, 20)));
            fold.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 12)));
            fold.setContentDescription("More fields");
            more.setVisibility(View.GONE);
            fold.setOnClickListener(v -> { boolean o = more.getVisibility() != View.VISIBLE; more.setVisibility(o ? View.VISIBLE : View.GONE); ch.setRotation(o ? 180 : 0); });
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            fp.topMargin = Ui.dp(a, 10);
            l.addView(fold, fp);
            l.addView(more);
            before = now();

            LinearLayout whole = Ui.col(a);
            whole.addView(Ui.scroll(a, l), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            LinearLayout foot = Ui.col(a);
            foot.setPadding(Ui.dp(a, 16), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 12));
            foot.addView(Ui.primary(a, "Save", v -> { save(); Ui.dismiss(d); }));
            whole.addView(foot);
            d = Ui.sheet(a, of.book ? "Edit the book" : "Edit the series", whole, true);
            if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            d.setOnDismissListener(x -> { if (!saved && !now().equals(before) && !Ui.gone(a)) Snack.show(a, "Your changes were not saved", "Save them", this::save, null, null); });
        }

        private void head(String s) {
            TextView t = Ui.text(a, s, 15, Ui.TEXT);
            t.setTypeface(Ui.bold());
            t.setPadding(0, Ui.dp(a, 18), 0, Ui.dp(a, 8));
            l.addView(t);
        }

        private void label(LinearLayout to, String s) {
            TextView t = Ui.text(a, s, 12.5f, Ui.DIM);
            t.setPadding(Ui.dp(a, 2), to.getChildCount() == 0 ? 0 : Ui.dp(a, 10), 0, Ui.dp(a, 4));
            to.addView(t);
        }

        private EditText field(String v, String hint, boolean multi) {
            EditText e = Ui.input(a, v, hint);
            e.setContentDescription(hint);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | (multi ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
            e.setSingleLine(!multi);
            if (multi) { e.setMinLines(3); e.setGravity(Gravity.TOP); }
            return e;
        }

        private void put(LinearLayout to, Map<String, Object> m, String key, String name, boolean multi) {
            label(to, name);
            EditText e = field(Json.str(m.get(key), ""), name, multi);
            in.put(key, e);
            to.addView(e);
        }

        // ------------------------------------------------ the parts that are drawn again
        private void drawCover() {
            cover.removeAllViews();
            View pic;
            if (of.book) pic = Covers.of(a, of.key.substring(of.key.indexOf(':') + 1), title.getText().toString(), "", 108, 162);
            else {
                FrameLayout f = Thumbs.frame(a, of.title, 0f);
                List<String> w = new ArrayList<>();
                w.add("own:" + of.cover.own);
                w.addAll(of.pics);
                PcPics.into((ImageView) f.getChildAt(1), w.toArray(new String[0]));
                pic = f;
            }
            cover.addView(pic, new FrameLayout.LayoutParams(-1, -1));
            TextView t = Ui.text(a, "Change cover", 12, 0xFFFFFFFF);
            t.setTypeface(Ui.medium());
            t.setGravity(Gravity.CENTER);
            t.setBackgroundColor(0xB3000000);
            t.setPadding(0, Ui.dp(a, 7), 0, Ui.dp(a, 8));
            cover.addView(t, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
            cover.setBackground(Ui.round(Ui.CARD, Ui.dp(a, 10)));
            cover.setClipToOutline(true);
            cover.setContentDescription("Change the cover");
            cover.setOnClickListener(v -> CoverPick.show(a, of.cover, () -> { drawCover(); changed.run(); }));
        }

        private void drawStars() {
            starBox.removeAllViews();
            starBox.addView(stars(a, stars, 34, n -> { stars = n; drawStars(); }));
        }

        private void drawStatus() {
            statusBox.removeAllViews();
            String[] names = {of.book ? "Want to read" : "Want to watch", of.book ? "Reading" : "Watching", "Finished", "Dropped"};
            statusBox.addView(Kit.chips(a, names, Arrays.asList(STATUS).indexOf(status), i -> { status = STATUS[i].equals(status) ? "" : STATUS[i]; drawStatus(); }));
        }

        private void drawLevel() {
            levelBox.removeAllViews();
            String[] ls = Arrays.copyOfRange(Meta.LEVELS, 1, Meta.LEVELS.length);
            levelBox.addView(Kit.chips(a, ls, Arrays.asList(ls).indexOf(level), i -> { level = ls[i].equals(level) ? "" : ls[i]; drawLevel(); }));
        }

        private void tag() {
            for (String t : Meta.tags(addTag.getText().toString())) if (!tags.contains(t)) tags.add(t);
            addTag.setText("");
            drawTags();
        }

        private void drawTags() {
            tagBox.removeAllViews();
            for (String t : tags) {
                LinearLayout c = Ui.row(a);
                c.setGravity(Gravity.CENTER_VERTICAL);
                c.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 8), 0);
                c.setMinimumHeight(Ui.dp(a, 34));
                c.setBackground(Ui.press(Ui.tonal(), 0, Ui.dp(a, 9)));
                TextView n = Ui.text(a, t, 14, Ui.onTonal());
                n.setTypeface(Ui.medium());
                c.addView(n);
                LinearLayout.LayoutParams xp = new LinearLayout.LayoutParams(Ui.dp(a, 16), Ui.dp(a, 16));
                xp.leftMargin = Ui.dp(a, 6);
                c.addView(Ui.icon(a, R.drawable.ic_pl_close, 16, Ui.onTonal()), xp);
                c.setContentDescription("Take off the tag " + t);
                c.setOnClickListener(v -> { tags.remove(t); if (!offer.contains(t)) offer.add(0, t); drawTags(); });
                tagBox.addView(c);
            }
            int n = 0;
            for (String t : offer) {
                if (tags.contains(t) || n++ >= 10) continue;
                TextView c = Kit.chip(a, "+  " + t, false, v -> { tags.add(t); drawTags(); });
                c.setContentDescription("Add the tag " + t);
                tagBox.addView(c);
            }
        }

        // ------------------------------------------------ filling in
        /** From the internet: what is empty is filled in, what you wrote stays. */
        private void find() {
            CoverPick.Of q = new CoverPick.Of(of.book, of.cover.own, title.getText().toString().trim(), of.book ? in.get("creator").getText().toString().trim() : "", of.lang);
            Dialog[] s = new Dialog[1];
            s[0] = CoverPick.results(a, q, "Which one is it?", false, h -> { Ui.dismiss(s[0]); take(h); });
        }

        private void take(Found.Hit h) {
            int n = 0;
            String[][] v = {{"creator", h.who}, {"aired", h.year}, {"desc", h.desc}, {"country", h.country}, {"original_lang", h.lang}, {"orig", h.orig}};
            for (String[] x : v) {
                EditText e = in.get(x[0]);
                if (x[1].isEmpty() || e.getText().length() > 0) continue;
                e.setText(x[1]);
                n++;
            }
            for (String t : h.tags) if (!tags.contains(t) && !offer.contains(t)) offer.add(0, t);
            drawTags();
            int filled = n;
            boolean own = of.book ? Covers.file(of.key.substring(of.key.indexOf(':') + 1)).length() > 200 : OwnCover.has(of.cover.own);
            if (h.big.isEmpty()) { Ui.toast(a, says(filled)); return; }
            App.get().bg(() -> {
                Bitmap b = null;
                for (String u : new String[]{h.big, h.small}) if (b == null && !u.isEmpty()) try { byte[] x = CoverPick.web.get(u); b = BitmapFactory.decodeByteArray(x, 0, x.length); } catch (IOException | RuntimeException ignored) { /* the small one then */ }
                Bitmap got = b;
                App.get().post(() -> {
                    if (Ui.gone(a)) return;
                    if (got == null) { Ui.toast(a, says(filled)); return; }
                    if (own) { Snack.show(a, says(filled), "Use its cover too", () -> CoverPick.set(a, of.cover, got, () -> { drawCover(); changed.run(); }), null, null); return; }
                    CoverPick.set(a, of.cover, got, () -> { drawCover(); changed.run(); });
                });
            });
        }

        private String says(int n) { return n == 0 ? "Nothing was empty, so nothing was changed" : "Filled in " + n + (n == 1 ? " field" : " fields") + ". Save to keep it."; }

        private void ai() {
            save();
            saved = false;
            Details.askAi(a, of.key, title.getText().toString().trim(), of.hints, false, msg -> {
                Ui.toast(a, msg);
                changed.run();
                if (d.isShowing()) { d.setOnDismissListener(null); Ui.dismiss(d); of.title = title.getText().toString().trim(); show(a, of, changed); }
            });
        }

        // ------------------------------------------------ keeping
        private String now() {
            StringBuilder s = new StringBuilder(title.getText()).append('|').append(stars).append(status).append('|').append(level).append(tags);
            for (EditText e : in.values()) s.append('|').append(e.getText());
            return s.append('|').append(addTag.getText()).toString();
        }

        private void save() {
            tag();
            Map<String, Object> f = new LinkedHashMap<>();
            for (Map.Entry<String, EditText> e : in.entrySet()) f.put(e.getKey(), e.getValue().getText().toString());
            f.put("tags", new ArrayList<>(tags));
            f.put("rating", stars);
            f.put("status", status);
            f.put("level", level);
            EditInfo.put(of, f);
            String t = title.getText().toString().trim().replaceAll("\\s+", " ");
            if (!t.equals(of.title)) of.rename.accept(t.equals(of.first) ? "" : t);
            saved = true;
            changed.run();
        }
    }

    /** Five stars to tap; the one that is lit last takes them away again. */
    static View stars(Activity a, int now, int dp, java.util.function.IntConsumer then) {
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 1; i <= 5; i++) {
            final int k = i;
            ImageView v = Ui.icon(a, i <= now ? R.drawable.ic_pl_star : R.drawable.ic_pl_star_o, dp, i <= now ? 0xFFF0B429 : Ui.mix(Ui.BG, Ui.TEXT, 0.45f));
            int p = Ui.dp(a, 5);
            v.setPadding(p, p, p, p);
            v.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 99)));
            v.setContentDescription(k + (k == 1 ? " star" : " stars") + (k == now ? ", yours now" : ""));
            v.setOnClickListener(x -> { Buzz.tick(x); then.accept(k == now ? 0 : k); });
            r.addView(v, new LinearLayout.LayoutParams(Ui.dp(a, dp + 10), Ui.dp(a, dp + 10)));
        }
        return r;
    }
}
