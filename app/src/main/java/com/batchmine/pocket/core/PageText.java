package com.batchmine.pocket.core;

import java.util.List;

/** The lines a photo was read into, put together as text (24 Dec 2026): one paragraph for each block, a word cut at the end of a line whole again. */
public final class PageText {
    private PageText() { }

    /** CJK: no space between the lines of a block. */
    public static String join(List<List<String>> blocks, boolean cjk) {
        StringBuilder all = new StringBuilder();
        for (List<String> lines : blocks) {
            StringBuilder p = new StringBuilder();
            for (String l : lines) {
                String s = l.trim();
                if (s.isEmpty()) continue;
                int n = p.length();
                if (n > 1 && Character.isLowerCase(s.charAt(0)) && Character.isLetter(p.charAt(n - 2)) && "-\u00AC\u00AD\u2010".indexOf(p.charAt(n - 1)) >= 0) p.setLength(n - 1);
                else if (n > 0 && !cjk && !(n > 1 && p.charAt(n - 1) == '-' && Character.isLetter(p.charAt(n - 2)))) p.append(' ');
                p.append(s);
            }
            if (p.length() == 0) continue;
            if (all.length() > 0) {                                      // a sentence that goes on in the next block (a column, a page) is one paragraph
                char last = all.charAt(all.length() - 1);
                boolean on = !cjk && Character.isLowerCase(p.charAt(0)) && (Character.isLetter(last) || last == ',' || last == '-');
                if (on && last == '-') all.setLength(all.length() - 1); else all.append(on ? " " : "\n\n");
            }
            all.append(p);
        }
        return all.toString();
    }
}
