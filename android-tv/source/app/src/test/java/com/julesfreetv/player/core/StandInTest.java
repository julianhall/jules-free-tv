package com.julesfreetv.player.core;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class StandInTest {
    private static final String HD = "1920x1080", ST = "aac/2/48000";
    private final StandIn d = new StandIn(0);
    private final List<Integer> reloads = new ArrayList<>();
    private long pos;

    private interface Feed { String at(int s, boolean sound); }

    /** Plays from one second to another, opening the stream again whenever asked to. */
    private void run(int from, int to, Feed f) {
        for (int s = from; s < to; s++) {
            pos += 1000;
            if (d.tick(s * 1000L, pos, f.at(s, false), f.at(s, true))) { reloads.add(s); d.begin(s * 1000L); d.playing(s * 1000L); }
        }
    }
    private static Feed same(String pic, String snd) { return (s, sound) -> sound ? snd : pic; }

    private void settle() { d.playing(1); run(1, 60, same(HD, ST)); }

    @Test public void healthyChannelIsLeftAlone() {
        settle(); run(60, 7200, same(HD, ST));
        assertTrue(reloads.isEmpty());
    }

    @Test public void shortBufferIsIgnoredAndLongOneReloadsOnce() {
        settle();
        d.buffering(60_000); d.playing(60_800); run(61, 100, same(HD, ST));
        assertTrue(reloads.isEmpty());
        d.buffering(100_000); d.playing(103_000); run(103, 900, same(HD, ST));
        assertEquals(List.of(103), reloads);
    }

    @Test public void otherPictureReloadsWithGrowingGapsUntilTheChannelIsBack() {
        settle(); run(60, 150, same("1280x720", ST));
        assertEquals(List.of(60, 70, 90, 130), reloads);
        run(150, 900, same(HD, ST));
        assertEquals(4, reloads.size());
    }

    @Test public void lastingChangesAreAccepted() {
        settle(); run(60, 5000, same(HD, "ac3/6/48000"));
        assertEquals(StandIn.SOUND_TRIES, reloads.size());
        run(5000, 9000, same("1280x720", "ac3/6/48000"));
        assertEquals(StandIn.SOUND_TRIES + StandIn.PICTURE_TRIES, reloads.size());
    }

    @Test public void clockJumpReloads() {
        settle(); pos += 90_000; run(60, 400, same(HD, ST));
        assertEquals(List.of(60), reloads);
    }

    @Test public void dataPauseReloadsUnlessTheChannelAlwaysDoesThat() {
        settle(); d.dataPaused(61_000, 3_000); run(61, 80, same(HD, ST));
        assertTrue(reloads.isEmpty());
        d.dataPaused(80_000, 7_000); run(80, 120, same(HD, ST));
        assertEquals(List.of(80), reloads);
        for (int s = 120; s < 300; s += 8) { d.dataPaused(s * 1000L, 7_500); run(s, s + 8, same(HD, ST)); }
        assertEquals(1, reloads.size());
    }

    @Test public void choosingAnotherAudioTrackDoesNot() {
        settle(); d.soundChanged(60_000); d.playing(60_000); run(60, 400, same(HD, "ac3/6/48000"));
        assertTrue(reloads.isEmpty());
    }
}
