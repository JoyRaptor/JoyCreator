package cc.joycreator.joybrush.android.chrome

import cc.joycreator.joybrush.android.chrome.JbMenuGroups.Group
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** UI-JBRAND §K "Menu groups": eight groups in order, four tiles a row, every old ⋯ row in exactly one home. */
class JbMenuGroupsTest {

    @Test fun eightGroupsInTheSpecsOrder() {
        assertEquals(listOf("Brush", "Fingers and pen", "Tilt", "Paint physics", "Files", "Layers", "Screen", "Look"),
            Group.values().map { it.title })
    }

    @Test fun fourTilesToARow() {
        val rows = JbMenuGroups.tileRows()
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.size == 4 })
    }

    @Test fun aLockedPhoneHasNoFiles() {
        assertEquals(Group.values().toList() - Group.FILES, JbMenuGroups.tileRows(locked = true).flatten())
    }

    @Test fun everyGroupHasSomethingAndTheTiltPadLeftPen() {
        for (g in Group.values()) assertTrue(g.title, JbMenuGroups.rowsOf(g).isNotEmpty())
        assertEquals(Group.TILT, JbMenuGroups.ROWS["tilt.pad"])
        assertEquals(listOf("pen.fingers", "pen.stabilizer", "pen.smoothing"), JbMenuGroups.rowsOf(Group.PEN))
    }

    @Test fun everyOldMoreRowHasOneHome() {
        // The ⋯ menu's rows before UI-JBRAND (JBX-11), by key.
        val old = listOf("brush.settings", "brush.lines", "pen.stabilizer", "screen.paperAside", "pen.smoothing",
            "files.save", "files.open", "files.recent", "files.export", "tilt.pad", "tilt.phone",
            "paint.dry", "paint.wash", "paint.lift", "paint.grain", "paint.fibres", "paint.water",
            "layers.flatten", "look.advanced", "screen.putBack", "layers.clear")
        for (k in old) assertTrue(k, JbMenuGroups.ROWS.containsKey(k))
        assertEquals(JbMenuGroups.ROWS.size, JbMenuGroups.ROWS.keys.toSet().size)
    }

    @Test fun artNamesAreTheOnesArt1Delivers() {
        assertEquals("ic_jb_group_paint", Group.PAINT.art)
        assertEquals(Group.BRUSH, JbMenuGroups.of("nonsense"))
        assertEquals(Group.LOOK, JbMenuGroups.of("look"))
    }
}
