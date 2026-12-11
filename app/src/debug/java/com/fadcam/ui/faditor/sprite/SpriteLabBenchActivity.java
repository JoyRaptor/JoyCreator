package com.fadcam.ui.faditor.sprite;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.fadcam.R;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.Idea;
import com.fadcam.ui.faditor.ai.joybot.JoybotStorage;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DEBUG ONLY. SpriteLab device checks for the phone queue (tools/phone-queue/entries/spritelab-p057-clip-previews.ps1
 * and spritelab-p063-reload.ps1). Each run makes its own TEST project ("TEST ... (agent)") with a made sprite sheet and
 * opens SpriteLab on it in this bench's task; the TEST projects stay for deleting by hand.
 * <pre>
 * adb shell am start --activity-multiple-task -n com.fadcam.beta/com.fadcam.ui.faditor.sprite.SpriteLabBenchActivity
 *     --es mode clips  --es run T                      (W1-P057: the Clips shelf, clip 1 picked; logs each preview's place)
 *     --es mode reload --es edit pin|name [--es fault none|noreload|stalejob] --es run T     (W1-P063)
 *     --es mode onion [--es fault nopin] --es run T     (P058, see LabFeatureSteps)
 *     --es mode swipe --es run T                        (P060, then SpriteLabBenchProbe after each real swipe)
 *     --es mode undo --es run T                         (P061 edits; the queue then kills the app)
 *     --es mode reopen --es project P --es sheet S [--es fault noundofile] --es run T   (P061 Undo after the kill)
 * </pre>
 * The P058 / P060 / P061 modes live in {@link LabFeatureSteps}; spritelab-p058-p060-p061.ps1 runs them.
 * <b>clips</b>: presses the Clips section and the first clip as a finger would, then logs one "region" line per moving
 * preview (each clip's chip on the shelf, the picked clip's big preview) and per still control, with screen pixels and
 * the screen size, so the script can compare two screenshots taken a moment apart.
 * <p><b>reload</b>: makes one user edit through the screen's own controls (edit=pin presses "Pin this frame as the onion
 * ghost"; edit=name types a new name into the name field), leaves SpriteLab within a third of a second (this bench's
 * own black screen goes over it, so it pauses and stops), runs a Joybot job on the sheet through {@link DirectRunner}
 * (the path a finished idea uses: set_sprite_options sets the pivot to 0.2, 0.3), then comes back and reads what
 * SpriteLab holds through its live-editor hook (what Joybot himself reads). PASS when the pivot AND the edit are both
 * there. Planted faults: fault=noreload skips SpriteLab's reload on return (the Joybot change must then be missing);
 * fault=stalejob makes the job write a copy of the sheet read before the edit (the edit must then be missing). Both
 * controls must FAIL, or the check proves nothing.</p>
 * Logs to tag {@code SpriteLabBench}, every line carrying "run=T".
 */
public class SpriteLabBenchActivity extends Activity {

    private static final String TAG = "SpriteLabBench";
    private static final String CLIPS_NAV = "Clips — animations you have saved";
    static final String PLAY_NAV = "Play — preview, alignment and the sequence";
    static final float PIVOT_X = 0.2f, PIVOT_Y = 0.3f;
    static final String TYPED_NAME = "TEST renamed by the bench (agent)";

    /** The one run in flight. */
    static final class Run {
        String token, mode, edit, fault;
        String projectId, sheetId, jsonBeforeEdit;
        WeakReference<SpriteSheetEditorActivity> lab = new WeakReference<>(null);
        int labResumes;
        volatile boolean labStopped, awayDone;
    }

