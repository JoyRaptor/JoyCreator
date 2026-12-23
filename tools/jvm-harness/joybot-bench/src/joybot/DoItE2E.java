package com.fadcam.ui.faditor.ai.joybot;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AIToolExecutor;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transcript.TranscriptionEngine;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * BOT2-j: every "Do it for me" that needs no speech engine, run as the chat runs it (DirectRunner.runNow): the job is
 * done on every clip, one Undo takes it all back, and the awkward presses are safe: nothing there, twice, and a project
 * that changed after the question. Then the same beside an open Studio (its own undo step).
 * Run:  bash tools/jvm-harness/run-joybot-bench.sh --doit
 */
public final class DoItE2E {
    static int pass, fail, presses;
    static final String PID = "doit-proj";
    static android.content.Context ctx;
    static ProjectStorage st;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS " + what); }
        else { fail++; System.out.println("FAIL " + what + "   " + detail); }
    }

    static JsonObject clip(String id, int... ums) {
        JsonObject c = new JsonObject();
        c.addProperty("id", id);
        c.addProperty("sourceUri", "file:///bench/media/" + id + ".mp4");
        c.addProperty("inPointMs", 0); c.addProperty("outPointMs", 10000); c.addProperty("sourceDurationMs", 10000);
        c.addProperty("speedMultiplier", 1.0); c.addProperty("volumeLevel", 1.0); c.addProperty("cropPreset", "none");
        c.addProperty("cropRight", 1.0); c.addProperty("cropBottom", 1.0); c.addProperty("displayName", id);
        JsonArray words = new JsonArray();
        for (int i = 0; i < 20; i++) {
            boolean um = false;
            for (int u : ums) um |= u == i;
            JsonObject w = new JsonObject();
            w.addProperty("t", um ? "um" : "word" + i); w.addProperty("s", 200 + i * 450); w.addProperty("e", 550 + i * 450);
            words.add(w);
        }
        JsonObject t = new JsonObject();
        t.addProperty("id", id + "-t"); t.addProperty("label", "First"); t.addProperty("engine", "vosk"); t.add("words", words);
        JsonArray ts = new JsonArray();
        ts.add(t);
        c.add("transcripts", ts); c.addProperty("activeTranscript", 0);
        c.addProperty("captionsEnabled", false); c.addProperty("captionStyleId", "pop");
        return c;
    }

    static void put(JsonObject... clips) {
        JsonObject d = new JsonObject(), tl = new JsonObject();
        d.addProperty("schemaVersion", 7); d.addProperty("id", PID); d.addProperty("name", "Do it");
        d.addProperty("createdAt", 1L); d.addProperty("lastModified", 1L);
        JsonArray a = new JsonArray();
        for (JsonObject c : clips) a.add(c);
        tl.add("clips", a); d.add("timeline", tl);
        FaditorProject p = st.fromJson(d.toString());
        if (p == null || !st.save(p)) throw new IllegalStateException("fixture did not load/save");
        AIChatState.drainSteps(PID);
    }

    static String json() { return st.toJson(st.load(PID)).replaceAll("\"lastModified\":\\s*\\d+", ""); }

    static JsonObject timeline() { return JsonParser.parseString(st.toJson(st.load(PID))).getAsJsonObject().getAsJsonObject("timeline"); }

    static int seams() { return timeline().has("transitions") ? timeline().getAsJsonArray("transitions").size() : 0; }

    static int captioned() {
        int n = 0;
        for (JsonElement c : timeline().getAsJsonArray("clips")) {
            JsonObject o = c.getAsJsonObject();
            if (o.has("captionsEnabled") && o.get("captionsEnabled").getAsBoolean()) n++;
        }
        return n;
    }

    static int cuts() {
        int n = 0;
        for (JsonElement c : timeline().getAsJsonArray("clips")) {
            JsonObject o = c.getAsJsonObject();
            if (o.has("removedSpans")) n += o.getAsJsonArray("removedSpans").size();
        }
        return n;
    }

    static Idea asked(String job) {
        IdeaEngine.Offer o = JoybotPulse.offerBlocking(ctx, PID, IdeaEngine.Room.STUDIO);
        return o == null ? null : o.canDo(job);
    }

    static DirectRunner.Result press(Idea i, String job) {
        AIChatState.liveWriteRequest = "press-" + (++presses);
        return DirectRunner.runNow(ctx, PID, IdeaEngine.Room.STUDIO, i, job, null, null);
    }

    static void job(String job, java.util.function.BooleanSupplier whole) {
        put(clip("a", 4, 9), clip("b"), clip("c", 7));
        String was = json();
        Idea i = asked(job);
        check(job + ": offered", i != null, "");
        if (i == null) return;
        check(job + ": asking changes nothing", json().equals(was), "");
        DirectRunner.Result r = press(i, job);
        check(job + ": runs", r.error == null && r.changed, r.error + " / " + r.note);
        check(job + ": does every clip", whole.getAsBoolean(), "captions " + captioned() + " cuts " + cuts() + " blends " + seams());
        check(job + ": one undo step", AIChatState.stepCount(PID) == 1, "" + AIChatState.stepCount(PID));
        String done = json();
        DirectRunner.Result again = press(i, job);
        check(job + ": pressed again, nothing more happens and he says why", json().equals(done)
                && AIChatState.stepCount(PID) == 1 && again.note != null && again.error == null, again.error + " / " + again.note);
        check(job + ": one Undo takes it all back", DirectRunner.undo(ctx, PID) && json().equals(was), json());
    }

    public static void main(String[] a) throws Exception {
        File dir = new File("tools/jvm-harness/out-joybot-runs/doit");
        MarkerUndoE2E.wipe(dir);
        ctx = new android.content.Context(new File(dir, "files"), new File(System.getProperty("bench.assets")));
        st = new ProjectStorage(ctx);

        job("captions_new", () -> captioned() == 3);
        job("cut_ums", () -> cuts() == 3);
        job("transitions", () -> seams() == 2);

        // The project changed between the question and the press.
        put(clip("a", 4, 9), clip("b"), clip("c", 7));
        Idea cut = asked("cut_ums"), blend = asked("transitions"), cap = asked("captions_new");
        put(clip("b"), clip("c", 7));
        DirectRunner.Result r = press(cut, "cut_ums");
        check("a clip deleted since: the ums still there are cut", r.error == null && cuts() == 1, r.error + " " + cuts());
        r = press(cap, "captions_new");
        check("a clip deleted since: the clips still there get captions", r.error == null && captioned() == 2, r.error + " " + captioned());
        r = press(blend, "transitions");
        check("too few clips now: no blend, and he says so", r.error == null && r.note != null && seams() == 0, r.error + " " + seams());
        put();
        for (Object[] x : new Object[][]{{cut, "cut_ums"}, {blend, "transitions"}, {cap, "captions_new"}}) {
            String was = json();
            r = press((Idea) x[0], (String) x[1]);
            check("everything deleted: " + x[1] + " says so and touches nothing", r.error == null && r.note != null
                    && json().equals(was) && AIChatState.stepCount(PID) == 0, r.error + " / " + r.note);
        }
        for (String k : new String[]{"captions_new", "cut_ums", "transitions", "silences", "visualizer", "transcribe"}) {
            check("empty project: " + k + " is not offered", asked(k) == null, "");
        }

        // Beside an open Studio: the change is its own step, and the card can take it back.
        put(clip("a", 4, 9), clip("b"), clip("c", 7));
        final Deque<String> undo = new ArrayDeque<>();
        final String[] request = {""};
        AIChatState.LiveEditor studio = new AIChatState.LiveEditor() {
            @Override public String snapshotJson() { return st.toJson(st.load(PID)); }

            @Override public boolean adopt(String j, String label, String req) {
                if (!req.equals(request[0])) undo.push(snapshotJson());
                request[0] = req;
                return st.save(st.fromJson(j));
            }

            @Override public boolean takeBack(String req) {
                if (!req.equals(request[0]) || undo.isEmpty()) return false;
                request[0] = "";
                return st.save(st.fromJson(undo.pop()));
            }
        };
        AIChatState.setLiveEditor(PID, studio);
        String was = json();
        r = press(asked("captions_new"), "captions_new");
        check("beside the Studio: done on every clip as one Studio step", r.error == null && captioned() == 3 && undo.size() == 1,
                r.error + " steps " + undo.size());
        check("beside the Studio: the card knows what to undo", r.liveRequest != null && r.step == null, "" + r.liveRequest);
        check("beside the Studio: Undo takes it all back", r.liveRequest != null && studio.takeBack(r.liveRequest)
                && json().equals(was), json());
        AIChatState.clearLiveEditor(studio);

        // Hidden ums are found by comparing two engines: the second must never quietly be the first again.
        java.util.function.Predicate<TranscriptionEngine.ModelType> onlyFast = m -> m == TranscriptionEngine.ModelType.FAST;
        check("plain transcribing takes the model that is there", AIToolExecutor.modelFor("whisper", false, onlyFast)
                == TranscriptionEngine.ModelType.FAST, "");
        check("comparing: Whisper asked for is Whisper, not the fast one again", AIToolExecutor.modelFor("whisper", true, onlyFast)
                == TranscriptionEngine.ModelType.WHISPER_BASE_EN, "" + AIToolExecutor.modelFor("whisper", true, onlyFast));
        check("comparing: Vosk asked for is Vosk", AIToolExecutor.modelFor("vosk", true,
                m -> m == TranscriptionEngine.ModelType.WHISPER_BASE_EN) == TranscriptionEngine.ModelType.FAST, "");

        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
