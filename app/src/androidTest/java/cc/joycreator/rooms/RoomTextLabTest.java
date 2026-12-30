package cc.joycreator.rooms;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Text Lab by its icon. Apart from the others: left, it makes its clip for the lobby, which holds an emulator up for a minute. */
@RunWith(AndroidJUnit4.class)
public class RoomTextLabTest {
    private final RoomRig rig = new RoomRig();

    @Before public void start() { rig.start(); }

    @After public void end() { rig.end(); }

    @Test public void inAndOut() { rig.inAndOut(HomeRoom.TEXTLAB); }
}
