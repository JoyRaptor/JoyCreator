package cc.joycreator.joybrush.core.doc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** ANIM-H: dragging along 300 frames on ten layers asks for the same document's check many times over; it is read once. */
class LongClipCheckTest {
    /** A list that counts how often its drawings are read. */
    private class Counted(private val list: List<Cel>) : AbstractList<Cel>() {
        var reads = 0
        override val size get() = list.size
        override fun get(index: Int): Cel { reads++; return list[index] }
    }

    private val frames = List(300) { Frame("f$it") }
    private val cels = List(10) { l -> Counted(listOf(Cel("s$l")) + frames.map { Cel("c$l-${it.id}") }) }
    private val doc = JbDocument(id = "long", name = "Long",
        boards = listOf(Board(id = "clip", name = "Clip", kind = BoardKind.ANIMATION, rect = RectPx(0, 0, 8, 8), frames = frames, currentFrameId = "f0")),
        layers = cels.mapIndexed { l, c -> Layer(id = "L$l", name = "L$l", kind = LayerKind.PAINT, sharedCelId = "s$l", cels = c,
            regions = listOf(RegionFrames("clip", frames.associate { it.id to "c$l-${it.id}" }))) })

    /** The canvas's own copy of the document: new layer objects that hold the same drawings. */
    private fun again(d: JbDocument) = d.copy(layers = d.layers.map { it.copy(name = it.name) })

    @Test
    fun theSameDocumentIsReadOnce() {
        assertEquals(emptyList(), DocOps.validate(doc))
        val read = cels.sumOf { it.reads }
        assertTrue(read > 0)
        repeat(20) { assertEquals(emptyList(), DocOps.validate(again(doc))) }
        assertEquals(read, cels.sumOf { it.reads })
    }

    @Test
    fun aChangedDocumentIsStillChecked() {
        assertEquals(emptyList(), DocOps.validate(doc))
        val next = RegionDocumentOps.selectFrame(doc, "clip", "f200")
        assertEquals("f200", next.boards.single().currentFrameId)
        assertEquals(emptyList(), DocOps.validate(next))
        val wrong = next.copy(boards = next.boards.map { it.copy(currentFrameId = "gone") })
        repeat(2) { assertTrue(DocOps.validate(wrong).any { "no valid current frame" in it }) }
        val short = next.copy(layers = next.layers.map { l -> l.copy(regions = l.regions.map { it.copy(frameCel = it.frameCel - "f7") }) })
        repeat(2) { assertTrue(DocOps.validate(short).any { "does not map every frame" in it }) }
        assertEquals(emptyList(), DocOps.validate(doc))
    }
}
