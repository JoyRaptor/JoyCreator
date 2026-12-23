package com.fadcam.ui.player.edit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The cheap end of a recipe, shown live on the player instead of rendered (PTK-r, owner 12-18: "the player previews
 * the recipe live wherever it's cheap"). Trims become the player's clip of the file; turns, straighten, crops and
 * the colour looks become the player's GPU effects, in the recipe's order. Everything up to the last step that is NOT
 * cheap is baked into the file's one render ({@link #baked} steps); only the steps after it are live, so the live
 * part always starts from what the render shows. Save as new, Share, Shrink and GIF still render the whole recipe.
 *
 * <p>Pure: the player draws the {@link Op}s on its picture view ({@link #affine} and {@link #colour}; media3's own
 * video effects do not draw in this app, as Studio found). Speed changes stay rendered: the player's clock,
 * scrubbing and playhead all read output time, which a live speed would bend.</p>
 */
public final class LiveLook {

    private static final Set<String> LIVE = new HashSet<>(Arrays.asList(
            QuickEdits.CUT_BEFORE, QuickEdits.CUT_AFTER,
            QuickEdits.TURN_RIGHT, QuickEdits.TURN_LEFT, QuickEdits.TURN_OVER, QuickEdits.STRAIGHTEN,
            QuickEdits.CROP_TALL, QuickEdits.CROP_SQUARE, QuickEdits.CROP_WIDE, QuickEdits.LOOK_BW,
            QuickEdits.LOOK_WARM, QuickEdits.LOOK_COOL, QuickEdits.LOOK_FILM, QuickEdits.LOOK_PUNCHY, QuickEdits.LOOK_FADED));

    public enum Kind { TURN, STRAIGHTEN, CROP, COLOUR }

    /** One picture step, as the player draws it. */
    public static final class Op {
        public final Kind kind;
        /** TURN: degrees counter-clockwise (media3's sense); STRAIGHTEN: the slider's degrees; COLOUR: how strong, 0..1. */
        public final double amount;
        /** STRAIGHTEN: how much it grows so no corner shows. */
        public final double zoom;
        /** The picture's size going into this step. */
        public final int inW, inH;
        /** CROP: the kept window (size and top-left corner) in the incoming picture. */
        public final int cw, ch, cx, cy;
        /** COLOUR: which look. */
        public final String look;

        Op(Kind kind, double amount, double zoom, int inW, int inH, int cw, int ch, int cx, int cy) {
            this(kind, amount, zoom, inW, inH, cw, ch, cx, cy, null);
        }

        Op(Kind kind, double amount, double zoom, int inW, int inH, int cw, int ch, int cx, int cy, String look) {
            this.kind = kind;
            this.amount = amount;
            this.zoom = zoom;
            this.inW = inW;
            this.inH = inH;
            this.cw = cw;
            this.ch = ch;
            this.cx = cx;
            this.cy = cy;
            this.look = look;
        }

        /** CROP in media3's normalised coordinates: left, right, bottom, top (-1..1, y up). */
        public float[] ndc() {
            float l = -1f + 2f * cx / inW, r = l + 2f * cw / inW;
            float t = 1f - 2f * cy / inH, b = t - 2f * ch / inH;
            return new float[]{l, r, b, t};
        }
    }

    /** Steps baked into the render (the first ones); the rest are live. */
    public final int baked;
    /** The part of the render the player plays, in seconds (end below 0: to the end). */
    public final double startS, endS;
    public final List<Op> ops;
    /** What the player shows: size and length after the live steps. */
    public final MediaFacts out;
    /** The upright size of the picture the player plays (the render, or the original). */
    public final int baseW, baseH;

    private LiveLook(int baked, double startS, double endS, List<Op> ops, MediaFacts out, int baseW, int baseH) {
        this.baked = baked;
        this.baseW = baseW;
        this.baseH = baseH;
        this.startS = startS;
        this.endS = endS;
        this.ops = Collections.unmodifiableList(ops);
        this.out = out;
    }

    /** True for a tool the player can show at once. */
    public static boolean live(String id) { return LIVE.contains(id); }

    /** How many first steps must be rendered: everything up to and including the last one that is not live. */
    public static int bakedCount(List<EditStack.Step> steps) {
        for (int i = steps.size() - 1; i >= 0; i--) if (!live(steps.get(i).id)) return i + 1;
        return 0;
    }

    /** True when a step moves, turns or crops the picture. */
    public boolean moves() {
        for (Op op : ops) if (op.kind != Kind.COLOUR) return true;
        return false;
    }

    /**
     * What the live looks do to a colour, in the recipe's order: rows red, green, blue; columns red, green, blue and
     * what is added (0..1); null when no look is live.
     */
    public double[] colour() {
        double[] m = null;
        for (Op op : ops) {
            if (op.kind != Kind.COLOUR) continue;
            double[] n = LookFilters.matrix(LookFilters.yuv(op.look, op.amount));
            m = m == null ? n : LookFilters.then(m, n);
        }
        return m;
    }

    /**
     * Where each pixel of the played picture ends up in the shown one ({@link #baseW} x {@link #baseH} to
     * {@code out.width} x {@code out.height}), as {a, b, c, d, e, f}: x' = a x + b y + c, y' = d x + e y + f (y down),
     * the same geometry the render's FFmpeg steps make: transpose for the turns, rotate (clockwise for a positive
     * angle) grown by its zoom for straighten, the crop window.
     */
    public double[] affine() {
        double[] m = {1, 0, 0, 0, 1, 0};
        for (Op op : ops) {
            switch (op.kind) {
                case TURN: {
                    boolean swap = Math.abs(Math.round(op.amount)) % 180 == 90;
                    m = then(m, about(-op.amount, 1, op.inW, op.inH, swap ? op.inH : op.inW, swap ? op.inW : op.inH));
                    break;
                }
                case STRAIGHTEN:
                    m = then(m, about(op.amount, op.zoom, op.inW, op.inH, op.inW, op.inH));
                    break;
                case CROP:
                    m = then(m, new double[]{1, 0, -op.cx, 0, 1, -op.cy});
                    break;
                default:
                    break;
            }
        }
        return m;
    }

    /** Turned {@code deg} clockwise (on screen, y down) and grown by {@code z} about the middle, into an out-sized frame. */
    private static double[] about(double deg, double z, int inW, int inH, int outW, int outH) {
        double r = Math.toRadians(deg), c = Math.cos(r) * z, s = Math.sin(r) * z;
        // round the turns so a quarter turn lands on whole pixels
        if (Math.abs(c) < 1e-9) c = 0;
        if (Math.abs(s) < 1e-9) s = 0;
        double hx = inW / 2.0, hy = inH / 2.0;
        return new double[]{c, -s, outW / 2.0 - c * hx + s * hy, s, c, outH / 2.0 - s * hx - c * hy};
    }

    /** {@code m} then {@code n}. */
    private static double[] then(double[] m, double[] n) {
        return new double[]{
                n[0] * m[0] + n[1] * m[3], n[0] * m[1] + n[1] * m[4], n[0] * m[2] + n[1] * m[5] + n[2],
                n[3] * m[0] + n[4] * m[3], n[3] * m[1] + n[4] * m[4], n[3] * m[2] + n[4] * m[5] + n[5]};
    }

    /** True when nothing is live (the render, or the original, plays as it is). */
    public boolean isEmpty() { return ops.isEmpty() && startS <= 0 && endS < 0; }

    /** The live end of {@code steps}, on a render (or original) of {@code baked} facts. */
    public static LiveLook of(List<EditStack.Step> steps, MediaFacts bakedFacts) {
        int baked = bakedCount(steps);
        int w = bakedFacts.width, h = bakedFacts.height;
        double t0 = 0, t1 = bakedFacts.seconds();
        boolean trimmedEnd = false;
        List<Op> ops = new ArrayList<>();
        for (int i = baked; i < steps.size(); i++) {
            EditStack.Step s = steps.get(i);
            QuickEdit e = QuickEdits.byId(s.id);
            if (e == null) continue;
            double len = t1 - t0;
            switch (s.id) {
                case QuickEdits.CUT_BEFORE:
                    t0 += EditRecipe.value(e, s.values, "at", s.playheadS, len);
                    break;
                case QuickEdits.CUT_AFTER:
                    t1 = t0 + EditRecipe.value(e, s.values, "at", s.playheadS, len);
                    trimmedEnd = true;
                    break;
                case QuickEdits.TURN_RIGHT:
                    ops.add(new Op(Kind.TURN, -90, 1, w, h, 0, 0, 0, 0));
                    int sw = w; w = h; h = sw;
                    break;
                case QuickEdits.TURN_LEFT:
                    ops.add(new Op(Kind.TURN, 90, 1, w, h, 0, 0, 0, 0));
                    int tw = w; w = h; h = tw;
                    break;
                case QuickEdits.TURN_OVER:
                    ops.add(new Op(Kind.TURN, 180, 1, w, h, 0, 0, 0, 0));
                    break;
                case QuickEdits.STRAIGHTEN: {
                    double deg = EditRecipe.value(e, s.values, "angle", s.playheadS, len);
                    ops.add(new Op(Kind.STRAIGHTEN, deg, FrameMath.straightenZoom(w, h, deg), w, h, 0, 0, 0, 0));
                    break;
                }
                case QuickEdits.CROP_TALL: case QuickEdits.CROP_SQUARE: case QuickEdits.CROP_WIDE: {
                    int aw = QuickEdits.CROP_SQUARE.equals(s.id) ? 1 : QuickEdits.CROP_TALL.equals(s.id) ? 9 : 16;
                    int ah = QuickEdits.CROP_SQUARE.equals(s.id) ? 1 : QuickEdits.CROP_TALL.equals(s.id) ? 16 : 9;
                    int[] c = FrameMath.crop(w, h, aw, ah);
                    ops.add(new Op(Kind.CROP, 0, 1, w, h, c[0], c[1], c[2], c[3]));
                    w = c[0];
                    h = c[1];
                    break;
                }
                case QuickEdits.LOOK_BW: case QuickEdits.LOOK_WARM: case QuickEdits.LOOK_COOL:
                case QuickEdits.LOOK_FILM: case QuickEdits.LOOK_PUNCHY: case QuickEdits.LOOK_FADED:
                    ops.add(new Op(Kind.COLOUR, EditRecipe.value(e, s.values, "amount", s.playheadS, len) / 100.0, 1, w, h, 0, 0, 0, 0, s.id));
                    break;
                default:
                    break;
            }
        }
        MediaFacts out = new MediaFacts(Math.round((t1 - t0) * 1000), w, h, bakedFacts.fps, bakedFacts.hasVideo,
                bakedFacts.hasAudio, bakedFacts.videoBitrate, bakedFacts.audioCodec, bakedFacts.sizeBytes, bakedFacts.ext);
        return new LiveLook(baked, t0, trimmedEnd ? t1 : -1, ops, out, bakedFacts.width, bakedFacts.height);
    }
}
