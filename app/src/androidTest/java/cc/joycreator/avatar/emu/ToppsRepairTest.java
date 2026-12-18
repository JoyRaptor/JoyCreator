package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.charset.StandardCharsets;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterOpen;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.studio.CharacterLoader;

import static org.junit.Assert.assertEquals;

/**
 * TOPPS-1 (owner 12-18: "it only has that broken avatar version of Topps"): every place that offers Topps gets the owner's repaired
 * pilot Topps (all fours at 107 degrees, the four-legged walk), and a folder copy of the old Topps that was never changed opens as him
 * while a changed copy opens as it was. Pictures of the all-fours stance: the built-in Topps, the old untouched copy (now repaired),
 * and the old Topps as he was (a copy that is no built-in, so nothing updates it) for the side-by-side. Pictures: files/avatar-emu/topps-repair.
 */
@RunWith(AndroidJUnit4.class)
public class ToppsRepairTest {
    private final StringBuilder log = new StringBuilder();
    private int fails;
    private File out;
    private AvatarRoomActivity room;

    private void check(boolean ok, String what) {
        log.append(ok ? "PASS  " : "FAIL  ").append(what).append('\n');
        Log.i(Emu.TAG, (ok ? "PASS  " : "FAIL  ") + what);
        if (!ok) fails++;
    }

    private static double foursAngle(CharacterDoc d) {
        if (d == null) return -1;
        JSONObject p = d.json.optJSONArray("poses") == null ? null : d.json.optJSONArray("poses").optJSONObject(0);
        return p == null || p.optJSONObject("fours") == null ? -1 : p.optJSONObject("fours").optDouble("angle", -1);
    }

    private void ui(Runnable r) {
        Emu.ins().runOnMainSync(r);
    }

    private CharacterStore.Entry entryOf(Context app, String path) {
        for (CharacterStore.Entry e : CharacterStore.list(app)) if (e.path.equals(path)) return e;
        return null;
    }

    /** The room on its first stance (all fours), a picture of it. */
    private void foursPicture(String name, double wantAngle) throws Exception {
        Emu.sleep(3000);
        final double[] got = {-1};
        final String[] id = {null};
        ui(() -> {
            CharacterDoc d = room.doc();
            got[0] = foursAngle(d);
            id[0] = d.json.optJSONArray("poses").optJSONObject(0).optString("id");
            room.editStance(id[0]);
        });
        Emu.sleep(2500);
        Emu.save(Emu.screen(), new File(out, name + ".png"));
        check(got[0] == wantAngle, name + ": the room's Topps goes onto all fours at " + got[0] + " degrees (want " + wantAngle + ")");
        ui(() -> room.editStance(null));
        Emu.sleep(800);
    }

    @Test
    public void everyToppsIsTheRepairedOne() throws Exception {
        out = Emu.dir("topps-repair");
        Context app = Emu.ins().getTargetContext();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);

            // the built-in Topps, as each door loads him
            check(foursAngle(CharacterAssets.load(app, CharacterAssets.TOPPS)) == 107, "the built-in Topps (room, first-run door, scene stock) is repaired: all fours at 107");
            CharacterLoader.Loaded studio = CharacterLoader.load(app, CharacterLoader.assetRef(CharacterAssets.TOPPS));
            check(studio != null && foursAngle(studio.doc) == 107, "Studio's Add > Character Topps is repaired");
            CharacterDoc old = CharacterAssets.previousTopps(app);
            check(foursAngle(old) == 101, "the old Topps is rebuilt for comparison (101)");

            // copies in the folder: the old Topps untouched, the old Topps changed, the old Topps as no built-in (for the picture)
            String untouched = CharacterStore.save(app, CharacterOpen.read(old.json.toString()), null);
            JSONObject ch = new JSONObject(old.json.toString());
            ch.put("name", "TEST Topps changed");
            ch.getJSONArray("poses").getJSONObject(0).getJSONObject("fours").put("angle", 95);
            String changed = CharacterStore.save(app, CharacterOpen.read(ch.toString()), null);
            JSONObject asWas = new JSONObject(old.json.toString());
            asWas.put("name", "TEST Topps as he was");
            asWas.remove("demo");
            String wasPath = CharacterStore.save(app, CharacterOpen.read(asWas.toString()), null);
            log.append("folder copies: ").append(untouched).append(", ").append(changed).append(", ").append(wasPath).append('\n');
            check(untouched != null && changed != null && wasPath != null, "three TEST copies written into the folder");

            check(foursAngle(CharacterStore.read(app, untouched)) == 107, "an untouched copy of the old Topps opens repaired (107)");
            check(foursAngle(CharacterStore.read(app, changed)) == 95, "a changed copy opens exactly as he left it (95)");
            JoyFolder jf = JoyFolderHome.open(app);
            String onDisk = new String(jf.readAll(untouched), StandardCharsets.UTF_8);
            check(java.util.regex.Pattern.compile("\"angle\"\\s*:\\s*101(\\.0)?[,\\s}]").matcher(onDisk).find() && !onDisk.contains("\"map\""),
                    "the untouched copy's file is not rewritten on reading (still the old all fours, no four-legged walk)");
            CharacterLoader.Loaded fromFolder = CharacterLoader.load(app, untouched);
            check(fromFolder != null && foursAngle(fromFolder.doc) == 107, "Studio dropping the folder copy gets the repaired Topps");

            // the room: built-in Topps, the untouched copy, the changed copy, the old Topps as he was
            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            Emu.closeFirstRunDoor(room);
            ui(() -> room.openBuiltIn(CharacterAssets.TOPPS));
            foursPicture("1-built-in-topps-all-fours", 107);
            final CharacterStore.Entry eU = entryOf(app, untouched), eC = entryOf(app, changed), eW = entryOf(app, wasPath);
            check(eU != null && eC != null && eW != null, "the copies are on the room's shelf");
            ui(() -> room.openFromFolder(eU));
            foursPicture("2-old-untouched-copy-opens-repaired", 107);
            ui(() -> room.openFromFolder(eC));
            foursPicture("3-changed-copy-as-left", 95);
            ui(() -> room.openFromFolder(eW));
            foursPicture("4-old-topps-as-he-was", 101);
            Bitmap shot = Emu.screen();
            check(shot != null, "pictures taken");
            ui(() -> room.openBuiltIn(CharacterAssets.TOPPS));
            Emu.sleep(1500);
            for (String p : new String[]{untouched, changed, wasPath}) if (p != null) CharacterStore.remove(app, p);   // TEST copies to the folder's trash
        } finally {
            if (room != null) ui(() -> room.finish());
            java.nio.file.Files.write(new File(out, "log.txt").toPath(), log.toString().getBytes(StandardCharsets.UTF_8));
        }
        assertEquals(log.toString(), 0, fails);
    }
}
