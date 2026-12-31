package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.junit.Test;

import java.util.List;

/** The live screen's top bar: whom the name offers to jump to, and how loud a slide on the ear makes it. */
public class PortalLiveBarTest {

    @Test public void onlyHisOthersAndThoseThatAreHereFirst() throws Exception {
        List<PortalJump.Other> to = PortalJump.others(new JSONArray("[{\"id\":\"a\",\"name\":\"This\",\"mine\":true,\"state\":\"online\"},"
                + "{\"id\":\"b\",\"name\":\"Away\",\"mine\":true,\"state\":\"asleep\",\"kind\":\"computer\"},"
                + "{\"id\":\"c\",\"name\":\"A friend's\",\"mine\":false,\"state\":\"online\"},"
                + "{\"id\":\"d\",\"name\":\"Here\",\"mine\":true,\"state\":\"online\",\"kind\":\"phone\"}]"), "a");
        assertEquals(2, to.size());
        assertEquals("Here", to.get(0).name);
        assertTrue(to.get(0).here() && to.get(0).phone);
        assertFalse(to.get(1).here());
        assertTrue(PortalJump.others(null, "a").isEmpty());
    }

    @Test public void allOfTheVolumeIsInReach() {
        assertEquals(.4f, PortalVolume.loud(.4f, 0, 30, 150), .001);
        assertEquals("the edge above is all of it, however near", 1, PortalVolume.loud(.4f, -30, 30, 150), .001);
        assertEquals(.7f, PortalVolume.loud(.4f, -15, 30, 150), .001);
        assertEquals(.2f, PortalVolume.loud(.4f, 75, 30, 150), .001);
        assertEquals(0, PortalVolume.loud(.4f, 400, 30, 150), .001);
        assertEquals("from silence too", 1, PortalVolume.loud(0, -30, 30, 150), .001);
    }
}
