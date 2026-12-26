package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Latin endings in the order of Familia Romana (25 Dec 2026): tables of words from its first chapters, made here with their long vowels, and for every
 * form the chapter in which the book brings it. So a drill of chapter V asks for nothing that comes later. The PC is not needed for it.
 */
public final class LatinForms {
    private LatinForms() { }

    public static final int LAST = 35;
    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX"};

    public static String roman(int n) {
        String[] tens = {"", "X", "XX", "XXX", "XL", "L"};
        return tens[n / 10] + ROMAN[n % 10];
    }

    /** "XIV" -> 14; 0 when it is none. */
    public static int number(String roman) {
        for (int n = 1; n < 60; n++) if (roman(n).equalsIgnoreCase(roman.trim())) return n;
        return 0;
    }

    /** One table of a word: its cells, the chapter each of them comes in, and what each is called. */
    public static final class Table {
        public final String word, says;                                // "puella", "puella, puellae (feminine)"
        public final int since;                                        // the chapter the word is known from
        public final String[] cols, rows;
        public final String[][] cell, name;
        public final int[][] from;

        Table(String word, String says, int since, String[] rows, String[] cols) {
            this.word = word; this.says = says; this.since = since; this.rows = rows; this.cols = cols;
            cell = new String[rows.length][cols.length]; name = new String[rows.length][cols.length]; from = new int[rows.length][cols.length];
        }

        void put(int r, int c, String form, String name, int from) { cell[r][c] = form; this.name[r][c] = name; this.from[r][c] = from; }

        boolean known(int r, int c, int chapter) { return cell[r][c] != null && from[r][c] <= chapter; }
    }

    // ---------------------------------------------------------------- nouns
    private static final String[] CASES = {"nominative", "accusative", "genitive", "dative", "ablative", "vocative"}, NUMBERS = {"singular", "plural"};
    private static final int[][] CASE_CH = {{1, 1}, {3, 5}, {2, 2}, {7, 7}, {1, 5}, {4, 4}};
    /** By the chapter: "word stem declension gender". 3i: -ium; 2r: no -us. */
    private static final String[] NOUNS = {
            "1 īnsula īnsul 1 f", "1 prōvincia prōvinci 1 f", "1 littera litter 1 f", "1 fluvius fluvi 2 m", "1 numerus numer 2 m", "1 oppidum oppid 2 n", "1 vocābulum vocābul 2 n",
            "2 puella puell 1 f", "2 fēmina fēmin 1 f", "2 dominus domin 2 m", "2 servus serv 2 m", "2 puer puer 2r m", "2 vir vir 2r m", "2 liber libr 2r m",
            "4 mēnsa mēns 1 f", "4 baculum bacul 2 n", "4 nummus numm 2 m", "5 rosa ros 1 f", "5 hortus hort 2 m", "5 ātrium ātri 2 n",
            "6 via vi 1 f", "6 mūrus mūr 2 m", "6 amīcus amīc 2 m", "7 ōstium ōsti 2 n", "8 gemma gemm 1 f", "8 pretium preti 2 n",
            "9 pāstor pāstōr 3 m", "9 canis can 3 m", "9 ovis ov 3i f", "9 mōns mont 3i m", "9 arbor arbor 3 f", "9 dēns dent 3i m", "10 avis av 3i f", "10 homō homin 3 m", "10 vōx vōc 3 f", "10 nāvis nāv 3i f",
            "11 corpus corpor 3 n", "11 caput capit 3 n", "11 flūmen flūmin 3 n", "11 pectus pector 3 n", "12 nōmen nōmin 3 n", "12 mīles mīlit 3 m", "12 dux duc 3 m", "12 pars part 3i f",
            "12 exercitus exercit 4 m", "12 passus pass 4 m", "12 metus met 4 m", "12 cornū corn 4 n",
            "13 diēs di 5 m", "13 faciēs faci 5 f", "13 tempus tempor 3 n", "13 urbs urb 3i f", "14 rēs r 5 f", "14 manus man 4 f"};

