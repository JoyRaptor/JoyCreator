package com.fadcam.ui.faditor.sprite;

/**
 * Zoom and pan of the sprite editor's preview (SpriteLab "preview zoom and a Fit-preview button").
 * Pure maths so it is tested off the phone. 1x is "Fit": the whole frame in the box, no pan.
 * Zoom is about the box centre; the pan is clamped so the picture always covers the box.
 */
public final class PreviewZoom {
    public static final float MAX = 8f;
    private static final float[] STEPS = {1f, 1.5f, 2f, 3f, 4f, 6f, 8f};

    private float zoom = 1f, panX = 0f, panY = 0f;

    public float zoom() { return zoom; }
    public float panX() { return panX; }
    public float panY() { return panY; }
    public boolean isFit() { return zoom <= 1.0001f; }

    /** "100%" at Fit, "200%" at 2x. */
    public String label() { return Math.round(zoom * 100f) + "%"; }

    /** Back to the whole frame, centred. */
    public void fit() { zoom = 1f; panX = 0f; panY = 0f; }

    public void stepIn(float w, float h) {
        for (float s : STEPS) if (s > zoom + 0.001f) { setZoom(s, w, h); return; }
        setZoom(MAX, w, h);
    }

    public void stepOut(float w, float h) {
        for (int i = STEPS.length - 1; i >= 0; i--) if (STEPS[i] < zoom - 0.001f) { setZoom(STEPS[i], w, h); return; }
        fit();
    }

    /** Pinch: multiply the zoom, keeping the content under (fx, fy) where it is. */
    public void zoomAround(float factor, float fx, float fy, float w, float h) {
        float old = zoom;
        float nz = Math.max(1f, Math.min(MAX, old * factor));
        if (nz <= 1.0001f) { fit(); return; }
        // content point under the finger: c = (f - centre - pan) / zoom; keep it under f.
        float cx = (fx - w / 2f - panX) / old, cy = (fy - h / 2f - panY) / old;
        zoom = nz;
        panX = fx - w / 2f - cx * nz;
        panY = fy - h / 2f - cy * nz;
        clamp(w, h);
    }

    /** Hand tool: slide the picture by a drag, in view pixels. */
    public void pan(float dx, float dy, float w, float h) {
        panX += dx; panY += dy;
        clamp(w, h);
    }

    /** View point to the unzoomed content point it shows. */
    public float[] toContent(float x, float y, float w, float h) {
        return new float[] {(x - w / 2f - panX) / zoom + w / 2f, (y - h / 2f - panY) / zoom + h / 2f};
    }

    /** Content pixels per view pixel for a drag: a zoomed picture moves less per finger-pixel. */
    public float dragScale() { return 1f / zoom; }

    private void setZoom(float z, float w, float h) {
        if (z <= 1.0001f) { fit(); return; }
        float k = z / zoom;
        zoom = z;
        panX *= k; panY *= k;
        clamp(w, h);
    }

    private void clamp(float w, float h) {
        float mx = (zoom - 1f) * w / 2f, my = (zoom - 1f) * h / 2f;
        panX = Math.max(-mx, Math.min(mx, panX));
        panY = Math.max(-my, Math.min(my, panY));
    }
}
