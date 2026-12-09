import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterShare;
import cc.joycreator.avatar.file.FormatCheck;
import cc.joycreator.avatar.perform.B64;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * P054, the shareable character file: a character kept with its pictures beside the file travels as ONE file with every
 * picture inside, opens again as the same character, keeps what a reader does not know, and opens as a copy with a uid of
 * its own. Run: bash tools/jvm-harness/run-avatar-share.sh
 */
public class CharacterShareTest {
    static int pass, fail;

    static void ok(boolean cond, String what, String detail) {
        if (cond) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what + (detail == null || detail.isEmpty() ? "" : "\n     " + detail));
        }
    }

    static JSONObject load() throws Exception {
        return new JSONObject(new String(Files.readAllBytes(new File("tasks/avatar/format-tests/v1-three-angles.character.json").toPath()), StandardCharsets.UTF_8));
    }

    public static void main(String[] a) throws Exception {
        final byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15};

        // 1. a character whose pictures are inside already: the same character comes out, readable by hand
        JSONObject inside = load();
        inside.put("futureField", 7);                                            // a field this reader does not know (format rule 2)
        CharacterShare.Packed p1 = CharacterShare.pack(inside, null);
        ok(p1.inlined == 0, "inside: nothing brought in", "inlined " + p1.inlined);
        ok(p1.fileName.equals("Test Lizard.character.json"), "file name is the character's name", p1.fileName);
        ok(!p1.text.contains("\\/"), "readable by hand: no backslash before a slash", "");
        CharacterDoc back = CharacterDoc.parse(p1.text);
        ok(FormatCheck.check(back.json).isEmpty(), "the packed file follows every format rule", "");
        ok(back.json.optInt("futureField") == 7, "a field the reader does not know is kept", "");
        ok(back.pictures.equals(CharacterDoc.parse(inside.toString()).pictures), "pictures come back the same", "");

        // 2. pictures kept beside the file are brought inside
        JSONObject beside = load();
        beside.getJSONObject("pictures").put("p1", "Test Lizard.pictures/p1.png");
        final int[] asked = {0};
        CharacterShare.Packed p2 = CharacterShare.pack(beside, rel -> {
            asked[0]++;
            return rel.equals("Test Lizard.pictures/p1.png") ? png : null;
        });
        ok(p2.inlined == 1 && asked[0] == 1, "beside: one picture brought in", "inlined " + p2.inlined + " asked " + asked[0]);
        String pic = CharacterDoc.parse(p2.text).pictures.get("p1");
        ok(pic != null && pic.startsWith("data:image/png;base64,"), "beside: the picture is now inside the file", String.valueOf(pic));
        ok(pic != null && java.util.Arrays.equals(B64.decode(pic.substring(pic.indexOf(',') + 1)), png), "beside: the same bytes", "");
        ok(beside.getJSONObject("pictures").getString("p1").endsWith("p1.png"), "the character given is not changed", "");
        ok(FormatCheck.check(CharacterDoc.parse(p2.text).json).isEmpty(), "beside: packed file follows every format rule", "");

        // 3. a picture that cannot be read: refused (a file with a hole would open blank on the other phone)
        boolean refused = false;
        try {
            CharacterShare.pack(beside, rel -> null);
        } catch (IOException e) {
            refused = true;
        }
        ok(refused, "a missing picture refuses the share", "");
        refused = false;
        try {
            CharacterShare.pack(beside, null);
        } catch (IOException e) {
            refused = true;
        }
        ok(refused, "no reader and a picture beside: refused", "");

        // 4. not a character: refused
        JSONObject broken = load();
        broken.getJSONObject("root").put("kids", new org.json.JSONArray().put(new JSONObject().put("name", "no id")));
        refused = false;
        try {
            CharacterShare.pack(broken, null);
        } catch (JSONException e) {
            refused = true;
        }
        ok(refused, "a character the format refuses is not shared", "");

        // 5. opened from a file somebody sent: a copy of its own
        JSONObject withUid = load();
        withUid.put("uid", "abc123abc123");
        CharacterDoc got = CharacterDoc.parse(CharacterShare.pack(withUid, null).text);
        ok("abc123abc123".equals(got.json.optString("uid")), "the packed file keeps its uid", got.json.optString("uid"));
        CharacterShare.asImport(got);
        String u = got.json.optString("uid");
        ok(!u.isEmpty() && !u.equals("abc123abc123") && u.length() == 12, "an imported character gets a uid of its own", u);
        ok(got.root.kids.size() == CharacterDoc.parse(withUid.toString()).root.kids.size(), "an import keeps every layer", "");

        // 6. file names
        ok(CharacterShare.fileName("  ").equals("New character.character.json"), "no name: New character", CharacterShare.fileName("  "));
        ok(!CharacterShare.fileName("a/b:c").contains("/") && !CharacterShare.fileName("a/b:c").contains(":"), "a name is made safe for a file", CharacterShare.fileName("a/b:c"));

        System.out.println("CharacterShareTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
