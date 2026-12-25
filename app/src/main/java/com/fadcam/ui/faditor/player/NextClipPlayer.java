package com.fadcam.ui.faditor.player;

import android.content.Context;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.SpeedSpan;

/**
 * The clip after the one playing, in a player of its own (AUD-live2): made ready a few seconds before its turn, started
 * silently so that it is in step with the film ({@link NextClipClock}), and then taken as THE film's player
 * ({@link FaditorPlayerManager#loadClip}). Without a surface its decoder still runs, so its picture is there at once.
 * The player that had the film is kept for the clip after. Whatever goes wrong here, the clip is loaded the old way.
 * Main thread only.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class NextClipPlayer {
    private static final String TAG = "NextClip";
    private static final String TIMING = "PreviewTiming";
    /** Two films are held for a few seconds: each reads ahead this much at most. */
    private static final int MOST_BYTES = 48 * 1024 * 1024;

    /** Puts a clip's media into a player, at a place in its file, and prepares it. */
    interface Loading {
        void load(@NonNull ExoPlayer into, @NonNull Clip clip, long startAbsMs);
    }

    private final Context context;
    private final Loading loading;
    @Nullable private ExoPlayer player;
    /** A player without a film, for the next clip. */
    @Nullable private ExoPlayer spare;
    @Nullable private String key;
    /** The clip that could not be made ready; it is loaded the old way and not tried again until it has had its turn. */
    @Nullable private String failed;
    private long inPointMs;
    private float speed = 1f;
    private boolean rolling;
    private long rollingSinceMs;
    private boolean jumped;
    private boolean judged;
    /** How long it takes until a player is heard, from a standstill and after a jump; learnt as films play, for all of them. */
    private static long lead = 130L, jumpLead = 160L;
    private static boolean leadKnown, jumpLeadKnown;
    /** The start being timed: whose, when, from which place, how; goes on when the player has become the film's. */
    @Nullable private ExoPlayer timed;
    private long timedAtMs, timedFrom;
    private float timedSpeed;
    private boolean timedJump;

    private final Player.Listener errors = new Player.Listener() {
        @Override
        public void onPlayerError(@NonNull PlaybackException e) {
            FLog.w(TAG, "not ready ahead, it will be loaded at its turn: " + e.getErrorCodeName());
            fail();
        }
    };

    NextClipPlayer(@NonNull Context context, @NonNull Loading loading) {
        this.context = context;
        this.loading = loading;
    }

    /** Everything the player was prepared with: after an edit it is another clip. */
    @NonNull
    private static String key(@NonNull Clip c) {
        return c.getId() + "|" + c.getSourceUri() + "|" + c.getInPointMs() + "|" + c.getOutPointMs() + "|"
                + c.getSpeedMultiplier() + "|" + c.isPitchCompensationEnabled() + "|" + c.getCleanSoundFile();
    }

    boolean holds(@NonNull Clip c) {
        return player != null && key(c).equals(key);
    }

    /** It could not be made ready: its turn comes the old way. */
    boolean gaveUpOn(@NonNull Clip c) {
        return key(c).equals(failed);
    }

    boolean isReady() {
        return player != null && player.getPlaybackState() == Player.STATE_READY;
    }

    boolean isRolling() {
        return player != null && rolling;
    }

    long lead() {
        return lead;
    }

    @Nullable
    ExoPlayer playerFor(@NonNull String clipId) {
        return player != null && key != null && key.startsWith(clipId + "|") ? player : null;
    }

    void warm(@NonNull Clip c) {
        if (gaveUpOn(c) || holds(c)) return;
        drop();
        try {
            ExoPlayer p = spare != null ? spare : new ExoPlayer.Builder(context)
                    .setLoadControl(new DefaultLoadControl.Builder().setTargetBufferBytes(MOST_BYTES).build()).build();
            spare = null;
            player = p;
            key = key(c);
            inPointMs = c.getInPointMs();
            speed = Math.max(0.01f, c.getSpeedMultiplier());
            p.addListener(errors);
            p.setVolume(0f);   // the outgoing clip's sound has the blend, as in the export
            p.setSeekParameters(SeekParameters.EXACT);
            p.setPlaybackParameters(new PlaybackParameters(speed, c.isPitchCompensationEnabled() ? 1f : speed));
            p.setPlayWhenReady(false);
            loading.load(p, c, inPointMs);
        } catch (Exception e) {
            FLog.w(TAG, "not ready ahead, it will be loaded at its turn", e);
            fail();
        }
    }

    private void fail() {
        failed = key;
        drop();
    }

    /** Start it. {@code due}: where it should be now; below 0 when it is started a moment early, as it should be. */
    void roll(long due) {
        ExoPlayer p = player;
        if (p == null || rolling) return;
        rolling = true;
        rollingSinceMs = SystemClock.uptimeMillis();
        if (NextClipClock.off(0L, due, speed) < -60L) jump(p, due);   // play was pressed inside the blend, or it was not ready in time
        else time(p, inPointMs, false);
        p.play();
    }

    private void time(@NonNull ExoPlayer p, long from, boolean jump) {
        timed = p;
        timedAtMs = SystemClock.uptimeMillis();
        timedFrom = from;
        timedSpeed = speed;
        timedJump = jump;
    }

    /** Each tick while the film plays: once the last start has settled, learn how long it took to be heard. */
    void heed() {
        ExoPlayer p = timed;
        if (p == null) return;
        int state = p.getPlaybackState();
        if (!p.getPlayWhenReady() || state == Player.STATE_IDLE || state == Player.STATE_ENDED) {
            timed = null;   // paused, or over: it can not be told any more
            return;
        }
        long since = SystemClock.uptimeMillis() - timedAtMs;
        if (since < NextClipClock.SETTLED_MS) return;
        timed = null;
        long took = NextClipClock.took(since, p.getCurrentPosition() - timedFrom, timedSpeed);
        if (timedJump) {
            jumpLead = NextClipClock.learn(jumpLead, took, !jumpLeadKnown);
            jumpLeadKnown = true;
        } else {
            lead = NextClipClock.learn(lead, took, !leadKnown);
            leadKnown = true;
        }
        FLog.i(TIMING, "next-clip was heard after " + took + " ms" + (timedJump ? ", jumped" : "") + "; lead=" + lead + "/" + jumpLead);
    }

    private void jump(@NonNull ExoPlayer p, long due) {
        jumped = true;
        judged = false;
        rollingSinceMs = SystemClock.uptimeMillis();
        long to = inPointMs + due + SpeedSpan.mediaRound(speed, jumpLead);
        time(p, to, true);
        p.seekTo(to);
    }

    /** While it runs under a long blend: put it right once if it is far off. */
    void follow(long due, long leftMs) {
        ExoPlayer p = player;
        if (p == null || !rolling || judged || !p.isPlaying()
                || SystemClock.uptimeMillis() - rollingSinceMs < NextClipClock.SETTLED_MS) return;
        long off = NextClipClock.off(p.getCurrentPosition() - inPointMs, due, speed);
        judged = true;
        FLog.i(TIMING, "next-clip offMs=" + off + " jumped=" + jumped);
        if (!jumped && NextClipClock.putRight(off, leftMs)) jump(p, due);
    }

    /**
     * Its turn. @return the player, running where the film is (or standing at the clip's start), or null: load the clip.
     * One that is still filling up, or is in the wrong place, is taken too and moved: its file is open and its decoder is
     * there, so that is always quicker than beginning again (12-25: two of five dissolves lost a second to it).
     *
     * @param startMs where in the clip the film goes on
     */
    @Nullable
    ExoPlayer take(@NonNull Clip c, long startMs) {
        failed = null;
        ExoPlayer p = player;
        if (p == null) return null;
        long off = NextClipClock.off(p.getCurrentPosition() - inPointMs, startMs, speed);
        int state = p.getPlaybackState();
        boolean here = holds(c) && state != Player.STATE_IDLE;
        boolean inPlace = state != Player.STATE_ENDED && (rolling ? NextClipClock.fits(off) : Math.abs(off) <= 20L);
        FLog.i(TIMING, "next-clip " + (!here ? "is loaded anew" : inPlace ? "takes over" : "takes over, moved") + " offMs=" + off
                + " rolling=" + rolling + " state=" + state);
        if (!here) {
            drop();
            return null;
        }
        if (!inPlace) p.seekTo(inPointMs + startMs);
        p.removeListener(errors);
        forget();
        return p;
    }

    /** The player that had the film until now, without its listeners and its surface. */
    void keep(@NonNull ExoPlayer old) {
        if (timed == old) timed = null;
        old.stop();
        old.clearMediaItems();
        if (spare != null) old.release();
        else spare = old;
    }

    private void forget() {
        player = null;
        key = null;
        rolling = jumped = judged = false;
    }

    void drop() {
        ExoPlayer p = player;
        if (p == null) return;
        if (timed == p) timed = null;
        forget();
        p.removeListener(errors);
        p.setPlayWhenReady(false);
        p.clearVideoSurface();
        if (p.getPlayerError() != null) p.release();
        else keep(p);
    }

    void release() {
        drop();
        timed = null;
        if (spare != null) spare.release();
        spare = null;
        failed = null;
    }
}
