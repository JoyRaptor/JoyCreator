package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** MusicScapeEdgeTest's looks through a rename in the Library, a damaged file and a full phone. (It fills the phone: only ever run on an emulator.) */
@RunWith(AndroidJUnit4.class)
public class MusicScapeKeptTest extends MusicScapeEdgeTest {
    @Test
    @Override
    public void musicScapeEdges() throws Exception { kept(); }
}
