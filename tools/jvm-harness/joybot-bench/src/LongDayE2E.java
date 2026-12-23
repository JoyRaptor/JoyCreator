import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.ChatKeep;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.HelpBook;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;
import com.fadcam.ui.faditor.ai.joybot.JoybotAgent;
import com.fadcam.ui.faditor.ai.joybot.JoybotStorage;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * One person, one long day: forty talks with the REAL agent in every room, leaving and coming back, while projects are
 * renamed, deleted, made again under an old name and changed from other rooms. After every talk: only the project that was
 * open may have changed, and what the AI is sent holds this room's earlier talk and nobody else's. After every event: the
 * right Undo, taking back his change and nothing of the person's. All the projects hold the same item names on purpose, so
 * a change that lands in the wrong one would work there.
 * Run:  bash tools/jvm-harness/run-joybot-bench.sh --longday
 */
public final class LongDayE2E {
    static int pass, fail, talks;
    static android.content.Context ctx;
    static ProjectStorage st;
    static String fixture;
    /** The day's projects that are still there, by id. */
    static final List<String> ALIVE = new ArrayList<>();
    /** What was said in each conversation, oldest first. */
    static final Map<String, List<String>> SAID = new LinkedHashMap<>();

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + what); }
        else { fail++; System.out.println("FAIL " + what + "   " + detail); }
    }

    static void wipe(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File c : in) wipe(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    static String project(String id, String name) {
        JsonObject o = JsonParser.parseString(fixture).getAsJsonObject();
        o.addProperty("id", id);
        o.addProperty("name", name);
        FaditorProject p = st.fromJson(o.toString());
        if (p == null || !st.save(p)) throw new IllegalStateException("fixture did not load/save");
        ALIVE.add(id);
        return id;
    }

    static String json(String pid) {
        FaditorProject p = st.exists(pid) ? st.load(pid) : null;
        return p == null ? "gone" : st.toJson(p).replaceAll("\"lastModified\":\\s*\\d+", "");
    }

    static String name(String pid) { return st.load(pid).getName(); }

    static String title(String pid) {
        for (com.fadcam.ui.faditor.model.TextOverlayItem t : st.load(pid).getTimeline().getTextOverlays()) {
            if ("t-title".equals(t.getId())) return t.getText();
        }
        return null;
    }

    static Map<String, String> all() {
        Map<String, String> m = new TreeMap<>();
        for (String id : ALIVE) m.put(id, json(id));
        return m;
    }

    /** As the Library renames one: read, name, save. */
    static void rename(String pid, String to) {
        FaditorProject p = st.load(pid);
        p.setName(to);
        st.save(p);
    }

    static void delete(String pid) {
        st.delete(pid);
        ALIVE.remove(pid);
    }

    /** As another room writes into the project: words of the person's own. */
    static void words(String pid, String id, String to) {
        FaditorProject p = st.load(pid);
        for (com.fadcam.ui.faditor.model.TextOverlayItem t : p.getTimeline().getTextOverlays()) if (id.equals(t.getId())) t.setText(to);
        st.save(p);
    }

    static JsonObject text(String s) {
        JsonObject t = new JsonObject();
        t.addProperty("text", s);
        return t;
    }

    static JsonObject say(String to) {
        return JsonParser.parseString("{\"calls\":[{\"name\":\"set_text_words\",\"args\":{\"text\":\"t-title\",\"words\":\"" + to
                + "\"}}]}").getAsJsonObject();
    }

    static final class Chat implements JoybotAgent.Listener {
        final String key;
        final List<JoybotAgent.Finished> done = Collections.synchronizedList(new ArrayList<>());
        Chat(String key) { this.key = key; }
        @Override public void onText(String s, boolean fresh) { }
        @Override public void onWorking(String t, int percent) { }
        @Override public void onChecklist(String[] stages) { }
        @Override public void onToolLine(String line) { }
        @Override public void onStep(AIChatState.Step step) { }
        @Override public boolean onFinished(JoybotAgent.Finished f) { done.add(f); return true; }
        @Override public String conversationKey() { return key; }
    }

    /** One talk: opens the chat there, says it, closes it, and checks what must hold after any talk. */
    static JoybotAgent.Finished talk(IdeaEngine.Room room, String pid, String words, Runnable whileHeThinks, JsonObject... turns)
            throws Exception {
        String said = words + " (talk " + (++talks) + ".)";
        String where = "talk " + talks + ", " + room + (pid == null ? "" : " " + pid);
        String key = JoybotAgent.conversationKey(pid, room);
        List<JSONObject> h = JoybotAgent.history(key);
        if (h.isEmpty()) h.add(new JSONObject().put("role", "system").put("content", "you are joybot"));   // as the chat does
        Map<String, String> before = all();
        FakeProvider p = new FakeProvider(new ArrayList<>(Arrays.asList(turns)), new FakeProvider.Hooks() {
            @Override public void beforeAnswer(int n, JsonObject body) { if (n == 1 && whileHeThinks != null) whileHeThinks.run(); }
            @Override public void duringAnswer(int n, int chunk) { }
            @Override public void afterAnswer(int n) { }
        });
        AiService.setBase(ctx, p.base());
        JoybotAgent.Situation s = new JoybotAgent.Situation();
        s.room = room;
        JoybotAgent.Ask a = new JoybotAgent.Ask(pid, said, "bench/fake", "bench-key", "Joybot: “" + JoybotAgent.shortOf(said) + "”", s);
        a.question = HelpBook.isQuestion(words);
        Chat c = new Chat(key);
        JoybotAgent.attach(c);
        JoybotAgent.ask(ctx, a);
        for (int i = 0; i < 600 && c.done.isEmpty(); i++) FakeProvider.sleep(50);
        for (int i = 0; i < 100 && JoybotAgent.liveFor(key) != null; i++) FakeProvider.sleep(20);
        JoybotAgent.detach(c);
        JoybotAgent.Finished f = c.done.isEmpty() ? null : c.done.get(0);
        JsonObject body = p.seen.isEmpty() ? null : p.seen.get(0).body;
        p.stop();

        StringBuilder wrong = new StringBuilder();
        if (f == null || f.reply == null) wrong.append(" no answer;");
        for (Map.Entry<String, String> e : before.entrySet()) {
            if (!e.getKey().equals(pid) && ALIVE.contains(e.getKey()) && !json(e.getKey()).equals(e.getValue())) {
                wrong.append(" changed ").append(e.getKey()).append(';');
            }
        }
        if (body == null) wrong.append(" the AI was not asked;");
        else {
            List<String> mine = SAID.get(key);
            if (mine != null && !FakeProvider.mentions(body, mine.get(mine.size() - 1))) wrong.append(" forgot what was said here last;");
            for (Map.Entry<String, List<String>> e : SAID.entrySet()) {
                if (e.getKey().equals(key)) continue;
                for (String other : e.getValue()) if (FakeProvider.mentions(body, other)) { wrong.append(" was sent talk of ").append(e.getKey()).append(';'); break; }
            }
            if (pid != null && st.exists(pid) && !body.toString().contains("Project \\\"" + name(pid))) wrong.append(" not told the name it has now;");
        }
        check(where + ": the right memory, and no other project touched", wrong.length() == 0, wrong.toString());
        SAID.computeIfAbsent(key, k -> new ArrayList<>()).add(said);
        return f;
    }

    static JoybotAgent.Finished talk(IdeaEngine.Room room, String pid, String words, JsonObject... turns) throws Exception {
        return talk(room, pid, words, null, turns);
    }

    /** He changes the title there. */
    static void change(String pid, String to) throws Exception {
        talk(IdeaEngine.Room.STUDIO, pid, "make the title say " + to, say(to), text("The title says " + to + "."));
        check("he changed " + pid + ", with one Undo for it", to.equals(title(pid)) && AIChatState.stepCount(pid) > 0, title(pid));
    }

    /** A round of small talk in every other room. */
    static void rooms() throws Exception {
        talk(IdeaEngine.Room.LOBBY, null, "what is a good first video?", text("A short one."));
        talk(IdeaEngine.Room.LIBRARY, null, "what is the Library for?", text("Everything you made."));
        talk(IdeaEngine.Room.JOYBRUSH, null, "which colours are warm?", text("Reds and yellows."));
        talk(IdeaEngine.Room.VISLAB, null, "what suits slow music?", text("Slow colours."));
        talk(IdeaEngine.Room.TEXTLAB, null, "what is a good short title?", text("One word."));
        talk(IdeaEngine.Room.PLAYER, null, "what is a frame?", text("One picture of a video."));
    }

    /** Whether that project's editor is told of his change when it opens. */
    static boolean editorTold(String pid) { return AIChatState.isModified(pid); }

    /** The app is closed and opened again: only what is on the phone is left of a project's talk. */
    static void restartApp(String pid) throws Exception {
        String key = JoybotAgent.conversationKey(pid, IdeaEngine.Room.STUDIO);
        List<JSONObject> h = JoybotAgent.history(key);
        ChatKeep.save(st.projectFolder(pid), new ArrayList<>(), new ArrayList<>(h));
        h.clear();
        h.add(new JSONObject().put("role", "system").put("content", "you are joybot"));
        h.addAll(ChatKeep.load(st.projectFolder(pid)).remembered);
    }

    public static void main(String[] args) throws Exception {
        File dir = new File("tools/jvm-harness/out-joybot-runs/longday");
        wipe(dir);
        ctx = new android.content.Context(new File(dir, "files"), new File(System.getProperty("bench.assets")));
        st = new ProjectStorage(ctx);
        File f = new File("tools/jvm-harness/joybot-bench/fixtures/studio-basic.project.json");
        fixture = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);

        String holiday = project("day-a", "Holiday"), second = project("day-b", "Holiday 2"), band = project("day-c", "Band Night");

        // Morning: a change in each, then the rooms.
        change(holiday, "Morning");
        change(second, "Beach");
        change(band, "Loud");
        check("two projects changed: both editors are told, each has its own undo step", editorTold(holiday) && editorTold(second) && editorTold(band),
                "a " + editorTold(holiday) + ", b " + editorTold(second) + ", c " + editorTold(band));
        rooms();

        // Renamed in the Library: his change can still be taken back, and the new name stays.
        rename(second, "Autumn");
        check("renamed since: the Undo is still offered when the chat opens", JoybotAgent.standingStep(ctx, second) != null, "");
        boolean ok = DirectRunner.undo(ctx, second);
        check("renamed since: Undo takes back his change", ok && "Title".equals(title(second)), ok + " " + title(second));
        check("renamed since: Undo leaves the new name alone", "Autumn".equals(name(second)), name(second));
        check("and the other projects alone", "Morning".equals(title(holiday)) && "Loud".equals(title(band)), "");
        talk(IdeaEngine.Room.STUDIO, second, "what is this one called now?", text("Autumn."));

        // Deleted in the Library: an old Undo must not bring half of it back.
        delete(band);
        ok = DirectRunner.undo(ctx, band);
        check("deleted since: his old Undo does not bring the project back", !ok && !st.exists(band), "undo " + ok + ", there " + st.exists(band));
        if (st.exists(band)) st.delete(band);
        check("deleted since: no Undo is offered", JoybotAgent.standingStep(ctx, band) == null, "");
        rooms();

        // A new one under the old name is a stranger to him.
        String band2 = project("day-d", "Band Night");
        check("a new project with a deleted one's name: nothing of his to undo", AIChatState.peekStep(band2) == null && !DirectRunner.undo(ctx, band2), "");
        change(band2, "Quiet");
        restartApp(band2);
        talk(IdeaEngine.Room.STUDIO, band2, "what did I ask you before?", text("A quiet title."));

        // Changed by the person from another room since: his Undo must not take their work along.
        words(holiday, "t-draft", "My own words");
        check("changed since: the old Undo is not offered", JoybotAgent.standingStep(ctx, holiday) == null, "");
        ok = DirectRunner.undo(ctx, holiday);
        check("changed since: said in words, his old Undo leaves the person's newer work alone", json(holiday).contains("My own words"), "undo " + ok);
        if (!json(holiday).contains("My own words")) words(holiday, "t-draft", "My own words");
        change(holiday, "Noon");
        ok = DirectRunner.undo(ctx, holiday);
        check("then his newest change: one Undo takes back that one only", ok && !"Noon".equals(title(holiday)) && json(holiday).contains("My own words"),
                ok + " " + title(holiday));
        rooms();

        // Two in a row, then both back, one press each.
        change(second, "One");
        change(second, "Two");
        ok = DirectRunner.undo(ctx, second);
        check("two changes: the first Undo takes back the newest", ok && "One".equals(title(second)), title(second));
        ok = DirectRunner.undo(ctx, second);
        check("two changes: the second Undo takes back the other", ok && "Title".equals(title(second)), title(second));

        // Deleted while he is thinking, and deleted while a step is under way.
        final String gone = band2;
        JoybotAgent.Finished end = talk(IdeaEngine.Room.STUDIO, band2, "make the title say Ghost", () -> delete(gone),
                say("Ghost"), text("The title says Ghost."), text("The title says Ghost."));
        check("deleted while he thinks: it stays deleted", !st.exists(band2), "");
        check("deleted while he thinks: he doesn't say it's done", end != null && end.reply != null && end.reply.toLowerCase().contains("nothing"),
                end == null ? "no answer" : end.reply);
        String late = project("day-e", "Late");
        JoybotStorage his = new JoybotStorage(ctx);
        FaditorProject held = his.load(late);
        delete(late);
        boolean saved = his.save(held);
        check("deleted while a step is under way: his save does not bring it back", !saved && !st.exists(late), "saved " + saved);
        if (st.exists(late)) st.delete(late);

        // Evening: once more everywhere.
        rooms();
        change(holiday, "Evening");
        change(second, "Night");
        talk(IdeaEngine.Room.SPRITELAB, holiday, "what is a sprite sheet?", text("Many small pictures in one."));
        talk(IdeaEngine.Room.AVATAR, null, "what is a pose?", text("How it stands."));
        for (int i = 0; talks < 40; i++) {
            talk(IdeaEngine.Room.STUDIO, i % 2 == 0 ? holiday : second, "what would suit the ending?", text("A slow fade."));
        }
        check("the day's last Undo: this project's own newest change", DirectRunner.undo(ctx, holiday) && !"Evening".equals(title(holiday))
                && "Night".equals(title(second)), title(holiday) + " / " + title(second));

        System.out.println();
        System.out.println(talks + " talks: " + pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
