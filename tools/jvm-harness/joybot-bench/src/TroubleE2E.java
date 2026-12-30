import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.HelpBook;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;
import com.fadcam.ui.faditor.ai.joybot.JoybotAgent;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BOT2-m: Joybot when things go wrong. The REAL agent against a service that refuses, runs dry, breaks off or asks for the
 * impossible. Three rules, checked after every one: what he says is plain (no code, no key, no web page, no JSON), he says
 * whether anything changed, and one Undo takes back whatever did.
 * Run:  bash tools/jvm-harness/run-joybot-bench.sh --trouble
 */
public final class TroubleE2E {
    static int pass, fail;
    /** Shaped like a key, and nobody's. */
    static final String KEY = "sk-or-v1-" + "bench0fake0key0123456789abcdefABCDEF77";   // made up, in two pieces for the commit guard
    static android.content.Context ctx;
    static ProjectStorage st;
    static String fixture;
    static int made;

    /** Said once more at the end: a cloud run shows only the last lines. */
    static final java.util.List<String> failed = new java.util.ArrayList<>();
    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + what); }
        else { fail++; System.out.println("FAIL " + what + "   " + detail); failed.add(what + "   " + detail); }
    }

    /** What a person must never read: a key, an error number, the insides of a service or of the app. */
    static final Pattern NOT_PLAIN = Pattern.compile("sk-[A-Za-z0-9]|bench0fake|\\b[45]\\d\\d\\b|(?i:\\bhttps?\\b)|Exception|\\bJSON"
            + "|\\bnull\\b|[{}<>]|req_|127\\.0\\.0\\.1|[a-z]+_[a-z]+|\\bNaN\\b|(?i:\\bargs?\\b)|(?i:unknown tool)|[a-z]Ms\\b|[a-z]Id\\b");

    static void plain(String what, String said) {
        Matcher m = NOT_PLAIN.matcher(said == null ? "" : said);
        check(what + ": plain words", said != null && !said.trim().isEmpty() && !m.find(), "said: " + said);
    }

    static JsonObject turn(String json) { return JsonParser.parseString(json).getAsJsonObject(); }

    static JsonObject refuse(int status, String body) {
        JsonObject t = new JsonObject();
        t.addProperty("status", status);
        t.addProperty("errorBody", body);
        return t;
    }

    static JsonObject text(String s) {
        JsonObject t = new JsonObject();
        t.addProperty("text", s);
        return t;
    }

    static JsonObject call(String name, String args) {
        return turn("{\"calls\":[{\"name\":\"" + name + "\",\"args\":" + args + "}]}");
    }

    static JsonObject words(String id, String to) {
        return call("set_text_words", "{\"text\":\"" + id + "\",\"words\":\"" + to + "\"}");
    }

    static String project() {
        JsonObject o = JsonParser.parseString(fixture).getAsJsonObject();
        String id = "trouble-" + (++made);
        o.addProperty("id", id);
        FaditorProject p = st.fromJson(o.toString());
        if (p == null || !st.save(p)) throw new IllegalStateException("fixture did not load/save");
        return id;
    }

    static String json(String pid) { return st.toJson(st.load(pid)).replaceAll("\"lastModified\":\\s*\\d+", ""); }

    static class Quiet implements FakeProvider.Hooks {
        @Override public void beforeAnswer(int n, JsonObject body) { }
        @Override public void duringAnswer(int n, int chunk) { }
        @Override public void afterAnswer(int n) { }
    }

    /** One chat on screen. */
    static final class Chat implements JoybotAgent.Listener {
        final String key;
        final List<String> shown = Collections.synchronizedList(new ArrayList<>());
        final List<String> lines = Collections.synchronizedList(new ArrayList<>());
        final List<JoybotAgent.Finished> done = Collections.synchronizedList(new ArrayList<>());
        Chat(String key) { this.key = key; }
        @Override public void onText(String s, boolean fresh) { shown.add(s); }
        @Override public void onWorking(String t, int percent) { }
        @Override public void onChecklist(String[] stages) { }
        @Override public void onToolLine(String line) { lines.add(line); }
        @Override public void onStep(AIChatState.Step step) { }
        @Override public boolean onFinished(JoybotAgent.Finished f) { done.add(f); return true; }
        @Override public String conversationKey() { return key; }
        JoybotAgent.Finished await() {
            for (int i = 0; i < 600 && done.isEmpty(); i++) FakeProvider.sleep(50);
            return done.isEmpty() ? null : done.get(0);
        }
    }

    static JoybotAgent.Ask ask(String pid, IdeaEngine.Room room, String words) {
        JoybotAgent.Situation s = new JoybotAgent.Situation();
        s.room = room;
        JoybotAgent.Ask a = new JoybotAgent.Ask(pid, words, "bench/fake", KEY, "Joybot: “" + JoybotAgent.shortOf(words) + "”", s);
        a.question = HelpBook.isQuestion(words);
        return a;
    }

    /** What one request came to. */
    static final class Told {
        String pid, before, said = "";
        Chat chat;
        FakeProvider service;
        JoybotAgent.Finished f;
        int asked;
        boolean changed() { return !json(pid).equals(before); }
        /** One press puts everything back. */
        boolean undone() { return AIChatState.stepCount(pid) == 1 && DirectRunner.undo(ctx, pid) && json(pid).equals(before); }
    }

    static FakeProvider serve(FakeProvider.Hooks hooks, JsonObject... turns) throws Exception {
        FakeProvider p = new FakeProvider(new ArrayList<>(Arrays.asList(turns)), hooks);
        AiService.setBase(ctx, p.base());
        return p;
    }

    static Told run(String pid, String words, JsonObject... turns) throws Exception { return run(pid, words, new Quiet(), turns); }

    static Told run(String pid, String words, FakeProvider.Hooks hooks, JsonObject... turns) throws Exception {
        Told t = new Told();
        t.pid = pid;
        t.before = json(pid);
        t.service = serve(hooks, turns);
        JoybotAgent.Ask a = ask(pid, IdeaEngine.Room.STUDIO, words);
        t.chat = new Chat(a.key());
        JoybotAgent.attach(t.chat);
        JoybotAgent.ask(ctx, a);
        t.f = t.chat.await();
        if (t.f != null && t.f.reply != null) t.said = t.f.reply;
        t.asked = t.service.seen.size();
        t.service.stop();
        return t;
    }

    static boolean has(String s, String... any) {
        String l = s == null ? "" : s.toLowerCase(Locale.US);
        for (String a : any) if (l.contains(a)) return true;
        return false;
    }

    static boolean nothing(String s) {
        return has(s, "nothing was changed", "nothing changed", "nothing has changed", "nothing was done");
    }

    // ── 1. The service says no ──
    static void service() throws Exception {
        String keyBody = "{\"error\":{\"message\":\"Incorrect API key provided: " + KEY
                + ". You can find your API key at https://platform.openai.com/account/api-keys.\",\"code\":\"invalid_api_key\"}}";
        Object[][] rows = {
                {"key refused", refuse(401, keyBody), "key"},
                {"key refused, said inside the answer", turn("{\"streamError\":\"Incorrect API key provided: " + KEY + ".\"}"), "check it in"},
                {"key not valid (Google's way)", refuse(400, "{\"error\":{\"code\":400,\"message\":\"API key not valid. Please pass a"
                        + " valid API key.\",\"status\":\"INVALID_ARGUMENT\"}}"), "check it in"},
                {"key expired", refuse(400, "{\"error\":{\"message\":\"API key expired. Please renew the API key.\"}}"), "check it in"},
                {"key's own limit used up", refuse(403, "{\"error\":{\"message\":\"Key limit exceeded (total limit)."
                        + " Manage it using https://openrouter.ai/settings/keys\",\"code\":403}}"), "limit"},
                {"no credit", refuse(402, "{\"error\":{\"message\":\"This request requires more credits, or fewer max_tokens. You"
                        + " requested up to 4096 tokens, but can only afford 12.\",\"code\":402}}"), "credit"},
                {"no credit (OpenAI's way)", refuse(429, "{\"error\":{\"message\":\"You exceeded your current quota, please check your"
                        + " plan and billing details.\",\"type\":\"insufficient_quota\"}}"), "credit"},
                {"no credit (Anthropic's way)", refuse(400, "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":"
                        + "\"Your credit balance is too low to access the Anthropic API.\"},\"request_id\":\"req_011CX\"}"), "credit"},
                {"overloaded", refuse(529, "{\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\",\"message\":\"Overloaded\"}}"), "trouble"},
                {"overloaded, said inside the answer", turn("{\"streamError\":\"Overloaded\"}"), "trouble"},
                {"a code in the service's own words", turn("{\"streamError\":\"Provider returned error 503 (request id req_9f3a)\"}"), "trouble"},
                {"an unknown complaint with a code in it", refuse(400, "{\"error\":{\"message\":\"Error code: 400 - invalid_request_error,"
                        + " see the docs\"}}"), "service"},
                {"a web page instead of an answer", turn("{\"raw\":\"<html><body>Sign in to Cafe Wi-Fi</body></html>\",\"type\":\"text/html\"}"), "web page"},
                {"half an answer body", turn("{\"raw\":\"{\\\"choices\\\":[{\\\"message\\\":{\\\"cont\",\"type\":\"application/json\"}"), "service"},
                {"an empty answer", turn("{\"text\":\"\"}"), "answer"},
        };
        for (Object[] r : rows) {
            JsonObject no = (JsonObject) r[1];
            Told t = run(project(), "make the title say Hello", no, no, no);
            plain((String) r[0], t.said);
            check(r[0] + ": says what is wrong", has(t.said, (String) r[2]), "said: " + t.said);
            check(r[0] + ": says nothing was changed", nothing(t.said) && !t.changed(), "said: " + t.said);
            t = run(project(), "what is a transition?", no, no, no);
            check(r[0] + ": a plain question isn't told about changes", !nothing(t.said) && !t.said.isEmpty(), "said: " + t.said);
        }
    }

    // ── 2. Trouble after he has already changed something ──
    static void halfway() throws Exception {
        String asked = "make the title say Hello and the draft say Bye";
        Object[][] rows = {
                {"out of credit half way", refuse(402, "{\"error\":{\"message\":\"Insufficient credits\"}}")},
                {"key refused half way", refuse(401, "{}")},
                {"service down half way", refuse(502, "<html>nginx</html>")},
                {"the line dies half way", turn("{\"text\":\"\",\"drop\":true}")},
        };
        for (Object[] r : rows) {
            JsonObject no = (JsonObject) r[1];
            Told t = run(project(), asked, words("t-title", "Hello"), no, no, no, no);
            check(r[0] + ": the first part was done", t.changed(), "lines: " + t.chat.lines);
            plain((String) r[0], t.said);
            check(r[0] + ": says part of it is done", has(t.said, "already") && !nothing(t.said), "said: " + t.said);
            check(r[0] + ": says Undo takes it back", has(t.said, "undo"), "said: " + t.said);
            check(r[0] + ": one Undo takes it back", t.undone(), "steps " + AIChatState.stepCount(t.pid));
        }
        // The whole phone goes offline between two steps.
        Told t = run(project(), asked, new Quiet() {
            @Override public void beforeAnswer(int n, JsonObject body) { if (n == 2) android.content.Context.benchOffline = true; }
        }, words("t-title", "Hello"), turn("{\"text\":\"\",\"drop\":true}"), turn("{\"text\":\"\",\"drop\":true}"));
        android.content.Context.benchOffline = false;
        plain("offline half way", t.said);
        check("offline half way: says it is the phone", has(t.said, "isn't online"), "said: " + t.said);
        check("offline half way: says part of it is done", has(t.said, "already") && has(t.said, "undo"), "said: " + t.said);
        android.content.Context.benchOffline = true;
        t = run(project(), "make the title say Hello");
        android.content.Context.benchOffline = false;
        check("offline from the start: says it is the phone", has(t.said, "isn't online"), "said: " + t.said);
        check("offline from the start: says nothing was changed", nothing(t.said), "said: " + t.said);
    }

    /** An AI on her own computer, by its Wi-Fi address: this phone refuses to send unprotected words, and says so. */
    static void refusedHere() {
        String s = JoybotAgent.friendlyNetworkError(new java.io.IOException("Cleartext HTTP traffic to 192.168.1.20 not permitted"));
        plain("refused by this phone", s);
        check("refused by this phone: points to the cable", s.contains("USB cable") && !s.contains("Try again in a moment"), "said: " + s);
    }

    // ── 3. A reply cut off ──
    static void cut() throws Exception {
        Told t = run(project(), "what would suit the mood of this video?", turn("{\"text\":\"Something slow and warm, with\",\"drop\":true}"));
        check("the line dies in an answer: what came stays", has(t.said, "slow and warm"), "said: " + t.said);
        check("the line dies in an answer: he says so", has(t.said, "cut short"), "said: " + t.said);

        JsonObject typed = turn("{\"text\":\"{\\\"tool\\\":\\\"set_text_words\\\",\\\"args\\\":{\\\"text\\\":\\\"t-ti\",\"finish\":\"length\"}");
        t = run(project(), "make the title say Hello", typed, typed, typed);
        plain("a typed step cut in half", t.said);
        check("a typed step cut in half: says nothing was changed", nothing(t.said) && !t.changed(), "said: " + t.said);

        JsonObject half = turn("{\"calls\":[{\"name\":\"set_text_words\",\"rawArgs\":\"{\\\"text\\\":\\\"t-ti\"}],\"finish\":\"length\"}");
        t = run(project(), "make the title say Hello", half, half, half, half, half, half, half, half, half, half);
        check("a service that always cuts off: he gives up soon", t.asked <= 4, "asked " + t.asked + " times");
        plain("a service that always cuts off", t.said);
        check("a service that always cuts off: says nothing was changed", nothing(t.said), "said: " + t.said);

        JsonObject boast = turn("{\"text\":\"Done, the title now says Hello and\",\"finish\":\"length\"}");
        t = run(project(), "make the title say Hello", boast, boast);
        check("a cut-off boast: never says it's done when it isn't", !has(t.said, "done, the title") && nothing(t.said), "said: " + t.said);

        t = run(project(), "make the title say Hello", words("t-title", "Hello"), turn("{\"text\":\"The title says Hello now, and I al\",\"drop\":true}"));
        check("cut off while telling: the change is kept and told", t.changed() && has(t.said, "says hello") && has(t.said, "cut short"), "said: " + t.said);
        check("a finished change can be kept as a recipe", t.f != null && t.f.calls.size() == 1, "calls kept: " + (t.f == null ? -1 : t.f.calls.size()));
        check("cut off while telling: one Undo", t.undone(), "");
    }

    // ── 4. Asking for the impossible ──
    static void impossible() throws Exception {
        Object[][] rows = {
                {"a tool that doesn't exist", call("teleport_clip", "{\"id\":\"t-title\"}")},
                {"an item that doesn't exist", words("9f1c2a77-aaaa-bbbb-cccc-0123456789ab", "Hi")},
                {"a time before the start", call("set_item_time", "{\"id\":\"t-title\",\"startMs\":-5000,\"endMs\":-1}")},
                {"words where a number belongs", call("set_item_time", "{\"id\":\"t-title\",\"startMs\":\"soon\",\"endMs\":{}}")},
                {"a missing piece", call("set_text_words", "{}")},
                {"a clip that isn't there", call("delete_clip", "{\"clipId\":\"c-nope\"}")},
                {"an edit list that makes no sense", call("apply_edit_script", "{\"script\":\"make it nice\"}")},
                {"a speed of nothing", call("set_clip_speed", "{\"clipId\":\"c-beach\",\"speed\":\"NaN\"}")},
        };
        for (Object[] r : rows) {
            Told t = run(project(), "make the title fly to the moon", (JsonObject) r[1], text("Done! The title flies to the moon now."),
                    text("Done! The title flies to the moon now."));
            check(r[0] + ": nothing changed in the film", !t.changed(), "lines " + t.chat.lines);
            plain((String) r[0], t.said);
            check(r[0] + ": says nothing was changed", nothing(t.said), "said: " + t.said);
            for (String l : t.chat.lines) plain(r[0] + ", the small line", line(l));
        }
        JsonObject same = words("nobody", "Hi");
        Told t = run(project(), "make the title say Hi", same, same, same, same, same, same, same, same, same, same);
        check("the same impossible step again and again: he gives up soon", t.asked <= 4, "asked " + t.asked + " times");
        plain("the same impossible step again and again", t.said);
        check("the same impossible step again and again: says nothing was changed", nothing(t.said), "said: " + t.said);

        t = run(project(), "make the title say Hello and the moon say Bye", words("t-title", "Hello"), words("moon", "Bye"),
                text("Done! The title says Hello and the moon says Bye."));
        plain("one step worked and one couldn't", t.said);
        check("one step worked and one couldn't: he says so", has(t.said, "not all of that happened"), "said: " + t.said);
        check("one step worked and one couldn't: one Undo", t.undone(), "");
    }

    /** What the chat's small line shows of a tool's answer (PlainTrouble.step once it exists). */
    static String line(String l) {
        String body = l.substring(l.indexOf(" → ") + 3);
        try {
            return (String) Class.forName("com.fadcam.ui.faditor.ai.joybot.PlainTrouble").getMethod("step", String.class).invoke(null, body);
        } catch (Exception e) {
            return body.replaceFirst("^Error:\\s*", "").split("\n")[0];
        }
    }

    // ── 5. The room closed, and two at once ──
    static void over(JoybotAgent.Ask a) {
        for (int i = 0; i < 200 && JoybotAgent.liveFor(a.key()) != null; i++) FakeProvider.sleep(50);
        FakeProvider.sleep(300);
    }

    static void closedAndTwo() throws Exception {
        // Asked in JoyBrush, the chat closed, the lobby's chat opened: the answer waits for its own chat.
        FakeProvider p = serve(new Quiet(), turn("{\"text\":\"Warm colours suit it.\",\"delayMs\":700}"));
        JoybotAgent.Ask brush = ask(null, IdeaEngine.Room.JOYBRUSH, "which colours suit this drawing?");
        JoybotAgent.attach(new Chat(brush.key()));
        JoybotAgent.ask(ctx, brush);
        FakeProvider.sleep(200);
        Chat lobby = new Chat(JoybotAgent.conversationKey(null, IdeaEngine.Room.LOBBY));
        JoybotAgent.attach(lobby);
        over(brush);
        check("asked in JoyBrush, chat closed: the lobby's chat isn't given the answer", lobby.done.isEmpty() && lobby.shown.isEmpty(), "got " + lobby.done.size());
        check("nor is it told there later", waiting(lobby.key, null).isEmpty(), "");
        List<JoybotAgent.Finished> w = waiting(brush.key(), null);
        check("JoyBrush's chat gets it when it opens again", w.size() == 1 && has(w.get(0).reply, "warm"), "" + w.size());
        p.stop();

        // A change made with every chat closed: told once, undone in one press.
        String pid = project(), before = json(pid);
        p = serve(new Quiet(), words("t-title", "Hello"), text("The title says Hello."));
        JoybotAgent.attach(null);
        JoybotAgent.Ask a = ask(pid, IdeaEngine.Room.STUDIO, "make the title say Hello");
        JoybotAgent.ask(ctx, a);
        over(a);
        w = waiting(a.key(), pid);
        check("closed while he worked: told when the chat opens", w.size() == 1 && w.get(0).step != null, "" + w.size());
        check("closed while he worked: told once", waiting(a.key(), pid).isEmpty(), "");
        check("closed while he worked: one Undo", AIChatState.stepCount(pid) == 1 && DirectRunner.undo(ctx, pid) && json(pid).equals(before), "");
        p.stop();

        // Two films at once: the second is told what it waits for, and each gets its own answer.
        String one = project(), two = project();
        p = serve(new Quiet(), turn("{\"text\":\"Answer for one.\",\"delayMs\":1500}"), text("Answer for two."));
        JoybotAgent.Ask q1 = ask(one, IdeaEngine.Room.STUDIO, "what suits film one?"), q2 = ask(two, IdeaEngine.Room.STUDIO, "what suits film two?");
        JoybotAgent.attach(null);
        JoybotAgent.ask(ctx, q1);
        FakeProvider.sleep(300);
        Chat c2 = new Chat(q2.key());
        JoybotAgent.attach(c2);
        JoybotAgent.ask(ctx, q2);
        FakeProvider.sleep(500);
        check("two at once: the second is told what it waits for", !c2.shown.isEmpty() && has(c2.shown.get(0), "film one"), "shown " + c2.shown);
        JoybotAgent.Finished f2 = c2.await();
        w = waiting(q1.key(), one);
        check("two at once: each gets its own answer", f2 != null && has(f2.reply, "for two") && w.size() == 1 && has(w.get(0).reply, "for one"),
                (f2 == null ? "none" : f2.reply) + " / " + w.size());
        p.stop();
    }

    /** What waits for one chat: by conversation once that exists (takeWaitingFor), by project before. */
    @SuppressWarnings("unchecked")
    static List<JoybotAgent.Finished> waiting(String key, String pid) throws Exception {
        try {
            return (List<JoybotAgent.Finished>) JoybotAgent.class.getMethod("takeWaitingFor", String.class).invoke(null, key);
        } catch (NoSuchMethodException e) {
            return (List<JoybotAgent.Finished>) JoybotAgent.class.getMethod("takeWaiting", String.class).invoke(null, pid);
        }
    }

    // ── 6. Stopped half way ──
    static void stopped() throws Exception {
        final JoybotAgent.Ask[] live = new JoybotAgent.Ask[1];
        String pid = project(), before = json(pid);
        FakeProvider p = serve(new Quiet() {
            @Override public void duringAnswer(int n, int chunk) { if (n == 2 && chunk == 1) JoybotAgent.cancel(live[0].key()); }
        }, words("t-title", "Hello"), turn("{\"text\":\"And now the draft\",\"chunkDelayMs\":300}"));
        live[0] = ask(pid, IdeaEngine.Room.STUDIO, "make the title say Hello and the draft say Bye");
        Chat c = new Chat(live[0].key());
        JoybotAgent.attach(c);
        JoybotAgent.ask(ctx, live[0]);
        String told = standing(c.await());
        check("stopped half way: says part of it is done, and Undo", has(told, "already") && has(told, "undo"), "told: " + told);
        check("stopped half way: one Undo", AIChatState.stepCount(pid) == 1 && DirectRunner.undo(ctx, pid) && json(pid).equals(before), "");
        p.stop();

        p = serve(new Quiet() {
            @Override public void duringAnswer(int n, int chunk) { if (chunk == 1) JoybotAgent.cancel(live[0].key()); }
        }, turn("{\"text\":\"I will change the title\",\"chunkDelayMs\":300}"));
        live[0] = ask(project(), IdeaEngine.Room.STUDIO, "make the title say Hello");
        c = new Chat(live[0].key());
        JoybotAgent.attach(c);
        JoybotAgent.ask(ctx, live[0]);
        told = standing(c.await());
        check("stopped before he did anything: says nothing was changed", nothing(told), "told: " + told);
        p.stop();
    }

    /** Finished.standing: how the work stands, for a request that was stopped (once it exists). */
    static String standing(JoybotAgent.Finished f) {
        try { return (String) JoybotAgent.Finished.class.getField("standing").get(f); } catch (Exception e) { return null; }
    }

    // ── 7. A very long chat ──
    static void longChat() throws Exception {
        String pid = project();
        List<JSONObject> h = JoybotAgent.history(JoybotAgent.conversationKey(pid, IdeaEngine.Room.STUDIO));
        h.add(new JSONObject().put("role", "system").put("content", "you are joybot"));
        StringBuilder long1 = new StringBuilder();
        for (int i = 0; i < 20; i++) long1.append(" about the film");
        for (int i = 0; i < 400; i++) {
            h.add(new JSONObject().put("role", "user").put("content", "question " + i + long1));
            h.add(new JSONObject().put("role", "assistant").put("content", "answer " + i + long1));
        }
        JsonObject tooLong = refuse(400, "{\"error\":{\"message\":\"This model's maximum context length is 16384 tokens. However, your"
                + " messages resulted in 30211 tokens.\",\"code\":\"context_length_exceeded\"}}");
        Told t = run(pid, "what suits the ending?", tooLong, text("A slow fade suits it."));
        check("a very long chat: he drops the oldest talk and answers", has(t.said, "slow fade"), "said: " + t.said);
        List<FakeProvider.Seen> s = t.service.seen;
        check("a very long chat: the second try is smaller", s.size() == 2 && s.get(1).chars < s.get(0).chars, "asked " + s.size());
        check("a very long chat: this question is still in it", s.size() == 2 && FakeProvider.mentions(s.get(1).body, "suits the ending"), "");
        t = run(project(), "make the title say Hello", tooLong, tooLong, tooLong, tooLong);
        plain("too long even alone", t.said);
        check("too long even alone: tried at most twice", t.asked <= 2, "asked " + t.asked);
        check("too long even alone: says it was too much", has(t.said, "too much") && nothing(t.said), "said: " + t.said);
    }

    static void wipe(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) wipe(x);
        f.delete();
    }

    public static void main(String[] a) throws Exception {
        File dir = new File("tools/jvm-harness/out-joybot-runs/trouble");
        wipe(dir);
        ctx = new android.content.Context(new File(dir, "files"), new File(System.getProperty("bench.assets")));
        st = new ProjectStorage(ctx);
        fixture = JoybotBench.read(new File(JoybotBench.HOME, "fixtures/studio-basic.project.json"));
        service();
        halfway();
        refusedHere();
        cut();
        impossible();
        closedAndTwo();
        stopped();
        longChat();
        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
