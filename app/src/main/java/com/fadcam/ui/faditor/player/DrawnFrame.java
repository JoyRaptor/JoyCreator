package com.fadcam.ui.faditor.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Format;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.video.VideoFrameMetadataListener;

import java.util.WeakHashMap;

/**
 * STU-8c: which frame a player last handed to the screen.
 *
 * <p>A player has room for exactly ONE "this frame is about to be drawn" listener, and motion blur's
 * {@code compositor/PreviewDecoderClock} used to take it whenever it was bound. This class is that one listener
 * for every preview player: it remembers the newest frame's time and passes each frame on, unchanged and on the
 * same thread, to the one follower that asks ({@link #setNext}). So the editor can ask at a pause "what is on
 * screen" ({@link PausedFrame}) whether motion blur is on or not, and motion blur sees what it always saw.</p>
 *
 * <p>The frame callback runs on the player's playback thread; everything else here is called on the main
 * thread.</p>
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
public final class DrawnFrame implements VideoFrameMetadataListener {
    private static final WeakHashMap<ExoPlayer, DrawnFrame> TAPS = new WeakHashMap<>();

    private volatile long lastUs;
    private volatile boolean drawn;
    /** A frame's time is known at all. */
    private volatile boolean any;
    @Nullable private volatile VideoFrameMetadataListener next;
    private final Timeline.Window window = new Timeline.Window();

    /** A jump (a seek, the next item of a playlist, another film) makes the remembered frame a frame of elsewhere. */
    private final Player.Listener jumps = new Player.Listener() {
        @Override
        public void onPositionDiscontinuity(@NonNull Player.PositionInfo oldPosition,
                                            @NonNull Player.PositionInfo newPosition, int reason) {
            drawn = false;
        }

        @Override
        public void onTimelineChanged(@NonNull Timeline timeline, int reason) {
            drawn = false;
        }

        /** Told after the jump it belongs to: a frame drawn before the main thread heard of that jump counts again. */
        @Override
        public void onRenderedFirstFrame() {
            if (any) drawn = true;
        }
    };

    private DrawnFrame() {}

    /** The tap on {@code player}, put in place the first time it is asked for. Main thread. */
    @NonNull
    public static DrawnFrame on(@NonNull ExoPlayer player) {
        synchronized (TAPS) {
            DrawnFrame tap = TAPS.get(player);
            if (tap == null) {
                tap = new DrawnFrame();
                TAPS.put(player, tap);
                player.addListener(tap.jumps);
                player.setVideoFrameMetadataListener(tap);
            }
            return tap;
        }
    }

    /** The tap on {@code player} if it has one; never installs (safe on a player that is being let go). */
    @Nullable
    public static DrawnFrame peek(@Nullable ExoPlayer player) {
        if (player == null) return null;
        synchronized (TAPS) {
            return TAPS.get(player);
        }
    }

    /** Stop passing {@code player}'s frames to {@code follower}; nothing happens on a player without a tap. */
    public static void unfollow(@Nullable ExoPlayer player, @Nullable VideoFrameMetadataListener follower) {
        DrawnFrame tap = peek(player);
        if (tap != null) tap.clearNext(follower);
    }

    /** Every frame from now on is also passed to {@code follower} (one follower; a new one replaces the old). */
    public void setNext(@Nullable VideoFrameMetadataListener follower) {
        next = follower;
    }

    /** Stop passing frames to {@code follower}, if it is still the one. */
    public void clearNext(@Nullable VideoFrameMetadataListener follower) {
        if (next == follower) next = null;
    }

    @Override
    public void onVideoFrameAboutToBeRendered(long presentationTimeUs, long releaseTimeNs, @NonNull Format format,
                                              @Nullable android.media.MediaFormat mediaFormat) {
        lastUs = presentationTimeUs;
        any = true;
        drawn = true;
        VideoFrameMetadataListener follower = next;
        if (follower != null) {
            follower.onVideoFrameAboutToBeRendered(presentationTimeUs, releaseTimeNs, format, mediaFormat);
        }
    }

    /**
     * The newest drawn frame as a position in {@code player}'s current window (the unit of
     * {@code player.getCurrentPosition()}), or {@link PausedFrame#UNKNOWN} when nothing has been drawn since the
     * last jump. Main thread.
     */
    public long positionMs(@NonNull ExoPlayer player) {
        if (!drawn) return PausedFrame.UNKNOWN;
        long frameUs = lastUs;
        Timeline timeline = player.getCurrentTimeline();
        int index = player.getCurrentMediaItemIndex();
        if (timeline.isEmpty() || index < 0 || index >= timeline.getWindowCount()) return PausedFrame.UNKNOWN;
        timeline.getWindow(index, window);
        // The decoder counts on the media's own clock; a clipped item's window starts at its in-point on it.
        long position = PausedFrame.positionMs(frameUs, window.getPositionInFirstPeriodUs());
        long clock = player.getCurrentPosition();
        if (position >= 0L && position <= clock + PausedFrame.AHEAD_MS) return position;
        // Before the clip's start or too far ahead to be true: the frame may still count on the clock of a clip before.
        long[] starts = new long[index];
        long[] lengths = new long[index];
        for (int i = 0; i < index; i++) {
            timeline.getWindow(i, window);
            starts[i] = window.getPositionInFirstPeriodUs();
            lengths[i] = window.getDurationUs();   // C.TIME_UNSET is negative
        }
        long here = PausedFrame.behindTheCutMs(frameUs, starts, lengths, index, clock);
        return here == PausedFrame.UNKNOWN && position >= 0L ? position : here;
    }
}
