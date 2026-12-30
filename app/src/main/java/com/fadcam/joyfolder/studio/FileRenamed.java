package com.fadcam.joyfolder.studio;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;

/**
 * LIB-m3 (owner, 12-17): a Library rename or move breaks nothing that uses the file. Links in this app carry the
 * file's path (a folder link's id is {@code primary:Joy Creator/Clips/x.mp4}), so a rename changes them; rather than
 * a second id system, everything saved that names the file is pointed at its new place in the same step:
 *
 * <ul>
 *   <li>Studio projects, their folder copies, an open editor and its undo history ({@link StudioMirror#followRename});</li>
 *   <li>TextLab looks ({@code "photo"}: the folder path) and VisLab looks ({@code "image"}: a link), in the folder;</li>
 *   <li>the player toolkit's edits on the file and its saved-versions trail (PTK-r);</li>
 *   <li>JoyBrush's pinned reference picture. JoyBrush drawings and Avatar characters keep their own copy of an
 *       imported picture, and SpriteLab sheets copy into the project, so a rename never reaches them.</li>
 * </ul>
 *
 * Undo is {@link #follow} again the other way round. The load-time heal ({@link StudioMirror#healMovedFiles}) stays the
 * safety net for a rename made in another app.
 */
public final class FileRenamed {
    private static final String TAG = "FileRenamed";
    /** JoyBrush's pinned reference picture (JoyBrushActivity: CHROME_PREFS / PREF_REF_URI). */
    private static final String JB_PREFS = "joybrush_chrome", JB_REF = "reference_uri";

    private FileRenamed() {}

    /** Folder thread, BEFORE the rename: the file's link the way a project saved it, or null. */
    @Nullable
    public static String linkOf(@NonNull JoyFolder jf, @NonNull String rel) {
        try {
            SafJoyFs saf = JoyFolderHome.fsOf(jf);
            if (saf != null) {
                Uri u = saf.documentUri(rel);
                return u == null ? null : u.toString();
            }
            if (jf.fs instanceof FileJoyFs) return new File(((FileJoyFs) jf.fs).root(), rel).getAbsolutePath();
        } catch (Exception e) {
            Log.w(TAG, "no link for " + rel, e);
        }
        return null;
    }

    /**
     * Folder thread, right after the rename or move: everything that named {@code fromRel} names {@code toRel} now.
     *
     * @param oldRef {@link #linkOf} before the rename
     * @return how many saved things changed
     */
    public static int follow(@NonNull Context c, @NonNull JoyFolder jf, @NonNull String fromRel, @NonNull String toRel,
                             @Nullable String oldRef) {
        Context app = c.getApplicationContext();
        String low = fromRel.toLowerCase(Locale.ROOT);
        if (low.endsWith(".scene.json") || low.endsWith(".character.json") || low.endsWith(".text.json")) {
            cc.joycreator.avatar.file.RenamedFiles.moved(app, fromRel, toRel);
        } else if (low.endsWith(".vis.json")) {
            com.fadcam.vislab.room.VisLabSession.fileMoved(fromRel, toRel);
        }
        String newRef = linkOf(jf, toRel);
        int n = StudioMirror.followRename(app, fromRel, toRel, oldRef, newRef);
        // PTK-r: the player toolkit's edits (a recipe on the file) and its saved-versions trail follow it too
        com.fadcam.ui.player.edit.EditStackStore.renamedOnFolder(app, jf, fromRel, toRel);
        com.fadcam.ui.player.edit.TrailStore.change(app, t -> t.renamed(fromRel, toRel));
        n += looks(app, jf, fromRel, toRel, oldRef, newRef);
        try { jf.saveIndex(); } catch (Exception e) { Log.w(TAG, "index not saved", e); }
        Log.i(TAG, "LIB-m3: " + fromRel + " -> " + toRel + ": " + n + " saved thing(s) follow");
        return n;
    }

    /** TextLab and VisLab looks, and JoyBrush's pinned picture. How many changed. Folder thread. */
    static int looks(@NonNull Context app, @NonNull JoyFolder jf, @NonNull String fromRel, @NonNull String toRel,
                     @Nullable String oldRef, @Nullable String newRef) {
        int n = 0;
        for (FolderIndex.Item it : new ArrayList<>(jf.index.items())) {
            String p = it.path.toLowerCase(Locale.ROOT);
            if (!p.endsWith(".text.json") && !p.endsWith(".vis.json") && !p.endsWith(".vispart.json")) continue;
            try {
                String text = new String(jf.readAll(it.path), StandardCharsets.UTF_8);
                String out = RenameLinks.rewrite(text, fromRel, toRel, oldRef, newRef, StudioMirror::usageKey);
                if (out == null) continue;
                jf.writeAtomic(it.path, out.getBytes(StandardCharsets.UTF_8));
                n++;
            } catch (Exception e) {
                Log.w(TAG, "look not pointed at the renamed file: " + it.path, e);
            }
        }
        if (oldRef != null && newRef != null) {
            SharedPreferences jb = app.getSharedPreferences(JB_PREFS, Context.MODE_PRIVATE);
            String pin = jb.getString(JB_REF, null);
            if (pin != null && StudioMirror.usageKey(pin).equals(StudioMirror.usageKey(oldRef))) {
                jb.edit().putString(JB_REF, newRef).apply();
                n++;
            }
        }
        return n;
    }
}
