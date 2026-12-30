package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Intent;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.android.JoyFolderHome;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.ui.SceneRoom;
import cc.joycreator.avatar.ui.SceneStore;
import cc.joycreator.textlab.TextLabActivity;
import cc.joycreator.textlab.TlLookFiles;

/**
 * What TitleScreen and the Avatar scenes keep (12-25): a look or a scene renamed in the Library while its room has it open, the
 * unsaved changes of a room that is never told to close (a crash, an update), a full phone, and a scene of which only part arrived
 * or that a newer app made. MusicScape: MusicScapeKeptTest. (It fills the phone: only ever run on an emulator.)
 */
@RunWith(AndroidJUnit4.class)
public class RoomsKeptTest extends EdgeChecks {
    private final List<File> fillers = new ArrayList<>();

    @Test
    public void roomsKept() throws Exception {
        out = Emu.dir("rooms-kept");
        rests = false;
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        half();
        step("TitleScreen", this::titleScreen);
        step("scenes", this::scenes);
        assertEquals(log.toString(), 0, fails);
    }

    /** As the Library's Rename does it, on the folder's own thread. */
    static String renamed(android.content.Context app, String from, String base) throws Exception {
        String[] to = {null};
        Exception[] bad = {null};
        JoyFolderHome.io().execute(() -> {
            try {
                java.lang.reflect.Method m = Class.forName("com.fadcam.ui.library.LibraryActions").getDeclaredMethod("renameFollowing",
                        android.content.Context.class, com.fadcam.joyfolder.JoyFolder.class, String.class, String.class, String.class);
                m.setAccessible(true);
                to[0] = (String) m.invoke(null, app, JoyFolderHome.open(app), from, base, null);
            } catch (Exception e) {
                bad[0] = e;
            }
        });
        folderDone();
        if (bad[0] != null) throw bad[0];
        if (to[0] == null) throw new IllegalStateException("not renamed: " + from);
        return to[0];
    }

    private void titleScreen() throws Throwable {
        for (String s : new String[]{"TEST kept", "TEST moved"}) bin(files(s, ".text.json"));
        File draft = new File(app.getFilesDir(), "textlab/draft.json");
        draft.delete();
        JSONObject dust;
        try (java.io.InputStream in = app.getAssets().open("textlab/looks/dust.text.json")) {
            dust = new JSONObject(new java.util.Scanner(in, "UTF-8").useDelimiter("\\A").next());
        }
        String own = put("TEST kept.text.json", dust.put("id", "test-kept").put("name", "TEST kept").put("sample", "TEST").toString(2));
        TextLabActivity a = open(TextLabActivity.class, new Intent().putExtra(TextLabActivity.EXTRA_LOOK_FILE, own));
        check(until(60_000, () -> { try { return String.valueOf(ui(() -> get(a, "look"))).contains("test-kept"); } catch (Exception e) { return false; } }), "the look is open");

        // a change, and the room is given no sign that the app is about to go
        ui(() -> call(a, "setWordsFromJoybot", "TEST words"));
        check(until(30_000, () -> holds(draft, "TEST words")), "a change is kept a few seconds later, with the room still in front");

        TlLookFiles.Done[] d = {null};
        JoyFolderHome.io().execute(() -> d[0] = TlLookFiles.renamePath(app, own, "TEST moved"));
        folderDone();
        check(d[0] != null && d[0].ok(), "the look is renamed in the Library while the room has it open");
        ui(() -> call(a, "save", (Object) null));
        Emu.sleep(2500);
        folderDone();
        folderDone();
        List<String> old = files("TEST kept", ".text.json"), now = files("TEST moved", ".text.json");
        check(old.isEmpty() && now.size() == 1, "saved: still one look, under its new name (" + old + " " + now + ")");
        check(now.size() == 1 && read(now.get(0)).contains("TEST words") && "TEST moved".equals(new JSONObject(read(now.get(0))).optString("name")), "with the change in it, and the name it was given");
        check(until(20_000, () -> !draft.isFile()), "and nothing is left to ask about");
        shot("1-renamed");

        // a full phone, with the room in front
        StringBuilder noise = new StringBuilder();
        java.util.Random r = new java.util.Random(3);
        while (noise.length() < 400_000) noise.append(Long.toString(r.nextLong(), 36));
        try {
            OddArtFullPhoneTest.fill(app, fillers);
            ui(() -> { ((JSONObject) get(a, "look")).put("TESTnoise", noise.toString()); return null; });
            ui(() -> call(a, "setWordsFromJoybot", "TEST full"));
            check(OddArtFullPhoneTest.told(a, "Your phone is full, so your unsaved changes could not be kept", 60_000), "a full phone: the person is told while the changes are still on the screen");
            shot("2-full");
            String[] left = draft.getParentFile().list((x, n) -> n.endsWith(".tmp"));
            check(left == null || left.length == 0, "and no half draft is left (" + java.util.Arrays.toString(left) + ")");
            // a character on its way into a film
            File assets = new File(app.getFilesDir(), "TEST_assets");
            boolean none = false;
            try {
                cc.joycreator.avatar.studio.StudioCharacter.prepareNow(app, cc.joycreator.avatar.studio.StudioCharacter.shelfNow(app).get(0).ref, assets);
            } catch (java.io.IOException e) {
                none = true;
            }
            File[] pics = assets.listFiles();
            boolean whole = true;
            for (File f : pics == null ? new File[0] : pics) {
                byte[] b = Files.readAllBytes(f.toPath());
                whole &= b.length > 8 && new String(b, b.length - 8, 4, StandardCharsets.US_ASCII).equals("IEND");
                f.delete();
            }
            assets.delete();
            check(whole && (none || pics != null && pics.length == 1), "a character sent to a film from a full phone: its whole picture, or nothing and the reason (" + (none ? "nothing" : pics == null ? "no folder" : pics.length + " file") + ")");
        } finally {
            for (File f : fillers) f.delete();
            fillers.clear();
        }
        ui(() -> call(a, "setWordsFromJoybot", "TEST room again"));
        check(until(60_000, () -> holds(draft, "TEST room again")), "with room again they are kept");
        ui(() -> { field(TextLabActivity.class, "dirty").set(a, false); a.finish(); return null; });
        Emu.sleep(1500);
        draft.delete();
        bin(files("TEST moved", ".text.json"));
    }

