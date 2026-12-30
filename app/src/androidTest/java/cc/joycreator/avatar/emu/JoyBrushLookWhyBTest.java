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
        Emu.sleep(20_000);
        time("the pop-up open, the little pictures held");
        cc.joycreator.textlab.LookQuiet.hold("why", false);
        allDrawn();
        time("the pop-up open, the little pictures done, the marked one moving");
        shot("end");
        java.nio.file.Files.write(new java.io.File(out, "log.txt").toPath(), log.toString().getBytes("UTF-8"));
        end();
    }
}
