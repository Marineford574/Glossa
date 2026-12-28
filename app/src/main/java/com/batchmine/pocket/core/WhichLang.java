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

/** Which of your languages a short text is in: by its alphabet, its small words and its special letters. */
public final class WhichLang {
    private WhichLang() { }

    private static final Map<String, Set<String>> SMALL = new HashMap<>();
    private static final Map<String, String> LETTERS = new HashMap<>();
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}]+");
    private static final String CYRILLIC = "ru uk bg sr", GREEK = "el grc";

    private static void put(String l, String letters, String words) { SMALL.put(l, new HashSet<>(Arrays.asList(words.split(" ")))); LETTERS.put(l, letters); }

    static {
        put("it", "ìò", "il lo la i gli le un una uno di del della dei delle da dal dalla in nel nella con su per tra fra e ed o ma se che chi non è sono era ha hanno ho mi ti si ci vi come più anche questo questa quello quella c'è perché quando dove cosa molto suo sua");
        put("de", "äöüß", "der die das den dem des ein eine einen einem einer und oder aber nicht ist sind war hat haben ich du er sie es wir ihr mich dich sich mit von zu zum zur im in auf für an als auch wie wenn dass noch nur so aus bei nach über vor durch um was wer sein seine");
        put("fr", "êëœùçîûà", "le la les un une des du de d l et ou mais ne pas est sont était a ont ai je tu il elle nous vous ils elles me te se ce cette ces que qui dans sur avec pour par plus au aux en son sa ses comme où quand très");
        put("es", "ñ¿¡áíóú", "el la los las un una unos de del y o pero no es son era ha han he yo tú él ella que quien en con por para se me te lo su sus como más muy al está están cuando donde este esta hay ya sin");
        put("pt", "ãõçâê", "o a os as um uma de do da dos das e ou mas não é são era eu tu ele ela que quem em no na nos nas com por para se me te seu sua como mais muito ao está quando onde este esta já sem você");
        put("ro", "ăâîșțşţ", "și si un o de la în pe cu din nu este sunt era a au am eu tu el ea noi voi ei că care ce mai dar sau se mă te îl îi lui ei acest această când unde foarte pentru ca să");
        put("en", "", "the a an of to in on at for with and or but not is are was were be has have had i you he she it we they that this which who what when where how as by from his her their");
        put("nl", "ĳ", "de het een van en of maar niet is zijn was heeft hebben ik je jij hij zij wij we ze u dat die dit in op met voor te om aan bij als ook nog naar er uit door over wat wie waar mijn");
        put("la", "āēīōūȳ", "et in ad non est sunt erat esse qui quae quod cum sed ut si ex ab de a e per aut nec neque enim autem ego tu is ea id hic haec hoc ille illa me te se nos vos iam atque ac quam quid nunc tum ubi");
        put("hu", "őűöüáéíóú", "a az egy és vagy de nem van volt hogy ez az én te ő mi ti ők meg is csak ha már még mint el ki fel le mert aki ami itt ott nagyon");
        put("hr", "čćđšž", "je i u na se da ne su za od s sa kao ali ili što koji koja koje bio bila nije sam si smo ste ja ti on ona mi vi oni to ovaj taj iz do po kad kada gdje još samo već");
        put("sl", "čšž", "je in v na se da ne so za od s z kot ali pa ki bil bila ni sem si smo ste jaz ti on ona mi vi oni to ta iz do po ko kjer še samo že tudi");
        put("sk", "ľĺŕôäčďťňž", "je a v na sa že nie sú za od s so ako ale alebo čo ktorý ktorá ktoré bol bola som si sme ste ja ty on ona my vy oni to ten z do po keď kde ešte len už aj");
        put("cs", "řěůčďťňž", "je a v na se že ne jsou za od s jako ale nebo co který která které byl byla není jsem jsi jsme jste já ty on ona my vy oni to ten z do po když kde ještě jen už i");
        put("pl", "ąęłńśźżć", "jest i w na się że nie są za od z jak ale lub co który która które był była jestem ja ty on ona my wy oni to ten do po kiedy gdzie jeszcze tylko już też");
        put("ru", "ыэё", "и в не на я что он с как это по но она его за от из у же вы так мы был была бы если они ты мне");
        put("uk", "іїєґ", "і в не на я що він з як це по але вона його за від із у ж ви так ми був була би якщо вони ти мені та");
        put("bg", "ъ", "и в не на аз че той с как това по но тя го за от из у ще вие така ние беше е са да се ли ти съм си");
        put("sr", "ђјљњћџ", "и у не на ја да он са као то по али она га за од из је су се ви тако ми био била би ако они ти сам");
    }

    /** Every language it can tell. */
    public static List<String> all() { List<String> l = new ArrayList<>(SMALL.keySet()); l.addAll(Arrays.asList("el", "grc", "ja")); return l; }

    private static final List<String> ENGLISH_TOO = Arrays.asList("in war an die am is as me no on to so was hat du de".split(" "));      // "Cooking in War" is not German

    /** The language of a short line such as a title, only when nothing speaks against it: two small words of one language and more than of any other. "" otherwise. */
    public static String sure(String line) {
        String l = of(line, all(), "-");
        if (l.isEmpty() || !SMALL.containsKey(l)) return l;
        int top = 0, next = 0;
        List<String> ws = new ArrayList<>();
        for (Matcher m = WORD.matcher(line.toLowerCase(Locale.ROOT)); m.find(); ) ws.add(m.group());
        for (Map.Entry<String, Set<String>> e : SMALL.entrySet()) {
            int n = 0;
            for (String w : ws) if (w.length() > 1 && e.getValue().contains(w) && (e.getKey().equals("en") || !ENGLISH_TOO.contains(w))) n++;
            if (e.getKey().equals(l)) top = n; else next = Math.max(next, n);
        }
        return top >= 2 && top > next ? l : "";
    }

    /** One of MINE, or "" when the text does not say (NOW is then the better guess). */
    public static String of(String text, List<String> mine, String now) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        int greek = 0, cyr = 0, ja = 0, all = 0;
        for (int i = 0; i < t.length(); ) {
            int c = t.codePointAt(i);
            i += Character.charCount(c);
            if (!Character.isLetter(c)) continue;
            all++;
            Character.UnicodeScript s = Character.UnicodeScript.of(c);
            if (s == Character.UnicodeScript.GREEK) greek++;
            else if (s == Character.UnicodeScript.CYRILLIC) cyr++;
            else if (s == Character.UnicodeScript.HAN || s == Character.UnicodeScript.HIRAGANA || s == Character.UnicodeScript.KATAKANA) ja++;
        }
        if (all == 0) return "";
        boolean g = greek * 2 > all, k = cyr * 2 > all, j = ja * 2 > all;
        if (j) return mine.contains("ja") ? "ja" : "";
        if (g) {
            if (GREEK.contains(now)) return now;
            boolean old = Pattern.compile("[\\u1F00-\\u1FFF]").matcher(t).find();
            for (String l : old ? new String[]{"grc", "el"} : new String[]{"el", "grc"}) if (mine.contains(l)) return l;
            return "";
        }
        Set<String> words = new HashSet<>();
        Matcher m = WORD.matcher(t);
        while (m.find()) words.add(m.group());
        String best = "";
        double top = 0, next = 0;
        for (String l : mine) {
            if (l.equals("ja") || GREEK.contains(l) || Arrays.asList(CYRILLIC.split(" ")).contains(l) != k) continue;
            Set<String> small = SMALL.get(l);
            double n = k ? 0.1 : 0;
            if (small != null) for (String w : words) if (small.contains(w)) n += 1;
            String own = LETTERS.get(l);
            if (own != null) for (int i = 0; i < own.length(); i++) if (t.indexOf(own.charAt(i)) >= 0) n += 0.7;
            if (l.equals(now)) n += 0.3;                                       // a tie goes to the language you are in
            if (n > top) { next = top; top = n; best = l; } else if (n > next) next = n;
        }
        return top >= (k ? 0.1 : 0.6) && top > next ? best : "";
    }
}
