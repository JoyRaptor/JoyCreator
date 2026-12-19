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
 * black and white become the player's GPU effects, in the recipe's order. Everything up to the last step that is NOT
 * cheap is baked into the file's one render ({@link #baked} steps); only the steps after it are live, so the live
 * part always starts from what the render shows. Save as new, Share, Shrink and GIF still render the whole recipe.
 *
 * <p>Pure: the player turns the {@link Op}s into media3 effects. Speed changes stay rendered: the player's clock,
 * scrubbing and playhead all read output time, which a live speed would bend.</p>
 */
public final class LiveLook {

    private static final Set<String> LIVE = new HashSet<>(Arrays.asList(
            QuickEdits.CUT_BEFORE, QuickEdits.CUT_AFTER,
            QuickEdits.TURN_RIGHT, QuickEdits.TURN_LEFT, QuickEdits.TURN_OVER, QuickEdits.STRAIGHTEN,
            QuickEdits.CROP_TALL, QuickEdits.CROP_SQUARE, QuickEdits.CROP_WIDE, QuickEdits.LOOK_BW));

    public enum Kind { TURN, STRAIGHTEN, CROP, GRAY }

    /** One picture step, as the player draws it. */
    public static final class Op {
        public final Kind kind;
        /** TURN: degrees counter-clockwise (media3's sense); STRAIGHTEN: the slider's degrees; GRAY: 0..1. */
        public final double amount;
        /** STRAIGHTEN: how much it grows so no corner shows. */
        public final double zoom;
        /** The picture's size going into this step. */
        public final int inW, inH;
        /** CROP: the kept window (size and top-left corner) in the incoming picture. */
        public final int cw, ch, cx, cy;

        Op(Kind kind, double amount, double zoom, int inW, int inH, int cw, int ch, int cx, int cy) {
            this.kind = kind;
            this.amount = amount;
            this.zoom = zoom;
            this.inW = inW;
            this.inH = inH;
            this.cw = cw;
            this.ch = ch;
            this.cx = cx;
            this.cy = cy;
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

    private LiveLook(int baked, double startS, double endS, List<Op> ops, MediaFacts out) {
        this.baked = baked;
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
                case QuickEdits.LOOK_BW:
                    ops.add(new Op(Kind.GRAY, EditRecipe.value(e, s.values, "amount", s.playheadS, len) / 100.0, 1, w, h, 0, 0, 0, 0));
                    break;
                default:
                    break;
            }
        }
        MediaFacts out = new MediaFacts(Math.round((t1 - t0) * 1000), w, h, bakedFacts.fps, bakedFacts.hasVideo,
                bakedFacts.hasAudio, bakedFacts.videoBitrate, bakedFacts.audioCodec, bakedFacts.sizeBytes, bakedFacts.ext);
        return new LiveLook(baked, t0, trimmedEnd ? t1 : -1, ops, out);
    }
}
