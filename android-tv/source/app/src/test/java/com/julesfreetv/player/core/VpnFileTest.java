package com.julesfreetv.player.core;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.util.Scanner;

public class VpnFileTest {
    private static final String CONF = "\uFEFF# a comment\n[Interface]\nPrivateKey = aaa=\nAddress = 10.5.0.2/32\nDNS = 103.86.96.100\nPostUp = rm -rf /\nIncludedApplications = other.app\n\n"
            + "[Peer]\nPublicKey = bbb=\nAllowedIPs = 0.0.0.0/0, ::/0\nEndpoint = ca1.example.com:51820\nPersistentKeepalive = 25\n";

    @Test public void cleans() throws Exception {
        String c = WgConf.clean(CONF);
        assertFalse(c.contains("rm -rf"));
        assertFalse(c.contains("other.app"));
        assertEquals("aaa=", WgConf.value(c, "privatekey"));
        assertEquals(c, WgConf.clean(c));
        assertTrue(WgConf.onlyFor(c, "my.app").startsWith("[Interface]\nincludedapplications = my.app\nprivatekey"));
        assertEquals("ca1.nordvpn.com.wg", WgConf.name("C:\\x\\ca1.nordvpn.com.wg.conf", c));
        assertEquals("ca1.example.com", WgConf.name("", c));
    }

    @Test public void explainsBadFiles() {
        for (String s : new String[]{"client\ndev tun\nremote x 1194", "[Interface]\nAddress = 1.1.1.1/32\n[Peer]\nPublicKey=b\nEndpoint=a:1", "[Interface]\nPrivateKey = x\n"})
            try { WgConf.clean(s); fail(s); } catch (IOException e) { assertNotNull(e.getMessage()); }
    }

    private static String http(String url, String post) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(java.net.Proxy.NO_PROXY);
        if (post != null) { c.setDoOutput(true); c.getOutputStream().write(post.getBytes("UTF-8")); }
        InputStream in = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
        try (Scanner s = new Scanner(in, "UTF-8").useDelimiter("\\A")) { return c.getResponseCode() + " " + (s.hasNext() ? s.next() : ""); }
    }

    @Test public void fileDrop() throws Exception {
        String[] got = new String[2];
        FileDrop d = new FileDrop(InetAddress.getByName("127.0.0.1"), "<p>page", (n, t) -> { got[0] = n; got[1] = t; return t.contains("bad") ? "No good" : null; });
        assertEquals("200 <p>page", http(d.url(), null));
        assertTrue(http(d.url() + "?name=my%20file.conf", "hellö").startsWith("200 Sent"));
        assertEquals("my file.conf", got[0]);
        assertEquals("hellö", got[1]);
        assertEquals("422 No good", http(d.url(), "bad"));
        assertTrue(http(d.url() + "x", null).startsWith("404"));
        String wrong = d.url().replace(d.code, "nope");
        for (int i = 0; i < 40; i++) try { http(wrong, null); } catch (IOException closed) { break; }
        try { http(d.url(), null); fail("should have shut down after many wrong codes"); } catch (IOException expected) { }
    }
}
