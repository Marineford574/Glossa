import com.batchmine.pocket.core.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The names of the chapters. toc-cases.json is the same file as in the PC app (tests/toc-cases.json): both must give the same names. */
final class TocTest {
    static void run() throws Exception {
        counts();
        for (Object o : Json.arr(Json.parse(new String(Files.readAllBytes(new File("coretest/toc-cases.json").toPath()), StandardCharsets.UTF_8)))) {
            Map<String, Object> c = Json.obj(o);
            Book b = Book.fromJson(c);
            int paras = b.paraCount();
            Toc.improve(b);
            StringBuilder want = new StringBuilder();
            for (Object w : Json.arr(c.get("want"))) { Map<String, Object> m = Json.obj(w); want.append(Boolean.TRUE.equals(m.get("gap")) ? "--- " : "").append(Json.arr(m.get("over"))).append(m.get("title")).append('\n'); }
            String got = names(b);
            CoreTest.check("contents: " + c.get("name"), got.equals(want.toString()) && b.paraCount() == paras, "\n" + got + "instead of\n" + want);
            Toc.improve(b);
            CoreTest.check("contents: " + c.get("name") + ", again", got.equals(names(b)), "\n" + names(b));
        }

        Book plain = Book.fromText("Zweiter Teil\n\nErstes Kapitel.\n\n_Der lange Weg_\n\nEr ging fort, und der Wind kam vom großen Fluss herüber in das stille Dorf.\n\nZweites Buch lag dort.\n\nZweites Kapitel.\n\n_Die Post_\n\nSie blieb hier, und der Wind kam vom großen Fluss herüber in das stille Dorf.\n\n3. Kapitel: Heimkehr\n\nEr kam an.", "T");
        plain.names();
        CoreTest.check("contents: a plain text", names(plain).equals("[Zweiter Teil]Erstes Kapitel: Der lange Weg\n[]Zweites Kapitel: Die Post\n[]3. Kapitel: Heimkehr\n") && plain.chapters.get(0).paras.size() == 3, "\n" + names(plain));

        again();
        String text = "Der alte Müller ging am Abend langsam durch das stille Dorf, und der Wind kam vom großen Fluss herüber. ";
        String ncx = "<ncx><head/><docTitle><text>Das Tal</text></docTitle><navMap>"
                + p("Umschlag", "cover.html", "") + p("ERSTER TEIL: DAS TAL", "t1.html", p("ERSTES BUCH", "k1.html", p("Erstes Kapitel: Der Abend", "k1.html#a", "") + p("Zweites Kapitel: Der Morgen", "k2.html", "")))
                + p("ZWEITER TEIL", "t2.html", p("Drittes Kapitel", "k3.html", p("Am Fluss", "k3.html#s1", "") + p("Im Wald", "k3.html#s2", ""))) + p("Anhang A", "app.html#a", "") + p("Anhang B", "app.html#b", "") + "</navMap><pageList><pageTarget><navLabel><text>7</text></navLabel><content src='k2.html#p7'/></pageTarget></pageList></ncx>";
        Map<String, String> f = new LinkedHashMap<>();
        f.put("cover.html", "<img src='c.jpg'/>");
        f.put("t1.html", "<img src='t1.jpg'/>");
        f.put("k1.html", "<h3 id='a'>ERSTES<br/>KAPITEL</h3><h4>DER ABEND</h4><p>" + text + "</p>");
        f.put("k2.html", "<h3>ZWEITES KAPITEL</h3><p>" + text + "</p>");
        f.put("k2b.html", "<p>Weiter ging er. " + text + "</p>");
        f.put("t2.html", "<h1>ZWEITER TEIL</h1><h2>DER WALD</h2>");
        f.put("k3.html", "<h3>DRITTES KAPITEL</h3><p class='n'>DER BRIEF</p><p>" + text + "</p><h4 id='s1'>Am Fluss</h4><p>" + text + "</p><h4 id=\"s2\">Im Wald</h4><p>" + text + "</p>");
        f.put("app.html", "<h2 id='a'>Anhang A</h2><p>" + text.repeat(40) + "</p><a id='b'></a><h2>Anhang B</h2><p>" + text.repeat(40) + "</p>");
        Book b = epub(f, ncx);
        CoreTest.check("epub: parts whose page is a picture, one chapter in two files, two in one", names(b).equals("[ERSTER TEIL: DAS TAL, ERSTES BUCH]Erstes Kapitel: Der Abend\n[]Zweites Kapitel: Der Morgen\n[]ZWEITER TEIL: DER WALD\n[]Drittes Kapitel: Der Brief\n[]Anhang A\n[]Anhang B\n"), "\n" + names(b));
        CoreTest.check("epub: the text goes with them", b.chapters.get(1).paras.size() == 3 && b.chapters.get(3).paras.size() == 7 && b.chapters.get(4).paras.size() == 2 && b.chapters.get(5).paras.get(0).equals("Anhang B"), b.toJson());
        b = epub(f, "<ncx><navMap/></ncx>");
        CoreTest.check("epub: no list at all", b.chapters.size() == 5 && b.chapters.get(1).paras.size() == 3 && b.chapters.get(0).title.equals("Erstes Kapitel: Der Abend"), "\n" + names(b));

        File d = Files.createTempDirectory("toc").toFile(), s = new File(d, "x.json");
        Book old = Book.fromJson(Json.obj(Json.arr(Json.parse(new String(Files.readAllBytes(new File("coretest/toc-cases.json").toPath()), StandardCharsets.UTF_8))).get(0)));
        old.write(s);
        s.setLastModified(1_700_000_000_000L);
        String first = names(Book.read(s));
        CoreTest.check("a stored book gets the names, and keeps them and its date", first.contains("Zweites Kapitel: Der Rat von Hohenau") && new String(Files.readAllBytes(s.toPath()), StandardCharsets.UTF_8).contains("\"toc\":1") && s.lastModified() == 1_700_000_000_000L
                && names(Book.read(s)).equals(first) && Book.read(s).chapters.get(3).raw.equals("ZWEITES KAPITEL") && d.list().length == 1, first);
    }

