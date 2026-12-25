import android.content.Context;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.player.edit.EditStack;
import com.fadcam.ui.player.edit.EditStackStore;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * The player's edits are never lost (W1-P014 hunt, 12-25). Every edit of every video is one file in the Joy Creator folder;
 * here the folder is out of reach, chosen late, unreadable for a moment, or renaming the very video being edited. One case
 * to a process: the store keeps what it read.
 */
public final class EditsSafeTest {
    private static int failed;
    private static final Context C = new Context();

    public static void main(String[] a) throws Exception {
        Thread watch = new Thread(() -> {
            try { Thread.sleep(15_000); } catch (InterruptedException e) { return; }
            System.out.println("FAIL " + a[0] + ": stood still for 15 s");
            Runtime.getRuntime().halt(1);
        });
        watch.setDaemon(true);
        watch.start();
        File home = Files.createTempDirectory("editsafe").toFile();
        File local = new File(new File(C.getFilesDir(), "ptk"), "edits.json");
        local.delete();
        switch (a[0]) {
            case "chosen-late": {      // a new phone: the app starts, then the person picks the folder they had
                before(home, "Old.mp4");
                JoyFolderHome.root = null;
                check("nothing is known yet", !EditStackStore.read(C).edited("Old.mp4"));
                JoyFolderHome.root = home;
                edit("New.mp4");
                check("the edits already in the folder are still there", inFolder(home).edited("Old.mp4"));
                check("and the new one", inFolder(home).edited("New.mp4"));
                check("the player plays both", EditStackStore.read(C).edited("Old.mp4") && EditStackStore.read(C).edited("New.mp4"));
                break;
            }
            case "seen-at-once": {     // the folder is back: its edits play before anything is edited
                before(home, "Old.mp4");
                JoyFolderHome.root = null;
                EditStackStore.read(C);
                JoyFolderHome.root = home;
                check("the folder's edits play as soon as it is back", EditStackStore.read(C).edited("Old.mp4"));
                break;
            }
            case "away-then-back": {   // an edit made while the SD card was out
                before(home, "Old.mp4");
                JoyFolderHome.root = null;
                edit("Away.mp4");
                check("kept in the app", local.isFile());
                again(home, local);
                break;
            }
            case "away-2": {           // the app was closed; the card is back
                home = new File(a[1]);
                copy(new File(a[2]), local);
                JoyFolderHome.root = home;
                check("the edit made while the folder was away plays", EditStackStore.read(C).edited("Away.mp4"));
                check("the folder's own too", EditStackStore.read(C).edited("Old.mp4"));
                edit("New.mp4");
                EditStack f = inFolder(home);
                check("all three are in the folder", f.edited("Away.mp4") && f.edited("Old.mp4") && f.edited("New.mp4"));
                break;
            }
            case "unreadable-once": {  // the folder answers, but its file cannot be read this time
                before(home, "Old.mp4");
                JoyFolderHome.root = home;
                File edits = new File(home, EditStackStore.FOLDER_FILE), aside = new File(home, "aside");
                Files.move(edits.toPath(), aside.toPath());
                edits.mkdirs();        // something is there, and reading it fails
                EditStackStore.read(C);
                edits.delete();
                Files.move(aside.toPath(), edits.toPath());
                edit("New.mp4");
                check("one failed read does not empty the folder's edits", inFolder(home).edited("Old.mp4") && inFolder(home).edited("New.mp4"));
                break;
            }
            case "other-folder": {     // the person picks another folder: a recipe of the first is not put on its files
                before(home, "Same.mp4");
                JoyFolderHome.root = home;
                EditStackStore.read(C);
                File other = Files.createTempDirectory("editsafe").toFile();
                before(other, "Theirs.mp4");
                JoyFolderHome.root = other;
                edit("New.mp4");
                EditStack f = inFolder(other);
                check("the second folder keeps its own edits", f.edited("Theirs.mp4") && f.edited("New.mp4"));
                check("and gets none of the first's", !f.edited("Same.mp4"));
                check("the first is as it was", inFolder(home).edited("Same.mp4") && !inFolder(home).edited("New.mp4"));
                break;
            }
            case "rename-meanwhile": { // an edit is kept while the folder's thread is in the middle of a rename
                before(home, "Old.mp4");
                JoyFolderHome.root = home;
                EditStackStore.read(C);
                JoyFolder jf = JoyFolderHome.open(C);
                CountDownLatch in = new CountDownLatch(1), go = new CountDownLatch(1), end = new CountDownLatch(2);
                JoyFolderHome.io().execute(() -> {
                    in.countDown();
                    try { go.await(); } catch (InterruptedException ignored) { }
                    EditStackStore.renamedOnFolder(C, jf, "Old.mp4", "Holiday.mp4");
                    end.countDown();
                });
                in.await();
                new Thread(() -> { edit("New.mp4"); end.countDown(); }).start();
                Thread.sleep(300);
                go.countDown();
                check("a rename and an edit at the same moment both finish", end.await(5, TimeUnit.SECONDS));
                if (failed == 0) check("both are kept", inFolder(home).edited("Holiday.mp4") && inFolder(home).edited("New.mp4"));
                break;
            }
            default: throw new IllegalArgumentException(a[0]);
        }
        Runtime.getRuntime().halt(failed == 0 ? 0 : 1);
    }

    private static void edit(String key) {
        EditStackStore.change(C, s -> s.add(key, new EditStack.Step("look_bw", null, 0), System.currentTimeMillis()));
    }

    private static void before(File home, String key) throws Exception {
        EditStack s = new EditStack();
        s.add(key, new EditStack.Step("look_warm", null, 0), 5);
        File f = new File(home, EditStackStore.FOLDER_FILE);
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), s.toJson().getBytes(StandardCharsets.UTF_8));
    }

    private static EditStack inFolder(File home) throws Exception {
        File f = new File(home, EditStackStore.FOLDER_FILE);
        return EditStack.parse(f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : null);
    }

    private static void copy(File from, File to) throws Exception {
        to.getParentFile().mkdirs();
        Files.write(to.toPath(), Files.readAllBytes(from.toPath()));
    }

    /** The same phone after the app was closed: a new process with the same files. */
    private static void again(File home, File local) throws Exception {
        File kept = File.createTempFile("editsafe", ".json");
        copy(local, kept);
        Process p = new ProcessBuilder(new File(System.getProperty("java.home"), "bin/java").getPath(), "-cp",
                System.getProperty("java.class.path"), "EditsSafeTest", "away-2", home.getPath(), kept.getPath()).inheritIO().start();
        if (p.waitFor() != 0) failed++;
    }

    private static void check(String what, boolean ok) {
        if (!ok) failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + what);
    }
}
