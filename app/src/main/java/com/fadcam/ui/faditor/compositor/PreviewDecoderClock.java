package com.fadcam.ui.faditor.compositor;

import androidx.annotation.Nullable;
import androidx.media3.common.Player;
import androidx.media3.common.Player.PositionInfo;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.video.VideoFrameMetadataListener;

import com.fadcam.ui.faditor.motion.PreviewMotionClock;
import com.fadcam.ui.faditor.player.DrawnFrame;

import java.util.function.Consumer;

/**
 * Follows the frames of the decoder currently routed to a compositor surface.
 * A player has one frame listener; {@link DrawnFrame} is it, and passes every frame on to this clock (STU-8c).
 */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
final class PreviewDecoderClock {
    /**
     * A decoder time {@code mediaOriginUs} lands on editor time {@code editorOriginUs}; frames are
     * latched only inside {@code [editorStartUs, editorEndUs)}, which is the clip less any
     * transition overlap at either end (FxLivePreviewController#bindMotionClock).
     * {@code passBound}: one pass of a loop the legacy player replays by seeking back, so a seek
     * in the same window starts another pass and this anchor no longer holds.
     */
    record Anchor(Object windowUid, long mediaOriginUs, long editorOriginUs, long editorStartUs,
                  long editorEndUs, float speed, @Nullable String footageSourceKey, boolean passBound) {
        long toEditorUs(long sourceUs) {
            return editorOriginUs + Math.round((sourceUs - mediaOriginUs) / (double) speed);
        }
    }

    private final PreviewMotionClock frames;
    private final Consumer<Boolean> onPaused;
    @Nullable private ExoPlayer player;
    @Nullable private Anchor anchor;
    @Nullable private VideoFrameMetadataListener metadata;
    private final Player.Listener discontinuity = new Player.Listener() {
        @Override
        public void onPositionDiscontinuity(PositionInfo previous, PositionInfo current, int reason) {
            // Clear the latch immediately, before a frame from the old location can be drawn.
            frames.reset();
            if (previous.mediaItemIndex == current.mediaItemIndex && anchor != null && player != null
                    && !anchor.passBound
                    && previous.periodUid != null && previous.periodUid.equals(current.periodUid)) {
                installMetadataListener();
            } else {
                anchor = null;
            }
        }

        @Override
        public void onEvents(Player player, Player.Events events) {
            if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED)
                    || events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)
                    || events.contains(Player.EVENT_POSITION_DISCONTINUITY)) {
                publishPause();
            }
        }
    };

    PreviewDecoderClock(PreviewMotionClock frames, Consumer<Boolean> onPaused) {
        this.frames = frames;
        this.onPaused = onPaused;
    }

    void bind(@Nullable ExoPlayer nextPlayer, @Nullable Anchor nextAnchor) {
        if (nextPlayer == null || nextAnchor == null) {
            clear();
            return;
        }
        if (nextPlayer == player && nextAnchor.equals(anchor)) return;
        clear();
        player = nextPlayer;
        anchor = nextAnchor;
        nextPlayer.addListener(discontinuity);
        installMetadataListener();
        publishPause();
    }

    @Nullable Anchor anchor() { return anchor; }

    void clear() {
        if (player == null) return;
        frames.reset();
        if (metadata != null) DrawnFrame.unfollow(player, metadata);
        player.removeListener(discontinuity);
        metadata = null;
        anchor = null;
        player = null;
        publishPause();
    }

    private void publishPause() {
        onPaused.accept(player != null && anchor != null && anchor.footageSourceKey != null
                && !player.getPlayWhenReady() && player.getPlaybackState() == Player.STATE_READY);
    }

    private void installMetadataListener() {
        ExoPlayer currentPlayer = player;
        Anchor currentAnchor = anchor;
        if (currentPlayer == null || currentAnchor == null) return;
        if (metadata != null) DrawnFrame.unfollow(currentPlayer, metadata);
        long generation = frames.reset();
        metadata = (presentationUs, releaseNs, format, mediaFormat) -> {
            long editorUs = currentAnchor.toEditorUs(presentationUs);
            if (editorUs >= currentAnchor.editorStartUs && editorUs < currentAnchor.editorEndUs) {
                frames.onFrame(generation, releaseNs, editorUs, presentationUs,
                        currentAnchor.footageSourceKey);
            }
        };
        DrawnFrame.on(currentPlayer).setNext(metadata);
    }
}
