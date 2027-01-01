package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.brush.BrushException
import cc.joycreator.joybrush.core.brush.BrushJson
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.BrushValidate
import cc.joycreator.joybrush.core.brush.FrozenBrushPngs
import cc.joycreator.joybrush.core.media.MediaStores
import cc.joycreator.joybrush.core.doc.DocJson
import cc.joycreator.joybrush.core.doc.DOC_VERSION
import cc.joycreator.joybrush.core.doc.DocException
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.TILE_SIZE
import cc.joycreator.joybrush.core.stroke.StrokeCodec
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import cc.joycreator.joybrush.core.vector.CelLayout
import cc.joycreator.joybrush.core.vector.LineRules
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What is in the `mimetype` entry, byte for byte, with no trailing newline. */
const val JB_MIMETYPE = "application/x-joybrush"

/**
 * Bytes in one PAINT tile: [TILE_SIZE] square, premultiplied RGBA8, row 0 at the top.
 *
 * Derived from the engine's own tile size and NOT written out as a second number, so the engine and
 * this file cannot drift apart and quietly put every tile of every document in the wrong place.
 */
const val TILE_BYTES = TILE_SIZE * TILE_SIZE * 4

/**
 * The deflate level every zip this module writes uses.
 *
 * ONE number, read by [JbArchive] and `OraExport` -- the two writers, and the two places a literal
 * `6` used to sit. They are in this same package, so the second writer reads this with no import and
 * no ceremony. A second copy of the level in either writer is a bug nothing in the tree can catch:
 * both are plain integers on a line that compiles either way, and the file they produce is still a
 * perfectly readable zip that opens in anything. This constant is here so there is nothing left to
 * copy. R39, and JB-0.10's Benchmark harness (which reads it rather than restating it, so the report
 * says which level was measured even if the number is ever changed).
 */
const val ARCHIVE_DEFLATE_LEVEL = 6

/**
 * The deflate level of a paint store tile (`.f16`, `.g.rgba`): half floats of paint, a megabyte and more a painted tile.
 * At level 6 a full paint room (262 MB of stores) took 19 s to write on the Note 9 (2026-11-15), with the one save
 * thread busy all that time and the working copy, its recovery copy and the folder copy each that size. The pictures and
 * everything else keep [ARCHIVE_DEFLATE_LEVEL]. Any level reads back the same.
 */
object ArchiveMediaDeflate { @Volatile var level: Int = java.util.zip.Deflater.BEST_SPEED }

/**
 * Whether the screen's working save rewrites only what changed ([JbArchive.saveCarrying]) or everything, as before
 * 2026-11-15 ([JbArchive.save]). The file made is the same archive either way; off is the way back if a phone's storage
 * ever disagrees with the carrying.
 */
object ArchiveCarrying {
    @Volatile var on: Boolean = true
    /**
     * Whether the working save also reads back only the tiles that changed (JbCanvasView.snapshotSparse, since
     * 2026-11-15) or every tile, as before. Off is the way back if a phone's fingerprints ever disagree with its tiles.
     */
    @Volatile var rereadChangedOnly: Boolean = true
    /**
     * Whether a save takes a [TileStream]'s tiles one at a time as it writes them (JBX-36 S1, 11-27) or all of them
     * before it writes anything, as before. The file made is the same either way. On since 11-28 (exact on the Note 9's
     * Adreno 630 and the Tab S8 Ultra's Adreno 730); false is the way back.
     */
    @Volatile var streamTiles: Boolean = true
    /**
     * Whether opening a working drawing whose file is missing but whose `.tmp` opens whole finishes the save's last move
     * and opens it (a kill between the save's two moves, JBX-36 S4, 11-27), or opens the `.bak` before it, as before.
     */
    @Volatile var finishInterruptedMove: Boolean = true
    /**
     * Whether the save on leaving the screen reads only the tiles that changed since the last save, as the autosave does,
     * and the Library's thumbnail is drawn from the saved file (JBX-36 S3, 11-27), or reads the whole drawing, as before.
     * It never streams: everything it reads is read before the screen stops drawing. On since 11-28.
     */
    @Volatile var sparseLeave: Boolean = true
    /** Bench / diagnosis (ATL-j): told how far a save has got and how full the heap is, now and then while it writes. Null in the app. */
    @Volatile var trace: ((String) -> Unit)? = null
}

/** Thrown by every function here. The message is the whole error report, so it says what is wrong. */
open class JbArchiveException(message: String) : Exception(message)

/** JB-newerfile: the drawing is from an app newer than this one. It is whole: nothing older may be opened in its place, and nothing saved over it. */
class JbArchiveNewer(message: String = ArchivePlain.NEWER) : JbArchiveException(message)

/**
 * A save was given a tile without its bytes ([SparseContents]) and the older file cannot stand in for it (no record of
 * the last save, another file, a tile that is not there as remembered). Nothing was written and the older file is as it
 * was: the caller reads the whole drawing and saves again.
 */
class JbArchiveNeedsBytes(message: String) : JbArchiveException(message)

/**
 * A tile the canvas did not read back for this save: its content has the fingerprint [print]
 * ([cc.joycreator.joybrush.core.paint.TileFingerprint], taken on the tile where it lies) and is [size] bytes. The file
 * stands in for it only when the save that wrote the file's copy was given that very fingerprint for it
 * ([JbArchive.SaveMemo]), and then only as far as [JbArchive.saveCarrying] trusts the file for any tile: the last save's
 * record, the file's own directory and the compressed bytes must all agree.
 */
class Unread(val size: Int, val print: cc.joycreator.joybrush.core.paint.TileFingerprint.Print)

/**
 * A drawing for a save that rewrites only what changed (JBX-36): [contents] holds the document, which lists every tile,
 * and the bytes of the tiles that were read; [tiles] and [mediaTiles] are the listed tiles that were not.
 * [tilePrints] and [mediaPrints]: the fingerprints of tiles whose bytes ARE here, taken just before they were read; the
 * save remembers them, and that is what lets a later save leave those tiles unread.
 */
class SparseContents(
    val contents: JbContents,
    val tiles: Map<Triple<String, String, String>, Unread> = emptyMap(),
    val mediaTiles: Map<MediaTileKey, Unread> = emptyMap(),
    val tilePrints: Map<Triple<String, String, String>, cc.joycreator.joybrush.core.paint.TileFingerprint.Print> = emptyMap(),
    val mediaPrints: Map<MediaTileKey, cc.joycreator.joybrush.core.paint.TileFingerprint.Print> = emptyMap(),
    /**
     * The tiles with bytes are a stream read back while the save writes them (JBX-36 S2): they can be taken once, by the
     * save, and are gone after it. Nothing else (a thumbnail) may read [contents]' tiles.
     */
    val streamed: Boolean = false,
) {
    /** Every tile has its bytes: [contents] is the whole drawing. */
    val whole: Boolean get() = tiles.isEmpty() && mediaTiles.isEmpty()
}

/**
 * A drawing, in memory: the document, its paint tiles, its ink strokes and an optional thumbnail.
 *
 * NOTE: this is a `data class` and the arrays inside it are arrays, so `==` on two [JbContents]
 * compares the arrays by REFERENCE and says two byte-identical documents are different. Compare
 * them with `contentEquals` per tile — which is what every test here does. (A generated
 * `contentEquals` would have been the wrong fix: it would hide a difference in the document itself.)
 */
data class JbContents(
    val doc: JbDocument,
    /** (layerId, celId, "tx_ty") to one tile of exactly [TILE_BYTES] bytes. */
    val tiles: Map<Triple<String, String, String>, ByteArray>,
    /** (layerId, celId) to the line records of that cel, ordered by `seq` (an INK cel until v9, any pixel cel from v10). */
    val strokes: Map<Pair<String, String>, List<StrokeRecord>>,
    val thumbnailPng: ByteArray? = null,
    /** Media payloads (DocModel v8, v9): one store tile of exactly `MediaStores.tileBytes(TILE_SIZE, store)` bytes each. */
    val mediaTiles: Map<MediaTileKey, ByteArray> = emptyMap(),
    /**
     * Pixel slabs ABOVE a tile's bottom one (v10, JB-5.20 D2): each is [TILE_BYTES] bytes. The bottom slab of every tile
     * is in [tiles], exactly as before, so a cel of pure pixels has nothing here.
     */
    val slabs: Map<SlabKey, ByteArray> = emptyMap(),
    /** Saved looks of tiles that lines cross (v10, D3): (layerId, celId, "tx_ty") to [TILE_BYTES] bytes. */
    val looks: Map<Triple<String, String, String>, ByteArray> = emptyMap(),
    /** The frozen brush copies (v10, D5), by brush id; exactly the ids of `doc.brushes`. */
    val brushes: Map<String, BrushPreset> = emptyMap(),
    /** D5: exact document-owned PNGs for modern sampled definitions; no library fallback. */
    val brushAssets: Map<String, FrozenBrushPngs> = emptyMap(),
)

/** One non-bottom pixel slab in an archive: `layers/<layerId>/<celId>/<key>.s<seq>.rgba`. */
data class SlabKey(val layerId: String, val celId: String, val key: String, val seq: Long)

/** One media payload tile in an archive: `layers/<layerId>/<celId>/<key>.<store>.f16`, or `<key>.g.rgba` for the ground. */
data class MediaTileKey(val layerId: String, val celId: String, val key: String, val store: String)

/**
 * The `.joybrush` file (JB-0.08a): a zip holding one document's everything.
 *
 * | Entry | Content | Compression |
 * |---|---|---|
 * | `mimetype` | [JB_MIMETYPE] | STORED, and the FIRST entry, like OpenRaster |
 * | `document.json` | `DocJson.encode(doc)` | deflate |
 * | `layers/<layerId>/<celId>/<tx>_<ty>.rgba` | one PAINT tile, [TILE_BYTES] bytes | deflate |
 * | `layers/<layerId>/<celId>/strokes.jbs` | `StrokeCodec.encodeAll` of the cel's line records, ordered by `seq` (INK cel until v9, any pixel cel from v10) | deflate |
 * | `layers/<layerId>/<celId>/<tx>_<ty>.s<seq>.rgba` | a pixel slab above the tile's bottom one, [TILE_BYTES] bytes (v10; absent for a cel of pure pixels) | deflate |
 * | `layers/<layerId>/<celId>/<tx>_<ty>.look.rgba` | the saved look of a tile lines cross, [TILE_BYTES] bytes (v10) | deflate |
 * | `brushes/<n>-<name>.json` | a frozen copy of a brush some line uses, `BrushJson.encode` (v10); the brush's own `id` is its key | deflate |
 * | `brush-assets/index.json` and `brush-assets/sha256/<hash>.png` | D5 frozen sampled resources; manifest v1, 64 MiB aggregate, absent for older recipes | deflate |
 * | `layers/<layerId>/<celId>/<tx>_<ty>.<store>.f16` | one media float store tile, little-endian half floats (v8) | deflate |
 * | `layers/<layerId>/<celId>/<tx>_<ty>.g.rgba` | one media ground tile, [TILE_BYTES] bytes like a paint tile (v9) | deflate |
 * | `thumbnail.png` | written by JB-0.08b | stored |
 *
 * Plain JVM only: `java.util.zip` and `java.io`, no Android, so it is testable without a phone.
 *
 * Four rules, in the order they matter when a person is about to lose work:
 *
 *  1. **An entry name is never trusted.** [unsafeReason] refuses `..` anywhere in a name, `/` at the
 *     front, a backslash, a colon (a Windows drive letter or an NTFS stream), a control character
 *     and every empty path segment — on read AND on write, because a hostile layer id must not be
 *     able to write an escaping name either. Both separators are checked because a file that a
 *     Linux phone wrote can be opened on a Windows desktop.
 *  2. **No allocation is ever sized from a number the archive itself declared.** A declared size is
 *     a wish. Every read is bounded by a bound in [ArchiveLimits] and by
 *     a cap of `limit` bytes, so a twelve-byte archive cannot ask for four gigabytes. A declared
 *     size that DISAGREES with the bytes that actually arrive is itself an error.
 *  3. **A save is all or nothing.** [save] writes `<file>.tmp`, flushes it to the platter, and only
 *     then moves the old file to `<file>.bak` and the new one into place. If anything at all goes
 *     wrong the `.tmp` is deleted and the file the person already had is left untouched.
 *  4. **Nothing here catches an exception it could not have received.** A `catch` that cannot fire
 *     tells the reader they are protected when they are not, and this is the one file where they
 *     would believe it.
 *
 * THE EXCEPTION CONTRACT: every refusal from every function here arrives as a [JbArchiveException].
 * Not "most of them" — all of them, so that one `catch` at the save and open buttons is enough and a
 * person is shown a sentence rather than a stack trace. An [Error] (an [OutOfMemoryError] on a very
 * large drawing, say) is deliberately NOT caught: swallowing that would leave a half-open file and a
 * confused program rather than a crash.
 */
