package cc.joycreator.joybrush.android.bench

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Brushes that load late (the person's folder, the catalogue) must not replace the brush a bench run put on the canvas. */
class BenchKeepsItsBrushTest {
    @Test fun lateBrushesLeaveABenchsBrushAlone() {
        var d: File? = File(".").absoluteFile
        while (d != null && !File(d, "joybrush").isDirectory) d = d.parentFile
        val a = File(d!!, "joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt").readText().replace("\r\n", "\n")
        assertTrue("the folder's brushes arriving", "changed = { rebuildBrushList(); restoreImportedTool(); applyLateTool() }" in a)
        assertTrue("the catalogue arriving", "tools = restored; catalogToolsPending = false; pendingCatalogTools = null\n                applyLateTool()" in a)
        assertTrue("private fun applyLateTool() { if (!benchMode) applyTool() }" in a)
    }
}
