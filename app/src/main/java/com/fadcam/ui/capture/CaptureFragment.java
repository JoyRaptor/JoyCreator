package com.fadcam.ui.capture;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Size;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Surface;
import android.view.TextureView;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.fadcam.FLog;
import com.fadcam.CameraType;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.RecordingState;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.dualcam.DualCameraCapability;
import com.fadcam.motion.domain.trigger.CaptureTrigger;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.capture.CaptureRule.Mode;
import com.fadcam.ui.capture.prompter.Prompter;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.lobby.CameraJoybot;
import com.fadcam.media.CameraSizes;
import com.fadcam.utils.StorageInfoCache;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Joy Creator's own Capture screen (REB-CAM step 2; the owner's picks 12-10, "mixed · A2 J2 B2 C2 D2 E3 F2 G3 H3 I3
 * K1", B2 changed to a small 3-way toggle Camera | Screen | Audio). It stands beside the classic camera home
 * (HomeFragment, selectable in Settings &gt; Video player through {@link CaptureChoice}) and drives the same engine:
 * the same intents out and the same broadcasts in ({@link CaptureCamera}, {@link CaptureScreen}). The pure sums are
 * in {@link CaptureRule}; the picture's touch is {@link CapturePicture}; the facts {@link CaptureInfo}; "When to
 * record" {@link CaptureWhen}; the big button {@link RecordButton}; Audio mode is the voice recorder (VoicePane).
 */
