package com.fadcam.ui.faditor.ai;

import com.fadcam.ui.faditor.ai.joybot.his.UndoWords;

/**
 * Shared state between the editor and the AI chat assistant.
 *
 * <p>This avoids the stale-project bug: the AI modifies the project on disk,
 * but the editor has an in-memory copy. When the editor resumes, it checks
 * {@link #isModified} and reloads from storage.</p>
 */
public class AIChatState {

    /**
     * The projects an AI tool has changed on disk and no editor has read again yet: id to what was done, in the user's
     * words (the label of the undo step; "" = a generic one). One entry each: a change in a second project used to
     * replace the first one's, whose editor then opened with no undo step for it (12-23).
     */
    private static final java.util.Map<String, String> MODIFIED = new java.util.HashMap<>();

    /** True while the AI chat activity is running (for the editor to know). */
    public static volatile boolean chatActive = false;

    /** Signal that the project was modified by an AI tool. */
    public static void signalModified(String projectId) {
        signalModified(projectId, null);
    }

    /**
     * @param description short human-readable summary of the change (an edit script's own
     *                    {@code description} is exactly this), shown in the undo history
     */
    public static void signalModified(String projectId, String description) {
        // A change the live editor already adopted (and recorded as an undo step) must not make
        // it reload from disk on its next resume and record a second, empty step.
        if (liveEditorFor(projectId) != null) return;
        if (projectId == null) return;
        synchronized (MODIFIED) {
            if (description != null && !description.trim().isEmpty()) MODIFIED.put(projectId, description.trim());
            else if (!MODIFIED.containsKey(projectId)) MODIFIED.put(projectId, "");
        }
    }

    /** Whether an AI tool changed this project on disk since its editor last read it. */
    public static boolean isModified(String projectId) {
        synchronized (MODIFIED) { return MODIFIED.containsKey(projectId); }
    }

    /** What the AI did there, for the undo step's label; "" when it left no words. */
    public static String modifiedWords(String projectId) {
        synchronized (MODIFIED) {
            String w = MODIFIED.get(projectId);
            return w == null ? "" : w;
        }
    }

    /** This project's editor has read it again. */
    public static void clearModified(String projectId) {
        synchronized (MODIFIED) { MODIFIED.remove(projectId); }
    }

    /** Forgets every project's signal. */
    public static void clearModified() {
        synchronized (MODIFIED) { MODIFIED.clear(); }
    }

    // ── Joybot's steps: one undo step per request ────────────────────────────
    //
    // The editor saves before the chat opens and reloads when it comes back, and it used to record
    // everything Joybot did in between as ONE undo step. Owner's rule is one press, one step: each
    // request (a sent message or a tapped idea) is its own step, labelled in plain words. The chat
    // snapshots the project from disk before a request's first change and parks it here; the editor
    // replays the list as that many undo entries. The chat's own Undo button pops the newest.

    /** One Joybot request that changed the project. */
    public static final class Step {
        public final String projectId;
        /** "Joybot's 14 cuts and the transcript" once he has changed something with a name; else the person's words. */
        public volatile String label;
        /** This step took a change of his back (his history): "undo that" is never about it. */
        public final boolean back;
        /** Its change was taken out of the project since, with newer work left standing. */
        public volatile boolean gone;
        /** {@code ProjectStorage.toJson} of the project before this request. */
        public final String before;
        /**
         * The request this step belongs to ("" for none). When the chat closes mid-request, the
         * rest of it lands in the editor live under the same token, and merges into this step.
         */
        public final String request;
        /** The project's shape as this step left it ({@code JoybotAgent.standingStep}); null while unknown. */
        public volatile String after;
        /** When it was made, among everything he did ({@link #nextTurn}): "undo that" takes back the newest. */
        public final long turn = nextTurn();

        Step(String projectId, String label, String before, String request, boolean back) {
            this.projectId = projectId;
            this.back = back;
            this.label = label;
            this.before = before;
            this.request = request == null ? "" : request;
        }
    }

