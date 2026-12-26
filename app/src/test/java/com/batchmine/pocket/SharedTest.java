package com.batchmine.pocket;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.content.Intent;
import android.content.pm.ShortcutManager;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.batchmine.pocket.core.Book;
import com.batchmine.pocket.core.PcLink;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/** What other apps hand over: links, long texts, files; the PC's code; the shortcuts of the icon. */
@RunWith(RobolectricTestRunner.class)
public class SharedTest {
    @Before public void setUp() {
        App.get().prefs().edit().clear().putString("lang", "it").commit();
        File[] fs = App.get().dir("books").listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    private static MainActivity start(Intent i) { MainActivity a = Robolectric.buildActivity(MainActivity.class, i).setup().get(); ShadowLooper.idleMainLooper(); return a; }

    private static Intent waitForReader(MainActivity a) throws Exception {
        Intent n = null;
        for (int i = 0; i < 100 && n == null; i++) { Thread.sleep(50); ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS); n = Shadows.shadowOf(a).getNextStartedActivity(); }
        assertNotNull("the reader opens", n);
        assertEquals(Reader.class.getName(), n.getComponent().getClassName());
        return n;
    }

    private static Book book(Intent reader) throws Exception { return Book.read(new File(App.get().dir("books"), reader.getStringExtra("id") + ".json")); }

    private static Intent send(String text) { return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text); }

    @Test public void aSharedPageIsReadLikeABook() throws Exception {
        String page = "<html lang=it><head><title>Il mare</title></head><body><nav><a href=/>Home</a></nav><article><h1>Il mare</h1><p>" + "Il mare era calmo e la barca andava piano verso il porto. ".repeat(4) + "</p></article></body></html>";
        try (ServerSocket s = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))) {
            Thread t = new Thread(() -> {
                try {
                    for (int n = 0; n < 2; n++) try (Socket k = s.accept(); OutputStream o = k.getOutputStream()) {
                        k.getInputStream().read(new byte[4096]);
                        String head = n == 0 ? "HTTP/1.1 302 Found\r\nLocation: /pagina\r\nContent-Length: 0\r\nConnection: close\r\n\r\n" : "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nConnection: close\r\n\r\n" + page;
                        o.write(head.getBytes(StandardCharsets.UTF_8));
                    }
                } catch (java.io.IOException ignored) { }
            });
            t.start();
            String url = "http://127.0.0.1:" + s.getLocalPort() + "/a";
            MainActivity a = start(send("Il mare\n" + url));
            Book b = book(waitForReader(a));
            assertEquals("Il mare", b.title);
            assertEquals(url, b.source);
            assertEquals(1, b.chapters.get(0).paras.size());
            t.join(2000);
            Intent again = send(url);
            MainActivity a2 = start(again);                                      // the server is gone: the page is on the phone
            assertEquals(b.id, waitForReader(a2).getStringExtra("id"));
        }
    }

    @Test public void aLongTextIsReadLikeABookToo() throws Exception {
        Book b = book(waitForReader(start(send("Il titolo\n\n" + "Una frase del testo che qualcuno ha scelto. ".repeat(60) + "\n\nLa fine."))));
        assertEquals("Il titolo", b.title);
        assertEquals("it", b.lang);
        assertTrue(b.paraCount() >= 2);
    }

    @Test public void aFileOpenedWithTheAppBecomesABook() throws Exception {
        Uri u = Uri.parse("content://mail/att/storia.txt");
        Shadows.shadowOf(App.get().getContentResolver()).registerInputStreamSupplier(u, () -> new ByteArrayInputStream("Capitolo 1\n\nC'era una volta.".getBytes(StandardCharsets.UTF_8)));
        Book b = book(waitForReader(start(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "text/plain"))));
        assertEquals("storia", b.title);
    }

    @Test public void onlyContentOfOtherAppsIsOpenedNotFilesByPath() throws Exception {
        File f = new File(App.get().getFilesDir(), "x.txt");
        java.nio.file.Files.write(f.toPath(), "Capitolo 1\n\nC'era una volta.".getBytes(StandardCharsets.UTF_8));      // a readable one: only the rule keeps it out
        MainActivity a = start(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(f), "text/plain"));
        Thread.sleep(200);
        ShadowLooper.idleMainLooper();
        assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    }

    @Test public void theCodeOfThePcIsRead() throws Exception {
        String link = "http://192.168.1.20:8780/?t=Zk3xYw9_abcDEF-0123456789";
        BitMatrix m = new QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, 300, 300);
        int w = 900, h = 700;
        int[] light = new int[w * h], dark = new int[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            boolean in = x >= 350 && x < 650 && y >= 200 && y < 500 && m.get(x - 350, y - 200);
            light[y * w + x] = in ? 0xFF202020 : 0xFFE8E8E8;
            dark[y * w + x] = in ? 0xFFE8E8E8 : 0xFF202020;
        }
        assertEquals(link, Scan.code(light, w, h));
        assertEquals("light on dark too", link, Scan.code(dark, w, h));
        assertEquals("http://192.168.1.20:8780", PcLink.parse(Scan.code(light, w, h)).base);
        assertNull(Scan.code(new int[w * h], w, h));
    }

    @Test public void theIconHasFourShortcutsAndContinueKnowsTheLastThing() throws Exception {
        start(new Intent());
        assertEquals(4, App.get().getSystemService(ShortcutManager.class).getDynamicShortcuts().size());
        assertEquals("", Shortcuts.last());
        Book b = Book.fromText("Uno.\n\nDue.", "Libro");
        b.id = "ph1"; b.lang = "it";
        b.write(new File(App.get().dir("books"), "ph1.json"));
        App.get().prefs().edit().putLong("rt_ph1", 1700000000000L).putLong("vpost_gone.mp4", 1800000000000L).commit();
        assertEquals("a video that is not there any more does not count", "b:ph1", Shortcuts.last());
        assertEquals("ph1", waitForReader(start(new Intent().putExtra("open", "go"))).getStringExtra("id"));
    }

    private static TextView says(View v, String part) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(part)) return (TextView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { TextView x = says(((ViewGroup) v).getChildAt(i), part); if (x != null) return x; }
        return null;
    }

    @Test public void aVideoLinkStillGoesToThePc() {
        App.get().prefs().edit().putString("pc_link", "http://127.0.0.1:9/?t=x").commit();
        start(send("https://youtu.be/abc"));
        Dialog d = ShadowDialog.getLatestDialog();
        assertNotNull(says(d.getWindow().getDecorView(), "Get this video?"));
    }
}
