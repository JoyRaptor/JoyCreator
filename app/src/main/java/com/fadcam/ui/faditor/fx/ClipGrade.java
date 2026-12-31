package com.fadcam.ui.faditor.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.effects.EffectStack;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.BlendModes;
import com.fadcam.ui.faditor.model.Clip;
import com.google.gson.JsonObject;

/**
 * Where a clip's ten colour values are, for the Filter sheet: it reads and writes them where the picture reads them
 * (STU-filterreopen: after reopening they were on effect cards and the sheet still wrote the {@link EffectStack}).
 *
 * <p>The sheet itself only knows the {@link EffectStack}. This class fills it before the sheet opens and carries every
 * change to the picture:</p>
 * <ul>
 *   <li>No look's table on the clip: the values are on the clip's lowest Color Grade and Film Look cards, from the first
 *       touch on, so a fresh clip and a reopened one go the same way. The stack is then only a mirror for the sheet.</li>
 *   <li>A table on the clip: the values stay in the stack. There they run before the table, and cards run after it: one
 *       order, so leaving and reopening does not change the film ({@link FxGradeMigration} leaves such a clip alone too).</li>
 *   <li>A clip an older version already moved to cards although it has a table: its film is made in that order, so its
 *       sliders write the cards until the person chooses a look or resets it.</li>
 *   <li>A floating clip: only its cards are ever drawn, so its values are always there.</li>
 * </ul>
 *
 * <p>One object for one visit to the sheet. {@link #step} is that visit's Undo step.</p>
 */
public final class ClipGrade {

    private static final String COLOUR_CARD = FxGradeMigration.EFFECT_COLOR_GRADE, FILM_CARD = FxGradeMigration.EFFECT_FILM;
    /** From the bottom up, as the migration lays them. */
    private static final String[] CARDS = {COLOUR_CARD, FILM_CARD};
    private static final String[] COLOUR = {"exposure", "contrast", "saturation", "temperature", "tint"};
    private static final String[] FILM = {"highlights", "shadows", "fade", "vignette", "grain"};
    private static final float EPS = 0.001f;

    /** The clip's colours as they were at one moment: both places. */
    public static final class State {
        private final EffectStack stack;
        @Nullable private final FxStack fx;

        public State(@NonNull Clip clip) {
            stack = new EffectStack(clip.getEffectStack());
            fx = clip.getFx() == null ? null : clip.getFx().copy();
        }

        /** Into the clip's own objects: an open effects drawer holds the clip's {@link FxStack}. */
        public void putBack(@NonNull Clip clip) {
            clip.getEffectStack().copyFrom(stack);
            if (fx != null || clip.getFx() != null) clip.getOrCreateFx().copyFrom(fx == null ? new FxStack() : fx);
        }

        boolean same(@NonNull State o) { return stack.equals(o.stack) && words(fx).equals(words(o.fx)); }

        private static String words(@Nullable FxStack fx) {
            if (fx == null || fx.isEmpty()) return "";
            JsonObject j = fx.toJson();
            j.remove("nextSlot");
            return j.toString();
        }
    }

    @NonNull private final Clip clip;
    @NonNull private final State before;
    /** Whether the clip has a table, and whether its values are in the stack, as of the last change. */
    private boolean table, inStack;

    /** Fills the clip's stack with what the picture shows at {@code ms} of the film. */
    public ClipGrade(@NonNull Clip clip, long ms) {
        this.clip = clip;
        read(clip, ms);
        before = new State(clip);
        note();
    }

    private void note() {
        table = FxGradeMigration.hasTable(clip.getEffectStack());
        inStack = inStack(clip);
    }

    /** One control of the sheet was moved, or a table chosen or taken away: the stack holds the new values. */
    public void changed(long ms) {
        if (FxGradeMigration.hasTable(clip.getEffectStack()) != table && !clip.isOverlayClip()) crossTable(clip);
        if (!inStack(clip)) toCards(clip, ms);
        note();
    }

    /** A whole look was chosen, or everything reset: it replaces the colours the clip had, their keys too. */
    public void chosen() {
        if (FxGradeMigration.hasTable(clip.getEffectStack()) && !clip.isOverlayClip()) {
            if (!inStack) for (String id : CARDS) removeCard(clip, id);
            clip.getEffectStack().setFxMigrated(false);
        } else {
            writeCards(clip);
        }
        note();
    }

    /** At the end of the visit: what it was before, when anything is different now; else null. */
    @Nullable
    public State step() {
        for (String id : CARDS) dropIdle(id);
        return before.same(new State(clip)) ? null : before;
    }

