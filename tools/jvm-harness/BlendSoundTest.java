import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import com.fadcam.ui.faditor.audio.fx.AudioFxCardChain;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.export.ClipPieceSound;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.BlendSound;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.fadcam.ui.faditor.model.SoundHandOver;
import com.fadcam.ui.faditor.model.TimeMap;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * STU-transfade: the sound under a transition. The film carried the first clip's sound only, so the second was silent for the
 * whole blend and then jumped to full. Here: how the two cross over, where the second clip's start is laid (to the ms, so it is
 * not heard twice nor left out where its own piece begins), and that both ways a film is made use it.
 */
public class BlendSoundTest {
    static int fails, total;

    static void check(boolean ok, String what) {
        total++;
        if (!ok) { fails++; System.out.println("FAIL  " + what); }
    }

    static void near(float got, double want, String what) { check(Math.abs(got - want) < 0.02, what + " (got " + got + ", want " + want + ")"); }

    static Clip clip(long in, long out, float speed) {
        Clip c = new Clip((android.net.Uri) null, 60_000L);
        c.setOutPointMs(out);
        c.setInPointMs(in);
        c.setSpeedMultiplier(speed);
        return c;
    }

    /** A steady 10000 through a piece's own steps, from {@code fromMs} on the clip's clock; as a part of 10000. */
    static float[] through(Clip c, long fromMs, long ms, SoundHandOver crossing) throws Exception {
        List<AudioProcessor> steps = new ArrayList<>();
        ClipPieceSound.addTo(steps, c, fromMs, false, 48_000);
        ClipPieceSound.addCrossing(steps, crossing, fromMs);
        short[] x = new short[(int) ms * 48];
        java.util.Arrays.fill(x, (short) 10_000);
        for (AudioProcessor p : steps) {
            p.configure(new AudioProcessor.AudioFormat(48_000, 1, C.ENCODING_PCM_16BIT));
            p.flush();
            ByteBuffer in = ByteBuffer.allocateDirect(x.length * 2).order(ByteOrder.nativeOrder());
            in.asShortBuffer().put(x);
            p.queueInput(in);
            p.getOutput().order(ByteOrder.nativeOrder()).asShortBuffer().get(x);
        }
        float[] out = new float[x.length];
        for (int i = 0; i < x.length; i++) out[i] = x[i] / 10_000f;
        return out;
    }

    static float at(float[] x, long ms) { return x[(int) Math.min(x.length - 1L, ms * 48)]; }

    static String region(String src, String decl) {
        int i = src.indexOf(decl);
        return i < 0 ? "" : src.substring(i, src.indexOf("\n    }", i));
    }

