package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.BookFind;

import java.util.ArrayList;
import java.util.List;

/** Find in the book (24 Dec 2026): a sheet with the places as you type; after a tap on one, a bar at the bottom steps from place to place. */
final class FindBar {
    interface Page {
        int[] here();                                                           // {chapter, paragraph}
        void go(BookFind.Hit h);
        void redraw();
    }

    private final Activity a;
    private final Book book;
    private final Page page;
    private final LinearLayout bar;
    private final TextView where;
    private List<BookFind.Hit> hits = new ArrayList<>();
    private int now = -1;
    private String asked = "";

    FindBar(Activity a, Book book, Page page) {
        this.a = a; this.book = book; this.page = page;
        bar = Ui.row(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Ui.BG);
        bar.setPadding(Ui.dp(a, 16), Ui.dp(a, 6), Ui.dp(a, 8), 0);
        bar.setVisibility(View.GONE);
        where = Ui.text(a, "", 14, Ui.TEXT);
        where.setSingleLine(true);
        where.setEllipsize(android.text.TextUtils.TruncateAt.END);
        where.setOnClickListener(v -> open());
        bar.addView(where, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(Kit.iconButton(a, R.drawable.ic_pl_chev_l, "The place before", false, v -> step(-1)));
        bar.addView(Kit.iconButton(a, R.drawable.ic_pl_chev_r, "The next place", false, v -> step(1)));
        bar.addView(Kit.iconButton(a, R.drawable.ic_pl_close, "Stop finding", false, v -> close()));
    }

    View view() { return bar; }

    boolean showing() { return bar.getVisibility() == View.VISIBLE; }

    /** The place shown now; null when nothing is looked for. */
    BookFind.Hit hit() { return showing() && now >= 0 && now < hits.size() ? hits.get(now) : null; }

    void close() { bar.setVisibility(View.GONE); now = -1; page.redraw(); }

    void step(int d) {
        if (hits.isEmpty()) return;
        now = Math.floorMod(now + d, hits.size());
        show();
    }

    private void show() {
        where.setText("“" + asked + "”  " + (now + 1) + " of " + count(hits.size()));
        bar.setVisibility(View.VISIBLE);
        page.go(hits.get(now));
    }

    private static String count(int n) { return n >= BookFind.MOST ? n + "+" : String.valueOf(n); }

    void open() {
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 16));
        EditText in = Ui.input(a, asked, "A word or a few words");
        in.setSingleLine(true);
        l.addView(in);
        TextView n = Ui.hint(a, "Accents and capitals do not matter.");
        l.addView(n);
        LinearLayout res = Ui.col(a);
        l.addView(res);
        Dialog d = Ui.sheet(a, "Find in the book", Ui.scroll(a, l), true);
        Runnable look = () -> {
            String w = in.getText().toString().trim();
            if (w.length() < 2 && !w.matches("[\\u3040-\\u9fff]")) { res.removeAllViews(); n.setText("Accents and capitals do not matter."); return; }
            App.get().bg(() -> {
                List<BookFind.Hit> found = BookFind.find(book, w);
                App.get().post(() -> { if (d.isShowing() && w.equals(in.getText().toString().trim())) list(d, res, n, w, found); });
            });
        };
        in.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable e) { in.removeCallbacks(look); in.postDelayed(look, 250); }
        });
        if (asked.isEmpty()) in.requestFocus(); else look.run();
    }

    private void list(Dialog d, LinearLayout res, TextView n, String w, List<BookFind.Hit> found) {
        res.removeAllViews();
        n.setText(found.isEmpty() ? "Not in this book." : count(found.size()) + (found.size() == 1 ? " place" : " places"));
        int[] h = page.here();
        int from = Math.max(0, BookFind.next(found, h[0], h[1]));
        boolean all = found.size() <= 100;                                       // many: from where you are on
        int chapter = -1;
        for (int i = all ? 0 : from; i < found.size() && i < (all ? 0 : from) + 100; i++) {
            BookFind.Hit x = found.get(i);
            if (x.chapter != chapter) { chapter = x.chapter; res.addView(Ui.section(a, (chapter + 1) + " · " + book.chapters.get(chapter).title)); }
            String[] p = BookFind.around(book, x);
            SpannableStringBuilder s = new SpannableStringBuilder(p[0]).append(p[1]).append(p[2]);
            s.setSpan(new StyleSpan(android.graphics.Typeface.BOLD), p[0].length(), p[0].length() + p[1].length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new ForegroundColorSpan(Ui.ACCENT), p[0].length(), p[0].length() + p[1].length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView t = Ui.text(a, s, 15, Ui.TEXT);
            t.setPadding(Ui.dp(a, 8), Ui.dp(a, 10), Ui.dp(a, 8), Ui.dp(a, 10));
            t.setBackground(Ui.press(0x00000000, 0, Ui.dp(a, 10)));
            final int k = i;
            t.setOnClickListener(v -> { Ui.dismiss(d); hits = found; asked = w; now = k; show(); });
            res.addView(t);
        }
        if (!all) res.addView(Ui.hint(a, "The 100 places from where you are; the arrows in the book go to all of them."));
    }
}
