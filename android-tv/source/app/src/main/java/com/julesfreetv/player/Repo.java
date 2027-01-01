package com.julesfreetv.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import com.google.gson.Gson;
import com.julesfreetv.player.core.Catalog;
import com.julesfreetv.player.core.Http;
import com.julesfreetv.player.core.Item;
import com.julesfreetv.player.core.M3uParser;
import com.julesfreetv.player.core.Xmltv;
import com.julesfreetv.player.core.Xtream;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Holds the active playlist and everything loaded from it. Public fields are only touched on the main thread. */
public class Repo {
    /** One saved playlist. Stored in the app's private storage and sent nowhere except to that provider. */
    public static final class Source {
        public String id = "", name = "", server = "", user = "", pass = "", m3u = "", epg = "";
        public boolean isXtream() { return m3u.isEmpty(); }
    }

    public interface Listener { void onRepoChanged(); }
    public interface Done<T> { void done(T result, String error); }
    public interface Job<T> { T run() throws Exception; }

    static final long LIST_AGE = 24 * 3600_000L, GUIDE_AGE = 12 * 3600_000L;
    static final Gson GSON = new Gson();

    public final SharedPreferences prefs;
    public final Store store;
    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newFixedThreadPool(2), disk = Executors.newSingleThreadExecutor();
    private final Set<Listener> listeners = new HashSet<>();

    public List<Source> sources = new ArrayList<>();
    public Source source;
    /** live, movies, series; null until loaded. */
    public final Catalog[] catalogs = new Catalog[3];
    public final String[] errors = new String[3];
    private final boolean[] loading = new boolean[3];
    public String guideStatus = "";
    public boolean guideLoading;
    private String playlistEpg = "";
    public Map<String, Store.Programme> now = new HashMap<>();
    public List<String> favourites = new ArrayList<>();
    private int epoch;

    /** What the player or the details page should open. Passed here because lists can be too big for an Intent. */
    public List<Item> queue = Collections.emptyList();
    public int queueIndex;
    public Item selected;

    /** True while the app waits for the VPN. Nothing is loaded from the provider until it is cleared. */
    public boolean hold;

    public Repo(Context c) {
        app = c.getApplicationContext();
        prefs = app.getSharedPreferences("tv", Context.MODE_PRIVATE);
        store = new Store(app);
        try {
            Source[] l = GSON.fromJson(prefs.getString("sources", "[]"), Source[].class);
            if (l != null) for (Source s : l) if (s != null && s.id != null && !s.id.isEmpty()) sources.add(s);
        } catch (RuntimeException e) { sources.clear(); } // unreadable settings must not stop the app from opening
        String active = prefs.getString("active", "");
        for (Source s : sources) if (s.id.equals(active)) source = s;
        if (source == null && !sources.isEmpty()) source = sources.get(0);
    }

    public void listen(Listener l) { listeners.add(l); }
    public void unlisten(Listener l) { listeners.remove(l); }
    private void changed() { for (Listener l : new ArrayList<>(listeners)) l.onRepoChanged(); }

    public <T> void background(Job<T> job, Done<T> done) { run(disk, job, done); }

    private <T> void run(ExecutorService ex, Job<T> job, Done<T> done) {
        ex.execute(() -> {
            T r = null;
            String err = null;
            try { r = job.run(); }
            catch (IOException e) { err = e.getMessage() == null ? "The connection was interrupted." : e.getMessage(); }
            catch (OutOfMemoryError e) { err = "This playlist is too large for this device."; }
            catch (Exception e) { err = "Something in the provider's answer could not be read."; }
            final T fr = r;
            final String fe = err;
            main.post(() -> done.done(fr, fe));
        });
    }

    public String userAgent() {
        String ua = prefs.getString("ua", "");
        return ua.isEmpty() ? "JulesFreeTV/1.0 (Android TV)" : ua;
    }

    // Playlists

    private void saveSources() {
        prefs.edit().putString("sources", GSON.toJson(sources)).putString("active", source == null ? "" : source.id).apply();
    }

