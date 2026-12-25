package com.batchmine.pocket.core;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Unpacks a zip that holds links between its files (25 Dec 2026): Java's own reader leaves out which of them are links. */
public final class Unpack {
    private Unpack() { }

    /** The names of the entries that are symbolic links, from the zip's list of contents. */
    static Set<String> links(File zip) throws IOException {
        Set<String> out = new HashSet<>();
        try (RandomAccessFile r = new RandomAccessFile(zip, "r")) {
            int tail = (int) Math.min(r.length(), 66000);
            byte[] b = new byte[tail];
            r.seek(r.length() - tail);
            r.readFully(b);
            int at = -1;
            for (int k = tail - 22; k >= 0 && at < 0; k--) if (b[k] == 'P' && b[k + 1] == 'K' && b[k + 2] == 5 && b[k + 3] == 6) at = k;
            if (at < 0) throw new IOException("not a zip file");
            int n = num(b, at + 10, 2), size = num(b, at + 12, 4), from = num(b, at + 16, 4);
            byte[] c = new byte[size];
            r.seek(from & 0xFFFFFFFFL);
            r.readFully(c);
            for (int k = 0, p = 0; k < n && p + 46 <= size; k++) {
                int len = num(c, p + 28, 2), mode = num(c, p + 40, 2);
                if ((mode & 0xF000) == 0xA000) out.add(new String(c, p + 46, len, StandardCharsets.UTF_8));
                p += 46 + len + num(c, p + 30, 2) + num(c, p + 32, 2);
            }
        }
        return out;
    }

    private static int num(byte[] b, int at, int bytes) { int v = 0; for (int k = bytes - 1; k >= 0; k--) v = v << 8 | b[at + k] & 0xFF; return v; }

    public static void to(File zip, File dir) throws IOException {
        Set<String> links = links(zip);
        Path root = dir.toPath().toAbsolutePath().normalize();
        try (ZipFile z = new ZipFile(zip)) {
            for (Enumeration<? extends ZipEntry> es = z.entries(); es.hasMoreElements(); ) {
                ZipEntry e = es.nextElement();
                Path to = root.resolve(e.getName()).normalize();
                if (!to.startsWith(root)) throw new IOException("a name in the zip leads out of its folder");
                if (e.isDirectory()) { Files.createDirectories(to); continue; }
                Files.createDirectories(to.getParent());
                try (InputStream in = z.getInputStream(e)) {
                    if (!links.contains(e.getName())) { Files.copy(in, to, StandardCopyOption.REPLACE_EXISTING); continue; }
                    byte[] b = new byte[4096];
                    int n = 0;
                    for (int k; n < b.length && (k = in.read(b, n, b.length - n)) > 0; ) n += k;
                    String target = new String(b, 0, n, StandardCharsets.UTF_8);
                    if (target.startsWith("/") || !to.getParent().resolve(target).normalize().startsWith(root)) throw new IOException("a link in the zip leads out of its folder");
                    Files.deleteIfExists(to);
                    Files.createSymbolicLink(to, to.getFileSystem().getPath(target));
                }
            }
        }
    }
}
