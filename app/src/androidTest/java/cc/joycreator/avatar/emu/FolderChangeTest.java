package cc.joycreator.avatar.emu;

import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.JoyFolderSetupActivity;
import com.fadcam.joyfolder.studio.StudioMirror;
import com.fadcam.ui.faditor.avatar.AvatarRig;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * To another Joy Creator folder and back, through the app's own screen and the system's picker, with projects: what is said before,
 * what is counted and finished (FOLD-oldfolder), and that work done meanwhile is not replaced by another device's (FOLD-whichfolder).
 * Only on an emulator: on a phone the folder is its owner's.
 */
@RunWith(AndroidJUnit4.class)
public class FolderChangeTest extends EdgeChecks {
    private static final String X = "JoyTest", Y = "OtherJoy", NOT_HERE = "Can\u2019t use this folder";
    /** The app gives back Android's permission to an old folder that no project names any more; the later steps go there without the picker. */
    private static final String NAMES_BOTH = "primary%3A" + X + " primary%3A" + Y;

    private FaditorProject project(String name) {
        FaditorProject p = com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder.newProject(app, name);
        p.getAvatarRigs().add(AvatarRig.create(name.equals("FolderC") ? NAMES_BOTH : "Start"));
        check(new ProjectStorage(app).save(p), name + " is made");
        return p;
    }

    private static boolean in(String folder, String file) {
        return Emu.shell("ls /sdcard/" + folder).contains(file);
    }

    private static boolean says(String folder, String file, String word) {
        return Emu.shell("cat /sdcard/" + folder + "/" + file).contains(word);
    }

    /** All the projects in the app that hold {@code word}. */
    private List<String> with(String word) throws Exception {
        List<String> found = new ArrayList<>();
        File[] dirs = new File(app.getFilesDir(), "faditor/projects").listFiles();
        if (dirs != null) for (File d : dirs) {
            File json = new File(d, "project.json");
            if (json.isFile() && new String(Files.readAllBytes(json.toPath()), StandardCharsets.UTF_8).contains(word)) found.add(d.getName());
        }
        return found;
    }

    private static Uri tree(String folder) {
        return Uri.parse("content://com.android.externalstorage.documents/tree/primary%3A" + folder);
    }

    private static void empty(String folder) {
        Emu.shell("rm -rf /sdcard/" + folder);
        Emu.shell("mkdir /sdcard/" + folder);
    }

    private static String trashed(String folder) {
        return Emu.shell("ls /sdcard/" + folder + "/" + com.fadcam.joyfolder.JoyFolder.TRASH).trim();
    }

    /** Another folder that was chosen before, and the copying into it, as the folder's screen does it. */
    private StudioMirror.Result go(String to, StudioMirror.Progress told) throws Exception {
        StudioMirror.folderChanges(app, tree(to));
        JoyFolderHome.choose(app, tree(to));
        return JoyFolderHome.io().submit(() -> StudioMirror.mirrorAll(app, told == null ? what -> { } : told)).get(10, java.util.concurrent.TimeUnit.MINUTES);
    }

    private void nextStart() throws Exception {
        java.lang.reflect.Field once = StudioMirror.class.getDeclaredField("CAUGHT_UP");
        once.setAccessible(true);
        ((java.util.concurrent.atomic.AtomicBoolean) once.get(null)).set(false);
        StudioMirror.catchUpOwed(app);
    }

