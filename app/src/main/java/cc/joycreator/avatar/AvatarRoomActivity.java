package cc.joycreator.avatar;


import com.fadcam.ui.dialogkit.JoyToast;
import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.TooltipCompat;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.file.CharacterDoc;
import cc.joycreator.avatar.file.CharacterOpen;
import cc.joycreator.avatar.file.CharacterStore;
import cc.joycreator.avatar.ui.LayersView;
import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.ui.PartsView;
import cc.joycreator.avatar.ui.PerformPanel;
import cc.joycreator.avatar.ui.RoomEdit;
import cc.joycreator.avatar.ui.RoomLook;
import cc.joycreator.avatar.ui.RoomMenu;
import cc.joycreator.avatar.ui.StageView;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.joyfolder.android.JoyFolderHome;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * Avatar Studio, the character room on the phone (AVA-1, slice 1; tasks/avatar/AVA_PHONE_SPEC.md part A).
 *
 * <p>Views, not Compose (spec call 1). So far: the top bar (Menu, the save dot), the stage, the panel with its header
 * and the four stages, and the Menu (open from the folder or a file, save into the Joy Creator folder). Cards, doors,
 * Perform and recording are filled in by the later steps of slice 1; a control appears only when it works (a dead knob
 * is worse than a missing one).</p>
 */
public final class AvatarRoomActivity extends Activity implements RoomMenu.Host, LayersView.Host, PartsView.Host, PerformPanel.Host, cc.joycreator.avatar.ui.LandmarksScreen.Host, cc.joycreator.avatar.ui.PinsLayer.Host, cc.joycreator.avatar.ui.BoxLayer.Host, cc.joycreator.avatar.ui.MotionSections.Host, cc.joycreator.avatar.ui.StanceCard.Host, cc.joycreator.avatar.ui.ReshapeLayer.Host, cc.joycreator.avatar.face.FacePinsLayer.Host, cc.joycreator.avatar.face.FacePinsSection.Host, cc.joycreator.avatar.ui.ShrugSections.Host, cc.joycreator.avatar.ui.LimbSections.Host, cc.joycreator.avatar.ui.ToneSections.Host {
    private static final String TAG = "AvatarRoom";
    private static final int REQ_OPEN = 41;
    private static final int REQ_PICTURES = 42;
    private static final int REQ_PSD = 43;
    private static final int REQ_UPDATE = 46;
    private static final int REQ_WHOLE = 47;
    private static final int REQ_SHEET = 48;
    private static final int REQ_RIDER = 50;
    private static final int REQ_MOUTHS = 57;
    private static final int REQ_LOOK = 51;
    private static final int REQ_BODY = 56;
    private static final int REQ_TONE = 52;
    private static final int REQ_ADD_PICTURES = 53;
    private static final int REQ_VOICE = 55;
    private static final int REQ_SCENEPIC = 49;               // pictures for a scene (slice 3)
    private String scenePicKind = "obj";

    /** The four stages, in the order the owner reads them (spec A2). The second one's word is one string. */
    static final int[] STAGE_NAMES = {
            R.string.avatar_stage_1, R.string.avatar_stage_2, R.string.avatar_stage_3, R.string.avatar_stage_4};
    private static final int[] STAGE_HOVER = {
            R.string.avatar_hover_stage_1, R.string.avatar_hover_stage_2, R.string.avatar_hover_stage_3, R.string.avatar_hover_stage_4};
    private static final int[] STAGE_ASKS = {
            R.string.avatar_ask_stage_1, R.string.avatar_ask_stage_2, R.string.avatar_ask_stage_3, R.string.avatar_ask_stage_4};

    private static volatile java.lang.ref.WeakReference<AvatarRoomActivity> current;

