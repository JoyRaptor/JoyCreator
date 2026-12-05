package cc.joycreator.updates;

import java.math.BigInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The order of version names. {@code x.y.z} is a final release, {@code x.y.z-betaN} a beta of it
 * ({@code -beta} alone is beta 1); any other tail counts as final, and text that does not start
 * {@code x.y.z} counts as 0.0.0.
 */
public final class ReleaseVersion {

    private static final Pattern NUMBERS = Pattern.compile("^(\\d+)\\.(\\d+)\\.(\\d+)(.*)$", Pattern.DOTALL);
    private static final Pattern BETA = Pattern.compile("-beta(\\d*)", Pattern.CASE_INSENSITIVE);

    private ReleaseVersion() { }

    /** True when {@code candidate} comes after {@code current}. A null on either side is never newer. */
    public static boolean isNewer(String current, String candidate) {
        if (current == null || candidate == null) return false;
        Key a = Key.of(current);
        Key b = Key.of(candidate);
        for (int i = 0; i < 3; i++) {
            int c = b.numbers[i].compareTo(a.numbers[i]);
            if (c != 0) return c > 0;
        }
        if (a.beta == null) return false;          // nothing of the same numbers beats the final release
        if (b.beta == null) return true;
        return b.beta.compareTo(a.beta) > 0;
    }

    private static final class Key {
        final BigInteger[] numbers;
        /** The beta number, or null for a final release. */
        final BigInteger beta;

        private Key(BigInteger major, BigInteger minor, BigInteger patch, BigInteger beta) {
            this.numbers = new BigInteger[]{major, minor, patch};
            this.beta = beta;
        }

        static Key of(String text) {
            Matcher m = NUMBERS.matcher(text);
            if (!m.matches()) return new Key(BigInteger.ZERO, BigInteger.ZERO, BigInteger.ZERO, null);
            BigInteger beta = null;
            Matcher b = BETA.matcher(m.group(4));
            if (b.matches()) beta = b.group(1).isEmpty() ? BigInteger.ONE : new BigInteger(b.group(1));
            return new Key(new BigInteger(m.group(1)), new BigInteger(m.group(2)), new BigInteger(m.group(3)), beta);
        }
    }
}
