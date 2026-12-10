import com.fadcam.ui.capture.prompter.PrompterKeys;
import com.fadcam.ui.capture.prompter.PrompterKeys.Act;
import com.fadcam.ui.capture.prompter.PrompterMotion;
import com.fadcam.ui.capture.prompter.PrompterPlace;
import com.fadcam.ui.capture.prompter.PrompterSpeed;

/** The Capture teleprompter's pure rules (DOC-1d/e/q). Each check names what the owner would see go wrong. */
public final class PrompterTest {
    private static int run, failed;

    private static void check(boolean ok, String what) {
        run++;
        if (!ok) { failed++; System.out.println("FAIL " + what); }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 1e-3f;
    }

    public static void main(String[] a) {
        speedStrip();
        keys();
        motion();
        place();
        System.out.println((run - failed) + "/" + run + " teleprompter checks passed");
        if (failed > 0) System.exit(1);
    }

    /** A2: distance from the middle sets speed and direction; the middle stops. */
    private static void speedStrip() {
        float half = 200f;
        check(PrompterSpeed.fromStrip(0f, half) == 0f, "the strip's middle stops the words");
        check(PrompterSpeed.fromStrip(half * PrompterSpeed.DEAD * 0.9f, half) == 0f, "a hair off the middle still stops");
        check(PrompterSpeed.fromStrip(80f, half) > 0f, "below the middle reads on");
        check(PrompterSpeed.fromStrip(-80f, half) < 0f, "above the middle goes back");
        check(near(PrompterSpeed.fromStrip(80f, half), -PrompterSpeed.fromStrip(-80f, half)), "both sides are the same speed");
        check(near(PrompterSpeed.fromStrip(half, half), PrompterSpeed.MAX_LPS), "the end of the strip is the top speed");
        check(near(PrompterSpeed.fromStrip(half * 3f, half), PrompterSpeed.MAX_LPS), "past the end is still the top speed");
        check(PrompterSpeed.fromStrip(50f, half) < PrompterSpeed.fromStrip(100f, half)
                && PrompterSpeed.fromStrip(100f, half) < PrompterSpeed.fromStrip(150f, half), "farther is faster");
        check(PrompterSpeed.fromStrip(100f, half) < PrompterSpeed.MAX_LPS / 2f, "halfway is well under half speed (fine control near the middle)");
        for (float lps : new float[]{0.25f, 1f, 2.5f, -1f, -6f, 8f}) {
            float off = PrompterSpeed.toStrip(lps, half);
            check(near(PrompterSpeed.fromStrip(off, half), lps), "a speed set by a fling or a key puts the knob where it reads back the same (" + lps + ")");
        }
        check(PrompterSpeed.toStrip(0f, half) == 0f, "no speed sits the knob in the middle");
        check(Math.abs(PrompterSpeed.toStrip(99f, half)) <= half, "the knob never leaves the strip");
        check(near(PrompterSpeed.step(0f, 1), 0.25f), "faster from still is one step");
        check(near(PrompterSpeed.step(0.25f, -1), 0f), "slower to nothing stops");
        check(near(PrompterSpeed.step(1.1f, 1), 1.25f), "steps land on the grid");
        check(near(PrompterSpeed.step(PrompterSpeed.MAX_LPS, 1), PrompterSpeed.MAX_LPS), "faster at the top stays at the top");
        check(PrompterSpeed.fromFling(25f, 60f) == 0f, "a slow let-go is a drag, not a fling");
        check(near(PrompterSpeed.fromFling(180f, 60f), 3f), "a fling's speed becomes the setting (px/s over line px)");
        check(near(PrompterSpeed.fromFling(-9000f, 60f), -PrompterSpeed.MAX_LPS), "a wild fling back is held to the top speed");
        float v = 10f;
        for (int i = 0; i < 60; i++) v = PrompterSpeed.ease(v, 2f, 1f / 60f);
        check(v > 2f && v < 4f, "a second after a fast fling the words are near the speed it set (" + v + ")");
        for (int i = 0; i < 240; i++) v = PrompterSpeed.ease(v, 2f, 1f / 60f);
        check(v == 2f, "then they settle exactly on it");
    }

