package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** SCRATCH, not to land: words in a look, two of the ways ({@link PopSlow}). */
@RunWith(AndroidJUnit4.class)
public class PopSlowLook2Test extends PopSlow {
    @Test
    public void timed() throws Exception {
        both("back", "Dark Steel", "TEST words", "BEST words");
        both("bot+back", "Dark Steel", "TEST words", "BEST words");
        sum();
    }
}
