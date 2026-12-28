package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Chapters as a printed table of contents has them (26 Dec 2026): "Erstes Kapitel: Viele Begegnungen" instead of "ERSTES KAPITEL", and "ZWEITER TEIL: …", "DRITTES BUCH" as headings
 * between them. Many books only number their chapters in their list; the name stands in the text under the number, and the part on a page of its own or over the first chapter.
 * The text and the number of chapters stay as they are (bookmarks and the place you are at count on them): only Chapter.title, over and gap change.
 * The PC has the same in glossa_toc.py, with the same test cases (coretest/toc-cases.json).
 */
public final class Toc {
    private Toc() { }

    static final int NONE = 0, CHAPTER = 1, PART = 2;

    /** "Drittes Kapitel. Die Brücke": what it is, its label ("Drittes Kapitel") and its name ("Die Brücke", empty when there is none). */
    static final class Label {
        final int kind;
        final String label, name;
        final boolean number;                      // only a number, "3" or "III."
        Label(int kind, String label, String name, boolean number) { this.kind = kind; this.label = label; this.name = name; this.number = number; }
        boolean bare() { return kind != NONE && name.isEmpty(); }
    }

    private static final Label NO = new Label(NONE, "", "", false);

    private static Set<String> set(String words) { return new HashSet<>(Arrays.asList(words.split(" "))); }

    // all of these as Plain.of writes them: small letters, no accents
    private static final Set<String> CHAPTERS = set("kapitel chapter capitolo chapitre capitulo poglavlje poglavje hoofdstuk глава fejezet kapitola caput capitulum κεφαλαιον κεφαλαιο canto");
    private static final Set<String> PARTS = set("teil buch band part book volume parte libro partie livre tome tomo dio knjiga deel boek часть част книга том resz konyv kotet cast diel kniha knjiga del liber pars volumen βιβλιον βιβλιο μεροσ");
    private static final Set<String> ARTICLES = set("der die das the il lo la le el o a de het");
    private static final Pattern ROMAN = Pattern.compile("m{0,3}(cm|cd|d?c{0,3})(xc|xl|l?x{0,3})(ix|iv|v?i{0,4})"), DIGITS = Pattern.compile("\\d{1,3}(st|nd|rd|th|er|re|e|eme|os?|as?)?");
    /** Any letter. Android's Pattern refuses the flag UNICODE_CHARACTER_CLASS, and Java's own \\w knows only a to z without it. */
    private static final String LETTER = "[\\p{L}\\p{N}_]";
    /** First, second … in the languages of the app: "Erstes Kapitel", "Capitolo primo". */
    private static final Pattern ORDINAL = Pattern.compile("(" + String.join("|",
            "(erst|zweit|dritt|viert|funft|sechst|siebent|siebt|acht|neunt|zehnt|elft|zwolft|\\w+zehnt|\\w+(zig|ssig|hundert)st)(e|er|es|en|em)",
            "first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|eleventh|twelfth|\\w+teenth|\\w+tieth|(twen|thir|for|fif)ty-\\w+",
            "(prim|second|terz|quart|quint|sest|settim|ottav|non|decim|\\w+(esim|ecim))[oaie]",
            "premiere?|deuxieme|\\w+ieme|(primer|segund|tercer|cuart|sext|septim|octav|noven|primeir|terceir|quart|setim|oitav)[oa]?",
            "(prim|secund|terti|quart|quint|sext|septim|octav|non|decim|\\w*decim|\\w+[ce]sim)(us|a|um|i|o|ae)",
            "(prv|drug|trec|tret|cetvrt|cetrt|stvrt|pet|piat|sest|siest|sedm|siedm|osm|devet|deviat|deset|desiat|\\w+(naest|najst|nast|deset|dset|dsat))(i|a|o|e|ia|y|ji|ja|je)|druhy|druha|tretia",
            "eerste|tweede|derde|vierde|vijfde|zesde|zevende|achtste|negende|tiende|elfde|twaalfde|\\w+tiende|\\w+tigste",
            "(перв|втор|трет|четверт|пят|шест|седьм|восьм|девят|десят|\\w+надцат|двадцат|тридцат|първ|четвърт|пет|седм|осм|девет|десет|\\w+надесет)(ая|ии|ыи|ои|ья|ое|ье|а|и|о|я)",
            "elso|masodik|harmadik|negyedik|otodik|hatodik|hetedik|nyolcadik|kilencedik|tizedik|(tizen|huszon|harminc)\\w+ik|huszadik",
            "(πρωτ|δευτερ|τριτ|τεταρτ|πεμπτ|εκτ|εβδομ|ογδο|ενατ|δεκατ|ενδεκατ|δωδεκατ)(οσ|η|ον|ο|α)|[α-ω]{1,3}['ʹ΄´]").replace("\\w", LETTER) + ")");
    /** One, two …: only after the word, "Kapitel eins" ("un libro" is a book, not the first one). */
    private static final Pattern CARDINAL = Pattern.compile(("eins|zwei|drei|vier|funf|sechs|sieben|acht|neun|zehn|elf|zwolf|\\w+zehn|\\w+zig"
            + "|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|\\w+teen|(twen|thir|for|fif|six|seven|eigh|nine)ty"
            + "|uno|due|tre|quattro|cinque|sei|sette|otto|nove|dieci|\\w+dici|dici\\w+|venti\\w*|trenta\\w*|quaranta\\w*"
            + "|un|deux|trois|quatre|cinq|sept|huit|neuf|dix|onze|douze|treize|quatorze|quinze|seize|vingt(-\\w+)?"
            + "|dos|tres|cuatro|cinco|seis|siete|ocho|diez|once|doce|trece|catorce|quince|veinte|dois|quatro|sete|oito|dez").replace("\\w", LETTER));
    private static final Pattern JA = Pattern.compile("^(第\\s*[0-9０-９一二三四五六七八九十百〇]+\\s*([章話回節]|[部巻編篇]))\\s*[：:　 ]*(.*)$");
    private static final Pattern WORD = Pattern.compile("\\S+"), BETWEEN = Pattern.compile("^[\\s:.,\\-–—·|/]+");

