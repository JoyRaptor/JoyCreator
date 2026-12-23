import com.fadcam.ui.faditor.ai.bridge.ComputerAi;
import com.fadcam.ui.faditor.ai.bridge.TalkClient;
import com.fadcam.ui.faditor.ai.bridge.TalkWords;

import com.sun.net.httpserver.HttpServer;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * BOT-6's talk half, off device: Joybot's chat sends the person's words to the AI on their computer
 * (OpenCode's server or Hermes's API server) and its answer comes back. Claude Code and Codex are told
 * plainly why not yet. Run: bash tools/jvm-harness/run-talk.sh
 */
public class TalkTest {
    static int pass, fail;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + what); }
        else { fail++; System.out.println("FAIL " + what + "   " + detail); }
    }

    /** A pretend computer: answers by path, records what was asked. */
    static final class FakeHttp implements TalkClient.Http {
        final Map<String, TalkClient.Response> answers = new HashMap<>();
        final List<String> asked = new ArrayList<>();
        final List<Map<String, String>> headers = new ArrayList<>();
        final List<String> bodies = new ArrayList<>();
        boolean offline;
        String refusal = "no route";
        boolean cancelled;

        void on(String methodPath, int code, String body) { answers.put(methodPath, new TalkClient.Response(code, body)); }

        @Override public TalkClient.Response send(String method, String url, Map<String, String> h, String body, int readMs)
                throws IOException {
            String path = url.replaceFirst("^https?://[^/]+", "");
            asked.add(method + " " + path);
            headers.add(h);
            bodies.add(body);
            if (offline) throw new IOException(refusal);
            String key = method + " " + path.replaceFirst("\\?.*$", "");
            TalkClient.Response r = answers.get(key);
            return r != null ? r : new TalkClient.Response(404, "");
        }

        @Override public void cancel() { cancelled = true; }
    }

    public static void main(String[] args) throws Exception {
        words();
        wifiNotYet();
        addresses();
        openCodeLegacy();
        openCodeNew();
        hermes();
        claudeAndCodex();
        realSockets();
        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail > 0 ? 1 : 0);
    }

    static void words() {
        check("words: 'talk to opencode' starts it", TalkWords.asksToTalk("talk to OpenCode") == ComputerAi.Kind.OPENCODE, "");
        check("words: 'connect hermes' starts it", TalkWords.asksToTalk("can you connect Hermes?") == ComputerAi.Kind.HERMES, "");
        check("words: 'talk to claude code' names Claude Code", TalkWords.asksToTalk("let me talk to claude code") == ComputerAi.Kind.CLAUDE_CODE, "");
        check("words: 'send this to codex' names Codex", TalkWords.asksToTalk("send this to codex") == ComputerAi.Kind.CODEX, "");
        check("words: 'talk to my computer' asks which", TalkWords.asksToTalkAny("talk to the AI on my computer"), "");
        check("words: an edit request is not a talk request", TalkWords.asksToTalk("add a title that says OpenCode") == null
                && !TalkWords.asksToTalkAny("add a title that says computer"), "");
        check("words: 'back to joybot' ends it", TalkWords.asksToStop("back to Joybot"), "");
        check("words: 'stop talking to opencode' ends it", TalkWords.asksToStop("stop talking to opencode"), "");
        check("words: a normal request does not end it", !TalkWords.asksToStop("make the title red"), "");
        String note = TalkWords.firstNote("the Studio", "Holiday film", true);
        check("first note: says where the person is", note.contains("Studio") && note.contains("Holiday film"), note);
        check("first note: names the joycreator tools", note.contains("joycreator"), note);
        String closed = TalkWords.firstNote("JoyBrush", null, false);
        check("first note: a closed door says the tools are off", closed.toLowerCase().contains("not connected"), closed);
        for (TalkClient.Problem p : TalkClient.Problem.values()) {
            if (p == TalkClient.Problem.NONE) continue;
            String s = TalkWords.problem(p, ComputerAi.Kind.OPENCODE);
            check("problem words in plain English: " + p, !s.isEmpty() && !s.matches("(?s).*(HTTP|[0-9]{3}|Exception|JSON|null).*"), s);
        }
        String steps = TalkWords.steps(ComputerAi.Kind.OPENCODE, "s3cret-pass", true, true);
        check("steps: OpenCode command carries the password and the port", steps.contains("opencode serve")
                && steps.contains("s3cret-pass") && steps.contains("4096"), steps);
        check("steps: OpenCode offers the cable", steps.contains("adb reverse tcp:4096 tcp:4096"), steps);
        String hs = TalkWords.steps(ComputerAi.Kind.HERMES, "k3y", true, true);
        check("steps: Hermes turns on its API server with our key", hs.contains("API_SERVER_ENABLED=true")
                && hs.contains("API_SERVER_KEY=k3y") && hs.contains("hermes gateway") && hs.contains("8642"), hs);
        String noDoor = TalkWords.steps(ComputerAi.Kind.HERMES, "k3y", false, true);
        check("steps: with the door shut, first open it (my tools)", noDoor.contains("Connect my computer"), noDoor);
        check("a made-up password is long and plain", TalkWords.newSecret(new java.security.SecureRandom()).matches("[a-z0-9]{16,}"), "");
    }

    /** This phone's own rule refuses unprotected words over Wi-Fi: said so, and the cable is the way shown. */
    static void wifiNotYet() {
        for (ComputerAi.Kind k : new ComputerAi.Kind[]{ComputerAi.Kind.OPENCODE, ComputerAi.Kind.HERMES}) {
            FakeHttp h = new FakeHttp();
            h.offline = true;
            h.refusal = "Cleartext HTTP traffic to 192.168.1.20 not permitted";
            TalkClient c = TalkClient.of(k, "http://192.168.1.20:4096", "p", h);
            check("wifi: " + k.shown + " refused by this phone is told as such", c.check().problem == TalkClient.Problem.WIFI_NOT_YET, "");
            check("wifi: " + k.shown + " a message too", c.send("hi").problem == TalkClient.Problem.WIFI_NOT_YET, "");
            h.refusal = "no route";
            check("wifi: " + k.shown + " a computer that is off is still just off", c.check().problem == TalkClient.Problem.OFFLINE, "");
            String said = TalkWords.problem(TalkClient.Problem.WIFI_NOT_YET, k);
            check("wifi: the words name the cable, say nothing was sent, and don't blame the computer", said.contains("USB cable")
                    && said.contains("nothing was sent") && !said.contains("awake"), said);
            String steps = TalkWords.steps(k, "s3cret", true, false);
            check("wifi: the steps are the cable's, with both lines to run", steps.contains(TalkWords.cableCommand(k))
                    && steps.contains(TalkWords.command(k, "s3cret")) && steps.contains("USB cable"), steps);
            check("wifi: no address is asked for", !steps.contains("192.168") && !TalkWords.askAddress(k, null, false).contains("192.168"), steps);
            check("wifi: when it is allowed again, the address is asked for", TalkWords.askAddress(k, null, true).contains("192.168"), "");
        }
    }

    static void addresses() {
        ComputerAi.Kind oc = ComputerAi.Kind.OPENCODE;
        check("address: a bare home address gets the default port", "http://192.168.1.20:4096".equals(ComputerAi.address("192.168.1.20", oc)), String.valueOf(ComputerAi.address("192.168.1.20", oc)));
        check("address: its own port is kept", "http://10.0.0.5:5000".equals(ComputerAi.address(" 10.0.0.5:5000 ", oc)), String.valueOf(ComputerAi.address("10.0.0.5:5000", oc)));
        check("address: a pasted http:// address works", "http://192.168.0.9:4096".equals(ComputerAi.address("http://192.168.0.9:4096/", oc)), String.valueOf(ComputerAi.address("http://192.168.0.9:4096/", oc)));
        check("address: 'usb' means the cable (localhost)", "http://127.0.0.1:8642".equals(ComputerAi.address("usb", ComputerAi.Kind.HERMES)), String.valueOf(ComputerAi.address("usb", ComputerAi.Kind.HERMES)));
        check("address: 172.16-31 is home", ComputerAi.address("172.20.1.2", oc) != null, "");
        check("address: a computer name ending .local works", "http://studio-pc.local:4096".equals(ComputerAi.address("studio-pc.local", oc)), String.valueOf(ComputerAi.address("studio-pc.local", oc)));
        check("address: the internet is refused (nothing leaves home)", ComputerAi.address("example.com", oc) == null
                && ComputerAi.address("8.8.8.8", oc) == null && ComputerAi.address("172.32.0.1", oc) == null, "");
        check("address: words are not an address", ComputerAi.address("make it red", oc) == null, "");
        check("address: https is refused (these servers speak http at home)", ComputerAi.address("https://192.168.1.2", oc) == null, "");
        check("address: a bad port is refused", ComputerAi.address("192.168.1.2:99999", oc) == null, "");
    }

    static void openCodeLegacy() throws Exception {
        FakeHttp h = new FakeHttp();
        h.on("GET /global/health", 200, "{\"healthy\":true,\"version\":\"0.9\"}");
        h.on("POST /session", 200, "{\"id\":\"ses_1\",\"title\":\"Joybot\"}");
        h.on("POST /session/ses_1/message", 200, "{\"info\":{\"id\":\"m2\",\"role\":\"assistant\"},\"parts\":["
                + "{\"type\":\"step-start\"},{\"type\":\"tool\",\"tool\":\"joycreator_set_text_style\"},"
                + "{\"type\":\"text\",\"text\":\"I made the title red.\"},{\"type\":\"text\",\"text\":\"Anything else?\"}]}");
        TalkClient c = TalkClient.of(ComputerAi.Kind.OPENCODE, "http://192.168.1.20:4096", "pw", h);
        TalkClient.Reply r = c.check();
        check("OpenCode: check finds it", r.ok(), String.valueOf(r.problem));
        String auth = h.headers.get(0).get("Authorization");
        check("OpenCode: password sent as Basic opencode:pw", "Basic b3BlbmNvZGU6cHc=".equals(auth), String.valueOf(auth));
        r = c.send("make the title red");
        check("OpenCode: makes one session", h.asked.contains("POST /session"), h.asked.toString());
        check("OpenCode: the answer's words come back (tool steps left out)", r.ok() && "I made the title red.\n\nAnything else?".equals(r.text), r.problem + " " + r.text);
        int at = h.asked.indexOf("POST /session/ses_1/message");
        JSONObject body = new JSONObject(h.bodies.get(at));
        check("OpenCode: words sent as a text part", "make the title red".equals(body.getJSONArray("parts").getJSONObject(0).getString("text"))
                && "text".equals(body.getJSONArray("parts").getJSONObject(0).getString("type")), body.toString());
        int sessions = count(h.asked, "POST /session");
        c.send("and bigger");
        check("OpenCode: the second message keeps the same session", count(h.asked, "POST /session") == sessions, h.asked.toString());

        FakeHttp wrong = new FakeHttp();
        wrong.on("GET /global/health", 401, "");
        check("OpenCode: a wrong password is said so", TalkClient.of(ComputerAi.Kind.OPENCODE, "http://192.168.1.20:4096", "x", wrong)
                .check().problem == TalkClient.Problem.WRONG_PASSWORD, "");
        FakeHttp off = new FakeHttp();
        off.offline = true;
        check("OpenCode: an unreachable computer is 'offline'", TalkClient.of(ComputerAi.Kind.OPENCODE, "http://192.168.1.20:4096", "x", off)
                .check().problem == TalkClient.Problem.OFFLINE, "");
        FakeHttp none = new FakeHttp();
        check("OpenCode: something else answering is 'not there'", TalkClient.of(ComputerAi.Kind.OPENCODE, "http://192.168.1.20:4096", "x", none)
                .check().problem == TalkClient.Problem.NOT_THERE, "");
        FakeHttp empty = new FakeHttp();
        empty.on("GET /global/health", 200, "{}");
        empty.on("POST /session", 200, "{\"id\":\"s\"}");
        empty.on("POST /session/s/message", 200, "{\"info\":{\"error\":{\"name\":\"ProviderAuthError\"}},\"parts\":[]}");
        TalkClient.Reply e = TalkClient.of(ComputerAi.Kind.OPENCODE, "http://192.168.1.20:4096", "x", empty).send("hi");
        check("OpenCode: an answer with no words is a problem, not a blank bubble", !e.ok() && e.problem == TalkClient.Problem.ITS_OWN_TROUBLE, e.problem + "");

        FakeHttp stop = new FakeHttp();
        stop.on("GET /global/health", 200, "{}");
        stop.on("POST /session", 200, "{\"id\":\"s9\"}");
        TalkClient sc = TalkClient.of(ComputerAi.Kind.OPENCODE, "http://192.168.1.20:4096", "x", stop);
        sc.send("hi");
        sc.stop();
        check("OpenCode: Stop asks it to stop and cuts the line", stop.asked.contains("POST /session/s9/abort") && stop.cancelled, stop.asked.toString());
        check("OpenCode: after Stop a late answer is 'stopped'", sc.send("again").problem == TalkClient.Problem.STOPPED, "");
    }

    static void openCodeNew() throws Exception {
        FakeHttp h = new FakeHttp();
        h.on("GET /api/info", 200, "{\"version\":\"2.0\",\"pid\":1}");
        h.on("POST /api/session", 200, "{\"data\":{\"id\":\"S2\"}}");
        h.on("POST /api/session/S2/prompt", 200, "{}");
        h.on("POST /api/experimental/session/S2/wait", 204, "");
        h.on("GET /api/session/S2/message", 200, "{\"data\":[{\"type\":\"assistant\",\"finish\":\"stop\",\"content\":["
                + "{\"type\":\"reasoning\",\"text\":\"hmm\"},{\"type\":\"text\",\"text\":\"Done: the title is red.\"}]},"
                + "{\"type\":\"user\",\"content\":{\"type\":\"text\",\"text\":\"make the title red\"}}]}");
        TalkClient c = TalkClient.of(ComputerAi.Kind.OPENCODE, "http://192.168.1.20:4096", "", h);
        check("OpenCode (newer server): found by /api/info", c.check().ok(), h.asked.toString());
        check("OpenCode: no password = no Authorization header", !h.headers.get(0).containsKey("Authorization"), h.headers.get(0).toString());
        TalkClient.Reply r = c.send("make the title red");
        check("OpenCode (newer server): prompt, wait, read the newest answer", r.ok() && "Done: the title is red.".equals(r.text), r.problem + " " + r.text + " " + h.asked);
        int at = h.asked.indexOf("POST /api/session/S2/prompt");
        check("OpenCode (newer server): words sent as text", at >= 0 && h.bodies.get(at).contains("make the title red"), h.asked.toString());
    }

    static void hermes() throws Exception {
        FakeHttp h = new FakeHttp();
        h.on("GET /health", 200, "{\"status\":\"ok\"}");
        h.on("GET /v1/models", 200, "{\"data\":[{\"id\":\"hermes-agent\"}]}");
        h.on("POST /v1/chat/completions", 200, "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"Title is red now.\"},\"finish_reason\":\"stop\"}]}");
        TalkClient c = TalkClient.of(ComputerAi.Kind.HERMES, "http://192.168.1.20:8642", "k3y", h);
        check("Hermes: check finds it and the key works", c.check().ok(), h.asked.toString());
        check("Hermes: key sent as Bearer", "Bearer k3y".equals(h.headers.get(h.asked.indexOf("GET /v1/models")).get("Authorization")), "");
        TalkClient.Reply r = c.send("make the title red");
        check("Hermes: the answer comes back", r.ok() && "Title is red now.".equals(r.text), r.problem + " " + r.text);
        int at = h.asked.indexOf("POST /v1/chat/completions");
        JSONObject body = new JSONObject(h.bodies.get(at));
        check("Hermes: asks its own agent, not streamed", "hermes-agent".equals(body.getString("model")) && !body.optBoolean("stream", true), body.toString());
        check("Hermes: only the new words go (it keeps the conversation)", body.getJSONArray("messages").length() == 1
                && "make the title red".equals(body.getJSONArray("messages").getJSONObject(0).getString("content")), body.toString());
        String s1 = h.headers.get(at).get("X-Hermes-Session-Id");
        c.send("and bigger");
        String s2 = h.headers.get(h.headers.size() - 1).get("X-Hermes-Session-Id");
        check("Hermes: one conversation id for the whole chat", s1 != null && s1.startsWith("joybot-") && s1.equals(s2), s1 + " / " + s2);
        FakeHttp wrong = new FakeHttp();
        wrong.on("GET /health", 200, "{\"status\":\"ok\"}");
        wrong.on("GET /v1/models", 401, "{\"error\":\"bad key\"}");
        check("Hermes: a wrong key is said so", TalkClient.of(ComputerAi.Kind.HERMES, "http://192.168.1.20:8642", "no", wrong)
                .check().problem == TalkClient.Problem.WRONG_PASSWORD, "");
        FakeHttp busy = new FakeHttp();
        busy.on("POST /v1/chat/completions", 503, "overloaded");
        check("Hermes: its own trouble is said so", TalkClient.of(ComputerAi.Kind.HERMES, "http://192.168.1.20:8642", "k", busy)
                .send("hi").problem == TalkClient.Problem.ITS_OWN_TROUBLE, "");
    }

    static void claudeAndCodex() {
        for (ComputerAi.Kind k : new ComputerAi.Kind[]{ComputerAi.Kind.CLAUDE_CODE, ComputerAi.Kind.CODEX}) {
            check(k + ": not one Joybot starts", !k.canTalk, "");
            boolean refused = false;
            try { TalkClient.of(k, "http://192.168.1.2:1", "", new FakeHttp()); } catch (IllegalArgumentException e) { refused = true; }
            check(k + ": no client can be made for it", refused, "");
            String why = TalkWords.whyNot(k);
            check(k + ": says plainly why, and what works today", why.contains("tools") && why.length() > 120, why);
        }
        check("Claude Code: points at Remote Control", TalkWords.whyNot(ComputerAi.Kind.CLAUDE_CODE).contains("claude remote-control"), "");
        check("Codex: says to type to it on the computer", TalkWords.whyNot(ComputerAi.Kind.CODEX).contains("computer"), "");
    }

    /** The real HTTP code (HttpURLConnection) against a real socket, the way the phone sends it. */
    static void realSockets() throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final String[] got = new String[2];
        s.createContext("/v1/chat/completions", x -> {
            got[0] = x.getRequestHeaders().getFirst("Authorization");
            try (InputStream in = x.getRequestBody()) { got[1] = new String(in.readAllBytes(), StandardCharsets.UTF_8); }
            byte[] b = "{\"choices\":[{\"message\":{\"content\":\"héllo ✓\"}}]}".getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().add("Content-Type", "application/json");
            x.sendResponseHeaders(200, b.length);
            try (OutputStream o = x.getResponseBody()) { o.write(b); }
        });
        s.createContext("/slow", x -> {
            try { Thread.sleep(5000); } catch (InterruptedException ignored) { }
            x.sendResponseHeaders(200, -1);
            x.close();
        });
        s.start();
        String base = "http://127.0.0.1:" + s.getAddress().getPort();
        TalkClient c = TalkClient.of(ComputerAi.Kind.HERMES, base, "k3y", new TalkClient.UrlHttp());
        TalkClient.Reply r = c.send("hi ✓");
        check("real socket: answer read as UTF-8", r.ok() && "héllo ✓".equals(r.text), r.problem + " " + r.text);
        check("real socket: key and words arrived", "Bearer k3y".equals(got[0]) && got[1] != null && got[1].contains("hi ✓"), got[0] + " " + got[1]);
        TalkClient.UrlHttp slow = new TalkClient.UrlHttp();
        long t0 = System.currentTimeMillis();
        Thread killer = new Thread(() -> { try { Thread.sleep(400); } catch (InterruptedException ignored) { } slow.cancel(); });
        killer.start();
        boolean threw = false;
        try { slow.send("GET", base + "/slow", new HashMap<>(), null, 60000); } catch (IOException e) { threw = true; }
        long took = System.currentTimeMillis() - t0;
        check("real socket: Stop cuts a waiting request at once", threw && took < 3000, "threw=" + threw + " took=" + took);
        s.stop(0);
    }

    static int count(List<String> l, String s) {
        int n = 0;
        for (String x : l) if (x.equals(s)) n++;
        return n;
    }
}
