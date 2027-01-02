package com.batchmine.pocket;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Building the screens in code (no layout files): colours, sizes and the few kinds of views every screen uses. */
public final class Ui {
    private Ui() { }

    /** The colours of the screens: the theme picked on the PC (Glossa → Look and window), or one picked here. Set by load(). */
    public static int BG = 0xFF0F1014, CARD = 0xFF181A20, CARD2 = 0xFF22252E, TEXT = 0xFFF2F3F5, DIM = 0xFFA3A7B3,
            ACCENT = 0xFF5B9CF0, ON_ACC = 0xFF0F1014, LINE = 0xFF2A2C33;
    public static final int BAD = 0xFFE5534B, GOOD = 0xFF33D17A;
    /** Green that is seen on the page of a light theme as well. */
    static int good() { return android.graphics.Color.luminance(BG) > 0.4f ? 0xFF1A7F43 : GOOD; }
    public static boolean LIGHT = false;

    /** id, name, background, surface, card, text, dim text, accent, text on the accent, light (1/0), group, its dark variant ("" = none):
     *  the same themes as the PC (mine_gui_look.js), language and seasonal ones too. */
    public static final String[][] THEMES = {
            {"midnight", "Midnight", "#0f1014", "#181a20", "#22252e", "#f2f3f5", "#a3a7b3", "#5b9cf0", "#0f1014", "0", "calm", ""},
            {"daylight", "Daylight", "#f5f6f8", "#ffffff", "#eceef2", "#16181d", "#575c69", "#2563d9", "#ffffff", "1", "calm", "daylight-dark"},
            {"paper", "Paper", "#f3ead6", "#fbf5e7", "#eadcbd", "#3a2e21", "#6a5843", "#a8501a", "#fff8ee", "1", "calm", "paper-dark"},
            {"arctic", "Arctic", "#2e3440", "#353c4a", "#3f4757", "#eceff4", "#b3bccc", "#88c0d0", "#1f242d", "0", "calm", ""},
            {"forest", "Forest", "#0e1915", "#14231d", "#1c3029", "#e7f1ec", "#9db3a8", "#4cc38a", "#0b1511", "0", "calm", ""},
            {"oled", "Pure black", "#000000", "#0c0c0e", "#18181c", "#ffffff", "#a0a0aa", "#a78bfa", "#0c0a14", "0", "calm", ""},
            {"mocha", "Mocha", "#1a1512", "#231c18", "#30261f", "#f3ebe3", "#b9a898", "#e0b07a", "#1c130b", "0", "calm", ""},
            {"mist", "Mist", "#e9eef3", "#f7f9fb", "#d9e1ea", "#1b2430", "#52606f", "#3d7a9c", "#ffffff", "1", "calm", "mist-dark"},
            {"synthwave", "Synthwave", "#130a22", "#1c1033", "#2a1748", "#fbefff", "#c3aedd", "#ff4fd8", "#1a0820", "0", "bold", ""},
            {"ember", "Ember", "#1a0f0b", "#25150f", "#361f16", "#fff1e8", "#d1ad9b", "#ff7a3d", "#1c0d06", "0", "bold", ""},
            {"aurora", "Aurora", "#061a24", "#0b2532", "#123341", "#e6f8fb", "#a0c6cf", "#2ee6c5", "#03140f", "0", "bold", ""},
            {"sakura", "Sakura", "#fff4f6", "#ffffff", "#fbe3ea", "#2b1820", "#6f5260", "#d63b73", "#ffffff", "1", "bold", "sakura-dark"},
            {"matcha", "Matcha", "#eef2e4", "#f8faf2", "#dde5cb", "#1f2a17", "#55623f", "#4f7a28", "#ffffff", "1", "bold", "matcha-dark"},
            {"arcade", "Arcade", "#0b0f0b", "#111811", "#1a251a", "#d9ffd4", "#8fbf88", "#39ff6a", "#031006", "0", "bold", ""},
            {"cosmic", "Cosmic", "#0a0e24", "#111735", "#1b2349", "#f1f0ff", "#a9add6", "#ffc94d", "#1a1203", "0", "bold", ""},
            {"tropic", "Tropic", "#06211f", "#0b2e2b", "#123f3a", "#effbf6", "#a3cdc3", "#ff6f61", "#210806", "0", "bold", ""},
            {"lang-de", "Bauhaus", "#eeeeeb", "#f9f9f8", "#e4e4e2", "#1a1a1a", "#575757", "#d02c26", "#ffffff", "1", "lang", "lang-de-dark"},
            {"lang-fr", "Lavande", "#f6f3fa", "#fcfbfd", "#ede9f1", "#241f33", "#615c6d", "#6b4fc0", "#ffffff", "1", "lang", "lang-fr-dark"},
            {"lang-it", "Toscana", "#f6e8d6", "#fcf7f1", "#eddfcd", "#2e2219", "#685b50", "#b2482a", "#ffffff", "1", "lang", "lang-it-dark"},
            {"lang-es", "Azafrán", "#fdf2dc", "#fefbf3", "#f4e8d3", "#2b1a12", "#68594d", "#a35f00", "#ffffff", "1", "lang", "lang-es-dark"},
            {"lang-la", "Pompeii", "#f1e3d8", "#faf6f2", "#e8dacf", "#2a1d18", "#645650", "#8e2620", "#ffffff", "1", "lang", "lang-la-dark"},
            {"lang-grc", "Aegean", "#ecf3fb", "#f9fbfe", "#e2eaf2", "#14233a", "#535f72", "#1d5fae", "#ffffff", "1", "lang", "lang-grc-dark"},
            {"lang-ru", "Gzhel", "#f2f4fc", "#fbfbfe", "#e8eaf3", "#151b33", "#555a6d", "#2340a8", "#ffffff", "1", "lang", "lang-ru-dark"},
            {"lang-ja", "Washi", "#f6f2e9", "#fcfbf8", "#ece8e0", "#1d1b18", "#5c5955", "#c8382a", "#ffffff", "1", "lang", "lang-ja-dark"},
            {"lang-hr", "Adriatic", "#e6f3f3", "#f7fbfb", "#dceaea", "#0f2a30", "#4d6469", "#0e7686", "#ffffff", "1", "lang", "lang-hr-dark"},
            {"lang-en", "Library", "#ecefe6", "#f9faf7", "#e3e6dd", "#1a231f", "#575e59", "#1f5c46", "#ffffff", "1", "lang", "lang-en-dark"},
            {"christmas", "Christmas", "#f7f3ec", "#fffdf9", "#efe6d8", "#2a1a17", "#6b5650", "#b3202f", "#ffffff", "1", "season", "christmas-dark"},
            {"dark", "Classic dark", "#0f0f11", "#1a1a1e", "#26262b", "#e7e7ea", "#9a9aa3", "#3d7bd6", "#ffffff", "0", "classic", ""},
            {"black", "Classic OLED", "#000000", "#121214", "#1e1e22", "#e7e7ea", "#9a9aa3", "#3d7bd6", "#ffffff", "0", "classic", ""},
            {"dim", "Classic dim", "#1c1c1f", "#26262b", "#303036", "#e7e7ea", "#9a9aa3", "#3d7bd6", "#ffffff", "0", "classic", ""},
            {"light", "Classic light", "#fbfbfc", "#ffffff", "#ececef", "#1e1f24", "#5d5f66", "#2f6fcb", "#ffffff", "1", "classic", "dark"},
            {"lang-de-dark", "Bauhaus night", "#141414", "#1e1e1e", "#282827", "#f2efe8", "#a7a5a0", "#f2c230", "#101010", "0", "variant", ""},
            {"lang-fr-dark", "Lavande nuit", "#15122a", "#1f1c33", "#29253d", "#eeeaf8", "#a4a1b2", "#b49cff", "#110e22", "0", "variant", ""},
            {"lang-it-dark", "Toscana notte", "#17170d", "#212116", "#2b2a20", "#f3ece0", "#a8a498", "#e3804f", "#12120a", "0", "variant", ""},
            {"lang-es-dark", "Azafrán noche", "#1d0f13", "#27191c", "#312326", "#f8ece6", "#aea19e", "#f0b429", "#170c0f", "0", "variant", ""},
            {"lang-la-dark", "Vesuvius", "#170e0d", "#211816", "#2b2220", "#f2e8df", "#a89e98", "#d6a648", "#120b0a", "0", "variant", ""},
            {"lang-grc-dark", "Black-figure", "#120f0d", "#1c1916", "#262320", "#f3e9dc", "#a69f96", "#d9773a", "#0e0c0a", "0", "variant", ""},
            {"lang-ru-dark", "Khokhloma", "#0f0b09", "#191513", "#241f1c", "#f6ece0", "#a7a097", "#e2a62a", "#0c0907", "0", "variant", ""},
            {"lang-ja-dark", "Sumi", "#111112", "#1b1b1c", "#252525", "#efece6", "#a4a29e", "#e5553f", "#ffffff", "0", "variant", ""},
            {"lang-hr-dark", "Adriatic night", "#061a1e", "#102428", "#1a2e31", "#e4f4f6", "#99aaad", "#3cc7d6", "#051518", "0", "variant", ""},
            {"lang-en-dark", "Library night", "#0f1613", "#19201d", "#232a26", "#ebefe9", "#a0a5a0", "#c9a54a", "#0c120f", "0", "variant", ""},
            {"daylight-dark", "Dusk", "#15171d", "#1f2127", "#292b30", "#eef0f4", "#a4a6ab", "#6a9ef2", "#111217", "0", "variant", ""},
            {"paper-dark", "Lamplight", "#1c1812", "#25211b", "#2f2a23", "#efe4cf", "#a79f8f", "#d98a4a", "#16130e", "0", "variant", ""},
            {"mist-dark", "Fog", "#141a20", "#1d2329", "#272d33", "#e3eaf0", "#9da3a9", "#6fa9c9", "#10151a", "0", "variant", ""},
            {"sakura-dark", "Yozakura", "#1b1116", "#251b20", "#2f242a", "#fbe9ef", "#afa0a5", "#f06a9b", "#160e12", "0", "variant", ""},
            {"matcha-dark", "Matcha night", "#12160d", "#1c2016", "#252a20", "#e9efdc", "#a0a596", "#8fbf55", "#0e120a", "0", "variant", ""},
            {"christmas-dark", "Christmas Eve", "#0c1712", "#13241c", "#1b3127", "#f4efe4", "#b5ad9a", "#e3b34c", "#1a1205", "0", "variant", ""}};

