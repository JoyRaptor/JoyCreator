package cc.joycreator.joybrush.core.stroke

import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.input.Tool
import cc.joycreator.joybrush.core.io.ByteReader
import cc.joycreator.joybrush.core.io.ByteWriter

/**
 * A stroke recording on disk, byte-for-byte.
 *
 * This is the promise the rest of the engine is built on: whatever a painter drew can be written and
 * read back and be the SAME stroke — same positions, same raw bits, same NaN in the channels that
 * pen has no sensor for. Ink layers, undo replay, the timelapse and re-brushing a stroke all come
 * back through here, so "close enough" is not good enough anywhere in here.
 *
 * Binary, not JSON: a 1,000-sample stroke is ~33 KB instead of ~150 KB, and a float written with
 * [Float.toRawBits] comes back as the same float rather than the nearest thing JSON can spell.
 *
 * A channel is stored for the WHOLE recording when ANY sample has it (flag bit per channel), so the
 * layout is one fixed shape rather than a per-sample variable one; a sample that had no reading
 * stores NaN and decodes as NaN, which is what it was.
 *
 * ## Versions
 *
 * LEAD_RULINGS R3 (new data ⇒ version bump), which is why the two fields JB-5.03a added —
 * `colorArgb` (u32) and `widthScale` (f32) — cost a version number and not a guess:
 *
 * | version | layout |
 * |---|---|
 * | 1 | …`screenPerDoc`, `sampleCount`, samples. Reads back as black, scale 1. |
 * | 2 | …`screenPerDoc`, **`colorArgb`, `widthScale`**, `sampleCount`, samples. |
 * | 3 | …`widthScale`, **`seq` (i64), [`groupId` (utf8) only when the group flag is set]**, `sampleCount`, samples. Header flag bit 3 = locked (no payload), bit 4 = has a groupId. |
 * | 4 | v3 fields, then an optional captured-source block (flag bit 5), then `sampleCount`, samples. |
 * | 5 | v4 fields, then an optional wash-frame block (flag bit 6, nine f64 matrix coefficients), then `sampleCount`, samples. |
 * | 6 | v5 fields, then optional `secondaryColorArgb` (u32, flag bit 7), then optional actual stabilizer (flag bit 8), then `sampleCount`, samples. |
 * | 7 | v6 fields, then an optional symmetry lane frame (flag bit 9: u8 bits, bit 0 = mirrored, bit 1 = flip across; f64 rotation; f64 mirror axis when mirrored), then `sampleCount`, samples. |
 *
 * v3 (JB-5.20 D1, 5.20a) puts a line in its cel's time order (`seq`) and carries the two owner/UI fields. `locked` and
 * `groupId` cost nothing when they are not used: the flag bits are 0 and no bytes are written. A v1/v2 recording read
 * by [decodeAll] gets `seq` from FILE ORDER (1, 2, 3...), `locked = false`, `groupId = null`; read alone by [decode]
 * it has no neighbours to be ordered among, so its `seq` is 0 ("not in a cel yet").
 *
 * The captured block is u8 source-version (1), u8 domain flags (bit 0 = window), optional window
 * x/y/w/h (signed i32), u16 exclusion count, canonical y/x/h/w ordered exclusion rectangles
 * (signed i32 x/y/w/h), then signed i32 dx/dy. Exclusions may overlap, but cannot repeat.
 * Captured records store all sensor channels, including raw NaN bits when every reading is NaN.
 * v4+ records reject trailers; lists containing any v4+ record also reject outer trailers. Legacy
 * v1-v3 records and legacy-only lists retain their historical trailer policy.
 *
 * [VERSION] is 7 and [OLDEST_VERSION] is 1. The writer writes v6 for a record with no lane frame (byte for byte what a
 * v6 build wrote, so such a drawing still opens there) and v7 only for a symmetry copy's record, which needs the frame
 * to be redrawn as drawn (SET-b mirror). The reader
 * accepts every version in between, because a recording written by the build that drew it must
 * still open. The magic stays [MAGIC] — it names the FORMAT FAMILY ("a Joy Brush stroke"), and a
 * v7 recording is still one. A version outside the range is refused by number, as JB-0.04's
 * decision 4 says: this build does not know what a v8 recording means, and guessing is how a
 * drawing is destroyed.
 */
object StrokeCodec {
    const val MAGIC = "JBS1"

    /** The newest recording this build writes, and the newest it reads. */
    const val VERSION: Int = 7

