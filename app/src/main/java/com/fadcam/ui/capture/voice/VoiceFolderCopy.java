package com.fadcam.ui.capture.voice;

import android.content.Context;

import com.fadcam.FLog;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Copies a voice recording's folder (parts + {@link VoiceParts#JSON}) into the person's Joy
 * Creator folder, where recordings go ({@link Placement.What#RECORDING}), so uninstalling never
 * loses one. Parts already there at the same size are skipped; the JSON is always rewritten.
 * Parts that undo took out of the take stay in both places (undo may bring them back). Nothing
 * happens when no folder is chosen or it cannot be reached. Background thread only.
 */
final class VoiceFolderCopy {
    private static final String TAG = "VoiceFolderCopy";

    /** Where the Library says a recording's sound file came from. */
    static final String ORIGIN = "recording";   // LibraryClassifier.ORIGIN_RECORDING: shows under Recordings

    private VoiceFolderCopy() {}

    /** Where a recording's sound file sits in the Joy Creator folder, null when the folder has no copy. Background only. */
    static String relOf(Context c, File dir, File sound) {
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return null;
        try {
            String parent = jf.prepareDir(Placement.What.RECORDING, null, null, null);
            String rel = Placement.join(Placement.join(parent, dir.getName()), sound.getName());
            return jf.fs.stat(rel) == null ? null : rel;
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "no folder copy of " + sound.getName(), e);
            return null;
        }
    }

    private static int rank(String name) {
        return name.equals(VoiceParts.JSON) ? 0 : VoiceBounce.isBounceName(name) ? 2 : 1;
    }

    /**
     * The sound file renamed in the Library (LIB-v5): the copy here takes that name too, so the next save writes the
     * renamed file and never a second one under the old name. Returns the folder's files as they now are.
     */
    private static File[] renamedThere(JoyFolder jf, String target, File[] files) throws IOException {
        File local = null;
        for (File f : files) if (f.isFile() && VoiceBounce.isBounceName(f.getName())) local = f;
        if (local == null) return files;
        String there = null;
        int count = 0;
        for (JoyFs.Entry e : jf.fs.list(target)) {
            if (!e.dir && VoiceBounce.isBounceName(e.name)) { there = e.name; count++; }
        }
        if (count != 1 || there.equals(local.getName())) return files;
        File to = new File(local.getParentFile(), there);
        if (!to.exists() && local.renameTo(to)) {
            FLog.i(TAG, "sound file renamed in the folder: " + local.getName() + " -> " + there);
            File[] again = local.getParentFile().listFiles();
            return again != null ? again : files;
        }
        return files;
    }

    static void mirrorNow(Context c, File dir) {
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        try {
            String parent = jf.prepareDir(Placement.What.RECORDING, null, null, null);
            String target = Placement.join(parent, dir.getName());
            jf.fs.mkdirs(target);
            files = renamedThere(jf, target, files);
            // voice.json first and the sound file last: a Library read part way through never shows loose parts (LIB-v2)
            java.util.Arrays.sort(files, (x, y) -> Integer.compare(rank(x.getName()), rank(y.getName())));
            for (File f : files) {
                if (!f.isFile() || f.getName().endsWith(".tmp")) continue;
                String rel = Placement.join(target, f.getName());
                if (VoiceBounce.isBounceName(f.getName())) {
                    // LIB-v2: the one sound file, indexed and announced so the Library shows it at once; written
                    // again when the take changed (a punch-in can keep the same size, so the time decides)
                    JoyFs.Entry there = jf.fs.stat(rel);
                    if (there != null && there.size == f.length() && there.modified >= f.lastModified()) continue;
                    try (InputStream in = new FileInputStream(f)) {
                        jf.writeAndAnnounce(rel, in, ORIGIN);
                    }
                    continue;
                }
                if (!f.getName().equals(VoiceParts.JSON)) {
                    JoyFs.Entry there = jf.fs.stat(rel);
                    if (there != null && there.size == f.length()) continue;
                }
                try (InputStream in = new FileInputStream(f)) {
                    jf.writeAtomicFrom(rel, in);
                }
            }
        } catch (IOException | RuntimeException e) {
            FLog.e(TAG, "could not copy the recording into the Joy Creator folder", e);
        }
    }
}
