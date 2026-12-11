package cc.joycreator.joybrush.androidkit.gl.media

/**
 * The one clock the water reads while it runs (L2, tasks/joybrush/ROADMAP.md): the wet age of a sliced water job
 * ([MediaLayerEngine]'s job start) and the atlas's water ledger ([MediaAtlas]: quiet pools, what may leave). Today's clock
 * ([System.nanoTime]) unless a bench fixes it ([fixed]), so two runs of the same strokes and frames are the same steps.
 *
 * While fixed, a water measurement is also waited for at the first frame that asks for it ([waitsForReadings]), instead of
 * taken whenever the GPU happens to finish it: that is the other thing a run's frames would otherwise race.
 *
 * Bench only (MediaAtlasLedgerProbe). The app never fixes it, so the drawing behaves exactly as before. GL thread.
 */
internal object MediaSimClock {
    @Volatile private var source: (() -> Long)? = null

    /** Nanoseconds: the fixed source's, or [System.nanoTime]. */
    fun nanoTime(): Long = source?.invoke() ?: System.nanoTime()

    /** A bench fixed the clock: water measurements are waited for, not raced. */
    val waitsForReadings: Boolean get() = source != null

    /** Runs [body] with the clock reading [nanos]; the clock before is put back, however [body] ends. */
    fun <T> fixed(nanos: () -> Long, body: () -> T): T {
        val before = source
        source = nanos
        try { return body() } finally { source = before }
    }
}
