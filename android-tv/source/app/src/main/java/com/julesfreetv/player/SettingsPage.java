package com.julesfreetv.player;

import android.app.AlertDialog;
import android.content.Intent;
import android.view.View;
import android.widget.EditText;

import java.util.ArrayList;
import java.util.List;

final class SettingsPage implements MainActivity.Page {
    private final MainActivity a;
    private final ListPane<String[]> list;
    private final List<Runnable> actions = new ArrayList<>();
    private List<String[]> rows = new ArrayList<>();

    SettingsPage(MainActivity a) {
        this.a = a;
        list = new ListPane<>(a, 1, new Rows.Label(52));
        list.onClick = (s, i) -> actions.get(i).run();
    }

    @Override public View view() { return list; }
    @Override public void shown() { }

    @Override public void update() {
        Repo r = App.repo;
        List<String[]> old = rows;
        rows = new ArrayList<>();
        actions.clear();
        for (Repo.Source s : r.sources)
            add(s.name, s == r.source ? "Playlist in use" : "Playlist", () -> sourceMenu(s));
        add("Add playlist", "", () -> a.startActivity(new Intent(a, SourceActivity.class)));
        if (r.source != null) {
            add("Update channels", r.isLoading(0) ? "Updating…" : r.errors[0] != null ? r.errors[0] : "", () -> r.load(0, true));
            add("Update guide", r.guideLoading ? "Downloading…" : r.guideStatus, () -> r.loadGuide(true));
        }
        if (Vpn.available()) {
            Vpn v = App.vpn;
            add("VPN", v.status == Vpn.Status.ON ? "On  ·  " + v.current.name : v.status == Vpn.Status.CONNECTING ? "Connecting…" : v.current == null ? "Not set up" : "Off",
                    () -> a.startActivity(new Intent(a, VpnActivity.class)));
        }
        int[] secs = {5, 10, 20, 30};
        int hang = r.prefs.getInt("hang", 10);
        add("Restart a hung stream after", hang + " seconds", () -> choose("Restart a hung stream after", new String[]{"5 seconds", "10 seconds", "20 seconds", "30 seconds"},
                i -> r.prefs.edit().putInt("hang", secs[i]).apply()));
        boolean standIn = r.prefs.getBoolean("standin", true);
        add("Reload interrupted channels", standIn ? "On" : "Off", () -> choose("Reload a channel when it seems to have been interrupted", new String[]{"On", "Off"},
                i -> r.prefs.edit().putBoolean("standin", i == 0).apply()));
        boolean hls = r.prefs.getBoolean("hls", false);
        add("Live stream format", hls ? "HLS first" : "MPEG-TS first", () -> choose("Live stream format (Xtream logins)", new String[]{"MPEG-TS first (starts faster)", "HLS first (copes better with slow internet)"},
                i -> r.prefs.edit().putBoolean("hls", i == 1).apply()));
        int buf = r.prefs.getInt("buffer", 0);
        String[] names = {"Normal", "Large (slow or uneven internet)"};
        add("Buffer", buf == 0 ? "Normal" : "Large", () -> choose("Buffer", names, i -> r.prefs.edit().putInt("buffer", i).apply()));
        add("User agent", r.prefs.getString("ua", "").isEmpty() ? "Default" : r.prefs.getString("ua", ""), this::userAgent);
        add("Playback log", "", () -> new AlertDialog.Builder(a).setTitle("Playback log, newest first")
                .setMessage(App.LOG.isEmpty() ? "Nothing has played yet." : android.text.TextUtils.join("\n", App.LOG)).setPositiveButton("Close", null).show());
        add("Version", BuildInfo.version(a), () -> { });
        boolean same = old.size() == rows.size();
        if (same) for (int i = 0; i < rows.size(); i++) same &= java.util.Arrays.equals(old.get(i), rows.get(i));
        if (!same) list.setItems(rows);
    }

    private void add(String t, String d, Runnable r) { rows.add(new String[]{t, d}); actions.add(r); }

    private interface Pick { void on(int i); }
    private void choose(String title, String[] names, Pick p) {
        new AlertDialog.Builder(a).setTitle(title).setItems(names, (d, i) -> { p.on(i); update(); }).show();
    }

    private void sourceMenu(Repo.Source s) {
        new AlertDialog.Builder(a).setTitle(s.name).setItems(new String[]{"Use this playlist", "Edit", "Remove"}, (d, i) -> {
            if (i == 0) App.repo.activate(s);
            else if (i == 1) a.startActivity(new Intent(a, SourceActivity.class).putExtra("id", s.id));
            else new AlertDialog.Builder(a).setTitle("Remove " + s.name + "?").setMessage("Its favourites and watch history are removed too.")
                        .setPositiveButton("Remove", (x, y) -> App.repo.remove(s)).setNegativeButton("Cancel", null).show();
        }).show();
    }

    private void userAgent() {
        EditText e = SearchPage.field(a, "Leave empty for the default");
        e.setText(App.repo.prefs.getString("ua", ""));
        new AlertDialog.Builder(a).setTitle("User agent").setMessage("Only change this if your provider asks for a specific one.").setView(e)
                .setPositiveButton("Save", (d, w) -> { App.repo.prefs.edit().putString("ua", e.getText().toString().trim()).apply(); update(); })
                .setNegativeButton("Cancel", null).show();
    }

    static final class BuildInfo {
        static String version(android.content.Context c) {
            try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
            catch (android.content.pm.PackageManager.NameNotFoundException e) { return ""; }
        }
    }
}
