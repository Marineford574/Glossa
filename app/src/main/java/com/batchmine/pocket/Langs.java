package com.batchmine.pocket;

import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Lang;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Going from one language to another (25 Dec 2026): the button with flag and name in the top bar, and the sheet it opens. The sheet has the languages
 *  you use as cards, with the words you know and what you are in the middle of; the others are folded away under them. The button can also be swiped
 *  sideways (the next one) and held (the one you had before). */
final class Langs {
    private Langs() { }

    /** The languages in use, always in the same order, so that a swipe goes round all of them and each card keeps its place. */
    static List<String> mine() {
        List<String> l = App.get().usedLangs();
        List<String> all = Lang.LEARN;
        l.sort((a, b) -> {
            int x = all.indexOf(a), y = all.indexOf(b);
            return x != y ? Integer.compare(x < 0 ? 99 : x, y < 0 ? 99 : y) : a.compareTo(b);
        });
        return l;
    }

    /** The language DIR places on from the one now. */
    static String step(int dir) {
        List<String> l = mine();
        if (l.size() < 2) l = Lang.LEARN;
        int at = l.indexOf(App.get().lang());
        return l.get(Math.floorMod((at < 0 ? 0 : at) + dir, l.size()));
    }

    /** The one you had before this ("" = none yet). */
    static String before() { return App.get().prefs().getString("lang_before", ""); }

    /** The button of the top bar. TO is told the language to go to; OPEN shows the sheet. */
    static final class Button extends LinearLayout {
        private final View flag;
        private final TextView name;
        private final boolean narrow, tiny;
        private final Consumer<String> to;
        private float x0 = -1;
        private boolean slid;

