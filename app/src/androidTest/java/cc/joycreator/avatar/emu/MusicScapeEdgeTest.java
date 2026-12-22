package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.vislab.room.VisLabActivity;
import com.fadcam.vislab.room.VisLabSession;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/**
 * MusicScape at its edges (the 12-22 bug hunt), through the real room, started cold with a Joy Creator folder that
 * answers late: a look made, a look opened from a file and changed, a built-in changed and another look picked, all
 * before the folder is read, are on screen, on the list and on disk afterwards, and nothing older is lost. The room
 * itself: MusicScapeRoomEdgeTest (a class has 15 minutes on the emulator). Pictures: files/avatar-emu/musicscape-edge/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class MusicScapeEdgeTest extends EdgeChecks {
    private static String file(String id, String name, String says) {
        return "{\"format\":\"joy.vis/1\",\"id\":\"" + id + "\",\"name\":\"" + name + "\",\"family\":\"Mine\",\"description\":\"" + says
                + "\",\"palette\":[\"#35F6BF\",\"#97FE8B\",\"#FAA03D\",\"#FF008C\",\"#CC27FF\"],\"background\":\"#000000\",\"layers\":[]}\n";
    }

    private VisLabSession session() { return VisLabSession.get(app); }

    interface Ask<T> { T of(VisLabSession s) throws Exception; }

    /** Asked on the main thread, however long it is busy: from another thread the room gives up after 3 s, and this emulator is slower than that. */
    private <T> T on(Ask<T> q) {
        try {
            return ui(() -> q.of(VisLabSession.get(app)));
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** As after a fresh start of the app: nothing of the folder read yet. */
    private void cold() throws Exception {
        on(s -> { s.flush(); return null; });
        folderDone();
        ui(() -> {
            android.app.Activity a = current();
            if (a != null) a.finish();
            return null;
        });
        Emu.sleep(1200);
        ui(() -> {
            field(VisLabSession.class, "instance").set(null, null);
            return null;
        });
    }

    private static android.app.Activity current() {
        for (android.app.Activity x : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) if (x instanceof VisLabActivity) return x;
        return null;
    }

    private void loaded() throws Exception {
        check(until(240_000, () -> on(s -> s.isLoaded())), "the folder has been read");
        Emu.sleep(2500);   // the room hears, and what differs is written
        folderDone();
    }

    private static void edit(VisLabActivity a, String says) throws Exception {
        ui(() -> {
            a.beginEdit("TEST edge");
            a.scene().json().addProperty("description", says);
            a.edited();
            return null;
        });
    }

    private static String says(VisLabActivity a) throws Exception { return ui(() -> a.scene().description()); }

    /** How many looks on the list say this. */
    private int listed(String says) {
        int n = 0;
        for (String id : on(s -> s.lookIds())) {
            String j = on(s -> s.lookJson(id));
            if (j != null && j.contains("\"" + says + "\"")) n++;
        }
        return n;
    }

    /** How many look files in the folder say this. */
    private int onDisk(String says) throws Exception {
        int n = 0;
        for (String f : files("", ".vis.json")) if (read(f).contains("\"" + says + "\"")) n++;
        return n;
    }

    private void clean() throws Exception {
        for (String id : on(s -> s.lookIds())) {
            String j = on(s -> s.lookJson(id));
            if (j == null || !j.contains("TEST edge")) continue;
            if (on(s -> s.isBuiltIn(id))) on(s -> { s.revertToDefault(id, "TEST edge", null); return null; });
            else on(s -> { s.deleteLook(id, "TEST edge", null); return null; });
        }
        on(s -> { s.flush(); return null; });
        folderDone();
    }

    @Test
    public void musicScapeEdges() throws Exception {
        out = Emu.dir("musicscape-edge");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        cold();                       // the folder may have been chosen after an earlier start
        session();
        loaded();                     // the first read copies the built-in looks out: minutes on an emulator
        clean();

        step("2: a look made while the folder is read", () -> {
            put("TEST edge mine.vis.json", file("my-look", "My look", "TEST edge older"));
            cold();
            VisLabActivity a;
            try (Slow s = new Slow()) {
                a = open(VisLabActivity.class, new Intent().putExtra(VisLabActivity.EXTRA_NEW_LOOK, true));
                edit(a, "TEST edge made");
                shot("2-made");
            }
            loaded();
            shot("2-after");
            check("TEST edge made".equals(says(a)), "2: it is still the look on screen (" + says(a) + ")");
            check(listed("TEST edge made") == 1 && listed("TEST edge older") == 1, "2: it and the folder's own \"My look\" are both on the list");
            check(onDisk("TEST edge made") == 1 && onDisk("TEST edge older") == 1, "2: and both are files");
            List<String> names = on(s -> s.lookNames());
            check(names.size() == new java.util.HashSet<>(names).size(), "2: no two looks have one name");
            check(on(s -> s.undo()) && !"TEST edge made".equals(says(a)) && listed("TEST edge older") == 1, "2: Undo still takes back the change made before the read");
            on(s -> s.redo());
            clean();
        });

        step("3: a look opened from its file and changed while the folder is read", () -> {
            String rel = put("TEST edge sea.vis.json", file("test-edge-sea", "TEST edge sea", "TEST edge as filed"));
            cold();
            VisLabActivity a;
            try (Slow s = new Slow()) {
                a = open(VisLabActivity.class, new Intent().putExtra(VisLabActivity.EXTRA_LOOK_FILE, rel));
                VisLabActivity r = a;
                check(until(20_000, () -> { try { return "TEST edge as filed".equals(says(r)); } catch (Exception e) { return false; } }), "3: the tapped look is shown at once");
                edit(a, "TEST edge changed");
            }
            loaded();
            check("TEST edge changed".equals(says(a)), "3: the change is still on screen (" + says(a) + ")");
            check(read(rel).contains("TEST edge changed"), "3: and in the look's own file");
            check(listed("TEST edge as filed") == 0 && listed("TEST edge changed") == 1, "3: there is one of it");
            shot("3-after");
            clean();
        });

        step("3: another look picked while the folder is read", () -> {
            String rel = put("TEST edge sky.vis.json", file("test-edge-sky", "TEST edge sky", "TEST edge sky"));
            cold();
            VisLabActivity a;
            String picked;
            try (Slow s = new Slow()) {
                a = open(VisLabActivity.class, new Intent().putExtra(VisLabActivity.EXTRA_LOOK_FILE, rel));
                Emu.sleep(3000);
                ui(() -> call(a, "setLook", 2));
                picked = ui(() -> a.scene().id());
            }
            loaded();
            check(picked.equals(ui(() -> a.scene().id())), "3: the look picked stays; the one the room was opened for does not come back over it");
            clean();
        });

        assertTrue(log.toString(), fails == 0);
    }

    /** A built-in look the person has a copy of: MusicScapeCopyEdgeTest runs it (a class has 15 minutes on the emulator). */
    void copies() throws Exception {
        out = Emu.dir("musicscape-copies");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        cold();
        session();
        loaded();
        clean();
        step("2: a built-in look changed while the folder holds the person's own copy", () -> {
            String[] id = new String[1], name = new String[1];
            id[0] = on(s -> s.lookIds().get(0));
            name[0] = on(s -> s.lookNames().get(0));
            String copy = on(s -> s.lookFile(id[0]));
            check(copy != null, "2: the built-in look has a file");
            folder().writeAtomic(copy, file(id[0], name[0], "TEST edge copy").getBytes("UTF-8"));
            cold();
            VisLabActivity a;
            try (Slow s = new Slow()) {
                a = open(VisLabActivity.class, new Intent());
                ui(() -> call(a, "setLook", 0));
                edit(a, "TEST edge newer");
            }
            loaded();
            check("TEST edge newer".equals(says(a)), "2: the newest change is on screen (" + says(a) + ")");
            check(listed("TEST edge copy") == 1 && onDisk("TEST edge copy") == 1, "2: the older copy is kept beside it, on the list and on disk");
            clean();
        });
        clean();
        assertTrue(log.toString(), fails == 0);
    }
}