    /** The accent colours that can be put over any theme (the same as on the PC); "" = the theme's own. */
    public static final String[][] ACCENTS = {{"Theme colour", ""}, {"Blue", "#4f8ff7"}, {"Sky", "#38bdf8"}, {"Indigo", "#6d7cff"}, {"Violet", "#9b7bff"}, {"Purple", "#c06cf0"}, {"Magenta", "#e052c8"}, {"Pink", "#f0509a"}, {"Rose", "#f43f5e"}, {"Red", "#e5484d"}, {"Coral", "#ff6b5a"}, {"Orange", "#f97316"}, {"Amber", "#f2a516"}, {"Yellow", "#e8c51a"}, {"Lime", "#84cc16"}, {"Green", "#2fbf71"}, {"Emerald", "#10b981"}, {"Mint", "#3dd6a8"}, {"Teal", "#14b8c4"}, {"Cyan", "#06b6d4"}, {"Slate", "#8b9bb4"}, {"Sand", "#c8a97e"}};

    public static String accentName(String hex) {
        for (String[] a : ACCENTS) if (a[1].equalsIgnoreCase(hex == null ? "" : hex)) return a[0];
        return hex;
    }

    public static String themeName(String id) {
        if ("pc".equals(id) || id == null || id.isEmpty()) return "Same as the PC";
        for (String[] t : THEMES) if (t[0].equals(id)) return t[1];
        return id;
    }

    /** The colours now (to see whether a change of language changes the look). */
    public static String signature() { return BG + "," + CARD + "," + TEXT + "," + ACCENT; }

    /** A theme's row by its id (null: not one of ours). */
    static String[] themeRow(String id) {
        for (String[] t : THEMES) if (t[0].equals(id)) return t;
        return null;
    }

    /** The light theme a dark variant belongs to, or the theme itself. */
    static String themeBase(String id) {
        for (String[] t : THEMES) if (t[11].equals(id) && !t[0].equals(id)) return t[0];
        return id;
    }

    /** Light or dark, as on the PC: "" = as the theme is, "dark" = always its dark variant, "system" = as the phone is set. */
    static String mode(Context c) { return c.getSharedPreferences("pocket", Context.MODE_PRIVATE).getString("dmode", ""); }

    /** The theme painted for ID in MODE ("system": PHONEDARK decides); a theme without a dark variant stays as it is. */
    static String shown(String id, String mode, boolean phoneDark) {
        if (mode.isEmpty() || themeRow(id) == null) return id;
        String base = themeBase(id), dark = themeRow(base)[11];
        return ("dark".equals(mode) || phoneDark) && !dark.isEmpty() ? dark : base;
    }

    /** The PC's look for the language now, from the last sync ({} = none yet). */
    static java.util.Map<String, Object> pcLook(android.content.SharedPreferences sp) {
        String own = sp.getString("pc_look_" + sp.getString("lang", "it"), "");     // the language's own look on the PC (8 Dec 2026), else the PC's look
        return com.batchmine.pocket.core.Json.obj(com.batchmine.pocket.core.Json.parse(own.isEmpty() ? sp.getString("pc_look", "{}") : own));
    }

    /** The theme on the screen now (its id; "" = colours of the PC that are not one of our themes). */
    public static String NOW = "midnight";