    /** The file of a book that is here already, opened again: its parts come, its text and places stay. */
    static void again() {
        Book old = new Book(), fresh = new Book();
        old.title = fresh.title = "Das Tal"; old.lang = fresh.lang = "de";
        String[] n = {"Elftes Kapitel: Der Stein", "Erstes Kapitel: Die Zähmung", "Zweites Kapitel: Die Sümpfe"};
        for (int i = 0; i < 3; i++) for (Book b : new Book[]{old, fresh}) {
            Book.Chapter c = new Book.Chapter(b == old ? n[i] : n[i].toUpperCase());
            c.paras.add("In Kapitel " + i + " ging der alte Müller am Abend langsam durch das stille Dorf, und der Wind kam vom großen Fluss herüber.");
            if (b == fresh && i == 1) c.over.add("VIERTES BUCH");
            b.chapters.add(c);
        }
        old.chapters.get(0).paras.add("Nur hier.");
        old.names();
        boolean gap = old.chapters.get(0).title.equals(n[0]);
        CoreTest.check("contents: read again from the file", gap && Toc.bring(old, fresh) && names(old).contains("[VIERTES BUCH]Erstes Kapitel: Die Zähmung") && old.chapters.get(0).paras.size() == 2, "\n" + names(old));
        Book other = new Book();
        other.title = "Das Tal";
        other.chapters.add(new Book.Chapter("Erstes Kapitel"));
        other.chapters.get(0).paras.add("Ein ganz anderes Buch mit demselben Namen, das mit dem ersten nichts zu tun hat als eben diesen Namen.");
        CoreTest.check("contents: another book of the same name", !Toc.bring(old, other), "");
    }

    /** count-cases.json: [1 = counts, text] for each paragraph; the same file as in the PC app. */
    static void counts() throws Exception {
        for (Object o : Json.arr(Json.parse(new String(Files.readAllBytes(new File("coretest/count-cases.json").toPath()), StandardCharsets.UTF_8)))) {
            Map<String, Object> c = Json.obj(o);
            Book b = new Book();
            b.chapters.add(new Book.Chapter("x"));
            int own = 0, other = 0;
            StringBuilder wrong = new StringBuilder();
            List<Integer> want = new ArrayList<>();
            for (Object x : Json.arr(c.get("paras"))) {
                String t = Json.str(Json.arr(x).get(1), "");
                int n = Subs.words(t).size();
                b.chapters.get(0).paras.add(t);
                if (Json.num(Json.arr(x).get(0), 0) == 1) own += n; else other += n;
                want.add(own);
            }
            WordCount w = WordCount.of(b, Json.str(c.get("lang"), ""));
            for (int i = 0; i < want.size(); i++) if (w.read(0, i + 1) != want.get(i)) wrong.append(i).append(": ").append(w.read(0, i + 1)).append(" not ").append(want.get(i)).append("; ");
            CoreTest.check("words: " + c.get("name"), wrong.length() == 0 && w.total == own && w.other == other && w.chapter(0) == own && w.read(0, 0) == 0 && w.read(5, 0) == own, wrong + " " + w.total + "+" + w.other);
        }
        CoreTest.check("words: how they are written", WordCount.say(1234567).equals("1,234,567"), WordCount.say(1234567));
    }

    private static String p(String t, String src, String in) { return "<navPoint id=\"x\"><navLabel>\n<text>" + t + "</text></navLabel><content src=\"" + src + "\"/>" + in + "</navPoint>"; }

    private static Book epub(Map<String, String> f, String ncx) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        StringBuilder items = new StringBuilder(), spine = new StringBuilder();
        for (String n : f.keySet()) { items.append("<opf:item media-type='application/xhtml+xml' href='").append(n).append("' id='i").append(n).append("'/>"); spine.append("<opf:itemref linear='yes' idref='i").append(n).append("'/>"); }
        try (ZipOutputStream z = new ZipOutputStream(o)) {
            put(z, "META-INF/container.xml", "<container><rootfiles><rootfile full-path='O/c.opf'/></rootfiles></container>");
            put(z, "O/c.opf", "<opf:package><dc:title>Das Tal</dc:title><dc:language>de</dc:language><opf:manifest><opf:item id='ncx' href='toc.ncx' media-type='application/x-dtbncx+xml'/>" + items + "</opf:manifest><opf:spine>" + spine + "</opf:spine></opf:package>");
            put(z, "O/toc.ncx", ncx);
            for (Map.Entry<String, String> e : f.entrySet()) put(z, "O/" + e.getKey(), "<html><head><title>x</title></head><body>" + e.getValue() + "</body></html>");
        }
        Book b = Book.fromEpub(new ByteArrayInputStream(o.toByteArray()), "x");
        b.names();
        return b;
    }

    private static void put(ZipOutputStream z, String n, String s) throws Exception { z.putNextEntry(new ZipEntry(n)); z.write(s.getBytes(StandardCharsets.UTF_8)); }

    private static String names(Book b) { StringBuilder s = new StringBuilder(); for (Book.Chapter c : b.chapters) s.append(c.gap ? "--- " : "").append(c.over).append(c.title).append('\n'); return s.toString(); }
}
