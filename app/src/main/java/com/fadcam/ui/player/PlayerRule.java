package com.fadcam.ui.player;

/**
 * The player's decisions as plain numbers (REB-REC, owner's picks 12-10): which gesture a finger started, how far a
 * slide seeks or turns the volume, where a skip lands, and where a video resumes. No Android, so the JVM tests check
 * it; {@link PlayerTouch} and {@link PlayerActivity} only apply the answers.
 */
public final class PlayerRule {

    private PlayerRule() {}

    public enum Gesture { NONE, SEEK, VOLUME, BRIGHTNESS, CLOSE }

    /**
     * A downward swipe starting in this top share of the screen closes the player (owner's pick B3: no top bar,
     * swipe down closes); everywhere else up and down are brightness and volume (pick F1).
     */
    public static final float CLOSE_STRIP = 0.15f;

    /** Below this a resume is not worth it: the video starts from the top. */
    public static final long RESUME_MIN_MS = 3_000L;
    /** This close to the end, the video is treated as watched and starts again from the top. */
    public static final long RESUME_END_MS = 3_000L;

    /**
     * The gesture a single finger has started, once it moved past the slop: up / down on the left half is brightness,
     * on the right half volume; sideways is seeking, except from the screen's edge strips, which belong to the
     * phone's own back gesture. Down from the top strip closes ({@link #CLOSE_STRIP}).
     */
    public static Gesture gesture(float startX, float startY, float dx, float dy, int width, int height,
                                  float slop, float edge) {
        if (width <= 0 || (Math.abs(dx) <= slop && Math.abs(dy) <= slop)) return Gesture.NONE;
        if (Math.abs(dy) > Math.abs(dx)) {
            if (dy > 0 && height > 0 && startY < height * CLOSE_STRIP) return Gesture.CLOSE;
            return startX > width / 2f ? Gesture.VOLUME : Gesture.BRIGHTNESS;
        }
        if (startX <= edge || startX >= width - edge) return Gesture.NONE;
        return Gesture.SEEK;
    }

    /** A sideways slide's seek: one eighth of the width is one second (at least 20 px per second). */
    public static long seekDeltaMs(float dx, int width) {
        int pxPerSecond = Math.max(20, Math.round(width / 8f));
        return (long) ((dx / pxPerSecond) * 1000L);
    }

    /** Where a seek lands, kept inside the video (duration <= 0: unknown, only kept above zero). */
    public static long clamp(long targetMs, long durationMs) {
        if (targetMs < 0) return 0;
        return durationMs > 0 ? Math.min(durationMs, targetMs) : targetMs;
    }

    /** A double-tap or a skip button: {@code seconds} forward or back from {@code positionMs}. */
    public static long skip(long positionMs, boolean forward, int seconds, long durationMs) {
        long step = Math.max(1, seconds) * 1000L;
        return clamp(forward ? positionMs + step : positionMs - step, durationMs);
    }

    /** The volume after sliding {@code dy} px (up is louder) over a screen {@code height} px tall. */
    public static int volume(int startVolume, int maxVolume, float dy, int height) {
        if (maxVolume <= 0 || height <= 0) return startVolume;
        float share = -dy / height;
        return Math.max(0, Math.min(maxVolume, startVolume + Math.round(share * maxVolume)));
    }

    /** The window brightness (0..1) after sliding {@code dy} px (up is brighter). */
    public static float brightness(float start, float dy, int height) {
        if (height <= 0) return start;
        return Math.max(0f, Math.min(1f, start + (-dy / height)));
    }

    /**
     * Where a video opens: where it was left, unless that was in its first seconds or its last ones (watched), then
     * from the top. {@code durationMs} <= 0 (not known yet) trusts a saved place.
     */
    public static long resumeAt(long savedMs, long durationMs) {
        if (savedMs < RESUME_MIN_MS) return 0L;
        if (durationMs > 0 && savedMs > durationMs - RESUME_END_MS) return 0L;
        return savedMs;
    }

    /**
     * The place to remember on leaving: where it is, except the last seconds (watched to the end), which is
     * remembered as the top, so a finished video opens from the start (emulator run 48514598157 reopened it at its end).
     */
    public static long placeToSave(long positionMs, long durationMs) {
        if (positionMs < 0) return 0L;
        if (durationMs > 0 && positionMs > durationMs - RESUME_END_MS) return 0L;
        return positionMs;
    }

    /** The playing-time label: "m:ss", or "h:mm:ss" from an hour. */
    public static String clock(long ms) {
        long s = Math.max(0L, ms) / 1000L;
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, sec)
                     : String.format(java.util.Locale.ROOT, "%d:%02d", m, sec);
    }

    /** The time under a finger on the bar, to the hundredth: "0:03.42" (a frame is three or four of them). */
    public static String fineClock(long ms) {
        return clock(ms) + String.format(java.util.Locale.ROOT, ".%02d", Math.max(0L, ms) % 1000L / 10L);
    }

    /** A saved frame's file name: the video's name without its ending, and the moment, e.g. "Beach 1m05s.jpg". */
    public static String frameName(String videoName, long positionMs) {
        String base = videoName == null || videoName.trim().isEmpty() ? "Frame" : videoName.trim();
        int dot = base.lastIndexOf('.');
        if (dot > 0) base = base.substring(0, dot);
        base = base.replaceAll("[\\\\/:*?\"<>|]", "_");
        long s = Math.max(0L, positionMs) / 1000L;
        return String.format(java.util.Locale.ROOT, "%s %dm%02ds.jpg", base, s / 60, s % 60);
    }

    /** A touch at {@code x} on a seek bar {@code width} px wide, as a share of the video (0..1). */
    public static float fraction(float x, int width) {
        if (width <= 0) return 0f;
        return Math.max(0f, Math.min(1f, x / width));
    }
}
