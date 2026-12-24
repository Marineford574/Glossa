package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One side of an Anki card as a page (24 Dec 2026). AnkiDroid hands over the side already filled in, with its style; its sounds stand in it as
 * [anki:play:q:0] (older AnkiDroid: [sound:name]) and the card's files come as one list, pictures first, then the sounds of the question and the answer.
 */
public final class AnkiCard {
    private AnkiCard() { }

    private static final Pattern PLAY = Pattern.compile("\\[anki:play:([qa]):(\\d+)]"), SOUND = Pattern.compile("\\[sound:([^\\]]+)]"),
            TYPE = Pattern.compile("\\[\\[type:[^\\]]*]]");

    /** Where a page gets its files from (nothing is asked of the internet for it). */
    public static final String BASE = "https://glossa.invalid/";

    public static boolean isSound(String name) { return name.toLowerCase(Locale.ROOT).matches(".*\\.(mp3|ogg|oga|opus|wav|m4a|aac|flac|3gp|spx|mp4|webm|mkv)"); }

    /** The sounds of SIDE in the order they are played: those of the answer are its own (not the question's again). MEDIA: the card's files. */
    public static List<String> sounds(String question, String answer, boolean back, List<String> media) {
        List<String> all = new ArrayList<>(), out = new ArrayList<>();
        for (String m : media) if (isSound(m)) all.add(m);
        String side = back ? own(answer) : question;
        Matcher s = SOUND.matcher(side);
        while (s.find()) add(out, unescape(s.group(1)));
        int asked = count(question, 'q');
        Matcher p = PLAY.matcher(side);
        while (p.find()) {
            if (back && p.group(1).equals("q")) continue;                          // the question's, shown again on the back
            String n = named(p.group(1).charAt(0), Integer.parseInt(p.group(2)), asked, all);
            if (n != null) add(out, n);
        }
        return out;
    }

    private static void add(List<String> l, String s) { if (!l.contains(s)) l.add(s); }

    private static int count(String side, char c) {
        int n = 0;
        Matcher p = PLAY.matcher(side);
        while (p.find()) if (p.group(1).charAt(0) == c) n = Math.max(n, Integer.parseInt(p.group(2)) + 1);
        return n;
    }

    /** A sound that is on both sides is in the list once, so the answer's number may be past the end. */
    private static String named(char side, int i, int asked, List<String> all) {
        if (all.isEmpty()) return null;
        int k = side == 'q' ? i : asked + i;
        return k < all.size() ? all.get(k) : i < all.size() ? all.get(i) : all.get(all.size() - 1);
    }

    /** The back without the front that most cards repeat above the line. */
    private static String own(String answer) {
        Matcher m = Pattern.compile("(?i)<hr[^>]*id\\s*=\\s*[\"']?answer[\"']?[^>]*>").matcher(answer);
        return m.find() ? answer.substring(m.end()) : answer;
    }

    static String unescape(String s) { return s.replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&"); }

    /** The whole page. ORD: which card of the note (its style may differ); PLAY: the small sign for a sound; its link is glossa://play/<name>. */
    public static String page(String question, String answer, boolean back, List<String> media, int ord, boolean dark, String bg, String fg) {
        String side = back ? answer : question;
        List<String> all = new ArrayList<>();
        for (String m : media) if (isSound(m)) all.add(m);
        int asked = count(question, 'q');
        StringBuffer b = new StringBuffer();
        Matcher p = PLAY.matcher(side);
        while (p.find()) p.appendReplacement(b, Matcher.quoteReplacement(sign(named(p.group(1).charAt(0), Integer.parseInt(p.group(2)), asked, all))));
        p.appendTail(b);
        Matcher s = SOUND.matcher(b.toString());
        b = new StringBuffer();
        while (s.find()) s.appendReplacement(b, Matcher.quoteReplacement(sign(unescape(s.group(1)))));
        s.appendTail(b);
        String body = TYPE.matcher(b).replaceAll(""), night = dark ? " nightMode night_mode" : "";
        return "<!doctype html><html class=\"mobile android linux js" + night + "\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                + "<style>html{background:" + bg + "}body{margin:0;padding:14px 16px 28px;background:" + bg + ";color:" + fg + ";font-family:sans-serif;overflow-wrap:break-word}"
                + "img{max-width:100%;height:auto;max-height:55vh}#typeans{display:none}"
                + "a.glossa-play{display:inline-flex;width:40px;height:40px;margin:4px;border-radius:50%;border:1.5px solid currentColor;align-items:center;justify-content:center;text-decoration:none;color:inherit;opacity:.75;vertical-align:middle}"
                + "a.glossa-play:after{content:\"\";margin-left:3px;border-style:solid;border-width:7px 0 7px 12px;border-color:transparent transparent transparent currentColor}</style></head>"
                + "<body class=\"card card" + (ord + 1) + night + "\"><div id=\"qa\">" + body + "</div>"
                + (back ? "<script>(function(){var a=document.getElementById('answer');if(a)a.scrollIntoView()})()</script>" : "") + "</body></html>";
    }

    private static String sign(String name) {
        if (name == null) return "";
        String to;
        try { to = java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20"); } catch (java.io.UnsupportedEncodingException e) { return ""; }
        return "<a class=\"glossa-play\" href=\"glossa://play/" + to + "\" aria-label=\"Play the sound\"></a>";
    }

    /** "<\u206810\u2069m" and the like as they are read: without the marks for the direction of the text. */
    public static String when(String s) { return s == null ? "" : s.replaceAll("[\u2066-\u2069\u200e\u200f]", "").trim(); }
}
