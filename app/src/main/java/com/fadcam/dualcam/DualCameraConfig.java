package com.fadcam.dualcam;

import androidx.annotation.NonNull;

import java.io.Serializable;

/**
 * How two cameras share one film: which one fills it, and where the other's small picture sits. The names of the choices are
 * what is kept in the settings, so they never change.
 */
public final class DualCameraConfig implements Serializable {

    public enum PipPosition { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

    /** How wide the small picture is, as a part of the film's width. */
    public enum PipSize {
        SMALL(.2f), MEDIUM(.3f), LARGE(.4f);

        public final float ratio;

        PipSize(float ratio) { this.ratio = ratio; }
    }

    /** The camera that fills the film. */
    public enum PrimaryCamera { BACK, FRONT }

    private final PipPosition corner;
    private final PipSize size;
    private final PrimaryCamera first;
    private final boolean border, round;
    private final int marginDp;

    private DualCameraConfig(Builder b) {
        corner = b.corner;
        size = b.size;
        first = b.first;
        border = b.border;
        round = b.round;
        marginDp = b.marginDp;
    }

    /** The back camera fills it, the front one in the middle size at the bottom right. */
    @NonNull public static DualCameraConfig defaultConfig() { return new Builder().build(); }

    @NonNull public PipPosition getPipPosition() { return corner; }

    @NonNull public PipSize getPipSize() { return size; }

    @NonNull public PrimaryCamera getPrimaryCamera() { return first; }

    public boolean isShowPipBorder() { return border; }

    public boolean isRoundPipCorners() { return round; }

    public int getPipMarginDp() { return marginDp; }

    /** For the log, and for telling two choices apart. */
    @NonNull @Override public String toString() {
        return first + " first, the other " + size + " at " + corner + (border ? ", border" : "") + (round ? ", round" : "") + ", " + marginDp + " dp in";
    }

    public static final class Builder {
        private PipPosition corner = PipPosition.BOTTOM_RIGHT;
        private PipSize size = PipSize.MEDIUM;
        private PrimaryCamera first = PrimaryCamera.BACK;
        private boolean border = true, round = true;
        private int marginDp = 12;

        public Builder() { }

        /** Starts from what is chosen now. */
        public Builder(@NonNull DualCameraConfig now) {
            corner = now.corner;
            size = now.size;
            first = now.first;
            border = now.border;
            round = now.round;
            marginDp = now.marginDp;
        }

        @NonNull public Builder pipPosition(@NonNull PipPosition to) { corner = to; return this; }

        @NonNull public Builder pipSize(@NonNull PipSize to) { size = to; return this; }

        @NonNull public Builder primaryCamera(@NonNull PrimaryCamera to) { first = to; return this; }

        @NonNull public Builder showPipBorder(boolean on) { border = on; return this; }

        @NonNull public Builder roundPipCorners(boolean on) { round = on; return this; }

        @NonNull public Builder pipMarginDp(int dp) { marginDp = Math.max(0, dp); return this; }

        @NonNull public DualCameraConfig build() { return new DualCameraConfig(this); }
    }
}
