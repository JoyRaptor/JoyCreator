import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.bridge.BridgeAuth;
import com.fadcam.ui.faditor.ai.bridge.BridgeServer;
import com.fadcam.ui.faditor.ai.bridge.ComputerAi;
import com.fadcam.ui.faditor.ai.bridge.TalkClient;
import com.fadcam.ui.faditor.ai.bridge.TalkWords;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;
import com.fadcam.ui.faditor.ai.joybot.JoybotAgent;
import com.fadcam.ui.faditor.project.ProjectStorage;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * BOT-6's talk half end to end on the PC: Joybot's chat (the REAL TalkClient over real HTTP) talks to a
 * pretend OpenCode and a pretend Hermes on "the computer"; each pretend agent, like the real ones,
 * uses Joy Creator's tools through the REAL door (BridgeServer, Joybot's real tools) and answers. Run:
 *   bash tools/jvm-harness/run-joybot-bench.sh --talk
 */
public final class TalkE2E {
    static int pass, fail;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + what); }
        else { fail++; System.out.println("FAIL " + what + "   " + detail); }
    }

    /** What the pretend agents heard, for the checks. */
    static final List<String> heard = new ArrayList<>();
    static final List<String> sessions = new ArrayList<>();
    static String door;
    static final String CODE = "482913";
    static final String PASSWORD = "joybotmadethisup123";
    static int rpcId = 1;

    public static void main(String[] a) throws Exception {
        File dir = new File("tools/jvm-harness/out-joybot-runs/talk");
        BridgeE2E.deleteAll(dir);
        android.content.Context ctx = new android.content.Context(new File(dir, "files"),
                new File(System.getProperty("bench.assets")));
        ProjectStorage st = new ProjectStorage(ctx);
        String pid = BridgeE2E.load(st, "studio-basic");

        // The phone's door, as BridgeService opens it.
        BridgeServer bridge = new BridgeServer(ctx, 0, new BridgeAuth(CODE), pid, IdeaEngine.Room.STUDIO, "test",
                (line, connected) -> System.out.println("  [phone] " + line));
        bridge.start(fi.iki.elonen.NanoHTTPD.SOCKET_READ_TIMEOUT, false);
        door = "http://127.0.0.1:" + bridge.getListeningPort() + "/mcp";

        // ---------------------------------------------------------------- pretend OpenCode (opencode serve)
        HttpServer oc = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        oc.createContext("/", x -> {
            String path = x.getRequestURI().getPath();
            String auth = x.getRequestHeaders().getFirst("Authorization");
            String want = "Basic " + java.util.Base64.getEncoder().encodeToString(("opencode:" + PASSWORD).getBytes(StandardCharsets.UTF_8));
            if (!want.equals(auth)) { reply(x, 401, "Unauthorized"); return; }
            try {
                if (path.equals("/global/health")) { reply(x, 200, "{\"healthy\":true,\"version\":\"fake\"}"); return; }
                if (path.equals("/session") && x.getRequestMethod().equals("POST")) {
                    sessions.add("ses_" + sessions.size());
                    reply(x, 200, new JSONObject().put("id", sessions.get(sessions.size() - 1)).toString());
                    return;
                }
                if (path.matches("/session/[^/]+/message")) {
                    String text = new JSONObject(body(x)).getJSONArray("parts").getJSONObject(0).getString("text");
                    heard.add(text);
                    // The agent's work: Joy Creator's tools through the door, as OpenCode's MCP client.
                    mcp("initialize", new JSONObject().put("protocolVersion", "2025-06-18")
                            .put("clientInfo", new JSONObject().put("name", "opencode").put("version", "1")));
                    String where = toolText(mcp("tools/call", new JSONObject().put("name", "where_am_i").put("arguments", new JSONObject())));
                    JSONObject red = mcp("tools/call", new JSONObject().put("name", "set_text_style")
                            .put("arguments", new JSONObject().put("text", "t-title").put("color", "#FF0000")));
                    boolean ok = !red.getJSONObject("result").optBoolean("isError");
                    String said = ok ? "I made the title red." : "I couldn't: " + toolText(red);
                    if (!where.contains("t-title")) said = "I couldn't read the project.";
                    reply(x, 200, new JSONObject().put("info", new JSONObject().put("role", "assistant"))
                            .put("parts", new JSONArray()
                                    .put(new JSONObject().put("type", "tool").put("tool", "joycreator_set_text_style"))
                                    .put(new JSONObject().put("type", "text").put("text", said))).toString());
                    return;
                }
                reply(x, 404, "");
            } catch (Exception e) {
                e.printStackTrace();
                reply(x, 500, String.valueOf(e));
            }
        });
        oc.start();
        String ocBase = "http://127.0.0.1:" + oc.getAddress().getPort();

        TalkClient chat = TalkClient.of(ComputerAi.Kind.OPENCODE, ocBase, PASSWORD, new TalkClient.UrlHttp());
        check("OpenCode: the check finds it and the password works", chat.check().ok(), "");
        String first = TalkWords.firstNote("the Studio", "Bench film", true) + "make the title red";
        TalkClient.Reply r = chat.send(first);
        check("OpenCode: Joybot's message reaches it", heard.size() == 1 && heard.get(0).endsWith("make the title red"), heard.toString());
        check("OpenCode: the first message says where the person is and names the tools",
                heard.size() == 1 && heard.get(0).contains("Bench film") && heard.get(0).contains("joycreator"), "");
        check("OpenCode: its answer comes back to the chat", r.ok() && "I made the title red.".equals(r.text), r.problem + " " + r.text);
        String json = st.toJson(st.load(pid));
        check("OpenCode: ...and the project really changed through the door", json.contains("-65536") || json.toUpperCase().contains("FF0000"), "");
        check("OpenCode: one burst = one undo step", AIChatState.stepCount(pid) == 1, String.valueOf(AIChatState.stepCount(pid)));
        TalkClient.Reply r2 = chat.send("again please");
        check("OpenCode: the second message stays in the same session", r2.ok() && sessions.size() == 1, sessions.toString());
        check("OpenCode: the second message carries no note", heard.size() == 2 && heard.get(1).equals("again please"), heard.toString());

        String key = JoybotAgent.conversationKey(pid, IdeaEngine.Room.STUDIO);
        long later = android.os.SystemClock.uptimeMillis() + JoybotAgent.Bridged.BURST_MS + 1000;
        List<JoybotAgent.BridgeTrail> trails = JoybotAgent.takeTrails(key, later);
        check("OpenCode: what it changed shows in the chat, labelled OpenCode", trails.size() == 1 && "OpenCode".equals(trails.get(0).who),
                trails.isEmpty() ? "none" : trails.get(0).who);

        TalkClient wrong = TalkClient.of(ComputerAi.Kind.OPENCODE, ocBase, "not-it", new TalkClient.UrlHttp());
        check("OpenCode: a wrong password is told as such", wrong.check().problem == TalkClient.Problem.WRONG_PASSWORD, "");
        oc.stop(0);
        TalkClient gone = TalkClient.of(ComputerAi.Kind.OPENCODE, ocBase, PASSWORD, new TalkClient.UrlHttp());
        check("OpenCode: switched off = 'can't reach it'", gone.check().problem == TalkClient.Problem.OFFLINE, "");

        // ---------------------------------------------------------------- pretend Hermes (API server)
        final String hermesKey = "hermeskey42";
        final List<String> conv = new ArrayList<>();
        HttpServer hs = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        hs.createContext("/", x -> {
            String path = x.getRequestURI().getPath();
            try {
                if (path.equals("/health")) { reply(x, 200, "{\"status\":\"ok\"}"); return; }
                if (!("Bearer " + hermesKey).equals(x.getRequestHeaders().getFirst("Authorization"))) {
                    reply(x, 401, "{\"error\":\"bad key\"}");
                    return;
                }
                if (path.equals("/v1/models")) { reply(x, 200, "{\"data\":[{\"id\":\"hermes-agent\"}]}"); return; }
                if (path.equals("/v1/chat/completions")) {
                    conv.add(x.getRequestHeaders().getFirst("X-Hermes-Session-Id"));
                    JSONObject b = new JSONObject(body(x));
                    String text = b.getJSONArray("messages").getJSONObject(0).getString("content");
                    heard.add(text);
                    mcp("initialize", new JSONObject().put("protocolVersion", "2025-06-18")
                            .put("clientInfo", new JSONObject().put("name", "hermes-agent").put("version", "1")));
                    String where = toolText(mcp("tools/call", new JSONObject().put("name", "where_am_i").put("arguments", new JSONObject())));
                    String said = where.contains("t-title") ? "Your project has a title called t-title." : "I couldn't look.";
                    reply(x, 200, new JSONObject().put("choices", new JSONArray().put(new JSONObject()
                            .put("message", new JSONObject().put("role", "assistant").put("content", said))
                            .put("finish_reason", "stop"))).toString());
                    return;
                }
                reply(x, 404, "");
            } catch (Exception e) {
                e.printStackTrace();
                reply(x, 500, String.valueOf(e));
            }
        });
        hs.start();
        String hBase = "http://127.0.0.1:" + hs.getAddress().getPort();
        TalkClient h = TalkClient.of(ComputerAi.Kind.HERMES, hBase, hermesKey, new TalkClient.UrlHttp());
        check("Hermes: the check finds it and the key works", h.check().ok(), "");
        TalkClient.Reply hr = h.send("what's in my project?");
        check("Hermes: it read the project through the door and answered", hr.ok() && hr.text.contains("t-title"), hr.problem + " " + hr.text);
        h.send("thanks");
        check("Hermes: one conversation for the chat", conv.size() == 2 && conv.get(0) != null && conv.get(0).equals(conv.get(1)), conv.toString());
        check("Hermes: a wrong key is told as such", TalkClient.of(ComputerAi.Kind.HERMES, hBase, "nope", new TalkClient.UrlHttp())
                .check().problem == TalkClient.Problem.WRONG_PASSWORD, "");

        // ---------------------------------------------------------------- Stop while it works
        HttpServer slow = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final boolean[] aborted = {false};
        slow.createContext("/", x -> {
            String path = x.getRequestURI().getPath();
            if (path.equals("/global/health")) { reply(x, 200, "{}"); return; }
            if (path.equals("/session")) { reply(x, 200, "{\"id\":\"s\"}"); return; }
            if (path.equals("/session/s/abort")) { aborted[0] = true; reply(x, 200, "true"); return; }
            try { Thread.sleep(20000); } catch (InterruptedException ignored) { }
            reply(x, 200, "{\"parts\":[{\"type\":\"text\",\"text\":\"too late\"}]}");
        });
        slow.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        slow.start();
        TalkClient s = TalkClient.of(ComputerAi.Kind.OPENCODE, "http://127.0.0.1:" + slow.getAddress().getPort(), "", new TalkClient.UrlHttp());
        final TalkClient.Reply[] late = new TalkClient.Reply[1];
        Thread t = new Thread(() -> late[0] = s.send("a long job"));
        long t0 = System.currentTimeMillis();
        t.start();
        Thread.sleep(800);
        s.stop();
        t.join(5000);
        check("Stop: the chat gets its answer back at once", !t.isAlive() && System.currentTimeMillis() - t0 < 5000, "");
        check("Stop: the answer says stopped, not an error", late[0] != null && late[0].problem == TalkClient.Problem.STOPPED,
                late[0] == null ? "none" : late[0].problem.toString());
        check("Stop: OpenCode was asked to stop its work", aborted[0], "");
        slow.stop(0);

        hs.stop(0);
        bridge.stop();
        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail > 0 ? 1 : 0);
    }

    /** One MCP call to the phone's door, the way an agent's MCP client sends it. */
    static JSONObject mcp(String method, JSONObject params) throws Exception {
        String saveBase = BridgeE2E.base;
        BridgeE2E.base = door;
        try {
            String[] r = BridgeE2E.post("Bearer " + CODE, null, new JSONObject().put("jsonrpc", "2.0").put("id", rpcId++)
                    .put("method", method).put("params", params).toString());
            return new JSONObject(r[1]);
        } finally {
            BridgeE2E.base = saveBase;
        }
    }

    static String toolText(JSONObject rpc) {
        JSONObject res = rpc.optJSONObject("result");
        if (res == null) return rpc.toString();
        JSONArray c = res.optJSONArray("content");
        return c == null || c.length() == 0 ? "" : c.optJSONObject(0).optString("text");
    }

    static String body(HttpExchange x) throws java.io.IOException {
        try (InputStream in = x.getRequestBody()) { return new String(in.readAllBytes(), StandardCharsets.UTF_8); }
    }

    static void reply(HttpExchange x, int code, String body) {
        try {
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().add("Content-Type", "application/json");
            x.sendResponseHeaders(code, b.length == 0 ? -1 : b.length);
            if (b.length > 0) try (OutputStream o = x.getResponseBody()) { o.write(b); }
            x.close();
        } catch (java.io.IOException ignored) { }
    }
}
