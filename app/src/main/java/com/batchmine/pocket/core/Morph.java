package com.batchmine.pocket.core;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Forms of a word by rule (22 Dec 2026), for the ones no dictionary table lists: "word ending → ending of the dictionary form". The answers are only
 * guesses: Dictionaries takes those that are headwords of a dictionary, so a wrong one costs nothing. Also the pieces of German separable verbs
 * and compounds, and the comparison of spellings without their accents.
 */
public final class Morph {
    private Morph() { }

    private static final Map<String, String[]> RULES = new HashMap<>();

    static {
        // each "ending ending … > ending of the dictionary form, …"; the longest ending that fits comes first
        RULES.put("it", new String[]{
                "ando ato ata ati ate avo avi ava avamo avate avano ai asti ammo aste arono assi asse assero ano o i a > are",
                "erò erai erà eremo erete eranno erei eresti erebbe eremmo ereste erebbero > are,ere", "iamo iate ino > are,ere,ire", "hiamo hi hino herò herà herai herei herebbe > are",
                "endo uto uta uti ute evo evi eva evamo evate evano ei esti é emmo este erono ete ono o i e a > ere", "endo ito ita iti ite ivo ivi iva ivamo ivate ivano ii isti ì immo iste irono isco isci isce iscono irò irai irà iremo irete iranno irei irebbe ono o i e a > ire",
                "issimo issima issimi issime > o,e", "he > a", "hi > o,a", "i > o,e,io,a", "e > a,ia", "a > o", "ie > ia", "ci > co", "gi > go"});
        RULES.put("es", new String[]{
                "ando ado ada ados adas aba abas ábamos abais aban é aste ó amos asteis aron aré arás ará aremos aréis arán aría arías aríamos arían ara aras aran ase o as a áis an e es emos éis en > ar",
                "iendo ido ida idos idas ía ías íamos íais ían í iste ió imos isteis ieron iera ieras ieran o es e emos éis en a as amos áis an > er,ir", "eré erás erá eremos eréis erán ería erían > er", "iré irás irá iremos iréis irán iría irían imos ís > ir",
                "qué quen que > car", "gué guen gue > gar", "cé cen ce > zar", "ísimo ísima ísimos ísimas > o,e,", "ces > z", "ones > ón", "iones > ión", "as os a > o", "es s > ,e"});
        RULES.put("fr", new String[]{
                "e es ons ez ent é ée és ées er ais ait ions iez aient ai as a âmes âtes èrent erai eras era erons erez eront erais erait eraient ant > er", "eons eant eais eait eaient > er",
                "is it issons issez issent i ie ies issais issait issaient irai iras ira irons irez iront irais irait issant isse > ir", "s t ons ez ent u ue us ues is it ais ait aient rai ras ra rons rez ront rais rait ant > re",
                "aux > al,ail,au", "eaux > eau", "euse euses > eux,eur", "ive ives > if", "elle elles > el", "enne ennes > en", "ère ères > er", "s x e es > "});
        RULES.put("en", new String[]{"ies ied ier iest > y", "ves > f,fe", "ing ed er est > ,e", "es > ,e", "s d r st > ", "ily > y", "ly > ,le"});
        RULES.put("de", new String[]{"test tet ten te st est et t e end ende enden endes ender > en,n", "sten ster stes stem ste > ", "eren erer eres erem ere er en em es e > ,e", "n s ns > ", "ern er > ", "innen > in"});
        RULES.put("pt", new String[]{"ando ado ada ados adas ava avas avam ei ou aste amos aram arei ará arão aria o as a am e es em > ar", "endo ido ida ia iam i eu iu este emos eram erei erá o es e em a as am > er,ir", "ões ães > ão", "ais > al", "s es > ", "a as os > o"});
    }

    /** Dictionary forms WORD could be a form of, the likeliest first (not checked against any dictionary). */
    public static List<String> guesses(String word, String lang) {
        String w = word.toLowerCase(Locale.ROOT);
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (w.length() < 3 || w.indexOf(' ') >= 0) return new ArrayList<>();
        if ("de".equals(lang)) german(w, out);
        String[] rules = RULES.get(lang);
        if (rules != null) for (int len = Math.min(8, w.length() - 2); len > 0; len--) {
            String end = w.substring(w.length() - len), stem = w.substring(0, w.length() - len);
            for (String r : rules) {
                int gt = r.indexOf('>');
                if (!(" " + r.substring(0, gt)).contains(" " + end + " ")) continue;
                for (String to : r.substring(gt + 1).trim().split(",", -1)) {
                    out.add(stem + to);
                    if ("en".equals(lang) && stem.length() > 2 && stem.charAt(stem.length() - 1) == stem.charAt(stem.length() - 2)) out.add(stem.substring(0, stem.length() - 1) + to);   // stopped -> stop
                    if ("it".equals(lang) && end.startsWith("h")) out.add(stem + to);
                    if ("de".equals(lang)) { String plain = noUmlaut(stem); if (!plain.equals(stem)) out.add(plain + to); }       // Häuser -> Haus, fährt -> fahren
                }
            }
        }
        if ("de".equals(lang)) { out.add(w + "en"); out.add(w + "n"); }           // mach! -> machen, sammel -> sammeln
        out.remove(w);
        return new ArrayList<>(out);
    }