    public void activate(Source s) {
        source = s;
        saveSources();
        epoch++;
        Arrays.fill(catalogs, null);
        Arrays.fill(errors, null);
        Arrays.fill(loading, false);
        now = new HashMap<>();
        favourites = new ArrayList<>();
        playlistEpg = guideStatus = "";
        guideLoading = false;
        start();
        changed();
    }

    /** Checks the login or playlist with the provider, and only then saves it. */
    public void check(Source s, Done<String> done) {
        run(net, () -> {
            File f = file(s, "check");
            try {
                if (s.isXtream()) {
                    Http.download(xtream(s).api(""), userAgent(), f);
                    try (Reader r = open(f)) { Xtream.checkLogin(r); }
                } else {
                    Http.download(s.m3u, userAgent(), f);
                    try (Reader r = open(f)) { M3uParser.parse(r); }
                    f.renameTo(file(s, "m3u"));
                }
                return "";
            } finally { f.delete(); }
        }, done);
    }

    public void save(Source s) {
        boolean known = false;
        for (int i = 0; i < sources.size(); i++) if (sources.get(i).id.equals(s.id)) { sources.set(i, s); known = true; }
        if (!known) sources.add(s);
        for (String k : new String[]{"live", "movies", "series", "livecats", "moviescats", "seriescats"}) file(s, k).delete();
        activate(s);
    }

    public void remove(Source s) {
        sources.remove(s);
        File[] fs = app.getFilesDir().listFiles((d, n) -> n.startsWith(s.id + "."));
        if (fs != null) for (File f : fs) f.delete();
        background(() -> { store.forget(s.id); return null; }, (r, e) -> { });
        if (source == s) activate(sources.isEmpty() ? null : sources.get(0)); else { saveSources(); changed(); }
    }

