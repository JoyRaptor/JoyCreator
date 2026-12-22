package com.fadcam.joyfolder;

/**
 * May a MOVE remove the original, now that the project points at the copy in the Joy Creator folder? Not when the "original"
 * is itself a file of the folder: a gallery link to a video already in the folder looks like an outside file, the "copy"
 * found for it is the very same file, and removing the original then deleted the only one (edge hunt 12-22). Pure.
 */
public final class MoveRule {

    private MoveRule() {}

    /**
     * @param originalPath where the original is, or null when its app does not say
     * @param copyPath     where the copy is, or null when not known
     * @param folderRoot   where the Joy Creator folder is, or null when not known
     * @param freshCopy    the copy was written just now from this original (not a file found already in the folder), so the
     *                     two cannot be one file
     */
    public static boolean mayRemove(String originalPath, String copyPath, String folderRoot, boolean freshCopy) {
        if (originalPath == null) return freshCopy;
        String o = plain(originalPath);
        if (copyPath != null && o.equals(plain(copyPath))) return false;
        if (folderRoot == null) return freshCopy;
        String root = plain(folderRoot);
        return !o.equals(root) && !o.startsWith(root + "/");
    }

    /** One spelling per place: phone storage has several names, and does not tell capitals apart. */
    private static String plain(String path) {
        String p = path;
        for (String alias : new String[]{"/sdcard/", "/storage/self/primary/", "/mnt/sdcard/"}) {
            if (p.startsWith(alias)) p = "/storage/emulated/0/" + p.substring(alias.length());
        }
        while (p.length() > 1 && p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p.toLowerCase(java.util.Locale.ROOT);
    }
}
