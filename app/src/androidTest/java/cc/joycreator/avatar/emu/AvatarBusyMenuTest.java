package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.os.SystemClock;
import android.util.LruCache;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.avatar.AvatarRig;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.file.ClassicImport;

/**
 * Avatar Studio with a lot in the folder (Note 9, 12-23: the Menu took 7 s to come, and a body tapped while its cards were drawn
 * waited 7 s more). The characters inside Studio projects are found without opening every project, again only when a project was
 * written; the Menu's pictures let other folder work in between.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarBusyMenuTest extends EdgeChecks {
    private static List<String> names(android.content.Context c) {
        List<String> out = new ArrayList<>();
        for (ClassicImport.Item it : ClassicImport.notCopied(c)) if (it.project != null) out.add(it.name + "@" + it.project);
        return out;
    }

    private static FaditorProject project(android.content.Context c, String name, String... rigs) {
        FaditorProject p = com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder.newProject(c, name);
        for (String r : rigs) p.getAvatarRigs().add(AvatarRig.create(r));
        Assert.assertTrue(new ProjectStorage(c).save(p));
        return p;
    }

    @Test
    public void aFullFolder() throws Exception {
        out = Emu.dir("busy-menu");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        ProjectStorage store = new ProjectStorage(app);

        step("projects", () -> {
            FaditorProject two = project(app, "TEST busy two", "TEST Ana", "TEST \u00c9lan \"q\""), none = project(app, "TEST busy none");
            List<String> n = names(app);
            check(n.contains("TEST Ana@" + two.getId()) && n.contains("TEST \u00c9lan \"q\"@" + two.getId()), "1: both characters of a project are found " + n);
            for (String s : n) check(!s.endsWith("@" + none.getId()), "1: a project with none gives none");
            Emu.sleep(1100);
            none.getAvatarRigs().add(AvatarRig.create("TEST Late"));
            Assert.assertTrue(store.save(none));
            check(names(app).contains("TEST Late@" + none.getId()), "2: one added later is found");
            java.io.File big = new java.io.File(store.projectDir(none.getId()), ProjectStorage.PROJECT_FILE);   // a project with a lot in it
            StringBuilder b = new StringBuilder(new String(java.nio.file.Files.readAllBytes(big.toPath()), "UTF-8").replaceFirst("\\{", "{\"TEST_much\":["));
            StringBuilder much = new StringBuilder();
            for (int i = 0; i < 60_000; i++) much.append("{\"x\":").append(i).append(",\"y\":[1,2,3]},");
            b.insert(b.indexOf("[") + 1, much.append("0],"));
            java.nio.file.Files.write(big.toPath(), b.toString().getBytes("UTF-8"));
            long t = SystemClock.elapsedRealtime();
            names(app);
            long first = SystemClock.elapsedRealtime() - t;
            t = SystemClock.elapsedRealtime();
            names(app);
            long again = SystemClock.elapsedRealtime() - t;
            check(names(app).contains("TEST Late@" + none.getId()), "3: a very full project's characters are found");
            check(again * 5 < first, "3: asked again, no project is read again (" + first + " ms, then " + again + " ms)");
            Assert.assertTrue(store.delete(two.getId()));
            boolean gone = true;
            for (String s : names(app)) gone &= !s.endsWith("@" + two.getId());
            check(gone, "4: a deleted project's characters are gone");
        });

        step("menu", () -> {
            AvatarRoomActivity a = open(AvatarRoomActivity.class, new Intent());
            Emu.sleep(3000);
            Emu.closeFirstRunDoor(a);
            JoyFolderHome.io().submit(() -> {
                for (int i = 0; i < 12; i++) {
                    try {
                        CharacterDoc d = CharacterAssets.load(app, CharacterAssets.TOPPS);
                        d.json.put("name", "TEST crowd " + i);
                        CharacterStore.save(app, cc.joycreator.avatar.file.CharacterOpen.read(d.json.toString()), null);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }
            }).get();
            LruCache<?, ?> pics = (LruCache<?, ?>) field(Class.forName("cc.joycreator.avatar.ui.MenuShelf"), "PICS").get(null);
            pics.evictAll();
            ui(() -> call(a, "openMenu"));
            check(until(60_000, () -> crowd(pics) > 0), "5: the Menu came and draws its cards");
            int[] at = {-1};
            JoyFolderHome.io().submit(() -> { at[0] = crowd(pics); }).get();
            check(at[0] >= 0 && at[0] <= 5, "6: other folder work goes in between the pictures (" + at[0] + " of 12 drawn when it ran)");
            check(until(120_000, () -> crowd(pics) >= 12), "7: and every picture still comes (" + crowd(pics) + ")");
            shot("7-menu");
            ui(() -> { a.finish(); return null; });
        });
        for (ProjectStorage.ProjectSummary s : store.listProjects()) if (s.name.startsWith("TEST busy")) store.delete(s.id);
        Assert.assertFalse(log.toString(), log.toString().contains("FAIL"));
    }

    private static int crowd(LruCache<?, ?> pics) {
        int n = 0;
        for (Object k : pics.snapshot().keySet()) if (String.valueOf(k).contains("TEST crowd")) n++;
        return n;
    }
}