    /** Reads the chosen theme ("pc" = the one picked on the PC, kept from the last sync) and sets the colours. */
    public static void load(Context c) {
        android.content.SharedPreferences sp = c.getSharedPreferences("pocket", Context.MODE_PRIVATE);
        if ("phone".equals(sp.getString("theme", "pc"))) sp.edit().putString("theme", "pc").putString("dmode", "system").apply();     // "Follow the phone" was a theme; it is now a mode of every theme
        String want = sp.getString("theme", "pc"), mode = sp.getString("dmode", "");
        String[] t = null;
        boolean phoneDark = (c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        if ("pc".equals(want)) {
            java.util.Map<String, Object> l = pcLook(sp), k = com.batchmine.pocket.core.Json.obj(l.get("colors"));
            String th = com.batchmine.pocket.core.Json.str(l.get("theme"), "");
            if (mode.isEmpty() && "system".equals(com.batchmine.pocket.core.Json.str(l.get("dmode"), ""))) mode = "system";      // the PC follows its system: here the phone's
            if (k.isEmpty()) want = phoneDark || mode.isEmpty() ? "midnight" : "daylight";
            else {
                t = new String[]{th, "", s(k, "bg"), s(k, "surface"), s(k, "card"), s(k, "fg"), s(k, "dim"), s(k, "acc"), s(k, "on"), Boolean.TRUE.equals(l.get("light")) ? "1" : "0"};
                String[] own = themeRow(th), to = themeRow(shown(th, mode, phoneDark));
                if (own != null && to != null && own != to) {        // the other half of the PC's theme; an accent picked there stays
                    boolean accent = !own[7].equalsIgnoreCase(t[7]);
                    t = new String[]{to[0], "", to[2], to[3], to[4], to[5], to[6], accent ? t[7] : to[7], accent ? t[8] : to[8], to[9]};
                }
            }
        }
        if (t == null) t = themeRow(shown(want, mode, phoneDark));
        if (t == null) t = THEMES[0];
        NOW = t[0];
        try {
            BG = col(t[2]); CARD = col(t[3]); CARD2 = col(t[4]); TEXT = col(t[5]); DIM = col(t[6]); ACCENT = col(t[7]); ON_ACC = col(t[8]); LIGHT = "1".equals(t[9]);
            LINE = mix(TEXT, BG, 0.86f);
            String a = sp.getString("accent", "");
            if (a.matches("#[0-9a-fA-F]{6}")) {                     // an accent of the phone's own over the theme
                ACCENT = col(a);
                double lum = (0.299 * Color.red(ACCENT) + 0.587 * Color.green(ACCENT) + 0.114 * Color.blue(ACCENT)) / 255;
                ON_ACC = lum > 0.6 ? 0xFF111111 : 0xFFFFFFFF;
            }
        } catch (RuntimeException ignored) { }
    }

    private static String s(java.util.Map<String, Object> k, String n) { return com.batchmine.pocket.core.Json.str(k.get(n), "#000000"); }
    private static int col(String hex) { return Color.parseColor(hex); }

    /** a blended with b (t = share of b) */
    public static int mix(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) * (1 - t) + Color.red(b) * t), Math.round(Color.green(a) * (1 - t) + Color.green(b) * t), Math.round(Color.blue(a) * (1 - t) + Color.blue(b) * t));
    }

    /** The colour for CSS (#rrggbb). */
    public static String hex(int c) { return String.format(java.util.Locale.ROOT, "#%06x", c & 0xFFFFFF); }

    /** The look sent by the PC at a sync: kept; true when it changes what the screens look like now (the screens are built again). */
    public static boolean setPcLook(Context c, java.util.Map<String, Object> look) {
        if (look == null || look.isEmpty()) return false;
        android.content.SharedPreferences sp = c.getSharedPreferences("pocket", Context.MODE_PRIVATE);
        String js = com.batchmine.pocket.core.Json.write(look.get("colors") == null ? look : new java.util.LinkedHashMap<String, Object>() {{ put("colors", look.get("colors")); put("light", look.get("light")); put("theme", look.get("theme")); put("dmode", look.get("dmode")); }});
        String key = "pc_look_" + sp.getString("lang", "it");       // per language: the PC gives each language its own theme / accent when it has one
        if (js.equals(sp.getString(key, ""))) return false;
        sp.edit().putString("pc_look", js).putString(key, js).apply();
        if (!"pc".equals(sp.getString("theme", "pc"))) return false;
        load(c);
        return true;
    }

    /** The bars of the phone (status and navigation) in the colours of the screen. */
    public static void bars(android.app.Activity a) {
        android.view.Window w = a.getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(CARD);
        View d = w.getDecorView();
        int f = d.getSystemUiVisibility() & ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | 0x10);
        if (LIGHT) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (android.os.Build.VERSION.SDK_INT >= 26 ? 0x10 : 0);     // 0x10: light navigation bar
        d.setSystemUiVisibility(f);
        View page = a.findViewById(android.R.id.content);
        if (android.os.Build.VERSION.SDK_INT < 30 || page == null) return;
        page.setBackground(new android.graphics.drawable.ColorDrawable(BG) {      // where the app draws under the bars itself: their colours
            private final android.graphics.Paint p = new android.graphics.Paint();
            @Override public void draw(android.graphics.Canvas k) {
                super.draw(k);
                if (page.getPaddingBottom() == 0) return;
                p.setColor(CARD);
                k.drawRect(0, page.getHeight() - page.getPaddingBottom(), page.getWidth(), page.getHeight(), p);
            }
        });
        edges(page);
    }

    /** Keeps what is in V clear of the phone's bars, the camera and the keyboard. An app built for Android 15 draws under them; before that
     *  Android keeps the window clear itself and tells V that there is nothing to do. */
    public static void edges(View v) {
        if (android.os.Build.VERSION.SDK_INT < 30) return;
        int l = v.getPaddingLeft(), t = v.getPaddingTop(), r = v.getPaddingRight(), b = v.getPaddingBottom();
        v.setOnApplyWindowInsetsListener((x, in) -> {
            android.graphics.Insets i = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
            x.setPadding(l + i.left, t + i.top, r + i.right, b + i.bottom);
            return android.view.WindowInsets.CONSUMED;
        });
        if (v.isAttachedToWindow()) v.requestApplyInsets();
    }

    /** The PC's word colours ("cards" mode): background and underline per state. */
    /** "Underline only": the words keep their coloured line but no coloured background (read from the settings at start and when changed). */
    public static boolean ulOnly;

    public static int stateBg(String s) {
        if (ulOnly) return 0;
        switch (s) {
            case "u": return 0x33F5C211;
            case "e": return 0x33FF9F43;
            case "n": return 0x333584E4;
            case "s": return 0x3300B4C8;
            default: return 0;
        }
    }

    public static int stateLine(String s) {
        switch (s) {
            case "u": return 0xFFF5C211;
            case "e": return 0xFFFF9F43;
            case "y": return 0xFFDC8ADD;
            case "n": return 0xFF78AEED;
            case "c": return 0xBF78AEED;
            case "s": return 0xFF00B4C8;
            case "m": return 0xFF33D17A;
            default: return 0;
        }
    }

    public static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    public static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    // ---------------------------------------------------------------- the PC's fonts (8 Dec 2026): Inter for the app, Oswald for narrow capitals
    private static android.graphics.Typeface inter, interBold, interMedium, interBlack, oswald;
    private static boolean pcFont = true;

    /** Loads the fonts once (res/font, found by name so the code does not depend on R.font). Off in Settings → Look: the phone's own font. */
    static void fonts(Context c) {
        pcFont = c.getSharedPreferences("pocket", Context.MODE_PRIVATE).getBoolean("pc_font", true);
        if (inter != null) return;
        try {
            int id = c.getResources().getIdentifier("inter", "font", c.getPackageName());
            if (id != 0) {
                inter = c.getResources().getFont(id);
                if (android.os.Build.VERSION.SDK_INT >= 28) {
                    interMedium = android.graphics.Typeface.create(inter, 500, false);
                    interBold = android.graphics.Typeface.create(inter, 700, false);
                    interBlack = android.graphics.Typeface.create(inter, 900, false);
                } else { interMedium = inter; interBold = android.graphics.Typeface.create(inter, android.graphics.Typeface.BOLD); interBlack = interBold; }
            }
            int os = c.getResources().getIdentifier("oswald", "font", c.getPackageName());
            if (os != 0) oswald = c.getResources().getFont(os);
        } catch (RuntimeException ignored) { }               // no font: the phone's own
    }

    static android.graphics.Typeface regular() { return pcFont && inter != null ? inter : android.graphics.Typeface.DEFAULT; }
    static android.graphics.Typeface medium() { return pcFont && interMedium != null ? interMedium : android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL); }
    static android.graphics.Typeface bold() { return pcFont && interBold != null ? interBold : android.graphics.Typeface.DEFAULT_BOLD; }
    static android.graphics.Typeface black() { return interBlack != null ? interBlack : android.graphics.Typeface.DEFAULT_BOLD; }
    static android.graphics.Typeface narrow() { return oswald != null ? android.graphics.Typeface.create(oswald, android.graphics.Typeface.BOLD) : android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD); }

    public static TextView text(Context c, CharSequence s, float sp, int color) {
        TextView t = new TextView(c);
        if (inter == null) fonts(c);
        t.setTypeface(regular());
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        return t;
    }

    static final int RB = 14;             // the corners of every button (27 Dec 2026: there were pills, 12 and 8 dp side by side)

    /** One line, cut off with "…". Not setSingleLine: that lays centred words out a million dots wide and scrolls them into view before the first
     *  drawing, and where a phone leaves that scroll out the words are not there (the names over Watch, 26 Dec 2026). */
    static <T extends TextView> T oneLine(T t) { t.setMaxLines(1); t.setEllipsize(android.text.TextUtils.TruncateAt.END); return t; }

    /** A button gives way a little under the finger. */
    static <T extends View> T springy(T v) {
        android.animation.StateListAnimator s = new android.animation.StateListAnimator();
        s.addState(new int[]{android.R.attr.state_pressed}, scale(v, 0.96f, 80));
        s.addState(new int[0], scale(v, 1f, 160));
        v.setStateListAnimator(s);
        return v;
    }

    private static android.animation.Animator scale(View v, float to, int ms) {
        return android.animation.ObjectAnimator.ofPropertyValuesHolder(v, android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, to), android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, to)).setDuration(ms);
    }

    /** A drawable icon tinted with one colour (the bottom bar and the gear use the PC's side-menu drawings). */
    public static android.widget.ImageView icon(Context c, int res, int sizeDp, int color) {
        android.widget.ImageView v = new android.widget.ImageView(c);
        v.setImageResource(res);
        v.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
        v.setColorFilter(color);
        v.setAdjustViewBounds(false);
        v.setMinimumWidth(dp(c, sizeDp)); v.setMinimumHeight(dp(c, sizeDp));
        return v;
    }

    public static TextView title(Context c, CharSequence s) {
        TextView t = text(c, s, 17, TEXT);
        t.setTypeface(Ui.bold());
        t.setPadding(0, dp(c, 14), 0, dp(c, 8));
        return Columns.head(t);
    }

    public static TextView hint(Context c, CharSequence s) {
        TextView t = text(c, s, 13, DIM);
        t.setPadding(0, dp(c, 2), 0, dp(c, 6));
        return t;
    }

    public static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    // ---------------------------------------------------------------- the PC's shapes (mine_gui.css: --radius 12px, --radius-s 8px)
    public static final int R = 16, RS = 12;           // the redesign: 16 dp cards, 12 dp buttons

    /** A shape with a pressed state: COLOR, a little darker / lighter while the finger is on it (like :hover on the PC). */
    public static android.graphics.drawable.Drawable press(int color, int border, float radius) {
        // Material 3 (14 Dec 2026): a ripple of the text colour spreads from the finger over the shape (it was a flat colour change)
        GradientDrawable off = color == CARD && border == 0 ? raised(radius) : color == ACCENT && border == 0 ? shine(radius) : round(color, radius);
        if (border != 0) off.setStroke(Math.max(1, Math.round(radius > 0 ? 2.5f : 1)), border);
        GradientDrawable mask = round(0xFFFFFFFF, radius);
        int ripple = (TEXT & 0x00FFFFFF) | (LIGHT ? 0x1F000000 : 0x29000000);
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(ripple), off, mask);
    }

    // ---------------------------------------------------------------- depth (28 Dec 2026: the user found the app "a bit flat")
    /** A card that stands off the page: lighter at the top than at the foot, with a fine edge that catches the light. */
    static GradientDrawable raised(float radius) {
        int hi = raisedTop(), lo = raisedFoot();
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{hi, lo});
        g.setCornerRadius(radius);
        g.setStroke(2, LIGHT ? mix(lo, TEXT, 0.17f) : mix(hi, TEXT, 0.18f));
        return g;
    }

    /** A button in the theme's colour, a little lighter at the top. */
    private static GradientDrawable shine(float radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{mix(ACCENT, 0xFFFFFFFF, LIGHT ? 0.08f : 0.14f), ACCENT});
        g.setCornerRadius(radius);
        return g;
    }

    /** V throws a soft shadow. What it stands in must not cut it off (setClipChildren). */
    static <T extends View> T lift(T v, float dp) { v.setElevation(dp(v.getContext(), dp)); return v; }

    /** The colour at the top of every page: a hint of the theme's colour; pure black stays black. */
    static int pageTop() {
        if ((BG & 0xFFFFFF) == 0) return BG;
        float[] b = new float[3], a = new float[3];
        Color.colorToHSV(BG, b); Color.colorToHSV(ACCENT, a);
        float apart = Math.abs(b[0] - a[0]);
        if (!LIGHT && b[1] > 0.25f && Math.min(apart, 360 - apart) > 70) {           // red over green would be mud: the page's own colour, brighter
            b[2] = Math.min(1f, b[2] + 0.10f);
            return Color.HSVToColor(b);
        }
        return mix(BG, ACCENT, LIGHT ? 0.10f : 0.13f);
    }

    static android.graphics.drawable.Drawable page() {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{pageTop(), mix(pageTop(), BG, 0.75f), BG, BG});
    }

    /** The phone's own signs in the status bar: dark ones on a light page. */
    static void statusBar(android.app.Activity a, int color, boolean darkSigns) {
        android.view.Window w = a.getWindow();
        w.setStatusBarColor(color);
        View d = w.getDecorView();
        int f = d.getSystemUiVisibility();
        d.setSystemUiVisibility(darkSigns ? f | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : f & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
    }

    // ---------------------------------------------------------------- Material 3 colour roles, made from the theme's colours
    /** The page (surface). */
    public static int surface() { return BG; }
    /** A step above the page: cards, the navigation bar (surface container). */
    public static int container() { return CARD; }
    /** Tonal fills: tonal buttons, the selected chip, the navigation pill (secondary container) and the colour on them. */
    public static int tonal() { fills(); return tonal; }
    public static int onTonal() { return LIGHT ? mix(TEXT, ACCENT, 0.25f) : mix(TEXT, ACCENT, 0.12f); }
    /** What is chosen: the tab, a chip, a view. Clearer than a tonal button, quieter than the page's main button. */
    static int mark() { fills(); return mark; }
    static int onMark() { fills(); return onMark; }

    private static int tonal, mark, onMark;
    private static String fillsOf = "";

    /** How well two colours can be told apart (WCAG): 1 = not at all, 21 = black on white. */
    static double contrast(int a, int b) {
        double x = Color.luminance(a) + 0.05, y = Color.luminance(b) + 0.05;
        return Math.max(x, y) / Math.min(x, y);
    }

    /** The fills are as strong as THIS theme needs (29 Dec 2026): with one fixed share of the accent, the chosen tab could hardly be seen in some
     *  (Christmas Eve with a red accent: 1.2 to 1). They stand off the cards, the lighter of what is under them in a dark theme. */
    private static void fills() {
        String now = signature() + LIGHT;
        if (now.equals(fillsOf)) return;
        int under = raisedTop(), on = onTonal();
        int t = mix(BG, ACCENT, LIGHT ? 0.16f : 0.24f);
        for (float k = LIGHT ? 0.18f : 0.26f; k <= 0.7f && contrast(t, under) < (LIGHT ? 1.35 : 1.45); k += 0.02f) { int n = mix(BG, ACCENT, k); if (contrast(n, on) < 4.5) break; t = n; }
        int m = t;
        for (float k = 0.2f; k <= 1f && contrast(m, under) < 2.1; k += 0.02f) m = mix(BG, ACCENT, k);
        for (float k = 0.05f; k <= 0.6f && contrast(m, under) < 2.1; k += 0.05f) m = mix(ACCENT, TEXT, k);        // (a pale accent on white)
        tonal = t; mark = m;
        onMark = contrast(m, on) >= 4.5 ? on : contrast(m, 0xFFFFFFFF) >= contrast(m, 0xFF101114) ? 0xFFFFFFFF : 0xFF101114;
        fillsOf = now;
    }

    /** A card as light as this theme needs to stand off its page (2 Jan 2027: Christmas Eve's cards were 1.3 to 1 on it, and less at the top). */
    private static int raisedTop() { return LIGHT ? mix(CARD, 0xFFFFFFFF, 0.7f) : off(0.085f, 0.20f, 1.55); }

    private static int raisedFoot() { return LIGHT ? CARD : off(0.03f, 0.15f, 1.38); }

    private static int off(float from, float most, double want) {
        int c = mix(CARD, TEXT, from);
        for (float k = from + 0.01f; k <= most && contrast(c, BG) < want; k += 0.01f) c = mix(CARD, TEXT, k);
        return c;
    }

    /** COLOR for letters on UNDER: with as much of the text's colour in it as it takes to be read. */
    static int legible(int color, int under) {
        int c = color;
        for (float k = 0.1f; k <= 1f && contrast(c, under) < 4.5; k += 0.1f) c = mix(color, TEXT, k);
        return c;
    }

    /** The box behind a small picture on a card: as much of COLOR as it takes to be seen there. */
    static int tintBox(int color) {
        int under = raisedTop(), c = mix(CARD, color, LIGHT ? 0.2f : 0.26f);
        for (float k = LIGHT ? 0.22f : 0.28f; k <= 0.6f && contrast(c, under) < (LIGHT ? 1.35 : 1.5); k += 0.02f) c = mix(CARD, color, k);
        return c;
    }
    /** Lines around unselected chips and fields (outline variant / outline). */
    public static int outlineVar() { return mix(BG, TEXT, LIGHT ? 0.22f : 0.28f); }
    public static int outline() { return mix(BG, TEXT, 0.42f); }

    /** A button like the PC's .btn: a soft fill of the text colour, 8 dp corners, medium weight. */
    public static Button button(Context c, CharSequence s, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(IconSpan.of(c, s));
        b.setAllCaps(false);
        b.setTextColor(TEXT);
        b.setTextSize(14);
        b.setTypeface(Ui.medium());
        b.setLetterSpacing(0.01f);
        b.setBackground(press(Kit.soft(), 0, dp(c, RB)));             // neutral: the theme's colour is for the main button and for what is chosen
        springy(b);
        b.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        b.setMinHeight(dp(c, 44));
        b.setMinimumHeight(dp(c, 44));
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setOnClickListener(l);
        return b;
    }

    /** The PC's .btn.suggested: the accent colour, bold. */
    public static Button primary(Context c, CharSequence s, View.OnClickListener l) {
        Button b = button(c, s, l);
        b.setBackground(press(ACCENT, 0, dp(c, RB)));
        b.setTextColor(ON_ACC);
        return b;
    }

    /** The PC's .btn.flat: no fill until pressed. */
    public static Button flat(Context c, CharSequence s, View.OnClickListener l) {
        Button b = button(c, s, l);
        b.setBackground(press(0x00000000, 0, dp(c, RB)));
        b.setTextColor(LIGHT ? ACCENT : mix(ACCENT, TEXT, 0.2f));
        b.setPadding(dp(c, 12), 0, dp(c, 12), 0);
        return b;
    }

    /** A small button (.btn.small). */
    public static Button small(Context c, CharSequence s, View.OnClickListener l) {
        Button b = button(c, s, l);
        b.setTextSize(13);
        b.setMinHeight(dp(c, 36)); b.setMinimumHeight(dp(c, 36));
        b.setMinWidth(0); b.setMinimumWidth(0);
        b.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        return b;
    }

    /** A card like the PC's .card / .lv: the card colour, a 1 px border, 12 dp corners. */
    public static GradientDrawable cardBg(Context c) {
        return raised(dp(c, R));
    }

    public static LinearLayout card(Context c) {
        LinearLayout v = col(c);
        v.setBackground(cardBg(c));
        v.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        return lift(v, 3);
    }

    /** A tappable row: a title with a line of detail under it. */
    public static LinearLayout item(Context c, CharSequence head, CharSequence sub, View.OnClickListener l) {
        LinearLayout v = col(c);
        v.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        if (l != null) v.setBackground(press(CARD, 0, dp(c, R)));
        else v.setBackground(cardBg(c));
        TextView h = text(c, head, 16, TEXT);
        h.setTypeface(Ui.medium());
        v.addView(h);
        if (sub != null && sub.length() > 0) { TextView t = text(c, sub, 13, DIM); t.setPadding(0, dp(c, 2), 0, 0); v.addView(t); }
        if (l != null) { v.setOnClickListener(l); v.setClickable(true); }
        return v;
    }

    /** A small label on a rounded fill (.pill). */
    public static TextView pill(Context c, CharSequence s, int fg, int bg) {
        TextView t = text(c, s, 12, fg);
        t.setBackground(round(bg, dp(c, 99)));
        t.setPadding(dp(c, 8), dp(c, 1), dp(c, 8), dp(c, 2));
        return t;
    }

    /** A section heading above a group of settings rows: small, bold, dim (the PC's settings group names). */
    public static TextView section(Context c, CharSequence s) {
        TextView t = text(c, s.toString().toUpperCase(java.util.Locale.ROOT), 12, DIM);
        t.setTypeface(Ui.bold());
        t.setLetterSpacing(0.08f);
        t.setPadding(dp(c, 4), dp(c, 18), 0, dp(c, 6));
        t.setTag("section");                                    // MainActivity.settings() groups the page by these
        return Columns.head(t);
    }

    /** A group of settings rows in one card, with lines between them (.srow inside a card on the PC). */
    public static LinearLayout group(Context c) {
        LinearLayout v = col(c);
        v.setBackground(cardBg(c));
        v.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        return lift(v, 3);
    }

    /** One settings row: a bold name and a dim line under it on the left, the control on the right; a tap on the row runs TAP. */
    public static LinearLayout srow(LinearLayout group, CharSequence name, CharSequence hint, View control, View.OnClickListener tap) {
        Context c = group.getContext();
        if (group.getChildCount() > 0) {
            View line = new View(c);
            line.setBackgroundColor(LINE);
            group.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        LinearLayout r = row(c);
        r.setPadding(0, dp(c, 11), 0, dp(c, 11));
        r.setMinimumHeight(dp(c, 56));
        LinearLayout tx = col(c);
        TextView n = text(c, name, 15, TEXT);
        n.setTypeface(Ui.medium());
        n.setTag("row:" + name);                                                // the search of the settings finds the row by this
        tx.addView(n);
        if (hint != null && hint.length() > 0) { TextView h = text(c, hint, 12.5f, DIM); h.setPadding(0, dp(c, 2), 0, 0); tx.addView(h); }
        r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (control != null) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.leftMargin = dp(c, 12);
            r.addView(control, p);
        }
        if (tap != null) { r.setOnClickListener(tap); r.setBackground(press(0x00000000, 0, dp(c, RS))); }
        group.addView(r);
        return r;
    }

    /** A settings row whose control is a value and a chevron (opens a choice). */
    public static LinearLayout pickRow(LinearLayout group, CharSequence name, CharSequence value, View.OnClickListener tap) {
        Context c = group.getContext();
        boolean under = value.length() > 22;                      // a long value gets the line under the name, not three narrow ones at the side
        TextView v = text(c, under ? "›" : value + "  ›", 14, DIM);
        v.setMaxWidth(dp(c, 170));
        v.setGravity(Gravity.END);
        LinearLayout r = srow(group, name, under ? value : null, v, tap);
        if (under) ((TextView) ((ViewGroup) r.getChildAt(0)).getChildAt(1)).setTextColor(mix(DIM, ACCENT, 0.6f));
        r.setTag(v);
        return r;
    }

    /** Writes the value chosen into a row made by pickRow. */
    public static void setValue(View row, CharSequence value) {
        if (!(row instanceof LinearLayout) || !(row.getTag() instanceof TextView)) return;
        ViewGroup tx = (ViewGroup) ((LinearLayout) row).getChildAt(0);
        if (tx.getChildCount() > 1) { ((TextView) tx.getChildAt(1)).setText(value); return; }
        ((TextView) row.getTag()).setText(value + "  ›");
    }

    /** A switch like the PC's .switch (accent track when on); the row toggles it too. */
    public static android.widget.Switch toggle(Context c, boolean on, android.widget.CompoundButton.OnCheckedChangeListener l) {
        android.widget.Switch s = new android.widget.Switch(c);
        s.setChecked(on);
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new android.content.res.ColorStateList(st, new int[]{ON_ACC, outline()}));          // Material 3: a dark thumb on the accent track
        s.setTrackTintList(new android.content.res.ColorStateList(st, new int[]{ACCENT, mix(BG, TEXT, 0.14f)}));
        s.setTrackTintMode(android.graphics.PorterDuff.Mode.SRC);
        s.setOnCheckedChangeListener(l);
        return s;
    }

    public static LinearLayout switchRow(LinearLayout group, CharSequence name, CharSequence hint, boolean on, android.widget.CompoundButton.OnCheckedChangeListener l) {
        android.widget.Switch sw = toggle(group.getContext(), on, l);
        return srow(group, name, hint, sw, v -> sw.toggle());
    }

    /** A row of buttons that share the width (gap 8 dp). */
    public static LinearLayout buttons(Context c, View... bs) {
        LinearLayout r = row(c);
        for (int i = 0; i < bs.length; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) p.leftMargin = dp(c, 8);
            r.addView(bs[i], p);
        }
        return r;
    }

    /** A thin bar showing how far along something is (0..1). */
    public static View progress(Context c, float f) {
        android.widget.FrameLayout fr = new android.widget.FrameLayout(c);
        fr.setBackground(round(mix(CARD, TEXT, LIGHT ? 0.16f : 0.26f), dp(c, 2)));
        fr.setClipToOutline(true);
        View in = new View(c);
        in.setBackground(round(ACCENT, dp(c, 2)));
        fr.addView(in, new android.widget.FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        fr.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int w = Math.round((r - l) * Math.max(0, Math.min(1, f)));
            if (in.getLayoutParams().width != w) { in.getLayoutParams().width = w; in.post(in::requestLayout); }
        });
        fr.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 4)));
        return fr;
    }

    /** "5 min ago", "3 h ago", "yesterday", "4 days ago". */
    public static String ago(long t) {
        long s = Math.max(0, (System.currentTimeMillis() - t) / 1000);
        if (s < 90) return "just now";
        if (s < 3600) return (s / 60) + " min ago";
        if (s < 86400) return (s / 3600) + " h ago";
        if (s < 2 * 86400) return "yesterday";
        return (s / 86400) + " days ago";
    }

    public static LinearLayout.LayoutParams lp(Context c, int w, int h, int marginBottomDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.bottomMargin = dp(c, marginBottomDp);
        return p;
    }

    public static void add(LinearLayout parent, View v, int gapDp) {
        parent.addView(v, lp(parent.getContext(), ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, gapDp));
    }

    public static View weight(View v, float w) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        p.rightMargin = dp(v.getContext(), 8);
        v.setLayoutParams(p);
        return v;
    }

    public static ScrollView scroll(Context c, View inner) {
        ScrollView s = new ScrollView(c);
        s.setFillViewport(true);
        s.addView(inner);
        return s;
    }

    public static EditText input(Context c, String value, String hint) {
        EditText e = new EditText(c);
        e.setText(value);
        e.setHint(hint);
        e.setTextColor(TEXT);
        e.setHintTextColor(DIM);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        GradientDrawable g = round(0x00000000, dp(c, 8));            // Material 3 outlined text field
        g.setStroke(Math.max(1, dp(c, 1)), outline());
        e.setBackground(g);
        e.setMinHeight(dp(c, 52));
        e.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        return e;
    }

    public static void toast(Context c, CharSequence s) { Toast.makeText(c, s, s.length() > 60 ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show(); }

    public static void alert(Context c, String title, String msg) {
        dialog(c).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show();
    }

    /** A dialog builder whose show() does nothing (instead of crashing) when the screen it belongs to has closed meanwhile. */
    public static AlertDialog.Builder dialog(Context c) {
        return new AlertDialog.Builder(c, LIGHT ? android.R.style.Theme_DeviceDefault_Light_Dialog_Alert : android.R.style.Theme_DeviceDefault_Dialog_Alert) {
            @Override public AlertDialog show() {
                AlertDialog d = create();
                if (gone(c)) return d;
                try { d.show(); } catch (RuntimeException ignored) { return d; }       // the screen closed between the check and now
                try { style(d, c); } catch (RuntimeException ignored) { /* the grey one is fine too */ }
                return d;
            }
        };
    }

    /** An alert dialog in the app's colours: its card, title, text and buttons (the phone's own grey is only the fallback). */
    private static void style(AlertDialog d, Context c) {
        if (d.getWindow() != null) {
            android.graphics.drawable.GradientDrawable bg = round(mix(BG, TEXT, LIGHT ? 0.03f : 0.07f), dp(c, 28));     // Material 3 dialog
            d.getWindow().setBackgroundDrawable(new android.graphics.drawable.InsetDrawable(bg, dp(c, 6)));
        }
        int tid = c.getResources().getIdentifier("alertTitle", "id", "android");
        View t = tid == 0 ? null : d.findViewById(tid);
        if (t instanceof TextView) { ((TextView) t).setTextColor(TEXT); ((TextView) t).setTypeface(Ui.medium()); }
        View m = d.findViewById(android.R.id.message);
        if (m instanceof TextView) ((TextView) m).setTextColor(mix(TEXT, BG, 0.15f));
        int[] ids = {AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL};
        for (int k = 0; k < ids.length; k++) {
            Button b = d.getButton(ids[k]);
            if (b == null) continue;
            b.setAllCaps(false);
            b.setTypeface(Ui.medium());
            b.setTextColor(k == 0 ? onTonal() : mix(TEXT, BG, 0.15f));                       // the main one stands out, the others are plain
            b.setBackground(press(k == 0 ? tonal() : 0x00000000, 0, dp(c, 99)));
            if (k == 0) b.setPadding(dp(c, 18), 0, dp(c, 18), 0);
        }
        android.widget.ListView lv = d.getListView();
        if (lv != null) lv.setDivider(new android.graphics.drawable.ColorDrawable(LINE));
        if (lv != null) lv.setDividerHeight(1);
    }

    // ---------------------------------------------------------------- sheets in the app's own colours (not the phone's grey dialogs)
    /** A panel that slides up from the bottom in the app's colours, with a title row (and ✕); FULL = the whole height. */
    public static android.app.Dialog sheet(Context c, CharSequence title, View content, boolean full) { return sheet(c, new Head(null, title, null), content, full); }

    /** What a sheet is about: a picture of it (or null), its name and a line under the name (or null). */
    public static final class Head {
        final View picture; final CharSequence title, sub;
        public Head(View picture, CharSequence title, CharSequence sub) { this.picture = picture; this.title = title; this.sub = sub; }
    }

    public static android.app.Dialog sheet(Context c, Head about, View content, boolean full) {
        android.app.Dialog d = new android.app.Dialog(c, android.R.style.Theme_DeviceDefault_NoActionBar);
        int screen = c.getResources().getDisplayMetrics().heightPixels, most = (int) (screen * 0.9f);
        LinearLayout box = new LinearLayout(c) {                  // as tall as what is in it, up to most of the screen; the head can be pulled down to close it
            private float from = -1;
            @Override protected void onMeasure(int w, int h) { super.onMeasure(w, full ? h : MeasureSpec.makeMeasureSpec(Math.min(most, MeasureSpec.getSize(h) > 0 ? MeasureSpec.getSize(h) : most), MeasureSpec.AT_MOST)); }
            @Override public boolean onInterceptTouchEvent(android.view.MotionEvent e) {
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) from = e.getY() < dp(c, 60) ? e.getRawY() : -1;
                return from >= 0 && e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && e.getRawY() - from > dp(c, 10);
            }
            @Override public boolean onTouchEvent(android.view.MotionEvent e) {
                if (from < 0) return true;
                float dy = Math.max(0, e.getRawY() - from);
                if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE) setTranslationY(dy);
                else if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP || e.getActionMasked() == android.view.MotionEvent.ACTION_CANCEL) {
                    from = -1;
                    if (dy > dp(c, 110) && e.getActionMasked() == android.view.MotionEvent.ACTION_UP) Ui.dismiss(d);
                    else this.animate().translationY(0).setDuration(150).start();
                }
                return true;
            }
        };
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG);
        float r = dp(c, 28);                                      // Material 3 bottom sheet corners
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        View handle = new View(c);
        handle.setBackground(round(mix(BG, TEXT, 0.28f), dp(c, 99)));
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(dp(c, 34), dp(c, 4));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.topMargin = dp(c, 10);
        box.addView(handle, hp);
        LinearLayout head = row(c);
        head.setTag("sheethead");                                 // Guide.on puts its ? here
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(c, 20), dp(c, 6), dp(c, 10), dp(c, 8));
        if (about.picture != null) {
            LinearLayout.LayoutParams pp = about.picture.getLayoutParams() != null ? new LinearLayout.LayoutParams(about.picture.getLayoutParams().width, about.picture.getLayoutParams().height) : new LinearLayout.LayoutParams(dp(c, 48), dp(c, 48));
            pp.rightMargin = dp(c, 14);
            head.addView(about.picture, pp);
        }
        LinearLayout says = col(c);
        TextView t = text(c, about.title, about.picture == null ? 19 : 17, TEXT);
        t.setTypeface(Ui.bold());
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        says.addView(t);
        if (about.sub != null && about.sub.length() > 0) {
            TextView st = text(c, about.sub, 13, DIM);
            st.setPadding(0, dp(c, 2), 0, 0);
            st.setMaxLines(2);
            st.setEllipsize(android.text.TextUtils.TruncateAt.END);
            says.addView(st);
        }
        head.addView(says, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView x = icon(c, com.batchmine.pocket.R.drawable.ic_pl_close, 20, DIM);
        x.setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10));
        x.setBackground(press(mix(BG, TEXT, 0.08f), 0, dp(c, 99)));
        x.setContentDescription("Close");
        x.setOnClickListener(v -> dismiss(d));
        FrameLayout xf = new FrameLayout(c);                      // the finger's place is bigger than the button drawn
        xf.setPadding(dp(c, 5), dp(c, 5), dp(c, 5), dp(c, 5));
        xf.addView(x, new FrameLayout.LayoutParams(dp(c, 38), dp(c, 38)));
        xf.setOnClickListener(v -> dismiss(d));
        head.addView(xf);
        box.addView(head);
        box.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, full ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        d.setContentView(box);
        edges(box);
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            int wide = c.getResources().getDisplayMetrics().widthPixels, cap = dp(c, 600);      // a phone held sideways: not the whole width
            w.setLayout(wide > cap ? cap : ViewGroup.LayoutParams.MATCH_PARENT, full ? (int) (screen * 0.92f) : ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);                       // it slides up and down
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            w.setDimAmount(0.5f);
        }
        d.setCanceledOnTouchOutside(true);
        if (!gone(c)) try { d.show(); } catch (RuntimeException ignored) { }      // shown at once (callers used to forget it)
        Guide.on(d, "sheet:" + about.title);
        return d;
    }

    public interface Chosen { void pick(int i); }

    /** A list to choose one from, in the app's colours. CURRENT 0 or more: a choice, that one lit with a tick; -1: a list of actions, each with its
     *  icon, the ones that take something away in red in a card of their own. "Name\nwhat it does" gives a row a second line. A long list can be searched. */
    public static void choose(Context c, CharSequence title, String[] items, int current, Chosen then) { choose(c, title, items, current, null, then); }

    /** The view in front of row I (null: none). */
    public interface Lead { View of(int i); }

    public static void choose(Context c, CharSequence title, String[] items, int current, Lead lead, Chosen then) { choose(c, new Head(null, title, null), items, current, lead, then); }

    /** What can be done with one thing: its picture and name stand over the list. */
    public static void actions(Context c, Head about, String[] items, Chosen then) { choose(c, about, items, -1, null, then); }

    public static void choose(Context c, Head about, String[] items, int current, Lead lead, Chosen then) {
        LinearLayout l = col(c);
        l.setPadding(dp(c, 14), dp(c, 2), dp(c, 14), dp(c, 20));
        android.app.Dialog[] d = new android.app.Dialog[1];
        LinearLayout g = group(c), out = group(c);                 // the choices; what takes something away stands apart
        g.setPadding(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6));
        out.setPadding(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6));
        View[] rows = new View[items.length];
        boolean icons = false;
        if (current < 0 && lead == null) for (String s : items) icons |= Menu.iconFor(s) != 0 && items.length <= 16;
        for (int i = 0; i < items.length; i++) {
            final int k = i;
            int nl = items[i].indexOf('\n');
            String name = nl < 0 ? items[i] : items[i].substring(0, nl), hint = nl < 0 ? null : items[i].substring(nl + 1);
            String plain = name.replaceFirst("^[^\\p{L}\\p{N}(“]+", "");
            if (current < 0 && lead == null && Menu.iconFor(plain) != 0 && !plain.isEmpty()) name = plain;     // the icon stands for the sign in front of the name
            boolean bad = current < 0 && Menu.danger(name), on = i == current;
            LinearLayout r = row(c);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setMinimumHeight(dp(c, icons ? 54 : 50));
            r.setPadding(dp(c, icons || lead != null ? 8 : 12), dp(c, 7), dp(c, 12), dp(c, 7));
            r.setBackground(press(on ? tonal() : 0x00000000, 0, dp(c, 12)));
            r.setOnClickListener(v -> { dismiss(d[0]); then.pick(k); });
            View front = lead != null ? lead.of(i) : icons ? Menu.badge(c, Menu.iconFor(name), bad) : null;
            if (front != null) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(front.getLayoutParams() != null ? front.getLayoutParams().width : front.getMinimumWidth(), front.getLayoutParams() != null ? front.getLayoutParams().height : front.getMinimumHeight());
                p.rightMargin = dp(c, 14);
                r.addView(front, p);
            }
            LinearLayout tx = col(c);
            TextView nm = text(c, name, 15, bad ? Menu.red() : on ? onTonal() : TEXT);
            nm.setTypeface(on ? Ui.bold() : Ui.medium());
            tx.addView(nm);
            if (hint != null && !hint.isEmpty()) { TextView h = text(c, hint, 12.5f, on ? mix(DIM, TEXT, 0.35f) : DIM); h.setPadding(0, dp(c, 1), 0, 0); tx.addView(h); }
            r.addView(tx, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (on) r.addView(icon(c, com.batchmine.pocket.R.drawable.ic_mn_check, 20, onTonal()), new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));
            r.setSelected(on);
            (bad ? out : g).addView(r);
            rows[i] = r;
        }
        if (items.length > 12) {
            View q = Kit.search(c, "", "Search", f -> {
                String low = f.trim().toLowerCase(java.util.Locale.ROOT);
                for (int i = 0; i < rows.length; i++) rows[i].setVisibility(items[i].toLowerCase(java.util.Locale.ROOT).contains(low) ? View.VISIBLE : View.GONE);
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 44));
            p.bottomMargin = dp(c, 12);
            l.addView(q, p);
        }
        if (g.getChildCount() > 0) l.addView(g);
        if (out.getChildCount() > 0) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (g.getChildCount() > 0) p.topMargin = dp(c, 10);
            l.addView(out, p);
        }
        android.widget.ScrollView sv = new android.widget.ScrollView(c);
        sv.addView(l);
        d[0] = sheet(c, about, sv, items.length > 12);
        if (d[0].getWindow() != null) d[0].getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (current > 6 && current < rows.length) sv.post(() -> sv.scrollTo(0, Math.max(0, rows[current].getTop() - dp(c, 160))));        // the present one in view
    }

    /** Is this screen closed (or closing)? */
    public static boolean gone(Context c) {
        return c instanceof android.app.Activity && (((android.app.Activity) c).isFinishing() || ((android.app.Activity) c).isDestroyed());
    }

    /** Closes a dialog, even if its screen has already gone. */
    public static void dismiss(android.app.Dialog d) {
        try { if (d != null && d.isShowing()) d.dismiss(); } catch (RuntimeException ignored) { }
    }

    public static String size(long b) {
        if (b >= 1L << 30) return String.format(java.util.Locale.ROOT, "%.1f GB", b / (double) (1L << 30));
        if (b >= 1L << 20) return String.format(java.util.Locale.ROOT, "%.0f MB", b / (double) (1L << 20));
        return Math.max(1, b / 1024) + " KB";
    }

    public static String time(double s) {
        int t = (int) Math.max(0, s);
        return t >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", t / 3600, t / 60 % 60, t % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", t / 60, t % 60);
    }
}
