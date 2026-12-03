package com.fadcam.ui.faditor.sprite;

/**
 * Zoom and pan of the SpriteLab preview, kept apart from the view so it can be tested off device.
 *
 * <p>1x is "Fit": the whole frame in the box, which is how the preview always drew. The view draws
 * with {@code screen = centre + (p - centre) * zoom + pan}. Zoom is clamped to 1..8x and the pan is
 * clamped so the zoomed box always still covers the view: the art can't be flung out of reach.</p>
 */
public final class PreviewZoom {
    public static final float MIN = 1f;
    public static final float MAX = 8f;
    /** The steps the + and - buttons walk through. */
    private static final float[] STEPS = {1f, 1.5f, 2f, 3f, 4f, 6f, 8f};

    private float zoom = 1f, panX, panY;

    public float zoom() { return zoom; }
    public float panX() { return panX; }
    public float panY() { return panY; }
    public boolean isFit() { return zoom <= MIN + 0.001f; }

    /** "Fit" at 1x, otherwise a whole-number percentage such as "150%". */
    public String label() { return isFit() ? "Fit" : Math.round(zoom * 100f) + "%"; }

    /** Back to the whole frame, centred. */
    public void fit() { zoom = 1f; panX = 0f; panY = 0f; }

    /** Source pixels move this many view pixels per view pixel dragged: 1/zoom. */
    public float dragScale() { return 1f / zoom; }

    public void stepIn() {
        for (float s : STEPS) if (s > zoom + 0.001f) { zoom = s; return; }
        zoom = MAX;
    }

    public void stepOut() {
        for (int i = STEPS.length - 1; i >= 0; i--) {
            if (STEPS[i] < zoom - 0.001f) { zoom = STEPS[i]; if (isFit()) fit(); return; }
        }
        fit();
    }

    /** Set the zoom directly (about the view centre); the pan is re-clamped. */
    public void setZoom(float z, float w, float h) {
        zoom = clampZoom(z);
        clampPan(w, h);
    }

    /** Pinch: scale by {@code factor} keeping the picture point under (fx, fy) where it is. */
    public void zoomBy(float factor, float fx, float fy, float w, float h) {
        float nz = clampZoom(zoom * factor);
        float cx = w / 2f, cy = h / 2f;
        float px = cx + (fx - cx - panX) / zoom;
        float py = cy + (fy - cy - panY) / zoom;
        zoom = nz;
        panX = fx - cx - (px - cx) * nz;
        panY = fy - cy - (py - cy) * nz;
        if (isFit()) fit(); else clampPan(w, h);
    }

    public void panBy(float dx, float dy, float w, float h) {
        panX += dx;
        panY += dy;
        clampPan(w, h);
    }

    private static float clampZoom(float z) { return Math.max(MIN, Math.min(MAX, z)); }

    private void clampPan(float w, float h) {
        float mx = (zoom - 1f) * w / 2f, my = (zoom - 1f) * h / 2f;
        panX = Math.max(-mx, Math.min(mx, panX));
        panY = Math.max(-my, Math.min(my, panY));
    }
}
