package com.fadcam.ui.faditor.model;

import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.UUID;

/**
 * A placed waveform/spectrum visualizer on the timeline. Mirrors {@link TextOverlayItem}'s
 * placement model (normalized center + size + rotation + time range) and references a
 * {@link WaveformStyle} by id plus the clip/audio whose {@link WaveformData} drives it.
 *
 * <p>The extracted {@link WaveformData} is NOT stored here — it's cached on disk per source and
 * recomputed by {@code WaveformExtractor}; this instance only carries the placement + style.</p>
 */
public class WaveformOverlayInstance implements LinkFollower {

    // §4.5 per-OBJECT visibility/lock (LANE_BADGES spec, built 2026-07-19) — see
    // TextOverlayItem's twin fields. Tolerant storage: absent = false.
    private boolean hidden;
    private boolean locked;

    public boolean isHidden() { return hidden; }
    public void setHidden(boolean hidden) { this.hidden = hidden; }
    public boolean isLocked() { return locked; }
    public void setLocked(boolean locked) { this.locked = locked; }

    @NonNull
    private final String id;

    /**
     * The person's own name for this visualizer, or null for the automatic label. A pure label:
     * nothing in preview or export reads it. (Visualizers have no copy path today.)
     */
    @Nullable
    private String name;

    @Nullable
    public String getName() { return name; }

    /** Blank or null clears the name back to the automatic label. */
    public void setName(@Nullable String name) {
        this.name = (name == null || name.trim().isEmpty()) ? null : name.trim();
    }

    /** Built-in or user style id (see {@link WaveformStyle#id}). */
    @NonNull
    private String styleId;

    /** Id of the {@link Clip} (or AudioClip) whose audio drives this visualizer. */
    @Nullable
    private String audioSourceRef;

    /** Visible time range on the timeline (ms). */
    private long startMs = 0;
    private long endMs = Long.MAX_VALUE;

    // ── G5 attach/detach (gesture contract §4, Axis 1) ─────────────────────────
    // When attached, this visualizer TIME-RIDES its host master clip: [startMs,endMs]
    // remain the storage-of-record every consumer reads, but they are RE-DERIVED from
    // the host's CURRENT on-timeline span by Timeline#resyncAttachedVisualizers() (the
    // single write point — runs after every edit/load and before export) using the
    // host-relative fields below. Detached (attachedClipId == null) instances keep
    // their absolute window untouched — exactly the pre-G5 behavior.
    /** Id of the MASTER clip this visualizer is tethered to, or null = detached. */
    @Nullable
    private String attachedClipId;
    /** Start offset (ms) within the host clip's on-timeline span. Attached only. */
    private long attachOffsetMs = 0;
    /** Window length (ms) while attached; {@link Long#MAX_VALUE} = ride to the host's end. */
    private long attachDurationMs = Long.MAX_VALUE;
    /**
     * Contract §4 Axis-2 (visual tether, meaningful only while attached): false = PIGGYBACK
     * (default — rides the host in time AND inherits host looks, e.g. fades), true = STRATIFIED
     * (rides in time only, floats above host compositing). Added ahead of its own toggle UI so
     * G9's preset link groups have a real field to discriminate on (PLAN_G9_LINK_ENGINE.md §4.3;
     * flagged to JoyRaptor as open question §8.2). Looks-inheritance itself is the G5 compositing
     * fast-follow — this field only STORES the choice.
     */
    private boolean stratified = false;

    // ── Orthogonal architecture overrides (decoupled from the gradient/look "style") ──
    // Each is quick-cycled by a toggle button so a user can keep a gradient they like and only change
    // the aspect that bothers them. -1 / default means "use the style's own default".
    /** Vertical anchoring: -1=style default, 0=bottom, 1=center (mirror), 2=top. */
    private int justify = -1;
    /** Data/behaviour: -1=style default, 0=amplitude wave-flow, 1=static frequency spectrum. */
    private int dataMode = -1;
    /** Flip the bands/wave left↔right (e.g. bass↔treble for spectrum). */
    private boolean horizontalMirror = false;

