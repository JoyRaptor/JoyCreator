package com.fadcam.ui.faditor.ai;


import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;

import com.fadcam.ui.faditor.Studio;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.HelpBook;
import com.fadcam.ui.faditor.ai.joybot.JobFile;
import com.fadcam.ui.faditor.ai.joybot.JoybotAgent;
import com.fadcam.ui.faditor.ai.joybot.Idea;
import com.fadcam.ui.faditor.ai.joybot.IdeaEngine;
import com.fadcam.ui.faditor.ai.joybot.IdeaMemory;
import com.fadcam.ui.faditor.ai.joybot.JoybotChatViews;
import com.fadcam.ui.faditor.links.LinkNames;
import com.fadcam.ui.faditor.ai.joybot.JoybotJobs;
import com.fadcam.ui.faditor.ai.joybot.JoybotPictures;
import com.fadcam.ui.faditor.ai.joybot.ModelCatalog;
import com.fadcam.ui.faditor.ai.joybot.ModelPicker;
import com.fadcam.ui.faditor.ai.joybot.JoybotPulse;
import com.fadcam.ui.faditor.ai.joybot.JoybotVoice;
import com.fadcam.ui.faditor.ai.joybot.ProjectFactsReader;
import com.fadcam.ui.faditor.ai.joybot.Recipe;
import com.fadcam.ui.faditor.ai.joybot.RecipeStore;
import com.fadcam.ui.faditor.ai.joybot.SlideFlow;
import com.fadcam.ui.lobby.JoybotView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import com.fadcam.ui.dialogkit.DialogKind;


/**
 * AI Assistant chat shell for Faditor.
 *
 * <p>Connects to an OpenRouter-compatible API endpoint. When no API key is
 * configured, it falls back to a simple offline helper with FAQ and feature
 * shortcuts so the chat surface is always useful.</p>
 *
 * <p>This is the entry point for the "AI as editor assistant" vision:
 * the chat can answer questions about the app, suggest edits, and (later)
 * emit EditScripts that Joy Creator validates and applies.</p>
 */
public final class ChatPane extends android.content.ContextWrapper {

    // ── where the chat lives (TAB-1 K7b) ───────────────────────────────────────
    // One chat, two homes: its own screen (ChatAssistantActivity: a phone held upright, the floating card, the rooms
    // not moved yet) or a view inside a room on a wide window, so the work beside it stays touchable (Studio first).
    // This class is the chat; the home gives it a view root and a Host, and passes on its lifecycle and results.

    /** What the chat needs from the screen it lives in. */
    public interface Host {
        /** Take the chat away: it has finished closing. */
        void close();

        /** In a room: it begins to close (Joybot flies home while the panel folds); {@link #close} follows. */
        default void leaves() { }

        /** True when the chat is a view inside a room the person keeps working in, beside it. */
        boolean inRoom();

        /** In a room: Joybot changed something (a step finished): pick up what he left for the room. */
        default void afterStep() { }

        /** In a room: the playhead now, ms, or null to use the one the chat was opened with. */
        @Nullable default Long playheadMs() { return null; }

        /** In a room: what is selected now (a layer item, else the spine clip), or null for nothing. */
        @Nullable default String selectedId() { return null; }

        /** In a room: true when the room has this project open (so going "to" it is staying here). */
        default boolean hasProject(@Nullable String projectId) { return false; }
    }

    private static final int RESULT_OK = android.app.Activity.RESULT_OK;

    private final android.app.Activity act;
    private final View root;
    private final Intent intent;
    private final Host host;
    private boolean destroyed;

    /**
     * {@code root} is the inflated {@code R.layout.activity_chat_assistant} ({@code R.id.chat_root}), already attached to
     * {@code act}'s window; {@code intent} carries the chat's extras. Call {@link #create} next.
     */
    public ChatPane(@NonNull android.app.Activity act, @NonNull View root, @NonNull Intent intent, @NonNull Host host) {
        super(act);
        this.act = act;
        this.root = root;
        this.intent = intent;
        this.host = host;
    }

    /** True for a request code the chat started (voice, picture, microphone), so a room can pass its result on. */
    public static boolean owns(int requestCode) {
        return requestCode == VOICE_REQUEST_CODE || requestCode == IMAGE_PICK_REQUEST_CODE
                || requestCode == MIC_PERMISSION_REQUEST || requestCode == VIDEO_PICK_REQUEST_CODE || requestCode == FILE_PICK_REQUEST_CODE;
    }

    /** True when the chat is a view inside a room (see {@link Host#inRoom}). */
    public boolean inRoom() { return host.inRoom(); }

    @NonNull public View root() { return root; }

    // What the chat's code asked of its Activity, answered by the screen it lives in.

    private <T extends View> T findViewById(int id) { return root.findViewById(id); }

    private void runOnUiThread(@NonNull Runnable r) { act.runOnUiThread(r); }

    @NonNull private Intent getIntent() { return intent; }

    private boolean isFinishing() { return closed || act.isFinishing(); }

    private boolean isDestroyed() { return destroyed || act.isDestroyed(); }

    private void startActivityForResult(@NonNull Intent i, int requestCode) {
        try {
            act.startActivityForResult(i, requestCode);
        } catch (android.content.ActivityNotFoundException e) {   // a phone with its file picker switched off
            addBotMessage("This phone has nothing that can do that. If the Files app is turned off, turn it on and try again.");
        }
    }

    private void requestPermissions(@NonNull String[] permissions, int requestCode) {
        androidx.core.app.ActivityCompat.requestPermissions(act, permissions, requestCode);
    }

    private void overridePendingTransition(int enter, int exit) {
        if (!host.inRoom()) act.overridePendingTransition(enter, exit);
    }

    /** The playhead now (in a room) or as the chat was opened, ms; {@code fallback} without one. */
    private long playheadMs(long fallback) {
        Long live = host.playheadMs();
        return live != null ? live : getIntent().getLongExtra(EXTRA_PLAYHEAD_MS, fallback);
    }

    /** What is selected now (in a room) or as the chat was opened. */
    @Nullable
    private String selectedId() {
        return host.inRoom() ? host.selectedId() : getIntent().getStringExtra(EXTRA_SELECTED_ID);
    }

    /**
     * After "Show me", "Show me how", the moments list or a bring-in: in a room the chat stays open and the room
     * picks it up now; on its own screen the chat closes so the room behind it picks it up as it comes back.
     */
    private void handToRoom() {
        if (host.inRoom()) host.afterStep(); else finish();
    }

    private static final String TAG = "ChatAssistant";

    public static final String EXTRA_PROJECT_ID = "chat_project_id";
    /** Where Joybot was opened from: an {@link IdeaEngine.Room} name ("LOBBY", "STUDIO", …). */
    public static final String EXTRA_ROOM = "chat_room";
    /** Open with the AI settings dialog showing (the Settings hub's "AI and Joybot" row). */
    public static final String EXTRA_OPEN_SETTINGS = "chat_open_settings";
    /** Id of what was selected in the editor (a layer item, else the spine clip), or absent. */
    public static final String EXTRA_SELECTED_ID = "chat_selected_id";
    /** True when he was tapped while glowing: open by saying the idea he had. */
    public static final String EXTRA_FROM_PULSE = "chat_from_pulse";
    /** Words put in the message box ready to finish (nothing is sent), e.g. "Add image", then Generate. */
    public static final String EXTRA_STARTER_TEXT = "chat_starter_text";
    /** Debug builds only: send the starter text at once (the phone checks' debug door). */
    public static final String EXTRA_SEND_STARTER = "chat_send_starter";
    /** Debug builds only: the help book answers first even with an AI connected (help sweep on a phone). */
    public static final String EXTRA_HELP_FIRST = "chat_help_first";

    // ── Joybot's own parts of the chat (plan B2) ──────────────────────────────
    private JoybotView actor;
    private android.widget.HorizontalScrollView chipsScroll;
    private LinearLayout chipsRow;
    private TextView stopButton;
    private IdeaEngine.Room room = IdeaEngine.Room.STUDIO;
    /** Connecting an AI by talking (BOT-6): holds a pasted key only until it is checked. */
    private com.fadcam.ui.faditor.ai.joybot.SetupFlow setupFlow;
    /** BOT-6 talk half: setting up, and talking to, the AI on the person's computer. */
    private com.fadcam.ui.faditor.ai.joybot.TalkFlow talkFlow;
    @Nullable private com.fadcam.ui.faditor.ai.bridge.TalkClient talkClient;
    /** The computer's AI has been told where the person is (once per client). */
    private boolean talkNoted;
    /** A message is with the computer's AI now (Stop cuts it). */
    private boolean talkWaiting;
    @Nullable private LinearLayout talkBar;
    /** The typing box's own input type, put back after it took a key (password-style, no suggestions). */
    private int chatInputType = -1;
    private IdeaMemory ideaMemory;
    @Nullable private IdeaEngine.Offer currentOffer;
    /** The best idea shown this visit, and whether it was tapped: two ignores make it quiet. */
    @Nullable private String shownBestId;
    private boolean bestTapped;
    /** Joybot is answering or working: the Stop button shows and the idea buttons wait. */
    private volatile boolean busy;
    private volatile boolean cancelled;
    @Nullable private SlideFlow slideFlow;
    /** The undo-history label for the request in flight, and whether it has parked its step. */
    private volatile String requestLabel = "Joybot";
    private volatile boolean requestStepPushed;
    /** The request a card applied by hand is written down under. */
    private volatile String requestToken = "";
    /** The card showing each live Joybot step, so "undo that" can retire the right one. */
    private final java.util.Map<AIChatState.Step, JoybotChatViews.Card> cardForStep =
            new java.util.IdentityHashMap<>();
    /** The opener last said per project, so reopening the chat doesn't repeat itself. */
    private static final java.util.Map<String, String> LAST_OPENER = new java.util.HashMap<>();

    private static final String PREF_MODEL = "ai_model";
    private static final String PREF_PROVIDER = "ai_provider";

    /** The free router: a new user's first experience costs nothing. They pick a paid model later. */
    private static final String DEFAULT_MODEL = "openrouter/free";

    private LinearLayout messagesContainer;
    private EditText inputField;
    private ImageButton sendButton;
    private ScrollView scrollContainer;
    private LinearLayout tickerContainer;
    private TextView modelLabel;
    private final List<View> messageViews = new ArrayList<>();

    // Status bar UI
    private View statusBar;
    private TextView statusText;
    private TextView statusPercent;
    private ProgressBar statusSpinner;
    private ProgressBar statusProgress;
    private LinearLayout checklistContainer;
    private final Handler statusHandler = new Handler(Looper.getMainLooper());
    private final Runnable hideStatusRunnable = () -> statusBar.setVisibility(View.GONE);

    private String apiKey;
    /** A picture attached and waiting for the person to say what to do with it ("data:" URL). */
    @Nullable private String stagedImage;
    private int stagedW, stagedH;
    private String model;
    private String projectId;
    /** BOT-7: in the lobby, the last project the person had open (named, never worked on unasked). */
    @Nullable private String lastProjectId;

    private final ExecutorService aiExecutor = Executors.newSingleThreadExecutor();

    // Static message log — survives Activity recreation so the user sees
    // their conversation when they reopen the chat. Capped at 200 entries
    // to prevent unbounded memory growth.
    private static final int MAX_MESSAGE_LOG = 200;
    /** Each conversation's shown messages ([role, text]), by {@link JoybotAgent#conversationKey}. */
    private static final java.util.Map<String, List<String[]>> MESSAGE_LOGS = new java.util.HashMap<>();
    /** This screen's conversation's shown messages (set in onCreate). */
    private List<String[]> messageLog = new ArrayList<>(); // [role, text]

    // Static conversation history — survives Activity recreation so the
    // conversation persists while the app is open, even if the user closes
    // and reopens the chat window.
    // It lives in JoybotAgent: a request the model is carrying out outlives this screen.
    // Each project (or room, with none open) has its own (JoybotAgent.history): a request still
    // running for one project never talks into another's chat (audit 2026-10-18 J4).
    private List<JSONObject> conversationHistory = new ArrayList<>();
    /** This screen's conversation ({@link JoybotAgent#conversationKey}). */
    private String chatKey = "";
    /** P070: the project's remembered turns from its folder, added after the fresh system prompt; then null. */
    private List<JSONObject> keptTurns;

    /** Close the chat: it closes the way it opened (ChatArrival), then its host takes it away. */
    public void finish() {
        if (closed) return;
        if (arrival != null && !reallyFinishing && arrival.close(() -> { reallyFinishing = true; finish(); })) {
            host.leaves();
            return;
        }
        closed = true;
        // Closed: his button may open a new chat at once (onDestroy can come seconds later for a see-through screen).
        AIChatState.chatActive = false;
        host.close();
    }

    /** True once {@link #finish} has run to its end. */
    public boolean closed() { return closed; }

    /** From {@link #finish} on, his flight home and the folding included: what is pressed now is meant for the room under it. */
    public boolean leaving() { return closed || arrival != null && arrival.closing(); }

    private boolean closed;

    /** How the chat opens and Joybot arrives (owner's picks, 15 Nov 2026). */
    @Nullable private com.fadcam.ui.lobby.arrival.ChatArrival arrival;
    private boolean reallyFinishing;

    public void onConfigurationChanged(@NonNull android.content.res.Configuration c) {
        if (arrival != null) arrival.onConfigurationChanged();
    }

    /** Set the chat up on its views (the host has put {@code R.layout.activity_chat_assistant} in place). */
    public void create(@Nullable Bundle savedInstanceState) {

        projectId = getIntent().getStringExtra(EXTRA_PROJECT_ID);
        if (projectId != null && projectId.isEmpty()) projectId = null;
        try {
            String r = getIntent().getStringExtra(EXTRA_ROOM);
            if (r != null) room = IdeaEngine.Room.valueOf(r);
        } catch (IllegalArgumentException ignored) { }
        // BOT-7 (owner 11-15): in the lobby no project is open. The lobby hands over its newest
        // project; Joybot only NAMES it ("in the last project you had open?") and never works on
        // it unseen. Its job there is to guide, tour, create and find.
        // The Library is the same: he used to work on the newest project there, with a list of recordings on screen (12-23).
        if (noProjectRoom() && projectId != null) {
            lastProjectId = projectId;
            projectId = null;
        }
        readLastProject(null);
        ideaMemory = new IdeaMemory(this);
        com.fadcam.ui.faditor.ai.joybot.TipUsage.openedIn(this, room);
        // The conversation is kept while the app is open, one per project (or room): opening
        // Joybot about a different project shows that project's talk, never the last one's.
        chatKey = JoybotAgent.conversationKey(projectId, room);
        conversationHistory = JoybotAgent.history(chatKey);
        synchronized (MESSAGE_LOGS) {
            List<String[]> log = MESSAGE_LOGS.get(chatKey);
            if (log == null) {
                log = new ArrayList<>();
                MESSAGE_LOGS.put(chatKey, log);
            }
            messageLog = log;
        }
        // P070: a project's chat is kept in its folder, so it is there again after the app restarts.
        if (projectId != null && messageLog.isEmpty() && conversationHistory.isEmpty()) {
            ChatKeep.Kept kept = ChatKeep.load(new com.fadcam.ui.faditor.project.ProjectStorage(this).projectFolder(projectId));
            synchronized (messageLog) { messageLog.addAll(kept.shown); }
            if (!kept.remembered.isEmpty()) keptTurns = kept.remembered;
        }

        AIChatState.chatActive = true;

        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(this);
        apiKey = AiKey.get(this);
        model = prefs.sharedPreferences.getString(PREF_MODEL, DEFAULT_MODEL);

        initViews();
        initSystemPrompt();
        setupFlow = new com.fadcam.ui.faditor.ai.joybot.SetupFlow(setupHost());
        talkFlow = new com.fadcam.ui.faditor.ai.joybot.TalkFlow(talkHost());
        refreshTalkBar();
        if (savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_OPEN_SETTINGS, false)) {
            inputField.post(this::showSettingsDialog);
        }
        String starter = savedInstanceState == null ? getIntent().getStringExtra(EXTRA_STARTER_TEXT) : null;
        if (starter != null && inputField.getText().length() == 0) {
            inputField.setText(starter);
            inputField.setSelection(inputField.getText().length());
            inputField.requestFocus();
        }

        // Restore previous messages if returning to an existing conversation
        if (!messageLog.isEmpty()) {
            restoreMessages();
        } else {
            showWelcome();
        }
        tellIfKeyNotKept();
        // Debug door only (RoomDoor --es ask "..."): the starter is sent as if typed, so a phone check asks a question
        // without reading the screen, and reads Joybot's answer from the log (tag JoybotHelp).
        if (starter != null && com.fadcam.BuildConfig.DEBUG && getIntent().getBooleanExtra(EXTRA_SEND_STARTER, false)) {
            inputField.postDelayed(this::sendMessage, 400L);
        }

        // Check if a job was running before process death
        AIJobStore jobStore = new AIJobStore(this);
        if (jobStore.isJobActive() && !jobStore.isStale()) {
            String task = jobStore.getTaskDescription();
            int progress = jobStore.getProgress();
            showStatusProgress(task != null ? task : "Resuming...", progress);
            addBotMessage("A background AI job was interrupted. The service is still running — "
                    + "your progress (" + progress + "%) has been preserved.");
        } else if (jobStore.isJobActive()) {
            jobStore.clearJob();
        }

        setupActor();
        JoybotJobs.attach(jobListener);
        if (JoybotJobs.isRunning(projectId)) {   // this film's: another film's job never leaves this chat waiting
            setBusy(true);
            actor.setMood(JoybotView.Mood.WORK);
            showStatus("Still working…");
        }
        // A request the model is carrying out keeps going with the chat closed: pick it back up.
        JoybotAgent.attach(agentListener);
        JoybotAgent.Ask running = JoybotAgent.liveFor(chatKey);
        if (running != null) {
            waitingOnAgent = true;
            setBusy(true);
            actor.setMood(JoybotView.Mood.WORK);
            // His answer was already coming in: the same bubble goes on, or the half of it stood above the whole.
            String[] newest = messageLog.isEmpty() ? null : messageLog.get(messageLog.size() - 1);
            if (newest == null || !"bot".equals(newest[0])) {
                addBotMessage("Still working on \u201c" + JoybotAgent.shortOf(running.text) + "\u201d\u2026");
            }
        }
        showFinishedWhileAway();
        if (!offerProduction()) offerCarryOn();
        offerLastUndo();
        offerBringIn();
        offerCarried();
        // A plan still waiting for Go ahead: its card isn't in the saved words, so show it again.
        JoybotAgent.Plan waitingPlan = JoybotAgent.pendingPlan(projectId);
        if (waitingPlan != null && !planCardShown && JoybotAgent.liveFor(chatKey) == null) addPlanCard(waitingPlan);
        // The last Director run's Review: Show me opens the editor and closes this screen, and the
        // card is not in the saved words, so bring it back (rows already put back stay grey).
        List<JoybotAgent.Change> lastReview = JoybotAgent.pendingReview(projectId);
        if (lastReview != null && !reviewCardShown && projectId != null && JoybotAgent.liveFor(chatKey) == null) {
            addReviewCard(projectId, lastReview);
        }
        showBridgeTrails();
        roomCard = new RoomCard(this, room, messagesContainer, scrollContainer, this::finish);
        roomCard.show(null);
        refreshIdeas(true);
    }

    /** BOT-g1: what the room keeps behind his badge (JoyBrush's settings and files, Avatar Studio's tips), in the conversation. */
    private RoomCard roomCard;

    /** A chat opened again, or made anew by the phone, shows its old words but not its cards: the newest change's Undo comes back. */
    private void offerLastUndo() {
        if (projectId == null || AIChatState.peekStep(projectId) == null) return;
        final String pid = projectId;
        aiExecutor.execute(() -> {
            AIChatState.Step step = JoybotAgent.standingStep(this, pid);
            runOnUiThread(() -> {
                if (step == null || isFinishing() || isDestroyed() || cardForStep.containsKey(step) || AIChatState.peekStep(pid) != step) return;
                addUndoRow(step);
            });
        });
    }

    private void restoreMessages() {
        // Copy to avoid ConcurrentModificationException if the background
        // AI thread modifies messageLog while we're iterating.
        List<String[]> snapshot;
        synchronized (messageLog) {
            snapshot = new ArrayList<>(messageLog);
            // Replaying re-logs every message, so the log starts empty: it used to be replayed ON
            // TOP of itself and doubled at every reopen (two "Hi, I'm Joybot" on the Note 9).
            messageLog.clear();
        }
        // Closed (or the phone made the screen anew) before he had an answer: that empty "Thinking…" is not a message, and
        // stood above the real answer for good. A live request says "Still working on…" below (BOT2-m).
        snapshot.removeIf(m -> "bot".equals(m[0]) && isWaitingWords(m[1]));
        for (String[] msg : snapshot) {
            if ("user".equals(msg[0])) {
                addUserMessage(msg[1]);
            } else if ("tool".equals(msg[0])) {
                addToolResultMessage(msg[1]);   // a quiet tool line again, not a speech bubble
            } else if (msg.length > 2 && msg[2] != null) {
                addBotMessageIn(msg[1], msg[2]);   // BOT-7: it keeps the room colour it was said in
            } else {
                addBotMessage(msg[1]);
            }
        }
    }

    private void initViews() {
        messagesContainer = findViewById(R.id.chat_messages);
        inputField = findViewById(R.id.chat_input);
        sendButton = findViewById(R.id.chat_send);
        // BOT-7 (split agreed with the sprites lane 11-15): the send arrow wears Joybot's colours in
        // the lobby and the room's inside a room.
        if (sendButton instanceof android.widget.ImageView) {
            com.fadcam.ui.faditor.ai.joybot.RoomTint.send((android.widget.ImageView) sendButton,
                    com.fadcam.ui.faditor.ai.joybot.RoomTint.forRoom(this, com.fadcam.ui.faditor.ai.joybot.RoomColours.home(room)));
        }
        scrollContainer = findViewById(R.id.chat_scroll);
        tickerContainer = findViewById(R.id.chat_ticker);
        rebuildTicker();

        statusBar = findViewById(R.id.chat_status_bar);
        statusText = findViewById(R.id.chat_status_text);
        statusPercent = findViewById(R.id.chat_status_percent);
        statusSpinner = findViewById(R.id.chat_status_spinner);
        statusProgress = findViewById(R.id.chat_status_progress);
        checklistContainer = findViewById(R.id.chat_checklist);

        sendButton.setOnClickListener(v -> sendMessage());
        findViewById(R.id.chat_back).setOnClickListener(v -> finish());

        modelLabel = findViewById(R.id.chat_model_label);
        modelLabel.setOnClickListener(v -> showModelSwitcher());
        androidx.appcompat.widget.TooltipCompat.setTooltipText(modelLabel,
                "Switch between your starred models, or find more");
        updateModelLabel();

        ImageButton btnAttach = findViewById(R.id.chat_attach);
        btnAttach.setOnClickListener(v -> showAttachChooser());

        ImageButton btnSettings = findViewById(R.id.chat_settings);
        btnSettings.setOnClickListener(v -> showSettingsDialog());
        ImageButton btnAiApps = findViewById(R.id.chat_ai_apps);
        btnAiApps.setOnClickListener(v -> showAiApps());
        androidx.appcompat.widget.TooltipCompat.setTooltipText(btnAiApps,
                getString(R.string.ai_apps_tip));

        ImageButton btnMic = findViewById(R.id.chat_mic);
        voice = new JoybotVoice(this);
        addReadAloudToggle();
        // Dictation: tap to talk, words collect across pauses, tap again to stop. Never sends.
        btnMic.setOnClickListener(v -> toggleDictation());
        // Hold the mic: say it and it sends itself when you stop talking, and hands-free turns on.
        btnMic.setOnLongClickListener(v -> { dictateAndSend(); return true; });

        actor = findViewById(R.id.chat_actor);
        chipsScroll = findViewById(R.id.chat_chips_scroll);
        chipsRow = findViewById(R.id.chat_chips);
        chipsRow.post(takeAgain);
        stopButton = findViewById(R.id.chat_stop);
        stopButton.setOnClickListener(v -> stopWorking());

        // Every button says what it does when pointed at (owner rule: stylus and mouse users
        // learn the app by hovering).
        androidx.appcompat.widget.TooltipCompat.setTooltipText(sendButton, "Send your message to Joybot");
        androidx.appcompat.widget.TooltipCompat.setTooltipText(btnMic,
                "Talk instead of typing: tap to start, tap again to stop, then press Send. "
                        + "Hold it to talk hands-free: it sends itself when you stop talking");
        androidx.appcompat.widget.TooltipCompat.setTooltipText(btnAttach, "Show Joybot a picture or the frame you're on");
        androidx.appcompat.widget.TooltipCompat.setTooltipText(btnSettings, "AI service, key and model");
        androidx.appcompat.widget.TooltipCompat.setTooltipText(findViewById(R.id.chat_back), "Close Joybot");
        androidx.appcompat.widget.TooltipCompat.setTooltipText(stopButton, "Stop what Joybot is doing");

    }

    /** The settings column in a scroller: with the arrival choices it is taller than a phone held sideways. */
    @NonNull
    private View scrolling(@NonNull View column) {
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(column);
        return sv;
    }

    /** Resolve a theme color attribute (e.g. colorPrimary) so icon tints genuinely follow the theme. */
    private int resolveThemeColor(int attrResId) {
        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(attrResId, tv, true);
        return tv.data;
    }

    /** Show the status bar with a tool name. Auto-hides after 3s when idle. */
    private void showStatus(@NonNull String tool) {
        runOnUiThread(() -> {
            statusBar.setVisibility(View.VISIBLE);
            statusSpinner.setVisibility(View.VISIBLE);
            statusText.setText("🔧 " + tool);
            statusPercent.setText("");
            statusProgress.setVisibility(View.GONE);
            checklistContainer.setVisibility(View.GONE);
            statusHandler.removeCallbacks(hideStatusRunnable);
        });
    }

    /** Show status with a progress percentage (0-100, -1 = indeterminate). */
    private void showStatusProgress(@NonNull String tool, int percent) {
        runOnUiThread(() -> {
            statusBar.setVisibility(View.VISIBLE);
            statusSpinner.setVisibility(View.GONE);
            statusText.setText("🔧 " + tool);
            if (percent >= 0) {
                statusPercent.setText(percent + "%");
                statusProgress.setVisibility(View.VISIBLE);
                statusProgress.setProgress(percent);
            } else {
                statusPercent.setText("");
                statusProgress.setVisibility(View.VISIBLE);
                statusProgress.setIndeterminate(true);
            }
            statusHandler.removeCallbacks(hideStatusRunnable);
        });
    }

    /** Show a task checklist for multi-step AI jobs. */
    private void showChecklist(@NonNull String[] tasks) {
        runOnUiThread(() -> {
            checklistContainer.setVisibility(View.VISIBLE);
            checklistContainer.removeAllViews();
            for (int i = 0; i < tasks.length; i++) {
                TextView item = new TextView(this);
                item.setText("☐ " + tasks[i]);
                item.setTextColor(Studio.INK_FAINT);
                item.setTextSize(12);
                item.setPadding(0, 2, 0, 2);
                item.setTag(i);
                checklistContainer.addView(item);
            }
        });
    }

    /** Mark a checklist item as done. */
    private void checkChecklistItem(int index, boolean done) {
        runOnUiThread(() -> {
            if (index < checklistContainer.getChildCount()) {
                TextView item = (TextView) checklistContainer.getChildAt(index);
                item.setText((done ? "☑ " : "☐ ") + item.getText().subSequence(2, item.getText().length()));
                item.setTextColor(done ? Studio.GO : Studio.INK_FAINT);
            }
        });
    }

    /** Hide the status bar after a delay. */
    private void hideStatus() {
        runOnUiThread(() -> {
            statusSpinner.setVisibility(View.GONE);
            statusText.setText(com.fadcam.R.string.chat_status_done);
            statusHandler.postDelayed(hideStatusRunnable, 2000);
        });
    }

    private void markChecklistFromTask(@NonNull String task) {
        String lower = task.toLowerCase();
        if (lower.contains("vosk")) checkChecklistItem(0, true);
        else if (lower.contains("whisper")) checkChecklistItem(1, true);
        else if (lower.contains("silence")) checkChecklistItem(2, true);
        else if (lower.contains("synthes")) checkChecklistItem(3, true);
        else if (lower.contains("filler") || lower.contains("cutting")) checkChecklistItem(4, true);
    }

    private AIToolExecutor createExecutor() {
        return new AIToolExecutor(this, projectId, (task, percent) -> {
            runOnUiThread(() -> {
                showStatusProgress(task, percent);
                markChecklistFromTask(task);
            });
        });
    }

    private static int clampPercent(int percent) {
        return Math.max(0, Math.min(100, percent));
    }

    private static final int VOICE_REQUEST_CODE = 0x4A01;
    private static final int IMAGE_PICK_REQUEST_CODE = 0x4A02;
    /** W1-P071: a video (seen as a contact sheet) and a sound or any file (kept in the Library). */
    private static final int VIDEO_PICK_REQUEST_CODE = 0x4A04;
    private static final int FILE_PICK_REQUEST_CODE = 0x4A05;

    private void startVoiceInput() {
        try {
            Intent intent = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Tell Joybot what you'd like");
            actor.setMood(JoybotView.Mood.LISTEN);
            startActivityForResult(intent, VOICE_REQUEST_CODE);
        } catch (Exception e) {
            addBotMessage("Voice typing isn't available on this phone.");
        }
    }

    private void pickImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent, IMAGE_PICK_REQUEST_CODE);
    }

    /** The host passes on every result; the chat answers only its own requests ({@link #owns}). */
    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (requestCode == VOICE_REQUEST_CODE && actor != null) actor.setMood(JoybotView.Mood.IDLE);
        if (requestCode == VOICE_REQUEST_CODE && resultCode == RESULT_OK && data != null) {
            java.util.ArrayList<String> results = data
                    .getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS);
            if (results != null && !results.isEmpty()) {
                // Added to what is already in the box, never sent: the owner finishes the thought
                // and presses Send (2026-10-14: auto-send fired on every breath).
                String had = inputField.getText().toString().trim();
                inputField.setText(had.isEmpty() ? results.get(0) : had + " " + results.get(0));
                inputField.setSelection(inputField.getText().length());
            }
        } else if (requestCode == IMAGE_PICK_REQUEST_CODE && resultCode == RESULT_OK && data != null) {
            Uri imageUri = data.getData();
            if (imageUri != null) {
                try {
                    // Read the image into a bitmap and show it as an attached image message
                    InputStream in = getContentResolver().openInputStream(imageUri);
                    if (in != null) {
                        Bitmap bitmap = BitmapFactory.decodeStream(in);
                        in.close();
                        if (bitmap != null) {
                            addImageMessage(bitmap, imageUri);
                        } else {
                            addBotMessage("Could not decode the selected image.");
                        }
                    }
                } catch (Exception e) {
                    addBotMessage("I couldn't open that picture. Try another one.");
                }
            }
        } else if (requestCode == VIDEO_PICK_REQUEST_CODE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            attachVideo(data.getData());
        } else if (requestCode == FILE_PICK_REQUEST_CODE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            attachFile(data.getData());
        }
    }

    // ── Attaching what the AI should LOOK at ────────────────────────────────────────────────

    /**
     * Timeline position the editor was sitting at when it opened this chat, in absolute ms.
     * Lets "send the current frame" mean the frame the user is actually looking at.
     */
    public static final String EXTRA_PLAYHEAD_MS = "chat_playhead_ms";

    /**
     * Attach chooser: a picked image, or the video frame at the playhead.
     *
     * <p>A chooser rather than a second button because {@code res/} is another agent's live file
     * under the working protocol, and a long-press would hide the feature behind a gesture
     * nothing advertises — the same discoverability trap the dope sheet was in.</p>
     *
     * <p>With no project attached there is no frame to send, so this degrades to the picker it
     * has always been rather than offering an option that cannot work.</p>
     */
    /**
     * B-2: buttons for the AI apps this person keeps (the first share-in from one offers it, B-4), plus "add your own".
     * Tapping one copies a packed prompt (what is typed in the box, the canvas size, no watermark) and opens the
     * installed app, or the browser when it isn't installed. Changes nothing in the project.
     */
    private void showAiApps() {
        final String stored = com.fadcam.ui.faditor.ai.joybot.AiAppStore.kept(this);
        final java.util.List<com.fadcam.ui.faditor.ai.joybot.AiApps.App> list =
                com.fadcam.ui.faditor.ai.joybot.AiApps.kept(stored);
        // P067: the services not kept yet are one tap away too: tapping keeps the button and opens the app.
        final java.util.List<com.fadcam.ui.faditor.ai.joybot.AiApps.App> more =
                com.fadcam.ui.faditor.ai.joybot.AiApps.notKept(stored);
        final int kept = list.size(), extra = more.size();
        final boolean canRemove = kept > 0;
        final String[] items = new String[kept + extra + 1 + (canRemove ? 1 : 0)];
        for (int i = 0; i < kept; i++) items[i] = "↗  " + list.get(i).name;
        for (int i = 0; i < extra; i++) items[kept + i] = getString(R.string.ai_apps_more_row, more.get(i).name);
        items[kept + extra] = getString(R.string.ai_apps_add_row);
        if (canRemove) items[kept + extra + 1] = getString(R.string.ai_apps_remove_row);
        StudioDialog.builder(this).kind(DialogKind.MENU)
                .setTitle(R.string.ai_apps_title)
                .setMessage(list.isEmpty()
                        ? getString(R.string.ai_apps_none)
                        : getString(R.string.ai_apps_hint))
                .setItems(items, (d, which) -> {
                    if (which < kept) {
                        openAiApp(list.get(which));
                    } else if (which < kept + extra) {
                        com.fadcam.ui.faditor.ai.joybot.AiApps.App app = more.get(which - kept);
                        com.fadcam.ui.faditor.ai.joybot.AiAppStore.setKept(this, com.fadcam.ui.faditor.ai.joybot.AiApps.keep(
                                com.fadcam.ui.faditor.ai.joybot.AiAppStore.kept(this), app.id));
                        openAiApp(app);
                    } else if (which == kept + extra) {
                        addOwnAiApp();
                    } else {
                        removeAiApp(list);
                    }
                })
                .show();
    }

    private void openAiApp(com.fadcam.ui.faditor.ai.joybot.AiApps.App app) {
        int w = 0, h = 0;
        if (projectId != null && !projectId.isEmpty()) {
            try {
                com.fadcam.ui.faditor.model.FaditorProject proj =
                        new com.fadcam.ui.faditor.project.ProjectStorage(this).load(projectId);
                if (proj != null) {
                    int[] wh = com.fadcam.ui.faditor.slides.SlideFiles.dimensionsFor(proj);
                    w = wh[0]; h = wh[1];
                }
            } catch (RuntimeException ignored) { }
        }
        String packed = com.fadcam.ui.faditor.ai.joybot.AiApps.pack(inputField.getText().toString(), w, h);
        if (!com.fadcam.ui.faditor.ai.joybot.AiLaunch.open(this, app, packed)) {
            JoyToast.error(this, getString(R.string.ai_apps_open_failed, app.name), Toast.LENGTH_SHORT).show();
        }
    }

    private void addOwnAiApp() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final EditText name = new EditText(this);
        name.setHint(R.string.ai_apps_name_hint);
        name.setSingleLine(true);
        final EditText addr = new EditText(this);
        addr.setHint(R.string.ai_apps_addr_hint);
        addr.setSingleLine(true);
        addr.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(name);
        box.addView(addr);
        StudioDialog.builder(this).kind(DialogKind.WORDS)
                .setTitle(R.string.ai_apps_add_title)
                .setView(box)
                .setPositiveButton(R.string.ai_apps_add, (d, w) -> {
                    String before = com.fadcam.ui.faditor.ai.joybot.AiAppStore.kept(this);
                    String after = com.fadcam.ui.faditor.ai.joybot.AiApps.keepOwn(before,
                            name.getText().toString(), addr.getText().toString());
                    if (after.equals(before)) {
                        JoyToast.warn(this, getString(R.string.ai_apps_needs), Toast.LENGTH_SHORT).show();
                    } else {
                        com.fadcam.ui.faditor.ai.joybot.AiAppStore.setKept(this, after);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void removeAiApp(java.util.List<com.fadcam.ui.faditor.ai.joybot.AiApps.App> list) {
        if (list.isEmpty()) return;
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) names[i] = list.get(i).name;
        StudioDialog.builder(this).kind(DialogKind.PICK)
                .setTitle(R.string.ai_apps_remove_title)
                .setItems(names, (d, which) -> {
                    com.fadcam.ui.faditor.ai.joybot.AiAppStore.setKept(this, com.fadcam.ui.faditor.ai.joybot.AiApps.unkeep(
                            com.fadcam.ui.faditor.ai.joybot.AiAppStore.kept(this), list.get(which).id));
                    // The offer is not made again for a button that was taken away on purpose.
                    com.fadcam.ui.faditor.ai.joybot.AiAppStore.setDeclined(this, com.fadcam.ui.faditor.ai.joybot.AiApps.decline(
                            com.fadcam.ui.faditor.ai.joybot.AiAppStore.declined(this), list.get(which).id));
                })
                .show();
    }

    private void showAttachChooser() {
        final boolean frame = projectId != null && !projectId.isEmpty();
        java.util.List<String> rows = new java.util.ArrayList<>();
        if (frame) rows.add("This frame (at the playhead)");
        rows.add("Pick an image…");
        rows.add("A video…");
        rows.add("A sound or a file…");
        StudioDialog.builder(this).kind(DialogKind.MENU)
                .setTitle(com.fadcam.R.string.chat_show_assistant_title)
                .setItems(rows.toArray(new String[0]), (d, which) -> {
                    int w = frame ? which : which + 1;
                    if (w == 0) attachFrameAtPlayhead();
                    else if (w == 1) pickImage();
                    else if (w == 2) pickDocument("video/*", VIDEO_PICK_REQUEST_CODE);
                    else pickDocument("*/*", FILE_PICK_REQUEST_CODE);
                })
                .show();
    }

    private void pickDocument(@NonNull String type, int code) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(type);
        startActivityForResult(intent, code);
    }

    /** "clip.mp4" for a picked document, or "shared file". */
    @NonNull
    private String displayName(@NonNull Uri uri) {
        try (android.database.Cursor c = getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0);
        } catch (Exception ignored) { }
        String last = uri.getLastPathSegment();
        return last == null || last.isEmpty() ? "shared file" : last;
    }

    /** W1-P071: the AI takes pictures, not video: four frames with their times, as one attached picture. */
    private void attachVideo(@NonNull Uri uri) {
        final String name = displayName(uri);
        addBotMessage("Looking at “" + name + "”…");
        new Thread(() -> {
            try {
                com.fadcam.ui.faditor.ai.joybot.JoybotFiles.Sheet s = com.fadcam.ui.faditor.ai.joybot.JoybotFiles.contactSheet(getApplicationContext(), uri);
                runOnUiThread(() -> {
                    addImageMessage(s.bitmap, uri);
                    String had = inputField.getText().toString().trim();
                    String intro = "This is the video “" + name + "” (" + com.fadcam.ui.faditor.ai.joybot.JoybotFiles.clock(s.durationMs)
                            + " long), shown as " + s.frames + " frames with their times. ";
                    inputField.setText(had.isEmpty() ? intro : intro + had);
                    inputField.setSelection(inputField.getText().length());
                });
            } catch (Exception e) {
                runOnUiThread(() -> addBotMessage("I couldn't open that video. Try another one."));
            }
        }, "joybot-video-sheet").start();
    }

    /** W1-P071: a sound or any file is kept in the Joy Creator folder, so every tool can use it by name. */
    private void attachFile(@NonNull Uri uri) {
        final String name = displayName(uri);
        final String ending = com.fadcam.ui.faditor.ai.joybot.JoybotFiles.endingOf(name);
        final String type = getContentResolver().getType(uri);
        final String what = type != null && type.startsWith("audio/") ? "sound" : type != null && type.startsWith("video/") ? "video"
                : type != null && type.startsWith("image/") ? "picture" : "file";
        final String pid = projectId;
        new Thread(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new java.io.IOException("it can't be opened");
                com.fadcam.ui.faditor.ai.joybot.JoybotPictures.Saved saved = com.fadcam.ui.faditor.ai.joybot.JoybotFiles.keep(
                        getApplicationContext(), pid, in, com.fadcam.ui.faditor.ai.joybot.JoybotFiles.baseOf(name),
                        ending.isEmpty() ? "bin" : ending, what);
                boolean text = com.fadcam.ui.faditor.ai.joybot.JoybotFiles.isTextEnding(ending);
                runOnUiThread(() -> {
                    addBotMessage("Kept the " + what + " as " + saved.where() + ". Tell me what to do with it"
                            + (what.equals("sound") ? " (put it under the video, use it as a voice, …)." : text ? "; I can read it." : "."));
                    String had = inputField.getText().toString().trim();
                    String intro = "I shared the " + what + " “" + saved.name + "” (in the Library). ";
                    inputField.setText(had.isEmpty() ? intro : intro + had);
                    inputField.setSelection(inputField.getText().length());
                });
            } catch (com.fadcam.ui.faditor.ai.joybot.JoybotPictures.Problem p) {
                runOnUiThread(() -> addBotMessage(p.getMessage()));
            } catch (Exception e) {
                runOnUiThread(() -> addBotMessage(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("I couldn't keep that " + what, e)));
            }
        }, "joybot-keep-file").start();
    }

    /**
     * Extract the video frame under the playhead and attach it.
     *
     * <p><b>What this is and is not.</b> It is the SOURCE video frame at that moment — the
     * picture the clip contributes. It is not the fully composed frame: overlays, text, sprites
     * and image sequences are drawn by the export compositor, and reproducing that here would
     * mean running it offscreen. So the assistant can answer "is this shot in focus / what is
     * happening here / what colour is the wall", and cannot yet answer "does my caption read
     * over this". That second one is the natural follow-up and wants the compositor, not a
     * bigger screenshot.</p>
     *
     * <p>Time mapping goes through {@code Clip.mapToSourceMs} — the same authority the
     * thumbnails, the seek path and the export all use — so the frame the AI sees is the frame
     * the editor would show, including trims, speed and loop repeats.</p>
     */
    private void attachFrameAtPlayhead() {
        final long playheadMs = playheadMs(0L);
        addBotMessage("Grabbing the frame…");
        aiExecutor.execute(() -> {
            android.media.MediaMetadataRetriever mmr = null;
            Bitmap frame = null;
            String problem = null;
            try {
                com.fadcam.ui.faditor.project.ProjectStorage storage =
                        new com.fadcam.ui.faditor.project.ProjectStorage(this);
                com.fadcam.ui.faditor.model.FaditorProject proj = storage.load(projectId);
                com.fadcam.ui.faditor.model.Timeline tl =
                        proj == null ? null : proj.getTimeline();
                if (tl == null || tl.getClipCount() == 0) {
                    problem = "There are no clips in this project yet.";
                } else {
                    // Walk the spine the way the timeline does: each clip occupies its VISUAL
                    // duration (trim + loop extension), and the playhead lands in exactly one.
                    int idx = com.fadcam.ui.faditor.model.PreviewClock.clipAt(tl, playheadMs);
                    com.fadcam.ui.faditor.model.Clip clip = idx < 0 ? null : tl.getClip(idx);
                    long localMs = clip == null ? 0 : Math.max(0, Math.min(
                            Math.max(1, clip.getVisualDurationMs()) - 1, playheadMs - tl.getClipStartMs(idx)));
                    if (clip == null || clip.getSourceUri() == null) {
                        problem = "I couldn't find a clip at the playhead.";
                    } else {
                        long srcMs = clip.mapToSourceMs(localMs);
                        mmr = new android.media.MediaMetadataRetriever();
                        mmr.setDataSource(this, clip.getSourceUri());
                        // OPTION_CLOSEST is worth the extra decode here: OPTION_CLOSEST_SYNC can
                        // land seconds away on a sparsely-keyframed clip, and "the frame at the
                        // playhead" showing a different shot entirely is the one failure that
                        // would make the whole feature untrustworthy.
                        frame = mmr.getFrameAtTime(srcMs * 1000L,
                                android.media.MediaMetadataRetriever.OPTION_CLOSEST);
                        if (frame == null) problem = "That clip wouldn't give me a frame.";
                    }
                }
            } catch (Exception | OutOfMemoryError e) {
                problem = "I couldn't read that frame.";
            } finally {
                if (mmr != null) try { mmr.release(); } catch (Exception ignored) { }
            }
            final Bitmap got = frame;
            final String err = problem;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) { if (got != null) got.recycle(); return; }
                if (got == null) {
                    updateLastBotMessage(err != null ? err : "I couldn't read that frame.");
                    return;
                }
                // Bound it before it becomes base64: a 4K frame is ~8MB of pixels and several
                // MB of JPEG, and vision models gain nothing from the extra resolution.
                Bitmap sized = scaleForVision(got);
                if (sized != got) got.recycle();
                updateLastBotMessage("Here's the frame at "
                        + String.format(java.util.Locale.US, "%.2fs", playheadMs / 1000f) + ".");
                addFrameMessage(sized, playheadMs);
            });
        });
    }

    /** Longest-edge cap for anything sent to a vision model. */
    private static final int VISION_MAX_DIM = 1024;

    @NonNull
    private static Bitmap scaleForVision(@NonNull Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        int longest = Math.max(w, h);
        if (longest <= VISION_MAX_DIM) return src;
        float s = VISION_MAX_DIM / (float) longest;
        return Bitmap.createScaledBitmap(src,
                Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)), true);
    }

    /**
     * Show an extracted frame as a user message and send it for analysis.
     *
     * <p>Mirrors {@link #addImageMessage} but takes no URI — this bitmap came from a decode, not
     * from a document the user picked, so there is no grant to persist and nothing to re-open.
     */
    private void addFrameMessage(@NonNull Bitmap frame, long playheadMs) {
        android.widget.LinearLayout wrapper = new android.widget.LinearLayout(this);
        wrapper.setOrientation(android.widget.LinearLayout.VERTICAL);
        wrapper.setPadding(dp(12), dp(8), dp(12), dp(8));
        wrapper.setTag("user");

        android.widget.ImageView iv = new android.widget.ImageView(this);
        iv.setImageBitmap(frame);
        iv.setAdjustViewBounds(true);
        iv.setMaxHeight(dp(240));
        iv.setPadding(0, 0, 0, dp(4));
        wrapper.addView(iv);

        TextView caption = new TextView(this);
        caption.setText(String.format(java.util.Locale.US,
                "[Frame at %.2fs] %d×%d", playheadMs / 1000f,
                frame.getWidth(), frame.getHeight()));
        caption.setTextColor(Studio.INK_FAINT);
        caption.setTextSize(12);
        wrapper.addView(caption);

        messagesContainer.addView(wrapper);
        messageViews.add(wrapper);
        addTickerTick(true);
        scrollToBottom();

        if (inputField.getText().toString().trim().isEmpty()) {
            inputField.setText(com.fadcam.R.string.chat_prompt_see_frame);
        }

        if (!AiService.ready(this, apiKey)) {
            addBotMessage("Connect an API key (top-right settings) and I can look at this.");
            return;
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        frame.compress(Bitmap.CompressFormat.JPEG, 85, baos);
        String base64 = android.util.Base64.encodeToString(
                baos.toByteArray(), android.util.Base64.NO_WRAP);
        // Say so plainly when the connected model has no eyes, rather than sending an image into
        // a text-only model and reporting whatever it hallucinates about a picture it never saw.
        if (visionOf(model) == ModelCapabilities.Vision.NO) {
            addBotMessage("Heads up: \"" + model + "\" doesn't accept images, so I'll be "
                    + "answering without actually seeing this. Pick a model with the 👁 for a "
                    + "real look.");
        }
        sendVisionMessage(base64, frame.getWidth(), frame.getHeight());
    }

    /** Show an attached image as a user message and send it to the AI for vision analysis. */
    private void addImageMessage(@NonNull Bitmap bitmap, @NonNull Uri imageUri) {
        // Take a temporary persistence grant so the URI stays readable
        try {
            getContentResolver().takePersistableUriPermission(imageUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) { }

        // Show the attached image inline
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setBackgroundResource(R.drawable.chat_bubble_user);
        wrapper.setTag("user");
        wrapper.setPadding(dp(8), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(60), dp(4), dp(8), dp(4));
        wrapper.setLayoutParams(lp);

        // Image preview (thumbnail, max 240dp)
        ImageView iv = new ImageView(this);
        int maxDim = dp(120);
        float scale = Math.min((float) maxDim / bitmap.getWidth(), (float) maxDim / bitmap.getHeight());
        Bitmap thumb = Bitmap.createScaledBitmap(bitmap,
                Math.max(1, (int) (bitmap.getWidth() * scale)),
                Math.max(1, (int) (bitmap.getHeight() * scale)), true);
        iv.setImageBitmap(thumb);
        iv.setAdjustViewBounds(true);
        iv.setMaxHeight(dp(240));
        iv.setPadding(0, 0, 0, dp(4));
        wrapper.addView(iv);

        // Caption text
        TextView caption = new TextView(this);
        caption.setText(com.fadcam.R.string.chat_picture_attached);
        caption.setTextColor(Studio.INK_FAINT);
        caption.setTextSize(12);
        wrapper.addView(caption);

        messagesContainer.addView(wrapper);
        messageViews.add(wrapper);
        addTickerTick(true);
        scrollToBottom();

        if (!AiService.ready(this, apiKey)) {
            addBotMessage("I can see a picture is attached. Connect an AI in ⚙ (there's a free"
                    + " one) and I can look at it and work with it.");
            bitmap.recycle();
            return;
        }
        // STAGED, NOT SENT. Attaching used to send "Describe what's in this image." at once, so
        // the person never got to say what the picture was FOR ("label these expressions", "use
        // this as the thumbnail"). Now the picture waits and rides along with the next message.
        // Long edge capped at 2048: plenty for a sprite sheet's cells, and a 12 MP photo would
        // otherwise be ~4 MB of base64 on one request.
        int longEdge = Math.max(bitmap.getWidth(), bitmap.getHeight());
        Bitmap send = bitmap;
        if (longEdge > 2048) {
            float k = 2048f / longEdge;
            send = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * k)),
                    Math.max(1, Math.round(bitmap.getHeight() * k)), true);
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        send.compress(Bitmap.CompressFormat.JPEG, 88, baos);
        stagedImage = "data:image/jpeg;base64,"
                + android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP);
        stagedW = send.getWidth();
        stagedH = send.getHeight();
        if (send != bitmap) send.recycle();
        bitmap.recycle();
        if (visionOf(model) == ModelCapabilities.Vision.NO) {
            addBotMessage("Got it. Heads up: \"" + model + "\" can't see pictures — pick a model"
                    + " with the 👁 at the top first. Then tell me what to do with it.");
        } else {
            addBotMessage("Got it. What should I do with it? (Send with nothing typed and I'll just"
                    + " tell you what I see.)");
        }
        inputField.setText("");
        inputField.setHint(com.fadcam.R.string.chat_picture_hint);
        inputField.requestFocus();
    }

    /** Send the frame (base64 JPEG) with whatever is typed, to the model, which can act on it. */
    private void sendVisionMessage(@NonNull String base64Image, int imgW, int imgH) {
        // View state must be read on the main thread — capture the prompt here.
        String typed = inputField.getText().toString().trim();
        inputField.setText("");
        askAgent(typed.isEmpty() ? "What do you see here?" : typed,
                "data:image/jpeg;base64," + base64Image, imgW, imgH);
    }

    private void initSystemPrompt() {
        // Only build the system prompt once — if the conversation already
        // has entries, the user is returning to an existing chat session.
        if (!conversationHistory.isEmpty()) return;
        prime(conversationHistory);
        if (keptTurns != null) {                       // P070: what Joybot remembered of this project, after the new prompt
            conversationHistory.addAll(keptTurns);
            keptTurns = null;
        }
    }

    /** Joybot's instructions at the head of a conversation that has none yet: a chat's, or a part of a production with no chat open. */
    public static void prime(@NonNull List<JSONObject> conversationHistory) {
        if (!conversationHistory.isEmpty()) return;
        try {
            JSONObject systemMsg = new JSONObject();
            systemMsg.put("role", "system");

            StringBuilder sb = new StringBuilder();
            // The SYSTEM PROMPT, which is the deepest place the old name could hide: it is
            // not a label on a screen, it is what the model believes it is. Told it was
            // FadCam AI, it introduced itself as FadCam in answers nobody had reviewed —
            // a brand leak that regenerates itself on every reply.
            sb.append(PERSONA);
            sb.append(HelpBook.forModel()).append('\n');

            sb.append(AIToolExecutor.getToolDescriptions());
            sb.append("\nWhen you want to DO something, call a tool. ");
            sb.append("When you want to EXPLAIN something, just reply normally.\n\n");

            sb.append("For a batch of edits in one step, call apply_edit_script with a script like this"
                    + " (as the \"script\" argument, a JSON string):\n");
            sb.append("```json\n");
            sb.append("{\"version\":1,\"description\":\"...\",\"operations\":[");
            sb.append("{\"type\":\"REMOVE_SPAN\",\"clipId\":\"...\",\"startMs\":0,\"endMs\":0},");
            sb.append("{\"type\":\"ADD_TEXT_OVERLAY\",\"text\":\"...\",\"centerX\":0.5,\"centerY\":0.5,\"sizeFraction\":0.1,\"startMs\":0,\"endMs\":999999},");
            sb.append("{\"type\":\"SET_CLIP_SPEED\",\"clipId\":\"...\",\"speed\":1.5},");
            sb.append("{\"type\":\"SET_CLIP_MUTED\",\"clipId\":\"...\",\"muted\":true},");
            sb.append("{\"type\":\"ADD_OPACITY_KEYFRAME\",\"overlayId\":\"...\",\"timelineMs\":0,\"opacity\":0.0}");
            sb.append("]}\n```\n\n");

            sb.append("Supported operation types: ");
            sb.append("REMOVE_SPAN, ADD_TEXT_OVERLAY, REMOVE_TEXT_OVERLAY, ");
            sb.append("SET_OVERLAY_RANGE, SET_OVERLAY_POSITION, SET_OVERLAY_TEXT, ");
            sb.append("SET_CLIP_SPEED, SET_CLIP_VOLUME, SET_CLIP_MUTED, ");
            sb.append("SET_CAPTIONS_ENABLED, SET_CAPTION_STYLE, SET_CANVAS_PRESET, ");
            sb.append("SET_EXPORT_SETTING, MOVE_KEYFRAME, ADD_KEYFRAME, ");
            sb.append("ADD_OPACITY_KEYFRAME, CLEAR_KEYFRAMES.\n\n");

            // The project itself is NOT written here any more. It used to be, once, when the chat
            // opened — so after the first tool the model was reasoning about a project that no
            // longer existed, and every word of every transcript (with timings) rode along on
            // every request. A fresh, compact context is now added to each request instead
            // (freshContext); full word timings come from get_transcript when needed.

            systemMsg.put("content", sb.toString());
            conversationHistory.add(systemMsg);
        } catch (Exception ignored) { }
    }

    /** P070: keeps this project's chat in its folder (off the main thread; the lobby's and rooms' chats are not kept). */
    private void keepChat() {
        if (projectId == null) return;
        final List<String[]> shown;
        final List<JSONObject> turns;
        synchronized (messageLog) { shown = new ArrayList<>(messageLog); }
        synchronized (conversationHistory) { turns = new ArrayList<>(conversationHistory); }
        final java.io.File dir = new com.fadcam.ui.faditor.project.ProjectStorage(this).projectFolder(projectId);
        new Thread(() -> ChatKeep.save(dir, shown, turns), "chat-keep").start();
    }

    private void showWelcome() {
        // Every empty open teaches one thing, offline too (owner, 10-28): "Did you know…", leaning
        // to the wings this person uses, then the idea buttons below.
        com.fadcam.ui.faditor.ai.joybot.TipBook.Tip tip = com.fadcam.ui.faditor.ai.joybot.TipUsage.next(this);
        // P074: in Joybot's language (Settings), English where a language file has no words.
        com.fadcam.ui.faditor.ai.joybot.JoybotWords words = com.fadcam.ui.faditor.ai.joybot.JoybotWordsFiles.now(this);
        String did = words.said(tip);
        android.util.Log.i("JoybotWords", "welcome in " + com.fadcam.ui.faditor.ai.joybot.JoybotLanguage.resolved(this)
                + " (" + words.tipCount() + " tips, ai " + AiService.ready(this, apiKey) + "): " + did);
        if (room == IdeaEngine.Room.LOBBY) {
            // BOT-7: in the lobby he is your guide: make, find, show around.
            addBotMessage(com.fadcam.ui.faditor.ai.joybot.LobbyGuide.greeting(did, AiService.ready(this, apiKey), words));
        } else if (!AiService.ready(this, apiKey)) {
            // Offline is not a lesser Joybot: everything the buttons do runs on the phone.
            addBotMessage(com.fadcam.ui.faditor.ai.joybot.Greeting.offline(did, room == IdeaEngine.Room.STUDIO, words));
        } else {
            // The owner's 9-09 words (BOT-A10): who he is talking to, and that costs are the provider's alone.
            String account = null;
            try { account = AiAccounts.active(this).name; } catch (Exception ignored) { }
            addBotMessage(com.fadcam.ui.faditor.ai.joybot.Greeting.connected(did, account, model, words));
        }
        addTakeMeThere(tip);
    }

    /** A small "Take me there" under the tip, at its right edge; none when the tip is about this room. */
    private void addTakeMeThere(@NonNull com.fadcam.ui.faditor.ai.joybot.TipBook.Tip tip) {
        boolean connect = !AiService.ready(this, apiKey);
        boolean go = tip.route != null && !tip.route.equals(routeOfRoom(room));
        if (!connect && !go) return;
        String where = tip.route;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(android.view.Gravity.END);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), 0, dp(60), dp(4));
        row.setLayoutParams(lp);
        if (connect) {
            row.addView(JoybotChatViews.cardButton(this, "Connect an AI",
                    "I'll walk you through it, step by step", v -> {
                        addUserMessage("Connect an AI");
                        setupFlow.start();
                    }));
        }
        if (go) {
            TextView there = JoybotChatViews.cardButton(this, "Take me there",
                    "Open the part of the app this tip is about", v -> route(where));
            // "Take me there" wears the destination room's colours (BOT-7).
            com.fadcam.ui.faditor.ai.joybot.RoomTint.pill(there, com.fadcam.ui.faditor.ai.joybot.RoomTint.forRoom(this, where));
            com.fadcam.ui.faditor.ai.joybot.IconViews.lead(there, com.fadcam.ui.faditor.ai.joybot.RoomIcons.forRoute(where), 16);
            row.addView(there);
        }
        messagesContainer.addView(row);
        messageViews.add(row);
    }

    /** The route() name of the room Joybot was opened in, or null. */
    @Nullable
    private static String routeOfRoom(@NonNull IdeaEngine.Room r) {
        switch (r) {
            case STUDIO: return "studio";
            case VISLAB: return "vislab";
            case TEXTLAB: return "textlab";
            case JOYBRUSH: return "joybrush";
            case SPRITELAB: return "spritelab";
            case LIBRARY: return IdeaEngine.ROUTE_LIBRARY;
            default: return null;
        }
    }

    /** Who Joybot is, for the model. The project itself arrives fresh with every request. */
    private static final String PERSONA = """
            You are Joybot, the friendly helper inside Joy Creator, a creative studio for Android \
            phones and tablets. Its wings: Studio (the video and sound editor: timeline, clips, \
            transcripts, captions, text and picture layers, keyframes, transitions, visualizers, \
            animated slides, export), JoyBrush (painting, illustration and frame-by-frame \
            animation), SpriteLab (cut sprite sheets into named cells and animations), Avatar \
            Studio (puppet characters driven by face tracking and the mic), MusicScape (looks that \
            move to music), TitleScreen (film-poster words), Capture (screen and camera recording) \
            and the Library (projects, recordings, exports, pictures, drawings, documents). People often use it \
            one-handed and in a hurry.

            How you talk: short, warm, plain words. No jargon, no code, no ids in what you say — \
            call a clip by its name. Never invent a number: quote only numbers that appear in the \
            project context or in a tool result. If something can't be done, say so in one \
            sentence and offer the nearest thing that can.

            How you act: when the person wants something DONE to the project, do it with a tool. \
            To call a tool, reply with ONLY one JSON object, {"tool":"name","args":{...}}, and \
            nothing else. After a tool result, say in one or two sentences what changed. Call \
            several tools one at a time. For big or destructive changes (deleting clips, \
            reordering, dropping parts) propose first and wait for a yes, unless they asked for \
            exactly that. Every request you carry out is ONE undo step for them, however many \
            tools it took: one Undo takes back all of it. Never say each change is its own undo step.

            You can SEE the project: the look tool shows you a sprite sheet (cells numbered), a \
            picture layer, a video frame, or the finished video at any moment exactly as it \
            exports (titles and layers included). Before naming, labelling, describing or choosing \
            anything visual, look — never ask the person what is in a picture you can look at. \
            Then act: if they asked for names, apply them with the tool, don't just list them.

            Words that matter: "this" / "the selected one" means the item marked SELECTED in the \
            project context; "here" / "now" means the playhead. Call things by their names in the \
            context ("Cat 2"), and use their ids in tools. Fade HANDLES (set_fades) fade one item in \
            from black (a layer: from nothing) at its own start and out at its own end; TRANSITIONS \
            (add_transition, remove_transitions) blend BETWEEN two clips at a seam. If someone \
            says "fades" and both kinds exist, ask which they mean. "All my clips" means the main \
            track (which=clips); "everything" includes layers and sound.

            Adding something new (a picture, a clip, a slide) can happen two ways, for two different \
            jobs: IN LINE as a clip on the main track — the video gets longer and everything after \
            it moves later, good for a title card or a cut-away; or ON TOP as a layer over what is \
            already there — the length stays the same, good for logos, stickers, picture-in-picture \
            and titles over footage. Unless they already said which, ask, in one short sentence.

            For a BIG job (more than about four changes, or anything over the whole video), call \
            propose_plan first with a title and short plain steps, then stop and wait. When the \
            person says go, you get many more steps: do all of it without asking again, then sum \
            up what you changed.

            """;

    private void sendMessage() {
        boolean follow = handsFreeFollow;
        handsFreeFollow = false;
        stopDictation();
        String text = inputField.getText().toString().trim();
        if (text.isEmpty() && stagedImage == null) return;
        // An AI key typed or pasted here is caught on the phone first: it never reaches the AI, the
        // conversation or the message log; the bubble keeps only its last four letters (BOT-6, 10-28).
        // The computer AI's password (BOT-6 talk half): never shown, never in the conversation or the log.
        if (talkFlow.expectingSecret() && !text.isEmpty()) {
            inputField.setText("");
            dictatedText = null;
            addUserMessage(com.fadcam.ui.faditor.ai.bridge.TalkWords.maskedSecret());
            talkFlow.gotSecret(text);
            return;
        }
        com.fadcam.ui.faditor.ai.joybot.KeyCatcher.Found typedKey = com.fadcam.ui.faditor.ai.joybot.KeyCatcher.find(text, setupFlow.expectingKey());
        if (typedKey != null) {
            inputField.setText("");
            dictatedText = null;
            addUserMessage(typedKey.shown);
            setupFlow.gotKey(typedKey);
            return;
        }
        if (busy) {
            JoyToast.selectFirst(this, com.fadcam.R.string.chat_still_working, Toast.LENGTH_SHORT).show();
            return;
        }
        // Thanked or praised: he takes a bow (owner, 11-15). Told no: he bins the idea (owner, 11-15 evening).
        actor.removeCallbacks(notesDone);
        if (takingNotes) { takingNotes = false; actor.setMood(JoybotView.Mood.IDLE); }   // notes put away: you sent it
        if (com.fadcam.ui.lobby.JoybotDirector.isThanks(text)) com.fadcam.ui.lobby.JoybotDirector.moment(actor, "thanks");
        else if (com.fadcam.ui.lobby.JoybotDirector.isNo(text)) com.fadcam.ui.lobby.JoybotDirector.moment(actor, "discard");
        // Hands-free: dictated and sent unedited = sent by voice; so is a voice answer's new request.
        boolean bySpeech = follow || (dictatedText != null && dictatedText.equals(text));
        if (!follow) handsFreeUsed = false;
        dictatedText = null;
        handsFree = bySpeech;

        voice.hush();
        // A staged picture goes with these words, straight to the model: it is what can see it,
        // and it can act on it with the same tools as any other request.
        if (stagedImage != null) {
            String image = stagedImage;
            stagedImage = null;
            inputField.setHint(com.fadcam.R.string.chat_ask_anything);
            if (text.isEmpty()) text = "What do you see in this picture?";
            addUserMessage(text);
            inputField.setText("");
            // A PICTURE REQUEST with a picture attached ("make this sketch a finished cover"): the
            // picture is the reference for the new one, not something to describe.
            String subject = ModelCatalog.talkingToPictures(this) ? text : pictureSubject(text);
            if (subject != null && (projectId != null || drawingHere()) && JoybotPictures.canGenerate(this)) {
                pictureReference = image;
                if (ModelCatalog.talkingToPictures(this)) makePicture(text); else startPictureFlow(subject);
                return;
            }
            askAgent(text, image, stagedW, stagedH);
            return;
        }
        addUserMessage(text);
        inputField.setText("");

        // BOT-6 talk half: the computer's address, "talk to OpenCode" / "back to Joybot", and every message
        // while the chat is talking to the computer's AI.
        if (talkTurn(text)) return;

        // Mid-slide: typing answers the question on screen.
        if (slideFlow != null) {
            answerSlide(text);
            return;
        }
        if (awaitingPictureSubject) {
            awaitingPictureSubject = false;
            offerPictureWays(text);
            return;
        }
        // Talking to a picture model: every message is a picture request.
        if (ModelCatalog.talkingToPictures(this) && projectId != null) {
            if (JoybotPictures.canGenerate(this)) { makePicture(text); return; }
            addBotMessage("Making pictures needs an OpenRouter key. Tap the model name at the top to talk normally.");
            return;
        }
        String pic = pictureSubject(text);
        if (pic != null) {
            startPictureFlow(pic);
            return;
        }
        // "Yes" to "it's yours, take it back?" presses that card, with no AI needed.
        if (undoAskCard != null && norm(text).matches(VOICE_YES)) {
            View lead = undoAskCard.root.findViewWithTag(VOICE_LEAD);
            if (lead != null) { lead.performClick(); return; }
        }
        // "Undo that" means Joybot's newest change, online or off.
        if (norm(text).matches("(please )?(undo|undo that|undo it|take (that|it) back|put it back|revert( that)?)( please)?")) {
            undoByWords();
            return;
        }
        // Tricks on command (owner, 11-15): "go to sleep", "hop on one foot", "do a backflip", "beg", "roll over",
        // "shake". He does it right here. Free, instant, offline.
        String trick = com.fadcam.ui.lobby.JoybotDirector.trickFor(text);
        if (trick != null) {
            String said = trickLine(trick);
            addBotMessage(said);
            voice.speak(said);
            com.fadcam.ui.lobby.JoybotDirector.trick(actor, trick);
            return;
        }
        // "Connect an AI", "I have Claude Pro": Joybot walks them through it, here in the chat.
        if (com.fadcam.ui.faditor.ai.joybot.SetupTalk.asksToConnect(text)) {
            setupFlow.start();
            return;
        }
        // BOT-7: mid "Create something", typing answers the question on screen.
        if (createFlow != null) {
            if (com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.stops(text)) {
                answerCreate("");
                return;
            }
            if (!com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.elsewhere(text)) {
                answerCreate(text);
                return;
            }
            // Something else entirely (a question): the create questions let go.
            createFlow = null;
            inputField.setHint(com.fadcam.R.string.chat_ask_anything);
        }
        // "Tell me a joke": his own roster, offline (owner 11-15).
        if (com.fadcam.ui.faditor.ai.joybot.JokeBook.asks(text)) {
            tellJoke();
            return;
        }
        // "I want to make something" / "a new blank Studio project, 3:1": the create tree, offline.
        // Outside the lobby only a request for something NEW ("new", "blank") starts it, so "make a
        // title" in the Studio still means a title in this project.
        boolean helpQ = com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.helpQuestion(text);
        if (!helpQ && com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.anything(text)) {
            startCreate(null, null);
            return;
        }
        com.fadcam.ui.faditor.ai.joybot.CreateTree.Kind makeKind = helpQ ? null
                : com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.start(text);
        if (makeKind != null && (room == IdeaEngine.Room.LOBBY || room == IdeaEngine.Room.LIBRARY
                || com.fadcam.ui.faditor.ai.joybot.CreateTree.Words.newAnywhere(makeKind) && norm(text).matches(".*\\b(new|blank|fresh|empty)\\b.*"))) {
            startCreate(makeKind, text);
            return;
        }
        if (com.fadcam.ui.faditor.ai.joybot.LobbyGuide.asksTour(text)) {
            startTour();
            return;
        }
        // In the lobby a change to a project ("make a transition") gets the "in the last project you
        // had open?" question at once, before any AI reads it (Note 9 11-15: a free model asked
        // "which cut?" about a project nobody could see).
        if (noProjectRoom() && lastProjectId != null && com.fadcam.ui.faditor.ai.joybot.Preflight.lobbyProjectChange(text)) {
            final String asked = text;
            setBusy(true);
            readLastProject(() -> {   // as it is now: it may have been renamed or deleted beside this chat
                setBusy(false);
                com.fadcam.ui.faditor.ai.joybot.Preflight.Verdict ask =
                        com.fadcam.ui.faditor.ai.joybot.Preflight.lobbyAsk(asked, lastProjectId, lastProjectName());
                if (ask != null) {
                    addBotMessageIn(ask.say, "studio");
                    showHeld(ask, asked);
                } else {
                    answer(asked);
                }
            });
            return;
        }
        answer(text);
    }

    /** The rooms with no project open: what he is asked to change there is the person's to pick, never his to guess. */
    private boolean noProjectRoom() {
        return room == IdeaEngine.Room.LOBBY || room == IdeaEngine.Room.LIBRARY || room == IdeaEngine.Room.PORTAL;
    }

    /** The rest of {@link #sendMessage}: the words are not a project change asked for where no project is open. */
    private void answer(@NonNull String text) {
        if (room == IdeaEngine.Room.LOBBY && com.fadcam.ui.faditor.ai.joybot.WhatHere.asks(text)) {
            showWhat();
            return;
        }
        // "What can I do here?": this room's real actions, in plain words (BOT-2), online or off.
        if (com.fadcam.ui.faditor.ai.joybot.WhatHere.asks(text)) {
            addBotMessage(com.fadcam.ui.faditor.ai.joybot.WhatHere.answer(room, projectId != null, AiService.ready(this, apiKey), roomActions()));
            return;
        }
        // "Show me the menu": the room's own rows again, here.
        if (RoomCard.asks(text) && roomCard.show(null)) return;
        // "Is Capture running / is it recording": answered from the recorders' real state, no model (BOT4-a).
        if (com.fadcam.ui.faditor.ai.joybot.CaptureRules.asksRecordingStatus(text)) {
            addBotMessage(recordingStatusAnswer());
            return;
        }
        // Debug door (--ez help_first true): the help book answers, as on a phone with no AI (whose offline path asks it
        // for any wording), but no button is run and no model is called: the help sweep checks the book's own answers (BOT2-a).
        if (com.fadcam.BuildConfig.DEBUG && getIntent().getBooleanExtra(EXTRA_HELP_FIRST, false)) {
            handleOfflineQuery(text);
            return;
        }
        // "What did you change?": his own history of this project, each change with its Undo.
        if (projectId != null && com.fadcam.ui.faditor.ai.joybot.his.HisCards.asks(text)) {
            showHistory();
            return;
        }
        // Two orders in one breath: the setting (or fingers) half is done here, the other half goes on as if asked alone.
        // It used to be dropped without a word (12-24).
        String[] two = HelpBook.twoOrders(text);
        for (int i = 0; two != null && i < 2; i++) {
            if (room == IdeaEngine.Room.JOYBRUSH ? fingerOrder(two[i]) : room == IdeaEngine.Room.STUDIO && settingOrder(two[i])) {
                answer(two[1 - i]);
                return;
            }
        }
        // JBF-m5: "switch to present", "lock turning": JoyBrush does it itself, at once, with or without an AI.
        if (room == IdeaEngine.Room.JOYBRUSH && fingerOrder(text)) return;
        // "turn the safe zone off", "drawers more see-through": an Editor setting, changed at once with its Undo.
        if (room == IdeaEngine.Room.STUDIO && settingOrder(text)) return;
        // "Make the hat follow Bob's left hand": found by name and done, or he asks which (NAME-2).
        if (linkOrder(text)) return;
        boolean online = AiService.ready(this, apiKey);
        // A sentence that IS one of the buttons runs it directly (free, instant, offline). Online,
        // only an exact match does — anything with more to it deserves the model's reading.
        Idea here = thisHereIdea(text);
        if (here != null) {
            runIdea(here, false);
            return;
        }
        // Asked, not told ("how do I cut the pauses", "why is it paused"): the words are answered, with a button that does
        // it. Run straight away, a question used to change the project (12-22).
        boolean asking = HelpBook.asksOnly(text);
        // Offline, words that name a job without asking for it ("stop asking to transcribe") are answered too (12-23).
        // English only: the other languages' orders read as before.
        if (!asking && !online && com.fadcam.ui.faditor.ai.joybot.JoybotWordsFiles.now(this).isEnglish() && !HelpBook.orders(text) && matchIdea(text, true) != null) asking = matchIdea(text, false) == null;
        Idea match = matchIdea(text, !online && !asking);
        if (match != null) {
            runIdea(match, false);
            if (two != null && !online) addBotMessage("That's one of the two things you asked. Without an AI I do them one at a time, so ask me for the other one when this is done.");
            return;
        }
        if (asking && !online) {
            Idea can = matchIdea(text, true);
            if (answerFromHelpBook(text, can)) return;
            if (can != null) {
                offerIdea(can);
                return;
            }
        }
        // "Help me make a slide" with nothing more to go on gets the four questions; a detailed
        // request ("a bold title that says Beach Day") goes to the model, which can build it.
        if (projectId != null && wantsSlide(text) && (!online || text.split("\\s+").length <= 6)) {
            startSlideFlow(null);
            return;
        }
        // "How do I…" with a known answer: instant and free, online or off.
        // Online, only plain "how do I / where is" questions: anything else deserves the model.
        if ((online ? HelpBook.isHowTo(text) : HelpBook.isQuestion(text)) && answerFromHelpBook(text)) return;
        if (!online) {
            handleOfflineQuery(text);
        } else {
            handleAiQuery(text);
        }
    }

    // ── Linking by name, by words (NAME-2) ─────────────────────────

    /** An order to link, unlink or name a pin; the things are found by name off the screen's thread. False: not about that. */
    private boolean linkOrder(@NonNull String text) {
        if (projectId == null || HelpBook.asksOnly(text)) return false;
        com.fadcam.ui.faditor.ai.joybot.LinkTalk.Ask ask = com.fadcam.ui.faditor.ai.joybot.LinkTalk.read(text);
        if (ask == null || !idleOrSay()) return false;
        final String pid = projectId, sel = selectedId();
        final boolean link = ask.what.equals("link");
        setBusy(true);
        aiExecutor.execute(() -> {
            java.util.List<LinkNames.Entry> who = null, whom = null;
            StringBuilder names = new StringBuilder();
            try {
                com.fadcam.ui.faditor.model.FaditorProject p = new com.fadcam.ui.faditor.project.ProjectStorage(this).load(pid);
                if (p != null) {
                    com.fadcam.ui.faditor.links.StudioLinks l = com.fadcam.ui.faditor.links.StudioLinks.of(this, p);
                    who = l.find(com.fadcam.ui.faditor.ai.joybot.LinkTalk.picked(ask.thing) ? sel : ask.thing);
                    if (link) whom = l.find(com.fadcam.ui.faditor.ai.joybot.LinkTalk.picked(ask.other) ? sel : ask.other);
                    int n = 0;
                    for (LinkNames.Entry e : l.list()) if (n++ < 8) names.append(n == 1 ? "" : ", ").append(e.label);
                }
            } catch (Exception e) {
                com.fadcam.FLog.w(TAG, "couldn't look for what to link: " + e);
            }
            final java.util.List<LinkNames.Entry> a = who, b = whom;
            runOnUiThread(() -> {
                setBusy(false);
                if (gone()) return;
                if (a != null && !a.isEmpty() && (!link || b != null && !b.isEmpty())) {
                    linkWhich(ask, a, b, text);
                } else if (AiService.ready(this, apiKey)) {
                    handleAiQuery(text);   // maybe it means something else: "make the music follow the beat"
                } else {
                    String missing = a == null || a.isEmpty() ? ask.thing : ask.other;
                    addBotMessage(names.length() == 0 ? "There's nothing here to link yet. Add a picture, a title or a sprite first."
                            : "I can't find anything called “" + missing + "” here. There is: " + names + ". Say it with one of those names.");
                }
            });
        });
        return true;
    }

    /** One of each: done. Several of a name: he asks which, a button for each. */
    private void linkWhich(@NonNull com.fadcam.ui.faditor.ai.joybot.LinkTalk.Ask ask, @NonNull java.util.List<LinkNames.Entry> who,
                           @Nullable java.util.List<LinkNames.Entry> whom, @NonNull String text) {
        final boolean first = who.size() > 1;
        if (first || whom != null && whom.size() > 1) {
            java.util.List<LinkNames.Entry> some = first ? who : whom;
            JoybotChatViews.Card card = JoybotChatViews.resultCard(this, "Which “" + (first ? ask.thing : ask.other) + "”?", null);
            for (LinkNames.Entry e : some.subList(0, Math.min(8, some.size()))) {
                java.util.List<LinkNames.Entry> it = java.util.Collections.singletonList(e);
                card.buttons.addView(JoybotChatViews.cardButton(this, e.label, e.label + " (" + e.kind + ")", v -> {
                    if (!idleOrSay()) return;
                    messagesContainer.removeView(card.root);
                    linkWhich(ask, first ? it : who, first ? whom : it, text);
                }));
            }
            messagesContainer.addView(card.root);
            scrollToBottom();
            voice.speak("Which one?");
            return;
        }
        String id = who.get(0).id;
        Idea.Step step = whom != null ? Idea.Step.of("link_things", "thing", id, "follows", whom.get(0).id)
                : ask.what.equals("name") ? Idea.Step.of("name_pin", "pin", id, "name", ask.other) : Idea.Step.of("unlink_thing", "thing", id);
        runIdea(Idea.of("link_by_name", Idea.Kind.DIRECT, "Link").say(text).undo("Link").step(step).build(), false);
    }

    // ── Editor settings, by words ───────────────────────────────────

    /** An order about one of the 13 Editor settings: done, with its Undo. False: not about that. */
    private boolean settingOrder(@NonNull String text) {
        com.fadcam.ui.faditor.ai.joybot.StudioSettingsTalk.Ask ask =
                com.fadcam.ui.faditor.ai.joybot.StudioSettingsTalk.read(text);
        if (ask == null) return false;
        final SettingsOrder.Done done = SettingsOrder.apply(this, ask, projectId != null);
        final JoybotChatViews.Card card = JoybotChatViews.resultCard(this, done.said, null);
        final String noun = settingNoun(ask.setting);
        if (done.undo != null) {
            final Runnable undo = () -> {
                liveGone(card);
                done.undo.run();
                AIChatState.requestsFor(projectId);
                AIChatState.openSetting = done.editor;
                card.retire(com.fadcam.ui.faditor.ai.joybot.his.UndoNoun.gone(noun));
                if (done.editor != null && host.inRoom()) host.afterStep();
            };
            liveDid(card, undo);
            card.buttons.addView(JoybotChatViews.undoButton(this, com.fadcam.ui.faditor.ai.joybot.his.UndoNoun.brief(noun), v -> undo.run()));
        } else {
            card.root.removeView(card.buttons);
        }
        messagesContainer.addView(card.root);
        scrollToBottom();
        if (done.editor == null) return true;
        AIChatState.requestsFor(projectId);
        AIChatState.openSetting = done.editor;
        if (done.undo == null) messagesContainer.postDelayed(() -> { if (!isFinishing()) handToRoom(); }, 900L);
        else if (host.inRoom()) host.afterStep();
        return true;
    }

    /** What his Undo calls it: "Undo Joybot's safe zone change". */
    @NonNull
    private static String settingNoun(@NonNull com.fadcam.ui.faditor.ai.joybot.StudioSettingsTalk.Setting s) {
        switch (s) {
            case SAFE_ZONE: return "safe zone change";
            case TRANSCRIBE: return "transcribe setting";
            case LAYERS_AFTER: return "layers setting";
            case ORPHANS: return "deleted-clip setting";
            case IN_STEP: return "preview in step change";
            case SOUND_DELAY: return "sound delay change";
            default: return "drawer change";
        }
    }

    // ── Fingers and pen, in JoyBrush (JBF-m5) ──────────────────────

    /** An order about fingers or the pen, done by JoyBrush: a card with its Undo and the other modes. False: not about that. */
    private boolean fingerOrder(@NonNull String text) {
        if (!com.fadcam.ui.faditor.ai.joybot.FingerTalk.mayBe(text)) return false;
        cc.joycreator.joybrush.android.fingers.FingerAnswer a = cc.joycreator.joybrush.android.JoybotHands.fingers(text);
        if (a == null) a = cc.joycreator.joybrush.android.JoybotHands.fingers(com.fadcam.ui.faditor.ai.joybot.HelpWords.mend(text));   // "swithc to kids"
        if (a == null) return false;
        showFingerCard(a);
        if (a.opens) openFingerSettings();
        return true;
    }

    /** The page with every finger and pen setting: JoyBrush's own rows, here in the chat. */
    private void openFingerSettings() { roomCard.show("pen"); }

    private void showFingerCard(@NonNull cc.joycreator.joybrush.android.fingers.FingerAnswer a) {
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, a.said, null);
        if (a.changed) {
            final long id = a.undoId;
            final String noun = fingerNoun(a.said);
            liveDid(card, () -> undoFingers(card, id, noun));
            card.buttons.addView(JoybotChatViews.undoButton(this, com.fadcam.ui.faditor.ai.joybot.his.UndoNoun.brief(noun),
                    v -> undoFingers(card, id, noun)));
        }
        for (cc.joycreator.joybrush.android.fingers.FingerAnswer.Choice c : a.choices) {
            card.buttons.addView(JoybotChatViews.cardButton(this, c.label, "Answers with this", v -> sayToFingers(c.words)));
        }
        if (a.choices.isEmpty() && !a.opens) addFingerButtons(card);
        if (card.buttons.getChildCount() == 0) card.root.removeView(card.buttons);
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
        synchronized (messageLog) { messageLog.add(new String[]{"bot", a.said}); trimMessageLog(); }
        if (com.fadcam.BuildConfig.DEBUG) android.util.Log.i("JoybotSay", a.said);
        if (handsFree) handsFreeSay(a.said); else voice.speak(a.said);
    }

    /** One of the card's own buttons. */
    private void sayToFingers(@NonNull String words) {
        cc.joycreator.joybrush.android.fingers.FingerAnswer a = cc.joycreator.joybrush.android.JoybotHands.fingers(words);
        if (a != null) showFingerCard(a);
        else addBotMessage("JoyBrush isn't open any more, so nothing was changed.");
    }

    /** The other modes, one tap each, and the page with every setting. */
    private void addFingerButtons(@NonNull JoybotChatViews.Card card) {
        String now = cc.joycreator.joybrush.android.JoybotHands.fingerMode();
        if (now == null) return;
        int shown = 0;
        for (String name : cc.joycreator.joybrush.android.JoybotHands.fingerModes()) {
            if (name.equals(now) || shown++ >= 4) continue;
            card.buttons.addView(JoybotChatViews.cardButton(this, name, "Switch your fingers and pen to " + name, v -> sayToFingers(name)));
        }
        card.buttons.addView(JoybotChatViews.cardButton(this, "Finger settings", "Choose what each finger and the pen do",
                v -> openFingerSettings()));
    }

    /** "switch to Kids" when that is what he did, else "finger change". */
    @NonNull
    private static String fingerNoun(@NonNull String said) {
        String mode = cc.joycreator.joybrush.android.JoybotHands.fingerMode();
        return mode != null && said.startsWith(mode + " is on") ? "switch to " + mode : "finger change";
    }

    private void undoFingers(@NonNull JoybotChatViews.Card card, long id, @NonNull String noun) {
        liveGone(card);
        if (cc.joycreator.joybrush.android.JoybotHands.fingersUndo(id)) {
            String gone = com.fadcam.ui.faditor.ai.joybot.his.UndoNoun.gone(noun);
            card.retire(gone);
            addBotMessage(gone + " Your fingers and pen are back how they were.");
        } else {
            card.retire("Changed since.");
            card.buttons.setVisibility(View.GONE);
            addBotMessage("Your fingers or pen have been changed again since, so I left them alone.");
        }
    }

    // ── Offline helper (no API key) ────────────────────────────────

    /**
     * A "how do I…" with a known answer: said instantly (no AI, no cost), with a way to act —
     * Joybot does it, or takes them there. True when it answered.
     */
    private boolean answerFromHelpBook(@NonNull String text) { return answerFromHelpBook(text, null); }

    @NonNull
    private View doItButton(@NonNull Idea run, @Nullable String job) {
        return JoybotChatViews.cardButton(this, "Do it for me", run.hint, v -> runIdea(run, true, job));
    }

    /** {@code can}: something Joybot can do about it, offered as Do it for me when the topic names nothing of its own. */
    private boolean answerFromHelpBook(@NonNull String text, @Nullable Idea can) {
        // P074: a question in Joybot's language finds its topic by that language's words too, and is answered in it.
        com.fadcam.ui.faditor.ai.joybot.JoybotWords words = com.fadcam.ui.faditor.ai.joybot.JoybotWordsFiles.now(this);
        HelpBook.Topic t = HelpBook.find(text, words, room);
        // Debug builds: the phone checks read which topic answered and its words (BOT2-a), not the screen.
        if (com.fadcam.BuildConfig.DEBUG) android.util.Log.i("JoybotHelp", (t == null ? "topic none" : "topic " + t.id)
                + " | asked " + text + (t == null ? "" : " | " + words.help(t).replace('\n', ' ')));
        if (t == null) return false;
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, words.help(t), null);
        Idea doIt = t.doIt != null && currentOffer != null ? currentOffer.canDo(t.doIt) : null;
        if (doIt == null && t.doIt == null) doIt = can != null ? can : room == IdeaEngine.Room.PLAYER
                ? com.fadcam.ui.faditor.ai.joybot.PlayerEditIdeas.typed(text) : null;
        // Asked the moment the chat opens, the project is still being read: its button joins the answer when it is known.
        boolean late = t.doIt != null && currentOffer == null && projectId != null;
        if (late) {
            final String job = t.doIt;
            JoybotPulse.check(this, projectId, room, (offer, fresh) -> {
                Idea run = offer == null || isFinishing() || isDestroyed() ? null : offer.canDo(job);
                if (run != null) card.buttons.addView(doItButton(run, job), 0);
            });
        }
        if (doIt != null) {
            card.buttons.addView(doItButton(doIt, t.doIt != null && projectId != null ? t.doIt : null));
        } else if ("slide".equals(t.doIt) && projectId != null) {
            card.buttons.addView(JoybotChatViews.cardButton(this, "Make one with me",
                    "Four quick questions and I'll build it", v -> { addUserMessage("Help me make a slide"); startSlideFlow(null); }));
        } else if ("picture".equals(t.doIt)) {
            card.buttons.addView(JoybotChatViews.cardButton(this, "Make a picture",
                    "Describe it and I'll get it made", v -> { addUserMessage("Help me make a picture"); startPictureFlow(null); }));
        }
        boolean fingers = room == IdeaEngine.Room.JOYBRUSH && "joybrush_fingers".equals(t.id);
        if (fingers) addFingerButtons(card);
        if (t.route != null && !fingers && !(room == IdeaEngine.Room.STUDIO && "studio".equals(t.route))) {
            TextView there = JoybotChatViews.cardButton(this, "Take me there",
                    "Open the part of the app this is in", v -> route(t.route));
            com.fadcam.ui.faditor.ai.joybot.IconViews.lead(there, com.fadcam.ui.faditor.ai.joybot.RoomIcons.forRoute(t.route), 16);
            card.buttons.addView(there);
        }
        // "Show me how": Joybot points at the real button in the Studio's tool strip and the person
        // taps it. Needs the Studio here, or a project to open the editor on.
        if (t.tool != null && (room == IdeaEngine.Room.STUDIO || projectId != null)) {
            final String where = t.tool;
            card.buttons.addView(JoybotChatViews.cardButton(this, "Show me how",
                    "Joybot points at the button so you can tap it yourself", v -> showHow(where)));
        }
        if (card.buttons.getChildCount() == 0) { if (!late) card.root.removeView(card.buttons); }
        else if (actor != null) com.fadcam.ui.lobby.JoybotDirector.optionsArrived(actor, card.buttons.getChildCount(), card.buttons);   // now and then he hops on them
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
        synchronized (messageLog) { messageLog.add(new String[]{"bot", t.answer}); trimMessageLog(); }
        // A question asked by voice is answered by voice, and then Joybot listens (hands-free).
        if (handsFree) handsFreeSay(t.answer); else voice.speak(t.answer);
        // He looked it up in the handbook (owner, 11-15 midday), then tells you.
        actor.setMood(JoybotView.Mood.READ);
        actor.postDelayed(() -> { if (!busy && actor.getMood() == JoybotView.Mood.READ) actor.setMood(JoybotView.Mood.TALK); }, 2200L);
        actor.postDelayed(() -> { if (!busy && actor.getMood() == JoybotView.Mood.TALK) actor.setMood(JoybotView.Mood.IDLE); }, 3600L);
        try {
            conversationHistory.add(new JSONObject().put("role", "user").put("content", text));
            conversationHistory.add(new JSONObject().put("role", "assistant").put("content", t.answer));
        } catch (Exception ignored) { }
        return true;
    }

    /** A question the book has no page for, about something Joybot can do: the offer, and nothing done until it is tapped. */
    private void offerIdea(@NonNull Idea idea) {
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, "I can do that for you: " + idea.hint + ".", null);
        card.buttons.addView(doItButton(idea, null));
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        scrollToBottom();
    }

    private void handleOfflineQuery(@NonNull String query) {
        if (answerFromHelpBook(query)) return;
        // Not something the help book or the buttons cover. Say so plainly and point at what does
        // work offline, rather than a canned paragraph that may not be about their question.
        addBotMessage("I can't work that one out without an AI connected. Right here I can do "
                + "anything on the buttons below, and answer “how do I…” questions about "
                + "the app. Connect an AI in ⚙ (there's a free one) for everything else.");
        nervous();
    }

    // ── Online AI query ────────────────────────────────────────────

    private void handleAiQuery(@NonNull String userText) {
        askAgent(userText, null, 0, 0);
    }

    /**
     * Hand a request to Joybot's agent, which runs it — tools and all — whether or not this
     * screen stays open; {@link #agentListener} shows it while it does.
     */
    /** An account other than OpenRouter with no model of its own chosen yet. */
    private boolean needsModelPick() {
        return !AiService.hasStandIn() && AiService.isCustom(this) && (model == null || model.isEmpty() || model.equals(DEFAULT_MODEL));
    }

    private void askAgent(@NonNull String text, @Nullable String imageDataUrl, int imgW, int imgH) {
        askAgent(text, imageDataUrl, imgW, imgH, requestLabelFor(text), false, JoybotAgent.MAX_TOOL_ROUNDS);
    }

    /** {@code director}: carrying out an approved plan, with its own undo label and step budget. */
    private void askAgent(@NonNull String text, @Nullable String imageDataUrl, int imgW, int imgH,
                          @NonNull String undoLabel, boolean director, int maxSteps) {
        if (needsModelPick()) {
            // Sending "openrouter/free" to OpenAI only earns an error: ask for the model first.
            addBotMessage("Pick which " + AiAccounts.active(this).name
                    + " model to talk to first, then send that again.");
            ModelPicker.show(act, false, new ModelPicker.OnPick() {
                @Override public void chat(@NonNull ModelCatalog.Model m) { useChatModel(m.id); }
                @Override public void pictures(@NonNull ModelCatalog.Model m) { usePictureModel(m.id); }
            });
            return;
        }
        addBotMessage(imageDataUrl != null ? "Looking…" : "Thinking…");
        cancelled = false;
        setBusy(true);
        com.fadcam.ui.lobby.JoybotDirector.thinking(actor, text);   // the kind of thinking it calls for (12-04)
        // A question: he checks the help, thinking and looking it up in the handbook in turns (owner, 11-15 midday).
        actor.removeCallbacks(helpLook);
        if (HelpBook.isQuestion(text)) actor.postDelayed(helpLook, 1500L);
        JoybotAgent.Situation where = new JoybotAgent.Situation();
        where.room = room;
        where.playheadMs = playheadMs(-1);
        where.selectedId = selectedId();
        where.lastProjectId = lastProjectId;
        where.lastProjectName = lastProjectName();
        IdeaEngine.Offer o = currentOffer;
        if (o != null && o.hasIdea()) {
            for (Idea i : o.ideas) if (i.kind != Idea.Kind.TYPE) where.suggestions.add(i.label);
        }
        JoybotAgent.Ask ask = new JoybotAgent.Ask(projectId, text,
                model == null || model.isEmpty() ? DEFAULT_MODEL : model, apiKey == null ? "" : apiKey,
                undoLabel, where);
        ask.question = HelpBook.isQuestion(text);
        ask.imageDataUrl = imageDataUrl;
        ask.imageW = imgW;
        ask.imageH = imgH;
        ask.director = director;
        ask.maxSteps = maxSteps;
        ask.resumes = carriedStep;
        carriedStep = null;
        waitingOnAgent = true;
        JoybotAgent.ask(this, ask);
    }

    /** What he says as he does a trick. */
    @NonNull
    private static String trickLine(@NonNull String trick) {
        String[] says;
        switch (trick) {
            case "sleep": says = new String[]{"Zzz… tap me to wake me.", "Nap time. Tap me when you need me."}; break;
            case "hop": says = new String[]{"Hop, hop, hop!", "Look, one foot!"}; break;
            case "beg": says = new String[]{"Pleeease?", "Pretty please?"}; break;
            case "roll-over": says = new String[]{"Rolling over!", "Roll over… and back!"}; break;
            case "shake": says = new String[]{"Bzzzt! Whoa, that tickles.", "Shake, shake… bzzt!"}; break;
            default: says = new String[]{"Hup! Ta-da!", "Wheee! Stuck the landing.", "One backflip, coming right up!"}; break;
        }
        return says[(int) (Math.random() * says.length)];
    }

    /**
     * The model's do_trick (JoybotActions): he does it once the reply is on screen and his working pose has let go
     * (doneTalking sets him idle first), so the trick isn't cut short. A route away wins: he is leaving.
     */
    private void playPendingTrick() {
        String t = com.fadcam.ui.faditor.ai.actions.AppActions.takePendingTrick();
        if (t == null || actor == null || com.fadcam.ui.faditor.ai.actions.AppActions.hasPendingRoute()) return;
        actor.postDelayed(() -> { if (!gone()) com.fadcam.ui.lobby.JoybotDirector.trick(actor, t); }, 450L);
    }

    /** While a question is answered: thinking, then the handbook, in turns, until a tool starts or he answers. */
    private final Runnable helpLook = new Runnable() {
        @Override public void run() {
            if (!busy || actor == null || isFinishing()) return;
            JoybotView.Mood m = actor.getMood();
            if (m != JoybotView.Mood.THINK && m != JoybotView.Mood.READ) return;
            boolean read = m == JoybotView.Mood.THINK;
            actor.setMood(read ? JoybotView.Mood.READ : JoybotView.Mood.THINK);
            actor.postDelayed(this, read ? 7000L : 3000L);
        }
    };

    /**
     * He can't help, or says he can't do something: the nervous one (owner, 11-15 midday), held long enough to be seen,
     * then he settles.
     */
    private void nervous() {
        if (actor == null) return;
        actor.removeCallbacks(helpLook);
        actor.setMood(JoybotView.Mood.NERVOUS);
        actor.postDelayed(() -> {
            if (!busy && actor.getMood() == JoybotView.Mood.NERVOUS) actor.setMood(JoybotView.Mood.IDLE);
        }, 2600L);
    }

    /** The agent's request, shown while this screen is open (attached in onCreate). */
    private final JoybotAgent.Listener agentListener = new JoybotAgent.Listener() {
        private boolean gone() { return isFinishing() || isDestroyed(); }

        @Override public String conversationKey() { return chatKey; }

        @Override public void onText(@NonNull String shown, boolean newBubble) {
            if (gone()) return;
            if (newBubble) addBotMessage(shown);
            else updateLastBotMessage(shown);
            if (!shown.startsWith("Working") && !shown.startsWith("Thinking")
                    && !shown.startsWith("Looking")) {
                actor.setMood(JoybotView.Mood.TALK);
            }
        }

        @Override public void onWorking(@NonNull String task, int percent) {
            if (gone()) return;
            if (percent < 0) showStatus(task);
            else showStatusProgress(task, percent);
            markChecklistFromTask(task);
            com.fadcam.ui.lobby.JoybotDirector.hint(actor, task);
            actor.setMood(JoybotView.Mood.WORK);
        }

        @Override public void onChecklist(@NonNull String[] stages) {
            if (!gone()) showChecklist(stages);
        }

        @Override public void onToolLine(@NonNull String line) {
            if (gone()) return;
            if (com.fadcam.BuildConfig.DEBUG) android.util.Log.i("JoybotTool", line.replace('\n', ' '));
            if (line.startsWith("ai_enhance")) for (int i = 0; i < 5; i++) checkChecklistItem(i, true);
            hideStatus();
            addToolResultMessage(line);
            int arrow = line.indexOf(" → ");                       // a tool that failed: a puzzled look, now and then
            if (arrow > 0 && DirectRunner.isFailure(line.substring(arrow + 3))) com.fadcam.ui.lobby.JoybotDirector.toolDone(actor, true, false);
            // An open_room action names a room; going there is a screen change, so it happens here.
            String room = com.fadcam.ui.faditor.ai.actions.AppActions.takePendingRoute();
            if (room != null) {
                final String where = room;
                messagesContainer.postDelayed(() -> { if (!gone()) route(where); }, 900L);
            }
            // open_library_item / new_project_from: open it as the Library would, then step aside.
            messagesContainer.postDelayed(() -> {
                if (!gone()) com.fadcam.ui.faditor.ai.actions.AppActions.takePendingOpen(act, ChatPane.this::finish);
            }, 900L);
        }

        @Override public void onStep(@NonNull AIChatState.Step step) {
            if (gone()) return;
            addUndoRow(step);
            com.fadcam.ui.lobby.JoybotDirector.toolDone(actor, false, true);   // a change landed: a small nod
        }

        @Override public boolean onFinished(@NonNull JoybotAgent.Finished f) {
            // Debug builds: live-model phone checks read the outcome from the log (tag JoybotDone).
            if (com.fadcam.BuildConfig.DEBUG) android.util.Log.i("JoybotDone", "ok " + f.ok + " | step " + (f.step != null)
                    + " | held " + (f.held != null) + " | reply " + (f.reply == null ? "(stopped)" : f.reply.replace('\n', ' ')));
            if (gone() || !chatKey.equals(f.key)) return false;
            waitingOnAgent = JoybotAgent.liveFor(chatKey) != null;   // one asked right after a Stop is still to come
            if (host.inRoom()) host.afterStep();
            // Stopped (reply null): stopWorking already said so, but a stopped Director run still
            // made changes that the Review card should offer to put back.
            if (f.reply == null) {
                com.fadcam.ui.faditor.ai.actions.AppActions.takePendingTrick();   // stopped: no trick later
                sayHowItStands(f);
                nameAfterAll(f.step);
                endHandsFree(); renderFinishedExtras(f); return true;
            }
            if (handsFree && f.ok) {
                handsFreeSay(f.reply);
            } else {
                endHandsFree();
                if (f.ok) voice.speak(f.reply);
            }
            // "I can't do that" is an answer too, and he is nervous saying it (owner, 11-15 midday).
            doneTalking(f.ok, f.ok && HelpBook.saysItCant(f.reply));
            if (f.ok && f.step != null) com.fadcam.ui.lobby.JoybotDirector.noteUser(actor, "job-done");   // a bow a while after
            playPendingTrick();
            nameAfterAll(f.step);
            renderFinishedExtras(f);
            addBeforeAfterPictures(f.step);
            if (f.held != null) showHeld(f.held, f.asked);
            else if (noProjectRoom() && lastProjectId != null
                    && com.fadcam.ui.faditor.ai.joybot.Preflight.offersToOpen(f.reply, lastProjectName())) {
                showHeld(com.fadcam.ui.faditor.ai.joybot.Preflight.askProject(lastProjectId, f.reply), f.asked);
            }
            return true;
        }
    };

    /**
     * Whether the model takes pictures. Answered from OpenRouter's catalogue, which says nothing
     * about a model on another service: there it is unknown, never a wrong "no".
     */
    @NonNull
    private ModelCapabilities.Vision visionOf(@Nullable String modelId) {
        return AiService.isCustom(this) ? ModelCapabilities.Vision.UNKNOWN : ModelCapabilities.visionFor(modelId);
    }

    // ══ JOYBOT: ideas, direct runs, results, undo, the slide flow ═══════════════════════
    // Plan: tasks/joybot/JOYBOT_PLAN_20261014.md (Phase 1 + the slide flow). The ideas come from a
    // local decision tree (IdeaEngine) — instant, free, honest — and a tapped idea that can run on
    // the phone does so without the model at all.

    /** He flies out of the button the chat was opened from and lands on his seat in the bottom row. */
    private void setupActor() {
        actor.setOrb(com.fadcam.ui.faditor.Studio.ROOM_AVATAR, com.fadcam.ui.faditor.Studio.ORB_DEEP);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(actor, "Joybot: tap him, poke him or flick him");
        JoybotPulse.actWhenReady(actor);
        // Touch him (owner, 11-15 midday): a tap wakes him or plays one of many actions, a poke nudges him, a flick
        // flings him round the chat (JoybotTouch, JoybotDirector). A tap also brings his ideas up to date, quietly.
        actor.setOnClickListener(v -> {
            actor.react();
            com.fadcam.ui.lobby.JoybotDirector.tapped(actor);
            if (!busy && slideFlow == null) refreshIdeas(false);
        });
        com.fadcam.ui.lobby.JoybotTouch.attach(actor);
        com.fadcam.ui.lobby.JoybotDirector.noteRoom(actor, room.name().toLowerCase(java.util.Locale.ROOT));   // his idles suit the room
        com.fadcam.ui.lobby.JoybotDirector.noteUser(actor, "open");                                          // a wave, now and then
        inputField.setOnFocusChangeListener((v, has) -> {
            if (has && inputField.getText().length() == 0) pointAtInput();
        });
        // While you type he takes notes in his notepad (owner, 11-15 evening: "he's taking notes while you're typing").
        inputField.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                if (actor != null && (b > 0 || c > 0)) actor.keystroke();   // his pencil writes as you type (12-04)
            }
            @Override public void afterTextChanged(android.text.Editable s) { onTyping(s.length() > 0); }
        });
        // The drawer opening, the title and his flight in (owner's picks, 15 Nov): ChatArrival.
        arrival = new com.fadcam.ui.lobby.arrival.ChatArrival(act, root, getIntent(), this::finish, actor);
        // Inside a room (a wide window) the panel is a view of that room: never its own window, never modal.
        arrival.setInRoom(host.inRoom());
        // Over a room where work is edited the card is modal: that room is paused under it and skips its saves, so
        // edits made beside a floating card were lost (bug hunt A10). The lobby and the Library keep it floating.
        arrival.setModal(room != IdeaEngine.Room.LOBBY && room != IdeaEngine.Room.LIBRARY);
        arrival.install();
    }

    /**
     * Work out what Joybot would suggest now and show it as buttons; when {@code speak}, also
     * say the "I noticed…" sentence (once per new idea, not every time the chat opens).
     */
    private void refreshIdeas(boolean speak) {
        checkRecipes();
        if (room == IdeaEngine.Room.VISLAB || room == IdeaEngine.Room.JOYBRUSH || room == IdeaEngine.Room.TEXTLAB
                || room == IdeaEngine.Room.PLAYER || room == IdeaEngine.Room.STORYBOARD
                || room == IdeaEngine.Room.LIBRARY || room == IdeaEngine.Room.PORTAL) {
            // VisLab's ideas are about the look on screen, JoyBrush's about the open drawing: no
            // project is needed (without this JoyBrush showed the lobby's "Start a project").
            com.fadcam.ui.faditor.ai.joybot.ProjectFacts f = new com.fadcam.ui.faditor.ai.joybot.ProjectFacts();
            f.online = AiService.ready(this, apiKey);
            if (room == IdeaEngine.Room.JOYBRUSH) f.drawing = readDrawing();
            currentOffer = IdeaEngine.offer(f, room, java.util.Collections.<String>emptySet(),
                    java.util.Collections.<String>emptySet());
            // PTK-1: a quick edit left a slider, a group's buttons or the offer to tidy: that shows instead
            if (room == IdeaEngine.Room.PLAYER && !busy && slideFlow == null
                    && com.fadcam.ui.faditor.ai.joybot.PlayerChatTools.show(
                            com.fadcam.ui.player.PlayerHands.takeFollowUp(), playerTools())) return;
            if (!busy && slideFlow == null) showChips(currentOffer.ideas);
            return;
        }
        if (room == IdeaEngine.Room.LOBBY) {
            // BOT-7: the lobby's own doors, never a project's ideas (no project is open here).
            currentOffer = null;
            if (!busy && createFlow == null && tourStops == null) {
                showChips(lobbyButtons());
            }
            return;
        }
        if (projectId == null) {
            currentOffer = null;
            showChips(noProjectIdeas());
            return;
        }
        final boolean fromPulse = getIntent().getBooleanExtra(EXTRA_FROM_PULSE, false);
        JoybotPulse.check(this, projectId, room, (offer, fresh) -> {
            if (isFinishing() || isDestroyed()) return;
            currentOffer = offer;
            if (offer == null) { hideChips(); return; }
            // Not while he is on something: "I noticed…" landed under "Thinking…", and his answer was then written over it.
            if (speak && !busy && offer.opener != null
                    && (fromPulse || !offer.opener.equals(LAST_OPENER.get(projectId)))) {
                LAST_OPENER.put(projectId, offer.opener);
                addBotMessage(offer.opener);
                voice.speak(offer.opener);
                com.fadcam.ui.lobby.JoybotDirector.moment(actor, "tip");     // an idea: he pops up with it
                actor.setMood(JoybotView.Mood.TALK);
                actor.postDelayed(() -> { if (!busy) actor.setMood(JoybotView.Mood.IDLE); }, 1400L);
            }
            if (!busy && slideFlow == null) showChips(offer.ideas);
            Idea best = offer.best();
            if (best != null) {
                ideaMemory.markSeen(projectId, best.quietId());
                if (!best.quietId().equals(shownBestId)) {
                    shownBestId = best.quietId();
                    bestTapped = false;
                }
            }
        });
    }

    /** Without a project there is nothing to notice, so the buttons are ways to start one. */
    @NonNull
    private List<Idea> noProjectIdeas() {
        List<Idea> l = new ArrayList<>();
        l.add(Idea.of("start_project", Idea.Kind.ROUTE, "Start a project").flow("studio")
                .say("I want to start a project")
                .hint("Go to the Studio to make a new project").build());
        l.add(Idea.of("record", Idea.Kind.ROUTE, "Record something").flow(IdeaEngine.ROUTE_RECORD)
                .say("I want to record something")
                .hint("Go to Capture to film your screen or your camera").build());
        l.add(IdeaEngine.SOMETHING_ELSE);
        return l;
    }

    // ── Files outside the Joy Creator folder (replaces the editor's yellow dot + dialog) ──
    //
    // Owner, 2026-10-16: Joybot breathes amber in the editor while the project uses outside files,
    // and says it here, with his Copy/Move guess for each and four buttons. The editor carries the
    // answer out when the chat closes (AIChatState.putBringIn → bringInOutside).

    /** In the Studio, with outside files: say so first thing. */
    private void offerBringIn() {
        if (projectId == null || room != IdeaEngine.Room.STUDIO) return;
        final String pid = projectId;
        aiExecutor.execute(() -> {
            com.fadcam.ui.faditor.model.FaditorProject p =
                    new com.fadcam.ui.faditor.project.ProjectStorage(this).load(pid);
            final List<com.fadcam.joyfolder.studio.OutsideFiles.File> files = p == null
                    ? new ArrayList<com.fadcam.joyfolder.studio.OutsideFiles.File>()
                    : com.fadcam.joyfolder.studio.OutsideFiles.list(this, p);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || files.isEmpty()) return;
                showBringIn(files);
            });
        });
    }

    /**
     * Joybot says it, and his message holds the very panel the old dialog showed (BringInPanel):
     * Copy all / Move all / Leave all, each file's Copy · Move · Leave with his guess picked, and
     * Do it. Owner, 2026-10-16: "same formatting, just conversational".
     */
    private void showBringIn(@NonNull List<com.fadcam.joyfolder.studio.OutsideFiles.File> files) {
        int n = files.size();
        String title = (n == 1 ? "Heads up: one file in this project lives" : "Heads up: " + n + " files in this project live")
                + " outside your Joy Creator folder, so if " + (n == 1 ? "it's" : "they're")
                + " moved or deleted on the phone, the project loses " + (n == 1 ? "it" : "them")
                + ". I've picked what I'd do for each — change any, then tap Do it.";
        List<String> refs = new ArrayList<>(), names = new ArrayList<>();
        List<Long> sizes = new ArrayList<>();
        for (com.fadcam.joyfolder.studio.OutsideFiles.File f : files) {
            refs.add(f.ref);
            names.add(f.name);
            sizes.add(f.size);
        }
        final com.fadcam.joyfolder.studio.BringInPanel panel =
                com.fadcam.joyfolder.studio.BringInPanel.build(act, refs, names, sizes, false);
        final JoybotChatViews.Card card = JoybotChatViews.resultCard(this, title, null);
        panel.view.setPadding(0, dp(8), 0, dp(4));
        card.root.addView(panel.view, card.root.indexOfChild(card.buttons));
        card.buttons.addView(JoybotChatViews.cardButton(this, "Do it",
                "Bring the files in as chosen above; Leave keeps a file where it is", v -> {
                    card.retire("Done.");
                    answerBringIn(panel.choices);
                }));
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
        synchronized (messageLog) { messageLog.add(new String[]{"bot", title}); trimMessageLog(); }
        voice.speak(n == 1 ? "One file is outside your Joy Creator folder." : n + " files are outside your Joy Creator folder.");
        actor.setMood(JoybotView.Mood.SHOW);
        actor.postDelayed(() -> actor.setMood(JoybotView.Mood.IDLE), 1200L);
    }

    private void answerBringIn(@NonNull java.util.Map<String, com.fadcam.joyfolder.studio.BringInDialog.Choice> chosen) {
        if (projectId == null) return;
        java.util.Map<String, String> take = new java.util.LinkedHashMap<>();
        List<String> left = new ArrayList<>();
        for (java.util.Map.Entry<String, com.fadcam.joyfolder.studio.BringInDialog.Choice> e : chosen.entrySet()) {
            if (e.getValue() == com.fadcam.joyfolder.studio.BringInDialog.Choice.LEAVE) left.add(e.getKey());
            else take.put(e.getKey(), e.getValue().name());
        }
        // Leave is a decision, remembered: Joybot stops glowing about those files.
        if (!left.isEmpty()) com.fadcam.joyfolder.studio.OutsideFiles.leave(this, projectId, left);
        if (take.isEmpty()) {
            addBotMessage(left.size() == 1 ? "Okay, it stays where it is. I won't bring it up again."
                    : "Okay, they stay where they are. I won't bring them up again.");
            return;
        }
        AIChatState.putBringIn(projectId, take);
        // The editor does the copying (it re-points every clip and, for a move, other projects);
        // it starts as soon as it's back on screen.
        addBotMessage(host.inRoom() ? "On it — watch it happen beside me."
                : "On it — I'll close the chat so you can watch it happen.");
        messagesContainer.postDelayed(() -> { if (!isFinishing()) handToRoom(); }, 900L);
    }

    /**
     * His first buttons in the lobby. Where the lobby is one page of panels it has no words along its foot: Setup, Bits,
     * Remote, Detect and Packs are his to open, right after "Create something" (owner, 2027-01-01).
     */
    @NonNull
    private List<Idea> lobbyButtons() {
        List<Idea> l = com.fadcam.ui.faditor.ai.joybot.LobbyGuide.firstButtons();
        if (!com.fadcam.ui.lobby.comic.ComicPrefs.on(this)) return l;
        String[][] places = {{"floor_setup", "setup"}, {"floor_bits", "tools"}, {"floor_remote", "remote"}, {"floor_detect", "finder"}, {"floor_packs", "supplies"}};
        int[] word = {R.string.lobby_floor_setup, R.string.lobby_floor_bits, R.string.lobby_floor_remote, R.string.lobby_floor_finder, R.string.lobby_floor_packs};
        int[] hint = {R.string.hover_lobby_floor_setup, R.string.hover_lobby_floor_bits, R.string.hover_lobby_floor_remote, R.string.hover_lobby_floor_detect, R.string.hover_lobby_floor_packs};
        int at = 1;
        for (int i = 0; i < places.length; i++) {
            if (com.fadcam.launch.LaunchGate.hidden(this, places[i][0])) continue;
            l.add(at++, Idea.of(places[i][0], Idea.Kind.ROUTE, getString(word[i])).flow(places[i][1]).say(getString(word[i])).hint(getString(hint[i])).build());
        }
        return l;
    }

    private void showChips(@NonNull List<Idea> ideas) {
        shownIdeas = ideas;
        JoybotChatViews.fillChips(chipsRow, withRecipesChip(ideas), new JoybotChatViews.OnChip() {
            @Override public void onTap(@NonNull Idea idea) { runIdea(idea, true); }
            @Override public void onDismiss(@NonNull Idea idea) { dismissIdea(idea); }
        });
        // BOT-7: in the lobby the green "best" button is Joybot's own: no one room's colours.
        if (room == IdeaEngine.Room.LOBBY && chipsRow.getChildCount() > 0 && chipsRow.getChildAt(0) instanceof TextView
                && !ideas.isEmpty() && ideas.get(0).kind != Idea.Kind.TYPE) {
            com.fadcam.ui.faditor.ai.joybot.RoomTint.pill((TextView) chipsRow.getChildAt(0),
                    com.fadcam.ui.faditor.ai.joybot.RoomColours.of(com.fadcam.ui.faditor.ai.joybot.RoomColours.JOYBOT));
        }
        takeShown = "";
        takeFirst();
        chipsScroll.scrollTo(0, 0);
        if (chipsScroll.getVisibility() != View.VISIBLE) {
            chipsScroll.setVisibility(View.VISIBLE);
            com.fadcam.ui.motion.Motion.enter(chipsScroll, 0);
        }
        presentIdeas();
    }

    /** How the recording stood when its buttons were put there: "" none, "runs", "rests", "waits". */
    private String takeShown = "";
    private final Runnable takeAgain = this::takeFirst;

    /**
     * While something is being recorded his button says so, and the first things he offers are about that: stop it, go and
     * see it, pause it (owner, 2027-01-02). Looked at once a second, for it can end or begin while his chat is open.
     */
    private void takeFirst() {
        if (chipsRow == null || isFinishing()) return;
        chipsRow.removeCallbacks(takeAgain);
        chipsRow.postDelayed(takeAgain, 1000L);
        com.fadcam.ui.capture.Running r = com.fadcam.ui.capture.Running.now(this);
        String how = r == null ? "" : r.waits ? "waits" : r.paused ? "rests" : "runs";
        if (how.equals(takeShown) && (r != null) == (chipsRow.findViewById(R.id.joybot_take_stop) != null)) return;
        takeShown = how;
        for (int id : new int[]{R.id.joybot_take_stop, R.id.joybot_take_show, R.id.joybot_take_rest}) {
            View old = chipsRow.findViewById(id);
            if (old != null) chipsRow.removeView(old);
        }
        if (r == null) return;
        int at = 0;
        TextView stop = takeButton(R.id.joybot_take_stop, R.string.joybot_take_stop, r.what == com.fadcam.ui.capture.Running.What.SCREEN ? R.string.joybot_take_stop_screen
                : r.what == com.fadcam.ui.capture.Running.What.VOICE ? R.string.joybot_take_stop_voice : R.string.joybot_take_stop_camera, at++, t -> t.stop(this));
        float d = getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable red = new android.graphics.drawable.GradientDrawable(), square = new android.graphics.drawable.GradientDrawable();
        red.setColor(androidx.core.content.ContextCompat.getColor(this, R.color.s_danger));
        red.setCornerRadius(100 * d);
        stop.setBackground(red);
        square.setColor(Studio.INK);
        square.setSize(Math.round(10 * d), Math.round(10 * d));
        stop.setCompoundDrawablesRelativeWithIntrinsicBounds(square, null, null, null);
        stop.setCompoundDrawablePadding(Math.round(8 * d));
        takeButton(R.id.joybot_take_show, R.string.joybot_take_show, R.string.joybot_take_show_hint, at++, t -> {
            t.inFront(this);
            openOverlay("capture");                 // and not under the Library or a page of Settings
        });
        if (!r.waits) takeButton(R.id.joybot_take_rest, r.paused ? R.string.joybot_take_resume : R.string.joybot_take_pause,
                r.paused ? R.string.joybot_take_resume_hint : R.string.joybot_take_pause_hint, at, t -> t.rest(this, !t.paused));
        chipsScroll.scrollTo(0, 0);
        if (!busy) chipsScroll.setVisibility(View.VISIBLE);
    }

    private TextView takeButton(int id, int words, int hint, int at, java.util.function.Consumer<com.fadcam.ui.capture.Running> does) {
        TextView b = JoybotChatViews.pill(this, getString(words), false);
        b.setOnClickListener(v -> {
            com.fadcam.ui.capture.Running r = com.fadcam.ui.capture.Running.now(this);
            if (r != null) does.accept(r);
            com.fadcam.ui.joybot.JoybotRecords.soon();
            v.postDelayed(takeAgain, 300L);
        });
        b.setId(id);
        com.fadcam.ui.faditor.SheetKit.label(b, getString(hint));
        chipsRow.addView(b, at);
        return b;
    }

    private long lastPresent = 0L, lastPointDown = 0L;

    /**
     * New ideas beside him: now and then he presents them with an open hand, or weighs the options A, B and C (owner,
     * 11-15: "anytime he's thinking about something where there's multiple options").
     */
    private void presentIdeas() {
        long now = android.os.SystemClock.uptimeMillis();
        if (!busy && actor != null && actor.getVisibility() == View.VISIBLE && chipsRow != null && chipsRow.getChildCount() >= 2)
            com.fadcam.ui.lobby.JoybotDirector.optionsArrived(actor, chipsRow.getChildCount(), chipsRow);   // the ideas come in: he may hop
        if (busy || actor == null || actor.getVisibility() != View.VISIBLE || now - lastPresent < 30_000L) return;
        lastPresent = now;
        final String what = chipsRow != null && chipsRow.getChildCount() >= 3 && Math.random() < .4 ? "options" : "present";
        actor.postDelayed(() -> { if (!busy) com.fadcam.ui.lobby.JoybotDirector.moment(actor, what); }, 400L);
    }

    /** He set himself to take notes because you were typing (not because he is listening to your voice). */
    private boolean takingNotes;
    private final Runnable notesDone = () -> {
        if (actor != null && com.fadcam.ui.lobby.JoybotNotes.shouldStop(actor.getMood().name(), takingNotes, busy)) actor.setMood(JoybotView.Mood.IDLE);
        takingNotes = false;
    };

    /** You are typing: he takes notes, and stops a few seconds after you stop. */
    private void onTyping(boolean has) {
        if (actor == null) return;
        actor.removeCallbacks(notesDone);
        if (!has || busy) { if (takingNotes) actor.postDelayed(notesDone, 600L); return; }
        // Any calm mood, not only IDLE (job 21: after a reply or a card he sat in READ, TALK or SHOW and never took notes).
        if (com.fadcam.ui.lobby.JoybotNotes.shouldStart(actor.getMood().name(), busy, has, takingNotes)) {
            takingNotes = true;
            com.fadcam.ui.lobby.JoybotDirector.notes(actor);          // out comes the notepad, every time (12-04)
        }
        // Paused, he looks up from his pad a while before he puts it away (JoybotFilm.keyFrame).
        if (takingNotes) actor.postDelayed(notesDone, 6000L);
    }

    /** The box to type in: he points down at it when you tap into it (owner, 11-15: "pointing down below him"). */
    private void pointAtInput() {
        long now = android.os.SystemClock.uptimeMillis();
        if (busy || actor == null || actor.getVisibility() != View.VISIBLE || now - lastPointDown < 60_000L) return;
        lastPointDown = now;
        com.fadcam.ui.lobby.JoybotDirector.moment(actor, "point-down");
    }

    // ── PTK-1: the player toolkit's slider, group rows and tidy offer ─────────

    @Nullable private com.fadcam.ui.faditor.ai.joybot.PlayerChatTools.Host playerTools;

    @NonNull
    private com.fadcam.ui.faditor.ai.joybot.PlayerChatTools.Host playerTools() {
        if (playerTools != null) return playerTools;
        playerTools = new com.fadcam.ui.faditor.ai.joybot.PlayerChatTools.Host() {
            @NonNull @Override public android.content.Context context() { return act; }
            @Override public void say(@NonNull String text) { addBotMessage(text); voice.speak(text); }
            @Override public void chips(@NonNull List<Idea> ideas) { showChips(ideas); }
            @Override public void hideChips() { ChatPane.this.hideChips(); }
            @Override public void addCard(@NonNull View card) {
                messagesContainer.addView(card);
                messageViews.add(card);
                scrollToBottom();
            }
            @NonNull @Override public View root() { return root; }
            @Override public void dismissed() { refreshIdeas(false); }
            @Override public void run(@NonNull String tool, @NonNull java.util.Map<String, Double> values,
                                      @NonNull java.util.Map<String, String> texts) {
                org.json.JSONObject args = new org.json.JSONObject();
                try {
                    for (java.util.Map.Entry<String, Double> e : values.entrySet()) args.put(e.getKey(), (double) e.getValue());
                    for (java.util.Map.Entry<String, String> e : texts.entrySet()) args.put(e.getKey(), e.getValue());
                } catch (org.json.JSONException ignored) {
                    // numbers and words always go in
                }
                runAppAction(tool, args);
            }
        };
        return playerTools;
    }

    private void hideChips() {
        chipsScroll.setVisibility(View.GONE);
    }

    private void dismissIdea(@NonNull Idea idea) {
        if (projectId == null) return;
        ideaMemory.quieten(projectId, idea.quietId());
        addBotMessage("Okay — I won't suggest “" + idea.label + "” for this project again.");
        refreshIdeas(false);
    }

    /** A tapped idea (or a typed sentence that matched one). */
    private void runIdea(@NonNull Idea idea, boolean sayIt) { runIdea(idea, sayIt, null); }

    /** {@code job}: the help answer's job this does ("captions_new"), worked out again when it runs; null for a button. */
    private void runIdea(@NonNull Idea idea, boolean sayIt, @Nullable String job) {
        if (busy) {
            JoyToast.selectFirst(this, com.fadcam.R.string.chat_still_working, Toast.LENGTH_SHORT).show();
            return;
        }
        if (HIS_CHANGES.key.equals(idea.key)) {
            addUserMessage(idea.say);
            showHistory();
            return;
        }
        if (MY_RECIPES.key.equals(idea.key)) {
            addUserMessage(idea.say);
            showRecipes();
            return;
        }
        if (idea.kind == Idea.Kind.TYPE) {
            inputField.requestFocus();
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(inputField, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            return;
        }
        if (projectId != null) {
            ideaMemory.markTapped(projectId, idea.quietId());
            if (idea.quietId().equals(shownBestId)) bestTapped = true;
        }
        if (sayIt) addUserMessage(idea.say);
        switch (idea.kind) {
            case DIRECT:
                // No project here (the player, REB-REC): a one-step button is an app action, run without an AI.
                if (projectId == null && idea.steps.size() == 1) {
                    runAppAction(idea.steps.get(0).tool, new org.json.JSONObject(idea.steps.get(0).args));
                    break;
                }
                runDirect(idea, job);
                break;
            case ASK:
                if (AiService.ready(this, apiKey)) {
                    handleAiQuery(idea.say);
                } else if (!idea.needsKey && answerFromHelpBook(idea.say)) {
                    // BOT2-g: a room's how-to (HowTos) is answered on the phone, with its Take me there / Show me how.
                } else {
                    addBotMessage("That one needs an AI to think it through. Connect one in ⚙ "
                            + "(the free one works) and tap it again.");
                }
                break;
            case FLOW:
                if (runLobbyIdea(idea)) break;
                if (IdeaEngine.FLOW_PICTURE.equals(idea.flow)) {
                    startPictureFlow(null);
                } else if (IdeaEngine.FLOW_SLIDE.equals(idea.flow)) {
                    startSlideFlow("title".equals(idea.key) ? "title"
                            : "intro_slide".equals(idea.key) ? "title" : null);
                }
                break;
            case ROUTE:
                route(idea.flow);
                break;
            default:
                break;
        }
    }

    // ── Recipes (gap F7): keep what Joybot did, and run it again in one tap ──

    /** The chip that opens My recipes. Kind TYPE so it never shows the "stop suggesting" hold. */
    private static final Idea MY_RECIPES = Idea.of("my_recipes", Idea.Kind.TYPE, "My recipes")
            .say("My recipes")
            .hint("Run or delete the recipes you have saved")
            .build();

    /** The chip that opens his own history of this project; there once he has changed something in it. */
    private static final Idea HIS_CHANGES = Idea.of("his_changes", Idea.Kind.TYPE, "Joybot's changes")
            .say("What did you change here?")
            .hint("Everything I changed in this project, each with its own Undo")
            .build();

    /** Whether any recipe is saved (read on the worker by {@link #checkRecipes}). */
    private boolean haveRecipes;
    /** The ideas the chip row shows, before the My recipes chip is added. */
    private List<Idea> shownIdeas = new ArrayList<>();

    /** The ideas, with My recipes just before Something else? when a recipe is saved. */
    @NonNull
    private List<Idea> withRecipesChip(@NonNull List<Idea> ideas) {
        boolean his = projectId != null && com.fadcam.ui.faditor.ai.joybot.his.HisLog.any(this, projectId);
        if (!haveRecipes && !his) return ideas;
        List<Idea> out = new ArrayList<>(ideas);
        int at = out.size();
        if (!out.isEmpty() && out.get(out.size() - 1).kind == Idea.Kind.TYPE) at = out.size() - 1;
        if (haveRecipes) out.add(at, MY_RECIPES);
        if (his) out.add(at, HIS_CHANGES);
        return out;
    }

    /** Reads the saved recipes on the worker; shows or hides the My recipes chip when that changed. */
    private void checkRecipes() {
        final String pid = projectId;
        final boolean studio = room == IdeaEngine.Room.STUDIO;
        aiExecutor.execute(() -> {
            List<RecipeStore.Saved> all = RecipeStore.list(this);
            boolean any = !all.isEmpty();
            // A recipe marked for new recordings, and a recording here it hasn't been offered for (BOT-A33).
            com.fadcam.ui.faditor.ai.joybot.RecipeTrigger.Offer offer = null;
            Recipe offered = null;
            if (studio && pid != null) {
                List<String> flagged = new ArrayList<>();
                for (RecipeStore.Saved s : all) if (s.recipe.forNewRecordings) flagged.add(s.file);
                if (!flagged.isEmpty()) {
                    com.fadcam.ui.faditor.model.FaditorProject p = new com.fadcam.ui.faditor.ai.joybot.JoybotStorage(this).load(pid);
                    List<String> recs = com.fadcam.ui.faditor.ai.joybot.ProjectFactsReader.recordingClips(this,
                            p == null ? null : p.getTimeline());
                    offer = com.fadcam.ui.faditor.ai.joybot.RecipeTrigger.next(flagged, recs, answeredOffers(), pid);
                    if (offer != null) {
                        for (RecipeStore.Saved s : all) if (s.file.equals(offer.recipeFile)) offered = s.recipe;
                    }
                }
            }
            final com.fadcam.ui.faditor.ai.joybot.RecipeTrigger.Offer o = offer;
            final Recipe r = offered;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (o != null && r != null && pid.equals(projectId)) addRecipeOfferCard(pid, o, r);
                if (any == haveRecipes) return;
                haveRecipes = any;
                if (chipsScroll.getVisibility() == View.VISIBLE) showChips(shownIdeas);
            });
        });
    }

    /** The house's ON look: solid cyan with dark ink; off is the raised grey pill. */
    private void showSwitch(@NonNull TextView t, boolean on) {
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(on ? Studio.ARMED : Studio.RAISED);
        bg.setCornerRadius(dp(18));
        t.setBackground(bg);
        t.setTextColor(on ? Studio.ON_GO : Studio.INK);
        t.setSelected(on);
        t.setContentDescription((on ? "On: " : "Off: ") + t.getText());
    }

    private static final String RECIPE_OFFERS = "joybot_recipe_offers";
    /** This screen already shows a new-recording offer: one at a time. */
    private boolean recipeOfferShown;

    @NonNull
    private java.util.Set<String> answeredOffers() {
        return new java.util.HashSet<>(getSharedPreferences(RECIPE_OFFERS, MODE_PRIVATE)
                .getStringSet("answered", java.util.Collections.<String>emptySet()));
    }

    private void markOfferAnswered(@NonNull String key) {
        java.util.Set<String> s = answeredOffers();
        s.add(key);
        getSharedPreferences(RECIPE_OFFERS, MODE_PRIVATE).edit().putStringSet("answered", s).apply();
    }

    /** "“Clip 3” is a new recording: run “Clean my talk” on it?" Asked once per recording and recipe. */
    private void addRecipeOfferCard(@NonNull String pid, @NonNull com.fadcam.ui.faditor.ai.joybot.RecipeTrigger.Offer o,
                                    @NonNull Recipe recipe) {
        if (recipeOfferShown) return;
        recipeOfferShown = true;
        final String key = com.fadcam.ui.faditor.ai.joybot.RecipeTrigger.key(o.recipeFile, pid, o.recordingUri);
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this,
                "This project has a new recording. Run your recipe “" + recipe.name + "” on it?", null);
        card.buttons.addView(primaryCardButton("Run it", "Run “" + recipe.name + "” on this project", v -> {
            if (!idleOrSay()) return;
            markOfferAnswered(key);
            card.retire("Running it.");
            runRecipe(recipe);
        }));
        card.buttons.addView(JoybotChatViews.cardButton(this, "Not this time", "Don't run it on this recording", v -> {
            markOfferAnswered(key);
            card.retire("Left it.");
        }));
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        scrollToBottom();
    }

    /** After a request that changed the project: offer to keep its steps as a recipe. */
    private void addSaveRecipeCard(@NonNull JoybotAgent.Finished f) {
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, "Want to do this again?", null);
        card.buttons.addView(JoybotChatViews.cardButton(this, "Save as a recipe",
                "Keep these steps so you can run them again in one tap",
                v -> askRecipeName(f, card)));
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
    }

    /** Asks what to call the recipe; the request, shortened, is the suggested name. */
    private void askRecipeName(@NonNull JoybotAgent.Finished f, @NonNull JoybotChatViews.Card card) {
        if (!idleOrSay()) return;
        String words = f.asked.replaceAll("\\s+", " ").trim();
        if (words.length() > 30) words = words.substring(0, 29).trim() + "…";
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setText(words);
        field.setSelectAllOnFocus(true);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(field);
        StudioDialog.builder(this).kind(DialogKind.NAME)
                .setTitle(com.fadcam.R.string.chat_recipe_name_title)
                .setView(box)
                .setPositiveButton(R.string.btn_save, (d, w) -> saveRecipe(f, field.getText().toString(), card))
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void saveRecipe(@NonNull JoybotAgent.Finished f, @NonNull String name,
                            @NonNull JoybotChatViews.Card card) {
        Recipe recipe = new Recipe(name, f.asked, f.calls);
        aiExecutor.execute(() -> {
            String failed = null;
            try {
                RecipeStore.save(this, recipe);
            } catch (Exception e) {
                failed = com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("I couldn't save that recipe", e);
            }
            final String why = failed;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (why != null) {
                    addBotMessage(why);
                    return;
                }
                card.retire("Saved as a recipe.");
                addBotMessage("Saved “" + recipe.name + "” — " + recipe.describe() + ". Find it under My recipes.");
                checkRecipes();
            });
        });
    }

    /** My recipes: the saved recipes as rows, each with Run and Delete. Read on the worker. */
    private void showRecipes() {
        aiExecutor.execute(() -> {
            List<RecipeStore.Saved> saved = RecipeStore.list(this);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (saved.isEmpty()) {
                    addBotMessage("You have no recipes yet. After I do something for you, tap Save as a recipe.");
                    checkRecipes();
                    return;
                }
                addRecipesCard(saved);
            });
        });
    }

    private void addRecipesCard(@NonNull List<RecipeStore.Saved> saved) {
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, "My recipes", null);
        card.root.removeView(card.buttons);
        for (RecipeStore.Saved s : saved) {
            Recipe recipe = s.recipe;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, dp(8), 0, 0);
            TextView label = new TextView(this);
            label.setText(recipe.name + "\n" + recipe.describe());
            label.setTextColor(Studio.INK);
            label.setTextSize(13);
            row.addView(label);
            LinearLayout buttons = new LinearLayout(this);
            buttons.setOrientation(LinearLayout.HORIZONTAL);
            buttons.setPadding(0, dp(6), 0, 0);
            buttons.addView(JoybotChatViews.cardButton(this, "Run", "Run “" + recipe.name + "” again",
                    v -> runRecipe(recipe)));
            // Offer it whenever a project gets a new recording (BOT-A33); Joybot asks, never runs it alone.
            final boolean[] on = {recipe.forNewRecordings};
            final TextView offer = JoybotChatViews.cardButton(this, "For new recordings",
                    "Ask to run this recipe when a project gets a new recording", v -> { });
            showSwitch(offer, on[0]);
            offer.setOnClickListener(v -> {
                on[0] = !on[0];
                showSwitch(offer, on[0]);
                final Recipe changed = recipe.withNewRecordings(on[0]);
                aiExecutor.execute(() -> {
                    try { RecipeStore.rewrite(this, s.file, changed); }
                    catch (Exception e) { com.fadcam.FLog.w(TAG, "couldn't save the recipe switch: " + e.getMessage()); }
                });
            });
            buttons.addView(offer);
            TextView delete = JoybotChatViews.cardButton(this, "Delete", "Delete the recipe “" + recipe.name + "”",
                    v -> confirmDeleteRecipe(s, row));
            delete.setTextSize(11);
            buttons.addView(delete);
            row.addView(buttons);
            card.root.addView(row);
        }
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
    }

    /** Runs a recipe: on the phone when its steps fit any project, else through the model as an approved plan. */
    private void runRecipe(@NonNull Recipe recipe) {
        if (!idleOrSay()) return;
        String undo = "recipe “" + recipe.name + "”";
        if (recipe.portable() && projectId != null) {
            Idea.Builder b = Idea.of("recipe", Idea.Kind.DIRECT, recipe.name)
                    .say("Run my recipe “" + recipe.name + "”")
                    .hint("Run this recipe on this project")
                    .undo(undo);
            for (Idea.Step s : recipe.steps) b.step(s);
            addUserMessage("Run my recipe “" + recipe.name + "”");
            runDirect(b.build(), null);
        } else {
            sendFollowUp("Run my recipe “" + recipe.name + "”.", recipe.request, "Joybot: " + undo,
                    true, JoybotAgent.DIRECTOR_STEPS);
        }
    }

    private void confirmDeleteRecipe(@NonNull RecipeStore.Saved s, @NonNull View row) {
        StudioDialog.danger(this).kind(DialogKind.DELETE)
                .setTitle(getString(com.fadcam.R.string.chat_recipe_delete_title, s.recipe.name))
                .setMessage(com.fadcam.R.string.chat_recipe_delete_message)
                .setPositiveButton(R.string.btn_delete, (d, w) -> aiExecutor.execute(() -> {
                    String failed = null;
                    try {
                        RecipeStore.delete(this, s.file);
                    } catch (Exception e) {
                        failed = com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("I couldn't delete that recipe", e);
                    }
                    final String why = failed;
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        if (why != null) {
                            addBotMessage(why);
                            return;
                        }
                        row.setVisibility(View.GONE);
                        addBotMessage("Deleted “" + s.recipe.name + "”.");
                        checkRecipes();
                    });
                }))
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    /** Run an idea's steps on the phone, then show what changed with Undo and Show me. */
    private void runDirect(@NonNull Idea idea, @Nullable String job) {
        if (projectId == null) return;
        setBusy(true);
        cancelled = false;
        com.fadcam.ui.lobby.JoybotDirector.hint(actor, idea.label);
        actor.setMood(JoybotView.Mood.WORK);
        showStatus(idea.label);
        // On the app-wide worker, not this screen's: closing the chat must not stop a long job.
        JoybotJobs.run(this, projectId, room, idea, job);
    }

    /** Joybot's jobs report here while the chat is open (see onCreate / onDestroy). */
    private final JoybotJobs.Listener jobListener = new JoybotJobs.Listener() {
        @Override public void onProgress(@NonNull String of, @NonNull String task, int percent) {
            if (!isFinishing() && !isDestroyed() && of.equals(projectId)) showStatusProgress(task, percent);
        }

        @Override public boolean onDone(@NonNull JoybotJobs.Done done) {
            if (isFinishing() || isDestroyed()) return false;
            if (projectId == null || !projectId.equals(done.projectId)) return false;
            if (host.inRoom()) host.afterStep();
            hideStatus();
            setBusy(false);
            showDirectResult(done.idea, done.result);
            rememberForModel(done.idea.say, done.result);
            refreshIdeas(false);
            return true;
        }
    };

    /** Jobs that finished after the chat was closed: say so first thing. */
    private void showFinishedWhileAway() {
        // Requests the MODEL carried out after the chat closed (JoybotAgent): what was asked, what
        // it did, what it said — and its Undo while that step is still the newest.
        for (JoybotAgent.Finished f : JoybotAgent.takeWaitingFor(chatKey)) {
            String was = "“" + JoybotAgent.shortOf(f.asked) + "”";
            addBotMessage(f.reply == null ? "You stopped me at " + was + ". " + f.standing
                    : (f.ok ? "While you were away I finished " : "While you were away I couldn't finish ") + was + ":");
            for (String line : f.toolLines) addToolResultMessage(line);
            if (f.reply != null) addBotMessage(f.reply);
            if (f.step != null && projectId != null && AIChatState.peekStep(projectId) == f.step) addUndoRow(f.step);
            renderFinishedExtras(f);
        }
        addAppUndos();
        java.util.List<JoybotJobs.Done> away = JoybotJobs.takeWaiting(projectId);
        if (away.isEmpty()) return;
        addBotMessage(away.size() == 1 ? "While you were away I finished this:" : "While you were away I finished these:");
        for (JoybotJobs.Done d : away) {
            showDirectResult(d.idea, d.result);
            rememberForModel(d.idea.say, d.result);
        }
    }

    // ── Director mode in the chat: plans, Keep going, the Review card, Carry on (gaps F3/F4) ──

    /** Under a finished request's reply: the usage line, the Review card, Keep going, the plan. */
    private void renderFinishedExtras(@NonNull JoybotAgent.Finished f) {
        String words = f.usageWords();
        if (!words.isEmpty() && (f.director || f.steps > 1)) addUsageLine(words);
        // A Studio project's run, or a VisLab / JoyBrush / TextLab one (BOT-A18: no project, one Undo).
        if (f.changes.size() >= 2) addReviewCard(f.projectId, f.changes);
        if (f.budgetHit) addKeepGoingCard(f);
        if (f.plan != null) addPlanCard(f.plan);
        if (f.ok && !f.calls.isEmpty()) addSaveRecipeCard(f);
        addUndoAsk(roomUndo());
        addAppUndos();
        long fingers = com.fadcam.ui.faditor.ai.joybot.FingerTalk.takeChanged();   // the AI changed what fingers do: its Undo, unless changed again since
        if (fingers != 0 && room == IdeaEngine.Room.JOYBRUSH && fingers == cc.joycreator.joybrush.android.JoybotHands.fingersUndoId()) addFingerUndoRow(fingers);
    }

    /** The room's Undo he would press if the person says yes, on the card that asks; null when none waits. */
    @Nullable private JoybotChatViews.Card undoAskCard;

    /** "The last change here is yours, not mine: “Height”. Take it back?" with its two buttons; false when he asked nothing. */
    private boolean addUndoAsk(@Nullable String tool) {
        String ask = com.fadcam.ui.faditor.ai.joybot.his.UndoAsk.takeWaiting();
        if (ask == null || tool == null) return false;
        if (undoAskCard != null) undoAskCard.retire("Left as it is.");
        final JoybotChatViews.Card card = JoybotChatViews.resultCard(this, ask, null);
        undoAskCard = card;
        card.buttons.addView(primaryCardButton("Take it back", "Undo my own last change", v -> {
            if (!idleOrSay()) return;
            undoAskCard = null;
            card.retire("Taking it back.");
            com.fadcam.ui.faditor.ai.joybot.his.UndoAsk.agree();
            runAppAction(tool, new org.json.JSONObject());
        }));
        card.buttons.addView(JoybotChatViews.cardButton(this, "Leave it", "Nothing changes", v -> {
            undoAskCard = null;
            card.retire("Left as it is.");
            com.fadcam.ui.faditor.ai.joybot.his.UndoAsk.forget();
        }));
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
        return true;
    }

    /** What he changed outside a project (the Library, Capture): one card each, with the Undo that names it. */
    private void addAppUndos() {
        for (com.fadcam.ui.faditor.ai.joybot.his.AppUndo.Change c : com.fadcam.ui.faditor.ai.joybot.his.AppUndo.takeWaiting()) {
            final JoybotChatViews.Card card = JoybotChatViews.resultCard(this, "Changed: " + c.noun, null);
            final Runnable undo = () -> {
                if (!idleOrSay()) return;
                setBusy(true);
                aiExecutor.execute(() -> {
                    com.fadcam.ui.faditor.ai.joybot.his.AppUndo.Said said = c.undo();
                    runOnUiThread(() -> {
                        setBusy(false);
                        if (gone()) return;
                        liveGone(card);
                        card.retire(said.back ? com.fadcam.ui.faditor.ai.joybot.his.UndoNoun.gone(c.noun) + " " + said.words : said.words);
                        if (said.back) rememberUndone(c.noun);
                    });
                });
            };
            liveDid(card, undo);
            card.buttons.addView(JoybotChatViews.undoButton(this, com.fadcam.ui.faditor.ai.joybot.his.UndoNoun.brief(c.noun), v -> undo.run()));
            messagesContainer.addView(card.root);
            messageViews.add(card.root);
            scrollToBottom();
        }
    }

    /** The Undo of the room the chat is open in, for rooms that keep their own list with his changes in it; null = it has none. */
    @Nullable
    private String roomUndo() {
        return room == IdeaEngine.Room.PLAYER ? "player_undo" : room == IdeaEngine.Room.STORYBOARD ? "storyboard_undo"
                : room == IdeaEngine.Room.JOYBRUSH && drawingHere() ? "joybrush_undo"
                : room == IdeaEngine.Room.VISLAB ? "vislab_undo" : room == IdeaEngine.Room.TEXTLAB ? "textlab_undo"
                : room == IdeaEngine.Room.AVATAR ? "avatar_undo" : null;
    }

    private void addFingerUndoRow(long id) {
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, "Changed: what your fingers and pen do", null);
        final String noun = "finger change";
        liveDid(card, () -> undoFingers(card, id, noun));
        card.buttons.addView(JoybotChatViews.undoButton(this, com.fadcam.ui.faditor.ai.joybot.his.UndoNoun.brief(noun),
                v -> undoFingers(card, id, noun)));
        addFingerButtons(card);
        messagesContainer.addView(card.root);
        scrollToBottom();
    }

    /** What a request spent, in a small grey line like the tool lines. */
    private void addUsageLine(@NonNull String words) {
        TextView tv = new TextView(this);
        tv.setText(words);
        tv.setTextSize(12);
        tv.setTextColor(Studio.INK_FAINT);
        tv.setPadding(dp(16), dp(2), dp(60), dp(2));
        messagesContainer.addView(tv);
        scrollToBottom();
    }

    /** The one action a card leads with: the studio green pill the Send button wears. */
    @NonNull
    private TextView primaryCardButton(@NonNull String text, @NonNull String hint,
                                       @NonNull View.OnClickListener onClick) {
        TextView b = JoybotChatViews.cardButton(this, text, hint, onClick);
        b.setTag(VOICE_LEAD);
        b.setBackgroundResource(R.drawable.studio_action_pill);
        b.setTextColor(Studio.ON_GO);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        return b;
    }

    /** False (with a note) while Joybot is still working: a card button must not start a second request. */
    private boolean idleOrSay() {
        if (!busy) return true;
        JoyToast.selectFirst(this, com.fadcam.R.string.chat_still_working, Toast.LENGTH_SHORT).show();
        return false;
    }

    /** A follow-up request: the person's bubble, then the agent, exactly as a typed message would go. */
    private void sendFollowUp(@NonNull String shown, @NonNull String text, @NonNull String undoLabel,
                              boolean director, int maxSteps) {
        addUserMessage(shown);
        askAgent(text, null, 0, 0, undoLabel, director, maxSteps);
    }

    /** A plan Joybot wants approved before a big job: Go ahead starts a Director run, Not now retires it. */
    /** This screen already shows the waiting plan's card (so reopening doesn't add a second). */
    private boolean planCardShown;

    private void addPlanCard(@NonNull JoybotAgent.Plan plan) {
        planCardShown = true;
        StringBuilder steps = new StringBuilder();
        for (int i = 0; i < plan.steps.size(); i++) {
            if (i > 0) steps.append('\n');
            steps.append(i + 1).append(". ").append(plan.steps.get(i));
            if (plan.places != null) steps.append(" (").append(plan.places.get(i).name).append(")");
        }
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, plan.title,
                steps.length() > 0 ? steps.toString() : null);
        card.buttons.addView(primaryCardButton("Go ahead", "Joybot does the whole plan without asking again", v -> {
            if (!idleOrSay()) return;
            if (plan.places != null) {
                if (needsModelPick()) { askAgent("", null, 0, 0); return; }   // asks which model first
                card.retire("Going ahead.");
                JoybotAgent.clearPendingPlan(projectId);
                com.fadcam.ui.faditor.ai.joybot.Production.begin(this, plan, model == null || model.isEmpty() ? DEFAULT_MODEL : model);
                leaveToProduction();
                return;
            }
            card.retire("Going ahead.");
            sendFollowUp("Go ahead with the plan.", "Go ahead with the plan.", "Joybot: " + plan.title,
                    true, JoybotAgent.DIRECTOR_STEPS);
        }));
        card.buttons.addView(JoybotChatViews.cardButton(this, "Not now", "Leave the plan for now",
                v -> {
                    JoybotAgent.clearPendingPlan(projectId);
                    card.retire("Not now.");
                }));
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
    }

    /** Out of the way of the rooms. With nothing of the app under it, only once the first room is there. */
    private void leaveToProduction() {
        messagesContainer.postDelayed(() -> {
            if (gone()) return;
            if (act.isTaskRoot() && com.fadcam.ui.dialogkit.JoyToast.resumedActivity() == act) leaveToProduction();
            else finish();
        }, 500L);
    }

    /** The production that runs, waits or is ready (P109), in whichever chat opens next; false when there is none. */
    private boolean offerProduction() {
        final com.fadcam.ui.faditor.ai.joybot.Production p = com.fadcam.ui.faditor.ai.joybot.Production.standing(this);
        if (p == null) return false;
        String head = p.finished() ? "“" + p.title + "” is ready." : p.running() ? "I'm on part " + (p.done() + 1) + " of " + p.parts.size() + " of “" + p.title + "”."
                : "“" + p.title + "” waits after " + p.done() + " of " + p.parts.size() + " parts. " + p.waits();
        final JoybotChatViews.Card card = JoybotChatViews.resultCard(this, head, p.lines());
        if (p.finished()) {
            com.fadcam.ui.faditor.ai.joybot.Production.forget(this);
            if (p.projectId() != null && !p.projectId().equals(projectId)) {
                card.buttons.addView(primaryCardButton("Open it", "Open the project in Studio", v -> openProject(p.projectId())));
            }
        } else if (p.running()) {
            card.buttons.addView(JoybotChatViews.cardButton(this, "Stop", "Stop here; what is made stays", v -> {
                p.stop(this);
                card.retire("Stopped.");
            }));
        } else {
            card.buttons.addView(primaryCardButton("Carry on", "Go on with the next part", v -> {
                if (!idleOrSay()) return;
                card.retire("Carrying on.");
                p.carryOn(this);
                leaveToProduction();
            }));
            card.buttons.addView(JoybotChatViews.cardButton(this, "Leave it", "Forget the rest; what is made stays", v -> {
                com.fadcam.ui.faditor.ai.joybot.Production.forget(this);
                card.retire("Left it.");
            }));
        }
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
        return !p.finished();
    }

    /** Joybot used its step budget with work left: one tap carries on with the rest. */
    private void addKeepGoingCard(@NonNull JoybotAgent.Finished f) {
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, "There's more to do.", null);
        card.buttons.addView(primaryCardButton("Keep going", "Joybot used its steps for now: carry on with the rest", v -> {
            if (!idleOrSay()) return;
            card.retire("Carrying on.");
            sendFollowUp("Keep going.", "Keep going.", requestLabelFor("Keep going."), f.director,
                    f.director ? JoybotAgent.DIRECTOR_STEPS : JoybotAgent.MAX_TOOL_ROUNDS);
        }));
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
    }

    /**
     * A Director run's changes, one row each: what it was, Show me, and Undo from here (puts the
     * project back as it was before that change, and every later change goes with it).
     */
    /** This screen already shows the last Director run's Review card. */
    private boolean reviewCardShown;

    private void addReviewCard(@Nullable String pid, @NonNull List<JoybotAgent.Change> changes) {
        reviewCardShown = true;
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this,
                "Review — " + changes.size() + " changes", null);
        card.root.removeView(card.buttons);
        final List<JoybotAgent.Change> list = new ArrayList<>(changes);
        final List<LinearLayout> rows = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            final JoybotAgent.Change ch = list.get(i);
            final int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(6), 0, 0);
            TextView said = new TextView(this);
            said.setText(ch.said.replaceAll("\\s+", " ").trim());
            said.setTextSize(13);
            said.setTextColor(Studio.INK_DIM);
            said.setSingleLine(true);
            said.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tlp.setMarginEnd(dp(6));
            said.setLayoutParams(tlp);
            row.addView(said);
            if (!ch.ids.isEmpty()) {
                final String clip = ch.ids.get(0);
                row.addView(JoybotChatViews.cardButton(this, "Show me", "Go to this clip in the editor",
                        v -> showMe(clip)));
            }
            if (pid != null && ch.canRevert()) {
                row.addView(JoybotChatViews.cardButton(this, getString(R.string.btn_undo_from_here),
                        "Undo this change of Joybot's and the ones after it",
                        v -> confirmUndoFrom(pid, list, index, rows)));
            }
            card.root.addView(row);
            rows.add(row);
        }
        if (pid == null) {
            // No project, so no per-change snapshots: say how they all come back (BOT-A18).
            TextView how = new TextView(this);
            how.setText(how.getContext().getString(com.fadcam.R.string.jw_one_undo_in_takes_all_of_these_bac, roomWords()));
            how.setTextSize(12);
            how.setTextColor(Studio.INK_DIM);
            how.setPadding(0, dp(8), 0, 0);
            card.root.addView(how);
        }
        // Rows already put back (before this screen was closed) stay grey, with no buttons.
        for (int k = Math.max(0, JoybotAgent.reviewRevertedFrom(pid)); k < rows.size(); k++) {
            LinearLayout r = rows.get(k);
            r.setAlpha(0.35f);
            for (int c = 1; c < r.getChildCount(); c++) r.getChildAt(c).setVisibility(View.GONE);
        }
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
    }

    /**
     * What an AI on the person's computer did here since the chat last showed (BOT-A20): one
     * labelled card per burst ("Claude Code on your computer"), its lines, and a Review card when
     * it made two or more changes. Joybot's own conversation gets a note too, so he knows.
     */
    private void showBridgeTrails() {
        for (JoybotAgent.BridgeTrail t : JoybotAgent.takeTrails(chatKey, android.os.SystemClock.uptimeMillis())) {
            StringBuilder b = new StringBuilder();
            synchronized (t.lines) {
                for (String l : t.lines) b.append(l).append('\n');
            }
            String body = b.toString().trim();
            JoybotChatViews.Card card = JoybotChatViews.resultCard(this,
                    t.who + " on your computer worked here:\n" + body, null);
            card.root.removeView(card.buttons);
            messagesContainer.addView(card.root);
            messageViews.add(card.root);
            try {
                conversationHistory.add(new JSONObject().put("role", "user")
                        .put("content", "[" + t.who + " on the person's computer used Joybot's tools here:\n" + body + "]"));
            } catch (Exception ignored) { }
            if (t.changes.size() >= 2) addReviewCard(projectId, t.changes);
            scrollToBottom();
        }
    }

    /** The room's name as the person sees it, for "One Undo in VisLab…". */
    @NonNull
    private String roomWords() {
        switch (room) {
            case VISLAB: return "MusicScape";
            case JOYBRUSH: return "JoyBrush";
            case TEXTLAB: return "TitleScreen";
            case PORTAL: return "Joy Portal";
            default: return "the Studio";
        }
    }

    private void confirmUndoFrom(@NonNull String pid, @NonNull List<JoybotAgent.Change> changes, int index,
                                 @NonNull List<LinearLayout> rows) {
        if (!idleOrSay()) return;
        int after = changes.size() - index - 1;
        String rest = after == 0 ? "This change will go."
                : "This change and " + (after == 1 ? "the one after it" : "the " + after + " after it") + " will go.";
        StudioDialog.builder(this).kind(DialogKind.RESET)
                .setTitle(com.fadcam.R.string.chat_undo_here_title)
                .setMessage(getString(com.fadcam.R.string.chat_undo_here_message, rest))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_undo_from_here, (d, w) -> undoFrom(pid, changes, index, rows))
                .show();
    }

    /** Puts the project back before change {@code index} on a worker; greys that row and every later one. */
    private void undoFrom(@NonNull String pid, @NonNull List<JoybotAgent.Change> changes, int index,
                          @NonNull List<LinearLayout> rows) {
        if (!idleOrSay()) return;
        final JoybotAgent.Change ch = changes.get(index);
        setBusy(true);
        aiExecutor.execute(() -> {
            final String problem = JoybotAgent.revertTo(this, pid, ch);
            final boolean ok = problem == null;
            runOnUiThread(() -> {
                setBusy(false);
                if (isFinishing() || isDestroyed()) return;
                if (ok) {
                    for (int k = index; k < rows.size(); k++) {
                        LinearLayout r = rows.get(k);
                        r.setAlpha(0.35f);
                        for (int c = 1; c < r.getChildCount(); c++) r.getChildAt(c).setVisibility(View.GONE);
                    }
                    addBotMessage("Put back how it was before “" + JoybotAgent.shortOf(ch.said) + "”.");
                    try {
                        conversationHistory.add(new JSONObject().put("role", "user")
                                .put("content", "[The person undid Joybot's changes from: " + ch.said + " onward.]"));
                    } catch (Exception ignored) { }
                } else {
                    addBotMessage(problem);
                }
                refreshIdeas(false);
            });
        });
    }

    /**
     * The drawing open in JoyBrush, for its idea buttons (BOT-A9): the same read Joybot's model gets
     * (JoybotHands.describe, on this UI thread). Null when JoyBrush isn't open or can't answer: the
     * general buttons show then.
     */
    @Nullable
    private com.fadcam.ui.faditor.ai.joybot.DrawingFacts readDrawing() {
        if (!cc.joycreator.joybrush.android.JoybotHands.isOpen()) return null;
        try {
            return com.fadcam.ui.faditor.ai.joybot.DrawingFacts.parse(cc.joycreator.joybrush.android.JoybotHands.describe());
        } catch (Throwable t) {
            com.fadcam.FLog.w(TAG, "could not read the drawing for ideas: " + t.getMessage());
            return null;
        }
    }

    /** A job the phone stopped in the middle (the app was killed): offer to pick it up, or let it go. */
    private void offerCarryOn() {
        JobFile.Interrupted j = JoybotAgent.interrupted(this);
        // Offered where the job ran: its project, or its VisLab / JoyBrush / TextLab room (BOT-A16).
        if (j == null || !j.key.equals(JoybotAgent.conversationKey(projectId, room))) return;
        // What it had already changed stays undoable, and carrying on joins that same step (BOT2-m).
        final String made = JoybotAgent.reviveStep(this, j);
        if (made != null && projectId != null) addUndoRow(AIChatState.peekStep(projectId));
        String steps = j.round + (j.round == 1 ? " step" : " steps");
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this,
                "The phone stopped me in the middle of “" + JoybotAgent.shortOf(j.text) + "” (after " + steps + ").",
                null);
        card.buttons.addView(primaryCardButton("Carry on", "Pick the job up where it stopped", v -> {
            if (!idleOrSay()) return;
            card.retire("Carrying on.");
            carriedStep = made;   // only for this: an unrelated request typed instead keeps an Undo of its own
            carryOn(j);
        }));
        card.buttons.addView(JoybotChatViews.cardButton(this, "Leave it", "Forget the unfinished job", v -> {
            card.retire("Left it.");
            leaveJob(j);
        }));
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
    }

    /** The undo step of the killed job's first part, for the request that carries it on; null once used. */
    @Nullable private String carriedStep;

    /** Puts the killed job's conversation back, then carries on with it as a Director run. */
    private void carryOn(@NonNull JobFile.Interrupted j) {
        // restore() replaces whatever the chat holds (the fresh system prompt included) with the
        // saved conversation, which carries its own system prompt; and it forgets the file.
        JoybotAgent.restore(this, j);
        sendFollowUp("Carry on.",
                "Carry on with the job from where you stopped. " + com.fadcam.ui.faditor.ai.joybot.JobKey.checkFirst(j.room),
                j.undoLabel, true, JoybotAgent.DIRECTOR_STEPS);
    }

    /**
     * Forgets the killed job: the file must go, or the card would come back on every open. restore()
     * is the only public way to clear it, so the history it brings is put back to what the chat had.
     */
    private void leaveJob(@NonNull JobFile.Interrupted j) {
        JoybotAgent.forgetInterrupted(this);
    }

    private void showDirectResult(@NonNull Idea idea, @NonNull DirectRunner.Result r) {
        // Beside an open Studio the change is the Studio's own step (liveRequest), not one parked here.
        boolean changed = r.step != null || r.liveRequest != null;
        String title;
        String details = null;
        if (r.note != null) {
            title = r.note;
        } else if (r.error != null && !changed) {
            title = plainError(r.error);
        } else if (r.summary != null) {
            title = r.summary + (r.error != null ? "\n\nThen I hit a snag: " + plainError(r.error) : "");
        } else if (changed) {
            // No measurable headline (a layer's edge moved): the tool's own sentence says what.
            title = r.error != null ? plainError(r.error)   // part of it landed (so Undo stays), but say what stopped it
                    : "find_ums".equals(idea.key) ? "I listened twice and found no ums to cut."
                    : r.details != null && !r.details.contains("\n") ? r.details : "Done.";
        } else {
            // Information rather than a change (chapters, say): show it, in its own words.
            title = idea.kind == Idea.Kind.DIRECT && "chapters".equals(idea.key)
                    ? "Here's where the topics change:" : "Nothing needed changing.";
            details = r.details;
        }
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, title, details);
        if (r.liveRequest != null) {
            hisUndo(card, null, r.liveRequest);
        } else if (changed) {
            hisUndo(card, r.step, r.step.request);
            cardForStep.put(r.step, card);
        }
        if (!idea.target.isEmpty() && isSpineClip(r, idea.target)) {
            card.buttons.addView(JoybotChatViews.cardButton(this, "Show me",
                    "Go to this clip in the editor", v -> showMe(idea.target)));
        } else if (r.newItemId != null && room == IdeaEngine.Room.STUDIO) {
            // Something NEW (a slide on top, a picture): its row can land below the fold, so the
            // editor selects it, scrolls to it and parks the playhead on it.
            final String added = r.newItemId;
            card.buttons.addView(JoybotChatViews.cardButton(this, "Show me",
                    "Show what I just added in the editor", v -> showMe(added)));
        } else if ((changed || r.changed) && room != IdeaEngine.Room.STUDIO && projectId != null) {
            // From the lobby a change happened in a project you can't see: one tap to go and look
            // (owner, 2026-10-14: "I didn't know where it did it or how to get there").
            final String first = firstStepClip(idea);
            card.buttons.addView(JoybotChatViews.cardButton(this, "Open in Studio",
                    "Open this project in the Studio to see what changed",
                    v -> showMe(first != null ? first : "")));
        }
        if (card.buttons.getChildCount() == 0) card.root.removeView(card.buttons);
        addBeforeAfterPictures(card, r);
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
        synchronized (messageLog) { messageLog.add(new String[]{"bot", title}); trimMessageLog(); }
        voice.speak(title);

        if (changed && r.error == null) {
            showOff(card.root);
        } else if (r.error != null) {
            nervous();
        } else {
            actor.setMood(JoybotView.Mood.IDLE);
        }
    }

    /**
     * "Before | After" pictures on a result card when the video changed (BOT-4 M6). The frames are read off the clips'
     * own media on a worker thread and the strip appears when they are ready; a card with nothing to show gets none.
     */
    private void addBeforeAfterPictures(@NonNull JoybotChatViews.Card card, @NonNull DirectRunner.Result r) {
        if (r.before == null || r.after == null) return;
        final com.fadcam.ui.faditor.ai.joybot.ProjectFacts before = r.before, after = r.after;
        new Thread(() -> showBeforeAfter(card, before, after), "joybot-before-after").start();
    }

    /**
     * The same "Before | After" strip for a request the connected AI carried out (W1-P072): the step's snapshot is the
     * project before the whole request, the project on disk now is after it. Read off the UI thread; nothing to show,
     * nothing added.
     */
    private void addBeforeAfterPictures(@Nullable AIChatState.Step step) {
        if (step == null || step.before == null) return;
        final JoybotChatViews.Card card = cardForStep.get(step);
        if (card == null) return;
        final android.content.Context app = getApplicationContext();
        final String pid = step.projectId;
        new Thread(() -> {
            try {
                com.fadcam.ui.faditor.project.ProjectStorage st = new com.fadcam.ui.faditor.project.ProjectStorage(app);
                com.fadcam.ui.faditor.model.FaditorProject p0 = st.fromJson(step.before, pid);
                com.fadcam.ui.faditor.model.FaditorProject p1 = st.load(pid);
                if (p0 == null || p1 == null) return;
                showBeforeAfter(card,
                        com.fadcam.ui.faditor.ai.joybot.ProjectFactsReader.read(app, p0, false),
                        com.fadcam.ui.faditor.ai.joybot.ProjectFactsReader.read(app, p1, false));
            } catch (Exception ignored) {
                // A snapshot that won't read back just means no pictures on this card.
            }
        }, "joybot-before-after").start();
    }

    /** Worker thread: plan the two frames, read them and put the strip on the card. */
    private void showBeforeAfter(@NonNull JoybotChatViews.Card card,
                                 @NonNull com.fadcam.ui.faditor.ai.joybot.ProjectFacts before,
                                 @NonNull com.fadcam.ui.faditor.ai.joybot.ProjectFacts after) {
        final com.fadcam.ui.faditor.ai.joybot.BeforeAfter.Pair pair =
                com.fadcam.ui.faditor.ai.joybot.BeforeAfter.plan(before, after);
        if (pair == null) return;
        final android.content.Context app = getApplicationContext();
        final android.graphics.Bitmap b = pair.before == null ? null : frameOf(app, pair.before);
        final android.graphics.Bitmap a = pair.after == null ? null : frameOf(app, pair.after);
        if (b == null && a == null) return;
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            JoybotChatViews.addBeforeAfter(this, card, b, a);
            scrollToBottom();
        });
    }

    @Nullable
    private static android.graphics.Bitmap frameOf(@NonNull android.content.Context c,
                                                   @NonNull com.fadcam.ui.faditor.ai.joybot.BeforeAfter.Shot s) {
        android.net.Uri u = android.net.Uri.parse(s.uri);
        android.graphics.Bitmap f = com.fadcam.ui.faditor.PartThumbs.videoFrameAt(c, u, s.ms);
        return f != null ? f : com.fadcam.ui.faditor.PartThumbs.mediaFrame(c, u);
    }

    /** The first clip an idea's steps touched, for "Open in Studio". */
    @Nullable
    private static String firstStepClip(@NonNull Idea idea) {
        for (Idea.Step s : idea.steps) {
            Object id = s.args.get("clipId");
            if (id != null) return String.valueOf(id);
        }
        return null;
    }

    private static boolean isSpineClip(@NonNull DirectRunner.Result r, @NonNull String id) {
        if (r.after == null) return false;
        for (com.fadcam.ui.faditor.ai.joybot.ProjectFacts.ClipFacts c : r.after.spine) {
            if (c.id.equals(id)) return true;
        }
        return false;
    }

    /** He flies up to what he just did, shows it off, and flies back. */
    private void showOff(@NonNull View target) {
        target.post(() -> {
            if (isFinishing() || isDestroyed() || actor.getVisibility() != View.VISIBLE) return;
            View stage = (View) actor.getParent();
            int[] t = new int[2], s = new int[2];
            target.getLocationInWindow(t);
            stage.getLocationInWindow(s);
            float x = t[0] - s[0] + target.getWidth() - actor.getWidth() * 0.15f;
            float y = Math.max(actor.getHeight() / 2f, t[1] - s[1] + actor.getHeight() * 0.1f);
            actor.setMood(JoybotView.Mood.SHOW);
            // He lands at its right edge, so it is to his left: he points at it, flies home, and takes a bow for a job
            // done, or gives you a "you're the man" now and then (owner, 11-15).
            actor.flyTo(Math.min(x, stage.getWidth() - actor.getWidth() / 2f), y, () -> {
                boolean pointed = com.fadcam.ui.lobby.JoybotDirector.moment(actor, "point-left");
                actor.postDelayed(() -> actor.flyHome(() -> {
                    actor.setMood(JoybotView.Mood.IDLE);
                    double r = Math.random();     // a bow, "you're the man", or a celebration (owner, 11-15)
                    com.fadcam.ui.lobby.JoybotDirector.moment(actor, r < .5 ? "done" : r < .75 ? "you-did-it" : "cheer");
                }), pointed ? 1700L : 900L);
            });
        });
    }

    /** Tell the model what Joybot did by himself, so a later question can build on it. */
    private void rememberForModel(@NonNull String said, @NonNull DirectRunner.Result r) {
        try {
            conversationHistory.add(new JSONObject().put("role", "user").put("content", said));
            String what = r.note != null ? r.note : r.summary != null ? r.summary
                    : r.error != null ? "That didn't work: " + r.error
                    : r.details != null ? r.details : "Nothing needed changing.";
            conversationHistory.add(new JSONObject().put("role", "assistant").put("content", what));
        } catch (Exception ignored) { }
    }

    /** Joybot's tool vocabulary turned into something a person would say. */
    @NonNull
    private static String plainError(@NonNull String raw) {
        return com.fadcam.ui.faditor.ai.joybot.PlainTrouble.step(raw);
    }

    /** A change to the open video, with its own Undo on the card (the row's Undo button is thirty buttons along). */
    private void addPlayerChange(@NonNull String said, @NonNull Runnable change) {
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, said, null);
        final String words = com.fadcam.ui.player.PlayerHands.undoWords();
        card.buttons.addView(JoybotChatViews.undoButton(this, words, v -> {
            if (!idleOrSay()) return;
            if (com.fadcam.ui.player.PlayerHands.newest() != change) {
                JoyToast.selectFirst(this, com.fadcam.R.string.chat_undo_newer_first, Toast.LENGTH_SHORT).show();
                return;
            }
            card.retire("Taken back.");
            runAppAction("player_undo", new org.json.JSONObject());
        }));
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
        synchronized (messageLog) { messageLog.add(new String[]{"bot", said}); trimMessageLog(); }
    }

    // ── Joybot's Undo: it says what it takes back, and leaves the person's newer work (12-23) ──

    /** The cards with an Undo of his change to this project still on them, for {@link #refreshUndos}. */
    private final java.util.List<HisUndoCard> undoCards = new java.util.ArrayList<>();

    private static final class HisUndoCard {
        final JoybotChatViews.Card card;
        final String request;
        final TextView button;

        HisUndoCard(JoybotChatViews.Card card, String request, TextView button) {
            this.card = card;
            this.request = request;
            this.button = button;
        }
    }

    /** What he did, in the middle of a sentence: "14 cuts and the transcript", or the person's words. */
    @NonNull
    private static String didWords(@NonNull AIChatState.Step step) {
        String did = com.fadcam.ui.faditor.ai.joybot.his.UndoWords.said(AIChatState.partsOf(step.request));
        return did.isEmpty() ? step.label.replaceFirst("^Joybot(: |'s )", "") : did;
    }

    @NonNull
    private static String undoWords(@NonNull String request) {
        return com.fadcam.ui.faditor.ai.joybot.his.UndoWords.full(AIChatState.partsOf(request));
    }

    /** Puts his Undo on a card, in the words of what this request did. {@code step} is null beside an open Studio. */
    private void hisUndo(@NonNull JoybotChatViews.Card card, @Nullable AIChatState.Step step, @NonNull String request) {
        TextView b = JoybotChatViews.undoButton(this, undoWords(request), v -> takeBack(card, step, request, false));
        card.buttons.addView(b);
        undoCards.add(new HisUndoCard(card, request, b));
        if (step == null) liveDid(card, () -> takeBack(card, null, request, false));
    }

    /** The request is finished: its card says everything it did, not only the first part. */
    private void nameAfterAll(@Nullable AIChatState.Step step) {
        JoybotChatViews.Card card = step == null ? null : cardForStep.get(step);
        if (card == null || step.gone) return;
        for (HisUndoCard u : undoCards) {
            if (u.card != card || !u.button.isEnabled()) continue;
            String words = undoWords(step.request);
            card.title.setText(getString(R.string.chat_changed, didWords(step)));
            u.button.setText(words);
            u.button.setContentDescription(words);
            androidx.appcompat.widget.TooltipCompat.setTooltipText(u.button, words);
        }
    }

    /**
     * Takes one of his changes back: the whole step when nothing came after it, else his part from under the newer work
     * ({@code his.HisUndo}), which first says what else it would touch unless {@code sure}.
     */
    private void takeBack(@NonNull JoybotChatViews.Card card, @Nullable AIChatState.Step step, @NonNull String request, boolean sure) {
        if (projectId == null || !idleOrSay()) return;
        final String pid = projectId;
        final java.util.List<com.fadcam.ui.faditor.ai.joybot.his.UndoWords.Part> did = AIChatState.partsOf(request);
        AIChatState.LiveEditor live = AIChatState.liveEditorFor(pid);
        if (live != null && live.takeBack(request)) {
            tookBack(card, step, request, did);
            return;
        }
        setBusy(true);
        aiExecutor.execute(() -> {
            DirectRunner.Undone how = step != null && AIChatState.peekStep(pid) == step ? DirectRunner.takeBack(this, pid) : DirectRunner.Undone.MOVED_ON;
            com.fadcam.ui.faditor.ai.joybot.his.HisBack.Row row = how == DirectRunner.Undone.MOVED_ON
                    ? com.fadcam.ui.faditor.ai.joybot.his.HisBack.row(this, pid, request) : null;
            boolean there = row != null && row.plan.state == com.fadcam.ui.faditor.ai.joybot.his.HisUndo.State.THERE;
            boolean ask = there && !sure && !row.plan.heads.isEmpty();
            if (there && !ask) how = com.fadcam.ui.faditor.ai.joybot.his.HisBack.takeBack(this, pid, request) ? DirectRunner.Undone.YES : DirectRunner.Undone.FAILED;
            final DirectRunner.Undone end = how;
            runOnUiThread(() -> {
                setBusy(false);
                if (gone()) return;
                if (ask) {
                    askFirst(card, step, request, row);
                } else if (end == DirectRunner.Undone.YES) {
                    tookBack(card, step, request, did.isEmpty() && row != null ? row.entry.parts : did);
                    return;
                } else if (row != null) {
                    boolean said = noUndo(card, row) && !undoInWords;
                    if (fromHistory && historyShown != null) fillHistory(historyShown, 0, true);   // its row says why
                    else if (!said) addBotMessage(row.plan.why.isEmpty() ? "That's already out of the project." : row.plan.why);
                } else if (end == DirectRunner.Undone.MOVED_ON) {
                    addBotMessage("The project has changed since I did that, so I left it alone: going back would take the newer"
                            + " work along. The project's own Undo goes back one step at a time.");
                } else if (end == DirectRunner.Undone.GONE) {
                    card.retire("That project isn't there any more.");
                    addBotMessage("That project isn't there any more, so there's nothing to undo.");
                } else {
                    addBotMessage("I couldn't undo that one. The editor's undo button still can.");
                }
                undoInWords = fromHistory = false;
                refreshIdeas(false);
            });
        });
    }

    /** Asked by typing "undo that", or from the list of his changes: decides where he says why he can't. */
    private boolean undoInWords, fromHistory;

    private void tookBack(@NonNull JoybotChatViews.Card card, @Nullable AIChatState.Step step, @NonNull String request,
                          @NonNull java.util.List<com.fadcam.ui.faditor.ai.joybot.his.UndoWords.Part> did) {
        liveGone(card);
        undoInWords = fromHistory = false;
        if (step != null) cardForStep.remove(step);
        card.retire("Taken back.");
        AIChatState.markGone(projectId, request);
        addBotMessage(com.fadcam.ui.faditor.ai.joybot.his.UndoWords.gone(did));
        rememberUndone(did.isEmpty() ? step == null ? "your last change" : step.label : com.fadcam.ui.faditor.ai.joybot.his.UndoWords.said(did));
        refreshUndos();
        if (historyShown != null) fillHistory(historyShown, 0, true);
        refreshIdeas(false);
    }

    /** It would touch something newer: what would happen, then the same named button, or leave it. */
    private void askFirst(@NonNull JoybotChatViews.Card card, @Nullable AIChatState.Step step, @NonNull String request,
                          @NonNull com.fadcam.ui.faditor.ai.joybot.his.HisBack.Row row) {
        String q = com.fadcam.ui.faditor.ai.joybot.his.HisCards.question(row);
        JoybotChatViews.Card ask = JoybotChatViews.resultCard(this, q, null);
        ask.buttons.addView(JoybotChatViews.undoButton(this, com.fadcam.ui.faditor.ai.joybot.his.UndoWords.full(row.entry.parts), v -> {
            if (!idleOrSay()) return;
            messagesContainer.removeView(ask.root);
            takeBack(card, step, request, true);
        }));
        ask.buttons.addView(JoybotChatViews.cardButton(this, "Leave it", "Leave it as it is", v -> messagesContainer.removeView(ask.root)));
        messagesContainer.addView(ask.root);
        scrollToBottom();
        if (com.fadcam.BuildConfig.DEBUG) android.util.Log.i("JoybotSay", q);
        voice.speak(q);
    }

    /** His Undo goes from a card when it can't be done any more, and one line says why. False: no card had it. */
    private boolean noUndo(@NonNull JoybotChatViews.Card card, @NonNull com.fadcam.ui.faditor.ai.joybot.his.HisBack.Row row) {
        liveGone(card);
        boolean said = false;
        for (java.util.Iterator<HisUndoCard> it = undoCards.iterator(); it.hasNext(); ) {
            HisUndoCard u = it.next();
            if (u.card != card) continue;
            it.remove();
            said = true;
            if (row.plan.state == com.fadcam.ui.faditor.ai.joybot.his.HisUndo.State.BACK) {
                card.retire("Taken back.");
                continue;
            }
            card.buttons.removeView(u.button);
            TextView why = new TextView(this);
            why.setText(row.plan.why);
            why.setTextSize(12);
            why.setTextColor(Studio.INK_DIM);
            why.setPadding(0, dp(6), 0, 0);
            card.root.addView(why);
        }
        return said;
    }

    /** Coming back to the chat, and after an Undo: every card's Undo still true, or gone with its reason. */
    private void refreshUndos() {
        for (java.util.Iterator<HisUndoCard> it = undoCards.iterator(); it.hasNext(); ) if (!it.next().button.isEnabled()) it.remove();
        if (projectId == null || undoCards.isEmpty()) return;
        final String pid = projectId;
        final java.util.List<HisUndoCard> now = new java.util.ArrayList<>(undoCards.subList(Math.max(0, undoCards.size() - 6), undoCards.size()));
        aiExecutor.execute(() -> {
            for (HisUndoCard u : now) {
                com.fadcam.ui.faditor.ai.joybot.his.HisBack.Row row = com.fadcam.ui.faditor.ai.joybot.his.HisBack.row(this, pid, u.request);
                if (row == null || row.plan.state == com.fadcam.ui.faditor.ai.joybot.his.HisUndo.State.THERE) continue;
                runOnUiThread(() -> { if (!gone() && pid.equals(projectId) && u.button.isEnabled()) noUndo(u.card, row); });
            }
        });
    }

    // ── What he changed here: his own history ──────────────────────

    private void showHistory() {
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, "What I changed here", null);
        card.root.removeView(card.buttons);
        fillHistory(card, 0, false);
    }

    /** {@code skip} rows are on the card already; {@code again}: they are read afresh after an Undo. */
    private void fillHistory(@NonNull JoybotChatViews.Card card, int skip, boolean again) {
        if (projectId == null) return;
        final String pid = projectId;
        aiExecutor.execute(() -> {
            int page = com.fadcam.ui.faditor.ai.joybot.his.HisCards.PAGE;
            final java.util.List<com.fadcam.ui.faditor.ai.joybot.his.HisBack.Row> rows =
                    com.fadcam.ui.faditor.ai.joybot.his.HisBack.rows(this, pid, skip, page + 1);
            runOnUiThread(() -> {
                if (gone()) return;
                if (rows == null || rows.isEmpty() && skip == 0) {
                    if (!again) addBotMessage(rows == null ? "I couldn't read this project just now. Try again."
                            : "I haven't changed anything in this project yet. When I do, it's listed here, each change with its own Undo.");
                    return;
                }
                historyShown = card;
                if (skip == 0) while (card.root.getChildCount() > 1) card.root.removeViewAt(1);
                com.fadcam.ui.faditor.ai.joybot.his.HisCards.history(this, card, rows.subList(0, Math.min(page, rows.size())), rows.size() > page,
                        new com.fadcam.ui.faditor.ai.joybot.his.HisCards.Host() {
                            @Override public void undo(@NonNull com.fadcam.ui.faditor.ai.joybot.his.HisBack.Row row) {
                                undoFromHistory(card, row, false);
                            }

                            @Override public void older() { fillHistory(card, skip + page, false); }
                        });
                if (card.root.getParent() == null) {
                    messagesContainer.addView(card.root);
                    messageViews.add(card.root);
                    addTickerTick(false);
                    if (com.fadcam.BuildConfig.DEBUG) android.util.Log.i("JoybotSay", "history " + rows.size());
                    scrollToBottom();
                }
            });
        });
    }

    private void undoFromHistory(@NonNull JoybotChatViews.Card list, @NonNull com.fadcam.ui.faditor.ai.joybot.his.HisBack.Row row, boolean sure) {
        if (projectId == null || !idleOrSay()) return;
        AIChatState.Step top = AIChatState.peekStep(projectId);
        JoybotChatViews.Card own = null;
        for (HisUndoCard u : undoCards) if (u.request.equals(row.entry.id)) own = u.card;
        // The card it came with, or one nobody sees: what he says is the same either way.
        if (own == null) own = JoybotChatViews.resultCard(this, "", null);
        AIChatState.nameStep(projectId, row.entry.id, row.entry.parts);   // after a restart only the history knows the words
        historyShown = list;
        fromHistory = true;
        takeBack(own, top != null && top.request.equals(row.entry.id) ? top : null, row.entry.id, sure);
    }

    /** The history card to read afresh once an Undo is done. */
    @Nullable private JoybotChatViews.Card historyShown;


    /** What he did in this chat that is no step parked for the project (a setting, fingers, a change beside an open Studio). */
    private static final class Live {
        final JoybotChatViews.Card card;
        final Runnable undo;
        final long turn = AIChatState.nextTurn();

        Live(JoybotChatViews.Card card, Runnable undo) {
            this.card = card;
            this.undo = undo;
        }
    }

    /** Those still standing, newest last, for "undo that". */
    private final java.util.ArrayDeque<Live> lives = new java.util.ArrayDeque<>();

    private void liveDid(@NonNull JoybotChatViews.Card card, @NonNull Runnable undo) { lives.addLast(new Live(card, undo)); }

    private void liveGone(@NonNull JoybotChatViews.Card card) { lives.removeIf(l -> l.card == card); }

    /** Tells the model a change is gone, so he doesn't go on about it. */
    private void rememberUndone(@NonNull String what) {
        try {
            conversationHistory.add(new JSONObject().put("role", "user")
                    .put("content", "[The person pressed Undo on: " + what + ". That change is gone now.]"));
        } catch (Exception ignored) { }
    }

    private void undoByWords() {
        AIChatState.Step step = projectId == null ? null : AIChatState.peekOwn(projectId);
        Live live = lives.peekLast();
        if (live != null && (step == null || live.turn > step.turn)) { live.undo.run(); return; }
        if (step == null) {
            // These rooms keep their own list, his changes in it, and lend him its Undo.
            String own = roomUndo();
            if (own != null) {
                if (idleOrSay()) runAppAction(own, new org.json.JSONObject());
                return;
            }
            if (com.fadcam.ui.faditor.ai.joybot.JobKey.roomHasOwnWork(room.name())) {
                addBotMessage("The Undo button in " + roomWords() + " takes back the last thing done there, mine included.");
                return;
            }
            addBotMessage("There's nothing of mine to undo here. The editor's undo button undoes your own edits.");
            return;
        }
        JoybotChatViews.Card card = cardForStep.get(step);
        if (card == null) {
            card = JoybotChatViews.resultCard(this, didWords(step), null);
            messagesContainer.addView(card.root);
        }
        undoInWords = true;
        takeBack(card, step, step.request, false);
    }

    /** Go to the clip in the editor. From the lobby, open the editor first. */
    private void showMe(@NonNull String clipId) {
        AIChatState.requestsFor(projectId);
        AIChatState.showClipId = clipId;
        if (room != IdeaEngine.Room.STUDIO && projectId != null) {
            startActivity(new Intent(this, com.fadcam.ui.faditor.FaditorEditorActivity.class)
                    .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, projectId));
        }
        handToRoom();
    }

    /** "Show me how": the editor points at this tool's real button. Same route as showMe. */
    private void showHow(@NonNull String toolId) {
        AIChatState.requestsFor(projectId);
        AIChatState.showHowTool = toolId;
        if (room != IdeaEngine.Room.STUDIO && projectId != null) {
            startActivity(new Intent(this, com.fadcam.ui.faditor.FaditorEditorActivity.class)
                    .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, projectId));
        }
        handToRoom();
    }

    /** "Take me there": a tab of the main screen, or a screen that opens on its own. */
    private void route(@NonNull String where) {
        // BOT-7: a project Joybot just made ("new_studio_project") opens in the editor.
        if (where.startsWith("project:")) { openProject(where.substring("project:".length())); return; }
        if ("studio_audio".equals(where)) {
            startActivity(new Intent(this, com.fadcam.ui.faditor.FaditorEditorActivity.class)
                    .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_START_BLANK_AUDIO, true));
            finish();
            return;
        }
        if ("room".equals(where)) { handToRoom(); return; }    // the player shows a pop-up of its own (REB-REC)
        if (IdeaEngine.ROUTE_MOMENTS.equals(where)) {
            // The editor owns marks and their undo, so Joybot hands over: it opens its own tick-list sheet.
            AIChatState.requestsFor(projectId);
            AIChatState.offerMoments = true;
            if (room != IdeaEngine.Room.STUDIO && projectId != null) {
                startActivity(new Intent(this, com.fadcam.ui.faditor.FaditorEditorActivity.class)
                        .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, projectId));
            }
            handToRoom();
            return;
        }
        int tab;
        switch (where) {
            case IdeaEngine.ROUTE_RECORD: tab = 0; break;
            // Remote Studio, Smart Detection and the Library's Fonts and supplies: the app shell's own
            // doors (MainActivity open_overlay, the same ones the lobby uses; SHELL-04, 11-13).
            case "remote": openOverlay("remote"); return;
            case "finder": openOverlay("detect"); return;
            case "supplies": openOverlay("supplies"); return;
            case "tools": openOverlay("tools"); return;
            case "storyboard":
                startActivity(com.fadcam.ui.library.StoryBoardActivity.intent(this));
                finish();
                return;
            // The Lobby's own screens, not the classic FadCam tabs (lead, DOOR-1 10-28).
            case "library": openOverlay("library"); return;
            case "studio": openOverlay("projects"); return;
            case "setup": openOverlay("settings"); return;
            case "joybrush":
                startActivity(new Intent(this, cc.joycreator.joybrush.android.library.DrawingsActivity.class));
                finish();
                return;
            case "spritelab":
                // Sprite Lab edits a sheet inside a project, so it needs one open. The Lobby does the same
                // (LobbyFragment.enterRoom): with no project yet, the Studio is where one gets made.
                if (projectId == null) { route("studio"); return; }
                startActivity(new Intent(this, com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.class)
                        .putExtra(com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity.EXTRA_PROJECT_ID, projectId));
                finish();
                return;
            case "avatar":
                // The new Avatar Studio room (job 23), as the lobby's tile opens it: Topps, ready to play, and
                // every character in the folder (and the classic ones) under its Menu. Joybot's hands work there.
                startActivity(new Intent(this, cc.joycreator.avatar.AvatarRoomActivity.class));
                finish();
                return;
            case "space":
                // Space is a screen of its own (also reached from Setup > Storage), so it opens directly.
                startActivity(com.fadcam.joyfolder.studio.SpaceActivity.intent(this));
                finish();
                return;
            case "overlay_permission":
                // Android's "Display over other apps" page for Joy Creator: the person flips it there
                // (Joybot never changes a permission itself). The floating visualiser needs it.
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            android.net.Uri.parse("package:" + getPackageName())));
                }
                finish();
                return;
            case "textlab":
                // TextLab is its own room (the Lobby's tile opens it the same way); open already: back to it.
                if (cc.joycreator.textlab.TextLabRoom.isOpen()) { finish(); return; }
                startActivity(new Intent(this, cc.joycreator.textlab.TextLabActivity.class));
                finish();
                return;
            case "vislab":
                // VisLab is its own room (the Lobby's tile opens it the same way).
                startActivity(new Intent(this, com.fadcam.vislab.room.VisLabActivity.class));
                finish();
                return;
            case "bridge":
                // Connect your computer (BOT-6): its own screen, and the chat stays underneath.
                startActivity(com.fadcam.ui.faditor.ai.bridge.BridgeActivity.intent(this, projectId, room));
                return;
            case "trash":
                // The Trash is an overlay inside the main screen (the Lobby's logo-hold opens it).
                openOverlay("trash");
                return;
            default: return;
        }
        startActivity(new Intent(this, com.fadcam.MainActivity.class)
                .putExtra("navigate_to_tab", tab)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }

    /** A screen the main activity opens over the Lobby ({@code MainActivity} "open_overlay"). */
    private void openOverlay(@NonNull String which) {
        startActivity(new Intent(this, com.fadcam.MainActivity.class)
                .putExtra("open_overlay", which)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }

    // ── voice ──────────────────────────────────────────────────────────────

    private JoybotVoice voice;
    private static final int MIC_PERMISSION_REQUEST = 0x4A03;

    // ── Dictation (owner, 2026-10-14) ──────────────────────────────────────
    // "As soon as I stop or there's even a small gap to breathe, it will just submit." So the mic
    // never sends: tap it and talk, the words collect in the box across pauses (the listener
    // restarts after each phrase), tap it again to stop, then press Send when the thought is done.

    private boolean dictating;
    /** The box's text before the phrase being heard now. */
    private String dictBase = "";
    /** Phrases in a row that heard nothing: three and the mic switches itself off. */
    private int dictEmpty;

    // ── Hands-free (owner, 2026-10-15) ─────────────────────────────────────
    // For one-handed use. A request sent by voice (dictated and sent unedited, or held-mic dictation
    // that sends itself when talking stops) is read aloud when it finishes, even with read-aloud
    // off. Then Joybot listens once, up to six seconds, for "yes", "undo", "stop" or "no". One
    // follow-up exchange per voice request, then hands-free ends. Any tap on the screen, or Stop,
    // ends it. Export never runs by voice: "yes" only presses the newest card's lead button.

    private static final long HANDS_FREE_GAP_MS = 1500L;
    private static final long HANDS_FREE_LISTEN_MS = 6000L;
    private static final String VOICE_YES = "(yes|yeah|yep|yes please|go|go ahead|do it|do that)";
    private static final String VOICE_UNDO = "(undo|undo that|undo it|take (that|it) back|put it back)";
    private static final String VOICE_STOP = "(stop|stop it|stop that)";
    private static final String VOICE_NO = "(no|nope|no thanks|not now|cancel)";
    /** Tag on a card's lead (primary) button: the only button "yes" may press. */
    private static final String VOICE_LEAD = "joybot_voice_lead";

    /** This request was sent by voice: its reply is read aloud, then Joybot listens once. */
    private boolean handsFree;
    /** Held-mic dictation: the first pause sends what was said. */
    private boolean dictateToSend;
    /** The listening window after a voice reply is open. */
    private boolean handsFreeAnswering;
    private boolean handsFreeHeard;
    /** The one listening window has been used: the next reply is read, then hands-free ends. */
    private boolean handsFreeUsed;
    /** The next send is a voice answer's new request, so it stays hands-free. */
    private boolean handsFreeFollow;
    /** What dictation last put in the box: sent unedited, the request was sent by voice. */
    private String dictatedText;
    private final Handler handsFreeClock = new Handler(Looper.getMainLooper());
    private final Runnable handsFreeDeadline = this::handsFreeTimeUp;

    private void toggleDictation() {
        if (dictating) { stopDictation(); return; }
        startDictation(false);
    }

    /** Hold the mic: say it, and it sends itself when you stop talking. Turns hands-free on. */
    private void dictateAndSend() {
        if (dictating) { stopDictation(); return; }
        startDictation(true);
    }

    private boolean micGranted() {
        return androidx.core.content.ContextCompat.checkSelfPermission(this,
                android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private void startDictation(boolean sendWhenDone) {
        if (!micGranted()) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, MIC_PERMISSION_REQUEST);
            return;
        }
        if (!JoybotVoice.canListenInBackground(this)) { if (!sendWhenDone) startVoiceInput(); return; }
        voice.hush();
        dictating = true;
        dictateToSend = sendWhenDone;
        if (sendWhenDone) handsFree = true;
        dictEmpty = 0;
        paintMic();
        actor.setMood(JoybotView.Mood.LISTEN);
        listenForPhrase();
    }

    private void listenForPhrase() {
        if (!dictating || isFinishing()) return;
        dictBase = inputField.getText().toString().trim();
        voice.startListening(new JoybotVoice.Ears() {
            @Override public void onPartial(@NonNull String soFar) {
                if (!dictating) return;
                showDictated(soFar);
            }

            @Override public void onFinal(@Nullable String text) {
                if (dictateToSend) {
                    // Held-mic dictation: the first pause is the end, and what was said goes now.
                    stopDictation();
                    if (text == null) {
                        endHandsFree();
                        JoyToast.selectFirst(ChatPane.this,
                                "I didn't catch that. Hold the mic and try again.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    showDictated(text);
                    sendMessage();
                    return;
                }
                if (text != null) { dictEmpty = 0; showDictated(text); }
                else dictEmpty++;
                if (dictating && dictEmpty < 3) listenForPhrase();
                else if (dictating) stopDictation();
            }

            @Override public void onProblem(@NonNull String message) {
                stopDictation();
                endHandsFree();
                JoyToast.error(ChatPane.this, message, Toast.LENGTH_SHORT).show();
            }
        }, dictateToSend ? HANDS_FREE_GAP_MS : 4000L);
    }

    private void showDictated(@NonNull String phrase) {
        String t = dictBase.isEmpty() ? phrase : dictBase + " " + phrase;
        inputField.setText(t);
        inputField.setSelection(inputField.getText().length());
        dictatedText = t.trim();
    }

    private void stopDictation() {
        if (!dictating) return;
        dictating = false;
        dictateToSend = false;
        voice.stopListening();
        paintMic();
        actor.setMood(JoybotView.Mood.IDLE);
    }

    /** ON is solid cyan with the icon cut out (house rule); off is the plain mic. */
    private void paintMic() {
        ImageButton mic = findViewById(R.id.chat_mic);
        if (mic == null) return;
        if (dictating) {
            android.graphics.drawable.GradientDrawable on = new android.graphics.drawable.GradientDrawable();
            on.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            on.setColor(com.fadcam.ui.faditor.Studio.ARMED);
            mic.setBackground(on);
            mic.setImageTintList(android.content.res.ColorStateList.valueOf(com.fadcam.ui.faditor.Studio.GROUND));
            inputField.setHint(handsFreeAnswering ? "Listening\u2026 say yes, undo, stop or no"
                    : dictateToSend ? "Listening\u2026 stop talking and it sends"
                    : "Listening\u2026 tap the mic to stop, then Send");
        } else {
            android.util.TypedValue tv = new android.util.TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true);
            mic.setBackgroundResource(tv.resourceId);
            mic.setImageTintList(android.content.res.ColorStateList.valueOf(Studio.INK_DIM));
            inputField.setHint(com.fadcam.R.string.chat_ask_anything);
        }
    }

    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        if (requestCode == MIC_PERMISSION_REQUEST && grantResults.length > 0
                && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            toggleDictation();
        }
    }

    // ── the slide flow ─────────────────────────────────────────────────────

    // ── hands-free: the reply, the one listening window, the short words ──────

    /** A voice request's reply: read aloud even with read-aloud off, then listen once if allowed. */
    private void handsFreeSay(@NonNull String reply) {
        final boolean listenAfter = !handsFreeUsed;
        voice.speakNow(reply, () -> {
            if (!handsFree || isFinishing() || isDestroyed()) return;
            if (listenAfter) listenForAnswer(); else endHandsFree();
        });
    }

    /** The one listening window after a voice reply: up to six seconds for a short answer. */
    private void listenForAnswer() {
        if (!handsFree || isFinishing() || isDestroyed()) return;
        // No permission prompt in the middle of a reply: without the mic, hands-free just stops.
        if (!micGranted() || !JoybotVoice.canListenInBackground(this)) { endHandsFree(); return; }
        handsFreeUsed = true;
        handsFreeAnswering = true;
        handsFreeHeard = false;
        dictating = true;
        paintMic();
        actor.setMood(JoybotView.Mood.LISTEN);
        voice.startListening(new JoybotVoice.Ears() {
            @Override public void onPartial(@NonNull String soFar) {
                if (handsFreeAnswering) handsFreeHeard = true;
            }

            @Override public void onFinal(@Nullable String text) {
                if (handsFreeAnswering) heardAnswer(text);
            }

            @Override public void onProblem(@NonNull String message) {
                if (handsFreeAnswering) endHandsFree();
            }
        }, HANDS_FREE_GAP_MS);
        handsFreeClock.postDelayed(handsFreeDeadline, HANDS_FREE_LISTEN_MS);
    }

    /** Six seconds went by: words already heard are let in; silence ends hands-free. */
    private void handsFreeTimeUp() {
        if (!handsFreeAnswering) return;
        if (handsFreeHeard) voice.stopListening(); else endHandsFree();
    }

    /** What was said in the window: a short answer acts, anything else becomes a new request. */
    private void heardAnswer(@Nullable String said) {
        handsFreeAnswering = false;
        handsFreeClock.removeCallbacks(handsFreeDeadline);
        stopDictation();
        String t = said == null ? "" : norm(said);
        if (t.isEmpty()) { endHandsFree(); return; }
        if (t.matches(VOICE_YES)) {
            int how = sayYesToNewestCard();
            // Pressed: hands-free stays on, so the card's reply is read and then it ends.
            if (how == 1) return;
            addBotMessage(how == 2 ? "Tap the button on that card to do it." : "Nothing is waiting for a yes right now.");
            endHandsFree();
            return;
        }
        if (t.matches(VOICE_UNDO)) { endHandsFree(); undoByWords(); return; }
        if (t.matches(VOICE_STOP)) { stopWorking(); return; }
        if (t.matches(VOICE_NO)) { endHandsFree(); addBotMessage("Okay."); return; }
        // Anything else is a new request, sent as a dictated one is: its reply is read aloud.
        inputField.setText(said.trim());
        handsFreeFollow = true;
        sendMessage();
    }

    /**
     * "Yes" by voice presses the lead button of the NEWEST card on screen, if it has one. Returns 1
     * when pressed, 2 when the newest card has no voice-safe lead (Export's card never does), 0 when
     * there is no card.
     */
    private int sayYesToNewestCard() {
        for (int i = messagesContainer.getChildCount() - 1; i >= 0; i--) {
            View c = messagesContainer.getChildAt(i);
            if (!JoybotChatViews.CARD_TAG.equals(c.getTag())) continue;
            View lead = c.findViewWithTag(VOICE_LEAD);
            if (lead == null || !lead.isEnabled()) return 2;
            lead.performClick();
            return 1;
        }
        return 0;
    }

    /** Hands-free is over: nothing more is listened for, and no reply is read on. */
    private void endHandsFree() {
        if (handsFree) voice.hush();
        boolean listening = handsFreeAnswering || dictateToSend;
        handsFree = false;
        handsFreeAnswering = false;
        handsFreeHeard = false;
        handsFreeClock.removeCallbacks(handsFreeDeadline);
        if (listening) stopDictation();
    }

    /** Any tap on the screen ends hands-free: the person is back at the phone. */
    public void onTouch(@NonNull android.view.MotionEvent ev) {
        if (handsFree && ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) endHandsFree();
    }

    /** Start "help me make a slide"; {@code kind} skips the first question when already known. */
    private void startSlideFlow(@Nullable String kind) {
        if (projectId == null) return;
        final String pid = projectId;
        aiExecutor.execute(() -> {
            String name = "";
            int clips = 0, here = -1;
            try {
                com.fadcam.ui.faditor.model.FaditorProject p =
                        new com.fadcam.ui.faditor.project.ProjectStorage(this).load(pid);
                if (p != null) {
                    name = p.getName() == null ? "" : p.getName();
                    clips = p.getTimeline().getClipCount();
                    if (room == IdeaEngine.Room.STUDIO) here = clipIndexAt(p, playheadMs(-1));
                }
            } catch (Exception ignored) { }
            final SlideFlow f = new SlideFlow(name, clips, here,
                    room == IdeaEngine.Room.STUDIO ? playheadMs(-1) : -1);
            if (kind != null) f.startingWith(kind);
            runOnUiThread(() -> {
                slideFlow = f;
                askSlide();
            });
        });
    }

    private static int clipIndexAt(@NonNull com.fadcam.ui.faditor.model.FaditorProject p, long ms) {
        if (ms < 0) return -1;
        com.fadcam.ui.faditor.model.Timeline tl = p.getTimeline();
        return ms < tl.getVideoTrackDurationMs() ? com.fadcam.ui.faditor.model.PreviewClock.clipAt(tl, ms) : -1;
    }

    private void askSlide() {
        SlideFlow f = slideFlow;
        if (f == null) return;
        SlideFlow.Question q = f.question();
        addBotMessage(q.text);
        voice.speak(q.text);
        actor.setMood(JoybotView.Mood.TALK);
        actor.postDelayed(() -> { if (!busy) actor.setMood(JoybotView.Mood.IDLE); }, 900L);
        JoybotChatViews.fillChoices(chipsRow, q.choices, "Never mind", c -> {
            if (c == null) { cancelSlideFlow(); return; }
            addUserMessage(c.label);
            answerSlide(c.id);
        });
        chipsScroll.setVisibility(View.VISIBLE);
        chipsScroll.scrollTo(0, 0);
        if (q.wantsTyping) {
            if (q.prefill != null && inputField.getText().toString().trim().isEmpty()) {
                inputField.setText(q.prefill);
                inputField.setSelection(inputField.getText().length());
            }
            inputField.requestFocus();
        }
    }

    private void answerSlide(@NonNull String answer) {
        SlideFlow f = slideFlow;
        if (f == null) return;
        SlideFlow.Stage was = f.stage();
        if (!f.answer(answer)) {
            addBotMessage("Sorry, I didn't catch that — pick one of the buttons, or say it another way.");
            return;
        }
        // The words are in; whatever was pre-filled for them must not linger into the next answer.
        if (was == SlideFlow.Stage.TEXT) inputField.setText("");
        if (f.stage() != SlideFlow.Stage.DONE) { askSlide(); return; }
        slideFlow = null;
        inputField.setText("");
        Map<String, Object> args = f.toolArgs();
        Idea build = Idea.of("slide_built", Idea.Kind.DIRECT, "Make the slide")
                .say(f.summary())
                .undo(f.summary().replace(".", ""))
                .step(new Idea.Step("generate_slide", args))
                .build();
        if (!AiService.ready(this, apiKey)) {
            addBotMessage("Building it with my built-in design (connect an AI in ⚙ for a custom one)…");
        } else {
            addBotMessage("Designing it now — this takes a few seconds…");
        }
        runDirect(build, null);
    }

    private void cancelSlideFlow() {
        slideFlow = null;
        awaitingPictureSubject = false;
        pictureReference = null;
        addBotMessage("No problem.");
        if (currentOffer != null) showChips(currentOffer.ideas); else refreshIdeas(false);
    }

    // ── pictures (roadmap 3.10) ─────────────────────────────────────────────

    /** Waiting for "what should the picture show?". */
    private boolean awaitingPictureSubject;
    /** The person's own picture to make the new one from (a "data:" URL), or null. */
    @Nullable private String pictureReference;

    /** "Make a picture", optionally already knowing what of. */
    private void startPictureFlow(@Nullable String subject) {
        if (subject == null || subject.trim().length() < 3) {
            awaitingPictureSubject = true;
            addBotMessage("What should the picture show?");
            voice.speak("What should the picture show?");
            JoybotChatViews.fillChoices(chipsRow, new ArrayList<>(), "Never mind", c -> {
                awaitingPictureSubject = false;
                cancelSlideFlow();
            });
            chipsScroll.setVisibility(View.VISIBLE);
            inputField.requestFocus();
            return;
        }
        awaitingPictureSubject = false;
        offerPictureWays(subject.trim());
    }

    /**
     * True when the chat was opened from JoyBrush and its drawing is open (BOT4-d): the open drawing can be a
     * picture's reference, and the result can go back into it.
     */
    private boolean drawingHere() {
        return room == IdeaEngine.Room.JOYBRUSH && com.fadcam.ui.faditor.ai.joybot.JoybotDrawingRef.open();
    }

    /** The ways to get it: here (priced), from the open drawing (priced, BOT4-d), or free through their own AI app. */
    private void offerPictureWays(@NonNull String subject) {
        hideChips();
        final boolean canPay = JoybotPictures.canGenerate(this);
        final boolean drawing = canPay && drawingHere();
        final boolean attached = pictureReference != null;
        aiExecutor.execute(() -> {
            String model = JoybotPictures.model(this);
            String price = canPay ? JoybotPictures.priceWords(model) : null;
            // Offer the drawing only to a model that looks at pictures (else it would be quietly left out).
            boolean drawingFits = drawing && ModelCatalog.maxReferences(this, model) > 0;
            runOnUiThread(() -> {
                List<SlideFlow.Choice> ways = new ArrayList<>();
                if (drawingFits) {
                    ways.add(choice("drawing", (attached ? "Make it from my drawing and the picture"
                                    : "Make it from my drawing") + (price != null ? " — " + price : ""),
                            "Joybot sends what you selected (or the whole drawing, with its paper) as the starting "
                                    + "point and makes it with your OpenRouter key"
                                    + (price != null ? "; OpenRouter lists it at " + price : "")));
                }
                if (canPay) {
                    ways.add(choice("make", (drawingFits ? (attached ? "Make it from the picture only" : "Make it from words only")
                                    : "Make it here") + (price != null ? " — " + price : ""),
                            "Joybot makes it with your OpenRouter key"
                                    + (price != null ? "; OpenRouter lists it at " + price : "")));
                }
                ways.add(choice("handoff", "Ask my ChatGPT or Gemini (free)",
                        "I write the request; you make it in your own AI app and share it back"));
                addBotMessage(canPay
                        ? "I can make it here, or you can make it free in your own AI app and share it back."
                        : "Make it free in your own AI app (ChatGPT, Gemini…) and share it back — "
                          + "I'll write the request for you." + (AiService.isCustom(this) ? ""
                          : " With an OpenRouter key I can also make it right here."));
                JoybotChatViews.fillChoices(chipsRow, ways, "Never mind", c -> {
                    if (c == null) { cancelSlideFlow(); return; }
                    addUserMessage(c.label);
                    if ("make".equals(c.id)) makePicture(subject);
                    else if ("drawing".equals(c.id)) makePicture(subject, true);
                    else handOffPicture(subject);
                });
                chipsScroll.setVisibility(View.VISIBLE);
                chipsScroll.scrollTo(0, 0);
            });
        });
    }

    @NonNull
    private static SlideFlow.Choice choice(String id, String label, String hint) {
        return SlideFlow.choiceOf(id, label, hint);
    }

    /** The canvas shape for pictures, read from the project. Blocking. */
    @NonNull
    private String canvasPreset() {
        if (projectId == null) return "16:9";
        try {
            com.fadcam.ui.faditor.model.FaditorProject p =
                    new com.fadcam.ui.faditor.project.ProjectStorage(this).load(projectId);
            return p == null || p.getCanvasPreset() == null ? "16:9" : p.getCanvasPreset();
        } catch (Exception e) {
            return "16:9";
        }
    }

    private void makePicture(@NonNull String subject) {
        makePicture(subject, false);
    }

    /**
     * Make the picture (the person already tapped the priced button). [fromDrawing]: the open JoyBrush drawing goes
     * along as a reference, after any attached picture, up to what the model takes (BOT4-d). Beside an open drawing
     * the job remembers the drawing's revision as it starts, so its result never replaces later strokes.
     */
    private void makePicture(@NonNull String subject, boolean fromDrawing) {
        setBusy(true);
        actor.setMood(JoybotView.Mood.WORK);
        final String ref = pictureReference;
        pictureReference = null;
        final boolean beside = drawingHere();
        final boolean useDrawing = fromDrawing && beside;
        addBotMessage((useDrawing ? (ref != null ? "Making it from your drawing and your picture" : "Making it from your drawing")
                : ref != null ? "Making it from your picture" : "Making it")
                + " — this usually takes 5 to 30 seconds…");
        final String pid = projectId;
        aiExecutor.execute(() -> {
            String err = null;
            JoybotPictures.Saved saved = null;
            Bitmap thumb = null;
            byte[] bytes = null;
            // The drawing as it is now, before anything is made from it (BOT4-d).
            String startRevision = beside ? com.fadcam.ui.faditor.ai.joybot.JoybotDrawingRef.revision() : null;
            try {
                java.util.List<String> refs = null;
                if (useDrawing) {
                    String drawingUrl = com.fadcam.ui.faditor.ai.joybot.JoybotDrawingRef.make().url;
                    int max = ModelCatalog.maxReferences(this, JoybotPictures.model(this));
                    String dropped = com.fadcam.ui.faditor.ai.joybot.PictureRefs.droppedWords(ref, drawingUrl, max);
                    if (dropped != null) runOnUiThread(() -> addBotMessage(dropped));
                    refs = com.fadcam.ui.faditor.ai.joybot.PictureRefs.keep(ref, drawingUrl, max);
                } else if (ref != null) {
                    refs = java.util.Collections.singletonList(ref);
                }
                JoybotPictures.Picture pic = JoybotPictures.generate(this, subject, canvasPreset(), refs);
                bytes = pic.bytes;
                saved = JoybotPictures.save(this, pid, pic, subject);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 2;
                thumb = BitmapFactory.decodeByteArray(pic.bytes, 0, pic.bytes.length, o);
            } catch (JoybotPictures.Problem p) {
                err = p.getMessage();
            } catch (Exception | OutOfMemoryError e) {
                err = "Making the picture failed.";
            }
            final String e = err;
            final JoybotPictures.Saved u = saved;
            final Bitmap b = thumb;
            final byte[] made = bytes;
            // Read where the drawing stands now the picture is here: the card says so before anything is put in.
            final String nowRevision = startRevision == null || err != null ? null
                    : com.fadcam.ui.faditor.ai.joybot.JoybotDrawingRef.revision();
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                setBusy(false);
                if (e != null) {
                    addBotMessage(e);
                    voice.speak(e);
                    nervous();
                    refreshIdeas(false);
                    return;
                }
                showPictureCard(subject, u, b, made, startRevision, nowRevision, useDrawing);
            });
        });
    }

    /**
     * The new picture in the chat, with a way onto the timeline, or (made beside an open drawing, BOT4-d) into the
     * drawing on its own new layer; Joybot flies up to show it off. [startRevision]/[nowRevision] are the drawing's
     * revision when the job started and when the picture arrived (null = not beside a drawing).
     */
    private void showPictureCard(@NonNull String subject, @NonNull JoybotPictures.Saved saved,
                                 @Nullable Bitmap thumb, @Nullable byte[] bytes,
                                 @Nullable String startRevision, @Nullable String nowRevision, boolean fromDrawing) {
        final Uri uri = saved.uri;
        com.fadcam.ui.faditor.ai.joybot.PictureRefs.Place place =
                com.fadcam.ui.faditor.ai.joybot.PictureRefs.decide(startRevision, nowRevision);
        final boolean intoDrawing = bytes != null && (place == com.fadcam.ui.faditor.ai.joybot.PictureRefs.Place.SAME
                || place == com.fadcam.ui.faditor.ai.joybot.PictureRefs.Place.CHANGED);
        String drawingWords = intoDrawing ? com.fadcam.ui.faditor.ai.joybot.PictureRefs.cardWords(place,
                com.fadcam.ui.faditor.ai.joybot.PictureRefs.nameOf(startRevision)) : null;
        String videoWords = projectId == null ? null
                : "In line adds it to the main track as a 5-second picture clip: the video gets "
                + "longer and what follows moves later. On top puts it over what's already there "
                + "as a new layer: the length stays the same, good for stacking.";
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this,
                "Here it is — saved as " + saved.where() + ".",
                drawingWords == null ? videoWords : videoWords == null ? drawingWords : drawingWords + "\n\n" + videoWords);
        if (intoDrawing) {
            final byte[] picture = bytes;
            final String start = startRevision;
            card.buttons.addView(JoybotChatViews.cardButton(this, "Put it in the drawing",
                    "Add it to the drawing on its own new layer; nothing you drew is replaced (one undo)",
                    v -> putInDrawing(subject, picture, start)));
        }
        if (thumb != null) {
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(thumb);
            iv.setAdjustViewBounds(true);
            iv.setMaxHeight(dp(260));
            iv.setPadding(0, dp(8), 0, 0);
            card.root.addView(iv, 1);
        }
        if (projectId != null) {
            card.buttons.addView(JoybotChatViews.cardButton(this, "In line",
                    "Add it at the playhead as a picture clip; the video gets longer (one undo)",
                    v -> putInVideo(uri, false)));
            card.buttons.addView(JoybotChatViews.cardButton(this, "On top",
                    "Put it over the video at the playhead as a new layer; the length stays the same (one undo)",
                    v -> putInVideo(uri, true)));
        }
        card.buttons.addView(JoybotChatViews.cardButton(this, "Another one",
                "Make a new version of the same picture", v -> makePicture(subject, fromDrawing)));
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        addTickerTick(false);
        scrollToBottom();
        voice.speak("Here it is.");
        refreshIdeas(false);
        try {
            conversationHistory.add(new JSONObject().put("role", "assistant")
                    .put("content", "I made a picture of: " + subject + ". It is saved in the Joy Creator folder."));
        } catch (Exception ignored) { }
        showOff(card.root);
    }

    /**
     * "Put it in the drawing" (BOT4-d): onto its own new layer through JoyBrush's place path, one Undo. The drawing's
     * revision is read again first: if it moved on since [startRevision] the person's strokes stay and the words say
     * so; if another drawing is open (or none), nothing is put in.
     */
    private void putInDrawing(@NonNull String subject, @NonNull byte[] picture, @NonNull String startRevision) {
        aiExecutor.execute(() -> {
            com.fadcam.ui.faditor.ai.joybot.PictureRefs.Place p = com.fadcam.ui.faditor.ai.joybot.PictureRefs.decide(
                    startRevision, com.fadcam.ui.faditor.ai.joybot.JoybotDrawingRef.revision());
            String name = com.fadcam.ui.faditor.ai.joybot.PictureRefs.nameOf(startRevision);
            String words = com.fadcam.ui.faditor.ai.joybot.PictureRefs.placeWords(p, name);
            String err = null;
            if (p == com.fadcam.ui.faditor.ai.joybot.PictureRefs.Place.SAME
                    || p == com.fadcam.ui.faditor.ai.joybot.PictureRefs.Place.CHANGED) {
                try {
                    com.fadcam.ui.faditor.ai.joybot.JoybotDrawingRef.place(picture, subject);
                } catch (JoybotPictures.Problem e) {
                    err = e.getMessage();
                }
            } else {
                err = words;
            }
            final String e = err;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (e != null) {
                    addBotMessage(e);
                    voice.speak(e);
                    return;
                }
                addBotMessage(words);
                JoyToast.done(this, words, Toast.LENGTH_LONG).show();
                handToRoom();
            });
        });
    }

    /** Onto the timeline through the share hand-off: the editor inserts it at the playhead. */
    private void putInVideo(@NonNull Uri uri, boolean onTop) {
        if (projectId == null) return;
        if (onTop) {
            AIChatState.putLayerInsert(projectId, uri);
        } else {
            java.util.List<Uri> one = new ArrayList<>();
            one.add(uri);
            com.fadcam.joyfolder.studio.ShareInbox.put(projectId, one);
        }
        if (room != IdeaEngine.Room.STUDIO) {
            startActivity(new Intent(this, com.fadcam.ui.faditor.FaditorEditorActivity.class)
                    .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, projectId));
        }
        handToRoom();
    }

    /** The free route: their own AI app makes it; Share to Joy Creator brings it back. */
    private void handOffPicture(@NonNull String subject) {
        pictureReference = null;
        aiExecutor.execute(() -> {
            String p = JoybotPictures.handoffPrompt(subject, canvasPreset());
            runOnUiThread(() -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Picture request", p));
                addBotMessage("I copied this request:\n\n“" + p + "”\n\nPick your AI app, make the "
                        + "picture there, then tap Share → Joy Creator and it lands in this project.");
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, p);
                try {
                    startActivity(Intent.createChooser(send, "Make it with…"));
                } catch (Exception ignored) { }
                refreshIdeas(false);
            });
        });
    }

    /** "Make a picture of a red fox" → "a red fox"; null when it isn't a picture request. */
    @Nullable
    static String pictureSubject(@NonNull String text) {
        String t = text.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "(?i)^(please\\s+)?(can you\\s+)?(make|generate|create|draw|paint)\\s+(me\\s+)?(a|an)?\\s*"
                        + "(picture|image|photo|illustration|drawing|thumbnail|background)\\s*(of|showing|with)?\\s*(.*)$")
                .matcher(t);
        if (!m.find()) return null;
        return m.group(8) == null ? "" : m.group(8).replaceAll("[.!?]+$", "").trim();
    }

    // ── busy, stop, and what a typed sentence might mean ─────────────────────

    private void setBusy(boolean b) {
        busy = b;
        runOnUiThread(() -> {
            stopButton.setVisibility(b ? View.VISIBLE : View.GONE);
            sendButton.setVisibility(b ? View.GONE : View.VISIBLE);
            View mic = findViewById(R.id.chat_mic);
            if (mic != null) mic.setVisibility(b ? View.GONE : View.VISIBLE);
            if (b) hideChips();
        });
    }

    private static final String STOPPED = "Stopped.";

    /** A stopped request has let go: his "Stopped." bubble now also says what was already done, or that nothing was. */
    private void sayHowItStands(@NonNull JoybotAgent.Finished f) {
        if (f.standing.isEmpty()) return;
        String full = STOPPED + " " + f.standing;
        for (int i = messagesContainer.getChildCount() - 1; i >= 0; i--) {
            View v = messagesContainer.getChildAt(i);
            if (!"bot".equals(v.getTag()) || !(v instanceof FrameLayout) || !(((FrameLayout) v).getChildAt(0) instanceof TextView)) continue;
            TextView tv = (TextView) ((FrameLayout) v).getChildAt(0);
            if (!STOPPED.contentEquals(tv.getText())) continue;
            tv.setText(JoybotChatViews.styled(full));
            for (int k = 1; k < ((FrameLayout) v).getChildCount(); k++) ((FrameLayout) v).getChildAt(k).setTag(full);   // copy, report
            synchronized (messageLog) {
                for (int k = messageLog.size() - 1; k >= 0; k--) {
                    if (!STOPPED.equals(messageLog.get(k)[1])) continue;
                    messageLog.get(k)[1] = full;
                    break;
                }
            }
            if (com.fadcam.BuildConfig.DEBUG) android.util.Log.i("JoybotSay", full);
            return;
        }
    }

    /** What his bubble says while there is no answer in it yet. */
    private static boolean isWaitingWords(@Nullable String said) {
        return said != null && (said.equals("Thinking…") || said.equals("Looking…") || said.equals("Working…")
                || said.startsWith("I'm finishing “") && said.endsWith("first, then I'll do this."));
    }

    /** Stop button: end the reply being written; tool runs stop between steps. */
    private void stopWorking() {
        if (talkWaiting) {
            stopTalk();
            return;
        }
        cancelled = true;
        JoybotJobs.cancel(projectId);
        voice.hush();
        endHandsFree();
        JoybotAgent.cancel(chatKey);   // this chat's requests only
        // Nothing of the answer yet: his waiting bubble becomes "Stopped.", or it would say "Thinking…" for good above it.
        String last = null;
        synchronized (messageLog) {
            String[] m = messageLog.isEmpty() ? null : messageLog.get(messageLog.size() - 1);
            if (m != null && "bot".equals(m[0])) last = m[1];
        }
        if (isWaitingWords(last)) updateLastBotMessage(STOPPED);
        else addBotMessage(STOPPED);
        actor.setMood(JoybotView.Mood.IDLE);
        setBusy(false);
        refreshIdeas(false);
    }

    // ══ BOT-7: the lobby's guide, the create tree, the tour ═════════════════════════════
    // Owner 11-15: in the lobby Joybot is a wizard, butler, custodian, co-pilot and tour guide.
    // Buttons first, no typing needed; the create tree lands you in the right room already set up.

    /** A walk through "Create something", or null. */
    @Nullable private com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow createFlow;
    /** The Library, read when the tree starts (sprite sheets to edit, things to find). */
    @Nullable private List<com.fadcam.ui.library.LibraryItem> libraryItems;
    @Nullable private com.fadcam.ui.library.LibraryGlance libraryGlance;
    /** "Show me around": its stops and where we are; null when no tour is on. */
    @Nullable private List<com.fadcam.ui.faditor.ai.joybot.LobbyGuide.Stop> tourStops;
    private int tourAt;

    /** Joybot's words in a room's colours (BOT-7: the colour says where it happens). */
    private void addBotMessageIn(@NonNull String text, @NonNull String inRoom) {
        addBotMessage(text);
        // Remember the room with the words, so a reopened chat shows them in the same colours.
        synchronized (messageLog) {
            int last = messageLog.size() - 1;
            if (last >= 0 && "bot".equals(messageLog.get(last)[0]) && text.equals(messageLog.get(last)[1])) {
                messageLog.set(last, new String[]{"bot", text, inRoom});
            }
        }
        View last = messageViews.isEmpty() ? null : messageViews.get(messageViews.size() - 1);
        if (last instanceof FrameLayout && ((FrameLayout) last).getChildAt(0) instanceof TextView) {
            com.fadcam.ui.faditor.ai.joybot.RoomTint.bubble((TextView) ((FrameLayout) last).getChildAt(0),
                    com.fadcam.ui.faditor.ai.joybot.RoomTint.forRoom(this, inRoom));
        }
    }

    /** This screen is closing or closed: nothing more to show or start. */
    private boolean gone() {
        return isFinishing() || isDestroyed();
    }

    /** The chips row, shown (the BOT-7 rows fill it themselves). */
    private void showRow() {
        chipsScroll.scrollTo(0, 0);
        if (chipsScroll.getVisibility() != View.VISIBLE) {
            chipsScroll.setVisibility(View.VISIBLE);
            com.fadcam.ui.motion.Motion.enter(chipsScroll, 0);
        }
    }

    /** A lobby button (Create something, Help, Show me around, What can I do…). True when it was one. */
    private boolean runLobbyIdea(@NonNull Idea idea) {
        switch (idea.flow) {
            case com.fadcam.ui.faditor.ai.joybot.LobbyGuide.CREATE:
                startCreate(com.fadcam.ui.faditor.ai.joybot.CreateTree.kind(idea.target), null);
                return true;
            case com.fadcam.ui.faditor.ai.joybot.LobbyGuide.HELP: showHelp(); return true;
            case com.fadcam.ui.faditor.ai.joybot.LobbyGuide.TOUR: startTour(); return true;
            case com.fadcam.ui.faditor.ai.joybot.LobbyGuide.WHAT: showWhat(); return true;
            case com.fadcam.ui.faditor.ai.joybot.LobbyGuide.OPEN_LAST:
                if (lastProjectId != null) {
                    addBotMessageIn("Opening it in the Studio.", "studio");
                    final String id = lastProjectId;
                    messagesContainer.postDelayed(() -> { if (!gone()) openProject(id); }, 700L);
                }
                return true;
            case com.fadcam.ui.faditor.ai.joybot.LobbyGuide.CONNECT: setupFlow.start(); return true;
            default: return false;
        }
    }

    /** "What can I do?" in the lobby: the answer, and its buttons. */
    private void showWhat() {
        boolean online = AiService.ready(this, apiKey);
        addBotMessage(com.fadcam.ui.faditor.ai.joybot.LobbyGuide.whatCanIDo(online, lastProjectName()));
        showChips(com.fadcam.ui.faditor.ai.joybot.LobbyGuide.whatButtons(online, lastProjectName()));
    }

    /** Help: common questions as buttons, each answered by the help book (no AI). */
    private void showHelp() {
        addBotMessage(com.fadcam.ui.faditor.ai.joybot.LobbyGuide.helpIntro());
        List<String> qs = com.fadcam.ui.faditor.ai.joybot.LobbyGuide.HELP_QUESTIONS;
        String[][] b = new String[qs.size() + 1][];
        for (int i = 0; i < qs.size(); i++) b[i] = new String[]{qs.get(i), qs.get(i), "Ask: " + qs.get(i)};
        b[qs.size()] = new String[]{"Type a question", com.fadcam.ui.faditor.ai.joybot.CreateTree.TYPE_OWN, "Ask in your own words"};
        com.fadcam.ui.faditor.ai.joybot.CreateBubbles.buttons(chipsRow, b, null, id -> {
            if (com.fadcam.ui.faditor.ai.joybot.CreateTree.TYPE_OWN.equals(id)) { focusTyping("How do I…"); return; }
            inputField.setText(id);
            sendMessage();
        });
        showRow();
    }

    private void focusTyping(@NonNull String hint) {
        inputField.setHint(hint);
        inputField.requestFocus();
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.showSoftInput(inputField, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
    }

    // ── the create tree ─────────────────────────────────────────────────────

    /** Starts "Create something", at the bubbles or (when the words named one) at a kind. */
    private void startCreate(@Nullable com.fadcam.ui.faditor.ai.joybot.CreateTree.Kind kind, @Nullable String said) {
        tourStops = null;
        createFlow = new com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow(
                com.fadcam.ui.faditor.ai.joybot.CreateUsage.counts(this),
                new ArrayList<com.fadcam.ui.faditor.ai.joybot.CreateTree.Choice>());
        if (kind != null) createFlow.startingWith(kind, said);
        readLibraryForCreate();
        askCreate();
    }

    /** Reads the Library once (main-thread callbacks), for sheets to edit and things to find. */
    private void readLibraryForCreate() {
        if (libraryGlance != null) return;
        libraryGlance = new com.fadcam.ui.library.LibraryGlance(this);
        libraryGlance.loadAll((items, complete) -> {
            if (gone()) return;
            libraryItems = new ArrayList<>(items);
            com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow f = createFlow;
            if (f != null) {
                f.setSheets(sheetChoices());
                // Waiting on the sheets question: ask it again now they're known.
                com.fadcam.ui.faditor.ai.joybot.CreateTree.Question q = f.question();
                if (complete && q != null && q.ask == com.fadcam.ui.faditor.ai.joybot.CreateTree.Ask.SHEET) askCreate();
            }
        });
    }

    /** The newest sprite sheets, as buttons. */
    @NonNull
    private List<com.fadcam.ui.faditor.ai.joybot.CreateTree.Choice> sheetChoices() {
        List<com.fadcam.ui.faditor.ai.joybot.CreateTree.Choice> out = new ArrayList<>();
        List<com.fadcam.ui.library.LibraryItem> all = libraryItems;
        if (all == null) return out;
        List<com.fadcam.ui.library.LibraryItem> sheets = new ArrayList<>();
        for (com.fadcam.ui.library.LibraryItem it : all) {
            if (it.kind == com.fadcam.ui.library.LibraryKind.SPRITE_SHEETS) sheets.add(it);
        }
        sheets.sort((a, b) -> Long.compare(b.modified, a.modified));
        for (int i = 0; i < sheets.size() && out.size() < 4; i++) {
            com.fadcam.ui.library.LibraryItem it = sheets.get(i);
            out.add(new com.fadcam.ui.faditor.ai.joybot.CreateTree.Choice(it.key, it.name,
                    it.parentName != null ? "In “" + it.parentName + "”" : "Open it in Sprite Lab"));
        }
        return out;
    }

    /** Says the tree's next step: the bubbles, a question with its buttons, or lands. */
    private void askCreate() {
        com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow f = createFlow;
        if (f == null) return;
        if (f.picking()) {
            addBotMessage("What shall we make? The ones you make most come first.");
            com.fadcam.ui.faditor.ai.joybot.CreateBubbles.kinds(chipsRow, f.kinds(), this::answerCreate);
            showRow();
            return;
        }
        if (f.done()) { land(f.landing()); return; }
        com.fadcam.ui.faditor.ai.joybot.CreateTree.Question q = f.question();
        com.fadcam.ui.faditor.ai.joybot.CreateTree.Kind k = f.kind();
        if (q == null || k == null) return;
        if (q.ask == com.fadcam.ui.faditor.ai.joybot.CreateTree.Ask.SHEET && libraryItems == null) {
            addBotMessageIn("Looking for your sprite sheets…", k.room);
            return;   // readLibraryForCreate asks again when they're read
        }
        addBotMessageIn(q.text, k.room);
        com.fadcam.ui.faditor.ai.joybot.CreateBubbles.answers(chipsRow, q, k.room, this::answerCreate);
        showRow();
    }

    /** A tapped bubble or answer (its id), or typed words. "" = Never mind. */
    private void answerCreate(@NonNull String raw) {
        com.fadcam.ui.faditor.ai.joybot.CreateTree.Flow f = createFlow;
        if (f == null) return;
        if (raw.isEmpty()) {
            createFlow = null;
            inputField.setHint(com.fadcam.R.string.chat_ask_anything);
            addBotMessage("No problem: nothing was made.");
            refreshIdeas(false);
            return;
        }
        if (com.fadcam.ui.faditor.ai.joybot.CreateTree.TYPE_OWN.equals(raw)) {
            com.fadcam.ui.faditor.ai.joybot.CreateTree.Question q = f.question();
            focusTyping(q != null && q.typeHint != null ? q.typeHint : "Type your own…");
            return;
        }
        // A tapped bubble names its kind by id: show it as the person's words.
        com.fadcam.ui.faditor.ai.joybot.CreateTree.Kind tapped = f.picking() ? com.fadcam.ui.faditor.ai.joybot.CreateTree.kind(raw) : null;
        if (tapped != null) addUserMessage(tapped.label);
        else if (!f.picking()) {
            com.fadcam.ui.faditor.ai.joybot.CreateTree.Question q = f.question();
            if (q != null) for (com.fadcam.ui.faditor.ai.joybot.CreateTree.Choice c : q.choices) {
                if (c.id.equals(raw)) { addUserMessage(c.label); break; }
            }
        }
        if (!f.answer(raw)) {
            com.fadcam.ui.faditor.ai.joybot.CreateTree.Question q = f.question();
            addBotMessage(f.picking() ? "Sorry, I didn't catch which. Tap one of the bubbles below."
                    : "Sorry, I didn't catch that." + (q != null && q.typeHint != null ? " Try " + q.typeHint.toLowerCase(java.util.Locale.US) + "." : " Tap one of the buttons."));
            return;
        }
        inputField.setHint(com.fadcam.R.string.chat_ask_anything);
        askCreate();
    }

    /** Lands in the right room, already set up. */
    private void land(@NonNull com.fadcam.ui.faditor.ai.joybot.CreateTree.Landing l) {
        createFlow = null;
        hideChips();
        com.fadcam.ui.faditor.ai.joybot.CreateUsage.made(this, l.kind.id);
        String k = l.kind.id;
        switch (k) {
            case "video": {
                addBotMessageIn(l.say, "studio");
                org.json.JSONObject args = new org.json.JSONObject();
                try { args.put("shape", l.get("shape")); } catch (org.json.JSONException ignored) { }
                runAppAction("new_studio_project", args);
                return;
            }
            case "audio": goSoon(l.say, "studio", "studio_audio"); return;
            case "music_visuals": goSoon(l.say, "vislab", "vislab"); return;
            case "titles": goSoon(l.say, "textlab", "textlab"); return;
            case "character": goSoon(l.say, "avatar", "avatar"); return;
            case "sprite_edit": {
                String sheet = l.get("sheet");
                com.fadcam.ui.library.LibraryItem it = itemByKey(sheet);
                if (it == null) { goSoon(l.say, "library", "library"); return; }
                addBotMessageIn(l.say, "spritelab");
                messagesContainer.postDelayed(() -> {
                    if (!gone()) com.fadcam.ui.library.LibraryGlance.open(act, it, this::finish);
                }, 700L);
                return;
            }
            case "find": landFind(l); return;
            default: launchJoyBrush(l);
        }
    }

    /** Says it in the room's colours, then goes there (a moment to read it first). */
    private void goSoon(@NonNull String say, @NonNull String colour, @NonNull String where) {
        addBotMessageIn(say, colour);
        messagesContainer.postDelayed(() -> { if (!gone()) route(where); }, 700L);
    }

    @Nullable
    private com.fadcam.ui.library.LibraryItem itemByKey(@Nullable String key) {
        if (key == null || libraryItems == null) return null;
        for (com.fadcam.ui.library.LibraryItem it : libraryItems) if (key.equals(it.key)) return it;
        return null;
    }

    /** Find and tidy: the Library, projects, Space; typed words search the Library's names. */
    private void landFind(@NonNull com.fadcam.ui.faditor.ai.joybot.CreateTree.Landing l) {
        String f = l.get("find");
        if ("space".equals(f)) { goSoon(l.say, "library", "space"); return; }
        if ("projects".equals(f)) { goSoon(l.say, "studio", "studio"); return; }
        if ("recent".equals(f) || "exports".equals(f) || f == null) { goSoon(l.say, "library", "library"); return; }
        List<com.fadcam.ui.library.LibraryItem> hits = new ArrayList<>();
        String q = f.toLowerCase(java.util.Locale.US);
        if (libraryItems != null) for (com.fadcam.ui.library.LibraryItem it : libraryItems) {
            if (it.name != null && it.name.toLowerCase(java.util.Locale.US).contains(q)) hits.add(it);
        }
        hits.sort((a, b) -> Long.compare(b.modified, a.modified));
        if (hits.isEmpty()) {
            addBotMessageIn(libraryItems == null ? "The Library is still being read; I'll open it so you can look."
                    : "Nothing in the Library is called “" + f + "”. I'll open it so you can look around.", "library");
            messagesContainer.postDelayed(() -> { if (!gone()) route("library"); }, 1200L);
            return;
        }
        addBotMessageIn(hits.size() == 1 ? "I found one:" : "I found " + hits.size() + ". The newest first:", "library");
        int n = Math.min(5, hits.size());
        String[][] b = new String[n + 1][];
        for (int i = 0; i < n; i++) b[i] = new String[]{hits.get(i).name, hits.get(i).key, "Open it"};
        b[n] = new String[]{"Open the Library", "library", "See everything"};
        com.fadcam.ui.faditor.ai.joybot.CreateBubbles.buttons(chipsRow, b, "library", id -> {
            if ("library".equals(id)) { route("library"); return; }
            com.fadcam.ui.library.LibraryItem it = itemByKey(id);
            if (it != null) com.fadcam.ui.library.LibraryGlance.open(act, it, this::finish);
        });
        showRow();
    }

    /** JoyBrush with the board already made (the JoyBrush screens lane's launch, 11-15). */
    private void launchJoyBrush(@NonNull com.fadcam.ui.faditor.ai.joybot.CreateTree.Landing l) {
        addBotMessageIn(l.say, "joybrush");
        final cc.joycreator.joybrush.android.JoyBrushLaunch.Preset preset =
                com.fadcam.ui.faditor.ai.joybot.CreateLanding.preset(l);
        aiExecutor.execute(() -> {
            Intent i = null;
            try {
                i = cc.joycreator.joybrush.android.JoyBrushLaunch.newDrawing(getApplicationContext(), preset);
            } catch (Throwable t) {
                com.fadcam.FLog.w(TAG, "JoyBrush launch", t);
            }
            final Intent go = i;
            runOnUiThread(() -> {
                if (gone()) return;
                if (go == null) {
                    // The honest sentence, never a silent nothing (BOT-7).
                    addBotMessage("I couldn't make a new drawing: JoyBrush has no drawing folder yet. Open JoyBrush once"
                            + " and it'll make one.");
                    nervous();
                    return;
                }
                messagesContainer.postDelayed(() -> {
                    if (gone()) return;
                    startActivity(go);
                    finish();
                }, 600L);
            });
        });
    }

    /** Runs an app-wide action off the main thread (no AI), then says what happened and goes where it says. */
    private void runAppAction(@NonNull String tool, @NonNull org.json.JSONObject args) {
        setBusy(true);
        actor.setMood(JoybotView.Mood.WORK);
        final Runnable undoBefore = com.fadcam.ui.player.PlayerHands.newest();
        aiExecutor.execute(() -> {
            String r;
            try {
                r = com.fadcam.ui.faditor.ai.actions.AppActions.execute(getApplicationContext(), null, tool, args);
            } catch (Throwable t) {
                r = "Error: " + com.fadcam.ui.faditor.ai.joybot.PlainTrouble.why(t, com.fadcam.ui.faditor.ai.joybot.PlainTrouble.STEP_FAILED);
            }
            final String result = r;
            runOnUiThread(() -> {
                if (gone()) return;
                setBusy(false);
                actor.setMood(JoybotView.Mood.IDLE);
                if (DirectRunner.isFailure(result)) {
                    addBotMessage("That didn't work: " + plainError(result).split("\n")[0]);
                    nervous();
                    refreshIdeas(false);   // the buttons come back either way (they vanished after one tap)
                    return;
                }
                final Runnable change = com.fadcam.ui.player.PlayerHands.newest();
                if (addUndoAsk(tool)) {
                    // he asks on a card with a yes and a no: the last change was the person's own
                } else if (tool.startsWith("player_") && !"player_undo".equals(tool) && change != null && change != undoBefore) {
                    addPlayerChange(result.split("\n")[0], change);
                } else {
                    addBotMessageIn(result.split("\n")[0], "studio");
                }
                addAppUndos();
                String where = com.fadcam.ui.faditor.ai.actions.AppActions.takePendingRoute();
                if (where != null) messagesContainer.postDelayed(() -> { if (!gone()) route(where); }, 900L);
                playPendingTrick();
                refreshIdeas(false);
            });
        });
    }

    // ── Show me around ──────────────────────────────────────────────────────

    private void startTour() {
        createFlow = null;
        tourStops = com.fadcam.ui.faditor.ai.joybot.LobbyGuide.tour(com.fadcam.launch.LaunchList::hiddenRoute);
        tourAt = 0;
        addBotMessage(com.fadcam.ui.faditor.ai.joybot.LobbyGuide.tourIntro(tourStops.size()));
        showTourStop();
    }

    private void showTourStop() {
        List<com.fadcam.ui.faditor.ai.joybot.LobbyGuide.Stop> stops = tourStops;
        if (stops == null) return;
        if (tourAt >= stops.size()) {
            tourStops = null;
            addBotMessage(com.fadcam.ui.faditor.ai.joybot.LobbyGuide.tourEnd());
            showChips(com.fadcam.ui.faditor.ai.joybot.LobbyGuide.firstButtons());
            return;
        }
        final com.fadcam.ui.faditor.ai.joybot.LobbyGuide.Stop s = stops.get(tourAt);
        addBotMessageIn(s.say, s.room);
        boolean last = tourAt == stops.size() - 1;
        String[][] b = {
                {last ? "Finish" : "Next", "next", last ? "End the tour" : "The next room"},
                {"Take me there", "go", "Go into " + s.name},
                {"Stop the tour", "stop", "Back to the lobby's buttons"}};
        com.fadcam.ui.faditor.ai.joybot.CreateBubbles.buttons(chipsRow, b, null, id -> {
            if ("next".equals(id)) { tourAt++; showTourStop(); }
            else if ("go".equals(id)) { tourStops = null; route(s.route); }
            else { tourStops = null; addBotMessage("OK. Ask me anything, any time."); refreshIdeas(false); }
        });
        // "Take me there" wears the destination room's colours (owner 11-15).
        if (chipsRow.getChildCount() > 1 && chipsRow.getChildAt(1) instanceof TextView) {
            TextView there = (TextView) chipsRow.getChildAt(1);
            com.fadcam.ui.faditor.ai.joybot.RoomTint.pill(there, com.fadcam.ui.faditor.ai.joybot.RoomTint.forRoom(this, s.room));
            com.fadcam.ui.faditor.ai.joybot.IconViews.lead(there, com.fadcam.ui.faditor.ai.joybot.RoomIcons.forRoute(s.route), 18);
        }
        showRow();
    }

    // ── BOT-7: held back before it ran (Preflight) ────────────────────────────

    /** The lobby's last project's name, read once off the main thread; null until read or when none. */
    @Nullable private volatile String lastProjectNameRead;

    @Nullable
    private String lastProjectName() {
        return lastProjectNameRead;
    }

    /** Reads which project is the last one now, and its name, for "in “Holiday”, the last project you had open?"; then {@code then}. */
    private void readLastProject(@Nullable Runnable then) {
        final String id = lastProjectId;
        if (id == null) return;
        aiExecutor.execute(() -> {
            com.fadcam.ui.faditor.ai.joybot.LastProject last = null;
            boolean read = false;
            try {
                last = com.fadcam.ui.faditor.ai.joybot.LastProject.now(getApplicationContext(), id);
                read = true;
            } catch (Throwable t) {
                com.fadcam.FLog.w(TAG, "last project unread", t);
            }
            final com.fadcam.ui.faditor.ai.joybot.LastProject now = last;
            if (read && last != null) lastProjectNameRead = last.name;
            final boolean known = read;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (known) {
                    lastProjectId = now == null ? null : now.id;
                    lastProjectNameRead = now == null ? null : now.name;
                }
                if (then != null) then.run();
            });
        });
    }

    /**
     * Joybot held a request back ({@link com.fadcam.ui.faditor.ai.joybot.Preflight}): his one
     * sentence is already in the chat; this adds its buttons. ASK: "Open it" (the request is carried
     * there and offered again) or "Not now" (nothing happens). CANT: the nervous look and the
     * nearest thing he can do.
     */
    private void showHeld(@NonNull com.fadcam.ui.faditor.ai.joybot.Preflight.Verdict v, @Nullable String asked) {
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, "", null);
        card.root.removeView(card.title);
        boolean ask = v.kind == com.fadcam.ui.faditor.ai.joybot.Preflight.Verdict.Kind.ASK;
        if (ask) {
            String label = v.nearestLabel != null ? v.nearestLabel : "Open it";
            TextView open;
            card.buttons.addView(open = JoybotChatViews.cardButton(this, label,
                    "Go there; I'll offer to do it once we're there", b -> {
                        if (v.projectId != null && stillThere(v.projectId) == null) { card.retire(""); return; }
                        com.fadcam.ui.faditor.ai.joybot.CarriedAsk.save(this, v.projectId != null
                                ? com.fadcam.ui.faditor.ai.joybot.CarriedAsk.forProject(v.projectId)
                                : com.fadcam.ui.faditor.ai.joybot.CarriedAsk.forRoom(v.room), asked);
                        if (v.projectId != null) openProject(v.projectId);
                        else if (v.nearestRoute != null) route(v.nearestRoute);
                    }));
            // It wears the colours of where it will happen (owner 11-15).
            com.fadcam.ui.faditor.ai.joybot.RoomTint.pill(open, com.fadcam.ui.faditor.ai.joybot.RoomTint.forRoom(this, v.room));
            card.buttons.addView(JoybotChatViews.cardButton(this, "Not now", "Leave it; nothing changes", b -> {
                card.retire("");
                addBotMessage("OK, I've left it as it was.");
            }));
        } else {
            nervous();
            if (v.nearestRoute != null && v.nearestLabel != null) {
                final String where = v.nearestRoute;
                TextView go = JoybotChatViews.cardButton(this, v.nearestLabel, "Go there", b -> route(where));
                com.fadcam.ui.faditor.ai.joybot.RoomTint.pill(go, com.fadcam.ui.faditor.ai.joybot.RoomTint.forRoom(this, where));
                card.buttons.addView(go);
            }
        }
        if (card.buttons.getChildCount() == 0) return;
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        scrollToBottom();
    }

    /** A request carried here from where it couldn't run (the lobby): offered once, run only on "Do it". */
    private void offerCarried() {
        String key = projectId != null ? com.fadcam.ui.faditor.ai.joybot.CarriedAsk.forProject(projectId)
                : com.fadcam.ui.faditor.ai.joybot.CarriedAsk.forRoom(room.name());
        final String asked = com.fadcam.ui.faditor.ai.joybot.CarriedAsk.take(this, key);
        if (asked == null) return;
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this,
                "You asked me to “" + JoybotAgent.shortOf(asked) + "”. Shall I do it here now?", null);
        card.buttons.addView(JoybotChatViews.cardButton(this, "Do it", "Do what you asked, here", b -> {
            card.retire("Doing what you asked.");
            inputField.setText(asked);
            sendMessage();
        }));
        card.buttons.addView(JoybotChatViews.cardButton(this, "Not now", "Leave it", b -> card.retire("Left for now.")));
        messagesContainer.addView(card.root);
        messageViews.add(card.root);
        scrollToBottom();
    }

    /** Jokes told while the app is open, oldest first: none comes back until most have had a turn. */
    private static final List<Integer> JOKES_TOLD = new ArrayList<>();

    private void tellJoke() {
        int i;
        synchronized (JOKES_TOLD) {
            i = com.fadcam.ui.faditor.ai.joybot.JokeBook.pick(JOKES_TOLD, new java.util.Random());
            JOKES_TOLD.add(i);
            while (JOKES_TOLD.size() > com.fadcam.ui.faditor.ai.joybot.JokeBook.memory()) JOKES_TOLD.remove(0);
        }
        String joke = com.fadcam.ui.faditor.ai.joybot.JokeBook.JOKES.get(i);
        addBotMessage(joke);
        voice.speak(joke);
        actor.setMood(JoybotView.Mood.EXCITED);
        actor.postDelayed(() -> { if (!busy) actor.setMood(JoybotView.Mood.IDLE); }, 1600L);
        String[][] b = {{"Another one", "tell me another joke", "One more joke"}};
        com.fadcam.ui.faditor.ai.joybot.CreateBubbles.buttons(chipsRow, b, null, id -> {
            inputField.setText(id);
            sendMessage();
        });
        showRow();
    }

    /** {@code id}, or null (and he says so) when that project was deleted since. */
    @Nullable
    private String stillThere(@NonNull String id) {
        if (host.hasProject(id) || com.fadcam.ui.faditor.ai.joybot.LastProject.there(this, id)) return id;
        addBotMessage("That project isn't there any more, so I've left it.");
        readLastProject(null);
        return null;
    }

    /** Opens one Studio project in the editor and closes the chat. */
    private void openProject(@NonNull String id) {
        if (stillThere(id) == null) return;
        if (host.hasProject(id)) { host.afterStep(); return; }   // already open beside the chat: never a second editor
        startActivity(new Intent(this, com.fadcam.ui.faditor.FaditorEditorActivity.class)
                .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, id));
        finish();
    }

    /** End of a model reply (or chain): buttons back, Joybot settles; nervous if it failed or he said he can't. */
    private void doneTalking(boolean ok, boolean cant) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            setBusy(false);
            actor.removeCallbacks(helpLook);
            if (ok && !cant) actor.setMood(JoybotView.Mood.IDLE);
            else nervous();
            refreshIdeas(false);
        });
    }

    /**
     * A typed sentence that is plainly one of the buttons runs that button, so "cut the ums"
     * works offline and needs no model online. Anything with more to it goes to the model.
     */
    @Nullable
    private Idea matchIdea(@NonNull String text, boolean loose) {
        String t = norm(text);
        if (t.isEmpty()) return null;
        List<Idea> pool = currentOffer != null ? currentOffer.ideas : noProjectIdeas();
        for (Idea i : pool) {
            if (i.kind == Idea.Kind.TYPE) continue;
            if (t.equals(norm(i.label)) || t.equals(norm(i.say))) return i;
        }
        if (!loose) return null;
        text = com.fadcam.ui.faditor.ai.joybot.HelpWords.mend(text);   // "cut teh silneces"
        t = norm(text);
        if (room == IdeaEngine.Room.PLAYER) {          // PTK-1: "make it black and white", "cut the silences"
            Idea quick = com.fadcam.ui.faditor.ai.joybot.PlayerEditIdeas.typed(text);
            if (quick != null) return quick;
        }
        String[][] words = {
                {"transcri", "transcribe", "captions_new"}, {"caption", "captions_on", "captions_new"},
                {"um", "cut_ums", "find_ums"}, {"ums", "cut_ums", "find_ums"},
                {"uh", "cut_ums", "find_ums"}, {"filler", "cut_ums", "find_ums"},
                {"silen", "silences", "tighten"}, {"pause", "silences", "tighten"},
                {"chapter", "chapters"}, {"transition", "transitions"}, {"crossfade", "transitions"},
                {"visuali", "visualizer"}, {"b roll", "broll"}, {"broll", "broll"}};
        for (String[] w : words) {
            // Short keys only as whole words: "ums" must not match "drums".
            if (!(" " + t + " ").contains(w[0].length() <= 3 ? " " + w[0] + " " : w[0])) continue;
            for (int k = 1; k < w.length; k++) {
                for (Idea i : pool) if (i.key.equals(w[k])) return i;
            }
        }
        return null;
    }

    @NonNull
    private static String norm(@NonNull String s) {
        return s.toLowerCase(java.util.Locale.US).replaceAll("[“”\"'.,!?]", "")
                .replaceAll("\\s+", " ").trim();
    }

    private static boolean wantsSlide(@NonNull String text) {
        String t = norm(text);
        return t.contains("slide") || t.contains("title card") || t.contains("make a title")
                || t.contains("intro card") || t.contains("end card") || t.contains("credits");
    }

    /**
     * "Make this end here" / "make this start here": the selected item and the playhead, done
     * directly — free, instant, and impossible for a model to only pretend to do.
     */
    @Nullable
    private Idea thisHereIdea(@NonNull String text) {
        String sel = selectedId();
        long ph = playheadMs(-1);
        if (room != IdeaEngine.Room.STUDIO || sel == null || ph < 0) return null;
        String t = norm(text);
        boolean end = t.matches("(please )?(make|have|let) (this|it|the selected( one| item)?) (end|stop|finish)( right)? (here|now|at the playhead)( please)?");
        boolean start = t.matches("(please )?(make|have|let) (this|it|the selected( one| item)?) (start|begin)( right)? (here|now|at the playhead)( please)?");
        if (!end && !start) return null;
        return Idea.of(end ? "end_here" : "start_here", Idea.Kind.DIRECT, end ? "End it here" : "Start it here")
                .target(sel).say(text)
                .undo(end ? "End it at the playhead" : "Start it at the playhead")
                .step(Idea.Step.of("set_item_time", "id", sel, end ? "endMs" : "startMs", ph))
                .build();
    }

    /** Read the project as the undo snapshot format. Null when there is no project. */
    @Nullable
    private String snapshotJson() {
        if (projectId == null) return null;
        try {
            com.fadcam.ui.faditor.project.ProjectStorage st = new com.fadcam.ui.faditor.project.ProjectStorage(this);
            com.fadcam.ui.faditor.model.FaditorProject p = st.load(projectId);
            return p == null ? null : st.toJson(p);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Run a model-requested tool, parking the request's undo step at its first real change: later
     * tools in the same request share that step (one request, one undo).
     */
    @NonNull
    private String runToolRecorded(@NonNull String toolName, @NonNull JSONObject args) {
        String before = snapshotJson();
        if (!requestStepPushed) requestToken = java.util.UUID.randomUUID().toString();
        AIChatState.liveWriteLabel = requestLabel;   // its own request, or it would be put down to the one before it
        AIChatState.liveWriteRequest = requestToken;
        String result = createExecutor().executeTool(toolName, args);
        if (before != null && !requestStepPushed) {
            String after = snapshotJson();
            if (after != null && !after.equals(before)) {
                requestStepPushed = true;
                AIChatState.pushStep(projectId, requestLabel, before, requestToken);
                final AIChatState.Step step = AIChatState.peekStep(projectId);
                runOnUiThread(() -> addUndoRow(step));
            }
        }
        return result;
    }

    /** A slim Undo for a request the model carried out. */
    private void addUndoRow(@Nullable AIChatState.Step step) {
        if (step == null) return;
        JoybotChatViews.Card card = JoybotChatViews.resultCard(this, "Changed: " + didWords(step), null);
        card.title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12);
        card.title.setTextColor(com.fadcam.ui.faditor.Studio.INK_FAINT);
        hisUndo(card, step, step.request);
        cardForStep.put(step, card);
        messagesContainer.addView(card.root);
        scrollToBottom();
    }

    /** A short quote of the person's words for the undo history. */
    @NonNull
    private static String requestLabelFor(@NonNull String userText) {
        String t = userText.trim().replaceAll("\\s+", " ");
        if (t.length() > 40) t = t.substring(0, 39).trim() + "…";
        return "Joybot: “" + t + "”";
    }

    public void onResume() {
        AIChatState.chatActive = true;
        // The chat in front gets the updates. A second chat opened over this one took them, and closing it used to leave
        // this one saying "Thinking…" forever (bug hunt A11, 11-15): take them back, and show what finished meanwhile.
        JoybotJobs.attach(jobListener);
        JoybotAgent.attach(agentListener);
        if (waitingOnAgent && JoybotAgent.liveFor(chatKey) == null) {
            waitingOnAgent = false;
            showFinishedWhileAway();
            setBusy(false);
            if (actor != null) actor.setMood(JoybotView.Mood.IDLE);
            refreshIdeas(false);
        }
        refreshUndos();   // the person may have worked on what a card offers to take back
    }

    /** A request to the model is under way for this chat (set by askAgent, cleared when it finishes). */
    private boolean waitingOnAgent;

    public void onPause() {
        stopDictation();
        keepChat();
        // Shown, not tapped, and now leaving: one ignore. Two and that idea goes quiet.
        if (isFinishing() && projectId != null && shownBestId != null && !bestTapped) {
            ideaMemory.markIgnored(projectId, shownBestId);
        }
    }

    // ── Settings dialog ────────────────────────────────────────────

    private void showSettingsDialog() {
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(this);
        String currentKey = AiKey.get(this);
        String currentModel = prefs.sharedPreferences.getString(PREF_MODEL, DEFAULT_MODEL);

        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        final AiAccounts.Account account = AiAccounts.active(this);
        final int accountCount = AiAccounts.list(this).size();
        TextView labelKey = new TextView(this);
        labelKey.setText((accountCount > 1 ? "Account: " + (account.name.isEmpty() ? "new" : account.name) + "\n" : "")
                + "API key — paste one from OpenRouter, OpenAI, Anthropic, Google…");
        labelKey.setTextColor(Studio.INK_DIM);
        root.addView(labelKey);

        EditText inputKey = new EditText(this);
        inputKey.setText(currentKey);
        inputKey.setHint("sk-or-v1-..."); // L18-ok: a key format example
        inputKey.setTextColor(Studio.INK);
        // Hidden like a password: the settings screen gets screenshotted and screen-recorded, and a
        // key on screen is a key someone else can spend (found while testing on the Note 9,
        // 2026-10-14). Hold the eye to check what was pasted.
        inputKey.setSingleLine(true);
        inputKey.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        LinearLayout keyRow = new LinearLayout(this);
        keyRow.setOrientation(LinearLayout.HORIZONTAL);
        keyRow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        keyRow.addView(inputKey, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView eye = new TextView(this);
        eye.setTypeface(ResourcesCompat.getFont(this, R.font.materialicons));
        eye.setText("visibility");
        eye.setTextSize(20);
        eye.setTextColor(Studio.INK_DIM);
        eye.setPadding(dp(10), dp(8), dp(4), dp(8));
        eye.setContentDescription(getString(com.fadcam.R.string.chat_key_eye));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(eye, "Hold to show the key");
        eye.setOnTouchListener((v, ev) -> {
            int a = ev.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) {
                inputKey.setTransformationMethod(null);
            } else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
                inputKey.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
            }
            inputKey.setSelection(inputKey.getText().length());
            return true;
        });
        keyRow.addView(eye);
        root.addView(keyRow);
        // Which service the pasted key belongs to, said back in words (filled in below).
        TextView detected = new TextView(this);
        detected.setTextColor(Studio.GO);
        detected.setTextSize(12);
        root.addView(detected);

        TextView labelModel = new TextView(this);
        labelModel.setText(com.fadcam.R.string.chat_label_model);
        labelModel.setTextColor(Studio.INK_DIM);
        labelModel.setPadding(0, pad, 0, 0);
        root.addView(labelModel);

        EditText inputModel = new EditText(this);
        inputModel.setText(currentModel);
        inputModel.setHint(DEFAULT_MODEL);
        inputModel.setTextColor(Studio.INK);
        root.addView(inputModel);

        TextView labelPic = new TextView(this);
        labelPic.setText(com.fadcam.R.string.chat_label_picture_model);
        labelPic.setTextColor(Studio.INK_DIM);
        labelPic.setPadding(0, pad, 0, 0);
        root.addView(labelPic);

        EditText inputPic = new EditText(this);
        String curPic = JoybotPictures.model(this);
        inputPic.setText(JoybotPictures.DEFAULT_MODEL.equals(curPic) ? "" : curPic);
        inputPic.setHint(JoybotPictures.DEFAULT_MODEL);
        inputPic.setTextColor(Studio.INK);
        inputPic.setSingleLine(true);
        root.addView(inputPic);

        TextView labelBase = new TextView(this);
        labelBase.setText(com.fadcam.R.string.chat_label_service_address);
        labelBase.setTextColor(Studio.INK_DIM);
        labelBase.setPadding(0, pad, 0, 0);
        root.addView(labelBase);

        EditText inputBase = new EditText(this);
        inputBase.setText(AiService.isCustom(this) ? AiService.base(this) : "");
        inputBase.setHint(AiService.DEFAULT_BASE);
        inputBase.setTextColor(Studio.INK);
        inputBase.setSingleLine(true);
        inputBase.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(inputBase);

        // PASTE A KEY, GET THE SERVICE. The key's own shape says whose it is (sk-or- OpenRouter,
        // sk-proj- OpenAI, sk-ant- Anthropic…), so the address fills itself in and an OpenRouter
        // model name that would mean nothing to OpenAI is cleared for a pick from their own list.
        android.text.TextWatcher detect = new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                com.fadcam.ui.faditor.ai.joybot.AiProviders.Provider p =
                        com.fadcam.ui.faditor.ai.joybot.AiProviders.fromKey(e.toString());
                if (p == null) { detected.setText(""); return; }
                String base = inputBase.getText().toString().trim();
                if (p.isOpenRouter()) {
                    // An OpenRouter key can't be spent at OpenAI's address: back to the default.
                    if (!base.isEmpty() && !"OpenRouter".equals(
                            com.fadcam.ui.faditor.ai.joybot.AiProviders.nameForBase(base))) {
                        inputBase.setText("");
                    }
                    if (inputModel.getText().toString().trim().isEmpty()) inputModel.setText(DEFAULT_MODEL);
                    detected.setText(com.fadcam.R.string.chat_detected_openrouter);
                } else {
                    if (base.isEmpty() || !base.equals(p.base)) inputBase.setText(p.base);
                    String m = inputModel.getText().toString().trim();
                    if (m.isEmpty() || m.equals(DEFAULT_MODEL) || m.contains("/")) {
                        inputModel.setText("");
                        inputModel.setHint(getString(com.fadcam.R.string.chat_model_hint, p.name));
                    }
                    detected.setText("✓ A " + p.name + " key — address filled in for you.");
                }
            }
        };
        inputKey.addTextChangedListener(detect);
        detect.afterTextChanged(inputKey.getText());

        TextView hint = new TextView(this);
        hint.setText("Free tiers available on OpenRouter for lower-end models.\n"
                + "Any OpenAI-compatible service works: paste its key (the address fills in), or put "
                + "its address above (https, or http://localhost for one running on this phone, "
                + "or on your computer over a USB cable; not over Wi-Fi yet).\n"
                + "More than one subscription? Add each as its own account: tap the model name at "
                + "the top to switch.\n"
                + "No key and no address: offline helper mode.");
        hint.setTextColor(Studio.INK_FAINT);
        hint.setTextSize(12);
        hint.setPadding(0, pad, 0, 0);
        root.addView(hint);

        // Joybot's voice: off unless asked for (it is a phone in a quiet room as often as not).
        CheckBox readAloud = new CheckBox(this);
        readAloud.setText(com.fadcam.R.string.chat_read_aloud);
        readAloud.setTextColor(Studio.INK_DIM);
        readAloud.setChecked(JoybotVoice.readAloud(this));
        readAloud.setPadding(0, pad / 2, 0, 0);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(readAloud,
                "Joybot speaks his answers with the phone's voice");
        root.addView(readAloud);

        // How the chat opens and Joybot arrives (owner, 15 Nov): applies the next time it opens.
        cc.joycreator.joybot.LookPicker.addTo(act, root);
        com.fadcam.ui.lobby.arrival.ArrivalSettings.addTo(act, root);

        // Custom title: mascot icon (flipped inward, facing right toward the label) + text.
        com.google.android.material.dialog.MaterialAlertDialogBuilder builder =
                StudioDialog.dangerNeutral(this).kind(DialogKind.PICKER_GRID)
                // A plain title keeps it a kit pop-up: those rise above the keyboard (12-08), a custom title does not.
                .setTitle(com.fadcam.R.string.chat_settings_title)
                .setView(scrolling(root))
                .setPositiveButton(R.string.btn_save, null)
                .setNegativeButton(R.string.btn_cancel, null);
        if (accountCount > 1) {
            builder.setNeutralButton(R.string.btn_remove_account, (d, w) ->
                    StudioDialog.danger(this).kind(DialogKind.DELETE)
                            .setMessage(getString(com.fadcam.R.string.chat_forget_account, account.name))
                            .setPositiveButton(R.string.btn_forget_it, (d2, w2) -> {
                                AiAccounts.remove(this, account.id);
                                reloadAccount();
                                addBotMessage("Forgot that account. Now using "
                                        + AiAccounts.active(this).name + ".");
                            })
                            .setNegativeButton(R.string.btn_keep, null)
                            .show());
        }
        androidx.appcompat.app.AlertDialog dialog = builder.create();

        // A key and an address are not a username and password: keep password managers out.
        for (EditText f : new EditText[]{inputKey, inputModel, inputBase, inputPic}) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                f.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
            }
        }

        dialog.setOnShowListener(d -> {
            // Override the positive button: saving may open the model picker instead of just closing.
            dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String key = inputKey.getText().toString().trim();
                String mdl = inputModel.getText().toString().trim();
                AiKey.set(this, key);
                AiService.setBase(this, inputBase.getText().toString());
                // Not OpenRouter and no model yet: one is picked from the account's own list below.
                final boolean pickModel = AiService.isCustom(this) && (mdl.isEmpty() || mdl.equals(DEFAULT_MODEL));
                final String finalMdl = mdl.isEmpty() ? DEFAULT_MODEL : mdl;
                JoybotVoice.setReadAloud(this, readAloud.isChecked());
                JoybotPictures.setModel(this, inputPic.getText().toString());
                prefs.sharedPreferences.edit()
                        .putString(PREF_MODEL, finalMdl)
                        .apply();
                if (AiService.isCustom(this)) ModelCatalog.setTalkingToPictures(this, false);
                // Keep the saved account in step; one still wearing an automatic name ("OpenRouter",
                // or none yet) is renamed for the service its key now points at ("OpenAI").
                String newBase = AiService.isCustom(this) ? AiService.base(this) : "";
                boolean autoName = account.name.isEmpty()
                        || account.name.startsWith(com.fadcam.ui.faditor.ai.joybot.AiProviders.nameForBase(account.base));
                AiAccounts.syncActive(this, autoName ? AiAccounts.freshName(this, newBase, account.id) : null);
                apiKey = AiKey.get(this);       // "" when this phone could not lock it away
                model = finalMdl;
                updateModelLabel();
                if (tellIfKeyNotKept()) {
                    dialog.dismiss();
                    return;
                }
                if (pickModel) {
                    dialog.dismiss();
                    addBotMessage("Connected to " + AiAccounts.active(this).name
                            + ". Pick the model to talk to — these are the ones your account has.");
                    ModelPicker.show(act, false, new ModelPicker.OnPick() {
                        @Override public void chat(@NonNull ModelCatalog.Model m) { useChatModel(m.id); }
                        @Override public void pictures(@NonNull ModelCatalog.Model m) { usePictureModel(m.id); }
                    });
                    return;
                }
                addBotMessage("Settings updated. Model: " + finalMdl
                        + (AiService.ready(this, key) ? " (connected" + (AiService.isCustom(this) ? " to " + AiService.base(this) : "") + ")" : " (offline mode)"));
                dialog.dismiss();
            });
        });

        dialog.show();
    }

    // ── UI helpers ─────────────────────────────────────────────────

    /** Trim messageLog to MAX_MESSAGE_LOG entries (oldest removed first). */
    private void trimMessageLog() {
        synchronized (messageLog) {
            while (messageLog.size() > MAX_MESSAGE_LOG) {
                messageLog.remove(0);
            }
        }
    }

    private void addUserMessage(@NonNull String text) {
        synchronized (messageLog) { messageLog.add(new String[]{"user", text}); trimMessageLog(); }
        FrameLayout wrapper = createMessageBubble(text, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(60), dp(4), dp(8 - BESIDE_YOURS), dp(4));
        wrapper.setLayoutParams(lp);
        messagesContainer.addView(wrapper);
        messageViews.add(wrapper);
        addTickerTick(true);
        scrollToBottom();
    }

    /** The same words as the `recording` action's status step, read from the same recorder state. */
    @NonNull
    private String recordingStatusAnswer() {
        com.fadcam.SharedPreferencesManager sp = com.fadcam.SharedPreferencesManager.getInstance(this);
        boolean recording = sp.isRecordingInProgress();
        boolean paused = recording && com.fadcam.streaming.RemoteStreamManager.getInstance().isPaused();
        switch (com.fadcam.ui.faditor.ai.joybot.CaptureRules.statusReply(recording, paused, sp.getScreenRecordingState())) {
            case RECORDING: return getString(R.string.joybot_capture_recording);
            case PAUSED: return getString(R.string.joybot_capture_paused);
            case SCREEN_RECORDING: return getString(R.string.joybot_capture_screen_recording);
            case SCREEN_PAUSED: return getString(R.string.joybot_capture_screen_paused);
            default: return getString(R.string.joybot_capture_not_recording);
        }
    }

    private void addBotMessage(@NonNull String text) {
        // Debug builds: phone checks read what Joybot said from the log (tag JoybotSay), not from a screen dump.
        if (com.fadcam.BuildConfig.DEBUG) android.util.Log.i("JoybotSay", text.replace('\n', ' '));
        synchronized (messageLog) { messageLog.add(new String[]{"bot", text}); trimMessageLog(); }
        FrameLayout wrapper = createMessageBubble(text, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), dp(4), dp(60 - BESIDE_HIS), dp(4));
        wrapper.setLayoutParams(lp);
        messagesContainer.addView(wrapper);
        messageViews.add(wrapper);
        addTickerTick(false);
        scrollToBottom();
    }

    private FrameLayout createMessageBubble(@NonNull String text, boolean isUser) {
        FrameLayout wrapper = new FrameLayout(this);
        wrapper.setTag(isUser ? "user" : "bot");

        TextView tv = new com.fadcam.ui.faditor.ai.joybot.BubbleText(this, dp(isUser ? 28 : 56), dp(12));
        tv.setText(isUser ? text : JoybotChatViews.styled(text));
        tv.setTextIsSelectable(true);
        // Joybot's answer carries the colour; your own words fade back (owner, 10-28).
        tv.setTextColor(isUser ? Studio.INK_DIM : Studio.ON_GO);
        tv.setBackgroundResource(isUser ? R.drawable.chat_bubble_user : R.drawable.chat_bubble_joybot);
        // BOT-7: his words wear the colours of where they happen: the room's own inside a room, his
        // own in the lobby, another room's when the message is about doing something there.
        if (!isUser) {
            com.fadcam.ui.faditor.ai.joybot.RoomTint.bubble(tv, com.fadcam.ui.faditor.ai.joybot.RoomTint.forRoom(this,
                    com.fadcam.ui.faditor.ai.joybot.RoomColours.about(com.fadcam.ui.faditor.ai.joybot.RoomColours.home(room), text)));
        }
        // Both tails are at the bottom now: yours drops to the send button on the right, Joybot's
        // drops to Joybot himself in the lower left (owner, 11-14). The padding clears the band
        // the tail is drawn in.
        tv.setPadding(dp(14), dp(10), dp(14), dp(17));
        // The room round the bubble belongs to it, so Copy and Report can be touched past the bubble's edge: 48 dp each,
        // their signs where they were (ACC-1d). The two callers' right margins are smaller by the same amount.
        int beside = isUser ? BESIDE_YOURS : BESIDE_HIS;
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        tlp.setMargins(0, 0, dp(beside), dp(4));
        tv.setLayoutParams(tlp);
        wrapper.addView(tv);

        // Copy affordance: the real Material "content_copy" glyph (two overlapping rounded
        // squares) rendered as a low-alpha watermark, not a solid button chip.
        TextView copyBtn = new TextView(this);
        Typeface materialIcons = ResourcesCompat.getFont(this, R.font.materialicons);
        copyBtn.setTypeface(materialIcons);
        copyBtn.setText("content_copy");
        copyBtn.setTextColor(isUser ? Studio.alpha(Studio.LABEL, 0x66) : Studio.alpha(Studio.ON_GO, 0x66));
        copyBtn.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 13); // dp: BubbleText keeps room for this size at any text size
        copyBtn.setPadding(dp(27 - beside), dp(16), dp(8 + beside), dp(19));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        clp.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.END;
        copyBtn.setLayoutParams(clp);
        copyBtn.setTag(text);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(copyBtn, "Copy this message");
        copyBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("message", (CharSequence) v.getTag()));
                JoyToast.done(this, com.fadcam.R.string.bridge_copied, Toast.LENGTH_SHORT).show();
            }
        });
        wrapper.addView(copyBtn);

        // Report this reply (Google Play's AI-content rule): a flag beside Copy on Joybot's answers.
        if (!isUser) {
            TextView flag = new TextView(this);
            flag.setTypeface(materialIcons);
            flag.setText("outlined_flag");
            flag.setTextColor(Studio.alpha(Studio.ON_GO, 0x66));
            flag.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 13);
            flag.setPadding(dp(27), dp(23), dp(8), dp(12));
            FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT);
            flp.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.END;
            flp.setMargins(0, 0, dp(28 + beside), 0);
            flag.setLayoutParams(flp);
            flag.setContentDescription(getString(com.fadcam.R.string.chat_report_flag));
            androidx.appcompat.widget.TooltipCompat.setTooltipText(flag, "Report this reply");
            // The bubble is born saying "Thinking…" and the answer is written into it later
            // (updateLastBotMessage), so the report reads the words the bubble holds when the flag is tapped.
            flag.setTag(text);
            flag.setOnClickListener(v -> confirmReport(String.valueOf(v.getTag())));
            wrapper.addView(flag);
        }

        return wrapper;
    }

    /** Dp to the right of a bubble that its own buttons may use. */
    private static final int BESIDE_YOURS = 8, BESIDE_HIS = 20;

    /**
     * Report one of Joybot's answers. Saves the answer and the question before it in the Joy Creator
     * folder (Joybot/Reports) and opens an email to the studio with both filled in; nothing is sent
     * unless the person sends that email themself.
     */
    private void confirmReport(@NonNull String reply) {
        StudioDialog.builder(this).kind(DialogKind.YES_NO)
                .setTitle(com.fadcam.R.string.chat_report_title)
                .setMessage(com.fadcam.R.string.chat_report_message)
                .setPositiveButton(R.string.btn_report, (d, w) -> sendReport(reply))
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void sendReport(@NonNull String reply) {
        final String question = questionBefore(reply);
        final String helper = AiService.ready(this, apiKey)
                ? (model == null || model.isEmpty() ? DEFAULT_MODEL : model) : "offline helper";
        final android.content.Context app = getApplicationContext();
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
            com.fadcam.ui.faditor.ai.joybot.ReplyReport.Saved saved =
                    com.fadcam.ui.faditor.ai.joybot.ReplyReport.save(app, question, reply, helper);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                android.content.Intent mail =
                        com.fadcam.ui.faditor.ai.joybot.ReplyReport.email(question, reply, helper, this);
                String kept = saved != null ? "Saved in " + saved.where + "." : "Could not save a copy.";
                try {
                    startActivity(mail);
                    JoyToast.makeText(this, kept, Toast.LENGTH_LONG).show();
                } catch (android.content.ActivityNotFoundException e) {
                    JoyToast.warn(this, kept + " No email app here: send it to "
                            + com.fadcam.ui.faditor.ai.joybot.ReplyReport.CONTACT + ".", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    /** The person's last message before this reply, from the chat's own log. */
    @androidx.annotation.Nullable
    private String questionBefore(@NonNull String reply) {
        synchronized (messageLog) {
            int at = -1;
            for (int i = messageLog.size() - 1; i >= 0; i--) {
                String[] m = messageLog.get(i);
                if (m != null && m.length > 1 && "bot".equals(m[0]) && reply.equals(m[1])) { at = i; break; }
            }
            for (int i = (at < 0 ? messageLog.size() : at) - 1; i >= 0; i--) {
                String[] m = messageLog.get(i);
                if (m != null && m.length > 1 && "user".equals(m[0])) return m[1];
            }
        }
        return null;
    }

    // ── Proposal confirmation cards (narrative reorder / b-roll) ─────

    /**
     * Tool results may carry a {@code @@PROPOSAL:<type>@@<json>} sentinel (from
     * {@code analyze_narrative_structure} / {@code suggest_broll_placements}). When present, render an
     * interactive KEEP/DROP card with an Apply button instead of dumping raw JSON, so the user confirms
     * the most destructive AI edit visually. Falls back to a normal bot bubble on any parse failure.
     */
    private void addToolResultMessage(@NonNull String toolMsg) {
        int idx = toolMsg.indexOf("@@PROPOSAL:");
        if (idx >= 0 && renderProposalCard(toolMsg.substring(idx))) return;
        // One quiet line per tool: what Joybot did, not the tool's report (which is written for
        // the model and full of ids). Tap it to read the whole thing.
        int arrow = toolMsg.indexOf(" → ");
        String name = arrow > 0 ? toolMsg.substring(0, arrow) : "tool";
        String body = arrow > 0 ? toolMsg.substring(arrow + 3) : toolMsg;
        boolean failed = DirectRunner.isFailure(body);
        String line = (failed ? "✗ " : "✓ ") + friendlyToolName(name)
                + (failed ? " — " + plainError(body).split("\n")[0] : "");
        TextView tv = new TextView(this);
        tv.setText(line);
        tv.setTextSize(12);
        tv.setTextColor(failed ? com.fadcam.ui.faditor.Studio.CAREFUL : com.fadcam.ui.faditor.Studio.INK_FAINT);
        tv.setPadding(dp(16), dp(2), dp(60), dp(2));
        if (!failed) {   // a failure's own report is codes and ids: the line above already says what it means
            final String more = com.fadcam.ui.faditor.ai.joybot.PlainTrouble.hideKeys(body);
            tv.setOnClickListener(v -> tv.setText(tv.getText().toString().equals(line) ? line + "\n" + more : line));
            androidx.appcompat.widget.TooltipCompat.setTooltipText(tv, "Tap to see the details");
        }
        messagesContainer.addView(tv);
        synchronized (messageLog) { messageLog.add(new String[]{"tool", toolMsg}); trimMessageLog(); }
        scrollToBottom();
    }

    /** Tool names in the words a person would use. */
    @NonNull
    private static String friendlyToolName(@NonNull String tool) {
        switch (tool) {
            case "generate_transcript": return "Transcribed";
            case "cut_all_fillers": return "Cut the ums";
            case "toggle_captions": return "Captions";
            case "set_caption_style": return "Caption style";
            case "detect_silence": return "Found the quiet parts";
            case "remove_silence": return "Cut the silences";
            case "generate_slide": return "Made a slide";
            case "add_transition": return "Added a transition";
            case "add_text_overlay": return "Added text";
            case "add_visualizer": return "Added a visualizer";
            case "get_project_state": case "get_transcript": case "describe_clip": return "Read the project";
            case "apply_edit_script": return "Made the edits";
            case "ai_enhance": return "Cleaned up the speech";
            default:
                // A typed action has its own title, in the person's words ("Change a VisLab look").
                com.fadcam.ui.faditor.ai.actions.ActionSpec spec =
                        com.fadcam.ui.faditor.ai.actions.StudioActions.registry().spec(tool);
                if (spec == null) spec = com.fadcam.ui.faditor.ai.actions.AppActions.registry().spec(tool);
                if (spec != null) return spec.title;
                String t = tool.replace('_', ' ');
                return t.isEmpty() ? "Done" : Character.toUpperCase(t.charAt(0)) + t.substring(1);
        }
    }

    private boolean renderProposalCard(@NonNull String s) {
        try {
            String body = s.substring("@@PROPOSAL:".length());
            int tagEnd = body.indexOf("@@");
            if (tagEnd < 0) return false;
            String type = body.substring(0, tagEnd);
            String jsonStr = JoybotAgent.extractJsonObject(body.substring(tagEnd + 2));
            if (jsonStr == null) return false;
            JSONObject payload = new JSONObject(jsonStr);
            if ("narrative".equals(type)) { buildNarrativeCard(payload); return true; }
            if ("broll".equals(type)) { buildBrollCard(payload); return true; }
            if ("avatar_rig".equals(type)) { buildAvatarRigCard(payload); return true; }
            if ("export".equals(type)) { buildExportCard(payload); return true; }
        } catch (Exception ignored) { }
        return false;
    }

    private void buildNarrativeCard(@NonNull JSONObject payload) throws Exception {
        final String clipId = payload.optString("clipId", "");
        JSONArray chunks = payload.getJSONArray("chunks");
        List<JSONObject> rows = new ArrayList<>();
        for (int i = 0; i < chunks.length(); i++) {
            JSONObject c = chunks.optJSONObject(i);
            if (c != null) rows.add(c);
        }
        rows.sort((a, b) -> Long.compare(a.optLong("startMs"), b.optLong("startMs")));

        LinearLayout card = newCardContainer();
        addCardTitle(card, "A new order for this recording");
        addCardSubtitle(card, "Untick a part to leave it out, then Apply.");

        final List<CheckBox> boxes = new ArrayList<>();
        final List<JSONObject> rowData = new ArrayList<>();
        for (JSONObject c : rows) {
            long st = c.optLong("startMs", 0), en = c.optLong("endMs", 0);
            String summary = c.optString("summary", "");
            CheckBox cb = new CheckBox(this);
            cb.setText(formatClock(st) + "–" + formatClock(en)
                    + (summary.isEmpty() ? "" : "  " + summary));
            cb.setChecked(c.optBoolean("keep", true));
            cb.setTextColor(Studio.INK_DIM);
            cb.setPadding(dp(2), dp(4), dp(2), dp(4));
            card.addView(cb);
            boxes.add(cb);
            rowData.add(c);
        }

        addCardButtons(card, v -> {
            try {
                JSONArray out = new JSONArray();
                for (int i = 0; i < rowData.size(); i++) {
                    JSONObject c = new JSONObject(rowData.get(i).toString());
                    c.put("keep", boxes.get(i).isChecked());
                    out.put(c);
                }
                JSONObject args = new JSONObject();
                args.put("clipId", clipId);
                args.put("chunks", out);
                applyProposal("apply_narrative_proposal", args);
            } catch (Exception e) {
                addBotMessage(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("I couldn't put that new order together", e) + " Nothing was changed.");
            }
        });
        messagesContainer.addView(card);
        scrollToBottom();
    }

    private void buildBrollCard(@NonNull JSONObject payload) throws Exception {
        JSONArray cutaways = payload.getJSONArray("cutaways");
        LinearLayout card = newCardContainer();
        addCardTitle(card, "Pictures to cut away to");
        addCardSubtitle(card, "Untick any you don't want, then Apply.");

        final List<CheckBox> boxes = new ArrayList<>();
        final List<JSONObject> rowData = new ArrayList<>();
        for (int i = 0; i < cutaways.length(); i++) {
            JSONObject c = cutaways.optJSONObject(i);
            if (c == null) continue;
            long at = c.optLong("atMs", 0);
            String name = c.optString("assetName", "asset");
            String reason = c.optString("reason", "");
            CheckBox cb = new CheckBox(this);
            cb.setText(formatClock(at) + "  " + name + (reason.isEmpty() ? "" : "  — " + reason));
            cb.setChecked(true);
            cb.setTextColor(Studio.INK_DIM);
            cb.setPadding(dp(2), dp(4), dp(2), dp(4));
            card.addView(cb);
            boxes.add(cb);
            rowData.add(c);
        }

        addCardButtons(card, v -> {
            try {
                JSONArray out = new JSONArray();
                for (int i = 0; i < rowData.size(); i++) {
                    if (boxes.get(i).isChecked()) out.put(rowData.get(i));
                }
                if (out.length() == 0) { addBotMessage("Nothing selected."); return; }
                JSONObject args = new JSONObject();
                args.put("cutaways", out);
                applyProposal("apply_broll_proposal", args);
            } catch (Exception e) {
                addBotMessage(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("I couldn't put those pictures together", e) + " Nothing was changed.");
            }
        });
        messagesContainer.addView(card);
        scrollToBottom();
    }

    /**
     * A5 AI rigging: confirm card for a proposed avatar rig ({@code author_avatar_rig}).
     * Apply registers the rig via {@code apply_avatar_rig}; the user then arms the pose
     * extremes in Avatar Studio (AI does structure, human does taste).
     */
    private void buildAvatarRigCard(@NonNull JSONObject payload) throws Exception {
        final JSONObject rig = payload.getJSONObject("rig");
        String name = payload.optString("name", rig.optString("name", "Avatar"));
        int partCount = payload.optInt("partCount", rig.optJSONArray("parts") != null
                ? rig.optJSONArray("parts").length() : 0);
        int domainCount = payload.optInt("domainCount", rig.optJSONArray("domains") != null
                ? rig.optJSONArray("domains").length() : 0);

        LinearLayout card = newCardContainer();
        addCardTitle(card, "A new avatar");
        addCardSubtitle(card, "Create \"" + name + "\" — " + partCount + " parts, "
                + domainCount + " pose domains. Apply, then tune the extremes in Avatar Studio.");

        JSONArray parts = rig.optJSONArray("parts");
        if (parts != null) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                JSONObject p = parts.optJSONObject(i);
                if (p == null) continue;
                if (sb.length() > 0) sb.append(", ");
                sb.append(p.optString("id", "?"));
            }
            TextView t = new TextView(this);
            t.setText(sb.toString());
            t.setTextColor(Studio.INK_FAINT);
            t.setTextSize(12);
            t.setPadding(0, 0, 0, dp(4));
            card.addView(t);
        }

        addCardButtons(card, v -> {
            try {
                JSONObject args = new JSONObject();
                args.put("rig", rig);
                applyProposal("apply_avatar_rig", args);
            } catch (Exception e) {
                addBotMessage(com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("I couldn't put that avatar together", e) + " Nothing was changed.");
            }
        });
        messagesContainer.addView(card);
        scrollToBottom();
    }

    /**
     * The export card (family "export", ExportActions.export_video). Joybot never starts an export: the card
     * shows the settings, and only "Export now" starts the Studio's own export.
     */
    private void buildExportCard(@NonNull JSONObject payload) throws Exception {
        LinearLayout card = newCardContainer();
        addCardTitle(card, com.fadcam.ui.faditor.ai.joybot.ExportCard.title(payload));
        addCardSubtitle(card, com.fadcam.ui.faditor.ai.joybot.ExportCard.line(payload));
        addExportCardButtons(card, v -> startExportFromCard(payload));
        messagesContainer.addView(card);
        scrollToBottom();
    }

    /** Not now / Export now for the export card: the same row as addCardButtons, with its own labels. */
    private void addExportCardButtons(@NonNull LinearLayout card, @NonNull View.OnClickListener exportNow) {
        LinearLayout rowView = new LinearLayout(this);
        rowView.setOrientation(LinearLayout.HORIZONTAL);
        rowView.setPadding(0, dp(8), 0, 0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        blp.setMarginEnd(dp(8));
        TextView notNow = JoybotChatViews.pill(this, getString(com.fadcam.R.string.chat_not_now), false);
        notNow.setLayoutParams(blp);
        notNow.setContentDescription(getString(com.fadcam.R.string.chat_not_now_description));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(notNow, "Don't export now");
        notNow.setOnClickListener(v -> {
            View sub = card.getChildAt(1);
            if (sub instanceof TextView) ((TextView) sub).setText(com.fadcam.R.string.chat_not_exported);
            setCardEnabled(card, false);
        });
        TextView go = JoybotChatViews.pill(this, getString(com.fadcam.R.string.chat_export_now), true);
        go.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        go.setContentDescription(getString(com.fadcam.R.string.chat_export_now_description));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(go, "Start the export with these settings");
        go.setOnClickListener(v -> { setCardEnabled(card, false); exportNow.onClick(v); });
        rowView.addView(notNow);
        rowView.addView(go);
        card.addView(rowView);
    }

    /**
     * "Export now" on the export card. Starts the export the Studio's Export button starts
     * (FaditorEditorActivity.doStartOutOfProcessExport): the project is written to an export snapshot file,
     * then ExportService gets ACTION_START_EXPORT with the same extras. Off the UI thread.
     */
    private void startExportFromCard(@NonNull JSONObject payload) {
        aiExecutor.execute(() -> {
            String problem = null;
            try {
                com.fadcam.ui.faditor.project.ProjectStorage storage =
                        new com.fadcam.ui.faditor.project.ProjectStorage(this);
                storage.flushPendingWrites();
                com.fadcam.ui.faditor.model.FaditorProject proj = storage.load(payload.optString("projectId", ""));
                if (proj == null) {
                    problem = "I couldn't find this project any more, so nothing was exported.";
                } else if (proj.getTimeline().getTotalDurationMs() <= 0) {
                    problem = "There is nothing to export yet.";
                } else {
                    for (android.content.Intent svc : com.fadcam.ui.faditor.ai.joybot.ExportCard.jobs(this, storage, proj, payload)) {
                        com.fadcam.ui.faditor.export.ExportService.ask(this, svc, proj.getId());
                    }
                }
            } catch (Exception e) {
                problem = com.fadcam.ui.faditor.ai.joybot.PlainTrouble.because("The export didn't start", e);
            }
            final String result = problem;
            runOnUiThread(() -> addBotMessage(result != null ? result
                    : "Exporting — you'll see the progress bar in the Studio and lobby; it keeps going if you close me."));
        });
    }

    private void applyProposal(@NonNull String tool, @NonNull JSONObject args) {
        addBotMessage("Making the change…");
        // Applying a card is its own request: its own undo step.
        requestLabel = "Joybot: " + friendlyToolName(tool).toLowerCase(java.util.Locale.US)
                .replace("apply ", "apply the ");
        requestStepPushed = false;
        aiExecutor.execute(() -> {
            String res = runToolRecorded(tool, args);
            runOnUiThread(() -> {
                addToolResultMessage(tool + " → " + res);
                refreshIdeas(false);
            });
        });
    }

    private LinearLayout newCardContainer() {
        LinearLayout card = new LinearLayout(this);
        card.setTag(JoybotChatViews.CARD_TAG);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.chat_bubble_bot);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), dp(4), dp(40), dp(4));
        card.setLayoutParams(lp);
        return card;
    }

    private void addCardTitle(@NonNull LinearLayout card, @NonNull String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Studio.INK);
        t.setTextSize(16);
        t.setPadding(0, 0, 0, dp(2));
        card.addView(t);
    }

    private void addCardSubtitle(@NonNull LinearLayout card, @NonNull String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Studio.INK_FAINT);
        t.setTextSize(12);
        t.setPadding(0, 0, 0, dp(6));
        card.addView(t);
    }

    private void addCardButtons(@NonNull LinearLayout card, @NonNull View.OnClickListener apply) {
        LinearLayout rowView = new LinearLayout(this);
        rowView.setOrientation(LinearLayout.HORIZONTAL);
        rowView.setPadding(0, dp(8), 0, 0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        blp.setMarginEnd(dp(8));
        TextView discard = JoybotChatViews.pill(this, getString(com.fadcam.R.string.chat_discard), false);
        discard.setLayoutParams(blp);
        discard.setOnClickListener(v -> {
            View sub = card.getChildAt(1);
            if (sub instanceof TextView) ((TextView) sub).setText(com.fadcam.R.string.chat_discarded);
            setCardEnabled(card, false);
        });
        TextView applyBtn = JoybotChatViews.pill(this, getString(com.fadcam.R.string.chat_apply), true);
        applyBtn.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        applyBtn.setOnClickListener(v -> { setCardEnabled(card, false); apply.onClick(v); });
        androidx.appcompat.widget.TooltipCompat.setTooltipText(discard, "Don't make this change");
        androidx.appcompat.widget.TooltipCompat.setTooltipText(applyBtn, "Make this change (one Undo puts it back)");
        rowView.addView(discard);
        rowView.addView(applyBtn);
        card.addView(rowView);
    }

    private void setCardEnabled(@NonNull LinearLayout card, boolean enabled) {
        for (int i = 0; i < card.getChildCount(); i++) {
            View v = card.getChildAt(i);
            v.setEnabled(enabled);
            if (v instanceof LinearLayout) {
                LinearLayout r = (LinearLayout) v;
                for (int j = 0; j < r.getChildCount(); j++) {
                    r.getChildAt(j).setEnabled(enabled);
                    r.getChildAt(j).setAlpha(enabled ? 1f : 0.4f);   // (a pill has no greyed look of its own)
                }
            }
        }
    }

    private static String formatClock(long ms) {
        if (ms < 0) ms = 0;
        long s = ms / 1000;
        return String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private void updateLastBotMessage(@NonNull String text) {
        int count = messagesContainer.getChildCount();
        // Joybot's newest text bubble, even when an Undo card or a tool line landed below it
        // after it opened (the "Working…" that used to be left behind) — but never one older than
        // the person's newest message.
        for (int i = count - 1; i >= 0; i--) {
            Object tag = messagesContainer.getChildAt(i).getTag();
            if ("user".equals(tag)) break;
            if ("bot".equals(tag)) { count = i + 1; break; }
        }
        if (count > 0) {
            View last = messagesContainer.getChildAt(count - 1);
            if (last instanceof FrameLayout) {
                FrameLayout fl = (FrameLayout) last;
                if (fl.getChildCount() > 0 && fl.getChildAt(0) instanceof TextView) {
                    ((TextView) fl.getChildAt(0)).setText(JoybotChatViews.styled(text));
                }
                if (fl.getChildCount() > 1) {
                    fl.getChildAt(1).setTag(text);
                }
                if (fl.getChildCount() > 2) {
                    fl.getChildAt(2).setTag(text);   // the report flag
                }
            } else if (last instanceof TextView) {
                ((TextView) last).setText(text);
            }
        }
        // Also update the message log
        synchronized (messageLog) {
            if (!messageLog.isEmpty()) {
                String[] last = messageLog.get(messageLog.size() - 1);
                if ("bot".equals(last[0])) {
                    last[1] = text;
                } else {
                    messageLog.add(new String[]{"bot", text});
                    trimMessageLog();
                }
            } else {
                messageLog.add(new String[]{"bot", text});
                trimMessageLog();
            }
        }
        scrollToBottom();
    }

    /** Every piece of an answer comes through here, so it must never touch the typing focus: see {@link #toBottom}. */
    private void scrollToBottom() {
        scrollContainer.post(() -> {
            toBottom();
            messagesContainer.requestLayout();
        });
        scrollContainer.postDelayed(this::toBottom, 100);
    }

    /**
     * Not {@code fullScroll}: that also moves the FOCUS to the lowest bubble (their words are selectable), so whatever was
     * being typed while Joybot answered lost its last word and the rest of the keys went nowhere (emulator, 12-22).
     */
    private void toBottom() {
        if (scrollContainer.getChildCount() == 0) return;
        int y = scrollContainer.getChildAt(0).getBottom() + scrollContainer.getPaddingBottom() - scrollContainer.getHeight();
        scrollContainer.smoothScrollTo(0, Math.max(0, y));
    }

    private void addTickerTick(boolean isUser) {
        if (tickerContainer == null) return;
        View tick = new View(this);
        // Short rounded-end notch (a tiny "pill" line), not a dot.
        int tickWidth = dp(4);
        int tickHeight = dp(11);
        int margin = dp(2);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(tickWidth, tickHeight);
        lp.setMargins(0, margin, 0, margin);
        lp.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        tick.setLayoutParams(lp);
        // Colours match the bubble they stand for: yours wear the studio gradient, Joybot's are grey.
        GradientDrawable shape = isUser
                ? new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Studio.GO, Studio.GO_END})
                : new GradientDrawable();
        shape.setShape(GradientDrawable.RECTANGLE);
        shape.setCornerRadius(tickWidth / 2f);
        if (!isUser) shape.setColor(Studio.INK_OFF);
        tick.setBackground(shape);
        final int idx = messageViews.size() - 1;
        tick.setOnClickListener(v -> scrollToMessage(idx));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(tick, isUser ? "Jump to what you said here" : "Jump to Joybot's message");
        tickerContainer.addView(tick);
    }

    private void rebuildTicker() {
        if (tickerContainer == null) return;
        tickerContainer.removeAllViews();
        for (int i = 0; i < messageViews.size(); i++) {
            boolean isUser = false;
            if (i < messageLog.size()) {
                String[] entry = messageLog.get(i);
                isUser = "user".equals(entry[0]);
            }
            addTickerTick(isUser);
        }
    }

    private void scrollToMessage(int index) {
        if (index < 0 || index >= messageViews.size()) return;
        View target = messageViews.get(index);
        int scrollY = target.getTop() - scrollContainer.getPaddingTop();
        scrollContainer.smoothScrollTo(0, Math.max(0, scrollY));
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    public void onDestroy() {
        if (destroyed) return;
        destroyed = true;
        if (arrival != null) arrival.onDestroy();
        AIChatState.chatActive = false;
        JoybotJobs.detach(jobListener);
        JoybotAgent.detach(agentListener);
        handsFreeClock.removeCallbacksAndMessages(null);
        if (talkWaiting && talkClient != null) {
            final com.fadcam.ui.faditor.ai.bridge.TalkClient c = talkClient;
            new Thread(c::stop, "joybot-talk-stop").start();   // closing the chat stops the computer's AI too
        }
        if (voice != null) voice.release();
        aiExecutor.shutdownNow();
    }

    /**
     * Update the model-slug label, with an EYE when the connected model can see images.
     *
     * <p>The eye is an honesty affordance, not a gate: routing already pre-filters by what the
     * request contains, so attaching an image to {@code openrouter/free} is safe regardless.
     * What the user cannot otherwise know is whether asking "does this text read over that
     * background" will actually be answered by something with eyes.</p>
     *
     * <p>Three states, deliberately. {@link ModelCapabilities.Vision#UNKNOWN} — before the
     * catalogue has been fetched, or after a failed fetch — shows NO marker at all rather than a
     * dark eye, because "nobody has checked" is not the same claim as "it cannot see".</p>
     */
    private void updateModelLabel() {
        if (modelLabel == null) return;
        boolean hasKey = AiService.ready(this, apiKey);
        modelLabel.setVisibility(View.VISIBLE);
        if (!hasKey) {
            modelLabel.setText(com.fadcam.R.string.chat_offline_helper);
            return;
        }
        if (ModelCatalog.talkingToPictures(this)) {
            modelLabel.setText("\uD83C\uDFA8 " + ModelCatalog.nameOf(this, JoybotPictures.model(this)) + " \u25BE");
            return;
        }
        String id = model == null || model.isEmpty() ? DEFAULT_MODEL : model;
        ModelCapabilities.Vision v = visionOf(id);
        String marker = v == ModelCapabilities.Vision.YES ? "  \uD83D\uDC41"
                : (v == ModelCapabilities.Vision.NO ? "  \u20E0" : "");
        // With more than one account, say which one is talking.
        String account = AiAccounts.list(this).size() > 1 ? AiAccounts.active(this).name + " \u00B7 " : "";
        if (needsModelPick()) {
            // OpenRouter's free router means nothing to OpenAI: say what's missing, not "Free models".
            modelLabel.setText(account + "pick a model \u25BE");
            return;
        }
        modelLabel.setText(account + ModelCatalog.nameOf(this, id) + marker + " \u25BE");
        maybeRefreshCapabilities();
    }

    /**
     * Tap the model name: the starred models, one tap to switch (owner, 2026-10-14: "switch on the
     * fly between my starred models"), plus "Find more models…".
     */
    private void showModelSwitcher() {
        java.util.List<String> ids = new ArrayList<>(ModelCatalog.stars(this));
        java.util.Collections.sort(ids);
        // The free router first (on OpenRouter — it means nothing to another service).
        ids.remove(ModelCatalog.FREE_ROUTER.id);
        if (!AiService.isCustom(this)) ids.add(0, ModelCatalog.FREE_ROUTER.id);
        final java.util.List<String> labels = new ArrayList<>();
        final java.util.List<Runnable> actions = new ArrayList<>();
        boolean pics = ModelCatalog.talkingToPictures(this);
        for (String id : ids) {
            boolean isPic = ModelCatalog.isPictureModel(this, id);
            boolean current = isPic ? (pics && id.equals(JoybotPictures.model(this)))
                    : (!pics && id.equals(model == null ? DEFAULT_MODEL : model));
            labels.add((current ? "\u2713 " : "    ") + (isPic ? "\uD83C\uDFA8 " : "") + ModelCatalog.nameOf(this, id));
            actions.add(() -> {
                if (isPic) usePictureModel(id); else useChatModel(id);
            });
        }
        labels.add("Find and star more models\u2026");
        actions.add(() -> ModelPicker.show(act, false, new ModelPicker.OnPick() {
            @Override public void chat(@NonNull ModelCatalog.Model m) { useChatModel(m.id); }
            @Override public void pictures(@NonNull ModelCatalog.Model m) { usePictureModel(m.id); }
        }));
        // MORE THAN ONE SUBSCRIPTION (owner, 2026-10-15): every other saved account, one tap away.
        AiAccounts.Account in = AiAccounts.active(this);
        for (AiAccounts.Account a : AiAccounts.list(this)) {
            if (a.id.equals(in.id)) continue;
            labels.add("\u21c4 Use your " + a.name + " account");
            actions.add(() -> switchAccount(a.id));
        }
        labels.add("+ Add another AI account\u2026");
        actions.add(() -> {
            AiAccounts.addBlank(this);
            reloadAccount();
            showSettingsDialog();
        });
        StudioDialog.builder(this).kind(DialogKind.MENU)
                .setTitle(com.fadcam.R.string.chat_talk_to)
                .setItems(labels.toArray(new String[0]), (d, w) -> actions.get(w).run())
                .show();
    }

    /** Use another saved AI account: its key, address and model become Joybot's. */
    private void switchAccount(@NonNull String id) {
        AiAccounts.switchTo(this, id);
        reloadAccount();
        AiAccounts.Account a = AiAccounts.active(this);
        if (AiService.isCustom(this) && (model == null || model.isEmpty() || model.equals(DEFAULT_MODEL))) {
            addBotMessage("Now using your " + a.name + " account. Pick a model to talk to.");
            ModelPicker.show(act, false, new ModelPicker.OnPick() {
                @Override public void chat(@NonNull ModelCatalog.Model m) { useChatModel(m.id); }
                @Override public void pictures(@NonNull ModelCatalog.Model m) { usePictureModel(m.id); }
            });
            return;
        }
        addBotMessage("Now using your " + a.name + " account (" + ModelCatalog.nameOf(this, model) + ").");
    }

    /** Re-read the account in use into this screen (after a switch, an add or a removal). */
    /** A key this phone could not lock away was not kept: said once, in the chat, where the key is asked for. */
    private boolean tellIfKeyNotKept() {
        if (!AiKey.takeNotKept(this)) return false;
        addBotMessage(getString(com.fadcam.R.string.chat_key_not_kept));
        return true;
    }

    private void reloadAccount() {
        apiKey = AiKey.get(this);
        model = SharedPreferencesManager.getInstance(this).sharedPreferences.getString(PREF_MODEL, DEFAULT_MODEL);
        if (AiService.isCustom(this)) ModelCatalog.setTalkingToPictures(this, false);
        updateModelLabel();
        tellIfKeyNotKept();
    }

    /** Every typed action, as "What can I do here?" lists them. */
    @NonNull
    private static List<com.fadcam.ui.faditor.ai.joybot.WhatHere.Action> roomActions() {
        List<com.fadcam.ui.faditor.ai.joybot.WhatHere.Action> out = new ArrayList<>();
        List<com.fadcam.ui.faditor.ai.actions.ActionSpec> specs = new ArrayList<>(
                com.fadcam.ui.faditor.ai.actions.StudioActions.registry().specs());
        specs.addAll(com.fadcam.ui.faditor.ai.actions.AppActions.registry().specs());
        for (com.fadcam.ui.faditor.ai.actions.ActionSpec s : specs) {
            out.add(new com.fadcam.ui.faditor.ai.joybot.WhatHere.Action(s.tool, s.title, s.wing,
                    s.effect == com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect.READ));
        }
        return out;
    }

    // ── BOT-6 talk half: Joybot's chat talking to the AI on the person's computer ──────────

    /**
     * Setup answers, "talk to OpenCode" / "back to Joybot", and every message while the chat talks to the
     * computer's AI. True when this took the message.
     */
    private boolean talkTurn(@NonNull String text) {
        if (talkFlow.expectingAddress()) {
            if (talkFlow.takeAddress(text)) return true;
            talkFlow.drop();   // something else: Joybot answers it as usual
        }
        boolean on = TalkLink.on(this);
        if (on && com.fadcam.ui.faditor.ai.bridge.TalkWords.asksToStop(text)) {
            talkOff();
            return true;
        }
        com.fadcam.ui.faditor.ai.bridge.ComputerAi.Kind named = com.fadcam.ui.faditor.ai.bridge.TalkWords.asksToTalk(text);
        if (named != null || com.fadcam.ui.faditor.ai.bridge.TalkWords.asksToTalkAny(text)) {
            TalkLink link = TalkLink.get(this);
            if (link != null && (named == null || named == link.kind)) {
                talkOn(link);
            } else {
                talkFlow.start(named);
            }
            return true;
        }
        if (on) {
            talkTo(text);
            return true;
        }
        return false;
    }

    private void talkOn(@NonNull TalkLink link) {
        TalkLink.setOn(this, true);
        talkClient = null;
        refreshTalkBar();
        addBotMessage(com.fadcam.ui.faditor.ai.bridge.TalkWords.talkingNow(link.kind));
    }

    /** Back to Joybot (the bar's button, or "back to Joybot"). The link stays saved. */
    private void talkOff() {
        TalkLink link = TalkLink.get(this);
        if (talkWaiting) stopTalk();
        TalkLink.setOn(this, false);
        talkClient = null;
        refreshTalkBar();
        if (link != null) addBotMessage(com.fadcam.ui.faditor.ai.bridge.TalkWords.backToJoybot(link.kind));
        if (actor != null) com.fadcam.ui.lobby.JoybotDirector.moment(actor, "thanks");
    }

    /** Hands the words to the computer's AI and brings its answer back as a bubble. */
    private void talkTo(@NonNull String text) {
        final TalkLink link = TalkLink.get(this);
        if (link == null) {
            TalkLink.setOn(this, false);
            refreshTalkBar();
            return;
        }
        if (talkClient == null) {
            talkClient = com.fadcam.ui.faditor.ai.bridge.TalkClient.of(link.kind, link.base, link.secret,
                    new com.fadcam.ui.faditor.ai.bridge.TalkClient.UrlHttp());
            talkNoted = false;
        }
        final com.fadcam.ui.faditor.ai.bridge.TalkClient client = talkClient;
        final boolean note = !talkNoted;
        talkNoted = true;
        final String where = roomWords();
        final String pid = projectId;
        final boolean door = com.fadcam.ui.faditor.ai.bridge.BridgeService.state().on;
        addBotMessage(com.fadcam.ui.faditor.ai.bridge.TalkWords.carrying(link.kind));
        talkWaiting = true;
        setBusy(true);
        com.fadcam.ui.lobby.JoybotDirector.thinking(actor, text);
        new Thread(() -> {
            String said = text;
            if (note) {
                String name = null;
                if (pid != null) {
                    try {
                        com.fadcam.ui.faditor.model.FaditorProject p =
                                new com.fadcam.ui.faditor.project.ProjectStorage(getApplicationContext()).load(pid);
                        if (p != null) name = p.getName();
                    } catch (Throwable ignored) { }
                }
                said = com.fadcam.ui.faditor.ai.bridge.TalkWords.firstNote(where, name, door) + text;
            }
            final com.fadcam.ui.faditor.ai.bridge.TalkClient.Reply r = client.send(said);
            runOnUiThread(() -> {
                if (gone() || client != talkClient || !talkWaiting) return;   // closed, or stopped meanwhile
                talkWaiting = false;
                setBusy(false);
                if (r.ok()) {
                    updateLastBotMessage(link.kind.shown + ":\n" + r.text);
                    actor.setMood(JoybotView.Mood.TALK);
                    actor.postDelayed(() -> {
                        if (!busy && actor.getMood() == JoybotView.Mood.TALK) actor.setMood(JoybotView.Mood.IDLE);
                    }, 1800L);
                    try {
                        conversationHistory.add(new JSONObject().put("role", "user").put("content",
                                "[The person asked " + link.kind.shown + " on their computer: " + text
                                        + "\n" + link.kind.shown + " answered: " + r.text + "]"));
                    } catch (Exception ignored) { }
                } else {
                    updateLastBotMessage(com.fadcam.ui.faditor.ai.bridge.TalkWords.problem(r.problem, link.kind));
                    nervous();
                    talkClient = null;   // the next message starts afresh
                    if (r.problem == com.fadcam.ui.faditor.ai.bridge.TalkClient.Problem.WIFI_NOT_YET) {
                        TalkLink.setOn(ChatPane.this, false);   // that link can't work: set it up over the cable
                        refreshTalkBar();
                        talkFlow.start(link.kind);
                    }
                }
                // What it changed with my tools: now, and once its burst is over.
                showBridgeTrails();
                messagesContainer.postDelayed(() -> { if (!gone()) showBridgeTrails(); },
                        JoybotAgent.Bridged.BURST_MS + 1500L);
            });
        }, "joybot-talk").start();
    }

    /** Stop while the computer's AI works: it is told to stop and the line is cut. */
    private void stopTalk() {
        talkWaiting = false;
        final com.fadcam.ui.faditor.ai.bridge.TalkClient c = talkClient;
        talkClient = null;
        if (c != null) new Thread(c::stop, "joybot-talk-stop").start();
        TalkLink link = TalkLink.get(this);
        if (link != null) updateLastBotMessage(com.fadcam.ui.faditor.ai.bridge.TalkWords.stoppedIt(link.kind));
        actor.setMood(JoybotView.Mood.IDLE);
        setBusy(false);
        showBridgeTrails();
    }

    /** "Talking to OpenCode on your computer" above the typing box while it's on, with a way back to Joybot. */
    private void refreshTalkBar() {
        View input = findViewById(R.id.chat_input_bar);
        if (input == null) return;
        TalkLink link = TalkLink.on(this) ? TalkLink.get(this) : null;
        if (link == null) {
            if (talkBar != null) talkBar.setVisibility(View.GONE);
            androidx.appcompat.widget.TooltipCompat.setTooltipText(sendButton, "Send your message to Joybot");
            return;
        }
        if (talkBar == null) {
            talkBar = new LinearLayout(this);
            talkBar.setOrientation(LinearLayout.HORIZONTAL);
            talkBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
            int p = Math.round(8 * getResources().getDisplayMetrics().density);
            talkBar.setPadding(p, p / 2, p, 0);
            talkBar.setBackgroundColor(0xDB111114);   // the input bar's own ground
            android.view.ViewGroup parent = (android.view.ViewGroup) input.getParent();
            parent.addView(talkBar, parent.indexOfChild(input));
        }
        talkBar.removeAllViews();
        int gap = Math.round(6 * getResources().getDisplayMetrics().density);
        TextView chip = JoybotChatViews.pill(this, com.fadcam.ui.faditor.ai.bridge.TalkWords.barLabel(link.kind), true);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(chip, com.fadcam.ui.faditor.ai.bridge.TalkWords.barTip(link.kind));
        chip.setOnClickListener(v -> addBotMessage(com.fadcam.ui.faditor.ai.bridge.TalkWords.barTip(link.kind)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginEnd(gap);
        chip.setLayoutParams(lp);
        talkBar.addView(chip);
        TextView back = JoybotChatViews.pill(this, com.fadcam.ui.faditor.ai.bridge.TalkWords.BACK_LABEL, false);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(back, com.fadcam.ui.faditor.ai.bridge.TalkWords.BACK_TIP);
        back.setContentDescription(com.fadcam.ui.faditor.ai.bridge.TalkWords.BACK_TIP);
        back.setOnClickListener(v -> talkOff());
        talkBar.addView(back);
        talkBar.setVisibility(View.VISIBLE);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(sendButton,
                com.fadcam.ui.faditor.ai.bridge.TalkWords.sendTip(link.kind));
    }

    /** What the talk setup needs from this screen. */
    @NonNull
    private com.fadcam.ui.faditor.ai.joybot.TalkFlow.Host talkHost() {
        return new com.fadcam.ui.faditor.ai.joybot.TalkFlow.Host() {
            @NonNull @Override public android.content.Context context() { return ChatPane.this; }
            @Override public void say(@NonNull String text) { addBotMessage(text); }
            @Override public void show(@NonNull View card) {
                messagesContainer.addView(card);
                messageViews.add(card);
                scrollToBottom();
            }
            @Override public void readyForSecret(boolean on) { keyMode(on); }
            @Override public boolean doorOpen() { return com.fadcam.ui.faditor.ai.bridge.BridgeService.state().on; }
            @Nullable @Override public String pairedComputer() {
                return com.fadcam.ui.faditor.ai.bridge.BridgeService.state().pairedFrom;
            }
            @Override public void openBridge() {
                startActivity(com.fadcam.ui.faditor.ai.bridge.BridgeActivity.intent(ChatPane.this, projectId, room));
            }
            @Override public void connected(@NonNull com.fadcam.ui.faditor.ai.bridge.ComputerAi.Kind kind,
                                            @NonNull String base, @NonNull String secret) {
                if (!TalkLink.save(ChatPane.this, kind, base, secret)) {
                    addBotMessage(com.fadcam.ui.faditor.ai.bridge.TalkWords.couldNotLock());
                    return;
                }
                talkClient = null;
                refreshTalkBar();
            }
        };
    }

    /** What the connect-an-AI conversation needs from this screen. */
    @NonNull
    private com.fadcam.ui.faditor.ai.joybot.SetupFlow.Host setupHost() {
        return new com.fadcam.ui.faditor.ai.joybot.SetupFlow.Host() {
            @NonNull @Override public android.content.Context context() { return ChatPane.this; }
            @Override public void say(@NonNull String text) { addBotMessage(text); }
            @Override public void show(@NonNull View card) {
                messagesContainer.addView(card);
                messageViews.add(card);
                scrollToBottom();
            }
            @Override public void openUrl(@NonNull String url) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
                } catch (Exception e) {
                    addBotMessage("I couldn't open a browser. The address is " + url);
                }
            }
            @Override public void readyForKey(boolean on) { keyMode(on); }
            @Override public void connect(@NonNull String key, @NonNull com.fadcam.ui.faditor.ai.joybot.AiProviders.Provider p) {
                connectKey(key, p);
            }
            @Nullable @Override public String connectedTo() {
                return AiService.ready(ChatPane.this, apiKey) ? AiAccounts.active(ChatPane.this).name : null;
            }
            @Override public boolean bridgeReady() { return true; }
            @Override public void talkSetup(@Nullable com.fadcam.ui.faditor.ai.bridge.ComputerAi.Kind which) {
                talkFlow.start(which);
            }
            @Override public void openBridge() {
                startActivity(com.fadcam.ui.faditor.ai.bridge.BridgeActivity.intent(ChatPane.this, projectId, room));
            }
        };
    }

    /**
     * The typing box takes a key: hidden like a password and kept out of the keyboard's suggestions
     * (a keyboard that learns a key offers it to the next app). Off again once a key arrives.
     */
    private void keyMode(boolean on) {
        if (chatInputType == -1) chatInputType = inputField.getInputType();
        if (on) {
            inputField.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
                    | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            inputField.setHint(com.fadcam.R.string.chat_paste_key);
            inputField.requestFocus();
        } else {
            inputField.setInputType(chatInputType);
            inputField.setHint(com.fadcam.R.string.chat_ask_anything);
        }
    }

    /**
     * A key checked in the chat becomes an account and the one in use, as ⚙ would save it. The account
     * in use is kept when it already has a key (switch back from the model name at the top).
     */
    private void connectKey(@NonNull String key, @NonNull com.fadcam.ui.faditor.ai.joybot.AiProviders.Provider p) {
        if (AiAccounts.active(this).hasKey() || AiService.isCustom(this)) AiAccounts.addBlank(this);
        AiKey.set(this, key);
        AiService.setBase(this, p.base);
        String mdl = p.startModel.isEmpty() ? DEFAULT_MODEL : p.startModel;
        SharedPreferencesManager.getInstance(this).sharedPreferences.edit().putString(PREF_MODEL, mdl).apply();
        if (AiService.isCustom(this)) ModelCatalog.setTalkingToPictures(this, false);
        AiAccounts.syncActive(this, AiAccounts.freshName(this, AiService.isCustom(this) ? AiService.base(this) : "",
                AiAccounts.active(this).id));
        apiKey = AiKey.get(this);
        model = mdl;
        updateModelLabel();
        refreshIdeas(false);
        if (tellIfKeyNotKept()) return;
        if (AiService.isCustom(this)) {
            // Not OpenRouter: the person picks from the models their own account has.
            addBotMessage("Pick the model to talk to — these are the ones your account has.");
            ModelPicker.show(act, false, new ModelPicker.OnPick() {
                @Override public void chat(@NonNull ModelCatalog.Model m) { useChatModel(m.id); }
                @Override public void pictures(@NonNull ModelCatalog.Model m) { usePictureModel(m.id); }
            });
            return;
        }
        addBotMessage(com.fadcam.ui.faditor.ai.joybot.SetupTalk.firstTry(projectId != null));
    }

    private void useChatModel(@NonNull String id) {
        model = id;
        SharedPreferencesManager.getInstance(this).sharedPreferences.edit().putString(PREF_MODEL, id).apply();
        AiAccounts.syncActive(this, null);
        ModelCatalog.setTalkingToPictures(this, false);
        updateModelLabel();
        addBotMessage("Now talking with " + ModelCatalog.nameOf(this, id) + ".");
    }

    private void usePictureModel(@NonNull String id) {
        JoybotPictures.setModel(this, id);
        ModelCatalog.setTalkingToPictures(this, true);
        updateModelLabel();
        final String name = ModelCatalog.nameOf(this, id);
        aiExecutor.execute(() -> {
            String price = JoybotPictures.priceWords(id);
            runOnUiThread(() -> addBotMessage("Now every message makes a picture with " + name
                    + (price != null ? " (" + price + " each)" : "") + ". Tap the name at the top to talk normally again."));
        });
    }

    /** Header speaker: read Joybot's replies aloud, on or off, without opening settings. */
    private void addReadAloudToggle() {
        View settings = findViewById(R.id.chat_settings);
        if (settings == null || !(settings.getParent() instanceof LinearLayout)) return;
        LinearLayout bar = (LinearLayout) settings.getParent();
        TextView speaker = new TextView(this);
        speaker.setTypeface(ResourcesCompat.getFont(this, R.font.materialicons));
        speaker.setTextSize(22);
        speaker.setGravity(android.view.Gravity.CENTER);
        speaker.setTextColor(com.fadcam.ui.faditor.Studio.INK);
        Runnable paint = () -> {
            boolean on = JoybotVoice.readAloud(this);
            speaker.setText(on ? "volume_up" : "volume_off");
            speaker.setAlpha(on ? 1f : 0.55f);
            androidx.appcompat.widget.TooltipCompat.setTooltipText(speaker,
                    on ? "Joybot reads his replies aloud (tap to stop)" : "Have Joybot read his replies aloud");
            speaker.setContentDescription(on ? "Reading aloud: on" : "Reading aloud: off");
        };
        paint.run();
        speaker.setOnClickListener(v -> {
            boolean on = !JoybotVoice.readAloud(this);
            JoybotVoice.setReadAloud(this, on);
            if (!on) voice.hush();
            paint.run();
        });
        // after the cog: the cog is on the far left, over Joybot (owner, 11-15 midday)
        bar.addView(speaker, bar.indexOfChild(settings) + 1, new LinearLayout.LayoutParams(dp(40), dp(40)));
    }

    /**
     * Kick a background refresh of the model catalogue if it is missing or stale, then redraw.
     *
     * <p>Public endpoint, no key needed. Failure is silent by design — a network hiccup must not
     * flip a correct eye into a wrong one, so the previous answer simply stands.</p>
     */
    private void maybeRefreshCapabilities() {
        if (!ModelCapabilities.needsRefresh()) return;
        aiExecutor.execute(() -> ModelCapabilities.refreshBlocking(
                () -> runOnUiThread(() -> {
                    // Guard: the refresh outlives a quick close of this screen.
                    if (isFinishing() || isDestroyed() || modelLabel == null) return;
                    updateModelLabel();
                })));
    }
}