    private static final java.util.concurrent.atomic.AtomicLong TURNS = new java.util.concurrent.atomic.AtomicLong();

    /** A number for something he just did, larger than any before it. */
    public static long nextTurn() { return TURNS.incrementAndGet(); }

    private static final java.util.List<Step> STEPS = new java.util.ArrayList<>();
    /** Project ids whose Joybot steps were all undone in the chat: reload, record nothing. */
    private static final java.util.Set<String> UNDONE_TO_START = new java.util.HashSet<>();

    public static synchronized void pushStep(String projectId, String label, String before) {
        pushStep(projectId, label, before, "");
    }

    public static synchronized void pushStep(String projectId, String label, String before, String request) {
        String named = named(partsOf(request));
        STEPS.add(new Step(projectId, named == null ? label : named, before, request, false));
        UNDONE_TO_START.remove(projectId);
    }

    /** One of his changes taken out from under newer work: an undo step for the editor, nothing "undo that" would take. */
    public static synchronized void pushTakenBack(String projectId, String label, String before) {
        STEPS.add(new Step(projectId, label, before, "", true));
        UNDONE_TO_START.remove(projectId);
    }

    /** What each request has done, for the words on its Undo ({@code his.UndoWords}); the newest hundred. */
    private static final java.util.Map<String, java.util.List<UndoWords.Part>> DID =
            new java.util.LinkedHashMap<String, java.util.List<UndoWords.Part>>() {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, java.util.List<UndoWords.Part>> e) { return size() > 100; }
    };

    /** This request has now done all of that: its step is named after it. */
    public static synchronized void nameStep(String projectId, String request, java.util.List<UndoWords.Part> parts) {
        if (request == null || request.isEmpty()) return;
        DID.put(request, new java.util.ArrayList<>(parts));
        String name = named(parts);
        for (Step s : STEPS) if (name != null && s.request.equals(request) && s.projectId.equals(projectId)) s.label = name;
    }

    /** Null when what he did has no good words. */
    private static String named(java.util.List<UndoWords.Part> parts) {
        String n = UndoWords.whose(parts);
        return "Joybot".equals(n) ? null : n;
    }

    /** What this request has done so far; empty when it is not known. */
    public static synchronized java.util.List<UndoWords.Part> partsOf(String request) {
        java.util.List<UndoWords.Part> l = request == null ? null : DID.get(request);
        return l == null ? new java.util.ArrayList<>() : new java.util.ArrayList<>(l);
    }

    /** That request's change is no longer in the project. */
    public static synchronized void markGone(String projectId, String request) {
        if (request == null || request.isEmpty()) return;
        for (Step s : STEPS) if (s.request.equals(request) && s.projectId.equals(projectId)) s.gone = true;
    }

    /** The newest change of his still there to take back: what "undo that" means. */
    public static synchronized Step peekOwn(String projectId) {
        for (int i = STEPS.size() - 1; i >= 0; i--) {
            Step s = STEPS.get(i);
            if (s.projectId.equals(projectId) && !s.back && !s.gone) return s;
        }
        return null;
    }

    /** The newest step for this project, removed; null when there is none. */
    public static synchronized Step popStep(String projectId) {
        for (int i = STEPS.size() - 1; i >= 0; i--) {
            if (STEPS.get(i).projectId.equals(projectId)) {
                Step s = STEPS.remove(i);
                if (stepCount(projectId) == 0) UNDONE_TO_START.add(projectId);
                return s;
            }
        }
        return null;
    }

    /** Puts a step just popped back as it was: its undo could not be written. */
    public static synchronized void putBack(Step s) {
        STEPS.add(s);
        UNDONE_TO_START.remove(s.projectId);
    }

    /** The newest step for this project, left in place; null when there is none. */
    public static synchronized Step peekStep(String projectId) {
        for (int i = STEPS.size() - 1; i >= 0; i--) {
            if (STEPS.get(i).projectId.equals(projectId)) return STEPS.get(i);
        }
        return null;
    }

    public static synchronized int stepCount(String projectId) {
        int n = 0;
        for (Step s : STEPS) if (s.projectId.equals(projectId)) n++;
        return n;
    }

    /** This project's steps, oldest first, removed from the list (the editor took them). */
    public static synchronized java.util.List<Step> drainSteps(String projectId) {
        java.util.List<Step> out = new java.util.ArrayList<>();
        for (java.util.Iterator<Step> it = STEPS.iterator(); it.hasNext(); ) {
            Step s = it.next();
            if (s.projectId.equals(projectId)) { out.add(s); it.remove(); }
        }
        return out;
    }

    /** True once if every Joybot step for this project was undone in the chat. */
    public static synchronized boolean takeUndoneToStart(String projectId) {
        return UNDONE_TO_START.remove(projectId);
    }

    /**
     * Which project the requests below are for (null: whichever opens next). An editor that opens another project drops
     * them: "no longer overlap at transitions", left behind by a project that never opened, changed the next one (12-23).
     */
    private static volatile String editorRequestsFor = null;

    public static void requestsFor(String projectId) { editorRequestsFor = projectId; }

    /** Called by an editor before it takes the requests: those meant for another project are dropped. */
    public static void dropRequestsNotFor(String projectId) {
        String whose = editorRequestsFor;
        editorRequestsFor = null;
        if (whose == null || whose.equals(projectId)) return;
        showClipId = null;
        showHowTool = null;
        offerMoments = false;
        openSetting = null;
    }

    /** "Show me": the clip the editor should select when it comes back. */
    public static volatile String showClipId = null;
    /** "Show me how": the Studio tool-strip id (FaditorToolRegistry) the editor points at on return, or null. */
    public static volatile String showHowTool = null;

    /** Joybot's "Add the moments": the editor opens its Detect-moments tick-list when it comes back to the front. */
    public static volatile boolean offerMoments = false;

    /** An Editor setting only the Studio can do ("safezone", "waveform", "avsync", "instep", "selfcontained", "overlap:true"). */
    public static volatile String openSetting = null;

    // ── The live editor: where Joybot writes while the editor is on screen ──────
    //
    // Joybot's long jobs (transcribing four clips) now outlive the chat. If the editor is on screen
    // when one finishes, writing the project FILE would be overwritten by the editor's next save,
    // and reading the file at the start of a long job would undo whatever the person edited
    // meanwhile. So while the editor is resumed it registers here, and Joybot reads from and writes
    // into the editor's open project instead (JoybotStorage). Main thread only for the calls.

    public interface LiveEditor {
        /** {@code ProjectStorage.toJson} of the open project. Called on the main thread. */
        @androidx.annotation.Nullable String snapshotJson();

        /**
         * Take this project as the new state: one undo step labelled {@code label}; a second adopt
         * carrying the same {@code request} merges into that step (one press, one step).
         * Called on the main thread. True when adopted.
         */
        boolean adopt(@androidx.annotation.NonNull String json, @androidx.annotation.NonNull String label,
                      @androidx.annotation.NonNull String request);

        /**
         * The chat's Undo for the change that came with {@code request}: one press of this editor's own Undo, only while
         * that change is still its newest step. False (and nothing touched) when the person has done something since.
         * Called on the main thread.
         */
        default boolean takeBack(@androidx.annotation.NonNull String request) { return false; }
    }

    private static volatile String liveProjectId;
    private static volatile LiveEditor liveEditor;

    public static void setLiveEditor(String projectId, LiveEditor editor) {
        liveProjectId = projectId;
        liveEditor = editor;
    }

    public static void clearLiveEditor(LiveEditor editor) {
        if (liveEditor == editor) { liveEditor = null; liveProjectId = null; }
    }

    /** The editor that has this project open on screen right now, or null. */
    public static LiveEditor liveEditorFor(String projectId) {
        LiveEditor e = liveEditor;
        return e != null && projectId != null && projectId.equals(liveProjectId) ? e : null;
    }

    // ── Pictures to put ON TOP as a new layer (the editor's "Image as new layer" path) ──
    private static final java.util.Map<String, java.util.List<android.net.Uri>> LAYER_INSERTS =
            new java.util.HashMap<>();

    public static synchronized void putLayerInsert(String projectId, android.net.Uri uri) {
        java.util.List<android.net.Uri> l = LAYER_INSERTS.get(projectId);
        if (l == null) LAYER_INSERTS.put(projectId, l = new java.util.ArrayList<>());
        l.add(uri);
    }

    public static synchronized java.util.List<android.net.Uri> takeLayerInserts(String projectId) {
        java.util.List<android.net.Uri> l = LAYER_INSERTS.remove(projectId);
        return l == null ? new java.util.ArrayList<>() : l;
    }

    // ── A drawing just sent from JoyBrush, with its other version: see-through or on its paper ──
    private static final java.util.Map<String, java.util.List<String[]>> PAPER_CHOICES = new java.util.HashMap<>();

    public static synchronized void putPaperChoice(String projectId, String shown, String other, boolean onPaper) {
        java.util.List<String[]> l = PAPER_CHOICES.get(projectId);
        if (l == null) PAPER_CHOICES.put(projectId, l = new java.util.ArrayList<>());
        l.add(new String[]{shown, other, onPaper ? "1" : ""});
    }

    /** Each {shown uri, other uri, "1" when the shown one is on paper}. */
    public static synchronized java.util.List<String[]> takePaperChoices(String projectId) {
        java.util.List<String[]> l = PAPER_CHOICES.remove(projectId);
        return l == null ? new java.util.ArrayList<>() : l;
    }

    // ── W1-P027: a picture painted in JoyBrush coming back IN PLACE OF the picture layer it was painted from ──
    private static final java.util.Map<String, java.util.List<String[]>> PICTURE_REPLACES = new java.util.HashMap<>();

    public static synchronized void putPictureReplace(String projectId, String itemId, android.net.Uri uri) {
        java.util.List<String[]> l = PICTURE_REPLACES.get(projectId);
        if (l == null) PICTURE_REPLACES.put(projectId, l = new java.util.ArrayList<>());
        l.add(new String[]{itemId, uri.toString()});
    }

    /** Each {itemId, uri}, in the order they came. */
    public static synchronized java.util.List<String[]> takePictureReplaces(String projectId) {
        java.util.List<String[]> l = PICTURE_REPLACES.remove(projectId);
        return l == null ? new java.util.ArrayList<>() : l;
    }

    // ── Outside files the person told Joybot to bring in: file → "COPY" / "MOVE" ──
    // The copy, the re-pointing and the move's clean-up are the editor's (bringInOutside); the chat
    // only parks the answer and closes, and the editor carries it out when it comes back.
    private static final java.util.Map<String, java.util.Map<String, String>> BRING_IN = new java.util.HashMap<>();

    public static synchronized void putBringIn(String projectId, java.util.Map<String, String> choices) {
        BRING_IN.put(projectId, new java.util.LinkedHashMap<>(choices));
    }

    public static synchronized java.util.Map<String, String> takeBringIn(String projectId) {
        java.util.Map<String, String> m = BRING_IN.remove(projectId);
        return m == null ? new java.util.LinkedHashMap<String, String>() : m;
    }

    /** Label + request token for writes made while the editor is live (set by the job runner). */
    public static volatile String liveWriteLabel = "Joybot";
    public static volatile String liveWriteRequest = "";
    /**
     * The person's words for the request now running, and Joybot's last reply before it — so an
     * action that needs a yes can tell "the person answered my question" from "the model decided".
     */
    public static volatile String liveAsk = "";
    public static volatile String liveReplyBefore = "";
}
