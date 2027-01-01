package com.fadcam.ui.faditor.compositor;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.ui.PlayerView;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.List;

/**
 * M-COMP-0 — gapless master playback engine.
 *
 * <p>Plays the whole master track as a single {@link ExoPlayer} <b>playlist</b>: one
 * {@link MediaItem} per clip, each carrying a {@link MediaItem.ClippingConfiguration} from the
 * clip's in/out points, with every source routed through the editor's remux-to-seekable cache
 * (via a {@link SourceResolver} supplied by the caller). ExoPlayer pre-buffers the next item
 * natively, so crossing a plain cut is a <i>warm</i> {@link Player.Listener#onMediaItemTransition}
 * continuation instead of the cold {@code setMediaItem()+prepare()} re-prepare that produces the
 * 100-400ms boundary freeze diagnosed in {@code DIAG_20260701_transition_preview.md}.</p>
 *
 * <p>PROBE PASS (device-verified 2026-07-02, Note 9 serial the sandbox phone, sandbox project
 * bdd51919 = 4 clips / 3 seams over genuine fragmented-MP4 FadCam recordings): the clipped playlist
 * built ({@code gapless playlist prepared: 4 clipped items}), rendered its first frame, and played
 * gaplessly through all three auto seams as warm {@code MEDIA_ITEM_TRANSITION_REASON_AUTO}
 * transitions — {@code ffmpeg freezedetect} found ZERO frozen frames at any seam (vs the legacy
 * path's 100-400ms cold-re-prepare stall on the same project), with no ExoPlayer/decoder errors.
 * A per-clip trim rebuilt the playlist and crossed the edited seam freeze-free; scrub across a seam
 * rendered the correct target frame; caption overlays animated continuously across every cut. This
 * validates the ClippingConfiguration-on-remuxed-fMP4 premise this engine rests on.</p>
 *
 * <h3>Eligibility</h3>
 * The engine handles the plain-cut case (PLAN §3.1 / M-COMP-0) PLUS L1: NORMAL-mode ({@code
 * Clip#LOOP_MODE_NORMAL}) loop-extension clips, PLUS L2: PING_PONG ({@code
 * Clip#LOOP_MODE_PING_PONG}) loop-extension clips whose baked-reversed file is already CACHED
 * (via {@link SourceResolver#resolveReversed}). It is eligible when EVERY master clip is a
 * non-image video clip whose loop mode is OFF / NORMAL / (baked) PING_PONG, and there are NO
 * transitions on the timeline. A PING_PONG clip whose reverse bake is missing or guard-too-long,
 * plus STILL clips / transitions / image clips, keep the proven legacy single-clip path (for
 * PING_PONG that means the legacy forward-tail preview until the bake completes and a rebuild
 * re-checks eligibility). Per-clip <b>speed</b> IS supported (applied on every window, including
 * loop reps and reverse legs — reverse legs play the baked file at the clip's speed).
 *
 * <h3>Loop-extension reps (L1)</h3>
 * A NORMAL-loop clip is expanded into MULTIPLE consecutive playlist windows: zero or more
 * "before" reps, the main pass, then zero or more "after" reps — each rep a clipped
 * {@link MediaItem} of the SAME (remux-resolved) source, all sharing one timeline clip index. Rep
 * count and each rep's played duration are computed with the EXACT clamp formula
 * {@code ExportManager.buildLoopExtensionItem} uses (~866-891: {@code reps = ceil(extensionMs /
 * trimmedPlayMs)}, {@code playedMs = min(trimmedPlayMs, extensionMs - repIndex*trimmedPlayMs)},
 * source range {@code [inPointMs, min(outPointMs, inPointMs + playedMs*speed))} — repIndex 0..N-1
 * appended in that order, so the LAST rep appended is the (possibly partial) clamped one) so that
 * preview window boundaries land on the SAME timeline offsets export produces. See
 * {@link #addLoopReps} for the mirrored math and {@link WindowInfo} for the per-window bookkeeping
 * that lets {@link #getCurrentPositionInWindow()} / {@link #getCurrentWindowDuration()} report a
 * single CONTINUOUS visual position/duration across all of a looped clip's reps (matching
 * {@code Clip#getVisualDurationMs()} / the {@code Timeline#getTotalDurationMs()} convention),
 * even though under the hood each rep is a separate ExoPlayer playlist window.
 *
 * <h3>Single-clip illusion</h3>
 * {@link FaditorPlayerManager} delegates its single-clip public API to this engine. To avoid
 * broad changes to {@code FaditorEditorActivity}'s polling loop, the engine preserves single-clip
 * semantics: {@link #getCurrentPositionInWindow()} is 0-based within the current TIMELINE CLIP
 * (continuous across loop reps when looped; ClippingConfiguration-window-local otherwise), and
 * {@link #isAtEndOfTimeline()} reports true only at the END of the whole playlist — never at an
 * internal seam (the engine crosses those itself and fires {@link SeamListener}). Seams BETWEEN
 * reps of the SAME clip are crossed silently (speed re-applied, no {@link SeamListener} callback)
 * so the activity's per-clip UI resync (caption/overlay rebind, trim UI, playhead re-home) never
 * re-fires mid-loop; the listener fires only when the TIMELINE CLIP actually changes. So the
 * activity keeps polling "the current clip" transparently while internal cold cuts AND loop wraps
 * simply vanish.
 */
public class MasterPlaybackEngine {

    private static final String TAG = "MasterPlayEngine";

    /** Resolves a clip's raw source URI to a SEEKABLE URI (remuxed faststart copy for fMP4). */
    public interface SourceResolver {
        @NonNull
        Uri resolveSeekable(@NonNull Clip clip);

        /**
         * L2: resolve the CACHED baked-reversed file for a PING_PONG clip's trimmed sub-range, or
         * {@code null} if the clip is not PING_PONG, its span is too long to bake, or the bake has
         * not completed yet. When non-null, the engine builds this clip's ping-pong reverse legs
         * from the returned file (TRUE reverse). When null for a PING_PONG clip, the clip (and thus
         * the whole timeline) is INELIGIBLE and playback falls to the legacy forward-tail path until
         * the bake finishes and a rebuild re-evaluates eligibility.
         */
        @Nullable
        default Uri resolveReversed(@NonNull Clip clip) {
            return null;
        }

        /**
         * True when {@code clip}'s file is gone or cannot be read. Its place is then kept by an empty stretch of the
         * same length ({@code addGapWindow}), so the rest of the film still plays and nothing after it moves.
         */
        default boolean isUnplayable(@NonNull Clip clip) {
            return false;
        }
    }

    /**
     * Fired (on the app main thread) when the player crosses into a different playlist window
     * belonging to a DIFFERENT TIMELINE CLIP than before. Window-to-window transitions BETWEEN
     * reps of the SAME looped clip (L1) do NOT fire this — they are crossed silently by the
     * engine (speed re-applied internally) so the activity's per-clip UI resync (caption/overlay
     * rebind, trim UI, playhead re-home) doesn't re-run on every loop wrap. See
     * {@link #internalListener}.
     */
    public interface SeamListener {
        /**
         * @param newClipIndex   the TIMELINE clip index now current (not the raw playlist window
         *                       index — for a looped clip several consecutive windows/reps share
         *                       one {@code newClipIndex})
         * @param autoAdvance    true when playback PLAYED THROUGH a plain cut
         *                       ({@code MEDIA_ITEM_TRANSITION_REASON_AUTO}); false when the window
         *                       change was caused by a user-initiated cross-item
         *                       {@code seekTo(window, pos)} ({@code REASON_SEEK}). Callers that
         *                       re-home the playhead to the new clip's start must do so only when
         *                       {@code autoAdvance} is true — on a seek the caller has already set
         *                       the authoritative (tapped/scrubbed) position.
         */
        void onSeam(int newClipIndex, boolean autoAdvance);
    }

