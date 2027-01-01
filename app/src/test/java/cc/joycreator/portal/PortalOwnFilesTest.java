package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.File;

/** Where a phone's storage begins, and how far a picture is halved before it is made small. */
public class PortalOwnFilesTest {

    @Test
    public void theTopOfEachStorage() {
        assertEquals(new File("/storage/emulated/0"),
                PortalOwnFiles.top(new File("/storage/emulated/0/Android/data/some.app/files")));
        assertEquals(new File("/storage/1A2B-3C4D"),
                PortalOwnFiles.top(new File("/storage/1A2B-3C4D/Android/data/some.app/files")));
        assertNull("a card that is not ready", PortalOwnFiles.top(null));
        assertNull(PortalOwnFiles.top(new File("/Android/data")));
        assertNull(PortalOwnFiles.top(new File("/data/user/0/some.app/files")));
    }

    @Test
    public void whatSeveralFilesHaveInCommon() {
        assertEquals("image/png", PortalOwnFiles.common("image/png", "image/png"));
        assertEquals("image/*", PortalOwnFiles.common("image/png", "image/jpeg"));
        assertEquals("image/*", PortalOwnFiles.common("image/*", "image/jpeg"));
        assertEquals("*/*", PortalOwnFiles.common("image/*", "video/mp4"));
        assertEquals("*/*", PortalOwnFiles.common("*/*", "image/png"));
    }

    @Test
    public void neverSmallerThanAsked() {
        assertEquals(1, PortalOwnFiles.sample(300, 240));
        assertEquals(2, PortalOwnFiles.sample(480, 240));
        assertEquals(16, PortalOwnFiles.sample(4032, 240));
        assertEquals("a file that is no picture", 1, PortalOwnFiles.sample(-1, 240));
    }
}
