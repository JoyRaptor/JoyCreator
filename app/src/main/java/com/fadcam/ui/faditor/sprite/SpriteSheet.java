package com.fadcam.ui.faditor.sprite;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A sprite-sheet DEFINITION (PLAN_SPRITE_ANIMATION §Data model): one source image
 * sliced into a named grid of cells, plus reusable animation presets. Stored at
 * project level ({@code FaditorProject.spriteSheets[]}) and round-trippable as a
 * standalone sidecar {@code <name>.sprite.json} next to the PNG — the sidecar is
 * the sharing format, the plugin contract, and what lets the AI "find the sheet
 * and the JSON in the project."
 *
 * <p>Cell numbers are static (index = position in reading order); names/tags are
 * user aliases. The sheet never stores decoded/cache paths — {@link #sheetUri} is
 * the ORIGINAL source only (storage-relative conversion happens in ProjectStorage,
 * exactly like {@code TextOverlayItem.imageUri}).</p>
 */
public class SpriteSheet {

    /** Sidecar/project-JSON schema for this object family (independent of the app's project schema). */
    public static final int SPRITE_SCHEMA_VERSION = 1;

    /** {@link #getKind()} — cells are sub-rects of ONE image, addressed by grid arithmetic. */
    public static final String KIND_GRID = "grid";
    /**
     * {@link #getKind()} — cells are N SEPARATE FILES, addressed by URI
     * (SPEC_IMAGE_SEQUENCE §0.3: <i>"a sheet whose cells are N FILES, not sub-rects of one
     * bitmap… this is the real structural difference and everything else follows from it"</i>).
     *
     * <p>Everything that is not addressing — the frame track, the resolver, presets, end
     * behaviour, the preview view, the export overlay, the timeline tape, the palette, the
     * gesture contract — is shared with grid sheets unchanged. That reuse is the entire reason
     * a sequence is modelled as a KIND of sheet instead of a new object family.</p>
     */
    public static final String KIND_SEQUENCE = "sequence";

    @NonNull private final String id;
    @NonNull private String name;
    /** Original source image URI (project://-relative in storage; never a cache path). */
    @NonNull private String sheetUri;

    // ── Grid geometry (pixels are source-image pixels) ──────────────────
    private int cols = 3;
    private int rows = 3;
    private int marginX = 0;
    private int marginY = 0;
    private int spacingX = 0;
    private int spacingY = 0;
    /** Reading order; only "row-major" is implemented (constant for forward compat). */
    @NonNull private String order = "row-major";

    /** Default playback cadence for presets that don't override it. */
    private float fps = 8f;

    /** Optional background color-to-alpha key (applied ONCE at decode). 0 = none. */
    private int bgKeyColor = 0;
    private float keyTolerance = 0f;

    /** Pivot within a cell, normalized 0..1 (default center). */
    private float pivotX = 0.5f;
    private float pivotY = 0.5f;

    @NonNull private final List<Cell> cells = new ArrayList<>();
    @NonNull private final List<Preset> presets = new ArrayList<>();

    /**
     * P058 onion-skin anchor: the one frame pinned as a faint ghost under whatever frame you are lining
     * up. -1 = none. Written only when set, so every sheet made before it existed round-trips
     * byte-identically, and it rides in the undo snapshots because those are this sheet's JSON.
     * @see OnionAnchor
     */
    private int onionAnchor = -1;

    /**
     * Per-cell NAMES — "idle", "walk_01", "blink" — keyed by cell index.
     *
     * <p>The class note has promised these since it was written ("cell numbers are static;
     * names/tags are user aliases") and the field never existed, so
     * {@code describe_sprite_sheet} reported "any existing cell names" and could only ever find
     * none. This is that field.</p>
     *
     * <p>A MAP rather than a parallel list, deliberately: naming three cells of a sixty-four
     * cell sheet should cost three entries, not sixty-four, and a map cannot fall out of step
     * with the grid the way a positional list would when cols/rows change.</p>
     *
     * <p>Written only when non-empty, so every sheet authored before names existed round-trips
     * byte-identically — the additive rule the rest of this class follows.</p>
     */
    @NonNull private final java.util.Map<Integer, String> cellNames = new java.util.LinkedHashMap<>();

    /**
     * Per-cell alignment, sparse. Identity transforms are never stored, so a sheet that has
     * never been nudged serialises byte-identically to one authored before this existed.
     * @see CellXf
     */
    @NonNull private final java.util.Map<Integer, CellXf> cellXf = new java.util.LinkedHashMap<>();

    /**
     * Mouth shape → cell, keyed by {@code SpectralVisemeAnalyzer.CLASS_NAMES}
     * (REST / AA / EE / OO / CLOSURE / FRIC). The same map shape {@code AvatarRig.visemeMap}
     * already uses, carried on the SHEET so a sheet can arrive lip-sync-ready without a rig
     * having been built first. A cell is not consumed by an assignment — "surprised" stays a
     * usable expression and also answers for OO.
     */
    @NonNull private final java.util.Map<String, Integer> visemeMap = new java.util.LinkedHashMap<>();

    // ── Sequence backing (SPEC_IMAGE_SEQUENCE) ───────────────────────────
    // Additive and inert for every grid sheet that exists: kind defaults to "grid" and
    // frameUris stays empty, so nothing is written and nothing is read differently.

    @NonNull private String kind = KIND_GRID;

    /**
     * For {@link #KIND_SEQUENCE}: the ordered frame files, one per cell, project://-relative in
     * storage exactly like {@link #sheetUri}. Cell index == position in this list.
     *
     * <p><b>All N are real project media.</b> §8 requires every one to be registered with
     * ProjectIntegrity and ProjectConsolidator — a sequence breaks the instant one file is
     * renamed, and "Consolidate project" that copies only {@code sheetUri} would leave the other
     * 239 frames pointing at a folder the project no longer owns.</p>
     */
    @NonNull private final List<String> frameUris = new ArrayList<>();

    /**
     * What dragging this object's edge on the timeline MEANS (§2a). Stored on the SHEET rather
     * than the placed item because it is a property of the material — a rendered animation is a
     * film strip, a photo set is a slideshow — and because a sheet placed twice should not
     * retime differently in each spot for reasons the user cannot see.
     */
    @NonNull private SequenceTiming.ResizeMode resizeMode = SequenceTiming.ResizeMode.RELATIVE;

    public SpriteSheet(@NonNull String id, @NonNull String name, @NonNull String sheetUri) {
        this.id = id;
        this.name = name;
        this.sheetUri = sheetUri;
    }

    public static SpriteSheet create(@NonNull String name, @NonNull String sheetUri) {
        return new SpriteSheet(UUID.randomUUID().toString(), name, sheetUri);
    }

    /** The pinned onion-skin frame, or -1 for none. */
    public int getOnionAnchor() { return onionAnchor; }

    public void setOnionAnchor(int cell) { onionAnchor = cell < 0 ? -1 : cell; }

    // ── Nested value types ───────────────────────────────────────────────

    /** One grid cell: a stable index plus user-editable alias metadata. */
    public static class Cell {
        public final int index;
        @NonNull public String name;
        @NonNull public final List<String> tags = new ArrayList<>();
        public boolean enabled = true;

        public Cell(int index, @NonNull String name) {
            this.index = index;
            this.name = name;
        }

        /** Everything a cell holds, as an independent copy (tags included: audit SP-02). */
        @NonNull
        public Cell copy() {
            Cell c = new Cell(index, name);
            c.tags.addAll(tags);
            c.enabled = enabled;
            return c;
        }
    }

    /**
     * Per-cell ALIGNMENT — the "move the view window on this frame" nudge
     * (SPEC_20260910_SPRITELAB_MODEL §4). Offsets are in CELL SOURCE PIXELS, scale is a
     * multiplier and rotation is degrees, all applied about the sheet's pivot.
     *
     * <p>This is the field that lets a sheet repaired in SpriteLab arrive with its alignment
     * intact instead of flattened into baked pixels. It is applied in exactly one place —
     * {@link SpriteSheetRenderer#drawCell} — which is the single blit every consumer already
     * goes through, so preview, timeline tape and export cannot disagree about it.</p>
     */
    public static class CellXf {
        public float dx, dy;
        public float scale = 1f;
        public float rot;

        public CellXf() {}
        public CellXf(float dx, float dy, float scale, float rot) {
            this.dx = dx; this.dy = dy; this.scale = scale; this.rot = rot;
        }
        /** Nothing to apply — the draw path takes its original, cheaper branch. */
        public boolean isIdentity() {
            return dx == 0f && dy == 0f && rot == 0f && Math.abs(scale - 1f) < 1e-6f;
        }
        @NonNull public CellXf copy() { return new CellXf(dx, dy, scale, rot); }
    }

    /** A reusable frame sequence (fast-follow A authors these; the model ships now). */
    public static class Preset {
        @NonNull public final String id;
        @NonNull public String name;
        /** "loop" | "pingpong" | "once" */
        @NonNull public String type = "loop";
        /** 0 = inherit the sheet's default fps. */
        public float fps = 0f;
        @NonNull public final List<Integer> frames = new ArrayList<>();

        /**
         * Per-frame WEIGHTS (SPEC_IMAGE_SEQUENCE §2), parallel to {@link #frames}.
         *
         * <p>EMPTY means "every frame weighs 1", which is precisely the behaviour presets had
         * before weights existed — so an unweighted preset resolves down the identical code path
         * and serialises byte-identically. See {@link SequenceTiming} for the arithmetic and for
         * why weights ride the preset instead of becoming a parallel model.</p>
         */
        @NonNull public final List<Integer> weights = new ArrayList<>();

        public Preset(@NonNull String id, @NonNull String name) {
            this.id = id;
            this.name = name;
        }

        /** True when any frame is held longer than one tick. */
        public boolean hasWeights() {
            for (Integer w : weights) {
                if (w != null && w != SequenceTiming.DEFAULT_WEIGHT) return true;
            }
            return false;
        }
    }

    // ── Accessors ────────────────────────────────────────────────────────

    @NonNull public String getId() { return id; }
    @NonNull public String getName() { return name; }
    public void setName(@NonNull String name) { this.name = name; }
    @NonNull public String getSheetUri() { return sheetUri; }
    private long decodeRevision, geometryRevision;
    /** Runtime-only versions for consumers holding a decoded sheet or drawing. */
    public long decodeRevision() { return decodeRevision; }
    public long geometryRevision() { return geometryRevision; }

    public void setSheetUri(@NonNull String sheetUri) {
        if (!this.sheetUri.equals(sheetUri)) decodeRevision++;
        this.sheetUri = sheetUri;
    }
    public int getCols() { return cols; }
    public int getRows() { return rows; }
    /**
     * Re-slicing renumbers every cell, so an arrangement made against the old grid is
     * meaningless against the new one — and left in place it points slots at drawings that no
     * longer exist, which renders blank and reads as corruption.
     */
    private void dropOrderIfGridChanged() {
        if (!cellOrder.isEmpty() && cellOrder.size() != cellCount()) cellOrder.clear();
    }

    /**
     * The most cells one sheet may have. Every surface walks all of them on every draw: a grid of a thousand by a
     * thousand froze the app, and froze it again each time the project was opened.
     */
    public static final int MAX_CELLS = 16384;
    /** The longest side the model takes: JoyBrush may hand over a board of up to 4096 cells in one row. */
    public static final int MAX_SIDE = 4096;
    /** The longest side a person can type or drag to in SpriteLab. */
    public static final int MAX_TYPED_SIDE = 256;
    /** The widest margin or spacing, in picture pixels: past any picture, and safe to add up. */
    public static final int MAX_GAP = 16384;

    /** A typed or dragged column or row count that keeps the whole grid within bounds; a longer real sheet keeps its own. */
    public static int sideFor(float want, int now, int other) {
        int most = Math.min(Math.max(MAX_TYPED_SIDE, now), Math.max(1, MAX_CELLS / Math.max(1, other)));
        return Math.max(1, Math.min(most, Math.round(want)));
    }

    /** A typed or dragged margin or spacing: {@code count} of them must leave room for art across {@code side} pixels. */
    public static int gapFor(float want, int side, int count) {
        int most = Math.min(MAX_GAP, Math.max(0, (side - 1) / Math.max(1, count)));
        return Math.max(0, Math.min(most, Math.round(want)));
    }

    public void setGrid(int cols, int rows) {
        geometryRevision++;
        this.cols = Math.max(1, Math.min(MAX_SIDE, cols));
        this.rows = Math.max(1, Math.min(Math.min(MAX_SIDE, MAX_CELLS / this.cols), rows));
        dropOrderIfGridChanged();
    }
    public int getMarginX() { return marginX; }
    public int getMarginY() { return marginY; }
    public int getSpacingX() { return spacingX; }
    public int getSpacingY() { return spacingY; }
    public void setMargins(int marginX, int marginY) {
        geometryRevision++;
        this.marginX = Math.max(0, Math.min(MAX_GAP, marginX));
        this.marginY = Math.max(0, Math.min(MAX_GAP, marginY));
    }
    public void setSpacing(int spacingX, int spacingY) {
        geometryRevision++;
        this.spacingX = Math.max(0, Math.min(MAX_GAP, spacingX));
        this.spacingY = Math.max(0, Math.min(MAX_GAP, spacingY));
    }
    @NonNull public String getOrder() { return order; }
    public float getFps() { return fps; }
    public void setFps(float fps) { this.fps = Math.max(0.1f, fps); }
    public int getBgKeyColor() { return bgKeyColor; }
    public float getKeyTolerance() { return keyTolerance; }
    public void setBgKey(int color, float tolerance) {
        if (bgKeyColor != color || keyTolerance != Math.max(0f, tolerance)) decodeRevision++;
        this.bgKeyColor = color;
        this.keyTolerance = Math.max(0f, tolerance);
    }
    public float getPivotX() { return pivotX; }
    public float getPivotY() { return pivotY; }
    public void setPivot(float x, float y) {
        geometryRevision++;
        this.pivotX = clamp01(x);
        this.pivotY = clamp01(y);
    }
    /**
     * Display slot -> source cell. Empty means identity, which is every untouched sheet.
     *
     * <p><b>The one invariant in this class.</b> Everything a person attaches to a cell — its
     * name, its alignment, its viseme, whether it is enabled — is keyed by the SOURCE cell,
     * and every public accessor below takes a DISPLAY slot and maps through here. So moving a
     * drawing moves all of that with it, which is what JoyRaptor asked for, and "Reset order"
     * puts everything back because none of it was ever attached to the slot.</p>
     *
     * <p>What does NOT follow: a saved animation's frame list, and a FrameTrack key. Those are
     * slot numbers, and that is the point of reordering — you rearrange the sheet so that
     * playing 0,1,2,3 is the animation you meant.</p>
     */
    @NonNull private final List<Integer> cellOrder = new java.util.ArrayList<>();

    /** The drawing shown in display slot {@code display}. */
    public int sourceCell(int display) {
        if (cellOrder.isEmpty() || display < 0 || display >= cellOrder.size()) return display;
        Integer src = cellOrder.get(display);
        return src == null ? display : src;
    }

    /** Which slot a drawing currently sits in. The inverse of {@link #sourceCell}. */
    public int displaySlotOf(int source) {
        if (cellOrder.isEmpty()) return source;
        int at = cellOrder.indexOf(source);
        return at < 0 ? source : at;
    }

    public boolean hasCustomOrder() { return !cellOrder.isEmpty(); }

    /**
     * Adopt another sheet's arrangement wholesale — what the sidecar importer needs.
     *
     * <p>Refused when the grids differ, because a permutation of sixteen slots says nothing
     * about a sheet of twenty.</p>
     */
    public void adoptOrder(@NonNull SpriteSheet other) {
        cellOrder.clear();
        if (other.cellOrder.isEmpty() || other.cellOrder.size() != cellCount()) return;
        cellOrder.addAll(other.cellOrder);
        normaliseOrder();
    }

    /** Put every drawing back where it was drawn. Nothing else has to change. */
    public void resetOrder() { cellOrder.clear(); }

    /** Exchange two slots: A shows what B showed, and vice versa. */
    public void swapCells(int a, int b) {
        if (a == b) return;
        ensureOrder();
        if (a < 0 || b < 0 || a >= cellOrder.size() || b >= cellOrder.size()) return;
        java.util.Collections.swap(cellOrder, a, b);
        normaliseOrder();
    }

    /** Pull a drawing out and drop it in at {@code to}; everything between shuffles up. */
    public void moveCell(int from, int to) {
        if (from == to) return;
        ensureOrder();
        if (from < 0 || to < 0 || from >= cellOrder.size() || to >= cellOrder.size()) return;
        cellOrder.add(to, cellOrder.remove(from));
        normaliseOrder();
    }

    /** Materialise the identity order so it can be permuted. */
    private void ensureOrder() {
        int n = cellCount();
        if (cellOrder.size() == n) return;
        // A re-slice renumbers everything anyway, so an order for a different grid is noise.
        cellOrder.clear();
        for (int i = 0; i < n; i++) cellOrder.add(i);
    }

    /** An order that turned out to be identity is dropped, so the file round-trips unchanged. */
    private void normaliseOrder() {
        for (int i = 0; i < cellOrder.size(); i++) {
            Integer v = cellOrder.get(i);
            if (v == null || v != i) return;
        }
        cellOrder.clear();
    }

    /**
     * The sheets a bake was made from, by name, in merge order. Empty for hand-made sheets.
     *
     * <p>Names rather than ids on purpose: this exists to be READ by a person six weeks later
     * wondering what "Starguy baked baked" is, and an id tells them nothing. It is a record,
     * not a reference — nothing resolves it, so a renamed or removed source does not break it.</p>
     */
    @NonNull private final List<String> bakedFrom = new java.util.ArrayList<>();

    @NonNull public List<String> getBakedFrom() { return bakedFrom; }

    @NonNull public List<Cell> getCells() { return cells; }
    @NonNull public List<Preset> getPresets() { return presets; }

    /** @see #cellNames */
    @NonNull public java.util.Map<Integer, String> getCellNames() { return cellNames; }

    /** @see #cellXf */
    @NonNull public java.util.Map<Integer, CellXf> getCellTransforms() { return cellXf; }

    /** The alignment of the drawing in slot {@code cell}, or null when it has none. */
    @Nullable public CellXf cellTransform(int cell) { return cellXf.get(sourceCell(cell)); }

    /**
     * Set or clear a cell's alignment. An identity transform is CLEARED rather than stored, so
     * "nudge it and put it back" leaves no trace in the file.
     *
     * <p>It used to say the fast draw path returns too. It does, but only on a sheet that has
     * also never been reordered — {@link SpriteGridEditorView} checks both, because a single
     * blit of the whole bitmap can no more show a moved drawing than a nudged one. Stating half
     * a condition in a comment is how the reorder half got missed for a fortnight.</p>
     */
    public void setCellTransform(int cell, @Nullable CellXf t) {
        if (cell < 0 || cell >= cellCount()) return;
        int src = sourceCell(cell);
        if (t == null || t.isIdentity()) cellXf.remove(src);
        else cellXf.put(src, t.copy());
    }

    /** @see #visemeMap */
    @NonNull public java.util.Map<String, Integer> getVisemeMap() { return visemeMap; }

    /** The name of {@code cell}, or {@code null} when it has none. */
    /**
     * What this cell is CALLED.
     *
     * <p>Two places can hold that: {@link #cellNames}, which is what the sidecar JSON and so
     * the assistant read, and {@link Cell#name}, which is what sheets written by the older
     * palette carry. The map wins, but a name that only exists on the cell still answers —
     * a name the AI cannot see is the same as no name at all, and silently having one store
     * disagree with the other is how "0 named" appeared over a sheet with named cells.</p>
     */
    @Nullable public String cellName(int cell) {
        int src = sourceCell(cell);
        String n = cellNames.get(src);
        if (n != null && !n.isEmpty()) return n;
        Cell c = cellAt(cell);
        return c == null || c.name.isEmpty() ? null : c.name;
    }

    /** The viseme the drawing in slot {@code cell} answers for, or null. */
    @Nullable public String visemeOfCell(int cell) {
        int src = sourceCell(cell);
        for (java.util.Map.Entry<String, Integer> e : visemeMap.entrySet()) {
            if (e.getValue() != null && e.getValue() == src) return e.getKey();
        }
        return null;
    }

    /** Point a viseme at the drawing in slot {@code cell}, or clear it with a negative cell. */
    public void assignViseme(@NonNull String viseme, int cell) {
        if (cell < 0) visemeMap.remove(viseme);
        else visemeMap.put(viseme, sourceCell(cell));
    }

    /**
     * Name a cell, or clear the name with a null/blank value.
     *
     * @return false when {@code cell} is outside the grid — a name on a cell that does not
     *         exist is invisible, and silently keeping it would make a typo look like a bug in
     *         whatever failed to display it later.
     */
    public boolean setCellName(int cell, @Nullable String name) {
        int count = Math.max(0, getCols() * getRows());
        if (isSequence()) count = frameUris.size();
        if (cell < 0 || cell >= count) return false;
        int src = sourceCell(cell);
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.isEmpty()) cellNames.remove(src);
        else cellNames.put(src, trimmed);
        // Keep the per-cell record in step. One call, both stores: a caller that updates only
        // one of them is the bug this method exists to make impossible.
        for (Cell c : cells) {
            if (c.index == src) { c.name = trimmed; break; }
        }
        return true;
    }

    // ── Sequence accessors ───────────────────────────────────────────────

    @NonNull public String getKind() { return kind; }
    public boolean isSequence() { return KIND_SEQUENCE.equals(kind); }
    @NonNull public List<String> getFrameUris() { return frameUris; }

    @NonNull public SequenceTiming.ResizeMode getResizeMode() { return resizeMode; }
    public void setResizeMode(@NonNull SequenceTiming.ResizeMode m) { this.resizeMode = m; }

    /** Turn this into a file-backed sequence over {@code uris} (order = cell order). */
    public void setSequenceFrames(@NonNull List<String> uris) {
        decodeRevision++;
        this.kind = KIND_SEQUENCE;
        this.frameUris.clear();
        this.frameUris.addAll(uris);
    }

    /**
     * The frame URI for {@code index}, or null when this is a grid sheet or the index is out of
     * range. Null is the MISSING affordance's input, never a crash — same S7 rule the grid path
     * follows for an unopenable sheetUri.
     *
     * <p>{@code index} is a DISPLAY slot, like every other cell index: a reordered sequence
     * (Swap, Ripple) shows the picture that moved there, so its name, alignment and picture stay
     * together (audit SP-01). The permutation is applied here, once.</p>
     */
    @Nullable
    public String frameUriAt(int index) {
        if (!isSequence() || index < 0 || index >= frameUris.size()) return null;
        int src = sourceCell(index);
        return src >= 0 && src < frameUris.size() ? frameUris.get(src) : null;
    }

    /**
     * The preset that IS this sequence — a sequence's timing lives in exactly one preset holding
     * every frame in order, which is what lets §7's AI treat the whole thing as one integer
     * array. Null for a grid sheet or a sequence whose preset has been deleted.
     */
    @Nullable
    public Preset sequencePreset() {
        if (!isSequence()) return null;
        for (Preset p : presets) if (SEQUENCE_PRESET_ID.equals(p.id)) return p;
        return presets.isEmpty() ? null : presets.get(0);
    }

    /**
     * Fixed id for the sequence preset. Fixed rather than a UUID so §7's tools, the dope sheet
     * and a re-import can all find it without threading an id through, and so a hand-written
     * sidecar can address it.
     */
    public static final String SEQUENCE_PRESET_ID = "sequence";

    /** Build (or rebuild) the sequence preset over the current frame list, keeping weights. */
    @NonNull
    public Preset ensureSequencePreset() {
        Preset p = sequencePreset();
        if (p == null) {
            p = new Preset(SEQUENCE_PRESET_ID, "Sequence");
            p.type = "once";
            presets.add(p);
        }
        List<Integer> kept = SequenceTiming.fit(p.weights, frameUris.size());
        p.frames.clear();
        for (int i = 0; i < frameUris.size(); i++) p.frames.add(i);
        p.weights.clear();
        p.weights.addAll(kept);
        return p;
    }

    /**
     * A full copy under a NEW id — the copy-on-write half of "editing one placement must not
     * retime the others" (user decision, 2026-08-06).
     *
     * <p>fps, resize mode, presets and weights are all sheet-scoped, so two placements of one
     * sheet share them. That is right for STORAGE — a 240-frame sequence should not duplicate
     * its frame list because it was dropped twice — and wrong for EDITING, where dragging one
     * object's edge would silently retime every other copy with no cue on their rows. Cloning at
     * the moment of a sheet-scoped edit keeps both: sharing until it would surprise you.</p>
     *
     * <p>Frame URIs are copied by reference (they are strings pointing at the same files), so
     * this is cheap; nothing on disk is duplicated.</p>
     */
    @NonNull
    public SpriteSheet copyAsNew(@NonNull String newName) {
        SpriteSheet c = new SpriteSheet(UUID.randomUUID().toString(), newName, sheetUri);
        c.kind = kind;
        c.frameUris.addAll(frameUris);
        c.resizeMode = resizeMode;
        c.cols = cols; c.rows = rows;
        c.marginX = marginX; c.marginY = marginY;
        c.spacingX = spacingX; c.spacingY = spacingY;
        c.order = order;
        c.fps = fps;
        c.bgKeyColor = bgKeyColor; c.keyTolerance = keyTolerance;
        c.pivotX = pivotX; c.pivotY = pivotY;
        c.cellNames.putAll(cellNames);
        c.cellOrder.addAll(cellOrder);
        c.bakedFrom.addAll(bakedFrom);
        c.visemeMap.putAll(visemeMap);
        for (java.util.Map.Entry<Integer, CellXf> e : cellXf.entrySet()) {
            c.cellXf.put(e.getKey(), e.getValue().copy());
        }
        for (Cell cell : cells) {
            Cell nc = new Cell(cell.index, cell.name);
            nc.tags.addAll(cell.tags);
            nc.enabled = cell.enabled;
            c.cells.add(nc);
        }
        for (Preset p : presets) {
            // Preset IDS are preserved, not regenerated: a placed item's frame-track key
            // references the preset by id, so a fresh id would leave the copy showing nothing.
            Preset np = new Preset(p.id, p.name);
            np.type = p.type;
            np.fps = p.fps;
            np.frames.addAll(p.frames);
            np.weights.addAll(p.weights);
            c.presets.add(np);
        }
        return c;
    }

    public int cellCount() { return isSequence() ? frameUris.size() : cols * rows; }

    @Nullable
    public Cell cellAt(int index) {
        int src = sourceCell(index);
        for (Cell c : cells) if (c.index == src) return c;
        return null;
    }

    @Nullable
    public Preset presetById(@Nullable String presetId) {
        if (presetId == null) return null;
        for (Preset p : presets) if (p.id.equals(presetId)) return p;
        return null;
    }

    private static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }

    // ── JSON (sidecar format == the project-embedded format) ────────────
    // Sparse-write / tolerant-read, matching ProjectStorage house style. The
    // sheetUri handed in/out here is whatever the caller uses — ProjectStorage
    // converts to/from project://-relative around these calls.

    @NonNull
    public JsonObject toJson() {
        JsonObject j = new JsonObject();
        j.addProperty("spriteSchemaVersion", SPRITE_SCHEMA_VERSION);
        j.addProperty("id", id);
        j.addProperty("name", name);
        j.addProperty("sheetUri", sheetUri);
        // Omitted for grid sheets so every project written before sequences existed round-trips
        // byte-identically — the additive-schema rule the rest of this class already follows.
        if (isSequence()) {
            j.addProperty("kind", kind);
            JsonArray fu = new JsonArray();
            for (String u : frameUris) fu.add(u);
            j.add("frameUris", fu);
            if (resizeMode != SequenceTiming.ResizeMode.RELATIVE) {
                j.addProperty("resizeMode", resizeMode.name());
            }
        }
        j.addProperty("cols", cols);
        j.addProperty("rows", rows);
        if (marginX != 0) j.addProperty("marginX", marginX);
        if (marginY != 0) j.addProperty("marginY", marginY);
        if (spacingX != 0) j.addProperty("spacingX", spacingX);
        if (spacingY != 0) j.addProperty("spacingY", spacingY);
        if (!"row-major".equals(order)) j.addProperty("order", order);
        j.addProperty("fps", fps);
        if (bgKeyColor != 0) j.addProperty("bgKeyColor", bgKeyColor);
        // Written independently of bgKeyColor (review gate 2026-07-03): a UI that
        // disables the key while keeping the tolerance slider's value must not
        // silently lose it across a save/reload.
        if (keyTolerance != 0f) j.addProperty("keyTolerance", keyTolerance);
        if (pivotX != 0.5f) j.addProperty("pivotX", pivotX);
        if (pivotY != 0.5f) j.addProperty("pivotY", pivotY);
        if (!cells.isEmpty()) {
            JsonArray arr = new JsonArray();
            for (Cell c : cells) {
                JsonObject cj = new JsonObject();
                cj.addProperty("index", c.index);
                cj.addProperty("name", c.name);
                if (!c.tags.isEmpty()) {
                    JsonArray tags = new JsonArray();
                    for (String t : c.tags) tags.add(t);
                    cj.add("tags", tags);
                }
                if (!c.enabled) cj.addProperty("enabled", false);
                arr.add(cj);
            }
            j.add("cells", arr);
        }
        if (!presets.isEmpty()) {
            JsonArray arr = new JsonArray();
            for (Preset p : presets) {
                JsonObject pj = new JsonObject();
                pj.addProperty("id", p.id);
                pj.addProperty("name", p.name);
                pj.addProperty("type", p.type);
                if (p.fps > 0f) pj.addProperty("fps", p.fps);
                JsonArray frames = new JsonArray();
                for (Integer f : p.frames) frames.add(f);
                pj.add("frames", frames);
                // Written only when something is actually held: an all-1s array carries no
                // information, and omitting it keeps a pre-weights preset byte-identical.
                if (p.hasWeights()) {
                    JsonArray ws = new JsonArray();
                    for (int i = 0; i < p.frames.size(); i++) {
                        ws.add(SequenceTiming.weightAt(p.weights, i));
                    }
                    pj.add("weights", ws);
                }
                arr.add(pj);
            }
            j.add("presets", arr);
        }
        if (!cellXf.isEmpty()) {
            JsonObject xf = new JsonObject();
            for (java.util.Map.Entry<Integer, CellXf> e : cellXf.entrySet()) {
                CellXf t = e.getValue();
                if (t == null || t.isIdentity()) continue;
                JsonObject tj = new JsonObject();
                if (t.dx != 0f) tj.addProperty("dx", t.dx);
                if (t.dy != 0f) tj.addProperty("dy", t.dy);
                if (Math.abs(t.scale - 1f) > 1e-6f) tj.addProperty("scale", t.scale);
                if (t.rot != 0f) tj.addProperty("rot", t.rot);
                xf.add(String.valueOf(e.getKey()), tj);
            }
            if (xf.size() > 0) j.add("cellXf", xf);
        }
        if (!visemeMap.isEmpty()) {
            JsonObject vm = new JsonObject();
            for (java.util.Map.Entry<String, Integer> e : visemeMap.entrySet()) {
                if (e.getValue() != null) vm.addProperty(e.getKey(), e.getValue());
            }
            if (vm.size() > 0) j.add("visemeMap", vm);
        }
        if (!bakedFrom.isEmpty()) {
            JsonArray bf = new JsonArray();
            for (String n : bakedFrom) bf.add(n);
            j.add("bakedFrom", bf);
        }
        if (!cellOrder.isEmpty()) {
            JsonArray ord = new JsonArray();
            for (Integer c : cellOrder) ord.add(c == null ? 0 : c);
            j.add("cellOrder", ord);
        }
        if (!cellNames.isEmpty()) {
            JsonObject names = new JsonObject();
            for (java.util.Map.Entry<Integer, String> e : cellNames.entrySet()) {
                names.addProperty(String.valueOf(e.getKey()), e.getValue());
            }
            j.add("cellNames", names);
        }
        if (onionAnchor >= 0) j.addProperty("onionAnchor", onionAnchor);
        return j;
    }

    @NonNull
    public static SpriteSheet fromJson(@NonNull JsonObject j) {
        SpriteSheet s = new SpriteSheet(
                j.has("id") ? j.get("id").getAsString() : UUID.randomUUID().toString(),
                j.has("name") ? j.get("name").getAsString() : "Sprite",
                j.has("sheetUri") ? j.get("sheetUri").getAsString() : "");
        if (KIND_SEQUENCE.equals(j.has("kind") ? j.get("kind").getAsString() : KIND_GRID)) {
            s.kind = KIND_SEQUENCE;
            if (j.has("frameUris")) {
                JsonArray fu = j.getAsJsonArray("frameUris");
                for (int i = 0; i < fu.size(); i++) s.frameUris.add(fu.get(i).getAsString());
            }
            s.resizeMode = SequenceTiming.ResizeMode.fromName(
                    j.has("resizeMode") ? j.get("resizeMode").getAsString() : null);
        }
        if (j.has("cols") && j.has("rows")) s.setGrid(j.get("cols").getAsInt(), j.get("rows").getAsInt());
        s.setMargins(j.has("marginX") ? j.get("marginX").getAsInt() : 0,
                j.has("marginY") ? j.get("marginY").getAsInt() : 0);
        s.setSpacing(j.has("spacingX") ? j.get("spacingX").getAsInt() : 0,
                j.has("spacingY") ? j.get("spacingY").getAsInt() : 0);
        if (j.has("order")) s.order = j.get("order").getAsString();
        if (j.has("fps")) s.setFps(j.get("fps").getAsFloat());
        s.setBgKey(j.has("bgKeyColor") ? j.get("bgKeyColor").getAsInt() : 0,
                j.has("keyTolerance") ? j.get("keyTolerance").getAsFloat() : 0f);
        s.setPivot(j.has("pivotX") ? j.get("pivotX").getAsFloat() : 0.5f,
                j.has("pivotY") ? j.get("pivotY").getAsFloat() : 0.5f);
        if (j.has("cells")) {
            JsonArray arr = j.getAsJsonArray("cells");
            for (int i = 0; i < arr.size(); i++) {
                JsonObject cj = arr.get(i).getAsJsonObject();
                Cell c = new Cell(cj.get("index").getAsInt(),
                        cj.has("name") ? cj.get("name").getAsString() : "");
                if (cj.has("tags")) {
                    JsonArray tags = cj.getAsJsonArray("tags");
                    for (int t = 0; t < tags.size(); t++) c.tags.add(tags.get(t).getAsString());
                }
                if (cj.has("enabled")) c.enabled = cj.get("enabled").getAsBoolean();
                s.cells.add(c);
            }
        }
        if (j.has("bakedFrom") && j.get("bakedFrom").isJsonArray()) {
            JsonArray bf = j.getAsJsonArray("bakedFrom");
            for (int i = 0; i < bf.size(); i++) {
                try { s.bakedFrom.add(bf.get(i).getAsString()); } catch (RuntimeException ignored) { }
            }
        }
        if (j.has("cellOrder") && j.get("cellOrder").isJsonArray()) {
            JsonArray ord = j.getAsJsonArray("cellOrder");
            for (int i = 0; i < ord.size(); i++) {
                try {
                    s.cellOrder.add(ord.get(i).getAsInt());
                } catch (RuntimeException ignored) {
                    // Tolerant read, same rule as the rest: one bad entry is not a dead sheet.
                }
            }
            if (s.cellOrder.size() != s.cellCount()) s.cellOrder.clear();
        }
        if (j.has("cellNames") && j.get("cellNames").isJsonObject()) {
            JsonObject names = j.getAsJsonObject("cellNames");
            for (String k : names.keySet()) {
                try {
                    s.cellNames.put(Integer.parseInt(k), names.get(k).getAsString());
                } catch (RuntimeException ignored) {
                    // Tolerant read: a hand-edited sidecar with a bad key loses that ONE name
                    // rather than the whole sheet.
                }
            }
        }
        if (j.has("onionAnchor")) {
            try { s.setOnionAnchor(j.get("onionAnchor").getAsInt()); } catch (RuntimeException ignored) { }
        }
        // Sheets named by the older palette carry the name on the cell and nothing in the map,
        // so the sidecar the assistant reads came out with no names at all. Migrate on load;
        // the map wins where both exist.
        for (Cell c : s.cells) {
            if (!c.name.isEmpty() && !s.cellNames.containsKey(c.index)) {
                s.cellNames.put(c.index, c.name);
            }
        }
        if (j.has("cellXf") && j.get("cellXf").isJsonObject()) {
            JsonObject xf = j.getAsJsonObject("cellXf");
            for (String k : xf.keySet()) {
                try {
                    JsonObject tj = xf.getAsJsonObject(k);
                    CellXf t = new CellXf();
                    if (tj.has("dx")) t.dx = tj.get("dx").getAsFloat();
                    if (tj.has("dy")) t.dy = tj.get("dy").getAsFloat();
                    if (tj.has("scale")) t.scale = tj.get("scale").getAsFloat();
                    if (tj.has("rot")) t.rot = tj.get("rot").getAsFloat();
                    if (!t.isIdentity()) s.cellXf.put(Integer.parseInt(k), t);
                } catch (RuntimeException ignored) {
                    // Tolerant read, same rule as cellNames: one bad entry in a hand-edited
                    // file costs that ONE alignment, never the whole sheet.
                }
            }
        }
        if (j.has("visemeMap") && j.get("visemeMap").isJsonObject()) {
            JsonObject vm = j.getAsJsonObject("visemeMap");
            for (String k : vm.keySet()) {
                try { s.visemeMap.put(k, vm.get(k).getAsInt()); }
                catch (RuntimeException ignored) { }
            }
        }
        if (j.has("presets")) {
            JsonArray arr = j.getAsJsonArray("presets");
            for (int i = 0; i < arr.size(); i++) {
                JsonObject pj = arr.get(i).getAsJsonObject();
                Preset p = new Preset(
                        pj.has("id") ? pj.get("id").getAsString() : UUID.randomUUID().toString(),
                        pj.has("name") ? pj.get("name").getAsString() : "Preset");
                if (pj.has("type")) p.type = pj.get("type").getAsString();
                if (pj.has("fps")) p.fps = pj.get("fps").getAsFloat();
                if (pj.has("frames")) {
                    JsonArray frames = pj.getAsJsonArray("frames");
                    for (int f = 0; f < frames.size(); f++) p.frames.add(frames.get(f).getAsInt());
                }
                if (pj.has("weights")) {
                    JsonArray ws = pj.getAsJsonArray("weights");
                    for (int w = 0; w < ws.size(); w++) {
                        p.weights.add(SequenceTiming.clampWeight(ws.get(w).getAsInt()));
                    }
                    // Absent/short arrays are legal input (hand-edited JSON, an LLM that emitted
                    // fewer numbers than frames); normalise once here so no consumer downstream
                    // has to think about a ragged array.
                    List<Integer> fitted = SequenceTiming.fit(p.weights, p.frames.size());
                    p.weights.clear();
                    p.weights.addAll(fitted);
                }
                s.presets.add(p);
            }
        }
        return s;
    }
}
