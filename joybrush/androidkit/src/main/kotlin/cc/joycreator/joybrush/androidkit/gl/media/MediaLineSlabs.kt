package cc.joycreator.joybrush.androidkit.gl.media

/**
 * K26, pencil and oil among editable lines: which tiles of a finished stroke keep its paint as a pixel slab, and whether
 * that slab is new or the one the tile's paint already has.
 *
 * A tile no item crosses needs nothing: its pixels are the plane's own, and a line drawn over them later takes them as
 * its base. A crossed tile has to stay `base + items` ([cc.joycreator.joybrush.androidkit.gl.lines.NativeLines]), so the
 * stroke's paint alone goes in as a slab on top:
 * - its paint was born in this stroke (the ground was written now, so the ground IS what the items composed to): a NEW
 *   slab, never merged into a pixel slab under it, so a later stroke can carry the same paint on;
 * - its paint was already there: nothing has changed the tile since that paint's last stroke (any item or pixel change
 *   gives the tile a new texture, and the media payload is dropped as stale before the next touch, requirement 5), so
 *   that paint's slab is the tile's top item and it is replaced. If the top item is not a plain slab, a new one is made.
 *
 * Pure: the engine ([cc.joycreator.joybrush.androidkit.gl.GlPaintEngine.endMediaStroke]) asks NativeLines and renders.
 */
object MediaLineSlabs {
    /**
     * For each of [lookKeys] an item crosses ([crossed]): the seq of the slab to replace, or null for a new slab. [paintBornNow]
     * holds the keys whose paint (its ground) started in this stroke; [topPlainSlab] gives a key's top item's seq when that
     * item is a plain ("normal") slab, else null.
     */
    fun plan(lookKeys: Collection<Long>, paintBornNow: Set<Long>, crossed: (Long) -> Boolean, topPlainSlab: (Long) -> Long?): Map<Long, Long?> {
        val out = LinkedHashMap<Long, Long?>()
        for (key in lookKeys) {
            if (!crossed(key)) continue
            out[key] = if (key in paintBornNow) null else topPlainSlab(key)
        }
        return out
    }
}
