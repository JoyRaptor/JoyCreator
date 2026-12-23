package cc.joycreator.joybrush.core.brush.imports

import cc.joycreator.joybrush.core.brush.BrushValidate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * IMP-b: Procreate brushes whose `Brush.archive` is in the real NSKeyedArchiver layout, written by CPython's binary
 * plist writer (`tools/make_test_procreate.py`, files in `resources/procreate/`), not by Joy Brush's own fixture code.
 *
 * In that layout the file's top object is `{$archiver, $version, $top: {root: UID}, $objects}`, `$objects[0]` is the
 * string `"$null"`, and every reference inside an archived object is a UID: an index into the `$objects` ARRAY, not
 * into the binary plist's flat object table (where containers point at their members by a different kind of
 * reference). Strings and arrays are their own `$objects` entries; an array is an `NSArray` object,
 * `{NS.objects: [UIDs], $class: UID}`. A reader that mixes the two kinds of reference reads the wrong values or
 * refuses, which no fixture written by that same reader's authors could show.
 *
 * What this does not prove: that Procreate names its keys and units as the importer expects. Only a `.brush` that
 * Procreate wrote can show that.
 */
class ProcreateRealLayoutTest {

    private fun bytes(name: String): ByteArray =
        ProcreateRealLayoutTest::class.java.getResourceAsStream("/procreate/$name")!!.use { it.readBytes() }

    @Test
    fun aRealLayoutArchiveReadsItsValuesAndItsCurve() {
        val lib = ProcreateImport.convertBrush(bytes("TEST Round.brush"), "pack")
        assertEquals(0, lib.refused.size, lib.summary())
        val p = lib.brushes.single().preset
        assertEquals("TEST Round", p.name)
        assertEquals("jb-tools test", p.author)
        assertEquals(23f, p.size.base)
        assertEquals(17f, p.tip.angle.base)
        assertEquals("procreate", p.sourceFormat)
        assertEquals(emptyList(), BrushValidate.validate(p))
        // The pressure-size curve is an NSArray of "{x, y}" strings: three points came through.
        val curve = p.size.inputs.firstOrNull { it.input == cc.joycreator.joybrush.core.brush.BrushInput.pressure }
        assertEquals(listOf(listOf(0f, 0.5f), listOf(0.5f, 0.675f), listOf(1f, 1f)), curve?.curve, "the NSArray curve at its slider's half: ${p.size.inputs}")
    }

    @Test
    fun aSecondRealLayoutBrushWithAGrainReads() {
        val lib = ProcreateImport.convertBrush(bytes("TEST Pastel.brush"), "pack")
        assertEquals(0, lib.refused.size, lib.summary())
        val p = lib.brushes.single().preset
        assertEquals("TEST Pastel", p.name)
        assertEquals(31f, p.size.base)
    }

    @Test
    fun aRealLayoutBrushsetReadsEveryBrushInItsPlistsOrderAndItsName() {
        val lib = ProcreateImport.convertBrushSet(bytes("TEST set.brushset"), "pack")
        assertEquals(0, lib.refused.size, lib.summary())
        // brushset.plist is a plain binary plist (not an archive) listing the UUID folders: Ink, Round, Pastel.
        // The set's name leads each brush's name (Decision 16), so the set name was read too.
        assertEquals(listOf("TEST set · TEST Ink", "TEST set · TEST Round", "TEST set · TEST Pastel"), lib.brushes.map { it.preset.name })
        assertEquals(listOf(9f, 23f, 31f), lib.brushes.map { it.preset.size.base })
    }
}
