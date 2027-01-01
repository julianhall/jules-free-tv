package com.julesfreetv.player;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import com.julesfreetv.player.core.Item;
import com.julesfreetv.player.core.Xmltv;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Guide listings, favourites, recents and resume points. Everything is tagged with the playlist it belongs to. */
public class Store extends SQLiteOpenHelper {
    public static final class Programme {
        public long start, stop;
        public String title = "", desc = "";
    }

    public Store(Context c) { super(c, "tv.db", null, 1); setWriteAheadLoggingEnabled(true); }

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE prog(src TEXT, gen INTEGER, ch TEXT, start INTEGER, stop INTEGER, title TEXT, descr TEXT)");
        d.execSQL("CREATE INDEX prog_i ON prog(src, gen, ch, start)");
        d.execSQL("CREATE INDEX prog_t ON prog(src, gen, start)");
        d.execSQL("CREATE TABLE gens(src TEXT PRIMARY KEY, gen INTEGER, at INTEGER)");
        d.execSQL("CREATE TABLE mark(src TEXT, kind TEXT, k TEXT, at INTEGER, PRIMARY KEY(src, kind, k))");
        d.execSQL("CREATE TABLE progress(src TEXT, k TEXT, pos INTEGER, dur INTEGER, at INTEGER, PRIMARY KEY(src, k))");
    }

    @Override public void onUpgrade(SQLiteDatabase d, int a, int b) { }

    // Guide. A new download fills a new generation and only replaces the old one when it has finished.

    private long gen(String src, String col) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT " + col + " FROM gens WHERE src=?", new String[]{src})) {
            return c.moveToFirst() ? c.getLong(0) : 0;
        }
    }

    public long guideTime(String src) { return gen(src, "at"); }

    public int importGuide(String src, File f, List<Item> channels) throws IOException {
        long now = System.currentTimeMillis();
        SQLiteDatabase d = getWritableDatabase();
        long g = gen(src, "gen") + 1;
        int n;
        d.beginTransactionNonExclusive();
        try (InputStream in = new BufferedInputStream(new FileInputStream(f));
             SQLiteStatement st = d.compileStatement("INSERT INTO prog VALUES(?,?,?,?,?,?,?)")) {
            st.bindString(1, src);
            st.bindLong(2, g);
            n = Xmltv.parse(in, new Xmltv.Wanted(channels), now - 4 * 3600_000L, now + 4 * 86400_000L, (ch, s, e, t, ds) -> {
                st.bindString(3, ch);
                st.bindLong(4, s);
                st.bindLong(5, e);
                st.bindString(6, t);
                st.bindString(7, ds);
                st.executeInsert();
            });
            if (n > 0) {
                d.execSQL("DELETE FROM prog WHERE src=? AND gen<?", new Object[]{src, g});
                d.execSQL("INSERT OR REPLACE INTO gens VALUES(?,?,?)", new Object[]{src, g, now});
                d.setTransactionSuccessful();
            }
        } finally { d.endTransaction(); }
        return n;
    }

    /** What is on now for every channel, keyed by guide channel. */
    public Map<String, Programme> onNow(String src, long now) {
        Map<String, Programme> out = new HashMap<>();
        // Nothing useful runs longer than 12 hours, and the lower bound keeps this query quick.
        try (Cursor c = getReadableDatabase().rawQuery("SELECT ch,start,stop,title,descr FROM prog WHERE src=? AND gen=? AND start>? AND start<=? AND stop>?",
                new String[]{src, "" + gen(src, "gen"), "" + (now - 12 * 3600_000L), "" + now, "" + now})) {
            while (c.moveToNext()) out.put(c.getString(0), read(c, 1));
        }
        return out;
    }

    public List<Programme> listings(String src, Item ch, long from, long to) {
        String g = "" + gen(src, "gen");
        List<Programme> out = ch.epgId.isEmpty() ? new ArrayList<>() : listings(src, g, Xmltv.idKey(ch.epgId), from, to);
        return out.isEmpty() ? listings(src, g, Xmltv.nameKey(ch.name), from, to) : out;
    }

    private List<Programme> listings(String src, String gen, String ch, long from, long to) {
        List<Programme> out = new ArrayList<>();
        try (Cursor c = getReadableDatabase().rawQuery("SELECT start,stop,title,descr FROM prog WHERE src=? AND gen=? AND ch=? AND start<? AND stop>? ORDER BY start",
                new String[]{src, gen, ch, "" + to, "" + from})) {
            long last = 0;
            while (c.moveToNext()) {
                Programme p = read(c, 0);
                if (p.start < last) continue; // overlapping duplicate
                last = p.stop;
                out.add(p);
            }
        }
        return out;
    }

    private static Programme read(Cursor c, int at) {
        Programme p = new Programme();
        p.start = c.getLong(at); p.stop = c.getLong(at + 1); p.title = c.getString(at + 2); p.desc = c.getString(at + 3);
        return p;
    }

    // Favourites ("fav") and recently watched ("recent").

    public List<String> marks(String src, String kind) {
        List<String> out = new ArrayList<>();
        String order = kind.equals("recent") ? " DESC LIMIT 40" : "";
        try (Cursor c = getReadableDatabase().rawQuery("SELECT k FROM mark WHERE src=? AND kind=? ORDER BY at" + order, new String[]{src, kind})) {
            while (c.moveToNext()) out.add(c.getString(0));
        }
        return out;
    }

    public void mark(String src, String kind, String key, boolean on) {
        if (!on) { getWritableDatabase().delete("mark", "src=? AND kind=? AND k=?", new String[]{src, kind, key}); return; }
        ContentValues v = new ContentValues();
        v.put("src", src); v.put("kind", kind); v.put("k", key); v.put("at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("mark", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    /** {position, duration} in milliseconds, or null. */
    public long[] progress(String src, String key) {
        try (Cursor c = getReadableDatabase().rawQuery("SELECT pos,dur FROM progress WHERE src=? AND k=?", new String[]{src, key})) {
            return c.moveToFirst() ? new long[]{c.getLong(0), c.getLong(1)} : null;
        }
    }

    public void saveProgress(String src, String key, long pos, long dur) {
        if (pos < 30_000 || (dur > 0 && pos > dur * 95 / 100)) {
            getWritableDatabase().delete("progress", "src=? AND k=?", new String[]{src, key});
            return;
        }
        ContentValues v = new ContentValues();
        v.put("src", src); v.put("k", key); v.put("pos", pos); v.put("dur", dur); v.put("at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("progress", null, v, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public void forget(String src) {
        for (String t : new String[]{"prog", "gens", "mark", "progress"}) getWritableDatabase().delete(t, "src=?", new String[]{src});
    }
}
