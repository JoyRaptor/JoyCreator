package com.fadcam.ui.faditor.sprite;

import android.graphics.Rect;
import android.view.View;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyBanner;

import static com.fadcam.ui.faditor.sprite.SpriteLabBenchActivity.MAIN;
import static com.fadcam.ui.faditor.sprite.SpriteLabBenchActivity.log;
import static com.fadcam.ui.faditor.sprite.SpriteLabBenchActivity.press;

/**
 * DEBUG ONLY. The SpriteLab bench's P058 / P060 / P061 modes, each pressing SpriteLab's own controls as a finger would
 * and logging what it then holds and shows (tag SpriteLabBench, every line with run=T). Verdicts: FeatureBenchJudge.
 * <pre>
 * onion   Play pane, roll of all frames, paused on frame 1. Read the preview's violet share on frame 2 with nothing
 *         pinned, pin frame 1 and read frame 2 again, let go of the pin and read frame 2 a third time.
 *         fault=nopin skips both pin presses: the same check must then FAIL.
 * swipe   Logs the pane showing and a swipe path across a strip of the bench with no control in it, in screen
 *         pixels. The queue does the swipe with `input swipe`, then asks SpriteLabBenchProbe which pane shows.
 * undo    Two edits through the pin control (pin frame 1, then frame 2 replaces it: anchors 0 then 1), waits for the
 *         autosave and logs the history depth and the undo file. The queue then kills the app.
 * reopen  SpriteLab opened again on that project and sheet in the new process; presses Undo once and logs the pin
 *         before and after. fault=noundofile deletes this TEST sheet's undo file first: Undo must then do nothing.
 * </pre>
 */
final class LabFeatureSteps {
    private LabFeatureSteps() {}

    static final String PLAY_ALL = "Play all";
    /** The play button keeps this hover label while it shows pause; pressing it again stops the playback. */
    static final String PLAY_PAUSE = "Play the sequence";
    static final String NEXT = "Step forward one frame";
    static final String PREV = "Step back one frame";
    static final String UNDO = "Undo";

    private static String pin(SpriteSheetEditorActivity lab) { return lab.getString(R.string.spritelab_onion_pin); }

    /** Play pane, every frame in the roll, stopped on the first: the start of onion and undo. */
    private static void rollOfAll(SpriteLabBenchActivity.Run r, SpriteSheetEditorActivity lab, Runnable then) {
        log(r, "press play=" + press(lab, SpriteLabBenchActivity.PLAY_NAV));
        MAIN.postDelayed(() -> {
            // Play all starts playback; pausing in the same turn stops it before its first tick, on frame 1.
            boolean all = press(lab, PLAY_ALL);
            boolean pause = press(lab, PLAY_PAUSE);
            log(r, "roll playAll=" + all + " pause=" + pause + " at=" + LabPeek.rollAt(lab));
            MAIN.postDelayed(then, 900);
        }, 1000);
    }

    // ── P058 onion anchor ────────────────────────────────────────────────

    static void onion(SpriteLabBenchActivity.Run r, SpriteSheetEditorActivity lab) {
        boolean pinning = !"nopin".equals(r.fault);
        double[] shares = new double[3];
        rollOfAll(r, lab, () -> {
            log(r, "step next=" + press(lab, NEXT));
            after(700, () -> read(r, lab, "nopin", shares, 0, () -> {
                log(r, "step prev=" + press(lab, PREV));
                after(500, () -> {
                    log(r, "edit pin pressed=" + (pinning && press(lab, pin(lab))) + " anchor=" + LabPeek.anchor(lab));
                    after(500, () -> {
                        log(r, "step next=" + press(lab, NEXT));
                        after(JoyBanner.SHORT_MS + 700, () -> read(r, lab, "pinned", shares, 1, () -> {
                            log(r, "step prev=" + press(lab, PREV));
                            after(500, () -> {
                                log(r, "edit unpin pressed=" + (pinning && press(lab, pin(lab))) + " anchor=" + LabPeek.anchor(lab));
                                after(500, () -> {
                                    log(r, "step next=" + press(lab, NEXT));
                                    after(JoyBanner.SHORT_MS + 700, () -> read(r, lab, "unpinned", shares, 2, () -> {
                                        log(r, String.format(java.util.Locale.US,
                                                "result mode=onion fault=%s nopin=%.4f pinned=%.4f unpinned=%.4f verdict=%s",
                                                r.fault, shares[0], shares[1], shares[2],
                                                FeatureBenchJudge.onion(shares[0], shares[1], shares[2])));
                                        log(r, "done mode=onion project=" + r.projectId);
                                    }));
                                });
                            });
                        }));
                    });
                });
            }));
        });
    }

