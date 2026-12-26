package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PortalAutoTest {

    private static final String US = "com.example.ours";
    private static final String OLD = "E/ClipboardService( 1234): Denying clipboard access to " + US
            + ", application is not in focus neither is a system service for user 0";

    @Test
    public void ourRefusalIsTheSign() {
        assertTrue(PortalAutoRules.refusal(OLD, US));
        assertTrue(PortalAutoRules.refusal(OLD.replace("neither is", "nor is it"), US));
    }

    @Test
    public void anotherAppsAndBrokenLinesAreNot() {
        assertFalse(PortalAutoRules.refusal(OLD.replace(US, "com.example.other"), US));
        assertFalse(PortalAutoRules.refusal(OLD.replace(US, US + ".more"), US));
        assertFalse(PortalAutoRules.refusal(OLD.replace("ClipboardService", "Elsewhere"), US));
        assertFalse(PortalAutoRules.refusal(OLD.substring(0, 60), US));
        assertFalse(PortalAutoRules.refusal("--------- beginning of system", US));
        assertFalse(PortalAutoRules.refusal("", US));
        assertFalse(PortalAutoRules.refusal(null, US));
    }

    @Test
    public void onlyVersionsThatDoNotAsk() {
        assertFalse(PortalAutoRules.supported(28));
        assertTrue(PortalAutoRules.supported(29));
        assertTrue(PortalAutoRules.supported(32));
        assertFalse(PortalAutoRules.supported(33));
    }

    @Test
    public void onceASecondAndOncePerCopy() {
        PortalAutoRules rules = new PortalAutoRules();
        assertEquals(0, rules.signal(10_000, false));
        assertEquals(-1, rules.signal(10_001, false));          // one is already waiting
        rules.opened(10_000);
        assertEquals(700, rules.signal(10_300, false));
        rules.opened(11_000);
        assertTrue(rules.take(5));
        assertFalse(rules.take(5));
        assertTrue(rules.take(6));
        assertTrue(rules.take(0));                              // unknown time: the engine decides
        assertTrue(rules.take(0));
    }

    @Test
    public void lockedOwnAndSecretAreLeftAlone() {
        PortalAutoRules rules = new PortalAutoRules();
        assertEquals(-1, rules.signal(10_000, true));
        rules.ours(20_000);
        assertEquals(-1, rules.signal(21_000, false));
        assertEquals(0, rules.signal(20_000 + PortalAutoRules.OWN_MS, false));
        assertEquals(PortalCopyRules.Kind.SECRET,
                PortalCopyRules.sort(true, null, false, true, 7, 0, true));
    }
}
