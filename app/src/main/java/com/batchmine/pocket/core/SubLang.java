package com.batchmine.pocket.core;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The language of a subtitle file: from its name ("x.de.srt", "x.German.ass", "x_eng.forced.srt"), and how an old file in it is written. */
public final class SubLang {
    private SubLang() { }

    /** code, then the other ways it is written; the ones of five letters and more count anywhere in a name, short ones only at its end. */
    private static final String[] KNOWN = {
            "de ger deu german deutsch", "en eng english", "it ita italian italiano", "hr hrv scr croatian hrvatski", "fr fre fra french français francais",
            "es spa spanish español espanol castellano", "ja jpn jp japanese", "pt por portuguese português portugues", "nl dut nld dutch nederlands", "ru rus russian",
            "la lat latin", "grc", "el ell gre greek", "hu hun hungarian magyar", "bg bul bulgarian", "sk slk slo slovak", "sl slv slovenian slovene",
            "pl pol polish polski", "cs cze ces czech", "sv swe swedish svenska", "da dan danish dansk", "no nor nob norwegian norsk", "fi fin finnish suomi",
            "tr tur turkish", "ro rum ron romanian", "uk ukr ukrainian", "sr srp serbian", "bs bos bosnian", "zh chi zho chinese", "ko kor korean", "ar ara arabic"};
    private static final Map<String, String> CODE = new HashMap<>();
    static { for (String k : KNOWN) { String[] w = k.split(" "); for (String x : w) CODE.put(x, w[0]); } }

    /** What may stand after the language: "x.it.forced.srt", "x.en.sdh.srt". */
    private static final Set<String> AFTER = new HashSet<>(Arrays.asList("forced", "sdh", "cc", "hi", "full", "sub", "subs", "subtitles", "default", "utf", "whisper"));
    private static final Set<String> REGION = new HashSet<>(Arrays.asList("br", "pt", "us", "gb", "uk", "au", "ca", "es", "mx", "la", "de", "at", "ch", "fr", "it", "cn", "tw", "hk", "jp", "latn", "cyrl"));
    private static final Pattern WORD = Pattern.compile("\\p{L}+");

    /** The language code, or "sub" when the name does not tell. */
    public static String guess(String name) {
        String n = name.toLowerCase(Locale.ROOT).replaceFirst("\\.[^.]+$", "");
        List<int[]> w = new java.util.ArrayList<>();
        Matcher m = WORD.matcher(n);
        while (m.find()) w.add(new int[]{m.start(), m.end()});
        int i = w.size() - 1;
        while (i > 0 && AFTER.contains(n.substring(w.get(i)[0], w.get(i)[1]))) i--;
        if (i > 0) {                                                          // (the first word is the title's)
            String last = n.substring(w.get(i)[0], w.get(i)[1]), before = n.substring(w.get(i - 1)[0], w.get(i - 1)[1]);
            char sign = n.charAt(w.get(i)[0] - 1);
            if (i > 1 && REGION.contains(last) && CODE.containsKey(before) && before.length() < 4 && (sign == '-' || sign == '_') && w.get(i)[0] == w.get(i - 1)[1] + 1
                    && "._-[(".indexOf(n.charAt(w.get(i - 1)[0] - 1)) >= 0) return CODE.get(before);      // pt-BR, zh-Hans
            if (CODE.containsKey(last) && (last.length() > 4 || "._-[(".indexOf(sign) >= 0)) return CODE.get(last);
        }
        for (; i >= 0; i--) {
            String x = n.substring(w.get(i)[0], w.get(i)[1]);
            if (x.length() > 4 && CODE.containsKey(x)) return CODE.get(x);
        }
        return "sub";
    }

    /** The language the name tells, else ELSE. */
    public static String of(String name, String otherwise) { String g = guess(name); return g.equals("sub") ? otherwise : g; }

    /** The language of a video with subtitles in these: one the app teaches first, English (often the translation) last. "" = not known. */
    public static String ofVideo(Collection<String> found) {
        for (String g : found) if (LEARN.contains(g)) return g;
        for (String g : found) if (!g.equals("sub") && !g.equals("en")) return g;
        return found.contains("en") ? "en" : "";
    }
    private static final Set<String> LEARN = new HashSet<>(Arrays.asList("it", "de", "fr", "es", "hr", "pt", "nl", "ja", "ru", "la", "grc"));

    /** What a file that is not Unicode is most likely written in. */
    static String charset(String lang) {
        switch (lang == null ? "" : lang) {
            case "hr": case "bs": case "sl": case "sr": case "cs": case "sk": case "pl": case "hu": case "ro": return "windows-1250";
            case "ru": case "bg": case "uk": return "windows-1251";
            case "el": case "grc": return "windows-1253";
            case "tr": return "windows-1254";
            case "ar": return "windows-1256";
            case "ja": return "Shift_JIS";
            case "zh": return "GB18030";
            case "ko": return "EUC-KR";
            default: return "windows-1252";
        }
    }
}
