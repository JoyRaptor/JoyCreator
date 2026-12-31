package com.fadcam.ui.faditor.player;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.content.Context;
import android.os.SystemClock;
import android.media.audiofx.LoudnessEnhancer;
import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.ui.PlayerView;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.compositor.MasterPlaybackEngine;

/**
 * Manages ExoPlayer lifecycle for the Faditor editor.
 *
 * <p>Binds to an Activity lifecycle to auto-pause on background and release on destroy.
 * Handles single-clip playback with manual trim bounds (no ClippingConfiguration)
 * to support fragmented MP4 and SAF content:// URIs reliably.</p>
 *
 * <p><b>M-COMP-0 (gapless master playback):</b> when {@link #GAPLESS_ENGINE} is on and the
 * project is a plain-cut single track (PLUS L1: any NORMAL-mode loop-extension clips; PLUS L2:
 * PING_PONG loop clips whose reversed segment is baked/cached — see PLAN_LOOP_PINGPONG.md), this
 * manager delegates its single-clip public API to a {@link MasterPlaybackEngine} that plays the
 * whole track as one pre-buffered ClippingConfiguration playlist — so plain cuts, loop-extension
 * wraps, AND true ping-pong reverse legs (played from a baked reversed file) all cross warm (no
 * cold re-prepare / boundary freeze, no poll-based seekTo(0)). All position/seek/transport calls
 * are preserved as clip-local (CONTINUOUS across a looped clip's reps — see
 * {@link MasterPlaybackEngine#getCurrentPositionInWindow()}) so {@code FaditorEditorActivity}'s
 * polling loop is unchanged. IMAGE clips play as native media3 image windows (P0 fix 2026-07-07 —
 * a freeze-frame insert no longer disqualifies the whole project). STILL loop clips, transitions,
 * and PING_PONG clips whose reverse bake isn't ready yet fall back to the legacy single-clip path
 * below (for the last, that means a FORWARD-TAIL preview until the bake completes and a rebuild
 * promotes it). See {@code MasterPlaybackEngine} for details.</p>
 */
public class FaditorPlayerManager implements DefaultLifecycleObserver {

    private static final String TAG = "FaditorPlayerManager";
    private static final long SEEK_GRACE_MS = 250L;

    /**
     * M-COMP-0 feature flag. When true and the project is eligible (plain cuts only), the master
     * track plays as a gapless ClippingConfiguration playlist. DEFAULT ON — device acceptance on
     * the Note 9 sandbox showed no regressions on the plain-cut path and the boundary freeze is
     * eliminated; ineligible projects transparently keep today's engine. Flip to false to force
     * every project back to the legacy per-seam single-clip path.
     */
    public static final boolean GAPLESS_ENGINE = true;

    @Nullable
    private ExoPlayer player;

    @Nullable
    private PlayerView playerView;

    // ── M-COMP-0 gapless engine (null unless flag on AND project eligible) ──
    @Nullable
    private MasterPlaybackEngine gaplessEngine;

    /** AUD-1b: the playing clip's pan at the playhead (called on every playhead tick). */
    public void refreshAudioPan() {
        if (gaplessEngine != null) gaplessEngine.refreshAudioPan();
    }

    /**
     * AUD-1c: a main-track clip's clean-up copy was made, switched On or Off, or reverted. The copy is part of the
     * clip's media source, so the playlist is rebuilt where it is (gapless), or the playing clip re-prepared at its
     * position (single-clip path).
     */
    public void refreshCleanSound(@NonNull Clip clip) {
        if (gapless()) {
            rebuildGaplessTimeline();
            return;
        }
        if (player == null || currentClip == null || !currentClip.getId().equals(clip.getId())) return;
        long at = player.getCurrentPosition();
        boolean playing = player.getPlayWhenReady();
        needsPrepare = true;
        preparePlayer(currentClip);
        pendingSeekMs = at;
        player.setPlayWhenReady(playing);
    }

    /** AUD-1: a main-track clip's sound cards or voice clean-up changed; the spine re-reads them. */
    public void refreshAudioFx() {
        if (gaplessEngine != null) gaplessEngine.refreshAudioFx();
    }
    /** The film as it is now: Undo, Joybot and a change made elsewhere each put a new one in the editor's hands. */
    @Nullable
    private java.util.function.Supplier<Timeline> film;

    @Nullable
    private Timeline film() { return film == null ? null : film.get(); }

    @Nullable
    private MasterPlaybackEngine.SourceResolver gaplessResolver;
    @Nullable
    private MasterPlaybackEngine.SeamListener gaplessSeamListener;
    /** Rank-1: forwarded to every engine built so a reverse-leg decode failure poisons that clip's
     *  reversed URI + rebuilds (per-clip forward degrade) instead of a whole-timeline blackout. */
    @Nullable
    private MasterPlaybackEngine.ErrorRecoveryListener gaplessErrorRecoveryListener;
    @Nullable
    private String exportResumeClipId;
    private long exportResumePosMs = 0L;
    @Nullable
    private String gaplessResumeClipId;
    private long gaplessResumePosMs = 0L;
    /**
     * Listeners registered via {@link #addListener(Player.Listener)}. Retained so that every time
     * the gapless engine builds a NEW {@link ExoPlayer} (initial prepare, trim rebuild, onStart /
     * after-export re-acquire), they are re-attached to the player actually rendering — otherwise
     * the activity's play-state / video-size / duration-correction callbacks would silently stop
     * firing after the first engine teardown.
     */
    @NonNull
    private final java.util.List<Player.Listener> registeredListeners = new java.util.ArrayList<>();

    @NonNull
    private final Context context;

    @Nullable
    private Clip currentClip;

    private boolean playWhenReady = false;
    private long lastPosition = 0;

    /** LoudnessEnhancer for volume amplification above 100%. */
    @Nullable
    private LoudnessEnhancer loudnessEnhancer;

    /**
     * F6 (PERF_SPEC_LONGFILE_20260718): builds a moof-indexed, seekable MediaSource for a
     * RAW fragmented MP4 in seconds (the same VLC-like path SharedPlayer uses) — so the
     * legacy single-clip path can actually PLAY/seek a raw fMP4 without the 40s remux that
     * F1 removed. Without this, a raw fMP4 handed to plain setMediaItem has no seek map:
     * seekTo(trimStart) lands nowhere and every clip reads as instantly ENDED, so playback
     * auto-advances clip→clip and sticks (the regression F1 exposed). Lazily created.
     */
    @Nullable
    private cc.joycreator.film.RawFilm fmp4SourceFactory;

    // ── Manual trim bounds (replaces ClippingConfiguration) ──────────
    private long trimStartMs = 0;
    private long trimEndMs = Long.MAX_VALUE;

    /** Pending seek after player becomes READY (e.g. after prepare). */
    private long pendingSeekMs = -1;
    /**
     * A film was put in and has not been READY yet. The player can drop a seek made now, so the place stays queued for
     * READY too: a clip selected or left in front by a delete sat at its file's first picture, before its own in-point (12-29).
     */
    private boolean filmLoading;
    private long lastSeekRequestMs = -1L;
    /** STU-5p diagnostic: the editor's timing-trace extra turns on discontinuity/state lines (tag PreviewTiming). */
    public static volatile boolean timingTrace = false;

    /** Whether the media source needs re-preparation (URI changed). */
    private boolean needsPrepare = true;

    /** For the player that holds one film at a time; the engine has its own. */
    private final com.fadcam.ui.faditor.compositor.ChipRetry chipRetry =
            new com.fadcam.ui.faditor.compositor.ChipRetry(() -> this.player);

    /** Internal listener for handling pending seeks and playback state. */
    private final Player.Listener internalListener = new Player.Listener() {
        @Override
        public void onPlaybackStateChanged(int playbackState) {
            String stateStr;
            switch (playbackState) {
                case Player.STATE_IDLE: stateStr = "IDLE"; break;
                case Player.STATE_BUFFERING: stateStr = "BUFFERING"; break;
                case Player.STATE_READY: stateStr = "READY"; break;
                case Player.STATE_ENDED: stateStr = "ENDED"; break;
                default: stateStr = "UNKNOWN(" + playbackState + ")";
            }
            FLog.d(TAG, "Playback state: " + stateStr + ", pendingSeek=" + pendingSeekMs);
            if (timingTrace && player != null) FLog.i("PreviewTiming", "state " + stateStr
                    + " raw=" + player.getCurrentPosition() + " trimStart=" + trimStartMs);

            if (playbackState == Player.STATE_READY) { chipRetry.ready(); filmLoading = false; }
            if (playbackState == Player.STATE_READY && pendingSeekMs >= 0) {
                // Already at the start (or just past it, having played while it buffered): leave it. Seeking back here
                // re-played the first frames of every clip that started at its in-point (STU-5p).
                long raw = player != null ? player.getCurrentPosition() : -1L;
                boolean alreadyThere = raw >= pendingSeekMs && raw - pendingSeekMs < 250L;
                if (player != null && !alreadyThere) {
                    FLog.d(TAG, "Executing pending seek to " + pendingSeekMs + "ms (absolute)");
                    player.seekTo(pendingSeekMs);
                }
                pendingSeekMs = -1;
            }
        }

        @Override
        public void onPositionDiscontinuity(@NonNull Player.PositionInfo oldPosition,
                @NonNull Player.PositionInfo newPosition, int reason) {
            if (timingTrace) FLog.i("PreviewTiming", "discontinuity reason=" + reason
                    + " old=" + oldPosition.positionMs + " new=" + newPosition.positionMs
                    + " trimStart=" + trimStartMs + " state=" + (player != null ? player.getPlaybackState() : -1));
        }

        @Override
        public void onPlayerError(@NonNull androidx.media3.common.PlaybackException error) {
            FLog.e(TAG, "Player error: " + error.getMessage()
                    + ", code=" + error.errorCode, error);
            if (com.fadcam.ui.faditor.compositor.VideoChip.isRefusal(error.errorCode)) chipRetry.refused();
        }
    };