    /** Frequency centre mode: -1=off (linear), 0=centre-low (bass at centre, treble at edges), 1=centre-high (treble at centre, bass at edges). */
    private int centerMode = -1;
    /** Render shape: 0=linear bars/wave, 1=radial (bars shoot outward from a centre ring). */
    private int renderMode = 0;
    /** Size of the centre ring as a fraction [0,1] of the minimum canvas dimension. Only used when renderMode == 1. */
    private float radialRingSize = 0.35f;

    /** Optional per-visualizer colour override (hex). Null = use the style preset's own colour. */
    @Nullable
    private String colorOverride;

    /** Optional per-visualizer sensitivity (visual gain). 0 = use the style preset's own value. */
    private float sensitivityOverride = 0f;

    /** Optional per-visualizer gradient override (hex start/end). Null = use the preset / solid colour. */
    @Nullable private String gradientStartOverride;
    @Nullable private String gradientEndOverride;

    /**
     * Joy Viz Engine (SPEC_VIZ_ENGINE §4, Layers UI lane): a full {@link WaveformStyle} JSON —
     * WITH its layer stack — that this instance carries inline. When non-null it WINS over the
     * {@link #styleId} preset lookup everywhere the effective style is resolved (preview, export,
     * Save/Export-style) via
     * {@link com.fadcam.ui.faditor.waveform.WaveformStyleIO#resolveEffectiveStyle}. The
     * {@code styleId} stays underneath as the fallback if the JSON fails to parse, and picking a new
     * preset from the Rolodex clears this (back to preset + scalar overrides). Persisted verbatim by
     * {@code ProjectStorage} (absent = null, so every pre-Layers-UI project loads unchanged).
     */
    @Nullable private String customStyleJson;

    /**
     * VisLab (VISLAB_SPEC section 7, owner 10-18: integrate, not override): the id of a VisLab
     * look this visualizer draws INSTEAD of its waveform style, through
     * {@code com.fadcam.vislab.studio.StudioVis}. Null = the classic style (styleId /
     * customStyleJson), which stays selectable. Everything else (time range, transform,
     * keyframes, links, fades) is shared. Persisted by ProjectStorage (absent = null).
     */
    @Nullable private String visLook;

    @Nullable public String getVisLook() { return visLook; }
    public void setVisLook(@Nullable String lookId) { this.visLook = lookId; }
    public boolean isVisLab() { return visLook != null; }

    /**
     * MusicScape's brand colours its looks are drawn in, five hex colours with commas between, as they were when Use in
     * Studio brought it here; null = each look's own. Persisted by ProjectStorage (absent = null).
     */
    @Nullable private String visBrand;

    @Nullable public String getVisBrand() { return visBrand; }
    public void setVisBrand(@Nullable String fiveHex) { this.visBrand = fiveHex; }

    /**
     * Layers of a VisLab look that follow another Studio object (roadmap R8: a dummy moves the
     * logo inside the look). Key {@code "<lookId>/<layer index>"}, value the object's id, so each
     * look keeps its own follows when the look is keyed over time. Persisted by ProjectStorage.
     */
    @NonNull private final java.util.TreeMap<String, String> visFollow = new java.util.TreeMap<>();
    /** The followed objects, resolved by {@link Timeline#resolveSpaceLinks()} (null = gone). */
    @NonNull private final transient java.util.Map<String, LinkPose> visFollowRefs = new java.util.HashMap<>();

    @NonNull public java.util.TreeMap<String, String> getVisFollow() { return visFollow; }

    /**
     * Follows that KEEP THEIR PLACE (R8): the object's pose when the choice was made, as
     * "across,up,size,turn" (frame fractions, its size fraction, degrees), under the same key as
     * {@link #getVisFollow()}. Such a layer stays where the look draws it and moves only by how far
     * the object has moved, grown and turned since; a follow without an entry snaps the layer onto
     * the object. Persisted by ProjectStorage.
     */
    @NonNull private final java.util.TreeMap<String, String> visFollowBase = new java.util.TreeMap<>();

    @NonNull public java.util.TreeMap<String, String> getVisFollowBase() { return visFollowBase; }

    /**
     * What a follow copies (R8, as Studio's link chooses Position / Size / Rotation): the letters
     * of the parts it copies, "p" position, "s" size, "r" rotation, under the same key as
     * {@link #getVisFollow()}. No entry = all three. Persisted by ProjectStorage.
     */
    @NonNull private final java.util.TreeMap<String, String> visFollowParts = new java.util.TreeMap<>();

