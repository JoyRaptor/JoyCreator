package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.os.SystemClock;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.scene.Scene;
import cc.joycreator.avatar.ui.SceneRoom;
import cc.joycreator.avatar.ui.SceneStore;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Callable;

/**
 * Joybot in Avatar Studio beyond posing (R-AV1 to R-AV4): each thing done by his own tool, seen in the character or the scene, its name
 * on the room's Undo, and a finger on that Undo puts everything back. No AI is asked, no microphone or camera is used.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotAvatarMoreTest extends JoybotRoomChecks {
    private AvatarRoomActivity room;
    private ProjectStorage storage;
    private final Set<String> before = new HashSet<>();

    @After
    public void noProjects() {
        if (storage == null) return;
        for (ProjectStorage.ProjectSummary p : storage.listProjects()) if (!before.contains(p.id)) storage.delete(p.id);
    }

    private static JSONObject with(Object... pairs) throws Exception {
        JSONObject o = new JSONObject();
        for (int i = 0; i < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]);
        return o;
    }

    private JSONObject doc() throws Exception { return ((CharacterDoc) get(room, "character")).json; }

    private Scene scene() throws Exception { return ((SceneRoom) get(room, "sceneRoom")).scene(); }

    /** The character, and the scene when one is open, in full. */
    private String all() throws Exception { return ui(() -> doc().toString() + (scene() == null ? "" : scene().doc.toString())); }

    private JSONObject part(String name) throws Exception {
        CharacterDoc.Node[] n = {null};
        ((CharacterDoc) get(room, "character")).walk((x, depth, p) -> { if (n[0] == null && (name.equals(x.name) || name.equals(x.id))) n[0] = x; });
        return n[0] == null ? null : n[0].json;
    }

    /** What the room's Undo says it would take back. */
    private String undoSays() throws Exception { return ui(() -> String.valueOf(((View) get(room, "undoButton")).getContentDescription())); }

    private void finger(View v) throws Exception {
        until(20_000, () -> room.hasWindowFocus());
        int[] at = new int[2];
        ui(() -> { v.getLocationOnScreen(at); return null; });
        long t = SystemClock.uptimeMillis();
        Emu.touch(t, t, android.view.MotionEvent.ACTION_DOWN, at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f);
        Emu.sleep(60);
        Emu.touch(t, SystemClock.uptimeMillis(), android.view.MotionEvent.ACTION_UP, at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f);
        Emu.sleep(500);
    }

    /** Done by him, true then, its name on Undo; a finger there and all is as before. */
    private void there(String tool, String undo, Callable<Boolean> so, Object... args) throws Exception {
        String was = all();
        String r = he(tool, with(args));
        check(!r.startsWith("Error") && ui(so), tool + " " + with(args) + " is done (" + r + ")");
        if (r.startsWith("Error")) return;
        check(!all().equals(was), "it is in the file");
        String says = undoSays();
        check(says.toLowerCase(java.util.Locale.ROOT).contains(undo.toLowerCase(java.util.Locale.ROOT)), "Undo names it: " + undo + " (" + says + ")");
        finger((View) get(room, "undoButton"));
        until(8000, () -> {
            try { return all().equals(was); } catch (Exception e) { return false; }
        });
        check(all().equals(was), "a finger on Undo: as before (" + apart(was, all()) + ")");
    }

    private static String apart(String a, String b) {
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) i++;
        return i == a.length() && i == b.length() ? "" : "at " + i + ": " + a.substring(Math.max(0, i - 60), Math.min(a.length(), i + 60)) + " / " + b.substring(Math.max(0, i - 60), Math.min(b.length(), i + 60));
    }

    private String not(String tool, String because, Object... args) throws Exception {
        String was = all(), r = he(tool, with(args));
        check(r.startsWith("Error") && r.contains(because) && all().equals(was), tool + " " + with(args) + " is refused, nothing changed (" + r + ")");
        return r;
    }

    private void start(String dir) throws Exception {
        out = Emu.dir(dir);
        AiService.standIn("");
        AppUndo.takeWaiting();
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        half();
        storage = new ProjectStorage(app);
        for (ProjectStorage.ProjectSummary p : storage.listProjects()) before.add(p.id);
        room = open(AvatarRoomActivity.class, new Intent());
        until(60_000, () -> {
            try { return get(room, "character") != null; } catch (Exception e) { return false; }
        });
        he("avatar_open", with("name", "built-in Topps"));
        Emu.sleep(3000);
        Emu.closeFirstRunDoor(room);
    }

    @Test
    public void aCharacter() throws Exception {
        start("joybot-avatar");
        step("a part's card", () -> {
            for (String stage : new String[]{"set up", "arrange", "motion", "perform"}) {
                String r = he("avatar_card", with("part", "Tail", "stage", stage));
                check(!r.startsWith("Error") && r.length() > 60, "he reads the card on " + stage);
            }
            check(!he("avatar_stage", with("stage", "arrange")).startsWith("Error"), "arrange");
            Emu.closeFirstRunDoor(room);
            // Every slider of a part, by its own name: moved one step off, there, and back.
            int moved = 0;
            for (String stage : new String[]{"arrange", "motion"}) {
                String r = he("avatar_card", with("part", "Tail", "stage", stage));
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:^|[:;\\n]) ?([^:;\\n]+?) (-?[0-9.]+) \\((-?[0-9.]+) to (-?[0-9.]+)").matcher(r);
                while (m.find() && moved < 8) {
                    double v = Double.parseDouble(m.group(2)), lo = Double.parseDouble(m.group(3)), hi = Double.parseDouble(m.group(4)), to = v < (lo + hi) / 2 ? hi : lo;
                    String was = all(), said = he("avatar_control", with("control", m.group(1), "value", String.valueOf(to), "part", "Tail", "stage", stage));
                    if (said.startsWith("Error: More than one")) continue;
                    boolean done = said.startsWith("Done") && !all().equals(was);
                    check(done, "“" + m.group(1) + "” goes to " + to + " (" + said + ")");
                    if (!done) continue;
                    check(undoSays().length() > 6, "its step has a name (" + undoSays() + ")");
                    finger((View) get(room, "undoButton"));
                    check(all().equals(was), "and back (" + apart(was, all()) + ")");
                    moved++;
                }
            }
            check(moved >= 3, "several sliders were tried (" + moved + ")");
            not("avatar_control", "has no", "control", "warp drive", "value", "3");
            shot("card");
        });
        step("a part's name, kind and end", () -> {
            there("avatar_part_edit", "", () -> part("TEST tail") != null, "do", "rename", "part", "Tail", "to", "TEST tail");
            there("avatar_part_edit", "", () -> "prop".equals(part("Tail").optString("role")) || part("Tail").optString("role").isEmpty(), "do", "kind", "part", "Tail", "to", "Something else");
            not("avatar_part_edit", "A part can be", "do", "kind", "part", "Tail", "to", "wheel");
            not("avatar_part_edit", "Remove Tail from the character?", "do", "remove", "part", "Tail", "sure", true);
            there("avatar_part_edit", "Tail", () -> part("Tail") == null, "do", "remove", "part", "Tail", "sure", true);
        });
        step("stances", () -> {
            int had = doc().getJSONArray("poses").length();
            there("avatar_stance", "", () -> doc().getJSONArray("poses").length() == had + 1 && doc().getJSONArray("poses").toString().contains("TEST sit"), "do", "make", "kind", "Sitting", "name", "TEST sit");
            there("avatar_stance", "", () -> doc().getJSONArray("poses").toString().contains("TEST crawl"), "do", "rename", "name", "All fours", "to", "TEST crawl");
            there("avatar_stance", "", () -> doc().getJSONArray("poses").length() == had + 1, "do", "copy", "name", "All fours");
            not("avatar_stance", "Remove the stance All fours?", "do", "remove", "name", "All fours", "sure", true);
            there("avatar_stance", "", () -> doc().getJSONArray("poses").length() == had - 1, "do", "remove", "name", "All fours", "sure", true);
            he("avatar_stance", with("do", "show", "name", "standing"));
        });
        step("colour sets", () -> {
            there("avatar_colours", "", () -> doc().getJSONArray("palettes").toString().contains("TEST blue"), "do", "make", "name", "TEST blue", "changes", new JSONArray().put("#30A030 to #3050C0"));
            there("avatar_colours", "", () -> doc().getJSONArray("palettes").toString().contains("TEST pink"), "do", "rename", "name", "Coral", "to", "TEST pink");
            not("avatar_colours", "Remove the colour set Coral?", "do", "remove", "name", "Coral");
            there("avatar_colours", "", () -> !doc().optJSONArray("palettes").toString().contains("Coral"), "do", "remove", "name", "Coral", "sure", true);
        });
        step("looks", () -> {
            there("avatar_look", "", () -> cc.joycreator.avatar.file.Looks.named(doc(), "TEST party"), "do", "save", "name", "TEST party");
            he("avatar_look", with("do", "save", "name", "TEST party"));
            String bare = all();
            he("avatar_layer_visible", with("layer", "Tail", "shown", false));
            check(!all().equals(bare), "the tail is hidden");
            there("avatar_look", "", () -> !part("Tail").optBoolean("hidden"), "do", "wear", "name", "TEST party");
            there("avatar_look", "", () -> cc.joycreator.avatar.file.Looks.named(doc(), "TEST feast"), "do", "rename", "name", "TEST party", "to", "TEST feast");
            not("avatar_look", "Remove the look TEST party?", "do", "remove", "name", "TEST party", "sure", true);
            there("avatar_look", "", () -> !cc.joycreator.avatar.file.Looks.named(doc(), "TEST party"), "do", "remove", "name", "TEST party", "sure", true);
        });
        step("a take", () -> {
            AIChatState.liveAsk = "make it wave";
            not("avatar_take", "Only you", "do", "record");
            AIChatState.liveAsk = "record it waving";
            String r = he("avatar_take", with("do", "record"));
            check(r.startsWith("Recording"), "asked in their own words, it records (" + r + ")");
            AIChatState.liveAsk = "";
            he("avatar_pose", with("pose", "Wave"));
            Emu.sleep(4000);
            String was = all();
            r = he("avatar_take", with("do", "stop"));
            check(r.startsWith("Kept the take") && !all().equals(was), "stopped and kept (" + r + ")");
            r = he("avatar_take", with("do", "play"));
            check(r.startsWith("Playing"), "played (" + r + ")");
            he("avatar_take", with("do", "stop"));
            not("avatar_take", "Clear the take?", "do", "clear", "sure", true);
            there("avatar_take", "", () -> !String.valueOf(call(get(get(room, "inputs"), "recorder"), "take")).contains("Take@"), "do", "clear", "sure", true);
            shot("take");
        });
        step("to Studio", () -> {
            String r = he("avatar_to_studio", with("project", "new"));
            FaditorProject p = made();
            check(!r.startsWith("Error") && p != null && p.getTimeline().getSpriteOverlays().size() == 1 && p.getTimeline().getClipCount() == 1, "a new project with the character on a black clip (" + r + ")");
            if (p == null) return;
            check(p.getTimeline().getSpriteOverlays().get(0).getCharacterRef() != null, "it is a character there, not a picture");
            press("AVATAR", "Undo Joybot's character “Topps” in “" + p.getName() + "”");
            check(made() == null, "and gone after his Undo");
            r = he("avatar_to_studio", with("project", "no such film"));
            check(r.startsWith("Error") && r.contains("no project called"), "a project that isn't there (" + r + ")");
        });
        end();
    }

    private FaditorProject made() {
        for (ProjectStorage.ProjectSummary p : storage.listProjects()) if (!before.contains(p.id)) return storage.load(p.id);
        return null;
    }

    private JSONObject cast(String name) throws Exception {
        for (JSONObject o : scene().cast()) if (name.equals(o.optString("name"))) return o;
        return null;
    }

    @Test
    public void aScene() throws Exception {
        start("joybot-avatar-scene");
        step("make one, and take it back", () -> {
            String r = he("avatar_scene_open", with("do", "make", "name", "TEST yard", "set", "meadow"));
            check(scene() != null && "TEST yard".equals(scene().name()) && scene().cast().size() == 1, "made, and Topps walked in (" + r + ")");
            Emu.sleep(4000);
            press("AVATAR", "Undo Joybot's scene “TEST yard”");
            until(20_000, () -> {
                try { return ui(this::scene) == null; } catch (Exception e) { return false; }
            });
            check(scene() == null && files().isEmpty(), "taken back: closed, and not in the folder (" + files() + ")");
        });
        step("in a scene", () -> {
            he("avatar_scene_open", with("do", "make", "name", "TEST hill", "set", "meadow"));
            AppUndo.takeWaiting();
            Emu.sleep(3000);
            he("avatar_stage", with("stage", "arrange"));
            Emu.closeFirstRunDoor(room);
            there("avatar_scene_cast", "Add a character", () -> scene().cast().size() == 2 && cast("Pip") != null, "do", "bring", "who", "Pip");
            not("avatar_scene_cast", "No character called", "do", "bring", "who", "Nobody Atall");
            he("avatar_scene_cast", with("do", "bring", "who", "Pip"));
            Emu.sleep(3000);
            there("avatar_scene_place", "Pip", () -> cast("Pip").optDouble("s") == 0.5 && cast("Pip").optBoolean("flip"), "who", "Pip", "size", 50, "across", 80, "back", 40, "flip", true);
            there("avatar_scene_place", "", () -> cast("TEST pal") != null, "who", "Pip", "name", "TEST pal");
            there("avatar_scene_cast", "", () -> scene().cast().size() == 3, "do", "another", "who", "Pip");
            there("avatar_scene_cast", "Remove Pip", () -> cast("Pip") == null, "do", "remove", "who", "Pip");
            there("avatar_scene_look", "Change the scene", () -> "night".equals(scene().made().optString("made")) && scene().doc.optDouble("wind") == 0.9 && "TEST night".equals(scene().name()),
                    "set", "night", "wind", 90, "haze", 20, "name", "TEST night");
            not("avatar_scene_look", "The sets are", "set", "volcano");
            String r = he("avatar_scenes", with());
            check(r.contains("TEST hill") && r.contains("Pip") && r.contains("Shots: "), "he reads who is in it (" + r + ")");
            there("avatar_scene_shot", "", () -> scene().shots().length() == 1, "do", "keep");
            r = he("avatar_scene_shot", with("do", "go", "shot", "Close on Pip"));
            check(!r.startsWith("Error"), "the camera goes close (" + r + ")");
            r = he("avatar_control", with("control", "wind", "value", "10"));
            check(r.startsWith("Done") || r.startsWith("Error: This card has no"), "or by the scene's own card (" + r + ")");
            shot("scene");
        });
        step("with someone in hand on Perform", () -> {
            he("avatar_scene_cast", with("do", "choose", "who", "Topps"));
            he("avatar_stage", with("stage", "perform"));
            Emu.sleep(2500);
            String was = ui(() -> scene().doc.toString());
            String r = he("avatar_scene_place", with("who", "Pip", "size", 70));
            check(!r.startsWith("Error") && !ui(() -> scene().doc.toString()).equals(was), "he sizes Pip (" + r + ")");
            r = he("avatar_undo", with());
            check(ui(() -> scene().doc.toString()).equals(was), "his own “undo that” takes back the scene's step, not Topps's (" + r + ")");
        });
        step("to Studio", () -> {
            String r = he("avatar_to_studio", with("project", "new"));
            FaditorProject p = made();
            int cast = 0;
            if (p != null) for (SpriteOverlayItem i : p.getTimeline().getSpriteOverlays()) if (i.getCharacterRef() != null) cast++;
            check(!r.startsWith("Error") && cast == 2 && p.getTimeline().getSpriteOverlays().size() == 3, "both characters and the set, each on its own layer (" + r + ", " + cast + ")");
            if (p != null) {
                press("AVATAR", "Undo Joybot's scene “TEST hill” in “" + p.getName() + "”");
                check(made() == null, "and gone after his Undo");
            }
        });
        step("close and open", () -> {
            he("avatar_scene_open", with("do", "close"));
            check(scene() == null, "closed");
            Emu.sleep(5000);
            String r = he("avatar_scene_open", with("do", "open", "name", "TEST hill"));
            check(scene() != null && scene().cast().size() == 2, "and opened by name with both in it (" + r + ")");
            r = he("avatar_scene_open", with("do", "open", "name", "TEST nowhere"));
            check(r.startsWith("Error") && r.contains("TEST hill"), "one that isn't there: he names those there are (" + r + ")");
        });
        end();
    }

    private String files() throws Exception {
        StringBuilder b = new StringBuilder();
        folderDone();
        for (SceneStore.Entry e : SceneStore.list(app)) b.append(e.name).append(' ');
        return b.toString().trim();
    }

    private void end() {
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals(log.toString(), 0, fails);
    }
}
