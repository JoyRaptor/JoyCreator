package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * {@link JoybotBadgeTest} for MusicScape. Alone, on a fresh phone: drawn without a graphics chip its moving picture holds a cloud phone
 * up for half a minute, and Android then ends whichever room is touched next.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotBadgeMusicScapeTest {
    @Test public void musicScape() throws Exception {
        JoybotBadgeTest t = new JoybotBadgeTest();
        t.roomOpensHim("com.fadcam.vislab.room.VisLabActivity");
        t.done();
    }
}
