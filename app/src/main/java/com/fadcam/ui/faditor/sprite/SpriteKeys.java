package com.fadcam.ui.faditor.sprite;

/**
 * SpriteLab keyboard shortcuts (SPRITELAB_PARITY): which key does what.
 *
 * <p>Pure and Android-free so it can be tested on the host. Arrows nudge the current frame one
 * pixel (Shift: ten), Space plays or stops, comma and period step the roll, Delete takes the
 * current frame back out of the roll, Ctrl+Z undoes, Ctrl+Shift+Z or Ctrl+Y redoes. While a
 * text field has focus nothing here fires, so typing a name never moves the art.</p>
 */
public final class SpriteKeys {
    private SpriteKeys() {}

    public enum Act { NUDGE, PLAY, PREV_FRAME, NEXT_FRAME, REMOVE_FRAME, UNDO, REDO }

    /** One decoded shortcut; dx and dy are only set for NUDGE. */
    public static final class Key {
        public final Act act;
        public final float dx, dy;
        Key(Act act, float dx, float dy) { this.act = act; this.dx = dx; this.dy = dy; }
    }

    // android.view.KeyEvent codes, repeated here so this class needs no Android.
    private static final int UP = 19, DOWN = 20, LEFT = 21, RIGHT = 22, SPACE = 62, DEL = 67,
            FORWARD_DEL = 112, Z = 54, Y = 53, COMMA = 55, PERIOD = 56;

    /** @return the shortcut, or null when the key is not one of ours (let the system have it). */
    public static Key map(int keyCode, boolean shift, boolean ctrl, boolean typing) {
        if (typing) return null;
        if (ctrl) {
            if (keyCode == Z) return new Key(shift ? Act.REDO : Act.UNDO, 0, 0);
            if (keyCode == Y) return new Key(Act.REDO, 0, 0);
            return null;
        }
        float s = shift ? 10f : 1f;
        switch (keyCode) {
            case LEFT:  return new Key(Act.NUDGE, -s, 0);
            case RIGHT: return new Key(Act.NUDGE, s, 0);
            case UP:    return new Key(Act.NUDGE, 0, -s);
            case DOWN:  return new Key(Act.NUDGE, 0, s);
            case SPACE: return new Key(Act.PLAY, 0, 0);
            case COMMA: return new Key(Act.PREV_FRAME, 0, 0);
            case PERIOD: return new Key(Act.NEXT_FRAME, 0, 0);
            case DEL:
            case FORWARD_DEL: return new Key(Act.REMOVE_FRAME, 0, 0);
            default: return null;
        }
    }
}