    @NonNull public java.util.TreeMap<String, String> getVisFollowParts() { return visFollowParts; }
    @NonNull public java.util.Map<String, LinkPose> getVisFollowRefs() { return visFollowRefs; }

    /**
     * Picture layers of a VisLab look that show a Studio picture, title, sprite, video or the main
     * video instead of their own picture (roadmap R9), so every VisLab picture effect (pump, shake,
     * halo, split, tint) works on it. Same keys as {@link #getVisFollow()}; the value is the item's
     * id, or {@link #SHOW_MAIN_VIDEO}. Persisted by ProjectStorage.
     */
    @NonNull private final java.util.TreeMap<String, String> visShow = new java.util.TreeMap<>();
    /**
     * The shown items, resolved by {@link Timeline#resolveSpaceLinks()}: a picture, title or sprite
     * (its {@link LinkPose}), an overlay video (its {@link Clip}), or the {@link Timeline} itself for
     * the main video. Plain objects, so this model stays free of the renderers' Android types.
     */
    @NonNull private final transient java.util.Map<String, Object> visShowRefs = new java.util.HashMap<>();
    /** The id a picture layer shows when it shows the main video (whatever clip plays there). */
    public static final String SHOW_MAIN_VIDEO = "main-video";

    @NonNull public java.util.TreeMap<String, String> getVisShow() { return visShow; }
    @NonNull public java.util.Map<String, Object> getVisShowRefs() { return visShowRefs; }

    /** The key a follow is stored under. */
    @NonNull public static String visFollowKey(@NonNull String lookId, int layerIndex) {
        return lookId + "/" + layerIndex;
    }

    /** The VisLab values, each keyframable: the look over time, Reactivity, Fade (S4). */
    @NonNull private final VisLabKeys visKeys = new VisLabKeys();

    @NonNull public VisLabKeys getVisKeys() { return visKeys; }

    /** The VisLab look drawn at {@code timelineMs} (its held look keys win), or null = classic. */
    @Nullable public String visLookAt(long timelineMs) {
        return visKeys.lookAt(visLook, localTime(timelineMs));
    }

    /** True when a VisLab look draws at any moment (the base look or a look key). */
    public boolean usesVisLab() { return visLook != null || visKeys.anyLookKeyIsVisLab(); }

    public float visReactAt(long timelineMs) { return visKeys.reactAt(localTime(timelineMs)); }
    /** Any VisLab value ({@code VisLabKeys.VALUES}) at {@code timelineMs}. */
    public float visValueAt(@NonNull String key, long timelineMs) { return visKeys.at(key, localTime(timelineMs)); }
    public float visFadeAt(long timelineMs) { return visKeys.fadeAt(localTime(timelineMs)); }

    /**
     * How the WHOLE visualizer mixes with what is beneath it: the same wire values a picture and a
     * PiP carry as {@code overlayBlendMode} ({@link BlendModes#ALL}), picked from the same list in
     * the same drawer tab. "NORMAL" is plain alpha-over, exactly what a visualizer always did.
     * Persisted by ProjectStorage only when it is not NORMAL (absent = NORMAL), so every older
     * project loads unchanged.
     */
    @NonNull private String overlayBlendMode = BlendModes.NORMAL;

    @NonNull public String getOverlayBlendMode() { return overlayBlendMode; }

    public void setOverlayBlendMode(@Nullable String mode) {
        this.overlayBlendMode = mode == null ? BlendModes.NORMAL : mode;
    }

    /**
     * True when this visualizer must leave the export's Canvas path for a shader, because a blend
     * against the video has no Canvas expression: a {@code BitmapOverlay} can only alpha-over the
     * frame. ExportManager asks it to decide which pass a visualizer rides; the Canvas pass is
     * handed only the visualizers for which this is false, so a visualizer is never drawn twice
     * (once blended, once plain on top) and never dropped.
     */
    public boolean wantsExportBlend() {
        return BlendModes.modeCode(overlayBlendMode) != 0;
    }

    /**
     * Its mask (STU-maskwhere), the same spec a picture and a title carry; its keys run on the film's clock. Null = none, and then
     * nothing is saved, so every older project saves as before.
     */
    @Nullable private CompositingSpec compositing;

    @Nullable public CompositingSpec getCompositing() { return compositing; }
    public void setCompositing(@Nullable CompositingSpec c) { compositing = c; }

