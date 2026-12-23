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

    /** Something fetched by the page's markup, styles or scripts: src=, url(, @import, a stylesheet link, fetch(. Never a plain &lt;a&gt; or xmlns. */
    private static final Pattern WANTS = Pattern.compile("(?i)"
            + "(?:\\b(?:src|srcset|poster)\\s*=\\s*[\"'`]?\\s*(?:https?:)?//)"
            + "|(?:<(?!a\\b)[a-z][^>]*\\b(?:href|data)\\s*=\\s*[\"']?\\s*(?:https?:)?//)"
            + "|(?:\\burl\\(\\s*[\"'`]?\\s*(?:https?:)?//)"
            + "|(?:@import\\s+[\"']\\s*(?:https?:)?//)"
            + "|(?:\\bfetch\\(\\s*[\"'`]\\s*(?:https?:)?//)"
            + "|(?:\\.open\\(\\s*[\"']\\w+[\"']\\s*,\\s*[\"'`]\\s*(?:https?:)?//)"
            + "|(?:\\b(?:import|from)\\s*\\(?\\s*[\"']\\s*https?://)");

    private static final Pattern DOCTYPE = Pattern.compile("(?is)\\A\\s*(?:<!--.*?-->\\s*)*<!doctype[^>]*>");

    /**
     * Put first in the page, so it rules everything after it: no frames, no forms, no lines kept open, nothing kept
     * between cards (a page finds an empty store of its own, not the app's). What is fetched must get as far as
     * {@link SlideOfflineClient}, which decides. A frame would be a fresh window without this guard, so there are none.
     */
    private static final String GUARD = "<meta http-equiv=\"Content-Security-Policy\" content=\"connect-src https: http:; frame-src 'none'; "
            + "object-src 'none'; form-action 'none'; worker-src 'none'; manifest-src 'none'; webrtc 'block'\">"
            + "<meta http-equiv=\"x-dns-prefetch-control\" content=\"off\">"
            + "<script>(function(){function put(n,v){try{Object.defineProperty(window,n,{value:v})}catch(e){}}"
            + "['RTCPeerConnection','webkitRTCPeerConnection','WebSocket','WebTransport','EventSource','indexedDB','caches'].forEach(function(n){put(n,undefined)});"
            + "function store(){var m={};return{getItem:function(k){return Object.prototype.hasOwnProperty.call(m,k)?m[k]:null},"
            + "setItem:function(k,v){m[k]=String(v)},removeItem:function(k){delete m[k]},clear:function(){m={}},"
            + "key:function(i){var k=Object.keys(m)[i];return k===undefined?null:k},get length(){return Object.keys(m).length}}}"
            + "put('localStorage',store());put('sessionStorage',store());"
            + "['HTMLIFrameElement','HTMLFrameElement','HTMLObjectElement','HTMLEmbedElement'].forEach(function(n){var c=window[n];if(!c)return;"
            + "['contentWindow','contentDocument'].forEach(function(p){try{Object.defineProperty(c.prototype,p,{value:null})}catch(e){}})});"
            + "new MutationObserver(function(l){l.forEach(function(r){r.addedNodes.forEach(function(e){if(!e.querySelectorAll)return;"
            + "var f=[].slice.call(e.querySelectorAll('iframe,frame,object,embed'));if(/^(iframe|frame|object|embed)$/i.test(e.nodeName))f.push(e);"
            + "f.forEach(function(x){x.remove()})})})}).observe(document,{childList:true,subtree:true});})();</script>";

    /** Whether {@code url} is anything but the slide's own file, a file beside it, or something held inside the page. */
    public static boolean isOutside(@Nullable String url) {
        if (url == null) return true;
        String u = url.trim().toLowerCase(Locale.ROOT);
        return !(u.startsWith("file:///") || u.startsWith("data:") || u.startsWith("blob:") || u.startsWith("about:"));
    }

    /**
     * Whether a card's page may read {@code path} on this phone: only what is in the card's own folder. Never the rest of
     * the app: other projects, settings, keys. Both are real paths, with every ".." and link followed.
     */
    public static boolean isBeside(@NonNull String path, @NonNull String folder) {
        return path.startsWith(folder.endsWith("/") ? folder : folder + "/");
    }

    /** Whether {@code host} is this phone itself, where the app's own doors are: never for a card. */
    public static boolean isThisPhone(@Nullable String host) {
        if (host == null || host.isEmpty()) return true;
        String h = host.toLowerCase(Locale.ROOT).replaceAll("^\\[|\\]$|\\.$", "");
        return h.equals("localhost") || h.endsWith(".localhost") || h.matches("127(\\.\\d+){0,3}|0(\\.0){0,3}|\\d+|0x[0-9a-f.x]+")
                || h.equals("::1") || h.equals("::") || h.startsWith("::ffff:127.") || h.startsWith("::ffff:7f");
    }

    /** The same website with and without "www.". */
    static boolean sameSite(@NonNull String a, @NonNull String b) { return a.equals("www." + b) || b.equals("www." + a) || a.equals(b); }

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
            {"mp3", "audio/mpeg"},
            {"txt", "text/plain"}, {"html", "text/html"}, {"csv", "text/csv"}, {"xml", "application/xml"}, {"xml", "text/xml"}};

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
    public static String guarded(@NonNull String html) { return guarded(html, ""); }

    /** As {@link #guarded(String)}, with {@code first} of the app's own after the guard. */
    @NonNull
    static String guarded(@NonNull String html, @NonNull String first) {
        Matcher m = DOCTYPE.matcher(html);
        int at = m.find() ? m.end() : 0;
        return html.substring(0, at) + GUARD + first + html.substring(at);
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
