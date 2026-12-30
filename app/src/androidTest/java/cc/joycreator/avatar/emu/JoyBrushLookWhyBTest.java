package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Measures only. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushLookWhyBTest extends JoyBrushLookWhy {
    @Test
    public void times() throws Exception {
        newDrawing("jb-look-why-b");
        popUp();
        cc.joycreator.textlab.LookQuiet.hold("why", true);
        Emu.sleep(60_000);
        time("the pop-up open, the little pictures held");
        bot(android.view.View.INVISIBLE);
        time("the same, Joybot out of sight");
        bot(android.view.View.VISIBLE);
        time("the same, Joybot in sight again");
        cc.joycreator.textlab.LookQuiet.hold("why", false);
        shot("end");
        java.nio.file.Files.write(new java.io.File(out, "log.txt").toPath(), log.toString().getBytes("UTF-8"));
        end();
    }

    private void bot(int seen) {
        Emu.ins().runOnMainSync(() -> { for (android.view.View w : android.view.inspector.WindowInspector.getGlobalWindowViews()) set(w, seen); });
    }

    private static void set(android.view.View v, int seen) {
        if (v instanceof com.fadcam.ui.dialogkit.DialogJoybot) { v.setVisibility(seen); return; }
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) set(((android.view.ViewGroup) v).getChildAt(i), seen);
    }
}
