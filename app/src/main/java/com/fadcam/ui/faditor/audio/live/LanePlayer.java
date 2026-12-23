package com.fadcam.ui.faditor.audio.live;

/**
 * One sound clip of the preview, as the editor speaks to it: {@code compositor.AudioClipPreviewPlayer} (a player of its own) or
 * a clip in the mix ({@link LiveLanes}), for which place and transport are the mix's business and these calls do nothing.
 */
public interface LanePlayer {
    boolean isReady();

    void start();

    void pause();

    boolean isPlaying();

    boolean getPlayWhenReady();

    void seekTo(long sourceMs);

    long getCurrentPosition();

    /** The last source position that can be reached, 0 while unknown. */
    long getDuration();

    /** The editor's effective level: 0 shuts it; the clip's own level, curve and pan are read from the clip. */
    void setVolume(float left, float right);

    /** The clip's knobs have changed. */
    void refresh();

    void release();
}
