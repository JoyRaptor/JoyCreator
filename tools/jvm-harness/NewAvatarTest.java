import cc.joycreator.avatar.file.LooseCharacter;
import cc.joycreator.avatar.file.NewAvatar;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** The menu's Create new avatar (a blank page) and Add pictures (into the open character). */
public class NewAvatarTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static List<LooseCharacter.Pic> pics(int n, int w, int h) {
        List<LooseCharacter.Pic> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add(new LooseCharacter.Pic("Pic " + i, w, h, "data:image/png;base64,AAAA" + i));
        return l;
    }

    static JSONArray extras(JSONObject doc) throws Exception {
        JSONArray k = doc.getJSONObject("root").getJSONArray("kids");
        for (int i = 0; i < k.length(); i++) if ("Extras".equals(k.getJSONObject(i).optString("name"))) return k.getJSONObject(i).getJSONArray("kids");
        return null;
    }

    public static void main(String[] a) throws Exception {
        JSONObject b = NewAvatar.blank("New character");
        ok(b.getInt("w") == 512 && b.getInt("h") == 512 && "New character".equals(b.getString("name")), "a blank page is 512 x 512 and named");
        ok(extras(b) != null && extras(b).length() == 0 && !NewAvatar.hasArt(b.getJSONObject("root")), "blank: an empty Extras and no drawing");

        ok(cc.joycreator.avatar.file.FormatCheck.check(b).isEmpty(), "the room opens a blank character (the format check has no complaint)");

        // pictures into a blank one: a grid, the page grows
        Object picsBefore = b.get("pictures");
        int n = NewAvatar.addPictures(b, pics(5, 100, 100));
        ok(b.get("pictures") != picsBefore, "the pictures are a new object, so the stage loads them (the same object left the stage empty)");
        ok(n == 5 && extras(b).length() == 5, "five pictures came into Extras");
        ok(b.getJSONObject("pictures").length() == 5, "and into the file's pictures");
        ok(b.getInt("w") == 1024 && b.getInt("h") == 512, "the page grew to hold the grid: " + b.getInt("w") + "x" + b.getInt("h"));
        ok(NewAvatar.hasArt(b.getJSONObject("root")), "now it has art");
        ok(extras(b).getJSONObject(4).getDouble("y") >= 256, "the fifth is on the second row");

        // pictures into a character that has art: over its middle, each a little further along, page unchanged
        JSONObject c = NewAvatar.blank("Has art");
        NewAvatar.addPictures(c, pics(1, 100, 100));
        int w = c.getInt("w"), h = c.getInt("h");
        int before = extras(c).length();
        n = NewAvatar.addPictures(c, pics(3, 100, 100));
        ok(n == 3 && extras(c).length() == before + 3, "three more came in");
        ok(c.getInt("w") == w && c.getInt("h") == h, "the page did not change");
        JSONObject p0 = extras(c).getJSONObject(before), p1 = extras(c).getJSONObject(before + 1);
        ok(p0.getDouble("x") > 0 && p1.getDouble("x") > p0.getDouble("x"), "each lies a little further along than the one before");
        ok(p0.getDouble("x") + 100 <= w && p0.getDouble("y") + 100 <= h, "inside the page, so it is on the stage at once");
        String u = c.getJSONObject("pictures").getString(p0.getString("img"));
        ok(u.startsWith("data:image/png"), "the picture itself is in the file");

        ok(cc.joycreator.avatar.file.FormatCheck.check(c).isEmpty(), "and still opens after pictures were added: " + cc.joycreator.avatar.file.FormatCheck.check(c));

        // nothing picked: nothing changes
        String was = c.toString();
        ok(NewAvatar.addPictures(c, pics(0, 1, 1)) == 0 && c.toString().equals(was), "no pictures: the file is untouched");

        // a character with no Extras group gets one
        JSONObject d = new JSONObject().put("root", new JSONObject().put("type", "group").put("id", "root").put("kids", new JSONArray())).put("w", 400).put("h", 400);
        ok(NewAvatar.addPictures(d, pics(1, 50, 50)) == 1 && extras(d) != null && extras(d).length() == 1, "an Extras group is made when there is none");
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
