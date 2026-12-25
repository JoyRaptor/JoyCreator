package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.fx.FxBlurbs;
import com.fadcam.ui.faditor.fx.FxCost;
import com.fadcam.ui.faditor.fx.FxDeviceGuard;
import com.fadcam.ui.faditor.fx.FxEffectDef;
import com.fadcam.ui.faditor.fx.FxInstance;
import com.fadcam.ui.faditor.fx.FxParam;
import com.fadcam.ui.faditor.fx.FxPreviewTier;
import com.fadcam.ui.faditor.fx.FxRegistry;
import com.fadcam.ui.faditor.fx.FxStack;
import com.fadcam.ui.faditor.keyframe.Easing;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.tools.sound.CleanUpTarget;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Studio's effect cards, on pictures and on sounds (R-ST1): add one, skip it, delete it, put it in another place,
 * its strength, its blend, its numbers, and keys that move those over time. Everything the FX tab and the sound
 * drawer's Effects tab do, one for one, on the same stacks.
 */
final class EffectActions {
    private EffectActions() { }

    private static final String FAMILY = "effects";
    private static final String ITEM = "The clip, floating video, text, picture, sprite, adjustment layer, sound or sound group: its id or its name";
    private static final String NUMBERS = "Settings as name=value, split by commas: \"radius=20, mix=0.4\". Colours like #FF8800, places like 0.5/0.5, choices by their name";
    private static final String CLEAN = "clean-up", POLISH = "live voice polish";

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        r.add(ActionSpec.of("list_effects", "See the effects")
                .help("With item: the effect cards on it, in order, with their settings. With effect: what that effect's settings are"
                        + " called and how far they go. With neither: every effect there is, for pictures and for sounds.")
                .wing("STUDIO", FAMILY).effect(Effect.READ).where("Studio › tap an item › FX, or a sound › Effects")
                .id("item", "any", false, ITEM)
                .text("effect", false, "An effect's name")
                .build(), EffectActions::list);

        r.add(ActionSpec.of("add_effect", "Add an effect")
                .help("Put an effect card on an item. Pictures: blur, glow, pixelate, vignette, VHS, shake, ripple and more. Sounds: echo,"
                        + " reverb, equaliser (bass, treble), tone (a note, a buzz or noise), step back (music under a voice)."
                        + " Colour grading is set_color_grade; removing noise or room echo is fix_audio.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › tap an item › FX › Add effect")
                .id("item", "any", true, ITEM)
                .text("effect", true, "The effect's name")
                .text("numbers", false, NUMBERS)
                .build(), EffectActions::add);

        r.add(ActionSpec.of("change_effect", "Change an effect")
                .help("Change one effect card: on=false skips it and keeps it, strength and blend (pictures), numbers, place in the"
                        + " order. With at, the numbers are keyed at that moment of the timeline: two moments or more make it move"
                        + " over time. clearKeys=true makes it stand still again.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › tap an item › FX › the card")
                .id("item", "any", true, ITEM)
                .text("effect", true, "The card's name, or its number from list_effects")
                .flag("on", false, "false skips it, true brings it back")
                .number("strength", false, "How much of it shows, 0 to 1 (pictures)", 0.0, 1.0)
                .choice("blend", false, "How it mixes with what is under it (pictures)", LooksActions.MODES)
                .text("numbers", false, NUMBERS)
                .number("place", false, "1 = first in the order", 1.0, 99.0)
                .time("at", false, "Key the numbers at this moment of the timeline", null, null)
                .flag("clearKeys", false, "true takes its keys away")
                .build(), EffectActions::change);

