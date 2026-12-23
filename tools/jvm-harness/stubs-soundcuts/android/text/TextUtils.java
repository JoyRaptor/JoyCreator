package android.text;

/** For SoundCutsTest: android.jar's own throws "Stub!" on the PC. */
public final class TextUtils {
    private TextUtils() { }
    public static boolean isEmpty(CharSequence s) { return s == null || s.length() == 0; }
    public static boolean equals(CharSequence a, CharSequence b) { return a == b || a != null && b != null && a.toString().equals(b.toString()); }
}
