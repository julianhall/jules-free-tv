package com.julesfreetv.player.core;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * A tiny web page on the home network for sending one small text file to the TV from a phone or
 * computer. It only runs while its screen is open, and the address contains a one-time code.
 */
public final class FileDrop {
    /** Returns null when the file was accepted, or the reason it was not. Called on a background thread. */
    public interface Receiver { String receive(String name, String text); }

    private static final int MAX_BAD = 30;
    private final ServerSocket server;
    private final Receiver receiver;
    private final String page;
    public final String code;
    private int bad;

    public FileDrop(InetAddress address, String page, Receiver receiver) throws IOException {
        this.page = page;
        this.receiver = receiver;
        ServerSocket s;
        try { s = new ServerSocket(8765, 8, address); } catch (IOException e) { s = new ServerSocket(0, 8, address); }
        server = s;
        SecureRandom r = new SecureRandom();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 6; i++) b.append("abcdefghjkmnpqrstuvwxyz23456789".charAt(r.nextInt(31)));
        code = b.toString();
        Thread t = new Thread(this::run, "file-drop");
        t.setDaemon(true);
        t.start();
    }

    public String url() { return "http://" + server.getInetAddress().getHostAddress() + ":" + server.getLocalPort() + "/" + code; }
    public void close() { try { server.close(); } catch (IOException ignored) { } }

    private void run() {
        while (!server.isClosed() && bad < MAX_BAD) {
            try (Socket s = server.accept()) { s.setSoTimeout(5_000); serve(s); } catch (IOException ignored) { } // one bad visitor must not stop the page
        }
        close();
    }

    private void serve(Socket s) throws IOException {
        InputStream in = new BufferedInputStream(s.getInputStream());
        String[] first = line(in).split(" ");
        int length = 0;
        for (String h; !(h = line(in)).isEmpty(); )
            if (h.toLowerCase(Locale.ROOT).startsWith("content-length:")) try { length = Integer.parseInt(h.substring(15).trim()); } catch (NumberFormatException e) { length = -1; }
        String path = first.length > 1 ? first[1] : "", query = "";
        int q = path.indexOf('?');
        if (q >= 0) { query = path.substring(q + 1); path = path.substring(0, q); }
        if (!path.equals("/" + code)) { if (!path.equals("/favicon.ico")) bad++; reply(s, "404 Not Found", "text/plain", "Check the address shown on your TV."); return; }
        if (first[0].equals("GET")) { reply(s, "200 OK", "text/html", page); return; }
        if (!first[0].equals("POST") || length <= 0 || length > WgConf.MAX) { reply(s, "400 Bad Request", "text/plain", "That file is empty or too big."); return; }
        byte[] b = new byte[length];
        for (int n = 0, k; n < length; n += k) if ((k = in.read(b, n, length - n)) < 0) throw new IOException("cut off");
        String name = "";
        try { if (query.startsWith("name=")) name = URLDecoder.decode(query.substring(5), "UTF-8"); } catch (IllegalArgumentException ignored) { }
        String problem = receiver.receive(name, new String(b, StandardCharsets.UTF_8));
        reply(s, problem == null ? "200 OK" : "422 Unprocessable Entity", "text/plain", problem == null ? "Sent. You can go back to your TV." : problem);
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int c; (c = in.read()) >= 0 && c != '\n'; ) { if (b.length() > 8192) throw new IOException("too long"); if (c != '\r') b.append((char) c); }
        return b.toString();
    }

    private static void reply(Socket s, String status, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8\r\nContent-Length: " + b.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        o.write(b);
        o.flush();
    }
}
