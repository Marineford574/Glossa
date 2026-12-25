package com.batchmine.pocket.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One side of an Anki card as a page (24 Dec 2026). AnkiDroid hands over the side already filled in; the style belongs to its note type and is asked for
 * by itself. The sounds stand in it as [sound:name] or [anki:play:q:0], and the card's files come as one list, pictures first, then the sounds of the
 * question and the answer. The page is built as AnkiDroid builds its own (the same classes), so that what a design counts on is there.
 */
public final class AnkiCard {
    private AnkiCard() { }

    private static final Pattern PLAY = Pattern.compile("\\[anki:play:([qa]):(\\d+)]"), SOUND = Pattern.compile("\\[sound:([^\\]]+)]"),
            TYPE = Pattern.compile("\\[\\[type:[^\\]]*]]");

    /** Where a page gets its files from (nothing is asked of the internet for it). */
    public static final String BASE = "https://glossa.invalid/";

    public static boolean isSound(String name) { return name.toLowerCase(Locale.ROOT).matches(".*\\.(mp3|ogg|oga|opus|wav|m4a|aac|flac|3gp|spx|mp4|webm|mkv)"); }

    /** The sounds of SIDE in the order they are played: those of the answer are its own (not the question's again). MEDIA: the card's files. */
    public static List<String> sounds(String question, String answer, boolean back, List<String> media) {
        List<String> all = new ArrayList<>(), out = new ArrayList<>();
        for (String m : media) if (isSound(m)) all.add(m);
        String side = back ? own(answer) : question;
        Matcher s = SOUND.matcher(side);
        while (s.find()) add(out, unescape(s.group(1)));
        int asked = count(question, 'q');
        Matcher p = PLAY.matcher(side);
        while (p.find()) {
            if (back && p.group(1).equals("q")) continue;                          // the question's, shown again on the back
            String n = named(p.group(1).charAt(0), Integer.parseInt(p.group(2)), asked, all);
            if (n != null) add(out, n);
        }
        return out;
    }

    private static void add(List<String> l, String s) { if (!l.contains(s)) l.add(s); }

    private static int count(String side, char c) {
        int n = 0;
        Matcher p = PLAY.matcher(side);
        while (p.find()) if (p.group(1).charAt(0) == c) n = Math.max(n, Integer.parseInt(p.group(2)) + 1);
        return n;
    }

    /** A sound that is on both sides is in the list once, so the answer's number may be past the end. */
    private static String named(char side, int i, int asked, List<String> all) {
        if (all.isEmpty()) return null;
        int k = side == 'q' ? i : asked + i;
        return k < all.size() ? all.get(k) : i < all.size() ? all.get(i) : all.get(all.size() - 1);
    }

    /** The back without the front that most cards repeat above the line. */
    private static String own(String answer) {
        Matcher m = Pattern.compile("(?i)<hr[^>]*id\\s*=\\s*[\"']?answer[\"']?[^>]*>").matcher(answer);
        return m.find() ? answer.substring(m.end()) : answer;
    }

