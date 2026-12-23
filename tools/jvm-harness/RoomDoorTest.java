import cc.joycreator.avatar.RoomDoor;
import cc.joycreator.avatar.file.ClassicCharacter;
import cc.joycreator.avatar.file.FormatCheck;
import cc.joycreator.avatar.file.LooseCharacter;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Cloud job 23 (owner 12-03): every door opens the new Avatar Studio room, with the character it was asked for, and the
 * classic room's characters open there too. Pure Java plus the org.json stand-in.
 */
public class RoomDoorTest {
    static int fails;

    static void ok(boolean c, String what, String why) {
        System.out.println((c ? "ok   " : "FAIL ") + what + (c || why == null ? "" : "  (" + why + ")"));
        if (!c) fails++;
    }

    static RoomDoor door(String... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return RoomDoor.read(m::get);
    }

    static String src(String p) throws Exception {
        return new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8);
    }

    public static void main(String[] a) throws Exception {
        // 1. the intent → character mapping
        RoomDoor d = door();
        ok(d.kind == RoomDoor.Kind.TOPPS && d.classicKey() == null, "no extra: Topps", d.kind + "");
        d = door(RoomDoor.EXTRA_CHARACTER_PATH, "Characters/Rex.character.json", RoomDoor.EXTRA_LIBRARY_DIR, "x.avatar");
        ok(d.kind == RoomDoor.Kind.FOLDER && d.where.equals("Characters/Rex.character.json"), "a folder file wins over the rest", d.kind + "");
        d = door(RoomDoor.EXTRA_LIBRARY_DIR, "Bob-1a2b.avatar");
        ok(d.kind == RoomDoor.Kind.CLASSIC_LIBRARY && "library:Bob-1a2b.avatar".equals(d.classicKey()), "a classic library character", d.kind + " " + d.classicKey());
        d = door(RoomDoor.EXTRA_LIBRARY_DIR, "../../shared_prefs");
        ok(d.kind == RoomDoor.Kind.TOPPS, "a library name that climbs out of the library is refused", d.kind + "");
        d = door(RoomDoor.EXTRA_PROJECT_ID, "p1", RoomDoor.EXTRA_RIG_ID, "r9");
        ok(d.kind == RoomDoor.Kind.CLASSIC_PROJECT && d.where.equals("p1") && d.rig.equals("r9") && "project:p1/r9".equals(d.classicKey()),
                "a classic character inside a project", d.kind + " " + d.classicKey());
        d = door(RoomDoor.EXTRA_PROJECT_ID, "p1");
        ok(d.kind == RoomDoor.Kind.TOPPS, "a project without a character: the room as usual (Joybot, the Studio's 'new')", d.kind + "");
        d = door(RoomDoor.EXTRA_CHARACTER_PATH, "  ", RoomDoor.EXTRA_PROJECT_ID, "", RoomDoor.EXTRA_RIG_ID, "r");
        ok(d.kind == RoomDoor.Kind.TOPPS, "blank extras count as absent", d.kind + "");
        // parity audit item 2 (12-05): the lobby's Avatar door opened a scene with Android's "Open with" picker and New opened Topps
        d = door(RoomDoor.EXTRA_SCENE_PATH, "Scenes/New scene 1.scene.json");
        ok(d.kind == RoomDoor.Kind.SCENE && d.where.equals("Scenes/New scene 1.scene.json"), "a scene door opens the scene in the room", d.kind + "");
        d = door(RoomDoor.EXTRA_NEW, "true");
        ok(d.kind == RoomDoor.Kind.NEW, "the lobby's New starts a new character", d.kind + "");
        d = door(RoomDoor.EXTRA_CHARACTER_PATH, "Characters/Rex.character.json", RoomDoor.EXTRA_SCENE_PATH, "Scenes/A.scene.json");
        ok(d.kind == RoomDoor.Kind.FOLDER, "the character and its scene: the character opens first (the room then opens the scene)", d.kind + "");
        String opener = src("app/src/main/java/com/fadcam/ui/library/LibraryOpener.java");
        ok(opener.contains("FileKind.SCENE") && opener.contains("EXTRA_SCENE_PATH"), "the Library and the lobby open a scene file in the room, not with another app", null);
        String lobby = src("app/src/main/java/com/fadcam/ui/lobby/LobbyFragment.java");
        // AVF-1 (12-22): the lobby's Character chip opened Sprite Lab's empty project list
        ok(lobby.split("NewCharacterDoor\\.open\\(", -1).length == 3, "the lobby's New and its Character chip both make a character", null);
        String newDoor = src("app/src/main/java/cc/joycreator/avatar/NewCharacterDoor.java");
        ok(newDoor.contains("if (!firstVisit) i.putExtra(RoomDoor.EXTRA_NEW, \"true\")") && newDoor.contains("FirstRunRule.showDoor("),
                "that asks for a new character, or for the room's first visit when the first-run rule says so", null);
        ok(lobby.contains("AvatarLobbyHero.read(") && lobby.contains("avatarShown.intent("), "the Avatar door shows and opens the character the room was left on", null);
        String roomSrc = src("app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java");
        ok(roomSrc.contains("AvatarLobbyHero.save(") && roomSrc.contains("Kind.NEW") && roomSrc.contains("Kind.SCENE"),
                "the room keeps the door's picture on leaving, and answers the New and scene doors", null);
        ok("avatar_studio_library_dir".equals(RoomDoor.EXTRA_LIBRARY_DIR) && "avatar_studio_project_id".equals(RoomDoor.EXTRA_PROJECT_ID)
                && "avatar_studio_rig_id".equals(RoomDoor.EXTRA_RIG_ID), "the classic room's extra names still work (old links)", null);

        // 2. a classic character becomes a character file of the new room
        List<ClassicCharacter.Part> parts = new ArrayList<>();
        parts.add(new ClassicCharacter.Part("head", 2, new LooseCharacter.Pic("x", 120, 100, "data:image/png;base64,AAAA")));
        parts.add(new ClassicCharacter.Part("body", 0, new LooseCharacter.Pic("x", 200, 300, "data:image/png;base64,BBBB")));
        parts.add(new ClassicCharacter.Part("armL", 1, null));                  // its sheet is missing: skipped, never a crash
        parts.add(new ClassicCharacter.Part("left_hand", 1, new LooseCharacter.Pic("x", 40, 40, "data:image/png;base64,CCCC")));
        JSONObject made = ClassicCharacter.build("Bob", "library:Bob-1a2b.avatar", parts);
        ok(made != null && FormatCheck.check(made).isEmpty(), "the copy follows the character format's rules", made == null ? "null" : FormatCheck.check(made).toString());
        JSONArray kids = made.getJSONObject("root").getJSONArray("kids").getJSONObject(0).getJSONArray("kids");
        List<String> names = new ArrayList<>();
        for (int i = 0; i < kids.length(); i++) names.add(kids.getJSONObject(i).getString("name"));
        ok(names.equals(Arrays.asList("Body", "Left hand", "Head")), "every drawn part is a layer, back first, with a readable name", names.toString());
        ok(made.getJSONObject("pictures").length() == 3, "one picture per drawn part", made.getJSONObject("pictures").length() + "");
        ok("Bob".equals(made.getString("name")) && "library:Bob-1a2b.avatar".equals(made.getString("classicFrom")), "keeps the name and where it came from", null);
        ok(ClassicCharacter.build("Empty", "k", Collections.singletonList(new ClassicCharacter.Part("head", 0, null))) == null,
                "a classic character with no pictures at all gives nothing to open (the room says so)", null);

        // 2b. P056: the classic pins and poses come along
        List<ClassicCharacter.Part> pinned = new ArrayList<>();
        pinned.add(new ClassicCharacter.Part("body", 0, new LooseCharacter.Pic("x", 200, 100, "data:image/png;base64,BBBB")));
        pinned.add(new ClassicCharacter.Part("armL", 1, new LooseCharacter.Pic("x", 100, 50, "data:image/png;base64,AAAA"),
                Arrays.asList(new float[] {0f, 0.5f}, new float[] {0.5f, 0.5f}, new float[] {1f, 0.5f})));
        ClassicCharacter.Pose wave = new ClassicCharacter.Pose("Arm L 3");
        wave.parts.put("armL", new float[] {0.25f, -0.125f, 1.5f, 30f});
        wave.parts.put("body", new float[] {0f, 0f, 1f, 0f});                   // at rest in this pose: not written
        ClassicCharacter.Pose still = new ClassicCharacter.Pose("Body 1");
        still.parts.put("body", new float[] {0f, 0f, 1f, 0f});                  // moves nothing: no stance
        JSONObject posed = ClassicCharacter.build("Pat", "project:p1/r1", pinned, Arrays.asList(wave, still));
        ok(posed != null && FormatCheck.check(posed).isEmpty(), "P056: the copy with pins and poses follows the format", posed == null ? "null" : FormatCheck.check(posed).toString());
        JSONArray pk = posed.getJSONObject("root").getJSONArray("kids").getJSONObject(0).getJSONArray("kids");
        JSONObject arm = pk.getJSONObject(1), body = pk.getJSONObject(0);
        JSONArray pins = arm.has("mesh") ? arm.getJSONObject("mesh").getJSONArray("pins") : new JSONArray();
        double ax = arm.getDouble("x"), ay = arm.getDouble("y");
        ok(pins.length() == 3, "P056: the arm's three resting pins come along", pins.length() + "");
        ok(pins.length() == 3 && pins.getJSONObject(0).getDouble("x") == Math.round(ax) && pins.getJSONObject(1).getDouble("x") == Math.round(ax + 50)
                        && pins.getJSONObject(2).getDouble("x") == Math.round(ax + 100) && pins.getJSONObject(1).getDouble("y") == Math.round(ay + 25),
                "P056: each pin lands on the same spot of the picture (cell fractions to the character's space)", pins.toString());
        ok(!body.has("mesh"), "P056: a part with no pins gets no bend mesh", null);
        JSONArray stances = posed.getJSONArray("poses");
        ok(stances.length() == 1 && "Arm L 3".equals(stances.getJSONObject(0).getString("name")),
                "P056: each classic pose that moves something is a stance (a pose that moves nothing is left out)", stances.toString());
        JSONObject sd = stances.length() == 1 ? stances.getJSONObject(0).getJSONObject("d") : new JSONObject();
        JSONObject armD = sd.optJSONObject(arm.getString("id"));
        double pw = posed.getDouble("w"), ph = posed.getDouble("h");
        ok(armD != null && armD.getDouble("rot") == 30 && armD.getDouble("sc") == 1.5 && armD.getDouble("x") == Math.round(0.25 * pw * 10) / 10.0
                        && armD.getDouble("y") == Math.round(-0.125 * ph * 10) / 10.0 && !sd.has(body.getString("id")),
                "P056: the stance turns, sizes and moves the arm as the classic pose did; the resting body is not written", sd.toString());
        ok(posed.getJSONArray("triggers").length() == 1, "P056: each stance has its own button", posed.getJSONArray("triggers").toString());

        // 3. every main door opens the new room; the classic room only from the new room's menu
        String[] doors = {
                "app/src/main/java/com/fadcam/MainActivity.java",
                "app/src/main/java/com/fadcam/ui/library/LibraryOpener.java",
                "app/src/main/java/com/fadcam/ui/faditor/ai/ChatPane.java",                 // the chat body moved here (TAB-1 K7b, 3499f4af4)
                "app/src/main/java/com/fadcam/ui/FaditorMiniFragment.java",
                "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java",
                "app/src/main/java/com/fadcam/ui/lobby/LobbyFragment.java"};
        for (String p : doors) {
            String s = src(p);
            ok(s.contains("AvatarRoomActivity") && !s.contains("AvatarStudioActivity.class"), "door opens the new room: " + Paths.get(p).getFileName(), null);
        }
        List<Path> openers;
        try (Stream<Path> w = Files.walk(Paths.get("app/src/main/java"))) {
            openers = w.filter(p -> p.toString().endsWith(".java")).filter(p -> {
                try {
                    return src(p.toString()).contains("AvatarStudioActivity.class");
                } catch (Exception e) {
                    return false;
                }
            }).collect(Collectors.toList());
        }
        List<String> who = openers.stream().map(p -> p.getFileName().toString()).collect(Collectors.toList());
        ok(who.equals(Collections.singletonList("AvatarRoomActivity.java")), "the classic room is opened from the new room's menu only", who.toString());
        String room = src("app/src/main/java/cc/joycreator/avatar/AvatarRoomActivity.java");
        ok(room.contains("RoomDoor.read("), "the new room reads what its door asked for", null);
        ok(src("app/src/main/java/cc/joycreator/avatar/ui/RoomMenu.java").contains("avatar_classic_room"), "the new room's menu has Classic Avatar Studio", null);
        ok(src("app/src/main/java/cc/joycreator/avatar/ui/RoomMenu.java").contains("host.openFaceTest()") && room.contains("FaceBenchActivity.class"),
                "the face test bench has a door in the new room (it was only behind the classic room)", null);
        ok(src("app/src/main/res/values/strings_avatar_room.xml").contains("name=\"avatar_classic_room\""), "Classic Avatar Studio has its words", null);

        System.out.println(fails == 0 ? "RoomDoorTest: all passed" : "RoomDoorTest: " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