    /** The oldest recording this build reads. See the table above. */
    const val OLDEST_VERSION: Int = 1

    /** What a version-1 recording is read as: black, at the brush's own size. */
    const val DEFAULT_COLOR_ARGB: Int = 0xFF000000.toInt()

    private const val FLAG_TILT = 1
    private const val FLAG_AZIMUTH = 1 shl 1
    private const val FLAG_BARREL = 1 shl 2
    private const val FLAG_LOCKED = 1 shl 3   // v3
    private const val FLAG_GROUP = 1 shl 4    // v3
    private const val FLAG_CAPTURED = 1 shl 5 // v4
    private const val FLAG_WASH_FRAME = 1 shl 6 // v5
    private const val FLAG_SECONDARY_COLOR = 1 shl 7 // v6
    private const val FLAG_STABILIZER = 1 shl 8 // v6; header flags are u16
    private const val FLAG_LANE_FRAME = 1 shl 9 // v7
    private const val SAMPLE_FLAGS = FLAG_TILT or FLAG_AZIMUTH or FLAG_BARREL
    private const val V3_FLAGS = FLAG_LOCKED or FLAG_GROUP

    private val MAGIC_BYTES = MAGIC.encodeToByteArray()

    /** The smallest a sample can be: timeMs, x, y, pressure, tool. Used to sanity-check counts. */
    private const val MIN_SAMPLE_BYTES = 8 + 4 + 4 + 4 + 1

    /** Writes the newest layout the record needs: v6, or [VERSION] for a record with a lane frame (see the table). */
    fun encode(record: StrokeRecord): ByteArray {
        // Decode refuses a negative seq, so a recording that said one would be a drawing that cannot be reopened.
        if (record.seq < 0) throw StrokeCodecException("stroke \"${record.id}\" has seq ${record.seq}; a seq is never negative")
        requireCaptured(record)
        record.stabilizer?.let { requireStabilizer(it) }
        record.laneFrame?.let { requireLaneFrame(it) }
        val w = ByteWriter()
        w.bytes(MAGIC_BYTES)
        w.u16(if (record.laneFrame != null) VERSION else 6)

        var flags = 0
        if (record.samples.any { it.hasTilt }) flags = flags or FLAG_TILT
        if (record.samples.any { it.hasAzimuth }) flags = flags or FLAG_AZIMUTH
        if (record.samples.any { it.hasBarrel }) flags = flags or FLAG_BARREL
        if (record.locked) flags = flags or FLAG_LOCKED
        if (record.groupId != null) flags = flags or FLAG_GROUP
        if (record.capturedPhysicalSource != null) flags = flags or FLAG_CAPTURED or SAMPLE_FLAGS
        if (record.washFrame != null) flags = flags or FLAG_WASH_FRAME
        if (record.secondaryColorArgb != null) flags = flags or FLAG_SECONDARY_COLOR
        if (record.stabilizer != null) flags = flags or FLAG_STABILIZER
        if (record.laneFrame != null) flags = flags or FLAG_LANE_FRAME
        w.u16(flags)

        w.utf8(record.id)
        w.utf8(record.brushId)
        w.i64(record.seed)
        w.f32(record.smoothing)
        w.f32(record.screenPerDoc)
        w.u32(record.colorArgb.toLong() and 0xFFFF_FFFFL)
        w.f32(record.widthScale)
        w.i64(record.seq)
        record.groupId?.let { w.utf8(it) }
        record.capturedPhysicalSource?.let { writeCaptured(w, it) }
        record.washFrame?.let { writeWashFrame(w, it) }
        record.secondaryColorArgb?.let { writeInt(w, it) }
        record.stabilizer?.let { writeStabilizer(w,it) }
        record.laneFrame?.let { writeLaneFrame(w, it) }
        w.u32(record.samples.size.toLong())

        val tilt = flags and FLAG_TILT != 0
        val azimuth = flags and FLAG_AZIMUTH != 0
        val barrel = flags and FLAG_BARREL != 0
        for (s in record.samples) {
            w.f64(s.timeMs)
            w.f32(s.x)
            w.f32(s.y)
            w.f32(s.pressure)
            if (tilt) w.f32(s.tilt)
            if (azimuth) w.f32(s.azimuth)
            if (barrel) w.f32(s.barrel)
            w.u8(s.tool.ordinal)
        }
        return w.toByteArray()
    }

