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
import android.widget.ImageView;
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
    private LinearLayout statusBox, sounds;
    private View statusGap;
    private TextView veil;
    private CaptureWall wall;
    /** The same wall where the phone's own bars stand. */
    @Nullable private android.graphics.drawable.Drawable wallRound;
    /** What colour the phone's bars had when this page took them over: they get it back. */
    @Nullable private int[] barsWere;
    private final CaptureLast lasts = new CaptureLast();
    /** A film closed sooner than this says nothing: the words would only flicker. */
    private static final long SAVING_AFTER_MS = 500;
    private View saving, cameraAsk_, sleep, screenNote, recLine, focusRing, sideGap, sideRoll, top, row, whenSlot;
    private TextureView texture;
    private TextView hint, fullHint, timePill, status;
    private ImageView eye, torch, flip, pause, photo, turn, last, face, hover;
    private TextView[] modeButtons, soundWords;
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

    /** The face over the screen needs the camera; the floating button and the face need to stand over other apps. */
    private final ActivityResultLauncher<String> faceAsk = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> { if (granted) toggleFace(); });
    private final ActivityResultLauncher<Intent> faceOver = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (getContext() != null && com.fadcam.fadrec.ui.OverlayLauncher.canDraw(getContext())) toggleFace();
            });
    private final ActivityResultLauncher<Intent> hoverOver = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                if (getContext() != null) com.fadcam.fadrec.ui.OverlayLauncher.onPermissionResult(getContext());
                soon();
            });
    /** A voice says by itself that it is recorded; without an answer nothing is changed. */
    @Nullable private String soundAsked;
    private final ActivityResultLauncher<String> soundAsk = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted && soundAsked != null) prefs.setScreenRecordingAudioSource(soundAsked);
                soundAsked = null;
                tick();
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
        // turned, or with other bars round it: the wall reaches as far as there is room now
        v.addOnLayoutChangeListener((x, l, t, r, bo, ol, ot, or, ob) -> { if (root == x && shown()) x.post(() -> { if (root == x && shown()) edges(true); }); });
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
        statusBox = v.findViewById(R.id.capture_status_box);
        statusGap = v.findViewById(R.id.capture_status_gap);
        status = v.findViewById(R.id.capture_status);
        sounds = v.findViewById(R.id.capture_sounds);
        last = v.findViewById(R.id.capture_last);
        face = v.findViewById(R.id.capture_face);
        hover = v.findViewById(R.id.capture_hover);
        lensRow.setWords(true);
        lensRow.setLenses(LensList.read(c));
        lensRow.setOnPick(this::pickLens);
        if (new DualCameraCapability(c).isSupported()) lensRow.addBoth(this::pickBoth);

        dress(c);
        buildModes(c);
        buildSounds(c);
        CaptureJoybot.add(this, v.findViewById(R.id.capture_top));   // BOT2-d: his orb after the toggle
        info = new CaptureInfo(v.findViewById(R.id.capture_info), this::openSettings);
        whenSlot = v.findViewById(R.id.capture_when);
        when = new CaptureWhen(v.findViewById(R.id.capture_when), this::paintWhen);
        voiceSlot.setClickable(true);   // the voice recorder's empty space is not the camera picture's

        View back = v.findViewById(R.id.capture_back);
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
        last.setOnClickListener(b -> openLast());
        face.setOnClickListener(b -> toggleFace());
        hover.setOnClickListener(b -> {
            com.fadcam.fadrec.ui.OverlayLauncher.toggle(requireContext(), hoverOver);
            soon();
        });
        status.setOnClickListener(b -> when.open(!when.isOpen()));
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
        picture.addView(veil, picture.indexOfChild(screenNote) + 1);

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
        // Everything stands on one wall; it glows while something records. What covers the picture shows the wall too.
        wall = new CaptureWall(c);
        wallRound = null;
        // Painted once and kept by the graphics chip as one finished picture: the camera's picture, the pulsing button and
        // the turning reels lie over it, and each of their frames would paint its four coats anew (a film lost pictures by it).
        View back = new View(c);
        back.setBackground(wall);
        back.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        back.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        ((ViewGroup) root).addView(back, 0, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        for (View v : new View[]{sleep, saving, cameraAsk_}) v.setBackground(wall.behind(v, root));

        recLine.setBackground(round(ContextCompat.getColor(c, R.color.s_live), dp(2)));
        CaptureSigns.time(timePill, false);
        status.setTypeface(com.fadcam.ui.type.Type.display(c, com.fadcam.ui.type.Type.SEMIBOLD));
        status.setTextSize(14);
        turn.setBackground(CaptureSigns.glass(c));
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(dp(2), ContextCompat.getColor(c, R.color.s_ink));
        focusRing.setBackground(ring);
        CaptureSigns.press(turn, getString(R.string.capture_ui_turn));
        CaptureSigns.press(torch, getString(R.string.capture_ui_torch));
        CaptureSigns.press(flip, getString(R.string.capture_ui_flip));
        CaptureSigns.press(pause, getString(R.string.capture_ui_pause));
        CaptureSigns.press(photo, getString(R.string.capture_ui_photo));
        CaptureSigns.press(last, getString(R.string.capture_last));
        CaptureSigns.press(face, getString(R.string.capture_face_on));
        CaptureSigns.press(hover, getString(R.string.capture_hover_on));
        CaptureSigns.press(eye, getString(R.string.capture_ui_eye_hide));
        paintRow();

        // Paused: the picture goes dark under one word; waiting for movement or a sound: it says so on the clear picture,
        // in every shape of this page. Touches go through it.
        TextView still = new TextView(c);
        still.setId(R.id.capture_stands);
        still.setPadding(dp(24), 0, dp(24), 0);
        still.setShadowLayer(dp(8), 0, 0, 0xE6000000);
        still.setTypeface(CaptureSigns.wide(c, com.fadcam.ui.type.Type.EXTRA));
        still.setTextColor(ContextCompat.getColor(c, R.color.s_careful));
        still.setGravity(Gravity.CENTER);
        still.setVisibility(View.GONE);
        veil = still;
    }

    private void buildModes(@NonNull Context c) {
        int[] names = {R.string.capture_mode_camera, R.string.capture_mode_screen, R.string.capture_mode_audio};
        int[] hints = {R.string.capture_ui_mode_camera_hint, R.string.capture_ui_mode_screen_hint,
                R.string.capture_ui_mode_audio_hint};
        modeButtons = new TextView[Mode.values().length];
        for (Mode m : Mode.values()) {
            TextView b = new TextView(c);
            CaptureSigns.word(b, 14);
            b.setText(names[m.ordinal()]);
            CaptureSigns.press(b, getString(hints[m.ordinal()]));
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
            b.setBackground(on ? CaptureSigns.brush(c) : null);
            b.setTextColor(on ? Studio.INK : CaptureSigns.REST);
            b.setTypeface(on ? CaptureSigns.wide(c, com.fadcam.ui.type.Type.EXTRA) : com.fadcam.ui.type.Type.display(c, com.fadcam.ui.type.Type.SEMIBOLD));
        }
    }

    /** As big as they fit beside each other: the biggest text on a small phone must not push "Audio" off the page. */
    private void fitModes(int width) {
        float size = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 17, getResources().getDisplayMetrics());
        android.graphics.Paint p = new android.graphics.Paint();
        p.setTypeface(CaptureSigns.wide(requireContext(), com.fadcam.ui.type.Type.EXTRA));
        p.setTextSize(size);
        float letters = 0, air = 0;
        for (TextView b : modeButtons) {
            letters += p.measureText(b.getText().toString());
            air += b.getPaddingLeft() + b.getPaddingRight();
        }
        if (letters + air > width) size *= Math.max(0.4f, (width - air) / letters);
        for (TextView b : modeButtons) b.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
    }

    // ── what a film of the screen hears ─────────────────────────────────────────

    private static final String[] SOUNDS = {com.fadcam.Constants.AUDIO_SOURCE_MIC, com.fadcam.Constants.AUDIO_SOURCE_INTERNAL,
            com.fadcam.Constants.AUDIO_SOURCE_NONE};

    private void buildSounds(@NonNull Context c) {
        int[] names = {R.string.capture_mode_mic, R.string.capture_sound_phone, R.string.capture_sound_none};
        int[] hints = {R.string.capture_sound_mic_hint, R.string.capture_sound_phone_hint, R.string.capture_sound_none_hint};
        soundWords = new TextView[SOUNDS.length];
        for (int i = 0; i < SOUNDS.length; i++) {
            TextView w = new TextView(c);
            CaptureSigns.word(w, 9);
            w.setText(names[i]);
            CaptureSigns.press(w, getString(hints[i]));
            String from = SOUNDS[i];
            w.setOnClickListener(v -> hear(from));
            if (i == 1 && android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) w.setVisibility(View.GONE);
            sounds.addView(w, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
            soundWords[i] = w;
        }
    }

    private void hear(@NonNull String from) {
        if (screen.live()) return;
        if (!com.fadcam.Constants.AUDIO_SOURCE_NONE.equals(from) && ContextCompat.checkSelfPermission(requireContext(),
                Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            soundAsked = from;
            soundAsk.launch(Manifest.permission.RECORD_AUDIO);
            return;
        }
        prefs.setScreenRecordingAudioSource(from);
        tick();
    }

    private void paintSounds(boolean live) {
        String now = prefs.getScreenRecordingAudioSource();
        for (int i = 0; i < SOUNDS.length; i++) CaptureSigns.lit(soundWords[i], SOUNDS[i].equals(now), !live);
    }

    // ── the face, the floating button, the last recording ─────────────────────────

    /** The person's own face in a corner of the screen, for the film of it. */
    private void toggleFace() {
        Context c = requireContext();
        Intent it = new Intent(c, com.fadcam.fadrec.ui.FloatingWebcamService.class);
        if (com.fadcam.fadrec.ui.FloatingWebcamService.isRunning) c.stopService(it);
        else if (!com.fadcam.fadrec.ui.OverlayLauncher.canDraw(c)) {
            com.fadcam.fadrec.ui.OverlayLauncher.explainThenAsk(c, faceOver);
            return;
        } else if (!cameraAllowed(c)) {
            faceAsk.launch(Manifest.permission.CAMERA);
            return;
        } else ContextCompat.startForegroundService(c, it);
        soon();
    }

    /** What was just switched answers a moment later. */
    private void soon() {
        main.postDelayed(this::tick, 350);
    }

    private void openLast() {
        CaptureLast.Take t = lasts.of(mode);
        if (t == null || getActivity() == null || !com.fadcam.ui.library.OpenOnce.ok()) return;
        com.fadcam.ui.library.LibraryGlance.openMedia(getActivity(), t.link, t.image, t.category, t.name);
    }

    private final Runnable lookForLast = () -> {
        Context c = getContext();
        if (c != null) lasts.look(c, io, this::paintLast);
    };

    @Nullable private android.graphics.Bitmap lastPainted;

    private void paintLast() {
        if (root == null || getContext() == null) return;
        CaptureLast.Take t = lasts.of(mode);
        boolean show = t != null && t.art != null && !anyLive() && !isFull();
        last.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show || t.art == lastPainted) return;
        lastPainted = t.art;
        last.setBackground(CaptureSigns.leaning(requireContext(), t.art));
    }

    /**
     * A2: upright the picture sits on top with the info under it; sideways the picture left over the whole height, and
     * everything else, the top bar too, in one column right (owner, 1-1: the bars above and below squeezed the picture).
     */
    private void arrange() {
        if (root == null || content == null) return;
        int w = root.getWidth(), h = root.getHeight();
        if (w <= 0 || h <= 0) return;
        boolean sideways = w > h, aud = mode == Mode.AUDIO, column = sideways && !aud;      // the voice recorder has no column
        int fill = ViewGroup.LayoutParams.MATCH_PARENT, wrap = ViewGroup.LayoutParams.WRAP_CONTENT;
        // what a wide picture over the whole height leaves, as long as the buttons fit in it
        int sideW = Math.max(dp(264), Math.min(dp(360), w - Math.round(h * 16f / 9f)));
        if (!isFull()) {                               // full screen puts the column back as it found it, then asks again
            seat(top, column ? side : page, 0, new LinearLayout.LayoutParams(fill, dp(column ? 48 : 56)));
            top.setPaddingRelative(dp(column ? 0 : 6), 0, dp(column ? 4 : 10), 0);
            boolean above = sideways && aud;           // the three words go into the top line, for the reels need the height
            seat(modes, above ? (ViewGroup) top : column ? side : page, above ? 1 : -1, above ? new LinearLayout.LayoutParams(0, fill, 1f)
                    : new LinearLayout.LayoutParams(fill, dp(column ? 44 : 52)));
            statusBox.setVisibility(aud ? View.GONE : View.VISIBLE);
            statusGap.setVisibility(aud && !above ? View.VISIBLE : View.GONE);
            timePill.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, column ? 22 : 27);       // the column's top line is narrow
            fitModes(column ? sideW - dp(8) : above ? w - dp(130) : w - dp(12));
            row.setLayoutParams(new LinearLayout.LayoutParams(fill, dp(column ? 150 : 104)));
        }
        content.setOrientation(sideways ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        picture.setLayoutParams(sideways ? new LinearLayout.LayoutParams(0, fill, 1f) : new LinearLayout.LayoutParams(fill, 0, 1f));
        LinearLayout.LayoutParams sl = sideways ? new LinearLayout.LayoutParams(sideW, fill) : new LinearLayout.LayoutParams(fill, wrap);
        side.setPaddingRelative(sideways ? dp(6) : 0, 0, 0, 0);
        side.setLayoutParams(sl);
        sideGap.setLayoutParams(new LinearLayout.LayoutParams(fill, 0));
        sideRoll.setLayoutParams(new LinearLayout.LayoutParams(fill, sideways ? 0 : wrap, sideways ? 1f : 0f));
        paintWhen();
        if (full != null) full.arrange(w, h);
        if (shown()) edges(true);
        row.post(this::placeRow);
    }

    /** Puts {@code v} in its place for the way the phone is held; {@code at} -1: last. */
    private static void seat(@NonNull View v, @NonNull ViewGroup home, int at, @NonNull ViewGroup.LayoutParams as) {
        if (v.getParent() == home) {
            v.setLayoutParams(as);
            return;
        }
        ((ViewGroup) v.getParent()).removeView(v);
        home.addView(v, at, as);
    }

    /** The three words of when to record stand there only while it is chosen; two cameras at once record straight away. */
    private void paintWhen() {
        if (root == null || when == null) return;
        boolean away = root.getWidth() > root.getHeight() && prompter != null && prompter.showing();      // its controls need the room
        whenSlot.setVisibility(when.isOpen() && mode == Mode.CAMERA && !dualChosen() && !away && !isFull() ? View.VISIBLE : View.GONE);
    }

    /** The signs stand on the wall as they are, on a full-screen picture on a little glass. */
    private void paintRow() {
        for (ImageView b : new ImageView[]{flip, pause, photo}) b.setBackground(isFull() ? CaptureSigns.glass(b.getContext()) : null);
        torchPainted = null;                       // the next tick paints the torch
    }

    /** A sign that is switched on lies on pink glass. */
    private void lit(@NonNull ImageView v, boolean on, int label) {
        if (v.isSelected() != on || v.getTag(R.id.capture_row) == null) {
            v.setSelected(on);
            v.setTag(R.id.capture_row, true);
            v.setBackground(on ? CaptureSigns.on(v.getContext()) : isFull() ? CaptureSigns.glass(v.getContext()) : null);
        }
        SheetKit.label(v, getString(label));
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
        if (prompter != null) prompter.setOnPicture(isFull());
        paintRow();
        applyMode(false);
        arrange();
    }

    /**
     * Two places each side of the red button, the same on all three pages. Left: the last recording (in a take the flip)
     * and the photo or the face; right: flip, in a take Pause, and the torch, the floating button or the sound. In the column
     * of a phone on its side the outer ones come under the inner ones.
     */
    private void placeRow() {
        if (row == null || !isAdded() || root == null) return;       // asked for a moment ago, and the page was closed since
        boolean down = full != null && full.rowRunsDown(), column = !isFull() && root.getWidth() > root.getHeight();
        float half = (down ? row.getHeight() : row.getWidth()) / 2f;
        if (half <= 0) return;
        float scale = Math.min(1f, (half - dp(28)) / dp(162)), near = column ? Math.min(dp(86), half - dp(26)) : dp(86) * scale, far = dp(162) * scale;
        // Each has one place for good: a thumb that goes to turn the camera while it films must not find Pause there.
        // Only what was made last gives its place up, to Pause, while something is filmed.
        put(flip, -far, 1, down, column);
        for (View v : new View[]{photo, face}) put(v, -near, 0, down, column);
        for (View v : new View[]{last, pause}) put(v, near, 0, down, column);
        for (View v : new View[]{torch, hover}) put(v, far, 1, down, column);
        record.setTranslationY(column ? -dp(27) : 0);
        for (View v : new View[]{photo, face, last, flip, pause, torch, hover}) if (column) {
            v.setTranslationX(Math.signum(v.getTranslationX()) * near);
        }
        lightFrom();
    }

    private void put(@NonNull View v, float at, int ring, boolean down, boolean column) {
        place(v, at, down);
        if (column) v.setTranslationY(ring == 1 ? dp(48) : -dp(27));
    }

    /** The wall's light comes from the red button, the voice recorder's own one on its page. */
    private void lightFrom() {
        View b = mode == Mode.AUDIO && voice != null ? voice.recordButton() : record;
        if (root == null || b.getWidth() == 0 || !b.isShown()) return;
        int[] a = new int[2], o = new int[2];
        b.getLocationInWindow(a);
        root.getLocationInWindow(o);
        wall.from(a[0] - o[0] + b.getWidth() / 2f, a[1] - o[1] + b.getHeight() / 2f);
    }

    /** The wall goes on under the phone's bars, so the dark bands the other tabs have there are off while this page shows. */
    private void edges(boolean on) {
        android.app.Activity a = getActivity();
        if (a == null) return;
        View sky = a.findViewById(R.id.status_bar_scrim), foot = a.findViewById(R.id.dock_focus_gradient_scrim);
        if (sky != null) sky.setAlpha(on ? 0f : 1f);
        if (foot != null) foot.setVisibility(on ? View.INVISIBLE : View.VISIBLE);      // its alpha is the lobby's
        // The lobby paints them black each time it wakes, and a phone that is turned wakes it behind this page too.
        android.view.Window w = a.getWindow();
        if (on && (w.getStatusBarColor() != 0 || w.getNavigationBarColor() != 0)) {
            barsWere = new int[]{w.getStatusBarColor(), w.getNavigationBarColor()};
            w.setStatusBarColor(0);
            w.setNavigationBarColor(0);
        } else if (!on && barsWere != null) {
            w.setStatusBarColor(barsWere[0]);
            w.setNavigationBarColor(barsWere[1]);
            barsWere = null;
        }
        if (root == null || !(root.getParent() instanceof View)) return;
        View holds = (View) root.getParent();
        if (on && wallRound == null) wallRound = wall.around(holds, root);
        if (!on) {
            if (wallRound != null && holds.getBackground() == wallRound) holds.setBackground(null);
            return;
        }
        if (holds.getBackground() != wallRound) holds.setBackground(wallRound);
        wall.reach(root.getLeft(), root.getTop(), Math.max(0, holds.getWidth() - root.getRight()), Math.max(0, holds.getHeight() - root.getBottom()));
        holds.invalidate();                                // the wall tells the page that it changed, not what lies round it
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
        edges(true);
        root.post(() -> { if (root != null && shown()) edges(true); });    // once more when every other page has woken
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
        main.removeCallbacks(lookForLast);
        main.post(lookForLast);
    }

    private void leave() {
        Context c = getContext();
        edges(false);
        if (hold != null) hold.disable();
        main.removeCallbacks(ticker);
        main.removeCallbacks(previewAgain);
        main.removeCallbacks(hideHints);
        main.removeCallbacks(lookForLast);
        if (when != null && when.isOpen()) when.open(false);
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
        texture.setAlpha(cam ? 1f : 0f);                   // nothing stands between the wall and the other two pages
        sounds.setVisibility(scr ? View.VISIBLE : View.GONE);
        face.setVisibility(scr ? View.VISIBLE : View.GONE);
        if (!isFull()) arrange();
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
                voice.setOnChange(this::tick);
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
        eye.setImageResource(on ? R.drawable.ic_cap_eye : R.drawable.ic_cap_eye_off);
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
            main.postDelayed(lookForLast, 1800);                     // its film is put away first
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

        // What is filmed, and how long there is room for.
        long bps;
        if (scr) {
            bps = prefs.getScreenRecordingBitrate();
            Size s = prefs.getScreenRecordingResolution();
            info.show(s == null ? 0 : s.getWidth(), s == null ? 0 : s.getHeight());
        } else {
            bps = (long) prefs.getCurrentBitrate() + prefs.getAudioBitrate();
            Size s = CameraSizes.film(c, prefs, CameraSizes.id(c, prefs, CaptureCamera.big(c)));
            info.show(s == null ? 0 : s.getWidth(), s == null ? 0 : s.getHeight());
        }
        measureSpace(c);
        long avail = availableBytes;
        String left = avail < 0 ? "" : getString(R.string.capture_ui_left,
                CaptureRule.leftLabel(CaptureRule.secondsLeft(CaptureRule.bytesLeft(avail, elapsed, bps, live), bps)));
        if (prompter != null) prompter.onTake(live);                 // DOC-1g: a take that begins rolls the words

        // The record row.
        record.setRecording(live);
        record.setPaused(paused);
        boolean cam = mode == Mode.CAMERA;
        pause.setVisibility(live && mode != Mode.AUDIO ? View.VISIBLE : View.GONE);
        pause.setImageResource(paused ? R.drawable.ic_cap_go : R.drawable.ic_cap_pause);
        SheetKit.label(pause, getString(paused ? R.string.capture_ui_resume : R.string.capture_ui_pause));
        flip.setVisibility(cam ? View.VISIBLE : View.GONE);
        placeRow();
        if (isFull()) full.paint();
        paintLast();
        hover.setVisibility(scr && !live ? View.VISIBLE : View.GONE);
        if (scr) {
            paintSounds(live);
            boolean seen = com.fadcam.fadrec.ui.FloatingWebcamService.isRunning, floats = com.fadcam.fadrec.ui.OverlayLauncher.isRunning();
            lit(face, seen, seen ? R.string.capture_face_off : R.string.capture_face_on);
            lit(hover, floats, floats ? R.string.capture_hover_off : R.string.capture_hover_on);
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
            torch.setBackground(lit ? CaptureSigns.on(c) : isFull() ? CaptureSigns.glass(c) : null);
            torch.setImageResource(!scr ? lit ? R.drawable.ic_cap_torch_on : R.drawable.ic_cap_torch : lit ? R.drawable.ic_cap_mic_off : R.drawable.ic_cap_mic);
            SheetKit.label(torch, getString(!scr ? R.string.capture_ui_torch : lit ? R.string.capture_ui_unmute : R.string.capture_ui_mute));
        }

        paintBoth();

        // D2 and I3.
        paintWhen();
        boolean turns = cam && !live && !anyLive() && previewOn();
        turn.setVisibility(turns ? View.VISIBLE : View.GONE);
        if (cam && !anyLive() && !camera.closingFor(c, 0) && FilmWay.sync(c, prefs)) pictureAgain();      // as the phone is held
        when.setTake(camera.live());
        when.paint();
        saving.setVisibility(cam && previewOn() && camera.closingFor(c, SAVING_AFTER_MS) ? View.VISIBLE : View.GONE);
        boolean marks = live && mode != Mode.AUDIO;
        recLine.setVisibility(marks && isFull() ? View.VISIBLE : View.GONE);
        timePill.setVisibility(marks ? View.VISIBLE : View.GONE);
        if (marks) {                                              // paused says so by its sign and a word too, not by colour alone
            android.text.SpannableString t = new android.text.SpannableString((paused ? "❚❚ " : "● ") + CaptureRule.clock(elapsed));
            int sign = paused ? 2 : 1;
            t.setSpan(new android.text.style.RelativeSizeSpan(0.62f), 0, sign, 0);
            if (!paused) t.setSpan(new android.text.style.ForegroundColorSpan(ContextCompat.getColor(c, R.color.s_room_capture)), 0, sign, 0);
            timePill.setText(t);
            timePill.setTextColor(ContextCompat.getColor(c, paused ? R.color.s_careful : R.color.s_ink));
        }
        CaptureTrigger starts = when.chosen();
        boolean waits = cam && !dualChosen() && starts != CaptureTrigger.ALWAYS;
        String wait = getString(starts == CaptureTrigger.SOUND ? R.string.capture_waits_sound : R.string.capture_waits_motion);
        boolean held = cam && CaptureRule.waiting(triggeredTake, camera.live(), camera.paused());
        String stands = held ? wait : getString(R.string.voice_paused);
        if (!stands.contentEquals(veil.getText())) {
            veil.setText(stands);
            veil.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, held ? 24 : 38);
            veil.setBackgroundColor(held ? 0 : 0x99040309);
        }
        veil.setVisibility(marks && paused ? View.VISIBLE : View.GONE);
        boolean alone = mode != Mode.AUDIO && !anyLive();         // nothing to switch to while a camera or the screen is filmed
        boolean tight = root.getWidth() > root.getHeight() && prompter != null && prompter.showing();      // its controls need the height
        modes.setVisibility(isFull() || tight && mode != Mode.AUDIO ? View.GONE : alone || mode == Mode.AUDIO ? View.VISIBLE : View.INVISIBLE);

        // Where the time will be: how long there is room for, or that a take will wait (that on the full picture too).
        String says = live ? "" : waits ? wait : isFull() ? "" : left;
        if (!says.contentEquals(status.getText())) status.setText(says);
        status.setVisibility(says.isEmpty() ? View.GONE : View.VISIBLE);
        status.setTextColor(waits ? ContextCompat.getColor(c, R.color.s_careful) : CaptureSigns.WORD);
        status.setClickable(waits && !isFull());                  // what it waits for is chosen on the page
        if (waits) SheetKit.label(status, says + ". " + getString(R.string.capture_waits_change));
        else status.setContentDescription(null);

        com.fadcam.ui.capture.voice.VoiceEngine v = com.fadcam.ui.capture.voice.VoiceEngine.get(c);
        wall.show(mode == Mode.AUDIO ? v.isActive() : live, mode == Mode.AUDIO ? v.isPaused() : paused);
        lightFrom();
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
