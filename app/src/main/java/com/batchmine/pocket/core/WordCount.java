package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * How many words of its language a book has, and how many of them you have read (26 Dec 2026). An English introduction, notes or a translation in a schoolbook do not count:
 * by the letters for Greek, Cyrillic and Japanese, by the small words of a sentence (the, and, of …) for the others. The PC has the same in glossa_wordcount.py.
 */
public final class WordCount {
    /** Words of the book's language in every paragraph, added up: upTo[c][p] = those before paragraph p of chapter c, in that chapter. */
    private final int[][] upTo;
    private final int[] before;                    // the words of all chapters before this one
    public final int total, other;                 // other: words in another language, not counted

    private WordCount(int[][] upTo, int other) {
        this.upTo = upTo; this.other = other;
        before = new int[upTo.length + 1];
        for (int i = 0; i < upTo.length; i++) before[i + 1] = before[i] + upTo[i][upTo[i].length - 1];
        total = before[upTo.length];
    }

    public int chapter(int c) { return before[c + 1] - before[c]; }

    /** The words before paragraph P of chapter C. */
    public int read(int c, int p) {
        if (c < 0) return 0;
        if (c >= upTo.length) return total;
        return before[c] + upTo[c][Math.max(0, Math.min(p, upTo[c].length - 1))];
    }

    /** "481,204" */
    public static String say(int n) { return String.format(Locale.ROOT, "%,d", n); }

    public static WordCount of(Book b, String lang) {
        int[][] up = new int[b.chapters.size()][];
        int other = 0;
        for (int c = 0; c < up.length; c++) {
            List<String> ps = b.chapters.get(c).paras;
            up[c] = new int[ps.size() + 1];
            boolean[] foreign = {false};                                     // a short line ("Notes", "page 3") goes with what stands before it; the first ones with what follows
            if (letters(lang) == null) for (String p : ps) { int v = verdict(words(p, 0, p.length()), lang); if (v != 0) { foreign[0] = v < 0; break; } }
            for (int p = 0; p < ps.size(); p++) { int[] n = count(ps.get(p), lang, foreign); up[c][p + 1] = up[c][p] + n[0]; other += n[1]; }
        }
        return new WordCount(up, other);
    }

    // ---------------------------------------------------------------- one paragraph
    // Read letter by letter: Android's patterns took many seconds for a novel of half a million words (28 Dec 2026).
    private static boolean letter(int cp) {
        if (cp < 128) return cp >= 'a' && cp <= 'z' || cp >= 'A' && cp <= 'Z';
        if (Character.isLetter(cp)) return true;
        int t = Character.getType(cp);
        return t == Character.NON_SPACING_MARK || t == Character.COMBINING_SPACING_MARK || t == Character.ENCLOSING_MARK;
    }

    private static int letters(String s, int i, int to) { while (i < to) { int cp = s.codePointAt(i); if (!letter(cp)) break; i += Character.charCount(cp); } return i; }

    /** The words of S from FROM to TO: letters, also with an apostrophe between or after them (l'été, po'). */
    static List<String> words(String s, int from, int to) {
        List<String> out = new ArrayList<>();
        for (int i = from; i < to; ) {
            int e = letters(s, i, to);
            if (e == i) { i += Character.charCount(s.codePointAt(i)); continue; }
            while (e < to && (s.charAt(e) == '\'' || s.charAt(e) == '’')) { int f = letters(s, e + 1, to); if (f == e + 1) { e++; break; } e = f; }
            out.add(s.substring(i, e));
            i = e;
        }
        return out;
    }

    private static final String ENDS = ".!?…", AFTER = "\"'»”’)]";

    /** Where the sentence that begins at I ends, with its marks. */
    private static int sentence(String s, int i) {
        int n = s.length();
        while (i < n && ENDS.indexOf(s.charAt(i)) >= 0) i++;                  // (left over from before)
        while (i < n && ENDS.indexOf(s.charAt(i)) < 0) i++;
        while (i < n && ENDS.indexOf(s.charAt(i)) >= 0) i++;
        while (i < n && AFTER.indexOf(s.charAt(i)) >= 0) i++;
        return i;
    }

