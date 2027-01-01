package com.julesfreetv.player.core;

/**
 * Decides when a stream has hung and when to start it again. It knows nothing about the player:
 * the player screen calls tick() about once a second with what it can see.
 *
 * A stream counts as hung when it keeps buffering, when playback time stops moving, when the
 * picture freezes while sound carries on, or when a live stream simply ends.
 */
public final class HangDetector {
    public static final int NONE = 0, RESTART = 1;

    /** A healthy stretch this long clears the count of restarts. */
    static final long HEALTHY_MS = 30_000;
    static final long START_GRACE_MS = 20_000, PICTURE_MS = 12_000;
    private static final long[] WAIT = {0, 2_000, 4_000, 8_000, 15_000, 30_000};

    private final long hangMs;
    private long lastProgress, healthySince, retryAt, lastPicture;
    private long position, frames;
    private boolean everPlayed, paused;
    private int restarts;

    public HangDetector(long hangMs, long now) { this.hangMs = hangMs; begin(now); }

    /** Call when a stream is opened, including after each restart. */
    public void begin(long now) {
        lastProgress = lastPicture = now;
        healthySince = retryAt = 0;
        position = frames = -1;
        everPlayed = false;
    }

    /** Call when the viewer picks something else, so old failures do not slow it down. */
    public void reset(long now) { restarts = 0; begin(now); }

    public int restarts() { return restarts; }
    public boolean waiting() { return retryAt != 0; }

    /** The player reported an error, or a live stream ended. */
    public void failed(long now) { if (retryAt == 0) schedule(now); }

    /**
     * @param wantsToPlay false while the viewer has paused
     * @param playing     true when the player says it is playing rather than buffering
     * @param positionMs  playback position
     * @param frameCount  video frames shown so far, or -1 when there is no video
     */
    public int tick(long now, boolean wantsToPlay, boolean playing, long positionMs, long frameCount) {
        if (!wantsToPlay) { paused = true; return NONE; }
        if (paused) { paused = false; lastProgress = lastPicture = now; }
        if (retryAt != 0) {
            if (now < retryAt) return NONE;
            restarts++;
            begin(now);
            return RESTART;
        }
        if (frameCount != frames || frameCount < 0) { frames = frameCount; lastPicture = now; }
        boolean moved = playing && positionMs != position;
        if (moved) {
            if (position >= 0) everPlayed = true;
            position = positionMs;
            lastProgress = now;
            if (healthySince == 0) healthySince = now;
            if (now - lastPicture > PICTURE_MS) { schedule(now); return tick(now, true, false, positionMs, frameCount); }
            if (now - healthySince >= HEALTHY_MS) restarts = 0;
            return NONE;
        }
        // A short rebuffer also ends the healthy stretch, so a stream that stutters keeps its count.
        if (now - lastProgress > 2_500) { healthySince = 0; lastPicture = now; }
        if (now - lastProgress >= (everPlayed ? hangMs : Math.max(hangMs, START_GRACE_MS))) {
            schedule(now);
            return tick(now, true, false, positionMs, frameCount);
        }
        return NONE;
    }

    private void schedule(long now) { retryAt = now + WAIT[Math.min(restarts, WAIT.length - 1)]; if (retryAt == 0) retryAt = 1; }
}
