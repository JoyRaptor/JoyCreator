package com.fadcam.ui.faditor.sprite;

/**
 * Zoom of the sprite editor's preview (audit Sprite row 10: "Preview zoom and a Fit-preview button").
 * Pure maths so it is tested off the phone. "Fit" (100%) is the whole frame in the box; the other steps
 * scale the picture about the middle of the box so a pivot or a pixel edge can be judged up close.
 */
public final class PreviewZoom {
    /** The steps, in percent. The first is Fit. */
    public static final int[] STEPS = {100, 200, 300, 400, 600, 800};
    private int at = 0;

    public int percent() { return STEPS[at]; }
    public float factor() { return STEPS[at] / 100f; }
    public boolean isFit() { return at == 0; }
    public void fit() { at = 0; }
    public void zoomIn() { if (at < STEPS.length - 1) at++; }
    public void zoomOut() { if (at > 0) at--; }
    /** One tap on the zoom button: next step, and after the last one back to Fit. */
    public void cycle() { at = (at + 1) % STEPS.length; }
    public String label() { return isFit() ? "Fit" : percent() + "%"; }

    /**
     * A rectangle (l,t,r,b) scaled about the centre of the box (bl,bt,br,bb). Returns {l,t,r,b}.
     * At Fit it comes back unchanged.
     */
    public float[] apply(float l, float t, float r, float b, float bl, float bt, float br, float bb) {
        float f = factor();
        float cx = (bl + br) / 2f, cy = (bt + bb) / 2f;
        return new float[]{cx + (l - cx) * f, cy + (t - cy) * f, cx + (r - cx) * f, cy + (b - cy) * f};
    }
}
