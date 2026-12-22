package com.fadcam.streaming;

/** Which Remote addresses are open, need a sign-in, or belong to the phone alone. Plain Java for the JVM harness. */
public final class RemoteRoutes {

    private RemoteRoutes() {}

    /** Settings that widen who can open Remote: only the phone's own screen changes them, signed in or not. */
    public static boolean isPhoneOnly(String uri) {
        return uri != null && (uri.equals("/trust") || uri.startsWith("/trust/"));
    }

    /** What anyone on the Wi-Fi may reach: the page, its own files, and the way in. Nothing from the camera. */
    public static boolean isOpen(boolean post, String uri) {
        if (uri == null) return false;
        if (post) return "/auth/login".equals(uri) || "/auth/logout".equals(uri);
        return "/".equals(uri) || "/auth/check".equals(uri)
                || ((uri.startsWith("/css/") || uri.startsWith("/js/") || uri.startsWith("/assets/"))
                    && !uri.contains(".."));
    }

    /** What a trusted Wi-Fi alone does not open: it would leave a key that works after the trust has ended. */
    public static boolean needsSignIn(String uri) {
        return "/auth/changePassword".equals(uri);
    }
}
