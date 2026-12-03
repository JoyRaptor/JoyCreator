package cc.joycreator.joybrush.core.export

/**
 * Opens an animated GIF as an ORDINARY sprite sheet (owner 12-02): one picture of all the frames in a
 * grid plus the `.sprite.json` the app already reads, with each frame's GIF delay kept as the sheet's
 * own frame hold ("weights"). From then on it is a sprite like any other: same drawer, loop, ping-pong,
 * frame rate and carets. There is no GIF-only player.
 *
 * Pure Kotlin, no platform classes: the phone, the PC lab and the tests all use this one decoder.
 */
object GifImport {
    /** Most frames one GIF may bring in. Past this the user gets [Outcome.TooBig], never a crash. */
    const val MAX_FRAMES = 200
    private const val MAX_PIXELS = 64L * 1024 * 1024

    class Frame(val rgba: ByteArray, val delayMs: Int)

    /** Every frame already composited to the full picture size (straight RGBA). */
    class Decoded(val width: Int, val height: Int, val frames: List<Frame>, val loops: Boolean)

    sealed class Outcome {
        class Ready(val sheet: PackedSheet, val frameCount: Int, val loops: Boolean) : Outcome()
        class TooBig(val message: String) : Outcome()
        class Unreadable(val message: String) : Outcome()
    }

    /** Thrown inside only; callers see [Outcome]. */
    class GifFormatException(message: String) : Exception(message)

    fun toSpriteSheet(bytes: ByteArray, name: String, id: String = "gif-" + name.lowercase().filter { it.isLetterOrDigit() }): Outcome {
        val d = try {
            decode(bytes, MAX_FRAMES)
        } catch (e: TooManyFrames) {
            return Outcome.TooBig(
                "This GIF has more than $MAX_FRAMES frames, which is more than JoyBrush can open at once. " +
                    "Try a shorter GIF.",
            )
        } catch (e: GifFormatException) {
            return Outcome.Unreadable("This file doesn't look like a GIF picture JoyBrush can open.")
        } catch (e: RuntimeException) {
            return Outcome.Unreadable("This GIF could not be read. It may be damaged.")
        }
        if (d.frames.isEmpty()) return Outcome.Unreadable("This GIF has no pictures in it.")

        // Frame hold: one tick is the greatest common step of all delays, so 100/300 ms is 10 fps, 1:3.
        val cs = d.frames.map { (it.delayMs / 10).coerceAtLeast(1) }
        var g = 0
        for (c in cs) g = gcd(g, c)
        // Keep fps a sane number and each weight inside the app's 1..9999.
        while (cs.any { it / g > 9999 }) g += 1
        val fps = 100f / g
        val weights = cs.map { it / g }
        val cols = kotlin.math.ceil(kotlin.math.sqrt(d.frames.size.toDouble())).toInt().coerceAtLeast(1)
        val clip = Clip(
            name = name,
            frames = d.frames.indices.toList(),
            type = if (d.loops) "loop" else "once",
            weights = if (weights.all { it == 1 }) emptyList() else weights,
        )
        val sheet = SpritePacker.pack(
            cells = d.frames.map { it.rgba }, cellW = d.width, cellH = d.height, cols = cols,
            id = id, name = name, sheetFileName = "$name.png", fps = fps, clips = listOf(clip),
        )
        return Outcome.Ready(sheet, d.frames.size, d.loops)
    }

    private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

    private class TooManyFrames : Exception()

