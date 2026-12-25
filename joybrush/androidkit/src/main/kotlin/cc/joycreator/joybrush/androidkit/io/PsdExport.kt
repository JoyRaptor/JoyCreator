package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.androidkit.io.OraExport.opacityOf
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.doc.BlendMode
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.render.RegionRenderer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * One layer of a Photoshop file: straight (not premultiplied) RGBA8, `w * h * 4` bytes, row 0 at the top, covering the
 * whole picture. [blendKey] is the four-letter PSD blend key (see [PsdWriter.blendKey]).
 */
class PsdLayer(val name: String, val opacity: Float, val blendKey: String, val rgba: ByteArray)

/** A [PsdLayer] whose pixels are asked for a band of rows at a time: [rows] answers `w * rows * 4` bytes from row `y`. */
class PsdBandLayer(val name: String, val opacity: Float, val blendKey: String, val rows: (y: Int, rows: Int) -> ByteArray)

/**
 * The `.psd` file (JBX-19): the drawing in layers that Photoshop, Krita, GIMP, Affinity and Clip Studio all open. Pure bytes
 * in, bytes out, so a host test can read the file back with no Photoshop in the room.
 *
 * Version 1 (not the big PSB), 8 bits, RGB, every layer the full size of the picture at (0, 0), RLE (PackBits) packed
 * because a mostly clear layer then costs a few bytes instead of 16 MB. A flattened "composite" image is written too, with
 * an alpha channel, which is what a viewer that ignores layers shows. Layer names are written twice: the old 8-bit name
 * (non-ASCII turned into `?`) and a `luni` block with the real UTF-16 name.
 */
object PsdWriter {
    /** A PSD (not PSB) side is at most 30000 pixels. */
    const val MAX_SIDE = 30000

    /** [layers] bottom first (the order JoyBrush keeps them in); the PSD records run bottom first too. */
    fun write(out: OutputStream, w: Int, h: Int, layers: List<PsdLayer>, merged: ByteArray) {
        require(w in 1..MAX_SIDE && h in 1..MAX_SIDE) { "a Photoshop file side is 1 to $MAX_SIDE pixels, not ${w}x$h" }
        require(merged.size == w * h * 4) { "the flattened image is the wrong size" }
        for (layer in layers) require(layer.rgba.size == w * h * 4) { "layer \"${layer.name}\" is the wrong size" }
        fun cut(all: ByteArray): (Int, Int) -> ByteArray = { y, n -> all.copyOfRange(y * w * 4, (y + n) * w * 4) }
        writeInBands(out, w, h, 64, layers.map { PsdBandLayer(it.name, it.opacity, it.blendKey, cut(it.rgba)) }, cut(merged))
    }