    /** Read the preview's pixels as shown and log the share the violet ghost tints. */
    private static void read(SpriteLabBenchActivity.Run r, SpriteSheetEditorActivity lab, String what, double[] into,
                             int slot, Runnable then) {
        JoyBanner.cancelShowing();   // a note banner is no part of the preview
        View pv = LabPeek.preview(lab);
        if (pv != null) pv.requestRectangleOnScreen(new Rect(0, 0, pv.getWidth(), pv.getHeight()), true);
        after(400, () -> {
            Rect box = LabPeek.visible(pv);
            LabPeek.copy(lab, box, px -> {
                into[slot] = FeatureBenchJudge.share(px);
                int[] at = LabPeek.windowOrigin(lab);
                log(r, String.format(java.util.Locale.US, "read %s frame=%d anchor=%d share=%.4f pixels=%s rect=%s",
                        what, LabPeek.rollAt(lab) + 1, LabPeek.anchor(lab), into[slot],
                        px == null ? "none" : String.valueOf(px.length),
                        box == null ? "hidden" : (box.left + at[0]) + "," + (box.top + at[1]) + ","
                                + (box.right + at[0]) + "," + (box.bottom + at[1])));
                then.run();
            });
        });
    }

    // ── P060 pane swipe ──────────────────────────────────────────────────

    /** One line: the pane showing and where a swipe can run (screen pixels). Also used by SpriteLabBenchProbe. */
    static String paneLine(SpriteSheetEditorActivity lab) {
        View bench = LabPeek.benchScroll(lab);
        Rect box = LabPeek.visible(bench);
        int[] at = LabPeek.windowOrigin(lab);
        if (box == null) return "pane name=" + LabPeek.pane(lab) + " bench=hidden";
        int[] band = LabPeek.quietBand(bench);
        int y = (band != null ? (band[0] + band[1]) / 2 : box.centerY()) + at[1];
        int xl = box.left + at[0] + box.width() * 15 / 100, xr = box.left + at[0] + box.width() * 85 / 100;
        return "pane name=" + LabPeek.pane(lab)
                + " bench=" + (box.left + at[0]) + "," + (box.top + at[1]) + "," + (box.right + at[0]) + "," + (box.bottom + at[1])
                + " band=" + (band == null ? "none" : (band[0] + at[1]) + "," + (band[1] + at[1]))
                + " swipe=" + xl + "," + xr + "," + y;
    }

    static void swipe(SpriteLabBenchActivity.Run r, SpriteSheetEditorActivity lab) {
        log(r, paneLine(lab));
        log(r, "done mode=swipe project=" + r.projectId);
    }

    // ── P061 undo saved beside the project ───────────────────────────────

    static void undo(SpriteLabBenchActivity.Run r, SpriteSheetEditorActivity lab) {
        rollOfAll(r, lab, () -> {
            log(r, "edit first pin pressed=" + press(lab, pin(lab)) + " anchor=" + LabPeek.anchor(lab));
            after(1200, () -> {
                log(r, "step next=" + press(lab, NEXT));
                after(500, () -> {
                    log(r, "edit second pin pressed=" + press(lab, pin(lab)) + " anchor=" + LabPeek.anchor(lab));
                    after(3000, () -> {   // the autosave writes 1.5 s after an edit, the history with it
                        java.io.File f = SpriteLabBenchActivity.undoFile(lab, r);
                        log(r, "saved anchor=" + LabPeek.anchor(lab) + " depth=" + LabPeek.undoDepth(lab)
                                + " undoFile=" + f.isFile() + " bytes=" + f.length()
                                + " pid=" + android.os.Process.myPid());
                        log(r, "done mode=undo project=" + r.projectId + " sheet=" + r.sheetId);
                    });
                });
            });
        });
    }

    static void reopen(SpriteLabBenchActivity.Run r, SpriteSheetEditorActivity lab) {
        int before = LabPeek.anchor(lab);
        log(r, "reopened anchor=" + before + " depth=" + LabPeek.undoDepth(lab) + " pid=" + android.os.Process.myPid());
        log(r, "press undo=" + press(lab, UNDO));
        after(1200, () -> {
            int afterUndo = LabPeek.anchor(lab);
            log(r, "result mode=reopen fault=" + r.fault + " before=" + before + " after=" + afterUndo
                    + " depth=" + LabPeek.undoDepth(lab)
                    + " verdict=" + FeatureBenchJudge.undo(0, 1, before, afterUndo));
            log(r, "done mode=reopen project=" + r.projectId);
        });
    }

    private static void after(long ms, Runnable step) { MAIN.postDelayed(step, ms); }
}
