package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.joybot.JoybotPictures;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;

/**
 * "Here's a 4x4 mouth sheet" said to the real Joybot in the real Avatar Studio, the AI's side scripted ({@link ScriptedAi}): the
 * starter Otis' eight mouths, their sounds known, as a sheet from the Library, put on Pip and on Topps. Every head angle gets them, each sound shows its own drawing, one wrong
 * mouth is put right by its number, and "undo that" takes each back by name. Pictures: pictures/joybot-mouths.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotMouthSheetTest extends ImpatientChecks {

    /** The first mouth's drawings of a character on white, four in a row; which sound each one is goes in {@code sounds}. */
    private static byte[] sheet(JSONObject doc, List<String> sounds) throws Exception {
        JSONArray k = byRole(doc.getJSONObject("root"), "mouth").getJSONArray("kids");
        JSONObject pics = doc.getJSONObject("pictures");
        int cell = 260, down = (k.length() + 3) / 4, most = 1;
        List<Bitmap> all = new ArrayList<>();
        for (int i = 0; i < k.length(); i++) {
            String url = pics.getString(k.getJSONObject(i).getString("img"));
            byte[] raw = android.util.Base64.decode(url.substring(url.indexOf(',') + 1), android.util.Base64.DEFAULT);
            all.add(BitmapFactory.decodeByteArray(raw, 0, raw.length));
            most = Math.max(most, Math.max(all.get(i).getWidth(), all.get(i).getHeight()));
        }
        Bitmap b = Bitmap.createBitmap(cell * 4, cell * down, Bitmap.Config.ARGB_8888);
        b.eraseColor(Color.WHITE);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        for (int i = 0; i < all.size(); i++) {
            Bitmap m = all.get(i);
            int w = m.getWidth() * 200 / most, h = m.getHeight() * 200 / most, x = i % 4 * cell + (cell - w) / 2, y = i / 4 * cell + (cell - h) / 2;
            c.drawBitmap(m, null, new Rect(x, y, x + w, y + h), p);
            sounds.add(k.getJSONObject(i).optString("shape"));
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        return o.toByteArray();
    }

    private static JSONObject doc(AvatarRoomActivity a) throws Exception { return ((CharacterDoc) get(a, "character")).json; }

    private static String now(AvatarRoomActivity a) throws Exception { return ui(() -> tree(doc(a))); }

    private static int count(AvatarRoomActivity a) throws Exception { return ui(() -> parts(doc(a).getJSONObject("root"))); }

    /** For every mouth with drawings of a sheet: the sheet's number that says each sound. */
    private static List<Map<String, Integer>> mouths(JSONObject n, List<Map<String, Integer>> out) {
        JSONArray k = n.optJSONArray("kids");
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; k != null && i < k.length(); i++) {
            JSONObject o = k.optJSONObject(i);
            if ("mouth".equals(n.optString("role")) && o.has("sheet") && o.has("shape")) m.put(o.optString("shape"), o.optInt("sheet"));
            mouths(o, out);
        }
        if (!m.isEmpty()) out.add(m);
        return out;
    }

    private static List<Map<String, Integer>> mouths(AvatarRoomActivity a) throws Exception {
        return ui(() -> mouths(doc(a).getJSONObject("root"), new ArrayList<>()));
    }

    /** The share of the picture's pixels that differ. */
    private static double apart(Bitmap a, Bitmap b) {
        int n = 0, all = 0;
        for (int y = 0; y < a.getHeight(); y += 2) for (int x = 0; x < a.getWidth(); x += 2, all++) if (a.getPixel(x, y) != b.getPixel(x, y)) n++;
        return n / (double) all;
    }

    @Test
    public void aSheetTalks() throws Exception {
        out = Emu.dir("joybot-mouths");
        Emu.turn();
        AvatarSendToStudioTest.chooseFolder(app, out, log);              // (Joybot reads the sheet from the Library)
        List<String> sounds = new ArrayList<>();
        byte[] png = sheet(CharacterAssets.load(app, "avatar/starters/otis-face.character.json").json, sounds);
        try (FileOutputStream f = new FileOutputStream(new File(out, "sheet.png"))) { f.write(png); }
        String name = fresh("Mouths"), blank = fresh("Blank");
        JoybotPictures.saveBytes(app, null, png, "image/png", name);
        JoybotPictures.saveBytes(app, null, square(LIME, 300, 300), "image/png", blank);

        ActivityScenario.launch(AvatarRoomActivity.class);
        Emu.sleep(4000);
        AvatarRoomActivity a = Emu.resumed(AvatarRoomActivity.class, 60_000);
        try (ScriptedAi ai = new ScriptedAi()) {
            step("on Pip", () -> pip(a, ai, name, sounds));
            step("on Topps, twice", () -> topps(a, ai, name, blank, sounds));
        }
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals("checks that failed (see the FAIL lines)", 0, fails);
    }

    private void open(AvatarRoomActivity a, ScriptedAi ai, String who) throws Exception {
        ai.ask(app, "open " + who + " in set up", "There.", ScriptedAi.calls("avatar_open", new JSONObject().put("name", "built-in " + who)),
                ScriptedAi.calls("avatar_stage", new JSONObject().put("stage", "set up")));
        Emu.sleep(2500);
        check(who.equalsIgnoreCase(ui(a::characterName)), "Joybot opened " + who + " (" + ai.said() + ")");
    }

    private void undo(ScriptedAi ai) throws Exception {
        ai.ask(app, "undo that", "Taken back.", ScriptedAi.calls("avatar_undo", new JSONObject()));
    }

    private void pip(AvatarRoomActivity a, ScriptedAi ai, String name, List<String> sounds) throws Exception {
        open(a, ai, "pip");
        String start = now(a);
        shot("1-before");

        ai.ask(app, "here's a 4x4 mouth sheet, " + name + ", make them his mouth", "He can talk with them now.",
                ScriptedAi.calls("avatar_mouth_sheet", new JSONObject().put("picture", name)));
        check(ai.offered.contains(" avatar_mouth_sheet ") && ai.offered.contains(" avatar_mouth_sound "), "Joybot is offered the mouth tools in this room");
        List<Map<String, Integer>> got = mouths(a);
        check(!now(a).equals(start) && got.size() >= 3, "the mouths are on " + got.size() + " head angles (" + ai.said() + ")");
        int right = 0, need = 0;
        for (String q : new String[]{"Neutral", "Aa", "Ee", "Oh", "W-Oo", "M", "F"}) {
            if (!sounds.contains(q)) continue;
            need++;
            if (Integer.valueOf(sounds.indexOf(q) + 1).equals(got.get(0).get(q))) right++;
        }
        check(need == 7 && right == need, right + " of the " + need + " sounds a voice needs got the drawing drawn for them " + got.get(0));
        boolean same = true;
        for (Map<String, Integer> m : got) same &= m.equals(got.get(0));
        check(same, "every angle has the same drawing for the same sound");
        shot("2-on");

        Bitmap was = null;
        for (String q : new String[]{"Neutral", "Aa", "Oh", "Ee"}) {
            ui(() -> { a.tryVis(q); return null; });
            Emu.sleep(1500);
            Bitmap b = Emu.screen();
            Emu.save(b, new File(out, "3-" + q + ".png"));
            if (was != null) check(apart(was, b) > 0.0004, q + " shows another drawing than the one before (" + apart(was, b) + ")");
            was = b;
        }
        ui(() -> { a.tryVis(null); return null; });

        // one wrong mouth put right by its number
        String on = now(a);
        int oh = got.get(0).get("Oh"), aa = got.get(0).get("Aa");
        ai.ask(app, "number " + aa + " is the oh", "Swapped.", ScriptedAi.calls("avatar_mouth_sound", new JSONObject().put("number", aa).put("sound", "oh")));
        boolean all = true;
        for (Map<String, Integer> m : mouths(a)) all &= m.get("Oh") == aa && m.get("Aa") == oh;
        check(all, "number " + aa + " is the Oh at every angle, and the two swapped (" + ai.said() + ")");

        undo(ai);
        check(now(a).equals(on) && ai.said().contains("mouth " + aa + " is Oh"), "\"undo that\" takes back the swap, by name (" + ai.said() + ")");
        undo(ai);
        check(now(a).equals(start) && ai.said().contains("mouths from a sheet"), "\"undo that\" takes back the whole sheet in one step, by name (" + ai.said() + ")");
        shot("4-undone");
    }

    private void topps(AvatarRoomActivity a, ScriptedAi ai, String name, String blank, List<String> sounds) throws Exception {
        open(a, ai, "topps");
        String start = now(a);
        int kids = count(a);
        ai.ask(app, "use the sheet " + name + ", it's 4 across", "Done.",
                ScriptedAi.calls("avatar_mouth_sheet", new JSONObject().put("picture", name).put("across", 4).put("down", (sounds.size() + 3) / 4)));
        int once = count(a);
        shot("5-topps");
        Bitmap was = null;
        for (String q : new String[]{"Neutral", "Aa", "Oh"}) {
            ui(() -> { a.tryVis(q); return null; });
            Emu.sleep(1500);
            Bitmap b = Emu.screen();
            Emu.save(b, new File(out, "5-topps-" + q + ".png"));
            if (was != null) check(apart(was, b) > 0.0002, "on Topps " + q + " shows another drawing than the one before (" + apart(was, b) + ")");
            was = b;
        }
        ui(() -> { a.tryVis(null); return null; });
        ai.ask(app, "use the sheet again, 1 is ee", "Done.", ScriptedAi.calls("avatar_mouth_sheet", new JSONObject().put("picture", name).put("names", "1=ee")));
        int twice = count(a);
        check(once > kids && twice <= once, "putting it on again takes the first sheet's drawings off (" + kids + ", " + once + ", " + twice + ")");
        List<Map<String, Integer>> got = mouths(a);
        boolean ee = !got.isEmpty();
        for (Map<String, Integer> m : got) ee &= Integer.valueOf(1).equals(m.get("Ee"));
        check(ee, "a mouth named by the person has that sound (" + ai.said() + ")");

        String on = now(a);
        ai.ask(app, "use the sheet " + blank, "That's not a sheet.", ScriptedAi.calls("avatar_mouth_sheet", new JSONObject().put("picture", blank)));
        check(now(a).equals(on) && ai.said().contains("no separate mouths"), "a plain square is refused in words and nothing changes (" + ai.said() + ")");
        ai.ask(app, "number 2 is the honk", "No such sound.", ScriptedAi.calls("avatar_mouth_sound", new JSONObject().put("number", 2).put("sound", "honk")));
        check(now(a).equals(on) && ai.said().contains("no sound here"), "a sound nobody makes is refused in words (" + ai.said() + ")");
        ai.ask(app, "number 40 is the oh", "No such mouth.", ScriptedAi.calls("avatar_mouth_sound", new JSONObject().put("number", 40).put("sound", "oh")));
        check(now(a).equals(on) && ai.said().contains("drawing 40"), "a number that isn't there is refused in words (" + ai.said() + ")");

        undo(ai);
        undo(ai);
        check(now(a).equals(start), "two undos and Topps has his own mouths again (" + ai.said() + ")");
    }
}
