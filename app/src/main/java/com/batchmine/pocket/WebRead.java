package com.batchmine.pocket;

import android.content.Intent;

import com.batchmine.pocket.core.Article;
import com.batchmine.pocket.core.Book;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A web page or a long text shared to the app, read like a book (24 Dec 2026). The phone fetches the page itself; the PC is not needed. */
final class WebRead {
    private WebRead() { }

    private static final int MOST = 12 << 20;

    /** What to do with a shared link that is not of a video site. */
    static void ask(MainActivity a, String url) {
        List<String> names = new ArrayList<>();
        names.add("Read it here");
        if (App.get().pc() != null) { names.add("Get the video in it, through the PC"); names.add("To watch later, on the PC"); }
        if (names.size() == 1) { read(a, url); return; }
        Ui.choose(a, url.length() > 80 ? url.substring(0, 78) + "…" : url, names.toArray(new String[0]), -1, i -> {
            if (i == 0) read(a, url); else if (i == 1) a.askDownload(url); else a.addToWatch(url);
        });
    }

    static void read(MainActivity a, String url) {
        App app = App.get();
        File have = kept(app, url);
        if (have != null) { open(a, have.getName().replace(".json", "")); return; }
        Ui.toast(a, "Getting the page…");
        app.bg(() -> {
            try {
                Book b = fetch(url);
                if (b.chapters.isEmpty()) throw new IOException("There is no article on this page that can be read as text. Some pages show it only after signing in, or build it in the browser: select the text there and share that instead.");
                app.post(() -> { if (!Ui.gone(a)) inLanguage(a, b); });
            } catch (IOException | RuntimeException e) {
                app.post(() -> { if (!Ui.gone(a)) Ui.alert(a, "Could not get the page", why(e)); });
            }
        });
    }

    /** A text shared from another app that is too long for one word card. */
    static void text(MainActivity a, String text) {
        String first = text.trim().split("\\n", 2)[0].trim();
        Book b = Book.fromText(text, first.length() > 70 ? first.substring(0, 68).replaceAll("\\s+\\S*$", "") + "…" : first);
        if (b.chapters.isEmpty()) return;
        save(a, b, App.get().lang());
    }

    /** The page says another language than the one you are in: asked, because pages are often wrong about it. */
    private static void inLanguage(MainActivity a, Book b) {
        String mine = App.get().lang();
        if (b.lang.isEmpty() || b.lang.equals(mine) || !com.batchmine.pocket.core.Lang.LEARN.contains(b.lang)) { save(a, b, mine); return; }
        String page = b.lang;
        Ui.choose(a, "Which language is it in?", new String[]{Kit.langName(mine), Kit.langName(page) + " (the page says so)"}, -1, i -> save(a, b, i == 0 ? mine : page));
    }

    static void save(MainActivity a, Book b, String lang) {
        b.lang = lang;
        b.id = "ph" + Long.toString(System.currentTimeMillis(), 36) + "w";
        try { b.write(new File(App.get().dir("books"), b.id + ".json")); }
        catch (IOException e) { Ui.alert(a, "Could not keep the page", MainActivity.explain(e)); return; }
        a.changed();
        open(a, b.id);
    }

    static void open(MainActivity a, String id) { a.startActivity(new Intent(a, Reader.class).putExtra("id", id)); }

    /** The page is on the phone already: your place in it is kept. */
    static File kept(App app, String url) {
        File[] fs = app.dir("books").listFiles((d, n) -> n.startsWith("ph") && n.endsWith("w.json"));
        if (fs != null) for (File f : fs) try { if (url.equals(Book.read(f).source)) return f; } catch (IOException | RuntimeException ignored) { }
        return null;
    }

    static Book fetch(String url) throws IOException {
        Got g = get(url, "text/html,application/xhtml+xml,text/plain;q=0.8,*/*;q=0.5");
        Book b;
        String name = g.at.replaceFirst("[?#].*$", "").replaceFirst(".*/", "");
        if (g.type.startsWith("application/") && !g.type.contains("html") && !g.type.contains("xml;") && !g.type.endsWith("xml")) b = file(g, name);
        else if (g.type.startsWith("text/plain")) b = Book.fromText(Article.decode(g.raw, g.type), name);
        else if (!g.type.contains("html") && !g.type.contains("xml") && !g.type.equals("null")) throw new IOException("This is not a page of text (" + g.type.replaceFirst(";.*", "") + ").");
        else b = Article.parse(Article.decode(g.raw, g.type), g.at);
        b.source = url;
        return b;
    }

    /** The link leads to a book file (an EPUB, a PDF, a Kindle book …). */
    private static Book file(Got g, String name) throws IOException {
        File f = new File(App.get().getCacheDir(), "web" + java.util.UUID.randomUUID());
        try {
            java.nio.file.Files.write(f.toPath(), g.raw);
            return BookAdd.open(f, name.isEmpty() ? "Book" : name, App.get().lang()).book;
        } catch (BookAdd.Scan e) { e.drop(); throw e.pages > 0 && Ocr.can(e.lang) ? new IOException("The pages of this PDF are pictures. Download it in the browser, then open the file with Glossa: it can read pictures too.") : e; }
        finally { f.delete(); }
    }

    /** What an address on the internet gave: AT is where it was in the end. */
    static final class Got { byte[] raw; String type, at; }

    static Got get(String url, String accept) throws IOException {
        String at = url;
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c = (HttpURLConnection) new URL(at).openConnection();
            try {
                c.setInstanceFollowRedirects(false);                          // (Java does not follow from http to https by itself)
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36");
                c.setRequestProperty("Accept", accept);
                int code = c.getResponseCode();
                if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                    at = new URL(new URL(at), c.getHeaderField("Location")).toString();
                    if (!at.matches("(?i)https?://.*")) throw new IOException("The page leads out of the web (" + at + ").");
                    continue;
                }
                if (code >= 400) throw new IOException(code == 404 ? "The page is not there any more (404)." : code == 401 || code == 402 || code == 403 ? "The site does not give this page to apps (" + code + "). Select its text in the browser and share that instead." : "The site answered " + code + ".");
                Got g = new Got();
                g.type = String.valueOf(c.getContentType()).toLowerCase(Locale.ROOT);
                g.at = at;
                try (InputStream in = c.getInputStream()) { g.raw = all(in, g.type.startsWith("application/") ? MOST * 5 : MOST); }
                return g;
            } finally { c.disconnect(); }
        }
        throw new IOException("The page leads round in a circle.");
    }

    /** What went wrong, in words. */
    static String why(Exception e) { return e instanceof java.net.UnknownHostException ? "No internet, or there is no such site." : e instanceof java.net.SocketTimeoutException ? "The site did not answer in time." : MainActivity.explain(e); }

    private static byte[] all(InputStream in, int most) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] buf = new byte[1 << 15];
        for (int n; (n = in.read(buf)) > 0; ) { o.write(buf, 0, n); if (o.size() > most) throw new IOException("The page is too big."); }
        return o.toByteArray();
    }
}
