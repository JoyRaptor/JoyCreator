package cc.joycreator.rooms;

import static cc.joycreator.rooms.RoomRig.main;
import static cc.joycreator.rooms.RoomRig.press;
import static cc.joycreator.rooms.RoomRig.until;
import static cc.joycreator.rooms.RoomRig.words;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.MainActivity;
import com.fadcam.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** A finger held on a room's name in the lobby offers its icon, and the phone asks. */
@RunWith(AndroidJUnit4.class)
public class RoomHoldTest {
    private final RoomRig rig = new RoomRig();

    @Before public void start() { com.fadcam.ui.lobby.comic.OldLobby.open(); rig.start(); }

    @After public void end() { com.fadcam.ui.lobby.comic.OldLobby.back(); rig.end(); }

    private static View word(View v, int room) {
        if (Integer.valueOf(room).equals(v.getTag(R.id.lobby_marquee))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View w = word(((ViewGroup) v).getChildAt(i), room);
            if (w != null) return w;
        }
        return null;
    }

    @Test public void holdingARoomsNameOffersItsIcon() {
        rig.appIcon();
        MainActivity m = rig.waitFor(MainActivity.class);
        SystemClock.sleep(3500);
        View name = main(() -> word(m.getWindow().getDecorView(), 0));
        assertNotNull("the first room's name", name);
        int page = main(m::getCurrentFragmentPosition);
        main(name::performLongClick);
        String put = rig.app.getString(R.string.home_page_put);
        until("the offer", 6000, () -> words(put) != null);
        rig.shot("lobby_hold");
        assertEquals("still in the lobby", page, (int) main(m::getCurrentFragmentPosition));
        assertTrue(press(words(put)));
        SystemClock.sleep(4000);
        rig.shot("lobby_hold_question");
        assertTrue("the phone asks", rig.front == null || words("Add automatically", "ADD AUTOMATICALLY") != null);
    }
}
