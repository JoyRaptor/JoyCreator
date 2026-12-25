package cc.joycreator.joybrush.android.picture

import cc.joycreator.joybrush.android.JoybotPaste
import cc.joycreator.joybrush.core.doc.RectPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PicturePlacementTest {
    @Test fun onACroppedPagePicturesGoWhereThePageIs() {
        val page = RectPx(300, -50, 600, 800)
        assertEquals(page, PicturePlacement.visibleArea(listOf(0f to -100f, 2000f to 2000f), page))
        assertEquals(RectPx(300, 100, 200, 400), PicturePlacement.visibleArea(listOf(100f to 100f, 500f to 500f), page))
    }

    private val page = RectPx(0, 0, 1080, 2220)

    private fun overlap(a: JoybotPaste.Placement, b: JoybotPaste.Placement) =
        a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h

    private fun places(n: Int, w: Int, h: Int, area: RectPx = page) =
        PicturePlacement.cells(n, area).map { JoybotPaste.place(w, h, area.w, area.h, it) }

    @Test fun onePictureFillsTheWholeAreaFittedAndCentred() {
        val p = places(1, 4000, 3000).single()
        assertEquals(1080, p.w); assertEquals(810, p.h)
        assertEquals(0, p.x); assertEquals((2220 - 810) / 2, p.y)
    }

    @Test fun aSmallPictureIsNeverEnlarged() {
        val p = places(1, 200, 100).single()
        assertEquals(200, p.w); assertEquals(100, p.h)
    }

    @Test fun severalPicturesLieSideBySideNotInAPileInTheMiddle() {
        for (n in 2..12) {
            val ps = places(n, 4000, 3000)
            assertEquals(n, ps.size)
            for (i in ps.indices) for (j in i + 1 until ps.size)
                assertFalse("pictures $i and $j of $n overlap: ${ps[i]} ${ps[j]}", overlap(ps[i], ps[j]))
            for (p in ps) assertTrue("$p is off the page", p.x >= 0 && p.y >= 0 && p.x + p.w <= 1080 && p.y + p.h <= 2220)
        }
    }

    @Test fun twoPicturesStackOnATallPageAndSitSideBySideOnAWideOne() {
        val tall = PicturePlacement.cells(2, page)
        assertEquals(tall[0].x, tall[1].x); assertTrue(tall[1].y > tall[0].y)
        val wide = PicturePlacement.cells(2, RectPx(0, 0, 2220, 1080))
        assertEquals(wide[0].y, wide[1].y); assertTrue(wide[1].x > wide[0].x)
    }

    @Test fun picturesLandInThePartOfThePageOnScreen() {
        // An A4 page zoomed in on its lower right: the screen shows 1000..2000 x 2000..3000 of it.
        val seen = PicturePlacement.visibleArea(listOf(1000f to 2000f, 2000f to 2000f, 2000f to 3000f, 1000f to 3000f), 2480, 3508)
        assertEquals(RectPx(1000, 2000, 1000, 1000), seen)
        // Zoomed out past the page's edges: only the page.
        assertEquals(RectPx(0, 0, 1080, 2220), PicturePlacement.visibleArea(listOf(-500f to -500f, 1600f to 2800f), 1080, 2220))
        // Panned right off the page: the whole page, not nothing.
        assertEquals(RectPx(0, 0, 1080, 2220), PicturePlacement.visibleArea(listOf(5000f to 5000f, 6000f to 6000f), 1080, 2220))
    }

    @Test fun aPageWithNoSizeYetNeverThrows() {
        // JBO-3 (12-22): two pictures handed over while the page was still 0 x 0 closed the app (emulator walk 51096162266).
        for (n in 1..12) assertEquals(n, PicturePlacement.cells(n, RectPx(0, 0, 0, 0)).size)
        for (p in PicturePlacement.cells(5, RectPx(0, 0, 3, 3))) assertTrue(p.w >= 1 && p.h >= 1)
    }

    /** 12-23: a picture dragged in from another app lands where the finger let go. */
    @Test fun aDroppedPictureGoesWhereItWasDropped() {
        val seen = RectPx(100, 200, 800, 600)
        assertEquals("in the middle: all of it", seen, PicturePlacement.areaAt(seen, 500f, 500f))
        assertEquals("nearer the left", RectPx(100, 200, 600, 600), PicturePlacement.areaAt(seen, 400f, 500f))
        assertEquals("in the corner: half the size, pushed in", RectPx(500, 500, 400, 300), PicturePlacement.areaAt(seen, 900f, 800f))
    }

    @Test fun picturesAreDecodedNoLargerThanTheirCell() {
        val cell = PicturePlacement.cells(4, page)[0]
        assertEquals(maxOf(cell.w, cell.h), PicturePlacement.decodeSide(cell, 4096))
        assertEquals(1000, PicturePlacement.decodeSide(page, 1000))
    }
}
