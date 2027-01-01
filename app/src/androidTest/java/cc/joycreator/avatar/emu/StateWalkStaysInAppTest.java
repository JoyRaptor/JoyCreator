package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.media3.transformer.ExportResult;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.StudioMirror;
import com.fadcam.joyfolder.studio.TestProject;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportManager;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A marked project (StaysInApp) leaves nothing in the Joy Creator folder, whatever is done with it; an unmarked one beside it is copied,
 * trashed and exported there as ever. Emulator only: a folder is chosen and looked through.
 */
@RunWith(AndroidJUnit4.class)
public class StateWalkStaysInAppTest {
    private static final String TEST = "TEST stays";
    /** A copy is begun 4 s after a save. */
    private static final long COPIED_BY_THEN = 10_000;

    private final Context app = Emu.ins().getTargetContext();
    private final ProjectStorage storage = new ProjectStorage(app);
    private final SharedPreferences owed = app.getSharedPreferences("joy_mirror_owed", Context.MODE_PRIVATE);

    @Before public void folder() throws Exception {
        assumeTrue("SKIPPED: a phone's folder is its owner's", cc.joycreator.ScreenSize.emulator());
        StateWalkFolder.choose(app);
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(app);
        p.setCustomStorageUri(JoyFolderHome.treeUri(app).toString());
        p.setStorageMode(SharedPreferencesManager.STORAGE_MODE_CUSTOM);
        assertEquals("nothing of an earlier test is left", Collections.emptyList(), TestProject.clear(app));
    }

    @After public void tidy() { Log.i(Emu.TAG, "stays: left at the end " + TestProject.clear(app)); }

    @Test public void savedAndANormalOneAfterIt() throws Exception {
        TreeSet<String> before = there();
        FaditorProject marked = marked("saved");
        Emu.sleep(COPIED_BY_THEN);
        same("a marked project was saved", before);
        assertFalse("nothing is owed for it", owed.contains(marked.getId()));
        assertFalse("a release build does not know the mark", TestProject.staysInARelease(app, marked.getId()));

        FaditorProject normal = normal("beside");
        copied(normal);
        assertFalse("the marked one is not", says(there(), marked.getName()));
        nowhere(marked);
    }

    @Test public void owedFromBeforeAndAllSaved() throws Exception {
        FaditorProject normal = normal("owed beside"), marked = marked("owed");
        copied(normal);
        owed.edit().putBoolean(marked.getId(), true).putBoolean(normal.getId(), true).commit();
        Field once = StudioMirror.class.getDeclaredField("CAUGHT_UP");
        once.setAccessible(true);
        ((AtomicBoolean) once.get(null)).set(false);
        StudioMirror.catchUpOwed(app);
        until("the start caught up", () -> !owed.contains(marked.getId()) && !owed.contains(normal.getId()));
        StudioMirror.mirrorAll(app, null);
        assertTrue("the normal one is there", says(there(), normal.getName()));
        assertFalse("the marked one is not", says(there(), marked.getName()));
        nowhere(marked);
    }

    @Test public void deletedForGood() throws Exception {
        FaditorProject normal = normal("deleted beside"), marked = marked("deleted");
        copied(normal);
        TreeSet<String> before = there();
        assertTrue("the marked one is deleted", storage.delete(marked.getId()));
        assertFalse("from the app too", storage.projectFolder(marked.getId()).exists());
        Emu.sleep(COPIED_BY_THEN);
        same("a marked project was deleted", before);
        nowhere(marked);
        assertTrue("the normal one is deleted", storage.delete(normal.getId()));
        until("and lies in the Trash", () -> there().stream().anyMatch(f -> f.contains(normal.getName()) && f.contains("Trash")));
    }

    @Test public void theEditorsOwnCall() throws Exception {
        FaditorProject marked = marked("editor");
        TreeSet<String> before = there();
        bookmark(marked);
        Emu.sleep(COPIED_BY_THEN);
        same("a marked project was open in the editor", before);
        FaditorProject normal = normal("editor beside");
        bookmark(normal);
        copied(normal);
        nowhere(marked);
    }

