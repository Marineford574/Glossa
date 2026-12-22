package com.batchmine.pocket;

import com.batchmine.pocket.core.Json;
import com.batchmine.pocket.core.PcLink;

import java.io.IOException;

/** The PC's dictionaries, asked when the ones on the phone do not have a word (21 Dec 2026). */
final class PcDict {
    private PcDict() { }

    /** The entry as the PC's word popup shows it (HTML), or "" when there is none or the PC does not answer. */
    static String ask(PcLink pc, String lang, String word) {
        if (pc == null) return "";
        try {
            String h = Json.str(pc.get("/api/define?lang=" + PcLink.enc(lang) + "&word=" + PcLink.enc(word), 12000).get("html"), "");
            return h.contains("<") ? h : "";
        } catch (IOException e) { return ""; }
    }

    /** The PC's entry above the phone's own ones (their ticks stay possible). */
    static String above(String page, String entry, String lang) {
        if (entry.isEmpty()) return "";
        return page.replaceFirst("<body>", java.util.regex.Matcher.quoteReplacement("<body><div class=gnote>From the dictionaries on the PC</div><div class=blk data-i=-1 data-l='" + lang.replaceAll("[^a-z-]", "") + "'>" + clean(entry) + "</div>"));
    }

    private static String clean(String entry) {
        return entry.replaceAll("(?is)<(script|iframe|object)\\b.*?</\\1\\s*>", "").replaceAll("(?i)\\son[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)", "");
    }

    /** The popup's page with the PC's entry in the place of "No entry": its meanings can be ticked like the phone's own. "" = nothing to show. */
    static String page(String page, String entry, String lang) {
        if (entry.isEmpty()) return "";
        String safe = clean(entry);
        return page.replaceFirst("(?s)<div class=none>.*?</div>", java.util.regex.Matcher.quoteReplacement(
                "<div class=gnote>From the dictionaries on the PC</div><div class=blk data-i=-1 data-l='" + lang.replaceAll("[^a-z-]", "") + "'>" + safe + "</div>"));
    }
}
