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
 * It did not (run 52649438697): the original was hidden behind its copy and the copy counted only under a name of ours.
 * Mended 12-29, so every check here is a plain one.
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
        // (as "Bring films into your folder" sets it).
        StringBuilder wrong = new StringBuilder();
        index.invalidateIndex();
        holds("new films kept inside the app", takes(), wrong);
        prefs.setCustomStorageUri(tree);
        index.invalidateIndex();
        holds("new films going to the folder", takes(), wrong);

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
            if (gone.isEmpty()) say("the Library shows both after the move");
            else wrong.append("\nnot in the Library after the move: ").append(gone);
        }

        // The day (run 52660683228: both moved cards said "just now" under TODAY, for takes of November 2023). Where Android
        // will not have a copy's date set, the folder keeps the day it was filmed, and the Library and the list show that.
        com.fadcam.joyfolder.JoyFolder jf = JoyFolderHome.open(app);
        assertNotNull("the folder opens", jf);
        jf.index.scan(jf.fs);
        for (int i = 0; i < NAMES.length; i++) {
            DocumentFile f = root.findFile(NAMES[i]);
            say("the file's own date, " + NAMES[i] + ": " + (f == null ? "no file" : f.lastModified() == filmed(i) ? "the day it was filmed"
                    : "Android would not set it (" + f.lastModified() + ")"));
            com.fadcam.joyfolder.FolderIndex.Item it = jf.index.get(NAMES[i]);
            if (it == null || it.when() != filmed(i)) {
                wrong.append("\nthe Library's day for ").append(NAMES[i]).append(" is not the day it was filmed: ")
                        .append(it == null ? "not in the folder's index" : String.valueOf(it.when()));
            }
        }
        index.invalidateIndex();
        for (TakeFile v : index.getVideos(prefs)) {
            for (int i = 0; i < NAMES.length; i++) {
                if (NAMES[i].equals(v.displayName) && v.lastModified != filmed(i)) {
                    wrong.append("\nthe list of takes' day for ").append(NAMES[i]).append(" is not the day it was filmed: ").append(v.lastModified);
                }
            }
        }
        if (wrong.indexOf("day for") < 0) say("the Library and the list of takes show the day each was filmed");

        RecordingsMove.Result back = RecordingsMoveRun.work(app, false, true);
        assertNotNull("putting back ran", back);
        say("put back " + back.back);
        assertEquals("both are put back inside the app", NAMES.length, back.back);
        for (String n : NAMES) assertTrue("the take is inside the app again: " + n, new File(cam, n).isFile());

        say(wrong.length() == 0 ? "VERDICT PASS both show" : "VERDICT FAIL" + wrong);
        assertEquals(wrong.toString(), 0, wrong.length());
    }

    /** After the move the list of takes holds every one of them. */
    private void holds(String setting, List<String> list, StringBuilder wrong) {
        say("after the move, the list of takes, " + setting + ": " + list);
        List<String> gone = new ArrayList<>();
        for (String n : NAMES) if (!list.contains(n)) gone.add(n);
        if (!gone.isEmpty()) wrong.append("\nnot in the list of takes after the move (").append(setting).append("): ").append(gone);
    }

    private void say(String line) {
        said.append(line).append('\n');
        android.util.Log.i(Emu.TAG, "moved take: " + line);
    }
    /** When take {@code i} was filmed: what {@link #put} dates its file. */
    private static long filmed(int i) {
        return 1_700_000_000_000L + (3000 + i) * 60_000L;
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
