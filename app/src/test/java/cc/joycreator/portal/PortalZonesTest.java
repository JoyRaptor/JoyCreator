package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** The places at the edge of the live screen, and where everything beside the picture goes. */
public class PortalZonesTest {

    /** Phones on their side with a 16:9 and a 3:2 computer, in dp. */
    private static final double[][] GLASS = {{885, 412, 1920, 1080}, {885, 412, 2160, 1440}, {846, 411, 1920, 1080}};

    @Test
    public void onAPhoneBothColumnsStandBesideThePicture() {
        for (double[] g : GLASS) assertTrue(PortalZones.fits(PortalZones.free(g[0], g[1], g[2], g[3])));
        assertFalse(PortalZones.fits(PortalZones.free(1280, 800, 1920, 1080)));     // a tablet: its room is above and below
        assertTrue(PortalZones.fits(PortalZones.free(885, 412, 0, 0)));             // before the first picture
    }

    @Test
    public void withTheKeysOutNothingOfThePictureIsCoveredWhicheverHand() {
        for (double[] g : GLASS) {
            double free = PortalZones.free(g[0], g[1], g[2], g[3]), pic = g[0] - free, keys = PortalZones.keys(free);
            for (boolean lefty : new boolean[]{false, true}) {
                double left = free / 2 * (1 + PortalZones.lean(free, true, lefty)), right = g[0] - left - pic;
                double atKeys = lefty ? left : right, other = lefty ? right : left;
                assertTrue(atKeys >= keys - 0.01);
                assertEquals(PortalZones.stays(free) ? PortalZones.COL : 0, other, 0.01);
            }
            assertTrue(keys >= 96);
            assertEquals(0, PortalZones.lean(free, false, false), 0);
        }
    }

    @Test
    public void whatIsKeptIsFoundAgainAndNothingKeptIsTheUsual() {
        for (PortalZones z : PortalZones.values()) assertEquals(z, PortalZones.of(z.id, 2));
        assertEquals(PortalZones.RIGHT, PortalZones.of("", 0));
        assertEquals(PortalZones.DESKTOP, PortalZones.of("gone", 1));
        assertEquals(PortalZones.WINDOWS, PortalZones.of("", 2));
    }

    @Test
    public void everyShortcutIsOneThatCanBeSent() throws Exception {
        List<String> sent = new ArrayList<>();
        File file = new File("portal/ui/keybar-profiles.json");
        for (int i = 0; i < 3 && !file.exists(); i++) file = new File("../".repeat(i + 1) + "portal/ui/keybar-profiles.json");
        PortalKeys keys = new PortalKeys(new PortalProfiles(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8), ""), new PortalKeys.Out() {
            @Override public void carry(List<JSONObject> events) {
                for (JSONObject e : events) sent.add(e.optString("k") + (e.optBoolean("down") ? "+" : "-"));
            }

            @Override public void changed() { }
        });
        keys.shortcut(PortalZones.DESKTOP.send);
        assertEquals("[win+, d+, d-, win-]", sent.toString());
        sent.clear();
        keys.shortcut(PortalZones.START.send);
        assertEquals("[win+, win-]", sent.toString());
        for (PortalZones z : PortalZones.values()) {
            sent.clear();
            if (z.click()) continue;
            if (z.held()) {
                keys.hold(z.send);
                assertEquals("[" + z.send + "+]", sent.toString());
                assertEquals(PortalKeys.LOCKED, keys.lit(z.send));
                keys.hold(z.send);
                assertEquals(PortalKeys.OFF, keys.lit(z.send));
            } else {
                keys.shortcut(z.send);
                assertTrue(z.id, sent.size() >= 2 && sent.size() % 2 == 0);
                assertFalse(z.id, sent.contains("+") || sent.contains("-"));
            }
        }
    }

    @Test
    public void aNameBreaksAtItsJoint() {
        assertEquals("GUN-\nSAMSUNG", PortalZones.twoLines("GUN-SAMSUNG"));
        assertEquals("Studio of\nthe house", PortalZones.twoLines("Studio of the house"));
        assertEquals("SURFACESTUDIO", PortalZones.twoLines("SURFACESTUDIO"));
        assertEquals("My-PC", PortalZones.twoLines("My-PC"));
    }
}
