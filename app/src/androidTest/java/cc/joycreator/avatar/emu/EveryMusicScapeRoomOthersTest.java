package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** The looks {@link EveryMusicScapeRoomTest} leaves to it: every second one, from the second. */
// ("MusicScape" in this class's name is what has the cloud run wait for a slow picture: avatar-emulator.yml marks such a class as being debugged.)
@RunWith(AndroidJUnit4.class)
public class EveryMusicScapeRoomOthersTest extends EveryMusicScapeRoomTest {
    @Test
    @Override
    public void musicRooms() throws Exception { rooms(1, "every-music-room-others"); }
}
