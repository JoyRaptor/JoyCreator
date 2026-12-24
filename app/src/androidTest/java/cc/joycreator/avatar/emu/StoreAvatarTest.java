package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Store pictures of Topps: {@link StoreScreens}. */
@RunWith(AndroidJUnit4.class)
public class StoreAvatarTest extends StoreScreens {
    @Test public void pictures() throws Exception { topps(); }
}
