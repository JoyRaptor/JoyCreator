package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.his.HisLog;
import com.fadcam.ui.faditor.audio.PipsAlong;
import com.fadcam.ui.faditor.audio.QuietTogether;
import com.fadcam.ui.faditor.audio.bus.AudioGroup;
import com.fadcam.ui.faditor.audio.bus.AudioGroups;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ItemOps;
import com.fadcam.ui.faditor.model.ItemOpsBind;
import com.fadcam.ui.faditor.model.SoundCutRipple;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.tools.sound.CleanUpTarget;
import com.fadcam.ui.faditor.tools.sound.SoundEffectCatalog;
import com.fadcam.ui.faditor.tools.sound.SoundEffectsTab;
import com.fadcam.ui.faditor.waveform.BeatDetector;
import com.fadcam.ui.faditor.waveform.LineUp;
import com.fadcam.ui.faditor.waveform.TrackAligner;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Studio's sound tools beyond level and pan (R-ST2): clean-ups on a sound or a film clip, the quiet parts of a
 * sound, groups, a cross-fade that is heard, markers on the beats, and two recordings lined up by what both heard.
 * Everything that listens goes through {@link SoundEars}.
 */
final class SoundToolActions {
    private SoundToolActions() { }

    private static final String FAMILY = "audio";
    private static final String SOUND = "Which sound: its id or its name";
    /** Kind the person asks for, and the Effects tab's own entry for it. */
    private static final String[][] CLEAN = {{"everything", "voice_all"}, {"noise", "voice_noise"}, {"wind", "voice_wind"}, {"echo", "voice_echo"},
            {"hum", "voice_room"}, {"mic", "voice_mic"}, {"loudness", "normalize"}};
    private static final long MARK_NEAR_MS = 40;
    private static final int MOST_MARKS = 300;
    private static final long ALIGN_WITHIN_MS = 10_000;

    static void register(@NonNull ActionRegistry<StudioCtx> r) {
        List<String> kinds = new ArrayList<>();
        for (String[] c : CLEAN) kinds.add(c[0]);
        r.add(ActionSpec.of("fix_audio", "Clean up a sound")
                .help("Clean the sound of a film clip, a floating video or a sound clip: everything (background noise, room echo, hum, good"
                        + " microphone, even loudness; the default), or one of them. Takes a while on a long recording. The original stays:"
                        + " change_effect with \"clean-up\" skips it, remove_effect takes it off. Use for \"fix my audio\", \"it's too noisy\".")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › tap a clip or a sound › Effects › Clean up")
                .id("audioClipId", "any", true, "The film clip, floating video or sound: its id or its name")
                .choice("what", false, "What to clean", kinds)
                .build(), SoundToolActions::clean);

        r.add(ActionSpec.of("set_sound_group", "Group sounds")
                .help("Sound groups: one volume and one mute for several lanes. Give sound to put its lane in a group (made when there is none"
                        + " of that name), group=\"none\" to take it out. Without sound, change the group itself: volume, muted, rename, remove.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › tap a sound › Level › Group")
                .id("sound", "audio", false, "A sound (its whole lane goes along), or \"film\" for the sound of the film clips")
                .text("group", true, "The group's name, or \"none\"")
                .number("volume", false, "0 silent, 1 as set, 2 twice as loud", 0.0, 2.0)
                .flag("muted", false, "true silences the whole group")
                .text("rename", false, "A new name for the group")
                .flag("remove", false, "true removes the group; its sounds stay")
                .build(), SoundToolActions::group);

        r.add(ActionSpec.of("crossfade_sounds", "Fade one sound into the next")
                .help("The first sound fades out while the second fades in. When they don't overlap yet, it uses recording that was trimmed off"
                        + " the end of the first and the start of the second; neither moves. Use for \"blend the two songs\".")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › tap a sound › Level › Fade out, and Fade in on the next")
                .id("first", "audio", true, SOUND).id("second", "audio", true, SOUND)
                .number("lengthMs", false, "How long, in milliseconds. Default 1000", 100.0, 20000.0)
                .build(), SoundToolActions::crossfade);

        r.add(ActionSpec.of("mark_beats", "Mark the beats")
                .help("Listens to a song and puts timeline markers on its beats, to cut or place things on. every=4 marks each fourth beat."
                        + " Says how fast the song is.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › tap a sound › Beats")
                .id("sound", "audio", true, SOUND)
                .number("every", false, "Mark every so many beats. Default 1", 1.0, 64.0)
                .number("sensitivity", false, "1 is balanced; lower finds more beats, higher fewer", 0.3, 3.0)
                .build(), SoundToolActions::beats);

        r.add(ActionSpec.of("align_sounds", "Line up two recordings")
                .help("Two recordings of the same moment (a phone and a microphone, a clap both heard): moves one so they match. They"
                        + " must have begun within 10 seconds of each other.")
                .wing("STUDIO", FAMILY).effect(Effect.EDIT).where("Studio › tap a sound › Align")
                .id("stays", "audio", true, "The sound that stays where it is").id("moves", "audio", true, "The sound that moves")
                .build(), SoundToolActions::align);
    }

