package cc.joycreator.rooms;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Joy Brush by its icon. Apart from the others: after Text Lab, whose video is still being made, an emulator cannot draw it in time. */
@RunWith(AndroidJUnit4.class)
public class RoomBrushTest {
    private final RoomRig rig = new RoomRig();

    @Before public void start() { rig.start(); }

    @After public void end() { rig.end(); }

    @Test public void inAndOut() { rig.inAndOut(HomeRoom.JOYBRUSH); }
}
