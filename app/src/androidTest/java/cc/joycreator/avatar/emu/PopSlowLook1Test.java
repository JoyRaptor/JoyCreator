package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** SCRATCH, not to land: words in a look ({@link PopSlow}). */
@RunWith(AndroidJUnit4.class)
public class PopSlowLook1Test extends PopSlow {
    @Test
    public void timed() throws Exception {
        both("asis", "Dark Steel", "TEST words", "BEST words");
        both("bot+quiet", "Dark Steel", "TEST words", "BEST words");
        both("anew", "Dark Steel", "TEST words", "BEST words");
        sum();
    }
}