    private static void keys() {
        check(PrompterKeys.of(24) == Act.FASTER, "volume up = faster");
        check(PrompterKeys.of(25) == Act.SLOWER, "volume down = slower");
        check(PrompterKeys.of(93) == Act.AHEAD, "page down = ahead");
        check(PrompterKeys.of(92) == Act.BACK, "page up = back");
        check(PrompterKeys.of(20) == Act.AHEAD && PrompterKeys.of(19) == Act.BACK, "down/up arrows = ahead/back");
        check(PrompterKeys.of(22) == Act.FASTER && PrompterKeys.of(21) == Act.SLOWER, "right/left arrows = faster/slower");
        check(PrompterKeys.of(85) == Act.PLAY_PAUSE, "media play-pause starts and stops");
        check(PrompterKeys.of(79) == Act.PLAY_PAUSE, "a headset button starts and stops");
        check(PrompterKeys.of(62) == Act.PLAY_PAUSE && PrompterKeys.of(66) == Act.PLAY_PAUSE, "space and enter start and stop");
        check(PrompterKeys.of(126) == Act.PLAY && PrompterKeys.of(127) == Act.PAUSE, "media play and pause alone");
        check(PrompterKeys.of(87) == Act.AHEAD && PrompterKeys.of(88) == Act.BACK, "media next/previous = ahead/back");
        check(PrompterKeys.of(122) == Act.TOP, "Home = back to the top");
        check(PrompterKeys.of(4) == Act.NONE, "the Back key is left alone");
        check(PrompterKeys.of(26) == Act.NONE, "the power key is left alone");
        check(PrompterKeys.of(29) == Act.NONE, "letters are left alone");
        check(PrompterKeys.repeats(Act.FASTER) && !PrompterKeys.repeats(Act.PLAY_PAUSE), "a held faster repeats; a held play does not flicker");
    }

    private static void motion() {
        float line = 50f, max = 5000f;
        PrompterMotion m = new PrompterMotion();
        check(!m.tick(0.016f, line, max) && m.scroll == 0f, "still words stay still");
        m.playPause();
        check(m.running && near(m.lps, PrompterSpeed.START_LPS), "play with no speed set starts at the starting speed");
        for (int i = 0; i < 120; i++) m.tick(1f / 60f, line, max);
        check(m.scroll > 50f && m.scroll < 100f, "two seconds at one line a second eases in then moves about 1.5-2 lines (" + m.scroll + ")");
        m.playPause();
        for (int i = 0; i < 120; i++) m.tick(1f / 60f, line, max);
        float stopped = m.scroll;
        m.tick(1f / 60f, line, max);
        check(m.scroll == stopped && near(m.lps, 1f), "pause stops the words and keeps the speed setting");
        m.step(1);
        check(m.running && near(m.lps, 1.25f), "a remote's faster also starts the words");
        m.hold(true);
        m.scroll = 500f;
        float before = m.scroll;
        check(!m.tick(0.5f, line, max) && m.scroll == before, "a finger on the words holds them");
        m.dragBy(-100f, max);
        check(near(m.scroll, before - 100f), "a finger scrubs the words directly");
        check(m.fling(300f, line) && near(m.lps, 6f) && m.running, "a fling sets the speed setting (300 px/s at 50 px a line = 6 lines/s)");
        check(near(m.moving(), 6f), "and the words keep going at the fling's speed");
        m.hold(true);
        check(!m.fling(10f, line) && near(m.lps, 6f), "a slow let-go leaves the setting alone");
        m.setSpeed(0f);
        check(!m.running, "the strip's middle stops auto-scroll");
        m.setSpeed(-2f);
        m.scroll = 10f;
        for (int i = 0; i < 120; i++) m.tick(1f / 60f, line, max);
        check(m.scroll == 0f, "going back rests at the top, not past it");
        m.setSpeed(8f);
        m.scroll = max - 1f;
        for (int i = 0; i < 30; i++) m.tick(1f / 60f, line, max);
        check(m.scroll == max && !m.tick(1f / 60f, line, max), "the end rests at the end and stops asking for frames");
        m.toTop();
        check(m.scroll == 0f, "back to the top");
        m.jump(400f, max);
        check(near(m.scroll, 400f), "page down jumps ahead");
    }

    private static void place() {
        float[] c = PrompterPlace.column(1000f, -1f, 0.8f);
        check(near(c[0], 100f) && near(c[1], 800f), "no cutout (Note 9): the column in the middle");
        c = PrompterPlace.column(1000f, 500f, 0.6f);
        check(near(c[0], 200f) && near(c[1], 600f), "a centred punch-hole (Note 20): the middle");
        c = PrompterPlace.column(1000f, 800f, 0.4f);
        check(near(c[0] + c[1] / 2f, 800f), "an off-centre hole (a Fold's inner screen): the column under it");
        c = PrompterPlace.column(1000f, 950f, 0.6f);
        check(near(c[0] + c[1], 1000f), "a hole near the edge: the column moves in, never off the picture");
        c = PrompterPlace.column(1000f, 5000f, 0.6f);
        check(near(c[0], 200f), "a hole outside this picture (the Fold's other screen): the middle");
        check(near(PrompterPlace.column(1000f, -1f, 0.1f)[1], 400f), "the column is never narrower than the least");
        check(near(PrompterPlace.stepWidth(0.86f, 1), 1.0f), "wider steps on the grid and stops at the full width");
        check(near(PrompterPlace.stepWidth(0.4f, -1), 0.4f), "narrower stops at the least");
        check(near(PrompterPlace.stepSize(1f, 1), 1.1f) && near(PrompterPlace.stepSize(0.6f, -1), 0.6f), "size steps and stops");
        check(near(PrompterPlace.maxScroll(1000f, 400f), 880f), "the last line can come up to the reading line");
        check(PrompterPlace.maxScroll(50f, 400f) == 0f, "a short script does not scroll");
    }
}
