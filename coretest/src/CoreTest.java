import com.batchmine.pocket.core.*;
import java.io.*; import java.nio.file.*; import java.util.*;
public class CoreTest {
  static int fails = 0;
  /** 28 Dec 2026, the Latin plan: answers are marked as glossa_latinbooks.py does on the PC (the same cases as test_latinbooks.py and a few more). */
  static void latin() {
    String[][] c = {   // kind, question, answers (JSON), given (| between several), right?
        {"exact", "", "[\"magna oppida\"]", "oppida magna", "yes"}, {"exact", "", "[\"magna oppida\"]", "oppidum magnum", "no"},
        {"exact", "", "[\"Fēlēs ā cane vidētur.\"]", "A cane feles videtur", "yes"}, {"exact", "", "[\"Fēlēs ā cane vidētur.\"]", "Fēlēs cane vidētur", "no"},
        {"exact", "", "[\"canis magnus fēlēsque\"]", "magnus fēlēsque canis", "no"}, {"exact", "", "[\"iuvat\"]", "JUVAT!", "yes"},
        {"label", "", "[\"nom.\",\"acc.\"]", "acc.|nom.", "yes"}, {"label", "", "[\"nom.\",\"acc.\"]", "acc.", "no"}, {"match", "", "[\"Canis lātrat.\"]", "Canis lātrat.", "yes"},
        {"ask", "Ubi est canis?", "[\"Canis {in viā} est\"]", "in via", "yes"}, {"ask", "Ubi est canis?", "[\"Canis {in viā} est\"]", "canis est", "no"}, {"ask", "Ubi est canis?", "[\"Canis {in viā} est\"]", "canis in via non est", "no"},
        {"ask", "Quī currunt?", "[\"{Canis fēlēsque} currunt\"]", "canis et feles", "yes"}, {"ask", "Quī currunt?", "[\"{Canis et fēlēs} currunt\"]", "canis felesque currunt", "yes"},
        {"gaps", "Can_ magn_ est.", "[[\"is\"],[\"us\"]]", "is|us", "yes"}, {"gaps", "Can_ magn_ est.", "[[\"is\"],[\"us\"]]", "us|is", "no"},
        {"gaps", "Hīc sunt _ _.", "[[\"canis\"],[\"fēlēs\",\"fēlis\"]]", "felis|canis", "yes"}, {"gaps", "Hīc sunt _ _.", "[[\"canis\"],[\"fēlēs\"]]", "canis|canis", "no"}, {"own", "", "[\"x\"]", "y", "self"}};
    for (String[] x : c) {
      Map<String, Object> it = new LinkedHashMap<>();
      it.put("t", x[1]); it.put("a", Json.parse(x[2]));
      LatinMark.Result r = LatinMark.of(x[0], it, Arrays.asList(x[3].split("\\|")));
      check("Latin " + x[0] + ": " + x[3] + " for " + x[2], (r.right == null ? "self" : r.right ? "yes" : "no").equals(x[4]), r.right);
    }
  }

  /** Errors as they reach the screen. */
  static void why() {
      Object[][] c = {
          {new java.net.ConnectException("failed to connect to /192.168.1.5 (port 8777) from /192.168.1.9 (port 4)"), Why.PC_GONE}, {new java.net.SocketTimeoutException("timeout"), Why.PC_GONE},
          {new java.io.IOException("write failed: ENOSPC (No space left on device)"), Why.FULL}, {new java.io.IOException("could not cut the sound", new java.io.IOException("ENOSPC")), Why.FULL},
          {new java.io.IOException("Groq cannot be reached", new java.net.ConnectException("x")), "Groq cannot be reached."},
          {new java.io.FileNotFoundException("/storage/emulated/0/a.epub: open failed: ENOENT (No such file or directory)"), Why.GONE}, {new java.io.FileNotFoundException("/x: open failed: EACCES (Permission denied)"), Why.CLOSED},
          {new SecurityException("Permission Denial: reading com.android.providers"), Why.CLOSED}, {new java.util.zip.ZipException("invalid stored block lengths"), Why.DAMAGED},
          {new java.io.IOException("unexpected end of stream on http://192.168.1.5"), Why.BROKE}, {new java.net.SocketException("Connection reset"), Why.BROKE},
          {new java.io.IOException("expected , or } in an object"), Why.UNREAD}, {new java.io.IOException("unknown"), Why.OLD}, {new java.io.IOException("the PC answered 404"), Why.OLD},
          {new NullPointerException("Attempt to invoke virtual method 'int java.lang.String.length()' on a null object reference"), Why.INSIDE}, {new IllegalStateException(), Why.INSIDE}, {null, Why.INSIDE},
          {new java.io.IOException("no text found in the EPUB"), "No text found in the EPUB."}, {new java.io.IOException("Link the PC first (Settings)"), "Link the PC first (Settings)"},
          {new java.io.IOException(new java.net.SocketTimeoutException("timeout")), Why.PC_GONE}, {new RuntimeException(new java.io.IOException("No space left on device")), Why.FULL}};
      for (Object[] x : c) check("why: " + x[0], Why.of((Throwable) x[0]).equals(x[1]), Why.of((Throwable) x[0]));
      check("why: a site is not the PC", !Why.web(new java.net.UnknownHostException("api.github.com")).contains("PC") && Why.of(new java.io.IOException("GitHub answered 503")).startsWith("GitHub has a problem"), Why.web(new java.net.UnknownHostException("x")));
      check("why: at the end of a sentence", Why.after(new NullPointerException()).equals(".") && Why.after(new java.io.IOException("ENOSPC")).equals(": " + Why.FULL), "");
  }

  static void check(String name, boolean ok, Object info) { System.out.println((ok ? "  ok  " : "  FAIL ") + name + (ok ? "" : "  " + info)); if (!ok) fails++; }
  static Set<String> set(String... x) { return new HashSet<>(Arrays.asList(x)); }
  /** 24 Dec 2026, the Reader's help: sentences and the word list. */
  static void readHelp() {
    String[][] cut = {{"it", "È qui. Il sig. Rossi disse: «Vieni!» Poi andò via.", "È qui.|Il sig. Rossi disse: «Vieni!»|Poi andò via."},
        {"it", "Sì. Ma A. Manzoni no.", "Sì.|Ma A. Manzoni no."}, {"de", "Dr. Müller kam. Er sagte nichts.", "Dr. Müller kam.|Er sagte nichts."}, {"ru", "Он ушёл… Она осталась!", "Он ушёл…|Она осталась!"},
        {"it", "Nel mezzo del cammin\ndi nostra vita. Ahi", "Nel mezzo del cammin\ndi nostra vita.|Ahi"}, {"it", "  ", ""}};
    for (String[] c : cut) {
      StringBuilder b = new StringBuilder();
      for (int[] x : ReadHelp.sentences(c[1], c[0])) b.append(b.length() > 0 ? "|" : "").append(c[1], x[0], x[1]);
      check("sentences: " + c[1], b.toString().equals(c[2]), b);
    }
    java.util.List<java.util.List<String>> bk = Arrays.asList(Arrays.asList("Il gatto dorme. Il gatto nero dorme sul tetto con la volpe e la lepre.", "Gatto e 1984."), Arrays.asList("La volpe corre."));
    Set<String> know = set("il", "la", "e", "con", "sul", "nero", "corre");
    java.util.function.Function<String, String> st = w -> know.contains(w.toLowerCase()) ? "k" : "u";
    ReadHelp.Words ws = ReadHelp.words(bk, 0, 1, st), all = ReadHelp.words(bk, 0, 2, st);
    check("word list: the most frequent first", ws.rows.get(0).word.equals("gatto") && ws.rows.get(0).n == 3 && ws.rows.get(1).word.equals("dorme") && ws.rows.size() == 5, ws.rows.size());
    check("word list: numbers and single letters are not counted", ws.total == 15 && ws.known == 7, ws.total + " " + ws.known);
    check("word list: how much you know", ws.percent(0) == 46.7 && ws.percent(1) == 66.7 && ws.percent(99) == 100, ws.percent(1));
    check("word list: the whole book", all.rows.stream().anyMatch(r -> r.word.equals("volpe") && r.n == 2 && r.at.get(1)[0] == 1), all.rows.size());
    check("word list: the best sentence", ReadHelp.best(ws.rows.get(1), bk, "it", st).equals("Il gatto dorme."), ReadHelp.best(ws.rows.get(1), bk, "it", st));
  }

  private static BookSort.Row book(String title, String author, int known, int year, long chars, float read, long last, String... tags) {
    BookSort.Row r = new BookSort.Row();
    r.title = title; r.author = author; r.known = known; r.year = year; r.chars = chars; r.read = read; r.last = last; r.tags = new ArrayList<>(Arrays.asList(tags));
    return r;
  }

  private static String names(List<? extends BookSort.Row> rows) { StringBuilder b = new StringBuilder(); for (BookSort.Row r : rows) b.append(r.title.charAt(0)); return b.toString(); }

  private static String sorted(List<BookSort.Row> rows, String by) { List<BookSort.Row> l = new ArrayList<>(rows); BookSort.sort(l, by); return names(l); }

  private static SeriesSort.Row series(String name, int eps, int done, boolean begun, int known, long last) {
    SeriesSort.Row r = new SeriesSort.Row();
    r.name = name; r.eps = eps; r.done = done; r.begun = begun; r.known = known; r.last = last;
    return r;
  }

  private static String sortedS(List<SeriesSort.Row> rows, String by) {
    List<SeriesSort.Row> l = new ArrayList<>(rows);
    SeriesSort.sort(l, by);
    StringBuilder b = new StringBuilder(); for (SeriesSort.Row r : l) b.append(r.name.charAt(0)); return b.toString();
  }

  /** The orders, lists and groups of the book and the video library (24 Dec 2026). */
  private static Grade.Mark mark(String kind, String answer, String want) { return Grade.of(kind, Arrays.asList(answer.split("\\|", -1)), Arrays.asList(want.split("\\|", -1))); }

  /** 24 Dec 2026: how a grammar answer is marked, and what fits into 5, 15 or 30 minutes. */
  private static void practise() {
    check("drill: right, whatever the capitals and full stops", mark("type", " dem. ", "Dem").ok && mark("type", "dem|der", "dem|der").ok, "");
    Grade.Mark m = mark("type", "perche", "perché");
    check("drill: right without the accent, but said", m.ok && m.close && m.note.contains("perché"), m.note);
    check("drill: ß and ss, Greek without breathings", mark("type", "Strasse", "Straße").ok && mark("type", "ανθρωπος", "ἄνθρωπος").ok, "");
    m = mark("type", "gebaut", "gebauten");
    check("drill: the right word in a wrong form", !m.ok && m.close, m.note);
    check("drill: another word, or nothing", !mark("type", "Haus", "gebauten").close && !mark("type", "", "dem").ok && !mark("type", "dem|", "dem|der").ok, "");
    check("drill: a wrong choice is not 'nearly'", !mark("choose", "dem", "den").close, "");
    check("drill: words in order", mark("order", "das Buch liegt hier", "Das Buch liegt hier.").ok && mark("order", "本を読む", "本 を 読む").ok, "");
    m = mark("order", "hier liegt das Buch", "Das Buch liegt hier.");
    check("drill: the same words in another order may be right", !m.ok && m.maybe && !mark("order", "das Buch", "Das Buch liegt hier").maybe, m.note);

    List<String> w = Arrays.asList("Ich sehe den Mann.", "Den Mann sehe ich.");
    check("sentence: one of the right ones, whatever the capitals", Grade.sentence("de", "den mann sehe ich", w).ok && !Grade.sentence("de", "sehe ich den Mann", w).ok && !Grade.sentence("de", "", w).ok, "");
    m = Grade.sentence("it", "e bello", Arrays.asList("È bello."));
    check("sentence: right without the accent, but said", m.ok && m.note.contains("È bello"), m.note);
    check("sentence: Latin and Greek in any order", Grade.sentence("la", "puella rosam amat", Arrays.asList("Puella amat rosam.")).ok && Grade.sentence("grc", "λεγει ο ανηρ", Arrays.asList("ὁ ἀνὴρ λέγει.")).ok, "");
    check("sentence: the most like it is shown", Grade.nearest("Den Mann sehen ich", w).equals("Den Mann sehe ich."), "");

    Map<String, Double> h = new HashMap<>();
    check("session: nothing there", Plan.of(15, h).isEmpty(), "");
    h.put("review", 9.0); h.put("anki", 12.0); h.put("queue", 3.0); h.put("grammar", 4.0); h.put("read", 999.0); h.put("watch", 999.0);
    for (int min : new int[]{5, 15, 30}) {
      Map<String, Integer> p = Plan.of(min, h);
      int sum = 0; for (int x : p.values()) sum += x;
      check("session of " + min + ": adds up, a few steps, one text or scene in it", sum == min && p.size() <= 5 && (p.containsKey("read") || p.containsKey("watch")) && p.keySet().iterator().next().equals("review") && !p.containsValue(0), p);
      check("session of " + min + ": not longer than there is work", p.getOrDefault("review", 0) <= 9 && p.getOrDefault("queue", 0) <= 3, p);
    }
    h.clear(); h.put("review", 1.0);
    check("session: one minute of work is one minute", Plan.of(30, h).toString().equals("{review=1}"), Plan.of(30, h));
    h.clear(); h.put("watch", 999.0);
    check("session: only a video", Plan.of(15, h).toString().equals("{watch=15}"), Plan.of(15, h));
  }

  /** 24 Dec 2026: what a TV gets. */
  private static void onTv() {
    check("tv: a part of a file", Arrays.toString(com.batchmine.pocket.core.TvKind.range("bytes=10-19", 100)).equals("[10, 19]") && Arrays.toString(com.batchmine.pocket.core.TvKind.range("bytes=90-", 100)).equals("[90, 99]")
        && Arrays.toString(com.batchmine.pocket.core.TvKind.range("bytes=-5", 100)).equals("[95, 99]") && com.batchmine.pocket.core.TvKind.range("bytes=100-", 100) == null && com.batchmine.pocket.core.TvKind.range("bytes=a-b", 100) == null, "");
    java.util.function.Function<String, Boolean> plays = j -> com.batchmine.pocket.core.TvKind.plays(Json.obj(Json.parse(j)));
    check("tv: what plays as it is", plays.apply("{\"box\":\"mp4\",\"v\":\"h264\",\"a\":\"aac\",\"h\":1080}") && !plays.apply("{\"box\":\"mkv\",\"v\":\"h264\",\"a\":\"aac\",\"h\":1080}")
        && !plays.apply("{\"box\":\"mp4\",\"v\":\"h264\",\"a\":\"ac3\",\"h\":1080}") && !plays.apply("{\"box\":\"mp4\",\"v\":\"h264\",\"a\":\"aac\",\"h\":1080,\"bits\":10}"), "");
    String v = com.batchmine.pocket.core.TvKind.vtt(Arrays.asList(new Subs.Cue(1, 2, "a\n\nb"), new Subs.Cue(3661.5, 3662, "c")), -1.5, k -> k == 0 ? "a\n\nb" : "c");
    check("tv: subtitles", v.equals("WEBVTT\n\n00:00:00.000 --> 00:00:00.500\na\nb\n\n01:01:00.000 --> 01:01:00.500\nc\n"), v);
  }

