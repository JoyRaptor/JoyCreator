package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.view.View;

import androidx.test.core.app.ActivityScenario;

import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.studio.JoyFolderSetupActivity;

/** A second, empty folder on the emulator, chosen in place of the one in use by the app's own "Use a different folder" and Android's picker. */
public final class JoyFolderAnother {
    private JoyFolderAnother() { }

    private static final String CANNOT = "Can\u2019t use this folder";

    public static void choose(Context app, String name) throws Exception {
        assertTrue("a real phone: its folder is its owner's to choose, nothing is tapped", cc.joycreator.ScreenSize.emulator());
        Uri had = JoyFolderHome.treeUri(app);
        Emu.shell("mkdir -p /sdcard/" + name);
        try (ActivityScenario<JoyFolderSetupActivity> s = ActivityScenario.launch(JoyFolderSetupActivity.class)) {
            Emu.sleep(3000);
            s.onActivity(a -> button(a.getWindow().getDecorView(), "Use a different folder").performClick());
            Emu.clickText("Choose the new folder", 10_000);   // it says first what is copied
            Emu.sleep(2500);
            Emu.find(name, 60_000);
            Emu.sleep(1500);
            // until the folder is open the top of storage shows, which cannot be chosen; each way in is tried in turn (FolderChangeTest)
            for (String way : new String[]{"click", "press", "keys"}) {
                if (Emu.find(CANNOT, 500) == null) break;
                if (way.equals("click")) Emu.clickText(name, 15_000);
                else if (way.equals("press")) {
                    float[] c = Emu.centreOf(name, 5000);
                    if (c != null) Emu.shell("input touchscreen swipe " + (int) c[0] + " " + (int) c[1] + " " + (int) c[0] + " " + (int) c[1] + " 180");
                } else for (int i = 0; i < 14 && Emu.find(CANNOT, 200) != null; i++) {   // a row low on the screen lies under the picker's own bar
                    Emu.shell("input keyevent 61");
                    if (Emu.focusedSays(name)) { Emu.shell("input keyevent 66"); break; }
                }
                for (int i = 0; i < 12 && Emu.find(CANNOT, 300) != null; i++) Emu.sleep(300);
            }
            if (Emu.find(CANNOT, 500) != null) throw new AssertionError("NOTHING PROVEN: the picker does not open " + name);
            Emu.sleep(1000);
            boolean asked = false;
            for (int i = 0; i < 3 && !asked; i++) {
                if (i == 0 || Emu.find("Use this folder", 1000) != null) Emu.clickText("Use this folder", 10_000);
                asked = Emu.find("=Allow", 10_000) != null;
            }
            Emu.clickText("=Allow", 5000);
            for (int i = 0; i < 60 && (had == null || had.equals(JoyFolderHome.treeUri(app)) || !JoyFolderHome.isReachable(app)); i++) Emu.sleep(500);
            Emu.sleep(5000);   // its first list, and the projects copied into it
        }
        Uri now = JoyFolderHome.treeUri(app);
        assertTrue("NOTHING PROVEN: " + name + " was not chosen, the folder is " + now, now != null && !now.equals(had) && now.toString().endsWith(name) && JoyFolderHome.isReachable(app));
    }

    private static View button(View v, String says) {
        View b = find(v, says);
        if (b == null) throw new AssertionError("NOTHING PROVEN: no button '" + says + "'");
        return b;
    }

    private static View find(View v, String says) {
        if (v instanceof android.widget.TextView && says.contentEquals(((android.widget.TextView) v).getText())) return v;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) {
            View hit = find(((android.view.ViewGroup) v).getChildAt(i), says);
            if (hit != null) return hit;
        }
        return null;
    }
}