public class CaptureFragment extends Fragment implements CaptureCamera.Listener, CapturePicture.Host,
        com.fadcam.ui.faditor.ai.RoomChat.StepListener {

    static final String PREF_MODE = "capture_ui_mode";
    private static final String STATE_FULL = "capture_full";
    static final String PREF_HINTS = "capture_ui_hints_shown";
    private static final String PREF_BOTH_HINTS = "capture_ui_both_hints_shown";
    private static final long TICK_MS = 1000L;
    private static final long HINT_MS = 5000L;
    private static final long PREVIEW_AFTER_TAKE_MS = 700L;
    private static final String TAG = "CaptureFragment";
    private static final long PREVIEW_RETRY_MS = 6000L;
    private static final long PREVIEW_MIN_GAP_MS = 1500L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final CaptureCamera camera = new CaptureCamera(this);
    private final CaptureScreen screen = new CaptureScreen(this);

    private SharedPreferencesManager prefs;
    private Mode mode = Mode.CAMERA;

    private View root;
    private LinearLayout content, side, modes, page;
    @Nullable private com.fadcam.opengl.PhoneHold hold;
    private FrameLayout picture, voiceSlot;
    /** A film closed sooner than this says nothing: the words would only flicker. */
    private static final long SAVING_AFTER_MS = 500;
    private View saving, cameraAsk_, sleep, screenNote, recLine, focusRing, sideGap, sideRoll, top, row, whenSlot;
    private TextureView texture;
    private TextView eye, hint, fullHint, timePill, torch, flip, pause, photo, turn;
    private TextView[] modeButtons;
    private RecordButton record;
    private LensRow lensRow;
    private BothBox bothBox;
    /** The take of two that is running was begun with the phone on its side: its film stays that way. */
    private boolean bothWide;
    /** That take has been given this screen's picture to draw on. */
    private boolean bothSeen;
    private CaptureInfo info;
    private CaptureWhen when;
    @Nullable private CameraJoybot joybot;
    @Nullable private VoicePane voice;
    /** DOC-1d/e/q: the teleprompter over the picture (Camera mode). */
    @Nullable private Prompter prompter;

    @Nullable private Surface surface;
    private int surfaceW, surfaceH;
    /** FREE-1: the picture filling the screen, with the same buttons on it. */
    @Nullable private CaptureFull full;
    /** Turning the phone rebuilds this view without saving any state: whether the picture filled the screen before. */
    private boolean wasFull;
    /** A preview start was sent and not yet answered (keeps the ticker from sending it again). */
    private boolean previewAsked;
    private long previewAskedAt;
    private long aliveCheckedAt;   // when a take on screen was last checked against the recorder
    /** What the torch's place last showed (null: not yet): the torch, or in a take of the screen its sound. */
    @Nullable private String torchPainted;
    private boolean wasLive;
    /** The take that is running started "on motion" or "on sound" (D2 applies when a take starts). */
    private boolean triggeredTake;
    private boolean hintShownThisVisit;
    private volatile long availableBytes = -1L;
    private volatile boolean measuring;

    private int[] evRange = {-6, 6};
    private float[] zoomRange = {1f, 5f};
    private int evStart;
    private float zoomStart = 1f;
    private int lastW, lastH;

    /** No camera permission: ask; a phone that will not ask again gets its settings page instead. */
    private final ActivityResultLauncher<String> cameraAsk = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)) {
                    Context c = getContext();
                    if (c != null) {
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.fromParts("package", c.getPackageName(), null)));
                        } catch (Exception ignored) { }
                    }
                }
                syncPreview();
            });

    private final ActivityResultLauncher<Intent> consent = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                Context c = getContext();
                if (c != null) screen.onConsent(c, r.getResultCode(), r.getData());
                if (prompter != null && r.getResultCode() != android.app.Activity.RESULT_OK) prompter.onTakeAbandoned();
            });

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            tick();
            main.postDelayed(this, TICK_MS);
        }
    };

    private final Runnable hideHints = () -> {
        if (hint != null) hint.setVisibility(View.GONE);
        if (fullHint != null) fullHint.setVisibility(View.GONE);
    };

    private final Runnable previewAgain = this::syncPreview;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle state) {
        return inflater.inflate(R.layout.fragment_capture, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        Context c = requireContext();
        prefs = SharedPreferencesManager.getInstance(c);
        mode = Mode.fromKey(prefs.sharedPreferences.getString(PREF_MODE, null));

        root = v;
        content = v.findViewById(R.id.capture_content);
        side = v.findViewById(R.id.capture_side);
        sideGap = v.findViewById(R.id.capture_side_gap);
        sideRoll = v.findViewById(R.id.capture_side_roll);
        top = v.findViewById(R.id.capture_top);
        page = v.findViewById(R.id.capture_root);
        turn = v.findViewById(R.id.capture_turn);
        modes = v.findViewById(R.id.capture_modes);
        picture = v.findViewById(R.id.capture_picture);
        voiceSlot = v.findViewById(R.id.capture_voice_slot);
        sleep = v.findViewById(R.id.capture_sleep);
        screenNote = v.findViewById(R.id.capture_screen_note);
        cameraAsk_ = v.findViewById(R.id.capture_camera_ask);
        View allow = v.findViewById(R.id.capture_camera_allow);
        SheetKit.label(allow, getString(R.string.capture_ui_camera_allow_tip));
        allow.setOnClickListener(x -> cameraAsk.launch(Manifest.permission.CAMERA));
        recLine = v.findViewById(R.id.capture_rec_line);
        saving = v.findViewById(R.id.capture_saving);
        focusRing = v.findViewById(R.id.capture_focus_ring);
        texture = v.findViewById(R.id.capture_texture);
        eye = v.findViewById(R.id.capture_eye);
        hint = v.findViewById(R.id.capture_hint);
        fullHint = v.findViewById(R.id.capture_full_hint);
        timePill = v.findViewById(R.id.capture_time_pill);
        row = v.findViewById(R.id.capture_row);
        // Opened on Audio the row has no size yet: its buttons get their places when it first shows, or they lie on Record.
        row.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) placeRow();
        });
        torch = v.findViewById(R.id.capture_torch);
        flip = v.findViewById(R.id.capture_flip);
        pause = v.findViewById(R.id.capture_pause);
        photo = v.findViewById(R.id.capture_shot);
        record = v.findViewById(R.id.capture_record);
        lensRow = v.findViewById(R.id.capture_lens_row);
        lensRow.setLenses(LensList.read(c));
        lensRow.setOnPick(this::pickLens);
        if (new DualCameraCapability(c).isSupported()) lensRow.addBoth(this::pickBoth);

        dress(c);
        buildModes(c);
        CaptureJoybot.add(this, v.findViewById(R.id.capture_top));   // BOT2-d: his orb after the toggle
        View orb = v.findViewWithTag(com.fadcam.ui.lobby.arrival.JoybotOpen.BUTTON_TAG)   /* marked as his button, which is its tag */;
        // The biggest text on a small phone cut "Audio" and pushed Joybot off the screen.
        for (TextView b : modeButtons) com.fadcam.ui.WordFit.bigWhileKeeping(b, orb, 12f);
        TextView room = v.findViewById(R.id.capture_title);
        com.fadcam.ui.WordFit.hideWhenCut(room, null);   // no room for the name: left out, not one letter of it
        info = new CaptureInfo(v.findViewById(R.id.capture_info), this::openSettings);
        whenSlot = v.findViewById(R.id.capture_when);
        when = new CaptureWhen(v.findViewById(R.id.capture_when));
        voiceSlot.setClickable(true);   // the voice recorder's empty space is not the camera picture's

        TextView back = v.findViewById(R.id.capture_back);
        SheetKit.label(back, getString(R.string.library_back));
        back.setOnClickListener(b -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).switchFragment(MainActivity.TAB_LOBBY, true);
            }
        });

        record.setOnClickListener(b -> onRecordTapped());
        pause.setOnClickListener(b -> onPauseTapped());
        torch.setOnClickListener(b -> {
            if (mode == Mode.SCREEN) screen.mute(requireContext(), !screen.muted(requireContext()));
            else camera.torch(requireContext());
            full.poke();
        });
        flip.setOnClickListener(b -> {
            full.poke();
            if (dualChosen()) {
                small.onSwap();
                return;
            }
            camera.flip(requireContext());
            ranges();
        });
        photo.setOnClickListener(b -> takePhoto());
        turn.setOnClickListener(b -> {
            full.poke();
            if (anyLive()) return;
            FilmWay.turn(prefs);
            pictureAgain();
        });
        eye.setOnClickListener(b -> toggleEye());
        View touch = v.findViewById(R.id.capture_touch);
        CapturePicture fingers = new CapturePicture(c, this);
        touch.setOnTouchListener((t, e) -> {
            if (!bothBox.between(e)) return fingers.onTouch(t, e);
            if (e.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) {
                MotionEvent no = MotionEvent.obtain(e);
                no.setAction(MotionEvent.ACTION_CANCEL);
                fingers.onTouch(t, no);
                no.recycle();
            }
            return true;
        });
        bothBox = new BothBox(c, small);
        picture.setMotionEventSplittingEnabled(false);      // a pinch begun on the small picture is all its own
        picture.addView(bothBox, picture.indexOfChild(touch) + 1);

        texture.setSurfaceTextureListener(surfaces);
        prompter = new Prompter(this, v);
        full = new CaptureFull(this, v, camera, this::leaveFull);
        joybot = CameraJoybot.replace(v.findViewById(R.id.capture_sleep_spot));
        if (joybot != null) joybot.show(false, false);

        ranges();

        root.addOnLayoutChangeListener((view, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != lastW || b - t != lastH) {
                lastW = r - l;
                lastH = b - t;
                view.post(this::arrange);
            }
        });
        applyMode(false);
        if (wasFull || state != null && state.getBoolean(STATE_FULL, false)) v.post(() -> goFull(true));   // turned, or a fold opened
        wasFull = false;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(STATE_FULL, isFull());
    }

    // ── looks ────────────────────────────────────────────────────────────

    private void dress(@NonNull Context c) {
        GradientDrawable card = new GradientDrawable();
        card.setColor(ContextCompat.getColor(c, R.color.s_panel));
        card.setCornerRadius(dp(14));
        picture.setBackground(card);
        picture.setClipToOutline(true);

        recLine.setBackground(round(ContextCompat.getColor(c, R.color.s_live), dp(2)));
        timePill.setBackground(round(0x8C111114, dp(99)));
        eye.setBackground(oval(0x8C111114));
        turn.setBackground(oval(0x8C111114));
        turn.setClickable(true);
        turn.setFocusable(true);
        SheetKit.press(turn);
        SheetKit.label(turn, getString(R.string.capture_ui_turn));
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(dp(2), ContextCompat.getColor(c, R.color.s_ink));
        focusRing.setBackground(ring);
        for (TextView b : new TextView[]{torch, flip, pause, photo}) {
            b.setClickable(true);
            b.setFocusable(true);
            SheetKit.press(b);
        }
        paintRow();
        SheetKit.label(torch, getString(R.string.capture_ui_torch));
        SheetKit.label(flip, getString(R.string.capture_ui_flip));
        SheetKit.label(pause, getString(R.string.capture_ui_pause));
        SheetKit.label(photo, getString(R.string.capture_ui_photo));
        eye.setClickable(true);
        eye.setFocusable(true);
    }

    private void buildModes(@NonNull Context c) {
        modes.setBackground(round(Studio.RAISED, dp(99)));
        int[] names = {R.string.capture_mode_camera, R.string.capture_mode_screen, R.string.capture_mode_audio};
        int[] hints = {R.string.capture_ui_mode_camera_hint, R.string.capture_ui_mode_screen_hint,
                R.string.capture_ui_mode_audio_hint};
        modeButtons = new TextView[Mode.values().length];
        for (Mode m : Mode.values()) {
            TextView b = new TextView(c);
            b.setText(names[m.ordinal()]);
            b.setTextSize(12);
            b.setGravity(Gravity.CENTER);
            b.setMinWidth(dp(54));
            b.setPadding(dp(8), 0, dp(8), 0);
            b.setClickable(true);
            b.setFocusable(true);
            SheetKit.label(b, getString(hints[m.ordinal()]));
            b.setOnClickListener(x -> chooseMode(m));
            modes.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            modeButtons[m.ordinal()] = b;
        }
    }

    private void paintModes() {
        Context c = requireContext();
        for (Mode m : Mode.values()) {
            TextView b = modeButtons[m.ordinal()];
            boolean on = m == mode;
            b.setSelected(on);
            b.setBackground(on ? round(Studio.ARMED, dp(99)) : null);
            b.setTextColor(on ? ContextCompat.getColor(c, R.color.s_on_go) : Studio.INK_DIM);
            b.setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
    }

    /**
     * A2: upright the picture sits on top with the info under it; sideways the picture left over the whole height, and
     * everything else, the top bar too, in one column right (owner, 1-1: the bars above and below squeezed the picture).
     */
    private void arrange() {
        if (root == null || content == null) return;
        int w = root.getWidth(), h = root.getHeight();
        if (w <= 0 || h <= 0) return;
        boolean sideways = w > h;
        if (!isFull()) {                               // full screen puts the column back as it found it, then asks again
            ViewGroup home = sideways && mode != Mode.AUDIO ? side : page;      // the voice recorder has no column
            if (top.getParent() != home) {
                ((ViewGroup) top.getParent()).removeView(top);
                home.addView(top, 0);
            }
            boolean narrow = home == side;             // the column has its own edges
            top.setPaddingRelative(narrow ? 0 : dp(8), 0, narrow ? 0 : dp(12), 0);
            content.setPadding(dp(12), dp(sideways ? 8 : 4), dp(12), dp(8));
        }
        content.setOrientation(sideways ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        picture.setLayoutParams(sideways
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout.LayoutParams sl;
        if (sideways) {
            // what a wide picture over the whole height leaves, as long as the buttons fit in it
            int sideW = Math.max(dp(284), Math.min(dp(400), w - dp(36) - Math.round((h - dp(16)) * 16f / 9f)));
            sl = new LinearLayout.LayoutParams(sideW, ViewGroup.LayoutParams.MATCH_PARENT);
            sl.setMarginStart(dp(12));
        } else {
            sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        side.setLayoutParams(sl);
        sideGap.setLayoutParams(sideways
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        sideRoll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                sideways ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, sideways ? 1f : 0f));
        roomForWords();
        if (full != null) full.arrange(w, h);
        row.post(this::placeRow);
    }

    /** Sideways the teleprompter's controls need the room of the three facts and the start choice, which come back with it shut. */
    private void roomForWords() {
        boolean away = root.getWidth() > root.getHeight() && prompter != null && prompter.showing();
        root.findViewById(R.id.capture_info).setVisibility(away ? View.GONE : View.VISIBLE);
        if (away) whenSlot.setVisibility(View.GONE);
    }

    /** The row's round buttons: raised grey in the room, dark glass on the picture. */
    private void paintRow() {
        for (TextView b : new TextView[]{flip, pause, photo}) b.setBackground(oval(chip()));
        torchPainted = null;                       // the next tick paints the torch
    }

    private int chip() {
        return isFull() ? CaptureFull.GLASS : Studio.RAISED;
    }

    // ── full screen (G3) ───────────────────────────────────────────────────

    public boolean isFull() {
        return full != null && full.on();
    }

    private void goFull(boolean again) {
        if (root == null || full == null || full.on() || mode != Mode.CAMERA || !shown()) return;
        hideHints.run();
        full.enter(again);
        afterFull();
    }

    /** Back to the room's own layout; true when the picture was filling the screen (Back asks this first). */
    public boolean leaveFull() {
        if (!isFull()) return false;
        full.exit();
        afterFull();
        return true;
    }

    private void afterFull() {
        paintRow();
        applyMode(false);
        arrange();
    }

    /** F2 + G3 as drawn: torch and flip 96 dp either side of the record button, photo at 162 dp; tighter if narrow. */
    private void placeRow() {
        if (row == null || !isAdded()) return;       // asked for a moment ago, and the page was closed since
        boolean down = full != null && full.rowRunsDown();
        float half = (down ? row.getHeight() : row.getWidth()) / 2f;
        if (half <= 0) return;
        float scale = Math.min(1f, (half - dp(21)) / dp(162));
        // On the full-screen picture the flip stays during a take, one place further out than Pause.
        place(photo, -dp(162) * scale, down);
        place(torch, -dp(96) * scale, down);
        place(pause, dp(96) * scale, down);
        place(flip, dp(isFull() && camera.live() ? 162 : 96) * scale, down);
    }

    private static void place(@NonNull View v, float at, boolean down) {
        v.setTranslationX(down ? 0f : at);
        v.setTranslationY(down ? at : 0f);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration c) {
        super.onConfigurationChanged(c);
        if (root != null) root.post(this::arrange);
    }

    // ── lifecycle ───────────────────────────────────────────────────────────

    private boolean shown() {
        return isResumed() && !isHidden() && root != null;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isHidden()) enter();
    }

    @Override
    public void onPause() {
        if (!isHidden()) leave();
        super.onPause();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (hidden) leaveFull();
        if (!isResumed()) return;
        if (hidden) leave();
        else enter();
    }

    /** Joybot, in a chat beside this screen, may have changed something here. */
    @Override
    public void afterJoybot() {
        if (!isResumed() || isHidden() || root == null) return;
        chosenElsewhere();
        ranges();
        applyMode(false);
        if (prompter != null) prompter.again();
    }

    /** The mode Joybot left it in (the voice recorder he started). */
    private void chosenElsewhere() {
        Mode kept = Mode.fromKey(prefs.sharedPreferences.getString(PREF_MODE, null));
        boolean toIt = kept == Mode.SCREEN && screen.live() || kept == Mode.CAMERA && camera.live();     // to the take that runs: always
        if (kept == mode || !toIt && !CaptureRule.canSwitchMode(anyLive())) return;
        if (mode == Mode.AUDIO && voice != null) voice.onHidden();
        mode = kept;
    }

    /** DOC-1v: the document asked to be filmed, until Capture shows it: it comes up in Camera mode, not the one last used. */
    @Nullable private static String filming;

    /** "Film this" on a document: the Capture screen, its teleprompter open on {@code rel}. */
    public static void film(@NonNull android.app.Activity a, @NonNull String rel) {
        Prompter.ready(a, rel);
        filming = rel;
        if (a instanceof com.fadcam.MainActivity) {
            ((com.fadcam.MainActivity) a).openCaptureFromOverlay();
            return;
        }
        a.startActivity(new android.content.Intent(a, com.fadcam.MainActivity.class)
                .putExtra("navigate_to_tab", 0)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP));
    }

    /** Still waiting to be filmed while this page never went away (it lay under the Library): come in again. */
    public void filmAsked() {
        if (!isResumed() || isHidden() || prompter == null) return;
        if (filming == null) {                                         // only its mode may be another: the pill opened the take that runs
            Mode was = mode;
            chosenElsewhere();
            if (mode == was) return;
            ranges();
            applyMode(false);
            return;
        }
        String rel = filming;
        leave();                                                       // keeps the place in the script that was showing
        prompter.forget();
        Prompter.ready(requireContext(), rel);
        enter();
    }

    /** What was picked on the lobby's "what Capture can do" page, until this screen shows it. */
    @Nullable private static String picked;

    /** That page sends the person here: the voice recorder or the camera, and the first time with the picked thing open. */
    public static void come(@NonNull Context c, @NonNull com.fadcam.ui.lobby.comic.CaptureFirst.Way way, boolean first) {
        Mode m = way == com.fadcam.ui.lobby.comic.CaptureFirst.Way.VOICE ? Mode.AUDIO
                : way == com.fadcam.ui.lobby.comic.CaptureFirst.Way.SCREEN ? Mode.SCREEN : Mode.CAMERA;
        com.fadcam.SharedPreferencesManager.getInstance(c).sharedPreferences.edit().putString(PREF_MODE, m.key).apply();
        picked = first ? way.key : null;
    }

    /** The picked way to film and only that: what another one left on (the words, the second camera, waiting) goes off. */
    private void openPicked() {
        com.fadcam.ui.lobby.comic.CaptureFirst.Way way = com.fadcam.ui.lobby.comic.CaptureFirst.Way.of(picked);
        picked = null;
        Context c = getContext();
        if (way == null || c == null || mode != Mode.CAMERA || !isResumed() || isHidden() || anyLive()) return;
        boolean waits = way == com.fadcam.ui.lobby.comic.CaptureFirst.Way.WAITS;
        boolean both = way == com.fadcam.ui.lobby.comic.CaptureFirst.Way.BOTH && new DualCameraCapability(c).isSupported();
        if (both && !dualChosen()) {
            pickBoth();
        } else if (!both) {
            // somebody who reads aloud looks into the front camera; the words would stand on the wrong side of the other one
            CameraType want = way == com.fadcam.ui.lobby.comic.CaptureFirst.Way.WORDS && c.getPackageManager()
                    .hasSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_FRONT) ? CameraType.FRONT : CameraType.BACK;
            if (prefs.getCameraSelection() != want) {
                CaptureCamera.choose(c, want);
                pictureAgain();
                chosen();
            }
        }
        when.choose(waits ? CaptureTrigger.MOTION : CaptureTrigger.ALWAYS);
        if (waits) when.open(true);                        // what it waits for stands there to be seen, and changed
        if (prompter != null) prompter.setOpen(way == com.fadcam.ui.lobby.comic.CaptureFirst.Way.WORDS);
    }

    private void enter() {
        Context c = requireContext();
        camera.catchUp(c);                                 // before the mode is chosen: a running take holds on to it
        screen.catchUp(c);
        if (filming != null) {
            filming = null;
            if (mode != Mode.CAMERA && CaptureRule.canSwitchMode(anyLive())) {
                if (mode == Mode.AUDIO && voice != null) voice.onHidden();
                mode = Mode.CAMERA;
                prefs.sharedPreferences.edit().putString(PREF_MODE, mode.key).apply();
            }
        }
        chosenElsewhere();
        ranges();
        camera.register(c);
        screen.register(c);
        hintShownThisVisit = false;
        camera.query(c);
        screen.query(c);
        when.paint();
        applyMode(false);
        if (prompter != null) prompter.onEnter();
        if (picked != null) main.postDelayed(this::openPicked, 450);   // once the picture is there
        if (hold == null) hold = new com.fadcam.opengl.PhoneHold(c);      // asked here too: the picture may be hidden
        else hold.enable();
        main.removeCallbacks(ticker);
        main.post(ticker);
    }

    private void leave() {
        Context c = getContext();
        if (hold != null) hold.disable();
        main.removeCallbacks(ticker);
        main.removeCallbacks(previewAgain);
        main.removeCallbacks(hideHints);
        if (voice != null && mode == Mode.AUDIO) voice.onHidden();
        if (prompter != null) prompter.onLeave();
        if (c == null) return;
        // Leaving lets the idle preview go.
        if (!camera.live() && (camera.previewOnly || previewAsked || camera.closingFor(c, PREVIEW_AFTER_TAKE_MS))) {
            camera.stopPreview(c);
            previewAsked = false;
            CaptureCamera.torchOn = false;           // the light goes out with it
        }
        camera.unregister(c);
        screen.unregister(c);
    }

    @Override
    public void onDestroyView() {
        main.removeCallbacksAndMessages(null);
        if (full != null) {
            wasFull = full.on();
            full.exit();
            full = null;
        }
        if (prompter != null) {
            prompter.release();
            prompter = null;
        }
        if (voice != null) {
            voice.release();
            voice = null;
        }
        if (surface != null) {
            surface.release();
            surface = null;
        }
        root = null;
        super.onDestroyView();
    }

    @Override
    public void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    // ── modes ──────────────────────────────────────────────────────────────

    private boolean anyLive() {
        return camera.live() || screen.live();
    }

    private void chooseMode(@NonNull Mode m) {
        if (m == mode) return;
        if (!CaptureRule.canSwitchMode(anyLive())) {
            JoyToast.makeText(requireContext(), R.string.capture_ui_mode_busy, Toast.LENGTH_SHORT).show();
            return;
        }
        Mode was = mode;
        mode = m;
        prefs.sharedPreferences.edit().putString(PREF_MODE, m.key).apply();
        if (was == Mode.AUDIO && voice != null) voice.onHidden();
        applyMode(true);
    }

    /** Show what this mode needs: the camera picture, the screen note or the voice recorder; the camera's controls. */
    private void applyMode(boolean animate) {
        if (root == null) return;
        paintModes();
        boolean cam = mode == Mode.CAMERA, scr = mode == Mode.SCREEN, aud = mode == Mode.AUDIO;
        screenNote.setVisibility(scr ? View.VISIBLE : View.GONE);
        voiceSlot.setVisibility(aud ? View.VISIBLE : View.GONE);
        side.setVisibility(aud ? View.GONE : View.VISIBLE);
        if (!isFull() && (top.getParent() == page) != (aud || root.getWidth() <= root.getHeight())) arrange();
        eye.setVisibility(cam ? View.VISIBLE : View.GONE);
        torch.setVisibility(cam ? View.VISIBLE : View.GONE);
        photo.setVisibility(cam ? View.VISIBLE : View.GONE);
        if (!cam) {
            hint.setVisibility(View.GONE);
            fullHint.setVisibility(View.GONE);
        }
        if (aud) {
            if (voice == null) {
                voice = new VoicePane(requireContext());
                voiceSlot.addView(voice, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
            }
            if (shown()) voice.onShown();
        }
        if (isFull()) full.keep();
        if (prompter != null) prompter.onMode(mode, shown());
        paintEye(animate);
        syncPreview();
        tick();
        if (cam && shown() && !isFull()) maybeHint();
    }

    // ── preview (H3) ──────────────────────────────────────────────────────────

    private boolean previewOn() {
        return Boolean.TRUE.equals(prefs.isPreviewEnabled());
    }

    private boolean dualChosen() {
        CameraType t = prefs.getCameraSelection();
        return t != null && t.isDual();
    }

    private boolean cameraAllowed(@NonNull Context c) {
        return ContextCompat.checkSelfPermission(c, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * The recorder draws into this room's picture. A page over it takes the idle picture, never a take's: come back from
     * the home screen or turned while the page is open, the take must still get the new place to draw in.
     */
    private boolean drawsHere() {
        return camera.live() || camera.previewOnly && !FilmLook.open();
    }

    /** The camera page has the camera; ask for it back once it closes. */
    private boolean yielded;

    /** Keep the idle preview running exactly when it should be: shown, camera mode, picture on, between takes. */
    private void syncPreview() {
        Context c = getContext();
        if (c == null || root == null) return;
        if (cameraAsk_ != null) cameraAsk_.setVisibility(
                mode == Mode.CAMERA && !camera.live() && !cameraAllowed(c) ? View.VISIBLE : View.GONE);
        if (camera.live()) return;                 // a take owns the camera; the surface follows it instead
        yielded = FilmLook.open();
        if (yielded) {                             // the camera page over this one shows the picture now
            previewAsked = false;
            main.removeCallbacks(previewAgain);
            return;
        }
        boolean want = shown() && mode == Mode.CAMERA && previewOn() && cameraAllowed(c);
        if (want && camera.closing(c)) {           // it says when it is done; looked at too, for one that goes without a word
            previewAsked = false;
            main.removeCallbacks(previewAgain);
            main.postDelayed(previewAgain, PREVIEW_AFTER_TAKE_MS);
            return;
        }
        if (want) {
            long now = SystemClock.elapsedRealtime();
            // An unanswered ask is repeated after a while (a start deferred for a surface may never answer);
            // never faster, so a camera that keeps failing is not hammered.
            if (previewAsked && now - previewAskedAt > PREVIEW_RETRY_MS) previewAsked = false;
            if (!camera.previewOnly && !previewAsked && now - previewAskedAt > PREVIEW_MIN_GAP_MS
                    && surface != null && surface.isValid()) {
                camera.startPreview(c, surface, surfaceW, surfaceH);
                FLog.i(TAG, "idle preview asked (" + surfaceW + "x" + surfaceH + ")");
                previewAsked = true;
                previewAskedAt = now;
            }
            // Nothing else may ever call back (a start held by the gap, a surface not ready yet, a start the
            // recorder dropped): look again until the picture runs. On the Note 9 the camera opened and closed
            // once and the picture stayed an empty box (phone queue 275).
            if (!camera.previewOnly) {
                long wait = previewAsked ? PREVIEW_RETRY_MS - (now - previewAskedAt)
                        : PREVIEW_MIN_GAP_MS - (now - previewAskedAt);
                main.removeCallbacks(previewAgain);
                main.postDelayed(previewAgain, Math.max(250L, wait + 50L));
            }
        } else {
            main.removeCallbacks(previewAgain);
            if (camera.previewOnly || previewAsked) {
                camera.stopPreview(c);
                FLog.i(TAG, "idle preview stopped (shown " + shown() + ", camera mode " + (mode == Mode.CAMERA)
                        + ", eye " + previewOn() + ")");
                previewAsked = false;
            }
        }
    }

    private void toggleEye() {
        boolean on = !previewOn();
        prefs.setPreviewEnabled(on);
        Context c = requireContext();
        if (camera.live()) camera.surface(c, on ? surface : null, surfaceW, surfaceH, false);
        paintEye(true);
        syncPreview();
        if (full != null) full.poke();
    }

    private void paintEye(boolean animate) {
        boolean on = previewOn();
        eye.setText(on ? "visibility" : "visibility_off");
        SheetKit.label(eye, getString(on ? R.string.capture_ui_eye_hide : R.string.capture_ui_eye_show));
        boolean asleep = mode == Mode.CAMERA && !on;
        if (asleep) {
            main.removeCallbacks(hideSleep);
            sleep.setVisibility(View.VISIBLE);
            if (joybot != null) joybot.show(false, animate);
        } else if (sleep.getVisibility() == View.VISIBLE) {
            if (joybot != null && animate) {
                joybot.show(true, true);                 // he wakes with a start, then the picture opens over him
                main.postDelayed(hideSleep, CameraJoybot.WAKE_MS);
            } else {
                sleep.setVisibility(View.GONE);
            }
        }
    }

    private final Runnable hideSleep = () -> {
        if (sleep != null) sleep.setVisibility(View.GONE);
    };

    private final TextureView.SurfaceTextureListener surfaces = new TextureView.SurfaceTextureListener() {
        @Override public void onSurfaceTextureAvailable(@NonNull SurfaceTexture st, int w, int h) {
            if (surface != null) surface.release();
            surface = new Surface(st);
            surfaceW = w;
            surfaceH = h;
            Context c = getContext();
            if (c == null) return;
            if (drawsHere() && previewOn()) {
                camera.surface(c, surface, w, h, false);
            }
            syncPreview();
        }

        @Override public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture st, int w, int h) {
            surfaceW = w;
            surfaceH = h;
            Context c = getContext();
            if (c != null && drawsHere() && previewOn()) {
                camera.surface(c, surface, w, h, false);
            }
        }

        @Override public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture st) {
            Context c = getContext();
            if (c != null && drawsHere()) {
                camera.surface(c, null, -1, -1, false);
            }
            if (surface != null) {
                surface.release();
                surface = null;
            }
            return true;
        }

        @Override public void onSurfaceTextureUpdated(@NonNull SurfaceTexture st) {}
    };

    // ── the record row (F2, G3) ───────────────────────────────────────────────

    private void onRecordTapped() {
        Context c = requireContext();
        if (full != null) full.poke();
        if (mode == Mode.SCREEN) {
            if (screen.live()) screen.stop(c);
            else if (prompter == null || !prompter.guardScreenRecord(() -> screen.start(requireContext(), consent))) {
                screen.start(c, consent);                              // DOC-1g H2: with the words showing, the card asks first
            }
            return;
        }
        if (mode != Mode.CAMERA) return;
        if (camera.live()) {
            camera.stop(c);
            return;
        }
        if (getActivity() instanceof MainActivity && !((MainActivity) getActivity()).captureReady()) {
            ((MainActivity) getActivity()).askForCapture(this::onRecordTapped);
            return;
        }
        triggeredTake = !dualChosen() && when.chosen() != CaptureTrigger.ALWAYS;   // D2 applies when the take starts
        previewAsked = false;
        camera.start(c, previewOn() ? surface : null);
        tick();
    }

    private void onPauseTapped() {
        Context c = requireContext();
        if (full != null) full.poke();
        if (mode == Mode.SCREEN) {
            if (screen.paused()) screen.resume(c);
            else if (screen.live()) screen.pause(c);
            return;
        }
        if (camera.paused()) camera.resume(c, previewOn() ? surface : null);
        else if (camera.state == RecordingState.IN_PROGRESS) camera.pause(c);
    }

    private void takePhoto() {
        Context c = requireContext();
        if (full != null) full.poke();
        if (camera.photoFromRecorder(c)) return;
        try {
            Intent i = new Intent(c, com.fadcam.PhotoCaptureActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(i);
        } catch (Exception e) {
            JoyToast.error(c, R.string.photo_capture_failed, Toast.LENGTH_SHORT).show();
        }
    }

    // ── the picture's touch (E3, G3) ─────────────────────────────────────────

    @Override
    public void onFocusAt(float x, float y, int width, int height) {
        if (isFull() && full.tap(x, y, width, height)) return;
        if (mode != Mode.CAMERA || !previewOn() || width <= 0 || height <= 0) return;
        com.fadcam.FLog.i("CapturePicture", "focus at " + Math.round(x) + "," + Math.round(y));   // the prompter check reads it
        camera.focus(requireContext(), x / width, y / height);
        focusRing.setX(picture.getPaddingLeft() + x - focusRing.getWidth() / 2f);
        focusRing.setY(picture.getPaddingTop() + y - focusRing.getHeight() / 2f);
        focusRing.animate().cancel();
        focusRing.setAlpha(1f);
        focusRing.setScaleX(1.25f);
        focusRing.setScaleY(1.25f);
        focusRing.animate().scaleX(1f).scaleY(1f).setDuration(180)
                .withEndAction(() -> focusRing.animate().alpha(0f).setStartDelay(600).setDuration(250))
                .start();
    }

    @Override
    public void onPinch(float scale, boolean begin) {
        if (mode != Mode.CAMERA || !previewOn()) return;
        if (dualChosen() && !CaptureCamera.canZoomBoth()) return;
        if (begin) zoomStart = prefs.getSpecificZoomRatio(CaptureCamera.big(requireContext()));
        camera.zoom(requireContext(), CaptureRule.zoom(zoomStart, scale, zoomRange[0], zoomRange[1]));
        if (full != null) full.poke();
    }

    @Override
    public void onSlide(float dy, int height, boolean begin) {
        if (mode != Mode.CAMERA || !previewOn()) return;
        if (begin) evStart = prefs.getSavedExposureCompensation();
        int ev = CaptureRule.exposure(evStart, dy, height, evRange[0], evRange[1]);
        if (ev != prefs.getSavedExposureCompensation()) camera.exposure(requireContext(), ev);
        if (full != null) full.poke();
    }

    @Override
    public void onDoubleTap() {
        if (!leaveFull() && previewOn()) goFull(false);
    }

    /**
     * Holding the full-screen picture hides it and holding again brings it back, during a take too. Else a hold on the
     * compass, meter or level that stands on the picture opens their page, during a take too: it leaves the camera be.
     */
    @Override
    public boolean onHold(float x, float y, int width, int height) {
        if (isFull()) {
            toggleEye();
            return false;
        }
        Context c = getContext();
        if (camera.state == RecordingState.STARTING) return false;      // it is just being given the camera
        if (c == null || getActivity() == null || mode != Mode.CAMERA || !previewOn() || !com.fadcam.gadgets.GadgetPrefs.anyOn(c)) return false;
        FilmChoices film = new FilmChoices(c);
        int screen = requireActivity().getWindowManager().getDefaultDisplay().getRotation() * 90;
        int[] shape = film.seen(screen);
        if (!cc.joycreator.over.OverRule.on(x, y, width, height, shape[0], shape[1], film.turned(screen))) return false;
        OverlayNavUtil.show(getActivity(), new cc.joycreator.over.OverPicturePage(), "OverPicturePage");
        return true;
    }

    private void maybeHint() {
        if (hintShownThisVisit || !previewOn()) return;
        int shown = prefs.sharedPreferences.getInt(PREF_HINTS, 0);
        if (!CaptureRule.showHint(shown)) return;
        hintShownThisVisit = true;
        prefs.sharedPreferences.edit().putInt(PREF_HINTS, shown + 1).apply();
        hint.setVisibility(View.VISIBLE);
        fullHint.setVisibility(View.VISIBLE);
        main.removeCallbacks(hideHints);
        main.postDelayed(hideHints, HINT_MS);
    }

    // ── lenses ─────────────────────────────────────────────────────────────

    /** A lens picked on the row: save it and reopen the idle preview on it (between takes only), through {@link Lenses}. */
    private void pickLens(@NonNull String id) {
        Context c = getContext();
        if (c == null || camera.live()) { FLog.i(TAG, "lens pick " + id + " ignored: " + (c == null ? "no context" : "a take is live")); return; }
        java.util.List<LensRule.Lens> row = lensRow.lenses();
        int at = LensRule.indexOf(row, id);
        if (at < 0) { FLog.i(TAG, "lens pick " + id + " ignored: not in the row " + row); return; }
        if (dualChosen()) {                              // from two back to one: the one that was picked
            CaptureCamera.choose(c, CameraType.BACK);
            Lenses.switchTo(c, row.get(at), false, false);
            pictureAgain();
            chosen();
            return;
        }
        boolean restart = Lenses.switchTo(c, row.get(at), camera.previewOnly, false);
        FLog.i(TAG, "lens pick " + row.get(at) + ": preview " + camera.previewOnly + ", restart " + restart);
        onCameraChanged();
        if (restart) {
            startAgain();          // the preview was stopped to let go of the old lens: as after a take
        }
        ranges();
        tick();
    }

    /** What the big camera can do. */
    private void ranges() {
        evRange = CaptureCamera.exposureRange(requireContext());
        zoomRange = CaptureCamera.zoomRange(requireContext());
    }

    // ── two cameras at once ─────────────────────────────────────────────────

    private void pickBoth() {
        Context c = getContext();
        if (c == null || camera.live()) return;
        CameraType was = CaptureCamera.big(c);
        String lens = prefs.getSelectedBackCameraId() + prefs.getSelectedPhysicalCameraId();
        CaptureCamera.choose(c, CameraType.DUAL_PIP);
        prefs.setSelectedBackCameraId(new DualCameraCapability(c).getConcurrentBackCameraId());     // the back lens the two film with
        prefs.setSelectedPhysicalCameraId(null);
        // The camera on screen may not be the one that is big in the film.
        if (CaptureCamera.big(c) != was || !lens.equals(prefs.getSelectedBackCameraId() + prefs.getSelectedPhysicalCameraId())) {
            pictureAgain();
        }
        int told = prefs.sharedPreferences.getInt(PREF_BOTH_HINTS, 0);
        if (CaptureRule.showHint(told)) {
            prefs.sharedPreferences.edit().putInt(PREF_BOTH_HINTS, told + 1).apply();
            JoyToast.makeText(c, R.string.capture_both_how, Toast.LENGTH_LONG).show();
        }
        chosen();
    }

    /** Another camera has the big picture: let the recorder put the old one down, then start again on the new one. */
    private void pictureAgain() {
        if (!camera.previewOnly && !previewAsked) return;
        camera.stopPreview(requireContext());
        startAgain();
    }

    private void startAgain() {
        // syncPreview also answers the recorder's "preview stopped"; these are the backstops past its minimum gap.
        previewAsked = false;
        main.removeCallbacks(previewAgain);
        main.postDelayed(previewAgain, PREVIEW_AFTER_TAKE_MS);
        main.postDelayed(previewAgain, PREVIEW_MIN_GAP_MS + PREVIEW_AFTER_TAKE_MS);
    }

    private void chosen() {
        if (full != null) full.poke();
        ranges();
        applyMode(false);
    }

    private final BothBox.Host small = new BothBox.Host() {
        @Override public void onSwap() {
            Context c = getContext();
            if (c == null || camera.state == RecordingState.STARTING) return;
            camera.swap(c);
            if (!camera.live()) pictureAgain();
            chosen();
        }

        @Override public void onPlaced() {
            if (getContext() != null) camera.placed(getContext());
            if (full != null) full.poke();
        }

        @Override public void onMore() {
            if (getActivity() == null) return;
            leaveFull();
            OverlayNavUtil.show(getActivity(), CameraPageFragment.both(), "CameraPageFragment");
        }
    };

    /** The settings of what is filmed here, over this page; they show the picture themselves meanwhile. */
    private void openSettings() {
        if (getActivity() == null) return;
        leaveFull();
        Fragment p = mode == Mode.SCREEN ? new com.fadcam.ui.livepage.ScreenPageFragment() : new CameraPageFragment();
        OverlayNavUtil.show(getActivity(), p, p.getClass().getSimpleName());
    }

    /** The small camera's box is there while two are chosen and the picture shows. */
    private void paintBoth() {
        boolean take = camera.live() && camera.both;
        if (mode != Mode.CAMERA || !previewOn() || !(take || !camera.live() && dualChosen())) {
            bothBox.hide();
            return;
        }
        boolean filming = take && camera.state != RecordingState.STARTING;
        if (!filming) bothWide = picture.getWidth() > picture.getHeight();
        bothBox.show(filming, bothWide);
    }

    // ── the recorder answered ──────────────────────────────────────────────────

    @Override
    public void onCameraChanged() {
        if (root == null) return;
        boolean live = camera.live();
        if (live && !wasLive && camera.state != RecordingState.STARTING && !triggeredTake) {
            // Joined a take that started elsewhere (a shortcut, the notification): judge D2 by today's choice.
            triggeredTake = !camera.both && when.chosen() != CaptureTrigger.ALWAYS;
        }
        // The recorder of two begins without the screen; it is handed over once it draws.
        boolean bothFilm = live && camera.both && camera.state != RecordingState.STARTING;
        if (bothFilm && !bothSeen && previewOn() && surface != null && getContext() != null) {
            camera.surface(getContext(), surface, surfaceW, surfaceH, false);
        }
        bothSeen = bothFilm;
        if (camera.previewOnly || live) previewAsked = false;   // answered, or a take has the camera
        if (wasLive && !live) {
            triggeredTake = false;
            previewAsked = false;
            main.removeCallbacks(previewAgain);
            main.postDelayed(previewAgain, PREVIEW_AFTER_TAKE_MS);   // let the recorder let go of the camera first
        } else {
            syncPreview();
        }
        wasLive = live;
        tick();
    }

    // ── the clock (C2, D2, F2, I3) ────────────────────────────────────────────

    private void tick() {
        Context c = getContext();
        if (c == null || root == null) return;
        if (yielded && !FilmLook.open()) {
            syncPreview();
            paintBoth();                           // its choices may have moved the small picture
        }
        long now = SystemClock.elapsedRealtime();
        long since = now - camera.startAskedAt;
        boolean check = camera.live() && now - aliveCheckedAt > CaptureRule.ALIVE_CHECK_MS;
        if (check) aliveCheckedAt = now;
        if (check && CaptureRule.askRecorder(true, camera.startedAt > 0L, camera.recorderRunning(c), since)) {
            boolean began = camera.startedAt > 0L;
            camera.startAskedAt = now;
            camera.query(c);
            if (!camera.live()) {
                JoyToast.warn(c, began ? R.string.capture_ui_take_ended : R.string.capture_ui_take_never_began,
                        Toast.LENGTH_LONG).show();
            }
        }
        boolean scr = mode == Mode.SCREEN;
        boolean live = scr ? screen.live() : camera.live();
        boolean paused = scr ? screen.paused() : camera.paused();
        long elapsed = scr
                ? CaptureRule.elapsedMs(paused, now, screen.startedAt, screen.pauseStartedAt, screen.pausedTotal)
                : CaptureRule.elapsedMs(paused, now, camera.startedAt, camera.pauseStartedAt, camera.pausedTotal);

        // The three facts.
        long bps;
        String what;
        if (scr) {
            bps = prefs.getScreenRecordingBitrate();
            what = getString(R.string.capture_ui_screen_short);
        } else {
            bps = (long) prefs.getCurrentBitrate() + prefs.getAudioBitrate();
            what = cameraFact();
        }
        measureSpace(c);
        long avail = availableBytes;
        String left = avail < 0 ? "—" : getString(R.string.capture_ui_left,
                CaptureRule.leftLabel(CaptureRule.secondsLeft(CaptureRule.bytesLeft(avail, elapsed, bps, live), bps)));
        info.show(what, left, CaptureRule.elapsedLabel(elapsed), live, live && paused);
        if (prompter != null) prompter.onTake(live);                 // DOC-1g: a take that begins rolls the words

        // The record row.
        record.setRecording(live);
        record.setPaused(paused);
        boolean cam = mode == Mode.CAMERA;
        pause.setVisibility(live && mode != Mode.AUDIO ? View.VISIBLE : View.GONE);
        pause.setText(paused ? "play_arrow" : "pause");
        SheetKit.label(pause, getString(paused ? R.string.capture_ui_resume : R.string.capture_ui_pause));
        flip.setVisibility(cam && (!live || isFull()) ? View.VISIBLE : View.GONE);
        if (isFull()) {
            placeRow();
            full.paint();
        }
        // The lens row: camera mode with a choice of lenses; greyed during a take (no live lens change).
        java.util.List<LensRule.Lens> lenses = lensRow.lenses();
        boolean lensesShown = cam && LensRule.worthShowing(lenses);
        lensRow.setVisibility(lensesShown ? View.VISIBLE : View.GONE);
        if (lensesShown) {
            lensRow.setEnabled(!live);
            lensRow.setActive(dualChosen() ? LensRow.BOTH : Lenses.activeId(c, lenses));      // a physical sub-camera lights its own icon
        }
        boolean sound = scr && live && screen.hears(c);
        torch.setVisibility(cam || sound ? View.VISIBLE : View.GONE);
        boolean lit = scr ? screen.muted(c) : CaptureCamera.torchOn;
        String shows = scr ? lit ? "mic_off" : "mic" : lit ? "flashlight_on" : "flashlight_off";
        if (!shows.equals(torchPainted)) {        // ON: solid cyan, the icon cut out
            torchPainted = shows;
            torch.setBackground(oval(lit ? Studio.ARMED : chip()));
            torch.setTextColor(ContextCompat.getColor(c, lit ? R.color.s_on_go : R.color.s_ink));
            torch.setText(shows);
            SheetKit.label(torch, getString(!scr ? R.string.capture_ui_torch : lit ? R.string.capture_ui_unmute : R.string.capture_ui_mute));
        }

        paintBoth();

        // D2 and I3.
        whenSlot.setVisibility(cam && !dualChosen() ? View.VISIBLE : View.GONE);   // two at once record straight away
        roomForWords();
        boolean turns = cam && !live && !anyLive() && previewOn();
        turn.setVisibility(turns ? View.VISIBLE : View.GONE);
        if (cam && !anyLive() && !camera.closingFor(c, 0) && FilmWay.sync(c, prefs)) pictureAgain();      // as the phone is held
        when.setTake(camera.live(), CaptureRule.waiting(triggeredTake, camera.live(), camera.paused()));
        saving.setVisibility(cam && previewOn() && camera.closingFor(c, SAVING_AFTER_MS) ? View.VISIBLE : View.GONE);
        boolean marks = live && mode != Mode.AUDIO;
        recLine.setVisibility(marks ? View.VISIBLE : View.GONE);
        timePill.setVisibility(marks ? View.VISIBLE : View.GONE);
        if (marks) {                                              // paused says so by its sign too, not by colour alone
            timePill.setText((paused ? "❚❚ " : "● ") + CaptureRule.clock(elapsed));
            timePill.setTextColor(ContextCompat.getColor(c, paused ? R.color.s_careful : R.color.s_live));
        }
    }

    @NonNull
    private String cameraFact() {
        CameraType t = prefs.getCameraSelection();
        String name = getString(t == null ? R.string.capture_ui_back_short
                : t.isDual() ? R.string.capture_ui_dual_short
                : t == CameraType.FRONT ? R.string.capture_ui_front_short : R.string.capture_ui_back_short);
        Size res = CameraSizes.film(requireContext(), prefs, CameraSizes.id(requireContext(), prefs, CaptureCamera.big(requireContext())));
        Integer fps = prefs.getSpecificVideoFrameRate(CaptureCamera.big(requireContext()));
        String q = res != null ? CaptureRule.quality(res.getWidth(), res.getHeight()) : "";
        return getString(R.string.capture_ui_camera_fact, name, q, fps != null ? fps : 30);
    }

    /** Free space from the shared cache; worked out off the main thread when the cache has gone stale. */
    private void measureSpace(@NonNull Context c) {
        StorageInfoCache.StorageInfo s = StorageInfoCache.getCachedStorageInfo();
        if (s != null) {
            availableBytes = s.availableBytes;
            return;
        }
        if (measuring) return;
        measuring = true;
        final Context app = c.getApplicationContext();
        try {
            io.execute(() -> {
                try {
                    StorageInfoCache.StorageInfo fresh =
                            StorageInfoCache.calculateAndCacheStorageInfo(app, SharedPreferencesManager.getInstance(app));
                    if (fresh != null) availableBytes = fresh.availableBytes;
                } catch (Exception ignored) {
                } finally {
                    measuring = false;
                }
            });
        } catch (Exception e) {
            measuring = false;
        }
    }

    // ── small helpers ─────────────────────────────────────────────────────────

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @NonNull
    private static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    @NonNull
    private static GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }
}
