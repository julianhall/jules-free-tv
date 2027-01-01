package com.julesfreetv.player.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads M3U/M3U8 playlists line by line, so very large playlists do not need to fit in memory. */
public final class M3uParser {
    public static final class Result {
        public final Catalog live = new Catalog(), movies = new Catalog(), series = new Catalog();
        public String epgUrl = "";
    }

    private static final Pattern EPISODE =
            Pattern.compile("^(.*?)[\\s._-]*\\bS(\\d{1,2})\\s*[._-]?\\s*E(\\d{1,4})\\b[\\s._-]*(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern VOD_FILE =
            Pattern.compile("\\.(mp4|mkv|avi|mov|m4v|wmv|flv|mpg|mpeg|webm)$", Pattern.CASE_INSENSITIVE);

    public static Result parse(Reader in) throws IOException {
        Result r = new Result();
        BufferedReader br = new BufferedReader(in, 1 << 16);
        Map<String, Integer> seen = new HashMap<>();
        Map<String, Item> shows = new HashMap<>();
        Item cur = null;
        String line, group = "", ua = "", ref = "";
        boolean any = false;
        while ((line = br.readLine()) != null) {
            line = line.trim();
            if (line.startsWith("\uFEFF")) line = line.substring(1);
            if (line.isEmpty()) continue;
            if (line.startsWith("#EXTM3U")) {
                any = true;
                Map<String, String> a = attrs(line, 7);
                String e = first(a, "x-tvg-url", "url-tvg", "tvg-url");
                int comma = e.indexOf(",http");
                r.epgUrl = comma > 0 ? e.substring(0, comma) : e;
            } else if (line.startsWith("#EXTINF")) {
                any = true;
                cur = new Item(Item.LIVE);
                int end = titleComma(line);
                Map<String, String> a = attrs(end < 0 ? line : line.substring(0, end), 7);
                String title = end < 0 ? "" : line.substring(end + 1).trim();
                cur.name = title.isEmpty() ? first(a, "tvg-name") : title;
                cur.logo = first(a, "tvg-logo", "logo");
                cur.epgId = first(a, "tvg-id");
                cur.category = first(a, "group-title");
                cur.number = integer(first(a, "tvg-chno", "channel-number"));
                cur.userAgent = first(a, "user-agent", "http-user-agent");
                group = ua = ref = "";
            } else if (line.startsWith("#EXTGRP:")) {
                group = line.substring(8).trim();
            } else if (line.startsWith("#EXTVLCOPT:")) {
                String o = line.substring(11).trim(), l = o.toLowerCase(Locale.ROOT);
                if (l.startsWith("http-user-agent=")) ua = o.substring(16);
                else if (l.startsWith("http-referrer=")) ref = o.substring(14);
            } else if (!line.startsWith("#")) {
                if (cur == null) { if (!line.contains("://")) continue; cur = new Item(Item.LIVE); }
                int pipe = line.indexOf('|');
                if (pipe > 0) {
                    for (String kv : line.substring(pipe + 1).split("&")) {
                        int eq = kv.indexOf('=');
                        if (eq < 0) continue;
                        String k = kv.substring(0, eq).toLowerCase(Locale.ROOT), v = kv.substring(eq + 1);
                        if (k.equals("user-agent")) ua = v; else if (k.equals("referer")) ref = v;
                    }
                    line = line.substring(0, pipe);
                }
                cur.url = line;
                if (cur.name.isEmpty()) cur.name = line.substring(line.lastIndexOf('/') + 1);
                if (cur.category.isEmpty()) cur.category = group;
                if (!ua.isEmpty()) cur.userAgent = ua;
                cur.referrer = ref;
                add(r, cur, seen, shows);
                cur = null;
            }
        }
        if (!any && r.live.items.isEmpty()) throw new IOException("That address did not return an M3U playlist");
        return r;
    }

    private static void add(Result r, Item i, Map<String, Integer> seen, Map<String, Item> shows) {
        String path = i.url;
        int q = path.indexOf('?');
        if (q > 0) path = path.substring(0, q);
        boolean file = VOD_FILE.matcher(path).find();
        Matcher m = EPISODE.matcher(i.name);
        if ((path.contains("/series/") || file) && m.matches() && !m.group(1).trim().isEmpty()) {
            i.type = Item.EPISODE;
            i.season = Integer.parseInt(m.group(2));
            i.episode = Integer.parseInt(m.group(3));
            String show = m.group(1).trim(), sk = i.category + "|" + show.toLowerCase(Locale.ROOT);
            Item s = shows.get(sk);
            if (s == null) {
                s = new Item(Item.SERIES);
                s.id = sk; s.name = show; s.logo = i.logo; s.category = i.category;
                s.episodes = new ArrayList<>();
                shows.put(sk, s);
                r.series.add(s);
            }
            i.id = sk + "|" + i.season + "|" + i.episode;
            i.name = m.group(4).trim().isEmpty() ? "Episode " + i.episode : m.group(4).trim();
            s.episodes.add(i);
            return;
        }
        boolean movie = file || path.contains("/movie/") || path.contains("/series/");
        i.type = movie ? Item.MOVIE : Item.LIVE;
        String id = i.category + "|" + i.name;
        Integer n = seen.get(i.type + id);
        seen.put(i.type + id, n == null ? 1 : n + 1);
        i.id = n == null ? id : id + "#" + n;
        Catalog c = movie ? r.movies : r.live;
        if (!movie && i.number == 0) i.number = c.items.size() + 1;
        c.add(i);
    }

    /** The comma that starts the title: the first one outside quotes. */
    private static int titleComma(String s) {
        boolean quoted = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') quoted = !quoted; else if (c == ',' && !quoted) return i;
        }
        return s.lastIndexOf(',');
    }

    private static Map<String, String> attrs(String s, int from) {
        Map<String, String> out = new HashMap<>();
        int i = from;
        while (true) {
            int eq = s.indexOf('=', i);
            if (eq < 0) return out;
            int k = eq;
            while (k > i && !Character.isWhitespace(s.charAt(k - 1))) k--;
            String key = s.substring(k, eq).toLowerCase(Locale.ROOT);
            int end;
            String val;
            if (eq + 1 < s.length() && s.charAt(eq + 1) == '"') {
                end = s.indexOf('"', eq + 2);
                if (end < 0) end = s.length();
                val = s.substring(eq + 2, end);
                end = Math.min(end + 1, s.length());
            } else {
                end = eq + 1;
                while (end < s.length() && !Character.isWhitespace(s.charAt(end))) end++;
                val = s.substring(eq + 1, end);
            }
            out.put(key, val.trim());
            i = end;
        }
    }

    private static String first(Map<String, String> a, String... keys) {
        for (String k : keys) { String v = a.get(k); if (v != null && !v.isEmpty()) return v; }
        return "";
    }

    private static int integer(String s) {
        try { return Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return 0; }
    }
}