    /** [case][number] of a noun. */
    public static String[][] noun(String nom, String stem, String decl, String gender) {
        boolean n = gender.equals("n");
        String[][] x;
        switch (decl) {
            case "1": x = ends(stem, nom, "am", "ae", "ae", "ā", nom, "ae", "ās", "ārum", "īs", "īs", "ae"); break;
            case "2": case "2r":
                if (n) x = ends(stem, nom, "um", "ī", "ō", "ō", nom, "a", "a", "ōrum", "īs", "īs", "a");
                else x = ends(stem, nom, "um", "ī", "ō", "ō", decl.equals("2r") ? nom : stem + "e", "ī", "ōs", "ōrum", "īs", "īs", "ī");
                break;
            case "3": case "3i":
                x = ends(stem, nom, "em", "is", "ī", "e", nom, "ēs", "ēs", decl.equals("3i") ? "ium" : "um", "ibus", "ibus", "ēs");
                if (n) { x[1][0] = nom; x[0][1] = x[1][1] = x[5][1] = stem + "a"; }
                break;
            case "4":
                x = ends(stem, nom, "um", "ūs", "uī", "ū", nom, "ūs", "ūs", "uum", "ibus", "ibus", "ūs");
                if (n) { x[1][0] = nom; x[3][0] = stem + "ū"; x[0][1] = x[1][1] = x[5][1] = stem + "ua"; }
                break;
            default:
                boolean i = stem.endsWith("i");
                x = ends(stem, nom, "em", i ? "ēī" : "eī", i ? "ēī" : "eī", "ē", nom, "ēs", "ēs", "ērum", "ēbus", "ēbus", "ēs");
        }
        return x;
    }

    /** NOM and the endings of accusative, genitive, dative, ablative; the vocative as it is; the six of the plural. */
    private static String[][] ends(String s, String nom, String acc, String gen, String dat, String abl, String voc, String pn, String pa, String pg, String pd, String pb, String pv) {
        return new String[][]{{nom, s + pn}, {s + acc, s + pa}, {s + gen, s + pg}, {s + dat, s + pd}, {s + abl, s + pb}, {voc, s + pv}};
    }

    private static Table noun(int since, String nom, String stem, String decl, String gender) {
        String[][] x = noun(nom, stem, decl, gender);
        if (nom.equals("vir")) x[2][1] = "virōrum";
        int first = decl.startsWith("3") ? gender.equals("n") ? 11 : 9 : decl.equals("4") ? 12 : decl.equals("5") ? 13 : 1;
        Table t = new Table(nom, nom + ", " + x[2][0] + " (" + (gender.equals("f") ? "feminine" : gender.equals("m") ? "masculine" : "neuter") + ")", since, CASES, NUMBERS);
        for (int c = 0; c < 6; c++) for (int n = 0; n < 2; n++) {
            if (c == 5 && (n == 1 || !decl.equals("2") || gender.equals("n") || nom.endsWith("ius"))) continue;     // the vocative only where it looks different
            t.put(c, n, x[c][n], CASES[c] + " " + NUMBERS[n], Math.max(first, CASE_CH[c][n]));
        }
        return t;
    }

    // ---------------------------------------------------------------- adjectives and pronouns
    private static final String[] GENDERS = {"masculine", "feminine", "neuter"};
    private static final String[] ADJ = {"1 magnus magn", "1 parvus parv", "3 improbus improb", "5 pulcher pulchr", "5 sōlus sōl", "7 plēnus plēn"}, ADJ3 = {"12 brevis brev", "12 gravis grav", "12 fortis fort", "12 tristis trist"};

