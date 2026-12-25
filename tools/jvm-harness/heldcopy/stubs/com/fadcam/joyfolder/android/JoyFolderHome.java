package com.fadcam.joyfolder.android;

import com.fadcam.joyfolder.FileJoyFs;
import com.fadcam.joyfolder.JoyFolder;

/** Harness stand-in: a real folder on this computer behind the same one thread. */
public final class JoyFolderHome {
    public static java.io.File root;
    private static final java.util.concurrent.ExecutorService IO = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "joy-folder"); t.setDaemon(true); return t;
    });
    public static java.util.concurrent.ExecutorService io() { return IO; }
    public static java.io.File treeUri(android.content.Context c) { return root; }
    public static boolean isReachable(android.content.Context c) { return root != null; }
    public static JoyFolder open(android.content.Context c) {
        try { return JoyFolder.open(new FileJoyFs(root)); } catch (java.io.IOException e) { return null; }
    }
}
