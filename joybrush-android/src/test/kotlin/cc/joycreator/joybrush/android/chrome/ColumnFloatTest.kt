package cc.joycreator.joybrush.android.chrome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** TAB-b: the layer column floats anywhere on a wide window, and docks again near the right edge. */
class ColumnFloatTest {

    @Test fun itFloatsLeftAsFarAsItsOwnLeftEdgeAndNeverPastTheRight() {
        assertEquals(-300f, ColumnFloat.clampX(-300f, 1600), 0f)
        assertEquals(-1600f, ColumnFloat.clampX(-5000f, 1600), 0f)   // stays inside the window
        assertEquals(0f, ColumnFloat.clampX(80f, 1600), 0f)          // never off the right edge
        assertEquals(0f, ColumnFloat.clampX(-10f, -4), 0f)           // a column wider than its parent stays put
    }

    @Test fun itStaysBelowTheTopBarAndAboveTheBottom() {
        assertEquals(0f, ColumnFloat.clampY(-50f, 900), 0f)
        assertEquals(900f, ColumnFloat.clampY(2000f, 900), 0f)
        assertEquals(0f, ColumnFloat.clampY(30f, -1), 0f)
    }

    @Test fun lettingGoNearTheEdgeDocksItFurtherOutItStaysWhereItWasLeft() {
        val snap = 48f * 2.5f
        assertEquals(0f, ColumnFloat.settleX(-100f, snap), 0f)
        assertEquals(-600f, ColumnFloat.settleX(-600f, snap), 0f)
        assertFalse(ColumnFloat.floating(0f))
        assertTrue(ColumnFloat.floating(-600f))
    }

    @Test fun theEdgeMakesRoomOnlyWhileTheColumnIsOnIt() {
        assertEquals(150, ColumnFloat.edgeInset(open = true, widthPx = 150, tx = 0f))
        assertEquals(0, ColumnFloat.edgeInset(open = true, widthPx = 150, tx = -600f))
        assertEquals(0, ColumnFloat.edgeInset(open = false, widthPx = 150, tx = 0f))
    }

    /** The wiring: the column's grip floats it, and Joy Brush's edge users ask [ColumnFloat.edgeInset]. */
    @Test fun theColumnAndTheRoomUseIt() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "joybrush-android/src/main").isDirectory }
        val column = File(root, "joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/chrome/LayerColumnView.kt").readText()
        val room = File(root, "joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt").readText()
        assertTrue("the grip's hold floats the column", column.contains("ColumnFloat.clampX(") && column.contains("ColumnFloat.settleX("))
        assertTrue("the column tells the room where it went", column.contains("onPlaced"))
        assertTrue("the column says how much edge it takes", column.contains("fun edgeInsetPx"))
        assertFalse("nothing in the room steps aside for a floating column by its width",
            Regex("""columnOpen\)? ?(\?|&&)?[^\n]{0,40}column\.widthPx""").containsMatchIn(room))
        assertTrue("the room re-places the strip when the column moves", room.contains("column.onPlaced"))
    }
}