    /**
     * Rank-1 resilience hook. Fired (on the app main thread, from the player's onPlayerError) when
     * the shared gapless player errors on a window that plays a baked REVERSED file (a PING_PONG
     * reverse leg). The listener MUST: (1) poison that clip's reversed URI in a per-session set the
     * {@link SourceResolver#resolveReversed} consults (so it returns null → that clip degrades to
     * forward reps ONLY, scoped per-clip), then (2) rebuild the gapless playlist and reseek to the
     * pre-error visual position. Because the failing window degrades to a forward-source rep with
     * the SAME clamp math, the black-out spread is contained to zero clips — playback resumes.
     *
     * <p>If the failing window is NOT a reverse leg (a forward source itself failing) the engine
     * cannot recover by poisoning a reversed URI; it reports {@code reversed == null} and the
     * listener falls back to whatever coarser handling it wants (today: log only, legacy behaviour).
     */
    public interface ErrorRecoveryListener {
        /**
         * @param clipId    the timeline clip id whose window failed, or null if unmappable
         * @param reversed  the poisoned reversed URI when the failing window was a reverse leg
         *                  (non-null ⇒ recoverable by degrading that clip to forward), else null
         * @param resumeClipId  clip id to reseek to after the rebuild (the pre-error visual clip)
         * @param resumeVisualPosMs  visual position within {@code resumeClipId} to reseek to
         */
        void onReverseWindowFailed(@Nullable String clipId, @Nullable Uri reversed,
                                   @Nullable String resumeClipId, long resumeVisualPosMs);

        /**
         * The video chip had no room for the clip's film; it is asked for again by itself.
         *
         * @param attempt 1 for the first refusal in a row
         * @return true when the listener dealt with it (the file cannot be read at all): no more tries
         */
        default boolean onChipRefused(@Nullable String clipId, int attempt) { return false; }
    }

    @NonNull
    private final Context context;
    @NonNull
    private final SourceResolver resolver;
    @NonNull
    private final SeamListener seamListener;
    @Nullable
    private ErrorRecoveryListener errorRecoveryListener;

    /** Debug-only: attach a media3 {@link androidx.media3.exoplayer.util.EventLogger} to every
     *  built player so the seam's decoder init/format-change/error signatures land in logcat. */
    private boolean eventLoggingEnabled = false;
    @Nullable
    private androidx.media3.exoplayer.util.EventLogger eventLogger;

    @Nullable
    private ExoPlayer player;
    @Nullable
    private PlayerView boundView;

    /**
     * Which "part" of a looped clip a window plays. MAIN windows exist for every clip (looped or
     * not) and carry the clip's full {@code [inPointMs, outPointMs)} range; BEFORE/AFTER windows
     * exist only for NORMAL-loop clips with a non-zero extension on that side.
     */
    private enum RepKind { MAIN, BEFORE, AFTER }

    /**
     * Per-playlist-window bookkeeping (L1). One entry per {@link MediaItem} actually added to the
     * ExoPlayer playlist — for a looped clip that is MULTIPLE consecutive entries (before-reps +
     * main + after-reps) all sharing {@link #clipIndex}/{@link #clipId}.
     */
    private static final class WindowInfo {
        final int clipIndex;      // index into Timeline.getClip(i) — SHARED across a clip's reps
        @NonNull final String clipId;
        @NonNull final RepKind kind;
        final long visualStartMs; // this window's offset within the clip's VISUAL duration (0-based)
        final long visualLenMs;   // this window's contribution to the clip's visual duration
        final float speed;
        /** True iff this window plays the baked REVERSED file (a PING_PONG reverse leg). Used by
         *  {@link #internalListener}'s onPlayerError to decide whether a failing window can be
         *  recovered by poisoning the reversed URI + degrading this clip to forward reps. */
        final boolean reverse;

        WindowInfo(int clipIndex, @NonNull String clipId, @NonNull RepKind kind,
                   long visualStartMs, long visualLenMs, float speed, boolean reverse) {
            this.clipIndex = clipIndex;
            this.clipId = clipId;
            this.kind = kind;
            this.visualStartMs = visualStartMs;
            this.visualLenMs = visualLenMs;
            this.speed = speed;
            this.reverse = reverse;
        }
    }

    /** One entry per playlist window, in playlist order (index == ExoPlayer media item index). */
    @NonNull
    private final List<WindowInfo> windows = new ArrayList<>();

    /**
     * The spine clips' audio effect cards, one card chain in the shared audio sink, re-staffed
     * with the playing clip's cards at every clip change ({@link #syncSpineCards}). Null until a
     * player is built.
     *
     * <p>The sink works on sound a buffer (0.4 s and more) before it is heard, so cards, their keys and pan are followed on
     * the sound's own clock ({@link SoundClock}, {@link #next}), not at the playhead. A clip's echo or room restarts at
     * each cut. Export is exact per clip.</p>
     */
    @Nullable private volatile com.fadcam.ui.faditor.audio.fx.AudioFxCardChain spineCards;
    /** Debug builds' sound proof only: a last processor that writes down what the film's own sound plays. Null in every other run. */
    @Nullable public static volatile java.util.function.Supplier<androidx.media3.common.audio.AudioProcessor> debugTail;
    /** AUD-1b: the playing clip's pan and channel choice, after the cards ({@link #refreshAudioPan}). */
    @NonNull private final PreviewPan spinePan = new PreviewPan();
    /** Clips by timeline index, for {@link #syncSpineCards}. */
    @NonNull private final List<Clip> spineClips = new ArrayList<>();

    private int currentWindow = 0;
    /** Timeline clip index of {@link #currentWindow}, tracked separately so seam suppression
     *  (same-clip rep transitions) can detect "did the TIMELINE CLIP change" cheaply. */
    private int currentClipIndex = -1;

    private final ChipRetry chipRetry = new ChipRetry(() -> this.player);

