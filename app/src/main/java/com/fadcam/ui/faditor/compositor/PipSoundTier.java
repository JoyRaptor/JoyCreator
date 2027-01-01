package com.fadcam.ui.faditor.compositor;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.Clip;

import java.util.List;

/**
 * W1-P015 rest: sound-only players for the picture-in-pictures the preview shows as stills.
 *
 * <p>{@link OverlayVideoPreviewView} has live decoders for at most two PiPs; the rest are 400 ms stills and were
 * silent, while the export mixes every opted-in PiP's sound. This tier gives each such PiP (picked by
 * {@link PipSoundPick}) a player that decodes its SOUND only (the video track is switched off, so it costs an audio
 * decoder, not a video one), on the PiP's own clock and speed, with the same volume, pan, effect cards and voice
 * clean-up the live PiPs use ({@link AudioCardRenderersFactory}). It plays only while the master plays (a paused
 * or scrubbed preview is silent, as the live PiPs are), keeps its players between ticks, and is released with the
 * view's decoders. A player that fails stands the whole tier down for the session: the preview then goes back to
 * what it did before (stills, silent), never a crash.</p>
 */
final class PipSoundTier {

    private static final String TAG = "PipSoundTier";

    interface Host {
        float volumeFor(@NonNull Clip clip, long timelineMs);
        @NonNull Uri uriFor(@NonNull Clip clip);
    }

    private static final class Voice {
        @Nullable ExoPlayer player;
        @Nullable AudioCardRenderersFactory audio;
        @Nullable Clip clip;
        @Nullable String cleanSound;   // AUD-1c: the clean copy it was bound with
        float volume = -1f;
        @Nullable PlayingSeek seek;    // when it is sent on, as the live PiPs are
    }

    @NonNull private final Context context;
    private final long driftMs;
    @Nullable private Voice[] voices;
    private boolean failed;

    PipSoundTier(@NonNull Context context, long driftMs) {
        this.context = context;
        this.driftMs = driftMs;
    }

    /**
     * Sound exactly {@code wanted} (at most {@link PipSoundPick#CAP}) at {@code nowMs}. A PiP already bound keeps
     * its player (no re-prepare); freed players pause and wait for the next PiP.
     */
    void sync(@NonNull List<Clip> wanted, long nowMs, boolean playing, @NonNull Host host) {
        if (failed) return;
        if (wanted.isEmpty() && voices == null) return;     // never stacked: allocate nothing
        if (voices == null) voices = new Voice[PipSoundPick.CAP];
        Voice[] vs = voices;
        // keep the ones already on a wanted clip; free the rest
        boolean[] taken = new boolean[wanted.size()];
        for (Voice v : vs) {
            if (v == null || v.clip == null) continue;
            int at = wanted.indexOf(v.clip);
            // AUD-1c: a clean copy switched on or off since binding needs the other file
            if (at >= 0 && !taken[at] && java.util.Objects.equals(v.cleanSound, v.clip.getCleanSoundFile())) {
                taken[at] = true;
                continue;
            }
            v.clip = null;
            if (v.player != null && v.player.getPlayWhenReady()) v.player.pause();
        }
        // give the new ones a free voice, only while playing (a scrub never prepares a player)
        for (int w = 0; playing && w < wanted.size(); w++) {
            if (taken[w]) continue;
            for (int i = 0; i < vs.length; i++) {
                if (vs[i] == null) vs[i] = new Voice();
                if (vs[i].clip != null) continue;
                if (!bind(vs[i], wanted.get(w), host)) return;
                break;
            }
        }
        for (Voice v : vs) {
            if (v == null || v.player == null || v.clip == null) continue;
            ExoPlayer p = v.player;
            Clip clip = v.clip;
            float vol = Math.max(0f, host.volumeFor(clip, nowMs));
            if (v.audio != null) v.audio.pan(clip, nowMs - clip.getOverlayStartMs());   // AUD-1b
            if (vol != v.volume) { v.volume = vol; p.setVolume(vol); }
            float speed = Math.max(0.1f, clip.getSpeedMultiplier());
            if (!playing) {
                if (p.getPlayWhenReady()) p.pause();   // also a voice caught buffering
                if (v.seek != null) v.seek.rest();
                if (p.getPlaybackParameters().speed != speed) p.setPlaybackParameters(new PlaybackParameters(speed));
                continue;
            }
            long want = clip.overlaySourceMsAt(nowMs);
            if (OverlayVideoPreviewView.TODAY) {
                if (p.getPlaybackParameters().speed != speed) p.setPlaybackParameters(new PlaybackParameters(speed));
                if (!p.isPlaying()) {
                    p.seekTo(want);
                    p.play();
                } else if (Math.abs(p.getCurrentPosition() - want) > driftMs) {
                    p.seekTo(want);
                }
                continue;
            }
            // Sent on every tick while it loaded, it never came to sound (STU-pipwaits).
            if (v.seek == null) v.seek = new PlayingSeek(driftMs);
            int state = p.getPlaybackState();
            long to = v.seek.tick(android.os.SystemClock.elapsedRealtime(), want, p.getCurrentPosition(),
                    state != Player.STATE_READY && state != Player.STATE_ENDED, state == Player.STATE_ENDED, clip.getOutPointMs(), speed);
            if (to != PlayingSeek.STAY) p.seekTo(to);
            speed = v.seek.speed(speed, p.getPlaybackParameters().speed);      // a little faster while it is late
            if (p.getPlaybackParameters().speed != speed) p.setPlaybackParameters(new PlaybackParameters(speed));
            if (p.getPlayWhenReady() != v.seek.plays()) p.setPlayWhenReady(v.seek.plays());
        }
    }