    private static String bareWord(String s) { return Plain.of(s).replaceAll("^[\\p{P}\\s&&[^'ʹ]]+|[\\p{P}\\s&&[^'ʹ]]+$", ""); }

    /** 3, 3rd, III; small letters are a word ("Libro di …"). */
    private static boolean number(String w, String raw) { return !w.isEmpty() && (DIGITS.matcher(w).matches() || ROMAN.matcher(w).matches() && raw.equals(raw.toUpperCase(Locale.ROOT))); }

    private static boolean counts(String w, String raw, boolean after) { return number(w, raw) || ORDINAL.matcher(w).matches() || after && CARDINAL.matcher(w).matches(); }

    static Label parse(String text) {
        String s = text == null ? "" : text.trim();
        if (s.isEmpty() || s.length() > 140) return NO;
        Matcher j = JA.matcher(s);
        if (j.matches()) return new Label("章話回節".contains(j.group(2)) ? CHAPTER : PART, j.group(1), j.group(3).trim(), false);
        List<int[]> at = new ArrayList<>();
        List<String> w = new ArrayList<>(), raw = new ArrayList<>();
        Matcher m = WORD.matcher(s);
        while (m.find() && at.size() < 6) { at.add(new int[]{m.start(), m.end()}); raw.add(m.group()); w.add(bareWord(m.group())); }
        int n = w.size(), kind = NONE, end = 0;                              // end: how many words the label has
        int first = n > 2 && ARTICLES.contains(w.get(0)) ? 1 : 0;            // "Das erste Buch"
        if (kind(w.get(first)) != NONE) {                                    // "Kapitel 3", "Chapter Twenty One"
            int k = first + 1;
            while (k < n && k <= first + 3 && counts(w.get(k), raw.get(k), true) && !closed(s, at.get(k - 1))) k++;
            if (k > first + 1) { kind = kind(w.get(first)); end = k; }
        } else {                                                              // "3. Kapitel", "Erstes Buch", "Vigésimo primero capítulo"
            int k = first;
            while (k < n && k < first + 3 && counts(w.get(k), raw.get(k), false)) k++;
            if (k > first && k < n && kind(w.get(k)) != NONE) { kind = kind(w.get(k)); end = k + 1; }
            else if (n == 2 && CHAPTERS.contains(w.get(1)) && !ARTICLES.contains(w.get(0))) { kind = CHAPTER; end = 2; }      // "Letztes Kapitel"
        }
        if (kind == NONE) return n == 1 && number(w.get(0), raw.get(0)) ? new Label(CHAPTER, s, "", true) : NO;
        int to = at.get(end - 1)[1];
        String label = s.substring(0, to).replaceAll("[\\s:.,\\-–—·|/]+$", ""), rest = s.substring(to);
        String name = BETWEEN.matcher(rest).replaceFirst("").trim();
        if (!name.isEmpty() && (!closed(s, at.get(end - 1)) && Character.isLowerCase(name.charAt(0)) || name.length() > 60 && name.endsWith("."))) return NO;      // "Zweiter Teil des Weges …": a sentence
        return new Label(kind, label, name, false);
    }