    fun decode(bytes: ByteArray): StrokeRecord {
        val r = ByteReader(bytes)
        if (!r.bytes(MAGIC_BYTES.size).contentEquals(MAGIC_BYTES)) {
            throw StrokeCodecException("not a stroke recording: bad magic")
        }
        val version = r.u16()
        if (version < OLDEST_VERSION || version > VERSION) {
            throw StrokeCodecException("unsupported stroke version $version")
        }
        val flags = r.u16()
        // A bit we do not know means the sample layout we are about to read is not this one, so the
        // samples would come back as plausible rubbish. Refuse rather than guess.
        // The locked / group bits exist from version 3; in a v1/v2 recording they are as unknown as any other.
        val known = SAMPLE_FLAGS or (if (version >= 3) V3_FLAGS else 0) or
            (if (version >= 4) FLAG_CAPTURED else 0) or
            (if (version >= 5) FLAG_WASH_FRAME else 0) or
            (if (version >= 6) FLAG_SECONDARY_COLOR or FLAG_STABILIZER else 0) or
            (if (version >= 7) FLAG_LANE_FRAME else 0)
        if (flags and known.inv() != 0) {
            throw StrokeCodecException("unsupported stroke flags 0x${flags.toString(16)}")
        }

        val id = r.utf8()
        val brushId = r.utf8()
        val seed = r.i64()
        val smoothing = r.f32()
        val screenPerDoc = r.f32()

        // Version 1 stops here. A recording written before a stroke carried its own colour and
        // weight is read as what it was drawn as: black, at the brush's own size.
        var colorArgb = DEFAULT_COLOR_ARGB
        var widthScale = 1f
        if (version >= 2) {
            colorArgb = r.u32().toInt()
            // The record is a plain value, so a hand-built or corrupt one can hold a scale that is
            // not a number or is out of range (see JB-5.03a decision 2). It is brought into range
            // HERE, on the way in, so everything downstream of a decode — replay, the ink renderer,
            // a re-weight — can multiply by it without re-checking. A captured original is instead
            // retained raw here and refused by CapturedStrokeRules when it is invalid.
            val raw = r.f32()
            widthScale = if (flags and FLAG_CAPTURED != 0) raw else if (raw.isFinite()) {
                raw.coerceIn(StrokeEdit.MIN_WIDTH_SCALE, StrokeEdit.MAX_WIDTH_SCALE)
            } else {
                1f
            }
        }

        // Version 3: the line's place in time, then its group when the flag says it has one. A v1/v2 recording is
        // not in any order of its own (decodeAll gives it its file position); locked is a v3 word, so it is false.
        var seq = 0L
        var groupId: String? = null
        if (version >= 3) {
            seq = r.i64()
            if (seq < 0) throw StrokeCodecException("stroke \"$id\" has seq $seq; a seq is never negative")
            if (flags and FLAG_GROUP != 0) groupId = r.utf8()
        }
        val locked = version >= 3 && flags and FLAG_LOCKED != 0
        val captured = if (flags and FLAG_CAPTURED != 0) readCaptured(r, bytes) else null
        val washFrame = if (flags and FLAG_WASH_FRAME != 0) readWashFrame(r) else null
        val secondaryColorArgb = if (flags and FLAG_SECONDARY_COLOR != 0) r.u32().toInt() else null
        val stabilizer = if (flags and FLAG_STABILIZER != 0) readStabilizer(r) else null
        val laneFrame = if (flags and FLAG_LANE_FRAME != 0) readLaneFrame(r) else null

        val count = r.u32()
        val sampleBytes = MIN_SAMPLE_BYTES + (if (flags and FLAG_TILT != 0) 4 else 0) +
            (if (flags and FLAG_AZIMUTH != 0) 4 else 0) + (if (flags and FLAG_BARREL != 0) 4 else 0)
        if (count > Int.MAX_VALUE || count * sampleBytes > r.remaining) {
            throw StrokeCodecException("truncated: $count samples do not fit in ${r.remaining} bytes")
        }
        val samples = ArrayList<PenSample>(count.toInt())
        val tilt = flags and FLAG_TILT != 0
        val azimuth = flags and FLAG_AZIMUTH != 0
        val barrel = flags and FLAG_BARREL != 0
        repeat(count.toInt()) {
            val timeMs = r.f64()
            val x = r.f32()
            val y = r.f32()
            val pressure = r.f32()
            val t = if (tilt) r.f32() else Float.NaN
            val a = if (azimuth) r.f32() else Float.NaN
            val b = if (barrel) r.f32() else Float.NaN
            val tool = toolOf(r.u8())
            samples.add(PenSample(x, y, timeMs, pressure, t, a, b, tool))
        }
        if (version >= 4 && r.remaining != 0) throw StrokeCodecException("trailing bytes in v$version stroke")
        return StrokeRecord(id, brushId, seed, smoothing, screenPerDoc, samples, colorArgb, widthScale, seq, locked, groupId, captured, washFrame, secondaryColorArgb, stabilizer, laneFrame)
            .also { requireCaptured(it) }
    }

