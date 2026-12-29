package cc.joycreator.look;

import java.util.Locale;

/** The line under a picture: when it was taken; for one that Detect found, first what it is and how sure Detect was. */
public final class PictureCaption {

    private PictureCaption() { }

    public static boolean found(String kind, String event, float sure) {
        return !none(kind) || !none(event) || sure > 0f;
    }

    /** @param when the time in words, or null; {@code surely} is a pattern for the per cent */
    public static String line(String kind, String event, float sure, String when, String found, String surely, String noTime) {
        if (!found(kind, event, sure)) return when == null ? "" : when;
        String what = !none(kind) ? kind : !none(event) ? event : found;
        return what.toUpperCase(Locale.ROOT) + " \u2022 " + String.format(surely, Math.round(sure * 100f))
                + " \u2022 " + (when == null ? noTime : when);
    }

    private static boolean none(String s) { return s == null || s.isEmpty(); }
}