    // ── Clean up ─────────────────────────────────────────────────────────────────────────────────────────────

    @NonNull
    private static ActionResult clean(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        FxThing t = FxThing.find(ctx, a.str("audioClipId"), FxThing.HEARD, true);
        CleanUpTarget c = t.params() == null ? null : CleanUpTarget.of(t.params());
        if (c == null) throw new ActionError(upper(t.words()) + " has no sound of its own to clean.");
        if (c.bakeEndMs() <= c.bakeStartMs()) throw new ActionError("There is no sound left in " + t.words() + " to clean.");
        String what = a.has("what") ? a.str("what").toLowerCase(Locale.ROOT) : CLEAN[0][0], key = CLEAN[0][1];
        for (String[] x : CLEAN) if (x[0].equals(what)) key = x[1];
        String kind = SoundEffectsTab.entryName(ctx.app, key), before = c.hasCard() ? c.kind() : null;
        HisLog.words(("everything".equals(what) ? "sound" : what) + " clean-up", t.name, t.id);
        if (kind.equals(before) && c.outgrown() == null) {
            if (c.isOn()) return ActionResult.unchanged(upper(t.words()) + " has that clean-up already (" + kind + ").");
            c.setOn(true);
            return ActionResult.changed("The clean-up of " + t.words() + " is on again (" + kind + ").", one(t));
        }
        SoundEars.Clean made = ctx.ears.clean(ctx.projectDir(), c.original(), c.bakeStartMs(), c.bakeEndMs(), SoundEffectCatalog.byKey(key).ref);
        c.apply(made.file, kind);
        return ActionResult.changed("Cleaned the sound of " + t.words() + " (" + kind + ")"
                + (before != null && !before.equals(kind) ? ", in place of " + before : "") + "."
                + ("everything".equals(what) && !made.levelled ? " Its loudness couldn't be measured, so that is as it was." : ""), one(t));
    }

    // ── The quiet parts of a sound (remove_silence, asked for a sound) ───────────────────────────────────────

