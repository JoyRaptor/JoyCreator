import com.fadcam.ui.capture.voice.VoiceAb;
import com.fadcam.ui.capture.voice.VoiceLevels;
import com.fadcam.ui.capture.voice.VoicePlayGuide;
import com.fadcam.ui.capture.voice.VoicePlayMap;
import com.fadcam.ui.capture.voice.VoiceRules;
import com.fadcam.ui.capture.voice.VoiceSegment;
import com.fadcam.ui.capture.voice.VoiceStrip;
import com.fadcam.ui.capture.voice.VoiceTake;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** REB-CAM step 5: the saved (playback) view's pure rules. */
public final class VoicePlayRulesTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) throws IOException {
        map();
        ab();
        guide();
        speed();
        scrub();
        levels();
        System.out.println((failed == 0 ? "PASS " : "FAIL ") + (run - failed) + "/" + run + " voice playback view");
        if (failed > 0) System.exit(1);
    }

    static void map() {
        VoicePlayMap m = new VoicePlayMap(Arrays.asList(
                new VoiceSegment("part-001.wav", 0, 4000),
                new VoiceSegment("part-002.wav", 500, 2500),
                new VoiceSegment("part-001.wav", 6000, 9000)));
        check(m.size() == 3 && m.lengthMs() == 9000, "three items, nine seconds");
        check(m.indexAt(0) == 0 && m.offsetAt(0) == 0, "the start is item 0 at 0");
        check(m.indexAt(3999) == 0 && m.offsetAt(3999) == 3999, "just before a join stays in the first item");
        check(m.indexAt(4000) == 1 && m.offsetAt(4000) == 0, "a join belongs to the next item");
        check(m.indexAt(7000) == 2 && m.offsetAt(7000) == 1000, "the third item, a second in");
        check(m.indexAt(9000) == 2 && m.offsetAt(9000) == 3000, "the end is the last item's end");
        check(m.indexAt(-50) == 0 && m.indexAt(99_999) == 2 && m.offsetAt(99_999) == 3000, "out of range is clamped");
        check(m.toTake(1, 1500) == 5500, "the player's place back to take time");
        check(m.toTake(1, 99_999) == 6000, "a position past its item stays at that item's end");
        check(m.toTake(5, 0) == 6000 && m.toTake(-1, -9) == 0, "a bad item index is clamped");
        for (long t = 0; t <= 9000; t += 250) {
            if (m.toTake(m.indexAt(t), m.offsetAt(t)) != t) { check(false, "round trip at " + t); return; }
        }
        check(true, "take time round-trips through the player every 250 ms");
        VoicePlayMap empty = new VoicePlayMap(Collections.<VoiceSegment>emptyList());
        check(empty.indexAt(0) == -1 && empty.offsetAt(5) == 0 && empty.toTake(0, 5) == 0, "an empty take maps to nothing");
        VoicePlayMap fromTake = new VoicePlayMap(VoiceTake.EMPTY.append("a.wav", 3000).append("b.wav", 2000).plan());
        check(fromTake.startOf(1) == 3000 && fromTake.lengthMs() == 5000, "built from an appended take's plan");
    }

    static void ab() {
        VoiceAb s = VoiceAb.OFF;
        check(!s.hasA() && !s.looping() && s.next(1234) == 1234, "off: playback goes where it goes");
        s = s.press(2000);
        check(s.hasA() && !s.looping() && s.next(500) == 500, "A alone does not loop yet");
        check(s.press(2300) == s, "a B too close to A is ignored");
        VoiceAb loop = s.press(6000);
        check(loop.looping() && loop.a == 2000 && loop.b == 6000, "the second press sets B and loops");
        check(loop.next(6000) == 2000 && loop.next(4000) == 4000 && loop.next(100) == 2000, "the loop runs A to B");
        VoiceAb back = VoiceAb.OFF.press(6000).press(2000);
        check(back.a == 2000 && back.b == 6000, "B before A is swapped");
        check(loop.press(3000).equals(VoiceAb.OFF), "the third press clears it");
        check(VoiceAb.OFF.press(-40).a == 0, "a negative press is the start");
    }

    static void guide() {
        List<long[]> quiet = Arrays.asList(new long[]{1000, 2000}, new long[]{5000, 7000}, new long[]{9000, 10_000});
        check(VoicePlayGuide.where(1500, VoiceAb.OFF, quiet, false, 10_000) == 1500, "skip silences off: stays in a quiet span");
        check(VoicePlayGuide.where(1500, VoiceAb.OFF, quiet, true, 10_000) == 2000, "skip silences on: a quiet span jumps to its end");
        check(VoicePlayGuide.where(3000, VoiceAb.OFF, quiet, true, 10_000) == 3000, "speech plays on");
        check(VoicePlayGuide.where(9500, VoiceAb.OFF, quiet, true, 10_000) == 10_000, "a silence at the end runs to the end");
        VoiceAb loop = VoiceAb.OFF.press(3000).press(6000);
        check(VoicePlayGuide.where(5500, loop, quiet, true, 10_000) == 3000, "a silence that runs past B goes back to A");
        check(VoicePlayGuide.where(6000, loop, quiet, false, 10_000) == 3000, "reaching B goes back to A");
        check(VoicePlayGuide.where(4000, loop, quiet, true, 10_000) == 4000, "inside the loop, speech plays on");
        VoiceAb quietA = VoiceAb.OFF.press(1200).press(4000);
        check(VoicePlayGuide.where(800, quietA, quiet, true, 10_000) == 2000, "A inside a silence: the loop starts at the speech");
        check(VoicePlayGuide.where(20_000, VoiceAb.OFF, quiet, false, 10_000) == 10_000, "past the end is the end");
        check(!VoicePlayGuide.shouldSeek(1000, 1030) && VoicePlayGuide.shouldSeek(1000, 2000), "tiny jumps are not worth a seek");
    }

    static void speed() {
        check(VoiceRules.SPEEDS[0] == 0.5f && VoiceRules.SPEEDS[VoiceRules.SPEEDS.length - 1] == 2f, "speeds run 0.5x to 2x");
        float s = 1f;
        for (int i = 0; i < VoiceRules.SPEEDS.length; i++) s = VoiceRules.nextSpeed(s);
        check(s == 1f, "a full round of presses comes back to 1x");
        check(VoiceRules.nextSpeed(0.6f) == 0.75f, "an odd speed steps to the next listed one");
    }

    static void scrub() {
        check(VoiceStrip.timeAt(10f, 8000, 10f, 100f) == 0, "the left edge is the start");
        check(VoiceStrip.timeAt(110f, 8000, 10f, 100f) == 8000, "the right edge is the end");
        check(VoiceStrip.timeAt(60f, 8000, 10f, 100f) == 4000, "the middle is half way");
        check(VoiceStrip.timeAt(-30f, 8000, 10f, 100f) == 0 && VoiceStrip.timeAt(500f, 8000, 10f, 100f) == 8000, "a finger off the bar is clamped");
        float x = VoiceStrip.flagX(2500, 8000, 10f, 100f);
        check(Math.abs(VoiceStrip.timeAt(x, 8000, 10f, 100f) - 2500) <= 1, "a flag's place reads back as its time");
        check(VoiceStrip.timeAt(50f, 0, 10f, 100f) == 0, "an empty take scrubs to 0");
    }

    static void levels() throws IOException {
        File dir = java.nio.file.Files.createTempDirectory("voiceplay").toFile();
        // part 1: 1 s loud, 1 s silent, 1 s loud; part 2: 1 s silent. 8 kHz mono.
        writeWav(new File(dir, "p1.wav"), 8000, new short[][]{tone(8000, 12000), new short[8000], tone(8000, 12000)});
        writeWav(new File(dir, "p2.wav"), 8000, new short[][]{new short[8000]});
        VoiceTake take = VoiceTake.EMPTY.append("p1.wav", 3000).append("p2.wav", 1000);
        float[] lv = VoiceLevels.read(take, n -> new File(dir, n));
        check(lv.length == 4000 / VoiceLevels.FRAME_MS, "one level per 50 ms of the whole take");
        check(lv[5] > 0.2f && lv[25] < 0.001f && lv[45] > 0.2f && lv[70] < 0.001f, "loud and quiet frames read as such, part by part");
        List<long[]> quiet = com.fadcam.ui.capture.voice.VoiceSilence.quietSpans(lv, VoiceLevels.FRAME_MS,
                VoiceLevels.quietThreshold(lv), com.fadcam.ui.capture.voice.VoiceSilence.MIN_SILENCE_MS);
        check(quiet.size() == 2 && quiet.get(0)[0] == 1000 && quiet.get(0)[1] == 2000 && quiet.get(1)[0] == 3000,
                "the two silences are found at their places");
        VoiceTake cut = new VoiceTake(Collections.singletonList(new VoiceSegment("p1.wav", 2000, 3000)));
        float[] tail = VoiceLevels.read(cut, n -> new File(dir, n));
        check(tail.length == 20 && tail[0] > 0.2f, "a segment starting part way reads from its place in the file");
        float[] gone = VoiceLevels.read(VoiceTake.EMPTY.append("missing.wav", 1000), n -> new File(dir, n));
        check(gone.length == 20 && gone[3] == 0f, "a missing part reads as silence of its length");
        check(VoiceLevels.quietThreshold(new float[]{0.001f}) == VoiceLevels.QUIET_FLOOR, "a near-silent take keeps the floor");
        check(Math.abs(VoiceLevels.quietThreshold(new float[]{0.5f}) - 0.03f) < 1e-6, "a loud take's quiet line is a share of its peak");
        float[] bins = VoiceLevels.bins(lv, 8);
        check(bins.length == 8 && Math.abs(max(bins) - 0.95f) < 1e-4, "bars are scaled so the loudest is 0.95");
        check(bins[0] > 0.5f && bins[2] < 0.01f && bins[5] > 0.5f && bins[7] < 0.01f, "bars follow the sound");
        check(VoiceLevels.bins(new float[0], 5).length == 5, "no levels still gives bars");
        check(VoiceLevels.bins(new float[]{0.2f, 0.4f}, 6)[5] > 0.9f, "more bars than levels stretches the levels");
    }

    private static float max(float[] a) {
        float m = 0;
        for (float v : a) m = Math.max(m, v);
        return m;
    }

    private static short[] tone(int n, int amp) {
        short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = (short) (i % 2 == 0 ? amp : -amp);
        return s;
    }

    private static void writeWav(File f, int rate, short[][] chunks) throws IOException {
        int samples = 0;
        for (short[] c : chunks) samples += c.length;
        byte[] b = new byte[44 + samples * 2];
        b[24] = (byte) rate; b[25] = (byte) (rate >> 8); b[26] = (byte) (rate >> 16); b[27] = (byte) (rate >> 24);
        int o = 44;
        for (short[] c : chunks) for (short v : c) { b[o++] = (byte) v; b[o++] = (byte) (v >> 8); }
        try (FileOutputStream out = new FileOutputStream(f)) { out.write(b); }
    }
}
