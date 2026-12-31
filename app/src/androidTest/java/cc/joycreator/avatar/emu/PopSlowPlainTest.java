package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** SCRATCH, not to land: plain letters, every way twice, there and back again ({@link PopSlow}). */
@RunWith(AndroidJUnit4.class)
public class PopSlowPlainTest extends PopSlow {
    @Test
    public void timed() throws Exception {
        String[] ways = {"asis", "bot", "back", "bot+back", "kept"};
        for (String w : ways) both(w, null, "TEST words", "BEST words");
        for (int i = ways.length - 1; i >= 0; i--) both(ways[i], null, "TEST words", "BEST words");
        sum();
    }
}