    fun decode(bytes: ByteArray, maxFrames: Int = Int.MAX_VALUE): Decoded {
        val r = Reader(bytes)
        val head = r.string(6)
        if (head != "GIF87a" && head != "GIF89a") throw GifFormatException("not a GIF")
        val w = r.u16(); val h = r.u16()
        if (w <= 0 || h <= 0) throw GifFormatException("empty picture")
        val packed = r.u8(); r.u8(); r.u8()
        var globalPalette: IntArray? = null
        if (packed and 0x80 != 0) globalPalette = r.palette(2 shl (packed and 7))

        val canvas = IntArray(w * h) // 0 = transparent, else ARGB
        val frames = ArrayList<Frame>()
        var loops = false // no loop block in a GIF means play once
        var delayMs = 100
        var transparent = -1
        var disposal = 0

        while (true) {
            when (val block = r.u8()) {
                0x3B -> break
                0x21 -> {
                    val label = r.u8()
                    if (label == 0xF9) {
                        r.u8()
                        val f = r.u8()
                        disposal = (f shr 2) and 7
                        val cs = r.u16()
                        delayMs = (if (cs < 2) 10 else cs) * 10 // browsers read 0/1 as 10 cs
                        val t = r.u8()
                        transparent = if (f and 1 != 0) t else -1
                        r.u8()
                    } else if (label == 0xFF) {
                        val data = r.subBlocks()
                        if (data.size >= 14 && CharArray(11) { (data[it].toInt() and 0xFF).toChar() }.concatToString() == "NETSCAPE2.0" && data[11].toInt() == 1) {
                            val n = (data[12].toInt() and 0xFF) or ((data[13].toInt() and 0xFF) shl 8)
                            loops = n == 0 // an explicit count means "play that many times": a one-shot here
                        }
                    } else r.subBlocks()
                }
                0x2C -> {
                    val x0 = r.u16(); val y0 = r.u16(); val fw = r.u16(); val fh = r.u16()
                    val lp = r.u8()
                    val palette = if (lp and 0x80 != 0) r.palette(2 shl (lp and 7)) else globalPalette
                        ?: throw GifFormatException("no colour table")
                    val interlaced = lp and 0x40 != 0
                    val minCode = r.u8()
                    val data = r.subBlocks()
                    if (frames.size >= maxFrames) throw TooManyFrames()
                    if (w.toLong() * h * (frames.size + 1) > MAX_PIXELS) throw TooManyFrames()
                    val idx = lzw(data, minCode, fw * fh)
                    val before = if (disposal == 3) canvas.copyOf() else null
                    val rows = rowOrder(fh, interlaced)
                    for (i in 0 until fw * fh) {
                        val c = idx[i]
                        if (c == transparent || c >= palette.size) continue
                        val x = x0 + i % fw
                        val y = y0 + rows[i / fw]
                        if (x < w && y < h) canvas[y * w + x] = palette[c] or (0xFF shl 24)
                    }
                    val out = ByteArray(w * h * 4)
                    for (i in canvas.indices) {
                        val p = canvas[i]
                        out[i * 4] = (p shr 16).toByte(); out[i * 4 + 1] = (p shr 8).toByte()
                        out[i * 4 + 2] = p.toByte(); out[i * 4 + 3] = (p ushr 24).toByte()
                    }
                    frames.add(Frame(out, delayMs))
                    when (disposal) {
                        2 -> for (yy in y0 until minOf(h, y0 + fh)) for (xx in x0 until minOf(w, x0 + fw)) canvas[yy * w + xx] = 0
                        3 -> before!!.copyInto(canvas)
                    }
                    delayMs = 100; transparent = -1; disposal = 0
                }
                else -> throw GifFormatException("unexpected block $block")
            }
        }
        return Decoded(w, h, frames, loops)
    }

    private fun rowOrder(h: Int, interlaced: Boolean): IntArray {
        if (!interlaced) return IntArray(h) { it }
        val out = ArrayList<Int>()
        for ((start, step) in listOf(0 to 8, 4 to 8, 2 to 4, 1 to 2)) {
            var y = start
            while (y < h) { out.add(y); y += step }
        }
        return out.toIntArray()
    }

    private fun lzw(data: ByteArray, minCode: Int, count: Int): IntArray {
        if (minCode !in 1..11) throw GifFormatException("bad code size")
        val out = IntArray(count)
        val clear = 1 shl minCode
        val end = clear + 1
        val prefix = IntArray(4096); val suffix = IntArray(4096); val len = IntArray(4096)
        for (i in 0 until clear) { suffix[i] = i; len[i] = 1; prefix[i] = -1 }
        var size = minCode + 1
        var next = end + 1
        var prev = -1
        var pos = 0
        var bits = 0; var acc = 0; var at = 0
        while (pos < count) {
            while (bits < size) {
                if (at >= data.size) return out
                acc = acc or ((data[at++].toInt() and 0xFF) shl bits); bits += 8
            }
            val code = acc and ((1 shl size) - 1)
            acc = acc ushr size; bits -= size
            if (code == clear) { size = minCode + 1; next = end + 1; prev = -1; continue }
            if (code == end) break
            val cur: Int
            if (prev == -1) {
                if (code >= clear) throw GifFormatException("bad code")
                cur = code
            } else if (code < next) {
                cur = code
                if (next < 4096) {
                    var f = code; while (prefix[f] != -1) f = prefix[f]
                    prefix[next] = prev; suffix[next] = suffix[f]; len[next] = len[prev] + 1; next++
                }
            } else if (code == next && next < 4096) {
                var f = prev; while (prefix[f] != -1) f = prefix[f]
                prefix[next] = prev; suffix[next] = suffix[f]; len[next] = len[prev] + 1; next++
                cur = code
            } else throw GifFormatException("bad code")
            // write the string for cur, back to front
            var n = len[cur]
            var c = cur
            val room = minOf(n, count - pos)
            var p = pos + n - 1
            while (c != -1) {
                if (p < count) out[p] = suffix[c]
                p--; c = prefix[c]
            }
            pos += room
            prev = cur
            if (next == (1 shl size) && size < 12) size++
        }
        return out
    }

    private class Reader(val b: ByteArray) {
        var p = 0
        fun u8(): Int { if (p >= b.size) throw GifFormatException("cut short"); return b[p++].toInt() and 0xFF }
        fun u16(): Int { val lo = u8(); return lo or (u8() shl 8) }
        fun string(n: Int): String { val s = CharArray(n) { u8().toChar() }.concatToString(); return s }
        fun palette(n: Int): IntArray = IntArray(n) { (u8() shl 16) or (u8() shl 8) or u8() }
        fun subBlocks(): ByteArray {
            var out = ByteArray(0)
            while (true) {
                val n = u8()
                if (n == 0) break
                if (p + n > b.size) throw GifFormatException("cut short")
                out += b.copyOfRange(p, p + n); p += n
            }
            return out
        }
    }
}
