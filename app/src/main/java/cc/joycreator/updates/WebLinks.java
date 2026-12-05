package cc.joycreator.updates;

/** Which addresses may be handed to a browser: http and https only. */
public final class WebLinks {

    private WebLinks() { }

    public static boolean isWeb(String url) {
        return url != null && (url.regionMatches(true, 0, "http://", 0, 7)
                || url.regionMatches(true, 0, "https://", 0, 8));
    }

    public static String orElse(String url, String fallback) {
        return isWeb(url) ? url : fallback;
    }
}
