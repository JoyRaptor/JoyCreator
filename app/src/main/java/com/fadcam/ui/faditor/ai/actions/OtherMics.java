package com.fadcam.ui.faditor.ai.actions;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.EditScript;
import com.fadcam.ui.faditor.audio.PipsAlong;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.FilmGapCut;
import com.fadcam.ui.faditor.model.SpeedSpan;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sound.Seams;
import com.fadcam.ui.faditor.sound.StretchCut;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The other microphones of a talk when Joybot takes words out of the film (STU-botlanes). Each that plays across a cut loses the same
 * stretches, or it is late from there on; music plays on whole. Which is which the hand's own judge says ({@link StretchCut#together}:
 * words on it, or a share of quiet), and that takes listening, so it is done here, before the edit; the cutting is the edit's own.
 *
 * <p>One that is locked, or can't be heard, stops the cut until the person has said what is to become of it: {@link #LEAVE}.</p>
 */
public final class OtherMics {
    /** The tools' argument: ids of sounds the person said to leave as they are. */
    public static final String LEAVE = "leaveAsIs";
    private static final int GOES = 3;
    private static final float SENSITIVITY = 0.5f;   // as the hand's cut listens

    public interface Load { @Nullable FaditorProject now(); }

    /** The project as it was heard: what is cut must be this one. */
    @Nullable public final FaditorProject project;
    /** Why nothing may be cut yet, in words; null when it may. */
    @Nullable public final String stop;
    /** What goes along, by id. */
    @NonNull public final Set<String> along = new LinkedHashSet<>();
    /** The names of those, and what is said of the sounds that were never to be cut. */
    private final Map<String, String> names = new HashMap<>();
    private String rest = "";

    private OtherMics(@Nullable FaditorProject project, @Nullable String stop) {
        this.project = project;
        this.stop = stop;
    }

    /** Takes as long as listening takes: never on the main thread. A project that changed meanwhile is looked at again, and only what is new in it is heard. */
    @NonNull
    public static OtherMics of(@NonNull Context app, @NonNull Load load, @NonNull EditScript script, @NonNull JSONObject args) {
        SoundEars ears = new SoundEars(app);
        for (int go = 1; ; go++) {
            FaditorProject p = load.now();
            if (p == null) return new OtherMics(null, "project not found");
            OtherMics m = look(p, script, left(args), ears);
            if (!ears.takeHeardNew()) return m;
            if (go == GOES) return new OtherMics(p, "The project kept changing while its sounds were listened to, so nothing was cut. Try again.");
        }
    }

    @NonNull
    private static Set<String> left(@NonNull JSONObject args) {
        Set<String> out = new LinkedHashSet<>();
        Object v = args.opt(LEAVE);
        if (v instanceof JSONArray) for (int i = 0; i < ((JSONArray) v).length(); i++) out.add(((JSONArray) v).optString(i));
        else if (v instanceof String) out.add((String) v);
        return out;
    }

    /**
     * For a caller that can't wait for listening: null when nothing else is heard across the cuts, else why they may not be made.
     *
     * @param leave ids of sounds that may be left as they are
     */
    @Nullable
    public static String unheard(@NonNull Timeline tl, @NonNull EditScript script, @NonNull java.util.Collection<String> leave) {
        List<long[]> spans = spans(tl, script);
        if (spans.isEmpty() || "gap".equals(tl.getRippleMode())) return null;
        PipsAlong pips = PipsAlong.heard(tl, false);
        AudioClip film = FilmGapCut.standIn(tl, 0);
        film.setLayerId("film:");
        Set<String> ids = new LinkedHashSet<>();
        for (AudioClip a : StretchCut.across(pips.among(tl.getAudioClips()), film, spans)) if (!a.isFreeOfFilm() && !leave.contains(pips.idOf(a))) ids.add(pips.idOf(a));
        return ids.isEmpty() ? null : "other sounds play across the cut and can't be listened to here, so a second microphone would be out of step from there on: "
                + String.join(",", ids) + ". Cut in Joybot's chat, or pass leave_as_is with these ids";
    }

    /** The stretches the script takes out, on the timeline as it is, each with the clip it is of. Of a clip the script itself makes the place isn't known: then all of it. */
    @NonNull
    private static List<long[]> spans(@NonNull Timeline tl, @NonNull EditScript script) {
        List<long[]> out = new ArrayList<>();
        for (EditScript.EditOp op : script.getOperations()) {
            if (op.type != EditScript.OpType.REMOVE_SPAN || !op.params.has("startMs") || !op.params.has("endMs") || !op.params.has("clipId")) continue;
            String id = op.params.get("clipId").getAsString();
            long from = op.params.get("startMs").getAsLong(), to = op.params.get("endMs").getAsLong();
            long[] at = {0, Long.MAX_VALUE / 4};
            android.net.Uri file = null;
            boolean found = false;
            for (Clip c : tl.getClips()) if (c.getId().equals(id)) file = c.getSourceUri();
            for (int i = 0; i < tl.getClipCount() && file != null; i++) {
                Clip c = tl.getClip(i);
                // An earlier cut may have put the stretch in another piece of the same recording.
                if (!file.equals(c.getSourceUri()) || from < c.getInPointMs() || to > c.getOutPointMs() || found && !c.getId().equals(id)) continue;
                long start = tl.getClipStartMs(i);
                at = new long[]{start + SpeedSpan.editorRound(c.getSpeedMultiplier(), from - c.getInPointMs()),
                        start + SpeedSpan.editorRound(c.getSpeedMultiplier(), to - c.getInPointMs())};
                found = true;
                if (c.getId().equals(id)) break;
            }
            if (at[1] > at[0]) out.add(at);
        }
        out.sort((a, b) -> Long.compare(a[0], b[0]));
        return out;
    }

