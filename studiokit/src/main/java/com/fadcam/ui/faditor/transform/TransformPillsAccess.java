package com.fadcam.ui.faditor.transform;

import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import java.util.List;

/**
 * STU-1q: the Done and Bend pills on the transform box are painted on the canvas, so a screen reader (and
 * a UI dump) could not find, name or press them. This gives each one a virtual node: a button with its
 * word, Bend also says whether it is on, and a double-tap runs the same code as a finger.
 */
final class TransformPillsAccess extends ExploreByTouchHelper {

    static final int DONE = 1;
    static final int BEND = 2;

    private final TransformOverlayView view;
    private final RectF box = new RectF();

    TransformPillsAccess(@NonNull TransformOverlayView view) {
        super(view);
        this.view = view;
    }

    @Override
    protected int getVirtualViewAt(float x, float y) {
        if (view.a11yShown(DONE) && view.a11yHits(DONE, x, y)) return DONE;
        if (view.a11yShown(BEND) && view.a11yHits(BEND, x, y)) return BEND;
        return INVALID_ID;
    }

    @Override
    protected void getVisibleVirtualViews(@NonNull List<Integer> ids) {
        if (view.a11yShown(DONE)) ids.add(DONE);
        if (view.a11yShown(BEND)) ids.add(BEND);
    }

    @Override
    @SuppressWarnings("deprecation") // ExploreByTouchHelper requires parent bounds on every node
    protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat node) {
        view.a11yRect(id, box);
        node.setBoundsInParent(new Rect(Math.round(box.left), Math.round(box.top),
                Math.round(box.right), Math.round(box.bottom)));
        node.setClassName(android.widget.Button.class.getName());
        node.setContentDescription(id == DONE ? "Done" : "Bend");
        node.setTooltipText(id == DONE ? "Done: put the box away" : "Bend: show the warp net to bend the picture");
        if (id == BEND) {
            node.setCheckable(true);
            node.setChecked(view.isBendVisible());
        }
        node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
    }

    @Override
    protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle arguments) {
        if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false;
        if (!view.a11yShown(id)) return false;
        view.a11yPress(id);
        invalidateVirtualView(id);
        sendEventForVirtualView(id, AccessibilityEvent.TYPE_VIEW_CLICKED);
        return true;
    }
}