    /** Its pose on the film's clock, for a mask that moves with it: {@code TextOverlayItem.timelinePose}'s twin, its width as the size. */
    @NonNull
    public KeyframeSet timelinePose() {
        KeyframeSet out = new KeyframeSet();
        pose(out, KeyframeSet.X, KeyframeSet.X, centerX);
        pose(out, KeyframeSet.Y, KeyframeSet.Y, centerY);
        pose(out, KeyframeSet.SCALE, VIZ_WIDTH, widthFraction);
        pose(out, KeyframeSet.ROTATION, KeyframeSet.ROTATION, rotationDeg);
        return out;
    }

    private void pose(KeyframeSet out, String as, String from, float unkeyed) {
        com.fadcam.ui.faditor.keyframe.KeyframeTrack src = keyframes.get(from), dst = out.getOrCreate(as);
        if (src == null || src.keyframes.isEmpty()) {
            dst.put(0L, unkeyed, com.fadcam.ui.faditor.keyframe.Easing.LINEAR);
            return;
        }
        for (com.fadcam.ui.faditor.keyframe.Keyframe k : src.keyframes) dst.put(k.timeMs + startMs, k.value, k.easing);
    }

    /** {@link #timelinePose} when a mask moves with it, else null. */
    @Nullable
    public KeyframeSet maskLinkPose() {
        return compositing != null && compositing.hasLinkedMask() ? timelinePose() : null;
    }

    /** The mask as it stands at this moment of the film. */
    @Nullable
    public CompositingSpec compositingAt(long timelineMs, float frameW, float frameH) {
        return MaskAnimator.resolve(compositing, maskLinkPose(), timelineMs, frameW, frameH);
    }

    /** Normalized placement in canvas coords [0,1]. */
    private float centerX = 0.5f;
    private float centerY = 0.5f;
    private float widthFraction = 0.8f;
    private float heightFraction = 0.25f;
    private float rotationDeg = 0f;

    // FADE_KNOBS §2.5: opacity fade durations (0 = none). Timeline affordance + persistence;
    // preview/export alpha application is the scheduled follow-up (same gap as image fades).
    private long fadeInMs = 0;
    private long fadeOutMs = 0;

    public long getFadeInMs() { return fadeInMs; }
    public long getFadeOutMs() { return fadeOutMs; }
    public void setFadeInMs(long ms) { this.fadeInMs = Math.max(0, ms); }
    public void setFadeOutMs(long ms) { this.fadeOutMs = Math.max(0, ms); }

    /** FADE_KNOBS §2.5: opacity multiplier 0..1 at an absolute timeline time. No keyframes on
     *  this host, so this IS the whole opacity chain — preview + export multiply by it. */
    public float fadeFactorAt(long timelineMs) {
        if (fadeInMs <= 0 && fadeOutMs <= 0) return 1f;
        long local = Math.max(0, timelineMs - startMs);
        long dur = (endMs == Long.MAX_VALUE ? local + fadeOutMs + 1 : endMs - startMs);
        if (fadeInMs > 0 && local < fadeInMs) return (float) local / (float) fadeInMs;
        if (fadeOutMs > 0 && local > dur - fadeOutMs) {
            return Math.max(0f, (float) (dur - local) / (float) fadeOutMs);
        }
        return 1f;
    }

    /**
     * Runtime-only mapping from output (edited) timeline time to the driving clip's SOURCE audio
     * time, so the visualizer reads the right part of the waveform when the clip is trimmed or
     * sped up. NOT persisted — the host refreshes it from the bound clip (inPoint + speed). Defaults
     * (in=0, speed=1) reproduce the old naive {@code playhead - start} mapping.
     */
    private transient long runtimeSourceInMs = 0;
    private transient float runtimeSpeed = 1f;
    /** If true, the source time wraps modulo runtimeTrimDurationMs (for looped clips). */
    private transient boolean runtimeHasLoopExtension = false;
    /** Trimmed duration of the driving clip (for loop wrapping). */
    private transient long runtimeTrimDurationMs = 0;

    public WaveformOverlayInstance(@NonNull String styleId) {
        this(UUID.randomUUID().toString(), styleId);
    }

    public WaveformOverlayInstance(@NonNull String id, @NonNull String styleId) {
        this.id = id;
        this.styleId = styleId;
    }

