package com.fadcam.services;

/**
 * REC-uw: when a picked back lens fails a few seconds into a take, record on the main back lens instead of leaving an
 * empty file. The Tab S8's ultra-wide (camera 2) failed with device error 4 and every take on it was 0.0 s (queue
 * 289/298). Pure Java so tools/capture-tests can check it.
 */
public final class EarlyFailover {
    /** A failure this soon after the take was asked for counts as "the lens could not record". */
    public static final long WINDOW_MS = 5000;
    /** CameraDevice.StateCallback.ERROR_CAMERA_DEVICE / ERROR_CAMERA_SERVICE: the camera broke, not "in use". */
    static final int ERROR_CAMERA_DEVICE = 4, ERROR_CAMERA_SERVICE = 5;
    /** Below this a failed take holds no picture worth keeping (one second of 1080p is several MB). */
    public static final long EMPTY_BYTES = 64 * 1024;

    private EarlyFailover() {}

    /**
     * The back camera to start the take again on, or null to keep the old behaviour (stop the take).
     * Only a broken back lens other than the main one fails over, once per take, inside {@link #WINDOW_MS}.
     */
    public static String fallbackFor(int error, boolean taking, long msSinceAsked, boolean front,
                                     String failedId, String mainId, boolean alreadyTried) {
        if (error != ERROR_CAMERA_DEVICE && error != ERROR_CAMERA_SERVICE) return null;
        if (!taking || front || alreadyTried) return null;
        if (msSinceAsked < 0 || msSinceAsked > WINDOW_MS) return null;
        if (failedId == null || mainId == null || failedId.equals(mainId)) return null;
        return mainId;
    }

    /** The failed take's file may be removed only when it is ours and holds nothing. */
    public static boolean emptyTake(long bytes) {
        return bytes >= 0 && bytes < EMPTY_BYTES;
    }
}
