package com.fadcam.joyfolder.studio;

import com.fadcam.joyfolder.JoyFolder;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Avatar scene drops kept in the Joy Creator folder (FILE-b, 2026-12-22). Send to Studio from a scene keeps the scene's text in
 * the app's own {@code files/avatar_scene_drops/<hash>.scene.json}, and the project's characters point at that file
 * ({@code scenefile:<path>#<cast id>}). An uninstall deleted it, so the project came back from the folder without its cast.
 *
 * <p>Each drop is also kept in the folder's hidden area under the same name. The name is the text's hash, so a name the folder
 * already has is the same text: nothing is compared or copied twice. When the app's copy is gone (a reinstall, a new phone),
 * {@link #restore} puts it back at the very path the project names, so no project needs rewriting. Copy forward only; the
 * app's copy is never deleted. Folder I/O: call off the main thread. Plain {@code java.io}, so the JVM harness tests it
 * ({@code tools/jvm-harness/run-scenedrops.sh}).</p>
 */
public final class SceneDropCopy {

    /** The app's own folder of drops, under its files ({@code StudioScene.stash}). */
    public static final String LOCAL_DIR = "avatar_scene_drops";
    /** Where the folder keeps them. */
    public static final String DIR = JoyFolder.HIDDEN + "/scene-drops";
    private static final String END = ".scene.json";

    private SceneDropCopy() {}

    /** Keep one drop in the folder if it is not there yet. @return true when the folder holds it afterwards */
    public static boolean keep(JoyFolder jf, File drop) {
        if (jf == null || drop == null || !isDrop(drop.getName()) || !drop.isFile() || drop.length() == 0) return false;
        String rel = DIR + "/" + drop.getName();
        try {
            if (jf.fs.stat(rel) != null) return true;
            try (InputStream in = new FileInputStream(drop)) {
                jf.writeAtomicFrom(rel, in);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            return false;   // tried again at the next sync
        }
    }

    /** Keep every drop in {@code localDir} that the folder lacks. @return how many were copied */
    public static int copyForward(JoyFolder jf, File localDir) {
        File[] all = localDir == null ? null : localDir.listFiles();
        if (jf == null || all == null) return 0;
        java.util.Arrays.sort(all);
        int copied = 0;
        for (File f : all) {
            if (!isDrop(f.getName())) continue;
            boolean had;
            try {
                had = jf.fs.stat(DIR + "/" + f.getName()) != null;
            } catch (IOException | RuntimeException e) {
                continue;
            }
            if (!had && keep(jf, f)) copied++;
        }
        return copied;
    }

    /**
     * The drop at {@code local} (a path a project names), put back from the folder when the app's copy is gone.
     *
     * @return true when the file is there afterwards; false when it is not a drop or the folder never had it
     */
    public static boolean restore(JoyFolder jf, File local) {
        if (local == null) return false;
        if (local.isFile()) return true;
        File parent = local.getParentFile();
        if (jf == null || parent == null || !LOCAL_DIR.equals(parent.getName()) || !isDrop(local.getName())) return false;
        try {
            byte[] raw = jf.readAll(DIR + "/" + local.getName());
            if (raw == null || raw.length == 0) return false;
            if (!parent.isDirectory() && !parent.mkdirs()) return false;
            File tmp = new File(parent, local.getName() + ".part");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(raw);
            }
            return tmp.renameTo(local);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static boolean isDrop(String name) {
        return name.endsWith(END) && name.length() > END.length() && !name.startsWith(".");
    }
}
