package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;

import androidx.appcompat.app.AlertDialog;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.google.android.material.checkbox.MaterialCheckBox;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.studio.ActFromVideoSheet;
import cc.joycreator.avatar.studio.ActingRun;

import static org.junit.Assert.assertTrue;

/**
 * STY-b (12-22): Studio's "Act from video" sheet (a character copies a video's face) draws its ticks with the app's one tick box
 * (SheetKit.tickBox: a solid cyan box, the tick cut out), not a plain Android check box. The sheet is opened over the Avatar room
 * with one video and one sound to choose from; every tick in it must be the tick box. Picture: files/avatar-emu/sty-b/act-sheet.png.
 */
@RunWith(AndroidJUnit4.class)
public class AvatarActSheetTickTest {
    private final StringBuilder log = new StringBuilder();
    private int fails;

    private void check(boolean ok, String what) {
        String line = (ok ? "PASS  " : "FAIL  ") + what;
        Log.i(Emu.TAG, line);
        log.append(line).append('\n');
        if (!ok) fails++;
    }

    @Test
    public void actFromVideoTicksAreTheTickBox() throws Exception {
        File out = Emu.dir("sty-b");
        Context app = Emu.ins().getTargetContext();
        app.startActivity(new Intent(app, AvatarRoomActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        Emu.sleep(4000);
        AvatarRoomActivity room = Emu.resumed(AvatarRoomActivity.class, 60_000);
        Emu.sleep(4000);
        Emu.closeFirstRunDoor(room);
        Constructor<ActingRun.Choice> mk = ActingRun.Choice.class.getDeclaredConstructor(String.class, String.class, boolean.class);
        mk.setAccessible(true);
        List<ActingRun.Choice> choices = new ArrayList<>();
        choices.add(mk.newInstance("v1", "TEST video", false));
        choices.add(mk.newInstance("s1", "TEST sound", true));
        AlertDialog[] d = new AlertDialog[1];
        Emu.ins().runOnMainSync(() -> d[0] = ActFromVideoSheet.show(room, new SpriteOverlayItem("test-item", "test-sheet"), choices,
                new ActFromVideoSheet.Host() {
                    @Override public void readActing(SpriteOverlayItem item, cc.joycreator.avatar.studio.Acting.Plan plan) { }
                    @Override public void bakeActing(SpriteOverlayItem item, cc.joycreator.avatar.studio.Acting.Plan plan) { }
                }));
        Emu.sleep(1500);
        List<CheckBox> boxes = new ArrayList<>();
        Emu.ins().runOnMainSync(() -> collect(d[0].getWindow().getDecorView(), boxes));
        int plain = 0;
        for (CheckBox b : boxes) if (!(b instanceof MaterialCheckBox)) plain++;
        check(boxes.size() >= 3, "the sheet has its ticks (" + boxes.size() + ": the video's face parts, the sound's lips, Keep)");
        check(plain == 0, "every tick is the app's tick box (" + plain + " plain check boxes)");
        if (!boxes.isEmpty()) {                       // ticked, the box is solid cyan with the tick cut out (unticked looks the same either way)
            Emu.ins().runOnMainSync(() -> boxes.get(0).setChecked(true));
            Emu.sleep(600);
        }
        Emu.save(Emu.screen(), new File(out, "act-sheet.png"));
        Emu.ins().runOnMainSync(() -> d[0].dismiss());
        Emu.sleep(500);
        Emu.ins().runOnMainSync(room::finish);
        try (FileOutputStream o = new FileOutputStream(new File(out, "log.txt"))) { o.write(log.toString().getBytes(StandardCharsets.UTF_8)); }
        assertTrue(log.toString(), fails == 0);
    }

    private static void collect(View v, List<CheckBox> into) {
        if (v instanceof CheckBox) into.add((CheckBox) v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collect(((ViewGroup) v).getChildAt(i), into);
    }
}
