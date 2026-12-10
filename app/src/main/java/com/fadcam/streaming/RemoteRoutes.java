package com.fadcam.streaming;

/**
 * Settings a browser must never reach (owner 12-10): they widen who can open Remote, so they are changed on the
 * phone itself and the server refuses them whoever asks, signed in or not. Plain Java so the JVM harness can test it.
 */
public final class RemoteRoutes {

    private RemoteRoutes() {}

    /** True for a route only the phone's own screen may use. */
    public static boolean isPhoneOnly(String uri) {
        return uri != null && (uri.equals("/trust/set") || uri.startsWith("/trust/"));
    }
}
