package com.fadcam.ui.faditor.compositor;

/**
 * Where a sprite's quad goes inside the GL preview. The one conversion from the model (top-down, rotation clockwise)
 * to the bottom-up GL quad, used by every sprite route so none of them can draw it mirrored or unpinned.
 */
public final class SpriteGlPose {
    public final float cx, cy, halfW, halfH, rot;
    /** The corner pin offsets (the model's own, +y down), or null when the sprite is not pinned. */
    public final float[] pins;

    private SpriteGlPose(float cx, float cy, float halfW, float halfH, float rot, float[] pins) {
        this.cx = cx;
        this.cy = cy;
        this.halfW = halfW;
        this.halfH = halfH;
        this.rot = rot;
        this.pins = pins;
    }

    /** @param widthFraction  drawn width as a fraction of the frame width
     *  @param heightFraction drawn height as a fraction of the frame height */
    public static SpriteGlPose of(float topDownCx, float topDownCy, float widthFraction, float heightFraction,
                                  float clockwiseDegrees, boolean flipH, boolean flipV, float[] pins) {
        return new SpriteGlPose(topDownCx, 1f - topDownCy,
                widthFraction / 2f * (flipH ? -1f : 1f),
                heightFraction / 2f * (flipV ? -1f : 1f),
                -clockwiseDegrees,
                pins == null ? null : pins.clone());
    }
}
