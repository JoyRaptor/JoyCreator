package cc.joycreator.mash;

import static org.junit.Assert.assertNull;

import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

/** A toddler in MusicScape ({@link Mash}). */
@RunWith(AndroidJUnit4.class)
public class MashMusicScapeTest {
    @Test
    public void mash() throws Exception {
        Assume.assumeTrue("SKIPPED: emulators only", Mash.emulator());
        assertNull(new Mash("musicscape", new Intent(Mash.ctx(), com.fadcam.vislab.room.VisLabActivity.class), Mash.seed(1)).run(12));
    }
}
