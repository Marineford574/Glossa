import com.batchmine.pocket.core.*;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The backup of ReadEra. Everything in it is made up here; only the names of the fields are those of a real one (version 26.12, database 111). */
final class ReadEraTest {
    private static void check(String what, boolean ok, Object got) { CoreTest.check(what, ok, got); }

    static String pos(double ratio) { return "\"{\\\"ratio\\\":" + ratio + ",\\\"page\\\":3,\\\"pagesCount\\\":10}\""; }

    private static String doc(String id, String file, String format, long size, String more, String rest) {
        return "{\"uri\":\"" + id + "\",\"data\":{\"doc_active\":1,\"doc_format\":\"" + format + "\",\"doc_file_name_title\":\"" + file + "\",\"doc_file_size\":" + size + more + "},\"bookmarks\":[],\"citations\":[],\"reviews\":[]" + rest + "}";
    }

    private static File zip(String... parts) throws Exception {
        File f = File.createTempFile("readera", ".bak");
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) { for (int i = 0; i < parts.length; i += 2) { z.putNextEntry(new ZipEntry(parts[i])); z.write(parts[i + 1].getBytes(StandardCharsets.UTF_8)); z.closeEntry(); } }
        return f;
    }

    private static void shelves() {
        Shelves pc = Shelves.fromPc(Json.obj(Json.parse("{\"shelves\":[{\"id\":\"1\",\"name\":\"Crime\",\"lang\":\"de\"},{\"id\":\"2\",\"name\":\"Gialli\",\"lang\":\"it\"},{\"id\":\"3\",\"name\":\"Old\"}],\"of\":{\"aa\":[\"1\",\"2\",\"3\"]}}")), "de");
        check("shelves: the PC's, only those of the language", pc.names.toString().equals("[Crime, Old]") && pc.of.toString().equals("{pcaa=[Crime, Old]}"), pc.of);
        Shelves own = new Shelves();
        own.apply(Shelves.change("on", " crime ", null, "ph1"));
        pc.merge(own);
        check("shelves: the same name is the same shelf", pc.names.size() == 2 && pc.on("Crime").toString().equals("[pcaa, ph1]"), pc.names + "" + pc.of);
        pc.apply(Shelves.change("rename", "crime", "Krimis", null));
        check("shelves: another name, at the same place", pc.names.toString().equals("[Krimis, Old]") && pc.of.get("ph1").toString().equals("[Krimis]"), pc.names);
        pc.apply(Shelves.change("rename", "Old", "krimis", null));
        check("shelves: renamed to one that is there, they become one", pc.names.toString().equals("[Krimis]") && pc.of.get("pcaa").toString().equals("[Krimis]"), pc.of);
        pc.apply(Shelves.change("off", "Krimis", null, "ph1"));
        pc.apply(Shelves.change("off", "Nothing", null, "ph1"));
        Shelves back = Shelves.fromJson(Json.obj(Json.parse(Json.write(pc.toJson()))));
        check("shelves: kept and read again", back.names.equals(pc.names) && back.of.equals(pc.of) && !back.of.containsKey("ph1"), back.of);
        pc.apply(Shelves.change("delete", "Krimis", null, null));
        check("shelves: taken away", pc.names.isEmpty() && pc.of.isEmpty(), pc.of);
    }

    static void run() throws Exception {
        String a = doc("a", "wald_1", "EPUB", 100, ",\"doc_title\":\"Der Wald und die Stadt\",\"doc_lang\":\"en\",\"user_series\":\"Wälder #2\",\"doc_last_read_time\":5000,\"doc_position\":" + pos(0.5),
                "").replace("\"citations\":[]", "\"citations\":[{\"note_body\":\"schläft tief. Am\\u00ad Morgen\",\"note_extra\":\"schön\",\"note_data\":" + pos(0.5) + ",\"note_insert_time\":7}]").replace("\"reviews\":[]", "\"reviews\":[{\"note_body\":\"Gut.\",\"note_mark\":4}]");
        String b = doc("b", "x", "PDF", 200, ",\"doc_lang\":\"und\"", ""), c = doc("c", "Bosco", "PDF", 300, ",\"user_langs\":\"la, el\",\"doc_lang\":\"it-IT\",\"doc_to_read_time\":4", ""), gone = doc("d", "weg", "PDF", 1, "", "").replace("\"doc_active\":1", "\"doc_active\":0");
        File bak = zip("meta.json", "{\"date\":1766000000000}", "colls.json", "[{\"data\":{\"coll_title\":\"My trees\"},\"docs\":[\"a\",\"c\",\"d\"]},{\"data\":{\"coll_title\":\"Empty\"},\"docs\":[\"d\"]}]",
                "docs_1.json", "[" + a + "," + b + "]", "docs_2.json", "[" + c + "," + gone + "]", "words.json", "[{\"data\":{\"word_title\":\"bosco\",\"word_lang\":\"it\",\"word_insert_time\":9,\"doc_uri\":\"c\"},\"ctxs\":[{\"ctx_title\":\"Il bosco è grande.\"}]}]",
                "prefs.xml", "<preferences><HashSet name=\"pref_scan_scopes_set\">[/storage/emulated/0/Books, /storage/emulated/0/My, old/Texts]</HashSet></preferences>");
        ReadEra.Data d = ReadEra.read(bak);
        check("readera: the books of all parts, without the deleted ones", d.books.size() == 3 && d.made == 1766000000000L && d.quotes == 1, d.books.size());
        ReadEra.Rec r = d.books.get(0), la = d.books.get(2);
        check("readera: what it knows of a book", r.title.equals("Der Wald und die Stadt") && r.series.equals("Wälder") && r.stars == 4 && r.review.equals("Gut.") && r.ratio == 0.5 && r.last == 5000 && !r.ownTitle && r.used(), r.series + r.stars);
        check("readera: a quote with its note", r.quotes.get(0).text.equals("schläft tief. Am Morgen") && r.quotes.get(0).note.equals("schön") && r.quotes.get(0).at == 7, r.quotes.get(0).text);
        check("readera: collections are counted without deleted books", d.colls.toString().equals("{My trees=2}") && ReadEra.shelves(la).toString().equals("[My trees, To read]"), d.colls + "" + ReadEra.shelves(la));
        check("readera: words and folders", d.words.get(0).sentence.equals("Il bosco è grande.") && d.words.get(0).from.equals("Bosco") && d.folders.toString().equals("[Books, My, old/Texts]"), d.folders);

        Set<String> de = new HashSet<>(Arrays.asList("de")), en = new HashSet<>(Arrays.asList("en")), grc = new HashSet<>(Arrays.asList("grc"));
        check("readera: the title speaks when the file claims English", r.lang().equals("de") && r.may(de, false) && r.may(en, false) && !r.may(grc, true), r.lang());
        check("readera: the language given by hand counts most", la.langs.toString().equals("[la, el]") && !la.may(new HashSet<>(Arrays.asList("it")), true) && ReadEra.choose(la, "it", new HashSet<>(Arrays.asList("it"))).isEmpty(), la.langs);
        check("readera: old Greek under Greek", la.may(grc, false) && ReadEra.choose(la, "grc", grc).equals("grc"), "");
        check("readera: a book without a language only when asked", d.books.get(1).unsaid() && !d.books.get(1).may(de, false) && d.books.get(1).may(de, true), "");
        check("readera: the text decides", ReadEra.choose(r, "en", de).isEmpty() && ReadEra.choose(r, "de", de).equals("de") && ReadEra.choose(d.books.get(1), "", de).isEmpty(), "");
        for (String t : new String[]{"A Garden in War and Peace Time", "Cooking in War", "Letters of Pierre de Somewhere", "Zzz"}) check("readera: no German in “" + t + "”", !"de nl fr".contains(WhichLang.sure(t)) || WhichLang.sure(t).isEmpty(), WhichLang.sure(t));

        String s1 = "Der Wald schläft tief.", s2 = "Am Morgen kam die Frau aus der Stadt und sah, dass der Weg nicht mehr da war, den sie gestern gegangen ist.", s3 = "Sie ging nach Hause.";
        Book w = Book.fromText("Kapitel 1\n\n" + s2 + "\n\n" + s1 + "\n\nKapitel 2\n\n" + s2 + "\n\n" + s3, "Wald");
        check("readera: the language of a text", BookLang.of(w).equals("de") && BookLang.of(Book.fromText("It was the best of times, it was the worst of times, it was the age of wisdom and of all that.", "T")).equals("en"), BookLang.of(w));
        ReadEra.Places p = new ReadEra.Places(w);
        List<Object[]> q = p.quote(r.quotes.get(0));
        check("readera: a quote over two paragraphs becomes two highlights with the book's own letters", q.size() == 2 && q.get(0)[2].equals("schläft tief") && q.get(1)[2].equals("Am Morgen") && q.get(1)[0].equals(1) && q.get(1)[1].equals(0), q.size() + (q.isEmpty() ? "" : "" + q.get(0)[2]));
        ReadEra.Note n = new ReadEra.Note();
        n.text = "Sie ging nach Hause."; n.ratio = 0.1;
        check("readera: a quote keeps its full stop", p.quote(n).get(0)[2].equals(s3), p.quote(n).get(0)[2]);
        n.text = "Am Morgen kam"; n.ratio = 0.7;
        check("readera: of two places the nearer one", p.quote(n).get(0)[0].equals(1), p.quote(n).get(0)[0]);
        n.text = "Das steht nicht da";
        check("readera: a quote that is not there", p.quote(n).isEmpty(), "");
        check("readera: a share of the way is a place", p.of(0)[2] == 0 && p.of(1)[2] == 3 && p.of(0.6)[0] == 1 && new ReadEra.Places(new Book()).of(0.5) == null, p.of(1)[2]);

        Book loeb = Book.fromText((s2 + "\n\n").repeat(6) + "Arma virumque cano, Troiae qui primus ab oris Italiam fato profugus Laviniaque venit litora, et multum ille iactatus est.\n\n".repeat(3), "Lehrbuch");
        check("language: a German book that teaches Latin is Latin for one who learns it", BookLang.of(loeb, Arrays.asList("de", "la")).equals("la") && BookLang.of(loeb, Arrays.asList("de")).equals("de"), BookLang.of(loeb, Arrays.asList("de", "la")));
        shelves();

        ReadEra.Files<String> f = new ReadEra.Files<>();
        f.add("1", "Wald_1.epub", 100); f.add("2", "renamed.pdf", 200); f.add("3", "Bosco.pdf", 999); f.add("4", "other.txt", 300);
        check("readera: files by size and name, by size, by name", "1".equals(f.find(r)) && "2".equals(f.find(d.books.get(1))) && "3".equals(f.find(la)), f.find(la));
        f.add("5", "copy.pdf", 200);
        check("readera: two files that could be it: none", f.find(d.books.get(1)) == null, f.find(d.books.get(1)));
        check("readera: the same book", ReadEra.same("Die Verwandlung", "Franz Kafka", "die verwandlung", "Kafka, Franz") && !ReadEra.same("Faust", "", "Faust", "") && !ReadEra.same("Die Verwandlung", "Kafka", "Die Verwandlung", "Ovid"), "");

        try { BookFile.open(bak, "ReadEra.bak"); check("readera: opened as a book it is recognised", false, "no error"); } catch (ReadEra.IsOne e) { check("readera: opened as a book it is recognised", true, ""); }
        try (java.io.InputStream in = new java.io.FileInputStream(bak)) { Backup.read(in, new java.util.HashMap<>(), new HashSet<>()); check("readera: restored as a backup of Glossa it is recognised", false, ""); } catch (ReadEra.IsOne e) { check("readera: restored as a backup of Glossa it is recognised", true, ""); }
        try { ReadEra.read(zip("a.txt", "x")); check("readera: another zip is refused", false, ""); } catch (java.io.IOException e) { check("readera: another zip is refused", e.getMessage().contains("not a backup"), e.getMessage()); }
        try { ReadEra.read(zip("colls.json", "[", "docs_1.json", "[{\"uri\":")); check("readera: half a file is said, no crash", false, ""); } catch (java.io.IOException e) { check("readera: half a file is said, no crash", true, ""); }
    }
}
