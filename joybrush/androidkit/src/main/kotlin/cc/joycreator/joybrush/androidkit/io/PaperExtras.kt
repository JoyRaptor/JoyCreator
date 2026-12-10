package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.paper.PaperCatalogue
import cc.joycreator.joybrush.core.paper.PaperFiles
import cc.joycreator.joybrush.core.paper.SurfaceEntry

/**
 * P036 / PACK-b: papers from outside the app (the person's `Supplies/Papers/` and installed Joy packs), added after
 * the shipped ones. The screen side reads the files ([PaperFiles.adopt]) and hands them in with [set]; the paper
 * list ([PaperResources.catalogue]) and the picture loader ([GrainTextures]) then see them like shipped papers.
 * Nothing shipped changes, and with nothing set every answer here is the shipped one. Any thread: one immutable
 * snapshot, swapped whole.
 */
object PaperExtras {
    private class Snapshot(
        val added: List<PaperFiles.Added>,
        val read: (String) -> ByteArray?,
        val surfacesByFile: Map<String, SurfaceEntry>,
        val files: Set<String>,
    )

    @Volatile private var now = Snapshot(emptyList(), { null }, emptyMap(), emptySet())
    /** (shipped, snapshot, merged), swapped whole so a reader never pairs one with another's result. */
    @Volatile private var cache: Triple<PaperCatalogue, Any, PaperCatalogue>? = null

    /** Replaces the added papers. [read] gives a picture's bytes by its catalogue name (folder reads may block). */
    fun set(added: List<PaperFiles.Added>, read: (String) -> ByteArray?) {
        val surfaces = added.mapNotNull { it.surface }
        now = Snapshot(added, read,
            surfaces.associateBy { it.file },
            added.flatMap { it.pictures.keys }.toSet())
    }

    /** The shipped catalogue with the added papers after it; the same object until either changes. */
    fun merge(base: PaperCatalogue): PaperCatalogue {
        val s = now
        val c = cache
        if (c != null && c.first === base && c.second === s) return c.third
        return PaperFiles.merged(base, s.added).also { cache = Triple(base, s, it) }
    }

    /** True for a picture name an added paper uses. */
    fun isPicture(name: String): Boolean = name in now.files

    /** The added surface whose picture this is, or null (packing a height-only picture needs it, like a shipped one). */
    fun surfaceFor(name: String): SurfaceEntry? = now.surfacesByFile[name]

    /** An added paper's picture bytes, or null (not one of ours, or it cannot be read). */
    fun read(name: String): ByteArray? = if (isPicture(name)) try { now.read(name) } catch (_: Exception) { null } else null
}