    private static boolean holds(File f, String words) {
        try {
            return f.isFile() && new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).contains(words);
        } catch (java.io.IOException e) {
            return false;
        }
    }

    private int scenesNamed(String start) {
        int n = 0;
        for (SceneStore.Entry e : SceneStore.list(app)) if (e.path.substring(e.path.lastIndexOf('/') + 1).startsWith(start)) n++;
        return n;
    }

    private void scenes() throws Throwable {
        AvatarRoomActivity[] r = {null};
        try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
            sc.onActivity(x -> r[0] = x);
            AvatarRoomActivity a = r[0];
            Emu.sleep(5000);
            SceneRoom room = (SceneRoom) get(a, "sceneRoom");
            String word = ImpatientChecks.fresh("TEST scene"), other = ImpatientChecks.fresh("TEST renamed");
            ui(() -> { room.create("meadow", word); return null; });
            check(until(60_000, () -> room.pathNow() != null), "a scene is made and saved");
            folderDone();
            String was = room.pathNow(), now = renamed(app, was, other + ".scene");
            check(!now.equals(was) && scenesNamed(word) == 0, "renamed in the Library while it is open (" + now + ")");
            ui(() -> call(room, "changed"));
            Emu.sleep(4000);
            folderDone();
            check(scenesNamed(word) == 0 && scenesNamed(other) == 1, "changed again: still one file, under its new name (" + scenesNamed(word) + " old, " + scenesNamed(other) + " new)");
            check(now.equals(room.pathNow()), "and the room knows where it is (" + room.pathNow() + ")");

            String whole = read(now), dir = now.substring(0, now.lastIndexOf('/') + 1), half = dir + "TEST half.scene.json", newer = dir + "TEST newer.scene.json";
            folder().writeAtomic(half, whole.substring(0, whole.length() / 2).getBytes(StandardCharsets.UTF_8));
            folder().writeAtomic(newer, whole.replace("joycreator.scene/1", "joycreator.scene/9").getBytes(StandardCharsets.UTF_8));
            ui(() -> { room.open(half); return null; });
            check(OddArtFullPhoneTest.told(a, "Only part of that scene is in its file", 30_000), "half a scene: said");
            shot("3-half");
            Emu.sleep(6000);
            ui(() -> { room.open(newer); return null; });
            check(OddArtFullPhoneTest.told(a, "That scene was made with a newer Joy Creator", 30_000), "a newer app's scene: said");
            shot("4-newer");
            check(now.equals(room.pathNow()), "and the scene that was open stays");
            ui(() -> { room.close(true); return null; });
            folderDone();
            for (String p : new String[]{half, newer, now}) SceneStore.delete(app, p);
        }
    }
}
