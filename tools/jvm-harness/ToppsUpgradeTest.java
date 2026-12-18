import cc.joycreator.avatar.file.ToppsUpgrade;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * TOPPS-1: the shipped Topps is the owner's repaired pilot Topps (11-21), and a folder copy of the old shipped Topps that was never
 * changed opens as him; a changed copy, Pip and the new Topps open as they are.
 */
public class ToppsUpgradeTest {
    static int pass, fail;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (ok) pass++; else fail++;
    }

    static JSONObject read(String p) throws Exception {
        return new JSONObject(new String(Files.readAllBytes(Paths.get(p)), StandardCharsets.UTF_8));
    }

    static String canon(Object o) throws Exception {
        java.lang.reflect.Method m = Class.forName("cc.joycreator.avatar.file.Js").getDeclaredMethod("canonical", Object.class);
        m.setAccessible(true);
        return (String) m.invoke(null, o);
    }

    public static void main(String[] a) throws Exception {
        JSONObject shipped = read("app/src/main/assets/avatar/topps.character.json");
        JSONObject pilot = read("tools/avatarlab/characters/topps.character.json");
        check("the pilot's built-in Topps is the app's", canon(pilot).equals(canon(shipped)));

        // 1. the shipped Topps carries the owner's repair (Topps-repaired-20261121: all fours at 107 degrees, four-legged walk)
        JSONObject pose = shipped.getJSONArray("poses").getJSONObject(0);
        check("the all-fours stance turns the shoulders 107 degrees, as repaired (was 101: arms behind the head)",
                pose.optJSONObject("fours") != null && pose.getJSONObject("fours").optDouble("angle", 0) == 107);
        check("the four-legged walk is on", "four".equals(shipped.getJSONObject("settings").optString("map")));
        check("the repaired arm pull (-8.5, was -0.8)",
                shipped.getJSONObject("root").getJSONArray("kids").getJSONObject(0).getJSONArray("kids").getJSONObject(1)
                        .getJSONArray("links").getJSONObject(0).optDouble("amt", 0) == -8.5);
        check("shipped as a built-in, never-edited Topps (no 'edited' stamp)", "topps".equals(shipped.optString("demo")) && !shipped.has("edited"));

        // 2. the old Topps, rebuilt from the previous parts
        JSONObject prev;
        try {
            prev = read("app/src/main/assets/avatar/topps.previous.json");
        } catch (java.io.IOException e) {
            check("assets/avatar/topps.previous.json is there", false);
            System.out.println(pass + " passed, " + fail + " failed");
            System.exit(1);
            return;
        }
        JSONObject old = ToppsUpgrade.previous(shipped, prev);
        check("the old Topps is the 11-19 one (all fours at 101)",
                old.getJSONArray("poses").getJSONObject(0).getJSONObject("fours").optDouble("angle", 0) == 101);
        check("the old Topps has the same pictures (the art did not change)", canon(old.get("pictures")).equals(canon(shipped.get("pictures"))));

        // 3. a copy the old room saved: uid and save time added, nothing changed
        JSONObject copy = new JSONObject(old.toString());
        copy.put("uid", "abc123def456");
        copy.put("edited", 1765000000000L);
        copy.put("take", new JSONObject().put("ms", 4000));
        check("an unchanged old copy is found", ToppsUpgrade.isOldUnchanged(shipped, prev, copy));
        JSONObject up = ToppsUpgrade.upgrade(shipped, copy);
        check("it opens as the repaired Topps", up.getJSONArray("poses").getJSONObject(0).getJSONObject("fours").optDouble("angle", 0) == 107
                && canon(up.get("root")).equals(canon(shipped.get("root"))) && canon(up.get("settings")).equals(canon(shipped.get("settings"))));
        check("its uid, save time and take are kept", "abc123def456".equals(up.optString("uid")) && up.optLong("edited") == 1765000000000L
                && up.optJSONObject("take") != null && up.getJSONObject("take").optInt("ms") == 4000);
        check("and then it is no longer old", !ToppsUpgrade.isOldUnchanged(shipped, prev, up));

        // 4. a copy he changed: left exactly as it is
        JSONObject changed = new JSONObject(copy.toString());
        changed.getJSONArray("poses").getJSONObject(0).getJSONObject("fours").put("angle", 95);
        check("a changed copy is left alone (his work wins)", !ToppsUpgrade.isOldUnchanged(shipped, prev, changed));
        JSONObject renamed = new JSONObject(copy.toString());
        renamed.put("name", "Topps mine");
        check("a renamed copy is left alone", !ToppsUpgrade.isOldUnchanged(shipped, prev, renamed));

        // 5. a copy saved untouched (the fresh mark) with the old drawing: updated
        JSONObject fresh = new JSONObject(changed.toString());
        fresh.put("fresh", true);
        check("a copy marked fresh (never changed) is updated", ToppsUpgrade.isOldUnchanged(shipped, prev, fresh));

        // 6. not Topps, or already new
        JSONObject pip = read("app/src/main/assets/avatar/pip.character.json");
        check("Pip is not touched", !ToppsUpgrade.isOldUnchanged(shipped, prev, pip));
        JSONObject newCopy = new JSONObject(shipped.toString()).put("uid", "x").put("edited", 1L);
        check("a copy of the new Topps is not touched", !ToppsUpgrade.isOldUnchanged(shipped, prev, newCopy));
        JSONObject noDemo = new JSONObject(copy.toString());
        noDemo.remove("demo");
        check("a character that is not a built-in is not touched", !ToppsUpgrade.isOldUnchanged(shipped, prev, noDemo));

        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
