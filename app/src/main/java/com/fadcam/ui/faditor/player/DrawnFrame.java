package com.fadcam.ui.faditor.player;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.Format;
import androidx.media3.common.Player;
import androidx.media3.common.Timeline;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.video.VideoFrameMetadataListener;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/**
 * STU-8c: which frame a player last handed to the screen.
 *
 * <p>A player has room for exactly ONE "this frame is about to be drawn" listener, and motion blur's
 * {@code compositor/PreviewDecoderClock} used to take it whenever it was bound. This class is that one listener
 * for every preview player: it remembers the newest frame's time and passes each frame on, on the same thread, to
 * the one follower that asks ({@link #setNext}). So the editor can ask at a pause "what is on screen"
 * ({@link PausedFrame}) whether motion blur is on or not. A time that still counts on the clock of a clip before
 * is put right first (STU-pauseshift): motion blur took it for another moment of the film.</p>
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
    private final WeakReference<ExoPlayer> player;

    /** An exact seek whose frame has not come yet: its place, and the clocks that frame may count on. */
    private static final class Sought {
        final long ms, startUs;
        final long[] shiftsUs;
        /** Frames from before the seek can still come first; after these few it is given up. Playback thread. */
        int tries = 4;

        Sought(long ms, long startUs, long[] shiftsUs) {
            this.ms = ms;
            this.startUs = startUs;
            this.shiftsUs = shiftsUs;
        }
    }

    @Nullable private volatile Sought sought;
    /** How much later than their own time the frames of the player's window are told; 0 until an exact seek shows it. */
    private volatile long shiftUs;

    /** A jump (a seek, the next item of a playlist, another film) makes the remembered frame a frame of elsewhere. */
    private final Player.Listener jumps = new Player.Listener() {
        @Override
        public void onPositionDiscontinuity(@NonNull Player.PositionInfo oldPosition,
                                            @NonNull Player.PositionInfo newPosition, int reason) {
            drawn = false;
            sought = null;
            if (oldPosition.mediaItemIndex != newPosition.mediaItemIndex) shiftUs = 0L;
            long now = android.os.SystemClock.elapsedRealtime();
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) shown.player(newPosition.mediaItemIndex, now);
            else shown.seek(newPosition.mediaItemIndex, now);
            if (reason == Player.DISCONTINUITY_REASON_SEEK) sought = soughtAt(newPosition);
        }

        @Override
        public void onTimelineChanged(@NonNull Timeline timeline, int reason) {
            drawn = false;
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                sought = null;
                shiftUs = 0L;
                film();
            }
        }

        /** Told after the jump it belongs to: a frame drawn before the main thread heard of that jump counts again. */
        @Override
        public void onRenderedFirstFrame() {
            if (any) drawn = true;
        }
    };

    /** STU-looklag: which clip the picture on the screen is of. Only the whole film's player names its pieces. */
    private final com.fadcam.ui.faditor.motion.ShownClip shown = new com.fadcam.ui.faditor.motion.ShownClip();

    @NonNull
    public com.fadcam.ui.faditor.motion.ShownClip shown() { return shown; }

    private void film() {
        ExoPlayer p = player.get();
        if (p == null) return;
        java.util.List<com.fadcam.ui.faditor.motion.ShownClip.Piece> film = new java.util.ArrayList<>();
        for (int i = 0; i < p.getMediaItemCount(); i++) {
            androidx.media3.common.MediaItem item = p.getMediaItemAt(i);
            if (item.mediaId.isEmpty()) {   // one clip at a time: without a film nothing is said
                film.clear();
                break;
            }
            int round = item.mediaId.indexOf('#');   // a loop's rounds are "clip#kind"
            film.add(new com.fadcam.ui.faditor.motion.ShownClip.Piece(round < 0 ? item.mediaId : item.mediaId.substring(0, round),
                    item.clippingConfiguration.startPositionUs, item.clippingConfiguration.endPositionUs));
        }
        shown.film(film);
        shown.seek(p.getCurrentMediaItemIndex(), android.os.SystemClock.elapsedRealtime());
    }

    private DrawnFrame(@NonNull ExoPlayer player) {
        this.player = new WeakReference<>(player);   // TAPS holds this by the player: a strong one would keep it for ever
    }

    @Nullable
    private Sought soughtAt(@NonNull Player.PositionInfo to) {
        ExoPlayer p = player.get();
        if (p == null || !SeekParameters.EXACT.equals(p.getSeekParameters())) return null;
        Timeline timeline = p.getCurrentTimeline();
        int index = to.mediaItemIndex;
        if (index < 0 || index >= timeline.getWindowCount()) return null;
        long[] starts = new long[index];
        long[] lengths = new long[index];
        windowsBefore(timeline, index, starts, lengths);
        timeline.getWindow(index, window);
        long start = window.getPositionInFirstPeriodUs();
        return new Sought(PausedFrame.soughtMs(to.positionMs, window.getDurationMs()), start, PausedFrame.shiftsUs(starts, lengths, index, start));
    }

    private void windowsBefore(@NonNull Timeline timeline, int index, long[] starts, long[] lengths) {
        for (int i = 0; i < index; i++) {
            timeline.getWindow(i, window);
            starts[i] = window.getPositionInFirstPeriodUs();
            lengths[i] = window.getDurationUs();   // C.TIME_UNSET is negative
        }
    }

    /** The tap on {@code player}, put in place the first time it is asked for. Main thread. */
    @NonNull
    public static DrawnFrame on(@NonNull ExoPlayer player) {
        synchronized (TAPS) {
            DrawnFrame tap = TAPS.get(player);
            if (tap == null) {
                tap = new DrawnFrame(player);
                TAPS.put(player, tap);
                player.addListener(tap.jumps);
                tap.film();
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
        shown.frame(releaseTimeNs, presentationTimeUs, android.os.SystemClock.elapsedRealtime());
        Sought s = sought;
        if (s != null) {
            long shift = PausedFrame.shiftUs(presentationTimeUs, s.startUs, s.shiftsUs, shiftUs, s.ms);
            if (shift != PausedFrame.NO_SHIFT) shiftUs = shift;
            if ((shift != PausedFrame.NO_SHIFT || --s.tries <= 0) && sought == s) sought = null;
        }
        final long ownUs = presentationTimeUs - shiftUs;
        lastUs = ownUs;
        any = true;
        drawn = true;
        VideoFrameMetadataListener follower = next;
        if (follower != null) {
            follower.onVideoFrameAboutToBeRendered(ownUs, releaseTimeNs, format, mediaFormat);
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
        windowsBefore(timeline, index, starts, lengths);
        long here = PausedFrame.behindTheCutMs(frameUs, starts, lengths, index, clock);
        return here == PausedFrame.UNKNOWN && position >= 0L ? position : here;
    }
}
