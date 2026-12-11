import com.fadcam.ui.faditor.tools.DrawerPlace;
import com.fadcam.ui.faditor.tools.DrawerPlace.Place;
import com.fadcam.vislab.room.RoomPlace;
import com.fadcam.vislab.room.RoomPlace.Plan;

/**
 * TAB-1, VisLab on wide windows: the owner's Studio rules (11-15) applied to the visualiser room. A phone held upright
 * keeps the phone drawer exactly. A wider window never draws the look smaller: the drawer stands beside it (Editing
 * desk or Tall column, the same switches as Studio) or along the bottom, as the window's shape decides, and the
 * see-through drawer overlaps. Joybot's chat is the second panel beside it.
 *
 * <p>Sizes here are dp with density 1: the cloud tablet 1280 x 900 sideways, the Note 9 548 x 1127 at the owner's
 * dense setting. Top bar row ends at 60, the look strip is 90 tall.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-vislabplace.sh}
 */
public class VisLabPlaceTest {

    private static int passed = 0, failed = 0;
    private static final String A = DrawerPlace.AUTO, D = DrawerPlace.DROP, B = DrawerPlace.BESIDE;

    private static Plan plan(boolean open, String mode, boolean column, boolean left, int w, int h, int chatL, int chatR) {
        return RoomPlace.plan(open, mode, column, left, w, h, 1f, 60, 90, chatL, chatR, 0, 0);
    }

