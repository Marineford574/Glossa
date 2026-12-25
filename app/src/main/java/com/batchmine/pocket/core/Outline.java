package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.List;

/** The text of a file as it comes, paragraphs and headings, and the chapters made of it. */
final class Outline {
    private static final int LONG = 30_000;       // letters: when the chapters are longer than this, the smaller headings divide them too

    private final List<String> text = new ArrayList<>();
    private final List<Integer> level = new ArrayList<>();

    void para(String s) { add(s, 0); }

    /** A heading; LEVEL 1 is the biggest. */
    void head(String s, int level) { add(s, Math.max(1, level)); }

    private void add(String s, int lv) {
        String t = Book.tidy(s);
        if (!t.isEmpty()) { text.add(t); level.add(lv); }
    }

    boolean isEmpty() { return text.isEmpty(); }

    Book book(String title) throws java.io.IOException {
        if (text.size() > 1 && text.get(0).equalsIgnoreCase(Book.tidy(title))) { text.remove(0); level.remove(0); }      // the title of the book is over it already
        int all = 0, deep = 0;
        for (String t : text) all += t.length();
        int[] n = new int[10];
        for (int l : level) if (l > 0) n[Math.min(9, l)]++;
        for (int l = 1, sum = 0; l < 10; l++) {
            if (n[l] == 0) continue;
            if (sum >= 2 && all / sum <= LONG) break;
            sum += n[l];
            deep = l;
        }
        Book b;
        if (deep == 0) b = Book.fromText(String.join("\n\n", text), title);              // no headings: "Chapter 3" on a line of its own, else parts
        else {
            b = new Book();
            b.title = title;
            Book.Chapter c = new Book.Chapter(title);
            String over = "";                                                              // a heading with nothing under it but the next one: "Part I · Chapter 1"
            for (int i = 0; i < text.size(); i++) {
                String t = text.get(i);
                if (level.get(i) == 0 || level.get(i) > deep) { c.paras.add(t); over = ""; continue; }
                if (!c.paras.isEmpty()) b.chapters.add(c);
                String name = over.isEmpty() ? t : over + " · " + t;
                over = name.length() < 80 ? name : t;
                c = new Book.Chapter(name.length() > 120 ? t.substring(0, Math.min(120, t.length())) : name);
            }
            if (!c.paras.isEmpty()) b.chapters.add(c);
        }
        if (b.chapters.isEmpty()) throw new java.io.IOException("There is no text in this file.");
        return b;
    }
}