    @NonNull public String getId() { return id; }

    @NonNull public String getStyleId() { return styleId; }
    public void setStyleId(@NonNull String styleId) { this.styleId = styleId; }

    @Nullable public String getAudioSourceRef() { return audioSourceRef; }
    public void setAudioSourceRef(@Nullable String ref) { this.audioSourceRef = ref; }

    public long getStartMs() { return startMs; }
    public long getEndMs() { return endMs; }
    public void setTimeRange(long startMs, long endMs) {
        long before = this.startMs;
        this.startMs = Math.max(0, startMs);
        this.endMs = Math.max(this.startMs + 1, endMs);
        // Keys are stored relative to the start, so moving the start must move them the other
        // way or they would slide along the timeline with it (same rule as sprites).
        if (this.startMs != before && !keyframes.isEmpty()) keyframes.shiftAll(before - this.startMs);
        if (this.startMs != before) visKeys.shiftAll(before - this.startMs);   // the look's keys keep their place as well
    }

    /** Move it: its keys come along. ({@link #setTimeRange} is a trim: they keep their place on the timeline.) */
    public void moveTimeRange(long startMs, long endMs) {
        final long before = this.startMs;
        setTimeRange(startMs, endMs);
        if (this.startMs == before) return;
        if (!keyframes.isEmpty()) keyframes.shiftAll(this.startMs - before);
        visKeys.shiftAll(this.startMs - before);
        KeyRide.by(null, null, compositing, null, this.startMs - before);
    }

    @Nullable public String getAttachedClipId() { return attachedClipId; }
    public void setAttachedClipId(@Nullable String clipId) { this.attachedClipId = clipId; }
    public boolean isAttached() { return attachedClipId != null; }
    public long getAttachOffsetMs() { return attachOffsetMs; }
    public void setAttachOffsetMs(long v) { this.attachOffsetMs = Math.max(0, v); }
    public long getAttachDurationMs() { return attachDurationMs; }
    public void setAttachDurationMs(long v) { this.attachDurationMs = Math.max(1, v); }
    public boolean isStratified() { return stratified; }
    public void setStratified(boolean v) { this.stratified = v; }

    public float getCenterX() { return centerX; }
    public float getCenterY() { return centerY; }
    public void setCenter(float x, float y) {
        this.centerX = clamp01(x);
        this.centerY = clamp01(y);
    }

    public float getWidthFraction() { return widthFraction; }
    public float getHeightFraction() { return heightFraction; }
    public void setSize(float widthFraction, float heightFraction) {
        this.widthFraction = Math.max(0.05f, Math.min(1f, widthFraction));
        this.heightFraction = Math.max(0.05f, Math.min(1f, heightFraction));
    }

    public float getRotationDeg() { return rotationDeg; }
    public void setRotationDeg(float deg) { this.rotationDeg = deg; }

    // ── LINKED TO A PARENT (SPEC_20260924_LINKING) ─────────────────────────────────────────
    // Owner, 2026-09-25: "why can't sprites and visualizers follow?" A visualizer has no
    // keyframes, so its own pose is its statics; the animated* getters are the WORLD pose the
    // renderers draw. Its "size" for a link is its width; height scales with it.

    @Nullable private SpaceLink spaceLink;

    @Nullable @Override public SpaceLink getSpaceLink() { return spaceLink; }
    @Override public void setSpaceLink(@Nullable SpaceLink l) { spaceLink = l; }

    // ── KEYFRAMES (owner, 2026-09-29: position, width, height and rotate lacked the keyframe
    // helper) ─────────────────────────────────────────────────────────────────────────────────
    // The same KeyframeSet every other object carries. Tracks: X, Y, VIZ_WIDTH, VIZ_HEIGHT, ROTATION. Keys
    // are relative to the visualizer's own start, like sprites. The animated* getters below are
    // the pose the preview and the export draw; with no keys they are the statics.

    /** The width and height fractions' tracks. */
    public static final String VIZ_WIDTH = "viz_w";
    public static final String VIZ_HEIGHT = "viz_h";

    @NonNull private final KeyframeSet keyframes = new KeyframeSet();

    private long localTime(long timelineMs) { return Math.max(0L, timelineMs - startMs); }

