package com.batchmine.pocket;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.PdfText;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** The text of a PDF, read on the phone (25 Dec 2026) with PdfBox. A scan has only pictures of its pages: SCAN is set then, and Google's text reader reads them (BookAdd). */
final class Pdf {
    private static final int AT_ONCE = 20;       // pages: when one of them is damaged, only these are read again, one by one

    Book book;
    boolean scan;
    int pages;
    String title, author = "";

    static Pdf read(File f, String stem) throws IOException {
        PDFBoxResourceLoader.init(App.get());
        Pdf p = new Pdf();
        p.title = stem;
        try (PDDocument d = PDDocument.load(f, MemoryUsageSetting.setupMixed(24_000_000).setTempDir(App.get().getCacheDir()))) {
            p.pages = d.getNumberOfPages();
            if (p.pages == 0) throw new IOException("There are no pages in this PDF.");
            try { p.says(d.getDocumentInformation()); } catch (RuntimeException ignored) { /* the name of the file is enough */ }
            List<String> text = text(d);
            if (!PdfText.has(text)) { p.scan = true; return p; }
            p.book = PdfText.book(text, marks(d), p.title);
            return p;
        } catch (InvalidPasswordException e) { throw new IOException("This PDF is locked with a password. Save it without one, then open it again.", e); }
    }

    private void says(PDDocumentInformation i) {
        String t = i.getTitle() == null ? "" : i.getTitle().trim(), a = i.getAuthor() == null ? "" : i.getAuthor().trim();
        if (t.length() > 2 && t.length() < 160 && t.matches("(?s).*\\p{L}{2}.*") && t.indexOf('\uFFFD') < 0 && !t.matches("(?i)(scan\\w*|image|img|document|doc|book|file|pages?|print|title)?[\\s_-]*\\d*") && !t.matches("(?is).*(microsoft word|untitled|unbenannt|\\.(docx?|indd|qxd|qxp|pdf|tex|dvi|rtf|odt|pmd|cdr)\\b).*")) title = t.replaceAll("\\s+", " ");
        if (a.length() > 3 && a.length() < 100 && a.matches("(?s).*\\p{L}{2}.*\\s.*") && a.indexOf('\uFFFD') < 0) author = a.replaceAll("\\s+", " ");      // (one word is the name of a computer's user more often than an author)
    }

    private static List<String> text(PDDocument d) throws IOException {
        PDFTextStripper s = new PDFTextStripper();
        s.setLineSeparator("\n");
        s.setParagraphEnd("\n");
        s.setPageEnd("\f");
        int n = d.getNumberOfPages();
        List<String> out = new ArrayList<>();
        for (int from = 1; from <= n; from += AT_ONCE) {
            int to = Math.min(n, from + AT_ONCE - 1);
            List<String> got = some(d, s, from, to);
            if (got == null) { got = new ArrayList<>(); for (int k = from; k <= to; k++) { List<String> one = some(d, s, k, k); got.add(one == null ? "" : one.get(0)); } }
            out.addAll(got);
        }
        return out;
    }

    /** Null: it did not work out. */
    private static List<String> some(PDDocument d, PDFTextStripper s, int from, int to) {
        try {
            s.setStartPage(from);
            s.setEndPage(to);
            String[] p = s.getText(d).split("\f", -1);
            return p.length == to - from + 2 ? new ArrayList<>(Arrays.asList(p).subList(0, to - from + 1)) : from == to ? new ArrayList<>(Arrays.asList(String.join(" ", p))) : null;
        } catch (IOException | RuntimeException e) { android.util.Log.w("Glossa", "pages " + from + "-" + to + " of a PDF", e); return null; }
    }

    private static List<PdfText.Mark> marks(PDDocument d) {
        List<PdfText.Mark> out = new ArrayList<>();
        try {
            PDOutlineNode top = d.getDocumentCatalog().getDocumentOutline();
            if (top == null) return out;
            Map<Object, Integer> at = new IdentityHashMap<>();
            int n = 0;
            for (PDPage p : d.getPages()) at.put(p.getCOSObject(), n++);
            walk(d, top, 1, at, out);
        } catch (RuntimeException e) { android.util.Log.w("Glossa", "the bookmarks of a PDF", e); }
        return out;
    }

    private static void walk(PDDocument d, PDOutlineNode of, int level, Map<Object, Integer> at, List<PdfText.Mark> out) {
        if (level > 3) return;
        for (PDOutlineItem i : of.children()) {
            if (out.size() > 3000) return;
            try {
                PDPage p = i.findDestinationPage(d);
                Integer k = p == null ? null : at.get(p.getCOSObject());
                String t = i.getTitle() == null ? "" : i.getTitle().trim();
                if (k != null && !t.isEmpty()) out.add(new PdfText.Mark(t, k, level));
            } catch (IOException | RuntimeException ignored) { /* a bookmark that leads nowhere */ }
            walk(d, i, level + 1, at, out);
        }
    }

    // ---------------------------------------------------------------- pictures of the pages
    /** The first page as a cover, null when Android cannot draw it. */
    static byte[] cover(File f) {
        try (Pages p = new Pages(f)) {
            Bitmap b = p.draw(0, 640);
            try { ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.JPEG, 85, o); return o.toByteArray(); } finally { b.recycle(); }
        } catch (IOException | RuntimeException | OutOfMemoryError e) { return null; }
    }

    /** The pages as pictures. */
    static class Pages implements AutoCloseable {
        private final ParcelFileDescriptor fd;
        private final PdfRenderer r;

        Pages(File f) throws IOException {
            fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
            try { r = new PdfRenderer(fd); } catch (IOException | RuntimeException e) { fd.close(); throw e instanceof IOException ? (IOException) e : new IOException("This PDF is locked or damaged.", e); }
        }

        int count() { return r.getPageCount(); }

        /** Page N (from 0); its long side gets BIG pixels. */
        Bitmap draw(int n, int big) {
            try (PdfRenderer.Page p = r.openPage(n)) {
                double k = big / (double) Math.max(1, Math.max(p.getWidth(), p.getHeight()));
                Bitmap b = Bitmap.createBitmap(Math.max(1, (int) (p.getWidth() * k)), Math.max(1, (int) (p.getHeight() * k)), Bitmap.Config.ARGB_8888);
                b.eraseColor(Color.WHITE);
                p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                return b;
            }
        }

        @Override public void close() throws IOException { r.close(); fd.close(); }
    }
}
