package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AIToolExecutor;
import com.fadcam.ui.faditor.ai.AiKey;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;

/**
 * Runs an idea's tool steps straight through the tool executor — no model, no network unless a
 * step itself needs one — and reports what changed.
 *
 * <p>It is also where "one request, one undo step" is enforced for these: the project is read
 * from disk before the first step, and if anything changed by the end that before-state is parked
 * as one {@link AIChatState.Step}, labelled with the idea's own words.</p>
 */
public final class DirectRunner {

    private DirectRunner() {}

    public static final class Result {
        /** Plain-words "what changed", or null when nothing measurable did. */
        @Nullable public String summary;
        /** The tool's own words, for results that are information rather than a change. */
        @Nullable public String details;
        /** First failure, in the tool's words; null when every step ran. */
        @Nullable public String error;
        /** The undo step this run parked, or null when nothing changed. */
        @Nullable public AIChatState.Step step;
        /** The editor on screen took the change as its own undo step: what to hand {@link AIChatState.LiveEditor#takeBack}. */
        @Nullable public String liveRequest;
        /** Nothing was run, and why, in plain words (the project had changed since the button was offered). */
        @Nullable public String note;
        /** What really ran: the idea as the project was when it started. */
        @Nullable public Idea ran;
        /** Something changed (even when the step was recorded by the editor on screen). */
        public boolean changed;
        /** The project read back afterwards (for "Show me" and the next ideas). */
        @Nullable public ProjectFacts after;
        /** The project as it was before the run, for the before/after pictures. */
        @Nullable public ProjectFacts before;
        /** An item this run ADDED (a slide on top, a picture, a clip), for "Show me"; else null. */
        @Nullable public String newItemId;
    }

    /** Every clip and layer id in the project, to see what a run added. */
    @NonNull
    private static java.util.Set<String> itemIds(@NonNull FaditorProject p) {
        java.util.Set<String> ids = new java.util.LinkedHashSet<>();
        com.fadcam.ui.faditor.model.Timeline tl = p.getTimeline();
        for (int i = 0; i < tl.getClipCount(); i++) ids.add(tl.getClip(i).getId());
        for (com.fadcam.ui.faditor.model.Clip c : tl.getOverlayClips()) ids.add(c.getId());
        for (com.fadcam.ui.faditor.layers.Track t : tl.getLayers()) {
            for (com.fadcam.ui.faditor.layers.TimedItem it : t.getItems()) ids.add(it.getId());
        }
        return ids;
    }

    public interface Cancelled { boolean isCancelled(); }

    /**
     * {@link #run} for a button that may be old: the project is read again first, and the job is what it should be NOW
     * ({@link IdeaEngine.Offer#now}). A clip deleted since is left out; with nothing left to do it says so and stops.
     */
    @WorkerThread
    @NonNull
    public static Result runNow(@NonNull Context context, @NonNull String projectId, @NonNull IdeaEngine.Room room,
                                @NonNull Idea idea, @Nullable String job,
                                @Nullable AIToolExecutor.ProgressListener progress, @Nullable Cancelled cancelled) {
        Idea todo = idea;
        if (IdeaEngine.isProjectJob(idea.key)) {
            IdeaEngine.Offer now = JoybotPulse.offerBlocking(context, projectId, room);
            Result none = new Result();
            if (now == null) { none.error = "I couldn't open this project."; return none; }
            todo = now.now(idea, job);
            if (todo == null) { none.note = IdeaEngine.nothingLeft(idea.key); return none; }
        }
        Result r = run(context, projectId, todo, progress, cancelled);
        r.ran = todo;
        return r;
    }

    /** Run every step of {@code idea}; stops at the first error or when cancelled between steps. */
    @WorkerThread
    @NonNull
    public static Result run(@NonNull Context context, @NonNull String projectId, @NonNull Idea idea,
                             @Nullable AIToolExecutor.ProgressListener progress,
                             @Nullable Cancelled cancelled) {
        return run(context, projectId, idea.steps, "Joybot: " + idea.undoLabel, progress, cancelled);
    }

