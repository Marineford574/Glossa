package com.batchmine.pocket;

import android.net.Uri;
import android.os.ParcelFileDescriptor;

import com.batchmine.pocket.core.TvKind;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Hands a video to the TV over the home network (24 Dec 2026): a file of the phone, or one of the PC passed on. A TV can't reach the PC when the
 * phone does so over Tailscale, and it takes pieces and subtitles only from a server that allows it (CORS), which the PC's does not.
 * Only the one video being sent can be fetched, at an address with a random part in it, and only while it is being sent.
 */
final class TvServer implements Closeable {
    private final ServerSocket ss;
    private final String host, key;
    private volatile Uri file;                               // the video as it is
    private volatile String fileKind = "", list = "";        // its kind; the PC's list of pieces of the converted one
    private volatile String[] subs = new String[0];
    private volatile List<String> pieces = Collections.emptyList();

    TvServer(InetAddress at) throws IOException {
        host = at.getHostAddress();
        ss = new ServerSocket(0, 50, at);
        byte[] r = new byte[12];
        new java.security.SecureRandom().nextBytes(r);
        StringBuilder k = new StringBuilder();
        for (byte b : r) k.append(String.format(Locale.ROOT, "%02x", b));
        key = k.toString();
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                Socket s;
                try { s = ss.accept(); } catch (IOException e) { return; }
                new Thread(() -> { try (Socket c = s) { c.setSoTimeout(30000); serve(c); } catch (IOException | RuntimeException ignored) { /* the TV hung up: it does that at every jump */ } }, "to the TV").start();
            }
        }, "TV server");
        t.setDaemon(true);
        t.start();
    }

    /** The phone's address in the home network (null: it is in none). Not the one of a VPN such as Tailscale. */
    static InetAddress home() {
        InetAddress best = null;
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.isPointToPoint()) continue;
                String name = n.getName().toLowerCase(Locale.ROOT);
                if (name.startsWith("tun") || name.startsWith("rmnet") || name.startsWith("ccmni")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) if (a instanceof Inet4Address && a.isSiteLocalAddress() && (best == null || name.startsWith("wlan"))) best = a;
            }
        } catch (IOException | RuntimeException ignored) { /* no network */ }
        return best;
    }

    void video(Uri u, String kind) { file = u; fileKind = kind; }

    void converted(String address) { list = address; pieces = Collections.emptyList(); }

    void subs(String... vtt) { subs = vtt; }

    String address(String what) { return "http://" + host + ":" + ss.getLocalPort() + "/" + key + "/" + what; }

    @Override public void close() { try { ss.close(); } catch (IOException ignored) { } }

    // ---------------------------------------------------------------- one question of the TV
    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int c; (c = in.read()) >= 0 && c != '\n'; ) { if (c != '\r') o.write(c); if (o.size() > 8000) throw new IOException("too long"); }
        return new String(o.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    private void serve(Socket c) throws IOException {
        InputStream in = new java.io.BufferedInputStream(c.getInputStream());
        String[] first = line(in).split(" ");
        String range = null;
        for (String l; !(l = line(in)).isEmpty(); ) if (l.toLowerCase(Locale.ROOT).startsWith("range:")) range = l.substring(6).trim();
        OutputStream out = new java.io.BufferedOutputStream(c.getOutputStream(), 65536);
        String m = first[0], p = first.length > 1 ? first[1] : "";
        boolean body = !m.equals("HEAD");
        if (!p.startsWith("/" + key + "/")) { head(out, 404, "text/plain", 0, ""); return; }
        p = p.substring(key.length() + 2);
        if (m.equals("OPTIONS")) { head(out, 204, "text/plain", 0, ""); return; }
        if (!m.equals("GET") && body) { head(out, 405, "text/plain", 0, ""); return; }
        try {
            if (p.startsWith("video.") && file != null) video(out, range, body);
            else if (p.equals("list.m3u8") && !list.isEmpty()) {
                List<String> ps = new ArrayList<>();
                byte[] b = TvKind.pieces(text(list), list, ps).getBytes(StandardCharsets.UTF_8);
                pieces = ps;
                whole(out, "application/x-mpegURL", b, body);
            } else if (p.matches("p\\d{1,6}\\.ts") && Integer.parseInt(p.substring(1, p.length() - 3)) < pieces.size())
                pass(out, pieces.get(Integer.parseInt(p.substring(1, p.length() - 3))), null, "video/mp2t", body);
            else if (p.matches("s\\d\\.vtt") && p.charAt(1) - '0' < subs.length) whole(out, "text/vtt; charset=utf-8", subs[p.charAt(1) - '0'].getBytes(StandardCharsets.UTF_8), body);
            else head(out, 404, "text/plain", 0, "");
        } catch (java.io.FileNotFoundException e) { head(out, 404, "text/plain", 0, ""); }
    }

    private static void head(OutputStream o, int code, String kind, long size, String more) throws IOException {
        String s = "HTTP/1.1 " + code + " " + (code == 200 ? "OK" : code == 206 ? "Partial Content" : code == 204 ? "No Content" : code == 416 ? "Range Not Satisfiable" : "Error") + "\r\n"
                + "Content-Type: " + kind + "\r\n" + (size >= 0 ? "Content-Length: " + size + "\r\n" : "") + more
                + "Access-Control-Allow-Origin: *\r\nAccess-Control-Allow-Methods: GET, HEAD, OPTIONS\r\nAccess-Control-Allow-Headers: Content-Type, Accept-Encoding, Range\r\n"
                + "Access-Control-Expose-Headers: Content-Length, Content-Range, Accept-Ranges\r\nConnection: close\r\n\r\n";
        o.write(s.getBytes(StandardCharsets.ISO_8859_1));
        o.flush();
    }

    private static void whole(OutputStream o, String kind, byte[] b, boolean body) throws IOException {
        head(o, 200, kind, b.length, "Cache-Control: no-cache\r\n");
        if (body) { o.write(b); o.flush(); }
    }

    private void video(OutputStream o, String range, boolean body) throws IOException {
        Uri u = file;
        String s = String.valueOf(u.getScheme());
        if (s.startsWith("http")) { pass(o, u.toString(), range, fileKind, body); return; }
        try (ParcelFileDescriptor fd = App.get().getContentResolver().openFileDescriptor(u, "r"); FileInputStream in = new FileInputStream(fd.getFileDescriptor())) {
            long size = fd.getStatSize();
            long[] r = TvKind.range(range, size);
            if (range != null && r == null) { head(o, 416, "text/plain", 0, "Content-Range: bytes */" + size + "\r\n"); return; }
            long a = r == null ? 0 : r[0], n = r == null ? size : r[1] - r[0] + 1;
            head(o, r == null ? 200 : 206, fileKind, n, "Accept-Ranges: bytes\r\n" + (r == null ? "" : "Content-Range: bytes " + r[0] + "-" + r[1] + "/" + size + "\r\n"));
            if (!body) return;
            in.getChannel().position(a);
            copy(in, o, n);
        }
    }

    private static void copy(InputStream in, OutputStream o, long n) throws IOException {
        byte[] b = new byte[65536];
        for (long left = n; left != 0; ) {                    // (n < 0: until it ends)
            int k = in.read(b, 0, left < 0 ? b.length : (int) Math.min(b.length, left));
            if (k < 0) break;
            o.write(b, 0, k);
            if (left > 0) left -= k;
        }
        o.flush();
    }

    /** Passes on what the PC (or a podcast's server) answers. */
    private static void pass(OutputStream o, String address, String range, String kind, boolean body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        try {
            c.setConnectTimeout(15000); c.setReadTimeout(60000);           // a piece may still have to be made
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("User-Agent", "GlossaPocket");
            if (range != null) c.setRequestProperty("Range", range);
            int code = c.getResponseCode();
            if (code != 200 && code != 206) { head(o, code == 416 ? 416 : 404, "text/plain", 0, ""); return; }
            String part = c.getHeaderField("Content-Range");
            long n = c.getContentLengthLong();
            head(o, code, kind, n, "Accept-Ranges: bytes\r\n" + (part == null ? "" : "Content-Range: " + part.replaceAll("[\\r\\n]", "") + "\r\n"));
            if (body) try (InputStream in = c.getInputStream()) { copy(in, o, n); }
        } finally { c.disconnect(); }
    }

    private static String text(String address) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        try {
            c.setConnectTimeout(15000); c.setReadTimeout(60000);
            if (c.getResponseCode() != 200) throw new java.io.FileNotFoundException(String.valueOf(c.getResponseCode()));
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) { copy(in, b, -1); }
            return b.toString("UTF-8");
        } finally { c.disconnect(); }
    }
}
