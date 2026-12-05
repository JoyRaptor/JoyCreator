package cc.joycreator.joybrush.android.chrome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * UI-DIALOGS step 7: nothing in JoyBrush builds its own stock toast or stock dialog; every message and question goes
 * through [JbPopups] to the app's kit. The bridge's own stand-ins (JbPopups.kt) are the one exception.
 *
 * Reads the module's source (the test runs with the module folder as its working directory).
 */
class JbPopupsRoutingTest {

    private val stock = listOf(
        Regex("""\bToast\.makeText\("""),
        Regex("""\bAlertDialog\.Builder\("""),
        Regex("""[^.\w]Dialog\(\s*(context|this|activity|ctx)\b"""),
    )

    private fun sources(): List<File> {
        val roots = listOf(File("src/main/kotlin"), File("../joybrush/androidkit/src/main/kotlin"))
        assertTrue("run from the joybrush-android folder", roots[0].isDirectory)
        return roots.filter { it.isDirectory }.flatMap { r -> r.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
    }

    @Test fun noStockToastOrDialogOutsideTheBridge() {
        val found = mutableListOf<String>()
        for (f in sources()) {
            if (f.name == "JbPopups.kt") continue
            // The board export sheet is a TOOL panel (scope, format, memory bar) in JoyBrush's own glass, not a message:
            // tools stay out of the kit (UI-DIALOGS inventory, "Picker grids, tool sheets: leave him out").
            if (f.name == "BoardExportCoordinator.kt") continue
            f.readLines().forEachIndexed { i, line ->
                val code = line.substringBefore("//")
                if (stock.any { it.containsMatchIn(code) }) found += "${f.path}:${i + 1}: ${line.trim()}"
            }
        }
        assertEquals("stock pop-ups left in JoyBrush:\n" + found.joinToString("\n"), 0, found.size)
    }
}
