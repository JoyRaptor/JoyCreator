package cc.joycreator.portal;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PortalStayTest {

    @Test
    public void theEngineStopsOnlyWhenNobodyNeedsIt() {
        assertTrue(PortalStayRules.stopEngine(0, false, false));
        assertFalse(PortalStayRules.stopEngine(1, false, false));
        assertFalse(PortalStayRules.stopEngine(0, true, false));
        assertFalse(PortalStayRules.stopEngine(0, false, true));
    }

    @Test
    public void itRestsOnlyWhenKeptAndUnwatched() {
        assertTrue(PortalStayRules.rest(0, true));
        assertFalse(PortalStayRules.rest(1, true));
        assertFalse(PortalStayRules.rest(0, false));
    }
}
