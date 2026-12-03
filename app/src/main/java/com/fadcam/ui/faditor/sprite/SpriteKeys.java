package com.fadcam.ui.faditor.sprite;

/**
 * Sprite Lab on a plugged-in keyboard (SPRITELAB_PARITY, mirrors the web editor): arrows nudge the
 * current frame 1 px, Shift makes it 10; Space plays or pauses; Delete leaves the frame out of the
 * sheet (the "Use this frame" tick, so Undo brings it back); Ctrl+Z undoes, Ctrl+Shift+Z or Ctrl+Y
 * redoes. Pure Java: the key codes are Android's {@code KeyEvent.KEYCODE_*} values, so this is
 * tested on the host.
 */
public final class SpriteKeys {
    private SpriteKeys() {}

    public enum Act { NONE, NUDGE, PLAY_PAUSE, EXCLUDE_FRAME, UNDO, REDO }

    public static final class Result {
        public final Act act; public final float dx, dy;
        Result(Act act, float dx, float dy) { this.act = act; this.dx = dx; this.dy = dy; }
    }

    private static final Result NONE = new Result(Act.NONE, 0, 0);
    private static final int UP = 19, DOWN = 20, LEFT = 21, RIGHT = 22, SPACE = 62, DEL = 67, Y = 53, Z = 54, FWD_DEL = 112;

    public static Result map(int keyCode, boolean shift, boolean ctrl) {
        if (ctrl) {
            if (keyCode == Z) return new Result(shift ? Act.REDO : Act.UNDO, 0, 0);
            if (keyCode == Y && !shift) return new Result(Act.REDO, 0, 0);
            return NONE;
        }
        float step = shift ? 10f : 1f;
        switch (keyCode) {
            case LEFT:  return new Result(Act.NUDGE, -step, 0);
            case RIGHT: return new Result(Act.NUDGE, step, 0);
            case UP:    return new Result(Act.NUDGE, 0, -step);
            case DOWN:  return new Result(Act.NUDGE, 0, step);
            case SPACE: return shift ? NONE : new Result(Act.PLAY_PAUSE, 0, 0);
            case DEL: case FWD_DEL: return new Result(Act.EXCLUDE_FRAME, 0, 0);
            default: return NONE;
        }
    }
}