        r.add(ActionSpec.of("remove_effect", "Take an effect off")
                .help("Delete one effect card, or all of them with effect=\"all\". A sound's clean-up and its live voice polish are cards too.")
                .wing("STUDIO", FAMILY).effect(Effect.DESTRUCTIVE).where("Studio › tap an item › FX › the card's bin")
                .id("item", "any", true, ITEM)
                .text("effect", true, "The card's name, its number from list_effects, or \"all\"")
                .build(), EffectActions::remove);
    }

    // ── One card, of either sort ─────────────────────────────────────────────────────────────────────────────

    /** A card on an item: a picture effect, a sound effect, its clean-up, or the live voice polish. */
    private static final class Card {
        final FxThing t;
        final int index;
        @Nullable final FxInstance fx;
        @Nullable final AudioFxCard snd;
        final String name;

        Card(FxThing t, int index, @Nullable FxInstance fx, @Nullable AudioFxCard snd, String name) {
            this.t = t;
            this.index = index;
            this.fx = fx;
            this.snd = snd;
            this.name = name;
        }

        boolean isClean() { return CLEAN.equals(name); }

        boolean on() {
            if (fx != null) return fx.enabled;
            if (snd != null) return snd.enabled;
            return !isClean() || CleanUpTarget.of(params()).isOn();
        }

        AudioParams params() { return t.params(); }

        void on(boolean on) throws ActionError {
            if (fx != null) fx.enabled = on;
            else if (snd != null) t.sound(true).setEnabled(index, on);
            else if (!isClean()) params().setVoiceFxEnabled(on);
            else {
                CleanUpTarget c = CleanUpTarget.of(params());
                if (!on && c.offLosesCopy()) throw new ActionError("This clean-up is an old one that can't be skipped and kept, only taken off (remove_effect).");
                c.setOn(on);
            }
        }

        void delete() {
            if (fx != null) t.picture(true).remove(t.picture(true).cards().indexOf(fx));
            else if (snd != null) t.sound(true).remove(t.sound(true).cards().indexOf(snd));
            else if (isClean()) CleanUpTarget.of(params()).revert();
            else params().setVoiceFxEnabled(false);
        }
    }

    @NonNull
    private static List<Card> cards(@NonNull FxThing t) {
        List<Card> out = new ArrayList<>();
        FxStack p = t.picture(false);
        for (int i = 0; p != null && i < p.size(); i++) {
            FxInstance c = p.cards().get(i);
            out.add(new Card(t, i, c, null, c.def() == null ? c.effectId : c.def().displayName));
        }
        AudioFxStack s = t.sound(false);
        for (int i = 0; s != null && i < s.size(); i++) out.add(new Card(t, i, null, s.get(i), soundName(s.get(i).id)));
        AudioParams a = t.params();
        CleanUpTarget c = a == null ? null : CleanUpTarget.of(a);
        if (c != null && c.hasCard()) out.add(new Card(t, 0, null, null, CLEAN));
        if (a != null && a.isVoiceFxEnabled()) out.add(new Card(t, 0, null, null, POLISH));
        return out;
    }

    @NonNull
    private static Card card(@NonNull FxThing t, @NonNull String ref) throws ActionError {
        List<Card> all = cards(t);
        if (all.isEmpty()) throw new ActionError("There are no effects on " + t.words() + ".");
        String want = plain(ref);
        if (want.matches("\\d{1,3}")) {
            int n = Integer.parseInt(want);
            if (n < 1 || n > all.size()) throw new ActionError("There is no card " + n + " on " + t.words() + ". It has: " + brief(all) + ".");
            return all.get(n - 1);
        }
        List<Card> exact = new ArrayList<>(), part = new ArrayList<>();
        for (Card c : all) {
            String id = c.fx != null ? c.fx.effectId : c.snd != null ? c.snd.id : c.name, n = plain(c.name);
            if (n.equals(want) || plain(id).equals(want)) exact.add(c);
            else if (!want.isEmpty() && (n.contains(want) || want.contains(n))) part.add(c);
        }
        List<Card> hit = exact.isEmpty() ? part : exact;
        if (hit.size() == 1) return hit.get(0);
        throw new ActionError((hit.isEmpty() ? "There is no \"" + ref + "\" on " : hit.size() + " cards match \"" + ref + "\" on ") + t.words()
                + ". It has: " + brief(all) + "." + (hit.isEmpty() ? "" : " Give the card's number."));
    }

    @NonNull
    private static String brief(@NonNull List<Card> all) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) l.add((i + 1) + " " + all.get(i).name + (all.get(i).on() ? "" : " (skipped)"));
        return join(l);
    }

    // ── What a kind of effect is ─────────────────────────────────────────────────────────────────────────────

    private static final String[] SOUNDS = {AudioFxTypes.ECHO, AudioFxTypes.REVERB, AudioFxTypes.EQ, AudioFxTypes.TONE, AudioFxTypes.STEP_BACK};

    @NonNull
    private static String soundName(@NonNull String id) {
        switch (id) {
            case AudioFxTypes.ECHO: return "echo";
            case AudioFxTypes.REVERB: return "reverb";
            case AudioFxTypes.EQ: return "equaliser";
            case AudioFxTypes.TONE: return "tone";
            case AudioFxTypes.STEP_BACK: return "step back for a voice";
            case AudioFxTypes.QUIET: return "quietened words";
            case AudioFxTypes.CLEAN: return "cleaned words";
            case AudioFxTypes.VOICES: return "voice levels";
            default: return id;
        }
    }

    /** One effect a person can add: a picture's, or a sound's by its card id. */
    private static final class Kind {
        @Nullable final FxEffectDef def;
        @Nullable final String sound;
        final String name;

        Kind(@Nullable FxEffectDef def, @Nullable String sound) {
            this.def = def;
            this.sound = sound;
            name = def != null ? def.displayName : soundName(sound);
        }
    }

    @NonNull
    private static List<Kind> kinds(@Nullable FxThing t) {
        List<Kind> out = new ArrayList<>();
        if (t == null || t.hasPicture()) {
            for (FxEffectDef d : FxRegistry.all()) {
                if (FxDeviceGuard.isUnavailable(d.id) || t != null && !FxPreviewTier.canExportOn(d, t.subject())) continue;
                out.add(new Kind(d, null));
            }
        }
        if (t == null || t.hasSound()) for (String s : SOUNDS) if (t == null || soundFits(t, s)) out.add(new Kind(null, s));
        return out;
    }

    /** A layer or a group makes no sound of its own, and only a sound can look for the voice it steps back for. */
    private static boolean soundFits(@NonNull FxThing t, @NonNull String s) {
        if (AudioFxTypes.STEP_BACK.equals(s)) return t.kind == FxThing.SOUND;
        return !AudioFxTypes.TONE.equals(s) || t.params() != null;
    }

    @NonNull
    private static Kind kind(@Nullable FxThing t, @NonNull String ref) throws ActionError {
        String want = plain(ref);
        switch (want) {   // the words people use
            case "blur": want = "gaussian blur"; break;
            case "eq": case "equalizer": case "equaliser": case "bass": case "treble": want = "eq"; break;
            case "noise": if (t != null && !t.hasPicture()) want = "tone"; break;
            case "hum": case "beep": case "tone or noise": case "white noise": case "pink noise": want = "tone"; break;
            case "gradient": want = "gradient fill"; break;
            case "duck": case "ducking": want = "stepback"; break;
            default: break;
        }
        List<Kind> part = new ArrayList<>();
        for (Kind k : kinds(t)) {
            String id = plain(k.def != null ? k.def.id : k.sound), n = plain(k.name);
            if (id.equals(want) || n.equals(want)) return k;
            if (!want.isEmpty() && (n.contains(want) || want.contains(n))) part.add(k);
        }
        if (part.size() == 1) return part.get(0);
        List<String> names = new ArrayList<>();
        for (Kind k : part.isEmpty() ? kinds(t) : part) names.add(k.name);
        if (t != null && part.isEmpty()) {
            for (Kind k : kinds(null)) {
                if (!plain(k.def != null ? k.def.id : k.sound).equals(want) && !plain(k.name).equals(want)) continue;
                throw new ActionError(k.name + " can't go on " + t.words() + "." + (t.hasPicture() && k.def != null
                        ? " It works on a clip of the film or on an adjustment layer." : "") + " What can: " + join(names) + ".");
            }
        }
        throw new ActionError((part.isEmpty() ? "There is no effect called \"" : "Which one is \"") + ref + "\"? Choose from: " + join(names) + ".");
    }

    // ── A setting ────────────────────────────────────────────────────────────────────────────────────────────

    private static final String[] WAVES = {"sine", "triangle", "square", "saw", "white noise", "pink noise"};
    /** The equaliser's eight points under names a person knows; the first of a pair is the point's place in Hz. */
    private static final String[][] EQ = {{"bass", "g0"}, {"lowMids", "g1"}, {"voice", "g2"}, {"treble", "g3"}, {"lowCutHz", "f6"}, {"highCutHz", "f7"},
            {"bassHz", "f0"}, {"lowMidsHz", "f1"}, {"voiceHz", "f2"}, {"trebleHz", "f3"}};

    /** One setting of an effect: its names, how far it goes, and how a value is written. */
    private static final class Knob {
        final String name, label;
        @Nullable final FxParam fx;
        @Nullable final AudioFxTypes.Param snd;

        Knob(@NonNull FxParam p) {
            name = p.name;
            label = p.label;
            fx = p;
            snd = null;
        }

        Knob(@NonNull String name, @NonNull AudioFxTypes.Param p) {
            this.name = name;
            label = "delayMs".equals(name) ? "Delay" : "feedback".equals(name) ? "Repeats" : "roomSize".equals(name) ? "Room"
                    : "hz".equals(name) ? "Pitch" : "level".equals(name) ? "Volume" : name;
            fx = null;
            snd = p;
        }

        boolean canKey() { return fx != null ? fx.keyable : snd.keyed; }

        /** "radius (Radius) 0 to 60". */
        @NonNull
        String range() {
            String n = label.equalsIgnoreCase(name) ? name : name + " (" + label + ")";
            if (fx == null) return n + ("wave".equals(name) ? ": " + join(Arrays.asList(WAVES)) : " " + num(snd.min) + " to " + num(snd.max));
            switch (fx.kind) {
                case BOOL: return n + ": on or off";
                case ENUM: return n + ": " + join(Arrays.asList(fx.enumLabels()));
                case COLOR: return n + ": a colour, #RRGGBB";
                case POINT: return n + ": a place, 0.5/0.5 is the middle";
                case FLOAT: return n + " " + num(fx.min) + " to " + num(fx.max);
                default: return n + ": drawn by hand in the FX tab";
            }
        }

        /** The value as a person writes it. */
        @NonNull
        String show(@NonNull float[] v) {
            if (fx == null) return "wave".equals(name) ? WAVES[Math.max(0, Math.min(WAVES.length - 1, Math.round(v[0])))] : num(v[0]);
            switch (fx.kind) {
                case BOOL: return v[0] >= 0.5f ? "on" : "off";
                case ENUM: return fx.enumLabels()[Math.max(0, Math.min(fx.enumLabels().length - 1, Math.round(v[0])))];
                case COLOR: return String.format(Locale.US, "#%02X%02X%02X", Math.round(v[0] * 255), Math.round(v[1] * 255), Math.round(v[2] * 255));
                case POINT: return num(v[0]) + "/" + num(v[1]);
                case FLOAT: return num(v[0]);
                default: return "drawn by hand";
            }
        }

        /** What was written, as the card holds it. Out of range is an error, never quietly another number. */
        @NonNull
        float[] read(@NonNull String s) throws ActionError {
            String w = plain(s);
            FxParam.Kind k = fx == null ? FxParam.Kind.FLOAT : fx.kind;
            if (fx == null && "wave".equals(name)) {
                for (int i = 0; i < WAVES.length; i++) if (WAVES[i].equals(w) || WAVES[i].startsWith(w + " ")) return new float[]{i};
            } else if (k == FxParam.Kind.BOOL) {
                if (w.matches("on|true|yes|1")) return new float[]{1};
                if (w.matches("off|false|no|0")) return new float[]{0};
            } else if (k == FxParam.Kind.ENUM) {
                String[] l = fx.enumLabels();
                for (int i = 0; i < l.length; i++) if (plain(l[i]).equals(w)) return new float[]{i};
            } else if (k == FxParam.Kind.COLOR) {
                Integer c = Args.parseColor(s);
                if (c != null) return new float[]{(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f};
            } else if (k == FxParam.Kind.POINT) {
                String[] xy = s.trim().split("[/ x]+");
                if (xy.length == 2) return new float[]{within(xy[0], 0, 1), within(xy[1], 0, 1)};
            } else if (k == FxParam.Kind.FLOAT) {
                return new float[]{fx == null ? within(s, snd.min, snd.max) : within(s, fx.min, fx.max)};
            }
            throw new ActionError("\"" + s + "\" doesn't fit " + range() + ".");
        }

        private float within(@NonNull String s, float min, float max) throws ActionError {
            Double d = ActionSpec.asNumber(s);
            if (d == null || d.isNaN() || d < min || d > max) throw new ActionError("\"" + s.trim() + "\" doesn't fit " + range() + ".");
            return d.floatValue();
        }
    }

    @NonNull
    private static List<Knob> knobs(@Nullable FxEffectDef def, @Nullable String sound) {
        List<Knob> out = new ArrayList<>();
        if (def != null) for (FxParam p : def.params) out.add(new Knob(p));
        AudioFxTypes.Type type = sound == null ? null : AudioFxTypes.get(sound);
        if (type == null) return out;
        if (AudioFxTypes.EQ.equals(sound)) {
            for (String[] e : EQ) for (AudioFxTypes.Param p : type.params) if (p.name.equals(e[1])) out.add(new Knob(e[0], p));
        } else {
            for (AudioFxTypes.Param p : type.params) if (!"bleep".equals(p.name) && !"left".equals(p.name)) out.add(new Knob(p.name, p));
        }
        return out;
    }

    @NonNull
    private static List<Knob> knobs(@NonNull Card c) { return knobs(c.fx == null ? null : c.fx.def(), c.snd == null ? null : c.snd.id); }

    /** "radius=20, mix=0.4" read against the effect's own settings: every one of them right, or nothing is changed. */
    @NonNull
    private static Map<Knob, float[]> numbers(@Nullable String s, @NonNull List<Knob> knobs, @NonNull String effect) throws ActionError {
        Map<Knob, float[]> out = new LinkedHashMap<>();
        if (s == null) return out;
        for (String one : s.replaceAll("[\\[\\]{}\"]", " ").split("[,;\n]")) {
            if (one.trim().isEmpty()) continue;
            String[] kv = one.split("[=:]", 2);
            if (kv.length < 2) throw new ActionError("\"" + one.trim() + "\" needs a value, like name=value. " + ranges(effect, knobs));
            String want = squeezed(kv[0]);
            Knob k = null;
            for (Knob x : knobs) if (squeezed(x.name).equals(want) || squeezed(x.label).equals(want)) { k = x; break; }
            if (k == null) throw new ActionError("There is no setting \"" + kv[0].trim() + "\". " + ranges(effect, knobs));
            out.put(k, k.read(kv[1].trim()));
        }
        return out;
    }

    @NonNull
    private static String ranges(@NonNull String effect, @NonNull List<Knob> knobs) {
        List<String> l = new ArrayList<>();
        for (Knob k : knobs) l.add(k.range());
        return l.isEmpty() ? effect + " has no settings." : effect + " has: " + join(l, "; ") + ".";
    }

    @NonNull
    private static String said(@NonNull Map<Knob, float[]> v) {
        List<String> l = new ArrayList<>();
        for (Map.Entry<Knob, float[]> e : v.entrySet()) l.add(e.getKey().label.toLowerCase(Locale.ROOT) + " " + e.getKey().show(e.getValue()));
        return join(l);
    }

    private static void write(@NonNull Card c, @NonNull Map<Knob, float[]> v) {
        for (Map.Entry<Knob, float[]> e : v.entrySet()) {
            Knob k = e.getKey();
            if (c.fx != null) c.fx.set(k.fx, e.getValue());
            else c.snd.set(k.snd.name, e.getValue()[0]);
            pointOn(c, k);
        }
    }

    /** The equaliser's low and high cut only work once their points are there. */
    private static void pointOn(@NonNull Card c, @NonNull Knob k) {
        if (c.snd != null && AudioFxTypes.EQ.equals(c.snd.id) && k.snd.name.matches("[fg]\\d")) c.snd.set("o" + k.snd.name.charAt(1), 1);
    }

    // ── Doing it ─────────────────────────────────────────────────────────────────────────────────────────────

    @NonNull
    private static ActionResult list(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        String item = a.str("item"), effect = a.str("effect");
        FxThing t = item == null ? null : FxThing.find(ctx, item, FxThing.ALL, false);
        if (effect != null) {
            Kind k = kind(t, effect);
            String s = ranges(k.name, knobs(k.def, k.sound));
            if (k.def != null) s = FxBlurbs.of(k.def) + " " + s + (k.def.foldsColor() ? " It also has a strength and a blend." : "");
            return ActionResult.unchanged(s);
        }
        if (t == null) {
            List<String> pic = new ArrayList<>(), snd = new ArrayList<>();
            for (Kind k : kinds(null)) (k.def != null ? pic : snd).add(k.name);
            return ActionResult.unchanged("For pictures: " + join(pic) + ". For sounds: " + join(snd) + ".");
        }
        List<Card> all = cards(t);
        if (all.isEmpty()) return ActionResult.unchanged("There are no effects on " + t.words() + ".");
        StringBuilder b = new StringBuilder("On ").append(t.words()).append(", in order:");
        for (int i = 0; i < all.size(); i++) {
            Card c = all.get(i);
            b.append('\n').append(i + 1).append(". ").append(c.name).append(c.on() ? "" : " (skipped)");
            List<String> l = new ArrayList<>();
            for (Knob k : knobs(c)) {
                if (k.fx != null && (k.fx.kind == FxParam.Kind.GRADIENT || k.fx.kind == FxParam.Kind.CURVE)) continue;
                l.add(k.name + "=" + k.show(c.fx != null ? c.fx.get(k.fx) : new float[]{c.snd.get(k.snd.name)}) + (keyed(c, k) ? " (keyed)" : ""));
            }
            if (c.fx != null && c.fx.opacity != 1f) l.add("strength=" + num(c.fx.opacity));
            if (c.fx != null && !"NORMAL".equalsIgnoreCase(c.fx.blendMode)) l.add("blend=" + c.fx.blendMode);
            if (!l.isEmpty()) b.append(": ").append(join(l));
        }
        return ActionResult.unchanged(b.toString());
    }

    @NonNull
    private static ActionResult add(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        FxThing t = FxThing.find(ctx, a.str("item"), FxThing.ALL, true);
        Kind k = kind(t, a.str("effect"));
        Map<Knob, float[]> v = numbers(a.str("numbers"), knobs(k.def, k.sound), k.name);
        Card c;
        if (k.def != null) {
            FxStack s = t.picture(true);
            if (s.size() >= FxCost.HARD_CARD_CAP) throw new ActionError("There are already " + s.size() + " effects on " + t.words() + ", which is as many as it can have. Take one off first.");
            c = new Card(t, s.size(), s.add(k.def.id), null, k.name);
        } else {
            AudioFxStack s = t.sound(true);
            c = new Card(t, s.size(), null, s.add(k.sound), k.name);
        }
        write(c, v);
        return done(c, "effect", "Added " + k.name + " to " + t.words() + (v.isEmpty() ? "" : " (" + said(v) + ")") + "." + (t.kind == FxThing.GROUP ? GROUP_NOTE : ""));
    }

    private static final String GROUP_NOTE = " A group's effects are heard in the exported video, not while editing.";

    @NonNull
    private static ActionResult change(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        FxThing t = FxThing.find(ctx, a.str("item"), FxThing.ALL, true);
        Card c = card(t, a.str("effect"));
        List<Knob> knobs = knobs(c);
        Map<Knob, float[]> v = numbers(a.str("numbers"), knobs, c.name);
        Long at = a.whole("at");
        boolean clear = Boolean.TRUE.equals(a.bool("clearKeys"));
        if (at != null && v.isEmpty()) throw new ActionError("Which settings should be keyed at that moment? Give numbers too. " + ranges(c.name, knobs));
        if (at != null && at < 0) throw new ActionError("That moment is before the start.");
        if (c.fx == null && c.snd == null && (!v.isEmpty() || clear || a.has("place"))) throw new ActionError("The " + c.name + " can only be switched on and off, or taken off.");
        if ((a.has("strength") || a.has("blend")) && c.fx == null) {
            throw new ActionError("Strength and blend are for picture effects. " + (c.snd == null ? "" : ranges(c.name, knobs)));
        }
        if ((a.has("strength") || a.has("blend")) && c.fx.def() != null && !c.fx.def().foldsColor()) {
            throw new ActionError(c.name + " moves the picture rather than colouring it, so it has no strength or blend. " + ranges(c.name, knobs));
        }
        if (at == null && !clear) {
            for (Knob k : v.keySet()) {
                if (keyed(c, k)) throw new ActionError("The " + k.label.toLowerCase(Locale.ROOT) + " of " + c.name + " moves with keys. Say at which moment to change it (at), or take its keys away (clearKeys).");
            }
        }
        List<String> did = new ArrayList<>();
        if (clear && clearKeys(c)) did.add("no keys any more");
        if (at != null) {
            key(c, v, at);
            did.add(said(v) + " at " + moment(at));
        } else if (!v.isEmpty() && differs(c, v)) {
            write(c, v);
            did.add(said(v));
        }
        if (a.has("on") && a.bool("on") != c.on()) {
            c.on(a.bool("on"));
            did.add(a.bool("on") ? "on again" : "skipped, and still there");
        }
        if (a.has("strength") && c.fx.opacity != a.num("strength").floatValue()) {
            c.fx.opacity = a.num("strength").floatValue();
            did.add("strength " + Math.round(c.fx.opacity * 100) + "%");
        }
        String blend = a.choice("blend", LooksActions.MODES);
        if (blend != null && !blend.equals(c.fx.blendMode)) {
            c.fx.blendMode = blend;
            did.add("blend " + blend.replace('_', ' ').toLowerCase(Locale.ROOT));
        }
        if (a.has("place")) {
            int n = c.fx != null ? t.picture(true).size() : t.sound(true).size(), to = (int) Math.min(n, a.whole("place")) - 1;
            if (to != c.index) {
                if (c.fx != null) t.picture(true).move(c.index, to);
                else t.sound(true).move(c.index, to);
                did.add("now number " + (to + 1) + " of " + n);
            }
        }
        if (did.isEmpty()) return ActionResult.unchanged(a.raw().size() <= 2 ? "Say what to change about " + c.name + ". " + ranges(c.name, knobs) : c.name + " on " + t.words() + " is like that already.");
        return done(c, "change", upper(c.name) + " on " + t.words() + ": " + join(did) + "." + (at != null && lonely(c, v) ? " It moves once a second moment is keyed." : ""));
    }

    @NonNull
    private static ActionResult remove(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        FxThing t = FxThing.find(ctx, a.str("item"), FxThing.ALL, true);
        if ("all".equals(plain(a.str("effect")))) {
            List<Card> all = cards(t);
            if (all.isEmpty()) return ActionResult.unchanged("There are no effects on " + t.words() + ".");
            for (Card c : all) c.delete();
            HisLog.words(all.size() == 1 ? "removed effect" : "removed effects", t.name, t.id);
            return ActionResult.changed("Took " + (all.size() == 1 ? "the effect" : "all " + all.size() + " effects") + " off " + t.words() + ".", Collections.singletonList(t.id));
        }
        Card c = card(t, a.str("effect"));
        c.delete();
        return done(c, "removed", "Took " + c.name + " off " + t.words() + ".");
    }

    /** The result, and what his Undo calls it: "Undo Joybot's echo effect on “music.mp3”". */
    @NonNull
    private static ActionResult done(@NonNull Card c, @NonNull String how, @NonNull String said) {
        String n = c.name.toLowerCase(Locale.ROOT);
        HisLog.words("removed".equals(how) ? "removed " + n : n + " " + how, c.t.name, c.t.id);
        return ActionResult.changed(said, Collections.singletonList(c.t.id));
    }

    // ── Keys ─────────────────────────────────────────────────────────────────────────────────────────────────

    private static boolean keyed(@NonNull Card c, @NonNull Knob k) {
        if (c.snd != null) return k.canKey() && c.snd.hasKeys();
        KeyframeSet s = c.t.picture(true).keys;
        return s != null && s.hasProperty(c.fx.track(k.fx));
    }

    /** Only one moment is keyed so far, so nothing moves yet. */
    private static boolean lonely(@NonNull Card c, @NonNull Map<Knob, float[]> v) {
        if (c.snd != null) return c.snd.keyTimes().size() < 2;
        KeyframeSet s = c.t.picture(true).keys;
        for (Knob k : v.keySet()) {
            KeyframeTrack tr = s == null ? null : s.get(c.fx.track(k.fx));
            if (tr != null && tr.isAnimated()) return false;
        }
        return true;
    }

    private static void key(@NonNull Card c, @NonNull Map<Knob, float[]> v, long at) throws ActionError {
        for (Knob k : v.keySet()) if (!k.canKey()) throw new ActionError("The " + k.label.toLowerCase(Locale.ROOT) + " of " + c.name + " can't move over time. Set it without a moment.");
        if (c.snd != null) {
            if (c.t.kind == FxThing.GROUP) throw new ActionError("A sound group's effects can't move over time. Put the effect on the sound itself.");
            long ms = at - c.t.soundFromMs;
            if (ms < 0) throw new ActionError(upper(c.t.words()) + " begins at " + moment(c.t.startMs) + ", after that moment.");
            Long near = c.snd.keyNear(ms);   // the same key the drawer would show there
            if (near == null) c.snd.addKey(ms);
            else ms = near;
            for (Map.Entry<Knob, float[]> e : v.entrySet()) {
                pointOn(c, e.getKey());
                c.snd.setAt(e.getKey().snd.name, e.getValue()[0], ms);
            }
            return;
        }
        FxStack s = c.t.picture(true);
        if (s.keys == null) s.keys = new KeyframeSet();
        for (Map.Entry<Knob, float[]> e : v.entrySet()) {
            for (int i = 0; i < e.getValue().length; i++) s.keys.getOrCreate(c.fx.track(e.getKey().fx, i)).put(at, e.getValue()[i], Easing.EASE_IN_OUT);
        }
    }

    private static boolean clearKeys(@NonNull Card c) {
        if (c.snd != null) {
            List<Long> all = c.snd.keyTimes();
            for (long ms : all) c.snd.removeKey(ms);
            return !all.isEmpty();
        }
        FxStack s = c.t.picture(true);
        boolean any = false;
        if (s.keys == null || c.fx.def() == null) return false;
        for (FxParam p : c.fx.def().params) for (int i = 0; i < p.kind.components && p.keyable; i++) any |= s.keys.removeProperty(c.fx.track(p, i));
        return any;
    }

    private static boolean differs(@NonNull Card c, @NonNull Map<Knob, float[]> v) {
        for (Map.Entry<Knob, float[]> e : v.entrySet()) {
            Knob k = e.getKey();
            float[] was = c.fx != null ? c.fx.get(k.fx) : new float[]{c.snd.get(k.snd.name)};
            if (!Arrays.equals(was, e.getValue())) return true;
        }
        return false;
    }

    // ── Words ────────────────────────────────────────────────────────────────────────────────────────────────

    /** "0:04", or "0:04.5" when it isn't a whole second. */
    @NonNull
    static String moment(long ms) {
        return StudioCtx.clock(ms) + (ms % 1000 >= 100 ? "." + ms % 1000 / 100 : "");
    }

    @NonNull
    private static String num(double d) {
        String s = String.format(Locale.US, "%.3f", d);
        s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s.equals("-0") ? "0" : s;
    }

    @NonNull
    private static String upper(@NonNull String s) { return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1); }

    @NonNull
    private static String plain(@Nullable String s) { return FxThing.norm(s == null ? null : s.replace('_', ' ')); }

    @NonNull
    private static String squeezed(@NonNull String s) { return plain(s).replaceAll("[^a-z0-9]", ""); }

    @NonNull
    private static String join(@NonNull List<String> l) { return join(l, ", "); }

    @NonNull
    private static String join(@NonNull List<String> l, @NonNull String by) {
        StringBuilder b = new StringBuilder();   // String.join is API 26; minSdk is 24
        for (String s : l) b.append(b.length() > 0 ? by : "").append(s);
        return b.toString();
    }
}
