package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.hasPixels
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.layers.LayerStack

/**
 * Combines the single-canvas renderer's live pixels with the document it is displaying.
 *
 * The renderer owns stack order, names, visibility, opacity, blend, clipping, locks, a text layer's words and pixels. It does
 * not own board geometry, document identity or cel identities. Keep those from the
 * opened document, and move payload keys together with their cel IDs. This deliberately does not
 * enable animation or other board types: those require a renderer that can retain every cel.
 */
object CanvasSnapshot {
    /**
     * Editable lines v1 + v1.2 (NATIVE_LINES_V1, H13): ordinary line records, their looks, frozen brush copies and the
     * pixel slabs the engine composes are kept; other slab stacks and captured-source lines (the exact-provenance format)
     * are refused before anything is replaced.
     */
    internal fun requireSupportedPayload(contents: JbContents) {
        LineOpenPlan.refusal(contents)?.let { throw JbArchiveException(it.replaceFirstChar { c -> c.uppercaseChar() } + "; your saved drawing was kept") }
        if (contents.strokes.values.any { lines -> lines.any { it.capturedPhysicalSource != null } })
            throw JbArchiveException("This drawing has exact-copy lines that this screen cannot show yet; your saved drawing was kept")
    }

    /** After GPU upload, keep identities/settings only. A second pixel copy can exhaust the heap.
     * This is a merge template, not an archive: live readback supplies every tile when saving.
     */
    fun metadataOf(contents: JbContents): JbContents {
        requireSupportedPayload(contents)
        val errors=DocOps.validate(contents.doc)
        require(errors.isEmpty()){errors.joinToString("; ")}
        require(contents.doc.layers.all{it.kind.hasPixels && it.animatedIn==null}) {
            "The raster renderer cannot retain vector payloads"
        }
        return contents.copy(tiles = emptyMap(), strokes = emptyMap(), mediaTiles = emptyMap(), looks = emptyMap(), brushes = emptyMap(),
            slabs = emptyMap())
    }

    /** [doc] with every layer as the live [stack] has it: all a layer's settings, its lock and its words; the cels stay [doc]'s. */
    fun withStack(doc: JbDocument, stack: LayerStack, paper: Paper): JbDocument {
        val old = doc.layers.associateBy { it.id }
        val next = stack.layers.map { state ->
            val base = old[state.id] ?: error("Layer metadata is missing for ${state.id}")
            base.copy(name = state.name, opacity = state.opacity, visible = state.visible, blend = state.blend,
                clip = state.clip, locked = state.locked, text = state.text,
                mask = if (state.hasMask) base.mask ?: error("Mask metadata is missing") else null, maskHides = state.hasMask && state.maskHides)
        }
        return doc.copy(version = DocOps.versionForWords(doc.version, next), layers = next, activeLayerId = stack.activeId, paper = paper)
    }

    /** [livePaper] carries current paper settings; omitted for older colour-only snapshot callers. */
    fun merge(retained: JbContents?, fresh: JbContents, livePaper: Paper? = null): JbContents {
        retained?.let { requireSupportedPayload(it) }
        requireSupportedPayload(fresh)
        if (retained == null) return if (livePaper == null) fresh else fresh.copy(doc = fresh.doc.copy(paper = livePaper))
        requireCanvas(retained)
        requireCanvas(fresh)
        val oldLayers = retained.doc.layers.associateBy { it.id }
        val celIds = HashMap<Pair<String, String>, String>()
        val layers = fresh.doc.layers.map { live ->
            val old = oldLayers[live.id]
            val liveCel = live.cels.single()
            val cel = liveCel.copy(id = old?.cels?.single()?.id ?: liveCel.id)
            celIds[live.id to liveCel.id] = cel.id
            val mask = live.mask?.let { liveMask ->
                // Adding a mask must not reuse a pre-existing paint cel's arbitrary ID.
                var id = old?.mask?.id ?: liveMask.id
                if (id == cel.id) id += "-mask"
                celIds[live.id to liveMask.id] = id
                liveMask.copy(id = id)
            }
            if (old == null) live.copy(cels = listOf(cel), mask = mask)
            else old.copy(
                name = live.name,
                visible = live.visible,
                opacity = live.opacity,
                blend = live.blend,
                clip = live.clip,
                locked = live.locked,
                text = live.text,
                cels = listOf(cel),
                mask = mask,
                maskHides = live.maskHides,
            )
        }
        val tiles = LinkedHashMap<Triple<String, String, String>, ByteArray>()
        for ((key, bytes) in fresh.tiles) {
            val cel = celIds[key.first to key.second]
                ?: throw JbArchiveException("a snapshot tile belongs to an unknown layer or cel")
            tiles[Triple(key.first, cel, key.third)] = bytes
        }
        // A media layer's state moves with its cel id, like its look tiles.
        val media = LinkedHashMap<MediaTileKey, ByteArray>()
        for ((key, bytes) in fresh.mediaTiles) {
            val cel = celIds[key.layerId to key.celId]
                ?: throw JbArchiveException("a snapshot media tile belongs to an unknown layer or cel")
            media[key.copy(celId = cel)] = bytes
        }
        val doc = retained.doc.copy(
            format = fresh.doc.format,
            version = fresh.doc.version,
            name = fresh.doc.name,
            paper = livePaper ?: retained.doc.paper.copy(color = fresh.doc.paper.color),
            layers = layers,
            activeLayerId = fresh.doc.activeLayerId,
        )
        val problems = DocOps.validate(doc)
        if (problems.isNotEmpty()) {
            throw JbArchiveException("this snapshot cannot be saved: " + problems.joinToString("; "))
        }
        return JbContents(doc, tiles, fresh.strokes, retained.thumbnailPng, media)
    }

    private fun requireCanvas(contents: JbContents) {
        val doc = contents.doc
        val problems = DocOps.validate(doc)
        if (problems.isNotEmpty()) {
            throw JbArchiveException("this snapshot cannot be saved: " + problems.joinToString("; "))
        }
        if (doc.boards.size != 1 || doc.boards.single().kind != BoardKind.CANVAS ||
            doc.layers.isEmpty() || contents.strokes.isNotEmpty() ||
            doc.layers.any { !it.kind.hasPixels || it.animatedIn != null || it.cels.size != 1 }
        ) {
            throw JbArchiveException("this snapshot requires one canvas board with static paint layers")
        }
    }
}
