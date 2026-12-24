package com.batchmine.pocket.core;

import java.text.Normalizer;

/**
 * Text as people type it when they search (24 Dec 2026): small letters without accents, đ as d, ł as l, ø as o, ı as i, ß as ss, æ as ae.
 * A letter may become two or none, so every place in the plain text knows where it came from.
 */
public final class Plain {
    public final String text;
    private final int[] at;               // the place in the original of every plain letter, and its length at the end

    private Plain(String text, int[] at) { this.text = text; this.at = at; }

    /** Where the piece of the plain text from I up to J begins and ends in the original (a letter that became two is taken whole, with its accents). */
    public int from(int i) { return at[i]; }
    public int to(int j) { return j == 0 ? 0 : Math.max(at[j - 1] + 1, at[j]); }

    public static String of(String s) { return fold(s, null).toString(); }

    public static Plain map(String s) {
        int[][] at = {new int[s.length() + 8]};
        StringBuilder b = fold(s, at);
        return new Plain(b.toString(), java.util.Arrays.copyOf(at[0], b.length() + 1));
    }

    /** Is every one of PARTS (plain already) in TEXT (plain already)? */
    public static boolean all(String text, String[] parts) {
        for (String p : parts) if (!text.contains(p)) return false;
        return true;
    }

    private static StringBuilder fold(String s, int[][] at) {
        StringBuilder b = new StringBuilder(s.length() + 8);
        int n = s.length();
        for (int i = 0; i < n; i++) {
            char x = s.charAt(i);
            int was = b.length();
            if (x < 128) b.append(x >= 'A' && x <= 'Z' ? (char) (x + 32) : x);
            else two(b, x);
            if (at == null) continue;
            if (b.length() + 1 > at[0].length) at[0] = java.util.Arrays.copyOf(at[0], b.length() * 2 + 8);
            for (int k = was; k < b.length(); k++) at[0][k] = i;
        }
        if (at != null) at[0][b.length()] = n;
        return b;
    }

    private static void two(StringBuilder b, char x) {
        switch (x) {
            case 'đ': case 'Đ': case 'ð': case 'Ð': b.append('d'); return;
            case 'ł': case 'Ł': b.append('l'); return;
            case 'ø': case 'Ø': b.append('o'); return;
            case 'ħ': case 'Ħ': b.append('h'); return;
            case 'ŧ': case 'Ŧ': b.append('t'); return;
            case 'ŋ': case 'Ŋ': b.append('n'); return;
            case 'ı': case 'İ': b.append('i'); return;
            case 'ß': case 'ẞ': b.append("ss"); return;
            case 'æ': case 'Æ': b.append("ae"); return;
            case 'œ': case 'Œ': b.append("oe"); return;
            case 'þ': case 'Þ': b.append("th"); return;
            case 'ς': b.append('σ'); return;
            case 'ĳ': case 'Ĳ': b.append("ij"); return;
            case 'ǆ': case 'ǅ': case 'Ǆ': b.append("dz"); return;
            case 'ǉ': case 'ǈ': case 'Ǉ': b.append("lj"); return;
            case 'ǌ': case 'ǋ': case 'Ǌ': b.append("nj"); return;
            case '’': case '‘': case 'ʼ': b.append('\''); return;
            case '\u00A0': case '\u2028': case '\u202F': b.append(' '); return;
            case '\u00AD': case '\u200B': return;                          // a soft hyphen is not seen
            default:
        }
        if (x >= 0x0300 && x < 0x0370) return;                             // an accent written as a sign of its own
        if (x >= 0x3040 && x < 0xD7A4) { b.append(x); return; }            // Japanese and Korean marks are part of the letter
        b.append(Character.toLowerCase(Normalizer.normalize(String.valueOf(x), Normalizer.Form.NFD).charAt(0)));
    }
}
