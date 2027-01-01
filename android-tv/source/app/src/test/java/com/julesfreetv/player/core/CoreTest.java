package com.julesfreetv.player.core;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

public class CoreTest {
    @Test public void m3u() throws Exception {
        M3uParser.Result r = M3uParser.parse(new StringReader("\uFEFF#EXTM3U url-tvg=\"http://e/x.xml.gz\"\n"
                + "#EXTINF:-1 tvg-id=\"fox.us\" tvg-logo=\"http://l/a.png\" group-title=\"News, US\",US: Fox, News\r\n"
                + "#EXTVLCOPT:http-user-agent=VLC/3\nhttp://h/live/u/p/1.ts\n"
                + "#EXTINF:-1,Plain\n#EXTGRP:Misc\nhttp://h/2|User-Agent=Foo&Referer=http://r\n"
                + "#EXTINF:-1,Plain\n#EXTGRP:Misc\nhttp://h/3\n"
                + "#EXTINF:-1 group-title=\"Films\",Big Film (2020)\nhttp://h/movie/u/p/9.mkv\n"
                + "#EXTINF:-1 group-title=\"Shows\",My Show S02E03 The One\nhttp://h/series/u/p/10.mp4\n"
                + "#EXTINF:-1 group-title=\"Shows\",My Show S02 E04\nhttp://h/series/u/p/11.mp4\n"));
        assertEquals("http://e/x.xml.gz", r.epgUrl);
        assertEquals(3, r.live.items.size());
        Item f = r.live.items.get(0);
        assertEquals("US: Fox, News", f.name);
        assertEquals("News, US", f.category);
        assertEquals("fox.us", f.epgId);
        assertEquals("VLC/3", f.userAgent);
        assertEquals(Arrays.asList("http://h/live/u/p/1.ts", "http://h/live/u/p/1.m3u8"), f.variants(false));
        Item p = r.live.items.get(1);
        assertEquals("http://h/2", p.url);
        assertEquals("Foo", p.userAgent);
        assertEquals("http://r", p.referrer);
        assertEquals("Misc", p.category);
        assertNotEquals(p.key(), r.live.items.get(2).key());
        assertEquals("Big Film (2020)", r.movies.items.get(0).name);
        assertEquals(1, r.series.items.size());
        assertEquals(2, r.series.items.get(0).episodes.size());
        assertEquals("The One", r.series.items.get(0).episodes.get(0).name);
        assertEquals("Episode 4", r.series.items.get(0).episodes.get(1).name);
    }

    @Test(expected = IOException.class) public void m3uRejectsHtml() throws Exception {
        M3uParser.parse(new StringReader("<html>nope</html>"));
    }

    @Test public void xtream() throws Exception {
        Xtream x = Xtream.fromM3uUrl("http://h:8080/get.php?username=u&password=p%40&type=m3u_plus");
        assertEquals("http://h:8080/xmltv.php?username=u&password=p%40", x.epgUrl());
        assertEquals("http://h:8080", new Xtream("h:8080/player_api.php", "u", "p").base);
        Map<String, String> c = Xtream.categories(new StringReader("[{\"category_id\":\"5\",\"category_name\":\"News\"}]"));
        Catalog l = x.live(new StringReader("[{\"num\":1,\"name\":\"A\",\"stream_id\":77,\"stream_icon\":null,"
                + "\"epg_channel_id\":\"a.us\",\"category_id\":5},{\"num\":\"2\",\"name\":\"B\",\"stream_id\":\"78\",\"category_id\":null}]"), c);
        assertEquals("http://h:8080/live/u/p%40/77.ts", l.items.get(0).url);
        assertEquals("News", l.items.get(0).category);
        assertEquals("Other", l.items.get(1).category);
        assertEquals(2, l.items.get(1).number);
        Item show = new Item(Item.SERIES);
        String ep = "[{\"id\":\"%d\",\"episode_num\":%d,\"title\":\"T\",\"container_extension\":\"mkv\",\"info\":[]}]";
        List<Item> e = x.episodes(new StringReader("{\"episodes\":{\"2\":" + String.format(ep, 9, 1) + ",\"1\":" + String.format(ep, 8, 1) + "}}"), show);
        assertEquals("http://h:8080/series/u/p%40/8.mkv", e.get(0).url);
        assertEquals(2, x.episodes(new StringReader("{\"episodes\":[" + String.format(ep, 9, 1) + "," + String.format(ep, 8, 1) + "]}"), show).size());
        try { Xtream.checkLogin(new StringReader("{\"user_info\":{\"auth\":0}}")); fail(); } catch (IOException ok) { }
        try { Xtream.checkLogin(new StringReader("<html>")); fail(); } catch (IOException ok) { }
        try { Xtream.checkLogin(new StringReader("{\"user_info\":{\"auth\":1,\"status\":\"Expired\"}}")); fail(); } catch (IOException ok) { }
        assertEquals("1800000000", Xtream.checkLogin(new StringReader("{\"user_info\":{\"auth\":1,\"status\":\"Active\",\"exp_date\":\"1800000000\"}}")));
    }

