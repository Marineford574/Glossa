package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Old spellings (25 Dec 2026): "Thür" is Tür, "étoit" is était. Old books are full of them and no dictionary has them. A few rules for each language
 * turn a word into what it could be today; only what a dictionary really has counts, so a rule may be generous.
 */
public final class OldSpell {
    private OldSpell() { }

    /** Words that no rule reaches, or where the rule alone would be wrong. */
    private static final Map<String, Map<String, String>> WORDS = new HashMap<>();
    /** What to replace, by what; tried one after the other, up to three of them in one word. */
    private static final Map<String, List<Object[]>> RULES = new HashMap<>();

    private static void words(String lang, String all) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String p : all.split("\\s+")) { String[] x = p.split(">"); m.put(x[0], x[1]); }
        WORDS.put(lang, m);
    }

    private static void rules(String lang, String... all) {
        List<Object[]> l = new ArrayList<>();
        for (int i = 0; i + 1 < all.length; i += 2) l.add(new Object[]{Pattern.compile(all[i]), all[i + 1]});
        RULES.put(lang, l);
    }

    static {
        words("de", "seyn>sein seyd>seid sey>sei bey>bei daß>dass muß>muss mußte>musste gieb>gib giebt>gibt giebst>gibst gieng>ging fieng>fing hieng>hing todt>tot tödten>töten tödtet>tötet tödtete>tötete itzt>jetzt izt>jetzt "
                + "jetzo>jetzt darinn>darin worinn>worin hierinn>hierin allmählig>allmählich gescheidt>gescheit wol>wohl ebensowol>ebensowohl sowol>sowohl obwol>obwohl brod>Brot kriegs>Kriegs ahndete>ahnte ächt>echt nemlich>nämlich "
                + "abentheuer>Abenteuer schaam>Scham heyrath>Heirat");
        rules("de", "^ae", "ä", "^oe", "ö", "^ue", "ü", "th", "t", "ey", "ei", "ay", "ai", "iren$", "ieren", "irt", "iert", "ß", "ss", "ss", "ß", "niß", "nis", "aa", "a", "ee", "e", "oo", "o", "^c(?=[aourl])", "k", "c(?=[eiy])", "z", "c(?=t)", "k", "(?<=[aeiou])c(?=[aou])", "k",
                "dt$", "t", "dt(?=e)", "t", "ph", "f", "(?<=n)n$", "", "ff(?=[tn])", "f", "gk(?=ei)", "gk", "oe", "ö", "ae", "ä", "ue", "ü", "y", "i", "([a-zäöü])\\1", "$1", "x$", "chs", "ck(?=t)", "ck", "pf(?=t)", "pf", "rr", "r");
        words("fr", "sçavoir>savoir sçait>sait sçais>sais sçavait>savait tems>temps longtems>longtemps printems>printemps foible>faible foiblesse>faiblesse roide>raide monnoie>monnaie françois>français françoise>française anglois>anglais angloise>anglaise "
                + "avoient>avaient étoient>étaient loix>lois roy>roi moy>moi foy>foi loy>loi luy>lui ainsy>ainsi aussy>aussi icy>ici cy>ci vray>vrai mesme>même estre>être estoit>était esté>été eust>eût veu>vu peu>pu pû>pu sû>su dès>dès "
                + "hermite>ermite aprez>après prez>près très>très poëte>poète poëme>poème collége>collège siége>siège piége>piège encor>encore avecque>avec avecques>avec");
        rules("fr", "oi(?=t$|s$|ent$)", "ai", "oî(?=tre)", "aî", "oi(?=ss)", "ai", "(?<=n)oi(?=s)", "ai", "oi", "ai", "ens$", "ents", "ans$", "ants", "ems$", "emps", "y$", "i", "uy$", "ui", "est(?=[a-zé])", "êt", "^est", "ét", "est", "ét", "ast(?=[a-z])", "ât", "ost(?=[a-z])", "ôt", "ist(?=[a-z])", "ît", "oust", "oût", "ust$", "ût",
                "^es(?=[cp])", "é", "sç", "s", "ez$", "és", "z$", "s", "ph(?=l)", "f", "ë", "è", "ége$", "ège", "é(?=[a-z]e$)", "è", "eu(?=s?$)", "u", "mm", "m", "nn", "n", "tt", "t", "ll", "l", "x$", "s", "dv", "v", "ct", "t", "bv", "v", "bs?m", "m", "y", "i");
        words("it", "avea>aveva facea>faceva dicea>diceva potea>poteva volea>voleva dovea>doveva sapea>sapeva parea>pareva vedea>vedeva aveano>avevano faceano>facevano diceano>dicevano poteano>potevano voleano>volevano dovean>dovevano avean>avevano eguale>uguale eguali>uguali "
                + "dimandare>domandare dimanda>domanda dimandò>domandò imagine>immagine imagini>immagini giovine>giovane giovini>giovani lagrima>lacrima lagrime>lacrime lagrimare>lacrimare annunzio>annuncio annunziare>annunciare pronunzia>pronuncia pronunziare>pronunciare rinunziare>rinunciare "
                + "denunzia>denuncia beneficio>beneficio benefizio>beneficio uffizio>ufficio officio>ufficio offizio>ufficio sagrifizio>sacrificio sagrificio>sacrificio sacrifizio>sacrificio giudizj>giudizi principj>principi varj>vari notajo>notaio danaro>denaro danari>denari "
                + "fra'>fra nissuno>nessuno niuno>nessuno ogniuno>ognuno istesso>stesso istessa>stessa istessi>stessi istesse>stesse intiero>intero intiera>intera cangiare>cambiare cangiato>cambiato rimpetto>rimpetto quistione>questione abbenché>benché conchiudere>concludere saria>sarebbe avria>avrebbe "
                + "fia>sarà gli>gli commercj>commerci desiderj>desideri dippoi>dopo eziandio>anche obbedire>ubbidire romore>rumore romori>rumori publico>pubblico publica>pubblica republica>repubblica");
        rules("it", "j(?=[aeou])", "i", "j$", "i", "^j", "i", "ii$", "i", "î$", "i", "^i(?=s[tcpq])", "", "ea$", "eva", "eano$", "evano", "ean$", "evano", "iano$", "ivano", "zio", "cio", "zia", "cia", "ebbono$", "ebbero", "arono$", "arono", "àr$", "are", "^d(?=i[a-z]mand)", "do", "gn(?=i)", "gn", "([bcdfglmnprstvz])(?=[aeiou])", "$1$1", "à(?=[a-z])", "a", "è(?=[a-z])", "e", "ì(?=[a-z])", "i", "ò(?=[a-z])", "o", "ù(?=[a-z])", "u");
        words("es", "fué>fue fuí>fui dió>dio vió>vio vióse>viose á>a é>e ó>o agora>ahora mesmo>mismo mesma>misma mesmos>mismos ansí>así assí>así dixo>dijo dixe>dije dixeron>dijeron truxo>trajo Quixote>Quijote muger>mujer mugeres>mujeres "
                + "deste>este desta>esta dello>ello vuesa>vuestra priesa>prisa escuro>oscuro obscuro>oscuro obscuridad>oscuridad substancia>sustancia septiembre>septiembre propria>propia proprio>propio della>ella");
        rules("es", "x(?=[aeouií])", "j", "g(?=[ei])", "j", "ss", "s", "ç(?=[aou])", "z", "ç(?=[ei])", "c", "ç", "z", "z(?=[ei])", "c", "ph", "f", "th", "t", "ch(?=r)", "c", "^qu(?=[ao])", "cu", "qu(?=[ao])", "cu", "^f(?=[aeiou])", "h", "v", "b", "b", "v", "ll(?=o$|a$|e$)", "ll", "y(?=[bcdfglmnprst])", "i", "^h", "", "^(?=[aeou])", "h",
                "ó$", "o", "é$", "e", "bs", "s", "mpt", "nt", "pt", "t", "ct", "t", "í(?=[aeo])", "i");
        words("en", "shew>show shewed>showed shewn>shown shewing>showing gaol>jail connexion>connection to-day>today to-morrow>tomorrow to-night>tonight hath>has doth>does thou>you thee>you thy>your thine>yours ye>you art>are wilt>will shalt>shall hast>have hadst>had dost>do "
                + "ere>before oft>often 'tis>it's 'twas>it_was betwixt>between whilst>while amongst>among despatch>dispatch cloathes>clothes chuse>choose stile>style surprize>surprise compleat>complete");
        rules("en", "'d$", "ed", "ck$", "c", "æ", "e", "œ", "e", "ae", "e", "oe", "e", "([a-z]{2})eth$", "$1s", "eth$", "es", "ph(?=an)", "f", "y(?=[a-z])", "i", "xion$", "ction", "z", "s", "ll$", "l", "l$", "ll", "-", "");
        for (String l : new ArrayList<>(WORDS.keySet())) WORDS.put(l, Collections.unmodifiableMap(WORDS.get(l)));
    }

    public static boolean knows(String lang) { return RULES.containsKey(lang); }

    /** What WORD is written like today, or "". REAL: whether a dictionary has a word (it is asked for the likeliest first). */
    public static String today(String word, String lang, Predicate<String> real) {
        List<Object[]> rules = RULES.get(lang);
        String w = word.trim().replace('’', '\'').replace('ſ', 's');
        if (rules == null || w.isEmpty() || w.length() > 30) return "";
        String low = w.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> e : WORDS.get(lang).entrySet()) if (e.getKey().equalsIgnoreCase(low)) return e.getValue().equalsIgnoreCase(low) ? "" : e.getValue().replace('_', ' ');
        if (low.length() < 4) return "";
        Set<String> had = new LinkedHashSet<>(Collections.singleton(low));
        List<String> now = new ArrayList<>(had);
        for (int depth = 0; depth < 3 && had.size() < 150; depth++) {
            List<String> next = new ArrayList<>();
            for (String x : now) for (Object[] r : rules) {
                String y = ((Pattern) r[0]).matcher(x).replaceFirst((String) r[1]);
                if (y.length() > 1 && had.add(y)) next.add(y);
            }
            for (String y : next) {
                String cap = Character.toUpperCase(y.charAt(0)) + y.substring(1);
                boolean big = lang.equals("de") && Character.isUpperCase(w.charAt(0));
                if (big && real.test(cap)) return cap;
                if (real.test(y)) return y;
                if (lang.equals("de") && !big && real.test(cap)) return cap;
            }
            now = next;
        }
        return "";
    }

    private static final Pattern MARKED = Pattern.compile("(?i)\\b(obsolete|archaic|superseded|dated|pre-1996|old|former|deprecated)\\b.{0,40}\\b(spelling|form|orthograph\\w*)|alte (Schreibweise|Rechtschreibung)|veraltete Schreib|Obsolete typography|ancienne orthographe|orthographe ancienne|grafia (antica|desueta)");

    /** Does a dictionary's meaning say that the word is only an old way to write another one? */
    public static boolean marked(String gloss) { return MARKED.matcher(gloss).find(); }
}
