package cc.joycreator.joybrush.core.brush.imports

import cc.joycreator.joybrush.core.brush.BrushException

/**
 * BRA-1: Photoshop's oldest brush files (versions 1 and 2, up to Photoshop 6), which plenty of free sets still are.
 * There is no descriptor in them: a count, then one record per brush, either five numbers or a picture. Each becomes the
 * descriptor today's files would hold, so [AbrImport] has one path. The layout is R4 §B.1's (GIMP and ag-psd agree).
 */
internal object AbrOldFile {
    private const val COMPUTED = 1
    private const val SAMPLED = 2

    fun read(cur: AbrCursor, version: Int, bytes: ByteArray): AbrFile {
        val count = cur.u16()
        if (count > AbrImport.MAX_BRUSHES) throw AbrCap("a .abr carries at most ${AbrImport.MAX_BRUSHES} brushes, this one claims $count")
        val tips = ArrayList<AbrTip>()
        val brushes = ArrayList<AbrBrush>()
        for (i in 0 until count) {
            if (cur.remaining() < 6) {
                repeat(count - i) { brushes += AbrBrush.Unreadable("the file ends before it") }
                break
            }
            val type = cur.u16()
            val size = cur.u32()
            if (size > cur.remaining().toLong()) {
                repeat(count - i) { brushes += AbrBrush.Unreadable("the file ends inside it") }
                break
            }
            val end = cur.at + size.toInt()
            val record = cur.region(end)
            brushes += try {
                when (type) {
                    COMPUTED -> computed(record)
                    SAMPLED -> sampled(record, version, "old$i", tips)
                    else -> AbrBrush.Unreadable("its kind ($type) is not one this build reads")
                }
            } catch (e: BrushException) {
                AbrBrush.Unreadable(e.message ?: "it cannot be read")
            }
            cur.seek(end)
        }
        return AbrFile(version, 0, brushes, tips, bytes)
    }

    private fun computed(r: AbrCursor): AbrBrush {
        r.skip(4)
        val spacing = r.u16()
        val diameter = r.u16()
        val roundness = r.u16()
        val angle = r.i16()
        val hardness = r.u16()
        return brush("", "computedBrush", spacing, listOf("Dmtr" to diameter, "Rndn" to roundness, "Angl" to angle, "Hrdn" to hardness)
            .map { (k, v) -> AbrItem(k, AbrValue.Num(v.toDouble())) })
    }

    private fun sampled(r: AbrCursor, version: Int, id: String, tips: MutableList<AbrTip>): AbrBrush {
        r.skip(4)
        val spacing = r.u16()
        val name = if (version == 2) AbrReader.readUnicode(r) else ""
        r.skip(1L + 8L) // smoothed edges, then the bounds as shorts; the full-width ones follow
        val top = r.i32().toLong()
        val left = r.i32().toLong()
        val bottom = r.i32().toLong()
        val right = r.i32().toLong()
        val depth = r.i16()
        val compression = r.u8()
        tips += AbrReader.tipOf(r, id, top, left, bottom, right, depth, compression, r.at)
        return brush(name, "sampledBrush", spacing, listOf(AbrItem("sampledData", AbrValue.Text(id))))
    }

    private fun brush(name: String, kind: String, spacing: Int, tip: List<AbrItem>): AbrBrush {
        val own = if (spacing in 1..999) tip + AbrItem("Spcn", AbrValue.Num(spacing.toDouble())) else tip
        return AbrBrush.Read(AbrDescriptor("", "brushPreset", listOf(
            AbrItem("Nm  ", AbrValue.Text(name)), AbrItem("Brsh", AbrValue.Desc(AbrDescriptor("", kind, own))))))
    }
}
