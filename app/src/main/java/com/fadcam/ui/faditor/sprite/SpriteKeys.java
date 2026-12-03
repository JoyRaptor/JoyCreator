package com.fadcam.ui.faditor.sprite;

/**
 * A plugged-in keyboard in the sprite editor (SPRITELAB_PARITY: arrows, Shift x10, Space, Delete, undo).
 * Pure: key codes are the android.view.KeyEvent numbers, so the map is tested off the phone.
 */
public final class SpriteKeys {
    private SpriteKeys() { }

    public static final int KEY_BACKSPACE = 67, KEY_DPAD_UP = 19, KEY_DPAD_DOWN = 20, KEY_DPAD_LEFT = 21,
            KEY_DPAD_RIGHT = 22, KEY_SPACE = 62, KEY_FORWARD_DEL = 112, KEY_Z = 54, KEY_Y = 53;

    public enum Kind { NONE, NUDGE, PLAY, DELETE, UNDO, REDO }

    /** What a key does. dx/dy are in source pixels (1, or 10 with Shift). */
    public static final class Act {
        public final Kind kind;
        public final int dx, dy;
        Act(Kind k, int dx, int dy) { kind = k; this.dx = dx; this.dy = dy; }
    }

    private static final Act NONE = new Act(Kind.NONE, 0, 0);

    public static Act map(int keyCode, boolean shift, boolean ctrl) {
        if (ctrl) {
            if (keyCode == KEY_Z) return new Act(shift ? Kind.REDO : Kind.UNDO, 0, 0);
            if (keyCode == KEY_Y) return new Act(Kind.REDO, 0, 0);
            return NONE;
        }
        int step = shift ? 10 : 1;
        switch (keyCode) {
            case KEY_DPAD_LEFT:  return new Act(Kind.NUDGE, -step, 0);
            case KEY_DPAD_RIGHT: return new Act(Kind.NUDGE, step, 0);
            case KEY_DPAD_UP:    return new Act(Kind.NUDGE, 0, -step);
            case KEY_DPAD_DOWN:  return new Act(Kind.NUDGE, 0, step);
            case KEY_SPACE:      return new Act(Kind.PLAY, 0, 0);
            case KEY_FORWARD_DEL:
            case KEY_BACKSPACE:  return new Act(Kind.DELETE, 0, 0);
            default:             return NONE;
        }
    }
}