    public FaditorPlayerManager(@NonNull Context context) {
        this.context = context.getApplicationContext();
    }

    /** STU-1te: the players were let go behind another app and made again; the picture is still to be put back. */
    private boolean cameBack;
    /** The speed the released player had: a new one starts at 1x. */
    @Nullable private androidx.media3.common.PlaybackParameters lastSpeed;

    /** True once after the editor came back from behind another app with a film loaded. */
    public boolean takeCameBack() {
        boolean was = cameBack;
        cameBack = false;
        return was;
    }

    /**
     * Give {@code p}'s video another surface. Paused, the picture stays the frame it was (STU-1ta): the decoder
     * sends a new surface only the NEXT frame it has ready, so the film went on by one at the first title. An exact
     * seek to the frame on screen draws that one again, whatever kind of seek the last scrub left set.
     */
    public void moveVideo(@NonNull ExoPlayer p, @NonNull Runnable move) {
        final boolean paused = !p.getPlayWhenReady();
        // An exact seek shows the first frame at or after its time: a frame drawn ahead of the clock IS the clock's.
        final long clock = p.getCurrentPosition();
        long at = Math.min(clock, PausedFrame.restAt(clock, DrawnFrame.on(p).positionMs(p)));
        if (p == player) at = Math.max(at, Math.min(trimStartMs, trimEndMs));
        move.run();
        if (!paused) return;
        SeekParameters was = p.getSeekParameters();
        p.setSeekParameters(SeekParameters.EXACT);
        // The player skips a seek to the millisecond it is already at, and draws nothing (Media3 1.9.1; Note 9, 12-23:
        // the first title still took frame 0 to 1). One step aside first makes the seek that counts a real one.
        p.seekTo(p.getCurrentMediaItemIndex(), at > 0 ? at - 1 : 1);
        p.seekTo(p.getCurrentMediaItemIndex(), at);
        p.setSeekParameters(was);
    }

    // ── Lifecycle ────────────────────────────────────────────────────

    @Override
    public void onStart(@NonNull LifecycleOwner owner) {
        if (currentClip != null) cameBack = true;
        initializePlayer();
        reacquireGaplessIfNeeded();
    }

    @Override
    public void onResume(@NonNull LifecycleOwner owner) {
        if (player == null) {
            initializePlayer();
        }
        reacquireGaplessIfNeeded();
    }

    @Override
    public void onPause(@NonNull LifecycleOwner owner) {
        if (gapless()) {
            playWhenReady = gaplessEngine.getPlayWhenReady();
            gaplessEngine.pause();
        }
        if (player != null) {
            if (!gapless()) playWhenReady = player.getPlayWhenReady();
            lastPosition = player.getCurrentPosition();
            player.pause();
        }
    }

    @Override
    public void onStop(@NonNull LifecycleOwner owner) {
        // Remember the gapless position so onStart/onResume can restore it.
        if (gapless()) {
            gaplessResumeClipId = currentClip != null ? currentClip.getId() : null;
            gaplessResumePosMs = gaplessEngine.getCurrentPositionInWindow();
        }
        releaseGaplessEngine();
        releasePlayer();
    }

    @Override
    public void onDestroy(@NonNull LifecycleOwner owner) {
        releaseGaplessEngine();
        releasePlayer();
    }

    /**
     * Drop the gapless engine and give the screen back to the legacy player. The engine's
     * {@code prepareTimeline} took the PlayerView ({@code view.setPlayer(enginePlayer)}); without
     * handing it back, an edit that ends gapless playback (a transition, 2026-12-09 Note 9) left
     * the screen on the released engine's last frame while the legacy player played unseen.
     */
    private void releaseGaplessEngine() {
        if (gaplessEngine != null) {
            gaplessEngine.releasePlayer();
            gaplessEngine = null;
            if (playerView != null && player != null) playerView.setPlayer(player);
        }
    }

    /** Rebuild the gapless playlist after a lifecycle release (onStop), restoring position. */
    private void reacquireGaplessIfNeeded() {
        if (!GAPLESS_ENGINE || gaplessEngine != null || film() == null
                || gaplessResolver == null || gaplessSeamListener == null || playerView == null) {
            return;
        }
        if (!MasterPlaybackEngine.isEligible(film(), gaplessResolver)) return;
        gaplessEngine = new MasterPlaybackEngine(context, gaplessResolver, gaplessSeamListener);
        configureEngine(gaplessEngine);
        if (!gaplessEngine.prepareTimeline(film(), playerView)) {
            releaseGaplessEngine();
            return;
        }
        attachRegisteredListenersToEngine();
        if (gaplessResumeClipId != null) {
            gaplessEngine.seekInClip(gaplessResumeClipId, gaplessResumePosMs);
        }
        if (player != null) player.pause();
    }

    // ── Public API ───────────────────────────────────────────────────

    /**
     * Bind to a PlayerView for rendering.
     */
    public void setPlayerView(@NonNull PlayerView view) {
        this.playerView = view;
        if (player != null) {
            view.setPlayer(player);
        }
    }

    /**
     * GL live transition (leg A): divert the LEGACY player's video output to an off-screen
     * surface (a SurfaceTexture owned by the transition renderer) so A's tail keeps MOVING
     * inside the blend. No-op in gapless mode — transition projects are gapless-ineligible,
     * so during a transition window the legacy player is always the one rendering.
     * Pair with {@link #restoreVideoOutput()} on every exit path from the blend.
     */
    public void retargetVideoOutput(@NonNull android.view.Surface surface) {
        if (gapless() || player == null) return;
        player.setVideoSurface(surface);
    }

    /**
     * The player actually rendering video right now, whichever engine is driving.
     *
     * <p>{@link #retargetVideoOutput} deliberately no-ops in gapless mode, because the live
     * transition blend it serves only ever runs on transition projects and those are
     * gapless-ineligible. The live FX preview has no such restriction — an adjustment layer is
     * legal on any project — so it needs the player itself rather than that one-way door.</p>
     */
    @Nullable
    public ExoPlayer activeVideoPlayer() {
        if (gapless()) return gaplessEngine.getPlayer();
        return player;
    }

    /** The PlayerView's own video surface, so a caller that retargeted output can hand it back. */
    @Nullable
    public android.view.TextureView playerVideoTextureView() {
        if (playerView == null) return null;
        android.view.View v = playerView.getVideoSurfaceView();
        return v instanceof android.view.TextureView ? (android.view.TextureView) v : null;
    }

    /**
     * The live FX preview letting go of the picture: give the PlayerView's own surface back to the
     * player it took, {@link #activeVideoPlayer()} (the gapless engine's while that drives;
     * {@link #restoreVideoOutput} only ever restores the legacy player, which left the engine's
     * frames going to the hidden FX view). Paused, the same frame is drawn again ({@link #moveVideo}).
     */
    public void restoreLiveVideoOutput() {
        ExoPlayer p = activeVideoPlayer();
        android.view.TextureView tv = playerVideoTextureView();
        if (p == null || tv == null) {
            restoreVideoOutput();
            return;
        }
        // An older restore may have given the legacy player this view while the engine drove.
        if (player != null && player != p) player.clearVideoTextureView(tv);
        moveVideo(p, () -> p.setVideoTextureView(tv));
    }

    /** Undo {@link #retargetVideoOutput}: reattach the PlayerView's own video surface. */
    public void restoreVideoOutput() {
        if (player == null || playerView == null) return;
        android.view.View videoView = playerView.getVideoSurfaceView();
        if (videoView instanceof android.view.TextureView) {
            player.setVideoTextureView((android.view.TextureView) videoView);
        } else if (videoView instanceof android.view.SurfaceView) {
            player.setVideoSurfaceView((android.view.SurfaceView) videoView);
        }
    }

    /** Whether the gapless engine is active and driving playback right now. */
    private boolean gapless() {
        return gaplessEngine != null && gaplessEngine.isPrepared();
    }

    /**
     * Public mirror of {@link #gapless()} for callers outside this class (L1: the activity's
     * playback tick needs to know whether the gapless engine already handles loop-extension wraps
     * for the current clip via its playlist, so it can skip the legacy poll-based wrap/seek logic
     * that would otherwise fight the engine — see {@code FaditorEditorActivity}'s tick, ~6805).
     */
    public boolean isGapless() {
        return gapless();
    }

    /**
     * M-COMP-0: after the gapless engine auto-advances a seam warm, the activity's
     * {@code onGaplessSeam} calls this to point the manager's tracked clip at the new window —
     * WITHOUT any player op (the engine already crossed the cut). Keeps the {@code currentClip}-
     * derived getters ({@link #getSourceDuration()}, {@link #seekToAbsolute(long)}) and the
     * onStop / releaseForExport resume state consistent with the window actually playing. No-op
     * outside gapless mode.
     */
    public void syncGaplessCurrentClip(@NonNull Clip clip) {
        if (!gapless()) return;
        this.currentClip = clip;
        this.trimStartMs = clip.getInPointMs();
        this.trimEndMs = clip.getOutPointMs();
    }