    /** As the Silence tool on a sound: other recordings that talk across a gap, picture-in-pictures too, are heard and cut with it. */
    @NonNull
    static ActionResult cutQuiet(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        FxThing t = FxThing.find(ctx, a.has("clipId") ? a.str("clipId") : String.valueOf(a.str("audioClipId")), FxThing.SOUND, true);
        AudioClip clip = (AudioClip) t.o;
        Timeline tl = ctx.project.getTimeline();
        float sens = a.has("sensitivity") && a.num("sensitivity") != null ? (float) Math.max(0, Math.min(1, a.num("sensitivity"))) : 0.5f;
        List<long[]> keep = ctx.ears.notQuiet(clip.getSourceUri(), clip.getInPointMs(), clip.getOutPointMs(), sens);
        Map<AudioClip, List<long[]>> others = new LinkedHashMap<>();
        PipsAlong pips = PipsAlong.heard(tl, false);
        if (!"gap".equals(tl.getRippleMode())) {
            for (AudioClip o : QuietTogether.across(clip, keep, pips.among(tl.getAudioClips()))) {
                List<long[]> k;
                try {
                    k = ctx.ears.notQuiet(o.getSourceUri(), o.getInPointMs(), o.getOutPointMs(), sens);
                } catch (ActionError unread) {   // it can't be read: taken as heard all through, as the Silence tool does
                    k = Collections.singletonList(new long[]{o.getInPointMs(), o.getOutPointMs()});
                }
                others.put(o, k);
            }
        }
        QuietTogether.Plan plan = QuietTogether.plan(clip, keep, others);
        List<AudioClip> pieces = plan.cuts.get(clip);
        String left = plan.kept > 0 ? " " + plan.kept + " stayed, because something else is heard there." : "";
        if (pieces == null) return ActionResult.unchanged("There are no quiet stretches to cut in " + t.words() + "." + left);
        for (AudioClip x : plan.cuts.keySet()) {
            String locked = ItemLocks.lockedName(tl, pips.idOf(x));
            if (locked != null) throw new ActionError(ItemLocks.sentence(locked));
        }
        PipsAlong.Swap pictures = pips.cut(tl, plan.cuts.keySet(), plan.spans);
        List<AudioClip> inPlace = new ArrayList<>();
        List<String> touched = new ArrayList<>();
        for (Map.Entry<AudioClip, List<AudioClip>> e : plan.cuts.entrySet()) {
            if (pips.has(e.getKey())) continue;
            int at = tl.getAudioClips().indexOf(e.getKey());
            tl.removeAudioClip(e.getKey());
            tl.insertAudioClips(at, e.getValue());
            inPlace.addAll(e.getValue());
            for (AudioClip piece : e.getValue()) {
                tl.carryLinks(e.getKey().getId(), piece.getId());
                touched.add(piece.getId());
            }
        }
        pictures.in(tl);
        for (Clip made : pictures.made) touched.add(made.getId());
        com.fadcam.ui.faditor.model.RippleAnswer.Outcome after = SoundCutRipple.close(tl, clip, pieces, inPlace, pictures.made);
        boolean moved = after.moved && after.layersThatDiffer() > 0;
        return ActionResult.changed(String.format(Locale.US, "Cut %d quiet stretch%s (%.1f s) from %s.", plan.gaps, plan.gaps == 1 ? "" : "es", plan.savedMs / 1000.0, t.words())
                + (plan.cuts.size() > 1 ? " " + (plan.cuts.size() - 1) + " other recording(s) of the same talk were cut with it, so they stay in step." : "")
                + (moved ? " What comes after moved along." : "") + left, touched);
    }

    // ── Groups ───────────────────────────────────────────────────────────────────────────────────────────────

    @NonNull
    private static ActionResult group(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        AudioGroups gs = ctx.project.getTimeline().getAudioGroups();
        String name = a.str("group").trim();
        boolean none = "none".equalsIgnoreCase(name), film = "film".equalsIgnoreCase(a.str("sound") == null ? "" : a.str("sound").trim());
        AudioGroup g = null;
        for (AudioGroup x : gs.groups()) if (x.id.equals(name) || FxThing.norm(x.getName()).equals(FxThing.norm(name))) g = x;
        List<String> did = new ArrayList<>(), touched = new ArrayList<>();
        String noun = "sound group change";
        if (a.has("sound")) {
            FxThing t = film ? null : FxThing.find(ctx, a.str("sound"), FxThing.SOUND, true);
            String src = film ? AudioGroups.FILM : AudioGroups.laneSource(((AudioClip) t.o).getLayerId());
            String who = film ? "the film's sound" : t.words() + " and what else is on its lane";
            if (t != null) touched.add(t.id);
            AudioGroup was = gs.groupOf(src);
            if (none) {
                if (was == null) return ActionResult.unchanged(upper(who) + " isn't in a group.");
                gs.route(src, null);
                HisLog.words(noun, was.getName(), was.id);
                return ActionResult.changed("Took " + who + " out of the group “" + was.getName() + "”.", touched);
            }
            if (g == null) {
                if (Boolean.TRUE.equals(a.bool("remove"))) throw new ActionError(noGroup(gs, name));
                g = gs.add(name);
                noun = "sound group";
                did.add("made");
            }
            if (was != g) {
                gs.route(src, g.id);
                did.add(who + " is in it");
            }
        }
        if (g == null) throw new ActionError(noGroup(gs, name));
        String called = g.getName();
        if (Boolean.TRUE.equals(a.bool("remove"))) {
            gs.remove(g.id);
            HisLog.words("sound group delete", called, g.id);
            return ActionResult.changed("Removed the group “" + called + "”. Its sounds are still here, at their own volume.", touched);
        }
        if (a.has("volume") && g.getVolume() != a.num("volume").floatValue()) {
            g.setVolume(a.num("volume").floatValue());
            did.add("volume " + Math.round(g.getVolume() * 100) + "%");
        }
        if (a.has("muted") && g.isMuted() != a.bool("muted")) {
            g.setMuted(a.bool("muted"));
            did.add(g.isMuted() ? "muted" : "heard again");
        }
        if (a.has("rename") && !a.str("rename").trim().equals(called)) {
            g.setName(a.str("rename").trim());
            did.add("now called “" + g.getName() + "”");
        }
        if (did.isEmpty()) return ActionResult.unchanged("The group “" + called + "” is like that already.");
        HisLog.words(noun, called, g.id);
        return ActionResult.changed("The group “" + called + "”: " + join(did) + ".", touched);
    }

