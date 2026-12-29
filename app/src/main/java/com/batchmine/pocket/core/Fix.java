package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.List;

/** A misread word of a book put right (28 Dec 2026): OLD, at letter A of a paragraph, becomes NEW. */
public final class Fix {
    public final int a;
    public final String old, now;

    public Fix(int a, String old, String now) { this.a = a; this.old = old; this.now = now; }

    /** What was changed between two versions of a paragraph, in whole words; null: nothing. */
    public static Fix between(String was, String is) {
        if (was.equals(is)) return null;
        int a = 0, x = was.length(), y = is.length();
        while (a < x && a < y && was.charAt(a) == is.charAt(a)) a++;
        while (x > a && y > a && was.charAt(x - 1) == is.charAt(y - 1)) { x--; y--; }
        while (a > 0 && !Character.isWhitespace(was.charAt(a - 1))) a--;
        while (x < was.length() && !Character.isWhitespace(was.charAt(x))) { x++; y++; }
        if (was.substring(a, x).trim().isEmpty()) {                                  // only put in, between two words: with the word before or after it
            if (a > 0) { a--; while (a > 0 && !Character.isWhitespace(was.charAt(a - 1))) a--; }
            else { while (x < was.length() && Character.isWhitespace(was.charAt(x))) { x++; y++; } while (x < was.length() && !Character.isWhitespace(was.charAt(x))) { x++; y++; } }
        }
        return new Fix(a, was.substring(a, x), is.substring(a, y));
    }

    /** One word, without the marks around it: this can be put right everywhere at once. */
    public Fix word() {
        int i = 0, j = 0, n = Math.min(old.length(), now.length());
        while (i < n && old.charAt(i) == now.charAt(i) && !Character.isLetterOrDigit(old.charAt(i))) i++;
        while (j < n - i && old.charAt(old.length() - 1 - j) == now.charAt(now.length() - 1 - j) && !Character.isLetterOrDigit(old.charAt(old.length() - 1 - j))) j++;
        return new Fix(a + i, old.substring(i, old.length() - j), now.substring(i, now.length() - j));
    }

    /** Where OLD stands in TEXT as whole words. */
    public static List<Integer> places(String text, String old, boolean whole) {
        List<Integer> out = new ArrayList<>();
        if (old.isEmpty()) return out;
        for (int k = text.indexOf(old); k >= 0; k = text.indexOf(old, k + old.length())) {
            int e = k + old.length();
            if (!whole || (k == 0 || !letter(text.codePointBefore(k)) || !letter(old.codePointAt(0))) && (e == text.length() || !letter(text.codePointAt(e)) || !letter(old.codePointBefore(old.length())))) out.add(k);
        }
        return out;
    }

    private static boolean letter(int c) { int t = Character.getType(c); return Character.isLetterOrDigit(c) || t == Character.NON_SPACING_MARK || t == Character.COMBINING_SPACING_MARK; }

    /** TEXT with the word put right here (at A), or in all PLACES. */
    public String in(String text, boolean all, boolean whole) {
        List<Integer> at = all ? places(text, old, whole) : new ArrayList<>();
        if (!all) at.add(a);
        StringBuilder b = new StringBuilder();
        int from = 0;
        for (int k : at) { if (k < from || !text.startsWith(old, k)) continue; b.append(text, from, k).append(now); from = k + old.length(); }
        return b.append(text.substring(from)).toString();
    }

    /** A piece QUOTE of paragraph WAS, as the paragraph has it now (IS). */
    public static String carry(String quote, String was, String is) {
        int k = quote.isEmpty() ? -1 : was.indexOf(quote);
        if (k < 0 || is.contains(quote)) return quote;
        int s = 0, e = 0, n = Math.min(was.length(), is.length());                   // the same letters at both ends of the paragraph
        while (s < n && was.charAt(s) == is.charAt(s)) s++;
        while (e < n - s && was.charAt(was.length() - 1 - e) == is.charAt(is.length() - 1 - e)) e++;
        int from = k <= s ? k : was.length() - k <= e ? is.length() - (was.length() - k) : s, end = k + quote.length();
        int to = was.length() - end <= e ? is.length() - (was.length() - end) : end <= s ? end : is.length() - e;
        String got = from < to ? is.substring(from, to).trim() : "";
        return got.isEmpty() ? quote : got;
    }
}
