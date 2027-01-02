package com.fadcam.ui.capture.voice;

/**
 * Where the tape recorder's parts lie in a space: two reels side by side, the tape under them from roller to roller, the
 * head in the middle of it. Measured on a drawing 412 wide and made to fit; the tape comes closer to the reels where the
 * space is low. Pure, and shared by the reels ({@link VoiceReelView}) and the sound on the tape ({@link VoiceBarsLook}).
 */
final class VoiceDeck {
    /** Over the reels' middle, and under the tape, on the drawing. */
    private static final float OVER = 102f, UNDER = 60f, DROP_LOW = 148f, DROP_HIGH = 210f;

    /** One step of the drawing in pixels; a reel's radius; the reels' middles; the tape's line; half the tallest bar. */
    final float u, r, lx, rx, cy, tapeY, headX, rollL, rollR, bar;

    private VoiceDeck(float w, float h) {
        u = Math.max(0f, Math.min(w / 412f, h / (OVER + DROP_LOW + UNDER)));
        float drop = u <= 0f ? 0f : Math.max(DROP_LOW, Math.min(DROP_HIGH, h / u - OVER - UNDER));
        float mid = w / 2f;
        r = 81f * u;
        lx = mid - 102f * u;
        rx = mid + 102f * u;
        cy = (h - (OVER + drop + UNDER) * u) / 2f + OVER * u;
        tapeY = cy + drop * u;
        headX = mid - 2f * u;
        rollL = mid - 176f * u;
        rollR = mid + 176f * u;
        bar = Math.min(56f, drop - OVER + 6f) * u;
    }

    static VoiceDeck of(float w, float h) { return new VoiceDeck(w, h); }

    /**
     * Where a line lying against two wheels from outside touches them: {x1, y1, x2, y2}. {@code side} is 1 for the wheels'
     * left (the tape leaving) and -1 for their right (the tape coming in), for a second wheel under the first.
     */
    static float[] along(float x1, float y1, float r1, float x2, float y2, float r2, int side) {
        double dx = x2 - x1, dy = y2 - y1, d = Math.hypot(dx, dy);
        double c = Math.atan2(dy, dx) + side * Math.acos(Math.max(-1, Math.min(1, (r1 - r2) / Math.max(1e-3, d))));
        float cos = (float) Math.cos(c), sin = (float) Math.sin(c);
        return new float[]{x1 + r1 * cos, y1 + r1 * sin, x2 + r2 * cos, y2 + r2 * sin};
    }
}
