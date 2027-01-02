package com.julesfreetv.player;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.datasource.TransferListener;
import androidx.media3.exoplayer.DecoderCounters;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import com.julesfreetv.player.core.HangDetector;
import com.julesfreetv.player.core.Item;
import com.julesfreetv.player.core.StandIn;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Full-screen playback for channels, movies and episodes.
 *
 * A HangDetector watches the stream once a second. When it says the stream has hung, the stream is
 * opened again: live channels rejoin at the live moment, movies carry on from where they stopped.
 * A StandIn does the same for a channel the provider has swapped for a "back soon" video.
 */
@OptIn(markerClass = UnstableApi.class)
public class PlayerActivity extends Activity implements Player.Listener, Vpn.Listener {
    private static final int MOVIE_TRIES = 8;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private List<Item> queue = Collections.emptyList();
    private int index, previous = -1, variant, aspect;
    private Item item;
    private String src;
    private ExoPlayer player;
    private HangDetector hang;
    private StandIn standIn;
    private int goodVariant; // the stream format that has worked on this channel, or -1
    private long playedSince;
    private Arrivals arrivals;
    private boolean forceHls, resume, recorded, gaveUp, started, longOk;
    private long openedAt, lastSave, position = C.TIME_UNSET, seekTo = C.TIME_UNSET;
    private String digits = "", playerIdentity = "";

    private PlayerView video;
    private LinearLayout info, touchBar;
    private TextView title, sub, times, next, note, number, pauseButton;
    private ProgressBar bar;
    private View spinner;
    private FrameLayout side;
    private ListPane<Item> channels;
    private ListPane<String[]> options;
    private final List<Runnable> actions = new ArrayList<>();

