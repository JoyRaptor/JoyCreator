package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class PortalLobbyTest {
    @Rule public final TemporaryFolder dir = new TemporaryFolder();
    private final List<String> said = new ArrayList<>();
    private File file;
    private PortalLobby lobby;

    private static final String LIST = "{\"data\":[{\"id\":\"p\",\"name\":\"Phone\",\"kind\":\"phone\"},"
            + "{\"id\":\"a\",\"name\":\"Desk\",\"kind\":\"computer\"},{\"id\":\"b\",\"name\":\"Lap\",\"kind\":\"computer\"}],\"name\":\"devices\"}";

    private static String wall(String from, String jpeg) {
        return "{\"data\":{\"jpeg\":\"" + jpeg + "\",\"to\":\"" + from + "\"},\"name\":\"wallpaper\"}";
    }

    private PortalLobby open() {
        return new PortalLobby(file, new PortalLobby.Out() {
            @Override public void seen(String name, String jpeg) { said.add(name + ":" + jpeg); }

            @Override public void forget() { said.add("forget"); }
        });
    }

    @Before public void start() {
        file = new File(dir.getRoot(), "one/last");
        lobby = open();
        lobby.heard(LIST);
    }

    private String last() {
        return said.isEmpty() ? "" : said.get(said.size() - 1);
    }

    @Test public void withNoneUsedTheFirstComputerIsShownAndNoPhone() {
        lobby.heard(wall("p", "PP"));
        assertEquals("", last());
        lobby.heard(wall("a", "AA"));
        lobby.heard(wall("b", "BB"));
        assertEquals("[Desk:AA]", said.toString());
    }

    @Test public void theOneUsedLastIsShownWhateverArrivesAfter() {
        lobby.heard(wall("a", "AA"));
        lobby.used("b", "Lap", "{\"ok\":true,\"data\":{\"jpeg\":null}}");
        assertEquals("the other one's picture is gone at once", "Lap:", last());
        lobby.heard(wall("a", "A2"));
        assertEquals("Lap:", last());
        lobby.heard(wall("b", "BB"));
        assertEquals("Lap:BB", last());
        lobby.used("a", "Desk", "{\"ok\":true,\"data\":{\"jpeg\":\"A2\"}}");
        assertEquals("Desk:A2", last());
        int before = said.size();
        lobby.used("a", "Desk", null);
        assertEquals("used again: nothing to write", before, said.size());
    }

    @Test public void itIsKnownAfterARestartAndForgottenWhenItIsRemoved() {
        lobby.used("b", "Lap", null);
        lobby = open();
        lobby.heard(LIST);
        lobby.heard(wall("a", "AA"));
        assertEquals("Lap:", last());
        lobby.heard("{\"data\":[{\"id\":\"a\",\"name\":\"Desk\",\"kind\":\"computer\"}],\"name\":\"devices\"}");
        assertEquals("forget", last());
        lobby.heard(wall("a", "AA"));
        assertEquals("Desk:AA", last());
    }

    @Test public void sendKnowsWhereToBeforePortalRuns() {
        assertEquals("", PortalLobby.last(file));
        lobby.used("b", "Lap", null);
        assertEquals("b", PortalLobby.last(file));
        lobby.heard("{\"data\":[],\"name\":\"devices\"}");
        assertEquals("a removed one is asked for no more", "", PortalLobby.last(file));
    }

    @Test public void onlyTwoEventsMatter() {
        assertTrue(PortalLobby.matters(LIST));
        assertTrue(PortalLobby.matters(wall("a", "A")));
        assertTrue(PortalLobby.matters("{\"name\":\"devices\",\"data\":[]}"));
        assertFalse(PortalLobby.matters("{\"data\":{\"x\":1},\"name\":\"cursor\"}"));
        assertFalse(PortalLobby.matters("{}"));
        lobby.heard("no json");
        lobby.used("", "x", null);
        assertEquals("", last());
    }
}