    public static String unescape(String s) { return s.replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&"); }

    private static final Pattern NIGHT = Pattern.compile("\\.night(?:_m|M)ode\\b"), FILE = Pattern.compile("url\\(\\s*[\"']?(?![a-z]+:|/|#)([^\"')]+?)[\"']?\\s*\\)", Pattern.CASE_INSENSITIVE);

    /** The files a style needs from Anki's folder: its fonts and backgrounds. */
    public static List<String> files(String css) {
        List<String> out = new ArrayList<>();
        Matcher m = FILE.matcher(css == null ? "" : css);
        while (m.find()) add(out, m.group(1).trim());
        return out;
    }

    /**
     * The whole page. CSS: the style of the card's note type; ORD: which card of the note (its style may differ). A sound is a sign to tap as in AnkiDroid
     * (.replay-button, which designs move, colour and press themselves); its link is glossa://play/<name>. BG and FG are for cards that do not say theirs.
     */
    public static String page(String question, String answer, String css, boolean back, List<String> media, int ord, boolean dark, String bg, String fg) {
        String side = back ? answer : question;
        List<String> all = new ArrayList<>();
        for (String m : media) if (isSound(m)) all.add(m);
        int asked = count(question, 'q');
        StringBuffer b = new StringBuffer();
        Matcher p = PLAY.matcher(side);
        while (p.find()) p.appendReplacement(b, Matcher.quoteReplacement(sign(named(p.group(1).charAt(0), Integer.parseInt(p.group(2)), asked, all))));
        p.appendTail(b);
        Matcher s = SOUND.matcher(b.toString());
        b = new StringBuffer();
        while (s.find()) s.appendReplacement(b, Matcher.quoteReplacement(sign(unescape(s.group(1)))));
        s.appendTail(b);
        String body = TYPE.matcher(b).replaceAll(""), night = dark ? " nightMode night_mode" : "", style = css == null ? "" : css.replace("</style", "<\\/style");
        boolean own = NIGHT.matcher(style + side).find();                          // the design has a night look of its own
        return "<!doctype html><html class=\"mobile android linux js" + night + "\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
                + "<style>body{margin:0;padding:0;background:" + bg + ";color:" + fg + ";font-family:sans-serif;overflow-wrap:break-word}#qa{margin:.5em}"
                + "li{text-align:start}pre{text-align:left}img,video{max-width:100%}img{max-height:90vh}#typeans{display:none}"
                + ".replay-button{display:inline-block;margin:3px;color:inherit;text-decoration:none;vertical-align:middle}.replay-button svg{width:40px;height:40px;vertical-align:middle}"
                + ".replay-button svg circle{fill:none;stroke:currentColor;stroke-width:2}.replay-button svg path{fill:currentColor}"
                + "body.glossa-night{background:" + bg + ";color:" + fg + "}</style>"
                + "<style>" + style + "</style></head>"
                + "<body class=\"card card" + (ord + 1) + night + " mathjax-rendered\">"
                + (dark && !own ? DIM : "") + "<div id=\"qa\" dir=\"auto\">" + body + "</div>"
                + (back ? "<script>(function(){var a=document.getElementById('answer');if(a)a.scrollIntoView()})()</script>" : "") + TAP.replace("BACK", String.valueOf(back)) + "</body></html>";
    }

    /** At night a design without a night look keeps its own colours when it is dark already; a white one gets the app's. */
    private static final String DIM = "<script>(function(){var c=(getComputedStyle(document.body).backgroundColor.match(/[\\d.]+/g)||[]).map(Number);"
            + "if(c.length>2&&c[3]!==0&&.3*c[0]+.59*c[1]+.11*c[2]>110)document.body.className+=' glossa-night'})()</script>";

    /**
     * A tap on the card: on the front glossa://show, on the back glossa://word/?t=<the text around it>&o=<where in it>. What the card's design has made
     * to be tapped (links, buttons, things that open) stays its own. The readings over Japanese words are left out of the text.
     */
    private static final String TAP = "<script>(function(){"
            + "function own(n){for(;n&&n!==document.body&&n.nodeType===1;n=n.parentNode)if(/^(A|BUTTON|INPUT|TEXTAREA|SELECT|SUMMARY|LABEL|AUDIO|VIDEO)$/.test(n.tagName)||n.onclick||n.hasAttribute('onclick')||getComputedStyle(n).cursor==='pointer')return true;return false}"
            + "function skip(n,top){for(;n&&n!==top;n=n.parentNode)if(/^(RT|RP|STYLE|SCRIPT)$/.test(n.tagName||''))return true;return false}"
            + "document.addEventListener('click',function(e){"
            + "if(e.defaultPrevented||own(e.target)||String(getSelection()))return;"
            + "if(!BACK){location.href='glossa://show';return}"
            + "var r=document.caretRangeFromPoint(e.clientX,e.clientY),n=r&&r.startContainer;if(!n||n.nodeType!==3||skip(n,null))return;"
            + "var q=document.createRange(),hit=false;q.selectNodeContents(n);[].forEach.call(q.getClientRects(),function(b){if(e.clientX>=b.left-3&&e.clientX<=b.right+3&&e.clientY>=b.top-3&&e.clientY<=b.bottom+3)hit=true});if(!hit)return;"
            + "var b=n.parentNode;while(b!==document.body&&/^(inline|ruby|contents)/.test(getComputedStyle(b).display))b=b.parentNode;"
            + "var w=document.createTreeWalker(b,5),t='',o=-1,x;while(x=w.nextNode()){if(x.nodeType===1){if(x.tagName==='BR')t+=' ';continue}if(x!==n&&skip(x,b))continue;if(x===n)o=t.length+r.startOffset;t+=x.data}"
            + "if(o<0)return;var a=Math.max(0,o-300);location.href='glossa://word/?t='+encodeURIComponent(t.slice(a,o+300))+'&o='+(o-a)"
            + "})})()</script>";

    /** The word of TEXT at place AT, as [start, end); null when there is none there. */
    public static int[] word(String text, int at) {
        int[] near = null;
        for (int[] r : Subs.words(text)) {
            if (at >= r[0] && at < r[1]) return r;
            if (at == r[1]) near = r;                                    // (a tap on the right half of the last letter)
        }
        return near;
    }

    /** The sentence of TEXT that place AT is in. */
    public static String sentence(String text, int at) {
        int a = 0;
        for (String s : text.split("(?<=[.!?…。！？][»”\")」]?)\\s+|(?<=[。！？])")) {
            int i = text.indexOf(s, a);
            if (at <= i + s.length()) return s.replaceAll("\\s+", " ").trim();
            a = i + s.length();
        }
        return text.replaceAll("\\s+", " ").trim();
    }

    private static String sign(String name) {
        if (name == null) return "";
        String to;
        try { to = java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20"); } catch (java.io.UnsupportedEncodingException e) { return ""; }
        return "<a class=\"replay-button soundLink\" href=\"glossa://play/" + to + "\" aria-label=\"Play the sound\"><svg class=\"playImage\" width=\"40\" height=\"40\" viewBox=\"0 0 64 64\">"
                + "<circle cx=\"32\" cy=\"32\" r=\"29\"/><path d=\"M56.502,32.301l-37.502,20.101l0.329,-40.804l37.173,20.703Z\"/></svg></a>";
    }

    /** "<\u206810\u2069m" and the like as they are read: without the marks for the direction of the text. */
    public static String when(String s) { return s == null ? "" : s.replaceAll("[\u2066-\u2069\u200e\u200f]", "").trim(); }
}
