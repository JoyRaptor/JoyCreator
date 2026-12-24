package cc.joycreator.avatar.emu;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Store pictures on a tablet: {@link StoreScreens}. */
@RunWith(AndroidJUnit4.class)
public class StoreWideTitleScreenTest extends StoreScreens {
    @Test public void pictures() throws Exception { tablet(); titles(); }
}
