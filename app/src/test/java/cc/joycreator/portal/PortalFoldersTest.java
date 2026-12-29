package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** From what Android's folder chooser says to a real place. */
public class PortalFoldersTest {

    private static final String MAIN = "/storage/emulated/0";

    @Test
    public void placesOnThisPhone() {
        assertEquals(MAIN + "/Art/Sea", PortalFolders.path("primary:Art/Sea", MAIN));
        assertEquals(MAIN, PortalFolders.path("primary:", MAIN));
        assertEquals(MAIN + "/Documents/Notes", PortalFolders.path("home:Notes", MAIN));
        assertEquals("/storage/1A2B-3C4D/Art", PortalFolders.path("1A2B-3C4D:Art", MAIN));
        assertEquals(MAIN + "/a:b", PortalFolders.path("primary:a:b", MAIN));
    }

    @Test
    public void nothingElse() {
        for (String id : new String[]{null, "", "Art", ":Art", "primary:../../data", "primary:Art/..", "../x:Art",
                "cloud drive:Art"}) {
            assertNull(id, PortalFolders.path(id, MAIN));
        }
    }

    @Test
    public void onlySmallFilesOnMobileData() {
        assertTrue(PortalFolders.pace(true).contains("\"small\""));
        assertTrue(PortalFolders.pace(false).contains("\"full\""));
    }
}
