package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** MusicScapeEdgeTest's last case, in a class of its own: a built-in look changed while the folder holds the person's own copy of it. */
@RunWith(AndroidJUnit4.class)
public class MusicScapeCopyEdgeTest extends MusicScapeEdgeTest {
    @Test
    @Override
    public void musicScapeEdges() throws Exception { copies(); }
}