    @NonNull
    private static String noGroup(@NonNull AudioGroups gs, @NonNull String name) {
        List<String> l = new ArrayList<>();
        for (AudioGroup g : gs.groups()) l.add("“" + g.getName() + "”");
        return l.isEmpty() ? "There are no sound groups yet. Give a sound to start one." : "There is no group called \"" + name + "\". There are: " + join(l) + ".";
    }

    // ── Cross-fade ───────────────────────────────────────────────────────────────────────────────────────────

    /**
     * Fades both sounds over the time they share. The Studio's cross-fade pill is not heard anywhere yet, so this is
     * written as the two fades, which are.
     */
    @NonNull
    private static ActionResult crossfade(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        FxThing f = FxThing.find(ctx, a.str("first"), FxThing.SOUND, true), s = FxThing.find(ctx, a.str("second"), FxThing.SOUND, true);
        if (f.o == s.o) throw new ActionError("A cross-fade needs two sounds.");
        if (f.startMs > s.startMs) {
            FxThing x = f;
            f = s;
            s = x;
        }
        AudioClip one = (AudioClip) f.o, two = (AudioClip) s.o;
        Timeline tl = ctx.project.getTimeline();
        long want = a.has("lengthMs") ? a.whole("lengthMs") : 1000;
        long shared = one.getEndOnTimelineMs() - two.getOffsetMs();
        if (shared >= two.getTrimmedDurationMs()) throw new ActionError(upper(s.words()) + " plays inside " + f.words() + ", so there is no place where one goes over into the other.");
        // Recording that was trimmed off the first's end, then off the second's start: neither sound moves.
        if (shared < want) {
            ItemOpsBind.SoundState was = ItemOpsBind.state(one);
            ItemOpsBind.trim(one, was, ItemOps.trimRightTo(was.window, two.getOffsetMs() + want, Long.MAX_VALUE, 1));
            shared = one.getEndOnTimelineMs() - two.getOffsetMs();
        }
        if (shared < want) {
            ItemOpsBind.SoundState was = ItemOpsBind.state(two);
            ItemOpsBind.trim(two, was, ItemOps.trimLeftTo(was.window, one.getEndOnTimelineMs() - want, 0, 1));
            shared = one.getEndOnTimelineMs() - two.getOffsetMs();
        }
        if (shared < 100) {
            throw new ActionError("They don't play at the same time, and there is no more recording left to let them overlap. Move "
                    + s.words() + " so it begins before " + moment(one.getEndOnTimelineMs()) + ", then cross-fade.");
        }
        long most = Math.min(one.getTrimmedDurationMs(), two.getTrimmedDurationMs()) / 2;
        if (shared > most) throw new ActionError("They share " + seconds(shared) + ", more than half of the shorter one. Trim one of them first.");
        one.setFadeOutMs(shared);
        two.setFadeInMs(shared);
        int lanes = tl.enforceNoOverlapAudioLanes();
        HisLog.words("cross-fade", "", one.getId());
        return ActionResult.changed("Cross-faded " + f.words() + " into " + s.words() + " over " + seconds(shared) + ", from " + moment(two.getOffsetMs()) + "."
                + (shared > want + 50 ? " That is as long as they overlap." : shared < want - 50 ? " There was no more recording for a longer one." : "")
                + (lanes > 0 ? " They are on two lanes now, since both are heard at once." : ""), Arrays.asList(one.getId(), two.getId()));
    }

    // ── Beats ────────────────────────────────────────────────────────────────────────────────────────────────