    @Test public void exported() throws Exception {
        FaditorProject marked = marked("exported"), normal = normal("exported beside");
        copied(normal);
        Emu.sleep(3000);
        for (String kind : new String[]{"film", "sound", "picture"}) {
            TreeSet<String> before = there();
            String at = export(marked, kind);
            same("a " + kind + " of a marked project was made", before);
            assertTrue("the " + kind + " is in the app: " + at, at.startsWith("/") && new File(at).length() > 0 && at.contains(app.getPackageName()));
            assertTrue(new File(at).delete());
            export(normal, kind);
            TreeSet<String> after = there();
            after.removeAll(before);
            Log.i(Emu.TAG, "stays: the normal one's " + kind + ": " + after);
            assertTrue("the normal one's " + kind + " is in the folder: " + after, says(after, normal.getName()));
        }
        nowhere(marked);
    }

    @Test public void noMarkNoSave() throws Exception {
        FaditorProject old = normal("there before");
        refused("a project that was there before", () -> TestProject.save(app, old, TEST));
        assertFalse("and gets no mark", TestProject.mark(app, old.getId()).exists());

        FaditorProject p = project("no mark");
        assertTrue("the mark cannot be written", TestProject.mark(app, p.getId()).mkdirs());
        refused("a project without a mark", () -> TestProject.save(app, p, TEST));
        assertFalse("nothing was saved", storage.projectFolder(p.getId()).exists());
        assertTrue(TestProject.mark(app, p.getId()).delete());

        FaditorProject other = project("another name");
        refused("a name that is not the test's", () -> TestProject.save(app, other, "TEST other"));
        assertFalse("nothing was saved", storage.projectFolder(other.getId()).exists());

        // a mark that proves nothing takes nothing away
        try (FileOutputStream o = new FileOutputStream(TestProject.mark(app, old.getId()))) { o.write((old.getId() + "\nTEST other").getBytes("UTF-8")); }
        List<String> left = TestProject.clear(app);
        assertTrue("left where it is, and said: " + left, left.size() == 1 && left.get(0).startsWith(old.getId()) && storage.projectFolder(old.getId()).exists());
        assertTrue(TestProject.mark(app, old.getId()).delete());
    }

    // â”€â”€ what it is made of â”€â”€

    private FaditorProject project(String name) throws Exception {
        FaditorProject p = new FaditorProject(TEST + " " + name);
        Clip c = new Clip(SolidColourFile.ensure(app, Color.RED, 0f), 2000);
        c.setImageClip(true);
        p.getTimeline().addClip(c);
        AudioClip s = new AudioClip(Uri.fromFile(tone()), 2000);
        s.setOutPointMs(2000);
        s.setLayerId("audio");
        p.getTimeline().addAudioClip(s, false);
        return p;
    }

    private FaditorProject marked(String name) throws Exception {
        FaditorProject p = project(name);
        TestProject.save(app, p, TEST);
        return p;
    }

    private FaditorProject normal(String name) throws Exception {
        FaditorProject p = project(name);
        assertTrue("saved", storage.save(p));
        return p;
    }