    @NonNull
    private static OtherMics look(@NonNull FaditorProject p, @NonNull EditScript script, @NonNull Set<String> leave, @NonNull SoundEars ears) {
        Timeline tl = p.getTimeline();
        List<long[]> spans = spans(tl, script);
        if (spans.isEmpty() || "gap".equals(tl.getRippleMode())) return new OtherMics(p, null);   // nothing closes up
        PipsAlong pips = PipsAlong.heard(tl, false);                                                 // one filmed with the film goes with its clip
        List<AudioClip> all = new ArrayList<>();
        // A sound whose stitch to the film is open keeps its own time.
        for (AudioClip a : pips.among(tl.getAudioClips())) if (!a.isFreeOfFilm()) all.add(a);
        AudioClip film = FilmGapCut.standIn(tl, 0);
        film.setLayerId("film:");                                                                    // never a sound's lane
        Map<AudioClip, List<long[]>> quiet = new HashMap<>();
        Set<AudioClip> silent = new LinkedHashSet<>(), unheard = new LinkedHashSet<>(), across = new LinkedHashSet<>();
        for (AudioClip a : StretchCut.across(all, film, spans)) {
            if (leave.contains(pips.idOf(a))) { across.add(a); continue; }
            try {
                if (pips.has(a) && ears.silent(a.getSourceUri())) { silent.add(a); continue; }
                if (!a.hasTranscript()) {
                    for (AudioClip w : Seams.whole(all, a)) quiet.put(w, ears.notQuiet(w.getSourceUri(), w.getInPointMs(), w.getOutPointMs(), SENSITIVITY));
                }
            } catch (ActionError e) {
                unheard.add(a);
            }
            across.add(a);
        }
        List<AudioClip> mics = new ArrayList<>(StretchCut.together(all, film, spans, quiet));
        mics.removeAll(silent);
        Map<String, String> names = new HashMap<>();
        for (FxThing t : FxThing.all(tl, FxThing.SOUND | FxThing.OVERLAY)) names.put(t.id, t.words());
        for (AudioClip a : across) {
            String id = pips.idOf(a), why = leave.contains(id) ? null : unheard.contains(a) ? "couldn't be listened to (its file may be missing or still loading)"
                    : mics.contains(a) && ItemLocks.lockedName(tl, id) != null ? "is locked" : null;
            if (why == null) continue;
            boolean locked = why.equals("is locked");
            return new OtherMics(p, upper(names.get(id)) + " plays across the cut and " + why + ", so nothing was cut: left whole, a second microphone is out of step with the"
                    + " picture from the cut on.\nAsk the person, and stop there: " + (locked ? "unlock it (set_layer_flags locked=false), or " : "")
                    + "leave that one as it is and cut the rest? If they say leave it, make the same call again with \"" + LEAVE + "\":[\"" + id + "\"].");
        }
        OtherMics m = new OtherMics(p, null);
        m.names.putAll(names);
        Set<String> music = new LinkedHashSet<>(), left = new LinkedHashSet<>();
        for (AudioClip a : across) {
            String id = pips.idOf(a);
            if (leave.contains(id)) left.add(names.get(id));
            else if (mics.contains(a)) m.along.add(id);
            else music.add(names.get(id));
        }
        if (!music.isEmpty()) m.rest += " Left whole, as music or room sound: " + String.join(", ", music) + ".";
        if (!left.isEmpty()) m.rest += " Left as " + (left.size() == 1 ? "it is, so it is" : "they are, so they are") + " out of step with the film from the first cut on: " + String.join(", ", left) + ".";
        return m;
    }

    /**
     * For his answer, once the edit is made: what really was cut along, what could not be, what was left as music, left as it is.
     * Begins with a space, or is empty.
     */
    @NonNull
    public String said(@NonNull Timeline after) {
        Set<String> cut = new LinkedHashSet<>(), whole = new LinkedHashSet<>();
        for (String id : along) (after.wentAlong().contains(id) ? cut : whole).add(names.get(id));
        return (cut.isEmpty() ? "" : " Cut at the same places, so " + (cut.size() == 1 ? "it stays" : "they stay") + " in step: " + String.join(", ", cut) + ".")
                + (whole.isEmpty() ? "" : " Could not be cut along and " + (whole.size() == 1 ? "is" : "are") + " whole, so out of step with the film from the first cut on (tell the person): "
                        + String.join(", ", whole) + ".") + rest;
    }

    @NonNull
    private static String upper(@Nullable String s) { return s == null ? "A sound" : s.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + s.substring(1); }
}
