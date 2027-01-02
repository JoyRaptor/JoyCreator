package com.fadcam.ui.faditor.layers;

import com.fadcam.ui.faditor.model.PreviewClock;

import com.fadcam.ui.faditor.Studio;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.sprite.FrameTrack;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeGlyph;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Owns ALL rendering, measurement and header-touch hit-testing for the M6 multi-row
 * timeline UI driven by the schema-v8 Track model (PLAN Part 6 + Part 7, row M6).
 *
 * <p><b>Extract-on-touch (PLAN §1.2(E)):</b> {@code EditorTimelineView} (4,881+ lines) must
 * NOT grow with row-rendering feature logic. It delegates here via a handful of thin hook
 * calls (measure/draw/touch) and this class owns everything else: paints, row geometry,
 * collapse/hide/lock/mute icon hit-zones, and the small vertical scroll used to keep the
 * pinned rows above always visible while extra layer/audio rows scroll beneath them.</p>
 *
 * <p><b>What this does NOT do (out of scope for M6):</b> moving/trimming/deleting items on
 * a row (M7); drag-between-layers or creating new tracks (M10); any preview/export effect
 * — hidden/locked/muted only affect how this class renders/hit-tests THIS row (PLAN Part 7
 * M6 scope item 4); wiring those into playback is M-COMP-1 / M-EXPORT-1 (see the TODOs
 * below at each toggle site).</p>
 *
 * <p><b>Plain single-track projects are unaffected:</b> {@link #layout} is a no-op (draws
 * nothing, adds zero height, hit-tests nothing) whenever both {@code layers} and
 * {@code audioTracks} are empty — exactly the case for a project with no extra Track beyond
 * the auto-migrated master (PLAN Part 7 M6 scope item 6; DESIGN §5 "never bury the
 * timeline"). The existing read-only VIZ/CC/overlay rows drawn by
 * {@code EditorTimelineView#drawLayers} are untouched by this class (PLAN §1.2(E) allows
 * leaving them if re-routing is invasive — it is, given their tight coupling to that view's
 * own selection/drag state; see the M6 build report for the full rationale).</p>
 */
public final class LayerRowRenderer {

    // ── Row geometry (dp) ───────────────────────────────────────────
    /**
     * Width of the left gutter on every lane row. Sized to exactly what it holds — caret,
     * gap, mute, gap — after §3b moved mute flush against the caret. It was 92dp back when
     * the gutter also carried a track name, a kind badge and eye/lock glyphs; those all
     * retired to the object drawer and the width never followed them down, so ~58dp of every
     * lane was empty space.
     */
    public static final float HEADER_WIDTH_DP =
            /* caret left inset */ 2.4f + /* caret */ 12f + /* gap */ 4f + /* mute */ 12f
            + /* trailing gap */ 4f;
    private static final float ROW_HEIGHT_EXPANDED_DP = 34f;
    private static final float ROW_HEIGHT_COLLAPSED_DP = 14f;
    /** AV3: expanded AUDIO rows are taller so the two-lane quad-band tape (and the volume
     *  keyframe rubber-band drawn over it) have room. Floating layer rows keep 34dp. */
    private static final float ROW_HEIGHT_AUDIO_EXPANDED_DP = 76f;
    /** Every sound's row opens by itself, so many of them share this much height: from the fourth open one on each is lower,
     *  or the rows would push the film's picture off the screen and their own last ones past its foot. */
    private static final float OPEN_AUDIO_ROWS_SHARE_DP = 3 * ROW_HEIGHT_AUDIO_EXPANDED_DP;
    /** The lowest an open sound row gets: its waveform and name can still be read and a finger still hits it. */
    private static final float ROW_HEIGHT_AUDIO_EXPANDED_MIN_DP = 24f;
    /** Height of an open sound row now; follows how many are open (see {@link #shareAudioRowHeight}). */
    private float openAudioRowDp = ROW_HEIGHT_AUDIO_EXPANDED_DP;
    private static final float ROW_GAP_DP = 3f;
    /** FADE_KNOBS §2.1 top-pad: outboard knobs float ~20dp above the clip's top edge. The study
     *  flagged "the top row has nothing above it to float into" — fix is a reserved pad on the
     *  timeline rather than flipping the knob below for row one (chosen because it keeps the
     *  control identical on every row and keeps 95% of lane above clickable; flipping would put
     *  the knob inside the clip on row one, reintroducing the trim/trash contest there).
     *  28dp = 16dp stem + 10dp knob radius + 2dp breathing, so the first row's knob is fully
     *  reachable without clipping. */
    private static final float TOP_GAP_DP = 28f;
    /** Small breathing gap above the first AUDIO-band row (below master). */
    private static final float AUDIO_BAND_TOP_GAP_DP = 3f;
    // ── Fade knobs (SPEC_20260829_FADE_KNOBS §2.1-§2.4) ───────────────────────
    /** Drawn radius ~10dp (20dp disc) — the study's knob. */
    private static final float FADE_KNOB_R_DP = 10f;
    /** Hit radius 24dp (48dp target) — decoupled from row height, identical on 34dp and 76dp.
     *  Bumped from 22dp: JoyRaptor could not grab a lower-lane knob sitting behind the lane above. */
    private static final float FADE_KNOB_HIT_R_DP = 24f;
    /** How far the knob center sits above the clip's top edge. */
    private static final float FADE_KNOB_TOP_OFFSET_DP = 16f;

    /**
     * How far a fade knob reaches ABOVE its row's top edge. The draw pass widens its clip by this
     * and the hit pass pads its band bound by it — ONE number, so the knob can never be painted
     * where it cannot be pressed.
     */
    private static final float KNOB_OVERHANG_DP = FADE_KNOB_TOP_OFFSET_DP + FADE_KNOB_R_DP + 4f;
    /** Hairline stem width. */
    private static final float FADE_STEM_W_DP = 1.2f;
    private static final float ICON_SIZE_DP = 12f;
    private static final float ICON_GAP_DP = 4f;
    private static final float CARET_SIZE_DP = 6f;
    /** Default cap on the visible height of the scrollable layer/audio-row region (rest scrolls). */
    private static final float DEFAULT_MAX_VISIBLE_ROWS_DP = 140f;
    /** G6 resizable timeline: floor/ceiling for the user-controlled band cap (dp). Floor ≈ one
     * expanded row. The ceiling is intentionally larger than any phone screen since G6.3: the
     * REAL growth bound is dynamic — the grab bar caps the band at the space actually available
     * (PreviewPipController.maxBandDpFor), and past the preview's minimum the preview promotes
     * to a floating PiP so the band can absorb its slot (near-fullscreen timeline). */
    private static final float MIN_VISIBLE_ROWS_DP = 40f;
    private static final float MAX_VISIBLE_ROWS_CAP_DP = 1000f;
    /** Slack over the measured content so the cap never clips the last row by a pixel. */
    private static final float BAND_CAP_SLACK_DP = 8f;
    /** G6: the current layer-band viewport cap (dp), user-resizable via the preview/timeline grab bar. */
    private float maxVisibleRowsDp = DEFAULT_MAX_VISIBLE_ROWS_DP;

    // ── Colors (frosted dark glass — DESIGN §5) ─────────────────────
    // SPEC_U §1 — NEW CHROME TAKES ITS HUE FROM THE APP, NOT FROM ITSELF (JoyRaptor 2026-09-10:
    // "the new elements are not grey but blue-shifted, starting to clash"). The lane
    // backgrounds used to carry a measurable blue cast (0x2C2C35 has its blue channel 12
    // points above red and green; 0x16161B is 12 points; 0x16161B is 10). Against the app's
    // established neutrals that reads as a second palette. Every band tint below is now
    // derived from EditorTimelineView.COLOR_RULER_BG (Studio.PANEL) — the app's pure-neutral
    // gutter grey, which sits directly above these rows — by keeping R == G == B and moving
    // only the single lightness value. The LOCK variants stay red-shifted on purpose: that is
    // a STATE signal, not neutral chrome.
    private static final int COLOR_HEADER_BG      = Studio.alpha(Studio.SUNK, 0x99); // ruler grey, semi-transparent
    private static final int COLOR_HEADER_BG_LOCK = Studio.alpha(Studio.SUNK, 0x99);
    /**
     * EVEN lanes draw NOTHING — the timeline's true-black ground shows through, so a lane
     * costs one fewer fill on a surface that redraws while you scrub. JoyRaptor, 2026-09-17:
     * "alternating pure black to very dark gray". Lane A is now literally the ground.
     */
    private static final int COLOR_ROW_BODY_BG    = Studio.LANE_A;
    // SPEC_N §6 — ALTERNATING LANE BANDING (JoyRaptor 2026-09-08, "yes, but keep it subtle").
    // A second, marginally lighter pair of backgrounds applied to every ODD row. The delta is
    // deliberately ~3% of final lightness once the alpha is composited over the timeline's
    // near-black ground: enough for the eye to follow one lane across a wide scrolling surface,
    // not enough to fight the strongly-coloured lane content (teal IMG, purple text, green audio)
    // or the selection stroke. Band parity is computed from the VISIBLE row order at DRAW time
    // (see the counter in layout()), never cached against a track id or list index, so adding,
    // removing, reordering, collapsing or expanding a row always re-bands the rows below it and
    // the alternation can never show two same-coloured lanes side by side.
    // SPEC_U §1: same deltas as before, hue removed. Body 0x1A -> 0x2E is +20/255 at alpha
    // 0x66 (0.40) => ~3.1% composited lightness; header 0x14 -> 0x20 is +12/255 at alpha 0x99
    // (0.60) => ~2.8%. Both stay inside SPEC_N §6's 3-5% target; only the blue channel moved.
    /**
     * ODD lanes. Re-based 2026-09-17 when the timeline ground went to true black: the old
     * Studio.alpha(Studio.LINE, 0x66) was tuned against a #16161B backing and composites to #1F1F26 there, but to
     * #0D0D10 over black — a 7.2% delta, above SPEC_N §6's 3–5% window. 0x661F1F26 composites
     * to #0D0D10 over black: a 4.3% delta, inside the window, with the faint blue cast that
     * matches the zinc ramp the rest of the studio uses.
     */
    /**
     * The BRIGHTER of the two alternating lanes.
     *
     * <p>JoyRaptor: "currently the alternating lanes are a little too dark, one set can be
     * fully black but the other should be a little brighter as it reads currently as fully
     * black unless I have the phone turned up very bright."
     *
     * <p>He is describing a real perceptual floor, not a preference. The old value composited
     * to about #0B0B0D over black — a 4.3% lift — and a 4% step is below what most OLED
     * panels resolve once the backlight drops to a third. On his desk it was visible; on a
     * phone in a lit room it was not, so the stripe that tells you where one lane ends and
     * the next begins simply was not there.
     *
     * <p>Opaque now rather than 40%-over-black, because a translucent lane composites
     * differently depending on what has already been drawn underneath it — which is how the
     * value drifted in the first place. {@link Studio#LANE_B} is a flat, known result.
     */
    private static final int COLOR_ROW_BODY_BG_ALT = Studio.LANE_B;
    private static final int COLOR_HEADER_BG_ALT   = 0x99202027;
    private static final int COLOR_HEADER_BG_LOCK_ALT = 0x99202027;
    private static final int COLOR_ROW_NAME       = Studio.INK;
    private static final int COLOR_ICON_ON        = Studio.INK;
    private static final int COLOR_ICON_OFF       = Studio.alpha(Studio.INK, 0x66);
    /** Muted lane: dimmed but still clearly PRESENT — it is a state, not a disabled control.
     *  (Nothing draws a disabled mute any more; a lane with no audio has no icon at all.) */
    private static final int COLOR_ICON_MUTED     = Studio.alpha(Studio.DANGER, 0xB3);
    // Per-item hues moved to ObjectPalette (F-COLOR) — one table for the whole editor.
    private static final int COLOR_ITEM_HIDDEN    = Studio.alpha(Studio.LINE, 0x55);   // dimmed/ghosted
    private static final int COLOR_STRIP          = Studio.alpha(Studio.ROOM_AVATAR, 0x99);   // collapsed summary strip
    /** Selection stroke width, item-hit-test PLAN §6: "accent-colored stroke... per the item's color family." */
    /**
     * The selection ring, per the Studio spec: <i>"Selected clip — 1.5dp cyan + 3dp cyan at
     * 28%. A ring and a halo, so it reads on any clip colour."</i>
     */
    private static final float SELECTION_STROKE_DP = 1.5f;
    /** The halo outside the ring. Wider and faint, so the ring has something to sit on. */
    private static final float SELECTION_HALO_DP = 3f;

    /** Reusable path for sprite frame-swap diamonds. */
    private final Path spriteDiamondPath = new Path();
    /** Paint for sprite frame-swap diamonds. */
    private final Paint spriteDiamondPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** C4 §1: consolidated property-keyframe diamonds (drawer accent green). */
    private final Paint kfDiamondPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** §4 white 1px stroke around every glyph so amber/green read on their tapes. */
    private final Paint kfDiamondStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** C4 §3: opacity-only rubber-band envelope + its dark scrim. */
    private final Paint kfEnvLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint kfEnvDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint kfScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean kfEnvPaintsInit;

    // FADE_KNOBS §2.1-2.4: knob + veil + dotted edge + duration label — one general control
    private final Paint fadeKnobFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fadeKnobStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fadeStemPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fadeVeilPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fadeEdgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fadeDurationPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path fadeVeilPath = new Path();
    private final Path fadeVeilClipPath = new Path();
    private final Paint fadeKnobDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    { fadeKnobDotPaint.setStyle(Paint.Style.FILL); }
    /** Dragging fade for duration readout (§2.3). Null = not dragging. */
    @Nullable private String draggingFadeItemId;
    private boolean draggingFadeIsIn;
    private long draggingFadeMs;
    // Retired: B1.V wedge corner effect — replaced by knob+veil. Kept for reference until stable.

    // ── B3/B4 header chrome ─────────────────────────────────────────
    /** Solo ring around the mute glyph — amber, the colour solo reads as in every DAW. */
    private static final int COLOR_SOLO_RING = Studio.CAREFUL;
    private static final int COLOR_METER_TRACK = Studio.alpha(Studio.INK, 0x26);
    private static final int COLOR_METER_FILL = Studio.GO;
    private static final int COLOR_METER_CLIP = Studio.DANGER;
    /** Width of the per-track level gutter bar (B4). */
    private static final float METER_BAR_W_DP = 3f;
    /** Full-scale for the bar's linear display range; past 1.0 the cap turns clip-red. */
    private static final float METER_FULL_SCALE = 1.0f;
    private final Paint meterTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint meterFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint soloRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Bucket tolerance for consolidating property key times into ONE row diamond — matches
     *  the drawer's on-key tolerance so an X and a Y key from the same gesture read as one. */
    static final long KF_CONSOLIDATE_TOLERANCE_MS = RowKeys.TOGETHER_MS;

    // ── B3 solo + B4 meters: session state the HOST drives, the renderer only READS ────
    /**
     * Solo is keyed by TRACK ID, never by {@code Track} reference: rows are rebuilt-from-flat
     * views on every sync (the same reason {@code onTrackHeaderAction} persists through
     * TrackFlags), so a reference-keyed set would silently forget on the next rebuild and the
     * ring would blink off — the G18 trap in miniature. Session-scoped by design: solos do not
     * survive a project reload (standard DAW behaviour).
     */
    private static final java.util.Set<String> SOLOED_TRACK_IDS = new java.util.HashSet<>();
    /**
     * Each carrier lane's muted state as it was when the FIRST solo of the current solo
     * session engaged, so clearing the last solo restores what the user actually had instead
     * of blanket-unmuting. Written by the track-header menu ({@code toggleTrackSolo}), read
     * back when the set empties.
     */
    private static final java.util.Map<String, Boolean> PRE_SOLO_MUTED = new java.util.HashMap<>();

    /**
     * Master-spine clip audio-mute states from before the current solo session.
     *
     * <p>Twin of {@link #PRE_SOLO_MUTED}, kept separate because the master spine's audio is a
     * per-CLIP flag rather than a track mute. Solo silences it too: JoyRaptor soloed an audio lane,
     * still heard the video, and ruled that solo means hear ONLY this.</p>
     */
    private static final java.util.Map<String, Boolean> PRE_SOLO_CLIP_MUTED = new java.util.HashMap<>();

    /** Live map — see {@link #PRE_SOLO_CLIP_MUTED}. Cleared when the last solo clears. */
    public static java.util.Map<String, Boolean> preSoloClipMuted() {
        return PRE_SOLO_CLIP_MUTED;
    }

    /** True while this row's lane is soloed — draws the ring around the mute glyph. */
    public static boolean isSoloed(@NonNull Track t) {
        return SOLOED_TRACK_IDS.contains(t.getId());
    }

    /** Snapshot of the current solo selection (ids). The menu owns all mutation. */
    @NonNull
    public static java.util.Set<String> soloedIdsSnapshot() {
        return new java.util.HashSet<>(SOLOED_TRACK_IDS);
    }

    /** The pre-solo muted map (id → was muted). Menu-owned mutation, renderer-held memory. */
    @NonNull
    public static java.util.Map<String, Boolean> preSoloMuted() {
        return PRE_SOLO_MUTED;
    }

    /** Replace the whole solo selection (menu + its undo steps are the only callers). */
    public static void setSoloedIds(@NonNull java.util.Collection<String> ids) {
        SOLOED_TRACK_IDS.clear();
        SOLOED_TRACK_IDS.addAll(ids);
    }

    /**
     * Whether this lane can be heard RIGHT NOW: not muted, AND not excluded by someone
     * else's solo. Preview and export both already consult {@code Track.isMuted()} (via
     * {@code LayerPreviewController.isAudioClipTrackMuted}), so solo is implemented as
     * DERIVED muting over that existing machinery — no engine change, real silence.
     */
    public static boolean isTrackAudible(@NonNull Track t) {
        if (t.isMuted()) return false;
        return SOLOED_TRACK_IDS.isEmpty() || SOLOED_TRACK_IDS.contains(t.getId());
    }

    /**
     * B4: the host pushes the absolute playhead here once per tick
     * ({@code FaditorEditorActivity.updateCurrentTimeDisplay}) because the playhead lives in
     * the host and {@code EditorTimelineView} owns this renderer privately — a static channel
     * is the only way to feed it without widening that view's surface. Read by the gutter
     * level bars during every draw pass; {@link Long#MIN_VALUE} means "no tick yet", which
     * keeps every bar at its resting baseline.
     */
    private static volatile long hostPlayheadMs = Long.MIN_VALUE;

    public static void reportHostPlayheadMs(long absoluteMs) {
        hostPlayheadMs = absoluteMs;
    }

    /**
     * Program level of ONE lane at the given playhead: the sum of every contributing clip's
     * FINAL audible gain (B1.Q — envelope × volumeLevel) at the moment, gated by clip mute
     * and {@link #isTrackAudible}. This is the intended loudness the mix maths produce, not a
     * post-DSP measurement — no engine tap exists yet (Visualizer-based true metering is the
     * noted upgrade path). Unscaled linear units, 0..~2.
     */
    public static float trackLevelAt(@NonNull Track t, long playheadAbsMs) {
        return trackLevelAt(t, playheadAbsMs, false);
    }

    /**
     * @param signal true to multiply each clip's gain by its actual PEAK AMPLITUDE at that moment
     *               — what the export will write — rather than reporting gain alone. Clips with no
     *               extracted waveform fall back to gain, so a meter never reads silent merely
     *               because analysis has not caught up.
     */
    public static float trackLevelAt(@NonNull Track t, long playheadAbsMs, boolean signal) {
        if (playheadAbsMs == Long.MIN_VALUE || !isTrackAudible(t)) return 0f;
        float sum = 0f;
        for (TimedItem item : t.getItems()) {
            com.fadcam.ui.faditor.model.AudioClip ac = item.getAudioClip();
            if (ac != null) {
                float g = clipContribution(ac, item.getTimelineStartMs(), playheadAbsMs);
                if (signal && g > 0f) {
                    float amp = ac.amplitudeAt(playheadAbsMs - item.getTimelineStartMs());
                    if (amp >= 0f) g *= amp;
                }
                sum += g;
                continue;
            }
            com.fadcam.ui.faditor.model.Clip c = item.getClip();
            if (c != null && c.isOverlayClip() && c.isOverlayAudioEnabled()) {
                long start = item.getTimelineStartMs();
                sum += clipContribution(c, start, playheadAbsMs);
            }
        }
        return sum;
    }

    private static float clipContribution(@NonNull com.fadcam.ui.faditor.model.AudioParams p,
                                          long startMs, long playheadAbsMs) {
        if (p.isMuted()) return 0f;
        long local = playheadAbsMs - startMs;
        if (local < 0 || local > p.getTrimmedDurationMs()) return 0f;
        float g = p.gainAtClipMs(local);
        return g > 0f ? g : 0f;
    }

    /** Which header icon zone a touch landed on. */
    public enum HitZone { CARET, HIDE, LOCK, MUTE, NONE }

    /** Result of a header hit-test: which track + which zone. */
    public static final class HeaderHit {
        @NonNull public final Track track;
        @NonNull public final HitZone zone;
        HeaderHit(@NonNull Track track, @NonNull HitZone zone) {
            this.track = track; this.zone = zone;
        }
    }

    /** Which part of an item block a touch landed on (M7). DELETE = the trash roundel
     *  drawn on the SELECTED item (redesign: delete moved off long-press, which is now
     *  pick-up-for-move — see PLAN_LAYER_GESTURE_CONTRACT "DELETE relocates").
     *  FADE_IN/FADE_OUT are SPEC_AUDIO_UX_V1 §4 top-corner triangles for audio fades;
     *  they are inset 16dp from the trim edge so they never overlap, and trim wins. */
    public enum ItemZone { BODY, LEFT_HANDLE, RIGHT_HANDLE, DELETE, FADE_IN, FADE_OUT }

    /** Result of a row-BODY item hit-test (M7): which track + item + zone. */
    public static final class ItemHit {
        @NonNull public final Track track;
        @NonNull public final TimedItem item;
        @NonNull public final ItemZone zone;
        public ItemHit(@NonNull Track track, @NonNull TimedItem item, @NonNull ItemZone zone) {
            this.track = track; this.item = item; this.zone = zone;
        }
    }

    private final float density;
    private final Paint headerBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rowBodyBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint namePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint itemPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint itemLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stripPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Selection stroke around a selected item's body (Stage 2; PLAN §6). */
    private final Paint itemSelectionPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path caretPath = new Path();
    private final Path mutePath = new Path();
    /** Material Symbols ligature paint for the lane mute glyph; null → hand-drawn fallback. */
    @Nullable
    private Paint iconFontPaint;

    /** Rows laid out on the last {@link #layout} call, top-to-bottom, for draw/hit-test. */
    private final List<RowLayout> rows = new ArrayList<>();

    // ── B2: JoyRaptor's cross-fade pill (SPEC_AUDIO_UX_V1 §5) ──────────────────────────────
    /** DRAWN height. The hit box is inflated separately — see §5.2 and hitTestCrossfade. */
    private static final float XFADE_PILL_H_DP = 14f;
    /** How far the shading reaches into a lane's tape on each side of the seam. */
    private static final float XFADE_SHADE_ALPHA = 0.55f;
    private final List<com.fadcam.ui.faditor.model.AudioCrossfade> audioCrossfades =
            new ArrayList<>();
    @Nullable private String selectedCrossfadeId;
    private final Paint xfadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint xfadeShadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path xfadeArrowPath = new Path();

    /** Replace the cross-fades this renderer draws. The list is copied, not aliased. */
    public void setAudioCrossfades(
            @Nullable List<com.fadcam.ui.faditor.model.AudioCrossfade> xs) {
        audioCrossfades.clear();
        if (xs != null) audioCrossfades.addAll(xs);
    }

    public void setSelectedCrossfadeId(@Nullable String id) { this.selectedCrossfadeId = id; }
    @Nullable public String getSelectedCrossfadeId() { return selectedCrossfadeId; }


    /** Vertical scroll offset (px) within the capped-height row region. */
    private float scrollOffsetPx = 0f;
    private float contentHeightPx = 0f;
    private float viewportHeightPx = 0f;
    /** Horizontal scroll + view width captured at the last {@link #layout} call — the
     *  visible viewport in content-x, needed to pin the delete badge on-screen for
     *  items whose right end runs past the screen edge (user feedback 2026-07-03). */
    private float lastHScrollOffsetPx = 0f;

    /**
     * Right edge, in content-x, of the artwork this item just drew at its head — an image
     * thumbnail or a sprite's first cell. {@link Float#NaN} when the item drew none.
     *
     * <p>JoyRaptor, 2026-09-18: <i>"In the timeline the IMG text covers an image. It should
     * be to the right of the image. Sprite should be to the right of the first Sprite image
     * on the tape."</i> Both the thumbnail and the label pin themselves to the left viewport
     * edge as an item scrolls past, which is what put them in the same place; the label now
     * pins to the far side of the art instead.
     *
     * <p>Set during {@link #drawItemPreviews}, which runs before the label, and reset per
     * item so one clip's art can never push the next clip's label.
     */
    private float lastArtRightPx = Float.NaN;
    private float lastWidthPx = 0f;
    /** Screen-y of the FLOATING band's top edge at the last {@link #layout} (band-1 anchor). */
    private float lastTopPx = 0f;
    /** Screen-y of the AUDIO band's top edge at the last {@link #layout} (band-2 anchor). */
    private float lastAudioTopPx = 0f;
    /** Height (px) of the AUDIO band laid out by the last {@link #layout} (0 = no audio). */
    private float audioBandHeightPx = 0f;

    /** SPEC_PIP_AUDIO slice D: height of an OPEN lane audio drawer. */
    private static final float LANE_AUDIO_DRAWER_DP = 34f;

    /** Lane ids whose audio drawer is open. Empty = the feature is entirely inert. */
    @NonNull
    private final java.util.Set<String> audioDrawerOpenTrackIds = new java.util.HashSet<>();

    /** Replace the set of lanes showing an audio drawer (see {@link #laneAudioDrawerPx}). */
    public void setAudioDrawerOpenTrackIds(@Nullable java.util.Set<String> ids) {
        audioDrawerOpenTrackIds.clear();
        if (ids != null) audioDrawerOpenTrackIds.addAll(ids);
    }

    /** Source of a PiP clip's shaped quad-band tape, or null while extracting. */
    public interface LaneTapeProvider {
        @Nullable
        com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache.Shaped get(
                @NonNull com.fadcam.ui.faditor.model.Clip clip);

        /** Where its bar lies and how much of it is in sight, as {@link TapeProvider#look}. */
        default void look(@NonNull com.fadcam.ui.faditor.model.Clip clip, float left, float right, float visLeft, float visRight) {}
    }

    @Nullable
    private LaneTapeProvider laneTapeProvider;

    public void setLaneTapeProvider(@Nullable LaneTapeProvider provider) {
        this.laneTapeProvider = provider;
    }

    /** Viewport-left in content-x at the last layout (for panel-relative gestures). */
    public float getLastHScrollOffsetPx() { return lastHScrollOffsetPx; }
    /** Timeline-panel width at the last layout (for panel-relative gestures). */
    public float getLastWidthPx() { return lastWidthPx; }

    private static final class RowLayout {
        final Track track;
        /** True if this row came from the {@code layers} (floating) list, false if {@code audioTracks} (M10). */
        final boolean floatingBand;
        final RectF headerRect = new RectF();
        final RectF bodyRect = new RectF();
        /** SPEC_PIP_AUDIO slice D: the open audio shelf at the row's bottom; EMPTY when closed. */
        final RectF drawerRect = new RectF();

        /**
         * Bottom of the ITEM area — the row's bottom, minus an open audio drawer. Every item
         * extent and hit-test goes through this, so a closed drawer is a no-op by construction.
         */
        float itemsBottom() {
            return drawerRect.isEmpty() ? bodyRect.bottom : drawerRect.top;
        }
        final RectF caretRect = new RectF();
        final RectF muteRect = new RectF();
        /** Touch box for {@link #muteRect} — bigger than the glyph, see layoutHeaderIcons. */
        final RectF muteHitRect = new RectF();
        RowLayout(Track t, boolean floatingBand) { track = t; this.floatingBand = floatingBand; }
    }

    /**
     * The ONE cross-row / new-layer affordance color (dragux_v3 slice-3 #2, user
     * hand-test 2026-07-04: the old white ring "should be the established PURPLE
     * cross-row affordance"). Drives the cross-row drag-target highlight ring, the
     * gap insertion line, and the cross-band insertion line — every "landing on
     * another row / linkage context" cue reads as one purple family. Same-row
     * moves read neutral WHITE ({@link #COLOR_SAME_ROW_OUTLINE}); snap-home stays
     * gray (home ghost).
     */
    private static final int COLOR_DROP_TARGET_RING = Studio.ROOM_AVATAR_DEEP;
    private final Paint dropTargetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /**
     * Same-row (time-only) move outline (dragux_v3 slice-3 #2 audit, C8): NEUTRAL WHITE,
     * item-color-INDEPENDENT. The old item-color-blended-toward-white read purple for
     * TEXT/STICKER items (base Studio.ROOM_AVATAR_DEEP blended 22% toward white ≈ Studio.GUIDE) — nearly
     * identical to {@link #COLOR_DROP_TARGET_RING} cross-row purple, so same-row and
     * cross-row shared a color for those types (the ambiguity the audit bans). White is
     * the one unambiguous same-row cue for EVERY item kind; purple = cross-row family only.
     */
    private static final int COLOR_SAME_ROW_OUTLINE = Studio.INK;

    // ── Slice 2 (dragux_v3, BINDING 2026-07-04, built 2026-07-17): the GAP is the
    // new-layer target. While an item is picked up, every gap between adjacent
    // floating rows PLUS above the topmost PLUS below the bottommost is an
    // insertion target; hovering one draws ONE accent line in that gap and
    // releasing creates the track AT that index. This replaces the three bolted-on
    // affordances (pinned bottom zone, cross-band arm text, nothing-between-rows).
    /** Armed gap index: 0..floatingRowCount (i = above row i; count = below last). -1 = none. */
    private int hoverGapIndex = -1;
    /** Entry half-height (px basis dp) of a gap hit-zone; the CURRENTLY-armed gap uses
     *  2x on the way out (sticky hover, spec-correction C5 — no flicker at boundaries).
     *  Layer-polish #5 (user: "shrink the gap target"): was 8dp, which — since the gap is
     *  hit-tested BEFORE the row and rows are only 34dp — made ~half of each row a
     *  create-a-new-lane target, so aiming at a neighbouring lane often made a lane instead.
     *  5dp leaves the centre ~24dp of a row as a solid row-target while the 2x sticky exit
     *  still makes a gap easy to hold once entered. Retunable feel constant. */
    private static final float GAP_HIT_HALF_DP = 5f;
    /** Floating-row count at the last {@link #layout} — gap indices are only valid against it. */
    private int floatingRowCountAtLayout = 0;

    public void setHoverGapIndex(int gapIndex) { setHoverGapIndex(gapIndex, false); }

    /** As above, saying which band the gap belongs to so the line is drawn in the right one. */
    public void setHoverGapIndex(int gapIndex, boolean audioBand) {
        this.hoverGapIndex = gapIndex;
        this.hoverGapIsAudio = audioBand;
    }

    /** True when {@link #hoverGapIndex} indexes the AUDIO band's gaps rather than the floating band's. */
    private boolean hoverGapIsAudio;

    /** G9c: ids of every link-group member — drives the chain badge on item blocks. */
    private final java.util.Set<String> linkedItemIds = new java.util.HashSet<>();
    private final Paint linkBadgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    { linkBadgePaint.setStyle(Paint.Style.STROKE); }

    public void setLinkedItemIds(@NonNull java.util.Set<String> ids) {
        linkedItemIds.clear();
        linkedItemIds.addAll(ids);
        linkBadgePaint.setStrokeWidth(1.4f * density);
    }

    /**
     * SPEC W §3 — content index of the floating-band row holding {@code trackId},
     * or -1 when it is not laid out as a floating row. Lets a full-span-blocked
     * drop create its new lane BESIDE the hovered row (gap index {@code +1}) rather
     * than appending at the bottom. Same index space as {@link #gapIndexAt}.
     */
    public int floatingRowIndexOf(@NonNull String trackId) {
        int n = Math.min(floatingRowCountAtLayout, rows.size());
        for (int i = 0; i < n; i++) {
            if (rows.get(i).track.getId().equals(trackId)) return i;
        }
        return -1;
    }

    /**
     * STU-8t: where the quiet "last touched" bar goes for a floating lane, as it was laid out on the last
     * {@link #layout} call: the lane's left edge, in the same space the view draws in (content-x, screen-y), cut to
     * the part of the lane that is on screen. Reads geometry only. False when the lane is not a floating row or is
     * scrolled out of sight.
     */
    public boolean laneEdgeBar(@NonNull String trackId, float topPx, float widthPx, @NonNull RectF out) {
        int i = floatingRowIndexOf(trackId);
        if (i < 0) return false;
        RowLayout row = rows.get(i);
        float shift = topPx - scrollOffsetPx;
        float top = Math.max(row.headerRect.top + shift, topPx);
        float bottom = Math.min(row.headerRect.bottom + shift, topPx + viewportHeightPx);
        if (bottom <= top) return false;
        out.set(row.headerRect.left, top, row.headerRect.left + widthPx, bottom);
        return true;
    }

    /**
     * Gap hit-test in screen-y (floating band only). {@code currentGap} is the
     * already-armed index (or -1) — it gets a 2x exit zone so the armed line is
     * sticky. Returns the armed gap index, or -1.
     */    public int gapIndexAt(float y, float topPx, int currentGap) {
        int n = floatingRowCountAtLayout;
        if (n <= 0) return -1;
        float localY = y - topPx + scrollOffsetPx;
        // Outside the band viewport entirely → no gap (master/audio areas keep
        // their own affordances; C5 scope: floating band first).
        if (localY < -GAP_HIT_HALF_DP * density
                || localY > contentHeightPx + GAP_HIT_HALF_DP * density) {
            return -1;
        }
        float enter = GAP_HIT_HALF_DP * density;
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i <= n; i++) {
            float d = Math.abs(localY - gapBoundaryY(i));
            float half = (i == currentGap) ? enter * 2f : enter;
            if (d <= half && d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * The same gap hit-test, for the AUDIO band.
     *
     * <p>JoyRaptor, 2026-09-13: <i>"I could not pull down to have an audio track go into a new
     * lane, so I had to actually pull it UP above the spine into the other objects' lanes and then
     * I moved it to a lower new audio lane. Very weird, and I wouldn't expect anyone else to
     * figure that out."</i>
     *
     * <p>He had found the only route there was. {@link #gapIndexAt} measures in the FLOATING
     * band's content space and walks only the floating rows, and the gesture controller asked for
     * a gap only when the drag STARTED in that band — "floating band first", scoped and never
     * followed up. So an audio clip could never target a gap, while a clip lifted into the
     * floating band and brought back down could, because by then the drag's origin band was the
     * floating one. The affordance existed; it was keyed to the wrong thing.
     *
     * <p>The audio band has its own origin ({@code lastAudioTopPx}) and never scrolls, so it needs
     * its own measurement rather than a parameter on the floating one — folding the two would put
     * a scroll offset into a band that has none.
     *
     * @return a gap index in the AUDIO band's own 0..n space, or -1
     */
    public int audioGapIndexAt(float y, float topPx, int currentGap) {
        int n = rows.size() - floatingRowCountAtLayout;
        if (n <= 0) return -1;
        float localY = y - lastAudioTopPx;
        float enter = GAP_HIT_HALF_DP * density;
        if (localY < -enter || localY > audioBandHeightPx + enter) return -1;
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int i = 0; i <= n; i++) {
            float d = Math.abs(localY - audioGapBoundaryY(i));
            float half = (i == currentGap) ? enter * 2f : enter;
            if (d <= half && d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    /** Audio-band-space y of audio gap boundary {@code gapIndex}. */
    private float audioGapBoundaryY(int gapIndex) {
        int n = rows.size() - floatingRowCountAtLayout;
        if (n <= 0) return 0f;
        float halfGap = (ROW_GAP_DP * density) / 2f;
        if (gapIndex <= 0) {
            return rows.get(floatingRowCountAtLayout).bodyRect.top - halfGap;
        }
        if (gapIndex >= n) {
            return rows.get(rows.size() - 1).bodyRect.bottom + halfGap;
        }
        return (rows.get(floatingRowCountAtLayout + gapIndex - 1).bodyRect.bottom
                + rows.get(floatingRowCountAtLayout + gapIndex).bodyRect.top) / 2f;
    }

    /** Content-space y of gap boundary {@code gapIndex} (see {@link #hoverGapIndex} doc). */
    private float gapBoundaryY(int gapIndex) {
        float halfGap = (ROW_GAP_DP * density) / 2f;
        if (gapIndex <= 0) return rows.get(0).bodyRect.top - halfGap;
        if (gapIndex >= floatingRowCountAtLayout) {
            return rows.get(floatingRowCountAtLayout - 1).bodyRect.bottom + halfGap;
        }
        return (rows.get(gapIndex - 1).bodyRect.bottom + rows.get(gapIndex).bodyRect.top) / 2f;
    }

    /** The audio band's insertion line — same accent, measured in the audio band's own space. */
    private void drawAudioGapInsertionLine(@NonNull Canvas canvas, float hScrollOffsetPx,
                                           float widthPx) {
        int n = rows.size() - floatingRowCountAtLayout;
        if (n <= 0 || hoverGapIndex < 0 || hoverGapIndex > n) return;
        // The caller has already translated to the audio band's origin.
        float lineY = audioGapBoundaryY(hoverGapIndex);
        float left = hScrollOffsetPx + HEADER_WIDTH_DP * density;
        float right = hScrollOffsetPx + widthPx;
        stripPaint.setColor(COLOR_DROP_TARGET_RING);
        float half = 1.25f * density;
        canvas.drawRoundRect(left, lineY - half, right - 4f * density, lineY + half,
                half, half, stripPaint);
    }

    /** The Slice 2 insertion line: one accent line in the armed gap, no text. */
    private void drawGapInsertionLine(@NonNull Canvas canvas, float hScrollOffsetPx, float widthPx) {
        int n = floatingRowCountAtLayout;
        if (n <= 0 || hoverGapIndex < 0 || hoverGapIndex > n) return;
        float lineY = gapBoundaryY(hoverGapIndex);
        float left = hScrollOffsetPx + HEADER_WIDTH_DP * density;
        float right = hScrollOffsetPx + widthPx;
        stripPaint.setColor(COLOR_DROP_TARGET_RING);
        float half = 1.25f * density;
        canvas.drawRoundRect(left, lineY - half, right - 4f * density, lineY + half,
                half, half, stripPaint);
    }

    /**
     * @param iconFont the app's Material Symbols ligature font, or null to fall back to the
     *                 hand-drawn glyph primitives. Passed in rather than loaded here so this
     *                 renderer keeps needing no Context (§3b).
     */
    public LayerRowRenderer(float density, @Nullable Typeface iconFont) {
        this.density = density;
        if (iconFont != null) {
            iconFontPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            iconFontPaint.setTypeface(iconFont);
            iconFontPaint.setTextAlign(Paint.Align.CENTER);
        }
        // The opening slot: light purple dashed = "creates a new layer", the meaning already
        // shipped for the gap-drop insertion line. Same colour, same promise, no new vocabulary.
        pendingLaneSlotPaint.setStyle(Paint.Style.STROKE);
        pendingLaneSlotPaint.setColor(Studio.INK_DIM);
        pendingLaneSlotPaint.setStrokeWidth(2f * density);
        pendingLaneSlotPaint.setPathEffect(new android.graphics.DashPathEffect(
                new float[]{8f * density, 6f * density}, 0f));
        headerBgPaint.setStyle(Paint.Style.FILL);
        rowBodyBgPaint.setStyle(Paint.Style.FILL);
        namePaint.setColor(COLOR_ROW_NAME);
        namePaint.setTextSize(10f * density);
        namePaint.setTypeface(Typeface.DEFAULT_BOLD);
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeWidth(1.6f * density);
        itemPaint.setStyle(Paint.Style.FILL);
        itemLabelPaint.setTextSize(9f * density);
        itemLabelPaint.setColor(Studio.INK);
        stripPaint.setStyle(Paint.Style.FILL);
        itemSelectionPaint.setStyle(Paint.Style.STROKE);
        itemSelectionPaint.setStrokeWidth(SELECTION_STROKE_DP * density);
        dropTargetPaint.setStyle(Paint.Style.STROKE);
        dropTargetPaint.setStrokeWidth(2f * density);
        dropTargetPaint.setColor(COLOR_DROP_TARGET_RING);
        // Fade knob + veil paints (SPEC_20260829_FADE_KNOBS §2.1-2.4) — one routine, shared audio+image+caption
        fadeKnobFillPaint.setStyle(Paint.Style.FILL);
        fadeKnobFillPaint.setColor(Studio.RAISED);
        fadeKnobStrokePaint.setStyle(Paint.Style.STROKE);
        fadeKnobStrokePaint.setStrokeWidth(2f * density);
        fadeStemPaint.setStyle(Paint.Style.STROKE);
        fadeStemPaint.setStrokeWidth(FADE_STEM_W_DP * density);
        fadeVeilPaint.setStyle(Paint.Style.FILL);
        fadeEdgePaint.setStyle(Paint.Style.STROKE);
        fadeEdgePaint.setStrokeWidth(1.2f * density);
        fadeEdgePaint.setPathEffect(new android.graphics.DashPathEffect(new float[]{3f * density, 3f * density}, 0f));
        fadeDurationPaint.setTextSize(9f * density);
        fadeDurationPaint.setTypeface(Typeface.DEFAULT_BOLD);
        fadeDurationPaint.setColor(Studio.INK);
        fadeDurationPaint.setTextAlign(Paint.Align.CENTER);
        fadeDurationPaint.setShadowLayer(3f * density, 0f, 1f * density, Studio.alpha(Studio.GROUND, 0xCC));
    }

    /** True when there is nothing to draw (plain single-track project — PLAN scope item 6). */
    public boolean isEmpty(@NonNull List<Track> layers, @NonNull List<Track> audioTracks) {
        return layers.isEmpty() && audioTracks.isEmpty();
    }

    /**
     * Extra height (px) of the FLOATING band (visual rows ABOVE master). Audio-track rows
     * moved to their own band BELOW master (audio consolidation, 2026-07-07) and are measured
     * by {@link #measureAudioBandHeightPx} — they no longer contribute here. Zero for a plain
     * project. Called from {@code EditorTimelineView#onMeasure}.
     */
    public float measureExtraHeightPx(@NonNull List<Track> layers) {
        if (layers.isEmpty()) return 0f;
        // SPEC_N §2 — DEAD GREY SPACE ABOVE THE SPINE. This used to be
        //     TOP_GAP_DP * density + Math.min(total, cap)
        // while layout() draws a viewport of
        //     Math.min(TOP_GAP_DP * density + total, cap).
        // The two agree while the rows fit under the cap, but the moment the band is
        // scroll-capped (a project with more lanes than the band cap — JoyRaptor's Note 20)
        // the MEASURE reserved a whole TOP_GAP_DP (28dp, almost a full 34dp lane) more
        // than the band ever draws. That surplus lands between the last visible row and
        // masterTopPx, i.e. as empty grey immediately above the spine. Mirroring layout()
        // exactly is the fix; when the rows fit, this is arithmetically identical to before.
        // SPEC_U §4 keeps that mirror intact: BOTH sides now read the same two numbers
        // (measureLayerContentPx and effectiveViewportCapPx), so a grant can never make the
        // measure pass and the layout pass disagree again.
        return Math.min(measureLayerContentPx(layers), effectiveViewportCapPx());
    }

    /**
     * SPEC_U §4 — the floating band's UNCAPPED demand (px): the height at which every one of
     * its rows would be visible at once. This is the "what does this region WANT" input to
     * the god view's band budget; {@link #measureExtraHeightPx} is the same number after the
     * grant has been applied, and {@code layout()} draws exactly that.
     */
    public float measureLayerContentPx(@NonNull List<Track> layers) {
        if (layers.isEmpty()) return 0f;
        float rowGap = ROW_GAP_DP * density;
        float total = 0f;
        for (Track t : layers) total += rowHeightPx(t) + rowGap;
        // The opening gap is real height: leaving it out clips the bottom row while the lane
        // animates in, so the rows appear to slide UNDER the master track instead of apart.
        if (pendingLaneGapPx > 0.5f) total += pendingLaneGapPx + rowGap;
        return TOP_GAP_DP * density + total;
    }

    /** SPEC_U §4 — the AUDIO band's UNCAPPED demand (px), same idea as
     *  {@link #measureLayerContentPx}. */
    public float measureAudioContentPx(@NonNull List<Track> audioTracks) {
        if (audioTracks.isEmpty()) return 0f;
        shareAudioRowHeight(audioTracks);
        float rowGap = ROW_GAP_DP * density;
        float total = AUDIO_BAND_TOP_GAP_DP * density;
        for (Track t : audioTracks) total += rowHeightPx(t) + rowGap;
        return total;
    }

    /**
     * SPEC_U §4 — the height (px) the AUDIO band has GIVEN UP by being collapsed: what it
     * would want with every row expanded, minus what it wants now.
     *
     * <p>This is the number that makes "give the freed space to the lanes" computable without
     * remembering anything. The alternative — noticing that the view got shorter — needs a
     * memory of how tall it used to be, and a layout with memory drifts. Asking the rows
     * directly is stateless: collapse two audio rows and this is exactly the two rows' worth
     * of height that the layer band above is now allowed to take.</p>
     */
    public float audioCollapseSlackPx(@NonNull List<Track> audioTracks) {
        int folded = 0;
        for (Track t : audioTracks) if (t.isCollapsed()) folded++;
        if (folded == 0) return 0f;
        int all = audioTracks.size(), open = all - folded;
        float now = open * openAudioRowDpFor(open) + folded * ROW_HEIGHT_COLLAPSED_DP;
        return Math.max(0f, all * openAudioRowDpFor(all) - now) * density;
    }

    private static float openAudioRowDpFor(int open) {
        return Math.max(ROW_HEIGHT_AUDIO_EXPANDED_MIN_DP,
                Math.min(ROW_HEIGHT_AUDIO_EXPANDED_DP, OPEN_AUDIO_ROWS_SHARE_DP / Math.max(1, open)));
    }

    /** Asked of the rows themselves by the measure pass and the draw pass alike, so the two cannot disagree. */
    private void shareAudioRowHeight(@NonNull List<Track> audioTracks) {
        int open = 0;
        for (Track t : audioTracks) if (!t.isCollapsed()) open++;
        openAudioRowDp = openAudioRowDpFor(open);
    }

    /** SPEC_U §4 — one usable row's worth of a band, the floor below which a region with
     *  content may never be squeezed. Deliberately the COLLAPSED row height plus the gap:
     *  it is the smallest thing that is still a readable, grabbable lane. */
    public float minBandHeightPx(boolean floating) {
        float row = ROW_HEIGHT_COLLAPSED_DP * density + ROW_GAP_DP * density;
        return floating ? row + TOP_GAP_DP * density : row + AUDIO_BAND_TOP_GAP_DP * density;
    }

    // ── Audio-band clipping fix (2026-07-08) ──────────────────────────────────────
    // When the view's measured height is clamped below its desired height (the parent
    // can't grant everything: many floating rows + master + the audio band), the ONLY
    // flexible, internally-scrolling band — the FLOATING band — absorbs the deficit,
    // so the fixed-height master + audio bands below it stay fully on-screen instead
    // of the bottom band silently clipping (found in the audio-consolidation smoke).
    /** Extra squeeze (px) on the floating band's viewport cap. Set by onMeasure. */
    private float viewportSqueezePx = 0f;

    /** Set by {@code EditorTimelineView#onMeasure}: the height deficit the floating band
     *  must absorb this pass (0 = the view got everything it asked for). */
    public void setViewportSqueezePx(float px) {
        this.viewportSqueezePx = Math.max(0f, px);
    }

    /** The floating band's viewport cap after absorbing any measure deficit — never
     *  below one collapsed band (40dp, the video-dominant G6.2 detent) so the band
     *  stays visible and scrollable. */
    private float effectiveViewportCapPx() {
        // SPEC_U §4: when the god view has budgeted the bands for this pass, ITS number wins.
        // The grant already accounts for the grab-bar cap, the space the spine and the audio
        // band actually need, and any deficit the parent imposed — so consulting the raw cap
        // or the squeeze here as well would double-count them.
        if (layerGrantPx > 0f) return layerGrantPx;
        return Math.max(40f * density, maxVisibleRowsDp * density - viewportSqueezePx);
    }

    // ── SPEC_U §4 — adaptive band budget ────────────────────────────────────────
    /** Height (px) this pass grants the FLOATING band; 0 = no budget set, use the old cap. */
    private float layerGrantPx = 0f;
    /** Height (px) this pass grants the AUDIO band; 0 = ungranted, the band takes its want. */
    private float audioGrantPx = 0f;

    /**
     * SPEC_U §4 — the god view's per-measure budget for the two flexible bands. Called from
     * {@code EditorTimelineView#onMeasure} BEFORE it reserves either band's height, so the
     * measure pass and the draw pass are reading one set of numbers. Pass 0/0 to fall back to
     * the pre-SPEC_U cap behaviour.
     */
    public void setBandGrantsPx(float layerPx, float audioPx) {
        this.layerGrantPx = Math.max(0f, layerPx);
        this.audioGrantPx = Math.max(0f, audioPx);
    }

    /**
     * Height (px) of the AUDIO band (headered audio rows BELOW master). Unlike the floating
     * band it is NOT viewport-capped and never scrolls — audio projects have a handful of
     * lanes and the old legacy audio band grew the view the same way. Zero when no audio.
     */
    public float measureAudioBandHeightPx(@NonNull List<Track> audioTracks) {
        float want = measureAudioContentPx(audioTracks);
        // SPEC_U §4: the audio band is the band that CANNOT scroll, so it is the last one to
        // be squeezed — the god view only ever grants it less than its want when there is
        // genuinely no room, and never below one row.
        return audioGrantPx > 0f ? Math.min(want, audioGrantPx) : want;
    }

    /**
     * Height of a normal expanded lane row. The CARRY animation needs it so a clip lifted off the
     * (taller) master track can shrink to lane height WHILE being dragged, instead of snapping to
     * a new shape the instant the finger lifts.
     */
    public float expandedRowHeightPx() { return ROW_HEIGHT_EXPANDED_DP * density; }

    private float rowHeightPx(@NonNull Track t) {
        if (t.isCollapsed()) return ROW_HEIGHT_COLLAPSED_DP * density;
        if (t.getKind() == TrackKind.AUDIO) return openAudioRowDp * density;
        return ROW_HEIGHT_EXPANDED_DP * density + laneAudioDrawerPx(t);
    }

    /**
     * SPEC_PIP_AUDIO slice D: extra height for this lane's open audio drawer — the shelf that
     * shows an opted-in PiP's waveform under its own body, so the picture tape and the audio
     * can be read together (the lane-row sibling of the master clip-audio drawer in
     * {@code EditorTimelineView}).
     *
     * <p>0 unless the lane's drawer is explicitly OPEN, which makes every existing row
     * pixel-identical: the layout, the item extents and the hit-test all key off this one
     * number, so a closed drawer cannot perturb anything.</p>
     */
    private float laneAudioDrawerPx(@NonNull Track t) {
        if (audioDrawerOpenTrackIds.isEmpty()) return 0f;
        if (t.isCollapsed() || t.getKind() == TrackKind.AUDIO) return 0f;
        return audioDrawerOpenTrackIds.contains(t.getId()) ? LANE_AUDIO_DRAWER_DP * density : 0f;
    }

    /**
     * Lay out + draw every layer/audio row starting at {@code topPx}, within a viewport
     * capped at {@link #maxVisibleRowsDp} (extra rows scroll — this is the "master row
     * stays pinned; layer/audio rows scroll beneath it" behavior from PLAN §6.1: the master
     * row and all existing timeline content live entirely above {@code topPx} and are never
     * part of this scrolling region).
     *
     * <p>Called from inside the god view's {@code canvas.translate(-hScrollOffsetPx, 0)}
     * content-space block, so item bodies (which must line up with {@code timeToX}) are
     * laid out directly in that space, but the row HEADER column (name/caret/hide/lock/
     * mute — {@code hScrollOffsetPx} wide) is counter-translated back to screen-space so it
     * stays pinned to the left edge like the rest of the timeline's left gutter, instead of
     * scrolling out of view with the timeline content.</p>
     *
     * @param widthPx        viewport (screen) width — the header column is pinned within it.
     * @param hScrollOffsetPx the god view's current horizontal content scroll offset.
     * @param timeToX        maps absolute timeline ms to on-canvas (content-space) x (reuses
     *                       the god view's exact segment-aware mapping).
     * @param totalMs        timeline total duration, for items with an unbounded end.
     */
    public void layout(@NonNull Canvas canvas, @NonNull List<Track> layers,
                        @NonNull List<Track> audioTracks, float topPx, float audioTopPx,
                        float widthPx, float hScrollOffsetPx, long totalMs,
                        @NonNull TimeToX timeToX) {
        layout(canvas, layers, audioTracks, topPx, audioTopPx, widthPx, hScrollOffsetPx,
                totalMs, timeToX, false, null);
    }

    /**
     * Drag overload: {@code dragActive} enables the Slice 2 gap-insertion line (the
     * armed gap set via {@link #setHoverGapIndex}) — the pinned "+ Drop here for new
     * layer" zone is RETIRED (dragux_v3 Slice 2, BINDING).
     *
     * @param selectedItemId Stage 2 (PLAN §6): id of the currently-selected row item, or
     *                       {@code null} for no selection. Draws a selection stroke on
     *                       that item's body in {@link #drawExpandedItems} — the same id
     *                       {@link LayerGestureController#getSelectedItemId()} already
     *                       tracks for trim-handle exposure, now also driving the visual.
     */
    public void layout(@NonNull Canvas canvas, @NonNull List<Track> layers,
                        @NonNull List<Track> audioTracks, float topPx, float audioTopPx,
                        float widthPx, float hScrollOffsetPx, long totalMs,
                        @NonNull TimeToX timeToX,
                        boolean dragActive,
                        @Nullable String selectedItemId) {
        rows.clear();
        drawnItems = null;
        lastHScrollOffsetPx = hScrollOffsetPx;
        lastWidthPx = widthPx;
        lastTopPx = topPx;
        lastAudioTopPx = audioTopPx;
        if (isEmpty(layers, audioTracks)) {
            contentHeightPx = 0f; audioBandHeightPx = 0f; floatingRowCountAtLayout = 0; return;
        }

        float rowGap = ROW_GAP_DP * density;
        // ── Band 1: FLOATING rows (visual — text/sticker/sprite/PiP/CC/viz) ABOVE master,
        // in their own content space (0 = band top), scrollable within the capped viewport.
        float y = TOP_GAP_DP * density;
        // CARRY new-lane preview: open a real gap in the layout so the rows below SLIDE DOWN and
        // the lane is seen arriving, rather than materialising after the finger lifts. Inserting
        // space into the same loop that positions the rows is what makes the shift free — a
        // separately-animated overlay would drift out of step with the rows it sits between.
        int rowIdx = 0;
        float gapTopY = -1f;
        for (Track t : layers) {
            if (pendingLaneGapIndex == rowIdx && pendingLaneGapPx > 0.5f) {
                gapTopY = y;
                y += pendingLaneGapPx + rowGap;
            }
            y = addRow(t, y, hScrollOffsetPx, widthPx, rowGap, true);
            rowIdx++;
        }
        if (pendingLaneGapIndex >= layers.size() && pendingLaneGapPx > 0.5f) {
            gapTopY = y;
            y += pendingLaneGapPx + rowGap;
        }
        if (gapTopY >= 0f) {
            float l = hScrollOffsetPx + HEADER_WIDTH_DP * density;
            pendingLaneGapRect.set(l, gapTopY, hScrollOffsetPx + widthPx, gapTopY + pendingLaneGapPx);
            // Via a PATH, not drawRoundRect: DashPathEffect is not honoured for rect primitives
            // on a hardware-accelerated canvas, so the dashes silently render solid or not at all.
            // drawPath is the supported route for path effects.
            pendingLaneSlotPath.reset();
            pendingLaneSlotPath.addRoundRect(pendingLaneGapRect, 6f * density, 6f * density,
                    android.graphics.Path.Direction.CW);
            canvas.drawPath(pendingLaneSlotPath, pendingLaneSlotPaint);
            android.util.Log.d("CARRY", "laneGap idx=" + pendingLaneGapIndex
                    + " px=" + pendingLaneGapPx + " y=" + gapTopY);
        } else {
            pendingLaneGapRect.setEmpty();
        }
        int floatingRowCount = rows.size();
        floatingRowCountAtLayout = floatingRowCount;
        // Rows-only content height; the viewport caps at maxVisibleRowsDp and the extra
        // rows SCROLL beneath the pinned master (PLAN §6.1). Slice 2: no zone height is
        // reserved anymore — the gaps themselves are the new-layer targets.
        contentHeightPx = y;
        viewportHeightPx = Math.min(contentHeightPx, effectiveViewportCapPx());
        scrollOffsetPx = clampScroll(scrollOffsetPx);
        canvas.save();
        // SPEC_N §1 — THE VANISHING RULER. This clip used to start at
        //     topPx - (FADE_KNOB_TOP_OFFSET_DP + FADE_KNOB_R_DP + 4f) * density   (= 30dp)
        // so the FIRST row's outboard fade knob could float above the band. topPx is the
        // timeline's rulerHeightPx, and the ruler band itself is only RULER_HEIGHT_DP (22dp)
        // tall — so a 30dp upward overhang licensed the layer rows to paint over the ENTIRE
        // ruler and into the minimap. Harmless at scrollOffsetPx == 0 (nothing is up there),
        // which is why it looked intermittent: the moment the band was scrolled, real row
        // bodies translated up into the overhang and the "0s 2s 4s" strip was simply gone,
        // with lanes showing through where it had been. That is JoyRaptor's report verbatim.
        //
        // The overhang was never needed: TOP_GAP_DP (28dp) already reserves more than the
        // knob's reach above the clip (FADE_KNOB_TOP_OFFSET_DP + FADE_KNOB_R_DP = 26dp), so
        // clipping exactly at topPx costs the unscrolled first row nothing, and a SCROLLED
        // row is supposed to clip. The ruler can no longer be painted over by anything.
        canvas.clipRect(hScrollOffsetPx, topPx, hScrollOffsetPx + widthPx, topPx + viewportHeightPx);
        canvas.translate(0f, topPx - scrollOffsetPx);
        for (int i = 0; i < floatingRowCount; i++) {
            drawRow(canvas, rows.get(i), totalMs, timeToX, selectedItemId, (i & 1) == 1);
        }
        // SPEC_20260829_WORD_SYNC §3.3 — onset ticks on the tape while mode is on.
        drawOnsetTicks(canvas, totalMs, timeToX, topPx, topPx + viewportHeightPx);
        if (dragActive && hoverGapIndex >= 0 && !hoverGapIsAudio) {
            drawGapInsertionLine(canvas, hScrollOffsetPx, widthPx);
        }
        if (dragActive && crossBandInsertionArmed && crossBandDraggedIsFloating) {
            drawCrossBandInsertionLine(canvas, hScrollOffsetPx, widthPx);
        }
        if (dragActive && timeLockGuidesArmed && floatingRowCount > 0) {
            drawTimeLockGuides(canvas, timeToX, 0, floatingRowCount);
        }
        canvas.restore();

        // ── Band 2: AUDIO rows BELOW master (audio consolidation 2026-07-07 — replaces the
        // legacy EditorTimelineView audio band). Own content space (0 = band top), NEVER
        // scrolls (uncapped; the measured view height reserves the full band, exactly like
        // the legacy audio lanes did). Same rows list, so id-based lookups, cross-band drag
        // proxy/highlight and the gesture controller see one unified row world.
        shareAudioRowHeight(audioTracks);
        float ay = AUDIO_BAND_TOP_GAP_DP * density;
        for (Track t : audioTracks) ay = addRow(t, ay, hScrollOffsetPx, widthPx, rowGap, false);
        // SPEC_U §4: draw exactly the height the measure pass reserved — the clip below uses
        // this number, so a granted band and its reservation can never disagree.
        audioBandHeightPx = audioTracks.isEmpty() ? 0f
                : (audioGrantPx > 0f ? Math.min(ay, audioGrantPx) : ay);
        if (audioBandHeightPx > 0f) {
            canvas.save();
            float audioKnobOverhang = KNOB_OVERHANG_DP * density;
            canvas.clipRect(hScrollOffsetPx, audioTopPx - audioKnobOverhang,
                    hScrollOffsetPx + widthPx, audioTopPx + audioBandHeightPx);
            canvas.translate(0f, audioTopPx);
            for (int i = floatingRowCount; i < rows.size(); i++) {
                // SPEC_N §6: parity continues from the floating band's counter, so the two
                // bands read as one alternating stack rather than restarting at the spine.
                drawRow(canvas, rows.get(i), totalMs, timeToX, selectedItemId, (i & 1) == 1);
            }
            drawOnsetTicks(canvas, totalMs, timeToX, audioTopPx, audioTopPx + audioBandHeightPx);
            if (dragActive && hoverGapIndex >= 0 && hoverGapIsAudio) {
                drawAudioGapInsertionLine(canvas, hScrollOffsetPx, widthPx);
            }
            if (dragActive && crossBandInsertionArmed && !crossBandDraggedIsFloating) {
                drawCrossBandInsertionLine(canvas, hScrollOffsetPx, widthPx);
            }
            if (dragActive && timeLockGuidesArmed && rows.size() > floatingRowCount) {
                drawTimeLockGuides(canvas, timeToX, floatingRowCount, rows.size());
            }
            drawAudioCrossfades(canvas, floatingRowCount, timeToX);
            canvas.restore();
        }
    }

    // SPEC_20260829_WORD_SYNC §3.3 — onset ticks on the tape (faint magnet you can see).
    @Nullable private com.fadcam.ui.faditor.transcript.WordSyncMode wordSyncMode;
    public void setWordSyncMode(@Nullable com.fadcam.ui.faditor.transcript.WordSyncMode m) { this.wordSyncMode = m; }
    private final Paint onsetTickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private void ensureOnsetPaint() {
        if (onsetTickPaint.getColor() == 0) {
            onsetTickPaint.setColor(Studio.alpha(Studio.INK, 0x88));
            onsetTickPaint.setStrokeWidth(1.4f * density);
            onsetTickPaint.setStrokeCap(Paint.Cap.ROUND);
        } else if (onsetTickPaint.getStrokeWidth() < 0.5f) {
            // Density was 0 at init (field initializer before constructor set density) — fix up.
            onsetTickPaint.setStrokeWidth(1.4f * Math.max(1f, density));
        }
    }
    private void drawOnsetTicks(@NonNull Canvas canvas, long totalMs, @NonNull TimeToX timeToX, float top, float bottom) {
        if (wordSyncMode == null || !wordSyncMode.isActive()) return;
        ensureOnsetPaint();
        float h = bottom - top;
        float tickH = Math.min(6f * density, h * 0.35f);
        float y0 = bottom - tickH;
        // Cull against actual viewport: lastHScrollOffsetPx .. + lastWidthPx (content space).
        float visLeft = lastHScrollOffsetPx - 20f;
        float visRight = lastHScrollOffsetPx + lastWidthPx + 20f;
        // Ask for the VISIBLE window only. This used to request (0, totalMs), which copies the
        // whole onset array (thousands of longs) every frame and then throws ~99% of it away in
        // the cull three lines down. The mapping is linear, so invert it to get the ms range.
        long fromMs = 0, toMs = totalMs;
        float mapAt0 = timeToX.map(0);
        float mapAtEnd = timeToX.map(Math.max(1, totalMs));
        if (mapAtEnd - mapAt0 > 1f) {
            float pxPerMs = (mapAtEnd - mapAt0) / (float) Math.max(1, totalMs);
            fromMs = (long) Math.max(0f, (visLeft - mapAt0) / pxPerMs);
            toMs = (long) Math.min((float) totalMs, (visRight - mapAt0) / pxPerMs);
            if (toMs < fromMs) return;
        }
        long[] ticks = wordSyncMode.ticksInRange(fromMs, toMs);
        if (ticks.length == 0) return;
        for (long t : ticks) {
            float x = timeToX.map(t);
            if (x < visLeft || x > visRight) continue;
            canvas.drawLine(x, y0, x, bottom, onsetTickPaint);
        }
    }

     // ── Drag guides (dragux_v3 A9, widened 2026-08-14): 1px dotted vertical lines at the
    // dragged item's previewed start/end, spanning every row, so you can see what the item
    // lines up with on the OTHER lanes. Dim by design — "they don't have to be very bright"
    // (user).
    //
    // They began life as A9's time-lock confirmation: shown only while a near-vertical
    // cross-row drag held its original timing, and disarmed "the moment the drag goes
    // diagonal", which is what this comment used to say with some pride. That turned out to be
    // exactly backwards — the diagonal drag is when you can least tell where the item will
    // land. JoyRaptor, 2026-08-13: "if I start going down and then going over it doesn't show ...
    // I'm pretty much guessing where the exact start mark is." The controller now arms them
    // from applyMoveTo, so they are on for the whole move and always mark the previewed start.
    private boolean timeLockGuidesArmed;
    private long timeLockStartMs, timeLockDurMs;

    public void setTimeLockGuides(boolean armed, long startMs, long durMs) {
        this.timeLockGuidesArmed = armed;
        this.timeLockStartMs = startMs;
        this.timeLockDurMs = durMs;
    }

    /** Draws the guides spanning rows [fromRow, toRow) — one band's rows, since the two
     *  bands live in different content spaces (drawn inside each band's translate). */
    private void drawTimeLockGuides(@NonNull Canvas canvas, @NonNull TimeToX timeToX,
                                     int fromRow, int toRow) {
        if (rows.isEmpty() || fromRow >= toRow) return;
        float top = rows.get(fromRow).bodyRect.top;
        float bottom = rows.get(toRow - 1).bodyRect.bottom;
        float x0 = timeToX.map(timeLockStartMs);
        float x1 = timeToX.map(timeLockStartMs + Math.max(0, timeLockDurMs));
        int prevColor = itemSelectionPaint.getColor();
        Paint.Style prevStyle = itemSelectionPaint.getStyle();
        float prevW = itemSelectionPaint.getStrokeWidth();
        android.graphics.PathEffect prevEffect = itemSelectionPaint.getPathEffect();
        itemSelectionPaint.setStyle(Paint.Style.STROKE);
        itemSelectionPaint.setStrokeWidth(1f); // single-pixel per spec
        itemSelectionPaint.setColor(Studio.alpha(Studio.LABEL, 0x9A));
        itemSelectionPaint.setPathEffect(new android.graphics.DashPathEffect(
                new float[]{2f * density, 2.5f * density}, 0f));
        canvas.drawLine(x0, top, x0, bottom, itemSelectionPaint);
        if (x1 > x0 + 1f) canvas.drawLine(x1, top, x1, bottom, itemSelectionPaint);
        itemSelectionPaint.setPathEffect(prevEffect);
        itemSelectionPaint.setStrokeWidth(prevW);
        itemSelectionPaint.setColor(prevColor);
        itemSelectionPaint.setStyle(prevStyle);
    }

    /** True while a picked-up drag hovers a row of the OTHER band — draw the insertion
     *  line at the position the new lane will REALLY appear (see setter doc). */
    private boolean crossBandInsertionArmed;
    /** Band of the item being dragged when {@link #crossBandInsertionArmed} (true=floating/visual). */
    private boolean crossBandDraggedIsFloating;

    /**
     * Arm/clear the cross-band insertion indicator (user feedback 2026-07-03): dragging a
     * VISUAL item over the audio band used to preview it "below the audio" while the drop
     * actually creates the new visual lane ABOVE the audio band (and vice versa for audio
     * items) — the preview lied. While armed, a bright insertion line is drawn at the
     * TRUE future position of the new lane: for a visual item, the visual/audio band
     * boundary; for an audio item, below the last audio row (new audio lanes append to
     * the bottom of the audio band).
     */
    public void setCrossBandInsertionArmed(boolean armed, boolean draggedIsFloating) {
        this.crossBandInsertionArmed = armed;
        this.crossBandDraggedIsFloating = draggedIsFloating;
    }

    private void drawCrossBandInsertionLine(@NonNull Canvas canvas, float hScrollOffsetPx, float widthPx) {
        if (rows.isEmpty()) return;
        // Split-band geometry (audio consolidation 2026-07-07): the two bands live in
        // different content spaces, and this is called inside the DRAGGED item's own band
        // pass — so the line lands below that band's LAST row: a new visual lane appends
        // at the bottom of the floating band (above master), a new audio lane below the
        // last audio row. Find the last row of the relevant band.
        RowLayout last = null;
        for (RowLayout row : rows) {
            if (row.floatingBand == crossBandDraggedIsFloating) last = row;
        }
        if (last == null) return;
        float lineY = last.bodyRect.bottom + (ROW_GAP_DP * density) / 2f;
        float left = hScrollOffsetPx + HEADER_WIDTH_DP * density;
        float right = hScrollOffsetPx + widthPx;
        stripPaint.setColor(COLOR_DROP_TARGET_RING);
        float half = 1.25f * density;
        canvas.drawRoundRect(left, lineY - half, right - 4f * density, lineY + half,
                half, half, stripPaint);
        // Slice 2: text label KILLED — one insertion-line vocabulary, no words.
    }

    /**
     * @param hScrollOffsetPx the god view's horizontal content scroll offset, used so the
     *                        header rect is stored in the SAME content-space coordinates
     *                        the caller hit-tests against (see {@link #hitTestHeader}) even
     *                        though it is drawn pinned to the screen edge.
     */
    private float addRow(@NonNull Track t, float y, float hScrollOffsetPx, float widthPx,
                          float rowGap, boolean floatingBand) {
        RowLayout row = new RowLayout(t, floatingBand);
        float h = rowHeightPx(t);
        row.headerRect.set(hScrollOffsetPx, y, hScrollOffsetPx + HEADER_WIDTH_DP * density, y + h);
        row.bodyRect.set(hScrollOffsetPx + HEADER_WIDTH_DP * density, y, hScrollOffsetPx + widthPx, y + h);
        // SPEC_PIP_AUDIO slice D: carve the drawer off the BOTTOM of the row. Stays EMPTY
        // for every closed row, and row.itemsBottom() then returns bodyRect.bottom exactly
        // as before — so items keep their height instead of stretching into the shelf.
        float drawerPx = laneAudioDrawerPx(t);
        if (drawerPx > 0f) {
            row.drawerRect.set(row.bodyRect.left, row.bodyRect.bottom - drawerPx,
                    row.bodyRect.right, row.bodyRect.bottom);
        } else {
            row.drawerRect.setEmpty();
        }
        layoutHeaderIcons(row, h - drawerPx);
        rows.add(row);
        return y + h + rowGap;
    }

    private void layoutHeaderIcons(@NonNull RowLayout row, float rowH) {
        float iconSize = ICON_SIZE_DP * density;
        float gap = ICON_GAP_DP * density;
        float cy = row.headerRect.top + rowH / 2f;
        float caretCx = row.headerRect.left + iconSize * 0.7f;
        row.caretRect.set(caretCx - iconSize / 2f, cy - iconSize / 2f,
                caretCx + iconSize / 2f, cy + iconSize / 2f);
        // §3b (2026-07-28): mute sits FLUSH AGAINST THE CARET, not right-aligned in a wide
        // gutter. The header used to be 92dp because it once held a name, a kind badge and
        // eye/lock; all of those retired, leaving mute stranded ~62dp from the caret with
        // nothing in between — a centimetre of every lane spent on empty space. The header is
        // now sized to exactly caret + gap + mute + gap, and the ~58dp that frees up goes back
        // to the lane body where the objects actually live.
        row.muteRect.set(row.caretRect.right + gap, cy - iconSize / 2f,
                row.caretRect.right + gap + iconSize, cy + iconSize / 2f);
        // A 12dp glyph is a 12dp target, which is far below anything a finger can hit
        // reliably. The DRAWN box stays 12dp; the TOUCH box is the full row height and runs
        // from just left of the glyph to the header's edge. The caret is hit-tested first, so
        // the small overlap on the left cannot steal a caret tap.
        //
        // B4: the level meter's 3dp strip lives at the header's RIGHT edge — INSIDE what this
        // touch box used to cover, so a tap aimed at the meter muted the lane. The instrument
        // is read-only; its strip is reserved out of the mute target.
        float meterReserve = rowCarriesAudio(row.track) ? (METER_BAR_W_DP + 2f) * density : 0f;
        row.muteHitRect.set(row.muteRect.left - gap / 2f, row.headerRect.top,
                row.headerRect.right - meterReserve, row.headerRect.top + rowH);
    }

    private void drawRow(@NonNull Canvas canvas, @NonNull RowLayout row,
                          long totalMs, @NonNull TimeToX timeToX, @Nullable String selectedItemId) {
        drawRow(canvas, row, totalMs, timeToX, selectedItemId, false);
    }

    /**
     * @param bandOdd SPEC_N §6: true for every other VISIBLE row, painting the subtly lighter
     *                banding pair. Passed in (rather than derived from the track) precisely so
     *                the stripe is a function of on-screen position and nothing else.
     */
    private void drawRow(@NonNull Canvas canvas, @NonNull RowLayout row,
                          long totalMs, @NonNull TimeToX timeToX, @Nullable String selectedItemId,
                          boolean bandOdd) {
        Track t = row.track;
        bodyRowTrack = t;
        boolean collapsed = t.isCollapsed();

        headerBgPaint.setColor(t.isLocked()
                ? (bandOdd ? COLOR_HEADER_BG_LOCK_ALT : COLOR_HEADER_BG_LOCK)
                : (bandOdd ? COLOR_HEADER_BG_ALT : COLOR_HEADER_BG));
        canvas.drawRect(row.headerRect, headerBgPaint);
        rowBodyBgPaint.setColor(bandOdd ? COLOR_ROW_BODY_BG_ALT : COLOR_ROW_BODY_BG);
        canvas.drawRect(row.bodyRect, rowBodyBgPaint);

        // B4: the 3dp level gutter bar. It sits on the header's RIGHT edge, flush against
        // the lane body — the left edge is the caret's home and a bar there would read as
        // caret chrome. ALWAYS drawn: a dim baseline track at zero is the resting state
        // (the G18 lesson — a meter that renders nothing until audio plays reads as broken,
        // not as idle), so the lane's loudness control is visible before any clip exists.
        if (rowCarriesAudio(t)) {
            float barW = METER_BAR_W_DP * density;
            float trackTop = row.headerRect.top + 2f * density;
            float trackBottom = row.headerRect.bottom - 2f * density;
            meterTrackPaint.setColor(COLOR_METER_TRACK);
            canvas.drawRect(row.headerRect.right - barW, trackTop,
                    row.headerRect.right, trackBottom, meterTrackPaint);
            float level = trackLevelAt(t, hostPlayheadMs);
            float frac = Math.max(0f, Math.min(1.2f, level)) / METER_FULL_SCALE;
            if (frac > 0f) {
                float fillTop = Math.max(trackTop, trackBottom - (trackBottom - trackTop) * frac);
                boolean clipping = level > METER_FULL_SCALE;
                meterFillPaint.setColor(clipping ? COLOR_METER_CLIP : COLOR_METER_FILL);
                canvas.drawRect(row.headerRect.right - barW, fillTop,
                        row.headerRect.right, trackBottom, meterFillPaint);
            }
        }

        // Caret (collapse toggle) — right-pointing when collapsed, down when expanded.
        drawCaret(canvas, row.caretRect, collapsed);

        // JoyRaptor 2026-07-19: layers are NEUTRAL SUBSTRATE — the kind badge moved off
        // the row gutter onto each OBJECT (drawItemBody). The header keeps only the
        // caret + mute; no name, no kind identity.

        // §4.5: per-layer eye/lock glyphs RETIRED (drawEyeIcon/drawLockIcon calls gone) —
        // hidden/locked live on objects, toggled in the drawer, ghosted on item bodies.
        // §3b: ABSENT, not greyed out. A lane with no audio has nothing to mute, so the
        // control simply is not there — "that way things aren't cluttered when you don't
        // actually have need for it" (user, 2026-07-28). The greyed-out version drew an
        // affordance on every text/sticker/image lane in the project that could never do
        // anything. hitTestHeader already refuses the tap on these rows; now the icon agrees.
        if (rowCarriesAudio(t)) {
            drawMuteIcon(canvas, row.muteRect, !t.isMuted());
            // B3: the solo ring — drawn around the mute glyph so one glance answers "why is
            // everything else silent?" Amber, distinct from the muted-red glyph and the
            // white unmuted one; a state ring, not a second control.
            if (isSoloed(t)) {
                float inf = 2f * density;
                soloRingPaint.setStyle(Paint.Style.STROKE);
                soloRingPaint.setStrokeWidth(1.5f * density);
                soloRingPaint.setColor(COLOR_SOLO_RING);
                canvas.drawRoundRect(row.muteRect.left - inf, row.muteRect.top - inf,
                        row.muteRect.right + inf, row.muteRect.bottom + inf,
                        (row.muteRect.height() + 2f * inf) / 2f,
                        (row.muteRect.height() + 2f * inf) / 2f, soloRingPaint);
            }
        }

        if (collapsed) {
            drawCollapsedStrip(canvas, row, totalMs, timeToX);
            // SPLIT-ELEMENT FIX: even when the hovered target row is COLLAPSED, the ONE
            // proxy body must render on it (never vanish) — draw it over the thin strip
            // so the coherent object is always visible under the finger.
            if (proxyItem != null && proxyRowTrackId != null && proxyRowTrackId.equals(t.getId())
                    && liftedItemId != null && liftedItemId.equals(proxyItem.getId())
                    && !isItemOnRow(proxyItem, t)) {
                float top = row.bodyRect.top + 3f * density;
                float bottom = row.itemsBottom() - 3f * density;
                // F-COLOR: the dragged proxy keeps the OBJECT's colour as it crosses lanes —
                // otherwise it changed hue mid-drag to match whatever row it was hovering.
                drawItemBody(canvas, proxyItem, t.getKind(), baseColorForItem(proxyItem, t.getKind()),
                        t.isHidden(), true, top, bottom, (top + bottom) / 2f,
                        totalMs, timeToX, selectedItemId);
            }
        } else {
            drawExpandedItems(canvas, row, t, totalMs, timeToX, selectedItemId);
            drawLaneAudioDrawer(canvas, row, t, totalMs, timeToX);
        }

        // M10: highlight the row a cross-row item drag is hovering. This used to be a full-width
        // purple STROKE around the whole row body — but for a small clip that bordering outline read
        // as an oversized "false size" of the item itself (JoyRaptor 2026-07-07: "a purple outline bigger
        // than it... why show me this false size?"). The single coherent proxy body (drawn at the
        // item's TRUE size + resolved drop X) is the size cue; the row target now reads as a thin
        // purple accent bar down the row's left edge + a faint wash — clearly "this ROW", not an item.
        if (dragTargetTrackId != null && dragTargetTrackId.equals(t.getId())) {
            int prevColor = barPaint.getColor();
            Paint.Style prevStyle = barPaint.getStyle();
            barPaint.setStyle(Paint.Style.FILL);
            barPaint.setColor(Studio.alpha(Studio.ROOM_AVATAR_DEEP, 0x1F)); // ~12% purple wash over the target row
            canvas.drawRoundRect(row.bodyRect, 3f * density, 3f * density, barPaint);
            barPaint.setColor(COLOR_DROP_TARGET_RING); // solid accent bar at the left edge
            canvas.drawRect(row.bodyRect.left, row.bodyRect.top,
                    row.bodyRect.left + 3f * density, row.bodyRect.bottom, barPaint);
            barPaint.setColor(prevColor);
            barPaint.setStyle(prevStyle);
        }
    }

    /** Id of the track row currently highlighted as a cross-row drag target, or null (M10). */
    @Nullable private String dragTargetTrackId;

    /** Set/clear which row (by track id) should render the drag-target highlight ring (M10). */
    public void setDragTargetTrackId(@Nullable String trackId) { this.dragTargetTrackId = trackId; }

    /** Id of the item currently "lifted" (picked up for a move) — rendered raised/brighter. */
    @Nullable private String liftedItemId;

    /** Set/clear which item (by id) is picked up for a move, so it draws with a lift affordance. */
    public void setLiftedItemId(@Nullable String itemId) { this.liftedItemId = itemId; }

    // ── SPLIT-ELEMENT FIX (2026-07-05, user root-cause on real phone): the drag used to
    // render as TWO disconnected half-objects — E1 (the brightened lifted body, drawn on
    // its SOURCE row in drawExpandedItems, tracking finger-X only because the model row
    // membership doesn't change until DROP) and E2 (the full-row purple ring in drawRow,
    // tracking which row-Y is hovered but never the finger-X / the resolver). The fix:
    // ONE proxy. The lifted body is now drawn on EXACTLY the hovered target row
    // (proxyRowTrackId), at its already-resolved model X — so what you see under the
    // finger is one coherent object that follows both axes and forecasts the drop
    // (WYSIWYG). On its HOME row it leaves only the passive home-ghost gap marker; it is
    // NOT redrawn there (no origin duplicate). It draws on no other row (no wrong-row
    // leak). The controller keeps proxyRowTrackId == the hovered cross-row target, or ==
    // the home row when the finger is over its own row / new-layer zone. ──
    /** FADE_KNOBS §2.3: dragging state for duration readout. */
    public void setDraggingFade(@Nullable String itemId, boolean isIn, long ms) {
        this.draggingFadeItemId = itemId;
        this.draggingFadeIsIn = isIn;
        this.draggingFadeMs = ms;
    }
    public void clearDraggingFade() { this.draggingFadeItemId = null; }

    /** Row (track id) the single drag proxy body is drawn on this frame, or null (= home row). */
    @Nullable private String proxyRowTrackId;
    /** The lifted item itself (its model X is resolved live), so the proxy can be drawn on
     *  a row it is not (yet) a member of — model membership only changes at DROP. */
    @Nullable private TimedItem proxyItem;

    /**
     * The item currently riding the CARRY card. While set, no row draws its body — the card is
     * the single representation. Null clears it.
     */
    public void setCarriedItemId(@Nullable String id) { this.carriedItemId = id; }

    /**
     * Open an animated gap before row {@code index} (or at the end when index >= row count) to
     * preview the lane a carried clip will land in. {@code px} is the current animated height;
     * 0 closes it.
     */
    public void setPendingLaneGap(int index, float px) {
        this.pendingLaneGapIndex = index;
        this.pendingLaneGapPx = Math.max(0f, px);
    }

    /** True while a lane-opening preview is on screen. */
    public boolean hasPendingLaneGap() { return pendingLaneGapPx > 0.5f; }

    private int pendingLaneGapIndex = -1;
    private float pendingLaneGapPx = 0f;
    private final RectF pendingLaneGapRect = new RectF();
    private final Paint pendingLaneSlotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.graphics.Path pendingLaneSlotPath = new android.graphics.Path();

    @Nullable private String carriedItemId;

    /** Set the lifted item whose proxy body renders on {@link #proxyRowTrackId}. */
    public void setProxyItem(@Nullable TimedItem item) { this.proxyItem = item; }

    /**
     * Set the row the lifted item's coherent proxy body renders on (the hovered cross-row
     * target). {@code null} = the item's own/home row (the finger is over its own row, the
     * new-layer zone, or no valid other target). The proxy is drawn on this row ONLY and
     * nowhere else, eliminating the old source-row duplicate + wrong-row leak.
     */
    public void setProxyRowTrackId(@Nullable String trackId) { this.proxyRowTrackId = trackId; }

    // ── S3 drag-state outline (dragux_v3 slice-3 #2, user hand-tests 2026-07-04/05):
    // one unambiguous outline color per drag state on the LIFTED item itself. The user
    // saw WHITE where purple was expected — that was the generic selection stroke
    // (base color blended 55% toward white) still drawing on the dragged item; while
    // lifted, THIS outline replaces it entirely. ──
    /** No pickup in progress — no drag outline. */
    public static final int DRAG_OUTLINE_NONE = 0;
    /** Landing on the item's OWN row (time-only move): outline = neutral WHITE
     *  ({@link #COLOR_SAME_ROW_OUTLINE}), item-color-independent so it never collides
     *  with the cross-row purple for TEXT/STICKER items. */
    public static final int DRAG_OUTLINE_SAME_ROW = 1;
    /** Landing on ANOTHER row: the established PURPLE cross-row/linkage affordance. */
    public static final int DRAG_OUTLINE_CROSS_ROW = 2;
    /** Landing creates a NEW layer (pinned zone or cross-band arm): lighter purple,
     *  DASHED — same family as cross-row but visibly "not an existing row". */
    public static final int DRAG_OUTLINE_NEW_LAYER = 3;
    private int dragOutlineState = DRAG_OUTLINE_NONE;

    /** Set by {@link LayerGestureController} as the hover target changes mid-drag. */
    public void setDragOutlineState(int state) { this.dragOutlineState = state; }

    /** Outline around the lifted item encoding the CURRENT landing state (see consts).
     *  Snap-home keeps its own cue (the brightened home ghost) — unchanged. */
    private void drawDragStateOutline(@NonNull Canvas canvas, float x0, float top,
                                       float x1, float bottom, int baseColor) {
        int color;
        boolean dashed = false;
        switch (dragOutlineState) {
            case DRAG_OUTLINE_CROSS_ROW: color = COLOR_DROP_TARGET_RING; break;
            case DRAG_OUTLINE_NEW_LAYER: color = brighten(COLOR_DROP_TARGET_RING); dashed = true; break;
            case DRAG_OUTLINE_SAME_ROW: color = COLOR_SAME_ROW_OUTLINE; break;
            default: return;
        }
        int prevColor = itemSelectionPaint.getColor();
        android.graphics.PathEffect prevEffect = itemSelectionPaint.getPathEffect();
        itemSelectionPaint.setColor(color);
        if (dashed) {
            itemSelectionPaint.setPathEffect(new android.graphics.DashPathEffect(
                    new float[]{5f * density, 3f * density}, 0f));
        }
        float ins = (SELECTION_STROKE_DP * density) / 2f;
        canvas.drawRoundRect(x0 + ins, top + ins, x1 - ins, bottom - ins,
                3f * density, 3f * density, itemSelectionPaint);
        itemSelectionPaint.setPathEffect(prevEffect);
        itemSelectionPaint.setColor(prevColor);
    }

    // ── Home ghost (feedback 2026-07-03am): the item's ORIGINAL extent during a
    // move/trim gesture — a grey outline at where-it-was, brightening when the gesture
    // is within snap range of putting it back exactly (release = original, no undo). ──
    @Nullable private String homeGhostTrackId;
    private long homeGhostStartMs, homeGhostDurMs;
    private boolean homeGhostArmed;

    /** Set (trackId non-null) or clear (null) the home ghost for the active gesture. */
    public void setHomeGhost(@Nullable String trackId, long startMs, long durMs) {
        this.homeGhostTrackId = trackId;
        this.homeGhostStartMs = startMs;
        this.homeGhostDurMs = durMs;
    }

    /** Brighten the ghost: the current gesture would land EXACTLY back on it. */
    public void setHomeGhostArmed(boolean armed) { this.homeGhostArmed = armed; }

    private void drawHomeGhost(@NonNull Canvas canvas, float top, float bottom,
                                @NonNull TimeToX timeToX) {
        float gx0 = timeToX.map(homeGhostStartMs);
        float gx1 = Math.max(gx0 + 2f * density, timeToX.map(homeGhostStartMs + homeGhostDurMs));
        int prevColor = itemSelectionPaint.getColor();
        Paint.Style prevStyle = itemSelectionPaint.getStyle();
        float prevW = itemSelectionPaint.getStrokeWidth();
        android.graphics.PathEffect prevEffect = itemSelectionPaint.getPathEffect();
        // RESTYLE (user 2026-07-04: "the outline should be left behind as a GRAY BOX of
        // where it was" — the old near-white bright stroke read as the ACTIVE preview
        // and made the drag visuals feel backwards). The ghost is now unmistakably a
        // passive memory: dim translucent gray FILL + dim DASHED gray stroke. The solid
        // full-color item under the finger is the loudest thing on the row; the ghost
        // whispers. Armed (home snap) = the ghost warms slightly + stroke solidifies —
        // still gray family, never brighter than the live item.
        itemSelectionPaint.setStyle(Paint.Style.FILL);
        itemSelectionPaint.setColor(homeGhostArmed ? Studio.alpha(Studio.LABEL, 0x4A) : Studio.alpha(Studio.INK_FAINT, 0x2A));
        canvas.drawRoundRect(gx0, top, gx1, bottom, 3f * density, 3f * density, itemSelectionPaint);
        itemSelectionPaint.setStyle(Paint.Style.STROKE);
        itemSelectionPaint.setStrokeWidth(1.5f * density);
        itemSelectionPaint.setColor(homeGhostArmed ? Studio.alpha(Studio.LABEL, 0xC8) : Studio.alpha(Studio.INK_FAINT, 0x6E));
        if (!homeGhostArmed) {
            itemSelectionPaint.setPathEffect(new android.graphics.DashPathEffect(
                    new float[]{4f * density, 3f * density}, 0f));
        }
        canvas.drawRoundRect(gx0, top, gx1, bottom, 3f * density, 3f * density, itemSelectionPaint);
        itemSelectionPaint.setPathEffect(prevEffect);
        itemSelectionPaint.setStrokeWidth(prevW);
        itemSelectionPaint.setColor(prevColor);
        itemSelectionPaint.setStyle(prevStyle);
    }

    /** Id of the item currently being edge-TRIMMED — rendered with timeline-locked stripes. */
    @Nullable private String trimmingItemId;
    /** uptimeMillis when the current trim armed, for the stripe fade-in. */
    private long trimStripeFadeStartMs;

    // ── SPEC_N §3: the SPINE borrows this renderer's caret, so the two collapse controls
    //    are literally the same glyph at the same gutter x, not a look-alike. ─────────────
    /** Centre x (px, screen space) of a row's collapse caret within the pinned left gutter. */
    public float caretCenterXPx() { return ICON_SIZE_DP * 0.7f * density; }
    /** Drawn size (px) of a collapse caret. */
    public float caretSizePx() { return ICON_SIZE_DP * density; }
    /** Draw the shared collapse caret (right-pointing when collapsed, down when expanded). */
    public void drawCollapseCaret(@NonNull Canvas canvas, @NonNull RectF r, boolean collapsed) {
        drawCaret(canvas, r, collapsed);
    }

    /** Set/clear which item (by id) is being trimmed, so it draws the stripe feedback. */
    public void setTrimmingItemId(@Nullable String itemId) {
        if (itemId != null && !itemId.equals(trimmingItemId)) {
            trimStripeFadeStartMs = android.os.SystemClock.uptimeMillis();
        }
        this.trimmingItemId = itemId;
    }

    /** W1-P022: which edge of the trimmed item moves, so its landing seam sits there. */
    public void setTrimmingLeftEdge(boolean left) { this.trimmingLeftEdge = left; }
    private boolean trimmingLeftEdge;
    private final Paint landingSeamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /**
     * The timeline's one "it lands here" seam (EditorTimelineView.drawLandingSeam): solid purple
     * line, soft halo, round caps — so trimming an object's edge lands the same way a carried
     * clip, a reordered block and a trimmed clip do.
     */
    private void drawLandingSeam(@NonNull Canvas canvas, float x, float top, float bot) {
        landingSeamPaint.setStyle(Paint.Style.FILL);
        landingSeamPaint.setColor(Studio.alpha(COLOR_DROP_TARGET_RING, 0x33));
        canvas.drawRect(x - 5f * density, top, x + 5f * density, bot, landingSeamPaint);
        landingSeamPaint.setColor(COLOR_DROP_TARGET_RING);
        canvas.drawRect(x - 1.75f * density, top, x + 1.75f * density, bot, landingSeamPaint);
        float capR = 4f * density;
        canvas.drawCircle(x, top, capR, landingSeamPaint);
        canvas.drawCircle(x, bot, capR, landingSeamPaint);
    }

    /** Paint for the trim-feedback stripes (configured per-draw; soft translucent white). */
    private final Paint trimStripePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /**
     * Trim-feedback stripes (user feedback 2026-07-03): a soft diagonal pattern whose
     * stripe positions are a FIXED CONTENT-SPACE GRID (multiples of the spacing in
     * absolute timeline-x), NOT item-relative — so while dragging an edge the pattern
     * visibly stays put and the moving edge "eats"/reveals stripes. That's the cue that
     * distinguishes a RESIZE (bar still, edge consuming stripes) from a MOVE (whole bar
     * + its stripes sliding) even when the item's far end is off-screen. Fades in over
     * ~180ms from trim-arm so it reads as feedback, not a permanent texture.
     */
    private void drawTrimStripes(@NonNull Canvas canvas, float x0, float top, float x1, float bottom) {
        float t = Math.min(1f, (android.os.SystemClock.uptimeMillis() - trimStripeFadeStartMs) / 180f);
        int alpha = (int) (0x3C * t);
        if (alpha <= 0) return;
        trimStripePaint.setStyle(Paint.Style.STROKE);
        trimStripePaint.setStrokeWidth(2f * density);
        trimStripePaint.setColor((alpha << 24) | 0x00FFFFFF);
        canvas.save();
        canvas.clipRect(x0, top, x1, bottom);
        float spacing = 12f * density;
        float h = bottom - top;
        // 45° diagonals anchored to the absolute content-x grid (timeline-locked).
        float sx = (float) (Math.floor((x0 - h) / spacing) * spacing);
        for (; sx <= x1 + h; sx += spacing) {
            canvas.drawLine(sx, bottom, sx + h, top, trimStripePaint);
        }
        canvas.restore();
    }

    private void drawCaret(@NonNull Canvas canvas, @NonNull RectF r, boolean collapsed) {
        caretPath.reset();
        float cx = r.centerX(), cy = r.centerY();
        float s = CARET_SIZE_DP * density / 2f;
        if (collapsed) {
            caretPath.moveTo(cx - s * 0.6f, cy - s);
            caretPath.lineTo(cx + s * 0.8f, cy);
            caretPath.lineTo(cx - s * 0.6f, cy + s);
        } else {
            caretPath.moveTo(cx - s, cy - s * 0.6f);
            caretPath.lineTo(cx, cy + s * 0.8f);
            caretPath.lineTo(cx + s, cy - s * 0.6f);
        }
        caretPath.close();
        iconPaint.setStyle(Paint.Style.FILL);
        iconPaint.setColor(COLOR_ICON_ON);
        canvas.drawPath(caretPath, iconPaint);
        iconPaint.setStyle(Paint.Style.STROKE);
    }

    private void drawEyeIcon(@NonNull Canvas canvas, @NonNull RectF r, boolean visible) {
        iconPaint.setColor(visible ? COLOR_ICON_ON : COLOR_ICON_OFF);
        canvas.drawOval(r, iconPaint);
        canvas.drawCircle(r.centerX(), r.centerY(), r.width() * 0.16f, iconPaint);
        if (!visible) {
            canvas.drawLine(r.left, r.bottom, r.right, r.top, iconPaint);
        }
    }

    private void drawLockIcon(@NonNull Canvas canvas, @NonNull RectF r, boolean locked) {
        iconPaint.setColor(locked ? COLOR_ICON_ON : COLOR_ICON_OFF);
        float bodyTop = r.top + r.height() * 0.42f;
        canvas.drawRect(r.left, bodyTop, r.right, r.bottom, iconPaint);
        RectF shackle = new RectF(r.left + r.width() * 0.2f, r.top,
                r.right - r.width() * 0.2f, bodyTop + r.height() * 0.1f);
        canvas.drawArc(shackle, 180f, 180f, false, iconPaint);
    }

    /**
     * Whether the row's mute toggle means anything — i.e. does this row carry audio?
     *
     * <p>NEUTRAL SUBSTRATE: decided by CONTENT, not by the row's {@link TrackKind}. A lane
     * is no longer branded by type, so "kind == VIDEO" stopped being the same question as
     * "holds a video": a neutral lane holding a PiP used to draw the greyed not-applicable
     * icon, while an emptied VIDEO-kind lane still drew the live one. The spine
     * ({@link TrackKind#MASTER}) and the audio band always carry audio by construction;
     * every other row carries audio exactly when it holds an audio clip or an overlay
     * (PiP) clip that has OPTED IN to contributing audio (SPEC_PIP_AUDIO — a PiP is silent
     * by default, so muting a lane that holds only silent PiPs would do nothing, and the
     * icon must not promise otherwise).</p>
     */
    public static boolean rowCarriesAudio(@NonNull Track t) {
        if (t.getKind() == TrackKind.AUDIO || t.getKind() == TrackKind.MASTER) return true;
        for (TimedItem item : t.getItems()) {
            if (item.getAudioClip() != null) return true;
            com.fadcam.ui.faditor.model.Clip clip = item.getClip();
            if (clip != null && clip.isOverlayClip() && clip.isOverlayAudioEnabled()) return true;
        }
        return false;
    }

    /**
     * §3b: a REAL speaker — the Material Symbols {@code volume_up} glyph when the lane is
     * audible, {@code volume_off} (speaker with a cross through it) when it is muted. The app
     * already speaks this vocabulary elsewhere (the Volume drawer), so the lane
     * row now matches it instead of approximating a speaker out of a rectangle and a trapezoid,
     * which read as a flag at 12dp and gave no hint that it was a toggle.
     *
     * <p>The hand-drawn primitives remain as the fallback for a missing/unloadable icon font:
     * a glyph that silently fails to render would leave a lane with audio looking exactly like
     * a lane without it, which is the one state this control must never be confused with.</p>
     */
    private void drawMuteIcon(@NonNull Canvas canvas, @NonNull RectF r, boolean unmuted) {
        if (iconFontPaint != null) {
            iconFontPaint.setColor(unmuted ? COLOR_ICON_ON : COLOR_ICON_MUTED);
            iconFontPaint.setTextSize(r.height() * 1.15f);
            Paint.FontMetrics fm = iconFontPaint.getFontMetrics();
            float baseline = r.centerY() - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(unmuted ? "volume_up" : "volume_off", r.centerX(), baseline,
                    iconFontPaint);
            return;
        }
        iconPaint.setColor(unmuted ? COLOR_ICON_ON : COLOR_ICON_MUTED);
        float midY = r.centerY();
        canvas.drawRect(r.left, midY - r.height() * 0.18f, r.left + r.width() * 0.4f,
                midY + r.height() * 0.18f, iconPaint);
        mutePath.reset();
        mutePath.moveTo(r.left + r.width() * 0.4f, r.top);
        mutePath.lineTo(r.right, r.top);
        mutePath.lineTo(r.right, r.bottom);
        mutePath.lineTo(r.left + r.width() * 0.4f, r.bottom);
        mutePath.close();
        Paint.Style prev = iconPaint.getStyle();
        iconPaint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(mutePath, iconPaint);
        iconPaint.setStyle(prev);
        if (!unmuted) {
            canvas.drawLine(r.left, r.bottom, r.right, r.top, iconPaint);
        }
    }

    private void drawCollapsedStrip(@NonNull Canvas canvas, @NonNull RowLayout row,
                                     long totalMs, @NonNull TimeToX timeToX) {
        Track t = row.track;
        stripPaint.setColor(t.isHidden() ? COLOR_ITEM_HIDDEN : COLOR_STRIP);
        float midY = row.bodyRect.centerY();
        float h = 3f * density;
        for (TimedItem item : t.getItems()) {
            float x0 = timeToX.map(item.getTimelineStartMs());
            long dur = item.getDisplayDurationMs(totalMs);
            float x1 = Math.max(x0 + 2f * density, timeToX.map(item.getTimelineStartMs() + dur));
            float named = item.getAudioClip() == null ? Float.NaN : drawFoldedSoundName(canvas, row, item, x0, x1, timeToX);
            if (Float.isNaN(named)) {
                canvas.drawRect(x0, midY - h / 2f, x1, midY + h / 2f, stripPaint);
                continue;
            }
            // The line stops for the name: its first bit marks where the sound begins, the rest runs on after the name.
            canvas.drawRect(x0, midY - h / 2f, x0 + 2f * density, midY + h / 2f, stripPaint);
            if (x1 > named) canvas.drawRect(named, midY - h / 2f, x1, midY + h / 2f, stripPaint);
        }
    }

    /**
     * A folded sound says which one it is: its name at the head of its line, riding the row's left edge while the head is
     * scrolled away (as the open row's name does), and never over the next sound's.
     *
     * @return where the name ends and the line may go on; NaN when no name was drawn
     */
    private float drawFoldedSoundName(@NonNull Canvas canvas, @NonNull RowLayout row, @NonNull TimedItem item,
                                       float x0, float x1, @NonNull TimeToX timeToX) {
        long start = item.getTimelineStartMs();
        float left = row.bodyRect.left, right = row.bodyRect.right, pad = 3f * density;
        if (x0 > right || x1 < left) return Float.NaN;
        String name = labelFor(item);
        if (name == null || name.trim().isEmpty()) return Float.NaN;
        float until = right;
        for (TimedItem other : row.track.getItems()) {
            if (other.getTimelineStartMs() > start) until = Math.min(until, timeToX.map(other.getTimelineStartMs()));
        }
        float x = Math.max(x0, left) + pad;
        float room = until - x - 2f * pad;
        if (room < 12f * density) return Float.NaN;
        tapeNamePaint.setTextSize(10f * density);
        String shown = android.text.TextUtils.ellipsize(name.trim(), tapeNamePaint, room,
                android.text.TextUtils.TruncateAt.END).toString();
        if (shown.isEmpty()) return Float.NaN;
        tapeNamePaint.setColor(row.track.isHidden() ? Studio.alpha(Studio.INK, 0x88) : Studio.INK);
        canvas.drawText(shown, x + pad, row.bodyRect.centerY() + 3.5f * density, tapeNamePaint);
        return x + tapeNamePaint.measureText(shown) + 2f * pad;
    }

    /** §4.5: per-OBJECT eye — a hidden object's row item ghosts like a hidden track's. */
    private static boolean isObjectHidden(@NonNull TimedItem item) {
        return item.isPayloadHidden();
    }

    /** Badges and knobs stand this far out of a body at most. */
    private static final float OUT_OF_SIGHT_DP = 48f;

    private void drawExpandedItems(@NonNull Canvas canvas, @NonNull RowLayout row,
                                    @NonNull Track t, long totalMs, @NonNull TimeToX timeToX,
                                    @Nullable String selectedItemId) {
        boolean ghosted = t.isHidden();
        float top = row.bodyRect.top + 3f * density;
        float bottom = row.itemsBottom() - 3f * density;
        // Home ghost first — it sits UNDER the live items (the moving/trimming item
        // slides over its own origin outline).
        if (homeGhostTrackId != null && homeGhostTrackId.equals(t.getId())) {
            drawHomeGhost(canvas, top, bottom, timeToX);
        }
        for (TimedItem item : t.getItems()) {
            boolean lifted = liftedItemId != null && liftedItemId.equals(item.getId());
            // SPLIT-ELEMENT FIX: the lifted item is a single PROXY drawn on the hovered
            // target row (proxyRowTrackId), NOT here on its source row, whenever the proxy
            // has moved to another row. On its home row (proxyRowTrackId == null or ==
            // this row) it still draws here so a same-row move tracks under the finger.
            // CARRY: the object is riding a floating card drawn by EditorTimelineView, free of
            // the row grid. Drawing it here too put TWO bodies on screen — the card under the
            // finger AND the item still sitting in its lane — which is precisely the "will it
            // stay in its original lane?" ambiguity the lift exists to remove. The passive home
            // ghost (drawn above) still marks where it came from.
            if (carriedItemId != null && carriedItemId.equals(item.getId())) continue;
            if (lifted && proxyRowTrackId != null && !proxyRowTrackId.equals(t.getId())) {
                // The moving object left this row; leave only the passive home-ghost gap
                // marker (drawn above) — do NOT draw a second copy of the item here.
                continue;
            }
            // A film of an hour has a thousand of these and a dozen in sight. The held, trimmed and chosen ones are
            // always painted: their painting also notes where they are.
            if (!lifted && !item.getId().equals(selectedItemId) && !item.getId().equals(trimmingItemId)
                    && offScreen(item, totalMs, timeToX)) {
                readAhead(item);
                continue;
            }
            // F-COLOR: per-ITEM colour. This used to hoist baseColorFor(t.getKind()) out of the
            // loop, so every object on a row wore its LANE's colour — the neutral substrate made
            // that wrong (a text object on a VIDEO/LAYER lane read blue). The badge and the
            // playhead tint already resolved by payload; the body now agrees with them.
            drawItemBody(canvas, item, t.getKind(), baseColorForItem(item, t.getKind()),
                    ghosted || isObjectHidden(item), lifted,
                    top, bottom, (top + bottom) / 2f, totalMs, timeToX, selectedItemId);
        }
        // SPLIT-ELEMENT FIX (single proxy): if THIS row is the hovered cross-row target
        // and the lifted proxy item's home row is a DIFFERENT track, draw the ONE proxy
        // body here — at its already-resolved model X (WYSIWYG, fed by the same drop
        // resolver every move) — so the coherent moving object lives under the finger on
        // exactly this row and nowhere else.
        if (proxyItem != null && proxyRowTrackId != null && proxyRowTrackId.equals(t.getId())
                && liftedItemId != null && liftedItemId.equals(proxyItem.getId())
                && !isItemOnRow(proxyItem, t)) {
            drawItemBody(canvas, proxyItem, t.getKind(), baseColorForItem(proxyItem, t.getKind()),
                    ghosted, true, top, bottom, (top + bottom) / 2f, totalMs, timeToX,
                    selectedItemId);
        }
    }

    /**
     * Whether nothing of this item can be seen, with room for what an item draws past its own ends. A talk whose
     * gaps were cut is hundreds of pieces, and drawing them all was most of every frame while scrolling (W1-P014).
     * The selected, lifted and trimmed items are always drawn: their drawing also says where they are.
     */
    private boolean offScreen(@NonNull TimedItem item, long totalMs, @NonNull TimeToX timeToX) {
        if (lastWidthPx <= 0f) return false;
        float room = OUT_OF_SIGHT_DP * density;
        float x0 = timeToX.map(item.getTimelineStartMs());
        if (x0 > lastHScrollOffsetPx + lastWidthPx + room) return true;
        return Math.max(x0, timeToX.map(item.getTimelineStartMs() + item.getDisplayDurationMs(totalMs)))
                < lastHScrollOffsetPx - room;
    }

    /** A sound off the screen is still read, so its wave is there when it is scrolled to; asked for only until it is. */
    private void readAhead(@NonNull TimedItem item) {
        com.fadcam.ui.faditor.model.AudioClip a = item.getAudioClip();
        if (a == null || tapeProvider == null || tapeRead.contains(item.getId())) return;
        if (tapeProvider.get(a) != null) tapeRead.add(item.getId());
    }

    private final java.util.Set<String> tapeRead = new java.util.HashSet<>();

    /**
     * SPEC_PIP_AUDIO slice D: draw the lane's open audio shelf — each opted-in PiP on this row
     * gets its waveform under its own body, aligned to the SAME x span, so picture and audio
     * read together. No-op unless the drawer is open (empty {@code drawerRect}), so a closed
     * row is untouched. A PiP whose tape is still extracting simply draws the empty shelf —
     * the master drawer behaves the same way.
     */
    private void drawLaneAudioDrawer(@NonNull Canvas canvas, @NonNull RowLayout row,
                                      @NonNull Track t, long totalMs, @NonNull TimeToX timeToX) {
        if (row.drawerRect.isEmpty()) return;
        float top = row.drawerRect.top + 2f * density;
        float bottom = row.drawerRect.bottom - 2f * density;
        if (bottom <= top) return;
        int prevBody = itemPaint.getColor();
        itemPaint.setColor(Studio.SURFACE);
        canvas.drawRoundRect(row.drawerRect, 3f * density, 3f * density, itemPaint);
        itemPaint.setColor(prevBody);
        if (laneTapeProvider == null || tapeStyle == null || tapeRenderer == null) return;
        for (TimedItem item : t.getItems()) {
            com.fadcam.ui.faditor.model.Clip clip = item.getClip();
            if (clip == null || !clip.isOverlayClip() || !clip.isOverlayAudioEnabled()) continue;
            com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache.Shaped tape =
                    laneTapeProvider.get(clip);
            if (offScreen(item, totalMs, timeToX)) continue;
            float x0 = timeToX.map(item.getTimelineStartMs());
            float x1 = Math.max(x0 + 2f * density,
                    timeToX.map(item.getTimelineStartMs() + item.getDisplayDurationMs(totalMs)));
            laneTapeProvider.look(clip, x0, x1, lastHScrollOffsetPx, lastHScrollOffsetPx + lastWidthPx);
            if (tape == null) continue; // still extracting
            tapeRect.set(x0, top, x1, bottom);
            int tapeSave = com.fadcam.ui.faditor.waveform.TapeWaveformRenderer.beginSilenced(
                    canvas, tapeRect, isSilenced(clip, t));
            canvas.clipRect(x0, top, x1, bottom);
            tapeLevel.of(clip, !isSilenced(clip, t));
            tapeRenderer.draw(canvas, tapeRect, tape.raw, tape.tape, tapeStyle,
                    clip.getInPointMs(), Math.max(1, clip.getTrimmedDurationMs()), tapeLevel);
            tapeRenderer.marks(canvas, tapeRect, tape.raw, tapeLevel,
                    clip.getInPointMs(), Math.max(1, clip.getTrimmedDurationMs()));
            if (tape.raw.growing != null) {
                if (unread == null) unread = new cc.joycreator.tape.UnreadStretch(density);
                unread.draw(canvas, tapeRect, tape.raw.growing, clip.getInPointMs(), Math.max(1, clip.getTrimmedDurationMs()),
                        lastHScrollOffsetPx, lastHScrollOffsetPx + lastWidthPx);
            }
            canvas.restoreToCount(tapeSave);
        }
    }

    private final cc.joycreator.tape.TapeLevel tapeLevel = new cc.joycreator.tape.TapeLevel();
    @Nullable private cc.joycreator.tape.UnreadStretch unread;

    /** True if {@code item} is a member of {@code t}'s (ephemeral) item list this frame. */
    private static boolean isItemOnRow(@NonNull TimedItem item, @NonNull Track t) {
        for (TimedItem sib : t.getItems()) {
            if (sib.getId().equals(item.getId())) return true;
        }
        return false;
    }

    /**
     * Draw a single item block (body + label + sprite diamonds + selection/drag outline
     * + trim stripes). Extracted so the SPLIT-ELEMENT single-proxy fix can render the
     * lifted item on its hovered target row (a row it is not yet a member of) with the
     * exact same visuals as an in-place item, guaranteeing one coherent object.
     */
    // ── tape shaders ────────────────────────────────────────────────────────
    // One LinearGradient per (kind, width) rather than one per item per frame. Shader
    // construction compiles a ramp, and a timeline redraws every frame while scrubbing;
    // building one for each visible object each time is a measurable cost for a picture
    // that has not changed.
    private final java.util.HashMap<Long, android.graphics.LinearGradient> tapeShaders =
            new java.util.HashMap<>();

    private void applyTapeShader(@NonNull TimedItem item, @NonNull TrackKind rowKind,
                                 int baseColor, boolean ghosted, boolean lifted,
                                 float x0, float x1) {
        float w = x1 - x0;
        if (ghosted || w < 3f * density) {
            // A sliver has no room for a ramp and would just read as a random flat colour
            // sampled from somewhere in the middle of it. Ghosts stay flat because the
            // whole point of a ghost is that it recedes.
            itemPaint.setShader(null);
            return;
        }
        TrackKind kind = ObjectPalette.payloadKindOf(item, rowKind);
        // Per ITEM, not per kind: a rigged image is kind IMAGE but wears the Avatar ramp.
        boolean rigged = ObjectPalette.isRigged(item);
        int[] g = ObjectPalette.gradientForItem(item, rowKind);
        int a = android.graphics.Color.alpha(baseColor);
        int c0 = ObjectPalette.withAlpha(g[0], a);
        int c1 = ObjectPalette.withAlpha(g[1], a);
        if (lifted) { c0 = brighten(c0); c1 = brighten(c1); }

        // Quantise the width so a clip being dragged does not rebuild its shader on every
        // pixel of movement; 8dp buckets are far finer than the eye can resolve on a ramp.
        //
        // The rig bit is load-bearing. The key used to be the KIND alone, and a rigged image
        // and a plain one are the same kind — so without it, whichever was drawn first would
        // fill the cache and the other would be handed its shader, and pinning an image would
        // appear to do nothing to its colour for as long as the cache lived.
        long key = ((long) kind.ordinal() << 40)
                | ((long) (rigged ? 1 : 0) << 39)
                | ((long) Math.round(w / (8f * density)) << 8)
                | (lifted ? 2 : 0) | (a >>> 4);
        android.graphics.LinearGradient sh = tapeShaders.get(key);
        if (sh == null) {
            sh = new android.graphics.LinearGradient(0f, 0f, Math.max(1f, w), 0f,
                    c0, c1, android.graphics.Shader.TileMode.CLAMP);
            if (tapeShaders.size() > 96) tapeShaders.clear();   // bounded; cheap to refill
            tapeShaders.put(key, sh);
        }
        // The shader is built in item-local space, so it has to be slid to where the item
        // actually is. Without this every tape would show the same slice of the ramp
        // regardless of where it sits on the timeline.
        shaderShift.setTranslate(x0, 0f);
        sh.setLocalMatrix(shaderShift);
        itemPaint.setShader(sh);
    }

    private final android.graphics.Matrix shaderShift = new android.graphics.Matrix();

    // ── WHERE THE SELECTED OBJECT SITS ──────────────────────────────────────
    // The slice preview on the playhead has to span exactly the selected object's rows
    // and nothing else, and only the draw pass knows where that is — rows are laid out
    // from collapse state, band membership and scroll, none of which is stored as a rect.
    //
    // So the pass records it as it goes. Cleared before every frame; read afterwards by
    // the timeline when it draws the playhead, which happens later in the same onDraw.
    private float selSpanTop = Float.NaN, selSpanBot = Float.NaN;

    /** Call at the start of a frame, before any rows are drawn. */
    public void clearSelectionSpan() { selSpanTop = Float.NaN; selSpanBot = Float.NaN; }

    /** True once a selected object has been drawn this frame. */
    public boolean hasSelectionSpan() { return !Float.isNaN(selSpanTop); }

    public float selectionSpanTop() { return selSpanTop; }
    public float selectionSpanBottom() { return selSpanBot; }


    private void drawItemBody(@NonNull Canvas canvas, @NonNull TimedItem item,
                               @NonNull TrackKind rowKind, int baseColor, boolean ghosted,
                               boolean lifted, float top, float bottom, float centerY,
                               long totalMs, @NonNull TimeToX timeToX,
                               @Nullable String selectedItemId) {
        float x0 = timeToX.map(item.getTimelineStartMs());
        long dur = item.getDisplayDurationMs(totalMs);
        // Draw floor 2dp (was 6dp): short clips must not RENDER wider than their
        // true length — a floored bar overlapped its bookend neighbor and read as
        // "the preview is longer than the clip" (feedback 2026-07-03am). Hit-testing
        // keeps a wider grab floor; forgiving hit > honest hit, but drawing must be
        // honest.
        float x1 = Math.max(x0 + 2f * density, timeToX.map(item.getTimelineStartMs() + dur));
        if (lifted) {
            // Picked-up-for-move "lift": a soft drop shadow just below/right + a
            // brightened, slightly inflated body so it visibly rises off the row
            // (PLAN TARGET CONTRACT: "haptic + a visible lift"). Drawn before the
            // body so the shadow sits under it.
            itemPaint.setColor(Studio.alpha(Studio.GROUND, 0x66));
            float sh = 2f * density;
            canvas.drawRoundRect(x0 + sh, top + sh, x1 + sh, bottom + sh,
                    3f * density, 3f * density, itemPaint);
        }
        // ── THE TAPE IS A GRADIENT ──────────────────────────────────────────
        // A flat bar is the single most "default" thing a timeline can draw. The same bar
        // with its own two-stop gradient reads as a MATERIAL — a strip of something —
        // which is what a clip on a timeline is pretending to be.
        //
        // The shader runs along the item, not across it, so a long clip shows the whole
        // sweep and a short one shows a slice of it. That means length itself carries a
        // little information: two clips of the same kind are obviously the same family,
        // and the longer one is obviously longer even at a glance.
        itemPaint.setColor(ghosted ? COLOR_ITEM_HIDDEN : (lifted ? brighten(baseColor) : baseColor));
        applyTapeShader(item, rowKind, baseColor, ghosted, lifted, x0, x1);
        int[] waveform = (item.getAudioClip() != null) ? item.getAudioClip().getWaveform() : null;
        // AV2 quad-band tape: the richest audio representation, drawn in a dark contained body.
        // Falls through to the W2/legacy bars while its lazy extraction is still in flight.
        com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache.Shaped tape = null;
        if (item.getAudioClip() != null && tapeProvider != null && tapeStyle != null
                && tapeRenderer != null && !ghosted) {
            tapeProvider.look(item.getAudioClip(), x0, x1, lastHScrollOffsetPx, lastHScrollOffsetPx + lastWidthPx);
            tape = tapeProvider.get(item.getAudioClip());
        }
        // W2 HD zoom tier: when zoomed in far enough and the span-limited high-density
        // extraction has landed, draw from it instead of the legacy fixed-800 samples —
        // same aqua bars, but word/onset-level detail resolves. Falls back to the legacy
        // int[] (instant, persisted) until the extraction is ready.
        com.fadcam.ui.faditor.model.WaveformData hdWave = null;
        if (tape == null && item.getAudioClip() != null && hdWaveformProvider != null) {
            long clipDurMs = Math.max(1, item.getAudioClip().getSourceSpanMs());   // STU-8p: px per SOURCE second
            float pxPerSec = (x1 - x0) / (clipDurMs / 1000f);
            hdWave = hdWaveformProvider.get(item.getAudioClip(), pxPerSec);
        }
        if (tape != null) {
            if (lifted) {
                float grow = 1.5f * density;
                canvas.drawRoundRect(x0 - grow, top - grow, x1 + grow, bottom + grow,
                        3f * density, 3f * density, itemPaint);
            }
            // Dark contained body (prototype background), then the tape bands on top.
            // setColor does NOT clear a shader, so this dark backing would come out as the
            // tape's own gradient if the shader were left attached — a solid fill silently
            // turning into whatever was drawn last is the classic shared-Paint bug.
            int prevBody = itemPaint.getColor();
            android.graphics.Shader prevShader = itemPaint.getShader();
            itemPaint.setShader(null);
            itemPaint.setColor(Studio.SURFACE);
            canvas.drawRoundRect(x0, top, x1, bottom, 3f * density, 3f * density, itemPaint);
            itemPaint.setColor(prevBody);
            itemPaint.setShader(prevShader);
            tapeRect.set(x0, top, x1, bottom);
            long inMs = item.getAudioClip().getInPointMs();
            long durMs = Math.max(1, item.getAudioClip().getSourceSpanMs());   // STU-8p: the source stretch drawn across the body
            int tapeSave = com.fadcam.ui.faditor.waveform.TapeWaveformRenderer.beginSilenced(
                    canvas, tapeRect, isSilenced(item.getAudioClip(), bodyRowTrack));
            canvas.clipRect(x0, top, x1, bottom);
            // A3: blit cached bitmap tiles (bakes on demand) instead of full vector draw every
            // frame; falls back to direct vector draw if the tile cache is absent.
            // F2d (PERF_SPEC_LONGFILE_20260718): pass the visible content window so only
            // on-screen tiles bake/blit — item bodies are laid out in the god view's
            // scroll-translated content space, so the viewport is [hScroll, hScroll + width].
            if (tapeTileCache != null) {
                tapeTileCache.forSound(item.getAudioClip(), !isSilenced(item.getAudioClip(), bodyRowTrack)).draw(canvas, tapeRect, tape.raw, tape.tape, tape.serial, tapeStyle,
                        inMs, durMs, item.getAudioClip().getId(),
                        lastHScrollOffsetPx, lastHScrollOffsetPx + lastWidthPx);
            } else {
                tapeRenderer.draw(canvas, tapeRect, tape.raw, tape.tape, tapeStyle, inMs, durMs);
            }
            canvas.restoreToCount(tapeSave);
            // AV3: captions live INSIDE the audio track, along the bottom — only on an
            // expanded (tall) row, for a caption-enabled audio clip.
            if (item.getAudioClip().isCaptionsEnabled() && (bottom - top) > 40f * density) {
                drawAudioCaptionRibbon(canvas, x0, top, x1, bottom, item.getAudioClip());
            }
        } else if (hdWave != null || waveform != null) {
            if (lifted) {
                float grow = 1.5f * density;
                canvas.drawRoundRect(x0 - grow, top - grow, x1 + grow, bottom + grow,
                        3f * density, 3f * density, itemPaint);
            }
            tapeRect.set(x0, top, x1, bottom);
            int waveSave = com.fadcam.ui.faditor.waveform.TapeWaveformRenderer.beginSilenced(
                    canvas, tapeRect, isSilenced(item.getAudioClip(), bodyRowTrack));
            if (hdWave != null) {
                drawHdAudioWaveform(canvas, hdWave, item.getAudioClip(), x0, top, x1, bottom,
                        ghosted);
            } else {
                drawAudioWaveform(canvas, waveform, x0, top, x1, bottom, baseColor, ghosted);
            }
            canvas.restoreToCount(waveSave);
        } else {
            if (lifted) {
                float grow = 1.5f * density;
                canvas.drawRoundRect(x0 - grow, top - grow, x1 + grow, bottom + grow,
                        3f * density, 3f * density, itemPaint);
            } else {
                canvas.drawRoundRect(x0, top, x1, bottom, 3f * density, 3f * density, itemPaint);
            }
        }
        // §2 item preview images (video filmstrip / image thumb / sprite cells) over the
        // plain body — cache-served, viewport-culled, no decode/alloc on this draw path.
        lastArtRightPx = Float.NaN;   // this item's own art only; see the field's javadoc
        drawItemPreviews(canvas, item, x0, x1, top, bottom, timeToX, rowKind);
        // AUDIO volume-automation envelope (audio consolidation 2026-07-07): keep the blue
        // rubber-band + keyframe dots on the unified audio rows (legacy drawAudioTrack port).
        // Drawn for EVERY audio clip, not only keyframed ones. Gating this on
        // hasVolumeKeyframes() meant moving the volume slider produced no visible change
        // whatsoever — the clip just got quieter with nothing on screen to say so, and there
        // was no rubber-band to grab in order to MAKE the first keyframe. The flat line at the
        // clip's level is both the readout and the affordance.
        if (item.getAudioClip() != null && !ghosted) {
            drawVolumeEnvelope(canvas, item.getAudioClip(), x0, top, x1, bottom);
        }
        // C4 §3: opacity-only rubber-band for overlay/sprite item blocks — over a subtle
        // scrim so it stays legible on top of the §2 preview thumbnails/filmstrips.
        drawItemOpacityEnvelope(canvas, item, x0, top, x1, bottom, timeToX, ghosted);
        // CAPTION per-keyframe style segments (layers-UX Slice B): overdraw the amber base bar
        // with each keyframe region's active-style colour, mirroring the old drawLayers caption
        // branch so keyframed captions keep their colour segments in the consolidated renderer.
        if (item.getCaptionSpan() != null && !ghosted) {
            com.fadcam.ui.faditor.model.Clip clip = item.getCaptionSpan().getClip();
            com.fadcam.ui.faditor.model.Clip.CaptionBinding binding = item.getCaptionSpan().getBinding();
            boolean isFirstBinding = binding == null || item.getCaptionSpan().getBindingIndex() == 0;
            String bindingStyleId = binding != null ? binding.styleId : clip.getCaptionStyleId();
            if (isFirstBinding && clip.hasCaptionStyleKeyframes()) {
                long startMs = item.getTimelineStartMs();
                long endMs = startMs + dur;
                canvas.save();
                canvas.clipRect(x0, top, x1, bottom);
                long segLeftMs = startMs;
                String styleId = clip.captionStyleAtClipMs(0);
                for (com.fadcam.ui.faditor.model.Clip.CaptionStyleKeyframe kf
                        : clip.getCaptionStyleKeyframes()) {
                    long segRightMs = Math.min(startMs + kf.timeMs, endMs);
                    float sx0 = timeToX.map(segLeftMs);
                    float sx1 = timeToX.map(segRightMs);
                    if (sx1 > sx0) {
                        int c = com.fadcam.ui.faditor.transcript.CaptionStyle.byId(styleId).activeColor;
                        itemPaint.setColor(Studio.alpha(Studio.GROUND, 0xDD) | (c & 0x00FFFFFF));
                        canvas.drawRect(sx0, top, sx1, bottom, itemPaint);
                    }
                    segLeftMs = segRightMs;
                    styleId = kf.styleId;
                }
                if (segLeftMs < endMs) {
                    float sx0 = timeToX.map(segLeftMs);
                    int c = com.fadcam.ui.faditor.transcript.CaptionStyle.byId(styleId).activeColor;
                    itemPaint.setColor(Studio.alpha(Studio.GROUND, 0xDD) | (c & 0x00FFFFFF));
                    canvas.drawRect(sx0, top, x1, bottom, itemPaint);
                }
                canvas.restore();
            } else {
                // UNKEYFRAMED or non-first binding: solid colour from the binding's style.
                int c = com.fadcam.ui.faditor.transcript.CaptionStyle.byId(bindingStyleId).activeColor;
                itemPaint.setColor(Studio.alpha(Studio.GROUND, 0xDD) | (c & 0x00FFFFFF));
                canvas.drawRoundRect(x0, top, x1, bottom, 3f * density, 3f * density, itemPaint);
            }
        }
        String label = labelFor(item);
        if (label != null && !label.isEmpty()) {
            canvas.save();
            canvas.clipRect(x0, top, x1, bottom);
            itemLabelPaint.setColor(ghosted ? Studio.alpha(Studio.INK, 0x88) : Studio.INK);
            // §3 pinned-scroll for labels (JoyRaptor 2026-07-18): when the item start scrolls
            // off-screen left, the label RIDES the left viewport edge exactly like the
            // image thumb (drawPinnedThumb) — so a long text item stays identifiable
            // while its body spans the screen; it parks at the right end as it leaves.
            float pad = 5f * density;
            // JoyRaptor 2026-08-05: the label used to start at x0 + pad, which sat directly ON
            // TOP of the kind badge drawn just below (T-in-a-box under "Text", the bars
            // under "VIZ", …). When the badge is drawn, the label's LEFT bound clears it
            // instead; the pinned-scroll bound is untouched, because once the item start
            // scrolls off-screen the badge has gone with it and only the label is left.
            // With no badge under it, an image or sprite label starts at the normal pad
            // rather than reserving a badge-width gutter it no longer needs.
            float leftBound = x0 + (kindBadgeVisible(x0, x1, payloadKindOf(item, rowKind))
                    ? KIND_BADGE_LABEL_INSET_DP * density : pad);
            // STU-8s: the person's own name is cut with an ellipsis to the room this tape has
            // (the clip above still guards the edge); a kind's own label is drawn as it always was.
            String own = ownNameOf(item);
            if (own != null) {
                float room = x1 - pad - Math.max(leftBound, Float.isNaN(lastArtRightPx)
                        ? Float.NEGATIVE_INFINITY : lastArtRightPx + pad);
                int fit = Math.max(0, (int) (room / Math.max(1f, itemLabelPaint.measureText("n"))));
                label = com.fadcam.ui.faditor.timeline.TapeLabel.show(own, label, fit);
                while (fit > 0 && itemLabelPaint.measureText(label) > room) {
                    label = com.fadcam.ui.faditor.timeline.TapeLabel.show(own, label, --fit);
                }
            }
            float labelW = itemLabelPaint.measureText(label);
            float viewLeft = lastHScrollOffsetPx + HEADER_WIDTH_DP * density;
            // Clear this item's head artwork, at rest AND while it is pinned to the viewport
            // edge. Both bounds move, because both the art and the label ride that edge.
            float artRight = Float.isNaN(lastArtRightPx) ? Float.NEGATIVE_INFINITY
                    : lastArtRightPx + pad;
            float pinnedX = Math.max(viewLeft + pad, artRight);
            float labelX = Math.max(Math.max(leftBound, artRight),
                    Math.min(pinnedX, x1 - labelW - pad));
            canvas.drawText(label, labelX,
                    centerY + itemLabelPaint.getTextSize() / 3f, itemLabelPaint);
            canvas.restore();
        }
        // JoyRaptor 2026-07-19 (neutral substrate): the KIND badge belongs to the OBJECT,
        // not the lane — small glyph at the item's left inside edge, payload-derived
        // so it stays correct when any-object-on-any-lane lands. Skipped on slivers.
        TrackKind badgeKind = payloadKindOf(item, rowKind);
        if (kindBadgeVisible(x0, x1, badgeKind)) {
            drawKindBadge(canvas, x0 + KIND_BADGE_INSET_DP * density,
                    (top + bottom) / 2f, badgeKind);
        }

        // G9c: chain badge on linked items (visual only — unlink lives in the object
        // drawer / batch menu). Two interlocked stroke rings at the top-right corner,
        // the purple link-family color; skipped on slivers.
        if (linkedItemIds.contains(item.getId()) && x1 - x0 > 26f * density) {
            linkBadgePaint.setColor(ghosted ? Studio.alpha(Studio.ROOM_AVATAR_DEEP, 0x66) : Studio.ROOM_AVATAR_DEEP);
            LinkBadge.draw(canvas, linkBadgePaint, x1, top, density);
        }

        // Frame-swap diamonds for sprite items (S5)
        if (item.getSprite() != null) {
            float cy = centerY;
            float r = 4f * density;
            int diamondColor = ghosted ? Studio.alpha(Studio.INK, 0x66) : Studio.alpha(Studio.INK, 0xE6);
            spriteDiamondPaint.setColor(diamondColor);
            for (FrameTrack.Key k : item.getSprite().getFrameTrack().keys()) {
                float dx = timeToX.map(item.getTimelineStartMs() + k.timeMs);
                if (dx < x0 + 3f || dx > x1 - 3f) continue;
                spriteDiamondPath.rewind();
                spriteDiamondPath.moveTo(dx, cy - r);
                spriteDiamondPath.lineTo(dx + r, cy);
                spriteDiamondPath.lineTo(dx, cy + r);
                spriteDiamondPath.lineTo(dx - r, cy);
                spriteDiamondPath.close();
                canvas.drawPath(spriteDiamondPath, spriteDiamondPaint);
            }
        }
        // C4 §1: consolidated property-keyframe diamonds (green, below the row midline) —
        // drawn AFTER the white frame-swap diamonds so both stay distinct on a sprite row.
        drawItemKeyframeDiamonds(canvas, item, x0, x1, top, bottom, centerY, timeToX, ghosted);
        drawSoundKeys(canvas, item, x0, x1, top, bottom, timeToX, ghosted);
        // SPEC_20260915_PUPPET_UI §01 — a puppet's performance, on the same tape and BELOW the
        // ordinary diamonds so a rigged image that also has position keys still reads.
        drawPuppetMarks(canvas, item, x0, x1, top, bottom, centerY, timeToX, ghosted);
        // Caption style keyframe diamonds (layers-UX Slice B) — mirrors the sprite block above so
        // caption style keys stay visible in the consolidated renderer.
        if (item.getCaptionSpan() != null) {
            com.fadcam.ui.faditor.model.Clip clip = item.getCaptionSpan().getClip();
            if (clip.hasCaptionStyleKeyframes()) {
                float cy = centerY;
                float r = 4f * density;
                spriteDiamondPaint.setColor(ghosted ? Studio.alpha(Studio.INK, 0x66) : Studio.alpha(Studio.INK, 0xE6));
                for (com.fadcam.ui.faditor.model.Clip.CaptionStyleKeyframe kf
                        : clip.getCaptionStyleKeyframes()) {
                    float dx = timeToX.map(item.getTimelineStartMs() + kf.timeMs);
                    if (dx < x0 + 3f || dx > x1 - 3f) continue;
                    spriteDiamondPath.rewind();
                    spriteDiamondPath.moveTo(dx, cy - r);
                    spriteDiamondPath.lineTo(dx + r, cy);
                    spriteDiamondPath.lineTo(dx, cy + r);
                    spriteDiamondPath.lineTo(dx - r, cy);
                    spriteDiamondPath.close();
                    canvas.drawPath(spriteDiamondPath, spriteDiamondPaint);
                }
            }
        }
        // Stage 2 (PLAN §6): tap-select a row item → draw a clear selection state —
        // a brightened stroke in the item's OWN color family (not a generic white
        // ring), so the family reads at a glance (purple selection on a purple
        // TEXT item, aqua on an AUDIO item, etc.), plus small trim-handle end caps
        // mirroring the exact zones hitTestItem already hit-tests for a selected
        // item (ITEM_HANDLE_HALF_WIDTH_DP) — those zones were already live/
        // draggable; this just makes them visible instead of an invisible hot zone.
        // FADE_KNOBS §2.2: dark veil always when fade>0 (readout at glance), knob only when selected (§2.1)
        drawFadeVeils(canvas, item, x0, top, x1, bottom, baseColor, totalMs, timeToX);
        if (lifted) {
            // S3: while lifted, the drag-state outline is the ONLY outline — the
            // generic near-white selection stroke is suppressed (it was the WHITE
            // the user reported where purple was expected).
            drawDragStateOutline(canvas, x0, top, x1, bottom, baseColor);
        } else if (selectedItemId != null && selectedItemId.equals(item.getId())) {
            // Captions are clip-owned (no delete semantics) — no trash badge.
            drawItemSelection(canvas, x0, top, x1, bottom, baseColor,
                    item.getCaptionSpan() == null);
            if (tape != null && tapeTileCache != null) {   // the outline lies on the red caps: once more, just inside it
                float in = SELECTION_STROKE_DP * density;
                tapeRect.set(x0, top + in, x1, bottom - in);
                canvas.save();
                canvas.clipRect(tapeRect);
                tapeTileCache.forSound(item.getAudioClip(), !isSilenced(item.getAudioClip(), bodyRowTrack)).marks(canvas, tapeRect, tape.raw,
                        item.getAudioClip().getInPointMs(), Math.max(1, item.getAudioClip().getSourceSpanMs()));
                canvas.restore();
            }
            drawSequenceResizeModeHandles(canvas, item, x0, top, x1, bottom);
            if (hasFadeHost(item)) drawFadeKnobs(canvas, item, x0, top, x1, bottom, baseColor, totalMs, timeToX);
        }
        if (item.getAudioClip() != null && item.getAudioClip().hasRemovedSpans()) {
            drawAudioStruckTape(canvas, item, x0, top, x1, bottom, timeToX);
        }
        if (trimmingItemId != null && trimmingItemId.equals(item.getId())) {
            drawTrimStripes(canvas, x0, top, x1, bottom);
            drawLandingSeam(canvas, trimmingLeftEdge ? x0 : x1, top, bottom);
        }
        // Right-to-left from the trash roundel: pass-through first, then FX. Counted rather
        // than positioned by literal, so the FX mark does not sit on top of the finger badge
        // on an object that has both.
        int slot = 0;
        if (drawPassThroughBadge(canvas, item, x0, top, x1, bottom, slot)) slot++;
        drawFxBadge(canvas, item, x0, top, x1, bottom, slot);
        // Remember where this object is, if it is the selected one. Union rather than
        // assignment: a linked object can occupy more than one row, and the slice preview
        // should cover all of what would be cut.
        if (selectedItemId != null && selectedItemId.equals(item.getId())) {
            selSpanTop = Float.isNaN(selSpanTop) ? top : Math.min(selSpanTop, top);
            selSpanBot = Float.isNaN(selSpanBot) ? bottom : Math.max(selSpanBot, bottom);
        }

        // The shader must not outlive this object. itemPaint is shared with the chain
        // badges, the sprite diamonds and the caption bindings below, and every one of
        // them sets a COLOUR and expects a flat fill.
        itemPaint.setShader(null);
    }

    /**
     * A small <b>fx</b> roundel on any object carrying its own live effect stack.
     *
     * <p>Effects were completely invisible from the timeline: the only way to know an object had
     * any was to select it and open the drawer. On a project with a dozen objects that turns
     * "which one is doing that?" into a search. Drawn whenever the stack RENDERS something, so a
     * fully bypassed stack does not claim credit for a frame it is not changing.</p>
     */
    private void drawFxBadge(@NonNull Canvas canvas, @NonNull TimedItem item,
                             float x0, float top, float x1, float bottom, int slot) {
        boolean has;
        if (item.getClip() != null) has = item.getClip().hasActiveFx();
        else if (item.getTextOverlay() != null) has = item.getTextOverlay().hasActiveFx();
        else if (item.getAdjustment() != null) has = item.getAdjustment().rendersAnything();
        else has = false;
        if (!has) return;

        float r = DELETE_BADGE_RADIUS_DP * density;
        float cx = badgeSlotCx(x0, x1, slot, r);
        if (Float.isNaN(cx) || cx - r < x0) return;
        float cy = (top + bottom) / 2f;

        int prevColor = itemSelectionPaint.getColor();
        Paint.Style prevStyle = itemSelectionPaint.getStyle();
        itemSelectionPaint.setStyle(Paint.Style.FILL);
        itemSelectionPaint.setColor(com.fadcam.ui.faditor.Studio.alpha(com.fadcam.ui.faditor.Studio.RAISED, 0xDD));
        canvas.drawCircle(cx, cy, r, itemSelectionPaint);
        if (fxBadgePaint == null) {
            fxBadgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            fxBadgePaint.setColor(Studio.GUIDE);   // the app's purple accent, as the FX tool uses
            fxBadgePaint.setTextAlign(Paint.Align.CENTER);
            fxBadgePaint.setTypeface(android.graphics.Typeface.create(
                    android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
        }
        fxBadgePaint.setTextSize(r * 1.15f);
        // Baseline nudge rather than centre-y: text sits on its baseline, so drawing at cy
        // would hang the glyphs below the middle of the roundel.
        canvas.drawText("fx", cx, cy + r * 0.42f, fxBadgePaint);
        itemSelectionPaint.setColor(prevColor);
        itemSelectionPaint.setStyle(prevStyle);
    }

    @Nullable private Paint fxBadgePaint;

    /** Centre-x of the {@code slot}-th badge counting left from the trash roundel. */
    private float badgeSlotCx(float x0, float x1, int slot, float r) {
        float trashCx = deleteBadgeCx(x0, x1);
        float first = Float.isNaN(trashCx) ? x1 - r - 2f * density : trashCx - (2.4f * r);
        return first - slot * (2.4f * r);
    }

    /**
     * The finger-with-a-slash badge on an object whose taps pass through in the preview.
     *
     * <p>Drawn WHENEVER the flag is on, not only when the item is selected. The point of the
     * badge is to answer "why can't I grab that thing on the canvas" at a glance, and a state
     * you can only see after selecting the object is no use for a question you ask about an
     * object you cannot select.</p>
     *
     * <p>Sits just left of where the trash roundel goes, so the two never overlap on a selected
     * row, and pins to the viewport edge the same way the trash does.</p>
     */
    private boolean drawPassThroughBadge(@NonNull Canvas canvas, @NonNull TimedItem item,
                                         float x0, float top, float x1, float bottom, int slot) {
        com.fadcam.ui.faditor.model.Clip c = item.getClip();
        if (c == null || !c.isPassThrough()) return false;
        float r = DELETE_BADGE_RADIUS_DP * density;
        float cx = badgeSlotCx(x0, x1, slot, r);
        if (cx - r < x0) return false;                 // no room without covering the body
        float cy = (top + bottom) / 2f;

        int prevColor = itemSelectionPaint.getColor();
        Paint.Style prevStyle = itemSelectionPaint.getStyle();
        float prevW = itemSelectionPaint.getStrokeWidth();
        itemSelectionPaint.setStyle(Paint.Style.FILL);
        itemSelectionPaint.setColor(com.fadcam.ui.faditor.Studio.alpha(com.fadcam.ui.faditor.Studio.RAISED, 0xDD));
        canvas.drawCircle(cx, cy, r, itemSelectionPaint);
        itemSelectionPaint.setStyle(Paint.Style.STROKE);
        itemSelectionPaint.setStrokeWidth(1.2f * density);
        itemSelectionPaint.setColor(Studio.INK);
        // A finger pressing a surface: a stem, and the line it stops against.
        canvas.drawLine(cx, cy - 0.55f * r, cx, cy + 0.15f * r, itemSelectionPaint);
        canvas.drawLine(cx - 0.5f * r, cy + 0.45f * r, cx + 0.5f * r, cy + 0.45f * r,
                itemSelectionPaint);
        // ...and the slash that says it is not catching anything.
        canvas.drawLine(cx - 0.6f * r, cy - 0.6f * r, cx + 0.6f * r, cy + 0.6f * r,
                itemSelectionPaint);
        itemSelectionPaint.setStrokeWidth(prevW);
        itemSelectionPaint.setColor(prevColor);
        itemSelectionPaint.setStyle(prevStyle);
        return true;
    }

    /** Paints for the audio volume-automation envelope (ported legacy drawAudioTrack visual). */
    private final Paint volEnvLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint volEnvDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean volEnvPaintsInit;

    /**
     * Blue volume-automation envelope (rubber-band line, keyframe-to-keyframe) on an AUDIO
     * item body — ported 1:1 from the legacy {@code EditorTimelineView#drawAudioTrack} so the
     * unified audio rows keep the volume-keyframe visual (audio consolidation 2026-07-07).
     * x = clip-local time across the item block; y maps gain 0..2 (bottom..top), 100% at mid.
     */
    private void drawVolumeEnvelope(@NonNull Canvas canvas,
                                     @NonNull com.fadcam.ui.faditor.model.AudioClip ac,
                                     float x0, float top, float x1, float bottom) {
        if (!volEnvPaintsInit) {
            volEnvPaintsInit = true;
            volEnvLinePaint.setColor(Studio.ARMED); // light blue
            volEnvLinePaint.setStyle(Paint.Style.STROKE);
            volEnvLinePaint.setStrokeWidth(1.6f * density);
            volEnvLinePaint.setStrokeJoin(Paint.Join.ROUND);
            volEnvDotPaint.setColor(Studio.ARMED);
            volEnvDotPaint.setStyle(Paint.Style.FILL);
        }
        java.util.List<com.fadcam.ui.faditor.model.AudioClip.VolumeKeyframe> kfs =
                ac.getVolumeKeyframes();
        // NOTE: an empty keyframe list is NOT an early return any more — see the flat-line
        // branch below, which is the whole point of drawing this for unautomated clips.
        long dur = Math.max(1, ac.getTrimmedDurationMs());
        float w = x1 - x0;
        float h = bottom - top;
        canvas.save();
        canvas.clipRect(x0, top, x1, bottom);
        if (kfs.isEmpty()) {
            // No automation yet: one flat line at the clip's own level. This is what makes a
            // volume change VISIBLE, and it is the line the user grabs to place a first
            // keyframe. Same 0..2 vertical scale as the keyframed path below, so the line does
            // not jump the moment a keyframe is added.
            float gFrac = Math.max(0f, Math.min(1f, ac.getVolumeLevel() / 2.0f));
            float y = bottom - gFrac * h;
            canvas.drawLine(x0, y, x1, y, volEnvLinePaint);
            canvas.restore();
            return;
        }
        float prevX = 0f, prevY = 0f;
        for (int k = 0; k < kfs.size(); k++) {
            com.fadcam.ui.faditor.model.AudioClip.VolumeKeyframe kf = kfs.get(k);
            float fx = Math.max(0f, Math.min(1f, kf.timeMs / (float) dur));
            float x = x0 + fx * w;
            // B1.Q: stored values are MULTIPLIERS over volumeLevel — draw the FINAL gain
            // so a boosted clip's envelope still rides high on the tape.
            float finalGain = kf.volume * ac.getVolumeLevel();
            float gFrac = Math.max(0f, Math.min(1f, finalGain / 2.0f));
            float y = bottom - gFrac * h;
            if (k == 0) {
                canvas.drawLine(x0, y, x, y, volEnvLinePaint); // flat hold from clip start
            } else {
                canvas.drawLine(prevX, prevY, x, y, volEnvLinePaint);
            }
            if (k == kfs.size() - 1) {
                canvas.drawLine(x, y, x1, y, volEnvLinePaint); // flat hold to clip end
            }
            canvas.drawCircle(x, y, 2.6f * density, volEnvDotPaint);
            if (ac.getId().equals(grabbedVolumeKeyClipId) && k == grabbedVolumeKeyIndex) {
                // Grabbed: a bigger dot inside a white ring, so the finger's target is obvious.
                canvas.drawCircle(x, y, 5f * density, volEnvDotPaint);
                volEnvRingPaint.setStyle(Paint.Style.STROKE);
                volEnvRingPaint.setStrokeWidth(1.5f * density);
                volEnvRingPaint.setColor(Studio.INK);
                canvas.drawCircle(x, y, 7.5f * density, volEnvRingPaint);
            }
            prevX = x;
            prevY = y;
        }
        canvas.restore();
    }

    // ── Volume keyframe drag on the tape (owner 2026-12-13: "I can't tap to adjust a
    //    volume keyframe's timing on the tape") ───────────────────────────────────────
    private final Paint volEnvRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    @Nullable private String grabbedVolumeKeyClipId;
    private int grabbedVolumeKeyIndex = -1;

    /** Show (or clear, with null) the grabbed state on one audio clip's volume key. */
    public void setGrabbedVolumeKey(@Nullable String audioClipId, int index) {
        grabbedVolumeKeyClipId = audioClipId;
        grabbedVolumeKeyIndex = index;
    }

    public float getDensity() { return density; }

    /** Finger reach around a volume dot: a 28dp box, well over the ~24dp a finger needs. */
    private static final float VOLUME_KEY_HIT_HALF_DP = 14f;

    /**
     * Index of the volume keyframe of {@code item}'s audio clip under the finger, or -1.
     * Same geometry {@link #drawVolumeEnvelope} draws with (expanded row, item body inset
     * 3dp, x by clip-local time over the trimmed span, y by FINAL gain 0..2), so what you
     * see is what you grab. Nearest dot wins when two sit close together.
     */
    public int hitTestVolumeKey(@NonNull TimedItem item, float x, float y, float topPx,
                                long totalMs, @NonNull TimeToX timeToX) {
        com.fadcam.ui.faditor.model.AudioClip ac = item.getAudioClip();
        if (ac == null || ac.getVolumeKeyframes().isEmpty()) return -1;
        RowLayout row = rowOfItem(item);
        if (row == null || row.track.isCollapsed()) return -1;
        float localY = bandLocalY(row, y, topPx);
        if (Float.isNaN(localY)) return -1;
        float top = row.bodyRect.top + 3f * density;
        float bottom = row.itemsBottom() - 3f * density;
        float h = bottom - top;
        if (h <= 0f) return -1;
        float x0 = timeToX.map(item.getTimelineStartMs());
        float x1 = Math.max(x0 + 2f * density,
                timeToX.map(item.getTimelineStartMs() + item.getDisplayDurationMs(totalMs)));
        long dur = Math.max(1, ac.getTrimmedDurationMs());
        float half = VOLUME_KEY_HIT_HALF_DP * density;
        java.util.List<com.fadcam.ui.faditor.model.AudioClip.VolumeKeyframe> kfs = ac.getVolumeKeyframes();
        int best = -1;
        float bestD = Float.MAX_VALUE;
        for (int k = 0; k < kfs.size(); k++) {
            com.fadcam.ui.faditor.model.AudioClip.VolumeKeyframe kf = kfs.get(k);
            float kx = x0 + Math.max(0f, Math.min(1f, kf.timeMs / (float) dur)) * (x1 - x0);
            float g = Math.max(0f, Math.min(1f, kf.volume * ac.getVolumeLevel() / 2.0f));
            float ky = bottom - g * h;
            float dx = Math.abs(x - kx), dy = Math.abs(localY - ky);
            if (dx > half || dy > half) continue;
            float d = dx * dx + dy * dy;
            if (d < bestD) { bestD = d; best = k; }
        }
        return best;
    }

    /** Height in px of the envelope's 0..2 gain span on {@code item}'s row, or 0. */
    public float volumeEnvelopeHeightPx(@NonNull TimedItem item) {
        RowLayout row = rowOfItem(item);
        if (row == null) return 0f;
        return Math.max(0f, (row.itemsBottom() - 3f * density) - (row.bodyRect.top + 3f * density));
    }

    @Nullable
    private RowLayout rowOfItem(@NonNull TimedItem item) {
        for (RowLayout row : rows) {
            if (isItemOnRow(item, row.track)) return row;
        }
        return null;
    }

    // ── C4: general keyframe visuals for overlay/sprite item blocks ──────────────

    /**
     * The general-property {@link KeyframeSet} of an overlay ({@link
     * com.fadcam.ui.faditor.model.TextOverlayItem}, covers image too) or a sprite item;
     * {@code null} for every other payload (they have no X/Y/SCALE/ROTATION/OPACITY track).
     */
    @Nullable
    static KeyframeSet keyframeSetOf(@NonNull TimedItem item) {
        if (item.getTextOverlay() != null) return item.getTextOverlay().getKeyframes();
        if (item.getSprite() != null) return item.getSprite().getKeyframes();
        // PiP (overlay clip). Read from the CLIP, not from TimedItem#getTransform(): the item is
        // a snapshot taken when the rows were last synced, and the first keyframe a user drops
        // CREATES the KeyframeSet — so a snapshot taken before that still holds null and the
        // key would not appear until something unrelated rebuilt the rows.
        if (item.getClip() != null && item.getClip().isOverlayClip()) {
            return item.getClip().getOverlayTransform();
        }
        return null;
    }

    /** The key tracks the row shows as diamonds: {@link RowKeys} (DOC-1t adds a document's own keys). */
    @NonNull
    static List<KeyframeTrack> keyTracksOf(@NonNull TimedItem item) {
        return RowKeys.tracksOf(keyframeSetOf(item), item.getTextOverlay());
    }

    /**
     * Timeline ms of a raw key time from {@link #keyframeSetOf}.
     *
     * <p><b>Two time bases meet here.</b> Text and sprite keys are item-LOCAL, while a PiP's
     * {@code overlayTransform} keys are ABSOLUTE timeline ms — that is the base every reader of
     * it uses ({@code OverlayVideoPreviewView}, {@code PipFrameOverlay}, the menu adapters), so
     * this converts rather than trying to change it. Getting it wrong does not crash: it draws
     * the diamonds at double the offset, which looks like a plausible-but-wrong keyframe time
     * and is the kind of error that survives a screenshot.</p>
     */
    static long keyTimeToTimelineMs(@NonNull TimedItem item, long rawKeyMs) {
        return absoluteKeyTimeBase(item) ? rawKeyMs : item.getTimelineStartMs() + rawKeyMs;
    }

    /** True when this item's key times are ABSOLUTE timeline ms (PiP) rather than item-local. */
    private static boolean absoluteKeyTimeBase(@NonNull TimedItem item) {
        return item.getClip() != null && item.getClip().isOverlayClip();
    }

    /**
     * The earliest key time this item may legally hold, IN ITS OWN BASE — 0 for an item-local
     * track, the item's timeline start for a PiP's absolute one. Used as the floor when the
     * first key of a track is dragged, so a PiP key cannot be shoved back before the clip it
     * belongs to exists.
     */
    public static long earliestLegalKeyTimeMs(@NonNull TimedItem item) {
        return absoluteKeyTimeBase(item) ? item.getTimelineStartMs() : 0L;
    }

    /**
     * Item-LOCAL union of key times across ALL property tracks, merged into
     * {@link #KF_CONSOLIDATE_TOLERANCE_MS} buckets — each bucket is ONE consolidated
     * diamond (a solid diamond = ANY property keyed at that time). Bucket time = the
     * earliest key in the bucket. Empty when the item carries no general keyframes.
     */
    @NonNull
    static List<Long> consolidatedKeyTimesLocal(@NonNull TimedItem item) {
        List<Long> times = new ArrayList<>();
        for (KeyframeTrack t : keyTracksOf(item)) {
            for (Keyframe k : t.keyframes) times.add(k.timeMs);
        }
        if (times.isEmpty()) return Collections.emptyList();
        Collections.sort(times);
        List<Long> buckets = new ArrayList<>();
        long cur = times.get(0);
        buckets.add(cur);
        for (int i = 1; i < times.size(); i++) {
            if (times.get(i) - cur > KF_CONSOLIDATE_TOLERANCE_MS) {
                cur = times.get(i);
                buckets.add(cur);
            }
        }
        return buckets;
    }

    /** Consolidated bucket with representative easing (earliest key in bucket) + preset-owned flag. */
    static final class ConsolidatedKey {
        final long timeMs;
        final Easing easing;
        final boolean presetOwned;
        ConsolidatedKey(long t, Easing e, boolean presetOwned) { timeMs = t; easing = e; this.presetOwned = presetOwned; }
        ConsolidatedKey(long t, Easing e) { this(t, e, false); }
    }

    /** Buckets with easing — single-source family for timeline diamonds (§3 contract). Preset-owned bucket if ANY key in bucket is owned. */
    @NonNull
    static List<ConsolidatedKey> consolidatedKeysWithEasing(@NonNull TimedItem item) {
        // Collect (time, easing, presetOwned) triples — preset true if any track has owned at that time
        List<ConsolidatedKey> all = new ArrayList<>();
        for (KeyframeTrack t : keyTracksOf(item)) {
            for (Keyframe k : t.keyframes) all.add(new ConsolidatedKey(k.timeMs, k.easing, k.presetOwned));
        }
        if (all.isEmpty()) return Collections.emptyList();
        all.sort((a, b) -> Long.compare(a.timeMs, b.timeMs));
        // Merge buckets: presetOwned ORs within tolerance (so amber survives consolidation)
        List<ConsolidatedKey> buckets = new ArrayList<>();
        ConsolidatedKey cur = all.get(0);
        buckets.add(cur);
        for (int i = 1; i < all.size(); i++) {
            ConsolidatedKey ck = all.get(i);
            if (ck.timeMs - cur.timeMs > KF_CONSOLIDATE_TOLERANCE_MS) {
                cur = ck;
                buckets.add(cur);
            } else if (ck.presetOwned && !cur.presetOwned) {
                // Upgrade bucket to amber if any member is preset-owned
                int last = buckets.size() - 1;
                buckets.set(last, new ConsolidatedKey(cur.timeMs, cur.easing, true));
                cur = buckets.get(last);
            }
        }
        return buckets;
    }

    /**
     * C4 §2 hit-test: item-LOCAL bucket time of the consolidated diamond within a generous
     * ~12dp zone of content-x {@code x}, or {@code null}. Drives the selected-item keyframe
     * time-shift drag in {@link LayerGestureController}.
     */
    @Nullable
    Long hitTestKeyframeDiamond(@NonNull TimedItem item, float x, @NonNull TimeToX timeToX) {
        List<Long> buckets = consolidatedKeyTimesLocal(item);
        if (buckets.isEmpty()) return null;
        float best = 12f * density;
        Long hit = null;
        for (long b : buckets) {
            float dx = Math.abs(timeToX.map(keyTimeToTimelineMs(item, b)) - x);
            if (dx <= best) { best = dx; hit = b; }
        }
        return hit;
    }

    /**
     * C4 §1: draw the consolidated property-keyframe diamonds — drawer accent GREEN (dimmed
     * when ghosted) so they read differently from the WHITE frame-swap diamonds, and offset
     * just BELOW the row midline so a sprite showing both stays legible at 34dp.
     */
    private void drawItemKeyframeDiamonds(@NonNull Canvas canvas, @NonNull TimedItem item,
                                           float x0, float x1, float top, float bottom,
                                           float centerY, @NonNull TimeToX timeToX,
                                           boolean ghosted) {
        List<ConsolidatedKey> buckets = consolidatedKeysWithEasing(item);
        if (buckets.isEmpty()) return;
        float cy = Math.min(bottom - 4f * density, centerY + 5f * density);
        float r = 3.5f * density;
        // §4 — every glyph gets a 1px white stroke so amber/green read on coloured tapes, and interior curve is hidden on timeline (DETAIL_MIN 20dp) to avoid reading as glitch.
        kfDiamondPaint.setStyle(Paint.Style.FILL);
        kfDiamondStrokePaint.setStyle(Paint.Style.STROKE);
        kfDiamondStrokePaint.setColor(Studio.INK);
        kfDiamondStrokePaint.setStrokeWidth(1f * density);
        kfDiamondStrokePaint.setStrokeJoin(Paint.Join.ROUND);
        for (ConsolidatedKey b : buckets) {
            float dx = timeToX.map(keyTimeToTimelineMs(item, b.timeMs));
            if (dx < x0 + 3f || dx > x1 - 3f) continue;
            if (b.presetOwned && !ghosted) kfDiamondPaint.setColor(Studio.CAREFUL);
            else kfDiamondPaint.setColor(ghosted ? Studio.alpha(Studio.GO, 0x66) : Studio.alpha(Studio.GO, 0xE6));
            spriteDiamondPath.rewind();
            KeyframeGlyph.silhouetteFor(b.easing, dx, cy, r, spriteDiamondPath);
            // §4 white 1px stroke behind fill — independent of fill colour so amber on amber and green on green both read
            canvas.drawPath(spriteDiamondPath, kfDiamondStrokePaint);
            canvas.drawPath(spriteDiamondPath, kfDiamondPaint);
        }
    }

    /** EQ-1b: the item's sound cards' keys, as the same diamonds; a bleeped word as a bar over it. */
    private void drawSoundKeys(@NonNull Canvas canvas, @NonNull TimedItem item, float x0, float x1, float top, float bottom,
                               @NonNull TimeToX timeToX, boolean ghosted) {
        com.fadcam.ui.faditor.audio.fx.AudioFxStack s;
        long from = item.getTimelineStartMs();
        if (item.getAudioClip() != null) s = item.getAudioClip().getAudioFx();
        else if (item.getAdjustment() != null) {
            s = item.getAdjustment().getAudioFx();
            from = item.getAdjustment().soundKeysFromMs();
        } else s = item.getClip() != null && item.getClip().isOverlayClip() ? item.getClip().getAudioFx() : null;
        drawSoundKeys(canvas, s, from, x0, x1, top, bottom, timeToX, ghosted);
    }

    /** The same for a film clip, whose tape the timeline draws itself. */
    public void drawSoundKeys(@NonNull Canvas canvas, @Nullable com.fadcam.ui.faditor.audio.fx.AudioFxStack s, long fromMs,
                              float x0, float x1, float top, float bottom, @NonNull TimeToX timeToX, boolean ghosted) {
        if (s == null || !s.hasKeys()) return;
        com.fadcam.ui.faditor.audio.fx.SoundKeyMarks marks = com.fadcam.ui.faditor.audio.fx.SoundKeyMarks.of(s);
        float r = 3.5f * density, cy = bottom - r - 2f * density;
        kfDiamondPaint.setStyle(Paint.Style.FILL);
        kfDiamondPaint.setColor(ghosted ? Studio.alpha(Studio.INK, 0x66) : Studio.alpha(Studio.INK, 0xE6));
        for (long[] b : marks.bleeps) {
            float a = Math.max(x0 + 2f, timeToX.map(fromMs + b[0])), z = Math.min(x1 - 2f, timeToX.map(fromMs + b[1]));
            if (z - a < 1f) continue;
            canvas.drawRoundRect(a, top + 3f * density, z, top + 6f * density, 1.5f * density, 1.5f * density, kfDiamondPaint);
        }
        kfDiamondStrokePaint.setStyle(Paint.Style.STROKE);
        kfDiamondStrokePaint.setColor(Studio.INK);
        kfDiamondStrokePaint.setStrokeWidth(1f * density);
        kfDiamondPaint.setColor(ghosted ? Studio.alpha(Studio.GO, 0x66) : Studio.alpha(Studio.GO, 0xE6));
        for (long t : marks.keys) {
            float dx = timeToX.map(fromMs + t);
            if (dx < x0 + 3f || dx > x1 - 3f) continue;
            spriteDiamondPath.rewind();
            KeyframeGlyph.silhouetteFor(Easing.LINEAR, dx, cy, r, spriteDiamondPath);
            canvas.drawPath(spriteDiamondPath, kfDiamondStrokePaint);
            canvas.drawPath(spriteDiamondPath, kfDiamondPaint);
        }
    }

    /** SPEC_20260915_PUPPET_UI: the long-diamond bar and its surviving keys. */
    private final Path puppetBarPath = new Path();

    // One row's worth of cache. A tape draws one puppet at a time, so one slot is the whole
    // working set — and a miss costs exactly what the uncached version cost every frame.
    /**
     * WHICH PIN'S KEYS THE TAPE IS SHOWING, or -1 for none selected.
     *
     * <p>Static because the tape is drawn by whichever row renderer the timeline happens to be
     * using and the selection lives in the editor, and because there is exactly one selected pin
     * in the app at a time — a second copy of that fact is a second thing to keep in step.
     *
     * <p>The spec was explicit that the tape shows ONE pin: "Other pins' keys — NOT ghosted on the
     * tape. Pin-type colour + 'tap another to see its keys'." Drawing the union of every pin's
     * instants says the wrong thing twice over: it shows keys on a pin that has none, and it makes
     * every pin's tape look identical.
     */
    private static int puppetTapePin = -1;

    /** Set from the editor when the selected pin changes. */
    public static void setPuppetTapePin(int pin) { puppetTapePin = pin; }

    @Nullable private Object puppetCacheTrack;
    private int puppetCacheSize = -1;
    private int puppetCachePin = Integer.MIN_VALUE;
    @Nullable private long[] puppetTimesCache;
    @Nullable private com.fadcam.ui.faditor.puppet.PuppetTapeMarks.Mark[] puppetMarksCache;
    private final Paint puppetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /**
     * Draw a puppet's animation: PERFORMANCES as long diamonds, hand-made keys as diamonds.
     *
     * <p>The two are told apart by DENSITY rather than by a stored take — see
     * {@link com.fadcam.ui.faditor.puppet.PuppetTapeMarks}. A bar's pointed caps ARE its first and
     * last key, so those two are never drawn again; the ones between sit inside it at half
     * strength, present and reachable without shouting.
     *
     * <p>Violet, because that is the app's guide hue and a rigged image's ordinary property keys
     * are green — one glance separates "this arm was performed" from "this image fades at 2s".
     */
    // ══ the tape, as something you can GRAB ════════════════════════════

    /** What the finger landed on, on a puppet’s tape. */
    public enum PuppetZone {
        /** The middle of a performance — drag it to slide the whole thing in time. */
        BODY,
        /** Its first cap — drag to stretch or squeeze from the far end. */
        CAP_LEFT,
        /** Its last cap — same, anchored at the start. */
        CAP_RIGHT,
        /** A single key, or one of the survivors inside a bar — drag to retime that moment. */
        KEY
    }

    /** One grab on the puppet tape, resolved. */
    public static final class PuppetHit {
        public final PuppetZone zone;
        /** The performance’s span, in the item’s OWN local ms. Both equal {@code keyMs} for a key. */
        public final long fromMs, toMs;
        /** The key under the finger, for {@link PuppetZone#KEY}. */
        public final long keyMs;

        PuppetHit(PuppetZone zone, long fromMs, long toMs, long keyMs) {
            this.zone = zone; this.fromMs = fromMs; this.toMs = toMs; this.keyMs = keyMs;
        }
    }

    /** How much of each end of a bar belongs to its cap rather than its body, in dp. */
    public static final float PUPPET_CAP_DP = 11f;

    /**
     * What a touch at {@code (x, y)} grabs on this item’s puppet tape, or null.
     *
     * <p><b>Why this can exist without fighting anything.</b> The spec deferred these gestures
     * partly because {@code LayerGestureController} already arbitrates clip drags, keyframe
     * drags, marquee and fades on one surface, and a fourth claimant looked like the kind of
     * change that quietly breaks clip dragging. It turned out the drawing had already solved it:
     * puppet marks are drawn ABOVE the row midline and the ordinary property diamonds BELOW, so
     * the two never share a pixel. This refuses anything at or under the midline, which is what
     * keeps the existing hit-test untouched rather than merely unlikely to collide.
     *
     * <p>The cap zones are {@value #PUPPET_CAP_DP}dp, exactly the figure the design study quoted:
     * <i>"the points own the outer 11px, the body owns the rest."</i>
     */
    @Nullable
    public PuppetHit hitTestPuppetMark(@NonNull TimedItem item, float x, float y, float topPx,
                                       @NonNull TimeToX timeToX) {
        // Resolve the row this item lives on, the same way every other hit-test does, so a
        // scrolled or floating band is handled once rather than twice.
        RowLayout row = null;
        for (RowLayout r : rows) {
            if (r.track.getItems().contains(item)) { row = r; break; }
        }
        if (row == null) return null;
        float localY = bandLocalY(row, y, topPx);
        if (Float.isNaN(localY)) return null;

        float top = row.bodyRect.top;
        float centerY = (top + row.itemsBottom()) / 2f;
        // ABOVE THE MIDLINE ONLY — see above. Two lines, and they are the whole reason this is
        // safe to add to a hit-test that already arbitrates four other things.
        if (localY >= centerY - 1f * density || localY < top) return null;

        com.fadcam.ui.faditor.model.TextOverlayItem o = item.getTextOverlay();
        if (o == null) return null;
        com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec spec = o.getMesh();
        if (spec == null || spec.track() == null || spec.track().isEmpty()) return null;
        if (!(spec.topology()
                instanceof com.fadcam.ui.faditor.transform.mesh.PuppetTopology)) return null;

        long[] times = spec.track().times();
        if (times == null || times.length == 0) return null;
        com.fadcam.ui.faditor.puppet.PuppetTapeMarks.Mark[] marks =
                com.fadcam.ui.faditor.puppet.PuppetTapeMarks.group(times);

        float grab = 9f * density;
        float cap = PUPPET_CAP_DP * density;

        for (com.fadcam.ui.faditor.puppet.PuppetTapeMarks.Mark m : marks) {
            float ax = timeToX.map(keyTimeToTimelineMs(item, m.fromMs));
            float bx = timeToX.map(keyTimeToTimelineMs(item, m.toMs));

            if (!m.bar) {
                if (Math.abs(x - ax) <= grab) {
                    return new PuppetHit(PuppetZone.KEY, m.fromMs, m.fromMs, m.fromMs);
                }
                continue;
            }
            if (x < ax - grab || x > bx + grab) continue;

            // CAPS FIRST. They are the smaller target and the more specific intent, and a body
            // drag is always available a few pixels inward.
            if (x <= ax + cap) return new PuppetHit(PuppetZone.CAP_LEFT, m.fromMs, m.toMs, m.fromMs);
            if (x >= bx - cap) return new PuppetHit(PuppetZone.CAP_RIGHT, m.fromMs, m.toMs, m.toMs);

            // A SURVIVOR INSIDE takes priority over the body, because retiming one moment is the
            // finer gesture, but only one a finger can tell from its neighbours: crowded keys
            // leave the touch to the body (PuppetTapeMarks.insideKeyAt says why).
            long[] inside = com.fadcam.ui.faditor.puppet.PuppetTapeMarks.insideOf(times, m);
            float[] xs = new float[inside.length + 2];
            xs[0] = ax;
            xs[xs.length - 1] = bx;
            for (int k = 0; k < inside.length; k++) {
                xs[k + 1] = timeToX.map(keyTimeToTimelineMs(item, inside[k]));
            }
            int key = com.fadcam.ui.faditor.puppet.PuppetTapeMarks.insideKeyAt(xs, x, grab);
            if (key > 0) {
                return new PuppetHit(PuppetZone.KEY, m.fromMs, m.toMs, inside[key - 1]);
            }
            return new PuppetHit(PuppetZone.BODY, m.fromMs, m.toMs, m.fromMs);
        }
        return null;
    }

    /**
     * Item-local ms for a timeline ms — the exact inverse of {@code keyTimeToTimelineMs}.
     *
     * <p>Derived from that method rather than restating its rule, so a PiP’s absolute time base
     * cannot end up handled one way going in and another coming out.
     */
    public static long timelineMsToKeyTime(@NonNull TimedItem item, long timelineMs) {
        return timelineMs - keyTimeToTimelineMs(item, 0L);
    }

    private void drawPuppetMarks(@NonNull Canvas canvas, @NonNull TimedItem item,
                                 float x0, float x1, float top, float bottom,
                                 float centerY, @NonNull TimeToX timeToX, boolean ghosted) {
        // TimedItem WRAPS an overlay rather than being one — ofTextOverlay/getTextOverlay is the
        // relationship, and a cast is not.
        com.fadcam.ui.faditor.model.TextOverlayItem o = item.getTextOverlay();
        if (o == null) return;
        com.fadcam.ui.faditor.transform.mesh.MeshWarpSpec spec = o.getMesh();
        if (spec == null || spec.track() == null || spec.track().isEmpty()) return;
        if (!(spec.topology() instanceof com.fadcam.ui.faditor.transform.mesh.PuppetTopology)) return;

        // CACHED. times() builds a new long[] on every call and group() walks it — and this runs
        // per row, per frame, for the whole length of a timeline scroll. A take is hundreds of
        // poses, so that is hundreds of longs allocated sixty times a second to draw the same
        // picture as last frame. Keyed on the track identity and its size, which between them
        // change whenever the marks could have.
        // ONE PIN'S KEYS, not the union. A pose is shared by every pin, so times() is every
        // instant anybody was keyed at — which would put marks on a pin that has never moved.
        // componentTimes asks the narrower question: where does THIS pin actually carry
        // information? A pose written while recording a different pin is not a key on this tape.
        com.fadcam.ui.faditor.puppet.PuppetRig rig = o.getPuppet();
        int sel = puppetTapePin;
        if (rig == null || sel < 0 || sel >= rig.pinCount()
                || sel * 2 + 1 >= spec.track().arity()) {
            sel = -1;
        }

        long[] times = puppetTimesCache;
        com.fadcam.ui.faditor.puppet.PuppetTapeMarks.Mark[] marks = puppetMarksCache;
        int size = spec.track().size();
        if (puppetCacheTrack != spec.track() || puppetCacheSize != size
                || puppetCachePin != sel || marks == null) {
            times = sel < 0
                    ? spec.track().times()
                    : spec.track().componentTimes(new int[]{sel * 2, sel * 2 + 1}, 1e-4f);
            if (times == null || times.length == 0) {
                puppetCacheTrack = spec.track();
                puppetCacheSize = size;
                puppetCachePin = sel;
                puppetTimesCache = null;
                puppetMarksCache = null;
                return;
            }
            marks = com.fadcam.ui.faditor.puppet.PuppetTapeMarks.group(times);
            puppetCacheTrack = spec.track();
            puppetCacheSize = size;
            puppetCachePin = sel;
            puppetTimesCache = times;
            puppetMarksCache = marks;
        }
        if (times == null || marks == null || marks.length == 0) return;

        // ABOVE the row midline: the green property diamonds already took just below it, and two
        // families of glyph on the same line is how a tape becomes unreadable.
        float cy = Math.max(top + 5f * density, centerY - 5f * density);
        float half = 3.6f * density;
        // THE PIN'S OWN COLOUR. The spec's whole reason for colouring the tape is so the strip
        // says what KIND of thing is being edited without showing every pin at once — a violet
        // mark on a Dangle pin's tape says Free, which is worse than saying nothing. Falls back to
        // the guide violet when no pin is selected, which is what the union view is.
        int hue = Studio.GUIDE;
        if (sel >= 0) {
            hue = com.fadcam.ui.faditor.puppet.PuppetPalette.of(rig.pin(sel).type, rig.locked);
        }
        int violet = ghosted ? (hue & Studio.alpha(Studio.INK, 0x66)) : hue;

        puppetPaint.setStyle(Paint.Style.FILL);
        for (com.fadcam.ui.faditor.puppet.PuppetTapeMarks.Mark m : marks) {
            float ax = timeToX.map(keyTimeToTimelineMs(item, m.fromMs));
            float bx = timeToX.map(keyTimeToTimelineMs(item, m.toMs));
            if (bx < x0 - 4f || ax > x1 + 4f) continue;

            if (!m.bar) {
                if (ax < x0 + 3f || ax > x1 - 3f) continue;
                puppetPaint.setColor(violet);
                puppetBarPath.rewind();
                puppetBarPath.moveTo(ax, cy - half);
                puppetBarPath.lineTo(ax + half, cy);
                puppetBarPath.lineTo(ax, cy + half);
                puppetBarPath.lineTo(ax - half, cy);
                puppetBarPath.close();
                canvas.drawPath(puppetBarPath, puppetPaint);
                continue;
            }

            // THE LONG DIAMOND. Clamped to the visible run so a performance that starts off
            // screen still draws a cap at the edge rather than vanishing.
            float lo = Math.max(ax, x0 + 1f), hi = Math.min(bx, x1 - 1f);
            if (hi - lo < 1f) continue;
            float cap = Math.min(half, (hi - lo) / 2f);
            puppetPaint.setColor(ghosted ? Studio.alpha(Studio.GUIDE, 0x44) : Studio.alpha(Studio.GUIDE, 0x8C));
            puppetBarPath.rewind();
            puppetBarPath.moveTo(lo, cy);
            puppetBarPath.lineTo(lo + cap, cy - half);
            puppetBarPath.lineTo(hi - cap, cy - half);
            puppetBarPath.lineTo(hi, cy);
            puppetBarPath.lineTo(hi - cap, cy + half);
            puppetBarPath.lineTo(lo + cap, cy + half);
            puppetBarPath.close();
            canvas.drawPath(puppetBarPath, puppetPaint);

            // Its two ends, solid — these ARE keys, and the cap is their glyph.
            puppetPaint.setColor(violet);
            if (ax >= x0 + 2f && ax <= x1 - 2f) canvas.drawCircle(lo, cy, 1.6f * density, puppetPaint);
            if (bx >= x0 + 2f && bx <= x1 - 2f) canvas.drawCircle(hi, cy, 1.6f * density, puppetPaint);

            // The survivors inside, at half strength: present and reachable, not shouting.
            long[] inside = com.fadcam.ui.faditor.puppet.PuppetTapeMarks.insideOf(times, m);
            if (inside.length == 0 || inside.length > 400) continue;
            puppetPaint.setColor(ghosted ? Studio.alpha(Studio.INK, 0x33) : (violet & 0x00FFFFFF) | Studio.alpha(Studio.GROUND, 0x80));
            for (long t : inside) {
                float dx = timeToX.map(keyTimeToTimelineMs(item, t));
                if (dx < lo + 2f || dx > hi - 2f) continue;
                canvas.drawCircle(dx, cy, 1.25f * density, puppetPaint);
            }
        }
    }

    /**
     * C4 §3: opacity-only rubber-band for an overlay/sprite item block (KeyframeSet.OPACITY;
     * value 0..1 maps bottom→top), only when that track has ≥2 keys. Drawn OVER a subtle
     * dark scrim so the white-ish line stays legible over the §2 preview thumbnails — a
     * distinct visual from the audio band's blue volume envelope.
     */
    private void drawItemOpacityEnvelope(@NonNull Canvas canvas, @NonNull TimedItem item,
                                         float x0, float top, float x1, float bottom,
                                         @NonNull TimeToX timeToX, boolean ghosted) {
        if (ghosted) return;
        KeyframeSet set = keyframeSetOf(item);
        if (set == null) return;
        KeyframeTrack op = set.get(KeyframeSet.OPACITY);
        if (op == null || op.keyframes.size() < 2) return;
        if (!kfEnvPaintsInit) {
            kfEnvPaintsInit = true;
            kfEnvLinePaint.setColor(Studio.alpha(Studio.INK, 0xCC));
            kfEnvLinePaint.setStyle(Paint.Style.STROKE);
            kfEnvLinePaint.setStrokeWidth(1.6f * density);
            kfEnvLinePaint.setStrokeJoin(Paint.Join.ROUND);
            kfEnvDotPaint.setColor(Studio.alpha(Studio.INK, 0xCC));
            kfEnvDotPaint.setStyle(Paint.Style.FILL);
            kfScrimPaint.setStyle(Paint.Style.FILL);
        }
        // Amber if any opacity key is preset-owned (spec §3.8 colour-only, shape unchanged)
        boolean anyPreset = false;
        for (Keyframe kk : op.keyframes) if (kk.presetOwned) { anyPreset = true; break; }
        if (anyPreset) {
            kfEnvLinePaint.setColor(Studio.CAREFUL);
            kfEnvDotPaint.setColor(Studio.CAREFUL);
        } else {
            kfEnvLinePaint.setColor(Studio.alpha(Studio.INK, 0xCC));
            kfEnvDotPaint.setColor(Studio.alpha(Studio.INK, 0xCC));
        }
        float h = bottom - top;
        canvas.save();
        canvas.clipRect(x0, top, x1, bottom);
        kfScrimPaint.setColor(Studio.alpha(Studio.GROUND, 0x59));
        canvas.drawRoundRect(x0, top, x1, bottom, 3f * density, 3f * density, kfScrimPaint);
        List<Keyframe> ks = op.keyframes;
        float prevX = 0f, prevY = 0f;
        for (int k = 0; k < ks.size(); k++) {
            Keyframe kf = ks.get(k);
            float x = timeToX.map(keyTimeToTimelineMs(item, kf.timeMs));
            float v = Math.max(0f, Math.min(1f, kf.value));
            float y = bottom - v * h;
            if (k == 0) {
                canvas.drawLine(x0, y, x, y, kfEnvLinePaint); // flat hold from block start
            } else {
                canvas.drawLine(prevX, prevY, x, y, kfEnvLinePaint);
            }
            if (k == ks.size() - 1) {
                canvas.drawLine(x, y, x1, y, kfEnvLinePaint); // flat hold to block end
            }
            // Dots amber if that specific key is preset-owned
            if (kf.presetOwned) kfEnvDotPaint.setColor(Studio.CAREFUL);
            else kfEnvDotPaint.setColor(anyPreset ? Studio.CAREFUL : Studio.alpha(Studio.INK, 0xCC));
            canvas.drawCircle(x, y, 2.4f * density, kfEnvDotPaint);
            prevX = x;
            prevY = y;
        }
        canvas.restore();
    }

    /**
     * W2: source of zoom-tiered waveform data for audio items. Implemented by
     * {@code TimelineWaveformCache} — returns {@code null} when the legacy bars should
     * draw (zoomed out / not extracted yet), kicking the extraction as a side effect.
     */
    public interface HdWaveformProvider {
        @Nullable
        com.fadcam.ui.faditor.model.WaveformData get(
                @NonNull com.fadcam.ui.faditor.model.AudioClip clip, float pxPerSec);
    }

    @Nullable
    private HdWaveformProvider hdWaveformProvider;

    public void setHdWaveformProvider(@Nullable HdWaveformProvider provider) {
        this.hdWaveformProvider = provider;
    }

    // ── Quad-band tape waveform (AV2) — takes precedence over the W2/legacy bars ──

    /** Source of shaped quad-band tape data; {@code null} while lazily extracting. */
    public interface TapeProvider {
        @Nullable
        com.fadcam.ui.faditor.waveform.BandedTimelineWaveformCache.Shaped get(
                @NonNull com.fadcam.ui.faditor.model.AudioClip clip);

        /** Told before {@link #get}: the bar lies from {@code left} to {@code right}, and this much of it is in sight. */
        default void look(@NonNull com.fadcam.ui.faditor.model.AudioClip clip, float left, float right, float visLeft, float visRight) {}
    }

    @Nullable
    private TapeProvider tapeProvider;
    @Nullable
    private com.fadcam.ui.faditor.waveform.TapeWaveformStyle tapeStyle;
    @Nullable
    private com.fadcam.ui.faditor.waveform.TapeWaveformRenderer tapeRenderer;
    /** A3: bakes/blit-caches the tape so pan/play frames are one drawBitmap per item. */
    @Nullable
    private com.fadcam.ui.faditor.waveform.TapeTileCache tapeTileCache;
    private final RectF tapeRect = new RectF();

    /** The row {@link #drawRow} is painting, so an item body can tell if its lane is silenced. */
    @Nullable
    private Track bodyRowTrack;

    /**
     * True when this audio-carrying item cannot be heard: its own mute, its lane's mute, or
     * another lane's solo ({@link #isTrackAudible}). Its tape then draws in greyscale.
     */
    private boolean isSilenced(@Nullable com.fadcam.ui.faditor.model.AudioParams p,
                               @Nullable Track lane) {
        if (p != null && p.isMuted()) return true;
        return lane != null && !isTrackAudible(lane);
    }

    public void setTapeSource(@Nullable TapeProvider provider,
                              @Nullable com.fadcam.ui.faditor.waveform.TapeWaveformStyle style) {
        this.tapeProvider = provider;
        this.tapeStyle = style;
        if (provider != null && tapeRenderer == null) {
            tapeRenderer = new com.fadcam.ui.faditor.waveform.TapeWaveformRenderer(density);
            tapeTileCache = new com.fadcam.ui.faditor.waveform.TapeTileCache(density);
        }
    }

    /** JoyRaptor's live-customization hook: {@code true} while a settings slider is dragged so the
     *  visible tapes reshape in real time via direct vector draw; {@code false} on release. */
    public void setTapeDirectVectorMode(boolean on) {
        if (tapeTileCache != null) tapeTileCache.setDirectVectorMode(on);
    }

    // ── §2 item preview images (LANE_BADGES_AND_PREVIEWS_SPEC §2) ──────────────────
    // Videos/images/sprites already "read" via their content; these providers surface it
    // ON the row item. Same contract as the tape/HD-waveform providers above: this class
    // stays pure-draw (paints + geometry), while EditorTimelineView OWNS every decode/
    // extraction, the async load, the LRU cache and the invalidate. A provider returns the
    // cached bitmap(s) or {@code null} while it loads — so the draw path never decodes,
    // never allocates a bitmap, and never blocks a scrub frame (the 4-5fps regression rule).

    /** §2 image items: one decoded, size-bounded thumbnail for the overlay's image uri,
     *  or {@code null} while it decodes (the call kicks the async decode + invalidate). */
    public interface ImagePreviewProvider {
        @Nullable android.graphics.Bitmap get(@NonNull String imageUri, int targetHpx);
    }

    /** §2 sprite items: a decode-once loaded sheet renderer + per-key cell resolution. The
     *  renderer draws the cell (it owns the canvas/geometry); the provider owns sheet
     *  lookup + the STEP/HOLD frame resolve so sheet data stays in EditorTimelineView. */
    public interface SpriteCellProvider {
        /** Loaded (decode-once) renderer for {@code sheetId}, or {@code null} while loading. */
        @Nullable com.fadcam.ui.faditor.sprite.SpriteSheetRenderer renderer(@NonNull String sheetId);
        /** Resolved cell index for a frame-track key (direct cell OR preset), or -1. */
        int cellForKey(@NonNull com.fadcam.ui.faditor.sprite.SpriteOverlayItem item,
                       @NonNull FrameTrack.Key key);
        /**
         * The sheet DEFINITION for {@code sheetId}, or null.
         *
         * <p>Needed because an image sequence's tape (SPEC_IMAGE_SEQUENCE §4) draws a mark at
         * every frame CHANGE, and those times are derived from the sheet's weights and cadence —
         * not from the frame-track keys, of which a sequence has exactly one.</p>
         */
        @Nullable com.fadcam.ui.faditor.sprite.SpriteSheet sheet(@NonNull String sheetId);
    }

    /** §2 video items (overlay/PiP clips): the master T1 filmstrip thumbnails for the clip's
     *  source, reused from EditorTimelineView's own extraction + LRU cache (NOT a new
     *  extractor). {@code null}/empty while extracting. */
    public interface VideoFilmstripProvider {
        @Nullable java.util.List<android.graphics.Bitmap> get(
                @NonNull com.fadcam.ui.faditor.model.Clip clip, int targetHpx);
    }

    @Nullable private ImagePreviewProvider imagePreviewProvider;
    @Nullable private SpriteCellProvider spriteCellProvider;
    @Nullable private VideoFilmstripProvider videoFilmstripProvider;

    public void setImagePreviewProvider(@Nullable ImagePreviewProvider p) { this.imagePreviewProvider = p; }
    public void setSpriteCellProvider(@Nullable SpriteCellProvider p) { this.spriteCellProvider = p; }
    public void setVideoFilmstripProvider(@Nullable VideoFilmstripProvider p) { this.videoFilmstripProvider = p; }

    /** FILTER_BITMAP so scaled thumbs/cells stay smooth; no per-frame allocation. */
    private final Paint previewPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    /** Reused dest rect for every preview blit — the draw path allocates nothing. */
    private final RectF previewDst = new RectF();

    /**
     * §2: draw the item's preview image(s) over its (already-drawn) plain body — a video
     * filmstrip across the body, one image thumbnail at the start (§3-pinned), or a sprite
     * sheet cell at each frame-track keyframe. All bitmaps are cache-served; a cache MISS
     * simply draws nothing this frame (the body colour shows through) and the provider's
     * async load will invalidate. Everything is culled to the visible viewport so a
     * 45-min project pays for on-screen pixels only.
     */
    private void drawItemPreviews(@NonNull Canvas canvas, @NonNull TimedItem item,
                                   float x0, float x1, float top, float bottom,
                                   @NonNull TimeToX timeToX, @NonNull TrackKind rowKind) {
        float h = bottom - top;
        if (h < 6f * density || x1 - x0 < 3f * density) return; // too thin to be legible
        com.fadcam.ui.faditor.model.Clip clip = item.getClip();
        // VIDEO items: filmstrip across the whole body (JoyRaptor: "see where the video is at
        // any given time"). Image-backed clips fall to the single-thumb path below.
        if (clip != null && !clip.isImageClip() && videoFilmstripProvider != null) {
            java.util.List<android.graphics.Bitmap> strip = videoFilmstripProvider.get(clip, (int) h);
            if (strip != null && !strip.isEmpty()) {
                drawFilmstrip(canvas, strip, x0, x1, top, bottom);
            }
            return;
        }
        // IMAGE items: one thumbnail at the start, pinned to the left edge on scroll (§3).
        if (item.getTextOverlay() != null && item.getTextOverlay().isImage()
                && item.getTextOverlay().getImageUri() != null && imagePreviewProvider != null) {
            android.graphics.Bitmap bmp =
                    imagePreviewProvider.get(item.getTextOverlay().getImageUri(), (int) h);
            if (bmp != null) drawPinnedThumb(canvas, bmp, x0, x1, top, bottom);
            return;
        }
        // SPRITE items: the pose/cell at each keyframe, drawn at that keyframe's x.
        if (item.getSprite() != null && spriteCellProvider != null) {
            drawSpriteKeyframeCells(canvas, item, x0, x1, top, bottom, timeToX);
            return;
        }
        // TEXT items (PRV-a, owner rule 11-20 "a tiny preview of the part"): the title's first letters in its own font and colour.
        if (item.getTextOverlay() != null && !item.getTextOverlay().isImage()
                && payloadKindOf(item, rowKind) == TrackKind.TEXT) {
            drawTextSample(canvas, item.getTextOverlay(), x0, x1, top, bottom, rowKind);
        }
    }

    /** The object's own small picture, as its block on the timeline shows it, for a list (the pile). */
    public void drawThumb(@NonNull Canvas canvas, @NonNull TimedItem item, float w, float h) {
        float scroll = lastHScrollOffsetPx, width = lastWidthPx, art = lastArtRightPx;
        // The previews keep clear of the scrolled left edge and its header: here nothing is scrolled.
        lastHScrollOffsetPx = -HEADER_WIDTH_DP * density;
        lastWidthPx = w + HEADER_WIDTH_DP * density;
        com.fadcam.ui.faditor.model.Clip clip = item.getClip();
        TrackKind kind = payloadKindOf(item, TrackKind.VIDEO);
        if (item.getTextOverlay() != null && !item.getTextOverlay().isImage()) {
            canvas.save();
            float left = kindBadgeVisible(0f, 200f * density, TrackKind.TEXT) ? KIND_BADGE_LABEL_INSET_DP * density : 2f * density;
            canvas.translate((w - h) / 2f + 2f * density - left, 0f);
            drawTextSample(canvas, item.getTextOverlay(), 0f, 200f * density, 0f, h, TrackKind.TEXT);
            canvas.restore();
        } else if (clip != null && clip.isImageClip() && imagePreviewProvider != null && clip.getSourceUri() != null) {
            android.graphics.Bitmap bmp = imagePreviewProvider.get(clip.getSourceUri().toString(), (int) h);
            if (bmp != null && !bmp.isRecycled()) {
                // Fills the whole tile, its middle kept.
                float k = Math.max(w / bmp.getWidth(), h / bmp.getHeight());
                float bw = bmp.getWidth() * k, bh = bmp.getHeight() * k;
                previewDst.set((w - bw) / 2f, (h - bh) / 2f, (w + bw) / 2f, (h + bh) / 2f);
                canvas.save();
                canvas.clipRect(0f, 0f, w, h);
                canvas.drawBitmap(bmp, null, previewDst, previewPaint);
                canvas.restore();
            }
        } else if (item.getWaveform() != null || item.getAdjustment() != null) {
            drawKindBadge(canvas, (w - KIND_BADGE_WIDTH_DP * density) / 2f, h / 2f, kind);
        } else {
            drawItemPreviews(canvas, item, 0f, w, 0f, h, ms -> ms <= item.getTimelineStartMs() ? 0f : w, kind);
        }
        lastHScrollOffsetPx = scroll;
        lastWidthPx = width;
        lastArtRightPx = art;
    }

    private final Paint textSamplePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint textSampleGround = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint.FontMetrics textSampleMetrics = new Paint.FontMetrics();

    /**
     * PRV-a: a square just past the T badge showing the first one or two letters of the title, drawn in the title's own typeface
     * and colour, so two text items on a lane are told apart by sight. It rides the left edge on scroll like an image thumbnail
     * ({@link #drawPinnedThumb}) and the label starts after it. Nothing is allocated: the letters are drawn as a range of the text.
     * The T badge stays (owner 09-17: a text item is a coloured bar and needs it); the sample sits beside it, not over it.
     */
    private void drawTextSample(@NonNull Canvas canvas, @NonNull com.fadcam.ui.faditor.model.TextOverlayItem t,
                                float x0, float x1, float top, float bottom, @NonNull TrackKind rowKind) {
        String text = t.getText();
        if (text == null) return;
        int n = text.length(), a = 0;
        while (a < n && Character.isWhitespace(text.charAt(a))) a++;
        if (a >= n) return;
        int b = text.offsetByCodePoints(a, 1);
        if (b < n && !Character.isWhitespace(text.charAt(b))) b = text.offsetByCodePoints(b, 1);   // two letters when the word has them
        float h = bottom - top, inset = 2f * density, side = h - inset * 2f;
        float left = x0 + (kindBadgeVisible(x0, x1, TrackKind.TEXT) ? KIND_BADGE_LABEL_INSET_DP * density : inset);
        if (side < 10f * density || x1 - left < side + 4f * density) return;           // a sliver: the badge and colour say enough
        float viewLeft = lastHScrollOffsetPx + HEADER_WIDTH_DP * density;
        float sx = Math.max(left, Math.min(viewLeft, x1 - side - inset));
        int ink = t.getColorInt() | 0xFF000000;
        double luma = (0.299 * ((ink >> 16) & 0xFF) + 0.587 * ((ink >> 8) & 0xFF) + 0.114 * (ink & 0xFF)) / 255.0;
        textSampleGround.setColor(luma < 0.3 ? Studio.alpha(Studio.INK, 0xD8) : Studio.alpha(Studio.GROUND, 0xD8));   // dark letters on a light square
        canvas.save();
        canvas.clipRect(x0, top, x1, bottom);
        previewDst.set(sx, top + inset, sx + side, bottom - inset);
        canvas.drawRoundRect(previewDst, 3f * density, 3f * density, textSampleGround);
        textSamplePaint.setTypeface(t.getTypeface());
        textSamplePaint.setColor(ink);
        textSamplePaint.setTextSize(side * 0.62f);
        float w = textSamplePaint.measureText(text, a, b);
        if (w > side * 0.86f) textSamplePaint.setTextSize(side * 0.62f * (side * 0.86f / w));   // wide letters (W, M, a script face) still fit
        w = textSamplePaint.measureText(text, a, b);
        textSamplePaint.getFontMetrics(textSampleMetrics);
        float base = previewDst.centerY() - (textSampleMetrics.ascent + textSampleMetrics.descent) / 2f;
        canvas.drawText(text, a, b, previewDst.centerX() - w / 2f, base, textSamplePaint);
        canvas.restore();
        lastArtRightPx = sx + side;                                                       // the label starts after it
    }

    /**
     * §2 video: tile cached thumbnails across the body, each tile mapped to the thumb at
     * ITS time-fraction (thumbs are sampled evenly across the clip). Culled to the on-
     * screen slice of the body so a long clip costs what's visible, not its full length
     * (the same VIEWPORT-CULL rule the master filmstrip + drawSegmentTranscript use).
     */
    private void drawFilmstrip(@NonNull Canvas canvas,
                               @NonNull java.util.List<android.graphics.Bitmap> thumbs,
                               float x0, float x1, float top, float bottom) {
        android.graphics.Bitmap first = thumbs.get(0);
        if (first == null || first.isRecycled()) return;
        float h = bottom - top;
        float tileW = Math.max(8f * density, h * (first.getWidth() / (float) first.getHeight()));
        float span = x1 - x0;
        if (span <= 0f) return;
        // On-screen slice only.
        float vx0 = Math.max(x0, lastHScrollOffsetPx);
        float vx1 = Math.min(x1, lastHScrollOffsetPx + lastWidthPx);
        if (vx1 <= vx0) return;
        canvas.save();
        canvas.clipRect(x0, top, x1, bottom);
        float startTx = x0 + (float) Math.floor((vx0 - x0) / tileW) * tileW;
        for (float tx = startTx; tx < vx1; tx += tileW) {
            float frac = Math.max(0f, Math.min(0.99999f, (tx - x0 + tileW / 2f) / span));
            int idx = Math.min(thumbs.size() - 1, (int) (frac * thumbs.size()));
            android.graphics.Bitmap b = thumbs.get(idx);
            if (b == null || b.isRecycled()) continue;
            previewDst.set(tx, top, Math.min(tx + tileW, x1), bottom);
            canvas.drawBitmap(b, null, previewDst, previewPaint);
        }
        canvas.restore();
    }

    /**
     * §2 image + §3 pinned-scroll: draw one thumbnail (kept at its own aspect) at the item
     * start; when the start scrolls off-screen left while the item still spans the viewport
     * the thumb RIDES the left viewport edge (mirror of the trash-can's right-edge pin —
     * see {@link #deleteBadgeCx}). The pin sits just right of the pinned badge gutter so it
     * never covers the badges. Badges stay put; only the thumb slides.
     */
    private void drawPinnedThumb(@NonNull Canvas canvas, @NonNull android.graphics.Bitmap bmp,
                                 float x0, float x1, float top, float bottom) {
        if (bmp.isRecycled()) return;
        float h = bottom - top;
        float w = Math.max(2f * density, h * (bmp.getWidth() / (float) bmp.getHeight()));
        w = Math.min(w, x1 - x0);
        // viewport-left in content-x = scroll offset; keep the thumb clear of the pinned
        // header/badge column so it reads as "riding the left edge just past the badges".
        float viewLeft = lastHScrollOffsetPx + HEADER_WIDTH_DP * density;
        // clamp(viewLeft, x0, x1-w): natural at x0 when not scrolled; pinned+sliding while
        // x0 < viewLeft < x1-w; parks at the item's right end as it finally scrolls away.
        float thumbX = Math.max(x0, Math.min(viewLeft, x1 - w));
        canvas.save();
        canvas.clipRect(x0, top, x1, bottom);
        previewDst.set(thumbX, top, thumbX + w, bottom);
        canvas.drawBitmap(bmp, null, previewDst, previewPaint);
        canvas.restore();
        lastArtRightPx = thumbX + w;   // the label starts after this, not on top of it
    }

    /**
     * The frame key whose tape thumbnail is under {@code x}, for dragging it in time, or null.
     * A thumbnail starts at its key's time and runs one cell-width right (see
     * {@link #drawSpriteKeyframeCells}); the target reaches 12dp further left so the key's own
     * edge is easy to grab. Where thumbnails overlap, the LATER key wins, as it is drawn on top.
     * Image-sequence sprites are timed by their sequence, not by keys, and never match.
     */
    @Nullable
    public FrameTrack.Key hitTestSpriteFrameKey(@NonNull TimedItem item, float x,
                                                @NonNull TimeToX timeToX) {
        // An expanded row's body (the row less the 3dp inset top and bottom), which is the
        // height the thumbnails are drawn at; only its width matters here.
        float bodyHeightPx = (ROW_HEIGHT_EXPANDED_DP - 6f) * density;
        com.fadcam.ui.faditor.sprite.SpriteOverlayItem sprite = item.getSprite();
        if (sprite == null || spriteCellProvider == null) return null;
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet = spriteCellProvider.sheet(sprite.getSheetId());
        if (sheet != null && sheet.isSequence()) return null;
        com.fadcam.ui.faditor.sprite.SpriteSheetRenderer sr =
                spriteCellProvider.renderer(sprite.getSheetId());
        float w = sr == null ? bodyHeightPx
                : Math.max(2f * density, bodyHeightPx * Math.max(0.05f, sr.cellAspect()));
        float lead = 12f * density;
        FrameTrack.Key hit = null;
        for (FrameTrack.Key k : sprite.getFrameTrack().keys()) {
            float dx = timeToX.map(item.getTimelineStartMs() + k.timeMs);
            if (x >= dx - lead && x <= dx + w) hit = k;
        }
        return hit;
    }

    /**
     * §2 sprite: draw the sheet cell at each frame-track keyframe, at that keyframe's
     * item-local x — an "updated preview wherever there is a keyframe". The frame-swap
     * diamonds (drawn later in {@link #drawItemBody}) mark the exact key; the cell shows
     * the pose it swaps to. Culled to the item/viewport; the sheet bitmap is decoded once
     * by the provider, never here.
     */
    private void drawSpriteKeyframeCells(@NonNull Canvas canvas, @NonNull TimedItem item,
                                         float x0, float x1, float top, float bottom,
                                         @NonNull TimeToX timeToX) {
        com.fadcam.ui.faditor.sprite.SpriteOverlayItem sprite = item.getSprite();
        com.fadcam.ui.faditor.sprite.SpriteSheetRenderer sr =
                spriteCellProvider.renderer(sprite.getSheetId());
        if (sr == null) return;
        float h = bottom - top;
        float w = Math.max(2f * density, h * Math.max(0.05f, sr.cellAspect()));
        float viewLeft = lastHScrollOffsetPx, viewRight = lastHScrollOffsetPx + lastWidthPx;
        canvas.save();
        canvas.clipRect(x0, top, x1, bottom);

        com.fadcam.ui.faditor.sprite.SpriteSheet sheet =
                spriteCellProvider.sheet(sprite.getSheetId());
        if (sheet != null && sheet.isSequence()) {
            drawSequenceTape(canvas, sprite, sheet, sr, x0, x1, top, bottom, w,
                    viewLeft, viewRight, timeToX);
            canvas.restore();
            return;
        }

        java.util.List<FrameTrack.Key> keys = sprite.getFrameTrack().keys();
        for (int i = 0; i < keys.size(); i++) {
            FrameTrack.Key k = keys.get(i);
            float dx = timeToX.map(item.getTimelineStartMs() + k.timeMs);
            float next = i + 1 < keys.size()
                    ? timeToX.map(item.getTimelineStartMs() + keys.get(i + 1).timeMs) : x1;
            if (Math.max(next, dx + w) < Math.max(x0, viewLeft) || dx > Math.min(x1, viewRight)) continue; // cull
            int cell = spriteCellProvider.cellForKey(sprite, k);
            if (cell >= 0) {
                previewDst.set(dx, top, Math.min(dx + w, x1), bottom);
                sr.drawCell(canvas, cell, previewDst, previewPaint);
                // The FIRST cell that survives culling is the one the label has to clear. Later
                // keyframes sit further along the tape and the label never reaches them.
                if (Float.isNaN(lastArtRightPx)) lastArtRightPx = Math.min(dx + w, x1);
            }
            drawTapeName(canvas, com.fadcam.ui.faditor.sprite.TapeLabel.of(sheet, k), dx,
                    com.fadcam.ui.faditor.sprite.TapeLabel.room(dx, next, x1, 3f * density), top, bottom);
        }
        canvas.restore();
    }

    private final android.text.TextPaint tapeNamePaint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tapeNameBack = new Paint();

    /** SPEC_SEMANTIC_CELLS 5.1: the cell's or animation's name along the foot of its keyframe picture. */
    private void drawTapeName(@NonNull Canvas canvas, @Nullable String name, float x, float room,
                              float top, float bottom) {
        // A collapsed row, or a gap too narrow for a few letters, keeps just the picture.
        if (name == null || room < 18f * density || bottom - top < 22f * density) return;
        tapeNamePaint.setTextSize(8f * density);
        tapeNamePaint.setColor(Studio.INK);
        String shown = android.text.TextUtils.ellipsize(name, tapeNamePaint, room - 4f * density,
                android.text.TextUtils.TruncateAt.END).toString();
        if (shown.isEmpty()) return;
        tapeNameBack.setColor(0xB0000000);
        float h = 10f * density;
        canvas.drawRect(x, bottom - h, x + tapeNamePaint.measureText(shown) + 4f * density, bottom, tapeNameBack);
        canvas.drawText(shown, x + 2f * density, bottom - 2.5f * density, tapeNamePaint);
    }

    /** Repeat-pass thumbnails are dimmed rather than recoloured — §4's "reads as a repeat". */
    private final android.graphics.Paint repeatPaint = new android.graphics.Paint(
            android.graphics.Paint.FILTER_BITMAP_FLAG | android.graphics.Paint.ANTI_ALIAS_FLAG);

    /** Hairline at each frame change, so a change is visible even where a thumb is too narrow. */
    private final android.graphics.Paint seqTickPaint = new android.graphics.Paint(
            android.graphics.Paint.ANTI_ALIAS_FLAG);

    /**
     * SPEC_IMAGE_SEQUENCE §4 — the image-sequence tape.
     *
     * <p><b>A thumbnail is drawn at each frame CHANGE, and the thumbnails are a UNIFORM size.</b>
     * Their POSITION carries the timing, not their width — the user's own correction of an
     * earlier draft. A long hold is simply a long gap before the next thumbnail, with the lane's
     * bar colour showing through, so uneven timing is legible AND honest at once. Scaling
     * thumbnails to duration would have made short frames unreadable to buy information that
     * position already carries for free.</p>
     *
     * <p>Change times come from {@link com.fadcam.ui.faditor.sprite.SpriteFrameResolver}, the same
     * function that decides what the video shows, so the tape cannot lie about the timing.</p>
     */
    private void drawSequenceTape(@NonNull Canvas canvas,
                                  @NonNull com.fadcam.ui.faditor.sprite.SpriteOverlayItem sprite,
                                  @NonNull com.fadcam.ui.faditor.sprite.SpriteSheet sheet,
                                  @NonNull com.fadcam.ui.faditor.sprite.SpriteSheetRenderer sr,
                                  float x0, float x1, float top, float bottom, float w,
                                  float viewLeft, float viewRight, @NonNull TimeToX timeToX) {
        long start = sprite.getStartMs();
        // Ask only for the VISIBLE window. A looping sequence has unboundedly many changes; the
        // tape needs the ones on screen, and the cap below is the backstop for a pathological
        // zoom where even that is thousands.
        long fromLocal = Math.max(0, msAtX(Math.max(x0, viewLeft), timeToX, start) - 1);
        long toLocal = msAtX(Math.min(x1, viewRight), timeToX, start) + 1;
        java.util.List<com.fadcam.ui.faditor.sprite.SpriteFrameResolver.FrameChange> changes =
                com.fadcam.ui.faditor.sprite.SpriteFrameResolver.frameChangesIn(
                        sheet, sprite, fromLocal, toLocal, MAX_SEQUENCE_MARKS);
        if (changes.isEmpty()) return;

        // §6: the "continues →" affordance, and the visible admission when a neighbour cut it
        // short. The spec's requirement is precise — keep the marker, resolve the length, and
        // "show visibly when a neighbour clipped it. Never silently."
        if (sprite.isContinuesUntilBlocked()) {
            seqTickPaint.setColor(sprite.isClippedByNeighbour() ? Studio.DANGER : Studio.CAREFUL);
            seqTickPaint.setTextSize(10f * density);
            String marker = sprite.isClippedByNeighbour() ? "⊣ clipped" : "continues →";
            float tw = seqTickPaint.measureText(marker);
            if (x1 - x0 > tw + 10 * density) {
                canvas.drawText(marker, x1 - tw - 4 * density, bottom - 4 * density, seqTickPaint);
            }
        }

        repeatPaint.setAlpha(110);
        seqTickPaint.setColor(Studio.alpha(Studio.INK, 0xB3));
        float tickW = Math.max(1f, density);
        // Thumbs are skipped, not shrunk, when they would collide: overlapping them would read
        // as a faster cadence than the sequence actually has. The hairline still marks every
        // change, so a dense region shows as a comb rather than as a smear of half-thumbnails.
        float minGap = w * 0.9f;
        float lastDrawnX = Float.NEGATIVE_INFINITY;
        for (com.fadcam.ui.faditor.sprite.SpriteFrameResolver.FrameChange fc : changes) {
            float dx = timeToX.map(start + fc.localMs);
            if (dx < x0 || dx > x1) continue;
            canvas.drawRect(dx, top, dx + tickW, bottom, seqTickPaint);
            if (dx - lastDrawnX < minGap) continue;
            previewDst.set(dx, top, Math.min(dx + w, x1), bottom);
            sr.drawCell(canvas, fc.cellIndex, previewDst, fc.repeat ? repeatPaint : previewPaint);
            lastDrawnX = dx;
        }
    }

    /** Cap on tape marks per row per frame — see {@link #drawSequenceTape}. */
    private static final int MAX_SEQUENCE_MARKS = 400;

    private final android.graphics.Paint seqHandlePaint = new android.graphics.Paint(
            android.graphics.Paint.ANTI_ALIAS_FLAG);

    /**
     * SPEC_IMAGE_SEQUENCE §2a — <b>the resize mode must be visible ON THE TAPE, not only in the
     * drawer.</b>
     *
     * <p>The spec is blunt about why: <i>"One handle with two different destructive behaviours
     * based on invisible state is the exact trap that bit the caret-vs-trim grab (LEDGER §1f)."</i>
     * So the two modes get different handle shapes and colours on the selected item:</p>
     *
     * <ul>
     *   <li><b>RELATIVE</b> — an amber double-headed arrow bar. It stretches; nothing is lost.</li>
     *   <li><b>ABSOLUTE</b> — a red notched comb. It cuts frames off, and it should look like
     *       something that cuts.</li>
     * </ul>
     */
    private void drawSequenceResizeModeHandles(@NonNull Canvas canvas, @NonNull TimedItem item,
                                               float x0, float top, float x1, float bottom) {
        if (item.getSprite() == null || spriteCellProvider == null) return;
        com.fadcam.ui.faditor.sprite.SpriteSheet sheet =
                spriteCellProvider.sheet(item.getSprite().getSheetId());
        if (sheet == null || !sheet.isSequence()) return;
        boolean absolute = sheet.getResizeMode()
                == com.fadcam.ui.faditor.sprite.SequenceTiming.ResizeMode.ABSOLUTE;
        seqHandlePaint.setColor(absolute ? Studio.DANGER : Studio.CAREFUL);
        seqHandlePaint.setStyle(android.graphics.Paint.Style.FILL);
        float w = 3.5f * density;
        float h = (bottom - top) * 0.55f;
        float cy = (top + bottom) / 2f;
        for (float ex : new float[]{x0, x1}) {
            if (absolute) {
                // Notched comb: three short teeth, reading as "this removes frames".
                float tooth = h / 5f;
                for (int i = -1; i <= 1; i++) {
                    float ty = cy + i * (tooth * 1.6f) - tooth / 2f;
                    canvas.drawRect(ex - w / 2f, ty, ex + w / 2f, ty + tooth, seqHandlePaint);
                }
            } else {
                // Solid bar: reads as "this stretches".
                canvas.drawRoundRect(ex - w / 2f, cy - h / 2f, ex + w / 2f, cy + h / 2f,
                        w / 2f, w / 2f, seqHandlePaint);
            }
        }
    }


    /**
     * Inverse of {@link TimeToX#map} by local search — the renderer is handed a forward mapping
     * only, and the tape needs "what time is at this pixel" to ask for just the visible window.
     * Two probes a second apart give the (linear) scale; the mapping is linear in time by
     * construction, so this is exact rather than approximate.
     */
    private long msAtX(float x, @NonNull TimeToX timeToX, long itemStartMs) {
        float xAtStart = timeToX.map(itemStartMs);
        float xAtPlusSec = timeToX.map(itemStartMs + 1000);
        float pxPerSec = xAtPlusSec - xAtStart;
        if (Math.abs(pxPerSec) < 0.0001f) return 0;
        return Math.round((x - xAtStart) / pxPerSec * 1000.0);
    }

    /** Scratch rect for visible-span clipping in {@link #drawHdAudioWaveform}. */
    private final android.graphics.Rect hdClipBounds = new android.graphics.Rect();

    /**
     * HD variant of {@link #drawAudioWaveform}: draws peak-preserving bars from
     * {@link com.fadcam.ui.faditor.model.WaveformData} (200–400 buckets/sec, indexed by
     * absolute SOURCE time via {@code bucketAt}), iterating only the VISIBLE pixel span so
     * a long zoomed-in clip costs what's on screen, not its full length. Each bar takes the
     * MAX of the buckets it covers (max-of-range, not point-sample — same W1 rule that
     * keeps transients visible when zoomed out).
     */
    private void drawHdAudioWaveform(@NonNull Canvas canvas,
                                      @NonNull com.fadcam.ui.faditor.model.WaveformData hd,
                                      @NonNull com.fadcam.ui.faditor.model.AudioClip ac,
                                      float x0, float top, float x1, float bottom,
                                      boolean ghosted) {
        float w = x1 - x0;
        if (w <= 0) return;
        float centerY = (top + bottom) / 2f;
        float halfH = Math.max(1f, (bottom - top) / 2f - 2f * density);
        barPaint.setColor(ghosted ? Studio.alpha(Studio.GO, 0x40) : Studio.alpha(Studio.GO, 0xCC));
        canvas.getClipBounds(hdClipBounds);
        float vx0 = Math.max(x0, hdClipBounds.left);
        float vx1 = Math.min(x1, hdClipBounds.right);
        if (vx1 <= vx0) return;
        // 1dp bars with a hairline gap: enough columns for letter-level onsets at high
        // zoom without degenerating into a solid fill.
        float barW = Math.max(1f, 1f * density);
        float stride = barW + Math.max(0.5f, 0.5f * density);
        long inMs = ac.getInPointMs();
        long durMs = Math.max(1, ac.getSourceSpanMs());   // STU-8p: bars read the source stretch the body plays
        for (float bx = vx0; bx < vx1; bx += stride) {
            long t0 = inMs + (long) ((bx - x0) / w * durMs);
            long t1 = inMs + (long) ((bx + stride - x0) / w * durMs);
            int i0 = hd.bucketAt(t0);
            int i1 = Math.max(i0, hd.bucketAt(Math.max(t0, t1 - 1)));
            float amp = 0f;
            for (int i = i0; i <= i1; i++) {
                if (hd.amplitudes[i] > amp) amp = hd.amplitudes[i];
            }
            amp = (float) Math.pow(amp, 0.7);
            float barH = Math.max(1f, amp * halfH);
            canvas.drawRect(bx, centerY - barH, bx + barW, centerY + barH, barPaint);
        }
    }

    /**
     * AV3: draw a caption ribbon along the INSIDE bottom of an expanded audio track — a thin
     * bar tinted by the clip's caption style with a "CC" tag, so a caption-enabled audio clip
     * shows its captions live inside its own track (the user's "captions on the inside along
     * the bottom"). Full per-word caption text is a later enrichment; this is the affordance.
     */
    private void drawAudioCaptionRibbon(@NonNull Canvas canvas, float x0, float top, float x1,
                                         float bottom,
                                         @NonNull com.fadcam.ui.faditor.model.AudioClip ac) {
        float h = 13f * density;
        float ribbonTop = bottom - h - 2f * density;
        if (ribbonTop < top) return;
        int styleColor;
        try {
            styleColor = com.fadcam.ui.faditor.transcript.CaptionStyle
                    .byId(ac.getCaptionStyleId()).activeColor;
        } catch (Exception e) {
            styleColor = Studio.CAREFUL;
        }
        itemPaint.setColor(Studio.alpha(Studio.GROUND, 0xCC) | (styleColor & 0x00FFFFFF));
        canvas.drawRoundRect(x0 + 2f * density, ribbonTop, x1 - 2f * density, bottom - 2f * density,
                2f * density, 2f * density, itemPaint);
        canvas.save();
        canvas.clipRect(x0 + 2f * density, ribbonTop, x1 - 2f * density, bottom - 2f * density);
        itemLabelPaint.setColor(Studio.INK);
        canvas.drawText("CC", x0 + 6f * density, bottom - 5f * density, itemLabelPaint);
        canvas.restore();
    }

    private void drawAudioWaveform(@NonNull Canvas canvas, @NonNull int[] waveform,
                                    float x0, float top, float x1, float bottom,
                                    int baseColor, boolean ghosted) {
        float w = x1 - x0;
        if (w <= 0) return;
        float centerY = (top + bottom) / 2f;
        float halfH = Math.max(1f, (bottom - top) / 2f - 2f * density);
        // Mute baseColor to a dim alpha for the bars
        int barColor = ghosted ? Studio.alpha(Studio.GO, 0x40) : (Studio.alpha(Studio.GO, 0xCC));
        barPaint.setColor(barColor);
        float barW = Math.max(1f, 2f * density);
        float step = w / waveform.length;
        for (int i = 0; i < waveform.length; i++) {
            float bx = x0 + i * step;
            if (bx > x1) break;
            float amp = (waveform[i] & 0xFF) / 255f;
            amp = (float) Math.pow(amp, 0.7);
            float barH = Math.max(1f, amp * halfH);
            canvas.drawRect(bx, centerY - barH, bx + barW, centerY + barH, barPaint);
        }
    }

    /**
     * Selection stroke + end-cap trim handles for the currently-selected item
     * (Stage 2; PLAN §6 "row item's accent color... echoed... via brighten/outline").
     * The stroke color is the item's own family color brightened toward white
     * (blended, not replaced) so a purple TEXT item gets a lighter purple ring, an
     * aqua AUDIO item a lighter aqua ring, etc. — reads as "this exact item," not a
     * generic selected-anything indicator.
     */
    private void drawItemSelection(@NonNull Canvas canvas, float x0, float top, float x1, float bottom,
                                     int baseColor, boolean deletable) {
        // ── A RING AND A HALO, IN CYAN ──────────────────────────────────────
        // The spec states the rule this was breaking: "Object colour always a FILL. State
        // colour always a RING." Selection is a STATE, so it takes the state colour.
        //
        // This used to ring the object in brighten(baseColor) — its OWN colour, lightened.
        // That is ambiguous at the best of times (is this thing selected, or just a paler
        // shade of the same kind?) and it got worse when the tapes became gradients, because
        // a brightened single colour no longer matches either end of the tape it surrounds.
        //
        // The halo is what makes one cyan work on every clip colour. A 1.5dp line alone
        // disappears against the blue-to-cyan image tape and shouts against the amber sprite;
        // 3dp of the same cyan at 28% underneath gives the ring a consistent ground, so it
        // reads the same on both. Drawn FIRST and wider, so the crisp ring sits on top of it.
        float haloIns = (SELECTION_STROKE_DP * density) / 2f;
        int prevSelColor = itemSelectionPaint.getColor();
        float prevSelStroke = itemSelectionPaint.getStrokeWidth();
        itemSelectionPaint.setStrokeWidth(SELECTION_HALO_DP * density);
        itemSelectionPaint.setColor(Studio.alpha(Studio.ARMED, 0x47));   // 28%
        canvas.drawRoundRect(x0 + haloIns, top + haloIns, x1 - haloIns, bottom - haloIns,
                3f * density, 3f * density, itemSelectionPaint);
        itemSelectionPaint.setStrokeWidth(prevSelStroke);

        itemSelectionPaint.setColor(Studio.ARMED);
        float ins = (SELECTION_STROKE_DP * density) / 2f;
        canvas.drawRoundRect(x0 + ins, top + ins, x1 - ins, bottom - ins,
                3f * density, 3f * density, itemSelectionPaint);
        // Small end-cap handles at the trim zones (ITEM_HANDLE_HALF_WIDTH_DP-wide hit
        // zones already existed for a selected item in hitTestItem; this draws them).
        float handleHalf = Math.min(ITEM_HANDLE_HALF_WIDTH_DP * density * 0.4f, (x1 - x0) * 0.15f);
        float handleH = (bottom - top) * 0.7f;
        float capTop = top + (bottom - top - handleH) / 2f;
        Paint.Style prevStyle = itemSelectionPaint.getStyle();
        itemSelectionPaint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(x0 - handleHalf / 2f, capTop, x0 + handleHalf / 2f, capTop + handleH,
                handleHalf / 2f, handleHalf / 2f, itemSelectionPaint);
        canvas.drawRoundRect(x1 - handleHalf / 2f, capTop, x1 + handleHalf / 2f, capTop + handleH,
                handleHalf / 2f, handleHalf / 2f, itemSelectionPaint);
        itemSelectionPaint.setStyle(prevStyle);
        itemSelectionPaint.setColor(prevSelColor);
        // Delete badge (redesign): a small trash roundel at the selected item's right
        // end, just inside the right trim cap. Tapping it routes the SAME
        // Callback#onItemDeleteRequested → confirmation dialog the old long-press used
        // (long-press is now pick-up-for-move). Skipped on items too narrow to host it
        // without swallowing the trim caps — geometry shared with hitTestItem via
        // deleteBadgeCx so glyph and hot zone can never drift apart.
        float cx = deletable ? deleteBadgeCx(x0, x1) : Float.NaN;
        if (!Float.isNaN(cx)) {
            float cy = (top + bottom) / 2f;
            float r = DELETE_BADGE_RADIUS_DP * density;
            int prevColor = itemSelectionPaint.getColor();
            float prevW = itemSelectionPaint.getStrokeWidth();
            itemSelectionPaint.setStyle(Paint.Style.FILL);
            itemSelectionPaint.setColor(com.fadcam.ui.faditor.Studio.alpha(com.fadcam.ui.faditor.Studio.RAISED, 0xDD));
            canvas.drawCircle(cx, cy, r, itemSelectionPaint);
            itemSelectionPaint.setStyle(Paint.Style.STROKE);
            itemSelectionPaint.setStrokeWidth(1.2f * density);
            itemSelectionPaint.setColor(Studio.INK);
            // Minimal trash glyph: lid line over a body outline.
            canvas.drawLine(cx - 0.55f * r, cy - 0.45f * r, cx + 0.55f * r, cy - 0.45f * r,
                    itemSelectionPaint);
            canvas.drawRoundRect(cx - 0.38f * r, cy - 0.2f * r, cx + 0.38f * r, cy + 0.55f * r,
                    1f * density, 1f * density, itemSelectionPaint);
            itemSelectionPaint.setStrokeWidth(prevW);
            itemSelectionPaint.setColor(prevColor);
            itemSelectionPaint.setStyle(prevStyle);
        }
    }

    // ── FADE_KNOBS §2.1-2.4: outboard knob + dark curtain — ONE drawing routine, shared
    // across every host that has a 0..1 intensity (audio volume, image opacity, caption binding).
    // Position IS the readout (§2.1a): knob sits above trim when fade=0, inwards by fade length.

    /** Whether this item has a fade host at all (even at 0). Used to suppress veil/knob on wrong kinds. */
    public boolean hasFadeHost(@NonNull TimedItem item) {
        if (item.getAudioClip() != null) return true;
        // §2.5: text AND image overlays share the imageFade fields (text opacity, same model).
        if (item.getTextOverlay() != null) return true;
        if (item.getSprite() != null) return true;
        if (item.getWaveform() != null) return true;
        if (item.getClip() != null) return true; // overlay clips now; master fades ride the same fields
        if (item.getCaptionSpan() != null) return true;
        return false;
    }

    public long getFadeInMsForItem(@NonNull TimedItem item, long totalMs) {
        if (item.getAudioClip() != null) return item.getAudioClip().getFadeInMs();
        if (item.getTextOverlay() != null) return item.getTextOverlay().getImageFadeInMs();
        if (item.getSprite() != null) return item.getSprite().getFadeInMs();
        if (item.getWaveform() != null) return item.getWaveform().getFadeInMs();
        if (item.getClip() != null) return item.getClip().getMasterFadeInMs();
        if (item.getCaptionSpan() != null) {
            com.fadcam.ui.faditor.model.Clip.CaptionBinding b = item.getCaptionSpan().getBinding();
            if (b != null) return b.fadeInMs;
            // Legacy single-binding fallback via Clip's own? No per-clip fade; use 0
            return 0;
        }
        return 0;
    }

    public long getFadeOutMsForItem(@NonNull TimedItem item, long totalMs) {
        if (item.getAudioClip() != null) return item.getAudioClip().getFadeOutMs();
        if (item.getTextOverlay() != null) return item.getTextOverlay().getImageFadeOutMs();
        if (item.getSprite() != null) return item.getSprite().getFadeOutMs();
        if (item.getWaveform() != null) return item.getWaveform().getFadeOutMs();
        if (item.getClip() != null) return item.getClip().getMasterFadeOutMs();
        if (item.getCaptionSpan() != null) {
            com.fadcam.ui.faditor.model.Clip.CaptionBinding b = item.getCaptionSpan().getBinding();
            if (b != null) return b.fadeOutMs;
            return 0;
        }
        return 0;
    }

    /** Exposed for the gesture controller (sprite/waveform/clip hosts route here). */
    public void setFadeInMsForItem(@NonNull TimedItem item, long ms, long totalMs) {
        ms = Math.max(0, ms);
        if (item.getAudioClip() != null) { item.getAudioClip().setFadeInMs(ms); return; }
        if (item.getTextOverlay() != null) { item.getTextOverlay().setImageFadeInMs(ms, totalMs); return; }
        if (item.getSprite() != null) { item.getSprite().setFadeInMs(ms); return; }
        if (item.getWaveform() != null) { item.getWaveform().setFadeInMs(ms); return; }
        if (item.getClip() != null) { item.getClip().setMasterFadeInMs(ms); return; }
        if (item.getCaptionSpan() != null) {
            com.fadcam.ui.faditor.model.Clip.CaptionBinding b = item.getCaptionSpan().getBinding();
            if (b != null) { b.fadeInMs = Math.max(0, Math.min(ms, item.getDisplayDurationMs(totalMs)/2)); }
            return;
        }
    }

    /** Exposed for the gesture controller (sprite/waveform/clip hosts route here). */
    public void setFadeOutMsForItem(@NonNull TimedItem item, long ms, long totalMs) {
        ms = Math.max(0, ms);
        if (item.getAudioClip() != null) { item.getAudioClip().setFadeOutMs(ms); return; }
        if (item.getTextOverlay() != null) { item.getTextOverlay().setImageFadeOutMs(ms, totalMs); return; }
        if (item.getSprite() != null) { item.getSprite().setFadeOutMs(ms); return; }
        if (item.getWaveform() != null) { item.getWaveform().setFadeOutMs(ms); return; }
        if (item.getClip() != null) { item.getClip().setMasterFadeOutMs(ms); return; }
        if (item.getCaptionSpan() != null) {
            com.fadcam.ui.faditor.model.Clip.CaptionBinding b = item.getCaptionSpan().getBinding();
            if (b != null) { b.fadeOutMs = Math.max(0, Math.min(ms, item.getDisplayDurationMs(totalMs)/2)); }
            return;
        }
    }

    /** Exposed for gesture controller: same clamping as draw. */
    public long[] clampedFadeMs(@NonNull TimedItem item, long totalMs) {
        long dur = Math.max(0, item.getDisplayDurationMs(totalMs));
        long in = getFadeInMsForItem(item, totalMs);
        long out = getFadeOutMsForItem(item, totalMs);
        in = Math.max(0, Math.min(in, dur/2));
        out = Math.max(0, Math.min(out, dur/2));
        if (in + out > dur && dur > 0) { in = dur/2; out = dur - in; }
        return new long[]{in, out};
    }

    /** Dark veil inside the clip for each fade (§2.2) — display only, always when fade>0. */
    private void drawFadeVeils(@NonNull Canvas canvas, @NonNull TimedItem item,
                               float x0, float top, float x1, float bottom,
                               int baseColor, long totalMs, @NonNull TimeToX timeToX) {
        if (!hasFadeHost(item)) return;
        long[] clamped = clampedFadeMs(item, totalMs);
        long fadeIn = clamped[0]; long fadeOut = clamped[1];
        if (fadeIn <= 0 && fadeOut <= 0) return;
        float r = 3f * density;
        // Clip veil to item rounded rect so it doesn't spill beyond corners
        canvas.save();
        // Hoisted (was `new Path()` per faded item PER FRAME — drawFadeVeils runs for every
        // item, not just the selected one). Same treatment as fadeVeilPath/spriteDiamondPath.
        fadeVeilClipPath.rewind();
        fadeVeilClipPath.addRoundRect(x0, top, x1, bottom, r, r, Path.Direction.CW);
        canvas.clipPath(fadeVeilClipPath);
        fadeVeilPaint.setColor(com.fadcam.ui.faditor.Studio.alpha(com.fadcam.ui.faditor.Studio.GROUND, 0xAA));
        if (fadeIn > 0) {
            float fx = timeToX.map(item.getTimelineStartMs() + fadeIn);
            fx = Math.max(x0, Math.min(fx, x1));
            if (fx > x0 + 1f) {
                fadeVeilPath.rewind();
                fadeVeilPath.moveTo(x0, top);
                fadeVeilPath.lineTo(fx, top);
                fadeVeilPath.lineTo(x0, bottom);
                fadeVeilPath.close();
                canvas.drawPath(fadeVeilPath, fadeVeilPaint);
                // sloped edge highlight
                Paint edge = itemSelectionPaint;
                int pc = edge.getColor(); float pw = edge.getStrokeWidth(); Paint.Style ps = edge.getStyle();
                edge.setColor(brighten(baseColor)); edge.setStyle(Paint.Style.STROKE); edge.setStrokeWidth(1.4f*density); edge.setAlpha(140);
                canvas.drawLine(fx, top, x0, bottom, edge);
                edge.setColor(pc); edge.setStyle(ps); edge.setStrokeWidth(pw); edge.setAlpha(255);
                // dotted inner boundary line in object's colour (§2.4)
                fadeEdgePaint.setColor(baseColor);
                canvas.drawLine(fx, top, fx, bottom, fadeEdgePaint);
            }
        }
        if (fadeOut > 0) {
            float fx = timeToX.map(item.getTimelineStartMs() + item.getDisplayDurationMs(totalMs) - fadeOut);
            fx = Math.max(x0, Math.min(fx, x1));
            if (fx < x1 - 1f) {
                fadeVeilPath.rewind();
                fadeVeilPath.moveTo(fx, top);
                fadeVeilPath.lineTo(x1, top);
                fadeVeilPath.lineTo(x1, bottom);
                fadeVeilPath.close();
                canvas.drawPath(fadeVeilPath, fadeVeilPaint);
                Paint edge = itemSelectionPaint;
                int pc = edge.getColor(); float pw = edge.getStrokeWidth(); Paint.Style ps = edge.getStyle();
                edge.setColor(brighten(baseColor)); edge.setStyle(Paint.Style.STROKE); edge.setStrokeWidth(1.4f*density); edge.setAlpha(140);
                canvas.drawLine(fx, top, x1, bottom, edge);
                edge.setColor(pc); edge.setStyle(ps); edge.setStrokeWidth(pw); edge.setAlpha(255);
                fadeEdgePaint.setColor(baseColor);
                canvas.drawLine(fx, top, fx, bottom, fadeEdgePaint);
            }
        }
        canvas.restore();
        // Duration label while dragging (§2.3) — riding inside edge of veil, below knob, not over darkest area
        if (draggingFadeItemId != null && draggingFadeItemId.equals(item.getId())) {
            String label = String.format(java.util.Locale.US, "%.1f s", draggingFadeMs / 1000f);
            // Place near the active knob's diagonal mid, offset inside veil for readability
            float fx = draggingFadeIsIn
                    ? timeToX.map(item.getTimelineStartMs() + clamped[0])
                    : timeToX.map(item.getTimelineStartMs() + item.getDisplayDurationMs(totalMs) - clamped[1]);
            float lx = draggingFadeIsIn ? (x0 + fx)/2f : (fx + x1)/2f;
            float ly = top + (bottom - top) * 0.32f;
            // keep inside item
            lx = Math.max(x0 + 14f*density, Math.min(lx, x1 - 14f*density));
            // backdrop for readability
            float tw = fadeDurationPaint.measureText(label);
            float pad = 3f*density;
            Paint bg = itemSelectionPaint;
            int pbc = bg.getColor(); Paint.Style pbs = bg.getStyle();
            bg.setColor(Studio.alpha(Studio.GROUND, 0xCC)); bg.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(lx - tw/2f - pad, ly - 9f*density, lx + tw/2f + pad, ly + 4f*density, 3f*density, 3f*density, bg);
            bg.setColor(pbc); bg.setStyle(pbs);
            canvas.drawText(label, lx, ly, fadeDurationPaint);
        }
    }

    /** Outboard knob + stem (§2.1) — selected only, one per fade, positioned from model every pass. */
    private void drawFadeKnobs(@NonNull Canvas canvas, @NonNull TimedItem item,
                               float x0, float top, float x1, float bottom,
                               int baseColor, long totalMs, @NonNull TimeToX timeToX) {
        if (!hasFadeHost(item)) return;
        long[] clamped = clampedFadeMs(item, totalMs);
        // Always draw knobs even at 0 — they sit above trim area as the readout that fade=0
        float knobR = FADE_KNOB_R_DP * density;
        float stemW = FADE_STEM_W_DP * density;
        float offset = FADE_KNOB_TOP_OFFSET_DP * density;
        fadeKnobStrokePaint.setColor(baseColor);
        fadeStemPaint.setColor(baseColor);
        fadeStemPaint.setAlpha(140);
        // Fade-in knob
        {
            long fadeIn = clamped[0];
            float fx = timeToX.map(item.getTimelineStartMs() + fadeIn);
            fx = Math.max(x0, Math.min(fx, x1));
            float cx = fx;
            float cy = top - offset;
            // stem
            canvas.drawLine(cx, top, cx, cy + knobR - 1f*density, fadeStemPaint);
            // knob disc
            fadeKnobFillPaint.setColor(Studio.RAISED);
            canvas.drawCircle(cx, cy, knobR, fadeKnobFillPaint);
            canvas.drawCircle(cx, cy, knobR, fadeKnobStrokePaint);
            // Inner dot in base colour. Hoisted: this was `new Paint()` per selected item per
            // frame for a 3.4dp circle, two lines below a paint that is already recoloured in place.
            fadeKnobDotPaint.setColor(baseColor);
            canvas.drawCircle(cx, cy, 3.4f * density, fadeKnobDotPaint);
        }
        // Fade-out knob
        {
            long fadeOut = clamped[1];
            long dur = item.getDisplayDurationMs(totalMs);
            float fx = timeToX.map(item.getTimelineStartMs() + dur - fadeOut);
            fx = Math.max(x0, Math.min(fx, x1));
            float cx = fx;
            float cy = top - offset;
            canvas.drawLine(cx, top, cx, cy + knobR - 1f*density, fadeStemPaint);
            fadeKnobFillPaint.setColor(Studio.RAISED);
            canvas.drawCircle(cx, cy, knobR, fadeKnobFillPaint);
            canvas.drawCircle(cx, cy, knobR, fadeKnobStrokePaint);
            fadeKnobDotPaint.setColor(baseColor);
            canvas.drawCircle(cx, cy, 3.4f * density, fadeKnobDotPaint);
        }
    }

    /** Legacy name kept for any stray call — delegates to new veil+knob split (no-op if not selected). */
    private void drawFadeHandles(@NonNull Canvas canvas, float x0, float top, float x1, float bottom, int baseColor) {
        // Retired wedge path — fade handles are now outboard knobs+veils drawn via the two methods above.
    }

    /**
     * JoyRaptor's cross-fade pill (§5) — drawn at the SEAM between two adjacent audio lanes.
     *
     * <p><b>The shading tells the truth about what you will hear (§5.1).</b> His original
     * sketch darkened "everything on the preview tape after it". That would be false on the
     * winning lane, which is at full AFTER the crossover. So the LOSER darkens after the fade
     * and the WINNER darkens before it: at a glance the bright tape is the audible tape, with
     * no legend to read.</p>
     *
     * <p><b>Drawn at 14dp, hit at 24dp.</b> {@code AUDIO_LANE_GAP_DP} is 3dp — far too thin to
     * hold a finger — so the pill overhangs into both lanes visually and its touch box is
     * inflated further still. Precedence is settled in §5.2: the pill beats an item BODY (it is
     * smaller, on top and more specific) and loses to trim and fade handles.</p>
     */
    private void drawAudioCrossfades(@NonNull Canvas canvas, int floatingRowCount,
                                     @NonNull TimeToX timeToX) {
        if (audioCrossfades.isEmpty()) return;
        float halfH = XFADE_PILL_H_DP * density / 2f;
        // Dark is what is not heard: the same curve the preview and the film play.
        List<String> lanes = new ArrayList<>();
        for (int i = floatingRowCount; i < rows.size(); i++) lanes.add(rows.get(i).track.getId());
        xfadeShadePaint.setStyle(Paint.Style.FILL);
        xfadeShadePaint.setColor(0x00000000 | (Math.round(XFADE_SHADE_ALPHA * 255f) << 24));
        for (int i = floatingRowCount; i < rows.size(); i++) {
            RowLayout row = rows.get(i);
            com.fadcam.ui.faditor.model.SoundHandOver h = com.fadcam.ui.faditor.model.SoundHandOver.of(lanes, audioCrossfades, row.track.getId());
            if (h == null) continue;
            for (long[] s : h.silent()) {
                float a = s[0] == Long.MIN_VALUE ? row.bodyRect.left : Math.max(row.bodyRect.left, timeToX.map(s[0]));
                float b = s[1] == Long.MAX_VALUE ? row.bodyRect.right : Math.min(row.bodyRect.right, timeToX.map(s[1]));
                if (b > a) canvas.drawRect(a, row.bodyRect.top, b, row.itemsBottom(), xfadeShadePaint);
            }
        }
        for (com.fadcam.ui.faditor.model.AudioCrossfade x : audioCrossfades) {
            int idx = -1;
            for (int i = floatingRowCount; i < rows.size(); i++) {
                if (rows.get(i).track.getId().equals(x.getLowerLaneId())) { idx = i; break; }
            }
            // A pill needs a lane on BOTH sides. The topmost audio lane has nothing above it,
            // so a fade naming it is stale data (its upper lane was deleted) — skip rather
            // than draw a bridge to nowhere.
            if (idx <= floatingRowCount) continue;
            RowLayout lower = rows.get(idx);
            RowLayout upper = rows.get(idx - 1);
            float seamY = (upper.bodyRect.bottom + lower.bodyRect.top) / 2f;
            float x0 = timeToX.map(x.getStartMs());
            float x1 = timeToX.map(x.getEndMs());
            if (x1 < lower.bodyRect.left - 40 || x0 > lower.bodyRect.right + 40) continue;

            int rgb = x.getColorRgb();
            boolean up = x.isToLaneAbove();

            // The pill.
            boolean sel = x.getId().equals(selectedCrossfadeId);
            xfadePaint.setStyle(Paint.Style.FILL);
            xfadePaint.setColor(Studio.GROUND | rgb);
            xfadePaint.setAlpha(sel ? 255 : 220);
            float r = halfH;
            canvas.drawRoundRect(x0, seamY - halfH, x1, seamY + halfH, r, r, xfadePaint);
            if (sel) {
                xfadePaint.setStyle(Paint.Style.STROKE);
                xfadePaint.setStrokeWidth(1.5f * density);
                xfadePaint.setColor(Studio.INK);
                canvas.drawRoundRect(x0, seamY - halfH, x1, seamY + halfH, r, r, xfadePaint);
            }

            // Diagonal arrows: which way the sound is travelling. No text — §5 asks for a
            // visible DIRECTION, and a letter pair would need explaining.
            xfadePaint.setStyle(Paint.Style.STROKE);
            xfadePaint.setStrokeWidth(1.6f * density);
            xfadePaint.setColor(Studio.SURFACE);
            float step = 18f * density;
            float a = 4f * density;
            for (float cx = x0 + step * 0.5f; cx < x1 - a; cx += step) {
                float dy = up ? -a : a;
                xfadeArrowPath.reset();
                xfadeArrowPath.moveTo(cx - a, seamY - dy);
                xfadeArrowPath.lineTo(cx, seamY + dy);
                xfadeArrowPath.lineTo(cx + a, seamY - dy);
                canvas.drawPath(xfadeArrowPath, xfadePaint);
            }
        }
    }

    /** SPEC_AUDIO_UX_V1 D10: struck-word spans as darkened tape — same mechanism as Clip, routed for AudioClip. */
    private void drawAudioStruckTape(@NonNull Canvas canvas, @NonNull TimedItem item, float x0, float top, float x1, float bottom, @NonNull TimeToX timeToX) {
        com.fadcam.ui.faditor.model.AudioClip ac = item.getAudioClip();
        if (ac == null || ac.getRemovedSpans().isEmpty()) return;
        long clipStart = item.getTimelineStartMs();
        long inPoint = ac.getInPointMs();
        Paint dark = new Paint(Paint.ANTI_ALIAS_FLAG);
        dark.setColor(Studio.alpha(Studio.GROUND, 0xAA));
        dark.setStyle(Paint.Style.FILL);
        for (long[] span : ac.getRemovedSpans()) {
            long s = span[0], e = span[1];
            // STU-8p: a cut word's place on the timeline at the clip's own speed.
            float sx = timeToX.map(clipStart + PreviewClock.editorSpanRound(ac.getSpeed(), s - inPoint));
            float ex = timeToX.map(clipStart + PreviewClock.editorSpanRound(ac.getSpeed(), e - inPoint));
            final float jumpAt = sx;
            if (ex < x0 || sx > x1) continue;
            sx = Math.max(sx, x0);
            ex = Math.min(ex, x1);
            canvas.drawRect(sx, top, ex, bottom, dark);
            // Thin diagonal hatch to make it read as "cut" even on monochrome.
            dark.setColor(Studio.alpha(Studio.INK, 0x22));
            dark.setStrokeWidth(1f * density);
            for (float hx = sx; hx < ex; hx += 6f * density) {
                canvas.drawLine(hx, top, hx + 4f * density, bottom, dark);
            }
            dark.setColor(Studio.alpha(Studio.GROUND, 0xAA));
            // STU-B3: the small black mark where playback and export jump.
            float jumpX = jumpAt;
            if (jumpX >= x0 && jumpX <= x1) {
                com.fadcam.ui.faditor.timeline.CutMarkPainter.draw(canvas, jumpX, top, bottom, density);
            }
        }
    }

    /** Radius of the selected item's delete badge (the trash roundel).
     *  9dp (was 7) — user feedback 2026-07-03: "a little hard to hit" + log-proven
     *  (a whole hand-test session produced ZERO DELETE-zone hits, all BODY). */
    private static final float DELETE_BADGE_RADIUS_DP = 9f;

    /**
     * Center-x (content space) of the selected item's delete badge, or {@link Float#NaN}
     * when the item is too narrow to host one without colliding with the left trim
     * handle's zone. Single source of truth for {@link #drawItemSelection} AND
     * {@link #hitTestItem}.
     *
     * <p>Natural spot: just inside the right trim cap. If the item's right end runs past
     * the right edge of the visible viewport, the badge PINS to the rightmost on-screen
     * position instead, riding the screen edge as the view scrolls until the item's real
     * end comes into view — so on a long item you never have to travel to its end to
     * delete it (user feedback 2026-07-03).</p>
     */
    private float deleteBadgeCx(float x0, float x1) {
        float r = DELETE_BADGE_RADIUS_DP * density;
        float handle = ITEM_HANDLE_HALF_WIDTH_DP * density;
        float cx = x1 - handle - r;
        if (lastWidthPx > 0f) {
            float pinnedCx = lastHScrollOffsetPx + lastWidthPx - r - 4f * density;
            cx = Math.min(cx, pinnedCx);
        }
        return (cx - r < x0 + handle) ? Float.NaN : cx;
    }

    /** Blend {@code color} 55% toward white, preserving its alpha (a "brightened" accent). */
    private static int brighten(int color) {
        return blendToWhite(color, 0.55f);
    }

    /** Blend {@code color} {@code t} of the way toward white, preserving its alpha. */
    private static int blendToWhite(int color, float t) {
        int a = (color >>> 24) & 0xFF;
        int r = (color >>> 16) & 0xFF;
        int g = (color >>> 8) & 0xFF;
        int b = color & 0xFF;
        r = (int) (r + (255 - r) * t);
        g = (int) (g + (255 - g) * t);
        b = (int) (b + (255 - b) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * F-COLOR: the hue now lives in {@link ObjectPalette} (one table for the whole editor) —
     * this only applies the item-body alpha. Prefer {@link #baseColorForItem} at any call site
     * that HAS the item: colouring from a row's kind is what turned a purple text object blue
     * after it was moved onto another lane.
     */
    private int baseColorFor(@NonNull TrackKind kind) {
        return ObjectPalette.body(ObjectPalette.forKind(kind));
    }

    /** F-COLOR: an item's body colour, resolved from the OBJECT's kind, not its lane's. */
    private int baseColorForItem(@NonNull TimedItem item, @NonNull TrackKind rowKind) {
        return ObjectPalette.body(ObjectPalette.forItem(item, rowKind));
    }

    /**
     * Draw the row's kind badge (LANE_BADGES spec §1) at {@code (leftX, cy)} —
     * small canvas-drawn glyphs matching the gutter icon style: filmstrip with
     * sprocket holes (video), T-in-a-box (text), mountain-in-a-frame (image),
     * stickman-in-a-ring (sprite), CC box (captions), bars (visualizer/audio).
     */
    /** The OBJECT's own kind (JoyRaptor 2026-07-19: badges ride objects, lanes are neutral).
     *  Falls back to the row kind for payloads without a distinct identity.
     *
     *  <p>PUBLIC because it is the single answer to "what kind is this object", which under
     *  the neutral substrate is no longer the same question as "what kind is its lane". Every
     *  consumer that used to read the lane's {@link TrackKind} for an ITEM must come here
     *  instead — a third private copy of this switch is how the badge, the mute icon and the
     *  playhead tint drifted apart in the first place.</p> */
    @NonNull
    public static TrackKind payloadKindOf(@NonNull TimedItem item, @NonNull TrackKind rowKind) {
        // Delegates so the badge, the body colour, the playhead tint and the mini-map all read
        // ONE definition of what an object is (F-COLOR). Kept as a public entry point because
        // several call sites already refer to it by this name.
        return ObjectPalette.payloadKindOf(item, rowKind);
    }

    /** Left inset of the kind badge from the item block's left edge. */
    private static final float KIND_BADGE_INSET_DP = 3f;
    /** Badge box size — {@code s} in {@link #drawKindBadge}. */
    private static final float KIND_BADGE_SIZE_DP = 12f;
    /** Widest badge is the boxed glyph at {@code s * 1.25}; the bars/ring variants are narrower. */
    private static final float KIND_BADGE_WIDTH_DP = KIND_BADGE_SIZE_DP * 1.25f;
    /**
     * Where an item's text label may start when the kind badge is drawn: past the badge's
     * right edge plus a breathing gap. Keep this derived from the badge geometry — the
     * overlap this fixes came from the label and the badge each carrying their own literal.
     */
    private static final float KIND_BADGE_LABEL_INSET_DP =
            KIND_BADGE_INSET_DP + KIND_BADGE_WIDTH_DP + 4f;
    /** Minimum item width that earns a kind badge — below this the block is a sliver. */
    private static final float KIND_BADGE_MIN_ITEM_DP = 40f;

    /**
     * Whether {@link #drawKindBadge} will paint for an item block spanning {@code [x0, x1]}.
     *
     * <p>This is asked TWICE per item -- once to decide where the label may start and once to
     * decide whether to draw the badge -- and the two must agree or the label either overlaps
     * the glyph or leaves a hole where one was never drawn. Keeping the decision in one
     * predicate is what stops those drifting apart.
     */
    private boolean kindBadgeVisible(float x0, float x1, @NonNull TrackKind kind) {
        if (selfBadging(kind)) return false;
        return x1 - x0 > KIND_BADGE_MIN_ITEM_DP * density;
    }

    /**
     * Kinds that ALREADY show what they are, so a glyph would say it twice.
     *
     * <p>JoyRaptor, 2026-09-17: "Image and sprites do not need a header glif. The image
     * itself Is the glif/ badge."
     *
     * <p>He is describing something the other kinds cannot do. A text item renders as a
     * coloured bar and needs a T to be identifiable; an image item renders THE IMAGE
     * ({@code drawPinnedThumb}) and a sprite renders its actual pose at every keyframe
     * ({@code drawSpriteKeyframeCells}). Drawing a 12dp mountain-in-a-frame on top of a
     * photograph is not identification, it is a sticker over the content -- and it was
     * covering the left edge of the thumbnail, which is the part that stays pinned and
     * visible while the item scrolls.
     *
     * <p>The cost is the one frame where the bitmap cache misses and the block shows only
     * its body colour. That is already how every preview in this renderer behaves, the
     * provider invalidates when the load lands, and the object's own colour still
     * distinguishes it in the meantime.
     */
    private static boolean selfBadging(@NonNull TrackKind kind) {
        return kind == TrackKind.IMAGE || kind == TrackKind.STICKER || kind == TrackKind.SPRITE;
    }

    private void drawKindBadge(@NonNull Canvas canvas, float leftX, float cy,
                               @NonNull TrackKind kind) {
        // Guarded here as well as at the call site. This method is the one that knows what a
        // badge IS, so the rule about which kinds do not get one belongs where it cannot be
        // bypassed by a future caller that forgets to ask first.
        if (selfBadging(kind)) return;
        float s = KIND_BADGE_SIZE_DP * density;   // badge box size
        float l = leftX, t = cy - s / 2f, r = leftX + s * 1.25f, b = cy + s / 2f;
        int color = Studio.INK_DIM;
        Paint.Style prevStyle = iconPaint.getStyle();
        float prevStroke = iconPaint.getStrokeWidth();
        int prevColor = iconPaint.getColor();
        iconPaint.setColor(color);
        iconPaint.setStrokeWidth(1.3f * density);

        switch (kind) {
            case TEXT:
            case CAPTION: {
                iconPaint.setStyle(Paint.Style.STROKE);
                canvas.drawRoundRect(l, t, r, b, 2f * density, 2f * density, iconPaint);
                iconPaint.setStyle(Paint.Style.FILL);
                float ts = namePaint.getTextSize();
                namePaint.setTextSize(s * (kind == TrackKind.CAPTION ? 0.62f : 0.8f));
                int pc = namePaint.getColor();
                namePaint.setColor(color);
                String glyph = kind == TrackKind.CAPTION ? "CC" : "T";
                float tw = namePaint.measureText(glyph);
                canvas.drawText(glyph, (l + r) / 2f - tw / 2f,
                        cy + namePaint.getTextSize() * 0.36f, namePaint);
                namePaint.setTextSize(ts);
                namePaint.setColor(pc);
                break;
            }
            // IMAGE, STICKER and SPRITE never reach this switch -- see selfBadging(). The
            // arms are kept because the switch must still be exhaustive for the compiler and
            // because a kind that loses its thumbnail provider would want its glyph back.
            case IMAGE:
            case STICKER: { // image: mountain in a frame + sun
                iconPaint.setStyle(Paint.Style.STROKE);
                canvas.drawRoundRect(l, t, r, b, 1.5f * density, 1.5f * density, iconPaint);
                android.graphics.Path mtn = new android.graphics.Path();
                mtn.moveTo(l + s * 0.12f, b - s * 0.15f);
                mtn.lineTo(l + s * 0.45f, t + s * 0.35f);
                mtn.lineTo(l + s * 0.72f, b - s * 0.15f);
                canvas.drawPath(mtn, iconPaint);
                iconPaint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(r - s * 0.3f, t + s * 0.3f, s * 0.1f, iconPaint);
                break;
            }
            case SPRITE: { // stickman in a ring
                iconPaint.setStyle(Paint.Style.STROKE);
                float rad = s * 0.55f;
                float cx = l + rad;
                canvas.drawCircle(cx, cy, rad, iconPaint);
                canvas.drawCircle(cx, cy - rad * 0.45f, rad * 0.18f, iconPaint); // head
                canvas.drawLine(cx, cy - rad * 0.25f, cx, cy + rad * 0.25f, iconPaint); // body
                canvas.drawLine(cx - rad * 0.35f, cy - rad * 0.05f,
                        cx + rad * 0.35f, cy - rad * 0.05f, iconPaint);          // arms
                canvas.drawLine(cx, cy + rad * 0.25f, cx - rad * 0.3f, cy + rad * 0.6f, iconPaint);
                canvas.drawLine(cx, cy + rad * 0.25f, cx + rad * 0.3f, cy + rad * 0.6f, iconPaint);
                break;
            }
            case VISUALIZER: { // rising bars
                iconPaint.setStyle(Paint.Style.FILL);
                float bw = s * 0.18f;
                float[] hs = {0.35f, 0.7f, 0.5f, 0.95f};
                for (int i = 0; i < hs.length; i++) {
                    float bx = l + i * (bw + 1.5f * density);
                    canvas.drawRect(bx, b - s * hs[i], bx + bw, b, iconPaint);
                }
                break;
            }
            case AUDIO: { // mirrored waveform around a center line
                iconPaint.setStyle(Paint.Style.FILL);
                float bw = s * 0.16f;
                float[] hs = {0.25f, 0.5f, 0.35f, 0.45f, 0.2f};
                for (int i = 0; i < hs.length; i++) {
                    float bx = l + i * (bw + 1.2f * density);
                    canvas.drawRect(bx, cy - s * hs[i] / 1.4f, bx + bw,
                            cy + s * hs[i] / 1.4f, iconPaint);
                }
                break;
            }
            default: { // VIDEO / MASTER / PiP: filmstrip with sprocket holes
                iconPaint.setStyle(Paint.Style.STROKE);
                canvas.drawRoundRect(l, t, r, b, 1.5f * density, 1.5f * density, iconPaint);
                iconPaint.setStyle(Paint.Style.FILL);
                float hole = s * 0.14f;
                for (int i = 0; i < 3; i++) {
                    float hx = l + s * 0.18f + i * s * 0.4f;
                    canvas.drawRect(hx, t + hole * 0.6f, hx + hole, t + hole * 1.6f, iconPaint);
                    canvas.drawRect(hx, b - hole * 1.6f, hx + hole, b - hole * 0.6f, iconPaint);
                }
                break;
            }
        }
        iconPaint.setStyle(prevStyle);
        iconPaint.setStrokeWidth(prevStroke);
        iconPaint.setColor(prevColor);
    }

    /** The person's own name for this object, or null when it has none (then the kind's label is drawn as before). */
    @Nullable
    private static String ownNameOf(@NonNull TimedItem item) {
        if (item.getTextOverlay() != null) {
            return item.getTextOverlay().isProxy() ? null
                    : com.fadcam.ui.faditor.model.ItemLabel.clean(item.getTextOverlay().getName());
        }
        if (item.getAudioClip() != null) {
            return com.fadcam.ui.faditor.model.ItemLabel.ownName(item.getAudioClip().getLabel(), "Audio");
        }
        if (item.getSprite() != null) return com.fadcam.ui.faditor.model.ItemLabel.clean(item.getSprite().getName());
        if (item.getWaveform() != null) return com.fadcam.ui.faditor.model.ItemLabel.clean(item.getWaveform().getName());
        if (item.getCaptionSpan() != null || item.getAdjustment() != null) return null;
        if (item.getClip() != null) return com.fadcam.ui.faditor.model.ItemLabel.clean(item.getClip().getName());
        return null;
    }

    @Nullable
    private String labelFor(@NonNull TimedItem item) {
        if (item.getTextOverlay() != null) {
            com.fadcam.ui.faditor.model.TextOverlayItem o = item.getTextOverlay();
            if (o.isProxy()) return "◎ " + com.fadcam.ui.faditor.model.ItemLabel.of(o.getName(), o.getText());   // ◎ marks a proxy's tape
            // The person's own name wins ("Cat 2"); without one, the text or "IMG" as before.
            return com.fadcam.ui.faditor.model.ItemLabel.of(o.getName(), o.isImage() ? "IMG" : o.getText());
        }
        if (item.getAudioClip() != null) return item.getAudioClip().getLabel();
        if (item.getSprite() != null) {
            int keys = item.getSprite().getFrameTrack().size();
            com.fadcam.ui.faditor.sprite.SpriteSheet sheet = spriteCellProvider == null ? null
                    : spriteCellProvider.sheet(item.getSprite().getSheetId());
            return com.fadcam.ui.faditor.model.ItemLabel.of(item.getSprite().getName(),
                    com.fadcam.ui.faditor.model.ItemLabel.spriteAuto(sheet == null ? null : sheet.getName(), keys));
        }
        if (item.getWaveform() != null) {
            return com.fadcam.ui.faditor.model.ItemLabel.of(item.getWaveform().getName(), "VIZ");
        }
        if (item.getCaptionSpan() != null) return "CC";
        if (item.getAdjustment() != null) {
            // The layer's own name, so several are told apart at a glance. The effect count is
            // appended once there is one: an adjustment layer with an empty stack changes
            // nothing, and saying so on the chip is cheaper than wondering why nothing happened.
            int fx = item.getAdjustment().getFx().active().size();
            String name = item.getAdjustment().getName();
            return fx > 0 ? name + " · " + fx : name;
        }
        // A video clip or video layer shows its thumbnails; only the person's own name is written on it.
        if (item.getClip() != null) return com.fadcam.ui.faditor.model.ItemLabel.clean(item.getClip().getName());
        return null;
    }

    // ── Touch (header toggles + collapse caret + row-region vertical scroll) ──

    /** Functional geometry bridge into the god view's segment-aware time→x mapping. */
    public interface TimeToX { float map(long timeMs); }

    /**
     * Hit-test a DOWN/tap at content coordinates (already scroll-adjusted for the
     * god view's own horizontal scroll) against the last-laid-out header icon zones.
     * Returns {@code null} if the tap is outside the row region or on a locked
     * track's body (locked tracks ignore taps entirely — PLAN Part 7 M6 scope item 4).
     */
    @Nullable
    public HeaderHit hitTestHeader(float x, float y, float topPx) {
        if (!inAnyBand(y, topPx)) return null;
        for (RowLayout row : rows) {
            float localY = bandLocalY(row, y, topPx);
            // Positive-form check: bandLocalY returns NaN for out-of-band rows, and NaN
            // fails EVERY comparison — the negated form would fall through as a hit.
            if (!(localY >= row.headerRect.top && localY <= row.headerRect.bottom)) continue;
            // X-bounds guard: the headerRect spans the row's full height but only the
            // left HEADER_WIDTH_DP column is the header — the rest of the row (to its
            // right) is the item BODY. Without this check, a touch anywhere in the row
            // body fell through the four icon .contains() tests below and hit the
            // HitZone.NONE fallthrough, so hitTestHeader "consumed" every body touch —
            // starving the M7 item hit-test (select/long-press/drag) and the horizontal
            // scrub pass-through of the DOWN entirely. A body-column touch is not a
            // header hit: skip this row so the caller falls through to onRowBodyDown.
            if (x < row.headerRect.left || x > row.headerRect.right) continue;
            if (row.caretRect.contains(x, localY)) return new HeaderHit(row.track, HitZone.CARET);
            // (Retired: the HIDE/LOCK header zones were always-empty rects that could never
            // fire — hide/lock are per-object now, in the object drawer. Dead branches removed.)
            if (row.muteHitRect.contains(x, localY)) {
                // §3b: the icon is now ABSENT on a row that carries no audio, so there is
                // nothing there to tap — but the touch box still has to agree with the
                // picture, or the empty space would flip TrackFlags.muted, push a "Mute
                // track" undo step and schedule an autosave with zero audible effect.
                // Consume as NONE (same as an empty-header tap) rather than falling through
                // to the body.
                return new HeaderHit(row.track,
                        rowCarriesAudio(row.track) ? HitZone.MUTE : HitZone.NONE);
            }
            return new HeaderHit(row.track, HitZone.NONE); // header hit, no icon — still consume
        }
        return null;
    }

    /**
     * True if {@code (x,y)} falls within the row region at all (used by the god view to
     * decide whether to route the touch here vs. its own segment/audio hit-testing).
     * Covers BOTH bands: the floating band at {@code topPx} and the audio band at its
     * layout-time anchor (audio consolidation 2026-07-07).
     */
    public boolean isWithinRowRegion(float y, float topPx) {
        return !rows.isEmpty() && inAnyBand(y, topPx);
    }

    /** Whether {@code y} (screen) falls inside the floating band's viewport OR the audio band. */
    private boolean inAnyBand(float y, float topPx) {
        boolean inFloating = viewportHeightPx > 0f && y >= topPx && y <= topPx + viewportHeightPx;
        boolean inAudio = audioBandHeightPx > 0f && y >= lastAudioTopPx
                && y <= lastAudioTopPx + audioBandHeightPx;
        return inFloating || inAudio;
    }

    /**
     * Screen-y → the given row's band-local content-y. The two bands live in different
     * content spaces: floating rows scroll within the capped viewport at {@code topPx};
     * audio rows sit unscrolled at the audio band anchor stored by the last layout().
     * Returns {@code Float.NaN} when {@code y} is OUTSIDE the row's own band region —
     * without that guard a touch in one band could numerically alias onto a row of the
     * OTHER band (e.g. an audio-band touch mapping into a floating row scrolled past the
     * band-1 viewport). NaN fails every subsequent rect comparison, so callers need no
     * special-casing.
     */
    private float bandLocalY(@NonNull RowLayout row, float y, float topPx) {
        return bandLocalY(row, y, topPx, 0f);
    }

    /**
     * Band-local y, optionally allowing the touch to sit up to {@code padTopPx} ABOVE the band.
     *
     * <p>JoyRaptor, 2026-09-13: <i>"having a hard time grabbing audio fade handles, hit zone must
     * be covered or something."</i> It was not covered — it was outside. A fade knob floats
     * {@link #FADE_KNOB_TOP_OFFSET_DP} above its clip's top edge, and the DRAW pass already
     * expands its clip rect upward by {@link #KNOB_OVERHANG_DP} so the topmost row's knob is
     * visible above the band. The HIT pass had no such allowance, so on the first audio row the
     * upper part of the knob — most of its 48dp target — was painted somewhere no touch could
     * reach. Same failure as the "renders correctly, but I can't hit it" note on
     * {@link #hitTestItem}'s pass 1, one boundary further out.
     *
     * <p>The pad only ever widens the hit area for a knob that is genuinely drawn there, and only
     * for the SELECTED item (pass 1's own guard), so nothing else becomes reachable from outside
     * its band.
     */
    private float bandLocalY(@NonNull RowLayout row, float y, float topPx, float padTopPx) {
        if (row.floatingBand) {
            if (y < topPx - padTopPx || y > topPx + viewportHeightPx) return Float.NaN;
            return y - topPx + scrollOffsetPx;
        }
        if (y < lastAudioTopPx - padTopPx || y > lastAudioTopPx + audioBandHeightPx) {
            return Float.NaN;
        }
        return y - lastAudioTopPx;
    }

    /** True if the row body under {@code y} belongs to a LOCKED track (taps must be ignored). */
    public boolean isRowLocked(float y, float topPx) {
        for (RowLayout row : rows) {
            float localY = bandLocalY(row, y, topPx);
            if (localY >= row.headerRect.top && localY <= row.headerRect.bottom) {
                return row.track.isLocked();
            }
        }
        return false;
    }

    // ── M10: drag-between-layers + drop-to-new-layer geometry queries ─────────

    /**
     * The track whose ROW (header or body, expanded or collapsed) contains content-space
     * {@code y}, or {@code null} if {@code y} is outside every row (e.g. in the gap
     * between rows — gap targets are {@link #gapIndexAt}'s job, Slice 2). Used by
     * {@link LayerGestureController} to find the cross-row drag target
     * as the finger moves, independent of lock/hidden state (the caller decides whether
     * a locked/hidden row is a valid drop target — PLAN Part 7 M10 scope 5: "no drags
     * in or out" of locked/hidden rows).
     */
    @Nullable
    public Track rowTrackAt(float y, float topPx) {
        for (RowLayout row : rows) {
            float localY = bandLocalY(row, y, topPx);
            if (localY >= row.headerRect.top && localY <= row.bodyRect.bottom) {
                return row.track;
            }
        }
        return null;
    }

    /**
     * Every track currently laid out, both bands, in row order.
     *
     * <p>For the drag's cross-lane ALIGNMENT snap: the edges worth snapping to are the ones the
     * user can SEE, and that is exactly the set this renderer just laid out. Asking the model
     * instead would include rows scrolled out of the world and rows the layout skipped, so the
     * item would click onto an edge with nothing on screen to explain why.</p>
     */
    @NonNull
    public List<Track> laidOutTracks() {
        List<Track> out = new java.util.ArrayList<>(rows.size());
        for (RowLayout row : rows) out.add(row.track);
        return out;
    }

    /**
     * True if this track's row came from the {@code layers} (floating TEXT/STICKER/
     * IMAGE/VIDEO) band rather than {@code audioTracks} — used to decide whether a
     * cross-row drag is even eligible (an item can only move within its own band;
     * PLAN Part 7 row M10 does not scope cross-band moves) and which {@link TrackKind}
     * a same-band "new layer" drop should create.
     */
    public boolean isFloatingBandRow(@NonNull Track track) {
        for (RowLayout row : rows) {
            if (row.track.getId().equals(track.getId())) return row.floatingBand;
        }
        return true;
    }

    /** Half-width (px) of an item's edge trim-handle hit-zone, shared with the item-hit-test. */
    private static final float ITEM_HANDLE_HALF_WIDTH_DP = 10f;
    /** SPEC_AUDIO_UX_V1 §4: trim = outer 16dp full height, selection-only, trim wins. */
    private static final float TRIM_WIDTH_DP = 16f;
    // FADE_KNOBS §4: old in-row 20×12dp fade zone RETIRED — outboard knob is the only grip.
    // E2_DEBUG retired with it (was true in production, logged every top-corner touch).

    /**
     * Hit-test a DOWN/tap at content coordinates against the item blocks drawn by
     * {@link #drawExpandedItems} in the last {@link #layout} call (M7; PLAN §6.3).
     * Only EXPANDED, unlocked, non-hidden rows are eligible — a collapsed row's thin
     * summary strip is not individually editable, a locked track ignores all row-body
     * gestures (PLAN Part 7 M7 scope item 3), and a hidden track's items are not
     * interactive (same scope item). Returns {@code null} when the touch is outside the
     * row region, on a track header, or misses every item's body/handle zone (a miss
     * inside the row body is still "within the row" — callers use
     * {@link #isWithinRowRegion} first to decide whether to fall through at all).
     *
     * @param selectedItemId when non-null, trim-handle zones are only hit-tested for
     *                       the item with this id (mirrors the existing audio/overlay
     *                       convention: handles only appear on the selected item).
     */
    /**
     * The AUDIO lane immediately above or below {@code laneId}, or null at the band edge.
     * Used by §5.4's fluent cross-fade creation, which needs to know what a fade is fading
     * TO. Floating (non-audio) rows are skipped: a cross-fade is an audio-lane relationship.
     */
    @Nullable
    public String adjacentAudioLaneId(@NonNull String laneId, boolean above) {
        int idx = -1;
        for (int i = 0; i < rows.size(); i++) {
            if (!rows.get(i).floatingBand && rows.get(i).track.getId().equals(laneId)) {
                idx = i; break;
            }
        }
        if (idx < 0) return null;
        int n = idx + (above ? -1 : 1);
        if (n < 0 || n >= rows.size() || rows.get(n).floatingBand) return null;
        return rows.get(n).track.getId();
    }

    /** Which part of a cross-fade pill a touch landed on. */
    public enum XfadeZone { BODY, LEFT_EDGE, RIGHT_EDGE }

    /** Result of {@link #hitTestCrossfade}. */
    public static final class XfadeHit {
        @NonNull public final com.fadcam.ui.faditor.model.AudioCrossfade xfade;
        @NonNull public final XfadeZone zone;
        XfadeHit(@NonNull com.fadcam.ui.faditor.model.AudioCrossfade x, @NonNull XfadeZone z) {
            this.xfade = x; this.zone = z;
        }
    }

    /**
     * Hit-test the cross-fade pills (§5.2).
     *
     * <p><b>Drawn at 14dp, hit at 24dp.</b> {@code AUDIO_LANE_GAP_DP} is 3dp, so the seam alone
     * could never hold a finger; the pill overhangs both lanes visually and its touch box is
     * inflated further still. That inflation is why PRECEDENCE has to be explicit, and the
     * caller enforces it: this is only consulted after {@link #hitTestItem} has declined or
     * returned {@code BODY}, so trim handles, fade handles and the delete badge all win and the
     * pill only beats bare item body.</p>
     *
     * <p>Edge zones are the outer 14dp of the pill, and never more than a third of it — on a
     * short fade an edge that ate half the pill would leave no middle to grab and sliding
     * would become impossible.</p>
     */
    @Nullable
    public XfadeHit hitTestCrossfade(float x, float y, float topPx, @NonNull TimeToX timeToX) {
        if (audioCrossfades.isEmpty()) return null;
        float halfHit = 12f * density;              // 24dp tall box around the seam
        float edgeW = 14f * density;
        for (com.fadcam.ui.faditor.model.AudioCrossfade xf : audioCrossfades) {
            int idx = -1;
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).track.getId().equals(xf.getLowerLaneId())) { idx = i; break; }
            }
            if (idx <= 0) continue;
            RowLayout lower = rows.get(idx);
            RowLayout upper = rows.get(idx - 1);
            if (lower.floatingBand || upper.floatingBand) continue;
            float localY = bandLocalY(lower, y, topPx);
            if (Float.isNaN(localY)) continue;
            float seamY = (upper.bodyRect.bottom + lower.bodyRect.top) / 2f;
            if (Math.abs(localY - seamY) > halfHit) continue;
            float x0 = timeToX.map(xf.getStartMs());
            float x1 = timeToX.map(xf.getEndMs());
            if (x < x0 - edgeW * 0.5f || x > x1 + edgeW * 0.5f) continue;
            float e = Math.min(edgeW, (x1 - x0) / 3f);
            if (x <= x0 + e) return new XfadeHit(xf, XfadeZone.LEFT_EDGE);
            if (x >= x1 - e) return new XfadeHit(xf, XfadeZone.RIGHT_EDGE);
            return new XfadeHit(xf, XfadeZone.BODY);
        }
        return null;
    }

    @Nullable
    public ItemHit hitTestItem(float x, float y, float topPx, long totalMs,
                                 @NonNull TimeToX timeToX, @Nullable String selectedItemId) {
        if (!inAnyBand(y, topPx)) return null;
        float specTrimW = TRIM_WIDTH_DP * density;
        float knobHitR = FADE_KNOB_HIT_R_DP * density;
        float knobOffset = FADE_KNOB_TOP_OFFSET_DP * density;

        // ── PASS 1: fade knobs, GLOBALLY, bottom row first ──────────────────
        // A knob floats ABOVE its own row, i.e. INSIDE the lane above's body. The old
        // per-row loop checked knobs only when it reached the knob's own row, but the
        // body pass RETURNS on the first row containing the touch — so a knob on row N
        // was unreachable whenever row N-1's body covered it (JoyRaptor: "renders correctly,
        // but I can't hit it"). Rows draw top→bottom, so lower rows paint ON TOP; the
        // hit order must match that z-order: iterate bottom-up and let a lower knob win.
        for (int r = rows.size() - 1; r >= 0; r--) {
            RowLayout row = rows.get(r);
            Track t = row.track;
            if (t.isCollapsed() || t.isLocked() || t.isHidden()) continue;
            float localY = bandLocalY(row, y, topPx, KNOB_OVERHANG_DP * density);
            if (Float.isNaN(localY)) continue;
            float top = row.bodyRect.top + 3f * density;
            for (TimedItem item : t.getItems()) {
                boolean selected = selectedItemId != null && selectedItemId.equals(item.getId());
                if (!selected || !hasFadeHost(item)) continue;
                long[] clamped = clampedFadeMs(item, totalMs);
                long dur = item.getDisplayDurationMs(totalMs);
                float x0 = timeToX.map(item.getTimelineStartMs());
                float x1 = Math.max(x0 + 6f * density, timeToX.map(item.getTimelineStartMs() + dur));
                float cy = top - knobOffset;
                float fxIn = timeToX.map(item.getTimelineStartMs() + clamped[0]);
                fxIn = Math.max(x0, Math.min(fxIn, x1));
                float dxIn = x - fxIn, dyIn = localY - cy;
                float dIn = (float) Math.sqrt(dxIn * dxIn + dyIn * dyIn);
                float fxOut = timeToX.map(item.getTimelineStartMs() + dur - clamped[1]);
                fxOut = Math.max(x0, Math.min(fxOut, x1));
                float dxOut = x - fxOut, dyOut = localY - cy;
                float dOut = (float) Math.sqrt(dxOut * dxOut + dyOut * dyOut);
                if (dIn <= knobHitR && dIn <= dOut) {
                    return new ItemHit(t, item, ItemZone.FADE_IN);
                }
                if (dOut <= knobHitR) {
                    return new ItemHit(t, item, ItemZone.FADE_OUT);
                }
            }
        }

        // ── PASS 2: per-row bodies (trim, badge, body) — unchanged semantics ──
        for (RowLayout row : rows) {
            float localY = bandLocalY(row, y, topPx);
            if (Float.isNaN(localY)) continue;
            Track t = row.track;
            float top = row.bodyRect.top + 3f * density;
            float bottom = row.itemsBottom() - 3f * density;
            if (!(localY >= top && localY <= bottom)) continue;
            if (t.isCollapsed() || t.isLocked() || t.isHidden()) return null;
            for (TimedItem item : t.getItems()) {
                float x0 = timeToX.map(item.getTimelineStartMs());
                long dur = item.getDisplayDurationMs(totalMs);
                float x1 = Math.max(x0 + 6f * density, timeToX.map(item.getTimelineStartMs() + dur));
                if (x < x0 - specTrimW || x > x1 + specTrimW) continue;
                boolean selected = selectedItemId != null && selectedItemId.equals(item.getId());
                float trimW = specTrimW;
                if (selected && x <= x0 + trimW) {
                    return new ItemHit(t, item, ItemZone.LEFT_HANDLE);
                }
                if (selected && x >= x1 - trimW) {
                    return new ItemHit(t, item, ItemZone.RIGHT_HANDLE);
                }
                if (selected) {
                    // Delete badge — checked AFTER the trim handles (review fix
                    // 2026-07-03: the badge's slop circle used to swallow the inner half
                    // of the RIGHT_HANDLE zone, so a near-edge trim grab opened the
                    // delete dialog). Trim owns [x1-handleHalf, x1+handleHalf]; the badge
                    // gets the slop circle left of it (and the full circle when pinned
                    // mid-item on long clips, where no handle overlaps).
                    // Captions never host the badge (clip-owned, no delete semantics)
                    // — keep the hot zone in lockstep with drawItemSelection.
                    float cx = item.getCaptionSpan() == null
                            ? deleteBadgeCx(x0, x1) : Float.NaN;
                    if (!Float.isNaN(cx)) {
                        float cy = (top + bottom) / 2f;
                        float slopR = DELETE_BADGE_RADIUS_DP * density * 2.0f;
                        float ddx = x - cx, ddy = localY - cy;
                        if (ddx * ddx + ddy * ddy <= slopR * slopR) {
                            return new ItemHit(t, item, ItemZone.DELETE);
                        }
                    }
                }
                if (x >= x0 && x <= x1) {
                    return new ItemHit(t, item, ItemZone.BODY);
                }
            }
            return null; // inside this row's body but not on any item
        }
        return null;
    }

    /**
     * Half-width (px) of an item's trim-handle hit zone, for a caller that must place a control
     * INSIDE those handles rather than on top of them (the text-box timing carets).
     *
     * <p>Exposed rather than re-derived at the call site on purpose: the carets sit roughly a
     * finger's width from the trim caps, so a caller working from its own idea of the handle width
     * would put them where the trim grab already is — and "the drawn thing and the grabbable thing
     * came from two derivations" is the bug class this file has paid for more than once.</p>
     */
    public float itemHandleHalfWidthPx() {
        return ITEM_HANDLE_HALF_WIDTH_DP * density;
    }

    /**
     * The content-x span row bodies occupy ({@code {left, right}}), or null when nothing is laid
     * out. Every row shares it — it is the pinned header's right edge to the viewport's right edge.
     *
     * <p>For a caller that draws its own decoration on an item and must not spill outside the row:
     * {@link #drawRow} clips items to this span, so a decoration drawn from {@link #itemBodyRect}
     * — which reports the item's TRUE tape, extending past the viewport when it must — has to clip
     * to the same span or it will paint over the pinned row headers.</p>
     */
    @Nullable
    public float[] rowContentXRange() {
        if (rows.isEmpty()) return null;
        RectF b = rows.get(0).bodyRect;
        return new float[]{b.left, b.right};
    }

    /** The id of the item drawn under a point, leaving out {@code but} (what the finger carries); null = none. */
    @Nullable
    public String itemAt(float x, float y, float topPx, long totalMs, @NonNull TimeToX timeToX,
                         @NonNull java.util.Set<String> but) {
        for (RowLayout row : rows) {
            for (TimedItem item : row.track.getItems()) {
                if (but.contains(item.getId())) continue;
                RectF r = itemBodyRect(item.getId(), topPx, totalMs, timeToX);
                if (r != null && r.contains(x, y)) return item.getId();
            }
        }
        return null;
    }

    /**
     * The on-screen body of one item from the last {@link #layout} pass, or null when it is not
     * addressable: no such item, a collapsed/locked/hidden row, or a row scrolled out of the
     * floating band's viewport.
     *
     * <p><b>Coordinate space, which is the whole reason this method exists:</b> left/right are
     * CONTENT-x (the axis {@code timeToX} maps into, the same one {@link #hitTestItem} takes) and
     * top/bottom are SCREEN-y. That mixture is not a convenience — it is what an item's geometry
     * genuinely IS here, because the horizontal axis scrolls with the timeline while the vertical
     * one scrolls with the layer band's OWN independent scroll ({@code scrollOffsetPx} on this
     * class is a different field from the timeline view's identically-named one). A caller drawing
     * inside the view's {@code translate(-scrollOffsetPx, 0)} is in exactly this space.</p>
     *
     * <p>Every number below is taken from {@link #hitTestItem} rather than recomputed: the same
     * {@code x0}/{@code x1} including its 6dp minimum width, the same 3dp vertical inset, the same
     * {@code itemsBottom()} so an open audio drawer shortens the body identically, and the same
     * band mapping inverted ({@code bandLocalY}'s {@code y - topPx + scrollOffsetPx}). A caret
     * drawn from a second derivation would land where the finger cannot grab it.</p>
     *
     * <p>Floating rows are clamped to the band viewport, matching {@code bandLocalY}'s NaN guard:
     * a touch above or below the viewport misses every row, so a body drawn outside it would be
     * visible and dead. Clamping (rather than returning the unclamped rect) keeps draw and
     * hit-test reading the same rect.</p>
     */
    @Nullable
    public RectF itemBodyRect(@NonNull String itemId, float topPx, long totalMs,
                              @NonNull TimeToX timeToX) {
        for (RowLayout row : rows) {
            Track t = row.track;
            if (t.isCollapsed() || t.isLocked() || t.isHidden()) continue;
            for (TimedItem item : t.getItems()) {
                if (itemId.equals(item.getId())) return bodyRect(row, item, topPx, totalMs, timeToX);
            }
        }
        return null;
    }

    /** Each item and its row as last laid out: only for painting right after the rows. Made when first asked for. */
    @Nullable private java.util.Map<String, android.util.Pair<RowLayout, TimedItem>> drawnItems;

    /** {@link #itemBodyRect} while painting: asked for every sound of a film, so it does not search the lanes each time. */
    @Nullable
    public RectF drawnItemBodyRect(@NonNull String itemId, float topPx, long totalMs, @NonNull TimeToX timeToX) {
        if (drawnItems == null) {
            drawnItems = new java.util.HashMap<>();
            for (RowLayout row : rows) {
                Track t = row.track;
                if (t.isCollapsed() || t.isLocked() || t.isHidden()) continue;
                for (TimedItem item : t.getItems()) {
                    if (!drawnItems.containsKey(item.getId())) {
                        drawnItems.put(item.getId(), new android.util.Pair<>(row, item));
                    }
                }
            }
        }
        android.util.Pair<RowLayout, TimedItem> at = drawnItems.get(itemId);
        return at == null ? null : bodyRect(at.first, at.second, topPx, totalMs, timeToX);
    }

    @Nullable
    private RectF bodyRect(@NonNull RowLayout row, @NonNull TimedItem item, float topPx, long totalMs,
                           @NonNull TimeToX timeToX) {
        float x0 = timeToX.map(item.getTimelineStartMs());
        long dur = item.getDisplayDurationMs(totalMs);
        float x1 = Math.max(x0 + 6f * density,
                timeToX.map(item.getTimelineStartMs() + dur));
        float localTop = row.bodyRect.top + 3f * density;
        float localBottom = row.itemsBottom() - 3f * density;
        if (row.floatingBand) {
            // Inverse of bandLocalY: local = screen - topPx + scrollOffsetPx. topPx is the
            // PARAMETER, not the stored lastTopPx, because that is what bandLocalY uses —
            // mirroring it exactly is the point, even though today's single caller passes
            // the same value to both.
            float top = localTop + topPx - scrollOffsetPx;
            float bottom = localBottom + topPx - scrollOffsetPx;
            float vTop = topPx;
            float vBot = topPx + viewportHeightPx;
            if (bottom <= vTop || top >= vBot) return null; // scrolled out of the band
            return new RectF(x0, Math.max(top, vTop), x1, Math.min(bottom, vBot));
        }
        return new RectF(x0, localTop + lastAudioTopPx, x1, localBottom + lastAudioTopPx);
    }

    // ── G8 marquee multi-select ─────────────────────────────────────

    /**
     * G8: collect every item whose block intersects (inclusive/crossing mode) or is
     * fully enclosed by (exclusive/window mode) the marquee. The rect arrives in the
     * renderer's CONTENT space: x = scroll-adjusted content-x (the same axis
     * {@code timeToX} maps into), y = band-local content-y (0 = top of the first row
     * region, the same axis {@code rows} rects live on). Locked/hidden/collapsed rows
     * never contribute — same exclusions as {@link #hitTestItem}.
     */
    @NonNull
    public List<ItemHit> collectItemsInRect(@NonNull RectF contentRect, long totalMs,
                                            @NonNull TimeToX timeToX,
                                            boolean requireFullContainment) {
        List<ItemHit> out = new ArrayList<>();
        // Audio-band rows live in a DIFFERENT content space (band 2, anchored at
        // lastAudioTopPx, unscrolled) than the marquee rect (band-1 coords). The
        // follow-up is closed: convert the rect into band-2 local space per row
        // instead of skipping — band1-local + (lastTopPx - scrollOffsetPx) = screen,
        // screen - lastAudioTopPx = band2-local.
        float bandShift = (lastTopPx - scrollOffsetPx) - lastAudioTopPx;
        for (RowLayout row : rows) {
            Track t = row.track;
            // Collapsed rows count (owner 12-13: a box across every layer must catch the thin, folded
            // sound rows too). Locked and hidden rows stay out on purpose.
            if (t.isLocked() || t.isHidden()) continue;
            float rTop = contentRect.top, rBot = contentRect.bottom;
            if (!row.floatingBand) { rTop += bandShift; rBot += bandShift; }
            float top = row.bodyRect.top + 3f * density;
            float bottom = row.itemsBottom() - 3f * density;
            boolean yIntersects = bottom >= rTop && top <= rBot;
            boolean yContained = top >= rTop && bottom <= rBot;
            if (requireFullContainment ? !yContained : !yIntersects) continue;
            for (TimedItem item : t.getItems()) {
                float x0 = timeToX.map(item.getTimelineStartMs());
                long dur = item.getDisplayDurationMs(totalMs);
                float x1 = Math.max(x0 + 6f * density,
                        timeToX.map(item.getTimelineStartMs() + dur));
                boolean xIntersects = x1 >= contentRect.left && x0 <= contentRect.right;
                boolean xContained = x0 >= contentRect.left && x1 <= contentRect.right;
                if (requireFullContainment ? xContained : xIntersects) {
                    out.add(new ItemHit(t, item, ItemZone.BODY));
                }
            }
        }
        return out;
    }

    /**
     * G8: highlight every marquee-selected item — a translucent white wash + white
     * stroke over each item block. Must be called inside the god view's
     * {@code canvas.translate(-hScrollOffsetPx, 0)} block, right after {@link #layout}
     * (same convention as layout itself): x is content-space, the clip window is the
     * band viewport expressed in content-x. Geometry mirrors {@link #hitTestItem}/
     * {@link #collectItemsInRect} exactly.
     */
    public void drawMultiSelection(@NonNull Canvas canvas, @NonNull java.util.Set<String> ids,
                                   float topPx, long totalMs, @NonNull TimeToX timeToX) {
        if (ids.isEmpty() || rows.isEmpty()) return;
        canvas.save();
        canvas.clipRect(lastHScrollOffsetPx, topPx,
                lastHScrollOffsetPx + lastWidthPx, topPx + viewportHeightPx);
        for (RowLayout row : rows) {
            if (!row.floatingBand) continue; // audio rows drawn in their own pass below
            Track t = row.track;
            float top = topPx + row.bodyRect.top + 3f * density - scrollOffsetPx;
            float bottom = topPx + row.itemsBottom() - 3f * density - scrollOffsetPx;
            drawMultiSelectionRow(canvas, t, ids, top, bottom, totalMs, timeToX);
        }
        canvas.restore();
        // Audio band pass (band-2 anchors, unscrolled) — marquee coverage of the
        // audio band, the collectItemsInRect follow-up now closed.
        if (audioBandHeightPx > 0f) {
            canvas.save();
            canvas.clipRect(lastHScrollOffsetPx, lastAudioTopPx,
                    lastHScrollOffsetPx + lastWidthPx, lastAudioTopPx + audioBandHeightPx);
            for (RowLayout row : rows) {
                if (row.floatingBand) continue;
                float top = lastAudioTopPx + row.bodyRect.top + 3f * density;
                float bottom = lastAudioTopPx + row.itemsBottom() - 3f * density;
                drawMultiSelectionRow(canvas, row.track, ids, top, bottom, totalMs, timeToX);
            }
            canvas.restore();
        }
    }

    /** One row's marquee-highlight blocks (shared by the floating + audio passes). */
    private void drawMultiSelectionRow(@NonNull Canvas canvas, @NonNull Track t,
                                       @NonNull java.util.Set<String> ids,
                                       float top, float bottom, long totalMs,
                                       @NonNull TimeToX timeToX) {
        for (TimedItem item : t.getItems()) {
            if (!ids.contains(item.getId())) continue;
            float x0 = timeToX.map(item.getTimelineStartMs());
            long dur = item.getDisplayDurationMs(totalMs);
            float x1 = Math.max(x0 + 6f * density,
                    timeToX.map(item.getTimelineStartMs() + dur));
            itemPaint.setColor(Studio.alpha(Studio.INK, 0x33));
            canvas.drawRoundRect(x0, top, x1, bottom, 4f * density, 4f * density, itemPaint);
            itemSelectionPaint.setColor(Studio.INK);
            canvas.drawRoundRect(x0, top, x1, bottom, 4f * density, 4f * density,
                    itemSelectionPaint);
        }
    }

    /** G8: current vertical scroll (px) of the band viewport, for marquee coordinate math. */
    public float getScrollOffsetPx() { return scrollOffsetPx; }

    /** G8: resolve a set of selected item ids back to live (track, item) pairs. */
    @NonNull
    public List<ItemHit> collectItemsByIds(@NonNull java.util.Set<String> ids) {
        List<ItemHit> out = new ArrayList<>();
        if (ids.isEmpty()) return out;
        for (RowLayout row : rows) {
            for (TimedItem item : row.track.getItems()) {
                if (ids.contains(item.getId())) {
                    out.add(new ItemHit(row.track, item, ItemZone.BODY));
                }
            }
        }
        return out;
    }

    /**
     * Scroll the FLOATING band so the row hosting {@code itemId} is fully visible
     * (preview-tap → reveal-the-layer, JoyRaptor 2026-07-17). Audio-band rows are fixed
     * below master and always visible — no-op for those. Uses the row geometry of
     * the last {@link #layout} pass (content-space). Returns true if the scroll moved.
     */
    public boolean revealRowForItem(@NonNull String itemId) {
        float target = revealScrollTargetFor(itemId);
        if (Float.isNaN(target)) return false;
        float before = scrollOffsetPx;
        scrollOffsetPx = clampScroll(target);
        return scrollOffsetPx != before;
    }

    /**
     * SPEC_U §2 — where the floating band would have to be scrolled to so the row hosting
     * {@code itemId} is fully on screen, or {@code Float.NaN} for "do not move at all".
     *
     * <p>MINIMUM MOVEMENT is the whole contract here (JoyRaptor: an off-screen selection is
     * invisible, but a visible one must not be yanked around). NaN is returned whenever the
     * row is already inside the viewport, whenever the item has no floating row (audio rows
     * live below master and are always visible), and whenever the band has not laid out yet
     * — a zero viewport would otherwise "reveal" by scrolling to the row's top, i.e. a jump
     * with no reason. The caller animates from the current offset to this value; splitting
     * the decision from the motion is what lets the god view animate without the renderer
     * knowing anything about animators.</p>
     */
    public float revealScrollTargetFor(@NonNull String itemId) {
        if (viewportHeightPx <= 0f) return Float.NaN;
        for (RowLayout row : rows) {
            if (!row.floatingBand) continue;
            if (!rowHostsItem(row, itemId)) continue;
            float pad = ROW_GAP_DP * density;
            if (row.bodyRect.top < scrollOffsetPx) {
                return clampScroll(row.bodyRect.top - pad);
            }
            if (row.bodyRect.bottom > scrollOffsetPx + viewportHeightPx) {
                return clampScroll(row.bodyRect.bottom - viewportHeightPx + pad);
            }
            return Float.NaN; // already fully visible — leave the user's scroll alone
        }
        return Float.NaN;
    }

    /** SPEC_U §2/§3 — is {@code itemId} present in the LAST layout pass at all? A freshly
     *  added object is selected before the band has re-laid-out, so the caller uses this to
     *  know it must wait one frame instead of silently dropping the reveal. */
    public boolean hasRowForItem(@NonNull String itemId) {
        for (RowLayout row : rows) if (rowHostsItem(row, itemId)) return true;
        return false;
    }

    private boolean rowHostsItem(@NonNull RowLayout row, @NonNull String itemId) {
        for (TimedItem item : row.track.getItems()) {
            if (itemId.equals(item.getId())) return true;
        }
        return false;
    }

    /** SPEC_U §2 — absolute band scroll (px), clamped. Used by the reveal animator. */
    public void setScrollOffsetPx(float px) { scrollOffsetPx = clampScroll(px); }

    /**
     * SCREEN-space {top, bottom} of the row band hosting {@code itemId} from the
     * last {@link #layout} pass, or null when the item isn't laid out or its row is
     * scrolled fully out of the floating viewport. KineMaster-playhead lane
     * (deferred seam): lets the god view draw its context guides along a
     * floating/audio row without duplicating band math. Floating rows are clamped
     * to the band viewport so guides never bleed over master.
     */
    @Nullable
    public float[] screenBandForItem(@NonNull String itemId) {
        for (RowLayout row : rows) {
            boolean hosts = false;
            for (TimedItem item : row.track.getItems()) {
                if (itemId.equals(item.getId())) { hosts = true; break; }
            }
            if (!hosts) continue;
            if (row.floatingBand) {
                float top = lastTopPx + row.bodyRect.top - scrollOffsetPx;
                float bottom = lastTopPx + row.bodyRect.bottom - scrollOffsetPx;
                float vTop = lastTopPx;
                float vBot = lastTopPx + viewportHeightPx;
                if (bottom < vTop || top > vBot) return null; // scrolled out of view
                return new float[]{Math.max(top, vTop), Math.min(bottom, vBot)};
            }
            return new float[]{lastAudioTopPx + row.bodyRect.top,
                               lastAudioTopPx + row.bodyRect.bottom};
        }
        return null;
    }

    /** Scroll the row region by {@code dy} px (clamped); returns true if it consumed the scroll. */
    public boolean scrollBy(float dy) {
        float before = scrollOffsetPx;
        scrollOffsetPx = clampScroll(scrollOffsetPx + dy);
        return scrollOffsetPx != before;
    }

    private float clampScroll(float v) {
        float max = Math.max(0f, contentHeightPx - viewportHeightPx);
        return Math.max(0f, Math.min(v, max));
    }

    public float getContentHeightPx() { return contentHeightPx; }
    public float getViewportHeightPx() { return viewportHeightPx; }
    /** Height (px) of the audio band from the last layout (0 = no audio rows). */
    public float getAudioBandHeightPx() { return audioBandHeightPx; }

    // ── G6 resizable timeline ───────────────────────────────────────
    /** Current layer-band viewport cap (dp), user-controlled via the preview/timeline grab bar. */
    public float getMaxVisibleRowsDp() { return maxVisibleRowsDp; }

    /** Default cap (dp) — used to reset / seed persistence. */
    public float getDefaultMaxVisibleRowsDp() { return DEFAULT_MAX_VISIBLE_ROWS_DP; }

    /**
     * G6: set the layer-band viewport cap (dp), clamped to [{@link #MIN_VISIBLE_ROWS_DP},
     * {@link #MAX_VISIBLE_ROWS_CAP_DP}]. Returns the clamped value actually applied so the caller
     * can persist / feed a slider without re-clamping. Pure state — the caller triggers relayout.
     */
    public float setMaxVisibleRowsDp(float dp) {
        return setMaxVisibleRowsDp(dp, /* clampToContent = */ true);
    }

    /**
     * As {@link #setMaxVisibleRowsDp(float)}, but {@code clampToContent=false} for a cap the
     * USER asked for by dragging the grab bar.
     *
     * <p>The content clamp below exists to stop the PiP's additive band fill ratcheting the cap
     * past anything renderable. That is the right guard for the AUTOMATIC path and the wrong one
     * for a deliberate drag: on a sparse project - one video lane and one music lane, which is
     * exactly how a music video starts - the content is only a couple of rows tall, so the cap
     * is already at the content ceiling and every drag returns the value it was given. The bar
     * does not move at all, and the preview can never be collapsed far enough to pop out.
     *
     * <p>A user drag has its own, correct ceiling already: the grab bar clamps through
     * {@code PreviewPipController.maxBandDpFor}, which is the space the column actually has.
     * Empty band below the rows is a legitimate thing to ask for - it is what "give the timeline
     * more of the screen" means when there are only two lanes to show.
     */
    public float setMaxVisibleRowsDp(float dp, boolean clampToContent) {
        float capped = Math.max(MIN_VISIBLE_ROWS_DP, Math.min(MAX_VISIBLE_ROWS_CAP_DP, dp));
        // A VIEWPORT CAP TALLER THAN THE CONTENT IS DEAD TRAVEL. This is a cap on how much of
        // the rows to show, so once it passes the rows' own height, raising it further renders
        // identically -- but it is still stored, and the grab bar still persists it. The PiP's
        // additive band fill runs on every promote, so promote/demote cycles ratcheted it up
        // with nothing to push back: JoyRaptor's Note 9 reached 820dp over content worth ~420dp.
        //
        // From there the grab bar is dead in BOTH directions -- dragging up moves a number
        // nothing can render, and dragging down does nothing for the ~400dp it takes to get
        // back to the content height ("i couldent grab the bar either"). Clamping to the
        // content makes the stored value always meaningful, so the very next drag rescues an
        // install that already ran away. Only clamp once the content has actually been
        // measured; contentHeightPx is 0 before the first layout and pinning to that would
        // freeze the band at its minimum.
        if (clampToContent && contentHeightPx > 0f) {
            float contentDp = contentHeightPx / density + BAND_CAP_SLACK_DP;
            capped = Math.max(MIN_VISIBLE_ROWS_DP, Math.min(capped, contentDp));
        }
        maxVisibleRowsDp = capped;
        return maxVisibleRowsDp;
    }

    /**
     * B4: the master level meter for the preview corner. A small vertical bar that sums the
     * per-track program levels ({@link #trackLevelAt}) across BOTH lane bands at the playhead
     * the host pushes via {@link #reportHostPlayheadMs}.
     *
     * <p>It is a dumb view on purpose: it holds no clock and runs no timer — the host's
     * existing playhead tick calls {@link #invalidate()}, and each draw reads the pushed
     * playhead. Resting state is the dim baseline track at zero, ALWAYS drawn (the G18
     * lesson: a meter that appears only when audio plays reads as broken).</p>
     *
     * <p><b>It meters the EXPORT, not the headphones.</b> JoyRaptor, 2026-09-13: <i>"I don't need
     * it to show me what my phone is outputting to headphones, I need to show what it will output
     * to the export file."</i> So each contributing clip's gain — envelope × volume, mute and
     * solo-gated — is multiplied by that clip's own PEAK AMPLITUDE at the moment, read from the
     * waveform the timeline already draws with. The product is what the export mixer writes.
     *
     * <p>Deliberately not a tap on the playback engine, which was the noted upgrade path and is
     * the wrong one: a tap can only report what is being played, so it would read nothing while
     * paused, nothing while scrubbing, and the wrong thing whenever preview and export differ —
     * which is the failure this whole codebase is organised against. Reading the stored waveform
     * answers for any playhead position, moving or not.
     *
     * <p>A clip whose waveform has not been extracted yet falls back to its gain alone, so the
     * meter never reads silent merely because analysis is behind.</p>
     */
    public static final class MasterMeterView extends android.view.View {

        private static final int TRACK_COLOR = Studio.alpha(Studio.GROUND, 0x33);
        private static final int CLIP_COLOR = Studio.DANGER;
        private static final float FULL_SCALE = 1.0f;

        @Nullable private java.util.List<Track> floatingBand;
        @Nullable private java.util.List<Track> audioBand;
        /** The master spine's clips, and where each starts on the timeline — see {@link #setSpine}. */
        @Nullable private java.util.List<com.fadcam.ui.faditor.model.Clip> spineClips;
        @Nullable private long[] spineStartsMs;
        private final android.graphics.Paint trackPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint fillPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        /** Smoothed display level so the bar falls like a real PPM instead of flickering. */
        private float displayLevel = 0f;
        /** Until when the clip flash shows (uptime ms); see {@link #CLIP_HOLD_MS}. */
        private long clipUntilMs;
        private static final long CLIP_HOLD_MS = 1500L;
        private final android.graphics.Path clipPath = new android.graphics.Path();

        public MasterMeterView(@NonNull android.content.Context ctx) {
            super(ctx);
            // Deliberately NO elevation: at 6f it drew ABOVE the ObjectDrawer, an idle
            // indicator floating over the workbench the user was actively using.
        }

        public void setTracks(@Nullable java.util.List<Track> floating,
                              @Nullable java.util.List<Track> audio) {
            floatingBand = floating;
            audioBand = audio;
            invalidate();
        }

        /**
         * The MASTER SPINE's contribution — the sound of the video itself.
         *
         * <p>JoyRaptor, 2026-09-13: <i>"levels indicator in upper right seems to not register any
         * audio except from audio tracks... it dies down to nothing when the only audio is from
         * video."</i> It was reading the two LANE bands and nothing else, and the spine is not a
         * lane — master clips live in {@code Timeline.getClips()}, not in {@code getLayers()} or
         * {@code getAudioTracks()}. So on a project whose sound comes from the footage, which is
         * most of them, the meter measured silence and said so.
         *
         * <p>Costs nothing new: a master clip implements the same {@code AudioParams} the lane
         * contributions already go through, so it reads its mute, its volume and its envelope
         * from the one place the mix maths do.
         *
         * @param clips    the master clips, in spine order
         * @param startsMs each clip's start on the timeline, same length and order
         */
        /**
         * Where the meter gets the spine's actual SIGNAL. The master clips' waveforms are not
         * stored on the model the way an AudioClip's are — they live in the timeline view's own
         * extraction cache — so the host supplies the lookup rather than this class reaching for
         * a view it should not know about.
         *
         * @return peak amplitude 0..1 at that SOURCE position, or negative when not yet analysed
         */
        public interface SpineAmplitude {
            float amplitudeAt(@NonNull com.fadcam.ui.faditor.model.Clip clip, long sourceMs);
        }

        @Nullable private SpineAmplitude spineAmplitude;

        public void setSpineAmplitude(@Nullable SpineAmplitude p) { this.spineAmplitude = p; }

        public void setSpine(@Nullable java.util.List<com.fadcam.ui.faditor.model.Clip> clips,
                             @Nullable long[] startsMs) {
            spineClips = clips;
            spineStartsMs = startsMs;
            invalidate();
        }

        /** One tick from the host: advance smoothing + repaint. */
        public void tick() {
            long ph = hostPlayheadMs;
            float target = 0f;
            if (ph != Long.MIN_VALUE) {
                if (floatingBand != null) {
                    for (Track t : floatingBand) target += trackSignalAt(t, ph);
                }
                if (audioBand != null) {
                    for (Track t : audioBand) target += trackSignalAt(t, ph);
                }
                if (spineClips != null && spineStartsMs != null) {
                    int n = Math.min(spineClips.size(), spineStartsMs.length);
                    for (int i = 0; i < n; i++) {
                        com.fadcam.ui.faditor.model.Clip c = spineClips.get(i);
                        // A still has no sound to contribute, whatever its gain says.
                        if (c == null || c.isImageClip()) continue;
                        // Only the clip the playhead is IN: a sped-up clip's trimmed length can
                        // reach past its own slot, and summing it with its neighbour there
                        // reported a clip that was not happening.
                        long next = i + 1 < n ? spineStartsMs[i + 1] : Long.MAX_VALUE;
                        if (ph >= next) continue;
                        target += overlayOrSpineSignal(c, spineStartsMs[i], ph);
                    }
                }
                target = Math.max(0f, Math.min(2f, target));
            }
            // The SUM of the clips' peaks: the most the export's mix can reach at this moment.
            // Above full scale it would clip, and the meter says so for a beat and a half.
            long now = android.os.SystemClock.uptimeMillis();
            if (target > FULL_SCALE + 0.0001f) clipUntilMs = now + CLIP_HOLD_MS;
            // Attack instant, release ~300ms at 60fps ticks — reads as a meter, not a strobe.
            displayLevel = target > displayLevel ? target : displayLevel * 0.9f + target * 0.1f;
            invalidate();
        }

        /** A lane's export signal: its audio clips' peaks × gains, and its PiPs' too. */
        private float trackSignalAt(@NonNull Track t, long ph) {
            if (!isTrackAudible(t)) return 0f;
            float sum = 0f;
            for (TimedItem item : t.getItems()) {
                com.fadcam.ui.faditor.model.AudioClip ac = item.getAudioClip();
                if (ac != null) {
                    float g = clipContribution(ac, item.getTimelineStartMs(), ph);
                    if (g > 0f) {
                        float amp = ac.amplitudeAt(ph - item.getTimelineStartMs());
                        if (amp >= 0f) g *= amp;
                    }
                    sum += g;
                    continue;
                }
                com.fadcam.ui.faditor.model.Clip c = item.getClip();
                if (c != null && c.isOverlayClip() && c.isOverlayAudioEnabled()) {
                    // A PiP's sound: gain alone used to stand in here, so the meter held flat
                    // while the PiP played. It reads the same waveform cache as the spine now.
                    sum += overlayOrSpineSignal(c, item.getTimelineStartMs(), ph);
                }
            }
            return sum;
        }

        /** A video clip's gain × its source peak at the playhead (source time honours speed). */
        private float overlayOrSpineSignal(@NonNull com.fadcam.ui.faditor.model.Clip c,
                                           long startMs, long ph) {
            float g = clipContribution(c, startMs, ph);
            if (g > 0f && spineAmplitude != null) {
                float sp = c.getSpeedMultiplier();
                // Source time, because that is the domain the waveform cache is keyed in — a
                // trimmed clip reads from the middle of its own file, a 2x clip twice as fast.
                long src = c.getInPointMs() + (long) ((ph - startMs) * (sp > 0f ? sp : 1f));
                float amp = spineAmplitude.amplitudeAt(c, src);
                if (amp >= 0f) g *= amp;
            }
            return g;
        }

        @Override
        protected void onDraw(@NonNull android.graphics.Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (w < 2f || h < 2f) return;
            float r = w / 2f;
            int save = canvas.save();
            clipPath.reset();
            clipPath.addRoundRect(0f, 0f, w, h, r, r, android.graphics.Path.Direction.CW);
            canvas.clipPath(clipPath);
            trackPaint.setColor(TRACK_COLOR);
            canvas.drawRect(0f, 0f, w, h, trackPaint);
            long now = android.os.SystemClock.uptimeMillis();
            if (now < clipUntilMs) {
                // The mix would clip: the whole bar flashes red while the hold lasts.
                boolean bright = ((now / 125L) & 1L) == 0L;
                fillPaint.setColor(Studio.alpha(CLIP_COLOR, bright ? 0xFF : 0x70));
                canvas.drawRect(0f, 0f, w, h, fillPaint);
                canvas.restoreToCount(save);
                postInvalidateOnAnimation();   // keep flashing, and clear when the hold ends
                return;
            }
            // dBFS, bottom = -60, top = 0, in the drawer meters' colour zones — on a linear scale
            // a speaking voice sat in the bottom few pixels and the bar looked dead.
            float fillTop = h - h * com.fadcam.ui.faditor.tools.sound.LevelMeterView.LevelZones
                    .fraction(displayLevel);
            float[] edges = com.fadcam.ui.faditor.tools.sound.LevelMeterView.LevelZones.EDGES_DB;
            int[] colours = com.fadcam.ui.faditor.tools.sound.LevelMeterView.LevelZones.COLOURS;
            for (int i = 0; i < colours.length; i++) {
                float zb = h - h * (i == 0 ? 0f : com.fadcam.ui.faditor.tools.sound.LevelMeterView
                        .LevelZones.fractionOfDb(edges[i - 1]));
                float zt = h - h * (i == edges.length ? 1f : com.fadcam.ui.faditor.tools.sound
                        .LevelMeterView.LevelZones.fractionOfDb(edges[i]));
                if (fillTop >= zb) break;
                fillPaint.setColor(colours[i]);
                canvas.drawRect(0f, Math.max(zt, fillTop), w, zb, fillPaint);
            }
            canvas.restoreToCount(save);
        }
    }
}

