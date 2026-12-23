package cc.joycreator.joybrush.core.select

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * G9 (owner report 12-04): paint selections move, copy, delete and paste. A tiny fake layer of premultiplied tiles
 * stands in for the engine; every placement is written back to it as the caller (the canvas) would.
 */
class PaintFloatTest {

    private val S = Tiles.SIZE
    private val red = intArrayOf(255, 0, 0, 255)
    private val blue = intArrayOf(0, 0, 255, 255)

    private fun fd(a: Int, b: Int): Int { val q = a / b; return if ((a % b != 0) && ((a < 0) != (b < 0))) q - 1 else q }

    /** The layer: tile key -> bytes. */
    private val layer = HashMap<Long, ByteArray>()

    private fun paint(x0: Int, y0: Int, w: Int, h: Int, rgba: IntArray) {
        for (y in y0 until y0 + h) for (x in x0 until x0 + w) {
            val k = Tiles.key(fd(x, S), fd(y, S))
            val t = layer.getOrPut(k) { ByteArray(S * S * 4) }
            val i = ((y - fd(y, S) * S) * S + (x - fd(x, S) * S)) * 4
            for (c in 0 until 4) t[i + c] = rgba[c].toByte()
        }
    }

    private fun at(x: Int, y: Int): List<Int> {
        val t = layer[Tiles.key(fd(x, S), fd(y, S))] ?: return listOf(0, 0, 0, 0)
        val i = ((y - fd(y, S) * S) * S + (x - fd(x, S) * S)) * 4
        return (0 until 4).map { t[i + it].toInt() and 0xFF }
    }

    private fun write(changes: Map<Long, ByteArray?>) {
        for ((k, v) in changes) if (v == null) layer.remove(k) else layer[k] = v.copyOf()
    }

    private val read: (Long) -> ByteArray? = { layer[it]?.copyOf() }

    private fun lift(r: RectPx, keep: Boolean = false): PaintFloat {
        val l = PaintFloat.lift(SelectionMask.rect(r), keep, read)
        assertTrue(l is PaintFloat.Lifted.Ok, "lift refused: ${(l as? PaintFloat.Lifted.Refused)?.reason}")
        return l.float
    }

    private fun place(f: PaintFloat, h: Homography) {
        val p = f.plan(h, read)
        assertTrue(p is PaintFloat.Plan.Changes, "placement refused: ${(p as? PaintFloat.Plan.Refused)?.reason}")
        write(p.changes)
        f.accept(p)
    }

    // ── EVD-o: a whole photo (80 tiles brought in; a photo page up to 140) lifts, moves and bends ──

    /** A photo page: 3344 x 2508 (the 8.4 MP page cap) painted solid, tile by tile; a blue mark at (100, 100). */
    private fun photoPage(w: Int = 3344, h: Int = 2508) {
        val solid = ByteArray(S * S * 4).also { t -> for (i in 0 until S * S) { t[i * 4] = 200.toByte(); t[i * 4 + 1] = 120.toByte(); t[i * 4 + 3] = 255.toByte() } }
        for (ty in 0 until (h + S - 1) / S) for (tx in 0 until (w + S - 1) / S) layer[Tiles.key(tx, ty)] = solid.copyOf()
        paint(96, 96, 8, 8, blue)
    }

    @Test fun aWholePhotoPageLiftsMovesAndBends() {
        photoPage()
        assertEquals(140, layer.size, "a photo page is 140 tiles")
        val f = lift(RectPx(0, 0, 3344, 2508))
        place(f, Homography.translate(40.0, 30.0))
        assertEquals(listOf(0, 0, 255, 255), at(141, 131), "the mark moved with the photo")
        assertEquals(listOf(0, 0, 0, 0), at(20, 10), "the corner it left is empty")
        // a bend of the whole photo (the middle dot pulled down a little) is one change too
        bend(f, box(40.0, 30.0, 3384.0, 2538.0), middle(0.0, 0.05))
        assertEquals(255, at(1712, 1400)[3], "the middle is still paint after the bend")
    }