    private static Xtream xtream(Source s) { return new Xtream(s.server, s.user, s.pass); }
    private File file(Source s, String what) { return new File(app.getFilesDir(), s.id + "." + what); }
    private static Reader open(File f) throws IOException {
        return new BufferedReader(new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8), 1 << 16);
    }

    // Loading

    /** Loads channels straight away. Movies and series load when their page is first opened. */
    public void start() {
        if (source == null || hold) return;
        final Source s = source;
        background(() -> store.marks(s.id, "fav"), (r, e) -> { if (r != null && s == source) { favourites = r; changed(); } });
        load(Item.LIVE, false);
    }

    /** Uses the saved copy when the provider is down, so a provider outage does not empty the app. */
    private File fetch(Source s, String what, String url, boolean force) throws IOException {
        File f = file(s, what);
        if (!force && f.exists() && System.currentTimeMillis() - f.lastModified() < LIST_AGE) return f;
        try { Http.download(url, userAgent(), f); }
        catch (IOException e) { if (!f.exists()) throw e; }
        return f;
    }

    public boolean isLoading(int type) { return loading[type]; }

    public void load(int type, boolean force) {
        if (source == null || hold || loading[type] || (catalogs[type] != null && !force)) return;
        final Source s = source;
        final int ep = epoch;
        final boolean xt = s.isXtream();
        for (int t = 0; t < 3; t++) if (t == type || !xt) { loading[t] = true; errors[t] = null; }
        run(net, () -> {
            Catalog[] out = new Catalog[3];
            String epg = "";
            if (xt) {
                Xtream x = xtream(s);
                String name = new String[]{"live", "movies", "series"}[type];
                String act = new String[]{"live", "vod", "series"}[type];
                File cats = fetch(s, name + "cats", x.api("get_" + act + "_categories"), force);
                File list = fetch(s, name, x.api(type == Item.SERIES ? "get_series" : "get_" + act + "_streams"), force);
                Map<String, String> cm;
                try (Reader r = open(cats)) { cm = Xtream.categories(r); }
                catch (IOException e) { cats.delete(); throw e; }
                try (Reader r = open(list)) {
                    out[type] = type == Item.LIVE ? x.live(r, cm) : type == Item.MOVIE ? x.movies(r, cm) : x.series(r, cm);
                } catch (IOException e) { list.delete(); throw e; }
                epg = x.epgUrl();
            } else {
                File f = fetch(s, "m3u", s.m3u, force);
                M3uParser.Result r;
                try (Reader in = open(f)) { r = M3uParser.parse(in); }
                catch (IOException e) { f.delete(); throw e; }
                out[0] = r.live; out[1] = r.movies; out[2] = r.series;
                epg = r.epgUrl;
                Xtream x = Xtream.fromM3uUrl(s.m3u);
                if (epg.isEmpty() && x != null) epg = x.epgUrl();
            }
            return new Object[]{out, epg};
        }, (r, err) -> {
            if (ep != epoch) return;
            for (int t = 0; t < 3; t++) if (t == type || !xt) {
                loading[t] = false;
                errors[t] = err;
                if (r != null) catalogs[t] = ((Catalog[]) r[0])[t];
            }
            if (r != null && !((String) r[1]).isEmpty()) playlistEpg = (String) r[1];
            changed();
            if (r != null && type == Item.LIVE) { refreshNow(); loadGuide(force); }
        });
        changed();
    }

    public void loadGuide(boolean force) {
        if (source == null || hold || guideLoading || catalogs[0] == null) return;
        final Source s = source;
        final int ep = epoch;
        final String url = s.epg.isEmpty() ? playlistEpg : s.epg;
        final List<Item> channels = catalogs[0].items;
        if (url.isEmpty()) { guideStatus = "This playlist has no guide address. You can add one in Settings."; changed(); return; }
        guideLoading = true;
        guideStatus = "Checking the guide…";
        run(net, () -> {
            if (!force && System.currentTimeMillis() - store.guideTime(s.id) < GUIDE_AGE) return -1;
            File f = file(s, "epg");
            try { Http.download(url, userAgent(), f); return store.importGuide(s.id, f, channels); }
            finally { f.delete(); }
        }, (n, err) -> {
            if (ep != epoch) return;
            guideLoading = false;
            guideStatus = err != null ? "Guide download failed. " + err
                    : n == 0 ? "The guide has no listings that match your channels." : "";
            refreshNow();
            changed();
        });
        changed();
    }

    /** Refreshes what is on now. Called every minute by the main screen. */
    public void refreshNow() {
        if (source == null) return;
        final Source s = source;
        background(() -> store.onNow(s.id, System.currentTimeMillis()), (r, e) -> {
            if (r != null && s == source) { now = r; changed(); }
        });
        if (catalogs[0] != null && !guideLoading && guideStatus.isEmpty()) {
            background(() -> store.guideTime(s.id), (t, e) -> {
                if (t != null && t > 0 && System.currentTimeMillis() - t > GUIDE_AGE && s == source) loadGuide(false);
            });
        }
    }

    public Store.Programme onNow(Item ch) {
        Store.Programme p = ch.epgId.isEmpty() ? null : now.get(Xmltv.idKey(ch.epgId));
        if (p == null) p = now.get(Xmltv.nameKey(ch.name));
        return p != null && p.stop > System.currentTimeMillis() ? p : null;
    }

    public void episodes(Item show, Done<List<Item>> done) {
        if (show.episodes != null) { Xtream.sortEpisodes(show.episodes); done.done(show.episodes, null); return; }
        final Source s = source;
        run(net, () -> {
            File f = file(s, "show");
            synchronized (Repo.this) {
                Http.download(xtream(s).api("get_series_info&series_id=" + show.id), userAgent(), f);
                try (Reader r = open(f)) { return xtream(s).episodes(r, show); } finally { f.delete(); }
            }
        }, (r, e) -> { if (r != null) show.episodes = r; done.done(r, e); });
    }

    public void movieInfo(Item m, Done<String[]> done) {
        final Source s = source;
        if (!s.isXtream()) return;
        run(net, () -> {
            File f = file(s, "movie");
            synchronized (Repo.this) {
                Http.download(xtream(s).api("get_vod_info&vod_id=" + m.id), userAgent(), f);
                try (Reader r = open(f)) { return Xtream.movieInfo(r); } finally { f.delete(); }
            }
        }, done);
    }

    public boolean isFavourite(Item i) { return favourites.contains(i.key()); }

    public boolean toggleFavourite(Item i) {
        final boolean on = !favourites.remove(i.key());
        if (on) favourites.add(i.key());
        final Source s = source;
        background(() -> { store.mark(s.id, "fav", i.key(), on); return null; }, (r, e) -> { });
        changed();
        return on;
    }
}