    /** "ZWEITER TEIL", "Libro primo": a heading over chapters, not one of them. */
    public static boolean isPart(String title) { return parse(title).kind == PART; }

    /** "Drittes Kapitel: …" says itself which one it is. */
    public static boolean isNumbered(String title) { return parse(title).kind == CHAPTER; }

    /** A line of a plain text that is a heading: "Erstes Kapitel", "3. Teil: Heimkehr", not "Zweites Buch lag dort." */
    static boolean isHeading(String line) {
        Label l = parse(line);
        return l.kind != NONE && (l.bare() || ".,;!?".indexOf(line.charAt(line.length() - 1)) < 0 && !Character.isLowerCase(line.codePointAt(0)) && !line.matches(".*\\s\\d{1,4}") && line.substring(l.label.length()).matches("[:.–—·|\\-].*|\\s+[:–—·|\\-].*"));
    }

    private static int kind(String w) { return CHAPTERS.contains(w) ? CHAPTER : PARTS.contains(w) ? PART : NONE; }

    /** The word at AT ends with a sign that ends the label: "Kapitel 3: 1945". */
    private static boolean closed(String s, int[] at) { return at[1] > 0 && ":.–—-".indexOf(s.charAt(at[1] - 1)) >= 0 || s.substring(at[1]).matches("^\\s*[:–—·|\\-].*"); }

    static String join(String label, String name) {
        String l = label.replaceAll("[\\s:.,\\-–—]+$", "");
        return name.isEmpty() ? l : parse(l).number ? l + ". " + name : l + ": " + name;
    }

    private static boolean same(String a, String b) { return key(a).equals(key(b)); }
    private static String key(String s) { return Plain.of(s).replaceAll("[\\p{P}\\p{Z}\\s]+", " ").trim(); }

    // ---------------------------------------------------------------- several names for one place
    /** The entries of a table of contents that lead to the same place, from the outside in, with how deep they are: the last one is the chapter, parts and books stand over it. */
    static void name(Book.Chapter c, List<String> names, List<Integer> deep) {
        int n = names.size();
        String title = names.get(n - 1);
        int up = deep.get(n - 1);
        List<String> over = new ArrayList<>();
        for (int i = n - 2; i >= 0; i--) {
            Label e = parse(names.get(i));
            if (same(names.get(i), title)) continue;
            if (e.kind == CHAPTER && e.bare() && parse(title).kind == NONE) title = join(names.get(i), title);
            else if (e.kind == PART || deep.get(i) < up) over.add(0, names.get(i));
            up = Math.min(up, deep.get(i));
        }
        c.title = cut(title);
        c.over.addAll(together(over));
    }

    static String cut(String t) { return t.length() > 120 ? t.substring(0, 120) + "…" : t; }

