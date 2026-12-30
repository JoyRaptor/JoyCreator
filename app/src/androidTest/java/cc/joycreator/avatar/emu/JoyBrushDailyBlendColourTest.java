package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** The blend modes of contrast and of colour, on two photos. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushDailyBlendColourTest extends JoyBrushBlends {
    @Test
    public void contrastAndColour() throws Exception {
        inEach("jb-daily-blend-colour", new String[]{"Soft light", "Hard light", "Vivid light", "Linear light", "Pin light", "Hard mix", "Hue", "Saturation", "Colour", "Luminosity"});
    }
}