    private final Player.Listener internalListener = new Player.Listener() {
        @Override
        public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_READY) chipRetry.ready();
        }

        @Override
        public void onMediaItemTransition(@Nullable MediaItem mediaItem, int reason) {
            if (player == null) return;
            int idx = player.getCurrentMediaItemIndex();
            if (idx == currentWindow) return;
            currentWindow = idx;
            applyWindowSpeed(idx);
            int newClipIndex = idx >= 0 && idx < windows.size() ? windows.get(idx).clipIndex : -1;
            boolean clipChanged = newClipIndex != currentClipIndex;
            currentClipIndex = newClipIndex;
            if (clipChanged) syncSpineCards();
            // AUTO (played through) or SEEK across a boundary both need the activity's
            // per-clip UI sync. PLAYLIST_CHANGED (initial set) is skipped — the activity
            // sets up clip 0 itself on load. Seams BETWEEN REPS OF THE SAME LOOPED CLIP
            // (clipChanged == false) are crossed SILENTLY — no callback — so caption/overlay
            // rebind and playhead re-homing don't re-fire on every loop wrap (L1 seam
            // suppression; see SeamListener doc).
            if ((reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                    || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
                    && clipChanged && newClipIndex >= 0) {
                FLog.d(TAG, "seam -> window " + idx + " clip=" + newClipIndex + " reason=" + reason);
                seamListener.onSeam(newClipIndex, reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO);
            } else if (!clipChanged) {
                FLog.d(TAG, "loop rep wrap (suppressed) -> window " + idx
                        + " clip=" + newClipIndex + " reason=" + reason);
            }
        }

        @Override
        public void onPlayerError(@NonNull androidx.media3.common.PlaybackException error) {
            // RANK-1 RESILIENCE. With no handler here, ANY single-item decode failure left the one
            // shared player permanently errored → black spread across every clip (the ffcdc86
            // blackout). Map the failing window; if it is a baked REVERSED leg, hand it to the
            // recovery listener to POISON that reversed URI + rebuild (that clip degrades to forward
            // reps ONLY — scoped, not project-wide) + reseek to the pre-error visual position.
            int idx = player != null ? player.getCurrentMediaItemIndex() : -1;
            WindowInfo w = (idx >= 0 && idx < windows.size()) ? windows.get(idx) : null;
            String failClipId = w != null ? w.clipId : null;
            boolean isReverse = w != null && w.reverse;
            // Pre-error visual position for the reseek: the current window's visual start + local pos
            // (best-effort; if the player is already torn down we fall to the window's visual start).
            long resumeVisualPos = w != null ? w.visualStartMs : 0L;
            try {
                if (player != null && idx == currentWindow) {
                    long local = Math.max(0L, player.getCurrentPosition());
                    resumeVisualPos = (w != null ? w.visualStartMs : 0L) + local;
                }
            } catch (Exception ignored) { /* player may be in error state */ }
            FLog.e(TAG, "onPlayerError code=" + error.errorCode + " (" + error.getErrorCodeName()
                    + ") window=" + idx + " clip=" + failClipId + " reverseLeg=" + isReverse
                    + " msg=" + error.getMessage());
            if (VideoChip.isRefusal(error.errorCode)) {
                int attempt = chipRetry.refused();
                if (errorRecoveryListener != null
                        && errorRecoveryListener.onChipRefused(failClipId, attempt)) chipRetry.stop();
                return;
            }
            if (errorRecoveryListener != null) {
                Uri reversedUri = null;
                if (isReverse && failClipId != null) {
                    // The reverse leg's own baked URI (the one to poison). All this clip's reverse
                    // windows share it; grab from the failing MediaItem if available, else null and
                    // let the listener resolve it from the clip id.
                    androidx.media3.common.MediaItem mi =
                            player != null ? player.getCurrentMediaItem() : null;
                    if (mi != null && mi.localConfiguration != null) {
                        reversedUri = mi.localConfiguration.uri;
                    }
                }
                errorRecoveryListener.onReverseWindowFailed(failClipId, reversedUri,
                        failClipId, resumeVisualPos);
            }
        }
    };

    public MasterPlaybackEngine(@NonNull Context context,
                                @NonNull SourceResolver resolver,
                                @NonNull SeamListener seamListener) {
        this.context = context.getApplicationContext();
        this.resolver = resolver;
        this.seamListener = seamListener;
    }

    /** Rank-1: register the reverse-leg failure recovery hook (see {@link ErrorRecoveryListener}). */
    public void setErrorRecoveryListener(@Nullable ErrorRecoveryListener listener) {
        this.errorRecoveryListener = listener;
    }

    /** Debug-flag-gated: when enabled, a media3 {@link androidx.media3.exoplayer.util.EventLogger}
     *  is attached to every built player (decoder init / input-format change / videoDisabled /
     *  onPlayerError → logcat under the "EventLogger" tag). Call BEFORE {@link #prepareTimeline}. */
    public void setEventLoggingEnabled(boolean enabled) {
        this.eventLoggingEnabled = enabled;
    }

    // ── Eligibility ──────────────────────────────────────────────────────

    /**
     * Resolver-unaware eligibility (legacy callers). Treats PING_PONG clips as INELIGIBLE because
     * without a resolver it can't know whether their reversed file is baked. Prefer
     * {@link #isEligible(Timeline, SourceResolver)}.
     */
    public static boolean isEligible(@Nullable Timeline timeline) {
        return isEligible(timeline, null);
    }

    /**
     * Whether the timeline is a single track the gapless playlist can serve: plain cuts, L1
     * NORMAL-loop clips, (L2) PING_PONG-loop clips whose baked-reversed file is already CACHED
     * ({@code resolver.resolveReversed(clip) != null}), and IMAGE clips (played as native media3
     * image windows via {@code MediaItem.Builder#setImageDurationMs} — the same pipeline export
     * uses — so a freeze-frame/photo insert no longer punts the WHOLE project back to the legacy
     * cold-re-prepare path; see road_map 🔴 P0 2026-07-07). Two or more clips, or one clip with a loop extension
     * (STU-F7), and no transitions.
     * A PING_PONG clip whose bake is missing/too-long makes the whole timeline ineligible (legacy
     * forward-tail path handles it until the bake completes and a rebuild re-checks). STILL clips
     * remain legacy (L3).
     */
    public static boolean isEligible(@Nullable Timeline timeline, @Nullable SourceResolver resolver) {
        // One rule, testable without a player (GaplessEligibilityTest).
        return GaplessEligibility.eligible(timeline, resolver == null ? null : c -> resolver.resolveReversed(c) != null);
    }

    // ── Build / lifecycle ────────────────────────────────────────────────

    /**
     * Build the clipped playlist for {@code timeline} and prepare the player. Returns false if the
     * timeline is not eligible (caller must fall back to the legacy path).
     */
    public boolean prepareTimeline(@NonNull Timeline timeline, @NonNull PlayerView view) {
        if (!isEligible(timeline, resolver)) return false;
        releasePlayer();
        this.boundView = view;

        List<MediaItem> items = new ArrayList<>();
        windows.clear();
        // Per-clip voice-chain parity with export: mount the preview chain only when at
        // least one spine clip opted in, or preview would process audio the export will
        // not. KNOWN LIMIT, disclosed: a MIXED spine (one clip opted in, one not) is
        // processed whole in preview — one audio sink serves every window, so per-clip
        // gating mid-playback needs per-window chains and is not built.
        boolean anyVoiceFx = false;
        int count = timeline.getClipCount();
        for (int i = 0; i < count; i++) {
            if (timeline.getClip(i).isVoiceFxEnabled()) { anyVoiceFx = true; break; }
        }
        spineClips.clear();
        for (int i = 0; i < count; i++) spineClips.add(timeline.getClip(i));
        spineTimeline = timeline;
        soundMs = -1;
        for (int i = 0; i < count; i++) {
            Clip clip = timeline.getClip(i);
            if (resolver.isUnplayable(clip)) {
                addGapWindow(i, clip, items);
                continue;
            }
            if (clip.isImageClip()) {
                // Image clip: one native image window for the clip's whole visual duration
                // (loop extensions on a still are just more of the same frame). The RAW source
                // URI is used — the remux-to-seekable resolver is for fMP4 video only.
                addImageWindow(i, clip, items);
                continue;
            }
            Uri seekable = resolver.resolveSeekable(clip);
            int loopMode = clip.getLoopMode();
            if (loopMode == Clip.LOOP_MODE_PING_PONG && clip.hasLoopExtension()) {
                // L2: reversed file is guaranteed cached here (isEligible gated on it).
                Uri reversed = resolver.resolveReversed(clip);
                buildLoopedClipWindows(i, clip, seekable, reversed, items);
            } else if (loopMode == Clip.LOOP_MODE_NORMAL && clip.hasLoopExtension()) {
                buildLoopedClipWindows(i, clip, seekable, null, items);
            } else {
                addMainWindow(i, clip, seekable, items, 0L, clip.getTrimmedDurationMs());
            }
        }

        final boolean inStep = com.fadcam.ui.faditor.audio.live.LiveLanesSetting.oneMix(context, timeline);
        // AUD-1c: a clip's clean-up copy plays in place of its file's sound (CleanSoundSource; the export uses the same)
        ExoPlayer p = new ExoPlayer.Builder(context, fxChainRenderersFactory(anyVoiceFx,
                inStep && GaplessEligibility.runsOn(timeline)))
                .setMediaSourceFactory(com.fadcam.ui.faditor.audio.CleanSoundSource.create(context))
                .build();
        com.fadcam.ui.faditor.audio.live.LiveLanesSetting.watch(p);
        p.setRepeatMode(Player.REPEAT_MODE_OFF);
        // NOTE (2026-07-28): playlist preloading was TRIED HERE AND DID NOT HELP — do not
        // re-add it without new evidence. media3's PreloadConfiguration.DEFAULT disables
        // preloading, so setting a 2s target looked like the obvious fix for the per-seam
        // stall. Measured on the Note 9 (project 74e36000, EventLogger): baseline seam cost
        // 250/271/330ms vs 219/236/398ms with preloading — the same mean, and the event
        // sequence was byte-for-byte the same shape (videoDisabled -> videoEnabled ->
        // downstreamFormat -> renderedFirstFrame, the next window's format still arriving only
        // AFTER the transition). It costs an extra buffered period for no measured gain.
        // The renderer teardown at each item transition is the thing to attack; see
        // handoff §0z 2026-07-28 ~06:15.
        p.addListener(internalListener);
        if (eventLoggingEnabled) {
            try {
                eventLogger = new androidx.media3.exoplayer.util.EventLogger();
                p.addAnalyticsListener(eventLogger);
                FLog.d(TAG, "EventLogger attached to gapless player (debug)");
            } catch (Throwable t) {
                FLog.w(TAG, "EventLogger attach failed (non-fatal): " + t.getMessage());
            }
        }
        p.setMediaItems(items);
        p.prepare();
        currentWindow = 0;
        currentClipIndex = windows.isEmpty() ? -1 : windows.get(0).clipIndex;
        applyWindowSpeed(0);
        syncSpineCards();
        this.player = p;
        view.setPlayer(p);
        FLog.d(TAG, "gapless playlist prepared: " + items.size() + " clipped items ("
                + count + " timeline clips)");
        return true;
    }

    /**
     * L1: expand a NORMAL-loop clip into before-reps + main pass + after-reps, each a separate
     * playlist window sharing {@code clipIndex}. Rep count/duration/source-range math MIRRORS
     * {@code ExportManager.buildLoopExtensionItem} (~866-891) EXACTLY — same {@code ceil} rep
     * count, same clamp formula, same source-range formula, same rep-append order (repIndex
     * 0..N-1, so the LAST rep appended — closest to the main pass for "before", furthest from it
     * for "after" — is the one that absorbs the clamp/partial duration) — so preview window
     * boundaries land on the same timeline offsets export produces (preview time == export time).
     */
    private void buildLoopedClipWindows(int clipIndex, @NonNull Clip clip, @NonNull Uri seekable,
                                         @Nullable Uri reversed, @NonNull List<MediaItem> items) {
        long trimmedPlayMs = clip.getTrimmedDurationMs();
        long loopBeforeMs = clip.getLoopBeforeMs();
        long loopAfterMs = clip.getLoopAfterMs();
        long visualCursorMs = 0L;

        if (loopBeforeMs > 0 && trimmedPlayMs > 0) {
            visualCursorMs = addLoopReps(clipIndex, clip, seekable, reversed, items, RepKind.BEFORE,
                    loopBeforeMs, trimmedPlayMs, visualCursorMs);
        }
        addMainWindow(clipIndex, clip, seekable, items, visualCursorMs, trimmedPlayMs);
        visualCursorMs += trimmedPlayMs;
        if (loopAfterMs > 0 && trimmedPlayMs > 0) {
            addLoopReps(clipIndex, clip, seekable, reversed, items, RepKind.AFTER,
                    loopAfterMs, trimmedPlayMs, visualCursorMs);
        }
    }

    /**
     * Append the before/after loop-extension rep windows for one side of a looped clip. Returns
     * the visual cursor AFTER the appended reps (== {@code startVisualMs + extensionMs}).
     *
     * <p>L2: when {@code reversedUri != null} this is a PING_PONG clip, and alternate reps play the baked REVERSED
     * file (true reverse). Which reps, and the window each plays, come from {@link
     * com.fadcam.ui.faditor.model.PingPongLeg}, the rule the export uses too (STU-F7, 11-27): the rep next to the clip's
     * own pass plays backward and they alternate from there, each starting where its neighbour ended.</p>
     */
    private long addLoopReps(int clipIndex, @NonNull Clip clip, @NonNull Uri seekable,
                              @Nullable Uri reversedUri, @NonNull List<MediaItem> items,
                              @NonNull RepKind kind,
                              long extensionMs, long trimmedPlayMs, long startVisualMs) {
        int reps = (int) Math.ceil(extensionMs / (double) trimmedPlayMs);
        float speed = clip.getSpeedMultiplier();
        long inPointMs = clip.getInPointMs();
        long outPointMs = clip.getOutPointMs();
        boolean isBefore = kind == RepKind.BEFORE;
        long visualCursorMs = startVisualMs;
        for (int r = 0; r < reps; r++) {
            // Same clamp as ExportManager.buildLoopExtensionItem: only the last rep in append
            // order can be partial; every earlier rep gets the full trimmedPlayMs.
            long playedMs = Math.min(trimmedPlayMs, extensionMs - (long) r * trimmedPlayMs);
            if (playedMs <= 0) continue;
            long sourceSpanMs = Math.max(1L, (long) (playedMs * speed));

            // STU-F7: the SAME rule as the export (PingPongLeg): the leg next to the clip's own pass plays
            // backward and the legs alternate from there, each starting where its neighbour ended.
            com.fadcam.ui.faditor.model.PingPongLeg leg = com.fadcam.ui.faditor.model.PingPongLeg.of(
                    isBefore, reps, r, inPointMs, outPointMs, sourceSpanMs, reversedUri != null);
            boolean reverse = leg.reverse;
            Uri uri = reverse ? reversedUri : seekable;
            long startMs = leg.startMs;
            long endMs = leg.endMs;
            // AUD-1c: a backward leg's clean sound is the clean copy reversed; until it is made (in the
            // background, once) that leg plays the reversed file's own sound.
            String cleanSound = clip.getCleanSoundFile();
            if (reverse && cleanSound != null) {
                cleanSound = com.fadcam.ui.faditor.audio.CleanSoundReversed.readyFor(clip);
                if (cleanSound == null) com.fadcam.ui.faditor.audio.CleanSoundReversed.makeAsync(clip, null);
            }
            MediaItem item = com.fadcam.ui.faditor.audio.CleanSoundSource.mark(new MediaItem.Builder()
                    .setUri(uri)
                    .setMediaId(clip.getId() + "#" + kind.name() + r)
                    .setClippingConfiguration(
                            new MediaItem.ClippingConfiguration.Builder()
                                    .setStartPositionMs(startMs)
                                    .setEndPositionMs(endMs)
                                    .build()), cleanSound)
                    .build();
            items.add(item);
            windows.add(new WindowInfo(clipIndex, clip.getId(), kind,
                    visualCursorMs, playedMs, speed, reverse));
            visualCursorMs += playedMs;
        }
        return visualCursorMs;
    }

    /** Append the (single) main-pass window for a clip — the un-looped full [inPoint,outPoint). */
    private void addMainWindow(int clipIndex, @NonNull Clip clip, @NonNull Uri seekable,
                                @NonNull List<MediaItem> items,
                                long visualStartMs, long visualLenMs) {
        long inMs = clip.getInPointMs();
        long outMs = clip.getOutPointMs();
        MediaItem item = com.fadcam.ui.faditor.audio.CleanSoundSource.mark(new MediaItem.Builder()
                .setUri(seekable)
                .setMediaId(clip.getId())
                .setClippingConfiguration(
                        new MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(inMs)
                                .setEndPositionMs(outMs)
                                .build()), clip)   // AUD-1c
                .build();
        items.add(item);
        windows.add(new WindowInfo(clipIndex, clip.getId(), RepKind.MAIN,
                visualStartMs, visualLenMs, clip.getSpeedMultiplier(), /* reverse = */ false));
    }

    /**
     * Append the single window for an IMAGE clip: a media3 image {@link MediaItem}
     * ({@code setImageDurationMs}) played by the default {@code ImageRenderer} and displayed by
     * {@code PlayerView}'s image output — the SAME image pipeline {@code ExportManager}
     * ({@code buildVideoMediaItem}) uses, so preview and export agree on image handling. The
     * window spans the clip's whole VISUAL duration (trimmed + any loop extension: repeating or
     * reversing a still frame is identical to showing it longer), at speed 1 (speed is meaningless
     * for a still; the clip's duration IS the duration). No ClippingConfiguration — the image has
     * no source timeline to clip.
     */
    private void addImageWindow(int clipIndex, @NonNull Clip clip, @NonNull List<MediaItem> items) {
        long visualLenMs = Math.max(1L, clip.hasLoopExtension()
                ? clip.getVisualDurationMs() : clip.getTrimmedDurationMs());
        // ⚠ LEDGER §2e, preview half. Without an explicit MIME the extension-less asset name is
        // unresolvable, ExoPlayer routes the still to the progressive/video path, and the image
        // simply never displays in the editor — the same root cause that killed the EXPORT. Fixed
        // in both surfaces from one authority so they cannot diverge.
        // No part of the player reads a GIF, and one of them stopped the whole film: its first picture (STU-giftrack).
        android.net.Uri picture = com.fadcam.ui.faditor.util.GifTrack.still(context, clip.getSourceUri());
        MediaItem item = new MediaItem.Builder()
                .setUri(picture)
                .setMediaId(clip.getId())
                .setMimeType(com.fadcam.ui.faditor.util.ImageMime.of(context, picture))
                .setImageDurationMs(visualLenMs)
                .build();
        items.add(item);
        windows.add(new WindowInfo(clipIndex, clip.getId(), RepKind.MAIN,
                /* visualStartMs = */ 0L, visualLenMs, /* speed = */ 1f, /* reverse = */ false));
    }

    /**
     * A clip whose file is gone or damaged: a blank picture for as long as the clip lasts (12-23). With the broken
     * file in the playlist the player failed at that clip, was rebuilt, and failed again; an empty file at the start
     * of a project kept "Opening project" up for good. The editor covers the blank with its Missing card. It runs at
     * the clip's own speed, so a seek measured in the clip's media time lands where it should.
     */
    private void addGapWindow(int clipIndex, @NonNull Clip clip, @NonNull List<MediaItem> items) {
        long visualLenMs = Math.max(1L, clip.hasLoopExtension()
                ? clip.getVisualDurationMs() : clip.getTrimmedDurationMs());
        float speed = clip.isImageClip() || clip.getSpeedMultiplier() <= 0f ? 1f : clip.getSpeedMultiplier();
        items.add(new MediaItem.Builder()
                .setUri("android.resource://" + context.getPackageName() + "/" + com.fadcam.R.drawable.studio_gap)
                .setMediaId(clip.getId())
                .setMimeType(androidx.media3.common.MimeTypes.IMAGE_PNG)
                .setImageDurationMs(Math.max(1L, Math.round(visualLenMs * (double) speed)))
                .build());
        windows.add(new WindowInfo(clipIndex, clip.getId(), RepKind.MAIN, 0L, visualLenMs, speed, false));
    }

    /**
     * Give the sink's card chain the cards of the clip now playing. The drawer calls
     * {@link #refreshAudioFx} after any card edit; clip changes call this themselves.
     */
    private void syncSpineCards() {
        com.fadcam.ui.faditor.audio.fx.AudioFxCardChain cards = spineCards;
        if (cards == null) return;
        Clip c = currentClipIndex >= 0 && currentClipIndex < spineClips.size()
                ? spineClips.get(currentClipIndex) : null;
        if (soundMs < 0) cards.setStack(com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory.cardsOf(c));
        Sounding[] all = new Sounding[spineClips.size()];
        for (int i = 0; i < all.length; i++) all[i] = new Sounding(i, null);
        sounding = all;
        refreshAudioPan();
    }

    /** A clip's sound as the playback thread may read it. */
    private final class Sounding {
        @Nullable final com.fadcam.ui.faditor.audio.fx.AudioFxStack cards;
        final PreviewPan.Shot pan;
        final long startMs;

        /** {@code was}: the same clip a moment ago, whose cards stay the same object, so they are not handed over again. */
        Sounding(int i, @Nullable Sounding was) {
            Clip c = spineClips.get(i);
            com.fadcam.ui.faditor.audio.fx.AudioFxStack s = was != null ? was.cards
                    : com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory.cardsOf(c);
            cards = s == null || was != null ? s : s.copy();
            pan = new PreviewPan.Shot(c);
            Timeline t = spineTimeline;
            // only the clips about to be heard need their place: asking for it walks the timeline
            startMs = was == null ? -1 : t != null && i < t.getClipCount() && t.getClip(i) == c ? t.getClipStartMs(i) : was.startMs;
        }
    }

    @Nullable private Timeline spineTimeline;
    /** One per timeline clip. The app thread replaces them, the playback thread reads them. */
    @NonNull private volatile Sounding[] sounding = new Sounding[0];
    @Nullable private Sounding heardLast;
    /** Where on the film the sound now going into the effects stands; -1 until its clock has spoken. */
    private volatile long soundMs = -1;

    private long filmMs() { return soundMs >= 0 ? soundMs : com.fadcam.ui.faditor.audio.bus.SoundLayers.Preview.playhead(); }

    /** Playback thread, before each buffer of the film's own sound: its clip's cards and pan, at the buffer's own place. */
    private void next(@Nullable com.fadcam.ui.faditor.audio.fx.AudioFxCardChain cards, WindowInfo[] pieces, int window, double mediaMs) {
        if (cards == null || cards != spineCards || window < 0 || window >= pieces.length) return;
        WindowInfo w = pieces[window];
        Sounding[] all = sounding;
        if (w.clipIndex < 0 || w.clipIndex >= all.length) return;
        Sounding s = all[w.clipIndex];
        double ms = w.visualStartMs + mediaMs / (w.speed > 0 ? w.speed : 1);
        if (heardLast == null || s.cards != heardLast.cards) cards.setStack(s.cards);
        heardLast = s;
        cards.nextFrom(ms, w.speed);
        spinePan.at(s.pan, ms);
        soundMs = s.startMs >= 0 ? s.startMs + Math.round(ms) : com.fadcam.ui.faditor.audio.bus.SoundLayers.Preview.playhead();
    }

    /**
     * AUD-1b: give the sink the playing clip's pan at the playhead (its keys are followed this
     * way). The editor calls it on every playhead tick; clip changes call it themselves.
     */
    public void refreshAudioPan() {
        Clip c = currentClipIndex >= 0 && currentClipIndex < spineClips.size()
                ? spineClips.get(currentClipIndex) : null;
        Sounding[] all = sounding.clone();
        for (int i = Math.max(0, currentClipIndex); i <= currentClipIndex + 1 && i < all.length; i++) all[i] = new Sounding(i, all[i]);
        sounding = all;
        if (soundMs < 0) spinePan.apply(c, c == null ? 0L : currentVisualInClip());
        if (spineCards != null && c != null) spineCards.tick(currentVisualInClip());   // EQ-1b: its cards' keys
    }

    /** Re-read the playing spine clip's audio effect cards (after an add/move/remove/knob edit). */
    public void refreshAudioFx() {
        syncSpineCards();
    }

    private void applyWindowSpeed(int window) {
        if (player == null || window < 0 || window >= windows.size()) return;
        float speed = windows.get(window).speed;
        player.setPlaybackParameters(new PlaybackParameters(speed));
    }

    /**
     * C1.E — the renderers factory that mounts the REAL-TIME FX chain into preview audio.
     * The chain is built by the SAME factory export uses ({@code AudioFxChainFactory}), so
     * what the user hears while editing is what lands in the file. A fresh chain per player
     * build (processors are stateful; one instance serves exactly one pipeline).
     *
     * <p>The chain is wrapped by {@link UiSyncAudioProcessor}, which per AUDIO BUFFER
     * (~10–40 ms) bridges the UI toggle into the injected bypass flag (so a C7 A/B flip is
     * audible instantly, no rebuild) and mirrors the compressor's live gain reduction back
     * onto the drawer's C6 bar. The UI coupling lives HERE — a full-tree layer — never in
     * {@code faditor/audio/fx/}, which run-audio-fx.sh compiles against stubs.</p>
     */
    @NonNull
    private androidx.media3.exoplayer.DefaultRenderersFactory fxChainRenderersFactory(
            boolean mountVoiceChain, boolean runsOn) {
        return new androidx.media3.exoplayer.DefaultRenderersFactory(context) {
            /**
             * AUD-live, with the sound lanes in one mix (the same setting): a second video decoder is warmed up with the next
             * clip, so the film does not stop at a cut between two key frames. Without it Media3 plays a clip out, shuts its
             * decoders and opens them again, 150 to 330 ms at every cut (Note 9).
             * Only for a film whose clips sound alike (GaplessEligibility.runsOn).
             */
            { if (runsOn) experimentalSetEnableMediaCodecVideoRendererPrewarming(true); }

            private final WindowInfo[] pieces = windows.toArray(new WindowInfo[0]);
            private com.fadcam.ui.faditor.audio.fx.AudioFxCardChain mine;
            private final SoundClock clock = new SoundClock((window, ms) -> next(mine, pieces, window, ms));

            @Override
            protected void buildAudioRenderers(@NonNull Context context, int extensions,
                    @NonNull androidx.media3.exoplayer.mediacodec.MediaCodecSelector select, boolean fallback, @NonNull AudioSink sink,
                    @NonNull android.os.Handler h, @NonNull androidx.media3.exoplayer.audio.AudioRendererEventListener l,
                    @NonNull java.util.ArrayList<androidx.media3.exoplayer.Renderer> out) {
                out.add(clock.renderer(context, getCodecAdapterFactory(), select, fallback, sink, h, l));
            }

            @Override
            @Nullable
            protected AudioSink buildAudioSink(android.content.Context context,
                    boolean enableFloatOutput, boolean enableAudioTrackPlaybackParams) {
                // Voice clean-up, then the effect cards, then (the player's) volume: the order
                // every export path uses (AudioFxChainFactory.addPreVolumeTo, 12-10 ruling). The
                // card chain is mounted always, copying sound through untouched while the playing
                // clip has no card, so adding the first card is heard without a rebuild.
                com.fadcam.ui.faditor.audio.fx.AudioFxCardChain cards =
                        new com.fadcam.ui.faditor.audio.fx.AudioFxCardChain(null);
                spineCards = cards;
                mine = cards;
                heardLast = null;
                syncSpineCards();
                androidx.media3.common.audio.AudioProcessor[] processors =
                        com.fadcam.ui.faditor.audio.fx.AudioFxChainFactory.previewSinkChain(
                                mountVoiceChain
                                        ? new UiSyncAudioProcessor(
                                                com.fadcam.ui.faditor.audio.fx.FxChain.createVoiceChain(48000))
                                        : null,
                                cards, spinePan.processor(), new com.fadcam.ui.faditor.audio.fx.SoundLayerChain(
                                        com.fadcam.ui.faditor.audio.bus.SoundLayers.Preview::beneathAll, MasterPlaybackEngine.this::filmMs));
                final java.util.function.Supplier<androidx.media3.common.audio.AudioProcessor> tail = debugTail;
                if (tail != null) {
                    processors = java.util.Arrays.copyOf(processors, processors.length + 1);
                    processors[processors.length - 1] = tail.get();
                }
                return clock.watch(new androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
                        .setEnableFloatOutput(enableFloatOutput)
                        .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                        .setAudioProcessors(runsOn ? com.fadcam.ui.faditor.audio.live.OneFormat.after(processors) : processors)
                        .build());
            }
        };
    }

    /**
     * Delegates every {@code AudioProcessor} call to the real chain and, per buffer, keeps
     * the UI toggle and the engine's bypass flag consistent in BOTH directions:
     *
     * <p>UI → engine (C7): {@code AudioDrawerTabs.fxChainBypassed} →
     * {@link FxChain#setBypassed}. Engine → UI (C6): {@link FxChain#getGainReductionDb} →
     * {@code AudioDrawerTabs.reportGainReductionDb}.</p>
     */
    private static final class UiSyncAudioProcessor implements AudioProcessor {

        private final com.fadcam.ui.faditor.audio.fx.FxChain delegate;

        UiSyncAudioProcessor(@NonNull com.fadcam.ui.faditor.audio.fx.FxChain delegate) {
            this.delegate = delegate;
        }

        private void sync() {
            boolean uiBypassed = com.fadcam.ui.faditor.tools.AudioDrawerTabs.fxChainBypassed;
            if (delegate.isBypassed() != uiBypassed) {
                delegate.setBypassed(uiBypassed);
            }
            float gr = delegate.getGainReductionDb();
            if (!Float.isNaN(gr)) {
                com.fadcam.ui.faditor.tools.AudioDrawerTabs.reportGainReductionDb(gr);
            }
        }

        @Override
        @NonNull
        public AudioProcessor.AudioFormat configure(
                @NonNull AudioProcessor.AudioFormat inputAudioFormat)
                throws UnhandledAudioFormatException {
            sync();
            return delegate.configure(inputAudioFormat);
        }

        @Override
        public boolean isActive() {
            return delegate.isActive();
        }

        @Override
        public void queueInput(@NonNull java.nio.ByteBuffer inputBuffer) {
            sync();
            delegate.queueInput(inputBuffer);
        }

        @Override
        public java.nio.ByteBuffer getOutput() {
            return delegate.getOutput();
        }

        @Override
        public void queueEndOfStream() {
            delegate.queueEndOfStream();
        }

        @Override
        public boolean isEnded() {
            return delegate.isEnded();
        }

        @Override
        public void flush() {
            sync();
            delegate.flush();
        }

        @Override
        public void reset() {
            delegate.reset();
        }
    }

    public void releasePlayer() {
        chipRetry.stop();
        if (player != null) {
            player.removeListener(internalListener);
            if (eventLogger != null) {
                try { player.removeAnalyticsListener(eventLogger); } catch (Exception ignored) {}
                eventLogger = null;
            }
            player.release();
            player = null;
        }
    }

    public boolean isPrepared() {
        return player != null;
    }

    @Nullable
    public ExoPlayer getPlayer() {
        return player;
    }

    // ── Window <-> clip mapping ──────────────────────────────────────────

    public int getCurrentWindow() {
        return currentWindow;
    }

    /**
     * Clip id of the TIMELINE CLIP the current window belongs to, or null if not prepared. Unlike
     * {@link #getCurrentWindow()} (a raw playlist window index — MEANINGLESS as a clip index once
     * a looped clip occupies more than one window), this is stable across a clip's reps and is
     * what callers should use to resolve "which clip is playing right now" (e.g. resuming after a
     * playlist rebuild — see {@code FaditorPlayerManager#rebuildGaplessTimeline}).
     */
    @Nullable
    public String getCurrentClipId() {
        if (currentWindow < 0 || currentWindow >= windows.size()) return null;
        return windows.get(currentWindow).clipId;
    }

    /**
     * FIRST playlist window index for a clip id (the before-extension start when looped,
     * otherwise the main-pass window), or -1 if the clip is not in this playlist. Looped clips
     * occupy a CONTIGUOUS run of windows [firstWindowForClipId(id), lastWindowForClipId(id)] — see
     * {@link #visualPositionToWindow}.
     */
    public int windowForClipId(@Nullable String clipId) {
        if (clipId == null) return -1;
        for (int i = 0; i < windows.size(); i++) {
            if (windows.get(i).clipId.equals(clipId)) return i;
        }
        return -1;
    }

    /** LAST playlist window index for a clip id (its final loop rep, or its main pass if not
     *  looped), or -1 if not found. */
    private int lastWindowForClipId(@Nullable String clipId) {
        if (clipId == null) return -1;
        for (int i = windows.size() - 1; i >= 0; i--) {
            if (windows.get(i).clipId.equals(clipId)) return i;
        }
        return -1;
    }

    /**
     * Resolve a clip-relative position (0-based across all the clip's reps, in SOURCE ms: timeline
     * ms x speed, equal to visual ms at 1x) to the playlist window that contains it and the
     * window-LOCAL source position. Clamps to [0, the clip's total length].
     * {@code fromWindow} is any window belonging to the target clip (used to scan forward/back to
     * that clip's contiguous window run without a clip-id string compare per window).
     */
    @NonNull
    private int[] visualPositionToWindow(int fromWindow, long visualPositionMs) {
        long clampedInput = Math.max(0L, Math.min(visualPositionMs, Integer.MAX_VALUE));
        if (fromWindow < 0 || fromWindow >= windows.size()) {
            return new int[]{Math.max(0, fromWindow), (int) clampedInput};
        }
        String clipId = windows.get(fromWindow).clipId;
        int first = fromWindow;
        while (first > 0 && windows.get(first - 1).clipId.equals(clipId)) first--;
        int last = fromWindow;
        while (last < windows.size() - 1 && windows.get(last + 1).clipId.equals(clipId)) last++;
        // The position is SOURCE time (the editor passes timeline ms x speed): see GaplessSeekMap (STU-5 D10).
        int n = windows.size();
        long[] vs = new long[n], vl = new long[n];
        float[] sp = new float[n];
        for (int i = first; i <= last; i++) {
            WindowInfo w = windows.get(i);
            vs[i] = w.visualStartMs;
            vl[i] = w.visualLenMs;
            sp[i] = w.speed;
        }
        return GaplessSeekMap.resolve(vs, vl, sp, first, last, clampedInput);
    }

    // ── Position / transport (all single-clip-relative; CONTINUOUS/visual across loop reps) ──

    /**
     * Seek to {@code visualPositionMs} — 0-based within the clip's VISUAL duration (across all
     * loop reps when looped, same as the trimmed region when not). Switches to whichever playlist
     * window contains that position (may differ from the clip's first window for a looped clip).
     */
    public void seekInClip(@NonNull String clipId, long visualPositionMs) {
        if (player == null) return;
        int window = windowForClipId(clipId);
        if (window < 0) return;
        int[] resolved = visualPositionToWindow(window, visualPositionMs);
        player.seekTo(resolved[0], resolved[1]);
        chipRetry.onSeek();
    }

    /** Seek within the CURRENT clip, 0-based across its VISUAL duration (all its loop reps). */
    public void seekInCurrentWindow(long visualPositionMs) {
        if (player == null) return;
        int[] resolved = visualPositionToWindow(currentWindow, visualPositionMs);
        player.seekTo(resolved[0], resolved[1]);
    }

    /**
     * Current position, 0-based within the CURRENT CLIP's visual duration — CONTINUOUS across
     * loop reps (rep N's window-local position is offset by its {@code visualStartMs}), so the
     * playhead advances smoothly through an extension instead of resetting to 0 at every rep seam.
     * For a non-looped clip this is exactly the window-local (ClippingConfiguration-local)
     * position, unchanged from pre-L1 behavior.
     *
     * <p>⚠ UNIT: MEDIA (source) ms — it advances at the window's playback SPEED. It round-trips
     * against {@link #seekInClip}, which takes the same unit, and against the activity's
     * {@code localMs * speed} seek arithmetic. For the TIMELINE clock use
     * {@link #getCurrentTimelineMs}, which converts to visual ms — mixing the two is what snapped
     * the playhead 2091ms at the first seam (see {@link #currentVisualInClip()}).</p>
     */
    public long getCurrentPositionInWindow() {
        if (player == null) return 0L;
        long local = Math.max(0L, player.getCurrentPosition());
        if (currentWindow < 0 || currentWindow >= windows.size()) return local;
        // STU-8e: the window's start in SOURCE time, as seekInClip measures it (GaplessSeekMap). It added the
        // timeline start to the source local: a sped-up loop's later passes came back early.
        WindowInfo w = windows.get(currentWindow);
        return GaplessSeekMap.positionOf(w.visualStartMs, w.speed, local);
    }

    /**
     * Window-local position expressed in TIMELINE (visual/wall-clock) ms rather than SOURCE ms.
     *
     * <p>⚠ THE UNIT SPLIT THAT CAUSED THE SEAM SNAP. {@code player.getCurrentPosition()} is MEDIA
     * time: it advances at the window's playback SPEED, so a clip at 0.75× reports 4889ms of media
     * over 6518ms of wall clock. Every LENGTH the engine and the timeline deal in, by contrast, is
     * already speed-divided VISUAL ms — {@link Clip#getTrimmedDurationMs()} returns
     * {@code (out-in)/speed}, and {@link WindowInfo#visualLenMs} is built from it. Adding a media
     * position to a visual prefix sum (which {@link #getCurrentTimelineMs} did) therefore made the
     * whole timeline clock LIMP at the clip's speed and then SNAP forward by
     * {@code (visual - media)} the instant the seam fired.</p>
     *
     * <p>Device-measured on the Note 20 (2026-09-02, JoyRaptor's 4-clip project, clip 0 = 4889ms of
     * source at 0.75× = 6518ms visual): PHDIAG showed {@code playerPos} and {@code head} both
     * advancing at 0.746× through clip 0, {@code head=4631} at the moment the seam fired, then
     * {@code head=6722} on the very next tick — a <b>+2091ms forward snap in one frame</b>. The
     * same 0.25×/s deficit made {@code AudioLayerSync}'s {@code expected} lag the music by
     * ~250ms/s, tripping its {@code TRIM_MS=120} desync branch every ~750ms
     * ({@code drift desync [0] err=127 -> repark} five times inside a 6.5s clip) — which pauses,
     * re-seeks and restarts the music player. That is the "stammering / dropping out" report.</p>
     */
    private long currentVisualInClip() {
        if (player == null) return 0L;
        long local = Math.max(0L, player.getCurrentPosition());
        if (currentWindow < 0 || currentWindow >= windows.size()) return local;
        WindowInfo w = windows.get(currentWindow);
        return w.visualStartMs + mediaToVisual(w.speed, local);
    }

    /** MEDIA (source) ms → VISUAL (timeline/wall-clock) ms for a window playing at {@code speed}. */
    private static long mediaToVisual(float speed, long mediaMs) {
        if (speed <= 0f || speed == 1f) return mediaMs;
        return Math.round(mediaMs / (double) speed);
    }

    /**
     * Absolute TIMELINE position (ms, 0-based) of the current playback point — the single
     * authoritative mapping from engine window+local to timeline. For a non-looped timeline it
     * is the sum of prior clips' visual spans plus the window-local position within the current
     * clip. This is what the activity must use to derive the playhead segment during gapless
     * playback, not a per-clip fraction clamped into the wrong clip's in/out range (the bug that
     * pinned the head at 11811 while the engine ran to 9863+).
     *
     * <p>Uses {@link #currentVisualInClip()}, NOT {@link #getCurrentPositionInWindow()}: the
     * prefix sum is in visual ms, so the local term must be too. See that method for the measured
     * seam snap this closes. The media-ms contract of {@code getCurrentPositionInWindow} /
     * {@code seekInClip} is deliberately left alone — those two round-trip against each other and
     * against the activity's own {@code localMs * speed} seek arithmetic.</p>
     */
    public long getCurrentTimelineMs(@NonNull Timeline timeline) {
        if (player == null || currentWindow < 0 || currentWindow >= windows.size()) return 0L;
        int clipIdx = windows.get(currentWindow).clipIndex;
        // STU-5 choice A: the clip's start from the one rule (overlapped at a transition when the project says so).
        long timelineMs = timeline.getClipStartMs(clipIdx);
        timelineMs += currentVisualInClip();
        return timelineMs;
    }

    /**
     * Total VISUAL duration (ms) of the CURRENT CLIP — the sum of all its rep windows (== {@code
     * Clip#getVisualDurationMs()} when looped, == the trimmed duration otherwise). Pairs with
     * {@link #getCurrentPositionInWindow()} so position/duration both read "continuous across the
     * whole clip," matching the {@code Timeline#getTotalDurationMs()} / activity convention of
     * using visual duration for looped clips.
     */
    public long getCurrentWindowDuration() {
        if (player == null) return 0L;
        if (currentWindow < 0 || currentWindow >= windows.size()) {
            long d = player.getDuration();
            return d == androidx.media3.common.C.TIME_UNSET ? 0L : Math.max(0L, d);
        }
        int last = lastWindowForClipId(windows.get(currentWindow).clipId);
        if (last < 0) last = currentWindow;
        WindowInfo lastWindow = windows.get(last);
        return lastWindow.visualStartMs + lastWindow.visualLenMs;
    }

    /** True only when the WHOLE playlist has ended (never at an internal seam, including loop-rep
     *  seams). */
    public boolean isAtEndOfTimeline() {
        if (player == null) return false;
        if (player.getPlaybackState() == Player.STATE_ENDED) return true;
        // At the LAST playlist window (the last rep of the last clip, or its main pass if not
        // looped), near its end, treat as end-of-timeline so the activity's stop logic runs
        // (mirrors FaditorPlayerManager.isAtTrimEnd's 150ms grace).
        if (currentWindow == windows.size() - 1) {
            long d = player.getDuration();
            long dur = d == androidx.media3.common.C.TIME_UNSET ? 0L : Math.max(0L, d);
            long pos = Math.max(0L, player.getCurrentPosition());
            return dur > 0 && pos >= dur - 150L;
        }
        return false;
    }

    public void play() {
        if (player == null) return;
        player.play();
        chipRetry.onPlay();
    }

    public void pause() {
        if (player != null) player.pause();
    }

    public boolean isPlaying() {
        return player != null && player.isPlaying();
    }

    public boolean getPlayWhenReady() {
        return player != null && player.getPlayWhenReady();
    }

    public boolean isReady() {
        return player != null && player.getPlaybackState() == Player.STATE_READY;
    }

    public boolean isEnded() {
        return player != null && player.getPlaybackState() == Player.STATE_ENDED;
    }

    public void setPlaybackSpeed(float speed, boolean pitchCompensation) {
        if (player != null) {
            float pitch = pitchCompensation ? 1.0f : speed;
            player.setPlaybackParameters(new PlaybackParameters(speed, pitch));
        }
    }

    public void setExactSeek(boolean exact) {
        if (player != null) {
            player.setSeekParameters(exact
                    ? androidx.media3.exoplayer.SeekParameters.EXACT
                    : androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC);
        }
    }

    public void setVolume(float v) {
        if (player != null) player.setVolume(Math.max(0f, Math.min(1f, v)));
    }
}
