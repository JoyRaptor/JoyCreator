package cc.joycreator.joybrush.core.anim

/**
 * Rendered in-betweens kept for the next loop (TWEEN-LIVE). Least recently used first out once [budgetBytes] is passed;
 * the frame on screen is never freed until another is shown or [clear] runs. Every value given to [put] is released
 * exactly once: when evicted, replaced, refused or cleared. Not thread-safe: the GL thread owns it.
 */
class TweenFrameCache<K : Any, V : Any>(
    private val budgetBytes: Long,
    private val bytesOf: (V) -> Long,
    private val release: (V) -> Unit,
) {
    private val entries = LinkedHashMap<K, V>() // insertion order = use order; get re-inserts
    private var pinned: Set<K> = emptySet()
    var heldBytes: Long = 0L
        private set

    val size: Int get() = entries.size

    /** What is held now, oldest use first (for counting; do not release these). */
    fun values(): List<V> = entries.values.toList()
    fun keys(): List<K> = entries.keys.toList()

    fun get(key: K): V? {
        val value = entries.remove(key) ?: return null
        entries[key] = value
        return value
    }

    /**
     * Keeps [value] under [key]. With [show] it is the frame on screen and is kept even past the budget; otherwise a value
     * larger than the whole budget is refused (and released) and false is returned.
     */
    fun put(key: K, value: V, show: Boolean = false): Boolean {
        entries.remove(key)?.let { old -> heldBytes -= bytesOf(old); if (old !== value) release(old) }
        val bytes = bytesOf(value)
        if (!show && key !in pinned && bytes > budgetBytes) {
            release(value)
            return false
        }
        entries[key] = value
        heldBytes += bytes
        if (show) pinned = setOf(key)
        trim()
        return true
    }

    /** Marks the frame on screen (null: none); the one shown before may now be freed by the budget. */
    fun show(key: K?) = pin(listOfNotNull(key))

    /**
     * Marks every frame on screen at once (Play all can show an in-between on several clips). Pin BEFORE rendering the
     * missing ones: a pinned key is accepted by [put] even past the budget, so a frame about to be shown is never refused.
     */
    fun pin(keys: Collection<K>) {
        pinned = keys.toSet()
        trim()
    }

    fun clear() {
        val all = entries.values.toList()
        entries.clear()
        heldBytes = 0L
        pinned = emptySet()
        all.forEach(release)
    }

    private fun trim() {
        while (heldBytes > budgetBytes) {
            val victim = entries.keys.firstOrNull { it !in pinned } ?: return
            val value = entries.remove(victim)!!
            heldBytes -= bytesOf(value)
            release(value)
        }
    }
}
