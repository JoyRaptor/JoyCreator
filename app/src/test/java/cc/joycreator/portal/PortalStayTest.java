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
}
