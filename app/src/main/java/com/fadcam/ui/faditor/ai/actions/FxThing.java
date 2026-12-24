package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.audio.bus.AudioGroup;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.fx.FxPreviewTier;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One thing in the Studio that can carry effect cards: a clip, a floating video, a text or picture, a sprite, an
 * adjustment layer, a sound, or a sound group. Found by its id or its name, for the effect and sound actions.
 */
final class FxThing {
    static final int CLIP = 1, OVERLAY = 2, TEXT = 4, SPRITE = 8, ADJUST = 16, SOUND = 32, GROUP = 64;
    static final int ALL = 127, HEARD = CLIP | OVERLAY | SOUND;

    @NonNull final Object o;
    final int kind;
    @NonNull final String id;
    @NonNull final String name;
    /** Where on the timeline it begins; its sound cards' keys count from {@link #soundFromMs}. */
    final long startMs;
    final long soundFromMs;

    private FxThing(@NonNull Object o, int kind, @NonNull String id, @Nullable String name, long startMs, long soundFromMs) {
        this.o = o;
        this.kind = kind;
        this.id = id;
        this.name = name == null ? "" : name.replaceAll("\\s+", " ").trim();
        this.startMs = startMs;
        this.soundFromMs = soundFromMs;
    }

    @NonNull
    static List<FxThing> all(@NonNull Timeline tl, int kinds) {
        List<FxThing> out = new ArrayList<>();
        if ((kinds & CLIP) != 0) {
            for (int i = 0; i < tl.getClipCount(); i++) {
                long at = tl.getClipStartMs(i);
                out.add(new FxThing(tl.getClip(i), CLIP, tl.getClip(i).getId(), clipName(tl.getClip(i)), at, at));
            }
        }
        if ((kinds & OVERLAY) != 0) {
            for (Clip c : tl.getOverlayClips()) out.add(new FxThing(c, OVERLAY, c.getId(), clipName(c), c.getOverlayStartMs(), c.getOverlayStartMs()));
        }
        if ((kinds & TEXT) != 0) {
            for (TextOverlayItem t : tl.getTextOverlays()) out.add(new FxThing(t, TEXT, t.getId(), t.getText(), t.getStartMs(), 0));
        }
        if ((kinds & SPRITE) != 0) {
            for (SpriteOverlayItem s : tl.getSpriteOverlays()) out.add(new FxThing(s, SPRITE, s.getId(), "", s.getStartMs(), 0));
        }
        if ((kinds & ADJUST) != 0) {
            for (AdjustmentLayer a : tl.getAdjustmentLayers()) out.add(new FxThing(a, ADJUST, a.getId(), a.getName(), a.getStartMs(), a.soundKeysFromMs()));
        }
        if ((kinds & SOUND) != 0) {
            for (AudioClip a : tl.getAudioClips()) out.add(new FxThing(a, SOUND, a.getId(), a.getLabel(), a.getOffsetMs(), a.getOffsetMs()));
        }
        if ((kinds & GROUP) != 0) {
            for (AudioGroup g : tl.getAudioGroups().groups()) out.add(new FxThing(g, GROUP, g.id, g.getName(), 0, 0));
        }
        return out;
    }

    /** By id, else by its whole name, else by a part of it; none or several is an error that names the choices. A locked one is refused. */
    @NonNull
    static FxThing find(@NonNull StudioCtx ctx, @NonNull String ref, int kinds, boolean toChange) throws ActionError {
        Timeline tl = ctx.project.getTimeline();
        List<FxThing> all = all(tl, kinds), exact = new ArrayList<>(), part = new ArrayList<>();
        String r = ref.trim(), want = norm(r);
        FxThing hit = null;
        for (FxThing t : all) {
            if (r.equals(t.id)) hit = t;
            String n = norm(t.name);
            if (n.isEmpty() || want.isEmpty()) continue;
            if (n.equals(want)) exact.add(t);
            else if (n.contains(want)) part.add(t);
        }
        if (hit == null) {
            List<FxThing> some = exact.isEmpty() ? part : exact;
            if (some.size() > 1) throw new ActionError(some.size() + " things match \"" + r + "\": " + listed(some) + ". Ask which one, or use its id.");
            if (some.isEmpty()) {
                throw new ActionError(all.isEmpty() ? "There is nothing in this project that can have that."
                        : "Nothing here is called \"" + r + "\". The choices are: " + listed(all) + ".");
            }
            hit = some.get(0);
        }
        String locked = toChange ? ItemLocks.lockedName(tl, hit.id) : null;
        if (locked != null) throw new ActionError(ItemLocks.sentence(locked));
        return hit;
    }