    /**
     * M-COMP-0: hand the manager the master track + a seekable-URI resolver + a seam callback.
     * If {@link #GAPLESS_ENGINE} is on and the timeline is eligible (plain cuts only), builds the
     * gapless playlist immediately so the first {@link #loadClip} serves from it. No-op (leaves
     * the legacy path in place) when the flag is off or the project isn't eligible.
     */
    public void setGaplessTimeline(@NonNull java.util.function.Supplier<Timeline> film,
                                   @NonNull MasterPlaybackEngine.SourceResolver resolver,
                                   @NonNull MasterPlaybackEngine.SeamListener seamListener) {
        this.film = film;
        Timeline timeline = film();
        this.gaplessResolver = resolver;
        this.gaplessSeamListener = seamListener;
        if (!GAPLESS_ENGINE || !MasterPlaybackEngine.isEligible(timeline, resolver)) {
            FLog.d(TAG, "Gapless engine NOT active (flag=" + GAPLESS_ENGINE
                    + ", eligible=" + MasterPlaybackEngine.isEligible(timeline, resolver) + ")");
            return;
        }
        if (player == null) initializePlayer();
        gaplessEngine = new MasterPlaybackEngine(context, resolver, seamListener);
        configureEngine(gaplessEngine);
        boolean ok = playerView != null
                && gaplessEngine.prepareTimeline(timeline, playerView);
        if (!ok) {
            releaseGaplessEngine();
            FLog.w(TAG, "Gapless prepare failed; using legacy path");
        } else {
            // The gapless engine owns the PlayerView surface now. Pause/park the legacy
            // single-clip player so it holds no decoder while gapless is active.
            attachRegisteredListenersToEngine();
            if (player != null) player.pause();
            FLog.i(TAG, "Gapless engine ACTIVE for " + timeline.getClipCount() + " clips");
        }
    }

    /**
     * Rebuild the gapless playlist after a timeline edit (trim/add/delete/reorder). Called from
     * the same refresh path the legacy engine uses to re-prepare after edits. Re-evaluates
     * eligibility: if the project became ineligible (e.g. a transition or loop was added), tears
     * the engine down so the legacy path takes over on the next {@link #loadClip}.
     *
     * <p>Resumes WHERE THE ENGINE CURRENTLY IS — correct for edits that don't change the playing
     * clip's identity (trim handles, loop mode/extend, effect toggles, undo/redo of those). For
     * STRUCTURAL edits that mint new clip ids or remove the playing clip (split/delete/reorder/
     * insert), use {@link #rebuildGaplessResumingAt} instead — see its doc.</p>
     */
    public void rebuildGaplessTimeline() {
        // Resume by CLIP ID + visual position, not a raw window index: once a looped clip (L1)
        // spans multiple playlist windows, a window index is no longer interchangeable with a
        // timeline clip index (a stale "window index used as clip index" here would resume on the
        // WRONG clip whenever the user was scrubbed into a loop-rep window past index
        // clipCount-1, or into any rep of a clip that isn't the first one).
        String resumeClipId = gapless() ? gaplessEngine.getCurrentClipId() : null;
        long resumePos = gapless() ? gaplessEngine.getCurrentPositionInWindow() : 0L;
        boolean wasPlaying = gapless() && gaplessEngine.getPlayWhenReady();
        rebuildGaplessInternal(resumeClipId, resumePos, wasPlaying);
    }

    /**
     * Rebuild the gapless playlist and home to a CALLER-SPECIFIED clip + position — for
     * STRUCTURAL edits (split / delete / gap-delete / reorder / insert / silence-cut / slide
     * replace) where {@link #rebuildGaplessTimeline}'s resume-by-current-id is wrong.
     *
     * <p>WHY: the ClippingConfiguration playlist is a SNAPSHOT of the timeline taken at
     * {@code prepareTimeline()}; a structural edit leaves the engine playing the pre-edit cut
     * (video runs straight through a deleted/split seam while the tape, reading the new model,
     * diverges — the 2026-07-18 seam bug). And {@code new Clip(original)} mints a FRESH id, so a
     * split's children are NOT the id the engine was tracking — resuming by the engine's old
     * current-id would silently home to playlist window 0 ("audio plays from the start" after a
     * cut). This variant homes to a clip that is guaranteed to exist in the post-edit timeline.</p>
     *
     * <p>No-op when the gapless engine isn't active (the legacy single-clip path's callers manage
     * the player directly).</p>
     *
     * @param homeClipId  id of a clip that EXISTS in the post-edit timeline, or null to home to
     *                    the playlist start.
     * @param clipLocalMs 0-based position within {@code homeClipId} in FILM ms from its in-point (the unit
     *                    {@code seekInClip} takes: timeline ms x speed, {@code PreviewClock.clipMediaMs}).
     * @param playAfter   resume playback after the rebuild (false parks paused at the position).
     */
    public void rebuildGaplessResumingAt(@Nullable String homeClipId, long clipLocalMs,
                                         boolean playAfter) {
        rebuildGaplessInternal(homeClipId, Math.max(0L, clipLocalMs), playAfter);
    }

    /** Shared rebuild core: re-evaluate eligibility, rebuild the playlist from the (live,
     *  already-mutated) film, then home to {@code resumeClipId}+{@code
     *  resumePos} if that clip still exists. See the two public entry points for resume semantics. */
    private void rebuildGaplessInternal(@Nullable String resumeClipId, long resumePos,
                                        boolean wasPlaying) {
        if (!GAPLESS_ENGINE || gaplessResolver == null || gaplessSeamListener == null
                || film() == null) {
            return;
        }
        if (!MasterPlaybackEngine.isEligible(film(), gaplessResolver)) {
            if (gaplessEngine != null) {
                releaseGaplessEngine();
                FLog.i(TAG, "Project no longer gapless-eligible; reverting to legacy path");
            }
            return;
        }
        if (playerView == null) return;
        // STU-8d (player/EngineHandover): when the engine is new, the old single-clip player was in charge until now.
        // It was left playing under the engine (with its sound, and pause reached only the engine), and the engine sat
        // at the film's start. Now it stops, and the engine goes on from its clip and moment, playing if it played.
        boolean fromOldPlayer = gaplessEngine == null && player != null;
        boolean oldPlaying = fromOldPlayer && player.getPlayWhenReady()
                && player.getPlaybackState() != Player.STATE_ENDED;
        String oldClipId = fromOldPlayer && currentClip != null ? currentClip.getId() : null;
        long oldMs = fromOldPlayer ? getCurrentPosition() : 0L;   // read before the engine answers for the position
        EngineHandover.Plan plan = EngineHandover.plan(fromOldPlayer, oldPlaying, oldClipId, oldMs,
                resumeClipId, resumePos, wasPlaying);
        if (gaplessEngine == null) {
            gaplessEngine = new MasterPlaybackEngine(context, gaplessResolver, gaplessSeamListener);
        }
        configureEngine(gaplessEngine);
        boolean ok = gaplessEngine.prepareTimeline(film(), playerView);
        if (!ok) {
            releaseGaplessEngine();
            return;
        }
        attachRegisteredListenersToEngine();
        if (plan.stopOldPlayer && player != null) player.pause();
        gaplessEngine.seekInCurrentWindow(0L);
        // Only home if the target clip survived the edit — a stale id (e.g. the split's
        // now-replaced parent) leaves us at window 0 rather than seeking nowhere.
        if (plan.homeClipId != null && gaplessEngine.windowForClipId(plan.homeClipId) >= 0) {
            gaplessEngine.seekInClip(plan.homeClipId, plan.homeMs);
        }
        if (plan.play && mayStart("engine switch")) gaplessEngine.play();
        if (fromOldPlayer) {
            FLog.i(TAG, "Engine switch: the old player stops (it was " + (oldPlaying ? "playing" : "paused")
                    + "); the engine goes on at " + plan.homeClipId + " " + plan.homeMs + "ms, "
                    + (plan.play ? "playing" : "paused"));
        }
    }

    /**
     * Load a clip for playback. No ClippingConfiguration — trim bounds
     * are managed manually via seek + position check so fragmented MP4
     * and non-seekable content:// sources work reliably.
     */
    public void loadClip(@NonNull Clip clip) {
        loadClip(clip, 0L);
    }

    /**
     * Load a clip to start {@code startRelMs} after its in-point. The start goes in with the media itself
     * ({@code setMediaSource(source, start)}): a seek issued right after a prepare, while the player is still
     * BUFFERING, can be dropped by the player, and it used to clear the queued READY seek too (STU-5p: after a blend
     * into a 0.5x clip READY reported 35 ms instead of 300 and the clip played its head twice).
     */
    public void loadClip(@NonNull Clip clip, long startRelMs) {
        this.currentClip = clip;
        this.trimStartMs = clip.getInPointMs();
        this.trimEndMs = clip.getOutPointMs();

        // ── M-COMP-0: in gapless mode, "loading" a clip that lives in the playlist is just a
        // seek to that window — NO cold prepare. This is what eliminates the boundary freeze
        // when the activity's seam logic (or a segment tap) calls loadClip at a cut.
        if (gapless()) {
            int window = gaplessEngine.windowForClipId(clip.getId());
            if (window >= 0) {
                gaplessEngine.seekInClip(clip.getId(), Math.max(0L, startRelMs));
                return;
            }
            // Clip not in the playlist (shouldn't happen for master clips) — fall through.
        }

        this.needsPrepare = true;
        if (player == null) {
            initializePlayer();
        }
        preparePlayer(clip, startRelMs);
    }

