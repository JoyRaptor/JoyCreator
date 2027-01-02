package com.fadcam.vislab.room;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.vislab.audio.SongMap;
import com.fadcam.vislab.audio.SongMaps;
import com.fadcam.vislab.audio.SongPlayer;
import com.fadcam.vislab.gl.VisRenderer;

/**
 * The song the room is playing, for looks made of it: where it is now, and its whole map once it has been heard ahead
 * ({@link SongMaps}, started by the first look that asks). Until then such a look goes by what it hears.
 */
final class SongAhead implements VisRenderer.SongSource {

    private final Context app;
    private final String key;
    private final SongPlayer player;
    @Nullable private SongMaps.Known known;
    /** The song's place, running on the look's own clock: the speaker's is told in steps, and the land would shake. */
    private double at = Double.NaN, lookAt;

    SongAhead(@NonNull Context c, @NonNull String key, @NonNull SongPlayer player) {
        app = c.getApplicationContext();
        this.key = key;
        this.player = player;
    }

    /** The room plays something else now. */
    void drop() {
        SongMaps.drop(key);
    }

    @Nullable
    @Override
    public SongMap map() {
        if (known == null) known = SongMaps.of(app, key, player);
        return known != null ? known.map : null;
    }

    @Override
    public double seconds(double lookSeconds) {
        double heard = player.playedSec(), dt = lookSeconds - lookAt;
        lookAt = lookSeconds;
        at = follow(at, heard, dt);
        return at;
    }

    /** {@code at} moved on by {@code dt} and drawn gently to {@code heard}; far from it, it goes there at once. */
    static double follow(double at, double heard, double dt) {
        if (Double.isNaN(at) || dt < 0 || dt > 1) return heard;
        double next = at + dt, off = heard - next;
        return Math.abs(off) > 0.25 ? heard : next + off * (1 - Math.exp(-dt / 0.7));
    }

    @Override
    public double loop() {
        return known != null ? known.seconds : 0;
    }

    @Override
    public boolean slowly() {
        return true;
    }
}
