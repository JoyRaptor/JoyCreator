package cc.joycreator.joybrush.core.puppet

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** W1-P026: the pins a drawing hands to the Avatar room. Each test breaks one rule and checks the set holds. */
class PuppetPinsTest {

    private fun two() = PuppetPinMath.place(PuppetPinMath.place(PuppetPins(), "head", 0.5f, 0.2f), "hips", 0.5f, 0.6f)

    @Test
    fun placeAddsThenMovesOnePinPerRole() {
        val a = PuppetPinMath.place(PuppetPins(), "head", 0.5f, 0.2f)
        val b = PuppetPinMath.place(a, "head", 0.4f, 0.3f)
        assertEquals(listOf(PuppetPin("head", 0.4f, 0.3f)), b.pins)
    }

    @Test
    fun placeKeepsOrder() {
        val s = PuppetPinMath.place(two(), "head", 0.1f, 0.1f)
        assertEquals(listOf("head", "hips"), s.pins.map { it.role })
    }

    @Test
    fun placeClampsToThePicture() {
        val s = PuppetPinMath.place(PuppetPins(), "tail", -3f, 9f)
        assertEquals(PuppetPin("tail", 0f, 1f), s.of("tail"))
    }

    @Test
    fun placeRefusesNaNInfinityAndUnknownRoles() {
        val s = two()
        assertSame(s, PuppetPinMath.place(s, "head", Float.NaN, 0.5f))
        assertSame(s, PuppetPinMath.place(s, "head", 0.5f, Float.POSITIVE_INFINITY))
        assertSame(s, PuppetPinMath.place(s, "elbow", 0.5f, 0.5f))
    }

    @Test
    fun moveOnlyMovesAPinThatExists() {
        val s = two()
        assertSame(s, PuppetPinMath.move(s, "tail", 0.5f, 0.5f))
        assertEquals(PuppetPin("hips", 1f, 0f), PuppetPinMath.move(s, "hips", 2f, -1f).of("hips"))
    }

    @Test
    fun removeTakesOnlyThatRole() {
        val s = PuppetPinMath.remove(two(), "head")
        assertEquals(listOf("hips"), s.pins.map { it.role })
        assertSame(s, PuppetPinMath.remove(s, "head"))
    }

    @Test
    fun pickFindsTheNearestWithinSlop() {
        val s = two()
        assertEquals("head", PuppetPinMath.pick(s, 0.52f, 0.25f, 0.1f)?.role)
        assertEquals("hips", PuppetPinMath.pick(s, 0.5f, 0.45f, 0.2f)?.role)
        assertNull(PuppetPinMath.pick(s, 0.9f, 0.9f, 0.1f))
        assertNull(PuppetPinMath.pick(s, Float.NaN, 0.2f, 0.1f))
    }

    @Test
    fun pickMeasuresInTheGivenSize() {
        // A wide picture: 0.05 across is 50 px, too far for a 20 px slop, though 0.05 < 0.1 unscaled.
        val s = PuppetPinMath.place(PuppetPins(), "head", 0.5f, 0.5f)
        assertNull(PuppetPinMath.pick(s, 0.55f, 0.5f, 20f, w = 1000f, h = 100f))
        assertEquals("head", PuppetPinMath.pick(s, 0.5f, 0.6f, 20f, w = 1000f, h = 100f)?.role)
    }

    @Test
    fun sidecarRoundTrips() {
        val s = two()
        assertEquals(s, PuppetJson.decode(PuppetJson.encodeSidecar(s)))
    }

    @Test
    fun stageMatchesTheContract() {
        val o = Json.parseToJsonElement(PuppetJson.encodeStage("Fox \"Red\"", 640, 480, two())) as JsonObject
        assertEquals("joybrush.puppet/1", (o["format"] as JsonPrimitive).content)
        assertEquals("Fox \"Red\"", (o["name"] as JsonPrimitive).content)
        assertEquals("640", (o["w"] as JsonPrimitive).content)
        assertEquals("480", (o["h"] as JsonPrimitive).content)
        assertEquals(two(), PuppetJson.decode(o.toString()))
    }

    @Test
    fun decodeSkipsWhatItCannotUse() {
        assertTrue(PuppetJson.decode(null).isEmpty)
        assertTrue(PuppetJson.decode("not json").isEmpty)
        assertTrue(PuppetJson.decode("""{"format":"other/1","pins":[{"role":"head","x":0.5,"y":0.5}]}""").isEmpty)
        val s = PuppetJson.decode("""{"format":"joybrush.puppet/1","pins":[
            {"role":"head","x":0.5,"y":0.2},{"role":"head","x":0.9,"y":0.9},{"role":"wing","x":0.1,"y":0.1},
            {"role":"tail","x":"NaN","y":0.5},{"role":"hips"},7,{"role":"footL","x":4,"y":-1}]}""")
        assertEquals(listOf(PuppetPin("head", 0.5f, 0.2f), PuppetPin("footL", 1f, 0f)), s.pins)
    }
}
