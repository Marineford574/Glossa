package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The languages, once (24 Dec 2026): code, English name, own name, the tag speech services want. A new language is one line here. */
public final class Lang {
    private Lang() { }

    /** The first ones are those Glossa teaches, in the order the choice shows them. */
    private static final String[][] TABLE = {
            {"it", "Italian", "italiano", "it-IT"}, {"de", "German", "Deutsch", "de-DE"}, {"fr", "French", "français", "fr-FR"}, {"es", "Spanish", "español", "es-ES"},
            {"hr", "Croatian", "hrvatski", "hr-HR"}, {"pt", "Portuguese", "português", "pt-PT"}, {"nl", "Dutch", "Nederlands", "nl-NL"}, {"ja", "Japanese", "日本語", "ja-JP"},
            {"ru", "Russian", "русский", "ru-RU"}, {"hu", "Hungarian", "magyar", "hu-HU"}, {"bg", "Bulgarian", "български", "bg-BG"}, {"sk", "Slovak", "slovenčina", "sk-SK"},
            {"sl", "Slovenian", "slovenščina", "sl-SI"}, {"la", "Latin", "latina", "la"}, {"grc", "Ancient Greek", "ἑλληνική", "el-GR"}, {"en", "English", "English", "en-US"},
            // the app meets these in subtitles and dictionaries
            {"pl", "Polish", "polski", "pl-PL"}, {"cs", "Czech", "čeština", "cs-CZ"}, {"sr", "Serbian", "srpski", "sr-RS"}, {"bs", "Bosnian", "bosanski", "bs-BA"},
            {"sv", "Swedish", "svenska", "sv-SE"}, {"da", "Danish", "dansk", "da-DK"}, {"no", "Norwegian", "norsk", "nb-NO"}, {"fi", "Finnish", "suomi", "fi-FI"},
            {"tr", "Turkish", "Türkçe", "tr-TR"}, {"ro", "Romanian", "română", "ro-RO"}, {"uk", "Ukrainian", "українська", "uk-UA"}, {"el", "Greek", "ελληνικά", "el-GR"},
            {"zh", "Chinese", "中文", "zh-CN"}, {"ko", "Korean", "한국어", "ko-KR"}, {"ar", "Arabic", "العربية", "ar-SA"}};
    private static final int TAUGHT = 16;
    private static final Map<String, String[]> BY = new HashMap<>();
    static { for (String[] r : TABLE) BY.put(r[0], r); }

    /** The languages Glossa teaches. */
    public static final List<String> LEARN;
    static {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < TAUGHT; i++) l.add(TABLE[i][0]);
        LEARN = Collections.unmodifiableList(l);
    }

    /** "Hungarian"; the code itself in capitals for one that is not in the table. */
    public static String name(String code) { String[] r = BY.get(code); return r != null ? r[1] : code == null ? "" : code.toUpperCase(java.util.Locale.ROOT); }

    /** "magyar": the language's name for itself. */
    public static String own(String code) { String[] r = BY.get(code); return r != null ? r[2] : ""; }

    /** "hu-HU" (what Android's voices and Azure's speech service are asked for). */
    public static String tag(String code) { String[] r = BY.get(code); return r != null ? r[3] : code; }

    /** A line for choosing it: "Hungarian" with "magyar · HU" below. */
    public static String line(String code) {
        String[] r = BY.get(code);
        return r == null ? code.toUpperCase(java.util.Locale.ROOT) : r[1] + "\n" + (r[2].equals(r[1]) ? "" : r[2] + " · ") + code.toUpperCase(java.util.Locale.ROOT);
    }

    public static String[] lines(String[] codes) {
        String[] out = new String[codes.length];
        for (int i = 0; i < codes.length; i++) out[i] = line(codes[i]);
        return out;
    }

    /** The language names a dictionary's title may hold: {code, name, own name}. */
    static List<String[]> names() { return Arrays.asList(TABLE); }

    /** What to choose from: FIRST (the ones in use, those of the dictionaries and the PC), then the others Glossa teaches; each once. */
    public static String[] choice(java.util.Collection<String> first) {
        java.util.LinkedHashSet<String> s = new java.util.LinkedHashSet<>();
        for (String c : first) if (c != null && c.matches("[a-z]{2,8}")) s.add(c);
        s.addAll(LEARN);
        return s.toArray(new String[0]);
    }
}
