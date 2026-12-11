package com.fadcam.ui.faditor.sprite;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * DEBUG ONLY. Asks the SpriteLab the bench opened which pane it is showing, without putting anything over it (a
 * broadcast, so SpriteLab stays in front for the next swipe). The P060 queue entry calls it after each real swipe:
 * <pre>
 * adb shell am broadcast -n com.fadcam.beta/com.fadcam.ui.faditor.sprite.SpriteLabBenchProbe
 *     --es step pane --es before slice --es expect play --es label left --es run T
 * </pre>
 * Logs "probe label=... pane name=... verdict=PASS|FAIL" to tag SpriteLabBench (FeatureBenchJudge.pane: the pane
 * changed from {@code before} and is {@code expect}), plus where the next swipe can run.
 */
public class SpriteLabBenchProbe extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) {
        SpriteLabBenchActivity.Run r = SpriteLabBenchActivity.current();
        String token = in.getStringExtra("run");
        SpriteSheetEditorActivity lab = r == null ? null : r.lab.get();
        String label = in.getStringExtra("label");
        if (lab == null || lab.isFinishing()) {
            android.util.Log.i("SpriteLabBench", "probe label=" + label + " FAILED no SpriteLab run=" + token);
            return;
        }
        String now = LabPeek.pane(lab);
        android.util.Log.i("SpriteLabBench", "probe label=" + label + " " + LabFeatureSteps.paneLine(lab)
                + " before=" + in.getStringExtra("before") + " expect=" + in.getStringExtra("expect")
                + " verdict=" + FeatureBenchJudge.pane(in.getStringExtra("before"), now, in.getStringExtra("expect"))
                + " run=" + token);
    }
}
