package com.julesfreetv.player;

import android.content.Context;
import android.content.Intent;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import com.julesfreetv.player.core.WgConf;
import com.wireguard.android.backend.BackendException;
import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Statistics;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.BadConfigException;
import com.wireguard.config.Config;
import com.wireguard.crypto.Key;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The built-in VPN. It uses WireGuard's own Android library and the files that providers such as
 * NordVPN offer for it. Public methods and fields are for the main thread.
 *
 * "Connected" is only shown once the server has answered. Until then traffic is held, not sent
 * around the VPN.
 */
public final class Vpn implements Tunnel {
    public static final class Server { public String id = "", name = "", conf = ""; }
    public enum Status { OFF, CONNECTING, ON }
    public interface Listener { void onVpnChanged(); }

    private static final long ANSWER_MS = 20_000;

    private final Context app;
    private final Repo repo;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final Set<Listener> listeners = new HashSet<>();
    private GoBackend backend;
    private volatile int attempt;

    public final List<Server> servers = new ArrayList<>();
    public Server current;
    public Status status = Status.OFF;
    public String error = "";
    /** Set when something outside the app switched the VPN off, until the home screen has dealt with it. */
    public boolean dropped;

    Vpn(Context c, Repo r) {
        app = c.getApplicationContext();
        repo = r;
        try {
            Server[] l = Repo.GSON.fromJson(repo.prefs.getString("vpnServers", "[]"), Server[].class);
            if (l != null) for (Server s : l) if (s != null && s.id != null && s.name != null && s.conf != null) servers.add(s);
        } catch (RuntimeException e) { servers.clear(); }
        String id = repo.prefs.getString("vpnCurrent", "");
        for (Server s : servers) if (s.id.equals(id)) current = s;
        if (current == null && !servers.isEmpty()) current = servers.get(0);
    }

    /** WireGuard's library needs Android 7. */
    public static boolean available() { return Build.VERSION.SDK_INT >= 24; }

    public boolean auto() { return available() && current != null && repo.prefs.getBoolean("vpnAuto", false); }
    public void setAuto(boolean on) { repo.prefs.edit().putBoolean("vpnAuto", on).apply(); changed(); }
    public boolean wholeDevice() { return repo.prefs.getBoolean("vpnWhole", false); }
    public void setWholeDevice(boolean on) { repo.prefs.edit().putBoolean("vpnWhole", on).apply(); if (status != Status.OFF) connect(); changed(); }

    public void listen(Listener l) { listeners.add(l); }
    public void unlisten(Listener l) { listeners.remove(l); }
    private void changed() { for (Listener l : new ArrayList<>(listeners)) l.onVpnChanged(); }

    private void save() {
        repo.prefs.edit().putString("vpnServers", Repo.GSON.toJson(servers)).putString("vpnCurrent", current == null ? "" : current.id).apply();
        changed();
    }

    /** Checks a file and turns it into a server, without saving it. Safe on any thread. */
    public static Server read(String fileName, String text) throws IOException {
        Server s = new Server();
        s.conf = WgConf.clean(text);
        try { Config.parse(new BufferedReader(new StringReader(s.conf))); }
        catch (BadConfigException e) { throw new IOException("That WireGuard file has a mistake in it. Download it again from your VPN provider."); }
        s.id = UUID.randomUUID().toString().substring(0, 8);
        s.name = WgConf.name(fileName, s.conf);
        return s;
    }

    public void add(Server s) {
        for (int i = servers.size() - 1; i >= 0; i--) if (servers.get(i).name.equals(s.name)) servers.remove(i); // a newer copy of the same file
        servers.add(s);
        current = s;
        save();
    }

    public void remove(Server s) {
        if (s == current && status != Status.OFF) disconnect();
        servers.remove(s);
        if (s == current) current = servers.isEmpty() ? null : servers.get(0);
        save();
    }

    public void select(Server s) { current = s; save(); }

    /** Not null when Android still has to ask the viewer for permission. */
    public Intent permission() { return VpnService.prepare(app); }

    public void connect() {
        final Server s = current;
        if (s == null || !available()) return;
        final int a = ++attempt;
        final boolean whole = wholeDevice();
        status = Status.CONNECTING;
        error = "";
        dropped = false;
        changed();
        work.execute(() -> {
            String err = null;
            try {
                if (a != attempt) return;
                if (backend == null) backend = new GoBackend(app);
                String conf = whole ? s.conf : WgConf.onlyFor(s.conf, app.getPackageName());
                Config c = Config.parse(new BufferedReader(new StringReader(conf)));
                backend.setState(this, State.UP, c);
                if (!answered(a, WgConf.value(s.conf, "dns"))) {
                    if (a != attempt) return;
                    err = "The VPN server did not answer. Try another server, or download a new file from your VPN provider.";
                }
            } catch (BackendException e) {
                err = e.getReason() == BackendException.Reason.VPN_NOT_AUTHORIZED ? "Android has not been given permission to use the VPN."
                        : e.getReason() == BackendException.Reason.DNS_RESOLUTION_FAILURE ? "Could not find the VPN server. Check your internet connection."
                        : "This device could not start the VPN.";
            } catch (Exception | LinkageError e) { err = "This device could not start the VPN."; }
            if (err != null) down();
            final String fe = err;
            main.post(() -> {
                if (a != attempt) return;
                status = fe == null ? Status.ON : Status.OFF;
                error = fe == null ? "" : fe;
                changed();
            });
        });
    }

    public void disconnect() {
        attempt++;
        status = Status.OFF;
        error = "";
        work.execute(this::down);
        changed();
    }

    private void down() {
        try { if (backend != null && backend.getState(this) == State.UP) backend.setState(this, State.DOWN, null); } catch (Exception ignored) { }
    }

    /** WireGuard only contacts its server when there is something to send, so send a little until it answers. */
    private boolean answered(int a, String dns) throws Exception {
        String to = dns.split(",")[0].trim();
        if (!to.matches("[0-9.]+")) to = "1.1.1.1";
        long end = SystemClock.elapsedRealtime() + ANSWER_MS;
        try (DatagramSocket probe = new DatagramSocket()) {
            while (a == attempt && SystemClock.elapsedRealtime() < end) {
                try { probe.send(new DatagramPacket(new byte[1], 1, InetAddress.getByName(to), 9)); } catch (IOException ignored) { }
                Thread.sleep(400);
                Statistics st = backend.getStatistics(this);
                for (Key k : st.peers()) { Statistics.PeerStats p = st.peer(k); if (p != null && p.latestHandshakeEpochMillis() > 0) return true; }
            }
        }
        return false;
    }

    // Called by the WireGuard library.

    @Override public String getName() { return "julesfreetv"; }

    /** Android allows one VPN at a time, so starting another VPN app switches this one off. */
    @Override public void onStateChange(State s) {
        if (s != State.DOWN) return;
        final int a = attempt;
        main.post(() -> {
            if (a != attempt || status != Status.ON) return;
            attempt++;
            status = Status.OFF;
            dropped = true;
            error = "The VPN was switched off by Android or by another VPN app.";
            Toast.makeText(app, error, Toast.LENGTH_LONG).show();
            changed();
        });
    }
}