    // v7 optional payload: u8 bits (0 = mirrored, 1 = flip across), f64 rotation, then f64 mirror axis when mirrored.
    private fun writeLaneFrame(w: ByteWriter, frame: StrokeLaneFrame) {
        val axis = frame.mirrorAxis
        w.u8((if (axis != null) 1 else 0) or (if (frame.flipAcross) 2 else 0))
        w.f64(frame.rotation)
        axis?.let { w.f64(it) }
    }

    private fun requireLaneFrame(frame: StrokeLaneFrame) {
        if (!frame.isValid) throw StrokeCodecException("a lane frame needs finite angles")
    }

    private fun readLaneFrame(r: ByteReader): StrokeLaneFrame {
        val bits = r.u8()
        if (bits and 3.inv() != 0) throw StrokeCodecException("unsupported lane frame bits 0x${bits.toString(16)}")
        val rotation = r.f64()
        val axis = if (bits and 1 != 0) r.f64() else null
        return StrokeLaneFrame(rotation, axis, bits and 2 != 0).also { requireLaneFrame(it) }
    }

    // v6 optional payload: u8 mode code, f32 strength, f32 screen radius, u16 window.
    private fun writeStabilizer(w: ByteWriter, spec: cc.joycreator.joybrush.core.input.StabilizerSpec) {
        w.u8(spec.mode.code); w.f32(spec.strength); w.f32(spec.radiusPx); w.u16(spec.windowSize)
    }

    private fun requireStabilizer(spec: cc.joycreator.joybrush.core.input.StabilizerSpec) {
        val errors = spec.problems()
        if (errors.isNotEmpty()) throw StrokeCodecException(errors.joinToString("; "))
    }

    private fun readStabilizer(r: ByteReader): cc.joycreator.joybrush.core.input.StabilizerSpec {
        val code = r.u8()
        val mode = cc.joycreator.joybrush.core.input.StabilizerMode.entries.firstOrNull { it.code == code }
            ?: throw StrokeCodecException("unsupported stabilizer mode $code")
        return cc.joycreator.joybrush.core.input.StabilizerSpec(mode,r.f32(),r.f32(),r.u16())
            .also { requireStabilizer(it) }
    }

    /** The version a recording says it is, without decoding the rest; for [decodeAll]'s file-order rule. */
    private fun versionOf(bytes: ByteArray): Int {
        val r = ByteReader(bytes)
        r.bytes(MAGIC_BYTES.size)
        return r.u16()
    }

    /** One u32 count, then each recording prefixed with its own byte length. */
    fun encodeAll(records: List<StrokeRecord>): ByteArray {
        val w = ByteWriter()
        w.u32(records.size.toLong())
        for (r in records) {
            val b = encode(r)
            w.u32(b.size.toLong())
            w.bytes(b)
        }
        return w.toByteArray()
    }

    fun decodeAll(bytes: ByteArray): List<StrokeRecord> {
        val r = ByteReader(bytes)
        val count = r.u32()
        // Every record is at least a magic, a version, two ids and a seed — four bytes of count plus
        // one byte each at the very least. This stops a corrupt count from asking for a huge list.
        if (count > r.remaining) throw StrokeCodecException("truncated: count $count, ${r.remaining} bytes left")
        val out = ArrayList<StrokeRecord>(count.toInt())
        var hasStrictVersion = false
        repeat(count.toInt()) {
            // Checked before the read, so a corrupt length is "truncated" and not a negative count.
            val n = r.u32()
            if (n > r.remaining) throw StrokeCodecException("truncated: a record of $n bytes, ${r.remaining} left")
            val bytes = r.bytes(n.toInt())
            val record = decode(bytes)
            val version = versionOf(bytes)
            if (version >= 4) hasStrictVersion = true
            // v1/v2 recordings are numbered by where they sit in the file: that WAS their time order (JB-5.20 D1).
            out.add(if (version < 3) record.copy(seq = (out.size + 1).toLong()) else record)
        }
        if (hasStrictVersion && r.remaining != 0) throw StrokeCodecException("trailing bytes in list containing v4+ strokes")
        return out
    }

