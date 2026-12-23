package com.fadcam.ui.faditor.audio.live;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.List;

/** What keeps the preview's sound lanes with the film: {@code AudioLayerSync} (a player for each piece) or {@link LiveLanes} (one mix). */
public interface LaneSync {
    /** The lanes as they are now; {@code players} is what {@link LanePlayer}s the editor holds, one for each clip. */
    void bind(@Nullable Timeline tl, @Nullable List<AudioClip> clips, @Nullable List<LanePlayer> players);

    /** Play was pressed at {@code playheadMs}: get the lanes ready, then start the film. */
    void armForPlay(long playheadMs, @NonNull Runnable startMaster);

    void parkOnPause(long playheadMs);

    /** The playhead was moved while paused (or a seek while playing). */
    void onPlayheadScrubbed(long playheadMs);

    /** About 20 times a second while something plays. */
    void tick(long playheadMs, boolean isPlaying);

    /** The same, with the moment ({@code System.nanoTime}) the playhead was at {@code playheadMs}: a busy editor tells it late. */
    default void tick(long playheadMs, boolean isPlaying, long atNs) { tick(playheadMs, isPlaying); }
}
