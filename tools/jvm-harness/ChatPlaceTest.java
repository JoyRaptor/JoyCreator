import com.fadcam.ui.lobby.arrival.ChatPlace;
import com.fadcam.ui.lobby.arrival.ChatPlace.Kind;

/**
 * TAB-1 K7: where Joybot's chat stands. A phone held upright is never touched; a wider window gets
 * a panel; the project's shape against the window's shape says which edge; the picture slides away
 * only as far as its own room allows and never shrinks. Sizes in dp: the test tablet 1480 x 924
 * sideways, 924 x 1480 upright; the Note 9 548 x 1127 at its dense setting; the Fold cover 344.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-chatplace.sh}
 */
public class ChatPlaceTest {

    private static int passed = 0, failed = 0;
    private static final float WIDE = 16f / 9f, TALL = 9f / 16f, NONE = 0f;

    public static void main(String[] args) {
        // the phone upright: nothing changes, whatever the project or the switches
        eq("Note 9 upright: the full screen", Kind.SCREEN, ChatPlace.choose(true, false, 548, 1127, WIDE, false));
        eq("Note 9 upright, tall piece: the full screen", Kind.SCREEN, ChatPlace.choose(true, false, 548, 1127, TALL, true));
        eq("Fold cover: the full screen", Kind.SCREEN, ChatPlace.choose(true, false, 344, 900, NONE, false));
        eq("phone upright with its own card switch: the card", Kind.CARD, ChatPlace.choose(true, true, 548, 1127, WIDE, false));
        // sideways: beside, right, whatever the piece
        eq("tablet sideways, 16:9: right", Kind.RIGHT, ChatPlace.choose(true, false, 1480, 924, WIDE, false));
        eq("tablet sideways, 9:16: right", Kind.RIGHT, ChatPlace.choose(true, false, 1480, 924, TALL, false));
        eq("tablet sideways, left hand: left", Kind.LEFT, ChatPlace.choose(true, false, 1480, 924, WIDE, true));
        eq("phone sideways: right", Kind.RIGHT, ChatPlace.choose(true, false, 1127, 548, WIDE, false));
        eq("small phone sideways: right", Kind.RIGHT, ChatPlace.choose(true, false, 740, 360, NONE, false));
        // upright and wide enough: the project's shape decides
        eq("tablet upright, 16:9: room below", Kind.BOTTOM, ChatPlace.choose(true, false, 924, 1480, WIDE, false));
        eq("tablet upright, square: room below", Kind.BOTTOM, ChatPlace.choose(true, false, 924, 1480, 1f, false));
        eq("tablet upright, 9:16: room beside", Kind.RIGHT, ChatPlace.choose(true, false, 924, 1480, TALL, false));
        eq("tablet upright, 9:16, left hand", Kind.LEFT, ChatPlace.choose(true, false, 924, 1480, TALL, true));
        eq("tablet upright, no project: below", Kind.BOTTOM, ChatPlace.choose(true, false, 800, 1280, NONE, false));
        // the old way stays selectable
        eq("floating card chosen, tablet", Kind.CARD, ChatPlace.choose(false, false, 1480, 924, WIDE, false));
        eq("floating card chosen, narrow sideways: full screen as before", Kind.SCREEN,
                ChatPlace.choose(false, false, 740, 360, WIDE, false));

        // where the panel stands (px at 2x: 360 dp = 720)
        rect("right: 360 dp, full height", ChatPlace.rect(Kind.RIGHT, 2960, 1848, 720), 2240, 0, 2960, 1848);
        rect("left: 360 dp, full height", ChatPlace.rect(Kind.LEFT, 2960, 1848, 720), 0, 0, 720, 1848);
        rect("bottom: full width, under half", ChatPlace.rect(Kind.BOTTOM, 1848, 2800, 720), 0, 1540, 1848, 2800);
        rect("bottom, keyboard up: never under 360 dp", ChatPlace.rect(Kind.BOTTOM, 1848, 1200, 720), 0, 480, 1848, 1200);
        rect("bottom, tiny window: all of it", ChatPlace.rect(Kind.BOTTOM, 1848, 600, 720), 0, 0, 1848, 600);
        eq("a full screen has no panel rectangle", true, ChatPlace.rect(Kind.SCREEN, 100, 100, 720) == null);
        eq("a floating card keeps its own place", true, ChatPlace.rect(Kind.CARD, 100, 100, 720) == null);

        // the picture lifts away from a panel below, as far as its room allows, never shrinks
        eq("clear of the panel: stays", 0f, ChatPlace.lift(1000f, 100f, 400f));
        eq("covered 150, 100 of room: lifts 100", -100f, ChatPlace.lift(500f, 100f, 650f));
        eq("covered 80, 100 of room: lifts 80", -80f, ChatPlace.lift(500f, 100f, 580f));
        eq("no room above: overlapped", 0f, ChatPlace.lift(500f, 0f, 650f));

        // a drawer standing on the same side moves over, beside the chat, where there is width for both
        eq("tablet sideways, drawer right, chat right: beside it", 360, ChatPlace.drawerInsetDp(Kind.RIGHT, 1, 1480));
        eq("drawer left, chat left: beside it", 360, ChatPlace.drawerInsetDp(Kind.LEFT, -1, 1480));
        eq("other sides: nothing moves", 0, ChatPlace.drawerInsetDp(Kind.RIGHT, -1, 1480));
        eq("dropping drawer: nothing moves", 0, ChatPlace.drawerInsetDp(Kind.RIGHT, 0, 1480));
        eq("too narrow for two: the chat overlaps", 0, ChatPlace.drawerInsetDp(Kind.RIGHT, 1, 780));
        eq("panel below: drawers stay", 0, ChatPlace.drawerInsetDp(Kind.BOTTOM, 1, 924));

        // K7b: a room holds the chat inside itself only as a docked panel (so the work beside it stays touchable)
        eq("panel right: in the room", true, ChatPlace.holdInRoom(Kind.RIGHT));
        eq("panel left: in the room", true, ChatPlace.holdInRoom(Kind.LEFT));
        eq("panel below: in the room", true, ChatPlace.holdInRoom(Kind.BOTTOM));
        eq("phone upright: its own screen", false, ChatPlace.holdInRoom(Kind.SCREEN));
        eq("floating card: its own screen", false, ChatPlace.holdInRoom(Kind.CARD));

        // K7b: the keyboard over a chat inside a room (the room never resizes for it)
        rect("no keyboard: unchanged", ChatPlace.aboveKeyboard(Kind.RIGHT, new int[]{1120, 0, 1480, 900}, 900, 0, 200),
                1120, 0, 1480, 900);
        rect("beside: ends above the keyboard", ChatPlace.aboveKeyboard(Kind.RIGHT, new int[]{1120, 0, 1480, 900}, 900, 400, 200),
                1120, 0, 1480, 500);
        rect("beside, tall keyboard: keeps its least height", ChatPlace.aboveKeyboard(Kind.LEFT, new int[]{0, 0, 360, 900}, 900, 800, 200),
                0, 0, 360, 200);
        rect("below: rides up over the picture", ChatPlace.aboveKeyboard(Kind.BOTTOM, new int[]{0, 1300, 924, 1800}, 1800, 600, 200),
                0, 700, 924, 1200);
        rect("below: never past the window's top", ChatPlace.aboveKeyboard(Kind.BOTTOM, new int[]{0, 1000, 924, 1800}, 1800, 1200, 200),
                0, 0, 924, 800);
        eq("no panel: null stays null", true, ChatPlace.aboveKeyboard(Kind.CARD, null, 900, 400, 200) == null);

        // K7b: in a room the panel stays out of the hidden navigation bar's strip
        rect("sideways phone, bar on the right: panel slides in, keeps its width", ChatPlace.inside(new int[]{1700, 0, 2220, 1080}, 2220, 1080, 0, 0, 95, 0),
                1605, 0, 2125, 1080);
        rect("upright tablet, bar below: panel rides above it, keeps its height", ChatPlace.inside(new int[]{0, 1400, 1800, 2560}, 1800, 2560, 0, 0, 0, 112),
                0, 1288, 1800, 2448);
        rect("bar on the left, panel on the right: unchanged", ChatPlace.inside(new int[]{1700, 0, 2220, 1080}, 2220, 1080, 95, 0, 0, 0),
                1700, 0, 2220, 1080);
        rect("panel below, bar on the right: narrows", ChatPlace.inside(new int[]{0, 600, 2220, 1080}, 2220, 1080, 0, 0, 95, 0),
                0, 600, 2125, 1080);
        eq("no panel: null stays null", true, ChatPlace.inside(null, 100, 100, 1, 1, 1, 1) == null);

        // K7b, every room: a room holding the chat makes room beside it (its tools reflow into the rest, all touchable)
        // where at least minWork is left; a panel below, or a window too narrow, overlaps as before (px, Note 9 sideways)
        rect("sideways phone, right: the room ends at the panel", ChatPlace.roomInsets(Kind.RIGHT, new int[]{1511, 0, 2220, 1080}, 2220, 1080, 720),
                0, 0, 709, 0);
        rect("right, slid in from the bar's strip: the strip too", ChatPlace.roomInsets(Kind.RIGHT, new int[]{1416, 0, 2125, 1080}, 2220, 1080, 720),
                0, 0, 804, 0);
        rect("left hand: the room starts after the panel", ChatPlace.roomInsets(Kind.LEFT, new int[]{0, 0, 709, 1080}, 2220, 1080, 720),
                709, 0, 0, 0);
        rect("too narrow to keep minWork: overlaps", ChatPlace.roomInsets(Kind.RIGHT, new int[]{291, 0, 1000, 1080}, 1000, 1080, 720),
                0, 0, 0, 0);
        rect("left, too narrow: overlaps", ChatPlace.roomInsets(Kind.LEFT, new int[]{0, 0, 709, 1080}, 1300, 1080, 720),
                0, 0, 0, 0);
        rect("panel below: overlaps (the picture is never squeezed)", ChatPlace.roomInsets(Kind.BOTTOM, new int[]{0, 1540, 1848, 2800}, 1848, 2800, 720),
                0, 0, 0, 0);
        rect("no panel: nothing", ChatPlace.roomInsets(Kind.CARD, null, 1848, 2800, 720), 0, 0, 0, 0);
        rect("panel past the room's edge: never negative", ChatPlace.roomInsets(Kind.RIGHT, new int[]{2300, 0, 2400, 1080}, 2220, 1080, 720),
                0, 0, 0, 0);
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void eq(String what, Object want, Object got) {
        if (want.equals(got)) { passed++; return; }
        failed++;
        System.out.println("FAIL " + what + ": wanted " + want + ", got " + got);
    }

    private static void rect(String what, int[] got, int l, int t, int r, int b) {
        eq(what, java.util.Arrays.toString(new int[]{l, t, r, b}), java.util.Arrays.toString(got));
    }
}