object JbArchive {

    private const val MIMETYPE_NAME = "mimetype"
    private const val DOCUMENT_NAME = "document.json"
    private const val THUMBNAIL_NAME = "thumbnail.png"
    private const val LAYERS_DIR = "layers"
    private const val STROKES_NAME = "strokes.jbs"
    private const val TILE_EXT = ".rgba"
    private const val LOOK_SUFFIX = ".look.rgba"
    private const val BRUSHES_DIR = "brushes"
    private const val BRUSH_EXT = ".json"
    /** `<key>.s<seq>.rgba`'s stem is `<key>.s<seq>`. */
    private val SLAB_STEM = Regex("^(-?\\d+_-?\\d+)\\.s(\\d+)$")

    /*
     * Bounds. Every one of these is OURS. A count or a size read out of the file bounds only the
     * file's own claim about itself, which bounds nothing at all.
     */
    private const val MAX_NAME_CHARS = 512
    private const val MAX_MIMETYPE_BYTES = 64
    private const val MAX_IGNORED_BYTES = 64 * 1024 * 1024
    private const val CHUNK = 8 * 1024

    internal val TILE_ORDER = compareBy<Triple<String, String, String>>({ it.first }, { it.second }, { it.third })
    private val CEL_ORDER = compareBy<Pair<String, String>>({ it.first }, { it.second })
    private val SLAB_ORDER = compareBy<SlabKey>({ it.layerId }, { it.celId }, { it.key }, { it.seq })
    internal val MEDIA_ORDER = compareBy<MediaTileKey>({ it.layerId }, { it.celId }, { it.key }, { it.store })
    private val MEDIA_TILE_BYTES = MediaStores.tileBytes(TILE_SIZE)
    /** A ground tile's name ends `.g.rgba`: checked before the paint tile's `.rgba`, which it also ends with. */
    private val GROUND_SUFFIX = ".${MediaStores.GROUND}${MediaStores.GROUND_EXT}"

    /**
     * Writes the whole archive to [file] without ever leaving a half-written drawing behind.
     *
     * Order of events: write `<file>.tmp`, flush it to disk, move any existing `<file>` to
     * `<file>.bak`, then move the `.tmp` into place. So at every instant the person has either the
     * old file or the new one — and if the last rename fails, the old one is put back and the
     * message says where it went.
     */
    fun save(file: File, contents: JbContents) = ended(contents) { atomicWrite(file) { write(it, contents) } }

    /** Optional full PNG decode admission, supplied by the platform/runtime resource boundary. */
    fun save(file: File, contents: JbContents, pngVerifier: FrozenBrushAssets.PngVerifier) =
        ended(contents) { atomicWrite(file) { write(it, contents, pngVerifier) } }

    /** Runs a save of [contents] and then tells its streamed tile maps ([TileStream.finished]) that it ended, whichever way. */
    private inline fun <T> ended(contents: JbContents, save: () -> T): T = try { save() } finally {
        (contents.tiles as? TileStream<*>)?.finished()
        (contents.looks as? TileStream<*>)?.finished()
        (contents.slabs as? TileStream<*>)?.finished()
        (contents.mediaTiles as? TileStream<*>)?.finished()
    }

    /** Already validated/saved source, copied without inflating or recompressing its paint tiles. */
    internal fun copySaved(source: File, file: File) = atomicWrite(file) { out ->
        source.inputStream().use { it.copyTo(out) }
    }

    /** Tests only: called with the `.tmp` once it is written and before it replaces anything, to fail a save there. */
    @Volatile internal var beforeCommit: ((File) -> Unit)? = null

    /** The last save was close to the most one file can hold ([ArchiveLimits]); said while it still saves. */
    val nearlyFull: Boolean get() = ArchiveLimits.fill > ArchiveLimits.nearly

    /** Bench only: bring the bounds within reach of a small drawing, so the warning and the refusal can be seen. */
    fun benchLimits(entries: Int, nearly: Double) { ArchiveLimits.entries = entries; ArchiveLimits.nearly = nearly }

    private fun atomicWrite(file: File, writeBytes: (FileOutputStream) -> Unit) {
        val tmp = File(file.path + ".tmp")
        val bak = File(file.path + ".bak")
        try {
            FileOutputStream(tmp).use { out ->
                writeBytes(out)
                beforeCommit?.invoke(tmp)
                // A rename that beats a buffered write to the platter loses the last edit. This is
                // the whole reason the dance above exists, so it is not optional and not caught.
                out.fd.sync()
            }
            if (file.exists()) {
                if (bak.exists() && !bak.delete()) {
                    throw JbArchiveException(ArchivePlain.lead(ArchivePlain.BUSY, "the older ${bak.name} cannot be removed, so ${file.name} is left alone"))
                }
                if (!file.renameTo(bak)) {
                    throw JbArchiveException(ArchivePlain.lead(ArchivePlain.BUSY, "${file.name} cannot be moved aside to ${bak.name}, so it is left alone"))
                }
            }
            if (!tmp.renameTo(file)) {
                val restored = if (bak.exists()) bak.renameTo(file) else true
                if (!restored) {
                    throw JbArchiveException(ArchivePlain.lead(ArchivePlain.BUSY,
                        "${tmp.name} cannot be moved onto ${file.name}, and ${bak.name} cannot be put back either. " +
                            "The drawing is still in ${bak.name}."
                    ))
                }
                throw JbArchiveException(ArchivePlain.lead(ArchivePlain.BUSY, "${tmp.name} cannot be moved onto ${file.name}"))
            }
        } catch (e: Exception) {
            // Anything at all went wrong, so the file the person already had is still the file they
            // have. Deleting a `.tmp` that is already gone is a no-op, not an error.
            tmp.delete()
            // PLAIN-ERRORS: a full phone is said in plain words in front (ArchivePlain); the report stays behind it.
            if (e is JbArchiveNeedsBytes) throw e
            if (e is JbArchiveException) throw if (ArchivePlain.noSpace(e)) ArchivePlain.led(ArchivePlain.NO_SPACE, e) else e
            throw JbArchiveException(ArchivePlain.lead(ArchivePlain.forWrite(e), "could not save ${file.name}: ${brief(e)}"))
        } catch (e: Error) {
            // Out of memory while compressing is an Error, not an Exception: the same promise holds (the older file is
            // untouched, nothing was renamed yet) and the half-written `.tmp` must not be left to fill the phone (a 26 MB
            // one was found beside a drawing on the Note 9, 2026-11-15). The caller still hears the Error.
            tmp.delete()
            throw e
        }
    }

    /**
     * Handle-free, no-IO structural admission using the writer's actual checks. No line replay,
     * look composition or whole-ZIP serialization occurs. Stroke/brush serializability and all
     * generated payload paths are checked; encoded values are discarded one entry at a time.
     *
     * Input is BORROWED and must remain stable for this call. This neither snapshots arrays or
     * nested metadata nor issues a certificate valid after caller mutation. A queued loader must
     * own its immutable input separately. ZIP envelope/size budgets, actual saved-look coverage,
     * renderer capabilities and upload ownership are not established here. Generic archive
     * compatibility is unchanged; stricter cold-loader profiles belong at their own boundary.
     */
    internal fun requireStructure(contents: JbContents) {
        prepareStructure(contents, retainEntries = false)
    }

    /**
     * A tile's bytes as a save writes them (JBX-36): already in memory, or taken from a [TileStream] when they are
     * written ([open]) and handed back right after ([close]), so a streamed drawing is held one tile at a time.
     */
    private class Payload(val size: Int, private val bytes: ByteArray?, private val stream: TileStream<Any?>?, private val key: Any?) {
        fun open(): ByteArray = bytes ?: stream!!.take(key)
        fun close() { stream?.written(key) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <K> payloadOf(map: Map<K, ByteArray>, key: K): Payload {
        val stream = if (ArchiveCarrying.streamTiles) map as? TileStream<K> else null
        if (stream != null) {
            val size = stream.sizeOf(key) ?: throw JbArchiveException("a tile listed for this save has no length")
            return Payload(size, null, stream as TileStream<Any?>, key)
        }
        val bytes = map.getValue(key)
        return Payload(bytes.size, bytes, null, null)
    }

    private class PreparedEntries(
        val tiles: List<Pair<String, Payload>>,
        val slabs: List<Pair<String, Payload>>,
        val looks: List<Pair<String, Payload>>,
        val media: List<Pair<String, Payload>>,
        val strokes: List<Pair<String, ByteArray>>,
        val brushes: List<Pair<String, ByteArray>>,
        val brushAssets: List<Pair<String, ByteArray>>,
    )

    /** [retainEntries] controls only retention for writing, never which checks run. */
    private fun prepareStructure(contents: JbContents, retainEntries: Boolean,
                                 pngVerifier: FrozenBrushAssets.PngVerifier? = null): PreparedEntries {
        fun keep(entries: MutableList<Pair<String, ByteArray>>, path: String, bytes: ByteArray) {
            if (retainEntries) entries.add(path to bytes)
        }
        val doc = contents.doc
        val problems = DocOps.validate(doc)
        if (problems.isNotEmpty()) {
            throw JbArchiveException("this document cannot be saved: " + problems.joinToString("; "))
        }
        // New source-kind diagnostics must precede encoding, which has its own checked exception.
        // Keep ordinary codec/legacy behavior while reporting invalid captured recipes as archive
        // admission failures, before retaining encoded payloads or touching an output stream.
        for(layer in doc.layers) for(cel in DocOps.storedCels(layer)) {
            val sourceProblems = LineRules.sourceProblems(doc.version, layer, cel,
                contents.strokes[layer.id to cel.id].orEmpty())
            if(sourceProblems.isNotEmpty()) throw JbArchiveException(sourceProblems.joinToString("; "))
        }

        val declared = declaredTiles(doc)

        // Lengths only: a streamed drawing's tiles are taken when they are written, one at a time (JBX-36).
        val tileEntries = ArrayList<Pair<String, Payload>>()
        for (key in contents.tiles.keys.sortedWith(TILE_ORDER)) {
            val payload = payloadOf(contents.tiles, key)
            checkTile(key, payload.size, declared)
            // The name is made even when nothing is kept: making it is what refuses an unsafe one.
            val path = tilePath(key)
            if (retainEntries) tileEntries.add(path to payload)
        }

        // Check the reverse direction too. Validating only the supplied payloads can otherwise
        // replace a healthy file with an archive that our own reader refuses to reopen.
        for (layer in doc.layers) for (cel in DocOps.storedCels(layer)) {
            for (key in cel.tiles) {
                if (Triple(layer.id, cel.id, key) !in contents.tiles) {
                    throw JbArchiveException(
                        "the document lists tile \"$key\" of layer \"${layer.id}\" cel \"${cel.id}\", and no tile was given"
                    )
                }
            }
        }

        // Slabs above the bottom one and saved looks (v10), both directions like the tiles.
        val slabEntries = ArrayList<Pair<String, Payload>>()
        val slabsDeclared = declaredSlabs(doc)
        for (key in contents.slabs.keys.sortedWith(SLAB_ORDER)) {
            val payload = payloadOf(contents.slabs, key)
            checkSlab(key, payload.size, slabsDeclared)
            val path = slabPath(key)
            if (retainEntries) slabEntries.add(path to payload)
        }
        for ((cel, listed) in slabsDeclared) for ((key, seq) in listed) {
            if (SlabKey(cel.first, cel.second, key, seq) !in contents.slabs) {
                throw JbArchiveException(
                    "the document lists a slab at seq $seq on tile \"$key\" of layer \"${cel.first}\" cel \"${cel.second}\", and none was given"
                )
            }
        }
        val lookEntries = ArrayList<Pair<String, Payload>>()
        val looksDeclared = declaredLooks(doc)
        for (key in contents.looks.keys.sortedWith(TILE_ORDER)) {
            val payload = payloadOf(contents.looks, key)
            checkLook(key, payload.size, looksDeclared)
            val path = lookPath(key)
            if (retainEntries) lookEntries.add(path to payload)
        }
        for ((cel, keys) in looksDeclared) for (key in keys) {
            if (Triple(cel.first, cel.second, key) !in contents.looks) {
                throw JbArchiveException(
                    "the document lists a look for tile \"$key\" of layer \"${cel.first}\" cel \"${cel.second}\", and none was given"
                )
            }
        }

        // The frozen brushes (v10, D5): exactly the ones the document lists, each the brush it says it is.
        val frozen = contents.brushes
        if (frozen.keys != doc.brushes.toSet()) {
            val missing = doc.brushes.filter { it !in frozen }
            val extra = frozen.keys.filter { it !in doc.brushes }
            throw JbArchiveException(
                (if (missing.isNotEmpty()) "the document lists brush ${missing.joinToString { "\"$it\"" }}, and no copy was given. " else "") +
                    (if (extra.isNotEmpty()) "a copy of brush ${extra.joinToString { "\"$it\"" }} was given, and the document does not list it" else "")
            )
        }
        val brushEntries = ArrayList<Pair<String, ByteArray>>()
        for ((index, id) in doc.brushes.sorted().withIndex()) {
            val preset = frozen.getValue(id)
            if (preset.id != id) throw JbArchiveException("the frozen copy kept as \"$id\" says it is brush \"${preset.id}\"")
            val brushProblems = BrushValidate.validate(preset)
            if (brushProblems.isNotEmpty()) throw JbArchiveException("brush \"$id\" cannot be kept with the drawing: ${brushProblems.joinToString("; ")}")
            val text = try {
                BrushJson.encode(preset)
            } catch (e: BrushException) {
                throw JbArchiveException("brush \"$id\" cannot be kept with the drawing: ${brief(e)}")
            }
            keep(brushEntries, brushPath(index, id), text.toByteArray(Charsets.UTF_8))
        }