    private static List<Table> adjective(int since, String nom, String stem, boolean third) {
        List<Table> out = new ArrayList<>();
        String[][] m = noun(nom, stem, nom.endsWith("er") ? "2r" : "2", "m"), f = noun(stem + "a", stem, "1", "f"), n = noun(stem + "um", stem, "2", "n");
        for (int num = 0; num < 2; num++) {
            Table t = new Table(nom, third ? nom + ", " + stem + "e" : nom + ", " + stem + "a, " + stem + "um", since, Arrays.copyOf(CASES, 5), GENDERS);
            String[] mf = {stem + (num == 0 ? "is" : "ēs"), stem + (num == 0 ? "em" : "ēs"), stem + (num == 0 ? "is" : "ium"), stem + (num == 0 ? "ī" : "ibus"), stem + (num == 0 ? "ī" : "ibus")};
            for (int c = 0; c < 5; c++) for (int g = 0; g < 3; g++) {
                String x = third ? g == 2 && c < 2 ? stem + (num == 0 ? "e" : "ia") : mf[c] : (g == 0 ? m : g == 1 ? f : n)[c][num];
                if (nom.equals("sōlus") && num == 0 && (c == 2 || c == 3)) continue;                                 // (sōlīus, sōlī: a pronoun's endings)
                t.put(c, g, x, CASES[c] + " " + NUMBERS[num] + ", " + GENDERS[g], Math.max(third ? 12 : 1, CASE_CH[c][num]));
            }
            out.add(t);
        }
        return out;
    }

    /** Cases by rows (nominative, accusative, genitive, dative, ablative), the three genders in each; singular, then plural. */
    private static final String[][] PRON = {
            {"5", "is", "is ea id", "eum eam id", "eius eius eius", "eī eī eī", "eō eā eō", "iī eae ea", "eōs eās ea", "eōrum eārum eōrum", "iīs iīs iīs", "iīs iīs iīs"},
            {"8", "hic", "hic haec hoc", "hunc hanc hoc", "huius huius huius", "huic huic huic", "hōc hāc hōc", "hī hae haec", "hōs hās haec", "hōrum hārum hōrum", "hīs hīs hīs", "hīs hīs hīs"},
            {"8", "ille", "ille illa illud", "illum illam illud", "illīus illīus illīus", "illī illī illī", "illō illā illō", "illī illae illa", "illōs illās illa", "illōrum illārum illōrum", "illīs illīs illīs", "illīs illīs illīs"},
            {"8", "quī", "quī quae quod", "quem quam quod", "cuius cuius cuius", "cui cui cui", "quō quā quō", "quī quae quae", "quōs quās quae", "quōrum quārum quōrum", "quibus quibus quibus", "quibus quibus quibus"}};

    private static List<Table> pronoun(String[] p) {
        List<Table> out = new ArrayList<>();
        int since = Integer.parseInt(p[0]);
        for (int num = 0; num < 2; num++) {
            Table t = new Table(p[1], p[2].replace(" ", ", "), since, Arrays.copyOf(CASES, 5), GENDERS);
            for (int c = 0; c < 5; c++) { String[] g = p[2 + num * 5 + c].split(" "); for (int k = 0; k < 3; k++) t.put(c, k, g[k], CASES[c] + " " + NUMBERS[num] + ", " + GENDERS[k], Math.max(since, CASE_CH[c][num])); }
            out.add(t);
        }
        return out;
    }

    // ---------------------------------------------------------------- verbs
    /** "chapter present-stem conjugation perfect-stem participle-stem": the stem without its vowel; - for no passive. */
    private static final String[] VERBS = {
            "3 voc 1 vocāv vocāt", "3 puls 1 pulsāv pulsāt", "3 vid 2 vīd vīs", "3 aud 4 audīv audīt", "4 salūt 1 salūtāv salūtāt", "4 pōn 3 posu posit", "4 hab 2 habu habit",
            "5 am 1 amāv amāt", "5 ag 3 ēg āct", "6 port 1 portāv portāt", "7 claud 3 claus claus", "7 aper 4 aperu apert", "7 ten 2 tenu tent", "8 accip 3i accēp accept",
            "8 em 3 ēm ēmpt", "9 dūc 3 dūx duct", "10 cap 3i cēp capt", "11 dēlect 1 dēlectāv dēlectāt", "18 leg 3 lēg lēct", "18 scrīb 3 scrīps scrīpt"};
    private static final String[] PERSONS = {"1st singular", "2nd singular", "3rd singular", "1st plural", "2nd plural", "3rd plural"}, VOICES = {"active", "passive"};

