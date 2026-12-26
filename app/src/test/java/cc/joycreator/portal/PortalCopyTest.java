package cc.joycreator.portal;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** What joins the omniclip from this phone, and the shape of this phone's picture. */
public class PortalCopyTest {

    private static PortalCopyRules.Kind sort(boolean secret, String label, boolean picture, boolean text, long stamp,
                                             boolean byItself) {
        return PortalCopyRules.sort(secret, label, picture, text, stamp, 7, byItself);
    }

    @Test
    public void aSecretCopyIsNeverTaken() {
        assertEquals(PortalCopyRules.Kind.SECRET, sort(true, null, false, true, 1, true));
        assertEquals(PortalCopyRules.Kind.SECRET, sort(true, null, true, true, 1, false));
    }

    @Test
    public void byItselfPortalLeavesOutItsOwnAndWhatItAlreadyAdded() {
        assertEquals(PortalCopyRules.Kind.OWN, sort(false, "Joy Portal", false, true, 1, true));
        assertEquals(PortalCopyRules.Kind.SEEN, sort(false, null, false, true, 7, true));
        assertEquals(PortalCopyRules.Kind.TEXT, sort(false, null, false, true, 8, true));
        assertEquals(PortalCopyRules.Kind.TEXT, sort(false, null, false, true, 0, true));
    }

    @Test
    public void asksForByHandAlwaysGo() {
        assertEquals(PortalCopyRules.Kind.TEXT, sort(false, "Joy Portal", false, true, 7, false));
        assertEquals(PortalCopyRules.Kind.PICTURE, sort(false, null, true, false, 7, false));
        assertEquals(PortalCopyRules.Kind.EMPTY, sort(false, null, false, false, 8, false));
    }

    @Test
    public void thePhonesPictureHasTheScreensShape() {
        assertArrayEquals(new int[]{750, 0, 500, 1000}, PortalCopyRules.crop(2000, 1000, 1080, 2160));
        assertArrayEquals(new int[]{0, 500, 1000, 2000}, PortalCopyRules.crop(1000, 3000, 1080, 2160));
    }

    @Test
    public void onlyThePictureEventNamesAFile() {
        assertEquals("/a.png", PortalClip.picture("{\"name\":\"paste_picture\",\"data\":{\"path\":\"/a.png\"}}"));
        assertEquals(null, PortalClip.picture("{\"name\":\"job\",\"data\":{\"path\":\"/a.png\"}}"));
    }
}
