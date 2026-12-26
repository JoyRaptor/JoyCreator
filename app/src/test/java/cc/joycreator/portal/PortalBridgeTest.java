package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

public class PortalBridgeTest {

    @Test
    public void readsARequestAndKeepsTheIdFromTheEngine() throws Exception {
        PortalWire.Request r = PortalWire.parse("{\"id\":7,\"cmd\":\"forget\",\"args\":{\"id\":\"a\"}}");
        assertEquals(7, r.id);
        assertEquals("forget", r.cmd);
        JSONObject engine = new JSONObject(r.engineJson);
        assertFalse(engine.has("id"));
        assertEquals("a", engine.getJSONObject("args").getString("id"));
    }

    @Test
    public void missingArgsAreEmpty() throws Exception {
        PortalWire.Request r = PortalWire.parse("{\"id\":1,\"cmd\":\"devices\"}");
        assertEquals(0, new JSONObject(r.engineJson).getJSONObject("args").length());
    }

    @Test
    public void refusesBrokenRequests() {
        for (String bad : new String[]{null, "", "nonsense", "[]", "{\"cmd\":\"devices\"}",
                "{\"id\":\"1\",\"cmd\":\"devices\"}", "{\"id\":1}", "{\"id\":1,\"cmd\":\"\"}",
                "{\"id\":1,\"cmd\":\"devices\",\"args\":5}"}) {
            assertNull(bad, PortalWire.parse(bad));
        }
    }

    @Test
    public void repliesCarryTheIdAndBrokenAnswersBecomeFailures() throws Exception {
        assertEquals(3, new JSONObject(PortalWire.reply(3, "{\"ok\":true,\"data\":{}}")).getInt("id"));
        for (String bad : new String[]{null, "junk", "{}"}) {
            JSONObject out = new JSONObject(PortalWire.reply(4, bad));
            assertEquals(4, out.getInt("id"));
            assertFalse(out.getBoolean("ok"));
        }
    }

    @Test
    public void thePretendEngineAnswersEveryCommandInTheSpec() throws Exception {
        StubPortalEngine engine = new StubPortalEngine(1);
        String[][] all = {{"devices", "{}"}, {"pair_open", "{}"}, {"pair_join", "{\"ticket\":\"t\"}"},
                {"pair_answer", "{\"yes\":true}"}, {"forget", "{\"id\":\"stub-laptop\"}"},
                {"send_files", "{\"to\":\"stub-desk\",\"paths\":[\"/a/b.png\"]}"}, {"cancel", "{\"job\":1}"},
                {"receive_folder", "{}"}, {"input", "{\"to\":\"stub-desk\",\"ev\":[]}"},
                {"media", "{\"to\":\"stub-desk\",\"do\":\"play\"}"}, {"clips", "{}"}, {"clip_use", "{\"id\":\"c1\"}"},
                {"browse", "{\"to\":\"stub-desk\",\"path\":\"\"}"}, {"just_now", "{\"to\":\"stub-desk\"}"},
                {"fetch", "{\"from\":\"stub-desk\",\"paths\":[\"x\"]}"}};
        for (String[] c : all) {
            String reply = engine.command("{\"cmd\":\"" + c[0] + "\",\"args\":" + c[1] + "}");
            assertTrue(c[0] + " " + reply, new JSONObject(reply).getBoolean("ok"));
        }
        assertFalse(new JSONObject(engine.command("{\"cmd\":\"dance\"}")).getBoolean("ok"));
    }

    @Test
    public void aPretendSendEndsDone() throws Exception {
        StubPortalEngine engine = new StubPortalEngine(1);
        BlockingQueue<String> events = new LinkedBlockingQueue<>();
        engine.addListener(events::add);
        engine.command("{\"cmd\":\"send_files\",\"args\":{\"to\":\"stub-desk\",\"paths\":[\"/a/b.png\"]}}");
        String state = null;
        for (String e; !"done".equals(state) && (e = events.poll(2, TimeUnit.SECONDS)) != null; ) {
            state = new JSONObject(e).getJSONObject("data").getString("state");
        }
        assertEquals("done", state);
    }

    @Test
    public void sharedNamesCannotEscapeTheFolderOrCollide() {
        Set<String> taken = new HashSet<>();
        assertEquals("passwd", PortalNames.safe("../../etc/passwd", taken));
        assertEquals("file", PortalNames.safe("..", taken));
        assertEquals("a.png", PortalNames.safe("a.png", taken));
        assertEquals("A (2).png", PortalNames.safe("A.png", taken));
        assertEquals("file (2)", PortalNames.safe(null, taken));
    }
}
