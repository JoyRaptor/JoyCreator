package com.fadcam.ui.lobby.comic;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;

/**
 * How deep each layer of the page lies, in dp of movement from the middle to the side: less than nothing is behind the page,
 * more stands out in front. The owner sets them by eye on his own phone ({@link ComicTuner}); what he settles on becomes
 * {@link #BASE}.
 */
final class ComicDepth {

    static final int PICTURE = 0, WALL = 1, WINDOW = 2, NAME = 3;
    static final int LAYERS = 4;
    static final float MOST = 30f;
    static final float[] BASE = {-16f, -2f, 3f, 6f};
    static final float BASE_REACH = 16f, BASE_REST = 7f;

    final float[] depth = BASE.clone();
    boolean flipX, flipY;
    float reach = BASE_REACH, rest = BASE_REST;

    @NonNull static ComicDepth read(@NonNull Context c) {
        SharedPreferences p = ComicPrefs.of(c);
        ComicDepth d = new ComicDepth();
        for (int i = 0; i < LAYERS; i++) d.depth[i] = p.getFloat("depth_" + i, BASE[i]);
        d.flipX = p.getBoolean("depth_flip_x", false);
        d.flipY = p.getBoolean("depth_flip_y", false);
        d.reach = p.getFloat("depth_reach", BASE_REACH);
        d.rest = p.getFloat("depth_rest", BASE_REST);
        return d;
    }

    void write(@NonNull Context c) {
        SharedPreferences.Editor e = ComicPrefs.of(c).edit();
        for (int i = 0; i < LAYERS; i++) e.putFloat("depth_" + i, depth[i]);
        e.putBoolean("depth_flip_x", flipX).putBoolean("depth_flip_y", flipY)
                .putFloat("depth_reach", reach).putFloat("depth_rest", rest).apply();
    }

    void back() {
        System.arraycopy(BASE, 0, depth, 0, LAYERS);
        flipX = flipY = false;
        reach = BASE_REACH;
        rest = BASE_REST;
    }

    /** How far a layer has moved, in dp, with the eye here. */
    float x(int layer, float eye) { return -depth[layer] * (flipX ? -eye : eye); }

    float y(int layer, float eye) { return -depth[layer] * (flipY ? -eye : eye); }

    /** To read out or paste: what to make the new {@link #BASE}. */
    @NonNull String words() {
        return "picture " + n(depth[0]) + ", wall " + n(depth[1]) + ", windows " + n(depth[2]) + ", names " + n(depth[3])
                + ", X " + (flipX ? "flipped" : "as is") + ", Y " + (flipY ? "flipped" : "as is")
                + ", reach " + n(reach) + ", rest " + n(rest);
    }

    private static String n(float v) { return String.valueOf(Math.round(v * 10) / 10f); }
}