    /** Its effects on the picture; null when it has none to have, or (unless {@code create}) has none yet. */
    @Nullable
    FxStack picture(boolean create) {
        switch (kind) {
            case CLIP: case OVERLAY: return create ? ((Clip) o).getOrCreateFx() : ((Clip) o).getFx();
            case TEXT: return create ? ((TextOverlayItem) o).getOrCreateFx() : ((TextOverlayItem) o).getFx();
            case SPRITE: return create ? ((SpriteOverlayItem) o).getOrCreateFx() : ((SpriteOverlayItem) o).getFx();
            case ADJUST: return ((AdjustmentLayer) o).getFx();
            default: return null;
        }
    }

    /** Its effects on the sound, the same way. */
    @Nullable
    AudioFxStack sound(boolean create) {
        if (kind == ADJUST) return ((AdjustmentLayer) o).getAudioFx();
        if (kind == GROUP) return ((AudioGroup) o).getAudioFx();
        AudioParams p = params();
        return p == null ? null : create ? p.getOrCreateAudioFx() : p.getAudioFx();
    }

    /** The clip or sound itself, when it has sound of its own. */
    @Nullable
    AudioParams params() {
        if (kind == SOUND) return (AudioParams) o;
        return (kind & (CLIP | OVERLAY)) != 0 && !((Clip) o).isImageClip() ? (Clip) o : null;
    }

    boolean hasPicture() { return (kind & (SOUND | GROUP)) == 0; }

    boolean hasSound() { return (kind & (ADJUST | GROUP)) != 0 || params() != null; }

    @NonNull
    FxPreviewTier.Subject subject() {
        return (kind & (CLIP | ADJUST)) != 0 ? FxPreviewTier.Subject.LAYER : FxPreviewTier.Subject.OBJECT;
    }


    /** "the clip “Beach”", "the picture", "the sound “music.mp3”". */
    @NonNull
    String words() { return "the " + kindWord() + (name.isEmpty() || isPicture() ? "" : " “" + shorter(name) + "”"); }

    private boolean isPicture() { return o instanceof TextOverlayItem && ((TextOverlayItem) o).isImage(); }

    @NonNull
    private String kindWord() {
        switch (kind) {
            case CLIP: return "clip";
            case OVERLAY: return "floating video";
            case TEXT: return isPicture() ? "picture" : "text";
            case SPRITE: return "sprite";
            case ADJUST: return "adjustment layer";
            case SOUND: return "sound";
            default: return "sound group";
        }
    }

    @NonNull
    static String listed(@NonNull List<FxThing> l) {
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (FxThing t : l) {
            if (n++ == 12) return b.append(", … ").append(l.size() - 12).append(" more").toString();
            b.append(b.length() > 0 ? ", " : "").append(t.words().substring(4)).append(" (id ").append(t.id).append(", ")
                    .append(StudioCtx.clock(t.startMs)).append(')');
        }
        return b.length() == 0 ? "none" : b.toString();
    }

    @Nullable
    private static String clipName(@NonNull Clip c) {
        if (c.getLabel() != null && !c.getLabel().trim().isEmpty()) return c.getLabel();
        if (c.getDisplayName() != null && !c.getDisplayName().trim().isEmpty()) return c.getDisplayName();
        return c.getSourceUri() == null ? "" : c.getSourceUri().getLastPathSegment();
    }

    @NonNull
    static String shorter(@NonNull String s) { return s.length() > 30 ? s.substring(0, 30) + "…" : s; }

    @NonNull
    static String norm(@Nullable String s) { return s == null ? "" : s.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT); }
}
