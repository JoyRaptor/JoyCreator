package cc.joycreator.joybrush.core.brush.imports

import cc.joycreator.joybrush.core.brush.BrushException
import cc.joycreator.joybrush.core.brush.BrushValidate
import java.util.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * BIM-h: brush files damaged in every way a download or a card does it: bytes changed, runs of zeros or 0xFF, a piece
 * missing, a piece doubled, lengths that lie. Each must be refused in the importer's own way (or bring in legal brushes),
 * never with another error, a stack or memory used up, or a long wait.
 */
class DamagedBrushesTest {
    private object Codec : ImportedTipPngCodec {
        override fun encodeAlpha(width: Int, height: Int, alpha: ByteArray): ByteArray {
            val im = java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            for (i in alpha.indices) im.setRGB(i % width, i / width, ((alpha[i].toInt() and 255) shl 24) or 0xffffff)
            return java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(im, "png", it) }.toByteArray()
        }
        override fun inspect(png: ByteArray): ImportedPngDimensions = try {
            javax.imageio.ImageIO.read(png.inputStream())?.let { ImportedPngDimensions(it.width, it.height) }
        } catch (e: Exception) { null } ?: throw BrushException("not a PNG")
    }

    private fun bytes(name: String) = DamagedBrushesTest::class.java.getResourceAsStream("/arrivals/$name")!!.use { it.readBytes() }

    private fun hurt(whole: ByteArray, r: Random): ByteArray {
        var b = whole.copyOf()
        repeat(1 + r.nextInt(3)) {
            if (b.size < 16) return b
            // Lengths and counts stand near the start and near names, so half the damage lands in the first part.
            val at = if (r.nextBoolean()) r.nextInt(minOf(b.size, 4096)) else r.nextInt(b.size)
            val n = minOf(b.size - at, 1 + r.nextInt(if (r.nextBoolean()) 4 else 200))
            when (r.nextInt(7)) {
                0 -> b[at] = r.nextInt(256).toByte()
                1 -> b.fill(0, at, at + n)
                2 -> b.fill(-1, at, at + n)
                3 -> b = b.copyOf(at)
                4 -> b = b.copyOfRange(0, at) + b.copyOfRange(at + n, b.size)
                5 -> b = b.copyOfRange(0, at + n) + b.copyOfRange(at, b.size)
                else -> { b[at] = 0x7F; for (k in 1 until minOf(4, b.size - at)) b[at + k] = -1 }
            }
        }
        return b
    }

    private fun every(name: String, times: Int, convert: (ByteArray) -> MaterializedImportLibrary) {
        val whole = bytes(name)
        val bad = ArrayList<String>()
        for (seed in 0 until times) {
            val b = hurt(whole, Random(seed.toLong()))
            val t = System.nanoTime()
            try {
                for (x in convert(b).brushes) {
                    val wrong = BrushValidate.validate(x.preset)
                    if (wrong.isNotEmpty()) bad += "$name $seed: ${x.preset.name}: $wrong"
                }
            } catch (e: BrushException) {
                // refused, as it should be
            } catch (e: Throwable) {
                bad += "$name $seed: $e at ${e.stackTrace.firstOrNull { "joycreator" in it.className }}"
            }
            val ms = (System.nanoTime() - t) / 1_000_000
            if (ms > 8000) bad += "$name $seed took $ms ms"
        }
        assertTrue(bad.isEmpty(), "${bad.size}: " + bad.take(12).joinToString("\n"))
    }

    @Test fun photoshop() = every("Photoshop set.abr", 1500) { AbrImport.convertWithAssets(it, "p", Codec) }
    @Test fun oldPhotoshop() = every("Photoshop old.abr", 1500) { AbrImport.convertWithAssets(it, "p", Codec) }
    @Test fun procreate() = every("Procreate set.brushset", 1000) { ProcreateImport.convertBrushSetWithAssets(it, "p", Codec) }
    @Test fun krita() = every("Krita set.bundle", 1000) { KritaImport.convertBundleWithAssets(it, "p", Codec) }

    @Test fun nothingAtAllIsRefused() {
        val nothing = ByteArray(0)
        for (f in listOf<() -> Any>({ AbrImport.convertWithAssets(nothing, "p", Codec) }, { ProcreateImport.convertBrushSetWithAssets(nothing, "p", Codec) },
            { ProcreateImport.convertBrushWithAssets(nothing, "p", Codec) }, { KritaImport.convertBundleWithAssets(nothing, "p", Codec) },
            { MypaintImport.convert("", "p", "x") }, { MypaintImport.convert("[".repeat(200_000), "p", "x") },
            { MypaintImport.convert("{\"a\":".repeat(200_000), "p", "x") })) {
            val e = runCatching { f() }.exceptionOrNull()
            assertTrue(e is BrushException, "$e")
        }
    }
}
