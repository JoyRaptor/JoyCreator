package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;

/** What the phone comes back for, after the app is gone. */
public class PortalReturnTest {

    @Rule public final TemporaryFolder tmp = new TemporaryFolder();

    @Test
    public void anUnfinishedTransferIsRememberedByTheNextProcess() throws IOException {
        File file = new File(tmp.newFolder(), "unfinished");
        PortalUnfinished first = new PortalUnfinished(file);
        assertTrue(first.note("ab12", "moving", 1000));
        assertFalse(first.note("ab12", "waiting", 2000));
        assertFalse(first.note("copy-1", "moving", 1000));
        assertTrue(new PortalUnfinished(file).waiting(3000));
        assertTrue(new PortalUnfinished(file).note("ab12", "done", 4000));
        assertFalse(new PortalUnfinished(file).waiting(5000));
    }

    @Test
    public void itLooksLessAndLessOftenAndGivesUpAfterTwoDays() throws IOException {
        long last = 0;
        for (int i = 0; i < 12; i++) {
            assertTrue(PortalUnfinished.delayMs(i) >= last);
            last = PortalUnfinished.delayMs(i);
        }
        assertEquals(60_000, PortalUnfinished.delayMs(0));
        assertEquals(3_600_000, PortalUnfinished.delayMs(99));
        PortalUnfinished u = new PortalUnfinished(new File(tmp.newFolder(), "u"));
        u.note("a", "waiting", 0);
        assertTrue(u.waiting(PortalUnfinished.GIVE_UP_MS));
        assertFalse(u.waiting(PortalUnfinished.GIVE_UP_MS + 1));
    }
}
