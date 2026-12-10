package com.fadcam.ui.faditor.player;

/**
 * Where a wipe shows the incoming clip, as the export's wipe shaders draw it
 * ({@code assets/gl_transitions/Wipe*.glsl}, pinned by TransitionDirectionTest): Wipe Left reveals the new
 * clip from the RIGHT edge, Wipe Right from the left, Wipe Up from the bottom, Wipe Down from the top, and the
 * whole new picture is squeezed into the revealed band (the shader samples it with {@code uv / progress}).
 *
 * <p>STU-5m (12-10): the editor's painters revealed it from the named side and unsqueezed (left half at 50%),
 * the opposite of the export, so a paused or playing wipe showed the other half of the picture.</p>
 *
 * <p>Screen coordinates (y grows downwards). Pure Java so the JVM harness checks it (WipeRevealTest).</p>
 */
public final class WipeReveal {

    private WipeReveal() {}

    /**
     * The band the new clip fills inside the picture box {@code [l, t, r, b]} at {@code progress} (0..1) for a
     * wipe in {@code direction} ("left", "right", "up", "down"): returns {@code {l, t, r, b}}. The caller draws
     * the whole incoming frame into this band.
     */
    public static float[] band(float l, float t, float r, float b, String direction, float progress) {
        float p = Math.max(0f, Math.min(1f, progress));
        float w = r - l, h = b - t;
        switch (direction) {
            case "left":  return new float[] {r - w * p, t, r, b};
            case "right": return new float[] {l, t, l + w * p, b};
            case "up":    return new float[] {l, b - h * p, r, b};
            case "down":
            default:      return new float[] {l, t, r, t + h * p};
        }
    }
}