    @WorkerThread
    @NonNull
    public static Result run(@NonNull Context context, @NonNull String projectId,
                             @NonNull List<Idea.Step> steps, @NonNull String undoLabel,
                             @Nullable AIToolExecutor.ProgressListener progress,
                             @Nullable Cancelled cancelled) {
        Context app = context.getApplicationContext();
        Result r = new Result();
        ProjectStorage storage = new JoybotStorage(app);
        boolean online = AiService.ready(app, AiKey.get(app));
        FaditorProject p0 = storage.load(projectId);
        if (p0 == null) { r.error = "I couldn't open this project."; return r; }
        // With its markers (bookmarks.json): a marker-only request is a change, and Undo takes it back (BOT1-d).
        java.io.File dir = storage.projectDir(projectId);
        String before = ChatMarks.with(dir, storage.toJson(p0));
        ProjectFacts f0 = ProjectFactsReader.read(app, p0, online);

        // Progress says WHICH clip and how far through the list, so "Transcribe all 4" is followable.
        java.util.Map<String, String> names = new java.util.HashMap<>();
        for (ProjectFacts.ClipFacts c : f0.spine) names.put(c.id, c.name);
        for (ProjectFacts.ClipFacts c : f0.audio) names.put(c.id, c.name);
        StringBuilder details = new StringBuilder();
        String request = AIChatState.liveWriteRequest;
        boolean parked = false;
        for (int si = 0; si < steps.size(); si++) {
            Idea.Step s = steps.get(si);
            if (cancelled != null && cancelled.isCancelled()) { r.error = "Stopped."; break; }
            final String where = stepWords(s, names, si, steps.size());
            AIToolExecutor ex = new AIToolExecutor(app, projectId, progress == null ? null
                    : (task, percent) -> progress.onProgress(where.isEmpty() ? task : where, percent));
            String out;
            long unsaved = JoybotStorage.saveFailures();
            try {
                out = ex.executeTool(s.tool, toJson(s.args));
            } catch (Exception e) {
                out = "Error: " + PlainTrouble.why(e, PlainTrouble.STEP_FAILED);
            }
            if (JoybotStorage.saveFailures() != unsaved && !storage.exists(projectId)) out = GONE;
            else if (!isFailure(out) && JoybotStorage.saveFailures() != unsaved) {
                out = "Error: the project couldn't be saved just now, so that part didn't happen. Try it again.";
            }
            // Parked at the first change, not at the end: a chat closed half way hands the rest to the editor, whose
            // step it joins by the same request (one press, one step).
            if (!parked && !JoybotStorage.isLive(projectId)) {
                FaditorProject now = storage.load(projectId);
                if (now != null && !ChatMarks.with(dir, storage.toJson(now)).equals(before)) {
                    AIChatState.pushStep(projectId, undoLabel, before, request);
                    parked = true;
                }
            }
            if (isFailure(out)) { r.error = out; break; }
            if (details.length() > 0) details.append('\n');
            details.append(out);
        }

        FaditorProject p1 = storage.load(projectId);
        if (p1 != null) {
            String after = ChatMarks.with(dir, storage.toJson(p1));
            // With the editor on screen the editor adopted each change as it was saved and recorded
            // the undo step itself; parking another here would make a second one.
            r.changed = !after.equals(before);
            if (r.changed && JoybotStorage.isLive(projectId)) {
                r.liveRequest = request;
            } else if (r.changed) {
                if (!parked) AIChatState.pushStep(projectId, undoLabel, before, request);
                AIChatState.signalModified(projectId, undoLabel);
                r.step = AIChatState.peekStep(projectId);
                if (r.step != null) r.step.after = JoybotAgent.fingerprint(storage.toJson(p1));
            }
            java.util.Set<String> was = itemIds(p0);
            for (String id : itemIds(p1)) if (!was.contains(id)) { r.newItemId = id; break; }
            r.after = ProjectFactsReader.read(app, p1, online);
            r.before = f0;
            r.summary = Outcome.describe(f0, r.after);
        }
        r.details = details.length() == 0 ? null : details.toString();
        return r;
    }

    /** What a step answers when its project was deleted meanwhile. */
    static final String GONE = "Error: that project isn't there any more, so nothing was changed.";

    /** How an Undo ended. */
    public enum Undone {
        YES,
        /** Nothing of his to take back there. */
        NOTHING,
        /** The project was deleted: nothing is written, or half of it would come back. */
        GONE,
        /** The project holds newer work than his change: putting the old state back would take that along. */
        MOVED_ON,
        /** It could not be written; the step is still there. */
        FAILED
    }

    /** {@link #takeBack}, and whether it did. */
    @WorkerThread
    public static boolean undo(@NonNull Context context, @NonNull String projectId) {
        return takeBack(context, projectId) == Undone.YES;
    }