    /** The room on screen, or null (Joybot's hands call {@link AvatarRoom}, which asks here). */
    static AvatarRoomActivity current() {
        java.lang.ref.WeakReference<AvatarRoomActivity> r = current;
        return r == null ? null : r.get();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private float dp;
    private LinearLayout root;
    private StageView stage;
    private LinearLayout panel;
    private LinearLayout bottomRow;                      // holds the panel (and, on a tablet held upright, the rail beside it)
    private cc.joycreator.avatar.ui.LayersView rail;     // the tablet's rail: the layers, always there (spec A14)
    private cc.joycreator.avatar.ui.MapHeader headMap;   // the panel's head: body map, path, Layers, the four-way row, the card's shortcuts (items 17, 18)
    private LinearLayout railBox;                        // the tablet's rail: the layers
    private boolean tabletRail;

    /** The rail's layers and its body map follow the part in hand. */
    private void showRail(CharacterDoc d) {
        if (rail == null || d == null) return;
        rail.show(d, inHand);
    }

    @Override
    public cc.joycreator.avatar.ui.MapHeader panelHead() {
        return headMap;
    }

    @Override
    public void addArtFor(String zone) {
        addPictures();                                          // (they land in Extras; What is this? says what each is)
    }

    @Override
    public void openGround() {
        selectStage(2);                                         // Ground and walking lives on Motion's card
    }
    PartsView parts;
    PerformPanel performPanel;
    private volatile java.util.Map<String, Object> lastSignals;
    private cc.joycreator.avatar.perform.Walker walker;
    private org.json.JSONObject walkerDoc;
    private cc.joycreator.avatar.perform.Stick stick;
    private int frameNo;
    private android.media.MediaPlayer voicePlayer;                        // Voice file: a sound that plays while the mouth talks to it
    private float[] voiceOpen;
    private String[] voiceVis;
    private long voiceStart;
    private int voiceAsk;                                                 // counts what was asked of the voice file: an answer to an older question is dropped
    private com.fadcam.ui.faditor.waveform.PcmSidecar.Handle voicePcm;    // its sound, for the take's voice when a pass is recorded over it
    private int voiceFed = -1;                                            // how far a pass has it (-1: no pass yet)
    private double testMouth;                                          // Try: talk, on Set up
    private boolean lidsShown;                                         // Show the lids on the eye card (Set up): the invisible lids drawn as shapes
    private final double[] testLid = new double[3];                    // Try: relaxed, angry / sad, cheery on the eye card (Set up)
    private String testVis;                                            // Try a sound, on Set up
    private cc.joycreator.avatar.ui.LandmarksScreen landmarks;
    private cc.joycreator.avatar.ui.SolverStage glStage;
    private cc.joycreator.avatar.ui.SceneUi sceneUi;
    cc.joycreator.avatar.ui.SceneRoom sceneRoom;       // a scene in hand (slice 3, row 3)
    private boolean glWorks = true;
    private Object glPictures;
    private final java.util.Map<String, String> forced = new java.util.HashMap<>();
    private final cc.joycreator.avatar.ui.PinsLayer pins = new cc.joycreator.avatar.ui.PinsLayer(this);
    private final cc.joycreator.avatar.ui.BoxLayer box = new cc.joycreator.avatar.ui.BoxLayer(this);
    private final cc.joycreator.avatar.ui.ReshapeLayer reshapeLayer = new cc.joycreator.avatar.ui.ReshapeLayer(this);
    private boolean reshaping;
    private android.widget.FrameLayout panelBody;
    private com.fadcam.ui.faditor.avatar.MicVisemeSource mic;
    private static final int REQ_MIC = 44;
    private static final int REQ_CAMERA = 45;
    private static final int REQ_LIPCAL = 54;               // the microphone permission, asked from Lip match (P048)
    private com.fadcam.ui.faditor.avatar.face.FaceCapture faceCapture;
    // walk with your face (FaceWalk, its drawer) and toward the camera and away (DepthWalk): the face session's spots
    private final cc.joycreator.avatar.face.FaceWalk faceWalk = new cc.joycreator.avatar.face.FaceWalk();
    private cc.joycreator.avatar.face.FaceWalkDrawer faceWalkDrawer;
    private double[] bodyBox;                                   // the character's drawing at rest [x0, y0, x1, y1]
    private org.json.JSONObject maskSet;                        // the turning head (it may wear the face mask, FACE-2)
    // face pins in Set up (FACE-1): the section open, the point picked, the pin picked
    private boolean facePinsOpen;
    private int pendingPoint = -1;
    private String pickedPin;
    private final cc.joycreator.avatar.face.FacePinsLayer facePinsLayer = new cc.joycreator.avatar.face.FacePinsLayer(this);
    /** FACE-2: the face mask screen on the head's card (its own state; the room only lends it the stage, the pictures and undo). */
    private final cc.joycreator.avatar.face.FaceMaskRoom faceMask = new cc.joycreator.avatar.face.FaceMaskRoom(new cc.joycreator.avatar.face.FaceMaskRoom.Room() {
        @Override
        public android.content.Context context() {
            return AvatarRoomActivity.this;
        }

        @Override
        public CharacterDoc doc() {
            return character;
        }

        @Override
        public double[] matrix(String id) {
            return glStage.matrix(id);
        }

        @Override
        public cc.joycreator.avatar.solve.Pics pics() {
            return stage == null || stage.renderer() == null ? null : stage.renderer().pics();
        }

        @Override
        public void apply(int stepName, cc.joycreator.avatar.face.FaceMaskRoom.Change c) {
            final cc.joycreator.avatar.face.MaskModel.Sizes sz = faceMask.sizes();
            edit.apply(getString(stepName), d -> {
                org.json.JSONObject head = cc.joycreator.avatar.solve.MaskBend.headSet(d.json.optJSONObject("root"));
                if (head != null) c.run(head, sz);
            });
        }

        @Override
        public void force(String setId, String kidId) {
            tryDrawing(setId, kidId);
        }

        @Override
        public void refresh() {
            refreshPins();
            redraw();
            if (parts != null && character != null) parts.show(character, inHand, stageIndex);
        }

        @Override
        public void say(String s) {
            JoyToast.makeText(AvatarRoomActivity.this, s, Toast.LENGTH_SHORT).show();
        }

        @Override
        public void repaint() {
            stage.invalidate();
        }

        @Override
        public boolean cameraOn() {
            return inputs.faceOn();
        }

        @Override
        public void camera(boolean on) {                          // Test with your face: the room's own face camera, in Set up too
            if (!on) faceOff();
            else if (androidx.core.content.ContextCompat.checkSelfPermission(AvatarRoomActivity.this, android.Manifest.permission.CAMERA)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_CAMERA);
            else faceOn();
        }

        @Override
        public java.util.Map<String, double[]> faceRaw() {
            return inputs.faceOn() ? inputs.faceDrive().maskRaw() : null;
        }
    });
    private cc.joycreator.avatar.face.WalkerLegs legs;
    private cc.joycreator.avatar.perform.Walker legsOf;
    final Inputs inputs = new Inputs();
    /** AVA-j: pose keys on the take and saved looks (its own class; made with the stage). */
    cc.joycreator.avatar.ui.KeysLooks keysLooks;
    private boolean wasRecording;
    private boolean looping;
    private long lastFrameNs;
    /** Frames skipped because their time was not after the last one's (item 43; AvatarStillFramesTest logs it). */
    private int repeatedFrames;
    private LayersView layers;
    private TextView layersButton, undoButton, redoButton;
    private boolean showLayers;
    String inHand;
    RoomEdit edit;
    private boolean fromEdit;
    private final Runnable autosave = this::autosaveNow;
    private View saveDot;
    private final TextView[] stageTabs = new TextView[4];
    CharacterDoc character;
    /** The character's file in the Joy Creator folder; null for Topps (his copy is made on the first save). */
    private String characterPath;
    /** Where each character on this screen was saved, by the character's uid: a save finishing late never points another character at its file. */
    private final cc.joycreator.avatar.file.SaveLedger ledger = new cc.joycreator.avatar.file.SaveLedger();
    /** Saves that did not work. Kept while the app runs, so a character left unsaved is tried again when the room opens next. */
    private static final cc.joycreator.avatar.file.SaveTroubles<CharacterDoc> TROUBLES = new cc.joycreator.avatar.file.SaveTroubles<>();
    /** Files deleted a moment ago, while a save of them may still be in the queue behind it. Only the folder's thread touches it. */
    private static final java.util.Set<String> justDeleted = new java.util.HashSet<>();
    private static final long SAVE_AGAIN_MS = 10_000;
    private int sitting;                                              // counts who comes on the stage, so a save knows whether it is still the same visit
    private boolean paused;                                           // another screen is over the room, or it is closing
    private boolean doorPending;                                      // what the room was asked to open has not come yet
    private RoomState comingBack;                                     // Android closed the room behind a picker: the character is on its way back (null: it is here)
    private final java.util.ArrayList<Runnable> held = new java.util.ArrayList<>();   // answers that came before it was
    private View doorView;                                            // the pin wizard or the sheet cutter, while one is over the room
    private android.graphics.Bitmap doorBitmap;
    private int opening;                                              // counts the characters asked for, so a slow one never takes the place of a later one
    private int editStamp;                                            // counts the edits, so a save knows whether more came while it ran
    private int diveStamp;                                            // AVA-e: editStamp when a dive began (changed while worked on alone?)
    /** What is on the stage differs from what is in the folder. Nothing edits yet, so this stays false. */
    private boolean unsaved;
    /**
     * Lane F (checklist item 8): a character that came on the stage never saved and has not been edited since. Its dot stays the
     * pilot's faint "fresh" dot even when Export writes it to a file to work from: only a real edit turns the dot on. True from the
     * start: the room opens on Topps, loaded in onCreate, never saved and untouched.
     */
    private boolean fresh = true;
    /** {@link #fresh} as the character was opened: with every step undone it is that character again (the faint dot, checklist 8). */
    private boolean freshAtOpen = true;
    /** Perform is where Topps opens (spec A1): ready to play. */
    int stageIndex = 3;

    /** Every picker of this room opens through here: a phone with nothing to pick files with is told so (NoFilePicker). */
    @Override
    public void startActivityForResult(Intent intent, int requestCode, Bundle options) {
        try {
            super.startActivityForResult(intent, requestCode, options);
        } catch (android.content.ActivityNotFoundException e) {
            com.fadcam.ui.dialogkit.NoFilePicker.told(this, intent, requestCode, e);
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        dp = getResources().getDisplayMetrics().density;
        box.setTurnsAboutName(getString(R.string.avatar_turns_about));          // lane F, checklist 27
        current = new java.lang.ref.WeakReference<>(this);
        character = CharacterAssets.first(this);
        if (character == null) {
            JoyToast.error(this, R.string.avatar_cannot_open, Toast.LENGTH_LONG).show();
        }
        final RoomState was = RoomState.read(b);                    // Android closed the room behind another screen: as it was, not the door's again
        if (was != null) stageIndex = was.stage;
        build();
        selectStage(stageIndex);
        showCharacter();
        if (was != null && !was.door) {
            restore(was);
            return;
        }
        openDoor(getIntent());
        cc.joycreator.avatar.ui.FirstRunDoor.maybeShow(this, getIntent(), firstRun);   // AVA-i: Topps first, and the door, on the first visit
    }

    /** AVA-i: what the first-run door and Joybot's walk-through borrow (their own classes; every pick is one checked step). */
    private final cc.joycreator.avatar.ui.FirstRunDoor.Room firstRun = new cc.joycreator.avatar.ui.FirstRunDoor.Room() {
        @Override
        public CharacterDoc doc() {
            return character;
        }

        @Override
        public boolean step(String name, RoomEdit.Change change) {
            return edit != null && swapped(name, change);
        }

        @Override
        public RoomMenu.Host menu() {
            return AvatarRoomActivity.this;
        }
    };

    /**
     * The character the door asked for (cloud job 23: every door opens this room): a file in the folder, or a classic
     * Avatar Studio character, copied once into the folder and opened (the classic files stay as they were). Topps
     * stays on the stage until it is ready, and when it cannot be opened the room says so in one sentence.
     */
    private void openDoor(Intent i) {
        final RoomDoor door = RoomDoor.read(name -> i == null ? null : i.getStringExtra(name));
        if (door.kind == RoomDoor.Kind.TOPPS) return;
        if (door.kind == RoomDoor.Kind.NEW) {                   // the lobby's New: a new character, as the menu's Create new avatar
            newBlank();
            return;
        }
        keepWaiting();
        if (door.kind == RoomDoor.Kind.SCENE) {                 // a scene from the lobby or the Library: the room with it in hand
            doorPending = sceneRoom != null;
            if (sceneRoom != null) sceneRoom.open(door.where, () -> doorPending = false);
            return;
        }
        doorPending = true;
        final String backPng = i == null ? null : i.getStringExtra(cc.joycreator.avatar.intake.PartReturnSwap.EXTRA_ROOM_PNG);
        final cc.joycreator.avatar.intake.PartReturnSwap.Token backToken = cc.joycreator.avatar.intake.PartReturnSwap.parse(
                i == null ? null : i.getStringExtra(cc.joycreator.avatar.intake.PartReturnSwap.EXTRA_ROOM_TOKEN));   // AVA-k: a part painted in JoyBrush is on its way in
        final String againFile = i == null ? null : i.getStringExtra(cc.joycreator.avatar.intake.JoyBrushAvatarImportActivity.EXTRA_UPDATE);
        if (againFile != null) i.removeExtra(cc.joycreator.avatar.intake.JoyBrushAvatarImportActivity.EXTRA_UPDATE);   // (once: a rebuilt room must not take it in twice)
        JoyFolderHome.io().execute(() -> {
            String path = door.kind == RoomDoor.Kind.FOLDER ? cc.joycreator.avatar.file.RenamedFiles.now(this, door.where) : cc.joycreator.avatar.file.ClassicImport.open(this, door);
            CharacterDoc d = path == null ? null : CharacterStore.read(this, path);
            final CharacterDoc again = takeDrawingAgain(againFile);         // AVA-v: the same drawing sent from JoyBrush again
            final byte[] back = backPng == null ? null : cc.joycreator.avatar.intake.PartJoyBrush.takeCacheFile(this, backPng);
            final boolean asShipped = cc.joycreator.avatar.file.FreshMark.of(this, d);   // lane F, checklist 8
            main.post(() -> {
                doorPending = false;
                if (isFinishing()) return;
                if (d == null) {
                    JoyToast.error(this, R.string.avatar_cannot_open, Toast.LENGTH_LONG).show();
                    return;
                }
                adoptOpened(d, path, asShipped);
                showCharacter();
                if (door.kind != RoomDoor.Kind.FOLDER) setLayersShown(true);    // a classic character's parts are its layers: show them
                if (backToken != null) {                                        // AVA-k: the painting goes in as one undo step
                    i.removeExtra(cc.joycreator.avatar.intake.PartReturnSwap.EXTRA_ROOM_PNG);          // (a rebuilt room must not take it in twice)
                    i.removeExtra(cc.joycreator.avatar.intake.PartReturnSwap.EXTRA_ROOM_TOKEN);
                    partBack(backToken, back);
                }
                if (again != null) drawingAgain(again);
                String scene = i.getStringExtra(RoomDoor.EXTRA_SCENE_PATH);     // the lobby's door: the character, back in the scene it was left in
                if (scene != null && !scene.trim().isEmpty() && sceneRoom != null) sceneRoom.open(scene.trim());
            });
        });
    }

    /** AVA-v: the drawing sent again, read (and its cache file deleted) on the folder thread; null when there is none or it is not ours. */
    private CharacterDoc takeDrawingAgain(String file) {
        if (file == null) return null;
        try {
            java.io.File f = new java.io.File(file).getCanonicalFile();
            java.io.File parent = f.getParentFile();
            if (parent == null || !parent.equals(getCacheDir().getCanonicalFile())
                    || !f.getName().startsWith(cc.joycreator.avatar.intake.JoyBrushAvatarImportActivity.UPDATE_PREFIX)) return null;
            try {
                byte[] raw;
                try (InputStream in = new java.io.FileInputStream(f)) {
                    raw = readAll(in);
                }
                return cc.joycreator.avatar.file.CharacterOpen.read(new String(raw, java.nio.charset.StandardCharsets.UTF_8));
            } finally {
                if (!f.delete()) Log.w(TAG, "drawing update file not deleted");
            }
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "drawing sent again not read", e);
            return null;
        }
    }

    /** The drawing sent again, waiting for "Make a new one instead" (the update it made is the top undo step while it waits). */
    private CharacterDoc drawingAgain;

    /**
     * AVA-v: the same drawing sent from JoyBrush again goes into the character made from it: its pictures change, its bones, pins,
     * motion and settings stay. ONE undo step; the banner offers "Make a new one instead".
     */
    private void drawingAgain(CharacterDoc incoming) {
        final CharacterDoc now = character;
        if (now == null) return;
        org.json.JSONObject copy;
        cc.joycreator.avatar.intake.DrawingUpdate.Result r;
        try {
            copy = new org.json.JSONObject(now.json.toString());
            r = cc.joycreator.avatar.intake.DrawingUpdate.apply(copy, incoming.json);
        } catch (Exception | OutOfMemoryError e) {
            Log.w(TAG, "drawing update not made", e);
            JoyToast.error(this, R.string.avatar_drawing_again_failed, Toast.LENGTH_LONG).show();
            return;
        }
        final org.json.JSONObject fresh = copy;
        boolean ok = swapped(getString(R.string.avatar_step_drawing_again), d -> {
            d.json.put("root", fresh.getJSONObject("root"));
            d.json.put("pictures", fresh.getJSONObject("pictures"));
            if (fresh.has("triggers")) d.json.put("triggers", fresh.getJSONArray("triggers"));
        });
        if (!ok) {
            JoyToast.error(this, R.string.avatar_drawing_again_failed, Toast.LENGTH_LONG).show();
            return;
        }
        drawingAgain = incoming;
        String say = getString(R.string.avatar_drawing_again_done, now.name);
        if (r.resized) say += " " + getString(R.string.avatar_drawing_again_resized);
        JoyToast.done(this, say, Toast.LENGTH_LONG).action(getString(R.string.avatar_drawing_again_new), this::drawingAsNew).show();
    }

    /** "Make a new one instead": the update taken back (one Undo), and the drawing saved as a character of its own and opened. */
    private void drawingAsNew() {
        final CharacterDoc incoming = drawingAgain;
        drawingAgain = null;
        if (incoming == null || isFinishing()) return;
        if (!getString(R.string.avatar_step_drawing_again).equals(edit.undoName()) || !edit.undo()) {
            JoyToast.warn(this, R.string.avatar_drawing_again_moved_on, Toast.LENGTH_LONG).show();   // something else was done since
            return;
        }
        rebindCards();
        saveCurrent(rel -> JoyFolderHome.io().execute(() -> {
            incoming.json.remove("uid");                                    // a character of its own
            CharacterDoc mine = cc.joycreator.avatar.file.CharacterOpen.read(incoming.json.toString());
            if (mine != null) uidOf(mine);                                  // (its own, the same on the stage as in its file)
            final String path = mine == null ? null : CharacterStore.save(this, mine, null);
            main.post(() -> {
                if (isFinishing()) return;
                if (path == null) {
                    JoyToast.error(this, R.string.jb_avatar_not_saved, Toast.LENGTH_LONG).show();
                    return;
                }
                adopt(mine, path, false);
                showCharacter();
                JoyToast.done(this, R.string.avatar_drawing_again_made_new, Toast.LENGTH_LONG).show();
            });
        }));
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        openDoor(i);
    }

    private int px(float v) {
        return Math.round(v * dp);
    }

    private void build() {
        root = new LinearLayout(this);
        root.setBackgroundColor(Studio.GROUND);
        root.setFitsSystemWindows(true);

        LinearLayout left = new LinearLayout(this); // top bar + stage
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(buildTopBar(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(RoomLook.TOP_BAR_DP)));
        stage = new StageView(this);
        stage.setSelectionShown(stageIndex < 2);                     // (the room opens in Perform)
        stage.setHint(getString(R.string.avatar_hint_rest));
        android.widget.FrameLayout stageBox = new android.widget.FrameLayout(this);
        glStage = new cc.joycreator.avatar.ui.SolverStage(this);
        glStage.setMotionBlur(puppetBlur());                  // W1-P055: on unless the Menu's tick is cleared (built work is not hidden)
        glStage.setFailure(() -> {                             // the GPU drawing could not start: the stand-in draws instead
            glWorks = false;
            updateGl();
        });
        stageBox.addView(glStage, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stageBox.addView(stage, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stage.setGlBacked(true);
        // Motion and Perform: each finger takes what it lands on (a hand, a foot, the head; anywhere else the body), several at once
        stage.setFingers(new cc.joycreator.avatar.ui.LiveGrab(liveHost()));
        cc.joycreator.avatar.ui.SceneStage sceneGl = new cc.joycreator.avatar.ui.SceneStage(this);
        sceneRoom = new cc.joycreator.avatar.ui.SceneRoom(new cc.joycreator.avatar.ui.SceneRoom.Host() {
            @Override
            public android.content.Context ctx() {
                return AvatarRoomActivity.this;
            }

            @Override
            public cc.joycreator.avatar.ui.MapHeader panelHead() {
                return headMap;
            }

            @Override
            public void toast(String text) {
                JoyToast.makeText(AvatarRoomActivity.this, text, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void sceneShown(boolean shown) {
                glStage.setVisibility(shown ? View.GONE : View.VISIBLE);
                stage.setVisibility(shown ? View.GONE : View.VISIBLE);
                applyPanels();
                if (edit != null) paintUndo();                       // Undo and Redo follow the scene, or the character again
                if (sceneUi != null) sceneUi.roomChanged();
                paintTopName();                                      // the scene's name in the bar, or the character's again
            }

            @Override
            public void stageChosen(int idx) {
                if (idx != stageIndex) selectStage(idx);
            }

            @Override
            public void selectionChanged() {
                paintTopName();                                      // (the path tabs: the scene, then what is taken)
            }

            @Override
            public void historyChanged() {
                paintUndo();
                paintTopName();                                      // (a scene renamed: its name in the bar and the panel)
            }

            @Override
            public void saved() {
                if (sceneUi != null) sceneUi.refreshScenes();
            }

            @Override
            public void handLeaving() {                             // a pass in progress is the last one's: ended and kept on it
                if (wasRecording) endRecord();
            }

            @Override
            public void found(String uid, String path, String name) {
                if (!ledger.found(uid, path, name)) return;
                main.post(() -> {
                    if (characterPath != null || character == null || !uid.equals(uidOf(character))) return;
                    characterPath = ledger.pathOf(uid);
                    paintSaveDot();
                });
            }

            @Override
            public void notSaved(String name) {
                sayNotSaved(name, paused || isFinishing());
            }

            @Override
            public void handChanged(CharacterDoc d, Take take) {           // the performer works on this scene character now
                keepOutgoing();
                sitting++;
                character = d;
                characterPath = d == null ? null : ledger.pathOf(uidOf(d));       // one of yours is saved in its own file, a built-in one as a new file
                unsaved = false;
                // its own mark, not the last character's: undoing every step on it must not mark a changed one fresh (lane Q)
                fresh = d != null && d.json.optBoolean(cc.joycreator.avatar.file.FreshMark.KEY, false);
                showCharacter();
                inputs.recorder.setTake(take);
                applyPanels();
                paintTopName();
            }

            @Override
            public cc.joycreator.avatar.perform.TakeRecorder handRecorder() {
                return inputs.recorder;
            }

            @Override
            public cc.joycreator.avatar.perform.Walker walker() {
                return walker;
            }

            @Override
            public CharacterDoc walkIn() {                          // the character on the stage walks into a new scene (parity audit item 8)
                return character;
            }

            @Override
            public void divedIn(CharacterDoc d, String path, int idx) {     // AVA-e: one of the scene's characters, worked on alone
                if (character != null && d.json == character.json) d = character;    // (as it is after the last edit made in the scene)
                adopt(d, path, false);
                fresh = false;
                diveStamp = editStamp;
                showCharacter();
                glStage.setVisibility(View.VISIBLE);
                stage.setVisibility(View.VISIBLE);
                if (sceneUi != null) sceneUi.roomChanged();
                if (idx != stageIndex) selectStage(idx);
                else applyPanels();
                if (edit != null) paintUndo();                       // Undo and Redo walk the character's own history now
                paintTopName();                                      // its name in the bar; the path: the scene's tab, then the character's
            }

            @Override
            public cc.joycreator.avatar.ui.SceneRoom.Back diveOut() {    // AVA-e: back to the scene: the character as it is now, kept first
                CharacterDoc d = character;
                boolean changed = editStamp != diveStamp && (edit == null || !edit.atOpen());
                if (unsaved && d != null) saveCurrent(null);
                if (headMap != null) headMap.dive(null, null);
                return new cc.joycreator.avatar.ui.SceneRoom.Back(d, changed);
            }

            @Override
            public void pickPictures(String kind) {
                scenePicKind = kind;
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, "obj".equals(kind));
                try {
                    startActivityForResult(i, REQ_SCENEPIC);
                } catch (Exception e) {
                    Log.w(TAG, "no file picker", e);
                }
            }
        }, sceneGl);
        stageBox.addView(sceneRoom.stageView(), new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        stageBox.addView(buildStageTools(), new android.widget.FrameLayout.LayoutParams(px(44), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.TOP));
        // "Held pose": the room's chip, on (solid cyan, words cut out); a tap lets the character go back to standing
        heldChip = cc.joycreator.avatar.ui.RoomChip.make(this, getString(R.string.avatar_held_chip), true, getString(R.string.avatar_hover_held), v -> toggleHold());
        android.widget.FrameLayout.LayoutParams chipLp = new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(RoomLook.CHIP_H_DP), Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        chipLp.topMargin = px(8);
        stageBox.addView(heldChip, chipLp);
        paintStageAids();
        // the hint pill, top left of the stage (the pilot's #coach: 10 dp in, clear of the tools' column, 8 dp down)
        android.widget.FrameLayout.LayoutParams hl = new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.TOP);
        hl.setMarginStart(px(10));
        hl.setMarginEnd(px(54));
        hl.topMargin = px(8);
        stageBox.addView(buildHintPill(), hl);
        sceneUi = new cc.joycreator.avatar.ui.SceneUi(this, new cc.joycreator.avatar.ui.SceneHost(this, () -> stageIndex == 3, () -> character, this::characterName,
                () -> characterPath, () -> stage, () -> glStage, () -> selectStage(1)));      // the frame, the director's chair and the strip (slice 3)
        stageBox.addView(sceneUi, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        sceneUi.attachRoom(sceneRoom);
        stageFoot = new cc.joycreator.avatar.ui.StageFoot(this, footHost());     // lane F, checklist 28/29: the row on the picture
        stageBox.addView(stageFoot.view(), new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        keysLooks = new cc.joycreator.avatar.ui.KeysLooks(this, () -> character, inputs, (n, ch) -> edit != null && edit.apply(n, ch), this::commitTake);
        android.widget.FrameLayout.LayoutParams looksLp = new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.BOTTOM);
        looksLp.setMarginStart(px(10));
        looksLp.setMarginEnd(px(54));
        looksLp.bottomMargin = px(56);                         // (above the row on the picture)
        stageBox.addView(keysLooks.stageShelf(), looksLp);     // AVA-j: the saved looks, folded behind a caret (Perform only)
        final View looksShelf = keysLooks.stageShelf();
        sceneUi.onPlaced(() -> {                               // the director's strip along the foot: the looks move up above it, never over it
            int want = Math.max(px(56), sceneUi.stripLift() + px(8));
            if (looksLp.bottomMargin != want) {
                looksLp.bottomMargin = want;
                looksShelf.setLayoutParams(looksLp);
            }
        });
        left.addView(stageBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Studio.SURFACE);
        panel.addView(buildPanelHead(), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parts = new PartsView(this, this);
        layers = new LayersView(this, this);
        android.widget.FrameLayout body = new android.widget.FrameLayout(this);
        panelBody = body;
        body.addView(parts, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        performPanel = new PerformPanel(this, this);
        body.addView(performPanel, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        body.addView(layers, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        body.addView(sceneRoom.cardView(), new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        panel.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        rail = new cc.joycreator.avatar.ui.LayersView(this, this);
        railBox = new LinearLayout(this);
        railBox.setOrientation(LinearLayout.VERTICAL);
        railBox.setBackgroundColor(Studio.SURFACE);
        railBox.addView(rail, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        bottomRow = new LinearLayout(this);
        bottomRow.addView(panel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        root.addView(bottomRow);

        setContentView(root);
        applyOrientation(getResources().getConfiguration());
    }

    /** Portrait: stage above, panel below (never less than 44% to the stage). Landscape: panel on the right, 340 dp. */
    private void applyOrientation(Configuration cfg) {
        boolean land = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE;
        boolean tablet = cfg.smallestScreenWidthDp >= 600;
        root.setOrientation(land ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        View left = null;
        for (int i = 0; i < root.getChildCount() && left == null; i++) if (root.getChildAt(i) != bottomRow && root.getChildAt(i) != railBox) left = root.getChildAt(i);
        if (railBox.getParent() instanceof ViewGroup) ((ViewGroup) railBox.getParent()).removeView(railBox);
        railBox.setVisibility(tablet ? View.VISIBLE : View.GONE);
        tabletRail = tablet;
        // the rail (body map, path, layers, always there, 200 dp held upright and 220 dp sideways): beside the card below the stage, or at the far left; dp stay as drawn
        if (tablet && land) root.addView(railBox, 0, new LinearLayout.LayoutParams(px(220), ViewGroup.LayoutParams.MATCH_PARENT));
        else if (tablet) bottomRow.addView(railBox, 0, new LinearLayout.LayoutParams(px(200), ViewGroup.LayoutParams.MATCH_PARENT));
        if (parts != null && character != null) parts.show(character, inHand, stageIndex);     // (the card's map moves to the rail and back)
        if (land) {
            left.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            // a tablet gets a wider card (more columns, never bigger buttons: dp stay as drawn)
            bottomRow.setLayoutParams(new LinearLayout.LayoutParams(px(tablet ? 480 : 340), ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            left.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, tablet ? 0.6f : 0.52f));
            bottomRow.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, tablet ? 0.4f : RoomLook.PANEL_FRACTION));
        }
        if (character != null) showRail(character);
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        applyOrientation(c);
        roomChat.onConfigurationChanged(c);
    }

    /**
     * The top bar, as the pilot's #top (audit item 5): Menu, the save dot and the character's name (a tap renames it),
     * Undo, Redo, Export, and Joybot's orb at the right end. Panel grey with a hairline under it; round buttons 34 dp, dim ink.
     */
    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(px(10), 0, px(12), 0);
        GradientDrawable panelFill = new GradientDrawable();
        panelFill.setColor(Studio.PANEL);
        android.graphics.drawable.LayerDrawable ground = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                new android.graphics.drawable.ColorDrawable(Studio.LINE), panelFill});
        ground.setLayerInset(1, 0, 0, 0, Math.max(1, px(1)));        // the hairline under the bar (border-bottom: 1px var(--line))
        bar.setBackground(ground);
        int ib = px(RoomLook.TOP_BUTTON_DP);
        TextView menu = topButton("menu", getString(R.string.avatar_hover_menu));
        menu.setOnClickListener(v -> openMenu());
        bar.addView(menu, new LinearLayout.LayoutParams(ib, ib));
        // the name: the save dot (spec A2: never "saved" for a character nobody has saved) and the character's name; a tap renames
        LinearLayout nameBox = new LinearLayout(this);
        nameBox.setGravity(Gravity.CENTER_VERTICAL);
        nameBox.setPadding(px(8), 0, px(8), 0);
        TypedValue press = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, press, true)) nameBox.setBackgroundResource(press.resourceId);
        saveDot = new View(this);
        nameBox.addView(saveDot, new LinearLayout.LayoutParams(px(RoomLook.TOP_DOT_DP), px(RoomLook.TOP_DOT_DP)));
        topName = new TextView(this);
        topName.setTextColor(Studio.INK);
        topName.setTextSize(TypedValue.COMPLEX_UNIT_SP, RoomLook.TOP_NAME_SP);
        topName.setSingleLine(true);
        topName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        com.fadcam.ui.WordFit.bigWhenItFits(topName, 10f);
        com.fadcam.ui.type.Type.display(topName, com.fadcam.ui.type.Type.BOLD);
        // the whole name where the bar has room for it: the words come down to 11 sp before they end in dots ("New scene 1 · Topps"
        // in a phone's 126 dp, look ruling 12-11). The box takes the width the bar leaves, so the size can fit it.
        topName.setGravity(android.view.Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        nl.leftMargin = px(8);
        nameBox.addView(topName, nl);
        topName.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) v.post(this::paintTopName); });
        nameBox.setOnClickListener(v -> askRenameCharacter());
        topNameBox = nameBox;
        LinearLayout.LayoutParams nbl = new LinearLayout.LayoutParams(0, px(34), 1f);
        nbl.leftMargin = px(6);
        bar.addView(nameBox, nbl);
        paintSaveDot();
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(ib, ib);
        ul.leftMargin = px(6);
        undoButton = topButton("undo", getString(R.string.avatar_hover_undo_none));
        undoButton.setOnClickListener(v -> { if (sceneHistory()) sceneRoom.undo(false); else if (edit != null && edit.undo()) rebindCards(); });
        bar.addView(undoButton, ul);
        redoButton = topButton("redo", getString(R.string.avatar_hover_redo_none));
        redoButton.setOnClickListener(v -> { if (sceneHistory()) sceneRoom.undo(true); else if (edit != null && edit.redo()) rebindCards(); });
        bar.addView(redoButton, ul);
        // the export mark: Studio's own vector in the Avatar colour (spec A2)
        android.widget.ImageView export = new android.widget.ImageView(this);
        export.setImageResource(R.drawable.ic_export_studio);
        export.setColorFilter(Studio.ROOM_AVATAR);
        export.setPadding(px(6), px(6), px(6), px(6));
        TooltipCompat.setTooltipText(export, getString(R.string.avatar_hover_export));
        export.setContentDescription(getString(R.string.avatar_hover_export));
        export.setOnClickListener(v -> openExport());
        exportButton = export;
        LinearLayout.LayoutParams el = new LinearLayout.LayoutParams(px(40), px(40));
        el.leftMargin = px(6);
        bar.addView(export, el);
        // Joybot: his violet orb, 40 dp, at the bar's right end (#bjoy); his chat about this room, beside it on a tablet
        joy = new android.widget.ImageView(this);
        joy.setImageResource(R.drawable.joybot_neutral);
        joy.setBackgroundResource(R.drawable.joybot_orb);
        joy.setImageTintList(android.content.res.ColorStateList.valueOf(Studio.INK));
        joy.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        joy.setPadding(px(4), px(4), px(4), px(4));
        TooltipCompat.setTooltipText(joy, getString(R.string.avatar_hover_joybot));
        joy.setContentDescription(getString(R.string.avatar_hover_joybot));
        com.fadcam.ui.faditor.SheetKit.press(joy);
        com.fadcam.ui.lobby.arrival.JoybotOpen.markButton(joy);                   // big pop-ups: he flies out of here
        com.fadcam.ui.faditor.ai.RoomCard.give(com.fadcam.ui.faditor.ai.joybot.IdeaEngine.Room.AVATAR, tipRows);
        joy.setOnClickListener(v -> {                                            // his chat, the tips in it (BOT-g1)
            roomChat.open(v, new Intent(this, com.fadcam.ui.faditor.ai.ChatAssistantActivity.class)
                    .putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_ROOM, "AVATAR"), 0f);
            com.fadcam.ui.faditor.ai.joybot.JoybotPulse.breathe(v, false);
        });
        menuButton = menu;
        LinearLayout.LayoutParams jl = new LinearLayout.LayoutParams(px(RoomLook.TOP_JOYBOT_DP), px(RoomLook.TOP_JOYBOT_DP));
        jl.leftMargin = px(4);
        bar.addView(joy, jl);
        return bar;
    }

    private TextView topName;
    private View topNameBox;
    private android.widget.ImageView joy;
    private View menuButton;

    /** What Joybot's tips reach (lane G, checklist 7). */
    private final cc.joycreator.avatar.ui.JoybotTips.Host joybotTips = new cc.joycreator.avatar.ui.JoybotTips.Host() {
        @Override public void openMenu() { AvatarRoomActivity.this.openMenu(); }

        @Override public View menuButton() { return menuButton; }

        @Override public void selectStage(int index) { AvatarRoomActivity.this.selectStage(index); }

        @Override public void openPart(String id) { AvatarRoomActivity.this.openPart(id); }

        @Override public String roleId(String role) {
            String[] got = {null};
            if (character != null) character.walk((n, depth, p) -> { if (got[0] == null && role.equals(n.role)) got[0] = n.id; });
            return got[0];
        }

        @Override public boolean live() { return stageIndex >= 2; }

        @Override public android.content.Context room() { return AvatarRoomActivity.this; }

        @Override public cc.joycreator.avatar.ui.SceneRoom scenes() { return sceneRoom; }

        @Override public cc.joycreator.avatar.ui.SceneUi sceneUi() { return sceneUi; }
    };

    /** The tips as his chat shows them; what one does waits until the chat has gone. */
    private final com.fadcam.ui.faditor.ai.RoomCard.Rows tipRows = new com.fadcam.ui.faditor.ai.RoomCard.Rows() {
        @Override public CharSequence title(android.content.Context chat) { return getString(R.string.joybot_room_avatar); }

        @Override public View rows(android.content.Context chat, com.fadcam.ui.faditor.ai.RoomCard.Leave leave) {
            return cc.joycreator.avatar.ui.JoybotTips.rows(chat, joybotTips,
                    act -> leave.then(() -> com.fadcam.ui.faditor.ai.RoomCard.whenInFront(AvatarRoomActivity.this, act)));
        }
    };

    /** Joybot's chat inside the room where the window has a panel's place (a tablet), else his own screen. */
    private final com.fadcam.ui.faditor.ai.RoomChat roomChat = new com.fadcam.ui.faditor.ai.RoomChat(this,
            new com.fadcam.ui.faditor.ai.RoomChat.Room() {
                @Override public View workArea() { return root; }

                @Override public void afterStep() { rebindCards(); }
            });

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        roomChat.onTouch(ev);                                   // any tap ends Joybot's hands-free listening
        return super.dispatchTouchEvent(ev);
    }

    /** A top-bar round button: the pilot's .ib, 34 dp, dim ink (the stage's tools keep the brighter ink). */
    private TextView topButton(String ligature, String hover) {
        TextView t = roundButton(ligature, hover);
        t.setTextColor(Studio.INK_DIM);
        return t;
    }

    /** Another name for the character on the stage, one undo step; its file follows at the next save. */
    private void renameCharacter(String name) {
        if (name.isEmpty() || name.equals(character.name)) return;      // a step that changes nothing is no step
        edit.apply(getString(R.string.avatar_step_rename_character), d -> {
            d.json.put("name", name);
            org.json.JSONObject r = d.json.optJSONObject("root");
            if (r != null) r.put("name", name);                         // (as the pilot: the character and its top part)
        });
    }

    /** The name in the top bar: a tap renames the character, one undo step (the pilot's name button). */
    private void askRenameCharacter() {
        if (character == null || edit == null || (sceneRoom != null && sceneRoom.isOpen())) return;
        promptText(getString(R.string.avatar_card_rename_title), character.name, this::renameCharacter);
    }

    private void paintTopName() {
        if (topName == null) return;
        boolean inScene = sceneRoom != null && sceneRoom.isOpen();
        // in a scene: the scene's name, and who is in hand after a dot (the pilot's "Meadow · Topps")
        String scene = inScene && sceneRoom.scene() != null ? sceneRoom.scene().name() : null;
        String full = scene == null ? characterName() : sceneRoom.hand() != null ? scene + " · " + characterName() : scene;
        // the whole name or a shorter whole one, never dots (look ruling 12-11): on a phone's narrow bar the scene's name alone, as
        // the one in hand already has its own tab in the panel's head
        String shown = scene != null && sceneRoom.hand() != null && topNameSp(full) == 0 ? scene : full;
        float sp = topNameSp(shown);
        topName.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp == 0 ? 11 : sp);
        topName.setText(shown);
        if (headMap != null) headMap.dive(sceneRoom != null && sceneRoom.dive() != null && sceneRoom.scene() != null ? sceneRoom.scene().name() : null,
                () -> sceneRoom.toScene(stageIndex));                // AVA-e: worked on alone: the scene's tab with the chair, then the character's path
        if (headMap != null) headMap.scene(scene, scene == null ? null : sceneRoom.selectedName(), scene != null && sceneRoom.selected() != null, scene == null ? null : sceneRoom::putDown);                      // a scene in hand: its name with the director's chair in the panel head, not the character's (item 39)
        if (headMap != null && scene == null && parts != null && character != null) parts.show(character, inHand, stageIndex);   // (the path's first tab follows a rename)
        String s = getString(R.string.avatar_hover_rename_character);
        TooltipCompat.setTooltipText(topNameBox, s);
        topNameBox.setContentDescription(characterName() + ". " + s);
    }

    /**
     * The largest size from the top name's own (15 sp) down to 11 sp, a whole step at a time, at which {@code text} fits the bar's free
     * width; 0 = it does not fit even at 11. Before the first layout (no width yet) the name's own size.
     */
    private float topNameSp(String text) {
        int room = topName.getWidth() - topName.getPaddingLeft() - topName.getPaddingRight();
        if (room <= 0) return RoomLook.TOP_NAME_SP;
        android.text.TextPaint p = new android.text.TextPaint(topName.getPaint());
        for (float sp = RoomLook.TOP_NAME_SP; sp >= 11; sp -= 1) {
            p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics()));
            if (p.measureText(text) <= room) return sp;
        }
        return 0;
    }

    private TextView pickTool, lookTool, onionTool, holdTool, flipTool, meshTool, heldChip;
    private cc.joycreator.avatar.ui.StageFoot stageFoot;
    /** Hold this pose: the living pose kept as it was (null = not held). Onion skin: on or off. */
    private cc.joycreator.avatar.solve.Signals heldPose;
    private boolean onionOn;
    private boolean meshOn;                                     // AVA-p: the pilot's bend-mesh button
    private String meshSig;

    /** The stage tools, a column at the stage's right edge (36 dp round, grey; on = solid cyan): Fit, the selection look, Pick a piece. */
    private View buildStageTools() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(4), px(8), px(4), 0);
        TextView fit = roundButton("center_focus_strong", getString(R.string.avatar_hover_fit));
        fit.setBackground(veil());
        fit.setOnClickListener(v -> stage.fitToHand());
        lookTool = roundButton("highlight", getString(R.string.avatar_hover_look));
        lookTool.setBackground(veil());
        lookTool.setOnClickListener(v -> {
            int i = stage.cycleLook();
            JoyToast.makeText(this, getResources().getStringArray(R.array.avatar_looks)[i], Toast.LENGTH_SHORT).show();
        });
        pickTool = roundButton("touch_app", getString(R.string.avatar_hover_pick));
        pickTool.setOnClickListener(v -> {
            boolean on = !stage.picking();
            stage.setPicking(on, id -> {
                stage.setPicking(false, null);
                paintPickTool();
                inHand(id);
            });
            paintPickTool();
        });
        onionTool = roundButton("layers", getString(R.string.avatar_hover_onion));
        onionTool.setOnClickListener(v -> toggleOnion());
        holdTool = roundButton("pause_circle", getString(R.string.avatar_hover_hold));
        holdTool.setOnClickListener(v -> toggleHold());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(RoomLook.TOP_BUTTON_DP), px(RoomLook.TOP_BUTTON_DP));
        lp.bottomMargin = px(6);                                    // (#tools: 34 dp round, 6 dp apart)
        col.addView(fit, lp);
        meshTool = roundButton("grid_on", getString(R.string.avatar_hover_mesh));   // AVA-p: the pilot's second button, on every stage
        meshTool.setOnClickListener(v -> {
            meshOn = !meshOn;
            paintStageAids();
            paintMesh();
        });
        col.addView(meshTool, lp);
        col.addView(lookTool, lp);
        col.addView(pickTool, lp);
        col.addView(onionTool, lp);
        flipTool = roundButton("flip", getString(R.string.avatar_hover_flip));   // AVA-p: the pilot's Perform column ends with Flip ("Turn the whole character around")
        flipTool.setBackground(veil());
        flipTool.setOnClickListener(v -> {
            inputs.setFlip(!inputs.flip());
            paintStageAids();
        });
        col.addView(holdTool, lp);
        col.addView(flipTool, lp);
        paintStageAids();
        return col;
    }

    /** The stage tools' ground, as the pilot's #tools .ib: the see-through panel grey (55%) with a faint white rim, round. */
    private GradientDrawable veil() {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor((0x8C << 24) | (Studio.SURFACE & 0xFFFFFF));
        g.setStroke(Math.max(1, px(1)), 0x0FFFFFFF);
        return g;
    }

    private void paintAid(TextView b, boolean on) {
        if (on) {                                                       // on: solid cyan, the icon cut out of it
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Studio.ARMED);
            b.setBackground(g);
        } else b.setBackground(veil());
        b.setTextColor(on ? Studio.GROUND : Studio.INK);
    }

    private void hover(TextView b, String s) {
        TooltipCompat.setTooltipText(b, s);
        b.setContentDescription(s);
    }

    /** Onion skin belongs to Set up and Arrange; Hold this pose to Motion and Perform (and stays while a pose is held, so it can be let go). */
    private void paintStageAids() {
        if (onionTool == null) return;
        // AVA-p: as the pilot's column, Set up and Arrange have the selection tools (look, pick a piece, onion skin), Motion and Perform only
        // Fit and Hold (the selection is not shown there, so its look and pick did nothing), and Perform adds Flip
        lookTool.setVisibility(cc.joycreator.avatar.ui.StageTools.look(stageIndex) ? View.VISIBLE : View.GONE);
        pickTool.setVisibility(cc.joycreator.avatar.ui.StageTools.pick(stageIndex) ? View.VISIBLE : View.GONE);
        flipTool.setVisibility(cc.joycreator.avatar.ui.StageTools.flip(stageIndex) ? View.VISIBLE : View.GONE);
        onionTool.setVisibility(cc.joycreator.avatar.ui.StageTools.onion(stageIndex) ? View.VISIBLE : View.GONE);
        holdTool.setVisibility(stageIndex >= 2 || heldPose != null ? View.VISIBLE : View.GONE);
        paintAid(onionTool, onionOn);
        meshTool.setVisibility(cc.joycreator.avatar.ui.StageTools.mesh(stageIndex) ? View.VISIBLE : View.GONE);
        paintAid(meshTool, meshOn);
        hover(meshTool, getString(stageIndex < 2 ? R.string.avatar_hover_mesh : R.string.avatar_hover_mesh_live));
        paintAid(holdTool, heldPose != null);
        hover(onionTool, getString(onionOn ? R.string.avatar_hover_onion_off : R.string.avatar_hover_onion));
        hover(holdTool, getString(heldPose != null ? R.string.avatar_hover_held : R.string.avatar_hover_hold));
        if (heldChip != null) heldChip.setVisibility(heldPose != null ? View.VISIBLE : View.GONE);
        if (keysLooks != null) keysLooks.stageShown(stageIndex == 3 && (sceneRoom == null || !sceneRoom.isOpen()));   // AVA-j
    }

    private void toggleOnion() {
        onionOn = !onionOn;
        if (onionOn && cc.joycreator.avatar.ui.StageAids.onionSet(character == null ? null : character.json.optJSONObject("root"), inHand) == null) {
            JoyToast.selectFirst(this, R.string.avatar_onion_nothing, Toast.LENGTH_SHORT).show();   // (it stays on: pick a part and it shows)
        }
        paintStageAids();
    }

    private void toggleHold() {
        if (heldPose != null) {
            heldPose = null;
            paintStageAids();
            return;
        }
        if (lastLive == null) return;
        heldPose = cc.joycreator.avatar.ui.StageAids.hold(lastLive);
        if (stageIndex >= 2) selectStage(0);                   // as the pilot does: frozen, then straight to Set up to mend a pin or a joint
        paintStageAids();
        JoyToast.done(this, R.string.avatar_held_now, Toast.LENGTH_LONG).show();
    }

    private void paintPickTool() {
        boolean on = stage.picking();
        if (on) {                                                       // on: solid cyan, the icon cut out of it (the owner's rule)
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(Studio.ARMED);
            pickTool.setBackground(g);
        } else pickTool.setBackground(veil());
        pickTool.setTextColor(on ? Studio.GROUND : Studio.INK);
    }

    /** The export sheet (slice 2's RoomExportSheet): the character is saved first, so the file it works from is current. */
    /** Export was tapped and the character's file is on its way: the icon rests dimmed, and further taps wait with it. */
    private boolean exportWaits;
    private View exportButton;

    private void openExport() {
        openExport(false);
    }

    private void openExport(boolean share) {
        if (sceneRoom != null && sceneRoom.isOpen()) {                       // a scene in hand exports as a scene
            sceneRoom.exportSheet();
            return;
        }
        if (character == null) return;
        if (exportWaits) return;                                // (its file is still being written: a second tap would open a second sheet)
        exportWaits = true;
        if (exportButton != null) exportButton.setAlpha(0.45f);
        final java.util.Map<String, Object> sig = lastSignals;
        final String snap = share ? character.json.toString() : null, from = characterPath, called = character.name;    // (taken now, on this thread)
        saveCurrent(rel -> {
            exportWaits = false;
            if (exportButton != null) exportButton.setAlpha(1f);
            if (isFinishing()) return;
            if (rel == null && share) {                         // no folder to save in: the copy can still go, whole (nothing to film from)
                cc.joycreator.avatar.file.CharacterSend.send(this, () -> new org.json.JSONObject(snap), from,
                        cc.joycreator.avatar.file.CharacterShare.fileName(called));
                return;
            }
            if (rel == null) {
                sayCannotSave();
                return;
            }
            cc.joycreator.avatar.studio.RoomExportSheet.show(this, rel, characterName(), sig, share);
        });
    }

    private void paintSaveDot() {
        // the pilot's dot (al-app.js saveState): faint grey = fresh, nothing changed yet (a file Export wrote to work from
        // does not count); the room's own gradient = saved; amber = changes not kept yet
        boolean faint = fresh || (!unsaved && characterPath == null);   // (fresh while unsaved: undone to as opened, the file being put back)
        boolean saved = !faint && characterPath != null && !unsaved;
        GradientDrawable g = saved
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{Studio.ROOM_AVATAR, Studio.ROOM_AVATAR_DEEP})
                : new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        if (!saved) g.setColor(faint ? Studio.INK_FAINT : Studio.CAREFUL);
        saveDot.setBackground(g);
        paintTopName();
        String s = getString(faint ? R.string.avatar_hover_fresh : saved ? R.string.avatar_hover_saved : R.string.avatar_hover_not_saved);
        TooltipCompat.setTooltipText(saveDot, s);
        saveDot.setContentDescription(s);
    }

    /**
     * The panel's head (audit items 17, 18; the pilot's #panelhead): the small body map at the left; beside it the path as slanted tabs
     * with the Layers button at the row's end, the four-way row under it, and the card's shortcuts under that. A hairline under it.
     */
    private View buildPanelHead() {
        headMap = new cc.joycreator.avatar.ui.MapHeader(this);
        // Layers: the pilot's .chip.lay, its picture only (32 x 30); ON = solid cyan with the picture cut out
        layersButton = cc.joycreator.avatar.ui.RoomChip.make(this, "", false, getString(R.string.avatar_hover_layers), v -> setLayersShown(!showLayers), R.drawable.av_ic_layers);
        // centred: no words, so the start padding puts the 15 dp picture in the middle of the 32 dp button
        layersButton.setCompoundDrawablePadding(0);
        layersButton.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        layersButton.setPaddingRelative(Math.round((32 - cc.joycreator.avatar.ui.RoomChip.ICON_DP) / 2f * dp), 0, 0, 0);
        headMap.setTrailing(layersButton);
        headMap.setRail(buildStageRow());
        android.graphics.drawable.GradientDrawable fill = new android.graphics.drawable.GradientDrawable();
        fill.setColor(Studio.PANEL);
        android.graphics.drawable.LayerDrawable ground = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                new android.graphics.drawable.ColorDrawable(Studio.LINE), fill});
        ground.setLayerInset(1, 0, 0, 0, Math.max(1, px(1)));             // (#panelhead border-bottom: 1px var(--line))
        headMap.setBackground(ground);
        setLayersShown(false);
        return headMap;
    }

    private void setLayersShown(boolean on) {
        showLayers = on;
        layersButton.setSelected(on);                                        // (the picture cuts out to the ground colour when ON)
        cc.joycreator.avatar.ui.RoomAnim.pill(layersButton, px(16), on ? Studio.ARMED : Studio.RAISED, on ? Studio.GROUND : Studio.INK_DIM);   // eases .15 s
        String lh = getString(on ? R.string.avatar_hover_layers_back : R.string.avatar_hover_layers);
        TooltipCompat.setTooltipText(layersButton, lh);
        layersButton.setContentDescription(lh);
        if (headMap != null) headMap.layersLine(on ? getString(R.string.avatar_layers_line) : null);   // AVA-q: the pilot's Layers head line
        hintSig = null;                                                      // (the pill says Layers' line, or the part's again)
        applyPanels();
        refreshPins();
        updateGl();
    }

    private boolean panelsShownOnce;

    /** Layers when asked for; otherwise the performer's panel on Motion and Perform, the parts card on the first two. */
    private void applyPanels() {
        if (layers == null || parts == null || performPanel == null) return;
        if (headMap != null) headMap.railOnly(stageIndex == 3);           // Perform: only the four-way row, the take bar under it, as the pilot's
        if (stageIndex == 3 && showLayers) {                             // Perform has no Parts | Layers switch: however the room got here (a
            setLayersShown(false);                                       // character opened from the Menu while on Perform), show Perform's
            return;                                                      // controls, never the Layers list with no way back (setLayersShown runs this again)
        }
        boolean matching = landmarks != null && landmarks.isOpen();
        boolean inScene = sceneRoom != null && sceneRoom.isOpen();         // a scene in hand has its own cards
        boolean perform = !showLayers && !matching && (inScene ? stageIndex == 3 && sceneRoom.hand() != null : stageIndex >= 2);
        View[] panels = {layers, parts, performPanel, sceneRoom != null ? sceneRoom.cardView() : null, landmarks != null ? landmarks.view() : null};
        boolean[] shown = {showLayers && !matching && !inScene, !showLayers && !matching && !perform && !inScene, perform,
                inScene && !matching && !perform, matching};
        for (int i = 0; i < panels.length; i++) {
            View v = panels[i];
            if (v == null) continue;
            boolean comes = shown[i] && v.getVisibility() != View.VISIBLE;
            v.setVisibility(shown[i] ? View.VISIBLE : View.GONE);
            if (comes && panelsShownOnce) cc.joycreator.avatar.ui.RoomAnim.fadeIn(v, cc.joycreator.avatar.ui.RoomMotion.STATE_MS);   // a new panel fades in, never a jump cut
        }
        panelsShownOnce = true;
        if (glStage != null) updateGl();
    }

    /** The four-way row (the pilot's .rail): a raised track, fully round, 2 dp in; each way 36 dp high, 12.5 sp semibold. */
    private LinearLayout buildStageRow() {
        LinearLayout row = new LinearLayout(this);
        int in = px(2);
        row.setPadding(in, in, in, in);
        GradientDrawable track = new GradientDrawable();
        track.setColor(Studio.RAISED);
        track.setCornerRadius(px(999));
        row.setBackground(track);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(STAGE_NAMES[i]);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, RoomLook.RAIL_SP);
            com.fadcam.ui.type.Type.body(t, com.fadcam.ui.type.Type.SEMIBOLD);
            t.setSingleLine(true);
            TooltipCompat.setTooltipText(t, getString(STAGE_HOVER[i]));
            t.setContentDescription(getString(STAGE_HOVER[i]));
            t.setOnClickListener(v -> selectStage(idx));
            if (getResources().getConfiguration().fontScale > 1.1f) t.setPadding(px(3), 0, px(3), 0);
            com.fadcam.ui.WordFit.bigWhenItFits(t, 11f);   // "Arrange" and "Motion" ran into each other
            stageTabs[i] = t;
            row.addView(t, new LinearLayout.LayoutParams(0, px(36), 1f));
        }
        return row;
    }

    /** Chosen = solid cyan with the label punched out to the ground colour; the rest grey (rule: ON = solid cyan). */
    // ── Set up: the pins of the part in hand ──────────────────────────────────────────────────────

    @Override
    public CharacterDoc doc() {
        return character;
    }

    @Override
    public String inHand() {
        return inHand;
    }

    @Override
    public cc.joycreator.avatar.ui.PoseRenderer renderer() {
        return stage.renderer();
    }

    @Override
    public void movePin(String nodeId, String path, float x, float y) {
        edit.apply(getString(R.string.avatar_step_move_pin), d -> {
            if (cc.joycreator.avatar.ui.BodyPins.move(d, nodeId, path, x, y)) return;   // Chest, Size, Ground write their own fields (item 21)
            org.json.JSONObject j = d.find(nodeId).json;
            org.json.JSONObject at = j;
            for (String part : path.split("\\.")) at = at.getJSONObject(part);          // "limb.foot.heel", "pick.restAt", "swing.tip"...
            if (path.equals("limb.a")) {                                              // one shoulder for all: it moves on every drawing of the limb
                final org.json.JSONObject[] set = {null};
                d.walk((q, depth, parent) -> {
                    if (q.id.equals(nodeId) && parent != null) set[0] = parent.json;
                });
                if (set[0] != null && cc.joycreator.avatar.file.LimbOps.isLimb(set[0])) {
                    cc.joycreator.avatar.file.LimbOps.moveShoulderAll(set[0], nodeId, x, y);
                    return;
                }
            }
            at.put("x", x);
            at.put("y", y);
        });
    }

    /** Pins show on Set up for the part in hand, unless the landmarks screen has the stage. */
    private void refreshPins() {
        if (stage == null || (landmarks != null && landmarks.isOpen())) return;
        boolean on = inHand != null && !showLayers;
        boolean whole = inHand == null && !showLayers && stageIndex == 0 && character != null;   // the whole character: its body pins (item 21)
        if (faceMask.isOpen() && stageIndex == 0 && !showLayers) {   // FACE-2: the face mask has the stage while it is open
            stage.setLandmarks(faceMask.layer());
            return;
        }
        stage.setLandmarks(whole ? (facePinsOpen ? facePinsLayer : pins)
                : on && stageIndex == 0 ? (facePinsOpen ? facePinsLayer : posingShape() != null || talkingPins() ? reshapeLayer : pins) : on && stageIndex == 1 ? (reshaping ? reshapeLayer : box) : null);
    }

    // ── The limb card (PARITY rows 7, 8, 10, 11, 12, 26) ─────────────────────────────────────────

    private boolean movingWholeLimb;

    @Override
    public void limbEdit(String stepName, String setId, cc.joycreator.avatar.ui.LimbSections.Edit e) {
        edit.apply(stepName, d -> {
            CharacterDoc.Node n = d.find(setId);
            if (n == null) throw new org.json.JSONException("no such limb");
            e.run(d.json, n.json);
        });
        if (character != null && inHand != null && character.find(inHand) == null) inHand = null;   // the limb was removed
        afterLimbEdit();
    }

    private void afterLimbEdit() {
        if (stage != null) stage.setSelected(inHand);
        if (layers != null) layers.show(character, inHand);
        showRail(character);
        parts.show(character, inHand, stageIndex);
        refreshPins();
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    @Override
    public boolean movingWhole() {
        return movingWholeLimb;
    }

    @Override
    public void moveWhole(boolean on) {
        movingWholeLimb = on;
        refreshPins();
        if (stage != null) stage.invalidate();
        parts.show(character, inHand, stageIndex);
    }

    @Override
    public void moveWhole(String setId, float dx, float dy) {
        edit.apply(getString(R.string.avatar_step_move_limb), d -> cc.joycreator.avatar.file.LimbOps.shift(d.find(setId).json, dx, dy));
    }

    @Override
    public void flipLimb(String setId, String kidId) {
        edit.apply(getString(R.string.avatar_step_flip_limb), d -> cc.joycreator.avatar.file.LimbOps.flip(d.find(kidId).json));
        parts.show(character, inHand, stageIndex);
    }

    @Override
    public void openPart(String id) {
        if (id == null || character == null || character.find(id) == null) return;
        movingWholeLimb = false;
        inHand = null;                                         // inHand(id) toggles: start from none so it always opens
        inHand(id);
    }

    @Override
    public void mend(String setId, String kidId) {
        tryKid(setId, kidId);
        selectStage(0);
    }

    @Override
    public void tryKid(String setId, String kidId) {
        parts.setTrying(kidId);
        tryDrawing(setId, kidId);
        parts.show(character, inHand, stageIndex);
    }

    private String riderFor, lookFor;

    @Override
    public void partEdit(String stepName, String nodeId, cc.joycreator.avatar.ui.LimbSections.Edit e) {
        edit.apply(stepName, d -> {
            CharacterDoc.Node n = d.find(nodeId);
            if (n == null) throw new org.json.JSONException("no such part");
            e.run(d.json, n.json);
        });
        afterLimbEdit();
    }

    @Override
    public double[] bounds(String id) {
        CharacterDoc.Node k = character == null ? null : character.find(id);
        cc.joycreator.avatar.ui.PoseRenderer r = stage == null ? null : stage.renderer();
        return k == null || r == null ? null : r.restBounds(k);
    }

    @Override
    public void changePicture(String lookId) {
        lookFor = lookId;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(i, REQ_LOOK);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    @Override
    public void addRider(String setId) {
        riderFor = setId;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(i, REQ_RIDER);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    private String bodyFor, bodyView;

    /** AVA-d: the body's further angle by picture. Asks for the picture; {@link #bodyDoor} puts it in. */
    @Override
    public void addBodyAngle(String setId, String view) {
        bodyFor = setId;
        bodyView = view;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(i, REQ_BODY);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    /** Reads the body picture (kept up to 1024 px: a body is big), then adds it as an angle in ONE undo step; BodyViews places it. */
    private void bodyDoor(final Uri uri) {
        final String setId = bodyFor, view = bodyView;
        if (setId == null || view == null) return;
        JoyFolderHome.io().execute(() -> {
            String url = null;
            int w = 0, h = 0;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    byte[] raw = readAll(in);
                    android.graphics.Bitmap b = com.fadcam.ui.faditor.util.ArtReader.readTrimmed(raw, 1024);
                    if (b != null) {
                        ByteArrayOutputStream png = new ByteArrayOutputStream();
                        b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
                        url = "data:image/png;base64," + android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP);
                        w = b.getWidth();
                        h = b.getHeight();
                        b.recycle();
                    }
                }
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "body picture not read", e);
            }
            final String dataUrl = url;
            final int fw = w, fh = h;
            main.post(() -> {
                if (isFinishing() || character == null) return;
                if (dataUrl == null) {
                    JoyToast.error(this, R.string.avatar_no_pictures, Toast.LENGTH_LONG).show();
                    return;
                }
                final String[] made = {null};
                boolean ok = edit.apply(getString(R.string.avatar_step_body_add), d -> {
                    double[] ref = cc.joycreator.avatar.file.BodyViews.restingSize(d.json, setId);
                    if (ref == null) ref = pictureSize(d.json, cc.joycreator.avatar.file.BodyViews.restingPicture(d.json, setId));
                    made[0] = cc.joycreator.avatar.file.BodyViews.addAngle(d.json, setId, view, null, fw, fh, dataUrl, ref, new java.util.Random());
                    if (made[0] == null) throw new org.json.JSONException("that way already has a drawing");
                });
                if (ok && made[0] != null) {
                    afterLimbEdit();
                    JoyToast.makeText(this, R.string.avatar_body_added, Toast.LENGTH_LONG).show();
                } else {
                    JoyToast.warn(this, R.string.avatar_body_add_taken, Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    /** The size a look's drawing takes up in the character (the file's "fine" entry, else its own pixels), or null. */
    private static double[] roomOf(org.json.JSONObject doc, String lookId) {
        org.json.JSONObject look = cc.joycreator.avatar.file.PartOps.find(doc.optJSONObject("root"), lookId), art = look == null ? null : cc.joycreator.avatar.file.PartOps.pictureOf(look);
        String img = art == null ? null : art.optString("img");
        org.json.JSONObject fine = doc.optJSONObject("fine");
        org.json.JSONArray wh = fine == null || img == null ? null : fine.optJSONArray(img);
        return wh != null && wh.optDouble(0) > 0 && wh.optDouble(1) > 0 ? new double[]{wh.optDouble(0), wh.optDouble(1)} : pictureSize(doc, img);
    }

    /** The pixel size of a picture kept in the file as a data URL, or null (a path, or not readable). */
    private static double[] pictureSize(org.json.JSONObject doc, String img) {
        org.json.JSONObject pics = doc.optJSONObject("pictures");
        String u = pics == null || img == null ? null : pics.optString(img, null);
        int comma = u == null || !u.startsWith("data:") ? -1 : u.indexOf(',');
        if (comma < 0) return null;
        try {
            byte[] raw = android.util.Base64.decode(u.substring(comma + 1), android.util.Base64.DEFAULT);
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
            return o.outWidth > 0 && o.outHeight > 0 ? new double[]{o.outWidth, o.outHeight} : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void riderDoor(final Uri uri) {
        pictureDoor(uri, false);
    }

    /** Reads a picture the person chose (shrunk to 256 px) and puts it in as what a limb carries, or as a new picture of a look. */
    private void pictureDoor(final Uri uri, final boolean look) {
        final String setId = look ? lookFor : riderFor;
        if (setId == null) return;
        JoyFolderHome.io().execute(() -> {
            String url = null, name = getString(R.string.avatar_rider_name);
            int w = 0, h = 0;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    byte[] raw = readAll(in);
                    // a hand or a thing to hold is small; a look's new picture keeps its edges: it goes where the old one was
                    android.graphics.Bitmap b = look ? com.fadcam.ui.faditor.util.ArtReader.read(raw, 256) : com.fadcam.ui.faditor.util.ArtReader.readTrimmed(raw, 256);
                    if (b != null) {
                        ByteArrayOutputStream png = new ByteArrayOutputStream();
                        b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
                        url = "data:image/png;base64," + android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP);
                        w = b.getWidth();
                        h = b.getHeight();
                        b.recycle();
                    }
                }
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "rider picture not read", e);
            }
            final String dataUrl = url, nm = name;
            final int fw = w, fh = h;
            main.post(() -> {
                if (isFinishing() || character == null) return;
                if (dataUrl == null) {
                    JoyToast.error(this, R.string.avatar_no_pictures, Toast.LENGTH_LONG).show();
                    return;
                }
                if (look) {
                    edit.apply(getString(R.string.avatar_step_change_picture), d -> {
                        if (!cc.joycreator.avatar.file.PartOps.changePicture(d.json, setId, fw, fh, dataUrl, roomOf(d.json, setId), new java.util.Random()))
                            throw new org.json.JSONException("no picture in this look");
                    });
                    afterLimbEdit();
                    return;
                }
                final String[] made = {null};
                boolean ok = edit.apply(getString(R.string.avatar_step_add_rider), d -> made[0] = cc.joycreator.avatar.file.LimbOps.addRider(d.json, setId, nm, fw, fh, dataUrl, new java.util.Random()));
                if (ok && made[0] != null) {
                    JoyToast.makeText(this, R.string.avatar_rider_added, Toast.LENGTH_LONG).show();
                    openPart(made[0]);
                }
            });
        });
    }

    // ── Colour sets (PARITY row 14) ────────────────────────────────────────────────────────────

    private String toneTrying;
    private double toneAmt = 1;
    private boolean tonePicking;

    private void refreshTone() {
        java.util.Map<String, Double> m = new java.util.HashMap<>();
        if (toneTrying != null && character != null && cc.joycreator.avatar.file.Tone.find(character.json, toneTrying) != null) m.put(toneTrying, toneAmt);
        glStage.setTones(m);
        parts.show(character, inHand, stageIndex);
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    @Override
    public void toneEdit(String stepName, cc.joycreator.avatar.ui.ToneSections.Edit e) {
        edit.apply(stepName, d -> e.run(d.json));
        refreshTone();
    }

    @Override
    public String toneTrying() {
        return toneTrying;
    }

    @Override
    public double toneAmount() {
        return toneAmt;
    }

    @Override
    public void toneTry(String idOrNull) {
        toneTrying = idOrNull;
        toneAmt = 1;
        stopTonePick();
        refreshTone();
    }

    @Override
    public void toneAmount(double v) {
        toneAmt = v;
        java.util.Map<String, Double> m = new java.util.HashMap<>();
        if (toneTrying != null) m.put(toneTrying, v);
        glStage.setTones(m);
    }

    @Override
    public void toneAddByHand() {
        if (character == null) return;
        final int n = character.json.optJSONArray("palettes") == null ? 0 : character.json.optJSONArray("palettes").length();
        promptText(getString(R.string.avatar_tone_name_title), getString(R.string.avatar_tone_name_default, n + 1), name -> {
            final String[] made = {null};
            edit.apply(getString(R.string.avatar_step_tone_add), d -> made[0] = cc.joycreator.avatar.file.Tone.add(d.json, name, null, new java.util.Random()).getString("id"));
            toneTrying = made[0];
            toneAmt = 1;
            refreshTone();
        });
    }

    @Override
    public void toneRename(String id) {
        cc.joycreator.avatar.file.CharacterDoc d0 = character;
        org.json.JSONObject p = d0 == null ? null : cc.joycreator.avatar.file.Tone.find(d0.json, id);
        if (p == null) return;
        promptText(getString(R.string.avatar_tone_name_title), p.optString("name"), name -> {
            edit.apply(getString(R.string.avatar_step_tone_rename), d -> cc.joycreator.avatar.file.Tone.rename(d.json, id, name));
            refreshTone();
        });
    }

    @Override
    public boolean tonePicking() {
        return tonePicking;
    }

    private void stopTonePick() {
        if (!tonePicking) return;
        tonePicking = false;
        stage.setPicking(false, null);
        paintPickTool();
    }

    /** The ARGB pixels (every 2nd row and column) of every drawing shown at or under this part. */
    private java.util.List<int[]> artPixels(cc.joycreator.avatar.file.CharacterDoc.Node from) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        cc.joycreator.avatar.ui.PoseRenderer r = stage == null ? null : stage.renderer();
        if (r == null || !(r.pics() instanceof cc.joycreator.avatar.solve.BitmapPics) || from == null) return out;
        final cc.joycreator.avatar.solve.BitmapPics pics = (cc.joycreator.avatar.solve.BitmapPics) r.pics();
        collectArt(from, pics, out);
        return out;
    }

    private static void collectArt(cc.joycreator.avatar.file.CharacterDoc.Node n, cc.joycreator.avatar.solve.BitmapPics pics, java.util.List<int[]> out) {
        if (n.hidden) return;
        if ("art".equals(n.type)) {
            android.graphics.Bitmap b = pics.bitmap(n.img);
            if (b == null) return;
            int w = Math.max(1, b.getWidth() / 2), h = Math.max(1, b.getHeight() / 2);
            android.graphics.Bitmap s = android.graphics.Bitmap.createScaledBitmap(b, w, h, false);
            int[] px = new int[w * h];
            s.getPixels(px, 0, w, 0, 0, w, h);
            if (s != b) s.recycle();
            out.add(px);
        }
        for (cc.joycreator.avatar.file.CharacterDoc.Node k : n.kids) collectArt(k, pics, out);
    }

    /** Pick on the picture / Another colour: the next tap on the character gives the main colour of the drawing under the finger. */
    @Override
    public void tonePick(String id, int stop) {
        if (tonePicking) {
            stopTonePick();
            refreshTone();
            return;
        }
        tonePicking = true;
        JoyToast.makeText(this, R.string.avatar_tone_tap, Toast.LENGTH_SHORT).show();
        stage.setPicking(true, nodeId -> {
            tonePicking = false;
            stage.setPicking(false, null);
            paintPickTool();
            java.util.List<double[]> pk = cc.joycreator.avatar.file.Tone.peaks(artPixels(character == null ? null : character.find(nodeId)));
            if (pk.isEmpty()) {
                JoyToast.selectFirst(this, R.string.avatar_tone_grey, Toast.LENGTH_LONG).show();
                refreshTone();
                return;
            }
            final double hue = pk.get(0)[0];
            edit.apply(getString(stop < 0 ? R.string.avatar_step_tone_another : R.string.avatar_step_tone_pick), d -> {
                org.json.JSONObject p = cc.joycreator.avatar.file.Tone.find(d.json, id);
                if (p == null) throw new org.json.JSONException("no such colour set");
                if (stop < 0) cc.joycreator.avatar.file.Tone.addStop(p, hue);
                else cc.joycreator.avatar.file.Tone.setStop(p.getJSONArray("stops").getJSONObject(stop), "from", hue);
            });
            refreshTone();
        });
        paintPickTool();
    }

    @Override
    public void toneFromPicture() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(i, REQ_TONE);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    private void toneDoor(final Uri uri) {
        final java.util.List<int[]> art = artPixels(character == null ? null : character.root);
        JoyFolderHome.io().execute(() -> {
            int[] px = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    byte[] raw = readAll(in);
                    android.graphics.Bitmap b = com.fadcam.ui.faditor.util.ArtReader.read(raw, 400);
                    if (b != null) {
                        px = new int[b.getWidth() * b.getHeight()];
                        b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
                        b.recycle();
                    }
                }
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "colour picture not read", e);
            }
            final int[] pic = px;
            main.post(() -> {
                if (isFinishing() || character == null) return;
                org.json.JSONArray stops = null;
                try {
                    stops = pic == null ? null : cc.joycreator.avatar.file.Tone.fromPictures(art, pic);
                } catch (org.json.JSONException e) {
                    Log.w(TAG, "colours not paired", e);
                }
                if (pic == null) {
                    JoyToast.error(this, R.string.avatar_tone_unreadable, Toast.LENGTH_LONG).show();
                    return;
                }
                if (stops == null || stops.length() == 0) {
                    JoyToast.warn(this, R.string.avatar_tone_none, Toast.LENGTH_LONG).show();
                    return;
                }
                final org.json.JSONArray found = stops;
                final int n = character.json.optJSONArray("palettes") == null ? 0 : character.json.optJSONArray("palettes").length();
                final String[] made = {null};
                edit.apply(getString(R.string.avatar_step_tone_picture), d -> made[0] = cc.joycreator.avatar.file.Tone.add(d.json, getString(R.string.avatar_tone_name_default, n + 1), found, new java.util.Random()).getString("id"));
                toneTrying = made[0];
                toneAmt = 1;
                refreshTone();
            });
        });
    }

    // ── Arrange: reshape with pins ────────────────────────────────────────────────────────────────

    @Override
    public boolean reshaping() {
        return reshaping && inHand != null;
    }

    /** The picture shows the shape being made (this stance's, or the standing one) at full while reshaping. */
    private void pushShapes() {
        java.util.Map<String, java.util.Map<String, Double>> m = new java.util.HashMap<>();
        CharacterDoc.Node n = (reshaping || posingShape() != null) && inHand != null && character != null ? character.find(inHand) : null;
        if (n != null) m.put(n.id, cc.joycreator.avatar.file.Reshape.weights(n.json, poseId()));
        glStage.setShapes(m);
    }

    /** The part whose pins Joybot was just told about: on Set up they show with their numbers and names until another part or stage is picked. */
    private String talkPins;

    private boolean talkingPins() {
        if (talkPins == null || stageIndex != 0 || !talkPins.equals(inHand) || character == null || posingShape() != null || poseJson() != null) return false;
        CharacterDoc.Node n = character.find(talkPins);
        return n != null && cc.joycreator.avatar.file.ShapeOps.hasPins(n.json) && cc.joycreator.avatar.file.Reshape.fixShape(n.json, null) != null;
    }

    private void showPins(String id) {
        if (stageIndex != 0 || (landmarks != null && landmarks.isOpen())) return;
        if (posingShape != null) poseShape(null);
        if (!id.equals(inHand)) inHand(id);
        facePinsOpen = false;                                    // (the pins of the face would cover the ones talked about)
        talkPins = id;
        refreshPins();
        paintHint();
    }

    @Override
    public boolean dropsPins() {
        return !talkingPins();
    }

    /** Set up's Shapes (PARITY row 16): the named shape of the part in hand whose pins are on the picture, or null. */
    private String posingShape;

    @Override
    public String posingShape() {
        return posingShape != null && inHand != null && stageIndex == 0 ? posingShape : null;
    }

    private boolean hasShape(String nodeId, String shapeId) {
        CharacterDoc.Node n = nodeId == null || character == null ? null : character.find(nodeId);
        org.json.JSONArray all = n == null ? null : n.json.optJSONArray("shapes");
        for (int i = 0; all != null && i < all.length(); i++) if (all.optJSONObject(i) != null && shapeId.equals(all.optJSONObject(i).optString("id"))) return true;
        return false;
    }

    @Override
    public void poseShape(String shapeId) {
        posingShape = shapeId;
        pushShapes();
        refreshPins();
    }

    @Override
    public void askName(String title, String initial, java.util.function.Consumer<String> then) {
        promptText(title, initial, then);
    }

    @Override
    public void askNameOrNone(String title, String initial, java.util.function.Consumer<String> then) {
        promptText(title, initial, true, then);
    }

    @Override
    public void reshape(boolean on) {
        if (on && inHand != null) {
            CharacterDoc.Node n = character.find(inHand);
            if (n == null) return;
            final String pid = poseJson() == null ? null : poseEdit;
            edit.apply(getString(R.string.avatar_step_reshape_on), d -> {
                org.json.JSONObject nn = d.find(inHand).json;
                cc.joycreator.avatar.file.Reshape.on(nn, pid == null ? null : cc.joycreator.avatar.file.Stances.find(d.json, pid));
            });
        }
        reshaping = on;
        pushShapes();
        refreshPins();
        parts.show(character, inHand, stageIndex);
    }

    /** Leave reshaping (the part in hand, the stance or the stage changed). */
    private void stopReshape() {
        if (!reshaping && posingShape == null) return;
        reshaping = false;
        posingShape = null;
        pushShapes();
    }

    @Override
    public void reshapeAction(String what) {
        if (inHand == null) return;
        final String pid = poseJson() == null ? null : poseEdit;
        final String id = inHand;
        if (what.equals("removeLast")) edit.apply(getString(R.string.avatar_step_reshape_remove), d -> cc.joycreator.avatar.file.Reshape.removePin(d.find(id).json, pid));
        else edit.apply(getString(R.string.avatar_step_reshape_again), d -> cc.joycreator.avatar.file.Reshape.startAgain(d.find(id).json, pid));
    }

    @Override
    public String poseId() {
        if (posingShape() != null) return cc.joycreator.avatar.file.Reshape.SHAPE + posingShape;      // posing a named shape: the reshape works in it
        return poseJson() == null ? null : poseEdit;
    }

    @Override
    public double[] matrix(String id) {
        return glStage.matrix(id);
    }

    @Override
    public void live(String nodeId, String pinId, double x, double y) {
        try {
            cc.joycreator.avatar.file.Reshape.dragTo(character.find(nodeId).json, poseId(), pinId, x, y);
        } catch (org.json.JSONException e) {
            Log.w(TAG, "live reshape refused", e);
            return;
        }
        redraw();
    }

    @Override
    public void restore(String nodeId, String pinId, org.json.JSONArray oldOffset) {
        final String pid = poseId();
        try {
            org.json.JSONObject fs = cc.joycreator.avatar.file.Reshape.fixShape(character.find(nodeId).json, pid);
            org.json.JSONObject dd = fs == null ? null : fs.optJSONObject("d");
            if (dd != null) {
                if (oldOffset == null) dd.remove(pinId);
                else dd.put(pinId, oldOffset);
            }
        } catch (org.json.JSONException e) {
            Log.w(TAG, "reshape put-back refused", e);
        }
        redraw();
    }

    @Override
    public void commit(String nodeId, String pinId, double x, double y, org.json.JSONArray oldOffset) {
        final String pid = poseId();
        restore(nodeId, pinId, oldOffset);                       // put the live offset back so the step starts from what was there
        edit.apply(getString(R.string.avatar_step_reshape_pin), d -> cc.joycreator.avatar.file.Reshape.dragTo(d.find(nodeId).json, pid, pinId, x, y));
    }

    @Override
    public void drop(String nodeId, double x, double y) {
        final String pid = poseId();
        edit.apply(getString(R.string.avatar_step_reshape_drop), d -> cc.joycreator.avatar.file.Reshape.dropPin(d.find(nodeId).json, pid, x, y, (nid, px, py, w) -> glStage.warpAt(nid, px, py, w)));
    }

    @Override
    public void say(int string) {
        JoyToast.makeText(this, string, Toast.LENGTH_SHORT).show();
    }

    // ── Motion: values of the part in hand and of the character ────────────────────────────────────

    @Override
    public CharacterDoc.Node inHandNode() {
        return character == null || inHand == null ? null : character.find(inHand);
    }

    @Override
    public cc.joycreator.avatar.ui.MotionSections.Host motion() {
        return this;
    }

    private static org.json.JSONObject walkTo(org.json.JSONObject root, String[] parts, int upTo) throws org.json.JSONException {
        org.json.JSONObject o = root;
        for (int i = 0; i < upTo; i++) {
            org.json.JSONObject next = o.optJSONObject(parts[i]);
            if (next == null) {
                next = new org.json.JSONObject();
                o.put(parts[i], next);
            }
            o = next;
        }
        return o;
    }

    /** Sets {@code path} (dotted; a number picks an item of a list, "links.0.amt") to a value. */
    private static void setPath(org.json.JSONObject root, String path, Object value) throws org.json.JSONException {
        String[] parts = path.split("\\.");
        Object cur = root;
        for (int i = 0; i < parts.length - 1; i++) {
            if (cur instanceof org.json.JSONArray) cur = ((org.json.JSONArray) cur).get(Integer.parseInt(parts[i]));
            else {
                org.json.JSONObject o = (org.json.JSONObject) cur;
                Object next = o.opt(parts[i]);
                if (next == null) {
                    next = new org.json.JSONObject();
                    o.put(parts[i], next);
                }
                cur = next;
            }
        }
        String last = parts[parts.length - 1];
        if (cur instanceof org.json.JSONArray) ((org.json.JSONArray) cur).put(Integer.parseInt(last), value);
        else ((org.json.JSONObject) cur).put(last, value);
    }

    @Override
    public void roundHead(String nodeId, String action, String stepName) {
        edit.apply(stepName, d -> {
            org.json.JSONObject hd = d.find(nodeId).json;
            if (action.equals("off")) {
                if (hd.optJSONObject("ball") != null) hd.getJSONObject("ball").put("on", false);
            } else if (action.equals("on") && hd.optJSONObject("ball") != null) {
                hd.getJSONObject("ball").put("on", true);
            } else if (!cc.joycreator.avatar.file.Ball.guess(d.json, hd, stanceBounds2(d))) {
                throw new org.json.JSONException("no head drawing to make round");
            } else hd.getJSONObject("ball").put("on", true);
        });
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    @Override
    public void setValue(String nodeId, String path, Object value, String stepName) {
        edit.apply(stepName, d -> setPath(nodeId == null ? d.json : d.find(nodeId).json, path, value));
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    @Override
    public void setMany(String stepName, java.util.List<Object[]> items) {
        edit.apply(stepName, d -> {
            for (Object[] it : items) setPath(it[0] == null ? d.json : d.find((String) it[0]).json, (String) it[1], it[2]);
        });
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    @Override
    public void addLink(String nodeId, org.json.JSONObject link) {
        edit.apply(getString(R.string.avatar_step_add_follow), d -> {
            org.json.JSONObject j = d.find(nodeId).json;
            org.json.JSONArray l = j.optJSONArray("links");
            if (l == null) j.put("links", l = new org.json.JSONArray());
            l.put(link);
            if (j.optJSONObject("pivot") == null && !"art".equals(j.optString("type"))) {         // a part that moves needs a point to turn and resize about
                double[] b = stage.renderer() == null ? null : stage.renderer().restBounds(d.find(nodeId));
                if (b != null) j.put("pivot", new org.json.JSONObject().put("x", (b[0] + b[2]) / 2).put("y", (b[1] + b[3]) / 2));
            }
        });
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    @Override
    public void removeLink(String nodeId, int index) {
        edit.apply(getString(R.string.avatar_step_remove_follow), d -> {
            org.json.JSONArray l = d.find(nodeId).json.optJSONArray("links");
            if (l != null && index >= 0 && index < l.length()) l.remove(index);
        });
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    @Override
    public void makeSwing(String nodeId, String kind) {
        guessPins(nodeId, "swing:" + kind);
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    @Override
    public void blinkNow() {
        inputs.blinkNow(System.currentTimeMillis());
    }

    @Override
    public void holdBlink(boolean on) {
        inputs.blinkHold(on);
    }

    @Override
    public boolean blinkHeld() {
        return inputs.blinkHeld();
    }

    /** The eyes drawn at this angle (an eye that has any drawing showing now), by id. */
    private java.util.List<String> eyesHere() {
        final java.util.List<String> ids = new java.util.ArrayList<>();
        final cc.joycreator.avatar.ui.PoseRenderer r = stage == null ? null : stage.renderer();
        if (r == null || character == null) return ids;
        character.walk((n, d, p) -> {
            if (("eyeL".equals(n.role) || "eyeR".equals(n.role)) && !"art".equals(n.type) && r.shown(n).size() > 1) ids.add(n.id);
        });
        return ids;
    }

    @Override
    public int blinkOffPx() {
        final cc.joycreator.avatar.ui.PoseRenderer r = stage == null ? null : stage.renderer();
        if (r == null || character == null) return 0;
        java.util.List<org.json.JSONObject> eyes = new java.util.ArrayList<>();
        for (String id : eyesHere()) eyes.add(character.find(id).json);
        double far = 0;
        for (cc.joycreator.avatar.file.BlinkCentre.Off o : cc.joycreator.avatar.file.BlinkCentre.worth(eyes, r.pics())) far = Math.max(far, Math.abs(o.dx));
        return (int) Math.round(far);
    }

    @Override
    public void centreBlink() {
        final cc.joycreator.avatar.ui.PoseRenderer r = stage == null ? null : stage.renderer();
        if (r == null || character == null) return;
        final java.util.List<String> ids = eyesHere();
        edit.apply(getString(R.string.avatar_step_centre_blink), d -> {
            java.util.List<org.json.JSONObject> eyes = new java.util.ArrayList<>();
            for (String id : ids) eyes.add(d.find(id).json);
            cc.joycreator.avatar.file.BlinkCentre.centre(cc.joycreator.avatar.file.BlinkCentre.worth(eyes, r.pics()));
        });
        JoyToast.done(this, R.string.avatar_blink_centred, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void addLids(String mode) {
        final cc.joycreator.avatar.ui.PoseRenderer r = stage == null ? null : stage.renderer();
        if (r == null || character == null) return;
        final cc.joycreator.avatar.solve.Pics pics = r.pics();
        final int[] made = {0};
        edit.apply(getString(R.string.avatar_step_add_lids), d -> made[0] = cc.joycreator.avatar.file.Lids.add(d.json.getJSONObject("root"), pics, new cc.joycreator.avatar.ui.LidStore(d.json), mode));
        if (made[0] == 0) Toast.makeText(this, R.string.avatar_no_eyes_for_lids, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void showLids(boolean on) {
        lidsShown = on;
        pushShownLids();
        if (parts != null && character != null) parts.show(character, inHand, stageIndex);   // (the chip lights)
    }

    @Override
    public boolean lidsShown() {
        return lidsShown;
    }

    /** Hands the solver every lid of the character to draw (the pilot's app.show), or none. */
    private void pushShownLids() {
        java.util.Map<String, Boolean> m = new java.util.HashMap<>();
        if (lidsShown && character != null) character.walk((n, d, p) -> {
            if ("lidU".equals(n.role) || "lidL".equals(n.role)) m.put(n.id, true);
        });
        glStage.setShow(m);
    }

    @Override
    public void removeLids() {
        testLid[0] = testLid[1] = testLid[2] = 0;                      // (the pilot lets the Try sliders go with the lids)
        if (lidsShown) {                                                // (and Show the lids)
            lidsShown = false;
            pushShownLids();
        }
        edit.apply(getString(R.string.avatar_step_remove_lids), d -> cc.joycreator.avatar.file.Lids.remove(d.json.getJSONObject("root")));
    }

    /** Try: relaxed / angry-sad / cheery (the pilot's app.test.lidUp, lidTilt, lidLow): the lids on show on Set up, no undo step. */
    @Override
    public void tryLids(double up, double tilt, double low) {
        if (tilt != 0 && up < 0.25 && tilt != testLid[1]) up = 0.3;      // the pilot: a tilt brings the lid down a little so it shows
        testLid[0] = up;
        testLid[1] = tilt;
        testLid[2] = low;
        glStage.requestRender();
    }

    @Override
    public double[] lidTry() {
        return testLid.clone();
    }

    @Override
    public void flipLids(String eyeId) {
        edit.apply(getString(R.string.avatar_step_flip_lids), d -> cc.joycreator.avatar.file.Lids.flip(d.find(eyeId).json));
    }

    @Override
    public void setLidReach(boolean cheek, double value) {
        edit.apply(getString(cheek ? R.string.avatar_step_cheek_reach : R.string.avatar_step_tilt_reach), d -> {
            if (cheek) cc.joycreator.avatar.file.Lids.setCheek(d.json.getJSONObject("root"), value);
            else cc.joycreator.avatar.file.Lids.setTilt(d.json.getJSONObject("root"), value);
        });
    }

    @Override
    public void remove(String nodeId, String path, String stepName) {
        edit.apply(stepName, d -> {
            org.json.JSONObject root = nodeId == null ? d.json : d.find(nodeId).json;
            String[] parts = path.split("\\.");
            walkTo(root, parts, parts.length - 1).remove(parts[parts.length - 1]);
        });
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    // ── Arrange: the box on the part in hand ──────────────────────────────────────────────────────

    /** The stance being worked on (its id), or null: standing. */
    private String poseEdit;
    private double poseAmt = 1;

    private org.json.JSONObject poseJson() {
        return poseEdit == null || character == null ? null : cc.joycreator.avatar.file.Stances.find(character.json, poseEdit);
    }

    @Override
    public void redraw() {
        stage.invalidate();
        if (character != null) glStage.setCharacter(character, true);        // the picture follows the finger
    }

    @Override
    public double[] numbers(String nodeId) {
        CharacterDoc.Node n = character.find(nodeId);
        org.json.JSONObject p = poseJson();
        if (p != null) {
            org.json.JSONObject d = p.optJSONObject("d"), e = d == null ? null : d.optJSONObject(nodeId);
            return e == null ? new double[]{0, 0, 0, 1} : new double[]{e.optDouble("x", 0), e.optDouble("y", 0), e.optDouble("rot", 0), e.has("sc") ? e.optDouble("sc", 1) : 1};
        }
        org.json.JSONObject j = n == null ? new org.json.JSONObject() : n.json;
        return new double[]{j.optDouble("dx", 0), j.optDouble("dy", 0), j.optDouble("rot", 0), j.has("sc") ? j.optDouble("sc", 1) : 1};
    }

    /** Writes a part's four numbers where they live now: on the part, or in the stance being worked on. */
    private void writeNumbers(CharacterDoc d, String nodeId, double dx, double dy, double rot, double sc) throws org.json.JSONException {
        org.json.JSONObject p = d.json.optJSONArray("poses") == null || poseEdit == null ? null : cc.joycreator.avatar.file.Stances.find(d.json, poseEdit);
        if (p == null) {
            cc.joycreator.avatar.ui.BoxLayer.put(d.find(nodeId).json, dx, dy, rot, sc);
            return;
        }
        org.json.JSONObject e = cc.joycreator.avatar.file.Stances.entry(p, nodeId);
        e.put("x", dx);
        e.put("y", dy);
        e.put("rot", rot);
        if (sc != 1) e.put("sc", sc);
        else e.remove("sc");
        if (dx == 0 && dy == 0 && rot == 0 && sc == 1 && !e.has("z") && !e.has("orbit") && !e.has("auto") && p.optJSONObject("d") != null)
            p.getJSONObject("d").remove(nodeId);                          // put back to nothing: no empty entry is left (Undo of a box move)
    }

    @Override
    public void live(String nodeId, double dx, double dy, double rot, double sc) {
        try {
            writeNumbers(character, nodeId, dx, dy, rot, sc);
        } catch (org.json.JSONException e) {
            Log.w(TAG, "live numbers refused", e);
        }
    }

    @Override
    public void commitBox(String nodeId, double dx, double dy, double rot, double sc) {
        CharacterDoc.Node n = character.find(nodeId);
        if (n == null) return;
        final String label = n.name.isEmpty() ? n.id : n.name;
        double[] before = numbers(nodeId);
        int word = Math.abs(rot - before[2]) > 1e-6 ? R.string.avatar_step_box_turn : Math.abs(sc - before[3]) > 1e-6 ? R.string.avatar_step_box_size : R.string.avatar_step_box_move;
        edit.apply(getString(word, label), d -> writeNumbers(d, nodeId, dx, dy, rot, sc));
    }

    @Override
    public boolean inStance() {
        return poseJson() != null;
    }

    /** Lane F, checklist 27: the Arrange box's "Turns about" pin dragged; one step (the part's pivot, in its drawing's pixels). */
    @Override
    public void commitPivot(String nodeId, double x, double y) {
        CharacterDoc.Node n = character.find(nodeId);
        if (n == null) return;
        org.json.JSONObject was = n.json.optJSONObject("pivot");
        if (was != null && Math.abs(was.optDouble("x") - x) < 0.05 && Math.abs(was.optDouble("y") - y) < 0.05) return;   // a step that changes nothing is no step
        edit.apply(getString(R.string.avatar_step_turns_about, n.name.isEmpty() ? n.id : n.name), d -> {
            org.json.JSONObject j = d.find(nodeId).json, p = j.optJSONObject("pivot");
            if (p == null) j.put("pivot", p = new org.json.JSONObject());
            p.put("x", x);
            p.put("y", y);
        });
    }

    @Override
    public String openPath() {
        return characterPath;
    }

    @Override
    public boolean openUnsaved() {
        return unsaved;
    }

    @Override
    public void fit(String id, double rot, double sc) {
        if (character == null || character.find(id) == null) return;
        double[] n = numbers(id);
        commitBox(id, n[0], n[1], Double.isNaN(rot) ? n[2] : rot, Double.isNaN(sc) ? n[3] : sc);
    }

    @Override
    public double[] placement(String id) {
        return character.find(id) == null ? null : numbers(id);
    }

    @Override
    public void putBack(String id) {
        CharacterDoc.Node n = character.find(id);
        if (n == null) return;
        double[] cur = numbers(id);
        if (cur[0] == 0 && cur[1] == 0 && cur[2] == 0 && cur[3] == 1) return;
        edit.apply(getString(R.string.avatar_step_put_back, n.name.isEmpty() ? n.id : n.name), d -> {
            org.json.JSONObject p = poseEdit == null ? null : cc.joycreator.avatar.file.Stances.find(d.json, poseEdit);
            org.json.JSONObject e = p == null || p.optJSONObject("d") == null ? null : p.getJSONObject("d").optJSONObject(id);
            if (p != null && e != null && e.optBoolean("auto", false)) {            // worked out: back to how it was worked out
                e.put("x", e.optDouble("autoX", 0));
                e.put("y", e.optDouble("autoY", 0));
                e.put("rot", e.optDouble("autoRot", 0));
                e.remove("sc");
            } else writeNumbers(d, id, 0, 0, 0, 1);
        });
    }

    // ── Arrange: stances ──────────────────────────────────────────────────────────────────────────

    private cc.joycreator.avatar.file.Stances.Bounds stanceBounds() {
        return n -> {
            CharacterDoc.Node k = character.find(n.optString("id"));
            cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
            return k == null || r == null ? null : r.restBounds(k);
        };
    }

    private void pushPoses() {
        java.util.Map<String, Double> m = new java.util.HashMap<>();
        if (poseEdit != null && poseJson() != null) m.put(poseEdit, poseAmt);
        glStage.setPoses(m);
    }

    @Override
    public cc.joycreator.avatar.ui.StanceCard.Host stances() {
        return this;
    }

    @Override
    public String poseEditing() {
        return poseJson() == null ? null : poseEdit;
    }

    @Override
    public void editStance(String idOrNull) {
        stopReshape();
        poseEdit = idOrNull;
        poseAmt = 1;
        pushPoses();
        parts.show(character, inHand, stageIndex);
        refreshPins();
        stage.invalidate();
    }

    private void promptText(String title, String initial, java.util.function.Consumer<String> then) {
        promptText(title, initial, false, then);
    }

    /** {@code noneOk}: an empty answer is an answer (it takes the name away). */
    private void promptText(String title, String initial, boolean noneOk, java.util.function.Consumer<String> then) {
        if (joybotPress != null) {                              // Joybot presses: he was told the name, no window to type it in
            if (joybotPress.answer == null) throw new AvatarRoom.No("That needs a name: give it as the value.");
            then.accept(joybotPress.answer);
            return;
        }
        final android.widget.EditText box = new android.widget.EditText(this);
        box.setText(initial);
        box.setSelectAllOnFocus(true);
        com.fadcam.ui.faditor.StudioDialog.builder(this).kind(DialogKind.NAME)
                .setTitle(title)
                .setView(box)
                .setPositiveButton(android.R.string.ok, (dl, w) -> {
                    String v = box.getText().toString().trim();
                    if (noneOk ? !v.equals(initial) : !v.isEmpty()) then.accept(v);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public void renameNode(String nodeId) {
        CharacterDoc.Node n = character == null ? null : character.find(nodeId);
        if (n == null) return;
        promptText(getString(R.string.avatar_rename_title), n.name, name -> edit.apply(getString(R.string.avatar_step_rename_part), d -> d.find(nodeId).json.put("name", name)));
    }

    /** AVA-k "Edit in JoyBrush": the character is saved first (JoyBrush may be a long visit), then the part's own drawing goes out. */
    @Override
    public void editInJoyBrush(final String nodeId) {
        final CharacterDoc d = character;
        if (d == null || nodeId == null) return;
        final String img = cc.joycreator.avatar.intake.PartReturnSwap.imgOf(d.json, nodeId);
        final byte[] png = img == null ? null : cc.joycreator.avatar.intake.PartReturnSwap.pictureBytes(d.json, img, cc.joycreator.avatar.intake.PartJoyBrush.CODEC);
        if (png == null) {
            JoyToast.warn(this, R.string.avatar_edit_jb_no_picture, Toast.LENGTH_LONG).show();
            return;
        }
        final CharacterDoc.Node n = d.find(nodeId);
        final String name = n == null || n.name.isEmpty() ? d.name : n.name;
        saveCurrent(rel -> {
            if (rel == null || isFinishing()) {
                if (rel == null) JoyToast.error(this, R.string.avatar_edit_jb_not_saved, Toast.LENGTH_LONG).show();
                return;
            }
            cc.joycreator.avatar.intake.PartJoyBrush.send(this, rel, nodeId, img, name, png);
        });
    }

    /** W1-P026: the JoyBrush drawing the open character was pinned from, or null. */
    @Override
    public String joyBrushDrawing() {
        return character == null ? null : cc.joycreator.avatar.intake.JoyBrushDoor.drawingOf(character.json);
    }

    /** Test hook (W1-P026): the emulator test reads the intent instead of leaving the room. */
    public static volatile java.util.function.Consumer<Intent> onBackToDrawing;

    /**
     * W1-P026 "Back to the drawing": the character is saved first, then the drawing it was pinned from opens in JoyBrush. When
     * that JoyBrush screen is still under this room (the usual way here) the room closes onto it instead of opening a second one;
     * a drawing gone from JoyBrush's list (deleted, or this a fresh install) says so and nothing moves.
     */
    @Override
    public void backToDrawing() {
        final String file = joyBrushDrawing();
        if (file == null) return;
        saveCurrent(rel -> {
            if (isFinishing()) return;
            if (rel == null) {
                sayCannotSave();
                return;
            }
            final android.content.Context app = getApplicationContext();
            JoyFolderHome.io().execute(() -> {
                boolean there = false;
                for (cc.joycreator.joybrush.android.library.DrawingLibrary.Drawing dr : cc.joycreator.joybrush.android.library.DrawingLibrary.list(app))
                    if (file.equals(dr.file)) { there = true; break; }
                final boolean found = there;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!found) {
                        JoyToast.warn(this, R.string.avatar_back_to_drawing_gone, Toast.LENGTH_LONG).show();
                        return;
                    }
                    Intent go = cc.joycreator.joybrush.android.library.DrawingLibrary.openIntent(this, file)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    java.util.function.Consumer<Intent> hook = onBackToDrawing;
                    if (hook != null) hook.accept(go);
                    else startActivity(go);
                });
            });
        });
    }

    /** AVA-k: the painting JoyBrush sent back, put in as ONE named undo step; a picture that cannot be a part changes nothing and says why. */
    private void partBack(cc.joycreator.avatar.intake.PartReturnSwap.Token token, byte[] png) {
        if (png == null || character == null || edit == null) {
            JoyToast.error(this, R.string.avatar_back_nothing, Toast.LENGTH_LONG).show();
            return;
        }
        final CharacterDoc.Node n = character.find(token.part);
        final String label = n == null || n.name.isEmpty() ? token.part : n.name;
        cc.joycreator.avatar.intake.PartReturnSwap.Problem p = cc.joycreator.avatar.intake.PartReturnSwap.applyStep(edit,
                getString(R.string.avatar_step_part_back), token, png, cc.joycreator.avatar.intake.PartJoyBrush.CODEC, new java.util.Random());
        if (p == cc.joycreator.avatar.intake.PartReturnSwap.Problem.NONE) {
            afterLimbEdit();
            JoyToast.done(this, getString(R.string.avatar_back_done, label), Toast.LENGTH_LONG).show();
        } else {
            JoyToast.error(this, cc.joycreator.avatar.intake.PartJoyBrush.words(p), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void removeNode(String nodeId) {
        final CharacterDoc.Node n = character == null ? null : character.find(nodeId);
        if (n == null) return;
        final String label = n.name.isEmpty() ? n.id : n.name;
        if (joybotPress != null) throw new AvatarRoom.No("avatar_part_remove takes a part out: it asks them first.");
        com.fadcam.ui.faditor.StudioDialog.danger(this).kind(DialogKind.DELETE)
                .setTitle(getString(R.string.avatar_remove_title, label))
                .setMessage(R.string.avatar_remove_body)
                .setPositiveButton(R.string.avatar_remove, (dl, w) -> removeNodeNow(nodeId))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** The part goes, one undo step. */
    void removeNodeNow(String nodeId) {
        CharacterDoc.Node n = character.find(nodeId);
        if (n == null) return;
        String label = n.name.isEmpty() ? n.id : n.name;
        edit.apply(getString(R.string.avatar_step_remove_part, label), d -> {
            final org.json.JSONArray[] holder = {null};
            d.walk((k, depth, parent) -> {
                if (k.id.equals(nodeId) && parent != null) holder[0] = parent.json.optJSONArray("kids");
            });
            org.json.JSONArray ks = holder[0];
            for (int i = 0; ks != null && i < ks.length(); i++) if (nodeId.equals(ks.getJSONObject(i).optString("id"))) {
                ks.remove(i);
                break;
            }
        });
        if (nodeId.equals(inHand)) inHand = null;
        refreshPins();
        parts.show(character, inHand, stageIndex);
    }

    @Override
    public void addStance() {
        final float dp = getResources().getDisplayMetrics().density;
        final androidx.appcompat.app.AlertDialog[] dlg = {null};
        dlg[0] = com.fadcam.ui.faditor.StudioDialog.builder(this).kind(DialogKind.PICK)
                .setTitle(R.string.avatar_new_stance)
                .setView(cc.joycreator.avatar.ui.StanceCard.sheet(this, cc.joycreator.avatar.file.Stances.fours(character.json) == null && canFours(), dp, kind -> {
                    dlg[0].dismiss();
                    addStanceKind(kind);
                }))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    public void addStanceKind(String kind) {
        if ("fours".equals(kind)) {
            stanceAction("fours");
            return;
        }
        final String[] made = {null};
        edit.apply(getString(R.string.avatar_step_add_stance), d -> made[0] = cc.joycreator.avatar.file.Stances.addKind(d.json, kind).getString("id"));
        if (made[0] != null) editStance(made[0]);
    }

    @Override
    public void stanceAction(String action) {
        final org.json.JSONObject p = poseJson();
        switch (action) {
            case "fours": {
                final String[] made = {null};
                edit.apply(getString(R.string.avatar_step_make_fours), d -> {
                    org.json.JSONObject f = cc.joycreator.avatar.file.Stances.makeFours(d.json, null, stanceBounds2(d));
                    if (f != null) made[0] = f.getString("id");
                });
                if (made[0] != null) editStance(made[0]);
                else JoyToast.error(this, R.string.avatar_no_fours, Toast.LENGTH_LONG).show();
                return;
            }
            case "again": {
                if (p == null) return;
                final String id = p.optString("id");
                edit.apply(getString(R.string.avatar_step_work_out_again), d -> {
                    org.json.JSONObject q = cc.joycreator.avatar.file.Stances.find(d.json, id);
                    cc.joycreator.avatar.file.Stances.clearHand(q);
                    if (q.optJSONObject("fours") != null) cc.joycreator.avatar.file.Stances.makeFours(d.json, q.getJSONObject("fours").optDouble("angle"), stanceBounds2(d));
                });
                return;
            }
            case "copy": {
                if (p == null) return;
                final String id = p.optString("id");
                final String[] made = {null};
                edit.apply(getString(R.string.avatar_step_copy_stance), d -> made[0] = cc.joycreator.avatar.file.Stances.copy(d.json, cc.joycreator.avatar.file.Stances.find(d.json, id)).getString("id"));
                if (made[0] != null) editStance(made[0]);
                return;
            }
            case "rename": {
                if (p == null) return;
                final String id = p.optString("id");
                promptText(getString(R.string.avatar_name_stance), p.optString("name"), name -> edit.apply(getString(R.string.avatar_step_rename_stance),
                        d -> cc.joycreator.avatar.file.Stances.rename(d.json, cc.joycreator.avatar.file.Stances.find(d.json, id), name)));
                return;
            }
            case "remove": {
                if (p == null) return;
                final String id = p.optString("id");
                edit.apply(getString(R.string.avatar_step_remove_stance), d -> cc.joycreator.avatar.file.Stances.remove(d.json, cc.joycreator.avatar.file.Stances.find(d.json, id)));
                editStance(null);
                return;
            }
            default:
        }
    }

    /** Bounds for stance work done on the document inside a step (the nodes are the step's own JSON). */
    private cc.joycreator.avatar.file.Stances.Bounds stanceBounds2(CharacterDoc d) {
        return n -> {
            CharacterDoc.Node k = d.find(n.optString("id"));
            cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
            return k == null || r == null ? null : r.restBounds(k);
        };
    }

    @Override
    public void setStanceValue(String path, Object value, String stepName) {
        final org.json.JSONObject p = poseJson();
        if (p == null) return;
        final String id = p.optString("id");
        edit.apply(stepName, d -> {
            org.json.JSONObject q = cc.joycreator.avatar.file.Stances.find(d.json, id);
            if (path.equals("fours.angle")) {
                cc.joycreator.avatar.file.Stances.makeFours(d.json, ((Number) value).doubleValue(), stanceBounds2(d));
            } else if (path.equals("fours.drop")) {
                q.getJSONObject("fours").put("drop", value);
            } else if (path.startsWith("walk.")) {
                walkTo(d.json.getJSONObject("settings"), new String[]{"walk"}, 1).put(path.substring(5), value);
            } else q.put(path, value);
        });
        parts.show(character, inHand, stageIndex);
    }

    @Override
    public double poseAmount() {
        return poseAmt;
    }

    @Override
    public void setPoseAmount(double v) {
        poseAmt = v;
        pushPoses();
    }

    @Override
    public boolean canFours() {
        return character != null && cc.joycreator.avatar.file.Stances.canFours(character.json, stanceBounds());
    }

    @Override
    public void tryVis(String shape) {
        testVis = shape;
        testMouth = shape == null ? 0 : 1;
        glStage.requestRender();
    }

    @Override
    public void tryMouth(double v) {
        testVis = null;
        testMouth = v;
        glStage.requestRender();
    }

    /** The mouth card's two bigger acts: "squash" (flatten shut, instead of a hinge) and "everywhere" (this way of talking at every head angle). */
    @Override
    public void mouthAction(String nodeId, String action) {
        final cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
        if (r == null || character == null) return;
        final cc.joycreator.avatar.solve.Pics pics = r.pics();
        edit.apply(getString(action.equals("squash") ? R.string.avatar_step_mouth_squash : action.equals("hinge") ? R.string.avatar_step_mouth_hinge : action.equals("swap") ? R.string.avatar_step_mouth_swap : R.string.avatar_step_mouth_everywhere), d -> {
            org.json.JSONObject j = d.find(nodeId).json;
            org.json.JSONObject art = mouthArt(j);
            if (action.equals("swap")) {
                art.remove("hinge");
                art.remove("squash");
                return;
            }
            if (action.equals("hinge")) {
                String keep = art.optJSONObject("squash") != null ? art.getJSONObject("squash").optString("rest", "open")
                        : art.optJSONObject("hinge") != null ? art.getJSONObject("hinge").optString("rest", "open") : "open";
                art.remove("squash");
                final double[][] nose1 = {null}, face1 = {null};
                d.walk((k, dd, p) -> {
                    if (nose1[0] == null && "nose".equals(k.role)) nose1[0] = r.restBounds(k);
                    if (face1[0] == null && "face".equals(k.role)) face1[0] = r.restBounds(k);
                });
                cc.joycreator.avatar.file.PinGuess.guessMouth(art, pics, nose1[0], face1[0]);
                art.remove("squash");
                org.json.JSONObject h = art.optJSONObject("hinge");
                if (h == null) art.put("hinge", h = new org.json.JSONObject().put("angle", 30));
                h.put("rest", keep);
                return;
            }
            if (action.equals("squash")) {
                String keep = art.optJSONObject("hinge") != null ? art.getJSONObject("hinge").optString("rest", "open") : "open";
                double[] b = r.restBounds(d.find(art.optString("id")));
                art.remove("hinge");
                art.put("squash", new org.json.JSONObject().put("rest", keep).put("min", 0.14));
                if (b != null) art.put("pivot", new org.json.JSONObject().put("x", (b[0] + b[2]) / 2).put("y", b[1] + (b[3] - b[1]) * 0.15));
                return;
            }
            final double[][] nose = {null}, face = {null};
            d.walk((k, dd, p) -> {
                if (nose[0] == null && "nose".equals(k.role)) nose[0] = r.restBounds(k);
                if (face[0] == null && "face".equals(k.role)) face[0] = r.restBounds(k);
            });
            final java.util.List<org.json.JSONObject> others = new java.util.ArrayList<>();
            d.walk((k, dd, p) -> {
                if ("mouth".equals(k.role) && !k.id.equals(j.optString("id"))) others.add(k.json);
            });
            org.json.JSONObject hinge = art.optJSONObject("hinge"), squash = art.optJSONObject("squash");
            for (org.json.JSONObject o : others) {
                org.json.JSONObject a = mouthArt(o);
                if (a == art || !"art".equals(a.optString("type", "art"))) continue;
                double[] b = r.restBounds(d.find(a.optString("id")));
                if (hinge != null) {
                    org.json.JSONObject mine = a.optJSONObject("hinge");
                    int sign = mine != null && mine.optDouble("angle", 30) < 0 ? -1 : 1;
                    if (mine == null) {
                        a.remove("squash");
                        cc.joycreator.avatar.file.PinGuess.guessMouth(a, pics, nose[0], face[0]);
                        a.remove("squash");
                        mine = a.optJSONObject("hinge");
                        if (mine == null) a.put("hinge", mine = new org.json.JSONObject().put("rest", "open").put("angle", 30));
                        if (a.optJSONObject("pivot") == null && b != null) a.put("pivot", new org.json.JSONObject().put("x", (b[0] + b[2]) / 2).put("y", b[1]));
                    }
                    mine.put("rest", hinge.optString("rest", "open"));
                    mine.put("angle", Math.abs(hinge.optDouble("angle", 30)) * (mine.optDouble("angle", 30) < 0 ? -1 : sign));
                } else if (squash != null) {
                    a.remove("hinge");
                    a.put("squash", new org.json.JSONObject().put("rest", squash.optString("rest", "open")).put("min", squash.optDouble("min", 0.14)));
                    if (b != null) a.put("pivot", new org.json.JSONObject().put("x", (b[0] + b[2]) / 2).put("y", b[1] + (b[3] - b[1]) * 0.15));
                }
            }
        });
    }

    @Override
    public void mouthSays(String nodeId, String sound) {
        CharacterDoc.Node n = character == null ? null : character.find(nodeId);
        if (n == null) return;
        final int from = n.json.optInt("sheet", -1);
        edit.apply(getString(R.string.avatar_step_mouth_says, sound), d -> {
            if (from >= 0) cc.joycreator.avatar.file.MouthFit.say(d.json.getJSONObject("root"), from, sound);
            else d.find(nodeId).json.put("shape", sound);
        });
    }

    private static org.json.JSONObject mouthArt(org.json.JSONObject j) {
        if (!"set".equals(j.optString("type"))) return j;
        String rest = j.optJSONObject("pick") == null ? "" : j.optJSONObject("pick").optString("rest", "");
        org.json.JSONArray ks = j.optJSONArray("kids");
        for (int i = 0; ks != null && i < ks.length(); i++) if (ks.optJSONObject(i).optString("id").equals(rest)) return ks.optJSONObject(i);
        return ks != null && ks.length() > 0 ? ks.optJSONObject(0) : j;
    }

    @Override
    public void guessPins(String nodeId, String kind) {
        final cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
        if (r == null || character == null) return;
        CharacterDoc.Node n = character.find(nodeId);
        if (n == null) return;
        final String label = n.name.isEmpty() ? n.id : n.name;
        edit.apply(getString(R.string.avatar_step_guess_pins, label), d -> guessInto(d, r, nodeId, kind));
    }

    /** "What is this?": the layer gets that part's rig and, in the same undo step, its pins guessed from the pixels. */
    @Override
    public void setRole(String nodeId, String role) {
        final cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
        if (r == null || character == null) return;
        CharacterDoc.Node n = character.find(nodeId);
        if (n == null) return;
        final String label = n.name.isEmpty() ? n.id : n.name;
        String said = role;
        for (String[] c : cc.joycreator.avatar.file.PartOps.ROLE_CHOICES) if (c[0].equals(role)) said = c[1];
        rolled(nodeId, role, getString(R.string.avatar_step_role, label, said));
    }

    private boolean rolled(String nodeId, String role, String step) {
        final cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
        if (r == null) return false;
        final String[] after = {null};
        boolean ok = edit.apply(step, d -> {
            org.json.JSONObject root = d.json.getJSONObject("root");
            after[0] = cc.joycreator.avatar.file.PartOps.setRole(root, nodeId, role);
            if (after[0] != null) {
                org.json.JSONObject target = cc.joycreator.avatar.file.PartOps.find(root, nodeId);
                org.json.JSONObject wrap = target == null ? null : cc.joycreator.avatar.file.PartOps.parentOf(root, nodeId);
                String guessId = wrap != null && role.equals(wrap.optString("role")) ? wrap.optString("id") : nodeId;
                guessInto(d, r, guessId, after[0]);
            }
        });
        refreshPins();
        parts.show(character, inHand, stageIndex);
        return ok;
    }

    /** The pin guess of {@link #guessPins}, as a change inside an undo step: works on the file's JSON, so a layer just wrapped in a set is found. */
    private void guessInto(CharacterDoc d, cc.joycreator.avatar.ui.PoseRenderer r, String nodeId, String kind) throws org.json.JSONException {
        final cc.joycreator.avatar.solve.Pics pics = r.pics();
        // the torso's middle says which end of a limb is the shoulder, when the drawings do not overlap enough to tell
        final double[][] tc = {null};
        d.walk((k, dd, p) -> {
            if (tc[0] == null && ("torso".equals(k.role) || "body".equals(k.role))) {
                double[] b = r.restBounds(k);
                if (b != null) tc[0] = new double[]{(b[0] + b[2]) / 2, (b[1] + b[3]) / 2};
            }
        });
        org.json.JSONObject j = cc.joycreator.avatar.file.PartOps.find(d.json.getJSONObject("root"), nodeId);
        if (j == null) return;
        if (kind.equals("fan")) cc.joycreator.avatar.file.PinGuess.guessFan(j, pics, tc[0], false);
        else if (kind.startsWith("swing")) {
            String sk = kind.contains(":") ? kind.substring(kind.indexOf(':') + 1) : null;               // swing:bendy, swing:stiff
            org.json.JSONObject target = j;
            if (!"art".equals(j.optString("type", "art"))) {                                              // a set or folder: the first drawing showing
                CharacterDoc.Node shownOf = d.find(nodeId);
                if (shownOf != null) for (CharacterDoc.Node k : r.shown(shownOf)) if ("art".equals(k.type)) {
                    target = d.find(k.id).json;
                    break;
                }
            }
            cc.joycreator.avatar.file.PinGuess.guessSwing(target, pics, sk != null && sk.equals("stiff") ? null : tc[0], sk);
        } else {
            org.json.JSONObject art = j;
            if ("set".equals(j.optString("type"))) {
                String rest = j.optJSONObject("pick") == null ? "" : j.getJSONObject("pick").optString("rest", "");
                org.json.JSONArray ks = j.optJSONArray("kids");
                for (int i = 0; ks != null && i < ks.length(); i++) if (ks.getJSONObject(i).optString("id").equals(rest)) art = ks.getJSONObject(i);
            }
            double[][] nose = {null}, face = {null};
            d.walk((k, dd, p) -> {
                if (nose[0] == null && "nose".equals(k.role)) nose[0] = r.restBounds(k);
                if (face[0] == null && "face".equals(k.role)) face[0] = r.restBounds(k);
            });
            cc.joycreator.avatar.file.PinGuess.guessMouth(art, pics, nose[0], face[0]);
        }
    }

    @Override
    public void openLandmarks(String setId) {
        if (character == null || landmarks == null) return;
        landmarks.open(character, setId);
        applyPanels();
    }

    @Override
    public void openLandmarks(String setId, String a, String b) {
        if (character == null || landmarks == null) return;
        landmarks.open(character, setId, a, b);
        applyPanels();
    }

    @Override
    public void closeLandmarks() {
        if (landmarks != null) landmarks.close();
        applyPanels();
        if (character != null) parts.show(character, inHand, stageIndex);
        refreshPins();
        updateGl();
    }

    @Override
    public void onBackPressed() {
        if (roomChat.back()) return;                                   // Joybot's chat beside the room closes first
        if (doorView != null) {                                        // the pin wizard or the sheet cutter over the room: Back leaves it, not the room
            View v = doorView;
            doorView = null;
            if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
            if (doorBitmap != null) {
                doorBitmap.recycle();
                doorBitmap = null;
            }
        } else if (landmarks != null && landmarks.isOpen()) closeLandmarks();
        else super.onBackPressed();
    }

    /** A drawing tried on Set up is not kept: it goes when the stage or the character changes. */
    private void clearTried() {
        faceMask.close();                                               // (the mask's drawing is a tried one too)
        if (!forced.isEmpty()) {
            forced.clear();
            glStage.setForce(new java.util.HashMap<>(forced));
        }
        stage.tryDrawing(null, null);
        if (parts != null) parts.clearTrying();
    }

    /**
     * A step that puts another body, face or set of drawings in the character: the Motion and Perform cards are drawn again, or the
     * buttons and the head pad stay the old character's until the next Undo (jb-tools' walk, 12-23: Topps's buttons under Stripes).
     */
    private boolean swapped(String stepName, RoomEdit.Change change) {
        boolean ok = edit.apply(stepName, change);
        if (ok) rebindCards();
        return ok;
    }

    /** After Undo or Redo the Motion and Perform cards are drawn again, or their rows would hold parts the history replaced. */
    private void rebindCards() {
        if (character != null && stageIndex >= 2) performPanel.bind(character, stageIndex == 3);
    }

    /** The line under the picture: what this stage is for, and who is on it (the pilot's coach line for the stage). */
    /** The hint pill's line (audit item 7): the pilot's coach line for the stage and, on Set up, for the kind of part in hand. */
    private void paintHint() {
        if (stage == null || character == null || hintPill == null) return;
        if (landmarks != null && landmarks.isOpen()) return;          // (matching two angles says its own line)
        CharacterDoc.Node n = inHand == null ? null : character.find(inHand);
        boolean whole = n == null || n == character.root;
        String role = whole ? (stageIndex == 0 && cc.joycreator.avatar.ui.BodyPins.torso(character) != null ? "torso" : null) : n.role == null ? "" : n.role;   // nothing in hand on Set up: the body's line (item 21)
        boolean walks = walker != null && walker.travels();
        String key = cc.joycreator.avatar.ui.StageHint.key(stageIndex, role, !whole && "set".equals(n.type), !whole && n.json.optJSONObject("limb") != null,
                walks, inputs.recorder.recording());
        String name = whole ? characterName() : cc.joycreator.avatar.ui.RoleNames.of(n.role, n.name);
        boolean inScene = sceneRoom != null && sceneRoom.isOpen() && sceneRoom.scene() != null;
        org.json.JSONObject taken = inScene && sceneRoom.selected() != null ? sceneRoom.scene().item(sceneRoom.selected()) : null;
        String sk = inScene ? cc.joycreator.avatar.ui.StageHint.sceneKey(stageIndex, taken == null ? null : taken.optString("name")) : null;
        if (sk != null) {                                              // a scene's Set up says the scene's line (lane E2, audit 39)
            key = sk;
            name = taken == null ? "" : taken.optString("name");
        }
        if (sk == null && !whole && key.startsWith("limb_")) {        // AVA-q: "Three pins per drawing" when the limb has more than one, as the pilot's armCard
            int art = 0;
            for (CharacterDoc.Node k : n.kids) if ("art".equals(k.type)) art++;
            if (art > 1 && getResources().getIdentifier("avatar_hint_" + key + "_many", "string", getPackageName()) != 0) key = key + "_many";
        }
        if (showLayers && sk == null) key = whole ? "layers" : "layers_lit";   // AVA-q: Layers says its own line, as the pilot's (al-cards layers)
        if (sk == null && !showLayers && talkingPins()) key = "talk_pins";
        String sig = key + "|" + name + "|" + (stageIndex >= 2);
        if (sig.equals(hintSig)) return;
        hintSig = sig;
        int id = getResources().getIdentifier("avatar_hint_" + key, "string", getPackageName());
        showHint(id == 0 ? "" : getString(id, android.text.TextUtils.htmlEncode(name)), stageIndex >= 2);
    }

    private String hintSig;
    private TextView hintPill;

    /** The pill: the pilot's #coach (veil grey 55%, a faint rim, 12 dp round, 12 sp), its bold words cyan while building, pink while alive. */
    private void showHint(String html, boolean alive) {
        if (hintPill == null) return;
        if (html == null || html.isEmpty()) {
            hintPill.setVisibility(View.GONE);
            return;
        }
        android.text.Spanned src = android.text.Html.fromHtml(html, android.text.Html.FROM_HTML_MODE_LEGACY);
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(src);
        for (android.text.style.StyleSpan b : sb.getSpans(0, sb.length(), android.text.style.StyleSpan.class)) {
            if (b.getStyle() != android.graphics.Typeface.BOLD) continue;
            int s0 = sb.getSpanStart(b), s1 = sb.getSpanEnd(b);
            sb.setSpan(new android.text.style.ForegroundColorSpan(alive ? Studio.LIVE : Studio.ARMED), s0, s1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        boolean changed = hintPill.getVisibility() != View.VISIBLE || !android.text.TextUtils.equals(hintPill.getText().toString(), sb.toString());
        hintPill.setText(sb);
        hintPill.setVisibility(View.VISIBLE);
        if (changed) cc.joycreator.avatar.ui.RoomAnim.fadeIn(hintPill, cc.joycreator.avatar.ui.RoomMotion.HINT_IN_MS);   // a new line comes in, not a jump cut
    }

    private TextView buildHintPill() {
        TextView t = new TextView(this);
        t.setTextColor(Studio.INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        com.fadcam.ui.WordFit.capAt(t, 1.3f);                        // it stands on the picture: twice as large it hid the character
        t.setLineSpacing(0, 1.12f);                                  // (line-height 1.35 against the face's own ~1.2)
        com.fadcam.ui.type.Type.body(t, com.fadcam.ui.type.Type.MEDIUM);
        t.setPadding(px(10), px(6), px(10), px(6));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(com.fadcam.ui.faditor.SheetKit.ROW_RADIUS_DP));                     // Studio's box corner (look ruling 12-11: was a hand-set 12)
        g.setColor((0x8C << 24) | (Studio.SURFACE & 0xFFFFFF));      // var(--veil): the panel grey at 55%
        g.setStroke(Math.max(1, px(1)), 0x0FFFFFFF);
        t.setBackground(g);
        t.setVisibility(View.GONE);
        hintPill = t;
        stage.setHintSink(s -> {                                    // a plain line from the stage (matching two angles): the pill says it
            hintSig = null;
            if (landmarks != null && landmarks.isOpen()) showHint(android.text.TextUtils.htmlEncode(s), false);
            else paintHint();
        });
        return t;
    }

    private String focusSig;

    /** AVA-p: the bend mesh of the part in hand (the whole feature, as the spotlight) while building; the stage shows every one while live. */
    private void paintMesh() {
        String sig = meshOn + "|" + inHand + "|" + System.identityHashCode(character);
        if (sig.equals(meshSig)) return;
        meshSig = sig;
        java.util.List<String> ids = null;
        CharacterDoc.Node n = meshOn && character != null && inHand != null ? character.find(inHand) : null;
        if (n != null) {
            ids = new java.util.ArrayList<>();
            for (CharacterDoc.Node m : featureMates(n)) ids.add(m.id);
        }
        glStage.setMesh(meshOn, character == null ? null : character.json.optJSONObject("root"), ids);
    }

    /**
     * The stage follows the pick (audit item 7): on Set up and Arrange it closes in on the part in hand (the pilot's focusSel) and,
     * in the Spotlight look, everything else steps back; the whole character otherwise. Worked out again only when the pick changes.
     */
    private void followPick() {
        if (character == null) return;
        paintMesh();
        boolean building = stageIndex < 2 && heldPose == null && (landmarks == null || !landmarks.isOpen());
        CharacterDoc.Node n = building && inHand != null ? character.find(inHand) : null;
        if (n == character.root || (n != null && ("body".equals(n.role) || "torso".equals(n.role)))) n = null;   // (the body: the whole figure, as the pilot's)
        String sig = (n == null ? "-" : n.id) + "|" + stageIndex + "|" + System.identityHashCode(character) + "|" + stage.look() + "|" + showLayers;
        if (sig.equals(focusSig)) return;
        focusSig = sig;
        float[] box = null;
        cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
        double[] b = n == null || r == null ? null : featureBounds(n, r);
        if (b != null && b.length >= 4 && b[2] - b[0] > 1 && b[3] - b[1] > 1)
            box = cc.joycreator.avatar.ui.StageHint.focus(new float[]{(float) b[0], (float) b[1], (float) b[2], (float) b[3]}, n.role, stageIndex);
        stage.setFocus(box);
        java.util.List<String> lit = null;                                                      // the whole feature stays lit (both eyes), as the pilot's selIds
        if (n != null && stage.look() == 0 && !showLayers) {
            lit = new java.util.ArrayList<>();
            for (CharacterDoc.Node m : featureMates(n)) lit.add(m.id);
        }
        glStage.setSpot(character.json.optJSONObject("root"), lit);
    }

    /** The parts the pilot takes in hand with this one: for a face feature, every part of it in the nearest folder holding another; else itself. */
    private java.util.List<CharacterDoc.Node> featureMates(CharacterDoc.Node n) {
        String g = cc.joycreator.avatar.ui.StageHint.group(n.role);
        if (g != null) {
            java.util.Map<String, CharacterDoc.Node> up = new java.util.HashMap<>();
            character.walk((q, d, p) -> { if (p != null) up.put(q.id, p); });
            for (CharacterDoc.Node a = up.get(n.id); a != null; a = up.get(a.id)) {
                java.util.List<CharacterDoc.Node> mates = new java.util.ArrayList<>();
                collectGroup(a, g, mates);
                if (mates.size() >= 2) return mates;
            }
        }
        return java.util.Collections.singletonList(n);
    }

    /**
     * The box the stage frames for a part: its own, or for a face feature the whole feature (the pilot picks "the eyes" when you
     * pick one eye, so both stay in view): every part of that feature inside the nearest folder that holds another of them.
     */
    private double[] featureBounds(CharacterDoc.Node n, cc.joycreator.avatar.ui.PoseRenderer r) {
        double[] own = r.restBounds(n);
        java.util.List<CharacterDoc.Node> mates = featureMates(n);
        if (mates.size() < 2) return own;
        double[] u = null;
        for (CharacterDoc.Node m : mates) {
            double[] q = r.restBounds(m);
            if (q == null || q.length < 4 || q[2] - q[0] <= 1 || q[3] - q[1] <= 1) continue;
            u = u == null ? q.clone() : new double[]{Math.min(u[0], q[0]), Math.min(u[1], q[1]), Math.max(u[2], q[2]), Math.max(u[3], q[3])};
        }
        return u != null ? u : own;
    }

    private static void collectGroup(CharacterDoc.Node a, String g, java.util.List<CharacterDoc.Node> out) {
        for (CharacterDoc.Node k : a.kids) {
            if (g.equals(cc.joycreator.avatar.ui.StageHint.group(k.role))) out.add(k);
            else collectGroup(k, g, out);
        }
    }

    void selectStage(int idx) {
        if (landmarks != null && landmarks.isOpen()) closeLandmarks();
        if (inputs.recorder.recording() && idx < 2) endRecord();     // a pass belongs to Motion and Perform
        if (idx < 2 && inputs.micOn()) micOff();                     // the microphone listens only in Motion and Perform
        if (idx < 2 && inputs.faceOn()) faceOff();                   // and so does the camera
        stageIndex = idx;
        talkPins = null;
        paintStageAids();
        stage.setSelectionShown(idx < 2);                            // Motion and Perform show only the character (lane F, checklist 29: no Set up box in Motion)
        paintHint();
        if (idx != 1) stopReshape();
        else if (posingShape != null) {                              // a shape posed on Set up stays on Set up
            posingShape = null;
            pushShapes();
        }
        testMouth = 0;
        testLid[0] = testLid[1] = testLid[2] = 0;
        if (lidsShown) {                                             // (the pilot: a new stage lets Show the lids go)
            lidsShown = false;
            pushShownLids();
        }
        clearTried();
        if (parts != null) parts.scrollTo(0, 0);                    // a new stage opens at the top of its card
        if (performPanel != null) performPanel.toTop();
        if (idx == 3 && showLayers) setLayersShown(false);           // Perform hides Parts | Layers: never leave the Layers list up with no way back
        for (int i = 0; i < 4; i++) {
            boolean on = i == idx;
            stageTabs[i].setSelected(on);                              // (a screen reader says which stage is open)
            int accent = i == 3 ? Studio.LIVE : Studio.ARMED;          // Perform lights pink, as the pilot's .live (audit item 30); the rest cyan
            cc.joycreator.avatar.ui.RoomAnim.pill(stageTabs[i], px(999), on ? accent : (accent & 0x00FFFFFF), on ? (i == 3 ? android.graphics.Color.WHITE : Studio.GROUND) : Studio.INK_DIM);   // fully round; eases .15 s (clear = the accent at 0 alpha, so it fades rather than greys)
        }
        if (character != null) {
            parts.show(character, inHand, stageIndex);
            performPanel.bind(character, stageIndex == 3);
        }
        applyPanels();
        refreshPins();
        if (sceneRoom != null && sceneRoom.dive() != null && cc.joycreator.avatar.scene.ScenePath.stageLeavesDive(idx)) sceneRoom.toScene(idx);   // AVA-e: Perform is always the whole scene
        if (sceneRoom != null && sceneRoom.isOpen() && sceneRoom.stage() != idx) sceneRoom.setStage(idx);
        if (edit != null) paintUndo();                               // in a scene, Perform walks the character's history, the rest the scene's
    }

    /**
     * A room button as Studio draws its own (the owner, 11-28: "emoji buttons, off spec round overs"): a Material icon
     * ({@code ligature}) in Studio's ink, 20 sp, borderless with Studio's press, and its hover label.
     */
    private TextView roundButton(String ligature, String hover) {
        TextView t = new TextView(this);
        t.setTypeface(com.fadcam.ui.faditor.SheetKit.icons(this));
        t.setText(ligature);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Studio.INK);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        t.setIncludeFontPadding(false);
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) t.setBackgroundResource(tv.resourceId);
        com.fadcam.ui.faditor.SheetKit.press(t);
        TooltipCompat.setTooltipText(t, hover);
        t.setContentDescription(hover);
        return t;
    }

    /** Puts {@link #character} on the stage and its name in the panel header. */
    private void showCharacter() {
        if (character == null) return;
        fromEdit = false;
        if (edit == null) edit = new RoomEdit(character, this::edited);
        if (landmarks == null) {
            landmarks = new cc.joycreator.avatar.ui.LandmarksScreen(this, stage, edit, this);
            panelBody.addView(landmarks.view(), new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            landmarks.view().setVisibility(View.GONE);
        }
        if (landmarks.isOpen()) landmarks.close();
        edit.reset(character);
        if (unsaved) edit.markUnsaved();                        // (opened with changes the file does not hold: the start is not the saved point)
        freshAtOpen = fresh;
        shrugTried = false;                                    // (a new character: set up to shrug when the shoulders are next seen)
        shoulderHinted = false;
        feedInputs(character);
        paintHint();
        paintSaveDot();
    }

    /** The GPU drawing shows unless the landmarks screen has the stage (it draws its own solid and ghost) or the GPU failed. */
    private void updateGl() {
        boolean matching = landmarks != null && landmarks.isOpen();
        boolean on = glWorks && !matching;
        // a scene has the stage (SceneStage draws it): the single character's drawing stays away, or it lies over the set at the
        // framing the hidden plain stage last had (checklist 5: a scene made while Set up was zoomed on a part showed a giant
        // character on black, the set never showing; applyPanels runs this straight after sceneShown hid it)
        boolean scene = sceneRoom != null && sceneRoom.isOpen();
        glStage.setVisibility(scene ? View.GONE : on ? View.VISIBLE : View.INVISIBLE);
        stage.setGlBacked(on);
    }

    /** RoomEdit says the character changed (a step, an undo, a redo, or a new one on the stage). */
    private void edited(CharacterDoc d) {
        character = d;
        stage.setCharacter(d);
        Object pics = d.json.opt("pictures");
        glStage.setCharacter(d, pics == glPictures);
        glPictures = pics;
        if (lidsShown) pushShownLids();                          // (made lids again: their new ids)
        inputs.setSettings(d.json.optJSONObject("settings"));
        inputs.setStances(d.json);
        inputs.setButtons(triggerIds(d));                        // a new stance's button works at once, not when the character is reopened
        if (walker == null || walkerDoc != d.json) {
            walker = new cc.joycreator.avatar.perform.Walker(d.json, inputs);
            walkerDoc = d.json;
            stick = new cc.joycreator.avatar.perform.Stick(d.json, inputs, walker, new cc.joycreator.avatar.perform.OwnJobs(new cc.joycreator.avatar.perform.OwnJobs.Poster() {
                @Override
                public void post(Runnable r, long ms) {
                    main.postDelayed(r, ms);
                }

                @Override
                public void remove(Runnable r) {
                    main.removeCallbacks(r);
                }
            }));
        } else walker.refresh();
        stickSize();
        bodyBox = null;                                         // (walking with your face measures the drawing again)
        maskSet = cc.joycreator.avatar.solve.MaskBend.headSet(d.json.optJSONObject("root"));   // FACE-2: the head that may wear the mask
        if (inputs.faceOn()) watchFacePins();
        stage.setSelected(inHand);
        layers.show(d, inHand);
        showRail(d);
        if (posingShape != null && !hasShape(inHand, posingShape)) {   // the shape being posed went with an Undo: its pins go too
            posingShape = null;
            pushShapes();
            refreshPins();
        }
        if (talkPins != null) refreshPins();
        parts.show(d, inHand, stageIndex);
        paintUndo();
        if (landmarks != null) landmarks.refresh(d);
        syncTake(d);
        if (keysLooks != null) keysLooks.edited();             // AVA-j: the looks shelves follow a step or an undo
        performPanel.refreshSettings(d);
        syncCameras();                                          // (cameras per tracker: an undone choice opens the camera it names)
        paintTopName();                                         // (a rename, or its undo)
        if (fromEdit) {
            editStamp++;
            main.removeCallbacks(autosave);
            // every step undone on a character never changed: it is that character again (the faint dot at once; if a save
            // already kept a change, the file is put back quietly, marked fresh, so it opens faint too)
            fresh = freshAtOpen && edit.atOpen();
            if (edit.atSaved()) {                                // undone (or redone) back to what the file holds: nothing to keep
                unsaved = false;
                if (sceneRoom == null || sceneRoom.dive() == null) TROUBLES.forget(uidOf(d));    // (nor what waited for room on the phone: it would bring the undone change back)
            }
            else {
                unsaved = true;
                main.postDelayed(autosave, 1500);   // it saves by itself in a moment
            }
            paintSaveDot();
        }
        fromEdit = true;
    }

    // ── performing: the hands, the take and the frame loop ──────────────────────────────────────────

    /** A new character on the stage: its buttons, its take, hands let go, the controls rebuilt. */
    /** The ids of the character's buttons (a stance made, copied or worked out brings a new one). */
    private static java.util.ArrayList<String> triggerIds(CharacterDoc d) {
        java.util.ArrayList<String> ids = new java.util.ArrayList<>();
        org.json.JSONArray tr = d.json.optJSONArray("triggers");
        for (int i = 0; tr != null && i < tr.length(); i++) {
            org.json.JSONObject t = tr.optJSONObject(i);
            if (t != null) ids.add(t.optString("id"));
        }
        return ids;
    }

    private void feedInputs(CharacterDoc d) {
        inputs.recorder.stop();
        inputs.letGoOfEverything();
        inputs.setButtons(triggerIds(d));
        inputs.recorder.setTake(takeOf(d));
        performPanel.bind(d, stageIndex == 3);
    }

    private static Take takeOf(CharacterDoc d) {
        org.json.JSONObject t = d.json.optJSONObject("take");
        Take take = t == null ? null : Take.fromJson(t);
        return take != null && take.n > 0 ? take : null;
    }

    /** An undo or redo changed the take in the file: the recorder follows (a pass in progress is left alone). */
    private void syncTake(CharacterDoc d) {
        if (inputs.recorder.recording()) return;
        Take have = inputs.recorder.take(), want = takeOf(d);
        boolean same = have == null ? want == null : have.sameAs(want);
        if (!same) inputs.recorder.setTake(want);
    }

    @Override
    public void toggleMic() {
        if (inputs.micOn()) {
            stopVoice();                                        // (a voice file drives the same mouth)
            micOff();
            return;
        }
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        micOn();
    }

    private void micOn() {
        voiceAsk++;                                             // a voice file still being read does not start over the microphone
        if (mic == null) mic = new com.fadcam.ui.faditor.avatar.MicVisemeSource();
        mic.setPcmTap((s, n, r) -> voiceCap.block(s, n, r, System.nanoTime()));          // what it hears in a pass becomes the take's voice
        cc.joycreator.avatar.perform.LipProfile lips = cc.joycreator.avatar.perform.LipProfileStore.load(this);   // P048: the person's own sounds, if they made them
        mic.setCentroids(lips == null ? null : lips.centroids());
        mic.start(this);
        inputs.mic(true);
        performPanel.tick();
    }

    /** Lets go of the microphone at once (leaving the room, or the chip tapped off). */
    private void micOff() {
        if (mic != null) mic.stop();
        inputs.mic(false);
        performPanel.tick();
    }

    private androidx.appcompat.app.AlertDialog lipSheet;

    @Override
    public void lipCalibrate() {                                // P048: Ah, Ee, Oo, Ss; the mouth then matches this voice
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_LIPCAL);
            return;
        }
        micOff();                                               // one microphone: the sheet takes it
        stopVoice();
        if (lipSheet != null) lipSheet.dismiss();
        lipSheet = cc.joycreator.avatar.ui.LipCalibrationSheet.show(this, cc.joycreator.avatar.perform.LipProfileStore.load(this) != null,
                new cc.joycreator.avatar.ui.LipCalibrationSheet.Result() {
                    @Override
                    public void learned(cc.joycreator.avatar.perform.LipProfile p) {
                        cc.joycreator.avatar.perform.LipProfileStore.save(AvatarRoomActivity.this, p);
                        JoyToast.done(AvatarRoomActivity.this, R.string.avatar_lipcal_done, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void cleared() {
                        cc.joycreator.avatar.perform.LipProfileStore.clear(AvatarRoomActivity.this);
                        JoyToast.done(AvatarRoomActivity.this, R.string.avatar_lipcal_cleared, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void noMic() {
                        JoyToast.error(AvatarRoomActivity.this, R.string.avatar_lipcal_nomic, Toast.LENGTH_LONG).show();
                    }
                });
    }

    @Override
    public void voiceFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*");
        try {
            startActivityForResult(i, REQ_VOICE);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    /** The sound is read into a mouth for every frame (Studio's own lip-sync), then plays while the mouth follows it. */
    private void startVoice(final Uri uri) {
        stopVoice();
        micOff();
        final int ask = voiceAsk;
        JoyFolderHome.io().execute(() -> {
            long ms = 0;
            try {
                android.media.MediaMetadataRetriever mr = new android.media.MediaMetadataRetriever();
                mr.setDataSource(this, uri);
                String d = mr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
                mr.release();
                ms = d == null ? 0 : Long.parseLong(d);
            } catch (Exception e) {
                Log.w(TAG, "sound length unknown", e);
            }
            final int n = (int) Math.min(Take.FPS * 600L, Math.ceil(ms / 1000.0 * Take.FPS) + 1);
            main.post(() -> {
                if (ask != voiceAsk) return;                     // (left the room, or another sound was asked for meanwhile)
                if (isFinishing() || n < 2) {
                    JoyToast.error(this, R.string.avatar_voice_none, Toast.LENGTH_LONG).show();
                    return;
                }
                cc.joycreator.avatar.studio.SoundLips.read(this, uri, t -> t, n, res -> {
                    if (isFinishing() || ask != voiceAsk) return;
                    if (res == null) {
                        JoyToast.error(this, R.string.avatar_voice_none, Toast.LENGTH_LONG).show();
                        return;
                    }
                    try {
                        android.media.MediaPlayer mp = new android.media.MediaPlayer();
                        mp.setDataSource(this, uri);
                        mp.prepare();
                        voiceOpen = (float[]) res[0];
                        voiceVis = (String[]) res[1];
                        voicePlayer = mp;
                        voicePcm = com.fadcam.ui.faditor.waveform.PcmSidecar.open(this, uri);
                        voiceFed = -1;
                        inputs.mic(true);
                        voiceStart = android.os.SystemClock.uptimeMillis();
                        mp.start();
                    } catch (Exception e) {
                        Log.w(TAG, "sound did not play", e);
                        JoyToast.error(this, R.string.avatar_voice_none, Toast.LENGTH_LONG).show();
                    }
                });
            });
        });
    }

    private void stopVoice() {
        voiceAsk++;
        voiceHushed = false;
        voicePcm = null;
        if (voicePlayer == null) return;
        try {
            voicePlayer.release();
        } catch (RuntimeException e) {
            Log.w(TAG, "sound did not stop cleanly", e);
        }
        voicePlayer = null;
        voiceOpen = null;
        voiceVis = null;
        inputs.mic(false);
    }

    /** A pass recorded while a voice file talks keeps the file's sound as the take's voice, as it keeps the microphone's. */
    private void feedVoice() {
        if (voicePcm == null || !inputs.recorder.recording()) {
            voiceFed = -1;
            return;
        }
        final int rate = com.fadcam.ui.faditor.waveform.PcmSidecar.RATE;
        int to = Math.min(voicePcm.frames, (int) ((android.os.SystemClock.uptimeMillis() - voiceStart) * rate / 1000L));
        if (voiceFed < 0) voiceFed = to;
        if (to <= voiceFed) return;
        short[] s = new short[to - voiceFed];
        for (int i = 0; i < s.length; i++) s[i] = (short) Math.max(-32768, Math.min(32767, Math.round(voicePcm.frameAt(voiceFed + i) * 32767f)));
        voiceFed = to;
        voiceCap.block(s, s.length, rate, System.nanoTime());
    }

    // ── the phone's sound: a call, an alarm, another player ─────────────────────────────────────────

    private com.fadcam.vislab.audio.SoundTurn soundTurn;
    /** A call stopped the voice file, or the take (each goes on after it). */
    private boolean voiceHushed, takeHushed;
    private long callAsked;

    /** Every frame: the room holds the phone's sound while it has something to say, and lets go of the microphone when a call has it. */
    private void soundTurnFrame() {
        boolean takeTalks = inputs.recorder.playing() && !inputs.recorder.recording() && takeVoicePlayer.sounding();
        boolean talks = voicePlayer != null || takeTalks || (sceneRoom != null && sceneRoom.isOpen() && sceneRoom.sounding());
        if (soundTurn == null && talks) soundTurn = new com.fadcam.vislab.audio.SoundTurn(this, new com.fadcam.vislab.audio.SoundTurn.Listener() {
            @Override
            public void hush(boolean on) {
                hushVoices(on);
            }

            @Override
            public void lost() {
                hushVoices(true);
                stopVoice();
                takeHushed = false;
                performPanel.tick();
            }
        });
        if (talks) soundTurn.take();
        else if (soundTurn != null && !soundTurn.hushed() && !inputs.recorder.playing()) soundTurn.give();   // (playing: between two rounds of the loop it is still ours)
        long now = android.os.SystemClock.uptimeMillis();
        if (inputs.micOn() && voicePlayer == null && now - callAsked >= 300) {     // (by the clock: a slow phone's twenty frames were seconds of silence)
            callAsked = now;
            int mode = ((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).getMode();
            if (mode == android.media.AudioManager.MODE_IN_CALL || mode == android.media.AudioManager.MODE_IN_COMMUNICATION) callHasMic();
        }
    }

    private void hushVoices(boolean on) {
        if (on) {
            takeHushed = inputs.recorder.playing() && !inputs.recorder.recording();
            if (takeHushed) inputs.recorder.stop();
            if (sceneRoom != null && sceneRoom.isOpen() && sceneRoom.sounding()) sceneRoom.stopAll();
            if (voicePlayer != null && !voiceHushed) {
                voicePlayer.pause();
                voiceHushed = true;
                if (inputs.recorder.recording()) endRecord();       // (a pass over a sound that stopped: kept up to here)
            }
        } else {
            if (takeHushed && !inputs.recorder.playing() && !inputs.recorder.recording()) inputs.recorder.play();
            takeHushed = false;
            if (voiceHushed && voicePlayer != null) {
                voiceStart = android.os.SystemClock.uptimeMillis() - voicePlayer.getCurrentPosition();
                voicePlayer.start();
            }
            voiceHushed = false;
        }
        performPanel.tick();
    }

    /** Android gives a call the microphone and everyone else silence: the pass is kept up to here instead of going on without a voice. */
    private void callHasMic() {
        boolean pass = inputs.recorder.recording();
        if (pass) endRecord();
        micOff();
        JoyToast.makeText(this, pass ? R.string.avatar_call_kept : R.string.avatar_call_mic, Toast.LENGTH_LONG).show();
    }

    @Override
    public void toggleFace() {
        if (inputs.faceOn()) {                                  // the pilot's chip: always, then only while talking, then off
            if (inputs.faceDrive().mode() == cc.joycreator.avatar.face.FaceDrive.Mode.ALWAYS) {
                inputs.faceDrive().setMode(cc.joycreator.avatar.face.FaceDrive.Mode.TALK);
                performPanel.tick();
                return;
            }
            faceOff();
            return;
        }
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.CAMERA)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_CAMERA);
            return;
        }
        faceOn();
    }

    private com.fadcam.ui.faditor.avatar.face.FacePreviewView facePreview;

    @Override
    public void recentreFace() {
        if (faceCapture != null) faceCapture.setNeutral();
        inputs.faceDrive().recentre();                          // (and the head moves from where the pad is now)
    }

    private cc.joycreator.avatar.face.DirectionPrompts dirPrompts;
    private androidx.appcompat.app.AlertDialog dirDialog;
    private int dirShown = -1;
    private static final int[] DIR_WORDS = {R.string.avatar_face_dir_yaw, R.string.avatar_face_dir_pitch, R.string.avatar_face_dir_roll,
            R.string.avatar_face_dir_lean, R.string.avatar_face_dir_eye};

    /** Check directions (the pilot's): five short moves, each read by itself; the frame loop moves them on. */
    @Override
    public void checkDirections() {
        if (faceCapture == null || !inputs.faceOn()) return;
        final com.fadcam.ui.faditor.avatar.face.FaceCapture fc = faceCapture;
        dirPrompts = new cc.joycreator.avatar.face.DirectionPrompts(new cc.joycreator.avatar.face.DirectionPrompts.Face() {
            @Override
            public void check(String what) {
                fc.checkDirection(what);
            }

            @Override
            public com.fadcam.ui.faditor.avatar.face.FaceCalibration.DirectionCheck last() {
                return fc.lastDirectionCheck();
            }
        });
        dirShown = -1;
        dirDialog = com.fadcam.ui.faditor.StudioDialog.builder(this).kind(com.fadcam.ui.dialogkit.DialogKind.WORKING)
                .setTitle(R.string.avatar_face_dirs_title)
                .setMessage("")
                .setNegativeButton(R.string.avatar_face_dirs_stop, (d, w) -> finishDirections())
                .setCancelable(false)
                .create();
        dirDialog.show();
        dirPrompts.start(System.nanoTime());
        showDirection();
    }

    private void showDirection() {
        if (dirDialog == null || dirPrompts == null || dirPrompts.prompt() < 0 || dirPrompts.prompt() == dirShown) return;
        dirShown = dirPrompts.prompt();
        dirDialog.setMessage(getString(R.string.avatar_face_dirs_step, dirShown + 1, DIR_WORDS.length, getString(DIR_WORDS[dirShown]))
                + "\n\n" + getString(R.string.avatar_face_dirs_note));
    }

    private void finishDirections() {
        if (dirPrompts == null) return;
        int n = dirPrompts.answered();
        dirPrompts.stop();
        dirPrompts = null;
        if (dirDialog != null && dirDialog.isShowing()) dirDialog.dismiss();
        dirDialog = null;
        JoyToast.makeText(this, n == 0 ? getString(R.string.avatar_face_dirs_none) : n == DIR_WORDS.length ? getString(R.string.avatar_face_dirs_all)
                : getString(R.string.avatar_face_dirs_some, n, DIR_WORDS.length), Toast.LENGTH_LONG).show();
    }

    // ── face pins in Set up (FACE-1: the pilot's al-facepins.js card and markers) ──────────────────────────

    @Override
    public void guessFan(String setId) {
        guessPins(setId, "fan");
    }

    /**
     * Try this drawing (item 23, the pilot's lockForce + setLive): Perform, alive, with ONLY this drawing of the limb, to see how it
     * bends. The next change of stage lets it go (selectStage clears every tried drawing).
     */
    @Override
    public void tryOnly(String setId, String kidId) {
        selectStage(3);
        forced.clear();
        forced.put(setId, kidId);
        glStage.setForce(new java.util.HashMap<>(forced));
        JoyToast.makeText(this, R.string.avatar_trying_only, Toast.LENGTH_LONG).show();
    }

    /** See it flipped, on the whole character's card: the still picture shown turned round while building. */
    private boolean seeFlipped;

    @Override
    public boolean seeFlipped() {
        return seeFlipped;
    }

    @Override
    public void setSeeFlipped(boolean on) {
        seeFlipped = on;
        redraw();
    }

    @Override
    public android.view.View facePinsSection(CharacterDoc.Node node) {
        String r = node == null || node.role == null ? "" : node.role;
        if (node == null || r.startsWith("arm") || r.startsWith("leg") || r.startsWith("hand") || r.startsWith("foot")) return null;
        android.view.View pins = new cc.joycreator.avatar.face.FacePinsSection(this, this, node.id);
        org.json.JSONObject head = character == null ? null : cc.joycreator.avatar.solve.MaskBend.headSet(character.json.optJSONObject("root"));
        android.view.View mask = head != null && (node.id.equals(head.optString("id")) || "head".equals(r)) ? faceMask.section() : null;
        if (mask == null) return pins;                                  // FACE-2: the head's card also carries the face mask, beside Face pins
        android.widget.LinearLayout both = new android.widget.LinearLayout(this);
        both.setOrientation(android.widget.LinearLayout.VERTICAL);
        both.addView(pins);
        both.addView(mask);
        return both;
    }

    @Override
    public org.json.JSONObject character() {
        return character == null ? new org.json.JSONObject() : character.json;
    }

    @Override
    public boolean facePinsOpen() {
        return facePinsOpen;
    }

    @Override
    public void setFacePinsOpen(boolean on) {
        facePinsOpen = on;
        pendingPoint = -1;
        refreshPins();
        redraw();
    }

    @Override
    public int pendingPoint() {
        return pendingPoint;
    }

    @Override
    public void pickPoint(int pt) {
        pendingPoint = pt;
    }

    @Override
    public String pickedFacePin() {
        return pickedPin;
    }

    @Override
    public void pickFacePin(String id) {
        pickedPin = id;
        if (character != null) parts.show(character, inHand, stageIndex);
    }

    /** Face-size units to the character's own: half the head's width, at least 20 (the pilot's). */
    private double facePinScale() {
        CharacterDoc.Node hd = null;
        for (CharacterDoc.Node k : character == null ? java.util.Collections.<CharacterDoc.Node>emptyList() : allNodes()) if ("head".equals(k.role)) { hd = k; break; }
        cc.joycreator.avatar.ui.PoseRenderer pr = stage.renderer();
        double[] b = hd == null || pr == null ? null : pr.restBounds(hd);
        return b == null || b.length < 4 ? 60 : Math.max(20, (b[2] - b[0]) * 0.5);
    }

    private java.util.List<CharacterDoc.Node> allNodes() {
        java.util.List<CharacterDoc.Node> out = new java.util.ArrayList<>();
        character.walk((n, depth, parent) -> out.add(n));
        return out;
    }

    @Override
    public void dropFacePin(String nodeId, double x, double y, int pt) {
        final double k = facePinScale();
        final String[] made = new String[1];
        edit.apply(getString(R.string.avatar_step_facepin_add), d -> {
            org.json.JSONObject n = d.find(nodeId).json;
            cc.joycreator.avatar.face.FacePins.sheetMesh(n);
            org.json.JSONObject pin = cc.joycreator.avatar.file.Reshape.dropPin(n, null, x, y, (nid, px, py, w) -> glStage.warpAt(nid, px, py, w));
            made[0] = cc.joycreator.avatar.face.FacePins.bind(d.json, n, pin.getString("id"), pt, true, k);
        });
        pendingPoint = -1;
        pickedPin = made[0];
        if (inputs.faceOn()) watchFacePins();
        if (character != null) parts.show(character, inHand, stageIndex);
    }

    @Override
    public void moveFacePin(String nodeId, String pinId, double x, double y) {
        edit.apply(getString(R.string.avatar_step_facepin_move), d -> {
            org.json.JSONObject mesh = d.find(nodeId).json.getJSONObject("mesh");
            org.json.JSONArray pins = mesh.getJSONArray("pins");
            for (int i = 0; i < pins.length(); i++) {
                org.json.JSONObject q = pins.getJSONObject(i);
                if (pinId.equals(q.optString("id"))) { q.put("x", Math.round(x)); q.put("y", Math.round(y)); }
            }
        });
    }

    @Override
    public void facePinStrength(String id, double v) {
        edit.apply(getString(R.string.avatar_step_facepin_strength), d -> cc.joycreator.avatar.face.FacePins.strength(d.json, id, v));
    }

    @Override
    public void removeFacePin(String id) {
        edit.apply(getString(R.string.avatar_step_facepin_remove), d -> cc.joycreator.avatar.face.FacePins.unbind(d.json, id));
        if (id.equals(pickedPin)) pickedPin = null;
        if (character != null) parts.show(character, inHand, stageIndex);
    }

    @Override
    public void allFacePins(double g) {
        edit.apply(getString(R.string.avatar_step_facepins_all), d -> cc.joycreator.avatar.face.FacePins.setGain(d.json, d.json.getJSONObject("root"), g));
    }

    /** Face pins still on a single slice of a head (made before one piece) move onto the head's whole drawing, where they show. */
    @Override
    public void facePinsOnePiece() {
        if (character == null) return;
        final double k = facePinScale();
        java.util.List<double[]> at = new java.util.ArrayList<>();
        java.util.List<String[]> todo = new java.util.ArrayList<>();
        org.json.JSONArray l = cc.joycreator.avatar.face.FacePins.list(character.json);
        for (int i = 0; i < l.length(); i++) {
            org.json.JSONObject q = l.optJSONObject(i);
            CharacterDoc.Node n = character.find(q.optString("node"));
            org.json.JSONObject sh = n == null ? null : cc.joycreator.avatar.face.FacePins.sheetOf(character.json, n.json);
            if (n == null || sh == null || sh == n.json) continue;
            org.json.JSONObject pin = null;
            org.json.JSONObject mesh = n.json.optJSONObject("mesh");
            org.json.JSONArray pins = mesh == null ? null : mesh.optJSONArray("pins");
            for (int j = 0; pins != null && j < pins.length(); j++) if (q.optString("pin").equals(pins.optJSONObject(j).optString("id"))) pin = pins.optJSONObject(j);
            double[] m = glStage.matrix(n.id), ms = glStage.matrix(sh.optString("id"));
            if (pin == null || m == null || ms == null) continue;
            double px = m[0] * pin.optDouble("x") + m[2] * pin.optDouble("y") + m[4], py = m[1] * pin.optDouble("x") + m[3] * pin.optDouble("y") + m[5];
            double det = ms[0] * ms[3] - ms[1] * ms[2];
            if (Math.abs(det) < 1e-9) continue;
            double ix = px - ms[4], iy = py - ms[5];
            at.add(new double[]{(ms[3] * ix - ms[2] * iy) / det, (-ms[1] * ix + ms[0] * iy) / det, q.optInt("point"), q.has("amt") ? q.optDouble("amt", 1) : 1});
            todo.add(new String[]{q.optString("id"), sh.optString("id")});
        }
        if (todo.isEmpty()) return;
        edit.apply(getString(R.string.avatar_step_facepins_one_piece), d -> {
            for (int i = 0; i < todo.size(); i++) {
                double[] t = at.get(i);
                cc.joycreator.avatar.face.FacePins.unbind(d.json, todo.get(i)[0]);
                org.json.JSONObject sh = d.find(todo.get(i)[1]).json;
                cc.joycreator.avatar.face.FacePins.sheetMesh(sh);
                org.json.JSONObject pin = cc.joycreator.avatar.file.Reshape.dropPin(sh, null, t[0], t[1], (nid, px, py, w) -> glStage.warpAt(nid, px, py, w));
                String nid = cc.joycreator.avatar.face.FacePins.bind(d.json, sh, pin.getString("id"), (int) t[2], true, k);
                cc.joycreator.avatar.face.FacePins.strength(d.json, nid, t[3]);
            }
        });
        if (character != null) parts.show(character, inHand, stageIndex);
    }

    /** The face camera watches the points the character's face pins follow (their lanes ride a take as the pilot's). */
    private void watchFacePins() {
        if (faceCapture == null || character == null) return;
        org.json.JSONArray fp = character.json.optJSONArray("facePins");
        java.util.LinkedHashSet<Integer> pts = new java.util.LinkedHashSet<>();
        for (int i = 0; fp != null && i < fp.length(); i++) {
            org.json.JSONObject p = fp.optJSONObject(i);
            if (p != null && p.has("point")) pts.add(p.optInt("point"));
        }
        for (int v : cc.joycreator.avatar.face.MaskDrive.watch(maskSet)) pts.add(v);   // FACE-2: the face mask's points too
        int[] a = new int[pts.size()];
        int j = 0;
        for (int v : pts) a[j++] = v;
        faceCapture.watchPoints(a);
    }

    /** The drawer for walking with your face (null: this character does not walk). */
    @Override
    public View faceWalkDrawer() {
        if (walker == null || !walker.canWalk()) return null;
        if (faceWalkDrawer == null) faceWalkDrawer = new cc.joycreator.avatar.face.FaceWalkDrawer(this, faceWalk, new cc.joycreator.avatar.face.FaceWalkDrawer.Host() {
            @Override
            public boolean faceCameraOn() {
                return inputs.faceOn();
            }

            @Override
            public boolean walksInDepth() {
                return walker != null && walker.canWalk();
            }
        });
        else faceWalkDrawer.paint();
        return faceWalkDrawer;
    }

    /**
     * Once a frame in Perform, before the walker steps: the depth model while depth is in use (the face's Closer and further,
     * Up close), then walking with your face (the pilot's al-face-walk.js and al-depth-walk.js).
     */
    private void faceWalkStep(double dt) {
        if (character == null) return;
        if (bodyBox == null || (frameNo & 31) == 0) {
            org.json.JSONObject r = character.json.optJSONObject("root");
            CharacterDoc.Node k = r == null ? null : character.find(r.optString("id"));
            cc.joycreator.avatar.ui.PoseRenderer pr = stage.renderer();
            double[] b = k == null || pr == null ? null : pr.restBounds(k);
            if (b != null && b.length >= 4) bodyBox = b;
        }
        boolean depth = walker.canWalk() && (faceWalk.closer() || faceWalk.upClose() || (stick != null && stick.depthOn()));
        cc.joycreator.avatar.perform.DepthWalk.prep(walker, depth, character.json, bodyBox);
        double h = bodyBox == null ? character.json.optDouble("h", 512) : bodyBox[3] - bodyBox[1];
        double lim = 0.7 * (bodyBox == null ? character.json.optDouble("w", 512) : bodyBox[2] - bodyBox[0]);
        boolean replay = inputs.recorder.playing() && !inputs.recorder.recording();
        if (legsOf != walker) {
            legs = new cc.joycreator.avatar.face.WalkerLegs(walker);
            legsOf = walker;
        }
        faceWalk.step(dt, inputs.faceNow(), legs, h, lim, replay);
        // room for it to come close: below the feet and either side (the pilot's Perform fit while depth is in use)
        boolean room = walker.z != null && bodyBox != null;
        stage.setRoom(room ? (float) (0.495 * h) : 0, room ? (float) (lim) : 0);
    }

    @Override
    public boolean faceMirror() {                               // (on = like your reflection: the engine's flag is the opposite)
        return cc.joycreator.avatar.face.MirrorChip.on(faceCapture == null ? null : faceCapture.tuning());
    }

    @Override
    public void setFaceMirror(boolean on) {
        if (faceCapture == null) return;
        com.fadcam.ui.faditor.avatar.face.FaceTuning t = faceCapture.tuning();
        cc.joycreator.avatar.face.MirrorChip.set(t, on);
        faceCapture.setTuning(t);
    }

    // ── shoulder shrugs (SHRUG-1: the pilot's al-pose.js) ──────────────────────────────────────────────────────

    private boolean shrugTried, shoulderHinted;

    /** The face capture, made when first asked for (its settings are this phone's; the camera starts only with Face). */
    private com.fadcam.ui.faditor.avatar.face.FaceCapture faceCaptureNow() {
        if (faceCapture == null) {
            faceCapture = new com.fadcam.ui.faditor.avatar.face.FaceCapture(this);
            faceCapture.setOnCamerasKnown(() -> {                   // (cameras per tracker: the chips can show now)
                if (stageIndex >= 2 && character != null) performPanel.bind(character, stageIndex == 3);
            });
            syncCameras();
        }
        return faceCapture;
    }

    // ── cameras per tracker (the owner, 11-27: one person acts the body, another does the face) ─────────────

    @Override
    public java.util.List<String> cameraChoices() {
        return faceCaptureNow().cameraChoices();
    }

    @Override
    public String faceCamera() {
        org.json.JSONObject st = character == null ? null : character.json.optJSONObject("settings");
        return st == null ? com.fadcam.ui.faditor.avatar.face.CameraPlan.FRONT : st.optString("faceCamera", com.fadcam.ui.faditor.avatar.face.CameraPlan.FRONT);
    }

    @Override
    public String bodyCamera() {
        org.json.JSONObject st = character == null ? null : character.json.optJSONObject("settings");
        return st == null ? faceCamera() : st.optString("bodyCamera", faceCamera());   // (one camera for both until chosen)
    }

    @Override
    public void setCamera(boolean body, String key) {
        int word = "back-wide".equals(key) ? R.string.avatar_cam_back_wide : "back".equals(key) ? R.string.avatar_cam_back : R.string.avatar_cam_front;
        edit.apply(getString(body ? R.string.avatar_step_body_camera : R.string.avatar_step_face_camera, getString(word)),
                d -> setPath(d.json, body ? "settings.bodyCamera" : "settings.faceCamera", key));   // (the step's listener opens it and redraws the chips)
    }

    @Override
    public boolean camerasRefused() {
        return faceCapture != null && faceCapture.camerasRefused();
    }

    private String camerasSeen;

    /** The face capture follows the character's camera choices (a step, an undo, another character); the panel too. */
    private void syncCameras() {
        if (faceCapture == null || character == null) return;
        String now = faceCamera() + "/" + bodyCamera();
        faceCapture.setCameras(faceCamera(), bodyCamera());
        if (camerasSeen != null && !camerasSeen.equals(now) && stageIndex >= 2) performPanel.bind(character, stageIndex == 3);
        camerasSeen = now;
    }

    @Override
    public boolean shouldersShown() {
        return character != null && faceCaptureNow().canReadShoulders() && cc.joycreator.avatar.face.Shrugs.drives(character.json);
    }

    @Override
    public boolean shouldersOn() {
        return faceCaptureNow().shouldersOn();
    }

    @Override
    public void setShouldersOn(boolean on) {
        faceCaptureNow().setShouldersOn(on);
        shoulderHinted = false;
    }

    @Override
    public float shoulderSensitivity() {
        return faceCaptureNow().shoulderSensitivity();
    }

    @Override
    public void setShoulderSensitivity(float v) {
        faceCaptureNow().setShoulderSensitivity(v);
    }

    @Override
    public void setShrugs(boolean on, String stepName) {
        edit.apply(stepName, d -> cc.joycreator.avatar.face.Shrugs.setOn(d.json, on, shrugBounds()));
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    @Override
    public void setShrugAmount(boolean arms, double px, String stepName) {
        edit.apply(stepName, d -> cc.joycreator.avatar.face.Shrugs.setAmount(d.json, arms, px));
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    @Override
    public void tryShrug(double v) {
        inputs.tryShrug(v);
    }

    private cc.joycreator.avatar.face.Shrugs.Bounds shrugBounds() {
        return n -> {
            CharacterDoc.Node k = character.find(n.optString("id"));
            cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
            return k == null || r == null ? null : r.restBounds(k);
        };
    }

    /**
     * Each frame while the camera reads the shoulders: the first time they are seen, the character is set up to shrug (one
     * undo step, said in a toast); out of the picture for a while, a word on how to bring them in (once per tick of Shoulders).
     */
    private void watchShoulders() {
        com.fadcam.ui.faditor.avatar.face.FaceCapture fc = faceCapture;
        if (fc == null || !fc.shouldersOn() || !fc.canReadShoulders() || character == null) return;
        if (fc.shouldersSeen()) {
            if (shrugTried) return;
            shrugTried = true;
            if (cc.joycreator.avatar.face.Shrugs.canRig(character.json)
                    && edit.apply(getString(R.string.avatar_step_shrugs_set_up), d -> cc.joycreator.avatar.face.Shrugs.rig(d.json, shrugBounds())))
                JoyToast.makeText(this, getString(R.string.avatar_shrugs_set_up, character.name.isEmpty() ? getString(R.string.avatar_untitled) : character.name),
                        Toast.LENGTH_LONG).show();
        } else if (!shoulderHinted && fc.shouldersUnseenSeconds() > 2.5) {
            shoulderHinted = true;
            JoyToast.selectFirst(this, R.string.avatar_shoulders_hint, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public View facePreview() {
        if (facePreview == null) facePreview = new com.fadcam.ui.faditor.avatar.face.FacePreviewView(this);
        return facePreview;
    }

    private void faceOn() {
        try {
            faceCaptureNow();
            faceCapture.setPreview(facePreview instanceof com.fadcam.ui.faditor.avatar.MediaPipeTrackingSource.PreviewSink ? (com.fadcam.ui.faditor.avatar.MediaPipeTrackingSource.PreviewSink) facePreview : null, false);
            faceCapture.start();
            inputs.face(true);
            watchFacePins();
        } catch (RuntimeException e) {
            Log.w(TAG, "face camera did not start", e);
            JoyToast.error(this, R.string.avatar_face_failed, Toast.LENGTH_LONG).show();
        }
        if (faceWalkDrawer != null) faceWalkDrawer.paint();
        performPanel.tick();
    }

    /** Lets go of the camera at once (leaving the room, or the chip tapped off). */
    private void faceOff() {
        if (faceCapture != null) {
            faceCapture.stop();
            faceCapture.setPreview(null, false);
        }
        if (facePreview != null) facePreview.setCameraOn(false);
        inputs.face(false);
        if (faceWalkDrawer != null) faceWalkDrawer.paint();
        performPanel.tick();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        roomChat.onRequestPermissionsResult(req, perms, results);
        if (results.length > 0 && results[0] != android.content.pm.PackageManager.PERMISSION_GRANTED && !isFinishing()) {
            if (req == REQ_CAMERA) sayRefused(android.Manifest.permission.CAMERA, R.string.avatar_no_camera);
            else if (req == REQ_LIPCAL) sayRefused(android.Manifest.permission.RECORD_AUDIO, R.string.avatar_lipcal_nomic);
            else if (req == REQ_MIC) sayRefused(android.Manifest.permission.RECORD_AUDIO, R.string.avatar_no_mic);
        }
        if (req == REQ_CAMERA && results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED && !isFinishing()
                && (stageIndex >= 2 || faceMask.testing())) faceOn();   // (FACE-2: the face mask's Test asked for it in Set up)
        if (req == REQ_LIPCAL && results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED && !isFinishing()) lipCalibrate();
        if (req == REQ_MIC && results.length > 0&& results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED && !isFinishing()
                && stageIndex >= 2) micOn();            // a permission granted late never starts capture outside Perform
    }

    /** A no to the camera or the microphone, said once per ask; when Android will not ask again, with the way to the app's settings. */
    private void sayRefused(String permission, int words) {
        JoyToast t = JoyToast.warn(this, words, Toast.LENGTH_LONG);
        if (!shouldShowRequestPermissionRationale(permission)) t.action(getString(R.string.avatar_perm_settings), () -> {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null)));
            } catch (Exception e) {
                Log.w(TAG, "no app settings screen", e);
                JoyToast.warn(this, R.string.no_app_settings_page, Toast.LENGTH_LONG).show();
            }
        });
        t.show();
    }

    /** The microphone's shape names as the character's mouth shapes. */
    private static final String[] MIC_SHAPES = {"Neutral", "Aa", "Ee", "W-Oo", "M", "S"};

    /** How big the character is, for the joystick's speed (a body height a second at the rim). */
    private void stickSize() {
        if (stick == null || character == null) return;
        org.json.JSONObject r = character.json.optJSONObject("root");
        CharacterDoc.Node k = r == null ? null : character.find(r.optString("id"));
        cc.joycreator.avatar.ui.PoseRenderer pr = stage.renderer();
        double[] b = k == null || pr == null ? null : pr.restBounds(k);
        if (b != null && b.length >= 4) stick.setBodySize(b[2] - b[0], b[3] - b[1]);
    }

    @Override
    public cc.joycreator.avatar.perform.Stick stick() {
        return stick;
    }

    @Override
    public boolean stickOpen() {
        return getSharedPreferences("avatar_room", MODE_PRIVATE).getBoolean(STICK_PREF, false);
    }

    @Override
    public void setStickOpen(boolean on) {
        if (!on && stick != null) stick.release();
        getSharedPreferences("avatar_room", MODE_PRIVATE).edit().putBoolean(STICK_PREF, on).apply();
    }

    /** The joystick's open/closed memory. A new name (audit item 32, 12-05): the old "stick" had been left on, so Perform opened with
     *  the joystick taking a third of the width; the pilot starts with it put away, and so does every phone from here. */
    static final String STICK_PREF = "stick_open";

    @Override
    public void openStickGestures() {
        if (stick == null) return;
        cc.joycreator.avatar.ui.StickSheet.show(this, stick, characterName(), new cc.joycreator.avatar.ui.StickSheet.Host() {
            @Override
            public void setSlot(String slot, String key, String step) {
                edit.apply(step, doc -> cc.joycreator.avatar.perform.Stick.setSlot(doc.json, slot, key));
            }

            @Override
            public void setDepth(boolean on, String step) {
                edit.apply(step, doc -> cc.joycreator.avatar.perform.Stick.setDepth(doc.json, on));
            }

            @Override
            public void setAngle(int deg, String step) {
                edit.apply(step, doc -> cc.joycreator.avatar.perform.Stick.setAngle(doc.json, deg));
            }
        });
    }

    @Override
    public void setSetting(String key, boolean on, String stepName) {
        edit.apply(stepName, doc -> {
            org.json.JSONObject st = doc.json.optJSONObject("settings");
            if (st == null) {
                st = new org.json.JSONObject();
                doc.json.put("settings", st);
            }
            st.put(key, on);
        });
    }

    @Override
    public void setSettingText(String key, String value, String stepName) {
        edit.apply(stepName, doc -> {
            org.json.JSONObject st = doc.json.optJSONObject("settings");
            if (st == null) {
                st = new org.json.JSONObject();
                doc.json.put("settings", st);
            }
            st.put(key, value);
        });
    }

    @Override
    public Inputs inputs() {
        return inputs;
    }

    @Override
    public void toggleRecord() {
        if (inputs.recorder.recording()) endRecord();
        else if (sceneRoom != null && sceneRoom.inUse() && sceneRoom.hand() == null) {
            // AVA-f: in a scene nobody is in hand until a character has come in; a pass started then was dropped
            // when the hand arrived mid-pass, without a word. Say so and record nothing yet.
            JoyToast.makeText(this, R.string.avatar_scene_record_wait, Toast.LENGTH_SHORT).show();
        } else {
            inputs.recorder.stop();
            Take had = inputs.recorder.take();
            passFresh = had == null || had.n == 0;
            voiceBackup = currentTakeVoice();
            voiceBackupKept = true;
            inputs.record();
            voiceCap.begin(System.nanoTime());
            wasRecording = true;
        }
        performPanel.tick();
    }

    /** The voice of the take in hand: the character's own, or in a scene the scene's take of the one in hand (null: none). */
    private org.json.JSONObject currentTakeVoice() {
        if (sceneRoom != null && sceneRoom.inUse()) return sceneRoom.handVoice();
        org.json.JSONObject dt = character == null ? null : character.json.optJSONObject("take");
        return dt == null ? null : dt.optJSONObject("voice");
    }

    /** The take's voice as it was when the pass began (null: none), for taking the pass back; whether this pass began a fresh take. */
    private org.json.JSONObject voiceBackup;
    private boolean voiceBackupKept, passFresh;

    /** An adjustment of the take's JSON (its voice) after it is written. */
    private interface TakeTweak {
        void apply(org.json.JSONObject take) throws org.json.JSONException;
    }
    private final cc.joycreator.avatar.perform.VoiceCapture voiceCap = new cc.joycreator.avatar.perform.VoiceCapture();
    /** The take's voice, played with the take (play, scrub and the loop in step). */
    private final cc.joycreator.avatar.perform.TakeVoicePlayer takeVoicePlayer = new cc.joycreator.avatar.perform.TakeVoicePlayer();

    /** Ends a pass and keeps the take as ONE named undo step. */
    private void endRecord() {
        inputs.recorder.stop();
        wasRecording = false;
        final Take t = inputs.recorder.take();
        TakeTweak voice = null;
        try {
            if (t != null && t.n > 0 && voiceCap.heardAnything()) {                // the Mic was on in this pass: its sound over the old voice (none, for a fresh take)
                org.json.JSONObject old = passFresh ? null : currentTakeVoice();
                final org.json.JSONObject nv = cc.joycreator.avatar.perform.TakeVoiceFile.compose(voiceCap, t.seconds(), old, inputs.recorder.clock());
                if (nv != null) voice = tk -> tk.put("voice", nv);
            } else if (passFresh) voice = tk -> tk.remove("voice");                  // a fresh take with no sound has none of the old take's
        } catch (Exception e) {
            Log.w(TAG, "the take's voice could not be kept", e);
        }
        voiceCap.cancel();
        commitTake(getString(R.string.avatar_step_record), voice);
    }

    private void commitTake(String stepName) {
        commitTake(stepName, null);
    }

    /** {@code tweak} adjusts the take's JSON after it is written (its voice); without one the voice is kept, made as long as the take. */
    private void commitTake(String stepName, TakeTweak tweak) {
        if (sceneRoom != null && sceneRoom.inUse() && sceneRoom.hand() != null) {      // in a scene the take belongs to the scene, and so does its voice (kept the way a character keeps its own)
            final Take st = inputs.recorder.take();
            org.json.JSONObject sv = null;
            if (st != null && st.n > 0) {
                try {
                    org.json.JSONObject before = new org.json.JSONObject();
                    if (sceneRoom.handVoice() != null) before.put("voice", sceneRoom.handVoice());
                    org.json.JSONObject tj = st.toJson(before);
                    if (tweak != null) tweak.apply(tj);
                    cc.joycreator.avatar.perform.TakeVoiceFile.fit(tj, st.seconds());
                    sv = tj.optJSONObject("voice");
                } catch (org.json.JSONException e) {
                    Log.w(TAG, "the scene take's voice could not be kept", e);
                }
            }
            sceneRoom.takeKept(st, sv);
            return;
        }
        if (edit == null) return;
        final Take t = inputs.recorder.take();
        edit.apply(stepName, doc -> {
            if (t == null || t.n == 0) doc.json.remove("take");
            else {
                org.json.JSONObject tj = t.toJson(doc.json.optJSONObject("take"));          // (a take's voice stays through a pass)
                if (tweak != null) tweak.apply(tj);
                cc.joycreator.avatar.perform.TakeVoiceFile.fit(tj, t.seconds());
                doc.json.put("take", tj);
            }
        });
    }

    @Override
    public void togglePlay() {
        if (inputs.recorder.recording()) return;
        if (inputs.recorder.playing()) inputs.recorder.stop();
        else inputs.recorder.play();
        performPanel.tick();
    }

    @Override
    public void takeBack() {
        if (inputs.recorder.recording() || !inputs.recorder.undoPass()) return;
        final org.json.JSONObject back = voiceBackup;
        TakeTweak voice = !voiceBackupKept ? null : tk -> {          // the pass's voice goes with it
            if (back == null) tk.remove("voice");
            else tk.put("voice", back);
        };
        voiceBackupKept = false;
        commitTake(getString(R.string.avatar_step_take_back), voice);
        performPanel.tick();
    }

    /** AVA-j: the pose chips and the diamond line in Perform's take bar. */
    @Override
    public cc.joycreator.avatar.ui.PoseKeyBar.Host poseKeys() {
        return keysLooks;
    }

    /** AVA-j: the Menu's shelf of saved looks (none without a character). */
    @Override
    public View looksShelf(android.content.Context c, Runnable close) {
        return keysLooks == null || character == null ? null : keysLooks.menuShelf(c, close);
    }

    @Override
    public void clearTake() {
        if (inputs.recorder.take() == null) return;
        com.fadcam.ui.faditor.StudioDialog.danger(this).kind(DialogKind.DELETE)
                .setTitle(R.string.avatar_clear_ask)
                .setPositiveButton(R.string.avatar_clear_yes, (dl, w) -> clearTakeNow())
                .setNegativeButton(R.string.avatar_clear_no, null)
                .show();
    }

    void clearTakeNow() {
        inputs.recorder.clear();
        commitTake(getString(R.string.avatar_step_clear_take));
        performPanel.tick();
    }

    private final android.view.Choreographer.FrameCallback frameLoop = new android.view.Choreographer.FrameCallback() {
        @Override
        public void doFrame(long ns) {
            if (!looping) return;
            if (lastFrameNs != 0 && ns <= lastFrameNs) {        // item 43: the same frame time again (after a late frame) is no step
                repeatedFrames++;
                android.view.Choreographer.getInstance().postFrameCallback(this);
                return;
            }
            double dt = lastFrameNs == 0 ? 1 / 60.0 : Math.min(0.1, (ns - lastFrameNs) / 1e9);
            lastFrameNs = ns;
            frame(dt);
            soundTurnFrame();
            android.view.Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private cc.joycreator.avatar.solve.Signals lastLive;       // the last living frame's signals: what Hold this pose keeps

    /**
     * The pilot's stage framing, every frame (audit item 6): alive and travelling, room to walk; the strip and its buttons never
     * over the feet; in Motion and Perform the dashed ground line and the quiet rings on hands, feet and pins.
     */
    private void stageAidsFrame() {
        boolean live = stageIndex >= 2 && heldPose == null;
        stage.setWalkRoom(live && walker != null && walker.travels());
        stage.setLiveAids(live && walker != null ? walker.groundLine() : null, null);
        glStage.setRings(live && glWorks && (landmarks == null || !landmarks.isOpen()));   // item 43: the rings move with the character, on the GPU stage
        followPick();
        paintHint();
        int strip = sceneUi == null ? 0 : sceneUi.coveredBottom(), below = strip;
        if (stageFoot != null) {                                 // lane F: the row on the picture sits just above the strip; the character above both
            stageFoot.refresh();
            View f = stageFoot.view();
            android.widget.FrameLayout.LayoutParams fl = (android.widget.FrameLayout.LayoutParams) f.getLayoutParams();
            int want = strip + px(10);
            if (fl.bottomMargin != want) {
                fl.bottomMargin = want;
                f.setLayoutParams(fl);
            }
            if (f.getVisibility() == View.VISIBLE && f.getHeight() > 0) below = Math.max(below, want + f.getHeight() + px(6));
            if (stageIndex == 1 && inHand != null && !reshaping) below += px(cc.joycreator.avatar.ui.BoxLayer.TURN_STALK_DP + 14);   // the box's turn handle hangs below it: never on the row
        }
        stage.setCover(hintPill != null && hintPill.getVisibility() == View.VISIBLE && hintPill.getHeight() > 0 ? hintPill.getBottom() + px(4) : 0,
                below);
    }

    /** Lane F, checklist 28/29: what the row on the picture asks of the room. */
    private cc.joycreator.avatar.ui.StageFoot.Host footHost() {
        return new cc.joycreator.avatar.ui.StageFoot.Host() {
            @Override
            public int stageIndex() {
                return sceneRoom != null && sceneRoom.isOpen() || showLayers || (landmarks != null && landmarks.isOpen()) ? -1 : stageIndex;
            }

            @Override
            public CharacterDoc doc() {
                return character;
            }

            @Override
            public String poseEditing() {
                return AvatarRoomActivity.this.poseEditing();
            }

            @Override
            public void editStance(String idOrNull) {
                AvatarRoomActivity.this.editStance(idOrNull);
            }

            @Override
            public void addStance() {
                AvatarRoomActivity.this.addStance();
            }

            @Override
            public boolean stanceOn(String trig) {
                return trig != null && inputs.trigOn(trig);
            }

            @Override
            public void sendToStance(String idOrNull) {
                org.json.JSONArray ps = character == null ? null : character.json.optJSONArray("poses");
                for (int i = 0; ps != null && i < ps.length(); i++) {
                    org.json.JSONObject p = ps.optJSONObject(i);
                    String trig = p == null ? "" : p.optString("trig");
                    if (!trig.isEmpty()) inputs.setTrig(trig, p.optString("id").equals(idOrNull));
                }
            }

            @Override
            public void backToArrange() {
                selectStage(1);
            }

            @Override
            public void holdThisPose() {
                if (heldPose == null) toggleHold();               // frozen as it is, then Set up (as the pilot's)
            }
        };
    }

    private void frame(double dt) {
        if (sceneUi != null) sceneUi.tick(dt);                  // the frame, the strip and the shot's camera (slice 3)
        stageAidsFrame();
        glStage.setOnion(onionOn && stageIndex < 2 && character != null
                ? cc.joycreator.avatar.ui.StageAids.onionSet(character.json.optJSONObject("root"), inHand) : null);
        if (heldPose != null && !(sceneRoom != null && sceneRoom.isOpen())) {        // Hold this pose: the character stays as it was, in every stage
            stage.setSignals(stageIndex < 2 ? null : lastSignals);
            glStage.frame(heldPose, false, dt, stage.viewScale(), stage.viewX(), stage.viewY());
            return;
        }
        if (stageIndex < 2 && !faceMask.testing()) {            // building: the still pose, nothing moving (but Try: talk; the face mask's Test runs live)
            stage.setSignals(null);
            cc.joycreator.avatar.solve.Signals padSig = padTurnSignals();
            if (padSig != null) {                               // a finger dragging across the angle pad: the head part-way, as the pilot's
                glStage.frame(padSig, true, dt, stage.viewScale(), stage.viewX(), stage.viewY());
                return;
            }
            java.util.Map<String, Object> posed = faceMask.stillLanes();   // FACE-2: a pose open on the mask shows at See it at
            if (posed != null) {
                glStage.frame(cc.joycreator.avatar.ui.SignalMap.toSignals(posed, inputs.time(), 0), true, dt, stage.viewScale(), stage.viewX(), stage.viewY());
                return;
            }
            if (testMouth > 0.001 || testLid[0] != 0 || testLid[1] != 0 || testLid[2] != 0) {
                java.util.Map<String, Object> m = new java.util.HashMap<>();
                if (testMouth > 0.001) m.put("mouth", testMouth);
                if (testVis != null) m.put("vis", testVis);
                m.put("lidUp", testLid[0]);
                m.put("lidTilt", testLid[1]);
                m.put("lidLow", testLid[2]);
                glStage.frame(cc.joycreator.avatar.ui.SignalMap.toSignals(m, inputs.time(), 0), true, dt, stage.viewScale(), stage.viewX(), stage.viewY());
                return;
            }
            if (seeFlipped && stageIndex == 0) {                    // See it flipped: the still picture turned round (item 21; no undo step)
                cc.joycreator.avatar.solve.Signals fs = cc.joycreator.avatar.ui.SignalMap.toSignals(new java.util.HashMap<>(), inputs.time(), 0);
                fs.flip = true;
                glStage.frame(fs, false, dt, stage.viewScale(), stage.viewX(), stage.viewY());
                return;
            }
            glStage.frame(null, false, dt, stage.viewScale(), stage.viewX(), stage.viewY());
            return;
        }
        if (voicePlayer != null) {                                       // a sound is playing: the mouth is its mouth
            int fi = (int) ((android.os.SystemClock.uptimeMillis() - voiceStart) * Take.FPS / 1000L);
            if (voiceHushed) inputs.micHeard(0, "Neutral");           // waiting for a call to end
            else if (voiceOpen == null || fi >= voiceOpen.length || !voicePlayer.isPlaying()) stopVoice();
            else {
                inputs.micHeard(voiceOpen[fi], voiceVis[fi]);
                feedVoice();
            }
        } else if (inputs.micOn() && mic != null) {
            float db = mic.currentAudioDb();
            int cls = mic.currentVisemeClassIndex();
            inputs.micHeard(Float.isNaN(db) ? 0 : Math.max(0, Math.min(1, (db + 50) / 40)), cls >= 0 && cls < MIC_SHAPES.length ? MIC_SHAPES[cls] : "Neutral");
        }
        if (inputs.faceOn() && faceCapture != null) {
            inputs.faceSaw(faceCapture.sample(System.nanoTime()));
            inputs.faceDrive().mask(maskSet, faceMirror(), faceCapture.restPoints());   // FACE-2: the mask, as Mirror and your neutral are now
            watchShoulders();                                   // SHRUG-1: set up to shrug when your shoulders are first seen
        }
        java.util.Map<String, Object> sig = inputs.frame(dt, System.currentTimeMillis());
        lastSignals = sig;
        stage.setSignals(sig);
        cc.joycreator.avatar.solve.Signals S = cc.joycreator.avatar.ui.SignalMap.toSignals(sig, inputs.time(), inputs.breath());
        if ((frameNo++ & 31) == 0) stickSize();
        if (stick != null) stick.step(dt);
        if (walker != null) faceWalkStep(dt);
        if (dirPrompts != null) {                              // Check directions moves on as each move is read
            if (dirPrompts.step(System.nanoTime()) || !inputs.faceOn()) finishDirections();
            else showDirection();
        }
        boolean takeWalks = inputs.recorder.playing() && !inputs.recorder.recording() && inputs.recorder.take() != null && inputs.recorder.take().ch.containsKey("rootX");
        boolean footPut = inputs.placed("footL") != null || inputs.placed("footR") != null;   // a finger put a foot somewhere: the feet are the walker's, also on one that stands still
        if (walker != null && !takeWalks && (walker.canWalk() || walker.travels() || footPut)) {
            boolean inScene = sceneRoom != null && sceneRoom.isOpen() && sceneRoom.hand() != null;
            walker.lim = inScene ? sceneRoom.handReach() : null;                // across the scene's stage and off either side, no further
            walker.step(dt, S, inScene ? sceneRoom.handAnchors() : glStage.anchors(), inScene ? sceneRoom.handTips() : glStage.tips());
            S.flip = inputs.flip();
            Double fl = S.foot.get("FL"), fr = S.foot.get("FR");
            inputs.body(S.rootX, S.rootY, S.rootScale, S.walk, fl == null ? 0 : fl, fr == null ? 0 : fr, walker.held || Math.abs(walker.vx) > 0.5);       // the next frame records it
        }
        if (sceneRoom != null && sceneRoom.isOpen()) sceneRoom.handSignals(S);       // the scene draws the one in hand from these
        lastLive = S;
        glStage.frame(S, true, dt, stage.viewScale(), stage.viewX(), stage.viewY());
        Object tx = sig.get("turnX"), ty = sig.get("turnY");
        if (tx instanceof Number && ty instanceof Number) performPanel.showHead(((Number) tx).doubleValue(), ((Number) ty).doubleValue());
        performPanel.tick();
        if (inputs.recorder.playing() && !inputs.recorder.recording()) {   // the voice is the clock: dropped frames do not restart it (asked first: after a stall the sound was put back before the clock caught up)
            double c = inputs.recorder.clock(), f = takeVoicePlayer.follow(c);
            if (f != c) inputs.recorder.followVoice(f);
        }
        takeVoicePlayer.frame(currentTakeVoice(), (inputs.recorder.playing() && !inputs.recorder.recording()) || (sceneRoom != null && sceneRoom.isOpen() && sceneRoom.handFollowed()), inputs.recorder.clock());   // (in a scene: the scene's take of the one in hand)
        if (wasRecording && inputs.recorder.recording()) voiceCap.mic(inputs.micOn(), inputs.recorder.clock(), System.nanoTime());
        if (wasRecording && !inputs.recorder.recording()) endRecord();     // the pass ended itself (the take's limit)
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        main.removeCallbacks(autosave);
        if (unsaved || !TROUBLES.owed().isEmpty()) main.postDelayed(autosave, 500);     // what could not be saved on the way out, once more
        if (sceneRoom != null) sceneRoom.resume();
        roomChat.onResume();
        if (joy != null) com.fadcam.ui.faditor.ai.joybot.JoybotPulse.lightButton(joy, null, com.fadcam.ui.faditor.ai.joybot.IdeaEngine.Room.AVATAR);   // the idea glow (#bjoy.idea)
        glStage.onResume();
        looping = true;
        lastFrameNs = 0;
        android.view.Choreographer.getInstance().removeFrameCallback(frameLoop);   // (a quick pause and resume: never two loops)
        android.view.Choreographer.getInstance().postFrameCallback(frameLoop);
    }

    /**
     * Whose history Undo and Redo walk: the scene's own while it is being arranged, the character's while one is in hand on Perform
     * (the pilot, al-scene-ui.js arranging()). Lane Q, 12-06: on Perform in a scene, Never still off then Undo walked the scene's
     * history, the character's step was never in it, and the change was autosaved with no way back.
     */
    private boolean sceneHistory() {
        return sceneRoom != null && sceneRoom.isOpen() && !(stageIndex == 3 && sceneRoom.hand() != null);
    }

    private void paintUndo() {
        boolean inScene = sceneHistory();
        String u = inScene ? sceneRoom.undoLabel() : edit.undoName(), r = inScene ? sceneRoom.redoLabel() : edit.redoName();
        paintHistoryButton(undoButton, u == null ? getString(R.string.avatar_hover_undo_none) : getString(R.string.avatar_hover_undo, u), u != null);
        paintHistoryButton(redoButton, r == null ? getString(R.string.avatar_hover_redo_none) : getString(R.string.avatar_hover_redo, r), r != null);
    }

    private void paintHistoryButton(TextView b, String hover, boolean live) {
        b.setAlpha(live ? 1f : 0.35f);
        TooltipCompat.setTooltipText(b, hover);
        b.setContentDescription(hover);
    }

    @Override
    public void inHand(String id) {
        talkPins = null;
        stopReshape();
        inHand = id.equals(inHand) ? null : id;
        stage.setSelected(inHand);
        layers.show(character, inHand);
        showRail(character);
        parts.show(character, inHand, stageIndex);
        refreshPins();
        if (stageIndex == 2) performPanel.bind(character, false);
    }

    /** The angle pad under a dragging finger: the set it turns, its dial's name ("" for the head's own turn), where. */
    private String padTurnSet, padTurnDial;
    private double[] padTurn;

    /** The pad's signals while a finger drags across it; null when none does. Seen by tests. */
    cc.joycreator.avatar.solve.Signals padTurnSignals() {
        if (padTurn == null) return null;
        cc.joycreator.avatar.solve.Signals s = cc.joycreator.avatar.ui.SignalMap.toSignals(new java.util.HashMap<>(), inputs.time(), 0);
        if (padTurnDial != null && !padTurnDial.isEmpty()) s.dial.put(padTurnDial, new double[]{padTurn[0], padTurn[1]});
        else {
            s.turnX = padTurn[0];
            s.turnY = padTurn[1];
        }
        return s;
    }

    @Override
    public void turnPad(String setId, String dial, double[] xy) {
        if (xy == null) {                                       // the finger lifted: the card shows the nearest drawing next
            if (padTurn != null && stageLive()) inputs.releaseHead();
            padTurn = null;
            padTurnSet = null;
            glStage.setForce(new java.util.HashMap<>(forced));
            return;
        }
        if (padTurn == null) {                                  // the drawing held on show lets go, so the turn decides
            java.util.Map<String, String> f = new java.util.HashMap<>(forced);
            f.remove(setId);
            glStage.setForce(f);
            if (stageLive()) forced.remove(setId);
        }
        padTurnSet = setId;
        padTurnDial = dial;
        padTurn = xy;
        if (stageLive() && (dial == null || dial.isEmpty())) inputs.head(xy[0], xy[1]);
    }

    @Override
    public void tryDrawing(String setId, String kidId) {
        stage.tryDrawing(setId, kidId);
        if (kidId == null) forced.remove(setId);
        else forced.put(setId, kidId);
        glStage.setForce(new java.util.HashMap<>(forced));
    }

    @Override
    public java.util.List<String> drawOrder() {
        return glStage == null ? new java.util.ArrayList<>() : glStage.drawOrder();
    }

    @Override
    public void stackEdit(String stepName, String nodeId, cc.joycreator.avatar.file.Stack.Step step) {
        final String pid = poseJson() == null ? null : poseEdit;
        final java.util.List<String> drawn = drawOrder();
        edit.apply(stepName, doc -> {
            CharacterDoc.Node k = doc.find(nodeId);
            if (k != null) step.apply(doc.json, pid, k.json, drawn);
        });
    }

    @Override
    public void restack(String id, int by) {
        restackDone(id, by);
    }

    /**
     * What Arrange's four chips do for this part: a whole part (or any part while a stance is open) keeps a word about its
     * place in the drawing order, a piece changes places among its neighbours. False when nothing changed (no step).
     */
    private boolean stackAsButtons(CharacterDoc.Node n, int by) {
        final java.util.List<String> drawn = drawOrder();
        final String pid = poseJson() == null ? null : poseEdit;
        cc.joycreator.avatar.file.Stack.Read r = drawn.isEmpty() ? null : cc.joycreator.avatar.file.Stack.read(character.json, drawn, n.id);
        if (r == null || r.mine(n.json) < 0 || !(pid != null || r.whole)) return restackDone(n.id, by);
        final cc.joycreator.avatar.file.Stack.Step step = (ch, p, node, d) -> {
            if (by == Integer.MIN_VALUE || by == Integer.MAX_VALUE)
                cc.joycreator.avatar.file.Stack.setZ(ch, p, node, new org.json.JSONObject().put("how", by < 0 ? "back" : "front"));
            else cc.joycreator.avatar.file.Stack.step(ch, p, d, node, by);
        };
        try {                                                   // tried on a copy: a move that changes nothing makes no undo step
            CharacterDoc copy = CharacterDoc.parse(character.json.toString());
            String before = copy.json.toString();
            step.apply(copy.json, pid, copy.find(n.id).json, drawn);
            if (copy.json.toString().equals(before)) return false;
        } catch (Exception e) {
            return false;
        }
        String nm = cc.joycreator.avatar.ui.RoleNames.of(n.role, n.name);
        stackEdit(getString(R.string.avatar_stack_step, nm, by == Integer.MIN_VALUE ? "very back" : by == Integer.MAX_VALUE ? "very front" : by < 0 ? "back one" : "forward one"), n.id, step);
        return true;
    }

    /** Moves the part in the stack; false when it was already as far as it goes (nothing changed, no step). */
    private boolean restackDone(String id, int by) {
        CharacterDoc.Node node = character.find(id);
        if (node == null) return false;
        final CharacterDoc.Node[] parent = {null};
        character.walk((n, d, p) -> {
            if (n.id.equals(id)) parent[0] = p;
        });
        if (parent[0] == null) return false;
        final String parentId = parent[0].id;
        final int count = parent[0].kids.size();
        int at = 0;
        for (int i = 0; i < count; i++) if (parent[0].kids.get(i).id.equals(id)) at = i;
        final int from = at;
        final int to = by == Integer.MIN_VALUE ? 0 : by == Integer.MAX_VALUE ? count - 1 : Math.max(0, Math.min(count - 1, at + by));
        if (to == from) return false;
        String label = node.name.isEmpty() ? node.id : node.name;
        int word = by == Integer.MIN_VALUE ? R.string.avatar_step_very_back : by == Integer.MAX_VALUE ? R.string.avatar_step_very_front
                : by < 0 ? R.string.avatar_step_back_one : R.string.avatar_step_forward_one;
        edit.apply(getString(word, label), doc -> {
            org.json.JSONArray kids = doc.find(parentId).json.getJSONArray("kids");
            Object moved = kids.get(from);
            kids.remove(from);
            org.json.JSONArray rebuilt = new org.json.JSONArray();
            for (int i = 0, j = 0; i < count; i++) {
                if (i == to) rebuilt.put(moved);
                else rebuilt.put(kids.get(j++));
            }
            doc.find(parentId).json.put("kids", rebuilt);
        });
        return true;
    }

    @Override
    public void eye(CharacterDoc.Node node) {
        final boolean hide = !node.hidden;
        final String label = node.name.isEmpty() ? node.id : node.name;
        edit.apply(getString(hide ? R.string.avatar_step_hide : R.string.avatar_step_show, label), doc -> {
            org.json.JSONObject j = doc.find(node.id).json;
            if (hide) j.put("hidden", true);
            else j.remove("hidden");
        });
    }

    // ── Joybot's hands (AvatarRoom calls these on the main thread; every change is one named undo step) ──

    /** The character in words: its name, the stage, the part in hand, and the parts and layers it has. */
    String joybotDescribe() {
        if (character == null) return "No character is open.";
        final StringBuilder parts = new StringBuilder();
        final int[] layers = {0, 0};
        final java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        final java.util.List<String> others = new java.util.ArrayList<>();   // the layers with no part word: they can be hidden and moved too
        character.walk((n, depth, p) -> {
            if (p == null) return;
            layers[0]++;
            if (n.role.isEmpty() && others.size() < 60) others.add((n.name.isEmpty() ? n.id : n.name) + (n.hidden ? " (hidden)" : ""));
            if (n.hidden) layers[1]++;
            if (!n.role.isEmpty() && seen.add(n.role)) parts.append(parts.length() == 0 ? "" : ", ").append(n.name.isEmpty() ? n.role : n.name).append(" (").append(n.role).append(")");
        });
        CharacterDoc.Node hand = inHand == null ? null : character.find(inHand);
        return characterName() + ": " + layers[0] + " layers (" + layers[1] + " hidden). Stage: " + getString(STAGE_NAMES[stageIndex])
                + ". In hand: " + (hand == null ? "nothing" : (hand.name.isEmpty() ? hand.id : hand.name))
                + ". Parts: " + (parts.length() == 0 ? "none named yet" : parts) + ". "
                + (others.isEmpty() ? "" : "Other layers: " + String.join(", ", others) + ". ")
                + (unsaved || characterPath == null ? "Not saved yet." : "Saved in the Joy Creator folder.")
                + " Poses (avatar_pose, in Motion or Perform): " + cc.joycreator.avatar.perform.JoybotReach.describe(joybotPoses())
                + " Mic: " + (inputs.micOn() ? "on." : "off.");
    }

    /** The top bar's Undo or Redo, pressed once; what it took back ("" when it has no name), or null when there was nothing. */
    String joybotUndo(boolean again, com.fadcam.ui.faditor.ai.joybot.his.WhoseStep gate) {
        boolean open = sceneRoom != null && sceneRoom.isOpen() && sceneRoom.scene() != null;
        // on Perform with someone in hand Undo walks the character's steps; what Joybot just did to the scene is still his to take back
        boolean his = open && joybotSceneStep != null && sceneRoom.topStep(again) == joybotSceneStep;
        if (his || sceneHistory()) {
            String what = again ? sceneRoom.redoLabel() : sceneRoom.undoLabel();
            if (what == null || !gate.may(sceneRoom.topStep(again), sceneRoom.scene().byJoybot(again), what)) return null;
            sceneRoom.undo(again);
            joybotSceneStep = sceneRoom.topStep(!again);
            return what;
        }
        Object top = edit == null ? null : edit.top(again);
        if (top == null || !gate.may(top, edit.byJoybot(again), again ? edit.redoName() : edit.undoName())) return null;
        String what = again ? edit.redoName() : edit.undoName();
        if (!(again ? edit.redo() : edit.undo())) return null;
        rebindCards();
        return what == null ? "" : what;
    }

    /** Joybot's other hands here (cards, stances, colours, looks, takes, scenes). */
    AvatarHands joybotHands() {
        if (joybotHands == null) joybotHands = new AvatarHands(this);
        return joybotHands;
    }

    private AvatarHands joybotHands;
    /** Joybot is pressing something just now: a name the room asks for is his answer, no window opens for it. */
    AvatarHands.Press joybotPress;
    /** The scene's step Joybot made or undid last. */
    Object joybotSceneStep;

    /** Exports by Joybot: the character is saved first; the file is told on the main thread (null: it could not be saved). */
    void joybotSaved(java.util.function.Consumer<String> then) {
        saveCurrent(then);
    }

    java.util.Map<String, Object> joybotSignals() {
        return lastSignals;
    }

    /** Finds a layer by what a person would call it: its name, or its part (role), ignoring case. */
    CharacterDoc.Node byName(String what) {
        if (character == null || what == null) return null;
        final String w = what.trim().toLowerCase(java.util.Locale.ROOT);
        final CharacterDoc.Node[] hit = {null, null};
        character.walk((n, d, p) -> {
            if (p == null) return;
            String nm = n.name.toLowerCase(java.util.Locale.ROOT);
            if (hit[0] == null && nm.equals(w)) hit[0] = n;
            if (hit[1] == null && (nm.contains(w) || n.role.toLowerCase(java.util.Locale.ROOT).equals(w))) hit[1] = n;
        });
        return hit[0] != null ? hit[0] : hit[1];
    }

    /** Puts a part in hand by name; false when no layer is called that. */
    boolean joybotChoose(String what) {
        CharacterDoc.Node n = byName(what);
        if (n == null) return false;
        stopReshape();                                          // what a tap on a part does: reshape pins do not stay up on the new part
        inHand = n.id;
        stage.setSelected(inHand);
        layers.show(character, inHand);
        showRail(character);
        parts.show(character, inHand, stageIndex);
        refreshPins();
        if (stageIndex == 2) performPanel.bind(character, false);
        return true;
    }

    /** Switches to a stage by name (set up / arrange / motion / perform); false when it is not one. */
    boolean joybotStage(String name) {
        String w = name == null ? "" : name.trim().toLowerCase(java.util.Locale.ROOT).replace(" ", "");
        for (int i = 0; i < 4; i++) {
            if (getString(STAGE_NAMES[i]).toLowerCase(java.util.Locale.ROOT).replace(" ", "").equals(w)) {
                selectStage(i);
                return true;
            }
        }
        return false;
    }

    /** Shows or hides a layer by name as one undo step; returns a sentence, or null when no layer is called that. */
    String joybotShown(String what, boolean shown) {
        CharacterDoc.Node n = byName(what);
        if (n == null) return null;
        if (n.hidden != shown) return (n.name.isEmpty() ? n.id : n.name) + " is already " + (shown ? "shown." : "hidden.");
        final String id = n.id;
        final String label = n.name.isEmpty() ? n.id : n.name;
        edit.asJoybot(() -> edit.apply(getString(shown ? R.string.avatar_step_joybot_show : R.string.avatar_step_joybot_hide, label), doc -> {
            org.json.JSONObject j = doc.find(id).json;
            if (shown) j.remove("hidden");
            else j.put("hidden", true);
        }));
        return (shown ? "Showing " : "Hid ") + label + ".";
    }

    /** Moves a layer in front or behind its neighbours: "back one", "forward one", "very back", "very front". */
    String joybotStack(String what, String how) {
        CharacterDoc.Node n = byName(what);
        if (n == null) return null;
        String h = how == null ? "" : how.trim().toLowerCase(java.util.Locale.ROOT);
        int by = h.contains("very back") ? Integer.MIN_VALUE : h.contains("very front") ? Integer.MAX_VALUE
                : h.contains("back") ? -1 : h.contains("forward") || h.contains("front") ? 1 : 0;
        if (by == 0) return "";
        String nm = n.name.isEmpty() ? n.id : n.name;
        final boolean[] moved = {false};
        edit.asJoybot(() -> moved[0] = stackAsButtons(n, by));
        return moved[0] ? "Moved " + nm + " " + h + "." : nm + " is already as far " + (by < 0 ? "back" : "forward") + " as it goes.";
    }

    // ── rigging by talking (P112) ──

    /** The part whose pins are meant: the one named, the one in hand, or the only one that has any. */
    private CharacterDoc.Node pinPart(String what, boolean mayBeBare) {
        if (character == null) throw new AvatarRoom.No("No character is open.");
        if (what != null && !what.trim().isEmpty()) {
            java.util.List<CharacterDoc.Node> same = new java.util.ArrayList<>();
            for (CharacterDoc.Node k : pinned(character.root)) if (k.name.trim().equalsIgnoreCase(what.trim())) same.add(k);
            if (same.size() > 1) return oneOf(same);                // (every head angle has a Face: the one on the stage)
            CharacterDoc.Node n = byName(what);
            if (n == null) throw new AvatarRoom.No("No part is called " + what.trim() + ". avatar_describe lists them.");
            java.util.List<CharacterDoc.Node> in = pinned(n);
            if (!in.isEmpty()) return in.get(0) == n || in.size() == 1 ? in.get(0) : oneOf(in);
            if (!mayBeBare) throw new AvatarRoom.No(called(n) + " has no pins yet. Offer to put some on it with avatar_pin_add, one for each spot that should move and one that holds the rest still."
                    + (withPins().isEmpty() ? "" : " Parts with pins: " + withPins() + "."));
            return bend(n);
        }
        CharacterDoc.Node hand = inHand == null ? null : character.find(inHand);
        if (hand != null) {
            java.util.List<CharacterDoc.Node> in = pinned(hand);
            if (!in.isEmpty()) return in.get(0);
            if (mayBeBare) return bend(hand);
        }
        java.util.List<CharacterDoc.Node> all = pinned(character.root);
        if (all.size() == 1) return all.get(0);
        if (all.isEmpty()) throw new AvatarRoom.No(characterName() + " has no pins yet. Ask which part should move, then avatar_pin_add puts them there.");
        return oneOf(all);
    }

    private CharacterDoc.Node oneOf(java.util.List<CharacterDoc.Node> several) {
        CharacterDoc.Node shown = null;
        cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
        java.util.Set<String> up = new java.util.HashSet<>();
        if (r != null) character.walk((n, d, p) -> { if (p == null || up.contains(n.id)) for (CharacterDoc.Node k : "set".equals(n.type) ? r.shown(n) : n.kids) up.add(k.id); });
        for (CharacterDoc.Node n : several) if (up.contains(n.id)) {
            if (shown != null) throw new AvatarRoom.No("Which part? These have pins: " + withPins() + ".");
            shown = n;
        }
        if (shown == null) throw new AvatarRoom.No("Which part? These have pins: " + withPins() + ".");
        return shown;                                           // (the head angle on the stage now)
    }

    private java.util.List<CharacterDoc.Node> pinned(CharacterDoc.Node from) {
        java.util.List<CharacterDoc.Node> out = new java.util.ArrayList<>();
        if (cc.joycreator.avatar.file.ShapeOps.hasPins(from.json)) out.add(from);
        for (CharacterDoc.Node k : from.kids) out.addAll(pinned(k));
        return out;
    }

    private String withPins() {
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        for (CharacterDoc.Node n : pinned(character.root)) names.add(called(n));
        return String.join(", ", names);
    }

    private static String called(CharacterDoc.Node n) {
        return n.name.isEmpty() ? n.role.isEmpty() ? n.id : n.role : n.name;
    }

    /** What pins can sit on: a set's drawing on the stage now; an arm or leg has its own three. */
    private CharacterDoc.Node bend(CharacterDoc.Node n) {
        cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
        while ("set".equals(n.type) && r != null && !r.shown(n).isEmpty()) n = r.shown(n).get(0);
        if (n.json.has("limb")) throw new AvatarRoom.No(called(n) + " is an arm or leg: it has its own pins where it joins, bends and ends, and follows the hands and the shoulders by itself.");
        return n;
    }

    private double[] pinBox(CharacterDoc.Node n) {
        double[] b = bounds(n.id);
        if (b == null) throw new AvatarRoom.No(called(n) + " has no drawing to pin.");
        return b;
    }

    private String lacks(CharacterDoc.Node n) {
        CharacterDoc.Node now = character.find(n.id);
        java.util.List<String> l = cc.joycreator.avatar.file.PinTalk.lacks(character.json, now.json, pinBox(now));
        return l.isEmpty() ? "" : " To tell the person, and offer to fix: " + String.join(" ", l);
    }

    private String pinList(CharacterDoc.Node n) {
        return called(n) + " has pins " + cc.joycreator.avatar.file.PinTalk.list(character.json, n.json, pinBox(n)) + " (places as you see the picture).";
    }

    String joybotPins(String part) {
        CharacterDoc.Node n = pinPart(part, false);
        String others = withPins();
        showPins(n.id);
        return pinList(n) + lacks(n) + (others.equals(called(n)) ? "" : " Parts with pins: " + others + ".") + " A pin can follow " + cc.joycreator.avatar.file.PinTalk.CAN + ".";
    }

    String joybotPinsFollow(String part, String pins, String what, double percent, String toward, boolean bouncy) {
        final CharacterDoc.Node n = pinPart(part, false);
        final cc.joycreator.avatar.file.PinTalk.Which w = cc.joycreator.avatar.file.PinTalk.which(n.json, pins);
        String gone = w.missing.isEmpty() ? "" : "There is no pin " + String.join(" or ", w.missing) + " on " + called(n) + ".";
        if (w.at.isEmpty()) throw new AvatarRoom.No((gone.isEmpty() ? "Which pins? Say their numbers or names." : gone) + " " + pinList(n)
                + " Ask what they meant, or offer to add one with avatar_pin_add.");
        final double[] box = pinBox(n);
        final double k = facePinScale();
        final cc.joycreator.avatar.file.PinTalk.Told[] told = {null};
        final java.util.List<String> names = new java.util.ArrayList<>();
        for (int i : w.at) names.add(cc.joycreator.avatar.file.PinName.of(n.json.optJSONObject("mesh").optJSONArray("pins").optJSONObject(i), i));
        final double[][] arms = cc.joycreator.avatar.file.PinTalk.shoulders(character.json.optJSONObject("root"));
        try {
            told[0] = cc.joycreator.avatar.file.PinTalk.follow(new org.json.JSONObject(cc.joycreator.avatar.file.PinTalk.bare(character.json)), new org.json.JSONObject(n.json.toString()),
                    w.at, what, percent, toward, bouncy, box, arms, k);                                   // (tried on a copy first: words not understood leave no step)
        } catch (org.json.JSONException e) {
            throw new AvatarRoom.No("Those pins could not be read; nothing was changed.");
        }
        if (told[0].why != null) throw new AvatarRoom.No(told[0].why);
        final boolean[] ok = {false};
        edit.asJoybot(() -> ok[0] = edit.apply(getString(R.string.avatar_step_joybot_pin_follow, String.join(", ", names), what.trim()),
                d -> told[0] = cc.joycreator.avatar.file.PinTalk.follow(d.json, d.find(n.id).json, w.at, what, percent, toward, bouncy, box, arms, k)));
        if (!ok[0]) throw new AvatarRoom.No("That could not be kept; nothing was changed.");
        afterLimbEdit();
        showPins(n.id);
        String said = what.toLowerCase(java.util.Locale.ROOT);
        String see = said.contains("shoulder") || said.contains("shrug") || said.matches(".*\\b(my|face)\\b.*") ? " It shows in Perform with the camera on." : " It shows in Motion and Perform.";
        return String.join(" ", told[0].did) + see + (gone.isEmpty() ? "" : " " + gone + " Ask what they meant, or offer to add it with avatar_pin_add.") + lacks(n);
    }

    String joybotPinName(String part, String pin, String name) {
        final CharacterDoc.Node n = pinPart(part, false);
        cc.joycreator.avatar.file.PinTalk.Which w = cc.joycreator.avatar.file.PinTalk.which(n.json, pin);
        if (w.at.size() != 1) throw new AvatarRoom.No("Name one pin at a time. " + pinList(n));
        final int i = w.at.get(0);
        final String id = n.json.optJSONObject("mesh").optJSONArray("pins").optJSONObject(i).optString("id"), s = name.trim(), no = String.valueOf(i + 1);
        edit.asJoybot(() -> edit.apply(s.isEmpty() ? getString(R.string.avatar_step_joybot_pin_unname, no) : getString(R.string.avatar_step_joybot_pin_name, no, s),
                d -> cc.joycreator.avatar.file.PinName.set(d.find(n.id).json, id, s)));
        afterLimbEdit();
        showPins(n.id);
        return s.isEmpty() ? "Pin " + no + " goes by its number again." : "Pin " + no + " of " + called(n) + " is called " + s + " now, on the picture too.";
    }

    String joybotPinAdd(String part, String at, String name) {
        final CharacterDoc.Node n = pinPart(part, true);
        final double[] box = pinBox(n), p = cc.joycreator.avatar.file.PinTalk.place(n.json, at, box,
                cc.joycreator.avatar.file.PinTalk.shoulders(character.json.optJSONObject("root")), solid(n));
        if (p == null) throw new AvatarRoom.No("“" + at + "” is no place I know. Say left shoulder, right shoulder, top left, top, right, middle, bottom, or opposite 1.");
        final String s = name == null ? "" : name.trim();
        final int[] no = {0};
        final boolean[] ok = {false};
        edit.asJoybot(() -> ok[0] = edit.apply(getString(R.string.avatar_step_joybot_pin_add, at.trim()), d -> {
            org.json.JSONObject j = d.find(n.id).json;
            org.json.JSONObject q = cc.joycreator.avatar.file.PinTalk.add(j, p[0], p[1], (nid, px, py, w) -> glStage == null ? new double[]{px, py} : glStage.warpAt(nid, px, py, w));
            no[0] = j.getJSONObject("mesh").getJSONArray("pins").length();
            if (!s.isEmpty()) cc.joycreator.avatar.file.PinName.set(j, q.getString("id"), s);
        }));
        if (!ok[0]) throw new AvatarRoom.No("The pin could not be put there; nothing was changed.");
        afterLimbEdit();
        showPins(n.id);
        CharacterDoc.Node now = character.find(n.id);
        return "Pin " + no[0] + (s.isEmpty() ? "" : " (" + s + ")") + " is on " + called(n) + ", " + cc.joycreator.avatar.file.PinTalk.where(p[0], p[1], box)
                + " as you see the picture. It holds still until it follows something (avatar_pin_follow). " + pinList(now);
    }

    /** Whether a drawing has something at a spot; null for a folder, where nobody can say. */
    private cc.joycreator.avatar.file.PinTalk.Solid solid(CharacterDoc.Node n) {
        cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
        final String img = n.json.optString("img");
        if (r == null || !"art".equals(n.type) || !r.pics().has(img)) return null;
        final int w = r.pics().w(img), h = r.pics().h(img);
        final byte[] a = r.pics().alpha(img);
        final double x0 = n.json.optDouble("x", 0), y0 = n.json.optDouble("y", 0);
        return a == null || a.length < w * h ? null : (x, y) -> {
            int ix = (int) Math.round(x - x0), iy = (int) Math.round(y - y0);
            return ix >= 0 && iy >= 0 && ix < w && iy < h && (a[iy * w + ix] & 255) > 60;
        };
    }

    String joybotRigPart(String layer, String is) {
        if (character == null) throw new AvatarRoom.No("No character is open.");
        CharacterDoc.Node n = byName(layer);
        if (n == null) throw new AvatarRoom.No("No layer is called " + layer.trim() + ". avatar_describe lists them.");
        String w = is.trim().toLowerCase(java.util.Locale.ROOT).replaceAll("^(the|a|an|its|his|her|their) ", ""), role = null, label = null;
        StringBuilder can = new StringBuilder();
        for (String[] c : cc.joycreator.avatar.file.PartOps.ROLE_CHOICES) {
            String full = c[1].toLowerCase(java.util.Locale.ROOT), brief = full.replaceAll(" \\(.*\\)$", "");
            can.append(can.length() == 0 ? "" : ", ").append(brief);
            if (role == null && (c[0].equalsIgnoreCase(w) || brief.equals(w) || w.length() > 2 && full.matches(".*\\b" + java.util.regex.Pattern.quote(w) + "\\b.*"))) {
                role = c[0];
                label = brief;
            }
        }
        if (role == null) throw new AvatarRoom.No("I can't make it “" + is.trim() + "”. It can be: " + can + ".");
        if (role.equals(n.role)) return called(n) + " is the " + label + " already.";
        final String id = n.id, nm = called(n), r = role, as = getString(R.string.avatar_step_joybot_role, nm, label);
        final boolean[] ok = {false};
        edit.asJoybot(() -> ok[0] = rolled(id, r, as));
        if (!ok[0]) throw new AvatarRoom.No("That could not be kept; nothing was changed.");
        if ("prop".equals(r)) return nm + " is something else now: just a layer, with no rig of its own.";
        return nm + " is the " + label + " now, rigged as one: its pins are guessed from the drawing.";
    }

    // ── a sheet of mouths (P113) ──

    /** The character the open picker's sheet is for: another one opened meanwhile does not get it. */
    private CharacterDoc mouthFor;

    /** The mouth card's Mouth sheet: pick the picture; it is cut, sorted and put on in one step. */
    @Override
    public void mouthSheet() {
        mouthFor = character;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(i, REQ_MOUTHS);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    private void mouthDoor(final Uri uri) {
        final String forUid = mouthFor == null ? null : mouthFor.json.optString("uid");
        mouthFor = null;
        JoyFolderHome.io().execute(() -> {
            cc.joycreator.avatar.intake.MouthSheet read = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                android.graphics.Bitmap b = in == null ? null : com.fadcam.ui.faditor.util.ArtReader.read(readAll(in), 2000);
                if (b != null) {
                    read = cc.joycreator.avatar.intake.MouthSheet.read(b, 0, 0, null);
                    b.recycle();
                }
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "mouths not read", e);
            }
            final cc.joycreator.avatar.intake.MouthSheet sheet = read;
            main.post(() -> {
                if (isFinishing()) return;
                if (sheet == null || character == null || (forUid != null && !forUid.equals(character.json.optString("uid")))) {
                    JoyToast.error(this, R.string.avatar_mouth_sheet_none, Toast.LENGTH_LONG).show();
                    return;
                }
                cc.joycreator.avatar.file.MouthFit.Done d = wearMouths(sheet, null, getString(R.string.avatar_step_mouth_sheet));
                if (d == null || d.why != null) {
                    JoyToast.error(this, d != null && "head".equals(d.why) ? R.string.avatar_mouth_sheet_no_head : R.string.avatar_mouth_sheet_none, Toast.LENGTH_LONG).show();
                    return;
                }
                JoyToast.done(this, getString(R.string.avatar_mouth_sheet_done, sheet.found, sheet.mouths.size()), Toast.LENGTH_LONG).show();
            });
        });
    }

    /** The one edit both doors make: named {@code step}. Null when it could not be kept; {@code why} is set when nothing was to be done. */
    private cc.joycreator.avatar.file.MouthFit.Done wearMouths(cc.joycreator.avatar.intake.MouthSheet sheet, String angle, String step) {
        final cc.joycreator.avatar.ui.PoseRenderer r = stage.renderer();
        if (r == null || character == null || edit == null) return null;
        final cc.joycreator.avatar.solve.Pics pics = r.pics();
        final java.util.Random rnd = new java.util.Random();
        final cc.joycreator.avatar.file.MouthFit.Done[] done = {null};
        boolean ok = edit.apply(step, d -> done[0] = cc.joycreator.avatar.file.MouthFit.wear(d.json, pics, sheet.mouths, angle, () -> "n" + Long.toString(rnd.nextLong() & Long.MAX_VALUE, 36)));
        if (!ok) return null;
        testVis = null;
        refreshPins();
        parts.show(character, inHand, stageIndex);
        return done[0];
    }

    String joybotMouths(cc.joycreator.avatar.intake.MouthSheet sheet, String angle) {
        if (character == null) throw new AvatarRoom.No("No character is open.");
        final cc.joycreator.avatar.file.MouthFit.Done[] got = {null};
        edit.asJoybot(() -> got[0] = wearMouths(sheet, angle, getString(R.string.avatar_step_joybot_mouth_sheet)));
        cc.joycreator.avatar.file.MouthFit.Done d = got[0];
        if (d == null) throw new AvatarRoom.No("The mouths could not be put on; nothing was changed.");
        if ("head".equals(d.why)) throw new AvatarRoom.No("Nothing on " + characterName() + " is called the head yet, so there is nowhere to put a mouth. Ask which layer is the head, set it with avatar_rig_part, then try again.");
        if ("angle".equals(d.why)) throw new AvatarRoom.No("The head has no angle called " + angle + ". Its angles: " + String.join(", ", angleNames()) + ".");
        StringBuilder b = new StringBuilder(characterName()).append(d.on.size() == 1 ? " has them on the head" : " has them at " + d.on.size() + " head angles (" + String.join(", ", d.on) + ")");
        b.append(d.guessed ? ", placed where a mouth would be: there was none before." : ", in the old mouth's place and size.");
        if (!d.without.isEmpty()) b.append(" Left without a mouth, as before: ").append(String.join(", ", d.without)).append(".");
        return b.toString();
    }

    private java.util.List<String> angleNames() {
        java.util.List<String> out = new java.util.ArrayList<>();
        CharacterDoc.Node h = byName("head");
        if (h != null) for (CharacterDoc.Node k : h.kids) if (!"mirror".equals(k.type)) out.add(k.name);
        return out;
    }

    String joybotMouthSound(int n, String sound) {
        if (character == null) throw new AvatarRoom.No("No character is open.");
        final boolean[] any = {false};
        edit.asJoybot(() -> edit.apply(getString(R.string.avatar_step_joybot_mouth_sound, n, sound), d -> any[0] = cc.joycreator.avatar.file.MouthFit.say(d.json.getJSONObject("root"), n, sound)));
        if (!any[0]) throw new AvatarRoom.No("No mouth here has drawing " + n + " of a sheet on it. Put the sheet on again with avatar_mouth_sheet and name it: " + n + "=" + sound + ".");
        parts.show(character, inHand, stageIndex);
        return "Drawing " + n + " is " + sound + " now, at every angle; the drawing that was " + sound + " took its old sound.";
    }

    /** Saves into the Joy Creator folder now (the same as Menu, Save). */
    void joybotSave(java.util.function.Consumer<String> done) {
        if (character == null) {
            done.accept(null);
            return;
        }
        fresh = false;                                          // (as Menu, Save)
        saveCurrent(rel -> {
            if (!isFinishing()) {
                if (rel == null) sayCannotSave();
                else JoyToast.done(this, R.string.avatar_saved, Toast.LENGTH_SHORT).show();
            }
            done.accept(rel);
        });
    }

    // ── Joybot's reach (BOT4-f): characters, poses, the head, the mic; taps on the room's own buttons, never a document edit ──

    /** The characters that come with the app, as the Menu lists them: {name, asset}. */
    String[][] joybotBuiltIns() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (cc.joycreator.avatar.file.StarterSet.Entry e : CharacterAssets.set(this).characters()) out.add(new String[]{CharacterAssets.name(this, e), e.asset});
        return out.toArray(new String[0][]);
    }

    /** Where the character on the stage is saved in the folder, or null (a built-in not yet changed, or never saved). */
    String joybotPath() {
        return characterPath;
    }

    /** Poses (stances, buttons, colour sets, quick moves, moods) are pressed only where they show: Motion and Perform. */
    private void joybotPerforming(String what) {
        if (character == null) throw new AvatarRoom.No("No character is open.");
        if (stageIndex < 2) throw new AvatarRoom.No(what + " only in Motion or Perform. Go to Perform first (avatar_stage perform).");
    }

    /** What the character on the stage can be posed with, as its buttons show. */
    java.util.List<cc.joycreator.avatar.perform.JoybotReach.Pose> joybotPoses() {
        if (character == null) return new java.util.ArrayList<>();
        return cc.joycreator.avatar.perform.JoybotReach.poses(character.json, performPanel.quickMoves(character), performPanel.moods(character));
    }

    /** Presses one pose the way its button does; a sentence for what happened. */
    String joybotPress(cc.joycreator.avatar.perform.JoybotReach.Pose p) {
        joybotPerforming("Poses work");
        long now = System.currentTimeMillis();
        String said;
        switch (p.kind) {
            case cc.joycreator.avatar.perform.JoybotReach.Pose.MOVE:
                performPanel.pressQuickMove(p.key, character);
                said = p.name + ", once.";
                break;
            case cc.joycreator.avatar.perform.JoybotReach.Pose.MOOD:
                inputs.mood(p.key, now);
                said = "Mood: " + p.name + ".";
                break;
            default:                                            // a stance, colour set or button: its button toggles, as a tap does
                inputs.toggleButton(p.key);
                said = p.name + " is " + (inputs.isOn(p.key) ? "on." : "off.");
        }
        performPanel.tick();
        return said;
    }

    /** Holds the head turned, as a finger held on the head pad (-1..1 each way); the centre lets go of it. */
    void joybotHead(double x, double y) {
        joybotPerforming("The head turns");
        inputs.head(x, y);
        if (x == 0 && y == 0) inputs.releaseHead();
        performPanel.tick();
    }

    /** Mic lip-sync on or off through the Mic chip's own path; never asks for the microphone itself. */
    String joybotMic(boolean on) {
        if (on) joybotPerforming("The mic listens");
        boolean lips = cc.joycreator.avatar.perform.LipProfileStore.load(this) != null;
        String match = lips ? " Lip match is set up, so the mouth follows your own sounds." : " Lip match isn't set up (tap Lip match in Perform to teach it your voice).";
        if (!on) {
            if (!inputs.micOn()) return "The mic is already off.";
            micOff();
            return "The mic is off.";
        }
        if (inputs.micOn()) return "The mic is already on." + match;
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED)
            throw new AvatarRoom.No("Joy Creator may not use the microphone yet. Tap Mic once in Perform and allow it; then I can switch it on and off.");
        micOn();
        return "The mic is on: the mouth moves as you talk." + match;
    }

    private void autosaveNow() {
        keepWaiting();
    }

    /** What the folder does not have yet: the character on the stage if it changed, and any that could not be saved before it left. */
    private void keepWaiting() {
        String on = unsaved && character != null ? uidOf(character) : null;
        if (on != null) saveQuietly();
        for (cc.joycreator.avatar.file.SaveTroubles.Owed<CharacterDoc> o : TROUBLES.owed()) if (!o.uid.equals(on)) saveDoc(o.doc, o.path, true, rel -> {
        });
    }

    /** What the room needs to be the same again after Android closed it behind another screen (the work itself is saved as it is left). */
    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (comingBack != null) {                               // closed again before it was all back: as it was
            comingBack.write(out);
            return;
        }
        RoomState s = new RoomState();
        s.stage = stageIndex;
        s.door = doorPending;
        if (character != null) {
            s.uid = uidOf(character);
            s.path = characterPath;
            if (characterPath == null && !unsaved) s.demo = character.json.optString("demo", null);
        }
        s.scene = sceneRoom == null ? null : sceneRoom.pathNow();
        s.sceneUid = sceneRoom == null ? null : sceneRoom.uidNow();
        s.bodyFor = bodyFor;
        s.bodyView = bodyView;
        s.lookFor = lookFor;
        s.riderFor = riderFor;
        s.sceneKind = scenePicKind;
        s.cutout = cutoutMode;
        s.write(out);
    }

    /** The room as it was: the character from its file (or the built-in one it was), the scene, the stage; then the answers that waited. */
    private void restore(final RoomState s) {
        bodyFor = s.bodyFor;
        bodyView = s.bodyView;
        lookFor = s.lookFor;
        riderFor = s.riderFor;
        if (s.sceneKind != null) scenePicKind = s.sceneKind;
        cutoutMode = s.cutout;
        comingBack = s;
        keepWaiting();
        JoyFolderHome.io().execute(() -> {                      // (after the save the closing room asked for: this thread takes them in turn)
            String path = cc.joycreator.avatar.file.RenamedFiles.now(this, s.path);
            CharacterDoc d = path == null ? null : CharacterStore.read(this, path);
            cc.joycreator.avatar.file.StarterSet.Entry built = d == null && s.demo != null ? CharacterAssets.set(this).character(s.demo) : null;
            if (built != null) {
                path = null;
                try {
                    d = CharacterAssets.load(this, built.asset);
                } catch (Exception e) {
                    Log.w(TAG, "built-in character did not come back", e);
                }
            }
            CharacterStore.Entry kept = d == null ? CharacterStore.byUid(this, s.uid) : null;     // (its first save had not finished: found by its uid)
            if (kept != null) {
                path = kept.path;
                d = CharacterStore.read(this, path);
            }
            final CharacterDoc back = d;
            final String at = path;
            final String place = s.scene != null ? s.scene : cc.joycreator.avatar.ui.SceneStore.byUid(this, s.sceneUid);     // (left before its first save was done: it has its file by now)
            final boolean asShipped = at != null && cc.joycreator.avatar.file.FreshMark.of(this, d);
            main.post(() -> {
                if (isFinishing()) return;
                cc.joycreator.avatar.file.SaveTroubles.Owed<CharacterDoc> newer = null;               // its last changes could not be saved: as they are, not as the file has it
                for (cc.joycreator.avatar.file.SaveTroubles.Owed<CharacterDoc> o : TROUBLES.owed()) if (o.uid.equals(s.uid)) newer = o;
                if (newer != null) {
                    adopt(newer.doc, newer.path, true);
                    showCharacter();
                } else if (back != null) {
                    adopt(back, at, false);
                    if (at != null) fresh = asShipped;
                    showCharacter();
                } else JoyToast.error(this, R.string.avatar_cannot_open, Toast.LENGTH_LONG).show();
                if (place != null && sceneRoom != null) sceneRoom.open(place, () -> restored(s));
                else restored(s);
            });
        });
    }

    private void restored(RoomState s) {
        comingBack = null;
        if (s.stage != stageIndex) selectStage(s.stage);        // (a scene opens on Perform)
        java.util.List<Runnable> answers = new java.util.ArrayList<>(held);
        held.clear();
        for (Runnable r : answers) r.run();
    }

    /** True when a finger on the stage moves the character: Motion or Perform, drawn by the solver. */
    private boolean stageLive() {
        return stageIndex >= 2 && glWorks;
    }

    private boolean inScene() {
        return sceneRoom != null && sceneRoom.isOpen();
    }

    /** What fingers on the live stage drive (the owner's note of 12-27: the head could not be taken, nor a foot, nor anything in Motion). */
    private cc.joycreator.avatar.ui.LiveGrab.Host liveHost() {
        return new cc.joycreator.avatar.ui.LiveGrab.Host() {
            @Override
            public java.util.Map<String, double[]> tips() {
                if (inScene()) {                                        // a scene: hands only, in Perform, as before
                    if (stageIndex != 3 || !glWorks) return null;
                    java.util.Map<String, double[]> t = glStage.tips(), hands = new java.util.HashMap<>();
                    for (String k : new String[]{"L", "R"}) if (t.get(k) != null) hands.put(k, t.get(k));
                    return hands;
                }
                return stageLive() ? glStage.tips() : null;
            }

            @Override public float[] headBox() { return stageLive() && !inScene() ? glStage.headBox() : null; }

            @Override public float[] bodyBox() { return stageLive() && !inScene() ? glStage.bodyBox() : null; }

            @Override public float reach() {
                float sc = stage.viewScale();
                return cc.joycreator.avatar.ui.HandGrab.REACH_PX * getResources().getDisplayMetrics().density / (sc > 0 ? sc : 1);
            }

            @Override public double[] toInner(double[] q) { return glStage.toInner(q); }

            @Override public double[] headTurn() { return inputs.headTurn(); }

            @Override public void head(double x, double y) { inputs.head(x, y); }

            @Override public void releaseHead() { inputs.releaseHead(); }

            @Override public void holdHand(String side, double x, double y) { inputs.holdHand(side, x, y); }

            @Override public void letGoHand(String side) { inputs.letGoHand(side); }

            @Override public void holdFoot(String side, double x, double y) { inputs.holdFoot(side, x, y); }

            @Override public void letGoFoot(String side) { inputs.letGoFoot(side, walker == null || !walker.canWalk()); }   // (one that does not walk keeps its foot where it was put, as the pilot)

            @Override public boolean walks() {
                return (stageIndex == 3 || stageLive() && !inScene()) && walker != null && walker.travels();   // (Perform: as it always was)
            }

            @Override public void walkGrab(float x, float y) { if (walker != null) walker.grab(x, y); }

            @Override public void walkDrag(float x, float y) { if (walker != null) walker.drag(x, y); }

            @Override public void walkRelease() { if (walker != null) walker.release(); }

            @Override public boolean leans() { return stageLive() && !inScene() && (walker == null || !walker.travels()); }

            @Override public void lean(double x, double y) { inputs.lean(x, y); }
        };
    }

    @Override
    protected void onDestroy() {
        roomChat.onDestroy();
        com.fadcam.ui.faditor.ai.RoomCard.gone(com.fadcam.ui.faditor.ai.joybot.IdeaEngine.Room.AVATAR, tipRows);
        super.onDestroy();
        if (current() == this) current = null;
    }

    @Override
    protected void onPause() {
        super.onPause();
        paused = true;
        roomChat.onPause();
        glStage.heroKey(characterPath);                         // the lobby finds the stage's clip by this file (HERO-1)
        glStage.onPause();
        looping = false;
        micOff();                                               // the microphone's light goes out with the room
        if (lipSheet != null) lipSheet.dismiss();               // and so does Lip match's (its own microphone stops as it closes)
        stopVoice();                                            // and a sound stops
        takeVoicePlayer.release();                              // the take's voice too
        if (sceneRoom != null) sceneRoom.releaseVoices();       // and the other characters' in a scene
        takeHushed = false;
        if (soundTurn != null) soundTurn.give();                // others may have the phone's sound
        faceOff();                                              // and so does the camera's
        if (inputs.recorder.recording()) endRecord();          // leaving the room ends a pass; nothing keeps listening
        main.removeCallbacks(autosave);
        keepLobbyHero(sceneRoom != null && sceneRoom.pause());  // a scene changed a moment ago is saved now too
    }

    /** Leaving: saves the character if it changed, then tells the lobby's Avatar door who to show and where to come back to. */
    private void keepLobbyHero(boolean sceneSaving) {
        if (character == null) return;
        final android.graphics.Bitmap still = AvatarLobbyHero.still(stage == null ? null : stage.renderer(), character);
        final String name = character.name;
        final boolean inScene = sceneRoom != null && sceneRoom.inUse();
        final cc.joycreator.avatar.scene.SceneKeep place = inScene ? sceneRoom.place() : null;      // asked for its path once the saves are done: a new name moves the file
        final String sceneName = inScene && sceneRoom.scene() != null ? sceneRoom.scene().name() : null;
        final String was = characterPath;
        final java.util.function.Consumer<String> show = rel -> AvatarLobbyHero.save(this, still, name, rel != null ? rel : was, place == null ? null : place.path(), sceneName);
        if (unsaved) saveCurrent(true, show);
        else if (sceneSaving) JoyFolderHome.io().execute(() -> main.post(() -> show.accept(was)));
        else show.accept(was);
    }

    /**
     * Saves one character in the folder, one save at a time (the folder has one thread), reading where it was saved before at the
     * moment its turn comes: two saves of a never-saved character make one file, not two. {@code done} gets the path, or null.
     * A save that did not work is tried again by itself; {@code speak}: and said, once per outage (false: the caller says it).
     */
    private void saveDoc(final CharacterDoc d, final String startPath, final boolean speak, final java.util.function.Consumer<String> done) {
        cc.joycreator.avatar.file.FreshMark.set(d.json, character != null && d.json == character.json && fresh);   // never changed: opens faint again (checklist 8)
        final String uid = uidOf(d), name = d.name;
        final int stamp = editStamp;
        final long turn = TROUBLES.turn();
        JoyFolderHome.io().execute(() -> {
            String rel = null;
            final boolean deleted = startPath != null && justDeleted.contains(startPath);      // asked for before the person deleted it: it would bring it back
            for (int i = 0; i < 2 && rel == null && !deleted; i++)      // (an edit made while the file is written can spoil one try)
                rel = ledger.run(uid, name, d, startPath, (doc, path, renamed) -> CharacterStore.save(this, doc, path, renamed));
            final String at = rel;
            main.post(() -> {
                if (at != null) {
                    TROUBLES.kept(uid, turn);
                    if (editStamp != stamp && character != null && uid.equals(uidOf(character))) unsaved = true;      // changed or undone while it was written: the file is not what the stage is
                    if (unsaved && editStamp != stamp && !paused) {
                        main.removeCallbacks(autosave);
                        main.postDelayed(autosave, 1500);
                    }
                }
                else if (deleted) TROUBLES.forget(uid);
                else notSaved(d, uid, startPath, speak, turn);
                done.accept(at);
            });
        });
    }

    private void notSaved(CharacterDoc d, String uid, String startPath, boolean speak, long turn) {
        boolean left = paused || isFinishing(), off = character == null || !uid.equals(uidOf(character));
        boolean say = TROUBLES.failed(uid, d, startPath, left || off, turn);
        if (say && speak) sayNotSaved(d.name, left);
        main.removeCallbacks(autosave);
        if (!left) main.postDelayed(autosave, SAVE_AGAIN_MS);
    }

    /** A Save the person asked for did not work: why, when it is the phone that is full. */
    private void sayCannotSave() {
        JoyToast.error(this, cc.joycreator.avatar.file.PhoneFull.was() ? R.string.avatar_cannot_save_full : R.string.avatar_cannot_save, Toast.LENGTH_LONG).show();
    }

    /** One sentence, over whatever screen is in front: {@code left}: the room is no longer open. */
    private void sayNotSaved(String name, boolean left) {
        boolean full = cc.joycreator.avatar.file.PhoneFull.was();
        int words = !JoyFolderHome.isChosen(this) ? R.string.avatar_not_saved_folder : full && left ? R.string.avatar_not_saved_full_left : full ? R.string.avatar_not_saved_full : left ? R.string.avatar_not_saved_left : R.string.avatar_not_saved_yet;
        JoyToast.error(left ? getApplicationContext() : this, getString(words, name.isEmpty() ? getString(R.string.avatar_untitled) : name), Toast.LENGTH_LONG).show();
    }

    /** The character's own uid, given now if it has none: its place in the folder is known by it, whatever object it is after an edit. */
    static String uidOf(CharacterDoc d) {
        String uid = d.json.optString("uid", "");
        if (!uid.isEmpty()) return uid;
        uid = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        try {
            d.json.put("uid", uid);
        } catch (org.json.JSONException ignored) {
            // (a constant key and a string: cannot fail)
        }
        return uid;
    }

    /** The character on the stage, saved now: its path is kept only while it is still the one on the stage. */
    private void saveCurrent(final java.util.function.Consumer<String> after) {
        saveCurrent(after == null, after);
    }

    private void saveCurrent(boolean speak, final java.util.function.Consumer<String> after) {
        final CharacterDoc d = character;
        if (d == null) return;
        final int stamp = editStamp, visit = sitting;
        final String uid = uidOf(d), start = characterPath;
        saveDoc(d, start, speak, rel -> {
            boolean same = visit == sitting;                            // (it may have left the stage and come back meanwhile)
            if (rel != null && character != null && uid.equals(uidOf(character)) && (same || characterPath == null || characterPath.equals(start))) {
                characterPath = rel;
                if (same && editStamp == stamp) {
                    unsaved = false;
                    if (edit != null) edit.markSaved();                 // Undo back to here leaves the dot out (checklist 8)
                } else if (unsaved) {                                   // more edits came while it saved: again in a moment
                    main.removeCallbacks(autosave);
                    main.postDelayed(autosave, 1500);
                }
                paintSaveDot();
            }
            if (after != null) after.accept(rel);
        });
    }

    /** The one on the stage is about to leave it: what changed on it since its last save is saved. */
    private void keepOutgoing() {
        main.removeCallbacks(autosave);
        if (unsaved && character != null) {
            TROUBLES.leaves(uidOf(character), character, characterPath);      // (opened again before that save has run: as it is now, not as its file is)
            saveDoc(character, characterPath, true, rel -> {
            });
        }
        if (!TROUBLES.owed().isEmpty()) main.postDelayed(autosave, SAVE_AGAIN_MS);
    }

    private void saveQuietly() {
        saveCurrent(null);
    }

    /**
     * One opened from its file. Its last changes may not be in there (the phone was full): then it comes as it was last, not as the
     * file has it, and is still to be saved. {@code shipped}: never changed, by its file.
     */
    private void adoptOpened(CharacterDoc d, String path, boolean shipped) {
        final String uid = uidOf(d);
        cc.joycreator.avatar.file.SaveTroubles.Owed<CharacterDoc> w = TROUBLES.owed(uid);
        if (unsaved && character != null && uid.equals(uidOf(character))) adopt(character, characterPath, true);
        else if (w != null) adopt(w.doc, w.path != null ? w.path : path, true);
        else {
            adopt(d, path, false);
            if (path != null) fresh = shipped;                  // never changed: the faint dot, as the pilot's demo
        }
    }

    /** Puts another character on the stage. The one that was there is saved first if it has changes (edits younger than the autosave included). */
    private void adopt(CharacterDoc next, String path, boolean isUnsaved) {
        if (wasRecording) endRecord();                          // a pass in progress is the one's that is leaving: kept on it
        if (sceneRoom != null && sceneRoom.dive() != null && (character == null || next.json != character.json)) sceneRoom.close(true);   // AVA-e: the dived one goes back, the scene is kept
        keepOutgoing();
        clearTried();
        final String uid = uidOf(next);
        ledger.adopt(uid, path, next.name);
        sitting++;
        character = next;
        characterPath = path != null ? path : ledger.pathOf(uid);
        unsaved = isUnsaved;
        fresh = path == null && !isUnsaved;
    }

    // ── the Menu ──────────────────────────────────────────────────────────────────────────────────

    private void openMenu() {
        JoyFolderHome.io().execute(() -> {
            List<CharacterStore.Entry> mine = CharacterStore.list(this);   // folder reads never on the main thread
            List<cc.joycreator.avatar.file.ClassicImport.Item> classic = cc.joycreator.avatar.file.ClassicImport.notCopied(this);
            main.post(() -> {
                if (!isFinishing()) RoomMenu.show(this, this, mine, classic);
            });
        });
    }

    @Override
    public String characterName() {
        return character == null || character.name.isEmpty() ? getString(R.string.avatar_untitled) : character.name;
    }

    @Override
    public void openBuiltIn(String asset) {
        opening++;
        try {
            adopt(CharacterAssets.load(this, asset), null, false);
            showCharacter();
        } catch (Exception e) {
            Log.w(TAG, "built-in character did not open", e);
            JoyToast.error(this, R.string.avatar_cannot_open, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void openFromFolder(CharacterStore.Entry entry) {
        keepWaiting();                                          // (the same character again: read as it is now)
        final int mine = ++opening;
        JoyFolderHome.io().execute(() -> {
            CharacterDoc d = CharacterStore.read(this, entry.path);
            final boolean asShipped = cc.joycreator.avatar.file.FreshMark.of(this, d);   // lane F, checklist 8
            main.post(() -> {
                if (isFinishing() || mine != opening) return;     // another one was asked for while this was read: that one stays
                if (d == null) {
                    JoyToast.error(this, R.string.avatar_cannot_open, Toast.LENGTH_LONG).show();
                    return;
                }
                adoptOpened(d, entry.path, asShipped);
                showCharacter();
            });
        });
    }

    @Override
    public void openClassic(String libraryDir) {
        openDoor(new Intent().putExtra(RoomDoor.EXTRA_LIBRARY_DIR, libraryDir));
    }

    @Override
    public void openClassicProject(String projectId, String rigId) {
        openDoor(new Intent().putExtra(RoomDoor.EXTRA_PROJECT_ID, projectId).putExtra(RoomDoor.EXTRA_RIG_ID, rigId));
    }

    /** The face test bench (FACE-1), until now only behind the classic room. Leaving here turns the room's camera off (onPause). */
    @Override
    public void openFaceTest() {
        startActivity(new Intent(this, com.fadcam.ui.faditor.avatar.face.FaceBenchActivity.class));
    }

    /** The classic Avatar Studio, kept selectable from this room's menu only (owner rule: keep the old behaviour selectable). */
    @Override
    public void openClassicRoom() {
        startActivity(new Intent(this, com.fadcam.ui.faditor.avatar.AvatarStudioActivity.class));
    }

    @Override
    public void openFromPicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(i, REQ_OPEN);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    @Override
    public void newFromPictures() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(i, REQ_PICTURES);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    @Override
    public void newFromLayeredFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(i, REQ_PSD);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    @Override
    public void newFromSheet() {
        cutoutMode = false;
        pickSheet();
    }

    private void pickSheet() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(i, REQ_SHEET);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    /** The "Cut out parts" door: the same picker and reading as the sheet door, but the cutter opens with every find ticked, biggest first. */
    @Override
    public void newFromCutout() {
        cutoutMode = true;
        pickSheet();
    }

    private boolean cutoutMode;

    /** The sheet is read (down to a size the phone can work on), its plain background taken away, its drawings found; the cutter opens over the room. */
    private void sheetDoor(final Uri uri) {
        JoyFolderHome.io().execute(() -> {
            android.graphics.Bitmap b = null;
            cc.joycreator.avatar.intake.SheetCutter.Sheet sheet = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    byte[] raw = readAll(in);
                    for (int side = 2000; sheet == null; side /= 2) try {                     // smaller when the phone has no room for that
                        android.graphics.Bitmap src = com.fadcam.ui.faditor.util.ArtReader.readTrimmed(raw, side);
                        if (src == null) break;
                        int w = src.getWidth(), h = src.getHeight();
                        int[] px = new int[w * h];
                        src.getPixels(px, 0, w, 0, 0, w, h);
                        src.recycle();
                        cc.joycreator.avatar.intake.SheetCutter.Sheet found = cc.joycreator.avatar.intake.SheetCutter.read(px, w, h);
                        b = android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888);
                        sheet = found;
                    } catch (OutOfMemoryError e) {
                        if (side < 500) throw e;
                    }
                }
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "sheet not read", e);
            }
            final android.graphics.Bitmap pic = b;
            final cc.joycreator.avatar.intake.SheetCutter.Sheet read = sheet;
            main.post(() -> {
                if (isFinishing()) return;
                if (pic == null || read == null) {
                    JoyToast.error(this, R.string.avatar_no_pictures, Toast.LENGTH_LONG).show();
                    return;
                }
                openCutter(read, pic);
            });
        });
    }

    private void openCutter(final cc.joycreator.avatar.intake.SheetCutter.Sheet sheet, final android.graphics.Bitmap pic) {
        final cc.joycreator.avatar.ui.SheetCutterView[] cv = new cc.joycreator.avatar.ui.SheetCutterView[1];
        cv[0] = new cc.joycreator.avatar.ui.SheetCutterView(this, sheet, pic, cutoutMode, new cc.joycreator.avatar.ui.SheetCutterView.Listener() {
            @Override
            public void make(java.util.List<cc.joycreator.avatar.intake.SheetCutter.Piece> pieces, String zone, String group) {
                doorView = null;                                              // (Back is the room's own again)
                doorBitmap = null;
                ((ViewGroup) cv[0].getParent()).removeView(cv[0]);
                pic.recycle();
                finishSheet(pieces, zone, group);
            }

            @Override
            public void cancel() {
                doorView = null;
                doorBitmap = null;
                ((ViewGroup) cv[0].getParent()).removeView(cv[0]);
                pic.recycle();
            }
        });
        cv[0].setFitsSystemWindows(true);                                     // clear of the status and gesture bars, as the room's own root (Android 15+ draws edge to edge)
        addContentView(cv[0], new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        cv[0].requestApplyInsets();
        doorView = cv[0];
        doorBitmap = pic;
    }

    /** The cut drawings become a new character: each a picture, laid out in Extras, ready to be told what it is. */
    private void finishSheet(final java.util.List<cc.joycreator.avatar.intake.SheetCutter.Piece> pieces, final String zone, final String group) {
        JoyFolderHome.io().execute(() -> {
            CharacterDoc made = null;
            try {
                java.util.ArrayList<cc.joycreator.avatar.file.LooseCharacter.Pic> pics = new java.util.ArrayList<>();
                int n = 0;
                for (cc.joycreator.avatar.intake.SheetCutter.Piece p : pieces) {
                    android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(p.px, p.w, p.h, android.graphics.Bitmap.Config.ARGB_8888);
                    ByteArrayOutputStream png = new ByteArrayOutputStream();
                    b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
                    b.recycle();
                    n++;
                    pics.add(new cc.joycreator.avatar.file.LooseCharacter.Pic(getString(R.string.avatar_part_n, n), p.w, p.h,
                            "data:image/png;base64," + android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP)));
                }
                made = CharacterOpen.read(cc.joycreator.avatar.intake.SheetParts.build(getString(R.string.avatar_untitled), pics, zone, group).toString());
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "character not made", e);
            }
            final CharacterDoc result = made;
            main.post(() -> {
                if (isFinishing()) return;
                if (result == null) {
                    JoyToast.error(this, R.string.avatar_no_pictures, Toast.LENGTH_LONG).show();
                    return;
                }
                adopt(result, null, true);
                inHand = null;
                showCharacter();
                setLayersShown(true);
                main.postDelayed(autosave, 1500);
            });
        });
    }

    @Override
    public void characterAction(CharacterStore.Entry entry, String what, String arg) {
        if (what.equals("share")) {                              // P054: a character in the folder: a video, a picture or its editable copy
            cc.joycreator.avatar.studio.RoomExportSheet.show(this, entry.path, entry.name, null, true);
            return;
        }
        if (what.equals("rename") && (arg == null || arg.trim().isEmpty() || arg.trim().equals(entry.name))) {      // the same name is no change
            openMenu();
            return;
        }
        if (what.equals("rename") && entry.path.equals(characterPath) && character != null && edit != null) {   // the one on the stage: one undo step on it, and its file follows
            renameCharacter(arg.trim());
            saveCurrent(rel -> {
                if (isFinishing()) return;
                if (rel == null) JoyToast.error(this, R.string.avatar_card_failed, Toast.LENGTH_SHORT).show();
                else JoyToast.done(this, R.string.avatar_card_done, Toast.LENGTH_SHORT).show();
                openMenu();
            });
            return;
        }
        keepWaiting();                                          // (a copy of the one on the stage is of it as it is now)
        final boolean gone = !what.equals("copy") && !what.equals("rename");
        JoyFolderHome.io().execute(() -> {
            boolean ok;
            if (what.equals("copy")) ok = CharacterStore.copy(this, entry.path) != null;
            else if (what.equals("rename")) {
                final String to = CharacterStore.rename(this, entry.path, arg);
                ok = to != null;
                final String uid = ok ? ledger.renamed(entry.path, to, arg.trim()) : null;
                if (uid != null) main.post(() -> {
                    if (sceneRoom != null) sceneRoom.characterRenamed(uid, arg.trim());
                });
            }
            else {
                ok = CharacterStore.remove(this, entry.path);
                if (ok) justDeleted.add(entry.path);
            }
            main.post(() -> {
                if (ok && gone) {
                    TROUBLES.forgetFile(entry.path);     // (deleted: a save that waited for room must not bring it back)
                    JoyFolderHome.io().execute(() -> justDeleted.remove(entry.path));       // every save asked for before now has had its turn
                }
                if (isFinishing()) return;
                JoyToast.done(this, ok ? R.string.avatar_card_done : R.string.avatar_card_failed, Toast.LENGTH_SHORT).show();
                openMenu();
            });
        });
    }

    @Override
    public void newFromWholeDrawing() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        try {
            startActivityForResult(i, REQ_WHOLE);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    /** The whole drawing is read (down to a size the phone can pin on), its see-through edges trimmed, and the pin wizard opens over the room. */
    private void wholeDoor(final Uri uri) {
        JoyFolderHome.io().execute(() -> {
            android.graphics.Bitmap b = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    byte[] raw = readAll(in);
                    b = com.fadcam.ui.faditor.util.ArtReader.readTrimmed(raw, 1400);
                }
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "drawing not read", e);
            }
            final android.graphics.Bitmap pic = b;
            main.post(() -> {
                if (isFinishing()) return;
                if (pic == null) {
                    JoyToast.error(this, R.string.avatar_no_pictures, Toast.LENGTH_LONG).show();
                    return;
                }
                openPinWizard(pic);
            });
        });
    }

    private void openPinWizard(final android.graphics.Bitmap pic) {
        final String name = getString(R.string.avatar_untitled);
        final cc.joycreator.avatar.ui.PinWizard[] wiz = new cc.joycreator.avatar.ui.PinWizard[1];
        wiz[0] = new cc.joycreator.avatar.ui.PinWizard(this, pic, name, new cc.joycreator.avatar.ui.PinWizard.Listener() {
            @Override
            public void done(java.util.List<cc.joycreator.avatar.intake.WholeDrawing.Pin> pins) {
                doorView = null;                                               // (Back is the room's own again)
                doorBitmap = null;
                ((ViewGroup) wiz[0].getParent()).removeView(wiz[0]);
                finishWhole(pic, name, pins);
            }

            @Override
            public void cancel() {
                doorView = null;                                               // (Back is the room's own again)
                doorBitmap = null;
                ((ViewGroup) wiz[0].getParent()).removeView(wiz[0]);
                pic.recycle();
            }
        });
        wiz[0].setFitsSystemWindows(true);                                     // clear of the status and gesture bars, as the room's own root (Android 15+ draws edge to edge)
        addContentView(wiz[0], new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        wiz[0].requestApplyInsets();
        doorView = wiz[0];
        doorBitmap = pic;
    }

    private void finishWhole(final android.graphics.Bitmap pic, final String name, final java.util.List<cc.joycreator.avatar.intake.WholeDrawing.Pin> pins) {
        JoyFolderHome.io().execute(() -> {
            CharacterDoc made = null;
            try {
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                pic.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
                String url = "data:image/png;base64," + android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP);
                org.json.JSONObject doc = cc.joycreator.avatar.intake.WholeDrawing.build(name, pic.getWidth(), pic.getHeight(), url);
                cc.joycreator.avatar.intake.WholeDrawing.pin(doc, pins);
                made = CharacterOpen.read(doc.toString());
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "character not made", e);
            }
            pic.recycle();
            final CharacterDoc result = made;
            main.post(() -> {
                if (isFinishing()) return;
                if (result == null) {
                    JoyToast.error(this, R.string.avatar_no_pictures, Toast.LENGTH_LONG).show();
                    return;
                }
                adopt(result, null, true);
                inHand = null;
                showCharacter();
                JoyToast.done(this, R.string.avatar_wizard_pinned, Toast.LENGTH_LONG).show();
                main.postDelayed(autosave, 1500);
            });
        });
    }

    // ── the Menu: Create new avatar, Add pictures, One long card per part (PARITY rows 39, 40) ──────

    /** A blank page, as the pilot's {@code blank()}: the one on the stage is kept first (adopt saves it). */
    @Override
    public void newBlank() {
        CharacterDoc made = null;
        try {
            made = CharacterOpen.read(cc.joycreator.avatar.file.NewAvatar.blank(getString(R.string.avatar_untitled)).toString());
        } catch (Exception e) {
            Log.w(TAG, "blank character not made", e);
        }
        if (made == null) {
            JoyToast.error(this, R.string.avatar_cannot_open, Toast.LENGTH_LONG).show();
            return;
        }
        adopt(made, null, true);
        inHand = null;
        showCharacter();
        setLayersShown(true);
        main.postDelayed(autosave, 1500);
    }

    @Override
    public void addPictures() {
        if (character == null) {
            JoyToast.selectFirst(this, R.string.avatar_add_pictures_none, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            startActivityForResult(i, REQ_ADD_PICTURES);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    /** Reads each picked picture (at most 512 px on a side, named by its file) and brings them into the open character as one step. */
    private void addPicturesDoor(final List<Uri> uris) {
        final String uid = character == null ? null : character.json.optString("uid");        // (the same character, even after edits re-read it)
        if (uid == null) return;
        JoyFolderHome.io().execute(() -> {
            java.util.ArrayList<cc.joycreator.avatar.file.LooseCharacter.Pic> pics = new java.util.ArrayList<>();
            int n = 0;
            for (Uri u : uris) {
                try (InputStream in = getContentResolver().openInputStream(u)) {
                    if (in == null) continue;
                    byte[] raw = readAll(in);
                    com.fadcam.ui.faditor.util.ArtReader.Art art = com.fadcam.ui.faditor.util.ArtReader.readArt(raw, 512);
                    if (art == null) continue;
                    android.graphics.Bitmap b = art.bitmap;
                    ByteArrayOutputStream png = new ByteArrayOutputStream();
                    b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
                    String url = "data:image/png;base64," + android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP);
                    n++;
                    String fileName = displayName(u);
                    pics.add(new cc.joycreator.avatar.file.LooseCharacter.Pic(fileName.trim().isEmpty() ? getString(R.string.avatar_picture_n, n) : cc.joycreator.avatar.intake.RoleGuess.clean(fileName), art.w, art.h, url));
                    b.recycle();
                } catch (Exception | OutOfMemoryError e) {
                    Log.w(TAG, "picture not read", e);
                }
            }
            main.post(() -> {
                if (isFinishing() || character == null || !uid.equals(character.json.optString("uid"))) return;               // another character came on the stage meanwhile
                if (pics.isEmpty()) {
                    JoyToast.error(this, R.string.avatar_no_pictures, Toast.LENGTH_LONG).show();
                    return;
                }
                edit.apply(getString(R.string.avatar_step_add_pictures), d -> cc.joycreator.avatar.file.NewAvatar.addPictures(d.json, pics));
                setLayersShown(true);
                JoyToast.done(this, getString(R.string.avatar_pictures_added, pics.size()), Toast.LENGTH_LONG).show();
            });
        });
    }

    /** A picked file's name without its ending ("left arm.png" gives "left arm"), or "". */
    private String displayName(Uri u) {
        try (android.database.Cursor q = getContentResolver().query(u, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst() && !q.isNull(0)) {
                String s = q.getString(0);
                int dot = s.lastIndexOf('.');
                return dot > 0 ? s.substring(0, dot) : s;
            }
        } catch (Exception e) {
            Log.w(TAG, "no file name", e);
        }
        return "";
    }

    @Override
    public boolean longCard() {
        return getSharedPreferences("avatar_room", MODE_PRIVATE).getBoolean("long_card", false);
    }

    @Override
    public void setLongCard(boolean on) {
        getSharedPreferences("avatar_room", MODE_PRIVATE).edit().putBoolean("long_card", on).apply();
        if (character != null) parts.show(character, inHand, stageIndex);
    }

    @Override
    public boolean puppetBlur() {
        return getSharedPreferences("avatar_room", MODE_PRIVATE).getBoolean("puppet_blur", true);
    }

    @Override
    public void setPuppetBlur(boolean on) {
        getSharedPreferences("avatar_room", MODE_PRIVATE).edit().putBoolean("puppet_blur", on).apply();
        glStage.setMotionBlur(on);
    }

    @Override
    public void updateTheArt() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try {
            startActivityForResult(i, REQ_UPDATE);
        } catch (Exception e) {
            Log.w(TAG, "no file picker", e);
        }
    }

    /** The PNG text of one layer's pixels (the phone's bitmap code behind {@code PsdDoor.PngEncoder}). */
    private static String pngOf(int w, int h, byte[] rgba) {
        int[] px = new int[w * h];
        for (int k = 0; k < px.length; k++) {
            int o = k * 4;
            px[k] = ((rgba[o + 3] & 255) << 24) | ((rgba[o] & 255) << 16) | ((rgba[o + 1] & 255) << 8) | (rgba[o + 2] & 255);
        }
        android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        b.setPixels(px, 0, w, 0, 0, w, h);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
        b.recycle();
        return "data:image/png;base64," + android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP);
    }

    /** Reads the repainted file on a copy, then lays the result over the character as ONE undo step. */
    private void updateDoor(final Uri uri) {
        final CharacterDoc now = character;
        if (now == null) return;
        JoyFolderHome.io().execute(() -> {
            org.json.JSONObject copy = null;
            cc.joycreator.avatar.intake.PsdUpdate.Result res = null;
            String say = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new java.io.IOException(getString(R.string.avatar_psd_unreadable));
                cc.joycreator.avatar.intake.PsdReader psd = cc.joycreator.avatar.intake.PsdReader.parse(readAll(in));
                copy = new org.json.JSONObject(now.json.toString());
                res = cc.joycreator.avatar.intake.PsdUpdate.apply(copy, psd, AvatarRoomActivity::pngOf);
            } catch (java.io.IOException e) {
                say = e.getMessage();
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "update not read", e);
            }
            final org.json.JSONObject fresh = copy;
            final cc.joycreator.avatar.intake.PsdUpdate.Result r = res;
            final String line = say;
            main.post(() -> {
                if (isFinishing()) return;
                if (fresh == null || r == null) {
                    JoyToast.error(this, line != null ? line : getString(R.string.avatar_psd_unreadable), Toast.LENGTH_LONG).show();
                    return;
                }
                if (character != now) {                             // another character came on the stage meanwhile, or this one was changed
                    JoyToast.error(this, R.string.avatar_drawing_again_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                swapped(getString(R.string.avatar_step_update_art), d -> {
                    d.json.put("root", fresh.getJSONObject("root"));
                    d.json.put("pictures", fresh.getJSONObject("pictures"));
                    if (fresh.has("fine")) d.json.put("fine", fresh.getJSONObject("fine"));
                });
                JoyToast.done(this, getString(R.string.avatar_update_done, r.replaced + r.finer, r.added, r.left), Toast.LENGTH_LONG).show();
            });
        });
    }

    /** Reads the layered file, builds the character (every layer's picture inside it), and puts it on the stage. */
    private void layeredDoor(final Uri uri) {
        JoyFolderHome.io().execute(() -> {
            CharacterDoc made = null;
            String say = null;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new java.io.IOException(getString(R.string.avatar_psd_unreadable));
                cc.joycreator.avatar.intake.PsdReader psd = cc.joycreator.avatar.intake.PsdReader.parse(readAll(in));
                cc.joycreator.avatar.intake.PsdDoor.Summary sum = new cc.joycreator.avatar.intake.PsdDoor.Summary();
                made = CharacterOpen.read(cc.joycreator.avatar.intake.PsdDoor.build(psd, getString(R.string.avatar_untitled), AvatarRoomActivity::pngOf, sum).toString());
                if (made != null) {
                    say = getString(R.string.avatar_psd_found, sum.layers, sum.groups);
                    if (sum.clipped > 0) say += getString(R.string.avatar_psd_clipped_note, sum.clipped);
                    if (sum.blended > 0) say += getString(R.string.avatar_psd_blend_note, sum.blended);
                }
            } catch (java.io.IOException e) {
                say = e.getMessage();           // already one plain sentence
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "layered file not opened", e);
            }
            final CharacterDoc result = made;
            final String line = say;
            main.post(() -> {
                if (isFinishing()) return;
                if (result == null) {
                    JoyToast.error(this, line != null ? line : getString(R.string.avatar_psd_unreadable), Toast.LENGTH_LONG).show();
                    return;
                }
                adopt(result, null, true);
                inHand = null;
                showCharacter();
                setLayersShown(true);
                JoyToast.done(this, line, Toast.LENGTH_LONG).show();
                main.postDelayed(autosave, 1500);
            });
        });
    }

    /** A character of a layered file, as {@link #layeredDoor} reads it; the layers' names say what each part is. Folder thread. */
    @androidx.annotation.NonNull
    static CharacterDoc ofLayers(java.io.File file, String name) throws Exception {
        try (InputStream in = new java.io.FileInputStream(file)) {
            CharacterDoc d = CharacterOpen.read(cc.joycreator.avatar.intake.PsdDoor.build(cc.joycreator.avatar.intake.PsdReader.parse(readAll(in)), name,
                    AvatarRoomActivity::pngOf, new cc.joycreator.avatar.intake.PsdDoor.Summary()).toString());
            if (d == null) throw new java.io.IOException("The drawing's layers couldn't be read.");
            return d;
        }
    }

    /** Joybot's new character comes on the stage; it is saved by the caller. */
    void joybotAdopt(CharacterDoc made) {
        adopt(made, null, true);
        inHand = null;
        showCharacter();
        setLayersShown(true);
    }

    /** Reads each picked picture (at most 512 px on a side), builds the new character, and puts it on the stage. */
    private void pictureDoor(final List<Uri> uris) {
        JoyFolderHome.io().execute(() -> {
            java.util.ArrayList<cc.joycreator.avatar.file.LooseCharacter.Pic> pics = new java.util.ArrayList<>();
            int n = 0;
            for (Uri u : uris) {
                try (InputStream in = getContentResolver().openInputStream(u)) {
                    if (in == null) continue;
                    byte[] raw = readAll(in);
                    com.fadcam.ui.faditor.util.ArtReader.Art art = com.fadcam.ui.faditor.util.ArtReader.readArt(raw, 512);
                    if (art == null) continue;
                    android.graphics.Bitmap b = art.bitmap;
                    ByteArrayOutputStream png = new ByteArrayOutputStream();
                    b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, png);
                    String url = "data:image/png;base64," + android.util.Base64.encodeToString(png.toByteArray(), android.util.Base64.NO_WRAP);
                    n++;
                    pics.add(new cc.joycreator.avatar.file.LooseCharacter.Pic(getString(R.string.avatar_picture_n, n), art.w, art.h, url));
                    b.recycle();
                } catch (Exception | OutOfMemoryError e) {
                    Log.w(TAG, "picture not read", e);
                }
            }
            CharacterDoc made = null;
            if (!pics.isEmpty()) {
                try {
                    made = CharacterOpen.read(cc.joycreator.avatar.file.LooseCharacter.build(getString(R.string.avatar_untitled), pics).toString());
                } catch (Exception e) {
                    Log.w(TAG, "character not made", e);
                }
            }
            final CharacterDoc result = made;
            main.post(() -> {
                if (isFinishing()) return;
                if (result == null) {
                    JoyToast.error(this, R.string.avatar_no_pictures, Toast.LENGTH_LONG).show();
                    return;
                }
                adopt(result, null, true);
                inHand = null;
                showCharacter();
                setLayersShown(true);      // the pictures are the layers: show them
                main.postDelayed(autosave, 1500);
            });
        });
    }

    private static byte[] readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        roomChat.onActivityResult(req, res, data);
        if (comingBack != null) held.add(() -> answered(req, res, data));             // (for a character or a scene that is not back yet)
        else answered(req, res, data);
    }

    /** A picker's answer, for what is on the stage. */
    private void answered(int req, int res, Intent data) {
        if (req == REQ_UPDATE && res == RESULT_OK && data != null && data.getData() != null) {
            updateDoor(data.getData());
            return;
        }
        if (req == REQ_SCENEPIC && res == RESULT_OK && data != null && sceneRoom != null) {
            java.util.ArrayList<Uri> uris = new java.util.ArrayList<>();
            if (data.getClipData() != null)
                for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
            sceneRoom.picturesChosen(scenePicKind, uris);
            return;
        }
        if (req == REQ_VOICE && res == RESULT_OK && data != null && data.getData() != null) {
            startVoice(data.getData());
            return;
        }
        if (req == REQ_LOOK && res == RESULT_OK && data != null && data.getData() != null) {
            pictureDoor(data.getData(), true);
            return;
        }
        if (req == REQ_TONE && res == RESULT_OK && data != null && data.getData() != null) {
            toneDoor(data.getData());
            return;
        }
        if (req == REQ_RIDER && res == RESULT_OK && data != null && data.getData() != null) {
            riderDoor(data.getData());
            return;
        }
        if (req == REQ_BODY && res == RESULT_OK && data != null && data.getData() != null) {
            bodyDoor(data.getData());
            return;
        }
        if (req == REQ_MOUTHS && res == RESULT_OK && data != null && data.getData() != null) {
            mouthDoor(data.getData());
            return;
        }
        if (req == REQ_SHEET && res == RESULT_OK && data != null && data.getData() != null) {
            sheetDoor(data.getData());
            return;
        }
        if (req == REQ_WHOLE && res == RESULT_OK && data != null && data.getData() != null) {
            wholeDoor(data.getData());
            return;
        }
        if (req == REQ_PSD && res == RESULT_OK && data != null && data.getData() != null) {
            layeredDoor(data.getData());
            return;
        }
        if (req == REQ_ADD_PICTURES && res == RESULT_OK && data != null) {
            java.util.ArrayList<Uri> uris = new java.util.ArrayList<>();
            if (data.getClipData() != null)
                for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
            if (!uris.isEmpty()) addPicturesDoor(uris);
            return;
        }
        if (req == REQ_PICTURES && res == RESULT_OK && data != null) {
            java.util.ArrayList<Uri> uris = new java.util.ArrayList<>();
            if (data.getClipData() != null)
                for (int i = 0; i < data.getClipData().getItemCount(); i++) uris.add(data.getClipData().getItemAt(i).getUri());
            else if (data.getData() != null) uris.add(data.getData());
            if (!uris.isEmpty()) pictureDoor(uris);
            return;
        }
        if (req != REQ_OPEN || res != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        JoyFolderHome.io().execute(() -> {
            CharacterDoc d = null;
            int no = R.string.avatar_cannot_open;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    String text = new String(out.toByteArray(), StandardCharsets.UTF_8);
                    d = CharacterOpen.read(text);
                    if (d == null) {
                        cc.joycreator.avatar.file.CharacterFile.Why why = cc.joycreator.avatar.file.CharacterShare.whyNot(text);
                        if (why == cc.joycreator.avatar.file.CharacterFile.Why.NEWER) no = R.string.avatar_open_newer;
                        else if (why == cc.joycreator.avatar.file.CharacterFile.Why.CUT) no = R.string.avatar_open_cut;
                    }
                    if (d != null) cc.joycreator.avatar.file.CharacterShare.asImport(d);   // a file from somebody else (or the folder, by the picker) is a copy of its own
                }
            } catch (Exception | OutOfMemoryError e) {
                Log.w(TAG, "file not read", e);
            }
            final CharacterDoc opened = d;
            final int say = no;
            main.post(() -> {
                if (isFinishing()) return;
                if (opened == null) {
                    JoyToast.error(this, say, Toast.LENGTH_LONG).show();
                    return;
                }
                adopt(opened, null, true);                // not in the folder yet: Save puts it there
                showCharacter();
            });
        });
    }

    @Override
    public void shareNow() {                                    // the Menu's Share icon (P054): Export's sheet under its own title, a video first (12-23)
        openExport(true);
    }

    @Override
    public void exportNow() {                                   // the Menu's Export icon (audit item 4), and Perform's Use it row (item 33)
        openExport();
    }

    @Override
    public boolean useIt() {
        return true;
    }

    @Override
    public boolean spriteSheetShown() {                         // always, as the pilot's Use it row (checklist 33): spriteSheet() saves the
        return true;                                            // character first, so one with no file yet gets one; hiding it in a scene
    }                                                           // also left it hidden after the scene closed (the panel was not rebuilt)

    @Override
    public void spriteSheet() {                                 // Perform's Use it row (audit item 33): saved first, so the bake reads the current file
        if (character == null) return;
        final cc.joycreator.avatar.perform.Take take = inputs.recorder.take();
        JoyToast.makeText(this, getString(R.string.avatar_sheet_baking), Toast.LENGTH_SHORT).show();
        saveCurrent(rel -> {
            if (isFinishing()) return;
            if (rel == null) {
                sayCannotSave();
                return;
            }
            cc.joycreator.avatar.perform.TakeSheet.bake(this, rel, characterName(), take, (pic, plan) -> {
                if (isFinishing()) return;
                if (pic == null) JoyToast.error(this, R.string.avatar_sheet_failed, Toast.LENGTH_LONG).show();
                else JoyToast.makeText(this, getString(plan.cut ? R.string.avatar_sheet_saved_cut : R.string.avatar_sheet_saved,
                        pic.substring(pic.lastIndexOf('/') + 1), plan.n, plan.fps), Toast.LENGTH_LONG).show();
            });
        });
    }

    @Override
    public void newScene() {                                    // the Menu's "Create new scene" card (audit item 4)
        if (sceneUi != null) sceneUi.newScene();
    }

    @Override
    public void saveNow() {
        fresh = false;                                          // a Save asked for is kept as saved, edit or not
        saveCurrent(rel -> {
            if (isFinishing()) return;
            if (rel == null) sayCannotSave();
            else JoyToast.done(this, R.string.avatar_saved, Toast.LENGTH_SHORT).show();
        });
    }
}
