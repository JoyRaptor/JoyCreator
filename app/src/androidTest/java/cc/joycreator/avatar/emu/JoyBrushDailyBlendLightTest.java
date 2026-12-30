package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** The blend modes that darken, lighten and take away, on two photos. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyBlendLightTest extends JoyBrushBlends {
    @Test
    public void darkerLighterAndDifference() throws Exception {
        inEach("jb-daily-blend-light", new String[]{"Colour burn", "Linear burn", "Darker colour", "Colour dodge", "Add", "Lighter colour", "Exclusion", "Subtract", "Divide", "Erase below"});
    }
}