    @Test fun theBiggestPhotoPageWithAMarginLiftsAndMoves() {
        photoPage(4096, 4096)
        assertEquals(256, layer.size)
        val l = PaintFloat.lift(SelectionMask.rect(RectPx(-100, -100, 4296, 4296)), false, read)
        assertTrue(l is PaintFloat.Lifted.Ok, "refused: ${(l as? PaintFloat.Lifted.Refused)?.reason}")
        place(l.float, Homography.translate(64.0, 32.0))
        assertEquals(listOf(0, 0, 255, 255), at(165, 133), "the mark moved with the page")
    }

    @Test fun aLoopRoundAWholePageWithMarginStillLifts() {
        photoPage()
        val l = PaintFloat.lift(SelectionMask.rect(RectPx(-200, -200, 3744, 2908)), false, read)
        assertTrue(l is PaintFloat.Lifted.Ok, "refused: ${(l as? PaintFloat.Lifted.Refused)?.reason}")
    }

    // ── EVD-g: Bend (the Select box's 3x3 net) warps paint too ──

    private fun box(x0: Double, y0: Double, x1: Double, y1: Double) = listOf(Pt(x0, y0), Pt(x1, y0), Pt(x1, y1), Pt(x0, y1))

    /** The net with only the middle dot dragged by ([du], [dv]) box sizes. */
    private fun middle(du: Double, dv: Double) = DoubleArray(LineBend.HANDLES * 2).also { it[8] = du; it[9] = dv }

    private fun bend(f: PaintFloat, quad: List<Pt>, nudges: DoubleArray): PaintFloat.Plan.Changes {
        val map = LineBend.mapper(quad, nudges)
        assertTrue(map != null, "a box with an inside has a bend map")
        val p = f.planBend(map!!, read)
        assertTrue(p is PaintFloat.Plan.Changes, "bend refused: ${(p as? PaintFloat.Plan.Refused)?.reason}")
        write(p.changes)
        f.accept(p)
        return p
    }

    /** A 20 px blob in the middle of a 200 px box and a mark in two corners. */
    private fun blobAndCorners() {
        paint(90, 90, 20, 20, red)
        paint(0, 0, 6, 6, blue)
        paint(194, 194, 6, 6, blue)
    }

    @Test fun bendingTheMiddleDotMovesThePaintUnderItAndKeepsTheCorners() {
        blobAndCorners()
        val f = lift(RectPx(0, 0, 200, 200))
        bend(f, box(0.0, 0.0, 200.0, 200.0), middle(0.25, 0.0))   // the middle 50 px to the right
        assertEquals(red.toList(), at(150, 100), "the blob went where the middle dot went")
        assertEquals(listOf(0, 0, 0, 0), at(100, 100), "and left its old place")
        assertEquals(blue.toList(), at(2, 2), "a corner the net leaves alone stays")
        assertEquals(blue.toList(), at(197, 197), "so does the opposite corner")
    }

    @Test fun aFlatNetChangesNothing() {
        paint(20, 20, 30, 30, red)
        val f = lift(RectPx(10, 10, 50, 50))
        val before = layer.mapValues { it.value.copyOf() }
        val p = bend(f, box(10.0, 10.0, 60.0, 60.0), DoubleArray(LineBend.HANDLES * 2))
        assertTrue(p.changes.isEmpty(), "a flat bend writes nothing")
        for ((k, v) in before) assertTrue(v.contentEquals(layer[k]), "tile $k unchanged")
    }

    @Test fun aBendIsOneWriteAndTheBentPaintIsTheNewFloat() {
        blobAndCorners()
        val f = lift(RectPx(0, 0, 200, 200))
        val p = bend(f, box(0.0, 0.0, 200.0, 200.0), middle(0.0, 0.25))
        assertTrue(p.changes.isNotEmpty())
        assertEquals(red.toList(), at(100, 150), "the blob went down")
        assertEquals(Homography.IDENTITY.m.toList(), f.placed.m.toList(), "the bend is baked: nothing left to place")
        // a later move starts from the bent paint, not from the paint as it was lifted
        place(f, Homography.translate(300.0, 0.0))
        assertEquals(red.toList(), at(400, 150), "the bent blob moved")
        assertEquals(listOf(0, 0, 0, 0), at(100, 150), "and left its bent place")
        assertEquals(listOf(0, 0, 0, 0), at(400, 100), "not from where it was lifted")
        assertTrue(f.coverNow().coverage(400, 150) > 0, "the coverage moved with it")
    }

