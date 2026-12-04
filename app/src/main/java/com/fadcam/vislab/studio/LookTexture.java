package com.fadcam.vislab.studio;

import android.opengl.GLES30;

import androidx.annotation.NonNull;

/**
 * A finished VisLab frame handed to Studio's export as a texture in Media3's share group
 * ({@link StudioVis#renderTexture}). On Media3's GL thread: {@link #waitReady} before sampling
 * {@link #texId}, {@link #sampled} after the draw that samples it. Rows run bottom-up (GL's order);
 * the colour is premultiplied.
 */
public final class LookTexture {

    public final int texId;
    public final int width, height;
    private final LookTextures owner;
    private final int slot;
    private long ready;

    LookTexture(@NonNull LookTextures owner, int slot, int width, int height, long readyFence) {
        this.owner = owner;
        this.slot = slot;
        this.texId = owner.texture(slot);
        this.width = width;
        this.height = height;
        this.ready = readyFence;
    }

    /** Media3's GL thread: the GPU waits here until VisLab's drawing of this frame is done. */
    public void waitReady() {
        if (ready == 0) return;
        GLES30.glWaitSync(ready, 0, GLES30.GL_TIMEOUT_IGNORED);
        GLES30.glDeleteSync(ready);
        ready = 0;
    }

    /** Media3's GL thread, after the draw that samples it: VisLab may draw into it again once that is done. */
    public void sampled() {
        long f = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
        GLES30.glFlush();
        long old = owner.consumed.getAndSet(slot, f);
        if (old != 0) GLES30.glDeleteSync(old);
    }

    /** A frame the export gave up on: its fence is not waited on by anyone. Any thread with a share-group context. */
    void drop() {
        if (ready != 0) {
            GLES30.glDeleteSync(ready);
            ready = 0;
        }
    }
}
