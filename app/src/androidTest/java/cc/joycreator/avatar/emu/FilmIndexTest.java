package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.documentfile.provider.DocumentFile;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.VideoItem;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;

/**
 * Which files the app counts as takes, and as what, held against a record of the index FadCam gave us
 * (assets/film_index.txt, written by this test on 25 December 2026 with the old one in place). Emulator only: it needs a phone
 * without takes of its own, and picks a folder through Android's picker. Every file it makes is named TEST, and only those go.
 *
 * <p>The record holds every line the old index gave, but for what ours is meant to know better: names of ours count wherever a file
 * lies ("Front camera ..." was the back camera, or nothing), a film in "Dual" is one of two cameras, and a folder "FadCam" in the
 * picked one no longer hides the takes beside it.</p>
 */
@RunWith(AndroidJUnit4.class)
public class FilmIndexTest {

    /** Every way a take has been named, by FadCam and by us, and things that are no takes. */
    private static final String[] NAMES = {
            "FadCam_TEST.mp4", "DualCam_TEST.mp4", "FadRec_TEST.mp4", "Faditor_TEST.mp4", "Faditor_Std_TEST.mp4", "Faditor_Merge_TEST.mp4",
            "Stream_TEST.mp4", "FadShot_TEST.jpg", "FadShot_Selfie_TEST.jpg", "FadShot_FadRec_TEST.png", "FadShot_Back_TEST.webp",
            "Camera TEST.mp4", "Front camera TEST.mp4", "Dual camera TEST.mp4", "Screen recording TEST.mp4", "Stream TEST.mp4",
            "Photo TEST.jpg", "Selfie TEST.jpeg", "Screenshot TEST.png", "Converted TEST.mp4", "Merged TEST.mp4",
            "TEST holiday.mp4", "TEST LOUD.MP4", "TEST picture.PNG", "temp_TEST.mp4", "TEST song.mp3", "TEST words.txt", "TEST film.mov"};

    private static final String[] FOLDERS = {"", "Camera", "Camera/Back", "Camera/front", "Camera/Dual", "Camera/Other", "Dual", "Screen",
            "Screen/Deeper", "Faditor", "Faditor/Converted", "Faditor/Merge", "Stream", "FadShot", "FadShot/Back", "FadShot/Selfie",
            "FadShot/FadRec", "MiniApps", "MiniApps/QRScanner", "TEST folder of mine"};

    private final Context app = Emu.ins().getTargetContext();
    private final SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
    private final VideoIndexRepository index = VideoIndexRepository.getInstance(app);
    private final File out = Emu.dir("filmindex");
    private final List<String> found = new ArrayList<>();

    @Before public void noFolderChosen() { prefs.setCustomStorageUri(null); }

    @After public void tidy() {
        prefs.setCustomStorageUri(null);
        for (String b : new String[]{"Joy Creator", "FadCam"}) clear(new File(app.getExternalFilesDir(null), b));
        index.invalidateIndex();
    }

    @Test public void everyTakeIsFoundAndNamedForWhatItIs() throws Exception {
        for (String base : new String[]{"Joy Creator", "FadCam"}) {
            for (String folder : FOLDERS) {
                for (int i = 0; i < NAMES.length; i++) put(new File(app.getExternalFilesDir(null), base + "/" + folder), NAMES[i], i + 1);
            }
        }
        index.invalidateIndex();
        note("the app's own folders", index.getVideos(prefs));

        Emu.shell("mkdir -p /sdcard/JoyTest");
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        String tree = String.valueOf(JoyFolderHome.treeUri(app));
        assertTrue("a folder is chosen", JoyFolderHome.isReachable(app));
        prefs.setCustomStorageUri(tree);
        DocumentFile root = DocumentFile.fromTreeUri(app, Uri.parse(tree));
        assertNotNull(root);
        try {
            for (String folder : new String[]{"", "Camera", "Camera/Front", "Dual", "Screen", "Faditor/Merge", "FadShot/Selfie", "TEST folder of mine"}) {
                DocumentFile dir = root;
                for (String part : folder.isEmpty() ? new String[0] : folder.split("/")) dir = in(dir, part);
                for (String n : NAMES) if (dir.findFile(n) == null) write(dir, n);
            }
            JoyFolder jf = JoyFolderHome.open(app);
            assertNotNull(jf);
            jf.index.put("TEST holiday.mp4", 3, 1, "", "export");       // a film Studio made there
            index.invalidateIndex();
            note("the Joy Creator folder, and the app's own", index.getVideos(prefs));

            // The same folder, picked in the days when the app wrote into folders of its own.
            SharedPreferences joy = app.getSharedPreferences("joy_folder", Context.MODE_PRIVATE);
            joy.edit().putString("tree_uri", "content://nowhere/tree/none").commit();
            try {
                index.invalidateIndex();
                note("a folder from before", index.getVideos(prefs));
                DocumentFile old = in(in(root, "FadCam"), "Camera");
                write(old, "FadCam_TEST.mp4");
                index.invalidateIndex();
                note("with FadCam's folder in it", index.getVideos(prefs));
            } finally {
                joy.edit().putString("tree_uri", tree).commit();
            }
        } finally {
            for (DocumentFile f : root.listFiles()) if (!".joycreator".equals(f.getName())) f.delete();     // a folder of the test's own
        }
        compare();
    }

