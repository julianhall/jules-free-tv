package com.julesfreetv.player.core;

/**
 * Notices when a provider has swapped a live channel for a stand-in video ("Stream will resume shortly").
 *
 * The provider keeps the connection open, so to the player that is a healthy stream and HangDetector sees nothing wrong.
 * The channel only comes back on a new connection. An app cannot read the picture, so this looks for traces of the swap:
 * a buffering pause, a pause in the incoming data, a jump in the playback clock, or a picture or sound format that is not the channel's own.
 * Keep one of these per channel: what it learns has to survive each reload.
 */
public final class StandIn {
    private static final long[] GAPS = {0, 10_000, 20_000, 40_000, 60_000, 120_000};
    static final long SETTLE_MS = 8_000, LONG_BUFFER_MS = 1_000, CALM_MS = 300_000, LONG_GAP_MS = 4_000;
    /** How many reloads in a row may show another format before it is taken as the channel's own. */
    static final int PICTURE_TRIES = 8, SOUND_TRIES = 3;

    private long openedAt, playingSince, bufferingSince, lastTick, lastReload, position;
    private long usualGap;
    private int steady, reloads, odd;
    private String picture, sound, reason;

    public StandIn(long now) { begin(now); }

    /** Call each time a stream is opened, and when the viewer changes the audio or subtitle track. */
    public void begin(long now) {
        openedAt = lastTick = now;
        playingSince = bufferingSince = 0;
        position = -1;
        steady = 0;
        reason = null;
    }

    /** The viewer picked another audio track, so the sound format is about to change for a good reason. */
    public void soundChanged(long now) { begin(now); sound = null; }

    public String reason() { return reason; }

    public void buffering(long now) {
        if (bufferingSince == 0 && playingSince != 0) bufferingSince = now;
        steady = 0;
        position = -1;
    }

    /** @return how long the pause was, or -1 if this was the start of playback */
    public long playing(long now) {
        long pause = bufferingSince == 0 ? -1 : now - bufferingSince;
        if (pause > LONG_BUFFER_MS && bufferingSince - openedAt > SETTLE_MS) suspect("buffering for " + (pause + 500) / 1000 + " s");
        if (playingSince == 0) playingSince = now;
        bufferingSince = 0;
        return pause;
    }

    /**
     * Data stopped arriving for a while and then carried on. The player's buffer can hide such a pause completely.
     * Some providers always send in bursts, so a pause only counts when it is much longer than this channel's usual ones.
     */
    public void dataPaused(long now, long ms) {
        if (ms > LONG_GAP_MS && ms > usualGap * 2 && now - ms - openedAt > SETTLE_MS) suspect("no data for " + (ms + 500) / 1000 + " s");
        usualGap = Math.max(usualGap, ms);
    }

    private void suspect(String why) { if (reason == null) reason = why; }

    /**
     * Call about once a second while a live stream plays normally.
     * @param positionMs position that does not shift when a live playlist moves on
     * @param pic        picture format, or empty when unknown
     * @param snd        sound format, or empty when unknown
     * @return true when the stream should be opened again
     */
    public boolean tick(long now, long positionMs, String pic, String snd) {
        long step = positionMs - position, real = now - lastTick;
        if (steady > 4 && (step < -2_000 || step > real + 5_000)) suspect("clock jump");
        steady++;
        position = positionMs;
        lastTick = now;
        boolean byFormat = false;
        if (playingSince != 0 && now - playingSince >= SETTLE_MS) {
            if (picture == null && !pic.isEmpty() && reason == null) picture = pic;
            if (sound == null && !snd.isEmpty() && reason == null) sound = snd;
        }
        if (playingSince != 0 && now - playingSince >= 3_000) {
            boolean newPicture = picture != null && !pic.isEmpty() && !pic.equals(picture);
            boolean newSound = sound != null && !snd.isEmpty() && !snd.equals(sound);
            if (newPicture || newSound) {
                // Adverts often switch between stereo and surround, so a change of sound alone is accepted sooner.
                if (odd >= (newPicture ? PICTURE_TRIES : SOUND_TRIES)) {
                    if (newPicture) picture = pic;
                    if (newSound) sound = snd;
                    odd = 0;
                } else { suspect("format " + pic + " " + snd); byFormat = true; }
            } else {
                if (reason != null && reason.startsWith("format")) reason = null; // it came back by itself
                if (reason == null) odd = 0;
            }
        }
        if (reason == null) {
            if (reloads > 0 && now - lastReload > CALM_MS) reloads = 0;
            return false;
        }
        if (reloads > 0 && now - lastReload < GAPS[Math.min(reloads, GAPS.length - 1)]) return false;
        if (byFormat) odd++;
        reloads++;
        lastReload = now;
        return true;
    }
}
