package com.batchmine.pocket;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Glossa on the PC, as far as a test needs it: answers each request with what ANSWER says and remembers what was asked. */
final class FakePc implements Closeable {
    interface Answer { /** The body for PATH (with its ?query, decoded); null = 404. */ byte[] of(String path, String body) throws Exception; }

    final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private final ServerSocket ss;
    private final Thread door;

    FakePc(Answer answer) throws IOException {
        ss = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        door = new Thread(() -> {
            while (!ss.isClosed()) {
                Socket s;
                try { s = ss.accept(); } catch (IOException e) { return; }
                new Thread(() -> { try (Socket c = s) { serve(c, answer); } catch (Exception ignored) { } }).start();
            }
        });
        door.start();
    }

    String link() { return "http://127.0.0.1:" + ss.getLocalPort() + "/?t=token"; }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (int c; (c = in.read()) >= 0 && c != '\n'; ) if (c != '\r') o.write(c);
        return o.toString("UTF-8");
    }

    private void serve(Socket s, Answer answer) throws Exception {
        InputStream in = new java.io.BufferedInputStream(s.getInputStream());
        String path = URLDecoder.decode(line(in).split(" ")[1], "UTF-8");
        int len = 0;
        for (String h; !(h = line(in)).isEmpty(); ) if (h.toLowerCase().startsWith("content-length:")) len = Integer.parseInt(h.substring(15).trim());
        byte[] b = new byte[len];
        for (int at = 0, n; at < len && (n = in.read(b, at, len - at)) > 0; ) at += n;
        String body = new String(b, StandardCharsets.UTF_8);
        asked.add(path + (body.isEmpty() ? "" : " " + body));
        byte[] out = answer.of(path, body);
        String head = "HTTP/1.1 " + (out == null ? "404 Not Found" : "200 OK") + "\r\nContent-Length: " + (out == null ? 0 : out.length) + "\r\nConnection: close\r\n\r\n";
        s.getOutputStream().write(head.getBytes(StandardCharsets.UTF_8));
        if (out != null) s.getOutputStream().write(out);
        s.getOutputStream().flush();
    }

    /** Off, and nobody gets in any more once this returns: the thread at the door could still let one in after ss.close(). */
    @Override public void close() throws IOException {
        ss.close();
        try { door.join(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    static byte[] text(String s) { return s.getBytes(StandardCharsets.UTF_8); }
}
