package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** The three lobby boxes and their buttons: {@link RoomPicks}. */
@RunWith(AndroidJUnit4.class)
public class LobbyPicksTest extends RoomPicks {
    @Test
    public void picks() throws Exception { lobbyBoxes(); }
}
