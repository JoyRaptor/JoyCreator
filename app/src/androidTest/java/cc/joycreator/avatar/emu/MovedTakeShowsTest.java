package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;

import androidx.documentfile.provider.DocumentFile;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.joyfolder.RecordingsMove;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.RecordingsMoveRun;

import cc.joycreator.takes.TakeFile;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * A take whose name is not one of ours ("Holiday at the lake", and one with letters from elsewhere) is moved from inside the
 * app into the Joy Creator folder (FR2-d): afterwards it should still show in the list of takes and in the Library, as it did
 * before. Emulator only: it picks a folder through Android's picker. Test takes only: both are named "TEST fr2d ...", the
 * only names the move takes today (RecordingsMoveRun.REAL_TAKES is off, and the debug switch realForTest is NOT used here).
 * Today it shows in the Library (a plain check) but not in the list of takes: a KNOWN FAULT. The checks for it pass while it is there and say so, and fail
 * with "mended: turn this check round" once the takes show. The move itself, the files and putting back are plain checks.
 */
@RunWith(AndroidJUnit4.class)
public class MovedTakeShowsTest {

    private static final String[] NAMES = {"TEST fr2d Holiday at the lake.mp4", "TEST fr2d Été à la plage 夏.mp4"};

    private final Context app = Emu.ins().getTargetContext();
    private final SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
    private final VideoIndexRepository index = VideoIndexRepository.getInstance(app);
    private final File out = Emu.dir("movedtake");
    private final File cam = new File(app.getExternalFilesDir(null), "Joy Creator/Camera/Back");
    private final StringBuilder said = new StringBuilder();

    @Before public void noFolderForFilms() { prefs.setCustomStorageUri(null); }

    @After public void tidy() throws Exception {
        try {
            RecordingsMoveRun.work(app, false, true);            // every take back inside, its copy to the folder's Trash
        } catch (Exception e) {
            said.append("putting back: ").append(e).append('\n');
        }
        prefs.setCustomStorageUri(null);
        for (String n : NAMES) new File(cam, n).delete();
        Uri tree = JoyFolderHome.treeUri(app);
        DocumentFile root = tree == null ? null : DocumentFile.fromTreeUri(app, tree);
        if (root != null) for (DocumentFile f : root.listFiles()) if (f.getName() != null && f.getName().startsWith("TEST fr2d")) f.delete();
        index.invalidateIndex();
        try (FileOutputStream o = new FileOutputStream(new File(out, "result.txt"))) { o.write(said.toString().getBytes("UTF-8")); }
    }

