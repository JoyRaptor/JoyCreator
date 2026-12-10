package com.fadcam.ui.faditor.puppet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

/**
 * P010 stage 2: THE THING THE PINS ARE ON. A picture overlay or a picture-in-picture video.
 *
 * <p>The pin tool was written against a picture overlay, and everything it does to one goes
 * through these few calls: the rig, the mesh the rig builds, the item's own clock and its span.
 * So the editor's pin code holds one of these instead of a picture, and a video PiP plugs into the
 * same pins, bones, keys, takes and undo without a second copy of any of it. The two differences
 * that are real stay explicit: a video frame has no alpha to trace ({@link #isVideoFrame}), and it
 * sits on the screen in a different place (the editor reads that per kind).
 *
 * <p>Identity is the model object's: two subjects for the same picture or clip are equal.
 */
public interface PuppetSubject {

    /** The rig, or null when this object has never been rigged. */
    @Nullable PuppetRig getPuppet();

    void setPuppet(@Nullable PuppetRig rig);

    /** The rig, made on first use. */
    @NonNull
    default PuppetRig getOrCreatePuppet() {
        PuppetRig r = getPuppet();
        if (r == null) {
            r = new PuppetRig();
            setPuppet(r);
        }
        return r;
    }

    /** The one mesh field, shared with the hand bend; renderers draw whatever it holds. */
    @Nullable MeshWarpSpec getMesh();

    void setMesh(@Nullable MeshWarpSpec mesh);

    /** Timeline milliseconds to the clock the mesh's keys are written on. */
    long meshLocalTime(long timelineMs);

    /** Where the object starts on the timeline, in milliseconds. */
    long getStartMs();

    /** Where it ends on the timeline, in milliseconds. */
    long getEndMs();

    /**
     * True for a video frame: opaque edge to edge, so the mesh is the frame's rectangle
     * ({@code PuppetMeshBuilder.buildFrame}) and the edge sliders have nothing to act on.
     */
    boolean isVideoFrame();

    /** The model object (a picture overlay or a clip): what identity and selection compare. */
    @NonNull Object model();
}