    /**
     * The same file from pictures handed over a band of rows at a time, so no layer and no flattened picture is ever held
     * whole: a 48 MB layer a time ran a small phone out of memory (INT-psd-mem, 12-23). Each band is packed at once into
     * four spool files in [spoolDir], one a channel, which are then read back in the order the file wants them. Every band
     * is asked for before the first byte reaches [out], so a refusal from a layer leaves [out] untouched.
     */
    fun writeInBands(out: OutputStream, w: Int, h: Int, bandRows: Int, layers: List<PsdBandLayer>,
        merged: (y: Int, rows: Int) -> ByteArray, spoolDir: File? = null) {
        require(w in 1..MAX_SIDE && h in 1..MAX_SIDE) { "a Photoshop file side is 1 to $MAX_SIDE pixels, not ${w}x$h" }
        require(layers.size <= 32767) { "a Photoshop file holds at most 32767 layers" }
        require(bandRows >= 1)
        for (layer in layers) require(layer.blendKey.length == 4) { "blend key must be four characters" }
        val spools = ArrayList<File>(4)
        try {
            repeat(4) { spools.add(File.createTempFile("psd-", ".channel", spoolDir)) }
            /** Packs one picture into the spools; answers each channel's row lengths. */
            fun pack(sinks: List<OutputStream>, onWhite: Boolean = false, source: (Int, Int) -> ByteArray): Array<IntArray> {
                val counts = Array(4) { IntArray(h) }
                val row = ByteArray(w)
                var y = 0
                while (y < h) {
                    val n = minOf(bandRows, h - y)
                    val px = source(y, n)
                    require(px.size == w * n * 4) { "a band of the picture is the wrong size" }
                    for (c in 0 until 4) for (r in 0 until n) {
                        val base = r * w * 4 + c
                        if (!onWhite || c == 3) for (x in 0 until w) row[x] = px[base + x * 4]
                        else for (x in 0 until w) {
                            val a = px[r * w * 4 + x * 4 + 3].toInt() and 0xFF
                            row[x] = (((px[base + x * 4].toInt() and 0xFF) * a + 255 * (255 - a) + 127) / 255).toByte()
                        }
                        val packed = packBits(row)
                        counts[c][y + r] = packed.size
                        sinks[c].write(packed)
                    }
                    y += n
                }
                return counts
            }
            val sinks = spools.map { it.outputStream().buffered(1 shl 16) }
            val layerCounts: List<Array<IntArray>>
            val mergedCounts: Array<IntArray>
            try {
                layerCounts = layers.map { pack(sinks, source = it.rows) }
                // Photoshop keeps the flat picture laid on white with its see-through part as a channel, and readers take the
                // white out again. Written plain, a line's soft edge came back wrong and a preview without the channel was black.
                mergedCounts = pack(sinks, onWhite = true, source = merged)
            } finally { for (s in sinks) s.close() }

            // ---- layer records (small), then the sizes the header needs
            val records = ByteArrayOutputStream(1024)
            // A negative count means "the first alpha channel is the merged image's transparency".
            records.i16(-layers.size)
            var pixelBytes = 0L
            for ((i, layer) in layers.withIndex()) {
                records.u32(0); records.u32(0); records.u32(h); records.u32(w) // top, left, bottom, right
                records.u16(4)
                val ids = intArrayOf(0, 1, 2, -1)
                for (c in 0 until 4) {
                    val len = 2 + h * 2 + layerCounts[i][c].sum()
                    pixelBytes += len
                    records.i16(ids[c]); records.u32(len)
                }
                records.ascii("8BIM"); records.ascii(layer.blendKey)
                records.u8((opacityOf01(layer.opacity) * 255f + 0.5f).toInt()); records.u8(0); records.u8(0); records.u8(0)
                val extra = ByteArrayOutputStream(64)
                extra.u32(0) // layer mask data
                extra.u32(0) // blending ranges
                extra.write(pascal(layer.name))
                val luni = unicodeName(layer.name)
                extra.ascii("8BIM"); extra.ascii("luni"); extra.u32(luni.size); extra.write(luni)
                records.u32(extra.size()); records.write(extra.toByteArray())
            }
            val pad = ((records.size() + pixelBytes) % 2).toInt()
            val infoSize = records.size() + pixelBytes + pad
            require(infoSize <= Int.MAX_VALUE - 8) { "the layers are too big for a Photoshop file" }

            val inputs = spools.map { it.inputStream().buffered(1 shl 16) }
            try {
                val buffer = ByteArray(1 shl 16)
                fun copy(c: Int, length: Long) {
                    var left = length
                    while (left > 0) {
                        val got = inputs[c].read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                        if (got < 0) throw IOException("a spooled layer came back short")
                        out.write(buffer, 0, got)
                        left -= got
                    }
                }
                fun countsOf(counts: IntArray) = ByteArrayOutputStream(h * 2).also { for (n in counts) it.u16(n) }.toByteArray()
                val o = ByteArrayOutputStream(64)
                // ---- header
                o.ascii("8BPS"); o.u16(1); o.zeros(6); o.u16(4); o.u32(h); o.u32(w); o.u16(8); o.u16(3)
                o.u32(0) // colour mode data
                o.u32(0) // image resources
                // ---- layer and mask information
                o.u32((infoSize + 8).toInt()); o.u32(infoSize.toInt())
                out.write(o.toByteArray())
                out.write(records.toByteArray())
                for (counts in layerCounts) for (c in 0 until 4) {
                    out.write(byteArrayOf(0, 1)); out.write(countsOf(counts[c])); copy(c, counts[c].sumOf { it.toLong() })
                }
                if (pad != 0) out.write(0)
                out.write(byteArrayOf(0, 0, 0, 0)) // global layer mask info
                // ---- the flattened image: one compression word, every row count, then the rows, plane by plane
                out.write(byteArrayOf(0, 1))
                for (c in 0 until 4) out.write(countsOf(mergedCounts[c]))
                for (c in 0 until 4) copy(c, mergedCounts[c].sumOf { it.toLong() })
                out.flush()
            } finally { for (s in inputs) s.close() }
        } finally { for (f in spools) f.delete() }
    }

