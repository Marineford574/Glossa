package com.batchmine.pocket.core;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which video a card was made from, and at which second (25 Dec 2026). The names of the picture and sound of a card made on the PC hold both
 * ("one_piece_0007_12m03s450ms.webp"); a card made on the phone, and older ones, say it in their source line ("One Piece 0007 12:03").
 */
public final class CardSource {
    private static final Pattern STAMP = Pattern.compile("([\\p{L}\\p{M}\\p{N}_\\-]+?)_(\\d{2,3})m(\\d\\d)s(\\d{3})ms"),
            LINE = Pattern.compile("^\\s*(.+?)\\s*(?:\\|\\|\\s*(\\d+):(\\d\\d)|\\s(?:(\\d+):)?(\\d{1,2}):(\\d\\d))\\s*$");

    /** The video's name as its files have it (TAG), or its title; the second AT; EXACT: to the millisecond. */
    public final String tag, title;
    public final double at;
    public final boolean exact;

    private CardSource(String tag, String title, double at, boolean exact) { this.tag = tag; this.title = title; this.at = at; this.exact = exact; }

    /** From the fields of a note; null when the card is not from a video. */
    public static CardSource of(String[] fields) {
        for (String f : fields) {
            Matcher m = STAMP.matcher(f);
            if (m.find()) return new CardSource(m.group(1).toLowerCase(Locale.ROOT), "", num(m.group(2)) * 60 + num(m.group(3)) + num(m.group(4)) / 1000.0, true);
        }
        for (String f : fields) {
            if (f.length() > 300) continue;
            Matcher m = LINE.matcher(bare(f));
            if (m.matches()) return new CardSource("", m.group(1), m.group(2) != null ? num(m.group(2)) * 60 + num(m.group(3)) : num(m.group(4)) * 3600 + num(m.group(5)) * 60 + num(m.group(6)), false);
        }
        return null;
    }

    private static int num(String s) { return s == null ? 0 : Integer.parseInt(s); }

    /** Is it the video with this file name? */
    public boolean is(String file) {
        String stem = file.replaceAll("\\.[^.]+$", "");
        if (!tag.isEmpty()) return tag(stem).equals(tag);
        return plain(stem).equals(plain(title)) || plain(stem.replaceAll("\\s*\\[[\\w-]{11}]$", "")).equals(plain(title));
    }

    /** As the PC names a card's files after its video. */
    static String tag(String stem) { return stem.replaceAll("[^\\p{L}\\p{M}\\p{N}_\\-]", "_").toLowerCase(Locale.ROOT); }

    static String plain(String s) { return bare(s).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").trim().toLowerCase(Locale.ROOT); }

    /** A field as it is read: without its tags, sounds and pictures. */
    public static String bare(String html) {
        return AnkiCard.unescape(html.replaceAll("\\{\\{c\\d+::(.*?)(::[^}]*)?\\}\\}", "$1").replaceAll("(?i)<br\\s*/?>|</(div|p|li)>", " ").replaceAll("(?is)<(style|script|rt|rp)\\b.*?</\\1>", "").replaceAll("<[^>]+>", "").replaceAll("\\[(sound|anki):[^\\]]*]", "").replace("&nbsp;", " "))
                .replaceAll("\\s+", " ").trim();
    }

    /** The line of the subtitles the card was made from: the one nearest to its second whose words are on it; null when none is. */
    public static Subs.Cue line(java.util.List<Subs.Cue> cues, CardSource s, String[] fields) {
        StringBuilder b = new StringBuilder(" ");
        for (String f : fields) b.append(plain(f)).append(' ');
        String card = b.toString();
        int best = -1;
        for (int i = 0; i < cues.size(); i++) {
            Subs.Cue c = cues.get(i);
            if (Math.abs(c.start - s.at) > (s.exact ? 1.6 : 3.5) || !on(card, c)) continue;
            if (best < 0 || Math.abs(c.start - s.at) < Math.abs(cues.get(best).start - s.at)) best = i;
        }
        if (best < 0) return null;
        int lo = best, hi = best;
        while (lo > 0 && hi - lo < 4 && cues.get(lo).start - cues.get(lo - 1).end < 4 && on(card, cues.get(lo - 1))) lo--;
        while (hi + 1 < cues.size() && hi - lo < 4 && cues.get(hi + 1).start - cues.get(hi).end < 4 && on(card, cues.get(hi + 1))) hi++;
        StringBuilder t = new StringBuilder();
        for (int i = lo; i <= hi; i++) t.append(t.length() > 0 ? " " : "").append(cues.get(i).text.replaceAll("\\s+", " ").trim());
        return new Subs.Cue(cues.get(lo).start, Math.min(cues.get(hi).end, cues.get(lo).start + 25), t.toString());
    }

    private static boolean on(String card, Subs.Cue c) { String p = plain(c.text); return p.length() > 1 && card.contains(" " + p + " "); }
}
