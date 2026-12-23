package com.fadcam.joyfolder.studio;

import android.content.Context;
import android.util.Log;

import androidx.annotation.Nullable;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.model.TrashItem;

import java.util.ArrayList;
import java.util.List;

/**
 * One Trash for the user. The app's Trash screen ({@code TrashFragment}) shows recordings from the
 * app's own Trash folder; this adds everything deleted from the Joy Creator folder (projects, and
 * later drawings and any other file) to the same list, and routes Put back / Delete / Empty to it.
 *
 * <p>Folder items keep living in {@code .joycreator/Trash} inside the user's folder (so they survive
 * an uninstall, and JoyBrush can trash into it without depending on the app). They appear here as
 * {@link TrashItem}s whose trash name starts with {@link #PREFIX}; nothing else changes about how the
 * Trash screen holds its list.</p>
 */
public final class JoyTrashBridge {

    private static final String TAG = "JoyTrashBridge";
    /** Marks a Trash-screen item that lives in the Joy Creator folder's Trash. */
    public static final String PREFIX = "joyfolder/";

    private JoyTrashBridge() {}

    public static boolean isFolderItem(TrashItem item) {
        return item != null && item.getTrashFileName() != null && item.getTrashFileName().startsWith(PREFIX);
    }

    private static String nameOf(TrashItem item) {
        return item.getTrashFileName().substring(PREFIX.length());
    }

    /**
     * A link the Trash screen can draw a picture or video frame from, or null. Built from the
     * folder's own path (phone storage and SD cards name documents by path), so no folder I/O.
     */
    @Nullable
    public static android.net.Uri previewUri(Context context, TrashItem item) {
        android.net.Uri tree = JoyFolderHome.treeUri(context);
        if (tree == null || !isFolderItem(item)
                || !"com.android.externalstorage.documents".equals(tree.getAuthority())) return null;
        try {
            String docId = android.provider.DocumentsContract.getTreeDocumentId(tree)
                    + "/" + JoyFolder.TRASH + "/" + nameOf(item);
            return android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, docId);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Folder Trash items as Trash-screen items, newest first. Empty when no folder is reachable. */
    public static List<TrashItem> items(Context context) {
        List<TrashItem> out = new ArrayList<>();
        if (!JoyFolderHome.isReachable(context)) return out;
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return out;
        try {
            java.util.Map<String, Long> sizes = jf.trashSizes();
            for (JoyFolder.TrashItem t : jf.trashItems()) {
                Long size = sizes.get(t.name);
                if (size == null) continue;   // removed outside the app
                out.add(new TrashItem(t.from, t.originalName(), PREFIX + t.name, t.at, true, size));
            }
        } catch (Exception e) {
            Log.w(TAG, "Could not read the folder's Trash", e);
        }
        return out;
    }

    /**
     * Put folder items back where they were (beside, if that name is taken now). A project that
     * comes back to the folder also comes back into the app.
     *
     * @return how many were put back
     */
    public static int restore(Context context, List<TrashItem> items) {
        return restore(context, items, null);
    }

    /** As above; {@code gone} (may be null) hears the items whose file is no longer in the folder's Trash. */
    public static int restore(Context context, List<TrashItem> items, @Nullable List<TrashItem> gone) {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return 0;
        int n = 0;
        boolean project = false;
        for (TrashItem item : items) {
            if (!isFolderItem(item)) continue;
            try {
                String rel = jf.restore(nameOf(item));
                n++;
                if (FileKind.of(rel) == FileKind.PROJECT) project = true;
            } catch (Exception e) {
                Log.w(TAG, "Could not put back " + item.getOriginalDisplayName(), e);
                if (gone != null && isGone(context, jf, item)) gone.add(item);
            }
        }
        if (project) {
            try {
                StudioMirror.restoreMissing(context, null);
            } catch (Exception e) {
                Log.w(TAG, "Put back a project but could not bring it into the app", e);
            }
        }
        return n;
    }

    /** Its file is not in the folder's Trash. Never said when the folder cannot be reached (a card taken out). */
    private static boolean isGone(Context context, JoyFolder jf, TrashItem item) {
        try {
            return jf.trashSize(nameOf(item)) < 0 && JoyFolderHome.isReachable(context);
        } catch (Exception e) {
            return false;
        }
    }

    /** Drops the entries of folder items whose file is gone (never one whose file is there). How many went. */
    public static int clearGone(Context context, List<TrashItem> items) {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return 0;
        List<TrashItem> lost = new ArrayList<>();
        for (TrashItem item : items) if (isFolderItem(item) && isGone(context, jf, item)) lost.add(item);
        return delete(context, lost);
    }

    /** Remove folder items for good. Returns how many went. */
    public static int delete(Context context, List<TrashItem> items) {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return 0;
        int n = 0;
        for (TrashItem item : items) {
            if (!isFolderItem(item)) continue;
            try {
                if (jf.deleteFromTrash(nameOf(item))) n++;
            } catch (Exception e) {
                Log.w(TAG, "Could not delete " + item.getOriginalDisplayName(), e);
            }
        }
        return n;
    }

    /** Empty the folder's Trash. Returns how many items went. */
    public static int emptyAll(Context context) {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return 0;
        try {
            return jf.emptyTrash();
        } catch (Exception e) {
            Log.w(TAG, "Could not empty the folder's Trash", e);
            return 0;
        }
    }

    /** Apply the user's Trash auto-delete setting (minutes; never = keep) to the folder's Trash. */
    public static int autoDelete(Context context, int autoDeleteMinutes) {
        if (autoDeleteMinutes == SharedPreferencesManager.TRASH_AUTO_DELETE_NEVER) return 0;
        if (!JoyFolderHome.isReachable(context)) return 0;
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return 0;
        try {
            return jf.emptyOlderThan(System.currentTimeMillis(), autoDeleteMinutes * 60_000L);
        } catch (Exception e) {
            Log.w(TAG, "Could not tidy the folder's Trash", e);
            return 0;
        }
    }
}