        val assetEntries = FrozenBrushAssets.prepare(frozen, contents.brushAssets, retainEntries, pngVerifier)
        // Unibrush U4: the brush pictures must read back exactly as they are about to be written, or this save is refused
        // and the file the person has stays: lines whose pictures come back wrong would not redraw after reopening.
        if (assetEntries.isNotEmpty()) {
            val back = try {
                FrozenBrushAssets.reopen(assetEntries.firstOrNull { it.first == FrozenBrushAssets.MANIFEST_ENTRY }?.second,
                    assetEntries.filter { it.first != FrozenBrushAssets.MANIFEST_ENTRY }.toMap(), frozen, pngVerifier)
            } catch (e: Exception) { throw JbArchiveException("the drawing's brush pictures would not read back: ${brief(e)}") }
            if (back.keys != contents.brushAssets.keys || back.any { (id, pngs) -> !pngs.sameBytes(contents.brushAssets.getValue(id)) })
                throw JbArchiveException("the drawing's brush pictures would not read back as they are")
        }

        // Media state, both directions, as for paint tiles: every file is declared, and every declared tile has state.
        val mediaDeclared = declaredMediaTiles(doc)
        val mediaEntries = ArrayList<Pair<String, Payload>>()
        for (key in contents.mediaTiles.keys.sortedWith(MEDIA_ORDER)) {
            val payload = payloadOf(contents.mediaTiles, key)
            checkMediaTile(key, payload.size, mediaDeclared)
            val path = mediaPath(key)
            if (retainEntries) mediaEntries.add(path to payload)
        }
        val given = contents.mediaTiles.keys.mapTo(HashSet()) { Triple(it.layerId, it.celId, it.key) }
        for ((cel, keys) in mediaDeclared) for (key in keys) {
            if (Triple(cel.first, cel.second, key) !in given) {
                throw JbArchiveException(
                    "the document lists media tile \"$key\" of layer \"${cel.first}\" cel \"${cel.second}\", and no state was given for it"
                )
            }
        }

        val strokeEntries = ArrayList<Pair<String, ByteArray>>()
        for (cel in contents.strokes.keys.sortedWith(CEL_ORDER)) {
            if (declared[cel] == null) {
                throw JbArchiveException(
                    "strokes are given for layer \"${cel.first}\" cel \"${cel.second}\", and this document has no such cel"
                )
            }
            // In time order on disk: the file says what covers what, whatever order the caller held the lines in.
            keep(strokeEntries, strokesPath(cel), StrokeCodec.encodeAll(contents.strokes.getValue(cel).sortedBy { it.seq }))
        }

        // The cheap record rules are shared with structural admission. Only write checks
        // geometric look reach, after this complete preparation succeeds (opening never replays).
        val lineProblems = lineProblems(doc, contents.strokes, doc.brushes.toSet(), exactLooks = null)
        if (lineProblems.isNotEmpty()) {
            throw JbArchiveException("the lines in this document cannot be saved: " + lineProblems.joinToString("; "))
        }

        // A cel that says where its strokes are, with no strokes to put there, is a drawing that
        // loses its ink on the next save. Refused here rather than discovered on someone's reopen.
        for (l in doc.layers) for (c in l.cels) {
            if (c.strokesFile != null && Pair(l.id, c.id) !in contents.strokes) {
                throw JbArchiveException(
                    "cel \"${c.id}\" of layer \"${l.id}\" says its strokes are in \"${c.strokesFile}\", and no strokes were given"
                )
            }
        }

        return PreparedEntries(tileEntries, slabEntries, lookEntries, mediaEntries, strokeEntries, brushEntries, assetEntries)
    }

    /**
     * Writes the archive to [out], which is NOT closed — `finish()` is called and the stream is
     * flushed, so the caller decides when it ends.
     *
     * Everything is checked before the first byte is written, so a refused archive leaves [out] as
     * it was found instead of half a file long.
     */
    fun write(out: OutputStream, contents: JbContents) = write(out, contents, null)

