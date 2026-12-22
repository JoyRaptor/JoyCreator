package cc.joycreator.mash;

import static org.junit.Assert.assertNull;

import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

/** A toddler in the Avatar room ({@link Mash}). */
@RunWith(AndroidJUnit4.class)
public class MashAvatarTest {
    @Test
    public void mash() throws Exception {
        Assume.assumeTrue("SKIPPED: emulators only", Mash.emulator());
        assertNull(new Mash("avatar", new Intent(Mash.ctx(), cc.joycreator.avatar.AvatarRoomActivity.class), Mash.seed(1)).run(12));
    }
}
