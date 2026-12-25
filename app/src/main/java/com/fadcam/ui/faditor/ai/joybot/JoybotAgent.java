package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.ai.actions.AgentTools;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.AIJobService;
import com.fadcam.ui.faditor.ai.AIToolExecutor;
import com.fadcam.ui.faditor.ai.AiService;
import com.fadcam.ui.faditor.ai.ModelCapabilities;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Joybot thinking and acting on his own: one request, from the person's words to the reply,
 * with every tool the model calls along the way — and no screen required.
 *
 * <p>Hand-off P0-3 (2026-10-15): a request the MODEL was carrying out lived in the chat screen,
 * so closing the chat mid-way stopped it half done. It runs here now, on the same app-wide worker
 * as Joybot's button jobs ({@link JoybotJobs}) — so two writers never touch the project at once —
 * under the foreground notification. The chat is only a window onto it: it attaches a
 * {@link Listener} while open; a request that finishes with no chat open waits for the next one
 * ("While you were away…"). With the editor on screen, its writes go into the open project as one
 * undo step ({@link JoybotStorage}).</p>
 *
 * <p>This is also the seam for Joybot working with no chat at all (a headless run from a room, a
 * scripted job): {@link #ask} needs a context and an {@link Ask}, nothing else.</p>
 *
 * <p>A picture can ride along ({@link Ask#imageDataUrl}). It used to go down a separate path
 * that could only TALK about it — "label this sprite sheet" could never label anything. Now a
 * picture request uses the same tools as any other.</p>
 */
public final class JoybotAgent {

    private JoybotAgent() {}

    private static final String TAG = "JoybotAgent";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    /**
     * Read timeout 90 s, not OkHttp's 10: a free "reasoning" model can think in silence for longer
     * than that mid-stream, and the request died after six good tool calls (Note 9, 2026-10-16).
     */
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(90, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build();

    public static final int MAX_TOOL_ROUNDS = 8;
    /**
     * A job the person approved as a plan (Director mode, gap F3/F4) may take this many steps
     * before it pauses and asks to keep going — big mandates ("B-roll and chapters for the whole
     * talk") need 30+, a chat request never should.
     */
    public static final int DIRECTOR_STEPS = 40;
    /** A streamed reply that sends nothing real for this long is cut (keep-alives don't count). */
    private static final long STALL_MS = 75_000;
    private static final java.util.concurrent.ScheduledExecutorService WATCHDOG =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "joybot-watchdog");
                t.setDaemon(true);
                return t;
            });
    private static final int REPLY_TOKENS = 4096;
    private static final int CONTEXT_CAP = 14_000;
    /**
     * The conversation sent per step is bounded too (audit 2026-10-18 J9): earlier requests' tool
     * results are shortened to OLD_RESULT_CAP, and past HISTORY_BUDGET the oldest whole requests
     * are left out. The kept conversation itself is untouched; this request's own steps never are.
     */
    private static final int OLD_RESULT_CAP = 600;
    private static final int HISTORY_BUDGET = 60_000;
    /** What is kept of the earlier talk once a model said the whole was too long for it. */
    private static final int SHORT_MEMORY = 6_000;

    /**
     * Each conversation's last request's own tool families ({@link ToolRouter#followUp}), so a "yes" to Joybot's
     * offer still has the tools the offer needs (owner's Note 20, 12-03). Keyed like {@link #history(String)}.
     */
    private static final java.util.Map<String, java.util.Set<String>> LAST_FAMILIES =
            new java.util.concurrent.ConcurrentHashMap<>();
    /** Each conversation's help topics to carry into its next request ({@link HelpPick#carry}), keyed the same way. */
    private static final java.util.Map<String, List<String>> LAST_HELP = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int TRANSCRIPT_PREVIEW = 900;

    /**
     * The conversation, kept while the app is open: the chat shows it, the model reads it. Lives
     * here rather than in the chat screen because a request outlives the screen.
     */
    private static final java.util.Map<String, List<JSONObject>> CONVERSATIONS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Which conversation a request belongs to: its project, or the room when none is open. Each
     * has its own history, so a request still running for one project never reads or writes
     * another's talk (audit 2026-10-18 J4).
     */
    @NonNull
    public static String conversationKey(@Nullable String projectId, @NonNull IdeaEngine.Room room) {
        return projectId != null ? "project:" + projectId : "room:" + room.name();
    }

    /** The conversation for {@code key} (created empty the first time). */
    @NonNull
    public static List<JSONObject> history(@NonNull String key) {
        List<JSONObject> h = CONVERSATIONS.get(key);
        if (h != null) return h;
        synchronized (CONVERSATIONS) {
            h = CONVERSATIONS.get(key);
            if (h == null) {
                h = Collections.synchronizedList(new ArrayList<>());
                CONVERSATIONS.put(key, h);
            }
            return h;
        }
    }

    /** Where the person was when they asked — what "this", "here" and "now" mean. */
    public static final class Situation {
        @NonNull public IdeaEngine.Room room = IdeaEngine.Room.LOBBY;
        /** Editor playhead, or -1. */
        public long playheadMs = -1;
        /** What is selected in the editor, or null. */
        @Nullable public String selectedId;
        /** The idea buttons on screen, so "do the second one" resolves. */
        @NonNull public final List<String> suggestions = new ArrayList<>();
        /**
         * The lobby's "last project you had open" (BOT-7): NOT worked on (no project is open in the
         * lobby), only named in "do it in this one?" ({@link Preflight}).
         */
        @Nullable public String lastProjectId;
        @Nullable public String lastProjectName;
    }

    /** One request. */
    public static final class Ask {
        @Nullable public final String projectId;
        @NonNull public final String text;
        @NonNull public final String model;
        @NonNull public final String apiKey;
        /** The undo step's name, in the person's words ("Joybot: “make it pop”"). */
        @NonNull public final String undoLabel;
        @NonNull public final Situation situation;
        /** A plain question is never nudged into "you said you changed it but didn't". */
        public boolean question;
        /** "data:image/jpeg;base64,…" sent with THIS request only, or null. */
        @Nullable public String imageDataUrl;
        public int imageW, imageH;
        /** Tool rounds allowed before it pauses with "Keep going" ({@link #DIRECTOR_STEPS} for a plan). */
        public int maxSteps = MAX_TOOL_ROUNDS;
        /** Carrying out a plan the person approved: no re-planning, every change kept for review. */
        public boolean director;
        /**
         * A job carried on after the phone closed the app: the undo step its first part made, so the rest joins that
         * step and one Undo still takes back all of it (BOT2-m). Null for a new request.
         */
        @Nullable public String resumes;
        // A part of a production (P109, {@link Production}), where the text is the app's own; null for what a person typed.
        /** The person's own words behind it: only these count as said by them ({@code PersonSaid}). */
        @Nullable public String person;
        /** What it is called in notices and lists. */
        @Nullable public String title;
        /** What it is about, for choosing tools and help. */
        @Nullable public String focus;
        /** Told how it ended, on the main thread, before any chat is. */
        @Nullable public java.util.function.Consumer<Finished> after;

        @NonNull String name() { return title != null ? title : text; }

        @NonNull String about() { return focus != null ? focus : text; }

        /** This request's own Stop (audit J3): a later request never un-stops it. */
        final java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();

        /** The conversation this request belongs to ({@link #conversationKey}). */
        @NonNull
        public String key() {
            return conversationKey(projectId, situation.room);
        }

        public Ask(@Nullable String projectId, @NonNull String text, @NonNull String model,
                   @NonNull String apiKey, @NonNull String undoLabel, @NonNull Situation situation) {
            this.projectId = projectId;
            this.text = text;
            this.model = model;
            this.apiKey = apiKey;
            this.undoLabel = undoLabel;
            this.situation = situation;
        }
    }

    /** How a request ended. */
    public static final class Finished {
        @Nullable public final String projectId;
        /** The conversation it belongs to ({@link #conversationKey}): no other chat shows it (BOT2-m). */
        @NonNull public final String key;
        /** How the work stands, for a request that was stopped: "Nothing was changed.", or what is already done. */
        @NonNull public String standing = "";
        /** The person's words, for "While you were away: you asked…". */
        @NonNull public final String asked;
        /** Joybot's last words, or null when stopped. */
        @Nullable public String reply;
        public boolean ok;
        /** Every tool result line, in order (proposal cards ride in these). */
        @NonNull public final List<String> toolLines = new ArrayList<>();
        /** Something of the person's work was really changed. */
        public boolean changed;
        /** The undo step the request made, if it changed the project behind the editor. */
        @Nullable public AIChatState.Step step;
        /** Set when the model proposed a plan instead of acting: show it, wait for Go ahead. */
        @Nullable public Plan plan;
        /** It used its whole step budget with work left: offer "Keep going". */
        public boolean budgetHit;
        /** Whether this was a Director (approved-plan) run — a "Keep going" continues as one. */
        public boolean director;
        /** Each change a Director run made, in order, for the Review card. */
        @NonNull public final List<Change> changes = new ArrayList<>();
        /**
         * Every tool call that changed the project, as it was made — what "Save as a recipe"
         * keeps (gap F7). Reads and failures are left out.
         */
        @NonNull public final List<Idea.Step> calls = new ArrayList<>();
        /**
         * A call that was held back because it can't run here, or can only run after a yes
         * ({@link Preflight}, BOT-7): the chat shows its question or its nearest way forward.
         */
        @Nullable public Preflight.Verdict held;
        /** Tool rounds used. */
        public int steps;
        /** What the service reported using; -1 = it didn't say. */
        public long tokens = -1;
        public double cost = -1;

        /** "12 steps · 18k words read and written · about $0.004", or "" when there's nothing to say. */
        @NonNull
        public String usageWords() {
            List<String> parts = new ArrayList<>();
            if (steps > 1) parts.add(steps + " steps");
            if (tokens > 0) parts.add(tokens >= 1000 ? (tokens / 1000) + "k tokens" : tokens + " tokens");
            if (cost > 0) parts.add(cost < 0.01 ? String.format(java.util.Locale.US, "about $%.4f", cost)
                    : String.format(java.util.Locale.US, "about $%.2f", cost));
            else if (cost == 0) parts.add("free");
            StringBuilder sb = new StringBuilder();
            for (String p : parts) sb.append(sb.length() > 0 ? " · " : "").append(p);
            return sb.toString();
        }

        Finished(@Nullable String projectId, @NonNull String key, @NonNull String asked) {
            this.projectId = projectId;
            this.key = key;
            this.asked = asked;
        }
    }

    /** A plan the model wants approved before a big job (the {@code propose_plan} tool). */
    public static final class Plan {
        @NonNull public final String title;
        @NonNull public final List<String> steps;
        /** A job across rooms: where each step happens ({@link Production}); null for one that stays here. */
        @Nullable public List<Production.Place> places;
        /** The person's words it answers, and the project that was open. */
        @NonNull public String asked = "";
        @Nullable public String projectId;

        Plan(@NonNull String title, @NonNull List<String> steps) {
            this.title = title;
            this.steps = steps;
        }
    }

    /**
     * One change a Director run made: what it was, what it touched (Show me), and the project as it
     * was just before it (Undo from here). The snapshot lives in a cache file, not in memory.
     */
    public static final class Change {
        @NonNull public final String tool;
        /** The tool's own result, shortened — what changed, in its words. */
        @NonNull public final String said;
        @NonNull public final List<String> ids;
        @Nullable final java.io.File before;

        Change(@NonNull String tool, @NonNull String said, @NonNull List<String> ids, @Nullable java.io.File before) {
            this.tool = tool;
            this.said = said;
            this.ids = ids;
            this.before = before;
        }

        /** Whether "Undo from here" can work (its snapshot was written). */
        public boolean canRevert() { return before != null && before.isFile(); }
    }

    /** What the chat shows while a request runs. Every call is on the main thread. */
    public interface Listener {
        /** Words to show: replace Joybot's newest bubble, or open a new one. */
        void onText(@NonNull String shown, boolean newBubble);
        /** A tool is running ({@code percent} -1 = no number yet). */
        void onWorking(@NonNull String task, int percent);
        /** A long tool with known stages is starting. */
        void onChecklist(@NonNull String[] stages);
        /** The tool finished; its result line. */
        void onToolLine(@NonNull String line);
        /** The request's first change behind the editor, as its undo step. */
        void onStep(@NonNull AIChatState.Step step);
        /** The request is over. Return false if this screen can't show it (it then waits). */
        boolean onFinished(@NonNull Finished finished);
        /** The conversation this screen shows; progress from other conversations isn't shown here. */
        @Nullable default String conversationKey() { return null; }
    }

    @Nullable private static Listener listener;
    private static final List<Finished> waiting = new ArrayList<>();
    /** The request the worker is running now (set when it starts, cleared only by itself). */
    @Nullable private static volatile Ask current;
    /** Requests queued or running, oldest first. */
    private static final List<Ask> LIVE = Collections.synchronizedList(new ArrayList<>());
    @Nullable private static volatile okhttp3.Call call;

    public static synchronized void attach(@Nullable Listener l) { listener = l; }

    /** What a tool is, as the action lists describe it, for {@link Preflight} (BOT-7). */
    @NonNull
    public static Preflight.What whatOf(@NonNull String tool) {
        com.fadcam.ui.faditor.ai.actions.ActionSpec s =
                com.fadcam.ui.faditor.ai.actions.StudioActions.registry().spec(tool);
        if (s == null) s = com.fadcam.ui.faditor.ai.actions.AppActions.registry().spec(tool);
        if (s != null) {
            return new Preflight.What(tool, s.wing, s.effect == com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect.READ, s.title);
        }
        // The older tools (AIToolExecutor's own list) all work on one Studio project.
        return new Preflight.What(tool, "", AgentTools.isRead(tool), null);
    }

    /** Detach only if {@code l} is still the one attached (a newer chat may have replaced it). */
    public static synchronized void detach(@NonNull Listener l) {
        if (listener == l) listener = null;
    }

    /** The request running now, or null. */
    @Nullable
    public static Ask current() { return current; }

    /** The oldest request queued or running for this conversation, or null. */
    @Nullable
    public static Ask liveFor(@NonNull String key) {
        synchronized (LIVE) {
            for (Ask a : LIVE) if (a.key().equals(key)) return a;
        }
        return null;
    }

    /** Stop every request: the reply being written ends; a tool already running finishes first. */
    public static void cancel() {
        cancel(null);
    }

    /**
     * Stop this conversation's requests (null = all). Each request keeps its own stopped state, so
     * a request sent right after Stop can't revive the stopped one (audit J3).
     */
    public static void cancel(@Nullable String key) {
        boolean runningOne = false;
        synchronized (LIVE) {
            for (Ask a : LIVE) {
                if (key != null && !a.key().equals(key)) continue;
                a.cancelled.set(true);
                if (a == current) runningOne = true;
            }
        }
        okhttp3.Call c = call;
        if (runningOne && c != null) c.cancel();
    }

    /**
     * Requests of this conversation ({@link #conversationKey}) that finished while its chat was closed; removed once
     * taken. By conversation, not by project: with no project open, JoyBrush's answer was told in the lobby (BOT2-m).
     */
    @NonNull
    public static synchronized List<Finished> takeWaitingFor(@NonNull String key) {
        List<Finished> out = new ArrayList<>();
        for (int i = waiting.size() - 1; i >= 0; i--) if (waiting.get(i).key.equals(key)) out.add(0, waiting.remove(i));
        return out;
    }

    /** Nothing asked of the model is queued or running. */
    static boolean idle() { return LIVE.isEmpty(); }

    /** Run a request where closing the chat can't stop it. */
    public static void ask(@NonNull Context context, @NonNull Ask ask) {
        final Context app = context.getApplicationContext();
        // One worker does everything, so a second request waits: say for what, or it reads as "Thinking…" all that while.
        final Ask first;
        synchronized (LIVE) {
            Ask last = null;
            for (Ask a : LIVE) if (!a.cancelled.get()) last = a;   // one just stopped is on its way out
            first = last;
        }
        final String ahead = first != null ? first.text : JoybotJobs.newestLabel();
        if (ahead != null) post(ask.key(), l -> l.onText("I'm finishing “" + shortOf(ahead) + "” first, then I'll do this.", false));
        LIVE.add(ask);
        clearPendingPlan(ask.projectId);   // a new request is the answer to any plan on screen
        if (ask.projectId != null) REVIEWS.remove(ask.projectId);   // and moves the project on
        JoybotJobs.execute(() -> {
            if (ask.cancelled.get()) {   // stopped while it waited its turn
                LIVE.remove(ask);
                return;
            }
            current = ask;
            if (ahead != null) post(ask.key(), l -> l.onText("Thinking…", false));
            try {
                AIJobService.start(app, "Joybot: " + shortOf(ask.name()));
            } catch (RuntimeException refused) {
                // Android may refuse the "Joybot is working" notice (app in the background, or the day's
                // allowance used up). The request itself can still run; without this the app closed.
                FLog.w(TAG, "job notice refused: " + refused);
            }
            Finished f = new Finished(ask.projectId, ask.key(), ask.name());
            f.director = ask.director;
            Run run = new Run(app, ask, f);
            try {
                run.go();
            } catch (Throwable t) {
                FLog.e(TAG, "request failed", t);
                String problem = ask.cancelled.get() ? null : NetCheck.words(NetCheck.of(app));
                if (problem != null && (run.stalled || t instanceof IOException)) {
                    // ...and end on what still works, never on the bad news (owner, 10-28).
                    String offline = TipBook.offlineHope(run.stands(problem), TipUsage.next(app), JoybotWordsFiles.now(app));
                    // "The AI service went quiet" blamed the service for the phone's own suspended
                    // line (Note 9, 10-28): say what is really wrong.
                    f.reply = offline;
                    f.ok = false;
                    post(ask.key(), l -> l.onText(offline, false));
                } else if (run.stalled) {
                    // The watchdog cut a reply that had gone silent: not the person's network.
                    f.reply = run.stands("The AI service went quiet for over a minute, so I stopped waiting."
                            + " Try again, or pick another model (tap its name at the top).");
                    f.ok = false;
                    final String r = f.reply;
                    post(ask.key(), l -> l.onText(r, false));
                } else if (!ask.cancelled.get()) {
                    FLog.w(TAG, "request failed: " + t);
                    f.reply = run.stands(t instanceof IOException ? friendlyNetworkError((IOException) t)
                            : "Something went wrong on my side, so I stopped. Try asking that again.");
                    f.ok = false;
                    post(ask.key(), l -> l.onText(f.reply, false));
                }
            } finally {
                call = null;
                if (current == ask) current = null;
                LIVE.remove(ask);
                // Over, however it ended: nothing to carry on. (A killed process never gets here,
                // which is exactly what leaves the file for interrupted() to find.) Only this
                // conversation's job: another room's killed job keeps its Carry on (BOT-A16).
                JobFile.clearIf(app, ask.key());
                // Another request or job is waiting its turn: the notice stays, or the phone may close the app on it.
                if (idle() && !JoybotJobs.isRunning()) AIJobService.stop(app);
            }
            if (ask.cancelled.get()) {
                f.reply = null;
                f.standing = run.standing();
            }
            if (f.projectId != null && f.changes.size() >= 2) {
                REVIEWS.put(f.projectId, new Review(f.changes, fingerprint(liveSnapshot(app, f.projectId))));
            }
            f.changed = run.changedSomething();
            MAIN.post(() -> {
                if (ask.after != null) ask.after.accept(f);
                deliver(f, ask.after == null);
            });
        });
    }

    /** {@code keep}: with no chat open it waits for the next one (a production tells its own story). */
    private static synchronized void deliver(@NonNull Finished f, boolean keep) {
        Listener l = listener;
        String shown = l == null ? null : l.conversationKey();
        if (l != null && (shown == null || shown.equals(f.key)) && l.onFinished(f)) return;
        if (keep && (f.reply != null || !f.toolLines.isEmpty())) waiting.add(f);
    }

    private interface Event { void to(@NonNull Listener l); }

    private static void post(@NonNull String key, @NonNull Event e) {
        MAIN.post(() -> {
            Listener l;
            synchronized (JoybotAgent.class) { l = listener; }
            if (l == null) return;
            String shown = l.conversationKey();
            if (shown == null || shown.equals(key)) e.to(l);
        });
    }

    // ── one request ─────────────────────────────────────────────────────────

    /**
     * Joybot's tools for an AI on the person's own computer (BOT-6: Claude Code, Codex, any MCP
     * client, through {@code ai/bridge}). Every call goes through the same host as Joybot's own
     * requests: one undo per burst of calls (a pause of {@link #BURST_MS} starts a new one), locked
     * things stay locked and deletes ask on the phone, because nothing the computer sends counts as
     * the person's own words ({@code PersonSaid}). Calls run one at a time on Joybot's worker.
     */
    /**
     * What one burst of calls from the person's computer did (BOT-A20): who sent it, a line per
     * change or failure, and the changes for a Review card. The chat shows it, labelled, the next
     * time it opens on that project or room, so a bridged burst never passes unseen.
     */
    public static final class BridgeTrail {
        @NonNull public final String key;
        @NonNull public final String who;
        @NonNull public final List<String> lines = Collections.synchronizedList(new ArrayList<>());
        @NonNull public final List<Change> changes;
        @Nullable final String projectId;
        /** The project's fingerprint after the burst's last call: "Undo from here" refuses once it moved. */
        @Nullable volatile String end;
        volatile long lastCall;
        volatile boolean shown;

        BridgeTrail(@NonNull String key, @Nullable String projectId, @NonNull String who, @NonNull List<Change> changes) {
            this.key = key;
            this.projectId = projectId;
            this.who = who;
            this.changes = changes;
        }
    }

    private static final List<BridgeTrail> TRAILS = Collections.synchronizedList(new ArrayList<>());

    /**
     * Finished bursts for this conversation not shown yet (a burst is finished once no call came for
     * {@link Bridged#BURST_MS}), marked shown. {@code nowUptime}: {@code SystemClock.uptimeMillis()}.
     */
    @NonNull
    public static List<BridgeTrail> takeTrails(@NonNull String key, long nowUptime) {
        List<BridgeTrail> out = new ArrayList<>();
        synchronized (TRAILS) {
            for (BridgeTrail t : TRAILS) {
                if (t.shown || !t.key.equals(key) || t.lines.isEmpty()) continue;
                if (nowUptime - t.lastCall <= Bridged.BURST_MS) continue;
                t.shown = true;
                out.add(t);
                // Its Review card puts things back only while the project is as the burst left it.
                if (t.projectId != null && t.changes.size() >= 2) REVIEWS.put(t.projectId, new Review(t.changes, t.end));
            }
            // Keep the store small: shown trails and old empty ones go.
            java.util.Iterator<BridgeTrail> it = TRAILS.iterator();
            while (it.hasNext()) {
                BridgeTrail t = it.next();
                if (t.shown || (t.lines.isEmpty() && nowUptime - t.lastCall > Bridged.BURST_MS)) it.remove();
            }
        }
        return out;
    }

    public static final class Bridged {
        /** Calls closer together than this are one request: one undo step. */
        public static final long BURST_MS = 30_000;
        /** The tool that tells the computer where the person is. */
        public static final String WHERE = "where_am_i";

        /** One call's answer. */
        public static final class Answer {
            @NonNull public final String text;
            /** A picture from {@code look}, as base64 (no data: prefix), or null. */
            @Nullable public final String imageBase64;
            @Nullable public final String imageMime;
            public final boolean failed;

            Answer(@NonNull String text, @Nullable String imageBase64, @Nullable String imageMime, boolean failed) {
                this.text = text;
                this.imageBase64 = imageBase64;
                this.imageMime = imageMime;
                this.failed = failed;
            }
        }

        private final Context app;
        @Nullable private final String projectId;
        @NonNull private final IdeaEngine.Room room;
        @NonNull private final String who;
        @Nullable private Run run;
        @Nullable private BridgeTrail trail;
        private long lastCall;

        public Bridged(@NonNull Context context, @Nullable String projectId, @NonNull IdeaEngine.Room room,
                       @NonNull String who) {
            this.app = context.getApplicationContext();
            this.projectId = projectId;
            this.room = room;
            this.who = who;
        }

        /** Joybot's tools as OpenAI-style definitions, minus his own plumbing, plus {@link #WHERE}. */
        @NonNull
        public static JSONArray tools() throws Exception {
            JSONArray out = new JSONArray();
            out.put(new JSONObject().put("type", "function").put("function", new JSONObject()
                    .put("name", WHERE)
                    .put("description", "Where the person is in Joy Creator right now: the open project (clips,"
                            + " titles, pictures, layers with their ids), or the MusicScape look or JoyBrush drawing on"
                            + " screen. Call it first, and again after big changes.")
                    .put("parameters", new JSONObject().put("type", "object").put("properties", new JSONObject()))));
            JSONArray all = nativeTools();
            for (int i = 0; i < all.length(); i++) {
                JSONObject fn = all.getJSONObject(i).optJSONObject("function");
                if (fn != null && AgentTools.PROPOSE_PLAN.equals(fn.optString("name"))) continue;
                out.put(all.getJSONObject(i));
            }
            return out;
        }

        /** Run one tool for the computer. Blocks until Joybot's worker has run it (up to 10 minutes). */
        @NonNull
        public Answer call(@NonNull String name, @NonNull JSONObject args) throws Exception {
            final Answer[] got = new Answer[1];
            final Exception[] boom = new Exception[1];
            java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            JoybotJobs.execute(() -> {
                try {
                    got[0] = callHere(name, args);
                } catch (Exception e) {
                    boom[0] = e;
                } finally {
                    done.countDown();
                }
            });
            if (!done.await(10, java.util.concurrent.TimeUnit.MINUTES)) {
                return new Answer("Error: Joybot is still busy with that on the phone; ask again in a moment.", null, null, true);
            }
            if (boom[0] != null) throw boom[0];
            return got[0];
        }

        @NonNull
        private synchronized Answer callHere(@NonNull String name, @NonNull JSONObject args) throws Exception {
            long now = android.os.SystemClock.uptimeMillis();
            if (run == null || now - lastCall > BURST_MS) {
                Situation s = new Situation();
                s.room = room;
                Ask ask = new Ask(projectId, who, "bridge", "", who, s);
                // Tracked like a Director run, so its changes can be reviewed (BOT-A20).
                ask.director = true;
                run = new Run(app, ask, new Finished(projectId, ask.key(), who));
                run.bridged = true;
                trail = new BridgeTrail(ask.key(), projectId, who, run.out.changes);
                TRAILS.add(trail);
            }
            lastCall = now;
            if (trail != null) trail.lastCall = now;
            // Nothing the computer sends is the person's own yes: a lock or a delete waits for the phone.
            AIChatState.liveAsk = "";
            AIChatState.liveReplyBefore = "";
            if (WHERE.equals(name)) return new Answer(run.context(), null, null, false);
            String line = run.runTool(new JSONObject().put("tool", name).put("args", args));
            if (line == null) return new Answer("Error: that call could not be read, so nothing ran.", null, null, true);
            String text = run.lastResult;
            // The trail keeps what changed and what failed; reads are not worth a line.
            if (trail != null && (!AgentTools.isRead(name) || DirectRunner.isFailure(text))) {
                trail.lines.add((DirectRunner.isFailure(text) ? "✗ " : "• ") + shortOf(line));
                if (projectId != null && !run.out.changes.isEmpty()) trail.end = fingerprint(liveSnapshot(app, projectId));
            }
            JoybotEyes.Sight sight = run.sight;
            run.sight = null;
            String data = null, mime = null;
            if (sight != null) {
                int comma = sight.dataUrl.indexOf(',');
                String head = comma > 0 ? sight.dataUrl.substring(0, comma) : "";
                data = comma > 0 ? sight.dataUrl.substring(comma + 1) : null;
                mime = head.startsWith("data:") ? head.substring(5).replace(";base64", "") : "image/jpeg";
            }
            return new Answer(text, data, mime, DirectRunner.isFailure(text));
        }
    }

    private static final class Run {
        final Context app;
        final Ask ask;
        final Finished out;
        /** A call from the person's computer (Bridged): no Joybot notification of its own. */
        boolean bridged;
        /** Writes made while the editor is on screen merge into one step by this token. */
        final String token;
        boolean stepPushed, nudged, toolRan;
        /** Replies in a row that broke off before their step could run, and how often each failed step was tried again. */
        int cutInARow;
        final java.util.Map<String, Integer> sameFailure = new java.util.HashMap<>();
        /** The model said the talk is too long for it: the oldest of it is left out from here on. */
        boolean shortMemory;
        /** The last tool's own result, handed back to the model. */
        String lastResult = "";
        /** The next request must be a tool call (after a "you only described it" nudge). */
        boolean requireTool;
        /** What {@code look} just fetched, and the message that will carry it. */
        @Nullable JoybotEyes.Sight sight;
        @Nullable JSONObject sightMsg;
        /** Whether the bubble this round writes into is already open. */
        boolean opened = true;
        /** The model proposed a plan this round: show it and stop (it waits for Go ahead). */
        boolean planShown;
        /** open_room ran: the chat is leaving, so the request ends with its words. */
        boolean navigated;
        /** The last tool only put a confirm card on screen (export…): nothing has happened yet. */
        boolean cardWaiting;
        /** The last runTool was held back by {@link Preflight}: its line is not shown as a tool line. */
        boolean lastHeld;
        /** The tool round in progress (0-based). */
        int round;
        /** Joybot's write counts when this request began, and the last tool error, for honesty. */
        final long writesAtStart = JoybotStorage.writes();
        final long appChangesAtStart = com.fadcam.ui.faditor.ai.actions.AppActions.changes();

        /**
         * Something this request did really changed the person's work (a project write, or an
         * app-wide change such as a VisLab look). A read is not a change (audit J8).
         */
        boolean changedSomething() {
            return JoybotStorage.writes() != writesAtStart
                    || com.fadcam.ui.faditor.ai.actions.AppActions.changes() != appChangesAtStart;
        }
        @Nullable String lastError;
        /** Which changing steps of this request worked and which failed, for the final reply. */
        final HonestClaim.Ledger ledger = new HonestClaim.Ledger();
        /** The project as the last Director-tracked tool left it, so the next needn't re-read it. */
        @Nullable String lastAfter;
        /** The project before this request's first change ({@link JobFile#keepStep}). */
        @Nullable String wholeBefore;
        /** RevisionGuard digest of the project as this request last saw or left it (null = not looked yet). */
        @Nullable String seenShape;

        /** Whether this request's work has a shape to guard: a Studio project, or JoyBrush's / VisLab's own work. */
        boolean guarded() {
            return ask.projectId != null || RoomShape.guarded(ask.situation.room);
        }

        /** The shape now: the project's structure, or the room's ([RoomShape]); after one of Joybot's own steps, settled. */
        @Nullable
        String shapeNow(boolean afterOwnStep) {
            if (ask.projectId != null) return RevisionGuard.digest(liveSnapshot(app, ask.projectId));
            return afterOwnStep ? RoomShape.settled(app, ask.situation.room) : RoomShape.now(app, ask.situation.room);
        }
        /**
         * The model this request talks to now. Starts as the person's pick; if that model is busy or
         * gone on OpenRouter, the rest of the request falls back ONCE to the free router (gap F9) —
         * never the other way, so a fallback can't cost money.
         */
        @NonNull String model;
        boolean fellBack;
        /** When the streamed reply last sent anything real (keep-alive comments don't count). */
        volatile long lastData;
        /** The watchdog cut the reply because nothing came for {@link #STALL_MS}. */
        volatile boolean stalled;

        /** This request's conversation (its project's, or its room's). */
        final List<JSONObject> history;
        /** Where this request's own messages start in {@link #history}. */
        int historyStart;

        Run(@NonNull Context app, @NonNull Ask ask, @NonNull Finished out) {
            this.app = app;
            this.ask = ask;
            this.out = out;
            this.model = ask.model;
            this.history = history(ask.key());
            this.token = ask.resumes != null ? ask.resumes : UUID.randomUUID().toString();
            AIChatState.Step made = ask.projectId == null ? null : AIChatState.peekStep(ask.projectId);
            if (ask.resumes != null && made != null && made.request.equals(ask.resumes)) {
                stepPushed = true;
                out.step = made;
            }
        }

        /**
         * How the person's work stands when a request ends early (BOT2-m): what is already done and how to take it back, or
         * that nothing was changed. "" for a question, which was never going to change anything.
         */
        @NonNull
        String standing() {
            if (changedSomething()) {
                int n = ledger.wrote();
                boolean undo = ask.projectId != null ? JoybotStorage.writes() != writesAtStart
                        : JobKey.roomHasOwnWork(ask.situation.room.name());
                String did = n > 1 ? "I'd already made " + n + " changes before that, and they're kept."
                        : "I'd already made one change before that, and it's kept.";
                return !undo ? did : did + (n > 1 ? " One Undo takes them all back." : " Undo takes it back.");
            }
            boolean meantTo = ask.director || HelpBook.ordersChange(ask.text) || HelpBook.politeOrder(ask.text) || ledger.anyFailed();
            return meantTo ? "Nothing was changed." : "";
        }

        /** {@code words}, and how the work stands unless they already say it. */
        @NonNull
        String stands(@NonNull String words) {
            String s = standing();
            return s.isEmpty() || !changedSomething() && words.toLowerCase(Locale.US).matches("(?s).*nothing (was )?changed.*") ? words : words + " " + s;
        }

        /** What the current model can take (BOT-3): unlimited unless its window is known to be small. */
        @NonNull
        PromptBudget.Budget budget() {
            return PromptBudget.forModel(model, ModelCatalog.contextTokens(app, model), REPLY_TOKENS);
        }

        /** The tool families this request is sent with (ToolRouter); more_tools adds to it. */
        final java.util.Set<String> families = new java.util.LinkedHashSet<>();
        /** This request's OWN families (its words + more_tools), which the next message in the chat keeps. */
        final java.util.Set<String> ownFamilies = new java.util.LinkedHashSet<>();
        /** The help topics this request's instructions carry (BOT2-b, {@link HelpPick}). */
        final List<String> helpTopics = new ArrayList<>();

        void go() throws Exception {
            // The lobby's "last project", as it is now: the chat may have stood there while it was renamed or deleted.
            if (ask.projectId == null && ask.situation.lastProjectId != null) {
                LastProject last = LastProject.now(app, ask.situation.lastProjectId);
                ask.situation.lastProjectId = last == null ? null : last.id;
                ask.situation.lastProjectName = last == null ? null : last.name;
            }
            if (NetCheck.State.NONE == NetCheck.of(app)) {   // no Wi-Fi, no mobile data: no point waiting for a timeout (BOT-1, 10-28)
                finish(false, TipBook.offlineHope(stands(NetCheck.words(NetCheck.State.NONE)), TipUsage.next(app), JoybotWordsFiles.now(app)));
                return;
            }
            ownFamilies.addAll(ToolRouter.pick(ask.about(), ask.situation.room == IdeaEngine.Room.VISLAB,
                    ask.situation.room == IdeaEngine.Room.JOYBRUSH, ask.situation.room == IdeaEngine.Room.TEXTLAB));
            // A follow-up ("yes", "do that") keeps the tools of the message before it, so what Joybot just
            // offered is still in his hands (owner's Note 20, 12-03). A new chat (empty history) carries nothing,
            // and VisLab, JoyBrush and TextLab keep to their own room's tools, as ToolRouter.pick does there.
            IdeaEngine.Room askedIn = ask.situation.room;
            boolean ownRoomOnly = askedIn == IdeaEngine.Room.VISLAB || askedIn == IdeaEngine.Room.JOYBRUSH
                    || askedIn == IdeaEngine.Room.TEXTLAB;
            java.util.Set<String> before;
            synchronized (history) {
                before = history.isEmpty() || ownRoomOnly ? null : LAST_FAMILIES.get(ask.key());
            }
            families.addAll(ToolRouter.followUp(ownFamilies, before));
            LAST_FAMILIES.put(ask.key(), ownFamilies);
            // BOT2-b: only the help that fits these words (and the last message's) rides along, not the whole book.
            List<String> helpBefore;
            synchronized (history) { helpBefore = history.isEmpty() ? null : LAST_HELP.get(ask.key()); }
            helpTopics.addAll(HelpPick.choose(ask.about(), ask.situation.room, helpBefore));
            LAST_HELP.put(ask.key(), HelpPick.carry(ask.text, helpBefore, ask.situation.room));
            AIChatState.liveAsk = ask.person != null ? ask.person : ask.text;
            AIChatState.liveReplyBefore = lastReply();
            JSONObject retained = new JSONObject().put("role", "user").put("content", ask.imageDataUrl == null
                    ? ask.text
                    // Worded as a FACT ABOUT THE PAST: on a later turn the picture is gone, and
                    // "[image attached]" made models deny they could ever see (device, 2026-08-06).
                    : ask.text + "\n[The person showed you a " + ask.imageW + "x" + ask.imageH
                            + " picture at this point in the conversation. It was visible to you then"
                            + " and is not re-attached now; ask them to share it again if you need"
                            + " another look.]");
            synchronized (history) {
                historyStart = history.size();
                history.add(retained);
            }

            for (round = 0; ; round++) {
                if (ask.cancelled.get()) return;
                out.steps = round;
                if (round > ask.maxSteps) {
                    // A budget, not a wall (gap F4): the conversation is kept, so Keep going
                    // carries on exactly where this stopped.
                    out.budgetHit = true;
                    finish(true, "I've done " + ask.maxSteps + " steps and " + (changedSomething() || standing().isEmpty()
                            ? "there's more to do." : "nothing was changed yet.") + " Tap Keep going and I'll carry on from here.");
                    return;
                }
                // Written every round, so a job the phone kills can carry on (interrupted()).
                JobFile.save(app, ask, round, history);
                opened = round == 0;   // the first reply fills the "Thinking…" bubble
                Completion c;
                boolean picture = (round == 0 && ask.imageDataUrl != null) || (sight != null && sightMsg != null);
                // Gap F9: a picture goes to a model that can see. The person's model may be a
                // text-only one; for THIS step only, the free router (which picks a model that
                // takes pictures) looks instead, then their model carries on.
                // BOT-4: the person's own model for this kind of step, if they chose one.
                String own = model;
                boolean onOpenRouter = AiService.chatUrl(app).contains("openrouter.ai");
                // BOT-4: the first round works out the job, on the person's Planning model.
                StepRouter.Step step = StepRouter.stepOf(picture, round,
                        !ledger.anyFailed() && lastError == null && !cardWaiting);
                // BOT-4: the model the person chose for this kind of step, if they chose one. After
                // a fallback their own pick is kept: never switch them onto something dearer.
                String chosen = fellBack ? null : ModelCatalog.stepModel(app, StepRouter.roleFor(step));
                String stepOwn = chosen == null ? own : chosen;
                String routed = StepRouter.pick(stepOwn, step, onOpenRouter,
                        com.fadcam.ui.faditor.ai.ModelCapabilities.visionFor(stepOwn)
                                == com.fadcam.ui.faditor.ai.ModelCapabilities.Vision.NO,
                        // A model chosen for quick steps replaces the older cheap pick.
                        chosen == null ? ModelCatalog.cheapModel(app) : null);
                if (!routed.equals(own)) {
                    FLog.i(TAG, step + " step: " + own + " -> " + routed);
                    model = routed;   // this step only; restored after the reply
                }
                try {
                    if (round == 0 && ask.imageDataUrl != null) {
                        c = complete(retained, ask.text, ask.imageDataUrl);
                    } else if (sight != null && sightMsg != null) {
                        c = complete(sightMsg, sightMsg.optString("content"), sight.dataUrl);
                    } else {
                        c = complete(null, null, null);
                    }
                } finally {
                    if (!fellBack) model = own;
                }
                sight = null;
                sightMsg = null;
                if (ask.cancelled.get()) return;
                if (c.tokens > 0) out.tokens = Math.max(0, out.tokens) + c.tokens;
                if (c.cost >= 0) out.cost = Math.max(0, out.cost) + c.cost;
                if (c.error != null) { FLog.w(TAG, "the service answered: " + c.error); finish(false, stands(friendlyApiError(c.error))); return; }
                ModelCapabilities.noteServedModel(c.servedModel);
                if (c.text.isEmpty() && c.calls.isEmpty()) {
                    if (round == 0) finish(false, stands("The AI sent back an empty answer. Try asking again."));
                    // After a confirm card nothing is done yet: "Done." under an unanswered Export
                    // card read as if it had exported (Note 9, 2026-10-15).
                    // An empty reply after a refusal is not "Done.": nothing changed, so say what stopped it
                    // (Note 9, 2026-10-23: a locked title, then "Done.").
                    else if (lastError != null && !changedSomething()) {
                        finish(false, "Nothing was changed. " + PlainTrouble.step(lastError));
                    }
                    else finish(true, cardWaiting ? "It's on the card above: tap its button when you're ready." : "Done.");
                    return;
                }
                String aiText = c.text;
                // A reply that broke off in the middle of a step: none of it ran. Once more, then stop: a service that
                // always breaks off used up the whole budget and ended on "I've done 8 steps" with nothing done (BOT2-m).
                boolean halfStep = c.cutOff() && (!c.calls.isEmpty() || !proseOf(aiText).equals(aiText.trim()) && findToolCall(aiText) == null);
                cutInARow = halfStep ? cutInARow + 1 : 0;
                if (cutInARow >= 3) {
                    finish(false, stands("My answers keep getting cut off before they're finished, so I stopped. Try asking for"
                            + " less at once, or pick another model (tap its name at the top)."));
                    return;
                }
                if (halfStep && c.calls.isEmpty()) {
                    history.add(new JSONObject().put("role", "assistant").put("content", aiText));
                    history.add(new JSONObject().put("role", "user").put("content", "Tool result:\nNot run: your reply was cut"
                            + " off before it ended. Send that one step again, whole."));
                    continue;
                }
                if (!c.calls.isEmpty()) {
                    // NATIVE TOOL CALLS (gap F1, 2026-10-15): the model used the API's own tool
                    // interface, so there is no JSON to fish out of prose and nothing to mis-parse.
                    // Several calls in one reply run in order; each gets its own "tool" answer.
                    JSONArray tc = new JSONArray();
                    for (ToolCall k : c.calls) {
                        tc.put(new JSONObject().put("id", k.id).put("type", "function")
                                .put("function", new JSONObject().put("name", k.name).put("arguments", k.args.toString())));
                    }
                    history.add(new JSONObject().put("role", "assistant")
                            .put("content", aiText.isEmpty() ? JSONObject.NULL : aiText).put("tool_calls", tc));
                    String prose = proseOf(aiText);
                    // BOT-7: never "On it…" (or the model's "Sure, doing it!") for calls that can't
                    // run here: those end in one plain sentence instead.
                    boolean anyRuns = false;
                    for (ToolCall k : c.calls) if (preflight(k.name).go()) { anyRuns = true; break; }
                    if (anyRuns) text(prose.isEmpty() ? (round == 0 ? "On it…" : "Next step…") : prose);
                    // Why the rest of this batch must not run (audit J1/J5): the reply was cut off, a
                    // plan is waiting for Go ahead, the chat is leaving, or a card waits for a tap.
                    String stopReason = c.cutOff() ? "your reply was cut off before it ended, so none of"
                            + " its calls ran. Send them again, fewer at a time." : null;
                    for (ToolCall k : c.calls) {
                        if (ask.cancelled.get()) return;
                        if (stopReason != null) {
                            // Every call still gets its answer, or the service rejects the history.
                            history.add(new JSONObject().put("role", "tool").put("tool_call_id", k.id)
                                    .put("content", "Not run: " + stopReason));
                            continue;
                        }
                        JSONObject args;
                        try {
                            String a = k.args.toString().trim();
                            args = a.isEmpty() ? new JSONObject() : new JSONObject(a);
                        } catch (Exception badArgs) {
                            // Never guess: "{}" turned a targeted remove into remove-everything.
                            lastError = "Error: the arguments for " + k.name + " weren't readable (cut off?).";
                            final String bad = k.name + " → Couldn't read that request, so nothing ran.";
                            out.toolLines.add(bad);
                            post(ask.key(), l -> l.onToolLine(bad));
                            history.add(new JSONObject().put("role", "tool").put("tool_call_id", k.id)
                                    .put("content", "Error: these arguments are not valid JSON, so NOTHING ran."
                                            + " Call " + k.name + " again with complete arguments."));
                            continue;
                        }
                        final String line = runTool(new JSONObject().put("tool", k.name).put("args", args));
                        // more_tools is plumbing (which tools are loaded), not something done for them.
                        if (line != null && !lastHeld && !ToolRouter.MORE_TOOLS.equals(k.name)) {
                            out.toolLines.add(line);
                            post(ask.key(), l -> l.onToolLine(line));
                        }
                        history.add(new JSONObject().put("role", "tool").put("tool_call_id", k.id)
                                .put("content", line == null ? "Error: that call could not run." : lastResult));
                        if (out.held != null) stopReason = "Joybot held that request back (" + out.held.say
                                + "), so nothing else runs.";
                        else if (planShown) stopReason = "a plan is on the person's screen waiting for Go ahead; do"
                                + " nothing until they answer.";
                        else if (navigated) stopReason = "the chat is leaving for another part of the app.";
                        else if (cardWaiting) stopReason = "a card is waiting for the person to tap it; carry"
                                + " on after they answer.";
                        else if (stuck != null) stopReason = "that step failed the same way three times.";
                    }
                    // Saved now, so a phone that kills the app here resumes knowing these calls ran
                    // (audit J10: it used to resume from before them and could repeat an edit).
                    JobFile.save(app, ask, round + 1, history);
                    if (out.held != null && !changedSomething()) { finish(true, out.held.say); return; }
                    if (planShown) { finish(true, PLAN_SHOWN); return; }
                    if (stuck != null) { finish(false, stands(stuckWords())); return; }
                    if (navigated) {
                        // The chat is leaving for another room: anything the model said next would
                        // go to a closed screen ("You're in Sprite Lab. You can…", Note 9, 10-16).
                        finish(true, lastResult);
                        return;
                    }
                    if (sight != null) {
                        // A tool answer can't carry a picture, so the look's picture rides on a
                        // user message right after it (this request only).
                        sightMsg = new JSONObject().put("role", "user").put("content",
                                "Here is what you asked to look at. Carry on with the request.");
                        history.add(sightMsg);
                    }
                    continue;
                }
                history.add(new JSONObject().put("role", "assistant").put("content", aiText));

                JSONObject toolCall = findToolCall(aiText);
                if (toolCall != null) {
                    String prose = proseOf(aiText);
                    if (preflight(toolCall.optString("tool", "")).go()) {
                        text(prose.isEmpty() ? (round == 0 ? "On it…" : "Next step…") : prose);
                    }
                    String line = runTool(toolCall);
                    if (line == null) { finish(false, stands("That step didn't work, so I stopped.")); return; }
                    if (lastHeld && out.held != null && !changedSomething()) { finish(true, out.held.say); return; }
                    if (planShown) {
                        history.add(new JSONObject().put("role", "user").put("content", "Tool result:\n" + lastResult));
                        finish(true, PLAN_SHOWN);
                        return;
                    }
                    out.toolLines.add(line);
                    post(ask.key(), l -> l.onToolLine(line));
                    if (stuck != null) { finish(false, stands(stuckWords())); return; }
                    if (navigated) { finish(true, lastResult); return; }
                    JSONObject result = new JSONObject().put("role", "user").put("content", "Tool result:\n"
                            + lastResult
                            + "\n\nNow tell the person what changed, in one or two plain sentences"
                            + " (or call the next tool if the request needs another step).");
                    history.add(result);
                    JobFile.save(app, ask, round + 1, history);
                    // A look: this message carries the picture on the next request (only).
                    if (sight != null) sightMsg = result;
                    continue;
                }
                boolean polite = HelpBook.politeOrder(ask.text), ordered = HelpBook.ordersChange(ask.text), wanted = ordered || polite;
                boolean claims = claimsAChange(aiText) || wanted && HonestClaim.claims(aiText) || HonestTongue.claims(aiText);
                boolean refuses = HonestClaim.refuses(aiText);
                // "Can you make it bigger?" may be answered "Yes, I can"; only "Done!" needs the work behind it.
                boolean unfinished = claims || ordered;
                boolean hasWork = ask.projectId != null || ask.situation.room == IdeaEngine.Room.VISLAB
                        || ask.situation.room == IdeaEngine.Room.JOYBRUSH || ask.situation.room == IdeaEngine.Room.TEXTLAB;
                // A refusal ("it's locked", "ask first") is an honest answer, not a model dodging the
                // work: don't push it to "make the change now" (it unlocked a title to obey, 10-23).
                // "I can't do that" is an answer too: pass it on, don't push for a change that no
                // tool can make ("draw a moustache on the person", bench 10-24).
                // In a room with no work of its own open (the lobby, the Library) only a "Done!" for an order is checked,
                // and in a question only one to somebody who asked politely, or in his own language.
                boolean check = hasWork ? !ask.question || polite && claims || HonestTongue.boasts(aiText)
                        : !toolRan && claims && (wanted || !ask.question && HonestClaim.boasts(aiText) || HonestTongue.boasts(aiText));
                if (!nudged && !changedSomething() && lastError == null && check
                        && !aiText.trim().endsWith("?") && unfinished && !refuses) {
                    // Nothing in the project changed, yet the reply claims it did (a free model,
                    // Note 9 2026-10-14) or the person asked for a change and got a description
                    // instead (a model LOOKED at a sprite sheet, listed sixteen names and stopped,
                    // 2026-10-15). Ask once for the tool that does it.
                    nudged = true;
                    requireTool = true;   // with native tools, the next reply MUST be a call
                    text("Let me check I can do that…");
                    history.add(new JSONObject().put("role", "user").put("content",
                            "Nothing has changed yet (reading or looking changes nothing), but the person asked for a change: \""
                                    + ask.text + "\". Make it now: call the tool that does it"
                                    + " (for names on a sprite sheet: label_sprite_cells). If you can't call"
                                    + " tools directly, reply with ONLY the tool JSON"
                                    + " {\"tool\":...,\"args\":{...}}, no other words. If no tool can do it,"
                                    + " say so plainly in one sentence instead, and that nothing changed."));
                    continue;
                }
                if (lastError != null && ask.projectId != null && !JoybotStorage.isLive(ask.projectId)
                        && !LastProject.there(app, ask.projectId)) {
                    // Deleted while he was at it: whatever the reply claims, it is about a project that is gone.
                    finish(false, "That project isn't there any more." + (changedSomething() ? "" : " Nothing was changed."));
                    return;
                }
                String nothing = HonestTongue.nothing(aiText);
                if (lastError != null && !changedSomething() && (HonestClaim.claims(aiText) || nothing != null) && !refuses) {
                    // Every attempt failed and nothing was written, yet the reply says "Done!"
                    // (a free model, three failed label_sprite_cells, Note 9 2026-10-15). Say what
                    // really happened instead. Not only after a tool ran: unreadable arguments run
                    // nothing, and "I removed the transition." reached the person (benchmark 10-24).
                    finish(false, nothing != null && !HonestClaim.claims(aiText) ? nothing
                            : "That didn't work, so nothing changed. " + PlainTrouble.step(lastError));
                    return;
                }
                // After the nudge: an honest "can't" is shown as it is; a reply that still claims a
                // change that didn't happen is replaced; anything else is shown with a plain note,
                // never blaming the model for a request no model could do (bench 10-24).
                String reply = replyToShow(aiText);
                if (nudged && !changedSomething() && unfinished && !refuses && (hasWork || !toolRan)) {
                    reply = nothing != null && !HonestClaim.claims(aiText) ? nothing : claims
                            ? "That didn't happen: nothing changed. Try asking another way, or pick another"
                              + " model (tap its name at the top)."
                            : reply + "\n\n(Nothing was changed.)";
                }
                // Some steps changed the work and some failed, and the reply claims all of it:
                // say which step didn't happen (BOT-A2, 11-13).
                String honest = HonestClaim.note(reply, ledger);
                if (honest != null) reply = reply + "\n\n" + honest;
                String export = HonestClaim.exportNote(ask.text, reply, cardWaiting);
                if (export != null) reply = reply + "\n\n" + export;
                if (shortMemory) reply = reply + "\n\n(This chat got too long for this model, so I only read the newest part of it.)";
                if (c.cutOff()) reply = reply + "\n\n(My answer was cut short. Say “carry on” and I'll finish it.)";
                finish(true, reply);
                return;
            }
        }

        /** The person changed the project between two steps of this request. */
        boolean handsIn;

        /** The step that failed the same way three times ({@link PlainTrouble} words), or null. */
        @Nullable String stuck;

        @NonNull
        String stuckWords() {
            return "I tried that three times and it won't work. " + stuck + " Try asking for it another way.";
        }

        /** {@link Preflight} for one tool of this request. */
        @NonNull
        Preflight.Verdict preflight(@NonNull String name) {
            if (name.isEmpty() || "look".equals(name) || AgentTools.PROPOSE_PLAN.equals(name)
                    || ToolRouter.MORE_TOOLS.equals(name)) {
                return Preflight.check(new Preflight.What(name, "APP", true, null), here());
            }
            return Preflight.check(whatOf(name), here(), ask.text);
        }

        @NonNull
        Preflight.Here here() {
            return new Preflight.Here(ask.situation.room, ask.projectId != null,
                    ask.situation.lastProjectId, ask.situation.lastProjectName);
        }

        /** Show words: into the open bubble, or a new one. */
        void text(@NonNull String shown) {
            final boolean fresh = !opened;
            opened = true;
            post(ask.key(), l -> l.onText(shown, fresh));
        }

        void finish(boolean ok, @NonNull String reply) {
            out.ok = ok;
            out.reply = reply;
            text(reply);
        }

        /** Run one tool the model asked for; its result line, or null if it could not run. */
        @Nullable
        String runTool(@NonNull JSONObject toolCall) {
            String name;
            JSONObject args;
            try {
                name = toolCall.getString("tool");
                args = toolCall.optJSONObject("args");
                if (args == null) args = toolCall.optJSONObject("arguments");
                if (args == null) args = new JSONObject();
            } catch (Exception e) {
                return null;
            }
            lastHeld = false;
            if ("look".equals(name)) return look(args);
            if (AgentTools.PROPOSE_PLAN.equals(name)) return plan(args);
            if (ToolRouter.MORE_TOOLS.equals(name)) {
                String f = args.optString("family", "");
                if (!ToolRouter.FAMILIES.containsKey(f)) {
                    lastResult = "Error: no tool family called \"" + f + "\". Families: " + ToolRouter.FAMILIES.keySet();
                } else {
                    families.add(f);
                    ownFamilies.add(f);   // the next message keeps it too
                    lastResult = "Loaded the " + f + " tools (" + ToolRouter.FAMILIES.get(f) + "). Use them now.";
                }
                return name + " → " + lastResult;
            }
            // BOT-7: can it run HERE, on something the person can see? Checked before it runs.
            Preflight.Verdict pv = preflight(name);
            if (!pv.go()) {
                lastHeld = true;
                if (out.held == null) out.held = pv;
                lastResult = Preflight.toolAnswer(pv);
                if (pv.kind == Preflight.Verdict.Kind.CANT) lastError = lastResult;
                return name + " → " + lastResult;
            }
            // BOT-3: the person moved things since Joybot last looked, so its times and positions
            // may be stale. Hold this one step and make it read again first.
            // BOT3-c: JoyBrush's drawing and VisLab's look are guarded the same way (RoomShape).
            if (guarded() && !AgentTools.isRead(name) && !RevisionGuard.exempt(name)
                    && RevisionGuard.moved(seenShape, shapeNow(false))) {
                String refusal = ask.projectId != null ? RevisionGuard.REFUSAL : RoomShape.refusal(ask.situation.room);
                toolRan = true;
                lastError = refusal;
                lastResult = refusal;
                ledger.ran(name, targetOf(args), refusal, false);
                return name + " → " + lastResult;
            }
            toolRan = true;
            final String task = (ask.director ? "Step " + (round + 1) + " of up to " + ask.maxSteps + " · " : "")
                    + name.replace('_', ' ');
            post(ask.key(), l -> l.onWorking(task, -1));
            if ("ai_enhance".equals(name)) {
                post(ask.key(), l -> l.onChecklist(new String[]{"Generate Vosk transcript",
                        "Generate Whisper transcript", "Detect silence", "Synthesize transcripts",
                        "Cut fillers"}));
            }
            if (!bridged) AIJobService.update(app, "Joybot: " + task, 0);
            // While the editor is on screen it records the change itself, one step per request.
            AIChatState.liveWriteLabel = ask.undoLabel;
            AIChatState.liveWriteRequest = token;
            String pid = ask.projectId;
            boolean live = JoybotStorage.isLive(pid);
            String plain = !live && pid != null ? fileSnapshot(app, pid) : null;
            String before = plain != null && !stepPushed ? withMarks(app, pid, plain) : null;
            // The person worked on it between two of his steps: putting the state before the first back would take that along,
            // so his Undo goes the careful way (HisBack), as it does when they work on it afterwards.
            if (!live && stepPushed && pid != null && out.step != null && out.step.after != null
                    && !out.step.after.equals(fingerprint(plain))) handsIn = true;
            JoybotStorage.watch();
            // Director runs keep every change for the Review card: the project just before it
            // (Undo from here) and what it touched (Show me). Reads don't change anything.
            // The project before this request's first change, kept beside the job file: the phone may close the app.
            if (wholeBefore == null && pid != null && !bridged && !AgentTools.isRead(name)) {
                AIChatState.Step made = stepPushed ? AIChatState.peekStep(pid) : null;
                wholeBefore = made != null && made.request.equals(token) ? made.before : before != null ? before : liveSnapshot(app, pid);
            }
            boolean track = ask.director && pid != null && !AgentTools.isRead(name);
            String trackBefore = track ? (lastAfter != null ? lastAfter : liveSnapshot(app, pid)) : null;
            com.fadcam.ui.faditor.ai.actions.StudioActions.takeTouched();   // clear a stale one
            final long writesBefore = JoybotStorage.writes();
            final long failsBefore = JoybotStorage.saveFailures();
            final long appChangesBefore = com.fadcam.ui.faditor.ai.actions.AppActions.changes();
            String result;
            try {
                result = new AIToolExecutor(app, pid, (t, pct) -> {
                    if (!bridged) AIJobService.update(app, "Joybot: " + t, pct);
                    post(ask.key(), l -> l.onWorking(t, pct));
                }).executeTool(name, args);
            } catch (Throwable t) {
                FLog.e(TAG, "tool failed: " + name, t);
                result = "Error: " + PlainTrouble.why(t, PlainTrouble.STEP_FAILED);
            }
            // The older tools ignore save()'s answer; a save that failed means it didn't happen.
            if (JoybotStorage.saveFailures() != failsBefore && pid != null && !LastProject.there(app, pid)) {
                result = DirectRunner.GONE;
            } else if (JoybotStorage.saveFailures() != failsBefore && !DirectRunner.isFailure(result)) {
                result = "Error: that change couldn't be saved, so it didn't happen (the editor may be busy)."
                        + " Try again.";
            }
            // The editor came back on screen while the tool ran (the chat was closed mid-request):
            // it re-saved the file, so before/after differ by ITS save, not ours. Any write of ours
            // went through it (JoybotStorage) as its own undo step. Recording one here put a false
            // "Changed:" card with an Undo in the chat after a read-only describe (Note 9, 10-15).
            final boolean wrote = JoybotStorage.writes() != writesBefore;
            // ... or while this one worked (listening to a long recording takes a while): his change went on top of theirs.
            String under = JoybotStorage.under();
            if (plain != null && under != null && !fingerprint(under).equals(fingerprint(plain))) handsIn = true;
            if (before != null && wrote && !JoybotStorage.isLive(pid)) {
                String after = snapshot(app, pid);
                if (after != null && !after.equals(before)) {
                    stepPushed = true;
                    AIChatState.pushStep(pid, ask.undoLabel, before, token);
                    final AIChatState.Step step = AIChatState.peekStep(pid);
                    out.step = step;
                    if (step != null) post(ask.key(), l -> l.onStep(step));
                }
            }
            if (pid != null && wrote) {
                String now = handsIn ? "the person's work is in it" : fingerprint(liveSnapshot(app, pid));
                if (out.step != null) out.step.after = now;
                if (!bridged) JobFile.keepStep(app, ask, token, wholeBefore, now);
            }
            if (track && trackBefore != null && wrote && !DirectRunner.isFailure(result)) {
                String after = liveSnapshot(app, pid);
                lastAfter = after;
                if (after != null && !after.equals(trackBefore)) {
                    List<String> ids = com.fadcam.ui.faditor.ai.actions.StudioActions.takeTouched();
                    if (ids.isEmpty()) ids = addedIds(trackBefore, after);
                    out.changes.add(new Change(name, shortOf(result.split("\n", 2)[0]), ids,
                            JobFile.keepBefore(app, token, out.changes.size(), trackBefore)));
                }
            } else if (track && wrote) {
                lastAfter = null;   // it wrote but failed: re-read before the next change
            }
            // VisLab, JoyBrush and TextLab Director runs list their changes for the Review card too
            // (BOT-A18). Their work is not a Studio project, so there is no snapshot for "Undo from
            // here": the room's own undo takes the whole request back in one press.
            if (ask.director && pid == null && JobKey.roomHasOwnWork(ask.situation.room.name())
                    && !AgentTools.isRead(name) && result != null && !DirectRunner.isFailure(result)
                    && com.fadcam.ui.faditor.ai.actions.AppActions.changes() != appChangesBefore) {
                out.changes.add(new Change(name, shortOf(result.split("\n", 2)[0]), new ArrayList<String>(), null));
            }
            if (guarded()) seenShape = shapeNow(true);
            cardWaiting = result != null && result.startsWith("@@PROPOSAL:");
            if (cardWaiting) {
                // The card is for the person; the model saw the raw sentinel and told them "Your
                // video has been exported" after they tapped Not now (Note 9, 2026-10-15).
                lastResult = "A card is now on the person's screen asking them to confirm. NOTHING has"
                        + " happened yet: it happens only if they tap its button. Tell them that in one"
                        + " short sentence, and don't say it's done.";
                return name + " → " + result;
            }
            if (DirectRunner.isFailure(result)) {
                lastError = result;
                if (sameFailure.merge(name + args, 1, Integer::sum) >= 3) stuck = PlainTrouble.step(result);
            } else if (wrote) {
                sameFailure.clear();   // the work moved on: the same step may well go through now
            }
            // A failed read is not a missing change; only changing tools go in the ledger.
            if (!AgentTools.isRead(name)) {
                ledger.ran(name, targetOf(args), DirectRunner.isFailure(result) ? result : null,
                        wrote || com.fadcam.ui.faditor.ai.actions.AppActions.changes() != appChangesBefore);
            }
            // Its own test, not an else: hung on the one above, "Save as a recipe" was never offered again (11-13 to 12-23).
            if (wrote && !DirectRunner.isFailure(result)) out.calls.add(new Idea.Step(name, com.fadcam.ui.faditor.ai.actions.StudioActions.toMap(args)));
            if (("open_room".equals(name) || "open_library_item".equals(name) || "new_project_from".equals(name)
                    || com.fadcam.ui.faditor.ai.actions.AppActions.hasPendingRoute())
                    && !DirectRunner.isFailure(result)) navigated = true;
            // A refusal is an answer, not a puzzle: a free model refused add_motion on a linked
            // layer and then reordered the lanes to get round it — a change nobody asked for
            // (Note 9, 2026-10-16). Say so to the model right where it reads the refusal.
            lastResult = DirectRunner.isFailure(result) ? result + "\n(That did NOT happen. Don't make a"
                    + " different change to get round it: tell the person in one sentence what stopped it"
                    + " and what they can do, then carry on with the rest of their request.)" : result;
            return name + " → " + result;
        }

        /**
         * {@code propose_plan}: the model wants a yes before a big job. Nothing runs; the plan goes
         * on screen and the request ends there. Inside an approved plan it is already a yes.
         */
        @NonNull
        String plan(@NonNull JSONObject args) {
            if (ask.director) {
                lastResult = "The person already approved the plan. Carry on doing it; don't ask again.";
                return "propose_plan → " + lastResult;
            }
            List<String> steps = new ArrayList<>();
            JSONArray a = args.optJSONArray("steps");
            for (int i = 0; a != null && i < a.length(); i++) {
                String st = a.optString(i, "").trim();
                if (!st.isEmpty()) steps.add(st);
            }
            if (steps.isEmpty()) {
                // A model that sent the steps as one string, one per line.
                for (String st : args.optString("steps", "").split("\n")) {
                    String t = st.trim().replaceFirst("^[-•0-9.)\\s]+", "");
                    if (!t.isEmpty()) steps.add(t);
                }
            }
            String title = args.optString("title", "").trim();
            // A job across rooms (P109): every step with its room.
            JSONArray rooms = args.optJSONArray("rooms");
            List<Production.Place> places = null;
            if (rooms != null && rooms.length() > 0) {
                places = new ArrayList<>();
                for (int i = 0; i < rooms.length(); i++) {
                    Production.Place p = Production.Place.of(rooms.optString(i, ""));
                    if (p != null) places.add(p);
                }
                if (places.size() != steps.size() || rooms.length() != steps.size()) {
                    lastResult = "Error: rooms needs one room for each of the " + steps.size() + " steps, each one of joybrush, avatar, musicscape,"
                            + " titlescreen or studio. Send the plan again.";
                    lastError = lastResult;
                    return "propose_plan → " + lastResult;
                }
            }
            out.plan = new Plan(title.isEmpty() ? shortOf(ask.text) : title, steps);
            out.plan.places = places;
            out.plan.asked = ask.person != null ? ask.person : ask.text;
            out.plan.projectId = ask.projectId;
            lastError = null;
            if (ask.projectId != null) PENDING.put(ask.projectId, out.plan);
            planShown = true;
            lastResult = "The plan is on the person's screen with a Go ahead button. Stop here and wait"
                    + " for them; don't change anything yet.";
            return "propose_plan → " + lastResult;
        }

        /**
         * {@code look}: a picture of something in the project, for the model's next turn. Read-only,
         * so it is not a "tool ran" (the nudge still applies) and parks no undo step.
         */
        @NonNull
        String look(@NonNull JSONObject args) {
            final String id = args.optString("id", "playhead");
            post(ask.key(), l -> l.onWorking("looking", -1));
            String result;
            // On OpenRouter a text-only model borrows the free router's eyes for the step that
            // carries the picture (go(), gap F9), so only refuse where that can't happen (audit 10-18).
            // The computer's AI (bridged) brings its own eyes: never judge it by the phone's model.
            if (!bridged && !AiService.isCustom(app) && !AiService.chatUrl(app).contains("openrouter.ai")
                    && ModelCapabilities.visionFor(ask.model) == ModelCapabilities.Vision.NO) {
                result = "Error: the model in use can't see pictures. Tell the person to pick one with"
                        + " the eye (tap the model name at the top), then ask again.";
            } else if (ask.projectId == null) {
                result = "Error: no project is open.";
            } else {
                com.fadcam.ui.faditor.model.FaditorProject p = new JoybotStorage(app).load(ask.projectId);
                JoybotEyes.Sight s = p == null ? null
                        : JoybotEyes.look(app, p, id, args.optLong("atMs", -1), ask.situation.playheadMs,
                                args.optBoolean("source", false));
                if (s == null) {
                    result = "Error: " + (p == null ? "the project could not be read." : JoybotEyes.lastProblem);
                } else {
                    sight = s;
                    JoybotEyes.keepLast(app, s);
                    result = "You are looking at " + s.caption + "\nThe picture is attached to THIS"
                            + " message only; call look again if you need another view later.";
                }
            }
            lastResult = result;
            return "look \u2192 " + result;
        }

        /**
         * One streamed completion over the conversation. When {@code swap} is given, that message
         * goes out as {@code swapText} plus the picture at {@code imageUrl}: this request only.
         */
        @NonNull
        Completion complete(@Nullable JSONObject swap, @Nullable String swapText,
                            @Nullable String imageUrl) throws Exception {
            String url = AiService.chatUrl(app);
            Quirks q = quirksFor(url + "#" + model);
            for (int attempt = 0; ; attempt++) {
                // Rebuilt per attempt: dropping native tools changes how past tool turns are sent.
                JSONArray messages = messages(q.nativeTools);
                if (swap != null && imageUrl != null) {
                    JSONArray content = new JSONArray()
                            // Text part first: OpenRouter reads the parts in order.
                            .put(new JSONObject().put("type", "text").put("text", swapText == null ? "" : swapText))
                            .put(new JSONObject().put("type", "image_url")
                                    .put("image_url", new JSONObject().put("url", imageUrl)));
                    JSONObject outgoing = new JSONObject().put("role", "user").put("content", content);
                    for (int i = 0; i < messages.length(); i++) {
                        if (messages.opt(i) == swap) messages.put(i, outgoing);
                    }
                }
                JSONObject body = new JSONObject()
                        .put("model", model)
                        .put("messages", messages)
                        .put(q.completionTokens ? "max_completion_tokens" : "max_tokens", REPLY_TOKENS)
                        .put("stream", q.stream);
                if (q.temperature) body.put("temperature", 0.7);
                // OpenRouter reports what a reply cost when asked (gap F4's meter); others may
                // refuse an unknown field, so only there.
                if (url.contains("openrouter.ai")) body.put("usage", new JSONObject().put("include", true));
                JSONArray sentTools = q.nativeTools ? nativeTools(families, ask.text, budget()) : null;
                if (q.nativeTools) {
                    body.put("tools", sentTools);
                    if (requireTool && q.requiredChoice) body.put("tool_choice", "required");
                }
                // What a request weighs, by part, so trimming is measured, not guessed.
                String sys = messages.length() > 0 ? messages.getJSONObject(0).optString("content", "") : "";
                FLog.i(TAG, "request size: total " + body.toString().length() + " chars; tools "
                        + (sentTools != null ? sentTools.toString().length() : 0) + " (" + families + "; budget "
                        + budget() + ")"
                        + "; system " + sys.length()
                        + "; messages " + messages.length());
                Request request = new Request.Builder()
                        .url(url)
                        .addHeader("Authorization", "Bearer " + ask.apiKey)
                        .addHeader("Content-Type", "application/json")
                        .post(RequestBody.create(body.toString(), JSON))
                        .build();
                okhttp3.Call k = HTTP.newCall(request);
                call = k;
                // A free model can hold a stream open with keep-alives and never answer (Note 9,
                // 2026-10-15: "Thinking…" for two minutes until Stop). Cut it after a silent minute.
                lastData = android.os.SystemClock.uptimeMillis();
                java.util.concurrent.ScheduledFuture<?> dog = !q.stream ? null : WATCHDOG.scheduleAtFixedRate(() -> {
                    if (android.os.SystemClock.uptimeMillis() - lastData > STALL_MS) {
                        stalled = true;
                        k.cancel();
                    }
                }, 5, 5, java.util.concurrent.TimeUnit.SECONDS);
                try (Response response = k.execute()) {
                    int code = response.code();
                    if ((code == 400 || code == 404 || code == 413 || code == 422) && attempt < 5 && response.body() != null) {
                        // A service that refuses one of OUR settings (OpenAI's newer models take
                        // max_completion_tokens and no temperature; some accounts may not stream;
                        // some models have no tool calling — OpenRouter answers 404 "no endpoints
                        // support tool use"): drop it, remember it for this address, ask again.
                        String err = response.body().string();
                        // Too long comes first: "(29000 in the messages, 1211 in the functions)" is not about our settings.
                        boolean tooLong = ServiceTrouble.tooLong("API error " + code + ": " + err);
                        if (tooLong && !shortMemory && hasOldTalk()) {
                            shortMemory = true;
                            continue;
                        }
                        if (!tooLong && q.adapt(err)) {
                            FLog.i(TAG, "service refused a setting (HTTP " + code + "); now native tools "
                                    + (q.nativeTools ? "on" : "off") + ", required " + q.requiredChoice
                                    + ", stream " + q.stream + ", temperature " + q.temperature);
                            continue;
                        }
                        if (!tooLong && shouldFallBack(url, code, err)) {   // e.g. a retired model id (gap F9)
                            model = FREE_ROUTER;
                            fellBack = true;
                            text("That model isn't available right now, so I'm using a free one for this.");
                            continue;
                        }
                        Completion c = new Completion();
                        c.error = "API error " + code + ": " + err.substring(0, Math.min(200, err.length()));
                        return c;
                    }
                    Completion c = read(response, q.stream);
                    if (c.error != null && shouldFallBack(url, code, c.error)) {
                        FLog.i(TAG, "model " + model + " unavailable (" + c.error.substring(0, Math.min(80, c.error.length()))
                                + "); falling back to " + FREE_ROUTER);
                        model = FREE_ROUTER;
                        fellBack = true;
                        text("That model is busy right now, so I'm using a free one for this.");
                        continue;
                    }
                    FLog.i(TAG, "reply: native tools " + (q.nativeTools ? "on" : "off")
                            + (requireTool && q.requiredChoice ? " (required)" : "")
                            + ", " + c.calls.size() + " native call(s), text " + c.text.length() + " chars"
                            + (c.servedModel != null ? ", served by " + c.servedModel : ""));
                    requireTool = false;
                    return c;
                } finally {
                    if (dog != null) dog.cancel(false);
                }
            }
        }

        /**
         * Busy, rate-limited, down or retired: worth one try on the free router. Only on OpenRouter
         * (the router is theirs), only once, and never from the router to itself. A key or credit
         * problem (401/402/403) is the person's to fix, so it is not hidden behind a fallback.
         */
        boolean shouldFallBack(@NonNull String url, int code, @NonNull String error) {
            if (fellBack || FREE_ROUTER.equals(model) || !url.contains("openrouter.ai")) return false;
            if (code == 401 || code == 402 || code == 403) return false;
            String e = error.toLowerCase(java.util.Locale.ROOT);
            return code == 429 || code >= 500 || e.contains("no endpoints") || e.contains("rate limit")
                    || e.contains("overloaded") || e.contains("is not a valid model") || e.contains("not found");
        }

        /** A finished response: streamed (server-sent events) or one JSON body. */
        @NonNull
        private Completion read(@NonNull Response response, boolean streamed) throws Exception {
            Completion c = new Completion();
            {
                if (!response.isSuccessful() || response.body() == null) {
                    String err = response.body() != null ? response.body().string() : "";
                    c.error = "API error " + response.code() + ": " + err.substring(0, Math.min(200, err.length()));
                    return c;
                }
                // A web page (a Wi-Fi sign-in page, a wrong address) read as a stream is an "empty reply"; and some
                // services send one whole JSON answer however it was asked for.
                String type = String.valueOf(response.header("Content-Type")).toLowerCase(Locale.US);
                if (type.contains("text/html")) { c.error = ServiceTrouble.WEB_PAGE; return c; }
                if (!streamed || type.contains("application/json")) {
                    JSONObject json;
                    try {
                        json = new JSONObject(response.body().string());
                    } catch (org.json.JSONException broken) {
                        c.error = ServiceTrouble.HALF_ANSWER;
                        return c;
                    }
                    if (!json.isNull("error") && !json.has("choices")) {
                        JSONObject e = json.optJSONObject("error");
                        c.error = "API error: " + (e != null ? e.optString("message", "unknown") : json.optString("error"));
                        return c;
                    }
                    c.servedModel = json.optString("model", null);
                    c.usage(json.optJSONObject("usage"));
                    JSONArray ch = json.optJSONArray("choices");
                    JSONObject msg = ch == null || ch.length() == 0 ? null : ch.getJSONObject(0).optJSONObject("message");
                    c.text = msg == null || msg.isNull("content") ? "" : msg.optString("content", "");
                    c.ended = true;   // a whole JSON body arrived
                    if (ch != null && ch.length() > 0 && !ch.getJSONObject(0).isNull("finish_reason")) {
                        c.finishReason = ch.getJSONObject(0).optString("finish_reason", null);
                    }
                    JSONArray calls = msg == null ? null : msg.optJSONArray("tool_calls");
                    for (int i = 0; calls != null && i < calls.length(); i++) {
                        JSONObject tc = calls.getJSONObject(i);
                        JSONObject fn = tc.optJSONObject("function");
                        if (fn == null) continue;
                        ToolCall k = new ToolCall(tc.optString("id", "call_" + i));
                        k.name = fn.optString("name", "");
                        k.args.append(fn.optString("arguments", ""));
                        if (!k.name.isEmpty()) c.calls.add(k);
                    }
                    if (!c.text.isEmpty()) text(shownWhileStreaming(c.text));
                    return c;
                }
                // Streamed tool calls arrive in pieces, keyed by index: the id and name once, the
                // arguments as string fragments to join.
                java.util.TreeMap<Integer, ToolCall> streamedCalls = new java.util.TreeMap<>();
                okio.BufferedSource src = response.body().source();
                StringBuilder text = new StringBuilder();
                long lastShown = 0;
                String line;
                while (true) {
                    try {
                        line = src.readUtf8Line();
                    } catch (IOException dropped) {
                        // The line died part-way. What came is kept and told as cut short, not thrown away (BOT2-m).
                        if (ask.cancelled.get() || stalled || text.length() == 0 && streamedCalls.isEmpty()) throw dropped;
                        FLog.w(TAG, "the reply broke off: " + dropped);
                        c.ended = false;
                        break;
                    }
                    if (line == null) break;
                    // Lines are "data: {json}", ": keep-alive" comments, or blank separators.
                    if (!line.startsWith("data:")) continue;
                    lastData = android.os.SystemClock.uptimeMillis();
                    String data = line.substring(5).trim();
                    if ("[DONE]".equals(data)) { c.ended = true; break; }
                    JSONObject chunk;
                    try {
                        chunk = new JSONObject(data);
                    } catch (Exception notJson) {
                        continue;
                    }
                    if (chunk.has("error")) {
                        JSONObject e = chunk.optJSONObject("error");
                        c.error = "API error: " + (e != null ? e.optString("message", "unknown") : chunk.optString("error"));
                        return c;
                    }
                    if (c.servedModel == null && chunk.has("model")) c.servedModel = chunk.optString("model", null);
                    c.usage(chunk.optJSONObject("usage"));   // the last chunk carries it
                    JSONArray choices = chunk.optJSONArray("choices");
                    if (choices == null || choices.length() == 0) continue;
                    JSONObject choice0 = choices.getJSONObject(0);
                    if (!choice0.isNull("finish_reason") && !choice0.optString("finish_reason", "").isEmpty()) {
                        c.finishReason = choice0.optString("finish_reason");
                        c.ended = true;
                    }
                    JSONObject delta = choice0.optJSONObject("delta");
                    if (delta == null) continue;
                    JSONArray tcs = delta.optJSONArray("tool_calls");
                    for (int i = 0; tcs != null && i < tcs.length(); i++) {
                        JSONObject tc = tcs.getJSONObject(i);
                        int index = tc.optInt("index", i);
                        ToolCall k = streamedCalls.get(index);
                        if (k == null) {
                            k = new ToolCall(tc.optString("id", "call_" + index));
                            streamedCalls.put(index, k);
                        } else if (tc.has("id") && !tc.isNull("id")) {
                            k.id = tc.optString("id", k.id);
                        }
                        JSONObject fn = tc.optJSONObject("function");
                        if (fn != null) {
                            if (fn.has("name") && !fn.isNull("name")) k.name += fn.optString("name", "");
                            if (fn.has("arguments") && !fn.isNull("arguments")) k.args.append(fn.optString("arguments", ""));
                        }
                    }
                    if (tcs != null && text.length() == 0) {
                        long now = android.os.SystemClock.uptimeMillis();
                        if (now - lastShown >= 400) { lastShown = now; text("Working…"); }
                    }
                    if (delta.isNull("content")) continue;
                    String piece = delta.optString("content", "");
                    if (piece.isEmpty()) continue;
                    text.append(piece);
                    long now = android.os.SystemClock.uptimeMillis();
                    if (now - lastShown >= 80) {
                        lastShown = now;
                        text(shownWhileStreaming(text.toString()));
                    }
                }
                c.text = text.toString();
                for (ToolCall k : streamedCalls.values()) if (!k.name.isEmpty()) c.calls.add(k);
            }
            return c;
        }

        /**
         * The conversation as sent: the system message carries a just-read project context.
         *
         * <p>Past tool turns are sent natively only when {@code nativeTools} is on AND every call
         * has its answer (a stopped request can leave one unanswered, which services reject).
         * Otherwise they go as text — the call as the JSON the docs describe, the answer as a
         * "Tool result" message — so a switch to a model without tool calling still reads the
         * whole story.</p>
         */
        @NonNull
        JSONArray messages(boolean nativeTools) {
            JSONArray out = new JSONArray();
            List<JSONObject> copy;
            synchronized (history) { copy = bounded(new ArrayList<>(history), historyStart); }
            java.util.Set<String> answered = new java.util.HashSet<>();
            for (JSONObject m : copy) if ("tool".equals(m.optString("role"))) answered.add(m.optString("tool_call_id"));
            java.util.Set<String> sentNatively = new java.util.HashSet<>();
            for (int i = 0; i < copy.size(); i++) {
                JSONObject m = copy.get(i);
                String role = m.optString("role");
                try {
                    if (i == 0 && "system".equals(role)) {
                        String sys = m.optString("content");
                        if (nativeTools) {
                            // The tool list goes as real tool definitions; the same text here
                            // would be paid for twice and tell the model to type JSON.
                            sys = sys.replace(com.fadcam.ui.faditor.ai.AIToolExecutor.getToolDescriptions(),
                                    NATIVE_NOTE);
                        }
                        sys = HelpPick.swap(sys, helpTopics);
                        // P074: Settings, Joybot's language; on every request, so a change reaches any chat at once.
                        sys = sys + JoybotLanguage.promptLine(app);
                        out.put(new JSONObject().put("role", "system").put("content", sys + "\n"
                                + PromptBudget.trimContext(context(), budget().contextChars)));
                        continue;
                    }
                    JSONArray calls = m.optJSONArray("tool_calls");
                    if ("assistant".equals(role) && calls != null) {
                        boolean ok = nativeTools;
                        for (int c = 0; ok && c < calls.length(); c++) {
                            ok = answered.contains(calls.getJSONObject(c).optString("id"));
                        }
                        if (ok) {
                            for (int c = 0; c < calls.length(); c++) sentNatively.add(calls.getJSONObject(c).optString("id"));
                            out.put(m);
                        } else {
                            StringBuilder t = new StringBuilder(m.isNull("content") ? "" : m.optString("content", ""));
                            for (int c = 0; c < calls.length(); c++) {
                                JSONObject fn = calls.getJSONObject(c).optJSONObject("function");
                                if (fn == null) continue;
                                if (t.length() > 0) t.append('\n');
                                t.append("{\"tool\":\"").append(fn.optString("name")).append("\",\"args\":")
                                        .append(fn.optString("arguments", "{}").isEmpty() ? "{}" : fn.optString("arguments")).append('}');
                            }
                            out.put(new JSONObject().put("role", "assistant").put("content", t.toString()));
                        }
                        continue;
                    }
                    if ("tool".equals(role)) {
                        if (sentNatively.contains(m.optString("tool_call_id"))) out.put(m);
                        else out.put(new JSONObject().put("role", "user").put("content", "Tool result:\n" + m.optString("content")));
                        continue;
                    }
                } catch (Exception ignored) { }
                out.put(m);
            }
            return out;
        }

        /**
         * The conversation as it will be sent (audit J9): earlier requests' long tool results
         * shortened, and past {@link #HISTORY_BUDGET} the oldest whole requests left out — never
         * the system message, never this request's own messages ({@code ownFrom} on).
         */
        @NonNull
        List<JSONObject> bounded(@NonNull List<JSONObject> all, int ownFrom) {
            int own = Math.max(0, Math.min(ownFrom, all.size()));
            List<JSONObject> out = new ArrayList<>(all.size());
            for (int i = 0; i < all.size(); i++) {
                JSONObject m = all.get(i);
                out.add(i > 0 && i < own ? shortened(m) : m);
            }
            // Drop the oldest whole requests (one person message up to the next) while too big.
            int size = 0;
            int first = !out.isEmpty() && "system".equals(out.get(0).optString("role")) ? 1 : 0;
            // The system message isn't counted: it holds the whole tool manual (sent as tool
            // definitions instead), and counting it dropped every earlier turn (Note 9, 10-23).
            for (int i = first; i < out.size(); i++) size += out.get(i).toString().length();
            int ownStart = Math.max(first, own);
            while (size > (shortMemory ? SHORT_MEMORY : HISTORY_BUDGET) && ownStart > first) {
                int next = ownStart;   // with no later person message, the rest of the old part goes
                for (int i = first + 1; i < ownStart; i++) {
                    if (isPersonMessage(out.get(i))) { next = i; break; }
                }
                for (int k = first; k < next; k++) size -= out.remove(first).toString().length();
                ownStart -= next - first;
            }
            return out;
        }

        /** Earlier requests that can still be left out. */
        boolean hasOldTalk() {
            synchronized (history) {
                return historyStart > (!history.isEmpty() && "system".equals(history.get(0).optString("role")) ? 1 : 0);
            }
        }

        /** A copy with a long tool result (or tool-call arguments) cut down. */
        @NonNull
        private JSONObject shortened(@NonNull JSONObject m) {
            try {
                String role = m.optString("role");
                String c = m.isNull("content") ? "" : m.optString("content", "");
                boolean result = "tool".equals(role) || ("user".equals(role) && c.startsWith("Tool result:"));
                if (result && c.length() > OLD_RESULT_CAP) {
                    return new JSONObject(m.toString()).put("content",
                            c.substring(0, OLD_RESULT_CAP) + "… [older result shortened]");
                }
                JSONArray calls = m.optJSONArray("tool_calls");
                if (calls != null && m.toString().length() > OLD_RESULT_CAP * 2) {
                    JSONObject copy = new JSONObject(m.toString());
                    JSONArray cs = copy.getJSONArray("tool_calls");
                    for (int i = 0; i < cs.length(); i++) {
                        JSONObject fn = cs.getJSONObject(i).optJSONObject("function");
                        String a = fn == null ? "" : fn.optString("arguments", "");
                        // Still valid JSON: a service may parse past arguments.
                        if (a.length() > OLD_RESULT_CAP) fn.put("arguments", "{\"note\":\"older call, arguments shortened\"}");
                    }
                    return copy;
                }
            } catch (Exception ignored) { }
            return m;
        }

        /** A message the person wrote (a request starts here), not a tool result or a nudge. */
        private boolean isPersonMessage(@NonNull JSONObject m) {
            if (!"user".equals(m.optString("role"))) return false;
            String c = m.optString("content", "");
            return !c.startsWith("Tool result:") && !c.startsWith("Nothing has changed yet")
                    && !c.startsWith("Here is what you asked to look at");
        }

        /** Joybot's last words to the person (the question a "yes" answers), or "". */
        @NonNull
        String lastReply() {
            synchronized (history) {
                for (int i = history.size() - 1; i >= 0; i--) {
                    JSONObject m = history.get(i);
                    String c = m.optString("content", "");
                    if ("assistant".equals(m.optString("role")) && !c.trim().isEmpty()) return c;
                }
            }
            return "";
        }

        /** In VisLab, "this" is the look on screen: its name, so the model starts from it. */
        @NonNull
        String visLabNow() {
            try {
                String json = com.fadcam.vislab.room.VisLabSession.get(app).currentLookJson();
                if (json == null) return "";
                com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
                return "MusicScape is showing the look \"" + o.get("name").getAsString() + "\" (id "
                        + o.get("id").getAsString() + "). \"This\" / \"it\" means that look; the vislab tools"
                        + " read and change it (vislab_describe first).\n";
            } catch (RuntimeException e) {
                return "";
            }
        }

        /** TextLab: the look on screen in words, read just now (the textlab tools change it). */
        @NonNull
        String textLabNow() {
            try {
                return cc.joycreator.textlab.TextLabRoom.describe()
                        + "\n\"This\" / \"it\" means this look; the textlab tools read and change it (textlab_describe first).\n";
            } catch (Exception e) {
                return "The TitleScreen room isn't open (open_room textlab opens it).\n";
            }
        }

        /** JoyBrush: the open drawing in words, read just now (the joybrush tools change it). */
        @NonNull
        String joyBrushNow() {
            if (!cc.joycreator.joybrush.android.JoybotHands.isOpen()) {
                return "No drawing is open in JoyBrush right now (open_room joybrush opens one).\n";
            }
            try {
                return cc.joycreator.joybrush.android.JoybotHands.describe()
                        + "\n\"This\" / \"it\" means this drawing; the joybrush tools read and change it.\n";
            } catch (Exception e) {
                return "";
            }
        }

        /** A compact, just-read picture of the project. Blocking (reads the project). */
        @NonNull
        String context() {
            Situation s = ask.situation;
            StringBuilder sb = new StringBuilder("CURRENT PROJECT (read just now; trust it over anything earlier in the chat)\n");
            sb.append("Joybot was opened from: ").append(s.room.name().toLowerCase(Locale.US))
                    .append(s.room == IdeaEngine.Room.VISLAB ? " (MusicScape)" : s.room == IdeaEngine.Room.TEXTLAB ? " (TitleScreen)" : "")
                    .append('\n');
            if (s.room == IdeaEngine.Room.VISLAB) sb.append(visLabNow());
            if (s.room == IdeaEngine.Room.JOYBRUSH) sb.append(joyBrushNow());
            if (s.room == IdeaEngine.Room.TEXTLAB) sb.append(textLabNow());
            String pid = ask.projectId;
            if (pid == null) {
                // BOT3-c: what the model is shown now is what its next changing step is checked against
                if (RoomShape.guarded(s.room)) seenShape = RoomShape.now(app, s.room);
                sb.append("No project is open.\n");
                if (s.lastProjectName != null) {
                    sb.append("The last project the person had open is “").append(s.lastProjectName)
                            .append("”, but it is NOT open and they can't see it. Don't act on it: a tool that"
                                    + " changes a project asks them first whether to open it.\n");
                }
                return sb.toString();
            }
            try {
                // JoybotStorage: with the editor on screen this is the project open there, edits
                // made since the chat closed included.
                JoybotStorage st = new JoybotStorage(app);
                com.fadcam.ui.faditor.model.FaditorProject p = st.load(pid);
                if (p == null) return sb.append("The project could not be read.\n").toString();
                // BOT-3: what the model is shown now is what its next changing step is checked against,
                // so a move made while Joybot was thinking (before any step ran) is caught too.
                seenShape = RevisionGuard.digest(st.toJson(p));
                com.fadcam.ui.faditor.model.Timeline tl = p.getTimeline();
                sb.append("Project \"").append(p.getName()).append("\": ").append(tl.getClipCount())
                        .append(" clips, ").append(clock(tl.getTotalDurationMs()))
                        .append(" long, canvas ").append(p.getCanvasPreset()).append('\n');
                if (s.room == IdeaEngine.Room.STUDIO && s.playheadMs >= 0) {
                    sb.append("Playhead: ").append(s.playheadMs).append("ms (").append(clock(s.playheadMs)).append(")\n");
                }
                for (int i = 0; i < tl.getClipCount(); i++) {
                    com.fadcam.ui.faditor.model.Clip c = tl.getClip(i);
                    long clipAt = tl.getClipStartMs(i);
                    sb.append("Clip ").append(i).append(" id=").append(c.getId()).append(" \"")
                            .append(ProjectFactsReader.nameOf(c)).append("\" ")
                            .append(c.isGeneratedSlide() ? "slide" : c.isImageClip() ? "picture" : "video")
                            .append(" from ").append(clipAt).append("ms for ").append(c.getVisualDurationMs()).append("ms");
                    if (c.isAudioMuted()) sb.append(" muted");
                    sb.append(fades(c.getMasterFadeInMs(), c.getMasterFadeOutMs()));
                    if (c.getSpeedMultiplier() != 1f) sb.append(" speed=").append(c.getSpeedMultiplier());
                    if (c.isCaptionsEnabled()) sb.append(" captions=").append(c.getCaptionStyleId());
                    if (!c.getRemovedSpans().isEmpty()) sb.append(" cuts=").append(c.getRemovedSpans().size());
                    sb.append('\n');
                    appendTranscript(sb, c.getActiveNamedTranscript(), c.getTranscripts(), c.getRemovedSpans());
                }
                for (com.fadcam.ui.faditor.model.AudioClip ac : tl.getAudioClips()) {
                    sb.append("AudioClip id=").append(ac.getId()).append(" \"").append(ProjectFactsReader.nameOf(ac))
                            .append("\" at ").append(ac.getOffsetMs()).append("ms, ")
                            .append(clock(ac.getTrimmedDurationMs()));
                    if (ac.isMuted()) sb.append(" muted");
                    if (ac.getSpeed() != 1f) sb.append(" speed=").append(ac.getSpeed());
                    if (ac.isCaptionsEnabled()) sb.append(" captions=").append(ac.getCaptionStyleId());
                    sb.append('\n');
                    appendTranscript(sb, ac.getActiveNamedTranscript(), ac.getTranscripts(), ac.getRemovedSpans());
                }
                // Every layer kind, with ids, names, times and fade handles — so "this", "the cat",
                // "every layer" and "the fades" all resolve to real things.
                int shown = 0;
                for (com.fadcam.ui.faditor.model.Clip oc : tl.getOverlayClips()) {
                    if (shown++ >= 30) break;
                    sb.append("Video layer id=").append(oc.getId()).append(" \"").append(ProjectFactsReader.nameOf(oc))
                            .append("\" from ").append(oc.getOverlayStartMs()).append("ms")
                            .append(" for ").append(clock(oc.getVisualDurationMs()))
                            .append(fades(oc.getMasterFadeInMs(), oc.getMasterFadeOutMs())).append('\n');
                }
                for (com.fadcam.ui.faditor.model.TextOverlayItem o : tl.getTextOverlays()) {
                    if (shown++ >= 30) break;
                    String kind = o.isGeneratedSlide() ? "Slide layer (on top)" : o.isImage() ? "Image layer" : "Text layer";
                    String txt = o.isGeneratedSlide() || o.isImage() ? kind.toLowerCase(Locale.US) : o.getText();
                    if (txt != null && txt.length() > 30) txt = txt.substring(0, 30) + "…";
                    sb.append(kind).append(" id=").append(o.getId())
                            .append(" \"").append(txt).append("\" ")
                            .append(o.getStartMs()).append("ms-")
                            .append(o.getEndMs() == Long.MAX_VALUE ? "end" : o.getEndMs() + "ms")
                            .append(fades(o.getImageFadeInMs(), o.getImageFadeOutMs())).append('\n');
                }
                for (com.fadcam.ui.faditor.sprite.SpriteOverlayItem sp : tl.getSpriteOverlays()) {
                    if (shown++ >= 30) break;
                    sb.append("Sprite layer id=").append(sp.getId()).append(' ').append(sp.getStartMs()).append("ms-")
                            .append(sp.getEndMs()).append("ms").append(fades(sp.getFadeInMs(), sp.getFadeOutMs())).append('\n');
                }
                for (com.fadcam.ui.faditor.model.WaveformOverlayInstance w : tl.getWaveformOverlays()) {
                    if (shown++ >= 30) break;
                    sb.append("Visualizer id=").append(w.getId()).append(' ').append(w.getStartMs()).append("ms-")
                            .append(w.getEndMs()).append("ms").append(fades(w.getFadeInMs(), w.getFadeOutMs())).append('\n');
                }
                for (com.fadcam.ui.faditor.model.AdjustmentLayer a : tl.getAdjustmentLayers()) {
                    if (shown++ >= 30) break;
                    sb.append("Adjustment layer id=").append(a.getId()).append(" \"").append(a.getName()).append("\" ")
                            .append(a.getStartMs()).append("ms-").append(a.getEndMs()).append("ms\n");
                }
                if (shown > 30) sb.append("  …more layers not listed: use list_items (pages, time windows) and get_item\n");
                for (com.fadcam.ui.faditor.model.Transition t : tl.getTransitions()) {
                    sb.append("Transition ").append(t.type).append(' ').append(t.durationMs).append("ms at seam ")
                            .append(t.clipIndex).append(" (between clip ").append(t.clipIndex).append(" and ")
                            .append(t.clipIndex + 1).append(")\n");
                }
                if (s.room == IdeaEngine.Room.STUDIO && s.selectedId != null) {
                    sb.append("SELECTED in the editor (\"this\"): id=").append(s.selectedId).append('\n');
                }
                for (com.fadcam.ui.faditor.sprite.SpriteSheet sh : p.getSpriteSheets()) {
                    sb.append("Sprite sheet id=").append(sh.getId()).append(" \"").append(sh.getName()).append("\" ")
                            .append(sh.cellCount()).append(sh.isSequence() ? " frames" : " cells, ")
                            .append(sh.isSequence() ? "" : sh.getCellNames().size() + " named, ")
                            .append(sh.getPresets().size()).append(" animations\n");
                }
                try {
                    int b = new com.fadcam.ui.faditor.ai.BRollBucket(app).listAssets().size();
                    if (b > 0) sb.append("B-roll bucket: ").append(b).append(" files (list_broll for names)\n");
                } catch (Exception ignored) { }
                if (!s.suggestions.isEmpty()) {
                    sb.append("Joybot's suggestions on screen now: ");
                    for (String label : s.suggestions) sb.append('"').append(label).append("\" ");
                    sb.append('\n');
                }
            } catch (Exception e) {
                sb.append("(Could not read the project: ").append(e.getMessage()).append(")\n");
            }
            // Gap F5: this block is a summary, not the whole project. The rest is one call away.
            String more = "\n(This is a summary. For anything not shown: list_items, get_item for every setting"
                    + " of one item, find_words for where something is said.)\n";
            if (sb.length() > CONTEXT_CAP - more.length()) sb.setLength(CONTEXT_CAP - more.length());
            sb.append(more);
            return sb.toString();
        }
    }

    /**
     * What a service at one address accepts, learned from its refusals and kept while the app runs.
     * Every service starts with the settings OpenRouter takes; a 400 that names one of them turns
     * it off.
     */
    private static final class Quirks {
        volatile boolean completionTokens, stream = true, temperature = true;
        /** Native tool calling (gap F1); off for a service or model that refuses it. */
        volatile boolean nativeTools = true, requiredChoice = true;

        /** Change what this error is about; false when it is about none of ours. */
        boolean adapt(@NonNull String err) {
            String l = err.toLowerCase(Locale.US);
            // Tool settings first: an error about them often also quotes other fields.
            if (requiredChoice && l.contains("tool_choice")) { requiredChoice = false; return true; }
            if (nativeTools && (l.contains("tool use") || l.contains("tools") || l.contains("tool_call")
                    || l.contains("function"))) { nativeTools = false; return true; }
            if (!completionTokens && l.contains("max_tokens")) { completionTokens = true; return true; }
            if (temperature && l.contains("temperature")) { temperature = false; return true; }
            if (stream && l.contains("stream")) { stream = false; return true; }
            return false;
        }
    }

    private static final java.util.Map<String, Quirks> QUIRKS = new java.util.concurrent.ConcurrentHashMap<>();

    @NonNull
    private static Quirks quirksFor(@NonNull String urlAndModel) {
        // Per model: one model without tool calling must not switch tools off for every other
        // model at the same address (audit 2026-10-18).
        Quirks q = QUIRKS.get(urlAndModel);
        if (q == null) { q = new Quirks(); QUIRKS.put(urlAndModel, q); }
        return q;
    }

    /** One native tool call, as it arrived (streamed in pieces or whole). */
    private static final class ToolCall {
        @NonNull String id;
        @NonNull String name = "";
        @NonNull final StringBuilder args = new StringBuilder();

        ToolCall(@NonNull String id) { this.id = id; }
    }

    /** Said in place of the tool list when the tools go as real definitions. */
    private static final String NATIVE_NOTE = "Your tools are given to you through the tool-calling"
            + " interface: CALL them (one or several), never write tool JSON in your reply. Their"
            + " descriptions there say what each does and which args it takes.\n";

    @Nullable private static volatile JSONArray TOOLS;

    /**
     * Joybot's tools as native definitions. Actions in the registry (gap F2) go with their exact
     * typed schema; the older tools are parsed from the same text the JSON-in-text fallback shows
     * ({@link ToolDocs}) with open arguments (each one's description gives them).
     */
    @NonNull
    static JSONArray nativeTools() throws Exception {
        JSONArray t = TOOLS;
        if (t != null) return t;
        t = new JSONArray();
        java.util.Map<String, String> fam = new java.util.HashMap<>();
        com.fadcam.ui.faditor.ai.actions.ActionRegistry<?> reg =
                com.fadcam.ui.faditor.ai.actions.StudioActions.registry();
        for (String def : reg.nativeToolsJson()) t.put(new JSONObject(def));
        com.fadcam.ui.faditor.ai.actions.ActionRegistry<?> appReg =
                com.fadcam.ui.faditor.ai.actions.AppActions.registry();
        for (String def : appReg.nativeToolsJson()) t.put(new JSONObject(def));
        for (String def : AgentTools.nativeToolsJson()) t.put(new JSONObject(def));
        // Typed definitions above win; the text list also describes them (for models without tool
        // calling), and a name sent twice is a request some services refuse outright.
        java.util.Set<String> typed = new java.util.HashSet<>();
        for (int i = 0; i < t.length(); i++) {
            JSONObject fn = t.getJSONObject(i).optJSONObject("function");
            if (fn != null) typed.add(fn.optString("name"));
        }
        for (ToolDocs.Doc d : ToolDocs.parse(com.fadcam.ui.faditor.ai.AIToolExecutor.getToolDescriptions())) {
            if (reg.has(d.name) || typed.contains(d.name)) continue;
            t.put(new JSONObject().put("type", "function").put("function", new JSONObject()
                    .put("name", d.name)
                    .put("description", d.text)
                    .put("parameters", new JSONObject().put("type", "object")
                            .put("properties", new JSONObject()).put("additionalProperties", true))));
        }
        // Each definition's router family (ToolRouter), for the per-request list below.
        com.fadcam.ui.faditor.ai.actions.ActionRegistry<?> appRegistry =
                com.fadcam.ui.faditor.ai.actions.AppActions.registry();
        for (int i = 0; i < t.length(); i++) {
            JSONObject fn = t.getJSONObject(i).optJSONObject("function");
            if (fn == null) continue;
            String name = fn.optString("name");
            com.fadcam.ui.faditor.ai.actions.ActionSpec spec = reg.spec(name);
            if (spec == null) spec = appRegistry.spec(name);
            fam.put(name, ToolRouter.familyOf(name, spec == null ? null : spec.family));
        }
        TOOL_FAMILY = fam;
        TOOLS = t;
        return t;
    }

    /** Each tool's router family, filled with {@link #TOOLS}. */
    @Nullable private static volatile java.util.Map<String, String> TOOL_FAMILY;

    /**
     * The tools this request is sent with: the families it needs (ToolRouter) plus more_tools to
     * load others. Measured 10-16: all ~100 tools were 83% of every request.
     */
    @NonNull
    static JSONArray nativeTools(@NonNull java.util.Set<String> families) throws Exception {
        JSONArray all = nativeTools();
        java.util.Map<String, String> fam = TOOL_FAMILY;
        JSONArray out = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            JSONObject def = all.getJSONObject(i);
            JSONObject fn = def.optJSONObject("function");
            String f = fn == null || fam == null ? ToolRouter.CORE : fam.get(fn.optString("name"));
            if (f == null || families.contains(f)) out.put(def);
        }
        out.put(new JSONObject(ToolRouter.moreToolsJson()));
        return out;
    }

    /**
     * As {@link #nativeTools(java.util.Set)}, fitted to a small model's budget (BOT-3, PromptBudget).
     * An unlimited budget returns exactly the list above. Otherwise the tools of the families this
     * request asked for are kept (descriptions cut only as a last resort), the older core tools are
     * shortened or dropped, least relevant first, and more_tools names what was left out.
     */
    @NonNull
    static JSONArray nativeTools(@NonNull java.util.Set<String> families, @NonNull String request,
                                 @NonNull PromptBudget.Budget budget) throws Exception {
        JSONArray full = nativeTools(families);
        if (budget.unlimited) return full;
        java.util.Map<String, String> fam = TOOL_FAMILY;
        int last = full.length() - 1;   // more_tools is always last, always kept
        JSONObject more = full.getJSONObject(last);
        List<PromptBudget.Candidate> cands = new ArrayList<>();
        for (int i = 0; i < last; i++) {
            JSONObject def = full.getJSONObject(i);
            JSONObject fn = def.optJSONObject("function");
            String name = fn == null ? "" : fn.optString("name");
            String f = fam == null ? null : fam.get(name);
            boolean chosen = f != null && !ToolRouter.CORE.equals(f) && families.contains(f);
            cands.add(new PromptBudget.Candidate(name, fn == null ? "" : fn.optString("description"),
                    def.toString().length(), chosen));
        }
        PromptBudget.Plan plan = PromptBudget.plan(cands, request, budget, more.toString().length());
        JSONArray out = new JSONArray();
        for (int i = 0; i < last; i++) {
            PromptBudget.Fate fate = plan.fates.get(i);
            if (fate == PromptBudget.Fate.DROP) continue;
            JSONObject def = full.getJSONObject(i);
            if (fate == PromptBudget.Fate.SHORT) {
                def = new JSONObject(def.toString());   // a copy: the cached list stays whole
                PromptBudget.Candidate c = cands.get(i);
                def.getJSONObject("function").put("description", PromptBudget.shorten(c.description, c.protectedTool));
            }
            out.put(def);
        }
        String note = PromptBudget.droppedNote(plan.dropped(cands));
        if (!note.isEmpty()) {
            JSONObject fn = more.getJSONObject("function");
            fn.put("description", fn.optString("description") + note.replace("\"", "'"));
        }
        out.put(more);
        return out;
    }

    private static final class Completion {
        /** Native tool calls in the reply, in order (empty when it called none). */
        final List<ToolCall> calls = new ArrayList<>();
        /** What the service said this reply used; -1 = it didn't say. */
        long tokens = -1;
        double cost = -1;

        void usage(@Nullable JSONObject u) {
            if (u == null) return;
            long t = u.optLong("total_tokens", u.optLong("prompt_tokens", 0) + u.optLong("completion_tokens", 0));
            if (t > 0) tokens = t;
            if (u.has("cost") && !u.isNull("cost")) cost = u.optDouble("cost", -1);
        }
        String text = "";
        @Nullable String servedModel;
        /** The service ended the reply on purpose ([DONE] or a finish_reason). */
        boolean ended;
        /** finish_reason, when it said ("stop", "tool_calls", "length"…). */
        @Nullable String finishReason;

        /** The reply stopped part-way (length cap, or the stream just ended): its calls may be cut. */
        boolean cutOff() {
            return "length".equals(finishReason) || !ended;
        }
        /** What to show instead of a reply, or null when it worked. */
        @Nullable String error;
    }

    /** OpenRouter's free router: picks any free model that can do the request (tools, pictures). */
    static final String FREE_ROUTER = "openrouter/free";

    private static final String PLAN_SHOWN = "Here's my plan. Tap Go ahead, or tell me what to change.";

    /**
     * Plans waiting for Go ahead, by project. The chat's saved messages are words only, so a plan
     * card vanished when the chat was closed and reopened, leaving "Tap Go ahead" with nothing to
     * tap (Note 9, 2026-10-15). Any new request for the project replaces it.
     */
    private static final java.util.Map<String, Plan> PENDING = new java.util.concurrent.ConcurrentHashMap<>();

    /** The plan for this project still waiting for an answer, or null. */
    @Nullable
    public static Plan pendingPlan(@Nullable String projectId) {
        return projectId == null ? null : PENDING.get(projectId);
    }

    /**
     * The last Director run's changes, by project, for the Review card after Show me or a reopen
     * (it vanished on the phone the moment Show me opened the editor, 2026-10-15). {@code end} is
     * the project as the run (or the last Undo from here) left it: Undo from here refuses once the
     * project has moved on, because putting back an old snapshot would also erase the person's
     * own edits made since.
     */
    private static final class Review {
        final List<Change> changes;
        volatile int revertedFrom;
        @Nullable volatile String end;

        Review(@NonNull List<Change> changes, @Nullable String end) {
            this.changes = new ArrayList<>(changes);
            this.revertedFrom = changes.size();
            this.end = end;
        }
    }

    private static final java.util.Map<String, Review> REVIEWS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The last Director run's changes for this project, or null. */
    @Nullable
    public static List<Change> pendingReview(@Nullable String projectId) {
        Review r = projectId == null ? null : REVIEWS.get(projectId);
        return r == null ? null : r.changes;
    }

    /** Rows from this index on were already put back (grey them); the size when none were. */
    public static int reviewRevertedFrom(@Nullable String projectId) {
        Review r = projectId == null ? null : REVIEWS.get(projectId);
        return r == null ? Integer.MAX_VALUE : r.revertedFrom;
    }

    /** The project's own name, which comes before anything nested: a rename is not a change his Undo would take along. */
    private static final java.util.regex.Pattern PROJECT_NAME =
            java.util.regex.Pattern.compile("\\A(\\{[^{\\[]*?)\"name\"\\s*:\\s*\"(?:[^\"\\\\]|\\\\.)*+\"\\s*,?");

    /** The project's save stamp: a plain re-save (the editor on resume) changes nothing else. */
    private static final java.util.regex.Pattern SAVE_STAMP = java.util.regex.Pattern.compile("\"lastModified\"\\s*:\\s*\\d+\\s*,?");

    @Nullable
    static String fingerprint(@Nullable String json) {
        if (json == null) return null;
        String s = SAVE_STAMP.matcher(PROJECT_NAME.matcher(json).replaceFirst("$1")).replaceAll("");
        return s.length() + ":" + s.hashCode();
    }

    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"");

    /**
     * Ids present after a change but not before: what a tool ADDED. The older tools don't report
     * what they touched, so without this a Review row for "added a title" had no Show me
     * (Note 9, 2026-10-15).
     */
    @NonNull
    static List<String> addedIds(@NonNull String before, @NonNull String after) {
        java.util.Set<String> had = new java.util.HashSet<>();
        java.util.regex.Matcher m = ID.matcher(before);
        while (m.find()) had.add(m.group(1));
        List<String> out = new ArrayList<>();
        m = ID.matcher(after);
        while (m.find()) if (!had.contains(m.group(1)) && !out.contains(m.group(1))) out.add(m.group(1));
        return out;
    }

    /** "Not now" (or Go ahead): the plan has its answer. */
    public static void clearPendingPlan(@Nullable String projectId) {
        if (projectId != null) PENDING.remove(projectId);
    }

    /** The project as the person sees it now (the live editor's copy when it's open); null when unreadable. */
    @Nullable
    private static String liveSnapshot(@NonNull Context app, @NonNull String projectId) {
        try {
            JoybotStorage st = new JoybotStorage(app);
            com.fadcam.ui.faditor.model.FaditorProject p = st.load(projectId);
            return p == null ? null : st.toJson(p);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Review's "Undo from here": puts the project back as it was just before {@code change}; that
     * change and every later one go. Written through the editor when it's open, so it is one undo
     * step there too ("Joybot: put back before ..."). Call off the main thread.
     */
    @Nullable
    public static String revertTo(@NonNull Context context, @NonNull String projectId, @NonNull Change change) {
        final String cant = "I couldn't put that back. The editor's undo button still can.";
        if (!change.canRevert()) return cant;
        Context app = context.getApplicationContext();
        Review r = REVIEWS.get(projectId);
        if (r != null && r.end != null && !r.end.equals(fingerprint(liveSnapshot(app, projectId)))) {
            return "The project has changed since I finished, so putting it back now would also undo"
                    + " those newer edits. The editor's undo button can step back safely.";
        }
        try {
            String json = JobFile.read(change.before);
            JoybotStorage st = new JoybotStorage(app);
            com.fadcam.ui.faditor.model.FaditorProject p = json == null ? null : st.fromJson(json);
            com.fadcam.ui.faditor.model.FaditorProject now = st.load(projectId);
            if (p == null || now == null) return cant;
            p.setName(now.getName());   // renamed since: the name is the person's
            String label = "Joybot: put back before " + shortOf(change.said);
            if (!st.saveAs(p, label, UUID.randomUUID().toString())) return cant;   // a step back, not one of his changes
            AIChatState.signalModified(projectId, label);
            if (r != null) {
                int at = r.changes.indexOf(change);
                if (at >= 0) r.revertedFrom = Math.min(r.revertedFrom, at);
                r.end = fingerprint(liveSnapshot(app, projectId));
            }
            return null;
        } catch (Exception e) {
            FLog.e(TAG, "revert failed", e);
            return cant;
        }
    }

    /** A job the phone stopped mid-way (the app was killed), for "Carry on"; null when none. */
    @Nullable
    public static JobFile.Interrupted interrupted(@NonNull Context context) {
        return !LIVE.isEmpty() ? null : JobFile.find(context.getApplicationContext());
    }

    /**
     * This project's newest Joybot step, while the project is still as that step left it: what a chat opened again offers to
     * undo (the cards are not in the saved words, BOT2-m). Null when there is none or something changed since. Off the main thread.
     */
    @Nullable
    public static AIChatState.Step standingStep(@NonNull Context context, @NonNull String projectId) {
        AIChatState.Step s = AIChatState.peekStep(projectId);
        return s != null && !s.back && !s.gone && s.after != null && s.after.equals(fingerprint(liveSnapshot(context.getApplicationContext(), projectId))) ? s : null;
    }

    /**
     * The undo step of what the interrupted job had already changed, put back so the chat can offer it (BOT2-m); its name for
     * {@link Ask#resumes}. Null when it changed nothing, or the project has moved on since.
     */
    @Nullable
    public static String reviveStep(@NonNull Context context, @NonNull JobFile.Interrupted job) {
        Context app = context.getApplicationContext();
        return job.projectId == null ? null : JobFile.reviveStep(app, job.projectId, fingerprint(liveSnapshot(app, job.projectId)));
    }

    /**
     * Puts back the interrupted job's conversation so the next {@link #ask} carries on from it, and
     * forgets the file. The chat then asks with a "carry on" request as a Director run.
     */
    public static void restore(@NonNull Context context, @NonNull JobFile.Interrupted job) {
        List<JSONObject> h = history(job.key);
        synchronized (h) {
            h.clear();
            h.addAll(job.history);
        }
        JobFile.clear(context.getApplicationContext());
    }

    /** "Leave it": the interrupted job is dropped and not offered again. */
    public static void forgetInterrupted(@NonNull Context context) {
        JobFile.clear(context.getApplicationContext());
    }

    /** The project as the undo snapshot format; null when unreadable. */
    @Nullable
    private static String snapshot(@NonNull Context app, @NonNull String projectId) {
        // With its markers, so a marker-only request is a step and the chat's Undo takes it back (BOT1-d).
        String json = fileSnapshot(app, projectId);
        return json == null ? null : withMarks(app, projectId, json);
    }

    @NonNull
    private static String withMarks(@NonNull Context app, @NonNull String projectId, @NonNull String json) {
        return String.valueOf(ChatMarks.with(new com.fadcam.ui.faditor.project.ProjectStorage(app).projectDir(projectId), json));
    }

    /** The project's file as it reads back, without its markers: what a step's {@code after} is compared with. */
    @Nullable
    private static String fileSnapshot(@NonNull Context app, @NonNull String projectId) {
        try {
            com.fadcam.ui.faditor.project.ProjectStorage st = new com.fadcam.ui.faditor.project.ProjectStorage(app);
            com.fadcam.ui.faditor.model.FaditorProject p = st.load(projectId);
            return p == null ? null : st.toJson(p);
        } catch (Exception e) {
            return null;
        }
    }

    // ── words: what the person sees of a reply ───────────────────────────────

    /**
     * The words to show for a finished reply. The free router sometimes hands a turn to a
     * moderation model, whose whole answer is "User Safety: safe / Response Safety: safe" (seen on
     * the Note 9, 2026-10-14); that is never shown as Joybot speaking.
     */
    @NonNull
    public static String replyToShow(@NonNull String aiText) {
        String prose = proseOf(aiText);
        // Nothing but a step that couldn't be read: its code is never shown (BOT2-m).
        if (prose.isEmpty() && aiText.trim().startsWith("{")) return "I got muddled there, so nothing was done. Try asking that again.";
        String t = PlainTrouble.hideKeys(prose.isEmpty() ? aiText : prose).trim();
        if (looksLikeJunk(t)) return "Done.";
        // Ids are for tools, never for people (the persona says so; free models forget).
        return t.replaceAll("\\s*\\(id\\s*=\\s*[^)]*\\)", "")
                .replaceAll("\\bid\\s*=\\s*[0-9a-fA-F-]{8,}", "").trim();
    }

    /** A reply that says the project changed ("Done", "I've set…", "now ends at…"). */
    public static boolean claimsAChange(@NonNull String t) {
        String l = t.toLowerCase(Locale.US);
        String[] tells = {"done", "i've ", "i have ", "has been", "have been", "will end", "now ends",
                "will start", "now starts", "is now", "are now", "set the", "added", "removed",
                "trimmed", "moved", "applied", "updated", "changed"};
        for (String w : tells) if (l.contains(w)) return true;
        return false;
    }

    public static boolean looksLikeJunk(@NonNull String t) {
        String l = t.toLowerCase(Locale.US).trim();
        if (l.isEmpty() || l.equals("safe") || l.equals("unsafe")) return true;
        if (l.matches("(?s)^((user|response|prompt)\\s*safety\\s*:\\s*\\w+\\s*)+$")) return true;
        return l.startsWith("<|") || l.startsWith("[inst]");
    }

    /** What the person sees of a reply that contains a tool command: the words, never the JSON. */
    @NonNull
    public static String proseOf(@NonNull String soFar) {
        String t = soFar.trim();
        if (t.startsWith("{")) return "";
        int cut = -1;
        // Some models emit their own tool-call tokens before the JSON ("<dots_function_call>",
        // seen on the Note 9) — markup, never words for the person.
        for (String marker : new String[]{"{\"tool\"", "```", "{ \"tool\"", "<dots_function_call",
                "<tool_call", "<function", "<|"}) {
            int i = t.indexOf(marker);
            if (i >= 0 && (cut < 0 || i < cut)) cut = i;
        }
        if (cut < 0) return t;
        return t.substring(0, cut).trim();
    }

    /** A reply that is a tool command (JSON) shows as "Working..." while it streams, not as code. */
    @NonNull
    static String shownWhileStreaming(@NonNull String soFar) {
        String prose = proseOf(soFar);
        return prose.isEmpty() ? "Working…" : prose;
    }

    /**
     * The tool command in a reply, if there is one. Models are told to reply with ONLY the JSON,
     * and many add a sentence first ("Sure! {...}") or wrap it in a code fence; the old parser
     * then treated the whole reply as chat and the edit silently never happened.
     */
    @Nullable
    static JSONObject findToolCall(@NonNull String aiText) {
        String t = aiText.trim();
        int from = 0;
        while (true) {
            int i = t.indexOf('{', from);
            if (i < 0) return null;
            String obj = extractJsonObject(t.substring(i));
            if (obj == null) return null;
            try {
                JSONObject j = new JSONObject(obj);
                if (j.has("tool") && j.optString("tool", "").length() > 0) return j;
            } catch (Exception ignored) { }
            from = i + 1;
        }
    }

    /** First balanced {...} object in a string (tolerates newlines and quoted braces). */
    @Nullable
    public static String extractJsonObject(@NonNull String s) {
        int start = s.indexOf('{');
        if (start < 0) return null;
        int depth = 0;
        boolean inStr = false;
        char prev = 0;
        for (int i = start; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (inStr) {
                if (ch == '"' && prev != '\\') inStr = false;
            } else if (ch == '"') {
                inStr = true;
            } else if (ch == '{') {
                depth++;
            } else if (ch == '}') {
                depth--;
                if (depth == 0) return s.substring(start, i + 1);
            }
            prev = ch;
        }
        return null;
    }

    /** The service's error, said plainly; the free tier's limits get their own sentence. */
    @NonNull
    public static String friendlyApiError(@NonNull String raw) {
        return ServiceTrouble.plain(raw);
    }

    @NonNull
    public static String friendlyNetworkError(@NonNull IOException e) {
        String m = String.valueOf(e.getMessage());
        if (e instanceof java.net.UnknownHostException || m.contains("Unable to resolve host")) {
            return "I can't reach the AI service — check the internet, or the address in ⚙. "
                    + "The buttons below still work offline.";
        }
        if (com.fadcam.ui.faditor.ai.bridge.TalkClient.isRefusedHere(e)) {
            return "That address isn't protected, so this phone won't send your words to it over Wi-Fi, and nothing was sent. "
                    + "For an AI on your own computer, use a USB cable for now: run adb reverse there with its port, and put "
                    + "localhost with that port in ⚙ › Address.";
        }
        if (e instanceof java.net.SocketTimeoutException) {
            return "The AI service took too long to answer. Try again in a moment.";
        }
        return "I couldn't reach the AI service just now. Try again in a moment.";
    }

    /** The item a tool call was for (clip, item or element id), or null: lets the honesty note tell two items apart. */
    @Nullable
    static String targetOf(@Nullable JSONObject args) {
        if (args == null) return null;
        for (String k : new String[]{"id", "clip_id", "item_id", "element_id", "target"}) {
            String v = args.optString(k, "");
            if (!v.isEmpty()) return v;
        }
        return null;
    }

    /** The person's words, short, for a notification or a "you asked…" line. */
    @NonNull
    public static String shortOf(@NonNull String text) {
        String t = text.trim().replaceAll("\\s+", " ");
        return t.length() > 40 ? t.substring(0, 39).trim() + "…" : t;
    }

    @NonNull
    private static String clock(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** " fade handles: in 2.0s, out 2.0s", or "" when it has none. */
    @NonNull
    private static String fades(long in, long out) {
        if (in <= 0 && out <= 0) return "";
        return String.format(Locale.US, " fade handles: in %.1fs, out %.1fs", in / 1000.0, out / 1000.0);
    }

    private static void appendTranscript(@NonNull StringBuilder sb,
                                         @Nullable com.fadcam.ui.faditor.transcript.NamedTranscript nt,
                                         @NonNull List<com.fadcam.ui.faditor.transcript.NamedTranscript> all,
                                         @NonNull List<long[]> removed) {
        if (nt == null && !all.isEmpty()) nt = all.get(0);
        if (nt == null || nt.transcript == null) { sb.append("  (no transcript)\n"); return; }
        StringBuilder words = new StringBuilder();
        int kept = 0, fillers = 0;
        for (com.fadcam.ui.faditor.transcript.TranscriptWord w : nt.transcript.words) {
            if (Fillers.isCut(w.startMs, w.endMs, removed)) continue;
            if (w.struck || Fillers.isFiller(w.text)) { fillers++; continue; }
            kept++;
            if (words.length() < TRANSCRIPT_PREVIEW) words.append(w.text).append(' ');
        }
        sb.append("  Transcript (").append(nt.engine).append(", ").append(kept).append(" words, ")
                .append(fillers).append(" filler words still in): \"").append(words.toString().trim())
                .append(words.length() >= TRANSCRIPT_PREVIEW ? "…\" (get_transcript for all words with timings)" : "\"")
                .append('\n');
    }
}