    /** Encoded PNG framing/CRC is always checked; this callback also fully decodes before writing. */
    fun write(out: OutputStream, contents: JbContents, pngVerifier: FrozenBrushAssets.PngVerifier?) {
        val (doc, entries) = prepareWrite(contents, pngVerifier)

        // STORED, because a reader can identify the file by the first bytes without inflating, and
        // because that is what OpenRaster does and what the reader expects.
        val zos = ZipOutputStream(out)
        zos.setLevel(ARCHIVE_DEFLATE_LEVEL)
        try {
            writeMimetype(zos)

            zos.putNextEntry(ZipEntry(DOCUMENT_NAME))
            zos.write(DocJson.encode(doc).toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            for (entry in entries.tiles) {
                zos.putNextEntry(ZipEntry(entry.first))
                zos.write(entry.second.open())
                zos.closeEntry()
                entry.second.close()
            }
            for (entry in entries.slabs + entries.looks) {
                zos.putNextEntry(ZipEntry(entry.first))
                zos.write(entry.second.open())
                zos.closeEntry()
                entry.second.close()
            }
            zos.setLevel(ArchiveMediaDeflate.level)
            for (entry in entries.media) {
                zos.putNextEntry(ZipEntry(entry.first))
                zos.write(entry.second.open())
                zos.closeEntry()
                entry.second.close()
            }
            zos.setLevel(ARCHIVE_DEFLATE_LEVEL)
            for (entry in entries.strokes) {
                zos.putNextEntry(ZipEntry(entry.first))
                zos.write(entry.second)
                zos.closeEntry()
            }
            for (entry in entries.brushes) {
                zos.putNextEntry(ZipEntry(entry.first))
                zos.write(entry.second)
                zos.closeEntry()
            }
            for (entry in entries.brushAssets) {
                zos.putNextEntry(ZipEntry(entry.first))
                zos.write(entry.second)
                zos.closeEntry()
            }
            val thumb = contents.thumbnailPng
            if (thumb != null) {
                zos.putNextEntry(ZipEntry(THUMBNAIL_NAME))
                zos.write(thumb)
                zos.closeEntry()
            }
            zos.finish()
            zos.flush()
            // close() is deliberately not called: it would close the caller's stream too, and
            // finish() has already written the central directory. The deflater is released when
            // the object is collected.
        } catch (e: JbArchiveException) {
            throw e
        } catch (e: Exception) {
            throw JbArchiveException("the archive could not be written: ${brief(e)}")
        }
    }

    /** Everything [write] checks and gathers before the first byte goes out: the document as it will be written, and its entries. */
    private fun prepareWrite(contents: JbContents, pngVerifier: FrozenBrushAssets.PngVerifier?): Pair<JbDocument, PreparedEntries> {
        val entries = prepareStructure(contents, retainEntries = true, pngVerifier = pngVerifier)
        // The codec writes v4. Upgrade only the prepared output header of stroke-bearing saves,
        // never caller metadata or ordinary raster/media-only legacy archives. Historical regional
        // null-source records cannot be relabelled as v11 physical truth by this upgrade.
        val doc = if(contents.strokes.isNotEmpty() && contents.doc.version < 11)
            contents.doc.copy(version = 11) else contents.doc
        val sourceProblems = lineProblems(doc, contents.strokes, contents.brushes.keys, null)
        if(sourceProblems.isNotEmpty()) throw JbArchiveException(sourceProblems.joinToString("; "))
        // Save-only geometry remains outside structural admission: this may replay CPU-supported
        // lines, and is deliberately not called by requireStructure or the reader.
        val lookProblems = ArrayList<String>()
        for (layer in doc.layers) for (cel in DocOps.storedCels(layer)) {
            lookProblems += LineRules.lookProblems(layer.id, cel,
                contents.strokes[Pair(layer.id, cel.id)].orEmpty()) { contents.brushes[it] }
        }
        if (lookProblems.isNotEmpty()) {
            throw JbArchiveException("the lines in this document cannot be saved: " + lookProblems.joinToString("; "))
        }
        admitSizes(doc, entries, contents.thumbnailPng)
        return doc to entries
    }

    /** The reader's bounds, asked of what is about to be written ([ArchiveLimits]). */
    private fun admitSizes(doc: JbDocument, entries: PreparedEntries, thumbnail: ByteArray?) {
        val document = DocJson.encode(doc).toByteArray(Charsets.UTF_8).size
        ArchiveLimits.within(DOCUMENT_NAME, document, ArchiveLimits.document)
        thumbnail?.let { ArchiveLimits.within(THUMBNAIL_NAME, it.size, ArchiveLimits.thumbnail) }
        for (e in entries.strokes) ArchiveLimits.within(e.first, e.second.size, ArchiveLimits.strokes)
        for (e in entries.brushes) ArchiveLimits.within(e.first, e.second.size, ArchiveLimits.brush)
        val painted = (entries.tiles + entries.slabs + entries.looks + entries.media).asSequence().map { it.second.size }
        val rest = (entries.strokes + entries.brushes + entries.brushAssets).asSequence().map { it.second.size }
        ArchiveLimits.admit(sequenceOf(JB_MIMETYPE.length, document) + painted + rest +
            listOfNotNull(thumbnail?.size).asSequence())
    }

    /**
     * What the last [saveCarrying] of a file wrote, kept in memory by whoever saves that file next: for every entry, a
     * checksum of the bytes it stood for and of the compressed bytes that went to the file. Nothing in it comes from the
     * disk afterwards, so a file changed or damaged since is noticed, and what cannot be trusted is written afresh.
     */
    class SaveMemo internal constructor(
        internal val path: String, internal val length: Long, internal val modified: Long,
        internal val raw: Map<String, Long>, internal val packed: Map<String, Long>,
        /** How many entries the save that made this memo carried from the older file, and how many it compressed anew. */
        val carried: Int, val fresh: Int,
        /** The fingerprint the canvas gave for an entry's bytes, where it gave one ([SparseContents]). */
        internal val tags: Map<String, cc.joycreator.joybrush.core.paint.TileFingerprint.Print> = emptyMap(),
    )

    /**
     * [save], rewriting only what changed: an entry whose bytes are the ones the save that made [memo] wrote is copied
     * from the file as its compressed bytes lie there ([ZipCarry]); everything else is compressed anew. The file made is
     * the same archive [save] would make, entry for entry, and it is written whole to `.tmp` and moved into place by the
     * same steps, so the older file is intact until the new one is. With no [memo], or a file that is not the one the
     * memo remembers (another path, another length or time), every entry is written anew. Returns the memo for the next
     * save of this file.
     *
     * An entry is carried only when all of these hold: the memo knows it; its bytes have the same length, CRC-32 and
     * Adler-32 as then; the file's directory lists it with that length and CRC-32; and the compressed bytes read from
     * the file have the CRC-32 they had when they were written. On a Note 9 a full page of oil took 9 s to write when
     * all of it was compressed every time (2026-11-15); a stroke changes a handful of tiles.
     */
    fun saveCarrying(file: File, contents: JbContents, memo: SaveMemo?): SaveMemo {
        var made: SaveMemo? = null
        ended(contents) { atomicWrite(file) { out -> made = writeCarrying(out, contents, file, memo, emptyMap(), emptyMap()) } }
        val m = made ?: throw JbArchiveException("could not save ${file.name}")
        return SaveMemo(file.path, file.length(), file.lastModified(), m.raw, m.packed, m.carried, m.fresh)
    }

    /**
     * The record a save of [file] would have left ([SaveMemo]), made from the file as it lies, for a drawing that was just
     * OPENED from it: [tilePrints] and [mediaPrints] are the fingerprints of its tiles as they went onto the canvas from
     * this file's bytes. With it the first save after an open takes the unchanged tiles from the file like any later save
     * (it used to read back and compress the whole drawing again: 18 s for a full page on the Note 9).
     *
     * Only the tiles named are remembered, each with the checksum the file's directory gives for it and the checksum of
     * its compressed bytes as they are read now; everything else is written anew by the next save. Null when the file
     * cannot be read as a zip or does not hold a named tile as a deflated entry: the next save then reads everything.
     * The caller must be sure the drawing came from THIS file (not its backup) and that nothing wrote it since.
     */
    fun memoOf(file: File, tilePrints: Map<Triple<String, String, String>, cc.joycreator.joybrush.core.paint.TileFingerprint.Print>,
               mediaPrints: Map<MediaTileKey, cc.joycreator.joybrush.core.paint.TileFingerprint.Print>): SaveMemo? {
        val tags = HashMap<String, cc.joycreator.joybrush.core.paint.TileFingerprint.Print>(tilePrints.size + mediaPrints.size)
        for ((key, p) in tilePrints) tags[tilePath(key)] = p
        for ((key, p) in mediaPrints) tags[mediaPath(key)] = p
        if (tags.size != tilePrints.size + mediaPrints.size) return null
        val length = file.length(); val modified = file.lastModified()
        val raw = HashMap<String, Long>(tags.size * 2)
        val packed = HashMap<String, Long>(tags.size * 2)
        try {
            java.io.RandomAccessFile(file, "r").use { raf ->
                val index = ZipCarry.index(raf)
                var hold = ByteArray(1 shl 20)
                val crc = CRC32()
                for (name in tags.keys) {
                    val kept = index[name] ?: return null
                    if (kept.method != ZipCarry.DEFLATED || kept.compressedSize > Int.MAX_VALUE / 2) return null
                    val n = kept.compressedSize.toInt()
                    if (hold.size < n) hold = ByteArray(n)
                    raf.seek(kept.dataOffset); raf.readFully(hold, 0, n)
                    crc.reset(); crc.update(hold, 0, n)
                    packed[name] = crc.value
                    // The bytes' own checksum is the directory's CRC-32. Their Adler-32 is not known without inflating
                    // them, and is never needed for a tile that comes without bytes; a value no Adler-32 can have keeps
                    // a tile that comes WITH bytes from ever being taken for this one (it is then compressed anew).
                    raw[name] = (kept.crc shl 32) or NO_ADLER
                }
            }
        } catch (e: Exception) { return null }
        if (file.length() != length || file.lastModified() != modified) return null
        return SaveMemo(file.path, length, modified, raw, packed, 0, 0, tags)
    }
    /** Both halves of an Adler-32 are below 65,521, so this is never one. */
    private const val NO_ADLER = 0xFFFFFFFFL

    /** CRC-32 of [bytes] in the high half, Adler-32 in the low (bench and tests: one number for a tile's bytes). */
    fun sumOf(bytes: ByteArray): Long {
        val crc = CRC32(); crc.update(bytes)
        val adler = java.util.zip.Adler32(); adler.update(bytes)
        return (crc.value shl 32) or adler.value
    }

    /**
     * [saveCarrying] for a drawing some of whose tiles were not read back ([SparseContents]). Every check a save makes
     * is made (the document against the tiles, both ways), and a tile without bytes is taken from the older file only
     * when the last save's record holds this very fingerprint for it, and then under exactly the conditions any carried
     * tile meets: the file's directory lists it with the length and checksum that save wrote, and its compressed bytes
     * are the ones that save wrote. If one of them cannot be, [JbArchiveNeedsBytes]: nothing is written, the older
     * file stays, and the caller saves the whole drawing. The fingerprints given for tiles that came with bytes are
     * remembered in the memo returned.
     */
    fun saveCarrying(file: File, sparse: SparseContents, memo: SaveMemo?): SaveMemo = ended(sparse.contents) { saveSparse(file, sparse, memo) }

    private fun saveSparse(file: File, sparse: SparseContents, memo: SaveMemo?): SaveMemo {
        if (!sparse.whole && memo == null) throw JbArchiveNeedsBytes("no earlier save of ${file.name} is remembered")
        val unread = HashMap<String, Unread>(sparse.tiles.size + sparse.mediaTiles.size)
        // Stand-ins of the right size so the document is checked against every tile as always. They are never written:
        // a tile named in [unread] is carried or the save is refused, and that is checked by name below.
        // The tiles that came with bytes are not copied (they may be a stream, taken one at a time as they are written):
        // the stand-ins are laid beside them.
        val tileStandIns = HashMap<Triple<String, String, String>, ByteArray>(sparse.tiles.size * 2)
        for ((key, u) in sparse.tiles) {
            if (key in sparse.contents.tiles) throw JbArchiveException("tile ${tilePath(key)} was given with and without its bytes")
            if (u.size != TILE_BYTES) throw JbArchiveNeedsBytes("tile ${tilePath(key)} is remembered with another size")
            tileStandIns[key] = standIn(TILE_BYTES); unread[tilePath(key)] = u
        }
        val mediaStandIns = HashMap<MediaTileKey, ByteArray>(sparse.mediaTiles.size * 2)
        for ((key, u) in sparse.mediaTiles) {
            if (key in sparse.contents.mediaTiles) throw JbArchiveException("tile ${mediaPath(key)} was given with and without its bytes")
            val size = try { cc.joycreator.joybrush.core.media.MediaStores.tileBytes(TILE_SIZE, key.store) } catch (e: RuntimeException) { -1 }
            if (size <= 0 || u.size != size) throw JbArchiveNeedsBytes("tile ${mediaPath(key)} is remembered with another size")
            mediaStandIns[key] = standIn(size); unread[mediaPath(key)] = u
        }
        val tiles: Map<Triple<String, String, String>, ByteArray> =
            if (tileStandIns.isEmpty()) sparse.contents.tiles else TilesWithExtra(sparse.contents.tiles, tileStandIns)
        val media: Map<MediaTileKey, ByteArray> =
            if (mediaStandIns.isEmpty()) sparse.contents.mediaTiles else TilesWithExtra(sparse.contents.mediaTiles, mediaStandIns)
        if (unread.size != sparse.tiles.size + sparse.mediaTiles.size) throw JbArchiveException("two tiles of this drawing share a file name")
        val filled = if (sparse.whole) sparse.contents else sparse.contents.copy(tiles = tiles, mediaTiles = media)
        val prints = HashMap<String, cc.joycreator.joybrush.core.paint.TileFingerprint.Print>(sparse.tilePrints.size + sparse.mediaPrints.size)
        for ((key, p) in sparse.tilePrints) if (key in sparse.contents.tiles) prints[tilePath(key)] = p
        for ((key, p) in sparse.mediaPrints) if (key in sparse.contents.mediaTiles) prints[mediaPath(key)] = p
        var made: SaveMemo? = null
        atomicWrite(file) { out -> made = writeCarrying(out, filled, file, memo, unread, prints) }
        val m = made ?: throw JbArchiveException("could not save ${file.name}")
        return SaveMemo(file.path, file.length(), file.lastModified(), m.raw, m.packed, m.carried, m.fresh, m.tags)
    }

    private val standIns = java.util.concurrent.ConcurrentHashMap<Int, ByteArray>()
    private fun standIn(size: Int): ByteArray = standIns.getOrPut(size) { ByteArray(size) }

    private fun writeCarrying(out: OutputStream, contents: JbContents, old: File, memo: SaveMemo?, unread: Map<String, Unread>,
                              prints: Map<String, cc.joycreator.joybrush.core.paint.TileFingerprint.Print>): SaveMemo {
        val (doc, entries) = prepareWrite(contents, null)
        // A tile's bytes are taken only when its turn comes and handed back once written (JBX-36): [Payload].
        class Item(val name: String, val payload: Payload, val level: Int)
        fun held(bytes: ByteArray) = Payload(bytes.size, bytes, null, null)
        val items = ArrayList<Item>()
        items += Item(MIMETYPE_NAME, held(JB_MIMETYPE.toByteArray(Charsets.US_ASCII)), -1)
        items += Item(DOCUMENT_NAME, held(DocJson.encode(doc).toByteArray(Charsets.UTF_8)), ARCHIVE_DEFLATE_LEVEL)
        for (e in entries.tiles) items += Item(e.first, e.second, ARCHIVE_DEFLATE_LEVEL)
        for (e in entries.slabs + entries.looks) items += Item(e.first, e.second, ARCHIVE_DEFLATE_LEVEL)
        for (e in entries.media) items += Item(e.first, e.second, ArchiveMediaDeflate.level)
        for (e in entries.strokes) items += Item(e.first, held(e.second), ARCHIVE_DEFLATE_LEVEL)
        for (e in entries.brushes) items += Item(e.first, held(e.second), ARCHIVE_DEFLATE_LEVEL)
        for (e in entries.brushAssets) items += Item(e.first, held(e.second), ARCHIVE_DEFLATE_LEVEL)
        contents.thumbnailPng?.let { items += Item(THUMBNAIL_NAME, held(it), ARCHIVE_DEFLATE_LEVEL) }

        val trusted = memo != null && old.isFile && memo.path == old.path && memo.length == old.length() && memo.modified == old.lastModified()
        val raf = if (trusted) try { java.io.RandomAccessFile(old, "r") } catch (e: java.io.IOException) { null } else null
        try {
            val index = raf?.let { try { ZipCarry.index(it) } catch (e: Exception) { null } }
            val buffered = java.io.BufferedOutputStream(out, 1 shl 16)
            val w = ZipCarry.Writer(buffered)
            val raw = HashMap<String, Long>(items.size * 2)
            val packed = HashMap<String, Long>(items.size * 2)
            val tags = HashMap<String, cc.joycreator.joybrush.core.paint.TileFingerprint.Print>(prints.size + unread.size)
            var carried = 0
            var fresh = 0
            var hold = ByteArray(1 shl 20)
            val crc = CRC32()
            val adler = java.util.zip.Adler32()
            if (unread.isNotEmpty()) {
                val named = items.count { it.name in unread }
                if (named != unread.size) throw JbArchiveException("${unread.size - named} tiles without bytes are not tiles of this drawing")
                if (index == null) throw JbArchiveNeedsBytes("the older file is not the one the last save wrote")
            }
            var traced = 0
            for (item in items) {
                if (ArchiveCarrying.trace != null && traced++ % 150 == 0) ArchiveCarrying.trace?.invoke("writing ${traced - 1}/${items.size} (${item.name}): heap ${Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) shr 20 }} MB of ${Runtime.getRuntime().maxMemory() shr 20}")
                // A tile without bytes (a stand-in) is never taken; any other is taken now and handed back once written.
                val bytes: ByteArray? = if (item.name in unread) null else item.payload.open()
                // A tile that was not read back: the last save must have been given this very fingerprint for it; its
                // checksum is then the one that save wrote, and its bytes here are a stand-in that must never reach the file.
                val u = unread[item.name]
                val sum: Long; val length: Long; val rawCrc: Long
                if (u != null) {
                    val then = memo?.raw?.get(item.name)
                    val tag = memo?.tags?.get(item.name)
                    if (then == null || tag == null || tag != u.print) throw JbArchiveNeedsBytes("the last save did not write ${item.name} as it is now")
                    sum = then; length = u.size.toLong(); rawCrc = then ushr 32
                    tags[item.name] = u.print
                } else {
                    prints[item.name]?.let { tags[item.name] = it }
                    val b = bytes!!
                    crc.reset(); crc.update(b)
                    adler.reset(); adler.update(b)
                    sum = (crc.value shl 32) or adler.value; length = b.size.toLong(); rawCrc = crc.value
                }
                raw[item.name] = sum
                val kept = index?.get(item.name)
                var done = false
                // The first entry stays the stored mimetype whatever the older file held; it is 22 bytes.
                // The same bytes as then: the last save remembers this very checksum of them; or, for a file known only by
                // its directory (memoOf: a drawing just opened), the canvas gives with the bytes the fingerprint that file's
                // tile went on with, and the bytes have the directory's CRC-32.
                val then = memo?.raw?.get(item.name)
                val same = then == sum || (u == null && then != null && (then and 0xFFFFFFFFL) == NO_ADLER &&
                    prints[item.name].let { it != null && it == memo?.tags?.get(item.name) })
                if (kept != null && raf != null && memo != null && item.level >= 0 && same &&
                    kept.size == length && kept.crc == rawCrc && kept.method == ZipCarry.DEFLATED &&
                    kept.compressedSize <= Int.MAX_VALUE / 2) {
                    val n = kept.compressedSize.toInt()
                    if (hold.size < n) hold = ByteArray(n)
                    val read = try { raf.seek(kept.dataOffset); raf.readFully(hold, 0, n); true } catch (e: java.io.IOException) { false }
                    if (read) {
                        crc.reset(); crc.update(hold, 0, n)
                        if (crc.value == memo.packed[item.name]) {
                            w.packed(kept, hold, n)
                            packed[item.name] = crc.value
                            carried++
                            done = true
                        }
                    }
                }
                if (!done && u != null) throw JbArchiveNeedsBytes("the older file does not hold ${item.name} as it was last saved")
                if (!done) { packed[item.name] = w.fresh(item.name, bytes!!, item.level); fresh++ }
                if (bytes != null) item.payload.close()
            }
            w.finish()
            buffered.flush()
            return SaveMemo(old.path, 0L, 0L, raw, packed, carried, fresh, tags)
        } catch (e: JbArchiveException) {
            throw e
        } catch (e: Exception) {
            throw JbArchiveException("the archive could not be written: ${brief(e)}")
        } finally {
            try { raf?.close() } catch (_: java.io.IOException) { }
        }
    }

    /**
     * Reads an archive. [input] is NOT closed — it belongs to the caller.
     *
     * Refuses: an entry name that could climb out of a folder, a duplicated name, a first entry
     * that is not a STORED `mimetype`, a `mimetype` that says something else, no `document.json`, a
     * document that fails `DocOps.validate`, a tile that is not [TILE_BYTES] bytes, a tile listed by
     * the document that the archive does not have, and an entry that declares more bytes than it is
     * allowed. Unknown entries are ignored, but only after their NAMES have been checked.
     *
     * EVERY refusal arrives as a [JbArchiveException] — that is the promise this function makes, and
     * it is why there is a `RuntimeException` catch below. `java.util.zip` is not a tidy library:
     * a hostile file can come back as a `ZipException`, an `IllegalArgumentException` out of a
     * decoder, or something else new, and a caller that catches one type and says "this file is
     * damaged, here is why" must not be handed a raw exception from underneath it. The catch names
     * the exception class in the message so a bug in this file is still diagnosable from one line.
     *
     * A duplicate entry name is refused here even though [write] can never produce one:
     * `ZipOutputStream` keeps its own set of names and throws `ZipException: duplicate entry` before
     * the second one reaches the disk. Another tool can still build such a file, so the guard stays.
     *
     * **Older drawings (JB-5.20 D13).** A file older than version 10 whose layers include INK ones opens with them as PAINT
     * layers of lines ([DocJson.decode]). Those lines name brushes by id and the file has no frozen copies, so
     * [legacyBrushes] (the library) supplies the copies, which are then kept with the drawing from the next save. A line
     * whose brush it cannot supply makes the file unopenable, in words: guessing a brush would draw the line differently.
     */
    fun read(input: InputStream, legacyBrushes: ((String) -> BrushPreset?)? = null): JbContents =
        read(input, legacyBrushes, null)

    fun read(input: InputStream, legacyBrushes: ((String) -> BrushPreset?)?,
             pngVerifier: FrozenBrushAssets.PngVerifier?): JbContents = read(input, legacyBrushes, pngVerifier, null, null, null, null)

    /**
     * [deferred] not null: every check is made exactly as without it, on every byte, but a media tile's bytes are let go
     * once checked; its entry name, size and the CRC of the bytes read are noted in [deferred] and the contents returned
     * hold a stand-in of the right size in its place ([openDeferringMedia] puts the real reader there).
     */
    private fun read(input: InputStream, legacyBrushes: ((String) -> BrushPreset?)?,
                     pngVerifier: FrozenBrushAssets.PngVerifier?, deferred: MutableMap<MediaTileKey, DeferredMedia.Entry>?,
                     deferredTiles: MutableMap<Triple<String, String, String>, DeferredMedia.Entry>?,
                     deferredLooks: MutableMap<Triple<String, String, String>, DeferredMedia.Entry>?,
                     deferredSlabs: MutableMap<SlabKey, DeferredMedia.Entry>?): JbContents {
        val zis = ZipInputStream(input)
        val names = HashSet<String>()
        val budget = ByteBudget(ArchiveLimits.totalBytes)
        var mimetypeSeen = false
        var document: ByteArray? = null
        var thumbnail: ByteArray? = null
        val tiles = LinkedHashMap<Triple<String, String, String>, ByteArray>()
        val strokes = LinkedHashMap<Pair<String, String>, List<StrokeRecord>>()
        val media = LinkedHashMap<MediaTileKey, ByteArray>()
        val slabs = LinkedHashMap<SlabKey, ByteArray>()
        val looks = LinkedHashMap<Triple<String, String, String>, ByteArray>()
        val brushes = LinkedHashMap<String, BrushPreset>()
        var imageManifest: ByteArray? = null
        val imagePayloads = LinkedHashMap<String, ByteArray>()
        var imageBytes = 0L
        var count = 0

        try {
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name

                // Checked before a single byte of this entry is inflated: a name is the only part of
                // an archive that can reach outside the folder it is opened in.
                val why = unsafeReason(name)
                if (why != null) throw JbArchiveException("entry \"$name\" is refused: $why")
                if (!names.add(name)) throw JbArchiveException("entry \"$name\" is in this archive twice")
                count++
                if (count > ArchiveLimits.entries) {
                    throw JbArchiveException("this archive has more than ${ArchiveLimits.entries} entries")
                }
                if (count == 1 && name != MIMETYPE_NAME) {
                    throw JbArchiveException("the first entry must be \"$MIMETYPE_NAME\" but it is \"$name\"")
                }
                if (entry.isDirectory) {
                    zis.closeEntry()
                    continue
                }

                when {
                    name == MIMETYPE_NAME -> {
                        if (entry.method != ZipEntry.STORED) {
                            throw JbArchiveException("\"mimetype\" must be STORED, the way it is written")
                        }
                        val bytes = readBounded(zis, entry, MAX_MIMETYPE_BYTES, budget)
                        // The bytes are not put in the message: they came from outside, and a control
                        // character or a fake "cannot open:" in a log helps nobody.
                        if (!bytes.contentEquals(JB_MIMETYPE.toByteArray(Charsets.US_ASCII))) {
                            throw JbArchiveException("\"mimetype\" is not \"$JB_MIMETYPE\" (it is ${bytes.size} bytes)")
                        }
                        mimetypeSeen = true
                    }

                    name == DOCUMENT_NAME -> {
                        document = readBounded(zis, entry, ArchiveLimits.document, budget)
                    }

                    name == THUMBNAIL_NAME -> {
                        thumbnail = readBounded(zis, entry, ArchiveLimits.thumbnail, budget)
                    }

                    name == FrozenBrushAssets.MANIFEST_ENTRY -> {
                        val limit = minOf(FrozenBrushAssets.MAX_MANIFEST_BYTES.toLong(), FrozenBrushAssets.MAX_ARCHIVE_BYTES - imageBytes).toInt()
                        val bytes = readBounded(zis, entry, limit, budget)
                        imageManifest = bytes
                        imageBytes += bytes.size
                    }

                    FrozenBrushAssets.isAssetEntry(name) -> {
                        if (!FrozenBrushAssets.isBlobEntry(name)) throw JbArchiveException("Unknown frozen image entry: $name")
                        val limit = minOf(FrozenBrushAssets.MAX_PNG_BYTES.toLong(), FrozenBrushAssets.MAX_ARCHIVE_BYTES - imageBytes).toInt()
                        val bytes = readBounded(zis, entry, limit, budget)
                        imagePayloads[name] = bytes
                        imageBytes += bytes.size
                    }

                    name.startsWith("$LAYERS_DIR/") && name.endsWith(MediaStores.EXT) -> {
                        val parts = name.split('/')
                        val stem = parts.getOrNull(3)?.dropLast(MediaStores.EXT.length)
                        val dot = stem?.lastIndexOf('.') ?: -1
                        if (parts.size != 4 || stem == null || dot <= 0) {
                            throw JbArchiveException("entry \"$name\" is a media path, but not layers/<layer>/<cel>/<tx>_<ty>.<store>${MediaStores.EXT}")
                        }
                        val key = MediaTileKey(parts[1], parts[2], stem.substring(0, dot), stem.substring(dot + 1))
                        if (!isTileKey(key.key)) throw JbArchiveException("entry \"$name\" is media state, but \"${key.key}\" is not a \"tx_ty\" tile key")
                        if (key.store !in MediaStores.ALL) {
                            throw JbArchiveException("entry \"$name\" is media state for \"${key.store}\", which is not one of ${MediaStores.ALL.joinToString(", ")}")
                        }
                        val bytes = readBounded(zis, entry, MEDIA_TILE_BYTES + 1, budget)
                        if (bytes.size != MEDIA_TILE_BYTES) {
                            throw JbArchiveException("media tile \"$name\" is ${bytes.size} bytes, a media tile is $MEDIA_TILE_BYTES")
                        }
                        media[key] = if (deferred == null) bytes else DeferredMedia.note(deferred, key, name, bytes)
                    }

                    name.startsWith("$LAYERS_DIR/") && name.endsWith(GROUND_SUFFIX) -> {
                        val parts = name.split('/')
                        val stem = parts.getOrNull(3)?.dropLast(GROUND_SUFFIX.length)
                        if (parts.size != 4 || stem == null || !isTileKey(stem)) {
                            throw JbArchiveException("entry \"$name\" is a media ground path, but not layers/<layer>/<cel>/<tx>_<ty>$GROUND_SUFFIX")
                        }
                        val bytes = readBounded(zis, entry, TILE_BYTES + 1, budget)
                        if (bytes.size != TILE_BYTES) {
                            throw JbArchiveException("media ground tile \"$name\" is ${bytes.size} bytes, a ground tile is $TILE_BYTES")
                        }
                        val key = MediaTileKey(parts[1], parts[2], stem, MediaStores.GROUND)
                        media[key] = if (deferred == null) bytes else DeferredMedia.note(deferred, key, name, bytes)
                    }

                    name.startsWith("$LAYERS_DIR/") && name.endsWith(LOOK_SUFFIX) -> {
                        val parts = name.split('/')
                        val stem = parts.getOrNull(3)?.dropLast(LOOK_SUFFIX.length)
                        if (parts.size != 4 || stem == null || !isTileKey(stem)) {
                            throw JbArchiveException("entry \"$name\" is a look path, but not layers/<layer>/<cel>/<tx>_<ty>$LOOK_SUFFIX")
                        }
                        val bytes = readBounded(zis, entry, TILE_BYTES + 1, budget)
                        if (bytes.size != TILE_BYTES) {
                            throw JbArchiveException("look \"$name\" is ${bytes.size} bytes, a look tile is $TILE_BYTES")
                        }
                        val at = Triple(parts[1], parts[2], stem)
                        looks[at] = if (deferredLooks == null) bytes else DeferredMedia.note(deferredLooks, at, name, bytes)
                    }

                    name.startsWith("$LAYERS_DIR/") && name.endsWith(TILE_EXT) && SLAB_STEM.matches(name.substringAfterLast('/').dropLast(TILE_EXT.length)) -> {
                        val parts = name.split('/')
                        val m = SLAB_STEM.matchEntire(parts.last().dropLast(TILE_EXT.length))!!
                        if (parts.size != 4) {
                            throw JbArchiveException("entry \"$name\" is a slab path, but not layers/<layer>/<cel>/<tx>_<ty>.s<seq>.rgba")
                        }
                        if (!isTileKey(m.groupValues[1])) throw JbArchiveException("entry \"$name\" is a slab, but \"${m.groupValues[1]}\" is not a \"tx_ty\" tile key")
                        val seq = m.groupValues[2].toLongOrNull() ?: throw JbArchiveException(
                            "entry \"$name\" has a slab sequence outside the supported range"
                        )
                        val bytes = readBounded(zis, entry, TILE_BYTES + 1, budget)
                        if (bytes.size != TILE_BYTES) {
                            throw JbArchiveException("slab \"$name\" is ${bytes.size} bytes, a slab is $TILE_BYTES")
                        }
                        val key = SlabKey(parts[1], parts[2], m.groupValues[1], seq)
                        if (slabs.put(key, if (deferredSlabs == null) bytes else DeferredMedia.note(deferredSlabs, key, name, bytes)) != null) throw JbArchiveException("this archive keeps slab \"$key\" twice")
                    }

                    name.startsWith("$BRUSHES_DIR/") && name.endsWith(BRUSH_EXT) -> {
                        if (name.split('/').size != 2) {
                            throw JbArchiveException("entry \"$name\" is a brush path, but not brushes/<name>$BRUSH_EXT")
                        }
                        val bytes = readBounded(zis, entry, ArchiveLimits.brush, budget)
                        val preset = try {
                            BrushJson.decodeChecked(bytes.toString(Charsets.UTF_8))
                        } catch (e: BrushException) {
                            throw JbArchiveException("the frozen brush \"$name\" cannot be read: ${brief(e)}")
                        }
                        if (brushes.put(preset.id, preset) != null) {
                            throw JbArchiveException("this archive keeps brush \"${preset.id}\" twice")
                        }
                    }

                    name.startsWith("$LAYERS_DIR/") && name.endsWith(TILE_EXT) -> {
                        val parts = name.split('/')
                        if (parts.size != 4) {
                            throw JbArchiveException("entry \"$name\" is a tile path, but not layers/<layer>/<cel>/<tx>_<ty>.rgba")
                        }
                        val key = parts[3].dropLast(TILE_EXT.length)
                        val xy = key.split('_', limit = 2)
                        if (xy.size != 2 || xy[0].toIntOrNull() == null || xy[1].toIntOrNull() == null) {
                            throw JbArchiveException("entry \"$name\" is a tile, but \"$key\" is not a \"tx_ty\" tile key")
                        }
                        // TILE_BYTES + 1, not TILE_BYTES: a tile one byte too long is a wrong-size
                        // tile and says so, rather than an anonymous overflow.
                        val bytes = readBounded(zis, entry, TILE_BYTES + 1, budget)
                        if (bytes.size != TILE_BYTES) {
                            throw JbArchiveException("tile \"$name\" is ${bytes.size} bytes, a paint tile is $TILE_BYTES")
                        }
                        val at = Triple(parts[1], parts[2], key)
                        tiles[at] = if (deferredTiles == null) bytes else DeferredMedia.note(deferredTiles, at, name, bytes)
                    }

                    name.startsWith("$LAYERS_DIR/") && name.endsWith("/$STROKES_NAME") -> {
                        val parts = name.split('/')
                        if (parts.size != 4) {
                            throw JbArchiveException("entry \"$name\" is a strokes path, but not layers/<layer>/<cel>/strokes.jbs")
                        }
                        val bytes = readBounded(zis, entry, ArchiveLimits.strokes, budget)
                        strokes[Pair(parts[1], parts[2])] = decodeStrokes(bytes, name)
                    }

                    else -> {
                        // Forward compatibility: an entry this build does not know is skipped, and
                        // it is still drained so the reader can reach the next one.
                        drainBounded(zis, entry, MAX_IGNORED_BYTES, budget)
                    }
                }
                zis.closeEntry()
            }
        } catch (e: IOException) {
            // Real: ZipInputStream throws ZipException or EOFException on a truncated or mangled
            // archive, and this is the path where a half-copied file is read.
            throw JbArchiveException("this archive cannot be read: ${brief(e)}")
        } catch (e: RuntimeException) {
            // Real, and not paranoia: everything from here on is JDK code being handed hostile
            // bytes. See the promise on [read].
            throw JbArchiveException("this archive cannot be read: ${e.javaClass.simpleName}: ${brief(e)}")
        }

        if (!mimetypeSeen) throw JbArchiveException("this archive has no \"$MIMETYPE_NAME\" entry")
        val docBytes = document ?: throw JbArchiveException("this archive has no \"$DOCUMENT_NAME\" entry")
        return documentFrom(docBytes, tiles, strokes, thumbnail, media, slabs, looks, brushes, legacyBrushes,
            imageManifest, imagePayloads, pngVerifier)
    }

