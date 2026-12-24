package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.motion.MotionBlurItem;

/**
 * Some keys are timed on the project's own clock rather than from the start of the thing they belong to: a
 * picture-in-picture's and an effect layer's move, and on anything an effect's values, a mask's shape and the motion
 * blur's shutter. When the thing itself MOVES they must be moved by hand, or they stay behind on the old spot (owner:
 * "keyframes only move if I'm dragging the object on the timeline"). A trim must not touch them: they already stay.
 *
 * <p>Keys are never clamped, so a move and its Undo are exact.</p>
 */
public final class KeyRide {
    private KeyRide() {
    }

    public static void by(@Nullable KeyframeSet pose, @Nullable FxStack fx, @Nullable CompositingSpec masks,
                          @Nullable MotionBlurItem blur, long ms) {
        if (ms == 0) return;
        if (pose != null) pose.shiftAll(ms);
        if (fx != null && fx.keys != null) fx.keys.shiftAll(ms);
        if (masks != null && masks.maskKeys != null) masks.maskKeys.shiftAll(ms);
        if (blur != null) blur.setRigidMotionShutterKeys(blur.getRigidMotionShutterKeys().shifted(ms));
    }

    /** The keys with each distance from {@code aboutMs} multiplied (the thing's speed changed), then moved by {@code ms}. */
    @Nullable
    static KeyframeSet retimed(@Nullable KeyframeSet from, long aboutMs, double ratio, long ms) {
        if (from == null) return null;
        KeyframeSet s = from.copy();
        for (KeyframeTrack t : s.tracks()) for (Keyframe k : t.keyframes) k.timeMs = retimed(k.timeMs, aboutMs, ratio, ms);
        return s;
    }

    static long retimed(long t, long aboutMs, double ratio, long ms) {
        return aboutMs + Math.round((t - aboutMs) * ratio) + ms;
    }

    @NonNull
    static com.fadcam.ui.faditor.motion.ShutterKeys retimed(@NonNull com.fadcam.ui.faditor.motion.ShutterKeys from,
                                                           long aboutMs, double ratio, long ms) {
        if (from.isEmpty()) return from;
        long[] s = from.shutterTimes(), m = from.mixTimes();
        double[] a = new double[s.length], o = new double[s.length], v = new double[m.length];
        for (int i = 0; i < s.length; i++) {
            a[i] = from.shutterAngle(i);
            o[i] = from.shutterOpen(i);
            s[i] = retimed(s[i], aboutMs, ratio, ms);
        }
        for (int i = 0; i < m.length; i++) {
            v[i] = from.mixValue(i);
            m[i] = retimed(m[i], aboutMs, ratio, ms);
        }
        return com.fadcam.ui.faditor.motion.ShutterKeys.of(s, a, o, m, v);
    }
}
