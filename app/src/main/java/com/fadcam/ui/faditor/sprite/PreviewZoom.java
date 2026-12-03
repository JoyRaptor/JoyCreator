package com.fadcam.ui.faditor.sprite;

/**
 * How far the Sprite Lab preview is magnified, for LOOKING only: it never touches the art's
 * own scale, so the saved sheet is unchanged. 100% is "Fit" (the whole cell in the box); the
 * Fit button returns there exactly, so there is always a way back.
 */
public final class PreviewZoom {
    public static final float MIN = 1f;
    public static final float MAX = 8f;
    private static final float STEP = 1.5f;

    private float zoom = MIN;

    public float zoom() { return zoom; }

    public boolean isFit() { return zoom == MIN; }

    public void zoomIn() { setZoom(zoom * STEP); }

    public void zoomOut() { setZoom(zoom / STEP); }

    public void fit() { zoom = MIN; }

    public void setZoom(float z) {
        zoom = Math.max(MIN, Math.min(MAX, z));
        if (zoom < MIN * 1.01f) zoom = MIN;   // snap home so zoom-out lands on Fit, not 100.4%
    }

    /** What the readout says: "Fit" at rest, otherwise a percent. */
    public String label() { return isFit() ? "Fit" : Math.round(zoom * 100f) + "%"; }

    /** Scale coordinate {@code v} about the centre {@code c}. */
    public float about(float v, float c) { return c + (v - c) * zoom; }
}