    /** What a person does with takes: another comes, one changes, one goes. The rest keep what is known of them. */
    @Test public void theListFollowsTheFiles() throws Exception {
        File cam = new File(app.getExternalFilesDir(null), "Joy Creator/Camera/Back");
        for (int i = 0; i < 5; i++) put(cam, "Camera TEST " + i + ".mp4", 10 + i);
        index.invalidateIndex();
        assertEquals(5, mine().size());
        assertEquals("newest first", "Camera TEST 4.mp4", mine().get(0).displayName);
        String first = Uri.fromFile(new File(cam, "Camera TEST 0.mp4")).toString(), second = Uri.fromFile(new File(cam, "Camera TEST 1.mp4")).toString();
        index.persistDurationToDb(first, 4000);
        index.persistDurationToDb(second, 5000);
        Emu.sleep(1500);

        put(cam, "Camera TEST 9.mp4", 90);                  // comes
        put(cam, "Camera TEST 1.mp4", 50);                  // changes
        assertTrue(new File(cam, "Camera TEST 2.mp4").delete());     // goes
        List<VideoItem> now = mine();                       // nobody told the index: it sees for itself
        assertEquals(5, now.size());
        assertEquals("Camera TEST 9.mp4", now.get(0).displayName);
        assertEquals("a length once measured is kept", 4000, index.getCachedDuration(first));
        assertEquals("but not that of a film that changed", -1, index.getCachedDuration(second));

        index.removeFromIndex(first);
        Emu.sleep(1000);
        assertEquals("taken out of the list", 4, mine().size());
    }

    /** A length measured while the film was still growing is not that of the film; one of unknown origin is measured again. */
    @Test public void aLengthBelongsToTheFilmItWasMeasuredOf() throws Exception {
        File cam = new File(app.getExternalFilesDir(null), "Joy Creator/Camera/Back"), film = new File(cam, "Camera TEST.mp4");
        put(cam, film.getName(), 10);
        String uri = Uri.fromFile(film).toString();
        index.invalidateIndex();
        VideoItem was = mine().get(0);
        index.persistDurationToDb(uri, 4000);                    // as every length saved until now
        assertEquals(1, mine().size());
        assertEquals("shown", 4000, index.getCachedDuration(uri, was.size, was.lastModified));
        assertTrue("but measured again", !index.isDurationOf(uri, was.size, was.lastModified));

        index.persistDurationToDb(uri, 5000, was.size, was.lastModified);
        index.invalidateIndex();
        assertEquals(1, mine().size());
        assertTrue("kept with what it was measured of", index.isDurationOf(uri, was.size, was.lastModified));

        put(cam, film.getName(), 90);                            // filmed on, and the list has looked at it...
        index.invalidateIndex();
        VideoItem now = mine().get(0);
        index.persistDurationToDb(uri, 5000, was.size, was.lastModified);      // ...before the measuring was done
        index.invalidateIndex();
        assertEquals(1, mine().size());
        assertEquals("no part-length", -1, index.getCachedDuration(uri, now.size, now.lastModified));
        assertTrue(!index.isDurationOf(uri, now.size, now.lastModified));
    }

    /** More takes gone at once than the phone's database takes names in one go (999 up to Android 11). */
    @Test public void thousandsMayGoAtOnce() throws Exception {
        File cam = new File(app.getExternalFilesDir(null), "Joy Creator/Camera/Back");
        for (int i = 0; i < 2300; i++) put(cam, "Camera TEST " + i + ".mp4", 1);
        index.invalidateIndex();
        assertEquals(2300, mine().size());
        clear(cam);
        assertEquals(0, mine().size());
    }

