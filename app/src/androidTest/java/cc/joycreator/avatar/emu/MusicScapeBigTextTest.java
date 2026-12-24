package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.SeekBar;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.vislab.room.VisLabActivity;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * ACC-1f: MusicScape's Edit drawer, all four tabs, at the phone's biggest text. The cloud emulator stalls while the look
 * plays, so the look rests while the drawer is read. Writes the pictures and what a screen reader is told, for
 * {@code python tools/cloud/emulator/access_faults.py <folder>}: files/avatar-emu/musicscape-big.
 */
@RunWith(AndroidJUnit4.class)
public class MusicScapeBigTextTest extends EdgeChecks {
    @After public void usualText() { Emu.shell("settings put system font_scale 1.0"); }

    @Test public void slidersReadAtTheBiggestText() throws Exception {
        out = Emu.dir("musicscape-big");
        Emu.turn();
        if (emulator()) {
            Emu.shell("wm size 540x1110");
            Emu.shell("wm density 157");
        }
        Emu.shell("settings put system font_scale 2.0");
        Emu.sleep(5000);
        VisLabActivity v = open(VisLabActivity.class, new Intent().putExtra("vislab_look", "sound-city"));
        Emu.sleep(5000);
        RoomPicks.still(v);
        tell("room");
        ui(() -> call(v, "setDrawer", true));
        Emu.sleep(2500);
        View panel = (View) get(v, "panel");
        String[] tabs = {app.getString(com.fadcam.R.string.vl_knob_tab_layers), app.getString(com.fadcam.R.string.vl_knob_tab_finish),
                app.getString(com.fadcam.R.string.vl_knob_tab_echo), app.getString(com.fadcam.R.string.vl_knob_tab_colours)};
        for (int i = 0; i < tabs.length; i++) {
            int n = i;
            step(tabs[i], () -> {
                ui(() -> ((ViewGroup) get(panel, "tabs")).getChildAt(n).performClick());
                Emu.sleep(1500);
                View scroll = find(panel, x -> x instanceof android.widget.ScrollView && x.isShown());
                int bars = 0;
                for (int page = 1; page <= 14; page++) {
                    tell("tab" + (n + 1) + "_" + page);
                    if (scroll == null || !ui(() -> scroll.canScrollVertically(1))) break;
                    ui(() -> { scroll.scrollBy(0, scroll.getHeight() * 3 / 4); return null; });
                    Emu.sleep(900);
                }
                java.util.List<View> all = new java.util.ArrayList<>();
                find(panel, x -> { if (x instanceof SeekBar) all.add(x); return false; });
                int nameless = 0;
                for (View s : all) if (s.getContentDescription() == null || s.getContentDescription().length() == 0) nameless++;
                check(nameless == 0, tabs[n] + ": " + all.size() + " sliders, " + nameless + " with no name");
                java.util.List<String> broken = new java.util.ArrayList<>();
                find(panel, x -> {
                    if (x instanceof android.widget.TextView && x.isShown() && ((android.widget.TextView) x).getLineCount() > 1
                            && String.valueOf(((android.widget.TextView) x).getText()).matches("-?[0-9.]+")) broken.add("" + ((android.widget.TextView) x).getText());
                    return false;
                });
                check(broken.isEmpty(), tabs[n] + ": every number is on one line " + broken);
            });
        }
        step("a slider moves", () -> {
            ui(() -> ((ViewGroup) get(panel, "tabs")).getChildAt(1).performClick());
            Emu.sleep(1500);
            Rect r = new Rect();
            SeekBar s = (SeekBar) find(panel, x -> x instanceof SeekBar && x.isShown() && x.isEnabled() && x.getGlobalVisibleRect(r) && r.height() >= x.getHeight());
            s.getGlobalVisibleRect(r);
            int was = s.getProgress();
            float to = was > s.getMax() / 2 ? .2f : .8f;
            Emu.drag(r.left + r.width() * (float) was / s.getMax(), r.centerY(), r.left + r.width() * to, r.centerY(), 500, 100);
            Emu.sleep(1200);
            check(s.getProgress() != was, "a finger moves " + s.getContentDescription() + ": " + was + " to " + s.getProgress());
            tell("moved");
        });
        ui(() -> { v.finish(); return null; });
        assertEquals(log.toString(), 0, fails);
    }

    /** The picture, and the views as a screen reader is told of them. */
    private void tell(String name) throws Exception {
        shot(name);
        java.lang.reflect.Method m = Class.forName("com.fadcam.debug.ViewTreeDump").getDeclaredMethod("dumpTo", Context.class, String.class, boolean.class, boolean.class);
        m.setAccessible(true);
        String said = String.valueOf(ui(() -> m.invoke(null, app, name + ".xml", true, true)));
        if (!"ok".equals(said)) { check(false, name + " not read: " + said); return; }
        File to = new File(out, "access");
        to.mkdirs();
        Files.copy(new File(app.getFilesDir(), "viewtree/" + name + ".xml").toPath(), new File(to, name + ".xml").toPath(), StandardCopyOption.REPLACE_EXISTING);
    }
}
