package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.util.Log;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterOpen;

/**
 * P054 and P048 in the room. (1) Share: the room packs the character on its stage into one file in the app's cache, every picture
 * inside, and that file opens again as a character with as many pictures. (2) Lip match: the chip in Perform opens its sheet (first
 * sound asked for) and Cancel closes it (that the microphone is let go is NOT checked here). The planted fault ({@code -e fault rest}) does neither: both must
 * fail. Pictures: pictures/sharelip/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarShareLipTest {

    private static Object field(Object o, String name) throws Exception {
        Field f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }

    /** With no folder to save in there is nothing to film from: Share still sends the character, whole. With one, it opens on the video. */
    @Test
    public void shareWritesOneFileThatOpensAgain() throws Exception {
        File out = Emu.dir("sharelip");
        Emu.turn();
        android.content.Context app = Emu.ins().getTargetContext();
        app.getSharedPreferences("avatar_export", android.content.Context.MODE_PRIVATE).edit().clear().commit();
        if (!com.fadcam.joyfolder.android.JoyFolderHome.isReachable(app)) {
            try (ActivityScenario<AvatarRoomActivity> s = ActivityScenario.launch(AvatarRoomActivity.class)) {
                shareAndRead(out, "0-no-folder", false);
            }
            AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        }
        try (ActivityScenario<AvatarRoomActivity> s = ActivityScenario.launch(AvatarRoomActivity.class)) {
            shareAndRead(out, "1-share-sheet", true);
        }
    }

    private static void shareAndRead(File out, String shot, boolean sheet) throws Exception {
        Emu.sleep(4000);
        final AvatarRoomActivity room = Emu.resumed(AvatarRoomActivity.class, 60_000);
        CharacterDoc doc = (CharacterDoc) field(room, "character");
        assertNotNull("a character is on the stage", doc);
        File file = new File(room.getCacheDir(), "avatar-share/" + cc.joycreator.avatar.file.CharacterShare.fileName(doc.name));
        file.delete();
        if (!"rest".equals(Emu.fault())) Emu.ins().runOnMainSync(room::shareNow);      // the planted fault: Share is never pressed
        if (sheet) {
            assertNotNull("Share opens on the video, with the copy one tap away", Emu.find("=Editable copy", 40_000));
            Emu.sleep(800);
            Emu.save(Emu.screen(), new File(out, "0-share-opens-on.png"));
            Emu.tapText("=Editable copy", 3000);
            Emu.sleep(500);
            Emu.tapText("=Share the copy", 3000);
        }
        long end = android.os.SystemClock.uptimeMillis() + 40_000;
        while (!file.exists() && android.os.SystemClock.uptimeMillis() < end) Emu.sleep(500);
        Emu.sleep(1500);
        Emu.save(Emu.screen(), new File(out, shot + ".png"));
        assertTrue(shot + ": Share wrote " + file.getName() + " (" + file.length() + " bytes)", file.exists() && file.length() > 1000);
        String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        CharacterDoc back = CharacterOpen.read(text);
        assertNotNull("the shared file opens as a character", back);
        int inside = 0;
        for (String v : back.pictures.values()) if (v.startsWith("data:")) inside++;
        Log.i(Emu.TAG, "share: " + file.length() + " bytes, " + inside + " of " + back.pictures.size() + " pictures inside");
        assertTrue("every picture is inside the file (" + inside + " of " + back.pictures.size() + ")", back.pictures.size() > 0 && inside == back.pictures.size());
        assertTrue("it holds as many pictures as the stage's character (" + back.pictures.size() + " vs " + doc.pictures.size() + ")", back.pictures.size() == doc.pictures.size());
        Emu.shell("input keyevent 4");                                                  // the share sheet closes
        Emu.sleep(1500);
    }

    @Test
    public void lipMatchOpensItsSheetAndCloses() throws Exception {
        File out = Emu.dir("sharelip");
        Emu.ins().getUiAutomation().grantRuntimePermission(Emu.ins().getTargetContext().getPackageName(), "android.permission.RECORD_AUDIO");
        Emu.turn();
        ActivityScenario.launch(AvatarRoomActivity.class);
        Emu.sleep(4000);
        final AvatarRoomActivity room = Emu.resumed(AvatarRoomActivity.class, 60_000);
        TextView[] tabs = (TextView[]) field(room, "stageTabs");
        Emu.tap(tabs[3]);                                                               // Perform
        Emu.sleep(1500);
        if (!"rest".equals(Emu.fault())) Emu.tapText("Lip match", 10_000);              // the planted fault: the chip is never pressed
        Emu.sleep(1000);
        android.view.accessibility.AccessibilityNodeInfo first = Emu.find("Sound 1 of 4", 5000);
        Emu.save(Emu.screen(), new File(out, "2-lip-match.png"));
        assertNotNull("the Lip match sheet asks for the first sound", first);
        assertNotNull("it says what to say", Emu.find("Ahh", 1000));
        Emu.tapText("Cancel", 3000);
        Emu.sleep(1000);
        assertTrue("closing the sheet closes it", Emu.find("Sound 1 of 4", 1500) == null);
    }
}