    /** True when any property has keys; the export then places the slot per frame. */
    public boolean isArmed() { return !keyframes.isEmpty(); }

    public float ownCenterX(long t) { return keyframes.valueAt(KeyframeSet.X, localTime(t), centerX); }
    public float ownCenterY(long t) { return keyframes.valueAt(KeyframeSet.Y, localTime(t), centerY); }
    public float ownWidthFraction(long t) {
        return keyframes.valueAt(VIZ_WIDTH, localTime(t), widthFraction);
    }
    public float ownHeightFraction(long t) {
        return keyframes.valueAt(VIZ_HEIGHT, localTime(t), heightFraction);
    }
    public float ownRotation(long t) {
        return keyframes.valueAt(KeyframeSet.ROTATION, localTime(t), rotationDeg);
    }

    /** Key every pose track at {@code timelineMs} from the current statics. */
    public void addKeyframeAt(long timelineMs) {
        long t = localTime(timelineMs);
        com.fadcam.ui.faditor.keyframe.Easing ease = com.fadcam.ui.faditor.keyframe.Easing.EASE_IN_OUT;
        keyframes.getOrCreate(KeyframeSet.X).put(t, centerX, ease);
        keyframes.getOrCreate(KeyframeSet.Y).put(t, centerY, ease);
        keyframes.getOrCreate(VIZ_WIDTH).put(t, widthFraction, ease);
        keyframes.getOrCreate(VIZ_HEIGHT).put(t, heightFraction, ease);
        keyframes.getOrCreate(KeyframeSet.ROTATION).put(t, rotationDeg, ease);
    }

    /** Write ONE property as a key at {@code timelineMs}, anchoring the other pose tracks so
     *  the rest of the pose does not drift between keys. */
    public void addPropertyKeyframeAt(@NonNull String property, long timelineMs, float value) {
        long t = localTime(timelineMs);
        com.fadcam.ui.faditor.keyframe.Easing ease = com.fadcam.ui.faditor.keyframe.Easing.EASE_IN_OUT;
        keyframes.getOrCreate(KeyframeSet.X).put(t, ownCenterX(timelineMs), ease);
        keyframes.getOrCreate(KeyframeSet.Y).put(t, ownCenterY(timelineMs), ease);
        keyframes.getOrCreate(VIZ_WIDTH).put(t, ownWidthFraction(timelineMs), ease);
        keyframes.getOrCreate(VIZ_HEIGHT).put(t, ownHeightFraction(timelineMs), ease);
        float v = value;
        if (VIZ_WIDTH.equals(property)) v = Math.max(0.1f, Math.min(1f, value));
        else if (VIZ_HEIGHT.equals(property)) v = Math.max(0.05f, Math.min(1f, value));
        keyframes.getOrCreate(property).put(t, v, ease);
    }

    @Override public float animatedCenterX(long t) {
        if (!isLinked()) return ownCenterX(t);
        float[] w = new float[2];
        spaceLink.toWorld(ownCenterX(t), ownCenterY(t), t, w);
        return w[0];
    }

    @Override public float animatedCenterY(long t) {
        if (!isLinked()) return ownCenterY(t);
        float[] w = new float[2];
        spaceLink.toWorld(ownCenterX(t), ownCenterY(t), t, w);
        return w[1];
    }

    @Override public float animatedSizeFraction(long t) { return animatedWidthFraction(t); }

    public float animatedWidthFraction(long t) {
        float own = ownWidthFraction(t);
        return isLinked() ? spaceLink.sizeToWorld(own, t) : own;
    }

    public float animatedHeightFraction(long t) {
        float own = ownHeightFraction(t);
        return isLinked() ? spaceLink.sizeToWorld(own, t) : own;
    }

    @Override public float animatedRotation(long t) {
        float own = ownRotation(t);
        return isLinked() ? spaceLink.rotToWorld(own, t) : own;
    }

    /** A visualizer has no opacity of its own: 1, times its parent's when that is linked. */
    @Override public float animatedOpacity(long t) {
        return isLinked() ? spaceLink.opacityToWorld(1f, t) : 1f;
    }

    @Override public float getSizeFraction() { return widthFraction; }

    @Override public void setSizeFraction(float f) {
        float ratio = widthFraction > 1e-4f ? f / widthFraction : 1f;
        setSize(f, heightFraction * ratio);
    }

