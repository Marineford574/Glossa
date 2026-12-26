package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
            if (letters(lang) == null) for (String p : ps) { int v = verdict(WORD.matcher(p), lang); if (v != 0) { foreign[0] = v < 0; break; } }
            for (int p = 0; p < ps.size(); p++) { int[] n = count(ps.get(p), lang, foreign); up[c][p + 1] = up[c][p] + n[0]; other += n[1]; }
        }
        return new WordCount(up, other);
    }

    // ---------------------------------------------------------------- one paragraph
    private static final Pattern SENTENCE = Pattern.compile("[^.!?…]+[.!?…]*[\"'»”’)\\]]*"), WORD = Pattern.compile("[\\p{L}\\p{M}]+(?:['’][\\p{L}\\p{M}]+)*['’]?");

    /** {words in LANG, words in another language}. FOREIGN carries over from the paragraph before to one too short to tell. */
    static int[] count(String text, String lang, boolean[] foreign) {
        if (lang.equals("ja") || lang.equals("zh")) return japanese(text);
        if (letters(lang) != null) {
            Pattern own = letters(lang);
            int[] n = new int[2];
            Matcher m = WORD.matcher(text);
            while (m.find()) n[own.matcher(m.group()).find() ? 0 : 1]++;
            return n;
        }
        int[] n = new int[2];
        int all = verdict(WORD.matcher(text), lang);
        if (all != 0) foreign[0] = all < 0;
        Matcher s = SENTENCE.matcher(text);
        while (s.find()) {
            int words = 0, strange = 0;
            Matcher m = WORD.matcher(s.group());
            while (m.find()) { words++; if (GREEK.matcher(m.group()).find() || CYRILLIC.matcher(m.group()).find() || Ja.isJa(m.group())) strange++; }
            if (words == 0) continue;
            int v = words < 6 ? 0 : verdict(WORD.matcher(s.group()), lang);      // a longer sentence speaks for itself: a quotation, a gloss
            n[v < 0 || v == 0 && foreign[0] ? 1 : 0] += words - strange;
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

    private static final Pattern GREEK = Pattern.compile("\\p{IsGreek}"), CYRILLIC = Pattern.compile("\\p{IsCyrillic}"), HAN = Pattern.compile("\\p{IsHangul}"), ARABIC = Pattern.compile("\\p{IsArabic}");

    private static Pattern letters(String lang) {
        switch (lang) {
            case "grc": case "el": return GREEK;
            case "ru": case "bg": case "uk": case "sr": case "mk": return CYRILLIC;
            case "ko": return HAN;
            case "ar": return ARABIC;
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
    /** What an introduction or notes may be in. */
    private static final String[] GUESTS = {"en", "de", "fr", "it", "es", "hr"};
    private static final List<String> SLAVIC = Arrays.asList("hr", "sl", "sk", "cs", "pl", "bs");

    /** 1: LANG, -1: another language, 0: nothing to tell it by. */
    private static int verdict(Matcher m, String lang) {
        List<String> ws = new ArrayList<>();
        while (m.find()) for (String w : m.group().toLowerCase(Locale.ROOT).split("['’]")) if (!w.isEmpty()) ws.add(w);
        Set<String> own = SMALL.getOrDefault(lang, new HashSet<>());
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
