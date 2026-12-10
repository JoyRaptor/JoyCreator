package cc.joycreator.joybrush.core.puppet

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** W1-P026 character board: the drawing's other boards as mouth shapes and face buttons. Each test breaks one rule. */
class PuppetBoardsTest {

    private fun three() = PuppetBoardMath.assign(PuppetBoardMath.assign(PuppetBoardMath.assign(PuppetBoards(),
        "b1", "Aa"), "b2", PuppetSlots.BUTTON), "b3", "Oh")

    @Test
    fun assignGivesAndChangesOnePartPerBoard() {
        val s = PuppetBoardMath.assign(three(), "b1", "Ee")
        assertEquals(listOf(PuppetBoard("b1", "Ee"), PuppetBoard("b2", "button"), PuppetBoard("b3", "Oh")), s.list)
    }

    @Test
    fun aSoundMovesToTheBoardLastGivenIt() {
        val s = PuppetBoardMath.assign(three(), "b2", "Aa")
        assertNull(s.of("b1"))
        assertEquals("Aa", s.of("b2")?.slot)
        assertEquals(1, s.list.count { it.slot == "Aa" })
    }

    @Test
    fun manyBoardsMayBeButtons() {
        val s = PuppetBoardMath.assign(three(), "b4", PuppetSlots.BUTTON)
        assertEquals(2, s.list.count { it.slot == PuppetSlots.BUTTON })
    }

    @Test
    fun assignRefusesUnknownSlotsAndBlankBoards() {
        val s = three()
        assertSame(s, PuppetBoardMath.assign(s, "b1", "Ah"))
        assertSame(s, PuppetBoardMath.assign(s, " ", "Ee"))
        assertSame(s, PuppetBoardMath.assign(s, "b1", "Aa"))
    }

    @Test
    fun nullTakesThePartAway() {
        val s = PuppetBoardMath.assign(three(), "b2", null)
        assertEquals(listOf("b1", "b3"), s.list.map { it.boardId })
        assertSame(s, PuppetBoardMath.assign(s, "b2", null))
    }

    @Test
    fun keepDropsBoardsNoLongerInTheDrawing() {
        val s = three()
        assertSame(s, PuppetBoardMath.keep(s, listOf("b1", "b2", "b3", "b9")))
        assertEquals(listOf("b2"), PuppetBoardMath.keep(s, setOf("b2")).list.map { it.boardId })
    }

    @Test
    fun theSoundsAreTheRoomsInItsOrder() {
        // The app's SignalMap.SHAPES; JoyBrushDoorTest checks the two lists stay equal.
        assertEquals(14, PuppetSlots.SOUNDS.size)
        assertEquals("Neutral", PuppetSlots.SOUNDS.first())
        assertTrue(PuppetSlots.isSlot("W-Oo"))
        assertFalse(PuppetSlots.isSlot("aa"))
        assertFalse(PuppetSlots.isSound(PuppetSlots.BUTTON))
    }

    @Test
    fun sidecarKeepsPinsAndBoards() {
        val pins = PuppetPinMath.place(PuppetPins(), "head", 0.5f, 0.2f)
        val text = PuppetJson.encodeSidecar(pins, three())
        assertEquals(pins, PuppetJson.decode(text))
        assertEquals(three(), PuppetJson.decodeBoards(text))
    }

    @Test
    fun anOldSidecarHasNoBoardsAndANewOneStillReadsItsPins() {
        val pins = PuppetPinMath.place(PuppetPins(), "hips", 0.5f, 0.6f)
        assertTrue(PuppetJson.decodeBoards(PuppetJson.encodeSidecar(pins)).isEmpty)
        assertFalse(PuppetJson.encodeSidecar(pins).contains("boards"))
        assertEquals(pins, PuppetJson.decode(PuppetJson.encodeSidecar(pins, three())))
    }

    @Test
    fun decodeBoardsSkipsWhatItCannotUse() {
        assertTrue(PuppetJson.decodeBoards(null).isEmpty)
        assertTrue(PuppetJson.decodeBoards("""{"format":"other/1","boards":[{"board":"b1","slot":"Aa"}]}""").isEmpty)
        val s = PuppetJson.decodeBoards("""{"format":"joybrush.puppet/1","pins":[],"boards":[
            {"board":"b1","slot":"Aa"},{"board":"b1","slot":"Oh"},{"board":"b2","slot":"Aa"},{"board":"b3","slot":"Ah"},
            {"board":"b4"},7,{"board":"b5","slot":"button"},{"board":"b6","slot":"button"}]}""")
        assertEquals(listOf(PuppetBoard("b1", "Aa"), PuppetBoard("b5", "button"), PuppetBoard("b6", "button")), s.list)
    }

    @Test
    fun planNamesFilesAndKeepsButtonNamesApart() {
        val s = PuppetBoardMath.assign(PuppetBoardMath.assign(three(), "b4", PuppetSlots.BUTTON), "b5", PuppetSlots.BUTTON)
        val plan = PuppetStage.plan(s, mapOf("b1" to "Mouth A", "b2" to "Happy", "b4" to "happy", "b5" to " "))
        // b3 is no longer in the drawing: not staged.
        assertEquals(listOf("mouth-Aa.png", "button-1.png", "button-2.png", "button-3.png"), plan.map { it.file })
        assertEquals(listOf(null, "Happy", "happy 2", "Face 3"), plan.map { it.name })
        assertEquals(listOf("b1", "b2", "b4", "b5"), plan.map { it.boardId })
    }

    @Test
    fun stageListsTheDrawingsOnlyWhenThereAreSome() {
        val pins = PuppetPinMath.place(PuppetPins(), "head", 0.5f, 0.2f)
        assertFalse(PuppetJson.encodeStage("Fox", 64, 48, pins).contains("drawings"))
        val plan = PuppetStage.plan(three(), mapOf("b1" to "A", "b2" to "Wink"))
        val o = Json.parseToJsonElement(PuppetJson.encodeStage("Fox", 64, 48, pins, plan)) as JsonObject
        val d = o["drawings"] as JsonArray
        assertEquals(2, d.size)
        assertEquals("Aa", ((d[0] as JsonObject)["slot"] as JsonPrimitive).content)
        assertNull((d[0] as JsonObject)["name"])
        assertEquals("mouth-Aa.png", ((d[0] as JsonObject)["file"] as JsonPrimitive).content)
        assertEquals("button", ((d[1] as JsonObject)["slot"] as JsonPrimitive).content)
        assertEquals("Wink", ((d[1] as JsonObject)["name"] as JsonPrimitive).content)
        // The old reader still reads the pins of the new stage.
        assertEquals(pins, PuppetJson.decode(o.toString()))
    }
}