    private fun opacityOf01(v: Float) = if (v.isNaN() || v < 0f) 0f else if (v > 1f) 1f else v

    /**
     * The four-letter PSD blend key for [mode], or null when a PSD has no such mode (only "erase below"). Written out by name
     * with no `else`, so a new blend mode cannot be added without the compiler stopping here.
     */
    fun blendKey(mode: BlendMode): String? = when (mode) {
        BlendMode.NORMAL -> "norm"
        BlendMode.MULTIPLY -> "mul "
        BlendMode.SCREEN -> "scrn"
        BlendMode.OVERLAY -> "over"
        BlendMode.ADD -> "lddg"
        BlendMode.DARKEN -> "dark"
        BlendMode.LIGHTEN -> "lite"
        BlendMode.ERASE_BELOW -> null
        BlendMode.DIFFERENCE -> "diff"
        BlendMode.COLOR -> "colr"
        BlendMode.COLOR_DODGE -> "div "
        BlendMode.COLOR_BURN -> "idiv"
        BlendMode.LINEAR_BURN -> "lbrn"
        BlendMode.HARD_LIGHT -> "hLit"
        BlendMode.SOFT_LIGHT -> "sLit"
        BlendMode.VIVID_LIGHT -> "vLit"
        BlendMode.LINEAR_LIGHT -> "lLit"
        BlendMode.PIN_LIGHT -> "pLit"
        BlendMode.HARD_MIX -> "hMix"
        BlendMode.EXCLUSION -> "smud"
        BlendMode.SUBTRACT -> "fsub"
        BlendMode.DIVIDE -> "fdiv"
        BlendMode.DARKER_COLOR -> "dkCl"
        BlendMode.LIGHTER_COLOR -> "lgCl"
        BlendMode.HUE -> "hue "
        BlendMode.SATURATION -> "sat "
        BlendMode.LUMINOSITY -> "lum "
    }

    /** PackBits: a run of 2 to 128 equal bytes is (1 - n, byte); anything else is (n - 1, n literal bytes) up to 128. */
    fun packBits(src: ByteArray): ByteArray {
        val o = ByteArrayOutputStream(src.size + src.size / 128 + 2)
        var i = 0
        val n = src.size
        while (i < n) {
            var run = 1
            while (i + run < n && run < 128 && src[i + run] == src[i]) run++
            if (run >= 2) {
                o.write(1 - run); o.write(src[i].toInt()); i += run
            } else {
                var len = 1
                // keep a literal going until the next byte begins a run of 2 or the literal is full
                while (i + len < n && len < 128 && !(i + len + 1 < n && src[i + len] == src[i + len + 1])) len++
                o.write(len - 1); o.write(src, i, len); i += len
            }
        }
        return o.toByteArray()
    }

    /** A Pascal string padded so length byte plus text is a multiple of four; non-ASCII becomes `?`, at most 255 bytes. */
    private fun pascal(name: String): ByteArray {
        val ascii = name.map { if (it.code in 32..126) it.code.toByte() else '?'.code.toByte() }.take(255)
        val len = 1 + ascii.size
        val o = ByteArrayOutputStream(len + 3)
        o.write(ascii.size); o.write(ascii.toByteArray())
        while (o.size() % 4 != 0) o.write(0)
        return o.toByteArray()
    }

    /** The `luni` block body: a character count, then UTF-16 big-endian, padded to an even length. */
    private fun unicodeName(name: String): ByteArray {
        val o = ByteArrayOutputStream(8 + name.length * 2)
        o.u32(name.length)
        for (c in name) { o.write(c.code shr 8); o.write(c.code and 0xFF) }
        if (o.size() % 4 != 0) while (o.size() % 4 != 0) o.write(0)
        return o.toByteArray()
    }

