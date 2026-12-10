package com.fadcam.streaming;

import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * The optional Remote password (owner 12-10): stored only as a salted PBKDF2 hash, compared in constant time.
 * Format {@code pbkdf2$iterations$saltHex$hashHex}. Never logs or returns the password. Plain Java, no Android.
 */
public final class RemotePassword {

    static final int ITERATIONS = 120_000;
    static final int MIN_LENGTH = 6;
    static final int MAX_LENGTH = 64;

    private RemotePassword() {}

    /** The stored form of a new password, or null when it is too short or too long. */
    public static String make(String password, SecureRandom random) {
        if (password == null) return null;
        String p = password.trim();
        if (p.length() < MIN_LENGTH || p.length() > MAX_LENGTH) return null;
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        byte[] h = hash(p, salt, ITERATIONS);
        if (h == null) return null;
        return "pbkdf2$" + ITERATIONS + "$" + hex(salt) + "$" + hex(h);
    }

    /** A stored value from the old unsalted days (anything set but not in the pbkdf2 form). */
    public static boolean isOldFormat(String stored) {
        return stored != null && !stored.isEmpty() && !stored.startsWith("pbkdf2$");
    }

    /** True when {@code entered} is the password behind {@code stored}; false for anything malformed. */
    public static boolean verify(String entered, String stored) {
        if (entered == null || stored == null) return false;
        String[] f = stored.split("\\$");
        if (f.length != 4 || !"pbkdf2".equals(f[0])) return false;
        int it;
        try {
            it = Integer.parseInt(f[1]);
        } catch (NumberFormatException e) {
            return false;
        }
        byte[] salt = unhex(f[2]), want = unhex(f[3]);
        if (salt == null || want == null || it < 1) return false;
        byte[] got = hash(entered.trim(), salt, it);
        return got != null && MessageDigest.isEqual(got, want);
    }

    private static byte[] hash(String p, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(p.toCharArray(), salt, iterations, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception e) {
            return null;
        }
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x & 0xff));
        return s.toString();
    }

    private static byte[] unhex(String s) {
        if (s == null || s.length() % 2 != 0) return null;
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) {
            try {
                out[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return out;
    }
}