    private static boolean in(String w, Character.UnicodeScript... of) {
        for (int i = 0; i < w.length(); ) {
            int cp = w.codePointAt(i);
            if (cp >= 0x370) { Character.UnicodeScript x = Character.UnicodeScript.of(cp); for (Character.UnicodeScript y : of) if (x == y) return true; }
            i += Character.charCount(cp);
        }
        return false;
    }

    /** {words in LANG, words in another language}. FOREIGN carries over from the paragraph before to one too short to tell. */
    static int[] count(String text, String lang, boolean[] foreign) {
        if (lang.equals("ja") || lang.equals("zh")) return japanese(text);
        int[] n = new int[2];
        Character.UnicodeScript own = letters(lang);
        if (own != null) { for (String w : words(text, 0, text.length())) n[in(w, own) ? 0 : 1]++; return n; }
        int all = verdict(words(text, 0, text.length()), lang);
        if (all != 0) foreign[0] = all < 0;
        for (int i = 0; i < text.length(); ) {
            int e = sentence(text, i), strange = 0;
            List<String> ws = words(text, i, e);
            i = e;
            if (ws.isEmpty()) continue;
            for (String w : ws) if (in(w, Character.UnicodeScript.GREEK, Character.UnicodeScript.CYRILLIC) || Ja.isJa(w)) strange++;
            int v = ws.size() < 6 ? 0 : verdict(ws, lang);                    // a longer sentence speaks for itself: a quotation, a gloss
            n[v < 0 || v == 0 && foreign[0] ? 1 : 0] += ws.size() - strange;
            n[1] += strange;
        }
        return n;
    }

    private static int[] japanese(String text) {
        int[] n = new int[2];
        int run = 0;
        for (int[] w : Subs.words(text)) {
            String s = text.substring(w[0], w[1]);
            if (!Ja.isJa(s)) { n[1]++; continue; }
            if (Ja.LISTED != null) n[0]++; else run += s.length();             // no dictionary to cut it by: about two signs a word
        }
        n[0] += (run + 1) / 2;
        return n;
    }

    private static Character.UnicodeScript letters(String lang) {
        switch (lang) {
            case "grc": case "el": return Character.UnicodeScript.GREEK;
            case "ru": case "bg": case "uk": case "sr": case "mk": return Character.UnicodeScript.CYRILLIC;
            case "ko": return Character.UnicodeScript.HANGUL;
            case "ar": return Character.UnicodeScript.ARABIC;
            default: return null;
        }
    }

