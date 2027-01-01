package com.julesfreetv.player.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.Reader;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Addresses and response parsing for the Xtream Codes player API. Providers vary, so parsing is forgiving. */
public final class Xtream {
    public final String base, user, pass;

    public Xtream(String server, String user, String pass) {
        String s = server.trim();
        if (!s.contains("://")) s = "http://" + s;
        int q = s.indexOf('?');
        if (q > 0) s = s.substring(0, q);
        s = s.replaceAll("/(player_api|get|xmltv)\\.php$", "").replaceAll("/+$", "");
        this.base = s;
        this.user = user.trim();
        this.pass = pass.trim();
    }

    /** Recognises an M3U link that is really an Xtream login (…/get.php?username=…&password=…). */
    public static Xtream fromM3uUrl(String url) {
        int p = url.indexOf("/get.php?");
        if (p < 0) return null;
        String u = null, w = null;
        for (String kv : url.substring(p + 9).split("&")) {
            if (kv.startsWith("username=")) u = decode(kv.substring(9));
            if (kv.startsWith("password=")) w = decode(kv.substring(9));
        }
        return u == null || w == null || u.isEmpty() ? null : new Xtream(url.substring(0, p), u, w);
    }

    public String api(String action) {
        return base + "/player_api.php?username=" + enc(user) + "&password=" + enc(pass)
                + (action.isEmpty() ? "" : "&action=" + action);
    }

    public String epgUrl() { return base + "/xmltv.php?username=" + enc(user) + "&password=" + enc(pass); }

    private String stream(String kind, String id, String ext) {
        return base + "/" + kind + "/" + enc(user) + "/" + enc(pass) + "/" + id + "." + ext;
    }

    /** Returns a readable account status, or throws with the reason the login was refused. */
    public static String checkLogin(Reader in) throws IOException {
        JsonObject o;
        try {
            o = JsonParser.parseReader(in).getAsJsonObject().getAsJsonObject("user_info");
        } catch (JsonParseException | IllegalStateException | ClassCastException e) {
            throw new IOException("The server did not answer like an Xtream provider. Check the address.");
        }
        if (o == null || str(o, "auth").equals("0")) throw new IOException("The provider refused this username and password.");
        String status = str(o, "status");
        if (!status.isEmpty() && !status.equalsIgnoreCase("Active"))
            throw new IOException("The provider says this account is " + status.toLowerCase() + ".");
        return str(o, "exp_date");
    }

    public static Map<String, String> categories(Reader in) throws IOException {
        Map<String, String> out = new HashMap<>();
        each(in, o -> out.put(str(o, "category_id"), str(o, "category_name")));
        return out;
    }

    public Catalog live(Reader in, Map<String, String> cats) throws IOException {
        Catalog c = new Catalog();
        each(in, o -> {
            Item i = base(o, Item.LIVE, "stream_id", "stream_icon", cats);
            i.epgId = str(o, "epg_channel_id");
            i.number = integer(str(o, "num"));
            i.url = stream("live", i.id, "ts");
            c.add(i);
        });
        return c;
    }

    public Catalog movies(Reader in, Map<String, String> cats) throws IOException {
        Catalog c = new Catalog();
        each(in, o -> {
            Item i = base(o, Item.MOVIE, "stream_id", "stream_icon", cats);
            i.info = rating(o);
            i.plot = str(o, "plot");
            String ext = str(o, "container_extension");
            i.url = stream("movie", i.id, ext.isEmpty() ? "mp4" : ext);
            c.add(i);
        });
        return c;
    }

    public Catalog series(Reader in, Map<String, String> cats) throws IOException {
        Catalog c = new Catalog();
        each(in, o -> {
            Item i = base(o, Item.SERIES, "series_id", "cover", cats);
            i.plot = str(o, "plot");
            i.info = join(str(o, "releaseDate"), str(o, "genre"), rating(o));
            c.add(i);
        });
        return c;
    }

    /** The plot and a one-line summary from get_vod_info. */
    public static String[] movieInfo(Reader in) {
        JsonElement root = JsonParser.parseReader(in);
        JsonElement e = root.isJsonObject() ? root.getAsJsonObject().get("info") : null;
        if (e == null || !e.isJsonObject()) return new String[]{"", ""};
        JsonObject o = e.getAsJsonObject();
        String plot = str(o, "plot");
        return new String[]{plot.isEmpty() ? str(o, "description") : plot,
                join(str(o, "releasedate"), str(o, "genre"), str(o, "duration"), rating(o))};
    }

