package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.accessibilityservice.AccessibilityService;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Handler;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.scene.SceneFile;
import cc.joycreator.avatar.ui.PinWizard;
import cc.joycreator.avatar.ui.RoomEdit;
import cc.joycreator.avatar.ui.SceneRoom;
import cc.joycreator.avatar.ui.SceneStore;

import com.fadcam.joyfolder.android.JoyFolderHome;

/**
 * The Avatar room's edges (the bug hunt of 12-22), in the real room and a real Joy Creator folder: nothing a person did may be lost,
 * doubled or put on another character. One PASS or FAIL line per check ("edge ..." in the log and in edge.txt); every check runs,
 * whatever the ones before it said. Every one of them fails on the code before the fixes: what is new there is reached by its name only.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarEdgeTest {
    private final StringBuilder log = new StringBuilder("the Avatar room's edges\n");
    private final List<String> failed = new ArrayList<>();
    private Context app;
    private File out;
    private int count;

    private interface Body {
        void run(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception;
    }

    private interface Act {
        void run() throws Exception;
    }

    private interface Probe {
        boolean yes() throws Exception;
    }

    @Test
    public void edges() throws Exception {
        app = Emu.ins().getTargetContext();
        out = Emu.dir("edge");
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        try {
            room("1 an edit while the first save is being written", this::editDuringFirstSave);
            room("2 a scene's character is saved in its own file", this::sceneHandHasItsFile);
            room("3 another character while recording", this::recordingThenAnother);
            room("3 another character of the scene while recording", this::recordingInASceneThenAnother);
            room("4 the system's Back with the pin wizard open", this::backWithTheWizard);
            room("4 the wizard's own Close", this::wizardClosed);
            room("5 the folder out of reach, and back", this::folderAway);
            room("5 a character that left the stage while the folder was away", this::folderAwayThenAnother);
            row("6 every ask of the system has a number of its own", this::requestCodes);
            room("7 Rename in the Menu, the one on the stage", this::menuRenameOpen);
            room("7 Rename in the Menu, one on the shelf", this::menuRenameShelf);
            room("8 a new name in the top bar", this::topBarRename);
            room("8 a new name for a scene", this::sceneRename);
            room("9 a new scene holds none of the last one's pictures", this::picturesStayInTheirScene);
            row("10 no memory left while saving", this::noMemory);
            room("11 the microphone refused", this::micRefused);
            room("12 Android closed the room behind a picker", this::cameBack);
            room("12 and with a scene in it", this::cameBackToAScene);
            room("12 and with a scene that had no file yet", this::cameBackToANewScene);
            room("13 leaving a scene right after a change", this::sceneSavedOnLeaving);
            room("14 Export tapped twice while the file is being written", this::exportTwice);
        } finally {
            JoyFolderHome.debugAway = false;
            log.append(count - failed.size()).append(" of ").append(count).append(" passed\n");
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "edge.txt"))) {
                w.write(log.toString());
            }
        }
        assertEquals("edges that failed: " + failed, 0, failed.size());
    }

    // ── the checks ──

    private void editDuringFirstSave(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String name = fresh("First");
        stage(a, character(name), null, true);
        CountDownLatch busy = busyFolder();
        try {
            ui(a::saveNow);
            ui(() -> a.setSettingText("edgeNote", "while saving", "a test edit"));
        } finally {
            busy.countDown();
        }
        settle(a);
        ui(() -> a.setSettingText("edgeNote", "after", "a test edit"));
        settle(a);
        List<CharacterStore.Entry> files = characters(name);
        check(files.size() == 1, "one file, not a second copy: " + names(files));
        check("after".equals(note(files.get(0).path)), "the file has the last edit: " + note(files.get(0).path));
        check(files.get(0).path.equals(get(a, "characterPath")), "the room knows where it is: " + get(a, "characterPath"));
        check(Boolean.FALSE.equals(get(a, "unsaved")), "the dot says saved");
    }

    private void sceneHandHasItsFile(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String one = fresh("Hand"), two = fresh("Other");
        String[] ids = new String[2];
        SceneRoom scenes = sceneWith(a, ids, one, two);
        take(scenes, ids[0]);
        Emu.sleep(500);
        ui(() -> a.setSettingText("edgeNote", "slow", "a test edit"));
        settle(a);
        check(characters(one).size() == 1, "an edit in the scene makes no second file: " + names(characters(one)));
        check("slow".equals(note(characters(one).get(0).path)), "it is in the character's own file: " + note(characters(one).get(0).path));
        ui(() -> a.setSettingText("edgeNote", "quick", "a test edit"));
        take(scenes, ids[1]);                                                     // another in hand before the edit saved itself
        settle(a);
        check("quick".equals(note(characters(one).get(0).path)), "an edit just before another is taken in hand is kept: " + note(characters(one).get(0).path));
        check(characters(one).size() == 1 && characters(two).size() == 1, "still one file each: " + names(characters(one)) + names(characters(two)));
    }

    private void recordingThenAnother(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String name = fresh("Singer");
        String path = shelf(name);
        stage(a, CharacterStore.read(app, path), path, false);
        ui(() -> call(a, "selectStage", 3));
        ui(a::toggleRecord);
        Emu.sleep(1600);
        ui(() -> a.openBuiltIn(CharacterAssets.PIP));                              // still recording
        check(until(() -> !name.equals(((CharacterDoc) get(a, "character")).name), 30_000), "the other one came");
        settle(a);
        JSONObject take = CharacterStore.read(app, path).json.optJSONObject("take");
        check(take != null && take.optInt("n") > 5, "the pass is kept on the one it was made with: " + (take == null ? "no take" : take.optInt("n") + " frames"));
        JSONObject other = ((CharacterDoc) get(a, "character")).json.optJSONObject("take");
        check(other == null || take == null || other.optInt("n") != take.optInt("n"), "and not on the one that came");
    }

    @SuppressWarnings("unchecked")
    private void recordingInASceneThenAnother(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String[] ids = new String[2];
        SceneRoom scenes = sceneWith(a, ids, fresh("Solo"), fresh("Duo"));
        ui(() -> call(a, "selectStage", 3));
        Map<String, Take> takes = (Map<String, Take>) get(scenes, "takes");
        Map<String, JSONObject> voices = (Map<String, JSONObject>) get(scenes, "voices");
        ui(() -> {
            takes.put(ids[1], Take.fromJson(new JSONObject("{\"fps\":30,\"n\":3,\"ch\":{\"turnX\":[0,0.5,1]}}")));
            voices.put(ids[1], cc.joycreator.avatar.perform.TakeVoiceFile.write(new cc.joycreator.avatar.perform.Wav.Pcm(24000, new float[2400])));
        });
        take(scenes, ids[0]);
        Emu.sleep(500);
        ui(a::toggleRecord);
        Emu.sleep(1600);
        take(scenes, ids[1]);                                                     // still recording
        Emu.sleep(1500);
        Take first = takes.get(ids[0]), second = takes.get(ids[1]);
        check(first != null && first.n > 5, "the pass is kept on the one it was made with: " + (first == null ? "no take" : first.n + " frames"));
        check(second != null && second.n == 3, "the other's take is as it was: " + (second == null ? "gone" : second.n + " frames"));
        check(voices.containsKey(ids[1]), "and so is its voice");
    }

    private void backWithTheWizard(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        View wiz = wizard(a);
        Emu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        Emu.sleep(1500);
        check(!wiz.isAttachedToWindow(), "Back leaves the wizard");
        check(!a.isFinishing() && !a.isDestroyed(), "and the room stays");
    }

    private void exportTwice(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        stage(a, character(fresh("Twice")), null, true);
        CountDownLatch busy = busyFolder();
        try {
            ui(a::exportNow);
            ui(a::exportNow);
        } finally {
            busy.countDown();
        }
        settle(a);
        check(until(() -> !a.hasWindowFocus(), 60_000), "the sheet opens");
        Emu.sleep(4000);
        Emu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        check(until(a::hasWindowFocus, 20_000), "one Back closes the one sheet (a second one stands under it)");
        ui(a::exportNow);
        check(until(() -> !a.hasWindowFocus(), 60_000), "and Export opens it again");
        Emu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        until(a::hasWindowFocus, 20_000);
    }

    private void wizardClosed(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        View wiz = wizard(a);
        PinWizard.Listener l = (PinWizard.Listener) get(wiz, "listener");
        ui(l::cancel);
        check(get(a, "doorView") == null, "a closed wizard does not take the next Back");
        check(get(a, "doorBitmap") == null, "nor is its picture let go twice");
        Emu.ins().getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
        Emu.sleep(2500);
        check(a.isFinishing() || a.isDestroyed(), "one Back leaves the room then");
    }

    private void folderAway(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String name = fresh("Card");
        String path = shelf(name);
        stage(a, CharacterStore.read(app, path), path, false);
        JoyFolderHome.debugAway = true;
        try {
            ui(() -> a.setSettingText("edgeNote", "away", "a test edit"));
            check(banner(a, "5-not-saved", 15_000, "“" + name + "”"), "a save that did not work by itself is said");
            check(Boolean.TRUE.equals(get(a, "unsaved")), "the dot still says not saved");
        } finally {
            JoyFolderHome.debugAway = false;
        }
        check(until(() -> "away".equals(note(path)), 40_000), "the folder is back: the save is tried again by itself (" + note(path) + ")");
    }

    private void folderAwayThenAnother(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String name = fresh("Left");
        String path = shelf(name);
        stage(a, CharacterStore.read(app, path), path, false);
        JoyFolderHome.debugAway = true;
        try {
            ui(() -> a.setSettingText("edgeNote", "left", "a test edit"));
            ui(() -> a.openBuiltIn(CharacterAssets.PIP));
            Emu.sleep(2500);
        } finally {
            JoyFolderHome.debugAway = false;
        }
        check(until(() -> "left".equals(note(path)), 40_000), "its last change reaches its file once the folder is back (" + note(path) + ")");
    }

    private void requestCodes() throws Exception {
        Map<Integer, String> seen = new HashMap<>();
        StringBuilder twice = new StringBuilder();
        for (Field f : AvatarRoomActivity.class.getDeclaredFields()) {
            if (!f.getName().startsWith("REQ_") || f.getType() != int.class) continue;
            f.setAccessible(true);
            String was = seen.put(f.getInt(null), f.getName());
            if (was != null) twice.append(' ').append(was).append('=').append(f.getName());
        }
        check(seen.size() > 10 && twice.length() == 0, seen.size() + " numbers, shared:" + twice);
    }

    private void menuRenameOpen(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String was = fresh("Bob"), is = fresh("Rob");
        String path = shelf(was);
        stage(a, CharacterStore.read(app, path), path, false);
        ui(() -> a.characterAction(entry(path), "rename", is));
        settle(a);
        check(characters(was).isEmpty() && characters(is).size() == 1, "one card, under the new name: " + names(characters(was)) + names(characters(is)));
        ui(() -> a.setSettingText("edgeNote", "since", "a test edit"));
        settle(a);
        check(characters(was).isEmpty() && characters(is).size() == 1, "an edit does not bring the old name back: " + names(characters(was)) + names(characters(is)));
        CharacterDoc d = CharacterStore.read(app, characters(is).get(0).path);
        check(is.equals(d.name) && "since".equals(note(characters(is).get(0).path)), "the file has the new name and the edit: " + d.name);
        ui(() -> a.characterAction(characters(is).get(0), "rename", is));
        settle(a);
        check(characters(is).size() == 1 && characters(is).get(0).name.equals(is), "the same name again changes nothing: " + names(characters(is)));
    }

    private void menuRenameShelf(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String was = fresh("Shelf"), is = fresh("Moved");
        String path = shelf(was);
        String uid = CharacterStore.read(app, path).json.optString("uid");
        ui(() -> a.characterAction(entry(path), "rename", is));
        settle(a);
        check(characters(was).isEmpty() && characters(is).size() == 1, "one card, under the new name: " + names(characters(was)) + names(characters(is)));
        CharacterDoc old = CharacterStore.read(app, path);
        check(old != null && uid.equals(old.json.optString("uid")), "who kept its old place (a Studio project, the lobby) still finds it");
    }

    private void topBarRename(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String was = fresh("Pat"), is = fresh("Sam");
        String path = shelf(was);
        stage(a, CharacterStore.read(app, path), path, false);
        ui(() -> ((RoomEdit) peek(a, "edit")).apply("Rename the character", d -> {      // (what the top bar's name box does)
            d.json.put("name", is);
            d.json.getJSONObject("root").put("name", is);
        }));
        settle(a);
        check(characters(was).isEmpty() && characters(is).size() == 1, "its file follows its name: " + names(characters(was)) + names(characters(is)));
        check(characters(is).get(0).path.equals(get(a, "characterPath")), "the room knows where it is: " + get(a, "characterPath"));
        ui(() -> peek(a, "edit").getClass().getMethod("undo").invoke(peek(a, "edit")));
        settle(a);
        check(characters(was).size() == 1 && characters(is).isEmpty(), "Undo gives both their old name: " + names(characters(was)) + names(characters(is)));
    }

    private void sceneRename(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String was = fresh("Meadow"), is = fresh("Park");
        SceneRoom scenes = (SceneRoom) get(a, "sceneRoom");
        String old = scene(a, was);
        ui(() -> {
            scenes.scene().rename(is);
            call(scenes, "edited");
        });
        settle(a);
        check(scenes(was).isEmpty() && scenes(is).size() == 1, "its file follows its name: " + scenes(was) + scenes(is));
        check(!scenes(is).isEmpty() && scenes(is).get(0).equals(scenes.pathNow()), "the open scene knows where it is: " + scenes.pathNow());
        check(SceneStore.read(app, old) != null, "its old place still leads to it");
    }

    @SuppressWarnings("unchecked")
    private void picturesStayInTheirScene(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String second = fresh("Second");
        SceneRoom scenes = (SceneRoom) get(a, "sceneRoom");
        String first = scene(a, fresh("Pictures"));
        ui(() -> {                                                                // as the picker's answer puts one in
            ((Map<String, String>) peek(scenes, "pictureData")).put("iEDGE", "data:image/png;base64,iVBORw0KGgo=");
            scenes.scene().addPictures("obj", java.util.Collections.singletonList("iEDGE"), 100, null, 0.5);
            call(scenes, "edited");
        });
        settle(a);
        SceneFile.Parsed p = SceneStore.read(app, first);
        check(p != null && p.pictures.containsKey("iEDGE"), "a picture put in a scene is in its file");
        p = SceneStore.read(app, scene(a, second));
        check(p != null && !p.pictures.containsKey("iEDGE"), "the next scene's file does not carry it");
        p = SceneStore.read(app, first);
        check(p != null && p.pictures.containsKey("iEDGE"), "the first one's still does");
    }

    /** A number that runs out of memory when it is written, once armed. */
    private static final class Heavy extends Number {
        static volatile boolean armed;

        @Override
        public double doubleValue() {
            if (armed) throw new OutOfMemoryError("test");
            return 1;
        }

        @Override
        public int intValue() {
            return (int) doubleValue();
        }

        @Override
        public long longValue() {
            return (long) doubleValue();
        }

        @Override
        public float floatValue() {
            return (float) doubleValue();
        }
    }

    private void noMemory() throws Exception {
        CharacterDoc d = character(fresh("Huge"));
        d.json.put("edgeHeavy", new Heavy());
        Scene s = Scene.blank("edgeheavy", fresh("Huge scene"), "meadow");
        s.doc.put("edgeHeavy", new Heavy());
        boolean one, two;
        Heavy.armed = true;
        try {
            one = survives(() -> CharacterStore.save(app, d, null));
            two = survives(() -> SceneStore.save(app, s, new HashMap<>(), null, new HashMap<>(), new HashMap<>(), null));
        } finally {
            Heavy.armed = false;
        }
        check(one, "a character too big to save is a save that did not work, not a crash");
        check(two, "and so is a scene");
    }

    private static boolean survives(Act act) throws Exception {
        try {
            act.run();
            return true;
        } catch (OutOfMemoryError e) {
            return false;
        }
    }

    private void micRefused(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        Field f = AvatarRoomActivity.class.getDeclaredField("REQ_MIC");
        f.setAccessible(true);
        final int code = f.getInt(null);
        ui(() -> a.onRequestPermissionsResult(code, new String[]{android.Manifest.permission.RECORD_AUDIO}, new int[]{android.content.pm.PackageManager.PERMISSION_DENIED}));
        boolean asks = a.shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO);
        String words = "Joy Creator may not use the microphone";
        boolean said = asks ? banner(a, "11-refused", 4000, words) : banner(a, "11-refused", 4000, words, "Open settings");
        boolean bare = !said && banner(a, "11-refused-bare", 0, words);               // (the words without the button)
        long t = android.os.SystemClock.uptimeMillis();
        Emu.find("words that are nowhere", 0);
        log.append("one walk of the room through accessibility: ").append(android.os.SystemClock.uptimeMillis() - t).append(" ms\n");
        check(said || bare, "a refused microphone says so");
        check(said, "with the way to the app's settings when Android will not ask again (will ask: " + asks + ")");
    }

    private void cameBack(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String name = fresh("Back");
        String path = shelf(name);
        stage(a, CharacterStore.read(app, path), path, false);
        ui(() -> {
            call(a, "selectStage", 1);
            set(a, "bodyFor", "edgeSet");
            set(a, "bodyView", "left");
            set(a, "scenePicKind", "front");
        });
        AvatarRoomActivity b = again(sc, a);
        check(path.equals(get(b, "characterPath")) && name.equals(((CharacterDoc) get(b, "character")).name), "the character is back: " + ((CharacterDoc) get(b, "character")).name);
        check(Integer.valueOf(1).equals(get(b, "stageIndex")), "on the same stage: " + get(b, "stageIndex"));
        check("edgeSet".equals(get(b, "bodyFor")) && "left".equals(get(b, "bodyView")) && "front".equals(get(b, "scenePicKind")), "and the picture being picked still knows what it is for");
        ui(() -> b.setSettingText("edgeNote", "back", "a test edit"));
        settle(b);
        check(characters(name).size() == 1 && "back".equals(note(path)), "an edit goes to its own file: " + names(characters(name)));
    }

    private void cameBackToAScene(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String path = scene(a, fresh("Kept"));
        ui(() -> call(a, "selectStage", 1));
        AvatarRoomActivity b = again(sc, a);
        SceneRoom now = (SceneRoom) get(b, "sceneRoom");
        check(path != null && path.equals(now.pathNow()) && now.isOpen(), "the scene is open again: " + now.pathNow());
        check(Integer.valueOf(1).equals(get(b, "stageIndex")), "on the same stage: " + get(b, "stageIndex"));
    }

    private void cameBackToANewScene(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        String name = fresh("Young");
        CountDownLatch busy = busyFolder();
        AvatarRoomActivity b;
        try {
            ui(() -> ((SceneRoom) peek(a, "sceneRoom")).create("meadow", name));
            sc.recreate();                                                        // its first save still waits for its turn
        } finally {
            busy.countDown();
        }
        b = back(sc, a);
        SceneRoom now = (SceneRoom) get(b, "sceneRoom");
        check(now.isOpen() && name.equals(now.scene().name()), "the scene is open again: " + (now.isOpen() ? now.scene().name() : "none"));
        settle(b);
        check(scenes(name).size() == 1, "in one file: " + scenes(name));
    }

    private void sceneSavedOnLeaving(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        SceneRoom scenes = (SceneRoom) get(a, "sceneRoom");
        String path = scene(a, fresh("Leaving"));
        int had = SceneStore.read(app, path).scene.items().length();
        ui(() -> {                                                                // a change, and the room is left at once; then the app is gone (nothing waits any more)
            scenes.scene().addCast("Extra", null, "pip");
            call(scenes, "edited");
            Emu.ins().callActivityOnPause(a);
            ((Handler) peek(scenes, "main")).removeCallbacks((Runnable) peek(scenes, "saveLater"));
        });
        io(() -> {                                                                // (leaving asked for the save there and then, or nobody did: what waits on the folder's thread is done now)
        });
        int has = SceneStore.read(app, path).scene.items().length();
        ui(() -> Emu.ins().callActivityOnResume(a));
        check(has == had + 1, "the change is in the scene's file (" + had + " things, then " + has + ")");
    }

    // ── the room, its people and its files ──

    /** A character on the stage as the Menu's cards and doors put one there. */
    private void stage(AvatarRoomActivity a, CharacterDoc d, String path, boolean unsaved) throws Exception {
        ui(() -> {
            Method m = AvatarRoomActivity.class.getDeclaredMethod("adopt", CharacterDoc.class, String.class, boolean.class);
            m.setAccessible(true);
            m.invoke(a, d, path, unsaved);
            call(a, "showCharacter");
        });
        Emu.sleep(600);
    }

    private CharacterDoc character(String name) throws Exception {
        JSONObject j = CharacterAssets.load(app, CharacterAssets.TOPPS).json;
        j.put("uid", UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        j.put("name", name);
        j.remove("demo");
        return CharacterDoc.parse(j.toString());
    }

    /** One of the person's characters, in the folder. Returns its path. */
    private String shelf(String name) throws Exception {
        String[] path = {null};
        io(() -> path[0] = CharacterStore.save(app, character(name), null));
        check(path[0] != null, name + " could not be put in the folder");
        return path[0];
    }

    /** A scene with two of the person's characters in it, named by uid (none carried), open in the room; {@code ids} gets their places in it. */
    private SceneRoom sceneWith(AvatarRoomActivity a, String[] ids, String one, String two) throws Exception {
        Scene s = Scene.blank("edge" + Long.toString(System.nanoTime(), 36), fresh("Cast"), "meadow");
        ids[0] = s.addCast(one, CharacterStore.read(app, shelf(one)).json.optString("uid"), null).optString("id");
        ids[1] = s.addCast(two, CharacterStore.read(app, shelf(two)).json.optString("uid"), null).optString("id");
        String[] path = {null};
        io(() -> path[0] = SceneStore.save(app, s, new HashMap<>(), null, new LinkedHashMap<>(), new HashMap<>(), null));
        SceneRoom scenes = (SceneRoom) get(a, "sceneRoom");
        ui(() -> scenes.open(path[0]));
        for (int i = 0; i < 40 && ((Map<?, ?>) get(scenes, "docs")).size() < 2; i++) Emu.sleep(500);
        check(((Map<?, ?>) get(scenes, "docs")).size() == 2, "both characters came into the scene");
        Emu.sleep(500);
        return scenes;
    }

    private void take(SceneRoom scenes, String id) throws Exception {
        ui(() -> {
            Method m = SceneRoom.class.getDeclaredMethod("setHand", String.class);
            m.setAccessible(true);
            m.invoke(scenes, id);
        });
        check(id.equals(scenes.hand()), "taken in hand");
    }

    private View wizard(AvatarRoomActivity a) throws Exception {
        Bitmap b = Bitmap.createBitmap(300, 480, Bitmap.Config.ARGB_8888);
        new Canvas(b).drawOval(40, 20, 260, 460, new Paint());
        ui(() -> {
            Method m = AvatarRoomActivity.class.getDeclaredMethod("openPinWizard", Bitmap.class);
            m.setAccessible(true);
            m.invoke(a, b);
        });
        Emu.sleep(1500);
        View w = (View) get(a, "doorView");
        check(w != null && w.isAttachedToWindow(), "the wizard is open");
        return w;
    }

    /** The room closed by Android and made again from what it saved. */
    private AvatarRoomActivity again(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        sc.recreate();
        return back(sc, a);
    }

    /** The room that came after {@code a}, once what it had is back in it. */
    private AvatarRoomActivity back(ActivityScenario<AvatarRoomActivity> sc, AvatarRoomActivity a) throws Exception {
        AvatarRoomActivity[] b = {null};
        sc.onActivity(x -> b[0] = x);
        check(b[0] != null && b[0] != a, "the room was made again");
        Emu.sleep(1000);
        if (has(b[0], "comingBack")) until(() -> get(b[0], "comingBack") == null, 60_000);
        else Emu.sleep(9000);
        Emu.sleep(500);
        return b[0];
    }

    /** A new scene in the room, once it is in its file. Returns the file. */
    private String scene(AvatarRoomActivity a, String name) throws Exception {
        SceneRoom scenes = (SceneRoom) get(a, "sceneRoom");
        ui(() -> scenes.create("meadow", name));
        check(until(() -> scenes.pathNow() != null, 60_000), "the new scene gets its file");
        settle(a);
        return scenes.pathNow();
    }

    /** Waits until the room has nothing left to save by itself and the folder's thread has done all it was asked (at most 40 s; the checks then say what is wrong). */
    private void settle(AvatarRoomActivity a) throws Exception {
        Object scenes = get(a, "sceneRoom");
        boolean tells = has(scenes, "waiting");                                    // (the code before the fixes does not say whether a scene waits)
        Emu.sleep(tells ? 500 : 2500);
        until(() -> {
            io(() -> {
            });
            return Boolean.FALSE.equals(get(a, "unsaved")) && !(tells && Boolean.TRUE.equals(get(scenes, "waiting")));
        }, 40_000);
        for (int i = 0; i < 2; i++) {                                             // (a save's answer comes to the main thread, and may ask for one more thing)
            io(() -> {
            });
            ui(() -> {
            });
        }
    }

    private static boolean until(Probe p, long ms) throws Exception {
        long end = android.os.SystemClock.uptimeMillis() + ms;
        while (true) {
            if (p.yes()) return true;
            if (android.os.SystemClock.uptimeMillis() > end) return false;
            Emu.sleep(250);
        }
    }

    /**
     * True once the room's banner stands on the screen with all of these words in it: attached, shown, faded in, inside the window. Read
     * from the views themselves: a walk of the whole room through accessibility can outlast a banner (3.5 s) on the emulator; row 11 logs how long one takes.
     */
    private boolean banner(AvatarRoomActivity a, String shot, long ms, String... words) throws Exception {
        boolean seen = until(() -> {
            boolean[] on = {false};
            ui(() -> {
                View b = a.findViewById(com.fadcam.R.id.dialogkit_banner);
                if (!(b instanceof ViewGroup) || ((ViewGroup) b).getChildCount() == 0 || ((ViewGroup) b).getChildAt(0).getAlpha() < 0.9f) return;
                for (String w : words) if (!says(b, w)) return;
                on[0] = true;
            });
            return on[0];
        }, ms);
        Emu.save(Emu.screen(), new File(out, shot + (seen ? ".png" : "-missing.png")));
        return seen;
    }

    private static boolean says(View v, String words) {
        if (v instanceof TextView && ((TextView) v).getText().toString().contains(words)) return v.isShown() && v.getGlobalVisibleRect(new Rect());
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (says(((ViewGroup) v).getChildAt(i), words)) return true;
        return false;
    }

    private static boolean has(Object o, String field) {
        try {
            o.getClass().getDeclaredField(field);
            return true;
        } catch (NoSuchFieldException e) {
            return false;
        }
    }

    private CountDownLatch busyFolder() {
        CountDownLatch busy = new CountDownLatch(1);
        JoyFolderHome.io().execute(() -> {
            try {
                busy.await();
            } catch (InterruptedException ignored) {
            }
        });
        return busy;
    }

    private String fresh(String word) {
        return word + " " + Long.toString(System.nanoTime() / 1000 % 100000000L, 36);
    }

    /** The cards whose name starts with this one (a second copy is "... 2"). */
    private List<CharacterStore.Entry> characters(String name) throws Exception {
        List<CharacterStore.Entry> out = new ArrayList<>();
        io(() -> {
            for (CharacterStore.Entry e : CharacterStore.list(app)) if (e.name.startsWith(name)) out.add(e);
        });
        return out;
    }

    private CharacterStore.Entry entry(String path) throws Exception {
        for (CharacterStore.Entry e : CharacterStore.list(app)) if (e.path.equals(path)) return e;
        throw new AssertionError("no card for " + path);
    }

    private List<String> scenes(String name) throws Exception {
        List<String> out = new ArrayList<>();
        io(() -> {
            for (SceneStore.Entry e : SceneStore.list(app)) if (e.name.startsWith(name)) out.add(e.path);
        });
        return out;
    }

    private static String names(List<CharacterStore.Entry> l) {
        Set<String> s = new HashSet<>();
        for (CharacterStore.Entry e : l) s.add(e.name);
        return s.toString();
    }

    private String note(String path) throws Exception {
        String[] v = {null};
        io(() -> {
            CharacterDoc d = CharacterStore.read(app, path);
            JSONObject st = d == null ? null : d.json.optJSONObject("settings");
            v[0] = st == null ? null : st.optString("edgeNote", null);
        });
        return v[0];
    }

    // ── one line per check ──

    private void room(String what, Body body) {
        row(what, () -> {
            try (ActivityScenario<AvatarRoomActivity> sc = ActivityScenario.launch(AvatarRoomActivity.class)) {
                AvatarRoomActivity[] a = {null};
                sc.onActivity(x -> a[0] = x);
                Emu.sleep(3500);
                body.run(sc, a[0]);
            }
        });
    }

    private void row(String what, Act act) {
        count++;
        String line;
        try {
            act.run();
            line = "PASS edge " + what;
        } catch (Throwable t) {
            Throwable e = t;
            while (e.getCause() != null && !(e instanceof AssertionError)) e = e.getCause();
            line = "FAIL edge " + what + ": " + (e instanceof AssertionError ? e.getMessage() : e.toString());
            failed.add(what);
            Log.w(Emu.TAG, line, t);
        }
        JoyFolderHome.debugAway = false;
        Log.i(Emu.TAG, line);
        log.append(line).append('\n');
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    // ── on the room's own threads ──

    private static void ui(Act act) throws Exception {
        Throwable[] bad = {null};
        Emu.ins().runOnMainSync(() -> {
            try {
                act.run();
            } catch (Throwable t) {
                bad[0] = t;
            }
        });
        if (bad[0] != null) throw new Exception(bad[0]);
    }

    /** On the folder's thread, after everything that waits there. */
    private static void io(Act act) throws Exception {
        Throwable[] bad = {null};
        JoyFolderHome.io().submit(() -> {
            try {
                act.run();
            } catch (Throwable t) {
                bad[0] = t;
            }
        }).get(90, java.util.concurrent.TimeUnit.SECONDS);
        if (bad[0] != null) throw new Exception(bad[0]);
    }

    private static Object peek(Object o, String name) throws Exception {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(o);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object get(Object o, String name) throws Exception {
        Object[] v = {null};
        ui(() -> v[0] = peek(o, name));
        return v[0];
    }

    private static void set(Activity o, String name, Object value) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(o, value);
    }

    private static void call(Object o, String name) throws Exception {
        Method m = o.getClass().getDeclaredMethod(name);
        m.setAccessible(true);
        m.invoke(o);
    }

    private static void call(Object o, String name, int arg) throws Exception {
        Method m = o.getClass().getDeclaredMethod(name, int.class);
        m.setAccessible(true);
        m.invoke(o, arg);
    }
}
