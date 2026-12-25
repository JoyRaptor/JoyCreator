import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterFile;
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

        // 5b. a take's voice kept beside the file goes along, or nothing goes
        JSONObject talks = load();
        talks.put("take", new JSONObject().put("fps", 30).put("n", 30).put("ch", new JSONObject()).put("voice", new JSONObject().put("rate", 16000).put("n", 16000).put("wav", "Test Lizard.wav")));
        String packed;
        try {
            packed = CharacterShare.pack(talks, rel -> rel.equals("Test Lizard.wav") ? png : null).text;
        } catch (JSONException e) {
            packed = String.valueOf(e.getMessage());
        }
        ok(packed.contains("data:audio/wav;base64," + B64.encode(png)), "a voice beside the file is brought in", packed.length() > 300 ? packed.substring(0, 300) : packed);
        refused = false;
        try {
            CharacterShare.pack(talks, rel -> null);
        } catch (IOException e) {
            refused = true;
        }
        ok(refused, "a voice that is gone refuses the share", "");

        // 5c. the file on its way out: a full phone, and copies sent long ago
        File dir = new File("tools/jvm-harness/out-avatar-share/sent");
        dir.mkdirs();
        File longAgo = new File(dir, "Old.character.json"), justNow = new File(dir, "New.character.json");
        Files.write(longAgo.toPath(), png);
        Files.write(justNow.toPath(), png);
        long now = System.currentTimeMillis();
        longAgo.setLastModified(now - 25L * 3600 * 1000);
        refused = false;
        try {
            CharacterShare.put(dir, "Full.character.json", p1.bytes(), now, f -> new java.io.FileOutputStream(f) {
                @Override
                public void write(byte[] b) throws IOException {
                    super.write(b, 0, b.length / 2);
                    throw new IOException("write failed: ENOSPC (No space left on device)");
                }
            });
        } catch (IOException e) {
            refused = true;
        }
        ok(refused && String.join(",", dir.list()).equals("New.character.json"), "no room: nothing half written is left, and copies from days ago are gone", String.join(",", dir.list()));
        File sent = CharacterShare.put(dir, "Full.character.json", p1.bytes(), now, java.io.FileOutputStream::new);
        ok(java.util.Arrays.equals(Files.readAllBytes(sent.toPath()), p1.bytes()), "with room it is there, whole", "");

        // 5d. what came does not open: why (p1 is packed as today's version)
        String today = CharacterDoc.parse(p1.text).json.toString();
        ok(CharacterShare.whyNot(today.replace("joycreator.character/2", "joycreator.character/3").replace("joycreator.character\\/2", "joycreator.character/3")) == CharacterFile.Why.NEWER, "from a newer app: said", today.substring(0, 80));
        int cut = 0, all = 0;
        for (int i = p1.text.indexOf("joycreator.character/") + 30; i < p1.text.lastIndexOf('}'); i += 97) {
            all++;
            if (CharacterShare.whyNot(p1.text.substring(0, i)) == CharacterFile.Why.CUT) cut++;
        }
        ok(all > 3 && cut == all, "only part of it: said", cut + " of " + all);
        ok(CharacterShare.whyNot("a letter") == CharacterFile.Why.OTHER && CharacterShare.whyNot("{\"format\":\"joycreator.scene/1\"}") == CharacterFile.Why.OTHER
                && CharacterShare.whyNot("") == CharacterFile.Why.OTHER, "something else: the old sentence", "");
        ok(load().getString("format").equals("joycreator.character/1") && CharacterDoc.parse(load().toString()).json.optString("format").equals("joycreator.character/2"), "an older version's file opens as today's", load().getString("format"));

        // 6. file names
        ok(CharacterShare.fileName("  ").equals("New character.character.json"), "no name: New character", CharacterShare.fileName("  "));
        ok(!CharacterShare.fileName("a/b:c").contains("/") && !CharacterShare.fileName("a/b:c").contains(":"), "a name is made safe for a file", CharacterShare.fileName("a/b:c"));

        System.out.println("CharacterShareTest: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
