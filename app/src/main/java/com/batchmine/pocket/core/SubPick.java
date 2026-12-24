package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which of the subtitles that were found belong to an episode, the likeliest first (24 Dec 2026). When a whole season is fetched nobody looks at
 * the names, so only those that surely are for this episode of this series stay; among them the ones cut like the video file ("BluRay", its group)
 * come first, because their times fit.
 */
public final class SubPick {
    private SubPick() { }

    private static final Pattern MANY = Pattern.compile("(?i)s(\\d{1,2})[ ._-]*e(\\d{1,3})[ ._]*-[ ._]*(?:s\\d{1,2}[ ._-]*)?e?(\\d{1,3})(?!\\d|p)");
    private static final Pattern ONE = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])(?:s(\\d{1,2})[ ._-]*e(\\d{1,3})|(\\d{1,2})x(\\d{2,3}))(?!\\d)");
    private static final Pattern SEASON = Pattern.compile("(?i)(?<![\\p{L}\\p{N}])(?:s|season|staffel|stagione|sezona|saison|temporada)[ ._-]*(\\d{1,2})(?![\\p{L}\\p{N}])");
    private static final String[][] CUTS = {{"bluray", "bdrip", "brrip", "bdremux", "bd"}, {"web", "webrip", "webdl", "amzn", "nf", "dsnp", "hulu", "max", "atvp"}, {"hdtv", "pdtv", "tvrip", "dvb"}, {"dvd", "dvdrip"}};
    private static final Set<String> SMALL = new HashSet<>(Arrays.asList("the", "a", "an", "of", "and", "la", "il", "le", "der", "die", "das", "und"));

    /** RESULTS for the episode SEASON/EPISODE (season 0: the file does not say) of SHOW, whose file is called VIDEO. */
    public static List<Map<String, Object>> order(List<Map<String, Object>> results, String show, int season, int episode, String video) {
        List<Map<String, Object>> out = new ArrayList<>();
        List<Integer> points = new ArrayList<>();
        for (Map<String, Object> r : results) {
            if (!fits(r, show, Math.max(1, season), episode)) continue;
            int p = points(r, video), k = 0;
            while (k < out.size() && points.get(k) >= p) k++;
            out.add(k, r); points.add(k, p);
        }
        return out;
    }

    private static int number(Object o) {
        if (o instanceof Number) return ((Number) o).intValue();
        try { return o == null ? -1 : Integer.parseInt(String.valueOf(o).trim()); } catch (NumberFormatException e) { return -1; }
    }

    static boolean fits(Map<String, Object> r, String show, int season, int episode) {
        String name = Json.str(r.get("name"), "");
        int s = number(r.get("season")), e = number(r.get("episode"));
        boolean pack = Boolean.TRUE.equals(r.get("full_season"));
        if (s > 0 && s != season) return false;
        Matcher m = MANY.matcher(name);
        if (m.find()) {
            if (Integer.parseInt(m.group(1)) != season || episode < Integer.parseInt(m.group(2)) || episode > Integer.parseInt(m.group(3))) return false;
            pack = true;
        } else if ((m = ONE.matcher(name)).find()) {
            int ns = Integer.parseInt(m.group(1) != null ? m.group(1) : m.group(3)), ne = Integer.parseInt(m.group(1) != null ? m.group(2) : m.group(4));
            if (ns != season || ne != episode) return false;
            e = ne;
        } else if ((m = SEASON.matcher(name)).find()) {
            if (Integer.parseInt(m.group(1)) != season) return false;
            if (e <= 0) pack = true;
        }
        if (!pack && e != episode) return false;                          // another one, or it does not say which
        // SubDL and Jimaku look the series up in their own list; Podnapisi only looks for the words
        return !Json.str(r.get("source"), "").equals("Podnapisi") || same(show, Json.str(r.get("title"), "")) || same(show, Shows.of(name + ".srt").show);
    }

    /** Whether both are the same title ("Dark" is not "Dark Matter"; a year, a country and small words do not count). */
    static boolean same(String a, String b) {
        Set<String> x = new HashSet<>(words(a)), y = new HashSet<>(words(b));
        for (Set<String> s : Arrays.asList(x, y)) s.removeIf(w -> SMALL.contains(w) || w.matches("(19|20)\\d\\d|us|uk"));
        return x.equals(y) && !y.isEmpty();
    }

    private static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        for (String w : Plain.of(s).toLowerCase(Locale.ROOT).replace("web-dl", "webdl").replace("blu-ray", "bluray").replaceAll("['’]", "").split("[^\\p{L}\\p{N}]+")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    private static int cut(Set<String> w) {
        for (int k = 0; k < CUTS.length; k++) for (String x : CUTS[k]) if (w.contains(x)) return k;
        return -1;
    }

    private static int points(Map<String, Object> r, String video) {
        String name = Json.str(r.get("name"), "");
        List<String> v = words(video.replaceAll("\\.vlink$", "").replaceAll("\\.[A-Za-z0-9]{2,4}$", ""));
        Set<String> n = new HashSet<>(words(name)), vs = new HashSet<>(v);
        int p = 0, a = cut(vs), b = cut(n);
        if (a >= 0 && b >= 0) p += a == b ? 20 : -15;
        String group = v.isEmpty() || !video.contains("-") ? "" : v.get(v.size() - 1);
        if (group.length() > 2 && n.contains(group)) p += 30;                   // made for this very file
        if (Boolean.TRUE.equals(r.get("hi"))) p -= 6;                           // "[door creaks]"
        if (Json.str(r.get("source"), "").equals("OpenSubtitles")) p -= 8;        // only a few downloads a day
        p += (int) Math.min(5, Math.log10(Math.max(1, Json.num(r.get("downloads"), 1))));
        return p;
    }

    /** Whether TEXT can be the subtitles of a video of DUR seconds (0: not known): the lines are enough and end where the video does, not after it. */
    public static boolean plausible(String text, double dur) {
        List<Subs.Cue> cs = Subs.parse(text);
        if (cs.size() < 10) return false;
        double last = 0;
        for (Subs.Cue c : cs) last = Math.max(last, c.start);
        return dur <= 0 || last <= dur + 45 && last >= dur * 0.5;
    }
}
