package com.fadcam.ui.faditor.ai.actions;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.ai.joybot.his.CutAsk;
import com.fadcam.ui.faditor.audio.PipsAlong;
import com.fadcam.ui.faditor.audio.QuietTogether;
import com.fadcam.ui.faditor.audio.TalkOver;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.FilmGapCut;
import com.fadcam.ui.faditor.model.Timeline;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Ums and quiet places Joybot takes out of the film on his own judgement (STU-botlanes). A cut there is a jump for everything on the
 * timeline, so nothing falls out of step, but what another microphone has there goes too. So where somebody talks into another one the
 * place stays, and he says for whose sake. Words the person names are not asked about here.
 *
 * <p>Listening takes long: make one, and work on the project anew as long as {@link #heardNew()}. Never on the main thread.</p>
 */
public final class OthersTalk {
    private final SoundEars ears;

    /** Which of the places stay, and how to say it. */
    public static final class Answer {
        /** Why nothing may be cut yet, or null. */
        @Nullable public final String stop;
        /** The places that may go, in the recording's own time. */
        @NonNull public final List<long[]> go = new ArrayList<>();
        public int stay;
        private final Set<String> who = new LinkedHashSet<>();

        private Answer(@Nullable String stop) { this.stop = stop; }

        /** " Left 2 in, because somebody can be heard there in …", or nothing. */
        @NonNull public String said() {
            return stay == 0 ? "" : " Left " + stay + " in, because somebody can be heard there in " + String.join(" and ", who) + ".";
        }
    }

    public OthersTalk(@NonNull Context app) { ears = new SoundEars(app); }

    /** True once after something was listened to: the project may be another by now. */
    public boolean heardNew() { return ears.takeHeardNew(); }

    /** The ums ({@code places}, in the recording's time) of a film clip: each goes unless somebody talks over it. */
    @NonNull
    public Answer ums(@NonNull FaditorProject p, int index, @NonNull List<long[]> places, @NonNull JSONObject args) {
        CutAsk.forget();
        Timeline tl = p.getTimeline();
        Clip clip = tl.getClip(index);
        AudioClip film = FilmGapCut.standIn(tl, index);
        List<long[]> spans = new ArrayList<>();
        for (long[] s : places) spans.add(new long[]{film.sourceToTimelineMs(s[0]), film.sourceToTimelineMs(s[1])});
        Answer a = new Answer(null);
        boolean[] stays = new boolean[places.size()];
        PipsAlong pips = PipsAlong.heard(tl, false);
        Map<String, String> names = names(tl);
        // One microphone may lie in many pieces: heard once, from the first moment used to the last.
        Map<String, List<AudioClip>> mics = new LinkedHashMap<>();
        for (AudioClip o : others(tl, pips, args)) for (long[] s : spans) {
            if (o.getOffsetMs() < s[1] && o.getEndOnTimelineMs() > s[0]) {
                List<AudioClip> same = mics.get(o.getLayerId() + "|" + o.getSourceUri());
                if (same == null) mics.put(o.getLayerId() + "|" + o.getSourceUri(), same = new ArrayList<>());
                same.add(o);
                break;
            }
        }
        int[] filmLevels = null;
        for (List<AudioClip> mic : mics.values()) {
            AudioClip first = mic.get(0);
            String id = pips.idOf(first);
            long in = Long.MAX_VALUE, out = 0;
            boolean words = false;
            for (AudioClip o : mic) {
                in = Math.min(in, o.getInPointMs());
                out = Math.max(out, o.getOutPointMs());
                words |= o.hasTranscript();
            }
            int[] own;
            try {
                if (pips.has(first) && ears.silent(first.getSourceUri())) continue;
                if (!words) {
                    long heard = 0;
                    for (long[] k : ears.notQuiet(first.getSourceUri(), in, out, 0.5f)) heard += k[1] - k[0];
                    if (!QuietTogether.quietEnough(out - in, heard)) continue;   // music or room sound: no gaps of its own
                }
                own = ears.levels(first.getSourceUri(), in, out);
            } catch (ActionError e) {
                return unheard(p, id, names.get(id));
            }
            if (filmLevels == null) filmLevels = film(clip.getSourceUri(), clip.getInPointMs(), clip.getOutPointMs());
            int[] there = new int[(int) ((clip.getOutPointMs() - clip.getInPointMs()) * TalkOver.PER_SEC / 1000)];
            for (int i = 0; i < there.length; i++) {
                long t = film.sourceToTimelineMs(clip.getInPointMs() + i * 1000L / TalkOver.PER_SEC);
                there[i] = -1;
                for (AudioClip o : mic) {
                    if (t < o.getOffsetMs() || t >= o.getEndOnTimelineMs()) continue;
                    int k = (int) ((o.timelineToSourceMs(t) - in) * TalkOver.PER_SEC / 1000);
                    if (k >= 0 && k < own.length) there[i] = own[k];
                }
            }
            List<int[]> at = new ArrayList<>();
            for (long[] s : places) at.add(new int[]{(int) ((s[0] - clip.getInPointMs()) * TalkOver.PER_SEC / 1000), (int) Math.ceil((s[1] - clip.getInPointMs()) * TalkOver.PER_SEC / 1000.0)});
            boolean[] talks = TalkOver.at(filmLevels, there, own, at);
            for (int i = 0; i < talks.length; i++) {
                if (!talks[i]) continue;
                stays[i] = true;
                a.who.add(names.get(id));
            }
        }
        for (int i = 0; i < stays.length; i++) {
            if (stays[i]) a.stay++; else a.go.add(places.get(i));
        }
        return a;
    }

    /** The quiet places of a film clip, as Clean judges them: each goes as far as every other microphone is quiet too. */
    @NonNull
    public Answer gaps(@NonNull FaditorProject p, int index, float sensitivity, @NonNull JSONObject args) throws ActionError {
        CutAsk.forget();
        Timeline tl = p.getTimeline();
        Clip clip = tl.getClip(index);
        AudioClip film = FilmGapCut.standIn(tl, index);
        List<long[]> keep = ears.notQuiet(clip.getSourceUri(), clip.getInPointMs(), clip.getOutPointMs(), sensitivity);
        PipsAlong pips = PipsAlong.heard(tl, false);
        Map<String, String> names = names(tl);
        Map<AudioClip, List<long[]>> heard = new LinkedHashMap<>();
        for (AudioClip o : QuietTogether.across(film, keep, others(tl, pips, args))) {
            try {
                if (pips.has(o) && ears.silent(o.getSourceUri())) continue;
                heard.put(o, ears.notQuiet(o.getSourceUri(), o.getInPointMs(), o.getOutPointMs(), sensitivity));
            } catch (ActionError e) {
                return unheard(p, pips.idOf(o), names.get(pips.idOf(o)));
            }
        }
        Answer a = new Answer(null);
        List<long[]> quiet = new ArrayList<>();
        long from = clip.getInPointMs();
        for (long[] k : keep) {
            if (k[0] > from) quiet.add(new long[]{from, k[0]});
            from = Math.max(from, k[1]);
        }
        if (from < clip.getOutPointMs()) quiet.add(new long[]{from, clip.getOutPointMs()});
        if (heard.isEmpty()) {
            a.go.addAll(quiet);
            return a;
        }
        QuietTogether.Plan plan = QuietTogether.plan(film, keep, heard);
        for (long[] s : plan.spans) a.go.add(new long[]{film.timelineToSourceMs(s[0]), film.timelineToSourceMs(s[1])});
        a.stay = plan.kept;
        for (Map.Entry<AudioClip, List<long[]>> e : heard.entrySet()) {
            if (!QuietTogether.isRecording(e.getKey(), e.getValue())) continue;
            for (long[] q : quiet) for (long[] k : e.getValue()) {
                if (e.getKey().sourceToTimelineMs(k[0]) < film.sourceToTimelineMs(q[1]) && e.getKey().sourceToTimelineMs(k[1]) > film.sourceToTimelineMs(q[0])) {
                    a.who.add(names.get(pips.idOf(e.getKey())));
                }
            }
        }
        if (a.who.isEmpty()) a.who.add("another sound");   // one that begins or ends within the quiet place
        return a;
    }

    /** What else is heard; not what the person said to leave out of account. */
    @NonNull
    private static List<AudioClip> others(@NonNull Timeline tl, @NonNull PipsAlong pips, @NonNull JSONObject args) {
        Set<String> leave = OtherMics.left(args);
        List<AudioClip> out = new ArrayList<>();
        for (AudioClip o : pips.among(tl.getAudioClips())) if (!o.isMuted() && !leave.contains(pips.idOf(o))) out.add(o);
        return out;
    }

    /** A film without a sound of its own, or one that can't be read, is nothing to compare with. */
    @NonNull
    private int[] film(@NonNull Uri file, long in, long out) {
        try {
            return ears.levels(file, in, out);
        } catch (ActionError e) {
            return new int[0];
        }
    }

    @NonNull
    private static Map<String, String> names(@NonNull Timeline tl) {
        Map<String, String> names = new LinkedHashMap<>();
        for (FxThing t : FxThing.all(tl, FxThing.SOUND | FxThing.OVERLAY)) names.put(t.id, t.words());
        return names;
    }

    @NonNull
    private static Answer unheard(@NonNull FaditorProject p, @NonNull String id, @Nullable String name) {
        CutAsk.ask(p.getId(), id, name, CutAsk.Why.MAY_TALK);
        String n = name == null ? "a sound" : name;
        return new Answer(n.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + n.substring(1) + " couldn't be listened to (its file may be missing or still loading), so nothing was cut:"
                + " somebody may be talking there. Mute it if it isn't needed.\nAsk the person, and stop there: try again, or cut anyway? If they say cut anyway, make the same call again with \""
                + OtherMics.LEAVE + "\":[\"" + id + "\"].");
    }
}