    public List<Item> episodes(Reader in, Item show) {
        List<Item> out = new ArrayList<>();
        JsonElement root = JsonParser.parseReader(in);
        JsonElement eps = root.isJsonObject() ? root.getAsJsonObject().get("episodes") : null;
        if (eps == null) return out;
        // Most panels send {"1":[…],"2":[…]}; some send [[…],[…]].
        if (eps.isJsonObject()) {
            for (Map.Entry<String, JsonElement> s : eps.getAsJsonObject().entrySet())
                season(out, s.getValue(), integer(s.getKey()), show);
        } else if (eps.isJsonArray()) {
            int n = 0;
            for (JsonElement s : eps.getAsJsonArray()) season(out, s, ++n, show);
        }
        sortEpisodes(out);
        return out;
    }

    public static void sortEpisodes(List<Item> l) {
        Collections.sort(l, (a, b) -> a.season != b.season
                ? Integer.compare(a.season, b.season) : Integer.compare(a.episode, b.episode));
    }

    private void season(List<Item> out, JsonElement list, int season, Item show) {
        if (!list.isJsonArray()) return;
        JsonArray a = list.getAsJsonArray();
        for (JsonElement e : a) {
            if (!e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            Item i = new Item(Item.EPISODE);
            i.id = str(o, "id");
            if (i.id.isEmpty()) continue;
            i.episode = integer(str(o, "episode_num"));
            i.season = str(o, "season").isEmpty() ? season : integer(str(o, "season"));
            i.name = str(o, "title");
            if (i.name.isEmpty()) i.name = "Episode " + i.episode;
            i.category = show.name;
            i.logo = show.logo;
            JsonElement info = o.get("info");
            if (info != null && info.isJsonObject()) {
                i.plot = str(info.getAsJsonObject(), "plot");
                i.info = str(info.getAsJsonObject(), "duration");
                String img = str(info.getAsJsonObject(), "movie_image");
                if (!img.isEmpty()) i.logo = img;
            }
            String ext = str(o, "container_extension");
            i.url = stream("series", i.id, ext.isEmpty() ? "mp4" : ext);
            out.add(i);
        }
    }

    private interface Each { void accept(JsonObject o); }

    /** Streams an array one object at a time; lists of 100,000 movies are common. */
    private static void each(Reader in, Each f) throws IOException {
        JsonReader r = new JsonReader(in);
        try {
            JsonToken t = r.peek();
            if (t == JsonToken.BEGIN_ARRAY) {
                r.beginArray();
                while (r.hasNext()) {
                    JsonElement e = JsonParser.parseReader(r);
                    if (e.isJsonObject()) f.accept(e.getAsJsonObject());
                }
            } else if (t == JsonToken.BEGIN_OBJECT) {
                // Some panels send {"0":{…},"1":{…}}, and a refused login sends {"user_info":{"auth":0}}.
                r.beginObject();
                while (r.hasNext()) {
                    String name = r.nextName();
                    JsonElement e = JsonParser.parseReader(r);
                    if (name.equals("user_info")) throw new IOException("The provider refused this username and password.");
                    if (e.isJsonObject()) f.accept(e.getAsJsonObject());
                }
            }
        } catch (JsonParseException | IllegalStateException e) {
            throw new IOException("The provider sent a list this app could not read.", e);
        }
    }

    private static Item base(JsonObject o, int type, String idField, String logoField, Map<String, String> cats) {
        Item i = new Item(type);
        i.id = str(o, idField);
        i.name = str(o, "name");
        i.logo = str(o, logoField);
        String c = cats.get(str(o, "category_id"));
        i.category = c == null ? "" : c;
        return i;
    }

    private static String rating(JsonObject o) {
        String r = str(o, "rating");
        return r.isEmpty() || r.equals("0") || r.equals("0.0") ? "" : "★ " + r;
    }

    private static String join(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) if (!p.isEmpty()) b.append(b.length() > 0 ? "  ·  " : "").append(p);
        return b.toString();
    }

    static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e == null || !e.isJsonPrimitive() ? "" : e.getAsString().trim();
    }

    static int integer(String s) {
        try { return (int) Double.parseDouble(s); } catch (NumberFormatException e) { return 0; }
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8").replace("+", "%20"); }
        catch (UnsupportedEncodingException e) { throw new AssertionError(e); }
    }

    private static String decode(String s) {
        try { return java.net.URLDecoder.decode(s, "UTF-8"); }
        catch (UnsupportedEncodingException | IllegalArgumentException e) { return s; }
    }
}
