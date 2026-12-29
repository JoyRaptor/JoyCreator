package com.fadcam.ui.player;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.OptIn;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;

import com.fadcam.playback.PlayerHolder;
import com.fadcam.ui.faditor.player.ScrubSeek;

/**
 * Every jump in the player lands where it was asked (PLAY-g1, g2, owner 12-27). The shared player jumps to the nearest key
 * frame, and films have one every second, or every ten: going back from the middle landed in the middle again, and most
 * frames could not be reached at all. Only a fast finger still gets key frames, which keep a long drag fluid; a slow or
 * resting one, and letting go, get the exact frame ({@link ScrubSeek}, Studio's own rule). A film that plays waits while the
 * finger is down, so the picture is the one under it, and then goes on. Main thread.
 */
@OptIn(markerClass = UnstableApi.class)
final class PlayerSeek implements Player.Listener {

    private final ExoPlayer player;
    private final ScrubSeek rule = new ScrubSeek();
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean dragging, wasPlaying, drawn = true;
    private long wanted;
    /** An exact frame a long way after its key frame takes a while: it is given this long before another may replace it. */
    private static final long PATIENCE_MS = 2000L;
    /** A key frame this far from the finger is another place in the film, not a quick look at this one. */
    private static final long FAR_MS = 700L;
    private long exactSentAt = -1L;
    /** This film's key frames are too far apart to drag by: exact frames only. */
    private boolean sparse;
    private long keySentTo = -1L;

    PlayerSeek(@NonNull ExoPlayer player) {
        this.player = player;
        player.addListener(this);
        player.setSeekParameters(SeekParameters.EXACT);
    }

    /** The shared player goes back to how other screens know it. */
    void close(boolean mine) {
        main.removeCallbacks(rest);
        player.removeListener(this);
        if (mine) player.setSeekParameters(SeekParameters.CLOSEST_SYNC);
    }

    @Override public void onRenderedFirstFrame() { drawn = true; }

    /** Told before anything is drawn: the key frame it chose. One far from the finger is not shown, the exact frame is. */
    @Override public void onPositionDiscontinuity(@NonNull Player.PositionInfo was, @NonNull Player.PositionInfo now, int reason) {
        if (reason != Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT || keySentTo < 0 || !dragging
                || Math.abs(now.positionMs - keySentTo) <= FAR_MS) return;
        sparse = true;
        send(wanted, true);
        rule.restSent(SystemClock.uptimeMillis());
    }

    @Override public void onMediaItemTransition(@androidx.annotation.Nullable androidx.media3.common.MediaItem item, int reason) { sparse = false; }

    void to(long ms) { send(ms, true); }

    boolean dragging() { return dragging; }

    /** Where the finger is, while it is down: the player may still be on its way. */
    long wanted() { return wanted; }

    void begin() {
        if (dragging) return;
        dragging = true;
        wasPlaying = player.getPlayWhenReady();                // at the end too: a tap on the bar then plays from there
        player.setPlayWhenReady(false);
        wanted = player.getCurrentPosition();
        rule.start(wanted, SystemClock.uptimeMillis());
    }

    /** @param frameDp how wide one frame is under the finger */
    void drag(long ms, float frameDp) {
        if (!dragging) begin();
        if (ms == wanted) return;
        wanted = ms;
        long now = SystemClock.uptimeMillis();
        if (coming(now)) {
            rule.onMove(ms, now, frameDp, false);
            rule.refused();                               // not sent: the rest or the next move sends it
        } else {
            ScrubSeek.Kind k = rule.onMove(ms, now, sparse ? ScrubSeek.AIM_FRAME_DP : frameDp, shown());
            if (k != ScrubSeek.Kind.WAIT) send(ms, k == ScrubSeek.Kind.EXACT);
        }
        main.removeCallbacks(rest);
        main.postDelayed(rest, 40L);
    }

    void end() {
        if (!dragging) return;
        dragging = false;
        main.removeCallbacks(rest);
        if (rule.exactOwedOnLift()) send(wanted, true);
        if (wasPlaying) player.setPlayWhenReady(true);
    }

    private final Runnable rest = new Runnable() {
        @Override public void run() {
            if (!dragging) return;
            long now = SystemClock.uptimeMillis();
            if (!coming(now) && rule.restDue(now, shown())) {
                send(wanted, true);
                rule.restSent(now);
            } else if (rule.exactOwed()) {
                main.postDelayed(this, 40L);
            }
        }
    };

    /** A sound has no picture to wait for. */
    private boolean shown() { return drawn || player.getVideoFormat() == null; }

    /** The last exact frame asked for is still being decoded. */
    private boolean coming(long now) { return exactSentAt >= 0 && !shown() && now - exactSentAt < PATIENCE_MS; }

    private void send(long ms, boolean exact) {
        drawn = false;
        exactSentAt = exact ? SystemClock.uptimeMillis() : -1L;
        keySentTo = exact ? -1L : ms;
        player.setSeekParameters(exact ? SeekParameters.EXACT : SeekParameters.CLOSEST_SYNC);
        PlayerHolder.getInstance().seekToPosition(ms);
        player.setSeekParameters(SeekParameters.EXACT);
    }
}
