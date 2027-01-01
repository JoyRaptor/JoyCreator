package cc.joycreator.avatar.emu;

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

    private FaditorProject project(String name) {
        FaditorProject p = com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder.newProject(app, name);
        p.getAvatarRigs().add(AvatarRig.create("Start"));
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
        Assume.assumeTrue("an emulator", emulator());
        out = Emu.dir("folder-change");
        Emu.shell("rm -rf /sdcard/" + Y);
        Emu.shell("mkdir /sdcard/" + Y);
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
            JsonObject theirs = JsonParser.parseString(Emu.shell("cat /sdcard/" + X + "/FolderA.joyproject").replace("\"Start\"", "\"TheirsMeanwhile\"")).getAsJsonObject();
            JsonObject block = theirs.getAsJsonObject("joyFolder");
            if (!block.has("saves")) block.add("saves", new JsonObject());
            block.getAsJsonObject("saves").addProperty("another", 1);
            File f = new File(out, "theirs.joyproject");
            Files.write(f.toPath(), theirs.toString().getBytes(StandardCharsets.UTF_8));
            Emu.shell("cp " + f.getPath() + " /sdcard/" + X + "/FolderA.joyproject");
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
            StudioMirror.folderChanges(app, Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ANowhere"));
            int left = StudioMirror.stillToCopy(app);
            check(left >= 3, "the app was closed before any was copied: " + left);
            try (ActivityScenario<JoyFolderSetupActivity> s = ActivityScenario.launch(JoyFolderSetupActivity.class)) {
                Emu.sleep(5000);
                shot("4-left");
                String seen = String.valueOf(ui(() -> ((TextView) get(Emu.resumed(), "detail")).getText()));
                check(seen.contains(left + " projects still have to be copied"), "the folder's screen says how many are left: " + seen);
            }
            java.lang.reflect.Field once = StudioMirror.class.getDeclaredField("CAUGHT_UP");
            once.setAccessible(true);
            ((java.util.concurrent.atomic.AtomicBoolean) once.get(null)).set(false);   // as at the next start
            StudioMirror.catchUpOwed(app);
            check(until(90_000, () -> StudioMirror.stillToCopy(app) == 0), "the next start copies the rest by itself: " + StudioMirror.stillToCopy(app));
        });
        Emu.shell("rm -rf /sdcard/" + Y);
        if (fails > 0) throw new AssertionError(fails + " failed\n" + log);
    }
}
