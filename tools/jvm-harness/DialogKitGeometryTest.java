import com.fadcam.ui.dialogkit.DialogGeometry;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * UI-DIALOGS kit arithmetic (spec §K): the gap across a slanted seam is the same at every lean, Joybot never sits
 * in front of words or buttons on any screen, the one row beside him moves in 34 dp, the long-label rule, and
 * where the card sits on each screen shape.
 *
 * Each block also runs a deliberately wrong version (the page's first guesses) and checks the test catches it, so a
 * pass means something (house rule: a test must fail on the fault first).
 *
 * Run: bash tools/jvm-harness/run-dialogkit.sh
 */
public class DialogKitGeometryTest {

    static int fails = 0, checks = 0;

    static void check(boolean c, String n) {
        checks++;
        if (!c) { fails++; System.out.println("FAIL  " + n); }
    }

    static boolean near(float a, float b) { return Math.abs(a - b) < 0.01f; }

    static boolean bodyHangOk(float s) {
        float[] b = DialogGeometry.body(DialogGeometry.cornerCell(s));
        for (float base : new float[] {10f, 16f, 44f}) if (b[3] > Math.max(base, DialogGeometry.cornerHang(s))) return false;
        return true;
    }

    public static void main(String[] args) {
        // ── 1. The gap across a seam is 10 dp at every lean and height ───────
        for (float h : new float[] {32f, 36f, 42f, 56f}) {
            for (float lean = 0f; lean <= 30f; lean += 0.5f) {
                float ov = DialogGeometry.seamOverlap(h, lean, DialogGeometry.GAP);
                float gap = DialogGeometry.gapAcrossSeam(h, lean, ov);
                check(near(gap, DialogGeometry.GAP), "gap at h=" + h + " lean=" + lean + " is " + gap);
            }
        }
        // His pick: 42 dp buttons, 14 dp lean. Overlap = 14 − 10 × √(42² + 14²) / 42 ≈ 3.459 dp.
        check(near(DialogGeometry.seamOverlap(42f, 14f, 10f), 3.4592f), "overlap at the owner's picks");
        // Positive control: a gap measured flat (horizontal) instead of across the seam drifts with the lean.
        float flatGapAt30 = DialogGeometry.gapAcrossSeam(42f, 30f, 30f - 10f);
        check(!near(flatGapAt30, 10f), "a horizontally measured gap is caught (got " + flatGapAt30 + ")");

        // ── 2. Joybot never covers words or buttons (corner seat) ───────────
        float s = DialogGeometry.JOYBOT;
        for (float cardW : new float[] {280f, 336f, 360f, 420f, 440f}) {
            float[] body = DialogGeometry.body(DialogGeometry.cornerCell(s));
            float rowInset = DialogGeometry.cornerRowInset(s);
            float rowTop = DialogGeometry.CARD_PAD + DialogGeometry.BUTTON_H;
            // Card coordinates: x right from the card's left, y DOWN from the card's bottom (negative = up).
            float[] row = {DialogGeometry.CARD_PAD + rowInset, -rowTop, cardW - DialogGeometry.CARD_PAD, -DialogGeometry.CARD_PAD};
            check(!DialogGeometry.overlaps(body, row), "corner: buttons clear of him at card " + cardW);
            float lift = DialogGeometry.cornerWordsLift(s, rowTop);
            float wordsBottom = -(rowTop + DialogGeometry.BODY_GAP + lift);
            float[] words = {DialogGeometry.CARD_PAD, wordsBottom - 60f, cardW - DialogGeometry.CARD_PAD, wordsBottom};
            check(!DialogGeometry.overlaps(body, words), "corner: words clear of him at card " + cardW);
            // No buttons at all (a notice that only closes with X): the words still clear him.
            float rowTop0 = DialogGeometry.CARD_PAD;
            float lift0 = DialogGeometry.cornerWordsLift(s, rowTop0);
            float wb0 = -(rowTop0 + DialogGeometry.BODY_GAP + lift0);   // JoyDialog keeps the gap in the corner seat
            check(!DialogGeometry.overlaps(body, new float[] {DialogGeometry.CARD_PAD, wb0 - 60f, cardW - DialogGeometry.CARD_PAD, wb0}),
                    "corner: words clear without buttons at " + cardW);
            // Control (the first build's fault): dropping the gap when there are no buttons puts his head in the words.
            float wbBad = -(rowTop0 + lift0);
            check(DialogGeometry.overlaps(body, new float[] {DialogGeometry.CARD_PAD, wbBad - 60f, cardW - DialogGeometry.CARD_PAD, wbBad}),
                    "corner: the no-gap fault is caught at " + cardW);
        }
        check(bodyHangOk(s), "corner: the card sits above his thruster on every screen");
        // Positive control: with no row inset his body sits on the first button.
        float[] bodyC = DialogGeometry.body(DialogGeometry.cornerCell(s));
        float[] rowNoInset = {DialogGeometry.CARD_PAD, -(DialogGeometry.CARD_PAD + DialogGeometry.BUTTON_H), 300f, -DialogGeometry.CARD_PAD};
        check(DialogGeometry.overlaps(bodyC, rowNoInset), "a row without the inset is caught");

        // ── 3. Yes/no: he hovers under the card, never over the buttons ──────
        for (float cardW : new float[] {280f, 336f, 420f, 440f}) {
            float[] body = DialogGeometry.bodyUnder(DialogGeometry.underCell(s, cardW));
            float[] buttons = {0f, -(DialogGeometry.CARD_PAD + DialogGeometry.BUTTON_H), cardW, -DialogGeometry.CARD_PAD};
            check(!DialogGeometry.overlaps(body, buttons), "under: clear of the buttons at " + cardW);
            check(body[3] <= DialogGeometry.underRise(s), "under: the card rose enough at " + cardW + " (body bottom " + body[3] + ")");
            check(near((body[0] + body[2]) / 2f, cardW / 2f), "under: centred on the joint at " + cardW);
        }
        // Positive control: the first build's seat (top .1 s above the card's bottom) with his measured head is in the buttons.
        float[] firstSeat = DialogGeometry.bodyUnder(new float[] {100f, -0.45f * s, 100f + s, 0.55f * s});
        check(DialogGeometry.overlaps(firstSeat, new float[] {0f, -56f, 360f, -14f}), "a seat too high is caught");
        // so the menu step re-measures against his real envelope.)
        // ── 4. The row beside him moves in 34 dp; the others stay ────────────
        check(near(DialogGeometry.rowIconStart(true) - DialogGeometry.rowIconStart(false), 34f), "delete row moves 34 dp");
        check(near(DialogGeometry.rowIconStart(false), 12f), "other rows keep 12 dp");
        // Menu Joybot (84 dp) in the corner: the moved-in icon clears his body's right edge on the bottom row.
        float[] menuBody = DialogGeometry.body(DialogGeometry.cornerCell(DialogGeometry.JOYBOT_MENU));
        // (Menus are drawn by a later archetype; the owner's 34 dp was judged on the page's still card. Recorded here
        // so the menu step re-measures against his real envelope: right edge = " + menuBody[2] + " dp.)
        System.out.println("note: menu Joybot envelope right edge " + menuBody[2] + " dp vs moved-in icon at " + (8f + DialogGeometry.rowIconStart(true)));
        // ── 4b. Menus in the kit (12-04): the rows beside him clear his body, whatever the number comes to ──
        float ms = DialogGeometry.JOYBOT_MENU;
        float[] mb = DialogGeometry.bodyMenu(ms);
        float wordsAt = DialogGeometry.CARD_PAD + DialogGeometry.menuWordsStart(ms);      // from the card's left
        check(wordsAt >= mb[2] + DialogGeometry.ROW_BREATH - 0.01f, "menu: beside-row words clear his body (" + wordsAt + " vs " + mb[2] + ")");
        check(DialogGeometry.menuRowIn(ms) >= DialogGeometry.DELETE_IN - 0.01f, "menu: never less than the owner's 34 dp");
        // the bottom row (14 dp up from the card's bottom, 44 tall) is beside him; a row wholly above his head is not
        float bottomRowTop = DialogGeometry.CARD_PAD + DialogGeometry.ROW_H;
        check(DialogGeometry.CARD_PAD < DialogGeometry.menuReachUp(ms), "menu: the bottom row is beside him");
        check(bottomRowTop + DialogGeometry.ROW_GAP > DialogGeometry.menuReachUp(ms), "menu: only the bottom row is beside him (measured 12-04)");
        // Positive control: the page's 34 dp alone, against this envelope, is caught when it does not clear him.
        float pageWords = DialogGeometry.CARD_PAD + 12f + DialogGeometry.DELETE_IN;
        float[] pageRow = {pageWords, -bottomRowTop, 300f, -DialogGeometry.CARD_PAD};
        float[] clearRow = {wordsAt, -bottomRowTop, 300f, -DialogGeometry.CARD_PAD};
        check(!DialogGeometry.overlaps(mb, clearRow), "menu: moved-in words clear of his body");
        check(pageWords >= mb[2] || DialogGeometry.overlaps(mb, pageRow), "positive control: 34 dp under his reach is caught");
        System.out.println("note: menu move-in " + DialogGeometry.menuRowIn(ms) + " dp (owner's page 34); his reach up " + DialogGeometry.menuReachUp(ms) + " dp");

        // ── 5. Long labels: fit, shrink, then stack ──────────────────────────
        float h = DialogGeometry.BUTTON_H, lean = DialogGeometry.LEAN, gap = DialogGeometry.GAP;
        check(DialogGeometry.fit(new float[] {20f, 40f}, new float[] {17f, 34f}, 300f, h, lean, gap) == DialogGeometry.RowFit.FITS, "short labels fit");
        float[] w14 = {120f, 140f}, w12 = {100f, 118f};
        float room = DialogGeometry.rowWidth(w12, h, lean, gap) + 1f;
        check(DialogGeometry.fit(w14, w12, room, h, lean, gap) == DialogGeometry.RowFit.SHRINK, "long labels shrink first");
        check(DialogGeometry.fit(w14, w12, room - 2f, h, lean, gap) == DialogGeometry.RowFit.STACK, "then stack");
        check(near(DialogGeometry.buttonWidth(10f, lean, false), DialogGeometry.BUTTON_MIN_W), "a short label keeps the minimum width");
        check(near(DialogGeometry.buttonWidth(100f, lean, false), 100f + 2f * (lean + 8f)), "padding is lean + 8 each side");

        // ── 6. The card on each screen shape (§K) ────────────────────────────
        float[] up = DialogGeometry.cardPlacement(360f, 780f);
        check(near(up[0], 12f) && near(up[1], 336f) && near(up[2], 16f), "phone upright: full width, 12 dp sides, 16 dp up");
        float[] side = DialogGeometry.cardPlacement(780f, 360f);
        check(near(side[1], 420f) && near(side[2], 10f) && near(side[0], 180f), "phone sideways: 420 wide, 10 dp up, centred");
        float[] tab = DialogGeometry.cardPlacement(800f, 1280f);
        check(near(tab[1], 440f) && near(tab[2], 44f) && near(tab[0], 180f), "tablet upright: 440 wide, 44 dp up");
        float[] tabSide = DialogGeometry.cardPlacement(1280f, 800f);
        check(near(tabSide[1], 440f) && near(tabSide[2], 44f), "tablet sideways: 440 wide, 44 dp up");

        // ── 7. Kinds: yes/no never has an X; a guess from the buttons ────────
        check(!DialogKind.YES_NO.xWhenAlone && DialogKind.YES_NO.seat == DialogKind.Seat.UNDER, "yes/no: no X, Joybot under");
        check(DialogKind.YES_NO.arrival == DialogKind.Arrival.POP, "yes/no pops (never a hop on a centred Joybot)");
        check(DialogKind.guess(true, true, true, false, false) == DialogKind.DELETE, "danger builder guesses delete");
        check(DialogKind.guess(false, true, true, false, false) == DialogKind.YES_NO, "two buttons guess yes/no");
        check(DialogKind.guess(false, true, true, true, false) == DialogKind.FORK, "three buttons guess a fork");
        check(DialogKind.guess(false, true, true, false, true) == DialogKind.NAME, "a typing box guesses a name");
        check(DialogKind.guess(false, true, false, false, false) == DialogKind.NOTICE, "one button is a notice");
        check(!DialogKind.NOTICE.hasJoybot() && !DialogKind.SETTING_LIST.hasJoybot(), "notice and settings lists have no Joybot");
        for (DialogKind k : DialogKind.values()) {
            if (k.arrival == DialogKind.Arrival.FLY) check(k.seat == DialogKind.Seat.CORNER, k + ": a flight lands in the corner");
            if (k.hasJoybot()) check(k.act != null && !k.act.isEmpty(), k + ": has an act");
        }

        // Typing: Android pans a window to the cursor before we measure (cloud emulator, 12-08: the watch-screen
        // rename sheet, 3 of 3 first opens). A view that reads as 384 px higher is not 384 px less covered.
        check(DialogGeometry.coveredPx(0, 0, 0, 2220, 1568) == 652, "keyboard cover, window at rest");
        check(DialogGeometry.coveredPx(-384, -384, 0, 2220, 1568) == 652, "keyboard cover ignores the pan");
        check(DialogGeometry.coveredPx(47, 47, 47, 2078, 1568) == 557, "keyboard cover, window below the status bar");
        check(DialogGeometry.coveredPx(-337, -337, 47, 2078, 1568) == 557, "pan ignored below the status bar too");
        check(DialogGeometry.coveredPx(0, 0, 0, 1500, 1568) == 0, "nothing covered, nothing reported");
        System.out.println((fails == 0 ? "OK  " : "FAILED  ") + (checks - fails) + "/" + checks + " checks");
        if (fails > 0) System.exit(1);
    }
}
