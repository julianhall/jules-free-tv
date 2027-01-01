package com.julesfreetv.player.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;

/** Small downloader. Error messages never include the address, because it can contain the login. */
public final class Http {
    public static void download(String url, String userAgent, File to) throws IOException {
        File tmp = new File(to.getPath() + ".part");
        try (InputStream in = open(url, userAgent); OutputStream out = new FileOutputStream(tmp)) {
            byte[] b = new byte[1 << 16];
            int n;
            long total = 0;
            while ((n = in.read(b)) > 0) { out.write(b, 0, n); total += n; }
            if (total == 0) throw new IOException("The server sent an empty answer.");
        } catch (UnknownHostException e) {
            throw new IOException("Could not find that server. Check the address and your internet connection.");
        } catch (SocketTimeoutException e) {
            throw new IOException("The server took too long to answer.");
        } catch (java.net.ConnectException e) {
            throw new IOException("Could not connect to that server.");
        } finally {
            if (tmp.length() == 0) tmp.delete();
        }
        if (!tmp.renameTo(to)) { to.delete(); if (!tmp.renameTo(to)) throw new IOException("Could not save the download."); }
    }

    private static InputStream open(String address, String userAgent) throws IOException {
        for (int hop = 0; hop < 8; hop++) {
            HttpURLConnection c;
            try { c = (HttpURLConnection) new URL(address).openConnection(); }
            catch (MalformedURLException | ClassCastException e) { throw new IOException("That is not a web address."); }
            c.setConnectTimeout(15_000);
            c.setReadTimeout(60_000);
            c.setInstanceFollowRedirects(false); // so http to https redirects work too
            c.setRequestProperty("User-Agent", userAgent);
            int code = c.getResponseCode();
            if (code >= 300 && code < 400 && c.getHeaderField("Location") != null) {
                address = new URL(new URL(address), c.getHeaderField("Location")).toString();
                c.disconnect();
                continue;
            }
            if (code == 401 || code == 403) throw new IOException("The server refused access (" + code + ").");
            if (code >= 400) throw new IOException("The server answered with error " + code + ".");
            return c.getInputStream();
        }
        throw new IOException("The server redirected too many times.");
    }
}
