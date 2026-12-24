package cc.joycreator.joybrush.core.brush.imports

import cc.joycreator.joybrush.core.brush.BrushException
import cc.joycreator.joybrush.core.brush.FrozenBrushPngs
import cc.joycreator.joybrush.core.brush.SampleCoverage
import cc.joycreator.joybrush.core.brush.SampleMaskLimits
import cc.joycreator.joybrush.core.brush.SampledTipSpec
import cc.joycreator.joybrush.core.brush.TipSpec

data class ImportedPngDimensions(val width: Int, val height: Int)

/** Platform boundary: inspect validates the complete PNG container, not just an IHDR claim. */
interface ImportedTipPngCodec {
    fun encodeAlpha(width: Int, height: Int, alpha: ByteArray): ByteArray
    fun inspect(png: ByteArray): ImportedPngDimensions
}

/** Explicit PNG interpretation; importing never guesses a mask convention from its file name. */
data class MaterializedImportOptions(val coverage: SampleCoverage = SampleCoverage.alpha, val invert: Boolean = false)

/** A converted definition with its real, detached PNGs. Duplicate brush names cannot alias assets. */
class MaterializedBrushImport internal constructor(val result: ImportResult, val images: FrozenBrushPngs) {
    val preset get() = result.preset
    val warnings get() = result.warnings
    val assets: Map<String, ByteArray> get() = images.paths.associateWith { images.requirePng(it) }
}

data class MaterializedImportLibrary(val brushes: List<MaterializedBrushImport>, val refused: List<RefusedBrush>) {
    fun library(): ImportLibrary = ImportLibrary(brushes.map { it.result }, refused)
}

/** One bounded opt-in conversion. Existing import signatures never create this session. */
internal class MaterializedImportSession(private val codec: ImportedTipPngCodec,
                                         private val options: MaterializedImportOptions = MaterializedImportOptions()) {
    private val limits = FrozenBrushPngs.Limits()
    /** All of one file's tip pictures together. A big set of real tips passes the 32 MB one brush may hold. */
    private val mostTogether = 96L * 1024 * 1024
    private val kept = ArrayList<FrozenBrushPngs>()
    private var encodedBytes = 0L

    internal class Png(val bytes: ByteArray, val dimensions: ImportedPngDimensions)

    fun png(bytes: ByteArray): Png {
        if (bytes.isEmpty() || bytes.size > limits.maxBytesPerImage)
            throw BrushException("the sampled tip PNG exceeds ${limits.maxBytesPerImage} encoded bytes")
        val size = codec.inspect(bytes)
        dimensions(size.width, size.height)
        return Png(bytes, size)
    }

    /** The picture as a PNG, made smaller by whole steps until its longer side is at most [longest] (and the engine's own limit). */
    fun alpha(width: Int, height: Int, bytes: ByteArray, longest: Int = SampleMaskLimits.MAX_IMAGE_DIMENSION): Png {
        val most = minOf(longest, SampleMaskLimits.MAX_IMAGE_DIMENSION)
        if (width > 0 && height > 0 && maxOf(width, height) > most && bytes.size.toLong() == width.toLong() * height)
            return smaller(width, height, bytes, (maxOf(width, height) + most - 1) / most)
        dimensions(width, height)
        if (bytes.size.toLong() != width.toLong() * height) throw BrushException("the sampled tip has incomplete alpha pixels")
        val result = png(codec.encodeAlpha(width, height, bytes))
        if (result.dimensions != ImportedPngDimensions(width, height))
            throw BrushException("the sampled tip PNG encoder changed its source dimensions")
        return result
    }

    /** Every [step] x [step] block averaged into one; a block at the edge counts its missing part as empty. */
    private fun smaller(width: Int, height: Int, bytes: ByteArray, step: Int): Png {
        val w = (width + step - 1) / step
        val h = (height + step - 1) / step
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0
            for (sy in y * step until minOf((y + 1) * step, height)) for (sx in x * step until minOf((x + 1) * step, width))
                sum += bytes[sy * width + sx].toInt() and 0xFF
            out[y * w + x] = ((sum + step * step / 2) / (step * step)).toByte()
        }
        return alpha(w, h, out)
    }

    fun tip(tip: TipSpec): TipSpec = tip.copy(source = "image", image = TIP_FILE,
        sampled = SampledTipSpec(listOf(TIP_FILE), coverage = options.coverage, invert = options.invert))

    /** Call only after the entire definition passes validation; a refused brush reserves no assets. */
    fun record(result: ImportResult, png: Png?, second: Png? = null): ImportResult {
        val pictures = listOfNotNull(png?.let { TIP_FILE to it.bytes }, second?.let { SECOND_FILE to it.bytes }).toMap()
        val bytes = pictures.values.sumOf { it.size.toLong() }
        if (bytes > mostTogether - encodedBytes)
            throw BrushException("the imported pack exceeds $mostTogether materialized PNG bytes")
        val frozen = if (pictures.isEmpty()) FrozenBrushPngs.empty() else FrozenBrushPngs.snapshot(pictures, limits)
        kept.add(frozen); encodedBytes += bytes
        return result
    }

    fun finish(library: ImportLibrary): MaterializedImportLibrary {
        check(kept.size == library.brushes.size) { "materialized import result order changed" }
        return MaterializedImportLibrary(library.brushes.mapIndexed { i, result -> MaterializedBrushImport(result, kept[i]) },
            library.refused.toList())
    }

    private fun dimensions(width: Int, height: Int) {
        if (width !in 1..SampleMaskLimits.MAX_IMAGE_DIMENSION || height !in 1..SampleMaskLimits.MAX_IMAGE_DIMENSION ||
            width.toLong() * height > SampleMaskLimits.MAX_TOTAL_SOURCE_PIXELS)
            throw BrushException("the sampled tip exceeds ${SampleMaskLimits.MAX_IMAGE_DIMENSION}px or the decoded pixel budget")
    }

    companion object {
        const val TIP_FILE = "tip.png"
        /** A second tip's picture (Photoshop's Dual Brush). */
        const val SECOND_FILE = "tip2.png"
    }
}
