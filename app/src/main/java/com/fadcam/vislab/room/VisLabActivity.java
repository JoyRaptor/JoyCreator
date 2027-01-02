package com.fadcam.vislab.room;


import com.fadcam.ui.dialogkit.JoyToast;
import android.Manifest;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.tools.DrawerPlace;
import com.fadcam.ui.motion.Motion;
import com.fadcam.vislab.VisLab;
import com.fadcam.vislab.audio.Features;
import com.fadcam.vislab.audio.LiveAnalyzer;
import com.fadcam.vislab.audio.MicSource;
import com.fadcam.vislab.audio.MidiSource;
import com.fadcam.vislab.audio.PcmRing;
import com.fadcam.vislab.audio.SongPlayer;
import com.fadcam.vislab.audio.SoundSource;
import com.fadcam.vislab.model.VisScene;
import com.fadcam.vislab.view.VisTextureView;
import com.fadcam.vislab.words.WordFeed;

import java.util.List;

/**
 * VisLab: the room where sound becomes picture. A full-screen live look, the looks along the
 * bottom (tap, or swipe the picture), what to listen to (the demo song, the microphone or a song
 * from the phone), and the editor. On a phone held upright, opening the editor shrinks the picture
 * into the space above it, so the part being edited is never hidden behind the drawer. A wider window
 * never shrinks it: the see-through editor stands beside the look or along the bottom
 * ({@link RoomPlace}, TAB-1).
 */
public class VisLabActivity extends AppCompatActivity implements KnobPanel.Host, VisLabSession.Listener {
    /** Every picker of this room opens through here: a phone with nothing to pick files with is told so (NoFilePicker). */
    @Override
    public void startActivityForResult(@NonNull Intent intent, int requestCode, @Nullable android.os.Bundle options) {
        try {
            super.startActivityForResult(intent, requestCode, options);
        } catch (android.content.ActivityNotFoundException e) {
            com.fadcam.ui.dialogkit.NoFilePicker.told(this, intent, requestCode, e);
        }
    }

    public static final String EXTRA_LOOK = "vislab_look";
    /** Open on a new, empty look with its layers open: the lobby's "New" in the Viz Lab room. */
    public static final String EXTRA_NEW_LOOK = "vislab_new_look";
    /** Open on the look kept in this file (its path inside the Joy Creator folder): the Library's tap. */
    public static final String EXTRA_LOOK_FILE = "vislab_look_file";
    /** Go straight to picking a song: the lobby's "Use my song" (12-23). The demo song plays on when none is picked. */
    public static final String EXTRA_PICK_SONG = "vislab_pick_song";
    /** Open with the look held still, as paused: for screen checks, whose emulator cannot carry a moving look. */
    static final String EXTRA_STILL = "vislab_still";
    private static final String DEMO = "vislab/demo/vislab_demo.m4a";
    private static final int SRC_DEMO = 0, SRC_MIC = 1, SRC_SONG = 2;
    /** Loudness (Features.level, 0..1) above which a frame counts as sound; silence reads 0. */
    private static final float SOUND_LEVEL = 0.02f;
    /** A quiet bar in a song is not silence: sound heard this recently still counts. */
    private static final long SOUND_MEMORY_MS = 1500;

    private VisTextureView view;
    private final HeroMotion heroMotion = new HeroMotion();
    private FrameLayout stage;
    private LinearLayout top;
    private SlantRow sources;
    private LookStrip strip;
    private KnobPanel panel;
    private TextView lookName;
    private TextView pauseBtn;
    private VisLabSession session;
    private ImageView joy;
    private boolean drawerOpen;
    /** Where the editor drawer stands in this window (TAB-1), and the system bars it must keep clear of. */
    @Nullable private RoomPlace.Plan plan;
    private Insets bars = Insets.NONE;
    /** How much of each side Joybot's chat panel takes. */
    private int chatLeft, chatRight, chatBottom;
    @Nullable private ValueAnimator stageMove;
    private boolean paused;
    /** Uptime of the last frame that had sound in it (set on the render thread). */
    private volatile long heardAt = -SOUND_MEMORY_MS;

    private final PcmRing ring = new PcmRing(96000, 48000);
    private final LiveAnalyzer analyzer = new LiveAnalyzer(ring);
    @Nullable private SoundSource source;
    private int sourceKind = SRC_DEMO;
    /** The song picked to listen to (Send to Studio carries it into a project with no music), or null for the demo song. */
    @Nullable private Uri playingSong;
    /**
     * The words layers read: the demo song's sample lyrics (the room's own copy, so they can be
     * swapped back after a MIDI file's), and a MIDI file's own lyrics when it has some.
     */
    private WordFeed demoWords;
    @Nullable private WordFeed midiWords;
    private boolean wordsFollowMidi;

