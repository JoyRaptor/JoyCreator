package com.fadcam.ui.lobby.comic;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The computer Joy Portal was last connected to: its name and its small wallpaper, kept so that the lobby can show them
 * without starting Portal. Portal calls {@link #seen} whenever a computer's wallpaper reaches it. Both stay on this phone.
 */
public final class ComicPortal {

    private static final String DIR = "lobby_portal";

    private ComicPortal() {}

    /** Any thread but the main one. An empty picture (that computer shows none) keeps the name and takes the picture away. */
    public static synchronized void seen(@NonNull Context c, @NonNull String name, @Nullable byte[] jpeg) {
        File dir = new File(c.getNoBackupFilesDir(), DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        write(new File(dir, "name"), name.trim().getBytes(StandardCharsets.UTF_8));
        if (jpeg == null || jpeg.length == 0) wall(c).delete();
        else write(wall(c), jpeg);
    }

    /** That computer was forgotten. */
    public static synchronized void forget(@NonNull Context c) {
        new File(new File(c.getNoBackupFilesDir(), DIR), "name").delete();
        wall(c).delete();
    }

    /** Empty when there was none yet. */
    @NonNull
    public static String name(@NonNull Context c) {
        File f = new File(new File(c.getNoBackupFilesDir(), DIR), "name");
        if (!f.isFile()) return "";
        byte[] b = new byte[200];
        try (FileInputStream in = new FileInputStream(f)) {
            int n = in.read(b);
            return n <= 0 ? "" : new String(b, 0, n, StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return "";
        }
    }

    @NonNull
    public static File wall(@NonNull Context c) { return new File(new File(c.getNoBackupFilesDir(), DIR), "wall.jpg"); }

    /** Written beside and moved over, so a half written picture is never read. */
    private static void write(File to, byte[] b) {
        File part = new File(to.getPath() + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(b);
        } catch (IOException e) {
            part.delete();
            return;
        }
        if (!part.renameTo(to)) part.delete();
    }
}
