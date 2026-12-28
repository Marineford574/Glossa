package com.batchmine.pocket;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

import com.batchmine.pocket.core.Json;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A folder of videos or books chosen with the system's folder picker, with all its subfolders. The files are listed (nothing is copied here:
 * the caller links videos and reads books); the folders you added are remembered ("folders" in the preferences) so "Look for new files"
 * can go through them again.
 */
final class Folders {
    private Folders() { }

    static final class Item {
        Uri uri;
        String name, mime;
        long size;
        String[] rel;          // the folders between the chosen one and the file
    }

    static final class Result {
        String rootName = "";
        final List<Item> files = new ArrayList<>();
        boolean cut;           // too many files: the list was stopped
        int max = MAX_FILES;
    }

    static final int MAX_FILES = 3000, MAX_DEPTH = 8;

    static Result walk(Context c, Uri tree) { return walk(c, tree, MAX_FILES); }

    static Result walk(Context c, Uri tree, int max) {
        Result r = new Result();
        r.max = max;
        ContentResolver cr = c.getContentResolver();
        String rootId = DocumentsContract.getTreeDocumentId(tree);
        r.rootName = name(c, tree);
        walk(cr, tree, rootId, new ArrayList<>(), r, 0);
        return r;
    }

    /** The name of a chosen folder. */
    static String name(Context c, Uri tree) {
        String rootId = DocumentsContract.getTreeDocumentId(tree), n = "";
        try (Cursor q = c.getContentResolver().query(DocumentsContract.buildDocumentUriUsingTree(tree, rootId), new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst()) n = q.getString(0);
        } catch (RuntimeException ignored) { /* the end of its address then */ }
        if (n == null || n.isEmpty()) n = rootId.replaceAll("^.*[:/]", "");
        return n.isEmpty() ? "Folder" : n;
    }

    private static void walk(ContentResolver cr, Uri tree, String id, List<String> rel, Result r, int depth) {
        if (depth > MAX_DEPTH || r.files.size() >= r.max) { if (r.files.size() >= r.max) r.cut = true; return; }
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id);
        List<String[]> dirs = new ArrayList<>();
        List<Item> here = new ArrayList<>();
        try (Cursor q = cr.query(kids, new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE}, null, null, null)) {
            if (q == null) return;
            while (q.moveToNext()) {
                String did = q.getString(0), name = q.getString(1), mime = q.getString(2);
                if (name == null || name.startsWith(".")) continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) dirs.add(new String[]{did, name});
                else {
                    Item it = new Item();
                    it.uri = DocumentsContract.buildDocumentUriUsingTree(tree, did);
                    it.size = q.getColumnCount() > 3 && !q.isNull(3) ? q.getLong(3) : 0;
                    it.name = name; it.mime = mime == null ? "" : mime; it.rel = rel.toArray(new String[0]);
                    here.add(it);
                }
            }
        } catch (RuntimeException e) { return; }
        here.sort((a, b) -> naturalCompare(a.name, b.name));
        r.files.addAll(here);
        dirs.sort((a, b) -> naturalCompare(a[1], b[1]));
        for (String[] d : dirs) {
            rel.add(d[1]);
            walk(cr, tree, d[0], rel, r, depth + 1);
            rel.remove(rel.size() - 1);
        }
    }

    /** "Ep 2" before "Ep 10". */
    static int naturalCompare(String a, String b) {
        java.util.regex.Matcher x = java.util.regex.Pattern.compile("\\d+|\\D+").matcher(a.toLowerCase()), y = java.util.regex.Pattern.compile("\\d+|\\D+").matcher(b.toLowerCase());
        while (x.find() && y.find()) {
            String p = x.group(), q = y.group();
            int c = Character.isDigit(p.charAt(0)) && Character.isDigit(q.charAt(0)) ? Long.compare(Long.parseLong(p.length() > 17 ? p.substring(0, 17) : p), Long.parseLong(q.length() > 17 ? q.substring(0, 17) : q)) : p.compareTo(q);
            if (c != 0) return c;
        }
        return a.compareToIgnoreCase(b);
    }

    // ---- the folders you added
    static List<String[]> saved(Context c) {          // [uri, kind ("video" | "book"), name]
        List<String[]> out = new ArrayList<>();
        try {
            for (Object o : Json.arr(Json.parse(c.getSharedPreferences("pocket", Context.MODE_PRIVATE).getString("folders", "[]")))) {
                List<Object> l = Json.arr(o);
                if (l.size() >= 3) out.add(new String[]{String.valueOf(l.get(0)), String.valueOf(l.get(1)), String.valueOf(l.get(2))});
            }
        } catch (RuntimeException ignored) { /* none */ }
        return out;
    }

    static void remember(Context c, Uri tree, String kind, String name) {
        List<String[]> s = saved(c);
        for (String[] x : s) if (x[0].equals(tree.toString()) && x[1].equals(kind)) return;
        s.add(new String[]{tree.toString(), kind, name});
        List<Object> arr = new ArrayList<>();
        for (String[] x : s) arr.add(new ArrayList<Object>(java.util.Arrays.asList((Object[]) x)));
        c.getSharedPreferences("pocket", Context.MODE_PRIVATE).edit().putString("folders", Json.write(arr)).apply();
    }

    static void forget(Context c, String uri, String kind) {
        List<Object> arr = new ArrayList<>();
        for (String[] x : saved(c)) if (!(x[0].equals(uri) && x[1].equals(kind))) arr.add(new ArrayList<Object>(java.util.Arrays.asList((Object[]) x)));
        c.getSharedPreferences("pocket", Context.MODE_PRIVATE).edit().putString("folders", Json.write(arr)).apply();
    }

    /** Files of a book folder or video folder already taken in (by document address), so a second look adds only the new ones. */
    static Set<String> seen(Context c, String kind) {
        Set<String> s = new LinkedHashSet<>();
        try { for (Object o : Json.arr(Json.parse(c.getSharedPreferences("pocket", Context.MODE_PRIVATE).getString("seen_" + kind, "[]")))) s.add(String.valueOf(o)); } catch (RuntimeException ignored) { /* none */ }
        return s;
    }

    static void markSeen(Context c, String kind, Set<String> s) {
        c.getSharedPreferences("pocket", Context.MODE_PRIVATE).edit().putString("seen_" + kind, Json.write(new ArrayList<Object>(s))).apply();
    }
}
