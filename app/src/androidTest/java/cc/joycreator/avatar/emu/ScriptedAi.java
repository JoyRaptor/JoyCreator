package cc.joycreator.avatar.emu;

import android.content.Context;
import android.util.Log;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;
import com.fadcam.ui.faditor.ai.joybot.JoybotAgent;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * An AI service on 127.0.0.1 that answers from a script: the real Joybot asks it over real HTTP, calls the real tools, and is told
 * their real answers. No key, no network. {@link #ask} is one request of the person's, from words to Joybot's last line.
 */
final class ScriptedAi implements Closeable {
    private final ServerSocket server = new ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"));
    private final Deque<JSONObject> turns = new ArrayDeque<>();
    /** What the tools answered in the last request, and the names of the tools it was offered. */
    private final List<String> answers = new ArrayList<>();
    volatile String offered = "";
    volatile boolean ranOut;

    ScriptedAi() throws IOException {
        Thread t = new Thread(this::serve, "scripted-ai");
        t.setDaemon(true);
        t.start();
        AiService.standIn("http://127.0.0.1:" + server.getLocalPort() + "/v1");
    }

    @Override
    public void close() throws IOException {
        AiService.standIn(null);
        JoybotAgent.attach(null);
        server.close();
    }

    /** One turn of the script: tools to call, each a name and its arguments. */
    static JSONObject calls(Object... nameThenArgs) throws JSONException {
        JSONArray a = new JSONArray();
        for (int i = 0; i < nameThenArgs.length; i += 2)
            a.put(new JSONObject().put("index", i / 2).put("id", "call_" + System.nanoTime() + "_" + i).put("type", "function")
                    .put("function", new JSONObject().put("name", nameThenArgs[i]).put("arguments", nameThenArgs[i + 1].toString())));
        return new JSONObject().put("tool_calls", a);
    }

    /** What the AI does with the next request, whoever sends it: these turns, then {@code last}. */
    void script(String last, JSONObject... script) throws JSONException {
        synchronized (turns) {
            turns.clear();
            turns.addAll(Arrays.asList(script));
            turns.add(new JSONObject().put("content", last));
            answers.clear();
            ranOut = false;
        }
    }

    /** The person says {@code words} in Avatar Studio; the AI answers with these turns, then says {@code last}. */
    JoybotAgent.Finished ask(Context app, String words, String last, JSONObject... script) throws Exception {
        script(last, script);
        JoybotAgent.Situation s = new JoybotAgent.Situation();
        s.room = IdeaEngine.Room.AVATAR;
        final JoybotAgent.Finished[] end = {null};
        final CountDownLatch over = new CountDownLatch(1);
        JoybotAgent.attach(new JoybotAgent.Listener() {
            @Override public void onText(String shown, boolean newBubble) { }
            @Override public void onWorking(String task, int percent) { }
            @Override public void onChecklist(String[] stages) { }
            @Override public void onToolLine(String line) { }
            @Override public void onStep(AIChatState.Step step) { }
            @Override public boolean onFinished(JoybotAgent.Finished f) {
                end[0] = f;
                over.countDown();
                return true;
            }
        });
        JoybotAgent.ask(app, new JoybotAgent.Ask(null, words, "test/scripted", "no-key", "Joybot: “" + words + "”", s));
        if (!over.await(90, TimeUnit.SECONDS)) throw new IOException("Joybot never finished: " + words);
        Emu.sleep(900);
        Log.i(Emu.TAG, "\"" + words + "\" -> tools said: " + said() + " -> Joybot said: " + end[0].reply);
        return end[0];
    }

    /** Everything the tools answered in the last request. */
    String said() {
        synchronized (turns) {
            return String.join("\n", answers);
        }
    }

    private void serve() {
        while (!server.isClosed()) {
            try (Socket s = server.accept()) {
                s.setSoTimeout(20_000);
                answer(s);
            } catch (Exception e) {
                if (!server.isClosed()) Log.w(Emu.TAG, "scripted AI", e);
            }
        }
    }

    private void answer(Socket s) throws Exception {
        InputStream in = s.getInputStream();
        OutputStream out = s.getOutputStream();
        String head = line(in);
        int length = 0;
        boolean chunked = false;
        for (String h; !(h = line(in)).isEmpty(); ) {
            String l = h.toLowerCase(Locale.ROOT);
            if (l.startsWith("content-length:")) length = Integer.parseInt(l.substring(15).trim());
            if (l.startsWith("transfer-encoding:") && l.contains("chunked")) chunked = true;
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        if (chunked) {
            for (int n; (n = Integer.parseInt(line(in).trim(), 16)) > 0; ) {
                copy(in, body, n);
                line(in);
            }
            line(in);
        } else copy(in, body, length);
        if (!head.startsWith("POST")) {
            send(out, "404 Not Found", "application/json", "{\"error\":{\"message\":\"not here\"}}");
            return;
        }
        JSONObject ask = new JSONObject(body.toString("UTF-8")), turn;
        read(ask);
        synchronized (turns) {
            ranOut |= turns.isEmpty();
            turn = turns.isEmpty() ? new JSONObject().put("content", "(no more script)") : turns.poll();
        }
        JSONObject message = new JSONObject(turn.toString()).put("role", "assistant");
        JSONObject choice = new JSONObject().put("index", 0).put("finish_reason", turn.has("tool_calls") ? "tool_calls" : "stop");
        JSONObject whole = new JSONObject().put("model", "test/scripted").put("choices", new JSONArray().put(choice))
                .put("usage", new JSONObject().put("prompt_tokens", 10).put("completion_tokens", 10).put("total_tokens", 20));
        if (ask.optBoolean("stream")) {
            choice.put("delta", message);
            send(out, "200 OK", "text/event-stream", "data: " + whole + "\n\ndata: [DONE]\n\n");
        } else {
            choice.put("message", message);
            send(out, "200 OK", "application/json", whole.toString());
        }
    }

    private void read(JSONObject ask) {
        JSONArray tools = ask.optJSONArray("tools"), m = ask.optJSONArray("messages");
        StringBuilder b = new StringBuilder(" ");
        for (int i = 0; tools != null && i < tools.length(); i++) b.append(tools.optJSONObject(i).optJSONObject("function").optString("name")).append(' ');
        offered = b.toString();
        List<String> said = new ArrayList<>();
        for (int i = 0; m != null && i < m.length(); i++) {
            JSONObject o = m.optJSONObject(i);
            if ("user".equals(o.optString("role"))) said.clear();                        // (only this request's answers)
            if ("tool".equals(o.optString("role"))) said.add(o.optString("content"));
        }
        synchronized (turns) {
            answers.clear();
            answers.addAll(said);
        }
    }

    private static void send(OutputStream out, String status, String type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(b);
        out.flush();
    }

    private static void copy(InputStream in, OutputStream out, int n) throws IOException {
        byte[] b = new byte[8192];
        for (int k; n > 0; n -= k) {
            k = in.read(b, 0, Math.min(b.length, n));
            if (k < 0) throw new IOException("cut off");
            out.write(b, 0, k);
        }
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (int c; (c = in.read()) >= 0 && c != '\n'; ) if (c != '\r') b.write(c);
        return b.toString("UTF-8");
    }
}
