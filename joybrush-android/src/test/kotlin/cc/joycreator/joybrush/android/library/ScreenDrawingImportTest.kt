package cc.joycreator.joybrush.android.library

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import cc.joycreator.joybrush.android.library.ScreenDrawingImport.Refused
import cc.joycreator.joybrush.android.library.ScreenDrawingImport.Room
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.core.doc.DocOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** FLD-f step 1: a screen drawing becomes a JoyBrush drawing: boards, layers, names, strengths, and the same picture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenDrawingImportTest {
    private val w = 600
    private val h = 900
    private val room = Room(32, 1600)

    private fun box(colour: Int, l: Float, t: Float, r: Float, b: Float) = ScreenDrawings.Painter { it.drawRect(l, t, r, b, Paint().apply { color = colour }) }
    private fun layer(name: String, painter: ScreenDrawings.Painter?, opacity: Float = 1f, visible: Boolean = true, locked: Boolean = false) =
        ScreenDrawings.Layer(name, visible, locked, opacity, if (painter == null) 0 else 1, painter ?: ScreenDrawings.Painter { })
    private fun page(name: String, vararg layers: ScreenDrawings.Layer, board: Int = 0, active: Int = 0, reachX: Float = 0f, reachY: Float = 0f) =
        ScreenDrawings.Page(name, board, layers.toList(), active, reachX, reachY)
    private fun read(vararg pages: ScreenDrawings.Page, current: Int = 0, damaged: Int = 0, cutShort: Boolean = false) =
        ScreenDrawings.Read("n", pages.toList(), current, damaged, cutShort)
    private fun made(r: ScreenDrawings.Read, room: Room = this.room) = ScreenDrawingImport.contents(r, "Lesson", w, h, room)

    private fun saved(r: ScreenDrawings.Read): File = File.createTempFile("screen", ".joybrush").also {
        it.delete(); it.deleteOnExit()
        JbArchive.save(it, made(r).contents)
    }

    /** This computer keeps a bitmap's bytes blue first where a phone keeps them red first; the copy is made of a phone's. */
    private val blueFirst = java.nio.ByteBuffer.allocate(4).let { bytes ->
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }.copyPixelsToBuffer(bytes)
        bytes[0].toInt() == 0
    }
    private fun Bitmap.colourAt(x: Int, y: Int): Int = getPixel(x, y).let { c ->
        if (blueFirst) Color.argb(Color.alpha(c), Color.blue(c), Color.green(c), Color.red(c)) else c }

    private fun refusal(r: ScreenDrawings.Read, room: Room = this.room): String? =
        try { made(r, room); null } catch (e: Refused) { e.message }

    @Test fun thePictureIsTheSameWithLayersAnEraserAndAStrength() {
        val rubbed = ScreenDrawings.Painter { c: Canvas ->
            c.drawRect(100f, 100f, 500f, 700f, Paint().apply { color = Color.BLUE })
            c.drawRect(250f, 300f, 400f, 600f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
        }
        val file = saved(read(page("Page 1", layer("Under", box(Color.RED, 0f, 200f, 600f, 500f)), layer("Over", rubbed, opacity = 128 / 255f))))
        val b = ScreenDrawingImport.boardPicture(file, 0)
        assertEquals(w to h, b.width to b.height)
        assertEquals("above everything", 0, b.colourAt(300, 50))
        assertEquals("rubbed out of Over: Under shows", Color.RED, b.colourAt(300, 400))
        assertEquals("rubbed out, nothing under", 0, b.colourAt(300, 550))
        val mixed = b.colourAt(150, 400)
        assertTrue("half blue over red: ${Integer.toHexString(mixed)}", Color.red(mixed) in 125..129 && Color.blue(mixed) in 126..130 && Color.alpha(mixed) == 255)
        assertEquals("the last row and column are there", Color.RED, b.colourAt(599, 499))
    }

    @Test fun namesStrengthsEyesAndLocksComeAlong() {
        val doc = made(read(page("Page 1", layer("Sky", box(Color.RED, 0f, 0f, 9f, 9f), opacity = .4f), layer("Notes", null, visible = false, locked = true), active = 1))).contents.doc
        assertEquals("Lesson", doc.name)
        assertEquals(listOf("Sky", "Notes"), doc.layers.map { it.name })
        assertEquals(.4f, doc.layers[0].opacity, 0f)
        assertFalse(doc.layers[1].visible)
        assertTrue(doc.layers[1].locked)
        assertEquals("the layer the person was on", doc.layers[1].id, doc.activeLayerId)
        assertTrue("the app below showed", doc.paper.screenTransparent)
        assertEquals(emptyList<String>(), DocOps.validate(doc))
    }

    @Test fun eachPageIsABoardAndNoneTouchesAnother() {
        val r = read(*Array(5) { i -> page("Page ${i + 1}", layer("Layer 1", box(Color.rgb(50 * i, 0, 0), 0f, 0f, w.toFloat(), h.toFloat()))) }, current = 3)
        val file = saved(r)
        val doc = made(r).contents.doc
        assertEquals((1..5).map { "Page $it" }, doc.boards.map { it.name })
        assertEquals(doc.boards[3].id, doc.activeBoardId)
        assertEquals("Layer 1 · Page 4", doc.layers.single { it.id == doc.activeLayerId }.name)
        for (a in doc.boards) for (b in doc.boards) if (a !== b) assertTrue("${a.name} and ${b.name} stand apart",
            a.rect.x + a.rect.w <= b.rect.x || b.rect.x + b.rect.w <= a.rect.x || a.rect.y + a.rect.h <= b.rect.y || b.rect.y + b.rect.h <= a.rect.y)
        for (i in 0 until 5) {
            val b = ScreenDrawingImport.boardPicture(file, i)
            assertEquals("page ${i + 1}", Color.rgb(50 * i, 0, 0), b.colourAt(0, 0))
            assertEquals("page ${i + 1}", Color.rgb(50 * i, 0, 0), b.colourAt(w - 1, h - 1))
        }
    }

    @Test fun aBlackBoardIsALockedLayerUnderThePage() {
        val file = saved(read(page("Page 1", layer("Layer 1", box(Color.WHITE, 10f, 10f, 20f, 20f)), board = Color.BLACK)))
        assertEquals("Page 1 600x900\nBlack board 100% locked\nLayer 1 100%", ScreenDrawingImport.describe(file))
        val b = ScreenDrawingImport.boardPicture(file, 0)
        assertEquals(Color.BLACK, b.colourAt(599, 899))
        assertEquals(Color.WHITE, b.colourAt(15, 15))
    }

    @Test fun aScreenHeldSidewaysOrABiggerOneGetsAPageThatHoldsIt() {
        assertEquals(1080 to 2220, ScreenDrawingImport.pageSize(1080, 2220, 1000f, 2000f))
        assertEquals("nothing says otherwise", 1080 to 2220, ScreenDrawingImport.pageSize(1080, 2220, 0f, 0f))
        assertEquals("drawn sideways", 2220 to 1080, ScreenDrawingImport.pageSize(1080, 2220, 2100f, 900f))
        assertEquals("held sideways now", 2220 to 1080, ScreenDrawingImport.pageSize(2220, 1080, 1000f, 1000f))
        assertEquals("from a tablet", 2800 to 1752, ScreenDrawingImport.pageSize(1080, 2220, 2800f, 1751.5f))
        assertEquals("a broken number", 4096 to 4096, ScreenDrawingImport.pageSize(1080, 2220, 9e30f, 9e30f))
    }

    @Test fun anEmptyOrDamagedDrawingIsRefusedInPlainWords() {
        assertEquals(ScreenDrawingImport.EMPTY, refusal(read(page("Page 1", layer("Layer 1", null)))))
        assertEquals(ScreenDrawingImport.EMPTY, refusal(read()))
        assertEquals(ScreenDrawingImport.DAMAGED, refusal(read(page("Page 1", layer("Layer 1", null)), damaged = 3)))
        assertEquals(ScreenDrawingImport.DAMAGED, refusal(read(page("Page 1", layer("Layer 1", null)), cutShort = true)))
    }

    @Test fun aDrawingTooBigForThePhoneBringsThePagesThatFitAndSaysSo() {
        val full = box(Color.RED, 0f, 0f, w.toFloat(), h.toFloat())   // 3 x 4 tiles
        val r = read(*Array(10) { page("Page ${it + 1}", layer("Layer 1", full)) }, current = 7)
        val m = made(r, Room(32, 40))
        assertEquals("the page the person was on, then from the start", listOf("Page 1", "Page 2", "Page 8"), m.contents.doc.boards.map { it.name })
        assertEquals("3 of its 10 pages fit on this phone at once. All of them are still in the screen drawing.", ScreenDrawingImport.note(r, m))
        assertEquals("as many layers as the phone takes", 4, made(r, Room(4, 1600)).pages)
        assertEquals("one page alone may not be more than it holds", ScreenDrawingImport.TOO_BIG, refusal(r, Room(32, 10)))
        assertNotNull("but it may have more layers", made(read(page("Page 1", *Array(6) { layer("L$it", full) })), Room(4, 1600)))
        assertNull(ScreenDrawingImport.note(read(page("Page 1", layer("a", full))), made(read(page("Page 1", layer("a", full))))))
    }

    @Test fun whatWasLeftOutIsSaid() {
        val one = page("Page 1", layer("Layer 1", box(Color.RED, 0f, 0f, 9f, 9f)))
        fun said(r: ScreenDrawings.Read) = ScreenDrawingImport.note(r, made(r))
        assertEquals("One thing in that screen drawing was damaged and is left out.", said(read(one, damaged = 1)))
        assertEquals("4 things in that screen drawing were damaged and are left out.", said(read(one, damaged = 4)))
        assertEquals("The end of that screen drawing is damaged. This is everything that could be read.", said(read(one, cutShort = true)))
    }

    /** A save asks for each layer's tiles together; painting the page again for each of them would take minutes. */
    @Test fun aLayerIsPaintedOnceToLookAndOnceToSave() {
        var painted = 0
        val counting = ScreenDrawings.Painter { painted++; it.drawColor(Color.RED) }
        saved(read(page("Page 1", layer("Layer 1", counting), layer("Layer 2", box(Color.BLUE, 0f, 0f, 600f, 900f)))))
        assertEquals(2, painted)
    }

    @Test fun thePreviewShowsThePageItWasLeftOn() {
        val r = read(page("Page 1", layer("a", box(Color.RED, 0f, 0f, 600f, 900f))), page("Page 2", layer("a", box(Color.GREEN, 0f, 0f, 600f, 900f))), current = 1)
        val b = ScreenDrawingImport.preview(r, w, h, 90)!!
        assertEquals(60 to 90, b.width to b.height)
        assertEquals(Color.GREEN, b.getPixel(30, 45))
        assertNull(ScreenDrawingImport.preview(read(page("Page 1", layer("a", null))), w, h, 90))
    }

    @Test fun aNameReadsAsAPersonWouldWriteIt() {
        assertEquals("Screen drawing 2026-12-24 15-12-03", ScreenDrawings.plainName("Screen_drawing_2026-12-24_15-12-03"))
        assertEquals("Screen drawing", ScreenDrawings.plainName("_"))
        try { ScreenDrawings.install(null); ScreenDrawings.read("{}".byteInputStream()); fail() } catch (_: IllegalStateException) { }
    }
}
