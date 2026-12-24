package cc.joycreator.avatar.ui;

import android.graphics.Rect;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import com.fadcam.ui.a11y.PadSteps;

import java.util.List;

/**
 * The stage's handles for a screen reader (ACC-1b): each pin, corner and turn button is a thing of its own, named as a pen
 * hovering over it is told, picked by a double tap and moved a step at a time by the reader's actions. Each step is a whole drag
 * (one undo step), through the same doors a finger uses.
 */
final class StageReader extends ExploreByTouchHelper {
    private static final float STEP_DP = 12;
    private final StageView stage;

    StageReader(@NonNull StageView stage) {
        super(stage);
        this.stage = stage;
    }

    @Override
    protected int getVirtualViewAt(float x, float y) {
        int i = stage.dotAt(x, y);
        return i < 0 ? HOST_ID : i;
    }

    @Override
    protected void getVisibleVirtualViews(List<Integer> ids) {
        for (int i = 0; i < stage.dotsNow().size(); i++) ids.add(i);
    }

    @Override
    protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat n) {
        List<StageView.Dot> dots = stage.dotsNow();
        if (id < 0 || id >= dots.size()) {                                       // gone since the reader last asked
            n.setContentDescription("");
            n.setBoundsInParent(new Rect(0, 0, 1, 1));
            return;
        }
        StageView.Dot d = dots.get(id);
        n.setClassName(android.widget.Button.class.getName());
        n.setContentDescription(StageHoverLabels.forDot(d.kind, d.glyph, d.label));
        n.setBoundsInParent(stage.dotBox(d));
        n.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK);
        if (d.glyph != StageView.Dot.TURN_OVER) PadSteps.addWays(stage, n);
    }

    @Override
    protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle args) {
        int[] w = PadSteps.way(action);
        boolean done = action == AccessibilityNodeInfoCompat.ACTION_CLICK ? stage.pickDot(id)
                : w != null && stage.stepDot(id, w[2] * STEP_DP, w[3] * STEP_DP);
        if (done) invalidateRoot();
        return done;
    }
}