    private static volatile Run run;
    private static boolean watching;
    private static Context appCtx;
    static final Handler MAIN = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        TextView t = new TextView(this);
        t.setTextColor(Color.GRAY);
        t.setText("SpriteLab bench (debug)");
        setContentView(t);
        if ("away".equals(getIntent().getStringExtra("step"))) away();
        else start(getIntent());
    }

    static Run current() { return run; }

    static void log(Run r, String s) { Log.i(TAG, s + " run=" + (r == null ? "?" : r.token)); }

    // ── a new run ────────────────────────────────────────────────────────

    private void start(Intent in) {
        final Run r = new Run();
        r.token = in.getStringExtra("run") != null ? in.getStringExtra("run") : String.valueOf(System.currentTimeMillis());
        r.mode = in.getStringExtra("mode") != null ? in.getStringExtra("mode") : "clips";
        r.edit = in.getStringExtra("edit") != null ? in.getStringExtra("edit") : "pin";
        r.fault = in.getStringExtra("fault") != null ? in.getStringExtra("fault") : "none";
        if ("reopen".equals(r.mode)) {   // P061: an earlier undo run's project and sheet, in a new process
            r.projectId = in.getStringExtra("project");
            r.sheetId = in.getStringExtra("sheet");
        }
        run = r;
        SpriteSheetEditorActivity.benchSkipReload = "noreload".equals(r.fault);
        appCtx = getApplicationContext();
        watch(getApplication());
        log(r, "start mode=" + r.mode + " edit=" + r.edit + " fault=" + r.fault);
        final Context app = getApplicationContext();
        new Thread(() -> {
            try {
                if ("reopen".equals(r.mode)) reopenPrep(app, r);
                else make(app, r);
            } catch (Throwable t) {
                Log.e(TAG, "make failed run=" + r.token, t);
            }
            runOnUiThread(() -> {
                if (r.projectId == null) { log(r, "done FAILED no project"); finish(); return; }
                // In THIS task, on top of the bench: leaving and coming back is then this bench's own screen going over
                // SpriteLab and away again, with nothing else in the phone involved.
                startActivity(new Intent(this, SpriteSheetEditorActivity.class)
                        .putExtra(SpriteSheetEditorActivity.EXTRA_PROJECT_ID, r.projectId)
                        .putExtra(SpriteSheetEditorActivity.EXTRA_SHEET_ID, r.sheetId));
            });
        }, "SpriteLabBench").start();
    }

    /** A TEST project with one 4 x 2 sheet (each cell its own colour and number) and three clips that move differently. */
    private static void make(Context app, Run r) throws Exception {
        ProjectStorage storage = new ProjectStorage(app);
        String what = "clips".equals(r.mode) ? "clip previews"
                : "reload".equals(r.mode) ? "reload " + r.edit + " " + r.fault : r.mode + " " + r.fault;
        FaditorProject p = new FaditorProject("TEST SpriteLab " + what + " (agent)");
        File assets = new File(storage.projectDir(p.getId()), "assets");
        if (!assets.exists() && !assets.mkdirs()) log(r, "could not make " + assets);
        File png = new File(assets, "bench-sheet-" + r.token + ".png");
        int cell = 96, cols = 4, rows = 2;
        Bitmap b = Bitmap.createBitmap(cols * cell, rows * cell, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        ink.setColor(Color.WHITE);
        ink.setTextSize(cell * 0.6f);
        ink.setTextAlign(Paint.Align.CENTER);
        ink.setFakeBoldText(true);
        boolean spots = "onion".equals(r.mode);
        for (int i = 0; i < cols * rows; i++) {
            float x = (i % cols) * cell, y = (i / cols) * cell;
            if (spots) {
                // P058: a light grey spot in a different corner per frame, the rest see-through, so the pinned
                // frame's ghost shows beside the frame on show instead of hidden under it.
                fill.setColor(0xFFE0E0E0);
                float sx = x + cell * (0.28f + 0.44f * (i % 2)), sy = y + cell * (0.28f + 0.44f * ((i / 2) % 2));
                c.drawCircle(sx, sy, cell * 0.2f, fill);
                continue;
            }
            fill.setColor(Color.HSVToColor(new float[]{i * 45f, .85f, .9f}));
            c.drawRect(x + 4, y + 4, x + cell - 4, y + cell - 4, fill);
            c.drawText(String.valueOf(i + 1), x + cell / 2f, y + cell * 0.72f, ink);
        }
        try (FileOutputStream out = new FileOutputStream(png)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        b.recycle();
        SpriteSheet sheet = SpriteSheet.create("TEST bench sheet (agent)", Uri.fromFile(png).toString());
        sheet.setGrid(cols, rows);
        sheet.setFps(6f);
        sheet.getPresets().add(clip("bench-walk", "TEST walk", "loop", 5f, 0, 1, 2));
        sheet.getPresets().add(clip("bench-jump", "TEST jump", "pingpong", 7f, 3, 4, 5, 6, 7));
        sheet.getPresets().add(clip("bench-blink", "TEST blink", "loop", 3f, 0, 7));
        p.getSpriteSheets().add(sheet);
        boolean ok = storage.save(p);
        r.projectId = ok ? p.getId() : null;
        r.sheetId = sheet.getId();
        r.jsonBeforeEdit = storage.toJson(p);
        log(r, "made project=" + p.getId() + " sheet=" + sheet.getId() + " name=\"" + p.getName() + "\" saved=" + ok);
    }

    /** P061 reopen: the earlier run's sheet must be there; fault=noundofile deletes its undo file first. */
    private static void reopenPrep(Context app, Run r) {
        SpriteSheet s = r.projectId == null ? null : sheetOnDisk(app, r);
        if (s == null) { log(r, "reopen no such project/sheet"); r.projectId = null; return; }
        java.io.File f = undoFile(app, r);
        if ("noundofile".equals(r.fault)) log(r, "fault noundofile deleted=" + (f.isFile() && f.delete()));
        log(r, "made project=" + r.projectId + " sheet=" + r.sheetId + " reopen undoFile=" + f.isFile() + " anchor="
                + s.getOnionAnchor() + " pid=" + android.os.Process.myPid());
    }

    /** Where SpriteLab keeps this run's sheet's undo history (P061: undo/<sheet>.sprite-undo in the project folder). */
    static java.io.File undoFile(Context app, Run r) {
        return new java.io.File(new java.io.File(new ProjectStorage(app).projectDir(r.projectId), "undo"),
                r.sheetId + ".sprite-undo");
    }

    private static SpriteSheet.Preset clip(String id, String name, String type, float fps, int... frames) {
        SpriteSheet.Preset pr = new SpriteSheet.Preset(id, name);
        pr.type = type;
        pr.fps = fps;
        for (int f : frames) pr.frames.add(f);
        return pr;
    }

    // ── following SpriteLab ──────────────────────────────────────────────

    private static synchronized void watch(Application app) {
        if (watching) return;
        watching = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                Run r = run;
                if (r == null || !(a instanceof SpriteSheetEditorActivity) || r.projectId == null
                        || !r.projectId.equals(a.getIntent().getStringExtra(SpriteSheetEditorActivity.EXTRA_PROJECT_ID))) return;
                r.lab = new WeakReference<>((SpriteSheetEditorActivity) a);
                r.labStopped = false;
                r.labResumes++;
                log(r, "SpriteLab resumed #" + r.labResumes);
                if (r.labResumes == 1) MAIN.postDelayed(() -> firstStep(r), 2500);
                else if (r.labResumes == 2 && r.awayDone && "reload".equals(r.mode)) MAIN.postDelayed(() -> verify(r), 2500);
            }
            @Override public void onActivityStopped(Activity a) {
                Run r = run;
                if (r != null && a == r.lab.get()) { r.labStopped = true; log(r, "SpriteLab stopped"); }
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    private static void firstStep(Run r) {
        if (r != run) return;
        SpriteSheetEditorActivity lab = r.lab.get();
        if (lab == null || lab.isFinishing()) { log(r, "done FAILED SpriteLab gone"); return; }
        if ("clips".equals(r.mode)) clips(r, lab);
        else if ("onion".equals(r.mode)) LabFeatureSteps.onion(r, lab);
        else if ("swipe".equals(r.mode)) LabFeatureSteps.swipe(r, lab);
        else if ("undo".equals(r.mode)) LabFeatureSteps.undo(r, lab);
        else if ("reopen".equals(r.mode)) LabFeatureSteps.reopen(r, lab);
        else edit(r, lab);
    }

    // ── P057: the clip previews ──────────────────────────────────────────

    private static void clips(Run r, SpriteSheetEditorActivity lab) {
        log(r, "press clips=" + press(lab, CLIPS_NAV));
        MAIN.postDelayed(() -> {
            List<View> chips = clipThumbs(lab.getWindow().getDecorView());
            View first = chips.isEmpty() ? null : chips.get(0);
            View chip = clickable(first);
            log(r, "press first clip=" + (chip != null && chip.performClick()));
            MAIN.postDelayed(() -> {
                // The bench scrolls: bring the big preview into view (the chips sit just above it).
                List<View> bigs = new ArrayList<>();
                all(lab.getWindow().getDecorView(), "ClipPreviewView", bigs);
                for (View v : bigs) v.requestRectangleOnScreen(new android.graphics.Rect(0, 0, v.getWidth(), v.getHeight()), true);
                MAIN.postDelayed(() -> regions(r, lab), 600);
            }, 1200);
        }, 1200);
    }

    private static void regions(Run r, SpriteSheetEditorActivity lab) {
        View decor = lab.getWindow().getDecorView();
        Point size = new Point();
        lab.getWindowManager().getDefaultDisplay().getRealSize(size);
        int[] win = new int[2];
        decor.getLocationOnScreen(win);   // region rects are in window pixels; the script adds this to reach the screen's
        log(r, "screen=" + size.x + "x" + size.y + " window=" + win[0] + "," + win[1]);
        List<View> thumbs = clipThumbs(decor);
        List<View> bigs = new ArrayList<>();
        all(decor, "ClipPreviewView", bigs);
        long[] t0 = new long[thumbs.size() + bigs.size()];
        for (int i = 0; i < thumbs.size(); i++) t0[i] = tickOf(thumbs.get(i));
        for (int i = 0; i < bigs.size(); i++) t0[thumbs.size() + i] = ((ClipPreviewView) bigs.get(i)).tick();
        for (int i = 0; i < thumbs.size(); i++) log(r, "region kind=moving name=chip" + (i + 1) + " rect=" + rect(thumbs.get(i)));
        for (int i = 0; i < bigs.size(); i++) {
            SpriteSheet.Preset pr = ((ClipPreviewView) bigs.get(i)).preset();
            log(r, "region kind=moving name=big" + (i + 1) + " rect=" + rect(bigs.get(i))
                    + " clip=\"" + (pr == null ? "?" : pr.name) + "\"");
        }
        View hint = labelled(decor, lab.getString(R.string.spritelab_tap_a_clip_to));
        View rename = labelled(decor, "Rename / retime");
        View back = labelled(decor, "Back to the editor");
        if (hint != null) log(r, "region kind=still name=hint rect=" + rect(hint));
        if (rename != null) log(r, "region kind=still name=rename rect=" + rect(rename));
        if (back != null) log(r, "region kind=still name=back rect=" + rect(back));
        // The previews' own clocks a third of a second apart: they must have ticked on (supporting evidence only;
        // the script's PASS is the pictures).
        MAIN.postDelayed(() -> {
            StringBuilder sb = new StringBuilder("ticks");
            for (int i = 0; i < thumbs.size(); i++) sb.append(" chip").append(i + 1).append('=').append(t0[i]).append("->").append(tickOf(thumbs.get(i)));
            for (int i = 0; i < bigs.size(); i++) {
                sb.append(" big").append(i + 1).append('=').append(t0[thumbs.size() + i]).append("->")
                        .append(((ClipPreviewView) bigs.get(i)).tick());
            }
            log(r, sb.toString());
            log(r, "done mode=clips project=" + r.projectId + " chips=" + thumbs.size() + " big=" + bigs.size());
        }, 300);
    }

    /** The shelf's clip chips: thumbnails that play a clip (the film roll's thumbnails hold one still cell). */
    private static List<View> clipThumbs(View decor) {
        List<View> found = new ArrayList<>();
        all(decor, "PresetThumb", found);
        List<View> out = new ArrayList<>();
        for (View v : found) {
            try {
                java.lang.reflect.Field f = v.getClass().getDeclaredField("preset");
                f.setAccessible(true);
                if (f.get(v) != null) out.add(v);
            } catch (Exception e) {
                out.add(v);
            }
        }
        return out;
    }

    private static long tickOf(View thumb) {
        try {
            java.lang.reflect.Field f = thumb.getClass().getDeclaredField("tick");
            f.setAccessible(true);
            return ((Number) f.get(thumb)).longValue();
        } catch (Exception e) {
            return -1;
        }
    }

    // ── P063: reload after a Joybot job, with the person's edit kept ─────

    private static void edit(Run r, SpriteSheetEditorActivity lab) {
        if ("name".equals(r.edit)) {
            View f = hinted(lab.getWindow().getDecorView(), lab.getString(R.string.sprite_editor_name_hint));
            boolean typed = f instanceof EditText;
            // What the keyboard does: new text into the same field (its listeners see the same change).
            if (typed) ((EditText) f).setText(TYPED_NAME);
            log(r, "edit name typed=" + typed);
            MAIN.postDelayed(() -> leave(r, lab), 300);
        } else {
            log(r, "press play=" + press(lab, PLAY_NAV));
            MAIN.postDelayed(() -> {
                log(r, "edit pin pressed=" + press(lab, lab.getString(R.string.spritelab_onion_pin)));
                MAIN.postDelayed(() -> leave(r, lab), 300);
            }, 1000);
        }
    }

    /** Leave SpriteLab before its autosave (1.5 s after an edit): this bench's own black screen goes over it. */
    private static void leave(Run r, SpriteSheetEditorActivity lab) {
        SpriteSheet onDisk = sheetOnDisk(lab.getApplicationContext(), r);
        log(r, "leaving fileHasEdit=" + (onDisk != null && hasEdit(r, onDisk)));
        lab.startActivity(new Intent(lab, SpriteLabBenchActivity.class).putExtra("step", "away"));
    }

    /** The second bench screen, over SpriteLab: wait for it to stop, run the Joybot job on the file, then go. */
    private void away() {
        final Run r = run;
        final Context app = getApplicationContext();
        if (r == null) { Log.w(TAG, "away with no run"); finish(); return; }
        new Thread(() -> {
            try {
                for (int i = 0; i < 100 && !r.labStopped; i++) Thread.sleep(100);
                Thread.sleep(500);
                SpriteSheet onDisk = sheetOnDisk(app, r);
                log(r, "away labStopped=" + r.labStopped + " live=" + JoybotStorage.isLive(r.projectId)
                        + " fileHasEdit=" + (onDisk != null && hasEdit(r, onDisk)));
                if ("stalejob".equals(r.fault)) {
                    // Planted fault: a job that writes a copy read BEFORE the edit. The edit must then be missing.
                    ProjectStorage plain = new ProjectStorage(app);
                    FaditorProject stale = plain.fromJson(r.jsonBeforeEdit);
                    SpriteSheet s = stale == null ? null : stale.spriteSheetById(r.sheetId);
                    if (s != null) s.setPivot(PIVOT_X, PIVOT_Y);
                    log(r, "job stale write saved=" + (stale != null && s != null && plain.save(stale)));
                } else {
                    Map<String, Object> pivot = new LinkedHashMap<>();
                    pivot.put("x", (double) PIVOT_X);
                    pivot.put("y", (double) PIVOT_Y);
                    List<Idea.Step> steps = Collections.singletonList(
                            Idea.Step.of("set_sprite_options", "sheetId", r.sheetId, "pivot", pivot));
                    DirectRunner.Result res = DirectRunner.run(app, r.projectId, steps, "Joybot: TEST pivot (agent)", null, null);
                    log(r, "job changed=" + res.changed + " error=" + (res.error == null ? "none" : res.error.replace('\n', ' ')));
                }
            } catch (Throwable t) {
                Log.e(TAG, "job failed run=" + r.token, t);
            }
            r.awayDone = true;
            runOnUiThread(this::finish);   // SpriteLab comes back on screen
        }, "SpriteLabBench-away").start();
    }

    private static void verify(Run r) {
        if (r != run) return;
        SpriteSheetEditorActivity lab = r.lab.get();
        AIChatState.LiveEditor live = AIChatState.liveEditorFor(r.projectId);
        String json = live == null ? null : live.snapshotJson();
        ProjectStorage storage = new ProjectStorage(appCtx);
        SpriteSheet held = null;
        try {
            FaditorProject p = json == null ? null : storage.fromJson(json);
            held = p == null ? null : p.spriteSheetById(r.sheetId);
        } catch (Exception e) {
            Log.w(TAG, "held copy unreadable run=" + r.token, e);
        }
        SpriteSheet file = sheetOnDisk(storage, r);
        boolean joy = held != null && ReloadBenchJudge.joybotVisible(PIVOT_X, PIVOT_Y, held.getPivotX(), held.getPivotY());
        boolean kept = held != null && hasEdit(r, held);
        log(r, "result edit=" + r.edit + " fault=" + r.fault + " joybot=" + (joy ? "yes" : "no") + " edit=" + (kept ? "yes" : "no")
                + " verdict=" + ReloadBenchJudge.verdict(joy, kept)
                + " held[" + describe(held) + "] file[" + describe(file) + "]");
        SpriteSheetEditorActivity.benchSkipReload = false;
        log(r, "done mode=reload project=" + r.projectId);
    }

    private static boolean hasEdit(Run r, SpriteSheet s) {
        return ReloadBenchJudge.editSurvived(r.edit, s.getOnionAnchor(), TYPED_NAME, s.getName());
    }

    private static String describe(SpriteSheet s) {
        if (s == null) return "none";
        return String.format(java.util.Locale.US, "pivot=%.2f,%.2f anchor=%d name=\"%s\"",
                s.getPivotX(), s.getPivotY(), s.getOnionAnchor(), s.getName());
    }

    private static SpriteSheet sheetOnDisk(Context app, Run r) { return sheetOnDisk(new ProjectStorage(app), r); }

    private static SpriteSheet sheetOnDisk(ProjectStorage storage, Run r) {
        FaditorProject p = storage.load(r.projectId);
        return p == null ? null : p.spriteSheetById(r.sheetId);
    }

    // ── views, found and pressed as a finger would ───────────────────────

    /** Press the shown view with this hover label or text (or its nearest pressable parent). */
    static boolean press(Activity a, String label) {
        View v = clickable(labelled(a.getWindow().getDecorView(), label));
        return v != null && v.performClick();
    }

    private static View clickable(View v) {
        while (v != null && !v.hasOnClickListeners() && v.getParent() instanceof View) v = (View) v.getParent();
        return v != null && v.hasOnClickListeners() ? v : null;
    }

    private static View labelled(View v, String label) {
        if (!v.isShown()) return null;
        if (label.contentEquals(String.valueOf(v.getContentDescription()))
                || v instanceof TextView && label.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = labelled(g.getChildAt(i), label);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static View hinted(View v, String hint) {
        if (v instanceof EditText && v.isShown() && ((EditText) v).getHint() != null
                && hint.contentEquals(((EditText) v).getHint())) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = hinted(g.getChildAt(i), hint);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** Every shown view of this class name, in drawing order. */
    private static void all(View v, String simpleName, List<View> out) {
        if (!v.isShown()) return;
        if (simpleName.equals(v.getClass().getSimpleName())) out.add(v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) all(g.getChildAt(i), simpleName, out);
        }
    }

    /** The part of the view on screen, in screen pixels ("hidden" when none), then its full size for reference. */
    private static String rect(View v) {
        android.graphics.Rect vis = new android.graphics.Rect();
        String shown = v.getGlobalVisibleRect(vis) ? vis.left + "," + vis.top + "," + vis.right + "," + vis.bottom : "hidden";
        return shown + " size=" + v.getWidth() + "x" + v.getHeight();
    }
}
