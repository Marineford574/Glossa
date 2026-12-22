package com.batchmine.pocket.core;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The syllables of a line of verse, about (as on the PC, mine_gui_verse.js): runs of vowels (in Italian, Spanish, Portuguese and Latin
 * a vowel at the end of a word runs into the next one, as verse is counted there); for Japanese the morae of its kana. */
public final class Syllables {
    private Syllables() { }

    private static final Pattern VOWELS = Pattern.compile("[aeiouyæøœαεηιουωаеёиоуыэюяіїєѣ]+"), KANA = Pattern.compile("[\u3041-\u3096\u30a1-\u30fa\u30fc]"), MARKS = Pattern.compile("[\u0300-\u036f]");

    /** 0 when it cannot be told (kanji have no reading to count from). */
    public static int of(String line, String lang) {
        String s = line.toLowerCase(Locale.ROOT);
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= '\u4e00' && s.charAt(i) <= '\u9fff') return 0;
        int kana = 0, small = 0;
        Matcher k = KANA.matcher(s);
        while (k.find()) { kana++; if ("ゃゅょぁぃぅぇぉャュョァィゥェォ".contains(k.group())) small++; }
        if (kana > s.replaceAll("\\s", "").length() / 2) return kana - small;
        s = MARKS.matcher(Normalizer.normalize(s, Normalizer.Form.NFD)).replaceAll("");
        if (lang.equals("la")) s = s.replaceAll("(?<=[aeiouy])m(?=\\W+h?[aeiouy])", "");
        if (lang.matches("it|es|pt|la")) s = s.replaceAll("(?<=[aeiouy])\\W+h?(?=[aeiouy])", "");
        Matcher v = VOWELS.matcher(s);
        int n = 0;
        while (v.find()) n++;
        return n;
    }
}