    /**
     * Undo the newest Joybot step for this project by writing its before-state back: only while the project is still as
     * that step left it. A rename since doesn't stop it, and the person's name stays.
     */
    @WorkerThread
    @NonNull
    public static Undone takeBack(@NonNull Context context, @NonNull String projectId) {
        AIChatState.Step s = AIChatState.peekStep(projectId);
        if (s == null) return Undone.NOTHING;
        ProjectStorage sees = new JoybotStorage(context.getApplicationContext());
        if (!JoybotStorage.isLive(projectId) && !sees.exists(projectId)) {
            AIChatState.drainSteps(projectId);
            return Undone.GONE;
        }
        FaditorProject now = sees.load(projectId);
        if (now == null) return Undone.FAILED;
        if (s.after != null && !s.after.equals(JoybotAgent.fingerprint(sees.toJson(now)))) return Undone.MOVED_ON;
        if (AIChatState.popStep(projectId) != s) return Undone.FAILED;
        // With the editor on screen (his chat inside it, TAB-1 K7b) the before-state goes to the editor as its own undo
        // step, never to the file under it: a reload from the file would throw away what the person did since.
        ProjectStorage storage = JoybotStorage.isLive(projectId)
                ? new JoybotStorage(context.getApplicationContext())
                : new ProjectStorage(context.getApplicationContext());
        FaditorProject restored = storage.fromJson(s.before);
        if (restored != null && !com.fadcam.ui.faditor.ai.joybot.his.HisLog.named(context, projectId, now.getName())) restored.setName(now.getName());
        boolean saved = restored != null && (storage instanceof JoybotStorage
                ? ((JoybotStorage) storage).saveAs(restored, s.label + ", taken back", "")
                : storage.save(restored));
        // Markers live beside project.json: without the editor on screen, put them back too (BOT1-d).
        if (saved && !(storage instanceof JoybotStorage)) ChatMarks.restore(storage.projectDir(projectId), s.before);
        if (!saved) {
            // Put it back: an undo that could not be written must not vanish from the list.
            AIChatState.putBack(s);
            return Undone.FAILED;
        }
        if (!(storage instanceof JoybotStorage) || !JoybotStorage.isLive(projectId)) AIChatState.signalModified(projectId);
        return Undone.YES;
    }

    /** "Transcribing “Take 2” (2 of 4)", or "" for steps that name no clip. */
    @NonNull
    static String stepWords(@NonNull Idea.Step s, @NonNull java.util.Map<String, String> names, int i, int n) {
        Object id = s.args.get("clipId");
        if (id == null) id = s.args.get("audioClipId");
        String name = id == null ? null : names.get(String.valueOf(id));
        String verb;
        switch (s.tool) {
            case "generate_transcript": verb = "Transcribing"; break;
            case "toggle_captions": verb = "Turning on captions for"; break;
            case "cut_all_fillers": verb = "Cutting the ums in"; break;
            case "detect_silence": verb = "Listening for quiet parts in"; break;
            case "remove_silence": verb = "Cutting silences in"; break;
            case "set_caption_style": verb = "Styling the captions for"; break;
            case "auto_chapters": verb = "Making chapters for"; break;
            case "make_voiceover": verb = "Speaking a voiceover for"; break;   // P073
            case "ai_enhance": return n > 1 ? "Finding the ums (" + (i + 1) + " of " + n + ")" : "Finding the ums";
            default: verb = "Working on"; break;
        }
        if (name == null) return n > 1 ? "Step " + (i + 1) + " of " + n : "";
        return verb + " “" + name + "”" + (n > 1 ? " (" + (i + 1) + " of " + n + ")" : "");
    }

    /** The tool vocabulary for "that didn't work". */
    public static boolean isFailure(@Nullable String out) {
        if (out == null) return true;
        String t = out.trim();
        return t.startsWith("Error") || t.startsWith("Apply failed") || t.startsWith("Validation failed")
                || t.startsWith("Synthesis failed") || t.startsWith("Fix failed")
                || t.startsWith("Which one? ");   // a name that fits several: nothing was done yet
    }

    @NonNull
    static JSONObject toJson(@NonNull Map<String, Object> args) throws Exception {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, Object> e : args.entrySet()) o.put(e.getKey(), wrap(e.getValue()));
        return o;
    }

    @SuppressWarnings("unchecked")
    private static Object wrap(Object v) throws Exception {
        if (v instanceof Map) return toJson((Map<String, Object>) v);
        if (v instanceof List) {
            JSONArray a = new JSONArray();
            for (Object x : (List<Object>) v) a.put(wrap(x));
            return a;
        }
        return v == null ? JSONObject.NULL : v;
    }
}