    /**
     * Update trim bounds after handles are released.
     *
     * <p>Does NOT re-prepare the player. Simply updates internal bounds
     * and seeks to the start of the new trimmed region.</p>
     */
    public void updateTrimBounds(@NonNull Clip clip) {
        this.currentClip = clip;
        this.trimStartMs = clip.getInPointMs();
        this.trimEndMs = clip.getOutPointMs();

        // Gapless: trim bounds are baked into each item's ClippingConfiguration, so a trim edit
        // means rebuilding the playlist. Rebuild, then seek to the start of the edited clip.
        if (gapless()) {
            rebuildGaplessTimeline();
            if (gapless()) {
                gaplessEngine.seekInClip(clip.getId(), 0L);
                gaplessEngine.pause();
            }
            return;
        }

        if (player == null) return;

        // Seek to beginning of new trimmed region
        int state = player.getPlaybackState();
        if (state == Player.STATE_READY || state == Player.STATE_BUFFERING) {
            player.seekTo(trimStartMs);
            player.setPlayWhenReady(false);
            FLog.d(TAG, "Trim bounds updated (seek): in=" + trimStartMs
                    + " out=" + trimEndMs
                    + " duration=" + (trimEndMs - trimStartMs) + "ms");
        } else {
            // Player not ready yet, queue the seek
            pendingSeekMs = trimStartMs;
            FLog.d(TAG, "Trim bounds updated (queued): in=" + trimStartMs
                    + " out=" + trimEndMs);
        }
    }

    /**
     * Update ONLY the trim-end bound without seeking or pausing the player.
     *
     * <p>Used by duration correction so the corrected end-point is respected
     * going forward, without disrupting the current playback position.
     * Contrast with {@link #updateTrimBounds} which also seeks to trimStart.</p>
     *
     * @param newTrimEndMs the corrected out-point in absolute source milliseconds
     */
    public void updateTrimEndOnly(long newTrimEndMs) {
        this.trimEndMs = newTrimEndMs;
        // NO WRITE-THROUGH TO THE MODEL. This used to also call
        // currentClip.setOutPointMs(newTrimEndMs), and on the legacy player path currentClip is
        // the very Clip object the timeline holds — not a detached copy — so it quietly
        // re-trimmed a clip the caller never asked to change.
        //
        // It was destructive across UNDO. splitAtPlayhead calls this with clip A's out-point
        // right after recording a SplitClipAction that keeps a live reference to the ORIGINAL
        // clip; the write truncated that original to clip A's range, so undoing the split
        // restored a clip missing clip B's entire span. The timeline came back shorter than it
        // went in, every later clip shifted earlier, and the playhead — a raw millisecond value
        // nothing re-maps — then resolved into the wrong clip: "I hit undo and pressed play at
        // the seam and it jumps to a completely different area" (JoyRaptor, 2026-08-12). Autosaved,
        // so it was data loss rather than a display glitch.
        //
        // Only trimEndMs is load-bearing here (it feeds effectiveTrimEnd()'s playback clamp),
        // and split is this method's only caller, so nothing depended on the side effect.
        FLog.d(TAG, "Trim end updated (no seek): trimEnd=" + newTrimEndMs + "ms");
    }

    /**
     * Point the player at {@code clip} WITHOUT preparing or seeking — for when the media already
     * loaded IS this clip's media and only the identity and bounds have changed.
     *
     * <p>A split replaces one clip with two fresh objects carrying fresh ids. The player was left
     * holding the original, whose id then matched nothing on the timeline, and {@link #seekInClip}
     * refuses any clip whose id differs from {@code currentClip}'s — silently, since callers
     * ignore its boolean. Every seek after a cut was therefore dropped and the picture stayed
     * wherever the split left it. Adopting the surviving half fixes that without a reload.</p>
     */
    public void adoptClipSilently(@NonNull Clip clip) {
        this.currentClip = clip;
        this.trimStartMs = clip.getInPointMs();
        this.trimEndMs = clip.getOutPointMs();
        FLog.d(TAG, "Adopted clip " + clip.getId() + " silently: trim=["
                + trimStartMs + "," + trimEndMs + "]");
    }

    /**
     * Update BOTH trim bounds without seeking or pausing the player.
     *
     * <p>Used by duration correction when the clip's in/out points are reset
     * (e.g. fMP4 where stored duration was wrong). Previously only
     * {@link #updateTrimEndOnly} was called, leaving {@code trimStartMs}
     * stale — which caused every subsequent seek to clamp to the old
     * trim-start value instead of the tapped position.</p>
     *
     * @param newTrimStartMs the corrected in-point in absolute source milliseconds
     * @param newTrimEndMs   the corrected out-point in absolute source milliseconds
     */
    /**
     * Adopt {@code clip} as the tracked clip and take its trim bounds, WITHOUT seeking, pausing
     * or rebuilding the playlist.
     *
     * <p>For refreshes that are not trim edits. {@link #updateTrimBounds(Clip)} ends in
     * {@code player.seekTo(trimStartMs)} (and, in gapless, a playlist rebuild plus
     * {@code seekInClip(id, 0)}) because a real trim edit SHOULD land you at the new in-point.
     * Calling it from a generic post-undo refresh made every undo re-home the player to the
     * selected clip's first frame while the timeline's playhead stayed put — so the preview
     * showed one moment and the playhead claimed another until the user scrubbed.
     *
     * <p>Device-diagnosed 2026-08-19: JoyRaptor's preview jumped to ~9:44 after any undo or lane
     * move. Clip 10 of that project starts at 9:45.361 — the selected clip's head, not a
     * coincidence. "It doesn't move the timeline back there. It only moves the preview there."
     *
     * <p>Nothing needs to seek afterwards: the player is already sitting on the right frame, so
     * leaving it alone is what keeps the preview correct.
     */
    public void updateTrimBoundsSilently(@NonNull Clip clip) {
        this.currentClip = clip;
        updateTrimBoundsSilently(clip.getInPointMs(), clip.getOutPointMs());
    }

    public void updateTrimBoundsSilently(long newTrimStartMs, long newTrimEndMs) {
        this.trimStartMs = newTrimStartMs;
        this.trimEndMs = newTrimEndMs;
        FLog.d(TAG, "Trim bounds updated silently: in=" + newTrimStartMs
                + " out=" + newTrimEndMs + "ms");
    }

    private long effectiveTrimEnd() {
        if (player == null) return trimEndMs;
        long duration = player.getDuration();
        // "Duration not known yet" is C.TIME_UNSET, which is Long.MIN_VALUE + 1 — NOT
        // Long.MIN_VALUE — and getDuration() also reports 0 for a source that has not been
        // prepared. The old `== Long.MIN_VALUE` test caught neither, so Math.max(0, TIME_UNSET)
        // collapsed the trim window to ZERO, and seekTo() then clamped EVERY position back to
        // trimStart: seek right after loading a clip landed at the clip's first frame instead of
        // where the user scrubbed to. Found by SEEKRANGE on the Note 9 2026-07-28 —
        // "rel=494 window=0 from=onPlayheadDragFinished" — i.e. the drag-end re-seek was being
        // thrown away every time the newly loaded clip wasn't prepared yet.
        // Any non-positive duration means "unknown"; keep the clip's own out-point.
        if (duration <= 0L) return trimEndMs;
        return Math.min(trimEndMs, duration);
    }

    /**
     * STU-8d: the one owner of play and pause. Every start the editor makes goes through {@link #play} (and a
     * helper player through {@link #playAlongside}), and none of them rolls once the user's last word was pause:
     * a loop coming round, the next clip, an armed start, a recovery, an engine switch. A play the user asks for
     * says so to the intent first ({@link PlayIntent#playTapped}).
     */
    @androidx.annotation.Nullable private PlayIntent intent;

    /** The record of what the user last asked for; every start obeys it. */
    public void obey(@androidx.annotation.Nullable PlayIntent intent) {
        this.intent = intent;
    }

    /** May the film start now: not when the user's last word was pause. */
    private boolean mayStart(String why) {
        if (intent == null || intent.mayStartByItself()) return true;
        FLog.i(TAG, "Play refused (" + why + "): the user paused");
        return false;
    }

    public void play() {
        if (!mayStart("play")) return;
        if (gapless()) {
            // In gapless mode the engine holds the whole playlist; if it already ended, restart
            // from the beginning (mirrors the legacy seek-to-start-on-ENDED behavior below).
            if (gaplessEngine.isEnded()) {
                gaplessEngine.seekInClip(film().getClip(0).getId(), 0L);
            }
            gaplessEngine.play();
            return;
        }
        if (player != null) {
            if (pendingSeekMs >= 0 && player.getPlaybackState() == Player.STATE_READY) {
                player.seekTo(pendingSeekMs);
                pendingSeekMs = -1;
            }
            long now = SystemClock.elapsedRealtime();
            boolean seekInFlight = lastSeekRequestMs >= 0L
                    && now - lastSeekRequestMs < SEEK_GRACE_MS;
            if (pendingSeekMs < 0 && !seekInFlight) {
                long pos = player.getCurrentPosition();
                long effectiveStart = Math.min(trimStartMs, trimEndMs);
                long effectiveEnd = effectiveTrimEnd();
                if (player.getPlaybackState() == Player.STATE_ENDED || pos < effectiveStart || pos > effectiveEnd) {
                    player.seekTo(effectiveStart);
                    lastSeekRequestMs = now;
                }
            }
            player.play();
            chipRetry.onPlay();
        }
    }

    public void pause() {
        if (gapless()) {
            gaplessEngine.pause();
            // STU-8d: pause reaches every player. An old single-clip player still meaning to play under the engine
            // (an engine switch used to leave it so) stops too.
            if (player != null && player.getPlayWhenReady()) player.pause();
            return;
        }
        if (player != null) {
            player.pause();
        }
    }

    /**
     * STU-8c: a frame has been drawn since the last seek or jump. The scrubbing finger's exact seeks go out one at
     * a time ({@link ScrubSeek}): a new one that cancels the one still decoding would leave the picture standing.
     */
    public boolean frameDrawnSinceSeek() {
        ExoPlayer active = activeVideoPlayer();
        if (active == null) return true;
        return DrawnFrame.on(active).positionMs(active) != PausedFrame.UNKNOWN;
    }

