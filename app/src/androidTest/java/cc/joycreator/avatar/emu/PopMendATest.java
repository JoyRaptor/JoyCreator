package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** SCRATCH, not to land: words in a look with parts of the mend on ({@link PopSlow}). */
@RunWith(AndroidJUnit4.class)
public class PopMendATest extends PopSlow {
    @Test
    public void timed() throws Exception {
        both("asis", "Dark Steel", "TEST words", "BEST words");
        both("1+2+3", "Dark Steel", "TEST words", "BEST words");
        sum();
    }
}
