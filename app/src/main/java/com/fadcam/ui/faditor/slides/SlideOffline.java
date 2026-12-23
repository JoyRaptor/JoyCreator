package com.fadcam.ui.faditor.slides;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A slide stays on the phone. An AI (or a stranger's chatbot) wrote its page, and a picture loaded from an outside
 * address would tell that server when, where and by whom the slide was opened. So a slide may only use what is in
 * its own file or beside it; a picture from anywhere else becomes a plain note. {@link SlideOfflineClient} does the
 * refusing. Pure Java (SlideOfflineTest).
 */
public final class SlideOffline {

    private SlideOffline() { }

    /** Something fetched by the page's markup, styles or scripts: src=, url(, @import, a stylesheet link. Never a plain &lt;a&gt; or xmlns. */
    private static final Pattern WANTS = Pattern.compile("(?i)"
            + "(?:\\b(?:src|srcset|poster)\\s*=\\s*[\"'`]?\\s*(?:https?:)?//)"
            + "|(?:<(?!a\\b)[a-z][^>]*\\b(?:href|data)\\s*=\\s*[\"']?\\s*(?:https?:)?//)"
            + "|(?:\\burl\\(\\s*[\"'`]?\\s*(?:https?:)?//)"
            + "|(?:@import\\s+[\"']\\s*(?:https?:)?//)");

    private static final Pattern DOCTYPE = Pattern.compile("(?is)\\A\\s*(?:<!--.*?-->\\s*)*<!doctype[^>]*>");

    /**
     * Put first in the page, so it rules everything after it: no lines out (fetch, sockets, beacons), no frames, no
     * forms, no looking up of far names. Pictures are not named here: they must get as far as the client, which
     * answers them with the note.
     */
    private static final String GUARD = "<meta http-equiv=\"Content-Security-Policy\" content=\"connect-src 'none'; frame-src 'none'; "
            + "object-src 'none'; form-action 'none'; worker-src 'none'; manifest-src 'none'; webrtc 'block'\">"
            + "<meta http-equiv=\"x-dns-prefetch-control\" content=\"off\">"
            + "<script>['RTCPeerConnection','webkitRTCPeerConnection','WebSocket','WebTransport'].forEach(function(n){"
            + "try{Object.defineProperty(window,n,{value:undefined})}catch(e){}});</script>";

    /** Whether {@code url} is anything but the slide's own file, a file beside it, or something held inside the page. */
    public static boolean isOutside(@Nullable String url) {
        if (url == null) return true;
        String u = url.trim().toLowerCase(Locale.ROOT);
        return !(u.startsWith("file:///") || u.startsWith("data:") || u.startsWith("blob:") || u.startsWith("about:"));
    }

    /** Whether the slide's code asks for something from the internet, so the person can be told it was left out. */
    public static boolean wantsOutside(@NonNull String html) {
        return WANTS.matcher(html).find();
    }

    /** The page as it is drawn: the slide's own code with the guard in front (after the doctype, or it would lay out differently). */
    @NonNull
    public static String guarded(@NonNull String html) {
        Matcher m = DOCTYPE.matcher(html);
        int at = m.find() ? m.end() : 0;
        return html.substring(0, at) + GUARD + html.substring(at);
    }

    /** Whether a refused request was for a picture (it gets the note). {@code accept}: the request's Accept line. */
    public static boolean isPicture(@Nullable String accept, @NonNull String url) {
        if (accept != null && accept.contains("image/")) return !accept.contains("text/html");
        String path = url.replaceFirst("[?#].*$", "").toLowerCase(Locale.ROOT);
        return path.matches(".*\\.(png|jpe?g|gif|webp|avif|svg|bmp)");
    }

    /** The note drawn where a picture was left out (an SVG, so it fits whatever room the picture had). */
    @NonNull
    public static String note(@NonNull String title, @NonNull String why) {
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"480\" height=\"270\" viewBox=\"0 0 480 270\">"
                + "<rect width=\"480\" height=\"270\" rx=\"16\" fill=\"#27272a\"/>"
                + "<g font-family=\"sans-serif\" text-anchor=\"middle\">"
                + "<text x=\"240\" y=\"128\" font-size=\"38\" font-weight=\"bold\" fill=\"#f4f4f5\">" + escape(title) + "</text>"
                + "<text x=\"240\" y=\"174\" font-size=\"25\" fill=\"#d4d4d8\">" + escape(why) + "</text></g></svg>";
    }

    @NonNull
    private static String escape(@NonNull String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
