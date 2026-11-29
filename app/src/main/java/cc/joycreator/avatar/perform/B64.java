package cc.joycreator.avatar.perform;

import java.io.ByteArrayOutputStream;

/**
 * Standard base64 in plain Java (no line breaks when writing; line breaks and missing padding are accepted when reading), so the take's
 * voice can be read and fitted by code that also runs off the phone: the scene file's reader and its JVM checks.
 */
public final class B64 {
    private static final char[] A = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    private B64() {
    }

    public static String encode(byte[] b) {
        StringBuilder s = new StringBuilder((b.length + 2) / 3 * 4);
        for (int i = 0; i < b.length; i += 3) {
            int n = (b[i] & 255) << 16 | (i + 1 < b.length ? (b[i + 1] & 255) << 8 : 0) | (i + 2 < b.length ? b[i + 2] & 255 : 0);
            s.append(A[n >> 18 & 63]).append(A[n >> 12 & 63]).append(i + 1 < b.length ? A[n >> 6 & 63] : '=').append(i + 2 < b.length ? A[n & 63] : '=');
        }
        return s.toString();
    }

    /** The bytes, or throws {@link IllegalArgumentException} for a character that is not base64. */
    public static byte[] decode(String t) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(t.length() * 3 / 4);
        int acc = 0, bits = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '=' || c == '\n' || c == '\r' || c == ' ') continue;
            int v = c >= 'A' && c <= 'Z' ? c - 'A' : c >= 'a' && c <= 'z' ? c - 'a' + 26 : c >= '0' && c <= '9' ? c - '0' + 52 : c == '+' || c == '-' ? 62 : c == '/' || c == '_' ? 63 : -1;
            if (v < 0) throw new IllegalArgumentException("not base64");
            acc = acc << 6 | v;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                o.write(acc >> bits & 255);
            }
        }
        return o.toByteArray();
    }
}
