package cc.joycreator.joybrush.android.picture

import org.junit.Assert.assertEquals
import org.junit.Test

class ExifTurnTest {
    /** Where the stored point (x to the right, y down) ends up: the mirror first, then clockwise turns. */
    private fun shown(orientation: Int, x: Int, y: Int): Pair<Int, Int> {
        val t = ExifTurn.of(orientation)
        var p = (if (t.mirror) -x else x) to y
        repeat(t.degrees / 90) { p = -p.second to p.first }
        return p
    }

    /** The eight orientations as the EXIF standard defines them, for one point of the stored picture. */
    @Test fun everyStoredTurnShowsThePhotoAsTaken() {
        val want = mapOf(
            1 to (2 to 1), 2 to (-2 to 1), 3 to (-2 to -1), 4 to (2 to -1),
            5 to (1 to 2), 6 to (-1 to 2), 7 to (-1 to -2), 8 to (1 to -2),
        )
        for ((orientation, point) in want) assertEquals("orientation $orientation", point, shown(orientation, 2, 1))
    }
}
