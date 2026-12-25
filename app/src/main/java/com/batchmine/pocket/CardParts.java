package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.batchmine.pocket.core.AnkiCard;
import com.batchmine.pocket.core.CardSource;
import com.batchmine.pocket.core.Subs;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What stands in the fields of an Anki note (its sentence, word and sound), saying the sentence, and correcting the fields (25 Dec 2026). */
final class CardParts {
    private CardParts() { }

    private static final Pattern SOUND = Pattern.compile("\\[sound:([^\\]]+)]");

    /** The field that has this role (Cards.ROLES), by its name; "" when there is none. */
    private static String field(AnkiDroid.Note n, String lang, String role) {
        if (n.names.length != n.fields.length) return "";
        int[] at = Cards.assign(n.names, lang);
        for (int i = 0; i < Cards.ROLES.length; i++) if (Cards.ROLES[i][0].equals(role)) return at[i] < 0 ? "" : n.fields[at[i]];
        return "";
    }

    static String word(AnkiDroid.Note n, String lang) { String s = CardSource.bare(field(n, lang, "word")); return s.length() > 60 ? "" : s; }

    /** Its sentence; without a field of that name the first one that reads like a sentence. */
    static String sentence(AnkiDroid.Note n, String lang) {
        String s = CardSource.bare(field(n, lang, "sentence"));
        if (!s.isEmpty()) return s;
        for (String f : n.fields) { String x = CardSource.bare(f); if (x.length() < 400 && Subs.words(x).size() > 2) return x; }
        return n.fields.length == 0 ? "" : CardSource.bare(n.fields[0]);
    }

    /** The file of the sentence's sound; else the first sound of the note that is not the single word's. "" when it has none. */
    static String sound(AnkiDroid.Note n, String lang) {
        Matcher m = SOUND.matcher(field(n, lang, "audio"));
        if (m.find()) return AnkiCard.unescape(m.group(1));
        String word = field(n, lang, "wordaudio");
        for (String f : n.fields) { m = SOUND.matcher(f); if (!f.equals(word) && m.find()) return AnkiCard.unescape(m.group(1)); }
        return "";
    }

    // ---------------------------------------------------------------- say it yourself
    /** You hear the card's sound and say it; the two are drawn over each other (Chorus). */
    static void say(Activity a, AnkiDroid.Note n, String lang) {
        App app = App.get();
        String name = sound(n, lang), text = sentence(n, lang);
        app.bg(() -> {
            File f = name.isEmpty() ? null : AnkiMedia.get(name);
            double s = f == null ? 0 : MediaCut.seconds(f);
            app.post(() -> {
                if (Ui.gone(a)) return;
                if (s <= 0) { Ui.toast(a, name.isEmpty() ? "This card has no sound" : "Its sound is on the PC, and the PC does not answer"); return; }
                Chorus.show(a, Uri.fromFile(f), Collections.singletonList(new Subs.Cue(0, s, text)), 0, 0);
            });
        });
    }

    // ---------------------------------------------------------------- correcting a card
    private static final Pattern PLAIN = Pattern.compile("(?i)</?(b|i|u|em|strong)>");

    /** A field as it is typed: line breaks for <br>. */
    static String typed(String field) { return field.replaceAll("(?i)<br\\s*/?>\\n?", "\n").replace("&nbsp;", " "); }
    static String stored(String typed) { return typed.trim().replace("\n", "<br>"); }

    /** 0: text to correct here, 1: made of more than words (definitions with their design), 2: only a sound or a picture. */
    static int kind(String field) {
        String t = typed(field);
        if (!t.trim().isEmpty() && CardSource.bare(t).isEmpty()) return 2;
        return PLAIN.matcher(t).replaceAll("").contains("<") || t.contains("[sound:") || t.length() > 600 ? 1 : 0;
    }

    static void fix(Activity a, AnkiDroid.Note n, Runnable saved) {
        LinearLayout l = Ui.col(a), more = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 18));
        Map<Integer, EditText> in = new LinkedHashMap<>();
        int hidden = 0;
        for (int i = 0; i < n.fields.length; i++) {
            int k = kind(n.fields[i]);
            if (k == 2) continue;
            boolean later = k == 1 || n.fields[i].trim().isEmpty();
            LinearLayout to = later ? more : l;
            if (later) hidden++;
            String name = i < n.names.length ? n.names[i] : "Field " + (i + 1);
            to.addView(Ui.section(a, name));
            EditText e = Ui.input(a, typed(n.fields[i]), "empty");
            e.setContentDescription(name);
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setSingleLine(false);
            e.setMaxLines(8);
            to.addView(e);
            in.put(i, e);
        }
        if (String.join("", n.fields).contains("<b>")) l.addView(Ui.hint(a, "<b> and </b> stand around bold words."));
        if (hidden > 0) {
            more.setVisibility(View.GONE);
            View[] b = new View[1];
            b[0] = Kit.textButton(a, "Show the other fields (" + hidden + ")", "Show the other fields", false, v -> { more.setVisibility(View.VISIBLE); b[0].setVisibility(View.GONE); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            p.topMargin = Ui.dp(a, 14);
            l.addView(b[0], p);
            l.addView(more);
        }
        Dialog[] d = new Dialog[1];
        LinearLayout page = Ui.col(a);
        page.addView(Ui.scroll(a, l), new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        View[] save = new View[1];
        save[0] = Ui.primary(a, "Save", v -> {
            String[] now = n.fields.clone();
            for (Map.Entry<Integer, EditText> e : in.entrySet()) {
                String t = e.getValue().getText().toString();
                if (!t.equals(typed(n.fields[e.getKey()]))) now[e.getKey()] = stored(t);          // (a field left alone stays as it was, to the letter)
            }
            if (java.util.Arrays.equals(now, n.fields)) { Ui.dismiss(d[0]); return; }
            if (CardSource.bare(now[0]).isEmpty() && kind(now[0]) != 2) { Ui.toast(a, "The first field cannot be empty"); return; }
            save[0].setEnabled(false);
            App.get().bg(() -> {
                String no = null;
                try { AnkiDroid.save(a, n, now); } catch (IOException e) { no = MainActivity.explain(e); }
                String why = no;
                App.get().post(() -> {
                    if (Ui.gone(a)) return;
                    if (why != null) { save[0].setEnabled(true); Ui.alert(a, "The card was not changed", why); return; }
                    Ui.dismiss(d[0]);
                    Ui.toast(a, "Changed in AnkiDroid");
                    saved.run();
                });
            });
        });
        LinearLayout bar = Ui.buttons(a, Ui.button(a, "Cancel", v -> Ui.dismiss(d[0])), save[0]);
        bar.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 14));
        page.addView(bar);
        d[0] = Ui.sheet(a, "Fix this card", page, true);
    }

    // ---------------------------------------------------------------- several cards at once
    /** Their sentences with their sounds, for Dictation and Say it back; those whose sound is not to be had are left out. Off the screen's thread. */
    static void heard(List<AnkiDroid.Note> notes, String lang, int most, List<Subs.Cue> cues, List<Uri> from) {
        for (AnkiDroid.Note n : new ArrayList<>(notes)) {
            if (cues.size() >= most) return;
            String s = sound(n, lang), text = sentence(n, lang);
            if (s.isEmpty() || text.isEmpty()) continue;
            File f = AnkiMedia.get(s);
            double len = f == null ? 0 : MediaCut.seconds(f);
            if (len > 0 && len < 30) { cues.add(new Subs.Cue(0, len, text)); from.add(Uri.fromFile(f)); }
        }
    }
}
