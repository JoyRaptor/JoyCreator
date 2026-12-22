package com.fadcam.streaming;

/**
 * Whether a browser may open Remote without a code because the phone is on the person's trusted home Wi-Fi
 * (owner 12-10). Plain Java so the JVM harness can test it. The decision uses only what the phone itself knows
 * (its opt-in, its current network, the socket address of the request); nothing the browser sends.
 *
 * <p>Trusted only when ALL hold: the opt-in is on, the phone's network now is the saved one (name and gateway) and
 * has a password of its own, and the request comes from another device on the phone's own subnet. Anything unknown is
 * "not trusted", so a code is required.
 */
public final class RemoteTrust {

    private RemoteTrust() {}

    /** What the phone can tell about the Wi-Fi it is on. */
    public enum Lock { SECURED, OPEN, UNKNOWN }

    public static boolean isTrusted(boolean optIn, String trustedSsid, String trustedGateway,
                                    String currentSsid, String currentGateway, Lock lock,
                                    String phoneIp, String requestIp) {
        if (!optIn) return false;
        if (!canTrust(trustedSsid, trustedGateway, Lock.SECURED)) return false;
        if (!canTrust(currentSsid, currentGateway, lock)) return false;
        if (!trustedSsid.equals(currentSsid)) return false;
        if (!trustedGateway.equals(currentGateway)) return false;
        // The phone's own address is another app on this phone, not someone at home.
        if (phoneIp == null || requestIp == null || phoneIp.trim().equals(requestIp.trim())) return false;
        return onSameLocalNetwork(phoneIp, requestIp);
    }

    /**
     * Whether a network can be trusted at all: its name and gateway are readable and it has a password. An open
     * network lets anyone in, and anyone can copy its name, so it is never trusted.
     */
    public static boolean canTrust(String ssid, String gateway, Lock lock) {
        return known(ssid) && gateway != null && !gateway.trim().isEmpty() && lock == Lock.SECURED;
    }

    /**
     * Whether the phone is certainly somewhere other than the trusted network, so the opt-in ends. A reading that
     * failed (null) is not proof of having left: the request is still refused, the opt-in stays.
     */
    public static boolean hasLeft(String trustedSsid, String trustedGateway, String currentSsid,
                                  String currentGateway, Lock lock) {
        if (!known(currentSsid)) return false;
        if (!currentSsid.equals(trustedSsid)) return true;
        if (currentGateway != null && !currentGateway.equals(trustedGateway)) return true;
        return lock == Lock.OPEN;
    }

    /** A real name: not empty and not Android's placeholder for "not allowed to read it". */
    static boolean known(String ssid) {
        if (ssid == null) return false;
        String s = ssid.trim();
        return !s.isEmpty() && !"<unknown ssid>".equalsIgnoreCase(s) && !"0x".equals(s);
    }

    /** Both addresses are private IPv4 and share the first three numbers (the phone's /24). */
    static boolean onSameLocalNetwork(String phoneIp, String requestIp) {
        int[] a = ipv4(phoneIp), b = ipv4(requestIp);
        if (a == null || b == null) return false;
        if (!privateRange(a) || !privateRange(b)) return false;
        return a[0] == b[0] && a[1] == b[1] && a[2] == b[2];
    }

    private static boolean privateRange(int[] p) {
        return p[0] == 10 || (p[0] == 172 && p[1] >= 16 && p[1] <= 31) || (p[0] == 192 && p[1] == 168);
    }

    private static int[] ipv4(String s) {
        if (s == null) return null;
        String[] parts = s.trim().split("\\.", -1);
        if (parts.length != 4) return null;
        int[] out = new int[4];
        for (int i = 0; i < 4; i++) {
            try {
                out[i] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException e) {
                return null;
            }
            if (out[i] < 0 || out[i] > 255) return null;
        }
        return out;
    }
}
