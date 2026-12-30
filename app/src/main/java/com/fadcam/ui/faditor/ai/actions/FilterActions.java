package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Type;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.effects.EffectStack;
import com.fadcam.ui.faditor.effects.LutManager;
import com.fadcam.ui.faditor.effects.LutPreset;
import com.fadcam.ui.faditor.fx.FxPresetStore;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.KeyRide;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** R-ST5: the Filters sheet's looks (LUTs), a clip's look on other clips, effects saved as a look, and a film clip's opacity. */
final class FilterActions {
    private FilterActions() { }

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("set_filter", "Put a filter on a clip")
                .help("The ready-made looks (LUTs) of the Filters sheet, on a clip of the main track: Warm, Cool, Punchy, Desaturated,"
                        + " Teal Orange and those from packs. Without name it lists them and changes nothing; NONE takes the filter off."
                        + " For single colour sliders use set_color_grade.")
                .wing("STUDIO", "looks").effect(Effect.EDIT).where("Studio › select a clip › Filter")
                .text("clip", false, "The clip's name or id, or \"all\" for the whole main track")
                .text("name", false, "The filter's name, or NONE")
                .number("strength", false, "0 to 100 percent; 100 for a new one", 0.0, 100.0)
                .build(), FilterActions::filter);
        r.add(ActionSpec.of("copy_look", "Give other clips the same look")
                .help("The filter and the picture effects of one clip, with their settings and movement, on other clips of the main"
                        + " track. They replace what those clips had.")
                .wing("STUDIO", "looks").effect(Effect.DESTRUCTIVE).where("Studio › select a clip › Filter › Copy to all")
                .text("from", true, "The clip that has the look: its name or id")
                .param("to", Type.STRING_LIST, false, "The clips that get it, names or ids; every other clip without it")
                .build(), FilterActions::copy);
        r.add(ActionSpec.of("save_look", "Save effects as a look")
                .help("Keeps the picture effects of a clip or layer under a name, for any project (apply_look puts them on). It changes"
                        + " nothing in this project, so there is nothing to undo.")
                .wing("STUDIO", "looks").effect(Effect.EDIT).where("Studio › Effects › Save look")
                .id("target", "any", true, "The clip or layer whose effects to keep: its name or id")
                .text("name", true, "The look's name")
                .flag("replace", false, "true only when they said the saved look of that name may be replaced")
                .build(), FilterActions::save);
        r.add(ActionSpec.of("set_clip_opacity", "See-through or fading film clip")
                .help("How solid a clip of the main track is; it fades to black, for nothing lies under it. With at it is one key, and"
                        + " the clip changes smoothly from key to key; without at the whole clip gets it and its keys go. For a plain"
                        + " fade in or out use set_fades; for a layer add_motion.")
                .wing("STUDIO", "looks").effect(Effect.EDIT).where("Studio › select a clip › Opacity")
                .text("clip", true, "The clip's name or id")
                .number("opacity", false, "0 (black) to 100 (solid); needed unless remove is true", 0.0, 100.0)
                .param("at", Type.TIME_MS, false, "The moment of the film for a key")
                .flag("remove", false, "true: take the key at that moment off, or all of them without at")
                .build(), FilterActions::opacity);
    }

    private static List<Clip> clips(StudioCtx ctx, String ref) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        List<Clip> out = new ArrayList<>();
        if ("all".equalsIgnoreCase(ref.trim())) {
            for (Clip c : tl.getClips()) if (ItemLocks.lockedName(tl, c.getId()) == null) out.add(c);
        } else {
            Clip c = ClipShapeActions.findClip(ctx, ref);
            String locked = ItemLocks.lockedName(tl, c.getId());
            if (locked != null) throw new ActionError(ItemLocks.sentence(locked));
            out.add(c);
        }
        if (out.isEmpty()) throw new ActionError("There is no clip on the main track that can be changed.");
        return out;
    }

    private static ActionResult filter(StudioCtx ctx, Args a) throws ActionError {
        List<LutPreset> have = LutManager.presets(ctx.app);
        StringBuilder names = new StringBuilder();
        for (LutPreset p : have) names.append(names.length() > 0 ? ", " : "").append(p.displayName);
        String want = a.str("name"), ref = a.str("clip");
        if (want == null && !a.has("strength")) return ActionResult.unchanged("The filters are: " + names + ".");
        if (ref == null) throw new ActionError("On which clip? Its name or id, or \"all\".");
        List<Clip> on = clips(ctx, ref);
        boolean off = want != null && want.trim().equalsIgnoreCase("none");
        LutPreset lut = null;
        if (want != null && !off) {
            String w = plain(want);
            for (LutPreset p : have) if (p.id.equals(want.trim()) || plain(p.displayName).equals(w)) { lut = p; break; }
            if (lut == null) throw new ActionError("There is no filter called \"" + want + "\". The filters are: " + names + ".");
        }
        List<String> ids = new ArrayList<>();
        for (Clip c : on) {
            EffectStack s = c.getEffectStack(), was = new EffectStack(s);
            if (off) {
                s.setLutEnabled(false);
                s.setLutId(null);
                s.setLutIntensity(1f);
            } else {
                if (lut == null && !s.hasLut()) continue;   // only the strength, and there is no filter here
                if (lut != null) {
                    if (!lut.id.equals(s.getLutId())) s.setLutIntensity(1f);
                    s.setLutId(lut.id);
                    s.setLutEnabled(true);
                }
                if (a.has("strength")) s.setLutIntensity((float) (a.num("strength") / 100));
            }
            if (!s.equals(was)) ids.add(c.getId());
        }
        int n = ids.size();
        if (n == 0) return ActionResult.unchanged(off ? "There is no filter on it." : lut == null ? "There is no filter on it to make stronger or weaker." : "It has that filter already.");
        HisLog.words(off ? "removed filter" : lut != null ? "filter" : "filter change", n > 1 ? "" : named(ctx, ids.get(0)), n > 1 ? "" : ids.get(0));
        String where = n == 1 ? "the clip" : n + " clips";
        return ActionResult.changed((off ? "Took the filter off " : lut != null ? "Put the filter " + lut.displayName + " on " : "Changed the filter's strength on ") + where
                + (!off && a.has("strength") ? " at " + Math.round(a.num("strength")) + "%." : "."), ids);
    }

    private static ActionResult copy(StudioCtx ctx, Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        Clip from = ClipShapeActions.findClip(ctx, a.str("from"));
        FxStack fx = from.getFx();
        if (!from.getEffectStack().hasLut() && (fx == null || fx.isEmpty())) throw new ActionError("That clip has no filter and no effects, so there is no look to copy.");
        List<Clip> to = new ArrayList<>();
        List<String> refs = a.list("to");
        int skipped = 0;
        if (refs.isEmpty()) {
            for (Clip c : tl.getClips()) {
                if (c == from) continue;
                if (ItemLocks.lockedName(tl, c.getId()) == null) to.add(c); else skipped++;
            }
        } else {
            for (String r : refs) for (Clip c : clips(ctx, r)) if (c != from && !to.contains(c)) to.add(c);
        }
        if (to.isEmpty()) throw new ActionError("There is no other clip to give it to.");
        long start = tl.getClipStartMs(tl.getClips().indexOf(from));
        List<String> ids = new ArrayList<>();
        for (Clip c : to) {
            c.getEffectStack().copyFrom(from.getEffectStack());
            FxStack copy = fx == null ? new FxStack() : fx.copy();
            KeyRide.by(null, copy, null, null, tl.getClipStartMs(tl.getClips().indexOf(c)) - start);   // effect keys are on the film's clock
            if (!copy.isEmpty() || c.getFx() != null) c.getOrCreateFx().copyFrom(copy);
            ids.add(c.getId());
        }
        HisLog.words("copied look", ids.size() > 1 ? "" : named(ctx, ids.get(0)), ids.size() > 1 ? "" : ids.get(0));
        return ActionResult.changed((to.size() == 1 ? "One other clip has" : to.size() + " other clips have") + " the same look now."
                + (skipped > 0 ? " " + skipped + " locked, left alone." : ""), ids);
    }

    private static ActionResult save(StudioCtx ctx, Args a) throws ActionError {
        FxThing t = FxThing.find(ctx, a.str("target"), FxThing.ALL & ~(FxThing.SOUND | FxThing.GROUP), false);
        FxStack s = t.picture(false);
        if (s == null || s.isEmpty()) throw new ActionError("There are no effects on " + t.words() + ", so there is nothing to save.");
        String name = a.str("name").trim();
        for (String n : FxPresetStore.listNames(ctx.app)) {
            if (!n.equalsIgnoreCase(name)) continue;
            if (!Boolean.TRUE.equals(a.bool("replace"))) {
                throw new ActionError("There is a saved look called \"" + n + "\" already. Ask whether it may be replaced, and stop; call again with replace=true only if they say so, or use another name.");
            }
            name = n;
            break;
        }
        FxPresetStore.save(ctx.app, name, s);
        boolean filter = t.kind == FxThing.CLIP && ((Clip) t.o).getEffectStack().hasLut();
        return ActionResult.unchanged("Saved the effects of " + t.words() + " as the look \"" + name + "\"; it is there for every project."
                + (filter ? " Its filter is not part of it." : ""));
    }

    private static ActionResult opacity(StudioCtx ctx, Args a) throws ActionError {
        if ("all".equalsIgnoreCase(a.str("clip").trim())) throw new ActionError("One clip at a time, by its name or id.");
        Clip c = clips(ctx, a.str("clip")).get(0);
        Timeline tl = ctx.project.getTimeline();
        long start = tl.getClipStartMs(tl.getClips().indexOf(c)), len = c.getVisualDurationMs();
        Long at = a.whole("at");
        if (at != null && (at < start || at > start + len)) {
            throw new ActionError("That clip runs from " + StudioCtx.clock(start) + " to " + StudioCtx.clock(start + len) + "; the key has to be in there.");
        }
        String said;
        if (Boolean.TRUE.equals(a.bool("remove"))) {
            if (at == null ? !c.hasOpacityKeyframes() : !c.removeOpacityKeyframeAt(at - start)) {
                return ActionResult.unchanged(at == null ? "It is solid already." : "There is no opacity key at " + StudioCtx.clock(at) + ".");
            }
            if (at == null) c.clearOpacityKeyframes();
            said = at == null ? "The clip is solid again." : "Took the opacity key at " + StudioCtx.clock(at) + " off.";
        } else {
            if (!a.has("opacity")) throw new ActionError("How solid, from 0 to 100?");
            float v = (float) (a.num("opacity") / 100);
            if (at == null) c.clearOpacityKeyframes();
            if (at != null || v < 1f) c.addOrUpdateOpacityKeyframe(at == null ? 0 : c.snapToOpacityKeyframeMs(at - start), v);
            said = String.format(Locale.US, "The clip is %.0f%% solid %s.", v * 100, at == null ? "all the way" : "at " + StudioCtx.clock(at));
        }
        HisLog.words("opacity change", named(ctx, c.getId()), c.getId());
        return ActionResult.changed(said, Collections.singletonList(c.getId()));
    }

    private static String named(StudioCtx ctx, String id) throws ActionError { return FxThing.find(ctx, id, FxThing.CLIP, false).name; }

    private static String plain(String s) { return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", ""); }
}
