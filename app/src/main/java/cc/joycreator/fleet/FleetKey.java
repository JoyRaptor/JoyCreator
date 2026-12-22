package cc.joycreator.fleet;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * How two phones come to share a secret nobody else on the Wi-Fi knows, and how each request proves it (REM-fleet).
 *
 * <p>Both make a throwaway key pair and swap the public halves. The asking phone first sends only a fingerprint of
 * its half (the commit) and shows the half itself after it has the other's, so nobody in between can pick a half that
 * makes the two phones show the same number. The people compare that number; a match means nobody is in between.
 *
 * <p>After that every request carries a signature over what it asks for, so listening in gives a stranger nothing to
 * use, not even the same request again (see {@link FleetGuard}). Plain Java for the JVM harness.
 */
public final class FleetKey {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final KeyPair pair;
    /** This phone's public half, as sent. */
    public final String half;
    /** Random text that goes into the commit. */
    public final String nonce = randomId();

    public FleetKey() throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
        pair = g.generateKeyPair();
        half = hex(pair.getPublic().getEncoded());
    }

    /** 128 random bits as text. */
    public static String randomId() {
        byte[] b = new byte[16];
        RANDOM.nextBytes(b);
        return hex(b);
    }

    /** The fingerprint the asking phone sends first. */
    public static String commit(String half, String nonce) {
        return hex(sha(half + "\n" + nonce));
    }

    public static boolean commitHolds(String commit, String half, String nonce) {
        return commit != null && half != null && nonce != null && same(commit, commit(half, nonce));
    }

    /** The four figures both phones show. */
    public static String number(String askerHalf, String nonce, String cameraHalf) {
        byte[] h = sha("number\n" + askerHalf + "\n" + nonce + "\n" + cameraHalf);
        int n = ((h[0] & 0xff) << 16 | (h[1] & 0xff) << 8 | (h[2] & 0xff)) % 10_000;
        return String.format(java.util.Locale.US, "%04d", n);
    }

    /** The shared secret, the same on both phones. Throws when the other half is not a real one. */
    public String secret(String otherHalf, String askerHalf, String cameraHalf) throws GeneralSecurityException {
        PublicKey other = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(bytes(otherHalf)));
        KeyAgreement a = KeyAgreement.getInstance("ECDH");
        a.init(pair.getPrivate());
        a.doPhase(other, true);
        return hex(mac(a.generateSecret(), "joy fleet\n" + askerHalf + "\n" + cameraHalf));
    }

    /**
     * The proof one request carries.
     *
     * @param run   the camera phone's random word for this run of its server, so nothing from an earlier run counts
     * @param what  the method and the whole address with its query, e.g. "POST /fleet/record?want=start"
     * @param count goes up with every request
     */
    public static String sign(String secret, String run, String what, long count) {
        return hex(mac(bytes(secret), run + "\n" + what + "\n" + count));
    }

    /**
     * Lock an answer so only the phone that asked can read it, and only as the answer to that request: pictures and
     * takes cross the Wi-Fi unreadable, and a changed or swapped one does not open.
     */
    public static byte[] seal(String secret, String run, String what, long count, byte[] plain) {
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, box(secret), new GCMParameterSpec(128, iv));
            c.updateAAD((run + "\n" + what + "\n" + count).getBytes(StandardCharsets.UTF_8));
            byte[] shut = c.doFinal(plain);
            byte[] out = new byte[iv.length + shut.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(shut, 0, out, iv.length, shut.length);
            return out;
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The answer inside, or null when it was not made for this request by the phone that shares the secret. */
    public static byte[] unseal(String secret, String run, String what, long count, byte[] sealed) {
        if (sealed == null || sealed.length < 28) return null;
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, box(secret), new GCMParameterSpec(128, sealed, 0, 12));
            c.updateAAD((run + "\n" + what + "\n" + count).getBytes(StandardCharsets.UTF_8));
            return c.doFinal(sealed, 12, sealed.length - 12);
        } catch (GeneralSecurityException e) {
            return null;
        }
    }

    private static SecretKeySpec box(String secret) {
        return new SecretKeySpec(mac(bytes(secret), "box"), "AES");
    }

    public static boolean same(String a, String b) {
        return a != null && b != null
                && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] sha(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] mac(byte[] key, String s) {
        try {
            Mac m = Mac.getInstance("HmacSHA256");
            m.init(new SecretKeySpec(key, "HmacSHA256"));
            return m.doFinal(s.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) s.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }

    static byte[] bytes(String hex) {
        if (hex == null || hex.length() % 2 != 0 || hex.length() > 2048) throw new IllegalArgumentException("not hex");
        byte[] b = new byte[hex.length() / 2];
        for (int i = 0; i < b.length; i++) {
            int hi = Character.digit(hex.charAt(2 * i), 16), lo = Character.digit(hex.charAt(2 * i + 1), 16);
            if (hi < 0 || lo < 0) throw new IllegalArgumentException("not hex");
            b[i] = (byte) (hi << 4 | lo);
        }
        return b;
    }
}