        Button(Context c, Consumer<String> to, Runnable open) {
            super(c);
            this.to = to;
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(Ui.dp(c, 7), 0, Ui.dp(c, 8), 0);
            setBackground(Ui.press(Ui.mix(Ui.BG, Ui.TEXT, 0.07f), 0, Ui.dp(c, 99)));
            android.content.res.Configuration f = c.getResources().getConfiguration();
            narrow = f.screenWidthDp / Math.max(1f, f.fontScale) < 380;
            tiny = f.screenWidthDp / Math.max(1f, f.fontScale) < 300;                                   // very large letters: the flag alone
            flag = Flag.view(c, App.get().lang(), 24);
            addView(flag, new LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24)));
            name = Ui.text(c, "", 14, Ui.TEXT);
            name.setTypeface(Ui.medium());
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setMaxWidth(Ui.dp(c, 104));
            name.setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 2), 0);
            addView(name);
            if (tiny) name.setVisibility(GONE);
            ImageView v = Ui.icon(c, R.drawable.ic_mn_expand, 16, Ui.DIM);
            addView(v, new LayoutParams(Ui.dp(c, 16), Ui.dp(c, 16)));
            setOnClickListener(x -> open.run());
            setOnLongClickListener(x -> {
                String b = before();
                if (b.isEmpty() || b.equals(App.get().lang())) return false;
                to.accept(b);
                return true;
            });
            paint();
        }

        void paint() {
            String l = App.get().lang(), n = Lang.name(l);
            flag.setBackground(new Flag(l));
            name.setText(narrow ? l.toUpperCase(Locale.ROOT) : n);
            setContentDescription("Language: " + n);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0 = e.getRawX(); slid = false; }
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE && !slid && Math.abs(e.getRawX() - x0) > ViewConfiguration.get(getContext()).getScaledTouchSlop() * 2) {
                slid = true;
                MotionEvent c = MotionEvent.obtain(e);
                c.setAction(MotionEvent.ACTION_CANCEL);                           // no tap and no hold any more
                super.onTouchEvent(c);
                c.recycle();
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            if (!slid) return super.onTouchEvent(e);
            float dx = e.getRawX() - x0;
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) name.setTranslationX(Math.max(-Ui.dp(getContext(), 14), Math.min(Ui.dp(getContext(), 14), dx / 3)));
            else {
                name.animate().translationX(0).setDuration(120).start();
                if (e.getActionMasked() == MotionEvent.ACTION_UP && Math.abs(dx) > Ui.dp(getContext(), 24)) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                    to.accept(step(dx < 0 ? 1 : -1));
                }
            }
            return true;
        }
    }

    /** What stands under a language's name: "5,120 known words", and the book or video begun last. */
    private static String[] says(String lang) {
        App app = App.get();
        SharedPreferences sp = app.prefs();
        int known = app.store(lang).knownCount();
        String words = known == 0 ? "No known words yet" : String.format(Locale.getDefault(), "%,d", known) + (known == 1 ? " known word" : " known words");
        long last = 0;
        String now = "";
        for (MainActivity.BookInfo b : MainActivity.bookList(lang)) {
            long t = sp.getLong("rt_" + b.id, 0);
            float f = sp.getFloat("rf_" + b.id, 0);
            if (!lang.equals(b.lang) || t <= last || f >= 0.98f) continue;
            last = t;
            now = b.title + (f > 0.005f ? ", " + Math.round(f * 100) + "%" : "");
        }
        for (File f : Vids.all()) {
            long t = sp.getLong("vpost_" + f.getName(), 0);
            if (t <= last || !lang.equals(sp.getString("vlang_" + f.getName(), ""))) continue;
            last = t;
            now = MainActivity.titleOf(f);
        }
        return new String[]{words, now};
    }

    /** The sheet: your languages, then the others. */
    static Dialog sheet(Context c, java.util.Collection<String> also, Consumer<String> then) {
        App app = App.get();
        List<String> mine = mine();
        LinearLayout page = Ui.col(c);
        page.setPadding(Ui.dp(c, 14), Ui.dp(c, 2), Ui.dp(c, 14), Ui.dp(c, 20));
        Dialog[] d = new Dialog[1];
        Consumer<String> go = l -> { Ui.dismiss(d[0]); if (!l.equals(app.lang())) then.accept(l); };
        TextView[][] lines = new TextView[mine.size()][];
        for (int i = 0; i < mine.size(); i++) {
            String l = mine.get(i);
            boolean on = l.equals(app.lang());
            LinearLayout r = Ui.row(c);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12));
            r.setBackground(Ui.press(on ? Ui.tonal() : Ui.CARD, 0, Ui.dp(c, 18)));
            r.addView(Flag.view(c, l, 44), new LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)));
            LinearLayout tx = Ui.col(c);
            tx.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 8), 0);
            TextView n = Ui.text(c, Lang.name(l), 17, on ? Ui.onTonal() : Ui.TEXT);
            n.setTypeface(Ui.bold());
            tx.addView(n);
            TextView w = Ui.text(c, Lang.own(l), 13, Ui.mix(Ui.DIM, Ui.TEXT, on ? 0.35f : 0f));
            w.setPadding(0, Ui.dp(c, 1), 0, 0);
            tx.addView(w);
            TextView b = Ui.text(c, "", 13, Ui.mix(Ui.DIM, Ui.TEXT, on ? 0.35f : 0f));
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setVisibility(View.GONE);
            tx.addView(b);
            lines[i] = new TextView[]{w, b};
            r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (on) r.addView(Ui.icon(c, R.drawable.ic_mn_check, 22, Ui.onTonal()), new LinearLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22)));
            r.setContentDescription(Lang.name(l) + (on ? ", in use" : ""));
            r.setOnClickListener(v -> go.accept(l));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.bottomMargin = Ui.dp(c, 8);
            page.addView(r, p);
        }
        List<String> rest = new ArrayList<>();
        for (String l : Lang.choice(also)) if (!mine.contains(l)) rest.add(l);
        if (!rest.isEmpty()) {
            Flow f = new Flow(c, 8);
            for (String l : rest) f.addView(chip(c, l, v -> go.accept(l)));
            boolean open = mine.size() < 2;
            f.setVisibility(open ? View.VISIBLE : View.GONE);
            LinearLayout more = Ui.row(c);
            more.setGravity(Gravity.CENTER_VERTICAL);
            more.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), 0);
            more.setMinimumHeight(Ui.dp(c, 52));
            more.setBackground(Ui.press(0x00000000, 0, Ui.dp(c, 18)));
            LinearLayout three = Ui.row(c);                                       // the first three flags, one over the other: that is what is in there
            for (int i = 0; i < Math.min(3, rest.size()); i++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22));
                if (i > 0) p.leftMargin = -Ui.dp(c, 8);
                three.addView(Flag.view(c, rest.get(i), 22), p);
            }
            more.addView(three, new LinearLayout.LayoutParams(Ui.dp(c, 58), ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView t = Ui.text(c, "More languages", 15, Ui.TEXT);
            t.setTypeface(Ui.medium());
            more.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            ImageView v = Ui.icon(c, R.drawable.ic_mn_expand, 20, Ui.DIM);
            v.setRotation(open ? 180 : 0);
            more.addView(v, new LinearLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20)));
            more.setOnClickListener(x -> {
                boolean show = f.getVisibility() != View.VISIBLE;
                f.setVisibility(show ? View.VISIBLE : View.GONE);
                v.animate().rotation(show ? 180 : 0).setDuration(150).start();
            });
            page.addView(more);
            page.addView(f);
        }
        if (mine.size() > 1) {
            TextView tip = Ui.hint(c, "Quicker: swipe the language name at the top sideways for the next one, or hold it for the one you had before.");
            tip.setPadding(Ui.dp(c, 4), Ui.dp(c, 14), Ui.dp(c, 4), 0);
            page.addView(tip);
        }
        d[0] = Ui.sheet(c, "Language", Ui.scroll(c, page), false);
        app.bg(() -> {
            for (int i = 0; i < lines.length; i++) {
                String[] s = says(mine.get(i));
                int k = i;
                app.post(() -> {
                    if (d[0] == null || !d[0].isShowing()) return;
                    lines[k][0].setText(Lang.own(mine.get(k)) + "  ·  " + s[0]);
                    lines[k][1].setText(s[1]);
                    lines[k][1].setVisibility(s[1].isEmpty() ? View.GONE : View.VISIBLE);
                });
            }
        });
        return d[0];
    }

    /** A language as a chip: flag and name. */
    static View chip(Context c, String lang, View.OnClickListener l) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(Ui.dp(c, 8), 0, Ui.dp(c, 14), 0);
        r.setMinimumHeight(Ui.dp(c, 40));
        r.setBackground(Ui.press(Ui.CARD, 0, Ui.dp(c, 99)));
        r.addView(Flag.view(c, lang, 24), new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24)));
        TextView t = Ui.text(c, Lang.name(lang), 14, Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setSingleLine(true);
        t.setPadding(Ui.dp(c, 8), 0, 0, 0);
        r.addView(t);
        r.setContentDescription(Lang.name(lang));
        r.setOnClickListener(l);
        return r;
    }

    /** One of CODES to choose (the language of a video or a book): a list with flags, NOW marked ("" = none is). */
    static void choose(Context c, String title, String[] codes, String now, Consumer<String> then) {
        Ui.choose(c, title, Lang.lines(codes), Arrays.asList(codes).indexOf(now), i -> Flag.view(c, codes[i], 32), i -> then.accept(codes[i]));
    }
}