    /** The six persons of TENSE. The conjugation: 1, 2, 3, 3i, 4. */
    public static String[][] verb(String s, String conj, String perf, String part, String tense) {
        int k = "1 2 3 3i4 ".indexOf(conj) / 2;                                           // 0..4
        String[] a, p;
        String io = k >= 3 ? "i" : "";
        switch (tense) {
            case "present":
                a = new String[][]{w("ō ās at āmus ātis ant"), w("eō ēs et ēmus ētis ent"), w("ō is it imus itis unt"), w("iō is it imus itis iunt"), w("iō īs it īmus ītis iunt")}[k];
                p = new String[][]{w("or āris ātur āmur āminī antur"), w("eor ēris ētur ēmur ēminī entur"), w("or eris itur imur iminī untur"), w("ior eris itur imur iminī iuntur"), w("ior īris ītur īmur īminī iuntur")}[k];
                break;
            case "imperfect": { String v = k == 0 ? "ā" : io + "ē"; a = pre(v, "bam bās bat bāmus bātis bant"); p = pre(v, "bar bāris bātur bāmur bāminī bantur"); break; }
            case "future":
                if (k < 2) { String v = k == 0 ? "ā" : "ē"; a = pre(v, "bō bis bit bimus bitis bunt"); p = pre(v, "bor beris bitur bimur biminī buntur"); }
                else { a = pre(io, "am ēs et ēmus ētis ent"); p = pre(io, "ar ēris ētur ēmur ēminī entur"); }
                break;
            case "present subjunctive":
                if (k == 0) { a = w("em ēs et ēmus ētis ent"); p = w("er ēris ētur ēmur ēminī entur"); }
                else { String v = k == 1 ? "e" : io; a = pre(v, "am ās at āmus ātis ant"); p = pre(v, "ar āris ātur āmur āminī antur"); }
                break;
            case "imperfect subjunctive": { String v = new String[]{"ā", "ē", "e", "e", "ī"}[k]; a = pre(v, "rem rēs ret rēmus rētis rent"); p = pre(v, "rer rēris rētur rēmur rēminī rentur"); break; }
            default: {
                String[] sum;
                switch (tense) {
                    case "perfect": a = w("ī istī it imus istis ērunt"); sum = w("sum es est sumus estis sunt"); break;
                    case "pluperfect": a = w("eram erās erat erāmus erātis erant"); sum = a; break;
                    case "future perfect": a = w("erō eris erit erimus eritis erint"); sum = w("erō eris erit erimus eritis erunt"); break;
                    case "perfect subjunctive": a = w("erim erīs erit erīmus erītis erint"); sum = w("sim sīs sit sīmus sītis sint"); break;
                    default: a = w("issem issēs isset issēmus issētis issent"); sum = w("essem essēs esset essēmus essētis essent");
                }
                String[][] out = new String[6][2];
                for (int i = 0; i < 6; i++) { out[i][0] = perf + a[i]; out[i][1] = part + (i < 3 ? "us " : "ī ") + sum[i]; }
                return out;
            }
        }
        String[][] out = new String[6][2];
        for (int i = 0; i < 6; i++) { out[i][0] = s + a[i]; out[i][1] = s + p[i]; }
        return out;
    }

    private static String[] w(String s) { return s.split(" "); }
    private static String[] pre(String v, String s) { String[] x = w(s); for (int i = 0; i < x.length; i++) x[i] = v + x[i]; return x; }

    /** Every tense and when the book brings it: active, passive. */
    private static final Object[][] TENSES = {{"present", 15, 17}, {"imperfect", 19, 19}, {"future", 20, 20}, {"perfect", 21, 21}, {"pluperfect", 24, 24}, {"present subjunctive", 27, 27},
            {"imperfect subjunctive", 28, 28}, {"future perfect", 30, 30}, {"perfect subjunctive", 32, 32}, {"pluperfect subjunctive", 33, 33}};

