package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

/** What the page hands to Joybot's chat. */
public class PortalJoybotTest {

    private static final String STAY = "{'id':'stay','kind':'switch','words':'Stay connected','on':false}";

    private static JSONObject page(String rows, String more) {
        return new JSONObject(("{'say':'Hello','rows':[" + rows + "],'all':" + more + "}").replace('\'', '"'));
    }

    @Test
    public void unknownAndHalfRowsAreLeftOut() {
        PortalJoybotRows r = new PortalJoybotRows();
        r.begin(page(STAY + ",{'id':'x','kind':'dance','words':'New'},{'id':'','kind':'do','words':'No id'},{'id':'y','kind':'do'},"
                + "{'id':'f','kind':'ask','words':'Forget'},{'id':'c','kind':'choice','words':'Empty','all':[]},7", "null"));
        assertEquals(1, r.shown().rows.size());
        assertFalse(r.hasMore());
    }

    @Test
    public void aSwitchKeepsWhatWasTouchedUntilThePageAnswers() {
        PortalJoybotRows r = new PortalJoybotRows();
        r.begin(page(STAY, "null"));
        r.touch("stay", true);
        assertTrue(r.isOn(r.shown().rows.get(0)));
        r.update(page(STAY, "null"));                                            // something else changed on the page
        assertTrue(r.isOn(r.shown().rows.get(0)));
        r.update(page(STAY.replace("false", "true"), "null"));                   // it is on
        r.update(page(STAY, "null"));                                            // and off again, from elsewhere
        assertFalse(r.isOn(r.shown().rows.get(0)));
        r.touch("stay", true);
        assertTrue(r.forget("stay"));                                            // no answer in three seconds
        assertFalse(r.isOn(r.shown().rows.get(0)));
        assertFalse(r.forget("stay"));
    }

    @Test
    public void whatWentWrongTurnsItBackAndIsSaidOnce() {
        PortalJoybotRows r = new PortalJoybotRows();
        r.begin(page(STAY, "null"));
        r.touch("stay", true);
        r.update(page(STAY, "null").put("wrong", "Android said no."));
        assertEquals("Android said no.", r.wrong);
        assertFalse(r.isOn(r.shown().rows.get(0)));
        r.update(page(STAY, "null"));
        assertEquals("", r.wrong);
    }

    @Test
    public void everythingAndBack() {
        PortalJoybotRows r = new PortalJoybotRows();
        String all = "{'say':'Here is everything.','rows':[" + STAY + ",{'id':'g1','kind':'group','words':'Pins','now':'3','rows':[" + STAY
                + "]},{'id':'g2','kind':'group','words':'Copies','rows':[" + STAY + "]}]}";
        r.begin(page(STAY, all));
        assertTrue(r.hasMore());
        r.showAll();
        assertEquals("Here is everything.", r.shown().say);
        assertFalse(r.hasMore());
        PortalJoybotRows.Row one = r.shown().rows.get(1), two = r.shown().rows.get(2);
        r.fold(one, r.shown().rows);
        r.fold(two, r.shown().rows);
        assertFalse(r.open.contains("g1"));
        assertTrue(r.open.contains("g2"));
        r.fold(two, r.shown().rows);
        assertTrue(r.open.isEmpty());
        r.showPage();                                                            // the row "Back"
        assertEquals("Hello", r.shown().say);
        assertTrue(r.hasMore());
        r.showAll();
        r.begin(page(STAY, all));
        assertEquals("Hello", r.shown().say);
    }

    @Test
    public void aChoiceSaysWhatItIsAndMayStandOpen() {
        PortalJoybotRows r = new PortalJoybotRows();
        r.begin(page("{'id':'way','kind':'choice','words':'My copies','now':'auto','open':true,'all':[['ask','When I say'],['auto','By themselves']]}", "null"));
        assertEquals("By themselves", r.shown().rows.get(0).nowWords());
        assertTrue(r.open.contains("way"));
        r.begin(page("{'id':'n','kind':'choice','words':'Days','now':30,'all':[[7,'A week'],[30,'A month']]}", "null"));
        PortalJoybotRows.Row numbers = r.shown().rows.get(0);
        assertEquals("A month", numbers.nowWords());
        assertFalse(r.open.contains("n"));
    }

    @Test
    public void thoseThatCameWithItStayUntilTheirTickIsTakenAway() {
        PortalJoybotRows r = new PortalJoybotRows();
        String ask = "{'id':'forget:a','kind':'ask','words':'Forget A','sure':'Remove A?','yes':'Only here','no':'Keep it','other':'Everywhere'";
        r.begin(page(ask + ",'asks':'Keep them?','ticks':[['t','Tablet'],['x','Unknown'],['half']]}," + ask.replace("forget:a", "forget:b") + "}", "null"));
        PortalJoybotRows.Row a = r.shown().rows.get(0);
        assertEquals("Keep them?", a.asks);
        assertEquals("[\"t\",\"x\"]", String.valueOf(r.keeps(a)));
        r.fold(a, r.shown().rows);
        r.tick("x");
        assertEquals("[\"t\"]", String.valueOf(r.keeps(a)));
        r.tick("t");
        assertEquals("[]", String.valueOf(r.keeps(a)));
        r.fold(a, r.shown().rows);                                               // asked anew: all are ticked again
        assertTrue(r.kept("x"));
        assertEquals(null, r.keeps(r.shown().rows.get(1)));                      // nobody came with this one
    }

    @Test
    public void aLevelSaysWhereItStands() {
        PortalJoybotRows r = new PortalJoybotRows();
        r.begin(page("{'id':'wall','kind':'level','words':'Wall','now':'22'}", "null"));
        assertEquals(PortalJoybotRows.LEVEL, r.shown().rows.get(0).kind);
        assertEquals("22", r.shown().rows.get(0).now);
    }
}
