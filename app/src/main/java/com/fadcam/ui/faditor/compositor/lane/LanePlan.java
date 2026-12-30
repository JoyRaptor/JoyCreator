package com.fadcam.ui.faditor.compositor.lane;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.compositor.AuthoredSpriteMeshExposure;
import com.fadcam.ui.faditor.compositor.LayerPreviewController;
import com.fadcam.ui.faditor.layers.BlendMode;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.transcript.CaptionAnimator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * C4a (STU-7, tasks/motionblur/C4_COMPOSITOR_DESIGN.md): the bottom-to-top draw list for TRUE
 * layer order, the input of the shared lane compositor.
 *
 * <p>Built on {@link LayerPreviewController#orderedVisualItems}, which already is the one visual
 * ordering (lane zIndex, band-position tie-break, hidden lanes and per-object eyes applied once).
 * In true order nothing else reorders it: an effect layer changes every entry below it, a PiP
 * sits exactly where its lane is, and text, pictures, sprites and visualisers keep their lane
 * position instead of the legacy fixed surfaces. The spine clip is always the bottom (it is not
 * a lane item) and captions are always on top (they are owned by clips, not lanes), so neither
 * appears in {@link #entries()}.
 *
 * <p>{@link #legacyLooksTheSame} answers whether today's (legacy) pipeline already draws a
 * project in this order. It is deliberately conservative: when it says yes, switching that
 * project to the lane compositor cannot change its look; when unsure it says no and the project
 * keeps the legacy route.
 *
 * <p>Pure: reads the timeline, holds no GL, no time filter (z order does not depend on time;
 * hosts already know which items are live at t).
 */
public final class LanePlan {

    /** What an entry draws. */
    public enum Kind { PIP, IMAGE, TEXT, SPRITE, VISUALIZER, ADJUSTMENT }

    /** One draw, bottom to top. */
    public static final class Entry {
        @NonNull public final Kind kind;
        @NonNull public final String id;
        @NonNull public final String laneId;
        @NonNull public final TimedItem item;

        Entry(@NonNull Kind kind, @NonNull String id, @NonNull String laneId, @NonNull TimedItem item) {
            this.kind = kind;
            this.id = id;
            this.laneId = laneId;
            this.item = item;
        }

        /** PiPs and effect layers: the items the legacy pipeline interleaves in lane order. */
        public boolean composited() { return kind == Kind.PIP || kind == Kind.ADJUSTMENT; }

        @Override public String toString() { return kind + ":" + id; }
    }

    private final List<Entry> entries;

    private LanePlan(List<Entry> entries) { this.entries = Collections.unmodifiableList(entries); }

    /** The true-order plan for a timeline. */
    @NonNull
    public static LanePlan of(@NonNull Timeline timeline) {
        List<Entry> out = new ArrayList<>();
        // Visualizers stack like any other lane (owner 12-13): their rows sit in the one visual
        // band (Timeline#getVisualBand) wherever Move up/down put them, so every lane above,
        // effect layers included, covers or changes them, and they cover every lane below. A row
        // never moved stays at the bottom, as before (STU-7g). They are not in getLayers(); each
        // has a row of its own. Everything else keeps orderedVisualItems' one ordering: the band
        // walked bottom to top is that ordering (z ascending, lower row first on a tie).
        List<LayerPreviewController.VisualItem> lanes = LayerPreviewController.orderedVisualItems(timeline);
        List<com.fadcam.ui.faditor.layers.Track> band = timeline.getVisualBand();
        java.util.Set<String> vizRows = new java.util.HashSet<>();
        for (com.fadcam.ui.faditor.layers.Track lane : timeline.getVisualizerTracks()) vizRows.add(lane.getId());
        int next = 0;
        for (int b = band.size() - 1; b >= 0; b--) {
            com.fadcam.ui.faditor.layers.Track lane = band.get(b);
            if (!vizRows.contains(lane.getId())) {
                // This lane's items, already filtered (hidden lane, per-object eye) and in order.
                while (next < lanes.size() && lanes.get(next).lane.getId().equals(lane.getId())) {
                    LayerPreviewController.VisualItem v = lanes.get(next++);
                    Kind kind = kindOf(v.item);
                    if (kind != null) out.add(new Entry(kind, v.item.getId(), v.lane.getId(), v.item));
                }
                continue;
            }
            if (lane.isHidden()) continue;
            for (TimedItem item : lane.getItems()) {
                if (item.getWaveform() != null) out.add(new Entry(Kind.VISUALIZER, item.getId(), lane.getId(), item));
            }
        }
        // Belt and braces: anything the band walk did not reach keeps its place on top of the
        // lanes it did (cannot happen while both read getLayers()).
        while (next < lanes.size()) {
            LayerPreviewController.VisualItem v = lanes.get(next++);
            Kind kind = kindOf(v.item);
            if (kind != null) out.add(new Entry(kind, v.item.getId(), v.lane.getId(), v.item));
        }
        return new LanePlan(out);
    }

    @NonNull
    public List<Entry> entries() { return entries; }

    /**
     * Everything an effect layer at {@code index} changes: the entries below it, bottom to top
     * (the spine clip is below all of them). Throws if {@code index} is not an effect layer.
     */
    @NonNull
    public List<Entry> scopeBelow(int index) {
        if (entries.get(index).kind != Kind.ADJUSTMENT) {
            throw new IllegalArgumentException("not an effect layer: " + entries.get(index));
        }
        return entries.subList(0, index);
    }

    /**
     * Whether the legacy pipeline already draws this timeline in true order, so it may move to
     * the lane compositor without any change in look. Yes only when ALL of these hold:
     * <ol>
     *   <li>every PiP and effect layer sits below every text, picture, sprite and visualiser
     *       (legacy draws those after the PiP/effect walk, ungraded; true order would grade a
     *       text an effect layer sits above, and legacy sends equal-z lanes above the video
     *       whatever their band row);</li>
     *   <li>above that, the fixed legacy surfaces' type order holds: visualisers, then sprites,
     *       then text and pictures (one surface, kept in lane order);</li>
     *   <li>no item has a blend mode, a picture blend, or text effects of its own (legacy moves
     *       those to separate passes in its own places);</li>
     *   <li>no sprite takes the GL sprite route (mesh or blend), which legacy interleaves.</li>
     * </ol>
     */
    public boolean legacyLooksTheSame() {
        int lastComposited = -1;
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).composited()) lastComposited = i;
        int rank = 0;
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            if (e.composited()) {
                if (i > 0 && !entries.get(i - 1).composited()) return false;   // rule 1
                continue;
            }
            if (i < lastComposited) return false;                              // rule 1
            int r = surfaceRank(e.kind);
            if (r < rank) return false;                                        // rule 2
            rank = r;
            if (!plain(e)) return false;                                       // rules 3, 4
        }
        return true;
    }

    /**
     * Project-policy gate for the ordered export path. The compositor still checks its own
     * supported item and piece types after this. The legacy allow-list follows the C4b pixel corpus.
     */
    @Nullable
    public String projectExportFallback(boolean trueLayerOrder) {
        if (entries.isEmpty()) return "no ordered lane items";
        if (trueLayerOrder) return null;
        if (!legacyLooksTheSame()) return "legacy lane order differs";
        for (Entry entry : entries) {
            if (entry.kind != Kind.IMAGE && entry.kind != Kind.ADJUSTMENT) {
                return "legacy pixel equivalence unverified: " + entry.kind;
            }
            // Masked, keyed and bent ones too: a project saved in the old order keeps its old look.
            TextOverlayItem picture = entry.item.getTextOverlay();
            if (picture != null && picture.wantsGlExport()) return "legacy picture " + entry.id;
        }
        return null;
    }

    /**
     * Both hosts draw this picture alone, in its lane. A blend, a mask, a key, effects of its own and a bend too
     * (STU-fxexport, STU-maskfx): one such picture used to send the whole project back to the old order, where the
     * preview and the film put it on different sides of an effect layer. Each host draws it with the pass its old
     * route used, so only its place in the stack changes. Still refused: a linked picture, and one with an entrance.
     */
    public static boolean supportsOrderedPicture(@Nullable TextOverlayItem picture) {
        return picture != null && picture.isImage() && !picture.isLinked()
                && CaptionAnimator.parsePreset(picture.getTextAnimPreset()) == CaptionAnimator.Preset.NONE;
    }

    /**
     * The whole plan fits the ordered producer domain: {@link LaneRoute#planFallback} is null. The
     * same rule export applies, so preview and export agree (STU-7 S1).
     */
    public boolean supportsOrderedPreview(boolean trueLayerOrder,
                                          @NonNull List<com.fadcam.ui.faditor.sprite.SpriteSheet> sheets) {
        return LaneRoute.planFallback(this, trueLayerOrder, sheets) == null;
    }

    /** The host checks atlas metadata and can fall back if its cell source is missing. */
    public static boolean supportsOrderedSprite(@Nullable SpriteOverlayItem sprite) {
        return sprite != null && !sprite.isLinked() && !sprite.hasAvatarPerformance()
                && (!sprite.wantsGl()
                || AuthoredSpriteMeshExposure.supportsDirectMesh(sprite))
                && !sprite.hasCornerPin();   // frame presets: both hosts resolve the cell (STU-7g, 12-10)
    }

    private static int surfaceRank(Kind kind) {
        switch (kind) {
            case VISUALIZER: return 0;
            case SPRITE: return 1;
            default: return 2;   // TEXT and IMAGE share the text surface
        }
    }

    private static boolean plain(Entry e) {
        if (e.item.getBlendMode() != null && e.item.getBlendMode() != BlendMode.NORMAL) return false;
        TextOverlayItem t = e.item.getTextOverlay();
        if (t != null) {
            if (t.hasActiveFx()) return false;
            if (t.isImage() && com.fadcam.ui.faditor.model.BlendModes.modeCode(t.getOverlayBlendMode()) != 0) {
                return false;
            }
        }
        com.fadcam.ui.faditor.sprite.SpriteOverlayItem s = e.item.getSprite();
        return s == null || !s.wantsGl();
    }

    @Nullable
    private static Kind kindOf(@NonNull TimedItem item) {
        if (item.getAdjustment() != null) return Kind.ADJUSTMENT;
        Clip clip = item.getClip();
        if (clip != null) return clip.isOverlayClip() ? Kind.PIP : null;
        TextOverlayItem t = item.getTextOverlay();
        if (t != null) return t.isImage() ? Kind.IMAGE : Kind.TEXT;
        if (item.getSprite() != null) return Kind.SPRITE;
        if (item.getWaveform() != null) return Kind.VISUALIZER;
        return null;   // audio, caption spans: not lane-ordered visuals
    }
}
