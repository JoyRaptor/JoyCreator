package cc.joycreator.joybrush.androidkit

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.FrozenBrushPngs
import cc.joycreator.joybrush.core.brush.imports.BrushFileKind
import cc.joycreator.joybrush.core.brush.imports.ImportNotes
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
        /** BRA-1: what the set is called on the Imported shelf: the file's name. */
        val set: String = "",
    ) {
        /** BIM-h: the sentence when only [came] of [brushes] were written (the rest were there already, or found no room). */
        fun sentenceFor(came: List<Brush>): String =
            if (came.size == brushes.size) sentence else describe(set, came, leftOut, reasons).sentence
    }

    /**
     * The most a picked file may be; a bigger one is refused before it is read whole. A real Photoshop set is a few MB, a
     * big one 35 MB and more (the owner's own was refused at 32, 12-23), and the file is held whole while its tips are
     * converted, so a phone with little memory for one app takes less.
     */
    val MAX_BYTES: Long = capFor(Runtime.getRuntime().maxMemory())

    internal fun capFor(memory: Long): Long = (memory / 5).coerceIn(32L * 1024 * 1024, 64L * 1024 * 1024)

    /** The sentence for a file over [max]. */
    fun tooBig(max: Long = MAX_BYTES): String =
        "That file is too big to bring in on this phone. A brush set can be up to ${max / (1024 * 1024)} MB."

    /** What reading a picked file's stream came to: its bytes, or the one sentence to say instead. */
    class Read(val bytes: ByteArray?, val sentence: String?)

    /**
     * Reads a picked file with a hard cap. [declared] is the size the file picker claims (-1: unknown); it can lie, so
     * the real bytes are counted too. A file whose size is declared in range is read into ONE array of that size (no
     * second copy); an unknown or understated size grows in steps, never past [max].
     */
    fun readCapped(input: java.io.InputStream?, declared: Long, max: Long = MAX_BYTES): Read {
        if (declared > max) return Read(null, tooBig(max))
        if (input == null) return Read(null, "That file could not be opened.")
        var buf = ByteArray(if (declared in 1..max) declared.toInt() else minOf(64L * 1024, max).toInt())
        var total = 0
        while (true) {
            if (total == buf.size) {
                // Full: either the file has ended exactly here, or it is longer than it said.
                val probe = input.read()
                if (probe < 0) break
                if (buf.size.toLong() >= max) return Read(null, tooBig(max))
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

    fun run(name: String?, bytes: ByteArray): Outcome = run(name, bytes, inside = false)

    /** [inside]: a set found in a zip, which is never looked into for another. */
    private fun run(name: String?, bytes: ByteArray, inside: Boolean): Outcome {
        val title = name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "this file"
        if (bytes.isEmpty()) return nothing("\"$title\" is an empty file, so there are no brushes in it. Download it again, then bring it in.")
        val ext = name?.substringAfterLast('.', "")?.lowercase()?.trim().orEmpty()
        val head = bytes.copyOf(minOf(bytes.size, 16))
        val named = BrushFileKind.candidates(name, head)
        // BIM-h: phones and shops rename files, so when the name's own reader finds nothing, what the file is gets its turn.
        val kinds = (named + BrushFileKind.candidates(null, head)).distinct()
        // A Krita brush (.kpp) IS a PNG, so a photo picked by mistake looks like one by its first bytes. A real preset
        // carries a "preset" text chunk; a picture without one is not a brush, whatever its name.
        val plainPicture = kinds == listOf(BrushFileKind.KRITA_PRESET) && ext != "kpp" && !pngHasText(bytes, "preset")
        if (kinds.isEmpty() || plainPicture) return nothing(packedAs(head)?.let {
            "\"$title\" is a packed .$it file. Unpack it in a files app first, then bring in the brushes inside it."
        } ?: "\"$title\" isn't a brush file JoyBrush can read. It takes Photoshop, Procreate, Krita and MyPaint brushes.")
        // Several sets zipped together, as shops send them: each one inside is brought in as itself.
        val zipped = !inside && isZip(head)
        if (zipped && ext !in SETS) setsInside(bytes)?.let { return together(title, it) }
        val prefix = "imported." + title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "brush" }
        val reasons = ArrayList<String>()
        var refused: Converted? = null
        for (kind in kinds) {
            val lib = try { convert(kind, bytes, prefix, title) } catch (e: Exception) {
                reasons += "${kind.name}: ${e.message}"; continue
            } catch (e: StackOverflowError) {
                reasons += "${kind.name}: nested too deep"; continue
            } catch (e: OutOfMemoryError) {
                return Outcome(emptyList(), emptyList(), listOf("${kind.name}: out of memory"),
                    "\"$title\" needs more memory than this phone has free. Nothing was added.")
            }
            if (lib.brushes.isNotEmpty()) return describe(title, lib.brushes, lib.leftOut, reasons + lib.reasons)
            if (refused == null) refused = lib
            reasons += lib.reasons
        }
        if (zipped && ext in SETS) setsInside(bytes)?.let { return together(title, it) }
        if (refused != null && refused.leftOut.isNotEmpty()) return describe(title, emptyList(), refused.leftOut, reasons)
        // A brush set by its name that nothing could read is nearly always a download that stopped.
        return Outcome(emptyList(), emptyList(), reasons,
            "None of the brushes in \"$title\" could come across. Nothing was added." + if (ext in SETS) HALF else "")
    }

    private fun isZip(head: ByteArray) = head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()

    /** The kinds of packed file Android opens no way of its own: their ending, or null. */
    private fun packedAs(head: ByteArray): String? = when {
        head.size >= 4 && String(head, 0, 4, Charsets.ISO_8859_1) == "Rar!" -> "rar"
        head.size >= 4 && head[0] == '7'.code.toByte() && head[1] == 'z'.code.toByte() && head[2] == 0xBC.toByte() -> "7z"
        else -> null
    }

    private class Inside(val sets: List<Pair<String, ByteArray>>, val more: Boolean)

    /** The brush files inside a plain .zip by name, or null when it holds none. Never deeper than one zip. */
    private fun setsInside(bytes: ByteArray): Inside? {
        val out = ArrayList<Pair<String, ByteArray>>()
        var total = 0L
        var more = false
        try {
            java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    // A Krita bundle is a zip of presets too, but its presets need the pictures beside them.
                    if (e.name.startsWith("paintoppresets/")) return null
                    val short = e.name.substringAfterLast('/')
                    // "._Inks.abr" is a note a Mac leaves beside each file, not a brush set.
                    if (e.isDirectory || short.startsWith(".") || short.substringAfterLast('.', "").lowercase() !in SETS) continue
                    val read = if (out.size >= MOST_INSIDE) null
                        else readCapped(object : java.io.FilterInputStream(zip) { override fun close() {} }, -1, MAX_BYTES - total)
                    val b = read?.bytes
                    if (b == null) { more = true; break }
                    total += b.size
                    out += short to b
                }
            }
        } catch (e: java.io.IOException) { if (out.isEmpty()) return null } catch (e: IllegalArgumentException) { if (out.isEmpty()) return null }
        return if (out.isEmpty()) null else Inside(out, more)
    }

    private fun together(title: String, files: Inside): Outcome {
        val all = files.sets.map { (n, b) -> run(n, b, inside = true) }
        val brushes = all.flatMap { o -> o.brushes.map { b ->
            // Each keeps the name of its own file as its set.
            if (b.preset.extensions[ImportNotes.SET] != null) b else
                Brush(b.preset.copy(extensions = b.preset.extensions + (ImportNotes.SET to o.set)), b.images, b.warnings)
        } }
        val lost = all.indices.filter { all[it].brushes.isEmpty() && all[it].leftOut.isEmpty() }.map { files.sets[it].first }
        return describe(title, brushes, all.flatMap { it.leftOut } + lost, all.flatMap { it.reasons } + if (files.more) listOf(MORE) else emptyList())
    }

    private const val HALF = " The file may be damaged or only half downloaded."
    /** So many files of one zip; a folder of Krita presets or old Photoshop sets is easily over a hundred. */
    private const val MOST_INSIDE = 1024
    private const val MORE = "the zip holds more than comes in at once"
    private val SETS = setOf("abr", "brushset", "brush", "bundle", "kpp", "myb")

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
        return Outcome(brushes, leftOut, reasons, added + ImportNotes.summary(brushes.map { it.preset }) + missing + why(reasons), title)
    }

    /** BRA-1: why some stayed behind, where a person can know it; a damaged brush only has its name said. */
    private fun why(reasons: List<String>): String =
        WHY.filter { (mark, _) -> reasons.any { mark in it } }.map { it.second }.distinct().joinToString("") { " $it" }

    private const val TIPS = "JoyBrush has no match for Photoshop's bristle and wearing-down tips."
    private val WHY = listOf(MORE to "There is more in it than can come in at once: unpack it and bring in the rest by itself.",
        "a bristle tip" to TIPS, "an erodible tip" to TIPS,
        "which is a Krita engine" to "JoyBrush has no match for some of Krita's special kinds of brush.",
        "Procreate's built-in shape" to "Procreate leaves its own built-in shapes out of its files.")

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
