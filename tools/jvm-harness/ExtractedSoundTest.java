import android.net.Uri;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ExtractedSound;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.VolumeKeyframe;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Extract audio (12-22): the sound plays what its clip played, where the clip played it. Real Clip, Timeline, AudioClip.
 * Break test: with the old making (new AudioClip(file, length), nothing else) every placement check fails.
 */
public class ExtractedSoundTest {
    static int failed = 0;

    static void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failed++;
    }

    /** Old behaviour, for the break test: run with -Dold=true. */
    static AudioClip make(Clip c, long start, long fileMs, float level, boolean muted) {
        if (Boolean.getBoolean("old")) return new AudioClip((Uri) null, fileMs > 0 ? fileMs : c.getSourceDurationMs());
        return ExtractedSound.make(c, start, (Uri) null, fileMs, level, muted, null, "Sound");
    }

    public static void main(String[] a) {
        Timeline tl = new Timeline();
        Clip first = new Clip((Uri) null, 8_000);
        Clip second = new Clip((Uri) null, 20_000);
        second.setInPointMs(4_000);
        second.setOutPointMs(10_000);
        tl.addClip(first);
        tl.addClip(second);
        long start = tl.getClipStartMs(tl.indexOfClip(second));
        check("the second clip starts at 8 s on the timeline", start == 8_000);

        AudioClip s = make(second, start, 20_000, 0.8f, false);
        check("trimmed second clip: the sound starts with it at 8 s, got " + s.getOffsetMs(), s.getOffsetMs() == 8_000);
        check("it plays the clip's part of the file, 4-10 s, got " + s.getInPointMs() + "-" + s.getOutPointMs(),
                s.getInPointMs() == 4_000 && s.getOutPointMs() == 10_000);
        check("it ends where the clip ends, got " + s.getEndOnTimelineMs(), s.getEndOnTimelineMs() == start + second.getTrimmedDurationMs());
        check("the same source second plays at every moment",
                s.timelineToSourceMs(start + 1_500) == second.getInPointMs() + 1_500);
        check("its level is the clip's before muting, got " + s.getVolumeLevel(), Math.abs(s.getVolumeLevel() - 0.8f) < 1e-6);

        Clip fast = new Clip((Uri) null, 30_000);
        fast.setInPointMs(2_000);
        fast.setOutPointMs(22_000);
        fast.setSpeedMultiplier(2f);
        fast.setPan(-0.5f);
        fast.setChannelMode(fast.getChannelMode());
        List<VolumeKeyframe> fade = new ArrayList<>();
        fade.add(new Clip.VolumeKeyframe(0, 0f));
        fade.add(new Clip.VolumeKeyframe(1_000, 1f));
        fast.setVolumeKeyframes(fade);
        Map<Long, Float> pans = new TreeMap<>();
        pans.put(0L, -1f);
        pans.put(5_000L, 1f);
        fast.setPanKeys(pans);
        tl.addClip(fast);
        long fs = tl.getClipStartMs(tl.indexOfClip(fast));
        AudioClip f = make(fast, fs, 30_000, 1f, true);
        check("2x clip: the sound runs at 2x, got " + f.getSpeed(), f.getSpeed() == 2f);
        check("2x clip: as long on the timeline as the clip (10 s), got " + f.getTrimmedDurationMs(),
                f.getTrimmedDurationMs() == fast.getTrimmedDurationMs() && f.getTrimmedDurationMs() == 10_000);
        check("2x clip: starts with it at " + fs + ", got " + f.getOffsetMs(), f.getOffsetMs() == fs && fs == 14_000);
        check("2x clip: 3 s in, both play source second 8", f.timelineToSourceMs(fs + 3_000) == 8_000);
        check("its fade-in comes along (1 s), got " + f.getFadeInMs(), f.getFadeInMs() == 1_000);
        check("its pan and pan curve come along", f.getPan() == -0.5f && f.getPanKeys().equals(fast.getPanKeys()));
        check("a clip already silent gives a silent sound", f.isMuted());

        AudioClip music = new AudioClip((Uri) null, 60_000);
        tl.addAudioClip(music);
        tl.addAudioClip(s);
        check("added over music already there, it keeps its time (8 s) on its own lane, got " + s.getOffsetMs(),
                s.getOffsetMs() == 8_000 && !String.valueOf(s.getLayerId()).equals(String.valueOf(music.getLayerId())));

        AudioClip u = make(first, 0, 0, 1f, false);
        check("unknown file length: the clip's source length is used", u.getSourceDurationMs() == 8_000 && u.getOutPointMs() == 8_000);

        // Silences cut out of a sped-up second clip: Studio jumps the whole program over them, every lane together.
        Timeline t2 = new Timeline();
        Clip a2 = new Clip((Uri) null, 6_000);
        Clip cut = new Clip((Uri) null, 40_000);
        cut.setInPointMs(5_000);
        cut.setOutPointMs(35_000);
        cut.setSpeedMultiplier(1.5f);
        List<long[]> spans = new ArrayList<>();
        spans.add(new long[]{10_000, 13_000});
        spans.add(new long[]{20_000, 26_000});
        cut.setRemovedSpans(spans);
        t2.addClip(a2);
        t2.addClip(cut);
        com.fadcam.ui.faditor.model.CutJumps videoOnly = com.fadcam.ui.faditor.model.CutJumps.of(t2);
        AudioClip cs = make(cut, t2.getClipStartMs(t2.indexOfClip(cut)), 40_000, 1f, false);
        t2.addAudioClip(cs);
        cut.setRemovedSpans(new ArrayList<>());
        com.fadcam.ui.faditor.model.CutJumps soundOnly = com.fadcam.ui.faditor.model.CutJumps.of(t2);
        boolean same = videoOnly.count() == 2 && soundOnly.count() == 2;
        for (int i = 0; same && i < 2; i++) {
            same = Math.abs(videoOnly.startMs(i) - soundOnly.startMs(i)) <= 1 && Math.abs(videoOnly.endMs(i) - soundOnly.endMs(i)) <= 1;
        }
        check("cut-out silences: the sound's own cuts give the clip's jumps (" + videoOnly.count() + " and " + soundOnly.count() + ")", same);
        boolean inStep = true;
        for (long t = cs.getOffsetMs(); t < cs.getEndOnTimelineMs(); t += 250) {
            long clipLocal = t - cs.getOffsetMs();
            long videoSrc = cut.getInPointMs() + Math.round(clipLocal * 1.5);
            if (Math.abs(cs.timelineToSourceMs(t) - videoSrc) > 1) { inStep = false; break; }
        }
        check("cut-out silences: at every moment either side of the jumps the sound plays the clip's second", inStep);
        check("cut-out silences: the sound ends with its clip, got " + cs.getEndOnTimelineMs() + " vs "
                + (t2.getClipStartMs(1) + cut.getTrimmedDurationMs()), cs.getEndOnTimelineMs() == t2.getClipStartMs(1) + cut.getTrimmedDurationMs());

        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
