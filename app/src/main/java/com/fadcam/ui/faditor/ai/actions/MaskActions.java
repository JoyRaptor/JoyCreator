package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Type;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.CompositingSpec;
import com.fadcam.ui.faditor.model.MaskAnimator;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** R-ST6: the drawer's Mask tab by talking: shapes that show or hide part of a floating video, a picture or an adjustment layer. */
final class MaskActions {
    private MaskActions() { }

    private static final List<String> SHAPES = Arrays.asList("CIRCLE", "SQUARE", "RECTANGLE", "PILL");
    private static final List<String> MODES = Arrays.asList("ADD", "SUBTRACT", "INTERSECT");
    private static final List<String> SHOW = Arrays.asList("INSIDE", "OUTSIDE");
    private static final double FAR_LOW = KeyframeSet.POS_MIN * 100, FAR_HIGH = KeyframeSet.POS_MAX * 100;   // as far out as the drawer's sliders go

    private static final String[] NUMBERS = {"x", "y", "width", "height", "roundness", "rotation"};

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("set_mask", "Mask part of a layer")
                .help("Shows only part of a floating video, a picture or an adjustment layer (its effects then work only there): a face in a"
                        + " circle, a blurred corner. All places and sizes are percent of the FRAME, not of the layer: x 0 is its left"
                        + " edge, y 0 its top, 50 50 its middle. Without shapeNumber the only shape is changed, or the first one made;"
                        + " add=true makes one more. at sets the numbers as a key at that moment, so the mask moves between keys.")
                .wing("STUDIO", "looks").effect(Effect.EDIT).where("Studio › select a layer › Mask")
                .id("layer", "layer", true, "The floating video, picture or adjustment layer: its id or name")
                .choice("shape", false, "Its shape; a new one is a rectangle without it", SHAPES)
                .number("x", false, "Its middle, from the frame's left, percent", FAR_LOW, FAR_HIGH)
                .number("y", false, "Its middle, from the frame's top, percent", FAR_LOW, FAR_HIGH)
                .number("size", false, "How big a circle or square is, percent of the frame's shorter side", 2.0, 100.0)
                .number("width", false, "Percent of the frame's width", 2.0, 100.0)
                .number("height", false, "Percent of the frame's height", 2.0, 100.0)
                .number("roundness", false, "How round the corners are, 0 to 100", 0.0, 100.0)
                .number("rotation", false, "Degrees", null, null)
                .number("softness", false, "How soft the edge is, 0 to 100", 0.0, 100.0)
                .choice("show", false, "INSIDE: only what is in the shapes is seen (this for a new mask); OUTSIDE: the shapes are holes", SHOW)
                .choice("mode", false, "How this shape goes with the ones before it", MODES)
                .flag("follow", false, "true: it moves, grows and turns with the layer; false: it stays put on the frame")
                .param("shapeNumber", Type.INT, false, "Which shape, from 1")
                .flag("add", false, "true for one more shape")
                .param("at", Type.TIME_MS, false, "Set the numbers as a key at this moment of the film")
                .build(), MaskActions::set);
        r.add(ActionSpec.of("remove_mask", "Take a mask off")
                .help("The whole mask, one shape of it, or only its movement.")
                .wing("STUDIO", "looks").effect(Effect.EDIT).where("Studio › select a layer › Mask › −")
                .id("layer", "layer", true, "The layer: its id or name")
                .param("shapeNumber", Type.INT, false, "Only this shape, from 1")
                .flag("onlyMovement", false, "true: the mask stays, its keys go")
                .build(), MaskActions::remove);
    }

    private static ActionResult set(StudioCtx ctx, Args a) throws ActionError {
        Object o = LooksActions.maskable(ctx, a.str("layer"));
        CompositingSpec s = LooksActions.specOf(o);
        Long at = a.whole("at"), number = a.whole("shapeNumber");
        String shape = a.choice("shape", SHAPES), show = a.choice("show", SHOW), mode = a.choice("mode", MODES);
        Boolean follow = a.bool("follow");
        boolean more = Boolean.TRUE.equals(a.bool("add")), first = s.masks.isEmpty();
        if (number != null && more) throw new ActionError("Either one more shape (add) or the shape with that number, not both.");
        if (number == null && !more && s.masks.size() > 1) throw new ActionError("That mask has " + s.masks.size() + " shapes: " + shapes(s) + ". Which one? Give shapeNumber.");
        if (number != null && (number < 1 || number > s.masks.size())) throw new ActionError(first ? "There's no mask on it yet." : "There are " + s.masks.size() + ": " + shapes(s) + ".");
        boolean made = first || more;
        CompositingSpec.MaskShape m = made ? s.addShape() : s.masks.get(number == null ? 0 : (int) (number - 1));
        if (made) {
            m.w = m.h = 0.5f;
            if (first) s.invertMasks = true;
        }
        float wide = SmallEditActions.frameAspect(ctx);   // the frame's width against its height
        if (shape != null) {
            m.corner = shape.equals("CIRCLE") || shape.equals("PILL") ? 1f : 0f;
            if (shape.equals("CIRCLE") || shape.equals("SQUARE")) {   // round on the screen, not in the numbers
                if (a.has("width") || a.has("height")) throw new ActionError("A circle or a square has one size: give size.");
                float side = Math.min(m.w * wide, m.h);
                m.h = side;
                m.w = side / wide;
            }
        }
        if (a.has("size")) {
            float side = (float) (a.num("size") / 100) * Math.min(wide, 1f);   // in frame heights
            m.h = side;
            m.w = side / wide;
        }
        if (a.has("x")) m.cx = (float) (a.num("x") / 100);
        if (a.has("y")) m.cy = (float) (a.num("y") / 100);
        if (a.has("width")) m.w = (float) (a.num("width") / 100);
        if (a.has("height")) m.h = (float) (a.num("height") / 100);
        if (a.has("roundness")) m.corner = (float) (a.num("roundness") / 100);
        if (a.has("rotation")) m.rotationDeg = a.num("rotation").floatValue();
        if (a.has("softness")) {   // as the drawer writes it: one shape's softness is the whole mask's
            float soft = (float) (a.num("softness") / 100);
            if (s.masks.size() == 1) { s.maskFeather = soft; m.feather = -1f; } else m.feather = soft;
        }
        if (show != null) s.invertMasks = show.equals("INSIDE");
        if (mode != null) m.mode = MODES.indexOf(mode);
        if (follow != null) follow(o, m, follow, at);
        if (at != null) {
            long[] span = span(o);
            if (at < span[0] || at > span[1]) throw new ActionError("It is on screen from " + StudioCtx.clock(span[0]) + " to " + StudioCtx.clock(span[1]) + "; the key has to be in there.");
            key(s, m, at);
        } else if (!made && keyed(s, m) && moves(a)) {
            throw new ActionError("This mask moves by keys, so a number alone would not hold. Give at for the moment, or take its movement off first (remove_mask with onlyMovement).");
        }
        LooksActions.storeSpec(o, s);
        String id = LooksActions.idOf(o);
        HisLog.words(first ? "mask" : "mask change", LooksActions.nameOf(o), id);
        return ActionResult.changed((made ? "Masked " : "Changed the mask of ") + LooksActions.words(o) + ": " + told(m) + (s.invertMasks ? ", only the inside is seen" : ", the shape is a hole")
                + (at == null ? "" : ", key at " + StudioCtx.clock(at)) + ".", Collections.singletonList(id));
    }

    private static ActionResult remove(StudioCtx ctx, Args a) throws ActionError {
        Object o = LooksActions.maskable(ctx, a.str("layer"));
        CompositingSpec s = LooksActions.specOf(o);
        if (s.masks.isEmpty()) return ActionResult.unchanged("There is no mask on " + LooksActions.words(o) + ".");
        Long number = a.whole("shapeNumber");
        String done;
        if (Boolean.TRUE.equals(a.bool("onlyMovement"))) {
            if (!s.hasMaskKeys()) return ActionResult.unchanged("That mask doesn't move.");
            s.maskKeys = null;
            done = "The mask of " + LooksActions.words(o) + " stays where it is now.";
        } else if (number != null && s.masks.size() > 1) {
            if (number < 1 || number > s.masks.size()) throw new ActionError("There are " + s.masks.size() + " shapes: " + shapes(s) + ".");
            s.removeShape((int) (number - 1));
            done = "Took shape " + number + " off the mask of " + LooksActions.words(o) + ".";
        } else {
            if (number != null && number != 1) throw new ActionError("There is only one shape.");
            while (!s.masks.isEmpty()) s.removeShape(0);
            s.maskKeys = null;
            s.maskFeather = 0f;
            s.invertMasks = false;
            done = "Took the mask off " + LooksActions.words(o) + ".";
        }
        LooksActions.storeSpec(o, s);
        String id = LooksActions.idOf(o);
        HisLog.words("mask change", LooksActions.nameOf(o), id);
        return ActionResult.changed(done, Collections.singletonList(id));
    }

    /** All six of the shape at once and the softness, as the drawer's Key does: half of them would tear it. */
    private static void key(CompositingSpec s, CompositingSpec.MaskShape m, long at) {
        if (s.maskKeys == null) s.maskKeys = new KeyframeSet();
        float[] v = {m.cx, m.cy, m.w, m.h, m.corner, m.rotationDeg};
        for (int i = 0; i < MaskAnimator.SHAPE_KEY_COUNT; i++) s.maskKeys.getOrCreate(MaskAnimator.trackFor(m.slot, i)).put(at, v[i], Easing.EASE_IN_OUT);
        s.maskKeys.getOrCreate(MaskAnimator.FEATHER).put(at, s.maskFeather, Easing.EASE_IN_OUT);
    }

    private static boolean keyed(CompositingSpec s, CompositingSpec.MaskShape m) {
        if (s.maskKeys == null) return false;
        KeyframeTrack t = s.maskKeys.get(MaskAnimator.trackFor(m.slot, 0));
        return t != null && !t.isEmpty();
    }

    private static boolean moves(Args a) {
        for (String k : NUMBERS) if (a.has(k)) return true;
        return a.has("size") || a.has("shape") || a.has("softness");
    }

    /** Where the layer stands when it takes the shape along: the shape moves by what changes from there. */
    private static void follow(Object o, CompositingSpec.MaskShape m, boolean on, @Nullable Long at) throws ActionError {
        if (o instanceof AdjustmentLayer) throw new ActionError("An adjustment layer doesn't move, so its mask can't move with it. Set keys on the mask with at.");
        if (m.linkedToObject == on) return;
        m.linkedToObject = on;
        if (!on) return;
        KeyframeSet pose = o instanceof Clip ? ((Clip) o).getOverlayTransform() : ((TextOverlayItem) o).timelinePose();
        long t = at != null ? at : span(o)[0];
        m.linkBaseX = pose(pose, KeyframeSet.X, t, 0.5f);
        m.linkBaseY = pose(pose, KeyframeSet.Y, t, 0.5f);
        m.linkBaseScale = Math.max(0.001f, pose(pose, KeyframeSet.SCALE, t, 1f));
        m.linkBaseRotDeg = pose(pose, KeyframeSet.ROTATION, t, 0f);
    }

    private static float pose(@Nullable KeyframeSet kf, String track, long t, float without) {
        KeyframeTrack k = kf == null ? null : kf.get(track);
        return k == null || k.isEmpty() ? without : k.valueAt(t, without);
    }

    private static long[] span(Object o) {
        if (o instanceof Clip) return new long[]{((Clip) o).getOverlayStartMs(), ((Clip) o).getOverlayStartMs() + ((Clip) o).getVisualDurationMs()};
        if (o instanceof AdjustmentLayer) return new long[]{((AdjustmentLayer) o).getStartMs(), ((AdjustmentLayer) o).getEndMs()};
        return new long[]{((TextOverlayItem) o).getStartMs(), ((TextOverlayItem) o).getEndMs()};
    }

    private static String shapes(CompositingSpec s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.masks.size(); i++) b.append(i > 0 ? ", " : "").append(i + 1).append(' ').append(told(s.masks.get(i)));
        return b.toString();
    }

    private static String told(CompositingSpec.MaskShape m) {
        return String.format(Locale.US, "%s %.0f by %.0f%% at %.0f, %.0f", m.corner >= 0.99f ? "a round shape" : "a box", m.w * 100, m.h * 100, m.cx * 100, m.cy * 100);
    }
}
