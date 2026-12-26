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

}
