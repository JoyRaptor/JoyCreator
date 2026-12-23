package com.fadcam.streaming;

/**
 * Which recordings a signed-in browser may watch, and which are written to the phone. Remote's page shows the camera only
 * (2026-12-23): a recording is off it unless its recorder asks to be on it, so the screen, and a face recorded beside the
 * screen, never reach a browser. Pure Java.
 */
public final class RemoteFeed {
    private RemoteFeed() {}

    /**
     * "Watch only" (no file kept) holds for what a browser can watch, while Remote is on. Everything else is written:
     * a screen recording that is neither on the page nor on the phone would be lost.
     */
    public static boolean writesFile(boolean onRemote, boolean remoteOn, boolean watchOnly) {
        return !(onRemote && remoteOn && watchOnly);
    }
}
