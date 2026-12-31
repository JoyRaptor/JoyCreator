package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** SCRATCH, not to land: plain letters, there and back again ({@link PopSlow}). */
@RunWith(AndroidJUnit4.class)
public class PopSlowPlainTest extends PopSlow {
    @Test
    public void timed() throws Exception {
        both("asis", null, "TEST words", "BEST words");
        both("anew", null, "TEST words", "BEST words");
        both("bot", null, "TEST words", "BEST words");
        both("bot", null, "TEST words", "BEST words");
        both("anew", null, "TEST words", "BEST words");
        both("asis", null, "TEST words", "BEST words");
        sum();
    }
}