    private static List<Table> verb(String line) {
        String[] v = w(line);
        int since = Integer.parseInt(v[0]), k = "1 2 3 3i4 ".indexOf(v[2]) / 2;
        String s = v[1], inf = s + new String[]{"āre", "ēre", "ere", "ere", "īre"}[k], infp = s + new String[]{"ārī", "ērī", "ī", "ī", "īrī"}[k];
        String first = verb(s, v[2], v[3], v[4], "present")[0][0], says = first + ", " + inf;
        List<Table> out = new ArrayList<>();
        for (Object[] t : TENSES) {
            String tense = (String) t[0];
            String[][] x = verb(s, v[2], v[3], v[4], tense);
            boolean now = tense.equals("present");
            Table b = new Table(inf, says + " · " + tense, since, PERSONS, VOICES);
            for (int i = 0; i < 6; i++) for (int c = 0; c < 2; c++)
                b.put(i, c, x[i][c], tense + ", " + PERSONS[i] + " " + VOICES[c], now && i == 2 ? c == 0 ? 3 : 6 : now && i == 5 ? c == 0 ? 5 : 6 : (Integer) t[1 + c]);
            out.add(b);
        }
        Table m = new Table(inf, says, since, new String[]{"imperative singular", "imperative plural", "infinitive active", "infinitive passive"}, new String[]{"form"});
        m.put(0, 0, s.equals("dūc") ? "dūc" : s + new String[]{"ā", "ē", "e", "e", "ī"}[k], "imperative singular", 4);
        m.put(1, 0, s + new String[]{"āte", "ēte", "ite", "ite", "īte"}[k], "imperative plural", 5);
        m.put(2, 0, inf, "infinitive active", 10);
        m.put(3, 0, infp, "infinitive passive", 10);
        out.add(m);
        Table n = new Table(inf, says + ", " + v[3] + "ī, " + v[4] + "um", since, new String[]{"perfect infinitive active", "perfect participle", "future participle", "present participle", "gerund (genitive)", "gerundive"}, new String[]{"form"});
        n.put(0, 0, v[3] + "isse", "perfect infinitive active", 21);
        n.put(1, 0, v[4] + "us", "perfect participle", 22);
        n.put(2, 0, v[4] + "ūrus", "future participle", 23);
        String nd = s + new String[]{"a", "e", "e", "ie", "ie"}[k];
        n.put(3, 0, s + new String[]{"ā", "ē", "ē", "iē", "iē"}[k] + "ns", "present participle", 14);
        n.put(4, 0, nd + "ndī", "gerund, genitive", 26);
        n.put(5, 0, nd + "ndus", "gerundive", 31);
        out.add(n);
        return out;
    }

    private static final Object[][] ESSE = {{"present", 15, "sum es est sumus estis sunt"}, {"imperfect", 13, "eram erās erat erāmus erātis erant"}, {"future", 20, "erō eris erit erimus eritis erunt"},
            {"perfect", 21, "fuī fuistī fuit fuimus fuistis fuērunt"}, {"present subjunctive", 27, "sim sīs sit sīmus sītis sint"}, {"imperfect subjunctive", 28, "essem essēs esset essēmus essētis essent"}};

    private static List<Table> all;

    static synchronized List<Table> all() {
        if (all != null) return all;
        List<Table> l = new ArrayList<>();
        for (String s : NOUNS) { String[] x = w(s); l.add(noun(Integer.parseInt(x[0]), x[1], x[2], x[3], x[4])); }
        for (String s : ADJ) { String[] x = w(s); l.addAll(adjective(Integer.parseInt(x[0]), x[1], x[2], false)); }
        for (String s : ADJ3) { String[] x = w(s); l.addAll(adjective(Integer.parseInt(x[0]), x[1], x[2], true)); }
        for (String[] p : PRON) l.addAll(pronoun(p));
        for (String s : VERBS) l.addAll(verb(s));
        for (Object[] e : ESSE) {
            Table t = new Table("esse", "sum, esse · " + e[0], 1, PERSONS, new String[]{"form"});
            String[] x = w((String) e[2]);
            for (int i = 0; i < 6; i++) t.put(i, 0, x[i], e[0] + ", " + PERSONS[i], (Integer) e[1] == 15 && (i == 2 || i == 5) ? 1 : (Integer) e[1] == 13 && i != 2 && i != 5 ? 19 : (Integer) e[1]);
            l.add(t);
        }
        return all = l;
    }

