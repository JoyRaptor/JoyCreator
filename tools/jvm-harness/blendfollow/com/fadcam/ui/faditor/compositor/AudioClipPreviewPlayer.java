package com.fadcam.ui.faditor.compositor;

import android.content.Context;

import androidx.media3.common.Player;

import com.fadcam.ui.faditor.model.AudioClip;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Stand-in: plays by the test's clock, and keeps what it was told and which ms of the file were heard. */
public final class AudioClipPreviewPlayer {
    public static AudioClipPreviewPlayer last;

    public final List<String> calls = new ArrayList<>();
    /** How often each ms of the file, from the clip's start, was heard. */
    public final int[] heard = new int[20_000];
    /** The sound stands still while the film goes on: a phone that cannot keep up. */
    public boolean stuck;
    /** How long a jump takes until it can play. */
    public long jumpTakesMs = 60;

    private final AudioClip clip;
    private double pos;
    private boolean wants;
    private long readyInMs;

    public AudioClipPreviewPlayer(Context c, AudioClip clip, int session, boolean bypassed, boolean fx, Supplier<Float> level) {
        this.clip = clip;
        pos = clip.getInPointMs();
        last = this;
    }

    public void readSource() {}
    public boolean foundSound() { return true; }
    public void prepareAsync() {}
    public boolean hasSoundTrack() { return true; }
    public void refresh() {}
    public void release() { wants = false; }
    public void start() { calls.add("start"); wants = true; }
    public void pause() { calls.add("pause"); wants = false; }
    public void seekTo(long ms) { calls.add("seek " + (ms - clip.getInPointMs())); pos = ms; readyInMs = jumpTakesMs; }
    public long getCurrentPosition() { return (long) pos; }
    public boolean getPlayWhenReady() { return wants; }
    private boolean ended() { return pos >= clip.getOutPointMs(); }
    public int getPlaybackState() { return readyInMs > 0 ? Player.STATE_BUFFERING : ended() ? Player.STATE_ENDED : Player.STATE_READY; }
    public boolean isPlaying() { return wants && getPlaybackState() == Player.STATE_READY; }

    /** One ms of the test's clock. */
    public void step() {
        if (readyInMs > 0) { readyInMs--; return; }
        if (!isPlaying() || stuck) return;
        for (long to = (long) (pos + clip.getSpeed()), at = (long) pos; at < to && at < clip.getOutPointMs(); at++) heard[(int) (at - clip.getInPointMs())]++;
        pos = Math.min(clip.getOutPointMs(), pos + clip.getSpeed());
    }
}
