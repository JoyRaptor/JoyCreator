package com.fadcam.joyfolder;

/**
 * Reads the ids Android's folder picker gives places on the phone. An id is "volume:path": "primary:Joy Creator" is phone
 * storage, "1A2B-3C4D:Art" an SD card. The picker's own <b>Documents</b> shortcut (seen on Android 10) names the same phone
 * storage differently: "home:Joy Creator" is {@code Documents/Joy Creator}. Code that turns an id into a path, a volume or
 * words must go through here, or that folder reads as an SD card mounted at /storage/home.
 *
 * <p>For reading only. Never use the result to build a link: the permission belongs to the id as the picker gave it.</p>
 */
public final class StorageIds {

    private StorageIds() {}

    /** The id with the Documents shortcut spelled out ("home:A" → "primary:Documents/A"); any other id unchanged. */
    public static String plain(String docId) {
        if (docId == null || !docId.startsWith("home:")) return docId;
        String path = docId.substring("home:".length());
        return path.isEmpty() ? "primary:Documents" : "primary:Documents/" + path;
    }

    /** The same for a link's decoded path ("/tree/home:A/document/home:A/x.mp4"): its last id is spelled out. */
    public static String plainUriPath(String uriPath) {
        if (uriPath == null) return null;
        int colon = uriPath.lastIndexOf(':');
        if (colon < 0) return uriPath;
        int start = uriPath.lastIndexOf('/', colon) + 1;
        return uriPath.substring(0, start) + plain(uriPath.substring(start));
    }
}
