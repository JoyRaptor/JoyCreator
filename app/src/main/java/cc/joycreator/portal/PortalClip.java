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

    /** The engine asks for a picture on the clipboard. Its path stays in the app too. */
    static boolean isPicture(String event) {
        return event.contains("\"name\":\"paste_picture\"");
    }

    /** The PNG of a picture event, or null. */
    static String picture(String event) {
        return field(event, isPicture(event), "path");
    }

    private static String field(String event, boolean is, String name) {
        if (!is) return null;
        try {
            return new JSONObject(event).getJSONObject("data").getString(name);
        } catch (org.json.JSONException e) {
            return null;
        }
    }

    /** The text of a clipboard event, or null. */
    static String text(String event) {
        return field(event, isClipboard(event), "text");
    }

}
