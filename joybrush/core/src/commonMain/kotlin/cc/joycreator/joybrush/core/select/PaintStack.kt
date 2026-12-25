package cc.joycreator.joybrush.core.select

/** DAY-8: the paint of several layers as one picture (Copy with every layer selected). */
object PaintStack {
    /** [layers] bottom to top, premultiplied RGBA tiles: each laid over the ones below. The given tiles are not changed. */
    fun over(layers: List<Map<Long, ByteArray>>): Map<Long, ByteArray> {
        val out = LinkedHashMap<Long, ByteArray>()
        for (layer in layers) for ((key, t) in layer) {
            val under = out[key]
            if (under == null) { out[key] = t.copyOf(); continue }
            var i = 0
            while (i < t.size) {
                val through = 255 - (t[i + 3].toInt() and 255)
                if (through < 255) for (c in i until i + 4) {
                    val v = (t[c].toInt() and 255) + ((under[c].toInt() and 255) * through + 127) / 255
                    under[c] = minOf(v, 255).toByte()
                }
                i += 4
            }
        }
        return out
    }
}
