package cc.joycreator.joybrush.androidkit

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.FrozenBrushPngs
import cc.joycreator.joybrush.core.brush.imports.BrushFileKind
import cc.joycreator.joybrush.core.brush.imports.MaterializedImportLibrary
import cc.joycreator.joybrush.core.brush.imports.MypaintImport

/**
 * JBX-18: one picked brush file in, the brushes it holds out, and ONE sentence for the artist. The importers already
 * exist ([MaterializedBrushImports], [MypaintImport]); this only chooses which one runs ([BrushFileKind]) and says the
 * outcome in plain words. An importer's own reasons are technical, so they go to the log, never to the screen: the
 * sentence names the brushes that could not come across and nothing else. Call off the UI thread.
 */
object BrushFileImport {
    /** A brush ready to keep: its recipe and the tip pictures it needs (none for a procedural brush). */
    class Brush(val preset: BrushPreset, val images: FrozenBrushPngs, val warnings: List<String>)

    class Outcome(
        val brushes: List<Brush>,
        /** Names of the brushes in the file that could not be converted. */
        val leftOut: List<String>,
        /** Why each was left out, for the log only. */
        val reasons: List<String>,
        /** The sentence for the toast. Never technical, never empty. */
        val sentence: String,
    )

    /**
     * The most a picked file may be; a bigger one is refused before it is read whole. A real Photoshop set is a few MB
     * and a big one ~30 MB, and the file is held whole while its tips are converted, on a phone with a small heap.
     */
    const val MAX_BYTES = 32L * 1024 * 1024

    /** The sentence for a file over [MAX_BYTES]. */
    const val TOO_BIG = "That file is too big to be a brush set JoyBrush can read."

    /** What reading a picked file's stream came to: its bytes, or the one sentence to say instead. */
    class Read(val bytes: ByteArray?, val sentence: String?)

    /**
     * Reads a picked file with a hard cap. [declared] is the size the file picker claims (-1: unknown); it can lie, so
     * the real bytes are counted too. A file whose size is declared in range is read into ONE array of that size (no
     * second copy); an unknown or understated size grows in steps, never past [max].
     */
    fun readCapped(input: java.io.InputStream?, declared: Long, max: Long = MAX_BYTES): Read {
        if (declared > max) return Read(null, TOO_BIG)
        if (input == null) return Read(null, "That file could not be opened.")
        var buf = ByteArray(if (declared in 1..max) declared.toInt() else minOf(64L * 1024, max).toInt())
        var total = 0
        while (true) {
            if (total == buf.size) {
                // Full: either the file has ended exactly here, or it is longer than it said.
                val probe = input.read()
                if (probe < 0) break
                if (buf.size.toLong() >= max) return Read(null, TOO_BIG)
                buf = buf.copyOf(minOf(max, buf.size.toLong() * 2).toInt())
                buf[total++] = probe.toByte()
                continue
            }
            val n = input.read(buf, total, buf.size - total)
            if (n < 0) break
            total += n
        }
        return Read(if (total == buf.size) buf else buf.copyOf(total), null)
    }

