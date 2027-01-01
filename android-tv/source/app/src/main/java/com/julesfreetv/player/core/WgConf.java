package com.julesfreetv.player.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Cleans up a WireGuard file from a VPN provider before it is used. Only standard settings are
 * kept: PreUp, PostUp and similar lines are commands for desktop computers and are dropped.
 */
public final class WgConf {
    private static final Set<String> INTERFACE = new HashSet<>(Arrays.asList("privatekey", "address", "dns", "mtu", "listenport"));
    private static final Set<String> PEER = new HashSet<>(Arrays.asList("publickey", "presharedkey", "allowedips", "endpoint", "persistentkeepalive"));
    public static final int MAX = 64 * 1024;

    /** The cleaned file, or an exception whose message can be shown to the viewer. */
    public static String clean(String text) throws IOException {
        if (text.length() > MAX) throw new IOException("That file is too big to be a WireGuard file.");
        StringBuilder out = new StringBuilder();
        String section = "";
        boolean key = false, address = false, peerKey = false, endpoint = false;
        BufferedReader r = new BufferedReader(new StringReader(text.startsWith("\uFEFF") ? text.substring(1) : text));
        for (String line; (line = r.readLine()) != null; ) {
            int hash = line.indexOf('#');
            line = (hash >= 0 ? line.substring(0, hash) : line).trim();
            if (line.isEmpty()) continue;
            if (line.startsWith("[")) {
                section = line.toLowerCase(Locale.ROOT);
                if (section.equals("[interface]") || section.equals("[peer]")) out.append(out.length() > 0 ? "\n" : "").append(section.equals("[peer]") ? "[Peer]" : "[Interface]").append('\n');
                continue;
            }
            int eq = line.indexOf('=');
            if (eq < 0) continue;
            String k = line.substring(0, eq).trim().toLowerCase(Locale.ROOT), v = line.substring(eq + 1).trim();
            boolean inter = section.equals("[interface]");
            if (v.isEmpty() || !(inter ? INTERFACE : section.equals("[peer]") ? PEER : new HashSet<String>()).contains(k)) continue;
            out.append(k).append(" = ").append(v).append('\n');
            if (inter) { key |= k.equals("privatekey"); address |= k.equals("address"); }
            else { peerKey |= k.equals("publickey"); endpoint |= k.equals("endpoint"); }
        }
        if (out.length() == 0) throw new IOException("That is not a WireGuard file. If your provider asks which type you want, choose WireGuard, not OpenVPN.");
        if (!key) throw new IOException("That file has no private key in it. Download it again from your VPN provider.");
        if (!address || !peerKey || !endpoint) throw new IOException("That WireGuard file is incomplete. Download it again from your VPN provider.");
        return out.toString();
    }

    /** Limits the VPN to one app. Given the cleaned text, so there is exactly one place to add the line. */
    public static String onlyFor(String clean, String packageName) {
        return clean.replaceFirst("\\[Interface]\n", "[Interface]\nincludedapplications = " + packageName + "\n");
    }

    public static String value(String clean, String key) {
        for (String l : clean.split("\n")) if (l.startsWith(key + " = ")) return l.substring(key.length() + 3);
        return "";
    }

    /** A readable name: from the file name when there is a useful one, otherwise the server's address. */
    public static String name(String fileName, String clean) {
        String n = fileName == null ? "" : fileName.replaceAll(".*[/\\\\]", "").replaceFirst("(?i)\\.(conf|txt)$", "").replaceAll("[\\p{Cntrl}]", "").trim();
        if (n.isEmpty()) { n = value(clean, "endpoint"); int c = n.lastIndexOf(':'); if (c > 0) n = n.substring(0, c); }
        return n.length() > 48 ? n.substring(0, 48) : n;
    }

    private WgConf() { }
}
