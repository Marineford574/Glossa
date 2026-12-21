package com.batchmine.pocket;

import android.media.MediaFormat;
import android.media.MediaPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The sound tracks of a video (21 Dec 2026): files with two or more play the one in the language you learn, not simply the first one. */
final class Tracks {
    private Tracks() { }

    /** The three-letter code of a language however a file writes it (it, ita, ger, deu ...); "" when it says none. */
    static String code(String l) {
        String s = l == null ? "" : l.trim().toLowerCase(Locale.ROOT).split("[-_]")[0];
        if (s.isEmpty() || s.equals("und")) return "";
        String[][] old = {{"ger", "deu"}, {"fre", "fra"}, {"dut", "nld"}, {"gre", "ell"}, {"scr", "hrv"}, {"scc", "srp"}, {"chi", "zho"}, {"cze", "ces"}, {"rum", "ron"}, {"slo", "slk"}, {"per", "fas"}};
        for (String[] o : old) if (o[0].equals(s)) return o[1];
        if (s.length() == 3) return s;
        try { return new Locale(s).getISO3Language(); } catch (java.util.MissingResourceException e) { return s; }
    }

    static boolean speaks(String track, String lang) { return !code(lang).isEmpty() && code(track).equals(code(lang)); }

    static boolean speaks(MediaFormat f, String lang) { return f.containsKey(MediaFormat.KEY_LANGUAGE) && speaks(f.getString(MediaFormat.KEY_LANGUAGE), lang); }

    /** Which entry of LANGS plays: the one chosen before (CHOSEN, -1 = none), else the first in LANG; -1 = leave it as the phone does. */
    static int pick(List<String> langs, String lang, int chosen) {
        if (langs.size() < 2) return -1;
        if (chosen >= 0 && chosen < langs.size()) return chosen;
        for (int k = 0; k < langs.size(); k++) if (speaks(langs.get(k), lang)) return k;
        return -1;
    }

    /** The languages of the sound tracks of a prepared player ("" where the file does not say), and into INDEX their places in it. */
    static List<String> of(MediaPlayer mp, List<Integer> index) {
        List<String> out = new ArrayList<>();
        try {
            MediaPlayer.TrackInfo[] ts = mp.getTrackInfo();
            for (int k = 0; ts != null && k < ts.length; k++) if (ts[k].getTrackType() == MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) { out.add(ts[k].getLanguage() == null ? "" : ts[k].getLanguage()); index.add(k); }
        } catch (RuntimeException e) { out.clear(); index.clear(); }
        return out;
    }

    /** Before it starts to play. */
    static void use(MediaPlayer mp, String lang, int chosen) {
        List<Integer> at = new ArrayList<>();
        int k = pick(of(mp, at), lang, chosen);
        if (k < 0) return;
        try { if (mp.getSelectedTrack(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) != at.get(k)) mp.selectTrack(at.get(k)); }
        catch (RuntimeException e) { App.get().report("the sound track could not be chosen", e); }
    }

    static String name(String l, int k) {
        String c = code(l);
        return c.isEmpty() ? "Track " + (k + 1) : new Locale(l.trim()).getDisplayLanguage(Locale.ENGLISH);
    }
}
