package com.fadcam.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AppProcessTest {
    @Test
    public void onlyTheExportsProcessIsNotTheApp() {
        assertTrue(AppProcess.isMain("cc.joycreator.app", "cc.joycreator.app"));
        assertFalse(AppProcess.isMain("cc.joycreator.app:export", "cc.joycreator.app"));
        assertTrue("not told: the app's chores still run", AppProcess.isMain((String) null, "cc.joycreator.app"));
        assertTrue(AppProcess.isMain("", "cc.joycreator.app"));
    }
}