    private fun ByteArrayOutputStream.u8(v: Int) = write(v and 0xFF)
    private fun ByteArrayOutputStream.u16(v: Int) { write(v shr 8 and 0xFF); write(v and 0xFF) }
    private fun ByteArrayOutputStream.i16(v: Int) = u16(v)
    private fun ByteArrayOutputStream.u32(v: Int) { write(v ushr 24 and 0xFF); write(v shr 16 and 0xFF); write(v shr 8 and 0xFF); write(v and 0xFF) }
    private fun ByteArrayOutputStream.zeros(n: Int) { repeat(n) { write(0) } }
    private fun ByteArrayOutputStream.ascii(s: String) { for (c in s) write(c.code) }
}

/**
 * The drawing as a layered Photoshop file. Same inputs and the same choice of layers as [OraExport] (it shares the plan, so
 * the two files cannot disagree about which layers are in): hidden and 0% layers are left out with a warning, a clip is baked
 * into its layer, and the Paper is a layer at the bottom when the paper is included.
 *
 * "Erase below" has no Photoshop blend mode, and is REFUSED rather than turned into the nearest one, exactly as the `.ora`
 * export refuses a mode SVG lacks: a quietly wrong painting is worse than a sentence.
 */
object PsdExport {
    fun write(
        out: OutputStream,
        contents: JbContents,
        boardId: String,
        frameId: String?,
        includePaper: Boolean,
        paperRenderer: ((RectPx) -> ByteArray)? = null,
        onWarning: (String) -> Unit = {},
        brushLookup: ((String) -> BrushPreset?)? = null,
        onInkRefusal: (String) -> Unit = { throw JbArchiveException(it) },
        region: RectPx? = null,
        spoolDir: File? = null,
    ) {
        val plan = try {
            OraExport.plan(contents, boardId, frameId, includePaper, paperRenderer, onWarning, brushLookup, onInkRefusal, region,
                checkOps = false, maxSide = PsdWriter.MAX_SIDE)
        } catch (e: JbArchiveException) { throw e }
        val rect = plan.rect
        if (rect.w > PsdWriter.MAX_SIDE || rect.h > PsdWriter.MAX_SIDE) {
            throw JbArchiveException("this picture is ${rect.w} by ${rect.h}, and a Photoshop file side cannot be over ${PsdWriter.MAX_SIDE}. Export a smaller area.")
        }
        // Every mode is checked before anything is rendered or written.
        for (e in plan.entries) {
            if (PsdWriter.blendKey(e.blend) == null) {
                throw JbArchiveException("Photoshop has no \"${e.blend.name.lowercase().replace('_', ' ')}\" blend mode, and swapping in another would change the painting (layer \"${e.name}\"). Export as OpenRaster or PNG, or change that layer's blend mode.")
            }
        }
        // A band at a time, packed to disk as it comes: a phone holds one band, never a whole layer (INT-psd-mem).
        fun band(y: Int, rows: Int) = RectPx(rect.x, rect.y + y, rect.w, rows)
        val layers = plan.entries.map { e ->
            PsdBandLayer(e.name, e.opacity, PsdWriter.blendKey(e.blend)!!) { y, n -> e.pixels(band(y, n), frameId) }
        }
        try {
            PsdWriter.writeInBands(out, rect.w, rect.h, CanvasPng.bandRows(rect.w, rect.h, CanvasPng.STRIP_PX), layers, { y, n ->
                RegionRenderer.render(plan.doc, plan.tiles, band(y, n), frameId,
                    if (plan.renderer == null) plan.paper else null, plan.renderer, plan.lookup, plan.strokes, plan.refusal)
            }, spoolDir)
        } catch (e: JbArchiveException) { throw e }
        catch (e: IOException) {
            throw JbArchiveException("the Photoshop file could not be written: ${e.message ?: "write failed"}")
        } catch (e: Exception) {
            throw JbArchiveException("the Photoshop file could not be written: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
