package com.fadcam.streaming;

/**
 * The one door every Remote request passes (12-22). It decides from the facts of the request whether the server may
 * act on it at all. Plain Java, so the JVM harness can attack it.
 *
 * <p>Order matters: what no visitor may ever do comes first, then what only a web page tricking someone's browser
 * would send, then the lock.
 */
public final class RemoteGate {

    public enum Verdict { OK, PHONE_ONLY, WRONG_HOST, OTHER_SITE, TOO_BIG, LOCKED }

    /** The largest body any Remote request needs is a short JSON line. */
    static final long MAX_BODY = 16 * 1024;

    private RemoteGate() {}

    /**
     * @param post          true for POST
     * @param uri           the path asked for
     * @param host          the Host header (the address the browser thinks it is talking to)
     * @param origin        the Origin header, or null when none was sent
     * @param contentLength the Content-Length header, or null
     * @param signedIn      this browser entered the code or the password
     * @param trusted       the phone trusts the Wi-Fi this request came from
     */
    public static Verdict check(boolean post, String uri, String host, String origin, String contentLength,
                                boolean signedIn, boolean trusted) {
        if (RemoteRoutes.isPhoneOnly(uri)) return Verdict.PHONE_ONLY;
        // A web page can point its own name at this phone's address and borrow a visitor's browser. The phone is only
        // ever opened by its number, so a request under any other name is that trick.
        if (!isNumberAddress(host)) return Verdict.WRONG_HOST;
        // A page on another site that posts here says so in Origin.
        if (origin != null && !origin.trim().equalsIgnoreCase("http://" + host.trim())) return Verdict.OTHER_SITE;
        if (!smallBody(contentLength)) return Verdict.TOO_BIG;
        if (RemoteRoutes.isOpen(post, uri)) return Verdict.OK;
        // Trust lets a visitor watch and control; it never lets one make a key that outlives it.
        if (RemoteRoutes.needsSignIn(uri)) return signedIn ? Verdict.OK : Verdict.LOCKED;
        return signedIn || trusted ? Verdict.OK : Verdict.LOCKED;
    }

    /** True for "192.168.1.20", "192.168.1.20:8080", "[fe80::1]:8080" and "localhost": never for a name. */
    static boolean isNumberAddress(String host) {
        if (host == null) return false;
        String h = host.trim();
        if (h.startsWith("[")) return h.matches("\\[[0-9a-fA-F:.]+(%[0-9a-zA-Z]+)?\\](:\\d{1,5})?");
        if (h.matches("(?i)localhost(:\\d{1,5})?")) return true;
        return h.matches("\\d{1,3}(\\.\\d{1,3}){3}(:\\d{1,5})?");
    }

    private static boolean smallBody(String contentLength) {
        if (contentLength == null) return true;
        try {
            long n = Long.parseLong(contentLength.trim());
            return n >= 0 && n <= MAX_BODY;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