    @NonNull
    private static ActionResult beats(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        FxThing t = FxThing.find(ctx, a.str("sound"), FxThing.SOUND, false);
        AudioClip c = (AudioClip) t.o;
        int every = a.has("every") ? (int) (long) a.whole("every") : 1;
        int[] env = ctx.ears.levels(c.getSourceUri(), c.getInPointMs(), c.getOutPointMs());
        BeatDetector.Result r = BeatDetector.detect(env, SoundEars.STEPS_PER_SEC, a.has("sensitivity") ? a.num("sensitivity").floatValue() : 1f);
        List<Long> at = new ArrayList<>();
        for (int i = 0; i < r.beatsMs.length; i += every) {
            long ms = c.sourceToTimelineMs(c.getInPointMs() + r.beatsMs[i]);
            if (ms >= c.getOffsetMs() && ms <= c.getEndOnTimelineMs()) at.add(ms);
        }
        if (at.isEmpty()) return ActionResult.unchanged("I couldn't hear a beat in " + t.words() + ". A lower sensitivity finds softer ones.");
        if (at.size() > MOST_MARKS) {
            throw new ActionError("That would be " + at.size() + " markers, too many to work with. Mark every " + every * (at.size() / MOST_MARKS + 1) + " beats or more (every).");
        }
        int before = ctx.project.getBookmarksMs().size();
        for (long ms : at) ctx.project.addBookmark(ms, MARK_NEAR_MS);
        int n = ctx.project.getBookmarksMs().size() - before;
        String fast = r.bpm > 0 ? " It goes at about " + Math.round(r.bpm) + " beats a minute." : "";
        if (n == 0) return ActionResult.unchanged("Those beats of " + t.words() + " have markers already." + fast);
        return ActionResult.changed("Put " + n + " marker" + (n == 1 ? "" : "s") + " on the beats of " + t.words() + ", the first at " + moment(at.get(0)) + "." + fast, Collections.<String>emptyList());
    }

    // ── Line up ──────────────────────────────────────────────────────────────────────────────────────────────

    @NonNull
    private static ActionResult align(@NonNull StudioCtx ctx, @NonNull Args a) throws ActionError {
        FxThing s = FxThing.find(ctx, a.str("stays"), FxThing.SOUND, false), m = FxThing.find(ctx, a.str("moves"), FxThing.SOUND, true);
        if (s.o == m.o) throw new ActionError("Lining up needs two sounds.");
        AudioClip stays = (AudioClip) s.o, moves = (AudioClip) m.o;
        if (stays.getSpeed() != moves.getSpeed()) throw new ActionError("They play at different speeds, so they can't be matched. Give them the same speed first.");
        int[] one = ctx.ears.levels(stays.getSourceUri(), stays.getInPointMs(), stays.getOutPointMs());
        int[] two = ctx.ears.levels(moves.getSourceUri(), moves.getInPointMs(), moves.getOutPointMs());
        TrackAligner.Result r = TrackAligner.align(one, two, SoundEars.STEPS_PER_SEC, ALIGN_WITHIN_MS);
        if (!r.isUsable()) throw new ActionError("I couldn't find the same moment in both, so nothing moved. A clap that both can hear helps.");
        // r.offsetMs: how much later the shared moment comes in the second, each counted from its own beginning.
        long to = LineUp.startFor(stays, stays.getInPointMs(), moves, moves.getInPointMs(), r.offsetMs);
        if (to < 0) {
            throw new ActionError("To match, " + m.words() + " would begin " + seconds(-to) + " before the film does. Move " + s.words() + " later by that much first, or trim the start of " + m.words() + ".");
        }
        long by = to - moves.getOffsetMs();
        if (by == 0) return ActionResult.unchanged("They line up already.");
        moves.setOffsetMs(to);
        int lanes = ctx.project.getTimeline().enforceNoOverlapAudioLanes();
        HisLog.words("lining up", m.name, m.id);
        return ActionResult.changed("Lined up " + m.words() + " with " + s.words() + ": it begins " + seconds(Math.abs(by)) + (by < 0 ? " earlier" : " later") + " now."
                + (lanes > 0 ? " It is on its own lane, since both are heard at once." : ""), Arrays.asList(m.id, s.id));
    }

    // ── Words ────────────────────────────────────────────────────────────────────────────────────────────────

    @NonNull
    private static List<String> one(@NonNull FxThing t) { return Collections.singletonList(t.id); }

    @NonNull
    private static String moment(long ms) { return EffectActions.moment(ms); }

    @NonNull
    private static String seconds(long ms) {
        return ms < 1000 ? String.format(Locale.US, "%.2f s", ms / 1000.0) : String.format(Locale.US, "%.1f s", ms / 1000.0);
    }

    @NonNull
    private static String upper(@NonNull String s) { return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1); }

    @NonNull
    private static String join(@NonNull List<String> l) {
        StringBuilder b = new StringBuilder();   // String.join is API 26; minSdk is 24
        for (String s : l) b.append(b.length() > 0 ? ", " : "").append(s);
        return b.toString();
    }
}
