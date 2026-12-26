package com.batchmine.pocket;

import android.content.SharedPreferences;

import com.batchmine.pocket.core.Shows;

import java.io.File;

/** The speed of each series, podcast and audiobook (25 Dec 2026). One you never set a speed for plays at the speed of its language (audiobooks: the
 *  speed all audiobooks had until now). */
final class Speeds {
    private Speeds() { }

    /** What the speed of a video is kept under: its podcast or its series, or the video itself (a film). */
    static String of(File f) {
        String pod = App.get().prefs().getString("vpod_" + f.getName(), "");
        if (!pod.isEmpty()) return "pod:" + (pod.indexOf('/') > 0 ? pod.substring(0, pod.indexOf('/')) : pod);
        String show = Player.epOf(f).show;
        return show.isEmpty() ? "film:" + f.getName() : Shows.key(show);
    }

    private static String key(String lang, String what) { return "spd_" + lang + "_" + what; }

    static float get(File f, String lang) {
        SharedPreferences sp = App.get().prefs();
        return sp.getFloat(key(lang, of(f)), all(lang));
    }

    /** The speed of the language: what everything without its own speed plays at. */
    static float all(String lang) { SharedPreferences sp = App.get().prefs(); return sp.getFloat("speed_" + lang, sp.getFloat("speed", 1f)); }

    static void set(File f, String lang, float v) { App.get().prefs().edit().putFloat(key(lang, of(f)), v).apply(); }

    /** V for everything in LANG: the speeds of single series are gone then. */
    static void setAll(String lang, float v) {
        SharedPreferences sp = App.get().prefs();
        SharedPreferences.Editor e = sp.edit().putFloat("speed_" + lang, v);
        for (String k : sp.getAll().keySet()) if (k.startsWith("spd_" + lang + "_")) e.remove(k);
        e.apply();
    }

    // ---------------------------------------------------------------- audiobooks
    static float book(String id) { SharedPreferences sp = App.get().prefs(); return sp.getFloat("ab_speed_" + id, sp.getFloat("ab_speed", 1f)); }

    static void book(String id, float v) { App.get().prefs().edit().putFloat("ab_speed_" + id, v).apply(); }

    static void allBooks(float v) {
        SharedPreferences sp = App.get().prefs();
        SharedPreferences.Editor e = sp.edit().putFloat("ab_speed", v);
        for (String k : sp.getAll().keySet()) if (k.startsWith("ab_speed_")) e.remove(k);
        e.apply();
    }
}
