package com.julesfreetv.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** VPN on and off, the saved servers, and how the VPN behaves. */
public class VpnActivity extends Activity implements Vpn.Listener {
    private static final int ASK = 1;
    private final Vpn vpn = App.vpn;
    private final List<Runnable> actions = new ArrayList<>(), holds = new ArrayList<>();
    private ListPane<String[]> list;
    private TextView state, detail;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout col = Ui.column(this);
        col.setPadding(Ui.dp(this, 48), Ui.dp(this, 32), Ui.dp(this, 48), Ui.dp(this, 20));
        col.addView(state = Ui.text(this, 28, Ui.TEXT, true));
        col.addView(detail = Ui.text(this, 15, Ui.MUTED, false), Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 8));
        detail.setLineSpacing(0, 1.25f);
        list = new ListPane<>(this, 1, new Rows.Label(52));
        list.onClick = (s, i) -> actions.get(i).run();
        list.onLong = (s, i) -> holds.get(i).run();
        LinearLayout.LayoutParams p = Ui.lp(Ui.FILL, 0, 1);
        p.topMargin = Ui.dp(this, 18);
        col.addView(list, p);
        setContentView(col);
        onVpnChanged();
        list.post(list::focus);
    }

    @Override protected void onStart() { super.onStart(); vpn.listen(this); onVpnChanged(); }
    @Override protected void onStop() { super.onStop(); vpn.unlisten(this); }

    private void row(String a, String b, Runnable click, Runnable hold, List<String[]> rows) {
        rows.add(new String[]{a, b});
        actions.add(click);
        holds.add(hold);
    }

    @Override public void onVpnChanged() {
        boolean off = vpn.status == Vpn.Status.OFF;
        state.setText(vpn.status == Vpn.Status.ON ? "VPN is on" : off ? "VPN is off" : "Connecting…");
        state.setTextColor(vpn.status == Vpn.Status.ON ? Ui.ACCENT : Ui.TEXT);
        detail.setText(!vpn.error.isEmpty() ? vpn.error : vpn.current == null ? "Add a server from NordVPN, or any provider that offers WireGuard files."
                : off ? "Selected server: " + vpn.current.name : vpn.current.name + (vpn.wholeDevice() ? "  ·  whole device" : "  ·  this app only"));
        detail.setTextColor(vpn.error.isEmpty() ? Ui.MUTED : Ui.LIVE);
        List<String[]> rows = new ArrayList<>();
        actions.clear();
        holds.clear();
        Runnable none = () -> { };
        if (vpn.current != null) row(off ? "Turn VPN on" : "Turn VPN off", "", () -> { if (vpn.status == Vpn.Status.OFF) connect(); else vpn.disconnect(); }, none, rows);
        for (Vpn.Server s : new ArrayList<>(vpn.servers))
            row(s.name, s == vpn.current ? "Selected server" : "Server", () -> serverMenu(s), () -> serverMenu(s), rows);
        row("Add a server", "", this::add, none, rows);
        if (vpn.current != null) {
            row("Connect when the app opens", vpn.auto() ? "On" : "Off", () -> vpn.setAuto(!vpn.auto()), none, rows);
            row("Use the VPN for", vpn.wholeDevice() ? "Whole device" : "This app only", () -> vpn.setWholeDevice(!vpn.wholeDevice()), none, rows);
        }
        list.setItems(rows);
    }

    private void connect() {
        Intent ask;
        try { ask = vpn.permission(); if (ask != null) startActivityForResult(ask, ASK); else vpn.connect(); }
        catch (ActivityNotFoundException | IllegalStateException | SecurityException e) {
            new AlertDialog.Builder(this).setTitle("This device does not allow VPN apps").setMessage("Its maker removed Android's VPN permission screen, so no app can start a VPN here.").setPositiveButton("OK", null).show();
        }
    }

    @Override protected void onActivityResult(int r, int result, Intent d) {
        super.onActivityResult(r, result, d);
        if (r == ASK && result == RESULT_OK) vpn.connect();
    }

    private void serverMenu(Vpn.Server s) {
        new AlertDialog.Builder(this).setTitle(s.name).setItems(new String[]{"Connect to this server", "Remove"}, (d, i) -> {
            if (i == 1) { vpn.remove(s); return; }
            vpn.select(s);
            connect();
        }).show();
    }

    private void add() {
        if (vpn.status == Vpn.Status.OFF) { startActivity(new Intent(this, VpnAddActivity.class)); return; }
        new AlertDialog.Builder(this).setTitle("Turn the VPN off first?").setMessage("Your phone or computer can't reach this app while its VPN is on.")
                .setPositiveButton("Turn off and continue", (d, w) -> { vpn.disconnect(); startActivity(new Intent(this, VpnAddActivity.class)); })
                .setNegativeButton("Cancel", null).show();
    }
}
