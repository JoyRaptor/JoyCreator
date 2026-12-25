package com.fadcam.ui.faditor.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A number somebody typed into a box, in whatever way their language writes it.
 *
 * <p>On a German, French or Russian phone Android's number box takes only a comma, so "0,5" is the only way to type a
 * half there; Arabic and Persian phones may write their own digits. Java's own readers know "0.5" alone: a fade of
 * "0,5" seconds became 0 without a word, and a crop of "1,5 : 1" was dropped.
 *
 * <p>Times ("1:02.5", "2m30s") are {@link FlexibleTimeParser}'s.
 */
public final class TypedNumber {

    private TypedNumber() { }

    /** The number at the start of {@code s} ("0,5 s", "-45°", "150%"), or null when there is none. */
    @Nullable
    public static Float leading(@Nullable String s) {
        String t = plain(s);
        int i = 0, n = t.length();
        while (i < n && t.charAt(i) == ' ') i++;
        int start = i;
        if (i < n && (t.charAt(i) == '-' || t.charAt(i) == '+')) i++;
        boolean digits = false, dot = false;
        while (i < n) {
            char c = t.charAt(i);
            if (c >= '0' && c <= '9') digits = true;
            else if (c == '.' && !dot) dot = true;
            else break;
            i++;
        }
        return digits ? Float.valueOf(t.substring(start, i)) : null;
    }

    /** A number written with a "." as it stands in a box on this phone: "0,5" in German. */
    @NonNull
    public static String shown(@NonNull String withDot) {
        return withDot.replace('.', java.text.DecimalFormatSymbols.getInstance().getDecimalSeparator());
    }

    /** The whole box is one number: like {@code Double.parseDouble}, which this replaces. */
    public static double parse(@Nullable String s) throws NumberFormatException {
        String t = plain(s).trim();
        // Java also reads "1e5", "0x1p3", "5f", "NaN": nobody types those into a box and means them
        if (!t.matches("[-+]?(\\d+\\.?\\d*|\\.\\d+)")) throw new NumberFormatException("not a number: " + s);
        return Double.parseDouble(t);
    }

    /** {@code s} with ordinary digits, "-" and a "." for the decimals, and without marks that cannot be seen. */
    @NonNull
    public static String plain(@Nullable String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int digit = Character.digit(c, 10);
            if (digit >= 0) b.append((char) ('0' + digit));
            else if (c == '\u2212' || c == '\u2013') b.append('-');                      // a real minus, a dash
            else if (c == '\u066b') b.append(',');                                       // the Arabic decimal comma
            else if (Character.getType(c) == Character.FORMAT || c == '\u066c') continue; // direction marks, thousands
            else if (Character.isWhitespace(c) || Character.isSpaceChar(c)) b.append(' ');
            else b.append(c);
        }
        // "1.234,5" and "1,234.5": the last of the two is the decimal, the other one only groups
        if (b.indexOf(",") >= 0 && b.indexOf(".") >= 0) {
            String group = b.lastIndexOf(",") > b.lastIndexOf(".") ? "." : ",";
            return b.toString().replace(group, "").replace(',', '.');
        }
        return b.toString().replace(',', '.');
    }
}
