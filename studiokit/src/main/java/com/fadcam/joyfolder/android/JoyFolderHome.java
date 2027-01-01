package com.fadcam.joyfolder.android;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.net.Uri;
import android.os.Build;
import android.provider.DocumentsContract;
import android.util.Log;

import com.fadcam.joyfolder.JoyFolder;

import java.io.IOException;
import java.util.concurrent.ExecutorService;

/**
 * Where the user's Joy Creator folder is, and the one place every wing opens it from.
 *
 * <p>Holds the folder the user picked (and Android's lasting permission to it), hands out a
 * ready {@link JoyFolder}, and owns the single background thread all folder work runs on, so two
 * wings never write the folder at the same time. That thread is this process's own: another process
 * of the app gets the folder as a {@link #guest}.</p>
 */
public final class JoyFolderHome {

    private static final String TAG = "JoyFolderHome";
    private static final String PREFS = "joy_folder";
    private static final String KEY_TREE = "tree_uri";
    private static final String KEY_COPY_MEDIA = "copy_media";

    private static final ExecutorService IO = new FolderThread();   // logs any job that waits or runs over 2 s

    private static volatile JoyFolder cached;
    private static volatile String cachedFor;

    /**
     * LIB-indexrace (12-31): true in every process that is not the app's own; set by the application before anything runs. The
     * folder opens as {@link JoyFolder#openGuest} there: the folder's list, the folders' jobs and the Trash are written by the app alone.
     */
    public static volatile boolean guest = false;

    private JoyFolderHome() {}