    public static final List<String> DE_PREFIXES = Arrays.asList("auseinander", "entgegen", "gegenüber", "herunter", "hinunter", "zusammen", "zurecht", "herüber", "hinüber", "vorüber", "dazwischen", "fertig", "herauf",
            "heraus", "herein", "hervor", "hinauf", "hinaus", "hinein", "hinzu", "voraus", "vorbei", "voran", "zurück", "herum", "heran", "herab", "hinab", "umher", "wieder", "weiter", "nieder", "kennen", "statt", "teil", "fest", "frei", "fort", "heim", "hoch", "nahe", "dabei", "davon",
            "durch", "empor", "über", "unter", "nach", "auf", "aus", "bei", "dar", "ein", "her", "hin", "los", "mit", "vor", "weg", "ab", "an", "da", "um", "zu");
    private static final Set<String> DE_PRE = new HashSet<>(DE_PREFIXES);

    private static void german(String w, Set<String> out) {
        for (String p : DE_PREFIXES) {                                    // anzurufen -> anrufen, eingekauft -> einkaufen
            if (!w.startsWith(p) || w.length() < p.length() + 5) continue;
            String r = w.substring(p.length());
            if (r.startsWith("zu") && r.endsWith("n")) out.add(p + r.substring(2));
            if (r.startsWith("ge")) for (String v : participle(r)) out.add(p + v);
        }
        if (w.startsWith("ge") && w.length() > 5) out.addAll(participle(w));
    }

    private static List<String> participle(String w) {
        List<String> out = new ArrayList<>();
        for (String e : new String[]{"tes", "ter", "ten", "tem", "te", "et", "t"}) if (w.endsWith(e) && w.length() - e.length() > 4) {
            String s = w.substring(2, w.length() - e.length());
            out.add(s + "en");
            out.add(s + "n");
            if (e.equals("et")) out.add(s + "en");
        }
        for (String e : new String[]{"en", "ene", "enen", "ener", "enes", "enem"}) if (w.endsWith(e) && w.length() - e.length() > 4) out.add(w.substring(2, w.length() - e.length()) + "en");      // gefahren -> fahren
        return out;
    }

    static String noUmlaut(String s) { return s.replace("äu", "au").replace('ä', 'a').replace('ö', 'o').replace('ü', 'u'); }

    /** WORD without accents, in lower case, ß as ss: two spellings of one word are the same here. */
    public static String fold(String s) {
        String d = Normalizer.normalize(s.toLowerCase(Locale.ROOT).replace('’', '\''), Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder(d.length());
        for (int i = 0; i < d.length(); i++) {
            char c = d.charAt(i);
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            if (c == 'ß') b.append("ss"); else if (c == 'œ') b.append("oe"); else if (c == 'æ') b.append("ae"); else if (c == 'đ') b.append('d'); else b.append(c);
        }
        return b.toString();
    }

    /** The stress marks of learners' books off (чита́ть, amāre): the spelling dictionaries use; й, ё, è and ö stay. */
    static String noStress(String s) {
        boolean cyr = false, macron = false;
        for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); cyr |= c >= 0x400 && c < 0x530; macron |= "āēīōūȳăĕĭŏŭĀĒĪŌŪ\u0304\u0306".indexOf(c) >= 0; }
        if (!cyr && !macron) return s;
        String d = Normalizer.normalize(s, Normalizer.Form.NFD);
        return Normalizer.normalize(d.replaceAll(cyr ? "[\u0300\u0301]" : "[\u0304\u0306]", ""), Normalizer.Form.NFC);
    }

    /** How many letters differ (a swap of two neighbours counts once); more than MAX: MAX + 1. */
    static int distance(String a, String b, int max) {
        if (Math.abs(a.length() - b.length()) > max) return max + 1;
        int[] p2 = null, p = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int[] c = new int[b.length() + 1];
            c[0] = i;
            int best = i;
            for (int j = 1; j <= b.length(); j++) {
                c[j] = Math.min(Math.min(c[j - 1], p[j]) + 1, p[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                if (p2 != null && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) c[j] = Math.min(c[j], p2[j - 2] + 1);
                best = Math.min(best, c[j]);
            }
            if (best > max) return max + 1;
            p2 = p;
            p = c;
        }
        return p[b.length()];
    }

    /** The other half of a German separable verb in SENTENCE: for the verb WORD {verb, particle at the end of its clause}, for the particle one pair
     *  for each word before it that could be the verb. Empty: none. */
    static List<String[]> separated(String sentence, String word) {
        List<String[]> out = new ArrayList<>();
        List<int[]> ws = Subs.words(sentence);
        for (int i = 0; i < ws.size(); i++) {
            String t = sentence.substring(ws.get(i)[0], ws.get(i)[1]);
            if (!t.equalsIgnoreCase(word)) continue;
            int from = i, to = i;                                          // the clause: up to the next comma or stop on each side
            while (from > 0 && plain(sentence, ws.get(from - 1)[1], ws.get(from)[0])) from--;
            while (to + 1 < ws.size() && plain(sentence, ws.get(to)[1], ws.get(to + 1)[0])) to++;
            String last = sentence.substring(ws.get(to)[0], ws.get(to)[1]).toLowerCase(Locale.ROOT);
            if (!DE_PRE.contains(last) || to == from) continue;
            for (int k = i == to ? from : i; k < (i == to ? to : i + 1); k++) {
                String v = sentence.substring(ws.get(k)[0], ws.get(k)[1]);
                if (k > from && Character.isUpperCase(v.charAt(0))) continue;               // a noun inside the clause
                out.add(new String[]{v, last});
            }
        }
        return out;
    }

    private static boolean plain(String s, int a, int b) {
        for (int i = a; i < b; i++) if (",.;:!?…–—()\n".indexOf(s.charAt(i)) >= 0) return false;
        return true;
    }
}