    @Override public float getOpacity() { return 1f; }
    @Override public void setOpacity(float o) { /* no opacity of its own */ }

    @NonNull @Override
    public com.fadcam.ui.faditor.keyframe.KeyframeSet getKeyframes() { return keyframes; }

    @Override public boolean isVisibleAt(long t) {
        return !hidden && t >= startMs && t <= endMs;
    }

    /** The statics AND the keys, so one undo step reverses a keyed edit as well. */
    public static final class PoseSnapshot {
        public final float[] a;
        public final KeyframeSet keys;
        PoseSnapshot(float[] a, KeyframeSet keys) { this.a = a; this.keys = keys; }
    }

    @NonNull @Override public Object snapshotPose() {
        return new PoseSnapshot(new float[]{centerX, centerY, widthFraction, heightFraction,
                rotationDeg}, keyframes.copy());
    }

    @Override public void restorePose(@NonNull Object s) {
        PoseSnapshot p = (PoseSnapshot) s;
        float[] a = p.a;
        centerX = a[0]; centerY = a[1]; widthFraction = a[2]; heightFraction = a[3]; rotationDeg = a[4];
        keyframes.copyFrom(p.keys);
    }

    public int getJustify() { return justify; }
    public void setJustify(int justify) { this.justify = justify; }
    /** Cycle bottom → center → top. (Auto-snap-to-wall will later make Top mostly redundant.) */
    public void cycleJustify() { this.justify = ((justify < 0 ? 0 : justify) + 1) % 3; }

    public int getDataMode() { return dataMode; }
    public void setDataMode(int dataMode) { this.dataMode = dataMode; }
    /** Cycle amplitude wave ↔ frequency spectrum. */
    public void cycleDataMode() { this.dataMode = ((dataMode < 0 ? 0 : dataMode) + 1) % 2; }

    public boolean isHorizontalMirror() { return horizontalMirror; }
    public void setHorizontalMirror(boolean v) { this.horizontalMirror = v; }
    public void toggleHorizontalMirror() { this.horizontalMirror = !this.horizontalMirror; }

    public int getCenterMode() { return centerMode; }
    public void setCenterMode(int centerMode) { this.centerMode = centerMode; }
    /** Cycle off → centre-low → centre-high. */
    public void cycleCenterMode() {
        int v = centerMode < 0 ? 0 : centerMode + 1;
        if (v > 1) v = -1;
        this.centerMode = v;
    }

    public int getRenderMode() { return renderMode; }
    public void setRenderMode(int renderMode) { this.renderMode = renderMode; }
    /** Toggle 0↔1. */
    public void toggleRenderMode() { this.renderMode = this.renderMode == 0 ? 1 : 0; }

    public float getRadialRingSize() { return radialRingSize; }
    public void setRadialRingSize(float v) { this.radialRingSize = Math.max(0.05f, Math.min(0.95f, v)); }

    /** Lowest frequency to display (Hz). */
    private int frequencyRangeLowHz = 20;
    /** Highest frequency to display (Hz). */
    private int frequencyRangeHighHz = 20000;
    /** Override number of bars/bands (0 = use the style preset's bandCount). */
    private int bandCountOverride = 0;

    public int getFrequencyRangeLowHz() { return frequencyRangeLowHz; }
    public void setFrequencyRangeLowHz(int hz) { this.frequencyRangeLowHz = Math.max(1, Math.min(22000, hz)); }
    public int getFrequencyRangeHighHz() { return frequencyRangeHighHz; }
    public void setFrequencyRangeHighHz(int hz) { this.frequencyRangeHighHz = Math.max(frequencyRangeLowHz + 1, Math.min(22000, hz)); }
    public int getBandCountOverride() { return bandCountOverride; }
    public void setBandCountOverride(int v) { this.bandCountOverride = Math.max(0, Math.min(256, v)); }

    /** Visualizer-studio Phase 3: per-instance bar width/gap overrides (0 = use preset). */
    private float barWidthOverrideDp = 0f;
    private float barGapOverrideDp = 0f;

    public float getBarWidthOverrideDp() { return barWidthOverrideDp; }
    public void setBarWidthOverrideDp(float dp) { this.barWidthOverrideDp = Math.max(0f, Math.min(48f, dp)); }
    public float getBarGapOverrideDp() { return barGapOverrideDp; }
    public void setBarGapOverrideDp(float dp) { this.barGapOverrideDp = Math.max(0f, Math.min(24f, dp)); }