    // ---------------------------------------------------------------- what a chapter brings
    /** The names of the forms that are new in CHAPTER, for a line under it ("accusative plural", "ablative plural"). */
    public static List<String> fresh(int chapter) {
        Set<String> out = new LinkedHashSet<>();
        for (Table t : all()) for (int r = 0; r < t.rows.length; r++) for (int c = 0; c < t.cols.length; c++)
            if (t.cell[r][c] != null && t.from[r][c] == chapter && t.since <= chapter) out.add(group(t, r, c, chapter));
        return new ArrayList<>(out);
    }

    private static String caseName(int r, int n) { return CASE_CH[r][0] == CASE_CH[r][1] ? CASES[r] : CASES[r] + " " + NUMBERS[n]; }

    /** What a form belongs to, in the words of a heading. */
    private static String group(Table t, int r, int c, int ch) {
        if (t.cols == NUMBERS) {
            if (ch == 9 || ch == 11 || ch == 12 || ch == 13) return ch == 9 ? "third declension" : ch == 11 ? "third declension, neuter" : ch == 12 ? "fourth declension" : "fifth declension";
            return caseName(r, c);
        }
        if (t.cols == GENDERS) return t.word.equals("is") || t.word.equals("hic") || t.word.equals("ille") || t.word.equals("quī") ? ch == t.since ? t.says : CASES[r] : ch == 12 ? "adjectives like brevis" : caseName(r, t.name[r][c].contains("plural") ? 1 : 0);
        if (t.cols == VOICES) {
            String tense = t.name[r][c].substring(0, t.name[r][c].indexOf(','));
            return tense.equals("present") ? (ch == 3 ? "-t: he, she does" : ch == 5 ? "-nt: they do" : ch == 6 ? "passive -tur, -ntur" : ch == 15 ? "all persons, active" : "all persons, passive") : tense;
        }
        return t.word.equals("esse") ? "esse: " + t.name[r][c].substring(0, t.name[r][c].indexOf(',')) : t.name[r][c];
    }

    // ---------------------------------------------------------------- questions
    /** N questions as the app's drills take them. NEW: only what CHAPTER brings (with too little of that, what the chapters before it brought). */
    public static List<Object> drill(int chapter, boolean fresh, int n, Random rnd) {
        int from = chapter;
        List<int[]> pool = new ArrayList<>();
        List<Table> ts = all();
        do {
            pool.clear();
            for (int i = 0; i < ts.size(); i++) {
                Table t = ts.get(i);
                if (t.since > chapter) continue;
                for (int r = 0; r < t.rows.length; r++) for (int c = 0; c < t.cols.length; c++)
                    if (t.known(r, c, chapter) && (!fresh || t.from[r][c] >= from)) pool.add(new int[]{i, r, c});
            }
            from--;
        } while (fresh && pool.size() < 6 && from > 0);
        Collections.shuffle(pool, rnd);
        // not all of one kind: a word is asked once, and a name of a form at most twice, as long as there are others
        List<Object> out = new ArrayList<>();
        for (int most = 1; most <= 6 && out.size() < n; most++) {
            Map<String, Integer> words = new LinkedHashMap<>(), names = new LinkedHashMap<>();
            for (java.util.Iterator<int[]> it = pool.iterator(); it.hasNext() && out.size() < n; ) {
                int[] p = it.next();
                Table t = ts.get(p[0]);
                String what = t.name[p[1]][p[2]];
                if (words.getOrDefault(t.word, 0) >= most || names.getOrDefault(what, 0) >= most + 1) continue;
                words.merge(t.word, 1, Integer::sum); names.merge(what, 1, Integer::sum);
                out.add(question(t, p[1], p[2], chapter, out.size() % 3, rnd));
                it.remove();
            }
        }
        return out;
    }