    /** A folder that cannot be read just now is not an empty folder: the list stays. */
    @Test public void aFolderOutOfReachLosesNothing() throws Exception {
        Emu.shell("mkdir -p /sdcard/JoyTest");
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        Uri tree = JoyFolderHome.treeUri(app);
        prefs.setCustomStorageUri(tree.toString());
        DocumentFile root = DocumentFile.fromTreeUri(app, tree);
        for (int i = 0; i < 3; i++) write(root, "Camera TEST " + i + ".mp4");
        try {
            index.invalidateIndex();
            assertEquals(3, mine().size());
            Emu.shell("mv /sdcard/JoyTest /sdcard/JoyAway");      // the card is out, or the folder's app is asleep
            index.invalidateIndex();
            assertEquals("while it is away", 3, mine().size());
            Emu.shell("mv /sdcard/JoyAway /sdcard/JoyTest");
            index.invalidateIndex();
            assertEquals("and when it is back", 3, mine().size());
        } finally {
            Emu.shell("mv /sdcard/JoyAway /sdcard/JoyTest");
            for (int i = 0; i < 3; i++) {
                DocumentFile f = root.findFile("Camera TEST " + i + ".mp4");
                if (f != null) f.delete();
            }
        }
    }

    // ---- the files

    private static void put(File dir, String name, int size) throws Exception {
        dir.mkdirs();
        File f = new File(dir, name);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(new byte[size]); }
        f.setLastModified(1_700_000_000_000L + size * 60_000L);
    }

    private static DocumentFile in(DocumentFile dir, String name) {
        DocumentFile d = dir.findFile(name);
        return d != null ? d : dir.createDirectory(name);
    }

    private void write(DocumentFile dir, String name) throws Exception {
        DocumentFile f = dir.createFile("application/octet-stream", name);
        assertNotNull(name, f);
        try (OutputStream o = app.getContentResolver().openOutputStream(f.getUri())) { o.write(new byte[3]); }
    }

    /** Films named TEST, and the folders that leaves empty. */
    private static void clear(File dir) {
        File[] all = dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) clear(f);
            else if (f.getName().contains("TEST")) f.delete();
        }
        dir.delete();
    }

    private List<VideoItem> mine() {
        List<VideoItem> l = new ArrayList<>();
        for (VideoItem v : index.getVideos(prefs)) if (v.displayName.contains("TEST")) l.add(v);
        return l;
    }

    // ---- the record

    private void note(String where, List<VideoItem> all) {
        List<String> lines = new ArrayList<>();
        for (VideoItem v : all) {
            String at = Uri.decode(v.uri.toString());
            boolean own = at.startsWith("file:");
            at = at.replaceFirst(own ? "^file://.*?/files/" : "^content://.*/document/[^/]*?:JoyTest/?", own ? "own: " : "picked: ");
            String what = v.category == VideoItem.Category.CAMERA ? " " + v.cameraSubtype : v.category == VideoItem.Category.SHOT ? " " + v.shotSubtype
                    : v.category == VideoItem.Category.FADITOR ? " " + v.faditorSubtype : "";
            lines.add(at + " = " + v.category + what + " " + v.mediaType + ", " + v.size + (own ? ", " + v.lastModified : ""));
        }
        Collections.sort(lines);
        found.add("## " + where + ": " + lines.size());
        found.addAll(lines);
    }

    private void compare() throws Exception {
        try (FileOutputStream o = new FileOutputStream(new File(out, "film_index.txt"))) { o.write((String.join("\n", found) + "\n").getBytes("UTF-8")); }
        String before;
        try (InputStream i = Emu.ins().getContext().getAssets().open("film_index.txt")) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = i.read(buf)) > 0; ) b.write(buf, 0, n);
            before = b.toString("UTF-8").replace("\r", "").trim();
        } catch (FileNotFoundException none) {
            throw new AssertionError("there is no record of the old index to hold this one against");
        }
        TreeSet<String> lost = new TreeSet<>(java.util.Arrays.asList(before.split("\n"))), more = new TreeSet<>(found);
        lost.removeAll(found);
        more.removeAll(java.util.Arrays.asList(before.split("\n")));
        assertEquals("lost or named otherwise: " + String.join("\n", lost) + "\nnew: " + String.join("\n", more), 0, lost.size() + more.size());
    }
}
