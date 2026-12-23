package com.fadcam.ui.faditor.compositor;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;

import com.fadcam.FLog;

import java.util.function.Supplier;

/**
 * Brings a stopped player back. An error leaves a player idle, and an idle player takes Play and seeks without a word
 * and does nothing (Note 9, 12-23: a scrub over a cut while the filmstrip was being read, and Play was dead for good).
 * Refused by the video chip, it is asked again by itself, at the same place and still playing if it was; stopped for
 * any other reason, the next Play or seek tries it. Main thread only.
 */
public final class ChipRetry {

    private static final String TAG = "ChipRetry";
    /** A scrub seeks sixty times a second: a film that cannot be read is not tried at each. */
    private static final long SEEK_GAP_MS = 1000;

    private final Supplier<? extends Player> player;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable again = this::prepareAgain;
    private int tries;
    private long lastTryMs = -SEEK_GAP_MS;

    public ChipRetry(@NonNull Supplier<? extends Player> player) {
        this.player = player;
    }

    /** The chip refused the film: ask again in a moment. @return which try this will be, from 1 */
    public int refused() {
        tries++;
        // Once the person has been told, the filmstrip may go on: this film may never fit.
        if (tries < VideoChip.tellAt()) VideoChip.want(this); else VideoChip.settled(this);
        main.removeCallbacks(again);
        main.postDelayed(again, VideoChip.waitMs(tries));
        FLog.w(TAG, "the video chip refused the film: try " + tries + " in " + VideoChip.waitMs(tries) + " ms");
        return tries;
    }

    /** The player can show a picture. */
    public void ready() {
        if (tries > 0) FLog.i(TAG, "the film has its place on the video chip after " + tries + " tries");
        stop();
    }

    /** The player is being let go, or something else took over. */
    public void stop() {
        tries = 0;
        main.removeCallbacks(again);
        VideoChip.settled(this);
    }

    /** Play was pressed. */
    public void onPlay() {
        prepareAgain();
    }

    /** The place moved. */
    public void onSeek() {
        if (tries == 0 && SystemClock.elapsedRealtime() - lastTryMs >= SEEK_GAP_MS) prepareAgain();
    }

    private static boolean stoppedByError(@Nullable Player p) {
        PlaybackException e = p == null ? null : p.getPlayerError();
        return e != null && p.getPlaybackState() == Player.STATE_IDLE;
    }

    private void prepareAgain() {
        Player p = player.get();
        if (!stoppedByError(p)) return;
        main.removeCallbacks(again);
        lastTryMs = SystemClock.elapsedRealtime();
        p.prepare();
    }
}
