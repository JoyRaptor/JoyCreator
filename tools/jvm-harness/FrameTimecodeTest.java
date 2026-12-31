import com.fadcam.ui.faditor.util.TimeFormatter;

/**
 * SPEC_C_SINGLE_FRAME — the typed frame-timecode grammar, pinned off device.
 *
 * The parser is the only piece of the single-frame export that is pure Java; everything
 * else needs a phone. These cases are the ones a typo or a paste can actually produce:
 * the formats the pre-fill uses, plain seconds, suffixed seconds, hour forms, and the
 * garbage that must be REJECTED (never clamped to the nearest edge — spec acceptance #4).
 *
 * bash tools/jvm-harness/run-frame-time.sh
 */
public class FrameTimecodeTest {

    private static int failures = 0;

    public static void main(String[] args) {
        // The formats the dialog pre-fills and the formats a user types.
        expect("00:00.0", 0L);
        expect("01:23.4", 83_400L);
        expect("01:23", 83_000L);
        expect("1:23.4", 83_400L);
        expect("4.5", 4_500L);
        expect("4.5s", 4_500L);
        expect("90", 90_000L);
        expect("90s", 90_000L);
        expect("1:02:03.25", 3_723_250L);
        expect("01:02:03.999", 3_723_999L);
        // Millisecond precision is capped at 3 digits, not discarded.
        expect("1.123456", 1_123L);
        // A comma is a point where people write one.
        expect("0:01,2", 1_200L);
        expect("4,5", 4_500L);
        // Whitespace tolerance.
        expect(" 01:23.4 ", 83_400L);

        // Garbage must be rejected (parser returns -1; the dialog shows an inline error).
        expectRejected(null);
        expectRejected("");
        expectRejected("   ");
        expectRejected("abc");
        expectRejected("1:2:3:4");
        expectRejected("-5");
        expectRejected("-0:05");
        expectRejected("01:23.");
        expectRejected(".5");
        expectRejected("1,");
        expectRejected("1,2,3");
        expectRejected("1.2,3");
        expectRejected(":30");
        expectRejected("1:2a:3");
        expectRejected("1e3");
        expectRejected("0x10");

        // STU-8c: the field left as it was filled in stands for the playhead itself, not for its tenths.
        String filled = TimeFormatter.formatMmSsTenths(5570L);
        expectField("the field shows tenths", filled.equals("00:05.5") ? 1L : 0L, 1L);
        expectField("left untouched: the playhead's own millisecond",
                TimeFormatter.frameTimeFromField(filled, filled, 5570L), 5570L);
        expectField("CONTROL: read back as text it was 70 ms early (two frames at 30 a second)",
                TimeFormatter.parseTimecodeMs(filled), 5500L);
        expectField("untouched but for a space", TimeFormatter.frameTimeFromField(" 00:05.5 ", filled, 5570L), 5570L);
        expectField("a typed time is taken as typed", TimeFormatter.frameTimeFromField("00:07.25", filled, 5570L), 7250L);
        expectField("the same tenth typed with more digits is a typed time",
                TimeFormatter.frameTimeFromField("00:05.50", filled, 5570L), 5500L);
        expectField("a typed mistake is still refused", TimeFormatter.frameTimeFromField("5:6:7:8", filled, 5570L), -1L);
        expectField("an emptied field is refused", TimeFormatter.frameTimeFromField("", filled, 5570L), -1L);
        expectField("no remembered playhead: the text decides", TimeFormatter.frameTimeFromField(filled, filled, -1L), 5500L);

        if (failures > 0) {
            System.out.println("FAIL: " + failures + " case(s)");
            System.exit(1);
        }
        System.out.println("FrameTimecodeTest: all cases pass");
    }

    private static void expect(String input, long expectedMs) {
        long got = TimeFormatter.parseTimecodeMs(input);
        if (got != expectedMs) {
            failures++;
            System.out.println("FAIL parse(\"" + input + "\") = " + got
                    + ", expected " + expectedMs);
        }
    }

    private static void expectField(String name, long got, long expected) {
        if (got != expected) {
            failures++;
            System.out.println("FAIL " + name + ": " + got + ", expected " + expected);
        }
    }

    private static void expectRejected(String input) {
        long got = TimeFormatter.parseTimecodeMs(input);
        if (got != -1L) {
            failures++;
            System.out.println("FAIL parse(\"" + input + "\") = " + got
                    + ", expected rejection (-1)");
        }
    }
}
