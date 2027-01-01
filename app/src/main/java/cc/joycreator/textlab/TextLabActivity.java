package cc.joycreator.textlab;


import com.fadcam.ui.dialogkit.JoyToast;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.joyfolder.FileKind;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.vislab.gl.ShaderLib;
import com.fadcam.vislab.room.Ui;

import org.json.JSONObject;

import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The TextLab room (TEXT-1): a look drawn live on the person's words, every slider of it in tabs, the pieces it is
 * built from, its light (Live with the phone, Still, Sway), its progress (burn, blow away, grow, shatter), a
 * background and a font; Save (the user's copy wins), rename, delete, back to the original; undo; Export; Joybot.
 *
 * <p>Opened from the lobby, the Library (a saved look, {@link #EXTRA_LOOK_FILE}) or a Studio title
 * ({@link #EXTRA_TITLE_LOOK}: the room then hands the edited look back with "Use on the title").</p>
 */
public final class TextLabActivity extends Activity implements TlKnobPanel.Host {
    /** Every picker of this room opens through here: a phone with nothing to pick files with is told so (NoFilePicker). */
    @Override
    public void startActivityForResult(@NonNull Intent intent, int requestCode, @Nullable android.os.Bundle options) {
        try {
            super.startActivityForResult(intent, requestCode, options);
        } catch (android.content.ActivityNotFoundException e) {
            com.fadcam.ui.dialogkit.NoFilePicker.told(this, intent, requestCode, e);
        }
    }

    private static final String TAG = "TextLab";
    /** A look file in the Joy Creator folder to open ("Supplies/Looks/Dust.text.json"). */
    public static final String EXTRA_LOOK_FILE = "lookFile";
    /** A look's shelf key, or a built-in look's id, to open. */
    public static final String EXTRA_LOOK_ID = "lookId";
    /** A Studio title's look (JSON) to edit; the room returns {@link #EXTRA_RESULT_LOOK}. */
    public static final String EXTRA_TITLE_LOOK = "titleLook";
    /** Which Studio title it is ({@link TlTitleDraft#place}): its unsaved changes are kept under this. */
    static final String EXTRA_TITLE_PLACE = "titlePlace";
    public static final String EXTRA_WORDS = "words";
    public static final String EXTRA_RESULT_LOOK = "resultLook";
    /** The keyboard comes up on the words ("Type my words" in the lobby). */
    public static final String EXTRA_TYPE = "type";

    static final int BLACK = 0xFF0B0B0C, PANEL = 0xFF141417, CONTROL = 0xFF1F1F26, INK = 0xFFD4D4D8,
            DIM = 0xFF8A8A96, CYAN = com.fadcam.ui.faditor.Studio.ARMED;
    private static final int PICK_PICTURE = 41, PICK_FONT = 42, PICK_INK = 43, PICK_MATERIAL = 44;
    private static final String[][] STAGES = {{"", "The look's own"}, {"10", "Clear"}, {"0", "Black"},
            {"1", "Dark stage"}, {"7", "Smoke"}, {"2", "Brick wall"}, {"5", "Far lights"}, {"4", "Dusk grid"},
            {"3", "Sea and sky"}, {"8", "Night window"}, {"6", "Paper"}, {"9", "Cloth"}};

    /** The room that is open now (for Joybot), or null. */
    private static WeakReference<TextLabActivity> open = new WeakReference<>(null);

    private TlParts parts;
    private ImageView joy;
    private TlStage stage;
    private TlKnobPanel panel;
    private LookChipRow chips;
    private EditText wordsBox;
    private TextView nameView, undoBtn, redoBtn, lightLive, lightStill, lightSway, progPlay;
    private TlLightPad pad;
    private LinearLayout progRow;
    private SeekBar progBar;
    private TextView progLabel;
    private final TlUndo undo = new TlUndo();
    private TlTilt tilt;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final List<TextLookShelf.Item> shelf = new ArrayList<>();
    @Nullable private TextLookShelf.Item editing;
    /** FX1-c's Send to Studio in the top bar (gone in title mode). */
    @Nullable private ImageView sendBtn;
    private JSONObject look;
    private String words = "TEXT";
    private boolean dirty, titleMode;
    /** The look and words as last opened or saved: a change back to them is not a change. */
    private String savedLook = "", savedWords = "";
    @Nullable private String photoNote;
    /** The folder path of {@link #photo} (LAB-03: the look keeps it, {@link TlPhoto#KEY}). */
    @Nullable private String photoRel;
    /** TX-k: the drawing shown as the letters (the look keeps its path under {@link TlInk#KEY}), and that path. */
    @Nullable private Bitmap ink;
    @Nullable private String inkRel;
    /** P046: the photo of a shiny ball the letters take their material from ({@link TlMatcap#KEY}), and its path. */
    @Nullable private Bitmap material;
    @Nullable private String materialRel;
    /**
     * KNOWN-LAB-01: a draft from last time is being offered (kept until answered, unless new changes replace it); a
     * draft was taken back (the shelf's later reload must not open another look over it); the shelf key of the look
     * the draft was editing, until the shelf has it; the draft as last written (written again only when changed).
     */
    private boolean draftOffered, draftTaken;
    /** A Studio title's ({@link #EXTRA_TITLE_PLACE}); the changes are being used on it; Studio has them. */
    @Nullable private String titlePlace;
    private boolean using, handedBack;
    @Nullable private String pendingKey, draftWritten;
    /** The room is not the screen in front (Joybot's chat or another screen is over it, or it is put away). */
    private boolean away;
    private String light = TitleLook.SWAY;
    private float stillX, stillY;
    private long t0 = android.os.SystemClock.uptimeMillis();

    @Nullable
    public static TextLabActivity current() {
        return open.get();
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        try {
            parts = new TlParts(new JSONObject(ShaderLib.readAll(getAssets().open("textlab/parts.json"))));
        } catch (Exception e) {
            Log.e(TAG, "parts.json not read", e);
            JoyToast.error(this, R.string.textlab_could_not_open, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        tilt = new TlTilt(this);
        undo.worn = () -> editing;
        buildScreen();

        Intent in = getIntent();
        titleMode = in.hasExtra(EXTRA_TITLE_LOOK);
        titlePlace = titleMode ? in.getStringExtra(EXTRA_TITLE_PLACE) : null;
        if (sendBtn != null) sendBtn.setVisibility(titleMode ? View.GONE : View.VISIBLE);
        // A Studio title comes to be adjusted: its sliders are there. Otherwise as the person last had the room.
        simple = !titleMode && (state != null ? state.getBoolean(SIMPLE, true) : getSharedPreferences("textlab", MODE_PRIVATE).getBoolean(SIMPLE, true));
        typeFirst = state == null && !titleMode && in.getBooleanExtra(EXTRA_TYPE, false);
        if (typeFirst) getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        arrange();
        if (in.getStringExtra(EXTRA_WORDS) != null) words = in.getStringExtra(EXTRA_WORDS);
        shelf.addAll(TextLookShelf.builtIn(this));
        showChips();
        // KNOWN-LAB-01: unsaved work from a room Android closed. Coming back to that room (state is set): as it was.
        // Opening the room afresh: the look asked for, then the question whether to bring the changes back.
        java.io.File kept = draftFile();
        TlDraft draft = kept == null ? null : TlDraft.read(kept);
        if (titlePlace != null) {
            java.io.File files = getFilesDir();
            android.content.Context app = getApplicationContext();
            JoyFolderHome.io().execute(() -> TlTitleDraft.sweep(files,
                    id -> com.fadcam.ui.faditor.project.ProjectStorage.isOn(app, id), System.currentTimeMillis()));
        }
        if (draft != null && state != null) {
            restoreDraft(draft);
            loadFolder(null, false);
        } else {
            String title = in.getStringExtra(EXTRA_TITLE_LOOK);
            if (title != null) {
                try {
                    editing = null;
                    choose(new JSONObject(title), null, true);
                } catch (Exception e) {
                    Log.w(TAG, "title look not read", e);
                }
            }
            String id = in.getStringExtra(EXTRA_LOOK_ID);
            if (look == null && !shelf.isEmpty() && in.getStringExtra(EXTRA_LOOK_FILE) == null) {
                int i = indexOf(id);
                chooseItem(i >= 0 ? i : 0, in.getStringExtra(EXTRA_WORDS) == null);
            }
            loadFolder(in.getStringExtra(EXTRA_LOOK_FILE));
            if (draft != null && titleMode) offerTitleDraft(draft);
            else if (draft != null) offerDraft(draft, false);
            else startTyping();
        }
        setLight(TitleLook.SWAY);
    }

    // ---- unsaved work kept while the room is out of sight (KNOWN-LAB-01) -----------------------------

    /** This room's draft: one for the room, one for each Studio title. Null for a title nobody named. */
    @Nullable
    private java.io.File draftFile() {
        if (!titleMode) return TlDraft.file(getFilesDir());
        return titlePlace == null ? null : TlTitleDraft.file(getFilesDir(), titlePlace);
    }

    /** The title is on screen as Studio has it; the draft fills the room only when it is asked for. */
    private void offerTitleDraft(@NonNull TlDraft d) {
        TlTitleDraft.Found found = TlTitleDraft.found(d, savedLook, savedWords);
        if (found != TlTitleDraft.Found.IN_THE_TITLE) offerDraft(d, found == TlTitleDraft.Found.OFFER_TITLE_CHANGED);
        else if (!TlTitleEdit.notSavedYet(titlePlace)) TlDraft.delete(draftFile());
    }

    private void offerDraft(@NonNull TlDraft d, boolean titleChanged) {
        draftOffered = true;
        String body = getString(R.string.textlab_draft_body, d.name);
        if (titleChanged) body += " " + getString(R.string.textlab_draft_title_changed);
        // two answers and no way past: a stray tap that closed this would let the next change replace the draft
        TlSheet.mustChoose(this, getString(R.string.textlab_draft_title), body,
                getString(R.string.textlab_draft_bring), () -> {
                    draftOffered = false;
                    restoreDraft(d);
                }, getString(R.string.textlab_draft_let_go), () -> {
                    draftOffered = false;
                    TlDraft.delete(draftFile());
                    startTyping();
                });
    }

    /** The words are waited for ({@link #EXTRA_TYPE}): the keyboard stays up on them until the person does something. */
    private boolean typeFirst;

    private void startTyping() {
        if (!typeFirst || isFinishing()) return;
        wordsBox.requestFocus();
        wordsBox.selectAll();
        androidx.core.view.WindowCompat.getInsetsController(getWindow(), wordsBox).show(androidx.core.view.WindowInsetsCompat.Type.ime());
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        // The keyboard can only come once the window is in front, which is after the room has built itself.
        if (has && typeFirst && !draftOffered) wordsBox.post(() -> {
            startTyping();
            wordsBox.postDelayed(() -> typeFirst = false, 1500);   // (the shelf's reading may still set the look again)
        });
    }

    /** The draft's look, words, undo steps and "as saved" back on screen; the look it was editing once the shelf has it. */
    private void restoreDraft(@NonNull TlDraft d) {
        typeFirst = false;   // their own words are back
        // A title opened again is compared with what it is now; it may have changed since the draft was kept.
        boolean titleNow = titleMode && look != null;
        try {
            choose(new JSONObject(d.look), titleNow && d.words.equals(d.savedWords) ? null : d.words, false);
        } catch (Exception e) {
            Log.w(TAG, "draft not read", e);
            return;
        }
        draftTaken = true;
        draftWritten = d.source;   // this room's now
        if (!titleNow) {
            savedLook = d.savedLook;
            savedWords = d.savedWords;
        }
        undo.load(d.undo);
        editing = null;
        pendingKey = null;
        if (d.key != null) {
            int i = indexOf(d.key);
            if (i >= 0) {
                editing = shelf.get(i);
                chips.choose(i);
            } else {
                pendingKey = d.key;   // a look in the folder: the shelf's reload finds it
                loadFolder(null, false);
            }
        }
        changed();
    }

    /** Out of sight: keep the unsaved work, or take away this room's draft when it is no longer needed. */
    private void keepDraft() {
        if (look == null || draftOffered) return;   // a draft being offered is not touched
        keepDraft(false);
    }

    /**
     * {@code soon}: while the room is in front, a few seconds after a change (12-25). An app that crashes or is updated
     * gives no other moment, and everything since the room was opened went with it. The writing is done off the screen's
     * thread then; {@link #draftTurn} keeps an older one from landing after a newer.
     */
    private void keepDraft(boolean soon) {
        java.io.File f = draftFile();
        if (f == null || look == null || draftOffered || handedBack) return;   // handed back: gone once Studio has saved
        main.removeCallbacks(draftSoon);
        final int turn;
        synchronized (TlDraft.class) {
            turn = ++draftTurn;
            if (!dirty) {
                TlDraft.drop(f, draftWritten);
                draftWritten = null;
                return;
            }
        }
        try {
            TlDraft d = new TlDraft(look.toString(), words, savedLook, savedWords,
                    editing != null ? editing.key : pendingKey, nameOf(), undo.save());
            d.used = using;
            if (soon) JoyFolderHome.io().execute(() -> writeDraft(f, d, turn));
            else writeDraft(f, d, turn);
        } catch (Exception e) {
            Log.w(TAG, "unsaved work not kept", e);
        }
    }

    private void writeDraft(@NonNull java.io.File f, @NonNull TlDraft d, int turn) {
        try {
            String j = d.toJson();
            synchronized (TlDraft.class) {
                if (turn != draftTurn) return;
                draftWritten = TlDraft.keep(f, j, draftWritten);
            }
            toldNotKept = false;
        } catch (Exception e) {
            Log.w(TAG, "unsaved work not kept", e);
            if (toldNotKept) return;
            toldNotKept = true;
            boolean full = com.fadcam.joyfolder.SpaceErrors.isOutOfSpace(e);
            main.post(() -> JoyToast.error(this, full ? R.string.textlab_draft_full : R.string.textlab_draft_failed, Toast.LENGTH_LONG).show());
        }
    }

    private static final long DRAFT_SOON_MS = 4000;
    private final Runnable draftSoon = () -> keepDraft(true);
    private int draftTurn;                       // (guarded by TlDraft.class)
    private volatile boolean toldNotKept;

    // ---- the screen ---------------------------------------------------------------------------------

    /** The top bar: its buttons close up on a very narrow screen, where Joybot was half off the edge (12-23). */
    private LinearLayout bar;

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        labRoot = root;
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BLACK);

        LinearLayout top = new LinearLayout(this);
        bar = top;
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(6), dp(6), dp(8), dp(4));
        top.addView(iconButton("arrow_back", getString(R.string.textlab_back), v -> onBackPressed()));
        nameView = new TextView(this);
        nameView.setTextColor(INK);
        nameView.setTextSize(16);
        nameView.setSingleLine(true);
        nameView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nameView.setPadding(dp(6), 0, dp(6), 0);
        label(nameView, getString(R.string.textlab_hover_name));
        nameView.setOnClickListener(v -> askRename());
        top.addView(nameView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        undoBtn = iconButton("undo", getString(R.string.textlab_undo), v -> doUndo());
        redoBtn = iconButton("redo", getString(R.string.textlab_redo), v -> doRedo());
        top.addView(undoBtn);
        top.addView(redoBtn);
        top.addView(iconButton("save", getString(R.string.textlab_save_this_look), v -> save(null)));
        // FX1-c (owner's pick C3 "top", 12-10): Send to Studio, Studio's icon with an arrow into it. Hidden when Studio
        // opened the room (title mode): its way back there is "Use on the title", as today.
        sendBtn = new ImageView(this);
        sendBtn.setImageResource(com.fadcam.studiokit.R.drawable.ic_send_to_studio);
        sendBtn.setImageTintList(android.content.res.ColorStateList.valueOf(androidx.core.content.ContextCompat.getColor(this, R.color.s_room_studio)));
        sendBtn.setPadding(dp(8), dp(8), dp(8), dp(8));
        label(sendBtn, getString(R.string.room_send_textlab_tip));
        sendBtn.setContentDescription(getString(R.string.room_send_button));
        sendBtn.setOnClickListener(v -> sendToStudio());
        top.addView(sendBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));
        ImageView export = new ImageView(this);
        export.setImageResource(R.drawable.ic_export_studio);
        export.setPadding(dp(8), dp(8), dp(8), dp(8));
        label(export, getString(R.string.textlab_hover_export));
        export.setContentDescription(getString(R.string.textlab_hover_export));
        export.setOnClickListener(v -> askExport());
        top.addView(export, new LinearLayout.LayoutParams(dp(40), dp(40)));
        top.addView(iconButton("more_vert", getString(R.string.textlab_hover_more), v -> more()));
        joy = new ImageView(this);
        joy.setImageResource(R.drawable.joybot_neutral);
        joy.setBackgroundResource(R.drawable.joybot_orb);
        joy.setImageTintList(android.content.res.ColorStateList.valueOf(INK));
        int jp = dp(7);
        joy.setPadding(jp, jp, jp, jp);
        label(joy, getString(R.string.textlab_hover_joybot));
        com.fadcam.ui.lobby.arrival.JoybotOpen.markButton(joy);                   // big pop-ups: he flies out of here
        joy.setOnClickListener(v -> {
            // On a tablet the chat stands inside the room (TAB-1 K7b): the letters keep moving and the knobs stay live;
            // Joybot's changes already land in the open look (TextLabRoom).
            roomChat.open(v, new Intent(this, com.fadcam.ui.faditor.ai.ChatAssistantActivity.class)
                    .putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_ROOM, "TEXTLAB"), 0f);
            com.fadcam.ui.faditor.ai.joybot.JoybotPulse.breathe(v, false);
        });
        LinearLayout.LayoutParams jlp = new LinearLayout.LayoutParams(dp(40), dp(40));
        jlp.setMarginStart(dp(6));
        top.addView(joy, jlp);
        root.addView(top);

        // TAB-d: the picture and its rows in one column, the sliders in the other; stacked upright, side by side sideways
        roomContent = new LinearLayout(this);
        roomColumn = new LinearLayout(this);
        roomColumn.setOrientation(LinearLayout.VERTICAL);
        roomContent.addView(roomColumn);
        root.addView(roomContent, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        FrameLayout stageBox = new FrameLayout(this);
        stage = new TlStage(this);
        stage.setTrouble(why -> Toast.makeText(this, why, Toast.LENGTH_LONG).show());
        stage.setMissed(() -> {
            if (!isFinishing()) JoyToast.warn(this, R.string.textlab_letters_missed, Toast.LENGTH_LONG).show();
        });
        stage.setRestore(() -> {
            if (look == null) return;
            stage.show(look, words.isEmpty() ? " " : words);
            if (photo != null && look.optInt("stage", 1) == 11) stage.run(r -> r.setPhoto(photo));
            if (ink != null && look.has(TlInk.KEY)) stage.run(r -> r.setInk(ink));
            if (material != null && look.has(TlMatcap.KEY)) stage.run(r -> r.setMaterial(material));
        });
        stage.setOnClickListener(v -> {
            stage.setHeld(!stage.held());
            JoyToast.makeText(this, getString(stage.held() ? R.string.textlab_held_toast : R.string.textlab_playing_toast), Toast.LENGTH_SHORT).show();
        });
        label(stage, getString(R.string.textlab_hover_stage));
        stageBox.addView(stage);
        this.stageBox = stageBox;
        roomColumn.addView(stageBox);

        chips = new LookChipRow(this);
        chips.setPadding(dp(8), dp(6), dp(8), dp(2));
        chips.setOnPick(this::askThenChoose);
        roomColumn.addView(chips, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout wordsRow = row();
        wordsBox = new EditText(this);
        wordsBox.setSingleLine(true);
        wordsBox.setTextColor(INK);
        wordsBox.setHintTextColor(DIM);
        wordsBox.setHint(R.string.textlab_words_hint);
        wordsBox.setTextSize(15);
        wordsBox.setPadding(dp(12), dp(6), dp(12), dp(6));
        wordsBox.setBackground(round(CONTROL));
        // The look's own sample word goes as you type yours (TITAN became TITANHELLO); your own words keep the cursor where you tap.
        wordsBox.setSelectAllOnFocus(true);
        wordsBox.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && !v.hasFocus())
                wordsBox.setSelectAllOnFocus(look == null || !wordsTyped());
            return false;
        });
        wordsBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (!wordsBox.hasFocus() || look == null) return;
                String now = s.toString();
                if (now.equals(words)) return;
                // LAB-06: typing is an undo step (a run of letters is one) and, as any new change, forgets redo
                undo.typed(look.toString(), words, getString(R.string.textlab_words));
                words = now;
                // typing words means the words again (TX-k): the drawing is one undo away
                if (look.has(TlInk.KEY)) {
                    look.remove(TlInk.KEY);
                    stage.run(r -> r.setInk(null));
                }
                changed();
                final String ws = words.isEmpty() ? " " : words;
                stage.run(r -> r.setText(ws));
            }
        });
        wordsBox.setOnFocusChangeListener((v, has) -> {
            if (!has) undo.endTyping();
            showNudge();
        });
        FrameLayout wordsHold = new FrameLayout(this);
        wordsBox.setMinimumHeight(dp(38));   // taller when the phone's text is: at the biggest size your words were cut in half
        wordsHold.addView(wordsBox, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        wordsNudge = new TextView(this);
        wordsNudge.setText(R.string.textlab_words_nudge);
        wordsNudge.setTextColor(DIM);
        wordsNudge.setTextSize(12);
        wordsNudge.setSingleLine(true);
        wordsNudge.setPadding(0, 0, dp(14), 0);
        wordsNudge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Never on top of the words themselves (the biggest text wrote it over TITAN).
        wordsNudge.getViewTreeObserver().addOnPreDrawListener(() -> {
            float words = wordsBox.getPaint().measureText(wordsBox.getText().toString()) + wordsBox.getPaddingLeft();
            wordsNudge.setAlpha(words + dp(8) > wordsNudge.getLeft() ? 0f : 1f);
            return true;
        });
        wordsHold.addView(wordsNudge, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.END));
        wordsRow.addView(wordsHold, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView replay = iconButton("replay", "Play the arrival again", v -> {
            stage.setHeld(false);
            stage.replay();
        });
        wordsRow.addView(replay);
        looksBtn = iconButton("grid_view", getString(R.string.textlab_all_looks_tip), v -> setSimple(true));
        wordsRow.addView(looksBtn);
        roomColumn.addView(wordsRow);

        lightRow = row();
        lightRow.addView(small(getString(R.string.textlab_light), R.drawable.ic_tl_light));
        lightLive = pill(getString(R.string.textlab_light_live), getString(R.string.textlab_light_live_tip), R.drawable.ic_tl_record_tilt);
        lightStill = pill(getString(R.string.textlab_light_still), getString(R.string.textlab_light_still_tip), R.drawable.ic_tl_still);
        lightSway = pill(getString(R.string.textlab_light_sway), getString(R.string.textlab_light_sway_tip), R.drawable.ic_tl_sway);
        lightLive.setOnClickListener(v -> setLight("live"));
        lightStill.setOnClickListener(v -> setLight(TitleLook.STILL));
        lightSway.setOnClickListener(v -> setLight(TitleLook.SWAY));
        lightRow.addView(lightLive);
        lightRow.addView(lightStill);
        lightRow.addView(lightSway);
        pad = new TlLightPad(this);
        pad.onMoved = (x, y, done) -> {
            stillX = x;
            stillY = y;
            if ("live".equals(light)) setLight(TitleLook.STILL);
        };
        lightRow.addView(pad, new LinearLayout.LayoutParams(dp(56), dp(34)));
        roomColumn.addView(lightRow);

        progRow = row();
        progLabel = small(getString(R.string.textlab_progress), R.drawable.ic_tl_plays);
        progRow.addView(progLabel);
        progPlay = pill(getString(R.string.textlab_plays), getString(R.string.textlab_plays_tip), R.drawable.ic_tl_by_itself);
        progPlay.setOnClickListener(v -> playProgress());
        progRow.addView(progPlay);
        progBar = new SeekBar(this);
        progBar.setMax(1000);
        progBar.setProgressTintList(android.content.res.ColorStateList.valueOf(CYAN));
        progBar.setThumbTintList(android.content.res.ColorStateList.valueOf(CYAN));
        label(progBar, getString(R.string.textlab_hover_progress_bar));
        progBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                if (user) holdProgress(v / 1000.0);
            }

            @Override public void onStartTrackingTouch(SeekBar s) {}

            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        progRow.addView(progBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        roomColumn.addView(progRow);

        // The first view's three buttons (owner's pick 3B, 12-23)
        doneRow = new com.google.android.material.chip.ChipGroup(this);
        doneRow.setChipSpacingHorizontal(dp(8));
        doneRow.setChipSpacingVertical(dp(8));
        doneRow.setPadding(dp(12), dp(8), dp(12), dp(10));
        doneRow.addView(big(R.string.room_send_use_in_studio, R.string.room_send_textlab_tip, com.fadcam.ui.faditor.Studio.GO, com.fadcam.ui.faditor.Studio.ON_GO, this::sendToStudio));
        doneRow.addView(big(R.string.textlab_share, R.string.textlab_hover_export, CONTROL, INK, this::askExport));
        doneRow.addView(big(R.string.textlab_adjust, R.string.textlab_adjust_tip, CONTROL, INK, () -> setSimple(false)));

        panel = new TlKnobPanel(this, parts, this);
        panel.setBackgroundColor(PANEL);
        roomContent.addView(panel);
        arrange();
        setContentView(root);
    }

    private static final String SIMPLE = "simple";
    /**
     * The first view (owner's pick 3B, 12-23): the picture, the words, every look as a big picture and three buttons.
     * "Adjust this look" brings the sliders, the look buttons in the words' row brings this back; the room opens as it was
     * left, so someone who likes the sliders open has them open.
     */
    private boolean simple;
    private LinearLayout lightRow;
    private TextView wordsNudge, looksBtn;
    private com.google.android.material.chip.ChipGroup doneRow;

    private TextView big(int words, int tip, int fill, int ink, Runnable tap) {
        TextView t = new TextView(this);
        t.setText(words);
        t.setTextSize(13.5f);
        t.setTextColor(ink);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(dp(15), 0, dp(15), 0);
        t.setMinHeight(dp(42));
        t.setBackground(round(fill));
        com.fadcam.ui.type.Type.display(t, com.fadcam.ui.type.Type.SEMIBOLD);
        t.setContentDescription(getString(words));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(t, getString(tip));
        t.setOnClickListener(v -> tap.run());
        return t;
    }

    /** The first view, or the sliders. What is on the picture stays as it is. */
    private void setSimple(boolean on) {
        if (simple == on || titleMode) return;
        simple = on;
        getSharedPreferences("textlab", MODE_PRIVATE).edit().putBoolean(SIMPLE, on).apply();
        wordsBox.clearFocus();
        androidx.core.view.WindowCompat.getInsetsController(getWindow(), wordsBox).hide(androidx.core.view.WindowInsetsCompat.Type.ime());
        arrange();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(SIMPLE, simple);
    }

    /** "tap to type yours", while the words are the look's own sample. */
    private void showNudge() {
        if (wordsNudge == null) return;
        wordsNudge.setVisibility(simple && look != null && !wordsBox.hasFocus() && !wordsTyped()
                && words.length() <= 12 ? View.VISIBLE : View.GONE);
    }

    private LinearLayout roomContent, roomColumn;
    private FrameLayout stageBox;

    /**
     * TAB-d (12-11): the room used to be pinned upright, so a sideways phone or tablet showed it turned on its side.
     * Upright: the picture (16:9, at most 260 dp tall), the look chips and the word / light / progress rows, then the
     * sliders below. Sideways: those on the left with the picture taking the height left over, the sliders on the
     * right (their own columns when that side is wide). Rearranged in place on a turn (the room handles rotation itself),
     * so nothing open is lost.
     */
    private void arrange() {
        if (roomContent == null || panel == null) return;
        boolean sideways = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        int w = getResources().getDisplayMetrics().widthPixels;
        int each = dp(getResources().getConfiguration().screenWidthDp < 360 ? 36 : 40);
        for (int i = 0; i < bar.getChildCount(); i++) {
            View b = bar.getChildAt(i);
            if (b == nameView) continue;
            b.getLayoutParams().width = each;
            b.requestLayout();
        }
        roomContent.setOrientation(sideways ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        roomColumn.setLayoutParams(sideways
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        stageBox.setLayoutParams(sideways
                ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.min(Math.min(w * 9 / 16, dp(260)), dp(getResources().getConfiguration().screenHeightDp * 0.42f))));
        LinearLayout.LayoutParams below = sideways
                ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        panel.setLayoutParams(below);
        // The looks: a row under the picture, or the grid where the sliders were; the three buttons at the very bottom.
        LinearLayout home = simple ? roomContent : roomColumn;
        if (chips.getParent() != home) {
            if (chips.getParent() != null) ((ViewGroup) chips.getParent()).removeView(chips);
            home.addView(chips, 1);
        }
        chips.setLayoutParams(simple ? new LinearLayout.LayoutParams(below)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int wide = sideways ? w / 2 : w;
        chips.setGrid(simple ? Math.max(2, wide / dp(230)) : 0);
        LinearLayout foot = sideways ? roomColumn : labRoot;
        if (doneRow.getParent() != foot) {
            if (doneRow.getParent() != null) ((ViewGroup) doneRow.getParent()).removeView(doneRow);
            foot.addView(doneRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        doneRow.setVisibility(simple ? View.VISIBLE : View.GONE);
        panel.setVisibility(simple ? View.GONE : View.VISIBLE);
        lightRow.setVisibility(simple ? View.GONE : View.VISIBLE);
        looksBtn.setVisibility(simple || titleMode ? View.GONE : View.VISIBLE);
        progRow.setVisibility(simple || look == null || TlParts.progress(look) == null ? View.GONE : View.VISIBLE);
        showNudge();
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(8), dp(3), dp(8), dp(3));
        return r;
    }

    private static GradientDrawable round(int c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(c);
        g.setCornerRadius(999);
        return g;
    }

    private void label(View v, String s) {
        v.setContentDescription(s);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) v.setTooltipText(s);
    }

    private TextView iconButton(String ligature, String tip, View.OnClickListener click) {
        TextView t = Ui.icon(this, ligature, 22, INK);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        label(t, tip);
        t.setOnClickListener(click);
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        return t;
    }

    private TextView small(String s, int icon) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(DIM);
        t.setTextSize(12);
        t.setPadding(0, 0, dp(8), 0);
        tint(t, icon, DIM);
        return t;
    }

    private TextView pill(String text, String tip, int icon) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12.5f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), 0, dp(12), 0);
        t.setTag(icon);
        label(t, tip);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        lp.setMarginEnd(dp(6));
        t.setLayoutParams(lp);
        paint(t, false);
        return t;
    }

    /** ON = solid cyan, the words and icon cut out; off = a zinc pill. */
    private void paint(TextView t, boolean on) {
        t.setBackground(round(on ? CYAN : CONTROL));
        t.setTextColor(on ? BLACK : INK);
        if (t.getTag() instanceof Integer) tint(t, (Integer) t.getTag(), on ? BLACK : INK);
        t.setSelected(on);
    }

    private void tint(TextView t, int icon, int colour) {
        android.graphics.drawable.Drawable d = getDrawable(icon);
        if (d == null) return;
        d = d.mutate();
        d.setTint(colour);
        d.setBounds(0, 0, dp(16), dp(16));
        t.setCompoundDrawablesRelative(d, null, null, null);
        t.setCompoundDrawablePadding(dp(5));
    }

    // ---- the shelf ----------------------------------------------------------------------------------

    private void loadFolder(@Nullable String openRel) {
        loadFolder(openRel, true);
    }

    /**
     * Read the shelf again. {@code showTheirs}: when the look on screen turns out to have a copy of the person's own
     * (and nothing is changed yet), show their copy; after a save it is already what is on screen.
     */
    void loadFolder(@Nullable String openRel, boolean showTheirs) {
        final String waited = pendingKey;
        JoyFolderHome.io().execute(() -> {
            // a draft names its look by its file, which may have been renamed in the Library since
            final String nowAt = waited == null || !waited.startsWith("folder:") ? waited
                    : "folder:" + cc.joycreator.avatar.file.RenamedFiles.now(this, waited.substring(7));
            List<TextLookShelf.Item> more = TextLookShelf.inFolder(this);
            List<TextLookShelf.Item> builtIn = TextLookShelf.builtIn(this);
            List<TextLookShelf.Item> all = TlLookFiles.merged(builtIn, more);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                String keep = editing != null ? editing.key : null;
                shelf.clear();
                shelf.addAll(all);
                showChips();
                if (pendingKey != null) {
                    // a taken-back draft's look, or a renamed look: edit it on (the screen and its undo steps stay)
                    int i = indexOf(pendingKey.equals(waited) ? nowAt : pendingKey);
                    pendingKey = null;
                    if (i >= 0) {
                        editing = shelf.get(i);
                        chips.choose(i);
                        showName();
                    }
                    return;
                }
                if (openRel != null && !draftTaken) {
                    int i = indexOf("folder:" + openRel);
                    if (i >= 0) {
                        chooseItem(i, true);
                    } else {
                        JoyToast.error(this, R.string.textlab_look_not_opened, Toast.LENGTH_SHORT).show();
                        if (look == null) chooseItem(0, true);   // a room with no look in it would do nothing
                    }
                } else if (keep != null) {
                    // the built-in being shown may have a copy of the person's own: show theirs
                    int i = indexOf(keep);
                    if (i < 0 && editing != null && editing.from == TextLookShelf.From.BUILT_IN) i = indexOfReplacing(editing.look.optString("id"));
                    if (i >= 0) {
                        if (showTheirs && !dirty && !titleMode && !shelf.get(i).key.equals(keep)) {
                            chooseItem(i, false);   // the person's own copy of the look that was showing
                        } else {
                            // the same look, now the person's own copy: keep editing it (and its undo steps)
                            editing = shelf.get(i);
                            chips.choose(i);
                            showName();
                        }
                    }
                }
            });
        });
    }

    private void showChips() {
        List<LookChipRow.Chip> list = new ArrayList<>();
        for (TextLookShelf.Item it : shelf) list.add(new LookChipRow.Chip(it.name).showing(it.look));
        chips.setChips(list);
        int i = editing != null ? indexOf(editing.key) : -1;
        if (i >= 0) chips.choose(i);
    }

    private int indexOf(@Nullable String keyOrId) {
        if (keyOrId == null) return -1;
        for (int i = 0; i < shelf.size(); i++) {
            TextLookShelf.Item it = shelf.get(i);
            if (it.key.equals(keyOrId) || it.look.optString("id").equals(keyOrId) || it.name.equalsIgnoreCase(keyOrId)) return i;
        }
        return -1;
    }

    private int indexOfReplacing(@NonNull String id) {
        for (int i = 0; i < shelf.size(); i++) {
            if (id.equals(shelf.get(i).look.optString(TlLookFiles.REPLACES))) return i;
        }
        return -1;
    }

    /** A chip was tapped: with unsaved changes to the look, ask first. Words alone never ask: they come along to the next look. */
    private void askThenChoose(int i) {
        if (titleMode) {
            wearOnTitle(i);
            return;
        }
        if (!dirty || look != null && look.toString().equals(savedLook) && wordsTyped()) {
            chooseItem(i, !wordsTyped());
            return;
        }
        TlSheet.ask(this, getString(R.string.textlab_ask_save_title), getString(R.string.textlab_ask_save_other, nameOf()),
                getString(R.string.textlab_save), () -> save(() -> chooseItem(i, !wordsTyped())), getString(R.string.textlab_dont_save), () -> chooseItem(i, !wordsTyped()));
        if (editing != null) chips.choose(indexOf(editing.key));
    }

    private boolean wordsTyped() {
        return getIntent().getStringExtra(EXTRA_WORDS) != null || wordsBox.length() > 0 && !words.equals(look != null ? look.optString("sample") : "");
    }

    private void chooseItem(int i, boolean theirWords) {
        if (i < 0 || i >= shelf.size()) return;
        pendingKey = null;
        editing = shelf.get(i);
        chips.choose(i);
        choose(editing.look, theirWords ? editing.look.optString("sample", "TEXT") : null, true);
    }

    /**
     * A look of the shelf picked for a Studio title: one change to the title among the others, with its undo step. What
     * the title wore when the room opened stays the one "Use your changes?" compares with.
     */
    private void wearOnTitle(int i) {
        if (i < 0 || i >= shelf.size()) return;
        if (look == null) {
            chooseItem(i, false);
            return;
        }
        TextLookShelf.Item it = shelf.get(i);
        if (!jbGrouped) undo.before(look.toString(), words, getString(R.string.textlab_undo_look, it.name));
        pendingKey = null;
        editing = it;
        chips.choose(i);
        choose(it.look, null, false);
        settled();
    }

    /** Show a look (a copy: the shelf's stays as it was). */
    private void choose(@NonNull JSONObject l, @Nullable String newWords, boolean fresh) {
        try {
            look = new JSONObject(l.toString());
        } catch (Exception e) {
            return;
        }
        if (newWords != null) words = newWords;
        wordsBox.clearFocus();
        if (!wordsBox.getText().toString().equals(words)) wordsBox.setText(words);
        if (fresh) {
            undo.clear();
            savedLook = look.toString();
            savedWords = words;
        }
        changed();
        stage.show(look, words.isEmpty() ? " " : words);
        showPhoto();
        showInk();
        showMaterial();
        panel.refresh();
        showProgress();
        showName();
        showUndo();
        startTyping();
    }

    private final Runnable heroSnap = () -> {
        if (isFinishing() || titleMode || look == null) return;
        final String name = nameOf(), key = editing != null ? editing.key : "", lookNow = look.toString(),
                wordsNow = words.trim().isEmpty() ? look.optString("sample", "TEXT") : words;
        stage.still(b -> {
            Bitmap small = Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() / 2), Math.max(1, b.getHeight() / 2), true);
            if (small != b) b.recycle();
            TlLobbyHero.save(this, small, name, key, lookNow, wordsNow);
        });
    };

    private void showName() {
        nameView.setText(nameOf() + (dirty ? " •" : ""));
        // the lobby's hero: a still of the look as it is now, once it has settled (any change re-arms it)
        main.removeCallbacks(heroSnap);
        main.postDelayed(heroSnap, 2000);
    }

    @NonNull
    private String nameOf() {
        if (titleMode) return getString(R.string.textlab_title_look, look.optString("name", "look"));
        return editing != null ? editing.name : look != null ? look.optString("name", "New look") : "New look";
    }

    // ---- changes and undo ---------------------------------------------------------------------------

    @NonNull
    @Override
    public JSONObject look() {
        return look;
    }

    /** Joybot's request in progress: its changes share one undo step (TextLabRoom). */
    private boolean jbGrouped;

    void joybotStep(boolean remember, boolean grouped, @Nullable String what) {
        jbGrouped = grouped;
        if (remember && look != null) undo.before(look.toString(), words, what != null ? what : getString(R.string.textlab_undo_joybot), true);
    }

    /**
     * Joybot's call has ended. With the chat over the room the room is already paused, so what Joybot just changed
     * is kept now: Android may end the app before the room is seen again.
     */
    void joybotDone() {
        jbGrouped = false;
        if (away) keepDraft();
    }

    boolean draftWaiting() {
        return draftOffered;
    }

    boolean unsaved() {
        return dirty;
    }

    boolean titleLook() {
        return titleMode;
    }

    /** The look as it was when the change in hand began ({@link #takeBack}). */
    @Nullable private String lookBefore;

    @Override
    public void beginChange(@NonNull String what) {
        lookBefore = look.toString();
        if (!jbGrouped) undo.before(look.toString(), words, what);
        dirty = true;
        if (!away) {   // not every change is followed by settled() (Joybot's words): it is kept all the same
            main.removeCallbacks(draftSoon);
            main.postDelayed(draftSoon, DRAFT_SOON_MS);
        }
        showName();
        showUndo();
    }

    @Override
    public void settled() {
        if (look != null && !jbGrouped) undo.settledAt(look.toString(), words);
        changed();
    }

    /** Whether there is anything to save: the look or words differ from how they were opened or saved. */
    private void changed() {
        dirty = look != null && !(look.toString().equals(savedLook) && words.equals(savedWords));
        main.removeCallbacks(draftSoon);
        if (!away && (dirty || draftWritten != null)) main.postDelayed(draftSoon, DRAFT_SOON_MS);
        showNudge();
        showName();
        showUndo();
    }

    @Override
    public void knob(@NonNull String name, @NonNull Object value) {
        try {
            JSONObject p = look.optJSONObject("p");
            if (p == null) look.put("p", p = new JSONObject());
            p.put(name, value);
        } catch (Exception e) {
            return;
        }
        stage.run(r -> r.setKnob(name, value));
    }

    @Override
    public void takeBack(@NonNull String name, @NonNull Object shown) {
        if (lookBefore == null || lookBefore.equals(look.toString())) return;
        try {
            look = new JSONObject(lookBefore);
        } catch (Exception e) {
            return;
        }
        stage.run(r -> r.setKnob(name, shown));
    }

    @Override
    public void pieces() {
        TlPiecesDialog.show(this, parts, TlParts.features(look), (feature, on) -> {
            beginChange(getString(on ? R.string.textlab_undo_add_piece : R.string.textlab_undo_take_piece));
            try {
                JSONObject next = TlParts.withFeature(look, feature, on);
                look = next;
                stage.show(look, words.isEmpty() ? " " : words);
                panel.refresh();
                showProgress();
            } catch (Exception e) {
                Log.w(TAG, "piece not changed", e);
            }
        });
    }

    private void doUndo() {
        if (look == null) return;
        TlUndo.Step s = undo.undo(look.toString(), words);
        if (s != null) restore(s);
    }

    private void doRedo() {
        if (look == null) return;
        TlUndo.Step s = undo.redo(look.toString(), words);
        if (s != null) restore(s);
    }

    /** Joybot's "undo that": the room's own Undo (or Redo) once; what it took back, or null when there was nothing. */
    @Nullable
    String undoFromJoybot(boolean again, @NonNull com.fadcam.ui.faditor.ai.joybot.his.WhoseStep gate) {
        if (look == null) return null;
        if (!again) undo.settledAt(look.toString(), words);   // a request of his that changed nothing is no step to take back
        TlUndo.Step top = undo.top(again);
        if (top == null || !gate.may(top, top.joybot, top.what)) return null;
        String what = top.what;
        if (again) doRedo();
        else doUndo();
        return what == null ? "" : what;
    }

    private void restore(TlUndo.Step s) {
        try {
            JSONObject l = new JSONObject(s.look);
            if (titleMode) {   // the look of the shelf it wore then (none: the title's own)
                editing = (TextLookShelf.Item) s.worn;
                pendingKey = null;
                chips.choose(editing != null ? indexOf(editing.key) : -1);
                choose(l, s.words, false);
                return;
            }
            // a step from before "Save as" or a rename holds the old name: undo takes back edits, not those
            if (editing != null && editing.from == TextLookShelf.From.MINE) TlLookIdentity.keep(l, editing.look);
            choose(l, s.words, false);
        } catch (Exception e) {
            Log.w(TAG, "undo step not read", e);
        }
    }

    private void showUndo() {
        undoBtn.setAlpha(undo.canUndo() ? 1f : 0.35f);
        redoBtn.setAlpha(undo.canRedo() ? 1f : 0.35f);
        label(undoBtn, undo.canUndo() ? getString(R.string.textlab_undo_what, undo.undoWhat()) : getString(R.string.textlab_undo_none));
        label(redoBtn, undo.canRedo() ? getString(R.string.textlab_redo_what, undo.redoWhat()) : getString(R.string.textlab_redo_none));
    }

    // ---- light and progress -------------------------------------------------------------------------

    private void setLight(String mode) {
        light = mode;
        paint(lightLive, "live".equals(mode));
        paint(lightStill, TitleLook.STILL.equals(mode));
        paint(lightSway, TitleLook.SWAY.equals(mode));
        if ("live".equals(mode)) {
            if (!tilt.available()) {
                JoyToast.warn(this, R.string.textlab_no_tilt, Toast.LENGTH_SHORT).show();
                setLight(TitleLook.STILL);
                return;
            }
            if (away) return;   // (onResume starts it: Joybot's chat may be over the room)
            tilt.start((x, y) -> {
                stage.setTilt(x, y);
                pad.set(x, y);
            });
        } else {
            tilt.stop();
            pad.set(stillX, stillY);
        }
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (isFinishing()) return;
            if (TitleLook.SWAY.equals(light)) {
                double s = (android.os.SystemClock.uptimeMillis() - t0) / 1000.0;
                stage.setTilt(clamp(stillX + 0.4 * Math.sin(1.1 * s)), clamp(stillY + 0.28 * Math.sin(0.8 * s + 1)));
            } else if (TitleLook.STILL.equals(light)) {
                stage.setTilt(stillX, stillY);
            }
            main.postDelayed(this, 33);
        }
    };

    private static double clamp(double v) {
        return Math.max(-1, Math.min(1, v));
    }

    private void showProgress() {
        String[] p = TlParts.progress(look);
        progRow.setVisibility(p == null || simple ? View.GONE : View.VISIBLE);
        if (p == null) return;
        progLabel.setText(progressWords(p[3]));
        progBar.setProgress(0);
        paint(progPlay, true);
    }

    /** The progress bar's name on screen, for {@link TlParts#progress}'s kind. */
    private String progressWords(@NonNull String kind) {
        switch (kind) {
            case "broken": return getString(com.fadcam.R.string.textlab_progress_broken);
            case "grown": return getString(com.fadcam.R.string.textlab_progress_grown);
            case "blown": return getString(com.fadcam.R.string.textlab_progress_blown);
            case "burned": return getString(com.fadcam.R.string.textlab_progress_burned);
            default: return getString(com.fadcam.R.string.textlab_progress);
        }
    }

    /** Hold the look at a moment of its burn / break (shown only: the look's own values are unchanged). */
    void holdProgress(double v) {
        if (look == null) return;
        String[] p = TlParts.progress(look);
        if (p == null) return;
        double gone = TlParts.progressValue(p[1], v);
        stage.run(r -> {
            r.setKnob(p[0], 0.0);
            r.setKnob(p[1], gone);
        });
        paint(progPlay, false);
    }

    void playProgress() {
        if (look == null) return;
        String[] p = TlParts.progress(look);
        if (p == null) return;
        JSONObject k = look.optJSONObject("p");
        double auto = k != null && k.has(p[0]) ? k.optDouble(p[0], 1) : 1, gone = k != null ? k.optDouble(p[1], 0) : 0;
        stage.run(r -> {
            r.setKnob(p[0], auto);
            r.setKnob(p[1], gone);
            r.still(0);
        });
        progBar.setProgress(0);
        paint(progPlay, true);
    }

    // ---- saving -------------------------------------------------------------------------------------

    /** What is being written now (look and words), and the saves asked for meanwhile, in order. */
    @Nullable private String saving;
    private final java.util.ArrayDeque<Runnable> saveNext = new java.util.ArrayDeque<>();

    /** Save over the look being edited (or as a new one); {@code then} runs after a good save. */
    private void save(@Nullable Runnable then) {
        if (look == null) return;
        if (titleMode) {
            useOnTitle();
            return;
        }
        if (editing == null || editing.from == TextLookShelf.From.PACK) {
            saveAs(then);
            return;
        }
        if (saving != null) {
            // A second press while the first is being written would make a second file. It waits, and then writes
            // only what has changed since; the same press again asks for nothing new.
            if (then == null && saving.equals(look + words)) return;
            saveNext.add(() -> {
                if (dirty) save(then);
                else if (then != null) then.run();
            });
            return;
        }
        // LAB-02: what is written is the look as it is NOW, a copy; edits made while it is being written stay unsaved
        final TextLookShelf.Item it = editing;
        final String snap = look.toString(), ws = words;
        final JSONObject l;
        try {
            l = new JSONObject(snap);
        } catch (Exception e) {
            return;
        }
        saving = snap + ws;
        JoyFolderHome.io().execute(() -> {
            TlLookFiles.Done d = TlLookFiles.save(this, it, l, ws);
            runOnUiThread(() -> afterSave(d, then, snap, ws, it));
        });
    }

    private void saveAs(@Nullable Runnable then) {
        TlSheet.name(this, getString(R.string.textlab_save_as_title), (editing != null ? editing.name : "My look") + " 2", getString(R.string.textlab_save), n ->
                saveNew(n, then));
    }

    /** Save the look as it is now as a new look of the person's own (save() copies it at once: LAB-02). */
    private void saveNew(@NonNull String name, @Nullable Runnable then) {
        saveNew(name, then, look.toString(), words, editing);
    }

    private void saveNew(@NonNull String name, @Nullable Runnable then, @NonNull String snap, @NonNull String ws,
                         @Nullable TextLookShelf.Item from) {
        if (saving != null) {
            saveNext.add(() -> saveNew(name, then, snap, ws, editing));
            return;
        }
        final JSONObject l;
        try {
            l = new JSONObject(snap);
        } catch (Exception e) {
            return;
        }
        saving = snap + ws;
        TextLabPreviews.get(this).save(l, ws, name, s -> afterSave(new TlLookFiles.Done(
                s.where != null && s.where.startsWith("Supplies") ? s.where : null,
                s.where == null ? s.problem : null, s.wrote), then, snap, ws, from));
    }

    /**
     * A save ended: {@code wroteLook} / {@code wroteWords} are what went into the file, so only they count as saved.
     * {@code from} is the look that was being edited when it began.
     */
    private void afterSave(TlLookFiles.Done d, @Nullable Runnable then, @NonNull String wroteLook,
                           @NonNull String wroteWords, @Nullable TextLookShelf.Item from) {
        saving = null;
        if (!d.ok()) {
            saveNext.clear();   // they would fail as this did: the person hears once, and the look stays unsaved
            JoyToast.error(this, d.problem, Toast.LENGTH_LONG).show();
            return;
        }
        boolean still = from == null ? editing == null : editing != null && editing.key.equals(from.key);
        if (still) saved(d, then, wroteLook, wroteWords);
        else {
            // another look was opened meanwhile: the file is written, and the room stays with that look
            JoyToast.done(this, R.string.textlab_saved, Toast.LENGTH_SHORT).show();
            if (d.rel != null) loadFolder(null, false);
        }
        while (saving == null && !saveNext.isEmpty()) saveNext.poll().run();
    }

    private void saved(TlLookFiles.Done d, @Nullable Runnable then, @NonNull String wroteLook, @NonNull String wroteWords) {
        if (titleMode) {
            // kept as a look of the person's own too; the title itself still waits for "Use on the title"
            if (d.rel != null) {
                editSaved(d.rel, d.wrote != null ? d.wrote.toString() : wroteLook);
                pendingKey = "folder:" + d.rel;
                loadFolder(null, false);
            }
            JoyToast.done(this, R.string.textlab_saved, Toast.LENGTH_SHORT).show();
            return;
        }
        savedLook = wroteLook;
        savedWords = wroteWords;
        if (d.rel != null && then == null) {
            // the room edits the file just written from this moment: until the shelf has re-read the folder, a
            // second Save after "Save as" would otherwise write over the look it was copied from
            editSaved(d.rel, d.wrote != null ? d.wrote.toString() : wroteLook);
            pendingKey = "folder:" + d.rel;
            followFile();
        }
        changed();
        keepDraft();   // nothing unsaved: this room's draft goes
        JoyToast.done(this, R.string.textlab_saved, Toast.LENGTH_SHORT).show();
        if (d.rel != null) loadFolder(null, false);
        if (then != null) then.run();
    }

    /** The look on screen, and the one counted as saved, take the name and origin of the file now being edited. */
    private void followFile() {
        if (editing == null || editing.from != TextLookShelf.From.MINE || look == null) return;
        try {
            TlLookIdentity.keep(look, editing.look);
            JSONObject s = new JSONObject(savedLook);
            TlLookIdentity.keep(s, editing.look);
            savedLook = s.toString();
        } catch (Exception e) {
            Log.w(TAG, "saved look not followed", e);
        }
    }

    /** The person's own look now at {@code rel} in the folder is the one being edited. */
    private void editSaved(@NonNull String rel, @NonNull String wroteLook) {
        try {
            JSONObject l = new JSONObject(wroteLook);
            String name = l.optString("name", FileKind.baseOf(Placement.nameOf(rel)));
            editing = new TextLookShelf.Item("folder:" + rel, name, "My looks", TextLookShelf.From.MINE, l, rel);
        } catch (Exception e) {
            Log.w(TAG, "saved look not followed", e);
        }
    }

    /** Studio round trip: hand the edited look back to the title. */
    private void useOnTitle() {
        try {
            JSONObject out = new JSONObject(look.toString());
            out.put("sample", words);
            using = true;
            keepDraft(false);   // if the app ends before Studio has saved, they are offered again
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_RESULT_LOOK, out.toString()));
            // a look picked from the shelf in the room is the title's look now (its key lights Studio's Look row)
            if (!TlTitleEdit.deliver(out.toString(), editing != null ? editing.key : null,
                    editing != null ? editing.name : null, titlePlace)) {
                using = false;
                keepDraft(false);
                JoyToast.error(this, R.string.textlab_studio_closed,
                        Toast.LENGTH_LONG).show();
                return;
            }
        } catch (Exception e) {
            return;
        }
        handedBack = true;
        dirty = false;
        finish();
    }

    private void askRename() {
        if (titleMode) return;
        if (editing == null || editing.from != TextLookShelf.From.MINE) {
            JoyToast.selectFirst(this, R.string.textlab_save_first_rename, Toast.LENGTH_SHORT).show();
            return;
        }
        final TextLookShelf.Item it = editing;
        TlSheet.name(this, getString(R.string.textlab_rename_title), it.name, getString(R.string.textlab_rename), n -> JoyFolderHome.io().execute(() -> {
            TlLookFiles.Done d = TlLookFiles.rename(this, it, n);
            runOnUiThread(() -> {
                if (!d.ok()) JoyToast.error(this, d.problem, Toast.LENGTH_LONG).show();
                else if (d.rel != null) renamed(it, d.rel, n);
            });
        }));
    }

    /**
     * LAB-01: a rename changes the look's name and file, nothing else. The screen keeps its unsaved changes and undo
     * steps (it used to open the file afresh, losing both); the next save goes to the new file.
     */
    void renamed(@NonNull TextLookShelf.Item was, @NonNull String rel, @NonNull String typed) {
        String clean = com.fadcam.joyfolder.ReadableNames.sanitize(typed).trim();   // as the file now says
        try {
            JSONObject l = new JSONObject(was.look.toString());
            l.put("name", clean);
            editing = new TextLookShelf.Item("folder:" + rel, FileKind.baseOf(Placement.nameOf(rel)), was.pack,
                    TextLookShelf.From.MINE, l, rel);
            if (look != null && look.has("name")) look.put("name", clean);
            JSONObject s = new JSONObject(savedLook);
            if (s.has("name")) s.put("name", clean);
            savedLook = s.toString();
        } catch (Exception e) {
            Log.w(TAG, "renamed look not followed", e);
        }
        pendingKey = "folder:" + rel;
        changed();
        loadFolder(null, false);
    }

    private void askDelete() {
        if (editing == null || editing.from != TextLookShelf.From.MINE) return;
        final TextLookShelf.Item it = editing;
        TlSheet.ask(this, getString(R.string.textlab_delete_title, it.name), getString(R.string.textlab_delete_body),
                getString(R.string.textlab_delete), () -> JoyFolderHome.io().execute(() -> {
                    TlLookFiles.Done d = TlLookFiles.delete(this, it);
                    runOnUiThread(() -> {
                        if (!d.ok()) JoyToast.error(this, d.problem, Toast.LENGTH_LONG).show();
                        else afterRemoved(it);
                    });
                }), null, null);
    }

    private void askRevert() {
        if (editing == null || !TlLookFiles.isCopyOfBuiltIn(editing)) return;
        final TextLookShelf.Item it = editing;
        TlSheet.ask(this, getString(R.string.textlab_revert_title), getString(R.string.textlab_revert_body, it.name),
                getString(R.string.textlab_revert_go), () -> JoyFolderHome.io().execute(() -> {
                    TlLookFiles.Done d = TlLookFiles.revert(this, it);
                    runOnUiThread(() -> {
                        if (!d.ok()) JoyToast.error(this, d.problem, Toast.LENGTH_LONG).show();
                        else afterRemoved(it);
                    });
                }), null, null);
    }

    void afterRemoved(TextLookShelf.Item it) {
        dirty = false;
        String id = it.look.optString(TlLookFiles.REPLACES);
        editing = null;
        JoyFolderHome.io().execute(() -> {
            List<TextLookShelf.Item> all = TlLookFiles.merged(TextLookShelf.builtIn(this), TextLookShelf.inFolder(this));
            runOnUiThread(() -> {
                shelf.clear();
                shelf.addAll(all);
                showChips();
                int i = indexOf(id.isEmpty() ? null : id);
                chooseItem(i >= 0 ? i : 0, false);
            });
        });
    }

    // ---- more ---------------------------------------------------------------------------------------

    private void more() {
        if (look == null) {
            JoyToast.makeText(this, R.string.textlab_still_opening, Toast.LENGTH_SHORT).show();
            return;
        }
        List<TlSheet.Row> rows = TlSheet.rows();
        rows.add(new TlSheet.Row(getString(R.string.textlab_more_background), getString(R.string.textlab_more_background_tip), false, this::pickStage));
        rows.add(new TlSheet.Row(getString(R.string.textlab_more_font), getString(R.string.textlab_more_font_tip), false, this::pickFont));
        // P043: a script face's joined letters stay joined (each line one piece); shown ticked while on
        JSONObject fo = look.optJSONObject("font");
        boolean welded = fo != null && fo.optBoolean("weld", false);
        rows.add(new TlSheet.Row(getString(R.string.textlab_more_weld), getString(R.string.textlab_more_weld_tip), welded, () -> setWeld(!welded)));
        rows.add(new TlSheet.Row(getString(R.string.textlab_more_picture), getString(R.string.textlab_more_picture_tip),
                false, () -> startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE), PICK_PICTURE)));
        // Save-as is offered in title mode too: when Studio is gone (the app was closed behind
        // the room), "Use on the title" cannot deliver, and this is the only way not to lose the
        // look the person just built (the message tells them to save it as a look).
        rows.add(new TlSheet.Row(getString(R.string.textlab_more_save_as), getString(R.string.textlab_more_save_as_tip), false, () -> saveAs(null)));
        if (!titleMode) {
            // TX-k: the person's drawing as the letters. Not in title mode: a Studio title draws the words.
            if (look.has(TlInk.KEY)) {
                rows.add(new TlSheet.Row(getString(R.string.textlab_more_ink_off), getString(R.string.textlab_more_ink_off_tip), false, this::inkOff));
            } else {
                rows.add(new TlSheet.Row(getString(R.string.textlab_more_ink), getString(R.string.textlab_more_ink_tip), false,
                        () -> startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                                .addCategory(Intent.CATEGORY_OPENABLE), PICK_INK)));
            }
            // P046: the letters wear the material in a photo of a shiny ball. Not in title mode, like the drawing.
            if (look.has(TlMatcap.KEY)) {
                rows.add(new TlSheet.Row(getString(R.string.textlab_more_material_off), getString(R.string.textlab_more_material_off_tip), false, this::materialOff));
            } else {
                rows.add(new TlSheet.Row(getString(R.string.textlab_more_material), getString(R.string.textlab_more_material_tip), false,
                        () -> startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                                .addCategory(Intent.CATEGORY_OPENABLE), PICK_MATERIAL)));
            }
            if (editing != null && editing.from == TextLookShelf.From.MINE) {
                rows.add(new TlSheet.Row(getString(R.string.textlab_more_rename), getString(R.string.textlab_more_rename_tip), false, this::askRename));
                if (TlLookFiles.isCopyOfBuiltIn(editing)) {
                    rows.add(new TlSheet.Row(getString(R.string.textlab_more_revert), getString(R.string.textlab_more_revert_tip), false, this::askRevert));
                }
                rows.add(new TlSheet.Row(getString(R.string.textlab_more_delete), getString(R.string.textlab_more_delete_tip), false, this::askDelete));
            }
        } else {
            rows.add(new TlSheet.Row(getString(R.string.textlab_more_use_on_title), getString(R.string.textlab_more_use_on_title_tip), true, this::useOnTitle));
        }
        TlSheet.menu(this, nameOf(), rows);
    }

    private void pickStage() {
        List<TlSheet.Row> rows = TlSheet.rows();
        int cur = look.optInt("stage", 1);
        for (String[] s : STAGES) {
            boolean on = !s[0].isEmpty() && Integer.parseInt(s[0]) == cur;
            rows.add(new TlSheet.Row(s[1], getString(R.string.textlab_stage_tip, s[1]), on, () -> setStage(s[0])));
        }
        if (photo != null || !look.optString(TlPhoto.KEY, "").isEmpty()) {
            rows.add(new TlSheet.Row(getString(R.string.textlab_stage_picture), getString(R.string.textlab_stage_picture_tip), cur == 11, () -> {
                setStage("11");
                showPhoto();
            }));
        }
        TlSheet.menu(this, getString(R.string.textlab_background), rows);
    }

    void setStage(String v) {
        beginChange(getString(R.string.textlab_background));
        try {
            if (v.isEmpty()) {
                JSONObject orig = editing != null ? editing.look : look;
                look.put("stage", orig.optInt("stage", 1));
            } else {
                look.put("stage", Integer.parseInt(v));
            }
        } catch (Exception e) {
            return;
        }
        final double s = look.optDouble("stage", 1);
        stage.run(r -> r.stage = s);
    }

    /** The font list is being read: its menu opens by itself, so another tap must not open a second one. */
    private boolean fontsComing;

    private void pickFont() {
        if (fontsComing) return;
        JSONObject f = look.optJSONObject("font");
        String fam = f != null ? f.optString("family", "archivo") : "archivo";
        if ("tube".equals(fam)) {
            JoyToast.warn(this, R.string.textlab_tube_no_font, Toast.LENGTH_LONG).show();
            return;
        }
        List<TlSheet.Row> rows = TlSheet.rows();
        for (String[] c : TlFonts.CHOICES) {
            rows.add(new TlSheet.Row(c[1], getString(R.string.textlab_font_tip, c[1]), c[0].equals(fam), () -> setFont(c[0])));
        }
        fontsComing = true;
        JoyFolderHome.io().execute(() -> {
            List<String> own = folderFonts();
            runOnUiThread(() -> {
                fontsComing = false;
                if (isFinishing() || isDestroyed()) return;   // the person has left the room
                for (String rel : own) {
                    String n = FileKind.baseOf(Placement.nameOf(rel));
                    rows.add(new TlSheet.Row(n, getString(R.string.textlab_font_own_tip, n), (TlFonts.FILE + rel).equals(fam), () -> setFont(TlFonts.FILE + rel)));
                }
                rows.add(new TlSheet.Row(getString(R.string.textlab_font_add), getString(R.string.textlab_font_add_tip), false,
                        () -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                                .addCategory(Intent.CATEGORY_OPENABLE), PICK_FONT)));
                TlSheet.menu(this, getString(R.string.textlab_font), rows);
            });
        });
    }

    @NonNull
    List<String> folderFonts() {
        List<String> out = new ArrayList<>();
        try {
            JoyFolder jf = JoyFolderHome.open(this);
            String dir = "Supplies/" + FileKind.FONT.suppliesFolder;
            if (jf != null && jf.fs.stat(dir) != null) {
                for (JoyFs.Entry e : jf.fs.list(dir)) {
                    String n = e.name.toLowerCase(Locale.ROOT);
                    if (!e.dir && (n.endsWith(".ttf") || n.endsWith(".otf"))) out.add(Placement.join(dir, e.name));
                }
            }
            // fonts that came in Joy packs (their "font" socket)
            if (jf != null) {
                for (com.fadcam.joyfolder.PackShelf.Found f : com.fadcam.joyfolder.PackShelf.installed(jf.fs, "font")) {
                    out.add(f.rel);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "fonts not listed", e);
        }
        return out;
    }

    private void setFont(String family) {
        beginChange(getString(R.string.textlab_font));
        try {
            JSONObject f = look.optJSONObject("font");
            if (f == null) look.put("font", f = new JSONObject());
            f.put("family", family);
        } catch (Exception e) {
            return;
        }
        stage.show(look, words.isEmpty() ? " " : words);
    }

    /** P043: join the letters (each line one piece) or part them again; one undo step. */
    void setWeld(boolean on) {
        beginChange(getString(R.string.textlab_more_weld));
        try {
            JSONObject f = look.optJSONObject("font");
            if (f == null) look.put("font", f = new JSONObject());
            if (on) f.put("weld", true);
            else f.remove("weld");
        } catch (Exception e) {
            return;
        }
        changed();
        stage.show(look, words.isEmpty() ? " " : words);
    }

    @Nullable private Bitmap photo;

    @Override
    protected void onActivityResult(int request, int result, @Nullable Intent data) {
        super.onActivityResult(request, result, data);
        roomChat.onActivityResult(request, result, data);
        Uri uri = data != null ? data.getData() : null;
        if (result != RESULT_OK || uri == null) return;
        if (request == PICK_PICTURE) {
            JoyFolderHome.io().execute(() -> {
                Bitmap b = decode(uri);
                // LAB-03: a copy in the folder, its path kept with the look, so a reopened or exported look has it
                String rel = b != null ? TlPhoto.importPicture(this, uri, displayName(uri, "Picture.jpg")) : null;
                runOnUiThread(() -> {
                    if (b == null) {
                        JoyToast.error(this, R.string.textlab_picture_unreadable, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    photo = b;
                    photoRel = rel;
                    stage.run(r -> r.setPhoto(b));
                    setStage("11");
                    try {
                        if (rel != null) look.put(TlPhoto.KEY, rel);
                        else look.remove(TlPhoto.KEY);
                    } catch (Exception ignored) {
                        // the picture still shows in the room
                    }
                    changed();
                });
            });
        } else if (request == PICK_INK) {
            JoyFolderHome.io().execute(() -> {
                Bitmap b = decode(uri);
                boolean marks = false;
                if (b != null) {
                    int w = b.getWidth(), h = b.getHeight();
                    int[] px = new int[w * h];
                    b.getPixels(px, 0, w, 0, 0, w, h);
                    marks = TlInk.fit(TlInk.coverage(px, w, h), w, h, 8, 0) != null;
                }
                String rel = marks ? TlPhoto.importPicture(this, uri, displayName(uri, "Drawing.png")) : null;
                final boolean found = marks;
                runOnUiThread(() -> {
                    if (b == null || !found) {
                        JoyToast.error(this, b == null ? R.string.textlab_picture_unreadable : R.string.textlab_ink_none, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    beginChange(getString(R.string.textlab_ink));
                    try {
                        if (rel != null) look.put(TlInk.KEY, rel);
                        else look.put(TlInk.KEY, "");
                    } catch (Exception ignored) {
                        // it still shows in the room
                    }
                    ink = b;
                    inkRel = rel;
                    stage.run(r -> r.setInk(b));
                    changed();
                });
            });
        } else if (request == PICK_MATERIAL) {
            JoyFolderHome.io().execute(() -> {
                Bitmap b = decode(uri);
                String rel = b != null ? TlPhoto.importPicture(this, uri, displayName(uri, "Material.jpg")) : null;
                runOnUiThread(() -> {
                    if (b == null) {
                        JoyToast.error(this, R.string.textlab_picture_unreadable, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    beginChange(getString(R.string.textlab_material));
                    try {
                        look.put(TlMatcap.KEY, rel != null ? rel : "");
                    } catch (Exception ignored) {
                        // it still shows in the room
                    }
                    material = b;
                    materialRel = rel;
                    stage.run(r -> r.setMaterial(b));
                    changed();
                });
            });
        } else if (request == PICK_FONT) {
            JoyFolderHome.io().execute(() -> {
                String rel = null, why = null;
                try {
                    String name = displayName(uri);
                    String low = name.toLowerCase(Locale.ROOT);
                    if (!low.endsWith(".ttf") && !low.endsWith(".otf")) throw new IllegalArgumentException("not a font");
                    JoyFolder jf = JoyFolderHome.open(this);
                    if (jf == null) throw new IllegalStateException("the Joy Creator folder could not be reached");
                    String dir = jf.prepareDir(Placement.What.SUPPLY, null, null, FileKind.FONT);
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) throw new IllegalStateException("not readable");
                        rel = jf.addFile(dir, name, in, "import");
                    }
                    jf.saveIndex();
                } catch (IllegalArgumentException e) {
                    why = getString(R.string.textlab_font_not_font);
                } catch (Exception e) {
                    Log.w(TAG, "font not added", e);
                    why = getString(R.string.textlab_font_not_added);
                }
                String r = rel, w = why;
                runOnUiThread(() -> {
                    if (r != null) setFont(TlFonts.FILE + r);
                    else JoyToast.error(this, w, Toast.LENGTH_LONG).show();
                });
            });
        }
    }

    @NonNull
    private String displayName(Uri uri) {
        return displayName(uri, "font.ttf");
    }

    @NonNull
    private String displayName(Uri uri, @NonNull String otherwise) {
        try (android.database.Cursor c = getContentResolver().query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (Exception ignored) { }
        String p = uri.getLastPathSegment();
        return p != null ? p : otherwise;
    }

    /**
     * LAB-03: the look's own picture behind the words when it shows one: the one in memory when it is that picture,
     * else read from the folder (a reopened look, an undo back to an earlier picture).
     */
    private void showPhoto() {
        if (look == null || look.optInt("stage", 1) != TlPhoto.STAGE) return;
        final String rel = look.optString(TlPhoto.KEY, "");
        if (photo != null && (rel.isEmpty() || rel.equals(photoRel))) {
            final Bitmap b = photo;
            stage.run(r -> r.setPhoto(b));
            return;
        }
        if (rel.isEmpty()) return;
        JoyFolderHome.io().execute(() -> {
            Bitmap b = TlPhoto.load(this, rel);
            runOnUiThread(() -> {
                if (b == null || isFinishing() || look == null || !rel.equals(look.optString(TlPhoto.KEY, ""))) return;
                photo = b;
                photoRel = rel;
                stage.run(r -> r.setPhoto(b));
            });
        });
    }

    /** TX-k: back to the typed words (the drawing is one undo away). */
    void inkOff() {
        beginChange(getString(R.string.textlab_ink));
        look.remove(TlInk.KEY);
        stage.run(r -> r.setInk(null));
        changed();
    }

    /**
     * TX-k: the look's drawing as the letters when it has one (the one in memory when it is that drawing, else read
     * from the folder: a reopened look, an undo back to it); the words when it has none.
     */
    private void showInk() {
        if (look == null || !look.has(TlInk.KEY)) {
            stage.run(r -> r.setInk(null));
            return;
        }
        final String rel = look.optString(TlInk.KEY, "");
        if (ink != null && (rel.isEmpty() || rel.equals(inkRel))) {
            final Bitmap b = ink;
            stage.run(r -> r.setInk(b));
            return;
        }
        if (rel.isEmpty()) return;
        JoyFolderHome.io().execute(() -> {
            Bitmap b = TlPhoto.load(this, rel);
            runOnUiThread(() -> {
                if (b == null || isFinishing() || look == null || !rel.equals(look.optString(TlInk.KEY, ""))) return;
                ink = b;
                inkRel = rel;
                stage.run(r -> r.setInk(b));
            });
        });
    }

    /** P046: back to the look's own material (the photo is one undo away). */
    void materialOff() {
        beginChange(getString(R.string.textlab_material));
        look.remove(TlMatcap.KEY);
        stage.run(r -> r.setMaterial(null));
        changed();
    }

    /** P046: the look's material photo when it has one (in memory, or read from the folder), else its own sphere. */
    private void showMaterial() {
        if (look == null || !look.has(TlMatcap.KEY)) {
            stage.run(r -> r.setMaterial(null));
            return;
        }
        final String rel = look.optString(TlMatcap.KEY, "");
        if (material != null && (rel.isEmpty() || rel.equals(materialRel))) {
            final Bitmap b = material;
            stage.run(r -> r.setMaterial(b));
            return;
        }
        if (rel.isEmpty()) return;
        JoyFolderHome.io().execute(() -> {
            Bitmap b = TlPhoto.load(this, rel);
            runOnUiThread(() -> {
                if (b == null || isFinishing() || look == null || !rel.equals(look.optString(TlMatcap.KEY, ""))) return;
                material = b;
                materialRel = rel;
                stage.run(r -> r.setMaterial(b));
            });
        });
    }

    @Nullable
    private Bitmap decode(Uri uri) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, o);
            }
            int s = 1;
            while (Math.max(o.outWidth, o.outHeight) / s > 2048) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = s;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                return BitmapFactory.decodeStream(in, null, o2);
            }
        } catch (Exception e) {
            return null;
        }
    }

    // ---- export, leaving ----------------------------------------------------------------------------

    private void askExport() {
        if (look == null) return;
        final boolean[] was = {false};
        LookExportDialog.show(this, look, words.isEmpty() ? look.optString("sample", "TEXT") : words,
                () -> {
                    was[0] = stage.held();
                    stage.setHeld(true);
                },
                () -> stage.setHeld(was[0]));
    }

    @Override
    public void onBackPressed() {
        if (roomChat.back()) return;   // Joybot's chat beside the look closes first
        if (!dirty) {
            super.onBackPressed();
            return;
        }
        if (titleMode) {
            TlSheet.ask(this, getString(R.string.textlab_title_ask_title), getString(R.string.textlab_title_ask_body), getString(R.string.textlab_title_use_them),
                    this::useOnTitle, getString(R.string.textlab_title_dont), () -> {
                        dirty = false;
                        finish();
                    });
            return;
        }
        TlSheet.ask(this, getString(R.string.textlab_ask_save_title), getString(R.string.textlab_ask_save_plain, nameOf()), getString(R.string.textlab_save), () -> save(this::finish),
                getString(R.string.textlab_dont_save), () -> {
                    dirty = false;
                    finish();
                });
    }

    @Override
    protected void onResume() {
        super.onResume();
        away = false;
        roomChat.onResume();
        open = new WeakReference<>(this);
        stage.onResume();
        TlLobbyHero.entered();
        com.fadcam.ui.faditor.ai.joybot.JoybotPulse.lightButton(joy, null, com.fadcam.ui.faditor.ai.joybot.IdeaEngine.Room.TEXTLAB);
        if ("live".equals(light)) setLight("live");
        main.removeCallbacks(ticker);
        main.post(ticker);
    }

    @Override
    protected void onPause() {
        super.onPause();
        roomChat.onPause();
        main.removeCallbacks(ticker);   // LAB-08: no light updates thirty times a second while out of sight
        away = true;
        keepDraft();                    // KNOWN-LAB-01
        stage.onPause();
        tilt.stop();
        TlLobbyHero.leaving(this);   // the lobby's hero gets its moving preview now, not while sliders turn
    }

    @Override
    protected void onStop() {
        super.onStop();
        keepDraft();   // put away from behind Joybot's chat: the room was already paused when he changed things
    }

    @Override
    protected void onDestroy() {
        roomChat.onDestroy();
        super.onDestroy();
        if (titleMode && isFinishing()) TlTitleEdit.cancel();
        main.removeCallbacksAndMessages(null);
        if (open.get() == this) open = new WeakReference<>(null);
    }

    // ---- TAB-1 K7b: Joybot's chat inside the room (a tablet; this room stays upright) ------------------------

    private LinearLayout labRoot;

    /** Beside the chat the room's column makes room for it; a panel below overlaps, as in every room. */
    private final com.fadcam.ui.faditor.ai.RoomChat roomChat = new com.fadcam.ui.faditor.ai.RoomChat(this,
            new com.fadcam.ui.faditor.ai.RoomChat.Room() {
                @Nullable @Override public View workArea() { return labRoot; }
            });

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        roomChat.onTouch(ev);   // any tap ends Joybot's hands-free listening
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        arrange();
        roomChat.onConfigurationChanged(c);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        roomChat.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    // ---- for Joybot (TextLabRoom) -------------------------------------------------------------------

    /** The looks on the shelf, by name. */
    @NonNull
    List<String> lookNames() {
        List<String> out = new ArrayList<>();
        for (TextLookShelf.Item it : shelf) out.add(it.name);
        return out;
    }

    @NonNull
    String lookName() {
        return nameOf();
    }

    /** FX1-c: these words in this look as a title in a Studio project, at its playhead; Joybot asks which project. */
    private void sendToStudio() {
        if (look == null || joy == null) return;
        String key = editing != null ? editing.key : "textlab:" + nameOf();
        com.fadcam.ui.faditor.roomsend.RoomSend.textlab(this, joy, TitleLook.of(key, nameOf(), look.toString()), words);
    }

    @NonNull
    String words() {
        return words;
    }

    @Nullable
    TextLookShelf.Item editing() {
        return editing;
    }

    /** "live", "still 0.3 -0.2" or "sway …": the light as it is (Joybot reads it, and puts it back). */
    @NonNull
    String light() {
        return light + " " + stillX + " " + stillY;
    }

    void light(@NonNull String mode, float x, float y) {
        stillX = (float) clamp(x);
        stillY = (float) clamp(y);
        setLight(mode);
    }

    /** The picture waits while a film is made of it; true when it was waiting already. */
    boolean hold(boolean on) {
        boolean was = stage.held();
        stage.setHeld(on);
        return was;
    }

    boolean hasLook(@NonNull String name) {
        return findByName(name) >= 0;
    }

    void chooseByName(@NonNull String name) {
        if (titleMode) wearOnTitle(findByName(name));
        else chooseItem(findByName(name), false);
    }

    private int findByName(@NonNull String name) {
        int i = indexOf(name);
        if (i >= 0) return i;
        for (int k = 0; k < shelf.size(); k++) {
            if (shelf.get(k).name.toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT))) return k;
        }
        return -1;
    }

    void setWordsFromJoybot(@NonNull String w) {
        beginChange(getString(R.string.textlab_words));
        if (look.has(TlInk.KEY)) {   // a drawing stands in for the letters: without this the new words never showed
            look.remove(TlInk.KEY);
            stage.run(r -> r.setInk(null));
        }
        words = w;
        wordsBox.setText(w);
        stage.run(r -> r.setText(w.isEmpty() ? " " : w));
    }

    /** Joybot turns a slider by its name or its label; returns its label, or null. */
    @Nullable
    String setKnobFromJoybot(@NonNull String knob, @NonNull Object value) {
        TlParts.Knob k = parts.knobs.get(knob);
        if (k == null) {
            for (TlParts.Knob c : parts.knobs.values()) if (c.label.equalsIgnoreCase(knob)) { k = c; break; }
        }
        if (k == null) return null;
        Object v = value;
        if (!k.colour) {
            double d;
            try {
                d = value instanceof Number ? ((Number) value).doubleValue() : Double.parseDouble(String.valueOf(value));
            } catch (NumberFormatException e) {
                return null;
            }
            v = Math.max(k.min, Math.min(k.max, d));
        }
        beginChange(k.label);
        knob(k.name, v);
        panel.refresh();
        return k.label;
    }

    /** Joybot adds or takes away a piece by its name ("Fire", "Rust", "Burn"). */
    @Nullable
    String setPieceFromJoybot(@NonNull String piece, boolean on) {
        for (TlParts.Piece p : parts.pieces) {
            if (p.slot.equalsIgnoreCase(piece) || p.feature.equalsIgnoreCase(piece)) {
                beginChange(getString(on ? R.string.textlab_undo_add_piece : R.string.textlab_undo_take_piece));
                try {
                    look = TlParts.withFeature(look, p.feature, on);
                } catch (Exception e) {
                    return null;
                }
                stage.show(look, words.isEmpty() ? " " : words);
                panel.refresh();
                showProgress();
                return p.slot;
            }
        }
        return null;
    }

    /** The sliders of one group, "label = value" (for Joybot to read). */
    @NonNull
    String describe() {
        StringBuilder b = new StringBuilder();
        b.append("Look: ").append(nameOf()).append("; words: ").append(words).append("; pieces: ");
        b.append(TlParts.features(look)).append("; slider groups: ").append(parts.slotsFor(look)).append('.');
        JSONObject p = look.optJSONObject("p");
        if (p != null) {
            b.append(" Changed sliders: ");
            int n = 0;
            for (java.util.Iterator<String> it = p.keys(); it.hasNext() && n < 40; n++) {
                String k = it.next();
                TlParts.Knob kn = parts.knobs.get(k);
                b.append(kn != null ? kn.label + " (" + k + ")" : k).append(" = ").append(p.opt(k)).append("; ");
            }
        }
        return b.toString();
    }

    @NonNull
    TlParts parts() {
        return parts;
    }

    @NonNull
    String saveFromJoybot(@Nullable String asNew) {
        if (titleMode) {
            useOnTitle();
            return "Put the look on the title and went back to Studio.";
        }
        if (asNew != null && !asNew.trim().isEmpty()) {
            saveNew(asNew.trim(), null);
            return "Saving it as a new look, “" + asNew.trim() + "”, in Supplies › Looks.";
        }
        if (editing == null || editing.from == TextLookShelf.From.PACK) {
            String n = (editing != null ? editing.name : look.optString("name", "My look")) + " (mine)";
            return saveFromJoybot(n);
        }
        save(null);
        return editing.from == TextLookShelf.From.BUILT_IN
                ? "Saved as your own copy of " + editing.name + " (it takes the built-in's place; “Back to the original” undoes that)."
                : "Saved " + editing.name + ".";
    }

    /** Joybot picks a font by name ("Bebas", "Cinzel"…). */
    @NonNull
    String setFontFromJoybot(@NonNull String name, @NonNull List<String> own) {
        for (String rel : own) {   // the person's own font, and those of their packs
            String n = FileKind.baseOf(Placement.nameOf(rel));
            if (!n.equalsIgnoreCase(name.trim())) continue;
            JSONObject f = look.optJSONObject("font");
            if (f != null && "tube".equals(f.optString("family"))) return "This look's letters are glass tubes: it has no font.";
            setFont(TlFonts.FILE + rel);
            return "Font: " + n;
        }
        for (String[] c : TlFonts.CHOICES) {
            if (c[0].equalsIgnoreCase(name.trim()) || c[1].toLowerCase(Locale.ROOT).startsWith(name.trim().toLowerCase(Locale.ROOT))) {
                JSONObject f = look.optJSONObject("font");
                if (f != null && "tube".equals(f.optString("family"))) return "This look's letters are glass tubes: it has no font.";
                setFont(c[0]);
                return "Font: " + c[1];
            }
        }
        StringBuilder all = new StringBuilder();
        for (String[] c : TlFonts.CHOICES) all.append(c[1]).append(", ");
        for (String rel : own) all.append(FileKind.baseOf(Placement.nameOf(rel))).append(", ");
        return "No font called " + name + ". Fonts: " + all.substring(0, all.length() - 2) + ".";
    }

    /** Joybot picks what is behind the words by name ("smoke", "brick wall", "clear"…). */
    @NonNull
    String setStageFromJoybot(@NonNull String name) {
        for (String[] st : STAGES) {
            if (!st[0].isEmpty() && st[1].toLowerCase(Locale.ROOT).contains(name.trim().toLowerCase(Locale.ROOT))) {
                setStage(st[0]);
                return "Background: " + st[1];
            }
        }
        return "No background called " + name + ". Backgrounds: clear, black, dark stage, smoke, brick wall, far lights, dusk grid, sea and sky, night window, paper, cloth.";
    }
}
