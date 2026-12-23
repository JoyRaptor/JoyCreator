package cc.joycreator.joybrush.androidkit.io

/**
 * How big one `.joybrush` file may be, for the reader and the writer alike. The writer used to have no limit while the
 * reader had one, so a big drawing saved "fine" and then would not open. A save over a limit is refused before its
 * first byte, which leaves the last good file in place.
 *
 * [entries] is what the carrying writer can put in one zip ([ZipCarry]); [totalBytes] (unpacked) stays under the 4 GiB a
 * zip without zip64 can hold even when nothing compresses. Variables only so a test can reach them with a small drawing.
 */
internal object ArchiveLimits {
    var entries = 65_534
    var totalBytes = 3L * 1024 * 1024 * 1024

    /** Refuses a save the reader would refuse: [sizes] are the unpacked lengths of every entry that will be written. */
    fun admit(sizes: Sequence<Int>) {
        var count = 0
        var total = 0L
        for (size in sizes) { count++; total += size }
        if (count > entries) refuse("this drawing needs $count parts in its file, and $entries is the most it can have")
        if (total > totalBytes) refuse("this drawing is $total bytes unpacked, and $totalBytes is the most a file can hold")
    }

    fun refuse(technical: String): Nothing = throw JbArchiveException(ArchivePlain.lead(ArchivePlain.TOO_BIG, technical))
}
