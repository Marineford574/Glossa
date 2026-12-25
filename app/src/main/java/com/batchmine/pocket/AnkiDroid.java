package com.batchmine.pocket;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Adding cards to AnkiDroid through its own interface for other apps (the "AnkiDroid API": a content provider; the
 * permission is asked for once). Note types and decks are AnkiDroid's; media files are handed over by a link to this
 * app's FilesProvider.
 */
public final class AnkiDroid {
    public static final String PKG = "com.ichi2.anki", AUTH = "com.ichi2.anki.flashcards",
            PERM = "com.ichi2.anki.permission.READ_WRITE_DATABASE";
    private static final Uri NOTES = Uri.parse("content://" + AUTH + "/notes"), MODELS = Uri.parse("content://" + AUTH + "/models"),
            DECKS = Uri.parse("content://" + AUTH + "/decks"), MEDIA = Uri.parse("content://" + AUTH + "/media");

    private AnkiDroid() { }

    public static boolean installed(Context c) {
        try { c.getPackageManager().getPackageInfo(PKG, 0); return true; } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    public static boolean allowed(Context c) { return c.checkSelfPermission(PERM) == PackageManager.PERMISSION_GRANTED; }

    public static final class Model {
        public final long id; public final String name; public final String[] fields;
        Model(long id, String name, String[] fields) { this.id = id; this.name = name; this.fields = fields; }
        @Override public String toString() { return name; }
    }

    public static final class Deck {
        public final long id; public final String name;
        Deck(long id, String name) { this.id = id; this.name = name; }
        @Override public String toString() { return name; }
    }

    public static List<Model> models(Context c) throws IOException {
        List<Model> out = new ArrayList<>();
        try (Cursor cur = c.getContentResolver().query(MODELS, new String[]{"_id", "name", "field_names"}, null, null, null)) {
            if (cur == null) throw new IOException("AnkiDroid did not answer: open AnkiDroid once, then try again");
            while (cur.moveToNext()) {
                String f = cur.getString(2);
                out.add(new Model(cur.getLong(0), cur.getString(1), f == null ? new String[0] : f.split("\u001f", -1)));
            }
        } catch (SecurityException e) {
            throw new IOException("AnkiDroid's permission is missing: allow it (Settings → Cards)");
        }
        out.sort((x, y) -> x.name.compareToIgnoreCase(y.name));
        return out;
    }

    public static List<Deck> decks(Context c) throws IOException {
        List<Deck> out = new ArrayList<>();
        try (Cursor cur = c.getContentResolver().query(DECKS, new String[]{"deck_id", "deck_name"}, null, null, null)) {
            if (cur == null) throw new IOException("AnkiDroid did not answer: open AnkiDroid once, then try again");
            while (cur.moveToNext()) out.add(new Deck(cur.getLong(0), cur.getString(1)));
        } catch (SecurityException e) {
            throw new IOException("AnkiDroid's permission is missing: allow it (Settings → Cards)");
        }
        out.sort((x, y) -> x.name.compareToIgnoreCase(y.name));
        return out;
    }

    /** Copies FILE into AnkiDroid's media folder; returns what goes in the field: [sound:name] or <img src="name">. */
    public static String addMedia(Context c, File file, boolean audio) throws IOException {
        Uri uri = FilesProvider.uriFor(c, file);
        c.grantUriPermission(PKG, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        ContentValues v = new ContentValues();
        v.put("file_uri", uri.toString());
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        v.put("preferred_name", (dot > 0 ? name.substring(0, dot) : name).replace(' ', '_'));
        Uri res;
        try { res = c.getContentResolver().insert(MEDIA, v); }
        catch (RuntimeException e) { throw new IOException("AnkiDroid did not take the " + (audio ? "sound" : "picture") + ". Open AnkiDroid once, then try again.", e); }
        if (res == null || res.getLastPathSegment() == null) throw new IOException("AnkiDroid did not take the " + (audio ? "sound" : "picture"));
        String stored = res.getLastPathSegment();
        AnkiMedia.keep(file, stored);                                        // AnkiDroid takes files and does not give them back: for the reviews here
        return audio ? "[sound:" + stored + "]" : "<img src=\"" + stored + "\">";
    }

    /** A new note of note type MID; its cards go to deck DID. Returns the note's id. */
    public static long addNote(Context c, long mid, long did, String[] fields, String tags) throws IOException {
        ContentResolver cr = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put("mid", mid);
        v.put("flds", String.join("\u001f", fields));
        v.put("tags", tags);
        Uri note;
        try { note = cr.insert(NOTES, v); }
        catch (RuntimeException e) { throw new IOException("AnkiDroid did not add the card. Open AnkiDroid once, then try again.", e); }
        if (note == null) throw new IOException("AnkiDroid did not add the card (is the first field empty, or the note type changed?)");
        Uri cards = Uri.withAppendedPath(note, "cards");
        try (Cursor cur = cr.query(cards, new String[]{"ord"}, null, null, null)) {
            if (cur != null) {
                while (cur.moveToNext()) {
                    ContentValues dv = new ContentValues();
                    dv.put("deck_id", did);
                    cr.update(Uri.withAppendedPath(cards, cur.getString(0)), dv, null, null);
                }
            }
        } catch (RuntimeException ignored) { }           // the note is there; it may just be in the note type's deck
        try { return Long.parseLong(note.getLastPathSegment()); } catch (RuntimeException e) { return -1; }
    }

    /** Takes a note and its cards out of AnkiDroid; false when it was not there (any more). */
    static boolean deleteNote(Context c, long note) throws IOException {
        if (note < 0) return false;
        try { return c.getContentResolver().delete(Uri.withAppendedPath(NOTES, String.valueOf(note)), null, null) > 0; }
        catch (RuntimeException e) { throw new IOException("AnkiDroid did not take the card back: " + e.getMessage()); }
    }

    /** Cards waiting in AnkiDroid today: {learning + reviews, new}, added up over the top decks (a parent's count holds its children).
     *  Null when AnkiDroid is not there or not allowed. (13 Dec 2026, for Today) */
    public static int[] dueToday(Context c) {
        if (!installed(c) || !allowed(c)) return null;
        int due = 0, nw = 0;
        try (Cursor cur = c.getContentResolver().query(DECKS, new String[]{"deck_name", "deck_count"}, null, null, null)) {
            if (cur == null) return null;
            while (cur.moveToNext()) {
                String name = cur.getString(0), cnt = cur.getString(1);
                if (name == null || name.contains("::") || cnt == null) continue;
                org.json.JSONArray a = new org.json.JSONArray(cnt);                 // [learning, review, new]
                due += a.optInt(0) + a.optInt(1);
                nw += a.optInt(2);
            }
        } catch (RuntimeException | org.json.JSONException e) {
            return null;
        }
        return new int[]{due, nw};
    }

    // ---------------------------------------------------------------- reviewing (24 Dec 2026)
    private static final Uri SCHEDULE = Uri.parse("content://" + AUTH + "/schedule");

    /** A deck with what waits in it today: {learning, reviews, new} (a parent's count holds its children). */
    static final class Waiting {
        final long id; final String name; final int[] n;
        Waiting(long id, String name, int[] n) { this.id = id; this.name = name; this.n = n; }
        int all() { return n[0] + n[1] + n[2]; }
    }

    /** A card whose turn it is, both sides filled in by AnkiDroid. */
    static final class Turn {
        long note; int ord;
        String[] when = new String[0];                           // when it comes back after Again, Hard, Good, Easy
        List<String> media = new ArrayList<>();
        String question = "", answer = "", css = "";
        Note about;
        boolean hard;                                            // missed three times or more (Hints)
    }

    private static final java.util.Map<Long, String> STYLES = new java.util.concurrent.ConcurrentHashMap<>();       // note type -> its style; asked again with each deck (styles())

    static void styles() { STYLES.clear(); NAMES.clear(); }

    /** A note as it is in AnkiDroid: its fields and what they are called. */
    static final class Note { long id, type; String[] fields = new String[0], names = new String[0]; }

    private static final java.util.Map<Long, String[]> NAMES = new java.util.concurrent.ConcurrentHashMap<>();

    /** Null when it is not there. */
    static Note note(Context c, long id) throws IOException {
        Note n = new Note();
        try (Cursor k = c.getContentResolver().query(Uri.withAppendedPath(NOTES, String.valueOf(id)), new String[]{"mid", "flds"}, null, null, null)) {
            if (k == null || !k.moveToFirst()) return null;
            n.id = id; n.type = k.getLong(0);
            n.fields = String.valueOf(k.getString(1)).split("\u001f", -1);
        } catch (RuntimeException e) { throw refused(e); }
        String[] had = NAMES.get(n.type);
        if (had == null || had.length != n.fields.length)
            try (Cursor k = c.getContentResolver().query(Uri.withAppendedPath(MODELS, String.valueOf(n.type)), new String[]{"field_names"}, null, null, null)) {
                String f = k != null && k.moveToFirst() ? k.getString(0) : null;
                had = f == null ? new String[0] : f.split("\u001f", -1);
                NAMES.put(n.type, had);
            } catch (RuntimeException e) { had = new String[0]; }
        n.names = had;
        return n;
    }

    /** The fields of N become NOW; an IOException when they were changed somewhere else since N was read. */
    static void save(Context c, Note n, String[] now) throws IOException {
        Note is = note(c, n.id);
        if (is == null) throw new IOException("This card is not in AnkiDroid any more");
        if (!java.util.Arrays.equals(is.fields, n.fields)) throw new IOException("The card was changed in AnkiDroid meanwhile: open it again");
        ContentValues v = new ContentValues();
        v.put("flds", String.join("\u001f", now));
        try { if (c.getContentResolver().update(Uri.withAppendedPath(NOTES, String.valueOf(n.id)), v, null, null) < 1) throw new IOException("AnkiDroid did not take the change"); }
        catch (RuntimeException e) { throw refused(e); }
    }

    /** The notes that Anki's own search finds for Q ("deck:German prop:lapses>=5"). */
    static List<Long> search(Context c, String q) throws IOException {
        List<Long> out = new ArrayList<>();
        try (Cursor k = c.getContentResolver().query(NOTES, new String[]{"_id"}, q, null, null)) { while (k != null && k.moveToNext()) out.add(k.getLong(0)); }
        catch (RuntimeException e) { throw refused(e); }
        return out;
    }

    /** Both sides of T again, after its note was changed. */
    static void sides(Context c, Turn t) throws IOException {
        try (Cursor k = c.getContentResolver().query(card(t), new String[]{"question", "answer"}, null, null, null)) {
            if (k == null || !k.moveToFirst()) throw new IOException("AnkiDroid did not give the card");
            t.question = k.getString(0); t.answer = k.getString(1);
        } catch (RuntimeException e) { throw refused(e); }
    }

    /** The design of T's note type (its style sheet): AnkiDroid leaves it out of the card's sides. "" when it does not say. */
    static String css(Context c, Turn t) {
        long type;
        try { if (t.about == null) t.about = note(c, t.note); } catch (IOException e) { return ""; }
        if (t.about == null) return "";
        type = t.about.type;
        String s = STYLES.get(type);
        if (s != null) return s;
        try (Cursor k = c.getContentResolver().query(Uri.withAppendedPath(MODELS, String.valueOf(type)), new String[]{"css"}, null, null, null)) {
            s = k != null && k.moveToFirst() ? k.getString(0) : null;
        } catch (RuntimeException ignored) { /* the card comes without its design */ }
        if (s == null) return "";
        STYLES.put(type, s);
        return s;
    }

    private static IOException refused(RuntimeException e) {
        return new IOException(e instanceof SecurityException ? "AnkiDroid's permission is missing: allow it (Settings → Cards)" : "AnkiDroid did not answer: open AnkiDroid once, then try again");
    }

    private static int[] counts(String js) {
        int[] n = new int[3];
        try { org.json.JSONArray a = new org.json.JSONArray(js); for (int i = 0; i < 3; i++) n[i] = a.optInt(i); } catch (org.json.JSONException | NullPointerException ignored) { }
        return n;
    }

    /** The decks with something to do today, as AnkiDroid orders them. */
    static List<Waiting> waiting(Context c) throws IOException {
        List<Waiting> out = new ArrayList<>();
        try (Cursor cur = c.getContentResolver().query(DECKS, new String[]{"deck_id", "deck_name", "deck_count"}, null, null, null)) {
            if (cur == null) throw new IOException("AnkiDroid did not answer: open AnkiDroid once, then try again");
            while (cur.moveToNext()) { Waiting w = new Waiting(cur.getLong(0), cur.getString(1), counts(cur.getString(2))); if (w.all() > 0) out.add(w); }
        } catch (RuntimeException e) { throw refused(e); }
        return out;
    }

    static int[] counts(Context c, long deck) throws IOException {
        try (Cursor cur = c.getContentResolver().query(Uri.withAppendedPath(DECKS, String.valueOf(deck)), new String[]{"deck_count"}, null, null, null)) {
            return cur != null && cur.moveToFirst() ? counts(cur.getString(0)) : new int[3];
        } catch (RuntimeException e) { throw refused(e); }
    }

    /** The next MOST cards of a deck, in AnkiDroid's order. SIDES: with their text (else only which files they need). */
    static List<Turn> next(Context c, long deck, int most, boolean sides) throws IOException {
        List<Turn> out = new ArrayList<>();
        try (Cursor cur = c.getContentResolver().query(SCHEDULE, new String[]{"note_id", "ord", "next_review_times", "media_files"}, "limit=?, deckID=?", new String[]{String.valueOf(most), String.valueOf(deck)}, null)) {
            if (cur == null) throw new IOException("AnkiDroid did not answer: open AnkiDroid once, then try again");
            while (cur.moveToNext()) {
                Turn t = new Turn();
                t.note = cur.getLong(0);
                t.ord = cur.getInt(1);
                try {
                    org.json.JSONArray w = new org.json.JSONArray(cur.getString(2)), m = new org.json.JSONArray(cur.getString(3));
                    t.when = new String[w.length()];
                    for (int i = 0; i < t.when.length; i++) t.when[i] = com.batchmine.pocket.core.AnkiCard.when(w.optString(i));
                    for (int i = 0; i < m.length(); i++) t.media.add(m.optString(i));
                } catch (org.json.JSONException | NullPointerException ignored) { /* a card without files */ }
                out.add(t);
            }
            if (sides) for (Turn t : out)
                { sides(c, t); t.css = css(c, t); }
        } catch (RuntimeException e) { throw refused(e); }
        return out;
    }

    private static Uri card(Turn t) { return NOTES.buildUpon().appendPath(String.valueOf(t.note)).appendPath("cards").appendPath(String.valueOf(t.ord)).build(); }

    /** HOW 1 Again, 2 Hard, 3 Good, 4 Easy: AnkiDroid works out the date itself, as if it was answered there. */
    static void answer(Context c, Turn t, int how, long ms) throws IOException {
        ContentValues v = new ContentValues();
        v.put("answer_ease", how);
        v.put("time_taken", Math.max(0, Math.min(ms, 60000)));
        tell(c, t, v);
    }

    /** Not today ("buried") or not any more ("suspended"). */
    static void away(Context c, Turn t, String what) throws IOException {
        ContentValues v = new ContentValues();
        v.put(what, 1);
        tell(c, t, v);
    }

    private static void tell(Context c, Turn t, ContentValues v) throws IOException {
        v.put("note_id", t.note);
        v.put("ord", t.ord);
        try { if (c.getContentResolver().update(SCHEDULE, v, null, null) < 1) throw new IOException("AnkiDroid did not take the answer"); }
        catch (RuntimeException e) { throw refused(e); }
    }

    static void flag(Context c, Turn t, int colour) throws IOException {
        ContentValues v = new ContentValues();
        v.put("flags", colour);
        try { c.getContentResolver().update(card(t), v, null, null); }
        catch (IllegalArgumentException e) { throw new IOException("This AnkiDroid is too old for that: update it"); }
        catch (RuntimeException e) { throw refused(e); }
    }

    /** AnkiDroid's own sync with AnkiWeb (it opens for a moment). */
    static void sync(Context c) {
        try { c.startActivity(new Intent("com.ichi2.anki.DO_SYNC").setPackage(PKG).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (RuntimeException e) { openAnkiDroid(c); }
    }

    public static void openAnkiDroid(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(PKG);
        if (i != null) c.startActivity(i);
    }
}
