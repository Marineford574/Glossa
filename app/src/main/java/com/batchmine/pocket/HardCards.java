package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Subs;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The cards you forget most (25 Dec 2026): Anki counts how often a learned card was failed. Here they are practised in another way than by reviewing them once more. */
final class HardCards {
    private HardCards() { }

    private static final int[] TIMES = {12, 8, 5, 3, 2};
    private static final int MOST = 40;

    static final class Row { AnkiDroid.Note note; int times; String word, sentence; }

    /** Those of DECK ("" = every deck), the most forgotten first. Off the screen's thread. */
    static List<Row> find(Activity a, String deck, String lang) throws IOException {
        List<Row> out = new ArrayList<>();
        Set<Long> had = new LinkedHashSet<>();
        String in = deck.isEmpty() ? "" : "\"deck:" + deck.replace("\\", "\\\\").replace("\"", "\\\"").replace("_", "\\_").replace("*", "\\*") + "\" ";
        for (int t : TIMES) {
            List<Long> ids = AnkiDroid.search(a, in + "prop:lapses>=" + t + " -is:suspended");
            java.util.Collections.reverse(ids);                               // the newer notes first
            for (long id : ids) {
                if (out.size() >= MOST) return out;
                if (!had.add(id)) continue;
                AnkiDroid.Note n = AnkiDroid.note(a, id);
                if (n == null) continue;
                Row r = new Row();
                r.note = n; r.times = t; r.word = CardParts.word(n, lang); r.sentence = CardParts.sentence(n, lang);
                if (!r.word.isEmpty() || !r.sentence.isEmpty()) out.add(r);
            }
        }
        return out;
    }

    static void open(Activity a, String deck) {
        App app = App.get();
        String lang = app.lang();
        LinearLayout l = Ui.col(a);
        l.setPadding(Ui.dp(a, 16), 0, Ui.dp(a, 16), Ui.dp(a, 20));
        TextView say = Ui.hint(a, "Looking through your cards…");
        l.addView(say);
        Dialog d = Ui.sheet(a, "Cards you forget most", Ui.scroll(a, l), true);
        app.bg(() -> {
            List<Row> rs = new ArrayList<>();
            String no = null;
            try { rs = find(a, deck, lang); } catch (IOException e) { no = MainActivity.explain(e); }
            String why = no;
            List<Row> rows = rs;
            app.post(() -> {
                if (Ui.gone(a) || !d.isShowing()) return;
                if (why != null) { say.setText(why); return; }
                if (rows.isEmpty()) { say.setText("No card" + (deck.isEmpty() ? "" : " of this deck") + " was forgotten twice yet."); return; }
                draw(a, l, say, rows, lang);
            });
        });
    }

    private static void draw(Activity a, LinearLayout l, TextView say, List<Row> rows, String lang) {
        say.setText((rows.size() >= MOST ? "The " + MOST + " cards" : rows.size() == 1 ? "1 card" : rows.size() + " cards") + " you failed most often after learning them. Practising here does not change their dates in Anki.");
        Flow f = new Flow(a, 8);
        f.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 14));
        f.addView(Kit.textButton(a, "Dictation", "Hear them and type or say what you hear", true, v -> heard(a, rows, lang, true)));
        f.addView(Kit.textButton(a, "Watch the scenes", "Their scenes, one after the other", false, v -> scenes(a, rows, lang, say)));
        f.addView(Kit.textButton(a, "Say it back", "Hear one, say it from memory, compare", false, v -> heard(a, rows, lang, false)));
        l.addView(f);
        LinearLayout g = Ui.group(a);
        for (Row r : rows) {
            String head = r.word.isEmpty() ? r.sentence : r.word;
            String hint = Hints.of(lang, r.word);
            Ui.srow(g, head, r.word.isEmpty() ? null : r.sentence + (hint.isEmpty() ? "" : "\n💡 " + hint), Ui.text(a, r.times + "+", 14, Ui.DIM), v -> {
                Cards.Request q = new Cards.Request();
                q.lang = lang; q.kind = "text"; q.sentence = r.sentence; q.title = "Anki";
                List<int[]> ws = Subs.words(head);
                if (!ws.isEmpty()) WordSheet.show(a, lang, r.word.isEmpty() ? head.substring(ws.get(0)[0], ws.get(0)[1]) : r.word, q, null);
            }).setContentDescription(head + ", failed " + r.times + " times or more");
        }
        l.addView(g);
        l.addView(Ui.hint(a, "The number says how often you failed it. A tap opens the word with your videos."));
    }

    private static List<AnkiDroid.Note> notes(List<Row> rows) { List<AnkiDroid.Note> ns = new ArrayList<>(); for (Row r : rows) ns.add(r.note); return ns; }

    private static void heard(Activity a, List<Row> rows, String lang, boolean write) {
        App app = App.get();
        Ui.toast(a, "Getting their sounds…");
        app.bg(() -> {
            List<Subs.Cue> cs = new ArrayList<>();
            List<Uri> from = new ArrayList<>();
            CardParts.heard(notes(rows), lang, 25, cs, from);
            app.post(() -> {
                if (Ui.gone(a)) return;
                if (cs.isEmpty()) { Ui.toast(a, "None of their sounds is on the phone. They come from Anki on the PC, when it answers."); return; }
                if (write) Dictate.show(a, lang, from::get, cs, 0, i -> 0, (i, s) -> { Cards.Request r = new Cards.Request(); r.lang = lang; r.kind = "text"; r.sentence = s; r.title = "Anki"; return r; });
                else Chorus.memory(a, from::get, cs, 0, i -> 0);
            });
        });
    }

    private static void scenes(Activity a, List<Row> rows, String lang, TextView say) {
        App app = App.get();
        Ui.toast(a, "Getting their scenes…");
        app.bg(() -> {
            List<Long> ids = new ArrayList<>();
            for (Row r : rows) ids.add(r.note.id);
            Scenes.ahead(a, ids);
            List<Clips.Clip> cs = new ArrayList<>();
            for (Row r : rows) {
                Clips.Clip c = Scenes.clip(r.note.id);
                if (c == null) c = Scenes.local(r.note.fields, lang);
                if (c == null) continue;
                if (c.text.isEmpty()) c.text = r.sentence;
                cs.add(c);
            }
            app.post(() -> {
                if (Ui.gone(a)) return;
                if (cs.isEmpty()) Ui.toast(a, "None of these cards has a scene here. They come from videos on the phone, or from Glossa on the PC.");
                else Clips.play(a, lang, "Cards you forget most", cs);
            });
        });
    }
}
