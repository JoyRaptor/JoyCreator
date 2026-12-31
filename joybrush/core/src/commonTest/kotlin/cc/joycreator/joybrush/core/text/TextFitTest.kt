package cc.joycreator.joybrush.core.text

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.shape.Pt
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** JB-wordsrefit: changed words stay on the page, and stay as the person left them where they fit. */
class TextFitTest {
    private val page = RectPx(0, 0, 1000, 2000)
    private val room = doubleArrayOf(1.0, 1.0, 1.0, 1.0)

    /** Letters [wide] letter sizes wide and one high, a letter size of room all round, drawn at [px]. */
    private fun look(wide: Double, px: Double = 100.0) =
        TextRecipe("x", look = "steel", letterPx = px, w = ((wide + 2) * px).toInt(), h = (3 * px).toInt())

    /** Its letters in the middle of ([x], [y]), as drawn. */
    private fun at(r: TextRecipe, x: Double, y: Double) = Homography.translate(x - r.w / 2.0, y - r.h / 2.0)

    private fun fit(old: TextRecipe, m: Homography, next: TextRecipe, on: RectPx = page) =
        TextFit.again(old, m, room, next, room, old.letterPxOn(m), on)

    /** The letters' box on the page after [f]: left, top, right, bottom. */
    private fun box(old: TextRecipe, m: Homography, next: TextRecipe, f: TextFit.Fit): List<Double> {
        val p = old.placeFor(m, next.w, next.h, next.letterPx, old.letterPxOn(m) * f.size)
        val e = next.letterPx
        val c = listOf(Pt(e, e), Pt(next.w - e, e), Pt(next.w - e, next.h - e), Pt(e, next.h - e)).map(p::apply)
        return listOf(c.minOf { it.x } + f.dx, c.minOf { it.y } + f.dy, c.maxOf { it.x } + f.dx, c.maxOf { it.y } + f.dy)
    }

    private fun left(f: TextFit.Fit, what: String) {
        assertEquals(1.0, f.size, 1e-9, what); assertEquals(0.0, f.dx, 1e-9, what); assertEquals(0.0, f.dy, 1e-9, what)
    }

    @Test fun onlyTheLettersAreCounted() {
        assertEquals(500.0, TextFit.lettersWide(look(5.0), room), 1e-9)
        assertEquals(1.0, TextFit.lettersWide(look(5.0).copy(w = 10), room), 1e-9, "a picture smaller than its room is still a width")
    }

    @Test fun wordsThatFitStandAsTheOldOnesDid() {
        val old = look(3.0)
        left(fit(old, at(old, 500.0, 900.0), look(9.0)), "the picture is 1100 wide and runs off the page; its letters, 900 wide, do not")
        left(fit(old, at(old, 160.0, 60.0), look(3.0)), "close to a corner")
    }

    @Test fun wordsTooLongForThePageAreMadeSmallerWhereTheyStand() {
        val old = look(3.0); val m = at(old, 500.0, 900.0); val next = look(20.0)
        val f = fit(old, m, next)
        assertEquals(0.45, f.size, 1e-3)
        val b = box(old, m, next, f)
        assertEquals(50.0, b[0], 1.0); assertEquals(950.0, b[2], 1.0)
        assertEquals(900.0, (b[1] + b[3]) / 2, 1.0, "no higher and no lower")
    }

    @Test fun wordsBesideTheEdgeAreMovedNotMadeSmaller() {
        val old = look(3.0)
        val f = fit(old, at(old, 800.0, 1940.0), look(6.0))
        assertEquals(1.0, f.size, 1e-9)
        assertEquals(-150.0, f.dx, 1.0)
        assertEquals(0.0, f.dy, 1e-9, "their height on the page is the person's")
    }

    @Test fun wordsThePersonLetHangOverTheEdgeMayReachAsFar() {
        val old = look(3.0); val m = at(old, 950.0, 900.0)   // to 1100 on a page of 1000
        left(fit(old, m, look(3.0)), "other words as long are left alone")
        assertEquals(1100.0, box(old, m, look(5.0), fit(old, m, look(5.0)))[2], 1.0, "longer ones reach no further")
        val big = look(15.0)
        left(fit(big, at(big, 500.0, 900.0), look(14.0)), "wider than the page by choice")
    }

    @Test fun turnedWordsAreFittedTheWayTheyRun() {
        val old = look(3.0); val m = at(old, 500.0, 1000.0).then(Homography.rotate(PI / 2, Pt(500.0, 1000.0)))
        left(fit(old, m, look(18.0)), "the page is high enough")
        assertEquals(0.6, fit(old, m, look(30.0)).size, 1e-3)
    }

    @Test fun wordsPulledOutOfShapeStayOnThePage() {
        val old = look(3.0)
        val m = at(old, 500.0, 900.0).then(Homography(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, -0.0006, 0.0, 1.3)))
        for (wide in listOf(4.0, 9.0, 16.0, 40.0)) {
            val next = look(wide); val b = box(old, m, next, fit(old, m, next))
            assertTrue(b[0] >= -1.5 && b[2] <= 1001.5 && b[1] >= -1.5 && b[3] <= 2001.5, "$wide letter sizes: $b")
        }
    }

    @Test fun aPageThatDoesNotBeginAtZero() {
        val old = look(3.0)
        val f = fit(old, at(old, -100.0, 900.0), look(6.0), RectPx(-300, 400, 1000, 2000))
        assertEquals(1.0, f.size, 1e-9); assertEquals(150.0, f.dx, 1.0); assertEquals(0.0, f.dy, 1e-9)
    }
}