    fun run(name: String?, bytes: ByteArray): Outcome {
        val title = name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "this file"
        val kinds = BrushFileKind.candidates(name, bytes.copyOf(minOf(bytes.size, 16)))
        // A Krita brush (.kpp) IS a PNG, so a photo picked by mistake looks like one by its first bytes. A real preset
        // carries a "preset" text chunk; a picture without one is not a brush, whatever its name.
        val plainPicture = kinds == listOf(BrushFileKind.KRITA_PRESET) &&
            name?.substringAfterLast('.', "")?.lowercase()?.trim() != "kpp" && !pngHasText(bytes, "preset")
        if (kinds.isEmpty() || plainPicture) return nothing("\"$title\" isn't a brush file JoyBrush can read. It takes Photoshop, Procreate, Krita and MyPaint brushes.")
        val prefix = "imported." + title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "brush" }
        val reasons = ArrayList<String>()
        for (kind in kinds) {
            val lib = try { convert(kind, bytes, prefix, title) } catch (e: Exception) {
                reasons += "${kind.name}: ${e.message}"; continue
            }
            if (lib.brushes.isEmpty() && kinds.size > 1 && kind != kinds.last()) { reasons += lib.reasons; continue }
            return describe(title, lib.brushes, lib.leftOut, reasons + lib.reasons)
        }
        return Outcome(emptyList(), emptyList(), reasons,
            "None of the brushes in \"$title\" could come across. Nothing was added.")
    }

    private class Converted(val brushes: List<Brush>, val leftOut: List<String>, val reasons: List<String>)

    private fun convert(kind: BrushFileKind, bytes: ByteArray, prefix: String, title: String): Converted = when (kind) {
        BrushFileKind.ABR -> of(MaterializedBrushImports.abr(bytes, prefix))
        BrushFileKind.PROCREATE_BRUSH -> of(MaterializedBrushImports.procreateBrush(bytes, prefix))
        BrushFileKind.PROCREATE_SET -> of(MaterializedBrushImports.procreateSet(bytes, prefix))
        BrushFileKind.KRITA_PRESET -> of(MaterializedBrushImports.kritaKpp(bytes, prefix))
        BrushFileKind.KRITA_BUNDLE -> of(MaterializedBrushImports.kritaBundle(bytes, prefix))
        BrushFileKind.MYPAINT -> MypaintImport.convert(bytes.decodeToString(), prefix, title).let {
            Converted(listOf(Brush(it.preset, FrozenBrushPngs.empty(), it.warnings)), emptyList(), emptyList())
        }
    }

    private fun of(lib: MaterializedImportLibrary) = Converted(
        lib.brushes.map { Brush(it.preset, it.images, it.warnings) },
        lib.refused.map { it.name.ifBlank { "brush ${it.index + 1}" } },
        lib.refused.map { "${it.name}: ${it.reason}" })

    internal fun describe(title: String, brushes: List<Brush>, leftOut: List<String>,
                         reasons: List<String>): Outcome {
        val n = brushes.size
        val added = when (n) {
            0 -> "None of the brushes in \"$title\" could come across. Nothing was added."
            1 -> "Added 1 brush from \"$title\"."
            else -> "Added $n brushes from \"$title\"."
        }
        val missing = if (n == 0 || leftOut.isEmpty()) "" else {
            val shown = leftOut.take(3).joinToString(", ")
            val more = if (leftOut.size > 3) " and ${leftOut.size - 3} more" else ""
            " ${leftOut.size} could not come across: $shown$more."
        }
        return Outcome(brushes, leftOut, reasons, added + missing)
    }

    /**
     * True when the PNG [bytes] carry a text chunk (tEXt, zTXt or iTXt) whose keyword is [key]. Walks the chunk list up to
     * the first picture-data chunk only, so it never scans pixels: a photo that merely contains the word does not count.
     */
    internal fun pngHasText(bytes: ByteArray, key: String): Boolean {
        var i = 8
        val k = key.encodeToByteArray()
        while (i + 8 <= bytes.size) {
            val len = ((bytes[i].toLong() and 0xFF) shl 24) or ((bytes[i + 1].toLong() and 0xFF) shl 16) or
                ((bytes[i + 2].toLong() and 0xFF) shl 8) or (bytes[i + 3].toLong() and 0xFF)
            val type = String(bytes, i + 4, 4, Charsets.ISO_8859_1)
            if (type == "IDAT" || type == "IEND") return false
            val start = i + 8
            if ((type == "tEXt" || type == "zTXt" || type == "iTXt") && start + k.size < bytes.size &&
                len > k.size && (0 until k.size).all { bytes[start + it] == k[it] } && bytes[start + k.size].toInt() == 0) return true
            if (len > bytes.size) return false
            i = (start + len + 4).let { if (it > Int.MAX_VALUE) return false else it.toInt() }
        }
        return false
    }

    private fun nothing(sentence: String) = Outcome(emptyList(), emptyList(), emptyList(), sentence)
}
