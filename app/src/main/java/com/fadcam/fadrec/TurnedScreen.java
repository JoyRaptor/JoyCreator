package com.fadcam.fadrec;

/**
 * The screen turning while it is being recorded (owner, 12-16): the file's size is fixed when recording starts, and a
 * screen that turns afterwards used to be shrunk into it with black bars (a sideways screen in an upright file lost
 * two thirds of its pixels). Now the turned screen is captured at full size and laid sideways into the file; at the end
 * a file that was sideways for most of its length is marked to play turned (a rotation tag), so it shows upright.
 * Pure maths, no Android imports (it runs in the JVM harness).
 */
public final class TurnedScreen {
    /** The rotation tag a mostly-sideways file gets: players turn the picture a quarter clockwise. */
    public static final int SAVED_TURN = 90;

    private TurnedScreen() {}

    /** True when the screen's shape (wide or tall) differs from the file's. A square screen is never sideways. */
    public static boolean sideways(int fileW, int fileH, int screenW, int screenH) {
        if (screenW == screenH || fileW == fileH) return false;
        return (fileW > fileH) != (screenW > screenH);
    }

    /**
     * The size the screen is captured at: the file's own pixels, in the screen's shape. A sideways screen is captured at
     * the file's size turned (1088x1920 file, wide screen: 1920x1088), so no pixel is lost when it is laid sideways in.
     */
    public static int[] captureSize(int fileW, int fileH, int screenW, int screenH) {
        return sideways(fileW, fileH, screenW, screenH) ? new int[] {fileH, fileW} : new int[] {fileW, fileH};
    }

    /**
     * The size the screen is captured at. {@code fill}: big enough, in the screen's own shape, to cover the whole film, so
     * that nothing black is left where the shapes differ; what hangs over is cut off evenly by {@link #filmTurn}.
     * Shapes a few pixels apart (a film's sides come in whole blocks) count as the same: nothing is cut for those.
     */
    public static int[] captureSize(int fileW, int fileH, int screenW, int screenH, boolean fill) {
        int[] film = captureSize(fileW, fileH, screenW, screenH);
        if (!fill || screenW <= 0 || screenH <= 0) return film;
        double wide = film[0] / (double) screenW, high = film[1] / (double) screenH, fit = Math.min(wide, high);
        if (film[0] - screenW * fit <= 16 && film[1] - screenH * fit <= 16) return film;
        double k = Math.max(wide, high);
        return new int[] {Math.max(film[0], even(screenW * k)), Math.max(film[1], even(screenH * k))};
    }

    private static int even(double side) {
        return (int) Math.ceil((side - 0.001) / 2) * 2;
    }

    /**
     * From a place in the film to the place in the captured picture seen there: the middle part that fills the film, laid
     * sideways when the screen is turned. Null when the film is the captured picture as it is.
     */
    public static float[] filmTurn(int fileW, int fileH, int[] captured, boolean sideways) {
        float across = fileW / (float) (sideways ? captured[1] : captured[0]);
        float down = fileH / (float) (sideways ? captured[0] : captured[1]);
        if (!sideways && across >= 1f && down >= 1f) return null;
        float[] m = sideways ? texTurn() : new float[] {1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f};
        float atX = (1f - across) / 2f, atY = (1f - down) / 2f;      // the film's corner within the whole picture
        for (int i = 0; i < 2; i++) {
            m[12 + i] += m[i] * atX + m[4 + i] * atY;
            m[i] *= across;
            m[4 + i] *= down;
        }
        return m;
    }

    /**
     * The picture-coordinate turn that lays a captured screen sideways into the file: the picture turned a quarter
     * anticlockwise, so a player honouring {@link #SAVED_TURN} shows it upright. Maps (u, v) to (v, 1 - u); a 4x4
     * column-major matrix, applied before the capture's own transform (like a mirror flip).
     */
    public static float[] texTurn() {
        return new float[] {
                0f, -1f, 0f, 0f,
                1f, 0f, 0f, 0f,
                0f, 0f, 1f, 0f,
                0f, 1f, 0f, 1f,
        };
    }

    /** Corners {x, y, ...} as watched (-1..1, y up), moved to where they lie in the file before {@link #SAVED_TURN}. */
    public static void layDown(float[] corners) {
        for (int i = 0; i < corners.length; i += 2) {
            float x = corners[i];
            corners[i] = -corners[i + 1];
            corners[i + 1] = x;
        }
    }

    /** Where {@link #texTurn()} sends a picture coordinate: {u', v'}. */
    public static float[] turn(float u, float v) {
        float[] m = texTurn();
        return new float[] {m[0] * u + m[4] * v + m[12], m[1] * u + m[5] * v + m[13]};
    }

    /** How long a file has been upright and sideways, to decide its rotation tag when it is finished (thread-safe). */
    public static final class Tally {
        private long since = -1;
        private boolean sideways;
        private long uprightMs;
        private long sidewaysMs;

        /** The screen's state from {@code nowMs} on (call at the start, and at every turn). */
        public synchronized void at(long nowMs, boolean isSideways) {
            close(nowMs);
            since = nowMs;
            sideways = isSideways;
        }

        private void close(long nowMs) {
            if (since < 0) return;
            long d = Math.max(0, nowMs - since);
            if (sideways) sidewaysMs += d; else uprightMs += d;
            since = nowMs;
        }

        /** The finished file's rotation tag: {@link #SAVED_TURN} when it was sideways for most of its length, else 0. */
        public synchronized int savedTurn(long nowMs) {
            close(nowMs);
            return sidewaysMs > uprightMs ? SAVED_TURN : 0;
        }

        public synchronized long uprightMs() { return uprightMs; }
        public synchronized long sidewaysMs() { return sidewaysMs; }

        /** A new file (a segment) starts at {@code nowMs}, in the screen's current state. */
        public synchronized void restart(long nowMs) {
            uprightMs = 0;
            sidewaysMs = 0;
            since = nowMs;
        }
    }
}
