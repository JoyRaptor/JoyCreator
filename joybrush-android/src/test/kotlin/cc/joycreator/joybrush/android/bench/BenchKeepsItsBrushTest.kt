package cc.joycreator.joybrush.android.bench

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Brushes that load late (the person's folder, the catalogue) must not replace the brush a bench run put on the canvas. */
class BenchKeepsItsBrushTest {
    @Test fun lateBrushesLeaveABenchsBrushAlone() {
        var d: File? = File(".").absoluteFile
        while (d != null && !File(d, "joybrush").isDirectory) d = d.parentFile
        val a = File(d!!, "joybrush-android/src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt").readText().replace("\r\n", "\n")
        assertTrue("changed = { rebuildBrushList(); restoreImportedTool(); applyLateTool() }" in a, "the folder's brushes arriving")
        assertTrue("tools = restored; catalogToolsPending = false; pendingCatalogTools = null\n                applyLateTool()" in a, "the catalogue arriving")
        assertTrue("private fun applyLateTool() { if (!benchMode) applyTool() }" in a)
    }
}
