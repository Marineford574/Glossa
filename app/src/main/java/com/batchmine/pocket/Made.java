package com.batchmine.pocket;

import android.app.Activity;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;
import com.batchmine.pocket.core.WordStore;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The cards made last (24 Dec 2026), so that one can be taken back or made again with something changed, wherever it went: AnkiDroid, the PC, or still waiting for it. */
final class Made {
    private Made() { }

    static final String ANKI = "anki", PC = "pc";
    private static final int KEEP = 20;

    static final class Card {
        String id = "", where = ANKI, pend = "", pcId = "";
        long note = -1, t;
        boolean fresh;                                       // the word had no card before: taking this one back makes it a word without a card again
        Cards.Request r;
    }

    private static JSONObject json(Card c) throws JSONException {
        return new JSONObject().put("id", c.id).put("where", c.where).put("pend", c.pend).put("pc", c.pcId).put("note", c.note).put("t", c.t).put("fresh", c.fresh).put("r", Tray.toJson(c.r));
    }

    static synchronized List<Card> all() {
        List<Card> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(App.get().prefs().getString("cards_made", "[]"));
            for (int k = 0; k < a.length(); k++) {
                JSONObject o = a.getJSONObject(k);
                Card c = new Card();
                c.id = o.optString("id"); c.where = o.optString("where"); c.pend = o.optString("pend"); c.pcId = o.optString("pc"); c.note = o.optLong("note", -1); c.t = o.optLong("t"); c.fresh = o.optBoolean("fresh");
                c.r = Tray.fromJson(o.getJSONObject("r"));
                out.add(c);
            }
        } catch (JSONException ignored) { /* none */ }
        return out;
    }

    private static void save(List<Card> l) {
        JSONArray a = new JSONArray();
        try { for (Card c : l.subList(0, Math.min(KEEP, l.size()))) a.put(json(c)); } catch (JSONException ignored) { }
        App.get().prefs().edit().putString("cards_made", a.toString()).apply();
    }

    static synchronized Card add(Cards.Request r, String where, boolean fresh) {
        Card c = new Card();
        c.t = System.currentTimeMillis();
        c.id = Long.toString(c.t, 36) + "_" + Integer.toString((int) (Math.random() * 46656), 36);
        c.where = where; c.fresh = fresh; c.r = r.copy();
        List<Card> l = all();
        l.add(0, c);
        save(l);
        return c;
    }

    static synchronized void put(Card c) {
        List<Card> l = all();
        for (int k = 0; k < l.size(); k++) if (l.get(k).id.equals(c.id)) { l.set(k, c); save(l); return; }
    }

    private static synchronized void drop(Card c) {
        List<Card> l = all();
        l.removeIf(x -> x.id.equals(c.id));
        save(l);
    }

    /** Whether it still waits on the phone for the PC. */
    static boolean waits(Card c) {
        if (c.pend.isEmpty()) return false;
        for (Map<String, Object> p : App.get().store(c.r.lang).pending()) if (c.pend.equals(p.get("id"))) return true;
        return false;
    }

    /** Takes C back; what went wrong comes as an exception to show. Off the screen's thread. */
    static void undo(Card c) throws IOException {
        App app = App.get();
        WordStore ws = app.store(c.r.lang);
        if (c.where.equals(ANKI)) {
            if (!AnkiDroid.deleteNote(app, c.note)) throw new IOException("The card is not in AnkiDroid any more");
            Cards.countToday(-1);
        } else if (waits(c)) ws.removePending(c.pend);
        else {
            PcLink pc = app.pc();
            if (pc == null) throw new IOException("The card is on the PC, and the phone is not linked to it");
            if (c.pcId.isEmpty()) find(pc, c);
            if (c.pcId.isEmpty()) throw new IOException("The PC has not made this card yet, or made it a while ago. Look for it in Anki on the PC.");
            pc.post("/api/card/undo", new LinkedHashMap<>(java.util.Collections.singletonMap("id", c.pcId)), 20000);
        }
        if (c.fresh) ws.removeMined(c.r.word);
        drop(c);
    }

    /** What the PC says about the card: "" not known (yet), "making", "made", or "failed: why". Its id there is kept in C. */
    static String find(PcLink pc, Card c) throws IOException {
        Map<String, Object> best = null;
        for (Object o : Json.arr(pc.get("/api/status", 10000).get("cards"))) {
            Map<String, Object> m = Json.obj(o);
            if (!c.r.word.equalsIgnoreCase(Json.str(m.get("word"), "")) || !c.r.lang.equals(Json.str(m.get("lang"), "")) || "undone".equals(m.get("state"))) continue;
            boolean other = false;                           // the same word made twice: the earlier one is another card of the list
            for (Card x : all()) if (!x.id.equals(c.id) && !x.pcId.isEmpty() && x.pcId.equals(m.get("id"))) other = true;
            if (!other && (best == null || Json.num(m.get("t"), 0) >= Json.num(best.get("t"), 0))) best = m;
        }
        if (best == null) return "";
        String st = Json.str(best.get("state"), "");
        if (st.equals("made")) { c.pcId = Json.str(best.get("id"), ""); put(c); return "made"; }
        return st.equals("failed") ? "failed: " + Json.str(best.get("err"), "") : "making";
    }

    // ---------------------------------------------------------------- on the screen
    /** The strip at the bottom after a card was made: Undo and Change. */
    static void say(Activity a, Card c, String what) {
        if (Ui.gone(a)) { Ui.toast(App.get(), what); return; }
        Snack.show(a, what, "Undo", () -> take(a, c, null), "Change", () -> change(a, c, null));
    }

    static void take(Activity a, Card c, Runnable done) {
        App app = App.get();
        app.bg(() -> {
            String s;
            boolean ok = true;
            try { undo(c); s = "The card for “" + c.r.word + "” is taken back"; }
            catch (IOException e) { ok = false; s = why(e); }
            String t = s; boolean gone = ok;
            app.post(() -> { if (gone || Ui.gone(a)) Ui.toast(app, t); else Ui.alert(a, "The card is still there", t); if (done != null) done.run(); });
        });
    }

    private static String why(IOException e) {
        String m = String.valueOf(e.getMessage());
        return m.startsWith("The ") ? m : MainActivity.explain(e);
    }

    /** The card on the screen again: with what is changed there it is made anew, and the old one goes. */
    static void change(Activity a, Card c, Runnable done) {
        CardSheet.show(a, c.r, "Change the card", "Make it again", r -> {
            App app = App.get();
            app.bg(() -> {
                try { undo(c); }                              // first the old one: Anki does not take the same word twice
                catch (IOException e) { String t = why(e); app.post(() -> { if (!Ui.gone(a)) Ui.alert(a, "Not changed", t); }); return; }
                app.post(() -> { if (Cards.ready(a, r, () -> Cards.makeNow(a, r, done, null))) Cards.makeNow(a, r, done, null); });
            });
        });
    }
}
