package com.julesfreetv.player;

import android.app.Application;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

public class App extends Application {
    public static Repo repo;
    public static Vpn vpn;
    @Override public void onCreate() { super.onCreate(); repo = new Repo(this); vpn = new Vpn(this, repo); }

    /** Recent playback events, shown in Settings so a problem on a TV can be read back. Never put addresses or logins here. */
    static final ArrayDeque<String> LOG = new ArrayDeque<>();
    static void log(String s) {
        LOG.addFirst(new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + "   " + s);
        if (LOG.size() > 60) LOG.removeLast();
    }
}
