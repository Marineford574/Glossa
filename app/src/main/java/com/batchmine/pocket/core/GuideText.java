package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The texts of the guides, as they are written in assets/guides/*.txt:
 *
 * <pre>
 * # reader = The page of a book        its id, and its name in the list
 * group: Read                          the heading it stands under in Settings → Guides
 * on: act:Reader                       where it opens: page:… (MainActivity.pageKey), sheet:… (the title of a panel, * = anything), act:… (a screen), or a name given to Guide.on; several with ;
 * open: Reader > Contents              the way there: the first word is a page or screen (MainActivity.guideTo), then the names to tap; "hold X": a long tap,
 *                                      "wait X": only until X is there, "#word": what Guide.spot() calls so (say the way in words with "how" then)
 * how: …                               the way in words, when it is not the one of "open"
 * has: Next                            it waits until this is on the page
 *
 * ## The title of a step
 * at: Contents ; A .. B ; C+ ; D^      what is lit: a name on the screen; from A to B; C and what is under it; the card D is in;  A | B = the first that is there
 * when: Listen                         only when this is on the page
 * lang: it de                          only for these languages
 * auto: yes                            also lists the rows and buttons there, with what they say about themselves
 * The text, one paragraph to a line.
 * - Name :: what it does               a button or row, named as on the screen ("?Name": left out when it is not there; "+ …" is added to what the row says)
 * - Name :: what it does :: where      with another name to look for ("-": it is not on the screen, a movement of the finger)
 * </pre>
 */
public final class GuideText {
    private GuideText() { }

    public static final class Line {
        public final String name, says, at;
        public Line(String name, String says, String at) { this.name = name; this.says = says; this.at = at; }
    }

    public static final class Step {
        public String title = "", at = "", when = "", lang = "";
        public boolean auto;
        public final List<String> text = new ArrayList<>();
        public final List<Line> lines = new ArrayList<>();
    }

    public static final class Guide {
        public String id = "", name = "", group = "", on = "", open = "", how = "", has = "", lang = "";
        public final List<Step> steps = new ArrayList<>();

        /** Does it stand on the page KEY? */
        public boolean stands(String key) {
            for (String o : on.split("\\s*;\\s*")) {
                if (o.isEmpty()) continue;
                if (o.contains("*") ? key.matches("(?s)" + java.util.regex.Pattern.quote(o).replace("*", "\\E.*\\Q")) : o.equals(key)) return true;
            }
            return false;
        }

        /** The names to tap, one after the other, to come to its page; the first is a page. */
        public List<String> path() { return open.isEmpty() ? new ArrayList<>() : new ArrayList<>(Arrays.asList(open.split("\\s+>\\s+"))); }

        /** The way to its page in words. */
        public String how() {
            if (!how.isEmpty()) return how;
            List<String> way = path();
            way.removeIf(x -> x.startsWith("wait "));
            return String.join(" → ", way);
        }
    }

    public static List<Guide> read(String all) {
        List<Guide> out = new ArrayList<>();
        Guide g = null;
        Step s = null;
        int no = 0;
        for (String raw : all.split("\n")) {
            no++;
            String l = raw.trim();
            if (l.isEmpty() || l.startsWith("//")) continue;
            if (l.startsWith("## ")) {
                if (g == null) throw new IllegalArgumentException("line " + no + ": a step without a guide");
                g.steps.add(s = new Step());
                s.title = l.substring(3).trim();
            } else if (l.startsWith("# ")) {
                int eq = l.indexOf(" = ");
                if (eq < 0) throw new IllegalArgumentException("line " + no + ": no name: " + l);
                out.add(g = new Guide());
                g.id = l.substring(2, eq).trim();
                g.name = l.substring(eq + 3).trim();
                s = null;
            } else if (g == null) throw new IllegalArgumentException("line " + no + ": before the first guide: " + l);
            else if (s == null) {
                int c = l.indexOf(": ");
                String k = c < 0 ? "" : l.substring(0, c), v = c < 0 ? "" : l.substring(c + 2).trim();
                switch (k) {
                    case "group": g.group = v; break;
                    case "on": g.on = v; break;
                    case "open": g.open = v; break;
                    case "how": g.how = v; break;
                    case "has": g.has = v; break;
                    case "lang": g.lang = v; break;
                    default: throw new IllegalArgumentException("line " + no + ": what is this? " + l);
                }
            } else if (l.startsWith("- ")) {
                String[] p = l.substring(2).split("\\s+::\\s*", 3);
                s.lines.add(new Line(p[0].trim(), p.length > 1 ? p[1].trim() : "", p.length > 2 ? p[2].trim() : ""));
            } else if (l.startsWith("at: ")) s.at = l.substring(4).trim();
            else if (l.startsWith("when: ")) s.when = l.substring(6).trim();
            else if (l.startsWith("lang: ")) s.lang = l.substring(6).trim();
            else if (l.equals("auto: yes")) s.auto = true;
            else s.text.add(l);
        }
        return out;
    }
}
