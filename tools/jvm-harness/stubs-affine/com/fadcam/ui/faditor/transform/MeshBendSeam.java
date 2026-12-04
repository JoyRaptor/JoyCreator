package com.fadcam.ui.faditor.transform;

/** Harness stub: the affine host only forwards to the bend. */
public class MeshBendSeam {
    public boolean hasBend() { return false; }
    public int handleCount() { return 0; }
    public int gridSide() { return 0; }
    public boolean handlePosition(int i, float[] h, float[] dst2) { return false; }
    public boolean dragTo(int i, float[] hInv, float x, float y) { return false; }
    public void begin() { }
    public void commit() { }
}
