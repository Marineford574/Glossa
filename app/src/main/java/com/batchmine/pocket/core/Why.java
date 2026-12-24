package com.batchmine.pocket.core;

import java.io.EOFException;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What went wrong, and what you can do about it (24 Dec 2026). The errors of Android and Java ("ENOSPC", "unexpected end of stream",
 * "java.lang.IllegalStateException: …") are for people who write programs; Glossa's own sentences go through as they are.
 */
public final class Why {
    private Why() { }

    public static final String PC_GONE = "The PC did not answer. Is it on, with Glossa running and Phone access switched on, and is the phone on the same Wi-Fi (or Tailscale)?";
    public static final String BROKE = "The connection broke off. Try again; if it happens often, go closer to the Wi-Fi.";
    public static final String FULL = "There is not enough free space on the phone. Make room (Settings → Storage shows what takes it), then try again.";
    public static final String GONE = "The file is not there any more. It was moved, renamed or deleted: choose it again.";
    public static final String CLOSED = "Android does not let Glossa open this file or folder any more. Choose it again.";
    public static final String DAMAGED = "The file is damaged or not complete. Download it again, then try once more.";
    public static final String UNREAD = "The answer could not be read; it was probably cut off. Try again.";
    public static final String OLD = "The PC does not know this. Install the newest Glossa there, then try again.";
    public static final String INSIDE = "Something in the app went wrong. Settings → This app → Problem report has the details to copy.";
    private static final String FILE = "The phone could not read or write the file. Is there free space (Settings → Storage)? Then try again.";
    private static final Pattern ANSWERED = Pattern.compile("answered (\\d{3})"), PATH = Pattern.compile("(^|[\\s(:])/(data|storage|mnt|sdcard)/");

    /** The same for something from the internet, where it is not the PC that is silent. */
    public static String web(Throwable e) {
        String s = of(e);
        return s.equals(PC_GONE) ? "The site did not answer. Is the phone on the internet? Try again in a moment." : s;
    }

    /** The end of a sentence that says what did not work: ": why". Nothing when all there is to say is that it did not. */
    public static String after(Throwable e) {
        String s = of(e);
        return s.equals(INSIDE) || s.equals(FILE) ? "." : ": " + s;
    }

    public static String of(Throwable e) {
        String m = text(e), t = known(e, m), in = null;
        if (t != null) return t;
        Throwable c = e == null ? null : e.getCause();
        for (int k = 0; k < 4 && c != null && in == null; k++, c = c.getCause()) in = known(c, text(c));
        if (FULL.equals(in)) return in;                                                       // the one reason that explains every other one
        if (e instanceof IOException && own(m)) return sentence(m);
        if (in != null) return in;
        return e instanceof IOException ? FILE : INSIDE;
    }

    private static String text(Throwable e) { return e == null || e.getMessage() == null ? "" : e.getMessage().trim(); }

    private static String known(Throwable e, String m) {
        if (m.contains("ENOSPC") || m.contains("No space left") || m.contains("EDQUOT")) return FULL;
        if (e instanceof ConnectException || e instanceof SocketTimeoutException || e instanceof UnknownHostException || e instanceof NoRouteToHostException || m.contains("timed out") || m.contains("Failed to connect")
                || m.contains("ENETUNREACH") || m.contains("EHOSTUNREACH")) return PC_GONE;
        if (e instanceof javax.net.ssl.SSLException) return "No secure connection could be made. Check the date and time of the phone, or try another network (some hotels and schools block it).";
        if (e instanceof SocketException || e instanceof EOFException || m.contains("unexpected end of stream") || m.contains("Connection reset") || m.contains("Broken pipe") || m.contains("ECONNRESET")) return BROKE;
        if (e instanceof FileNotFoundException && (m.contains("EACCES") || m.contains("EPERM") || m.contains("Permission denied")) || e instanceof AccessDeniedException || e instanceof SecurityException || m.contains("Permission Denial")) return CLOSED;
        if (m.startsWith("http")) return "The page is not there any more.";                  // a web address as the whole message: Java's own 404
        if (e instanceof FileNotFoundException || e instanceof NoSuchFileException || m.contains("ENOENT")) return GONE;
        if (e instanceof java.util.zip.ZipException || e instanceof java.util.zip.DataFormatException) return DAMAGED;
        if (e instanceof OutOfMemoryError) return "The phone ran out of memory. Close other apps, or try something smaller.";
        if (m.startsWith("expected ") || m.startsWith("unexpected ") || m.startsWith("bad JSON") || m.startsWith("extra text after the JSON") || m.equals("the text is not closed") || m.equals("the array is not closed")) return UNREAD;
        if (m.equals("stopped") || m.equals("cancelled") || m.equals("interrupted")) return "It was stopped.";
        if (e instanceof IOException && (m.equals("unknown") || m.equals("not found"))) return OLD;          // what the PC says to a question it has never heard of
        Matcher a = ANSWERED.matcher(m);
        if (m.length() < 80 && a.find()) {
            int code = Integer.parseInt(a.group(1));
            boolean pc = m.toLowerCase(java.util.Locale.ROOT).contains("the pc");
            String who = pc ? "The PC" : m.contains("GitHub") ? "GitHub" : "The site";
            if (code == 404) return pc ? OLD : who + " does not have it any more (404).";
            if (code == 401 || code == 403) return who + " did not let the phone in (" + code + ")." + (m.contains("GitHub") ? " Is the project public?" : "");
            if (code == 429) return who + " asks for a pause. Try again in some minutes.";
            if (code >= 500) return pc ? "Glossa on the PC could not do it (" + code + "). Try again; if it stays, close Glossa there and open it again." : who + " has a problem of its own (" + code + "). Try again later.";
        }
        return null;
    }

    /** Written by Glossa for people, not by the system for programmers. */
    private static boolean own(String m) {
        return m.length() > 2 && !m.equals("null") && !m.contains("Exception") && !m.contains("java.") && !m.contains("android.") && !m.contains("errno")
                && !PATH.matcher(m).find() && !m.matches("(?s).*\\bE[A-Z]{4,}\\b.*") && !m.matches("\\S+");
    }

    static String sentence(String m) {
        String s = Character.toUpperCase(m.charAt(0)) + m.substring(1);
        return ".?!)…”".indexOf(s.charAt(s.length() - 1)) >= 0 ? s : s + ".";
    }
}
