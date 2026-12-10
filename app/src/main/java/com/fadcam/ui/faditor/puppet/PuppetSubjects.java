package com.fadcam.ui.faditor.puppet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.compositor.PipBend;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec;

/**
 * P010 stage 2: the two kinds of {@link PuppetSubject}. A picture overlay keeps every behaviour it
 * had (these forward to its own methods, unchanged); a video PiP clip stores its rig beside the
 * mesh it already carried for the hand bend, and keys on clip-local time ({@link PipBend#localMs}),
 * the clock both of its renderers already read the bend on.
 */
public final class PuppetSubjects {

    private PuppetSubjects() { }

    /** A picture overlay's pins. */
    @NonNull
    public static PuppetSubject of(@NonNull TextOverlayItem item) {
        return new Picture(item);
    }

    /** A video PiP clip's pins. */
    @NonNull
    public static PuppetSubject of(@NonNull Clip clip) {
        return new Video(clip);
    }

    /** Same object underneath (null-safe). */
    public static boolean same(@Nullable PuppetSubject a, @Nullable PuppetSubject b) {
        if (a == null || b == null) return a == b;
        return a.model() == b.model();
    }

    /** Is {@code model} the object these pins are on? */
    public static boolean isOn(@Nullable PuppetSubject s, @Nullable Object model) {
        return s != null && model != null && s.model() == model;
    }

    /** The clip under a video subject, or null for a picture. */
    @Nullable
    public static Clip clipOf(@Nullable PuppetSubject s) {
        return s != null && s.model() instanceof Clip ? (Clip) s.model() : null;
    }

    /** The picture under a picture subject, or null for a video. */
    @Nullable
    public static TextOverlayItem pictureOf(@Nullable PuppetSubject s) {
        return s != null && s.model() instanceof TextOverlayItem ? (TextOverlayItem) s.model() : null;
    }

    private abstract static class Base implements PuppetSubject {
        @Override public final boolean equals(Object o) {
            return o instanceof PuppetSubject && ((PuppetSubject) o).model() == model();
        }

        @Override public final int hashCode() { return System.identityHashCode(model()); }
    }

    private static final class Picture extends Base {
        private final TextOverlayItem item;

        Picture(TextOverlayItem item) { this.item = item; }

        @Nullable @Override public PuppetRig getPuppet() { return item.getPuppet(); }
        @Override public void setPuppet(@Nullable PuppetRig rig) { item.setPuppet(rig); }
        @Nullable @Override public MeshWarpSpec getMesh() { return item.getMesh(); }
        @Override public void setMesh(@Nullable MeshWarpSpec mesh) { item.setMesh(mesh); }
        @Override public long meshLocalTime(long timelineMs) { return item.meshLocalTime(timelineMs); }
        @Override public long getStartMs() { return item.getStartMs(); }
        @Override public long getEndMs() { return item.getEndMs(); }
        @Override public boolean isVideoFrame() { return false; }
        @NonNull @Override public Object model() { return item; }
    }

    private static final class Video extends Base {
        private final Clip clip;

        Video(Clip clip) { this.clip = clip; }

        @Nullable @Override public PuppetRig getPuppet() { return clip.getPuppet(); }
        @Override public void setPuppet(@Nullable PuppetRig rig) { clip.setPuppet(rig); }
        @Nullable @Override public MeshWarpSpec getMesh() { return clip.getMesh(); }
        @Override public void setMesh(@Nullable MeshWarpSpec mesh) { clip.setMesh(mesh); }
        @Override public long meshLocalTime(long timelineMs) { return PipBend.localMs(clip, timelineMs); }
        @Override public long getStartMs() { return clip.getOverlayStartMs(); }
        @Override public long getEndMs() {
            return clip.getOverlayStartMs() + Math.max(0L, clip.getTrimmedDurationMs());
        }
        @Override public boolean isVideoFrame() { return true; }
        @NonNull @Override public Object model() { return clip; }
    }
}