    @Test fun deletingAfterABendPutsBackTheLayerWithoutThePaint() {
        blobAndCorners()
        paint(300, 300, 10, 10, blue)
        val f = lift(RectPx(0, 0, 200, 200))
        bend(f, box(0.0, 0.0, 200.0, 200.0), middle(0.25, 0.25))
        write(f.clear(read)); f.cleared()
        assertEquals(listOf(0, 0, 0, 0), at(100, 100))
        assertEquals(listOf(0, 0, 0, 0), at(150, 150))
        assertEquals(listOf(0, 0, 0, 0), at(2, 2))
        assertEquals(blue.toList(), at(305, 305), "other paint untouched")
    }

    // ── EVD-c: Adjust colour works on paint (and pictures, and a whole layer's paint) ──

    @Test fun recolouringPaintShiftsItsHueWhereItIsAndKeepsItsEdges() {
        paint(20, 20, 10, 10, red)
        paint(40, 20, 10, 10, intArrayOf(128, 0, 0, 128))   // half-transparent red, premultiplied
        val f = lift(RectPx(10, 10, 50, 30))
        val p = f.planRecolour(120f, 1f, 1f, read)
        assertTrue(p is PaintFloat.Plan.Changes)
        write(p.changes); f.accept(p)
        assertEquals(listOf(0, 255, 0, 255), at(25, 25), "red turned green")
        assertEquals(listOf(0, 128, 0, 128), at(45, 25), "half-transparent red turned half-transparent green")
        assertEquals(listOf(0, 0, 0, 0), at(35, 25), "paper stays paper")
    }

    @Test fun aRecolourIsOneWriteAndMovesCarryTheNewColour() {
        paint(20, 20, 10, 10, red)
        val f = lift(RectPx(10, 10, 30, 30))
        place(f, Homography.translate(100.0, 0.0))
        val p = f.planRecolour(240f, 1f, 1f, read)
        assertTrue(p is PaintFloat.Plan.Changes)
        write(p.changes); f.accept(p)
        assertEquals(blue.toList(), at(125, 25), "recoloured where it is now")
        place(f, Homography.translate(0.0, 100.0))
        assertEquals(blue.toList(), at(25, 125), "the next move carries the new colour")
        assertEquals(listOf(0, 0, 0, 0), at(125, 25))
        write(f.clear(read)); f.cleared()
        assertEquals(listOf(0, 0, 0, 0), at(25, 125), "Delete still restores what was under it")
    }

    @Test fun photoAdjustmentsChangeTheFloatAndMovesCarryThem() {
        paint(20, 20, 10, 10, intArrayOf(100, 100, 100, 255))
        paint(30, 20, 10, 10, intArrayOf(160, 160, 160, 255))
        val f = lift(RectPx(10, 10, 40, 30))
        val p = f.planAdjust(ColourAdjust(contrast = 1.6f), read)
        assertTrue(p is PaintFloat.Plan.Changes)
        write(p.changes); f.accept(p)
        assertTrue(at(25, 25)[0] < 100 - 10, "contrast: the dark grey darker, was 100, now ${at(25, 25)}")
        assertTrue(at(35, 25)[0] > 160 + 10, "contrast: the light grey lighter, was 160, now ${at(35, 25)}")
        val warm = f.planAdjust(ColourAdjust(temperature = 1f), read)
        assertTrue(warm is PaintFloat.Plan.Changes)
        write(warm.changes); f.accept(warm)
        val w = at(35, 25)
        assertTrue(w[0] > w[2] + 20, "warmer: red above blue, was grey, now $w")
        assertEquals(255, w[3], "alpha kept")
        place(f, Homography.translate(0.0, 100.0))
        assertEquals(w, at(35, 125), "the next move carries the adjusted colour")
        assertEquals(listOf(0, 0, 0, 0), at(35, 25))
    }