    /** The small words of a language. Two languages are told apart by those only one of them has. */
    private static final Map<String, Set<String>> SMALL = new HashMap<>();
    private static void small(String lang, String words) { SMALL.put(lang, new HashSet<>(Arrays.asList(words.split(" ")))); }
    static {
        small("en", "the and of to a in that is was he for it with as his on be at by had not are but from or have an they which one you were her all she there would their we him been has when who will more no if out so what up its about into than them can only other some could these two may then do any my now such like our over me even most made after also did many before must through where much your way down should because each just those how too very this i");
        small("de", "der die das und ist in den von zu mit sich auf für nicht ein eine als auch es an werden aus er hat dass sie nach wird bei einer um am sind noch wie einem über einen so zum war haben nur oder aber vor zur bis mehr durch man sein wurde sei ich wir ihr mich mir dich dir ihm ihn uns doch schon wenn was hatte dem des im denn da dann ihre seine kein keine");
        small("fr", "le la les de des du et un une est que qui dans en pour pas sur au plus par je il elle nous vous ils se ce son sa ses avec ne mais comme ou où si leur aux cette ces était été être avait sont ont tout bien même sans lui y mon ma mes votre notre très fait");
        small("it", "il la di che e è un una in per non sono con si da come le dei del della al alla nel nella gli lo i ma più anche se mi ti ci ne questo questa quello era ha ho essere o su tra fra delle degli dal dalla ai alle sua suo loro cui così già poi quando perché chi tutto aveva no sì");
        small("es", "el la de que y en un una los las se del al por con no su para es lo como más pero sus le ya o este sí porque esta entre cuando muy sin sobre también me hasta hay donde quien desde todo nos durante todos uno les ni contra otros ese eso ante ellos e esto mí antes algunos qué unos yo otro era había");
        small("pt", "o a de que e do da em um uma os as se na no por mais não para com como mas ao ele das à seu sua ou quando muito nos já eu também só pelo pela até isso ela entre depois sem mesmo aos seus quem nas me esse eles você essa num nem suas meu às minha numa pelos foi era são está há");
        small("nl", "de het een en van in is dat op te zijn met voor niet aan er om hij ook als dan maar bij nog uit of was worden door naar heeft hebben ze zij ik je we wat over deze die dit zo kan geen wel had haar hem hun mijn toen werd tot");
        small("hr", "i u je se na da su za od s a sa ne o kao koji koja koje bio bila to što ili po iz ali će te do samo više kako ako jer još već nije sam si smo ste bi ga mu joj ih im me mi ti on ona oni bilo sve kad gdje ovo taj ta");
        small("sl", "in je v na da se za so ki pa z s ne o kot bi po od iz tudi sem ni še ali le ter pri če do bil bila bilo kaj ko tako kako že zelo samo ker mi ti on ona to ga mu jo jih");
        small("sk", "a v na je sa že to s z do o ako aj so sú za pre od po ale by si som ktorý ktorá ktoré bol bola bolo jeho jej len alebo pri tak ich keď nie čo už ho mu mi ešte");
        small("hu", "a az és hogy nem egy is ez van volt csak már meg de mint el ki én te ő ha azt ezt vagy még minden sem így kell lehet majd mert nagyon ami aki volna lesz");
        small("la", "et in est non ad ut cum quod qui sed si ex de per ab enim quae aut nec hoc sunt esse ac atque etiam quam eius a me te se tibi mihi nam iam erat autem tamen neque quid nunc eum id ita sic quo ille haec illa sine pro inter post ante suum sua nihil omnia tum ubi");
    }
    private static final Set<String> NONE = new HashSet<>();
    /** What an introduction or notes may be in. */
    private static final String[] GUESTS = {"en", "de", "fr", "it", "es", "hr"};
    private static final List<String> SLAVIC = Arrays.asList("hr", "sl", "sk", "cs", "pl", "bs");

    /** 1: LANG, -1: another language, 0: nothing to tell it by. */
    private static int verdict(List<String> words, String lang) {
        List<String> ws = new ArrayList<>(words.size());
        for (String x : words) {
            String w = x.toLowerCase(Locale.ROOT);
            if (w.indexOf('\'') < 0 && w.indexOf('’') < 0) ws.add(w);
            else for (String y : w.replace('’', '\'').split("'")) if (!y.isEmpty()) ws.add(y);
        }
        Set<String> own = SMALL.getOrDefault(lang, NONE);
        int mine = 0;
        for (String w : ws) if (own.contains(w)) mine++;
        boolean guest = false;
        for (String g : GUESTS) {
            if (g.equals(lang) || g.equals("hr") && SLAVIC.contains(lang)) continue;
            Set<String> its = SMALL.get(g);
            int a = 0, b = 0;
            for (String w : ws) { boolean x = own.contains(w), y = its.contains(w); if (x && !y) a++; else if (y && !x) b++; }
            if (b >= 2 && b > 2 * a && b * 8 >= ws.size()) guest = true;
        }
        return guest ? -1 : mine >= 2 ? 1 : 0;
    }
}