    /**
     * STU-8c: the user has just paused; rest the player on the frame that is ON SCREEN.
     *
     * <p>A paused player keeps showing the last frame its decoder drew, while its position is its clock. On a
     * decoder that keeps up the two are a frame apart; on a slow one the picture was 17 frames behind (emulator
     * run 49582524637). Everything after the pause went by the clock: the playhead, the reload after an export,
     * the one-frame export. So the image was not the frame the user had paused on.</p>
     *
     * <p>The player is moved, with an exact seek, to the drawn frame's own time ({@link PausedFrame}): the picture
     * stays the same picture, and the position now names it. Both engines: the seek is the active player's own,
     * inside its current window.</p>
     *
     * @return true when the player was moved: the caller reads the playhead from the player again
     */
    public boolean restOnDrawnFrame() {
        ExoPlayer active = activeVideoPlayer();
        if (active == null) return false;
        int state = active.getPlaybackState();
        if (state != Player.STATE_READY && state != Player.STATE_BUFFERING) return false;
        if (!gapless() && pendingSeekMs >= 0) return false;   // a seek is still waiting for the film to load
        long clock = active.getCurrentPosition();
        long drawn = DrawnFrame.on(active).positionMs(active);
        long rest = PausedFrame.restAt(clock, drawn);
        if (!gapless()) rest = Math.max(rest, Math.min(trimStartMs, trimEndMs));
        active.setSeekParameters(SeekParameters.EXACT);
        if (rest != drawn) active.seekTo(rest > 0 ? rest - 1 : 1);   // another frame is to be drawn: see moveVideo
        active.seekTo(rest);
        lastSeekRequestMs = SystemClock.elapsedRealtime();
        FLog.d(TAG, "Pause rests on the picture: clock=" + clock + "ms drawn=" + drawn + "ms rest=" + rest + "ms");
        return true;
    }

    /**
     * STU-pausecut: a paused film's player goes to this place in another clip than the one it holds, exactly, with the
     * step aside of {@link #moveVideo}. Only the player that has all clips can.
     *
     * @return true when it was sent there; the frame comes when it is decoded ({@link #restFrameDrawn})
     */
    public boolean bringTo(@NonNull Clip clip, long positionMs) {
        if (!gapless()) return false;
        long pos = Math.max(0L, positionMs);
        setExactSeek(true);
        FLog.d(TAG, "Pause past a cut: the player is brought to " + pos + "ms of clip " + clip.getId());
        return seekInClip(clip, pos > 0 ? pos - 1 : 1) && seekInClip(clip, pos);
    }

    /** STU-pausecut: the frame on screen is one of here and now, so a pause rests on it; false while the last clip's still stands. */
    public boolean restsOnDrawnFrame() {
        ExoPlayer active = activeVideoPlayer();
        if (active == null) return true;
        long drawn = DrawnFrame.on(active).positionMs(active);
        return drawn != PausedFrame.UNKNOWN && PausedFrame.restAt(active.getCurrentPosition(), drawn) == drawn;
    }

    /** STU-pausecut: the frame an exact seek to where the player stands shows has been drawn. */
    public boolean restFrameDrawn() {
        ExoPlayer active = activeVideoPlayer();
        return active != null && PausedFrame.isShownAt(active.getCurrentPosition(), DrawnFrame.on(active).positionMs(active));
    }

    /**
     * Release the preview player to free its hardware video decoder + buffers for a
     * memory/codec-heavy operation (export). The editor stays in the foreground, so
     * call {@link #reacquireAfterExport()} when the export ends to restore preview.
     * Devices have a small number of hardware codec instances; holding the preview
     * decoder while the exporter needs a decoder + encoder can starve the export.
     */
    public void releaseForExport() {
        // Gapless: free the playlist player's decoder for the exporter, remembering where we were.
        if (gaplessEngine != null && gaplessEngine.isPrepared()) {
            exportResumeClipId = currentClip != null ? currentClip.getId() : null;
            exportResumePosMs = gaplessEngine.getCurrentPositionInWindow();
            gaplessEngine.releasePlayer();
        }
        if (player != null) {
            releasePlayer();   // saves where the picture was (lastPosition) and whether it was playing
            // STU-8 B-1: an export never comes back playing. This line stood BEFORE releasePlayer(), which
            // then overwrote it with what the player said: a film exported while it played started by itself
            // when the export was over.
            playWhenReady = false;
        }
    }

    /** Re-create the preview player after {@link #releaseForExport()} (export ended). */
    public void reacquireAfterExport() {
        // Gapless: rebuild the playlist and restore position.
        if (GAPLESS_ENGINE && film() != null && gaplessResolver != null
                && gaplessSeamListener != null
                && MasterPlaybackEngine.isEligible(film(), gaplessResolver) && playerView != null) {
            if (player == null) initializePlayer();
            gaplessEngine = new MasterPlaybackEngine(context, gaplessResolver, gaplessSeamListener);
            configureEngine(gaplessEngine);
            if (gaplessEngine.prepareTimeline(film(), playerView)) {
                attachRegisteredListenersToEngine();
                if (exportResumeClipId != null) {
                    gaplessEngine.seekInClip(exportResumeClipId, exportResumePosMs);
                }
                if (player != null) player.pause();
                return;
            }
            releaseGaplessEngine();
        }
        if (player == null && currentClip != null) {
            // STU-8c (owner 12-13, "the preview was on frame 1 after an export, the playhead somewhere else"):
            // this reloaded the clip at its START. releasePlayer() saved where the picture was (lastPosition,
            // counted from the clip's in-point), so the clip comes back on that frame, as the gapless path
            // above already does with exportResumePosMs.
            loadClip(currentClip, lastPosition);
        }
    }

    /**
     * Set the player volume.
     *
     * <p>For values 0.0 – 1.0, uses ExoPlayer's native volume control.
     * For values above 1.0, sets native volume to 1.0 and uses
     * {@link LoudnessEnhancer} to amplify beyond 100% (like VLC).</p>
     *
     * @param volume 0.0 = muted, 1.0 = normal, 2.0 = 200%
     */
    public void setVolume(float volume) {
        if (com.fadcam.ui.faditor.compositor.PreviewMuteGate.hushed()) volume = 0f;   // the microphone is open
        // In gapless mode the engine owns the active player; route volume there. The
        // LoudnessEnhancer (>100% boost) still needs an audio session; for values ≤100% the
        // engine's native volume is enough. Boost >100% falls through to the legacy enhancer
        // path below only if a legacy player exists.
        if (gapless()) {
            gaplessEngine.setVolume(Math.min(1f, Math.max(0f, volume)));
            if (volume <= 1.0f) return;
            // else fall through to also drive the LoudnessEnhancer if a legacy player exists
        }
        if (player == null) return;

        float clampedVolume = Math.max(0f, volume);

        if (clampedVolume <= 1.0f) {
            // Normal range: use ExoPlayer's native volume
            player.setVolume(clampedVolume);
            setLoudnessGain(0);
        } else {
            // Above 100%: max out native volume, use LoudnessEnhancer for extra gain
            player.setVolume(1.0f);
            // Convert volume factor to gain in millibels: dB = 20*log10(v), mB = dB*100
            int gainMb = (int) (2000.0 * Math.log10(clampedVolume));
            setLoudnessGain(gainMb);
        }
        FLog.d(TAG, "Volume set to " + volume
                + " (native=" + Math.min(clampedVolume, 1.0f)
                + ", loudnessGainMb=" + (clampedVolume > 1.0f
                    ? (int) (2000.0 * Math.log10(clampedVolume)) : 0) + ")");
    }

    /**
     * Apply loudness gain via {@link LoudnessEnhancer}.
     * Creates the enhancer lazily on first use.
     *
     * @param gainMb gain in millibels (0 = no boost)
     */
    private void setLoudnessGain(int gainMb) {
        if (player == null) return;

        try {
            if (loudnessEnhancer == null) {
                int audioSessionId = player.getAudioSessionId();
                if (audioSessionId == 0) {
                    FLog.w(TAG, "Audio session ID is 0, cannot create LoudnessEnhancer");
                    return;
                }
                loudnessEnhancer = new LoudnessEnhancer(audioSessionId);
            }
            loudnessEnhancer.setTargetGain(gainMb);
            loudnessEnhancer.setEnabled(gainMb > 0);
        } catch (Exception e) {
            FLog.e(TAG, "Failed to set loudness gain", e);
        }
    }

    /**
     * Set the playback speed for preview (does not affect export).
     *
     * @param speed multiplier (e.g. 0.5 = half speed, 2.0 = double speed)
     * @param pitchCompensation true to keep original pitch, false to shift with speed
     */
    public void setPlaybackSpeed(float speed, boolean pitchCompensation) {
        float pitch = pitchCompensation ? 1.0f : speed;
        if (gapless()) {
            gaplessEngine.setPlaybackSpeed(speed, pitchCompensation);
            return;
        }
        if (player != null) {
            player.setPlaybackParameters(
                    new androidx.media3.common.PlaybackParameters(speed, pitch));
            FLog.d(TAG, "Playback speed set to " + speed + "x (pitchCompensation=" + pitchCompensation + ")");
        }
    }

    /**
     * Seek to a position (0-based within the trimmed region).
     * Internally converted to absolute position.
     */
    /**
     * Toggle exact (frame-precise) vs keyframe seeking. Use EXACT for tap-to-word
     * and transcript skips; CLOSEST_SYNC for fast timeline drag-scrubbing.
     */
    public void setExactSeek(boolean exact) {
        if (gapless()) {
            gaplessEngine.setExactSeek(exact);
            return;
        }
        if (player == null) return;
        player.setSeekParameters(exact ? SeekParameters.EXACT : SeekParameters.CLOSEST_SYNC);
    }



