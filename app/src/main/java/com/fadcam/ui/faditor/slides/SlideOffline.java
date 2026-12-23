package com.fadcam.ui.faditor.slides;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a card (a slide's page) may ask of the internet (owner, 12-23): the cards we ship ask nothing; the person's own
 * may use whatever they put in; one that came from someone else asks the person first, place by place. A picture
 * that isn't there becomes a plain note, never a hole. {@link SlideWeb} keeps the answers, {@link SlideOfflineClient}
 * does the refusing. Pure Java (SlideOfflineTest).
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

    private static final Pattern ADDRESS = Pattern.compile("(?i)(?:https?:)?//([^/\\s\"'`)<>?#\\\\]+)");

    /** Every place named in the page, in a script's list too ("example.com"): what the person's own card may use. */
    @NonNull
    public static Set<String> namedIn(@Nullable String html) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = ADDRESS.matcher(html == null ? "" : html);
        while (m.find()) {
            String h = m.group(1);
            h = h.substring(h.lastIndexOf('@') + 1).replaceFirst(":\\d*$", "").toLowerCase(Locale.ROOT);
            if (h.matches("[a-z0-9.\\-]+") && h.contains(".")) out.add(h);
        }
        out.remove("www.w3.org");   // the name every drawing carries, never asked for anything
        return out;
    }

    private static final Pattern NO_WEB = Pattern.compile("(?i)\\b(?:don'?t|do not|not|no|never|without|instead of)\\b"
            + "[^.!?]{0,40}\\b(?:web|internet|online)\\b");
    private static final Pattern WEB = Pattern.compile("(?i)\\b(?:web|online|internet)\\s+(?:picture|image|photo|font|video|logo)"
            + "|\\b(?:from|off|on|via)\\s+(?:the\\s+)?(?:web|internet|online|net)\\b"
            + "|\\b(?:picture|image|photo|font|video|logo)s?\\s+(?:that\\s+is\\s+|that's\\s+)?online\\b");

    /** Whether the person's own words asked for something from {@code place}: they named it, or said to use the web. */
    public static boolean askedFor(@Nullable String said, @NonNull String place) {
        if (said == null) return false;
        if (said.toLowerCase(Locale.ROOT).contains(place.replaceFirst("^www\\.", ""))) return true;
        return WEB.matcher(said).find() && !NO_WEB.matcher(said).find();
    }

    private static final String[][] TYPES = {{"png", "image/png"}, {"jpg", "image/jpeg"}, {"gif", "image/gif"},
            {"webp", "image/webp"}, {"avif", "image/avif"}, {"svg", "image/svg+xml"}, {"bmp", "image/bmp"}, {"css", "text/css"},
            {"js", "text/javascript"}, {"js", "application/javascript"}, {"json", "application/json"}, {"woff2", "font/woff2"},
            {"woff", "font/woff"}, {"ttf", "font/ttf"}, {"otf", "font/otf"}, {"mp4", "video/mp4"}, {"webm", "video/webm"},
            {"mp3", "audio/mpeg"}};

    /** The start of the name a copy of {@code url} is kept under; {@link #copyName} adds the kind of file. */
    @NonNull
    public static String copyKey(@NonNull String url) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder("web-");
            for (int i = 0; i < 12; i++) b.append(String.format(Locale.ROOT, "%02x", d[i]));
            return b.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // every Java has it
        }
    }

    @NonNull
    public static String copyName(@NonNull String url, @NonNull String type) {
        for (String[] t : TYPES) if (t[1].equals(type)) return copyKey(url) + "." + t[0];
        String path = url.replaceFirst("[?#].*$", "").toLowerCase(Locale.ROOT);
        for (String[] t : TYPES) if (path.endsWith("." + t[0])) return copyKey(url) + "." + t[0];
        return copyKey(url) + ".bin";
    }

    @NonNull
    public static String typeOf(@NonNull String copyName) {
        for (String[] t : TYPES) if (copyName.endsWith("." + t[0])) return t[1];
        return "application/octet-stream";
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
