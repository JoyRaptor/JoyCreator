package com.fadcam.vislab.studio;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.VisLabKeys;
import com.fadcam.ui.faditor.tools.KnobFollow;

/**
 * W1-P007 in the visualizer drawer: one of a look's knobs (Reactivity, Fade, Brightness, Colour,
 * Size, Speed, or the look's own key knobs) follows a Studio object's movement or size.
 *
 * <p>The same baking as the FX drawers ({@link KnobFollow}): ordinary keys on the knob, so the
 * preview and the export draw them alike and the user can nudge or delete them. Two things differ
 * here: a visualizer's keys are kept in its own time (ms from its start), and only the stretch
 * where the object and the visualizer are both on screen is baked.</p>
 *
 * <p>Android-free; tested by {@code tools/jvm-harness/VisKnobFollowTest}.</p>
 */
public final class VisKnobFollow {

    /** Nothing written: the object and the visualizer are never on screen together. */
    public static final int APART = -1;
    /** Nothing written: the object does not move (in that reading) while both are on screen. */
    public static final int STILL = 0;

    private VisKnobFollow() { }

    /**
     * Replace {@code key}'s keys with {@code src}'s reading {@code prop} (index into
     * {@link KnobFollow#PROPS}) over the time both are on screen: the lowest reading at the knob's
     * value there, the highest half its range away.
     *
     * @return the number of keys written, or {@link #APART} / {@link #STILL} (nothing changed)
     */
    public static int apply(@NonNull VisLabKeys keys, @NonNull String key, float min, float max,
                            @NonNull KnobFollow.Source src, int prop, long itemStartMs, long itemEndMs) {
        long end = itemEndMs <= itemStartMs ? Long.MAX_VALUE : itemEndMs;
        long t0 = Math.max(Math.max(0L, src.startMs), itemStartMs);
        long t1 = Math.min(src.endMs, end);
        if (t1 == Long.MAX_VALUE) t1 = t0 + KnobFollow.OPEN_END_MS;
        if (t1 <= t0) return APART;
        float now = keys.at(key, t0 - itemStartMs);
        KnobFollow.Keys baked = KnobFollow.bake(src.readings[prop], t0, t1, now,
                KnobFollow.target(now, min, max), 0.02f);
        if (baked == null) return STILL;
        keys.keys().removeProperty(key);
        KeyframeTrack track = keys.keys().getOrCreate(key);
        for (int i = 0; i < baked.size(); i++) {
            track.put(baked.ms[i] - itemStartMs, baked.value[i], Easing.LINEAR);
        }
        return baked.size();
    }
}
