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

    private VoiceFolderCopy() {}

    static void mirrorNow(Context c, File dir) {
        JoyFolder jf = JoyFolderHome.open(c);
        if (jf == null) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        try {
            String parent = jf.prepareDir(Placement.What.RECORDING, null, null, null);
            String target = Placement.join(parent, dir.getName());
            jf.fs.mkdirs(target);
            for (File f : files) {
                if (!f.isFile() || f.getName().endsWith(".tmp")) continue;
                String rel = Placement.join(target, f.getName());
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