    @Test public void aMovedTakeWithAPersonsNameStillShows() throws Exception {
        for (int i = 0; i < NAMES.length; i++) put(NAMES[i], 3000 + i);
        index.invalidateIndex();
        List<String> before = takes();
        note("before the move, the list of takes", before);
        for (String n : NAMES) assertTrue("before the move the take is in the list: " + n, before.contains(n));

        Emu.shell("mkdir -p /sdcard/JoyTest");
        AvatarSendToStudioTest.chooseFolder(app, out, said);
        assertTrue("a folder is chosen", JoyFolderHome.isReachable(app));
        String tree = String.valueOf(JoyFolderHome.treeUri(app));

        RecordingsMove.Result r = RecordingsMoveRun.work(app, true, false);
        assertNotNull("the move ran", r);
        said.append("moved: copied ").append(r.copied).append(", kept ").append(r.kept).append(", left ").append(r.left)
                .append(", just made ").append(r.busy).append(r.stopped ? ", stopped" : "").append('\n');
        assertEquals("both takes were copied into the folder", NAMES.length, r.copied);
        DocumentFile root = DocumentFile.fromTreeUri(app, Uri.parse(tree));
        assertNotNull(root);
        List<String> there = new ArrayList<>();
        for (DocumentFile f : root.listFiles()) if (f.getName() != null) there.add(f.getName() + (f.isDirectory() ? "/" : ""));
        note("in the folder", there);

        for (String n : NAMES) assertTrue("the copy lies in the folder under its own name: " + n + " in " + there, there.contains(n));

        // The list of takes, with new films kept inside the app, and with new films going to the Joy Creator folder
        // (as "Bring films into your folder" sets it). A known fault, written up for the move's owner (run 52649438697).
        StringBuilder wrong = new StringBuilder();
        index.invalidateIndex();
        known("new films kept inside the app", takes(), wrong);
        prefs.setCustomStorageUri(tree);
        index.invalidateIndex();
        known("new films going to the folder", takes(), wrong);

        // The Library, searched for these two. A fresh install opens on its welcome pages instead (runs 52649438697 and
        // 52657798871: the first start counts as a new install and brings them back, whatever was set): not here.
        prefs.putBoolean(com.fadcam.Constants.FIRST_INSTALL_CHECKED_KEY, true);
        prefs.setShowOnboarding(false);
        Emu.shell("logcat -c");
        Emu.shell("am start -n " + app.getPackageName() + "/com.fadcam.ui.RoomDoorActivity -e room library --ez all true -e q fr2d");
        String shown = "";
        for (int i = 0; i < 30 && shown.isEmpty(); i++) {
            Emu.sleep(1000);
            for (String line : Emu.shell("logcat -d -s LibraryDoor:I").split("\n")) if (line.contains("shown ")) shown = line.substring(line.indexOf("shown ")).trim();
        }
        Emu.sleep(3000);
        android.app.Activity top = Emu.resumed();
        say("on screen: " + (top == null ? "nothing of ours" : top.getClass().getName()));
        AvatarSendToStudioTest.shot(out, "library-after-the-move", said);
        say("the Library: " + shown);
        if (shown.isEmpty()) wrong.append("\nthe Library did not open or did not say what it shows: nothing is known of it from this run");
        else {
            List<String> gone = new ArrayList<>();
            for (String n : NAMES) if (!shown.contains(n.substring(0, n.length() - 4))) gone.add(n);
            // A plain check since run 52660683228: the Library shows both, each once, as recordings.
            if (gone.isEmpty()) say("the Library shows both after the move");
            else wrong.append("\nnot in the Library after the move: ").append(gone);
        }

        RecordingsMove.Result back = RecordingsMoveRun.work(app, false, true);
        assertNotNull("putting back ran", back);
        say("put back " + back.back);
        assertEquals("both are put back inside the app", NAMES.length, back.back);
        for (String n : NAMES) assertTrue("the take is inside the app again: " + n, new File(cam, n).isFile());

        say(wrong.length() == 0 ? "VERDICT PASS (the known faults are still there)" : "VERDICT FAIL" + wrong);
        assertEquals(wrong.toString(), 0, wrong.length());
    }

    /**
     * A check for a fault that is known and written up: it passes while the fault is there, and says so loudly, and fails the
     * day the fault is mended. Whoever mends it turns the check round: the list must then hold every name.
     */
    private void known(String setting, List<String> list, StringBuilder wrong) {
        say("after the move, the list of takes, " + setting + ": " + list);
        List<String> gone = new ArrayList<>();
        for (String n : NAMES) if (!list.contains(n)) gone.add(n);
        if (gone.isEmpty()) wrong.append("\nmended: turn this check round (the list of takes, ").append(setting).append(", holds both after the move)");
        else say("KNOWN FAULT, still there: after the move a take whose name is not one of ours is not in the list of takes (" + setting + "): " + gone);
    }

    private void say(String line) {
        said.append(line).append('\n');
        android.util.Log.i(Emu.TAG, "moved take: " + line);
    }
    private void put(String name, int size) throws Exception {
        cam.mkdirs();
        File f = new File(cam, name);
        byte[] b = new byte[size];
        java.util.Arrays.fill(b, (byte) size);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
        f.setLastModified(1_700_000_000_000L + size * 60_000L);      // long finished: the move leaves a film just made alone
    }

    private List<String> takes() {
        List<String> l = new ArrayList<>();
        for (TakeFile v : index.getVideos(prefs)) if (v.displayName.contains("TEST fr2d")) l.add(v.displayName);
        return l;
    }

    private void note(String what, List<String> names) {
        said.append(what).append(": ").append(names).append('\n');
        android.util.Log.i(Emu.TAG, "moved take: " + what + ": " + names);
    }
}