    public void seekTo(long positionMs) {
        logSeekRange("seekTo", positionMs);
        // Gapless: position is 0-based within the current window's clip, which is exactly what the
        // ClippingConfiguration player uses natively — seek directly, no trim-offset arithmetic.
        if (gapless()) {
            gaplessEngine.seekInCurrentWindow(Math.max(0L, positionMs));
            return;
        }
        if (player == null) return;
        lastSeekRequestMs = SystemClock.elapsedRealtime();
        // Defensive: if trimStart > trimEnd (stale state), treat trimEnd as the
        // only valid position so seeks don't clamp to a nonsensical value.
        long effectiveStart = Math.min(trimStartMs, trimEndMs);
        long effectiveEnd = effectiveTrimEnd();
        long absoluteMs = effectiveStart + positionMs;
        absoluteMs = Math.max(effectiveStart, Math.min(absoluteMs, effectiveEnd));

        int state = player.getPlaybackState();
        // Seek is valid in READY, BUFFERING, and ENDED.
        // In ENDED, calling seekTo() revives the player back to BUFFERING → READY
        // so the new frame renders.  Previously we only queued a pendingSeekMs here,
        // which never fired (STATE_READY never fires again from ENDED without a new
        // seekTo), leaving the player stuck at the last frame and causing
        // "plays from 0" when play() was pressed after the user scrubbed.
        if (state == Player.STATE_READY
                || state == Player.STATE_BUFFERING
                || state == Player.STATE_ENDED) {
            player.seekTo(absoluteMs);
            pendingSeekMs = filmLoading ? absoluteMs : -1;
            FLog.d(TAG, "Seek to " + positionMs + "ms (rel) / " + absoluteMs + "ms (abs)"
                    + " state=" + state);
        } else {
            pendingSeekMs = absoluteMs;
            FLog.d(TAG, "Seek to " + positionMs + "ms (queued, state=" + state + ")");
        }
    }

    // ── SEEKRANGE (LEDGER §2a) ───────────────────────────────────────────────────────────────
    // A clip-relative seek is only meaningful in the coordinate space of the clip the player
    // ACTUALLY holds. When a timeline drag crossed a cut, the editor computed the position
    // against the segment under the playhead while the player still held the previous clip, so
    // the request landed in a foreign space: measured on the Note 9 2026-07-28,
    // "Seek to 5363ms (rel)" into a clip only 3051ms long. It clamps to the out point, the
    // player runs out, hits ENDED with playWhenReady still true, and parks forever.
    //
    // This logs EVERY clip-relative seek with the loaded window's real length, so the in-range
    // lines (ok=true) are the instrument's own positive control — their absence would mean the
    // probe is blind rather than that the defect is gone.

    /** A seek may land this far past the window end (rounding, a frame of overshoot) and still
     *  be in range. Anything beyond is a coordinate-space error, not a rounding error. */
    private static final long SEEK_RANGE_TOLERANCE_MS = 50L;

    /** Length of the window {@code seekTo} positions are relative to, or -1 if unknown. */
    private long loadedWindowDurationMs() {
        if (gapless()) return gaplessEngine.getCurrentWindowDuration();
        if (player == null) return -1L;
        return Math.max(0L, effectiveTrimEnd() - Math.min(trimStartMs, trimEndMs));
    }

    private void logSeekRange(@NonNull String where, long positionMs) {
        long windowMs = loadedWindowDurationMs();
        if (windowMs < 0) return;
        boolean ok = positionMs <= windowMs + SEEK_RANGE_TOLERANCE_MS;
        String line = "SEEKRANGE ok=" + ok + " via=" + where + " rel=" + positionMs
                + " window=" + windowMs
                + " over=" + Math.max(0L, positionMs - windowMs)
                + " clip=" + (currentClip != null ? currentClip.getId() : "null")
                + " gapless=" + gapless();
        if (ok) {
            FLog.d(TAG, line);
        } else {
            FLog.w(TAG, line + " from=" + callerTrace());
        }
    }

    /** The first few app frames above this class — names the call site of an out-of-range seek
     *  so the capture identifies the path instead of leaving it to be inferred. Diagnostic only. */
    @NonNull
    private static String callerTrace() {
        StringBuilder sb = new StringBuilder();
        StackTraceElement[] st = new Throwable().getStackTrace();
        int shown = 0;
        for (StackTraceElement e : st) {
            if (e.getClassName().endsWith("FaditorPlayerManager")) continue;
            if (!e.getClassName().startsWith("com.fadcam")) continue;
            if (shown > 0) sb.append('<');
            sb.append(e.getMethodName()).append(':').append(e.getLineNumber());
            if (++shown >= 4) break;
        }
        return sb.length() == 0 ? "?" : sb.toString();
    }

    /**
     * Seek to a clip-relative position IN A NAMED CLIP — the safe form of {@link #seekTo(long)}
     * for any caller that computed the position against a clip which may not be the loaded one.
     *
     * <p>Gapless: the playlist already contains every clip, so homing to that clip's window is a
     * plain playlist seek (no prepare) and the preview stays correct across the whole drag; the
     * engine's seam callback syncs the editor's per-clip UI.</p>
     *
     * <p>Legacy single-clip path: honoured only when the player really holds {@code clip}.
     * Otherwise the seek is REFUSED (returns false) rather than applied in the wrong coordinate
     * space — the caller keeps the last rendered frame and loads the clip when the drag ends.</p>
     *
     * <p>STU-pauseshift: a place in or after the film's last frame goes to that frame's beginning. An exact seek shows the first
     * frame AT OR AFTER a place, and after the last frame there is none.</p>
     *
     * @return true if the seek was applied to the clip that was asked for.
     */
    public boolean seekInClip(@NonNull Clip clip, long positionMs) {
        lastFrameHandler.removeCallbacks(lastFrameCheck);
        final long backMs = frameMs();
        final long last = filmEndMediaMs(clip) - backMs;
        if (last < 0L || positionMs <= last) return seekInClipTo(clip, positionMs);
        lastFrameClip = clip;
        lastFrameBackMs = backMs;
        lastFrameSteps = 0;
        lastFrameUntil = SystemClock.elapsedRealtime() + 10_000L;
        lastFrameHandler.postDelayed(lastFrameCheck, LAST_FRAME_CHECK_MS);
        return seekInClipTo(clip, last);
    }

    private static final long LAST_FRAME_CHECK_MS = 60L;
    private final android.os.Handler lastFrameHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable lastFrameCheck = this::checkLastFrame;
    @Nullable private Clip lastFrameClip;
    private long lastFrameBackMs, lastFrameUntil;
    private int lastFrameSteps;

    /** One frame of the film the player shows, in its own milliseconds. */
    private long frameMs() {
        ExoPlayer p = activeVideoPlayer();
        androidx.media3.common.Format f = p == null ? null : p.getVideoFormat();
        return PausedFrame.frameMs(f == null ? 0f : f.frameRate);
    }

    /** Where {@code clip} ends, in the unit {@link #seekInClip} takes, when it is a filmed clip and the film's last; else -1. */
    private long filmEndMediaMs(@NonNull Clip clip) {
        com.fadcam.ui.faditor.model.Timeline film = film();
        if (film == null || film.isEmpty() || clip.isImageClip() || clip.isGeneratedSlide()) return -1L;
        if (!film.getClip(film.getClipCount() - 1).getId().equals(clip.getId())) return -1L;
        return gapless() && clip.isLoopModeLooping() && clip.hasLoopExtension()
                ? com.fadcam.ui.faditor.model.PreviewClock.mediaSpan(clip, clip.getVisualDurationMs())
                : clip.getOutPointMs() - clip.getInPointMs();
    }

    /** Whether the film's last frame has come. Where the frames at its end are longer than told, none begins there: a step back. */
    private void checkLastFrame() {
        ExoPlayer p = activeVideoPlayer();
        Clip clip = lastFrameClip;
        if (p == null || clip == null || p.getPlayWhenReady() || SystemClock.elapsedRealtime() > lastFrameUntil) return;
        final long end = filmEndMediaMs(clip);
        if (frameDrawnSinceSeek()) {
            // Sent here from a clip with longer frames, it stands a frame or more too early: once more, by this clip's own.
            if (lastFrameSteps == 0 && frameMs() < lastFrameBackMs && end > lastFrameBackMs) seekLastFrame(clip, end, frameMs());
            return;
        }
        int state = p.getPlaybackState();
        if (state == Player.STATE_READY || state == Player.STATE_ENDED) {   // ready, and nothing drawn: there is no frame
            if (lastFrameBackMs >= Math.min(end, PausedFrame.BEHIND_MS)) return;
            lastFrameSteps++;
            seekLastFrame(clip, end, Math.min(end, lastFrameBackMs * 2L));
        }
        lastFrameHandler.postDelayed(lastFrameCheck, LAST_FRAME_CHECK_MS);
    }

    private void seekLastFrame(@NonNull Clip clip, long end, long backMs) {
        lastFrameBackMs = backMs;
        setExactSeek(true);
        FLog.d(TAG, "The film's last frame: sought " + backMs + "ms before its end");
        seekInClipTo(clip, end - backMs);
    }

    private boolean seekInClipTo(@NonNull Clip clip, long positionMs) {
        long pos = Math.max(0L, positionMs);
        if (gapless()) {
            if (gaplessEngine.windowForClipId(clip.getId()) < 0) return false;
            logSeekRange("seekInClip", pos);
            gaplessEngine.seekInClip(clip.getId(), pos);
            return true;
        }
        if (player == null) return false;
        if (currentClip == null || !currentClip.getId().equals(clip.getId())) return false;
        seekTo(pos);
        return true;
    }

    /** Id of the clip the player currently holds (gapless: the current window's clip), or null. */
    @Nullable
    public String getLoadedClipId() {
        return currentClip != null ? currentClip.getId() : null;
    }

