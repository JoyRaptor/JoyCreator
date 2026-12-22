package com.fadcam.streaming;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * One sign-in decision for the browser page (owner 12-10): the pairing code (default) or the password, both
 * behind the SAME per-address lock-out, so switching to the password never gives free guesses. Plain Java.
 */
public final class RemoteLogin {

    public enum Result { OK, WRONG, WAIT }

    private final LoginThrottle throttle;

    public RemoteLogin(LoginThrottle throttle) {
        this.throttle = throttle;
    }

    /** A new code was made on the phone. */
    public void reset() {
        throttle.reset();
    }

    /** Milliseconds this address must wait (0 = may try). */
    public long waitMs(String address, long nowMs) {
        return throttle.waitMs(address, nowMs);
    }

    /**
     * @param viaPassword    true when the person chose "Use password instead"
     * @param code           the phone's pairing code
     * @param storedPassword the stored salted hash, or null when no password was set
     */
    public Result attempt(String address, long nowMs, String entered, boolean viaPassword,
                          String code, String storedPassword) {
        if (throttle.waitMs(address, nowMs) > 0) return Result.WAIT;
        boolean ok = viaPassword ? RemotePassword.verify(entered, storedPassword) : codeMatches(entered, code);
        if (ok) {
            throttle.succeeded(address);
            return Result.OK;
        }
        throttle.failed(address, nowMs);
        return Result.WRONG;
    }

    /** The code ignores spaces; compared in constant time. */
    public static boolean codeMatches(String entered, String code) {
        if (entered == null || code == null) return false;
        byte[] a = entered.replace(" ", "").trim().getBytes(StandardCharsets.UTF_8);
        byte[] b = code.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }
}
