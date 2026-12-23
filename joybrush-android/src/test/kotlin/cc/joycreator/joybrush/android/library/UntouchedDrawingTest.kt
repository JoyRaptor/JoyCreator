package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.androidkit.io.DrawingVersions
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.doc.DocOps
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** LOB-blank (12-23): opening JoyBrush and leaving kept an empty "Drawing 1". Work is never dropped, whatever the case. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class UntouchedDrawingTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val dir get() = DrawingLibrary.dir(app)!!
    private fun names() = DrawingLibrary.list(app).map { it.name }
    private var n = 0
    private fun blank() = JbContents(DocOps.newDocument("d", "Drawing", 100, 100) { "id${n++}" }, emptyMap(), emptyMap())

    @Before fun clean() { dir.listFiles()?.forEach { it.deleteRecursively() }; DrawingLibrary.forgetThisRun() }

    private fun open(file: String) = DrawingLibrary.fileToOpen(app, DrawingLibrary.openIntent(app, file))!!

    @Test fun aNewDrawingLeftUntouchedIsNotListed() {
        val file = DrawingLibrary.create(app)!!
        open(file)
        assertTrue(DrawingLibrary.dropUntouched(app, file))
        assertEquals(emptyList<String>(), names())
        assertNull(DrawingLibrary.lastOpened(app))
    }

    @Test fun carryOnGoesBackToTheDrawingOpenedBefore() {
        val work = DrawingLibrary.create(app)!!
        JbArchive.save(open(work), blank()); DrawingLibrary.onSaved(app, File(dir, work), blank())
        val newer = DrawingLibrary.create(app)!!
        JbArchive.save(open(newer), blank()); DrawingLibrary.onSaved(app, File(dir, newer), blank())
        open(work)
        val file = DrawingLibrary.create(app)!!
        open(file)
        assertTrue(DrawingLibrary.dropUntouched(app, file))
        assertEquals(work, DrawingLibrary.lastOpened(app))
    }

    @Test fun anythingSavedOnceIsNeverDropped() {
        val file = DrawingLibrary.create(app)!!
        JbArchive.save(open(file), blank())
        assertFalse("its file is there", DrawingLibrary.dropUntouched(app, file))
        DrawingLibrary.onSaved(app, File(dir, file), blank())
        assertTrue(File(dir, file).delete())
        assertFalse("saved once, its file lost: the list still knows it", DrawingLibrary.dropUntouched(app, file))
        assertEquals(listOf("Drawing 1"), names())
    }

    @Test fun aBackupOrAnEarlierVersionAloneKeepsIt() {
        val a = DrawingLibrary.create(app)!!
        File(dir, "$a.bak").writeText("work")
        assertFalse(DrawingLibrary.dropUntouched(app, a))
        val b = DrawingLibrary.create(app)!!
        File(DrawingVersions.directory(File(dir, b)).apply { mkdirs() }, "v").writeText("work")
        assertFalse(DrawingLibrary.dropUntouched(app, b))
        DrawingLibrary.forgetThisRun()
        assertEquals("nor when the app starts", 2, names().size)
    }

    @Test fun aDrawingThePersonNamedIsKept() {
        val file = DrawingLibrary.create(app)!!
        DrawingLibrary.rename(app, file, "Dino")
        assertFalse(DrawingLibrary.dropUntouched(app, file))
    }

    @Test fun askedForAgainItIsTheSameBlankPageNotAnotherDrawing() {
        val work = DrawingLibrary.create(app)!!
        JbArchive.save(open(work), blank())
        val file = DrawingLibrary.create(app)!!
        open(file)
        DrawingLibrary.dropUntouched(app, file)
        assertEquals(file, open(file).name)
        assertTrue(file in DrawingLibrary.list(app).map { it.file })
        assertTrue("and it can be left again", DrawingLibrary.dropUntouched(app, file))
    }

    @Test fun oneLeftByAClosedAppGoesAtTheNextStartButNotWhileItIsOpen() {
        val old = DrawingLibrary.create(app)!!
        val list = File(dir, "library.json")
        val j = JSONObject(list.readText())
        j.getJSONObject("drawings").getJSONObject(old).put("created", 1L)
        IndexFile.write(list, j.toString())
        DrawingLibrary.forgetThisRun()
        open(old)
        assertEquals("open now", listOf("Drawing 1"), names())
        DrawingLibrary.forgetThisRun()
        assertEquals(emptyList<String>(), names())
    }

    @Test fun onlyNothingAtAllIsBlank() {
        assertTrue(DrawingLibrary.isBlank(blank()))
        val c = blank(); val l = c.doc.layers.first()
        assertFalse("paint", DrawingLibrary.isBlank(c.copy(tiles = mapOf(Triple(l.id, l.cels.first().id, "0_0") to ByteArray(4)))))
        assertFalse("a second layer", DrawingLibrary.isBlank(c.copy(doc = c.doc.copy(layers = c.doc.layers + l.copy(id = "l2")))))
    }

    /** The wiring: anything that counts as a change marks the drawing, and a drawing with a file is always saved. */
    @Test fun theDrawingScreenAsksBeforeSkippingASave() {
        val s = File("src/main/kotlin/cc/joycreator/joybrush/android/JoyBrushActivity.kt").readText()
        assertTrue(s.substringAfter("private fun noteChange() {").trimStart().startsWith("touched = true"))
        val rule = s.substringAfter("is SaveDest.Working -> if (").substringBefore(") {")
        for (part in listOf("!touched", "!file!!.exists()", "isBlank(contents")) assertTrue(part, rule.contains(part))
        assertFalse("never set back", s.contains("touched = false\n        "))
    }
}
