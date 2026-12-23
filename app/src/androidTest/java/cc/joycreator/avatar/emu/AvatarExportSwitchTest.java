package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Method;

import cc.joycreator.avatar.AvatarRoomActivity;

/**
 * Checklist item 40 (lane F, 12-05): Export is a three-way switch (Video / One frame / Editable copy), with tick boxes only for
 * what goes in. On the audited build the three were tick boxes acting as one choice, and Send to Studio a fourth tick. Here: none of
 * the three is a tick box, exactly one is lit (the video the first time, then what was made last), Send to Studio is a button, and choosing One
 * frame brings its See-through tick and puts Send to Studio away. Pictures for the draft pair: pictures/export-switch/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarExportSwitchTest {
    private static final String[] KINDS = {"=Video", "=One frame", "=Editable copy"};
    private AvatarRoomActivity room;
    private final StringBuilder log = new StringBuilder("export switch\n");
    private File out;

    @Test
    public void threeEqualsInOneSwitchAndTicksOnlyForWhatGoes() throws Exception {
        Context app = Emu.ins().getTargetContext();
        out = Emu.dir("export-switch");
        app.getSharedPreferences("avatar_export", Context.MODE_PRIVATE).edit().clear().commit();
        try {
            AvatarSendToStudioTest.chooseFolder(app, out, log);
            app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            Emu.sleep(4000);
            room = Emu.resumed(AvatarRoomActivity.class, 60_000);
            Emu.sleep(5000);
            Emu.ins().runOnMainSync(() -> call("openExport"));
            assertNotNull("the export sheet opens", Emu.find(KINDS[0], 15_000));
            Emu.sleep(800);
            shot("1-video");
            for (int i = 0; i < KINDS.length; i++) {
                AccessibilityNodeInfo n = Emu.find(KINDS[i], 3000);
                assertNotNull(KINDS[i] + " is on the sheet", n);
                log.append(KINDS[i]).append(": ").append(n.getClassName()).append(n.isSelected() ? " lit" : "").append('\n');
                assertFalse(KINDS[i] + " is one of three equals, not a tick box (" + n.getClassName() + ")", n.isCheckable());
                assertTrue(KINDS[i] + (i == 0 ? " is lit when the sheet opens" : " is not lit when the sheet opens"), n.isSelected() == (i == 0));
            }
            AccessibilityNodeInfo send = Emu.find("=Send to Studio", 3000);
            assertNotNull("Send to Studio is offered with the video", send);
            log.append("Send to Studio: ").append(send.getClassName()).append('\n');
            assertFalse("Send to Studio is a button, not a fourth tick", send.isCheckable());
            // lane I: beside the go button as the pilot's second action, and the sheet closes by its X (no Cancel row)
            AccessibilityNodeInfo go = Emu.find("=Make the video", 3000);
            assertNotNull("the go button names the video", go);
            AccessibilityNodeInfo cancel = Emu.find("=Cancel", 1200);                  // (the kit's X is the only "Cancel": an image button)
            assertTrue("the sheet closes by its X (the kit's image button) and has no Cancel button", cancel != null && String.valueOf(cancel.getClassName()).endsWith("ImageButton"));
            android.graphics.Rect rs = new android.graphics.Rect(), rg = new android.graphics.Rect();
            send.getBoundsInScreen(rs);
            go.getBoundsInScreen(rg);
            assertTrue("Send to Studio sits beside the go button, not stacked above it (" + rs + " / " + rg + ")",
                    Math.abs(rs.centerY() - rg.centerY()) < rs.height() / 2 && rs.centerX() < rg.centerX());

            Emu.tapText(KINDS[1], 3000);
            Emu.sleep(800);
            shot("2-frame");
            assertTrue("One frame is lit once chosen", Emu.find(KINDS[1], 2000).isSelected());
            assertFalse("the video is no longer lit", Emu.find(KINDS[0], 2000).isSelected());
            AccessibilityNodeInfo see = Emu.find("See-through", 3000);
            assertNotNull("One frame brings its See-through tick", see);
            assertTrue("See-through is a tick box (on/off: what goes in)", see.isCheckable());
            assertNull("Send to Studio goes with the video and the copy, not One frame", Emu.find("=Send to Studio", 1200));

            Emu.tapText(KINDS[2], 3000);
            Emu.sleep(800);
            shot("3-copy");
            assertTrue("the editable copy is lit once chosen", Emu.find(KINDS[2], 2000).isSelected());
            File sent = new File(app.getCacheDir(), "avatar-share");
            File[] old = sent.listFiles();
            if (old != null) for (File f : old) assertTrue("an old share is cleared", f.delete());
            Emu.tapText("=Share the copy", 3000);
            long end = System.currentTimeMillis() + 60_000;
            while (System.currentTimeMillis() < end && (sent.list() == null || sent.list().length == 0)) Emu.sleep(500);
            assertTrue("the copy was made", sent.list() != null && sent.list().length == 1);
            Emu.sleep(5000);
            Emu.shell("input keyevent 4");                                              // out of Android's share sheet
            Emu.sleep(2500);
            Emu.ins().runOnMainSync(() -> call("openExport"));
            assertNotNull("the export sheet opens again", Emu.find(KINDS[0], 30_000));
            Emu.sleep(800);
            shot("4-again");
            assertTrue("it opens on what was made last, the copy", Emu.find(KINDS[2], 2000).isSelected());
            Emu.ins().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
            Emu.sleep(800);
        } finally {
            app.getSharedPreferences("avatar_export", Context.MODE_PRIVATE).edit().clear().commit();
            Log.i(Emu.TAG, log.toString());
            try (java.io.FileWriter w = new java.io.FileWriter(new File(out, "switch.txt"))) {
                w.write(log.toString());
            }
            if (room != null) Emu.ins().runOnMainSync(() -> room.finish());
        }
    }

    private void shot(String name) throws Exception {
        Bitmap s = Emu.screen();
        if (s == null) return;
        Emu.save(s, new File(out, name + ".png"));
        s.recycle();
    }

    private void call(String method) {
        try {
            for (Method m : AvatarRoomActivity.class.getDeclaredMethods()) {
                if (m.getName().equals(method) && m.getParameterTypes().length == 0) {
                    m.setAccessible(true);
                    m.invoke(room);
                    return;
                }
            }
            throw new AssertionError("no method " + method);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }
}
