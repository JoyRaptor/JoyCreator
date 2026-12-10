package com.fadcam.ui.capture.voice;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Plays a take: one clipped Media3 item per segment, in order, so the parts sound as one
 * recording. Speaks take time; {@link VoicePlayMap} does the arithmetic. Its own player, not the
 * video player's shared one. Main thread; {@link #release} when the saved view goes away.
 */
final class VoicePlayer {
    interface Listener {
        /** Playing, paused or ended changed. */
        void onPlayChanged();
    }

    private final Context app;
    private final Listener listener;
    @Nullable private ExoPlayer player;
    private VoicePlayMap map = new VoicePlayMap(new ArrayList<>());
    private VoiceTake loaded;
    private float speed = 1f;

    VoicePlayer(@NonNull Context c, @NonNull Listener l) {
        app = c.getApplicationContext();
        listener = l;
    }

    /** Loads the take (when it changed), keeping the place. */
    void load(@NonNull VoiceTake take, @NonNull VoiceStore store) {
        if (take.equals(loaded) && player != null) return;
        long at = position();
        loaded = take;
        map = new VoicePlayMap(take.plan());
        List<MediaItem> items = new ArrayList<>();
        for (VoiceSegment s : take.plan()) {
            items.add(new MediaItem.Builder()
                    .setUri(Uri.fromFile(store.resolve(s.file)))
                    .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(s.inMs).setEndPositionMs(s.outMs).build())
                    .build());
        }
        ExoPlayer p = ensure();
        if (items.isEmpty()) {
            p.clearMediaItems();
            return;
        }
        long to = Math.min(at, map.lengthMs());
        p.setMediaItems(items, map.indexAt(to), map.offsetAt(to));
        p.prepare();
    }

    long lengthMs() { return map.lengthMs(); }

    long position() {
        if (player == null || map.size() == 0) return 0;
        if (player.getPlaybackState() == Player.STATE_ENDED) return map.lengthMs();
        return map.toTake(player.getCurrentMediaItemIndex(), player.getCurrentPosition());
    }

    boolean isPlaying() { return player != null && player.getPlayWhenReady() && !ended(); }

    boolean ended() { return player != null && player.getPlaybackState() == Player.STATE_ENDED; }

    /** Plays; from the start when it had reached the end. */
    void play() {
        if (player == null || map.size() == 0) return;
        if (ended()) seek(0);
        player.play();
    }

    void pause() { if (player != null) player.pause(); }

    void seek(long takeMs) {
        if (player == null || map.size() == 0) return;
        long t = Math.max(0, Math.min(takeMs, map.lengthMs()));
        player.seekTo(map.indexAt(t), map.offsetAt(t));
    }

    float speed() { return speed; }

    void setSpeed(float s) {
        speed = s;
        if (player != null) player.setPlaybackParameters(new PlaybackParameters(s));
    }

    void release() {
        if (player != null) {
            player.release();
            player = null;
        }
        loaded = null;
    }

    private ExoPlayer ensure() {
        if (player != null) return player;
        ExoPlayer p = new ExoPlayer.Builder(app).build();
        p.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true);
        p.setPlaybackParameters(new PlaybackParameters(speed));
        p.addListener(new Player.Listener() {
            @Override public void onEvents(@NonNull Player pl, @NonNull Player.Events e) {
                if (e.containsAny(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_IS_PLAYING_CHANGED)) listener.onPlayChanged();
            }
        });
        player = p;
        return p;
    }
}
