package com.batchmine.pocket;

import android.app.Activity;
import android.app.Dialog;
import android.view.ViewGroup;
import android.view.Window;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;

import com.batchmine.pocket.core.PcLink;

/**
 * Remote for the PC (2026-11-30): the PC's "Phone remote" page (play / pause, lines, cards for what plays in mpv or in the PC's
 * Player) used to be a tab on the PC's Watch page that you opened in the phone's browser. It now lives here: Watch → Remote opens
 * that page of the linked PC full screen (PC link + "&go=remote"), so no browser tab and no typing the address.
 */
final class Remote {
    private Remote() { }

    static void open(Activity a) {
        PcLink pc = App.get().pc();
        if (pc == null) { Ui.toast(a, "Link the PC first (Settings → PC link)"); return; }
        Dialog d = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = Ui.col(a);
        box.setBackgroundColor(Ui.BG);
        LinearLayout top = Ui.row(a);
        int p = Ui.dp(a, 10);
        top.setPadding(p, p / 2, p, p / 2);
        top.addView(Ui.weight(Ui.title(a, "Remote for the PC"), 1));
        WebView web = new WebView(a);
        top.addView(Ui.flat(a, "↻", v -> web.reload()));
        top.addView(Ui.flat(a, "✕", v -> d.dismiss()));
        box.addView(top);
        web.setBackgroundColor(Ui.BG);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onReceivedError(WebView view, int code, String description, String failingUrl) {
                Ui.toast(a, "The PC did not answer: is Glossa running and Phone access on?");
            }
        });
        web.loadUrl(pc.link() + "&go=remote");
        box.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        d.setContentView(box);
        Ui.edges(box);
        d.setOnDismissListener(x -> web.destroy());
        if (d.getWindow() != null) d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        d.show();
        Guide.on(d, "remote");
    }
}
