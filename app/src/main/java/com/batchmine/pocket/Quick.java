package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.batchmine.pocket.core.Lang;
import com.batchmine.pocket.core.WhichLang;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Looking up a word from any app (25 Dec 2026): the tile in the quick settings, or "Look up in Glossa" on selected text, opens a small sheet over whatever is on the screen. */
public final class Quick extends Activity {
    /** The tile. */
    public static final class Tile extends android.service.quicksettings.TileService {
        @Override public void onStartListening() {
            android.service.quicksettings.Tile t = getQsTile();
            if (t == null) return;
            t.setState(android.service.quicksettings.Tile.STATE_INACTIVE);                       // (it switches nothing on)
            if (Build.VERSION.SDK_INT >= 29) t.setSubtitle(Lang.name(App.get().lang()));
            t.updateTile();
        }

        @Override public void onClick() { if (isLocked()) unlockAndRun(this::go); else go(); }

        @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
        private void go() {
            Intent i = new Intent(this, Quick.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(android.app.PendingIntent.getActivity(this, 7201, i, android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT));
            else startActivityAndCollapse(i);
        }
    }

    private static final Pattern WORD = Pattern.compile("[\\p{L}][\\p{L}\\p{M}'’-]*");

    private String lang;
    private EditText in;
    private Flow words;
    private Dialog d;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        App app = App.get();
        lang = app.lang();
        String taken = taken(getIntent());
        if (taken != null && elsewhere(taken)) { finish(); return; }
        List<String> ls = Langs.mine();
        if (taken != null) {
            String g = WhichLang.of(taken, ls, lang);
            if (!g.isEmpty()) lang = g;
            if (ls.size() < 2 && one(taken)) { straight(taken); return; }                           // one word, one language: its card at once
        }
        LinearLayout l = Ui.col(this);
        l.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 20));
        if (ls.size() > 1) {
            String[] names = new String[ls.size()];
            for (int k = 0; k < names.length; k++) names[k] = Lang.name(ls.get(k));
            Ui.add(l, Kit.chips(this, names, Math.max(0, ls.indexOf(lang)), k -> lang = ls.get(k)), 10);     // (only for this look-up: the app stays in its language)
        }
        in = Ui.input(this, "", "A word or a sentence");
        in.setContentDescription("A word or a sentence");
        in.setSingleLine(true);
        in.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        in.setOnEditorActionListener((v, id, e) -> { look(); return true; });
        Ui.add(l, in, 10);
        LinearLayout row = Ui.row(this);
        row.addView(Kit.textButton(this, "Paste", "Look up what you copied", false, v -> paste()), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f);
        p.leftMargin = Ui.dp(this, 8);
        row.addView(Kit.textButton(this, "Look up", "Look up", true, v -> look()), p);
        Ui.add(l, row, 10);
        words = new Flow(this, 8);
        words.setPadding(0, Ui.dp(this, 12), 0, 0);
        l.addView(words);
        d = Ui.sheet(this, "Look up a word", Ui.scroll(this, l), false);
        d.setOnDismissListener(x -> { finish(); overridePendingTransition(0, 0); });
        if (taken != null) { in.setText(taken); look(); return; }
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        in.requestFocus();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); recreate(); }

    /** The text selected in the other app, or null (opened from the tile). */
    private static String taken(Intent i) {
        CharSequence t = i != null && Intent.ACTION_PROCESS_TEXT.equals(i.getAction()) ? i.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) : null;
        String s = t == null ? "" : t.toString().trim();
        return s.isEmpty() ? null : s.length() > 2000 ? s : s.replaceAll("\\s+", " ");
    }

    /** A link or a long text is for the app itself: it saves the page, or opens the text like a book. */
    private boolean elsewhere(String t) {
        if (t.length() <= 2000 && com.batchmine.pocket.core.Article.link(t) == null) return false;
        startActivity(new Intent(this, MainActivity.class).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }

    private static boolean one(String s) { return !s.contains(" ") && !com.batchmine.pocket.core.Ja.isJa(s); }

    private void straight(String s) {
        WordSheet.show(this, lang, s.replaceAll("^[^\\p{L}]+|[^\\p{L}\\p{M}]+$", ""), null, null, () -> { finish(); overridePendingTransition(0, 0); });
    }

    @Override protected void onDestroy() { if (d != null) { d.setOnDismissListener(null); Ui.dismiss(d); } super.onDestroy(); }

    private void paste() {
        ClipData c = ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).getPrimaryClip();
        CharSequence t = c == null || c.getItemCount() == 0 ? null : c.getItemAt(0).coerceToText(this);
        String s = t == null ? "" : t.toString().trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) { Ui.toast(this, "Nothing is copied"); return; }
        in.setText(s.length() > 600 ? s.substring(0, 600) : s);
        in.setSelection(in.length());
        look();
    }

    /** One word: its card. A sentence: its words to tap. */
    private void look() {
        String s = in.getText().toString().trim().replaceAll("\\s+", " ");
        words.removeAllViews();
        if (s.isEmpty()) return;
        ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(in.getWindowToken(), 0);
        if (com.batchmine.pocket.core.Ja.isJa(s) || !s.contains(" ")) { card(s, s); return; }
        Matcher m = WORD.matcher(s);
        while (m.find()) {
            String w = m.group().replaceAll("['’-]+$", "");
            TextView t = Ui.text(this, w, 18, Ui.TEXT);
            t.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
            t.setBackground(Ui.press(Ui.mix(Ui.BG, Ui.TEXT, 0.10f), 0, Ui.dp(this, 99)));
            t.setOnClickListener(v -> card(w, s));
            words.addView(t);
        }
        if (words.getChildCount() == 0) Ui.toast(this, "No words in that");
    }

    private void card(String w, String sentence) {
        Cards.Request r = null;
        if (sentence.contains(" ")) { r = new Cards.Request(); r.lang = lang; r.kind = "text"; r.sentence = sentence; r.title = "looked up"; }
        WordSheet.show(this, lang, w, r, null);
    }

    /** Puts the tile into the quick settings (Android 13 and later ask you), or says how. */
    static void add(Activity a) {
        if (Build.VERSION.SDK_INT >= 33) try {
            android.app.StatusBarManager m = a.getSystemService(android.app.StatusBarManager.class);
            m.requestAddTileService(new ComponentName(a, Tile.class), a.getString(R.string.tile_look), Icon.createWithResource(a, R.drawable.ic_mn_search), a.getMainExecutor(), r -> {
                if (r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED) Ui.toast(a, "The tile is there already: pull down from the top of the screen twice");
                else if (r == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED) Ui.toast(a, "Added: pull down from the top of the screen twice");
                else if (r >= android.app.StatusBarManager.TILE_ADD_REQUEST_ERROR_MISMATCHED_PACKAGE) how(a);
            });
            return;
        } catch (RuntimeException ignored) { }
        how(a);
    }

    private static void how(Context c) {
        Ui.alert(c, "Look up from any app", "Pull down from the top of the screen twice, tap the pencil (Edit), and drag the tile “" + c.getString(R.string.tile_look) + "” up to the others. A tap on it opens a small look-up over any app.");
    }
}