    private ActivityResultLauncher<String> askMic;
    private ActivityResultLauncher<String[]> pickSong;
    private ActivityResultLauncher<String[]> pickPicture;
    /** Studio's art and the look's glow behind the picture while the editor is open. */
    private RoomBackdrop backdrop;
    /** Pictures and videos for picture layers; its video decoders are let go with the room. */
    @Nullable private Pictures pictures;
    @Nullable private com.google.gson.JsonObject pictureFor;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        askMic = registerForActivityResult(new ActivityResultContracts.RequestPermission(), ok -> {
            if (ok) useSource(SRC_MIC, null);
            else {
                sources.setSelected(sourceKind);
                JoyToast says = JoyToast.error(this, getString(R.string.vl_room_mic_needed), Toast.LENGTH_LONG);
                if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {   // Android asks no more: only its settings can
                    says.action(getString(R.string.access_open_settings), () -> startActivity(new Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))));
                }
                says.show();
            }
        });
        pickSong = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            boolean share = shareAfterPick;
            shareAfterPick = false;
            if (uri != null) {
                useSource(SRC_SONG, uri);
                if (share && ownSong()) stage.post(this::shareVideo);
            } else sources.setSelected(sourceKind);
        });
        pickPicture = registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
            com.google.gson.JsonObject L = pictureFor;
            pictureFor = null;
            if (uri == null || L == null) return;
            try {
                // Keep the right to read it after a restart, so a saved look still shows it.
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
            }
            beginEdit("Picture");
            L.addProperty("image", uri.toString());
            edited();
            panel.rebuild();
        });
        session = VisLabSession.get(this);
        buildUi();
        final String want = getIntent().getStringExtra(EXTRA_LOOK);
        final String wantFile = getIntent().getStringExtra(EXTRA_LOOK_FILE);
        int first = wantedLook(want, wantFile);
        if (first >= 0) session.roomPicked(first);
        session.bind(this);
        // DR2-c: a look file not read yet (the folder is still being read): read that one file now, so the tapped
        // look is on screen at once instead of the first built-in look until the whole folder is read.
        if (state == null && first < 0 && wantFile != null) {
            session.readAheadFile(wantFile, () -> {
                if (isFinishing() || isDestroyed() || picked) return;
                int i = wantedLook(want, wantFile);
                com.fadcam.FLog.i("VisLabRoom", "opened for look " + wantFile
                        + (i < 0 ? ": not read ahead" : ": read ahead, showing it"));
                if (i >= 0 && i != session.current()) {
                    session.roomPicked(i);
                    session.bind(this);
                }
            });
        }
        // On a cold start the person's own looks are still being read: pick again once they are,
        // or the room keeps the previous look (KNOWN-LAB-02). Only for the first creation: a
        // rotation keeps whatever was picked since.
        if (state == null && (want != null || wantFile != null)) {
            session.whenLoaded(() -> {
                if (isFinishing() || isDestroyed() || picked) return;
                int i = wantedLook(want, wantFile);
                com.fadcam.FLog.i("VisLabRoom", "opened for look " + (want != null ? want : wantFile)
                        + (i < 0 ? ": not among the " + session.looks().size() + " looks" : ": found at " + i));
                if (i < 0) {
                    JoyToast.warn(this, getString(R.string.vl_room_look_gone), Toast.LENGTH_LONG).show();
                } else if (i != session.current()) {
                    session.roomPicked(i);
                    session.bind(this);   // tells the room the look on screen changed
                }
            });
        }
        session.whenLoaded(this::ownOldSheets);
        useSource(SRC_DEMO, null);
        if (state == null && getIntent().getBooleanExtra(EXTRA_NEW_LOOK, false)) view.post(this::startNewLook);
        if (getIntent().getBooleanExtra(EXTRA_STILL, false)) setPaused(true);
        if (state == null && getIntent().getBooleanExtra(EXTRA_PICK_SONG, false)) view.post(this::askForSong);
    }

    /** The look the room was opened for (by id, or by its file name from Library), or -1. */
    private int wantedLook(@Nullable String id, @Nullable String file) {
        List<VisScene> looks = session.looks();
        for (int i = 0; i < looks.size(); i++) {
            if (id != null && looks.get(i).id().equals(id)) return i;
            if (file != null && file.equalsIgnoreCase(session.lookFile(looks.get(i).id()))) return i;
        }
        return -1;
    }

    /** The person has picked, made or changed a look since the room opened: the one it was opened for comes no more. */
    private boolean picked;

    /** A look built from nothing, as the strip's "+ New" card makes it. */
    private void startNewLook() {
        picked = true;
        session.newLook("New look", null);
        panel.showLayers();
        if (!drawerOpen) setDrawer(true);
        else panel.rebuild();
    }

    // ------------------------------------------------------------------ UI

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Studio.GROUND);
        roomRoot = root;
        stage = new FrameLayout(this);
        view = new VisTextureView(this);
        view.setFeatureSource(dt -> {
            view.renderer().setWordsTime(wordsSeconds());   // the demo lyrics follow the demo song, a .kar its own
            Features f = analyzer.step(dt);
            if (f.level > SOUND_LEVEL) heardAt = SystemClock.uptimeMillis();
            return f;
        });
        demoWords = WordFeed.withDemo(this);
        view.renderer().setWords(demoWords);
        pictures = new Pictures(this);
        view.renderer().setImageSource(pictures);
        view.renderer().setSpriteSource(new Sprites(this));
        stage.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // Behind the picture: Studio's filmstrip art and the look's own glow, seen when the
        // editor shrinks the picture (owner, 10-27).
        backdrop = new RoomBackdrop(this);
        backdrop.setGlowSource(view);
        root.addView(backdrop, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(stage, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        GestureDetector swipe = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(@NonNull MotionEvent e) {
                return true;
            }

            @Override
            public boolean onFling(@Nullable MotionEvent a, @NonNull MotionEvent b, float vx, float vy) {
                if (a == null || drawerOpen && !wideWindow()) return false;
                float dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
                if (Math.abs(dx) > Ui.dp(VisLabActivity.this, 60) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    setLook(session.current() + (dx < 0 ? 1 : -1));
                    return true;
                }
                return false;
            }

            @Override
            public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                if (drawerOpen) setDrawer(false);
                else toggleChrome();
                return true;
            }
        });
        stage.setOnTouchListener((v, e) -> swipe.onTouchEvent(e));

        // Top bar over a soft scrim so it reads on any look.
        LinearLayout chrome = new LinearLayout(this);
        chromeBar = chrome;
        chrome.setOrientation(LinearLayout.VERTICAL);
        chrome.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xA6000000, 0x00000000}));
        top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        int g = Ui.dp(this, getResources().getConfiguration().screenWidthDp < 360 ? 6 : 14);   // a very narrow screen cut Joybot
        top.setPadding(g, Ui.dp(this, 8), g, Ui.dp(this, 6));
        TextView back = Ui.icon(this, "arrow_back", 22, Studio.INK);
        Ui.label(back, R.string.vl_room_back);
        back.setOnClickListener(v -> finish());
        top.addView(back, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));
        TextView mark = Ui.text(this, getString(R.string.lobby_room_viz), 17, Studio.INK, true, 800);   // the room's one name (NAME-1)
        mark.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) ->
                mark.getPaint().setShader(new LinearGradient(0, 0, Math.max(1, v.getWidth()), 0, Ui.VIZ_A, Ui.VIZ_B, Shader.TileMode.CLAMP)));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.setMarginStart(Ui.dp(this, 4));
        top.addView(mark, mlp);
        lookName = Ui.text(this, "", 13, Studio.LABEL, false, 600);
        lookName.setSingleLine(true);
        lookName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        com.fadcam.ui.WordFit.bigWhenItFits(lookName, 10f);   // the room's name grows with the text too and leaves it little room
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nlp.setMarginStart(Ui.dp(this, 10));
        top.addView(lookName, nlp);
        pauseBtn = Ui.icon(this, "pause", 22, Studio.INK);
        Ui.label(pauseBtn, R.string.vl_room_pause_play);
        pauseBtn.setOnClickListener(v -> {
            Motion.press(v);
            setPaused(!paused);
        });
        top.addView(pauseBtn, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
        // FX1-c (owner's pick C1 "both", 12-10): Send to Studio in the top bar, with Studio's icon and an arrow into it.
        ImageView send = new ImageView(this);
        send.setImageResource(com.fadcam.studiokit.R.drawable.ic_send_to_studio);
        send.setImageTintList(android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(this, R.color.s_room_studio)));
        int sp = Ui.dp(this, 8);
        send.setPadding(sp, sp, sp, sp);
        send.setContentDescription(getString(R.string.room_send_button));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(send, getString(R.string.room_send_vislab_tip));
        send.setOnClickListener(v -> {
            Motion.press(v);
            useInStudio();
        });
        top.addView(send, new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38)));
        TextView edit = Ui.text(this, getString(R.string.vl_room_edit), 12.5f, Studio.GROUND, true, 700);
        edit.setGravity(Gravity.CENTER);
        edit.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), 0);
        android.graphics.drawable.GradientDrawable editBg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.VIZ_A, Ui.VIZ_B});
        editBg.setCornerRadius(Ui.dp(this, 999));
        edit.setBackground(editBg);
        Ui.label(edit, R.string.vl_room_edit_tip);
        edit.setOnClickListener(v -> {
            Motion.press(v);
            setDrawer(!drawerOpen);
        });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 32));
        elp.setMarginStart(Ui.dp(this, 6));
        top.addView(edit, elp);
        com.fadcam.ui.TouchDelegates.growTo(top, 48, edit);   // drawn 32 dp high
        // Joybot lives in the upper-right corner of every room: the Studio editor's own button.
        joy = new ImageView(this);
        joy.setImageResource(R.drawable.joybot_neutral);
        joy.setBackgroundResource(R.drawable.joybot_orb);
        joy.setImageTintList(android.content.res.ColorStateList.valueOf(Studio.INK));
        int jp = Ui.dp(this, 7);
        joy.setPadding(jp, jp, jp, jp);
        joy.setContentDescription(getString(R.string.vl_room_joybot));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(joy, getString(R.string.vl_room_joybot_tip));
        com.fadcam.ui.lobby.arrival.JoybotOpen.markButton(joy);                   // big pop-ups: he flies out of here
        joy.setOnClickListener(v -> {
            // On a wide window the chat stands inside the room (TAB-1 K7b): the look keeps playing and its knobs stay
            // in reach beside it; Joybot's changes already land live in the open look (VisLabSession).
            roomChat.open(v, new Intent(this, com.fadcam.ui.faditor.ai.ChatAssistantActivity.class)
                    .putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_ROOM, "VISLAB"), 0f);
            com.fadcam.ui.faditor.ai.joybot.JoybotPulse.breathe(v, false);
        });
        LinearLayout.LayoutParams jlp = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        jlp.setMarginStart(Ui.dp(this, 8));
        top.addView(joy, jlp);
        com.fadcam.ui.WordFit.bigWhileKeeping(mark, joy, 11f);   // large text on a small phone pushed Joybot off the edge
        com.fadcam.ui.WordFit.bigWhileKeeping(edit, joy, 12.5f);   // and cut "Edit" with him
        chrome.addView(top);

        sources = new SlantRow(this, Ui.VIZ_A, Ui.VIZ_B);
        sources.add("music_note", getString(R.string.vl_room_src_demo), getString(R.string.vl_room_src_demo_tip));
        sources.add("mic", getString(R.string.vl_room_src_mic), getString(R.string.vl_room_src_mic_tip));
        sources.add("library_music", getString(R.string.vl_room_src_song), getString(R.string.vl_room_src_song_tip));
        sources.setSelected(SRC_DEMO);
        sources.setOnPick(i -> {
            if (i == SRC_MIC) {
                if (MicSource.hasPermission(this)) useSource(SRC_MIC, null);
                else askMic.launch(Manifest.permission.RECORD_AUDIO);
            } else if (i == SRC_SONG) {
                askForSong();
            } else {
                useSource(SRC_DEMO, null);
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(g, Ui.dp(this, 2), g, Ui.dp(this, 14));
        chrome.addView(sources, slp);
        root.addView(chrome, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        strip = new LookStrip(this);
        strip.setPadding(g, Ui.dp(this, 10), g, Ui.dp(this, 12));
        strip.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xBF000000, 0x00000000}));
        strip.setLooks(session.looks());
        strip.setOnPick(this::setLook);
        strip.setOnNew(this::startNewLook);
        root.addView(strip, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        // What to do with it, in words, on the picture itself (owner's pick 4B, 12-23); they come and go with the strip.
        takeRow = new LinearLayout(this);
        takeRow.setPadding(g, 0, g, 0);
        takeRow.addView(takePill(R.string.room_send_use_in_studio, R.string.room_send_use_in_studio_tip, Studio.GO, Studio.ON_GO, this::useInStudio));
        View share = takePill(R.string.vl_share_title, R.string.vl_share_tip, Studio.RAISED, Studio.INK, this::shareVideo);
        ((LinearLayout.LayoutParams) share.getLayoutParams()).setMarginStart(Ui.dp(this, 8));
        takeRow.addView(share);
        root.addView(takeRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START));

        panel = new KnobPanel(this, VisLab.get(this).types(), this);
        panel.setVisibility(View.INVISIBLE);
        root.addView(panel, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM));

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            chrome.setPadding(bars.left, bars.top, bars.right, 0);
            strip.setPadding(g + bars.left, Ui.dp(this, 10), g + bars.right, Ui.dp(this, 12) + bars.bottom);
            v.post(this::layoutRoom);
            return insets;
        });
        // A new window size (turned, split screen) or a top bar or strip that changed height: lay the room out again.
        View.OnLayoutChangeListener again = (v, l, t, r, b, ol, ot, or2, ob) -> {
            if (b - t != ob - ot || r - l != or2 - ol) v.post(this::layoutRoom);
        };
        root.addOnLayoutChangeListener(again);
        strip.addOnLayoutChangeListener(again);
        top.addOnLayoutChangeListener(again);
        setContentView(root);
    }

    private LinearLayout takeRow;

    @NonNull
    private TextView takePill(int words, int tip, int fill, int ink, @NonNull Runnable tap) {
        TextView t = Ui.text(this, getString(words), 13f, ink, true, 700);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(Ui.dp(this, 999));
        t.setBackground(bg);
        Ui.label(t, tip);
        t.setOnClickListener(v -> {
            Motion.press(v);
            tap.run();
        });
        t.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 40)));
        return t;
    }

    private boolean chromeShown = true;

    /** A tap on the picture hides everything but the look (for watching, or a screen recording). */
    private void toggleChrome() {
        chromeShown = !chromeShown;
        View chrome = (View) top.getParent();
        float a = chromeShown ? 1f : 0f;
        chrome.animate().alpha(a).setDuration(180).start();
        strip.animate().alpha(a).setDuration(180).start();
        takeRow.animate().alpha(a).setDuration(180).start();
        chrome.setVisibility(View.VISIBLE);
        strip.setVisibility(View.VISIBLE);
        takeRow.setVisibility(View.VISIBLE);
        if (!chromeShown) {
            chrome.postDelayed(() -> { if (!chromeShown) { chrome.setVisibility(View.INVISIBLE); strip.setVisibility(View.INVISIBLE); takeRow.setVisibility(View.INVISIBLE); } }, 200);
        }
    }

    private void setDrawer(boolean open) {
        drawerOpen = open;
        if (open) {
            panel.resetSelection();
            panel.rebuild();
            panel.setVisibility(View.VISIBLE);
        }
        layoutRoom();
        if (open) slideAway();
        float x = open ? 0f : awayX(), y = open ? 0f : awayY();
        panel.animate().translationX(x).translationY(y).setDuration(220)
                .setInterpolator(new DecelerateInterpolator())
                .withEndAction(() -> {
                    if (!drawerOpen) panel.setVisibility(View.INVISIBLE);
                }).start();
    }

    // ── TAB-1: where the editor stands in this window ─────────────────────────────────────────────

    private boolean wideWindow() {
        return plan != null && plan.wide;
    }

    /** The drawer's place off screen: past its own side beside the look, else below the window. */
    private float awayX() {
        return plan == null || plan.edge == 0 ? 0f : plan.edge * (plan.panelWidth + (plan.edge > 0 ? chatRight : chatLeft));
    }

    private float awayY() {
        return plan == null || plan.edge != 0 ? 0f : plan.panelHeight + chatBottom;
    }

    private void slideAway() {
        panel.setTranslationX(awayX());
        panel.setTranslationY(awayY());
    }

    /** Stand the drawer, top bar, look strip and picture where {@link RoomPlace} says for this window. */
    private void layoutRoom() {
        View root = roomRoot;
        if (root == null || root.getWidth() == 0) return;
        RoomPlace.Plan p = RoomPlace.plan(drawerOpen, DrawerPlace.mode(this), DrawerPlace.column(this),
                DrawerPlace.left(this), root.getWidth(), root.getHeight(), getResources().getDisplayMetrics().density,
                top.getBottom(), strip.getHeight(), chatLeft, chatRight, chatBottom, bars.left, bars.right);
        boolean moved = plan == null || plan.edge != p.edge;
        plan = p;

        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
        if (lp.width != p.panelWidth || lp.height != p.panelHeight || lp.leftMargin != p.panelLeft
                || lp.topMargin != p.panelTop || lp.gravity != (Gravity.TOP | Gravity.LEFT)) {
            lp.width = p.panelWidth;
            lp.height = p.panelHeight;
            lp.leftMargin = p.panelLeft;
            lp.topMargin = p.panelTop;
            lp.rightMargin = lp.bottomMargin = 0;
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            panel.setLayoutParams(lp);
        }
        if (moved) panel.setBackground(drawerShape(p.edge));
        // Clear of the system bars only on the sides where the drawer reaches the window's edge.
        int pad = Ui.dp(this, 14);
        panel.setPadding(pad + (p.panelLeft <= 0 ? bars.left : 0),
                Ui.dp(this, 10) + (p.panelTop <= 0 ? bars.top : 0),
                pad + (p.panelLeft + p.panelWidth >= root.getWidth() ? bars.right : 0),
                p.panelTop + p.panelHeight >= root.getHeight() ? bars.bottom : 0);
        panel.setPlace(p.wide, p.edge != 0, p.place == DrawerPlace.Place.COLUMN);

        sides(chromeBar, p.topLeft, p.topRight);
        sides(strip, p.stripLeft, p.stripRight);
        FrameLayout.LayoutParams tl = (FrameLayout.LayoutParams) takeRow.getLayoutParams();
        int up = strip.getHeight(), in = p.stripLeft + bars.left;
        if (tl.bottomMargin != up || tl.leftMargin != in) {
            tl.bottomMargin = up;
            tl.leftMargin = in;
            takeRow.setLayoutParams(tl);
        }
        LinearLayout.LayoutParams sl = (LinearLayout.LayoutParams) sources.getLayoutParams();
        int g = Ui.dp(this, 14), l = g + p.sourcesLeft, r = g + p.sourcesRight;
        int free = root.getWidth() - p.topLeft - p.topRight - bars.left - bars.right - l - r;
        int w = p.sourcesMax > 0 ? Math.max(0, Math.min(p.sourcesMax, free)) : ViewGroup.LayoutParams.MATCH_PARENT;
        if (sl.width != w || sl.leftMargin != l || sl.rightMargin != r) {
            sl.width = w;
            sl.leftMargin = l;
            sl.rightMargin = r;
            sources.setLayoutParams(sl);
        }

        boolean aside = drawerOpen && !p.keepStrip;
        if (chromeShown) {
            strip.animate().alpha(aside ? 0f : 1f).setDuration(160).start();
            takeRow.animate().alpha(aside ? 0f : 1f).setDuration(160).start();
            sources.animate().alpha(aside ? 0f : 1f).setDuration(160).start();
        }
        sources.setEnabled(!aside);
        for (int i = 0; i < takeRow.getChildCount(); i++) takeRow.getChildAt(i).setClickable(!aside);   // (under the drawer)
        backdrop.setGlowing(drawerOpen && p.shrink);
        if (!drawerOpen) {
            if (panel.getVisibility() != View.VISIBLE) slideAway();   // closing: its own slide is running
        } else if (moved) {
            panel.animate().cancel();
            panel.setTranslationX(0f);
            panel.setTranslationY(0f);
        }
        fitStage(drawerOpen && p.shrink);
    }

    private static void sides(@NonNull View v, int left, int right) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (lp.leftMargin == left && lp.rightMargin == right) return;
        lp.leftMargin = left;
        lp.rightMargin = right;
        v.setLayoutParams(lp);
    }

    /** Rounded where the drawer meets the picture: its top along the bottom, its inner side beside. */
    @NonNull
    private android.graphics.drawable.GradientDrawable drawerShape(int edge) {
        float r = Ui.dp(this, 16);
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(Ui.DRAWER);
        if (edge > 0) d.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r});
        else if (edge < 0) d.setCornerRadii(new float[]{0, 0, r, r, r, r, 0, 0});
        else d.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return d;
    }

    /**
     * On a phone: shrink the picture into the space left above the open drawer (and under the top
     * bar), so the whole look stays in view while it is edited. Scaling the view, not resizing it,
     * keeps the look's composition identical and costs the GPU nothing. A wide window never shrinks it.
     */
    private void fitStage(boolean open) {
        float target = 1f, ty = 0f;
        if (open && plan != null) {
            int h = stage.getHeight();
            int avail = h - plan.panelHeight - top.getBottom();
            target = Math.max(0.25f, Math.min(1f, avail / (float) Math.max(1, h)));
            ty = top.getBottom();
        }
        stage.setPivotX(stage.getWidth() / 2f);
        stage.setPivotY(0f);
        if (stageMove != null) stageMove.cancel();
        final float fs = stage.getScaleX(), ft = stage.getTranslationY();
        final float ts = target, tt = ty;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f).setDuration(220);
        stageMove = a;
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(an -> {
            float k = (float) an.getAnimatedValue();
            float s = fs + (ts - fs) * k;
            stage.setScaleX(s);
            stage.setScaleY(s);
            float y = ft + (tt - ft) * k;
            stage.setTranslationY(y);
            float half = stage.getWidth() / 2f;
            backdrop.setPicture(half - half * s, y, half + half * s, y + stage.getHeight() * s);
        });
        a.start();
    }

    // KnobPanel.Host: the layout switches. The same saved choice as Studio's drawers (one mechanism, app-wide);
    // a choice of layout, never an undo step.
    @Override
    public void toggleBeside() {
        boolean beside = plan != null && plan.edge != 0;
        DrawerPlace.setMode(this, beside ? DrawerPlace.DROP : DrawerPlace.BESIDE);
        replaceDrawer();
    }

    @Override
    public void toggleColumn() {
        DrawerPlace.setColumn(this, !DrawerPlace.column(this));
        replaceDrawer();
    }

    @Override
    public void moveDrawerTo(@NonNull com.fadcam.ui.faditor.tools.DrawerSpot to) {
        to.save(this);
        replaceDrawer();
    }

    /** After the tap that chose a new layout has finished with its buttons. */
    private void replaceDrawer() {
        panel.post(() -> {
            panel.animate().cancel();
            layoutRoom();
            panel.setTranslationX(0f);
            panel.setTranslationY(0f);
        });
    }

    // ------------------------------------------------------------------ looks

    /** Browsing (strip, swipe) is not an undo step; it just changes what is on screen. */
    private void setLook(int i) {
        picked = true;
        session.roomPicked(i);
        List<VisScene> looks = session.looks();
        if (!looks.isEmpty()) onLook(looks.get(session.current()), session.current());
    }

    // VisLabSession.Listener: the look on screen changed (here, by Joybot, or by undo).
    @Override
    public void onLook(@NonNull VisScene look, int index) {
        view.setScene(look);
        lookName.setText(look.name());
        if (strip.childCount() != session.looks().size()) strip.setLooks(session.looks());
        strip.setSelected(index);
        if (drawerOpen) {
            panel.resetSelection();
            panel.rebuild();
        }
    }

    // VisLabSession.Listener: looks were added, removed, renamed, or read from the folder.
    @Override
    public void onLooks() {
        strip.setLooks(session.looks());
        strip.setSelected(session.current());
        if (drawerOpen) panel.rebuild();
    }

    @Override
    public void onKept() {
        if (drawerOpen) panel.refreshFooter();
    }

    @Override
    public void onBrand(@Nullable String[] stops) {
        view.renderer().setBrandPalette(stops);
        view.requestRedraw();
        if (drawerOpen) panel.brandChanged();
    }

    // KnobPanel.Host
    @Nullable
    @Override
    public String[] brandNow() {
        return session.brand();
    }

    // KnobPanel.Host
    @Nullable
    @Override
    public VisScene scene() {
        List<VisScene> looks = session.looks();
        return looks.isEmpty() ? null : looks.get(session.current());
    }

    @Override
    public void beginEdit(@NonNull String what) {
        picked = true;
        session.roomWillEdit(what);
    }

    @Override
    public boolean hearingMusic() {
        return !paused && SystemClock.uptimeMillis() - heardAt < SOUND_MEMORY_MS;
    }

    @Override
    public void edited() {
        VisScene s = scene();
        if (s != null) s.touch();
        session.roomEdited();
        stage.removeCallbacks(refreshFooter);
        stage.postDelayed(refreshFooter, 300);
    }

    private final Runnable refreshFooter = () -> {
        if (drawerOpen) panel.refreshFooter();
    };

    @Override
    public boolean undo() {
        return session.undo();
    }

    @Override
    public boolean redo() {
        return session.redo();
    }

    @Override
    public void brand(@Nullable String[] stops) {
        session.roomBrand(stops);
        view.renderer().setBrandPalette(stops);
        view.requestRedraw();
    }

    @Nullable
    @Override
    public String lookFile() {
        VisScene s = scene();
        return s == null ? null : session.lookFile(s.id());
    }

    @Override
    public boolean lookIsBuiltIn() {
        VisScene s = scene();
        return s != null && session.isBuiltIn(s.id());
    }

    @Override
    public boolean lookIsCustomised() {
        VisScene s = scene();
        return s != null && session.isCustomised(s.id());
    }

    @NonNull
    @Override
    public java.util.List<VisScene> allLooks() {
        return session.looks();
    }

    @NonNull
    @Override
    public java.util.List<com.fadcam.vislab.model.VisPart> myParts() {
        return session.parts();
    }

    @NonNull
    @Override
    public java.util.List<PackLooks.Part> packParts() {
        return session.packParts();
    }

    @Override
    public void saveLayerAsPart(@NonNull com.google.gson.JsonObject layer) {
        VisScene s = scene();
        if (s == null) return;
        com.google.gson.JsonElement n = layer.get("name");
        String base = n != null && n.isJsonPrimitive() ? n.getAsString() : "My part";
        LookSheets.askName(this, getString(R.string.vl_room_part_title), base + " (" + s.name() + ")", getString(R.string.vl_room_part_save), name -> {
            session.savePart(layer, name, s);
            JoyToast.done(this, getString(R.string.vl_room_part_saved, name), android.widget.Toast.LENGTH_SHORT).show();
            panel.rebuild();
        });
    }

    /**
     * FX1-c: this look into a Studio project as a visualiser on its music (the top bar's Send to Studio and the look's
     * Use in Studio). Joybot asks which project; a project with no music gets the song playing here.
     */
    @Override
    public void useInStudio() {
        VisScene s = scene();
        if (s == null || joy == null) return;
        session.flush();
        com.fadcam.ui.faditor.roomsend.RoomSend.vislab(this, joy, s.id(), s.name(), song());
    }

    /** The song picker. */
    private void askForSong() {
        // audio/* already takes .mid / .midi / .kar where the phone knows them as audio/midi;
        // the rest are for providers that call a MIDI file something else (the file's own
        // first bytes decide what it really is, see MidiSource.isMidi).
        // Modules (.mod) are rarely typed as audio at all, hence octet-stream and audio/x-mod.
        pickSong.launch(new String[]{"audio/*", "audio/midi", "audio/x-midi", "application/x-midi",
                "audio/x-mod", "audio/mod", "application/octet-stream"});
    }

    /** "Pick a song" was asked for by Share a video: its card comes back once there is one. */
    private boolean shareAfterPick;

    /** The look and the song on screen as a video, made from here (owner's pick 4B, 12-23). */
    public void shareVideo() {
        session.flush();                                   // the look as it is now, for the export's own process
        ShareVideo.show(this, sharing);
    }

    private final ShareVideo.Room sharing = new ShareVideo.Room() {
        @Nullable @Override public String[] look() {
            VisScene s = scene();
            return s == null ? null : new String[]{s.id(), s.name()};
        }

        @Nullable @Override public com.fadcam.ui.faditor.roomsend.RoomSend.Song song() {
            return sourceKind == SRC_MIC ? null : new com.fadcam.ui.faditor.roomsend.RoomSend.Song(
                    ownSong() ? playingSong : null, DEMO, songName());
        }

        @Override public double songSeconds() {
            SoundSource s = source;
            return s instanceof SongPlayer ? ((SongPlayer) s).durationSec() : s instanceof MidiSource ? ((MidiSource) s).loopSeconds() : 0;
        }

        @Override public double songNow() {
            return source instanceof SongPlayer ? ((SongPlayer) source).nowSec() : 0;
        }

        @Override public void pickSong() {
            shareAfterPick = true;
            askForSong();
        }

        @Override public void demoSong() { useSource(SRC_DEMO, null); }

        @Override public void rest(boolean resting) {
            if (isFinishing() || isDestroyed()) return;
            sharingRest = resting;
            VisLabActivity.this.rest(resting || paused || !shown || turn().hushed());
        }
    };
    /** The look rests under the "Making your video" card. */
    private boolean sharingRest;
    /** Between onResume and onPause. */
    private boolean shown;

    private boolean ownSong() { return sourceKind == SRC_SONG && playingSong != null; }

    // ── for Joybot's hands (VisLabHands) ──

    /** What plays and whether it stands still; on the main thread. */
    static final class Heard {
        final int kind;
        @Nullable final Uri song;
        final boolean paused;

        Heard(int kind, @Nullable Uri song, boolean paused) {
            this.kind = kind;
            this.song = song;
            this.paused = paused;
        }

        @Override public String toString() { return kind + " " + (kind == SRC_SONG ? song : "") + " " + paused; }
    }

    static final int DEMO_SONG = SRC_DEMO, MICROPHONE = SRC_MIC, OWN_SONG = SRC_SONG;

    @NonNull
    Heard heard() { return new Heard(sourceKind, playingSong, paused); }

    /** Plays this, or stands still. Under Joybot's chat it waits for the room to show again. */
    void hear(@NonNull Heard h) {
        if (h.kind != sourceKind || h.kind == SRC_SONG && !java.util.Objects.equals(h.song, playingSong)) useSource(h.kind, h.song);
        if (paused != h.paused) setPaused(h.paused);
        if (!shown) {
            rest(true);
            turn().give();
        }
    }

    @NonNull
    com.fadcam.ui.faditor.roomsend.RoomSend.Song song() {
        return new com.fadcam.ui.faditor.roomsend.RoomSend.Song(ownSong() ? playingSong : null, DEMO, songName());
    }

    /** What Studio's sound lane reads: the song's own name, and "Your song" only when it has none. */
    @NonNull
    private String songName() {
        if (!ownSong()) return getString(R.string.room_send_demo_song);
        String name = com.fadcam.ui.studio.SourceName.of(this, playingSong.toString());
        return name != null ? name : getString(R.string.room_send_your_song);
    }

    @Override
    public void duplicateLook() {
        VisScene s = scene();
        if (s == null) return;
        LookSheets.askName(this, getString(R.string.vl_room_dup_title, s.name()), s.name() + " copy", getString(R.string.vl_room_dup_go),
                name -> session.duplicate(name, "Duplicate", null));
    }

    @Override
    public void renameLook() {
        VisScene s = scene();
        if (s == null) return;
        LookSheets.askName(this, getString(R.string.vl_room_rename_title, s.name()), s.name(), getString(R.string.vl_room_rename_go),
                name -> session.rename(s.id(), name, "Rename", null));
    }

    @Override
    public void revertLook() {
        VisScene s = scene();
        if (s == null) return;
        LookSheets.confirm(this, getString(R.string.vl_room_revert_title, s.name()),
                getString(R.string.vl_room_revert_body),
                getString(R.string.vl_room_revert_go), () -> session.revertToDefault(s.id(), "Revert to default", null));
    }

    @Override
    public void deleteLook() {
        VisScene s = scene();
        if (s == null) return;
        LookSheets.confirm(this, getString(R.string.vl_room_delete_title, s.name()),
                getString(R.string.vl_room_delete_body),
                getString(R.string.vl_room_delete_go), () -> session.deleteLook(s.id(), "Delete look", null));
    }

    @Override
    public void pickPicture(@NonNull com.google.gson.JsonObject layer) {
        pictureFor = layer;
        pickPicture.launch(new String[]{"image/*"});
    }

    /**
     * Words in a TextLab look (T15): pick the look (the one worn now is ticked), then type the words. The layer
     * keeps both, so the VisLab look carries them everywhere. One undo step.
     */
    @Override
    public void pickWordsLook(@NonNull com.google.gson.JsonObject layer) {
        com.google.gson.JsonElement img = layer.get("image");
        WordsPicture.Parsed now = WordsPicture.parse(img != null && img.isJsonPrimitive() ? img.getAsString() : null);
        com.fadcam.joyfolder.android.JoyFolderHome.io().execute(() -> {
            java.util.List<cc.joycreator.textlab.TextLookShelf.Item> looks =
                    new java.util.ArrayList<>(cc.joycreator.textlab.TextLookShelf.builtIn(this));
            looks.addAll(cc.joycreator.textlab.TextLookShelf.inFolder(this));
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                LookSheets.chooseTextLook(this, looks, now != null ? now.look.key : null, it -> {
                    String start = now != null ? now.words : it.look.optString("sample", "JOY");
                    LookSheets.askText(this, getString(R.string.vl_room_words_title, it.name), start, getString(R.string.vl_room_words_use), getString(R.string.vl_room_words_hint), words -> {
                        beginEdit("Words");
                        cc.joycreator.textlab.TitleLook t = cc.joycreator.textlab.TitleLook.of(it.key, it.name, it.look.toString());
                        layer.addProperty("image", WordsPicture.ref(words, t));
                        edited();
                        panel.rebuild();
                    });
                });
            });
        });
    }

    /**
     * The worn look's own sliders and colours (TX-02), TextLab's own panel in a sheet over the room: each slider or
     * colour change is one undo step, the words redraw as it moves, and the layer keeps the changes with its look.
     * "As it came" empties them (one step).
     */
    @Override
    public void wordsLookSliders(@NonNull com.google.gson.JsonObject layer) {
        com.google.gson.JsonElement img = layer.get("image");
        WordsPicture.Parsed now = WordsPicture.parse(img != null && img.isJsonPrimitive() ? img.getAsString() : null);
        if (now == null) return;
        cc.joycreator.textlab.TitleLook t = now.look.copy();
        String words = now.words;
        Runnable put = () -> {
            layer.addProperty("image", WordsPicture.ref(words, t));
            edited();
        };
        android.view.View[] knobs = new android.view.View[1];
        knobs[0] = cc.joycreator.textlab.LookKnobs.panel(this, t, new cc.joycreator.textlab.LookKnobs.Listener() {
            @Override
            public void begin(@NonNull String what) {
                beginEdit("Look slider: " + what);
            }

            @Override
            public void changed() {
                put.run();
            }
        });
        if (knobs[0] == null) {
            JoyToast.error(this, getString(R.string.vl_room_sliders_unavailable), android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        LookSheets.lookSliders(this, getString(R.string.vl_room_sliders_title, t.name), knobs[0], () -> {
            if (!cc.joycreator.textlab.LookKnobs.changed(t)) return;
            beginEdit("Look as it came");
            cc.joycreator.textlab.LookKnobs.reset(t);
            put.run();
            cc.joycreator.textlab.LookKnobs.refresh(knobs[0]);
        });
    }

    @Override
    public void pickVideo(@NonNull com.google.gson.JsonObject layer) {
        pictureFor = layer;   // a video is kept in the layer's picture, as a picture is (R12)
        pickPicture.launch(new String[]{"video/*"});
    }

    @Override
    public void pickSheet(@NonNull com.google.gson.JsonObject layer) {
        // Reading every project's sheets is slow: off the main thread, then the chooser.
        new Thread(() -> {
            List<SheetShelf.Entry> sheets = SheetShelf.list(this);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                com.google.gson.JsonElement now = layer.get("sheet");
                String nowId = now != null && now.isJsonObject() && now.getAsJsonObject().has("id")
                        ? now.getAsJsonObject().get("id").getAsString() : null;
                LookSheets.chooseSheet(this, sheets, nowId, pick -> {
                    if (pick == null) {
                        applySheet(layer, null);
                        return;
                    }
                    // The look keeps its own copy of the pictures, so deleting the project the
                    // sheet came from cannot take them away (audit XROOM-03). Files: off the
                    // main thread.
                    java.io.File home = new java.io.File(getFilesDir(), SheetCopies.FOLDER);
                    com.google.gson.JsonObject chosen = pick.sheet.deepCopy();
                    new Thread(() -> {
                        com.google.gson.JsonObject owned = SheetCopies.own(home, chosen);
                        runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) applySheet(layer, owned);
                        });
                    }, "VisSheetCopy").start();
                });
            });
        }, "VisSheetShelf").start();
    }

    /**
     * Looks saved before a look owned its sprite pictures (XROOM-03) still link into the project
     * the sheet came from. While that project is still here, give each such look its own copy,
     * once, quietly: the look shows exactly the same, so it is not an undo step.
     */
    private void ownOldSheets() {
        final List<com.google.gson.JsonObject> layers = new java.util.ArrayList<>();
        final List<com.google.gson.JsonObject> before = new java.util.ArrayList<>();
        final List<VisScene> owners = new java.util.ArrayList<>();
        for (VisScene s : session.looks()) {
            for (com.google.gson.JsonElement le : s.layers()) {
                if (!le.isJsonObject()) continue;
                com.google.gson.JsonElement se = le.getAsJsonObject().get("sheet");
                if (se == null || !se.isJsonObject()) continue;
                layers.add(le.getAsJsonObject());
                before.add(se.getAsJsonObject().deepCopy());
                owners.add(s);
            }
        }
        if (layers.isEmpty()) return;
        java.io.File home = new java.io.File(getFilesDir(), SheetCopies.FOLDER);
        new Thread(() -> {
            List<com.google.gson.JsonObject> after = new java.util.ArrayList<>();
            for (com.google.gson.JsonObject b : before) after.add(SheetCopies.own(home, b));
            runOnUiThread(() -> {
                boolean any = false;
                for (int i = 0; i < layers.size(); i++) {
                    com.google.gson.JsonObject a = after.get(i);
                    // Only where nothing changed meanwhile, and only when there was something to copy.
                    if (a == before.get(i) || !before.get(i).equals(layers.get(i).get("sheet"))) continue;
                    layers.get(i).add("sheet", a);
                    owners.get(i).touch();
                    any = true;
                }
                if (any) session.roomEdited();
            });
        }, "VisSheetCopyOld").start();
    }

    /** One undo step: the layer plays this sheet (null: the built-in one) from its first animation. */
    private void applySheet(@NonNull com.google.gson.JsonObject layer,
                            @Nullable com.google.gson.JsonObject sheet) {
        beginEdit("Sprite sheet");
        if (sheet == null) layer.remove("sheet");
        else layer.add("sheet", sheet);
        layer.remove("clip");
        edited();
        panel.rebuild();
    }

    // ------------------------------------------------------------------ sound

    /**
     * Where the song is, seconds, for words timed to it: the demo song's sample lyrics, or a MIDI
     * file's own lyrics (.kar); NaN for other sound (the words then run on the look's clock).
     */
    private double wordsSeconds() {
        SoundSource s = source;
        if (s == null) return Double.NaN;
        if (wordsFollowMidi && s instanceof MidiSource) return ((MidiSource) s).songSeconds();
        if (sourceKind != SRC_DEMO) return Double.NaN;
        long f = s.playheadFrame();
        return f < 0 ? Double.NaN : f / (double) Math.max(1, ring.sampleRate());
    }

    /** A MIDI file with lyrics sings them; any other sound keeps the demo lyrics, as before. */
    private void chooseWords(@NonNull SoundSource s) {
        List<WordFeed.Word> w = s instanceof MidiSource ? ((MidiSource) s).words() : null;
        if (w != null && !w.isEmpty()) {
            if (midiWords == null) midiWords = new WordFeed(this);
            midiWords.setWords(w, ((MidiSource) s).loopSeconds());
            view.renderer().setWords(midiWords);
            wordsFollowMidi = true;
        } else {
            view.renderer().setWords(demoWords);
            wordsFollowMidi = false;
        }
    }

    /** The recording playing, as looks made of a song read it; null for the microphone and a MIDI file. */
    @Nullable private SongAhead songAhead;

    private void forgetSong() {
        if (songAhead != null) songAhead.drop();
        songAhead = null;
    }

    private void useSource(int kind, @Nullable Uri song) {
        if (source != null) source.stop();
        source = null;
        forgetSong();
        SoundSource s;
        if (kind == SRC_MIC) s = new MicSource(ring);
        else if (kind == SRC_SONG && song != null) {
            // The file's own first bytes decide: a MIDI file, a tracker module (R13), or a recording.
            if (MidiSource.isMidi(this, song)) s = new MidiSource(ring, song);
            else if (com.fadcam.vislab.audio.ModSource.isMod(this, song)) s = new com.fadcam.vislab.audio.ModSource(ring, song);
            else s = SongPlayer.ofUri(ring, song);
        } else s = SongPlayer.ofAsset(ring, DEMO);
        if (s instanceof SongPlayer) {
            // A song that opens but cannot be decoded fails later, on its own thread: say so and
            // go back to the demo song, so the picture keeps moving (KNOWN-LAB-03).
            final SoundSource failing = s;
            final boolean demo = kind != SRC_SONG;
            ((SongPlayer) s).setOnFailed(() -> runOnUiThread(() -> {
                if (source != failing || isFinishing() || isDestroyed()) return;
                JoyToast.error(this, getString(demo ? R.string.vl_room_song_failed
                        : R.string.vl_room_song_unplayable), Toast.LENGTH_LONG).show();
                if (!demo) useSource(SRC_DEMO, null);
            }));
        }
        if (!s.start(this)) {
            JoyToast.error(this, getString(kind == SRC_MIC ? R.string.vl_room_mic_busy : R.string.vl_room_song_failed),
                    Toast.LENGTH_LONG).show();
            // What was playing has been stopped: the demo song takes over, as for a song that fails later.
            if (kind != SRC_DEMO) useSource(SRC_DEMO, null);
            else sources.setSelected(sourceKind);
            return;
        }
        source = s;
        sourceKind = kind;
        if (kind == SRC_SONG) playingSong = song;
        chooseWords(s);
        analyzer.setSource(s);
        // A look made of the song sees what is still to come, where the song is a recording.
        if (s instanceof SongPlayer) songAhead = new SongAhead(this, kind == SRC_SONG ? String.valueOf(song) : DEMO, (SongPlayer) s);
        view.renderer().setSongSource(songAhead);
        sources.setSelected(kind);
        setPaused(false);
    }

    /** The room's turn at the phone's sound: a call makes the song wait, another player pauses it. */
    private com.fadcam.vislab.audio.SoundTurn turn;

    private com.fadcam.vislab.audio.SoundTurn turn() {
        if (turn == null) turn = new com.fadcam.vislab.audio.SoundTurn(this, new com.fadcam.vislab.audio.SoundTurn.Listener() {
            @Override public void hush(boolean on) {
                if (!paused) rest(on);
            }

            @Override public void lost() {
                if (!isDestroyed() && !paused) setPaused(true);
            }
        });
        return turn;
    }

    /** The song and the picture stand still, or go on; what the person chose ({@link #paused}) stays. */
    private void rest(boolean p) {
        view.setPaused(p);
        if (source != null) source.setPaused(p);
    }

    /** Playing a song takes the phone's sound; listening to the room, or paused, leaves it to others. */
    private void takeTurn() {
        if (source != null && sourceKind != SRC_MIC) turn().take();
        else turn().give();
    }

    private void setPaused(boolean p) {
        paused = p;
        if (p) turn().give();
        else takeTurn();
        rest(p || sharingRest || turn().hushed());
        pauseBtn.setText(p ? "play_arrow" : "pause");   // icon ligature names, not words
        keepAwake(!p);
        if (panel != null) panel.refreshMusicDim();   // music-only knobs dim the moment it pauses
    }

    /** While the visualiser plays, the screen stays on (like a video); paused, it may sleep. */
    private void keepAwake(boolean on) {
        if (on) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    // ── TAB-1 K7b: Joybot's chat inside the room on a wide window ─────────────────────────────────────

    private FrameLayout roomRoot;
    private LinearLayout chromeBar;

    /**
     * The look stays whole under the see-through panel (it never shrinks); the top bar, the look strip and the knob
     * drawer move clear of it ({@link RoomPlace}), so every control stays in reach beside the chat.
     */
    private final com.fadcam.ui.faditor.ai.RoomChat roomChat = new com.fadcam.ui.faditor.ai.RoomChat(this,
            new com.fadcam.ui.faditor.ai.RoomChat.Room() {
                @Nullable @Override public View workArea() { return roomRoot; }

                @Override public boolean makeRoom(@NonNull int[] in) {
                    chatLeft = in[0];
                    chatRight = in[2];
                    chatBottom = in[3];
                    layoutRoom();   // the drawer moves in beside the chat, or stacks above it: the second panel (TAB-1 K7)
                    return true;
                }

                @Override public boolean stacksAboveBottomChat() { return true; }
            });

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        roomChat.onTouch(ev);   // any tap ends Joybot's hands-free listening
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        roomChat.onConfigurationChanged(c);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        roomChat.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        roomChat.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    @Override
    protected void onPause() {
        super.onPause();
        shown = false;
        roomChat.onPause();
        heroMotion.stop();
        LobbyHero.save(this, view, scene(), heroMotion);   // the lobby's Viz Lab hero shows where you left off
        rest(true);
        turn().give();
        session.flush();   // the app may be closed from here: keep every change now
    }

    @Override
    protected void onResume() {
        super.onResume();
        shown = true;
        roomChat.onResume();
        if (roomRoot != null) roomRoot.post(this::layoutRoom);
        com.fadcam.ui.faditor.ai.joybot.JoybotPulse.lightButton(joy, null, com.fadcam.ui.faditor.ai.joybot.IdeaEngine.Room.VISLAB);
        // HERO-1: the lobby hero keeps the last seconds of the picture as a sharp clip; the older small sheet is made
        // only for the person who chose the old lobby pictures.
        view.recordHero(true);
        if (com.fadcam.ui.lobby.hero.HeroPrefs.mode(this) == com.fadcam.ui.lobby.hero.HeroPick.Mode.CLASSIC) {
            heroMotion.start(view);
        }
        if (!paused) {
            takeTurn();
            rest(sharingRest || turn().hushed());
        }
    }

    @Override
    protected void onDestroy() {
        ShareVideo.leave(this);
        roomChat.onDestroy();
        // Its video decoders (R12) go with the room. Pictures is locked, so this cannot cut
        // into a frame the GL thread is still reading.
        if (pictures != null) pictures.release();
        session.unbind(this);
        if (source != null) source.stop();
        source = null;
        forgetSong();
        turn().give();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (roomChat.back()) return;   // Joybot's chat beside the look closes first
        if (drawerOpen) {
            setDrawer(false);
            return;
        }
        super.onBackPressed();
    }
}