    private fun requireCaptured(record: StrokeRecord) {
        val problems = CapturedStrokeRules.problems(record)
        if (problems.isNotEmpty()) throw StrokeCodecException(problems.joinToString("; "))
    }

    private fun writeCaptured(w: ByteWriter, source: CapturedPhysicalSource) {
        w.u8(1)
        w.u8(if (source.domain.window != null) 1 else 0)
        source.domain.window?.let { writeRect(w, it) }
        w.u16(source.domain.excluded.size)
        for (rect in source.domain.excluded) writeRect(w, rect)
        writeInt(w, source.placement.dx)
        writeInt(w, source.placement.dy)
    }

    private fun writeWashFrame(w: ByteWriter, frame: StrokeWashFrame) {
        w.f64(frame.m00); w.f64(frame.m01); w.f64(frame.m02)
        w.f64(frame.m10); w.f64(frame.m11); w.f64(frame.m12)
        w.f64(frame.m20); w.f64(frame.m21); w.f64(frame.m22)
    }

    private fun readWashFrame(r: ByteReader): StrokeWashFrame {
        val values = DoubleArray(9) { r.f64() }
        if (values.any { !it.isFinite() }) throw StrokeCodecException("wash frame coefficients must be finite")
        return try {
            StrokeWashFrame(values[0], values[1], values[2], values[3], values[4], values[5], values[6], values[7], values[8])
        } catch (_: IllegalArgumentException) {
            throw StrokeCodecException("wash frame must be invertible")
        }
    }

    private fun readCaptured(r: ByteReader, bytes: ByteArray): CapturedPhysicalSource {
        val version = r.u8()
        if (version != 1) throw StrokeCodecException("unsupported captured source version $version")
        val flags = r.u8()
        if (flags and 1.inv() != 0) throw StrokeCodecException("unsupported captured domain flags $flags")
        val window = if (flags and 1 != 0) readRect(r) else null
        val count = r.u16()
        if (count > CAPTURE_DOMAIN_MAX_EXCLUSIONS) throw StrokeCodecException("captured source has too many exclusions")
        // Bound allocation by count and available bytes, including placement and sample count.
        if (count * 16L + 8L + 4L > r.remaining) throw StrokeCodecException("truncated captured source exclusions")
        // Inspect wire order and all rectangle bounds before allocating the exclusion collection.
        // A second bounded reader borrows the same bytes; it does not copy payload arrays.
        val scan = ByteReader(bytes, r.position)
        var previous: CaptureRect? = null
        repeat(count) {
            val rect = readRect(scan)
            previous?.let {
                if (rectOrder.compare(it, rect) >= 0) {
                    throw StrokeCodecException("captured source exclusions are not in canonical order")
                }
            }
            previous = rect
        }
        val excluded = ArrayList<CaptureRect>(count)
        repeat(count) { excluded.add(readRect(r)) }
        return CapturedPhysicalSource(CaptureDomain(window, excluded), SourcePlacement(r.u32().toInt(), r.u32().toInt()))
    }

    private val rectOrder = compareBy<CaptureRect>({ it.y }, { it.x }, { it.h }, { it.w })

    private fun readRect(r: ByteReader): CaptureRect {
        val x = r.u32().toInt()
        val y = r.u32().toInt()
        val w = r.u32().toInt()
        val h = r.u32().toInt()
        return try { CaptureRect(x, y, w, h) } catch (e: IllegalArgumentException) {
            throw StrokeCodecException("invalid captured rectangle: ${e.message}")
        }
    }

    private fun writeRect(w: ByteWriter, rect: CaptureRect) {
        writeInt(w, rect.x)
        writeInt(w, rect.y)
        writeInt(w, rect.w)
        writeInt(w, rect.h)
    }

    private fun writeInt(w: ByteWriter, value: Int) = w.u32(value.toLong() and 0xFFFF_FFFFL)

    private fun toolOf(ordinal: Int): Tool = Tool.entries.getOrNull(ordinal)
        ?: throw StrokeCodecException("unknown tool $ordinal")
}

class StrokeCodecException(message: String) : Exception(message)
