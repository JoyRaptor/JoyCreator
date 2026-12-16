import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.ItemOps;
import com.fadcam.ui.faditor.model.ItemOpsBind;
import com.fadcam.ui.faditor.model.SoundSpeed;

import java.util.ArrayList;
import java.util.List;

/**
 * STU-8p, a sound clip's own speed (owner, 12-12: "the audio clip would not sound faster and appear same length"),
 * against the real model classes: its length on the timeline, where a timeline moment reads its source, a cut and a
 * trim at speed, and the lane rule that stops slowing at the next clip.
 *
 * <p>Fails first on the model before STU-8p (no speed: the clip kept its length, the cut rule treated it as 1x).</p>
 *
 *   bash tools/jvm-harness/run-soundspeed.sh
 */
public class SoundSpeedTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name + "  " + detail); }
    }

    static AudioClip sound(String lane, long start, long in, long out, float speed) {
        AudioClip a = new AudioClip((android.net.Uri) null, 60_000);
        a.setLayerId(lane);
        a.setInPointMs(in);
        a.setOutPointMs(out);
        a.setOffsetMs(start);
        a.setSpeed(speed);
        return a;
    }

    public static void main(String[] args) {
        // ── length and the two clocks ──
        AudioClip a = sound(null, 2_000, 1_000, 13_000, 1.5f);   // 12 s of source at 1.5x
        check("a 12 s stretch at 1.5x lasts 8 s on the timeline", a.getTrimmedDurationMs() == 8_000,
                "got " + a.getTrimmedDurationMs());
        check("its end on the timeline is start + 8 s", a.getEndOnTimelineMs() == 10_000, "got " + a.getEndOnTimelineMs());
        check("its source span is still 12 s", a.getSourceSpanMs() == 12_000, "got " + a.getSourceSpanMs());
        check("4 s into it on the timeline plays 6 s into its source", a.timelineToSourceMs(6_000) == 7_000,
                "got " + a.timelineToSourceMs(6_000));
        check("and back", a.sourceToTimelineMs(7_000) == 6_000, "got " + a.sourceToTimelineMs(7_000));
        AudioClip plain = sound(null, 2_000, 1_000, 13_000, 1f);
        check("at 1x nothing changes (12 s, start + local)", plain.getTrimmedDurationMs() == 12_000
                && plain.timelineToSourceMs(6_000) == 5_000, "got " + plain.getTrimmedDurationMs());
        AudioClip copy = new AudioClip(a);
        check("a copy keeps the speed", copy.getSpeed() == 1.5f, "got " + copy.getSpeed());

        // ── a cut at speed lands on the same sound and keeps the length ──
        AudioClip[] h = ItemOpsBind.cut(a, 6_000, 500);
        check("a cut at speed gives two pieces", h != null, "null");
        if (h != null) {
            long len = h[0].getTrimmedDurationMs() + h[1].getTrimmedDurationMs();
            check("the two pieces last the clip's 8 s together", Math.abs(len - 8_000) <= 1, "got " + len);
            check("the left piece ends where the cut is", Math.abs(h[0].getEndOnTimelineMs() - 6_000) <= 1,
                    "got " + h[0].getEndOnTimelineMs());
            check("the right piece starts there", h[1].getOffsetMs() == h[0].getEndOnTimelineMs(),
                    "left end " + h[0].getEndOnTimelineMs() + " right start " + h[1].getOffsetMs());
            check("the cut is 6 s into the source (4 s at 1.5x), not 4 s", Math.abs(h[0].getOutPointMs() - 7_000) <= 2,
                    "left out " + h[0].getOutPointMs());
            check("both pieces keep the speed", h[0].getSpeed() == 1.5f && h[1].getSpeed() == 1.5f, "");
        }

        // ── a trim at speed: the end handle 2 s earlier on the timeline takes 3 s of source ──
        ItemOps.Window w = ItemOpsBind.of(a);
        check("the cut rule sees the clip's speed", w.speed == 1.5f, "got " + w.speed);
        check("and its timeline length", w.lengthMs() == 8_000, "got " + w.lengthMs());

        // ── the lane rule: slowing stops at the next clip on the lane ──
        List<AudioClip> all = new ArrayList<>();
        AudioClip x = sound("lane-a", 0, 0, 6_000, 1f);          // 6 s
        AudioClip next = sound("lane-a", 8_000, 0, 4_000, 1f);   // 2 s of room after x
        AudioClip other = sound("lane-b", 7_000, 0, 4_000, 1f);  // another lane: no limit
        all.add(x); all.add(next); all.add(other);
        float s = SoundSpeed.allowed(x, all, 0.5f);              // would last 12 s
        x.setSpeed(s);
        check("slowing stops where the next clip on the lane starts", x.getEndOnTimelineMs() <= 8_000
                && x.getEndOnTimelineMs() >= 7_990, "speed " + s + " ends " + x.getEndOnTimelineMs());
        check("and says so", SoundSpeed.heldBack(sound("lane-a", 0, 0, 6_000, 1f), all, 0.5f), "");
        x.setSpeed(1f);
        check("speeding up always fits", SoundSpeed.allowed(x, all, 2f) == 2f, "");
        check("a clip on another lane does not hold it back", SoundSpeed.allowed(other, all, 0.5f) == 0.5f, "");
        check("the speed stays within 0.1x to 10x", SoundSpeed.allowed(other, all, 50f) == 10f
                && SoundSpeed.allowed(other, all, 0.01f) == 0.1f, "");

        System.out.println("SoundSpeedTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
