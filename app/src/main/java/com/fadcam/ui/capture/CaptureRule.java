package com.fadcam.ui.capture;

import java.util.Locale;

/**
 * The Capture screen's pure rules (REB-CAM step 2, owner's picks 12-10): which mode is remembered, the elapsed time
 * and the time left (the same sums the classic home screen does), the three facts' words, the first-times hint, and
 * the zoom and brightness a finger asks for. Plain Java, tested on a PC by tools/capture-tests.
 */
public final class CaptureRule {

    private CaptureRule() {}

    /** The 3-way toggle in the top bar, in the order it shows (B2 as the owner changed it). */
    public enum Mode {
        CAMERA("camera"), SCREEN("screen"), AUDIO("audio");

        public final String key;

        Mode(String key) { this.key = key; }

        /** The remembered mode; anything unknown (or nothing yet) opens the camera. */
        public static Mode fromKey(String key) {
            if (key != null) for (Mode m : values()) if (m.key.equals(key)) return m;
            return CAMERA;
        }

        /** The mode at a toggle position; out of range is the camera. */
        public static Mode at(int index) {
            Mode[] all = values();
            return index >= 0 && index < all.length ? all[index] : CAMERA;
        }
    }

    /** How many times the "tap to focus · pinch to zoom · slide to brighten" hint shows (E3: the first few). */
    public static final int HINT_TIMES = 3;

    /**
     * On the full-screen picture: whether a tap here only brings the buttons or puts them away, instead of focusing.
     * Always with tap-to-focus off; otherwise near the edges where the buttons stand (top, bottom, and the right side
     * when the phone lies on its side). {@code fx, fy}: 0 to 1 across and down the picture.
     */
    public static boolean tapIsForButtons(boolean tapToFocus, boolean sideways, float fx, float fy) {
        if (!tapToFocus) return true;
        if (fy < 0.12f || fy > (sideways ? 0.80f : 0.72f)) return true;
        return sideways && fx > 0.86f;
    }

    /** True while the hint should still show, after it has shown {@code shown} times. */
    public static boolean showHint(int shown) {
        return shown < HINT_TIMES;
    }

    /** The mode may change only between takes: a live take keeps its mode. */
    public static boolean canSwitchMode(boolean liveTake) {
        return !liveTake;
    }

    /** A take with no start time after this long never began. */
    static final long START_CHECK_MS = 8000L;
    /** How often a take on screen is checked against the recorder itself. */
    static final long ALIVE_CHECK_MS = 3000L;

    /**
     * True when the screen shows a take the recorder may not be making: it announces "started" before the camera has
     * opened, and gives up without a word when the camera fails, so the button said "recording" for good.
     */
    public static boolean askRecorder(boolean live, boolean hasStartTime, boolean recorderRunning, long sinceCheckMs) {
        if (!live) return false;
        return !recorderRunning ? sinceCheckMs > ALIVE_CHECK_MS : !hasStartTime && sinceCheckMs > START_CHECK_MS;
    }

    /** A film that is closed sooner than this is closed without a word. */
    static final long SAVING_WORDS_MS = 500L;
    /** A photo pressed while the last film is being closed waits this long for it, and no longer. */
    static final long PHOTO_WAITS_MS = 5000L;

    /** True while the picture says that the last film is being saved. */
    public static boolean saysSaving(boolean closing, long closingForMs) {
        return closing && closingForMs >= SAVING_WORDS_MS;
    }

    /** What becomes of a photo that was pressed while the last film was being closed. */
    public enum Kept { WAIT, TAKE, FILM_TOO_LONG, NO_PICTURE }

    /**
     * It is taken as soon as the film is closed and the camera's picture is there; it never goes off long after the press.
     *
     * @param closing   the film is still being closed
     * @param picture   the camera's own new picture is on screen
     * @param pressedMs since the press
     */
    public static Kept kept(boolean closing, boolean picture, long pressedMs) {
        if (closing) return pressedMs >= PHOTO_WAITS_MS ? Kept.FILM_TOO_LONG : Kept.WAIT;
        if (pressedMs >= 2 * PHOTO_WAITS_MS) return Kept.NO_PICTURE;
        return picture ? Kept.TAKE : Kept.WAIT;
    }

