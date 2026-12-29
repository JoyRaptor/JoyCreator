package com.fadcam.ui.faditor.transform;

import android.graphics.RectF;

/** Harness stub: only the Host contract (the real view is an Android View). */
public class TransformOverlayView {
    public interface Host {
        boolean readQuad(float[] outQuad8);
        void readPivot(float[] outXY);
        void readFoldPivot(float[] outXY);
        void beginGesture();
        default void rebaseGesture() { }
        RectF videoRect();
        boolean writeQuad(float[] quad8);
        void writeTranslate(float dxPx, float dyPx);
        void writeSimilarity(float factor, float deltaDeg, float cxPx, float cyPx);
        void writeRotation(float deg);
        void commitGesture(String what);
        default void cancelGesture() { }
        default boolean keepsCutShort() { return false; }
        default void endUncommittedGesture(boolean cleanBodyTap) { cancelGesture(); }
        float currentRotationDeg();
        void resetObjectGeometry();
        void flip(boolean horizontal);
        default boolean supportsBend() { return false; }
        default boolean supportsFlip() { return true; }
        default boolean hasBend() { return false; }
        default int bendHandleCount() { return 0; }
        default int bendGridSide() { return 0; }
        default boolean bendHandlePosition(int i, float[] h, float[] out2) { return false; }
        default boolean bendDragTo(int i, float[] hInv, float x, float y) { return false; }
        default void beginBendGesture() { beginGesture(); }
        default void commitBendGesture(String what) { commitGesture(what); }
    }
}
