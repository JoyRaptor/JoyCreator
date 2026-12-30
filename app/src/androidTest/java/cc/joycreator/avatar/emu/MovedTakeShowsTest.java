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
 * app into the Joy Creator folder (FR2-d): afterwards it must still show in the list of takes and in the Library, as it did
 * before. Emulator only: it picks a folder through Android's picker. Test takes only: both are named "TEST fr2d ...", the
 * only names the move takes today (RecordingsMoveRun.REAL_TAKES is off, and the debug switch realForTest is NOT used here).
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

        // Films kept inside the app (no folder chosen for new films): told, not judged.
        index.invalidateIndex();
        List<String> inside = takes();
        note("after the move, the list of takes, new films kept inside the app", inside);

        // New films go to the Joy Creator folder, as "Bring films into your folder" sets it.
        prefs.setCustomStorageUri(tree);
        index.invalidateIndex();
        List<String> after = takes();
        note("after the move, the list of takes, new films going to the folder", after);

        // The Library, searched for these two. A fresh install opens on its welcome pages instead (run 52649438697): not here.
        prefs.setShowOnboarding(false);
        Emu.shell("logcat -c");
        Emu.shell("am start -n " + app.getPackageName() + "/com.fadcam.ui.RoomDoorActivity -e room library --ez all true -e q fr2d");
        String shown = "";
        for (int i = 0; i < 30 && shown.isEmpty(); i++) {
            Emu.sleep(1000);
            for (String line : Emu.shell("logcat -d -s LibraryDoor:I").split("\n")) if (line.contains("shown ")) shown = line.substring(line.indexOf("shown "));
        }
        Emu.sleep(3000);
        AvatarSendToStudioTest.shot(out, "library-after-the-move", said);
        said.append("the Library: ").append(shown).append('\n');

        StringBuilder missing = new StringBuilder();
        if (shown.isEmpty()) missing.append("\nthe Library did not open or did not say what it shows: nothing is known of it from this run");
        for (String n : NAMES) {
            String stem = n.substring(0, n.length() - 4);
            if (!after.contains(n)) missing.append("\nnot in the list of takes after the move: ").append(n);
            if (!shown.isEmpty() && !shown.contains(stem)) missing.append("\nnot in the Library after the move: ").append(n);
            if (!inside.contains(n)) said.append("with films kept inside the app it is not in the list of takes: ").append(n).append('\n');
        }
        said.append(missing.length() == 0 ? "VERDICT PASS both show\n" : "VERDICT FAIL" + missing + "\n");
        assertEquals("a moved take must still show" + missing + "\nlist of takes: " + after + "\nthe Library: " + shown, 0, missing.length());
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
