package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.androidkit.io.OraExport.opacityOf
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.doc.BlendMode
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.render.RegionRenderer
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * One layer of a Photoshop file: straight (not premultiplied) RGBA8, `w * h * 4` bytes, row 0 at the top, covering the
 * whole picture. [blendKey] is the four-letter PSD blend key (see [PsdWriter.blendKey]).
 */
class PsdLayer(val name: String, val opacity: Float, val blendKey: String, val rgba: ByteArray)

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
        require(layers.size <= 32767) { "a Photoshop file holds at most 32767 layers" }
        val o = ByteArrayOutputStream(64 * 1024)
        // ---- header
        o.ascii("8BPS"); o.u16(1); o.zeros(6); o.u16(4); o.u32(h); o.u32(w); o.u16(8); o.u16(3)
        o.u32(0) // colour mode data
        o.u32(0) // image resources
        // ---- layer and mask information
        val info = ByteArrayOutputStream(1024)
        // A negative count means "the first alpha channel is the merged image's transparency".
        info.i16(-layers.size)
        val packed = ArrayList<Array<ByteArray>>(layers.size) // per layer, per channel: compression word + counts + rows
        for (layer in layers) {
            require(layer.rgba.size == w * h * 4) { "layer \"${layer.name}\" is the wrong size" }
            require(layer.blendKey.length == 4) { "blend key must be four characters" }
            val ch = Array(4) { c -> rle(layer.rgba, c, w, h) }
            packed.add(ch)
            info.u32(0); info.u32(0); info.u32(h); info.u32(w) // top, left, bottom, right
            info.u16(4)
            val ids = intArrayOf(0, 1, 2, -1)
            for (c in 0 until 4) { info.i16(ids[c]); info.u32(ch[c].size) }
            info.ascii("8BIM"); info.ascii(layer.blendKey)
            info.u8((opacityOf01(layer.opacity) * 255f + 0.5f).toInt()); info.u8(0); info.u8(0); info.u8(0)
            val extra = ByteArrayOutputStream(64)
            extra.u32(0) // layer mask data
            extra.u32(0) // blending ranges
            extra.write(pascal(layer.name))
            val luni = unicodeName(layer.name)
            extra.ascii("8BIM"); extra.ascii("luni"); extra.u32(luni.size); extra.write(luni)
            info.u32(extra.size()); info.write(extra.toByteArray())
        }
        for (ch in packed) for (c in ch) info.write(c)
        if (info.size() % 2 != 0) info.u8(0)
        o.u32(info.size() + 8); o.u32(info.size()); o.write(info.toByteArray())
        o.u32(0) // global layer mask info
        out.write(o.toByteArray())
        // ---- the flattened image: one compression word, every row count, then the rows, plane by plane
        out.write(byteArrayOf(0, 1))
        val planes = Array(4) { c -> rleRows(merged, c, w, h) }
        val counts = ByteArrayOutputStream(4 * h * 2)
        for (p in planes) for (row in p) counts.u16(row.size)
        out.write(counts.toByteArray())
        for (p in planes) for (row in p) out.write(row)
        out.flush()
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

    /** A channel's compression word (RLE = 1), the per-row byte counts, then the packed rows. */
    private fun rle(rgba: ByteArray, channel: Int, w: Int, h: Int): ByteArray {
        val rows = rleRows(rgba, channel, w, h)
        val o = ByteArrayOutputStream(2 + h * 2 + rows.sumOf { it.size })
        o.u16(1)
        for (r in rows) o.u16(r.size)
        for (r in rows) o.write(r)
        return o.toByteArray()
    }

    private fun rleRows(rgba: ByteArray, channel: Int, w: Int, h: Int): List<ByteArray> {
        val row = ByteArray(w)
        return List(h) { y ->
            val base = y * w * 4 + channel
            for (x in 0 until w) row[x] = rgba[base + x * 4]
            packBits(row)
        }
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
        val layers = try {
            plan.entries.map { PsdLayer(it.name, it.opacity, PsdWriter.blendKey(it.blend)!!, it.pixels(rect, frameId)) }
        } catch (e: JbArchiveException) { throw e }
        catch (e: Exception) { throw JbArchiveException("the Photoshop file could not be written: ${e.message ?: e.javaClass.simpleName}") }
        val merged = ExportPicture.renderInBands(rect) { band ->
            RegionRenderer.render(plan.doc, plan.tiles, band, frameId,
                if (plan.renderer == null) plan.paper else null, plan.renderer, plan.lookup, plan.strokes, plan.refusal)
        }
        try {
            PsdWriter.write(out, rect.w, rect.h, layers, merged)
        } catch (e: java.io.IOException) {
            throw JbArchiveException("the Photoshop file could not be written: ${e.message ?: "write failed"}")
        }
    }
}
