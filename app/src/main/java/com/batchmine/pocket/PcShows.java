package com.batchmine.pocket;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.Shows;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The series of the PC as its Watch page has them (27 Dec 2026): which seasons belong together, their names and order, the names of the episodes,
 *  the details and which pictures there are. Kept on the phone. A PC without /api/pocket/shows: nothing here, and a series is what its folder is. */
final class PcShows {
    private PcShows() { }

    static final class Season {
        final Show show;
        final String sid, key, label;
        final int at;                                          // its place in the show
        final Map<String, Object> meta;
        private final List<Object> pics;
        private final String v;

        Season(Show show, int at, Map<String, Object> m) {
            this.show = show; this.at = at;
            sid = Json.str(m.get("sid"), ""); key = Json.str(m.get("key"), ""); label = Json.str(m.get("label"), "");
            meta = Json.obj(m.get("meta")); pics = Json.arr(m.get("pics")); v = Json.str(m.get("v"), "").replaceAll("\\W", "");
        }

        /** The pictures there are of KINDS ("tall", "wide", "card"), in this order, as PcPics names them. A new picture on the PC has a new name here. */
        List<String> pics(String... kinds) {
            List<String> out = new ArrayList<>();
            for (String k : kinds) if (pics.contains(PcPics.KINDS.get(k))) out.add(k + ":" + sid + "." + v);
            return out;
        }

        /** "S2" for "Season 2", else its name. */
        String brief() {
            Matcher m = NUMBERED.matcher(label);
            return m.matches() ? "S" + Integer.parseInt(m.group(1)) : label;
        }

        /** The number of a "Season 2", else that of ELSE. */
        int number(int other) {
            Matcher m = NUMBERED.matcher(label);
            return m.matches() ? Integer.parseInt(m.group(1)) : other;
        }
    }

    private static final Pattern NUMBERED = Pattern.compile("(?i)\\s*(?:season|staffel|stagione|sezona|saison|temporada|s)\\s*0*(\\d{1,2})\\s*");

    static final class Show {
        final String id, name;
        final boolean completed;
        final List<Season> seasons = new ArrayList<>();

        Show(Map<String, Object> m) {
            id = Json.str(m.get("id"), ""); name = Json.str(m.get("name"), "?"); completed = Json.bool(m.get("completed"), false);
            for (Object o : Json.arr(m.get("seasons"))) seasons.add(new Season(this, seasons.size(), Json.obj(o)));
        }
    }

    /** Where a video stands: its season, its place there, its number and name on the PC's page. */
    static final class Place {
        final Season season;
        final int at, num;
        final String title;
        final boolean before;                                  // before the episode you began the series with: not counted

        Place(Season season, int at, Map<String, Object> m) {
            this.season = season; this.at = at;
            num = (int) Json.num(m.get("num"), -1);
            String t = Json.str(m.get("title"), "").trim();
            title = t.matches("(?i)(episode|ep\\.?)?\\s*\\d+") ? "" : t;      // (only its number: that is said anyway)
            before = Json.bool(m.get("before"), false);
        }

        Shows.Ep ep(Shows.Ep of) { return num < 0 ? of : new Shows.Ep(of.show, season.number(of.season), num); }
    }

    static final class All {
        final List<Object> raw;
        final Map<String, Place> places = new HashMap<>();       // by the id of a video
        final Map<String, Season> seasons = new HashMap<>();     // by its sid
        final Map<String, Show> shows = new HashMap<>();

        All(List<Object> raw) {
            this.raw = raw;
            for (Object o : raw) {
                Show s = new Show(Json.obj(o));
                if (s.id.isEmpty() || s.seasons.isEmpty()) continue;
                shows.put(s.id, s);
                List<Object> ss = Json.arr(Json.obj(o).get("seasons"));
                for (Season x : s.seasons) {
                    seasons.put(x.sid, x);
                    List<Object> eps = Json.arr(Json.obj(ss.get(x.at)).get("eps"));
                    for (int i = 0; i < eps.size(); i++) { Map<String, Object> e = Json.obj(eps.get(i)); places.put(Json.str(e.get("id"), ""), new Place(x, i, e)); }
                }
            }
        }
    }

    private static final Map<String, All> KEPT = new HashMap<>();

    private static File file(String lang) { return new File(App.get().dir("pclists"), "shows_" + lang + ".json"); }

    static All of(String lang) {
        synchronized (KEPT) {
            All a = KEPT.get(lang);
            if (a == null) {
                List<Object> raw;
                try { raw = Json.arr(Json.parse(new String(Files.readAllBytes(file(lang).toPath()), StandardCharsets.UTF_8))); }
                catch (IOException | RuntimeException e) { raw = new ArrayList<>(); }
                KEPT.put(lang, a = new All(raw));
            }
            return a;
        }
    }

    /** What the PC answered. -> whether it is something new. Not on the screen's thread. */
    static boolean take(String lang, List<Object> raw) {
        String js = Json.write(raw);
        if (js.equals(Json.write(of(lang).raw))) return false;
        All a = new All(raw);
        try { Files.write(file(lang).toPath(), js.getBytes(StandardCharsets.UTF_8)); } catch (IOException e) { App.get().report("the PC's series were not kept", e); }
        synchronized (KEPT) { KEPT.put(lang, a); }
        return true;
    }

    static void forgetForTest() { synchronized (KEPT) { KEPT.clear(); } }
}
