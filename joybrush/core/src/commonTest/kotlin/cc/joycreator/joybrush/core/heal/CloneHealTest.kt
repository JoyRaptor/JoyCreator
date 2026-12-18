package cc.joycreator.joybrush.core.heal

import cc.joycreator.joybrush.core.paint.Tiles
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** GOTO-e: the clone brush copies from the source point; heal copies texture but takes the tone around; spot heal finds a source. */
class CloneHealTest {
    private val tiles = HashMap<Long, ByteArray>()
    private val read: (Long) -> ByteArray? = { tiles[it] }

    private fun set(x: Int, y: Int, r: Int, g: Int, b: Int, a: Int = 255) {
        val key = Tiles.key(x.floorDiv(Tiles.SIZE), y.floorDiv(Tiles.SIZE))
        val t = tiles.getOrPut(key) { ByteArray(Tiles.SIZE * Tiles.SIZE * 4) }
        val o = (y.mod(Tiles.SIZE) * Tiles.SIZE + x.mod(Tiles.SIZE)) * 4
        t[o] = r.toByte(); t[o + 1] = g.toByte(); t[o + 2] = b.toByte(); t[o + 3] = a.toByte()
    }

    private fun fill(x0: Int, y0: Int, w: Int, h: Int, r: Int, g: Int, b: Int) {
        for (y in y0 until y0 + h) for (x in x0 until x0 + w) set(x, y, r, g, b)
    }

    private fun at(t: Map<Long, ByteArray>, x: Int, y: Int): List<Int> {
        val key = Tiles.key(x.floorDiv(Tiles.SIZE), y.floorDiv(Tiles.SIZE))
        val bytes = t[key] ?: tiles[key] ?: return listOf(0, 0, 0, 0)
        val o = (y.mod(Tiles.SIZE) * Tiles.SIZE + x.mod(Tiles.SIZE)) * 4
        return (0 until 4).map { bytes[o + it].toInt() and 0xFF }
    }

    @Test fun cloneCopiesFromTheSourcePoint() {
        fill(0, 0, 300, 300, 200, 200, 200)
        fill(20, 20, 40, 40, 200, 0, 0)      // a red square at the source
        val r = CloneHeal.stroke(read, listOf(240.0 to 40.0), 30.0, dx = -200.0, dy = 0.0, hardness = 1.0)
        assertTrue(r is CloneHeal.Result.Changed)
        assertEquals(listOf(200, 0, 0, 255), at(r.tiles, 240, 40), "the centre shows the red it copied")
        assertEquals(listOf(200, 200, 200, 255), at(r.tiles, 240, 100), "outside the brush unchanged")
        assertTrue(r.tiles.keys.contains(Tiles.key(0, 0)), "the change lands in the tile it touched")
    }

    @Test fun onAnEmptyLayerAboveAPhotoItCopiesThePhotoOntoThatLayer() {
        fill(0, 0, 300, 300, 200, 200, 200)
        fill(20, 20, 40, 40, 200, 0, 0)      // the photo, on the layer below
        val empty: (Long) -> ByteArray? = { null }
        val seen = CloneHeal.over(listOf(1f to read, 1f to empty))
        val r = CloneHeal.stroke(empty, listOf(240.0 to 40.0), 30.0, dx = -200.0, dy = 0.0, hardness = 1.0, sample = seen)
        assertTrue(r is CloneHeal.Result.Changed)
        val key = Tiles.key(0, 0)
        val o = (40 * Tiles.SIZE + 240) * 4
        assertEquals(listOf(200, 0, 0, 255), (0 until 4).map { r.tiles.getValue(key)[o + it].toInt() and 0xFF }, "the red lands on the empty layer")
        val far = (100 * Tiles.SIZE + 240) * 4
        assertEquals(0, r.tiles.getValue(key)[far + 3].toInt() and 0xFF, "outside the brush the layer stays empty, the photo untouched")
        assertEquals(listOf(200, 200, 200, 255), at(emptyMap(), 240, 100), "the photo itself is not changed")
    }

    @Test fun layersShowThroughOneAnotherAtTheirOpacity() {
        fill(0, 0, 4, 4, 0, 0, 200)
        val top = HashMap<Long, ByteArray>()
        top[Tiles.key(0, 0)] = ByteArray(Tiles.SIZE * Tiles.SIZE * 4).also { it[0] = 200.toByte(); it[3] = 255.toByte() }
        val seen = CloneHeal.over(listOf(1f to read, 0.5f to { k: Long -> top[k] }))(Tiles.key(0, 0))!!
        assertEquals(listOf(100, 0, 100, 255), (0 until 4).map { seen[it].toInt() and 0xFF }, "half red over blue")
    }

