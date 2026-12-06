package cc.joycreator.joybrush.core.brush

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.*
import kotlin.test.*

/**
 * WC-COMPLETE, the original grainy-preset look. The owner approved the watercolour proof of concept, whose wash is its
 * backdrop drawn down to a 512 px tile (`textureMask`), softening the blotches. The phone read the 1254 px original, so
 * its wash had hard-edged blotches: the PC look check (`joybrush/tools/watercolour_check.js --poc`, same pooling, same
 * paper and grain) scored 1.7 to 1.9 against the proof, and 0.5 to 0.8 with the proof's own 512 px tile.
 * Lines saved before keep the file their frozen brush names (`backdrop.png`), so their look never changes.
 */
class WatercolourPresetLookTest {
    private val wash = "watercolour/poc25/backdrop512.png"
    private val presets = listOf("brushes/watercolour/brush.json", "brushes/lines/watercolour.json")

    @Test fun shippedWatercolourLinePresetsUseTheApprovedWash() {
        for (path in presets) {
            val brush = Json.parseToJsonElement(File(joybrushRoot(), path).readText()).jsonObject
            assertEquals(wash, brush.getValue("watercolour").jsonObject.getValue("backdrop").jsonPrimitive.content, path)
        }
    }

    @Test fun approvedWashIsTheRecordedTileAndTheOldOneStays() {
        val manifest = Json.parseToJsonElement(File(joybrushRoot(), "assets/watercolour/poc25/manifest.json").readText()).jsonObject
        val sums = manifest.getValue("checksums").jsonArray.associate {
            it.jsonObject.getValue("file").jsonPrimitive.content to it.jsonObject.getValue("pngSha256").jsonPrimitive.content
        }
        for (name in listOf("backdrop512.png", "backdrop.png")) {
            val file = File(joybrushRoot(), "assets/watercolour/poc25/$name")
            assertTrue(file.isFile, "$name must ship: saved lines name it")
            val actual = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
            assertEquals(sums.getValue(name), actual, name)
        }
        // A saved line with no backdrop written decodes to the default; the default must stay the old file.
        assertEquals("watercolour/poc25/backdrop.png", WatercolourSpec().backdrop)
    }
}