    /** "ZWEITER TEIL", "DIE ZWEI TÜRME", "DRITTES BUCH": the name goes to its part. */
    private static List<String> together(List<String> l) {
        List<String> out = new ArrayList<>();
        for (String s : l) {
            int k = out.size() - 1;
            Label p = k < 0 ? NO : parse(out.get(k));
            if (p.kind == PART && p.bare() && parse(s).kind == NONE) out.set(k, cut(join(out.get(k), s)));
            else if (k < 0 || !same(out.get(k), s)) out.add(cut(s));
        }
        return out;
    }

    // ---------------------------------------------------------------- names out of the text
    private static final String ENDS = ".,;:", SAID = "„“”\"«»‹›'‘’‚-–—(「『*";

    /** Whether P may be the name of a chapter. SURE: it does not end like a sentence or a question either. */
    private static boolean nameLike(String p, boolean sure) {
        String s = p.trim();
        if (s.isEmpty() || s.length() > 90 || s.indexOf('\n') >= 0 || s.split("\\s+").length > 14 || parse(s).kind != NONE) return false;
        int a = s.codePointAt(0);
        char z = s.charAt(s.length() - 1);
        if (Character.isLowerCase(a) || !hasLetter(s) || ENDS.indexOf(z) >= 0 || SAID.indexOf(s.charAt(0)) >= 0) return false;
        return !sure || "!?…»«”“\"".indexOf(z) < 0;
    }

    private static boolean hasLetter(String s) { return s.codePoints().anyMatch(Character::isLetter); }