    /** The one thread all folder reads and writes run on. */
    public static ExecutorService io() {
        return IO;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The picked folder, or null when the user hasn't chosen one. */
    public static Uri treeUri(Context c) {
        String s = prefs(c).getString(KEY_TREE, null);
        return s == null ? null : Uri.parse(s);
    }

    public static boolean isChosen(Context c) {
        return treeUri(c) != null;
    }

    /**
     * Phone checks only (SAFE-a): set by the debug room door ("folder-away on|off") to make the chosen folder look out
     * of reach in this process, as an SD card taken out would, without touching the person's folder or its permission.
     * Never set by the app itself.
     */
    public static volatile boolean debugAway = false;

    /** True when a folder is chosen and Android still lets us write to it. */
    public static boolean isReachable(Context c) {
        Uri tree = treeUri(c);
        if (tree == null || debugAway) return false;
        boolean granted = false;
        for (UriPermission p : c.getContentResolver().getPersistedUriPermissions()) {
            if (p.getUri().equals(tree) && p.isReadPermission() && p.isWritePermission()) granted = true;
        }
        if (!granted) return false;
        // The permission outlives the folder: an SD card taken out, or the folder renamed or deleted
        // in a file manager. Ask for the folder itself. One small query.
        try (android.database.Cursor cur = c.getContentResolver().query(
                DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)),
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID}, null, null, null)) {
            return cur != null && cur.moveToFirst();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * The open folder, or null when none is chosen or it can't be reached (SD card out,
     * permission revoked). Call from {@link #io()}, never the main thread.
     */
    public static JoyFolder open(Context c) {
        Uri tree = treeUri(c);
        if (tree == null || !isReachable(c)) return null;
        String key = tree.toString();
        JoyFolder jf = cached;
        if (jf != null && key.equals(cachedFor)) return jf;
        synchronized (JoyFolderHome.class) {   // two threads at the first opening: the second's repairs would take the first's half write
            jf = cached;
            if (jf != null && key.equals(cachedFor)) return jf;
            try {
                JoyFolder.setLog(said -> Log.w(TAG, said));
                SafJoyFs fs = new SafJoyFs(c, tree);
                jf = guest ? JoyFolder.openGuest(fs) : JoyFolder.open(fs);
                nameIt(c, jf, tree);
                if (guest) Log.i(TAG, "opened as a guest: the app writes the folder's own files");
                cached = jf;
                cachedFor = key;
                return jf;
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "Joy Creator folder unavailable", e);
                return null;
            }
        }
    }

    /** The {@link SafJoyFs} behind {@link #open}, for building content URIs into the folder. */
    public static SafJoyFs fsOf(JoyFolder jf) {
        return jf != null && jf.fs instanceof SafJoyFs ? (SafJoyFs) jf.fs : null;
    }

    /**
     * The system folder picker, opening at the top of the phone's storage so "Joy Creator" can be
     * made right there. Android 11+ won't hand an app the storage root itself, but any folder
     * directly under it is fine.
     */
    public static Intent pickerIntent() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildRootUri(
                    "com.android.externalstorage.documents", "primary"));
        }
        return i;
    }

    /** Remember the picked folder and keep Android's permission to it across restarts. */
    public static void choose(Context c, Uri tree) {
        int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        c.getContentResolver().takePersistableUriPermission(tree, flags);
        Uri old = treeUri(c);
        java.util.Set<String> before = new java.util.LinkedHashSet<>(foldersBefore(c));
        if (old != null && !old.equals(tree)) before.add(old.toString());
        before.remove(tree.toString());
        SharedPreferences.Editor edit = prefs(c).edit().putString(KEY_TREE, tree.toString()).putStringSet(KEY_BEFORE, before);
        // In the one write with the change: closed in between, the app must not take the new folder for the one the old notes are about.
        if (!prefs(c).contains(KEY_NAMELESS)) edit.putString(KEY_NAMELESS, old == null ? "" : old.toString());
        edit.apply();
        cached = null;
        cachedFor = null;
    }

    /** FOLD-whichfolder: {@link com.fadcam.joyfolder.FolderNames}. They stay on this phone: an address is another place on another. */
    private static final String KEY_NAMES = "folder_names";
    /** The folder in use when folders got names, which notes without one are about; "": there was none. */
    private static final String KEY_NAMELESS = "folder_nameless";

    private static void nameIt(Context c, JoyFolder jf, Uri tree) {
        SharedPreferences p = prefs(c);
        String was = p.getString(KEY_NAMES, null), then = p.getString(KEY_NAMELESS, null);
        if (then == null) then = tree.toString();   // the first start with names: the folder in use is the one
        com.fadcam.joyfolder.FolderNames names = new com.fadcam.joyfolder.FolderNames(was);
        String nameless = names.before(then.isEmpty() ? null : addressOf(Uri.parse(then)), then);
        String name = names.name(addressOf(tree), tree.toString(), com.fadcam.joyfolder.FolderNames.markIn(jf.fs), old -> surelyGone(c, Uri.parse(old), tree));
        if (guest) {   // the app alone writes this down
            if (was == null) name = nameless = "";
        } else if (!names.toJson().equals(was)) {
            p.edit().putString(KEY_NAMELESS, then).putString(KEY_NAMES, names.toJson()).apply();
        }
        jf.name = name;
        jf.nameless = nameless;
    }

    /** Two addresses of one and the same place. */
    public static boolean samePlace(Uri a, Uri b) {
        return a != null && b != null && addressOf(a).equals(addressOf(b));
    }

    private static String addressOf(Uri tree) {
        return com.fadcam.joyfolder.FolderNames.address(tree.getAuthority(), DocumentsContract.getTreeDocumentId(tree));
    }

    /** Is there certainly no folder at {@code old} any more? Not when it may only be out of reach: no permission, its card not in. */
    private static boolean surelyGone(Context c, Uri old, Uri now) {
        boolean granted = false;
        for (UriPermission p : c.getContentResolver().getPersistedUriPermissions()) if (p.getUri().equals(old) && p.isReadPermission()) granted = true;
        if (!granted || !"com.android.externalstorage.documents".equals(old.getAuthority()) || !old.getAuthority().equals(now.getAuthority())) return false;
        String volume = volumeOf(old);
        if (!volume.equals("primary") && !volume.equals(volumeOf(now))) return false;
        try (android.database.Cursor cur = c.getContentResolver().query(
                DocumentsContract.buildDocumentUriUsingTree(old, DocumentsContract.getTreeDocumentId(old)),
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID}, null, null, null)) {
            return cur != null && !cur.moveToFirst();
        } catch (IllegalArgumentException missing) {
            return true;   // Android's own storage answers so for a folder that is not there
        } catch (RuntimeException unsure) {
            return false;
        }
    }

    private static String volumeOf(Uri tree) {
        String id = com.fadcam.joyfolder.StorageIds.plain(DocumentsContract.getTreeDocumentId(tree));
        return id.substring(0, Math.max(0, id.indexOf(':')));
    }

    private static final String KEY_BEFORE = "folders_before";

    /**
     * Folders used before this one that projects may still link into. Android's permission to them is kept until nothing does
     * ({@link #letGo}): "files in the old folder stay where they are" has to mean they still open (edge hunt 12-22).
     */
    public static java.util.Set<String> foldersBefore(Context c) {
        return prefs(c).getStringSet(KEY_BEFORE, java.util.Collections.emptySet());
    }

    /** No project links into this old folder any more: forget it and give its permission back. */
    public static void letGo(Context c, String oldTree) {
        java.util.Set<String> before = new java.util.LinkedHashSet<>(foldersBefore(c));
        if (!before.remove(oldTree)) return;
        prefs(c).edit().putStringSet(KEY_BEFORE, before).apply();
        try {
            c.getContentResolver().releasePersistableUriPermission(Uri.parse(oldTree),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException ignored) {
        }
    }

    /** The user agreed to copy media that only lives inside the app into their folder. */
    public static boolean copyMediaAllowed(Context c) {
        return prefs(c).getBoolean(KEY_COPY_MEDIA, false);
    }

    public static void setCopyMediaAllowed(Context c, boolean allowed) {
        prefs(c).edit().putBoolean(KEY_COPY_MEDIA, allowed).apply();
    }

    /** "Phone storage / Joy Creator" or "SD card / Art / Joy Creator", for showing the user. */
    public static String describe(Uri tree) {
        if (tree == null) return "";
        String id;
        try {
            id = com.fadcam.joyfolder.StorageIds.plain(DocumentsContract.getTreeDocumentId(tree));
        } catch (IllegalArgumentException e) {
            return tree.toString();
        }
        int colon = id.indexOf(':');
        if (colon < 0) return id;
        String volume = id.substring(0, colon);
        String path = id.substring(colon + 1);
        String where = "primary".equalsIgnoreCase(volume) ? "Phone storage" : "SD card";
        return path.isEmpty() ? where : where + " / " + path.replace("/", " / ");
    }
}
