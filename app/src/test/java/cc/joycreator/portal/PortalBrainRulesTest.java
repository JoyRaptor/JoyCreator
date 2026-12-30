package cc.joycreator.portal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class PortalBrainRulesTest {

    @Test public void aModelIsSetUp() {
        assertTrue(PortalBrainRules.ready(true, false, "openrouter/free"));
        assertFalse(PortalBrainRules.ready(false, false, "openrouter/free"));
        assertTrue(PortalBrainRules.ready(true, true, "llama"));
        assertFalse("a service of one's own has no free router", PortalBrainRules.ready(true, true, "openrouter/free"));
        assertFalse(PortalBrainRules.ready(true, true, ""));
    }

    @Test public void theRequestHoldsWhoHeIsTheLastLinesAndTheWords() throws Exception {
        JSONArray past = new JSONArray();
        for (int i = 0; i < 9; i++) past.put(new JSONObject().put("me", i % 2 == 0).put("text", "line " + i));
        JSONObject body = new JSONObject(PortalBrainRules.body("m", past, "what \"now\"?", false));
        JSONArray said = body.getJSONArray("messages");
        assertEquals(8, said.length());
        assertEquals("system", said.getJSONObject(0).getString("role"));
        assertEquals("line 3", said.getJSONObject(1).getString("content"));
        assertEquals("assistant", said.getJSONObject(1).getString("role"));
        assertEquals("what \"now\"?", said.getJSONObject(7).getString("content"));
        assertTrue(body.getBoolean("stream"));
        assertEquals(PortalBrainRules.REPLY_TOKENS, body.getInt("max_tokens"));
        assertFalse(body.has("tools"));
        assertTrue(new JSONObject(PortalBrainRules.body("m", past, "x", true)).has("max_completion_tokens"));
    }

    @Test public void statusesBecomeReasons() {
        assertEquals(PortalBrainRules.REFUSED, PortalBrainRules.reason(401, "bad key"));
        assertEquals(PortalBrainRules.REFUSED, PortalBrainRules.reason(404, ""));
        assertEquals(PortalBrainRules.USED_UP, PortalBrainRules.reason(429, ""));
        assertEquals(PortalBrainRules.USED_UP, PortalBrainRules.reason(402, ""));
        assertEquals(PortalBrainRules.USED_UP, PortalBrainRules.reason(400, "insufficient_quota"));
        assertEquals(PortalBrainRules.FAILED, PortalBrainRules.reason(503, ""));
        assertTrue(PortalBrainRules.wantsOtherLimit(400, "Unsupported parameter: max_tokens"));
        assertFalse(PortalBrainRules.wantsOtherLimit(401, "max_tokens"));
    }

    @Test public void theReplyIsReadLineByLine() {
        assertEquals("Hi", PortalBrainRules.read("data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"}}]}").text);
        assertFalse(PortalBrainRules.read("data: {\"choices\":[{\"delta\":{\"content\":\"Hi\"}}]}").done);
        assertEquals("", PortalBrainRules.read("data: {\"choices\":[{\"delta\":{\"content\":null}}]}").text);
        assertTrue(PortalBrainRules.read("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}").done);
        assertTrue(PortalBrainRules.read("data: [DONE]").done);
        for (String quiet : new String[]{"", ": keep-alive", "data: not json", "data: {}"}) {
            assertFalse(quiet, PortalBrainRules.read(quiet).done);
        }
        PortalBrainRules.Said whole = PortalBrainRules.read("{\"choices\":[{\"message\":{\"content\":\"All\"}}]}");
        assertEquals("All", whole.text);
        assertTrue(whole.done);
        assertEquals(PortalBrainRules.USED_UP, PortalBrainRules.read("data: {\"error\":{\"code\":429}}").why);
        assertEquals(PortalBrainRules.FAILED, PortalBrainRules.read("data: {\"error\":{\"message\":\"x\"}}").why);
    }
}
