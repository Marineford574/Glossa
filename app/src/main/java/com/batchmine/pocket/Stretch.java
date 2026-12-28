package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.batchmine.pocket.core.Subs;

import java.util.List;

/** Choosing several lines to hear round and round (25 Dec 2026): a tap on the first line, a tap on the last one. */
final class Stretch {
    private Stretch() { }

    interface Then { void loop(int from, int to); }

    static final int[] GAPS = {0, 1, 3, -1};                             // seconds of quiet between two rounds; -1: as long as the lines took
    private static final String[] GAP_NAMES = {"None", "1 s", "3 s", "As long"};

    static int gap() { return App.get().prefs().getInt("stretch_gap", 0); }

    /** FROM..TO are lit at the start; ON: they are playing round and round now (OFF stops that). */
    static void show(Activity a, List<Subs.Cue> lines, int from, int to, boolean on, Then then, Runnable off) {
        int[] r = {Math.max(0, from), Math.min(lines.size() - 1, Math.max(from, to))};
        boolean[] first = {true};
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 12), Ui.dp(a, 16));
        TextView say = Ui.hint(a, "Tap the first line, then the last one.");
        l.addView(say);
        ListView list = new ListView(a);
        list.setDivider(null);
        list.setFastScrollEnabled(lines.size() > 60);
        Button go = Ui.primary(a, "", null);
        BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return lines.size(); }
            @Override public Object getItem(int i) { return lines.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup p) {
                LinearLayout row = v instanceof LinearLayout ? (LinearLayout) v : Ui.row(a);
                if (row.getChildCount() == 0) {
                    row.setGravity(Gravity.TOP);
                    row.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 12), Ui.dp(a, 10));
                    TextView t = Ui.text(a, "", 12, Ui.DIM);
                    t.setPadding(0, Ui.dp(a, 3), 0, 0);
                    row.addView(t, new LinearLayout.LayoutParams(Ui.dp(a, Kit.bigText(a) ? 72 : 52), ViewGroup.LayoutParams.WRAP_CONTENT));
                    row.addView(Ui.text(a, "", 15.5f, Ui.TEXT), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                }
                boolean in = i >= r[0] && i <= r[1];
                float k = Ui.dp(a, 14);
                android.graphics.drawable.GradientDrawable g = Ui.round(in ? Ui.tonal() : 0x00000000, 0);
                float top = i == r[0] ? k : 0, bot = i == r[1] ? k : 0;                              // the lines together are one block
                g.setCornerRadii(new float[]{top, top, top, top, bot, bot, bot, bot});
                row.setBackground(g);
                ((TextView) row.getChildAt(0)).setText(Ui.time(lines.get(i).start));
                TextView x = (TextView) row.getChildAt(1);
                x.setText(lines.get(i).text.replace('\n', ' '));
                x.setTextColor(in ? Ui.onTonal() : Ui.TEXT);
                row.setContentDescription(lines.get(i).text.replace('\n', ' ') + (in ? ", chosen" : ""));
                return row;
            }
        };
        Runnable draw = () -> {
            int n = r[1] - r[0] + 1;
            go.setText("Loop " + (n == 1 ? "this line" : n + " lines") + " · " + Ui.time(lines.get(r[1]).end - lines.get(r[0]).start));
            say.setText(first[0] ? "Tap the first line, then the last one." : "Now tap the last line.");
            ad.notifyDataSetChanged();
        };
        list.setAdapter(ad);
        list.setOnItemClickListener((p, v, i, id) -> {
            if (first[0] || i < r[0]) { r[0] = r[1] = i; first[0] = false; } else { r[1] = i; first[0] = true; }
            draw.run();
        });
        int tall = Math.round(a.getResources().getDisplayMetrics().heightPixels * 0.42f);
        l.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, tall, 1f));      // smaller where the letters are big: the button stays in sight
        LinearLayout g = Ui.group(a);
        int cur = 0;
        for (int i = 0; i < GAPS.length; i++) if (GAPS[i] == gap()) cur = i;
        Menu.segRow(g, "Quiet between the rounds (As long: time to say it yourself)", GAP_NAMES, cur, i -> App.get().prefs().edit().putInt("stretch_gap", GAPS[i]).apply());
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin = gp.bottomMargin = Ui.dp(a, 10);
        l.addView(g, gp);
        Dialog[] d = new Dialog[1];
        go.setOnClickListener(v -> { Ui.dismiss(d[0]); then.loop(r[0], r[1]); });
        l.addView(go);
        if (on) l.addView(Ui.flat(a, "Stop looping", v -> { Ui.dismiss(d[0]); off.run(); }));
        draw.run();
        d[0] = Ui.sheet(a, "Loop a stretch", l, false);
        list.setSelection(Math.max(0, r[0] - 2));
    }
}
