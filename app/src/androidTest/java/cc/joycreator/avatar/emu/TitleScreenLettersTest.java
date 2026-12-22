package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * Words TitleScreen drew wrong or fell over (the 12-22 bug hunt): Hebrew, Arabic, an emoji, two directions in one line,
 * 300 letters. Each is compared with Android's own drawing of it. Pictures: files/avatar-emu/titlescreen-letters/*.png.
 */
@RunWith(AndroidJUnit4.class)
public class TitleScreenLettersTest extends TitleScreenEdgeTest {
    @Test
    @Override
    public void titleScreenEdges() throws Exception { letters(); }
}
