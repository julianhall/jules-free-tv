package com.julesfreetv.player.core;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

/** Streams an XMLTV guide, keeping only programmes for channels that are in the playlist. */
public final class Xmltv {
    public interface Sink { void programme(String channelKey, long start, long stop, String title, String desc); }

    /** What to keep: guide ids from the playlist, plus channel names for channels whose id is missing or wrong. */
    public static final class Wanted {
        final Set<String> ids = new HashSet<>(), names = new HashSet<>();
        public Wanted(List<Item> channels) {
            for (Item i : channels) {
                if (!i.epgId.isEmpty()) ids.add(idKey(i.epgId));
                String n = nameKey(i.name);
                if (!n.isEmpty()) names.add(n);
            }
        }
    }

    public static String idKey(String id) { return id.trim().toLowerCase(Locale.ROOT); }

    /** "US: Fox News HD" and "fox news" give the same key. */
    public static String nameKey(String name) {
        String s = name.toLowerCase(Locale.ROOT).replaceFirst("^\\s*[\\[(|]?[a-z]{2,3}[\\])]?\\s*[:|]\\s*", "");
        s = s.replaceAll("\\b(hd|fhd|uhd|sd|4k|hevc|h265|1080p|720p|raw)\\b", " ").replaceAll("[^\\p{L}\\p{N}+]", "");
        return s.isEmpty() ? "" : "n:" + s;
    }

    /** Returns the number of programmes kept. */
    public static int parse(InputStream raw, Wanted wanted, long from, long to, Sink sink) throws IOException {
        BufferedInputStream in = new BufferedInputStream(raw, 1 << 16);
        in.mark(4);
        int a = in.read(), b = in.read();
        in.reset();
        InputStream src = a == 0x1f && b == 0x8b ? new GZIPInputStream(in, 1 << 16) : in;
        Handler h = new Handler(wanted, from, to, sink);
        try {
            SAXParserFactory.newInstance().newSAXParser().parse(new InputSource(src), h);
        } catch (SAXParseException e) {
            // Provider guides are often cut off or contain a stray character. Keep what was read.
            if (h.count == 0) throw new IOException("The guide could not be read: " + e.getMessage(), e);
        } catch (SAXException | ParserConfigurationException e) {
            throw new IOException("The guide could not be read", e);
        }
        return h.count;
    }

    private static final class Handler extends DefaultHandler {
        final Wanted wanted; final long from, to; final Sink sink;
        final Map<String, String> alias = new HashMap<>();
        final StringBuilder text = new StringBuilder();
        boolean grab;
        String channel, key, title, desc;
        long start, stop;
        int count;

        Handler(Wanted w, long from, long to, Sink s) { wanted = w; this.from = from; this.to = to; sink = s; }

        @Override public InputSource resolveEntity(String p, String s) { return new InputSource(new StringReader("")); }
        @Override public void fatalError(SAXParseException e) throws SAXException { throw e; }

        @Override public void startElement(String u, String l, String q, Attributes at) {
            String n = q.isEmpty() ? l : q;
            text.setLength(0);
            if (n.equals("channel")) {
                channel = at.getValue("id");
            } else if (n.equals("display-name")) {
                grab = channel != null;
            } else if (n.equals("programme")) {
                String id = at.getValue("channel");
                id = id == null ? "" : idKey(id);
                key = wanted.ids.contains(id) ? id : alias.get(id);
                title = desc = "";
                if (key != null) {
                    start = time(at.getValue("start"));
                    stop = time(at.getValue("stop"));
                    if (stop <= start) stop = start + 30 * 60_000L;
                    if (start == 0 || stop < from || start > to) key = null;
                }
            } else {
                grab = key != null && (n.equals("title") || n.equals("desc"));
            }
        }

        @Override public void characters(char[] c, int s, int n) { if (grab) text.append(c, s, n); }

        @Override public void endElement(String u, String l, String q) {
            String n = q.isEmpty() ? l : q;
            if (n.equals("display-name") && channel != null) {
                String k = nameKey(text.toString());
                if (wanted.names.contains(k) && !alias.containsKey(idKey(channel))) alias.put(idKey(channel), k);
            } else if (n.equals("channel")) {
                channel = null;
            } else if (key != null && n.equals("title") && title.isEmpty()) {
                title = text.toString().trim();
            } else if (key != null && n.equals("desc") && desc.isEmpty()) {
                desc = text.toString().trim();
            } else if (n.equals("programme")) {
                if (key != null) { sink.programme(key, start, stop, title.isEmpty() ? "No title" : title, desc); count++; }
                key = null;
            }
            grab = false;
        }
    }

    /** "20270101183000 -0500" to epoch milliseconds; 0 when unreadable. A missing zone means UTC. */
    public static long time(String s) {
        if (s == null) return 0;
        s = s.trim();
        int d = 0;
        while (d < s.length() && d < 14 && Character.isDigit(s.charAt(d))) d++;
        if (d < 8) return 0;
        try {
            int y = num(s, 0, 4), mo = num(s, 4, 6), da = num(s, 6, 8);
            int h = d >= 10 ? num(s, 8, 10) : 0, mi = d >= 12 ? num(s, 10, 12) : 0, se = d >= 14 ? num(s, 12, 14) : 0;
            long days = days(y, mo, da);
            long t = ((days * 24 + h) * 60 + mi) * 60 + se;
            String z = s.substring(d).trim().replace(":", "");
            if (z.length() >= 5 && (z.charAt(0) == '+' || z.charAt(0) == '-')) {
                int off = (num(z, 1, 3) * 60 + num(z, 3, 5)) * 60;
                t -= z.charAt(0) == '-' ? -off : off;
            }
            return t * 1000;
        } catch (NumberFormatException e) { return 0; }
    }

    private static int num(String s, int a, int b) { return Integer.parseInt(s.substring(a, b)); }

    /** Days since 1970-01-01 (civil calendar). */
    private static long days(int y, int m, int d) {
        y -= m <= 2 ? 1 : 0;
        long era = Math.floorDiv(y, 400);
        int yoe = (int) (y - era * 400), doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
        return era * 146097 + yoe * 365L + yoe / 4 - yoe / 100 + doy - 719468;
    }
}
