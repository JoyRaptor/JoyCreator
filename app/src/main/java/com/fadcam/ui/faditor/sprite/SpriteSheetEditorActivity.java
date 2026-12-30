package com.fadcam.ui.faditor.sprite;


import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;

import com.fadcam.ui.faditor.Studio;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.UUID;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * S2 — full-screen sprite-sheet SETUP EDITOR (PLAN_SPRITE_ANIMATION): slice a
 * source image into a named grid of cells. Cols/rows/margins/spacing steppers,
 * tap-a-cell → name + enabled, drag-pivot mode, fps, live cell-cycle preview.
 * Write-back via the established cross-activity pattern: load project →
 * mutate → {@link ProjectStorage#save} → {@link AIChatState#signalModified} →
 * the editor reloads on resume (ChatAssistantActivity precedent).
 *
 * <p>S2b (deferred, documented in the plan): auto-detect grid (gutter scan),
 * onion skin, bg color-key UI (engine support already ships), sw600dp
 * two-pane, sidecar export button.</p>
 */
public class SpriteSheetEditorActivity extends AppCompatActivity {

    public static final String EXTRA_PROJECT_ID = "sprite_editor_project_id";
    /** A new sheet in a new project of its own (the lobby's New): no project id needed, and nothing is on disk until a picture is in. */
    public static final String EXTRA_NEW_PROJECT = "sprite_editor_new_project";
    /** Absent/null = create a NEW sheet (image picker opens immediately). */
    public static final String EXTRA_SHEET_ID = "sprite_editor_sheet_id";
    /** S7: open the image picker immediately to REPLACE an existing sheet's
     *  image (dead URI relink) — grid/cells/pivot survive untouched. */
    public static final String EXTRA_RELINK = "sprite_editor_relink";
    /** The new sheet's picture is this one, carried in the app's assets: the lobby's "Try this one" (12-23). */
    public static final String EXTRA_EXAMPLE = "sprite_editor_example";

    private ProjectStorage storage;
    private FaditorProject project;
    private SpriteSheet sheet;
    @Nullable private SpriteSheetRenderer renderer;
    private boolean isNewSheet = false;

    private SpriteGridEditorView gridView;
    /** FX-1: Joybot is carrying a sheet in from another room, and the show finishes over this screen. Null: nothing arriving. */
    @Nullable private cc.joycreator.handoff.HandoffArrival handoffArrival;
    @Nullable private View joybotButton;
    private EditText nameField;
    private LinearLayout cellPanel;
    private TextView cellTitle;
    private EditText cellNameField;
    private com.google.android.material.checkbox.MaterialCheckBox cellEnabled;
    private boolean onionMode = false;
    /** How many frames ghost behind and ahead. 0 turns that side off. */
    private int onionPast = 1;
    private int onionFuture = 1;
    /** Ghost colours. Past is a state colour by default, but the artist gets to say. */
    private int onionPastColour = SpriteTheme.LIVE;
    private int onionFutureColour = SpriteTheme.SELECTED;
    /**
     * Draw this frame against the previous one as a difference, instead of as ghosts.
     *
     * <p>Onion skin answers "how far did it move"; this answers "did ANYTHING move", which is
     * the question when you suspect a generated sheet has quietly repeated a drawing
     * (SPEC_20260910_SPRITELAB_MODEL §5).</p>
     */
    boolean diffMode;

    /** How loud the nearest ghost is. Distant ones fall off from here. */
    private float onionStrength = 0.40f;
    /** Which of {@link #BG_NAMES} the preview sits on. */
    int previewBg = 0;
    private TextView onionToggle;
    /** P058: pin the current frame as the onion-skin anchor. */
    private TextView pinToggle;
    private TextView pastPill;
    private TextView futurePill;
    private BgSwatch bgSwatch;
    private TextView keyBtn;
    private TextView playBtn;
    private CellCyclePreview preview;
    private NumPill fpsPill;
    /** The Lab's own playback mode. It is what a saved clip inherits. */
    private String labWrap = "loop";
    private final java.util.Map<String, TextView> wrapBtns = new java.util.LinkedHashMap<>();
    /** The subtitle of the slice group, so a dragged number can update it in place. */
    private TextView sliceSub;
    private final float density() { return getResources().getDisplayMetrics().density; }

    private final ActivityResultLauncher<String[]> imagePicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                picking = false;
                if (uri == null) {
                    // New-sheet flow has nothing to edit without an image; a
                    // cancelled RELINK just stays in the editor (S7).
                    if (isNewSheet && sheet.getSheetUri().isEmpty()) finish();
                    return;
                }
                importSheetImage(uri);
            });

    /** The project was made here for this sheet: it takes the picture's name too. */
    private boolean ownProject;

    /** What a rebuilt screen (split screen, a phone that closed the app) needs to come back to the same sheet. */
    private static final String STATE_SHEET_ID = "sprite_editor_state_sheet";
    private static final String STATE_PICKING = "sprite_editor_state_picking";
    private static final String STATE_PROJECT_ID = "sprite_editor_state_project";
    /** True while the picture picker is over this screen: its answer comes to the rebuilt screen, so it is not opened twice. */
    private boolean picking;

    private void pickPicture(@NonNull String... types) {
        picking = true;
        if (launched(imagePicker, isNewSheet && sheet.getSheetUri().isEmpty(), types)) return;
        picking = false;
        // As a pick that was given up: a new sheet has nothing to work on, a relink stays in the room.
        if (isNewSheet && sheet.getSheetUri().isEmpty()) finish();
    }

    /**
     * Asks the phone for a file. A phone whose Files app is switched off has nothing that answers, and Android throws
     * instead: the room used to stop there (a new sheet asks as it opens, so from the lobby and from the room's icon
     * it stopped at once). Now it says so in words.
     *
     * @param closing the room closes after this: the words then go to the phone's own toast, which outlives the room
     * @return false when nothing on this phone picks files
     */
    private boolean launched(@NonNull ActivityResultLauncher<String[]> picker, boolean closing, @NonNull String... types) {
        try {
            picker.launch(types);
            return true;
        } catch (android.content.ActivityNotFoundException e) {
            com.fadcam.FLog.w("SpriteLab", "nothing on this phone picks " + java.util.Arrays.toString(types));
            JoyToast.makeText(closing ? getApplicationContext() : this, R.string.studio_no_file_picker, Toast.LENGTH_LONG).show();
            return false;
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        // A new sheet has no id in the intent that opened this screen; without it a rebuilt screen started another one.
        if (project != null && sheet != null && project.spriteSheetById(sheet.getId()) != null) {
            out.putString(STATE_SHEET_ID, sheet.getId());
            out.putString(STATE_PROJECT_ID, project.getId());
        }
        out.putBoolean(STATE_PICKING, picking);
    }

    private final ActivityResultLauncher<String[]> sidecarImportLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                importSidecar(uri);
            });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        storage = new ProjectStorage(this);
        String projectId = getIntent().getStringExtra(EXTRA_PROJECT_ID);
        boolean own = projectId == null && getIntent().getBooleanExtra(EXTRA_NEW_PROJECT, false);
        if (own && savedInstanceState != null) projectId = savedInstanceState.getString(STATE_PROJECT_ID);
        project = projectId != null ? storage.load(projectId) : null;
        if (project == null && own) {
            project = com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder.newProject(this,
                    getString(R.string.sprite_editor_default_name));
            ownProject = true;
        }
        if (project == null) {
            JoyToast.error(this, R.string.sprite_editor_no_project, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        String sheetId = getIntent().getStringExtra(EXTRA_SHEET_ID);
        if (savedInstanceState != null) {
            sheetId = savedInstanceState.getString(STATE_SHEET_ID, sheetId);
            picking = savedInstanceState.getBoolean(STATE_PICKING);
        }
        sheet = project.spriteSheetById(sheetId);
        // Sheet must exist BEFORE buildUi(): the steppers' initial sync reads
        // sheet geometry (device-caught NPE on the new-sheet flow).
        if (sheet == null) {
            isNewSheet = true;
            sheet = SpriteSheet.create(getString(R.string.sprite_editor_default_name), "");
        }
        buildUi();
        nameField.setText(sheet.getName());
        if (isNewSheet) {
            Uri example = savedInstanceState == null ? example(getIntent().getStringExtra(EXTRA_EXAMPLE)) : null;
            if (example != null) importSheetImage(example);
            else if (!picking) pickPicture("image/*", "video/*");
        } else if (savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_RELINK, false)) {
            // S7 relink: same import path as a new sheet — copy into the bundle,
            // point sheetUri at it, re-decode. Slicing metadata is untouched.
            reloadRenderer(); // show whatever loads (or MISSING) behind the picker
            readDraftRoll();
            pickPicture("image/*");
        } else {
            reloadRenderer();
            readDraftRoll();
            readUndoHistory();
        }
    }

    /** The example copied out to a file of its own name, or null when there is none: the picture is then asked for, as always. */
    @Nullable
    private Uri example(@Nullable String asset) {
        if (asset == null) return null;
        File f = new File(getCacheDir(), new File(asset).getName());
        try (InputStream in = getAssets().open(asset); FileOutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return Uri.fromFile(f);
        } catch (java.io.IOException e) {
            com.fadcam.FLog.w("SpriteLab", "no example " + asset + ": " + e);
            return null;
        }
    }

    // ── P061: undo history saved beside the project ──────────────────────

    /** Where this sheet's saved undo history lives: inside the project's own folder, one small file per sheet. */
    @NonNull
    private File undoFile() {
        return new File(new File(storage.projectDir(project.getId()), "undo"), sheet.getId() + ".sprite-undo");
    }

    /** Write the history with every save, so closing the project (or being killed) keeps it. No steps: no file. */
    private void writeUndoHistory() {
        try {
            File f = undoFile();
            if (undoStack.isEmpty() && redoStack.isEmpty()) { if (f.exists()) f.delete(); return; }
            File dir = f.getParentFile();
            if (dir != null && !dir.exists() && !dir.mkdirs()) return;
            String text = UndoStore.encode(UndoStore.headOf(snapshot()),
                    new java.util.ArrayList<>(undoStack), new java.util.ArrayList<>(redoStack));
            File tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) tmp.delete(); }
        } catch (java.io.IOException | RuntimeException e) {
            com.fadcam.FLog.i("SpriteLab", "undo history not saved: " + e);   // undo then lasts the session only
        }
    }

    /** Take the saved history back, but only when it ends at the sheet that was just opened. */
    private void readUndoHistory() {
        try {
            File f = undoFile();
            if (!f.isFile() || f.length() > 3L * UndoStore.MAX_CHARS) return;
            byte[] raw = new byte[(int) f.length()];
            try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f))) {
                in.readFully(raw);
            }
            UndoStore.Loaded l = UndoStore.decode(new String(raw, java.nio.charset.StandardCharsets.UTF_8),
                    UndoStore.headOf(snapshot()));
            if (l == null) return;
            undoStack.clear();
            redoStack.clear();
            undoStack.addAll(l.undo);
            redoStack.addAll(l.redo);
            syncUndo();
        } catch (java.io.IOException | RuntimeException e) {
            com.fadcam.FLog.i("SpriteLab", "undo history not read: " + e);
        }
    }

    // ── the roll being built, kept beside the undo history ───────────────

    /** The draft as last written or read, so an unchanged roll is not written again. */
    @Nullable private String draftOnDisk;

    @NonNull
    private File draftRollFile() {
        return new File(undoFile().getParentFile(), sheet.getId() + ".sprite-roll");
    }

    /** The roll changed and nothing else did: keep it, with the undo steps that led to it. */
    private void keepRoll() {
        String was = draftOnDisk;
        writeDraftRoll();
        if (!labDirty && !java.util.Objects.equals(was, draftOnDisk)) writeUndoHistory();
    }

    /** Keep the roll being built (it is not part of the project until Save clip). Nothing built: no file. */
    private void writeDraftRoll() {
        if (benchBody != null) benchBody.removeCallbacks(saveDraft);
        if (project == null || sheet == null || project.spriteSheetById(sheet.getId()) == null) return;
        String text = DraftRoll.encode(labSeq, labCur, labWrap, rollName);
        if (java.util.Objects.equals(text, draftOnDisk)) return;
        try {
            File f = draftRollFile();
            if (text == null) {
                f.delete();
            } else {
                File dir = f.getParentFile();
                if (dir != null && !dir.exists() && !dir.mkdirs()) return;
                File tmp = new File(f.getPath() + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                if (!tmp.renameTo(f)) { f.delete(); if (!tmp.renameTo(f)) { tmp.delete(); return; } }
            }
            draftOnDisk = text;
        } catch (java.io.IOException | RuntimeException e) {
            com.fadcam.FLog.i("SpriteLab", "draft roll not saved: " + e);
        }
    }

    private final Runnable saveDraft = this::keepRoll;

    private void scheduleDraftSave() {
        if (benchBody == null) return;
        benchBody.removeCallbacks(saveDraft);
        benchBody.postDelayed(saveDraft, 1500);
    }

    /** Put the roll that was being built back in the strip, without the cells this sheet no longer has. */
    private void readDraftRoll() {
        try {
            File f = draftRollFile();
            if (!f.isFile() || f.length() > DraftRoll.MAX_BYTES) return;
            byte[] raw = new byte[(int) f.length()];
            try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f))) {
                in.readFully(raw);
            }
            draftOnDisk = new String(raw, java.nio.charset.StandardCharsets.UTF_8);
            DraftRoll d = DraftRoll.decode(draftOnDisk, sheet.cellCount());
            if (d == null) return;
            labSeq.clear();
            labSeq.addAll(d.frames);
            labCur = d.current;
            labWrap = d.wrap;
            rollName = d.name;
            syncWrap();
            rebuildFilm();
            focusRoll(labCur, false);
            showSection(labSection);
            settled = snapshot();   // the first Undo goes back to this roll, not to an empty one
        } catch (java.io.IOException | RuntimeException e) {
            com.fadcam.FLog.i("SpriteLab", "draft roll not read: " + e);
        }
    }

    /** A new sheet's picture has just arrived. */
    private void importLanded() {
        boolean arrival = isNewSheet;
        // That is the sheet's first state, not an undo step, so the next edit must step back to THIS: the state from
        // before the picture was still held, and the first Undo took the picture away.
        takeName();
        if (benchBody != null) benchBody.removeCallbacks(settle);
        settled = snapshot();
        burstAt = 0;
        if (arrival) { undoStack.clear(); redoStack.clear(); syncUndo(); }
        markDirtyQuiet();
    }

    /**
     * A new sheet whose grid is known (a GIF, a video, a sheet that names it or that Detect could read) lands moving, in Play:
     * Slice comes first only while the cells may be wrong. Its clip is the roll; a sheet with none plays every cell with ink.
     */
    private void moveOnArrival() {
        if (renderer == null || !labSeq.isEmpty() || sheet.cellCount() < 2) return;
        if (!sheet.getPresets().isEmpty()) {
            SpriteSheet.Preset p = sheet.getPresets().get(0);
            for (int i = 0; i < p.frames.size(); i++)
                labSeq.add(new int[]{p.frames.get(i), SequenceTiming.weightAt(p.weights, i)});
            if (p.type != null) labWrap = p.type;
        } else {
            android.graphics.Bitmap bmp = renderer.getBitmap();
            for (int i = 0; i < sheet.cellCount(); i++) if (inkBox(bmp, i) != null) labSeq.add(new int[]{i, 1});
        }
        if (labSeq.isEmpty()) return;
        syncWrap();
        rebuildFilm();
        showSection("play");
        focusRoll(0, false);
        if (!preview.isPlaying()) togglePlay();
    }

    /** Copy the picked image into the project bundle (assets/ convention) and load it. */
    private void importSheetImage(@NonNull Uri src) {
        // P059: a video clip picked for a new sheet becomes a sheet of its frames (VideoSheetBuilder).
        if (isNewSheet && isVideo(src)) { importVideo(src); return; }
        boolean first = sheet.getSheetUri().isEmpty() && !sheet.isSequence();
        File dest = null;
        try {
            File assetsDir = new File(storage.projectDir(project.getId()), "assets");
            if (!assetsDir.exists()) assetsDir.mkdirs();
            dest = new File(assetsDir, "sheet-" + UUID.randomUUID() + ".png");
            byte[] raw;
            try (InputStream in = getContentResolver().openInputStream(src)) {
                java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) all.write(buf, 0, n);
                raw = all.toByteArray();
            }
            // A NEW sheet from an animated GIF (job 23 gives job 15's engine its door): every frame on the sheet,
            // the GIF's timing as its clip. A still GIF, a relink or any other picture is copied as it is.
            com.fadcam.ui.faditor.gif.GifSheet gif = isNewSheet && com.fadcam.ui.faditor.gif.GifSheet.looksLikeGif(raw)
                    ? gifSheet(raw) : null;
            if (gif != null) {
                android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(gif.argb, gif.width, gif.height,
                        android.graphics.Bitmap.Config.ARGB_8888);
                try {
                    if (!SheetPng.write(b, dest)) throw new java.io.IOException("the sheet picture could not be written");
                } finally {
                    b.recycle();
                }
            } else if (com.fadcam.ui.faditor.util.ArtReader.turned(raw)) {      // a photographed drawing: kept the right way up
                android.graphics.Bitmap b = com.fadcam.ui.faditor.util.ArtReader.read(raw, 4096);
                if (b == null || !SheetPng.write(b, dest)) throw new java.io.IOException("the turned picture could not be written");
                b.recycle();
            } else {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
                if (o.outWidth <= 0) throw new java.io.IOException("no picture");      // (it became a sheet of nothing)
                try (FileOutputStream out = new FileOutputStream(dest)) {
                    out.write(raw);
                }
            }
            sheet.setSheetUri(Uri.fromFile(dest).toString());
            if (gif != null) {
                sheet.setGrid(gif.cols, gif.rows);
                sheet.setFps(gif.fps);
                SpriteSheet.Preset clip = new SpriteSheet.Preset(UUID.randomUUID().toString(), "GIF");
                clip.type = gif.clipType;
                for (int i = 0; i < gif.weights.size(); i++) clip.frames.add(i);
                clip.weights.addAll(gif.weights);
                sheet.getPresets().add(clip);
            }
            boolean cut = gif != null || (isNewSheet && applyGridFromName(src));
            if (isNewSheet) nameFromFile(src);
            reloadRenderer();
            if (isNewSheet && !cut && detectGrid()) {
                cut = true;
                gridChanged();
            }
            if (isNewSheet && cut) moveOnArrival();
            // A new or relinked picture is a change on disk: Home must save it. A relink on an
            // existing sheet is also its own undo step; before 11-24 it rode on the next edit's.
            if (first) importLanded(); else markDirty();
        } catch (Exception | OutOfMemoryError e) {
            // A picture that did not arrive whole is not left behind (never the one the sheet already shows).
            if (dest != null && !sheet.getSheetUri().equals(Uri.fromFile(dest).toString())) dest.delete();
            JoyToast.error(this, R.string.sprite_editor_import_failed, Toast.LENGTH_LONG).show();
            if (isNewSheet && sheet.getSheetUri().isEmpty()) finish();
        }
    }

    private boolean isVideo(@NonNull Uri src) {
        String t = getContentResolver().getType(src);
        return t != null && t.startsWith("video/");
    }

    /** P059: ask how many frames, make the sheet off the UI thread, then fill the sheet like a GIF import does. */
    private void importVideo(@NonNull Uri src) {
        VideoSheetDialog.show(this, (frames, key) -> {
            // Held behind a working card: the sheet has no picture yet, and Save read that as "picker cancelled" and
            // closed the room, throwing the video away.
            videoBusy = busyDialog(getString(R.string.sprite_video_working));
            videoBusy.show();
            File assetsDir = new File(storage.projectDir(project.getId()), "assets");
            Context app = getApplicationContext();
            new Thread(() -> {
                VideoSheetBuilder.Result r = VideoSheetBuilder.build(app, src, frames, key, assetsDir);
                runOnUiThread(() -> finishVideoImport(src, r, key));
            }, "video-sheet").start();
        }, () -> { if (sheet.getSheetUri().isEmpty()) finish(); });
    }

    /** The working card over the room while a video becomes a sheet. */
    @Nullable private android.app.Dialog videoBusy;

    private void endVideoBusy() {
        if (videoBusy == null) return;
        try { videoBusy.dismiss(); } catch (RuntimeException ignored) { }
        videoBusy = null;
    }

    private void finishVideoImport(@NonNull Uri src, @androidx.annotation.Nullable VideoSheetBuilder.Result r, boolean keyAsked) {
        // A new sheet starts here: its import is its first state, so there is no undo step to record (markDirtyQuiet, as the GIF import does).
        endVideoBusy();
        if (isFinishing() || isDestroyed()) {
            if (r != null) r.png.delete();   // nobody is left to use it
            return;
        }
        if (r == null) {
            JoyToast.error(this, R.string.sprite_video_failed, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        sheet.setSheetUri(Uri.fromFile(r.png).toString());
        sheet.setGrid(r.cols, r.rows);
        sheet.setFps(r.fps);
        SpriteSheet.Preset clip = new SpriteSheet.Preset(UUID.randomUUID().toString(), getString(R.string.sprite_video_clip_name));
        clip.type = "loop";
        for (int i = 0; i < r.frames; i++) clip.frames.add(i);
        clip.weights.addAll(SequenceTiming.fit(null, r.frames));
        sheet.getPresets().add(clip);
        if (r.keyRgb != 0) sheet.setBgKey(Studio.GROUND | (r.keyRgb & 0x00FFFFFF), 0.08f);
        else if (keyAsked) JoyToast.selectFirst(this, R.string.sprite_video_keyed_none, Toast.LENGTH_LONG).show();
        nameFromFile(src);
        reloadRenderer();
        syncKeyChip();
        moveOnArrival();
        importLanded();
    }

    /** The GIF laid out as a sheet, or null (a still GIF, unreadable, or too big for one sheet: it says so). */
    @androidx.annotation.Nullable
    private com.fadcam.ui.faditor.gif.GifSheet gifSheet(byte[] raw) {
        try {
            com.fadcam.ui.faditor.gif.GifData g = com.fadcam.ui.faditor.gif.GifDecoder.decode(raw);
            com.fadcam.ui.faditor.gif.GifSheet out = com.fadcam.ui.faditor.gif.GifSheet.of(g);
            if (out == null && g != null && g.isAnimated())
                JoyToast.selectFirst(this, R.string.sprite_gif_too_big, Toast.LENGTH_LONG).show();
            return out;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    /**
     * A sheet named {@code <Name>.<C>x<R>.sprite.png} says its own grid (the Library and TextLab write
     * them that way). The picker route ignored the name and left the default 3 x 3, so a 2 x 2 sheet
     * opened wrongly sliced (device check F13). Only a NEW sheet: a relink keeps the slicing it has.
     */
    private boolean applyGridFromName(@NonNull Uri src) {
        com.fadcam.joyfolder.SheetName hint = com.fadcam.joyfolder.SheetName.parse(fileName(src));
        if (hint == null) return false;
        sheet.setGrid(hint.cols, hint.rows);
        takeDefaultName(hint.base);
        return true;
    }

    /** A new sheet still called "Sprite" takes its picture's name ("hopper.png" is hopper), and so does a project made for it. */
    private void nameFromFile(@NonNull Uri src) {
        String n = fileName(src);
        if (n == null) return;
        int dot = n.lastIndexOf('.');
        takeDefaultName((dot > 0 ? n.substring(0, dot) : n).trim());
        takeName();
        if (ownProject) project.setName(sheet.getName());
    }

    private void takeDefaultName(@NonNull String name) {
        if (!name.isEmpty() && nameField != null && nameField.getText().toString().trim().equals(
                getString(R.string.sprite_editor_default_name))) nameField.setText(name);
    }

    @Nullable
    private String fileName(@NonNull Uri src) {
        String name = null;
        try (android.database.Cursor c = getContentResolver().query(src,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (RuntimeException ignored) { }
        if (name == null && src.getLastPathSegment() != null) name = new File(src.getLastPathSegment()).getName();
        return name;
    }

    private void reloadRenderer() {
        if (renderer != null) renderer.recycle();
        renderer = SpriteSheetRenderer.load(this, sheet);
        gridView.setSheet(sheet, renderer); // null renderer → MISSING affordance (S7 rule)
        preview.bind(sheet, renderer);
        // The film strip lives outside benchBody, so showSection does not touch it. Its chips
        // draw through the renderer we just replaced; leaving them alone is how a recycled
        // bitmap reaches a canvas.
        rebuildFilm();
        onCellSelected(gridView.getSelectedCell());
        // The controls edit the roll's current frame, so show that one: after an Undo the preview showed the last
        // tapped cell while a drag on it moved another.
        if (!labSeq.isEmpty()) focusRoll(labCur, false);
    }

    /** A save by itself that did not work (a full phone) is tried again after this long, and said once until one works. */
    private static final long SAVE_AGAIN_MS = 15_000;
    private boolean saveTroubleTold;

    private boolean save() { return save(false); }

    /**
     * @param quiet true for an autosave — no toast, and never the "picker was cancelled"
     *              finish(), because the user did not ask for anything to close.
     * @return false ONLY when the write itself failed (full phone, I/O error): the edits are
     *         still in memory and the caller must not close the screen over them.
     */
    private boolean save(boolean quiet) {
        takeName();
        if (isNewSheet && sheet.getSheetUri().isEmpty()) {
            if (!quiet && videoBusy == null) finish();   // picker cancelled (a video still being made is not that)
            return true;
        }
        if (isNewSheet && project.spriteSheetById(sheet.getId()) == null) {
            project.getSpriteSheets().add(sheet);
            isNewSheet = false;
        }
        boolean ok = storage.save(project);
        if (ok) AIChatState.signalModified(project.getId());
        if (ok) { labDirty = false; syncSaveBtn(); writeUndoHistory(); writeDraftRoll(); }
        if (ok) {
            saveTroubleTold = false;
            if (!quiet) JoyToast.done(this, R.string.sprite_editor_saved, Toast.LENGTH_SHORT).show();
        } else if (!quiet) {
            JoyToast.error(this, R.string.sprite_editor_save_failed, Toast.LENGTH_SHORT).show();
        } else {
            labDirty = true;
            if (!saveTroubleTold) JoyToast.error(getApplicationContext(), R.string.sprite_editor_not_saved_yet, Toast.LENGTH_LONG).show();
            saveTroubleTold = true;
            if (benchBody != null) {
                benchBody.removeCallbacks(autoSave);
                benchBody.postDelayed(autoSave, SAVE_AGAIN_MS);
            }
        }
        return ok;
    }

    @Override
    protected void onPause() {
        super.onPause();
        // No finger survives leaving the screen: a scrub that never saw its lift must not
        // hold the panel's rebuilds back for good.
        if (scrubHeld) scrubEnded();
        // The rest of the editor autosaves on pause; this screen only saved on Back, so
        // switching apps in the middle of naming a sheet threw the naming away — and naming
        // is the slow, valuable part.
        if (benchBody != null) benchBody.removeCallbacks(autoSave);
        if (labDirty) save(true);
        keepRoll();
        com.fadcam.ui.faditor.ai.AIChatState.clearLiveEditor(joybotLive);
        roomChat.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // While this room is on screen it owns the project: Joybot reads and writes the copy held here, never the file
        // under it (one undo step per request), so nothing unsaved is lost and nothing he does is undone by our save.
        if (project != null) com.fadcam.ui.faditor.ai.AIChatState.setLiveEditor(project.getId(), joybotLive);
        roomChat.onResume();
        // FX-1: the sheet that just arrived lands on the sheet view itself; there is nothing to select here.
        if (handoffArrival != null && gridView != null) {
            handoffArrival.roomReady(new cc.joycreator.handoff.HandoffArrival.Room() {
                @Override public void reveal() {}
                @Override public android.graphics.RectF itemRect() {
                    return gridView.getWidth() > 0 ? new android.graphics.RectF(0f, 0f, gridView.getWidth(), gridView.getHeight()) : null;
                }
                @Override public void select() {}
                @Override public View anchor() { return gridView; }
                @Override public View joybotButton() { return joybotButton; }
            });
        }
        // P063 (SP5): a Joybot job that finished while this room was away changed the file too, with no chat opened from here.
        if (!joybotOpen) { reloadAfterJoybot(); return; }
        joybotOpen = false;
        long wrote = com.fadcam.ui.faditor.ai.joybot.JoybotStorage.writes() - joybotWritesAtOpen;
        com.fadcam.FLog.i("SpriteLab", "back from Joybot: " + wrote + " write(s)");
        if (wrote > 0) reloadAfterJoybot();
    }

    /**
     * Joybot changes the project FILE while this screen is away, so the copy held here is stale
     * when it returns. Take the file as it now stands, show it, and forget the undo history: its
     * snapshots hold the old sheet, and an undo would silently revert Joybot's work.
     *
     * <p>The shared AIChatState flag is read, never cleared, because the Studio editor consumes it
     * on its own resume. This screen's pre-chat save also sets the flag, so the file is compared
     * with what is held before anything is rebuilt.</p>
     */
    private void reloadAfterJoybot() {
        if (isNewSheet || project == null || sheet == null) return;
        if (benchSkipReload) {   // debug bench's planted fault only (SpriteLabBenchActivity); never set by the app
            com.fadcam.FLog.i("SpriteLab", "Joybot reload skipped: bench fault");
            return;
        }
        // Only a file someone ELSE wrote since this screen last read or saved it. Comparing the copy held here with a
        // fresh load is not that test: the two never serialise alike, so every open and every return wiped the undo
        // history (P061) and claimed AI edits that never happened (device bench 1011, 12-10).
        if (!storage.changedOutside(project.getId())) return;
        FaditorProject reloaded = storage.load(project.getId());
        SheetReloadDecision.Verdict verdict = SheetReloadDecision.decide(isNewSheet, labDirty,
                storage.toJson(project), reloaded == null ? null : storage.toJson(reloaded));
        if (verdict != SheetReloadDecision.Verdict.RELOAD) {
            // KEEP_MINE: unsaved edits here win; the next save keeps a copy of the file it replaces.
            com.fadcam.FLog.i("SpriteLab", "Joybot reload skipped: " + verdict);
            return;
        }
        SpriteSheet fresh = reloaded.spriteSheetById(sheet.getId());
        com.fadcam.FLog.i("SpriteLab", "Joybot reload: sheet " + sheet.getId() + (fresh == null ? " gone" : " found"));
        if (fresh == null) {   // Joybot removed this sheet: there is nothing here left to keep
            JoyToast.error(this, R.string.sprite_editor_no_project, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        project = reloaded;
        sheet = fresh;
        boolean pruned = false;
        restoring = true;   // rebuilding the screen must not look like a fresh edit
        try {
            reloadRenderer();   // new renderer, re-bound to grid, preview and film strip
            nameField.setText(sheet.getName());
            pruned = pruneDeadFrames() > 0;   // the roll may point at cells Joybot removed
            showSection(labSection);            // same section, rebuilt from the new sheet
        } finally {
            restoring = false;
        }
        undoStack.clear();
        redoStack.clear();
        undoMoves++;
        joybotSteps.forget();
        settled = snapshot();
        burstAt = 0;
        labDirty = false;
        if (pruned) markDirtyQuiet();   // a pruned roll is a change on disk: save it like an edit
        syncSaveBtn();
        syncUndo();
        JoyToast.done(this, R.string.studio_toast_ai_edits_applied, Toast.LENGTH_SHORT).show();
    }

    /** The name box into the sheet: what is typed there is the sheet's name, saved or not. */
    private void takeName() {
        if (nameField == null || sheet == null) return;
        String typed = nameField.getText().toString().trim();
        nameSheet(typed.isEmpty() ? getString(R.string.sprite_editor_default_name) : typed);
    }

    /**
     * Name the open sheet. A name is never an undo step, so the state waiting to become the next step takes the new
     * name too: otherwise the change of name alone would count as an edit, and cost an Undo press that does nothing.
     */
    private void nameSheet(@NonNull String name) {
        if (name.equals(sheet.getName())) return;
        sheet.setName(name);
        if (settled != null) settled = SnapshotName.renamed(settled, name);
    }

    /**
     * Joybot's change to this project, landing while the room is on screen (joybotLive): taken in at once, the sheet on
     * screen rebuilt from it, and saved. The first write of a request is an undo step of its own (back to just before
     * it); the rest of that request join it, unless the person changed something meanwhile (LiveSteps).
     */
    private boolean adoptFromJoybot(@NonNull String json, @NonNull String label, @NonNull String request) {
        if (project == null || sheet == null || isFinishing() || isDestroyed()) return false;
        FaditorProject next;
        try {
            next = storage.fromJson(json);
        } catch (Exception e) {
            return false;
        }
        if (next == null) return false;
        takeName();
        SpriteSheet fresh = next.spriteSheetById(sheet.getId());
        if (fresh == null && !isNewSheet) {
            // Joybot removed this sheet: his change is the project now, and there is nothing here left to edit.
            if (!storage.save(next)) return false;
            project = next;
            labDirty = false;
            JoyToast.error(this, R.string.sprite_editor_no_project, Toast.LENGTH_LONG).show();
            finish();
            return true;
        }
        if (benchBody != null) { benchBody.removeCallbacks(settle); benchBody.removeCallbacks(autoSave); }
        if (joybotSteps.opens(request, undoMoves)) {
            undoStack.push(snapshot());                // undo goes back to just before his request
            while (undoStack.size() > 100) undoStack.removeLast();
            redoStack.clear();
            undoMoves++;
            JoyToast.done(this, label, Toast.LENGTH_SHORT).show();
        }
        if (SheetReach.beyond(storage.toJson(project), storage.toJson(next), sheet.getId())) joybotBeyond.add(request);
        project = next;
        if (fresh != null) sheet = fresh;   // a new sheet is not in the project until its first save: it stays as held
        boolean pruned = false;
        restoring = true;   // rebuilding the screen must not look like a fresh edit
        try {
            reloadRenderer();
            nameField.setText(sheet.getName());
            pruned = pruneDeadFrames() > 0;
            showSection(labSection);
        } finally {
            restoring = false;
        }
        settled = snapshot();
        burstAt = 0;
        boolean ok = storage.save(project);
        labDirty = !ok || pruned;
        if (labDirty) scheduleSave();
        syncSaveBtn();
        syncUndo();
        joybotSteps.landed(request, undoMoves);
        return true;
    }

    @Override
    public void onBackPressed() {
        if (roomChat.back()) return;   // Joybot's chat beside the sheet closes first
        // Autosave semantics, matching the rest of the app (editor autosaves on pause).
        // A save that FAILED must not close the screen over the edits: they are only in memory.
        if (!save()) {
            StudioDialog.builder(this).kind(DialogKind.ERROR_FILE)
                    .setTitle(R.string.sprite_editor_leave_unsaved_title)
                    .setMessage(R.string.sprite_editor_leave_unsaved_body)
                    .setPositiveButton(R.string.sprite_editor_leave_unsaved_stay, null)
                    .setNegativeButton(R.string.sprite_editor_leave_unsaved_leave,
                            (d, w) -> SpriteSheetEditorActivity.super.onBackPressed())
                    .show();
            return;
        }
        super.onBackPressed();
    }

    // ── UI construction (programmatic; dark, matches the studio drawers' idiom) ──

    // ── Lab state ────────────────────────────────────────────────────────
    /** The roll being assembled: {cellIndex, holdTicks}. "Save clip" turns it into a preset. */
    private final java.util.List<int[]> labSeq = new java.util.ArrayList<>();
    private final java.util.List<View> filmBoxes = new java.util.ArrayList<>();
    private int labCur = 0;
    /**
     * "slice" | "play" | "clips" | "out". Opens on Slice: until the grid is right, every frame,
     * the alignment and the sequence are measuring the wrong cells (owner, 12-05).
     */
    private String labSection = "slice";
    private int benchPx;
    private boolean labDirty = false;
    /** True from opening Joybot until the next resume: it may have changed this project on disk. */
    private boolean joybotOpen = false;
    /** Joybot's write count when its chat opened from here: more on return = reload. */
    private long joybotWritesAtOpen;
    /** The Lab's whole view, the room's work area beside Joybot's chat. */
    private LinearLayout labRoot;
    /** Every change to the undo history (a step, an undo, a redo, a reload), so a Joybot write knows if the person moved. */
    private int undoMoves;
    /** One undo press per Joybot request (LiveSteps). */
    private final com.fadcam.ui.faditor.ai.LiveSteps joybotSteps = new com.fadcam.ui.faditor.ai.LiveSteps();
    /** His requests that changed more than the open sheet (SheetReach). */
    private final java.util.Set<String> joybotBeyond = new java.util.HashSet<>();

    /** Joybot's chat inside this room on a wide window (TAB-1 K7b): the sheet beside it stays editable. */
    private final com.fadcam.ui.faditor.ai.RoomChat roomChat = new com.fadcam.ui.faditor.ai.RoomChat(this,
            new com.fadcam.ui.faditor.ai.RoomChat.Room() {
                @Nullable @Override public View workArea() { return labRoot; }
            });

    /**
     * Where Joybot reads and writes while this room is on screen (AIChatState.liveEditor, JoybotStorage): the project as
     * held here, with the edits not saved yet, and his change taken in as it lands, one undo step per request.
     */
    private final com.fadcam.ui.faditor.ai.AIChatState.LiveEditor joybotLive =
            new com.fadcam.ui.faditor.ai.AIChatState.LiveEditor() {
        @Nullable @Override public String snapshotJson() {
            if (project == null || sheet == null || isFinishing() || isDestroyed()) return null;
            takeName();
            return storage.toJson(project);
        }

        @Override public boolean adopt(@NonNull String json, @NonNull String label, @NonNull String request) {
            return adoptFromJoybot(json, label, request);
        }

        @Override public boolean takeBack(@NonNull String request) {
            if (undoStack.isEmpty() || joybotSteps.opens(request, undoMoves)) return false;
            if (joybotBeyond.contains(request)) return false;   // this Undo holds the open sheet only; the project's puts the rest back too
            undo();
            return true;
        }
    };
    private int labSelected = 0;
    private ScrollView benchScroll;
    private LinearLayout benchBody;
    private LinearLayout filmRow;
    private TextView rollHint;
    private HorizontalScrollView filmScroll;
    private WeightedScrubBar scrubBar;
    private TextView saveBtn;
    private final java.util.Map<String, TextView> navBtns = new java.util.LinkedHashMap<>();
    private final java.util.Set<String> openGroups =
            new java.util.HashSet<>(java.util.Arrays.asList("seq", "align", "slice1", "cellEd", "send", "exp"));

    private static final String[] VISEMES = {"REST", "AA", "EE", "OO", "CLOSURE", "FRIC"};

    /**
     * The Lab (tools/spritelab/SpriteLabMobile.html, layout C).
     *
     * <p>Grid on top, a workbench under a draggable divider, the transport pinned above the
     * scrub, and the roll of film at the bottom. The divider is the whole idea: shrink the grid
     * to a row you scroll and the preview takes the full width, which is how you align one
     * frame precisely without losing sight of the grid it belongs to.</p>
     */
    @SuppressLint("SetTextI18n")
    private void buildUi() {
        float d = density();
        benchPx = (int) (300 * d);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SpriteTheme.BG);
        labRoot = root;

        root.addView(buildTopBar(d));

        gridView = new SpriteGridEditorView(this);
        gridView.setContentDescription(getString(R.string.sprite_access_sheet));
        gridView.setListener(new SpriteGridEditorView.Listener() {
            @Override public void onCellTapped(int index) { onCellTappedInLab(index); }
            @Override public void onPivotChanged(float px, float py) { markDirty(); }
            @Override public void onColorPicked(int argb) { applyBgKey(argb); }
            @Override public void onBadgeTapped(int index) { unAddCell(index, false); }

            @Override public void onBadgeHeld(int index) { unAddCell(index, true); }

            @Override public void onCellDragged(int from, int to) { reorderCells(from, to); }
        });
        root.addView(gridView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View divider = new Divider(this); androidx.appcompat.widget.TooltipCompat.setTooltipText(divider, getString(R.string.hover_sprite_divider));
        divider.setOnTouchListener(new View.OnTouchListener() {
            float downY; int startPx;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downY = e.getRawY(); startPx = benchPx; return true;
                    case MotionEvent.ACTION_MOVE: {
                        int want = (int) (startPx - (e.getRawY() - downY));
                        benchPx = Math.max((int) (150 * density()),
                                Math.min((int) (520 * density()), want));
                        ViewGroup.LayoutParams lp = benchScroll.getLayoutParams();
                        lp.height = benchPx;
                        benchScroll.setLayoutParams(lp);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        showSection(labSection);   // reflow: the preview may now span
                        return true;
                }
                return false;
            }
        });
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (9 * d)));

        // P060: swipe sideways on the bench to turn to the next or previous pane (Slice, Play, Clips, Out).
        benchScroll = new SwipePaneScroll(this, new String[]{"slice", "play", "clips", "out"},
                () -> labSection, this::showSection, () -> scrubHeld || clipDragFrom >= 0);
        benchScroll.setVerticalScrollBarEnabled(false);
        benchBody = new LinearLayout(this);
        com.fadcam.ui.TouchDelegates.growAll(benchBody, 48);
        benchBody.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (9 * d);
        benchBody.setPadding(pad, (int) (6 * d), pad, (int) (6 * d));
        benchScroll.addView(benchBody);
        root.addView(benchScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, benchPx));

        root.addView(buildTransport(d));

        scrubBar = new WeightedScrubBar(this, new WeightedScrubBar.Model() {
            public int size() { return labSeq.size(); }
            public int holdAt(int i) { return labSeq.get(i)[1]; }
            public int currentIndex() { return labCur; }
            public void onScrub(int i, boolean finished) { labCur = i; focusRoll(i, finished); }
        }, SpriteTheme.LIVE, Studio.OFF);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (20 * d));
        sLp.leftMargin = pad; sLp.rightMargin = pad; sLp.bottomMargin = (int) (5 * d);
        scrubBar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);   // a reader steps with the buttons above it
        root.addView(scrubBar, sLp);

        // The roll. Sprockets belong HERE, where the strip really is film you are cutting; in
        // the editor drawer the same chips are tap-to-key buttons and wear none.
        HorizontalScrollView filmScroll = new HorizontalScrollView(this);
        filmScroll.setHorizontalScrollBarEnabled(false);
        filmRow = new LinearLayout(this);
        filmRow.setOrientation(LinearLayout.HORIZONTAL);
        filmRow.setPadding(pad, 0, pad, (int) (6 * d));
        filmScroll.addView(filmRow);
        this.filmScroll = filmScroll;

        rollHint = chip("Drag sideways to reorder \u00b7 up to remove");
        // INVISIBLE, never GONE: showing it must not re-lay-out the strip underneath, or the
        // lifted chip jumps a hint-height away from the finger the moment you pick it up.
        rollHint.setVisibility(View.INVISIBLE);
        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.leftMargin = pad;
        hLp.bottomMargin = (int) (4 * d);
        root.addView(rollHint, hLp);
        root.addView(filmScroll);

        // Kept for the cell editor, which now lives inside the Slice section.
        cellPanel = new LinearLayout(this);
        cellPanel.setOrientation(LinearLayout.VERTICAL);
        cellTitle = new TextView(this);
        cellNameField = new EditText(this);
        cellEnabled = com.fadcam.ui.faditor.SheetKit.tickBox(this);

        setContentView(root);
        handoffArrival = cc.joycreator.handoff.HandoffArrival.attach(this, null);
        showSection(labSection);
        rebuildFilm();
        settled = snapshot();
    }

    /** Back · name · four coloured section icons · save. One line. */
    @NonNull
    private View buildTopBar(float d) {
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        int pad = (int) (8 * d);
        top.setPadding(pad, pad / 2, pad, pad / 2);

        TextView back = ichip("back");
        back.setOnClickListener(v -> onBackPressed());
        top.addView(back);

        nameField = new EditText(this);
        nameField.setSingleLine(true);
        nameField.setTextColor(SpriteTheme.INK);
        nameField.setTextSize(14f);
        nameField.setBackground(null);
        nameField.setHint(R.string.sprite_editor_name_hint);
        nameField.setHintTextColor(SpriteTheme.DIMMER);
        // P063: a typed name is an edit. Typing never marked the sheet unsaved, so leaving did not save it (onPause
        // saves only unsaved work) and a reload on return, after a Joybot job, put the old name back. Quiet: the
        // name is saved like any edit but typing is not an undo step per letter.
        nameField.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable e) {
                if (restoring || sheet == null) return;
                String typed = e.toString().trim();
                if (!typed.isEmpty() && !typed.equals(sheet.getName())) markDirtyQuiet();
            }
        });
        LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nLp.leftMargin = pad / 2;
        top.addView(nameField, nLp);

        undoBtn = ichip("undo");
        undoBtn.setOnClickListener(v -> undo());
        top.addView(undoBtn);
        redoBtn = ichip("redo");
        redoBtn.setOnClickListener(v -> redo());
        top.addView(redoBtn);
        syncUndo();

        // Four sections, four colours, in ONE segmented pill. Solid when active, plain grey
        // when not — there is no half-opaque middle state anywhere in this package.
        LinearLayout nav = seg();
        addNav(nav, "slice", "grid",   SpriteTheme.ACCENT_GRID, R.string.sprite_tab_slice);
        addNav(nav, "play",  "target", SpriteTheme.ACCENT_ALIGN, R.string.sprite_tab_play);
        addNav(nav, "clips", "clips",  SpriteTheme.ACCENT_CLIPS, R.string.sprite_tab_clips);
        addNav(nav, "out",   "out",    SpriteTheme.ACCENT_OUT, R.string.sprite_tab_out);
        space(nav, d, 1);
        top.addView(nav);
        // On a very narrow screen, or with very large letters, the open tab's name would push Save off the edge: the icons stay.
        top.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            boolean room = navNamed ? nameField.getWidth() >= (int) (30 * d) : r - l != or - ol;
            if (room != navNamed) top.post(() -> { navNamed = room; syncNav(); });
        });

        // Joybot: names and animations for this sheet, in the project it belongs to.
        android.widget.ImageView joy = new android.widget.ImageView(this);
        joy.setImageResource(R.drawable.joybot_neutral);
        joy.setColorFilter(SpriteTheme.INK);
        joy.setBackground(pillBg(SpriteTheme.CONTROL, SpriteTheme.LINE, d));
        joy.setPadding((int) (5 * d), (int) (5 * d), (int) (5 * d), (int) (5 * d));
        joy.setContentDescription(getString(R.string.spritelab_joybot));
        joybotButton = joy;
        androidx.appcompat.widget.TooltipCompat.setTooltipText(joy,
                "Joybot — ideas for this sprite sheet");
        com.fadcam.ui.lobby.arrival.JoybotOpen.markButton(joy);                   // big pop-ups: he flies out of here
        joy.setOnClickListener(v -> {
            if (roomChat.isOpen()) {                 // his button again with his chat beside the sheet: put it away
                roomChat.back();
                return;
            }
            // On its own screen Joybot reads this project from DISK, not from the copy held here. Write an unsaved
            // edit first, or Joybot works on a stale sheet and this screen's next save undoes its work.
            if (labDirty) save(true);
            joybotOpen = true;
            joybotWritesAtOpen = com.fadcam.ui.faditor.ai.joybot.JoybotStorage.writes();
            roomChat.open(v, new Intent(this, com.fadcam.ui.faditor.ai.ChatAssistantActivity.class)
                    .putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_PROJECT_ID, project.getId())
                    .putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_ROOM, "SPRITELAB"), 0f);
            // Beside the sheet (TAB-1 K7b) this room never pauses: his writes land in it live (joybotLive).
            if (roomChat.isOpen()) joybotOpen = false;
        });
        top.addView(joy, new LinearLayout.LayoutParams((int) (28 * d), (int) (28 * d)));

        saveBtn = ichip("save");
        saveBtn.setOnClickListener(v -> { save(); syncSaveBtn(); });
        top.addView(saveBtn);
        syncSaveBtn();
        space(top, d, 5);
        com.fadcam.ui.TouchDelegates.growAll(top, 48);
        return top;
    }

    /** Space a row's children by the design's gap, without a layout file to say it in. */
    private void space(@NonNull LinearLayout row, float d, int dp) {
        for (int i = 1; i < row.getChildCount(); i++) {
            View ch = row.getChildAt(i);
            ViewGroup.LayoutParams lp = ch.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                ((LinearLayout.LayoutParams) lp).leftMargin = (int) (dp * d);
            } else {
                LinearLayout.LayoutParams n = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                n.leftMargin = (int) (dp * d);
                ch.setLayoutParams(n);
            }
        }
    }

    private void addNav(@NonNull LinearLayout parent, @NonNull String id,
                        @NonNull String icon, int colour, int name) {
        TextView b = segBtn(icon);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(b, hintFor(icon));
        b.setTag(colour);
        b.setTextSize(12f);
        b.setSingleLine(true);
        b.setTypeface(b.getTypeface(), android.graphics.Typeface.BOLD);
        navNames.put(id, name);
        b.setOnClickListener(v -> showSection(id));
        navBtns.put(id, b);
        parent.addView(b);
    }

    /** Each tab's name, shown on the open one only (owner's pick 1C, 12-23). */
    private final java.util.Map<String, Integer> navNames = new java.util.HashMap<>();
    /** False where the name does not fit beside the rest of the bar. */
    private boolean navNamed = true;

    private void syncNav() {
        float d = density();
        for (java.util.Map.Entry<String, TextView> e : navBtns.entrySet()) {
            TextView b = e.getValue();
            boolean named = navNamed && e.getKey().equals(labSection);
            b.setText(named ? getString(navNames.get(e.getKey())) : "");
            b.setCompoundDrawablePadding(named ? (int) (4 * d) : 0);
            int side = (int) ((navNamed && !named ? 6 : 9) * d);   // (the icons draw together: the sheet's own name keeps its place)
            b.setPadding(side, b.getPaddingTop(), side, b.getPaddingBottom());
            tintSeg(b, e.getKey().equals(labSection), (Integer) b.getTag());
        }
    }

    /** Pink while there is something unsaved; plain grey the moment there is not. */
    private void syncSaveBtn() {
        if (saveBtn == null) return;
        tintLit(saveBtn, labDirty, SpriteTheme.LIVE);
    }

    private void markDirty() {
        labDirty = true;
        syncSaveBtn();
        noteChange();
        scheduleSave();
    }

    /**
     * Changed, saved, but NOT its own undo step.
     *
     * <p>For work that is a consequence of an edit rather than an edit: the pruning below
     * happens a third of a second after you stop dragging the grid, by which time the burst
     * that coalesced the drag has closed. Calling {@link #markDirty} there would make undo take
     * two presses to get back across one gesture, which is the rule this app is built on.</p>
     */
    private void markDirtyQuiet() {
        labDirty = true;
        syncSaveBtn();
        scheduleSave();
    }

    /**
     * Write the sheet a moment after you stop changing it.
     *
     * <p>Saving only on pause and on Back means anything between the last pause and a crash,
     * a low-memory kill or a reinstall is gone. During this build I twice could not account
     * for where a cell name went, and could not reproduce it either; rather than leave that
     * open, the window in which work exists only in RAM is now about a second wide.</p>
     *
     * <p>Debounced rather than per-change: a number drag would otherwise write the project
     * file thirty times a second.</p>
     */
    private void scheduleSave() {
        if (benchBody == null || restoring) return;
        benchBody.removeCallbacks(autoSave);
        benchBody.postDelayed(autoSave, 1500);
    }

    private final Runnable autoSave = new Runnable() {
        @Override public void run() {
            if (labDirty && !isFinishing()) save(true);
        }
    };

    // ── undo ─────────────────────────────────────────────────────────────
    //
    // Snapshots, not commands. The sheet already knows how to write and read itself, so a
    // step is one string; the alternative is an undoable twin of every edit in this file,
    // and those rot the moment someone adds an edit and forgets the twin.

    private final java.util.ArrayDeque<String> undoStack = new java.util.ArrayDeque<>();
    private final java.util.ArrayDeque<String> redoStack = new java.util.ArrayDeque<>();
    private TextView undoBtn;
    private TextView redoBtn;
    /** The state as it stands now, ready to become the next undo step. */
    private String settled;
    private long burstAt;
    /**
     * How long a run of changes counts as ONE press. A drag widens it so the whole gesture
     * is a single step — JoyRaptor's rule is one press, one step.
     */
    private int burstMs = 600;

    @NonNull
    private String snapshot() {
        StringBuilder sb = new StringBuilder(sheet.toJson().toString());
        sb.append('\0').append(labWrap).append('|').append(labCur).append('|');
        for (int[] f : labSeq) sb.append(f[0]).append(':').append(f[1]).append(',');
        return sb.toString();
    }

    private boolean restoring;

    /**
     * Debug device check only: SpriteLabBenchActivity (app/src/debug) sets this as a planted fault, so the P063 check
     * can show it fails when the reload on return does not run. Nothing in the app sets it.
     */
    static volatile boolean benchSkipReload;

    private void restore(@NonNull String snap) {
        int cut = snap.indexOf('\0');
        if (cut < 0) return;
        SpriteSheet restored;
        try {
            restored = SpriteSheet.fromJson(
                    com.google.gson.JsonParser.parseString(snap.substring(0, cut)).getAsJsonObject());
        } catch (RuntimeException e) {
            return;   // a snapshot we cannot read is not worth crashing over
        }
        // Undo never changes the sheet's name (it is not an edit of the sheet's work), and never takes its picture away:
        // a history saved before 12-22 can hold a new sheet from before its picture arrived.
        takeName();
        restored.setName(sheet.getName());
        if (restored.getSheetUri().isEmpty() && !restored.isSequence()) restored.setSheetUri(sheet.getSheetUri());
        java.util.List<SpriteSheet> all = project.getSpriteSheets();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getId().equals(sheet.getId())) { all.set(i, restored); break; }
        }
        sheet = restored;

        restoring = true;
        labSeq.clear();
        String tail = snap.substring(cut + 1);
        int wrapBar = tail.indexOf('|');
        if (wrapBar >= 0) {
            labWrap = tail.substring(0, wrapBar);
            tail = tail.substring(wrapBar + 1);
            syncWrap();
        }
        int bar = tail.indexOf('|');
        labCur = 0;
        if (bar >= 0) {
            try { labCur = Integer.parseInt(tail.substring(0, bar)); } catch (NumberFormatException ignored) { }
            tail = tail.substring(bar + 1);
        }
        for (String part : tail.split(",")) {
            if (part.isEmpty()) continue;
            int colon = part.indexOf(':');
            if (colon <= 0) continue;
            try {
                labSeq.add(new int[]{Integer.parseInt(part.substring(0, colon)),
                        Integer.parseInt(part.substring(colon + 1))});
            } catch (NumberFormatException ignored) { }
        }
        labCur = Math.max(0, Math.min(Math.max(0, labSeq.size() - 1), labCur));
        labHold = 0;

        reloadRenderer();
        rebuildFilm();
        showSection(labSection);
        restoring = false;
        scheduleDraftSave();
    }

    /**
     * Fold this change into the current step, or open a new one if the last has settled. Call it AFTER the change:
     * called before, it saw nothing changed and recorded no step.
     */
    private void noteChange() {
        if (restoring) return;   // rebuilding the UI must not look like a fresh edit
        scheduleDraftSave();
        long now = android.os.SystemClock.uptimeMillis();
        if (settled == null) { settled = snapshot(); burstAt = now; return; }
        if (now - burstAt > burstMs) {
            // A "change" that changed nothing (Detect that found no grid, a Put back, a rename
            // to the same name) must not cost an Undo press that does nothing (11-24 sweep).
            if (benchBody != null) benchBody.removeCallbacks(settle);
            if (settled.equals(snapshot())) { burstAt = now; return; }
            undoStack.push(settled);
            undoMoves++;
            // SPEC_20260910_SPRITELAB_UI §10 asks for 100. A snapshot is one serialised
            // sheet, so the whole stack weighs less than a single decoded frame of the art.
            while (undoStack.size() > 100) undoStack.removeLast();
            redoStack.clear();
        }
        burstAt = now;
        // Serialising the whole sheet on every keystroke and every drag tick is work nobody
        // sees; take the snapshot once the hand comes off the control. A stale `settled` is
        // harmless in the meantime, because undo snapshots the live state itself.
        if (benchBody != null) {
            benchBody.removeCallbacks(settle);
            benchBody.postDelayed(settle, 250);
        } else {
            settled = snapshot();
        }
        syncUndo();
    }

    /**
     * The change about to be made replaces the whole roll, so it is a step of its own: pressed straight after a few quick
     * taps it folded into them, and one Undo then went past the roll those taps had built.
     */
    private void newStep() {
        settled = snapshot();
        burstAt = 0;
    }

    private final Runnable settle = new Runnable() {
        @Override public void run() {
            if (!restoring) settled = snapshot();
        }
    };

    /**
     * A plugged-in keyboard: arrows nudge the frame (Shift x10), Space plays, Delete takes the
     * frame out of the roll, Ctrl+Z / Ctrl+Shift+Z undo and redo. Typing in a field is left alone.
     */
    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        View focus = getCurrentFocus();
        if (focus instanceof android.widget.EditText || sheet == null) return super.dispatchKeyEvent(e);
        SpriteKeys.Act a = SpriteKeys.map(e.getKeyCode(), e.isShiftPressed(), e.isCtrlPressed());
        if (a.kind == SpriteKeys.Kind.NONE) return super.dispatchKeyEvent(e);
        if (e.getAction() == android.view.KeyEvent.ACTION_UP) {
            if (a.kind == SpriteKeys.Kind.NUDGE) closeGestureStep();
            return true;
        }
        if (e.getAction() != android.view.KeyEvent.ACTION_DOWN) return true;
        switch (a.kind) {
            case NUDGE: nudgeCurrentCell(a.dx, a.dy); break;       // held key = one undo step
            case PLAY:
                if (e.getRepeatCount() == 0) togglePlay();
                break;
            case DELETE:
                pauseForEdit();
                if (e.getRepeatCount() == 0 && !labSeq.isEmpty()) applyRollDrop(labCur, -1, true);
                break;
            case UNDO: undo(); break;
            case REDO: redo(); break;
            default: break;
        }
        return true;
    }

    private void undo() {
        if (undoStack.isEmpty()) { JoyToast.warn(this, getString(R.string.spritelab_nothing_to_undo), Toast.LENGTH_SHORT).show(); return; }
        redoStack.push(snapshot());
        restore(undoStack.pop());
        undoMoves++;
        settled = snapshot();
        burstAt = 0;
        labDirty = true;
        syncSaveBtn();
        syncUndo();
    }

    private void redo() {
        if (redoStack.isEmpty()) return;
        undoStack.push(snapshot());
        restore(redoStack.pop());
        undoMoves++;
        settled = snapshot();
        burstAt = 0;
        labDirty = true;
        syncSaveBtn();
        syncUndo();
    }

    /** Grey means there is nothing back there — the button says so before you press it. */
    private void syncUndo() {
        if (undoBtn != null) {
            int ink = undoStack.isEmpty() ? SpriteTheme.DIMMER : SpriteTheme.INK;
            undoBtn.setTextColor(ink);
            tintIcon(undoBtn, ink);
        }
        if (redoBtn != null) {
            int ink = redoStack.isEmpty() ? SpriteTheme.DIMMER : SpriteTheme.INK;
            redoBtn.setTextColor(ink);
            tintIcon(redoBtn, ink);
        }
    }

    @NonNull
    private View buildTransport(float d) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = (int) (9 * d);
        row.setPadding(pad, (int) (4 * d), pad, (int) (4 * d));

        preview = new CellCyclePreview(this);   // lives in the Play section; built here so the
        preview.setContentDescription(getString(R.string.sprite_access_preview));
        preview.bind(sheet, renderer);          // transport can drive it from any section

        playBtn = ichip("play");
        playBtn.setOnClickListener(v -> togglePlay());
        row.addView(playBtn);

        TextView prev = ichip("prev");
        prev.setOnClickListener(v -> stepLab(-1));
        TextView next = ichip("next");
        next.setOnClickListener(v -> stepLab(+1));
        row.addView(prev);
        row.addView(next);

        // How the roll ENDS, as three visible states rather than one button you have to
        // press twice to find out what it does now.
        LinearLayout wrapSeg = seg();
        addWrap(wrapSeg, "loop",     "loop", SpriteTheme.ACCENT_GRID);
        addWrap(wrapSeg, "pingpong", "ping", SpriteTheme.ACCENT_CELL);
        addWrap(wrapSeg, "once",     "once", SpriteTheme.LIVE);
        space(wrapSeg, d, 1);
        syncWrap();
        row.addView(wrapSeg);

        TextView rev = ichip("rev");
        rev.setOnClickListener(v -> {
            if (labSeq.isEmpty()) return;
            java.util.Collections.reverse(labSeq);
            labCur = labSeq.size() - 1 - Math.max(0, Math.min(labSeq.size() - 1, labCur));
            noteChange();
            rebuildFilm();
            if (scrubBar != null) scrubBar.invalidate();
        });
        row.addView(rev);

        fpsPill = new NumPill("fps", null, () -> sheet.getFps(),
                v -> { sheet.setFps(Math.max(0.5f, Math.min(60f, v))); markDirty(); },
                1f, true, "");
        row.addView(fpsPill);

        // The difference view. Black where this frame and the one before it agree, lit where
        // they do not — so a duplicate frame reads as an empty box rather than as something
        // you have to squint at two ghosts to be sure about.
        diffBtn = chip("\u0394");
        androidx.appcompat.widget.TooltipCompat.setTooltipText(diffBtn,
                "Difference against the previous frame");
        diffBtn.setOnClickListener(v -> {
            // PorterDuff has no difference mode; BlendMode does, and it arrived in API 29.
            // Below that the honest answer is "this one is not available", because every
            // approximation available here draws something that LOOKS like a difference and
            // is not one, and a tool you cannot trust is worse than a tool you cannot open.
            if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) {
                JoyToast.error(this, getString(R.string.spritelab_the_difference_view_needs),
                        Toast.LENGTH_LONG).show();
                return;
            }
            diffMode = !diffMode;
            syncDiff();
            if (preview != null) preview.invalidate();
            if (diffMode) {
                JoyToast.makeText(this, com.fadcam.R.string.sprite_diff_toast, Toast.LENGTH_LONG).show();
            }
        });
        syncDiff();
        row.addView(diffBtn);

        space(row, d, 4);
        com.fadcam.ui.TouchDelegates.growAll(row, 48);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row);
        return scroll;
    }

    @Nullable private TextView diffBtn;

    private void syncDiff() {
        if (diffBtn != null) tintToggle(diffBtn, diffMode, SpriteTheme.ACCENT_VIEW);
    }

    private void addWrap(@NonNull LinearLayout parent, @NonNull String type,
                         @NonNull String icon, int colour) {
        TextView b = segBtn(icon);
        b.setTag(colour);
        b.setOnClickListener(v -> { labWrap = type; syncWrap(); markDirty(); });
        wrapBtns.put(type, b);
        parent.addView(b);
    }

    private void syncWrap() {
        for (java.util.Map.Entry<String, TextView> e : wrapBtns.entrySet()) {
            TextView b = e.getValue();
            tintSeg(b, e.getKey().equals(labWrap), (Integer) b.getTag());
        }
    }

    /** Play or stop the roll, keeping the button's face honest about which it will do. */
    private void togglePlay() {
        boolean now = !preview.isPlaying();
        peekCell = -1;
        preview.setPlaying(now);
        syncPlayBtn();
    }

    private void syncPlayBtn() {
        if (playBtn == null) return;
        boolean on = preview != null && preview.isPlaying();
        float d = density();
        playBtn.setCompoundDrawables(
                SpriteIcons.of(on ? "pause" : "play", on ? inkOn(SpriteTheme.SELECTED)
                        : SpriteTheme.INK, (int) (16 * d)), null, null, null);
        hint(playBtn, on ? "pause" : "play");
        tintLit(playBtn, on, SpriteTheme.SELECTED);
    }

    /**
     * Stop playback before an edit to the current frame. While the roll plays, "the current frame" changes many times a
     * second, so a drag was smeared over every frame that went by. Nothing is rebuilt: the finger is on the control.
     */
    private void pauseForEdit() {
        if (preview == null || !preview.isPlaying()) return;
        preview.halt();
        if (!labSeq.isEmpty()) focusRoll(labCur, false);
        else focusCell(preview.cursor, false);
        syncPlayBtn();
    }

    /** The cell the Slice panel's name, tick, tags and visemes describe: the one its heading names. */
    private int panelCell;

    /** The same for the Slice panel, which keeps describing one cell while the roll plays: go back to that cell. */
    private void pauseForPanelEdit() {
        if (preview == null || !preview.isPlaying()) return;
        pauseForEdit();
        if (labSeq.isEmpty()) { focusCell(panelCell, false); return; }
        if (labSeq.get(labCur)[0] == panelCell) return;
        for (int i = 0; i < labSeq.size(); i++) {
            if (labSeq.get(i)[0] == panelCell) { focusRoll(i, false); return; }
        }
    }

    /** Solid accent or plain grey — never a wash. */
    private static void tintToggle(@NonNull TextView v, boolean on, int colour) {
        v.setSelected(on);              // a screen reader says which are on
        tintLit(v, on, colour);
    }

    /** Lit because it is the button to press, not because it is on. */
    private static void tintLit(@NonNull TextView v, boolean on, int colour) {
        float d = v.getResources().getDisplayMetrics().density;
        int ink = on ? inkOn(colour) : SpriteTheme.DIM;
        v.setBackground(pillBg(on ? colour : SpriteTheme.CONTROL,
                on ? colour : SpriteTheme.LINE, d));
        v.setTextColor(ink);
        tintIcon(v, ink);
    }

    /**
     * The cell {@code offset} frames away from {@code from} — along the roll if one is being
     * built, otherwise along the enabled cells of the sheet.
     */
    int neighbourCell(int from, int offset) {
        if (!labSeq.isEmpty()) {
            // Prefer the frame the playhead is actually on. Searching for the first entry
            // that uses this cell ghosts the wrong neighbours the moment a cell repeats,
            // which on a hand-made sheet is most of the time.
            int at = -1;
            int cur = Math.max(0, Math.min(labSeq.size() - 1, labCur));
            if (labSeq.get(cur)[0] == from) at = cur;
            if (at < 0) {
                for (int i = 0; i < labSeq.size(); i++) if (labSeq.get(i)[0] == from) { at = i; break; }
            }
            if (at < 0) at = cur;
            int want = at + offset;
            if (want < 0 || want >= labSeq.size()) return -1;
            return labSeq.get(want)[0];
        }
        int c = from + offset;
        if (c < 0 || c >= sheet.cellCount()) return -1;
        SpriteSheet.Cell m = sheet.cellAt(c);
        return (m != null && !m.enabled) ? -1 : c;
    }

    private int labHold = 0;
    private int labDir = 1;

    /**
     * Step the roll by one FRAME, not one entry: a hold of x4 stays put for four ticks.
     *
     * @return false when a "once" roll has just run off its end, so playback stops there.
     */
    boolean advanceRoll() {
        if (labSeq.isEmpty()) return false;
        labCur = Math.max(0, Math.min(labSeq.size() - 1, labCur));
        if (++labHold < Math.max(1, labSeq.get(labCur)[1])) return true;
        labHold = 0;
        if (labSeq.size() == 1) return !"once".equals(labWrap);
        if ("pingpong".equals(labWrap)) {
            labCur += labDir;
            if (labCur >= labSeq.size()) { labCur = labSeq.size() - 2; labDir = -1; }
            else if (labCur < 0) { labCur = 1; labDir = 1; }
            return true;
        }
        labCur++;
        if (labCur < labSeq.size()) return true;
        if ("once".equals(labWrap)) { labCur = labSeq.size() - 1; return false; }
        labCur = 0;
        return true;
    }

    /** Which frame a screen reader hears as the current one: not while it plays, or it would never stop talking. */
    private void tellCurrentFrame() {
        if (preview != null && preview.isPlaying()) return;
        for (int i = 0; i < filmBoxes.size(); i++) filmBoxes.get(i).setSelected(i == labCur);
    }

    /** Retint the film instead of rebuilding it — playback touches this every frame. */
    void syncFilmCursor() {
        for (int i = 0; i < filmBoxes.size(); i++) {
            Object t = filmBoxes.get(i).getTag();
            if (t instanceof ChipTint) ((ChipTint) t).set(i == labCur, false);
        }
        tellCurrentFrame();
        if (scrubBar != null) scrubBar.invalidate();
        // The playhead moved, so the numbers on screen belong to a different frame now.
        syncAlign();
    }

    /**
     * THE current frame: the one the preview is showing and the one the controls edit.
     *
     * <p>Before this existed the preview followed the playhead and the alignment panel followed
     * the grid selection, and six things moved one without the other. You would nudge x and
     * watch a different drawing move.</p>
     */
    private int currentCell() {
        // A cell shown on its own (tapped while playing, or an empty one) is what the panel and "+ this cell" mean,
        // until the strip or its playhead moves.
        if (peekCell >= 0 && peekCell < sheet.cellCount() && peekAt == labCur && peekOf == labSeq.size()) return peekCell;
        if (!labSeq.isEmpty()) {
            int i = Math.max(0, Math.min(labSeq.size() - 1, labCur));
            return labSeq.get(i)[0];
        }
        return Math.max(0, gridView.getSelectedCell());
    }

    /**
     * Point EVERYTHING at one cell: the grid's highlight, the preview, the alignment panel.
     *
     * <p>Every path that moves the playhead calls this. That is the whole fix — not a repair to
     * any one of them, but a single door they all have to go through.</p>
     */
    private void focusCell(int cell, boolean rebuild) {
        if (cell < 0 || sheet == null || sheet.cellCount() == 0) return;
        cell = Math.min(cell, sheet.cellCount() - 1);
        labSelected = cell;
        gridView.setSelectedCell(cell);
        gridView.setPlayingCell(cell);
        if (preview != null) preview.setCursor(cell);
        if (rebuild && benchBody != null) showSection(labSection);
    }

    /** Move the playhead to a frame of the roll, and point everything at what it lands on. */
    private void focusRoll(int index, boolean rebuild) {
        peekCell = -1;
        if (labSeq.isEmpty()) return;
        labCur = Math.max(0, Math.min(labSeq.size() - 1, index));
        labHold = 0;
        syncFilmCursor();
        focusCell(labSeq.get(labCur)[0], rebuild);
    }

    private void stepLab(int dir) {
        if (labSeq.isEmpty()) return;
        focusRoll(((labCur + dir) % labSeq.size() + labSeq.size()) % labSeq.size(), true);
    }

    // ── sections ─────────────────────────────────────────────────────────

    private void showSection(@NonNull String id) {
        // Rebuilding the panel throws away the number pill under a dragging finger, and the
        // scroller behind it takes the rest of the gesture: the drag "freezes" or the page
        // scrolls instead (owner, 12-05). Whatever asked for the rebuild gets it on lift.
        if (scrubHeld) { pendingSection = id; return; }
        labSection = id;
        syncNav();
        // Every number pill belongs to the section that built it; keeping stale ones alive
        // would have syncControls poking at views that are no longer on screen.
        stepperSyncs.clear();
        dragBtns.clear();
        clipShelf = null;
        clipDragFrom = -1;
        if (!"out".equals(id)) pickedSheet = null;   // the Put back chips stay for as long as this screen does
        // A picked clip lights its own frames on the grid. Leaving the section without
        // dropping it left those badges sitting over a roll that had nothing to do with them.
        if (!"clips".equals(id) && pickedClip != null) {
            pickedClip = null;
            gridView.setRoll(labSeq);
        }
        // Arranging is a thing you do in Slice. Leaving with it still armed means the next
        // drag on the sheet silently rearranges your work, in a section that does not even
        // show you the control that did it.
        if (!"slice".equals(id) && dragMode != DragMode.PAN) setDragMode(DragMode.PAN);
        benchBody.removeAllViews();
        switch (id) {
            case "slice": buildSliceSection(); break;
            case "clips": buildClipsSection(); break;
            case "out":   buildOutSection();   break;
            default:      buildPlaySection();  break;
        }
    }

    /** A collapsible group: coloured icon, white title, grey caret, on black. */
    @NonNull
    private TextView lastGroupSub;

    private LinearLayout group(@NonNull String key, int colour, @NonNull String icon,
                               @NonNull String title, @Nullable String sub) {
        float d = density();
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, (int) (4 * d), 0, (int) (3 * d));

        TextView ic = new TextView(this);
        ic.setCompoundDrawables(SpriteIcons.of(icon, colour, (int) (14 * d)), null, null, null);
        ic.setCompoundDrawablePadding(0);
        head.addView(ic);

        TextView t = new TextView(this);
        t.setText("  " + title.toUpperCase());
        t.setTextColor(Studio.INK);
        t.setTextSize(10.5f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(t);

        lastGroupSub = null;
        if (sub != null && !sub.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("  " + sub);
            e.setTextColor(SpriteTheme.DIMMER);
            e.setTextSize(9.5f);
            head.addView(e);
            lastGroupSub = e;
        }

        View sp = new View(this);
        head.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView caret = new TextView(this);
        caret.setCompoundDrawables(
                SpriteIcons.of("caret", SpriteTheme.DIMMER, (int) (13 * d)), null, null, null);
        caret.setCompoundDrawablePadding(0);
        head.addView(caret);

        final FlowLayout body = new FlowLayout(this);
        body.setPadding(0, 0, 0, (int) (5 * d));

        boolean open = openGroups.contains(key);
        body.setVisibility(open ? View.VISIBLE : View.GONE);
        caret.setRotation(open ? 0f : -90f);
        head.setTooltipText(head.getContext().getString(com.fadcam.R.string.hover_sweep_spritesheeteditoractivity_head));
        head.setOnClickListener(v -> {
            boolean nowOpen = !openGroups.contains(key);
            if (nowOpen) openGroups.add(key); else openGroups.remove(key);
            body.setVisibility(nowOpen ? View.VISIBLE : View.GONE);
            caret.animate().rotation(nowOpen ? 0f : -90f).setDuration(180).start();
            // Alignment opening or closing decides whether Sequence spans both columns.
            if ("align".equals(key) && "play".equals(labSection)) showSection("play");
        });

        wrap.addView(head);
        wrap.addView(body);
        wrap.setTag(body);
        return wrap;
    }

    /** The body a {@link #group} hands back, so callers can fill it. */
    @NonNull
    private static FlowLayout bodyOf(@NonNull View group) { return (FlowLayout) group.getTag(); }

    /** A pill that carries its group's colour when it is active, and grey when it is not. */
    @NonNull
    private TextView gchip(@NonNull String text, boolean active, int colour) {
        TextView c = chip(text);
        tintToggle(c, active, colour);
        return c;
    }

    /** A margin or a spacing typed or dragged: {@code count} of them have to fit across the picture. */
    private int gapFor(float want, boolean across, int count) {
        int side = renderer == null ? SpriteSheet.MAX_GAP : across ? renderer.sourceWidth() : renderer.sourceHeight();
        return SpriteSheet.gapFor(want, side, count);
    }

    // ── SLICE ────────────────────────────────────────────────────────────
    private void buildSliceSection() {
        float d = density();
        View g = group("slice1", SpriteTheme.ACCENT_GRID, "grid", "Grid & slicing",
                cellSizeLabel());
        FlowLayout b = bodyOf(g);
        sliceSub = lastGroupSub;
        b.addView(num("cols", null, () -> sheet.getCols(),
                v -> { sheet.setGrid(SpriteSheet.sideFor(v, sheet.getCols(), sheet.getRows()), sheet.getRows()); gridNumChanged(); },
                1f, true, ""));
        b.addView(num("rows", null, () -> sheet.getRows(),
                v -> { sheet.setGrid(sheet.getCols(), SpriteSheet.sideFor(v, sheet.getRows(), sheet.getCols())); gridNumChanged(); },
                1f, true, ""));
        b.addView(num("mg x", null, () -> sheet.getMarginX(),
                v -> { sheet.setMargins(gapFor(v, true, 2), sheet.getMarginY()); gridNumChanged(); },
                1f, true, ""));
        b.addView(num("mg y", null, () -> sheet.getMarginY(),
                v -> { sheet.setMargins(sheet.getMarginX(), gapFor(v, false, 2)); gridNumChanged(); },
                1f, true, ""));
        b.addView(num("sp x", null, () -> sheet.getSpacingX(),
                v -> { sheet.setSpacing(gapFor(v, true, sheet.getCols() - 1), sheet.getSpacingY()); gridNumChanged(); },
                1f, true, ""));
        b.addView(num("sp y", null, () -> sheet.getSpacingY(),
                v -> { sheet.setSpacing(sheet.getSpacingX(), gapFor(v, false, sheet.getRows() - 1)); gridNumChanged(); },
                1f, true, ""));
        b.addView(num("tol", null, () -> sheet.getKeyTolerance() * 100f,
                v -> { setTolerance(v / 100f); }, 1f, true, "%"));

        TextView detect = ichip("wand", "Detect");
        tintLit(detect, true, SpriteTheme.ACCENT_GRID);
        detect.setOnClickListener(v -> { autoDetectGrid(); markDirty(); showSection("slice"); });
        b.addView(detect);
        detectRow(b);

        keyBtn = ichip("drop", "Bg key");
        keyBtn.setOnClickListener(v -> { onKeyChipTapped(); syncKeyChip(); });
        b.addView(keyBtn);
        syncKeyChip();

        // What a DRAG on the sheet does. Four mutually exclusive answers, so one segment —
        // not four chips that look like the three display switches next to them and can be
        // armed two at a time.
        LinearLayout dragSeg = seg();
        // The word rides INSIDE the pill. Outside it, the wrap put "drag" at the end of the
        // previous line and left the segment orphaned underneath, labelling nothing.
        TextView dragLabel = new TextView(this);
        dragLabel.setText(getString(R.string.spritelab_drag));
        dragLabel.setTextSize(9.5f);
        dragLabel.setTextColor(SpriteTheme.DIMMER);
        dragLabel.setPadding((int) (7 * d), 0, (int) (3 * d), 0);
        dragSeg.addView(dragLabel);
        addDrag(dragSeg, DragMode.PAN, "Pan", SpriteTheme.DIM);
        addDrag(dragSeg, DragMode.PIVOT, "Pivot", SpriteTheme.LIVE);
        addDrag(dragSeg, DragMode.SWAP, "Swap", SpriteTheme.ACCENT_GRID);
        addDrag(dragSeg, DragMode.RIPPLE, "Ripple", SpriteTheme.ACCENT_GRID);
        space(dragSeg, d, 1);
        syncDrag();
        b.addView(dragSeg);

        if (sheet.hasCustomOrder()) {
            TextView reset = ichip("undo", "Reset order");
            reset.setOnClickListener(v -> {
                sheet.resetOrder();
                markDirty();
                refreshArt();
                showSection("slice");
                JoyToast.done(this, getString(R.string.spritelab_every_drawing_is_back),
                        Toast.LENGTH_SHORT).show();
            });
            b.addView(reset);
        }
        benchBody.addView(g);
        syncControls();

        // ── the cell's own identity: name, tags, viseme ──
        int cell = currentCell();
        panelCell = cell;
        String nm = sheet.cellName(cell);
        View cg = group("cellEd", SpriteTheme.ACCENT_CELL, "tag",
                "Cell " + cell, nm == null || nm.isEmpty() ? "unnamed" : nm);
        FlowLayout cb = bodyOf(cg);

        cellNameField = new EditText(this);
        cellNameField.setSingleLine(true);
        cellNameField.setTextColor(SpriteTheme.INK);
        cellNameField.setTextSize(12f);
        cellNameField.setHint(R.string.sprite_editor_cell_name_hint);
        cellNameField.setHintTextColor(SpriteTheme.DIMMER);
        cellNameField.setText(nm == null ? "" : nm);
        cellNameField.setOnFocusChangeListener((v, on) -> { if (on) pauseForPanelEdit(); });
        cellNameField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a2, int b2, int c2) {}
            @Override public void onTextChanged(CharSequence c, int a2, int b2, int c2) {}
            @Override public void afterTextChanged(Editable e) {
                // The cell in the heading above, never the one playback happens to be on. A
                // re-slice can leave the heading behind for a moment: then there is no such cell.
                pauseForPanelEdit();
                int at = panelCell;
                if (at >= sheet.cellCount()) return;
                ensureCell(at);                // so the name has somewhere to live
                sheet.setCellName(at, e.toString());
                markDirty();
                gridView.refresh();
            }
        });
        LinearLayout.LayoutParams nfLp = new LinearLayout.LayoutParams(
                (int) (170 * d), ViewGroup.LayoutParams.WRAP_CONTENT);
        cb.addView(cellNameField, nfLp);

        cellEnabled = com.fadcam.ui.faditor.SheetKit.tickBox(this);
        cellEnabled.setText(getString(R.string.sprite_editor_cell_enabled));
        cellEnabled.setTextColor(SpriteTheme.DIM);
        SpriteSheet.Cell meta = sheet.cellAt(cell);
        cellEnabled.setChecked(meta == null || meta.enabled);
        cellEnabled.setOnCheckedChangeListener((bv, on) -> {
            pauseForPanelEdit();
            if (panelCell >= sheet.cellCount()) return;
            ensureCell(panelCell).enabled = on; markDirty(); gridView.refresh();
        });
        cb.addView(cellEnabled);

        // Tags. A name says WHICH drawing this is; a tag says what KIND it is, and the
        // difference matters the moment you have forty cells and want every mouth shape.
        // The model has carried tags since S1 and nothing has ever been able to set one.
        TextView tLabel = new TextView(this);
        tLabel.setText(getString(R.string.spritelab_tags));
        tLabel.setTextColor(SpriteTheme.DIMMER);
        tLabel.setTextSize(10f);
        cb.addView(tLabel);
        for (String tag : tagVocabulary()) {
            // cellAt, not ensureCell: LOOKING at a cell must not create a record for it.
            // ensureCell here would have written an empty Cell for every cell you merely
            // scrolled past, and every one of them would then be serialised into the project.
            SpriteSheet.Cell tc = sheet.cellAt(cell);
            boolean on = tc != null && tc.tags.contains(tag);
            TextView tb = gchip(tag, on, SpriteTheme.ACCENT_CELL);
            tb.setOnClickListener(x -> {
                pauseForPanelEdit();
                if (panelCell >= sheet.cellCount()) return;
                java.util.List<String> tl = ensureCell(panelCell).tags;
                if (!tl.remove(tag)) tl.add(tag);
                markDirty();
                gridView.refresh();
                showSection("slice");
            });
            cb.addView(tb);
        }
        TextView addTag = gchip("\uff0b tag", false, SpriteTheme.ACCENT_CELL);
        addTag.setOnClickListener(x -> {
            pauseForPanelEdit();
            final int tagged = panelCell;
            final EditText in = new EditText(this);
            in.setSingleLine(true);
            in.setHint(getString(R.string.spritelab_mouth_hand_blink));
            StudioDialog.builder(this).kind(DialogKind.NAME)
                    .setTitle(getString(R.string.spritelab_new_tag))
                    .setView(in)
                    .setPositiveButton(R.string.btn_add, (dl, w) -> {
                        String t = in.getText().toString().trim().toLowerCase(java.util.Locale.US);
                        if (t.isEmpty() || tagged >= sheet.cellCount()) return;
                        java.util.List<String> tl = ensureCell(tagged).tags;
                        if (!tl.contains(t)) tl.add(t);
                        markDirty();
                        showSection("slice");
                    })
                    .setNegativeButton(R.string.btn_cancel, null)
                    .show();
        });
        cb.addView(addTag);

        // Visemes. A cell is not consumed by an assignment: "surprised" stays an expression
        // AND answers for OO, which is the whole economy of a small hand-made sheet.
        TextView vLabel = new TextView(this);
        vLabel.setText(getString(R.string.spritelab_viseme));
        vLabel.setTextColor(SpriteTheme.DIMMER);
        vLabel.setTextSize(10f);
        cb.addView(vLabel);
        for (String v : VISEMES) {
            boolean on = v.equals(sheet.visemeOfCell(cell));
            TextView vb = gchip(v, on, SpriteTheme.ACCENT_CELL);
            vb.setOnClickListener(x -> {
                pauseForPanelEdit();
                if (panelCell >= sheet.cellCount()) return;
                sheet.assignViseme(v, on ? -1 : panelCell);
                markDirty();
                showSection("slice");
            });
            cb.addView(vb);
        }
        benchBody.addView(cg);
    }

    /**
     * Every tag already used on this sheet, plus the two the design starts you with.
     *
     * <p>Offering a fixed list would be wrong — the useful tags on a puppet sheet are not the
     * useful tags on a set of mouth shapes — but offering NOTHING means typing "mouth" forty
     * times. So the vocabulary is whatever this sheet already says, in first-seen order.</p>
     */
    @NonNull
    private java.util.List<String> tagVocabulary() {
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add("face");
        out.add("mouth");
        for (int i = 0; i < sheet.cellCount(); i++) {
            SpriteSheet.Cell c = sheet.cellAt(i);
            if (c == null) continue;
            for (String t : c.tags) if (!out.contains(t)) out.add(t);
        }
        return out;
    }

    /**
     * What the grid DRAWS, and what looks wrong.
     *
     * <p>On a 6x8 sheet the lettering is most of the picture, so it comes off. Suspect is the
     * cheap version of the question "did I slice this right": a cell whose ink runs into its
     * own edge is either clipped or the grid is off by a row.</p>
     */
    private void detectRow(@NonNull FlowLayout b) {
        TextView grid = ichip("grid", "Grid");
        tintToggle(grid, gridView.isShowGrid(), SpriteTheme.ACCENT_GRID);
        grid.setOnClickListener(v -> {
            gridView.setShowGrid(!gridView.isShowGrid());
            tintToggle(grid, gridView.isShowGrid(), SpriteTheme.ACCENT_GRID);
        });
        b.addView(grid);

        // Zoom and pan have no edges, so it is entirely possible to end up looking at the
        // gap beside a sheet with no idea which way is back. One tap returns.
        TextView fit = chip("Fit");
        fit.setOnClickListener(v -> gridView.fitBack());
        b.addView(fit);

        TextView names = ichip("tag", "Names");
        tintToggle(names, gridView.isShowLabels(), SpriteTheme.ACCENT_GRID);
        names.setOnClickListener(v -> {
            gridView.setShowLabels(!gridView.isShowLabels());
            tintToggle(names, gridView.isShowLabels(), SpriteTheme.ACCENT_GRID);
        });
        b.addView(names);

        TextView sus = chip("Suspect");
        tintToggle(sus, gridView.isShowingSuspect(), SpriteTheme.WARN);
        sus.setOnClickListener(v -> {
            if (gridView.isShowingSuspect()) {
                gridView.setSuspect(null);
            } else {
                java.util.Set<Integer> bad = findSuspectCells();
                gridView.setSuspect(bad);
                JoyToast.makeText(this, bad.isEmpty()
                        ? "Every cell fits inside its own box"
                        : bad.size() + (bad.size() == 1 ? " cell looks clipped"
                                                        : " cells look clipped"),
                        Toast.LENGTH_SHORT).kind(bad.isEmpty() ? com.fadcam.ui.dialogkit.JoyBanner.Kind.DONE
                                : com.fadcam.ui.dialogkit.JoyBanner.Kind.WARN).show();
            }
            tintToggle(sus, gridView.isShowingSuspect(), SpriteTheme.WARN);
        });
        b.addView(sus);

        TextView many = ichip("tag", "Name many\u2026");
        many.setOnClickListener(v -> nameMany(Math.max(0, gridView.getSelectedCell())));
        b.addView(many);

        // Name every frame after the saved animation that uses it: "Walk 1", "Walk 2"...
        TextView fromClips = ichip("tag", getString(R.string.sprite_name_from_clips));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(fromClips,
                getString(R.string.hover_sprite_name_from_clips));
        fromClips.setOnClickListener(v -> nameFromClips());
        b.addView(fromClips);

        // The same names onto the project's other sheets (same cell numbers).
        TextView copyNames = ichip("tag", getString(R.string.sprite_copy_names_to));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(copyNames,
                getString(R.string.hover_sprite_copy_names));
        copyNames.setOnClickListener(v -> copyNamesToOtherSheets());
        b.addView(copyNames);
    }

    /** Fill blank frame names from the clips. Names you typed are kept. One press, one undo step. */
    private void nameFromClips() {
        java.util.Map<Integer, String> plan = CellNaming.planFromClips(sheet, false);
        int n = CellNaming.apply(sheet, plan);
        if (n == 0) {
            JoyToast.selectFirst(this, sheet.getPresets().isEmpty()
                    ? getString(R.string.sprite_name_save_anim_first)
                    : getString(R.string.sprite_name_all_named), Toast.LENGTH_LONG).show();
            return;
        }
        markDirty();
        gridView.refresh();
        JoyToast.done(this, getResources().getQuantityString(R.plurals.sprite_named_frames, n, n),
                Toast.LENGTH_SHORT).show();
    }

    /**
     * Put this sheet's names on the other sheets in the project. Only blank names are filled, so
     * nothing anyone typed is lost; the Undo on the message puts every sheet back as it was.
     */
    private void copyNamesToOtherSheets() {
        final java.util.List<SpriteSheet> others = new java.util.ArrayList<>();
        for (SpriteSheet o : project.getSpriteSheets()) if (!o.getId().equals(sheet.getId())) others.add(o);
        if (others.isEmpty()) {
            JoyToast.warn(this, getString(R.string.sprite_copy_no_other_sheet), Toast.LENGTH_LONG).show();
            return;
        }
        final boolean[] on = new boolean[others.size()];
        java.util.Arrays.fill(on, true);
        CharSequence[] labels = new CharSequence[others.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = others.get(i).getName() + "  \u00b7  " + getString(R.string.sprite_cells_count, others.get(i).cellCount());
        }
        StudioDialog.builder(this).kind(DialogKind.PICK)
                .setTitle(getString(R.string.sprite_copy_names_title))
                .setMultiChoiceItems(labels, on, (dl, i, checked) -> on[i] = checked)
                .setPositiveButton(getString(R.string.sprite_copy_button), (dl, w) -> {
                    final java.util.Map<SpriteSheet, java.util.Map<Integer, String>> before =
                            new java.util.LinkedHashMap<>();
                    int names = 0;
                    for (int i = 0; i < others.size(); i++) {
                        if (!on[i]) continue;
                        SpriteSheet o = others.get(i);
                        java.util.Map<Integer, String> was = new java.util.LinkedHashMap<>(o.getCellNames());
                        int c = CellNaming.copyNames(sheet, o, false);
                        if (c > 0) { before.put(o, was); names += c; }
                    }
                    if (names == 0) {
                        JoyToast.warn(this, getString(R.string.sprite_copy_nothing),
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    markDirtyQuiet();
                    com.google.android.material.snackbar.Snackbar.make(benchBody,
                            getString(R.string.sprite_copied_names, getResources().getQuantityString(R.plurals.sprite_names_n, names, names), getResources().getQuantityString(R.plurals.sprite_sheets_n, before.size(), before.size())),
                            com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
                            .setAction(getString(R.string.sprite_undo_action), u -> {
                                for (java.util.Map.Entry<SpriteSheet, java.util.Map<Integer, String>> e
                                        : before.entrySet()) {
                                    SpriteSheet o = e.getKey();
                                    for (int k = 0; k < o.cellCount(); k++) o.setCellName(k, null);
                                    for (java.util.Map.Entry<Integer, String> n : e.getValue().entrySet()) {
                                        o.setCellName(n.getKey(), n.getValue());
                                    }
                                }
                                markDirtyQuiet();
                            }).show();
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    /** The four things a drag on the sheet can mean. Exactly one is true at a time. */
    private enum DragMode { PAN, PIVOT, SWAP, RIPPLE }

    private final java.util.Map<DragMode, TextView> dragBtns = new java.util.LinkedHashMap<>();

    private void addDrag(@NonNull LinearLayout parent, @NonNull DragMode mode,
                         @NonNull String label, int colour) {
        float d = density();
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextSize(11f);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight((int) (24 * d));
        b.setPadding((int) (9 * d), (int) (2 * d), (int) (9 * d), (int) (2 * d));
        b.setTag(colour);
        b.setOnClickListener(v -> {
            setDragMode(mode);
            if (mode == DragMode.SWAP || mode == DragMode.RIPPLE) {
                JoyToast.makeText(this, mode == DragMode.SWAP
                        ? "Drag a cell onto another to trade places"
                        : "Drag a cell where you want it; the rest shuffle up",
                        Toast.LENGTH_SHORT).show();
            }
        });
        dragBtns.put(mode, b);
        parent.addView(b);
    }

    private DragMode dragMode = DragMode.PAN;

    /** One setter, so two modes can never be armed at once. */
    private void setDragMode(@NonNull DragMode mode) {
        dragMode = mode;
        gridView.setPivotMode(mode == DragMode.PIVOT);
        gridView.setReorderMode(mode == DragMode.SWAP ? SpriteGridEditorView.Reorder.SWAP
                : mode == DragMode.RIPPLE ? SpriteGridEditorView.Reorder.RIPPLE
                : SpriteGridEditorView.Reorder.OFF);
        syncDrag();
    }

    private void syncDrag() {
        for (java.util.Map.Entry<DragMode, TextView> e : dragBtns.entrySet()) {
            TextView b = e.getValue();
            // Pan is the neutral mode, but it is still a mode, and DIM-on-CONTROL made the
            // active one look switched off. A light grey pill with dark ink reads as chosen
            // without borrowing a colour that already means something else.
            tintSeg(b, dragMode == e.getKey(), (Integer) b.getTag());
        }
    }

    /**
     * Cells whose ink touches their own edge, or that are empty.
     *
     * <p>Both mean the same thing in practice: the grid is wrong, or the art was rendered off
     * its tile. Either way you want to know BEFORE you spend an hour aligning.</p>
     */
    @NonNull
    private java.util.Set<Integer> findSuspectCells() {
        java.util.Set<Integer> bad = new java.util.LinkedHashSet<>();
        if (renderer == null) return bad;
        android.graphics.Bitmap bmp = renderer.getBitmap();
        if (bmp == null || bmp.isRecycled()) return bad;
        java.util.Map<Integer, float[]> boxes = new java.util.LinkedHashMap<>();
        java.util.List<Float> areas = new java.util.ArrayList<>();
        for (int i = 0; i < sheet.cellCount(); i++) {
            SpriteSheet.Cell m = sheet.cellAt(i);
            if (m != null && !m.enabled) continue;
            android.graphics.Rect cr = renderer.cellRectBitmap(i);
            float[] box = inkBox(bmp, i);
            if (box == null) { bad.add(i); continue; }   // nothing drawn here at all
            float w = Math.max(1, cr.width()), h = Math.max(1, cr.height());
            if (box[0] <= 1f || box[1] <= 1f || box[2] >= w - 1f || box[3] >= h - 1f) {
                bad.add(i);
                continue;
            }
            boxes.put(i, box);
            areas.add((box[2] - box[0]) * (box[3] - box[1]));
        }

        // An ink box wildly unlike the rest of the sheet. Usually a cell that caught half of
        // its neighbour, or a stray mark the generator left in an otherwise empty tile. The
        // MEDIAN, not the mean, precisely because the outliers are what we are looking for and
        // they would drag a mean towards themselves and hide.
        if (areas.size() >= 4) {
            java.util.Collections.sort(areas);
            float median = areas.get(areas.size() / 2);
            if (median > 0) {
                for (java.util.Map.Entry<Integer, float[]> e : boxes.entrySet()) {
                    float[] b = e.getValue();
                    float a = (b[2] - b[0]) * (b[3] - b[1]);
                    if (a < median * 0.25f || a > median * 4f) bad.add(e.getKey());
                }
            }
        }

        // Near-duplicates of the NEIGHBOUR, which on a generated sheet usually means the model
        // repeated itself and you are about to animate a hold you did not ask for. Compared on
        // a coarse signature rather than pixel for pixel: identical art is rare, and art that
        // differs by a few pixels of anti-aliasing is the case worth catching.
        java.util.Map<Integer, long[]> sigs = new java.util.LinkedHashMap<>();
        for (int i : boxes.keySet()) {
            long[] sig = signature(bmp, i);
            if (sig != null) sigs.put(i, sig);
        }
        Integer prev = null;
        for (java.util.Map.Entry<Integer, long[]> e : sigs.entrySet()) {
            if (prev != null && sigs.containsKey(prev) && nearlyEqual(sigs.get(prev), e.getValue())) {
                bad.add(e.getKey());
            }
            prev = e.getKey();
        }
        return bad;
    }

    /**
     * A coarse 8x8 brightness-and-alpha signature of a cell, for spotting repeats.
     *
     * <p>Sampled rather than scanned: sixty-four probes per cell is nothing, and it is enough
     * to tell "the same drawing again" from "the next drawing in the walk".</p>
     */
    @Nullable
    private long[] signature(@NonNull android.graphics.Bitmap bmp, int cell) {
        android.graphics.Rect r = renderer.cellRectBitmap(cell);
        if (r.width() < 8 || r.height() < 8) return null;
        long[] sig = new long[64];
        for (int gy = 0; gy < 8; gy++) {
            for (int gx = 0; gx < 8; gx++) {
                int px = r.left + (int) ((gx + 0.5f) * r.width() / 8f);
                int py = r.top + (int) ((gy + 0.5f) * r.height() / 8f);
                if (px < 0 || py < 0 || px >= bmp.getWidth() || py >= bmp.getHeight()) return null;
                int c = bmp.getPixel(px, py);
                int a = (c >>> 24) & 0xFF;
                int lum = (((c >> 16) & 0xFF) * 77 + ((c >> 8) & 0xFF) * 150 + (c & 0xFF) * 29) >> 8;
                sig[gy * 8 + gx] = (a << 8) | (a == 0 ? 0 : lum);
            }
        }
        return sig;
    }

    /** Two signatures close enough that the drawings are, for practical purposes, the same. */
    private static boolean nearlyEqual(@NonNull long[] a, @NonNull long[] b) {
        long diff = 0;
        for (int i = 0; i < a.length && i < b.length; i++) diff += Math.abs(a[i] - b[i]);
        return diff < 64L * 12L;   // about 12 levels of average difference per probe
    }

    /**
     * Name every cell in one sitting, with the art in front of you.
     *
     * <p>Going back to the grid, tapping a cell, scrolling to the field and typing is four
     * moves per name; on a sixteen-cell sheet that is sixty-four moves, which is why sheets
     * stay unnamed and the assistant stays blind.</p>
     */
    private void nameMany(int startCell) {
        if (sheet.cellCount() == 0) return;
        final float d = density();
        final int[] at = {Math.max(0, Math.min(sheet.cellCount() - 1, startCell))};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = (int) (16 * d);
        box.setPadding(pad, pad, pad, 0);

        final PresetThumb art = new PresetThumb(this, renderer, null);
        box.addView(art, new LinearLayout.LayoutParams((int) (120 * d), (int) (120 * d)));

        final TextView caption = new TextView(this);
        caption.setTextColor(SpriteTheme.DIMMER);
        caption.setTextSize(11f);
        box.addView(caption);

        final EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(R.string.sprite_editor_cell_name_hint);
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_NEXT | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN);
        box.addView(field, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable show = () -> {
            art.setStill(at[0]);
            String nm = sheet.cellName(at[0]);
            field.setText(nm == null ? "" : nm);
            field.setSelection(field.getText().length());
            // "Cell 0 of 31" on a 32-cell sheet: the number was right and the idiom was
            // not, because "N of M" counts and that M was a maximum index. Say both plainly.
            caption.setText(caption.getContext().getString(com.fadcam.R.string.jw_cell_of, at[0], at[0] + 1, sheet.cellCount()));
        };
        final Runnable commit = () -> {
            ensureCell(at[0]);
            sheet.setCellName(at[0], field.getText().toString());
            markDirty();
        };
        final Runnable step = () -> {
            commit.run();
            at[0] = (at[0] + 1) % sheet.cellCount();
            show.run();
        };
        show.run();
        field.setOnEditorActionListener((v, action, e) -> { step.run(); return true; });

        StudioDialog.builder(this).kind(DialogKind.NAME)
                .setTitle(getString(R.string.spritelab_name_the_cells))
                .setView(box)
                // "Next" keeps the dialog open by design — that is the whole point of it.
                .setNeutralButton("Next \u203a", null)
                .setPositiveButton(R.string.btn_done, (dl, w) -> {
                    commit.run();
                    gridView.refresh();
                    showSection("slice");
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show()
                .getButton(android.content.DialogInterface.BUTTON_NEUTRAL)
                .setOnClickListener(v -> step.run());
    }

    @NonNull
    private String cellSizeLabel() {
        if (renderer == null) return sheet.cellCount() + " cells";
        android.graphics.Rect r = SpriteSheetRenderer.cellRectSource(
                sheet, 0, renderer.sourceWidth(), renderer.sourceHeight());
        return r.width() + "×" + r.height() + " px · " + sheet.cellCount() + " cells";
    }

    // ── PLAY ─────────────────────────────────────────────────────────────
    private void buildPlaySection() {
        float d = density();
        boolean full = benchPx >= (int) (340 * d);
        int pvW = full ? ViewGroup.LayoutParams.MATCH_PARENT : (int) (Math.min(184, benchPx / d * 0.56) * d);
        int pvH = full ? Math.min((int) (290 * d), benchPx - (int) (150 * d))
                       : Math.min(benchPx - (int) (84 * d), (int) (pvW * 0.95f));
        if (pvH < (int) (70 * d)) pvH = (int) (70 * d);

        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(full ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        if (preview.getParent() instanceof ViewGroup) {
            ((ViewGroup) preview.getParent()).removeView(preview);
        }
        left.addView(preview, new LinearLayout.LayoutParams(
                full ? ViewGroup.LayoutParams.MATCH_PARENT : pvW, pvH));
        // The bar needs its width up front: left to MATCH_PARENT inside a wrapping column it was measured one
        // row tall at the full screen width, and the zoom controls on the rows below were cut off.
        int barW = full ? ViewGroup.LayoutParams.MATCH_PARENT : pvW;
        left.addView(buildOnionBar(d, barW), new LinearLayout.LayoutParams(barW, ViewGroup.LayoutParams.WRAP_CONTENT));
        cols.addView(left, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        int cell = currentCell();
        right.addView(buildAlignGroup(cell));
        // Sequence spans beneath both ONLY while Alignment is open; collapse Alignment and it
        // moves up into the space that just freed, instead of leaving a black rectangle.
        boolean alignOpen = openGroups.contains("align");
        if (!alignOpen) right.addView(buildSeqGroup());
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                full ? ViewGroup.LayoutParams.MATCH_PARENT : 0,
                ViewGroup.LayoutParams.WRAP_CONTENT, full ? 0f : 1f);
        rLp.leftMargin = full ? 0 : (int) (7 * d);
        cols.addView(right, rLp);

        benchBody.addView(cols);
        if (alignOpen) benchBody.addView(buildSeqGroup());
    }

    @NonNull
    private View buildOnionBar(float d, int width) {
        // No header on this row: the label would cost as much as the content.
        FlowLayout bar = new FlowLayout(this);
        bar.setPadding(0, (int) (4 * d), 0, 0);
        onionToggle = ichip("onion");
        onionToggle.setOnClickListener(v -> {
            onionMode = !onionMode;
            syncOnion();
            preview.invalidate();
        });
        bar.addView(onionToggle);

        // The colour IS the control: slide a pill to change how many ghosts that side
        // shows, tap it to choose what colour they come out. Two buttons instead of two
        // swatches plus two number fields.
        pastPill = onionPill(true);
        futurePill = onionPill(false);
        bar.addView(pastPill);
        bar.addView(futurePill);

        // P058: pin the frame you are on as a faint ghost under every other frame; press again on it to let go.
        pinToggle = ichip("cross");
        pinToggle.setContentDescription(getString(R.string.spritelab_onion_pin));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(pinToggle, getString(R.string.hover_spritelab_onion_pin));
        pinToggle.setOnClickListener(v -> {
            pauseForEdit();
            int now = gridView.getSelectedCell();
            sheet.setOnionAnchor(OnionAnchor.toggle(sheet.getOnionAnchor(), now));
            markDirty();
            syncOnion();
            preview.invalidate();
            JoyToast.done(this, sheet.getOnionAnchor() >= 0
                    ? getString(R.string.spritelab_onion_pinned, sheet.getOnionAnchor() + 1)
                    : getString(R.string.spritelab_onion_unpinned), Toast.LENGTH_SHORT).show();
        });
        bar.addView(pinToggle);

        bar.addView(num("", null, () -> onionStrength * 100f,
                v -> {
                    onionStrength = Math.max(0.05f, Math.min(1f, v / 100f));
                    preview.invalidate();
                }, 5f, true, "%"));

        addZoomControls(bar);

        // One button for the ground behind the art: tap cycles it, hold lists it.
        bgSwatch = new BgSwatch(this);
        bgSwatch.setContentDescription(getString(R.string.spritelab_preview_background));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(bgSwatch, "Preview background: tap to change it, hold to pick");
        bgSwatch.setOnClickListener(v -> {
            previewBg = (previewBg + 1) % BG_NAMES.length;
            bgSwatch.invalidate();
            preview.invalidate();
        });
        bgSwatch.setOnLongClickListener(v -> {
            StudioDialog.builder(this).kind(DialogKind.SETTING_LIST)
                    .setTitle(getString(R.string.spritelab_preview_background))
                    .setItems(BG_NAMES, (dl, which) -> {
                        previewBg = which;
                        bgSwatch.invalidate();
                        preview.invalidate();
                    })
                    .show();
            return true;
        });
        bar.addView(bgSwatch, new ViewGroup.LayoutParams((int) (26 * d), (int) (26 * d)));

        syncOnion();
        return bar;
    }

    /**
     * Preview zoom: minus, the readout (tap = Fit), plus, and a Move chip that turns one-finger
     * drag into panning. The view's own zoom is a way to LOOK; it never touches the art or export.
     */
    private void addZoomControls(@NonNull FlowLayout bar) {
        TextView out = chip("\u2212");
        TextView readout = chip(preview.zoomState().label());
        TextView in = chip("+");
        TextView hand = chip("Move");
        androidx.appcompat.widget.TooltipCompat.setTooltipText(out, getString(R.string.sprite_zoom_out));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(in, getString(R.string.sprite_zoom_in));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(readout,
                getString(R.string.sprite_zoom_readout_hint));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(hand,
                getString(R.string.sprite_zoom_pan_hint));
        out.setContentDescription(getString(R.string.sprite_zoom_out));
        in.setContentDescription(getString(R.string.sprite_zoom_in));
        readout.setContentDescription(getString(R.string.sprite_zoom_fit));
        hand.setContentDescription(getString(R.string.sprite_zoom_pan));
        Runnable sync = () -> {
            readout.setText(preview.zoomState().label());
            tintToggle(hand, preview.panMode, SpriteTheme.ACCENT_VIEW);
            preview.invalidate();
        };
        out.setOnClickListener(v -> { preview.zoomState().stepOut(); preview.clampZoomPan(); sync.run(); });
        in.setOnClickListener(v -> {
            preview.zoomState().stepIn();
            preview.clampZoomPan();
            sync.run();
        });
        readout.setOnClickListener(v -> { preview.zoomState().fit(); sync.run(); });
        hand.setOnClickListener(v -> { preview.panMode = !preview.panMode; sync.run(); });
        preview.onZoomChanged = sync;
        bar.addView(out);
        bar.addView(readout);
        bar.addView(in);
        bar.addView(hand);
        sync.run();
    }

    /**
     * One side's ghosts. Sliding changes how many; tapping picks the colour they draw in.
     *
     * <p>When onion skin is off the pills go plain grey rather than a wash of their own
     * colour: a half-opaque control is a lie about whether it is on.</p>
     */
    @NonNull
    private TextView onionPill(boolean past) {
        final float d = density();
        TextView pill = chip("0");
        pill.setTypeface(Typeface.DEFAULT_BOLD); androidx.appcompat.widget.TooltipCompat.setTooltipText(pill, getString(past ? R.string.hover_sprite_onion_past : R.string.hover_sprite_onion_future));
        pill.setPadding((int) (9 * d), (int) (5 * d), (int) (9 * d), (int) (5 * d));
        pill.setOnTouchListener(new View.OnTouchListener() {
            // Same finger maths as every number pill: up or right for more ghosts, both axes.
            final ValueScrub scrub = new ValueScrub(13 * d,
                    android.view.ViewConfiguration.get(SpriteSheetEditorActivity.this).getScaledTouchSlop());
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        scrub.down(e.getRawX(), e.getRawY());
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        scrubStarted();
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                        int steps = scrub.move(e.getRawX(), e.getRawY());
                        if (steps != 0) {
                            if (past) onionPast = Math.max(0, Math.min(6, onionPast + steps));
                            else onionFuture = Math.max(0, Math.min(6, onionFuture + steps));
                            syncOnion();
                            preview.invalidate();
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        boolean wasDrag = scrub.dragged();
                        scrub.up();
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(false);
                        }
                        scrubEnded();
                        if (!wasDrag && e.getActionMasked() == MotionEvent.ACTION_UP) showGhostSwatch(past);
                        return true;
                    }
                    default:
                        return true;
                }
            }
        });
        SpriteAccess.counter(pill, getString(past ? R.string.sprite_access_ghosts_earlier : R.string.sprite_access_ghosts_later), 6,
                () -> past ? onionPast : onionFuture, n -> {
                    if (past) onionPast = n; else onionFuture = n;
                    syncOnion();
                    preview.invalidate();
                }, () -> showGhostSwatch(past));
        return pill;
    }

    /** Keep the three onion controls telling the same story. */
    private void syncOnion() {
        if (onionToggle != null) tintToggle(onionToggle, onionMode, SpriteTheme.ACCENT_VIEW);
        if (pinToggle != null) tintToggle(pinToggle, sheet != null && sheet.getOnionAnchor() >= 0, SpriteTheme.ACCENT_CLIPS);
        if (pastPill != null) {
            pastPill.setText(String.valueOf(onionPast));
            tintToggle(pastPill, onionMode && onionPast > 0, onionPastColour);
        }
        if (futurePill != null) {
            futurePill.setText(String.valueOf(onionFuture));
            tintToggle(futurePill, onionMode && onionFuture > 0, onionFutureColour);
        }
    }

    /** The ghost colours on offer. State colours first, because those are the defaults. */
    private static final int[] SWATCHES = {
            SpriteTheme.LIVE, SpriteTheme.SELECTED, SpriteTheme.ACCENT_GRID,
            SpriteTheme.ACCENT_OUT, SpriteTheme.ACCENT_VIEW, SpriteTheme.ACCENT_CELL,
            Studio.INK, Studio.DANGER};

    private void showGhostSwatch(boolean past) {
        float d = density();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        int pad = (int) (16 * d);
        row.setPadding(pad, pad, pad, pad);
        final androidx.appcompat.app.AlertDialog dlg = StudioDialog.builder(this).kind(DialogKind.PICKER_GRID)
                .setTitle(past ? "Past ghosts" : "Future ghosts")
                .setView(row)
                .setNegativeButton(R.string.btn_close, null)
                .create();
        for (int c : SWATCHES) {
            final int colour = c;
            View sw = new View(this);
            sw.setBackground(pillBg(colour, SpriteTheme.LINE, d));
            String ghostWhat = past ? "Set the past ghost colour" : "Set the future ghost colour";
            sw.setContentDescription(ghostWhat);
            androidx.appcompat.widget.TooltipCompat.setTooltipText(sw, ghostWhat);
            sw.setOnClickListener(v -> {
                if (past) onionPastColour = colour; else onionFutureColour = colour;
                syncOnion();
                preview.invalidate();
                dlg.dismiss();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    (int) (34 * d), (int) (34 * d));
            lp.leftMargin = (int) (4 * d);
            row.addView(sw, lp);
        }
        dlg.show();
    }

    // ── the ground behind the art ────────────────────────────────────────

    /** The eight preview grounds, in the order the swatch cycles them. */
    static final String[] BG_NAMES = {"Checker", "Dotted grid", "Black", "White",
            "Zinc", "Cyan", "Magenta", "Green"};
    /** Flat fills for the ones that are just a colour; the first two are patterns. */
    private static final int[] BG_FLAT = {0, 0, Studio.GROUND, Studio.INK, Studio.PANEL,
            Studio.ARMED, Studio.DANGER, Studio.GO};

    /**
     * Paint one of the preview grounds into {@code r}.
     *
     * <p>The little swatch and the big preview call this same method, so the button can
     * never lie about what you are about to get.</p>
     */
    static void drawBg(@NonNull Canvas c, @NonNull RectF r, int which, float d,
                       @NonNull Paint p) {
        int idx = Math.max(0, Math.min(BG_FLAT.length - 1, which));
        p.setColorFilter(null);
        p.setStyle(Paint.Style.FILL);
        int save = c.save();
        c.clipRect(r);
        if (idx == 0) {
            float sq = 7.5f * d;
            p.setColor(Studio.RAISED);
            c.drawRect(r, p);
            p.setColor(Studio.OFF);
            int row = 0;
            for (float y = r.top; y < r.bottom; y += sq, row++) {
                for (int col = row & 1; ; col += 2) {
                    float x = r.left + col * sq;
                    if (x >= r.right) break;
                    c.drawRect(x, y, Math.min(x + sq, r.right), Math.min(y + sq, r.bottom), p);
                }
            }
        } else if (idx == 1) {
            p.setColor(Studio.SURFACE);
            c.drawRect(r, p);
            p.setColor(Studio.OFF);
            float pitch = 11 * d;
            for (float y = r.top + pitch / 2; y < r.bottom; y += pitch) {
                for (float x = r.left + pitch / 2; x < r.right; x += pitch) {
                    c.drawCircle(x, y, 1.2f * d, p);
                }
            }
        } else {
            p.setColor(BG_FLAT[idx]);
            c.drawRect(r, p);
        }
        c.restoreToCount(save);
    }

    /** A round button that IS the ground it selects. */
    private class BgSwatch extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final android.graphics.Path clip = new android.graphics.Path();

        BgSwatch(Context c) { super(c); }

        @Override protected void onDraw(Canvas canvas) {
            float d = density();
            r.set(0, 0, getWidth(), getHeight());
            float rad = Math.min(getWidth(), getHeight()) / 2f;
            int save = canvas.save();
            clip.reset();
            clip.addRoundRect(r, rad, rad, android.graphics.Path.Direction.CW);
            canvas.clipPath(clip);
            // A tighter pitch, so the pattern still reads at button size.
            drawBg(canvas, r, previewBg, d * 0.45f, p);
            canvas.restoreToCount(save);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * d);
            p.setColor(SpriteTheme.LINE);
            canvas.drawRoundRect(r, rad, rad, p);
        }
    }

    /**
     * Luminance, then a hue. The shape has to stay readable, so brightness survives and only
     * the colour is replaced; the 0.30 floor keeps dark art from disappearing into the ground
     * instead of reading as a ghost.
     */
    @NonNull
    private static Paint ghostPaint(int colour, int alpha) {
        float r = ((colour >> 16) & 0xFF) / 255f;
        float g = ((colour >> 8) & 0xFF) / 255f;
        float b = (colour & 0xFF) / 255f;
        float k = 0.70f;
        float[] m = {
                0.2126f * r * k, 0.7152f * r * k, 0.0722f * r * k, 0f, 0.30f * r * 255f,
                0.2126f * g * k, 0.7152f * g * k, 0.0722f * g * k, 0f, 0.30f * g * 255f,
                0.2126f * b * k, 0.7152f * b * k, 0.0722f * b * k, 0f, 0.30f * b * 255f,
                0f, 0f, 0f, 1f, 0f
        };
        Paint p = new Paint();
        p.setColorFilter(new android.graphics.ColorMatrixColorFilter(
                new android.graphics.ColorMatrix(m)));
        p.setAlpha(alpha);
        return p;
    }

    @NonNull
    private View buildAlignGroup(int cell) {
        String nm = sheet.cellName(cell);
        View g = group("align", SpriteTheme.ACCENT_ALIGN, "target", "Alignment",
                "cell " + cell + (nm == null || nm.isEmpty() ? "" : " · " + nm));
        alignSub = lastGroupSub;
        FlowLayout b = bodyOf(g);

        // LIVE, not captured. These used to hold a private copy of ONE cell's transform, taken
        // when the panel was built. Playback moves the frame without rebuilding anything, so
        // the slider showed one drawing's numbers and wrote them to another's. Reading the
        // current frame at the moment of the edit cannot drift.
        b.addView(num("x", "movex", () -> liveXf().dx,
                v -> editXf(x -> x.dx = v), 1f, true, ""));
        b.addView(num("y", "movey", () -> liveXf().dy,
                v -> editXf(x -> x.dy = v), 1f, true, ""));
        b.addView(num("scale", "scale", () -> liveXf().scale,
                v -> editXf(x -> x.scale = Math.max(0.05f, v)), 0.05f, false, "×"));
        b.addView(num("rot", "rot", () -> liveXf().rot,
                v -> editXf(x -> x.rot = v), 5f, true, "°"));

        TextView centre = ichip("wand", "Auto-centre");
        tintLit(centre, true, SpriteTheme.ACCENT_ALIGN);
        centre.setOnClickListener(v -> { autoCentre(false); showSection("play"); });
        b.addView(centre);
        TextView feet = chip("Plant feet");
        feet.setOnClickListener(v -> { autoCentre(true); showSection("play"); });
        b.addView(feet);
        TextView reset = chip("Reset");
        reset.setOnClickListener(v -> {
            pauseForEdit();
            sheet.setCellTransform(currentCell(), null);
            markDirty(); refreshArt(); showSection("play");
        });
        b.addView(reset);
        TextView resetAll = chip("Reset all");
        resetAll.setOnClickListener(v -> {
            sheet.getCellTransforms().clear(); markDirty(); refreshArt(); showSection("play");
        });
        b.addView(resetAll);

        // Line every frame up against THIS one, rather than against the pivot. Auto-centre is
        // right when the sheet has no reference frame; this is right when it has one and you
        // have already got that frame where you want it.
        TextView match = chip("Match");
        match.setOnClickListener(v -> matchToCurrent());
        b.addView(match);

        // The same nudge on every frame. Useful the moment you discover the whole sheet sits
        // six pixels left, which is most AI-generated sheets.
        TextView copyAll = chip("Copy to all");
        copyAll.setOnClickListener(v -> copyXfToAll());
        b.addView(copyAll);

        // Numbers, not an automatic fix. Sometimes the drift IS the animation.
        TextView drift = chip("Drift\u2026");
        drift.setOnClickListener(v -> showDrift());
        b.addView(drift);

        // The pivot everything else measures against: auto-centre, rotation and the bake all
        // use it, so it belongs beside them rather than buried in the slicing controls.
        b.addView(num("piv x", null, () -> sheet.getPivotX() * 100f,
                v -> { sheet.setPivot(v / 100f, sheet.getPivotY()); markDirty(); refreshArt(); },
                5f, true, "%"));
        b.addView(num("piv y", null, () -> sheet.getPivotY() * 100f,
                v -> { sheet.setPivot(sheet.getPivotX(), v / 100f); markDirty(); refreshArt(); },
                5f, true, "%"));
        return g;
    }

    /**
     * The frames these bulk tools act on: the roll if there is one, otherwise the whole sheet.
     *
     * <p>Shared so auto-centre, match, copy-to-all and drift can never disagree about what
     * "every frame" means — which they would, written four times.</p>
     */
    @NonNull
    private java.util.List<Integer> alignTargets() {
        java.util.List<Integer> cells = new java.util.ArrayList<>();
        if (!labSeq.isEmpty()) { for (int[] f : labSeq) if (!cells.contains(f[0])) cells.add(f[0]); }
        else for (int i = 0; i < sheet.cellCount(); i++) cells.add(i);
        return cells;
    }

    /** Every frame's ink box, measured once, keyed by cell. Empty cells are simply absent. */
    @NonNull
    private java.util.Map<Integer, float[]> inkBoxes(@NonNull java.util.List<Integer> cells) {
        java.util.Map<Integer, float[]> boxes = new java.util.LinkedHashMap<>();
        if (renderer == null) return boxes;
        android.graphics.Bitmap bmp = renderer.getBitmap();
        if (bmp == null || bmp.isRecycled()) return boxes;
        for (int c : cells) {
            float[] box = inkBox(bmp, c);
            if (box != null) boxes.put(c, box);
        }
        return boxes;
    }

    /**
     * Align every frame's ink to the CURRENT frame's ink.
     *
     * <p>The current frame is left exactly as it is — it is the reference, and a tool that
     * moved its own reference would be impossible to reason about.</p>
     */
    private void matchToCurrent() {
        if (renderer == null) { Toast.makeText(this, getString(R.string.spritelab_no_art_loaded), Toast.LENGTH_SHORT).show(); return; }
        android.graphics.Bitmap bmp = renderer.getBitmap();
        if (bmp == null || bmp.isRecycled()) return;
        float toSource = renderer.sourceWidth() / (float) Math.max(1, bmp.getWidth());
        pauseForEdit();
        final int ref = currentCell();
        float[] target = inkBox(bmp, ref);
        if (target == null) {
            JoyToast.warn(this, getString(R.string.spritelab_this_frame_is_empty),
                    Toast.LENGTH_LONG).show();
            return;
        }
        float tx = (target[0] + target[2]) * 0.5f, ty = (target[1] + target[3]) * 0.5f;
        java.util.Map<Integer, float[]> boxes = inkBoxes(alignTargets());
        // Both boxes are measured on the untouched sheet picture, so a cell's offset is the gap between
        // the two inks plus wherever the reference frame itself has been moved to. Adding the gap to the
        // cell's old offset moved every frame again on a second press.
        SpriteSheet.CellXf refXf = sheet.cellTransform(ref);
        float refDx = refXf == null ? 0f : refXf.dx, refDy = refXf == null ? 0f : refXf.dy;
        int n = 0;
        for (java.util.Map.Entry<Integer, float[]> e : boxes.entrySet()) {
            int c = e.getKey();
            if (c == ref) continue;
            float[] box = e.getValue();
            SpriteSheet.CellXf t = sheet.cellTransform(c);
            SpriteSheet.CellXf xf = t == null ? new SpriteSheet.CellXf() : t.copy();
            xf.dx = (tx - (box[0] + box[2]) * 0.5f) * toSource + refDx;
            xf.dy = (ty - (box[1] + box[3]) * 0.5f) * toSource + refDy;
            sheet.setCellTransform(c, xf);
            n++;
        }
        markDirty();
        refreshArt();
        syncAlign();
        JoyToast.done(this, n == 0 ? "Nothing else to match"
                : n + " frames matched to cell " + ref, Toast.LENGTH_SHORT).show();
    }

    /** Put THIS frame's alignment on every frame. One press, one undo step. */
    private void copyXfToAll() {
        pauseForEdit();
        final int from = currentCell();
        SpriteSheet.CellXf src = sheet.cellTransform(from);
        int n = 0;
        for (int c : alignTargets()) {
            if (c == from) continue;
            sheet.setCellTransform(c, src == null ? null : src.copy());
            n++;
        }
        markDirty();
        refreshArt();
        syncAlign();
        JoyToast.done(this, src == null
                ? "Cleared the alignment on " + n + " frames"
                : "Copied cell " + from + " alignment to " + n + " frames",
                Toast.LENGTH_SHORT).show();
    }

    /**
     * Show the drift as NUMBERS rather than fixing it.
     *
     * <p>Auto-centre is the right answer when a sheet wobbles by accident. Sometimes the wobble
     * IS the animation, and then what you want is to see how far each frame sits from the rest
     * and decide yourself. This reports and changes nothing — with auto-centre one tap away for
     * when the numbers tell you it was an accident after all.</p>
     */
    private void showDrift() {
        java.util.List<Integer> cells = alignTargets();
        java.util.Map<Integer, float[]> boxes = inkBoxes(cells);
        if (boxes.isEmpty()) {
            JoyToast.warn(this, getString(R.string.spritelab_no_ink_to_measure), Toast.LENGTH_SHORT).show();
            return;
        }
        float sx = 0, sy = 0;
        for (float[] b : boxes.values()) {
            sx += (b[0] + b[2]) * 0.5f;
            sy += (b[1] + b[3]) * 0.5f;
        }
        float ax = sx / boxes.size(), ay = sy / boxes.size();
        StringBuilder sb = new StringBuilder();
        sb.append("How far each frame sits from the average, in cell pixels.\n")
          .append("Positive x is right, positive y is down.\n\n");
        float worst = 0; int worstCell = -1;
        for (java.util.Map.Entry<Integer, float[]> e : boxes.entrySet()) {
            float[] b = e.getValue();
            float dx = (b[0] + b[2]) * 0.5f - ax, dy = (b[1] + b[3]) * 0.5f - ay;
            float mag = (float) Math.hypot(dx, dy);
            if (mag > worst) { worst = mag; worstCell = e.getKey(); }
            String nm = sheet.cellName(e.getKey());
            sb.append(String.format(java.util.Locale.US, "cell %-3d  x %+5.0f  y %+5.0f",
                    e.getKey(), dx, dy));
            if (nm != null && !nm.isEmpty()) sb.append("   ").append(nm);
            sb.append('\n');
        }
        for (int c : cells) {
            if (!boxes.containsKey(c)) sb.append("cell ").append(c).append("   empty\n");
        }
        if (worstCell >= 0) {
            sb.append("\nFurthest out: cell ").append(worstCell)
              .append(", about ").append(Math.round(worst)).append(" px from the average.");
        }
        TextView t = new TextView(this);
        t.setText(sb.toString());
        t.setTextSize(12f);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextColor(SpriteTheme.INK);
        int pad = (int) (18 * density());
        t.setPadding(pad, pad, pad, pad);
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(t);
        StudioDialog.builder(this).kind(DialogKind.PICKER_GRID)
                .setTitle(getString(R.string.spritelab_drift))
                .setView(sv)
                .setPositiveButton(R.string.btn_close, null)
                .setNeutralButton(R.string.btn_autocentre_it, (d, w) -> autoCentre(false))
                .show();
    }

    /**
     * Move the current frame by a drag on the preview.
     *
     * <p>Live and cheap: the art follows the finger and nothing rebuilds. The number pills catch
     * up in {@link #alignGestureEnded}, once, when the hand comes off.</p>
     */
    void nudgeCurrentCell(float ddx, float ddy) {
        pauseForEdit();
        int cell = currentCell();
        SpriteSheet.CellXf t = sheet.cellTransform(cell);
        SpriteSheet.CellXf xf = t == null ? new SpriteSheet.CellXf() : t.copy();
        xf.dx += ddx;
        xf.dy += ddy;
        sheet.setCellTransform(cell, xf);
        gestureStep();
        refreshArt();
    }

    /**
     * Twist the current frame.
     *
     * <p>The sibling of the pinch, and specified beside it (SPEC_20260910_SPRITELAB_UI §4).
     * Rotation is snapped to whole degrees because the readout shows whole degrees, and a HUD
     * that says 8° while the data says 8.4013° is a HUD you stop believing.</p>
     */
    void rotateCurrentCell(float degrees) {
        if (Math.abs(degrees) < 0.01f) return;
        pauseForEdit();
        int cell = currentCell();
        SpriteSheet.CellXf t = sheet.cellTransform(cell);
        SpriteSheet.CellXf xf = t == null ? new SpriteSheet.CellXf() : t.copy();
        float r = xf.rot + degrees;
        while (r >= 360f) r -= 360f;
        while (r < 0f) r += 360f;
        xf.rot = Math.round(r);
        sheet.setCellTransform(cell, xf);
        gestureStep();
        refreshArt();
    }

    /** Pinch the current frame. */
    void scaleCurrentCell(float factor) {
        if (factor <= 0f || Math.abs(factor - 1f) < 1e-4f) return;
        pauseForEdit();
        int cell = currentCell();
        SpriteSheet.CellXf t = sheet.cellTransform(cell);
        SpriteSheet.CellXf xf = t == null ? new SpriteSheet.CellXf() : t.copy();
        xf.scale = Math.max(0.05f, Math.min(8f, xf.scale * factor));
        sheet.setCellTransform(cell, xf);
        gestureStep();
        refreshArt();
    }

    /** The hand came off the preview: let the numbers show what the drag did. */
    void alignGestureEnded() {
        closeGestureStep();
        if ("play".equals(labSection)) showSection("play");
    }

    /** The hand is off the preview: the next edit opens a step of its own. */
    void closeGestureStep() {
        if (!gestureOpen) return;
        gestureOpen = false;
        burstMs = 600;
    }

    private boolean gestureOpen;

    /**
     * A drag, twist or pinch on the preview: ONE undo step from touch to lift, however long the
     * hand pauses (before 11-24 a pause of 0.6 s split it in two), and never folded into the
     * edit before it.
     */
    private void gestureStep() {
        if (!gestureOpen) {
            gestureOpen = true;
            burstMs = 0;                  // the first move always opens a new step...
            markDirty();
            burstMs = Integer.MAX_VALUE;  // ...and every later one folds into it until lift
            return;
        }
        markDirty();
    }

    private interface XfEdit { void apply(@NonNull SpriteSheet.CellXf xf); }

    private TextView alignSub;

    /** The CURRENT frame's transform, read fresh, as a copy nobody can mutate behind us. */
    @NonNull
    private SpriteSheet.CellXf liveXf() {
        SpriteSheet.CellXf t = sheet.cellTransform(currentCell());
        return t == null ? new SpriteSheet.CellXf() : t.copy();
    }

    /**
     * Edit the CURRENT frame's transform.
     *
     * <p>Both the cell and its values are read at the moment of the edit. A captured copy is
     * how a slider ends up moving a drawing you stopped looking at three frames ago.</p>
     */
    private void editXf(@NonNull XfEdit edit) {
        pauseForEdit();
        int cell = currentCell();
        SpriteSheet.CellXf t = sheet.cellTransform(cell);
        SpriteSheet.CellXf xf = t == null ? new SpriteSheet.CellXf() : t.copy();
        edit.apply(xf);
        sheet.setCellTransform(cell, xf);
        markDirty();
        refreshArt();
        syncAlign();
    }

    /**
     * Bring the alignment panel up to date WITHOUT rebuilding it.
     *
     * <p>Called on every playback frame and every scrub move, so it has to stay cheap: one
     * label and a handful of setText. Rebuilding the bench thirty times a second is not an
     * option, and leaving the panel showing the previous frame's numbers is what started all
     * of this.</p>
     */
    private void syncAlign() {
        if (alignSub != null) {
            int cell = currentCell();
            String nm = sheet.cellName(cell);
            alignSub.setText(alignSub.getContext().getString(com.fadcam.R.string.jw_align_cell, cell)
                    + (nm == null || nm.isEmpty() ? "" : " - " + nm));
        }
        for (Runnable r : stepperSyncs) r.run();
    }
    private void refreshArt() {
        gridView.refresh();
        preview.invalidate();
        // Repaint the roll, do not rebuild it. A nudge changes how the frames LOOK, not which
        // frames they are, and building forty chips per drag tick is how a slider feels broken.
        invalidateFilm();
    }

    /** Repaint every thumbnail in the film strip in place. */
    private void invalidateFilm() {
        for (View chip : filmBoxes) invalidateTree(chip);
    }

    private static void invalidateTree(@NonNull View v) {
        v.invalidate();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) invalidateTree(g.getChildAt(i));
        }
    }

    @NonNull
    private View buildSeqGroup() {
        View g = group("seq", SpriteTheme.ACCENT_SEQ, "layers", "Sequence",
                labSeq.size() + " frames");
        FlowLayout b = bodyOf(g);
        TextView add = ichip("plus", "this cell");
        add.setOnClickListener(v -> {
            labSeq.add(new int[]{currentCell(), 1});
            noteChange();
            rebuildFilm();
            focusRoll(labSeq.size() - 1, true);
        });
        b.addView(add);

        // "Add all, and go." The mockup drew this button and never said what it did; beside
        // Add all, with a transport right below, this is the only reading that is not just one
        // of the other two buttons. One press, one undo step, and the toast says what happened.
        TextView playAll = chip("Play all");
        playAll.setOnClickListener(v -> {
            newStep();
            fillRoll();
            noteChange();
            rebuildFilm();
            focusRoll(0, true);
            if (preview != null && !preview.isPlaying()) togglePlay();
            JoyToast.makeText(this, getString(com.fadcam.R.string.sprite_playing_all, labSeq.size()),
                    Toast.LENGTH_SHORT).show();
        });
        b.addView(playAll);

        // Name the roll BEFORE saving it, so Save clip has something to offer and you are not
        // naming an animation in a dialog that has already hidden it.
        TextView nameRoll = ichip("tag", rollName == null || rollName.isEmpty()
                ? "Name\u2026" : rollName);
        nameRoll.setOnClickListener(v -> {
            final EditText in = new EditText(this);
            in.setSingleLine(true);
            in.setText(rollName == null ? "" : rollName);
            in.setSelectAllOnFocus(true);
            StudioDialog.builder(this).kind(DialogKind.NAME)
                    .setTitle(getString(R.string.spritelab_name_this_sequence))
                    .setView(in)
                    .setPositiveButton(R.string.btn_set, (dl, w) -> {
                        rollName = in.getText().toString().trim();
                        scheduleDraftSave();
                        showSection("play");
                    })
                    .setNegativeButton(R.string.btn_cancel, null)
                    .show();
        });
        b.addView(nameRoll);

        TextView all = chip("Add all");
        all.setOnClickListener(v -> {
            newStep();
            fillRoll();
            noteChange();
            rebuildFilm();
            focusRoll(0, true);
        });
        b.addView(all);
        TextView holdUp = chip("Hold +");
        holdUp.setOnClickListener(v -> { bumpHold(+1); });
        b.addView(holdUp);
        TextView holdDn = chip("Hold −");
        holdDn.setOnClickListener(v -> { bumpHold(-1); });
        b.addView(holdDn);
        TextView clear = chip("Clear");
        clear.setOnClickListener(v -> {
            newStep();
            labSeq.clear();
            labCur = 0;
            labHold = 0;
            noteChange();
            rebuildFilm();
            // No roll left, so the grid selection is the current frame again. Point everything
            // at it rather than leaving the preview on a frame that no longer exists anywhere.
            focusCell(Math.max(0, gridView.getSelectedCell()), true);
        });
        b.addView(clear);
        TextView saveClip = ichip("clips", "Save clip");
        tintLit(saveClip, true, SpriteTheme.ACCENT_SEQ);
        saveClip.setOnClickListener(v -> saveLabClip());
        b.addView(saveClip);
        return g;
    }

    private void bumpHold(int delta) {
        if (labSeq.isEmpty()) return;
        pauseForEdit();
        int[] f = labSeq.get(Math.max(0, Math.min(labSeq.size() - 1, labCur)));
        f[1] = Math.max(1, Math.min(16, f[1] + delta));
        noteChange();
        rebuildFilm();
        if (scrubBar != null) scrubBar.invalidate();
    }

    /** The roll becomes a named animation on the sheet — which is what the drawer reads back. */
    private void saveLabClip() {
        if (labSeq.size() < 1) {
            JoyToast.selectFirst(this, getString(R.string.spritelab_tap_cells_to_build), Toast.LENGTH_SHORT).show();
            return;
        }
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(rollName == null || rollName.isEmpty()
                ? "clip" + (sheet.getPresets().size() + 1) : rollName);
        StudioDialog.builder(this).kind(DialogKind.NAME)
                .setTitle(getString(R.string.spritelab_name_this_animation))
                .setView(input)
                .setPositiveButton(R.string.btn_save, (dl, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) name = "clip" + (sheet.getPresets().size() + 1);
                    SpriteSheet.Preset pr = new SpriteSheet.Preset(
                            java.util.UUID.randomUUID().toString(), name);
                    pr.type = labWrap;
                    pr.fps = sheet.getFps();
                    for (int[] f : labSeq) {
                        pr.frames.add(f[0]);
                        pr.weights.add(Math.max(1, f[1]));
                    }
                    sheet.getPresets().add(pr);
                    markDirty();
                    JoyToast.done(this, "“" + pr.name + "” saved · "
                            + pr.frames.size() + " frames", Toast.LENGTH_SHORT).show();
                    showSection("clips");
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    // ── CLIPS ────────────────────────────────────────────────────────────
    /** The id of the clip whose frames the grid is lighting, or null. */
    @Nullable private String pickedClip;

    // ── rearranging the shelf ────────────────────────────────────────────

    @Nullable private FlowLayout clipShelf;
    private int clipDragFrom = -1;
    private int clipDropAt = -1;
    @Nullable private View clipDragView;
    private float clipDragStartX, clipDragStartY;

    private void beginClipDrag(int index, @NonNull View chip) {
        clipDragFrom = index;
        clipDropAt = index;
        clipDragView = chip;
        int[] at = new int[2];
        chip.getLocationOnScreen(at);
        clipDragStartX = at[0] + chip.getWidth() / 2f;
        clipDragStartY = at[1] + chip.getHeight() / 2f;
        chip.setScaleX(1.12f);
        chip.setScaleY(1.12f);
        chip.setElevation(12 * density());
        if (chip.getParent() != null) chip.getParent().requestDisallowInterceptTouchEvent(true);
        chip.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
    }

    private void moveClipDrag(float rawX, float rawY) {
        View chip = clipDragView;
        if (chip == null || clipShelf == null) return;
        chip.setTranslationX(rawX - clipDragStartX);
        chip.setTranslationY(rawY - clipDragStartY);
        clipDropAt = nearestClip(rawX, rawY);
    }

    /**
     * The chip whose centre is closest to the finger.
     *
     * <p>A wrapped shelf has no single line of gaps to fall between, so "nearest centre" is
     * both simpler than a 2D gap model and what the hand expects: you drop ON the one you want
     * to take the place of.</p>
     */
    private int nearestClip(float rawX, float rawY) {
        if (clipShelf == null) return clipDragFrom;
        int best = clipDragFrom;
        float bestD = Float.MAX_VALUE;
        int[] at = new int[2];
        for (int i = 0; i < clipShelf.getChildCount(); i++) {
            View c = clipShelf.getChildAt(i);
            c.getLocationOnScreen(at);
            float cx = at[0] + c.getWidth() / 2f, cy = at[1] + c.getHeight() / 2f;
            // The lifted chip has moved with the finger; judge it by where it STARTED.
            if (i == clipDragFrom) { cx = clipDragStartX; cy = clipDragStartY; }
            float dx = cx - rawX, dy = cy - rawY;
            float d2 = dx * dx + dy * dy;
            if (d2 < bestD) { bestD = d2; best = i; }
        }
        return best;
    }

    private void endClipDrag(boolean commit) {
        View chip = clipDragView;
        int from = clipDragFrom, to = clipDropAt;
        clipDragFrom = -1;
        clipDropAt = -1;
        clipDragView = null;
        if (chip != null) {
            chip.setScaleX(1f); chip.setScaleY(1f);
            chip.setTranslationX(0); chip.setTranslationY(0);
            chip.setElevation(0f);
        }
        java.util.List<SpriteSheet.Preset> all = sheet.getPresets();
        if (!commit || from < 0 || to < 0 || from == to
                || from >= all.size() || to >= all.size()) return;
        all.add(to, all.remove(from));
        markDirty();
        showSection("clips");
    }

    private void buildClipsSection() {
        float d = density();
        if (sheet.getPresets().isEmpty()) {
            pickedClip = null;
            gridView.setRoll(labSeq);
            TextView empty = new TextView(this);
            empty.setText(getString(R.string.spritelab_no_animations_yet_build));
            empty.setTextColor(SpriteTheme.DIMMER);
            empty.setTextSize(11.5f);
            benchBody.addView(empty);
            return;
        }

        TextView hint = new TextView(this);
        hint.setText(getString(R.string.spritelab_tap_a_clip_to));
        hint.setTextColor(SpriteTheme.DIMMER);
        hint.setTextSize(10f);
        benchBody.addView(hint);

        FlowLayout shelf = new FlowLayout(this);
        shelf.setPadding(0, (int) (5 * d), 0, (int) (5 * d));
        clipShelf = shelf;
        SpriteSheet.Preset picked = null;
        for (int i = 0; i < sheet.getPresets().size(); i++) {
            final SpriteSheet.Preset pr = sheet.getPresets().get(i);
            boolean sel = pr.id.equals(pickedClip);
            if (sel) picked = pr;
            final int at = i;
            View chip = spriteChip(0, pr, pr.name, pr.frames.size() + "f \u00b7 "
                    + (int) (pr.fps > 0 ? pr.fps : sheet.getFps()) + "fps", 0, false, sel);
            chip.setOnClickListener(v -> {
                pickedClip = pr.id.equals(pickedClip) ? null : pr.id;
                showSection("clips");
            });
            // Same gesture as the roll: long-press lifts, then drag to a new place. The shelf
            // WRAPS, so the drop target is the nearest chip centre rather than a gap on a line.
            chip.setOnLongClickListener(v -> { beginClipDrag(at, chip); return true; });
            chip.setOnTouchListener((v, e) -> {
                if (clipDragFrom != at) return false;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_MOVE:
                        moveClipDrag(e.getRawX(), e.getRawY());
                        return true;
                    case MotionEvent.ACTION_UP:
                        endClipDrag(true);
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        endClipDrag(false);
                        return true;
                    default:
                        return false;
                }
            });
            shelf.addView(chip);
        }
        benchBody.addView(shelf);

        // A picked clip lights its own frames on the sheet, in its own order — which is the
        // fastest way to see what a clip actually is without loading it over your work.
        if (picked != null) {
            java.util.List<int[]> asRoll = new java.util.ArrayList<>();
            for (int k = 0; k < picked.frames.size(); k++) {
                asRoll.add(new int[]{picked.frames.get(k),
                        SequenceTiming.weightAt(picked.weights, k)});
            }
            gridView.setRoll(asRoll);

            final SpriteSheet.Preset pick = picked;
            // P057: the picked clip moving at a size you can judge it at (the chip above is the small one).
            ClipPreviewView big = new ClipPreviewView(this, pick, () -> renderer, sheet::getFps);
            big.setBackground(pillBg(SpriteTheme.CONTROL, SpriteTheme.LINE, d));
            big.setContentDescription(getString(R.string.spritelab_clip_preview, pick.name));
            androidx.appcompat.widget.TooltipCompat.setTooltipText(big, getString(R.string.hover_spritelab_clip_preview));
            LinearLayout.LayoutParams bigLp = new LinearLayout.LayoutParams((int) (140 * d), (int) (100 * d));
            bigLp.topMargin = (int) (4 * d);
            bigLp.bottomMargin = (int) (4 * d);
            benchBody.addView(big, bigLp);
            FlowLayout acts = new FlowLayout(this);
            TextView load = ichip("layers", "Load into sequence");
            tintLit(load, true, SpriteTheme.ACCENT_CLIPS);
            load.setOnClickListener(v -> {
                newStep();
                labSeq.clear();
                labSeq.addAll(asRoll);
                labCur = 0;
                labWrap = pick.type == null ? "loop" : pick.type;
                noteChange();
                syncWrap();
                pickedClip = null;
                rebuildFilm();
                labSection = "play";
                focusRoll(0, true);
            });
            acts.addView(load);

            TextView edit = ichip("tag", "Rename / retime");
            edit.setOnClickListener(v -> editPreset(pick));
            acts.addView(edit);

            acts.addView(gifChip(pick));
            acts.addView(studioChip(pick));

            TextView del = ichip("x", "Delete");
            del.setOnClickListener(v -> StudioDialog.danger(this).kind(DialogKind.DELETE)
                    .setTitle("Delete \u201c" + pick.name + "\u201d?")
                    .setPositiveButton(R.string.btn_delete, (dl, w) -> {
                        sheet.getPresets().remove(pick);
                        pickedClip = null;
                        markDirty();
                        showSection("clips");
                    })
                    .setNegativeButton(R.string.btn_cancel, null).show());
            acts.addView(del);
            benchBody.addView(acts);
        } else {
            gridView.setRoll(labSeq);
        }
    }

    /** W1-P057: a clip (null: the sequence in the strip) as a small moving GIF, for a message or another phone. */
    @NonNull
    private TextView gifChip(@Nullable SpriteSheet.Preset pick) {
        TextView gif = ichip("film", getString(R.string.spritelab_gif_share));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(gif, getString(R.string.hover_spritelab_gif_share));
        gif.setOnClickListener(v -> {
            if (renderer == null) {
                Toast.makeText(this, getString(R.string.spritelab_no_art_loaded), Toast.LENGTH_SHORT).show();
                return;
            }
            SpriteSheet.Preset p = pick != null ? pick : inHand();
            if (p == null) JoyToast.selectFirst(this, getString(R.string.spritelab_tap_cells_to_build), Toast.LENGTH_SHORT).show();
            else ClipGifShare.share(this, renderer, p, sheet.getFps());
        });
        return gif;
    }

    /** A clip (null: the sequence in the strip) as a layer of this sheet's project, and Studio opened on it. */
    @NonNull
    private TextView studioChip(@Nullable SpriteSheet.Preset pick) {
        TextView t = ichip("clips", getString(R.string.spritelab_use_in_studio));
        androidx.appcompat.widget.TooltipCompat.setTooltipText(t, getString(R.string.hover_spritelab_use_in_studio));
        t.setOnClickListener(v -> useInStudio(pick != null ? pick : inHand()));
        return t;
    }

    /** What the strip plays: the saved clip it matches, else a clip of its own (not in the sheet yet); an empty strip: the first clip, or null. */
    @Nullable
    private SpriteSheet.Preset inHand() {
        if (labSeq.isEmpty()) return sheet.getPresets().isEmpty() ? null : sheet.getPresets().get(0);
        takeName();
        SpriteSheet.Preset p = new SpriteSheet.Preset(UUID.randomUUID().toString(),
                rollName == null || rollName.isEmpty() ? sheet.getName() : rollName);
        p.type = labWrap;
        p.fps = sheet.getFps();
        for (int[] f : labSeq) {
            p.frames.add(f[0]);
            p.weights.add(Math.max(1, f[1]));
        }
        for (SpriteSheet.Preset have : sheet.getPresets()) {
            boolean same = have.frames.equals(p.frames) && labWrap.equals(have.type == null ? "loop" : have.type)
                    && (have.fps <= 0f || have.fps == p.fps);
            for (int i = 0; same && i < p.frames.size(); i++)
                same = SequenceTiming.weightAt(have.weights, i) == p.weights.get(i);
            if (same) return have;
        }
        return p;
    }

    private void useInStudio(@Nullable SpriteSheet.Preset clip) {
        if (renderer == null || clip == null || clip.frames.isEmpty()) {
            JoyToast.selectFirst(this, getString(R.string.spritelab_tap_cells_to_build), Toast.LENGTH_SHORT).show();
            return;
        }
        if (!com.fadcam.ui.library.OpenOnce.ok()) return;
        try {
            if (!sheet.getPresets().contains(clip)) {      // Studio plays the sheet's own clips: the strip becomes one
                sheet.getPresets().add(clip);
                markDirty();
            }
            if (!save(true)) throw new java.io.IOException("not saved");      // (the sheet is in the project from here)
            android.graphics.Rect cell = SpriteSheetRenderer.cellRectSource(sheet, clip.frames.get(0),
                    renderer.sourceWidth(), renderer.sourceHeight());
            if (SheetToStudio.place(project, storage.projectDir(project.getId()), sheet, clip,
                    Math.max(1, cell.width()), Math.max(1, cell.height())) && !save(true)) throw new java.io.IOException("not saved");
            // The Studio this Lab was opened from is still underneath: come back to it, never a second one on the same project.
            startActivity(new Intent(this, com.fadcam.ui.faditor.FaditorEditorActivity.class)
                    .putExtra(com.fadcam.ui.faditor.FaditorEditorActivity.EXTRA_PROJECT_ID, project.getId())
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (java.io.IOException | RuntimeException e) {
            com.fadcam.FLog.w("SpriteLab", "use in Studio failed", e);
            JoyToast.error(this, R.string.sprite_editor_save_failed, Toast.LENGTH_LONG).show();
        }
    }

    /** Name, cadence and wrap in ONE dialog — renaming a clip and retiming it are one thought. */
    private void editPreset(@NonNull SpriteSheet.Preset pr) {
        float d = density();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * d);
        box.setPadding(pad, pad, pad, 0);

        final EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setText(pr.name);
        box.addView(name);

        final TextView wrap = new TextView(this);
        wrap.setTextSize(13f);
        wrap.setPadding(0, pad / 2, 0, pad / 2);
        final String[] types = {"loop", "pingpong", "once"};
        final int[] idx = {java.util.Arrays.asList(types).indexOf(pr.type)};
        if (idx[0] < 0) idx[0] = 0;
        wrap.setText(wrap.getContext().getString(com.fadcam.R.string.jw_playback_tap_to_change, types[idx[0]]));
        wrap.setTextColor(SpriteTheme.SELECTED);
        wrap.setTooltipText(wrap.getContext().getString(com.fadcam.R.string.hover_sweep_spritesheeteditoractivity_wrap));
        wrap.setOnClickListener(v -> {
            idx[0] = (idx[0] + 1) % types.length;
            wrap.setText(wrap.getContext().getString(com.fadcam.R.string.jw_playback_tap_to_change, types[idx[0]]));
        });
        box.addView(wrap);

        final EditText fps = new EditText(this);
        fps.setSingleLine(true);
        fps.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        fps.setHint(getString(R.string.spritelab_fps));
        fps.setText(String.valueOf((int) (pr.fps > 0 ? pr.fps : sheet.getFps())));
        box.addView(fps);

        StudioDialog.builder(this).kind(DialogKind.PICKER_GRID)
                .setTitle(getString(R.string.spritelab_edit_clip))
                .setView(box)
                .setPositiveButton(R.string.btn_save, (dl, w) -> {
                    String n = name.getText().toString().trim();
                    if (!n.isEmpty()) pr.name = n;
                    pr.type = types[idx[0]];
                    try {
                        float f = (float) com.fadcam.ui.faditor.util.TypedNumber.parse(fps.getText().toString());
                        if (f > 0) pr.fps = Math.min(120f, f);
                    } catch (NumberFormatException ignored) { }
                    markDirty();
                    showSection("clips");
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    // ── EXPORT ───────────────────────────────────────────────────────────
    private void buildOutSection() {
        View send = group("send", SpriteTheme.ACCENT_OUT, "out", getString(R.string.spritelab_send_title),
                getString(R.string.spritelab_send_sub));
        bodyOf(send).addView(studioChip(null));
        bodyOf(send).addView(gifChip(null));
        benchBody.addView(send);

        View g = group("exp", SpriteTheme.ACCENT_OUT, "out", "Export",
                "sheet + .sprite.json");
        FlowLayout b = bodyOf(g);
        TextView ex = ichip("out", "Write .sprite.json");
        tintLit(ex, true, SpriteTheme.ACCENT_OUT);
        ex.setOnClickListener(v -> confirmSidecar());
        b.addView(ex);
        TextView im = chip("Import .sprite.json");
        im.setOnClickListener(v -> launched(sidecarImportLauncher, false, "application/json"));
        b.addView(im);
        TextView relink = chip("Relink art");
        relink.setOnClickListener(v -> pickPicture("image/*"));
        b.addView(relink);
        benchBody.addView(g);

        TextView note = new TextView(this);
        note.setText("Alignment is stored with the sheet, so nothing has to be baked here \u2014 "
                + "a nudge you make now travels into every project that uses this sheet.");
        note.setTextColor(SpriteTheme.DIMMER);
        note.setTextSize(10.5f);
        benchBody.addView(note);

        buildBakeGroup();
        buildJsonGroup();
        buildSheetsGroup();
    }

    // ── the project's sheets ─────────────────────────────────────────────

    /** Which sheet the Sheets group has selected, or null for none. */
    @Nullable private String pickedSheet;
    /** Every sheet removed on this screen, kept so each can be put back (a second removal used to
     *  overwrite the first, which then could never come back). Parallel lists: the sheet and the
     *  place it sat. */
    private final java.util.ArrayList<SpriteSheet> removedSheets = new java.util.ArrayList<>();
    private final java.util.ArrayList<Integer> removedAts = new java.util.ArrayList<>();

    /**
     * A row in the Sheets group: name, one line of truth, no picture.
     *
     * <p>Deliberately not {@link #spriteChip} — see the comment at its only call site.</p>
     */
    @NonNull
    private View sheetChip(@NonNull String name, @NonNull String sub, boolean open, boolean sel) {
        float d = density();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (7 * d);
        box.setPadding(pad, (int) (5 * d), pad, (int) (5 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(open ? SpriteTheme.LIVE : SpriteTheme.CONTROL);
        bg.setCornerRadius(9 * d);
        bg.setStroke((int) (2 * d), sel ? SpriteTheme.SELECTED : 0x00000000);
        box.setBackground(bg);

        TextView t = new TextView(this);
        t.setText(name);
        t.setTextSize(11f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Studio.INK);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(t);

        TextView s2 = new TextView(this);
        s2.setText(sub);
        s2.setTextSize(8.5f);
        s2.setTextColor(open ? Studio.SURFACE : SpriteTheme.DIMMER);
        s2.setMaxLines(1);
        box.addView(s2);
        return box;
    }

    /**
     * Every sprite sheet in this project, and what you can do to one.
     *
     * <p>Until now a sheet could be created — imported, baked, relinked — and never removed,
     * so a project accumulated them with no way to tidy up from inside the app. That is not a
     * tidiness nit: the only alternative was editing project.json by hand, which is exactly
     * the outside-the-app edit that has silently destroyed work in this repo before.</p>
     */
    private void buildSheetsGroup() {
        java.util.List<SpriteSheet> all = new java.util.ArrayList<>(project.getSpriteSheets());
        // A brand-new sheet is not in the project list until it is first saved, and leaving it
        // out made the panel claim "1 sheet" while you were editing a second one.
        if (project.spriteSheetById(sheet.getId()) == null) all.add(sheet);
        View g = group("sheets", SpriteTheme.ACCENT_CELL, "layers", "Sheets in this project",
                count(all.size(), "sheet"));
        FlowLayout b = bodyOf(g);

        for (SpriteSheet o : all) {
            final String id = o.getId();
            boolean isOpen = id.equals(sheet.getId());
            boolean sel = id.equals(pickedSheet);
            String sub = isOpen ? "open now"
                    : o.getSheetUri().isEmpty() ? "no art"
                    : o.cellCount() + " cells";
            if (!o.getBakedFrom().isEmpty() && !isOpen) {
                sub = "baked \u00b7 " + android.text.TextUtils.join(" + ", o.getBakedFrom());
            }
            // A sheet whose art has gone is the one you most want to find here, to relink it
            // or to remove it, and it is invisible otherwise: a sheet is just a row of numbers
            // until something tries to draw it.
            if (artIsMissing(o)) sub = "\u26a0 art is missing";
            // NO thumbnail. spriteChip draws through THIS activity's renderer, so every row
            // would show cell 0 of the sheet you already have open — you would be choosing
            // which sheet to delete from a list where all the pictures are the same and none
            // of them is the sheet in question. A name and a sub-line that are true beat a
            // picture that is false.
            View chip = sheetChip(o.getName(), sub, isOpen, sel);
            chip.setOnClickListener(v -> {
                pickedSheet = id.equals(pickedSheet) ? null : id;
                showSection("out");
            });
            b.addView(chip);
        }

        for (int ri = removedSheets.size() - 1; ri >= 0; ri--) {
            final SpriteSheet gone = removedSheets.get(ri);
            final int goneAt = removedAts.get(ri);
            TextView undo = ichip("undo", "Put \u201c" + gone.getName() + "\u201d back");
            tintLit(undo, true, SpriteTheme.WARN);
            undo.setOnClickListener(v -> {
                java.util.List<SpriteSheet> list = project.getSpriteSheets();
                int at = Math.max(0, Math.min(list.size(), goneAt));
                list.add(at, gone);
                int k = removedSheets.indexOf(gone);
                if (k >= 0) { removedSheets.remove(k); removedAts.remove(k); }
                markDirty();
                save(true);
                showSection("out");
            });
            b.addView(undo);
        }

        final SpriteSheet picked = pickedSheet == null ? null
                : project.spriteSheetById(pickedSheet);
        if (picked == null) {
            TextView hint = new TextView(this);
            hint.setText(getString(R.string.spritelab_tap_a_sheet_to));
            hint.setTextColor(SpriteTheme.DIMMER);
            hint.setTextSize(10f);
            b.addView(hint);
            benchBody.addView(g);
            return;
        }

        boolean isOpen = picked.getId().equals(sheet.getId());
        if (!isOpen) {
            TextView open = ichip("grid", "Open");
            tintLit(open, true, SpriteTheme.ACCENT_CELL);
            open.setOnClickListener(v -> openSheet(picked.getId()));
            b.addView(open);
        }

        TextView rename = ichip("tag", "Rename");
        rename.setOnClickListener(v -> renameSheet(picked));
        b.addView(rename);

        String why = sheetInUseReason(picked.getId());
        TextView del = ichip("trash", isOpen ? "Cannot remove the open sheet"
                : why != null ? "In use by " + why : "Remove");
        if (isOpen || why != null) {
            // Present but plainly refusing, with the reason ON the button. A control that is
            // simply missing makes you wonder whether you looked in the wrong place.
            final String reason = why;
            del.setOnClickListener(v -> Toast.makeText(this, isOpen
                    ? "Open a different sheet first, then remove this one."
                    : "Used by " + reason + ". Remove those first \u2014 taking the sheet away "
                      + "would leave them with nothing to draw.", Toast.LENGTH_LONG).show());
        } else {
            tintLit(del, true, SpriteTheme.LIVE);
            del.setOnClickListener(v -> confirmRemoveSheet(picked));
        }
        b.addView(del);

        benchBody.addView(g);
    }

    /**
     * Has this sheet's image gone?
     *
     * <p>Only ever answers TRUE when it is certain: a path it can resolve and check that is not
     * there. Anything it cannot resolve (a content:// grant, a scheme it does not know) is
     * reported as fine, because a false "missing" on good art would send someone relinking
     * something that never broke.</p>
     */
    private boolean artIsMissing(@NonNull SpriteSheet sh) {
        String uri = sh.getSheetUri();
        if (uri.isEmpty()) return false;              // "no art" is a different statement
        try {
            File dir = storage.projectDir(project.getId());
            android.net.Uri resolved =
                    com.fadcam.ui.faditor.project.AssetResolver.resolve(dir, uri);
            if (resolved == null || !"file".equals(resolved.getScheme())) return false;
            String path = resolved.getPath();
            return path != null && !new File(path).exists();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /**
     * Why this sheet cannot be removed, or null when nothing depends on it.
     *
     * <p><b>There are TWO stores of sheet ids, not one.</b> Sprites on the timeline carry one;
     * every PART of an avatar rig carries another, and the two never overlap — placing an
     * avatar copies each part's sheet into the project and places a single sprite pointing at
     * the neutral bake, so a part sheet has exactly zero timeline references. Counting only
     * sprites armed Remove on precisely the sheets a puppet is built from, and removing one
     * takes that body part out of the export with no error anywhere.</p>
     */
    @Nullable
    private String sheetInUseReason(@NonNull String sheetId) {
        int sprites = 0, parts = 0;
        java.util.Set<String> rigs = new java.util.LinkedHashSet<>();
        try {
            for (SpriteOverlayItem o : project.getTimeline().getSpriteOverlays()) {
                if (sheetId.equals(o.getSheetId())) sprites++;
            }
        } catch (RuntimeException ignored) {
            // A project with no timeline is not a reason to refuse to draw the panel.
        }
        try {
            for (com.fadcam.ui.faditor.avatar.AvatarRig r : project.getAvatarRigs()) {
                for (com.fadcam.ui.faditor.avatar.AvatarRig.Part p : r.getParts()) {
                    if (sheetId.equals(p.sheetId)) { parts++; rigs.add(r.getName()); }
                }
            }
        } catch (RuntimeException ignored) {
            // Same: an older project with no rigs still gets a working panel.
        }
        if (parts > 0) {
            return count(parts, "part") + " of "
                    + (rigs.size() == 1 ? "\u201c" + rigs.iterator().next() + "\u201d"
                                        : count(rigs.size(), "rig"));
        }
        if (sprites > 0) return count(sprites, "sprite") + " on the timeline";
        return null;
    }

    private void renameSheet(@NonNull SpriteSheet target) {
        final EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setText(target.getName());
        in.setSelectAllOnFocus(true);
        StudioDialog.builder(this).kind(DialogKind.NAME)
                .setTitle(getString(R.string.spritelab_rename_sheet))
                .setView(in)
                .setPositiveButton(R.string.btn_rename, (dl, w) -> {
                    String n = in.getText().toString().trim();
                    if (n.isEmpty()) return;
                    // The open sheet's name also lives in the top bar's field, which is what
                    // save() reads back — miss this and the rename is undone on the next save.
                    if (target.getId().equals(sheet.getId())) { nameSheet(n); nameField.setText(n); }
                    else target.setName(n);
                    markDirtyQuiet();   // a name is saved, but it is not an undo step
                    showSection("out");
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    private void confirmRemoveSheet(@NonNull SpriteSheet target) {
        StudioDialog.danger(this).kind(DialogKind.DELETE)
                .setTitle("Remove \u201c" + target.getName() + "\u201d?")
                .setMessage("It leaves this project's sheet list. The image file stays on disk, "
                        + "but the slicing, the names, the alignment and the animations on it "
                        + "go with it.\n\nYou can put it back while you are still on this "
                        + "screen. After that, only by re-importing and doing the work again.")
                .setPositiveButton(R.string.btn_remove, (dl, w) -> {
                    // NOT noteChange(). The undo snapshot holds the open sheet only, so an
                    // undo step here would light the button and then do nothing about the
                    // thing you actually asked to undo. Recovery is the chip below instead,
                    // which is visible and honest about how long it lasts.
                    java.util.List<SpriteSheet> all = project.getSpriteSheets();
                    removedAts.add(all.indexOf(target));
                    removedSheets.add(target);
                    all.remove(target);
                    pickedSheet = null;
                    markDirty();
                    save(true);
                    showSection("out");
                })
                .setNegativeButton(R.string.btn_keep, null)
                .show();
    }

    // ── bake ─────────────────────────────────────────────────────────────

    private int bakeCols = 8;
    private int bakePad = 2;
    /** How a source frame is fitted into a baked cell. Content-fit is the safe default. */
    @NonNull private SpriteBaker.Fit bakeFit = SpriteBaker.Fit.CONTENT;

    /** What this roll is called, if anything. Offered to Save clip so you name it once. */
    @Nullable private String rollName;
    private boolean bakeJpeg = false;
    /**
     * Sheets ADDED to the bake, beyond the one you are looking at.
     *
     * <p>Opt in, not opt out. The first cut excluded-by-exception, and in a four-sheet project
     * pressing Bake without touching anything merged all four — including, if one happened to
     * be an imported image sequence, several hundred frames. "Bake" must mean "bake this",
     * and merging must be something you asked for.</p>
     */
    private final java.util.Set<String> bakeInclude = new java.util.HashSet<>();
    /** The chip last tapped on the Bake rail: where a press-and-hold range starts. */
    @Nullable private String bakeAnchor;

    private void setBakeInclude(@NonNull java.util.Set<String> next) {
        bakeInclude.clear();
        bakeInclude.addAll(next);
    }

    /** The sheet you are looking at, plus whatever you added to it. */
    @NonNull
    private java.util.List<SpriteSheet> bakeSources() {
        java.util.List<SpriteSheet> out = new java.util.ArrayList<>();
        out.add(sheet);                                   // the open one always leads
        for (SpriteSheet o : project.getSpriteSheets()) {
            if (o.getId().equals(sheet.getId())) continue;
            if (o.getSheetUri().isEmpty()) continue;
            if (bakeInclude.contains(o.getId())) out.add(o);
        }
        return out;
    }

    /**
     * Flatten to a new sheet.
     *
     * <p>Alignment already travels as data, so this is NOT how you move work to the phone. It
     * is for the two things data cannot do: hand a finished sheet to something that is not Joy
     * Creator, and MERGE several sheets into one, which a single image URI cannot express.</p>
     */
    private void buildBakeGroup() {
        float d = density();
        java.util.List<SpriteSheet> srcs = bakeSources();
        int totalFrames = 0;
        for (SpriteSheet o : srcs) totalFrames += SpriteBaker.framesToBake(o).size();

        View g = group("bake", SpriteTheme.ACCENT_OUT, "grid", "Bake a new sheet",
                count(totalFrames, "frame") + (srcs.size() > 1
                        ? " \u00b7 " + count(srcs.size(), "sheet") : ""));
        FlowLayout b = bodyOf(g);

        // The rail: every sheet with art, lit when it is going into the bake. On the desktop
        // this is a load/unload/restore affair because loading costs a file picker; here the
        // sheets are already in the project, so include-or-not is the whole of it.
        java.util.List<SpriteSheet> others = new java.util.ArrayList<>();
        for (SpriteSheet o : project.getSpriteSheets()) {
            if (o.getId().equals(sheet.getId())) continue;
            if (!o.getSheetUri().isEmpty()) others.add(o);
        }
        if (!others.isEmpty()) {
            TextView lbl = new TextView(this);
            lbl.setText(getString(R.string.spritelab_merge_in));
            lbl.setTextSize(9.5f);
            lbl.setTextColor(SpriteTheme.DIMMER);
            b.addView(lbl);
            final java.util.List<String> railOrder = new java.util.ArrayList<>();
            for (SpriteSheet o : others) railOrder.add(o.getId());
            if (others.size() > 1) {
                TextView allChip = chip("All");
                allChip.setContentDescription(getString(R.string.sprite_merge_all_sheets));
                allChip.setOnClickListener(v -> {
                    setBakeInclude(SourceRail.all(railOrder));
                    showSection("out");
                });
                b.addView(allChip);
                TextView noneChip = chip("None");
                noneChip.setContentDescription(getString(R.string.sprite_merge_no_sheets));
                noneChip.setOnClickListener(v -> {
                    setBakeInclude(SourceRail.none());
                    showSection("out");
                });
                b.addView(noneChip);
            }
            for (SpriteSheet o : others) {
                final String id = o.getId();
                TextView c = chip(o.getName() + "  "
                        + SpriteBaker.framesToBake(o).size() + "f");
                tintToggle(c, bakeInclude.contains(id), SpriteTheme.ACCENT_CELL);
                c.setContentDescription(o.getName() + ". Tap to include or skip; press and hold to set every sheet"
                        + " from the last one you tapped.");
                c.setOnClickListener(v -> {
                    setBakeInclude(SourceRail.toggle(bakeInclude, id));
                    bakeAnchor = id;
                    showSection("out");
                });
                c.setOnLongClickListener(v -> {
                    setBakeInclude(SourceRail.range(railOrder, bakeAnchor, id,
                            SourceRail.rangeOn(bakeInclude, id), bakeInclude));
                    bakeAnchor = id;
                    showSection("out");
                    return true;
                });
                b.addView(c);
            }
        }

        b.addView(num("cols", null, () -> bakeCols,
                v -> bakeCols = Math.max(1, Math.min(32, Math.round(v))), 1f, true, ""));
        b.addView(num("pad", null, () -> bakePad,
                v -> bakePad = Math.max(0, Math.min(64, Math.round(v))), 1f, true, "px"));

        LinearLayout fitSeg = seg();
        TextView fitArt = segText("Fit to art");
        TextView fitCell = segText("Keep cell size");
        TextView fitFill = segText("Fill");
        Runnable syncFit = () -> {
            tintSeg(fitArt, bakeFit == SpriteBaker.Fit.CONTENT, SpriteTheme.ACCENT_OUT);
            tintSeg(fitCell, bakeFit == SpriteBaker.Fit.CELL, SpriteTheme.ACCENT_OUT);
            tintSeg(fitFill, bakeFit == SpriteBaker.Fit.FILL, SpriteTheme.ACCENT_OUT);
        };
        fitArt.setOnClickListener(v -> { bakeFit = SpriteBaker.Fit.CONTENT; syncFit.run(); });
        fitCell.setOnClickListener(v -> { bakeFit = SpriteBaker.Fit.CELL; syncFit.run(); });
        // Fill is the one that can lose part of the drawing, so it says so the first time you
        // arm it rather than after the bake, when the head is already gone.
        fitFill.setOnClickListener(v -> {
            bakeFit = SpriteBaker.Fit.FILL;
            syncFit.run();
            JoyToast.makeText(this, getString(R.string.spritelab_fill_crops_whatever_does),
                    Toast.LENGTH_LONG).show();
        });
        fitSeg.addView(fitArt); fitSeg.addView(fitCell); fitSeg.addView(fitFill);
        space(fitSeg, d, 1);
        syncFit.run();
        b.addView(fitSeg);

        LinearLayout fmtSeg = seg();
        TextView png = segText("PNG");
        TextView jpg = segText("JPG");
        Runnable syncFmt = () -> {
            tintSeg(png, !bakeJpeg, SpriteTheme.ACCENT_OUT);
            tintSeg(jpg, bakeJpeg, SpriteTheme.ACCENT_OUT);
        };
        png.setOnClickListener(v -> { bakeJpeg = false; syncFmt.run(); });
        jpg.setOnClickListener(v -> {
            bakeJpeg = true;
            syncFmt.run();
            JoyToast.warn(this, getString(R.string.spritelab_jpg_has_no_transparency),
                    Toast.LENGTH_LONG).show();
        });
        fmtSeg.addView(png); fmtSeg.addView(jpg);
        space(fmtSeg, d, 1);
        syncFmt.run();
        b.addView(fmtSeg);

        TextView go = ichip("out", "Bake sheet + JSON");
        tintLit(go, true, SpriteTheme.ACCENT_OUT);
        go.setOnClickListener(v -> doBake(false));
        b.addView(go);

        TextView frames2 = ichip("film", "Frames");
        frames2.setOnClickListener(v -> doBake(true));
        b.addView(frames2);

        benchBody.addView(g);
    }

    /** A plain text button for inside a {@link #seg}. */
    @NonNull
    private TextView segText(@NonNull String label) {
        float d = density();
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(11f);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight((int) (24 * d));
        t.setPadding((int) (9 * d), (int) (2 * d), (int) (9 * d), (int) (2 * d));
        return t;
    }

    /**
     * Do the bake, on a background thread because it decodes every merged sheet and touches
     * every pixel twice.
     *
     * @param framesOnly write one numbered PNG per frame instead of one sheet.
     */
    private void doBake(boolean framesOnly) {
        if (renderer == null) {
            JoyToast.warn(this, getString(R.string.spritelab_no_art_loaded), Toast.LENGTH_SHORT).show();
            return;
        }
        final SpriteBaker.Options opt = new SpriteBaker.Options();
        opt.cols = bakeCols;
        opt.pad = bakePad;
        opt.fit = bakeFit;
        opt.jpeg = bakeJpeg && !framesOnly;   // numbered frames are always PNG

        final String base = safeBase(sheet.getName());

        // Snapshot on the MAIN thread. framesToBake walks the live preset list and
        // spriteSheetById walks the live sheet list; doing either from the worker races every
        // edit and every autosave, and a ConcurrentModificationException there is an uncaught
        // exception on a non-UI thread, which is process death rather than a message.
        final java.util.List<SpriteSheet> sheets = new java.util.ArrayList<>(bakeSources());
        final java.util.List<java.util.List<Integer>> cellLists = new java.util.ArrayList<>();
        for (SpriteSheet o : sheets) {
            cellLists.add(new java.util.ArrayList<>(SpriteBaker.framesToBake(o)));
        }
        final File assets = new File(storage.projectDir(project.getId()), "assets");

        // A modal while it runs. It is a second or two of work on every pixel twice, and the
        // alternative is letting the sheet be edited underneath the thread reading it.
        final android.app.Dialog busy = busyDialog(framesOnly ? "Writing frames\u2026" : "Baking\u2026");
        busy.show();

        new Thread(() -> {
            java.util.List<SpriteBaker.Source> sources = new java.util.ArrayList<>();
            java.util.List<SpriteSheetRenderer> opened = new java.util.ArrayList<>();
            String message;
            SpriteBaker.Result result = null;
            File written = null;
            boolean reduced = false;
            boolean framesSaved = false;
            try {
                // Bake from export-quality decodes, not the editor's preview-sized one (SP-03).
                // Numbered frames hold one frame at a time, so they may use more of the free
                // memory than a packed sheet, which also needs room for its output.
                float share = (framesOnly ? 0.3f : 0.12f) / Math.max(1, sheets.size());
                for (int i = 0; i < sheets.size(); i++) {
                    SpriteSheetRenderer r = SpriteSheetRenderer.loadForExport(this, sheets.get(i), share);
                    if (r != null) {
                        opened.add(r);
                        reduced |= r.isReduced();
                    } else if (i == 0) {
                        r = renderer;   // the editor's own copy: smaller, but it is what you see
                        reduced = true;
                    }
                    if (r == null) continue;
                    sources.add(new SpriteBaker.Source(sheets.get(i), r, cellLists.get(i)));
                }
                if (!assets.exists() && !assets.mkdirs()) {
                    message = "Could not create the project's assets folder";
                } else if (framesOnly) {
                    // Each export is its own new folder, published only when complete (SP-04).
                    SpriteBaker.Frames fr = SpriteBaker.writeFrames(sources, opt, assets, base);
                    framesSaved = !fr.failed && fr.dir != null;
                    message = fr.failed
                            ? "Couldn't save the frames (is the phone full?). Nothing was changed."
                            : fr.dir == null ? "Nothing to write"
                            : fr.written + " frames saved in " + fr.dir.getName();
                } else {
                    result = SpriteBaker.bake(sources, opt);
                    if (result == null) {
                        message = "Nothing to bake";
                    } else {
                        File img = new File(assets, base + "-baked-" + System.currentTimeMillis()
                                + (opt.jpeg ? ".jpg" : ".png"));
                        written = SpriteBaker.write(result.bitmap, img, opt.jpeg, opt.jpegQuality);
                        message = written == null ? "Could not write the image"
                                : result.cols + "\u00d7" + result.rows + " \u00b7 "
                                  + result.bitmap.getWidth() + "\u00d7"
                                  + result.bitmap.getHeight() + " px";
                    }
                }
                if (reduced && !message.startsWith("Could") && !message.startsWith("Nothing")) {
                    message += " (made smaller than the original to fit the phone's memory)";
                }
            } catch (Throwable t) {
                // Plain words only: the person never sees an exception's name.
                com.fadcam.FLog.w("SpriteLab", "bake failed", t);
                message = "Couldn't finish that (the phone may be short of memory). Nothing was changed.";
            }
            for (SpriteSheetRenderer r : opened) r.recycle();

            final String msg = message;
            final SpriteBaker.Result baked = result;
            final File file = written;
            final boolean framesDone = framesSaved;
            runOnUiThread(() -> {
                // The Activity can be gone: Back during a bake finishes it, and a dialog or a
                // save from here would either crash on a dead window or write this Activity's
                // stale project over whatever the editor has since saved.
                if (isFinishing() || isDestroyed()) {
                    if (baked != null) baked.bitmap.recycle();
                    return;
                }
                try { busy.dismiss(); } catch (RuntimeException ignored) { }
                if (baked == null || file == null) {
                    if (baked != null) baked.bitmap.recycle();
                    if (framesDone) JoyToast.done(this, msg, Toast.LENGTH_LONG).show();
                    else JoyToast.error(this, msg, Toast.LENGTH_LONG).show();
                    return;
                }
                // The model is only ever touched here, on the main thread.
                SpriteSheet made = SpriteBaker.describe(sources, baked,
                        sheet.getName() + " baked", android.net.Uri.fromFile(file).toString());
                int wanted = 0;
                for (SpriteBaker.Source src : sources) wanted += src.sheet.getPresets().size();
                int lost = wanted - made.getPresets().size();
                baked.bitmap.recycle();
                project.getSpriteSheets().add(made);
                labDirty = true;
                save(true);
                StudioDialog.builder(this).kind(DialogKind.RESULT)
                        .setTitle(getString(R.string.spritelab_baked))
                        .setMessage(msg + " \u00b7 "
                                + count(made.getPresets().size(), "animation")
                                + (lost > 0 ? "\n\n" + count(lost, "animation")
                                    + " could not be carried across: they refer to frames this "
                                    + "bake does not contain." : "")
                                + "\n\nThe original is untouched \u2014 this is a new sheet in "
                                + "the same project.")
                        .setPositiveButton(R.string.btn_open_it, (dl, w) -> openSheet(made.getId()))
                        .setNegativeButton(R.string.btn_stay_here, null)
                        .show();
            });
        }, "sprite-bake").start();
    }

    /** A modal that says what is happening and cannot be dismissed by accident. */
    @NonNull
    private android.app.Dialog busyDialog(@NonNull String text) {
        float d = density();
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(14f);
        t.setTextColor(SpriteTheme.INK);
        int pad = (int) (26 * d);
        t.setPadding(pad, pad, pad, pad);
        android.app.Dialog dl = StudioDialog.builder(this).kind(DialogKind.WORKING)
                .setView(t)
                .setCancelable(false)
                .create();
        return dl;
    }

    /** Letters, digits and dashes only: this becomes a file name. */
    @NonNull
    private static String safeBase(@NonNull String name) {
        String s2 = name.trim().replaceAll("[^A-Za-z0-9._-]+", "-");
        if (s2.startsWith("-")) s2 = s2.substring(1);
        return s2.isEmpty() ? "sprite" : s2;
    }

    /** "Build a rig": a new avatar in this project whose mouth already uses this sheet's visemes, then open it. */
    private void buildRigFromSheet() {
        if (!save(true)) {
            JoyToast.error(this, R.string.sprite_editor_save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        com.fadcam.ui.faditor.avatar.AvatarRig rig =
                com.fadcam.ui.faditor.avatar.SheetRig.build(sheet, sheet.getName());
        project.getAvatarRigs().add(rig);
        if (!storage.save(project)) {
            project.getAvatarRigs().remove(rig);
            JoyToast.error(this, R.string.sprite_editor_save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        AIChatState.signalModified(project.getId());
        // The new Avatar room, on the rig just made: it is copied once into the folder there, its mouth one drawing per
        // sound, so a voice take moves it (the project's rig stays as it is).
        android.content.Intent i = new android.content.Intent(this, cc.joycreator.avatar.AvatarRoomActivity.class);
        i.putExtra(cc.joycreator.avatar.RoomDoor.EXTRA_PROJECT_ID, project.getId());
        i.putExtra(cc.joycreator.avatar.RoomDoor.EXTRA_RIG_ID, rig.getId());
        startActivity(i);
    }

    private void openSheet(@NonNull String sheetId) {
        if (!save(true)) {   // the new screen would load the stale file: stay with the edits
            JoyToast.error(this, R.string.sprite_editor_save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        android.content.Intent i = new android.content.Intent(this, SpriteSheetEditorActivity.class);
        i.putExtra(EXTRA_PROJECT_ID, project.getId());
        i.putExtra(EXTRA_SHEET_ID, sheetId);
        startActivity(i);
        finish();
    }

    /**
     * What Joy Creator's assistant actually reads.
     *
     * <p>Naming a cell "surprised" is not a labelling nicety: it is the sentence the AI gets
     * to use. Showing the JSON here is how the person doing the naming can SEE that the
     * names, the visemes and the clips made it into the contract.</p>
     */
    private void buildJsonGroup() {
        float d = density();
        int named = sheet.getCellNames().size();
        View g = group("json", SpriteTheme.ACCENT_GRID, "braces", "JSON",
                count(named, "named cell") + " \u00b7 "
                        + count(sheet.getVisemeMap().size(), "viseme") + " \u00b7 "
                        + count(sheet.getPresets().size(), "animation"));
        FlowLayout b = bodyOf(g);

        final String json = prettyJson();
        TextView box = new TextView(this);
        box.setText(json);
        box.setTextSize(9.5f);
        box.setTypeface(Typeface.MONOSPACE);
        box.setTextColor(SpriteTheme.DIM);
        // A card, not a pill: the design rounds a block of text by RADIUS_CARD, and a
        // fully-rounded pill eats the first and last character of every line.
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(Studio.SURFACE);
        panel.setCornerRadius(SpriteTheme.RADIUS_CARD * d);
        panel.setStroke(Math.max(1, (int) d), SpriteTheme.LINE);
        box.setBackground(panel);
        int p = (int) (8 * d);
        box.setPadding(p, p, p, p);
        box.setMaxLines(14);
        box.setVerticalScrollBarEnabled(true);
        box.setMovementMethod(new android.text.method.ScrollingMovementMethod());
        b.addView(box, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (150 * d)));

        TextView copy = ichip("braces", "Copy");
        tintLit(copy, true, SpriteTheme.ACCENT_GRID);
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager cb =
                    (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cb != null) {
                cb.setPrimaryClip(android.content.ClipData.newPlainText("sprite.json", json));
                JoyToast.done(this, getString(R.string.spritelab_json_copied), Toast.LENGTH_SHORT).show();
            }
        });
        b.addView(copy);

        if (com.fadcam.ui.faditor.avatar.SheetRig.isReady(sheet)) {
            TextView rigChip = ichip("braces", getString(R.string.spritelab_build_rig));
            tintLit(rigChip, true, SpriteTheme.ACCENT_GRID);
            androidx.appcompat.widget.TooltipCompat.setTooltipText(rigChip, getString(R.string.hover_spritelab_build_rig));
            rigChip.setOnClickListener(v -> buildRigFromSheet());
            b.addView(rigChip);
        }

        benchBody.addView(g);

        if (named == 0) {
            TextView nudge = new TextView(this);
            nudge.setText("No cell is named yet. A named cell is something the assistant can "
                    + "ask for by name \u2014 \u201cmake him look surprised\u201d instead of "
                    + "\u201cuse frame 3\u201d. Name them in Slice.");
            nudge.setTextColor(SpriteTheme.DIMMER);
            nudge.setTextSize(10.5f);
            benchBody.addView(nudge);
        }
    }

    /** "1 animation", not "1 animations". */
    @NonNull
    private static String count(int n, @NonNull String noun) {
        return n + " " + noun + (n == 1 ? "" : "s");
    }

    /** Gson writes one long line; a human reading it on a phone needs the newlines. */
    @NonNull
    private String prettyJson() {
        try {
            return new com.google.gson.GsonBuilder().setPrettyPrinting().create()
                    .toJson(sheet.toJson());
        } catch (RuntimeException e) {
            return sheet.toJson().toString();
        }
    }

    // ── the roll ─────────────────────────────────────────────────────────
    private void rebuildFilm() {
        if (filmRow == null) return;
        float d = density();
        gridView.setRoll(labSeq);
        filmRow.removeAllViews();
        filmBoxes.clear();
        // Time runs left to right in every language, as in the bar above and in Studio; only the words of an empty roll turn.
        if (filmScroll != null) filmScroll.setLayoutDirection(labSeq.isEmpty() ? View.LAYOUT_DIRECTION_LOCALE : View.LAYOUT_DIRECTION_LTR);
        if (labSeq.isEmpty()) {
            TextView hint = new TextView(this);
            hint.setText(getString(R.string.spritelab_tap_cells_on_the));
            hint.setTextColor(SpriteTheme.DIMMER);
            hint.setTextSize(10.5f);
            filmRow.addView(hint);
            if (scrubBar != null) scrubBar.invalidate();
            return;
        }
        FilmStrip strip = new FilmStrip(this);
        for (int i = 0; i < labSeq.size(); i++) {
            final int idx = i;
            int[] f = labSeq.get(i);
            View chip = spriteChip(f[0], null, cellLabel(f[0]),
                    "#" + (i + 1) + " \u00b7 c" + f[0], f[1], i == labCur, false);
            chip.setOnClickListener(v -> focusRoll(idx, true));
            chip.setOnLongClickListener(v -> { beginRollDrag(idx, chip); return true; });
            chip.setOnTouchListener((v, e) -> {
                if (rollDrag == null || !rollDrag.isDragging(idx)) return false;   // not lifted: tap and long-press as usual
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_MOVE:
                        moveRollDrag(e.getRawX(), e.getRawY());
                        return true;
                    case MotionEvent.ACTION_UP:
                        endRollDrag(true);
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        endRollDrag(false);
                        return true;
                    default:
                        return false;
                }
            });
            LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bl.rightMargin = (int) (4 * d);
            strip.frames().addView(chip, bl);
            filmBoxes.add(chip);
        }
        filmRow.addView(strip);
        tellCurrentFrame();
        filmFrames = strip.frames();
        if (scrubBar != null) scrubBar.invalidate();
    }

    // ── rearranging the roll by hand ─────────────────────────────────────
    //
    // Long-press LIFTS; then sideways reorders and up-and-out removes. Starting the drag on
    // movement alone would have taken horizontal scrolling away from a long roll, which is the
    // only way to reach the far end of one.

    @Nullable private FilmStrip.DropRow filmFrames;
    @Nullable private RollDragController rollDrag;

    private void beginRollDrag(int index, @NonNull View chip) {
        if (filmFrames == null || filmScroll == null) return;
        rollDrag = new RollDragController(new RollDragController.Bounds() {
            public int size() { return filmFrames.getChildCount(); }
            private float[] centre(int i) {
                View c = filmFrames.getChildAt(i);
                int[] at = new int[2]; c.getLocationOnScreen(at);
                return new float[] {at[0] - c.getTranslationX() + c.getWidth() / 2f,
                    at[1] - c.getTranslationY() + c.getHeight() / 2f};
            }
            public float centerX(int i) { return centre(i)[0]; }
            public float centerY(int i) { return centre(i)[1]; }
            public float height(int i) { return filmFrames.getChildAt(i).getHeight(); }
            public float viewportLeft() { int[] at = new int[2]; filmScroll.getLocationOnScreen(at); return at[0]; }
            public float viewportRight() { return viewportLeft() + filmScroll.getWidth(); }
            public void scrollBy(int pixels) { filmScroll.scrollBy(pixels, 0); }
        }, new RollDragController.Listener() {
            public void onLift(int i, float dx, float dy, boolean removing) {
                boolean active = rollDrag != null && rollDrag.isDragging(i);
                chip.setScaleX(active ? 1.12f : 1f); chip.setScaleY(active ? 1.12f : 1f);
                chip.setElevation(active ? 12 * density() : 0);
                chip.setTranslationX(dx); chip.setTranslationY(dy);
                chip.setAlpha(removing ? 0.55f : 1f);
            }
            public void onGap(int gap) { filmFrames.setDropAt(gap); }
            public void onHint(boolean active, boolean removing) {
                if (rollHint == null) return;
                rollHint.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
                rollHint.setText(removing ? "Release to remove this frame"
                        : "Drag sideways to reorder \u00b7 up to remove");
                tintLit(rollHint, removing, SpriteTheme.LIVE);
            }
            public void onDrop(int from, int gap, boolean remove) { applyRollDrop(from, gap, remove); }
        }, density());
        rollDrag.begin(index);
        if (chip.getParent() != null) chip.getParent().requestDisallowInterceptTouchEvent(true);
        chip.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        filmScroll.requestDisallowInterceptTouchEvent(true);
    }
    private void moveRollDrag(float rawX, float rawY) {
        if (rollDrag != null) rollDrag.move(rawX, rawY);
    }
    private void endRollDrag(boolean commit) {
        if (rollDrag != null) rollDrag.end(commit);
    }
    private void applyRollDrop(int from, int to, boolean remove) {
        if (from < 0 || from >= labSeq.size()) return;
        if (!remove && to < 0) return;

        if (remove) {
            labSeq.remove(from);
            if (labCur >= labSeq.size()) labCur = Math.max(0, labSeq.size() - 1);
        } else {
            // A gap index past the removal point shifts down by one once the frame is out.
            int dest = to > from ? to - 1 : to;
            if (dest < 0 || dest == from) return;
            int[] moved = labSeq.remove(from);
            labSeq.add(Math.min(dest, labSeq.size()), moved);
            labCur = Math.min(dest, labSeq.size() - 1);
        }
        noteChange();
        rebuildFilm();
        focusRoll(labCur, "play".equals(labSection));
    }

    /**
     * THE chip. One design for a still and for a saved animation; the only difference is a
     * mode dot in the corner, which is exactly how the web design draws it.
     *
     * <p>Two chip designs is how you end up explaining to someone that the square ones are
     * frames and the other square ones are clips.</p>
     */
    @NonNull
    private View spriteChip(int cell, @Nullable SpriteSheet.Preset preset,
                            @Nullable String label, @Nullable String sub,
                            int hold, boolean now, boolean sel) {
        float d = density();
        android.widget.FrameLayout wrap = new android.widget.FrameLayout(this);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = (int) (2 * d);
        body.setPadding(pad, pad, pad, pad);

        PresetThumb th = new PresetThumb(this, renderer, preset);
        if (preset == null) th.setStill(cell);
        body.addView(th, new LinearLayout.LayoutParams((int) (44 * d), (int) (32 * d)));

        TextView lb = new TextView(this);
        lb.setText(label == null ? "" : label);
        lb.setTextSize(8f);
        lb.setTextColor(Studio.INK);
        lb.setTypeface(Typeface.DEFAULT_BOLD);
        lb.setMaxLines(1);
        lb.setEllipsize(android.text.TextUtils.TruncateAt.END);
        lb.setGravity(Gravity.CENTER);
        body.addView(lb);

        TextView sb = new TextView(this);
        sb.setText(sub == null ? "" : sub);
        sb.setTextSize(7f);
        sb.setMaxLines(1);
        sb.setGravity(Gravity.CENTER);
        body.addView(sb);

        android.widget.FrameLayout.LayoutParams bl = new android.widget.FrameLayout.LayoutParams(
                (int) (52 * d), ViewGroup.LayoutParams.WRAP_CONTENT);
        wrap.addView(body, bl);

        if (hold > 1) {
            TextView hd = new TextView(this);
            hd.setText("x" + hold);
            hd.setTextSize(7.5f);
            hd.setTypeface(Typeface.DEFAULT_BOLD);
            hd.setTextColor(SpriteTheme.ON_ACCENT);
            android.graphics.drawable.GradientDrawable hb = new GradientDrawable();
            hb.setColor(SpriteTheme.ACCENT_GRID);
            hb.setCornerRadius(3 * d);
            hd.setBackground(hb);
            hd.setPadding((int) (3 * d), 0, (int) (3 * d), 0);
            android.widget.FrameLayout.LayoutParams hl = new android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hl.gravity = Gravity.START | Gravity.TOP;
            wrap.addView(hd, hl);
        }

        ChipTint tint = new ChipTint(body, sb, d);
        tint.set(now, sel);
        wrap.setTag(tint);
        return wrap;
    }

    /** Repaint a chip's state without rebuilding it — playback touches this every frame. */
    private static class ChipTint {
        private final View body;
        private final TextView sub;
        private final float d;
        ChipTint(@NonNull View body, @NonNull TextView sub, float d) {
            this.body = body; this.sub = sub; this.d = d;
        }
        void set(boolean now, boolean sel) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(now ? SpriteTheme.LIVE : SpriteTheme.CONTROL);
            bg.setCornerRadius(9 * d);
            bg.setStroke((int) (2 * d), sel ? SpriteTheme.SELECTED : 0x00000000);
            body.setBackground(bg);
            sub.setTextColor(now ? Studio.SURFACE : SpriteTheme.DIMMER);
        }
    }

    /** The name to put under a cell's chip: what it is called, or what number it is. */
    @NonNull
    private String cellLabel(int cell) {
        String nm = sheet.cellName(cell);   // reconciles both name stores for us
        return nm == null || nm.isEmpty() ? ("cell " + cell) : nm;
    }

    private interface FloatGet { float get(); }
    private interface FloatSet { void set(float v); }

    /**
     * Measure each cell's real ink and move it so that blob lands on the pivot — or, for
     * {@code feet}, so its BOTTOM edge lines up with the others.
     *
     * <p>Centre-aligning a walk makes the character skate, because its centre of mass rises
     * and falls and the feet follow it. That is why both exist.</p>
     */
    private void autoCentre(boolean feet) {
        if (renderer == null) { Toast.makeText(this, getString(R.string.spritelab_no_art_loaded), Toast.LENGTH_SHORT).show(); return; }
        android.graphics.Bitmap bmp = renderer.getBitmap();
        if (bmp == null || bmp.isRecycled()) return;
        float toSource = renderer.sourceWidth() / (float) Math.max(1, bmp.getWidth());

        java.util.List<Integer> cells = new java.util.ArrayList<>();
        if (!labSeq.isEmpty()) { for (int[] f : labSeq) if (!cells.contains(f[0])) cells.add(f[0]); }
        else for (int i = 0; i < sheet.cellCount(); i++) cells.add(i);

        // Pass one: measure. Pass two: move. Averaging first means the set settles toward
        // itself rather than every frame chasing the pivot independently.
        java.util.Map<Integer, float[]> boxes = new java.util.LinkedHashMap<>();
        float sumBottom = 0f; int n = 0;
        for (int c : cells) {
            float[] box = inkBox(bmp, c);
            if (box == null) continue;
            boxes.put(c, box);
            sumBottom += box[3];
            n++;
        }
        if (n == 0) { Toast.makeText(this, getString(R.string.spritelab_nothing_to_centre), Toast.LENGTH_SHORT).show(); return; }
        float avgBottom = sumBottom / n;

        for (java.util.Map.Entry<Integer, float[]> e : boxes.entrySet()) {
            int c = e.getKey();
            float[] box = e.getValue();   // l, t, r, b in CELL-local bitmap px
            android.graphics.Rect cr = renderer.cellRectBitmap(c);
            float cw = Math.max(1, cr.width()), ch = Math.max(1, cr.height());
            float targetX = sheet.getPivotX() * cw;
            float cx = (box[0] + box[2]) * 0.5f;
            SpriteSheet.CellXf t = sheet.cellTransform(c);
            SpriteSheet.CellXf xf = t == null ? new SpriteSheet.CellXf() : t.copy();
            // The ink is measured on the untouched sheet picture, so this is the cell's WHOLE offset.
            // Adding it to the offset already there moved every cell again on a second press.
            xf.dx = (targetX - cx) * toSource;
            xf.dy = (feet ? (avgBottom - box[3]) : (sheet.getPivotY() * ch - (box[1] + box[3]) * 0.5f))
                    * toSource;
            sheet.setCellTransform(c, xf);
        }
        markDirty();
        refreshArt();
        JoyToast.done(this, feet ? "Bottom edges aligned" : "Centred " + n + " cells",
                Toast.LENGTH_SHORT).show();
    }

    /** {left, top, right, bottom} of a cell's non-transparent pixels, or null when empty. */
    @Nullable
    private float[] inkBox(@NonNull android.graphics.Bitmap bmp, int cell) {
        android.graphics.Rect r = renderer.cellRectBitmap(cell);
        int x0 = Math.max(0, r.left), y0 = Math.max(0, r.top);
        int x1 = Math.min(bmp.getWidth(), r.right), y1 = Math.min(bmp.getHeight(), r.bottom);
        int w = x1 - x0, h = y1 - y0;
        if (w <= 0 || h <= 0) return null;
        int[] px = new int[w];
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            bmp.getPixels(px, 0, w, x0, y0 + y, w, 1);
            for (int x = 0; x < w; x++) {
                if (((px[x] >>> 24) & 0xFF) <= 16) continue;
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
            }
        }
        if (maxX < 0) return null;
        return new float[]{minX, minY, maxX + 1, maxY + 1};
    }

    // ── small views ──────────────────────────────────────────────────────

    /**
     * The bench's top edge. A bare line reads as decoration, so it wears the design's grab
     * pill: a thing you can obviously take hold of.
     */
    private static class Divider extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF grip = new RectF();
        private final float d;
        Divider(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
        }
        @Override protected void onDraw(Canvas canvas) {
            p.setColor(SpriteTheme.LINE);
            canvas.drawRect(0, getHeight() / 2f - 0.5f * d, getWidth(), getHeight() / 2f + 0.5f * d, p);
            float w = 48 * d, h = Math.min(getHeight(), (int) (7 * d));
            grip.set((getWidth() - w) / 2f, (getHeight() - h) / 2f,
                    (getWidth() + w) / 2f, (getHeight() + h) / 2f);
            p.setColor(SpriteTheme.CONTROL_HI);
            canvas.drawRoundRect(grip, h / 2f, h / 2f, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(d);
            p.setColor(SpriteTheme.LINE);
            canvas.drawRoundRect(grip, h / 2f, h / 2f, p);
            p.setStyle(Paint.Style.FILL);
        }
    }

    /** A row that wraps. Chips fill the width beside the preview, then carry on beneath it. */
    private static class FlowLayout extends ViewGroup {
        private final int gap;
        FlowLayout(Context c) {
            super(c);
            gap = (int) (4 * c.getResources().getDisplayMetrics().density);
        }
        @Override protected void onMeasure(int wSpec, int hSpec) {
            int width = MeasureSpec.getSize(wSpec);
            int x = getPaddingLeft(), y = getPaddingTop(), rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                if (ch.getVisibility() == GONE) continue;
                measureChild(ch, MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), hSpec);
                if (x + ch.getMeasuredWidth() > width - getPaddingRight() && x > getPaddingLeft()) {
                    x = getPaddingLeft(); y += rowH + gap; rowH = 0;
                }
                x += ch.getMeasuredWidth() + gap;
                rowH = Math.max(rowH, ch.getMeasuredHeight());
            }
            setMeasuredDimension(width, y + rowH + getPaddingBottom());
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int width = r - l;
            int x = getPaddingLeft(), y = getPaddingTop(), rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                if (ch.getVisibility() == GONE) continue;
                if (x + ch.getMeasuredWidth() > width - getPaddingRight() && x > getPaddingLeft()) {
                    x = getPaddingLeft(); y += rowH + gap; rowH = 0;
                }
                ch.layout(x, y, x + ch.getMeasuredWidth(), y + ch.getMeasuredHeight());
                x += ch.getMeasuredWidth() + gap;
                rowH = Math.max(rowH, ch.getMeasuredHeight());
            }
        }
    }

    /** One frame, still or playing. A preset animates at its own cadence with a mode dot. */
    /**
     * One frame, still or playing.
     *
     * <p>NON-static, and it reads the activity's CURRENT renderer every draw. It used to hold
     * the renderer it was built with in a final field, and the film strip lives outside
     * benchBody so nothing rebuilt it — so relinking the art, clearing the colour key or
     * dragging the tolerance pill recycled that bitmap while these chips still pointed at it.
     * The next redraw threw "trying to use a recycled bitmap". That was a crash I could reach
     * in three taps.</p>
     */
    private class PresetThumb extends View {
        @Nullable private final SpriteSheet.Preset preset;
        private final RectF dest = new RectF();
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int still = 0;
        private int tick;
        private boolean running;

        PresetThumb(Context c, @Nullable SpriteSheetRenderer ignored,
                    @Nullable SpriteSheet.Preset pr) {
            super(c);
            this.preset = pr;
            ink.setTextAlign(Paint.Align.CENTER);
            ink.setFakeBoldText(true);
            if (pr != null) start();
        }
        void setStill(int cell) { still = cell; invalidate(); }
        private void start() {
            if (running || preset == null || preset.frames.isEmpty()) return;
            running = true;
            step();
        }
        private void step() {
            if (!running) return;
            tick++;
            invalidate();
            // The sheet's own speed when the animation has none (SP-06; it used to be 8).
            postDelayed(this::step, ClipPlayback.tickMs(preset != null ? preset.fps : 0f,
                    sheet != null ? sheet.getFps() : 8f));
        }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); running = false; }

        @Override protected void onDraw(Canvas canvas) {
            SpriteSheetRenderer renderer = SpriteSheetEditorActivity.this.renderer;
            if (renderer == null) return;
            dest.set(1, 1, getWidth() - 1, getHeight() - 1);
            int cell = still;
            if (preset != null && !preset.frames.isEmpty()) {
                // One tick per fps step, and each frame held for its weight, through the same
                // arithmetic the timeline plays (SP-06: holds were ignored here). The chip
                // still repeats a "once" animation, so it keeps showing what it is.
                // (ClipPlayback: the one rule the big preview of the picked clip uses too, P057.)
                cell = ClipPlayback.cellAtTick(preset.type, preset.frames, preset.weights, tick, 0);
            }
            renderer.drawCellFitted(canvas, cell, dest, null);
            if (preset != null) {
                float r = Math.min(getWidth(), getHeight()) * 0.17f;
                float cx = getWidth() - r - 1, cy = getHeight() - r - 1;
                dot.setColor("loop".equals(preset.type) ? SpriteTheme.SELECTED
                        : "once".equals(preset.type) ? SpriteTheme.LIVE : SpriteTheme.ACCENT_CELL);
                canvas.drawCircle(cx, cy, r, dot);
                SpriteIcons.IconDrawable mark = SpriteIcons.of(
                        SpritePalettePanel.endIcon(preset.type),
                        "once".equals(preset.type) ? Studio.INK : SpriteTheme.ON_ACCENT,
                        Math.round(r * 1.5f));
                mark.setBounds(Math.round(cx - r * 0.75f), Math.round(cy - r * 0.75f),
                        Math.round(cx + r * 0.75f), Math.round(cy + r * 0.75f));
                mark.draw(canvas);
            }
        }
    }

    private final java.util.List<Runnable> stepperSyncs = new java.util.ArrayList<>();

    /** A pill: a flat fill on a one-pixel line, which is every control in this design. */
    @NonNull
    private static GradientDrawable pillBg(int fill, int stroke, float d) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(SpriteTheme.RADIUS_PILL * d);
        g.setStroke(Math.max(1, (int) d), stroke);
        return g;
    }

    /** The ink that reads ON a saturated accent. Pink is dark enough to need white. */
    private static int inkOn(int accent) {
        return accent == SpriteTheme.LIVE ? Studio.INK : SpriteTheme.ON_ACCENT;
    }

    @NonNull
    private TextView chip(@NonNull String text) {
        float d = density();
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11.5f);
        t.setTextColor(SpriteTheme.INK);
        t.setGravity(Gravity.CENTER);
        t.setBackground(pillBg(SpriteTheme.CONTROL, SpriteTheme.LINE, d));
        t.setPadding((int) (11 * d), (int) (5 * d), (int) (11 * d), (int) (5 * d));
        t.setMinHeight((int) (28 * d));
        return t;
    }

    /**
     * A chip whose face is one of the web design's icons rather than a stand-in glyph.
     *
     * <p>Left and right padding are equal and no minimum width is set, so the icon lands
     * dead centre without any of the hand-tuning a compound drawable usually needs.</p>
     */
    @NonNull
    private TextView ichip(@NonNull String icon) {
        float d = density();
        TextView t = chip("");
        t.setCompoundDrawables(SpriteIcons.of(icon, SpriteTheme.INK, (int) (16 * d)),
                null, null, null);
        t.setCompoundDrawablePadding(0);
        t.setPadding((int) (8 * d), (int) (5 * d), (int) (8 * d), (int) (5 * d));
        hint(t, icon);
        return t;
    }

    /**
     * What each icon-only button is called, for the hover label.
     *
     * <p>JoyRaptor works with a stylus and sometimes a mouse, which makes hover labels real on
     * Android rather than decorative, and a row of bare glyphs is otherwise something you learn
     * by pressing things. Kept as ONE map rather than a string at each call site so a button
     * cannot be added without a label — {@link #ichip(String)} looks it up for every caller.</p>
     *
     * <p>Labels say what the button DOES, not what the picture is: "Step back one frame", not
     * "left arrow".</p>
     */
    @NonNull
    private static String hintFor(@NonNull String icon) {
        switch (icon) {
            case "back":  return "Back to the editor";
            case "undo":  return "Undo";
            case "redo":  return "Redo";
            case "save":  return "Save this sheet";
            case "play":  return "Play the sequence";
            case "pause": return "Pause";
            case "prev":  return "Step back one frame";
            case "next":  return "Step forward one frame";
            case "rev":   return "Reverse the order of the sequence";
            case "onion": return "Onion skin \u2014 ghost the frames either side";
            case "loop":  return "Loop: start again at the end";
            case "ping":  return "Ping-pong: run back down the sequence";
            case "once":  return "Once: stop on the last frame";
            case "grid":  return "Slice \u2014 the grid, names and arrangement";
            case "target": return "Play \u2014 preview, alignment and the sequence";
            case "clips": return "Clips \u2014 animations you have saved";
            case "out":   return "Out \u2014 export, bake and the sheets in this project";
            case "film":  return "Export the frames as numbered files";
            case "tag":   return "Names";
            case "layers": return "Layers";
            case "wand":  return "Work it out for me";
            case "drop":  return "Background key";
            case "plus":  return "Add";
            case "x":     return "Remove";
            case "braces": return "Copy the JSON";
            default:      return icon;
        }
    }

    /** Attach the hover label. Works for a stylus hover and for a press-and-hold. */
    private static void hint(@NonNull View v, @NonNull String icon) {
        androidx.appcompat.widget.TooltipCompat.setTooltipText(v, hintFor(icon));
        // Icon-only buttons need a name a screen reader (and the test scripts) can find.
        if (v.getContentDescription() == null) v.setContentDescription(hintFor(icon));
    }

    /** Icon then label, the way every labelled button in the design is built. */
    @NonNull
    private TextView ichip(@NonNull String icon, @NonNull String text) {
        float d = density();
        TextView t = chip(text);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setCompoundDrawables(SpriteIcons.of(icon, SpriteTheme.INK, (int) (16 * d)),
                null, null, null);
        t.setCompoundDrawablePadding((int) (5 * d));
        t.setPadding((int) (9 * d), (int) (5 * d), (int) (11 * d), (int) (5 * d));
        return t;
    }

    /** Retint a chip's icon along with its ink. An icon never goes half-opaque. */
    private static void tintIcon(@NonNull TextView v, int ink) {
        for (Drawable dr : v.getCompoundDrawables()) {
            if (dr instanceof SpriteIcons.IconDrawable) {
                ((SpriteIcons.IconDrawable) dr).setColour(ink);
            }
        }
    }

    /** The design's segmented control: one pill holding several borderless buttons. */
    @NonNull
    private LinearLayout seg() {
        float d = density();
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.HORIZONTAL);
        g.setGravity(Gravity.CENTER_VERTICAL);
        g.setBackground(pillBg(SpriteTheme.CONTROL, SpriteTheme.LINE, d));
        int p = (int) (2 * d);
        g.setPadding(p, p, p, p);
        return g;
    }

    @NonNull
    private TextView segBtn(@NonNull String icon) {
        float d = density();
        TextView t = new TextView(this);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight((int) (24 * d));
        t.setCompoundDrawables(SpriteIcons.of(icon, SpriteTheme.DIMMER, (int) (15 * d)),
                null, null, null);
        t.setCompoundDrawablePadding(0);
        t.setPadding((int) (9 * d), (int) (2 * d), (int) (9 * d), (int) (2 * d));
        t.setBackground(pillBg(0x00000000, 0x00000000, d));
        hint(t, icon);
        return t;
    }

    /** A segment button lit in its own colour, or transparent and grey when it is not. */
    private static void tintSeg(@NonNull TextView v, boolean on, int colour) {
        v.setSelected(on);
        float d = v.getResources().getDisplayMetrics().density;
        int ink = on ? inkOn(colour) : SpriteTheme.DIMMER;
        v.setBackground(pillBg(on ? colour : 0x00000000, 0x00000000, d));
        v.setTextColor(ink);
        tintIcon(v, ink);
    }

    /**
     * One number, one pill: drag it sideways to change the value, tap it to type one.
     *
     * <p>The old {@code [-] [value] [+]} stepper cost three chips of width apiece, which is
     * why the alignment row ran off the side of the phone. This is the same control in the
     * space of one chip and matches the web design's {@code .num} exactly.</p>
     */
    private class NumPill extends LinearLayout {
        private final TextView valueView;
        private final FloatGet get;
        private final FloatSet set;
        private final float step;
        private final boolean integral;
        private final String suffix;
        private final String key;
        /** The finger maths, shared and tested ({@link ValueScrub}): both axes, nothing lost. */
        private final ValueScrub scrub;
        private boolean firstChange;
        /** Widest the number has ever been, in pixels. The pill never gives this space back. */
        private int valueFloor;

        NumPill(@NonNull String key, @Nullable String icon, @NonNull FloatGet get,
                @NonNull FloatSet set, float step, boolean integral, @NonNull String suffix) {
            super(SpriteSheetEditorActivity.this);
            this.get = get; this.set = set; this.step = step;
            this.integral = integral; this.suffix = suffix; this.key = key;
            float d = density();
            // 10 dp of finger per step: a column or a pixel at a time stays easy to hit, and a
            // thumb's sweep across the pill still covers a useful range.
            scrub = new ValueScrub(10 * d,
                    android.view.ViewConfiguration.get(SpriteSheetEditorActivity.this).getScaledTouchSlop());
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setBackground(pillBg(Studio.SURFACE, SpriteTheme.LINE, d));
            setPadding((int) (9 * d), (int) (4 * d), (int) (9 * d), (int) (4 * d));
            setMinimumHeight((int) (26 * d));
            setClickable(true); androidx.appcompat.widget.TooltipCompat.setTooltipText(this, SpriteHoverLabels.forNumPill(SpriteSheetEditorActivity.this, key));

            if (icon != null) {
                TextView ic = new TextView(SpriteSheetEditorActivity.this);
                ic.setCompoundDrawables(SpriteIcons.of(icon, SpriteTheme.DIMMER, (int) (13 * d)),
                        null, null, null);
                ic.setCompoundDrawablePadding(0);
                ic.setPadding(0, 0, (int) (4 * d), 0);
                addView(ic);
            }
            if (!key.isEmpty()) {
                TextView k = new TextView(SpriteSheetEditorActivity.this);
                k.setText(key);
                k.setTextSize(9.5f);
                k.setTextColor(SpriteTheme.DIMMER);
                k.setPadding(0, 0, (int) (5 * d), 0);
                addView(k);
            }
            valueView = new TextView(SpriteSheetEditorActivity.this);
            valueView.setTextSize(11.5f);
            valueView.setTextColor(SpriteTheme.INK);
            valueView.setTypeface(Typeface.DEFAULT_BOLD);
            addView(valueView);
            sync();
            // A digit of headroom up front, so the common 0 -> 12 crossing costs no re-flow at
            // all. Without it the very first drag still jostles the row once.
            reserve(valueView.getText() + "0");
        }

        void sync() {
            valueView.setText(text());
            reserve(valueView.getText().toString());
        }

        /**
         * A pill may GROW to fit a longer number. It never shrinks back.
         *
         * <p>These pills sit in a flow layout beside real buttons. Dragging {@code tol} from 0%
         * to 12% widened the pill by a digit, which pushed {@code Detect} onto the next row —
         * the primary action hopping out from under your finger while you were still setting up
         * the thing it acts on. Reserving the high-water mark keeps the row still.</p>
         */
        private void reserve(@NonNull String probe) {
            int w = (int) Math.ceil(valueView.getPaint().measureText(probe));
            if (w > valueFloor) {
                valueFloor = w;
                valueView.setMinWidth(w);
            }
        }

        @NonNull
        private String text() {
            float v = get.get();
            return (integral ? String.valueOf(Math.round(v))
                             : String.format(java.util.Locale.US, "%.2f", v)) + suffix;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    scrub.down(e.getRawX(), e.getRawY());
                    firstChange = true;
                    // Inside the bench's scroller, the film strip's and the room's own; without
                    // this the first millimetre of a drag is stolen and the number never moves.
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    scrubStarted();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    // Again on every move: a parent that re-arms its intercept (a rebuild, a
                    // nested scroller) must not get a second chance at the gesture.
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    int steps = scrub.move(e.getRawX(), e.getRawY());
                    if (steps != 0) {
                        if (firstChange) {
                            // The whole drag is ONE undo step, however long the hand pauses,
                            // and never the tail of the edit before it.
                            burstMs = 0; burstAt = 0;
                            set.set(get.get() + steps * step);
                            burstMs = Integer.MAX_VALUE;
                            firstChange = false;
                        } else {
                            set.set(get.get() + steps * step);
                        }
                        sync();
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    boolean wasDrag = scrub.dragged();
                    endScrub();
                    if (!wasDrag) askForValue();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL:
                    endScrub();
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            if (scrub.isDown()) endScrub();
            super.onDetachedFromWindow();
        }

        private void endScrub() {
            scrub.up();
            burstMs = 600;
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
            scrubEnded();
        }

        /** Dragging is for feel; typing is for "exactly 12". Both reach the same setter. */
        private void askForValue() {
            // These four belong to one frame: hold it still, so the number typed goes to the frame it was read from.
            if ("x".equals(key) || "y".equals(key) || "scale".equals(key) || "rot".equals(key)) pauseForEdit();
            final EditText in = new EditText(SpriteSheetEditorActivity.this);
            in.setSingleLine(true);
            in.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                    | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                    | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
            in.setText(integral ? String.valueOf(Math.round(get.get()))
                                : com.fadcam.ui.faditor.util.TypedNumber.shown(String.format(java.util.Locale.US, "%.2f", get.get())));
            in.setSelectAllOnFocus(true);
            StudioDialog.builder(SpriteSheetEditorActivity.this).kind(DialogKind.NUMBER)
                    .setTitle(key.isEmpty() ? "Value" : key)
                    .setView(in)
                    .setPositiveButton(R.string.btn_set, (dl, w) -> {
                        try {
                            set.set((float) com.fadcam.ui.faditor.util.TypedNumber.parse(in.getText().toString()));
                            sync();
                        } catch (NumberFormatException ignored) {
                            // An unparseable entry means "never mind", not a crash.
                        }
                    })
                    .setNegativeButton(R.string.btn_cancel, null)
                    .show();
        }
    }

    /** True while a finger is dragging a number pill: nothing may rebuild the panel under it. */
    private boolean scrubHeld;
    /** The section a rebuild asked for while {@link #scrubHeld}; built when the finger lifts. */
    @Nullable private String pendingSection;

    private void scrubStarted() {
        scrubHeld = true;
        pendingSection = null;
    }

    private void scrubEnded() {
        scrubHeld = false;
        String p = pendingSection;
        pendingSection = null;
        if (rekeyPending && benchBody != null) { benchBody.removeCallbacks(rekey); rekey.run(); }
        if (p != null && benchBody != null) showSection(p);
    }

    /** Build a number pill and register it so {@link #syncControls} can refresh it. */
    @NonNull
    private NumPill num(@NonNull String key, @Nullable String icon, @NonNull FloatGet get,
                        @NonNull FloatSet set, float step, boolean integral,
                        @NonNull String suffix) {
        NumPill p = new NumPill(key, icon, get, set, step, integral, suffix);
        stepperSyncs.add(p::sync);
        return p;
    }

    /**
     * A grid number moved. Re-slice and repaint, but do NOT rebuild the section: the pill
     * being dragged lives inside it, and destroying it mid-drag ends the gesture.
     */
    private void gridNumChanged() {
        if (sheet.cellCount() > 0 && gridView.getSelectedCell() >= sheet.cellCount()) {
            gridView.setSelectedCell(sheet.cellCount() - 1);
        }
        if (sliceSub != null) sliceSub.setText("  " + cellSizeLabel());
        markDirty();
        gridView.refresh();
        if (preview != null) preview.invalidate();
        // Re-slicing renumbers every cell, so the cell editor below is now describing a
        // different drawing. It cannot rebuild mid-drag without destroying the pill under the
        // finger, so it catches up once, shortly after the numbers stop moving.
        if (benchBody != null) {
            benchBody.removeCallbacks(resliceCatchUp);
            benchBody.postDelayed(resliceCatchUp, 350);
        }
    }

    private final Runnable resliceCatchUp = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
            // A pause with the finger still on the pill is not the end of the drag.
            if (scrubHeld) { benchBody.postDelayed(this, 350); return; }
            // Order matters: prune first, because it rebuilds the film strip and may move the
            // playhead, and the section below should be drawn from what is left.
            pruneAndReport();
            if ("slice".equals(labSection)) showSection("slice");
        }
    };

    /**
     * Take a cell back out of the roll, from the grid, without going near the film strip.
     *
     * <p>Tapping a cell adds it; tapping its badge takes the LAST one back; holding the badge
     * clears every use of it. That pairing is the whole point — building a roll is a rhythm of
     * taps on the sheet, and having to break off and hunt down the wrong chip on a strip that
     * has scrolled somewhere else breaks it (SPEC_20260910_SPRITELAB_UI §6).</p>
     */
    private void unAddCell(int cell, boolean all) {
        if (labSeq.isEmpty()) return;
        int removed = 0;
        if (all) {
            for (int i = labSeq.size() - 1; i >= 0; i--) {
                if (labSeq.get(i)[0] == cell) { labSeq.remove(i); removed++; }
            }
        } else {
            for (int i = labSeq.size() - 1; i >= 0; i--) {
                if (labSeq.get(i)[0] == cell) { labSeq.remove(i); removed = 1; break; }
            }
        }
        if (removed == 0) return;
        noteChange();
        if (labCur >= labSeq.size()) labCur = Math.max(0, labSeq.size() - 1);
        rebuildFilm();
        if (labSeq.isEmpty()) {
            labCur = 0;
            labHold = 0;
            focusCell(cell, true);
        } else {
            focusRoll(labCur, true);
        }
        JoyToast.done(this, all ? "Removed every use of cell " + cell
                : "Removed one use of cell " + cell, Toast.LENGTH_SHORT).show();
    }

    /**
     * A drawing was dragged to another slot.
     *
     * <p>Swap exchanges the two. Ripple pulls the drawing out and drops it in, shuffling
     * everything between — which is what you want when a sheet is right except that one frame
     * is in the wrong place.</p>
     *
     * <p>The name, the alignment, the viseme and the enabled flag travel with the drawing;
     * that is JoyRaptor's ruling and it is why {@code SpriteSheet} keys them by the source
     * cell and looks them up through the order.</p>
     */
    private void reorderCells(int from, int to) {
        SpriteGridEditorView.Reorder mode = gridView.getReorderMode();
        if (mode == SpriteGridEditorView.Reorder.OFF) return;
        if (mode == SpriteGridEditorView.Reorder.SWAP) sheet.swapCells(from, to);
        else sheet.moveCell(from, to);
        markDirty();
        refreshArt();
        gridView.refresh();
        focusCell(to, true);
    }

    /**
     * Set the colour-key tolerance outright, which is what a dragged pill hands over.
     *
     * <p>Tolerance only changes anything once a key colour is set, but it stays adjustable
     * beforehand so the eyedropper applies the value you already chose.</p>
     */
    private void setTolerance(float value) {
        sheet.setBgKey(sheet.getBgKeyColor(), Math.max(0f, Math.min(0.5f, value)));
        markDirty();
        // Re-keying decodes the whole sheet picture again. Doing that on every step of a drag
        // froze the number under the finger (owner, 12-05), so the art catches up when the
        // hand pauses or lifts; the number itself follows the finger at once.
        if (sheet.getBgKeyColor() != 0 && benchBody != null) {
            rekeyPending = true;
            benchBody.removeCallbacks(rekey);
            benchBody.postDelayed(rekey, 180);
        }
    }

    private boolean rekeyPending;

    /** Re-key the art WITHOUT rebuilding the section: the pill being dragged lives in it. */
    private final Runnable rekey = new Runnable() {
        @Override public void run() {
            rekeyPending = false;
            if (isFinishing() || sheet == null || sheet.getBgKeyColor() == 0) return;
            if (renderer != null) renderer.recycle();
            renderer = SpriteSheetRenderer.load(SpriteSheetEditorActivity.this, sheet);
            gridView.setSheet(sheet, renderer);
            preview.bind(sheet, renderer);
            preview.setCursor(labSeq.isEmpty() ? labSelected : labSeq.get(
                    Math.max(0, Math.min(labSeq.size() - 1, labCur)))[0]);
            invalidateFilm();
            gridView.refresh();
            preview.invalidate();
        }
    };

    /**
     * Drop anything that points at a cell this sheet no longer has.
     *
     * <p>Take a 4x7 sheet down to 2x2 and the roll still held frames 4..27 — indices into a
     * grid that had stopped existing. Nothing crashed, because the renderer bounds-checks and
     * draws nothing, which is the worst of both worlds: an animation with invisible frames in
     * it and no explanation anywhere on screen.</p>
     *
     * <p>The model spec wanted the whole sequence cleared on a grid change. Dropping only the
     * frames that actually died is strictly kinder and satisfies the same requirement — nothing
     * silently broken — because a cell that still exists still means the same thing. Saved
     * animations get the same treatment, and one that loses every frame is removed rather than
     * left as an empty entry that plays nothing.</p>
     *
     * @return how many frames, across the roll and every saved animation, were dropped
     */
    private int pruneDeadFrames() {
        int n = sheet.cellCount();
        int dropped = 0;
        for (int i = labSeq.size() - 1; i >= 0; i--) {
            if (labSeq.get(i)[0] >= n) { labSeq.remove(i); dropped++; }
        }
        for (int p = sheet.getPresets().size() - 1; p >= 0; p--) {
            SpriteSheet.Preset pr = sheet.getPresets().get(p);
            for (int i = pr.frames.size() - 1; i >= 0; i--) {
                if (pr.frames.get(i) >= n) {
                    pr.frames.remove(i);
                    if (i < pr.weights.size()) pr.weights.remove(i);
                    dropped++;
                }
            }
            if (pr.frames.isEmpty()) sheet.getPresets().remove(p);
        }
        if (dropped == 0) return 0;
        if (labCur >= labSeq.size()) labCur = Math.max(0, labSeq.size() - 1);
        labHold = 0;
        rebuildFilm();
        return dropped;
    }

    /** Prune, and say so. Silence here is how an animation quietly loses half its frames. */
    private void pruneAndReport() {
        int dropped = pruneDeadFrames();
        if (dropped == 0) return;
        markDirtyQuiet();
        refreshArt();
        if (labSeq.isEmpty()) {
            focusCell(Math.max(0, Math.min(gridView.getSelectedCell(), sheet.cellCount() - 1)), true);
        } else {
            focusRoll(labCur, true);
        }
        JoyToast.warn(this, count(dropped, "frame") + " dropped \u2014 "
                + (dropped == 1 ? "it pointed" : "they pointed")
                + " at cells this grid no longer has. Undo brings the grid and the frames back.",
                Toast.LENGTH_LONG).show();
    }

    private void gridChanged() {
        // Geometry-only change: rects derive from the sheet each draw; the selected
        // index may now be out of range.
        if (gridView.getSelectedCell() >= sheet.cellCount()) {
            gridView.setSelectedCell(sheet.cellCount() - 1);
        }
        syncControls();
        onCellSelected(gridView.getSelectedCell());
        pruneAndReport();
    }

    private void syncControls() {
        for (Runnable r : stepperSyncs) r.run();
        if (fpsPill != null) fpsPill.sync();
        if (gridView != null) gridView.refresh();
        if (preview != null) preview.invalidate();
    }

    @NonNull
    private SpriteSheet.Cell ensureCell(int index) {
        SpriteSheet.Cell meta = sheet.cellAt(index);
        if (meta == null) {
            // cellAt maps display -> source; the record has to be created under the SOURCE, or
            // it answers for a different slot the moment the sheet is rearranged.
            meta = new SpriteSheet.Cell(sheet.sourceCell(index), "");
            sheet.getCells().add(meta);
        }
        return meta;
    }

    /**
     * SELECT a cell — what the internal callers (reload, grid reshape) mean. Does not touch
     * the roll: a re-decode must not silently lengthen the sequence you are building.
     */
    private void onCellSelected(int index) {
        if (index < 0 || sheet == null) return;
        labSelected = index;
        gridView.setSelectedCell(index);
        if (preview != null) preview.setCursor(index);
        if (benchBody != null) showSection(labSection);
        syncControls();
    }

    /**
     * TAP a cell — append it to the roll and make it the frame you are aligning.
     *
     * <p>Tap the same cell four times and it plays four times; the film strip below shows the
     * order you built. Long-pressing a frame down there takes it back off.</p>
     *
     * <p>While it plays, a tap only stops on that frame and shows it; and a cell with nothing drawn in it is shown,
     * not added ("+ this cell" adds either on purpose).</p>
     */
    private void onCellTappedInLab(int index) {
        if (index < 0 || sheet == null) return;
        boolean playing = preview != null && preview.isPlaying(), empty = emptyCell(index);
        if (playing || empty) {
            if (playing) { preview.halt(); syncPlayBtn(); }
            showCell(index);
            if (empty) JoyToast.makeText(this, getString(R.string.spritelab_empty_not_added), Toast.LENGTH_SHORT).show();
            return;
        }
        peekCell = -1;
        labSeq.add(new int[]{index, 1});
        labCur = labSeq.size() - 1;
        noteChange();
        labSelected = index;
        gridView.setSelectedCell(index);
        gridView.setPlayingCell(index);
        if (preview != null) preview.setCursor(index);
        rebuildFilm();
        showSection(labSection);
    }

    /** A cell shown without being added to the strip; good only while the strip and its playhead stay as they were. */
    private int peekCell = -1, peekAt, peekOf;

    /** Point everything at a cell: at its place in the strip when it is there, else on its own. */
    private void showCell(int index) {
        for (int i = 0; i < labSeq.size(); i++) if (labSeq.get(i)[0] == index) { focusRoll(i, true); return; }
        peekCell = index;
        peekAt = labCur;
        peekOf = labSeq.size();
        focusCell(index, true);
    }

    /** Nothing drawn in this cell, such as the spare ones at the end of a GIF's sheet. */
    private boolean emptyCell(int index) {
        if (renderer == null || renderer.isSequence()) return false;
        android.graphics.Bitmap bmp = renderer.getBitmap();
        return bmp != null && !bmp.isRecycled() && inkBox(bmp, index) == null;
    }

    /** Every cell that is switched on and has something drawn in it, once each. */
    private void fillRoll() {
        labSeq.clear();
        for (int i = 0; i < sheet.cellCount(); i++) {
            SpriteSheet.Cell m = sheet.cellAt(i);
            if ((m == null || m.enabled) && !emptyCell(i)) labSeq.add(new int[]{i, 1});
        }
        labCur = 0;
    }

    // ── S2b: auto-detect / bg-key / sidecar ───────────────────────────────

    /** Gutter-scan the decoded bitmap; detected geometry is scaled back to
     *  SOURCE pixels (the space the sheet's margins/spacing live in). */
    private void autoDetectGrid() {
        if (!detectGrid()) {
            JoyToast.warn(this, R.string.sprite_editor_auto_failed, Toast.LENGTH_LONG).show();
            return;
        }
        gridChanged();
        JoyToast.done(this, getString(R.string.sprite_editor_auto_applied, sheet.getCols(), sheet.getRows()),
                Toast.LENGTH_SHORT).show();
    }

    /** The grid read off the picture's empty gutters, set on the sheet; false (and the grid as it was) when there is no clear one. */
    private boolean detectGrid() {
        if (renderer == null) return false;
        android.graphics.Bitmap bmp = renderer.getBitmap();
        SpriteGridDetector.Result r = SpriteGridDetector.detect(bmp, sheet.getBgKeyColor());
        if (r == null) return false;
        float sx = renderer.sourceWidth() / (float) Math.max(1, bmp.getWidth());
        float sy = renderer.sourceHeight() / (float) Math.max(1, bmp.getHeight());
        sheet.setGrid(r.cols, r.rows);
        sheet.setMargins(Math.round(r.marginX * sx), Math.round(r.marginY * sy));
        sheet.setSpacing(Math.round(r.spacingX * sx), Math.round(r.spacingY * sy));
        return true;
    }

    /** Key chip: no key set → arm pick mode; key set → clear it. */
    private void onKeyChipTapped() {
        if (sheet.getBgKeyColor() != 0) {
            sheet.setBgKey(0, 0f);
            reloadRenderer(); // re-decode without the key
            syncKeyChip();
            markDirty();      // one undo step, and saved (before 11-24: neither)
            JoyToast.done(this, R.string.sprite_editor_key_cleared, Toast.LENGTH_SHORT).show();
            return;
        }
        gridView.setColorPickMode(!gridView.isColorPickMode());
        syncKeyChip();
        if (gridView.isColorPickMode()) {
            JoyToast.makeText(this, R.string.sprite_editor_key_pick_hint, Toast.LENGTH_SHORT).show();
        }
    }

    private void applyBgKey(int argb) {
        // Opaque key color; keep whatever tolerance the slider already holds (8%
        // default for flat-color bgs when the user hasn't touched the slider yet).
        float tol = sheet.getKeyTolerance() > 0f ? sheet.getKeyTolerance() : 0.08f;
        sheet.setBgKey(Studio.GROUND | (argb & 0x00FFFFFF), tol);
        reloadRenderer(); // one-time color→alpha at decode (preview==export pixels)
        syncKeyChip();
        syncControls();
        markDirty();      // one undo step, and saved (before 11-24: neither)
    }

    private void syncKeyChip() {
        if (keyBtn == null) return;
        boolean keyed = sheet.getBgKeyColor() != 0;
        // "Key" alone read as "keyframe" on a screen that has none. It is the background
        // colour being knocked out, and the button should say so.
        keyBtn.setText(keyed ? "Clear bg key"
                : gridView.isColorPickMode() ? "Tap the colour" : "Bg key");
        tintToggle(keyBtn, keyed || gridView.isColorPickMode(), SpriteTheme.ACCENT_CELL);
    }

    /**
     * The sidecar describes the sheet; it does not REDRAW it.
     *
     * <p>So a frame that has been nudged, scaled or rotated exports as a slice of the original
     * image with the nudge recorded alongside — which anything reading the sidecar honours, and
     * anything reading only the PNG does not. That is fine and it is the point, but it is not
     * what "export" sounds like, so a sheet carrying alignment says so once before writing, and
     * offers the bake, which is the one that draws the alignment into the pixels
     * (SPEC_20260910_SPRITELAB_MODEL §8: JSON-only "refuses to silently lose transforms").</p>
     */
    private void confirmSidecar() {
        int moved = 0;
        for (SpriteSheet.CellXf t : sheet.getCellTransforms().values()) {
            if (t != null && !t.isIdentity()) moved++;
        }
        if (moved == 0) { exportSidecar(); return; }
        StudioDialog.builder(this).kind(DialogKind.FORK)
                .setTitle(getString(R.string.spritelab_alignment_travels_as_numbers))
                .setMessage(count(moved, "frame") + " on this sheet " + (moved == 1 ? "has" : "have")
                        + " alignment on "
                        + (moved == 1 ? "it" : "them") + ".\n\nThe .sprite.json records that "
                        + "alignment, and Joy Creator applies it. The image file itself is "
                        + "untouched, so anything that reads the PNG on its own will show the "
                        + "art where it originally sat.\n\nBake instead if you want the "
                        + "alignment drawn into the pixels.")
                .setPositiveButton(R.string.btn_write_the_json, (d, w) -> exportSidecar())
                .setNeutralButton(R.string.btn_take_me_to_bake, (d, w) -> showSection("out"))
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    /** Write the standalone sidecar (<image>.sprite.json, same JSON as the
     *  project embed) next to the sheet image in the project bundle. */
    private void exportSidecar() {
        try {
            android.net.Uri uri = android.net.Uri.parse(sheet.getSheetUri());
            String path = uri.getPath();
            if (path == null || !"file".equals(uri.getScheme())) {
                JoyToast.error(this, R.string.sprite_editor_sidecar_failed, Toast.LENGTH_LONG).show();
                return;
            }
            File img = new File(path);
            String base = img.getName().contains(".")
                    ? img.getName().substring(0, img.getName().lastIndexOf('.')) : img.getName();
            File out = new File(img.getParentFile(), base + ".sprite.json");
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write(sheet.toJson().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            // S2b: the plan asks for the written path in the toast — sidecar_saved
            // stays the a11y-friendly base string, path appended as a literal.
            JoyToast.done(this, getString(R.string.sprite_editor_sidecar_saved) + ": " + out.getPath(),
                    Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            JoyToast.error(this, R.string.sprite_editor_sidecar_failed, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Import slicing metadata from a sidecar JSON file.
     *
     * <p>Whatever {@code exportSidecar} writes, this has to read, or the round trip quietly
     * destroys work — and since 2026-09-13 the exporter writes per-cell ALIGNMENT, which is the
     * single most laborious thing on the sheet to recreate.</p>
     */
    private void importSidecar(@NonNull android.net.Uri uri) {
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) { throw new Exception("null stream"); }
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            byte[] tmp = new byte[4096];
            int n;
            while ((n = in.read(tmp)) > 0) buf.write(tmp, 0, n);
            String text = new String(buf.toByteArray(),
                    java.nio.charset.StandardCharsets.UTF_8);
            com.fadcam.ui.faditor.sprite.SpriteSheet imported =
                    com.fadcam.ui.faditor.sprite.SpriteSheet.fromJson(
                            com.google.gson.JsonParser.parseString(text).getAsJsonObject());
            sheet.setGrid(imported.getCols(), imported.getRows());
            sheet.setMargins(imported.getMarginX(), imported.getMarginY());
            sheet.setSpacing(imported.getSpacingX(), imported.getSpacingY());
            sheet.setFps(imported.getFps());
            sheet.setPivot(imported.getPivotX(), imported.getPivotY());
            sheet.setBgKey(imported.getBgKeyColor(), imported.getKeyTolerance());
            sheet.getCells().clear();
            // Cell.copy carries the tags too: they used to be dropped here while the import
            // reported success (audit SP-02).
            for (com.fadcam.ui.faditor.sprite.SpriteSheet.Cell c : imported.getCells()) {
                sheet.getCells().add(c.copy());
            }
            // Cell names and ANIMATIONS. The sidecar's whole reason to exist is that a sheet
            // sliced and choreographed elsewhere can arrive whole; importing the grid but
            // dropping the presets delivered an empty sheet and called it a success. Replace
            // rather than merge: the file is a description of this sheet, not an addition to it.
            sheet.getCellNames().clear();
            sheet.getCellNames().putAll(imported.getCellNames());

            // ALIGNMENT, visemes and the arrangement. The exporter writes all three; a hand
            // written importer that copies "the fields I remembered" silently destroys them,
            // and per-cell alignment is the most laborious thing on a sheet to recreate. If
            // SpriteSheet grows another per-cell map, it belongs in this block too.
            sheet.getCellTransforms().clear();
            for (java.util.Map.Entry<Integer, com.fadcam.ui.faditor.sprite.SpriteSheet.CellXf> e
                    : imported.getCellTransforms().entrySet()) {
                sheet.getCellTransforms().put(e.getKey(), e.getValue().copy());
            }
            sheet.getVisemeMap().clear();
            sheet.getVisemeMap().putAll(imported.getVisemeMap());
            // The incoming file describes its own arrangement; keeping ours would apply this
            // sheet's permutation to somebody else's numbering.
            sheet.adoptOrder(imported);

            sheet.getPresets().clear();
            for (com.fadcam.ui.faditor.sprite.SpriteSheet.Preset p : imported.getPresets()) {
                com.fadcam.ui.faditor.sprite.SpriteSheet.Preset np =
                        new com.fadcam.ui.faditor.sprite.SpriteSheet.Preset(p.id, p.name);
                np.type = p.type;
                np.fps = p.fps;
                // Frames are cell INDICES against the grid we just adopted, so anything the
                // sidecar's own grid cannot address is a typo, not a frame — drop it here
                // rather than let the resolver meet it later.
                int cells = Math.max(0, imported.getCols() * imported.getRows());
                for (int fi = 0; fi < p.frames.size(); fi++) {
                    int f = p.frames.get(fi);
                    if (f < 0 || f >= cells) continue;
                    np.frames.add(f);
                    np.weights.add(com.fadcam.ui.faditor.sprite.SequenceTiming
                            .weightAt(p.weights, fi));
                }
                if (!np.frames.isEmpty()) sheet.getPresets().add(np);
            }
            gridChanged();
            reloadRenderer();
            // The import REPLACES the sheet's slicing, names, alignment and animations. It must
            // be an undo step and reach the disk like any other edit (it was neither: Home then a
            // kill kept the old sheet, Undo skipped back past it).
            markDirty();
            JoyToast.done(this, R.string.sprite_editor_sidecar_imported, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            JoyToast.error(this, R.string.sprite_editor_sidecar_import_failed, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onDestroy() {
        roomChat.onDestroy();
        endVideoBusy();
        super.onDestroy();
        if (handoffArrival != null) { handoffArrival.drop(); handoffArrival = null; }
        if (preview != null) preview.setPlaying(false);   // (SH1-a: opened with no project it closes before the preview is made)
        if (renderer != null) renderer.recycle();
    }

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

    /** Tiny live preview cycling ENABLED cells at the sheet's fps ("does it play?"). */
    private static class CellCyclePreview extends View {
        @Nullable private SpriteSheet sheet;
        @Nullable private SpriteSheetRenderer renderer;
        @Nullable private SpriteSheetEditorActivity activity;
        private boolean playing = false;
        private int cursor = 0;
        private final RectF dest = new RectF();
        private final PreviewZoom zoom = new PreviewZoom();
        /** One finger pans instead of nudging the art. */
        boolean panMode = false;
        @Nullable Runnable onZoomChanged;
        PreviewZoom zoomState() { return zoom; }
        void clampZoomPan() { zoom.setZoom(zoom.zoom(), getWidth(), getHeight()); }
        private final Paint onionPaint = new Paint();
        /** Ghosts fade with distance, so "one frame back" and "three back" are tellable apart. */
        private static int alphaFor(int distance, float strength) {
            float a = 255f * strength * (float) Math.pow(0.62, Math.max(0, distance - 1));
            return Math.max(12, Math.min(255, Math.round(a)));
        }
        private final Runnable tick = new Runnable() {
            @Override public void run() {
                if (!playing || sheet == null) return;
                long ms = (long) (1000f / Math.max(0.5f, sheet.getFps()));
                // Play the ROLL when there is one. Cycling the sheet instead would ignore
                // the sequence the user just built, which is the whole point of the Lab.
                if (activity != null && !activity.labSeq.isEmpty()) {
                    if (!activity.advanceRoll()) {
                        setPlaying(false);
                        activity.syncPlayBtn();
                        return;
                    }
                    cursor = activity.labSeq.get(activity.labCur)[0];
                    invalidate();
                    activity.gridView.setPlayingCell(cursor);
                    activity.syncFilmCursor();
                    postDelayed(this, ms);
                    return;
                }
                cursor = nextEnabled(cursor + 1);
                invalidate();
                // S2b filmstrip polish: mirror the playing cell on the main grid so
                // the run cycle is visible at full size, not just in the tiny preview.
                if (activity != null) activity.gridView.setPlayingCell(cursor);
                postDelayed(this, ms);
            }
        };

        private final RectF bgRect = new RectF();
        private final RectF hudBg = new RectF();
        private final Paint hudInk = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path bgClip = new android.graphics.Path();

        CellCyclePreview(Context ctx) {
            super(ctx);
            hudInk.setColor(Studio.INK);
            hudInk.setFakeBoldText(true);
            if (ctx instanceof SpriteSheetEditorActivity) activity = (SpriteSheetEditorActivity) ctx;
        }

        void bind(@Nullable SpriteSheet s, @Nullable SpriteSheetRenderer r) {
            this.sheet = s;
            this.renderer = r;
            cursor = 0;
            invalidate();
        }

        boolean isPlaying() { return playing; }

        void setCursor(int cell) {
            cursor = Math.max(0, cell);
            invalidate();
        }

        /** Stop on the frame that is showing, and leave the panel alone ({@link #pauseForEdit}). */
        void halt() {
            playing = false;
            removeCallbacks(tick);
        }

        void setPlaying(boolean p) {
            playing = p;
            removeCallbacks(tick);
            if (p) {
                post(tick);
            } else if (activity != null) {
                // Whatever frame it stopped on is now THE current frame. Without this the
                // panel still pointed at wherever the playhead was before you pressed play.
                // Whatever frame it stopped on is THE current frame, roll or no roll. The
                // no-roll branch used to leave preview.cursor as a third store of "which
                // cell", so a drag on the preview then moved whatever the grid had selected.
                if (!activity.labSeq.isEmpty()) activity.focusRoll(activity.labCur, true);
                else activity.focusCell(cursor, true);
            }
        }

        private int nextEnabled(int from) {
            if (sheet == null || sheet.cellCount() == 0) return 0;
            int n = sheet.cellCount();
            for (int i = 0; i < n; i++) {
                int idx = (from + i) % n;
                SpriteSheet.Cell meta = sheet.cellAt(idx);
                if (meta == null || meta.enabled) return idx;
            }
            return from % n;
        }

        /** Scan backward from {@code from} (excluding {@code from}) for an enabled cell, wrap around. */
        private int previousEnabled(int from) {
            if (sheet == null || sheet.cellCount() == 0) return -1;
            int n = sheet.cellCount();
            for (int i = 1; i <= n; i++) {
                int idx = (from - i + n) % n;
                SpriteSheet.Cell meta = sheet.cellAt(idx);
                if (meta == null || meta.enabled) return idx;
            }
            return -1;
        }

        @Nullable private Paint diffPaint;

        @Override
        protected void onDraw(Canvas canvas) {
            if (renderer == null || sheet == null) return;
            float d = getResources().getDisplayMetrics().density;
            bgRect.set(0, 0, getWidth(), getHeight());
            int outer = canvas.save();
            bgClip.reset();
            bgClip.addRoundRect(bgRect, 8 * d, 8 * d, android.graphics.Path.Direction.CW);
            canvas.clipPath(bgClip);
            drawBg(canvas, bgRect, activity != null ? activity.previewBg : 0, d, bgPaint);
            // The zoom looks at the art only: the ground and the HUD stay put.
            int artSave = canvas.save();
            canvas.translate(getWidth() / 2f + zoom.panX(), getHeight() / 2f + zoom.panY());
            canvas.scale(zoom.zoom(), zoom.zoom());
            canvas.translate(-getWidth() / 2f, -getHeight() / 2f);
            // Fit, do not fill. The preview spans the whole width when the bench is tall, and
            // stretching a square character into that box made him look fat.
            dest.set(renderer.fitCell(Math.max(0, Math.min(cursor, sheet.cellCount() - 1)),
                    new RectF(2, 2, getWidth() - 2, getHeight() - 2)));
            int showCell = Math.min(cursor, sheet.cellCount() - 1);
            // P058: the pinned anchor frame, under everything, whether or not the onion toggle is on.
            if (OnionAnchor.ghosts(sheet.getOnionAnchor(), showCell, sheet.cellCount())) {
                int a = sheet.getOnionAnchor();
                renderer.drawCell(canvas, a, renderer.fitCell(a, bgRect), ghostPaint(
                        SpriteTheme.ACCENT_CLIPS, OnionAnchor.alpha(activity != null ? activity.onionStrength : 0.35f)));
            }
            // S2b onion skin: ghost the previous AND next enabled cell (by index) at
            // ~30% alpha under/over the selected cell — the classic run-cycle flow check.
            if (activity != null && activity.onionMode && showCell >= 0) {
                // Past pink, future cyan, dimming with distance. Ghosts follow the ROLL when
                // there is one — the frames either side in the animation you are building are
                // what you are judging against, not whatever happens to sit next on the sheet.
                for (int k = activity.onionPast; k >= 1; k--) {
                    int c = activity.neighbourCell(showCell, -k);
                    if (c >= 0 && c != showCell) {
                        renderer.drawCell(canvas, c, renderer.fitCell(c, bgRect), ghostPaint(
                                activity.onionPastColour, alphaFor(k, activity.onionStrength)));
                    }
                }
                for (int k = activity.onionFuture; k >= 1; k--) {
                    int c = activity.neighbourCell(showCell, k);
                    if (c >= 0 && c != showCell) {
                        renderer.drawCell(canvas, c, renderer.fitCell(c, bgRect), ghostPaint(
                                activity.onionFutureColour, alphaFor(k, activity.onionStrength)));
                    }
                }
            }
            // minSdk is 24 and BlendMode.DIFFERENCE is 29. The toggle already refuses below
            // that, but the invariant is repeated HERE so the draw cannot be broken by someone
            // later setting diffMode from somewhere that forgot.
            if (activity != null && activity.diffMode
                    && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                // Two draws and a blend. Where the frames agree the result goes black; where
                // they differ it lights up, so a frame that is a duplicate of its neighbour
                // shows as a flat empty box and there is nothing to argue about.
                int prev = activity.neighbourCell(showCell, -1);
                if (prev >= 0 && prev != showCell) {
                    // Both frames go onto an opaque black layer, the second one with a
                    // DIFFERENCE blend: |a - b| per channel, so identical pixels cancel to
                    // black and anything that moved lights up. It has to be an offscreen layer
                    // with a known floor, because differencing against the checkerboard would
                    // light up the checkerboard.
                    int layer = canvas.saveLayer(bgRect, null);
                    canvas.drawColor(Studio.GROUND);
                    renderer.drawCell(canvas, prev, renderer.fitCell(prev, bgRect), null);
                    if (diffPaint == null) {
                        diffPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
                    }
                    diffPaint.setBlendMode(android.graphics.BlendMode.DIFFERENCE);
                    renderer.drawCell(canvas, showCell, dest, diffPaint);
                    canvas.restoreToCount(layer);
                } else {
                    renderer.drawCell(canvas, showCell, dest, null);
                }
            } else {
                renderer.drawCell(canvas, showCell, dest, null);
            }

            canvas.restoreToCount(artSave);

            // The HUD: what frame this is and where it sits. It is also the only thing that
            // says the preview is a CONTROL and not a picture.
            if (activity != null) {
                SpriteSheet.CellXf t = sheet.cellTransform(showCell);
                String hud = "c" + showCell
                        + "  x" + Math.round(t == null ? 0 : t.dx)
                        + " y" + Math.round(t == null ? 0 : t.dy)
                        + "  " + String.format(java.util.Locale.US, "%.2f",
                                t == null ? 1f : t.scale) + "\u00d7"
                        + "  " + Math.round(t == null ? 0 : t.rot) + "\u00b0";
                hudInk.setTextSize(9.5f * d);
                float pad = 4 * d;
                float tw = hudInk.measureText(hud);
                hudBg.set(pad, getHeight() - pad - 15 * d, pad + tw + 2 * pad,
                        getHeight() - pad);
                bgPaint.setColorFilter(null);
                bgPaint.setStyle(Paint.Style.FILL);
                bgPaint.setColor(Studio.alpha(Studio.GROUND, 0xB0));
                canvas.drawRoundRect(hudBg, 4 * d, 4 * d, bgPaint);
                canvas.drawText(hud, pad * 2, getHeight() - pad - 4.5f * d, hudInk);
            }
            canvas.restoreToCount(outer);
        }

        // ── the preview is a control ─────────────────────────────────────
        //
        // JoyRaptor, of the web app: "I can't just straight manipulate it from the preview
        // window, which is something that I could do before." Dragging the art is the whole
        // reason the alignment numbers exist; typing them is the fallback, not the method.

        private float lastX, lastY;
        private boolean dragging;
        private android.view.ScaleGestureDetector pinch;

        private void ensureGestures() {
            if (pinch != null || activity == null) return;
            pinch = new android.view.ScaleGestureDetector(getContext(),
                    new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        @Override public boolean onScale(android.view.ScaleGestureDetector g) {
                            if (activity != null) activity.scaleCurrentCell(g.getScaleFactor());
                            return true;
                        }
                    });
        }

        /** Angle of the line between the first two fingers, in degrees. */
        private static float twistAngle(@NonNull MotionEvent e) {
            return (float) Math.toDegrees(Math.atan2(e.getY(1) - e.getY(0),
                    e.getX(1) - e.getX(0)));
        }

        private float lastTwist;
        private boolean twisting;

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (activity == null || renderer == null || sheet == null) return false;
            ensureGestures();
            if (panMode) return panTouch(e);
            if (pinch != null) pinch.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = e.getX(); lastY = e.getY();
                    dragging = true;
                    twisting = false;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    // A second finger means scale and rotation, not translation. Carrying the
                    // drag on as well makes the art bolt sideways the instant the second finger
                    // lands, because its "last position" is the first finger's.
                    if (e.getPointerCount() >= 2) {
                        lastTwist = twistAngle(e);
                        twisting = true;
                        dragging = false;
                    }
                    return true;
                case MotionEvent.ACTION_POINTER_UP:
                    if (e.getPointerCount() <= 2) {
                        twisting = false;
                        // Hand the drag back to whichever finger is left, from where it IS.
                        int rest = e.getActionIndex() == 0 ? 1 : 0;
                        lastX = e.getX(rest); lastY = e.getY(rest);
                        dragging = true;
                    }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (twisting && e.getPointerCount() >= 2) {
                        float now = twistAngle(e);
                        float delta = now - lastTwist;
                        while (delta > 180f) delta -= 360f;
                        while (delta < -180f) delta += 360f;
                        // A deadband, because two fingers that mean "pinch" always wobble a
                        // degree or two and nobody wants a 3 degree tilt they did not ask for.
                        if (Math.abs(delta) >= 1.5f) {
                            activity.rotateCurrentCell(delta);
                            lastTwist = now;
                        }
                        return true;
                    }
                    if (dragging && e.getPointerCount() == 1) {
                        // View pixels into SOURCE pixels, so a nudge means the same thing here
                        // as it does in the number pill.
                        float k = srcPerView();
                        activity.nudgeCurrentCell((e.getX() - lastX) * k,
                                (e.getY() - lastY) * k);
                        lastX = e.getX(); lastY = e.getY();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) { dragging = false; activity.alignGestureEnded(); }
                    else activity.closeGestureStep();   // a lift straight out of a twist
                    getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                default:
                    return true;
            }
        }

        private float panX0, panY0;

        /** Move mode: one finger pans, two fingers pinch the zoom about the midpoint. */
        private boolean panTouch(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_UP: {
                    int i = e.getActionMasked() == MotionEvent.ACTION_POINTER_UP
                            ? (e.getActionIndex() == 0 ? 1 : 0) : 0;
                    panX0 = e.getX(i); panY0 = e.getY(i);
                    pinchDist = 0f;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (e.getPointerCount() >= 2) pinchDist = fingerGap(e);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (e.getPointerCount() >= 2) {
                        float g = fingerGap(e);
                        if (pinchDist > 0f && g > 0f) {
                            zoom.zoomBy(g / pinchDist, (e.getX(0) + e.getX(1)) / 2f,
                                    (e.getY(0) + e.getY(1)) / 2f, getWidth(), getHeight());
                        }
                        pinchDist = g;
                    } else {
                        zoom.panBy(e.getX() - panX0, e.getY() - panY0, getWidth(), getHeight());
                        panX0 = e.getX(); panY0 = e.getY();
                    }
                    invalidate();
                    if (onZoomChanged != null) onZoomChanged.run();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                default:
                    return true;
            }
        }

        private float pinchDist;

        private static float fingerGap(MotionEvent e) {
            return (float) Math.hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0));
        }

        /** How many source pixels one view pixel is worth in this preview. */
        private float srcPerView() {
            if (renderer == null || sheet == null) return 1f;
            int cell = Math.max(0, Math.min(cursor, sheet.cellCount() - 1));
            android.graphics.Rect cr = renderer.cellRectBitmap(cell);
            float dw = Math.max(1f, dest.width() * zoom.zoom());
            return Math.max(1, cr.width()) / dw;
        }
    }
}
