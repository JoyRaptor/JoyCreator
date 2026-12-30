package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Measures only. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushLookWhyATest extends JoyBrushLookWhy {
    @Test
    public void times() throws Exception {
        newDrawing("jb-look-why-a");
        time("nothing else");
        time("nothing else, again");
        popUp();
        time("the little pictures being drawn");
        log.append("little pictures: ").append(little().length).append('\n');
        shot("end");
        java.nio.file.Files.write(new java.io.File(out, "log.txt").toPath(), log.toString().getBytes("UTF-8"));
        end();
    }
}
