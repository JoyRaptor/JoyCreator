package cc.joycreator.portal;

import org.json.JSONObject;

/** The omniclip's small rules, without Android. Nothing here logs or keeps a clip. */
final class PortalClip {

    /** Android's mark on a clipboard it was told is secret ({@code ClipDescription.EXTRA_IS_SENSITIVE}). */
    static final String SENSITIVE = "android.content.extra.IS_SENSITIVE";

    private PortalClip() { }

    /** The engine's clipboard event: it stays in the app and is never passed to the page. */
    static boolean isClipboard(String event) {
        return event.contains("\"name\":\"app_clipboard\"");
    }

    /** The text of a clipboard event, or null. */
    static String text(String event) {
        if (!isClipboard(event)) return null;
        try {
            return new JSONObject(event).getJSONObject("data").getString("text");
        } catch (org.json.JSONException e) {
            return null;
        }
    }

    /**
     * Whether this text is the clip the list showed as {@code preview}: the engine shows the first 100 characters
     * with control characters as spaces, and for a very long one only its size.
     */
    static boolean matches(String preview, String text) {
        if (preview == null || text == null) return false;
        if (preview.startsWith("Long text, ") && text.length() > 4000) return true;
        StringBuilder start = new StringBuilder();
        int[] points = text.codePoints().limit(100).toArray();
        for (int c : points) start.appendCodePoint(Character.isISOControl(c) ? ' ' : c);
        return start.toString().equals(preview);
    }
}