    /**
     * Gives {@code to} the colours of {@code from}, whose stack this visit keeps filled.
     *
     * @return what {@code to} was before, or null when it looks like that already
     */
    @Nullable
    public static State copy(@NonNull Clip from, @NonNull Clip to, long ms) {
        read(to, ms);
        EffectStack look = from.getEffectStack();
        // A clip of the film gives its own order on; a floating clip draws no table, so its look goes on as a new one.
        boolean stack = !to.isOverlayClip() && (inStack(from) || from.isOverlayClip() && FxGradeMigration.hasTable(look)), was = inStack(to);
        if (to.getEffectStack().equals(look) && plain(to) && (was == stack || !look.hasGrade())) return null;
        State before = new State(to);
        if (!was) for (String id : CARDS) removeCard(to, id);
        to.getEffectStack().copyFrom(look);
        if (stack) to.getEffectStack().setFxMigrated(false);
        else writeCards(to);
        return before;
    }

    /** Whether the clip's colours are changed at all, wherever that is written. For the light on the Filter tool. */
    public static boolean shows(@NonNull Clip clip) {
        if (clip.getEffectStack().isActive()) return true;
        for (String id : CARDS) {
            FxInstance c = card(clip.getFx(), id);
            if (c != null && c.enabled && !idle(clip.getFx(), c)) return true;
        }
        return false;
    }

    // ── the two places ────────────────────────────────────────────────────

    /** Whether the picture reads the values from the stack: see the class note. */
    private static boolean inStack(@NonNull Clip clip) {
        EffectStack s = clip.getEffectStack();
        return !clip.isOverlayClip() && !s.isFxMigrated() && FxGradeMigration.hasTable(s);
    }

    private static void read(@NonNull Clip clip, long ms) {
        EffectStack s = clip.getEffectStack();
        if (inStack(clip)) return;
        if (!s.isFxMigrated() && s.hasGrade()) {
            // A floating clip's old values were never drawn. They stay on the sliders, and the first pull brings them into the picture.
            if (clip.isOverlayClip()) return;
            FxGradeMigration.migrate(s, clip.getOrCreateFx());   // as reopening does: the same picture
        }
        for (String id : CARDS) {
            FxInstance c = card(clip.getFx(), id);
            for (String name : names(id)) put(s, name, c == null || !c.enabled ? neutral(name) : shown(clip.getFx(), c, name, ms));
        }
        s.setFxMigrated(hasCards(clip));   // the stack is a mirror now: reopening must not lay its values over the cards once more
    }

    /** The table came or went: the values change places with it, so that they keep running before it. */
    private static void crossTable(@NonNull Clip clip) {
        EffectStack s = clip.getEffectStack();
        if (!FxGradeMigration.hasTable(s)) {
            if (!s.isFxMigrated() && s.hasGrade()) FxGradeMigration.migrate(s, clip.getOrCreateFx());
        } else if (atTheBottom(clip.getFx()) && plain(clip)) {
            for (String id : CARDS) removeCard(clip, id);
            s.setFxMigrated(false);
        } else {
            s.setFxMigrated(true);   // keys, or an effect under them, cannot go into the stack: they stay cards
        }
    }

    /** Every value onto its card, and nothing else left on the two cards. A card with nothing to do goes. */
    private static void writeCards(@NonNull Clip clip) {
        EffectStack s = clip.getEffectStack();
        for (String id : CARDS) {
            if (neutral(s, id)) removeCard(clip, id);
            else writeWhole(clip, id);
        }
        s.setFxMigrated(hasCards(clip));
    }

    /** Only the values that differ from what the picture shows: a key stays a key, and the others keep theirs. */
    private static void toCards(@NonNull Clip clip, long ms) {
        EffectStack s = clip.getEffectStack();
        for (String id : CARDS) {
            FxInstance c = card(clip.getFx(), id);
            boolean drawn = c != null && c.enabled;
            for (String name : names(id)) {
                float want = get(s, name);
                if (Math.abs(want - (drawn ? shown(clip.getFx(), c, name, ms) : neutral(name))) < 0.0001f) continue;
                if (!drawn) {              // a card switched off showed nothing: it comes back with what the sheet says
                    writeWhole(clip, id);
                    break;
                }
                FxParam p = c.def() == null ? null : c.def().param(name);
                if (p == null) continue;
                KeyframeTrack keys = clip.getFx().keys == null ? null : clip.getFx().keys.get(c.track(p));
                if (keys != null && keys.isAnimated()) {
                    keys.put(ms, want, Easing.EASE_IN_OUT);
                } else {
                    c.set(p, want);
                    if (keys != null) for (Keyframe k : keys.keyframes) k.value = want;
                }
            }
        }
        s.setFxMigrated(hasCards(clip));
    }

    /** A card this visit made and that ended with nothing to do. One that was there before is the person's own. */
    private void dropIdle(@NonNull String id) {
        FxInstance c = card(clip.getFx(), id);
        if (inStack(clip) || c == null || !idle(clip.getFx(), c)) return;
        if (before.fx != null) for (FxInstance b : before.fx.cards()) if (b.slot == c.slot) return;
        removeCard(clip, id);
        if (!hasCards(clip)) clip.getEffectStack().setFxMigrated(false);
    }

    // ── the cards ─────────────────────────────────────────────────────────

    private static String[] names(@NonNull String id) { return COLOUR_CARD.equals(id) ? COLOUR : FILM; }