    @Test fun aNeutralRecolourWritesNothing() {
        paint(20, 20, 10, 10, red)
        val f = lift(RectPx(10, 10, 30, 30))
        val p = f.planRecolour(0f, 1f, 1f, read)
        assertTrue(p is PaintFloat.Plan.Changes && p.changes.isEmpty())
    }

    @Test fun movingPaintTakesItAwayFromWhereItWasAndPutsItWhereTheBoxWent() {
        paint(20, 20, 10, 10, red)
        val f = lift(RectPx(10, 10, 30, 30))
        place(f, Homography.translate(100.0, 0.0))
        assertEquals(listOf(0, 0, 0, 0), at(25, 25), "the old place is empty")
        assertEquals(red.toList(), at(125, 25), "the paint arrived")
        assertEquals(listOf(0, 0, 0, 0), at(131, 25), "nothing spilled past it")
    }

    @Test fun aMoveAcrossATileEdgeWritesBothTiles() {
        paint(240, 20, 10, 10, red)
        val f = lift(RectPx(235, 15, 20, 20))
        place(f, Homography.translate(10.0, 0.0))   // 240..249 -> 250..259: across the edge at 256
        assertEquals(red.toList(), at(252, 25))
        assertEquals(red.toList(), at(258, 25))
        assertEquals(listOf(0, 0, 0, 0), at(245, 25))
        assertEquals(listOf(0, 0, 0, 0), at(261, 25))
    }

    @Test fun movingOverOtherPaintAndAwayAgainLeavesThatPaintAsItWas() {
        paint(20, 20, 10, 10, red)
        paint(120, 20, 10, 10, blue)
        val f = lift(RectPx(10, 10, 30, 30))
        place(f, Homography.translate(100.0, 0.0))
        assertEquals(red.toList(), at(125, 25), "on top while it sits there")
        place(f, Homography.translate(200.0, 0.0))
        assertEquals(blue.toList(), at(125, 25), "the blue under it comes back untouched")
        assertEquals(red.toList(), at(225, 25))
        assertEquals(listOf(0, 0, 0, 0), at(25, 25))
    }

    @Test fun backToWhereItStartedChangesNothing() {
        paint(20, 20, 10, 10, red)
        val before = layer.mapValues { it.value.copyOf() }
        val f = lift(RectPx(10, 10, 30, 30))
        place(f, Homography.translate(50.0, 0.0))
        place(f, Homography.IDENTITY)
        assertEquals(before.keys, layer.keys)
        for (k in before.keys) assertTrue(before.getValue(k).contentEquals(layer.getValue(k)))
        val p = f.plan(Homography.IDENTITY, read)
        assertTrue(p is PaintFloat.Plan.Changes && p.changes.isEmpty(), "a placement where it already is writes nothing")
    }

    @Test fun duplicateLeavesTheOriginalAndPlacesACopy() {
        paint(20, 20, 10, 10, red)
        val f = lift(RectPx(10, 10, 30, 30), keep = true)
        assertTrue(f.written.isEmpty(), "the copy is not in the layer until it is placed")
        place(f, Homography.translate(16.0, 16.0))
        assertEquals(red.toList(), at(22, 22), "the original stays")
        assertEquals(red.toList(), at(44, 44), "the copy landed")
    }

    @Test fun deleteClearsThePaintWhereItIsNow() {
        paint(20, 20, 10, 10, red)
        paint(5, 5, 3, 3, blue) // outside the loop
        val f = lift(RectPx(10, 10, 30, 30))
        place(f, Homography.translate(30.0, 0.0))
        write(f.clear(read)); f.cleared()
        assertEquals(listOf(0, 0, 0, 0), at(55, 25))
        assertEquals(listOf(0, 0, 0, 0), at(25, 25))
        assertEquals(blue.toList(), at(6, 6), "paint outside the selection is not touched")
    }