    @Nullable public String getColorOverride() { return colorOverride; }
    /** Setting a solid colour clears any gradient override (the two are mutually exclusive). */
    public void setColorOverride(@Nullable String hex) {
        this.colorOverride = (hex == null || hex.isEmpty()) ? null : hex;
        if (this.colorOverride != null) {
            this.gradientStartOverride = null;
            this.gradientEndOverride = null;
        }
    }

    public float getSensitivityOverride() { return sensitivityOverride; }
    public void setSensitivityOverride(float s) { this.sensitivityOverride = Math.max(0f, s); }

    @Nullable public String getCustomStyleJson() { return customStyleJson; }
    /** Set (or clear, when null/empty) the inline custom-layer-stack JSON — see {@link #customStyleJson}. */
    public void setCustomStyleJson(@Nullable String json) {
        this.customStyleJson = (json == null || json.isEmpty()) ? null : json;
    }

    @Nullable public String getGradientStartOverride() { return gradientStartOverride; }
    @Nullable public String getGradientEndOverride() { return gradientEndOverride; }
    /** Setting a gradient clears any solid colour override (mutually exclusive). Null pair clears it. */
    public void setGradientOverride(@Nullable String start, @Nullable String end) {
        if (start == null || start.isEmpty() || end == null || end.isEmpty()) {
            this.gradientStartOverride = null;
            this.gradientEndOverride = null;
            return;
        }
        this.gradientStartOverride = start;
        this.gradientEndOverride = end;
        this.colorOverride = null;
    }

    /** Apply this instance's per-visualizer overrides onto a base preset style (preview + export share this). */
    @NonNull
    public WaveformStyle applyOverrides(@NonNull WaveformStyle base) {
        WaveformStyle s = base;
        if (gradientStartOverride != null && gradientEndOverride != null) {
            s = s.withGradientOverride(gradientStartOverride, gradientEndOverride);
        } else if (colorOverride != null) {
            s = s.withColorOverride(colorOverride);
        }
        if (sensitivityOverride > 0f) s = s.withSensitivity(sensitivityOverride);
        if (barWidthOverrideDp > 0f || barGapOverrideDp > 0f) {
            // The with-* helpers above return copies; if none applied we must copy
            // before mutating so the shared preset object is never written through.
            if (s == base) s = base.copy();
            if (barWidthOverrideDp > 0f) s.barWidthDp = barWidthOverrideDp;
            if (barGapOverrideDp > 0f) s.barGapDp = barGapOverrideDp;
        }
        return s;
    }

    /** Set the source-time mapping from the bound clip (runtime only, not persisted). */
    public void setSourceMapping(long sourceInMs, float speed) {
        this.runtimeSourceInMs = Math.max(0, sourceInMs);
        this.runtimeSpeed = speed <= 0 ? 1f : speed;
    }

    public long getRuntimeSourceInMs() { return runtimeSourceInMs; }
    public float getRuntimeSpeed() { return runtimeSpeed; }

    /** Enable loop extension wrapping so the visualizer repeats its animation
     *  through the extension region. */
    public void setLoopExtension(long trimDurationMs) {
        this.runtimeHasLoopExtension = trimDurationMs > 0;
        this.runtimeTrimDurationMs = Math.max(1, trimDurationMs);
    }

    /**
     * Map an output (edited) timeline timestamp to the driving clip's absolute SOURCE audio time,
     * accounting for the clip's trim in-point and speed: {@code in + (outputMs - start) * speed}.
     * For clips with loop extension, the output-time position wraps modulo the trimmed duration
     * so the visualizer continues to animate through the extension region; speed is applied
     * AFTER wrapping to avoid shortening the source cycle.
     */
    public long mapToSourceMs(long outputMs) {
        long local = Math.max(0, outputMs - startMs);
        if (!runtimeHasLoopExtension || runtimeTrimDurationMs <= 0) {
            return runtimeSourceInMs + (long) (local * runtimeSpeed);
        }
        long offsetInCycle = local % runtimeTrimDurationMs;
        return runtimeSourceInMs + (long) (offsetInCycle * runtimeSpeed);
    }

    private static float clamp01(float v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }
}