  /** 24 Dec 2026: a side of an Anki card as a page, and which sounds belong to it. */
    /** Which video and second a card is from, and the word that was tapped (25 Dec 2026). */
    static void cardSource() {
        CardSource c = CardSource.of(new String[]{"Dove <b>sei</b>?", "<img src=\"one_piece_0007_12m03s450ms.webp\">"});
        check("the PC's file names", c.exact && Math.abs(c.at - 723.45) < 1e-6 && c.is("One Piece 0007.mkv") && !c.is("One Piece 0008.mkv"), "");
        c = CardSource.of(new String[]{"x", "Il treno 1:02:03"});
        check("a source line of the phone", !c.exact && c.at == 3723 && c.is("Il treno.mp4") && c.is("Il_treno [abcdefghijk].mp4"), "");
        c = CardSource.of(new String[]{"One Piece · Episode 7 || 75:12"});
        check("a source line of the PC", c.at == 4512 && c.title.equals("One Piece · Episode 7"), "");
        check("not from a video", CardSource.of(new String[]{"Buch || p. 7", "um 12:30 Uhr war es"}) == null, "");
        String[] f = {"<b>Dove</b> sei?<br>Sono {{c1::qui::here}}.", "video 0:10"};
        check("a field as it is read", CardSource.bare(f[0]).equals("Dove sei? Sono qui."), "");
        check("a gap in a card, with and without a hint", CardSource.bare("Ich {{c1::warte}} {{c2::auf::prep}} dich.").equals("Ich warte auf dich."), "");
        java.util.List<Subs.Cue> l = java.util.Arrays.asList(new Subs.Cue(5, 6, "Ciao."), new Subs.Cue(10.4, 11, "Dove sei?"), new Subs.Cue(12, 14, "Sono qui."), new Subs.Cue(15, 16, "Vieni."));
        Subs.Cue q = CardSource.line(l, CardSource.of(f), f);
        check("two lines on one card", q.start == 10.4 && q.end == 14 && q.text.equals("Dove sei? Sono qui."), "");
        check("no line of it near", CardSource.line(l, CardSource.of(new String[]{"Vieni.", "video 0:05"}), new String[]{"Vieni."}) == null, "");
        String t = "Ich gehe. Der Hund schläft!  Gut.";
        int[] w = AnkiCard.word(t, 16);
        check("the tapped word", t.substring(w[0], w[1]).equals("Hund") && AnkiCard.word(t, 18) != null && AnkiCard.word("a - b", 2) == null, "");
        check("its sentence", AnkiCard.sentence(t, 16).equals("Der Hund schläft!") && AnkiCard.sentence(t, 2).equals("Ich gehe.") && AnkiCard.sentence(t, 31).equals("Gut."), "");
    }

  private static void ankiCard() {
    List<String> files = Arrays.asList("bild.webp", "satz.ogg", "wort.mp3");
    String css = ".card{color:red}\n@font-face{src:url(\"_Inter.ttf\")} .b{background:url(data:image/svg+xml;x)} .c{background:url( '_papier.png' )} .d{background:url(https://a.b/c.png)}";
    String q = "[anki:play:q:0]<b>Hund</b>", a = "[anki:play:q:0]<b>Hund</b><hr id=answer>[anki:play:a:0]<img src=\"bild.webp\">[[type:Word]]";
    check("anki: the question's sound", AnkiCard.sounds(q, a, false, files).toString().equals("[satz.ogg]"), AnkiCard.sounds(q, a, false, files));
    check("anki: the answer plays only its own", AnkiCard.sounds(q, a, true, files).toString().equals("[wort.mp3]"), AnkiCard.sounds(q, a, true, files));
    check("anki: the same sound on both sides", AnkiCard.sounds("[anki:play:q:0]", "x<hr id=\"answer\">[anki:play:a:0]", true, Arrays.asList("satz.ogg")).toString().equals("[satz.ogg]"), "");
    check("anki: an older AnkiDroid names them", AnkiCard.sounds("[sound:a &amp; b.mp3]", "", false, Arrays.asList("a & b.mp3")).toString().equals("[a & b.mp3]"), "");
    check("anki: no sound at all", AnkiCard.sounds("Hund", "dog", true, Arrays.asList("bild.webp")).isEmpty(), "");
    String p = AnkiCard.page(q, a, css, true, files, 1, true, "#000000", "#ffffff");
    check("anki: the page has the card's own look and its night style", p.contains("class=\"card card2 nightMode night_mode mathjax-rendered\"") && p.contains("<style>.card{color:red}"), p);
    check("anki: the design comes after the plain look, so it wins", p.indexOf(".card{color:red}") > p.indexOf("body.glossa-night{"), "");
    check("anki: the sounds are the buttons that designs know", p.contains("class=\"replay-button soundLink\"") && p.contains("<svg class=\"playImage\""), "");
    check("anki: a white design is dimmed at night, one with its own night look is not", p.contains("glossa-night'})()") && !AnkiCard.page(q, a, css + ".nightMode .x{}", true, files, 1, true, "#000", "#fff").contains("glossa-night'})()"), "");
    check("anki: the files of a style", AnkiCard.files(css).toString().equals("[_Inter.ttf, _papier.png]"), AnkiCard.files(css));
    check("anki: the sounds are signs to tap, the typing box is gone", p.contains("glossa://play/satz.ogg") && p.contains("glossa://play/wort.mp3") && !p.contains("[anki:") && !p.contains("[[type:"), p);
    check("anki: no night style on a light page", !AnkiCard.page(q, a, null, false, files, 0, false, "#fff", "#000").contains("night_mode"), "");
    check("anki: the times are plain text", AnkiCard.when("<\u206810\u2069m").equals("<10m"), "");
  }

  private static void library() {
    BookSort.Row p = book("Prozess", "Franz Kafka", 82, 1925, 400000, .4f, 300, "classics"), e = book("Émile", "Erich Kästner", 96, 1929, 200000, 0, 0, "children"),
        z = book("Zeit", "", -1, 0, 0, 0, 0), a = book("Aeneis", "Vergil", 100, -19, 900000, 1, 200, "classics"), v = book("Verwandlung", "Franz Kafka", 91, 1915, 90000, .1f, 400);
    e.added = 900; z.added = 100; a.put = 1; p.stars = 4; v.stars = 5;
    List<BookSort.Row> all = Arrays.asList(p, e, z, a, v);
    check("books: last read, a new one counts from when it came", sorted(all, "recent").equals("ÉVPAZ"), sorted(all, "recent"));
    check("books: easiest and hardest, not counted ones last both ways", sorted(all, "easy").equals("AÉVPZ") && sorted(all, "hard").equals("PVÉAZ"), sorted(all, "easy") + " " + sorted(all, "hard"));
    check("books: best for learning is about 95 %", sorted(all, "fit").equals("ÉVAPZ"), sorted(all, "fit"));
    check("books: by title, the accent does not matter", sorted(all, "title").equals("AÉPVZ"), sorted(all, "title"));
    check("books: by the author's last name, then the title", sorted(all, "author").equals("PVÉAZ"), sorted(all, "author"));
    check("books: by length", sorted(all, "short").equals("VÉPAZ") && sorted(all, "long").equals("APÉVZ"), sorted(all, "short") + " " + sorted(all, "long"));
    check("books: by year, before Christ too", sorted(all, "old").equals("AVPÉZ") && sorted(all, "new").equals("ÉPVAZ"), sorted(all, "old") + " " + sorted(all, "new"));
    check("books: by your stars", sorted(all, "stars").startsWith("VP"), sorted(all, "stars"));
    for (String[] s : BookSort.SORTS) check("books: the order " + s[1] + " keeps every book", sorted(all, s[0]).length() == 5, sorted(all, s[0]));
    int[] n = new int[5];
    for (BookSort.Row r : all) for (int i = 0; i < 5; i++) if (BookSort.inList(r, i)) n[i]++;
    check("books: the lists", Arrays.equals(n, new int[]{5, 2, 2, 1, 0}), Arrays.toString(n));
    check("books: the search", BookSort.matches(e, "emile kastner") && BookSort.matches(p, "classics proz") && !BookSort.matches(p, "kafka zeit"), "");
    java.util.Map<String, List<BookSort.Row>> g = BookSort.group(new ArrayList<>(all), "author", Arrays.asList());
    check("books: groups by author, one book each together, no author last", String.join("|", g.keySet()).equals("Erich Kästner|Franz Kafka|Vergil|Author not known"), g.keySet());
    g = BookSort.group(new ArrayList<>(all), "ease", Arrays.asList());
    check("books: groups by how easy, in the PC's bands", String.join("|", g.keySet()).equals("Easy|Comfortable|Stretch|Hard|Not counted yet"), g.keySet());
    g = BookSort.group(new ArrayList<>(all), "status", Arrays.asList());
    check("books: groups by status", String.join("|", g.keySet()).equals("Reading now|To read|Finished") && names(g.get("Reading now")).equals("PV"), g.keySet());
    p.shelves.add("Two"); v.shelves.add("Two"); v.shelves.add("One");
    g = BookSort.group(new ArrayList<>(all), "shelves", Arrays.asList("One", "Empty", "Two"));
    check("books: your shelves in your order, a book can be on two", String.join("|", g.keySet()).equals("One|Two|On no shelf") && g.get("Two").size() == 2 && g.get("One").size() == 1, g.keySet());
    check("books: years", BookSort.year("12 Mar 1984") == 1984 && BookSort.year("c. 1200") == 1200 && BookSort.year("8 BC") == -8 && BookSort.year(null) == 0 && BookSort.year("soon") == 0, BookSort.year("8 BC"));

    List<SeriesSort.Row> sr = Arrays.asList(series("Done", 6, 6, true, 90, 500), series("Begun", 10, 8, true, 80, 300), series("Late", 10, 1, true, 85, 400), series("New", 8, 0, false, 94, 0), series("Hard", 8, 0, false, 60, 0), series("?", 3, 0, false, -1, 0));
    check("series: watch next: those you are in, then new ones that suit you, finished last", sortedS(sr, "smart").equals("LBNH?D"), sortedS(sr, "smart"));
    check("series: closest to finishing", sortedS(sr, "close").startsWith("BL"), sortedS(sr, "close"));
    check("series: fewest and most episodes left, finished last", sortedS(sr, "left").equals("B?HNLD") && sortedS(sr, "most").equals("LHN?BD"), sortedS(sr, "left") + " " + sortedS(sr, "most"));
    check("series: longest not watched, never watched ones last", sortedS(sr, "stale").startsWith("BLD"), sortedS(sr, "stale"));
    for (String[] s : SeriesSort.SORTS) check("series: the order " + s[1] + " keeps every series", sortedS(sr, s[0]).length() == 6, sortedS(sr, s[0]));
    int[] m = new int[5];
    for (SeriesSort.Row r : sr) for (int i = 0; i < 5; i++) if (SeriesSort.inList(r, i)) m[i]++;
    check("series: the lists", Arrays.equals(m, new int[]{6, 2, 3, 1, 0}), Arrays.toString(m));
  }

  /** The word file is written whole at a sync; what is done in between is a line in its log (26 Dec 2026). */
  static void wordLog(File dir) throws Exception {
    Dict.deleteTree(dir); dir.mkdirs();
    File json = new File(dir, "words_it.json"), log = new File(dir, "words_it.log");
    Map<String,Object> pc = new LinkedHashMap<>(); pc.put("known", Arrays.asList("casa","andare","re")); pc.put("cards", Collections.singletonMap("tornare","young")); pc.put("seen", Collections.singletonMap("volta", 2));
    pc.put("levels", Collections.singletonMap("mare", "1"));
    WordStore s = new WordStore(dir, "it");
    s.pulled(pc);
    byte[] base = java.nio.file.Files.readAllBytes(json.toPath());
    s.lookedUp("Acqua"); s.lookedUp("acqua"); s.markKnown(new HashSet<>(Arrays.asList("Fresca","dopo"))); s.markUnknown(Collections.singleton("re"));
    s.setLevel(Collections.singleton("mare"), "3"); s.setLevel(Collections.singleton("sole"), "4"); s.setLevel(Collections.singleton("casa"), "0");
    Map<String,Object> it = new LinkedHashMap<>(); it.put("word","luna"); it.put("sentence","Prima riga\nseconda \"riga\""); it.put("t", 1766700000000L); s.saveWord(it);
    Map<String,Object> gone = new LinkedHashMap<>(); gone.put("word","via"); s.saveWord(gone); s.unsave("via");
    s.addMined("Stella"); s.addMined("no"); s.removeMined("no");
    Map<String,Object> c1 = new LinkedHashMap<>(); c1.put("word","luna"); c1.put("sentence","La luna."); String keep = s.addPending(c1);
    Map<String,Object> c2 = new LinkedHashMap<>(); c2.put("word","sera"); s.removePending(s.addPending(c2));
    check("word log: a tap does not write the whole file", Arrays.equals(base, java.nio.file.Files.readAllBytes(json.toPath())) && log.isFile(), log.length());
    WordStore b = new WordStore(dir, "it");
    String want = Json.write(s.outgoing());
    check("word log: all of it is back after a restart", Json.write(b.outgoing()).equals(want) && b.knownWords().equals(s.knownWords()) && b.pending().size()==1 && keep.equals(b.pending().get(0).get("id"))
        && b.saved().size()==1 && b.saved().get(0).get("sentence").equals(it.get("sentence")) && !b.hasNoCard("stella") && b.hasNoCard("no") && b.level("mare").equals("3"), Json.write(b.outgoing()) + " / " + want);
    b.lookedUp("altro");
    check("word log: goes on after a restart", new WordStore(dir, "it").outgoing().equals(b.outgoing()), "");
    byte[] l = java.nio.file.Files.readAllBytes(log.toPath());
    java.nio.file.Files.write(log.toPath(), Arrays.copyOf(l, l.length - 5));                         // the phone went off while a line was written
    WordStore cut = new WordStore(dir, "it");
    check("word log: a line cut off loses only itself", Json.write(cut.outgoing()).equals(want) && !log.exists() && new WordStore(dir, "it").outgoing().equals(cut.outgoing()), Json.write(cut.outgoing()));
    cut.lookedUp("poi");
    byte[] old = java.nio.file.Files.readAllBytes(log.toPath());
    cut.settle();
    check("word log: into the file for a backup", !log.exists() && new WordStore(dir, "it").outgoing().equals(cut.outgoing()), "");
    java.nio.file.Files.write(log.toPath(), old);                                                    // closed between the file and the end of its log
    check("word log: never counted twice", new WordStore(dir, "it").outgoing().equals(cut.outgoing()), "");
    // a backup holds the words without a log, and what was done after it does not come back with it
    Map<String,File> folders = Collections.singletonMap("words", dir);
    String then = Json.write(cut.outgoing());
    java.io.ByteArrayOutputStream zip = new java.io.ByteArrayOutputStream();
    Backup.write(zip, new LinkedHashMap<String,Object>(), folders);
    WordStore after = new WordStore(dir, "it"); after.lookedUp("dopobackup");
    Backup.read(new java.io.ByteArrayInputStream(zip.toByteArray()), folders, null);
    check("word log: a restore is the backup alone", Json.write(new WordStore(dir, "it").outgoing()).equals(then), "");
    after.lookedUp("vecchio");                                                                       // a screen still holding the words of before the restore
    check("word log: an old screen does not spoil it", Json.write(new WordStore(dir, "it").outgoing()).equals(then), "");
    // a damaged file: what was done since is still there
    WordStore d = new WordStore(dir, "it"); d.lookedUp("salvo");
    java.nio.file.Files.write(json.toPath(), "{\"lang\": \"it\", \"kno".getBytes());
    new File(json.getPath() + ".tmp").delete();
    check("word log: outlives a damaged file", Json.write(new WordStore(dir, "it").outgoing()).contains("salvo"), "");
    // the phone is full for a while: half a line gets into the log, nothing else can be written; what is done once there is room again stays
    WordStore full = new WordStore(dir, "it"); full.lookedUp("vorher");
    byte[] half = java.nio.file.Files.readAllBytes(log.toPath());
    log.delete(); log.mkdir();
    File tmp = new File(json.getPath() + ".tmp"); tmp.mkdir();
    full.lookedUp("voll");
    log.delete(); tmp.delete();
    java.io.ByteArrayOutputStream torn = new java.io.ByteArrayOutputStream(); torn.write(half); torn.write("{\"do\":\"se".getBytes());
    java.nio.file.Files.write(log.toPath(), torn.toByteArray());
    full.lookedUp("nachher1"); full.lookedUp("nachher2");
    check("word log: nothing is lost after the phone was full", new WordStore(dir, "it").outgoing().equals(full.outgoing()) && Json.write(full.outgoing()).contains("voll"), Json.write(new WordStore(dir, "it").outgoing()));
    WordStore many = new WordStore(dir, "it");
    for (int i = 0; i < 1000; i++) many.lookedUp("w" + i);
    check("word log: never grows long", java.nio.file.Files.readAllLines(log.toPath()).size() <= 401 && new WordStore(dir, "it").outgoing().equals(many.outgoing()), "");
  }

