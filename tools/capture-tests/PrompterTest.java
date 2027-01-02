import com.fadcam.ui.capture.prompter.PrompterKeys;
import com.fadcam.ui.capture.prompter.PrompterKeys.Act;
import com.fadcam.ui.capture.prompter.PrompterMotion;
import com.fadcam.ui.capture.prompter.PrompterPlace;
import com.fadcam.ui.capture.prompter.PrompterSpeed;
import com.fadcam.ui.capture.prompter.PrompterTake;
import com.fadcam.ui.capture.prompter.PrompterWords;
import com.fadcam.ui.capture.CaptureRule.Mode;
import com.fadcam.markdoc.DocLayout;
import com.fadcam.markdoc.DocLook;
import com.fadcam.markdoc.DocLooks;
import com.fadcam.markdoc.DocStyle;
import com.fadcam.markdoc.MdParser;
import com.fadcam.markdoc.TextMeasurer;

/** The Capture teleprompter's pure rules (DOC-1d/e/q, 1f shapes, 1g takes). Each check names what the owner would see go wrong. */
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
        shapes();
        hebrew();
        take();
        stripAnywhere();
        System.out.println((run - failed) + "/" + run + " teleprompter checks passed");
        if (failed > 0) System.exit(1);
    }


    /** A fixed fake measurer: every character 10 px wide, a line 1.25 times the size. */
    private static final TextMeasurer FAKE = new TextMeasurer() {
        @Override public float width(String text, Font font) { return text.length() * 10f; }
        @Override public float lineHeight(Font font) { return font.size * 1.25f; }
    };

    private static PrompterWords script() {
        StringBuilder md = new StringBuilder("# Prompter test\n\nGood morning. This is the **teleprompter** reading a script.\n\n");
        for (int i = 1; i <= 40; i++) md.append("Line ").append(i).append(" of the script: the words roll up past the reading line.\n\n");
        DocLook look = DocLooks.cleanDark();
        DocStyle st = look.style(400f);
        DocLayout layout = DocLayout.of(MdParser.parse(md.toString()), 400f, st, look.measurer(FAKE));
        PrompterWords w = PrompterWords.of(layout, st.base);
        w.measure(FAKE, 400f);
        return w;
    }

    private static PrompterWords words(String md, float room) {
        DocStyle st = DocLooks.cleanDark().style(4000f);
        PrompterWords w = PrompterWords.of(DocLayout.of(MdParser.parse(md), 4000f, st, DocLooks.cleanDark().measurer(FAKE)), st.base);
        w.measure(FAKE, room);
        return w;
    }

    /**
     * The ticker's pieces from left to right as they stand, pieces that touch written together. A Hebrew piece is written
     * here as typed; it is drawn right to left as a whole, so a full stop typed after it shows at its left.
     */
    private static String seen(PrompterWords w) {
        Integer[] at = new Integer[w.count()];
        for (int i = 0; i < at.length; i++) at[i] = i;
        java.util.Arrays.sort(at, (p, q) -> Float.compare(w.viewX(p, 0f, 0f), w.viewX(q, 0f, 0f)));
        StringBuilder sb = new StringBuilder();
        float end = Float.NaN;
        for (int i : at) {
            float x = w.viewX(i, 0f, 0f);
            if (sb.length() > 0) {
                check(x > end - 0.01f, "words never lie over each other (" + w.words[i] + ")");
                if (x > end + 0.01f) sb.append(x > end + 10.01f ? "   " : " ");
            }
            sb.append(w.words[i]);
            end = x + w.width(i);
        }
        return sb.toString();
    }

    private static void sees(String md, float room, boolean flowsRight, String want) {
        PrompterWords w = words(md, room);
        String got = seen(w);
        check(got.equals(want), "ticker, left to right: want <" + want + "> got <" + got + ">");
        check(w.flowsRight() == flowsRight, "the ticker runs the way its script reads: " + md);
        for (int i = 0; i < w.count(); i++) {
            check(w.wordAtTicker(w.tickerScroll(i)) == i, "each word has its own turn at the reading point, in reading order (" + w.words[i] + ")");
        }
    }

    private static final String SHALOM = "\u05E9\u05DC\u05D5\u05DD", OLAM = "\u05E2\u05D5\u05DC\u05DD", OR = "\u05D0\u05D5\u05E8",
            GADOL = "\u05D2\u05D3\u05D5\u05DC", TOV = "\u05D8\u05D5\u05D1";

    /** DOC-1v: Hebrew on the ticker, alone and with English inside or around it. */
    private static void hebrew() {
        float wide = 1000f;
        sees("One two **three**, four", wide, false, "One two three, four");
        sees("Say " + SHALOM + " " + OLAM + " now", wide, false, "Say " + OLAM + " " + SHALOM + " now");
        sees("The words " + OR + " " + GADOL + ".", wide, false, "The words " + GADOL + " " + OR + ".");
        sees("The light (" + OR + " " + TOV + ") was", wide, false, "The light (" + TOV + " " + OR + ") was");
        // a Hebrew script runs the other way: its first word is at the right, its full stop goes with its last word
        sees(SHALOM + " " + OLAM + " " + OR + ".", wide, true, OR + ". " + OLAM + " " + SHALOM);
        sees(SHALOM + ", " + OLAM + "!", wide, true, OLAM + "! " + SHALOM + ",");
        // English and numbers inside Hebrew keep their own order
        sees(SHALOM + " Joy Creator 2 " + OLAM, wide, true, OLAM + " Joy Creator 2 " + SHALOM);
        sees(SHALOM + " 25 " + OLAM + " 3.5", wide, true, "3.5 " + OLAM + " 25 " + SHALOM);
        // a mark inside a word (bold on half of it) does not pull it apart
        sees("**" + SHALOM + "**, " + OLAM, wide, true, OLAM + " ," + SHALOM);
        // a paragraph in the other direction, between two
        sees("Before it\n\n" + SHALOM + " " + OLAM + ".\n\nAnd after it all", wide, false,
                "Before it " + OLAM + ". " + SHALOM + " And after it all");
        sees(SHALOM + " " + OLAM + " " + GADOL + "\n\nLight was good\n\n" + OR + " " + TOV, wide, true,
                TOV + " " + OR + " Light was good " + GADOL + " " + OLAM + " " + SHALOM);
        // Hebrew too long to see at once is folded like lines on a page: each part read right to left, parts in reading order
        sees("Read all this with care now: " + SHALOM + " " + OLAM + " " + OR + " " + GADOL + " " + TOV + " and go on", 100f, false,
                "Read all this with care now: " + OLAM + " " + SHALOM + "   " + GADOL + " " + OR + "   " + TOV + " and go on");

        PrompterWords w = words("Say " + SHALOM + " " + OLAM + " now", wide);
        check(w.words[1].equals(SHALOM) && w.words[2].equals(OLAM), "words keep their reading order whatever side they stand on");
        check(!w.rtl(0) && w.rtl(1) && w.rtl(2) && !w.rtl(3), "Hebrew words are drawn right to left, English ones left to right");
        check(w.viewX(0, 0f, 200f) == 200f && w.viewX(0, 30f, 200f) == 170f, "English words come from the right");
        PrompterWords h = words(SHALOM + " " + OLAM, wide);
        check(h.viewX(0, 0f, 200f) == 160f && h.viewX(0, 30f, 200f) == 190f, "Hebrew words come from the left, the first right of the rest");
        PrompterWords none = words("", wide);
        check(none.count() == 0 && !none.flowsRight() && none.tickerMax() == 0f, "an empty script is no trouble");
    }

    /** DOC-1f B3: switching between the column and the top ticker keeps the same word at the reading point. */
    private static void shapes() {
        PrompterWords w = script();
        float winH = 600f;
        check(w.count() > 300 && w.lines() > 40, "the script's words are all there in reading order (" + w.count() + " words, " + w.lines() + " lines)");
        check(w.words[0].equals("Prompter") && w.words[2].equals("Good"), "the heading's words come first, then the body's");
        check(w.wordAtColumn(0f, winH) == 0, "at the top of the column the reader is on the first word");
        check(w.wordAtTicker(0f) == 0 && w.tickerScroll(0) == 0f, "the ticker starts on the first word");
        int checked = 0, kept = 0;
        for (float s = 0f; s < 3000f; s += 37f) {
            int word = w.wordAtColumn(s, winH);
            int onTicker = w.wordAtTicker(w.tickerScroll(word));
            int back = w.wordAtColumn(w.columnScroll(onTicker, winH), winH);
            checked++;
            if (onTicker == word && back == word) kept++;
        }
        check(kept == checked, "column -> ticker -> column keeps the word at the reading point (" + kept + "/" + checked + ")");
        int lineKept = 0, words = 0;
        for (int word = 0; word < w.count(); word += 7) {
            int col = w.wordAtColumn(w.columnScroll(word, winH), winH);
            int tick = w.wordAtTicker(w.tickerScroll(word));
            words++;
            if (tick == word && col <= word && w.columnScroll(col, winH) == w.columnScroll(word, winH)) lineKept++;
        }
        check(lineKept == words, "ticker -> column puts the ticker's word on the reading line (its line, " + lineKept + "/" + words + ")");
        check(w.columnScroll(50, winH) < w.columnScroll(150, winH), "a later word scrolls the column further");
        check(w.tickerScroll(150) > w.tickerScroll(50), "a later word is further along the ticker");
        check(w.wordAtTicker(w.tickerScroll(120) + w.width(120) / 2f) == 120, "mid-word on the ticker is still that word");
        check(w.tickerMax() == w.tickerScroll(w.count() - 1), "the ticker stops with the last word at the reading point");
        check(w.tickerLinePx() > 100f && w.tickerLinePx() < 600f, "one line of speed on the ticker is about a column line's worth of words (" + w.tickerLinePx() + " px)");
        float near = w.columnScroll(5, winH);
        check(near >= 0f && w.wordAtColumn(near, winH) <= 5, "near the top the column eases back to the first line, never above it");
    }

    /** DOC-1g: modes, the Screen card's rule, the 3-2-1, rehearsing, the one-take hide. */
    private static void take() {
        check(PrompterTake.offered(Mode.CAMERA) && PrompterTake.offered(Mode.SCREEN), "Camera and (H2) Screen offer the teleprompter");
        check(!PrompterTake.offered(Mode.AUDIO), "Audio mode does not");
        check(PrompterTake.warnBeforeScreen(Mode.SCREEN, true, false), "record in Screen mode with the words showing asks first");
        check(!PrompterTake.warnBeforeScreen(Mode.SCREEN, false, false), "with the words closed it records straight away");
        check(!PrompterTake.warnBeforeScreen(Mode.SCREEN, true, true), "stopping a running screen take never asks");
        check(!PrompterTake.warnBeforeScreen(Mode.CAMERA, true, false), "Camera takes never ask (the camera does not see the screen)");
        PrompterTake t = new PrompterTake();
        check(t.take(false) == PrompterTake.Edge.NONE, "no take, nothing happens");
        check(t.take(true) == PrompterTake.Edge.BEGAN && t.take(true) == PrompterTake.Edge.NONE, "a take begins once");
        t.count(1000L);
        check(t.showing(1000L) == 3 && t.showing(1999L) == 3, "the count shows 3 for its first second");
        check(t.showing(2000L) == 2 && t.showing(3500L) == 1, "then 2, then 1");
        check(t.untilNext(3500L) == 500L, "the next number is due on the second");
        check(t.showing(4000L) == 0 && !t.counting(), "then the words roll and the count is over");
        check(t.showing(5000L) == -1, "after rolling nothing shows");
        t.hideThisTake(true);
        check(t.hiddenThisTake(), "Hide the words holds for the take");
        check(t.take(false) == PrompterTake.Edge.ENDED && !t.hiddenThisTake(), "and is forgotten when the take ends");
        t.take(true);
        t.count(0L);
        t.take(false);
        check(!t.counting(), "a take that ends mid-count stops the count");
        t.rehearse(0.25f);
        check(t.rehearsing(), "Rehearse rolls without a take");
        check(t.stopRehearsing() == 0.25f && !t.rehearsing(), "stopping goes back to where the rehearsal began");
    }

    /** Owner 12-10: the speed strip moves anywhere on the screen, clamped to it and clear of the dock. */
    private static void stripAnywhere() {
        float[] at = PrompterPlace.keepOnScreen(20f, 1500f, 36f, 150f, 1080f, 2000f, 0f);
        check(at[0] == 20f && at[1] == 1500f, "the strip can sit below the picture, anywhere on the screen");
        at = PrompterPlace.keepOnScreen(-50f, -30f, 36f, 150f, 1080f, 2000f, 200f);
        check(at[0] == 0f && at[1] == 0f, "never off the left or top edge");
        at = PrompterPlace.keepOnScreen(5000f, 5000f, 36f, 150f, 1080f, 2000f, 200f);
        check(at[0] == 1044f && at[1] == 1650f, "never off the right edge, and never under the dock");
        at = PrompterPlace.keepOnScreen(10f, 10f, 36f, 150f, 20f, 100f, 0f);
        check(at[0] == 0f && at[1] == 0f, "a room smaller than the strip pins it to the top left");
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
        check(near(PrompterPlace.column(1000f, -1f, PrompterPlace.DEFAULT_WIDTH)[1], 1000f), "the words take the whole picture's width unless he narrows them");
        check(near(PrompterPlace.stepBacking(0.2f, 1), 0.3f) && near(PrompterPlace.stepBacking(0f, -1), 0f)
                && near(PrompterPlace.stepBacking(1f, 1), 1f), "behind the words steps from clear to solid and stops at both ends");
        check(PrompterPlace.FADE_TOP < PrompterPlace.READING_LINE && 1f - PrompterPlace.FADE_BOTTOM > PrompterPlace.READING_LINE, "the line being read never fades");
        check(near(PrompterPlace.stepWidth(0.4f, -1), 0.4f), "narrower stops at the least");
        check(near(PrompterPlace.stepSize(1f, 1), 1.1f) && near(PrompterPlace.stepSize(0.6f, -1), 0.6f), "size steps and stops");
        check(near(PrompterPlace.maxScroll(1000f, 400f), 880f), "the last line can come up to the reading line");
        check(PrompterPlace.maxScroll(50f, 400f) == 0f, "a short script does not scroll");
    }
}
