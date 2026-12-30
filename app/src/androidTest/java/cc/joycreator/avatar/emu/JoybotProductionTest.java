package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.ChatAssistantActivity;
import com.fadcam.ui.faditor.ai.joybot.Production;
import com.fadcam.ui.faditor.ai.joybot.his.AppUndo;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import cc.joycreator.avatar.AvatarRoomActivity;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.joybrush.android.JoyBrushActivity;
import cc.joycreator.joybrush.android.library.DrawingLibrary;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * P109: a whole production from one request. The person types it, puts a finger on "Go ahead", and Joybot draws in JoyBrush, makes the
 * character in Avatar Studio and the film in Studio, going from room to room by himself. The AI is a pretend one on this phone's own
 * address with written-down answers: no key is read and nothing leaves the phone.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotProductionTest extends JoybotRoomChecks {
    private static final String TITLE = "Dino TEST show";
    private static final String ASKED = "Draw a dinosaur, make it a puppet and a short film with it";

    private ServerSocket server;
    /** What the pretend AI was asked: "part 1", "part 2" ... and how often. */
    private final List<String> heard = Collections.synchronizedList(new ArrayList<>());
    private volatile String lastBody = "";
    /** An emulator can't run the phone's FFmpeg (it dies in the ARM translator), and a new project's first card is made with it. */
    private static final boolean PHONE = "arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0]);
    /** Lets the test look at a room while the AI "thinks". */
    private volatile long think = 1500;
    private ProjectStorage storage;
    private final Set<String> projects = new HashSet<>(), drawings = new HashSet<>(), characters = new HashSet<>();

    @Before
    public void pretendAi() throws Exception {
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) {
                    s.setSoTimeout(20_000);
                    answer(s);
                } catch (Exception e) {
                    if (!server.isClosed()) android.util.Log.w(Emu.TAG, "pretend AI: " + e);
                }
            }
        }, "pretend-ai");
        t.setDaemon(true);
        t.start();
        AiService.standIn("http://127.0.0.1:" + server.getLocalPort());
        AppUndo.takeWaiting();
        storage = new ProjectStorage(app);
        for (ProjectStorage.ProjectSummary p : storage.listProjects()) projects.add(p.id);
        for (DrawingLibrary.Drawing d : DrawingLibrary.list(app)) drawings.add(d.file);
        JoyFolderHome.io().submit(() -> { for (CharacterStore.Entry e : CharacterStore.list(app)) characters.add(e.path); }).get();
    }

    @After
    public void onlyOurOwn() throws Exception {
        ui(() -> { Production.forget(app); return null; });
        server.close();
        for (ProjectStorage.ProjectSummary p : storage.listProjects()) if (!projects.contains(p.id)) storage.delete(p.id);
        for (DrawingLibrary.Drawing d : DrawingLibrary.list(app)) if (!drawings.contains(d.file) && d.name.equals(TITLE)) DrawingLibrary.delete(app, d.file);
        JoyFolderHome.io().submit(() -> {   // the stopped one leaves a character too
            for (CharacterStore.Entry e : CharacterStore.list(app)) if (!characters.contains(e.path) && e.path.contains(TITLE)) CharacterStore.remove(app, e.path);
        }).get();
    }

    // ── the pretend AI ──

    private void answer(Socket s) throws Exception {
        InputStream in = s.getInputStream();
        StringBuilder head = new StringBuilder();
        for (int c; head.indexOf("\r\n\r\n") < 0 && (c = in.read()) >= 0; ) head.append((char) c);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?i)content-length: *(\\d+)").matcher(head);
        int left = m.find() ? Integer.parseInt(m.group(1)) : 0;
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        while (b.size() < left) {
            int n = in.read(buf, 0, Math.min(buf.length, left - b.size()));
            if (n < 0) break;
            b.write(buf, 0, n);
        }
        if (!head.toString().startsWith("POST")) {
            send(s, 404, "application/json", "{}");
            return;
        }
        String body = b.toString("UTF-8");
        lastBody = body;
        JSONObject turn = turn(new JSONObject(body));
        Emu.sleep(think);
        JSONObject delta = new JSONObject().put("role", "assistant");
        if (turn.has("text")) delta.put("content", turn.getString("text"));
        JSONArray calls = turn.optJSONArray("calls");
        if (calls != null) {
            JSONArray out = new JSONArray();
            for (int i = 0; i < calls.length(); i++) {
                JSONObject c = calls.getJSONObject(i);
                out.put(new JSONObject().put("index", i).put("id", "call_" + heard.size() + "_" + i).put("type", "function")
                        .put("function", new JSONObject().put("name", c.getString("name")).put("arguments", c.getJSONObject("args").toString())));
            }
            delta.put("tool_calls", out);
        }
        String why = calls == null ? "stop" : "tool_calls";
        if (new JSONObject(body).optBoolean("stream")) {
            send(s, 200, "text/event-stream", "data: " + choice("delta", delta, null) + "\n\ndata: " + choice("delta", new JSONObject(), why) + "\n\ndata: [DONE]\n\n");
        } else send(s, 200, "application/json", choice("message", delta, why).toString());
    }

    private static JSONObject choice(String as, JSONObject what, String finish) throws Exception {
        return new JSONObject().put("model", "test/pretend").put("choices", new JSONArray().put(new JSONObject().put("index", 0).put(as, what)
                .put("finish_reason", finish == null ? JSONObject.NULL : finish)))
                .put("usage", new JSONObject().put("prompt_tokens", 10).put("completion_tokens", 10).put("total_tokens", 20));
    }

    private static void send(Socket s, int code, String type, String body) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        s.getOutputStream().write(("HTTP/1.1 " + code + " X\r\nContent-Type: " + type + "\r\nConnection: close\r\nContent-Length: " + b.length + "\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        s.getOutputStream().write(b);
        s.getOutputStream().flush();
    }

    private static JSONObject tool(String name, Object... args) throws Exception {
        JSONObject a = new JSONObject();
        for (int i = 0; i < args.length; i += 2) a.put((String) args[i], args[i + 1]);
        return new JSONObject().put("name", name).put("args", a);
    }

    private static JSONObject calls(JSONObject... c) throws Exception {
        JSONArray a = new JSONArray();
        for (JSONObject x : c) a.put(x);
        return new JSONObject().put("calls", a);
    }

    private static JSONArray lines(String... l) {
        JSONArray a = new JSONArray();
        for (String x : l) a.put(x);
        return a;
    }

    private JSONObject turn(JSONObject body) throws Exception {
        String last = "";
        JSONArray all = body.optJSONArray("messages");
        for (int i = 0; all != null && i < all.length(); i++) {
            if ("user".equals(all.getJSONObject(i).optString("role"))) last = String.valueOf(all.getJSONObject(i).opt("content"));
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("NOW do part (\\d)").matcher(last);
        String which = m.find() ? "part " + m.group(1) : last.contains(ASKED) ? "the request" : "other";
        int before = Collections.frequency(heard, which);
        heard.add(which);
        android.util.Log.i(Emu.TAG, "pretend AI hears " + which + " for the " + (before + 1) + ". time");
        switch (which + "/" + before) {
            case "the request/0":
                return calls(tool("propose_plan", "title", TITLE, "steps", lines("Draw the dinosaur with every body part on its own layer",
                        "Make a character of the drawing", "Make the film: the dinosaur and a title"), "rooms", lines("joybrush", "avatar", "studio")));
            case "part 1/0":
                return calls(tool("joybrush_layers", "lines", lines("add Body", "add Head", "add Tail")));
            case "part 1/1":
                return calls(tool("joybrush_draw", "layer", "Tail", "shapes", lines("polygon 60,60 90,50 88,66 60,72")),
                        tool("joybrush_draw", "layer", "Body", "shapes", lines("ellipse 50,62 18,16", "circle 50,62 8")),
                        tool("joybrush_draw", "layer", "Head", "shapes", lines("circle 34,34 12", "line 26,36 40,36")));
            case "part 1/2":
                return new JSONObject().put("text", "I drew the dinosaur on the layers Body, Head and Tail.");
            case "part 2/0":
                return calls(tool("avatar_from_drawing", "drawing", TITLE));
            case "part 2/1":
                if (!PHONE) madeByAnEmulator();
                return new JSONObject().put("text", "The character “" + TITLE + "” is made.");
            case "part 3/0":
                return calls(tool("studio_add_character", "name", TITLE),
                        tool("add_text_overlay", "text", "The Dino Show", "startMs", 0, "endMs", 3000));
            case "part 3/1":
                return new JSONObject().put("text", "The film has the dinosaur and the title “The Dino Show”.");
            default:
                return new JSONObject().put("text", "Nothing more to do.");
        }
    }

    // ── the person ──

    /** A finger on the words {@code words} on this screen; false when they never come. */
    private boolean tap(Activity a, String words) throws Exception {
        TextView[] b = {null};
        boolean there = until(60_000, () -> {
            try {
                b[0] = ui(() -> {
                    for (TextView t : texts(a.findViewById(android.R.id.content), new ArrayList<>())) if (t.isClickable() && t.getText().toString().equals(words)) return t;
                    return null;
                });
            } catch (Exception e) { return false; }
            return b[0] != null;
        });
        check(there, "there is “" + words + "”");
        if (!there) { shot("no-" + words.replace(' ', '-')); return false; }
        ui(() -> b[0].requestRectangleOnScreen(new Rect(0, 0, b[0].getWidth(), b[0].getHeight()), true));
        Emu.sleep(700);
        finger(b[0]);
        return true;
    }

    private ChatAssistantActivity chat() {
        return OnScreen.open(ChatAssistantActivity.class, new Intent(app, ChatAssistantActivity.class)).it;
    }

    private void askAndAgree() throws Exception {
        ChatAssistantActivity c = chat();
        Emu.sleep(3000);
        ui(() -> { ((EditText) c.findViewById(R.id.chat_input)).setText(ASKED); return null; });
        Emu.sleep(700);
        finger(c.findViewById(R.id.chat_send));
        check(until(90_000, () -> heard.contains("the request")), "the request reaches the pretend AI");
        Emu.sleep(2500);
        shot("plan");
        tap(c, "Go ahead");
    }

    private Production standing() throws Exception { return ui(() -> Production.standing(app)); }

    private String strip() throws Exception {
        Activity a = Emu.resumed();
        return ui(() -> {
            View v = a == null ? null : a.findViewById(R.id.joybot_production_strip);
            if (v == null) return "";
            StringBuilder b = new StringBuilder();
            for (TextView t : texts(v, new ArrayList<>())) b.append(t.getText()).append('|');
            return b.toString();
        });
    }

    private void inRoom(int part, Class<? extends Activity> room) throws Exception {
        check(until(180_000, () -> heard.contains("part " + part)), "part " + part + " is asked of the AI");
        String told = lastBody;
        check(room.isInstance(Emu.resumed()), "part " + part + " happens in " + room.getSimpleName() + " (" + Emu.resumed() + ")");
        String[] s = {""};
        check(until(10_000, () -> { try { s[0] = strip(); } catch (Exception e) { return false; } return s[0].startsWith(part + " of 3"); }),
                "the strip says where he is: " + s[0]);
        check(told.contains("yes to the whole plan") && told.contains(ASKED), "the AI is told the whole plan and the person's own words");
        if (part == 3) check(told.contains("The character “" + TITLE + "” is made"), "part 3 is told what part 2 made");
        shot("part-" + part);
    }

    /** The film's project as Avatar Studio would have left one, so that part 3 needs no FFmpeg. Its own Undo is proven on a phone. */
    private void madeByAnEmulator() {
        if (film() != null) return;
        FaditorProject p = new FaditorProject(TITLE);
        com.fadcam.ui.faditor.model.Clip c = new com.fadcam.ui.faditor.model.Clip(
                com.fadcam.ui.faditor.model.SolidColourFile.ensure(app, 0xFF2F6FDF, 0f), 3000L);
        c.setSourceDurationMs(3_600_000L);
        c.setImageClip(true);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);
        storage.save(p);
    }

    private DrawingLibrary.Drawing drawing() {
        for (DrawingLibrary.Drawing d : DrawingLibrary.list(app)) if (!drawings.contains(d.file) && d.name.equals(TITLE)) return d;
        return null;
    }

    private FaditorProject film() {
        for (ProjectStorage.ProjectSummary p : storage.listProjects()) if (!projects.contains(p.id) && p.name.equals(TITLE)) return storage.load(p.id);
        return null;
    }

    private void start(String dir) throws Exception {
        out = Emu.dir(dir);
        AvatarSendToStudioTest.chooseFolder(app, out, new StringBuilder());
        half();
    }

    @Test
    public void oneRequestThreeRooms() throws Exception {
        start("joybot-production");
        askAndAgree();
        inRoom(1, JoyBrushActivity.class);
        check(drawing() != null, "a drawing of its own, called “" + TITLE + "”");
        inRoom(2, AvatarRoomActivity.class);
        check(standing().done() == 1 && standing().parts.get(0).said.contains("dinosaur"), "part 1 is done, with what he said of it");
        inRoom(3, FaditorEditorActivity.class);
        check(until(120_000, () -> { try { return standing().finished() || !standing().running(); } catch (Exception e) { return false; } })
                && standing().finished(), "all three parts are done (" + standing().waits() + ")\n" + standing().lines());
        Emu.sleep(3000);
        shot("film");
        check(strip().isEmpty(), "the strip is gone");
        FaditorProject p = film();
        check(p != null, "the film is a project called “" + TITLE + "”");
        if (p != null) {
            check(p.getTimeline().getSpriteOverlays().size() == 1, "the dinosaur is on it");
            check(p.getTimeline().getTextOverlays().size() == 1 && "The Dino Show".equals(p.getTimeline().getTextOverlays().get(0).getText()), "and the title");
        }
        check(Collections.frequency(heard, "part 1") == 3 && Collections.frequency(heard, "part 2") == 2 && Collections.frequency(heard, "part 3") == 2,
                "every part was asked once, no more (" + heard + ")");
        ChatAssistantActivity c = chat();
        Emu.sleep(4000);
        StringBuilder said = new StringBuilder();
        ui(() -> { for (TextView v : texts(c.findViewById(R.id.chat_messages), new ArrayList<>())) said.append(v.getText()).append('|'); return null; });
        shot("ready");
        check(said.toString().contains("“" + TITLE + "” is ready"), "his chat says it is ready (" + said + ")");
        for (String made : PHONE ? new String[]{"drawing", "character", "project"} : new String[]{"drawing", "character"}) {
            check(said.toString().contains("Undo Joybot's " + made + " “" + TITLE + "”"), "the " + made + " has its own Undo, by name");
        }
        check(he("avatar_characters", new JSONObject()).contains(TITLE), "the character is among the characters");
        if (tap(c, "Undo Joybot's character “" + TITLE + "”")) {
            check(until(60_000, () -> !he("avatar_characters", new JSONObject()).contains(TITLE)), "a finger on its Undo: the character is gone from them");
            check(drawing() != null && film() != null, "the drawing and the film stay");
            shot("undone");
        }
        end();
    }

    @Test
    public void stoppedAndCarriedOn() throws Exception {
        start("joybot-production-stop");
        askAndAgree();
        check(until(180_000, () -> heard.contains("part 1")), "part 1 begins");
        think = 8000;
        check(until(180_000, () -> heard.contains("part 2")), "part 2 begins");
        tap(Emu.resumed(), "Stop");
        check(until(20_000, () -> { try { return !standing().running(); } catch (Exception e) { return false; } }), "a finger on Stop is heard");
        Emu.sleep(10_000);
        check(standing().done() == 1 && !standing().finished(), "part 1 stays done, nothing goes on by itself");
        check(film() == null, "no film was begun");
        check(drawing() != null, "the drawing stays");
        think = 500;
        heard.removeIf("part 2"::equals);
        ChatAssistantActivity c = chat();
        Emu.sleep(3000);
        shot("waits");
        // he may salute just then, over the button, and take the finger himself (BOT-cover): the person taps again
        for (int i = 0; i < 4 && !standing().running() && !standing().finished(); i++) {
            tap(c, "Carry on");
            until(5000, () -> { try { return standing().running(); } catch (Exception e) { return false; } });
        }
        check(until(300_000, () -> { try { return standing().finished(); } catch (Exception e) { return false; } }), "it goes on to the end (" + standing().waits() + ")");
        check(Collections.frequency(heard, "part 1") == 3, "part 1 is not done again");
        check(film() != null, "the film is there");
        end();
    }

    private static void finger(View v) throws Exception {
        until(20_000, v::hasWindowFocus);
        int[] at = new int[2];
        ui(() -> { v.getLocationOnScreen(at); return null; });
        long t = SystemClock.uptimeMillis();
        Emu.touch(t, t, MotionEvent.ACTION_DOWN, at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f);
        Emu.sleep(60);
        Emu.touch(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f);
        Emu.sleep(500);
    }

    private void end() {
        android.util.Log.i(Emu.TAG, fails == 0 ? "all checks passed" : fails + " checks failed");
        Assert.assertEquals(log.toString(), 0, fails);
    }
}