    @Test fun aSoftEdgeLiftsOnlyItsShareAndTheRestStays() {
        paint(0, 0, 4, 1, red)
        // Half coverage on the whole tile: half the paint moves, half stays.
        val half = SelectionMask.fromMask(4, 1, ByteArray(4) { 128.toByte() }, 0, 0)
        val l = PaintFloat.lift(half, false, read) as PaintFloat.Lifted.Ok
        val p = l.float.plan(Homography.translate(10.0, 0.0), read) as PaintFloat.Plan.Changes
        write(p.changes); l.float.accept(p)
        assertEquals(127, at(1, 0)[3], "what stayed")
        assertEquals(128, at(11, 0)[3], "what moved")
    }

    @Test fun nothingToLiftIsSaidInWords() {
        val l = PaintFloat.lift(SelectionMask.rect(RectPx(0, 0, 10, 10)), false, read)
        assertTrue(l is PaintFloat.Lifted.Refused)
        assertEquals(PaintFloat.NO_PAINT, l.reason)
    }

    @Test fun aHugeScaleIsRefusedBeforeAnythingIsAllocated() {
        paint(0, 0, 10, 10, red)
        val f = lift(RectPx(0, 0, 10, 10))
        val p = f.plan(Homography.scale(40.0, 40.0, cc.joycreator.joybrush.core.shape.Pt(0.0, 0.0)), read)
        assertTrue(p is PaintFloat.Plan.Refused)
        assertEquals(PaintFloat.TOO_LARGE, p.reason)
    }

    @Test fun pasteLandsOnALayerWithoutTakingAnythingAway() {
        paint(20, 20, 10, 10, red)
        val f = lift(RectPx(10, 10, 30, 30), keep = true)
        val copied = f.paintNow()
        val cover = f.coverNow()
        // Paste into an empty spot of the same layer, 300 px right.
        val pasted = PaintFloat.pasted(copied, cover, Homography.translate(300.0, 0.0)) as PaintFloat.Lifted.Ok
        place(pasted.float, Homography.IDENTITY)
        assertEquals(red.toList(), at(325, 25))
        assertEquals(red.toList(), at(25, 25), "the original is untouched")
        assertFalse(pasted.float.written.isEmpty())
        assertEquals(255, pasted.float.coverNow().coverage(325, 25), "the pasted selection's coverage is where it landed")
    }

    @Test fun theCoverFollowsTheMove() {
        paint(20, 20, 10, 10, red)
        val f = lift(RectPx(10, 10, 30, 30))
        place(f, Homography.translate(100.0, 0.0))
        val c = f.coverNow()
        assertEquals(255, c.coverage(115, 15))
        assertEquals(0, c.coverage(15, 15))
        assertNull(f.shownInstead()[Tiles.key(5, 5)])
    }

    /** Edge hunt 12-23: a paste or a drag by a part of a pixel softened words and paint; a plain move keeps every pixel. */
    @Test
    fun aMoveByAPartOfAPixelKeepsPaintSharp() {
        paint(10, 10, 9, 9, red)
        val f = lift(RectPx(0, 0, 40, 40))
        place(f, Homography.translate(30.4, 7.7))
        assertEquals(red.toList(), at(40, 18)); assertEquals(red.toList(), at(48, 26))
        assertEquals(listOf(0, 0, 0, 0), at(39, 18)); assertEquals(listOf(0, 0, 0, 0), at(49, 18)); assertEquals(listOf(0, 0, 0, 0), at(40, 17))
        val pasted = PaintFloat.pasted(f.paintNow(), f.coverNow(), Homography.translate(0.5, 0.25)) as PaintFloat.Lifted.Ok
        assertTrue(pasted.float.floatingTiles.values.all { t -> (0 until t.size / 4).all { t[it * 4 + 3].toInt() == 0 || t[it * 4 + 3].toInt() == -1 } })
    }
}
