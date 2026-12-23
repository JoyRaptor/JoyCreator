package cc.joycreator.joybrush.androidkit.io

/**
 * How big one `.joybrush` file may be: one set of bounds for the reader and the writer. **Anything the app can save it
 * can open.** The writer used to have no bounds while the reader had its own, so a big drawing saved and then would not
 * open. A bound is there to stop a broken or hostile file, not a big drawing. A save over one is refused before its
 * first byte, which leaves the last good file in place. A new bound belongs here, asked by both sides, with its case in
 * `ArchiveLimitsTest`.
 *
 * Variables only so a test can reach them with a small drawing.
 */
internal object ArchiveLimits {
    /** What one zip without zip64 can list, which is what the carrying writer makes ([ZipCarry]). */
    const val ZIP_ENTRIES = 65_534

    var entries = ZIP_ENTRIES
    /** Unpacked. Every entry being a painted tile, this is as many as [entries] allows; opening takes them one at a time. */
    var totalBytes = 16L * 1024 * 1024 * 1024
    var document = 32 * 1024 * 1024
    var thumbnail = 32 * 1024 * 1024
    var strokes = 64 * 1024 * 1024
    var brush = 4 * 1024 * 1024
    /** A save fuller than this is told it is close ([fill]). */
    var nearly = 0.9

    /** How full the last drawing admitted for saving is: 1.0 is at a bound. */
    @Volatile var fill = 0.0
        private set

    /** Refuses a save the reader would refuse: [sizes] are the unpacked lengths of every entry that will be written. */
    fun admit(sizes: Sequence<Int>) {
        var count = 0
        var total = 0L
        for (size in sizes) { count++; total += size }
        if (count > entries) refuse("this drawing needs $count parts in its file, and $entries is the most it can have")
        if (total > totalBytes) refuse("this drawing is $total bytes unpacked, and $totalBytes is the most a file can hold")
        fill = maxOf(count.toDouble() / entries, total.toDouble() / totalBytes)
    }

    /** Refuses one entry over its own bound. */
    fun within(name: String, size: Int, limit: Int) {
        if (size > limit) refuse("\"$name\" is $size bytes, and only $limit are allowed")
    }

    fun refuse(technical: String): Nothing = throw JbArchiveException(ArchivePlain.lead(ArchivePlain.TOO_BIG, technical))
}
