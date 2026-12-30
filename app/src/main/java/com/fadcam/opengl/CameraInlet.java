package com.fadcam.opengl;

import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.Matrix;
import android.os.Handler;
import android.view.Surface;

/** Where one camera (or the screen) draws, and its newest picture as the painter has it. Drawing thread only, but for the size. */
final class CameraInlet {
    final int texture;
    final Surface into;
    /** From a place in the picture to the place in the texture, as the camera says. */
    final float[] lie = new float[16];
    private final SurfaceTexture sheet;
    private volatile boolean waiting;
    private boolean seen;
    /** The long side over the short one, 0 = not told. */
    private volatile float shape;

    CameraInlet(int w, int h, Handler thread, Runnable came) {
        texture = GlBits.texture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES);
        sheet = new SurfaceTexture(texture);
        sheet.setDefaultBufferSize(w, h);
        into = new Surface(sheet);
        Matrix.setIdentityM(lie, 0);
        sheet.setOnFrameAvailableListener(t -> {
            cc.joycreator.record.TakeTimes.mark("first picture from the camera");
            waiting = true;
            came.run();
        }, thread);
    }

    /** Takes in the newest picture. False when there is no newer one. */
    boolean take() {
        if (!waiting) return false;
        waiting = false;
        sheet.updateTexImage();
        sheet.getTransformMatrix(lie);
        seen = true;
        return true;
    }

    /** The picture just taken counts as new once more: it has not been filmed. */
    void keep() {
        waiting = true;
    }

    boolean hasPicture() {
        return seen;
    }

    /** When the picture was taken, by the camera's own clock. */
    long taken() {
        return sheet.getTimestamp();
    }

    void buffer(int w, int h) {
        sheet.setDefaultBufferSize(w, h);
    }

    void size(int w, int h) {
        buffer(w, h);
        shape = Math.max(w, h) / (float) Math.min(w, h);
    }

    float shape(float otherwise) {
        return shape > 0f ? shape : otherwise;
    }

    /** It tells of no more pictures. */
    void hush() {
        sheet.setOnFrameAvailableListener(null);
    }

    void release() {
        into.release();
        sheet.release();
    }
}
