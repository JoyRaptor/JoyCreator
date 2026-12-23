package com.fadcam.ui.faditor.pick;

import android.view.MotionEvent;

import androidx.annotation.NonNull;

/** How far a touch may wander and still be a hold. One rule for the timeline, the sound's close-up and its words. */
public final class HoldSlop {

    private HoldSlop() { }

    /** A pen point drifts more than a finger while it holds still. */
    public static float px(@NonNull MotionEvent e, float density) {
        return (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS ? 14f : 8f) * density;
    }
}