  public static void main(String[] a) throws Exception {
    String d = "coretest/";
    List<Subs.Cue> c = Subs.parse(new String(Files.readAllBytes(Paths.get(d+"s.srt")), "UTF-8"));
    check("srt: two lines, tags gone", c.size()==2 && c.get(0).text.equals("Attento, Natsu!") && c.get(1).text.equals("-Sbrighiamoci!\n-Sì."), c.size()>0?c.get(0).text:c);
    check("srt: times", Math.abs(c.get(0).start-1)<1e-9 && Math.abs(c.get(0).end-2.5)<1e-9, c.get(0).end);
    check("srt: line at time", Subs.at(c,1.2)==0 && Subs.at(c,2.7)==-1 && Subs.around(c,2.7)==0 && Subs.at(c,3.5)==1, "");
    List<Subs.Cue> v = Subs.parse(new String(Files.readAllBytes(Paths.get(d+"s.vtt")), "UTF-8"));
    check("vtt: short and hour times", v.size()==2 && Math.abs(v.get(1).start-3602.5)<1e-9 && Math.abs(v.get(1).end-3603.25)<1e-9, v.size()==2?v.get(1).start:v.size());
    List<int[]> w = Subs.words("L'acqua, c’è dell'anno—sì 3 volte.");
    StringBuilder ws = new StringBuilder(); for (int[] x : w) ws.append("L'acqua, c’è dell'anno—sì 3 volte.", x[0], x[1]).append('|');
    check("words: elisions kept with the word", ws.toString().equals("L'acqua|c’è|dell'anno|sì|volte|"), ws);
    Book b = Book.fromEpub(new FileInputStream(d+"t.epub"), "x");
    check("epub: title and language", b.title.equals("Il Libro") && b.lang.equals("it"), b.title+"/"+b.lang);
    check("epub: chapters from the nav, in spine order", b.chapters.size()==2 && b.chapters.get(0).title.equals("Capitolo primo") && b.chapters.get(1).title.equals("Secondo"), b.chapters.size());
    check("epub: paragraphs and entities", b.chapters.get(0).paras.equals(Arrays.asList("Uno","C’era una volta un re.","Dell'acqua fresca.")), b.chapters.get(0).paras);
    check("epub: br splits", b.chapters.get(1).paras.equals(Arrays.asList("Fine","della storia.")) || b.chapters.get(1).paras.equals(Arrays.asList("Fine della storia.")), b.chapters.get(1).paras);
    Book t = Book.fromText("Capitolo 1\n\nPrimo paragrafo\nsu due righe.\n\nSecondo.\n\nCapitolo 2\n\nAltro.", "T");
    check("txt: headings become chapters", t.chapters.size()==2 && t.chapters.get(0).paras.get(0).equals("Primo paragrafo su due righe.") && t.chapters.get(1).title.equals("Capitolo 2"), t.chapters.size());
    File bf = new File(d+"b.json"); b.write(bf); Book b2 = Book.read(bf);
    check("book: saved and read back", b2.title.equals(b.title) && b2.paraCount()==b.paraCount(), b2.paraCount());
    // word store
    File sd = new File(d+"store"); Dict.deleteTree(sd); sd.mkdirs();
    WordStore s = new WordStore(sd, "it");
    Map<String,Object> pc = new LinkedHashMap<>(); pc.put("known", Arrays.asList("casa","andare")); Map<String,Object> cards = new LinkedHashMap<>(); cards.put("tornare","young"); cards.put("re","mature"); pc.put("cards", cards); pc.put("seen", Collections.singletonMap("volta", 2));
    s.pulled(pc);
    Set<String> cs = new LinkedHashSet<>(Arrays.asList("tornato","tornare"));
    check("state: learning card", s.state(cs,"tornato",true).equals("y"), s.state(cs,"tornato",true));
    check("state: mature card = known", s.state(Collections.singleton("re"),"re",true).equals("k"), "");
    check("state: known", s.state(Collections.singleton("casa"),"casa",true).equals("k"), "");
    check("state: looked up before", s.state(Collections.singleton("volta"),"volta",true).equals("e"), "");
    check("state: unknown", s.state(Collections.singleton("fresca"),"fresca",true).equals("u"), "");
    check("state: name not in a dictionary = no colour", s.state(Collections.singleton("natsu"),"Natsu",false).equals(""), s.state(Collections.singleton("natsu"),"Natsu",false));
    check("state: lowercase word not listed = unknown", s.state(Collections.singleton("sbrigiamoci"),"sbrigiamoci",false).equals("u"), "");
    s.markKnown(new HashSet<>(Arrays.asList("Fresca"))); s.lookedUp("acqua"); s.lookedUp("acqua");
    Map<String,Object> card = new LinkedHashMap<>(); card.put("kind","video"); card.put("word","fresca"); card.put("sentence","Dell'acqua fresca."); String id = s.addPending(card);
    check("marked known here", s.isKnown("fresca") && s.unsentCount()==3, s.unsentCount());
    Map<String,Object> out = s.outgoing();
    s.markKnown(new HashSet<>(Arrays.asList("dopo")));          // while the sync runs
    Map<String,Object> res = new LinkedHashMap<>(); res.put("cards", Arrays.asList(Collections.singletonMap("id", id)));
    s.sent(out, res);
    check("sent: only what went out is cleared", s.unsentCount()==1 && s.isKnown("dopo") && s.isKnown("fresca") && s.pending().isEmpty(), s.outgoing());
    pc.put("known", Arrays.asList("casa","andare","fresca")); Map<String,Object> sn = new LinkedHashMap<>(); sn.put("volta",2); sn.put("acqua",2); pc.put("seen", sn);
    s.pulled(pc);
    check("pull keeps unsent phone changes", s.isKnown("dopo") && s.isKnown("fresca") && s.state(Collections.singleton("acqua"),"acqua",true).equals("e"), s.outgoing());
    WordStore s2 = new WordStore(sd, "it");
    check("store: saved to disk", s2.isKnown("dopo") && s2.knownCount()==s.knownCount(), s2.knownCount());
    wordLog(new File(d+"wordlog"));
    check("pc link parsed", PcLink.parse("http://192.168.1.5:8780/?t=abc_DEF-1").base.equals("http://192.168.1.5:8780") && PcLink.parse("http://x:1/?t=abc").token.equals("abc") && PcLink.parse("nope")==null, "");
    // series from file names
    String[][] eps = {
      {"Il commissario Montalbano S02E03.mkv", "Il commissario Montalbano", "2", "3"},
      {"Don.Matteo.s1e12.720p.mp4", "Don Matteo", "1", "12"},
      {"Gomorra 3x07 - La faida.mkv", "Gomorra", "3", "7"},
      {"Dark - Folge 4.mp4", "Dark", "0", "4"},
      {"[Subs] Kaguya-sama - 05 [1080p].mkv", "Kaguya-sama", "0", "5"},
      {"Novine_08.mp4", "Novine", "0", "8"},
      {"La vita è bella (1997).mp4", "", "0", "-1"},
      {"Blade Runner 2049.mkv", "", "0", "-1"},
      {"Suburra Episodio 2.vlink", "Suburra", "0", "2"},
      {"Mushi-Shi__S1_01.mkv", "Mushi-Shi", "1", "1"},
      {"Dark_Staffel_1_Folge_01.mp4", "Dark", "1", "1"},
      {"Fairy_Tail__S1__01.mkv", "Fairy Tail", "1", "1"},
      {"Gomorra Stagione 2 Episodio 10.mkv", "Gomorra", "2", "10"}};
    for (String[] e : eps) {
      Shows.Ep x = Shows.of(e[0]);
      check("show: " + e[0], x.show.equals(e[1]) && x.season == Integer.parseInt(e[2]) && x.episode == Integer.parseInt(e[3]), x.show + "|" + x.season + "|" + x.episode);
    }
    try {
      java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
      try (java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(bo)) {
        String[][] ents = {{"META-INF/container.xml", "<container><rootfiles><rootfile full-path=\"OEBPS/content.opf\"/></rootfiles></container>"},
          {"OEBPS/content.opf", "<package><metadata><meta name=\"cover\" content=\"cv\"/></metadata><manifest><item id=\"cv\" href=\"img/front%20.jpg\" media-type=\"image/jpeg\"/></manifest></package>"}};
        for (String[] en : ents) { zo.putNextEntry(new java.util.zip.ZipEntry(en[0])); zo.write(en[1].getBytes("UTF-8")); zo.closeEntry(); }
        zo.putNextEntry(new java.util.zip.ZipEntry("OEBPS/img/front .jpg")); zo.write(new byte[400]); zo.closeEntry();
      }
      byte[] pic = EpubCover.extract(new java.io.ByteArrayInputStream(bo.toByteArray()));
      check("epub cover", pic != null && pic.length == 400, pic == null ? "null" : pic.length);
    } catch (Exception ex) { check("epub cover", false, ex); }
    check("pretty name", Shows.pretty("Some_Film.2019.1080p.x264.mkv").equals("Some Film 2019"), Shows.pretty("Some_Film.2019.1080p.x264.mkv"));
    check("show key ignores case and dots", Shows.key("Don Matteo").equals(Shows.key("don.matteo")), "");

    // ---- details: tags, EPUB author with special characters, folder rules
    {
      Map<String, Object> e = new java.util.LinkedHashMap<>();
      Map<String, Object> f = new java.util.LinkedHashMap<>();
      f.put("tags", " Sci-Fi, #Mystery;  sci-fi"); f.put("rating", "4"); f.put("creator", "Baran bo Odar"); f.put("level", "b2");
      Meta.update(e, f, 5);
      check("meta: tags tidied, stars, level upper case", Meta.list(e, "tags").equals(java.util.Arrays.asList("sci-fi", "mystery")) && ((Number) e.get("rating")).intValue() == 4 && "B2".equals(e.get("level")), e.toString());
      e.put("suggest", new java.util.ArrayList<Object>(java.util.Arrays.asList("time travel", "german")));
      Meta.decide(e, java.util.Arrays.asList("german"), java.util.Arrays.asList("time travel"), 6);
      check("meta: an accepted tag joins, a turned-down one is remembered", Meta.list(e, "tags").contains("german") && !e.containsKey("suggest") && Meta.list(e, "rejected").contains("time travel"), e.toString());
      Map<String, Object> mine = new java.util.LinkedHashMap<>(); mine.put("t", 10L); mine.put("pckey", "series:/x");
      Map<String, Object> theirs = new java.util.LinkedHashMap<>(); theirs.put("t", 20L); theirs.put("desc", "PC");
      check("meta: a newer PC entry replaces, the link stays", Meta.takeNewer(mine, theirs) && "PC".equals(mine.get("desc")) && "series:/x".equals(mine.get("pckey")) && !Meta.takeNewer(mine, theirs), mine.toString());
      check("meta: folder rules", Meta.folderShow("Mushi-Shi", new String[]{}) [0].equals("Mushi-Shi") && Meta.folderShow("Shows", new String[]{"Dark", "Season 2"})[0].equals("Dark")
          && Meta.folderShow("Shows", new String[]{"Dark", "Season 2"})[1].equals("2") && Meta.folderShow("Dark", new String[]{"Staffel 1"})[0].equals("Dark"), "");
      String opf = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><package><metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>Povratak</dc:title>"
          + "<dc:creator opf:role=\"aut\">Krle\u017ea, Miroslav</dc:creator><dc:creator>Ivan Gor&#269;i&#x107; &amp; \u0160enoa</dc:creator><dc:date>1932-01-01T00:00:00</dc:date>"
          + "<dc:description>&lt;p&gt;Ein Maler kehrt zur&#252;ck.&lt;/p&gt;</dc:description><dc:language>hr</dc:language></metadata></package>";
      Map<String, String> m = EpubMeta.parse(opf.getBytes(java.nio.charset.StandardCharsets.UTF_8));
      check("epub meta: authors keep their letters, year, description", "Miroslav Krle\u017ea, Ivan Gor\u010di\u0107 & \u0160enoa".equals(m.get("creator")) && "1932".equals(m.get("aired")) && "Ein Maler kehrt zur\u00fcck.".equals(m.get("desc")), m.toString());
      byte[] latin = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><metadata><dc:creator>D\u00fcrrenmatt, Friedrich</dc:creator></metadata>".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
      check("epub meta: a file in another encoding is read in that encoding", "Friedrich D\u00fcrrenmatt".equals(EpubMeta.parse(latin).get("creator")), EpubMeta.parse(latin).toString());
      {
        List<Subs.Cue> ecs = new ArrayList<>(Arrays.asList(new Subs.Cue(1, 3, "Ciao amico mio"), new Subs.Cue(4, 5, "Come stai?")));
        List<Subs.Cue> sp = Subs.split(ecs, 0, 5);
        check("split a line: two lines, time shared by length", sp.size() == 3 && sp.get(0).text.equals("Ciao") && sp.get(1).text.equals("amico mio") && Math.abs(sp.get(0).end - (1 + 2 * 4.0 / 13)) < 1e-9, "");
        List<Subs.Cue> mg = Subs.mergeNext(ecs, 0);
        check("merge with the next line", mg.size() == 1 && mg.get(0).end == 5 && mg.get(0).text.equals("Ciao amico mio\nCome stai?"), "");
        String srt = Subs.toSrt(Subs.shift(ecs, 0.5));
        check("shift and write .srt", srt.startsWith("1\n00:00:01,500 --> 00:00:03,500\nCiao amico mio\n\n2\n") && Subs.parse(srt).size() == 2, srt);
      }
      check("dictionary language from its title", "it".equals(Dict.langOfTitle("Leipzig Italian Mixed-Typical")) && "de".equals(Dict.langOfTitle("Leipzig German Mixed-Typical"))
          && "it".equals(Dict.langOfTitle("wty-it-de")) && "ja".equals(Dict.langOfTitle("JMdict")) && "hr".equals(Dict.langOfTitle("Hrvatski rječnik")), "");
      Map<String, Object> bk = new java.util.LinkedHashMap<>();
      check("meta: the book's own details fill empty fields only", Meta.fromEpub(bk, m, 1) && !Meta.fromEpub(bk, m, 2) && bk.get("creator") != null, bk.toString());
    }
    {
      int ssr = 8000; short[] sa = new short[ssr * 2];
      for (int i = ssr / 2; i < ssr + ssr / 2; i++) sa[i] = (short) (Math.sin(i * 0.2) * 9000);
      SoundTools.Opts o = new SoundTools.Opts(); o.trim = true; o.normalise = true; o.fadeMs = 20;
      short[] r = SoundTools.process(sa, ssr, o);
      int pk = 0; for (short q : r) pk = Math.max(pk, Math.abs(q));
      check("sound: silence at both ends trimmed (about 1 s + 2 x 80 ms)", r.length > ssr + ssr / 10 && r.length < ssr + ssr / 4, "" + r.length);
      check("sound: normalised to ~90 %", pk > 28000 && pk <= 29500, "" + pk);
      check("sound: fades start and end at zero", r[0] == 0 && Math.abs(r[r.length - 1]) <= 1, "" + r[0]);
      int[] rt = new int[1]; short[] back = SoundTools.readWav(SoundTools.wav(r, ssr), rt);
      check("sound: wav round trip", back != null && back.length == r.length && rt[0] == ssr && back[100] == r[100], "");
      check("sound: all-quiet sound is left alone", SoundTools.trim(new short[ssr], ssr, 80).length == ssr, "");
    }
    {
      check("subsearch: episode name in a zip", SubSearch.matchesEpisode("show.s02e05.720p.srt", 2, 5) && !SubSearch.matchesEpisode("show.s02e06.srt", 2, 5) && SubSearch.matchesEpisode("show 2x05.srt", 2, 5), "");
      check("subsearch: another number in the name does not count", !SubSearch.matchesEpisode("2.broke.girls.s01e05.srt", 1, 2) && SubSearch.matchesEpisode("05 - la fuga.srt", 1, 5), "");
      subPick();
      leveler();
      oneNew();
      cousins();
      oldSpellings();
      shaking();
    found();
    whichLang();
    lineTape();
    latinForms();
    pickedWords();
    check("word by word: what was corrected", com.batchmine.pocket.core.WordDiff.of("Ich habe gestern nach Hause gegangen.", "Ich bin gestern nach Hause gegangen.", true).toString().equals("[Ich, -habe, +bin, gestern nach Hause gegangen.]"),
        com.batchmine.pocket.core.WordDiff.of("Ich habe gestern nach Hause gegangen.", "Ich bin gestern nach Hause gegangen.", true));
    check("letter by letter without spaces", com.batchmine.pocket.core.WordDiff.of("私が学生です", "私は学生です", false).toString().equals("[私, -が, +は, 学生です]"), "");
      youtube();
      dictation();
    }
    {
      java.io.File bka = java.nio.file.Files.createTempDirectory("bk_a").toFile(), bkb = java.nio.file.Files.createTempDirectory("bk_b").toFile();
      java.nio.file.Files.write(new java.io.File(bka, "it.json").toPath(), "{\"known\":[\"ciao\"]}".getBytes());
      Map<String, Object> pr = new java.util.LinkedHashMap<>();
      pr.put("lang", "it"); pr.put("n", 5); pr.put("on", true); pr.put("sp", 1.25f); pr.put("big", 12345678901L);
      pr.put("set", new java.util.TreeSet<>(java.util.Arrays.asList("x", "y")));
      java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
      Map<String, java.io.File> fa = new java.util.LinkedHashMap<>(); fa.put("words", bka);
      int nf = Backup.write(bo, pr, fa);
      Map<String, java.io.File> fb = new java.util.LinkedHashMap<>(); fb.put("words", bkb);
      Backup.Result bres = Backup.read(new java.io.ByteArrayInputStream(bo.toByteArray()), fb, null);
      check("backup: files and settings come back", nf == 1 && bres.files == 1 && new String(java.nio.file.Files.readAllBytes(new java.io.File(bkb, "it.json").toPath())).contains("ciao")
          && bres.prefs.size() == 6 && bres.prefs.get("sp").type.equals("f") && bres.prefs.get("on").value.equals(Boolean.TRUE), bres.prefs.toString());
      boolean bad = false;
      try { Backup.read(new java.io.ByteArrayInputStream(new byte[]{1, 2, 3}), fb, null); } catch (java.io.IOException e) { bad = true; }
      check("backup: something else than a backup is refused", bad, "");
    }
    {
      Book rb = Book.fromText("Ciao amico mio. Il gatto dorme qui sempre. Si!\n\nOggi mangio la pizza xyzzy.", "T");
      java.util.Set<String> unk = new java.util.HashSet<>(java.util.Arrays.asList("gatto", "xyzzy"));
      java.util.List<Rating.Row> rr = Rating.rate(rb, xw -> xw.equals("si") ? 0 : unk.contains(xw) ? 2 : 1);
      Rating.Row tot = rr.get(0);
      check("rating: words known % and whole sentences known", tot.words == 13 && tot.unknownWords == 2 && tot.wordsPct() == 85 && tot.sentences == 3 && tot.knownSentences == 1 && tot.sentencesPct() == 33,
          tot.words + " " + tot.unknownWords + " " + tot.sentences + " " + tot.knownSentences);
    }
    {
      java.util.List<Subs.Cue> ea = new java.util.ArrayList<>(), eb = new java.util.ArrayList<>();
      String[] song = {"Wir fahren durch die Nacht", "Und nichts hält uns zurück", "Die Sterne sind so nah", "Wir sind die Besten hier"};
      for (int i = 0; i < 4; i++) { ea.add(new Subs.Cue(10 + i * 8, 15 + i * 8, song[i])); eb.add(new Subs.Cue(22 + i * 8, 27 + i * 8, song[i])); }
      ea.add(new Subs.Cue(60, 63, "Guten Morgen, wie geht es dir")); eb.add(new Subs.Cue(70, 73, "Ganz etwas anderes heute Abend"));
      double[] in = IntroFinder.intro(ea, eb);
      check("intro: the shared song found in the other episode (22 s to 51 s)", in != null && Math.abs(in[0] - 22) < 0.01 && Math.abs(in[1] - 51) < 0.01, in == null ? "null" : in[0] + " " + in[1]);
      check("intro: none when nothing is shared", IntroFinder.intro(ea.subList(4, 5), eb.subList(4, 5)) == null, "");
    }
    {
      String dcc = "zugehen\tto approach\tverb\nzugehen\tto walk up to\tverb\nauf jdn. zugehen\tto approach sb.\tverb\nDer Hund {m}\tthe dog\tnoun\nSchön {f}\tbeauty\tn\n";
      java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
      int n = DictCc.convert(new java.io.ByteArrayInputStream(dcc.getBytes("UTF-8")), "dict.cc de en vocab.txt", "de", bo);
      java.io.File tf = java.io.File.createTempFile("dcc", ".dcc"); java.nio.file.Files.write(tf.toPath(), bo.toByteArray());
      DictCc.Table dt = DictCc.read(tf);
      java.util.List<DictCc.Found> f = DictCc.lookup(java.util.Arrays.asList(dt), java.util.Arrays.asList("Zugehen"));
      check("dict.cc: label from the file name, translations and phrases found", dt.label.equals("EN") && f.size() == 1 && f.get(0).words.size() == 2 && f.get(0).phrases.size() == 1 && f.get(0).phrases.get(0)[0].equals("auf jdn. zugehen"), String.valueOf(f.size()));
      String h = DictCc.html(f, false, "");
      check("dict.cc: folded block with tick boxes", h.contains("<details class=dcc>") && h.contains("data-t='to approach'") && !h.contains("<details class=dcc open"), h);
      check("dict.cc: a word that is not there gives nothing", DictCc.lookup(java.util.Arrays.asList(dt), java.util.Arrays.asList("nichtda")).isEmpty() && DictCc.html(new java.util.ArrayList<DictCc.Found>(), false, "").isEmpty(), "");
      tf.delete();
    }
    {
      java.util.function.Function<List<String[]>, String> fmt = l -> { StringBuilder q = new StringBuilder(); for (String[] x : l) q.append(x[0]).append(x[1].isEmpty() ? "" : "[" + x[1] + "]").append(" "); return q.toString().trim(); };
      check("ja furigana: okurigana", fmt.apply(Ja.furiganaPairs("食べる", "たべる")).equals("食[た] べる") && fmt.apply(Ja.furiganaPairs("引き出す", "ひきだす")).equals("引[ひ] き 出[だ] す")
          && fmt.apply(Ja.furiganaPairs("日本語", "にほんご")).equals("日本語[にほんご]") && fmt.apply(Ja.furiganaPairs("お母さん", "おかあさん")).equals("お 母[かあ] さん"), fmt.apply(Ja.furiganaPairs("お母さん", "おかあさん")));
      java.util.function.Function<List<String[]>, String> rf = l -> { StringBuilder q = new StringBuilder(); for (String[] x : l) q.append(x[0]).append("-").append(x[1]).append(":").append(x[2]).append(" "); return q.toString().trim(); };
      check("ja furigana: an inflected form keeps the ruby of the stem only", rf.apply(Ja.rubyFor("食べた", "食べる", "たべる")).equals("0-1:た") && rf.apply(Ja.rubyFor("書かれなかった", "書く", "かく")).equals("0-1:か")
          && rf.apply(Ja.rubyFor("勉強", "勉強", "べんきょう")).equals("0-2:べんきょう") && Ja.rubyFor("きた", "来る", "くる").isEmpty(), rf.apply(Ja.rubyFor("書かれなかった", "書く", "かく")));
    }
    {
      File kr = new File(d + "kroot"); Dict.deleteTree(kr); kr.mkdirs();
      ByteArrayOutputStream kb = new ByteArrayOutputStream();
      try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(kb)) {
        String[][] files = {{"index.json", "{\"title\":\"KANJIDIC (English)\",\"format\":3,\"revision\":\"t\"}"},
          {"kanji_bank_1.json", "[[\"食\",\"ショク\",\"た.べる\",\"\",[\"eat\",\"food\"],{\"grade\":\"2\",\"jlpt\":\"4\",\"freq\":\"328\",\"strokes\":\"9\"}],"
            + "[\"橋\",\"キョウ\",\"はし\",\"\",[\"bridge\"],{\"grade\":\"3\",\"jlpt\":\"3\",\"freq\":\"900\",\"strokes\":\"16\"}],"
            + "[\"校\",\"コウ\",\"\",\"\",[\"school\"],{\"grade\":\"1\",\"jlpt\":\"4\",\"freq\":\"100\",\"strokes\":\"10\"}],"
            + "[\"鬱\",\"ウツ\",\"\",\"\",[\"depression\"],{\"grade\":\"\",\"jlpt\":\"\",\"freq\":\"2900\",\"strokes\":\"29\"}]]"}};
        for (String[] f : files) { z.putNextEntry(new java.util.zip.ZipEntry(f[0])); z.write(f[1].getBytes("UTF-8")); z.closeEntry(); }
      }
      Dict.importZip(new ByteArrayInputStream(kb.toByteArray()), kr, null);
      Dictionaries kd = new Dictionaries(kr);
      Set<String> kn = new HashSet<>(Arrays.asList("食べる【たべる】", "食事", "食堂", "食べ物", "学校", "校長", "校庭", "校門", "校舎"));
      List<Map<String, Object>> wk = kd.weakKanji(kn, 2, 10);
      StringBuilder wks = new StringBuilder(); for (Map<String, Object> m : wk) wks.append(m.get("c")).append(m.get("known")).append(m.get("ex")).append(' ');
      check("ja kanji: KANJIDIC import, weak kanji = common, used by few known words (食 is used by 4, 校 by 5, 鬱 is rare)", wk.size() == 1 && "橋".equals(wk.get(0).get("c")) && "bridge".equals(((List<?>) wk.get(0).get("m")).get(0)), wks);
      List<Map<String, Object>> wk5 = kd.weakKanji(kn, 4, 10);
      check("ja kanji: raising the limit adds 食 (4 known words use it) in frequency order", wk5.size() == 2 && "食".equals(wk5.get(0).get("c")) && ((List<?>) wk5.get(0).get("ex")).contains("食べる"), wk5.size());
    }
    // Japanese: dictionary import (reading, pitch), deinflection, cutting into words, Aozora, Jimaku
    {
      File jr = new File(d + "jaroot"); Dict.deleteTree(jr); jr.mkdirs();
      ByteArrayOutputStream zb = new ByteArrayOutputStream();
      try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(zb)) {
        String[][] files = {
          {"index.json", "{\"title\":\"JMdict (English)\",\"format\":3,\"revision\":\"t\"}"},
          {"term_bank_1.json", "[[\"食べる\",\"たべる\",\"v1\",\"\",0,[\"to eat\"],1,\"\"],[\"私\",\"わたし\",\"pn\",\"\",0,[\"I\"],2,\"\"],[\"は\",\"は\",\"prt\",\"\",0,[\"topic marker\"],3,\"\"],"
            + "[\"学校\",\"がっこう\",\"n\",\"\",0,[\"school\"],4,\"\"],[\"行く\",\"いく\",\"v5k-s\",\"\",0,[\"to go\"],5,\"\"],[\"に\",\"に\",\"prt\",\"\",0,[\"to\"],6,\"\"],[\"橋\",\"はし\",\"n\",\"\",0,[\"bridge\"],7,\"\"]]"},
          {"term_meta_bank_1.json", "[[\"食べる\",\"pitch\",{\"reading\":\"たべる\",\"pitches\":[{\"position\":2}]}],[\"橋\",\"freq\",{\"reading\":\"はし\",\"frequency\":{\"value\":5,\"displayValue\":\"N5\"}}]]"}};
        for (String[] f : files) { z.putNextEntry(new java.util.zip.ZipEntry(f[0])); z.write(f[1].getBytes("UTF-8")); z.closeEntry(); }
      }
      Dict.importZip(new ByteArrayInputStream(zb.toByteArray()), jr, null);
      Dictionaries jd = new Dictionaries(jr);
      Dictionaries.Result jres = jd.lookup("食べた", "ja");
      check("ja: a dictionary titled JMdict is Japanese", jd.hasTerms("ja") && Ja.LISTED != null, "");
      check("ja: 食べた finds 食べる with its reading and pitch", jres.found() && jres.lemma().equals("食べる") && jres.hits.get(0).reading.equals("たべる") && jres.ipa.values().contains("たべる [2]"), jres.hits.size() + " " + jres.ipa);
      check("ja: a JLPT level is not taken for a frequency rank", jd.lookup("橋", "ja").freq < 0, jd.lookup("橋", "ja").freq);
      String jt = "私は学校に行った。";
      StringBuilder js = new StringBuilder(); for (int[] x : Subs.words(jt)) js.append(jt, x[0], x[1]).append('|');
      check("ja: text without spaces is cut by the dictionary", js.toString().equals("私|は|学校|に|行った|"), js);
      check("ja: the known-word forms of 食べた include 食べる", jd.candidates("食べた", "ja").contains("食べる"), jd.candidates("食べた", "ja"));
      check("ja: deinflection table", Ja.deinflect("書かれなかった").contains("書く") && Ja.deinflect("美味しくない").contains("美味しい") && Ja.deinflect("勉強します").contains("勉強する")
          && Ja.deinflect("行って").contains("行く") && Ja.deinflect("きた").contains("くる"), Ja.deinflect("書かれなかった"));
      String az = "羅生門\r\n芥川\r\n\r\n" + "-".repeat(55) + "\r\n【記号】\r\n" + "-".repeat(55) + "\r\n\r\n　ある日、下人《げにん》が［＃傍点］待っていた。\r\n\r\n底本：全集\r\n";
      Book ab = Book.fromText(Book.decode(az.getBytes("windows-31j")), "x");
      check("ja: an Aozora Bunko .txt (Shift-JIS) loses ruby, notes and colophon", ab.paraCount() >= 2 && ab.chapters.get(0).paras.contains("ある日、下人が待っていた。") && !ab.chapters.get(0).paras.toString().contains("底本"), ab.chapters.get(0).paras);
      com.sun.net.httpserver.HttpServer hs = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
      final String[] auth = {null};
      hs.createContext("/", ex -> {
        String p = ex.getRequestURI().toString(); auth[0] = ex.getRequestHeaders().getFirst("Authorization");
        String body = p.startsWith("/api/entries/search") ? "[{\"id\":7,\"name\":\"Shingeki no Kyojin\"}]"
            : p.startsWith("/api/entries/7/files") ? "[{\"name\":\"SNK - 05.srt\",\"url\":\"https://x/y\"},{\"name\":\"a.txt\",\"url\":\"https://x/z\"}]" : "{}";
        byte[] bb = body.getBytes("UTF-8"); ex.sendResponseHeaders(200, bb.length); ex.getResponseBody().write(bb); ex.close(); });
      hs.start();
      SubSearch.jimaku = "http://127.0.0.1:" + hs.getAddress().getPort() + "/api";
      SubSearch.podnapisi = "http://127.0.0.1:1";        // (no test asks a real website)
      SubSearch.Query jq = new SubSearch.Query(); jq.name = "Shingeki no Kyojin"; jq.season = 1; jq.episode = 5;
      List<String> jn = new ArrayList<>();
      List<Map<String, Object>> jf = SubSearch.search(jq, "ja", "", "KEY123", jn);
      hs.stop(0);
      boolean jim = false; for (Map<String, Object> m : jf) if ("Jimaku".equals(m.get("source")) && String.valueOf(m.get("name")).endsWith("SNK - 05.srt") && Integer.valueOf(5).equals(m.get("episode"))) jim = true;
      check("ja: Jimaku search sends the key and lists the episode's files", jim && "KEY123".equals(auth[0]), jf + " " + auth[0] + " " + jn);
    }
    {
      File sd3 = java.nio.file.Files.createTempDirectory("sv").toFile();
      WordStore sv = new WordStore(sd3, "it");
      Map<String, Object> w1 = new LinkedHashMap<>(); w1.put("word", "Casa"); w1.put("sentence", "La casa e grande."); w1.put("source", "Libro"); w1.put("t", 1790000000123L);
      Map<String, Object> w2 = new LinkedHashMap<>(); w2.put("word", "gatto"); w2.put("sentence", ""); w2.put("source", "Libro"); w2.put("t", 1790000000456L);
      sv.saveWord(w1); sv.saveWord(w2);
      List<Object> out1 = Json.arr(sv.outgoing().get("saved"));
      check("saved words: only those with a sentence go to the PC", out1.size() == 1 && "saved:1790000000123:casa".equals(Json.str(Json.obj(out1.get(0)).get("key"), "")) && "1790000000123".equals(Json.str(Json.obj(out1.get(0)).get("t"), "")), out1);
      Map<String, Object> svres = new LinkedHashMap<>();
      Map<String, Object> st = new LinkedHashMap<>(); st.put("key", "saved:1790000000123:casa"); st.put("status", "in the tray");
      svres.put("saved", new ArrayList<>(java.util.Arrays.asList(st)));
      sv.sent(sv.outgoing(), svres);
      check("saved words: held on the PC -> not sent again", Json.arr(sv.outgoing().get("saved")).isEmpty(), sv.outgoing());
      WordStore sv2 = new WordStore(sd3, "it");
      check("saved words: the sent mark survives a restart, the list stays", Json.arr(sv2.outgoing().get("saved")).isEmpty() && sv2.saved().size() == 2, sv2.outgoing());
    }
    {   // 8 Dec 2026: word states (the PC's My colours keys 1-4 / x) on the phone
      java.io.File ld = java.nio.file.Files.createTempDirectory("lv").toFile();
      WordStore lw = new WordStore(ld, "it");
      java.util.Map<String, Object> lpc = new java.util.LinkedHashMap<>();
      lpc.put("known", new java.util.ArrayList<Object>(java.util.Arrays.asList("casa")));
      java.util.Map<String, Object> lvl = new java.util.LinkedHashMap<>(); lvl.put("gatto", "3"); lvl.put("cane", "x"); lvl.put("topo", "1");
      lpc.put("levels", lvl);
      lw.pulled(lpc);
      java.util.Set<String> g = new java.util.HashSet<>(java.util.Arrays.asList("gatto"));
      check("levels: 3 Learning colours as learning (y), x has no colour, 1 Seen as looked-up (e)",
            lw.state(g, "gatto", true).equals("y") && lw.state(new java.util.HashSet<>(java.util.Arrays.asList("cane")), "cane", true).equals("")
            && lw.state(new java.util.HashSet<>(java.util.Arrays.asList("topo")), "topo", true).equals("e"), lw.level("gatto"));
      lw.setLevel(new java.util.HashSet<>(java.util.Arrays.asList("casa")), "2");
      lw.setLevel(new java.util.HashSet<>(java.util.Arrays.asList("lupo")), "4");
      java.util.Map<String, Object> lout = lw.outgoing();
      check("levels: set here go out; 2 on a known word un-knows it, 4 makes it known",
            "2".equals(Json.obj(lout.get("levels")).get("casa")) && Json.arr(lout.get("known_remove")).contains("casa") && Json.arr(lout.get("known_add")).contains("lupo")
            && lw.state(new java.util.HashSet<>(java.util.Arrays.asList("casa")), "casa", true).equals("s"), lout);
      java.util.Map<String, Object> lres = new java.util.LinkedHashMap<>(); lres.put("levels", 2.0);
      lw.sent(lout, lres);
      check("levels: taken by the PC -> nothing left to send, the state stays", Json.obj(lw.outgoing().get("levels")).isEmpty() && lw.level("casa").equals("2"), lw.outgoing());
      WordStore lw2 = new WordStore(ld, "it");
      check("levels: kept over a restart", lw2.level("gatto").equals("3") && lw2.level("casa").equals("2"), lw2.level("gatto"));
    }
    {   // 23 Dec 2026: the language of a subtitle file, and old files that are not Unicode
      String[][] names = {{"La casa de papel S01E01.es.srt", "es"}, {"La casa de papel S01E01.srt", "sub"}, {"L'heure de la verite.fr.srt", "fr"}, {"Let it go.fr.srt", "fr"}, {"Let it go.srt", "sub"},
          {"x.de.srt", "de"}, {"x.German.ass", "de"}, {"x_eng.srt", "en"}, {"x.it.forced.srt", "it"}, {"x.en.sdh.srt", "en"}, {"x.it2.srt", "it"}, {"x.pt-BR.srt", "pt"}, {"x.en-US.srt", "en"}, {"x.es-419.srt", "es"},
          {"Show.S01E02.German.DL.1080p.WEB.srt", "de"}, {"The English Patient.it.srt", "it"}, {"x.ru.srt", "ru"}, {"x.hu.srt", "hu"}, {"x.bg.srt", "bg"}, {"x.slo.srt", "sk"}, {"x.sl.srt", "sl"}, {"x.grc.srt", "grc"},
          {"x.ja.srt", "ja"}, {"De.srt", "sub"}, {"x.de.whisper.srt", "de"}, {"x [ita].srt", "it"}};
      for (String[] n : names) check("subtitle language: " + n[0], SubLang.guess(n[0]).equals(n[1]), SubLang.guess(n[0]));
      check("language of a video: the one you learn before others, English last", SubLang.ofVideo(Arrays.asList("ar", "en", "it")).equals("it") && SubLang.ofVideo(Arrays.asList("en", "hu")).equals("hu")
            && SubLang.ofVideo(Arrays.asList("sub", "en")).equals("en") && SubLang.ofVideo(Arrays.asList("sub")).isEmpty(), "");
      String[][] old = {{"hr", "windows-1250", "Želim ići kući"}, {"hu", "windows-1250", "őrült űr"}, {"ru", "windows-1251", "Привет, как дела"}, {"el", "windows-1253", "Καλημέρα"},
          {"ja", "Shift_JIS", "こんにちは世界"}, {"it", "windows-1252", "può così"}, {"", "windows-1252", "può così"}};
      for (String[] o : old) check("old subtitle file: " + o[1], Subs.decode(o[2].getBytes(o[1]), o[0]).equals(o[2]) && Subs.decode(o[2].getBytes("UTF-8"), o[0]).equals(o[2]), Subs.decode(o[2].getBytes(o[1]), o[0]));
    }
    {   // 24 Dec 2026: the lines of a photo as text
      String pt = PageText.join(Arrays.asList(Arrays.asList("Der Mann ging nach", "Hau-", "se und schlief"), Arrays.asList("bis zum Morgen."), Arrays.asList("Süd-", "Tirol ist schön."), Arrays.asList(" ")), false);
      check("photo: lines, cut words, a paragraph that goes on", pt.equals("Der Mann ging nach Hause und schlief bis zum Morgen.\n\nSüd-Tirol ist schön.") && PageText.join(Arrays.asList(Arrays.asList("今日は", "寒い")), true).equals("今日は寒い"), pt);
    }
    {   // 24 Dec 2026: feeds read by the phone
      Feed pf = Feed.parse(("<?xml version=\"1.0\" encoding=\"UTF-8\"?><!-- a > b --><rss xmlns:itunes='x'><channel><title><![CDATA[Slow & easy]]></title><itunes:author>Anna</itunes:author><language>de-DE</language>"
          + "<itunes:image href=\"https://a.b/i.jpg?x=1&amp;y=2\"/><item><title>Folge 2 &amp;amp; mehr</title><guid isPermaLink=\"false\"> g-2 </guid><pubDate>Tue, 22 Dec 2026 08:30:00 +0100</pubDate>"
          + "<itunes:duration>1:02:03</itunes:duration><enclosure url=\"https://a.b/2.mp3?a=1&amp;b=2\" length=\"1234\" type=\"audio/mpeg\"/></item>"
          + "<item><title>Folge 1</title><pubDate>15 Dec 2026 08:30 EST</pubDate><itunes:duration>95</itunes:duration><enclosure url='https://a.b/1.mp3'/></item></channel></rss>").getBytes("UTF-8"), "text/xml");
      Feed.Item f2 = pf.items.get(0), f1 = pf.items.get(1);
      check("feed: a podcast", pf.title.equals("Slow & easy") && pf.author.equals("Anna") && pf.lang.equals("de") && pf.image.equals("https://a.b/i.jpg?x=1&y=2") && pf.items.size() == 2
          && f2.title.equals("Folge 2 & mehr") && f2.audio.equals("https://a.b/2.mp3?a=1&b=2") && f2.size == 1234 && f2.dur == 3723 && f2.guid.equals("g-2") && f1.guid.equals("https://a.b/1.mp3") && f1.dur == 95, pf.title + " " + f2.title);
      check("feed: dates", f2.date == java.time.Instant.parse("2026-12-22T07:30:00Z").getEpochSecond() && f1.date == java.time.Instant.parse("2026-12-15T13:30:00Z").getEpochSecond(), f2.date + " " + f1.date);
      check("feed: the same names as on the PC", Feed.id("https://feeds.example.com/x").equals("7bd2f27325d4"), Feed.id("https://feeds.example.com/x"));
      Feed at = Feed.parse("<feed xmlns='a' xml:lang='it'><title>Sito</title><entry><title type='html'>Il &lt;b&gt;gatto&lt;/b&gt;</title><id>tag:1</id><link rel='self' href='https://a.b/self'/><link href='https://a.b/gatto'/>"
          + "<updated>2026-12-24T10:00:00Z</updated><content type='xhtml'><div><p>Uno</p><p>Due</p></div></content></entry></feed>");
      check("feed: Atom", at.lang.equals("it") && at.items.get(0).title.equals("Il gatto") && at.items.get(0).link.equals("https://a.b/gatto") && at.items.get(0).html.contains("<p>Due</p>") && at.items.get(0).date == java.time.Instant.parse("2026-12-24T10:00:00Z").getEpochSecond(), at.items.get(0).html);
      Feed bad = Feed.parse("<rss><channel><title>Rotto</title><item><title>A &nbsp;B</title><link>https://a.b/a</link><description>x <br> y</item><item><title>C</title><link>https://a.b/c</link></item></channel>");
      check("feed: mistakes in it do not matter", bad.items.size() == 2 && bad.items.get(0).title.equals("A B") && bad.items.get(1).link.equals("https://a.b/c"), bad.items.size() + "");
      check("feed: named by a page", "https://a.b/rss.xml".equals(Feed.of("<head><link rel=stylesheet href='/x.css'><link rel='alternate' type='application/rss+xml' title='Commenti' href='/c'><link type=\"application/rss+xml\" href=\"/rss.xml\" /></head>", "https://a.b/x/y")) && Feed.of("<p>no</p>", "https://a.b/") == null, "");
      String no = ""; try { Feed.parse("<html><body>no</body></html>"); } catch (java.io.IOException e) { no = e.getMessage(); }
      check("feed: a page is none", no.contains("not a feed") && Feed.address("feed://a.b/c").equals("https://a.b/c") && Feed.address("a.b") == null, no);
    }
    {   // 24 Dec 2026: web pages as text, finding in a book, bookmarks in step with the PC
      String page = "<!DOCTYPE html><html lang=\"it-IT\"><head><title>Il gatto | Sito</title><meta property=\"og:title\" content=\"Il gatto &amp; il cane\"><style>p{}</style></head><body class=\"has-sidebar\">"
          + "<nav><ul><li><a href=/>Home</a><li><a href=/a>Notizie di oggi e di ieri</a></ul></nav><div class=\"wrap\"><div class=\"content\"><h1>Il gatto &amp; il cane</h1>"
          + "<p>C&#39;era una volta un gatto che viveva in una casa <a href=x>molto grande</a>, vicino al mare.<p>Perch&eacute; il cane non lo sapeva? Nessuno lo disse mai a nessuno, nemmeno al re."
          + "<div class=\"share-buttons\">Condividi questo articolo con tutti i tuoi amici, subito, adesso, qui</div><script>var a = '<p>no</p>';</script>"
          + "<h2>Il ritorno</h2><p>Il giorno dopo il gatto torn&ograve; a casa&nbsp;&mdash; stanco, ma contento della sua lunga passeggiata.</p><p><a href=y>Leggi anche: dieci gatti famosi</a></p></div>"
          + "<div class=\"comments\"><p>Bellissimo articolo, complimenti davvero a chi lo ha scritto, lo leggo sempre con piacere!</p></div></div><footer><p>Copyright del sito, tutti i diritti riservati, partita IVA 1234567890.</p></footer></body></html>";
      Book art = Article.parse(page, "https://www.sito.it/gatto?x=1");
      check("web page: title, language, text without menu, share box, comments and footer", art.title.equals("Il gatto & il cane") && art.lang.equals("it") && art.chapters.size() == 1
          && art.chapters.get(0).paras.equals(Arrays.asList("C'era una volta un gatto che viveva in una casa molto grande, vicino al mare.", "Perché il cane non lo sapeva? Nessuno lo disse mai a nessuno, nemmeno al re.", "Il ritorno",
          "Il giorno dopo il gatto tornò a casa — stanco, ma contento della sua lunga passeggiata.")), art.title + " " + (art.chapters.isEmpty() ? "" : art.chapters.get(0).paras));
      Book side = Article.parse("<html><body><div class='page with sidebar'><p>" + "Una frase abbastanza lunga per essere letta. ".repeat(20) + "</p></div></body></html>", "https://a.b/");
      check("web page: a box called \"with sidebar\" around everything is still read", side.chapters.size() == 1 && side.title.equals("a.b"), side.title);
      check("web page: nothing to read", Article.parse("<html><body><nav><a href=/>Home</a></nav></body></html>", "https://a.b/").chapters.isEmpty(), "");
      check("web page: its encoding", Article.decode("<meta charset=\"iso-8859-2\">Želim".getBytes("iso-8859-2"), "text/html").endsWith("Želim") && Article.decode("Привет".getBytes("windows-1251"), "text/html; charset=windows-1251").equals("Привет"), "");
      check("shared link: alone, after a title, not in a chosen passage", "https://a.b/c".equals(Article.link("https://a.b/c")) && "https://a.b/c".equals(Article.link("Un titolo\nhttps://a.b/c")) && Article.link("“Una frase scelta”\n https://a.b/c") == null && Article.link("solo testo") == null, "");
      check("shared link: a video goes to the PC", Article.video("https://m.youtube.com/watch?v=1") && Article.video("https://youtu.be/1") && Article.video("https://a.b/x.mp4") && !Article.video("https://www.ilpost.it/2026/12/24/x/"), "");
      Book fb = Book.fromText("Capitolo 1\n\nPerché no? E perche’ sì, perché.\n\nSecondo paragrafo.\n\nCapitolo 2\n\nAltro: PERCHÉ?", "T");
      List<BookFind.Hit> hits = BookFind.find(fb, "perche");
      check("find: accents and capitals do not matter, in the book's order", hits.size() == 4 && hits.get(0).from == 0 && hits.get(3).chapter == 1 && BookFind.around(fb, hits.get(3))[1].equals("PERCHÉ") && BookFind.next(hits, 0, 1) == 3 && BookFind.next(hits, 1, 5) == 0, hits.size());
      Plain pl = Plain.map("Die Stra\u00DFe, \u00C6on, e\u0301t");
      check("plain: one letter as two, accents of their own, and the way back", pl.text.equals("die strasse, aeon, et") && "Stra\u00DFe".equals("Die Stra\u00DFe, \u00C6on, e\u0301t".substring(pl.from(4), pl.to(11)))
          && "e\u0301".equals("Die Stra\u00DFe, \u00C6on, e\u0301t".substring(pl.from(19), pl.to(20))) && Plain.of("\u0110ak \u0141\u00F3d\u017A \u00D8l \u304C").equals("dak lodz ol \u304C"), pl.text);
      Book pb = new Book(); Book.Chapter pc1 = new Book.Chapter("x"); pc1.paras.add("Auf der Stra\u00DFe steht ein \u0111ak."); pb.chapters.add(pc1);
      BookFind.Hit ph = BookFind.find(pb, "strasse").get(0);
      check("find: \u00DF is found as ss, \u0111 as d", ph.from == 8 && ph.to == 14 && BookFind.find(pb, "dak").size() == 1, ph.from + " " + ph.to);
      check("find: nothing asked, nothing found", BookFind.find(fb, "  ").isEmpty() && BookFind.find(fb, "zzz").isEmpty(), "");
      Map<String,Object> bm = Bookmarks.make(fb, 1, 0, 1000);
      Map<String,Object> theirs = new LinkedHashMap<>(); theirs.put("id", "b1"); theirs.put("pi", 2.0); theirs.put("label", "2 · Secondo paragrafo."); theirs.put("t", 5.0);
      Bookmarks.Merged mg = Bookmarks.merge(fb, Arrays.asList((Object) bm), Arrays.asList((Object) theirs), new HashSet<>());
      check("bookmarks: both sides get the other's, the place put right by its words", mg.pcChanged && mg.pc.size() == 2 && mg.here.size() == 2 && Json.num(Json.obj(mg.here.get(0)).get("p"), 9) == 1 && Json.num(Json.obj(mg.pc.get(1)).get("pi"), 9) == 2, Json.write(mg.here));
      Bookmarks.Merged m2 = Bookmarks.merge(fb, mg.here, mg.pc, new HashSet<>());
      check("bookmarks: nothing new, nothing sent", !m2.pcChanged && m2.here.size() == 2, "");
      Bookmarks.Merged m3 = Bookmarks.merge(fb, mg.here, Arrays.asList((Object) theirs), new HashSet<>());
      check("bookmarks: taken off on the PC, gone here", !m3.pcChanged && m3.here.size() == 1, Json.write(m3.here));
      Bookmarks.Merged m4 = Bookmarks.merge(fb, Arrays.asList(), mg.pc, new HashSet<>(Arrays.asList("b1", Json.str(bm.get("id"), ""))));
      check("bookmarks: taken off here, gone on the PC", m4.pcChanged && m4.pc.isEmpty() && m4.here.isEmpty(), Json.write(m4.pc));
    }
    // 24 Dec 2026: the languages in one table; an empty answer of the PC; the colour of saved words
    {
      check("every language to learn", Lang.LEARN.containsAll(Arrays.asList("it", "de", "fr", "es", "hr", "pt", "nl", "ja", "ru", "hu", "bg", "sk", "sl", "la", "grc", "en")), Lang.LEARN);
      check("a language is offered once, the used ones first", Arrays.asList(Lang.choice(Arrays.asList("sk", "pl", "sk", ""))).subList(0, 3).equals(Arrays.asList("sk", "pl", "it"))
            && new HashSet<>(Arrays.asList(Lang.choice(Arrays.asList("it")))).size() == Lang.choice(Arrays.asList("it")).length, "");
      check("the language's name and tag", Lang.name("bg").equals("Bulgarian") && Lang.tag("sk").equals("sk-SK") && Lang.name("xx").equals("XX"), "");
      check("dictionary titles", Dict.langOfTitle("Magyar Hungarian-English").equals("hu") && Dict.langOfTitle("Slovak wordlist").equals("sk") && Dict.langOfTitle("Bulgarian").equals("bg")
            && Dict.langOfTitle("Slovene").equals("sl") && Dict.langOfTitle("Ancient Greek LSJ").equals("grc") && Dict.langOfTitle("Greek").equals("el") && Dict.langOfTitle("Spanish-English").equals("es"), Dict.langOfTitle("Magyar Hungarian-English"));
      check("other sites", Sites.urls("hu", "ház").get(0)[1].contains("/hungarian-english/") && Sites.urls("xx", "a").get(0)[1].contains("/english-english/"), Sites.urls("hu", "ház").get(0)[1]);
      File ld = java.nio.file.Files.createTempDirectory("ws").toFile();
      WordStore kw = new WordStore(ld, "hu");
      kw.pulled(Json.obj(Json.parse("{\"has_list\":true,\"known\":[\"ház\",\"kutya\"],\"cards\":{\"alma\":\"mature\"},\"seen\":{\"szó\":2}}")));
      kw.pulled(Json.obj(Json.parse("{\"has_list\":false,\"known\":[],\"cards\":{},\"seen\":{}}")));
      check("an answer without a list keeps the words", kw.knownCount() == 2 && kw.state(set("alma"), "alma", true).equals("k"), kw.knownCount());
      kw.pulled(new java.util.HashMap<>());
      check("an empty answer keeps the words", kw.knownCount() == 2, kw.knownCount());
      kw.pulled(Json.obj(Json.parse("{\"has_list\":true,\"known\":[\"ház\"],\"cards\":{}}")));
      check("a shorter list is taken", kw.knownCount() == 1, kw.knownCount());
      java.util.Map<String, Object> it = new java.util.HashMap<>();
      it.put("word", "Fa"); it.put("sentence", "Egy fa.");
      String before = kw.state(set("fa"), "fa", true);
      kw.saveWord(it);
      String saved = kw.state(set("fa"), "fa", true), again = new WordStore(ld, "hu").state(set("fa"), "fa", true);
      kw.unsave("fa");
      check("a saved word has its colour at once", before.equals("u") && saved.equals("s") && again.equals("s") && kw.state(set("fa"), "fa", true).equals("u"), before + saved + again);
    }
    readHelp();
    library();
    why(); latin();
    practise();
    ankiCard();
        cardSource();
    onTv();
    BooksTest.run();
    ReadEraTest.run();
    TocTest.run();
    System.out.println(fails == 0 ? "all passed" : fails + " FAILED");
    System.exit(fails == 0 ? 0 : 1);
  }
  static Map<String, Object> found(String name, String source, Object season, Object episode, boolean full) {
    Map<String, Object> r = new java.util.LinkedHashMap<>();
    r.put("name", name); r.put("source", source); r.put("season", season); r.put("episode", episode); r.put("full_season", full);
    return r;
  }

  static String pieces(String line, String said) {
    StringBuilder b = new StringBuilder();
    for (com.batchmine.pocket.core.Dictation.Piece p : com.batchmine.pocket.core.Dictation.compare(line, said))
      b.append(p.kind.name().charAt(0)).append(p.from < 0 ? "" : line.substring(p.from, p.to)).append(p.kind == com.batchmine.pocket.core.Dictation.Kind.RIGHT ? "" : "<" + p.said).append(' ');
    return b.toString().trim();
  }

  /** What was written down against the line that was heard. */
  static void dictation() {
    check("dictation: all right", pieces("Il gatto dorme sul divano.", "il gatto dorme sul divano").equals("RIl Rgatto Rdorme Rsul Rdivano"), pieces("Il gatto dorme sul divano.", "il gatto dorme sul divano"));
    String p = pieces("Ho perso perché il gatto dormiva qui.", "Ho perso perche gatti dormiva proprio qui");
    check("dictation: accent, ending, missing, too much", p.equals("RHo Rperso Aperché<perche Mil< Ngatto<gatti Rdormiva E<proprio Rqui"), p);
    p = pieces("Ich komme zurück und rufe an.", "ich komme zu rück und singe an");
    check("dictation: written apart, another word", p.equals("RIch Rkomme Nzurück<zu rück Rund Wrufe<singe Ran"), p);
    check("dictation: nothing said", pieces("Non lo so.", "").equals("MNon< Mlo< Mso<"), pieces("Non lo so.", ""));
    check("dictation: Japanese sign by sign", pieces("猫が好き。", "猫は好き").equals("R猫 Wが<は R好 Rき"), pieces("猫が好き。", "猫は好き"));
    int[] sc = com.batchmine.pocket.core.Dictation.score(com.batchmine.pocket.core.Dictation.compare("Ho perso perché ieri.", "ho perso perche"));
    check("dictation: the count", sc[0] == 3 && sc[1] == 4, sc[0] + "/" + sc[1]);
    String sp = com.batchmine.pocket.core.Dictation.spoken("- [Tür knallt] Wo warst du?\n- ♪ (leise) Zu Hause.");
    check("dictation: only what is said", sp.equals("Wo warst du? Zu Hause."), sp);
    check("dictation: a name in front", com.batchmine.pocket.core.Dictation.spoken("ANNA: Dove sei?").equals("Dove sei?"), "");
    check("dictation: the first letters", com.batchmine.pocket.core.Dictation.hint("Il gatto, sì.").equals("I· g····, s·."), com.batchmine.pocket.core.Dictation.hint("Il gatto, sì."));
  }

  private static YtPick yt(String formats, String rest) {
    return YtPick.of(Json.obj(Json.parse("{\"id\":\"dQw4w9WgXcQ\",\"title\":\"Uno/due: [tre]? \\\"sì\\\"\"," + rest + "\"formats\":[" + formats + "]}")), "it");
  }

  /** What the phone takes of a YouTube video, and Python unpacked with its links. */
  static void youtube() throws Exception {
    String[][] ids = {{"https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=3", "1"}, {"https://m.youtube.com/watch?app=x&v=dQw4w9WgXcQ", "1"}, {"https://youtu.be/dQw4w9WgXcQ?si=ab", "1"}, {"https://youtube.com/shorts/dQw4w9WgXcQ", "1"},
        {"https://www.youtube.com/playlist?list=PLdQw4w9WgXcQ", ""}, {"https://www.youtube.com/@canale", ""}, {"https://notyoutube.com.example/watch?v=dQw4w9WgXcQ", ""}, {"https://vimeo.com/123", ""}, {null, ""}};
    for (String[] x : ids) check("YouTube: the id in " + x[0], YtPick.idOf(x[0]).equals(x[1].isEmpty() ? "" : "dQw4w9WgXcQ"), YtPick.idOf(x[0]));
    String v = "{\"format_id\":\"%s\",\"protocol\":\"https\",\"vcodec\":\"%s\",\"acodec\":\"%s\",\"height\":%s,\"width\":%s,\"tbr\":%s,\"filesize\":100,\"language_preference\":%s}";
    String v18 = String.format(v, "18", "avc1.42001E", "mp4a.40.2", "360", "640", "500", "-1"), v136 = String.format(v, "136", "avc1.4d401f", "none", "720", "1280", "900", "-1"),
        v137 = String.format(v, "137", "avc1.640028", "none", "1080", "1920", "3000", "-1"), v247 = String.format(v, "247", "vp9", "none", "720", "1280", "800", "-1"),
        a140 = String.format(v, "140-1", "none", "mp4a.40.2", "null", "null", "129", "10"), aEn = String.format(v, "140-0", "none", "mp4a.40.2", "null", "null", "130", "-1"), a251 = String.format(v, "251", "none", "opus", "null", "null", "140", "10");
    YtPick p = yt(String.join(",", v18, v247, v137, v136, aEn, a251, a140), "\"subtitles\":{\"en\":[{\"ext\":\"vtt\"}],\"it-IT\":[{\"ext\":\"json3\"},{\"ext\":\"vtt\"}]},\"automatic_captions\":{\"it-orig\":[{\"ext\":\"srt\"}]},");
    check("YouTube: picture and sound", p.video.equals("136") && p.audio.equals("140-1") && p.bytes == 200, p.video + " " + p.audio + " " + p.bytes);
    check("YouTube: subtitles somebody wrote first", p.sub.equals("it-IT") && p.subExt.equals("vtt") && !p.auto, p.sub);
    check("YouTube: the file's name", p.fileName().equals("Uno due tre sì [dQw4w9WgXcQ].mp4"), p.fileName());
    p = yt(v18 + "," + v247, "\"automatic_captions\":{\"it\":[{\"ext\":\"srt\"}],\"it-orig\":[{\"ext\":\"srt\"}]},");
    check("YouTube: both in one, automatic subtitles", p.video.equals("18") && p.audio.isEmpty() && p.sub.equals("it-orig") && p.auto, p.video + " " + p.sub);
    p = yt(v18, "\"language\":\"en\",\"automatic_captions\":{\"it\":[{\"ext\":\"srt\"}],\"en-orig\":[{\"ext\":\"srt\"}]},");
    check("YouTube: no machine translation as subtitles", p.sub.isEmpty(), p.sub);
    check("YouTube: nothing to keep", yt(v247 + "," + a251, "") == null, "");
    check("YouTube: why not", YtPick.why("WARNING: x\nERROR: [youtube] dQw4w9WgXcQ: Sign in to confirm you’re not a bot. Use --cookies").contains("wants a sign-in")
        && YtPick.why("ERROR: [youtube] dQw4w9WgXcQ: Private video. Sign in").equals("This video is private.")
        && YtPick.why("ERROR: [youtube] dQw4w9WgXcQ: Strange thing; please report this issue on https://x").equals("YouTube did not give the video: Strange thing")
        && YtPick.why("CANNOT LINK EXECUTABLE \"libpython.so\"\n").startsWith("The downloader did not work: CANNOT LINK")
        && YtPick.why("").equals("YouTube did not give the video."), YtPick.why("ERROR: [youtube] dQw4w9WgXcQ: Strange thing; please report this issue on https://x"));

    java.io.File d = java.nio.file.Files.createTempDirectory("unpack").toFile(), out = new java.io.File(d, "out");
    Unpack.to(new java.io.File("coretest/links.zip"), out);
    java.nio.file.Path ln = new java.io.File(out, "usr/lib/libz.so").toPath();
    check("unpacking: a link stays a link", java.nio.file.Files.isSymbolicLink(ln) && new String(java.nio.file.Files.readAllBytes(ln)).equals("the library"), ln);
    for (String bad : new String[]{"badname.zip", "badlink.zip"}) {
      String said = "";
      try { Unpack.to(new java.io.File("coretest/" + bad), new java.io.File(d, "in")); } catch (java.io.IOException e) { said = e.getMessage(); }
      check("unpacking: nothing outside the folder (" + bad + ")", !said.isEmpty() && !new java.io.File(d, "evil").exists(), said);
    }
  }

  /** Which of the subtitles found belong to an episode, and the best first. */
  static void subPick() {
    List<Map<String, Object>> rs = new ArrayList<>();
    rs.add(found("Dark.S01E03.German.HDTV.x264-ABC", "Podnapisi", 1.0, 3.0, false));
    rs.add(found("Dark.S01E04.WEB.x264-NTb", "Podnapisi", 1.0, 3.0, false));            // the name says another one
    rs.add(found("Dark S02E03 WEB", "SubDL", 2.0, 3.0, false));
    rs.add(found("Dark Matter S01E03 1080p WEB", "Podnapisi", 1.0, 3.0, false));
    rs.add(found("Dunkel.S01E03.WEB", "Podnapisi", 1.0, 3.0, false));                   // only the words were looked for: another series
    rs.add(found("Dark.S01.1080p.NF.WEB-DL.DDP5.1.x264-NTb", "SubDL", 1.0, null, true));
    rs.add(found("Dark S01E01-E10 BluRay", "SubDL", null, null, false));
    rs.add(found("Dark subtitles", "SubDL", 1.0, null, false));                           // does not say which episode
    StringBuilder b = new StringBuilder();
    for (Map<String, Object> r : com.batchmine.pocket.core.SubPick.order(rs, "Dark", 1, 3, "Dark.S01E03.1080p.NF.WEB-DL.DDP5.1.x264-NTb.mkv")) b.append(r.get("name")).append('|');
    check("subtitles of a season: the right ones, the ones made for this file first", b.toString().equals("Dark.S01.1080p.NF.WEB-DL.DDP5.1.x264-NTb|Dark.S01E03.German.HDTV.x264-ABC|Dark S01E01-E10 BluRay|"), b.toString());
    StringBuilder t = new StringBuilder();
    for (int k = 0; k < 40; k++) t.append(k + 1).append("\n00:").append(k < 10 ? "0" : "").append(k).append(":05,000 --> 00:").append(k < 10 ? "0" : "").append(k).append(":07,000\nRiga ").append(k).append("\n\n");
    check("subtitles as long as the video", com.batchmine.pocket.core.SubPick.plausible(t.toString(), 2500) && com.batchmine.pocket.core.SubPick.plausible(t.toString(), 0)
        && !com.batchmine.pocket.core.SubPick.plausible(t.toString(), 1200) && !com.batchmine.pocket.core.SubPick.plausible(t.toString(), 6000) && !com.batchmine.pocket.core.SubPick.plausible("1\n00:00:01,000 --> 00:00:02,000\nx\n", 0), "");
  }

  private static double loud(short[] x, int from, int to) { double s = 0; for (int i = from; i < to; i++) s += (double) x[i] * x[i]; return Math.sqrt(s / (to - from)) / 32768; }

  /** One second of a tone in stereo for each loudness. */
  private static short[] tones(double... high) {
    short[] x = new short[high.length * 88200];
    for (int i = 0; i < x.length; i++) x[i] = (short) (high[i / 88200] * 32767 * Math.sin((i / 2) * 2 * Math.PI * 220 / 44100));
    return x;
  }

  /** Volume boost and even volume. */
  static void leveler() {
    com.batchmine.pocket.core.Leveler v = new com.batchmine.pocket.core.Leveler(44100, 2);
    short[] x = tones(0.1);
    double was = loud(x, 0, x.length);
    v.run(x, x.length, 2f, false);
    check("volume: twice as loud", Math.abs(loud(x, 0, x.length) / was - 2) < 0.02, loud(x, 0, x.length) / was);
    x = tones(0.8);
    v.reset(); v.run(x, x.length, 3f, false);
    int top = 0; for (short s : x) top = Math.max(top, Math.abs(s));
    check("volume: loud sound does not break up", top <= 32767 * 0.96 && loud(x, 0, x.length) > 0.6, top);
    x = tones(0.04, 0.04, 0.04, 0.9, 0.9, 0.0005, 0.0005);
    v.reset(); v.run(x, x.length, 1f, true);
    double quiet = loud(x, 2 * 88200, 3 * 88200), music = loud(x, 4 * 88200, 5 * 88200), hiss = loud(x, 6 * 88200, 7 * 88200);
    check("volume: whispering up, music down", quiet > 0.08 && music < 0.18 && music / quiet < 2, quiet + " " + music);
    check("volume: hiss stays quiet", hiss < 0.0006, hiss);
  }

  private static Subs.Cue cue(double a, double b, String t) { return new Subs.Cue(a, b, t); }

  /** The clips of the digest. */
  static void oneNew() {
    List<Subs.Cue> l = Arrays.asList(cue(0, 2, "Ciao a tutti quanti."), cue(3, 5, "Il gatto dorme."), cue(5.5, 8, "Dorme sempre, il gatto."), cue(9, 11, "Va bene così."),
        cue(11.5, 13, "Prendi la scala e il martello."), cue(40, 41, "Martello!"), cue(60, 63, "Dammi subito quel martello, per favore."));
    List<List<String>> f = Arrays.asList(Arrays.asList(), Arrays.asList("gatto"), Arrays.asList("gatto"), Arrays.asList(), Arrays.asList("scala", "martello"), Arrays.asList("martello"), Arrays.asList("martello"));
    List<com.batchmine.pocket.core.OneNew.Clip> c = com.batchmine.pocket.core.OneNew.of(l, f);
    check("clip digest: one for each word", c.size() == 2 && c.get(0).word.equals("gatto") && c.get(1).word.equals("martello"), c.size());
    check("clip digest: with what is said around it, but nothing else new", c.get(0).from == 0 && c.get(0).to >= 2 && c.get(0).to <= 3 && c.get(0).times == 2, c.get(0).from + "-" + c.get(0).to);
    check("clip digest: a line of one word is no clip", c.get(1).line == 6 && c.get(1).start == 60, c.get(1).line);
    List<com.batchmine.pocket.core.OneNew.Clip> all = new ArrayList<>(c);
    all.addAll(com.batchmine.pocket.core.OneNew.of(l.subList(6, 7), f.subList(6, 7)));
    List<Integer> o = com.batchmine.pocket.core.OneNew.order(all, Arrays.asList("a", "a", "b"), new java.util.HashSet<>(Arrays.asList("gatto")));
    check("clip digest: each word once, the ones shown lately at the end", o.size() == 2 && all.get(o.get(1)).word.equals("gatto"), o);
  }

  /** Words of other languages that look alike. */
  static void cousins() {
    com.batchmine.pocket.core.Cousins c = new com.batchmine.pocket.core.Cousins(Arrays.asList("mlijeko", "vetar", "voda", "minuta", "студент", "kuća", "noć", "brat"));
    String[][] all = {{"mleko", "mlijeko"}, {"minuto", "minuta"}, {"studente", "студент"}, {"брат", "brat"}, {"gatto", ""}, {"Nacht", ""}, {"re", ""}};
    for (String[] x : all) { List<com.batchmine.pocket.core.Cousins.Cousin> o = c.of(x[0], 4); check("alike: " + x[0], (o.isEmpty() ? "" : o.get(0).word).equals(x[1]), o.isEmpty() ? "none" : o.get(0).word); }
    check("alike: the same meaning", com.batchmine.pocket.core.Cousins.same("night (time)", "the night, evening") && !com.batchmine.pocket.core.Cousins.same("to die", "sea"), "");
  }

  /** Old ways to write a word, with a small dictionary. */
  static void oldSpellings() throws Exception {
    Set<String> de = new HashSet<>(Arrays.asList("Tür", "Teil", "tun", "sein", "Ware", "Konzert", "Ärzte", "marschieren", "Hilfe", "Zigarre", "Kenntnis", "Straße")),
        fr = new HashSet<>(Arrays.asList("était", "avait", "enfants", "connaître", "roi", "fenêtre", "château", "école")), it = new HashSet<>(Arrays.asList("scuola", "principi", "aveva", "ufficio", "strada")),
        es = new HashSet<>(Arrays.asList("dijo", "cuando", "hacer", "haber", "así"));
    String[][] x = {{"de", "Thür", "Tür"}, {"de", "Theil", "Teil"}, {"de", "thun", "tun"}, {"de", "seyn", "sein"}, {"de", "Waare", "Ware"}, {"de", "Concert", "Konzert"}, {"de", "Aerzte", "Ärzte"}, {"de", "marschiren", "marschieren"}, {"de", "Kenntniß", "Kenntnis"},
        {"de", "Cigarre", "Zigarre"}, {"de", "Xanthippe", ""}, {"fr", "étoit", "était"}, {"fr", "avoit", "avait"}, {"fr", "enfans", "enfants"}, {"fr", "connoître", "connaître"}, {"fr", "roy", "roi"}, {"fr", "fenestre", "fenêtre"}, {"fr", "chasteau", "château"},
        {"it", "iscuola", "scuola"}, {"it", "principj", "principi"}, {"it", "avea", "aveva"}, {"it", "uffizio", "ufficio"}, {"es", "dixo", "dijo"}, {"es", "quando", "cuando"}, {"es", "hazer", "hacer"}, {"es", "haver", "haber"}, {"en", "shew", "show"}, {"ja", "てふ", ""}};
    for (String[] r : x) {
      Set<String> d = r[0].equals("de") ? de : r[0].equals("fr") ? fr : r[0].equals("it") ? it : es;
      String t = com.batchmine.pocket.core.OldSpell.today(r[1], r[0], d::contains);
      check("old spelling: " + r[1], t.equals(r[2]), t);
    }
    check("old spelling: said by the dictionary", com.batchmine.pocket.core.OldSpell.marked("Obsolete spelling of dass which was deprecated in 1996") && !com.batchmine.pocket.core.OldSpell.marked("old man"), "");
    File root = java.nio.file.Files.createTempDirectory("oldspell").toFile();
    ByteArrayOutputStream b = new ByteArrayOutputStream();
    try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(b)) {
      String[][] files = {{"index.json", "{\"title\":\"wty-de-en\",\"format\":3,\"revision\":\"t\",\"sourceLanguage\":\"de\",\"targetLanguage\":\"en\"}"},
          {"term_bank_1.json", "[[\"Tür\",\"\",\"n\",\"\",0,[\"door\"],1,\"\"],[\"dass\",\"\",\"conj\",\"\",0,[\"that\"],2,\"\"],[\"daß\",\"\",\"conj\",\"\",0,[\"Obsolete spelling of dass which was deprecated in 1996\"],3,\"\"],[\"Theater\",\"\",\"n\",\"\",0,[\"theatre\"],4,\"\"],[\"Schmidt\",\"\",\"n\",\"\",0,[\"deutschsprachiger Nachname, Familienname\"],5,\"\"],[\"Müller\",\"\",\"n\",\"\",0,[\"miller\"],6,\"\"],[\"Müller\",\"\",\"n\",\"\",0,[\"a common surname\"],7,\"\"]]"}};
      for (String[] f : files) { z.putNextEntry(new java.util.zip.ZipEntry(f[0])); z.write(f[1].getBytes("UTF-8")); z.closeEntry(); }
    }
    Dict.importZip(new ByteArrayInputStream(b.toByteArray()), root, null);
    Dictionaries dd = new Dictionaries(root);
    Dictionaries.Result t = dd.lookup("Thür", "de"), th = dd.lookup("Theater", "de"), da = dd.lookup("daß", "de");
    check("old spelling: the entry of today's word", t.found() && t.lemma().equals("Tür") && t.today.equals("Tür"), t.lemma() + " " + t.today);
    check("old spelling: Theater is none", th.today.isEmpty() && th.lemma().equals("Theater"), th.today);
    check("old spelling: one the dictionary has as such", da.today.equals("dass") && da.lemma().equals("dass"), da.today + " " + da.lemma());
    check("old spelling: coloured like today's word", dd.candidates("Thür", "de").contains("tür") && !dd.candidates("Theater", "de").contains("tür"), dd.candidates("Thür", "de"));
    check("names: only a surname, a surname too, none", dd.name("Schmidt", "de") == 2 && dd.name("Müller", "de") == 1 && dd.name("Theater", "de") == 0 && dd.name("schmidt", "de") == 0, dd.name("Schmidt", "de") + " " + dd.name("Müller", "de"));
    Dict.deleteTree(root);
  }

  /** A shake of the phone against lying still, turning over and one knock. */
  static void shaking() {
    com.batchmine.pocket.core.Shaking s = new com.batchmine.pocket.core.Shaking();
    boolean any = false;
    for (int t = 0; t < 3000; t += 20) any |= s.feed(0.2, 9.7, 0.4 + Math.sin(t / 300.0) * 4, t);
    check("shake: turning over is none", !any, "");
    any = s.feed(20, 9, 0, 4000);
    for (int t = 4020; t < 6000; t += 20) any |= s.feed(0, 9.8, 0, t);
    check("shake: one knock is none", !any, "");
    int n = 0;
    for (int t = 7000; t < 7800; t += 20) if (s.feed(Math.sin(t / 60.0) * 25, 9.8, 0, t)) n++;
    check("shake: to and fro is one", n >= 1, n);
  }

  /** What the internet's book and series lists answer (made-up answers in their form). */
  static void found() throws Exception {
    List<com.batchmine.pocket.core.Found.Hit> b = com.batchmine.pocket.core.Found.openLibrary(Json.obj(Json.parse("{\"docs\":[{\"title\":\"Il barone rampante\",\"author_name\":[\"Italo Calvino\"],\"first_publish_year\":1957,\"cover_i\":12},{\"title\":\"\"},{\"title\":\"Senza\"}]}")));
    check("found: a book of Open Library", b.size() == 2 && b.get(0).who.equals("Italo Calvino") && b.get(0).year.equals("1957") && b.get(0).big.endsWith("/12-L.jpg") && b.get(1).big.isEmpty() && b.get(1).year.isEmpty(), b.size());
    List<com.batchmine.pocket.core.Found.Hit> p = com.batchmine.pocket.core.Found.apple(Json.obj(Json.parse("{\"results\":[{\"trackName\":\"T\",\"artistName\":\"A\",\"description\":\"<b>Uno</b><br>due &amp; tre\",\"genres\":[\"Libri\",\"Gialli\"],\"artworkUrl100\":\"https://x/100x100bb.jpg\"}]}")));
    check("found: a book of the shop", p.get(0).desc.equals("Uno\ndue & tre") && p.get(0).big.equals("https://x/600x600bb.jpg") && p.get(0).tags.toString().toLowerCase().contains("gialli"), p.get(0).desc + p.get(0).tags);
    List<com.batchmine.pocket.core.Found.Hit> t = com.batchmine.pocket.core.Found.tvmaze(Json.parse("[{\"score\":1,\"show\":{\"name\":\"Dark\",\"premiered\":\"2017-12-01\",\"ended\":\"2020-06-27\",\"network\":null,\"webChannel\":{\"name\":\"Netflix\",\"country\":null},\"image\":null,\"summary\":\"<p>Vier Familien.</p>\",\"genres\":[\"Drama\"]}}]"));
    check("found: a series", t.get(0).year.equals("2017–2020") && t.get(0).who.equals("Netflix") && t.get(0).desc.equals("Vier Familien.") && t.get(0).big.isEmpty(), t.get(0).year);
    check("found: the address is safe", com.batchmine.pocket.core.Found.openLibraryUrl("a&b c", "it").contains("q=a%26b+c&lang=it") && !com.batchmine.pocket.core.Found.openLibraryUrl("x", "grc").contains("lang="), "");
  }

  /** The language of a selected text, among the ones you learn. */
  static void whichLang() {
    List<String> mine = Arrays.asList("it", "de", "la", "grc", "hr", "bg", "ro");
    String[][] x = {{"Il gatto dorme sul divano", "it"}, {"Ich habe das nicht gewusst", "de"}, {"Marcus in horto est et rosas non videt", "la"}, {"μῆνιν ἄειδε θεά", "grc"}, {"Котката е на масата", "bg"},
        {"Ne znam što je to bilo", "hr"}, {"Nu știu ce este în cameră", "ro"}, {"Straße", "de"}, {"gatto", ""}, {"12 345", ""}, {"猫がいる", ""}};
    for (String[] r : x) { String g = com.batchmine.pocket.core.WhichLang.of(r[0], mine, "it"); check("language of: " + r[0], g.equals(r[1]), g); }
    check("language of: a tie is yours now", com.batchmine.pocket.core.WhichLang.of("non", mine, "la").equals("la"), "");
  }

  /** Lines of several videos in one audio. */
  /** Endings as in Familia Romana's Grammatica Latina, and drills that ask for nothing of a later chapter. */
  static void latinForms() {
    String[][] n = com.batchmine.pocket.core.LatinForms.noun("rēs", "r", "5", "f"), c = com.batchmine.pocket.core.LatinForms.noun("corpus", "corpor", "3", "n");
    check("latin: rēs", Arrays.deepToString(n).equals("[[rēs, rēs], [rem, rēs], [reī, rērum], [reī, rēbus], [rē, rēbus], [rēs, rēs]]"), Arrays.deepToString(n));
    check("latin: corpus", Arrays.deepToString(c).equals("[[corpus, corpora], [corpus, corpora], [corporis, corporum], [corporī, corporibus], [corpore, corporibus], [corpus, corpora]]"), Arrays.deepToString(c));
    String[][][] v = {com.batchmine.pocket.core.LatinForms.verb("cap", "3i", "cēp", "capt", "present"), com.batchmine.pocket.core.LatinForms.verb("aud", "4", "audīv", "audīt", "future"),
        com.batchmine.pocket.core.LatinForms.verb("voc", "1", "vocāv", "vocāt", "present subjunctive"), com.batchmine.pocket.core.LatinForms.verb("hab", "2", "habu", "habit", "pluperfect")};
    check("latin: capiō", Arrays.deepToString(v[0]).equals("[[capiō, capior], [capis, caperis], [capit, capitur], [capimus, capimur], [capitis, capiminī], [capiunt, capiuntur]]"), Arrays.deepToString(v[0]));
    check("latin: audiam, audiēs", Arrays.deepToString(v[1]).equals("[[audiam, audiar], [audiēs, audiēris], [audiet, audiētur], [audiēmus, audiēmur], [audiētis, audiēminī], [audient, audientur]]"), Arrays.deepToString(v[1]));
    check("latin: vocem, vocēs", Arrays.deepToString(v[2]).equals("[[vocem, vocer], [vocēs, vocēris], [vocet, vocētur], [vocēmus, vocēmur], [vocētis, vocēminī], [vocent, vocentur]]"), Arrays.deepToString(v[2]));
    check("latin: habueram, habitus eram", v[3][0][0].equals("habueram") && v[3][5][1].equals("habitī erant"), Arrays.deepToString(v[3]));
    check("latin: what a chapter brings", com.batchmine.pocket.core.LatinForms.fresh(2).toString().equals("[genitive]") && com.batchmine.pocket.core.LatinForms.fresh(20).get(0).equals("future") && com.batchmine.pocket.core.LatinForms.fresh(16).isEmpty(), "");
    String later = "", thin = "", odd = "";
    for (int ch = 1; ch <= 35; ch++) for (int k = 0; k < 2; k++) {
      List<Object> q = com.batchmine.pocket.core.LatinForms.drill(ch, k == 0, 12, new Random(ch));
      if (q.size() < 6) thin += ch + ":" + q.size() + " ";
      String js = Json.write(q);
      if (ch < 19 && js.contains("imperfect, 1st") && ch < 13 || ch < 7 && js.contains("dative") || ch < 21 && js.contains("perfect infinitive") || ch < 27 && js.contains("subjunctive") || ch < 9 && js.contains("pāstor")) later += ch + " ";
      for (Object o : q) {
        Map<String, Object> m = Json.obj(o);
        boolean form = "form".equals(m.get("kind"));
        if (Json.arr(m.get("want")).isEmpty() || form && (Json.arr(m.get("options")).size() < 3 || !Json.arr(m.get("options")).contains(Json.arr(m.get("want")).get(0)) && Collections.disjoint(Json.arr(m.get("options")), Json.arr(m.get("want"))))) odd += js;
        if ("cell".equals(m.get("kind"))) { List<Object> at = Json.arr(m.get("cell")); if (!Json.arr(Json.arr(m.get("table")).get((int) Json.num(at.get(0), 0))).get((int) Json.num(at.get(1), 0)).equals(Json.arr(m.get("want")).get(0))) odd += Json.write(m); }
      }
    }
    check("latin drills: nothing of a later chapter", later.isEmpty(), later);
    check("latin drills: enough of them in every chapter", thin.isEmpty(), thin);
    check("latin drills: each can be answered", odd.isEmpty(), odd);
    check("latin: chapters in Roman numbers", com.batchmine.pocket.core.LatinForms.roman(34).equals("XXXIV") && com.batchmine.pocket.core.LatinForms.number("xix") == 19 && com.batchmine.pocket.core.LatinForms.number("no") == 0, "");
  }

  // ---- Picked words: the same cases as the PC's tests/picks_check.js
  static com.batchmine.pocket.core.Picked.Line pl(double start, double fit) { return new com.batchmine.pocket.core.Picked.Line((int) start, start, start + 3, fit, ""); }
  static com.batchmine.pocket.core.Picked.Word pw(String w, double score, com.batchmine.pocket.core.Picked.Line... l) { return new com.batchmine.pocket.core.Picked.Word(w, score, "", Arrays.asList(l)); }
  static List<com.batchmine.pocket.core.Picked.Pick> pf(List<com.batchmine.pocket.core.Picked.Pick> have, List<com.batchmine.pocket.core.Picked.Word> c, int n, String... skip) {
    return com.batchmine.pocket.core.Picked.fill(have, c, n, new HashSet<>(Arrays.asList(skip)), 0, 1000);
  }
  static String pn(List<com.batchmine.pocket.core.Picked.Pick> l) { StringBuilder b = new StringBuilder(); for (com.batchmine.pocket.core.Picked.Pick p : l) b.append(p.w); return b.toString(); }

  static void pickedWords() {
    int[] n = {com.batchmine.pocket.core.Picked.target("t3", 30, 1440), com.batchmine.pocket.core.Picked.target("t3", 30, 5400), com.batchmine.pocket.core.Picked.target("t3", 20, 5400),
        com.batchmine.pocket.core.Picked.target("v8", 30, 60), com.batchmine.pocket.core.Picked.target("t3", 30, 40), com.batchmine.pocket.core.Picked.target("nonsense", 0, 1440)};
    check("picks: how many", Arrays.toString(n).equals("[8, 30, 20, 8, 1, 8]"), Arrays.toString(n));
    List<com.batchmine.pocket.core.Picked.Pick> none = new ArrayList<>();
    List<com.batchmine.pocket.core.Picked.Word> c = Arrays.asList(pw("a", .9, pl(100, .5)), pw("b", .8, pl(300, .5)), pw("c", .7, pl(500, .5)), pw("d", .6, pl(700, .5)), pw("e", .5, pl(900, .5)));
    check("picks: the best, in the order of the video", pn(pf(none, c, 3)).equals("abc") && pf(none, c, 9).size() == 5, pn(pf(none, c, 3)));
    check("picks: the clearest line", pf(none, Arrays.asList(pw("a", .5, pl(100, .1), pl(600, .9))), 1).get(0).line.start == 600, "");
    List<com.batchmine.pocket.core.Picked.Pick> two = pf(none, Arrays.asList(pw("a", .9, pl(100, .5)), pw("b", .8, pl(100, .5), pl(400, .1))), 2);
    check("picks: one card per line", two.get(0).line.start == 100 && two.get(1).line.start == 400 && pf(none, Arrays.asList(pw("a", .9, pl(100, .5)), pw("b", .8, pl(100, .5))), 2).size() == 1, "");
    check("picks: spread over the video", pn(pf(none, Arrays.asList(pw("a", .9, pl(100, .5)), pw("b", .6, pl(105, .5)), pw("c", .6, pl(800, .5))), 2)).equals("ac"), "");
    List<com.batchmine.pocket.core.Picked.Pick> rest = pf(none, c, 3);
    rest.remove(1);
    List<com.batchmine.pocket.core.Picked.Pick> now = pf(rest, c, 3, "b");
    check("picks: a skipped word is replaced, the others stay", pn(now).equals("acd") && now.containsAll(rest), pn(now));
    List<com.batchmine.pocket.core.Picked.Word> late = Arrays.asList(pw("early", .6, pl(50, .5)), pw("late", .5, pl(900, .5))), early = Arrays.asList(pw("early", .9, pl(50, .5)), late.get(1));
    check("picks: rather ahead than behind", com.batchmine.pocket.core.Picked.next(none, late, 2, new HashSet<>(), 500, 1000).w.equals("late")
        && com.batchmine.pocket.core.Picked.next(none, early, 2, new HashSet<>(), 500, 1000).w.equals("early"), "");
    List<com.batchmine.pocket.core.Picked.Pick> five = pf(none, c, 5);
    five.get(4).kept = true;
    check("picks: fewer wanted, never one with a card out", pn(pf(five, c, 3)).equals("abe"), pn(pf(five, c, 3)));
    for (com.batchmine.pocket.core.Picked.Pick p : five) p.kept = true;
    check("picks: cards stay", pf(five, c, 3).size() == 5, "");
    double good = com.batchmine.pocket.core.Picked.fit("Andiamo insieme alla vecchia casa.", 3, 0, 5, false, true), bad = com.batchmine.pocket.core.Picked.fit("e poi", 0.5, 3, 2, false, false);
    check("picks: a clear line and a poor one", Math.abs(good - 11.5 / 12) < 1e-9 && bad == 0, good + " " + bad);
    check("picks: worth", com.batchmine.pocket.core.Picked.worth(6, 100, true, false, false) == 1 && com.batchmine.pocket.core.Picked.worth(1, 0, true, false, false) < com.batchmine.pocket.core.Picked.LEAST
        && com.batchmine.pocket.core.Picked.worth(1, 0, false, false, false) >= com.batchmine.pocket.core.Picked.LEAST && com.batchmine.pocket.core.Picked.worth(1, 60000, true, false, false) < com.batchmine.pocket.core.Picked.LEAST, "");
    double[] lf = new double[5]; String[] lt = {"Warum erklärst du alles so umständlich?", "Nein, zu umständlich.", "♪ La la la ♪", "[Musik]", "HÖR AUF DAMIT, DU NARR!"};
    for (int i = 0; i < 5; i++) lf[i] = com.batchmine.pocket.core.Picked.lineFit(lt[i], 0.6);
    check("picks: songs, sounds and scraps are no sentences", lf[0] == 0.6 && lf[1] < 0.6 && lf[2] == 0 && lf[3] == 0 && lf[4] < 0.6, Arrays.toString(lf));
    com.batchmine.pocket.core.Picked.Word x = pw("vergiftet", .5, pl(100, .5), pl(200, .3));
    Map<String, Object> say = Json.obj(Json.parse("{\"drop\":\"\",\"show\":\"vergiften\",\"use\":3,\"i\":200,\"here\":\"poisoned\"}"));
    com.batchmine.pocket.core.Picked.Pick jp = pf(none, Arrays.asList(com.batchmine.pocket.core.Picked.judged(x, say)), 1).get(0);
    check("picks: what the AI says", jp.line.start == 200 && jp.show.equals("vergiften") && jp.here.equals("poisoned") && jp.w.equals("vergiftet")
        && com.batchmine.pocket.core.Picked.judged(x, Json.obj(Json.parse("{\"drop\":\"name\"}"))) == null && com.batchmine.pocket.core.Picked.judged(x, null) == x, jp.line.start + " " + jp.show);
    List<Subs.Cue> cs = Arrays.asList(new Subs.Cue(0, 2, "Hallo!"), new Subs.Cue(3, 5, "Der Heiler mischte Kräuter"), new Subs.Cue(5.1, 7, "gegen das Fieber."), new Subs.Cue(8, 9, "Danke."));
    com.batchmine.pocket.core.Picked.Line sp = new com.batchmine.pocket.core.Picked.Line(2, 5.1, 7, .5, "Fieber"), alone = new com.batchmine.pocket.core.Picked.Line(3, 8, 9, .5, "Danke");
    com.batchmine.pocket.core.Picked.span(sp, cs); com.batchmine.pocket.core.Picked.span(alone, cs);
    check("picks: a sentence over two lines", sp.a == 1 && sp.z == 2 && sp.from == 3 && sp.to == 7 && alone.a == 3 && alone.z == 3, sp.a + " " + sp.z);
    check("picks: names", com.batchmine.pocket.core.Picked.name(Arrays.asList("deutschsprachiger Nachname, Familienname")) && !com.batchmine.pocket.core.Picked.name(Arrays.asList("wer Korn mahlt"))
        && com.batchmine.pocket.core.Picked.titled("Guten Tag, Herr Müller", 16) && !com.batchmine.pocket.core.Picked.titled("Der Müller", 4)
        && com.batchmine.pocket.core.Picked.first("Geh!", 0) && com.batchmine.pocket.core.Picked.first("Nein. Geh!", 6) && !com.batchmine.pocket.core.Picked.first("Der Hund", 4), "");
  }

  static void lineTape() throws Exception {
    File f = File.createTempFile("tape", ".wav");
    short[] one = new short[44100], two = new short[8000];
    for (int i = 0; i < one.length; i++) one[i] = (short) (Math.sin(i / 20.0) * 3000);
    for (int i = 0; i < two.length; i++) two[i] = (short) (Math.sin(i / 10.0) * 9000);
    com.batchmine.pocket.core.LineTape t = new com.batchmine.pocket.core.LineTape(f);
    t.add(one, 44100, "Uno.", "One.", 2, 0.5);
    t.add(two, 16000, "Due.", "", 1, 0.5);
    t.close();
    int[] rate = new int[1];
    short[] s = com.batchmine.pocket.core.SoundTools.readWav(java.nio.file.Files.readAllBytes(f.toPath()), rate);
    check("one audio: as long as its lines", rate[0] == 24000 && Math.abs(s.length - 24000 * 4) < 5, s.length);
    check("one audio: where each line is", t.cues.size() == 3 && t.english.size() == 2 && Math.abs(t.cues.get(1).start - 1.5) < 0.001 && Math.abs(t.cues.get(2).start - 3) < 0.001 && Math.abs(t.cues.get(2).end - 3.5) < 0.001, t.cues.get(2).start);
    int loud = 0; for (int i = 24000 * 3; i < 24000 * 3.5; i++) loud = Math.max(loud, Math.abs(s[i]));
    int quiet = 0; for (int i = (int) (24000 * 1.01); i < 24000 * 1.49; i++) quiet = Math.max(quiet, Math.abs(s[i]));
    check("one audio: loud lines, quiet between", loud > 25000 && quiet == 0, loud + " " + quiet);
    f.delete();
  }
}