    /**
     * D2 lights magenta while a take that started "on motion" or "on sound" is waiting: the recorder holds such a
     * take paused until something moves or is heard.
     */
    public static boolean waiting(boolean triggeredTake, boolean live, boolean paused) {
        return triggeredTake && live && paused;
    }

    /**
     * Elapsed recording time: anchor − start − time spent paused, where the anchor is the moment the pause began
     * while paused and now otherwise (the recorder's own sum, RecordingService; all times on the elapsed clock).
     */
    public static long elapsedMs(boolean paused, long now, long start, long pauseStartedAt, long pausedTotal) {
        if (start <= 0L) return 0L;
        long anchor = paused && pauseStartedAt > 0L ? pauseStartedAt : now;
        return Math.max(0L, anchor - start - Math.max(0L, pausedTotal));
    }

    /** Free bytes less what the take so far has written (bitrate × elapsed); never below zero. */
    public static long bytesLeft(long available, long elapsedMs, long bitsPerSecond, boolean live) {
        long left = available;
        if (live && elapsedMs > 0L && bitsPerSecond > 0L) {
            left -= Math.min(available, elapsedMs * bitsPerSecond / 8000L);
        }
        return Math.max(0L, left);
    }

    /** Seconds of recording the free space holds at this bitrate: bytes × 8 / bitrate; −1 when unknown. */
    public static long secondsLeft(long bytes, long bitsPerSecond) {
        if (bitsPerSecond <= 0L || bytes < 0L) return -1L;
        return bytes * 8L / bitsPerSecond;
    }

    /** "2d 19h", "3h 12m", "45m", "under 1m"; an unknown time is a dash. */
    public static String leftLabel(long seconds) {
        if (seconds < 0L) return "—";
        long d = seconds / 86_400L, h = seconds % 86_400L / 3600L, m = seconds % 3600L / 60L;
        if (d > 0) return d + "d " + h + "h";
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m";
        return "<1m";
    }

    /** The info card's elapsed time: "0m 0s", "1m 23s", "1h 2m 3s". */
    public static String elapsedLabel(long ms) {
        long s = Math.max(0L, ms) / 1000L;
        long h = s / 3600L, m = s % 3600L / 60L, sec = s % 60L;
        if (h > 0) return h + "h " + m + "m " + sec + "s";
        return m + "m " + sec + "s";
    }

    /** The time pill on the picture: "1:23", from an hour "1:02:05". */
    public static String clock(long ms) {
        long s = Math.max(0L, ms) / 1000L;
        long h = s / 3600L, m = s % 3600L / 60L, sec = s % 60L;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, sec);
        return String.format(Locale.US, "%d:%02d", m, sec);
    }

    /** The quality name from the frame size (its short side): 4K, QHD, FHD, HD, or the line count. */
    public static String quality(int width, int height) {
        int s = Math.min(width, height);
        if (s <= 0) return "";
        if (s >= 2160) return "4K";
        if (s >= 1440) return "QHD";
        if (s >= 1080) return "FHD";
        if (s >= 720) return "HD";
        return s + "p";
    }

    /** The pinch: the zoom it started from times the fingers' spread, kept inside what the lens can do. */
    public static float zoom(float base, float scale, float min, float max) {
        float z = base * scale;
        if (Float.isNaN(z)) z = base;
        return Math.max(min, Math.min(max, z));
    }

    /**
     * The up/down slide: a whole picture's height moves across the whole exposure range; up is brighter. Kept
     * inside the range; an unmeasured picture changes nothing.
     */
    public static int exposure(int startEv, float dy, int height, int min, int max) {
        if (height <= 0 || max <= min) return Math.max(min, Math.min(max, startEv));
        int ev = startEv + Math.round(-dy / height * (max - min));
        return Math.max(min, Math.min(max, ev));
    }
}
