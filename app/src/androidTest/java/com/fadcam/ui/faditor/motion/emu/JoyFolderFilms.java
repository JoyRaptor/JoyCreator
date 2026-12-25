package com.fadcam.ui.faditor.motion.emu;

import android.content.Context;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * A phone with a chosen Joy Creator folder keeps its films there and names no path (12-25: a real phone's run compared single
 * frames instead, and left its films in the folder). A test takes its own film out again; only names that begin with
 * "TEST " are ever touched.
 */
final class JoyFolderFilms {
    private JoyFolderFilms() {}

    private static final String OURS = "TEST ";

    /** The film of that name, moved out of the folder into the app's cache; null when it is not there or not a test's. */
    static File take(Context app, String name) throws IOException {
        JoyFolder jf = name.startsWith(OURS) ? JoyFolderHome.open(app) : null;
        if (jf == null) return null;
        String rel = Placement.join(jf.prepareDir(Placement.What.EXPORT, null, null, null), name);
        if (jf.fs.stat(rel) == null) return null;
        File f = new File(app.getCacheDir(), name);
        try (InputStream in = jf.fs.open(rel); FileOutputStream out = new FileOutputStream(f)) {
            byte[] part = new byte[1 << 16];
            for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
        }
        drop(jf, rel);
        jf.saveIndex();
        return f;
    }

    /** Removes every film whose name begins with {@code start} (itself beginning "TEST "); how many there were. */
    static int tidy(Context app, String start) throws IOException {
        if (!start.startsWith(OURS)) throw new IOException("not a test's name: " + start);
        JoyFolder jf = JoyFolderHome.open(app);
        if (jf == null) return 0;
        String dir = jf.prepareDir(Placement.What.EXPORT, null, null, null);
        int n = 0;
        for (JoyFs.Entry e : jf.fs.list(dir)) {
            if (e.dir || !e.name.startsWith(start) || !e.name.endsWith(".mp4")) continue;
            drop(jf, Placement.join(dir, e.name));
            n++;
        }
        if (n > 0) jf.saveIndex();
        return n;
    }

    private static void drop(JoyFolder jf, String rel) throws IOException {
        jf.deleteFromTrash(jf.trash(rel, System.currentTimeMillis()));
    }
}
