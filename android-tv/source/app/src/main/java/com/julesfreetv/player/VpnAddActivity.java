package com.julesfreetv.player;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.julesfreetv.player.core.FileDrop;
import com.julesfreetv.player.core.WgConf;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/** Gets a provider's WireGuard file onto the TV from a phone or computer, or from a file on this device. */
public class VpnAddActivity extends Activity {
    private static final int PICK = 2;
    private static final String[] NORD = {
            "On your phone or computer, log in to your Nord Account and choose NordVPN.",
            "Under Advanced settings, choose Set up NordVPN manually.",
            "Pick a country and server, choose WireGuard, and download the file."};
    private static final String[] OTHER = {
            "On your phone or computer, log in to your VPN provider's website.",
            "Look for manual setup, or WireGuard.",
            "Pick a server and download its WireGuard file. It ends in .conf."};

    private TextView nord, other, steps, address, status;
    private ImageView qr;
    private FileDrop drop;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = Ui.row(this);
        root.setGravity(Gravity.TOP);
        root.setPadding(Ui.dp(this, 48), Ui.dp(this, 32), Ui.dp(this, 48), Ui.dp(this, 20));
        LinearLayout col = Ui.column(this);
        TextView h = Ui.text(this, 28, Ui.TEXT, true);
        h.setText("Add a VPN server");
        col.addView(h);
        LinearLayout tabs = Ui.row(this);
        tabs.addView(nord = Ui.button(this, "NordVPN", v -> provider(true)));
        tabs.addView(other = Ui.button(this, "Another provider", v -> provider(false)), Ui.gap(this, Ui.WRAP, Ui.WRAP, 8, 0));
        col.addView(tabs, Ui.gap(this, Ui.WRAP, Ui.WRAP, 0, 18));
        steps = Ui.text(this, 17, Ui.TEXT, false);
        steps.setLineSpacing(Ui.dp(this, 4), 1.1f);
        col.addView(steps, Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 20));
        address = Ui.text(this, 24, Ui.ACCENT, true);
        col.addView(address, Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 10));
        Intent pick = picker();
        if (pick.resolveActivity(getPackageManager()) != null)
            col.addView(Ui.button(this, "Choose a file on this device", v -> startActivityForResult(pick, PICK)), Ui.gap(this, Ui.WRAP, Ui.WRAP, 0, 22));
        status = Ui.text(this, 16, Ui.LIVE, false);
        col.addView(status, Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 16));
        root.addView(col, Ui.lp(0, Ui.WRAP, 1));
        qr = new ImageView(this);
        qr.setContentDescription("QR code for the address");
        root.addView(qr, Ui.gap(this, Ui.dp(this, 230), Ui.dp(this, 230), 40, 8));
        setContentView(root);
        provider(true);
        nord.requestFocus();
    }

    private void provider(boolean n) {
        nord.setAlpha(n ? 1 : 0.6f);
        other.setAlpha(n ? 0.6f : 1);
        StringBuilder s = new StringBuilder();
        int i = 1;
        for (String x : n ? NORD : OTHER) s.append(i++).append(".  ").append(x).append('\n');
        steps.setText(s.append(i).append(".  On the same Wi-Fi, scan the code or open this address, and send the file:"));
    }

    @Override protected void onStart() {
        super.onStart();
        try {
            InetAddress me = home();
            if (me == null) throw new IOException();
            drop = new FileDrop(me, page(), (name, text) -> {
                try { Vpn.Server s = Vpn.read(name, text); runOnUiThread(() -> done(s)); return null; }
                catch (IOException e) { runOnUiThread(() -> status.setText(e.getMessage())); return e.getMessage(); }
            });
            address.setText(drop.url().replace("http://", ""));
            code(drop.url());
        } catch (IOException | WriterException e) { address.setText(""); qr.setVisibility(View.GONE); status.setText("Connect this device to your home network first, then open this page again."); }
    }

    @Override protected void onStop() { super.onStop(); if (drop != null) drop.close(); drop = null; }

    private void done(Vpn.Server s) {
        if (isFinishing()) return;
        App.vpn.add(s);
        finish();
    }

    private String page() throws IOException { try (InputStream in = getAssets().open("send.html")) { return read(in); } }

    private static String read(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) > 0; ) { o.write(b, 0, n); if (o.size() > WgConf.MAX) throw new IOException("That file is too big to be a WireGuard file."); }
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }

    private void code(String url) throws WriterException {
        BitMatrix m = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 0, 0);
        int w = m.getWidth(), k = 10;
        Bitmap b = Bitmap.createBitmap(w * k, w * k, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < w * k; y++) for (int x = 0; x < w * k; x++) b.setPixel(x, y, m.get(x / k, y / k) ? Ui.BG : Ui.TEXT);
        qr.setVisibility(View.VISIBLE);
        qr.setImageBitmap(b);
    }

    /** This device's address on the home network. VPN and mobile interfaces are skipped. */
    private static InetAddress home() throws SocketException {
        for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!n.isUp() || n.isLoopback() || n.isPointToPoint() || n.getName().startsWith("tun") || n.getName().startsWith("rmnet") || n.getName().startsWith("radio")) continue;
            for (InetAddress a : Collections.list(n.getInetAddresses())) if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a;
        }
        return null;
    }

    private static Intent picker() { return new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"); }

    @Override protected void onActivityResult(int r, int result, Intent d) {
        super.onActivityResult(r, result, d);
        if (r != PICK || result != RESULT_OK || d == null || d.getData() == null) return;
        Uri u = d.getData();
        String name = "";
        try (Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) { if (c != null && c.moveToFirst()) name = c.getString(0); }
        try (InputStream in = getContentResolver().openInputStream(u)) { done(Vpn.read(name, read(in))); }
        catch (IOException | SecurityException e) { status.setText(e.getMessage() == null ? "That file could not be read." : e.getMessage()); }
    }
}
