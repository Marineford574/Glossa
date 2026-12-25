import com.batchmine.pocket.core.*;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Every kind of book file the phone opens (BookFile). books/m.*: one book as an EPUB and as Calibre made Kindle books of it: MOBI 6 (old), both in one (both), KF8 (azw3); huff: the same text in the
 * packing of Amazon's own tools (written for this test and read the same way by KindleUnpack), drm: with the mark of copy protection. books/w.*: from python-docx and LibreOffice.
 */
final class BooksTest {
    private static File dir;

    static void run() throws Exception {
        dir = Files.createTempDirectory("books").toFile();
        BookFile e = BookFile.open(new File("coretest/books/m.epub"), "m.epub");
        for (String n : new String[]{"m-old.mobi", "m-both.mobi", "m.azw3", "m-huff.mobi"}) {
            BookFile k = BookFile.open(new File("coretest/books/" + n), n);
            check(n + ": the same chapters and text as the EPUB", text(k.book).equals(text(e.book)) && k.book.chapters.size() == 5, k.book.chapters.size());
            check(n + ": title, author, year, language, cover", k.book.title.equals("Prüfbuch Šč") && "Miroslav Krleža".equals(k.meta.get("creator")) && "1932".equals(k.meta.get("aired")) && k.book.lang.equals("de") && k.cover != null && k.cover.length > 200, k.book.title + k.meta);
        }
        check("kindle: known without its name", text(BookFile.open(new File("coretest/books/m.azw3"), "download").book).equals(text(e.book)), "");
        check("kindle: copy protection is said", fails("m-drm.mobi", Files.readAllBytes(new File("coretest/books/m-drm.mobi").toPath())).contains("copy protection"), "");
        byte[] cut = Arrays.copyOf(Files.readAllBytes(new File("coretest/books/m-old.mobi").toPath()), 9000);
        check("kindle: half a file is damaged, not a crash", fails("half.mobi", cut).equals(Why.DAMAGED), fails("half.mobi", cut));

        String word = null;
        for (String n : new String[]{"w.docx", "w.odt", "w.rtf"}) {
            BookFile w = BookFile.open(new File("coretest/books/" + n), n);
            check(n + ": headings are chapters, title and author", w.book.chapters.size() == 3 && w.book.chapters.get(0).title.equals("Poglavlje 1: Šuma") && w.book.title.equals("Četiri godišnja doba") && "Ivana Brlić".equals(w.meta.get("creator")), text(w.book));
            check(n + ": letters of all kinds", w.book.chapters.get(0).paras.get(0).equals("Đak je išao kroz šumu i pjevao, 0. put & još.") && w.book.chapters.get(0).paras.get(4).equals("Красная шапочка пошла в лес. λέγει ὁ Σωκράτης. 猫が好き。"), w.book.chapters.get(0).paras);
            if (word == null) word = text(w.book);
            check(n + ": the same text as the others", text(w.book).equals(word), "");
        }

        String fb = "<?xml version=\"1.0\" encoding=\"windows-1251\"?><FictionBook xmlns:l=\"x\"><description><title-info><author><first-name>Лев</first-name><last-name>Толстой</last-name></author><book-title>Война</book-title>"
                + "<annotation><p>О войне.</p></annotation><date>1869</date><coverpage><image l:href=\"#c.jpg\"/></coverpage><lang>ru</lang></title-info></description><body><title><p>Война</p></title>"
                + "<section><title><p>Часть первая</p></title><section><title><p>I</p></title><p>Ну что, <emphasis>князь</emphasis><a l:href=\"#n1\" type=\"note\">[1]</a>.</p><empty-line/><p>Второй.</p></section>"
                + "<section><title><p>II</p></title><p>Дальше.</p><poem><stanza><v>Строка раз</v><v>Строка два</v></stanza></poem></section></section></body><body name=\"notes\"><section id=\"n1\"><p>Примечание.</p></section></body>"
                + "<binary id=\"c.jpg\" content-type=\"image/jpeg\">/9j/4AAQSkZJRg==</binary></FictionBook>";
        BookFile f = open("w.fb2", fb.getBytes(Charset.forName("windows-1251")));
        check("fb2: chapters with the part's name, no notes", names(f.book).equals("[Часть первая · I, II]") && text(f.book).equals("Ну что, князь.|Второй.|Дальше.|Строка раз|Строка два"), names(f.book) + text(f.book));
        check("fb2: details and cover", "Лев Толстой".equals(f.meta.get("creator")) && "1869".equals(f.meta.get("aired")) && "О войне.".equals(f.meta.get("desc")) && f.book.title.equals("Война") && f.cover.length == 10, f.meta);
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(o)) { z.putNextEntry(new ZipEntry("readme.jpg")); z.putNextEntry(new ZipEntry("w.fb2")); z.write(fb.getBytes(Charset.forName("windows-1251"))); }
        check("fb2.zip", text(open("w.fb2.zip", o.toByteArray()).book).equals(text(f.book)), "");