    private final Runnable tick = this::tick, hideInfo = this::hideInfo, tuneDigits = this::tuneDigits, commitSeek = this::commitSeek, reopen = () -> start(true);

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        build();
        take(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); take(i); if (started) open(index); }

    private void take(Intent i) {
        queue = App.repo.queue;
        index = App.repo.queueIndex;
        previous = -1;
        resume = i.getBooleanExtra("resume", true);
        if (queue.isEmpty() || App.repo.source == null) { finish(); return; }
        src = App.repo.source.id;
        channels.setItems(live() ? queue : Collections.emptyList());
    }

    private boolean live() { return queue.get(index).type == Item.LIVE; }

    // Screen layout

    private void build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        video = new PlayerView(this);
        video.setUseController(false);
        video.setFocusable(false);
        video.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        video.setShutterBackgroundColor(0xFF000000);
        video.setKeepContentOnPlayerReset(true); // holds the last picture while a hung stream restarts
        root.addView(video);

        ProgressBar sp = new ProgressBar(this);
        sp.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        spinner = sp;
        root.addView(sp, Ui.at(Ui.dp(this, 56), Ui.dp(this, 56), Gravity.CENTER));

        note = Ui.text(this, 16, Ui.TEXT, false);
        note.setBackground(Ui.box(this, 0xE613272A, 8));
        note.setPadding(Ui.dp(this, 18), Ui.dp(this, 12), Ui.dp(this, 18), Ui.dp(this, 12));
        note.setVisibility(View.GONE);
        note.setMaxWidth(Ui.dp(this, 560));
        FrameLayout.LayoutParams np = Ui.at(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        np.topMargin = Ui.dp(this, 32);
        root.addView(note, np);

        number = Ui.text(this, 44, Ui.ACCENT, true);
        number.setShadowLayer(8, 0, 0, 0xFF000000);
        FrameLayout.LayoutParams dp = Ui.at(Ui.WRAP, Ui.WRAP, Gravity.TOP | Gravity.END);
        dp.topMargin = Ui.dp(this, 32);
        dp.rightMargin = Ui.dp(this, 48);
        root.addView(number, dp);

        info = Ui.column(this);
        info.setPadding(Ui.dp(this, 48), Ui.dp(this, 48), Ui.dp(this, 48), Ui.dp(this, 32));
        info.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xF20C1A1C, 0xCC0C1A1C, 0x000C1A1C}));
        info.addView(sub = Ui.line(this, 15, Ui.ACCENT, true));
        info.addView(title = Ui.line(this, 28, Ui.TEXT, true), Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 6));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.MUTED));
        info.addView(bar, Ui.gap(this, Ui.FILL, Ui.dp(this, 12), 0, 10));
        LinearLayout foot = Ui.row(this);
        foot.addView(times = Ui.line(this, 15, Ui.TEXT, false));
        next = Ui.line(this, 15, Ui.MUTED, false);
        next.setGravity(Gravity.END);
        LinearLayout.LayoutParams xp = Ui.lp(0, Ui.WRAP, 1);
        xp.leftMargin = Ui.dp(this, 24);
        foot.addView(next, xp);
        info.addView(foot, Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 6));
        touchBar = Ui.row(this);
        if (Ui.isTouch(this)) {
            touch("Previous", v -> step(-1));
            pauseButton = touch("Pause", v -> togglePause());
            touch("Next", v -> step(1));
            touch("Channels", v -> showChannels());
            touch("Options", v -> showOptions());
            info.addView(touchBar, Ui.gap(this, Ui.FILL, Ui.WRAP, 0, 12));
        }
        root.addView(info, Ui.at(Ui.FILL, Ui.WRAP, Gravity.BOTTOM));

        side = new FrameLayout(this);
        side.setBackgroundColor(0xF20C1A1C);
        side.setPadding(Ui.dp(this, 20), Ui.dp(this, 28), Ui.dp(this, 20), Ui.dp(this, 20));
        side.setVisibility(View.GONE);
        channels = new ListPane<>(this, 1, new Rows.Channel());
        channels.onClick = (i, p) -> { closeSide(); if (p != index) open(p); else showInfo(); };
        channels.onLong = (i, p) -> say(App.repo.toggleFavourite(i) ? "Added to favourites" : "Removed from favourites", 2000);
        side.addView(channels);
        options = new ListPane<>(this, 1, new Rows.Label(52));
        options.onClick = (s, i) -> actions.get(i).run();
        side.addView(options);
        root.addView(side);

        root.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_UP) {
                if (sideOpen()) closeSide(); else if (info.getVisibility() == View.VISIBLE) hideInfo(); else showInfo();
            }
            return true;
        });
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        setContentView(root);
    }

    private TextView touch(String label, View.OnClickListener l) {
        TextView b = Ui.button(this, label, v -> { l.onClick(v); if (!sideOpen()) showInfo(); });
        b.setFocusable(false);
        touchBar.addView(b, Ui.gap(this, Ui.WRAP, Ui.WRAP, touchBar.getChildCount() == 0 ? 0 : 8, 0));
        return b;
    }

    // Opening streams

    @Override protected void onStart() {
        super.onStart();
        if (isFinishing() || queue.isEmpty()) return;
        started = true;
        App.vpn.listen(this);
        open(index);
        handler.postDelayed(tick, 1000);
    }

    @Override protected void onStop() {
        super.onStop();
        started = false;
        App.vpn.unlisten(this);
        save();
        resume = true; // coming back to a movie carries on where it was
        handler.removeCallbacksAndMessages(null);
        release();
    }

    /** Playing on without a VPN the viewer had on would not be what they chose. The home screen asks what to do. */
    @Override public void onVpnChanged() { if (App.vpn.dropped) finish(); }

    private void release() {
        if (player == null) return;
        video.setPlayer(null);
        player.removeListener(this);
        player.release();
        player = null;
    }

    /** Opens an entry of the queue because the viewer asked for it. */
    private void open(int i) {
        if (item != null && i != index) { save(); previous = index; }
        index = i;
        item = queue.get(i);
        variant = 0;
        goodVariant = -1;
        forceHls = gaveUp = recorded = false;
        position = seekTo = C.TIME_UNSET;
        openedAt = SystemClock.elapsedRealtime();
        hang = new HangDetector(App.repo.prefs.getInt("hang", 10) * 1000L, openedAt);
        standIn = new StandIn(openedAt);
        App.log(live() ? "Opening channel " + item.number : "Opening a film or episode");
        note.setVisibility(View.GONE);
        showInfo();
        if (live() || !resume) { start(false); return; }
        Item want = item;
        App.repo.background(() -> App.repo.store.progress(src, want.key()), (p, e) -> {
            if (item != want || !started) return;
            if (p != null) position = p[0];
            hang.begin(SystemClock.elapsedRealtime());
            start(false);
        });
    }

    private void start(boolean fresh) {
        handler.removeCallbacks(reopen);
        standIn.begin(SystemClock.elapsedRealtime());
        playedSince = 0;
        String identity = item.userAgent + "\n" + item.referrer; // sent with every request, and fixed when a player is made
        if (fresh || !identity.equals(playerIdentity)) release();
        playerIdentity = identity;
        if (player == null) createPlayer();
        spinner.setVisibility(View.VISIBLE);
        List<String> urls = item.variants(App.repo.prefs.getBoolean("hls", false));
        String url = urls.get(variant % urls.size());
        MediaItem.Builder m = new MediaItem.Builder().setUri(Uri.parse(url));
        String l = url.toLowerCase(java.util.Locale.ROOT);
        if (forceHls || l.contains(".m3u8") || l.contains("output=hls") || l.contains("type=m3u8")) m.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if (l.contains(".mpd")) m.setMimeType(MimeTypes.APPLICATION_MPD);
        boolean isLive = item.type == Item.LIVE;
        player.setMediaItem(m.build(), isLive || position == C.TIME_UNSET ? C.TIME_UNSET : position);
        player.prepare();
        player.setPlayWhenReady(true);
    }

    private void createPlayer() {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(item.userAgent.isEmpty() ? App.repo.userAgent() : item.userAgent)
                .setConnectTimeoutMs(10_000).setReadTimeoutMs(10_000).setAllowCrossProtocolRedirects(true)
                .setTransferListener(arrivals = new Arrivals());
        if (!item.referrer.isEmpty()) { Map<String, String> h = new HashMap<>(); h.put("Referer", item.referrer); http.setDefaultRequestProperties(h); }
        DefaultExtractorsFactory ex = new DefaultExtractorsFactory()
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES);
        boolean big = App.repo.prefs.getInt("buffer", 0) == 1;
        player = new ExoPlayer.Builder(this, new DefaultRenderersFactory(this).setEnableDecoderFallback(true))
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, http), ex))
                .setLoadControl(new DefaultLoadControl.Builder()
                        .setBufferDurationsMs(big ? 30_000 : 15_000, big ? 60_000 : 30_000, big ? 4_000 : 1_000, big ? 6_000 : 2_500).build())
                .setSeekBackIncrementMs(10_000).setSeekForwardIncrementMs(10_000)
                .build();
        player.setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true);
        player.setWakeMode(C.WAKE_MODE_NETWORK);
        player.addListener(this);
        video.setPlayer(player);
        applyAspect();
    }

    // Watching for hangs

    private void tick() {
        handler.postDelayed(tick, 1000);
        if (player == null || gaveUp) return;
        long now = SystemClock.elapsedRealtime();
        if (player.getPlaybackState() == Player.STATE_READY && player.isPlaying()) {
            position = player.getCurrentPosition();
            if (playedSince == 0) playedSince = now;
            if (now - playedSince > 4_000) goodVariant = variant;
            if (live() && standIn.tick(now, steadyPosition(), pictureFormat(), soundFormat()) && App.repo.prefs.getBoolean("standin", true)) { reload(); return; }
            if (!recorded && now - openedAt > 10_000) {
                recorded = true;
                String k = item.key();
                App.repo.background(() -> { App.repo.store.mark(src, "recent", k, true); return null; }, (r, e) -> { });
            }
            if (now - lastSave > 10_000) { lastSave = now; save(); }
        }
        DecoderCounters dc = player.getVideoFormat() == null ? null : player.getVideoDecoderCounters();
        if (dc != null) dc.ensureUpdated();
        int act = hang.tick(now, player.getPlayWhenReady(), player.isPlaying(), player.getCurrentPosition(), dc == null ? -1 : dc.renderedOutputBufferCount);
        if (act == HangDetector.RESTART) restart();
        if (info.getVisibility() == View.VISIBLE) fillInfo();
    }

    private void restart() {
        int n = hang.restarts();
        if (item.type != Item.LIVE && n > MOVIE_TRIES) {
            gaveUp = true;
            spinner.setVisibility(View.GONE);
            say("This video stopped and would not restart. Press OK to try again.", 0);
            return;
        }
        // Until one stream format has worked, try the other on every second failure. After that, stay with the good one.
        if (goodVariant >= 0) variant = goodVariant; else if (n % 2 == 0) variant++;
        App.log("Stream stopped. Restart " + n);
        say(n <= 1 ? "The stream stopped. Restarting it…" : "Still trying to restart this stream (try " + n + ")…", 0);
        start(true); // a new player also clears a stuck video decoder
    }

    /** The channel seems to have been swapped for a stand-in video, which only a new connection gets rid of. */
    private void reload() {
        App.log("Reloading: " + standIn.reason());
        say("The channel was interrupted. Reloading it…", 0);
        spinner.setVisibility(View.VISIBLE);
        if (goodVariant >= 0) variant = goodVariant;
        release();
        hang.begin(SystemClock.elapsedRealtime());
        handler.postDelayed(reopen, 1000); // many accounts allow one connection, so let the provider close the old one
    }

    /** Position within the stream itself. The plain position slips back whenever a live playlist drops old segments. */
    private long steadyPosition() {
        Timeline t = player.getCurrentTimeline();
        long p = player.getCurrentPosition();
        return t.isEmpty() ? p : p - t.getPeriod(player.getCurrentPeriodIndex(), new Timeline.Period()).getPositionInWindowMs();
    }

    /** Empty when unknown, or when the stream offers several picture sizes and the player switches between them itself. */
    private String pictureFormat() {
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) if (g.getType() == C.TRACK_TYPE_VIDEO && g.isSelected() && g.length > 1) return "";
        VideoSize v = player.getVideoSize();
        return v.width == 0 ? "" : v.width + "x" + v.height;
    }

    /** Notices pauses in the data of one player. Called on a loading thread. */
    private final class Arrivals implements TransferListener {
        private volatile long last; // 0 while unknown, or while the player itself has stopped asking for data
        @Override public void onBytesTransferred(DataSource s, DataSpec d, boolean network, int bytes) {
            long now = SystemClock.elapsedRealtime(), gap = last == 0 ? 0 : now - last;
            last = now;
            if (gap > 2_000) handler.post(() -> {
                // Live playlists arrive a piece at a time, so pauses mean nothing there.
                if (arrivals != this || player == null || !live() || player.getCurrentManifest() != null) return;
                App.log("No data for " + gap / 100 / 10f + " s");
                standIn.dataPaused(now, gap);
            });
        }
        @Override public void onTransferInitializing(DataSource s, DataSpec d, boolean network) { last = 0; }
        @Override public void onTransferStart(DataSource s, DataSpec d, boolean network) { }
        @Override public void onTransferEnd(DataSource s, DataSpec d, boolean network) { last = 0; }
    }

    @Override public void onIsLoadingChanged(boolean loading) { arrivals.last = 0; }

    private String soundFormat() {
        Format f = player.getAudioFormat();
        return f == null ? "" : f.sampleMimeType + "/" + f.channelCount + "/" + f.sampleRate;
    }

    @Override public void onPlayerError(PlaybackException e) {
        App.log("Player error " + e.getErrorCodeName());
        if (e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED) forceHls = !forceHls; // may be HLS without the usual ending
        hang.failed(SystemClock.elapsedRealtime());
        if (hang.restarts() > 0) say(reason(e), 0);
    }

    private static String reason(PlaybackException e) {
        for (Throwable t = e; t != null; t = t.getCause()) if (t instanceof HttpDataSource.InvalidResponseCodeException) {
            int c = ((HttpDataSource.InvalidResponseCodeException) t).responseCode;
            if (c == 401 || c == 403 || c == 458) return "Your provider refused this stream (" + c + "). Another device may be using your connection. Trying again…";
            if (c == 404) return "Your provider says this stream is not available (404). Trying again…";
            return "Your provider answered with error " + c + ". Trying again…";
        }
        if (e.errorCode >= 2000 && e.errorCode < 3000) return "Lost the connection. Trying again…";
        if (e.errorCode >= 4000 && e.errorCode < 5000) return "This device had trouble decoding the video. Trying again…";
        return "The stream stopped. Trying again…";
    }

    @Override public void onPlaybackStateChanged(int s) {
        long now = SystemClock.elapsedRealtime();
        if (s == Player.STATE_BUFFERING) standIn.buffering(now);
        if (s == Player.STATE_READY) {
            long pause = standIn.playing(now);
            App.log(pause < 0 ? "Playing" : "Buffered for " + pause / 100 / 10f + " s");
        }
        spinner.setVisibility(s == Player.STATE_BUFFERING ? View.VISIBLE : View.GONE);
        if (s == Player.STATE_READY && !gaveUp) note.setVisibility(View.GONE);
        if (s != Player.STATE_ENDED) return;
        if (item.type == Item.LIVE) hang.failed(SystemClock.elapsedRealtime()); // live TV has no end
        else {
            long d = player.getDuration();
            String k = item.key(), from = src;
            App.repo.background(() -> { App.repo.store.saveProgress(from, k, d, d); return null; }, (r, e) -> { });
            position = C.TIME_UNSET;
            recorded = false;
            if (item.type == Item.EPISODE && index + 1 < queue.size()) { item = null; resume = false; open(index + 1); } else { item = null; finish(); }
        }
    }

    @Override public void onIsPlayingChanged(boolean p) { if (pauseButton != null) pauseButton.setText(player != null && player.getPlayWhenReady() ? "Pause" : "Play"); }

    private void save() {
        if (item == null || item.type == Item.LIVE || player == null || position == C.TIME_UNSET) return;
        long d = player.getDuration(), p = position;
        String k = item.key(), from = src;
        App.repo.background(() -> { App.repo.store.saveProgress(from, k, p, d == C.TIME_UNSET ? 0 : d); return null; }, (r, e) -> { });
    }

    // Information bar

    private void say(String s, int ms) {
        note.setText(s);
        note.setVisibility(View.VISIBLE);
        if (ms > 0) note.postDelayed(() -> { if (note.getText().toString().equals(s)) note.setVisibility(View.GONE); }, ms);
    }

    private void showInfo() {
        info.setVisibility(View.VISIBLE);
        next.setText("");
        fillInfo();
        handler.removeCallbacks(hideInfo);
        handler.postDelayed(hideInfo, 5000);
        if (!live()) { next.setText(Ui.isTouch(this) ? "" : "Left and right to skip, up for options"); return; }
        Item want = queue.get(index);
        long now = System.currentTimeMillis();
        App.repo.background(() -> App.repo.store.listings(src, want, now, now + 12 * 3600_000L), (l, e) -> {
            if (item != want || l == null) return;
            for (Store.Programme p : l) if (p.start > now) { next.setText("Next at " + Ui.clock(this, p.start) + ":  " + p.title); return; }
        });
    }

    private void fillInfo() {
        Item i = queue.get(index);
        if (live()) {
            Store.Programme p = App.repo.onNow(i);
            sub.setText((i.number > 0 ? i.number + "   " : "") + i.name);
            title.setText(p == null ? i.name : p.title);
            bar.setVisibility(p == null ? View.INVISIBLE : View.VISIBLE);
            long now = System.currentTimeMillis();
            if (p != null) bar.setProgress((int) ((now - p.start) * 1000 / Math.max(1, p.stop - p.start)));
            times.setText(p == null ? Ui.clock(this, now) : Ui.clock(this, p.start) + " – " + Ui.clock(this, p.stop));
            return;
        }
        sub.setText(i.type == Item.EPISODE ? i.category + "   S" + i.season + " E" + i.episode : i.category);
        title.setText(i.name);
        long d = player == null ? 0 : player.getDuration(), p = seekTo != C.TIME_UNSET ? seekTo : player == null ? 0 : player.getCurrentPosition();
        if (d == C.TIME_UNSET) d = 0;
        bar.setVisibility(View.VISIBLE);
        bar.setProgress(d > 0 ? (int) (p * 1000 / d) : 0);
        boolean paused = player != null && !player.getPlayWhenReady();
        times.setText(Ui.length(p) + (d > 0 ? " / " + Ui.length(d) : "") + (paused ? "   Paused" : ""));
    }

    private void hideInfo() {
        if (!live() && player != null && !player.getPlayWhenReady()) return; // stays up while paused
        info.setVisibility(View.GONE);
    }

    // Side panel: channel list and options

    private boolean sideOpen() { return side.getVisibility() == View.VISIBLE; }

    private void openSide(boolean left, View show) {
        hideInfo();
        side.setLayoutParams(Ui.at(Ui.dp(this, 420), Ui.FILL, left ? Gravity.START : Gravity.END));
        channels.setVisibility(show == channels ? View.VISIBLE : View.GONE);
        options.setVisibility(show == options ? View.VISIBLE : View.GONE);
        side.setVisibility(View.VISIBLE);
    }

    private void closeSide() { side.setVisibility(View.GONE); getWindow().getDecorView().clearFocus(); }

    private void showChannels() {
        if (!live()) return;
        openSide(true, channels);
        channels.choose(index);
        side.post(() -> { channels.jump(index); channels.focus(); });
    }

    private void menu(List<String[]> rows) {
        boolean open = sideOpen();
        if (!open) openSide(false, options);
        options.setItems(rows);
        options.choose(-1);
        side.post(() -> { options.jump(0); options.focus(); });
    }

    private void showOptions() {
        actions.clear();
        List<String[]> r = new ArrayList<>();
        r.add(new String[]{"Audio", label(C.TRACK_TYPE_AUDIO)});
        actions.add(() -> tracks(C.TRACK_TYPE_AUDIO));
        r.add(new String[]{"Subtitles", label(C.TRACK_TYPE_TEXT)});
        actions.add(() -> tracks(C.TRACK_TYPE_TEXT));
        r.add(new String[]{"Picture size", new String[]{"Fit", "Fill and crop", "Stretch"}[aspect]});
        actions.add(() -> { aspect = (aspect + 1) % 3; applyAspect(); showOptions(); });
        r.add(new String[]{App.repo.isFavourite(item) ? "Remove from favourites" : "Add to favourites"});
        actions.add(() -> { App.repo.toggleFavourite(item); showOptions(); });
        r.add(new String[]{"Restart stream"});
        actions.add(() -> { closeSide(); App.log("Restart stream pressed"); hang.reset(SystemClock.elapsedRealtime()); standIn = new StandIn(SystemClock.elapsedRealtime()); start(true); });
        menu(r);
    }

    private void applyAspect() {
        video.setResizeMode(new int[]{AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL}[aspect]);
    }

    private static String name(Format f, int n) {
        if (f.label != null && !f.label.isEmpty()) return f.label;
        if (f.language != null && !f.language.equals("und")) return new java.util.Locale(f.language).getDisplayLanguage();
        return "Track " + n;
    }

    private String label(int type) {
        if (player == null) return "";
        int n = 0;
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) if (g.getType() == type)
            for (int i = 0; i < g.length; i++) { n++; if (g.isTrackSelected(i)) return name(g.getTrackFormat(i), n); }
        return n == 0 ? "None" : "Off";
    }

    private void tracks(int type) {
        if (player == null) return;
        List<String[]> r = new ArrayList<>();
        actions.clear();
        if (type == C.TRACK_TYPE_TEXT) {
            r.add(new String[]{"Off"});
            actions.add(() -> {
                if (player != null) player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(type, true).build());
                standIn.begin(SystemClock.elapsedRealtime());
                closeSide();
            });
        }
        int n = 0;
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) if (g.getType() == type) for (int i = 0; i < g.length; i++) {
            final int t = i;
            n++;
            r.add(new String[]{name(g.getTrackFormat(i), n), !g.isTrackSupported(i) ? "Not supported on this device" : g.isTrackSelected(i) ? "On" : ""});
            actions.add(() -> {
                if (player != null) player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(type, false)
                        .setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), t)).build());
                standIn.soundChanged(SystemClock.elapsedRealtime());
                closeSide();
            });
        }
        if (n == 0) { closeSide(); say(type == C.TRACK_TYPE_TEXT ? "This stream has no subtitles." : "This stream has no audio tracks.", 2500); return; }
        menu(r);
    }

    // Remote control

    private void step(int by) {
        if (queue.size() < 2) return;
        int to = index + by;
        if (live()) to = (to + queue.size()) % queue.size(); else if (to < 0 || to >= queue.size()) return;
        open(to);
    }

    private void togglePause() {
        if (gaveUp) { gaveUp = false; note.setVisibility(View.GONE); hang.reset(SystemClock.elapsedRealtime()); start(true); return; }
        if (player == null) return;
        boolean play = !player.getPlayWhenReady();
        if (play && live()) { start(false); hang.reset(SystemClock.elapsedRealtime()); } // rejoin at the live moment
        else player.setPlayWhenReady(play);
        showInfo();
    }

    /** Holding a key skips further each time; the seek itself happens once the key is let go. */
    private void skip(int dir, int repeat) {
        if (player == null || live() || !player.isCurrentMediaItemSeekable()) return;
        long by = repeat < 5 ? 10_000 : repeat < 15 ? 30_000 : 60_000, d = player.getDuration();
        long from = seekTo != C.TIME_UNSET ? seekTo : player.getCurrentPosition();
        seekTo = Math.max(0, d == C.TIME_UNSET ? from + dir * by : Math.min(d - 1000, from + dir * by));
        showInfo();
        handler.removeCallbacks(commitSeek);
        handler.postDelayed(commitSeek, 500);
    }

    private void commitSeek() {
        if (player != null && seekTo != C.TIME_UNSET) { position = seekTo; player.seekTo(seekTo); hang.begin(SystemClock.elapsedRealtime()); }
        seekTo = C.TIME_UNSET;
    }

    private void digit(int d) {
        if (digits.length() >= 5) return;
        digits += d;
        number.setText(digits);
        handler.removeCallbacks(tuneDigits);
        handler.postDelayed(tuneDigits, 1500);
    }

    private void tuneDigits() {
        if (digits.isEmpty()) return;
        int n = Integer.parseInt(digits);
        digits = "";
        number.setText("");
        for (int i = 0; i < queue.size(); i++) if (queue.get(i).number == n) { if (i != index) open(i); else showInfo(); return; }
        say("There is no channel " + n + " in this list.", 2500);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (queue.isEmpty()) return super.dispatchKeyEvent(e);
        boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_BUTTON_A;
        if (sideOpen()) {
            // The OK press that opened the panel must not also choose a row when it is let go.
            if (ok && longOk) { if (e.getAction() == KeyEvent.ACTION_UP) longOk = false; return true; }
            if (e.getAction() == KeyEvent.ACTION_DOWN && ((k == KeyEvent.KEYCODE_DPAD_RIGHT && channels.getVisibility() == View.VISIBLE)
                    || (k == KeyEvent.KEYCODE_DPAD_LEFT && options.getVisibility() == View.VISIBLE))) { closeSide(); return true; }
            return super.dispatchKeyEvent(e);
        }
        boolean live = live();
        if (ok) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) longOk = false;
                else if (!longOk && e.isLongPress()) { longOk = true; showOptions(); }
            } else if (!longOk && !e.isCanceled()) {
                if (!digits.isEmpty()) { handler.removeCallbacks(tuneDigits); tuneDigits(); }
                else if (!live || gaveUp) togglePause();
                else if (info.getVisibility() == View.VISIBLE) showChannels();
                else showInfo();
            }
            return true;
        }
        if (e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        int rep = e.getRepeatCount();
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9 && live) { if (rep == 0) digit(k - KeyEvent.KEYCODE_0); return true; }
        switch (k) {
            case KeyEvent.KEYCODE_DPAD_UP: if (live) { if (rep == 0) step(1); } else showOptions(); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (live) { if (rep == 0) step(-1); } else showInfo(); return true;
            case KeyEvent.KEYCODE_CHANNEL_UP: case KeyEvent.KEYCODE_MEDIA_NEXT: if (rep == 0) step(1); return true;
            case KeyEvent.KEYCODE_CHANNEL_DOWN: case KeyEvent.KEYCODE_MEDIA_PREVIOUS: if (rep == 0) step(-1); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: if (live) showChannels(); else skip(-1, rep); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (live) showOptions(); else skip(1, rep); return true;
            case KeyEvent.KEYCODE_MEDIA_REWIND: skip(-1, rep); return true;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: skip(1, rep); return true;
            case KeyEvent.KEYCODE_MENU: case KeyEvent.KEYCODE_CAPTIONS: showOptions(); return true;
            case KeyEvent.KEYCODE_INFO: case KeyEvent.KEYCODE_GUIDE: showInfo(); return true;
            case KeyEvent.KEYCODE_LAST_CHANNEL: if (previous >= 0) open(previous); return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: if (rep == 0) togglePause(); return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY: if (player != null && !player.getPlayWhenReady()) togglePause(); return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: if (player != null && player.getPlayWhenReady()) togglePause(); return true;
            case KeyEvent.KEYCODE_MEDIA_STOP: finish(); return true;
            default: return super.dispatchKeyEvent(e);
        }
    }

    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (sideOpen()) closeSide();
        else if (info.getVisibility() == View.VISIBLE && player != null && player.getPlayWhenReady()) hideInfo();
        else super.onBackPressed();
    }
}