    /**
     * Id of the clip the player is IN: its picture on screen and {@link #getCurrentPosition()} are that clip's. Late over a cut it
     * is still the clip before the one under the playhead (STU-cutskip).
     */
    @Nullable
    public String getPlayingClipId() {
        return gapless() ? gaplessEngine.getCurrentClipId() : getLoadedClipId();
    }

    /**
     * Seek to an absolute position in the source video.
     * Used for live scrub/trim preview where the position is already
     * in absolute terms (not relative to trim start).
     *
     * @param absoluteMs absolute position in the source video (milliseconds)
     */
    public void seekToAbsolute(long absoluteMs) {
        // Gapless: absoluteMs is in source-time; the current window's clip plays clip-local, so
        // convert to clip-local by subtracting the current clip's in-point.
        if (gapless()) {
            long inPoint = currentClip != null ? currentClip.getInPointMs() : 0L;
            gaplessEngine.seekInCurrentWindow(Math.max(0L, absoluteMs - inPoint));
            return;
        }
        if (player == null) return;
        absoluteMs = Math.max(0, absoluteMs);

        int state = player.getPlaybackState();
        if (state == Player.STATE_READY
                || state == Player.STATE_BUFFERING
                || state == Player.STATE_ENDED) {
            player.seekTo(absoluteMs);
            pendingSeekMs = filmLoading ? absoluteMs : -1;
        } else {
            pendingSeekMs = absoluteMs;
            FLog.d(TAG, "Seek absolute queued: " + absoluteMs + "ms (state=" + state + ")");
        }
    }

    /**
     * Get current playback position relative to trim start (0-based).
     */
    /**
     * Absolute TIMELINE position (ms) when gapless — sum of prior clips' spans plus the
     * window-local position. Returns 0 when not gapless (caller must use legacy path).
     * This is the single authoritative clock for the seam-freeze fix: it keeps moving
     * through a timeline of same-source slices even while the window index appears stuck,
     * so the activity can observe the boundary crossing at the timeline level instead of
     * waiting for a window transition that never comes (see SPEC_20260825_PLAYBACK_SEAM B1).
     */
    public long getCurrentTimelineMs(@NonNull com.fadcam.ui.faditor.model.Timeline timeline) {
        if (gapless()) return gaplessEngine.getCurrentTimelineMs(timeline);
        return 0L;
    }

    public long getCurrentPosition() {
        if (gapless()) {
            // Engine reports clip-local position for the current window already.
            return gaplessEngine.getCurrentPositionInWindow();
        }
        if (player == null) return 0;
        long rawPos = player.getCurrentPosition();
        long effectiveStart = Math.min(trimStartMs, trimEndMs);
        return Math.max(0, rawPos - effectiveStart);
    }

    /**
     * Get the raw ExoPlayer source duration (total, un-trimmed).
     * Returns the actual content duration as reported by ExoPlayer.
     */
    public long getSourceDuration() {
        // Gapless: report the current window's SOURCE (un-clipped) duration so the activity's
        // duration-correction logic keeps working. The clip carries the source duration; use it.
        if (gapless()) {
            return currentClip != null ? currentClip.getSourceDurationMs() : 0L;
        }
        return player != null ? player.getDuration() : 0;
    }

    /**
     * Get the trimmed duration (outPoint - inPoint).
     */
    public long getDuration() {
        if (gapless()) {
            return gaplessEngine.getCurrentWindowDuration();
        }
        long effectiveStart = Math.min(trimStartMs, trimEndMs);
        long effectiveEnd = effectiveTrimEnd();
        return Math.max(0, effectiveEnd - effectiveStart);
    }

    public boolean isPlaying() {
        if (gapless()) return gaplessEngine.isPlaying();
        return player != null && player.isPlaying();
    }

    /**
     * Returns whether the player will play when ready (user intent to play).
     * More reliable than isPlaying() which returns false during buffering.
     */
    public boolean getPlayWhenReady() {
        if (gapless()) return gaplessEngine.getPlayWhenReady();
        return player != null && player.getPlayWhenReady();
    }

    /**
     * STU-8e: a helper player that runs beside the film (a transition's incoming clip) is started HERE, and only while
     * the film is meant to play: the user's pause owns it too (STU-8d: a transition's second player played on after
     * the pause). The film's own play still goes through {@link #play}.
     */
    public void playAlongside(@androidx.annotation.NonNull Player helper) {
        if (getPlayWhenReady() && mayStart("alongside")) helper.play();
    }

    /**
     * Check if the player is in a ready state for playback.
     */
    public boolean isReady() {
        if (gapless()) return gaplessEngine.isReady();
        return player != null && player.getPlaybackState() == Player.STATE_READY;
    }

    /**
     * Whether playback has reached the end (STATE_ENDED). Note {@link #getPlayWhenReady()}
     * stays true at STATE_ENDED, so callers driving audio off play-intent must also check this
     * to avoid running audio past the video end.
     */
    public boolean isEnded() {
        if (gapless()) return gaplessEngine.isEnded();
        return player != null && player.getPlaybackState() == Player.STATE_ENDED;
    }

    /**
     * Check if playback has reached the trim end point.
     * Call this periodically and pause if true.
     *
     * @return true if the player is at or beyond the trim end
     */
    public boolean isAtTrimEnd() {
        // Gapless: report end ONLY at the end of the whole playlist — never at an internal seam
        // (the engine crosses those warm itself). This makes the activity's isAtEnd→advance logic
        // fire only to stop/pause at the true timeline end; internal cuts are invisible to it.
        if (gapless()) return gaplessEngine.isAtEndOfTimeline();
        if (player == null) return false;
        long pos = player.getCurrentPosition();
        long effectiveEnd = effectiveTrimEnd();
        return player.getPlaybackState() == Player.STATE_ENDED || pos >= effectiveEnd - 150L;
    }

    /**
     * Get the raw ExoPlayer instance (for advanced listeners).
     */
    @Nullable
    public ExoPlayer getPlayer() {
        if (gapless()) return gaplessEngine.getPlayer();
        return player;
    }

    /**
     * Add a Player.Listener for playback events. In gapless mode the listener is attached to the
     * engine's playlist player (the one actually rendering), so the activity's video-size /
     * duration-correction / play-state callbacks fire from the right player. Also attach to the
     * legacy player so callbacks survive a fallback to the legacy path.
     */
    public void addListener(@NonNull Player.Listener listener) {
        if (!registeredListeners.contains(listener)) {
            registeredListeners.add(listener);
        }
        if (gapless()) {
            ExoPlayer ep = gaplessEngine.getPlayer();
            if (ep != null) ep.addListener(listener);
        }
        if (player != null) {
            player.addListener(listener);
        }
    }

    /**
     * Re-attach every listener registered via {@link #addListener} to the gapless engine's current
     * player. Called after the engine builds a fresh {@link ExoPlayer} (initial prepare / trim
     * rebuild / re-acquire) so the activity's callbacks keep firing across engine teardowns.
     */
    private void attachRegisteredListenersToEngine() {
        if (gaplessEngine == null) return;
        ExoPlayer ep = gaplessEngine.getPlayer();
        if (ep == null) return;
        for (Player.Listener l : registeredListeners) {
            ep.addListener(l);
        }
        DrawnFrame.on(ep);   // STU-8c: which frame is on screen, for the rest at a pause
    }

    /**
     * Rank-1: install the reverse-leg failure recovery hook that every engine build will honour.
     * The activity supplies the poison-and-rebuild behaviour. Safe to call before or after the
     * engine exists; re-applied on every (re)build via {@link #configureEngine}.
     */
    public void setErrorRecoveryListener(
            @Nullable MasterPlaybackEngine.ErrorRecoveryListener listener) {
        this.gaplessErrorRecoveryListener = listener;
        if (gaplessEngine != null) {
            gaplessEngine.setErrorRecoveryListener(listener);
        }
    }

    /**
     * Apply the cross-build engine configuration (error-recovery hook + debug EventLogger) to a
     * freshly constructed engine. Called from EVERY place that builds a {@link MasterPlaybackEngine}
     * BEFORE {@link MasterPlaybackEngine#prepareTimeline} so the config takes effect on the player
     * that build creates.
     */
    private void configureEngine(@NonNull MasterPlaybackEngine engine) {
        engine.setErrorRecoveryListener(gaplessErrorRecoveryListener);
        engine.setEventLoggingEnabled(com.fadcam.BuildConfig.DEBUG);
    }


    // ── Internal ─────────────────────────────────────────────────────

