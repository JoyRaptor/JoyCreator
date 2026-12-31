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

    /** Where the folder with this id lies on this device ("primary:A" → "/sdcard/A"); null when the id names no path. For comparing only. */
    public static String diskPath(String docId) {
        String id = plain(docId);
        int colon = id == null ? -1 : id.indexOf(':');
        if (colon < 0) return null;
        String volume = id.substring(0, colon), path = id.substring(colon + 1);
        if (volume.equals("primary")) return path.isEmpty() ? "/sdcard" : "/sdcard/" + path;
        return volume.matches("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}|[0-9A-Fa-f]{16}|[0-9a-fA-F-]{36}") ? "/storage/" + volume + (path.isEmpty() ? "" : "/" + path) : null;
    }

    /** Are these two paths one folder? Phone storage has several names; capitals do not count there. */
    public static boolean sameFolder(String a, String b) {
        return a != null && b != null && oneName(a).equals(oneName(b));
    }

    private static String oneName(String path) {
        String p = path.replace('\\', '/').replaceAll("/+", "/").replaceAll("/$", "")
                .replaceFirst("^/(mnt/sdcard|storage/self/primary|storage/emulated/\\d+)(?=/|$)", "/sdcard");
        return p.toLowerCase(java.util.Locale.ROOT);
    }

    /** Where builds before 12-22 believed the Documents shortcut's files were. Nothing is ever really there. */
    private static final String OLD_HOME = "/storage/home/";

    /**
     * Notes keyed by a file's path, some written by a build that spelled the Documents shortcut /storage/home/…: every such
     * key is moved to the real path. A note already under the real path is newer and stays. Nothing else changes.
     *
     * @return true when anything changed
     */
    public static boolean plainKeys(java.util.Map<String, String> byPath) {
        java.util.List<String> old = new java.util.ArrayList<>();
        for (String k : byPath.keySet()) if (k.startsWith(OLD_HOME)) old.add(k);
        for (String k : old) {
            String v = byPath.remove(k);
            byPath.putIfAbsent("/storage/emulated/0/Documents/" + k.substring(OLD_HOME.length()), v);
        }
        return !old.isEmpty();
    }

    /** The path of {@code docId} inside the folder {@code folderId} ("Clips/a.mp4"), or null when it is not inside it. */
    public static String relUnder(String docId, String folderId) {
        if (docId == null || folderId == null) return null;
        String d = plain(docId), f = plain(folderId);
        String start = f.endsWith(":") ? f : f + "/";
        return d.length() > start.length() && d.startsWith(start) ? d.substring(start.length()) : null;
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