    private static Map<String, Object> question(Table t, int r, int c, int ch, int kind, Random rnd) {
        Map<String, Object> q = new LinkedHashMap<>();
        String form = t.cell[r][c], name = t.name[r][c];
        List<int[]> cells = new ArrayList<>();
        for (int i = 0; i < t.rows.length; i++) for (int k = 0; k < t.cols.length; k++) if (t.known(i, k, ch)) cells.add(new int[]{i, k});
        List<Object> same = new ArrayList<>();                                             // every name this form has in the table
        for (int[] x : cells) if (t.cell[x[0]][x[1]].equals(form)) same.add(t.name[x[0]][x[1]]);
        if (kind == 2 && cells.size() - same.size() >= 2) {                                 // the form is there: what is it?
            List<Object> opts = new ArrayList<>();
            opts.add(name);
            Collections.shuffle(cells, rnd);
            Map<String, Object> whys = new LinkedHashMap<>();
            for (int[] x : cells) {
                String nm = t.name[x[0]][x[1]];
                if (opts.size() < 4 && !same.contains(nm)) { opts.add(nm); whys.put(nm, "The " + nm + " is *" + t.cell[x[0]][x[1]] + "*."); }
            }
            Collections.shuffle(opts, rnd);
            q.put("kind", "form"); q.put("text", form); q.put("en", t.says); q.put("a", 0.0); q.put("b", (double) form.length());
            q.put("options", opts); q.put("want", same); q.put("whys", whys);
            return q;
        }
        List<Object> want = new ArrayList<>(), alts = new ArrayList<>();
        want.add(form);
        if (form.contains("us ")) { alts.add(form.replace("us ", "a ")); alts.add(form.replace("us ", "um ")); }
        else if (form.contains("ī s") || form.contains("ī e")) { alts.add(form.replace("ī ", "ae ")); alts.add(form.replace("ī ", "a ")); }
        else if (name.endsWith("participle") || name.equals("gerundive")) { alts.add(form.replaceAll("us$", "a")); alts.add(form.replaceAll("us$", "um")); }
        Map<String, Object> whys = new LinkedHashMap<>();
        for (int[] x : cells) {
            String f = t.cell[x[0]][x[1]];
            if (Grade.fold(f).equals(Grade.fold(form)) || whys.containsKey(f)) continue;
            String s = "*" + f + "* is the " + t.name[x[0]][x[1]] + ".";
            whys.put(f, s); whys.putIfAbsent(Grade.fold(f), s);
        }
        q.put("want", want); q.put("alts", alts); q.put("whys", whys); q.put("hint", "");
        if (kind == 0 && cells.size() >= 4) {                                              // its table, with one cell empty
            Set<Integer> rs = new java.util.TreeSet<>(), cs = new java.util.TreeSet<>();
            for (int[] x : cells) { rs.add(x[0]); cs.add(x[1]); }
            List<Object> rows = new ArrayList<>(), head = new ArrayList<>();
            head.add("");
            for (int k : cs) head.add(t.cols[k]);
            rows.add(head);
            List<Object> at = new ArrayList<>();
            for (int i : rs) {
                List<Object> line = new ArrayList<>();
                line.add(t.rows[i]);
                for (int k : cs) { line.add(!t.known(i, k, ch) ? "" : t.cell[i][k]); if (i == r && k == c) { at.add((double) rows.size()); at.add((double) line.size() - 1); } }
                rows.add(line);
            }
            q.put("kind", "cell"); q.put("table", rows); q.put("cell", at); q.put("says", t.says);
            return q;
        }
        q.put("kind", "ending"); q.put("text", t.says); q.put("ask", name);
        return q;
    }
}