    public static void main(String[] args) {
        // ── the Note 9 upright: nothing changes, whatever the switches say ──
        Plan p = plan(true, B, true, true, 548, 1127, 0, 0);
        truth("Note 9: no layout switches", !p.wide);
        eq("Note 9: along the bottom", Place.DROP, p.place);
        truth("Note 9: the picture shrinks above the drawer, as drawn", p.shrink);
        truth("Note 9: the looks step aside", !p.keepStrip);
        eq("Note 9: drawer 55% of the height", 620, p.panelHeight);
        eq("Note 9: drawer at the bottom", 507, p.panelTop);
        eq("Note 9: drawer full width", 548, p.panelWidth);
        eq("Note 9: sources keep the whole top bar", 0, p.sourcesMax);

        // ── a tablet sideways: the editing desk ──
        p = plan(true, A, false, false, 1280, 900, 0, 0);
        truth("tablet sideways: switches offered", p.wide);
        eq("tablet sideways: editing desk", Place.DESK, p.place);
        eq("desk: on the right", 1, p.edge);
        truth("desk: the picture never shrinks", !p.shrink);
        truth("desk: the looks stay in use", p.keepStrip);
        eq("desk: 360 wide", 360, p.panelWidth);
        eq("desk: at the right edge", 920, p.panelLeft);
        eq("desk: under the top bar", 60, p.panelTop);
        eq("desk: down to the look strip", 750, p.panelHeight);
        eq("desk: the strip keeps the full width", 0, p.stripRight);
        eq("desk: the top bar keeps the full width", 0, p.topRight);
        eq("desk: the sources stop at the panel", 360, p.sourcesRight);
        eq("wide window: the sources are not stretched across it", RoomPlace.SOURCES_DP, p.sourcesMax);

        // ── the tall column ──
        p = plan(true, A, true, false, 1280, 900, 0, 0);
        eq("column: tall column", Place.COLUMN, p.place);
        eq("column: from the very top", 0, p.panelTop);
        eq("column: the full height", 900, p.panelHeight);
        eq("column: the strip sits under the picture only", 360, p.stripRight);
        eq("column: the top bar stops at the panel", 360, p.topRight);
        eq("column: nothing extra for the sources", 0, p.sourcesRight);
        truth("column: the picture never shrinks", !p.shrink);

        // ── left hands ──
        p = plan(true, A, false, true, 1280, 900, 0, 0);
        eq("left desk: on the left", -1, p.edge);
        eq("left desk: at the left edge", 0, p.panelLeft);
        eq("left desk: the sources stop at the panel", 360, p.sourcesLeft);
        p = plan(true, A, true, true, 1280, 900, 0, 0);
        eq("left column: the strip moves right of it", 360, p.stripLeft);

        // ── a tablet upright: the room is below ──
        p = plan(true, A, false, false, 900, 1280, 0, 0);
        eq("tablet upright: along the bottom", Place.DROP, p.place);
        truth("tablet upright: the picture never shrinks", !p.shrink);
        eq("tablet upright: 45% of the height", 576, p.panelHeight);
        eq("tablet upright: at the bottom", 704, p.panelTop);
        eq("tablet upright: not stretched across", RoomPlace.BOTTOM_WIDE_DP, p.panelWidth);
        eq("tablet upright: centred", 130, p.panelLeft);
        truth("tablet upright: the drawer covers the looks, so they step aside", !p.keepStrip);
        eq("tablet upright, Always beside: desk", Place.DESK, plan(true, B, false, false, 900, 1280, 0, 0).place);
        eq("tablet sideways, Always drop down", Place.DROP, plan(true, D, false, false, 1280, 900, 0, 0).place);
        truth("tablet sideways, dropped: still never shrinks", !plan(true, D, false, false, 1280, 900, 0, 0).shrink);

        // ── split screen and the phone sideways: the window decides ──
        p = plan(true, A, false, false, 700, 900, 0, 0);
        eq("half a tablet: along the bottom", Place.DROP, p.place);
        eq("half a tablet: centred", 30, p.panelLeft);
        p = plan(true, A, false, false, 700, 500, 0, 0);
        eq("a small wide window, automatic: along the bottom", Place.DROP, p.place);
        eq("short window: a usable drawer, and the look still seen over it", 310, p.panelHeight);
        eq("Note 9 sideways: beside", Place.DESK, plan(true, A, false, false, 1127, 548, 0, 0).place);

        // ── Joybot's chat beside: the second panel ──
        p = plan(true, A, false, false, 1280, 900, 0, 360);
        eq("chat right: the drawer moves in beside it", 560, p.panelLeft);
        eq("chat right: the strip ends at the chat", 360, p.stripRight);
        p = plan(true, A, true, false, 1280, 900, 0, 360);
        eq("chat right, column: the strip ends at both", 720, p.stripRight);
        eq("chat right, column: the top bar too", 720, p.topRight);
        p = plan(true, A, false, true, 1280, 900, 360, 0);
        eq("chat left: the drawer moves in beside it", 360, p.panelLeft);

        // ── closed: only the chat moves anything ──
        p = plan(false, A, true, false, 1280, 900, 0, 0);
        eq("closed: the strip has the full width", 0, p.stripRight);
        eq("closed: the top bar too", 0, p.topRight);
        eq("closed: the sources have no panel to stop at", 0, p.sourcesRight);
        truth("closed: the looks in use", p.keepStrip);

        // ── a system bar down the side (the phone sideways): the drawer keeps its 360 beside it ──
        p = bars(false, false, 0, 0, 0, 47);
        eq("bar right: the drawer is 360 plus the bar", 407, p.panelWidth);
        eq("bar right: still reaches the window's edge", 720, p.panelLeft);
        eq("bar right, desk: the sources stop at the panel (the bar is already clear of them)", 360, p.sourcesRight);
        p = bars(true, false, 0, 0, 0, 47);
        eq("bar right, column: the strip ends at the panel, no gap", 360, p.stripRight);
        eq("bar right, column: the top bar too", 360, p.topRight);
        p = bars(false, true, 0, 0, 47, 0);
        eq("bar left, left hand: 360 plus the bar", 407, p.panelWidth);
        eq("bar left, left hand: the sources stop at the panel", 360, p.sourcesLeft);
        eq("a bar on the other side adds nothing", 360, bars(false, true, 0, 0, 0, 47).panelWidth);
        p = bars(false, false, 0, 360, 0, 47);
        eq("bar behind the chat: the drawer beside the chat is 360", 360, p.panelWidth);
        eq("bar behind the chat: in beside it", 407, p.panelLeft);

        // ── pixels, not dp: the real emulator tablet (2560 wide at density 2) ──
        p = RoomPlace.plan(true, A, false, false, 2560, 1800, 2f, 120, 180, 0, 0, 0, 0);
        eq("density 2: 360 dp is 720 px", 720, p.panelWidth);
        eq("density 2: desk", Place.DESK, p.place);

        // ── TAB-a: an upright tablet (1800 x 2560 at density 2), Joybot's chat along the bottom (1152 px tall) ──
        p = RoomPlace.plan(true, A, false, false, 1800, 2560, 2f, 120, 180, 0, 0, 1152, 0, 0);
        eq("upright tablet: the drawer drops along the bottom", Place.DROP, p.place);
        eq("chat along the bottom: the drawer's foot is the chat's top", 2560 - 1152, p.panelTop + p.panelHeight);
        truth("chat along the bottom: the drawer stays below the top bar", p.panelTop >= 120);
        truth("chat along the bottom: the drawer keeps some height", p.panelHeight > 0);
        Plan alone = RoomPlace.plan(true, A, false, false, 1800, 2560, 2f, 120, 180, 0, 0, 0, 0);
        eq("no chat: the drawer reaches the window's foot as before", 2560, alone.panelTop + alone.panelHeight);
        p = RoomPlace.plan(true, A, false, false, 1800, 2560, 2f, 120, 180, 0, 0, 2500, 0, 0);
        truth("a chat taller than the room leaves the drawer no height, never a negative one", p.panelHeight >= 0 && p.panelTop >= 0);

        // ── the one place button (owner 12-11): a cycle drop -> desk -> column -> drop, each spot saved as one choice ──
        com.fadcam.ui.faditor.tools.DrawerSpot S;
        eq("dropped reads as DROP", com.fadcam.ui.faditor.tools.DrawerSpot.DROP, com.fadcam.ui.faditor.tools.DrawerSpot.of(false, true));
        eq("beside reads as DESK", com.fadcam.ui.faditor.tools.DrawerSpot.DESK, com.fadcam.ui.faditor.tools.DrawerSpot.of(true, false));
        eq("beside full height reads as COLUMN", com.fadcam.ui.faditor.tools.DrawerSpot.COLUMN, com.fadcam.ui.faditor.tools.DrawerSpot.of(true, true));
        S = com.fadcam.ui.faditor.tools.DrawerSpot.DROP;
        java.util.Set<com.fadcam.ui.faditor.tools.DrawerSpot> seen = new java.util.HashSet<>();
        for (int k = 0; k < 3; k++) { seen.add(S); S = S.next(); }
        eq("three taps visit every spot", 3, seen.size());
        eq("three taps come back to where they started", com.fadcam.ui.faditor.tools.DrawerSpot.DROP, S);
        for (com.fadcam.ui.faditor.tools.DrawerSpot sp : com.fadcam.ui.faditor.tools.DrawerSpot.values()) {
            Place got = DrawerPlace.choose(sp.mode(), sp.column(), 1127, 1127 - 548, 548 - 1127);
            eq("saved " + sp + " is the place the drawer then takes", sp == com.fadcam.ui.faditor.tools.DrawerSpot.DROP ? Place.DROP
                    : sp == com.fadcam.ui.faditor.tools.DrawerSpot.DESK ? Place.DESK : Place.COLUMN, got);
            eq("saved " + sp + " reads back as itself", sp, com.fadcam.ui.faditor.tools.DrawerSpot.of(got != Place.DROP, got == Place.COLUMN));
        }

        System.out.println(passed + " pass, " + failed + " fail");
        if (failed > 0) System.exit(1);
    }

    /** The Note 9 sideways, the drawer beside. */
    private static Plan bars(boolean column, boolean left, int chatL, int chatR, int barL, int barR) {
        return RoomPlace.plan(true, A, column, left, 1127, 548, 1f, 60, 90, chatL, chatR, barL, barR);
    }

    private static void eq(String what, Object want, Object got) {
        if (want.equals(got)) passed++;
        else {
            failed++;
            System.out.println("FAIL " + what + ": wanted " + want + ", got " + got);
        }
    }

    private static void truth(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL " + what);
        }
    }
}
