package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Type;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.layers.TrackKind;
import com.fadcam.ui.faditor.links.StudioLinks;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ItemOpsBind;
import com.fadcam.ui.faditor.model.LayerSplit;
import com.fadcam.ui.faditor.model.LinkFollower;
import com.fadcam.ui.faditor.model.MeshPinLink;
import com.fadcam.ui.faditor.model.SpaceLink;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The bin, the scissors and Duplicate for the things the older tools could not reach (12-24): a sound, a sprite, a
 * visualizer, an adjustment layer, a floating video; plus a second copy of a film clip and a new adjustment layer. Each
 * is what the Studio's own button does to the model.
 */
final class PieceActions {
    private PieceActions() { }

    private static final String FAMILY = "organise";
    private static final String WHICH = "Which one: its id, or its name or words";

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("delete_item", "Delete a sound or layer")
                .help("Deletes a sound, sprite, visualizer, adjustment layer, floating video, picture or text from the timeline."
                        + " Only when the person asked for that. For a film clip on the main track use delete_clip.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › select it › the bin")
                .id("item", "item", true, WHICH)
                .build(), PieceActions::delete);

        r.add(ActionSpec.of("split_item", "Split a sound or layer")
                .help("Cuts a sound, text, picture, sprite, floating video or adjustment layer in two at a moment on the"
                        + " timeline. Both halves stay where they are. For a film clip on the main track use split_clip.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › select it › Split")
                .id("item", "item", true, WHICH)
                .param("at", Type.TIME_MS, true, "Where to cut")
                .build(), PieceActions::split);

        r.add(ActionSpec.of("duplicate_clip", "Copy a film clip or sound")
                .help("A film clip's copy goes right after it, and what comes later moves along. A sound's copy starts where the"
                        + " sound ends. For other layers use duplicate_layer.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › select it › Duplicate")
                .id("clip", "clip", true, WHICH)
                .build(), PieceActions::duplicate);

        r.add(ActionSpec.of("add_adjustment_layer", "Add an adjustment layer")
                .help("A layer whose grade and effects change everything under it. It covers the whole video unless you give times.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › ＋ › Adjustment layer")
                .text("name", false, "Its name")
                .param("start", Type.TIME_MS, false, "Where it starts (default 0)")
                .param("end", Type.TIME_MS, false, "Where it ends (default the end of the video)")
                .build(), PieceActions::addAdjustment);
    }

    // ── delete ──────────────────────────────────────────────────────────────

    @NonNull
    private static ActionResult delete(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        AudioClip sound = sound(tl, a.str("item"));
        if (sound != null) {
            unlocked(tl, sound.getId());
            tl.removeAudioClip(sound);
            return ActionResult.changed("Deleted the sound " + called(sound) + ".", Collections.singletonList(sound.getId()));
        }
        OrganiseActions.Hit h = layer(tl, a.str("item"));
        unlocked(tl, h.id);
        String what = h.describe();
        Clip partner = h.kind == OrganiseActions.Kind.VIDEO ? tl.findLinkedClip(h.clip) : null;
        if (partner != null && !partner.isOverlayClip()) {
            throw new ActionError(cap(what) + " was recorded together with a clip on the main track, and the Studio deletes the two"
                    + " together. Not done: ask the person to delete it with the bin, so they choose.");
        }
        int freed = setFree(ctx, h.id);
        switch (h.kind) {
            case TEXT: tl.removeTextOverlay(h.text); break;
            case SPRITE: tl.removeSpriteOverlay(h.sprite); break;
            case ADJUSTMENT: tl.removeAdjustmentLayer(h.adjustment); break;
            case VIDEO: tl.removeOverlayClip(h.clip); break;
            default: tl.removeWaveformOverlay(h.wave); break;
        }
        return ActionResult.changed("Deleted " + what + "." + (freed == 0 ? "" : " What followed it stays where it is."), Collections.singletonList(h.id));
    }

    /** What followed the deleted thing lets go and stays where it is: the Studio's own default. */
    private static int setFree(@NonNull StudioCtx ctx, @NonNull String parentId) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        List<String> children = new ArrayList<>();
        for (LinkFollower c : tl.linkFollowers()) {
            SpaceLink l = c.getSpaceLink();
            if (l == null || c.getId().equals(parentId)) continue;
            for (String id : l.parentIds()) {
                if (id.equals(parentId) || id.startsWith(parentId + MeshPinLink.MARK)) { children.add(c.getId()); break; }
            }
        }
        if (children.isEmpty()) return 0;
        StudioLinks links = StudioLinks.of(ctx.app, ctx.project);
        for (String id : children) {
            StudioLinks.Done d = links.unlink(id);
            if (!d.ok) throw new ActionError(d.said + ". Nothing was deleted.");
        }
        return children.size();
    }

    // ── split ───────────────────────────────────────────────────────────────

    @NonNull
    private static ActionResult split(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        long at = Math.max(0, a.whole("at"));
        long total = Math.max(1L, tl.getTotalDurationMs());
        AudioClip sound = sound(tl, a.str("item"));
        if (sound != null) {
            unlocked(tl, sound.getId());
            inside(at, sound.getOffsetMs(), sound.getEndOnTimelineMs(), "The sound " + called(sound));
            AudioClip[] halves = ItemOpsBind.cut(sound, at, ItemOpsBind.SOUND_MIN_LEN_MS);
            if (halves == null) throw new ActionError("That is too close to the sound's edge to cut there. Nothing changed.");
            tl.removeAudioClip(sound);
            tl.addAudioClip(halves[0], false);
            tl.addAudioClip(halves[1], false);
            return cutAt("the sound " + called(sound), at, halves[0].getId(), halves[1].getId());
        }
        OrganiseActions.Hit h = layer(tl, a.str("item"));
        unlocked(tl, h.id);
        String what = h.describe(), id = UUID.randomUUID().toString();
        switch (h.kind) {
            case TEXT: {
                inside(at, h.text.getStartMs(), end(h.text.getEndMs(), total), cap(what));
                TextOverlayItem right = LayerSplit.cut(h.text, at, total, id);
                if (right == null) throw tooClose();
                tl.addTextOverlay(right);
                break;
            }
            case SPRITE: {
                inside(at, h.sprite.getStartMs(), end(h.sprite.getEndMs(), total), cap(what));
                SpriteOverlayItem right = LayerSplit.cut(h.sprite, at, total, id);
                if (right == null) throw tooClose();
                tl.addSpriteOverlay(right);
                break;
            }
            case VIDEO: {
                inside(at, h.clip.getOverlayStartMs(), h.clip.getOverlayStartMs() + h.clip.getTrimmedDurationMs(), cap(what));
                Clip right = ItemOpsBind.cut(h.clip, at, id);
                if (right == null) throw tooClose();
                tl.addOverlayClip(right);
                break;
            }
            case ADJUSTMENT: {
                AdjustmentLayer left = h.adjustment;
                long end = left.getDurationMs() > 0 ? left.getEndMs() : total;
                inside(at, left.getStartMs(), end, cap(what));
                AdjustmentLayer right = left.copy();
                right.setId(id);
                right.setName(left.getName() + " B");
                right.trimStartMs(at);
                right.setDurationMs(end - at);
                left.setDurationMs(at - left.getStartMs());
                tl.addAdjustmentLayer(right);
                break;
            }
            default: throw new ActionError("The Studio can't split a visualizer. Nothing changed.");
        }
        tl.carryLinks(h.id, id);
        return cutAt(what, at, h.id, id);
    }

    private static long end(long endMs, long total) { return endMs == Long.MAX_VALUE || endMs <= 0 ? total : endMs; }

    private static ActionError tooClose() { return new ActionError("That is too close to its edge to cut there. Nothing changed."); }

    private static void inside(long at, long start, long end, String what) throws ActionError {
        if (at <= start || at >= end) {
            throw new ActionError(what + " runs from " + StudioCtx.clock(start) + " to " + StudioCtx.clock(end) + ", so it can't be cut at "
                    + StudioCtx.clock(at) + ". Nothing changed.");
        }
    }

    private static ActionResult cutAt(String what, long at, String left, String right) {
        return ActionResult.changed("Split " + what + " at " + StudioCtx.clock(at) + ".", Arrays.asList(left, right));
    }

    // ── duplicate, add ──────────────────────────────────────────────────────

    @NonNull
    private static ActionResult duplicate(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        String ref = a.str("clip").trim();
        List<Clip> hit = new ArrayList<>();
        for (Clip c : tl.getClips()) if (c.getId().equals(ref)) hit.add(c);
        if (hit.isEmpty()) for (Clip c : tl.getClips()) if (fits(c.getDisplayName(), ref)) hit.add(c);
        if (hit.size() > 1) {
            List<String> ids = new ArrayList<>();
            for (Clip c : hit) ids.add(c.getDisplayName() + " (id " + c.getId() + ")");
            throw new ActionError("More than one clip fits “" + ref + "”: " + String.join(", ", ids) + ". Ask which one, or use its id.");
        }
        if (hit.isEmpty()) {
            AudioClip sound = sound(tl, ref);
            if (sound == null) throw new ActionError("There is no film clip or sound called “" + ref + "” here.");
            unlocked(tl, sound.getId());
            AudioClip copy = new AudioClip(sound);
            copy.setOffsetMs(sound.getEndOnTimelineMs());
            for (AudioClip o : tl.getAudioClips()) {
                if (String.valueOf(o.getLayerId()).equals(String.valueOf(sound.getLayerId())) && o.getOffsetMs() < copy.getEndOnTimelineMs()
                        && copy.getOffsetMs() < o.getEndOnTimelineMs()) {
                    copy.setLayerId(tl.createLayerTrack(TrackKind.AUDIO, "Audio"));
                    break;
                }
            }
            tl.addAudioClip(copy, false);
            return ActionResult.changed("Made a copy of the sound " + called(sound) + ", from " + StudioCtx.clock(copy.getOffsetMs()) + ".",
                    Collections.singletonList(copy.getId()));
        }
        Clip c = hit.get(0);
        unlocked(tl, c.getId());
        Map<String, Long> before = tl.beginStructural();
        int at = tl.duplicateClip(tl.indexOfClip(c));
        tl.endStructural(before);
        tl.shiftTransitionsAfterInsert(at);
        return ActionResult.changed("Made a copy of “" + c.getDisplayName() + "”, right after it.", Collections.singletonList(tl.getClip(at).getId()));
    }

    @NonNull
    private static ActionResult addAdjustment(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        long total = Math.max(1L, tl.getTotalDurationMs());
        long start = a.has("start") ? Math.max(0, a.whole("start")) : 0, end = a.has("end") ? a.whole("end") : Math.max(total, start + 1);
        if (end <= start) throw new ActionError("It has to end after it starts.");
        AdjustmentLayer l = new AdjustmentLayer();
        l.setStartMs(start);
        l.setDurationMs(end - start);
        String name = a.has("name") ? a.str("name").trim() : "";
        l.setName(name.isEmpty() ? "Adjustment " + (tl.getAdjustmentLayers().size() + 1) : name);
        l.setLayerId(freeRow(tl, start, end, total));
        tl.addAdjustmentLayer(l);
        return ActionResult.changed("Added the adjustment layer “" + l.getName() + "” from " + StudioCtx.clock(start) + " to " + StudioCtx.clock(end)
                + ". It changes nothing until it gets a grade or an effect.", Collections.singletonList(l.getId()));
    }

    /** Its own row when that is free over the time, else a new row on top: never over another object. */
    @NonNull
    private static String freeRow(@NonNull Timeline tl, long start, long end, long total) {
        for (Track row : tl.getLayers()) {
            if (!"adjustment".equals(row.getId())) continue;
            if (row.isLocked()) return tl.createLayerTrack(TrackKind.ADJUSTMENT, "Adjustment");
            for (TimedItem o : row.getItems()) {
                long os = o.getTimelineStartMs();
                if (os < end && start < os + Math.max(0, o.getDisplayDurationMs(total))) return tl.createLayerTrack(TrackKind.ADJUSTMENT, "Adjustment");
            }
        }
        return "adjustment";
    }

    // ── finding ─────────────────────────────────────────────────────────────

    /** The sound with this id or name; null when the words fit none, so a layer may still fit them. */
    private static AudioClip sound(@NonNull Timeline tl, @NonNull String ref) throws ActionError {
        String want = ref.trim();
        List<AudioClip> hit = new ArrayList<>();
        for (AudioClip c : tl.getAudioClips()) if (c.getId().equals(want)) return c;
        for (AudioClip c : tl.getAudioClips()) if (c.getLabel() != null && c.getLabel().equalsIgnoreCase(want)) hit.add(c);
        if (hit.isEmpty()) for (AudioClip c : tl.getAudioClips()) if (fits(c.getLabel(), want)) hit.add(c);
        if (hit.isEmpty()) return null;
        if (hit.size() == 1) return hit.get(0);
        List<String> ids = new ArrayList<>();
        for (AudioClip c : hit) ids.add(called(c) + " from " + StudioCtx.clock(c.getOffsetMs()) + " (id " + c.getId() + ")");
        throw new ActionError("More than one sound fits “" + want + "”: " + String.join(", ", ids) + ". Ask which one, or use its id.");
    }

    @NonNull
    private static OrganiseActions.Hit layer(@NonNull Timeline tl, @NonNull String ref) throws ActionError {
        for (Clip c : tl.getClips()) {
            if (c.getId().equals(ref.trim())) throw new ActionError("That is a film clip on the main track: use delete_clip or split_clip for it.");
        }
        return OrganiseActions.find(tl, ref);
    }

    private static boolean fits(String name, @NonNull String want) {
        return name != null && !want.isEmpty() && name.toLowerCase(Locale.ROOT).contains(want.toLowerCase(Locale.ROOT));
    }

    private static void unlocked(@NonNull Timeline tl, @NonNull String id) throws ActionError {
        String locked = ItemLocks.lockedName(tl, id);
        if (locked != null) throw new ActionError(ItemLocks.sentence(locked));
    }

    private static String called(@NonNull AudioClip c) { return c.getLabel() == null || c.getLabel().isEmpty() ? "clip" : "“" + c.getLabel() + "”"; }

    private static String cap(@NonNull String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}
