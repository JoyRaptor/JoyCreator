package cc.joycreator.rooms;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** MusicScape by its icon. Apart from the others: it draws the most, and an emulator that stalls on it ends its class. */
@RunWith(AndroidJUnit4.class)
public class RoomVizTest {
    private final RoomRig rig = new RoomRig();

    @Before public void start() { rig.start(); }

    @After public void end() { rig.end(); }

    @Test public void inAndOut() { rig.inAndOut(HomeRoom.VIZ); }
}
