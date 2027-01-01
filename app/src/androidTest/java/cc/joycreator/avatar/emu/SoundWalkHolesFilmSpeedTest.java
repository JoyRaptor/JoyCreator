package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** STATE: the films of {@link SoundWalkHolesTest} faster and slower, each click against its picture. Its own class: one may take a quarter of an hour on the emulator. */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkHolesFilmSpeedTest {
    @Test public void filmSpeeds() throws Exception { SoundWalkHolesTest.films("holes-film-speed", false, true, 1.5f, 0.5f); }
}