    /** A film of its own, in the project's own place in the app: a new one each time, so that it is copied and not found again. */
    private void film(String id, int megabytes) throws Exception {
        File dir = new File(app.getFilesDir(), "faditor/projects/" + id), json = new File(dir, "project.json");
        String name = "film" + System.currentTimeMillis() + ".mp4";
        byte[] piece = new byte[1 << 20];
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(new File(dir, name))) {
            for (int i = 0; i < megabytes; i++) { new java.util.Random(name.hashCode() + i).nextBytes(piece); o.write(piece); }
        }
        JsonObject root = JsonParser.parseString(new String(Files.readAllBytes(json.toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
        root.addProperty("testFilm", "project://" + name);
        Files.write(json.toPath(), root.toString().getBytes(StandardCharsets.UTF_8));
    }

    private boolean chosen(String folder) {
        return String.valueOf(JoyFolderHome.treeUri(app)).endsWith(folder);
    }

    /** The folder's screen, "Use a different folder", and the system's picker. */
    private void change(String to, String shot) throws Exception {
        try (ActivityScenario<JoyFolderSetupActivity> s = ActivityScenario.launch(JoyFolderSetupActivity.class)) {
            Emu.sleep(2500);
            Emu.clickText("Use a different folder", 20_000);
            Emu.clickText("Choose the new folder", 10_000);
            Emu.find(to, 60_000);
            Emu.sleep(1500);
            for (String way : new String[]{"click", "press", "keys"}) {   // as in AvatarSendToStudioTest.chooseFolder
                if (Emu.find(NOT_HERE, 500) == null) break;
                if (way.equals("click")) Emu.clickText(to, 15_000);
                else if (way.equals("press")) {
                    float[] c = Emu.centreOf(to, 5000);
                    if (c != null) Emu.shell("input touchscreen swipe " + (int) c[0] + " " + (int) c[1] + " " + (int) c[0] + " " + (int) c[1] + " 180");
                } else for (int i = 0; i < 14 && Emu.find(NOT_HERE, 200) != null; i++) {
                    Emu.shell("input keyevent 61");
                    if (Emu.focusedSays(to)) { Emu.shell("input keyevent 66"); break; }
                }
                until(6000, () -> Emu.find(NOT_HERE, 300) == null);
            }
            Emu.sleep(1000);
            boolean asked = false;
            for (int i = 0; i < 3 && !asked; i++) {
                if (i == 0 || Emu.find("Use this folder", 1000) != null) Emu.clickText("Use this folder", 10_000);
                asked = Emu.find("=Allow", 10_000) != null;
            }
            Emu.clickText("=Allow", 5000);
            check(until(60_000, () -> chosen(to)), "the folder is " + to + ": " + JoyFolderHome.treeUri(app));
            check(Emu.find("Done.", 120_000) != null, "it says Done");
            check(StudioMirror.stillToCopy(app) == 0, "and nothing is left to copy then");
            shot(shot);
        }
        Emu.sleep(1500);
    }

    @Test
    public void toAnotherAndBack() throws Exception {
        Assume.assumeTrue("SKIPPED: only on an emulator, a phone's folder is its owner's", emulator());
        out = Emu.dir("folder-change");
        empty(Y);
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        FaditorProject[] a = new FaditorProject[1];
        step("three projects in the first folder", () -> {
            a[0] = project("FolderA");
            project("FolderB");
            project("FolderC");
            check(until(60_000, () -> in(X, "FolderA.joyproject") && in(X, "FolderB.joyproject") && in(X, "FolderC.joyproject")), "their copies are there");
        });
        step("what is said before the change", () -> {
            try (ActivityScenario<JoyFolderSetupActivity> s = ActivityScenario.launch(JoyFolderSetupActivity.class)) {
                Emu.sleep(2500);
                Emu.clickText("Use a different folder", 20_000);
                check(Emu.find("Your projects and drawings are copied to the new folder. Recordings, exports and clips stay in the old one. Keep the old folder.",
                    10_000) != null, "what is copied, what stays, and to keep the old folder");
                shot("1-asked");
                Emu.clickText("Stay with this one", 5000);
                Emu.sleep(1000);
                check(Emu.find("Choose the new folder", 500) == null && chosen(X), "Stay changes nothing");
            }
        });
        step("to the other folder", () -> {
            change(Y, "2-changed");
            check(in(Y, "FolderA.joyproject") && in(Y, "FolderB.joyproject") && in(Y, "FolderC.joyproject"), "all three are in the new folder");
            check(in(X, "FolderA.joyproject"), "and the old one still has them");
        });
        step("worked on here, and by another device in the first folder", () -> {
            a[0].getAvatarRigs().add(AvatarRig.create("OursMeanwhile"));
            check(new ProjectStorage(app).save(a[0]), "saved");
            check(until(60_000, () -> says(Y, "FolderA.joyproject", "OursMeanwhile")), "its copy is in the new folder");
            String was = Emu.shell("cat /sdcard/" + X + "/FolderA.joyproject");
            check(was.contains("\"Start\""), "the first folder's copy is as it was");
            JsonObject theirs = JsonParser.parseString(was.replace("\"Start\"", "\"TheirsMeanwhile\"")).getAsJsonObject();
            JsonObject block = theirs.getAsJsonObject("joyFolder");
            if (!block.has("saves")) block.add("saves", new JsonObject());
            block.getAsJsonObject("saves").addProperty("another", 1);
            Uri there = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree(X), "primary:" + X + "/FolderA.joyproject");
            try (java.io.OutputStream o = app.getContentResolver().openOutputStream(there, "wt")) {
                o.write(theirs.toString().getBytes(StandardCharsets.UTF_8));
            }
            check(says(X, "FolderA.joyproject", "TheirsMeanwhile"), "the other device's work is in the first folder");
        });
        step("back to the first folder", () -> {
            change(X, "3-back");
            List<String> ours = with("OursMeanwhile"), theirs = with("TheirsMeanwhile");
            check(ours.contains(a[0].getId()), "the work done meanwhile is still the project: " + ours);
            check(theirs.size() == 1 && !theirs.contains(a[0].getId()), "the other device's is a project of its own beside it: " + theirs);
            check(says(X, "FolderA.joyproject", "OursMeanwhile"), "and the folder has ours in its place");
            check(with("FolderB").size() == 1 && with("FolderC").size() == 1, "nobody touched the other two: not doubled");
        });
        step("closed in the middle", () -> {
            StudioMirror.folderChanges(app, tree(Y));
            SharedPreferences moving = app.getSharedPreferences("joy_folder", 0);
            for (String id : moving.getAll().keySet()) if (id.startsWith("moving:")) moving.edit().putString(id, tree(X).toString()).commit();   // on the way into the first folder
            int left = StudioMirror.stillToCopy(app);
            check(left >= 3, "the app was closed before any was copied: " + left);
            try (ActivityScenario<JoyFolderSetupActivity> s = ActivityScenario.launch(JoyFolderSetupActivity.class)) {
                Emu.sleep(5000);
                shot("4-left");
                android.app.Activity screen = Emu.resumed();
                String seen = String.valueOf(ui(() -> ((TextView) get(screen, "detail")).getText()));
                check(seen.contains(left + " projects still have to be copied"), "the folder's screen says how many are left: " + seen);
            }
            nextStart();
            check(until(90_000, () -> StudioMirror.stillToCopy(app) == 0), "the next start copies the rest by itself: " + StudioMirror.stillToCopy(app));
        });
        step("a large film, and back again while it is being copied", () -> {
            JoyFolderHome.setCopyMediaAllowed(app, true);
            film(a[0].getId(), 200);
            List<String> moved = new ArrayList<>();
            boolean[] back = {false};
            go(Y, new StudioMirror.Progress() {
                @Override public void onStep(String what) { }
                @Override public void onFile(long done, long of) {
                    moved.add(done / 1_000_000 + " of " + of / 1_000_000);
                    if (moved.size() <= 2) android.os.SystemClock.sleep(350);   // a quick machine copies it all between two counts
                    if (moved.size() == 2) { StudioMirror.folderChanges(app, tree(X)); JoyFolderHome.choose(app, tree(X)); back[0] = true; }
                }
            });
            check(back[0], "the count moves within one film: " + moved);
            int left = StudioMirror.stillToCopy(app);
            check(left >= 3, "what went into the other folder is not taken for a copy in this one: " + left);
            check(!Emu.shell("ls -R /sdcard/" + Y).contains(".joytmp"), "no half film is left in the other folder");
            go(X, null);
            check(StudioMirror.stillToCopy(app) == 0 && Emu.shell("ls -lR /sdcard/" + X).contains(" " + (200L << 20) + " "), "the film is whole in this one");
            check(trashed(X).isEmpty() && trashed(Y).isEmpty(), "nothing in the Trash: " + trashed(X) + trashed(Y));
        });
        step("worked on during the copying", () -> {
            empty(Y);
            go(Y, new StudioMirror.Progress() {
                private boolean once;
                @Override public void onStep(String what) { }
                @Override public void onFile(long done, long of) {
                    if (once) return;
                    once = true;
                    a[0].getAvatarRigs().add(AvatarRig.create("DuringTheCopy"));
                    new ProjectStorage(app).save(a[0]);
                }
            });
            check(until(60_000, () -> says(Y, "FolderA.joyproject", "DuringTheCopy")), "its newest form is in the new folder");
            go(X, null);
        });
        step("no room in the new folder", () -> {
            empty(Y);
            film(a[0].getId(), 200);
            long free = android.os.Environment.getExternalStorageDirectory().getUsableSpace();
            Emu.shell("fallocate -l " + (free - (120L << 20)) + " /data/local/tmp/fill.bin");
            long then = android.os.Environment.getExternalStorageDirectory().getUsableSpace();
            log.append("room: ").append(free >> 20).append(" MB, then ").append(then >> 20).append(" MB\n");
            try {
                StudioMirror.Result r = go(Y, null);
                check(r.full, "it is known that there is no room: " + r.problems);
                long now = android.os.Environment.getExternalStorageDirectory().getUsableSpace();
                check(now > 32L << 20, "and the phone is not filled to the last: " + (now >> 20) + " MB left");
                check(StudioMirror.stillToCopy(app) >= 1, "and what is missing still counts: " + StudioMirror.stillToCopy(app));
                check(!Emu.shell("ls -R /sdcard/" + Y).contains(".joytmp"), "no half film is left there");
                check(trashed(X).isEmpty() && trashed(Y).isEmpty(), "nothing in the Trash on either side: " + trashed(X) + trashed(Y));
                check(in(X, "FolderA.joyproject"), "the old folder is as it was");
                try (ActivityScenario<JoyFolderSetupActivity> s = ActivityScenario.launch(JoyFolderSetupActivity.class)) {
                    Emu.sleep(3000);
                    android.app.Activity screen = Emu.resumed();
                    Emu.ins().runOnMainSync(() -> {
                        try { call(screen, "startSync", true); } catch (Exception e) { throw new AssertionError(e); }
                    });
                    check(Emu.find("That storage is full", 120_000) != null, "one plain sentence says so");
                    check(Emu.find("Done.", 500) == null, "and not that it is done");
                    shot("5-full");
                }
            } finally {
                Emu.shell("rm -f /data/local/tmp/fill.bin");
            }
            nextStart();
            check(until(120_000, () -> StudioMirror.stillToCopy(app) == 0), "with room again the next start copies the rest: " + StudioMirror.stillToCopy(app));
        });
        Emu.shell("rm -f /data/local/tmp/fill.bin");
        Emu.shell("rm -rf /sdcard/" + Y);
        if (fails > 0) throw new AssertionError(fails + " failed\n" + log);
    }
}
