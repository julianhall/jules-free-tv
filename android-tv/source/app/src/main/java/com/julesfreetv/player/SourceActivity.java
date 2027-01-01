package com.julesfreetv.player;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.UUID;

/** Adds or edits a playlist. Each person types their own login here; it stays on this device. */
public class SourceActivity extends Activity {
    private EditText name, server, user, pass, m3u, epg;
    private TextView xtream, link, save, status;
    private boolean isLink;
    private String id = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String edit = getIntent().getStringExtra("id");
        LinearLayout col = Ui.column(this);
        int pad = Ui.dp(this, 32);
        col.setPadding(pad, pad, pad, pad);
        TextView h = Ui.text(this, 28, Ui.TEXT, true);
        h.setText(edit == null ? "Add your playlist" : "Edit playlist");
        col.addView(h);
        TextView p = Ui.text(this, 15, Ui.MUTED, false);
        p.setText("Use the details your TV provider gave you. They are saved on this device only.");
        col.addView(p, Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 8));
        LinearLayout tabs = Ui.row(this);
        tabs.addView(xtream = Ui.button(this, "Username and password", v -> mode(false)));
        tabs.addView(link = Ui.button(this, "M3U link", v -> mode(true)), Ui.gap(this, Ui.WRAP, Ui.WRAP, 8, 0));
        col.addView(tabs, Ui.gap(this, Ui.WRAP, Ui.WRAP, 0, 18));
        int uri = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
        name = add(col, "Name (optional)", InputType.TYPE_CLASS_TEXT);
        server = add(col, "Server address, such as http://example.com:8080", uri);
        user = add(col, "Username", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        pass = add(col, "Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        m3u = add(col, "M3U link", uri);
        epg = add(col, "Guide (EPG) link, only if your provider gave you a separate one", uri);
        LinearLayout foot = Ui.row(this);
        foot.addView(save = Ui.button(this, "Save and load", v -> save()));
        status = Ui.text(this, 15, Ui.MUTED, false);
        foot.addView(status, Ui.gap(this, Ui.FILL, Ui.WRAP, 16, 0));
        col.addView(foot, Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 16));
        ScrollView s = new ScrollView(this);
        s.addView(col, Ui.at(Ui.dp(this, 680), Ui.WRAP, Gravity.CENTER_HORIZONTAL));
        setContentView(s);
        if (edit != null) for (Repo.Source x : App.repo.sources) if (x.id.equals(edit)) {
            id = x.id;
            name.setText(x.name); server.setText(x.server); user.setText(x.user); pass.setText(x.pass); m3u.setText(x.m3u); epg.setText(x.epg);
            isLink = !x.isXtream();
        }
        mode(isLink);
        (isLink ? m3u : server).requestFocus();
    }

    private EditText add(LinearLayout col, String hint, int type) {
        EditText e = SearchPage.field(this, hint);
        e.setInputType(type | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setTypeface(Ui.font(this, false)); // the password type switches to a monospace font
        e.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        col.addView(e, Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 10));
        return e;
    }

    private void mode(boolean m) {
        isLink = m;
        xtream.setActivated(!m);
        link.setActivated(m);
        xtream.setAlpha(m ? 0.6f : 1);
        link.setAlpha(m ? 1 : 0.6f);
        for (View v : new View[]{server, user, pass}) v.setVisibility(m ? View.GONE : View.VISIBLE);
        m3u.setVisibility(m ? View.VISIBLE : View.GONE);
    }

    private static String get(EditText e) { return e.getText().toString().trim(); }

    private void save() {
        Repo.Source s = new Repo.Source();
        s.id = id.isEmpty() ? UUID.randomUUID().toString().substring(0, 8) : id;
        s.epg = get(epg);
        if (isLink) s.m3u = url(get(m3u)); else { s.server = url(get(server)); s.user = get(user); s.pass = get(pass); }
        s.name = get(name);
        if (s.name.isEmpty()) { String host = android.net.Uri.parse(isLink ? s.m3u : s.server).getHost(); s.name = host == null ? "My playlist" : host; }
        if (isLink ? s.m3u.isEmpty() : s.server.isEmpty() || s.user.isEmpty() || s.pass.isEmpty()) {
            say(isLink ? "Enter the M3U link." : "Enter the server address, username and password.", true);
            return;
        }
        save.setEnabled(false);
        say("Checking with your provider…", false);
        App.repo.check(s, (r, err) -> {
            if (isFinishing() || isDestroyed()) return;
            save.setEnabled(true);
            if (err != null) { say(err, true); return; }
            App.repo.save(s);
            finish();
        });
    }

    private static String url(String s) { return s.isEmpty() || s.contains("://") ? s : "http://" + s; }
    private void say(String s, boolean bad) { status.setText(s); status.setTextColor(bad ? Ui.LIVE : Ui.MUTED); }
}