    private File tone() throws IOException {
        File f = new File(app.getFilesDir(), "TEST_stays.wav");
        int n = 44100 * 2;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(44100).putInt(88200).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) b.putShort((short) (9000 * Math.sin(2 * Math.PI * 440 * i / 44100)));
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
        return f;
    }

    /** A bookmark is set as the editor sets it: it is no part of project.json, so the editor tells the folder itself. */
    private void bookmark(FaditorProject p) throws Exception {
        app.startActivity(new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Field is = FaditorEditorActivity.class.getDeclaredField("project");
        is.setAccessible(true);
        Activity[] a = new Activity[1];
        until("the editor shows it", () -> {
            a[0] = Emu.resumed();
            return a[0] instanceof FaditorEditorActivity && is.get(a[0]) != null && ((FaditorProject) is.get(a[0])).getId().equals(p.getId());
        });
        Emu.sleep(3000);
        Method set = FaditorEditorActivity.class.getDeclaredMethod("applyBookmarks", List.class);
        set.setAccessible(true);
        Exception[] bad = new Exception[1];
        Emu.ins().runOnMainSync(() -> { try { set.invoke(a[0], Collections.singletonList(500L)); } catch (Exception e) { bad[0] = e; } a[0].finish(); });
        if (bad[0] != null) throw bad[0];
        until("the editor is closed", () -> a[0].isDestroyed());
    }

    private String export(FaditorProject p, String kind) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        String[] at = new String[1];
        Exception[] bad = new Exception[1];
        ExportManager.ExportListener l = new ExportManager.ExportListener() {
            @Override public void onExportStarted(@NonNull String path) { }
            @Override public void onExportProgress(float progress) { }
            @Override public void onExportProgressDetailed(float progress, int item, int items, long bytes, long etaMs) { }
            @Override public void onExportFinalizing() { }
            @Override public void onChunkPhase(@NonNull String phase) { }
            @Override public void onExportCompleted(@NonNull String path, @NonNull ExportResult r) { at[0] = path; done.countDown(); }
            @Override public void onExportError(@NonNull Exception e) { bad[0] = e; done.countDown(); }
        };
        Emu.ins().runOnMainSync(() -> {
            ExportManager m = new ExportManager(app, SharedPreferencesManager.getInstance(app));
            m.setExportListener(l);
            if (kind.equals("film")) m.export(p);
            else if (kind.equals("sound")) m.exportAudioOnly(p);
            else m.exportSingleFrame(p, 1000, false, l);
        });
        assertTrue("the " + kind + " is made", done.await(180, TimeUnit.SECONDS));
        if (bad[0] != null) throw bad[0];
        Emu.sleep(2000);
        return at[0];
    }

    // â”€â”€ what is in the folder â”€â”€

    /** Every file in the folder, its Trash and hidden places too; not the app's own lists, which are written anew at any time. */
    private static TreeSet<String> there() {
        TreeSet<String> all = new TreeSet<>();
        for (String f : Emu.shell("find " + StateWalkFolder.PLACE + " -type f").split("\n")) if (!f.trim().isEmpty()) all.add(f.trim());
        return all;
    }

    private static boolean says(TreeSet<String> files, String name) { return files.stream().anyMatch(f -> f.contains("/" + name + ".") || f.contains("/" + name + "/")); }

    private static void same(String after, TreeSet<String> before) {
        TreeSet<String> more = there(), gone = new TreeSet<>(before);
        gone.removeAll(more);
        more.removeAll(before);
        assertEquals(after + ", and the folder has new files", Collections.emptySet(), more);
        assertEquals(after + ", and the folder lacks files", Collections.emptySet(), gone);
    }

    /** Not by its id either, in any file of the folder. */
    private static void nowhere(FaditorProject p) {
        assertEquals("no file in the folder knows it", "", Emu.shell("grep -rl " + p.getId() + " " + StateWalkFolder.PLACE).trim());
    }

    private interface Does { void run() throws Exception; }

    private static void refused(String what, Does does) throws Exception {
        try {
            does.run();
        } catch (IOException e) {
            Log.i(Emu.TAG, "stays: refused, " + what + ": " + e.getMessage());
            return;
        }
        throw new AssertionError("not refused: " + what);
    }

    /** Copied whole: while it is written the file has another name, which {@link #says} would take for the copy. */
    private void copied(FaditorProject p) throws Exception {
        until("the normal one is copied", () -> { TreeSet<String> f = there(); return says(f, p.getName()) && f.stream().noneMatch(x -> x.endsWith(".joytmp")); });
        until("and owed no more", () -> !owed.contains(p.getId()));
    }

    private static void until(String what, Callable<Boolean> is) throws Exception {
        for (int i = 0; i < 120; i++, Emu.sleep(500)) if (is.call()) return;
        throw new AssertionError("not within a minute: " + what + "; in the folder: " + there());
    }
}