    @Test fun aStrokeOverItsOwnCopyNeverSmears() {
        fill(0, 0, 300, 100, 100, 100, 100)
        fill(0, 0, 10, 100, 250, 250, 0)   // a yellow band at the left
        // a stroke left to right with the source 20 px behind: it copies the layer as it was, so the band repeats once
        val dabs = (40..120 step 4).map { it.toDouble() to 50.0 }
        val r = CloneHeal.stroke(read, dabs, 6.0, dx = -40.0, dy = 0.0, hardness = 1.0) as CloneHeal.Result.Changed
        assertEquals(listOf(250, 250, 0, 255), at(r.tiles, 44, 50), "the band copied to where the stroke began")
        assertEquals(listOf(100, 100, 100, 255), at(r.tiles, 110, 50), "and not dragged along the stroke")
    }

    @Test fun noSourceIsRefusedInWords() {
        val r = CloneHeal.stroke(read, listOf(10.0 to 10.0), 5.0, 0.0, 0.0)
        assertTrue(r is CloneHeal.Result.Refused && "source" in r.sentence)
    }

    @Test fun tooBigAStrokeIsRefusedInWords() {
        val r = CloneHeal.stroke(read, listOf(0.0 to 0.0, 3000.0 to 3000.0), 20.0, 10.0, 0.0)
        assertTrue(r is CloneHeal.Result.Refused)
    }

    @Test fun healKeepsTheTextureButTakesTheToneAround() {
        // left half dark (60), right half light (180); a checker texture of +/-20 on the dark side
        for (y in 0 until 200) for (x in 0 until 400) {
            val base = if (x < 200) 60 else 180
            val tex = if (x < 200 && (x / 4 + y / 4) % 2 == 0) 20 else 0
            set(x, y, base + tex, base + tex, base + tex)
        }
        set(300, 100, 0, 0, 0)   // a blemish on the light side
        val plain = CloneHeal.stroke(read, listOf(300.0 to 100.0), 12.0, dx = -200.0, dy = 0.0, hardness = 0.8) as CloneHeal.Result.Changed
        val healed = CloneHeal.stroke(read, listOf(300.0 to 100.0), 12.0, dx = -200.0, dy = 0.0, hardness = 0.8, heal = true) as CloneHeal.Result.Changed
        val p = at(plain.tiles, 300, 100)[0]
        val h = at(healed.tiles, 300, 100)[0]
        assertTrue(p < 100, "a plain clone brings the dark side's tone ($p)")
        assertTrue(abs(h - 180) <= 25, "heal takes the light tone around the blemish ($h)")
        // the texture comes along: two neighbouring pixels of the checker still differ
        val a = at(healed.tiles, 298, 100)[0]; val b = at(healed.tiles, 302, 100)[0]
        assertTrue(abs(a - b) >= 10, "the copied texture survives the tone shift ($a vs $b)")
        assertTrue(at(healed.tiles, 300, 100)[0] > 120, "the blemish is gone")
    }

    @Test fun spotHealFindsASourceLikeTheSurroundings() {
        fill(0, 0, 300, 300, 120, 160, 200)
        fill(0, 0, 300, 60, 0, 0, 0)          // black above: a bad place to copy from
        fill(140, 140, 6, 6, 255, 0, 0)        // the spot
        val dabs = listOf(143.0 to 143.0)
        val src = CloneHeal.autoSource(read, dabs, 10.0)!!
        val r = CloneHeal.stroke(read, dabs, 10.0, src.first, src.second, heal = true) as CloneHeal.Result.Changed
        val c = at(r.tiles, 143, 143)
        assertTrue(abs(c[0] - 120) <= 12 && abs(c[1] - 160) <= 12 && abs(c[2] - 200) <= 12, "the spot is gone: $c, source $src")
    }

    @Test fun softEdgesFade() {
        val cover = CloneHeal.coverage(listOf(10.0 to 10.0), 10.0, 0.0, 0, 0, 20, 20)
        assertTrue(cover[10 * 20 + 10] > 0.95f)
        assertTrue(cover[10 * 20 + 17] in 0.01f..0.5f)
        assertEquals(0f, cover[0])
    }
}
