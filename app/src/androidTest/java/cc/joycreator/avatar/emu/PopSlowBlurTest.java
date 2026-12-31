package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** SCRATCH, not to land: plain letters with and without the blur behind, for an Android that has it ({@link PopSlow}). */
@RunWith(AndroidJUnit4.class)
public class PopSlowBlurTest extends PopSlow {
    @Test
    public void timed() throws Exception {
        both("asis", null, "TEST words", "BEST words");
        both("back", null, "TEST words", "BEST words");
        both("back", null, "TEST words", "BEST words");
        both("asis", null, "TEST words", "BEST words");
        sum();
    }
}
