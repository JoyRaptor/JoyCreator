package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE: the sound of the films of {@link SoundWalkHolesTest} faster and slower. Its own class: one may take a quarter of an hour on the emulator. */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkHolesSpeedTest {
    @Test public void speeds() throws Exception { SoundWalkHolesTest.films("holes-speed", true, false, 1.5f, 0.5f); }
}