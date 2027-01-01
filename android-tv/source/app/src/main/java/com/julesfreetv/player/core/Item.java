package com.julesfreetv.player.core;

import java.util.ArrayList;
import java.util.List;

/** One playable or browsable thing: a channel, a movie, a series or an episode. */
public final class Item {
    public static final int LIVE = 0, MOVIE = 1, SERIES = 2, EPISODE = 3;

    public int type;
    /** Stable within a playlist. Never contains the login, so it is safe to store with favourites. */
    public String id = "";
    public String name = "";
    public String logo = "";
    public String category = "";
    public String epgId = "";
    public String url = "";
    public String plot = "";
    public String info = "";
    public String userAgent = "";
    public String referrer = "";
    public int number, season, episode;
    /** Filled for series that come from an M3U playlist; Xtream series load theirs on demand. */
    public List<Item> episodes;

    public Item(int type) { this.type = type; }

    public String key() { return type + ":" + id; }

    /** Every address worth trying for this item, best first. */
    public List<String> variants(boolean preferHls) {
        List<String> out = new ArrayList<>();
        out.add(url);
        if (type == LIVE && url.contains("/live/") && url.endsWith(".ts")) {
            out.add(preferHls ? 0 : 1, url.substring(0, url.length() - 3) + ".m3u8");
        }
        return out;
    }
}
