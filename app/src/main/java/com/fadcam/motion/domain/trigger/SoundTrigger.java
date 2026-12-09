package com.fadcam.motion.domain.trigger;

import com.fadcam.motion.domain.model.MotionSettings;
import com.fadcam.motion.domain.model.MotionSignal;
import com.fadcam.motion.domain.model.MotionTriggerMode;
import com.fadcam.motion.domain.policy.MotionPolicy;
import com.fadcam.motion.domain.state.MotionSessionState;
import com.fadcam.motion.domain.state.MotionStateMachine;

import java.util.ArrayList;
import java.util.Collections;

/**
 * Sound-triggered capture (SHELL-51): how loud the microphone is, run through the same start / hold /
 * tail rules as motion-triggered capture ({@link MotionStateMachine}), so one sensitivity and one
 * "keep recording after" time mean the same for both. Plain Java.
 *
 * <p>It learns the room (FLD-c, 12-09). A fixed loudness line failed in a real living room: the Note 9 heard
 * about -44 dB of hum, above the default line, so a take started on nothing and never paused. Now the first
 * second after record is pressed is taken as the room's quiet, and the sensitivity means "this much louder than
 * the room". The room level follows the room: it drops at once when things get quieter, and creeps up slowly
 * when a steady sound (a fan) stays, quickly while waiting and very slowly while recording.</p>
 */
public final class SoundTrigger {

    /** Quieter than this (dB below full scale) counts as nothing. */
    private static final double FLOOR_DB = -60.0;
    /** A sound has to last this long before it starts a recording, so a click does not. */
    private static final int ARM_MS = 120;
    /** How long it listens to the room before anything can start a recording. */
    private static final long LEARN_MS = 1000;
    /** Sensitivity 0..100 spreads over this many dB above the room. */
    private static final double RANGE_DB = 40.0;
    /** How fast a louder steady room is learned while waiting, and while recording. */
    private static final double RISE_WAITING_DB_PER_S = 0.5;
    private static final double RISE_RECORDING_DB_PER_S = 0.1;
    /** How much of the gap to a quieter room is closed each piece of sound. */
    private static final double FALL = 0.3;

    private final MotionStateMachine machine = new MotionStateMachine(new MotionPolicy());
    private final MotionSettings settings;
    private final ArrayList<Double> learning = new ArrayList<>();
    private long firstMs = Long.MIN_VALUE;
    private long lastMs = Long.MIN_VALUE;
    private double roomDb = Double.NaN;

    public SoundTrigger(int sensitivity, int keepRecordingMs) {
        settings = new MotionSettings(true, MotionTriggerMode.ANY_MOTION, sensitivity, 0, ARM_MS,
                keepRecordingMs, 0, false);
    }

    /** A piece of 16-bit little-endian microphone sound heard at {@code nowMs}: what to do now. */
    public synchronized MotionStateMachine.TransitionAction onPcm(byte[] pcm, int length, long nowMs) {
        double db = decibels(pcm, length);
        if (firstMs == Long.MIN_VALUE) firstMs = nowMs;
        float score = 0f;
        if (Double.isNaN(roomDb)) {
            learning.add(db);
            if (nowMs - firstMs >= LEARN_MS) {
                Collections.sort(learning);
                roomDb = learning.get(learning.size() / 5);   // a quiet moment, not a passing word
                learning.clear();
            }
        } else {
            follow(db, nowMs);
            score = (float) Math.max(0.0, Math.min(1.0, (db - roomDb) / RANGE_DB));
        }
        lastMs = nowMs;
        return machine.onSignal(settings, new MotionSignal(nowMs, score, false));
    }

    private void follow(double db, long nowMs) {
        if (db < roomDb) {
            roomDb += (db - roomDb) * FALL;
            return;
        }
        double seconds = lastMs == Long.MIN_VALUE ? 0 : Math.max(0, nowMs - lastMs) / 1000.0;
        double rate = machine.getState() == MotionSessionState.IDLE ? RISE_WAITING_DB_PER_S : RISE_RECORDING_DB_PER_S;
        roomDb = Math.min(db, roomDb + rate * seconds);
    }

    /** Loudness in dB below full scale, never quieter than {@link #FLOOR_DB}. */
    static double decibels(byte[] pcm, int length) {
        int samples = Math.min(length, pcm.length) / 2;
        if (samples <= 0) return FLOOR_DB;
        double sum = 0;
        for (int i = 0; i < samples; i++) {
            int v = (short) ((pcm[2 * i] & 0xFF) | (pcm[2 * i + 1] << 8));
            sum += (double) v * v;
        }
        double rms = Math.sqrt(sum / samples);
        if (rms <= 0) return FLOOR_DB;
        return Math.max(FLOOR_DB, 20.0 * Math.log10(rms / 32767.0));
    }

    /** 0 (silence) to 1 (full scale), even steps in decibels. */
    public static float loudness(byte[] pcm, int length) {
        return (float) Math.max(0.0, Math.min(1.0, (decibels(pcm, length) - FLOOR_DB) / -FLOOR_DB));
    }
}
