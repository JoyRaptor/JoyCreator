package com.fadcam.motion.domain.trigger;

import com.fadcam.motion.domain.model.MotionSettings;
import com.fadcam.motion.domain.model.MotionSignal;
import com.fadcam.motion.domain.model.MotionTriggerMode;
import com.fadcam.motion.domain.policy.MotionPolicy;
import com.fadcam.motion.domain.state.MotionStateMachine;

/**
 * Sound-triggered capture (SHELL-51): how loud the microphone is, run through the same start / hold /
 * tail rules as motion-triggered capture ({@link MotionStateMachine}), so one sensitivity and one
 * "keep recording after" time mean the same for both. Plain Java.
 */
public final class SoundTrigger {

    /** Quieter than this (dB below full scale) counts as nothing. */
    private static final double FLOOR_DB = -60.0;
    /** A sound has to last this long before it starts a recording, so a click does not. */
    private static final int ARM_MS = 120;

    private final MotionStateMachine machine = new MotionStateMachine(new MotionPolicy());
    private final MotionSettings settings;

    public SoundTrigger(int sensitivity, int keepRecordingMs) {
        settings = new MotionSettings(true, MotionTriggerMode.ANY_MOTION, sensitivity, 0, ARM_MS,
                keepRecordingMs, 0, false);
    }

    /** A piece of 16-bit little-endian microphone sound heard at {@code nowMs}: what to do now. */
    public synchronized MotionStateMachine.TransitionAction onPcm(byte[] pcm, int length, long nowMs) {
        return machine.onSignal(settings, new MotionSignal(nowMs, loudness(pcm, length), false));
    }

    /** 0 (silence) to 1 (full scale), even steps in decibels. */
    public static float loudness(byte[] pcm, int length) {
        int samples = Math.min(length, pcm.length) / 2;
        if (samples <= 0) return 0f;
        double sum = 0;
        for (int i = 0; i < samples; i++) {
            int v = (short) ((pcm[2 * i] & 0xFF) | (pcm[2 * i + 1] << 8));
            sum += (double) v * v;
        }
        double rms = Math.sqrt(sum / samples);
        if (rms <= 0) return 0f;
        double db = 20.0 * Math.log10(rms / 32767.0);
        return (float) Math.max(0.0, Math.min(1.0, (db - FLOOR_DB) / -FLOOR_DB));
    }
}