    /** Point {@code v} at {@code clip}, building its player on first use. False when the tier stood down. */
    private boolean bind(@NonNull Voice v, @NonNull Clip clip, @NonNull Host host) {
        if (v.player == null) {
            try {
                AudioCardRenderersFactory rf = new AudioCardRenderersFactory(context);
                ExoPlayer p = new ExoPlayer.Builder(context, rf).build();
                p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build());
                p.setSeekParameters(OverlayVideoPreviewView.TODAY ? SeekParameters.CLOSEST_SYNC : SeekParameters.EXACT);
                p.setVolume(0f);
                p.addListener(new Player.Listener() {
                    @Override public void onPlayerError(@NonNull PlaybackException error) {
                        FLog.w(TAG, "PiP sound player failed: stills stay silent", error);
                        failed = true;
                        // never release a player from inside its own callback
                        new android.os.Handler(android.os.Looper.getMainLooper()).post(PipSoundTier.this::release);
                    }
                });
                v.player = p;
                v.audio = rf;
            } catch (RuntimeException e) {
                FLog.w(TAG, "could not build a PiP sound player: stills stay silent", e);
                failed = true;
                release();
                return false;
            }
        }
        v.clip = clip;
        v.seek = null;
        v.volume = -1f;
        if (v.audio != null) v.audio.bind(clip);
        // AUD-1c: sound only, so a clean copy (on the source's clock) simply replaces the file
        v.cleanSound = clip.getCleanSoundFile();
        v.player.setMediaItem(MediaItem.fromUri(v.cleanSound != null && new java.io.File(v.cleanSound).isFile()
                ? Uri.fromFile(new java.io.File(v.cleanSound)) : host.uriFor(clip)));
        v.player.prepare();
        return true;
    }

    /** Re-read the bound PiPs' effect cards and voice clean-up after an edit. */
    void refreshAudioFx() {
        Voice[] vs = voices;
        if (vs == null) return;
        for (Voice v : vs) if (v != null && v.audio != null && v.clip != null) v.audio.bind(v.clip);
    }

    void pause() {
        Voice[] vs = voices;
        if (vs == null) return;
        for (Voice v : vs) if (v != null && v.player != null) v.player.pause();
    }

    /** Let every player go (export start, the view leaving, a failure). Idempotent. */
    void release() {
        Voice[] vs = voices;
        voices = null;
        if (vs == null) return;
        for (Voice v : vs) {
            if (v == null || v.player == null) continue;
            try { v.player.release(); } catch (RuntimeException ignored) { }
            v.player = null;
            v.clip = null;
        }
    }
}