    /** The lowest of its kind: where the migration puts them, and the one Joybot's set_color_grade writes. */
    @Nullable
    private static FxInstance card(@Nullable FxStack fx, @NonNull String id) {
        if (fx != null) for (FxInstance c : fx.cards()) if (id.equals(c.effectId)) return c;
        return null;
    }

    private static boolean hasCards(@NonNull Clip clip) {
        return card(clip.getFx(), COLOUR_CARD) != null || card(clip.getFx(), FILM_CARD) != null;
    }

    private static void removeCard(@NonNull Clip clip, @NonNull String id) {
        FxInstance c = card(clip.getFx(), id);
        if (c != null) clip.getFx().remove(clip.getFx().cards().indexOf(c));
    }

    /** The card with the stack's values and nothing else: no key, no music, switched on. A new one goes to the bottom. */
    private static void writeWhole(@NonNull Clip clip, @NonNull String id) {
        FxStack fx = clip.getOrCreateFx();
        FxInstance c = card(fx, id);
        if (c == null) {
            c = fx.add(id);
            fx.move(fx.size() - 1, FILM_CARD.equals(id) ? fx.cards().indexOf(card(fx, COLOUR_CARD)) + 1 : 0);
        }
        c.reset();
        c.music.clear();
        c.enabled = true;
        c.opacity = 1f;
        c.blendMode = BlendModes.NORMAL;
        FxEffectDef def = c.def();
        if (def == null) return;
        for (String name : names(id)) {
            FxParam p = def.param(name);
            if (p == null) continue;
            if (fx.keys != null) fx.keys.removeProperty(c.track(p));
            float v = get(clip.getEffectStack(), name);
            if (v != neutral(name)) c.set(p, v);
        }
    }

    /** As {@link FxStack#resolveAt(long)} has it: keys count only once something in the stack moves. */
    private static float shown(@NonNull FxStack fx, @NonNull FxInstance c, @NonNull String name, long ms) {
        FxParam p = c.def() == null ? null : c.def().param(name);
        if (p == null) return neutral(name);
        return fx.isAnimated() ? fx.keys.valueAt(c.track(p), ms, c.getScalar(p)) : c.getScalar(p);
    }

    private static boolean keyed(@NonNull FxStack fx, @NonNull FxInstance c) {
        if (fx.keys != null && c.def() != null) for (FxParam p : c.def().params) if (fx.keys.hasProperty(c.track(p))) return true;
        return !c.music.isEmpty();
    }

    /** No key, no music, and every value neutral. */
    private static boolean idle(@NonNull FxStack fx, @NonNull FxInstance c) {
        if (keyed(fx, c)) return false;
        for (String name : names(c.effectId)) if (Math.abs(shown(fx, c, name, 0) - neutral(name)) > EPS) return false;
        return true;
    }

    /** Whether the two cards hold plain values and nothing a stack could not hold. */
    private static boolean plain(@NonNull Clip clip) {
        for (String id : CARDS) {
            FxInstance c = card(clip.getFx(), id);
            if (c != null && (keyed(clip.getFx(), c) || !c.enabled || c.opacity != 1f || !BlendModes.NORMAL.equals(c.blendMode))) return false;
        }
        return true;
    }

    /** Whether they lie as the migration lays them, with no other effect under them. */
    private static boolean atTheBottom(@Nullable FxStack fx) {
        int at = 0;
        for (String id : CARDS) {
            FxInstance c = card(fx, id);
            if (c != null && fx.cards().indexOf(c) != at++) return false;
        }
        return true;
    }

    // ── the ten values of a stack, by the cards' names ────────────────────

    private static float neutral(@NonNull String name) { return "saturation".equals(name) ? 1f : 0f; }

    private static boolean neutral(@NonNull EffectStack s, @NonNull String id) {
        for (String name : names(id)) if (Math.abs(get(s, name) - neutral(name)) > EPS) return false;
        return true;
    }

    private static float get(@NonNull EffectStack s, @NonNull String name) {
        switch (name) {
            case "exposure": return s.getExposure();
            case "contrast": return s.getContrast();
            case "saturation": return s.getSaturation();
            case "temperature": return s.getTemperature();
            case "tint": return s.getTint();
            case "highlights": return s.getHighlights();
            case "shadows": return s.getShadows();
            case "fade": return s.getFade();
            case "vignette": return s.getVignette();
            case "grain": return s.getGrain();
            default: throw new IllegalArgumentException(name);
        }
    }

    private static void put(@NonNull EffectStack s, @NonNull String name, float v) {
        switch (name) {
            case "exposure": s.setExposure(v); break;
            case "contrast": s.setContrast(v); break;
            case "saturation": s.setSaturation(v); break;
            case "temperature": s.setTemperature(v); break;
            case "tint": s.setTint(v); break;
            case "highlights": s.setHighlights(v); break;
            case "shadows": s.setShadows(v); break;
            case "fade": s.setFade(v); break;
            case "vignette": s.setVignette(v); break;
            case "grain": s.setGrain(v); break;
            default: throw new IllegalArgumentException(name);
        }
    }
}
