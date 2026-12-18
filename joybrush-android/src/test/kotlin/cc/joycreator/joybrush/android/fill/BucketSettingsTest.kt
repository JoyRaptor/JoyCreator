package cc.joycreator.joybrush.android.fill

import cc.joycreator.joybrush.core.doc.RectPx
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** GOTO-a: the bucket's settings, kept as one line, and the gradient a tap lays over a shape. */
class BucketSettingsTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    @Test fun theDefaultIsTheOldSolidBucket() {
        val s = BucketSettings()
        assertEquals(BucketSettings.Kind.SOLID, s.kind)
        assertFalse(s.gradient)
        assertEquals(BucketSettings.Area.SHAPE, s.area)
    }

    @Test fun settingsSurviveTheirOneLine() {
        val s = BucketSettings(BucketSettings.Kind.RADIAL, BucketSettings.Area.LAYER, listOf(blue, 0x8000FF00.toInt()))
        assertEquals(s, BucketSettings.decode(s.encode()))
    }

    @Test fun junkFallsBackToThePlainBucket() {
        assertEquals(BucketSettings(), BucketSettings.decode(null))
        assertEquals(BucketSettings(), BucketSettings.decode("nonsense;;zz"))
    }

    @Test fun theBrushColourIsAlwaysColourOneAndThereAreAtMostFour() {
        var s = BucketSettings(BucketSettings.Kind.LINEAR)
        assertEquals(listOf(red, BucketSettings.DEFAULT_SECOND), s.colours(red))
        repeat(5) { s = s.withExtra(blue) }
        assertEquals(BucketSettings.MAX_COLOURS, s.colours(red).size)
        repeat(5) { s = s.withoutExtra(0) }
        assertEquals("one extra always stays: a gradient has two colours", 2, s.colours(red).size)
    }

    @Test fun aTapRunsLinearTopToBottomOverTheShape() {
        val s = BucketSettings(BucketSettings.Kind.LINEAR, extras = listOf(blue))
        val g = s.shadeOver(red, RectPx(100, 200, 50, 400))
        assertEquals(0.0, g.position(120, 199), 0.01)
        assertEquals(1.0, g.position(120, 600), 0.01)
        assertEquals("sideways makes no difference", g.position(101, 400), g.position(148, 400), 1e-9)
    }

    @Test fun aTapRunsRadialFromTheCentreToTheCorners() {
        val s = BucketSettings(BucketSettings.Kind.RADIAL, extras = listOf(blue))
        val g = s.shadeOver(red, RectPx(0, 0, 200, 100))
        assertTrue(g.position(99, 49) < 0.02)
        assertTrue(g.position(0, 0) > 0.98)
    }
}