    public static void main(String[] args) throws Exception {
        // 1. Two plain clips cross over in a straight line.
        Clip a = clip(0, 4000, 1f), b = clip(4000, 8000, 1f);
        float[] first = through(a, 3000, 1000, BlendSound.first(a, 1000, true));
        float[] second = through(b, 0, 1000, BlendSound.second(b, 1000));
        for (int i = 0; i <= 10; i++) {
            near(at(first, i * 100), 1 - i / 10.0, "the first clip, " + i * 100 + " ms into the blend");
            near(at(second, i * 100), i / 10.0, "the second clip, " + i * 100 + " ms into the blend");
        }
        // before the blend the first is untouched: the sound-only film has the whole clip as one piece
        float[] whole = through(a, 0, 4000, BlendSound.first(a, 1000, true));
        check(at(whole, 100) == 1f && at(whole, 2990) == 1f, "the first clip is at full to the blend");
        near(at(whole, 3500), 0.5, "the first clip as one piece, in the middle of the blend");

        // 2. A fade of its own is kept as drawn, not made steeper.
        Clip out = clip(0, 4000, 1f), in = clip(0, 4000, 1f);
        out.addOrUpdateVolumeKeyframe(3000, 1f);
        out.addOrUpdateVolumeKeyframe(4000, 0f);
        in.addOrUpdateVolumeKeyframe(0, 0f);
        in.addOrUpdateVolumeKeyframe(1000, 1f);
        check(BlendSound.first(out, 1000, true) == null && BlendSound.second(in, 1000) == null, "own fades get nothing more");
        near(at(through(out, 3000, 1000, BlendSound.first(out, 1000, true)), 500), 0.5, "own fade out, half way");
        near(at(through(in, 0, 1000, BlendSound.second(in, 1000)), 250), 0.25, "own fade in, a quarter");
        Clip dip = clip(0, 4000, 1f);
        dip.addOrUpdateVolumeKeyframe(0, 0.5f);
        dip.addOrUpdateVolumeKeyframe(4000, 0.5f);
        check(BlendSound.first(dip, 1000, true) != null && BlendSound.second(dip, 1000) != null, "a volume line that does not end silent crosses over");

        // 3. Nothing to hear: the first clip stays as it is.
        Clip muted = clip(0, 4000, 1f), still = clip(0, 4000, 1f), zero = clip(0, 4000, 1f);
        muted.setAudioMuted(true);
        still.setImageClip(true);
        zero.setVolumeLevel(0f);
        check(!BlendSound.heard(muted) && !BlendSound.heard(still) && !BlendSound.heard(zero) && BlendSound.heard(a), "muted, a picture, level 0: not heard");
        check(BlendSound.first(a, 1000, false) == null, "with nothing coming up the first clip is not turned down");
        check(BlendSound.first(a, 0, true) == null && BlendSound.second(b, 0) == null, "no blend, no crossing");

        // 4. The second clip's level, line and cards are on its start too, and there is no step where its own piece begins.
        Clip rich = clip(2000, 14_000, 1f);
        rich.setVolumeLevel(0.6f);
        rich.addOrUpdateVolumeKeyframe(0, 0.5f);
        rich.addOrUpdateVolumeKeyframe(4000, 1f);
        float[] head = through(rich, 0, 1000, BlendSound.second(rich, 1000)), body = through(rich, 1000, 100, null);
        near(at(head, 500), 0.6 * 0.5625 * 0.5, "level and line under the crossing");
        check(Math.abs(head[head.length - 1] - body[0]) < 0.002, "no step at the seam: " + head[head.length - 1] + " then " + body[0]);
        rich.getOrCreateAudioFx().add(AudioFxTypes.ECHO);
        List<AudioProcessor> steps = new ArrayList<>();
        ClipPieceSound.addTo(steps, rich, 0, false, 48_000);
        int before = steps.size();
        ClipPieceSound.addCrossing(steps, BlendSound.second(rich, 1000), 0);
        check(before == 2 && steps.size() == 3 && steps.get(0) instanceof AudioFxCardChain, "cards, then the line, then the crossing");
        ClipPieceSound.addCrossing(steps, null, 0);
        check(steps.size() == 3, "no crossing adds no step");

        // 5. Where the start is laid, at any speed and trim: it ends where the clip's own piece begins, in the file and in the film.
        int bad = 0;
        for (float speed : new float[]{0.5f, 0.75f, 1f, 1.1f, 1.25f, 1.5f, 2f, 3f}) for (long trim : new long[]{0, 37, 5000})
            for (long blend : new long[]{100, 333, 600, 1000, 1501}) {
                Clip c = clip(trim, trim + 30_000, speed);
                long[] h = BlendSound.head(c, blend, 7000, 0);
                long own = c.getInPointMs() + PreviewClock.mediaSpanRoundF(c.getSpeedMultiplier(), blend);   // ExportManager's head trim
                long lasts = h == null ? 0 : (long) ((h[1] - h[0]) / c.getSpeedMultiplier());
                boolean ok = h != null && h[0] == trim && h[1] == own && h[2] + lasts == 7000 && Math.abs(lasts - blend) <= 1;
                if (!ok) { bad++; System.out.println("  speed " + speed + " trim " + trim + " blend " + blend + ": " + java.util.Arrays.toString(h) + " lasts " + lasts); }
            }
        check(bad == 0, "the start meets the clip's own piece to the ms: " + bad + " do not");
        long[] tight = BlendSound.head(clip(0, 4000, 2f), 1000, 700, 0);
        check(tight != null && tight[2] == 0 && tight[0] == 600 && tight[1] == 2000, "a blend that opens before the film does: its end is kept");

        // 6. Two transitions in a row, one clip second in one and first in the next: the starts lie side by side on their row.
        for (long mid : new long[]{4000, 1500, 600}) {
            Timeline tl = new Timeline();
            tl.addClip(clip(0, 4000, 1f));
            tl.addClip(clip(1000, 1000 + mid, 1f));
            tl.addClip(clip(0, 4000, 1.5f));
            tl.addTransition(new Transition(Transition.Type.values()[0], 1000, 0));
            tl.addTransition(new Transition(Transition.Type.values()[0], 1000, 1));
            tl.setClipsOverlapAtTransitions(true);
            long b0 = TimeMap.effectiveTransitionMs(tl, tl.getTransitions().get(0), 0), b1 = TimeMap.effectiveTransitionMs(tl, tl.getTransitions().get(1), 1);
            long over0 = tl.getClipStartMs(1) + b0, over1 = tl.getClipStartMs(2) + b1;
            long[] h0 = BlendSound.head(tl.getClip(1), b0, over0, 0), h1 = BlendSound.head(tl.getClip(2), b1, over1, over0);
            check(h0 != null && h1 != null && h0[2] == tl.getClipStartMs(1) && h1[2] >= over0 && Math.abs(h1[2] - tl.getClipStartMs(2)) <= 1,
                    "two in a row round a clip of " + mid + " ms: " + java.util.Arrays.toString(h0) + java.util.Arrays.toString(h1));
            SoundHandOver up = BlendSound.second(tl.getClip(1), b0), down = BlendSound.first(tl.getClip(1), b1, true);
            check(up.at(0) == 0f && up.at(b0) == 1f && down.at(mid - b1) == 1f && down.at(mid) == 0f && b0 + b1 <= mid, "it comes up, then goes down");
        }

        // 7. The preview's sound for it: the same trim, speed, line and crossing, and nothing past the blend.
        Clip fast = clip(2000, 14_000, 2f);
        fast.setVolumeLevel(0.6f);
        fast.getOrCreateAudioFx().add(AudioFxTypes.ECHO);
        fast.setVoiceFxEnabled(true);
        AudioClip heard = BlendSound.headSound(fast, 1000, 3000, android.net.Uri.EMPTY);
        check(heard.getInPointMs() == 2000 && heard.getOutPointMs() == 4000 && heard.getSpeed() == 2f && heard.getOffsetMs() == 3000
                && heard.getTrimmedDurationMs() == 1000, "it is the clip's start and no more");
        check(heard.getVolumeLevel() == 0.6f && heard.isVoiceFxEnabled() && heard.getAudioFx() != null && heard.getAudioFx().size() == 1
                && heard.getHandOver() != null && heard.getHandOver().at(500) == 0.5f, "with the clip's level, cards and clean-up, coming up");

        // 8. Both ways a film is made use it, and a film with no transition gets no row.
        String em = new String(Files.readAllBytes(Paths.get("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java")), "UTF-8").replace("\r", "");
        String film = region(em, "private EditedMediaItem buildTransitionItem("), row = region(em, "buildBlendHeadSequences(@NonNull Timeline");
        check(film.contains("ClipPieceSound.addCrossing(aps, crossingOut("), "the film's piece under a blend turns the first clip down");
        check(region(em, "private EditedMediaItem masterAudioItem(").contains("ClipPieceSound.addCrossing(aps, crossing,"), "the sound-only pass too");
        check(em.split("sequences\\.addAll\\(buildBlendHeadSequences\\(", -1).length == 3, "both ways lay the second clip's start");
        check(row.contains("masterAudioItem(next, head[0], head[1]") && row.contains("if (items.isEmpty()) return Collections.emptyList();"), "by the clip's own steps; no row when there is nothing");

        System.out.println(fails == 0 ? "ALL PASS (" + total + ")" : fails + " FAILED of " + total);
        if (fails != 0) System.exit(1);
    }
}
