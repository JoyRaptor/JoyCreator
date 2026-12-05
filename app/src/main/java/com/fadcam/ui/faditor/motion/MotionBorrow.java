package com.fadcam.ui.faditor.motion;

import androidx.annotation.NonNull;

import java.util.Objects;

/**
 * STU-7 plan step 3 (owner, 11-28): the Motion Blur an object takes from the effect layer above
 * it, when the object has no Motion Blur card of its own.
 *
 * <p>It has the same shape as an object's own settings, so every producer that already blurs an
 * object (pictures, titles, sprites, characters, puppets, PiPs, keyframed clips, filmed video)
 * blurs it with the layer's settings and its own motion, in the preview and the export alike,
 * with no new drawing code. The layer's time on the timeline is folded into {@link #keys}: Mix
 * is 0 (sharp) outside it ({@link ShutterKeys#windowed}).</p>
 *
 * <p>Never saved: {@link MotionLayers#resolve} works it out again from the timeline whenever the
 * project is loaded or changed, so it can never disagree with the layers.</p>
 */
public record MotionBorrow(@NonNull String layerId, @NonNull MotionShutter.Controls shutter,
                           @NonNull ShutterKeys keys, boolean exportOnly) {
    public MotionBorrow {
        Objects.requireNonNull(layerId);
        Objects.requireNonNull(shutter);
        Objects.requireNonNull(keys);
    }
}