    static boolean caps(String s) {
        int up = 0;
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); if (Character.isLowerCase(c)) return false; if (Character.isUpperCase(c)) up++; }
        return up >= 3;
    }

    /** Makes the names of the chapters of B whole. Safe to do again. */
    public static void improve(Book b) {
        if (b.manga || b.chapters.isEmpty()) return;
        int n = b.chapters.size();
        for (Book.Chapter c : b.chapters) if (c.raw == null) c.raw = c.title;
        int[] cand = new int[n];                                             // the paragraph that may be the chapter's name, -1 = it has one or none
        for (int i = 0; i < n; i++) cand[i] = heads(b, i);
        names(b, cand);
        Map<String, String> standing = new LinkedHashMap<>();                 // a part's name is often printed over every chapter: it is shown once
        for (Book.Chapter c : b.chapters) {
            List<String> keep = new ArrayList<>();
            for (String o : c.over) {
                if (same(o, b.title)) continue;
                Label l = parse(o);
                String word = l.kind != PART ? key(o) : partWord(l.label);
                if (key(l.kind == PART ? l.label : o).equals(standing.get(word))) continue;
                standing.put(word, key(l.kind == PART ? l.label : o));
                keep.add(o);
            }
            c.over.clear();
            c.over.addAll(keep);
        }
        recase(b);
        String one = "";
        for (int i = 0; i < n; i++) {                                        // the count starts again and nobody says why: a line between them
            Book.Chapter c = b.chapters.get(i);
            Label l = parse(c.title);
            c.gap = false;
            if (l.kind != CHAPTER) continue;
            if (one.isEmpty()) one = key(l.label);
            else if (one.equals(key(l.label)) && c.over.isEmpty() && parse(b.chapters.get(i - 1).title).kind != PART) c.gap = true;
        }
    }

    /** The names and parts of FRESH, the same book read again from its file, for OLD, whose text and places stay. False: it is another book. */
    public static boolean bring(Book old, Book fresh) {
        if (old.manga || fresh.manga) return false;
        Map<String, Integer> at = new HashMap<>();                            // the first real paragraph of every chapter
        int long_ = 0, met = 0;
        for (int i = 0; i < old.chapters.size(); i++) { String k = first(old.chapters.get(i)); if (!k.isEmpty()) { long_++; at.putIfAbsent(k, i); } }
        List<String> wait = new ArrayList<>();
        Map<Integer, Book.Chapter> to = new LinkedHashMap<>();
        Map<Integer, List<String>> over = new HashMap<>();
        for (Book.Chapter c : fresh.chapters) {
            String k = first(c);
            Integer i = k.isEmpty() ? null : at.remove(k);
            wait.addAll(c.over);
            if (i == null) { if (isPart(c.title)) wait.add(c.title); continue; }
            met++;
            to.put(i, c);
            over.put(i, new ArrayList<>(wait));
            wait.clear();
        }
        if (met == 0 || met * 10 < long_ * 7) return false;
        for (Map.Entry<Integer, Book.Chapter> e : to.entrySet()) {
            Book.Chapter c = old.chapters.get(e.getKey());
            Label a = parse(c.title), b = parse(e.getValue().title);
            if (c.raw == null) c.raw = c.title;
            if (b.kind == CHAPTER || a.kind != CHAPTER && b.kind == NONE && !e.getValue().title.startsWith(fresh.title + " · ")) c.title = e.getValue().title;
            if (e.getKey() > 0 && isPart(old.chapters.get(e.getKey() - 1).title)) continue;       // a page of its own says it there already
            set(c, over.get(e.getKey()));
        }
        old.names();
        return true;
    }

    private static String first(Book.Chapter c) {
        for (int i = 0; i < c.paras.size() && i < 12; i++) if (c.paras.get(i).length() >= 80) { String k = key(c.paras.get(i)); return k.substring(0, Math.min(200, k.length())); }
        return "";
    }

    private static String partWord(String label) { for (String w : label.split("\\s+")) if (PARTS.contains(bareWord(w))) return bareWord(w); return label; }

    /** Reads the short lines a chapter starts with, and those the one before it ends with: the parts over it, its number. Returns where its name may stand. */
    private static int heads(Book b, int i) {
        Book.Chapter c = b.chapters.get(i);
        List<String> ps = c.paras;
        List<String> over = new ArrayList<>();
        if (i > 0) over.addAll(tail(b.chapters.get(i - 1)));
        Label t = parse(c.title), f = NO;
        boolean generic = c.title.isEmpty() || same(c.title, b.title) || c.title.startsWith(b.title + " · ") || c.title.equals("(untitled)");
        int k = 0, found = -1;
        List<String> parts = new ArrayList<>();
        for (; k < ps.size() && k < 8; k++) {
            String p = ps.get(k);
            if (p.length() > 100) break;
            Label l = parse(p);
            if (l.kind == CHAPTER && (!l.number || t.number || generic || k + 1 < ps.size() && same(ps.get(k + 1), c.title))) { f = l; found = k; break; }
            if (l.kind == PART) { parts.add(p); continue; }
            if (!parts.isEmpty() && parse(parts.get(parts.size() - 1)).bare() && nameLike(p, true) && !(t.kind == NONE && same(p, c.title))) { parts.add(p); continue; }
            if (k == 0 && same(p, b.title)) continue;
            break;
        }
        parts = together(parts);
        if (t.kind == PART) {
            if (found < 0) {                                                 // a page with only the part on it
                if (!parts.isEmpty()) { c.title = parts.remove(parts.size() - 1); over.addAll(parts); }
                set(c, over);
                return -1;
            }
            if (parts.isEmpty() || !same(parse(parts.get(0)).label, t.label)) parts.add(0, c.title);
            over.addAll(parts);
            set(c, over);
            c.title = f.bare() ? ps.get(found) : join(f.label, f.name);
            return f.bare() ? found + 1 : -1;
        }
        over.addAll(parts);
        set(c, over);
        if (t.kind == CHAPTER) {
            if (!t.bare()) return -1;
            if (found < 0) return parts.isEmpty() ? 0 : k;
            if (same(f.label, t.label) && !f.bare()) { c.title = cut(join(f.label, f.name)); return -1; }
            return found + 1;
        }
        if (found < 0) return -1;
        if (generic) { c.title = cut(f.bare() ? ps.get(found) : join(f.label, f.name)); return f.bare() ? found + 1 : -1; }
        if (f.bare() && found + 1 < ps.size() && same(ps.get(found + 1), c.title)) c.title = cut(join(ps.get(found), c.title));
        else if (!f.bare() && same(f.name, c.title)) c.title = cut(join(f.label, c.title));
        return -1;
    }

    /** What the text says, unless the book's own list said it already. */
    private static void set(Book.Chapter c, List<String> over) {
        List<String> all = new ArrayList<>(c.over);
        for (String o : over) {
            Label l = parse(o);
            boolean had = false;
            for (int i = 0; i < all.size() && !had; i++) {
                Label a = parse(all.get(i));
                if (!same(all.get(i), o) && !(a.kind == PART && same(a.label, l.label))) continue;
                had = true;
                if (a.bare() && !l.bare()) all.set(i, o);
            }
            if (!had) all.add(o);
        }
        c.over.clear();
        c.over.addAll(together(all));
    }

    /** The page of the next part lies at the end of a chapter when the book's list does not have it. */
    private static List<String> tail(Book.Chapter c) {
        List<String> ps = c.paras;
        int n = ps.size(), from = -1;
        for (int k = n - 1; k >= Math.max(1, n - 5); k--) {
            Label l = parse(ps.get(k));
            if (l.kind == PART) from = k;
            else if (!nameLike(ps.get(k), true)) break;
        }
        if (from < 0) return new ArrayList<>();
        for (int k = 0; k < from; k++) if (ps.get(k).length() > 100) return together(new ArrayList<>(ps.subList(from, n)));      // (after real text, not on a title page)
        return new ArrayList<>();
    }

    /** One chapter could begin with a short sentence; when most of them have a line that looks like a name, it is one. */
    private static void names(Book b, int[] cand) {
        if (!names(b, cand, false)) names(b, cand, true);
    }

    /** "Die Postkutsche." → "Die Postkutsche": older books end a name with a full stop. */
    private static String undot(String p, boolean dots) { return dots && p.endsWith(".") && !p.endsWith("..") && p.length() <= 70 ? p.substring(0, p.length() - 1) : p; }

    /** DOTS: the names may end with a full stop, like a sentence; then nearly every chapter must have one. */
    private static boolean names(Book b, int[] cand, boolean dots) {
        int bare = 0, sure = 0;
        Map<String, Integer> often = new HashMap<>();
        for (int i = 0; i < cand.length; i++) {
            if (cand[i] < 0) continue;
            List<String> ps = b.chapters.get(i).paras;
            int k = cand[i];
            if (dots && k >= ps.size()) continue;                            // a line of a contents page
            bare++;
            if (k >= ps.size()) continue;
            String p = undot(ps.get(k), dots);
            if (!nameLike(p, true)) continue;
            if (caps(p) || k + 1 < ps.size() && ps.get(k + 1).length() >= 60) sure++;
            often.merge(key(p), 1, Integer::sum);
        }
        if (sure == 0 || (dots ? bare < 4 || sure * 5 < bare * 4 : sure * 2 < bare)) return false;
        for (int i = 0; i < cand.length; i++) {
            if (cand[i] < 0) continue;
            Book.Chapter c = b.chapters.get(i);
            int k = cand[i];
            if (k + 1 >= c.paras.size()) continue;
            String name = undot(c.paras.get(k), dots);
            if (!nameLike(name, false)) continue;
            if (often.getOrDefault(key(name), 0) > 2 && often.get(key(name)) * 2 > bare) continue;         // the same line over every chapter
            if (caps(name) && k + 2 < c.paras.size() && caps(c.paras.get(k + 1)) && nameLike(c.paras.get(k + 1), true) && name.length() + c.paras.get(k + 1).length() < 90) name += " " + c.paras.get(k + 1);
            c.title = cut(join(parse(c.title).label.isEmpty() ? c.title : parse(c.title).label, name));
        }
        return true;
    }

    // ---------------------------------------------------------------- "DER RAT VON ELROND" -> "Der Rat von Elrond"
    private static final Pattern LETTERS = Pattern.compile("[\\p{L}\\p{M}]+");
    private static final Set<String> SMALL = set("a an the of and or but nor in on at to by for from with as into"),
            KLEIN = set("der die das den dem des ein eine einen einem einer eines und oder aber von vom zu zum zur in im ins an am auf aus bei beim mit nach vor uber unter durch fur gegen ohne um wie was wer wo als ist sind war wird nicht noch sich er sie es ihr sein seine da hier so wo dort dann");

    /** Names in capitals, written as the book itself writes these words inside its sentences. Parts keep their capitals: they are headings. */
    private static void recase(Book b) {
        Map<String, Map<String, Integer>> seen = new HashMap<>();
        for (Book.Chapter c : b.chapters) for (String t : loud(c)) { Matcher m = LETTERS.matcher(t); while (m.find()) seen.put(Plain.of(m.group()), new HashMap<>()); }
        if (seen.isEmpty()) return;
        for (Book.Chapter c : b.chapters) for (String p : c.paras) {
            if (caps(p)) continue;
            Matcher m = LETTERS.matcher(p);
            while (m.find()) {
                int k = m.start() - 1;
                while (k >= 0 && Character.isWhitespace(p.charAt(k))) k--;
                if (k < 0 || ".!?:…„“”\"«»‹›–—(".indexOf(p.charAt(k)) >= 0) continue;
                Map<String, Integer> f = seen.get(Plain.of(m.group()));
                if (f != null) f.merge(m.group(), 1, Integer::sum);
            }
        }
        for (Book.Chapter c : b.chapters) {
            if (loud(c).isEmpty()) continue;
            Label l = parse(c.title);
            if (l.kind != CHAPTER) { c.title = cased(c.title, false, b.lang, seen); continue; }
            c.title = join(caps(l.label) ? cased(l.label, true, b.lang, seen) : l.label, caps(l.name) ? cased(l.name, false, b.lang, seen) : l.name);
        }
    }

    /** What of a title is in capitals. */
    private static List<String> loud(Book.Chapter c) {
        List<String> out = new ArrayList<>();
        Label l = parse(c.title);
        if (l.kind == PART || l.number) return out;
        for (String t : l.kind == CHAPTER ? new String[]{l.label, l.name} : new String[]{c.title}) if (caps(t)) out.add(t);
        return out;
    }

    private static final Pattern BREAK = Pattern.compile("[.:!?—–„“\"«]");

    private static String cased(String s, boolean label, String lang, Map<String, Map<String, Integer>> seen) {
        StringBuilder out = new StringBuilder();
        Matcher m = LETTERS.matcher(s);
        int at = 0;
        boolean start = true;
        while (m.find()) {
            String w = m.group(), low = w.toLowerCase(Locale.ROOT), best = null;
            String between = s.substring(at, m.start());
            out.append(between);
            if (BREAK.matcher(between).find()) start = true;
            boolean own = lang.equals("en") && w.length() == 1 && between.matches("['’]");         // the s of "Emperor's"
            at = m.end();
            int most = 0;
            boolean exact = false;
            for (Map.Entry<String, Integer> e : seen.getOrDefault(Plain.of(w), new HashMap<>()).entrySet()) {
                boolean x = e.getKey().toUpperCase(Locale.ROOT).equals(w);                              // the same accents: rather "ou" than "où" for OU
                if (x == exact ? e.getValue() > most : x) { best = e.getKey(); most = e.getValue(); exact = x; }
            }
            boolean roman = ROMAN.matcher(low).matches() && (label || w.length() > 1 && best == null || at == w.length() && s.startsWith(".", at));
            String r;
            if (own) r = low;
            else if (roman) r = w;
            else if (lang.equals("en")) r = best != null && Character.isUpperCase(best.charAt(0)) ? best : start || !SMALL.contains(low) ? up(low) : low;
            else if (label) r = lang.equals("de") && kind(Plain.of(w)) != NONE ? up(low) : low;
            else r = best != null ? best : lang.equals("de") && !KLEIN.contains(Plain.of(low)) ? up(low) : low;
            out.append(start ? up(r) : r);
            start = false;
        }
        return out.append(s.substring(at)).toString();
    }

    private static String up(String s) { return s.isEmpty() ? s : new String(Character.toChars(Character.toTitleCase(s.codePointAt(0)))) + s.substring(Character.charCount(s.codePointAt(0))); }
}