        Book h = open("p.html", ("<html lang=it><head><title>Il mare &amp; noi</title><style>p{}</style></head><body><script>if (a<b) x()</script><h1>Uno</h1><p>C&rsquo;&egrave; il mare.<br><br>Calmo<h2>Due</h2><div>3 &lt; 5 e <b>poi</b>\n basta</div></body>").getBytes(StandardCharsets.UTF_8)).book;
        check("html: headings, names of letters, no scripts", h.title.equals("Il mare & noi") && h.lang.equals("it") && names(h).equals("[Uno, Due]") && text(h).equals("C’è il mare.|Calmo|3 < 5 e poi basta"), names(h) + text(h));
        Book m = open("n.md", "---\ntitle: x\n---\n# Uno\n\nUn *bel* giorno,\nil **mare** e [noi](http://x.y). snake_case\n\n- primo\n- secondo\n\nDue\n---\n\n> Citato.\n".getBytes(StandardCharsets.UTF_8)).book;
        check("markdown", names(m).equals("[Uno, Due]") && text(m).equals("Un bel giorno, il mare e noi. snake_case|primo|secondo|Citato."), names(m) + text(m));
        check("txt: Windows' \"Unicode\"", text(open("a.txt", "\uFEFFČovjek i žaba.\r\n\r\nKraj.".getBytes(StandardCharsets.UTF_16LE)).book).equals("Čovjek i žaba.|Kraj."), "");
        check("txt: a sign that was already lost does not spoil the rest", Book.decode("Čovjek \uFFFD i žaba, šuma, kuća, đak, čaša, žena, šećer, ključ, noć, moć, reći, peći, žuč, šaš, čičak".getBytes(StandardCharsets.UTF_8)).startsWith("Čovjek"), "");
        check("letters printed as one are two", text(open("l.html", "<html><p>oﬃcina ﬁnis ﬂos</p></html>".getBytes(StandardCharsets.UTF_8)).book).equals("officina finis flos"), "");

        check("what it is not is said in words", fails("x.djvu", "AT&TFORM\0\0\0\0DJVM".getBytes()).contains("DjVu") && fails("x.doc", new byte[]{(byte) 0xd0, (byte) 0xcf, 0x11, (byte) 0xe0, 0, 0}).contains(".docx") && fails("x.bin", new byte[]{1, 0, 2, 0, 3}).contains("does not know")
                && fails("x.kfx", "CONT\2\0".getBytes()).contains("KFX") && fails("x.txt", new byte[0]).contains("no text"), "");
        check("pdf: only recognised here", BookFile.open(write("x.pdf", "%PDF-1.4".getBytes()), "x.pdf").pdf != null, "");
        List<String> beside = Arrays.asList("Libro.epub", "Libro.mobi", "Libro.pdf", "Altro.mobi", "note.md", "War.fb2.zip");
        StringBuilder b = new StringBuilder();
        for (String n : beside) if (BookFile.inFolder(n) && !BookFile.better(n, beside)) b.append(n).append(' ');
        check("folder: each book once, in its best file", b.toString().equals("Libro.epub Altro.mobi War.fb2.zip "), b);

