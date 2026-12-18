package com.fadcam.ui.faditor.transform;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * HOV-b (12-18): what a pen or mouse hovering over the transform box's painted parts is told. Words only, so the
 * wording is tested without a screen; {@link TransformOverlayView} decides what is under the pointer.
 */
public final class TransformHoverLabels {
    private TransformHoverLabels() {}

    public static final String TURN = "Turn: drag round to rotate the box";
    public static final String DONE = "Done: put the box away";
    public static final String BEND_PILL = "Bend: show the warp net to bend the picture";
    public static final String GHOST = "Bring it back: tap to move it where you can grab it again";
    public static final String BEND_DOT = "Bend point: drag to bend the picture here";

    private static final String HOLD_RING = "hold for Scale, Tilt, Free and Bend";
    private static final String HOLD_CHANGE = "hold to change what it does";

    /** A structural handle: its kind and role, in the clean style (Joy Brush) or the Studio's, Distort corners on or off. */
    @Nullable
    public static String handle(@NonNull HandleModel.Kind kind, @Nullable HandleModel.Role role, boolean clean, boolean distort) {
        if (kind == HandleModel.Kind.ROTATE) return TURN;
        if (kind == HandleModel.Kind.BODY) return null;
        HandleModel.Role r = role == null ? HandleModel.Role.SCALE : role;
        if (kind == HandleModel.Kind.CORNER) {
            if (distort) return "Corner: drag it on its own to put the picture in perspective";
            if (clean) {
                return r == HandleModel.Role.FREE
                        ? "Pinned corner: drag to move it on its own; tap to let go"
                        : r == HandleModel.Role.TILT
                        ? "Tilt corner: drag to slant the box; " + HOLD_CHANGE
                        : "Corner: drag to resize; tap to pin it so it moves alone; " + HOLD_RING;
            }
            switch (r) {
                case TILT: return "Tilt corner: drag to slant the box; " + HOLD_CHANGE;
                case FREE: return "Free corner: drag to move it on its own; " + HOLD_CHANGE;
                default: return "Corner: drag to resize; " + HOLD_RING;
            }
        }
        switch (r) {
            case TILT: return "Tilt edge: drag to slant the box; " + HOLD_CHANGE;
            case FREE: return "Free edge: drag to move this side on its own; " + HOLD_CHANGE;
            default: return "Edge: drag to stretch one side; " + HOLD_RING;
        }
    }

    /** An option on the long-press ring; null role = the Bend slot. */
    @NonNull
    public static String ringOption(@Nullable HandleModel.Role role, boolean bendEnabled) {
        if (role == null) return bendEnabled ? "Bend: show the net to bend the picture" : "Bend: not available for this";
        switch (role) {
            case TILT: return "Tilt: this handle slants the box";
            case FREE: return "Free: this handle moves on its own";
            default: return "Scale: this handle resizes the box";
        }
    }
}
