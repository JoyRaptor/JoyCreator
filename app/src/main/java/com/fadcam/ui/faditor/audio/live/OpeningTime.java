package com.fadcam.ui.faditor.audio.live;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How long a sound takes here from asking to its first sample, learnt from the ones before it. An MP3 says nowhere where its
 * tenth minute begins: every reader that starts there goes through the file up to it, and four lanes that did so in the same
 * two seconds were up to 2.7 s late (Note 9, 12-24). So each file also has what a minute of depth costs.
 */
final class OpeningTime {
    /** Deeper than this it is no longer the plain opening alone. */
    private static final long NEAR_MS = 10_000;
    /** Never believed to take longer: a stall of the phone says nothing about a file. */
    private static final float MOST_MS = 6_000;

    private volatile float plain = 80;
    private final Map<String, Float> aMinute = new ConcurrentHashMap<>();

    /** What opening {@code file} at {@code atMs} will take, in ms. */
    float of(String file, long atMs) {
        Float m = aMinute.get(file);
        return Math.min(MOST_MS, plain + (m == null || atMs <= NEAR_MS ? 0 : m * atMs / 60_000f));
    }

    /** The plain opening, for the log. */
    float plain() { return plain; }

    /** It took {@code ms}. */
    void took(String file, long atMs, float ms) {
        if (atMs <= NEAR_MS) { plain += (ms - plain) * 0.3f; return; }
        float now = Math.max(0, Math.min(MOST_MS, ms) - plain) * 60_000f / atMs;
        Float was = aMinute.get(file);
        // slower is believed at once, or the next one is late too; faster bit by bit
        aMinute.put(file, was == null || now > was ? now : was + (now - was) * 0.3f);
    }
}