        List<String> pages = new ArrayList<>();
        for (int i = 1; i <= 12; i++) pages.add("TRI SINA\n\n" + (i == 1 || i == 7 ? "Poglavlje " + (i + 1) / 6 + "\n\n" : "") + "Prva rečenica na strani koja je do-\nvoljno duga da se prelomi " + "i traje ".repeat(i) + "do kraja\nretka.\n\n" + "Druga ".repeat(i) + "ide dalje na\n\n" + i);
        for (int i = 1; i < 12; i++) pages.set(i, pages.get(i).replace("Prva rečenica", i == 6 ? "Prva rečenica" : "sljedeću stranu" + "a".repeat(i) + ". Prva rečenica"));
        check("pdf: it has text", PdfText.has(pages) && !PdfText.has(Arrays.asList("", " 1 ", "", "Scan", "")), "");
        Book p = PdfText.book(pages, new ArrayList<>(), "Tri sina");
        check("pdf: chapters, no page heads and numbers, cut words whole, sentences over the page", names(p).equals("[Poglavlje 0, Poglavlje 1]") && !text(p).contains("TRI SINA") && text(p).contains("koja je dovoljno duga da se") && text(p).contains("Druga ide dalje na sljedeću stranua."), names(p) + text(p));
        Book q = PdfText.book(pages, Arrays.asList(new PdfText.Mark("A", 0, 1), new PdfText.Mark("a1", 0, 2), new PdfText.Mark("B", 5, 1)), "Tri sina");
        check("pdf: bookmarks are the chapters", names(q).equals("[A, B]"), names(q));
        pages.replaceAll(s -> s.replaceAll("Poglavlje \\d", ""));
        check("pdf: without either, ten pages each", names(PdfText.book(pages, new ArrayList<>(), "T")).equals("[Pages 1–10, Pages 11–12]"), names(PdfText.book(pages, new ArrayList<>(), "T")));
        String[] prose = {"Finem autem facere non possumus, quin in memoriam", "reuocemus testem amicum, cuius scintilla, nemo dubitat,", "incendium excitauit magnum.", "Plane, cum lingua Graeca aliter ac hodiernis rationibus", "aliarum linguarum egeret libris, nobis apparuit."};
        StringBuilder each = new StringBuilder();
        for (int i = 0; i < 60; i++) each.append(prose[i % 5]).append("\n\n");
        Book one = PdfText.book(Arrays.asList(each.toString()), new ArrayList<>(), "T");
        check("pdf: every line a paragraph of its own in the file: put together again", one.chapters.get(0).paras.get(0).equals("Finem autem facere non possumus, quin in memoriam reuocemus testem amicum, cuius scintilla, nemo dubitat, incendium excitauit magnum.") && one.paraCount() >= 12, text(one));
        String verse = "Nel mezzo del cammin di nostra vita\n\nMi ritrovai per una selva oscura\n\nChé la diritta via era smarrita.\n\n".repeat(20);
        check("pdf: verses stay lines", PdfText.book(Arrays.asList(verse), new ArrayList<>(), "T").paraCount() == 60, "");
        Dict.deleteTree(dir);
    }

    private static void check(String what, boolean ok, Object got) { CoreTest.check(what, ok, got); }
    private static File write(String name, byte[] raw) throws IOException { File f = new File(dir, name); Files.write(f.toPath(), raw); return f; }
    private static BookFile open(String name, byte[] raw) throws IOException { return BookFile.open(write(name, raw), name); }
    private static String fails(String name, byte[] raw) { try { open(name, raw); return "it opened"; } catch (IOException e) { return Why.of(e); } }
    private static String text(Book b) { List<String> l = new ArrayList<>(); for (Book.Chapter c : b.chapters) l.addAll(c.paras); return String.join("|", l); }
    private static String names(Book b) { List<String> l = new ArrayList<>(); for (Book.Chapter c : b.chapters) l.add(c.title); return l.toString(); }
}