    /**
     * The second half of [read]: is what arrived a document at all, and does what arrived agree with
     * what the document says it should be? Split out so the whole of it can sit behind one catch,
     * because the json decoder and the validators are the other place untrusted bytes reach code that
     * was written assuming a well-formed document.
     */
    private fun documentFrom(
        docBytes: ByteArray,
        tiles: Map<Triple<String, String, String>, ByteArray>,
        strokes: Map<Pair<String, String>, List<StrokeRecord>>,
        thumbnail: ByteArray?,
        media: Map<MediaTileKey, ByteArray> = emptyMap(),
        slabs: Map<SlabKey, ByteArray> = emptyMap(),
        looks: Map<Triple<String, String, String>, ByteArray> = emptyMap(),
        brushes: Map<String, BrushPreset> = emptyMap(),
        legacyBrushes: ((String) -> BrushPreset?)? = null,
        imageManifest: ByteArray? = null,
        imagePayloads: Map<String, ByteArray> = emptyMap(),
        pngVerifier: FrozenBrushAssets.PngVerifier? = null,
    ): JbContents = try {
        val text = docBytes.toString(Charsets.UTF_8)
        var doc = try {
            DocJson.decode(text)
        } catch (e: DocException) {
            // DocJson.decode states the problem in words. This only says which file it was reading.
            throw JbArchiveException("\"$DOCUMENT_NAME\" cannot be read: ${e.message ?: "it is not JSON the document shape allows"}")
        }

        val problems = DocOps.validate(doc)
        if (problems.isNotEmpty()) {
            throw JbArchiveException("the document in this archive is not valid: " + problems.joinToString("; "))
        }

        val declared = declaredTiles(doc)
        for (l in doc.layers) for (c in DocOps.storedCels(l)) {
            for (key in c.tiles) {
                if (Triple(l.id, c.id, key) !in tiles) {
                    throw JbArchiveException(
                        "the document lists tile \"$key\" of layer \"${l.id}\" cel \"${c.id}\", and this archive does not have it"
                    )
                }
            }
            if (c.strokesFile != null && Pair(l.id, c.id) !in strokes) {
                throw JbArchiveException(
                    "cel \"${c.id}\" of layer \"${l.id}\" says its strokes are in \"${c.strokesFile}\", and this archive does not have them"
                )
            }
        }
        for (key in tiles.keys) {
            if (key.third !in declared[Pair(key.first, key.second)].orEmpty()) {
                throw JbArchiveException(
                    "this archive has tile \"${key.third}\" for cel \"${key.second}\" of layer \"${key.first}\", which the document does not list"
                )
            }
        }
        for (cel in strokes.keys) {
            if (!declared.containsKey(cel)) {
                throw JbArchiveException(
                    "this archive has strokes for cel \"${cel.second}\" of layer \"${cel.first}\", which the document does not have"
                )
            }
        }

        val mediaDeclared = declaredMediaTiles(doc)
        for ((key, bytes) in media) checkMediaTile(key, bytes.size, mediaDeclared)
        val present = media.keys.mapTo(HashSet()) { Triple(it.layerId, it.celId, it.key) }
        for ((cel, keys) in mediaDeclared) for (key in keys) {
            if (Triple(cel.first, cel.second, key) !in present) {
                throw JbArchiveException(
                    "the document lists media tile \"$key\" of layer \"${cel.first}\" cel \"${cel.second}\", and this archive has no state for it"
                )
            }
        }

        // Slabs and looks (v10), both directions.
        val slabsDeclared = declaredSlabs(doc)
        for ((key, bytes) in slabs) checkSlab(key, bytes.size, slabsDeclared)
        for ((cel, listed) in slabsDeclared) for ((key, seq) in listed) {
            if (SlabKey(cel.first, cel.second, key, seq) !in slabs) {
                throw JbArchiveException(
                    "the document lists a slab at seq $seq on tile \"$key\" of layer \"${cel.first}\" cel \"${cel.second}\", and this archive does not have it"
                )
            }
        }
        val looksDeclared = declaredLooks(doc)
        for ((key, bytes) in looks) checkLook(key, bytes.size, looksDeclared)
        for ((cel, keys) in looksDeclared) for (key in keys) {
            if (Triple(cel.first, cel.second, key) !in looks) {
                throw JbArchiveException(
                    "the document lists a look for tile \"$key\" of layer \"${cel.first}\" cel \"${cel.second}\", and this archive does not have it"
                )
            }
        }

        // The brushes the lines use (D5). A drawing older than version 10 has none frozen: fill them from the library.
        var frozen = brushes
        if ((DocJson.fileVersion(text) ?: DOC_VERSION) < 10) {
            val used = strokes.values.flatten().map { it.brushId }.toSortedSet()
            if (used.isNotEmpty()) {
                val copies = LinkedHashMap<String, BrushPreset>()
                for (id in used) {
                    val copy = legacyBrushes?.invoke(id) ?: throw JbArchiveException(
                        "this older drawing has lines drawn with brush \"$id\", which this version of JoyBrush does not have, " +
                            "so it cannot keep them as editable lines yet"
                    )
                    if (copy.id != id) throw JbArchiveException("the legacy copy requested as \"$id\" says it is brush \"${copy.id}\"")
                    val brushProblems = BrushValidate.validate(copy)
                    if (brushProblems.isNotEmpty()) throw JbArchiveException("the legacy brush \"$id\" cannot be kept with the drawing: ${brushProblems.joinToString("; ")}")
                    // A resolver is an import boundary, like brushes/ JSON. Validate the supplied frozen definition,
                    // so opening cannot succeed only for its next save to fail or silently repair the brush.
                    try { BrushJson.encode(copy) } catch (e: BrushException) {
                        throw JbArchiveException("the legacy brush \"$id\" cannot be kept with the drawing: ${brief(e)}")
                    }
                    copies[id] = copy
                }
                frozen = copies
                // Frozen brush migration introduced v10, not a historical physical capture domain.
                // Raising an old regional source to v11 here would wrongly refuse a valid read.
                doc = doc.copy(version = maxOf(10, doc.version), brushes = used.toList())
            }
        }
        if (frozen.keys != doc.brushes.toSet()) {
            val missing = doc.brushes.filter { it !in frozen }
            val extra = frozen.keys.filter { it !in doc.brushes }
            throw JbArchiveException(
                (if (missing.isNotEmpty()) "the document lists brush ${missing.joinToString { "\"$it\"" }}, and this archive has no copy of it. " else "") +
                    (if (extra.isNotEmpty()) "this archive keeps a copy of brush ${extra.joinToString { "\"$it\"" }}, which the document does not list" else "")
            )
        }

        val brushAssets = FrozenBrushAssets.reopen(imageManifest, imagePayloads, frozen, pngVerifier)

        // The records themselves. Opening never replays a line (D3), so the look check here is the cheap one.
        val lineProblems = lineProblems(doc, strokes, doc.brushes.toSet(), exactLooks = null)
        if (lineProblems.isNotEmpty()) {
            throw JbArchiveException("the lines in this archive are not valid: " + lineProblems.joinToString("; "))
        }

        // In time order for whoever holds them (the file already is, from this build).
        val ordered = strokes.mapValues { (_, v) -> v.sortedBy { it.seq } }
        JbContents(doc, tiles, ordered, thumbnail, media, slabs, looks, frozen, brushAssets)
    } catch (e: JbArchiveException) {
        throw e
    } catch (e: RuntimeException) {
        throw JbArchiveException("this archive cannot be read: ${e.javaClass.simpleName}: ${brief(e)}")
    }

    /**
     * JB-newerfile: whether [file] says it was saved by an app newer than this one. Only its document is looked at, so the
     * rest may hold anything this app does not know. False for a file that is not there or is no drawing. Never throws.
     *
     * The answer is read from the file itself: on older Androids ZipFile knows a file by its path and the second it was
     * written in, and may answer for the one that lay there before, while that is still open.
     */
    fun isNewer(file: File): Boolean = try {
        file.isFile && java.util.zip.ZipFile(file).use { it.getEntry(DOCUMENT_NAME) != null } && isNewer(FileInputStream(file))
    } catch (_: Exception) { false } catch (_: OutOfMemoryError) { false }

    /** The same of a drawing that can only be read from its start (the copy in the person's folder). Closes [input]. */
    fun isNewer(input: java.io.InputStream): Boolean = try {
        java.util.zip.ZipInputStream(input.buffered()).use { zip ->
            generateSequence { zip.nextEntry }.firstOrNull { it.name == DOCUMENT_NAME } != null && saysNewer(zip.readBytes())
        }
    } catch (_: Exception) { false } catch (_: OutOfMemoryError) { false }

    private fun saysNewer(document: ByteArray): Boolean =
        (DocJson.fileVersion(document.toString(Charsets.UTF_8)) ?: 0) > cc.joycreator.joybrush.core.doc.DOC_VERSION

    /** Reads a `.joybrush` off disk. The file is closed before this returns. */
    fun open(file: File, legacyBrushes: ((String) -> BrushPreset?)? = null): JbContents =
        open(file, legacyBrushes, null)

    fun open(file: File, legacyBrushes: ((String) -> BrushPreset?)?,
             pngVerifier: FrozenBrushAssets.PngVerifier?): JbContents {
        if (!file.isFile) throw JbArchiveException(ArchivePlain.lead(ArchivePlain.MISSING, "there is no file at ${file.path}"))
        // Wrapped for the same promise [read] makes: a caller that says "this file is damaged" in
        // one catch must not meet a FileNotFoundException from underneath it.
        return try {
            FileInputStream(file).use { read(it, legacyBrushes, pngVerifier) }
        } catch (e: JbArchiveException) {
            // PLAIN-ERRORS: the plain sentence in front, the archive's report behind it (ArchivePlain).
            throw ArchivePlain.opening(file, e)
        } catch (e: Exception) {
            throw ArchivePlain.opening(file, JbArchiveException("${file.name} cannot be opened: ${brief(e)}"))
        }
    }

    /**
     * Opens [file] like [open], holding its picture tiles and its realistic-paint state on disk instead of in memory
     * (ATLAS-SOLID, streaming saves item 2, "open as it is read"): a drawing was held whole in the heap between the read
     * and the upload, a quarter of a megabyte a picture tile and about 3 MB of paint stores on top where it is painted.
     * Looks, slabs and strokes are read whole as before. Everything is read and checked first exactly as
     * [open] does it, so a file [open] refuses is refused here with the same words and before anything is shown; only
     * then are the media tiles handed out, each read again from the file when asked for ([DeferredMedia]) and checked
     * against what the first reading saw. The file format is untouched.
     *
     * When the two readings cannot be matched up (a zip whose directory does not say what its entries hold), nothing is
     * refused for it: the drawing is opened whole, as [open] does.
     */
    fun openDeferringMedia(file: File, legacyBrushes: ((String) -> BrushPreset?)? = null): JbContents {
        if (!file.isFile) throw JbArchiveException(ArchivePlain.lead(ArchivePlain.MISSING, "there is no file at ${file.path}"))
        return try {
            // Opened before the checking pass, so the second reading is of the file that was checked even when the
            // path is given another file or deleted meanwhile (an open file stays readable).
            val zip = try { java.util.zip.ZipFile(file) } catch (e: Exception) { null } ?: return open(file, legacyBrushes)
            var handedOver = false
            try {
                val noted = LinkedHashMap<MediaTileKey, DeferredMedia.Entry>()
                val notedTiles = LinkedHashMap<Triple<String, String, String>, DeferredMedia.Entry>()
                val notedLooks = LinkedHashMap<Triple<String, String, String>, DeferredMedia.Entry>()
                val notedSlabs = LinkedHashMap<SlabKey, DeferredMedia.Entry>()
                val contents = FileInputStream(file).use { read(it, legacyBrushes, null, noted, notedTiles, notedLooks, notedSlabs) }
                val all = listOf(noted, notedTiles, notedLooks, notedSlabs)
                if (all.all { it.isEmpty() }) return contents
                if (!all.all { DeferredMedia.agrees(zip, it) }) return open(file, legacyBrushes)
                handedOver = true
                // One open file for both maps; it is closed when both have let go.
                val source = DeferredMedia.Source(file, zip)
                contents.copy(
                    tiles = if (notedTiles.isEmpty()) contents.tiles else DeferredMedia(source, notedTiles),
                    mediaTiles = if (noted.isEmpty()) contents.mediaTiles else DeferredMedia(source, noted),
                    looks = if (notedLooks.isEmpty()) contents.looks else DeferredMedia(source, notedLooks),
                    slabs = if (notedSlabs.isEmpty()) contents.slabs else DeferredMedia(source, notedSlabs))
            } finally {
                if (!handedOver) try { zip.close() } catch (_: Exception) {}
            }
        } catch (e: JbArchiveException) {
            throw ArchivePlain.opening(file, e)
        } catch (e: Exception) {
            throw ArchivePlain.opening(file, JbArchiveException("${file.name} cannot be opened: ${brief(e)}"))
        }
    }

    // ---------------------------------------------------------------- writing

    private fun writeMimetype(zos: ZipOutputStream) {
        val bytes = JB_MIMETYPE.toByteArray(Charsets.US_ASCII)
        val entry = ZipEntry(MIMETYPE_NAME)
        // A STORED entry needs its size and CRC stated up front: there is no deflate stream to
        // measure afterwards, and ZipOutputStream writes the central directory from these.
        entry.method = ZipEntry.STORED
        entry.size = bytes.size.toLong()
        entry.compressedSize = bytes.size.toLong()
        entry.crc = CRC32().apply { update(bytes) }.value
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    /** celId to the tile keys its [cc.joycreator.joybrush.core.doc.Cel] lists. */
    private fun declaredTiles(doc: JbDocument): Map<Pair<String, String>, List<String>> {
        val out = HashMap<Pair<String, String>, List<String>>()
        for (l in doc.layers) for (c in DocOps.storedCels(l)) out[Pair(l.id, c.id)] = c.tiles
        return out
    }

    private fun checkTile(key: Triple<String, String, String>, size: Int, declared: Map<Pair<String, String>, List<String>>) {
        val keys = declared[Pair(key.first, key.second)]
        if (keys == null) {
            throw JbArchiveException(
                "tile \"${key.third}\" is in layer \"${key.first}\" cel \"${key.second}\", and this document has no such cel"
            )
        }
        if (key.third !in keys) {
            throw JbArchiveException("tile \"${key.third}\" is in layer \"${key.first}\" cel \"${key.second}\", which does not list it")
        }
        if (!isTileKey(key.third)) {
            throw JbArchiveException("tile key \"${key.third}\" of cel \"${key.second}\" is not \"tx_ty\"")
        }
        if (size != TILE_BYTES) {
            throw JbArchiveException(
                "tile \"${key.third}\" of layer \"${key.first}\" cel \"${key.second}\" is $size bytes, a paint tile is $TILE_BYTES"
            )
        }
    }

    /** (layerId, celId) to the media tile keys its cel lists ([cc.joycreator.joybrush.core.doc.Cel.floatTiles]). */
    private fun declaredMediaTiles(doc: JbDocument): Map<Pair<String, String>, List<String>> {
        val out = HashMap<Pair<String, String>, List<String>>()
        for (l in doc.layers) for (c in l.cels) if (c.floatTiles.isNotEmpty()) out[Pair(l.id, c.id)] = c.floatTiles
        return out
    }

    /**
     * A media store tile is listed by its cel's floatTiles, names a store the engine has, and is the right size. Which
     * stores a listed tile has is the medium's business (they are made lazily): at least one is required, not all.
     */
    private fun checkMediaTile(key: MediaTileKey, size: Int, declared: Map<Pair<String, String>, List<String>>) {
        val keys = declared[Pair(key.layerId, key.celId)]
            ?: throw JbArchiveException("media tile \"${key.key}\" is in layer \"${key.layerId}\" cel \"${key.celId}\", which lists no media state")
        if (key.key !in keys) {
            throw JbArchiveException("media tile \"${key.key}\" (${key.store}) is in layer \"${key.layerId}\" cel \"${key.celId}\", which does not list it")
        }
        if (key.store !in MediaStores.PAYLOAD) throw JbArchiveException("media store \"${key.store}\" of tile \"${key.key}\" is not one of ${MediaStores.PAYLOAD.joinToString(", ")}")
        if (!isTileKey(key.key)) throw JbArchiveException("media tile key \"${key.key}\" of cel \"${key.celId}\" is not \"tx_ty\"")
        val want = MediaStores.tileBytes(TILE_SIZE, key.store)
        if (size != want) {
            throw JbArchiveException("media tile \"${key.key}\" (${key.store}) of layer \"${key.layerId}\" is $size bytes, a ${key.store} tile is $want")
        }
    }

    /** (layerId, celId) to the (tile key, seq) of every slab ABOVE a tile's bottom one that the cel lists (v10). */
    private fun declaredSlabs(doc: JbDocument): Map<Pair<String, String>, List<Pair<String, Long>>> {
        val out = LinkedHashMap<Pair<String, String>, List<Pair<String, Long>>>()
        for (l in doc.layers) for (c in l.cels) {
            val upper = CelLayout.stacks(c).flatMap { (key, stack) -> stack.drop(1).map { key to it.seq } }
            if (upper.isNotEmpty()) out[Pair(l.id, c.id)] = upper
        }
        return out
    }

    /** (layerId, celId) to the tile keys whose look the cel lists (v10). */
    private fun declaredLooks(doc: JbDocument): Map<Pair<String, String>, List<String>> {
        val out = LinkedHashMap<Pair<String, String>, List<String>>()
        for (l in doc.layers) for (c in l.cels) if (c.looks.isNotEmpty()) out[Pair(l.id, c.id)] = c.looks
        return out
    }

    private fun checkSlab(key: SlabKey, size: Int, declared: Map<Pair<String, String>, List<Pair<String, Long>>>) {
        val listed = declared[Pair(key.layerId, key.celId)]
        if (listed == null || (key.key to key.seq) !in listed) {
            throw JbArchiveException(
                "slab at seq ${key.seq} on tile \"${key.key}\" is in layer \"${key.layerId}\" cel \"${key.celId}\", which does not list it"
            )
        }
        if (!isTileKey(key.key)) throw JbArchiveException("slab key \"${key.key}\" of cel \"${key.celId}\" is not \"tx_ty\"")
        if (size != TILE_BYTES) {
            throw JbArchiveException("slab at seq ${key.seq} on tile \"${key.key}\" of layer \"${key.layerId}\" is $size bytes, a slab is $TILE_BYTES")
        }
    }

    private fun checkLook(key: Triple<String, String, String>, size: Int, declared: Map<Pair<String, String>, List<String>>) {
        val keys = declared[Pair(key.first, key.second)]
        if (keys == null || key.third !in keys) {
            throw JbArchiveException("look for tile \"${key.third}\" is in layer \"${key.first}\" cel \"${key.second}\", which does not list it")
        }
        if (!isTileKey(key.third)) throw JbArchiveException("look key \"${key.third}\" of cel \"${key.second}\" is not \"tx_ty\"")
        if (size != TILE_BYTES) {
            throw JbArchiveException("look for tile \"${key.third}\" of layer \"${key.first}\" cel \"${key.second}\" is $size bytes, a look is $TILE_BYTES")
        }
    }

    /**
     * The rules that need the line records (v10). [exactLooks], when given, resolves a frozen brush so the look check can
     * replay and ask which tiles lines really cross; null = the cheap checks only (what opening does).
     */
    private fun lineProblems(
        doc: JbDocument,
        strokes: Map<Pair<String, String>, List<StrokeRecord>>,
        frozenIds: Set<String>,
        exactLooks: ((String) -> BrushPreset?)?,
    ): List<String> {
        val out = ArrayList<String>()
        for (l in doc.layers) for (c in DocOps.storedCels(l)) {
            val records = strokes[Pair(l.id, c.id)] ?: emptyList()
            if (records.isEmpty() && c.looks.isEmpty()) continue
            out += LineRules.problems(l.id, c, records, frozenIds)
            out += LineRules.sourceProblems(doc.version, l, c, records)
            if (exactLooks != null) out += LineRules.lookProblems(l.id, c, records, exactLooks)
        }
        return out
    }

    private fun slabPath(key: SlabKey): String =
        safeName("$LAYERS_DIR/${key.layerId}/${key.celId}/${key.key}.s${key.seq}$TILE_EXT")

    private fun lookPath(key: Triple<String, String, String>): String =
        safeName("$LAYERS_DIR/${key.first}/${key.second}/${key.third}$LOOK_SUFFIX")

    /** `brushes/<n>-<name>.json`: a brush id is free text (an import's can hold anything), so the file name is a hint only. */
    private fun brushPath(index: Int, id: String): String {
        val hint = id.map { if (it.isLetterOrDigit() && it.code < 128 || it == '.' || it == '-' || it == '_') it else '_' }
            .joinToString("").trim('.').take(40).ifEmpty { "brush" }
        return safeName("$BRUSHES_DIR/${(index + 1).toString().padStart(3, '0')}-$hint$BRUSH_EXT")
    }

    private fun mediaPath(key: MediaTileKey): String =
        if (key.store == MediaStores.GROUND) safeName("$LAYERS_DIR/${key.layerId}/${key.celId}/${key.key}$GROUND_SUFFIX")
        else safeName("$LAYERS_DIR/${key.layerId}/${key.celId}/${key.key}.${key.store}${MediaStores.EXT}")

    private fun tilePath(key: Triple<String, String, String>): String =
        safeName("$LAYERS_DIR/${key.first}/${key.second}/${key.third}$TILE_EXT")

    private fun strokesPath(cel: Pair<String, String>): String =
        safeName("$LAYERS_DIR/${cel.first}/${cel.second}/$STROKES_NAME")

    /** `"3_-2"` is a tile key, `"3"` and `"3_4_5"` are not. Signed, because the canvas is unbounded. */
    private fun isTileKey(key: String): Boolean {
        val xy = key.split('_', limit = 2)
        return xy.size == 2 && xy[0].toIntOrNull() != null && xy[1].toIntOrNull() != null
    }

    private fun safeName(name: String): String {
        val why = unsafeReason(name)
        if (why != null) throw JbArchiveException("entry name \"$name\" is refused: $why")
        return name
    }

    // ---------------------------------------------------------------- reading

    /**
     * Why this entry name must not be written anywhere, or null if it is ordinary.
     *
     * The order is cheapest test first, but the point is that ALL of these are refused, on the way
     * in and on the way out. A name that climbs out of the folder on Linux climbs out of it on
     * Windows too, one `..` at a time.
     */
    private fun unsafeReason(name: String): String? {
        if (name.isEmpty()) return "it has no name"
        if (name.length > MAX_NAME_CHARS) return "its name is ${name.length} characters long"
        for (ch in name) {
            if (ch.code < 0x20 || ch.code == 0x7F) return "its name contains a control character"
        }
        if (name.contains('\\')) return "its name contains a backslash, which is a path separator on Windows"
        if (name.startsWith("/")) return "its name is an absolute path"
        if (name.contains(":")) return "its name contains a colon, which is a drive letter or an NTFS stream"
        // One trailing slash is a directory marker, which is harmless and does appear in real zips.
        val path = if (name.endsWith("/")) name.dropLast(1) else name
        if (path.isEmpty()) return "its name is nothing but a separator"
        for (segment in path.split('/')) {
            if (segment.isEmpty()) return "its name has an empty path segment"
            if (segment == "." || segment == "..") return "its name has a \"$segment\" segment, which climbs out of the folder"
            // Windows throws trailing dots and spaces off a path component before it looks at it, so
            // a segment written ".. " or ".." is the parent folder again by the time it is opened.
            // This is the one zip-slip trick that gets past a check for `..` written plainly.
            val trimmed = segment.trimEnd(' ', '.').toString()
            if (trimmed != segment && (trimmed.isEmpty() || trimmed == "." || trimmed == "..")) {
                return "its name has a \"$segment\" segment, which Windows would read as \"$trimmed\""
            }
        }
        return null
    }

    /**
     * Reads one entry into memory, bounded by [limit] and by nothing whatever the archive claims.
     *
     * The buffer grows as it reads and is thrown away the moment the total passes [limit], so the
     * largest array this can allocate is `limit + CHUNK` — a number chosen here. A declared size
     * larger than [limit] is refused before a byte is read.
     *
     * A declared size that DISAGREES with what arrived is refused as well, but only when the size is
     * one the JDK believes: the test is `declared > 0`, never `declared >= 0`. A zip that ends its
     * entries with a data descriptor leaves zeros in the local header, and ZipInputStream does not
     * reliably fill them back in from the descriptor — so a zero there means "I did not write the
     * size here", not "this entry is empty". Comparing against it would refuse every deflated entry
     * in every archive, including the ones [write] produces. `-1` is the other "unknown", and `> 0`
     * rules that out too.
     */
    private fun readBounded(source: InputStream, entry: ZipEntry, limit: Int, budget: ByteBudget): ByteArray {
        val declared = entry.size
        if (declared >= 0 && declared > limit) {
            throw JbArchiveException("entry \"${entry.name}\" says it is $declared bytes, and only $limit are allowed")
        }
        val out = ByteArrayOutputStream(if (limit <= CHUNK) limit else CHUNK)
        val chunk = ByteArray(CHUNK)
        var total = 0L
        while (true) {
            val n = source.read(chunk)
            if (n < 0) break
            total += n
            if (total > limit) {
                throw JbArchiveException("entry \"${entry.name}\" is longer than the $limit bytes allowed for it")
            }
            budget.spend(n)
            out.write(chunk, 0, n)
        }
        // `declared > 0`, not `>= 0`. See [readBounded]: a zero in the local header is the zip
        // saying it wrote the real numbers somewhere else, not saying the entry is empty.
        if (declared > 0 && declared != total) {
            throw JbArchiveException("entry \"${entry.name}\" says it is $declared bytes but it holds $total")
        }
        return out.toByteArray()
    }

    /** Reads an unknown entry past without keeping it, still bounded. */
    private fun drainBounded(source: InputStream, entry: ZipEntry, limit: Int, budget: ByteBudget) {
        val declared = entry.size
        val chunk = ByteArray(CHUNK)
        var total = 0L
        while (true) {
            val n = source.read(chunk)
            if (n < 0) break
            total += n
            if (total > limit) {
                throw JbArchiveException("entry \"${entry.name}\" is longer than the $limit bytes allowed for an ignored entry")
            }
            budget.spend(n)
        }
        // `declared > 0`, not `>= 0`. See [readBounded].
        if (declared > 0 && declared != total) {
            throw JbArchiveException("entry \"${entry.name}\" says it is $declared bytes but it holds $total")
        }
    }

    /**
     * `decodeAll` reads a count and a length out of the bytes themselves and throws from several
     * places for several kinds of damage, so catching here is real rather than decorative.
     */
    private fun decodeStrokes(bytes: ByteArray, name: String): List<StrokeRecord> = try {
        StrokeCodec.decodeAll(bytes)
    } catch (e: Exception) {
        throw JbArchiveException("\"$name\" cannot be read as strokes: ${brief(e)}")
    }

    /** Stops a whole archive costing more memory than it is allowed to, however it is arranged. */
    private class ByteBudget(private val total: Long) {
        private var used = 0L

        fun spend(n: Int) {
            used += n
            if (used > total) throw JbArchiveException("this archive expands to more than $total bytes")
        }
    }

    /** A one-line reason, for an exception that has just crossed into this file's own error type. */
    private fun brief(e: Throwable): String {
        val message = e.message ?: e.javaClass.simpleName
        return if (message.length > 200) message.take(200) + "..." else message
    }
}