    @Test public void xmltvTimes() {
        assertEquals(1798828200000L, Xmltv.time("20270101183000 +0000"));
        assertEquals(1798828200000L, Xmltv.time("20270101133000 -0500"));
        assertEquals(1798828200000L, Xmltv.time("20270101183000"));
        assertEquals(0, Xmltv.time("soon"));
        assertEquals(Xmltv.nameKey("Fox News"), Xmltv.nameKey("US: Fox News HD"));
    }

    @Test public void xmltv() throws Exception {
        Item a = new Item(Item.LIVE); a.epgId = "A.us"; a.name = "Alpha";
        Item b = new Item(Item.LIVE); b.name = "UK | Beta FHD";
        String xml = "<?xml version=\"1.0\"?><!DOCTYPE tv SYSTEM \"xmltv.dtd\"><tv>"
                + "<channel id=\"a.us\"><display-name>Alpha</display-name></channel>"
                + "<channel id=\"b.uk\"><display-name>Beta</display-name></channel>"
                + "<programme start=\"20270101180000 +0000\" stop=\"20270101190000 +0000\" channel=\"a.us\"><title>Q&amp;A</title><desc>D</desc></programme>"
                + "<programme start=\"20270101180000 +0000\" stop=\"20270101190000 +0000\" channel=\"b.uk\"><title>BB</title></programme>"
                + "<programme start=\"20270101180000 +0000\" stop=\"20270101190000 +0000\" channel=\"zz\"><title>no</title></programme>"
                + "<programme start=\"20260101180000 +0000\" stop=\"20260101190000 +0000\" channel=\"a.us\"><title>old</title></programme>";
        ByteArrayOutputStream z = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(z)) { g.write(xml.getBytes("UTF-8")); } // deliberately cut off
        List<String> got = new ArrayList<>();
        long now = 1798828200000L;
        int n = Xmltv.parse(new ByteArrayInputStream(z.toByteArray()), new Xmltv.Wanted(Arrays.asList(a, b)),
                now - 3600_000, now + 3600_000, (k, s, e, t, d) -> got.add(k + "=" + t + "/" + d));
        assertEquals(2, n);
        assertEquals(Arrays.asList("a.us=Q&A/D", "n:beta=BB/"), got);
    }

    /** Runs the detector once a second and returns the second of each restart. */
    private interface Feed { long[] at(int second); } // {playing, position, frames}
    private static List<Integer> run(int seconds, Feed f) {
        HangDetector d = new HangDetector(10_000, 1000);
        List<Integer> out = new ArrayList<>();
        for (int s = 0; s < seconds; s++) {
            long[] v = f.at(s);
            if (d.tick(1000 + s * 1000L, true, v[0] == 1, v[1], v[2]) == HangDetector.RESTART) out.add(s);
        }
        return out;
    }

    @Test public void healthyStreamIsLeftAlone() {
        assertTrue(run(3600, s -> new long[]{1, s * 1000L, s * 30L}).isEmpty());
        assertTrue("radio has no frames", run(600, s -> new long[]{1, s * 1000L, -1}).isEmpty());
        assertTrue("short rebuffer", run(300, s -> s % 20 < 5 ? new long[]{0, s / 20 * 1000L, 5} : new long[]{1, s * 1000L, s}).isEmpty());
    }

    @Test public void restartsWhenBufferingForever() {
        assertEquals(Integer.valueOf(39), run(60, s -> s < 30 ? new long[]{1, s * 1000L, s} : new long[]{0, 30_000, 30}).get(0));
    }

    @Test public void restartsWhenClockStops() {
        assertEquals(Integer.valueOf(39), run(60, s -> s < 30 ? new long[]{1, s * 1000L, s} : new long[]{1, 29_000, 30}).get(0));
    }

    @Test public void restartsWhenPictureFreezesButSoundContinues() {
        int first = run(60, s -> new long[]{1, s * 1000L, Math.min(s, 30)}).get(0);
        assertTrue("" + first, first > 40 && first < 46);
    }

    @Test public void keepsTryingWithLongerGaps() {
        List<Integer> r = run(600, s -> new long[]{0, 0, -1});
        assertEquals(Integer.valueOf(20), r.get(0));
        assertTrue(r.size() > 8);
        assertTrue(r.get(7) - r.get(6) > r.get(1) - r.get(0));
    }

    @Test public void pauseIsNotAHang() {
        HangDetector d = new HangDetector(10_000, 0);
        d.tick(0, true, true, 0, 0); d.tick(1000, true, true, 1000, 30);
        for (int s = 2; s < 600; s++) assertEquals(0, d.tick(s * 1000L, false, false, 1000, 30));
        assertEquals(0, d.tick(600_000, true, false, 1000, 30));
        assertEquals(0, d.tick(605_000, true, false, 1000, 30));
    }

    @Test public void errorRestartsAtOnceThenBacksOff() {
        HangDetector d = new HangDetector(10_000, 0);
        d.failed(1000);
        assertEquals(HangDetector.RESTART, d.tick(1000, true, false, 0, -1));
        d.failed(1500);
        assertEquals(0, d.tick(2000, true, false, 0, -1));
        assertEquals(HangDetector.RESTART, d.tick(3500, true, false, 0, -1));
        assertEquals(2, d.restarts());
    }
}