    private void initializePlayer() {
        if (player != null) return;

        try {
            player = new ExoPlayer.Builder(context).build();
            player.setRepeatMode(Player.REPEAT_MODE_OFF);
            // Keyframe seeking by default for fast/responsive scrubbing; precise
            // operations (tap-to-word, transcript skips) flip to EXACT via
            // setExactSeek(true) so they land on the exact time.
            player.setSeekParameters(SeekParameters.CLOSEST_SYNC);
            player.addListener(internalListener);
            DrawnFrame.on(player);   // STU-8c: which frame is on screen, for the rest at a pause
            // "adb shell setprop log.tag.PlayerEvents DEBUG" on an emulator: every player event in the log
            if (android.util.Log.isLoggable("PlayerEvents", android.util.Log.DEBUG)) {
                player.addAnalyticsListener(new androidx.media3.exoplayer.util.EventLogger());
            }
            // Re-attach the ACTIVITY's listeners to this fresh player. Without this the legacy
            // path has exactly the hazard registeredListeners was created to prevent, and which
            // attachRegisteredListenersToEngine already prevents for the gapless engine: a
            // released-and-rebuilt player comes back with only the internal listener, so every
            // callback the activity depends on silently stops firing while playback itself looks
            // perfectly healthy.
            //
            // Device-caught 2026-08-18 on the Note 20, legacy path (SEEKRANGE gapless=false),
            // while JoyRaptor was editing: the playhead stopped advancing and the play/pause button
            // stopped toggling, but the preview still played and the player kept logging
            // BUFFERING/READY seeks. All three symptoms are one cause -- onIsPlayingChanged is
            // BOTH the playhead ticker's only restart point (see playheadUpdater's re-post
            // condition, which self-terminates when paused) and the only caller of
            // updatePlayPauseButton. Losing that one listener freezes the playhead and the
            // transport together while playback continues, which is why it reads as "the UI died
            // but the video didn't". Not one PHDIAG line was logged in a 30-minute buffer.
            for (Player.Listener l : registeredListeners) {
                player.addListener(l);
            }

            if (playerView != null) {
                playerView.setPlayer(player);
            }

            // Reload current clip if we had one
            if (currentClip != null && needsPrepare) {
                // STU-1te: opened AT the place it was left. Opened at its start and sent there by a seek, it came to
                // the nearest keyframe: another moment than the playhead's.
                preparePlayer(currentClip, lastPosition);
                if (lastSpeed != null) player.setPlaybackParameters(lastSpeed);
                player.setPlayWhenReady(playWhenReady);

                // Re-apply volume from clip state.  A newly created ExoPlayer
                // defaults to volume 1.0 — if the clip was muted (e.g. after audio
                // extraction) we must enforce that here, otherwise the user hears
                // double audio after a lifecycle resume.
                float vol = currentClip.isAudioMuted() ? 0f : currentClip.getVolumeLevel();
                setVolume(vol);
                FLog.d(TAG, "Restored volume from clip state: vol=" + vol
                        + ", muted=" + currentClip.isAudioMuted());
            }

            FLog.d(TAG, "ExoPlayer initialized");
        } catch (Exception e) {
            FLog.e(TAG, "Failed to initialize ExoPlayer", e);
        }
    }

    /**
     * Prepare the player with a plain MediaItem (no ClippingConfiguration).
     * Seeks to trimStartMs once ready.
     *
     * <p>Converts content:// URIs to file:// when possible so ExoPlayer
     * uses {@code FileDataSource} (supports random-access seeking) instead
     * of {@code ContentDataSource} (which cannot seek in fMP4).</p>
     */
    private void preparePlayer(@NonNull Clip clip) {
        preparePlayer(clip, 0L);
    }

    /** The view's picture as it was when the film in the player was loaded: what is on it until a frame of that film comes. */
    @Nullable private android.graphics.SurfaceTexture seenBefore;
    private long seenBeforeStamp;

    /** Has the view had a frame since the player's film was loaded? True when nobody can tell. */
    public boolean hasNewPicture() {
        android.view.TextureView v = playerVideoTextureView();
        android.graphics.SurfaceTexture st = v != null ? v.getSurfaceTexture() : null;
        if (st == null) return true;
        return st.getTimestamp() != (!gapless() && st == seenBefore ? seenBeforeStamp : 0);
    }

    private void preparePlayer(@NonNull Clip clip, long startRelMs) {
        if (player == null) return;
        android.view.TextureView view = playerVideoTextureView();
        seenBefore = view != null ? view.getSurfaceTexture() : null;
        seenBeforeStamp = seenBefore != null ? seenBefore.getTimestamp() : 0;
        long startAbsMs = Math.min(trimStartMs + Math.max(0L, startRelMs), Math.max(trimStartMs, trimEndMs));

        Uri sourceUri = clip.getSourceUri();
        Uri resolvedUri = resolveFileUri(sourceUri);

        FLog.d(TAG, "Preparing clip: originalUri=" + sourceUri
                + " resolvedUri=" + resolvedUri
                + " trimIn=" + trimStartMs
                + " trimOut=" + trimEndMs
                + " sourceDur=" + clip.getSourceDurationMs());

        MediaItem mediaItem = new MediaItem.Builder()
                .setUri(resolvedUri)
                .build();

        // F6 (PERF_SPEC_LONGFILE_20260718): a RAW fragmented MP4 (FadCam recordings) has no
        // seek index — plain setMediaItem leaves it unseekable, so trim-start seeks fail and
        // the clip reads as instantly ENDED (playback jumps clip→clip and sticks). Build a
        // moof-indexed seekable source instead (its index is read on the player's loading thread,
        // never here: 12-19, a 54-minute recording froze the open for 15 s).
        // Falls back to the plain item for non-fMP4.
        boolean usedFmp4 = false;
        try {
            if (fmp4SourceFactory == null) {
                fmp4SourceFactory =
                        new cc.joycreator.film.RawFilm(context);
            }
            if (fmp4SourceFactory.inPieces(resolvedUri)) {
                androidx.media3.exoplayer.source.MediaSource src =
                        fmp4SourceFactory.source(mediaItem);
                // AUD-1c: the clip's clean-up copy, when it has one, in place of the file's own sound
                player.setMediaSource(com.fadcam.ui.faditor.audio.CleanSoundSource.withCleanSound(
                        context, src, mediaItem, clip), startAbsMs);
                usedFmp4 = true;
                FLog.d(TAG, "Prepared clip via seekable fMP4 index source");
            }
        } catch (Exception e) {
            FLog.w(TAG, "fMP4 index source failed; falling back to plain MediaItem", e);
        }
        if (!usedFmp4) {
            if (clip.getCleanSoundFile() != null) {   // AUD-1c
                player.setMediaSource(com.fadcam.ui.faditor.audio.CleanSoundSource.create(context)
                        .createMediaSource(com.fadcam.ui.faditor.audio.CleanSoundSource.mark(mediaItem, clip)), startAbsMs);
            } else {
                player.setMediaItem(mediaItem, startAbsMs);
            }
        }
        player.prepare();
        needsPrepare = false;

        // Queue seek to trim start after prepare completes. Always queue it,
        // even when trimStartMs is 0, so a newly loaded clip restarts cleanly
        // after auto-advancing from an ENDED previous clip. It is the clip's START (its in-point unless the caller
        // asked for a later one), so READY puts back a start the player lost.
        pendingSeekMs = startAbsMs;
        filmLoading = true;
    }

    /**
     * Resolve a content:// URI to a file:// URI when possible.
     *
     * <p>SAF content:// URIs use {@code ContentDataSource} in ExoPlayer,
     * which does NOT support random-access seeking. For fragmented MP4
     * recorded by FadCam, this means seeks silently fail. Converting to
     * file:// enables {@code FileDataSource} with proper seeking.</p>
     *
     * <p>Handles both internal storage ("primary" → /storage/emulated/0)
     * and SD card ("ABCD-1234" → /storage/ABCD-1234) mount points.</p>
     *
     * @param uri the original URI (may be content://, file://, or other)
     * @return file:// URI if the file exists on disk, otherwise the original URI
     */
    @NonNull
    private Uri resolveFileUri(@NonNull Uri uri) {
        // Already a file URI — nothing to do
        if ("file".equals(uri.getScheme())) {
            return uri;
        }

        // Parse SAF content:// URI — handles both primary and SD card storage IDs
        // URI path format: /document/STORAGE_ID:relative/path/to/file.mp4
        // STORAGE_ID is "primary" for internal storage or e.g. "ABCD-1234" for SD card
        String uriPath = com.fadcam.joyfolder.StorageIds.plainUriPath(uri.getPath());
        if (uriPath != null && uriPath.contains(":")) {
            try {
                int lastColon = uriPath.lastIndexOf(':');
                String encodedRel = uriPath.substring(lastColon + 1);
                String relativePath = java.net.URLDecoder.decode(encodedRel, "UTF-8");

                // Storage ID is the path segment immediately before the colon
                String beforeColon = uriPath.substring(0, lastColon);
                int lastSlash = beforeColon.lastIndexOf('/');
                String encodedId = lastSlash >= 0
                        ? beforeColon.substring(lastSlash + 1) : beforeColon;
                String storageId = java.net.URLDecoder.decode(encodedId, "UTF-8");

                // Map storage ID → mount point
                String mountPoint = "primary".equalsIgnoreCase(storageId)
                        ? "/storage/emulated/0"
                        : "/storage/" + storageId;

                java.io.File f = new java.io.File(mountPoint + "/" + relativePath);
                if (f.exists() && f.canRead()) {
                    Uri fileUri = Uri.fromFile(f);
                    FLog.d(TAG, "Resolved content:// → file:// (storageId='" + storageId + "'): " + fileUri);
                    return fileUri;
                } else {
                    FLog.w(TAG, "Resolved path does not exist: " + f.getAbsolutePath());
                }
            } catch (Exception e) {
                FLog.w(TAG, "Failed to parse SAF URI path: " + uri, e);
            }
        }

        // Fallback: use original URI (ContentDataSource, limited seeking)
        FLog.w(TAG, "Cannot resolve to file URI, using content:// (seeking may fail): " + uri);
        return uri;
    }

    private void releasePlayer() {
        if (loudnessEnhancer != null) {
            try {
                loudnessEnhancer.release();
            } catch (Exception e) {
                FLog.w(TAG, "Failed to release LoudnessEnhancer", e);
            }
            loudnessEnhancer = null;
        }
        if (player != null) {
            playWhenReady = player.getPlayWhenReady();
            lastSpeed = player.getPlaybackParameters();
            lastPosition = Math.max(0, player.getCurrentPosition() - trimStartMs);
            chipRetry.stop();
            player.removeListener(internalListener);
            player.release();
            player = null;
            pendingSeekMs = -1;
            needsPrepare = true;
            FLog.d(TAG, "ExoPlayer released");
        }
    }
}
