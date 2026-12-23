package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** MusicScape's two buttons on the picture: {@link RoomPicks}. */
@RunWith(AndroidJUnit4.class)
public class MusicPicksTest extends RoomPicks {
    @Test
    public void picks() throws Exception { onThePicture(); }
}
