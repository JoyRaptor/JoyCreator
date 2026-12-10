package cc.joycreator.joybrush.android.chrome

import cc.joycreator.joybrush.androidkit.preview.BrushPreviewStyle
import cc.joycreator.joybrush.core.brush.BrushJson
import cc.joycreator.joybrush.core.brush.BrushPreset
import java.security.MessageDigest

/**
 * What names a stored brush preview: the brush, in the version the person has it (any tuning is part of the brush), the
 * size of the picture, and the look it was drawn in. A preview is made once per brush version, not once per drawer open,
 * so two previews with the same name are the same picture. Pure.
 *
 * File name: `<sanitized id>_<8 hex of a hash of the full id>_<16 hex of a hash of the brush file text, the style and
 * [RENDERER_VERSION]>_<w>x<h>.png`.
 */
object BrushPreviewKey {

    /** Bump when the renderer's pictures change (a new reference paper, a new canned stroke): every stored preview is then stale. */
    // 3 (2026-11-14): previews drawn while the media engine's empty texture held junk (lilac pencils and oils) are replaced.
    // 4 (2026-12-09): the Scraper's row was empty (it scraped clean paper); it now scrapes through a laid band.
    const val RENDERER_VERSION = 4

    /** The test stroke every preview draws: a new stroke makes every stored preview stale too (core TestStroke.VERSION). */
    private val STROKE = "stroke${cc.joycreator.joybrush.core.brush.TestStroke.VERSION}"

    private const val ID_MAX = 48
    private val HASH = Regex("[0-9a-f]{16}")

    class Key(val idPart: String, val hash: String, val width: Int, val height: Int) {
        /** The name in memory and on disk (without the extension). */
        val stem: String get() = "${idPart}_${hash}_${width}x$height"
        val fileName: String get() = "$stem.png"
        override fun equals(other: Any?) = other is Key && other.stem == stem
        override fun hashCode() = stem.hashCode()
        override fun toString() = stem
    }

    fun of(preset: BrushPreset, width: Int, height: Int, style: BrushPreviewStyle): Key {
        val text = try { BrushJson.encode(preset) } catch (e: Exception) { preset.toString() }
        return Key(idPart(preset.id), hash("v$RENDERER_VERSION|$STROKE|${style.key}|$text|none|legacy|canned"), width, height)
    }

    /** Key retains digests and scalar text only, never a PNG owner or request. */
    fun of(request: cc.joycreator.joybrush.androidkit.preview.BrushPreviewRequest): Key {
        val text = BrushJson.encode(request.preset)
        val payload = "v$RENDERER_VERSION|$STROKE|${request.style.key}|$text|${request.resourceFingerprint}|${request.actualStabilizerKey}|${request.penOverride?.key ?: "canned"}${partKey(request)}"
        return Key(idPart(request.preset.id), hash(payload), request.width, request.height)
    }

    /** Only a picture that is not the whole stroke over its colour lines names its part, so the usual one keeps the legacy key. */
    private fun partKey(request: cc.joycreator.joybrush.androidkit.preview.BrushPreviewRequest): String =
        if (request.part == cc.joycreator.joybrush.core.brush.TestStroke.Part.WHOLE && request.stripes) "" else "|${request.part}|${request.stripes}" + (request.dabScalePx?.let { "|dab${it.toRawBits()}" } ?: "")

    /**
     * The brush's part of the file name: the readable [sanitize]d id, then 8 hex digits of the hash of the FULL id. The
     * readable part alone can collide (two ids sharing their first 48 characters, or `media:dry` and `media_dry`), and
     * [PreviewDiskTrim] takes equal parts to be versions of one brush, so the hash keeps each brush's pictures apart.
     */
    fun idPart(id: String): String = "${sanitize(id)}_${hash(id).take(8)}"

    /** [id] as a safe file-name part: letters, digits, dot and hyphen kept, every other run of characters one underscore. */
    fun sanitize(id: String): String {
        val cleaned = id.replace(Regex("[^A-Za-z0-9.\\-]+"), "_").trim('_').take(ID_MAX).trim('_')
        return cleaned.ifEmpty { "brush" }
    }

    /** The first 16 hex digits of the SHA-256 of [text]. */
    fun hash(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { String.format("%02x", it.toInt() and 0xFF) }
    }

    /** The parts of a stored preview's file name, or null if [fileName] is not one of ours. */
    fun parse(fileName: String): Key? {
        if (!fileName.endsWith(".png")) return null
        val stem = fileName.removeSuffix(".png")
        val size = stem.substringAfterLast('_', "")
        val rest = stem.substringBeforeLast('_', "")
        val w = size.substringBefore('x', "").toIntOrNull() ?: return null
        val h = size.substringAfter('x', "").toIntOrNull() ?: return null
        val hash = rest.substringAfterLast('_', "")
        val id = rest.substringBeforeLast('_', "")
        if (!HASH.matches(hash) || id.isEmpty()) return null
        return Key(id, hash, w, h)
    }
}
