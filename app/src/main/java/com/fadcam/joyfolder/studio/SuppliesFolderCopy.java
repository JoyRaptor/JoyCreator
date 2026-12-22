package com.fadcam.joyfolder.studio;

import android.content.Context;

import com.fadcam.FLog;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.File;

/**
 * The entry points that give characters and fonts their copy in the Joy Creator folder
 * ({@link AvatarFolderCopy}, {@link FontFolderCopy}; work-loss audit F6): after a character is
 * saved, after a font is imported, and {@link #sync} (a back-fill for everything made before the
 * copies existed, and a restore of what the folder holds and the app does not).
 *
 * <p>Nothing here ever throws or blocks the caller: the work runs on {@link JoyFolderHome#io()}.</p>
 */
public final class SuppliesFolderCopy {

    private static final String TAG = "SuppliesCopy";

    private SuppliesFolderCopy() {}

    /** The app's own character library ({@code AvatarLibrary.libraryDir}). */
    public static File avatarLibrary(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "avatar_library");
    }

    /** The app's own imported fonts ({@code FontLibrary}). */
    public static File fontsDir(Context c) {
        return new File(c.getApplicationContext().getFilesDir(), "fonts");
    }

    /** Where TextLab keeps a finished export while the folder is out of reach ({@code LookExport.placeNow}). */
    public static File textLabExportsDir(Context c) {
        File ext = c.getApplicationContext().getExternalFilesDir(null);
        return ext == null ? null : new File(ext, "TextLab exports");
    }

    /** A character was saved into the library: its folder copy follows. Any thread. */
    public static void avatarSaved(Context c, File entryDir) {
        Context app = c.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return;
        JoyFolderHome.io().execute(() -> {
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf == null) return;   // the next sync makes it
                jf.index.scan(jf.fs);
                AvatarFolderCopy.copyOne(jf, entryDir, AvatarFolderCopy.copiesByShortId(jf));
            } catch (Throwable t) {
                FLog.w(TAG, "Folder copy of a character not made; the next sync tries again", t);
            }
        });
    }

    /** A caption style was saved or changed: its folder file follows (FILE-b). Any thread. */
    public static void captionStyleSaved(Context c, String id, String label, String json) {
        Context app = c.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return;
        JoyFolderHome.io().execute(() -> {
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf == null) return;   // the next sync makes it
                CaptionStyleFolderCopy.save(jf, new CaptionStyleFolderCopy.Style(id, label, json));
            } catch (Throwable t) {
                FLog.w(TAG, "Folder copy of a caption style not made; the next sync tries again", t);
            }
        });
    }

    /** A caption style was deleted: its folder file goes to the one Trash. Any thread. */
    public static void captionStyleDeleted(Context c, String id) {
        Context app = c.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return;
        JoyFolderHome.io().execute(() -> {
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf != null) CaptionStyleFolderCopy.removed(jf, id, System.currentTimeMillis());
            } catch (Throwable t) {
                FLog.w(TAG, "Folder copy of a deleted caption style not moved to Trash", t);
            }
        });
    }

    /** Folder thread: bring back the styles the folder holds and the app does not, then copy what the folder lacks. */
    private static int syncCaptionStyles(Context app, JoyFolder jf) throws java.io.IOException {
        com.fadcam.ui.faditor.transcript.CaptionStyleStore.ensureInit(app);
        java.util.List<com.fadcam.ui.faditor.transcript.CaptionStyle> have =
                com.fadcam.ui.faditor.transcript.CaptionStyleStore.all();
        java.util.Set<String> ids = new java.util.HashSet<>();
        java.util.List<CaptionStyleFolderCopy.Style> mine = new java.util.ArrayList<>();
        for (com.fadcam.ui.faditor.transcript.CaptionStyle s : have) {
            ids.add(s.id);
            mine.add(new CaptionStyleFolderCopy.Style(s.id, s.label, s.toJson().toString()));
        }
        int back = 0;
        for (CaptionStyleFolderCopy.Style s : CaptionStyleFolderCopy.restorable(jf, ids)) {
            try {
                com.fadcam.ui.faditor.transcript.CaptionStyle st =
                        com.fadcam.ui.faditor.transcript.CaptionStyle.fromJson(new org.json.JSONObject(s.json));
                if (st == null) continue;
                com.fadcam.ui.faditor.transcript.CaptionStyleStore.putQuietly(st);
                back++;
            } catch (Exception e) {   // JSONException on the phone; the JVM suite's org.json stub declares none
                // a hand edit that does not read: left in the folder as it is
            }
        }
        CaptionStyleFolderCopy.copyMissing(jf, mine);
        return back;
    }

    /** A font was imported: its folder copy follows. Any thread. */
    public static void fontImported(Context c) {
        Context app = c.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return;
        JoyFolderHome.io().execute(() -> {
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                if (jf == null) return;
                FontFolderCopy.copyAll(jf, fontsDir(app));
            } catch (Throwable t) {
                FLog.w(TAG, "Folder copy of a font not made; the next sync tries again", t);
            }
        });
    }

    /**
     * Folder thread. Bring back what the folder has and the app does not, then give a copy to what
     * the app has and the folder does not. Never throws.
     *
     * @return how many characters and fonts came back into the app
     */
    /** How recent a whole-folder scan may be for this sync to use it instead of walking the folder again. */
    private static final long FRESH_SCAN_MS = 60_000L;

    /**
     * The Lobby's drawing sync walks the whole folder just before this on the same thread; when that walk is fresh this
     * one uses it: one walk per visit, not two (LIB-trash, 12-11). With no fresh walk it walks, as before.
     */
    public static int sync(Context c) {
        Context app = c.getApplicationContext();
        if (!JoyFolderHome.isChosen(app)) return 0;
        int back = 0;
        try {
            JoyFolder jf = JoyFolderHome.open(app);
            if (jf == null) return 0;
            if (!jf.index.scannedWithin(FRESH_SCAN_MS)) jf.index.scan(jf.fs);
            back += AvatarFolderCopy.restore(jf, avatarLibrary(app));
            AvatarFolderCopy.backfill(jf, avatarLibrary(app));
            int fonts = FontFolderCopy.restore(jf, fontsDir(app));
            if (fonts > 0) {
                com.fadcam.ui.faditor.text.FontLibrary.invalidateTypefaces();
                back += fonts;
            }
            FontFolderCopy.copyAll(jf, fontsDir(app));
        } catch (Throwable t) {
            FLog.w(TAG, "Characters and fonts not synced with the folder this time", t);
        }
        try {
            JoyFolder jf = JoyFolderHome.open(app);
            if (jf != null) {
                // FILE-b: finished TextLab exports kept in the app while the folder was out of reach come home
                StrandedCopy.copyForward(jf, textLabExportsDir(app), com.fadcam.joyfolder.Placement.What.EXPORT, "export");
                back += syncCaptionStyles(app, jf);   // FILE-b: saved caption styles
                // FILE-b: Avatar scene drops a project's cast points at (kept as they are made; this catches up older ones)
                SceneDropCopy.copyForward(jf, new File(app.getFilesDir(), SceneDropCopy.LOCAL_DIR));
            }
        } catch (Throwable t) {
            FLog.w(TAG, "Stranded exports not copied into the folder this time", t);
        }
        return back;
    }

    /** True when the app already has a font of this name (so the folder's copy is not listed twice). */
    public static boolean hasLocalFont(Context c, String name) {
        return new File(fontsDir(c), name).isFile();
    }
}
