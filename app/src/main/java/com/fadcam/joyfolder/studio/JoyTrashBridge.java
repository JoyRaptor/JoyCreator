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
        return restore(context, items, gone, null);
    }

    /** As above; {@code elsewhere} (may be null) hears, as {from, to}, each one that is not back under its own name in its own folder. */
    public static int restore(Context context, List<TrashItem> items, @Nullable List<TrashItem> gone, @Nullable List<String[]> elsewhere) {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return 0;
        java.util.Map<String, TrashItem> byName = new java.util.LinkedHashMap<>();
        for (TrashItem item : items) if (isFolderItem(item)) byName.put(nameOf(item), item);
        JoyFolder.Many m;
        try {
            m = jf.restoreMany(new ArrayList<>(byName.keySet()));
        } catch (Exception e) {
            Log.w(TAG, "Could not read the folder's Trash to put things back", e);
            return 0;
        }
        for (java.util.Map.Entry<String, Exception> f : m.failed.entrySet()) Log.w(TAG, "Could not put back " + f.getKey(), f.getValue());
        if (gone != null && !m.gone.isEmpty()) for (String t : m.gone) if (isGone(context, jf, byName.get(t))) gone.add(byName.get(t));
        int n = m.done.size();
        boolean project = false;
        for (java.util.Map.Entry<String, String> d : m.done.entrySet()) {
            String from = byName.get(d.getKey()).getOriginalUriString(), rel = d.getValue();
            if (FileKind.of(rel) == FileKind.PROJECT) project = true;
            if (elsewhere != null && from != null && !from.equals(rel)) elsewhere.add(new String[]{from, rel});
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

    /**
     * What Restore or Undo did, in words: how many came back of how many, and any that are now called or kept otherwise.
     * With the folder out of reach it says that, and that nothing in it has gone ({@code folderOnly}: all of them were the folder's).
     */
    public static String saidBack(Context c, int back, int total, List<String[]> elsewhere, boolean folderOnly) {
        if (back == 0 && folderOnly && JoyFolderHome.isChosen(c) && !JoyFolderHome.isReachable(c)) return c.getString(com.fadcam.R.string.library_empty_away);
        StringBuilder s = new StringBuilder(back == total
                ? c.getResources().getQuantityString(com.fadcam.R.plurals.trash_done_restored, back, back)
                : c.getString(com.fadcam.R.string.trash_done_restored_part, back, total));
        int named = 0, top = 0;
        String name = "";
        for (String[] e : elsewhere) {
            if (!com.fadcam.joyfolder.Placement.nameOf(e[0]).equals(com.fadcam.joyfolder.Placement.nameOf(e[1]))) {
                named++;
                name = com.fadcam.joyfolder.Placement.nameOf(e[1]);
            }
            if (!com.fadcam.joyfolder.Placement.parentOf(e[0]).equals(com.fadcam.joyfolder.Placement.parentOf(e[1]))) top++;
        }
        if (named > 0) s.append(' ').append(c.getResources().getQuantityString(com.fadcam.R.plurals.trash_back_renamed, named, named, name));
        if (top > 0) s.append(' ').append(c.getResources().getQuantityString(com.fadcam.R.plurals.trash_back_top, top, top));
        return s.toString();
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
        return delete(context, jf, lost, null);   // gone by other hands: what was put away with one is not the person's to lose by this
    }

    /** Remove folder items for good, as the person asked, with what the app had put away of them. Returns how many went. */
    public static int delete(Context context, List<TrashItem> items) {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return 0;
        List<JoyFolder.TrashItem> gone = new ArrayList<>();
        int n = delete(context, jf, items, gone);
        emptied(context, gone);
        return n;
    }

    /** {@code gone} (may be null) hears each one that went, as the folder's Trash had it. */
    private static int delete(Context context, JoyFolder jf, List<TrashItem> items, @Nullable List<JoyFolder.TrashItem> gone) {
        java.util.Map<String, JoyFolder.TrashItem> listed = new java.util.HashMap<>();
        if (gone != null) for (JoyFolder.TrashItem t : jf.trashItems()) listed.put(t.name, t);
        int n = 0;
        for (TrashItem item : items) {
            if (!isFolderItem(item)) continue;
            try {
                if (!jf.deleteFromTrash(nameOf(item))) continue;
                n++;
                if (listed.containsKey(nameOf(item))) gone.add(listed.get(nameOf(item)));
            } catch (Exception e) {
                Log.w(TAG, "Could not delete " + item.getOriginalDisplayName(), e);
            }
        }
        return n;
    }

    /** What the app had put away of these, and the time-lapses of those that were drawings, go with them. */
    private static void emptied(Context context, List<JoyFolder.TrashItem> gone) {
        StudioMirror.emptied(context, gone);
        java.util.Set<String> names = new java.util.HashSet<>();
        for (JoyFolder.TrashItem t : gone) names.add(t.name);
        if (!names.isEmpty()) cc.joycreator.joybrush.android.timelapse.TimeLapses.cleared(context, names);
    }

    /** Empty the folder's Trash, as the person asked, with what the app had put away of its items. Returns how many items went. */
    public static int emptyAll(Context context) {
        JoyFolder jf = JoyFolderHome.open(context);
        if (jf == null) return 0;
        try {
            List<JoyFolder.TrashItem> gone = jf.trashItems();
            int n = jf.emptyTrash();
            java.util.Set<String> left = new java.util.HashSet<>(jf.trashed());
            gone.removeIf(t -> left.contains(t.name));
            emptied(context, gone);
            return n;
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
