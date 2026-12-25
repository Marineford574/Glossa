package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Lang;

import java.util.Locale;
import java.util.function.Consumer;

/** A line of your own under a highlight, typed or spoken (25 Dec 2026). Speech is written down like in Dictation: by the phone, or by the PC when the phone cannot. */
final class Note {
    private Note() { }

    static void ask(Activity a, String lang, String quote, String now, Consumer<String> keep) {
        App app = App.get();
        int pad = Ui.dp(a, 20);
        LinearLayout l = Ui.col(a);
        l.setPadding(pad, 0, pad, pad);
        TextView q = Ui.text(a, quote, 15, Ui.DIM);
        q.setMaxLines(4);
        q.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l.addView(q);
        EditText in = Ui.input(a, now, "A line of your own");
        in.setContentDescription("Your note");
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        in.setSingleLine(false);
        in.setMinLines(2);
        in.setMaxLines(8);
        in.setSelection(in.length());
        Ui.add(l, in, 10);
        TextView status = Ui.hint(a, "");
        l.addView(status);
        Dictate.Ears ear = Dictate.ears.get();
        boolean[] on = {false}, closed = {false};
        String[] said = {""};                                                            // what stood there before you spoke
        String own = Locale.getDefault().getLanguage(), first = Lang.name(own).equals(own.toUpperCase(Locale.ROOT)) ? "en" : own;
        String[] speak = {app.prefs().getString("note_lang", first)};
        if (!speak[0].equals(first) && !speak[0].equals(lang)) speak[0] = first;
        if (ear != null && !first.equals(lang)) {
            LinearLayout g = Ui.group(a);
            Menu.segRow(g, "I speak", new String[]{Lang.name(first), Lang.name(lang)}, speak[0].equals(lang) ? 1 : 0, k -> { speak[0] = k == 1 ? lang : first; app.prefs().edit().putString("note_lang", speak[0]).apply(); });
            Ui.add(l, g, 4);
        }
        Dialog[] d = {null};
        LinearLayout row = Ui.row(a);
        TextView say = Kit.textButton(a, "Say it", "Say the note instead of typing it", false, null);
        say.setOnClickListener(v -> {
            if (on[0]) { ear.stop(); return; }
            if (!Mic.may(a, "Say it", status::setText)) return;
            on[0] = true;
            said[0] = in.getText().toString().trim();
            status.setText("Say it now…");
            say.setText("Stop");
            ear.listen(a, speak[0], (s, last) -> {
                if (closed[0]) return null;
                String t = s.trim();
                if (!t.isEmpty()) { in.setText(said[0].isEmpty() ? t : said[0] + " " + t); in.setSelection(in.length()); }
                if (last) { on[0] = false; say.setText("Say it"); status.setText(t.isEmpty() ? "Nothing was heard. Try again." : ""); }
                return null;
            }, why -> { if (!closed[0]) { on[0] = false; say.setText("Say it"); status.setText(why); } });
        });
        if (ear != null) row.addView(say, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView ok = Kit.textButton(a, "Keep the note", "Keep the note", true, v -> { Ui.dismiss(d[0]); keep.accept(in.getText().toString().trim().replaceAll("\\s*\\n\\s*", "\n")); });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, ear == null ? 1f : 1.4f);
        if (ear != null) p.leftMargin = Ui.dp(a, 8);
        row.addView(ok, p);
        Ui.add(l, row, 10);
        if (!now.isEmpty()) {
            TextView off = Kit.textButton(a, "Take the note off", "Take the note off. The highlight stays", false, v -> { Ui.dismiss(d[0]); keep.accept(""); });
            Ui.add(l, off, 6);
        }
        d[0] = Ui.sheet(a, now.isEmpty() ? "Add a note" : "Your note", Ui.scroll(a, l), false);
        d[0].setOnDismissListener(x -> { closed[0] = true; if (ear != null) ear.stop(); });
    }
}
