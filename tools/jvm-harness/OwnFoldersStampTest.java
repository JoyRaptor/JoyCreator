package com.fadcam.data;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/** The recordings index looks at the disk again exactly when something in the app's own folders changed. */
public final class OwnFoldersStampTest {
    static int ok, bad;

    static void is(String what, boolean good) {
        if (good) ok++; else { bad++; System.out.println("FAIL " + what); }
    }

    static File film(File dir, String name, int size, long date) throws Exception {
        dir.mkdirs();
        File f = new File(dir, name);
        Files.write(f.toPath(), new byte[size]);
        f.setLastModified(date);
        return f;
    }

    public static void main(String[] a) throws Exception {
        File root = new File(a[0]), now = new File(root, "Joy Creator"), old = new File(root, "FadCam");
        List<File> both = Arrays.asList(now, old);
        long none = OwnFoldersStamp.of(both);
        is("no folders yet is no trouble", none == OwnFoldersStamp.of(both));

        film(new File(now, "Camera/Back"), "a.mp4", 10, 1_000_000L);
        long one = OwnFoldersStamp.of(both);
        is("a film came", one != none);
        is("nothing changed", one == OwnFoldersStamp.of(both));

        File loose = film(new File(old, "Camera/Back"), "FR2d-old-take.mp4", 20, 2_000_000L);
        long two = OwnFoldersStamp.of(both);
        is("a film in the old folder's Camera/Back (the one the Note 9 did not list)", two != one);

        Files.write(loose.toPath(), new byte[25]);
        loose.setLastModified(2_000_000L);
        long grown = OwnFoldersStamp.of(both);
        is("a take that grew", grown != two);
        loose.setLastModified(3_000_000L);
        is("a take with a new date", OwnFoldersStamp.of(both) != grown);

        long before = OwnFoldersStamp.of(both);
        File renamed = new File(loose.getParentFile(), "b.mp4");
        is("renamed", loose.renameTo(renamed) && OwnFoldersStamp.of(both) != before);
        is("gone, as it was before it came", renamed.delete() && new File(old, "Camera/Back").delete()
                && new File(old, "Camera").delete() && OwnFoldersStamp.of(both) == one);
        System.out.println("OwnFoldersStamp " + ok + " ok, " + bad + " failed");
        System.exit(bad == 0 ? 0 : 1);
    }
}
